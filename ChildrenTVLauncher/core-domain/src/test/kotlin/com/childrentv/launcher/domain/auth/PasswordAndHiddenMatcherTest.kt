package com.childrentv.launcher.domain.auth

import com.childrentv.launcher.domain.model.AuthLockoutState
import com.childrentv.launcher.domain.model.DpadDirection
import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.model.HiddenKeyInput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PasswordAndHiddenMatcherTest {
    private val authEngine = PasswordAuthEngine()

    @Test
    fun `password verification enforces 4 to 8 length, locks for 60s after 5 failures, and persists across reboot`() {
        val secret = listOf(DpadDirection.UP, DpadDirection.DOWN, DpadDirection.LEFT, DpadDirection.RIGHT)
        val wrong = listOf(DpadDirection.UP, DpadDirection.UP, DpadDirection.UP, DpadDirection.UP)
        val record = authEngine.createPasswordRecord(secret, iterations = 1_000)

        assertEquals(
            PasswordVerifyResult.InvalidLength,
            authEngine.verify(listOf(DpadDirection.UP), record, AuthLockoutState(), 1_000L, 1),
        )

        var lockout = AuthLockoutState()
        for (attempt in 1..4) {
            val res = authEngine.verify(wrong, record, lockout, 10_000L + attempt * 1_000L, 1)
            assertTrue(res is PasswordVerifyResult.WrongPassword)
            lockout = (res as PasswordVerifyResult.WrongPassword).updatedLockout
            assertEquals(5 - attempt, res.remainingAttempts)
        }

        val fifth = authEngine.verify(wrong, record, lockout, 20_000L, 1)
        assertTrue(fifth is PasswordVerifyResult.LockedOut)
        val lockedState = (fifth as PasswordVerifyResult.LockedOut).updatedLockout
        assertEquals(60, fifth.remainingSeconds)

        // 15s later in same boot -> 45s remaining
        val refreshedSameBoot = authEngine.refreshLockout(lockedState, nowElapsedMs = 35_000L, currentBootCount = 1)
        assertEquals(45, refreshedSameBoot.remainingLockSeconds)

        // Reboot occurs (bootCount changes to 2, elapsed resets to 5s) -> still 45s remaining!
        val afterReboot = authEngine.refreshLockout(refreshedSameBoot, nowElapsedMs = 5_000L, currentBootCount = 2)
        assertEquals(45, afterReboot.remainingLockSeconds)
        assertEquals(2, afterReboot.lockBootCount)

        // After full cooldown passes -> valid password succeeds and clears lockout
        val afterCooldown = authEngine.verify(secret, record, afterReboot, nowElapsedMs = 55_000L, currentBootCount = 2)
        assertTrue(afterCooldown is PasswordVerifyResult.Success)
        assertEquals(0, (afterCooldown as PasswordVerifyResult.Success).clearedLockout.failedCount)
    }

    @Test
    fun `hidden sequence matcher handles default konami preset, timeout reset, and back 5 taps`() {
        val matcher = HiddenSequenceMatcher(HiddenEntryPreset.KONAMI_SIX)
        // Extra UP at start should still match via longest prefix suffixing
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.UP, 1_000L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.UP, 1_500L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.UP, 2_000L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.DOWN, 2_500L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.DOWN, 3_000L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.LEFT, 3_500L))
        assertTrue(matcher.onKeyPressed(HiddenKeyInput.RIGHT, 4_000L))

        // Switch to BACK_FIVE_TAPS (800ms step timeout)
        matcher.updatePreset(HiddenEntryPreset.BACK_FIVE_TAPS)
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.BACK, 10_000L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.BACK, 10_500L))
        // Exceed 800ms timeout -> resets sequence
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.BACK, 12_000L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.BACK, 12_300L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.BACK, 12_600L))
        assertFalse(matcher.onKeyPressed(HiddenKeyInput.BACK, 12_900L))
        assertTrue(matcher.onKeyPressed(HiddenKeyInput.BACK, 13_200L))
    }
}
