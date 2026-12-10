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

/**
 * 家长方向键密码校验结果。
 */
sealed interface PasswordVerifyResult {
    /** 校验通过，并附带已清零的锁定状态。 */
    data class Success(
        val clearedLockout: AuthLockoutState,
    ) : PasswordVerifyResult

    /** 密码错误但尚未触发锁定，携带更新后的失败计数与剩余可尝试次数。 */
    data class WrongPassword(
        val updatedLockout: AuthLockoutState,
        val remainingAttempts: Int,
    ) : PasswordVerifyResult

    /** 处于或刚触发 60 秒防暴力破解锁定，携带剩余冷却秒数。 */
    data class LockedOut(
        val updatedLockout: AuthLockoutState,
        val remainingSeconds: Int,
    ) : PasswordVerifyResult

    /** 输入长度不在 4～8 位合法范围内。 */
    data object InvalidLength : PasswordVerifyResult
}

/**
 * 基于 PBKDF2-HMAC-SHA256 的 4～8 位方向键密码校验引擎（REQ-020～022、DEC-006、DEC-010）。
 *
 * 支持 16 字节随机盐、120,000 次迭代哈希存储与常量时间比对，以及连续错误 5 次锁定 60 秒且跨重启不绕过。
 */
class PasswordAuthEngine(
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    /** 判断方向键序列长度是否处于 4～8 位合法区间。 */
    fun isValidLength(directions: List<DpadDirection>): Boolean = directions.size in MIN_LENGTH..MAX_LENGTH

    /** 生成加盐 PBKDF2 密码哈希记录，明文字符数组在派生完成后立即清零。 */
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
     * 基于单调时钟与系统启动计数实时刷新锁定倒计时，确保重启电视无法绕过 60 秒冷却。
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
            // 重启后延续剩余冷却秒数，防止通过断电重启绕过 60 秒锁定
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

    /** 校验方向键密码并更新防暴力破解锁定状态。 */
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
