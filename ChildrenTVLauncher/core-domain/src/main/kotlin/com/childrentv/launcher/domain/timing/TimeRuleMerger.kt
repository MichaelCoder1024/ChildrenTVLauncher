package com.childrentv.launcher.domain.timing

import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.WeeklyTimeRules

data class WindowMergeResult(
    val mergedWindows: List<DailyTimeWindow>,
    val didMerge: Boolean,
)

/**
 * Validates and merges same-day time windows (00:00~23:59, no cross-midnight) and batch copies
 * weekly day schedules (REQ-029, REQ-030, DEC-010).
 */
class TimeRuleMerger {
    fun mergeOverlappingAndAdjacent(windows: List<DailyTimeWindow>): WindowMergeResult {
        if (windows.size <= 1) {
            return WindowMergeResult(windows, didMerge = false)
        }
        val sorted = windows.sortedWith(compareBy<DailyTimeWindow> { it.startMinute }.thenBy { it.endMinute })
        val merged = mutableListOf(sorted.first())
        var didMerge = false

        for (i in 1 until sorted.size) {
            val current = sorted[i]
            val last = merged.last()
            if (current.startMinute <= last.endMinute) {
                merged[merged.lastIndex] =
                    DailyTimeWindow(
                        startMinute = last.startMinute,
                        endMinute = maxOf(last.endMinute, current.endMinute),
                    )
                didMerge = true
            } else {
                merged.add(current)
            }
        }
        return WindowMergeResult(merged, didMerge)
    }

    fun addWindow(
        existing: List<DailyTimeWindow>,
        newWindow: DailyTimeWindow,
    ): WindowMergeResult = mergeOverlappingAndAdjacent(existing + newWindow)

    fun copyDayToTargets(
        rules: WeeklyTimeRules,
        sourceDay: Int,
        targetDays: Collection<Int>,
    ): WeeklyTimeRules {
        val source = rules.scheduleForDay(sourceDay)
        val updatedDays = rules.days.toMutableMap()
        targetDays
            .filter { it in 1..7 }
            .forEach { day -> updatedDays[day] = source.copy(windows = source.windows.toList()) }
        return rules.copy(days = updatedDays)
    }
}
