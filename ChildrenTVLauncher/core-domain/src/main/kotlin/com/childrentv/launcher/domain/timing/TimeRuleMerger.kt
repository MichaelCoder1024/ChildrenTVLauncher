package com.childrentv.launcher.domain.timing

import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.WeeklyTimeRules

/**
 * 时间段规范化合并结果。
 *
 * @property mergedWindows 按开始时间升序排列且已合并重叠/相邻区间后的时间段列表。
 * @property didMerge 本次操作是否实际发生了区间合并。
 */
data class WindowMergeResult(
    val mergedWindows: List<DailyTimeWindow>,
    val didMerge: Boolean,
)

/**
 * 单日时间段（00:00～23:59，不跨天）重叠/相邻自动合并及周规则批量复制工具（REQ-029、REQ-030、DEC-010）。
 */
class TimeRuleMerger {
    /** 将重叠或首尾相邻（`current.startMinute <= last.endMinute`）的时间段自动合并为最小有序集合。 */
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

    /** 新增单条时间段并触发自动排序与重叠/相邻合并。 */
    fun addWindow(
        existing: List<DailyTimeWindow>,
        newWindow: DailyTimeWindow,
    ): WindowMergeResult = mergeOverlappingAndAdjacent(existing + newWindow)

    /** 将指定源星期（[sourceDay]）的每日时长与允许时段批量复制到目标星期集合（如工作日或全部 7 天）。 */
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
