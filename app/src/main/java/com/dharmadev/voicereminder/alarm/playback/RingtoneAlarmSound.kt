package com.dharmadev.voicereminder.alarm.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Loops an alarm ringtone on the alarm stream. Tries, in order: the reminder's chosen sound, the device's alarm
 * sound, then its ringtone and notification sounds. Reports failure only if none of them can be played.
 */
class RingtoneAlarmSound(context: Context, preferred: Uri?) : AlarmSound {

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val candidates: ArrayDeque<Uri> = ArrayDeque(
        listOfNotNull(
            preferred,
            RingtoneManager.getActualDefaultRingtoneUri(appContext, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        ).distinct(),
    )
    private var player: MediaPlayer? = null
    private var onFailure: (() -> Unit)? = null
    private var stopped = false

    override fun start(onFailure: () -> Unit) {
        this.onFailure = onFailure
        playNext()
    }

    override fun stop() {
        stopped = true
        onFailure = null
        handler.removeCallbacksAndMessages(null)
        release()
    }

    private fun playNext() {
        release()
        if (stopped) return
        val uri = candidates.removeFirstOrNull()
        if (uri == null) {
            Log.w(TAG, "No ringtone could be played")
            onFailure?.also { onFailure = null }?.invoke()
            return
        }
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            mp.isLooping = true
            mp.setOnPreparedListener { if (!stopped && player === it) it.start() }
            mp.setOnErrorListener { failed, what, extra ->
                Log.w(TAG, "Ringtone playback error: uri=$uri what=$what extra=$extra")
                handler.post { if (player === failed) playNext() }
                true
            }
            mp.setDataSource(appContext, uri)
            mp.prepareAsync()
        } catch (e: Exception) {
            // IOException / SecurityException / IllegalStateException from an unreadable or missing URI.
            Log.w(TAG, "Ringtone unavailable, trying next: uri=$uri", e)
            handler.post { playNext() }
        }
    }

    private fun release() {
        player?.let { mp -> runCatching { mp.reset() }; runCatching { mp.release() } }
        player = null
    }

    private companion object {
        const val TAG = "RingtoneAlarmSound"
    }
}
