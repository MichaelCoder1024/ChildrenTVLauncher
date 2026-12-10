package com.childrentv.launcher.ui.components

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

/**
 * Sidebar menu item strictly separating Selected (soft tint + left bar, NO bright border)
 * from Focused (warm-gold border + highlight) per 04_UI_SPEC.md §5.
 */
@Composable
fun SideMenuItem(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val bg =
        when {
            focused -> CockpitColors.SurfaceFocused
            selected -> CockpitColors.SelectedSoftTint
            else -> Color.Transparent
        }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(44.dp)
                .scale(if (focused) 1.02f else 1f)
                .clip(shape)
                .background(bg)
                .then(
                    if (focused) {
                        Modifier.border(BorderStroke(2.dp, CockpitColors.AccentParentLight), shape)
                    } else {
                        Modifier
                    },
                ).onFocusChanged { focused = it.isFocused }
                .focusable()
                .clickable(onClick = onClick)
                .padding(end = CockpitSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(0.6f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        when {
                            focused -> CockpitColors.AccentParentLight
                            selected -> CockpitColors.AccentChild
                            else -> Color.Transparent
                        },
                    ),
        )
        Spacer(modifier = Modifier.width(CockpitSpacing.Md))
        Text(
            text = title,
            style =
                CockpitTypography.Body.copy(
                    color = if (focused || selected) CockpitColors.TextPrimary else CockpitColors.TextSecondary,
                ),
            maxLines = 1,
        )
    }
}

@Composable
fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier =
            modifier
                .scale(if (focused && enabled) 1.02f else 1f)
                .alpha(if (enabled) 1f else 0.45f)
                .clip(shape)
                .background(if (focused && enabled) CockpitColors.SurfaceFocused else CockpitColors.SurfaceCard)
                .border(
                    BorderStroke(
                        if (focused &&
                            enabled
                        ) {
                            2.dp
                        } else {
                            1.dp
                        },
                        if (focused &&
                            enabled
                        ) {
                            CockpitColors.AccentParentLight
                        } else {
                            CockpitColors.BorderSubtle
                        },
                    ),
                    shape,
                ).onFocusChanged { focused = it.isFocused }
                .focusable(enabled = enabled)
                .clickable(enabled = enabled, onClick = onToggle)
                .padding(horizontal = CockpitSpacing.Lg, vertical = CockpitSpacing.Md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = CockpitSpacing.Md)) {
            Text(text = title, style = CockpitTypography.Body)
            Text(
                text = subtitle,
                style = CockpitTypography.Caption,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        CockpitSwitch(checked = checked)
    }
}

@Composable
private fun CockpitSwitch(checked: Boolean) {
    val trackColor = if (checked) CockpitColors.SemanticSuccess else CockpitColors.SwitchOffTrack
    Box(
        modifier =
            Modifier
                .width(42.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(trackColor)
                .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(
            modifier =
                Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(CockpitColors.TextPrimary),
        )
    }
}

/**
 * Weekday tab strictly separating Selected (soft tint + bottom bar, NO bright border)
 * from Focused (warm-gold border).
 */
@Composable
fun WeekdayTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val bg =
        when {
            focused -> CockpitColors.SurfaceFocused
            selected -> CockpitColors.AccentChildTint
            else -> CockpitColors.SurfaceCard
        }
    Box(
        modifier =
            modifier
                .scale(if (focused) 1.04f else 1f)
                .height(34.dp)
                .clip(shape)
                .background(bg)
                .border(
                    BorderStroke(
                        if (focused) 2.dp else 1.dp,
                        if (focused) CockpitColors.AccentParentLight else CockpitColors.BorderSubtle,
                    ),
                    shape,
                ).onFocusChanged { focused = it.isFocused }
                .focusable()
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style =
                CockpitTypography.Caption.copy(
                    color =
                        if (focused ||
                            selected
                        ) {
                            CockpitColors.TextPrimary
                        } else {
                            CockpitColors.TextSecondary
                        },
                ),
            textAlign = TextAlign.Center,
        )
        if (selected && !focused) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(0.55f)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(CockpitColors.AccentChild),
            )
        }
    }
}

/**
 * High-risk confirmation dialog with default focus strictly on Cancel (UI-14(2), REQ-015/049/052).
 */
@Composable
fun ConfirmDangerDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { cancelFocus.requestFocus() }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(CockpitColors.SurfaceModalScrim),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .width(420.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CockpitColors.SurfaceElevated)
                    .border(BorderStroke(1.5.dp, CockpitColors.SemanticDanger), RoundedCornerShape(14.dp))
                    .padding(CockpitSpacing.Xl),
            verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Lg),
        ) {
            Text(text = title, style = CockpitTypography.H1)
            Text(text = message, style = CockpitTypography.Body.copy(color = CockpitColors.TextSecondary))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md, Alignment.End),
            ) {
                TvButton(
                    text = "取消",
                    onClick = onDismiss,
                    tone = ButtonTone.NEUTRAL,
                    modifier = Modifier.focusRequester(cancelFocus),
                )
                TvButton(
                    text = confirmText,
                    onClick = onConfirm,
                    tone = ButtonTone.DANGER,
                )
            }
        }
    }
}
