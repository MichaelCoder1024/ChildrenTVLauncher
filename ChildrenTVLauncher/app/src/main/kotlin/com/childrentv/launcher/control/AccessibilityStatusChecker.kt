package com.childrentv.launcher.control

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * 无障碍管控服务存活检测与系统设置跳转工具（REQ-002、REQ-050）。
 *
 * 严格准入下同时校验“系统无障碍开关已启用”且“服务进程已实际绑定连接”，
 * 避免系统设置仍勾选但后台服务已失活时误判为可用。
 */
object AccessibilityStatusChecker {
    /** 检查系统 `ENABLED_ACCESSIBILITY_SERVICES` 中是否包含本应用无障碍服务组件。 */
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

    /** 仅当系统设置已开启且无障碍服务实例已实际连接时返回 `true`。 */
    fun isServiceActive(context: Context): Boolean =
        GuardAccessibilityService.isConnected.value && isServiceEnabledInSettings(context)

    /** 跳转至系统无障碍设置页供家长手动开启。 */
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
