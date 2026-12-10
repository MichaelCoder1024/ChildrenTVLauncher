package com.childrentv.launcher.ui

import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.childrentv.launcher.app.AppContainer
import com.childrentv.launcher.control.AccessibilityStatusChecker
import com.childrentv.launcher.control.ExternalRecoveryCheckResult
import com.childrentv.launcher.control.ExternalRecoveryVerifier
import com.childrentv.launcher.control.GuardAccessibilityService
import com.childrentv.launcher.control.RuntimeGuardState
import com.childrentv.launcher.data.CrashGuard
import com.childrentv.launcher.data.InstalledTvApp
import com.childrentv.launcher.data.LauncherPersistedState
import com.childrentv.launcher.domain.auth.PasswordVerifyResult
import com.childrentv.launcher.domain.layout.SlotEditResult
import com.childrentv.launcher.domain.model.ChildUsageState
import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.DpadDirection
import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.model.HiddenKeyInput
import com.childrentv.launcher.domain.model.LockReason
import com.childrentv.launcher.domain.state.ControlState
import com.childrentv.launcher.domain.state.EnableControlResult
import com.childrentv.launcher.domain.state.IdentityState
import com.childrentv.launcher.domain.state.PolicyEvaluation
import com.childrentv.launcher.domain.state.PolicyEvaluationInput
import com.childrentv.launcher.domain.timing.ReminderEvent
import com.childrentv.launcher.timing.UsageMonitorService
import com.childrentv.launcher.ui.auth.PasswordModalUiState
import com.childrentv.launcher.ui.desktop.ChildDesktopUiState
import com.childrentv.launcher.ui.desktop.ParentDesktopUiState
import com.childrentv.launcher.ui.desktop.ParentEntryFocusTarget
import com.childrentv.launcher.ui.onboarding.OnboardingUiState
import com.childrentv.launcher.ui.settings.DiagnosticsUiState
import com.childrentv.launcher.ui.settings.ParentSettingsSection
import com.childrentv.launcher.ui.settings.ParentSettingsUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 桌面应用内部路由定义。
 */
sealed interface LauncherRoute {
    /** P01 首次使用引导与准入检查页。 */
    data object Onboarding : LauncherRoute

    /** P02 单一儿童桌面（儿童态与家长管理态共用同一视图，按身份切换控制栏）。 */
    data object Desktop : LauncherRoute

    /** P04 添加白名单应用选择页。 */
    data class AddAppPicker(
        val targetSlotIndex: Int,
    ) : LauncherRoute

    /** P05～P09 家长设置侧栏页。 */
    data class Settings(
        val section: ParentSettingsSection = ParentSettingsSection.TIME_RULES,
    ) : LauncherRoute
}

private enum class PasswordFlowMode {
    VERIFY_ENTER_PARENT,
    ONBOARDING_SETUP_FIRST,
    ONBOARDING_SETUP_CONFIRM,
    CHANGE_VERIFY_OLD,
    CHANGE_NEW_FIRST,
    CHANGE_NEW_CONFIRM,
}

/**
 * 儿童电视桌面顶层 UI 状态快照，由 [LauncherViewModel] 统一驱动。
 */
data class LauncherUiState(
    val route: LauncherRoute = LauncherRoute.Desktop,
    val identityState: IdentityState = IdentityState.CHILD,
    val showPasswordModal: Boolean = false,
    val showSafeRecoveryDialog: Boolean = false,
    val onboarding: OnboardingUiState = OnboardingUiState(),
    val passwordModal: PasswordModalUiState = PasswordModalUiState(),
    val childDesktop: ChildDesktopUiState =
        ChildDesktopUiState(
            currentTimeText = "00:00",
            slots = List(12) { null },
            usageState = ChildUsageState.Allowed,
            statusPillText = "今日已看 0 分钟",
            focusedSlotIndex = 0,
            toastMessage = null,
        ),
    val parentDesktop: ParentDesktopUiState =
        ParentDesktopUiState(
            slots = List(12) { null },
            idleTimeoutMinutes = 5,
            focusedSlotIndex = 0,
            entryFocusTarget = ParentEntryFocusTarget.SLOT,
            movingFromSlotIndex = null,
            actionMenuSlotIndex = null,
            confirmRemoveSlotIndex = null,
            toastMessage = null,
        ),
    val selectableApps: List<InstalledTvApp> = emptyList(),
    val settings: ParentSettingsUiState =
        ParentSettingsUiState(
            selectedSection = ParentSettingsSection.TIME_RULES,
            idleTimeoutMinutes = 5,
            hiddenEntryPreset = HiddenEntryPreset.KONAMI_SIX,
            weeklyTimeRules = LauncherPersistedState().weeklyTimeRules,
            selectedWeekdayIso = 1,
            activeLockByParent = false,
            tempGrant = LauncherPersistedState().tempGrant,
            diagnostics =
                DiagnosticsUiState(
                    isNativeDefaultHome = false,
                    isAccessibilityActive = false,
                    externalRecoveryVerified = false,
                    safeRecoveryTriggered = false,
                ),
            toastMessage = null,
        ),
)

