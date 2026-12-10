package com.childrentv.launcher.domain.auth

import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.model.HiddenKeyInput

/**
 * 家长模式遥控器隐藏入口按键序列匹配器（REQ-018、REQ-019、DEC-006、DEC-010）。
 *
 * 支持 3 套已确认预设组合，采用最长前缀滑动窗口与单步超时清零机制，避免误触发并允许从任意错误按键后直接重新起手。
 */
class HiddenSequenceMatcher(
    initialPreset: HiddenEntryPreset = HiddenEntryPreset.KONAMI_SIX,
) {
    /** 当前生效的隐藏入口预设。 */
    var preset: HiddenEntryPreset = initialPreset
        private set

    private val buffer = mutableListOf<HiddenKeyInput>()
    private var lastKeyElapsedMs: Long = 0L

    /** 切换隐藏入口预设，并清空当前已输入的按键缓冲。 */
    fun updatePreset(newPreset: HiddenEntryPreset) {
        if (preset != newPreset) {
            preset = newPreset
            reset()
        }
    }

    /** 清空当前匹配缓冲与计时状态。 */
    fun reset() {
        buffer.clear()
        lastKeyElapsedMs = 0L
    }

    /**
     * 接收来自 P02 儿童桌面（含正常态、空态、锁屏态）的遥控器按键。
     *
     * @param key 当前按下的隐藏入口候选按键。
     * @param nowElapsedMs 单调时钟时间戳（毫秒）。
     * @return 当完整匹配当前预设序列时返回 `true` 并自动重置缓冲。
     */
    fun onKeyPressed(
        key: HiddenKeyInput,
        nowElapsedMs: Long,
    ): Boolean {
        val target = targetSequence(preset)
        val timeoutMs = stepTimeoutMs(preset)

        if (buffer.isNotEmpty()) {
            val delta = nowElapsedMs - lastKeyElapsedMs
            if (delta < 0L || delta > timeoutMs) {
                buffer.clear()
            }
        }
        lastKeyElapsedMs = nowElapsedMs
        buffer.add(key)

        // 仅保留与目标序列前缀匹配的最长后缀，保证中间按错后无需等待超时即可重新起手
        while (buffer.isNotEmpty() && !isPrefixOfTarget(buffer, target)) {
            buffer.removeAt(0)
        }

        return if (buffer.size == target.size) {
            reset()
            true
        } else {
            false
        }
    }

    private fun isPrefixOfTarget(
        candidate: List<HiddenKeyInput>,
        target: List<HiddenKeyInput>,
    ): Boolean =
        candidate.size <= target.size &&
            candidate.indices.all { i -> candidate[i] == target[i] }

    companion object {
        private const val DIRECTION_STEP_TIMEOUT_MS = 2_500L
        private const val BACK_TAP_TIMEOUT_MS = 800L

        private val KONAMI_SEQUENCE =
            listOf(
                HiddenKeyInput.UP,
                HiddenKeyInput.UP,
                HiddenKeyInput.DOWN,
                HiddenKeyInput.DOWN,
                HiddenKeyInput.LEFT,
                HiddenKeyInput.RIGHT,
            )

        private val LEFT_RIGHT_SEQUENCE =
            listOf(
                HiddenKeyInput.LEFT,
                HiddenKeyInput.LEFT,
                HiddenKeyInput.RIGHT,
                HiddenKeyInput.RIGHT,
                HiddenKeyInput.UP,
                HiddenKeyInput.DOWN,
            )

        private val BACK_FIVE_SEQUENCE = List(5) { HiddenKeyInput.BACK }

        /** 返回指定预设对应的完整目标按键序列。 */
        fun targetSequence(preset: HiddenEntryPreset): List<HiddenKeyInput> =
            when (preset) {
                HiddenEntryPreset.KONAMI_SIX -> KONAMI_SEQUENCE
                HiddenEntryPreset.LEFT_RIGHT_SIX -> LEFT_RIGHT_SEQUENCE
                HiddenEntryPreset.BACK_FIVE_TAPS -> BACK_FIVE_SEQUENCE
            }

        /** 返回指定预设允许的最大单步按键间隔（毫秒）。 */
        fun stepTimeoutMs(preset: HiddenEntryPreset): Long =
            when (preset) {
                HiddenEntryPreset.KONAMI_SIX, HiddenEntryPreset.LEFT_RIGHT_SIX -> DIRECTION_STEP_TIMEOUT_MS
                HiddenEntryPreset.BACK_FIVE_TAPS -> BACK_TAP_TIMEOUT_MS
            }
    }
}
