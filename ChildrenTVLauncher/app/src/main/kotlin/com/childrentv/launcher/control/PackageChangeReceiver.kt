package com.childrentv.launcher.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.childrentv.launcher.app.LauncherApplication

/**
 * Cleans up uninstalled apps from desktop slots without touching slots during app updates (REQ-016).
 */
class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context?,
        intent: Intent?,
    ) {
        val pkg =
            extractUninstalledPackage(
                action = intent?.action,
                schemeSpecificPart = intent?.data?.schemeSpecificPart,
                isReplacing = intent?.getBooleanExtra(Intent.EXTRA_REPLACING, false) ?: false,
            )
        val container = (context?.applicationContext as? LauncherApplication)?.container
        if (pkg != null && container != null) {
            val current = container.configStore.load()
            val updatedSlots = container.slotLayoutEngine.removePackageIfPresent(current.slots, pkg)
            if (updatedSlots != current.slots) {
                container.configStore.save(current.copy(slots = updatedSlots))
                if (RuntimeGuardState.getAllowedActivePackage() == pkg) {
                    RuntimeGuardState.clearAllowedActivePackage()
                }
                RuntimeGuardState.onExternalStateChanged?.invoke()
            }
        }
    }

    companion object {
        fun extractUninstalledPackage(
            action: String?,
            schemeSpecificPart: String?,
            isReplacing: Boolean,
        ): String? =
            when {
                action != Intent.ACTION_PACKAGE_FULLY_REMOVED -> null
                isReplacing -> null
                schemeSpecificPart.isNullOrBlank() -> null
                else -> schemeSpecificPart
            }
    }
}
