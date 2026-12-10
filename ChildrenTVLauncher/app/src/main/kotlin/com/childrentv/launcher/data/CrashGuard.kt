package com.childrentv.launcher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import com.childrentv.launcher.control.GuardAccessibilityService
import com.childrentv.launcher.domain.crash.CrashThresholdEngine
import java.io.File
import java.io.FileOutputStream

/**
 * Zero-UI, zero-JSON, zero-DI crash recovery watchdog (REQ-060, DEC-010, DEC-013 P6-4).
 *
 * Uses an independent plain ASCII file (`crash_guard_v1.dat`) so main config corruption
 * can never prevent automatic rollback to the stock TV launcher.
 */
object CrashGuard {
    private const val FILE_NAME = "crash_guard_v1.dat"
    private const val TEMP_FILE_NAME = "crash_guard_v1.dat.tmp"
    private const val HOME_ALIAS_CLASS = "com.childrentv.launcher.launcher.HomeLauncherAlias"

    private const val KEY_TIMESTAMPS = "timestamps"
    private const val KEY_SAFE_RECOVERY = "safe_recovery_triggered"
    private const val KEY_CONTROL_ENABLED = "control_enabled"
    private const val KEY_PROVISIONING_PENDING = "provisioning_pending"

    private val engine = CrashThresholdEngine()

    @Volatile
    private var processStartElapsedMs: Long = 0L

    @Volatile
    private var installed: Boolean = false

    /**
     * Must be invoked at the very top of [android.app.Application.onCreate].
     * Returns `true` if consecutive crash recovery was triggered immediately on launch precheck.
     */
    @Synchronized
    fun onProcessLaunch(context: Context): Boolean {
        val appContext = context.applicationContext ?: context
        val nowMs = SystemClock.elapsedRealtime()
        processStartElapsedMs = nowMs

        val current = readState(appContext)
        val evaluation = engine.evaluateOnProcessLaunch(current.launchTimestampsMs, nowMs)
        if (evaluation.shouldTriggerSafeRecovery) {
            triggerSafeRecovery(appContext)
            return true
        }

        writeState(
            appContext,
            current.copy(launchTimestampsMs = evaluation.updatedTimestampsMs),
        )

        if (!installed) {
            installed = true
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching { handleUncaughtException(appContext) }
                previousHandler?.uncaughtException(thread, throwable)
            }
        }
        return false
    }

    /**
     * Called once MainLauncherActivity has rendered and stayed stable for 15 seconds.
     */
    @Synchronized
    fun markStableStartup(context: Context) {
        val appContext = context.applicationContext ?: context
        val current = readState(appContext)
        if (current.launchTimestampsMs.isNotEmpty()) {
            writeState(appContext, current.copy(launchTimestampsMs = emptyList()))
        }
    }

    @Synchronized
    fun isSafeRecoveryTriggered(context: Context): Boolean =
        readState(context.applicationContext ?: context).safeRecoveryTriggered

    @Synchronized
    fun acknowledgeSafeRecovery(context: Context) {
        updateState(context) { it.copy(safeRecoveryTriggered = false) }
    }

    @Synchronized
    fun isControlEnabledFlag(context: Context): Boolean =
        readState(context.applicationContext ?: context).controlEnabled

    @Synchronized
    fun setControlEnabledFlag(
        context: Context,
        enabled: Boolean,
    ) {
        updateState(context) { it.copy(controlEnabled = enabled) }
    }

    @Synchronized
    fun isProvisioningPending(context: Context): Boolean =
        readState(context.applicationContext ?: context).provisioningPending

    @Synchronized
    fun setProvisioningPending(
        context: Context,
        pending: Boolean,
    ) {
        updateState(context) { it.copy(provisioningPending = pending) }
    }

    private fun updateState(
        context: Context,
        transform: (GuardFileState) -> GuardFileState,
    ) {
        val appContext = context.applicationContext ?: context
        writeState(appContext, transform(readState(appContext)))
    }

    @Synchronized
    private fun handleUncaughtException(context: Context) {
        val nowMs = SystemClock.elapsedRealtime()
        val current = readState(context)
        val evaluation =
            engine.evaluateOnUncaughtException(
                recordedLaunchesMs = current.launchTimestampsMs,
                processStartMs = processStartElapsedMs,
                nowMs = nowMs,
            )
        if (evaluation.shouldTriggerSafeRecovery) {
            triggerSafeRecovery(context)
        } else {
            writeState(context, current.copy(launchTimestampsMs = evaluation.updatedTimestampsMs))
        }
    }

    private fun triggerSafeRecovery(context: Context) {
        // 1. Atomically record safe recovery and disable control so accessibility guard silences immediately.
        writeState(
            context,
            GuardFileState(
                launchTimestampsMs = emptyList(),
                safeRecoveryTriggered = true,
                controlEnabled = false,
                provisioningPending = false,
            ),
        )
        GuardAccessibilityService.requestSilenceFromCrashGuard()

        // 2. Disable HomeLauncherAlias without killing the process mid-recovery.
        runCatching {
            val alias = ComponentName(context.packageName, HOME_ALIAS_CLASS)
            context.packageManager.setComponentEnabledSetting(
                alias,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }

        // 3. Request system resolution of the remaining stock TV Home launcher.
        runCatching {
            val homeIntent =
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
            context.startActivity(homeIntent)
        }
    }

    private fun readState(context: Context): GuardFileState {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return GuardFileState()
        return runCatching {
            val map =
                file
                    .readLines(Charsets.US_ASCII)
                    .mapNotNull { line ->
                        val idx = line.indexOf('=')
                        if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
                    }.toMap()
            val timestamps =
                map[KEY_TIMESTAMPS]
                    .orEmpty()
                    .split(',')
                    .mapNotNull { it.trim().toLongOrNull() }
            GuardFileState(
                launchTimestampsMs = timestamps,
                safeRecoveryTriggered = map[KEY_SAFE_RECOVERY] == "true",
                controlEnabled = map[KEY_CONTROL_ENABLED] == "true",
                provisioningPending = map[KEY_PROVISIONING_PENDING] == "true",
            )
        }.getOrDefault(GuardFileState())
    }

    private fun writeState(
        context: Context,
        state: GuardFileState,
    ) {
        runCatching {
            val dir = context.filesDir
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, TEMP_FILE_NAME)
            val target = File(dir, FILE_NAME)
            val content =
                buildString {
                    append(KEY_TIMESTAMPS).append('=').append(state.launchTimestampsMs.joinToString(",")).append('\n')
                    append(KEY_SAFE_RECOVERY).append('=').append(state.safeRecoveryTriggered).append('\n')
                    append(KEY_CONTROL_ENABLED).append('=').append(state.controlEnabled).append('\n')
                    append(KEY_PROVISIONING_PENDING).append('=').append(state.provisioningPending).append('\n')
                }
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(Charsets.US_ASCII))
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (!tmp.renameTo(target)) {
                target.writeText(content, Charsets.US_ASCII)
                tmp.delete()
            }
        }
    }

    private data class GuardFileState(
        val launchTimestampsMs: List<Long> = emptyList(),
        val safeRecoveryTriggered: Boolean = false,
        val controlEnabled: Boolean = false,
        val provisioningPending: Boolean = false,
    )
}
