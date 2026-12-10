package com.childrentv.launcher.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.ui.components.ButtonTone
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.components.TvButton
import com.childrentv.launcher.ui.components.TvSafeArea
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

private val STEP_TITLES =
    listOf(
        "1. 能力检测",
        "2. 密码与入口",
        "3. 桌面与时长",
        "4. 紧急恢复",
        "5. 启用检查",
    )

/**
 * P01 首次使用 5 步初始化引导页 UI 状态。
 */
data class OnboardingUiState(
    val stepIndex: Int = 0,
    val isNativeDefaultHome: Boolean = false,
    val isAccessibilityActive: Boolean = false,
    val hasPasswordConfigured: Boolean = false,
    val hiddenEntryPreset: HiddenEntryPreset = HiddenEntryPreset.KONAMI_SIX,
    val externalRecoveryVerified: Boolean = false,
    val recoveryDrillToken: String = "",
    val showExitConfirmDialog: Boolean = false,
    val toastMessage: String? = null,
) {
    /** 四项启用前必检项是否全部满足。 */
    val canEnableControl: Boolean
        get() =
            isNativeDefaultHome &&
                isAccessibilityActive &&
                hasPasswordConfigured &&
                externalRecoveryVerified
}

/**
 * P01 首次使用引导页交互回调集合。
 */
data class OnboardingActions(
    val onBeginProvisioning: () -> Unit,
    val onOpenHomeSettings: () -> Unit,
    val onOpenAccessibility: () -> Unit,
    val onRefreshCapabilities: () -> Unit,
    val onOpenPasswordSetup: () -> Unit,
    val onSelectHiddenPreset: (HiddenEntryPreset) -> Unit,
    val onVerifyExternalRecoveryDrill: () -> Unit,
    val onPrevStep: () -> Unit,
    val onNextStep: () -> Unit,
    val onCompleteAndEnable: () -> Unit,
    val onRequestExit: () -> Unit,
    val onConfirmExitRollback: () -> Unit,
    val onDismissExitDialog: () -> Unit,
)

/**
 * P01 五步首次初始化引导向导（UI-04、REQ-001～005、REQ-050、REQ-056、DEC-013）。
 * 依次完成默认桌面与无障碍能力检测、密码与隐藏入口设置、规则说明、ADB 外部恢复实测演练及最终准入检查。
 */
@Composable
fun OnboardingScreen(
    state: OnboardingUiState,
    actions: OnboardingActions,
) {
    val nextButtonFocus = remember { FocusRequester() }
    val finalEnableFocus = remember { FocusRequester() }

    LaunchedEffect(state.stepIndex) {
        if (state.stepIndex < STEP_TITLES.lastIndex) {
            runCatching { nextButtonFocus.requestFocus() }
        } else {
            runCatching { finalEnableFocus.requestFocus() }
        }
    }

    TvSafeArea(isParentMode = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            OnboardingHeader(stepIndex = state.stepIndex, onRequestExit = actions.onRequestExit)
            Spacer(modifier = Modifier.height(CockpitSpacing.Md))

            StepIndicatorBar(activeStep = state.stepIndex)
            Spacer(modifier = Modifier.height(CockpitSpacing.Lg))

            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CockpitColors.SurfaceCard)
                        .border(BorderStroke(1.dp, CockpitColors.BorderSubtle), RoundedCornerShape(14.dp))
                        .padding(CockpitSpacing.Xl),
            ) {
                when (state.stepIndex) {
                    0 -> StepCapabilityCheck(state = state, actions = actions)
                    1 -> StepPasswordAndHiddenEntry(state = state, actions = actions)
                    2 -> StepDesktopAndDurationIntro()
                    3 -> StepExternalRecoveryCheck(state = state, actions = actions)
                    else -> StepFinalEnableCheck(state = state, actions = actions, enableFocus = finalEnableFocus)
                }
            }

            Spacer(modifier = Modifier.height(CockpitSpacing.Md))
            OnboardingFooter(state = state, actions = actions, nextButtonFocus = nextButtonFocus)
        }

        if (state.showExitConfirmDialog) {
            OnboardingExitConfirmDialog(
                onContinue = actions.onDismissExitDialog,
                onExitAndRollback = actions.onConfirmExitRollback,
            )
        }
    }
}

@Composable
private fun OnboardingHeader(
    stepIndex: Int,
    onRequestExit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(text = "首次初始化引导", tone = PillTone.PARENT)
            Text(
                text = STEP_TITLES.getOrElse(stepIndex) { STEP_TITLES.last() },
                style = CockpitTypography.H1,
            )
        }
        TvButton(text = "暂不启用", onClick = onRequestExit, tone = ButtonTone.NEUTRAL)
    }
}

