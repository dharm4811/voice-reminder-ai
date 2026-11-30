package com.dharmadev.voicereminder.speech

import kotlinx.coroutines.flow.Flow

/** Why recognition ended without a usable sentence. */
enum class SpeechError { NO_SPEECH, NETWORK, BUSY, PERMISSION, LANGUAGE, UNAVAILABLE, AUDIO, OTHER }

sealed interface SpeechEvent {
    /** The microphone is open; the user can speak. */
    data object Ready : SpeechEvent

    /** Input loudness, roughly 0..1, for the listening animation. */
    data class Level(val level: Float) : SpeechEvent

    data class Partial(val text: String) : SpeechEvent

    /** The user stopped speaking; the recogniser is producing the final text. */
    data object Processing : SpeechEvent

    data class Final(val text: String) : SpeechEvent

    data class Failed(val error: SpeechError) : SpeechEvent
}

/**
 * Speech-to-text, separate from parsing. The platform recogniser is the MVP implementation; an offline engine
 * (e.g. Vosk) can replace it behind this interface.
 *
 * [listen] opens the microphone for one sentence only. The flow completes after [SpeechEvent.Final] or
 * [SpeechEvent.Failed]; cancelling collection stops listening immediately and releases the microphone.
 */
interface SpeechInput {
    fun isAvailable(): Boolean
    fun listen(): Flow<SpeechEvent>
}
