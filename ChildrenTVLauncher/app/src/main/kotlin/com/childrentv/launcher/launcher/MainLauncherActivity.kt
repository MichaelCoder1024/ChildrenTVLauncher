package com.childrentv.launcher.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.tv.material3.Text
import com.childrentv.launcher.BuildConfig
import com.childrentv.launcher.app.LauncherApplication
import com.childrentv.launcher.control.AccessibilityStatusChecker
import com.childrentv.launcher.data.CrashGuard
import com.childrentv.launcher.domain.crash.CrashThresholdEngine
import com.childrentv.launcher.domain.state.IdentityState
import com.childrentv.launcher.ui.LauncherRoute
import com.childrentv.launcher.ui.LauncherViewModel
import com.childrentv.launcher.ui.auth.PasswordModal
import com.childrentv.launcher.ui.components.TvButton
import com.childrentv.launcher.ui.desktop.ChildDesktopScreen
import com.childrentv.launcher.ui.desktop.ParentDesktopActions
import com.childrentv.launcher.ui.desktop.ParentDesktopScreen
import com.childrentv.launcher.ui.onboarding.OnboardingActions
import com.childrentv.launcher.ui.onboarding.OnboardingScreen
import com.childrentv.launcher.ui.picker.AddAppScreen
import com.childrentv.launcher.ui.settings.DiagnosticsActions
import com.childrentv.launcher.ui.settings.ParentSettingsScreen
import com.childrentv.launcher.ui.settings.ParentSettingsSection
import com.childrentv.launcher.ui.settings.SecurityActions
import com.childrentv.launcher.ui.settings.TempAuthActions
import com.childrentv.launcher.ui.settings.TimeRulesActions
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Single host activity for Children TV Launcher (P01..P09 + O01 coordination).
 */
class MainLauncherActivity : ComponentActivity() {
    private val container
        get() = (application as LauncherApplication).container

    private val viewModel: LauncherViewModel by viewModels {
        LauncherViewModel.Factory(container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!viewModel.handleBackPressed()) {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            },
        )

        // Roll back any unfinished PROVISIONING session after unexpected restart (DEC-013 P6-3).
        container.homeSwitchManager.rollbackUnfinishedProvisioningIfNeeded()

        // Mark startup stable after 15s of live UI (REQ-060).
        lifecycleScope.launch {
            delay(CrashThresholdEngine.DEFAULT_STABLE_STARTUP_WINDOW_MS)
            CrashGuard.markStableStartup(applicationContext)
        }

        setContent {
            LauncherRootHost(
                viewModel = viewModel,
                onBeginProvisioning = {
                    container.homeSwitchManager.beginProvisioning()
                    viewModel.refreshDiagnostics()
                },
                onOpenHomeSettings = { container.homeSwitchManager.openSystemHomeSettings() },
                onOpenAccessibility = { AccessibilityStatusChecker.openAccessibilitySettings(this) },
                onTriggerDebugCrash = {
                    if (BuildConfig.DEBUG) {
                        error("Controlled debug startup crash for TV-07 verification")
                    }
                },
            )
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onActivityResumed()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onActivityBackgrounded()
    }
}

