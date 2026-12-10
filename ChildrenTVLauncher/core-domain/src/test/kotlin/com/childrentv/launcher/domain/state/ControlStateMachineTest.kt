package com.childrentv.launcher.domain.state

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ControlStateMachineTest {
    @Test
    fun `transitions from disabled to provisioning to enabled when all prechecks pass`() {
        val machine = ControlStateMachine()
        assertEquals(ControlState.DISABLED, machine.state)

        machine.beginProvisioning()
        assertEquals(ControlState.PROVISIONING, machine.state)

        val result =
            machine.completeEnable(
                AdmissionPrecheck(
                    isNativeDefaultHome = true,
                    isAccessibilityActive = true,
                    isPasswordConfigured = true,
                    isExternalRecoveryVerified = true,
                ),
            )
        assertEquals(EnableControlResult.Enabled, result)
        assertEquals(ControlState.ENABLED, machine.state)
    }

    @Test
    fun `blocks enablement and reports all missing admission requirements`() {
        val machine = ControlStateMachine(ControlState.PROVISIONING)
        val result =
            machine.completeEnable(
                AdmissionPrecheck(
                    isNativeDefaultHome = false,
                    isAccessibilityActive = false,
                    isPasswordConfigured = true,
                    isExternalRecoveryVerified = false,
                ),
            )
        assertTrue(result is EnableControlResult.Blocked)
        val blocked = result as EnableControlResult.Blocked
        assertEquals(
            listOf(
                AdmissionFailureReason.DEFAULT_HOME_NOT_HELD,
                AdmissionFailureReason.ACCESSIBILITY_NOT_ACTIVE,
                AdmissionFailureReason.EXTERNAL_RECOVERY_NOT_VERIFIED,
            ),
            blocked.reasons,
        )
        assertEquals(ControlState.PROVISIONING, machine.state)
    }

    @Test
    fun `rollback returns provisioning state cleanly to disabled`() {
        val machine = ControlStateMachine(ControlState.PROVISIONING)
        assertEquals(ControlState.DISABLED, machine.rollbackToDisabled())
        assertEquals(ControlState.DISABLED, machine.state)
    }
}
