package com.childrentv.launcher.domain.state

/**
 * Snapshot of mandatory admission checks required before enabling children control (REQ-002/005/050, DEC-013).
 */
data class AdmissionPrecheck(
    val isNativeDefaultHome: Boolean,
    val isAccessibilityActive: Boolean,
    val isPasswordConfigured: Boolean,
    val isExternalRecoveryVerified: Boolean,
) {
    val missingRequirements: List<AdmissionFailureReason>
        get() =
            buildList {
                if (!isNativeDefaultHome) add(AdmissionFailureReason.DEFAULT_HOME_NOT_HELD)
                if (!isAccessibilityActive) add(AdmissionFailureReason.ACCESSIBILITY_NOT_ACTIVE)
                if (!isPasswordConfigured) add(AdmissionFailureReason.PASSWORD_NOT_CONFIGURED)
                if (!isExternalRecoveryVerified) add(AdmissionFailureReason.EXTERNAL_RECOVERY_NOT_VERIFIED)
            }

    val isPassed: Boolean
        get() = missingRequirements.isEmpty()
}

enum class AdmissionFailureReason {
    DEFAULT_HOME_NOT_HELD,
    ACCESSIBILITY_NOT_ACTIVE,
    PASSWORD_NOT_CONFIGURED,
    EXTERNAL_RECOVERY_NOT_VERIFIED,
}

sealed interface EnableControlResult {
    data object Enabled : EnableControlResult

    data class Blocked(
        val reasons: List<AdmissionFailureReason>,
    ) : EnableControlResult
}

/**
 * Pure domain state machine for DISABLED -> PROVISIONING -> ENABLED lifecycle (DEC-013 P6-3).
 */
class ControlStateMachine(
    initialState: ControlState = ControlState.DISABLED,
) {
    var state: ControlState = initialState
        private set

    fun beginProvisioning(): ControlState {
        if (state == ControlState.DISABLED) {
            state = ControlState.PROVISIONING
        }
        return state
    }

    fun completeEnable(precheck: AdmissionPrecheck): EnableControlResult {
        if (!precheck.isPassed) {
            return EnableControlResult.Blocked(precheck.missingRequirements)
        }
        state = ControlState.ENABLED
        return EnableControlResult.Enabled
    }

    fun rollbackToDisabled(): ControlState {
        state = ControlState.DISABLED
        return state
    }

    fun disableControl(): ControlState {
        state = ControlState.DISABLED
        return state
    }
}
