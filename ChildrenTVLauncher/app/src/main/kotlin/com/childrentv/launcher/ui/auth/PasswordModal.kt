package com.childrentv.launcher.ui.auth

import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.domain.auth.PasswordAuthEngine
import com.childrentv.launcher.domain.model.DpadDirection
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val LONG_BACK_CLEAR_MS = 600L

data class PasswordModalUiState(
    val titleOverride: String? = null,
    val isFirstTimeSetup: Boolean = false,
    val isConfirmingSetup: Boolean = false,
    val errorMessage: String? = null,
    val remainingLockSeconds: Int = 0,
)

/**
 * P03 D-pad Password Modal (UI-07 & UI-14(3)):
 * - 4..8 D-pad directions displayed strictly as `*` (no arrows, no numeric keypad).
 * - Short Back deletes last symbol or closes when empty; Long Back (>=600ms) clears all without closing.
 * - 5 failures lock input for 60 seconds with countdown.
 */
@Composable
fun PasswordModal(
    state: PasswordModalUiState,
    onSubmit: (List<DpadDirection>) -> Unit,
    onDismiss: () -> Unit,
) {
    val isLockedOut = state.remainingLockSeconds > 0
    var input by remember(state.titleOverride, state.isFirstTimeSetup, state.isConfirmingSetup) {
        mutableStateOf<List<DpadDirection>>(emptyList())
    }
    var backHoldJob by remember { mutableStateOf<Job?>(null) }
    var longBackCleared by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    LaunchedEffect(state.errorMessage) {
        if (state.errorMessage != null) {
            input = emptyList()
        }
    }

    val title =
        when {
            isLockedOut -> "密码输错次数过多"
            state.titleOverride != null -> state.titleOverride
            state.isFirstTimeSetup && state.isConfirmingSetup -> "请再次输入方向键密码确认"
            state.isFirstTimeSetup -> "首次设置家长方向键密码"
            else -> "请输入家长方向键密码"
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(CockpitColors.SurfaceModalScrim)
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { keyEvent ->
                    handlePasswordKey(
                        native = keyEvent.nativeKeyEvent,
                        eventType = keyEvent.type,
                        isLockedOut = isLockedOut,
                        input = input,
                        onInputChange = { input = it },
                        onSubmit = { onSubmit(input) },
                        onDismiss = onDismiss,
                        onBackDown = {
                            if (input.isNotEmpty() && backHoldJob == null) {
                                longBackCleared = false
                                backHoldJob =
                                    scope.launch {
                                        delay(LONG_BACK_CLEAR_MS)
                                        input = emptyList()
                                        longBackCleared = true
                                    }
                            }
                        },
                        onBackUp = {
                            backHoldJob?.cancel()
                            backHoldJob = null
                            if (longBackCleared) {
                                longBackCleared = false
                            } else if (isLockedOut || input.isEmpty()) {
                                onDismiss()
                            } else {
                                input = input.dropLast(1)
                            }
                        },
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .width(500.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(
                        BorderStroke(
                            1.5.dp,
                            if (isLockedOut) CockpitColors.SemanticWarn else CockpitColors.AccentParent,
                        ),
                        RoundedCornerShape(16.dp),
                    ).padding(CockpitSpacing.Xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Lg),
        ) {
            Text(text = title, style = CockpitTypography.H1, textAlign = TextAlign.Center)

            PasswordAsteriskRow(
                filledCount = input.size,
                disabled = isLockedOut,
            )

            when {
                isLockedOut ->
                    StatusPill(
                        text = "剩余冷却时间：00:${"%02d".format(state.remainingLockSeconds)}",
                        tone = PillTone.WARN,
                    )
                state.errorMessage != null ->
                    StatusPill(text = state.errorMessage, tone = PillTone.DANGER)
                else ->
                    Text(
                        text = "使用方向键输入 4～8 位密码，全程星号保护",
                        style = CockpitTypography.Caption,
                        textAlign = TextAlign.Center,
                    )
            }

            Text(
                text =
                    if (isLockedOut) {
                        "[返回] 关闭弹窗（冷却时间将在后台继续计算）"
                    } else {
                        "[↑↓←→] 输入 · [确认] 提交 · [短按返回] 退格/关闭 · [长按返回] 清空"
                    },
                style = CockpitTypography.Caption.copy(color = CockpitColors.TextMuted),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PasswordAsteriskRow(
    filledCount: Int,
    disabled: Boolean,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Sm),
        modifier = Modifier.alpha(if (disabled) 0.4f else 1f),
    ) {
        for (index in 0 until PasswordAuthEngine.MAX_LENGTH) {
            val isFilled = index < filledCount
            val isNextActive = !disabled && index == filledCount
            val shape = RoundedCornerShape(8.dp)
            Box(
                modifier =
                    Modifier
                        .size(width = 44.dp, height = 52.dp)
                        .clip(shape)
                        .background(if (isNextActive) CockpitColors.SurfaceFocused else CockpitColors.SurfaceCard)
                        .border(
                            BorderStroke(
                                width = if (isNextActive) 2.dp else 1.dp,
                                color =
                                    if (isNextActive) {
                                        CockpitColors.AccentParentLight
                                    } else {
                                        CockpitColors.BorderSubtle
                                    },
                            ),
                            shape,
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isFilled) "*" else "",
                    style = CockpitTypography.Display.copy(color = CockpitColors.AccentParentLight),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Suppress("LongParameterList", "CyclomaticComplexMethod")
private fun handlePasswordKey(
    native: KeyEvent,
    eventType: KeyEventType,
    isLockedOut: Boolean,
    input: List<DpadDirection>,
    onInputChange: (List<DpadDirection>) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
    onBackDown: () -> Unit,
    onBackUp: () -> Unit,
): Boolean =
    when {
        native.keyCode == KeyEvent.KEYCODE_BACK -> {
            if (eventType == KeyEventType.KeyDown && native.repeatCount == 0) {
                onBackDown()
            } else if (eventType == KeyEventType.KeyUp) {
                onBackUp()
            }
            true
        }
        eventType != KeyEventType.KeyDown -> false
        isLockedOut -> true
        else ->
            when (native.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> appendDirection(input, DpadDirection.UP, onInputChange)
                KeyEvent.KEYCODE_DPAD_DOWN -> appendDirection(input, DpadDirection.DOWN, onInputChange)
                KeyEvent.KEYCODE_DPAD_LEFT -> appendDirection(input, DpadDirection.LEFT, onInputChange)
                KeyEvent.KEYCODE_DPAD_RIGHT -> appendDirection(input, DpadDirection.RIGHT, onInputChange)
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    onSubmit()
                    true
                }
                KeyEvent.KEYCODE_ESCAPE -> {
                    onDismiss()
                    true
                }
                else -> false
            }
    }

private fun appendDirection(
    input: List<DpadDirection>,
    direction: DpadDirection,
    onInputChange: (List<DpadDirection>) -> Unit,
): Boolean {
    if (input.size < PasswordAuthEngine.MAX_LENGTH) {
        onInputChange(input + direction)
    }
    return true
}
