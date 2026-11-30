package com.dharmadev.voicereminder.ui.ringing

import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.alarm.AlarmService
import com.dharmadev.voicereminder.alarm.RingingAlarm
import com.dharmadev.voicereminder.ui.theme.VoiceReminderTheme
import com.dharmadev.voicereminder.util.ReminderTimeFormatter
import kotlinx.coroutines.delay
import java.time.ZoneId

/**
 * Full-screen alarm, shown over the lock screen via the notification's full-screen intent. It only displays what
 * [AlarmService] is ringing and forwards Dismiss / Snooze; it closes itself when the alarm stops for any reason.
 */
class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
        setContent {
            VoiceReminderTheme {
                val alarm by AlarmService.ringing.collectAsStateWithLifecycle()
                var seenAlarm by remember { mutableStateOf(false) }
                LaunchedEffect(alarm) {
                    if (alarm != null) {
                        seenAlarm = true
                        return@LaunchedEffect
                    }
                    // Close once the alarm ends. When first opened, the service may publish the alarm a moment
                    // later, so wait briefly before deciding this is a stale notification (restarted if it arrives).
                    if (!seenAlarm) delay(STARTUP_GRACE_MILLIS)
                    finish()
                }
                alarm?.let { ringing ->
                    AlarmScreen(
                        alarm = ringing,
                        onDismiss = { AlarmService.dismiss(this, ringing.reminderId) },
                        onSnooze = { AlarmService.snooze(this, ringing.reminderId) },
                    )
                }
            }
        }
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private companion object {
        const val STARTUP_GRACE_MILLIS = 3_000L
    }
}

@Composable
private fun AlarmScreen(alarm: RingingAlarm, onDismiss: () -> Unit, onSnooze: () -> Unit) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val time = ReminderTimeFormatter.formatTime(
        alarm.scheduledFor.atZone(ZoneId.systemDefault()).toLocalTime(),
        DateFormat.is24HourFormat(context),
        locale,
    )
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mic),
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                time,
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                alarm.title,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(48.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text(stringResource(R.string.action_dismiss), style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text(
                    stringResource(R.string.action_snooze_minutes, alarm.snoozeMinutes),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
    }
}