@Composable
private fun StepIndicatorBar(activeStep: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
    ) {
        STEP_TITLES.forEachIndexed { idx, title ->
            val tone =
                when {
                    idx < activeStep -> PillTone.SUCCESS
                    idx == activeStep -> PillTone.PARENT
                    else -> PillTone.NEUTRAL
                }
            StatusPill(text = title, tone = tone, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun StepCapabilityCheck(
    state: OnboardingUiState,
    actions: OnboardingActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
        Text(
            text = "开启儿童桌面保护前，需先完成以下两项系统基础配置：",
            style = CockpitTypography.H2,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
            StatusPill(
                text = if (state.isNativeDefaultHome) "默认桌面接管：已就绪" else "默认桌面接管：未就绪",
                tone = if (state.isNativeDefaultHome) PillTone.SUCCESS else PillTone.WARN,
            )
            StatusPill(
                text = if (state.isAccessibilityActive) "无障碍管控服务：运行中" else "无障碍管控服务：未开启",
                tone = if (state.isAccessibilityActive) PillTone.SUCCESS else PillTone.WARN,
            )
        }
        Text(
            text = "请先点击「开始启用准备」，再分别前往系统设置将本应用设为默认主屏幕并开启无障碍管控服务。",
            style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
            TvButton(text = "开始启用准备", onClick = actions.onBeginProvisioning)
            TvButton(text = "前往默认桌面设置", onClick = actions.onOpenHomeSettings, tone = ButtonTone.NEUTRAL)
            TvButton(text = "前往无障碍设置", onClick = actions.onOpenAccessibility, tone = ButtonTone.NEUTRAL)
            TvButton(text = "刷新检测状态", onClick = actions.onRefreshCapabilities, tone = ButtonTone.NEUTRAL)
        }
    }
}

@Composable
private fun StepPasswordAndHiddenEntry(
    state: OnboardingUiState,
    actions: OnboardingActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "家长方向键密码（4～8 位）", style = CockpitTypography.H2)
            StatusPill(
                text = if (state.hasPasswordConfigured) "已设置" else "未设置",
                tone = if (state.hasPasswordConfigured) PillTone.SUCCESS else PillTone.WARN,
            )
            TvButton(
                text = if (state.hasPasswordConfigured) "重新设置密码" else "立即设置密码",
                onClick = actions.onOpenPasswordSetup,
            )
        }
        Text(text = "选择儿童桌面隐藏家长入口：", style = CockpitTypography.H2)
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
            HiddenEntryPreset.entries.forEach { preset ->
                val selected = state.hiddenEntryPreset == preset
                TvButton(
                    text = if (selected) "✓ ${presetLabel(preset)}" else presetLabel(preset),
                    onClick = { actions.onSelectHiddenPreset(preset) },
                    tone = if (selected) ButtonTone.PARENT else ButtonTone.NEUTRAL,
                )
            }
        }
        Text(
            text = "安全提示：本应用为纯本地离线运行，不提供忘记密码找回或万能后门，请牢记方向键密码。",
            style = CockpitTypography.Caption.copy(color = CockpitColors.TextSecondary),
        )
    }
}

@Composable
private fun StepDesktopAndDurationIntro() {
    Column(verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
        Text(text = "桌面应用与使用时长（此步可跳过）", style = CockpitTypography.H2)
        Text(
            text = "• 初始儿童桌面允许为空（0 个应用），启用后随时可通过隐藏入口进入家长模式添加或整理应用。",
            style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
        )
        Text(
            text = "• 每日使用时长限制与允许观看时间段默认关闭，启用后可在「家长设置」中按周一至周日独立配置。",
            style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
        )
        StatusPill(text = "保持默认即可直接进入下一步", tone = PillTone.CHILD)
    }
}

@Composable
private fun StepExternalRecoveryCheck(
    state: OnboardingUiState,
    actions: OnboardingActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "外部紧急恢复实操验证（启用前必检项）", style = CockpitTypography.H2)
            StatusPill(
                text = if (state.externalRecoveryVerified) "外部恢复：已实测验证" else "外部恢复：未实测验证",
                tone = if (state.externalRecoveryVerified) PillTone.SUCCESS else PillTone.WARN,
            )
        }
        Text(
            text = "请通过电脑连接电视 ADB 执行下方一次性演练命令（将自动触发回退演练并标记已验证）：",
            style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
        )
        Text(
            text =
                "adb shell am broadcast -n com.childrentv.launcher/.control.ExternalRecoveryDrillReceiver " +
                    "-a com.childrentv.launcher.ACTION_EXTERNAL_RECOVERY_DRILL " +
                    "--es token ${state.recoveryDrillToken}",
            style = CockpitTypography.Caption.copy(color = CockpitColors.AccentChildLight),
        )
        Text(
            text = "紧急恢复原桌面命令（遗忘密码或异常时使用）：adb shell pm disable-user --user 0 com.childrentv.launcher",
            style = CockpitTypography.Caption.copy(color = CockpitColors.TextSecondary),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
            TvButton(
                text = "检测外部恢复结果",
                onClick = actions.onVerifyExternalRecoveryDrill,
                tone = ButtonTone.PARENT,
            )
            TvButton(
                text = "验证后恢复启用准备",
                onClick = actions.onBeginProvisioning,
                tone = ButtonTone.NEUTRAL,
            )
        }
        Text(
            text = "提示：检测到外部命令生效后，请点击「验证后恢复启用准备」并在系统设置确认默认桌面，再进入最终启用检查。",
            style = CockpitTypography.Caption.copy(color = CockpitColors.TextMuted),
        )
    }
}

