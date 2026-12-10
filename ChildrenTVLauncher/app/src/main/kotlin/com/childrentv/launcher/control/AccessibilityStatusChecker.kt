package com.childrentv.launcher.control

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Checks whether [GuardAccessibilityService] is both enabled in Settings.Secure and actively bound.
 */
object AccessibilityStatusChecker {
    fun isServiceEnabledInSettings(context: Context): Boolean {
        val enabledServices =
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ) ?: return false
        val expected = ComponentName(context, GuardAccessibilityService::class.java).flattenToString()
        val expectedShort = ComponentName(context, GuardAccessibilityService::class.java).flattenToShortString()
        return enabledServices
            .split(':')
            .any { entry ->
                entry.equals(expected, ignoreCase = true) ||
                    entry.equals(expectedShort, ignoreCase = true)
            }
    }

    fun isServiceActive(context: Context): Boolean =
        GuardAccessibilityService.isConnected.value || isServiceEnabledInSettings(context)

    fun openAccessibilitySettings(context: Context): Boolean =
        runCatching {
            val intent =
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
}
