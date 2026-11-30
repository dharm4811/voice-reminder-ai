package com.dharmadev.voicereminder

import android.app.Application
import android.content.Context
import com.dharmadev.voicereminder.alarm.AlarmNotifications
import com.dharmadev.voicereminder.alarm.AlarmSync
import kotlinx.coroutines.launch

class VoiceReminderApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AlarmNotifications.createChannels(this)
        // Self-heal on every process start: re-arm alarms from the database (idempotent, serialised with the
        // boot/time-change receiver so a missed reminder is announced exactly once).
        container.applicationScope.launch { AlarmSync.syncAndAnnounce(this@VoiceReminderApp, reason = "app start") }
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as VoiceReminderApp).container
