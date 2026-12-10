package com.childrentv.launcher.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Interstellar Cockpit 10-Foot TV UI visual tokens (UI-00 / 04_UI_SPEC.md).
 */
object CockpitColors {
    val BgChildTop = Color(0xFF081122)
    val BgChildBottom = Color(0xFF111E38)
    val BgParentCanvas = Color(0xFF0B1324)

    val SurfaceCard = Color(0xFF16233B)
    val SurfaceElevated = Color(0xFF1E2E4A)
    val SurfaceFocused = Color(0xFF1E3252)
    val SurfaceDisabled = Color(0xFF0F172A)
    val SurfaceModalScrim = Color(0xCC040914)

    val BorderSubtle = Color(0xFF334155)
    val BorderDashed = Color(0xFF475569)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF64748B)

    // Strictly separated Child vs Parent identity accents
    val AccentChild = Color(0xFF38BDF8)
    val AccentChildLight = Color(0xFF7DD3FC)
    val AccentChildTint = Color(0x2438BDF8)

    val AccentParent = Color(0xFFF59E0B)
    val AccentParentLight = Color(0xFFFCD34D)
    val AccentParentTint = Color(0x24F59E0B)

    val SelectedSoftTint = Color(0x1EFFFFFF)

    val SemanticDanger = Color(0xFFEF4444)
    val SemanticDangerLight = Color(0xFFFCA5A5)
    val SemanticDangerTint = Color(0x26EF4444)

    val SemanticWarn = Color(0xFFF59E0B)
    val SemanticWarnLight = Color(0xFFFDE68A)
    val SemanticWarnTint = Color(0x26F59E0B)

    val SemanticSuccess = Color(0xFF10B981)
    val SemanticSuccessLight = Color(0xFF6EE7B7)
    val SemanticSuccessTint = Color(0x2610B981)

    val ButtonPrimaryFocused = Color(0xFF2563EB)
    val SwitchOffTrack = Color(0xFF475569)

    val ChildBackgroundBrush: Brush =
        Brush.verticalGradient(colors = listOf(BgChildTop, BgChildBottom))
}

object CockpitSpacing {
    val SafeHorizontal = 48.dp
    val SafeVertical = 27.dp

    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
}

object CockpitTypography {
    val Display =
        TextStyle(
            fontSize = 24.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.Bold,
            color = CockpitColors.TextPrimary,
        )
    val H1 =
        TextStyle(
            fontSize = 19.sp,
            lineHeight = 25.sp,
            fontWeight = FontWeight.Bold,
            color = CockpitColors.TextPrimary,
        )
    val H2 =
        TextStyle(
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = CockpitColors.TextPrimary,
        )
    val Body =
        TextStyle(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Medium,
            color = CockpitColors.TextPrimary,
        )
    val Caption =
        TextStyle(
            fontSize = 11.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Normal,
            color = CockpitColors.TextSecondary,
        )
}