/**
 * 儿童电视桌面主 ViewModel，协调引导准入、隐藏入口与密码鉴权、12 坑位管理、时间规则、
 * 临时授权及系统诊断状态同步。
 */
@Suppress("TooManyFunctions", "LargeClass")
class LauncherViewModel(
    private val container: AppContainer,
) : ViewModel() {
    private var persisted: LauncherPersistedState = container.configStore.load()
    private var resolvedSlots: List<InstalledTvApp?> = resolveSlots(persisted.slots)
    private var passwordFlowMode: PasswordFlowMode = PasswordFlowMode.VERIFY_ENTER_PARENT
    private var pendingNewPassword: List<DpadDirection>? = null
    private var toastJob: Job? = null

    private val _uiState =
        MutableStateFlow(
            LauncherUiState(
                route = if (persisted.initialized) LauncherRoute.Desktop else LauncherRoute.Onboarding,
                showSafeRecoveryDialog = CrashGuard.isSafeRecoveryTriggered(container.appContext),
            ),
        )
    val uiState: StateFlow<LauncherUiState> = _uiState.asStateFlow()

    val slotLayoutEngine = container.slotLayoutEngine

    init {
        container.hiddenSequenceMatcher.updatePreset(persisted.hiddenEntryPreset)
        container.identityStateMachine.updateIdleTimeoutMinutes(persisted.parentIdleTimeoutMinutes)
        RuntimeGuardState.onExternalStateChanged = { reloadFromDisk() }
        RuntimeGuardState.onForceExitParentMode = {
            if (container.identityStateMachine.state == IdentityState.PARENT) {
                exitParentMode()
            }
        }
        if (CrashGuard.isControlEnabledFlag(container.appContext)) {
            UsageMonitorService.start(container.appContext)
        }
        refreshStateSnapshot()
        startTicker()
    }

    override fun onCleared() {
        RuntimeGuardState.onExternalStateChanged = null
        RuntimeGuardState.onForceExitParentMode = null
        super.onCleared()
    }

    fun onActivityResumed() {
        RuntimeGuardState.clearAllowedActivePackage()
        reloadFromDisk()
    }

    fun onUserInteraction() {
        container.identityStateMachine.recordUserInteraction(container.clockProvider.elapsedRealtimeMs())
    }

    fun onActivityBackgrounded() {
        if (container.identityStateMachine.state == IdentityState.PARENT) {
            exitParentMode()
        }
    }

    fun acknowledgeSafeRecoveryDialog() {
        CrashGuard.acknowledgeSafeRecovery(container.appContext)
        GuardAccessibilityService.clearCrashGuardSilence()
        _uiState.update { it.copy(showSafeRecoveryDialog = false) }
        refreshStateSnapshot()
    }

    // --- P01 Onboarding (T-017) ---

    fun onboardingNextStep() {
        _uiState.update {
            it.copy(onboarding = it.onboarding.copy(stepIndex = (it.onboarding.stepIndex + 1).coerceAtMost(4)))
        }
        refreshStateSnapshot()
    }

    fun onboardingPrevStep() {
        _uiState.update {
            it.copy(onboarding = it.onboarding.copy(stepIndex = (it.onboarding.stepIndex - 1).coerceAtLeast(0)))
        }
    }

    fun verifyExternalRecoveryDrill() {
        val check =
            if (persisted.externalRecoveryVerified) {
                ExternalRecoveryCheckResult.VERIFIED
            } else {
                ExternalRecoveryVerifier.verifyOnDevice(container.appContext)
            }
        when (check) {
            ExternalRecoveryCheckResult.VERIFIED -> {
                persisted = persisted.copy(externalRecoveryVerified = true)
                persistNow()
                showToast("已实测检测到外部紧急恢复演练生效！")
            }
            ExternalRecoveryCheckResult.ADB_NOT_ENABLED -> {
                persisted = persisted.copy(externalRecoveryVerified = false)
                persistNow()
                showToast("未检测到电视已开启 ADB 调试，无法完成外部恢复实测")
            }
            ExternalRecoveryCheckResult.DRILL_NOT_COMPLETED -> {
                persisted = persisted.copy(externalRecoveryVerified = false)
                persistNow()
                showToast("尚未检测到外部演练命令生效，请先通过 ADB 执行上方演练命令")
            }
        }
        refreshStateSnapshot()
    }

    fun openOnboardingPasswordSetup() {
        passwordFlowMode = PasswordFlowMode.ONBOARDING_SETUP_FIRST
        pendingNewPassword = null
        _uiState.update {
            it.copy(
                showPasswordModal = true,
                passwordModal =
                    PasswordModalUiState(
                        titleOverride = "请设置 4～8 位家长方向键密码",
                        isFirstTimeSetup = true,
                    ),
            )
        }
    }

    fun completeOnboardingAndEnable() {
        val current = _uiState.value.onboarding
        if (!current.canEnableControl) {
            showToast("必检项未全部满足，暂不允许正式启用")
            return
        }
        val result =
            container.homeSwitchManager.completeEnable(
                isAccessibilityActive = current.isAccessibilityActive,
                isPasswordConfigured = current.hasPasswordConfigured,
                isExternalRecoveryVerified = current.externalRecoveryVerified,
            )
        if (result !is EnableControlResult.Enabled) {
            showToast("未检测到默认桌面与核心保护全部就绪，请检查系统设置")
            refreshStateSnapshot()
            return
        }
        persisted = persisted.copy(initialized = true)
        persistNow()
        _uiState.update { it.copy(route = LauncherRoute.Desktop) }
        refreshStateSnapshot()
    }

    fun requestExitOnboarding() {
        _uiState.update { it.copy(onboarding = it.onboarding.copy(showExitConfirmDialog = true)) }
    }

    fun dismissExitOnboarding() {
        _uiState.update { it.copy(onboarding = it.onboarding.copy(showExitConfirmDialog = false)) }
    }

    fun confirmExitOnboardingRollback() {
        container.homeSwitchManager.rollbackToDisabled(requestReturnToStockHome = true)
        UsageMonitorService.stop(container.appContext)
        _uiState.update {
            it.copy(
                route = LauncherRoute.Desktop,
                onboarding = it.onboarding.copy(showExitConfirmDialog = false),
            )
        }
        refreshStateSnapshot()
    }

    // --- Hidden Entry & Password Modal (T-014 / T-018) ---

    fun onHiddenKeyInput(key: HiddenKeyInput) {
        if (container.identityStateMachine.state != IdentityState.CHILD || _uiState.value.showPasswordModal) return
        val matched =
            container.hiddenSequenceMatcher.onKeyPressed(
                key = key,
                nowElapsedMs = container.clockProvider.elapsedRealtimeMs(),
            )
        if (matched) {
            openVerifyPasswordModal()
        }
    }

    fun requestChangePassword() {
        val refreshedLockout = refreshAuthLockout()
        passwordFlowMode = PasswordFlowMode.CHANGE_VERIFY_OLD
        pendingNewPassword = null
        _uiState.update {
            it.copy(
                showPasswordModal = true,
                passwordModal =
                    PasswordModalUiState(
                        titleOverride = "请先验证当前家长方向键密码",
                        remainingLockSeconds = refreshedLockout.remainingLockSeconds,
                    ),
            )
        }
    }

    fun dismissPasswordModal() {
        pendingNewPassword = null
        _uiState.update { it.copy(showPasswordModal = false) }
    }

    fun submitPassword(directions: List<DpadDirection>) {
        when (passwordFlowMode) {
            PasswordFlowMode.VERIFY_ENTER_PARENT -> verifyExistingPassword(directions, onVerified = ::enterParentMode)
            PasswordFlowMode.CHANGE_VERIFY_OLD ->
                verifyExistingPassword(
                    directions = directions,
                    onVerified = {
                        passwordFlowMode = PasswordFlowMode.CHANGE_NEW_FIRST
                        _uiState.update {
                            it.copy(
                                passwordModal =
                                    PasswordModalUiState(
                                        titleOverride = "请输入新的 4～8 位方向键密码",
                                        isFirstTimeSetup = true,
                                    ),
                            )
                        }
                    },
                )
            PasswordFlowMode.ONBOARDING_SETUP_FIRST,
            PasswordFlowMode.CHANGE_NEW_FIRST,
            -> handleNewPasswordFirstEntry(directions)
            PasswordFlowMode.ONBOARDING_SETUP_CONFIRM,
            PasswordFlowMode.CHANGE_NEW_CONFIRM,
            -> handleNewPasswordConfirmEntry(directions)
        }
    }

    // --- Parent Desktop & Slots (T-015) ---

    /**
     * 退出家长模式并切回儿童态；若此时进入儿童允许态，按 DEC-011 #4 立即重算剩余时长提醒标记。
     */
    fun exitParentMode() {
        container.identityStateMachine.exitParentMode()
        RuntimeGuardState.isParentMode = false
        _uiState.update {
            it.copy(
                route = LauncherRoute.Desktop,
                identityState = IdentityState.CHILD,
                parentDesktop =
                    it.parentDesktop.copy(
                        movingFromSlotIndex = null,
                        actionMenuSlotIndex = null,
                        confirmRemoveSlotIndex = null,
                        entryFocusTarget = ParentEntryFocusTarget.SLOT,
                    ),
            )
        }
        val evaluation = refreshStateSnapshot()
        if (evaluation.usageState is ChildUsageState.Allowed) {
            val reminder =
                container.reminderScheduler.onEnterAllowedOrRuleChanged(
                    evaluation.effectiveRemainingSeconds,
                )
            if (reminder != ReminderEvent.NONE) {
                GuardAccessibilityService.showReminderOverlay(reminder)
            }
        }
    }

    fun onChildFocusSlotChanged(slotIndex: Int) {
        _uiState.update { it.copy(childDesktop = it.childDesktop.copy(focusedSlotIndex = slotIndex)) }
    }

    fun onParentFocusSlotChanged(slotIndex: Int) {
        _uiState.update {
            it.copy(
                parentDesktop =
                    it.parentDesktop.copy(
                        focusedSlotIndex = slotIndex,
                        entryFocusTarget = ParentEntryFocusTarget.SLOT,
                    ),
            )
        }
    }

    fun launchChildApp(app: InstalledTvApp) {
        if (_uiState.value.childDesktop.usageState !is ChildUsageState.Allowed) return
        val intent = container.packageCatalog.buildLaunchIntent(app.packageName)
        if (intent == null) {
            showToast("应用暂无法启动，请联系家长检查")
            return
        }
        RuntimeGuardState.setAllowedActivePackage(app.packageName)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launched = runCatching { container.appContext.startActivity(intent) }.isSuccess
        if (!launched) {
            RuntimeGuardState.clearAllowedActivePackage()
            showToast("应用暂无法启动，请联系家长检查")
        }
    }

    fun openAddAppPicker(slotIndex: Int) {
        val added = persisted.slots.filterNotNull().toSet()
        val candidates = container.packageCatalog.loadSelectableApps(added)
        _uiState.update {
            it.copy(
                route = LauncherRoute.AddAppPicker(slotIndex),
                selectableApps = candidates,
                parentDesktop = it.parentDesktop.copy(focusedSlotIndex = slotIndex),
            )
        }
    }

    fun assignAppToSlot(
        slotIndex: Int,
        app: InstalledTvApp,
    ) {
        val result = container.slotLayoutEngine.addApp(persisted.slots, slotIndex, app.packageName)
        if (result is SlotEditResult.Success) {
            persisted = persisted.copy(slots = result.slots)
            resolvedSlots = resolveSlots(result.slots)
            persistNow()
            showToast("已将「${app.label}」添加到位置 #${slotIndex + 1}")
        }
        _uiState.update {
            it.copy(
                route = LauncherRoute.Desktop,
                parentDesktop = it.parentDesktop.copy(focusedSlotIndex = slotIndex),
            )
        }
        refreshStateSnapshot()
    }

    fun openAppActionMenu(slotIndex: Int) {
        _uiState.update { it.copy(parentDesktop = it.parentDesktop.copy(actionMenuSlotIndex = slotIndex)) }
    }

    fun startMoveMode(slotIndex: Int) {
        _uiState.update {
            it.copy(
                parentDesktop =
                    it.parentDesktop.copy(
                        actionMenuSlotIndex = null,
                        movingFromSlotIndex = slotIndex,
                        focusedSlotIndex = slotIndex,
                    ),
            )
        }
    }

    fun confirmMoveTarget(targetIndex: Int) {
        val fromIndex = _uiState.value.parentDesktop.movingFromSlotIndex ?: return
        val result = container.slotLayoutEngine.moveOrSwap(persisted.slots, fromIndex, targetIndex)
        if (result is SlotEditResult.Success) {
            persisted = persisted.copy(slots = result.slots)
            resolvedSlots = resolveSlots(result.slots)
            persistNow()
        }
        _uiState.update {
            it.copy(
                parentDesktop =
                    it.parentDesktop.copy(
                        movingFromSlotIndex = null,
                        focusedSlotIndex = targetIndex,
                    ),
            )
        }
        showToast("已调整应用位置")
        refreshStateSnapshot()
    }

    fun cancelMoveMode() {
        val origin = _uiState.value.parentDesktop.movingFromSlotIndex ?: return
        _uiState.update {
            it.copy(
                parentDesktop =
                    it.parentDesktop.copy(
                        movingFromSlotIndex = null,
                        focusedSlotIndex = origin,
                    ),
            )
        }
    }

    fun requestRemoveSlot(slotIndex: Int) {
        _uiState.update {
            it.copy(
                parentDesktop =
                    it.parentDesktop.copy(
                        actionMenuSlotIndex = null,
                        confirmRemoveSlotIndex = slotIndex,
                    ),
            )
        }
    }

    fun confirmRemoveSlot(slotIndex: Int) {
        val updatedSlots = container.slotLayoutEngine.removeApp(persisted.slots, slotIndex)
        persisted = persisted.copy(slots = updatedSlots)
        resolvedSlots = resolveSlots(updatedSlots)
        persistNow()
        _uiState.update {
            it.copy(
                parentDesktop =
                    it.parentDesktop.copy(
                        confirmRemoveSlotIndex = null,
                        focusedSlotIndex = slotIndex,
                    ),
            )
        }
        showToast("已移出儿童桌面")
        refreshStateSnapshot()
    }

    fun dismissParentModal() {
        _uiState.update {
            it.copy(
                parentDesktop =
                    it.parentDesktop.copy(
                        actionMenuSlotIndex = null,
                        confirmRemoveSlotIndex = null,
                    ),
            )
        }
    }

    // --- P05/P06/P07/P08/P09 Settings ---

    fun openSettings(section: ParentSettingsSection) {
        _uiState.update {
            it.copy(
                route = LauncherRoute.Settings(section),
                settings = it.settings.copy(selectedSection = section),
            )
        }
        refreshStateSnapshot()
    }

    fun backToParentDesktop() {
        _uiState.update { it.copy(route = LauncherRoute.Desktop) }
    }

    fun toggleQuotaEnabled() {
        val rules = persisted.weeklyTimeRules
        persisted = persisted.copy(weeklyTimeRules = rules.copy(quotaEnabled = !rules.quotaEnabled))
        persistNow()
        refreshStateSnapshot()
    }

    fun toggleWindowEnabled() {
        val rules = persisted.weeklyTimeRules
        persisted = persisted.copy(weeklyTimeRules = rules.copy(windowEnabled = !rules.windowEnabled))
        persistNow()
        refreshStateSnapshot()
    }

    fun selectWeekday(dayOfWeek: Int) {
        _uiState.update { it.copy(settings = it.settings.copy(selectedWeekdayIso = dayOfWeek.coerceIn(1, 7))) }
    }

    fun updateDailyQuota(
        dayOfWeek: Int,
        minutes: Int,
    ) {
        val rules = persisted.weeklyTimeRules
        val updatedDays = rules.days.toMutableMap()
        updatedDays[dayOfWeek] = rules.scheduleForDay(dayOfWeek).copy(dailyQuotaMinutes = minutes)
        persisted = persisted.copy(weeklyTimeRules = rules.copy(days = updatedDays))
        persistNow()
        showToast("已保存每日时长：$minutes 分钟")
        refreshStateSnapshot()
    }

    fun saveTimeWindow(
        dayOfWeek: Int,
        editingIndex: Int?,
        window: DailyTimeWindow,
    ) {
        val rules = persisted.weeklyTimeRules
        val schedule = rules.scheduleForDay(dayOfWeek)
        val baseList =
            if (editingIndex != null) {
                schedule.windows.filterIndexed { idx, _ -> idx != editingIndex }
            } else {
                schedule.windows
            }
        val merged = container.timeRuleMerger.addWindow(baseList, window)
        val updatedDays = rules.days.toMutableMap()
        updatedDays[dayOfWeek] = schedule.copy(windows = merged.mergedWindows)
        persisted = persisted.copy(weeklyTimeRules = rules.copy(days = updatedDays))
        persistNow()
        showToast(if (merged.didMerge) "重叠或相邻时段已自动合并并保存" else "已保存允许时间段")
        refreshStateSnapshot()
    }

    fun deleteTimeWindow(
        dayOfWeek: Int,
        index: Int,
    ) {
        val rules = persisted.weeklyTimeRules
        val schedule = rules.scheduleForDay(dayOfWeek)
        val updatedWindows = schedule.windows.filterIndexed { idx, _ -> idx != index }
        val updatedDays = rules.days.toMutableMap()
        updatedDays[dayOfWeek] = schedule.copy(windows = updatedWindows)
        persisted = persisted.copy(weeklyTimeRules = rules.copy(days = updatedDays))
        persistNow()
        showToast("已删除该时间段")
        refreshStateSnapshot()
    }

    fun copyScheduleToWeekdays(sourceDay: Int) {
        val copied = container.timeRuleMerger.copyDayToTargets(persisted.weeklyTimeRules, sourceDay, (1..5).toList())
        persisted = persisted.copy(weeklyTimeRules = copied)
        persistNow()
        showToast("已复制到周一至周五")
        refreshStateSnapshot()
    }

    fun copyScheduleToAllDays(sourceDay: Int) {
        val copied = container.timeRuleMerger.copyDayToTargets(persisted.weeklyTimeRules, sourceDay, (1..7).toList())
        persisted = persisted.copy(weeklyTimeRules = copied)
        persistNow()
        showToast("已复制到周一至周日")
        refreshStateSnapshot()
    }

    fun setActiveLockByParent(locked: Boolean) {
        persisted = persisted.copy(activeLockByParent = locked)
        persistNow()
        showToast(if (locked) "已开启家长主动锁定" else "已解除家长主动锁定")
        refreshStateSnapshot()
    }

    fun addExtraQuotaMinutes(minutes: Int) {
        val today = LocalDate.now().toString()
        val base = normalizedTodayGrant(today)
        persisted = persisted.copy(tempGrant = base.copy(extraQuotaMinutes = base.extraQuotaMinutes + minutes))
        persistNow()
        showToast("已为今日临时增加 +$minutes 分钟")
        refreshStateSnapshot()
    }

    fun toggleWindowExemptToday() {
        val today = LocalDate.now().toString()
        val base = normalizedTodayGrant(today)
        persisted = persisted.copy(tempGrant = base.copy(windowExempt = !base.windowExempt))
        persistNow()
        refreshStateSnapshot()
    }

    fun toggleUnlimitedToday() {
        val today = LocalDate.now().toString()
        val base = normalizedTodayGrant(today)
        persisted = persisted.copy(tempGrant = base.copy(unlimitedToday = !base.unlimitedToday))
        persistNow()
        refreshStateSnapshot()
    }

    fun selectHiddenEntryPreset(preset: HiddenEntryPreset) {
        container.hiddenSequenceMatcher.updatePreset(preset)
        persisted = persisted.copy(hiddenEntryPreset = preset)
        persistNow()
        showToast("已更新遥控器隐藏操作")
        refreshStateSnapshot()
    }

    fun selectIdleTimeoutMinutes(minutes: Int) {
        container.identityStateMachine.updateIdleTimeoutMinutes(minutes)
        persisted = persisted.copy(parentIdleTimeoutMinutes = minutes)
        persistNow()
        showToast("已设置无操作 $minutes 分钟自动退出")
        refreshStateSnapshot()
    }

    /** 家长主动解除管控并切换回电视原桌面（REQ-052）。 */
    fun disableControlAndReturnStockHome() {
        container.homeSwitchManager.disableControlAndReturnHome()
        refreshStateSnapshot()
    }

    fun refreshDiagnostics() {
        refreshStateSnapshot()
    }

    fun handleBackPressed(): Boolean {
        val current = _uiState.value
        return when {
            current.showPasswordModal -> {
                dismissPasswordModal()
                true
            }
            current.route is LauncherRoute.Onboarding -> {
                if (current.onboarding.stepIndex > 0) {
                    onboardingPrevStep()
                } else {
                    requestExitOnboarding()
                }
                true
            }
            current.identityState == IdentityState.PARENT -> handleParentBack(current)
            else -> CrashGuard.isControlEnabledFlag(container.appContext)
        }
    }

    // --- Private Helpers ---

    private fun openVerifyPasswordModal() {
        if (persisted.passwordRecord == null) {
            passwordFlowMode = PasswordFlowMode.ONBOARDING_SETUP_FIRST
            pendingNewPassword = null
            _uiState.update {
                it.copy(
                    showPasswordModal = true,
                    passwordModal = PasswordModalUiState(isFirstTimeSetup = true),
                )
            }
            return
        }
        val refreshedLockout = refreshAuthLockout()
        passwordFlowMode = PasswordFlowMode.VERIFY_ENTER_PARENT
        _uiState.update {
            it.copy(
                showPasswordModal = true,
                passwordModal = PasswordModalUiState(remainingLockSeconds = refreshedLockout.remainingLockSeconds),
            )
        }
    }

    private fun verifyExistingPassword(
        directions: List<DpadDirection>,
        onVerified: () -> Unit,
    ) {
        val record = persisted.passwordRecord ?: return
        val result =
            container.passwordAuthEngine.verify(
                directions = directions,
                record = record,
                lockoutState = persisted.authLockout,
                nowElapsedMs = container.clockProvider.elapsedRealtimeMs(),
                currentBootCount = currentBootCount(),
            )
        when (result) {
            is PasswordVerifyResult.Success -> {
                persisted = persisted.copy(authLockout = result.clearedLockout)
                persistNow()
                onVerified()
            }
            is PasswordVerifyResult.InvalidLength -> updatePasswordError("请输入 4～8 位方向键密码")
            is PasswordVerifyResult.WrongPassword -> {
                persisted = persisted.copy(authLockout = result.updatedLockout)
                persistNow()
                updatePasswordError("密码不正确，还可尝试 ${result.remainingAttempts} 次")
            }
            is PasswordVerifyResult.LockedOut -> {
                persisted = persisted.copy(authLockout = result.updatedLockout)
                persistNow()
                _uiState.update {
                    it.copy(
                        passwordModal =
                            it.passwordModal.copy(
                                errorMessage = null,
                                remainingLockSeconds = result.remainingSeconds,
                            ),
                    )
                }
            }
        }
    }

    private fun handleNewPasswordFirstEntry(directions: List<DpadDirection>) {
        if (!container.passwordAuthEngine.isValidLength(directions)) {
            updatePasswordError("请输入 4～8 位方向键密码")
            return
        }
        pendingNewPassword = directions
        passwordFlowMode =
            if (passwordFlowMode == PasswordFlowMode.CHANGE_NEW_FIRST) {
                PasswordFlowMode.CHANGE_NEW_CONFIRM
            } else {
                PasswordFlowMode.ONBOARDING_SETUP_CONFIRM
            }
        _uiState.update {
            it.copy(
                passwordModal =
                    PasswordModalUiState(
                        titleOverride = "请再次输入方向键密码确认",
                        isFirstTimeSetup = true,
                        isConfirmingSetup = true,
                    ),
            )
        }
    }

    private fun handleNewPasswordConfirmEntry(directions: List<DpadDirection>) {
        val first = pendingNewPassword
        if (first != directions) {
            pendingNewPassword = null
            passwordFlowMode =
                if (passwordFlowMode == PasswordFlowMode.CHANGE_NEW_CONFIRM) {
                    PasswordFlowMode.CHANGE_NEW_FIRST
                } else {
                    PasswordFlowMode.ONBOARDING_SETUP_FIRST
                }
            _uiState.update {
                it.copy(
                    passwordModal =
                        PasswordModalUiState(
                            titleOverride = "请重新输入 4～8 位方向键密码",
                            isFirstTimeSetup = true,
                            errorMessage = "两次输入不一致，请重新设置",
                        ),
                )
            }
            return
        }
        val record = container.passwordAuthEngine.createPasswordRecord(directions)
        persisted = persisted.copy(passwordRecord = record)
        persistNow()
        pendingNewPassword = null
        val inOnboarding = _uiState.value.route is LauncherRoute.Onboarding
        val isChange = passwordFlowMode == PasswordFlowMode.CHANGE_NEW_CONFIRM
        _uiState.update { it.copy(showPasswordModal = false) }
        when {
            isChange -> showToast("方向键密码已更新")
            inOnboarding -> showToast("家长密码已设置")
            else -> enterParentMode()
        }
        refreshStateSnapshot()
    }

    private fun handleParentBack(current: LauncherUiState): Boolean {
        val isSubRoute =
            current.route is LauncherRoute.AddAppPicker || current.route is LauncherRoute.Settings
        val hasModal =
            current.parentDesktop.confirmRemoveSlotIndex != null ||
                current.parentDesktop.actionMenuSlotIndex != null
        when {
            isSubRoute -> backToParentDesktop()
            hasModal -> dismissParentModal()
            current.parentDesktop.movingFromSlotIndex != null -> cancelMoveMode()
            else -> exitParentMode()
        }
        return true
    }

    /**
     * 进入家长管理模式，并按 DEC-011 #3 决定初始焦点：
     * 能力失效锁屏 -> 家长设置；其他业务锁屏 -> 临时授权与锁定；正常/空态 -> 上次聚焦槽位。
     */
    private fun enterParentMode() {
        val usageState = _uiState.value.childDesktop.usageState
        val focusTarget =
            when {
                usageState is ChildUsageState.Locked && usageState.reason == LockReason.CAPABILITY_INVALID ->
                    ParentEntryFocusTarget.SETTINGS
                usageState is ChildUsageState.Locked -> ParentEntryFocusTarget.TEMP_AUTH
                else -> ParentEntryFocusTarget.SLOT
            }
        container.identityStateMachine.enterParentMode(container.clockProvider.elapsedRealtimeMs())
        RuntimeGuardState.isParentMode = true
        _uiState.update {
            it.copy(
                showPasswordModal = false,
                identityState = IdentityState.PARENT,
                route = LauncherRoute.Desktop,
                parentDesktop = it.parentDesktop.copy(entryFocusTarget = focusTarget),
            )
        }
        refreshStateSnapshot()
    }

    private fun reloadFromDisk() {
        persisted = container.configStore.load()
        resolvedSlots = resolveSlots(persisted.slots)
        refreshStateSnapshot()
    }

    private fun normalizedTodayGrant(todayIso: String) =
        if (persisted.tempGrant.dateIso == todayIso) {
            persisted.tempGrant
        } else {
            persisted.tempGrant.copy(
                dateIso = todayIso,
                extraQuotaMinutes = 0,
                windowExempt = false,
                unlimitedToday = false,
            )
        }

    private fun updatePasswordError(message: String) {
        _uiState.update { it.copy(passwordModal = it.passwordModal.copy(errorMessage = message)) }
    }

    private fun startTicker() {
        viewModelScope.launch {
            while (true) {
                delay(TICK_INTERVAL_MS)
                val nowElapsed = container.clockProvider.elapsedRealtimeMs()
                if (container.identityStateMachine.checkIdleTimeout(nowElapsed)) {
                    exitParentMode()
                }
                if (_uiState.value.showPasswordModal) {
                    val refreshed = refreshAuthLockout()
                    _uiState.update {
                        it.copy(
                            passwordModal =
                                it.passwordModal.copy(
                                    remainingLockSeconds = refreshed.remainingLockSeconds,
                                ),
                        )
                    }
                }
                refreshStateSnapshot()
            }
        }
    }

    private fun refreshAuthLockout() =
        container.passwordAuthEngine
            .refreshLockout(
                state = persisted.authLockout,
                nowElapsedMs = container.clockProvider.elapsedRealtimeMs(),
                currentBootCount = currentBootCount(),
            ).also { updated ->
                if (updated != persisted.authLockout) {
                    persisted = persisted.copy(authLockout = updated)
                    persistNow()
                }
            }

    private fun refreshStateSnapshot(): PolicyEvaluation {
        val now = LocalDateTime.now()
        val timeText = now.format(TIME_FORMATTER)
        val todayIso = LocalDate.now().toString()
        val homeStatus = container.homeSwitchManager.inspectHomeStatus()
        val accActive = AccessibilityStatusChecker.isServiceActive(container.appContext)
        val safeRecovered = CrashGuard.isSafeRecoveryTriggered(container.appContext)
        val evaluation = evaluateChildPolicy(now, todayIso, homeStatus.isNativeDefaultHome && accActive)
        val statusPill = formatChildStatusPill(evaluation)
        val todayGrant = normalizedTodayGrant(todayIso)

        RuntimeGuardState.isChildLocked = evaluation.usageState is ChildUsageState.Locked

        _uiState.update { current ->
            current.copy(
                identityState = container.identityStateMachine.state,
                onboarding =
                    current.onboarding.copy(
                        isNativeDefaultHome = homeStatus.isNativeDefaultHome,
                        isAccessibilityActive = accActive,
                        hasPasswordConfigured = persisted.passwordRecord != null,
                        hiddenEntryPreset = persisted.hiddenEntryPreset,
                        externalRecoveryVerified = persisted.externalRecoveryVerified,
                        recoveryDrillToken =
                            if (persisted.externalRecoveryVerified) {
                                ""
                            } else {
                                ExternalRecoveryVerifier.getOrCreateChallengeToken()
                            },
                    ),
                childDesktop =
                    current.childDesktop.copy(
                        currentTimeText = timeText,
                        slots = resolvedSlots,
                        usageState = evaluation.usageState,
                        statusPillText = statusPill,
                    ),
                parentDesktop =
                    current.parentDesktop.copy(
                        slots = resolvedSlots,
                        idleTimeoutMinutes = persisted.parentIdleTimeoutMinutes,
                    ),
                settings =
                    current.settings.copy(
                        idleTimeoutMinutes = persisted.parentIdleTimeoutMinutes,
                        hiddenEntryPreset = persisted.hiddenEntryPreset,
                        weeklyTimeRules = persisted.weeklyTimeRules,
                        activeLockByParent = persisted.activeLockByParent,
                        tempGrant = todayGrant,
                        diagnostics =
                            DiagnosticsUiState(
                                isNativeDefaultHome = homeStatus.isNativeDefaultHome,
                                isAccessibilityActive = accActive,
                                externalRecoveryVerified = persisted.externalRecoveryVerified,
                                safeRecoveryTriggered = safeRecovered,
                            ),
                    ),
            )
        }
        return evaluation
    }

    private fun evaluateChildPolicy(
        now: LocalDateTime,
        todayIso: String,
        capabilityReady: Boolean,
    ): PolicyEvaluation {
        val capabilityValid = if (!persisted.initialized) true else capabilityReady
        val snapshot =
            if (persisted.usageSnapshot.dateIso == todayIso) {
                persisted.usageSnapshot
            } else {
                persisted.usageSnapshot.copy(dateIso = todayIso, usedSeconds = 0)
            }
        return container.usagePolicyEngine.evaluate(
            PolicyEvaluationInput(
                controlState = ControlState.ENABLED,
                identityState = container.identityStateMachine.state,
                coreCapabilityValid = capabilityValid,
                activeLockByParent = persisted.activeLockByParent,
                rules = persisted.weeklyTimeRules,
                tempGrant = persisted.tempGrant,
                usageSnapshot = snapshot,
                dayOfWeek = now.dayOfWeek.value,
                currentMinuteOfDay = now.hour * 60 + now.minute,
                currentSecondWithinMinute = now.second,
            ),
        )
    }

    private fun formatChildStatusPill(evaluation: PolicyEvaluation): String {
        val usedMinutes = persisted.usageSnapshot.usedSeconds / 60
        return when (evaluation.usageState) {
            is ChildUsageState.Locked -> "今日已用 $usedMinutes 分钟"
            ChildUsageState.Allowed -> {
                val remSec = evaluation.effectiveRemainingSeconds
                if (remSec != null) {
                    val remMin = (remSec + 59) / 60
                    "今日剩余 $remMin 分钟"
                } else {
                    "今日已看 $usedMinutes 分钟"
                }
            }
        }
    }

    private fun resolveSlots(packages: List<String?>): List<InstalledTvApp?> =
        packages.map { pkg -> pkg?.let { container.packageCatalog.resolveApp(it) } }

    private fun persistNow() {
        container.configStore.save(persisted)
    }

    private fun currentBootCount(): Int =
        runCatching {
            Settings.Global.getInt(container.appContext.contentResolver, Settings.Global.BOOT_COUNT, 0)
        }.getOrDefault(0)

    private fun showToast(message: String) {
        toastJob?.cancel()
        setToast(message)
        toastJob =
            viewModelScope.launch {
                delay(TOAST_DURATION_MS)
                setToast(null)
            }
    }

    private fun setToast(message: String?) {
        _uiState.update {
            it.copy(
                onboarding = it.onboarding.copy(toastMessage = message),
                childDesktop = it.childDesktop.copy(toastMessage = message),
                parentDesktop = it.parentDesktop.copy(toastMessage = message),
                settings = it.settings.copy(toastMessage = message),
            )
        }
    }

    class Factory(
        private val container: AppContainer,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LauncherViewModel(container) as T
    }

    companion object {
        private const val TICK_INTERVAL_MS = 1_000L
        private const val TOAST_DURATION_MS = 3_000L
        private val TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}
