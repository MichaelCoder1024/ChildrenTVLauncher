package com.childrentv.launcher.ui.settings

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.BuildConfig
import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.state.IdentityStateMachine
import com.childrentv.launcher.ui.components.ButtonTone
import com.childrentv.launcher.ui.components.ConfirmDangerDialog
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.SettingToggleRow
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.components.TvButton
import com.childrentv.launcher.ui.onboarding.presetLabel
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

/**
 * P07 临时授权与家长主动锁定面板回调集合。
 */
data class TempAuthActions(
    val onSetActiveLock: (Boolean) -> Unit,
    val onAddExtraQuotaMinutes: (Int) -> Unit,
    val onToggleWindowExempt: () -> Unit,
    val onToggleUnlimitedToday: () -> Unit,
)

/**
 * P08 身份与安全设置面板回调集合。
 */
data class SecurityActions(
    val onRequestChangePassword: () -> Unit,
    val onSelectHiddenPreset: (HiddenEntryPreset) -> Unit,
    val onSelectIdleTimeout: (Int) -> Unit,
)

/**
 * P07 临时授权与家长主动锁定面板（UI-09、REQ-034、REQ-036～038、REQ-049、REQ-055）。
 */
@Composable
fun TempAuthPane(
    activeLockByParent: Boolean,
    tempGrant: DailyTempGrant,
    actions: TempAuthActions,
) {
    var showConfirmActiveLock by remember { mutableStateOf(false) }
    var showCustomQuotaDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
        ) {
            SettingToggleRow(
                title = "家长主动锁定（最高优先级）",
                subtitle = "开启后立即锁定儿童桌面；不受「今日不限时」、次日零点或重启影响，仅家长可解除。",
                checked = activeLockByParent,
                onToggle = {
                    if (activeLockByParent) {
                        actions.onSetActiveLock(false)
                    } else {
                        showConfirmActiveLock = true
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CockpitColors.SurfaceCard)
                        .border(BorderStroke(1.dp, CockpitColors.BorderSubtle), RoundedCornerShape(10.dp))
                        .padding(CockpitSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "临时增加今日额度（仅今日有效，可多次累加）", style = CockpitTypography.Body)
                    StatusPill(
                        text = "今日已加 +${tempGrant.extraQuotaMinutes} 分钟",
                        tone = if (tempGrant.extraQuotaMinutes > 0) PillTone.SUCCESS else PillTone.NEUTRAL,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                    TvButton(text = "+15 分", onClick = { actions.onAddExtraQuotaMinutes(15) })
                    TvButton(text = "+30 分", onClick = { actions.onAddExtraQuotaMinutes(30) })
                    TvButton(text = "+60 分", onClick = { actions.onAddExtraQuotaMinutes(60) })
                    TvButton(
                        text = "自定义...",
                        onClick = { showCustomQuotaDialog = true },
                        tone = ButtonTone.NEUTRAL,
                    )
                }
            }

            SettingToggleRow(
                title = "临时解除今日时间段限制",
                subtitle = "仅今日允许在非设定时间段观看；仍受每日额度与家长主动锁定约束，可随时关闭。",
                checked = tempGrant.windowExempt,
                onToggle = actions.onToggleWindowExempt,
                modifier = Modifier.fillMaxWidth(),
            )

            SettingToggleRow(
                title = "今日不限时",
                subtitle = "仅今日解除时长与时间段限制；不可解除家长主动锁定，次日自动失效，可随时撤销。",
                checked = tempGrant.unlimitedToday,
                onToggle = actions.onToggleUnlimitedToday,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (showConfirmActiveLock) {
            ConfirmDangerDialog(
                title = "确认开启家长主动锁定？",
                message = "开启后儿童将无法使用桌面内任何应用，且跨日或重启后仍保持锁定，直到您再次验证解除。",
                confirmText = "确认锁定",
                onConfirm = {
                    showConfirmActiveLock = false
                    actions.onSetActiveLock(true)
                },
                onDismiss = { showConfirmActiveLock = false },
            )
        }

        if (showCustomQuotaDialog) {
            CustomExtraQuotaDialog(
                onConfirm = { minutes ->
                    showCustomQuotaDialog = false
                    actions.onAddExtraQuotaMinutes(minutes)
                },
                onDismiss = { showCustomQuotaDialog = false },
            )
        }
    }
}

@Composable
private fun CustomExtraQuotaDialog(
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by remember { mutableIntStateOf(20) }
    val confirmFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { confirmFocus.requestFocus() } }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(CockpitColors.SurfaceModalScrim)
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .width(420.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(BorderStroke(1.5.dp, CockpitColors.AccentParent), RoundedCornerShape(14.dp))
                    .padding(CockpitSpacing.Xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Lg),
        ) {
            Text(text = "自定义临时增加今日时长", style = CockpitTypography.H1)
            Text(
                text = "+$minutes 分钟",
                style = CockpitTypography.Display.copy(color = CockpitColors.AccentParentLight),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                TvButton(text = "-10分", onClick = { minutes = (minutes - 10).coerceAtLeast(5) })
                TvButton(text = "-5分", onClick = { minutes = (minutes - 5).coerceAtLeast(5) })
                TvButton(text = "+5分", onClick = { minutes = (minutes + 5).coerceAtMost(240) })
                TvButton(text = "+10分", onClick = { minutes = (minutes + 10).coerceAtMost(240) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
                TvButton(text = "取消", onClick = onDismiss, tone = ButtonTone.NEUTRAL)
                TvButton(
                    text = "确认追加",
                    onClick = { onConfirm(minutes) },
                    modifier = Modifier.focusRequester(confirmFocus),
                )
            }
        }
    }
}

/**
 * P08 身份与安全设置面板（UI-10、REQ-018～021、REQ-025）：支持修改方向键密码、切换隐藏入口及设置无操作自动退出时长。
 */
@Composable
fun SecuritySettingsPane(
    hiddenEntryPreset: HiddenEntryPreset,
    idleTimeoutMinutes: Int,
    actions: SecurityActions,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitColors.SurfaceCard)
                    .border(BorderStroke(1.dp, CockpitColors.BorderSubtle), RoundedCornerShape(10.dp))
                    .padding(CockpitSpacing.Lg),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(text = "家长方向键密码", style = CockpitTypography.Body)
                Text(
                    text = "修改前需先验证当前密码，支持 4～8 位上下左右方向键",
                    style = CockpitTypography.Caption,
                )
            }
            TvButton(text = "修改方向键密码", onClick = actions.onRequestChangePassword)
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitColors.SurfaceCard)
                    .border(BorderStroke(1.dp, CockpitColors.BorderSubtle), RoundedCornerShape(10.dp))
                    .padding(CockpitSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
        ) {
            Text(text = "更换遥控器隐藏操作", style = CockpitTypography.Body)
            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                HiddenEntryPreset.entries.forEach { preset ->
                    val selected = hiddenEntryPreset == preset
                    TvButton(
                        text = if (selected) "✓ ${presetLabel(preset)}" else presetLabel(preset),
                        onClick = { actions.onSelectHiddenPreset(preset) },
                        tone = if (selected) ButtonTone.PARENT else ButtonTone.NEUTRAL,
                    )
                }
            }
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitColors.SurfaceCard)
                    .border(BorderStroke(1.dp, CockpitColors.BorderSubtle), RoundedCornerShape(10.dp))
                    .padding(CockpitSpacing.Lg),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
        ) {
            Text(text = "家长无操作自动退出时长（不提供永不退出）", style = CockpitTypography.Body)
            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                IdentityStateMachine.ALLOWED_TIMEOUT_OPTIONS.forEach { minutes ->
                    val selected = idleTimeoutMinutes == minutes
                    TvButton(
                        text = if (selected) "✓ $minutes 分钟" else "$minutes 分钟",
                        onClick = { actions.onSelectIdleTimeout(minutes) },
                        tone = if (selected) ButtonTone.PARENT else ButtonTone.NEUTRAL,
                    )
                }
            }
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(BorderStroke(1.dp, CockpitColors.SemanticWarn), RoundedCornerShape(10.dp))
                    .padding(CockpitSpacing.Md),
        ) {
            Text(
                text = "安全提示：本应用为纯本地离线运行，不提供忘记密码找回功能，也无万能后门密码。如遗忘密码，请通过外部应急恢复流程恢复原系统桌面。",
                style = CockpitTypography.Caption.copy(color = CockpitColors.TextSecondary),
            )
        }
    }
}

