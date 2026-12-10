package com.childrentv.launcher.launcher

import com.childrentv.launcher.domain.state.AdmissionFailureReason
import com.childrentv.launcher.domain.state.ControlState
import com.childrentv.launcher.domain.state.EnableControlResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for P1-2: completeEnable precheck failure must immediately roll back
 * temporary PROVISIONING Home alias takeover to DISABLED (DEC-013 P6-3).
 */
class HomeSwitchManagerRollbackTest {
    @Test
    fun precheckFailureDuringProvisioningRollsBackTemporaryHomeAliasAndReturnsStockHome() {
        val platform = FakeHomeSwitchPlatform()
        val manager = HomeSwitchManager(platform)

        // Step 1: Begin provisioning enables HomeLauncherAlias and marks provisioningPending.
        assertEquals(ControlState.PROVISIONING, manager.beginProvisioning())
        assertTrue(platform.aliasEnabled)
        assertTrue(platform.provisioningPendingState)

        // User selects our app as default Home during onboarding, but accessibility is still off.
        platform.resolvedHomePackage = SELF_PACKAGE

        // Step 2: completeEnable fails precheck -> must roll back temporary Home takeover immediately.
        val result =
            manager.completeEnable(
                isAccessibilityActive = false,
                isPasswordConfigured = true,
                isExternalRecoveryVerified = true,
            )

        assertTrue(result is EnableControlResult.Blocked)
        assertTrue(
            (result as EnableControlResult.Blocked).reasons.contains(AdmissionFailureReason.ACCESSIBILITY_NOT_ACTIVE),
        )
        assertEquals(ControlState.DISABLED, manager.currentControlState)
        assertFalse(platform.aliasEnabled)
        assertFalse(platform.provisioningPendingState)
        assertFalse(platform.controlEnabled)
        assertEquals(1, platform.returnToStockHomeCalls)
        assertEquals(0, platform.startServiceCalls)
    }

    private class FakeHomeSwitchPlatform : HomeSwitchPlatform {
        var aliasEnabled: Boolean = false
        var resolvedHomePackage: String? = "com.android.tv.launcher"
        var controlEnabled: Boolean = false
        var provisioningPendingState: Boolean = false
        var startServiceCalls: Int = 0
        var stopServiceCalls: Int = 0
        var returnToStockHomeCalls: Int = 0

        override fun inspectHomeStatus(): HomeTakeoverStatus =
            HomeTakeoverStatus(
                isAliasEnabled = aliasEnabled,
                resolvedHomePackage = resolvedHomePackage,
                isRoleHomeHeld = resolvedHomePackage == SELF_PACKAGE,
                isNativeDefaultHome = aliasEnabled && resolvedHomePackage == SELF_PACKAGE,
            )

        override fun setHomeAliasEnabled(enabled: Boolean) {
            aliasEnabled = enabled
            if (!enabled && resolvedHomePackage == SELF_PACKAGE) {
                resolvedHomePackage = "com.android.tv.launcher"
            }
        }

        override fun isControlEnabledFlag(): Boolean = controlEnabled

        override fun setControlEnabledFlag(enabled: Boolean) {
            controlEnabled = enabled
        }

        override fun isProvisioningPending(): Boolean = provisioningPendingState

        override fun setProvisioningPending(pending: Boolean) {
            provisioningPendingState = pending
        }

        override fun setUsageMonitorRunning(running: Boolean) {
            if (running) startServiceCalls++ else stopServiceCalls++
        }

        override fun clearCrashGuardSilence() = Unit

        override fun openSystemHomeSettings(): Boolean = true

        override fun requestReturnToStockHome(): Boolean {
            returnToStockHomeCalls++
            return true
        }
    }

    companion object {
        private const val SELF_PACKAGE = "com.childrentv.launcher"
    }
}
