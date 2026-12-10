package com.childrentv.launcher.domain.auth

import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.model.HiddenKeyInput

/**
 * Pure domain matcher for the 3 confirmed hidden remote entry presets (REQ-018/019, DEC-006, DEC-010).
 */
class HiddenSequenceMatcher(
    initialPreset: HiddenEntryPreset = HiddenEntryPreset.KONAMI_SIX,
) {
    var preset: HiddenEntryPreset = initialPreset
        private set

    private val buffer = mutableListOf<HiddenKeyInput>()
    private var lastKeyElapsedMs: Long = 0L

    fun updatePreset(newPreset: HiddenEntryPreset) {
        if (preset != newPreset) {
            preset = newPreset
            reset()
        }
    }

    fun reset() {
        buffer.clear()
        lastKeyElapsedMs = 0L
    }

    /**
     * Feeds a key press from P02 (child normal/empty/locked state).
     * Returns `true` when the full hidden preset sequence is matched.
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

        // Keep only the longest suffix of buffer that matches a prefix of target.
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

        fun targetSequence(preset: HiddenEntryPreset): List<HiddenKeyInput> =
            when (preset) {
                HiddenEntryPreset.KONAMI_SIX -> KONAMI_SEQUENCE
                HiddenEntryPreset.LEFT_RIGHT_SIX -> LEFT_RIGHT_SEQUENCE
                HiddenEntryPreset.BACK_FIVE_TAPS -> BACK_FIVE_SEQUENCE
            }

        fun stepTimeoutMs(preset: HiddenEntryPreset): Long =
            when (preset) {
                HiddenEntryPreset.KONAMI_SIX, HiddenEntryPreset.LEFT_RIGHT_SIX -> DIRECTION_STEP_TIMEOUT_MS
                HiddenEntryPreset.BACK_FIVE_TAPS -> BACK_TAP_TIMEOUT_MS
            }
    }
}
