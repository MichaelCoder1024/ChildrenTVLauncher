package com.childrentv.launcher.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.childrentv.launcher.app.LauncherApplication

/**
 * Receives the one-time ADB recovery drill broadcast during P01 Step 4 (REQ-005).
 *
 * Only accepts the exact in-memory random 6-character challenge nonce while ADB is enabled,
 * immediately rolls back any temporary PROVISIONING Home alias to prove recoverability,
 * and persists externalRecoveryVerified = true.
 */
class ExternalRecoveryDrillReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context?,
        intent: Intent?,
    ) {
        if (context == null || intent?.action != ExternalRecoveryVerifier.ACTION_EXTERNAL_RECOVERY_DRILL) {
            return
        }
        val token = intent.getStringExtra(ExternalRecoveryVerifier.EXTRA_TOKEN)
        val adbEnabled = ExternalRecoveryVerifier.isAdbEnabled(context)
        if (ExternalRecoveryVerifier.acceptDrillToken(token, adbEnabled)) {
            val container = (context.applicationContext as? LauncherApplication)?.container ?: return
            val current = container.configStore.load()
            container.configStore.save(current.copy(externalRecoveryVerified = true))
            container.homeSwitchManager.rollbackToDisabled(requestReturnToStockHome = false)
            RuntimeGuardState.onExternalStateChanged?.invoke()
        }
    }
}
