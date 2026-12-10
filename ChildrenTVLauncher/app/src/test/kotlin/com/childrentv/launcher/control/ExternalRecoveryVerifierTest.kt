package com.childrentv.launcher.control

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for P1-3: external recovery verification requires an actual ADB drill matching
 * the one-time random session challenge nonce with ADB enabled — never mere UI self-attestation.
 */
class ExternalRecoveryVerifierTest {
    @After
    fun tearDown() {
        ExternalRecoveryVerifier.resetForTest()
    }

    @Test
    fun requiresAdbEnabledAndExactOneTimeChallengeToken() {
        val token = ExternalRecoveryVerifier.generateNewChallengeToken()
        assertEquals(6, token.length)

        // Before executing ADB drill, verification must not pass.
        assertEquals(
            ExternalRecoveryCheckResult.DRILL_NOT_COMPLETED,
            ExternalRecoveryVerifier.evaluate(adbEnabled = true),
        )

        // Wrong token or ADB disabled must be rejected.
        assertFalse(ExternalRecoveryVerifier.acceptDrillToken("WRONG1", adbEnabled = true))
        assertFalse(ExternalRecoveryVerifier.acceptDrillToken(token, adbEnabled = false))
        assertEquals(
            ExternalRecoveryCheckResult.ADB_NOT_ENABLED,
            ExternalRecoveryVerifier.evaluate(adbEnabled = false),
        )

        // Exact token with ADB enabled succeeds and consumes the one-time token.
        assertTrue(ExternalRecoveryVerifier.acceptDrillToken(token, adbEnabled = true))
        assertEquals(
            ExternalRecoveryCheckResult.VERIFIED,
            ExternalRecoveryVerifier.evaluate(adbEnabled = true),
        )

        // Replaying the consumed token must fail.
        assertFalse(ExternalRecoveryVerifier.acceptDrillToken(token, adbEnabled = true))
    }
}
