package com.dharmadev.voicereminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.dharmadev.voicereminder.appContainer
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Receives the AlarmManager broadcast and immediately hands over to [AlarmService], which owns the decision and the
 * sound. If Android refuses to start the foreground service (e.g. after an inexact alarm), it falls back to a
 * high-priority notification whose channel plays the alarm sound once, so the reminder is never silent.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val id = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        val fireAt = intent.getLongExtra(EXTRA_FIRE_AT, 0L)
        if (id < 0) return
        Log.i(TAG, "Alarm fired: id=$id fireAt=${Instant.ofEpochMilli(fireAt)}")
        try {
            AlarmService.ring(context, id, fireAt)
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+) extends IllegalStateException.
            Log.w(TAG, "Could not start alarm service, using backup notification: id=$id", e)
            fallback(context, id, fireAt)
        } catch (e: SecurityException) {
            Log.w(TAG, "Could not start alarm service, using backup notification: id=$id", e)
            fallback(context, id, fireAt)
        }
    }

    private fun fallback(context: Context, id: Long, fireAt: Long) {
        val pending = goAsync()
        val container = context.appContainer
        container.applicationScope.launch {
            try {
                val fired = container.reminderAlarms.onFired(id, Instant.ofEpochMilli(fireAt))
                val reminder = fired.reminder
                when {
                    reminder == null -> Unit
                    fired.action == FireAction.RING -> AlarmNotifications.showBackup(context, reminder)
                    fired.action == FireAction.MISSED -> AlarmNotifications.showMissed(context, reminder)
                    else -> Unit
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "AlarmReceiver"
        const val ACTION_FIRE = "com.dharmadev.voicereminder.action.FIRE"
        const val EXTRA_REMINDER_ID = "reminder_id"
        const val EXTRA_FIRE_AT = "fire_at"
    }
}
