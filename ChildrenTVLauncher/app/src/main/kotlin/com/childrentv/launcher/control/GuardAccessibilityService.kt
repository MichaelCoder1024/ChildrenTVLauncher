package com.childrentv.launcher.control

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.childrentv.launcher.data.CrashGuard
import com.childrentv.launcher.domain.timing.ReminderEvent
import com.childrentv.launcher.launcher.MainLauncherActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Route B core accessibility guard service (T-005 + T-019 + T-020):
 * - Single-session foreground window enforcement (blocks unauthorized apps & A->B cross-app jumps, REQ-017).
 * - Remote hotkey interception while always allowing power/standby/volume/mute (REQ-044..048).
 * - Hosts O01 non-focusable countdown reminder overlay (REQ-034).
 * - Silences immediately when CrashGuard safe recovery is triggered (REQ-060).
 */
class GuardAccessibilityService : AccessibilityService() {
    private var overlayHost: OverlayReminderHost? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlayHost = OverlayReminderHost(this)
        activeInstance = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg =
            event
                ?.takeIf { shouldEnforceGuard() && it.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED }
                ?.packageName
                ?.toString()
                ?.takeIf { it.isNotBlank() }
        if (pkg == packageName) {
            // Returning to our launcher ends any active 3rd-party session.
            RuntimeGuardState.clearAllowedActivePackage()
        } else if (pkg != null && !RuntimeGuardState.isForegroundPackagePermitted(pkg, selfPackage = packageName)) {
            bringLauncherToFront()
        }
    }

    override fun onInterrupt() {
        // No-op.
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (!shouldEnforceGuard() || event == null) return false
        return KeyInterceptPolicy.shouldConsumeKey(
            keyCode = event.keyCode,
            isParentMode = RuntimeGuardState.isParentMode,
            extraBlockedKeyCodes = RuntimeGuardState.configurableBlockedKeyCodes,
        )
    }

    override fun onDestroy() {
        overlayHost?.dismissNow()
        overlayHost = null
        _isConnected.value = false
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    private fun shouldEnforceGuard(): Boolean =
        !silencedByCrashGuard.get() &&
            !CrashGuard.isSafeRecoveryTriggered(this) &&
            CrashGuard.isControlEnabledFlag(this)

    private fun bringLauncherToFront() {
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

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private val silencedByCrashGuard = AtomicBoolean(false)

        @Volatile
        private var activeInstance: WeakReference<GuardAccessibilityService>? = null

        fun showReminderOverlay(event: ReminderEvent) {
            activeInstance?.get()?.overlayHost?.showReminder(event)
        }

        fun dismissReminderOverlay() {
            activeInstance?.get()?.overlayHost?.dismissNow()
        }

        fun requestSilenceFromCrashGuard() {
            silencedByCrashGuard.set(true)
            val service = activeInstance?.get() ?: return
            service.overlayHost?.dismissNow()
            runCatching { service.disableSelf() }
        }

        fun clearCrashGuardSilence() {
            silencedByCrashGuard.set(false)
        }
    }
}
