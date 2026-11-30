package com.dharmadev.voicereminder

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import com.dharmadev.voicereminder.data.ReminderRepository
import com.dharmadev.voicereminder.data.db.AppDatabase
import com.dharmadev.voicereminder.data.settings.SettingsRepository
import com.dharmadev.voicereminder.util.SystemTimeSource
import com.dharmadev.voicereminder.util.TimeSource

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/**
 * Hand-written dependency container. Small enough not to need a DI framework; receivers and services added in later
 * phases reach it through [VoiceReminderApp.container].
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val timeSource: TimeSource = SystemTimeSource

    private val database: AppDatabase by lazy { AppDatabase.create(appContext) }

    val reminderRepository: ReminderRepository by lazy {
        ReminderRepository(database.reminderDao(), timeSource)
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(appContext.settingsDataStore)
    }
}
