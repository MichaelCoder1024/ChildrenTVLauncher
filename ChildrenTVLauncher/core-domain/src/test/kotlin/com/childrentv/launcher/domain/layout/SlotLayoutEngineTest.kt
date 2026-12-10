package com.childrentv.launcher.domain.layout

import com.childrentv.launcher.domain.model.DpadDirection
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class SlotLayoutEngineTest {
    private val engine = SlotLayoutEngine()

    @Test
    fun `empty desktop allows zero apps and preserves empty positions on add remove and swap`() {
        var slots = engine.emptyDesktop()
        assertNull(engine.firstOccupiedIndex(slots))

        slots = (engine.addApp(slots, 0, "com.app.a") as SlotEditResult.Success).slots
        slots = (engine.addApp(slots, 2, "com.app.b") as SlotEditResult.Success).slots
        assertEquals(SlotEditResult.Failure(SlotEditError.DUPLICATE_PACKAGE), engine.addApp(slots, 5, "com.app.a"))

        slots = (engine.moveOrSwap(slots, 0, 2) as SlotEditResult.Success).slots
        assertEquals("com.app.b", slots[0])
        assertNull(slots[1])
        assertEquals("com.app.a", slots[2])

        slots = engine.removeApp(slots, 0)
        assertNull(slots[0])
        assertEquals("com.app.a", slots[2])
    }

    @Test
    fun `child focus skips empty slots using weighted nearest neighbor and stays put at edges`() {
        var slots = engine.emptyDesktop()
        slots = (engine.addApp(slots, 0, "com.app.0") as SlotEditResult.Success).slots
        slots = (engine.addApp(slots, 2, "com.app.2") as SlotEditResult.Success).slots
        slots = (engine.addApp(slots, 5, "com.app.5") as SlotEditResult.Success).slots
        slots = (engine.addApp(slots, 7, "com.app.7") as SlotEditResult.Success).slots

        // From slot 0 -> RIGHT jumps over empty slot 1 to slot 2
        assertEquals(2, engine.findNextChildFocus(slots, 0, DpadDirection.RIGHT))
        // From slot 0 -> DOWN jumps to slot 5 (row 1, col 1)
        assertEquals(5, engine.findNextChildFocus(slots, 0, DpadDirection.DOWN))
        // From slot 0 -> LEFT has no candidate, stays at 0
        assertEquals(0, engine.findNextChildFocus(slots, 0, DpadDirection.LEFT))
        // From slot 7 -> DOWN has no candidate, stays at 7
        assertEquals(7, engine.findNextChildFocus(slots, 7, DpadDirection.DOWN))
    }
}
