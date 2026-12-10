package com.childrentv.launcher.domain.crash

/**
 * 连续启动崩溃自动安全恢复决策引擎（REQ-060、DEC-010、DEC-013）。
 *
 * 采用「双触发 + 15s 稳定期 + 60s 内连续 3 次」策略，覆盖 Java/Kotlin 未捕获异常、Native 崩溃与 OOM 强杀。
 */
class CrashThresholdEngine(
    private val stableStartupWindowMs: Long = DEFAULT_STABLE_STARTUP_WINDOW_MS,
    private val crashWindowMs: Long = DEFAULT_CRASH_WINDOW_MS,
    private val maxUnstableLaunches: Int = DEFAULT_MAX_UNSTABLE_LAUNCHES,
) {
    /**
     * 在 `Application.onCreate()` 最早期调用。
     * [priorUnstableLaunchesMs] 中残留的每条时间戳都代表上一次启动未撑过 15 秒稳定期即异常退出。
     */
    fun evaluateOnProcessLaunch(
        priorUnstableLaunchesMs: List<Long>,
        nowMs: Long,
    ): CrashEvaluation {
        val recent = pruneToWindow(priorUnstableLaunchesMs, nowMs)
        if (recent.size >= maxUnstableLaunches) {
            return CrashEvaluation(
                shouldTriggerSafeRecovery = true,
                updatedTimestampsMs = emptyList(),
            )
        }
        return CrashEvaluation(
            shouldTriggerSafeRecovery = false,
            updatedTimestampsMs = recent + nowMs,
        )
    }

    /**
     * 在全局 `UncaughtExceptionHandler` 捕获到启动期内 Java/Kotlin 异常时调用；
     * 若 60 秒内已累计满 3 次不稳定启动，则立即触发安全恢复。
     */
    fun evaluateOnUncaughtException(
        recordedLaunchesMs: List<Long>,
        processStartMs: Long,
        nowMs: Long,
    ): CrashEvaluation {
        val elapsedSinceStart = nowMs - processStartMs
        if (elapsedSinceStart < 0L || elapsedSinceStart > stableStartupWindowMs) {
            return CrashEvaluation(
                shouldTriggerSafeRecovery = false,
                updatedTimestampsMs = pruneToWindow(recordedLaunchesMs, nowMs),
            )
        }
        val recent = pruneToWindow(recordedLaunchesMs, nowMs)
        val shouldRecover = recent.size >= maxUnstableLaunches
        return CrashEvaluation(
            shouldTriggerSafeRecovery = shouldRecover,
            updatedTimestampsMs = if (shouldRecover) emptyList() else recent,
        )
    }

    private fun pruneToWindow(
        timestampsMs: List<Long>,
        nowMs: Long,
    ): List<Long> =
        timestampsMs.filter { ts ->
            val age = nowMs - ts
            age in 0L..crashWindowMs
        }

    companion object {
        const val DEFAULT_STABLE_STARTUP_WINDOW_MS: Long = 15_000L
        const val DEFAULT_CRASH_WINDOW_MS: Long = 60_000L
        const val DEFAULT_MAX_UNSTABLE_LAUNCHES: Int = 3
    }
}

/**
 * 崩溃阈值评估结果。
 *
 * @property shouldTriggerSafeRecovery 是否应当立即触发自动安全恢复（停用桌面接管并静默无障碍）。
 * @property updatedTimestampsMs 裁剪并更新后的不稳定启动时间戳列表。
 */
data class CrashEvaluation(
    val shouldTriggerSafeRecovery: Boolean,
    val updatedTimestampsMs: List<Long>,
)
