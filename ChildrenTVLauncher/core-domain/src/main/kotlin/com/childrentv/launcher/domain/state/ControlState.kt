package com.childrentv.launcher.domain.state

/**
 * Top-level launcher control lifecycle state (DEC-013).
 */
enum class ControlState {
    DISABLED,
    PROVISIONING,
    ENABLED,
}

/**
 * Active user identity inside the single children desktop.
 */
enum class IdentityState {
    CHILD,
    PARENT,
}

/**
 * Injectable clock abstraction for deterministic JVM unit tests.
 */
interface ClockProvider {
    fun elapsedRealtimeMs(): Long

    fun wallClockMs(): Long
}
