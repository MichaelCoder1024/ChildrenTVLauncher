package com.childrentv.launcher.domain.timing

enum class ReminderEvent {
    NONE,
    FIVE_MINUTES,
    ONE_MINUTE,
}

/**
 * Deduplicated 5-minute and 1-minute reminder scheduler implementing DEC-010 & DEC-011:
 * - Entering child allowed state with (1min, 5min] suppresses immediate 5min popup and waits for 1min;
 * - Entering child allowed state with (0, 1min] emits ONE_MINUTE once immediately;
 * - Normal countdown crossing <= 300s emits FIVE_MINUTES once, crossing <= 60s emits ONE_MINUTE once.
 */
class ReminderScheduler {
    private var notifiedFiveMin: Boolean = false
    private var notifiedOneMin: Boolean = false

    fun reset() {
        notifiedFiveMin = false
        notifiedOneMin = false
    }

    /**
     * Re-evaluates notification flags after entering child allowed state or after parent rule/quota edits.
     */
    fun onEnterAllowedOrRuleChanged(effectiveRemainingSeconds: Int?): ReminderEvent {
        if (effectiveRemainingSeconds == null || effectiveRemainingSeconds <= 0) {
            reset()
            return ReminderEvent.NONE
        }
        return when {
            effectiveRemainingSeconds > FIVE_MIN_SECONDS -> {
                reset()
                ReminderEvent.NONE
            }
            effectiveRemainingSeconds > ONE_MIN_SECONDS -> {
                notifiedFiveMin = true
                notifiedOneMin = false
                ReminderEvent.NONE
            }
            else -> {
                val shouldEmit = !notifiedOneMin
                notifiedFiveMin = true
                notifiedOneMin = true
                if (shouldEmit) ReminderEvent.ONE_MINUTE else ReminderEvent.NONE
            }
        }
    }

    fun onTick(effectiveRemainingSeconds: Int?): ReminderEvent {
        if (effectiveRemainingSeconds == null || effectiveRemainingSeconds <= 0) {
            return ReminderEvent.NONE
        }
        return when {
            effectiveRemainingSeconds <= ONE_MIN_SECONDS && !notifiedOneMin -> {
                notifiedFiveMin = true
                notifiedOneMin = true
                ReminderEvent.ONE_MINUTE
            }
            effectiveRemainingSeconds <= FIVE_MIN_SECONDS && !notifiedFiveMin -> {
                notifiedFiveMin = true
                ReminderEvent.FIVE_MINUTES
            }
            else -> ReminderEvent.NONE
        }
    }

    companion object {
        const val FIVE_MIN_SECONDS = 300
        const val ONE_MIN_SECONDS = 60
    }
}
