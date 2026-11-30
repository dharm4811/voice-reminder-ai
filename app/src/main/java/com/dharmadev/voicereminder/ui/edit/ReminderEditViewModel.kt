package com.dharmadev.voicereminder.ui.edit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dharmadev.voicereminder.VoiceReminderApp
import com.dharmadev.voicereminder.alarm.ReminderAlarms
import com.dharmadev.voicereminder.data.ReminderRepository
import com.dharmadev.voicereminder.data.settings.SettingsRepository
import com.dharmadev.voicereminder.domain.DraftValidation
import com.dharmadev.voicereminder.domain.ReminderDraft
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.domain.validate
import com.dharmadev.voicereminder.parse.TimeChoice
import com.dharmadev.voicereminder.parse.TimeQuestion
import com.dharmadev.voicereminder.speech.VoiceDraftStore
import com.dharmadev.voicereminder.ui.nav.Routes
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

enum class EditError { BLANK_TITLE, NOT_IN_FUTURE, TIME_NOT_CHOSEN }

data class ReminderEditUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val title: String = "",
    val date: LocalDate = LocalDate.MIN,
    /** Null until the user has a definite time; saving is blocked until then. */
    val time: LocalTime? = null,
    val soundMode: SoundMode = SoundMode.SPEAK_TITLE,
    val error: EditError? = null,
    /** Set once saved or once the edited reminder turns out to be gone; the screen then navigates back. */
    val finished: Boolean = false,
    /** Voice flow only: what was heard, shown so a bad transcription can be spotted. */
    val transcript: String? = null,
    val question: TimeQuestion = TimeQuestion.None,
    val choices: List<TimeChoice> = emptyList(),
    val anchor: TimeAnchor = TimeAnchor.WALL_CLOCK,
    /** Relative voice times ("in 30 minutes") keep their exact moment until the user edits the date or time. */
    val exactAt: ZonedDateTime? = null,
)

/**
 * Create / edit form, and the confirmation step after voice input: the voice flow pre-fills it and any open
 * question (no time, AM or PM, time passed, several times) must be answered before it can be saved.
 */
class ReminderEditViewModel(
    savedStateHandle: SavedStateHandle,
    private val reminders: ReminderRepository,
    private val alarms: ReminderAlarms,
    private val settings: SettingsRepository,
    private val voiceDrafts: VoiceDraftStore,
    private val timeSource: TimeSource,
) : ViewModel() {

    private val reminderId: Long? = savedStateHandle.get<Long>(Routes.ARG_ID)?.takeIf { it != Routes.NO_ID }
    private val fromVoice: Boolean = savedStateHandle.get<Boolean>(Routes.ARG_FROM_VOICE) ?: false

    private val _uiState = MutableStateFlow(ReminderEditUiState())
    val uiState: StateFlow<ReminderEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val zone = timeSource.zone()
        val id = reminderId
        if (id != null) {
            val existing = reminders.get(id)
            if (existing == null) {
                _uiState.value = ReminderEditUiState(loading = false, finished = true)
                return
            }
            val local = existing.triggerAt.atZone(zone)
            _uiState.value = ReminderEditUiState(
                loading = false,
                isNew = false,
                title = existing.title,
                date = local.toLocalDate(),
                time = local.toLocalTime(),
                soundMode = existing.soundMode,
            )
            return
        }

        val defaultSound = settings.current().defaultSoundMode
        val voice = if (fromVoice) voiceDrafts.take() else null
        if (voice != null) {
            _uiState.value = ReminderEditUiState(
                loading = false,
                isNew = true,
                title = voice.title,
                date = voice.date,
                time = voice.time,
                soundMode = defaultSound,
                transcript = voice.transcript,
                question = voice.question,
                choices = voice.choices,
                anchor = voice.anchor,
                exactAt = voice.exactAt,
            )
            return
        }
        // Manual entry: default to the next full hour so the form starts valid.
        val start = timeSource.now().atZone(zone).truncatedTo(ChronoUnit.HOURS).plusHours(1)
        _uiState.value = ReminderEditUiState(
            loading = false,
            isNew = true,
            date = start.toLocalDate(),
            time = start.toLocalTime(),
            soundMode = defaultSound,
        )
    }

    fun onTitleChange(title: String) = _uiState.update { it.copy(title = title, error = null) }

    fun onDateChange(date: LocalDate) = _uiState.update {
        it.copy(date = date, error = null, exactAt = null, anchor = TimeAnchor.WALL_CLOCK)
    }

    fun onTimeChange(time: LocalTime) = _uiState.update {
        it.copy(
            time = time,
            error = null,
            exactAt = null,
            anchor = TimeAnchor.WALL_CLOCK,
            question = TimeQuestion.None,
            choices = emptyList(),
        )
    }

    fun onChoice(choice: TimeChoice) = _uiState.update {
        it.copy(
            date = choice.at.toLocalDate(),
            time = choice.at.toLocalTime().withSecond(0).withNano(0),
            anchor = choice.anchor,
            exactAt = choice.at.takeIf { choice.anchor == TimeAnchor.FIXED_INSTANT },
            question = TimeQuestion.None,
            choices = emptyList(),
            error = null,
        )
    }

    fun onSpeakTitleChange(speak: Boolean) = _uiState.update {
        it.copy(soundMode = if (speak) SoundMode.SPEAK_TITLE else SoundMode.DEFAULT_RINGTONE)
    }

    fun save() {
        val state = _uiState.value
        if (state.loading || state.finished) return
        val time = state.time ?: return _uiState.update { it.copy(error = EditError.TIME_NOT_CHOSEN) }
        val now = timeSource.now()
        val draft = ReminderDraft(state.title, state.date, time, state.soundMode, state.anchor)
        when (val result = draft.validate(now, timeSource.zone())) {
            DraftValidation.BlankTitle -> _uiState.update { it.copy(error = EditError.BLANK_TITLE) }
            DraftValidation.NotInFuture -> _uiState.update { it.copy(error = EditError.NOT_IN_FUTURE) }
            is DraftValidation.Valid -> viewModelScope.launch {
                val at = state.exactAt?.takeIf { it.toInstant().isAfter(now) } ?: result.triggerAt
                val id = reminderId
                if (id == null) {
                    alarms.create(result.title, at, draft.timeAnchor, draft.soundMode, settings.current())
                } else {
                    alarms.update(id, result.title, at, draft.timeAnchor, draft.soundMode)
                }
                _uiState.update { it.copy(finished = true) }
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VoiceReminderApp).container
                ReminderEditViewModel(
                    createSavedStateHandle(),
                    container.reminderRepository,
                    container.reminderAlarms,
                    container.settingsRepository,
                    container.voiceDrafts,
                    container.timeSource,
                )
            }
        }
    }
}
