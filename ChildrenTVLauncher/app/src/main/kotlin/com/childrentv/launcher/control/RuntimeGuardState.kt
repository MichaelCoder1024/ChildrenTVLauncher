package com.childrentv.launcher.control

import java.util.concurrent.atomic.AtomicReference

/**
 * UI、计时服务与无障碍管控服务之间共享的运行时管控状态。
 *
 * 强制执行单会话防跨跳规则（REQ-044、REQ-045）：儿童态仅允许当前从 P02 桌面显式启动的
 * 单个目标包名（[allowedActivePackage]）驻留前台，返回桌面或进入锁定态后立即清空。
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

    /** 记录当前从儿童桌面合法启动的单个第三方应用包名。 */
    fun setAllowedActivePackage(packageName: String?) {
        allowedActivePkg.set(packageName)
    }

    /** 获取当前已授权的单个活跃第三方包名。 */
    fun getAllowedActivePackage(): String? = allowedActivePkg.get()

    /** 清空活跃第三方会话（返回儿童桌面或到期强制锁定时调用）。 */
    fun clearAllowedActivePackage() {
        allowedActivePkg.set(null)
    }

    /**
     * 判断当前前台窗口包名在儿童态下是否允许停留（REQ-044～048、DEC-009）：
     * - 始终放行本桌面自身及最小必要系统组件（输入法、系统 UI、权限弹窗）；
     * - 家长模式下放行管理跳转；
     * - 儿童锁定态拦截所有第三方包名；
     * - 儿童允许态仅放行本次从 P02 启动的单个 [allowedActivePackage]（禁止白名单 A 跳白名单 B）。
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
