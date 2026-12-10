package com.childrentv.launcher.ui.desktop

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.data.InstalledTvApp
import com.childrentv.launcher.domain.layout.SlotLayoutEngine
import com.childrentv.launcher.ui.components.AppCard
import com.childrentv.launcher.ui.components.AppCardModel
import com.childrentv.launcher.ui.components.ButtonTone
import com.childrentv.launcher.ui.components.ConfirmDangerDialog
import com.childrentv.launcher.ui.components.EmptySlotCard
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.components.TvButton
import com.childrentv.launcher.ui.components.TvSafeArea
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

/**
 * 进入家长桌面时的默认落焦目标（DEC-011 #3）：
 * - [SLOT]：从儿童允许态/空态进入，落焦至上次槽位（无记录则槽位 0）；
 * - [TEMP_AUTH]：从业务锁定态（主动锁定/时段锁定/额度耗尽/时间异常）进入，落焦顶部「临时授权与锁定」；
 * - [SETTINGS]：从能力异常阻断态进入，落焦顶部「家长设置」。
 */
enum class ParentEntryFocusTarget {
    SLOT,
    TEMP_AUTH,
    SETTINGS,
}

/** P02 家长桌面编辑态与移动态的不可变界面状态。 */
data class ParentDesktopUiState(
    val slots: List<InstalledTvApp?>,
    val idleTimeoutMinutes: Int,
    val focusedSlotIndex: Int,
    val entryFocusTarget: ParentEntryFocusTarget,
    val movingFromSlotIndex: Int?,
    val actionMenuSlotIndex: Int?,
    val confirmRemoveSlotIndex: Int?,
    val toastMessage: String?,
)

/** P02 家长桌面全部遥控器交互回调契约。 */
data class ParentDesktopActions(
    val onOpenTempAuth: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onExitParentMode: () -> Unit,
    val onFocusSlotChanged: (Int) -> Unit,
    val onClickEmptySlot: (Int) -> Unit,
    val onClickOccupiedSlot: (Int) -> Unit,
    val onStartMoveMode: (Int) -> Unit,
    val onConfirmMoveTarget: (Int) -> Unit,
    val onCancelMoveMode: () -> Unit,
    val onRequestRemoveSlot: (Int) -> Unit,
    val onConfirmRemoveSlot: (Int) -> Unit,
    val onDismissModal: () -> Unit,
)

/**
 * P02 家长桌面编辑态（UI-06）、应用移动模式（UI-13）及应用操作/移出确认弹窗（UI-14）。
 */
@Composable
fun ParentDesktopScreen(
    state: ParentDesktopUiState,
    actions: ParentDesktopActions,
) {
    val isMoveMode = state.movingFromSlotIndex != null
    val slotRequesters = remember { List(SlotLayoutEngine.SLOT_COUNT) { FocusRequester() } }
    val tempAuthFocusRequester = remember { FocusRequester() }
    val settingsFocusRequester = remember { FocusRequester() }

    LaunchedEffect(
        state.entryFocusTarget,
        state.movingFromSlotIndex,
        state.actionMenuSlotIndex,
        state.confirmRemoveSlotIndex,
    ) {
        if (state.actionMenuSlotIndex != null || state.confirmRemoveSlotIndex != null) return@LaunchedEffect
        when {
            isMoveMode -> {
                val target = state.focusedSlotIndex.coerceIn(0, SlotLayoutEngine.SLOT_COUNT - 1)
                runCatching { slotRequesters[target].requestFocus() }
            }
            state.entryFocusTarget == ParentEntryFocusTarget.SETTINGS ->
                runCatching { settingsFocusRequester.requestFocus() }
            state.entryFocusTarget == ParentEntryFocusTarget.TEMP_AUTH ->
                runCatching { tempAuthFocusRequester.requestFocus() }
            else -> {
                val target = state.focusedSlotIndex.coerceIn(0, SlotLayoutEngine.SLOT_COUNT - 1)
                runCatching { slotRequesters[target].requestFocus() }
            }
        }
    }

    TvSafeArea(isParentMode = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            ParentTopBar(
                idleTimeoutMinutes = state.idleTimeoutMinutes,
                isMoveMode = isMoveMode,
                tempAuthFocusRequester = tempAuthFocusRequester,
                settingsFocusRequester = settingsFocusRequester,
                actions = actions,
            )
            Spacer(modifier = Modifier.height(CockpitSpacing.Md))

            ParentSlotGrid(
                state = state,
                slotRequesters = slotRequesters,
                actions = actions,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(CockpitSpacing.Sm))
            ParentBottomHintBar(
                isMoveMode = isMoveMode,
                movingFromSlotIndex = state.movingFromSlotIndex,
                toastMessage = state.toastMessage,
            )
        }

        state.actionMenuSlotIndex?.let { slotIndex ->
            val app = state.slots.getOrNull(slotIndex)
            if (app != null) {
                AppActionMenuDialog(
                    appLabel = app.label,
                    slotNumber = slotIndex + 1,
                    onMove = { actions.onStartMoveMode(slotIndex) },
                    onRemove = { actions.onRequestRemoveSlot(slotIndex) },
                    onDismiss = actions.onDismissModal,
                )
            }
        }

        state.confirmRemoveSlotIndex?.let { slotIndex ->
            val app = state.slots.getOrNull(slotIndex)
            if (app != null) {
                ConfirmDangerDialog(
                    title = "移出儿童桌面",
                    message = "确定将「${app.label}」移出位置 #${slotIndex + 1} 吗？仅从儿童桌面隐藏，不会卸载应用本身。",
                    confirmText = "移出桌面",
                    onConfirm = { actions.onConfirmRemoveSlot(slotIndex) },
                    onDismiss = actions.onDismissModal,
                )
            }
        }
    }
}

