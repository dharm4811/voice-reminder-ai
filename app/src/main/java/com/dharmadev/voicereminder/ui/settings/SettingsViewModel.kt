package com.dharmadev.voicereminder.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dharmadev.voicereminder.VoiceReminderApp
import com.dharmadev.voicereminder.data.settings.AppSettings
import com.dharmadev.voicereminder.data.settings.SettingsRepository
import com.dharmadev.voicereminder.domain.SoundMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    /** Null until DataStore has been read, so the screen never flashes defaults over real values. */
    val settings: StateFlow<AppSettings?> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setSpeakTitleByDefault(speak: Boolean) = launch {
        repository.setDefaultSoundMode(if (speak) SoundMode.SPEAK_TITLE else SoundMode.DEFAULT_RINGTONE)
    }

    fun setSnoozeMinutes(minutes: Int) = launch { repository.setSnoozeDurationMinutes(minutes) }

    fun setAlarmDurationMinutes(minutes: Int) = launch { repository.setSpokenAlarmDurationSeconds(minutes * 60) }

    fun setVibrate(enabled: Boolean) = launch { repository.setVibrate(enabled) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                SettingsViewModel((this[APPLICATION_KEY] as VoiceReminderApp).container.settingsRepository)
            }
        }
    }
}
