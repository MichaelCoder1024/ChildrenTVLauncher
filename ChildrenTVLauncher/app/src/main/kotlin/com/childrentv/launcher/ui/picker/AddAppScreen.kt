package com.childrentv.launcher.ui.picker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.childrentv.launcher.data.InstalledTvApp
import com.childrentv.launcher.domain.layout.SlotLayoutEngine
import com.childrentv.launcher.ui.components.AppCard
import com.childrentv.launcher.ui.components.AppCardModel
import com.childrentv.launcher.ui.components.ButtonTone
import com.childrentv.launcher.ui.components.PillTone
import com.childrentv.launcher.ui.components.StatusPill
import com.childrentv.launcher.ui.components.TvButton
import com.childrentv.launcher.ui.components.TvSafeArea
import com.childrentv.launcher.ui.theme.CockpitColors
import com.childrentv.launcher.ui.theme.CockpitSpacing
import com.childrentv.launcher.ui.theme.CockpitTypography

/**
 * P04 Add App Picker (UI-08, REQ-012/013):
 * Shows real installed TV apps (excluding already-added, self, and high-risk system packages).
 */
@Composable
fun AddAppScreen(
    targetSlotIndex: Int,
    selectedCount: Int,
    candidates: List<InstalledTvApp>,
    onSelectApp: (InstalledTvApp) -> Unit,
    onBack: () -> Unit,
) {
    val firstItemFocus = remember { FocusRequester() }
    val backButtonFocus = remember { FocusRequester() }

    LaunchedEffect(candidates) {
        if (candidates.isNotEmpty()) {
            runCatching { firstItemFocus.requestFocus() }
        } else {
            runCatching { backButtonFocus.requestFocus() }
        }
    }

    TvSafeArea(isParentMode = true) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "选择要添加到位置 #${targetSlotIndex + 1} 的应用",
                        style = CockpitTypography.H1,
                    )
                    StatusPill(
                        text = "已选 $selectedCount / ${SlotLayoutEngine.SLOT_COUNT}",
                        tone = PillTone.PARENT,
                    )
                }
                TvButton(
                    text = "返回桌面",
                    onClick = onBack,
                    tone = ButtonTone.NEUTRAL,
                    modifier = Modifier.focusRequester(backButtonFocus),
                )
            }

            Spacer(modifier = Modifier.height(CockpitSpacing.Lg))

            if (candidates.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "当前没有更多可添加的电视应用",
                        style = CockpitTypography.H2.copy(color = CockpitColors.TextSecondary),
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
                    verticalArrangement = Arrangement.spacedBy(CockpitSpacing.Md),
                ) {
                    itemsIndexed(candidates, key = { _, app -> app.packageName }) { index, app ->
                        AppCard(
                            model =
                                AppCardModel(
                                    label = app.label,
                                    banner = app.banner,
                                    icon = app.icon,
                                    focusedBadge = "按确认添加",
                                ),
                            isParentAccent = true,
                            onClick = { onSelectApp(app) },
                            modifier =
                                Modifier
                                    .height(112.dp)
                                    .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(CockpitSpacing.Sm))
            Text(
                text = "[方向键] 浏览应用 · [确认] 写入位置 #${targetSlotIndex + 1} 并保存 · [返回] 返回家长桌面",
                style = CockpitTypography.Caption.copy(color = CockpitColors.TextSecondary),
            )
        }
    }
}
