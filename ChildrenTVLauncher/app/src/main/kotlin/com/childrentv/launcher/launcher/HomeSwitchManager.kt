package com.childrentv.launcher.launcher

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.childrentv.launcher.control.GuardAccessibilityService
import com.childrentv.launcher.data.CrashGuard
import com.childrentv.launcher.domain.state.AdmissionFailureReason
import com.childrentv.launcher.domain.state.AdmissionPrecheck
import com.childrentv.launcher.domain.state.ControlState
import com.childrentv.launcher.domain.state.ControlStateMachine
import com.childrentv.launcher.domain.state.EnableControlResult
import com.childrentv.launcher.timing.UsageMonitorService

/**
 * 系统原生默认桌面接管状态快照（DEC-013 方案 A）。
 *
 * @property isAliasEnabled `HomeLauncherAlias` 组件是否已启用。
 * @property resolvedHomePackage 当前系统 `CATEGORY_HOME` 解析到的默认桌面包名。
 * @property isRoleHomeHeld Android 10+ `ROLE_HOME` 持有状态（仅供参考，不单独作为判定依据）。
 * @property isNativeDefaultHome 是否已真正确立为原生默认桌面（别名启用且默认包名为本应用）。
 */
data class HomeTakeoverStatus(
    val isAliasEnabled: Boolean,
    val resolvedHomePackage: String?,
    val isRoleHomeHeld: Boolean?,
    val isNativeDefaultHome: Boolean,
)

/**
 * [HomeSwitchManager] 的平台抽象边界，便于在 JVM 单元测试中确定性验证准入失败回滚与事务启用逻辑。
 */
interface HomeSwitchPlatform {
    fun inspectHomeStatus(): HomeTakeoverStatus

    fun setHomeAliasEnabled(enabled: Boolean)

    fun isControlEnabledFlag(): Boolean

    fun setControlEnabledFlag(enabled: Boolean)

    fun isProvisioningPending(): Boolean

    fun setProvisioningPending(pending: Boolean)

    fun setUsageMonitorRunning(running: Boolean)

    fun clearCrashGuardSilence()

    fun openSystemHomeSettings(): Boolean

    fun requestReturnToStockHome(): Boolean
}

class AndroidHomeSwitchPlatform(
    private val context: Context,
) : HomeSwitchPlatform {
    private val homeAliasComponent = ComponentName(context.packageName, HOME_ALIAS_CLASS)

    override fun inspectHomeStatus(): HomeTakeoverStatus {
        val aliasEnabled =
            context.packageManager.getComponentEnabledSetting(homeAliasComponent) ==
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val resolvedPkg = resolveDefaultHomePackage()
        val roleHeld =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME)
            } else {
                null
            }
        return HomeTakeoverStatus(
            isAliasEnabled = aliasEnabled,
            resolvedHomePackage = resolvedPkg,
            isRoleHomeHeld = roleHeld,
            isNativeDefaultHome = aliasEnabled && resolvedPkg == context.packageName,
        )
    }

    override fun setHomeAliasEnabled(enabled: Boolean) {
        val newState =
            if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
        context.packageManager.setComponentEnabledSetting(
            homeAliasComponent,
            newState,
            PackageManager.DONT_KILL_APP,
        )
    }

    override fun isControlEnabledFlag(): Boolean = CrashGuard.isControlEnabledFlag(context)

    override fun setControlEnabledFlag(enabled: Boolean) = CrashGuard.setControlEnabledFlag(context, enabled)

    override fun isProvisioningPending(): Boolean = CrashGuard.isProvisioningPending(context)

    override fun setProvisioningPending(pending: Boolean) = CrashGuard.setProvisioningPending(context, pending)

    override fun setUsageMonitorRunning(running: Boolean) {
        if (running) UsageMonitorService.start(context) else UsageMonitorService.stop(context)
    }

    override fun clearCrashGuardSilence() = GuardAccessibilityService.clearCrashGuardSilence()

    override fun openSystemHomeSettings(): Boolean {
        val intent = Intent(Settings.ACTION_HOME_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override fun requestReturnToStockHome(): Boolean {
        val homeIntent =
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        return runCatching {
            context.startActivity(homeIntent)
            true
        }.getOrDefault(false)
    }

    private fun resolveDefaultHomePackage(): String? {
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME) }
        val resolveInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        return resolveInfo?.activityInfo?.packageName
    }

    companion object {
        private const val HOME_ALIAS_CLASS = "com.childrentv.launcher.launcher.HomeLauncherAlias"
    }
}

/**
 * 管理 `HomeLauncherAlias` 启停、原生默认桌面判定（DEC-013 方案 A）、事务式引导启用及自动回滚（DEC-013 P6-3）。
 *
 * 严格遵守路线 B 边界：绝不禁用或修改电视原厂桌面包。
 */