@Composable
private fun LauncherRootHost(
    viewModel: LauncherViewModel,
    onBeginProvisioning: () -> Unit,
    onOpenHomeSettings: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onTriggerDebugCrash: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent {
                    viewModel.onUserInteraction()
                    false
                },
    ) {
        when (val route = uiState.route) {
            LauncherRoute.Onboarding ->
                OnboardingScreen(
                    state = uiState.onboarding,
                    actions =
                        OnboardingActions(
                            onBeginProvisioning = onBeginProvisioning,
                            onOpenHomeSettings = onOpenHomeSettings,
                            onOpenAccessibility = onOpenAccessibility,
                            onRefreshCapabilities = { viewModel.refreshDiagnostics() },
                            onOpenPasswordSetup = { viewModel.openOnboardingPasswordSetup() },
                            onSelectHiddenPreset = { viewModel.selectHiddenEntryPreset(it) },
                            onVerifyExternalRecoveryDrill = { viewModel.verifyExternalRecoveryDrill() },
                            onPrevStep = { viewModel.onboardingPrevStep() },
                            onNextStep = { viewModel.onboardingNextStep() },
                            onCompleteAndEnable = { viewModel.completeOnboardingAndEnable() },
                            onRequestExit = { viewModel.requestExitOnboarding() },
                            onConfirmExitRollback = { viewModel.confirmExitOnboardingRollback() },
                            onDismissExitDialog = { viewModel.dismissExitOnboarding() },
                        ),
                )

            LauncherRoute.Desktop ->
                if (uiState.identityState == IdentityState.PARENT) {
                    ParentDesktopScreen(
                        state = uiState.parentDesktop,
                        actions =
                            ParentDesktopActions(
                                onOpenTempAuth = { viewModel.openSettings(ParentSettingsSection.TEMP_AUTH) },
                                onOpenSettings = { viewModel.openSettings(ParentSettingsSection.TIME_RULES) },
                                onExitParentMode = { viewModel.exitParentMode() },
                                onFocusSlotChanged = { viewModel.onParentFocusSlotChanged(it) },
                                onClickEmptySlot = { viewModel.openAddAppPicker(it) },
                                onClickOccupiedSlot = { viewModel.openAppActionMenu(it) },
                                onStartMoveMode = { viewModel.startMoveMode(it) },
                                onConfirmMoveTarget = { viewModel.confirmMoveTarget(it) },
                                onCancelMoveMode = { viewModel.cancelMoveMode() },
                                onRequestRemoveSlot = { viewModel.requestRemoveSlot(it) },
                                onConfirmRemoveSlot = { viewModel.confirmRemoveSlot(it) },
                                onDismissModal = { viewModel.dismissParentModal() },
                            ),
                    )
                } else {
                    ChildDesktopScreen(
                        state = uiState.childDesktop,
                        slotLayoutEngine = viewModel.slotLayoutEngine,
                        onFocusSlotChanged = { viewModel.onChildFocusSlotChanged(it) },
                        onLaunchApp = { viewModel.launchChildApp(it) },
                        onHiddenKeyInput = { viewModel.onHiddenKeyInput(it) },
                    )
                }

            is LauncherRoute.AddAppPicker ->
                AddAppScreen(
                    targetSlotIndex = route.targetSlotIndex,
                    selectedCount = uiState.parentDesktop.slots.count { it != null },
                    candidates = uiState.selectableApps,
                    onSelectApp = { app -> viewModel.assignAppToSlot(route.targetSlotIndex, app) },
                    onBack = { viewModel.backToParentDesktop() },
                )

            is LauncherRoute.Settings ->
                ParentSettingsScreen(
                    state = uiState.settings,
                    timeRulesActions =
                        TimeRulesActions(
                            onToggleQuotaEnabled = { viewModel.toggleQuotaEnabled() },
                            onToggleWindowEnabled = { viewModel.toggleWindowEnabled() },
                            onSelectWeekday = { viewModel.selectWeekday(it) },
                            onUpdateDailyQuota = { day, min -> viewModel.updateDailyQuota(day, min) },
                            onSaveWindow = { day, idx, window -> viewModel.saveTimeWindow(day, idx, window) },
                            onDeleteWindow = { day, idx -> viewModel.deleteTimeWindow(day, idx) },
                            onCopyToWeekdays = { viewModel.copyScheduleToWeekdays(it) },
                            onCopyToAllDays = { viewModel.copyScheduleToAllDays(it) },
                        ),
                    tempAuthActions =
                        TempAuthActions(
                            onSetActiveLock = { viewModel.setActiveLockByParent(it) },
                            onAddExtraQuotaMinutes = { viewModel.addExtraQuotaMinutes(it) },
                            onToggleWindowExempt = { viewModel.toggleWindowExemptToday() },
                            onToggleUnlimitedToday = { viewModel.toggleUnlimitedToday() },
                        ),
                    securityActions =
                        SecurityActions(
                            onRequestChangePassword = { viewModel.requestChangePassword() },
                            onSelectHiddenPreset = { viewModel.selectHiddenEntryPreset(it) },
                            onSelectIdleTimeout = { viewModel.selectIdleTimeoutMinutes(it) },
                        ),
                    diagnosticsActions =
                        DiagnosticsActions(
                            onRefresh = { viewModel.refreshDiagnostics() },
                            onBeginProvisioning = onBeginProvisioning,
                            onOpenHomeSettings = onOpenHomeSettings,
                            onOpenAccessibility = onOpenAccessibility,
                            onRollbackToStockHome = { viewModel.disableControlAndReturnStockHome() },
                            onAcknowledgeSafeRecovery = { viewModel.acknowledgeSafeRecoveryDialog() },
                            onTriggerDebugCrash = onTriggerDebugCrash,
                        ),
                    onSelectSection = { viewModel.openSettings(it) },
                    onBackToDesktop = { viewModel.backToParentDesktop() },
                    onExitParentMode = { viewModel.exitParentMode() },
                )
        }

        if (uiState.showPasswordModal) {
            PasswordModal(
                state = uiState.passwordModal,
                onSubmit = { viewModel.submitPassword(it) },
                onDismiss = { viewModel.dismissPasswordModal() },
            )
        }

        if (uiState.showSafeRecoveryDialog) {
            SafeRecoveryNoticeModal(onAcknowledge = { viewModel.acknowledgeSafeRecoveryDialog() })
        }
    }
}

@Composable
private fun SafeRecoveryNoticeModal(onAcknowledge: () -> Unit) {
    val okFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { okFocus.requestFocus() } }

    Box(
        modifier = Modifier.fillMaxSize().background(CockpitColors.SurfaceModalScrim),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .width(460.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(BorderStroke(1.5.dp, CockpitColors.SemanticDanger), RoundedCornerShape(14.dp))
                    .padding(CockpitSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = "已自动恢复原系统桌面", style = CockpitTypography.H1)
            Text(
                text = "上次启动期间检测到连续异常，为防止电视无法正常使用，系统已自动停用儿童桌面保护并恢复原系统桌面。请检查状态后按需重新启用。",
                style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
            )
            TvButton(
                text = "我知道了",
                onClick = onAcknowledge,
                modifier = Modifier.focusRequester(okFocus),
            )
        }
    }
}
