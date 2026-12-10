@file:Suppress("MatchingDeclarationName")

package com.childrentv.launcher.ui.desktop

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.data.InstalledTvApp
import com.childrentv.launcher.domain.layout.SlotLayoutEngine
import com.childrentv.launcher.domain.model.ChildUsageState
import com.childrentv.launcher.domain.model.DpadDirection
import com.childrentv.launcher.domain.model.HiddenKeyInput
import com.childrentv.launcher.domain.model.LockReason
import com.childrentv.launcher.ui.components.AppCard
import com.childrentv.launcher.ui.components.AppCardModel
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.components.TvSafeArea
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

/**
 * P02 儿童桌面界面状态快照。
 */
data class ChildDesktopUiState(
    val currentTimeText: String,
    val slots: List<InstalledTvApp?>,
    val usageState: ChildUsageState,
    val statusPillText: String,
    val focusedSlotIndex: Int,
    val toastMessage: String?,
)

/**
 * P02 儿童桌面主视图，统一承载正常态（UI-01）、空桌面态（UI-05）与锁屏态（UI-02）。
 *
 * - 正常态仅展示已配置白名单应用的 4×3 槽位，方向键自动跳过空槽；
 * - 锁屏态与空态均保持遥控器隐藏入口监听可用，便于家长随时验证身份进入管理模式。
 */
@Composable
fun ChildDesktopScreen(
    state: ChildDesktopUiState,
    slotLayoutEngine: SlotLayoutEngine,
    onFocusSlotChanged: (Int) -> Unit,
    onLaunchApp: (InstalledTvApp) -> Unit,
    onHiddenKeyInput: (HiddenKeyInput) -> Unit,
) {
    val isLocked = state.usageState is ChildUsageState.Locked
    val hasAnyApp = state.slots.any { it != null }
    val slotRequesters = remember { List(SlotLayoutEngine.SLOT_COUNT) { FocusRequester() } }
    val passiveFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isLocked, hasAnyApp, state.slots) {
        if (isLocked || !hasAnyApp) {
            runCatching { passiveFocusRequester.requestFocus() }
        } else {
            val target =
                if (state.slots.getOrNull(state.focusedSlotIndex) != null) {
                    state.focusedSlotIndex
                } else {
                    state.slots.indexOfFirst { it != null }.coerceAtLeast(0)
                }
            onFocusSlotChanged(target)
            runCatching { slotRequesters[target].requestFocus() }
        }
    }

    TvSafeArea(
        isParentMode = false,
        modifier =
            Modifier.onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    keyEvent.nativeKeyEvent.toHiddenKeyInput()?.let(onHiddenKeyInput)
                }
                false
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ChildTopBar(
                isLocked = isLocked,
                currentTimeText = state.currentTimeText,
                statusPillText = state.statusPillText,
            )
            Spacer(modifier = Modifier.height(CockpitSpacing.Lg))

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (hasAnyApp) {
                    ChildSlotGrid(
                        slots = state.slots,
                        enabled = !isLocked,
                        slotRequesters = slotRequesters,
                        slotLayoutEngine = slotLayoutEngine,
                        onFocusSlotChanged = onFocusSlotChanged,
                        onLaunchApp = onLaunchApp,
                    )
                } else if (!isLocked) {
                    EmptyDesktopOverlay(
                        modifier =
                            Modifier
                                .align(Alignment.Center)
                                .focusRequester(passiveFocusRequester)
                                .focusable(),
                    )
                }

                if (state.usageState is ChildUsageState.Locked) {
                    LockedDesktopOverlay(
                        locked = state.usageState,
                        modifier =
                            Modifier
                                .align(Alignment.Center)
                                .focusRequester(passiveFocusRequester)
                                .focusable(),
                    )
                }

                if (state.toastMessage != null) {
                    StatusPill(
                        text = state.toastMessage,
                        tone = PillTone.WARN,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChildTopBar(
    isLocked: Boolean,
    currentTimeText: String,
    statusPillText: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(38.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                text = if (isLocked) "儿童模式 · 已锁定" else "儿童模式",
                tone = if (isLocked) PillTone.DANGER else PillTone.CHILD,
            )
            Text(text = currentTimeText, style = CockpitTypography.H2.copy(color = CockpitColors.TextSecondary))
        }
        StatusPill(
            text = statusPillText,
            tone = if (isLocked) PillTone.DANGER else PillTone.CHILD,
        )
    }
}

