package com.dharmadev.voicereminder.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.dharmadev.voicereminder.domain.SoundMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Global defaults. Each reminder copies these at creation time and keeps its own values afterwards. */
data class AppSettings(
    val defaultSoundMode: SoundMode = SoundMode.SPEAK_TITLE,
    /** Null means the system default alarm sound. */
    val defaultRingtoneUri: String? = null,
    val snoozeDurationMinutes: Int = 10,
    val spokenAlarmDurationSeconds: Int = 300,
    val vibrate: Boolean = true,
) {
    companion object {
        val SNOOZE_CHOICES_MINUTES = listOf(5, 10, 15)
        val ALARM_DURATION_CHOICES_MINUTES = listOf(1, 3, 5, 10)
    }
}

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<AppSettings> = dataStore.data.map { it.toSettings() }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setDefaultSoundMode(mode: SoundMode) = dataStore.edit { it[Keys.DEFAULT_SOUND_MODE] = mode.name }

    suspend fun setDefaultRingtoneUri(uri: String?) = dataStore.edit { prefs ->
        if (uri == null) prefs.remove(Keys.DEFAULT_RINGTONE_URI) else prefs[Keys.DEFAULT_RINGTONE_URI] = uri
    }

    suspend fun setSnoozeDurationMinutes(minutes: Int) = dataStore.edit {
        it[Keys.SNOOZE_MINUTES] = minutes.coerceIn(1, 60)
    }

    suspend fun setSpokenAlarmDurationSeconds(seconds: Int) = dataStore.edit {
        it[Keys.ALARM_DURATION_SECONDS] = seconds.coerceIn(30, 30 * 60)
    }

    suspend fun setVibrate(enabled: Boolean) = dataStore.edit { it[Keys.VIBRATE] = enabled }

    private fun Preferences.toSettings(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            defaultSoundMode = this[Keys.DEFAULT_SOUND_MODE]
                ?.let { stored -> SoundMode.entries.firstOrNull { it.name == stored } }
                ?: defaults.defaultSoundMode,
            defaultRingtoneUri = this[Keys.DEFAULT_RINGTONE_URI],
            snoozeDurationMinutes = this[Keys.SNOOZE_MINUTES] ?: defaults.snoozeDurationMinutes,
            spokenAlarmDurationSeconds = this[Keys.ALARM_DURATION_SECONDS] ?: defaults.spokenAlarmDurationSeconds,
            vibrate = this[Keys.VIBRATE] ?: defaults.vibrate,
        )
    }

    private object Keys {
        val DEFAULT_SOUND_MODE = stringPreferencesKey("default_sound_mode")
        val DEFAULT_RINGTONE_URI = stringPreferencesKey("default_ringtone_uri")
        val SNOOZE_MINUTES = intPreferencesKey("snooze_minutes")
        val ALARM_DURATION_SECONDS = intPreferencesKey("alarm_duration_seconds")
        val VIBRATE = booleanPreferencesKey("vibrate")
    }
}
