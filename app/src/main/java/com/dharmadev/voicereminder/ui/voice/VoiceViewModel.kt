package com.dharmadev.voicereminder.ui.voice

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dharmadev.voicereminder.VoiceReminderApp
import com.dharmadev.voicereminder.parse.ReminderParser
import com.dharmadev.voicereminder.parse.toPrefill
import com.dharmadev.voicereminder.speech.SpeechError
import com.dharmadev.voicereminder.speech.SpeechEvent
import com.dharmadev.voicereminder.speech.SpeechInput
import com.dharmadev.voicereminder.speech.VoiceDraftStore
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface VoiceUiState {
    data object Idle : VoiceUiState
    data class Listening(val partial: String = "", val level: Float = 0f, val ready: Boolean = false) : VoiceUiState
    data class Processing(val transcript: String) : VoiceUiState
    data class Failed(val error: SpeechError, val transcript: String = "") : VoiceUiState
}

class VoiceViewModel(
    private val speech: SpeechInput,
    private val parser: ReminderParser,
    private val drafts: VoiceDraftStore,
    private val timeSource: TimeSource,
) : ViewModel() {

    private val _state = MutableStateFlow<VoiceUiState>(VoiceUiState.Idle)
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private val _openReview = Channel<Unit>(Channel.BUFFERED)

    /** Emits once a sentence has been recognised and parsed; the screen then opens the review screen. */
    val openReview: Flow<Unit> = _openReview.receiveAsFlow()

    private var listening: Job? = null

    /** Starts one recognition session. Call only after microphone permission is granted. */
    fun start() {
        if (listening?.isActive == true) return
        if (!speech.isAvailable()) {
            _state.value = VoiceUiState.Failed(SpeechError.UNAVAILABLE)
            return
        }
        _state.value = VoiceUiState.Listening()
        listening = viewModelScope.launch {
            // Never leave the microphone open indefinitely, whatever the recogniser does.
            val finished = withTimeoutOrNull(MAX_LISTEN_MILLIS) {
                speech.listen().collect(::onEvent)
                true
            }
            if (finished == null && _state.value is VoiceUiState.Listening) {
                _state.value = VoiceUiState.Failed(SpeechError.NO_SPEECH, partialText())
            }
        }
    }

    /** Stops listening without using what was heard. */
    fun cancel() {
        listening?.cancel()
        listening = null
        _state.value = VoiceUiState.Idle
    }

    fun onPermissionDenied() {
        _state.value = VoiceUiState.Failed(SpeechError.PERMISSION)
    }

    private fun onEvent(event: SpeechEvent) {
        val current = _state.value
        when (event) {
            SpeechEvent.Ready -> if (current is VoiceUiState.Listening) _state.value = current.copy(ready = true)
            is SpeechEvent.Level -> if (current is VoiceUiState.Listening) _state.value = current.copy(level = event.level)
            is SpeechEvent.Partial -> if (current is VoiceUiState.Listening) _state.value = current.copy(partial = event.text)
            SpeechEvent.Processing -> _state.value = VoiceUiState.Processing(partialText())
            is SpeechEvent.Failed -> _state.value = VoiceUiState.Failed(event.error, partialText())
            is SpeechEvent.Final -> onSentence(event.text)
        }
    }

    private fun onSentence(text: String) {
        _state.value = VoiceUiState.Processing(text)
        val now = timeSource.now().atZone(timeSource.zone())
        drafts.put(parser.parse(text, now).toPrefill(now.toLocalDate()))
        _openReview.trySend(Unit)
        _state.value = VoiceUiState.Idle
    }

    private fun partialText(): String = when (val s = _state.value) {
        is VoiceUiState.Listening -> s.partial
        is VoiceUiState.Processing -> s.transcript
        is VoiceUiState.Failed -> s.transcript
        VoiceUiState.Idle -> ""
    }

    companion object {
        private const val MAX_LISTEN_MILLIS = 20_000L

        val Factory = viewModelFactory {
            initializer {
                val c = (this[APPLICATION_KEY] as VoiceReminderApp).container
                VoiceViewModel(c.speechInput, ReminderParser(), c.voiceDrafts, c.timeSource)
            }
        }
    }
}
