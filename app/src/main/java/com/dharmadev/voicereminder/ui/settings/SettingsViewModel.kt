package com.dharmadev.voicereminder.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dharmadev.voicereminder.VoiceReminderApp
import com.dharmadev.voicereminder.alarm.ReminderAlarms
import com.dharmadev.voicereminder.data.settings.AppSettings
import com.dharmadev.voicereminder.data.settings.SettingsRepository
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val alarms: ReminderAlarms,
    private val timeSource: TimeSource,
) : ViewModel() {

    /** Null until DataStore has been read, so the screen never flashes defaults over real values. */
    val settings: StateFlow<AppSettings?> =
        repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setDefaultSoundMode(mode: SoundMode) = launch { repository.setDefaultSoundMode(mode) }

    /** Null means "use the system default alarm sound". */
    fun setDefaultRingtone(uri: String?) = launch { repository.setDefaultRingtoneUri(uri) }

    fun setSnoozeMinutes(minutes: Int) = launch { repository.setSnoozeDurationMinutes(minutes) }

    fun setAlarmDurationMinutes(minutes: Int) = launch { repository.setSpokenAlarmDurationSeconds(minutes * 60) }

    fun setVibrate(enabled: Boolean) = launch { repository.setVibrate(enabled) }

    fun setSpeechRate(rate: Float) = launch { repository.setSpeechRate(rate) }

    /** Creates a real reminder that rings shortly, for checking sound and lock-screen behaviour on the device. */
    fun scheduleTestAlarm(title: String) = launch {
        val current = repository.current()
        val at = timeSource.now().plusSeconds(TEST_ALARM_DELAY_SECONDS).atZone(timeSource.zone())
        alarms.create(title, at, TimeAnchor.FIXED_INSTANT, current.defaultSoundMode, current)
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    companion object {
        const val TEST_ALARM_DELAY_SECONDS = 15L

        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VoiceReminderApp).container
                SettingsViewModel(container.settingsRepository, container.reminderAlarms, container.timeSource)
            }
        }
    }
}
