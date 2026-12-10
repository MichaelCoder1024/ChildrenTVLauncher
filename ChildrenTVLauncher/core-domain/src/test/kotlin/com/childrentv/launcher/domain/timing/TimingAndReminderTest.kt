package com.childrentv.launcher.domain.timing

import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.DaySchedule
import com.childrentv.launcher.domain.model.UsageSnapshot
import com.childrentv.launcher.domain.model.WeeklyTimeRules
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TimingAndReminderTest {
    private val merger = TimeRuleMerger()
    private val scheduler = ReminderScheduler()
    private val clockEngine = UsageClockEngine()

    @Test
    fun `merges overlapping and adjacent windows and copies day schedule in batch`() {
        val res =
            merger.mergeOverlappingAndAdjacent(
                listOf(
                    DailyTimeWindow(1080, 1140),
                    DailyTimeWindow(1110, 1200),
                    DailyTimeWindow(1200, 1260),
                    DailyTimeWindow(600, 660),
                ),
            )
        assertTrue(res.didMerge)
        assertEquals(
            listOf(DailyTimeWindow(600, 660), DailyTimeWindow(1080, 1260)),
            res.mergedWindows,
        )

        val base = WeeklyTimeRules(days = mapOf(1 to DaySchedule(dailyQuotaMinutes = 45, windows = res.mergedWindows)))
        val copied = merger.copyDayToTargets(base, sourceDay = 1, targetDays = listOf(2, 3, 4, 5))
        assertEquals(45, copied.scheduleForDay(5).dailyQuotaMinutes)
        assertEquals(res.mergedWindows, copied.scheduleForDay(3).windows)
    }

    @Test
    fun `reminder scheduler follows DEC-011 below threshold rules and deduplicates`() {
        // Entering with 3 minutes (180s) -> suppress 5m popup, emit 1m when reaching 60s
        assertEquals(ReminderEvent.NONE, scheduler.onEnterAllowedOrRuleChanged(180))
        assertEquals(ReminderEvent.NONE, scheduler.onTick(120))
        assertEquals(ReminderEvent.ONE_MINUTE, scheduler.onTick(60))
        assertEquals(ReminderEvent.NONE, scheduler.onTick(55))

        // Entering with 40 seconds -> emit ONE_MINUTE immediately once
        scheduler.reset()
        assertEquals(ReminderEvent.ONE_MINUTE, scheduler.onEnterAllowedOrRuleChanged(40))
        assertEquals(ReminderEvent.NONE, scheduler.onTick(30))
    }

    @Test
    fun `usage clock detects wall clock rollback without zeroing usage and resets on next day`() {
        val initial =
            UsageSnapshot(
                dateIso = "2026-12-10",
                usedSeconds = 900,
                lastKnownWallClockMs = 1_796_900_000_000L,
            )
        val grant = DailyTempGrant(dateIso = "2026-12-10", extraQuotaMinutes = 30, unlimitedToday = true)

        // Rollback by 10 minutes -> tampered = true, usage kept
        val tampered =
            clockEngine.reconcileWallClock(
                snapshot = initial,
                tempGrant = grant,
                todayDateIso = "2026-12-10",
                nowWallClockMs = initial.lastKnownWallClockMs - 600_000L,
            )
        assertTrue(tampered.usageSnapshot.clockTampered)
        assertEquals(900, tampered.usageSnapshot.usedSeconds)

        // Next day rollover -> resets usage & temp grants
        val nextDay =
            clockEngine.reconcileWallClock(
                snapshot = initial,
                tempGrant = grant,
                todayDateIso = "2026-12-11",
                nowWallClockMs = initial.lastKnownWallClockMs + 86_400_000L,
            )
        assertTrue(nextDay.rolledOverToNewDay)
        assertEquals(0, nextDay.usageSnapshot.usedSeconds)
        assertFalse(nextDay.tempGrant.unlimitedToday)
        assertEquals(0, nextDay.tempGrant.extraQuotaMinutes)

        // Monotonic tick clamps sleep jump to 5s max
        val ticked =
            clockEngine.accumulateMonotonicTick(
                nextDay.usageSnapshot,
                deltaElapsedMs = 30_000L,
                shouldCount = true,
            )
        assertEquals(5, ticked.usedSeconds)
    }
}
