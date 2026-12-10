package com.childrentv.launcher.timing

import com.childrentv.launcher.data.AtomicConfigStore
import com.childrentv.launcher.data.LauncherPersistedState
import com.childrentv.launcher.domain.model.UsageSnapshot
import com.childrentv.launcher.domain.timing.UsageClockEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Regression test for P1-1: UsageMonitorService dropping usage accumulated between 10s flushes.
 */
class UsageTickCoordinatorTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun retainsPerSecondUsageBetweenFlushIntervalsAndPreservesConcurrentParentEdits() {
        val store = AtomicConfigStore(tempFolder.newFolder("usage_tick_test"))
        val initial =
            LauncherPersistedState(
                usageSnapshot =
                    UsageSnapshot(
                        dateIso = "2026-12-10",
                        usedSeconds = 0,
                        lastKnownWallClockMs = 1_000_000L,
                    ),
            )
        store.save(initial)

        val coordinator =
            UsageTickCoordinator(
                configStore = store,
                usageClockEngine = UsageClockEngine(),
                flushIntervalSeconds = 10,
            )

        // Ticks 1..9 must accumulate in memory without flushing or losing prior seconds.
        for (sec in 1..9) {
            val result =
                coordinator.processTick(
                    input =
                        UsageTickInput(
                            deltaElapsedMs = 1_000L,
                            todayIso = "2026-12-10",
                            nowWallClockMs = 1_000_000L + sec * 1_000L,
                            shouldCount = true,
                            forceFlush = false,
                        ),
                    evaluateLocked = { false },
                )
            assertEquals(sec, result.updatedState.usageSnapshot.usedSeconds)
            assertFalse(result.flushedToDisk)

            // Simulate a parent rule change written to disk mid-interval at tick 5.
            if (sec == 5) {
                val disk = store.load()
                store.save(disk.copy(weeklyTimeRules = disk.weeklyTimeRules.copy(quotaEnabled = true)))
            }
        }

        // Disk still has 0s before the 10th tick.
        assertEquals(0, store.load().usageSnapshot.usedSeconds)

        // Tick 10 flushes all 10 accumulated seconds AND preserves the parent's quotaEnabled = true edit.
        val tenth =
            coordinator.processTick(
                input =
                    UsageTickInput(
                        deltaElapsedMs = 1_000L,
                        todayIso = "2026-12-10",
                        nowWallClockMs = 1_010_000L,
                        shouldCount = true,
                        forceFlush = false,
                    ),
                evaluateLocked = { false },
            )
        assertTrue(tenth.flushedToDisk)
        assertEquals(10, tenth.updatedState.usageSnapshot.usedSeconds)

        val persistedAfterFlush = store.load()
        assertEquals(10, persistedAfterFlush.usageSnapshot.usedSeconds)
        assertTrue(persistedAfterFlush.weeklyTimeRules.quotaEnabled)
    }
}
