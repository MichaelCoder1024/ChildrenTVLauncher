package com.childrentv.launcher.domain.crash

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CrashThresholdEngineTest {
    private val engine = CrashThresholdEngine()

    @Test
    fun `first two launches record timestamps without triggering recovery`() {
        val first = engine.evaluateOnProcessLaunch(emptyList(), nowMs = 1_000L)
        assertFalse(first.shouldTriggerSafeRecovery)
        assertEquals(listOf(1_000L), first.updatedTimestampsMs)

        val second = engine.evaluateOnProcessLaunch(first.updatedTimestampsMs, nowMs = 10_000L)
        assertFalse(second.shouldTriggerSafeRecovery)
        assertEquals(listOf(1_000L, 10_000L), second.updatedTimestampsMs)
    }

    @Test
    fun `three unfinished launches within 60s trigger safe recovery on next launch precheck`() {
        val prior = listOf(1_000L, 12_000L, 25_000L)
        val result = engine.evaluateOnProcessLaunch(prior, nowMs = 40_000L)
        assertTrue(result.shouldTriggerSafeRecovery)
        assertTrue(result.updatedTimestampsMs.isEmpty())
    }

    @Test
    fun `launches older than 60s are pruned and do not trigger recovery`() {
        val prior = listOf(1_000L, 10_000L, 20_000L)
        val result = engine.evaluateOnProcessLaunch(prior, nowMs = 90_000L)
        assertFalse(result.shouldTriggerSafeRecovery)
        assertEquals(listOf(90_000L), result.updatedTimestampsMs)
    }

    @Test
    fun `third uncaught exception within 15s startup window triggers recovery immediately`() {
        val recorded = listOf(1_000L, 12_000L, 25_000L)
        val result =
            engine.evaluateOnUncaughtException(
                recordedLaunchesMs = recorded,
                processStartMs = 25_000L,
                nowMs = 30_000L,
            )
        assertTrue(result.shouldTriggerSafeRecovery)
        assertTrue(result.updatedTimestampsMs.isEmpty())
    }

    @Test
    fun `uncaught exception after 15s stable window does not trigger startup crash recovery`() {
        val recorded = listOf(1_000L, 12_000L, 25_000L)
        val result =
            engine.evaluateOnUncaughtException(
                recordedLaunchesMs = recorded,
                processStartMs = 25_000L,
                nowMs = 45_000L,
            )
        assertFalse(result.shouldTriggerSafeRecovery)
    }
}
