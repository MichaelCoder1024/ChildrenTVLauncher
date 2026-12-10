package com.childrentv.launcher.ui.settings

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.domain.model.DailyTimeWindow
import com.childrentv.launcher.domain.model.WeeklyTimeRules
import com.childrentv.launcher.ui.components.ButtonTone
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.SettingToggleRow
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.components.TvButton
import com.childrentv.launcher.ui.components.WeekdayTab
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

private val WEEKDAY_LABELS = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
private const val MIN_QUOTA_MINUTES = 5
private const val MAX_QUOTA_MINUTES = 480
private const val QUOTA_STEP_SMALL = 5
private const val QUOTA_STEP_LARGE = 15
private const val TIME_STEP_MINUTES = 15

/**
 * P06 使用时长与允许时间段面板的交互回调集合。
 */
data class TimeRulesActions(
    val onToggleQuotaEnabled: () -> Unit,
    val onToggleWindowEnabled: () -> Unit,
    val onSelectWeekday: (Int) -> Unit,
    val onUpdateDailyQuota: (dayOfWeek: Int, minutes: Int) -> Unit,
    val onSaveWindow: (dayOfWeek: Int, editingIndex: Int?, window: DailyTimeWindow) -> Unit,
    val onDeleteWindow: (dayOfWeek: Int, index: Int) -> Unit,
    val onCopyToWeekdays: (sourceDay: Int) -> Unit,
    val onCopyToAllDays: (sourceDay: Int) -> Unit,
)

/**
 * P06 使用时长与时间段配置面板（UI-03、REQ-027～030）：
 * 支持每日额度总开关、允许时间段总开关、周一至周日独立配置、重叠时段自动合并及批量复制到工作日/全部。
 */
@Composable
fun TimeRulesPane(
    rules: WeeklyTimeRules,
    selectedWeekdayIso: Int,
    actions: TimeRulesActions,
    modifier: Modifier = Modifier,
) {
    val daySchedule = rules.scheduleForDay(selectedWeekdayIso)
    var showQuotaDialog by remember { mutableStateOf(false) }
    var editingWindowIndex by remember { mutableStateOf<Int?>(null) }
    var showWindowDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            ) {
                SettingToggleRow(
                    title = "每日使用时长限制",
                    subtitle = if (rules.quotaEnabled) "已开启：到达每日额度后锁定" else "已关闭：仍累计今日观看时长",
                    checked = rules.quotaEnabled,
                    onToggle = actions.onToggleQuotaEnabled,
                    modifier = Modifier.weight(1f),
                )
                SettingToggleRow(
                    title = "允许使用时间段",
                    subtitle = if (rules.windowEnabled) "已开启：仅时段内允许观看" else "已关闭：不限制观看时间段",
                    checked = rules.windowEnabled,
                    onToggle = actions.onToggleWindowEnabled,
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
            ) {
                WEEKDAY_LABELS.forEachIndexed { idx, label ->
                    val isoDay = idx + 1
                    WeekdayTab(
                        label = label,
                        selected = selectedWeekdayIso == isoDay,
                        onClick = { actions.onSelectWeekday(isoDay) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${WEEKDAY_LABELS[selectedWeekdayIso - 1]}配置 · 每日额度 ${daySchedule.dailyQuotaMinutes} 分钟",
                    style = CockpitTypography.H2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                    TvButton(text = "调整额度", onClick = { showQuotaDialog = true })
                    TvButton(
                        text = "复制到工作日",
                        onClick = { actions.onCopyToWeekdays(selectedWeekdayIso) },
                        tone = ButtonTone.NEUTRAL,
                    )
                    TvButton(
                        text = "复制到全部",
                        onClick = { actions.onCopyToAllDays(selectedWeekdayIso) },
                        tone = ButtonTone.NEUTRAL,
                    )
                }
            }

            Text(
                text = "允许观看时间段（当日 00:00～23:59，重叠或相邻时段将自动合并）",
                style = CockpitTypography.Caption,
            )

            if (daySchedule.windows.isEmpty()) {
                Text(
                    text = "当日暂未添加允许时间段",
                    style = CockpitTypography.Body.copy(color = CockpitColors.TextMuted),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                    daySchedule.windows.forEachIndexed { idx, window ->
                        TimeWindowRowCard(
                            window = window,
                            onClick = {
                                editingWindowIndex = idx
                                showWindowDialog = true
                            },
                        )
                    }
                }
            }

            TvButton(
                text = "+ 添加允许时间段",
                onClick = {
                    editingWindowIndex = null
                    showWindowDialog = true
                },
            )
            Spacer(modifier = Modifier.height(CockpitSpacing.Sm))
        }

        if (showQuotaDialog) {
            QuotaAdjustDialog(
                dayLabel = WEEKDAY_LABELS[selectedWeekdayIso - 1],
                initialMinutes = daySchedule.dailyQuotaMinutes,
                onSave = { minutes ->
                    actions.onUpdateDailyQuota(selectedWeekdayIso, minutes)
                    showQuotaDialog = false
                },
                onDismiss = { showQuotaDialog = false },
            )
        }

        if (showWindowDialog) {
            val existing = editingWindowIndex?.let { daySchedule.windows.getOrNull(it) }
            TimeWindowEditorDialog(
                initialWindow = existing,
                onSave = { window ->
                    actions.onSaveWindow(selectedWeekdayIso, editingWindowIndex, window)
                    showWindowDialog = false
                },
                onDelete =
                    editingWindowIndex?.let { idx ->
                        {
                            actions.onDeleteWindow(selectedWeekdayIso, idx)
                            showWindowDialog = false
                        }
                    },
                onDismiss = { showWindowDialog = false },
            )
        }
    }
}

