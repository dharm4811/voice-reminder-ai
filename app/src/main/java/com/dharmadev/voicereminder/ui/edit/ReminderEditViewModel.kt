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
import com.dharmadev.voicereminder.ui.nav.Routes
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class EditError { BLANK_TITLE, NOT_IN_FUTURE }

data class ReminderEditUiState(
    val loading: Boolean = true,
    val isNew: Boolean = true,
    val title: String = "",
    val date: LocalDate = LocalDate.MIN,
    val time: LocalTime = LocalTime.MIDNIGHT,
    val soundMode: SoundMode = SoundMode.SPEAK_TITLE,
    val error: EditError? = null,
    /** Set once saved or once the edited reminder turns out to be gone; the screen then navigates back. */
    val finished: Boolean = false,
)

/**
 * Manual create/edit form. In Phase 4 the voice flow pre-fills the same draft fields, and this screen becomes the
 * confirmation/review step.
 */
class ReminderEditViewModel(
    savedStateHandle: SavedStateHandle,
    private val reminders: ReminderRepository,
    private val alarms: ReminderAlarms,
    private val settings: SettingsRepository,
    private val timeSource: TimeSource,
) : ViewModel() {

    private val reminderId: Long? = savedStateHandle.get<Long>(Routes.ARG_ID)?.takeIf { it != Routes.NO_ID }

    private val _uiState = MutableStateFlow(ReminderEditUiState())
    val uiState: StateFlow<ReminderEditUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val zone = timeSource.zone()
        val id = reminderId
        if (id == null) {
            // Default to the next full hour so the form starts valid.
            val start = timeSource.now().atZone(zone).truncatedTo(ChronoUnit.HOURS).plusHours(1)
            _uiState.value = ReminderEditUiState(
                loading = false,
                isNew = true,
                date = start.toLocalDate(),
                time = start.toLocalTime(),
                soundMode = settings.current().defaultSoundMode,
            )
            return
        }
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
    }

    fun onTitleChange(title: String) = _uiState.update { it.copy(title = title, error = null) }

    fun onDateChange(date: LocalDate) = _uiState.update { it.copy(date = date, error = null) }

    fun onTimeChange(time: LocalTime) = _uiState.update { it.copy(time = time, error = null) }

    fun onSpeakTitleChange(speak: Boolean) = _uiState.update {
        it.copy(soundMode = if (speak) SoundMode.SPEAK_TITLE else SoundMode.DEFAULT_RINGTONE)
    }

    fun save() {
        val state = _uiState.value
        if (state.loading || state.finished) return
        val draft = ReminderDraft(state.title, state.date, state.time, state.soundMode, TimeAnchor.WALL_CLOCK)
        when (val result = draft.validate(timeSource.now(), timeSource.zone())) {
            DraftValidation.BlankTitle -> _uiState.update { it.copy(error = EditError.BLANK_TITLE) }
            DraftValidation.NotInFuture -> _uiState.update { it.copy(error = EditError.NOT_IN_FUTURE) }
            is DraftValidation.Valid -> viewModelScope.launch {
                val id = reminderId
                if (id == null) {
                    alarms.create(result.title, result.triggerAt, draft.timeAnchor, draft.soundMode, settings.current())
                } else {
                    alarms.update(id, result.title, result.triggerAt, draft.timeAnchor, draft.soundMode)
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
                    container.timeSource,
                )
            }
        }
    }
}
