package com.dharmadev.voicereminder.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

/** Whether the system currently lets this app deliver a dependable alarm, and where to fix it if not. */
data class AlarmReadiness(
    val notificationsAllowed: Boolean,
    val exactAlarmsAllowed: Boolean,
    val fullScreenAllowed: Boolean,
    /** "Restricted" battery mode / background restriction: alarms may not be delivered at all. */
    val backgroundRestricted: Boolean,
    /** Not exempt from battery optimisation. Usually fine for alarm-clock alarms; shown as advice, not an error. */
    val batteryOptimized: Boolean,
    /** Alarm volume is at zero, so the alarm would be silent. */
    val alarmVolumeMuted: Boolean,
    val microphoneAllowed: Boolean,
) {
    /** Problems that can stop a reminder from ringing; shown prominently on the main screen. */
    val allGood: Boolean
        get() = notificationsAllowed && exactAlarmsAllowed && fullScreenAllowed && !backgroundRestricted &&
            !alarmVolumeMuted

    companion object {
        fun check(context: Context): AlarmReadiness {
            val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
            val fullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
            val audio = context.getSystemService(AudioManager::class.java)
            return AlarmReadiness(
                notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled(),
                exactAlarmsAllowed = exact,
                fullScreenAllowed = fullScreen,
                backgroundRestricted = isBackgroundRestricted(context),
                batteryOptimized = !context.getSystemService(PowerManager::class.java)
                    .isIgnoringBatteryOptimizations(context.packageName),
                alarmVolumeMuted = audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0,
                microphoneAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED,
            )
        }

        /**
         * Android's "Restricted" background mode, or the system's most restrictive standby bucket. Samsung's
         * "Deep sleeping apps" is expected to surface here too (to be confirmed on a device).
         */
        // STANDBY_BUCKET_RESTRICTED (API 30) is a compile-time constant; on API 28-29 no bucket reaches it.
        @SuppressLint("InlinedApi")
        private fun isBackgroundRestricted(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
            val restricted = context.getSystemService(ActivityManager::class.java).isBackgroundRestricted
            val bucket = context.getSystemService(UsageStatsManager::class.java).appStandbyBucket
            return restricted || bucket >= UsageStatsManager.STANDBY_BUCKET_RESTRICTED
        }

        private fun packageUri(context: Context) = "package:${context.packageName}".toUri()

        fun notificationSettings(context: Context): Intent =
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

        fun exactAlarmSettings(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context))
            } else {
                appDetails(context)
            }

        fun fullScreenSettings(context: Context): Intent =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context))
            } else {
                appDetails(context)
            }

        /** App info page; on Samsung, battery mode ("Unrestricted") is set under App info → Battery. */
        fun appDetails(context: Context): Intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

        /** System sound settings, to raise the alarm volume. */
        fun soundSettings(): Intent = Intent(Settings.ACTION_SOUND_SETTINGS)

        /** The text-to-speech engine settings (engine, language, voice), where the device offers them. */
        fun ttsSettings(): Intent = Intent("com.android.settings.TTS_SETTINGS")

        val isSamsung: Boolean get() = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
    }
}
