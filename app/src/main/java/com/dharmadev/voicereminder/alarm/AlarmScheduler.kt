package com.dharmadev.voicereminder.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.net.toUri
import com.dharmadev.voicereminder.MainActivity
import com.dharmadev.voicereminder.domain.Reminder

/** Arms and cancels the system alarm for a reminder. An interface so the coordinator can be tested with a fake. */
interface AlarmArming {
    fun canScheduleExact(): Boolean
    fun schedule(reminder: Reminder)
    fun cancel(reminderId: Long)
}

/**
 * AlarmManager-backed scheduling.
 *
 * - Uses `setAlarmClock`: the most reliable mode in Doze, shows the alarm icon in the status bar, and lets the
 *   receiver start a foreground service from the background.
 * - Each reminder has exactly one PendingIntent, identified by a data URI (`vr://reminder/{id}`), so re-scheduling
 *   replaces the previous alarm instead of adding a duplicate. The fire time travels as an extra and is checked
 *   by [AlarmDecisions.onFire] to drop stale alarms.
 * - Without exact-alarm access it falls back to an inexact alarm; the UI flags this as unreliable.
 */
class AlarmScheduler(context: Context) : AlarmArming {

    private val context = context.applicationContext
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun canScheduleExact(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    override fun schedule(reminder: Reminder) {
        val fireAtMillis = reminder.nextFireAt.toEpochMilli()
        val fire = firePendingIntent(reminder.id, fireAtMillis)
        if (canScheduleExact()) {
            try {
                alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(fireAtMillis, showPendingIntent(reminder.id)), fire)
                Log.i(TAG, "Scheduled exact alarm: id=${reminder.id} fireAt=${reminder.nextFireAt}")
                return
            } catch (e: SecurityException) {
                // Permission revoked between the check and the call.
                Log.w(TAG, "Exact alarm refused, falling back to inexact: id=${reminder.id}", e)
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAtMillis, fire)
        Log.w(TAG, "Scheduled INEXACT alarm (no exact-alarm access): id=${reminder.id} fireAt=${reminder.nextFireAt}")
    }

    override fun cancel(reminderId: Long) {
        alarmManager.cancel(firePendingIntent(reminderId, 0L))
        Log.i(TAG, "Cancelled alarm: id=$reminderId")
    }

    private fun firePendingIntent(reminderId: Long, fireAtMillis: Long): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_FIRE)
            .setData(reminderUri(reminderId))
            .putExtra(AlarmReceiver.EXTRA_REMINDER_ID, reminderId)
            .putExtra(AlarmReceiver.EXTRA_FIRE_AT, fireAtMillis)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** What the status-bar alarm chip opens. Deliberately NOT the firing intent. */
    private fun showPendingIntent(reminderId: Long): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java).setData(reminderUri(reminderId)),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val TAG = "AlarmScheduler"

        fun reminderUri(reminderId: Long): Uri = "vr://reminder/$reminderId".toUri()
    }
}