@Composable
private fun ChildSlotGrid(
    slots: List<InstalledTvApp?>,
    enabled: Boolean,
    slotRequesters: List<FocusRequester>,
    slotLayoutEngine: SlotLayoutEngine,
    onFocusSlotChanged: (Int) -> Unit,
    onLaunchApp: (InstalledTvApp) -> Unit,
) {
    val occupiedPackages = remember(slots) { slots.map { it?.packageName } }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
    ) {
        for (row in 0 until SlotLayoutEngine.ROWS) {
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
            ) {
                for (col in 0 until SlotLayoutEngine.COLUMNS) {
                    val index = row * SlotLayoutEngine.COLUMNS + col
                    val app = slots.getOrNull(index)
                    if (app != null) {
                        AppCard(
                            model =
                                AppCardModel(
                                    label = app.label,
                                    banner = app.banner,
                                    icon = app.icon,
                                ),
                            isParentAccent = false,
                            enabled = enabled,
                            onClick = { onLaunchApp(app) },
                            onFocusGained = { onFocusSlotChanged(index) },
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .focusRequester(slotRequesters[index])
                                    .onPreviewKeyEvent { keyEvent ->
                                        if (!enabled || keyEvent.type != KeyEventType.KeyDown) {
                                            return@onPreviewKeyEvent false
                                        }
                                        val dir =
                                            keyEvent.nativeKeyEvent.toDpadDirection()
                                                ?: return@onPreviewKeyEvent false
                                        val next =
                                            slotLayoutEngine.findNextChildFocus(occupiedPackages, index, dir)
                                        if (next != index) {
                                            onFocusSlotChanged(next)
                                            runCatching { slotRequesters[next].requestFocus() }
                                        }
                                        true
                                    },
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyDesktopOverlay(modifier: Modifier = Modifier) {
    Column(
        modifier =
            modifier
                .width(460.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CockpitColors.SurfaceElevated)
                .border(BorderStroke(1.5.dp, CockpitColors.AccentChild), RoundedCornerShape(16.dp))
                .padding(CockpitSpacing.Xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
    ) {
        Text(text = "桌面尚未添加可用应用", style = CockpitTypography.H1)
        Text(
            text = "请家长通过遥控器隐藏操作验证进入管理模式，选择并添加允许观看的应用。",
            style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
            textAlign = TextAlign.Center,
        )
        StatusPill(text = "空桌面安全运行中 · 隐藏入口可用", tone = PillTone.CHILD)
    }
}

@Composable
private fun LockedDesktopOverlay(
    locked: ChildUsageState.Locked,
    modifier: Modifier = Modifier,
) {
    val (title, subtitle, tone) = lockCopy(locked)
    Column(
        modifier =
            modifier
                .width(480.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(CockpitColors.SurfaceElevated)
                .border(
                    BorderStroke(
                        1.5.dp,
                        if (tone == PillTone.WARN) CockpitColors.SemanticWarn else CockpitColors.SemanticDanger,
                    ),
                    RoundedCornerShape(16.dp),
                ).padding(CockpitSpacing.Xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
    ) {
        Text(text = title, style = CockpitTypography.Display, textAlign = TextAlign.Center)
        Text(
            text = subtitle,
            style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary),
            textAlign = TextAlign.Center,
        )
        StatusPill(text = "所有应用已暂停 · 隐藏入口可用", tone = tone)
    }
}

private fun lockCopy(locked: ChildUsageState.Locked): Triple<String, String, PillTone> =
    when (locked.reason) {
        LockReason.CAPABILITY_INVALID ->
            Triple("桌面保护状态异常", "核心系统保护未就绪，请联系家长检查管控状态。", PillTone.DANGER)
        LockReason.PARENT_ACTIVE_LOCK ->
            Triple("家长已锁定电视", "当前处于家长主动锁定状态，需由家长验证身份后解除。", PillTone.DANGER)
        LockReason.SYSTEM_CLOCK_TAMPERED ->
            Triple("系统时间异常", "检测到系统时间异常变动，请联系家长核对后恢复使用。", PillTone.DANGER)
        LockReason.OUTSIDE_TIME_WINDOW -> {
            val nextText =
                locked.nextWindowStartMinute?.let { m ->
                    "下一次允许观看时间：${"%02d:%02d".format(m / 60, m % 60)}"
                } ?: "今日暂无其他允许观看时间段"
            Triple("当前不在允许观看时间段", nextText, PillTone.WARN)
        }
        LockReason.DAILY_QUOTA_EXHAUSTED ->
            Triple("今日使用时长已用完", "休息一下眼睛吧，明天将自动恢复今日观看额度。", PillTone.DANGER)
    }

private fun KeyEvent.toDpadDirection(): DpadDirection? =
    when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> DpadDirection.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> DpadDirection.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> DpadDirection.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> DpadDirection.RIGHT
        else -> null
    }

private fun KeyEvent.toHiddenKeyInput(): HiddenKeyInput? =
    when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP -> HiddenKeyInput.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> HiddenKeyInput.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> HiddenKeyInput.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> HiddenKeyInput.RIGHT
        KeyEvent.KEYCODE_BACK -> HiddenKeyInput.BACK
        else -> null
    }
