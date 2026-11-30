package com.dharmadev.voicereminder.ui.list

import android.Manifest
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Warning
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.dharmadev.voicereminder.alarm.AlarmReadiness
import com.dharmadev.voicereminder.domain.ReminderStatus
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.util.ReminderTimeFormatter
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderListScreen(
    onSpeak: () -> Unit,
    onAddReminder: () -> Unit,
    onOpenReminder: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: ReminderListViewModel = viewModel(factory = ReminderListViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<Reminder?>(null) }
    val context = LocalContext.current
    var readiness by remember { mutableStateOf(AlarmReadiness.check(context)) }
    LifecycleResumeEffect(Unit) {
        readiness = AlarmReadiness.check(context)
        viewModel.onResume()
        onPauseOrDispose { }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        readiness = AlarmReadiness.check(context)
        // Already denied permanently: the system shows no dialog, so send the user to Settings instead.
        if (!granted) context.startActivity(AlarmReadiness.notificationSettings(context))
    }
    val readinessBanner: @Composable () -> Unit = {
        if (!readiness.allGood) {
            ReadinessCard(
                readiness = readiness,
                onAllowNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(AlarmReadiness.notificationSettings(context))
                    }
                },
                onAllowExact = { context.startActivity(AlarmReadiness.exactAlarmSettings(context)) },
                onAllowFullScreen = { context.startActivity(AlarmReadiness.fullScreenSettings(context)) },
                onFixBattery = { context.startActivity(AlarmReadiness.appDetails(context)) },
                onFixVolume = { context.startActivity(AlarmReadiness.soundSettings()) },
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.list_title)) },
                actions = {
                    IconButton(onClick = onAddReminder) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_add_manually))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.action_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onSpeak,
                icon = { Icon(painterResource(R.drawable.ic_mic), contentDescription = null) },
                text = { Text(stringResource(R.string.action_speak_reminder)) },
            )
        },
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.reminders.isEmpty() -> Column(Modifier.padding(padding)) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { readinessBanner() }
                EmptyState()
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                // Bottom padding keeps the last card clear of the FAB.
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "readiness") { readinessBanner() }
                items(state.reminders, key = { it.id }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        now = state.now,
                        zone = state.zone,
                        onClick = { onOpenReminder(reminder.id) },
                        onToggle = { enabled ->
                            // Re-enabling a reminder whose time has passed must not silently schedule anything:
                            // send the user to pick a new time instead.
                            if (enabled && !reminder.nextFireAt.isAfter(state.now)) {
                                onOpenReminder(reminder.id)
                            } else {
                                viewModel.setEnabled(reminder.id, enabled)
                            }
                        },
                        onDelete = { pendingDelete = reminder },
                    )
                }
            }
        }
    }

    pendingDelete?.let { reminder ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_confirm_title)) },
            text = { Text(stringResource(R.string.delete_confirm_body, reminder.title)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(reminder.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun ReadinessCard(
    readiness: AlarmReadiness,
    onAllowNotifications: () -> Unit,
    onAllowExact: () -> Unit,
    onAllowFullScreen: () -> Unit,
    onFixBattery: () -> Unit,
    onFixVolume: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.readiness_title), style = MaterialTheme.typography.titleSmall)
            }
            if (!readiness.notificationsAllowed) {
                ReadinessRow(stringResource(R.string.readiness_notifications), onAllowNotifications)
            }
            if (!readiness.exactAlarmsAllowed) {
                ReadinessRow(stringResource(R.string.readiness_exact), onAllowExact)
            }
            if (!readiness.fullScreenAllowed) {
                ReadinessRow(stringResource(R.string.readiness_full_screen), onAllowFullScreen)
            }
            if (readiness.backgroundRestricted) {
                ReadinessRow(stringResource(R.string.readiness_background_restricted), onFixBattery, stringResource(R.string.action_fix))
            }
            if (readiness.alarmVolumeMuted) {
                ReadinessRow(stringResource(R.string.readiness_volume_muted), onFixVolume, stringResource(R.string.action_fix))
            }
        }
    }
}

@Composable
private fun ReadinessRow(text: String, onAllow: () -> Unit, actionLabel: String = stringResource(R.string.action_allow)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onAllow) { Text(actionLabel) }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_mic),
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.padding(8.dp))
        Text(stringResource(R.string.list_empty_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.padding(4.dp))
        Text(
            stringResource(R.string.list_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ReminderCard(
    reminder: Reminder,
    now: Instant,
    zone: ZoneId,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val upcoming = reminder.isUpcoming(now)
    val isPast = !reminder.nextFireAt.isAfter(now)
    val whenText = ReminderTimeFormatter.formatWhen(
        at = reminder.nextFireAt.atZone(zone),
        today = now.atZone(zone).toLocalDate(),
        is24Hour = DateFormat.is24HourFormat(context),
        locale = locale,
        todayLabel = stringResource(R.string.label_today),
        tomorrowLabel = stringResource(R.string.label_tomorrow),
    )
    val spoken = reminder.soundMode == SoundMode.SPEAK_TITLE
    val soundLabel = stringResource(if (spoken) R.string.sound_mode_spoken else R.string.sound_mode_ringtone)

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(),
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).alpha(if (upcoming) 1f else 0.6f)) {
                Text(
                    reminder.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val status = when (reminder.status) {
                    ReminderStatus.RINGING -> stringResource(R.string.status_ringing)
                    ReminderStatus.DONE -> stringResource(R.string.status_done)
                    ReminderStatus.MISSED -> stringResource(R.string.status_missed)
                    ReminderStatus.SNOOZED -> reminder.snoozedUntil?.let {
                        stringResource(
                            R.string.status_snoozed,
                            ReminderTimeFormatter.formatTime(
                                it.atZone(zone).toLocalTime(),
                                DateFormat.is24HourFormat(context),
                                locale,
                            ),
                        )
                    }
                    ReminderStatus.SCHEDULED -> if (isPast) stringResource(R.string.status_past) else null
                }
                // While snoozed, the line already shows the snooze time; show the original time instead.
                val shownWhen = if (reminder.status == ReminderStatus.SNOOZED) {
                    ReminderTimeFormatter.formatWhen(
                        reminder.triggerAt.atZone(zone),
                        now.atZone(zone).toLocalDate(),
                        DateFormat.is24HourFormat(context),
                        locale,
                        stringResource(R.string.label_today),
                        stringResource(R.string.label_tomorrow),
                    )
                } else {
                    whenText
                }
                Text(
                    if (status != null) "$shownWhen · $status" else shownWhen,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.padding(top = 4.dp).semantics { contentDescription = soundLabel },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (spoken) {
                        Icon(painterResource(R.drawable.ic_mic), contentDescription = null, Modifier.size(16.dp))
                    } else {
                        Icon(Icons.Filled.Notifications, contentDescription = null, Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(soundLabel, style = MaterialTheme.typography.labelMedium)
                }
            }
            val toggleDescription = stringResource(R.string.reminder_enabled_toggle, reminder.title)
            Switch(
                checked = reminder.enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.semantics { contentDescription = toggleDescription },
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        }
    }
}
