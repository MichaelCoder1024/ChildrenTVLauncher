package com.childrentv.launcher.domain.state

/**
 * Manages CHILD / PARENT identity session and idle auto-exit timeout (REQ-023~026, DEC-003, DEC-005, DEC-010).
 *
 * Parent session is strictly in-memory; process restart naturally restores CHILD identity.
 */
class IdentityStateMachine(
    idleTimeoutMinutes: Int = DEFAULT_IDLE_TIMEOUT_MINUTES,
) {
    var state: IdentityState = IdentityState.CHILD
        private set

    var idleTimeoutMinutes: Int = sanitizeTimeout(idleTimeoutMinutes)
        private set

    private var lastInteractionElapsedMs: Long = 0L

    fun updateIdleTimeoutMinutes(minutes: Int) {
        idleTimeoutMinutes = sanitizeTimeout(minutes)
    }

    fun enterParentMode(nowElapsedMs: Long) {
        state = IdentityState.PARENT
        lastInteractionElapsedMs = nowElapsedMs
    }

    fun recordUserInteraction(nowElapsedMs: Long) {
        if (state == IdentityState.PARENT) {
            lastInteractionElapsedMs = nowElapsedMs
        }
    }

    /**
     * Checks whether the parent session has exceeded the configured idle timeout.
     * Returns `true` if the session automatically reverted to CHILD.
     */
    fun checkIdleTimeout(nowElapsedMs: Long): Boolean {
        if (state != IdentityState.PARENT) return false
        val timeoutMs = idleTimeoutMinutes * MILLIS_PER_MINUTE
        val elapsed = nowElapsedMs - lastInteractionElapsedMs
        return if (elapsed >= timeoutMs || elapsed < 0L) {
            exitParentMode()
            true
        } else {
            false
        }
    }

    /**
     * Invoked on all 5 downgrade paths: manual exit, launching 3rd-party app,
     * leaving management scope (background), standby/shutdown, or idle timeout.
     */
    fun exitParentMode() {
        state = IdentityState.CHILD
        lastInteractionElapsedMs = 0L
    }

    private fun sanitizeTimeout(minutes: Int): Int =
        if (minutes in ALLOWED_TIMEOUT_OPTIONS) minutes else DEFAULT_IDLE_TIMEOUT_MINUTES

    companion object {
        const val DEFAULT_IDLE_TIMEOUT_MINUTES = 5
        val ALLOWED_TIMEOUT_OPTIONS: List<Int> = listOf(1, 3, 5, 10, 15)
        private const val MILLIS_PER_MINUTE = 60_000L
    }
}
