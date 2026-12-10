package com.childrentv.launcher.domain.state

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ControlStateTest {
    @Test
    fun `control state defines disabled provisioning and enabled`() {
        assertEquals(
            listOf(ControlState.DISABLED, ControlState.PROVISIONING, ControlState.ENABLED),
            ControlState.entries,
        )
    }

    @Test
    fun `identity state defines child and parent`() {
        assertEquals(
            listOf(IdentityState.CHILD, IdentityState.PARENT),
            IdentityState.entries,
        )
    }
}
