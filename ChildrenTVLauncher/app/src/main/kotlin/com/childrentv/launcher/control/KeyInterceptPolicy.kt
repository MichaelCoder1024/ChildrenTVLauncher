package com.childrentv.launcher.control

import android.view.KeyEvent

/**
 * Pure key-interception policy for TV remotes (REQ-044..048, DEC-009).
 *
 * - ALWAYS allows Power, Sleep, Wakeup, Volume Up/Down, and Mute (REQ-047).
 * - In child mode (when control is enabled), blocks system settings, voice/search,
 *   TV/HDMI input switching, recent-apps switcher, and any vendor shortcut keycodes.
 */
object KeyInterceptPolicy {
    private val ALWAYS_ALLOWED_KEYS =
        setOf(
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_SLEEP,
            KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
        )

    private val BLOCKED_CHILD_KEYS =
        setOf(
            KeyEvent.KEYCODE_SETTINGS,
            KeyEvent.KEYCODE_ASSIST,
            KeyEvent.KEYCODE_VOICE_ASSIST,
            KeyEvent.KEYCODE_SEARCH,
            KeyEvent.KEYCODE_TV_INPUT,
            KeyEvent.KEYCODE_TV,
            KeyEvent.KEYCODE_GUIDE,
            KeyEvent.KEYCODE_APP_SWITCH,
            KeyEvent.KEYCODE_ALL_APPS,
        )

    fun shouldConsumeKey(
        keyCode: Int,
        isParentMode: Boolean,
        extraBlockedKeyCodes: Set<Int> = emptySet(),
    ): Boolean =
        when {
            keyCode in ALWAYS_ALLOWED_KEYS -> false
            isParentMode -> false
            keyCode in BLOCKED_CHILD_KEYS -> true
            keyCode in extraBlockedKeyCodes -> true
            else -> false
        }
}
