package com.childrentv.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing

/**
 * 10-Foot TV Overscan safe-area container (5% margin on all 4 edges, no 1px guide border).
 */
@Composable
fun TvSafeArea(
    isParentMode: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val bgModifier =
        if (isParentMode) {
            Modifier.background(CockpitColors.BgParentCanvas)
        } else {
            Modifier.background(CockpitColors.ChildBackgroundBrush)
        }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(bgModifier)
                .padding(
                    horizontal = CockpitSpacing.SafeHorizontal,
                    vertical = CockpitSpacing.SafeVertical,
                ),
        content = content,
    )
}
