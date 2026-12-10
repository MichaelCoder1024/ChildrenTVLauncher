package com.childrentv.launcher.control

import android.content.Context
import android.provider.Settings
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference

/**
 * 外部紧急恢复（ADB 演练）检测结果（REQ-005）。
 */
enum class ExternalRecoveryCheckResult {
    /** 已实测收到一次性演练令牌广播且设备已开启 ADB 调试。 */
    VERIFIED,

    /** 电视未开启 ADB 调试，无法完成外部恢复实测。 */
    ADB_NOT_ENABLED,

    /** 已开启 ADB 调试，但尚未观察到本次会话的演练命令生效。 */
    DRILL_NOT_COMPLETED,
}

/**
 * 基于一次性随机挑战令牌（6 位字母数字）实测验证外部 ADB 紧急恢复链路（REQ-005）。
 * 严禁仅通过勾选框跳过实测验证。
 */
object ExternalRecoveryVerifier {
    const val ACTION_EXTERNAL_RECOVERY_DRILL = "com.childrentv.launcher.ACTION_EXTERNAL_RECOVERY_DRILL"
    const val EXTRA_TOKEN = "token"

    private const val TOKEN_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val TOKEN_LENGTH = 6

    private val random = SecureRandom()
    private val activeToken = AtomicReference<String?>(null)

    @Volatile
    private var drillObservedInSession: Boolean = false

    fun getOrCreateChallengeToken(): String = activeToken.get() ?: generateNewChallengeToken()

    fun generateNewChallengeToken(): String {
        val token =
            buildString(TOKEN_LENGTH) {
                repeat(TOKEN_LENGTH) {
                    append(TOKEN_CHARS[random.nextInt(TOKEN_CHARS.length)])
                }
            }
        activeToken.set(token)
        drillObservedInSession = false
        return token
    }

    fun isAdbEnabled(context: Context): Boolean =
        runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        }.getOrDefault(false)

    /**
     * Validates an incoming ADB drill broadcast token. Consumes the one-time token on match.
     */
    fun acceptDrillToken(
        receivedToken: String?,
        adbEnabled: Boolean,
    ): Boolean {
        val expected = activeToken.get()
        val matched =
            adbEnabled &&
                !expected.isNullOrBlank() &&
                receivedToken != null &&
                receivedToken.equals(expected, ignoreCase = true)
        if (matched) {
            drillObservedInSession = true
            activeToken.set(null)
        }
        return matched
    }

    fun evaluate(
        adbEnabled: Boolean,
        drillObserved: Boolean = drillObservedInSession,
    ): ExternalRecoveryCheckResult =
        when {
            !adbEnabled -> ExternalRecoveryCheckResult.ADB_NOT_ENABLED
            drillObserved -> ExternalRecoveryCheckResult.VERIFIED
            else -> ExternalRecoveryCheckResult.DRILL_NOT_COMPLETED
        }

    fun verifyOnDevice(context: Context): ExternalRecoveryCheckResult =
        evaluate(adbEnabled = isAdbEnabled(context), drillObserved = drillObservedInSession)

    fun resetForTest() {
        activeToken.set(null)
        drillObservedInSession = false
    }
}
