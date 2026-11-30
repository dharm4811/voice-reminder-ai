package com.dharmadev.voicereminder.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.dharmadev.voicereminder.appContainer
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * Re-arms alarms after events that clear or shift them: reboot (Android drops all alarms), app update,
 * manual clock change, time-zone change, and exact-alarm permission being granted or revoked.
 *
 * Exported because these are system broadcasts; every action handled here is a protected broadcast that only the
 * system can send, and anything else is ignored.
 */
class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in HANDLED_ACTIONS) return
        if (action == Intent.ACTION_TIMEZONE_CHANGED) {
            // Make sure this process sees the new zone before re-anchoring reminders.
            TimeZone.setDefault(null)
        }
        val pending = goAsync()
        context.appContainer.applicationScope.launch {
            try {
                AlarmSync.syncAndAnnounce(context, reason = action ?: "unknown")
            } finally {
                pending.finish()
            }
        }
    }

    @SuppressLint("InlinedApi") // Action strings are only matched; older devices simply never send the newer ones.
    private companion object {
        val HANDLED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, // value is "android.intent.action.TIME_SET"
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}

object AlarmSync {
    private const val TAG = "AlarmSync"

    /** Re-syncs all alarms and posts one "missed" notification for each reminder that passed while it could not ring. */
    suspend fun syncAndAnnounce(context: Context, reason: String) {
        val missed = context.appContainer.reminderAlarms.syncAll()
        missed.forEach { AlarmNotifications.showMissed(context, it) }
        Log.i(TAG, "Alarm sync done: reason=$reason missed=${missed.size}")
    }
}
