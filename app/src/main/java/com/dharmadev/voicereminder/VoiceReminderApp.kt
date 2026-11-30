package com.dharmadev.voicereminder

import android.app.Application
import android.content.Context
import com.dharmadev.voicereminder.alarm.AlarmNotifications
import kotlinx.coroutines.launch

class VoiceReminderApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AlarmNotifications.createChannels(this)
        // Self-heal on every process start: re-arm alarms from the database (idempotent).
        container.applicationScope.launch { container.reminderAlarms.syncAll() }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as VoiceReminderApp).container
