package com.childrentv.launcher.control

import android.view.KeyEvent

/**
 * 电视遥控器按键拦截纯规则策略（REQ-046～048、DEC-009）。
 *
 * - 始终放行电源、待机、唤醒、音量加减与静音键（REQ-048）；
 * - 启用管控且处于儿童态时，拦截系统设置、语音助手、搜索、HDMI/信号源、电视直播、多任务与可配置厂商快捷键（REQ-046、REQ-047）。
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
