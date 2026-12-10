package com.childrentv.launcher.domain.state

/**
 * 桌面管控顶层生命周期状态（DEC-013）：
 * - [DISABLED]：未启用或已回退到原电视桌面。
 * - [PROVISIONING]：正在执行引导准入检查与外部恢复演练。
 * - [ENABLED]：所有必检项通过并正式接管儿童桌面。
 */
enum class ControlState {
    DISABLED,
    PROVISIONING,
    ENABLED,
}

/**
 * 单一儿童桌面内的当前操作身份状态。
 */
enum class IdentityState {
    /** 儿童使用态（受时间规则与按键/跳转拦截约束）。 */
    CHILD,

    /** 家长管理态（可编辑白名单、规则、临时授权及系统设置）。 */
    PARENT,
}

/**
 * 可注入的时钟抽象，用于解耦 Android 系统时钟并保证 JVM 单元测试可确定性复现。
 */
interface ClockProvider {
    /** 单调递增时钟（毫秒），不受系统时间调整影响。 */
    fun elapsedRealtimeMs(): Long

    /** 当前系统墙钟时间戳（毫秒）。 */
    fun wallClockMs(): Long
}
