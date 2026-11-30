package com.dharmadev.voicereminder.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.dharmadev.voicereminder.VoiceReminderApp
import com.dharmadev.voicereminder.alarm.ReminderAlarms
import com.dharmadev.voicereminder.data.ReminderRepository
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

data class ReminderListUiState(
    val loading: Boolean = true,
    val reminders: List<Reminder> = emptyList(),
    val now: Instant = Instant.EPOCH,
    val zone: ZoneId = ZoneId.systemDefault(),
)

class ReminderListViewModel(
    private val repository: ReminderRepository,
    private val alarms: ReminderAlarms,
    private val timeSource: TimeSource,
) : ViewModel() {

    /** Re-evaluates "past" markers and Today/Tomorrow labels while the list is visible. */
    private val ticker = flow {
        while (true) {
            emit(Unit)
            delay(TICK_MILLIS)
        }
    }

    val uiState: StateFlow<ReminderListUiState> =
        combine(repository.observeReminders(), ticker) { reminders, _ ->
            ReminderListUiState(
                loading = false,
                reminders = reminders,
                now = timeSource.now(),
                zone = timeSource.zone(),
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReminderListUiState())

    fun setEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch { alarms.setEnabled(id, enabled) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { alarms.delete(id) }
    }

    /**
     * Called whenever the list returns to the foreground: re-arms alarms so that, for example, exact-alarm access
     * granted in Settings takes effect for reminders saved while it was off.
     */
    fun onResume() {
        viewModelScope.launch { alarms.syncAll() }
    }

    companion object {
        private const val TICK_MILLIS = 30_000L

        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as VoiceReminderApp).container
                ReminderListViewModel(container.reminderRepository, container.reminderAlarms, container.timeSource)
            }
        }
    }
}
