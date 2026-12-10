package com.childrentv.launcher.data

import com.childrentv.launcher.domain.model.AuthLockoutState
import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.DaySchedule
import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.model.PasswordHashRecord
import com.childrentv.launcher.domain.model.UsageSnapshot
import com.childrentv.launcher.domain.model.WeeklyTimeRules
import com.childrentv.launcher.domain.state.IdentityStateMachine
import kotlinx.serialization.Serializable

/**
 * Full persisted launcher configuration & daily usage state.
 */
data class LauncherPersistedState(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val initialized: Boolean = false,
    val externalRecoveryVerified: Boolean = false,
    val slots: List<String?> = List(12) { null },
    val hiddenEntryPreset: HiddenEntryPreset = HiddenEntryPreset.KONAMI_SIX,
    val parentIdleTimeoutMinutes: Int = IdentityStateMachine.DEFAULT_IDLE_TIMEOUT_MINUTES,
    val passwordRecord: PasswordHashRecord? = null,
    val authLockout: AuthLockoutState = AuthLockoutState(),
    val activeLockByParent: Boolean = false,
    val weeklyTimeRules: WeeklyTimeRules = WeeklyTimeRules(),
    val tempGrant: DailyTempGrant = DailyTempGrant(dateIso = ""),
    val usageSnapshot: UsageSnapshot = UsageSnapshot(dateIso = ""),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

@Serializable
internal data class LauncherStateDto(
    val schemaVersion: Int = LauncherPersistedState.CURRENT_SCHEMA_VERSION,
    val initialized: Boolean = false,
    val externalRecoveryVerified: Boolean = false,
    val slots: List<String?> = List(12) { null },
    val hiddenEntryPreset: String = HiddenEntryPreset.KONAMI_SIX.name,
    val parentIdleTimeoutMinutes: Int = IdentityStateMachine.DEFAULT_IDLE_TIMEOUT_MINUTES,
    val passwordRecord: PasswordRecordDto? = null,
    val authLockout: AuthLockoutDto = AuthLockoutDto(),
    val activeLockByParent: Boolean = false,
    val weeklyTimeRules: WeeklyTimeRulesDto = WeeklyTimeRulesDto(),
    val tempGrant: DailyTempGrantDto = DailyTempGrantDto(),
    val usageSnapshot: UsageSnapshotDto = UsageSnapshotDto(),
)

@Serializable
internal data class PasswordRecordDto(
    val saltBase64: String,
    val hashBase64: String,
    val iterations: Int,
)

@Serializable
internal data class AuthLockoutDto(
    val failedCount: Int = 0,
    val remainingLockSeconds: Int = 0,
    val lockStartElapsedMs: Long = 0L,
    val lockBootCount: Int = 0,
)

@Serializable
internal data class TimeWindowDto(
    val startMinute: Int,
    val endMinute: Int,
)

@Serializable
internal data class DayScheduleDto(
    val dailyQuotaMinutes: Int = DaySchedule.DEFAULT_DAILY_QUOTA_MINUTES,
    val windows: List<TimeWindowDto> = emptyList(),
)

@Serializable
internal data class WeeklyTimeRulesDto(
    val quotaEnabled: Boolean = false,
    val windowEnabled: Boolean = false,
    val days: Map<Int, DayScheduleDto> = emptyMap(),
)

@Serializable
internal data class DailyTempGrantDto(
    val dateIso: String = "",
    val extraQuotaMinutes: Int = 0,
    val windowExempt: Boolean = false,
    val unlimitedToday: Boolean = false,
)

@Serializable
internal data class UsageSnapshotDto(
    val dateIso: String = "",
    val usedSeconds: Int = 0,
    val lastKnownWallClockMs: Long = 0L,
    val clockTampered: Boolean = false,
)

internal fun LauncherPersistedState.toDto(): LauncherStateDto =
    LauncherStateDto(
        schemaVersion = schemaVersion,
        initialized = initialized,
        externalRecoveryVerified = externalRecoveryVerified,
        slots = slots,
        hiddenEntryPreset = hiddenEntryPreset.name,
        parentIdleTimeoutMinutes = parentIdleTimeoutMinutes,
        passwordRecord =
            passwordRecord?.let {
                PasswordRecordDto(it.saltBase64, it.hashBase64, it.iterations)
            },
        authLockout =
            AuthLockoutDto(
                failedCount = authLockout.failedCount,
                remainingLockSeconds = authLockout.remainingLockSeconds,
                lockStartElapsedMs = authLockout.lockStartElapsedMs,
                lockBootCount = authLockout.lockBootCount,
            ),
        activeLockByParent = activeLockByParent,
        weeklyTimeRules =
            WeeklyTimeRulesDto(
                quotaEnabled = weeklyTimeRules.quotaEnabled,
                windowEnabled = weeklyTimeRules.windowEnabled,
                days =
                    weeklyTimeRules.days.mapValues { (_, schedule) ->
                        DayScheduleDto(
                            dailyQuotaMinutes = schedule.dailyQuotaMinutes,
                            windows = schedule.windows.map { TimeWindowDto(it.startMinute, it.endMinute) },
                        )
                    },
            ),
        tempGrant =
            DailyTempGrantDto(
                dateIso = tempGrant.dateIso,
                extraQuotaMinutes = tempGrant.extraQuotaMinutes,
                windowExempt = tempGrant.windowExempt,
                unlimitedToday = tempGrant.unlimitedToday,
            ),
        usageSnapshot =
            UsageSnapshotDto(
                dateIso = usageSnapshot.dateIso,
                usedSeconds = usageSnapshot.usedSeconds,
                lastKnownWallClockMs = usageSnapshot.lastKnownWallClockMs,
                clockTampered = usageSnapshot.clockTampered,
            ),
    )

internal fun LauncherStateDto.toDomain(): LauncherPersistedState {
    val preset =
        HiddenEntryPreset.entries.firstOrNull { it.name == hiddenEntryPreset }
            ?: HiddenEntryPreset.KONAMI_SIX
    val normalizedDays =
        (1..7).associateWith { day ->
            val dto = weeklyTimeRules.days[day]
            if (dto == null) {
                DaySchedule()
            } else {
                val validWindows =
                    dto.windows.mapNotNull { w ->
                        runCatching { DailyTimeWindow(w.startMinute, w.endMinute) }.getOrNull()
                    }
                DaySchedule(
                    dailyQuotaMinutes = dto.dailyQuotaMinutes.coerceAtLeast(0),
                    windows = validWindows,
                )
            }
        }
    return LauncherPersistedState(
        schemaVersion = schemaVersion,
        initialized = initialized,
        externalRecoveryVerified = externalRecoveryVerified,
        slots = List(12) { idx -> slots.getOrNull(idx)?.takeIf { it.isNotBlank() } },
        hiddenEntryPreset = preset,
        parentIdleTimeoutMinutes = parentIdleTimeoutMinutes,
        passwordRecord = passwordRecord?.let { PasswordHashRecord(it.saltBase64, it.hashBase64, it.iterations) },
        authLockout =
            AuthLockoutState(
                failedCount = authLockout.failedCount,
                remainingLockSeconds = authLockout.remainingLockSeconds,
                lockStartElapsedMs = authLockout.lockStartElapsedMs,
                lockBootCount = authLockout.lockBootCount,
            ),
        activeLockByParent = activeLockByParent,
        weeklyTimeRules =
            WeeklyTimeRules(
                quotaEnabled = weeklyTimeRules.quotaEnabled,
                windowEnabled = weeklyTimeRules.windowEnabled,
                days = normalizedDays,
            ),
        tempGrant =
            DailyTempGrant(
                dateIso = tempGrant.dateIso,
                extraQuotaMinutes = tempGrant.extraQuotaMinutes,
                windowExempt = tempGrant.windowExempt,
                unlimitedToday = tempGrant.unlimitedToday,
            ),
        usageSnapshot =
            UsageSnapshot(
                dateIso = usageSnapshot.dateIso,
                usedSeconds = usageSnapshot.usedSeconds,
                lastKnownWallClockMs = usageSnapshot.lastKnownWallClockMs,
                clockTampered = usageSnapshot.clockTampered,
            ),
    )
}