/**
 * P09 管控状态、权限诊断与解除/重新启用管控面板（UI-11、REQ-002、REQ-005、REQ-050～054、REQ-060）。
 */
@Composable
fun ControlDiagnosticsPane(
    state: DiagnosticsUiState,
    actions: DiagnosticsActions,
) {
    var showConfirmDisable by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                StatusPill(
                    text = if (state.isNativeDefaultHome) "默认桌面接管：已就绪" else "默认桌面接管：未就绪",
                    tone = if (state.isNativeDefaultHome) PillTone.SUCCESS else PillTone.WARN,
                )
                StatusPill(
                    text = if (state.isAccessibilityActive) "无障碍管控服务：运行中" else "无障碍管控服务：未开启",
                    tone = if (state.isAccessibilityActive) PillTone.SUCCESS else PillTone.WARN,
                )
                StatusPill(
                    text = if (state.externalRecoveryVerified) "外部恢复：已确认" else "外部恢复：未确认",
                    tone = if (state.externalRecoveryVerified) PillTone.SUCCESS else PillTone.WARN,
                )
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(CockpitColors.SurfaceCard)
                        .border(BorderStroke(1.dp, CockpitColors.BorderSubtle), RoundedCornerShape(10.dp))
                        .padding(CockpitSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Xs),
            ) {
                Text(text = "外部应急恢复与连续崩溃自动保护", style = CockpitTypography.Body)
                Text(
                    text = "• 连续异常启动 3 次将自动停用默认桌面接管并恢复原系统桌面，防止电视无法操作。",
                    style = CockpitTypography.Caption,
                )
                Text(
                    text = "• 外部恢复命令：adb shell pm disable-user --user 0 com.childrentv.launcher",
                    style = CockpitTypography.Caption.copy(color = CockpitColors.AccentChildLight),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                TvButton(text = "刷新诊断状态", onClick = actions.onRefresh, tone = ButtonTone.NEUTRAL)
                TvButton(text = "重新启用准备", onClick = actions.onBeginProvisioning)
                TvButton(text = "默认桌面设置", onClick = actions.onOpenHomeSettings, tone = ButtonTone.NEUTRAL)
                TvButton(text = "无障碍设置", onClick = actions.onOpenAccessibility, tone = ButtonTone.NEUTRAL)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                TvButton(
                    text = "解除管控并恢复原桌面",
                    onClick = { showConfirmDisable = true },
                    tone = ButtonTone.DANGER,
                )
                if (BuildConfig.DEBUG) {
                    TvButton(
                        text = "调试：触发受控崩溃",
                        onClick = actions.onTriggerDebugCrash,
                        tone = ButtonTone.DANGER,
                    )
                }
            }
        }

        if (showConfirmDisable) {
            ConfirmDangerDialog(
                title = "确认解除管控并恢复原桌面？",
                message = "解除后儿童桌面将停止拦截并返回电视原系统桌面，您的应用白名单与时长规则将被保留以便随时重新启用。",
                confirmText = "确认解除",
                onConfirm = {
                    showConfirmDisable = false
                    actions.onRollbackToStockHome()
                },
                onDismiss = { showConfirmDisable = false },
            )
        }
    }
}
