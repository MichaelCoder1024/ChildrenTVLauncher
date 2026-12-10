package com.childrentv.launcher.domain.state

/**
 * 正式启用儿童管控前的四项强制准入检查快照（REQ-002、REQ-005、REQ-050、DEC-013）。
 *
 * @property isNativeDefaultHome 本应用是否已成为系统原生默认桌面。
 * @property isAccessibilityActive 无障碍守护服务是否已开启且处于连接状态。
 * @property isPasswordConfigured 是否已配置 4～8 位家长方向键密码。
 * @property isExternalRecoveryVerified 是否已通过 ADB 实测验证外部紧急恢复链路。
 */
data class AdmissionPrecheck(
    val isNativeDefaultHome: Boolean,
    val isAccessibilityActive: Boolean,
    val isPasswordConfigured: Boolean,
    val isExternalRecoveryVerified: Boolean,
) {
    /** 当前尚未满足的必检项列表。 */
    val missingRequirements: List<AdmissionFailureReason>
        get() =
            buildList {
                if (!isNativeDefaultHome) add(AdmissionFailureReason.DEFAULT_HOME_NOT_HELD)
                if (!isAccessibilityActive) add(AdmissionFailureReason.ACCESSIBILITY_NOT_ACTIVE)
                if (!isPasswordConfigured) add(AdmissionFailureReason.PASSWORD_NOT_CONFIGURED)
                if (!isExternalRecoveryVerified) add(AdmissionFailureReason.EXTERNAL_RECOVERY_NOT_VERIFIED)
            }

    /** 是否全部必检项均已通过。 */
    val isPassed: Boolean
        get() = missingRequirements.isEmpty()
}

/**
 * 启用管控准入检查失败的具体原因。
 */
enum class AdmissionFailureReason {
    DEFAULT_HOME_NOT_HELD,
    ACCESSIBILITY_NOT_ACTIVE,
    PASSWORD_NOT_CONFIGURED,
    EXTERNAL_RECOVERY_NOT_VERIFIED,
}

/**
 * 尝试完成启用管控的结果。
 */
sealed interface EnableControlResult {
    /** 准入检查全部通过，已切换至 [ControlState.ENABLED]。 */
    data object Enabled : EnableControlResult

    /** 准入检查未通过，携带缺失项列表并阻断启用。 */
    data class Blocked(
        val reasons: List<AdmissionFailureReason>,
    ) : EnableControlResult
}

/**
 * 纯领域层的管控生命周期状态机，负责管理 `DISABLED -> PROVISIONING -> ENABLED` 状态流转与回滚（DEC-013 P6-3）。
 */
class ControlStateMachine(
    initialState: ControlState = ControlState.DISABLED,
) {
    /** 当前管控状态。 */
    var state: ControlState = initialState
        private set

    /** 从 [ControlState.DISABLED] 进入 [ControlState.PROVISIONING] 引导准备阶段。 */
    fun beginProvisioning(): ControlState {
        if (state == ControlState.DISABLED) {
            state = ControlState.PROVISIONING
        }
        return state
    }

    /** 校验准入快照，全部通过后切换至 [ControlState.ENABLED]，否则保持当前状态并返回阻断原因。 */
    fun completeEnable(precheck: AdmissionPrecheck): EnableControlResult {
        if (!precheck.isPassed) {
            return EnableControlResult.Blocked(precheck.missingRequirements)
        }
        state = ControlState.ENABLED
        return EnableControlResult.Enabled
    }

    /** 引导中途放弃或异常时无残留回滚至 [ControlState.DISABLED]。 */
    fun rollbackToDisabled(): ControlState {
        state = ControlState.DISABLED
        return state
    }

    /** 家长主动解除管控，将状态切回 [ControlState.DISABLED]。 */
    fun disableControl(): ControlState {
        state = ControlState.DISABLED
        return state
    }
}
