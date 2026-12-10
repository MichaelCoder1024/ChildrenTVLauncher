package com.childrentv.launcher.timing

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder
import android.os.PowerManager
import com.childrentv.launcher.R
import com.childrentv.launcher.app.LauncherApplication
import com.childrentv.launcher.control.AccessibilityStatusChecker
import com.childrentv.launcher.control.GuardAccessibilityService
import com.childrentv.launcher.control.RuntimeGuardState
import com.childrentv.launcher.data.CrashGuard
import com.childrentv.launcher.domain.model.ChildUsageState
import com.childrentv.launcher.domain.state.ControlState
import com.childrentv.launcher.domain.state.IdentityState
import com.childrentv.launcher.domain.state.PolicyEvaluationInput
import com.childrentv.launcher.domain.timing.ReminderEvent
import com.childrentv.launcher.launcher.MainLauncherActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Foreground usage timer & standby monitor service (T-019, REQ-031..035, REQ-039..040, REQ-058).
 *
 * - Accumulates child usage via monotonic elapsedRealtime even when quota/window limits are off.
 * - Pauses automatically on screen off, dreaming, parent mode, or disabled control state.
 * - Flushes atomically every 10s and immediately on pause/shutdown/lock.
 * - Triggers O01 reminder overlay at 5m/1m remaining and forces lock + audio pause on expiration.
 */
class UsageMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null
    private lateinit var audioFocusHelper: AudioFocusHelper
    private var tickCoordinator: UsageTickCoordinator? = null

    @Volatile
    private var isScreenInteractive: Boolean = true

    @Volatile
    private var isDreaming: Boolean = false

    private var lastTickElapsedMs: Long = 0L

    private val screenAndClockReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        isScreenInteractive = false
                        RuntimeGuardState.onForceExitParentMode?.invoke()
                        flushImmediately()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        isScreenInteractive = true
                        resetTickBaseline()
                    }
                    Intent.ACTION_DREAMING_STARTED -> {
                        isDreaming = true
                        RuntimeGuardState.onForceExitParentMode?.invoke()
                        flushImmediately()
                    }
                    Intent.ACTION_DREAMING_STOPPED -> {
                        isDreaming = false
                        resetTickBaseline()
                    }
                    Intent.ACTION_SHUTDOWN -> flushImmediately()
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_DATE_CHANGED,
                    -> runSingleTick(forceFlush = true)
                }
            }
        }

    override fun onCreate() {
        super.onCreate()
        audioFocusHelper = AudioFocusHelper(this)
        val pm = getSystemService(PowerManager::class.java)
        isScreenInteractive = pm?.isInteractive ?: true
        ensureNotificationChannel()
        startForeground(NOTIFICATION_ID, buildForegroundNotification())
        registerDynamicReceiver()
        resetTickBaseline()
        startHeartbeat()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        flushImmediately()
        runCatching { unregisterReceiver(screenAndClockReceiver) }
        tickJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startHeartbeat() {
        tickJob?.cancel()
        tickJob =
            serviceScope.launch {
                while (isActive) {
                    delay(TICK_INTERVAL_MS)
                    runSingleTick(forceFlush = false)
                }
            }
    }

    private fun runSingleTick(forceFlush: Boolean) {
        val container = (application as? LauncherApplication)?.container ?: return
        val coordinator =
            tickCoordinator
                ?: UsageTickCoordinator(
                    configStore = container.configStore,
                    usageClockEngine = container.usageClockEngine,
                    flushIntervalSeconds = FLUSH_INTERVAL_SECONDS,
                ).also { tickCoordinator = it }

        val nowElapsed = container.clockProvider.elapsedRealtimeMs()
        val deltaMs = (nowElapsed - lastTickElapsedMs).coerceAtLeast(0L)
        lastTickElapsedMs = nowElapsed

        val controlEnabled = CrashGuard.isControlEnabledFlag(this) && !CrashGuard.isSafeRecoveryTriggered(this)
        val isParent = RuntimeGuardState.isParentMode
        val shouldCount =
            controlEnabled && !isParent && isScreenInteractive && !isDreaming && !RuntimeGuardState.isChildLocked

        val result =
            coordinator.processTick(
                input =
                    UsageTickInput(
                        deltaElapsedMs = deltaMs,
                        todayIso = LocalDate.now().toString(),
                        nowWallClockMs = container.clockProvider.wallClockMs(),
                        shouldCount = shouldCount,
                        forceFlush = forceFlush,
                    ),
                evaluateLocked = { state ->
                    evaluateAndEnforce(container, state, controlEnabled, isParent)
                },
            )
        if (result.rolledOverToNewDay) {
            container.reminderScheduler.reset()
        }
        if (result.flushedToDisk) {
            RuntimeGuardState.onExternalStateChanged?.invoke()
        }
    }

    private fun evaluateAndEnforce(
        container: com.childrentv.launcher.app.AppContainer,
        persisted: com.childrentv.launcher.data.LauncherPersistedState,
        controlEnabled: Boolean,
        isParent: Boolean,
    ): Boolean {
        val now = LocalDateTime.now()
        val capabilityValid =
            !persisted.initialized ||
                (
                    container.homeSwitchManager.inspectHomeStatus().isNativeDefaultHome &&
                        AccessibilityStatusChecker.isServiceActive(this)
                )
        val evaluation =
            container.usagePolicyEngine.evaluate(
                PolicyEvaluationInput(
                    controlState = if (controlEnabled) ControlState.ENABLED else ControlState.DISABLED,
                    identityState = if (isParent) IdentityState.PARENT else IdentityState.CHILD,
                    coreCapabilityValid = capabilityValid,
                    activeLockByParent = persisted.activeLockByParent,
                    rules = persisted.weeklyTimeRules,
                    tempGrant = persisted.tempGrant,
                    usageSnapshot = persisted.usageSnapshot,
                    dayOfWeek = now.dayOfWeek.value,
                    currentMinuteOfDay = now.hour * 60 + now.minute,
                    currentSecondWithinMinute = now.second,
                ),
            )

        val lockedNow = evaluation.usageState is ChildUsageState.Locked
        RuntimeGuardState.isChildLocked = lockedNow

        if (!isParent && controlEnabled) {
            if (lockedNow) {
                container.reminderScheduler.reset()
                if (RuntimeGuardState.getAllowedActivePackage() != null) {
                    enforceLockAndReturnHome()
                }
            } else {
                val reminder = container.reminderScheduler.onTick(evaluation.effectiveRemainingSeconds)
                if (reminder != ReminderEvent.NONE) {
                    GuardAccessibilityService.showReminderOverlay(reminder)
                }
            }
        }
        return lockedNow
    }

    private fun enforceLockAndReturnHome() {
        RuntimeGuardState.clearAllowedActivePackage()
        audioFocusHelper.requestPauseBackgroundMedia()
        val intent =
            Intent(this, MainLauncherActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
            }
        runCatching { startActivity(intent) }
    }

    private fun flushImmediately() {
        runSingleTick(forceFlush = true)
    }

    private fun resetTickBaseline() {
        val container = (application as? LauncherApplication)?.container ?: return
        lastTickElapsedMs = container.clockProvider.elapsedRealtimeMs()
    }

    private fun registerDynamicReceiver() {
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_DREAMING_STARTED)
                addAction(Intent.ACTION_DREAMING_STOPPED)
                addAction(Intent.ACTION_SHUTDOWN)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
            }
        registerReceiver(screenAndClockReceiver, filter)
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.app_name),
                NotificationManager.IMPORTANCE_LOW,
            )
        nm.createNotificationChannel(channel)
    }

    private fun buildForegroundNotification(): Notification =
        Notification
            .Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("儿童桌面守护运行中")
            .setSmallIcon(R.drawable.ic_launcher)
            .setOngoing(true)
            .build()

    companion object {
        private const val CHANNEL_ID = "children_tv_usage_monitor"
        private const val NOTIFICATION_ID = 1001
        private const val TICK_INTERVAL_MS = 1_000L
        private const val FLUSH_INTERVAL_SECONDS = 10

        fun start(context: Context) {
            val intent = Intent(context, UsageMonitorService::class.java)
            runCatching { context.startForegroundService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, UsageMonitorService::class.java)
            runCatching { context.stopService(intent) }
        }
    }
}
