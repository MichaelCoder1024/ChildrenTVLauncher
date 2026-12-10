package com.childrentv.launcher.domain.state

import com.childrentv.launcher.domain.model.ChildUsageState
import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.LockReason
import com.childrentv.launcher.domain.model.UsageSnapshot
import com.childrentv.launcher.domain.model.WeeklyTimeRules

/** 儿童可用性策略评估输入快照（由上层注入当前星期、分钟与秒，不直接读取系统时钟）。 */
data class PolicyEvaluationInput(
    val controlState: ControlState,
    val identityState: IdentityState,
    val coreCapabilityValid: Boolean,
    val activeLockByParent: Boolean,
    val rules: WeeklyTimeRules,
    val tempGrant: DailyTempGrant,
    val usageSnapshot: UsageSnapshot,
    val dayOfWeek: Int,
    val currentMinuteOfDay: Int,
    val currentSecondWithinMinute: Int = 0,
)

/** 儿童可用性策略评估输出：包含最终使用态及双限制取较小值后的有效剩余秒数。 */
data class PolicyEvaluation(
    val usageState: ChildUsageState,
    val effectiveRemainingSeconds: Int?,
    val quotaRemainingSeconds: Int?,
    val windowRemainingSeconds: Int?,
)

/**
 * 纯领域儿童可用性判定引擎，严格按固定优先级求值（00_PROJECT.md §5、DEC-008、DEC-010）：
 * 1. 核心管控能力有效；
 * 2. 无家长主动锁定（不受今日不限时、次日或重启影响）；
 * 3. 开启时段限制时，系统墙钟未异常且处于当日允许时间段内；
 * 4. 开启每日额度限制时，当日剩余额度大于 0。
 */
class UsagePolicyEngine {
    /** 根据当前状态与规则快照计算儿童可用状态与有效剩余时间。 */
    fun evaluate(input: PolicyEvaluationInput): PolicyEvaluation =
        when {
            !input.coreCapabilityValid -> locked(LockReason.CAPABILITY_INVALID)
            input.activeLockByParent -> locked(LockReason.PARENT_ACTIVE_LOCK)
            else -> evaluateTimeRules(input)
        }

    private fun evaluateTimeRules(input: PolicyEvaluationInput): PolicyEvaluation {
        val daySchedule = input.rules.scheduleForDay(input.dayOfWeek)
        val grantMatchesDate = input.tempGrant.dateIso == input.usageSnapshot.dateIso
        val unlimited = grantMatchesDate && input.tempGrant.unlimitedToday
        val windowExempt = grantMatchesDate && input.tempGrant.windowExempt
        val windowActive = input.rules.windowEnabled && !unlimited && !windowExempt
        val quotaActive = input.rules.quotaEnabled && !unlimited

        val windowResult = evaluateWindow(input, daySchedule, windowActive)
        if (windowResult.lockedEvaluation != null) {
            return windowResult.lockedEvaluation
        }

        val quotaRemainingSec =
            if (quotaActive) {
                val extraMinutes = if (grantMatchesDate) input.tempGrant.extraQuotaMinutes else 0
                val totalAllowedSec =
                    (daySchedule.dailyQuotaMinutes + extraMinutes).coerceAtLeast(0) * SECONDS_PER_MINUTE
                (totalAllowedSec - input.usageSnapshot.usedSeconds).coerceAtLeast(0)
            } else {
                null
            }

        return if (quotaRemainingSec != null && quotaRemainingSec <= 0) {
            PolicyEvaluation(
                usageState = ChildUsageState.Locked(LockReason.DAILY_QUOTA_EXHAUSTED),
                effectiveRemainingSeconds = 0,
                quotaRemainingSeconds = 0,
                windowRemainingSeconds = windowResult.remainingSeconds,
            )
        } else {
            val effectiveRemaining = listOfNotNull(quotaRemainingSec, windowResult.remainingSeconds).minOrNull()
            PolicyEvaluation(
                usageState = ChildUsageState.Allowed,
                effectiveRemainingSeconds = effectiveRemaining,
                quotaRemainingSeconds = quotaRemainingSec,
                windowRemainingSeconds = windowResult.remainingSeconds,
            )
        }
    }

    private fun evaluateWindow(
        input: PolicyEvaluationInput,
        daySchedule: com.childrentv.launcher.domain.model.DaySchedule,
        windowActive: Boolean,
    ): WindowCheckResult =
        when {
            !windowActive -> WindowCheckResult(remainingSeconds = null, lockedEvaluation = null)
            input.usageSnapshot.clockTampered ->
                WindowCheckResult(remainingSeconds = null, lockedEvaluation = locked(LockReason.SYSTEM_CLOCK_TAMPERED))
            else -> {
                val activeWindow = daySchedule.windows.firstOrNull { it.contains(input.currentMinuteOfDay) }
                if (activeWindow == null) {
                    val nextStart =
                        daySchedule.windows
                            .filter { it.startMinute > input.currentMinuteOfDay }
                            .minOfOrNull { it.startMinute }
                    WindowCheckResult(
                        remainingSeconds = 0,
                        lockedEvaluation =
                            PolicyEvaluation(
                                usageState = ChildUsageState.Locked(LockReason.OUTSIDE_TIME_WINDOW, nextStart),
                                effectiveRemainingSeconds = 0,
                                quotaRemainingSeconds = null,
                                windowRemainingSeconds = 0,
                            ),
                    )
                } else {
                    val remainingMinutes = activeWindow.endMinute - input.currentMinuteOfDay
                    val remainingSec =
                        (remainingMinutes * SECONDS_PER_MINUTE - input.currentSecondWithinMinute).coerceAtLeast(0)
                    WindowCheckResult(remainingSeconds = remainingSec, lockedEvaluation = null)
                }
            }
        }

    private data class WindowCheckResult(
        val remainingSeconds: Int?,
        val lockedEvaluation: PolicyEvaluation?,
    )

    private fun locked(reason: LockReason): PolicyEvaluation =
        PolicyEvaluation(
            usageState = ChildUsageState.Locked(reason),
            effectiveRemainingSeconds = 0,
            quotaRemainingSeconds = null,
            windowRemainingSeconds = null,
        )

    companion object {
        private const val SECONDS_PER_MINUTE = 60
    }
}
