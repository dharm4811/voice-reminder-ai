package com.dharmadev.voicereminder.ui.settings

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.data.settings.AppSettings
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.ui.common.SoundModeChoice

/**
 * Defaults copied into each new reminder, plus a test alarm. TTS voice/rate and the battery/reliability guidance
 * come in the reliability phase.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val testTitle = stringResource(R.string.test_alarm_title)
    val testScheduled = stringResource(R.string.settings_test_alarm_scheduled)
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val picked = result.data?.let {
            IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
        } ?: return@rememberLauncherForActivityResult
        // Store "system default" as null so it keeps following the device's alarm sound.
        viewModel.setDefaultRingtone(picked.takeIf { it != Settings.System.DEFAULT_ALARM_ALERT_URI }?.toString())
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        val current = settings
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SoundModeChoice(
                label = stringResource(R.string.settings_default_sound),
                selected = current.defaultSoundMode,
                onSelect = viewModel::setDefaultSoundMode,
            )
            val ringtoneTitle = rememberRingtoneTitle(current.defaultRingtoneUri)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        ringtonePicker.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                    current.defaultRingtoneUri?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
                                ),
                        )
                    }
                    .padding(vertical = 8.dp),
            ) {
                Column {
                    Text(stringResource(R.string.settings_ringtone), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        ringtoneTitle ?: stringResource(R.string.settings_ringtone_default),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider()
            MinutesChoice(
                label = stringResource(R.string.settings_snooze),
                choices = AppSettings.SNOOZE_CHOICES_MINUTES,
                selected = current.snoozeDurationMinutes,
                onSelect = viewModel::setSnoozeMinutes,
            )
            MinutesChoice(
                label = stringResource(R.string.settings_spoken_duration),
                choices = AppSettings.ALARM_DURATION_CHOICES_MINUTES,
                selected = current.spokenAlarmDurationSeconds / 60,
                onSelect = viewModel::setAlarmDurationMinutes,
            )
            Text(
                stringResource(
                    R.string.settings_unanswered_hint,
                    current.spokenAlarmDurationSeconds / 60,
                    current.snoozeDurationMinutes,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider()
            SwitchRow(
                label = stringResource(R.string.settings_vibrate),
                checked = current.vibrate,
                onCheckedChange = viewModel::setVibrate,
            )
            HorizontalDivider()
            SpeechSection(rate = current.speechRate, onRateChange = viewModel::setSpeechRate)
            HorizontalDivider()
            ReliabilitySection()
            HorizontalDivider()
            Text(
                stringResource(R.string.settings_test_alarm_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    viewModel.scheduleTestAlarm(testTitle)
                    scope.launch { snackbar.showSnackbar(testScheduled) }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.settings_test_alarm)) }
        }
    }
}

/** Human-readable name of a stored ringtone, or null for the system default or an unreadable sound. */
@Composable
private fun rememberRingtoneTitle(uri: String?): String? {
    val context = LocalContext.current
    return remember(uri) {
        uri?.let { runCatching { RingtoneManager.getRingtone(context, it.toUri())?.getTitle(context) }.getOrNull() }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MinutesChoice(label: String, choices: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            choices.forEachIndexed { index, minutes ->
                SegmentedButton(
                    selected = minutes == selected,
                    onClick = { onSelect(minutes) },
                    shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                ) {
                    Text(stringResource(R.string.minutes_value, minutes))
                }
            }
        }
    }
}
