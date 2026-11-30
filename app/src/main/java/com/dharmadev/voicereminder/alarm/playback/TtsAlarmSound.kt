package com.dharmadev.voicereminder.alarm.playback

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Speaks [text] on the alarm stream, pauses, and repeats until stopped.
 *
 * One TextToSpeech instance is reused for every repetition. Anything that goes wrong — engine missing, init
 * timeout, unsupported language, speak error, or the engine going quiet — reports failure once so the
 * [PlaybackController] can switch to the ringtone. Callbacks from earlier utterances are ignored by id.
 */
class TtsAlarmSound(
    context: Context,
    private val text: String,
    private val speechRate: Float = 1.0f,
    private val pauseMillis: Long = 1_500,
) : AlarmSound {

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var onFailure: (() -> Unit)? = null
    private var stopped = false
    private var utteranceSeq = 0
    private var currentUtterance: String? = null

    private val initTimeout = Runnable { fail("init timeout") }
    private val watchdog = Runnable { fail("no progress from engine") }
    private val speakAgain = Runnable { speakOnce() }

    override fun start(onFailure: () -> Unit) {
        this.onFailure = onFailure
        handler.postDelayed(initTimeout, INIT_TIMEOUT_MILLIS)
        try {
            tts = TextToSpeech(appContext) { status -> handler.post { onInit(status) } }
        } catch (e: RuntimeException) {
            Log.w(TAG, "TextToSpeech constructor failed", e)
            fail("constructor")
        }
    }

    override fun stop() {
        stopped = true
        onFailure = null
        handler.removeCallbacksAndMessages(null)
        tts?.let { engine ->
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }
        tts = null
    }

    private fun onInit(status: Int) {
        handler.removeCallbacks(initTimeout)
        val engine = tts
        if (stopped || engine == null) return
        if (status != TextToSpeech.SUCCESS) return fail("init status=$status")
        if (!selectLanguage(engine)) return fail("no usable language")
        engine.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        engine.setSpeechRate(speechRate)
        engine.setOnUtteranceProgressListener(listener)
        speakOnce()
    }

    /** Device language first, then English variants. */
    private fun selectLanguage(engine: TextToSpeech): Boolean =
        listOf(Locale.getDefault(), Locale.US, Locale.UK, Locale.ENGLISH).distinct().any { locale ->
            runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.ERROR) >= TextToSpeech.LANG_AVAILABLE
        }

    private fun speakOnce() {
        val engine = tts
        if (stopped || engine == null) return
        val id = "vr-${++utteranceSeq}"
        currentUtterance = id
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
        if (result != TextToSpeech.SUCCESS) return fail("speak result=$result")
        handler.removeCallbacks(watchdog)
        handler.postDelayed(watchdog, WATCHDOG_BASE_MILLIS + text.length * WATCHDOG_PER_CHAR_MILLIS)
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) {
            handler.post {
                if (stopped || utteranceId != currentUtterance) return@post
                handler.removeCallbacks(watchdog)
                handler.postDelayed(speakAgain, pauseMillis)
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = onUtteranceError(utteranceId, TextToSpeech.ERROR)

        override fun onError(utteranceId: String?, errorCode: Int) = onUtteranceError(utteranceId, errorCode)
    }

    private fun onUtteranceError(utteranceId: String?, errorCode: Int) {
        handler.post { if (utteranceId == currentUtterance) fail("utterance error=$errorCode") }
    }

    private fun fail(reason: String) {
        if (stopped) return
        Log.w(TAG, "Speech alarm failed: reason=$reason")
        val callback = onFailure ?: return
        onFailure = null
        callback()
    }

    private companion object {
        const val TAG = "TtsAlarmSound"
        const val INIT_TIMEOUT_MILLIS = 5_000L
        const val WATCHDOG_BASE_MILLIS = 10_000L
        const val WATCHDOG_PER_CHAR_MILLIS = 150L
    }
}
