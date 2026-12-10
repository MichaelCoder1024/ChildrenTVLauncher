package com.childrentv.launcher.domain.timing

/**
 * 剩余时长到达提醒阈值时发出的去重提醒事件（REQ-034、DEC-010）。
 */
enum class ReminderEvent {
    /** 无需弹窗提醒。 */
    NONE,

    /** 剩余时长 ≤ 5 分钟的轻量胶囊提醒。 */
    FIVE_MINUTES,

    /** 剩余时长 ≤ 1 分钟的轻量胶囊提醒。 */
    ONE_MINUTE,
}

/**
 * 5 分钟与 1 分钟去重提醒调度器（DEC-010、DEC-011 #4）：
 * - 进入儿童可用态或规则变更时，若剩余时长落在 `(1min, 5min]`，静默标记 5 分钟已提醒，仅等待 1 分钟节点；
 * - 若剩余时长落在 `(0, 1min]`，立即发出一次 [ReminderEvent.ONE_MINUTE] 并去重；
 * - 正常倒计时依次穿过 `<= 300s` 和 `<= 60s` 时各触发一次对应提醒。
 */
class ReminderScheduler {
    private var notifiedFiveMin: Boolean = false
    private var notifiedOneMin: Boolean = false

    /** 重置 5 分钟与 1 分钟提醒标记（如跨日或剩余时长重新大于 5 分钟时调用）。 */
    fun reset() {
        notifiedFiveMin = false
        notifiedOneMin = false
    }

    /**
     * 在进入儿童允许态或家长修改时长/时段/临时授权规则后重新校准提醒标记。
     *
     * @param effectiveRemainingSeconds 当前综合有效剩余秒数；为 `null` 表示当前无倒计时上限。
     * @return 若需要立即弹出提醒则返回对应事件，否则返回 [ReminderEvent.NONE]。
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

    /**
     * 每次计时心跳时调用，检测是否首次跨过 5 分钟或 1 分钟提醒阈值。
     */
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
