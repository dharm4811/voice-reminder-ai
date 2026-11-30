package com.dharmadev.voicereminder.alarm.playback

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.util.Log

/** Last-resort alarm: a generated beep on the alarm stream. Needs no files, so it works when every sound is missing. */
class ToneAlarmSound : AlarmSound {

    private val handler = Handler(Looper.getMainLooper())
    private var generator: ToneGenerator? = null

    private val beep = object : Runnable {
        override fun run() {
            generator?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, BEEP_MILLIS)
            handler.postDelayed(this, BEEP_MILLIS + GAP_MILLIS.toLong())
        }
    }

    override fun start(onFailure: () -> Unit) {
        try {
            generator = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
            handler.post(beep)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Tone generator unavailable", e)
            onFailure()
        }
    }

    override fun stop() {
        handler.removeCallbacksAndMessages(null)
        generator?.let { runCatching { it.stopTone() }; runCatching { it.release() } }
        generator = null
    }

    private companion object {
        const val TAG = "ToneAlarmSound"
        const val BEEP_MILLIS = 1_000
        const val GAP_MILLIS = 500
    }
}
