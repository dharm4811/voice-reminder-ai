package com.dharmadev.voicereminder.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.dharmadev.voicereminder.MainActivity
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.ui.ringing.AlarmActivity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Notification channels and notifications for alarms.
 *
 * The ringing channel is silent on purpose: [AlarmService] plays the sound itself (speech or ringtone, with
 * fallbacks). Silence comes from the channel, not from `setSilent()`, which would also suppress the full-screen
 * intent.
 */
object AlarmNotifications {

    const val CHANNEL_RINGING = "ringing"
    private const val CHANNEL_MISSED = "missed"
    private const val CHANNEL_BACKUP = "backup_alarm"

    const val RINGING_NOTIFICATION_ID = 1
    private const val TAG_MISSED = "missed"
    private const val TAG_BACKUP = "backup"
    private const val TAG_AUTO_SNOOZED = "auto_snoozed"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val ringing = NotificationChannel(
            CHANNEL_RINGING,
            context.getString(R.string.channel_ringing_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_ringing_description)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val missed = NotificationChannel(
            CHANNEL_MISSED,
            context.getString(R.string.channel_missed_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        // Used only when the alarm service could not start: the channel's own sound is then the alarm.
        val backup = NotificationChannel(
            CHANNEL_BACKUP,
            context.getString(R.string.channel_backup_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.channel_backup_description)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannels(listOf(ringing, missed, backup))
    }

    /** Shown for the split second between the service starting and the reminder being loaded. */
    fun starting(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(context.getString(R.string.notif_reminder))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .build()

    fun ringing(context: Context, reminder: Reminder, firedFor: Instant): Notification =
        NotificationCompat.Builder(context, CHANNEL_RINGING)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(reminder.title)
            .setContentText(formatTime(firedFor))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(alarmScreen(context, reminder.id))
            .setFullScreenIntent(alarmScreen(context, reminder.id), true)
            .setDeleteIntent(AlarmService.dismissIntent(context, reminder.id))
            .addAction(0, snoozeLabel(context, reminder), AlarmService.snoozeIntent(context, reminder.id))
            .addAction(0, context.getString(R.string.action_dismiss), AlarmService.dismissIntent(context, reminder.id))
            .build()

    /** Fallback when the playback service could not start: one alarm-channel sound plus the same actions. */
    fun showBackup(context: Context, reminder: Reminder) {
        val notification = NotificationCompat.Builder(context, CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(reminder.title)
            .setContentText(formatTime(reminder.nextFireAt))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openApp(context))
            .setFullScreenIntent(alarmScreen(context, reminder.id), true)
            .addAction(0, snoozeLabel(context, reminder), AlarmService.snoozeIntent(context, reminder.id))
            .addAction(0, context.getString(R.string.action_dismiss), AlarmService.dismissIntent(context, reminder.id))
            .setAutoCancel(true)
            .build()
        notify(context, TAG_BACKUP, reminder.id, notification)
    }

    fun cancelBackup(context: Context, reminderId: Long) {
        NotificationManagerCompat.from(context).cancel(TAG_BACKUP, reminderId.hashCode())
    }

    /** Quiet note after an unanswered alarm snoozed itself, so the user knows it will ring again. */
    fun showAutoSnoozed(context: Context, reminder: Reminder) {
        val until = reminder.snoozedUntil ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(reminder.title)
            .setContentText(context.getString(R.string.notif_auto_snoozed, formatTime(until)))
            .setContentIntent(openApp(context))
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setAutoCancel(true)
            .build()
        notify(context, TAG_AUTO_SNOOZED, reminder.id, notification)
    }

    fun cancelAutoSnoozed(context: Context, reminderId: Long) {
        NotificationManagerCompat.from(context).cancel(TAG_AUTO_SNOOZED, reminderId.hashCode())
    }

    fun showMissed(context: Context, reminder: Reminder) {
        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(context.getString(R.string.notif_missed_title))
            .setContentText(context.getString(R.string.notif_missed_body, reminder.title, formatTime(reminder.nextFireAt)))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        notify(context, TAG_MISSED, reminder.id, notification)
    }

    private fun notify(context: Context, tag: String, reminderId: Long, notification: Notification) {
        val nm = NotificationManagerCompat.from(context)
        if (nm.areNotificationsEnabled()) {
            try {
                nm.notify(tag, reminderId.hashCode(), notification)
            } catch (e: SecurityException) {
                android.util.Log.w("AlarmNotifications", "Notification permission missing: tag=$tag", e)
            }
        }
    }

    private fun snoozeLabel(context: Context, reminder: Reminder) =
        context.getString(R.string.action_snooze_minutes, reminder.snoozeDurationMinutes)

    private fun alarmScreen(context: Context, reminderId: Long): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, AlarmActivity::class.java)
            .setData(AlarmScheduler.reminderUri(reminderId))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun formatTime(instant: Instant): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(instant.atZone(ZoneId.systemDefault()))
}
