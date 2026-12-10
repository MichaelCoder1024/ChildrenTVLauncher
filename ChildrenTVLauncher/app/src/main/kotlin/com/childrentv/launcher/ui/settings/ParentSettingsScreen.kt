package com.childrentv.launcher.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import com.childrentv.launcher.domain.model.DailyTempGrant
import com.childrentv.launcher.domain.model.HiddenEntryPreset
import com.childrentv.launcher.domain.model.WeeklyTimeRules
import com.childrentv.launcher.ui.components.ButtonTone
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.SideMenuItem
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.components.TvButton
import com.childrentv.launcher.ui.components.TvSafeArea
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

/**
 * P05 家长设置中心左侧导航栏目枚举。
 */
enum class ParentSettingsSection(
    val title: String,
) {
    TIME_RULES("使用时长与时间段"),
    TEMP_AUTH("临时授权与主动锁定"),
    SECURITY("身份与安全设置"),
    DIAGNOSTICS("管控状态与权限诊断"),
}

/**
 * P09 管控状态与权限诊断页 UI 状态。
 */
data class DiagnosticsUiState(
    val isNativeDefaultHome: Boolean,
    val isAccessibilityActive: Boolean,
    val externalRecoveryVerified: Boolean,
    val safeRecoveryTriggered: Boolean,
)

/**
 * P09 诊断与解除管控操作回调集合。
 */
data class DiagnosticsActions(
    val onRefresh: () -> Unit,
    val onBeginProvisioning: () -> Unit,
    val onOpenHomeSettings: () -> Unit,
    val onOpenAccessibility: () -> Unit,
    val onRollbackToStockHome: () -> Unit,
    val onAcknowledgeSafeRecovery: () -> Unit,
    val onTriggerDebugCrash: () -> Unit,
)

/**
 * P05 家长设置中心整体 UI 状态快照。
 */
data class ParentSettingsUiState(
    val selectedSection: ParentSettingsSection,
    val idleTimeoutMinutes: Int,
    val hiddenEntryPreset: HiddenEntryPreset,
    val weeklyTimeRules: WeeklyTimeRules,
    val selectedWeekdayIso: Int,
    val activeLockByParent: Boolean,
    val tempGrant: DailyTempGrant,
    val diagnostics: DiagnosticsUiState,
    val toastMessage: String?,
)

/**
 * P05 双栏家长设置中心，统一承载 P06（时长与时段）、P07（临时授权与锁定）、
 * P08（身份与安全）及 P09（状态与诊断）面板（UI-03、UI-09～11）。
 */
@Composable
fun ParentSettingsScreen(
    state: ParentSettingsUiState,
    timeRulesActions: TimeRulesActions,
    tempAuthActions: TempAuthActions,
    securityActions: SecurityActions,
    diagnosticsActions: DiagnosticsActions,
    onSelectSection: (ParentSettingsSection) -> Unit,
    onBackToDesktop: () -> Unit,
    onExitParentMode: () -> Unit,
) {
    val menuFocusRequesters = remember { ParentSettingsSection.entries.map { FocusRequester() } }

    LaunchedEffect(Unit) {
        val idx = ParentSettingsSection.entries.indexOf(state.selectedSection).coerceAtLeast(0)
        runCatching { menuFocusRequesters[idx].requestFocus() }
    }

    TvSafeArea(isParentMode = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusPill(text = "家长管理模式", tone = PillTone.PARENT)
                    Text(
                        text = "无操作 ${state.idleTimeoutMinutes} 分钟自动退出 · 计时已暂停",
                        style = CockpitTypography.Caption,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                    TvButton(text = "返回桌面", onClick = onBackToDesktop, tone = ButtonTone.NEUTRAL)
                    TvButton(text = "退出家长身份", onClick = onExitParentMode, tone = ButtonTone.DANGER)
                }
            }

            Spacer(modifier = Modifier.height(CockpitSpacing.Lg))

            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Lg),
            ) {
                Column(
                    modifier =
                        Modifier
                            .width(210.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .background(CockpitColors.SurfaceCard)
                            .padding(CockpitSpacing.Sm),
                    verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Xs),
                ) {
                    ParentSettingsSection.entries.forEachIndexed { idx, section ->
                        SideMenuItem(
                            title = section.title,
                            selected = state.selectedSection == section,
                            onClick = { onSelectSection(section) },
                            modifier = Modifier.focusRequester(menuFocusRequesters[idx]),
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.selectedSection) {
                        ParentSettingsSection.TIME_RULES ->
                            TimeRulesPane(
                                rules = state.weeklyTimeRules,
                                selectedWeekdayIso = state.selectedWeekdayIso,
                                actions = timeRulesActions,
                            )
                        ParentSettingsSection.TEMP_AUTH ->
                            TempAuthPane(
                                activeLockByParent = state.activeLockByParent,
                                tempGrant = state.tempGrant,
                                actions = tempAuthActions,
                            )
                        ParentSettingsSection.SECURITY ->
                            SecuritySettingsPane(
                                hiddenEntryPreset = state.hiddenEntryPreset,
                                idleTimeoutMinutes = state.idleTimeoutMinutes,
                                actions = securityActions,
                            )
                        ParentSettingsSection.DIAGNOSTICS ->
                            ControlDiagnosticsPane(
                                state = state.diagnostics,
                                actions = diagnosticsActions,
                            )
                    }
                }
            }

            Spacer(modifier = Modifier.height(CockpitSpacing.Sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "[方向键] 切换栏目或设置项 · [确认] 修改并即时保存 · [返回] 返回家长桌面",
                    style = CockpitTypography.Caption.copy(color = CockpitColors.TextSecondary),
                )
                if (state.toastMessage != null) {
                    StatusPill(text = state.toastMessage, tone = PillTone.SUCCESS)
                }
            }
        }
    }
}
