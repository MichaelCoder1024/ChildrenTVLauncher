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
 * Detailed snapshot of native default Home status (DEC-013 Option A).
 */
data class HomeTakeoverStatus(
    val isAliasEnabled: Boolean,
    val resolvedHomePackage: String?,
    val isRoleHomeHeld: Boolean?,
    val isNativeDefaultHome: Boolean,
)

/**
 * Platform seam for HomeSwitchManager so precheck failure rollback and provisioning transactions
 * can be verified deterministically in JVM regression tests.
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
 * Manages HomeLauncherAlias enable/disable, native default Home verification (DEC-013 Option A),
 * transactional PROVISIONING enablement, and automatic rollbackToDisabled() (DEC-013 P6-3).
 *
 * NEVER disables or modifies the stock TV launcher package.
 */
class HomeSwitchManager(
    private val platform: HomeSwitchPlatform,
) {
    constructor(context: Context) : this(AndroidHomeSwitchPlatform(context))

    private val stateMachine = ControlStateMachine(initialState = readPersistedControlState())

    val currentControlState: ControlState
        get() = stateMachine.state

    fun inspectHomeStatus(): HomeTakeoverStatus = platform.inspectHomeStatus()

    /**
     * Enters PROVISIONING state: marks rollback flag and temporarily enables HomeLauncherAlias
     * so the user can select this launcher as the TV's default Home.
     */
    fun beginProvisioning(): ControlState {
        platform.setProvisioningPending(true)
        platform.setControlEnabledFlag(false)
        platform.setHomeAliasEnabled(true)
        return stateMachine.beginProvisioning()
    }

    /**
     * Transactional enablement (DEC-013 P6-3):
     * 1) Verify all mandatory admission checks (including DEC-013 Option A native default Home);
     *    if precheck fails during PROVISIONING or while alias is enabled, roll back immediately!
     * 2) Start UsageMonitorService;
     * 3) Persist controlEnabled = true & clear provisioningPending;
     * 4) Activate accessibility guard.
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
     * Cleanly rolls back an incomplete PROVISIONING or failed enablement back to DISABLED.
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
     * Explicit parent-triggered disable control (REQ-052).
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
     * Called on startup: if a previous PROVISIONING session terminated unexpectedly before completion,
     * immediately roll back to DISABLED so no half-taken Home alias remains.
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
