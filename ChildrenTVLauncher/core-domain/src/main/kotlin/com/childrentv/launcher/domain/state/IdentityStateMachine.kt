package com.childrentv.launcher.domain.state

/**
 * 管理儿童/家长身份会话及家长无操作自动超时退出的纯领域状态机（REQ-023～026、DEC-003、DEC-005、DEC-010）。
 *
 * 家长会话仅保存在内存中，进程重启或异常终止后自动恢复为 [IdentityState.CHILD]。
 */
class IdentityStateMachine(
    idleTimeoutMinutes: Int = DEFAULT_IDLE_TIMEOUT_MINUTES,
) {
    /** 当前身份状态，默认 [IdentityState.CHILD]。 */
    var state: IdentityState = IdentityState.CHILD
        private set

    /** 家长模式无操作自动退出时长（分钟），仅允许 [ALLOWED_TIMEOUT_OPTIONS] 中的合法档位。 */
    var idleTimeoutMinutes: Int = sanitizeTimeout(idleTimeoutMinutes)
        private set

    private var lastInteractionElapsedMs: Long = 0L

    /** 更新无操作自动退出时长，非法值自动回退至默认值（5 分钟）。 */
    fun updateIdleTimeoutMinutes(minutes: Int) {
        idleTimeoutMinutes = sanitizeTimeout(minutes)
    }

    /** 验证家长密码通过后进入家长模式，并记录初始交互时间戳。 */
    fun enterParentMode(nowElapsedMs: Long) {
        state = IdentityState.PARENT
        lastInteractionElapsedMs = nowElapsedMs
    }

    /** 在家长模式下刷新最近一次用户交互的单调时钟时间戳。 */
    fun recordUserInteraction(nowElapsedMs: Long) {
        if (state == IdentityState.PARENT) {
            lastInteractionElapsedMs = nowElapsedMs
        }
    }

    /**
     * 检查家长会话是否已超过配置的无操作超时时长；超时或时钟倒退时自动退回儿童模式。
     *
     * @return 若本次检查触发了自动退出则返回 `true`，否则返回 `false`。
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
     * 退出家长模式并清空交互时间戳。
     * 覆盖全部 5 条降级路径：手动退出、启动第三方应用、退至后台离开管理范围、待机/息屏及无操作超时。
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
