package com.dharmadev.voicereminder.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.alarm.AlarmReadiness
import com.dharmadev.voicereminder.data.settings.AppSettings

@Composable
internal fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

/** Speech rate, a link to the system voice settings, and a preview of how the spoken alarm sounds. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SpeechSection(rate: Float, onRateChange: (Float) -> Unit) {
    val context = LocalContext.current
    val preview = rememberPreviewSpeaker()
    val sample = stringResource(R.string.tts_reminder_prefix, stringResource(R.string.settings_voice_sample_title))
    val labels = listOf(
        stringResource(R.string.settings_rate_slower),
        stringResource(R.string.settings_rate_normal),
        stringResource(R.string.settings_rate_faster),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(stringResource(R.string.settings_section_voice))
        Text(stringResource(R.string.settings_speech_rate), style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            AppSettings.SPEECH_RATE_CHOICES.forEachIndexed { index, choice ->
                SegmentedButton(
                    selected = choice == rate,
                    onClick = { onRateChange(choice) },
                    shape = SegmentedButtonDefaults.itemShape(index, AppSettings.SPEECH_RATE_CHOICES.size),
                ) { Text(labels[index]) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { preview(sample, rate) }) {
                Text(stringResource(R.string.settings_voice_preview))
            }
            TextButton(onClick = { context.startActivitySafely(AlarmReadiness.ttsSettings()) }) {
                Text(stringResource(R.string.settings_voice_system))
            }
        }
    }
}

/** A short-lived TTS engine for the preview button, released when the screen closes. Uses the media volume. */
@Composable
private fun rememberPreviewSpeaker(): (String, Float) -> Unit {
    val context = LocalContext.current
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        var created: TextToSpeech? = null
        created = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) engine = created
        }
        onDispose {
            created.stop()
            created.shutdown()
            engine = null
        }
    }
    return { text, rate ->
        engine?.let {
            it.setSpeechRate(rate)
            it.speak(text, TextToSpeech.QUEUE_FLUSH, null, "preview")
        }
    }
}

/**
 * Everything that decides whether a reminder will actually ring, each with a way to fix it. Re-checked whenever the
 * screen comes back from the system settings.
 */
@Composable
internal fun ReliabilitySection() {
    val context = LocalContext.current
    var readiness by remember { mutableStateOf(AlarmReadiness.check(context)) }
    LifecycleResumeEffect(Unit) {
        readiness = AlarmReadiness.check(context)
        onPauseOrDispose { }
    }
    val appDetails = { context.startActivitySafely(AlarmReadiness.appDetails(context)) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.settings_section_reliability))
        StatusRow(
            title = stringResource(R.string.reliability_notifications),
            ok = readiness.notificationsAllowed,
            onFix = { context.startActivitySafely(AlarmReadiness.notificationSettings(context)) },
        )
        StatusRow(
            title = stringResource(R.string.reliability_exact),
            ok = readiness.exactAlarmsAllowed,
            onFix = { context.startActivitySafely(AlarmReadiness.exactAlarmSettings(context)) },
        )
        StatusRow(
            title = stringResource(R.string.reliability_full_screen),
            ok = readiness.fullScreenAllowed,
            onFix = { context.startActivitySafely(AlarmReadiness.fullScreenSettings(context)) },
        )
        StatusRow(
            title = stringResource(R.string.reliability_volume),
            ok = !readiness.alarmVolumeMuted,
            onFix = { context.startActivitySafely(AlarmReadiness.soundSettings()) },
        )
        StatusRow(
            title = stringResource(R.string.reliability_battery),
            ok = !readiness.backgroundRestricted,
            advisory = readiness.batteryOptimized,
            onFix = appDetails,
        )
        StatusRow(
            title = stringResource(R.string.reliability_microphone),
            ok = readiness.microphoneAllowed,
            advisory = false,
            onFix = appDetails,
            notOkIsWarning = false,
        )
        BatteryGuidance()
    }
}

/**
 * @param advisory OK, but could be better (e.g. battery optimisation on): shown with an info icon and a button.
 * @param notOkIsWarning false for things that only affect convenience (microphone), not whether alarms ring.
 */
@Composable
private fun StatusRow(
    title: String,
    ok: Boolean,
    onFix: () -> Unit,
    advisory: Boolean = false,
    notOkIsWarning: Boolean = true,
) {
    val (icon: ImageVector, tint, status) = when {
        !ok && notOkIsWarning -> Triple(Icons.Filled.Warning, MaterialTheme.colorScheme.error, R.string.reliability_status_fix)
        !ok -> Triple(Icons.Filled.Info, MaterialTheme.colorScheme.onSurfaceVariant, R.string.reliability_status_off)
        advisory -> Triple(Icons.Filled.Info, MaterialTheme.colorScheme.tertiary, R.string.reliability_status_optimized)
        else -> Triple(Icons.Filled.CheckCircle, MaterialTheme.colorScheme.primary, R.string.reliability_status_ok)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(status),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!ok || advisory) {
            TextButton(onClick = onFix) { Text(stringResource(R.string.action_open_settings)) }
        }
    }
}

@Composable
private fun BatteryGuidance() {
    Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.battery_guidance_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(
                    if (AlarmReadiness.isSamsung) R.string.battery_guidance_samsung else R.string.battery_guidance_generic,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.battery_guidance_force_stop),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Some settings screens do not exist on every phone; fall back to the app's own info page. */
private fun Context.startActivitySafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        startActivity(AlarmReadiness.appDetails(this))
    }
}
