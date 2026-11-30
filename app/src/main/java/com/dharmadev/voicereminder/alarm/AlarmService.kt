package com.dharmadev.voicereminder.alarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.alarm.playback.AlarmAudioFocus
import com.dharmadev.voicereminder.alarm.playback.AlarmVibration
import com.dharmadev.voicereminder.alarm.playback.PlaybackController
import com.dharmadev.voicereminder.alarm.playback.RingtoneAlarmSound
import com.dharmadev.voicereminder.alarm.playback.SoundKind
import com.dharmadev.voicereminder.alarm.playback.ToneAlarmSound
import com.dharmadev.voicereminder.alarm.playback.TtsAlarmSound
import com.dharmadev.voicereminder.appContainer
import com.dharmadev.voicereminder.domain.Reminder
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/** What is ringing right now; observed by the full-screen [com.dharmadev.voicereminder.ui.ringing.AlarmActivity]. */
data class RingingAlarm(val reminderId: Long, val title: String, val scheduledFor: Instant, val snoozeMinutes: Int)

/**
 * Foreground service that owns a ringing alarm: notification with full-screen intent, sound (speech or ringtone
 * with fallbacks), vibration, audio focus, wake lock, and the timeout. One alarm rings at a time; a newer alarm
 * replaces an unanswered older one, which is recorded as missed.
 */
class AlarmService : Service() {

