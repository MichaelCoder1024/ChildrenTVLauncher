package com.childrentv.launcher.control

import java.util.concurrent.atomic.AtomicReference

/**
 * Shared runtime guard state synchronized between UI, UsageMonitorService, and GuardAccessibilityService.
 *
 * Enforces single-session anti-cross-jump (REQ-017): only the single package explicitly launched from
 * P02 ([allowedActivePackage]) is permitted in foreground until the child returns to P02 or gets locked.
 */
object RuntimeGuardState {
    private val allowedActivePkg = AtomicReference<String?>(null)

    @Volatile
    var isParentMode: Boolean = false

    @Volatile
    var isChildLocked: Boolean = false

    @Volatile
    var configurableBlockedKeyCodes: Set<Int> = emptySet()

    @Volatile
    var onExternalStateChanged: (() -> Unit)? = null

    @Volatile
    var onForceExitParentMode: (() -> Unit)? = null

    fun setAllowedActivePackage(packageName: String?) {
        allowedActivePkg.set(packageName)
    }

    fun getAllowedActivePackage(): String? = allowedActivePkg.get()

    fun clearAllowedActivePackage() {
        allowedActivePkg.set(null)
    }

    /**
     * Pure decision rule for whether a foreground window package is permitted in child mode.
     *
     * Rules (REQ-017, REQ-044..048, DEC-009):
     * - Always permits self launcher package and minimal essential system components (IME / volume / permission).
     * - In parent mode, permits management transitions.
     * - When locked, blocks ALL 3rd-party packages.
     * - When allowed, permits ONLY the single [allowedActivePackage] launched from P02 (blocks A -> B jump).
     */
    fun isForegroundPackagePermitted(
        packageName: String,
        selfPackage: String,
    ): Boolean =
        when {
            packageName == selfPackage -> true
            isParentMode -> true
            packageName in MINIMAL_SYSTEM_EXCEPTIONS -> true
            isChildLocked -> false
            else -> packageName == allowedActivePkg.get()
        }

    fun resetForTest() {
        allowedActivePkg.set(null)
        isParentMode = false
        isChildLocked = false
        configurableBlockedKeyCodes = emptySet()
        onExternalStateChanged = null
        onForceExitParentMode = null
    }

    private val MINIMAL_SYSTEM_EXCEPTIONS =
        setOf(
            "com.android.systemui",
            "com.android.inputmethod.latin",
            "com.google.android.inputmethod.latin",
            "com.baidu.input_tv",
            "com.sohu.inputmethod.sogou.tv",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
        )
}
