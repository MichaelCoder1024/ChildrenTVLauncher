package com.childrentv.launcher.timing

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/**
 * Requests transient exclusive audio focus when forcing lock so background media pauses cleanly (REQ-035).
 */
class AudioFocusHelper(
    context: Context,
) {
    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)

    fun requestPauseBackgroundMedia() {
        val manager = audioManager ?: return
        val attrs =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        val request =
            AudioFocusRequest
                .Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .build()
        runCatching {
            manager.requestAudioFocus(request)
            manager.abandonAudioFocusRequest(request)
        }
    }
}