@Composable
private fun TimeWindowRowCard(
    window: DailyTimeWindow,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (focused) CockpitColors.SurfaceFocused else CockpitColors.SurfaceCard)
                .border(
                    BorderStroke(
                        if (focused) 2.dp else 1.dp,
                        if (focused) CockpitColors.AccentParentLight else CockpitColors.BorderSubtle,
                    ),
                    shape,
                ).onFocusChanged { focused = it.isFocused }
                .focusable()
                .clickable(onClick = onClick)
                .padding(horizontal = CockpitSpacing.Lg, vertical = CockpitSpacing.Md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${formatMinute(window.startMinute)} - ${formatMinute(window.endMinute)}",
            style = CockpitTypography.H2,
        )
        Text(
            text = "按【确认】编辑 / 删除",
            style =
                CockpitTypography.Caption.copy(
                    color = if (focused) CockpitColors.AccentParentLight else CockpitColors.TextSecondary,
                ),
        )
    }
}

@Composable
private fun QuotaAdjustDialog(
    dayLabel: String,
    initialMinutes: Int,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var minutes by remember { mutableIntStateOf(initialMinutes) }
    val saveFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { saveFocus.requestFocus() } }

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
            Text(text = "调整${dayLabel}每日使用时长", style = CockpitTypography.H1)
            Text(text = "$minutes 分钟", style = CockpitTypography.Display.copy(color = CockpitColors.AccentParentLight))
            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                TvButton(text = "-15分", onClick = {
                    minutes =
                        (minutes - QUOTA_STEP_LARGE).coerceAtLeast(MIN_QUOTA_MINUTES)
                })
                TvButton(text = "-5分", onClick = {
                    minutes =
                        (minutes - QUOTA_STEP_SMALL).coerceAtLeast(MIN_QUOTA_MINUTES)
                })
                TvButton(text = "+5分", onClick = {
                    minutes =
                        (minutes + QUOTA_STEP_SMALL).coerceAtMost(MAX_QUOTA_MINUTES)
                })
                TvButton(text = "+15分", onClick = {
                    minutes =
                        (minutes + QUOTA_STEP_LARGE).coerceAtMost(MAX_QUOTA_MINUTES)
                })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md)) {
                TvButton(text = "取消", onClick = onDismiss, tone = ButtonTone.NEUTRAL)
                TvButton(
                    text = "保存",
                    onClick = { onSave(minutes) },
                    modifier = Modifier.focusRequester(saveFocus),
                )
            }
        }
    }
}

@Composable
private fun TimeWindowEditorDialog(
    initialWindow: DailyTimeWindow?,
    onSave: (DailyTimeWindow) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var startMinute by remember { mutableIntStateOf(initialWindow?.startMinute ?: 1080) }
    var endMinute by remember { mutableIntStateOf(initialWindow?.endMinute ?: 1170) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val saveFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { saveFocus.requestFocus() } }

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
                    .width(460.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(BorderStroke(1.5.dp, CockpitColors.AccentParent), RoundedCornerShape(14.dp))
                    .padding(CockpitSpacing.Xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
        ) {
            Text(text = if (initialWindow == null) "添加允许观看时间段" else "编辑允许观看时间段", style = CockpitTypography.H1)

            TimeStepperRow(
                label = "开始时间",
                minuteOfDay = startMinute,
                onChange = {
                    startMinute = it
                    errorText = null
                },
            )
            TimeStepperRow(
                label = "结束时间",
                minuteOfDay = endMinute,
                onChange = {
                    endMinute = it
                    errorText = null
                },
            )

            if (errorText != null) {
                StatusPill(text = errorText.orEmpty(), tone = PillTone.DANGER)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
                TvButton(text = "取消", onClick = onDismiss, tone = ButtonTone.NEUTRAL)
                if (onDelete != null) {
                    TvButton(text = "删除时段", onClick = onDelete, tone = ButtonTone.DANGER)
                }
                TvButton(
                    text = "保存",
                    onClick = {
                        if (endMinute <= startMinute) {
                            errorText = "结束时间必须晚于开始时间"
                        } else {
                            onSave(DailyTimeWindow(startMinute = startMinute, endMinute = endMinute))
                        }
                    },
                    modifier = Modifier.focusRequester(saveFocus),
                )
            }
        }
    }
}

@Composable
private fun TimeStepperRow(
    label: String,
    minuteOfDay: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "$label：${formatMinute(minuteOfDay)}", style = CockpitTypography.H2)
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
            TvButton(
                text = "-15分",
                onClick = { onChange((minuteOfDay - TIME_STEP_MINUTES).coerceAtLeast(DailyTimeWindow.MIN_MINUTE)) },
                tone = ButtonTone.NEUTRAL,
            )
            TvButton(
                text = "+15分",
                onClick = { onChange((minuteOfDay + TIME_STEP_MINUTES).coerceAtMost(DailyTimeWindow.MAX_MINUTE)) },
                tone = ButtonTone.NEUTRAL,
            )
        }
    }
}

private fun formatMinute(minuteOfDay: Int): String = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)
