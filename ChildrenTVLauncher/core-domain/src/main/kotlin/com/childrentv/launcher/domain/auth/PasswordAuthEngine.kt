package com.childrentv.launcher.domain.auth

import com.childrentv.launcher.domain.model.AuthLockoutState
import com.childrentv.launcher.domain.model.DpadDirection
import com.childrentv.launcher.domain.model.PasswordHashRecord
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

sealed interface PasswordVerifyResult {
    data class Success(
        val clearedLockout: AuthLockoutState,
    ) : PasswordVerifyResult

    data class WrongPassword(
        val updatedLockout: AuthLockoutState,
        val remainingAttempts: Int,
    ) : PasswordVerifyResult

    data class LockedOut(
        val updatedLockout: AuthLockoutState,
        val remainingSeconds: Int,
    ) : PasswordVerifyResult

    data object InvalidLength : PasswordVerifyResult
}

/**
 * PBKDF2WithHmacSHA256 D-pad password engine with 5-failure 60s lockout across reboot
 * (REQ-020~022, DEC-006, DEC-010, AGENTS.md §4).
 */
class PasswordAuthEngine(
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    fun isValidLength(directions: List<DpadDirection>): Boolean = directions.size in MIN_LENGTH..MAX_LENGTH

    fun createPasswordRecord(
        directions: List<DpadDirection>,
        iterations: Int = PasswordHashRecord.DEFAULT_ITERATIONS,
    ): PasswordHashRecord {
        require(isValidLength(directions)) { "Password length must be $MIN_LENGTH..$MAX_LENGTH" }
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val hash = deriveHash(directions, salt, iterations)
        return PasswordHashRecord(
            saltBase64 = Base64.getEncoder().encodeToString(salt),
            hashBase64 = Base64.getEncoder().encodeToString(hash),
            iterations = iterations,
        )
    }

    /**
     * Computes live remaining lockout seconds and normalizes lockout metadata across reboot.
     */
    fun refreshLockout(
        state: AuthLockoutState,
        nowElapsedMs: Long,
        currentBootCount: Int,
    ): AuthLockoutState {
        if (state.remainingLockSeconds <= 0) {
            return state.copy(remainingLockSeconds = 0)
        }
        val rebooted = state.lockBootCount != currentBootCount || nowElapsedMs < state.lockStartElapsedMs
        return if (rebooted) {
            // Continue remaining cooldown after reboot so power-cycling cannot bypass the 60s lock.
            state.copy(
                lockStartElapsedMs = nowElapsedMs,
                lockBootCount = currentBootCount,
            )
        } else {
            val elapsedSec = ((nowElapsedMs - state.lockStartElapsedMs) / MILLIS_PER_SECOND).toInt()
            val remaining = (state.remainingLockSeconds - elapsedSec).coerceAtLeast(0)
            if (remaining == 0) {
                AuthLockoutState()
            } else {
                state.copy(
                    remainingLockSeconds = remaining,
                    lockStartElapsedMs = nowElapsedMs,
                )
            }
        }
    }

    fun verify(
        directions: List<DpadDirection>,
        record: PasswordHashRecord,
        lockoutState: AuthLockoutState,
        nowElapsedMs: Long,
        currentBootCount: Int,
    ): PasswordVerifyResult {
        val refreshed = refreshLockout(lockoutState, nowElapsedMs, currentBootCount)
        return when {
            refreshed.remainingLockSeconds > 0 ->
                PasswordVerifyResult.LockedOut(refreshed, refreshed.remainingLockSeconds)
            !isValidLength(directions) -> PasswordVerifyResult.InvalidLength
            else -> verifyHashAndRecordAttempt(directions, record, refreshed, nowElapsedMs, currentBootCount)
        }
    }

    private fun verifyHashAndRecordAttempt(
        directions: List<DpadDirection>,
        record: PasswordHashRecord,
        refreshed: AuthLockoutState,
        nowElapsedMs: Long,
        currentBootCount: Int,
    ): PasswordVerifyResult {
        val salt = Base64.getDecoder().decode(record.saltBase64)
        val expectedHash = Base64.getDecoder().decode(record.hashBase64)
        val actualHash = deriveHash(directions, salt, record.iterations)
        val matched = MessageDigest.isEqual(expectedHash, actualHash)
        Arrays.fill(actualHash, 0.toByte())

        return if (matched) {
            PasswordVerifyResult.Success(AuthLockoutState())
        } else {
            val newFailed = refreshed.failedCount + 1
            if (newFailed >= MAX_FAILED_ATTEMPTS) {
                val locked =
                    AuthLockoutState(
                        failedCount = newFailed,
                        remainingLockSeconds = LOCKOUT_DURATION_SECONDS,
                        lockStartElapsedMs = nowElapsedMs,
                        lockBootCount = currentBootCount,
                    )
                PasswordVerifyResult.LockedOut(locked, LOCKOUT_DURATION_SECONDS)
            } else {
                val updated = refreshed.copy(failedCount = newFailed)
                PasswordVerifyResult.WrongPassword(
                    updatedLockout = updated,
                    remainingAttempts = MAX_FAILED_ATTEMPTS - newFailed,
                )
            }
        }
    }

    private fun deriveHash(
        directions: List<DpadDirection>,
        salt: ByteArray,
        iterations: Int,
    ): ByteArray {
        val chars = CharArray(directions.size) { idx -> directionCode(directions[idx]) }
        val spec = PBEKeySpec(chars, salt, iterations, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            Arrays.fill(chars, '\u0000')
        }
    }

    private fun directionCode(direction: DpadDirection): Char =
        when (direction) {
            DpadDirection.UP -> 'U'
            DpadDirection.DOWN -> 'D'
            DpadDirection.LEFT -> 'L'
            DpadDirection.RIGHT -> 'R'
        }

    companion object {
        const val MIN_LENGTH = 4
        const val MAX_LENGTH = 8
        const val MAX_FAILED_ATTEMPTS = 5
        const val LOCKOUT_DURATION_SECONDS = 60
        private const val SALT_BYTES = 16
        private const val KEY_LENGTH_BITS = 256
        private const val MILLIS_PER_SECOND = 1_000L
        private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    }
}