class HomeSwitchManager(
    private val platform: HomeSwitchPlatform,
) {
    constructor(context: Context) : this(AndroidHomeSwitchPlatform(context))

    private val stateMachine = ControlStateMachine(initialState = readPersistedControlState())

    val currentControlState: ControlState
        get() = stateMachine.state

    /** 检查当前原生默认桌面接管状态。 */
    fun inspectHomeStatus(): HomeTakeoverStatus = platform.inspectHomeStatus()

    /**
     * 进入 [ControlState.PROVISIONING] 阶段：记录未完成引导标记并临时启用 `HomeLauncherAlias`，
     * 以便家长在系统设置中将本应用设为默认桌面。
     */
    fun beginProvisioning(): ControlState {
        platform.setProvisioningPending(true)
        platform.setControlEnabledFlag(false)
        platform.setHomeAliasEnabled(true)
        return stateMachine.beginProvisioning()
    }

    /**
     * 事务式正式启用儿童管控（DEC-013 P6-3）：
     * 1) 校验四项必检准入项，任一未通过且处于临时接管态时立即执行 [rollbackToDisabled]；
     * 2) 启动 `UsageMonitorService`；
     * 3) 持久化 `controlEnabled = true` 并清除 `provisioningPending`；
     * 4) 解除崩溃保护静默标记。
     */
    fun completeEnable(
        isAccessibilityActive: Boolean,
        isPasswordConfigured: Boolean,
        isExternalRecoveryVerified: Boolean,
    ): EnableControlResult {
        val homeStatus = inspectHomeStatus()
        val precheck =
            AdmissionPrecheck(
                isNativeDefaultHome = homeStatus.isNativeDefaultHome,
                isAccessibilityActive = isAccessibilityActive,
                isPasswordConfigured = isPasswordConfigured,
                isExternalRecoveryVerified = isExternalRecoveryVerified,
            )
        val result = stateMachine.completeEnable(precheck)
        return if (result !is EnableControlResult.Enabled) {
            val hasTemporaryTakeover =
                stateMachine.state == ControlState.PROVISIONING ||
                    homeStatus.isAliasEnabled ||
                    platform.isProvisioningPending()
            if (hasTemporaryTakeover) {
                rollbackToDisabled(requestReturnToStockHome = homeStatus.isNativeDefaultHome)
            }
            result
        } else {
            val started =
                runCatching {
                    platform.setUsageMonitorRunning(true)
                    platform.setControlEnabledFlag(true)
                    platform.setProvisioningPending(false)
                    platform.clearCrashGuardSilence()
                    true
                }.getOrDefault(false)
            if (started) {
                EnableControlResult.Enabled
            } else {
                rollbackToDisabled(requestReturnToStockHome = homeStatus.isNativeDefaultHome)
                EnableControlResult.Blocked(listOf(AdmissionFailureReason.DEFAULT_HOME_NOT_HELD))
            }
        }
    }

    /**
     * 将未完成的引导或失败的启用操作无残留回滚至 [ControlState.DISABLED]。
     */
    fun rollbackToDisabled(requestReturnToStockHome: Boolean = false) {
        val wasHeldBySelf = inspectHomeStatus().isNativeDefaultHome
        runCatching { platform.setUsageMonitorRunning(false) }
        platform.setControlEnabledFlag(false)
        platform.setProvisioningPending(false)
        platform.setHomeAliasEnabled(false)
        stateMachine.rollbackToDisabled()
        if (requestReturnToStockHome || wasHeldBySelf) {
            platform.requestReturnToStockHome()
        }
    }

    /**
     * 家长主动解除管控并立即切换回电视原厂桌面（REQ-052）。
     */
    fun disableControlAndReturnHome() {
        runCatching { platform.setUsageMonitorRunning(false) }
        platform.setControlEnabledFlag(false)
        platform.setProvisioningPending(false)
        platform.setHomeAliasEnabled(false)
        stateMachine.disableControl()
        platform.requestReturnToStockHome()
    }

    /**
     * 应用启动时检查上一次引导是否中途异常退出；若是，立即自动回滚至 [ControlState.DISABLED]，避免残留半接管状态。
     */
    fun rollbackUnfinishedProvisioningIfNeeded(): Boolean =
        if (platform.isProvisioningPending() && !platform.isControlEnabledFlag()) {
            rollbackToDisabled(requestReturnToStockHome = false)
            true
        } else {
            false
        }

    fun openSystemHomeSettings(): Boolean = platform.openSystemHomeSettings()

    private fun readPersistedControlState(): ControlState =
        when {
            platform.isControlEnabledFlag() -> ControlState.ENABLED
            platform.isProvisioningPending() -> ControlState.PROVISIONING
            else -> ControlState.DISABLED
        }
}
