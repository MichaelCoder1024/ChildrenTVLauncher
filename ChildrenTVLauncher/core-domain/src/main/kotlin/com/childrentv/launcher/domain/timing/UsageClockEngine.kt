package com.childrentv.launcher.domain.timing

import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.UsageSnapshot

data class ClockTickResult(
    val usageSnapshot: UsageSnapshot,
    val tempGrant: DailyTempGrant,
    val rolledOverToNewDay: Boolean,
)

/**
 * Monotonic usage accumulator with wall-clock rollback detection (> 5 min) and next-day reset
 * (REQ-031, REQ-039, REQ-040, REQ-058, DEC-010).
 */
class UsageClockEngine {
    /**
     * Reconciles wall clock & date change (next-day rollover or >5m rollback) before applying ticks.
     * Note: parent active lock is NEVER cleared by next-day rollover.
     */
    fun reconcileWallClock(
        snapshot: UsageSnapshot,
        tempGrant: DailyTempGrant,
        todayDateIso: String,
        nowWallClockMs: Long,
    ): ClockTickResult {
        val rollbackDetected =
            snapshot.lastKnownWallClockMs > 0L &&
                nowWallClockMs + ROLLBACK_TOLERANCE_MS < snapshot.lastKnownWallClockMs

        if (rollbackDetected) {
            return ClockTickResult(
                usageSnapshot = snapshot.copy(clockTampered = true),
                tempGrant = tempGrant,
                rolledOverToNewDay = false,
            )
        }

        val clockRecovered =
            snapshot.clockTampered &&
                nowWallClockMs >= snapshot.lastKnownWallClockMs

        val isNewDay = snapshot.dateIso.isNotBlank() && todayDateIso > snapshot.dateIso
        return if (isNewDay) {
            ClockTickResult(
                usageSnapshot =
                    UsageSnapshot(
                        dateIso = todayDateIso,
                        usedSeconds = 0,
                        lastKnownWallClockMs = nowWallClockMs,
                        clockTampered = false,
                    ),
                tempGrant = DailyTempGrant(dateIso = todayDateIso),
                rolledOverToNewDay = true,
            )
        } else {
            val updatedDate = snapshot.dateIso.ifBlank { todayDateIso }
            ClockTickResult(
                usageSnapshot =
                    snapshot.copy(
                        dateIso = updatedDate,
                        lastKnownWallClockMs = maxOf(snapshot.lastKnownWallClockMs, nowWallClockMs),
                        clockTampered = if (clockRecovered) false else snapshot.clockTampered,
                    ),
                tempGrant = if (tempGrant.dateIso == updatedDate) tempGrant else DailyTempGrant(dateIso = updatedDate),
                rolledOverToNewDay = false,
            )
        }
    }

    /**
     * Accumulates monotonic delta seconds (clamped to [0, 5]s per tick to prevent sleep jumps).
     */
    fun accumulateMonotonicTick(
        snapshot: UsageSnapshot,
        deltaElapsedMs: Long,
        shouldCount: Boolean,
    ): UsageSnapshot {
        val deltaSeconds =
            if (shouldCount && deltaElapsedMs > 0L) {
                (deltaElapsedMs.coerceAtMost(MAX_TICK_DELTA_MS) / MILLIS_PER_SECOND).toInt()
            } else {
                0
            }
        return if (deltaSeconds > 0) {
            snapshot.copy(usedSeconds = snapshot.usedSeconds + deltaSeconds)
        } else {
            snapshot
        }
    }

    companion object {
        const val ROLLBACK_TOLERANCE_MS = 5 * 60 * 1_000L
        const val MAX_TICK_DELTA_MS = 5_000L
        private const val MILLIS_PER_SECOND = 1_000L
    }
}
