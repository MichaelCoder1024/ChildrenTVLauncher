package com.childrentv.launcher.domain.model

enum class DpadDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT,
}

enum class HiddenKeyInput {
    UP,
    DOWN,
    LEFT,
    RIGHT,
    BACK,
}

enum class HiddenEntryPreset {
    /** Default: UP, UP, DOWN, DOWN, LEFT, RIGHT (2.5s/step) */
    KONAMI_SIX,

    /** Alternative B: LEFT, LEFT, RIGHT, RIGHT, UP, DOWN (2.5s/step) */
    LEFT_RIGHT_SIX,

    /** Alternative C: BACK x 5 (0.8s/step) */
    BACK_FIVE_TAPS,
}

enum class LockReason {
    CAPABILITY_INVALID,
    PARENT_ACTIVE_LOCK,
    SYSTEM_CLOCK_TAMPERED,
    OUTSIDE_TIME_WINDOW,
    DAILY_QUOTA_EXHAUSTED,
}

sealed interface ChildUsageState {
    data object Allowed : ChildUsageState

    data class Locked(
        val reason: LockReason,
        val nextWindowStartMinute: Int? = null,
    ) : ChildUsageState
}

/**
 * Single allowed time window strictly within one day: 00:00 (0) .. 23:59 (1439).
 */
data class DailyTimeWindow(
    val startMinute: Int,
    val endMinute: Int,
) {
    init {
        require(startMinute in MIN_MINUTE..MAX_MINUTE) { "startMinute out of range: $startMinute" }
        require(endMinute in MIN_MINUTE..MAX_MINUTE) { "endMinute out of range: $endMinute" }
        require(endMinute > startMinute) { "endMinute must be greater than startMinute" }
    }

    fun contains(minuteOfDay: Int): Boolean = minuteOfDay in startMinute until endMinute

    companion object {
        const val MIN_MINUTE = 0
        const val MAX_MINUTE = 1439
    }
}

data class DaySchedule(
    val dailyQuotaMinutes: Int = DEFAULT_DAILY_QUOTA_MINUTES,
    val windows: List<DailyTimeWindow> = emptyList(),
) {
    companion object {
        const val DEFAULT_DAILY_QUOTA_MINUTES = 60
    }
}

/**
 * Weekly schedule keyed by ISO day-of-week: 1 = Monday .. 7 = Sunday.
 * Both switches default to false on first install (DEC-008).
 */
data class WeeklyTimeRules(
    val quotaEnabled: Boolean = false,
    val windowEnabled: Boolean = false,
    val days: Map<Int, DaySchedule> = (1..7).associateWith { DaySchedule() },
) {
    fun scheduleForDay(dayOfWeek: Int): DaySchedule = days[dayOfWeek] ?: DaySchedule()
}

data class DailyTempGrant(
    val dateIso: String,
    val extraQuotaMinutes: Int = 0,
    val windowExempt: Boolean = false,
    val unlimitedToday: Boolean = false,
)

data class UsageSnapshot(
    val dateIso: String,
    val usedSeconds: Int = 0,
    val lastKnownWallClockMs: Long = 0L,
    val clockTampered: Boolean = false,
)

data class PasswordHashRecord(
    val saltBase64: String,
    val hashBase64: String,
    val iterations: Int = DEFAULT_ITERATIONS,
) {
    companion object {
        const val DEFAULT_ITERATIONS = 120_000
    }
}

data class AuthLockoutState(
    val failedCount: Int = 0,
    val remainingLockSeconds: Int = 0,
    val lockStartElapsedMs: Long = 0L,
    val lockBootCount: Int = 0,
)
