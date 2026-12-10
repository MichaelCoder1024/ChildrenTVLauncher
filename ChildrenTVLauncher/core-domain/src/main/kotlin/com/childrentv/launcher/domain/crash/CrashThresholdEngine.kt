package com.childrentv.launcher.domain.crash

/**
 * Pure JVM decision engine for consecutive startup crash recovery (REQ-060, DEC-010, DEC-013).
 */
class CrashThresholdEngine(
    private val stableStartupWindowMs: Long = DEFAULT_STABLE_STARTUP_WINDOW_MS,
    private val crashWindowMs: Long = DEFAULT_CRASH_WINDOW_MS,
    private val maxUnstableLaunches: Int = DEFAULT_MAX_UNSTABLE_LAUNCHES,
) {
    /**
     * Called at the very start of Application.onCreate() before heavy initialization.
     * Any timestamp still present in [priorUnstableLaunchesMs] represents a launch that
     * never reached the 15s stable mark (covers Java crashes, native crashes, and OOM kills).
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
     * Called inside UncaughtExceptionHandler when a Java/Kotlin crash occurs.
     * Triggers safe recovery immediately on the 3rd unstable startup crash within 60s.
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

data class CrashEvaluation(
    val shouldTriggerSafeRecovery: Boolean,
    val updatedTimestampsMs: List<Long>,
)
