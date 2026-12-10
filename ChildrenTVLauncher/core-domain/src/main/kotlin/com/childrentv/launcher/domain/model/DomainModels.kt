package com.childrentv.launcher.domain.model

/**
 * 遥控器四向方向键枚举，用于家长方向键密码输入（DEC-010）。
 */
enum class DpadDirection {
    UP,
    DOWN,
    LEFT,
    RIGHT,
}

/**
 * 遥控器隐藏入口按键枚举，包含四向键与返回键。
 */
enum class HiddenKeyInput {
    UP,
    DOWN,
    LEFT,
    RIGHT,
    BACK,
}

/**
 * 家长模式遥控器隐藏入口预设组合（DEC-010）。
 */
enum class HiddenEntryPreset {
    /** 默认方案 A：上、上、下、下、左、右（单步间隔 ≤ 2.5 秒）。 */
    KONAMI_SIX,

    /** 备选方案 B：左、左、右、右、上、下（单步间隔 ≤ 2.5 秒）。 */
    LEFT_RIGHT_SIX,

    /** 备选方案 C：连续按返回键 5 次（单步间隔 ≤ 0.8 秒）。 */
    BACK_FIVE_TAPS,
}

/**
 * 儿童端使用状态被锁定的具体原因，按策略优先级排序（REQ-030～035、REQ-050）。
 */
enum class LockReason {
    /** 核心管控能力（默认桌面或无障碍服务）失效。 */
    CAPABILITY_INVALID,

    /** 家长主动开启一键锁定。 */
    PARENT_ACTIVE_LOCK,

    /** 检测到系统时间被异常回拨或篡改。 */
    SYSTEM_CLOCK_TAMPERED,

    /** 当前时间不在当日允许使用时间段内。 */
    OUTSIDE_TIME_WINDOW,

    /** 当日累计观看时长已耗尽。 */
    DAILY_QUOTA_EXHAUSTED,
}

/**
 * 儿童端当前使用状态：允许启动白名单应用或已锁定。
 */
sealed interface ChildUsageState {
    /** 允许使用，可正常启动白名单应用。 */
    data object Allowed : ChildUsageState

    /**
     * 已锁定状态，禁止启动白名单应用。
     *
     * @property reason 最高优先级的锁定原因。
     * @property nextWindowStartMinute 若因不在允许时段锁定，记录下一次可用时段的起始分钟数（0～1439）。
     */
    data class Locked(
        val reason: LockReason,
        val nextWindowStartMinute: Int? = null,
    ) : ChildUsageState
}

/**
 * 单日内的允许使用时间段，范围严格限定在当日 00:00（0）至 23:59（1439），不支持跨天（DEC-010）。
 *
 * @property startMinute 起始分钟数（含），范围 0～1439。
 * @property endMinute 结束分钟数（不含），必须大于 [startMinute]。
 */
data class DailyTimeWindow(
    val startMinute: Int,
    val endMinute: Int,
) {
    init {
        require(startMinute in MIN_MINUTE..MAX_MINUTE) { "startMinute out of range: $startMinute" }
        require(endMinute in MIN_MINUTE..MAX_MINUTE) { "endMinute out of range: $endMinute" }
        require(endMinute > startMinute) { "endMinute must be greater than startMinute" }
    }

    /** 判断指定分钟数是否落在本时间段内（左闭右开）。 */
    fun contains(minuteOfDay: Int): Boolean = minuteOfDay in startMinute until endMinute

    companion object {
        const val MIN_MINUTE = 0
        const val MAX_MINUTE = 1439
    }
}

/**
 * 单日时长与时间段配置。
 *
 * @property dailyQuotaMinutes 当日可用时长上限（分钟），默认 60 分钟。
 * @property windows 当日允许使用的时间段列表（已按时间排序且互不重叠）。
 */
data class DaySchedule(
    val dailyQuotaMinutes: Int = DEFAULT_DAILY_QUOTA_MINUTES,
    val windows: List<DailyTimeWindow> = emptyList(),
) {
    companion object {
        const val DEFAULT_DAILY_QUOTA_MINUTES = 60
    }
}

/**
 * 按周一至周日（ISO 1..7）组织的周时间规则。
 * 首次安装默认关闭时长与时段总开关（DEC-008）。
 *
 * @property quotaEnabled 是否启用每日时长上限控制。
 * @property windowEnabled 是否启用允许时间段控制。
 * @property days ISO 星期（1=周一 .. 7=周日）到单日规则的映射。
 */
data class WeeklyTimeRules(
    val quotaEnabled: Boolean = false,
    val windowEnabled: Boolean = false,
    val days: Map<Int, DaySchedule> = (1..7).associateWith { DaySchedule() },
) {
    /** 获取指定 ISO 星期（1..7）的单日规则，缺省时返回默认 [DaySchedule]。 */
    fun scheduleForDay(dayOfWeek: Int): DaySchedule = days[dayOfWeek] ?: DaySchedule()
}

/**
 * 家长当日临时授权配置，仅对 [dateIso] 当日有效，跨日自动失效（REQ-036～039）。
 *
 * @property dateIso 生效日期（ISO yyyy-MM-dd）。
 * @property extraQuotaMinutes 当日额外增加的时长（分钟）。
 * @property windowExempt 今日是否免除时间段限制。
 * @property unlimitedToday 今日是否不限时长与时段。
 */
data class DailyTempGrant(
    val dateIso: String,
    val extraQuotaMinutes: Int = 0,
    val windowExempt: Boolean = false,
    val unlimitedToday: Boolean = false,
)

/**
 * 当日儿童使用时长与系统时钟防篡改快照（REQ-031、REQ-039、REQ-058）。
 *
 * @property dateIso 统计日期（ISO yyyy-MM-dd）。
 * @property usedSeconds 当日已累计使用秒数。
 * @property lastKnownWallClockMs 最近一次记录的系统墙钟时间戳（毫秒）。
 * @property clockTampered 是否检测到系统时间回拨或异常篡改。
 */
data class UsageSnapshot(
    val dateIso: String,
    val usedSeconds: Int = 0,
    val lastKnownWallClockMs: Long = 0L,
    val clockTampered: Boolean = false,
)

/**
 * 家长方向键密码的 PBKDF2-HMAC-SHA256 哈希持久化记录（REQ-020、REQ-021）。
 */
data class PasswordHashRecord(
    val saltBase64: String,
    val hashBase64: String,
    val iterations: Int = DEFAULT_ITERATIONS,
) {
    companion object {
        const val DEFAULT_ITERATIONS = 120_000
    }
}

/**
 * 家长密码连续输错后的防暴力破解锁定状态（REQ-022）。
 *
 * @property failedCount 当前连续输错次数。
 * @property remainingLockSeconds 剩余锁定秒数（0 表示未锁定）。
 * @property lockStartElapsedMs 进入锁定时的单调时钟毫秒数。
 * @property lockBootCount 进入锁定时的系统启动计数，用于识别重启后继续维持锁定。
 */
data class AuthLockoutState(
    val failedCount: Int = 0,
    val remainingLockSeconds: Int = 0,
    val lockStartElapsedMs: Long = 0L,
    val lockBootCount: Int = 0,
)