@Composable
private fun ParentTopBar(
    idleTimeoutMinutes: Int,
    isMoveMode: Boolean,
    tempAuthFocusRequester: FocusRequester,
    settingsFocusRequester: FocusRequester,
    actions: ParentDesktopActions,
) {
    Row(
        modifier = Modifier.fillMaxWidth().alpha(if (isMoveMode) 0.4f else 1f),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(text = "家长管理模式", tone = PillTone.PARENT)
            Text(
                text = "无操作 $idleTimeoutMinutes 分钟自动退出 · 计时已暂停",
                style = CockpitTypography.Caption,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm)) {
            TvButton(
                text = "临时授权与锁定",
                onClick = actions.onOpenTempAuth,
                enabled = !isMoveMode,
                modifier = Modifier.focusRequester(tempAuthFocusRequester),
            )
            TvButton(
                text = "家长设置",
                onClick = actions.onOpenSettings,
                enabled = !isMoveMode,
                modifier = Modifier.focusRequester(settingsFocusRequester),
            )
            TvButton(
                text = "退出家长身份",
                onClick = actions.onExitParentMode,
                tone = ButtonTone.DANGER,
                enabled = !isMoveMode,
            )
        }
    }
}

@Composable
private fun ParentSlotGrid(
    state: ParentDesktopUiState,
    slotRequesters: List<FocusRequester>,
    actions: ParentDesktopActions,
    modifier: Modifier = Modifier,
) {
    val movingOrigin = state.movingFromSlotIndex
    val isMoveMode = movingOrigin != null

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
    ) {
        for (row in 0 until SlotLayoutEngine.ROWS) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            ) {
                for (col in 0 until SlotLayoutEngine.COLUMNS) {
                    val index = row * SlotLayoutEngine.COLUMNS + col
                    val app = state.slots.getOrNull(index)
                    val moveLockModifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusRequester(slotRequesters[index])
                            .onPreviewKeyEvent { keyEvent ->
                                if (!isMoveMode || keyEvent.type != KeyEventType.KeyDown) {
                                    return@onPreviewKeyEvent false
                                }
                                when (keyEvent.nativeKeyEvent.keyCode) {
                                    // Lock D-pad inside the 12 slots during Move Mode (UI-13)
                                    KeyEvent.KEYCODE_DPAD_UP -> row == 0
                                    KeyEvent.KEYCODE_BACK -> {
                                        actions.onCancelMoveMode()
                                        true
                                    }
                                    else -> false
                                }
                            }

                    if (app != null && index != movingOrigin) {
                        val focusedBadge =
                            if (isMoveMode) {
                                "按确认互换位置"
                            } else {
                                "按确认管理"
                            }
                        AppCard(
                            model =
                                AppCardModel(
                                    label = app.label,
                                    banner = app.banner,
                                    icon = app.icon,
                                    slotBadge = "#${index + 1}",
                                    focusedBadge = focusedBadge,
                                ),
                            isParentAccent = true,
                            onClick = {
                                if (isMoveMode) {
                                    actions.onConfirmMoveTarget(index)
                                } else {
                                    actions.onClickOccupiedSlot(index)
                                }
                            },
                            onFocusGained = { actions.onFocusSlotChanged(index) },
                            modifier = moveLockModifier,
                        )
                    } else {
                        val isOriginGhost = index == movingOrigin
                        val hintText =
                            when {
                                isOriginGhost -> "原位置 #${index + 1}"
                                isMoveMode -> "可放置到此空位"
                                else -> "+ 添加应用"
                            }
                        EmptySlotCard(
                            slotNumber = index + 1,
                            hintText = hintText,
                            isOriginGhost = isOriginGhost,
                            onClick = {
                                if (isMoveMode) {
                                    actions.onConfirmMoveTarget(index)
                                } else {
                                    actions.onClickEmptySlot(index)
                                }
                            },
                            onFocusGained = { actions.onFocusSlotChanged(index) },
                            modifier = moveLockModifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ParentBottomHintBar(
    isMoveMode: Boolean,
    movingFromSlotIndex: Int?,
    toastMessage: String?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text =
                if (isMoveMode && movingFromSlotIndex != null) {
                    "移动模式：选择目标位置，按 [确认] 放置或互换 · 按 [返回] 取消移动"
                } else {
                    "[方向键] 移动焦点 · [确认] 添加或管理应用 · [返回] 退出家长身份"
                },
            style = CockpitTypography.Caption.copy(color = CockpitColors.TextSecondary),
        )
        if (toastMessage != null) {
            StatusPill(text = toastMessage, tone = PillTone.SUCCESS)
        }
    }
}

/**
 * UI-14(1): App Action Menu with strictly Move & Remove only (no trial-run per DEC-011).
 */
@Composable
private fun AppActionMenuDialog(
    appLabel: String,
    slotNumber: Int,
    onMove: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    val moveFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { moveFocus.requestFocus() } }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(CockpitColors.SurfaceModalScrim)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK
                    ) {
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
                    .width(360.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(BorderStroke(1.5.dp, CockpitColors.AccentParent), RoundedCornerShape(14.dp))
                    .padding(CockpitSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = "$appLabel（位置 #$slotNumber）", style = CockpitTypography.H1)
            TvButton(
                text = "移动位置",
                onClick = onMove,
                tone = ButtonTone.PARENT,
                modifier = Modifier.fillMaxWidth().focusRequester(moveFocus),
            )
            TvButton(
                text = "移出桌面",
                onClick = onRemove,
                tone = ButtonTone.DANGER,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "[返回] 关闭菜单",
                style = CockpitTypography.Caption.copy(color = CockpitColors.TextMuted),
            )
        }
    }
}
