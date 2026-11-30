package com.dharmadev.voicereminder

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.dharmadev.voicereminder.alarm.AlarmScheduler
import com.dharmadev.voicereminder.alarm.ReminderAlarms
import com.dharmadev.voicereminder.data.ReminderRepository
import com.dharmadev.voicereminder.data.db.AppDatabase
import com.dharmadev.voicereminder.data.settings.SettingsRepository
import com.dharmadev.voicereminder.speech.AndroidSpeechInput
import com.dharmadev.voicereminder.speech.SpeechInput
import com.dharmadev.voicereminder.speech.VoiceDraftStore
import com.dharmadev.voicereminder.util.SystemTimeSource
import com.dharmadev.voicereminder.util.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/**
 * Hand-written dependency container. Small enough not to need a DI framework; receivers and services reach it
 * through [appContainer].
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val timeSource: TimeSource = SystemTimeSource

    /** For work that must outlive a screen, e.g. a receiver's `goAsync()` handling. */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database: AppDatabase by lazy { AppDatabase.create(appContext) }

    val reminderRepository: ReminderRepository by lazy {
        ReminderRepository(database.reminderDao(), timeSource)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(appContext.settingsDataStore)
    }

    val alarmScheduler: AlarmScheduler by lazy { AlarmScheduler(appContext) }

    val speechInput: SpeechInput by lazy { AndroidSpeechInput(appContext) }

    val voiceDrafts = VoiceDraftStore()

    /** Use this, not the repository, for any change that affects when a reminder rings. */
    val reminderAlarms: ReminderAlarms by lazy {
        ReminderAlarms(reminderRepository, alarmScheduler, timeSource)
    }
}
