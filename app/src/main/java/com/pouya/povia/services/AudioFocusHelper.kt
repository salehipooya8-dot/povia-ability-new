package com.pouya.povia.services

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager

/** Pauses music while POVIA listens, so the microphone hears you and not the song. */
class AudioFocusHelper(ctx: Context) {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var request: AudioFocusRequest? = null

    fun request() {
        if (request != null) return
        try {
            val r = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener { }
                .build()
            if (am.requestAudioFocus(r) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) request = r
        } catch (e: Exception) {
            // not critical
        }
    }

    fun abandon() {
        val r = request ?: return
        request = null
        try {
            am.abandonAudioFocusRequest(r)
        } catch (e: Exception) {
            // ignore
        }
    }
}