@Composable
private fun StepFinalEnableCheck(
    state: OnboardingUiState,
    actions: OnboardingActions,
    enableFocus: FocusRequester,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
        Text(text = "正式启用前最终准入检查", style = CockpitTypography.H2)
        val coreReady = state.isNativeDefaultHome && state.isAccessibilityActive
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
            StatusPill(
                text = if (coreReady) "核心保护：就绪" else "核心保护：未就绪",
                tone = if (coreReady) PillTone.SUCCESS else PillTone.DANGER,
            )
            StatusPill(
                text = if (state.hasPasswordConfigured) "家长密码：已设" else "家长密码：未设",
                tone = if (state.hasPasswordConfigured) PillTone.SUCCESS else PillTone.DANGER,
            )
            StatusPill(
                text = if (state.externalRecoveryVerified) "外部恢复：已确认" else "外部恢复：未确认",
                tone = if (state.externalRecoveryVerified) PillTone.SUCCESS else PillTone.DANGER,
            )
        }
        Text(
            text =
                if (state.canEnableControl) {
                    "所有必检项已通过！点击下方按钮即可正式启用儿童电视桌面保护。"
                } else {
                    "尚有必检项未满足，为保证管控可靠，暂不允许正式启用。请返回对应步骤完成配置。"
                },
            style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
        )
        TvButton(
            text = "完成并正式启用",
            onClick = actions.onCompleteAndEnable,
            enabled = state.canEnableControl,
            tone = ButtonTone.PARENT,
            modifier = Modifier.focusRequester(enableFocus),
        )
    }
}

@Composable
private fun OnboardingFooter(
    state: OnboardingUiState,
    actions: OnboardingActions,
    nextButtonFocus: FocusRequester,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.toastMessage != null) {
            StatusPill(text = state.toastMessage, tone = PillTone.WARN)
        } else {
            Text(
                text = "[方向键] 移动焦点 · [确认] 操作 · [返回] 上一步或退出引导",
                style = CockpitTypography.Caption,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
            if (state.stepIndex > 0) {
                TvButton(text = "上一步", onClick = actions.onPrevStep, tone = ButtonTone.NEUTRAL)
            }
            if (state.stepIndex < STEP_TITLES.lastIndex) {
                TvButton(
                    text = "下一步",
                    onClick = actions.onNextStep,
                    modifier = Modifier.focusRequester(nextButtonFocus),
                )
            }
        }
    }
}

/**
 * Exit onboarding dialog with default focus strictly on Continue (DEC-013 P6-3).
 */
@Composable
private fun OnboardingExitConfirmDialog(
    onContinue: () -> Unit,
    onExitAndRollback: () -> Unit,
) {
    val continueFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { continueFocus.requestFocus() } }

    Box(
        modifier = Modifier.fillMaxSize().background(CockpitColors.SurfaceModalScrim),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .width(440.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(BorderStroke(1.5.dp, CockpitColors.AccentParent), RoundedCornerShape(14.dp))
                    .padding(CockpitSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Lg),
        ) {
            Text(text = "确认暂不启用儿童桌面？", style = CockpitTypography.H1)
            Text(
                text = "退出引导后将自动回退桌面接管准备，确保电视保持原系统桌面正常使用。",
                style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md, Alignment.End),
            ) {
                TvButton(
                    text = "继续引导",
                    onClick = onContinue,
                    tone = ButtonTone.PARENT,
                    modifier = Modifier.focusRequester(continueFocus),
                )
                TvButton(
                    text = "退出并回退",
                    onClick = onExitAndRollback,
                    tone = ButtonTone.DANGER,
                )
            }
        }
    }
}

fun presetLabel(preset: HiddenEntryPreset): String =
    when (preset) {
        HiddenEntryPreset.KONAMI_SIX -> "上上下下左右"
        HiddenEntryPreset.LEFT_RIGHT_SIX -> "左左右右上下"
        HiddenEntryPreset.BACK_FIVE_TAPS -> "返回键连按 5 次"
    }
