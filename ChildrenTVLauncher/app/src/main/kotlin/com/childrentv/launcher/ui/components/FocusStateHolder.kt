package com.childrentv.launcher.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Holds last-focused indices across screens so Back navigation restores focus cleanly (03_UX_DESIGN.md).
 */
@Stable
class FocusStateHolder {
    var childFocusedSlotIndex by mutableIntStateOf(0)
    var parentFocusedSlotIndex by mutableIntStateOf(0)
    var parentSettingsMenuIndex by mutableIntStateOf(0)
    var selectedWeekdayIso by mutableIntStateOf(1)
}
