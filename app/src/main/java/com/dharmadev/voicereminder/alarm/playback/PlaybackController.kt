package com.dharmadev.voicereminder.alarm.playback

import android.util.Log
import com.dharmadev.voicereminder.domain.SoundMode

/** One way of making alarm noise. Implementations loop until [stop] and report problems via `onFailure`. */
interface AlarmSound {
    /** Starts looping. [onFailure] is called at most once, on the main thread, if the sound cannot play. */
    fun start(onFailure: () -> Unit)

    /** Stops and releases everything. Idempotent. */
    fun stop()
}

enum class SoundKind { SPEECH, RINGTONE, TONE }

/**
 * Plays the reminder's chosen sound and guarantees the alarm is never silent: if speech fails it switches to the
 * ringtone; if the ringtone fails, to a generated tone. Main-thread only.
 */
class PlaybackController(private val create: (SoundKind) -> AlarmSound) {

    private var active: AlarmSound? = null
    private var stopped = false

    /** The sound currently playing, for logging and tests. */
    var activeKind: SoundKind? = null
        private set

    fun start(mode: SoundMode) {
        play(if (mode == SoundMode.SPEAK_TITLE) SoundKind.SPEECH else SoundKind.RINGTONE)
    }

    fun stop() {
        stopped = true
        active?.stop()
        active = null
        activeKind = null
    }

    private fun play(kind: SoundKind) {
        if (stopped) return
        val sound = create(kind)
        active = sound
        activeKind = kind
        sound.start(
            onFailure = {
                if (active === sound && !stopped) {
                    sound.stop()
                    val next = fallbackFor(kind)
                    Log.w(TAG, "Alarm sound failed, falling back: failed=$kind next=$next")
                    if (next != null) play(next) else {
                        active = null
                        activeKind = null
                    }
                }
            },
        )
    }

    private fun fallbackFor(kind: SoundKind): SoundKind? = when (kind) {
        SoundKind.SPEECH -> SoundKind.RINGTONE
        SoundKind.RINGTONE -> SoundKind.TONE
        SoundKind.TONE -> null
    }

    private companion object {
        const val TAG = "PlaybackController"
    }
}
