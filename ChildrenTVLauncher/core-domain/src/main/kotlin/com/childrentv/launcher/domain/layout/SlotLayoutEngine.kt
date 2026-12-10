package com.childrentv.launcher.domain.layout

import com.childrentv.launcher.domain.model.DpadDirection
import kotlin.math.abs

sealed interface SlotEditResult {
    data class Success(
        val slots: List<String?>,
    ) : SlotEditResult

    data class Failure(
        val reason: SlotEditError,
    ) : SlotEditResult
}

enum class SlotEditError {
    INVALID_SLOT_INDEX,
    SLOT_OCCUPIED,
    DUPLICATE_PACKAGE,
    DESKTOP_FULL,
    EMPTY_SOURCE_SLOT,
}

/**
 * 固定 12 槽位（4 列 × 3 行）自由排列与儿童跳空位导航纯领域引擎
 * （REQ-006、REQ-007、REQ-009、REQ-013～016、REQ-056、DEC-002、DEC-008）。
 *
 * 底层统一使用 `slotIndex`（`0..11`），面向家长的 UI 展示编号为 `slotIndex + 1`（`#1..#12`）。
 */
class SlotLayoutEngine {
    /** 生成 12 个空槽位的初始桌面列表。 */
    fun emptyDesktop(): List<String?> = List(SLOT_COUNT) { null }

    /** 将任意长度列表归一化为严格 12 个槽位，空白字符串转为 `null`。 */
    fun normalizeSlots(raw: List<String?>): List<String?> =
        List(SLOT_COUNT) { idx -> raw.getOrNull(idx)?.takeIf { it.isNotBlank() } }

    /** 将 [packageName] 写入指定空槽位 [slotIndex]，禁止越界、覆盖占用位及重复添加。 */
    fun addApp(
        currentSlots: List<String?>,
        slotIndex: Int,
        packageName: String,
    ): SlotEditResult {
        val slots = normalizeSlots(currentSlots)
        val error =
            when {
                slotIndex !in 0 until SLOT_COUNT -> SlotEditError.INVALID_SLOT_INDEX
                slots.count { it != null } >= SLOT_COUNT -> SlotEditError.DESKTOP_FULL
                slots[slotIndex] != null -> SlotEditError.SLOT_OCCUPIED
                slots.any { it == packageName } -> SlotEditError.DUPLICATE_PACKAGE
                else -> null
            }
        return if (error != null) {
            SlotEditResult.Failure(error)
        } else {
            val updated = slots.toMutableList()
            updated[slotIndex] = packageName
            SlotEditResult.Success(updated)
        }
    }

    /** 移出指定槽位的应用入口（保留空位不压缩其余槽位，不卸载原应用，REQ-015）。 */
    fun removeApp(
        currentSlots: List<String?>,
        slotIndex: Int,
    ): List<String?> {
        val slots = normalizeSlots(currentSlots).toMutableList()
        if (slotIndex in 0 until SLOT_COUNT) {
            slots[slotIndex] = null
        }
        return slots
    }

    /** 按包名清理已卸载应用的槽位入口，其余槽位物理位置保持不变（REQ-016）。 */
    fun removePackageIfPresent(
        currentSlots: List<String?>,
        packageName: String,
    ): List<String?> = normalizeSlots(currentSlots).map { if (it == packageName) null else it }

    /**
     * Moves an app from [fromIndex] to [toIndex].
     * If [toIndex] is empty, [fromIndex] becomes empty.
     * If [toIndex] is occupied, the two slots swap while all other 10 slots remain untouched.
     */
    fun moveOrSwap(
        currentSlots: List<String?>,
        fromIndex: Int,
        toIndex: Int,
    ): SlotEditResult {
        val slots = normalizeSlots(currentSlots)
        val error =
            when {
                fromIndex !in 0 until SLOT_COUNT || toIndex !in 0 until SLOT_COUNT -> SlotEditError.INVALID_SLOT_INDEX
                slots[fromIndex] == null -> SlotEditError.EMPTY_SOURCE_SLOT
                else -> null
            }
        return if (error != null) {
            SlotEditResult.Failure(error)
        } else {
            val updated = slots.toMutableList()
            val moving = updated[fromIndex]
            updated[fromIndex] = updated[toIndex]
            updated[toIndex] = moving
            SlotEditResult.Success(updated)
        }
    }

    fun firstOccupiedIndex(currentSlots: List<String?>): Int? =
        normalizeSlots(currentSlots).indexOfFirst { it != null }.takeIf { it >= 0 }

    fun firstEmptyIndex(currentSlots: List<String?>): Int? =
        normalizeSlots(currentSlots).indexOfFirst { it == null }.takeIf { it >= 0 }

    /**
     * Child-mode D-pad navigation: skips empty slots using weighted Manhattan distance
     * in the requested direction half-plane. Stays on [currentIndex] if no candidate exists.
     */
    fun findNextChildFocus(
        currentSlots: List<String?>,
        currentIndex: Int,
        direction: DpadDirection,
    ): Int {
        val slots = normalizeSlots(currentSlots)
        if (currentIndex !in 0 until SLOT_COUNT) {
            return firstOccupiedIndex(slots) ?: 0
        }
        val curRow = currentIndex / COLUMNS
        val curCol = currentIndex % COLUMNS

        val bestCandidate =
            slots.indices
                .asSequence()
                .filter { idx -> idx != currentIndex && slots[idx] != null }
                .mapNotNull { idx ->
                    val r = idx / COLUMNS
                    val c = idx % COLUMNS
                    scoreCandidate(curRow, curCol, r, c, direction)?.let { score -> idx to score }
                }.minWithOrNull(compareBy<Pair<Int, Int>> { it.second }.thenBy { it.first })

        return bestCandidate?.first ?: currentIndex
    }

    private fun scoreCandidate(
        curRow: Int,
        curCol: Int,
        targetRow: Int,
        targetCol: Int,
        direction: DpadDirection,
    ): Int? {
        val primaryDelta =
            when (direction) {
                DpadDirection.UP -> curRow - targetRow
                DpadDirection.DOWN -> targetRow - curRow
                DpadDirection.LEFT -> curCol - targetCol
                DpadDirection.RIGHT -> targetCol - curCol
            }
        if (primaryDelta <= 0) return null
        val secondaryDelta =
            when (direction) {
                DpadDirection.UP, DpadDirection.DOWN -> abs(targetCol - curCol)
                DpadDirection.LEFT, DpadDirection.RIGHT -> abs(targetRow - curRow)
            }
        // Prioritize same row (for LEFT/RIGHT) or same column (for UP/DOWN) first, then nearest along primary axis.
        return secondaryDelta * SECONDARY_WEIGHT + primaryDelta * PRIMARY_WEIGHT
    }

    companion object {
        const val COLUMNS = 4
        const val ROWS = 3
        const val SLOT_COUNT = COLUMNS * ROWS
        private const val SECONDARY_WEIGHT = 100
        private const val PRIMARY_WEIGHT = 1
    }
}
