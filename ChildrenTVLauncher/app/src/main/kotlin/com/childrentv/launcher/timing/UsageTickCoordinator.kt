package com.childrentv.launcher.timing

import com.childrentv.launcher.data.AtomicConfigStore
import com.childrentv.launcher.data.LauncherPersistedState
import com.childrentv.launcher.domain.model.UsageSnapshot
import com.childrentv.launcher.domain.timing.UsageClockEngine

data class UsageTickInput(
    val deltaElapsedMs: Long,
    val todayIso: String,
    val nowWallClockMs: Long,
    val shouldCount: Boolean,
    val forceFlush: Boolean = false,
)

data class TickProcessResult(
    val updatedState: LauncherPersistedState,
    val rolledOverToNewDay: Boolean,
    val flushedToDisk: Boolean,
)

/**
 * Stateful in-memory accumulator + periodic atomic flusher for UsageMonitorService.
 *
 * Preserves per-second monotonic increments between 10s disk flushes while still picking up
 * live parent rule/tempGrant edits from [AtomicConfigStore].
 */
class UsageTickCoordinator(
    private val configStore: AtomicConfigStore,
    private val usageClockEngine: UsageClockEngine,
    private val flushIntervalSeconds: Int = DEFAULT_FLUSH_INTERVAL_SECONDS,
) {
    private var inMemorySnapshot: UsageSnapshot? = null
    private var ticksSinceLastFlush: Int = 0

    @Synchronized
    fun processTick(
        input: UsageTickInput,
        evaluateLocked: (LauncherPersistedState) -> Boolean,
    ): TickProcessResult {
        val diskState = configStore.load()
        val baseSnapshot = mergeWithInMemory(diskState.usageSnapshot)

        val reconciled =
            usageClockEngine.reconcileWallClock(
                snapshot = baseSnapshot,
                tempGrant = diskState.tempGrant,
                todayDateIso = input.todayIso,
                nowWallClockMs = input.nowWallClockMs,
            )
        val updatedSnapshot =
            usageClockEngine.accumulateMonotonicTick(
                snapshot = reconciled.usageSnapshot,
                deltaElapsedMs = input.deltaElapsedMs,
                shouldCount = input.shouldCount,
            )
        inMemorySnapshot = updatedSnapshot

        val updatedState =
            diskState.copy(
                usageSnapshot = updatedSnapshot,
                tempGrant = reconciled.tempGrant,
            )
        val lockedNow = evaluateLocked(updatedState)

        ticksSinceLastFlush++
        val shouldFlush =
            input.forceFlush ||
                reconciled.rolledOverToNewDay ||
                lockedNow ||
                ticksSinceLastFlush >= flushIntervalSeconds

        var flushed = false
        if (shouldFlush) {
            ticksSinceLastFlush = 0
            if (updatedState != diskState) {
                configStore.save(updatedState)
                flushed = true
            }
        }
        return TickProcessResult(
            updatedState = updatedState,
            rolledOverToNewDay = reconciled.rolledOverToNewDay,
            flushedToDisk = flushed,
        )
    }

    private fun mergeWithInMemory(diskSnapshot: UsageSnapshot): UsageSnapshot {
        val cached = inMemorySnapshot
        return if (cached != null && cached.dateIso == diskSnapshot.dateIso) {
            diskSnapshot.copy(
                usedSeconds = maxOf(diskSnapshot.usedSeconds, cached.usedSeconds),
                lastKnownWallClockMs = maxOf(diskSnapshot.lastKnownWallClockMs, cached.lastKnownWallClockMs),
                clockTampered = diskSnapshot.clockTampered || cached.clockTampered,
            )
        } else {
            diskSnapshot
        }
    }

    companion object {
        const val DEFAULT_FLUSH_INTERVAL_SECONDS = 10
    }
}
