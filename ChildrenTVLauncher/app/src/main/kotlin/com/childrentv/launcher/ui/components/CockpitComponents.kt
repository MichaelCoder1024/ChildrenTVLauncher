package com.childrentv.launcher.ui.components

import android.graphics.drawable.Drawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.tv.material3.Text
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

enum class PillTone {
    CHILD,
    PARENT,
    DANGER,
    WARN,
    SUCCESS,
    NEUTRAL,
}

enum class ButtonTone {
    PARENT,
    CHILD,
    DANGER,
    NEUTRAL,
}

@Composable
fun StatusPill(
    text: String,
    tone: PillTone,
    modifier: Modifier = Modifier,
) {
    val (bg, border, fg) =
        when (tone) {
            PillTone.CHILD ->
                Triple(
                    CockpitColors.AccentChildTint,
                    CockpitColors.AccentChild,
                    CockpitColors.AccentChildLight,
                )
            PillTone.PARENT ->
                Triple(
                    CockpitColors.AccentParentTint,
                    CockpitColors.AccentParent,
                    CockpitColors.AccentParentLight,
                )
            PillTone.DANGER ->
                Triple(
                    CockpitColors.SemanticDangerTint,
                    CockpitColors.SemanticDanger,
                    CockpitColors.SemanticDangerLight,
                )
            PillTone.WARN ->
                Triple(
                    CockpitColors.SemanticWarnTint,
                    CockpitColors.SemanticWarn,
                    CockpitColors.SemanticWarnLight,
                )
            PillTone.SUCCESS ->
                Triple(
                    CockpitColors.SemanticSuccessTint,
                    CockpitColors.SemanticSuccess,
                    CockpitColors.SemanticSuccessLight,
                )
            PillTone.NEUTRAL ->
                Triple(
                    CockpitColors.SurfaceCard,
                    CockpitColors.BorderSubtle,
                    CockpitColors.TextSecondary,
                )
        }
    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(999.dp))
                .background(bg)
                .border(BorderStroke(1.dp, border), RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = CockpitTypography.Caption.copy(color = fg),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.PARENT,
    enabled: Boolean = true,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val focusBorder =
        when (tone) {
            ButtonTone.CHILD -> CockpitColors.AccentChild
            ButtonTone.DANGER -> CockpitColors.SemanticDangerLight
            ButtonTone.PARENT, ButtonTone.NEUTRAL -> CockpitColors.AccentParentLight
        }
    val containerColor =
        when {
            !enabled -> CockpitColors.SurfaceDisabled
            focused && tone == ButtonTone.DANGER -> CockpitColors.SemanticDanger
            focused && tone == ButtonTone.CHILD -> CockpitColors.ButtonPrimaryFocused
            focused -> CockpitColors.SurfaceFocused
            tone == ButtonTone.DANGER -> CockpitColors.SemanticDangerTint
            else -> CockpitColors.SurfaceElevated
        }
    val borderColor =
        when {
            !enabled -> CockpitColors.BorderSubtle
            focused -> focusBorder
            tone == ButtonTone.DANGER -> CockpitColors.SemanticDanger
            else -> CockpitColors.BorderDashed
        }
    val textColor =
        when {
            !enabled -> CockpitColors.TextMuted
            tone == ButtonTone.DANGER && !focused -> CockpitColors.SemanticDangerLight
            else -> CockpitColors.TextPrimary
        }

    Box(
        modifier =
            modifier
                .scale(if (focused && enabled) 1.03f else 1f)
                .alpha(if (enabled) 1f else 0.45f)
                .heightIn(min = 34.dp)
                .clip(shape)
                .background(containerColor)
                .border(BorderStroke(if (focused && enabled) 2.dp else 1.dp, borderColor), shape)
                .onFocusChanged { focused = it.isFocused }
                .focusable(enabled = enabled)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = CockpitTypography.Body.copy(color = textColor),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

data class AppCardModel(
    val label: String,
    val banner: Drawable?,
    val icon: Drawable?,
    val slotBadge: String? = null,
    val focusedBadge: String? = null,
)

@Composable
fun AppCard(
    model: AppCardModel,
    isParentAccent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFocusGained: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val accent = if (isParentAccent) CockpitColors.AccentParentLight else CockpitColors.AccentChild
    val borderColor = if (focused && enabled) accent else CockpitColors.BorderSubtle
    val bgColor = if (focused && enabled) CockpitColors.SurfaceFocused else CockpitColors.SurfaceCard

    Box(
        modifier =
            modifier
                .scale(if (focused && enabled) 1.04f else 1f)
                .alpha(if (enabled) 1f else 0.18f)
                .clip(shape)
                .background(bgColor)
                .border(BorderStroke(if (focused && enabled) 2.5.dp else 1.dp, borderColor), shape)
                .onFocusChanged { state ->
                    focused = state.isFocused
                    if (state.isFocused) onFocusGained()
                }.focusable(enabled = enabled)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(CockpitSpacing.Md),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AppDrawablePreview(banner = model.banner, icon = model.icon, label = model.label)
            Text(
                text = model.label,
                style = CockpitTypography.H2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = CockpitSpacing.Sm),
            )
        }
        if (model.slotBadge != null) {
            Text(
                text = model.slotBadge,
                style = CockpitTypography.Caption.copy(color = CockpitColors.TextSecondary),
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
        if (focused && enabled && model.focusedBadge != null) {
            StatusPill(
                text = model.focusedBadge,
                tone = if (isParentAccent) PillTone.PARENT else PillTone.CHILD,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }
    }
}

@Composable
private fun AppDrawablePreview(
    banner: Drawable?,
    icon: Drawable?,
    label: String,
) {
    val drawable = banner ?: icon
    val bitmap =
        remember(drawable) {
            drawable?.let {
                val width = if (banner != null) 160 else 96
                val height = 96
                runCatching { it.toBitmap(width = width, height = height).asImageBitmap() }.getOrNull()
            }
        }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = label,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(width = if (banner != null) 88.dp else 48.dp, height = 48.dp),
        )
    } else {
        Box(
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CockpitColors.SurfaceElevated),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label.take(1),
                style = CockpitTypography.H1.copy(color = CockpitColors.AccentChildLight),
            )
        }
    }
}

@Composable
fun EmptySlotCard(
    slotNumber: Int,
    hintText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isOriginGhost: Boolean = false,
    onFocusGained: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    val dashColor = if (focused) CockpitColors.AccentParentLight else CockpitColors.BorderDashed

    Box(
        modifier =
            modifier
                .scale(if (focused) 1.03f else 1f)
                .alpha(if (isOriginGhost) 0.45f else 1f)
                .clip(shape)
                .background(
                    if (focused) CockpitColors.SurfaceFocused else CockpitColors.SurfaceCard.copy(alpha = 0.55f),
                ).onFocusChanged { state ->
                    focused = state.isFocused
                    if (state.isFocused) onFocusGained()
                }.focusable()
                .clickable(onClick = onClick),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                color = dashColor,
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                style =
                    Stroke(
                        width = if (focused) 2.5.dp.toPx() else 1.5.dp.toPx(),
                        pathEffect = if (focused) null else PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    ),
            )
        }
        Text(
            text = "#$slotNumber",
            style = CockpitTypography.Caption.copy(color = CockpitColors.TextMuted),
            modifier = Modifier.align(Alignment.TopStart).padding(CockpitSpacing.Md),
        )
        Text(
            text = hintText,
            style =
                CockpitTypography.Body.copy(
                    color = if (focused) CockpitColors.AccentParentLight else CockpitColors.TextSecondary,
                ),
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = CockpitSpacing.Sm),
        )
    }
}
