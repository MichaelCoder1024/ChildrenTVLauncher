package com.childrentv.launcher.domain.state

import com.childrentv.launcher.domain.model.ChildUsageState
import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.DaySchedule
import com.childrentv.launcher.domain.model.LockReason
import com.childrentv.launcher.domain.model.UsageSnapshot
import com.childrentv.launcher.domain.model.WeeklyTimeRules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class IdentityAndUsagePolicyTest {
    private val policyEngine = UsagePolicyEngine()

    @Test
    fun `identity state machine auto exits after configured idle timeout and rejects invalid timeout`() {
        val identity = IdentityStateMachine(idleTimeoutMinutes = 999)
        assertEquals(5, identity.idleTimeoutMinutes)
        assertEquals(IdentityState.CHILD, identity.state)

        identity.updateIdleTimeoutMinutes(3)
        identity.enterParentMode(nowElapsedMs = 10_000L)
        assertEquals(IdentityState.PARENT, identity.state)
        assertFalse(identity.checkIdleTimeout(nowElapsedMs = 10_000L + 179_000L))

        identity.recordUserInteraction(nowElapsedMs = 100_000L)
        assertFalse(identity.checkIdleTimeout(nowElapsedMs = 200_000L))
        assertTrue(identity.checkIdleTimeout(nowElapsedMs = 280_000L))
        assertEquals(IdentityState.CHILD, identity.state)
    }

    @Test
    fun `parent active lock overrides unlimited today and has higher priority than time rules`() {
        val eval =
            policyEngine.evaluate(
                PolicyEvaluationInput(
                    controlState = ControlState.ENABLED,
                    identityState = IdentityState.CHILD,
                    coreCapabilityValid = true,
                    activeLockByParent = true,
                    rules = WeeklyTimeRules(quotaEnabled = true, windowEnabled = true),
                    tempGrant = DailyTempGrant(dateIso = "2026-12-10", unlimitedToday = true),
                    usageSnapshot = UsageSnapshot(dateIso = "2026-12-10", usedSeconds = 0),
                    dayOfWeek = 4,
                    currentMinuteOfDay = 1140,
                ),
            )
        assertEquals(ChildUsageState.Locked(LockReason.PARENT_ACTIVE_LOCK), eval.usageState)
    }

    @Test
    fun `capability invalid overrides parent active lock`() {
        val eval =
            policyEngine.evaluate(
                PolicyEvaluationInput(
                    controlState = ControlState.ENABLED,
                    identityState = IdentityState.CHILD,
                    coreCapabilityValid = false,
                    activeLockByParent = true,
                    rules = WeeklyTimeRules(),
                    tempGrant = DailyTempGrant(dateIso = "2026-12-10"),
                    usageSnapshot = UsageSnapshot(dateIso = "2026-12-10"),
                    dayOfWeek = 4,
                    currentMinuteOfDay = 1140,
                ),
            )
        assertEquals(ChildUsageState.Locked(LockReason.CAPABILITY_INVALID), eval.usageState)
    }

    @Test
    fun `computes minimum effective remaining seconds when both quota and window are enabled`() {
        val rules =
            WeeklyTimeRules(
                quotaEnabled = true,
                windowEnabled = true,
                days =
                    mapOf(
                        4 to
                            DaySchedule(
                                dailyQuotaMinutes = 60,
                                windows = listOf(DailyTimeWindow(startMinute = 1080, endMinute = 1110)),
                            ),
                    ),
            )
        val eval =
            policyEngine.evaluate(
                PolicyEvaluationInput(
                    controlState = ControlState.ENABLED,
                    identityState = IdentityState.CHILD,
                    coreCapabilityValid = true,
                    activeLockByParent = false,
                    rules = rules,
                    tempGrant = DailyTempGrant(dateIso = "2026-12-10", extraQuotaMinutes = 15),
                    usageSnapshot = UsageSnapshot(dateIso = "2026-12-10", usedSeconds = 300),
                    dayOfWeek = 4,
                    currentMinuteOfDay = 1105,
                    currentSecondWithinMinute = 20,
                ),
            )
        assertEquals(ChildUsageState.Allowed, eval.usageState)
        assertEquals(4_200, eval.quotaRemainingSeconds)
        assertEquals(280, eval.windowRemainingSeconds)
        assertEquals(280, eval.effectiveRemainingSeconds)
    }

    @Test
    fun `window exempt lifts time window without adding extra quota`() {
        val rules =
            WeeklyTimeRules(
                quotaEnabled = true,
                windowEnabled = true,
                days =
                    mapOf(
                        4 to DaySchedule(dailyQuotaMinutes = 10, windows = listOf(DailyTimeWindow(600, 660))),
                    ),
            )
        val eval =
            policyEngine.evaluate(
                PolicyEvaluationInput(
                    controlState = ControlState.ENABLED,
                    identityState = IdentityState.CHILD,
                    coreCapabilityValid = true,
                    activeLockByParent = false,
                    rules = rules,
                    tempGrant = DailyTempGrant(dateIso = "2026-12-10", windowExempt = true),
                    usageSnapshot = UsageSnapshot(dateIso = "2026-12-10", usedSeconds = 600),
                    dayOfWeek = 4,
                    currentMinuteOfDay = 1200,
                ),
            )
        assertEquals(ChildUsageState.Locked(LockReason.DAILY_QUOTA_EXHAUSTED), eval.usageState)
    }

    @Test
    fun `clock tamper locks when window restriction is active`() {
        val rules =
            WeeklyTimeRules(
                quotaEnabled = false,
                windowEnabled = true,
                days = mapOf(4 to DaySchedule(windows = listOf(DailyTimeWindow(0, 1439)))),
            )
        val eval =
            policyEngine.evaluate(
                PolicyEvaluationInput(
                    controlState = ControlState.ENABLED,
                    identityState = IdentityState.CHILD,
                    coreCapabilityValid = true,
                    activeLockByParent = false,
                    rules = rules,
                    tempGrant = DailyTempGrant(dateIso = "2026-12-10"),
                    usageSnapshot = UsageSnapshot(dateIso = "2026-12-10", clockTampered = true),
                    dayOfWeek = 4,
                    currentMinuteOfDay = 600,
                ),
            )
        assertEquals(ChildUsageState.Locked(LockReason.SYSTEM_CLOCK_TAMPERED), eval.usageState)
    }
}