    private val scope = MainScope()
    private var current: Reminder? = null
    private var playback: PlaybackController? = null
    private var focus: AlarmAudioFocus? = null
    private var vibration: AlarmVibration? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var timeoutJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra(AlarmReceiver.EXTRA_REMINDER_ID, -1L) ?: -1L
        when (intent?.action) {
            ACTION_RING -> {
                // Must enter the foreground promptly after startForegroundService(), before any slow work.
                val ringingNow = current
                val ringingFor = ringingState.value?.scheduledFor
                val notification = if (ringingNow != null && ringingFor != null) {
                    AlarmNotifications.ringing(this, ringingNow, ringingFor)
                } else {
                    AlarmNotifications.starting(this)
                }
                if (!enterForeground(notification)) {
                    scope.launch { fallbackToNotification(id, intent.getLongExtra(AlarmReceiver.EXTRA_FIRE_AT, 0L)) }
                    return START_NOT_STICKY
                }
                acquireWakeLock()
                val fireAt = Instant.ofEpochMilli(intent.getLongExtra(AlarmReceiver.EXTRA_FIRE_AT, 0L))
                scope.launch { onRing(id, fireAt) }
            }
            ACTION_DISMISS -> scope.launch { answer(id, Answer.DISMISS) }
            ACTION_SNOOZE -> scope.launch { answer(id, Answer.SNOOZE) }
            else -> stopIfIdle()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopSound()
        ringingState.value = null
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun onRing(id: Long, fireAt: Instant) {
        val alarms = appContainer.reminderAlarms
        val fired = alarms.onFired(id, fireAt)
        val reminder = fired.reminder
        when (fired.action) {
            FireAction.IGNORE -> Log.i(TAG, "Ignoring stale alarm: id=$id")
            FireAction.MISSED -> reminder?.let { AlarmNotifications.showMissed(this, it) }
            FireAction.RING -> if (reminder != null) {
                current?.let { previous ->
                    Log.i(TAG, "New alarm replaces unanswered one: previous=${previous.id} new=$id")
                    stopSound()
                    announce(alarms.onUnanswered(previous.id))
                }
                startRinging(reminder, fireAt, appContainer.settingsRepository.current().speechRate)
                return
            }
        }
        stopIfIdle()
    }

    private fun startRinging(reminder: Reminder, fireAt: Instant, speechRate: Float) {
        current = reminder
        AlarmNotifications.cancelAutoSnoozed(this, reminder.id)
        ringingState.value = RingingAlarm(reminder.id, reminder.title, fireAt, reminder.snoozeDurationMinutes)
        // Same notification id: replaces the "starting" notification and fires the full-screen intent.
        enterForeground(AlarmNotifications.ringing(this, reminder, fireAt))

        focus = AlarmAudioFocus(this).also { it.acquire() }
        if (reminder.vibrate) vibration = AlarmVibration(this).also { it.start() }
        val spoken = getString(R.string.tts_reminder_prefix, reminder.title)
        val ringtone = reminder.ringtoneUri?.let(Uri::parse)
        playback = PlaybackController { kind ->
            when (kind) {
                SoundKind.SPEECH -> TtsAlarmSound(this, spoken, speechRate)
                SoundKind.RINGTONE -> RingtoneAlarmSound(this, ringtone)
                SoundKind.TONE -> ToneAlarmSound()
            }
        }.also { it.start(reminder.soundMode) }

        timeoutJob = scope.launch {
            delay(reminder.spokenAlarmDurationSeconds * 1_000L)
            Log.i(TAG, "Alarm timed out without an answer: id=${reminder.id}")
            answer(reminder.id, Answer.TIMEOUT)
        }
        Log.i(TAG, "Ringing: id=${reminder.id} mode=${reminder.soundMode} sound=${playback?.activeKind}")
    }

    private suspend fun answer(id: Long, answer: Answer) {
        if (current?.id == id) {
            stopSound()
            current = null
            ringingState.value = null
        }
        AlarmNotifications.cancelBackup(this, id)
        val alarms = appContainer.reminderAlarms
        when (answer) {
            Answer.DISMISS -> alarms.dismiss(id)
            Answer.SNOOZE -> alarms.snooze(id)
            Answer.TIMEOUT -> announce(alarms.onUnanswered(id))
        }
        Log.i(TAG, "Alarm answered: id=$id answer=$answer")
        stopIfIdle()
    }

    private fun announce(result: ReminderAlarms.Unanswered?) {
        when (result) {
            is ReminderAlarms.Unanswered.AutoSnoozed -> AlarmNotifications.showAutoSnoozed(this, result.reminder)
            is ReminderAlarms.Unanswered.Missed -> AlarmNotifications.showMissed(this, result.reminder)
            null -> Unit
        }
    }

    private fun stopSound() {
        timeoutJob?.cancel()
        timeoutJob = null
        playback?.stop()
        playback = null
        vibration?.stop()
        vibration = null
        focus?.release()
        focus = null
    }

    private fun stopIfIdle() {
        if (current != null) return
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        releaseWakeLock()
        stopSelf()
    }

    /**
     * Starts (or refreshes) the foreground notification. Prefers the `systemExempted` type, which Android grants to
     * apps holding exact-alarm access; falls back to `mediaPlayback`. Returns false if neither is allowed.
     */
    private fun enterForeground(notification: Notification): Boolean {
        val types = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> listOf(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> listOf(ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            else -> listOf(0)
        }
        for (type in types) {
            try {
                ServiceCompat.startForeground(this, AlarmNotifications.RINGING_NOTIFICATION_ID, notification, type)
                return true
            } catch (e: RuntimeException) {
                // SecurityException (type not permitted) or ForegroundServiceStartNotAllowedException.
                Log.w(TAG, "startForeground refused: type=$type", e)
            }
        }
        return false
    }

    private suspend fun fallbackToNotification(id: Long, fireAt: Long) {
        val fired = appContainer.reminderAlarms.onFired(id, Instant.ofEpochMilli(fireAt))
        if (fired.action == FireAction.RING) fired.reminder?.let { AlarmNotifications.showBackup(this, it) }
        stopIfIdle()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VoiceReminder:alarm")
            .apply { acquire(MAX_WAKE_LOCK_MILLIS) }
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private enum class Answer { DISMISS, SNOOZE, TIMEOUT }

    companion object {
        private const val TAG = "AlarmService"
        private const val ACTION_RING = "com.dharmadev.voicereminder.action.RING"
        private const val ACTION_DISMISS = "com.dharmadev.voicereminder.action.DISMISS"
        private const val ACTION_SNOOZE = "com.dharmadev.voicereminder.action.SNOOZE"

        /** Upper bound only; released as soon as the alarm is answered or times out. */
        private const val MAX_WAKE_LOCK_MILLIS = 31 * 60 * 1_000L

        private val ringingState = MutableStateFlow<RingingAlarm?>(null)
        val ringing: StateFlow<RingingAlarm?> = ringingState.asStateFlow()

        fun ring(context: Context, reminderId: Long, fireAtMillis: Long) {
            val intent = Intent(context, AlarmService::class.java)
                .setAction(ACTION_RING)
                .putExtra(AlarmReceiver.EXTRA_REMINDER_ID, reminderId)
                .putExtra(AlarmReceiver.EXTRA_FIRE_AT, fireAtMillis)
            ContextCompat.startForegroundService(context, intent)
        }

        fun dismiss(context: Context, reminderId: Long) = context.startService(answerIntent(context, ACTION_DISMISS, reminderId))

        fun snooze(context: Context, reminderId: Long) = context.startService(answerIntent(context, ACTION_SNOOZE, reminderId))

        fun dismissIntent(context: Context, reminderId: Long): PendingIntent = answerPendingIntent(context, ACTION_DISMISS, reminderId)

        fun snoozeIntent(context: Context, reminderId: Long): PendingIntent = answerPendingIntent(context, ACTION_SNOOZE, reminderId)

        private fun answerIntent(context: Context, action: String, reminderId: Long) =
            Intent(context, AlarmService::class.java)
                .setAction(action)
                .setData(AlarmScheduler.reminderUri(reminderId))
                .putExtra(AlarmReceiver.EXTRA_REMINDER_ID, reminderId)

        private fun answerPendingIntent(context: Context, action: String, reminderId: Long): PendingIntent =
            PendingIntent.getService(
                context,
                0,
                answerIntent(context, action, reminderId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
