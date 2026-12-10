package com.childrentv.launcher.domain.timing

import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.UsageSnapshot

/**
 * 墙钟校准与跨日结算结果。
 *
 * @property usageSnapshot 更新后的当日使用时长与时钟防篡改快照。
 * @property tempGrant 更新后的当日临时授权（跨日时自动清空）。
 * @property rolledOverToNewDay 本次校准是否发生了自然日跨日切换。
 */
data class ClockTickResult(
    val usageSnapshot: UsageSnapshot,
    val tempGrant: DailyTempGrant,
    val rolledOverToNewDay: Boolean,
)

/**
 * 单调时钟累计计时引擎，同时负责系统墙钟回拨检测（> 5 分钟）与自然日跨日自动重置
 * （REQ-031、REQ-039、REQ-040、REQ-058、DEC-010）。
 */
class UsageClockEngine {
    /**
     * 在执行计时增量前先核对系统墙钟与日期变化：
     * - 墙钟回拨超过 5 分钟时标记 `clockTampered = true`；
     * - 系统时间恢复至不早于历史最新墙钟时自动解除异常标记；
     * - 跨入新自然日时重置当日已用时长与临时授权（注意：家长主动锁定不受跨日影响）。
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
     * 按单调时钟增量累计已观看秒数；单次心跳上限钳位在 5 秒，防止设备休眠唤醒瞬间计入大段无效时长。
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
