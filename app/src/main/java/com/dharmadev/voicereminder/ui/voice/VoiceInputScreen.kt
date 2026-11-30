package com.dharmadev.voicereminder.ui.voice

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.alarm.AlarmReadiness
import com.dharmadev.voicereminder.speech.SpeechError

/**
 * One big microphone. Listening starts only when the user taps it (never automatically, e.g. from the widget),
 * stops on its own after one sentence or a timeout, and can be cancelled at any time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceInputScreen(
    onClose: () -> Unit,
    onRecognised: () -> Unit,
    viewModel: VoiceViewModel = viewModel(factory = VoiceViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current

    LaunchedEffect(viewModel) { viewModel.openReview.collect { onRecognised() } }
    // Leaving the screen always releases the microphone.
    DisposableEffect(Unit) { onDispose { viewModel.cancel() } }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.start() else viewModel.onPermissionDenied()
    }
    val onMicTap: () -> Unit = {
        when {
            state is VoiceUiState.Listening -> viewModel.cancel()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> viewModel.start()
            else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    // After a permanent denial the system shows no dialog, so offer the app's settings page instead.
    val permanentlyDenied = state is VoiceUiState.Failed &&
        (state as VoiceUiState.Failed).error == SpeechError.PERMISSION &&
        activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.voice_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_cancel))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                statusText(state),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(32.dp))
            MicButton(state = state, onClick = onMicTap)
            Spacer(Modifier.height(32.dp))

            val transcript = when (val s = state) {
                is VoiceUiState.Listening -> s.partial
                is VoiceUiState.Processing -> s.transcript
                is VoiceUiState.Failed -> s.transcript
                VoiceUiState.Idle -> ""
            }
            Box(Modifier.fillMaxWidth().heightIn(min = 72.dp), contentAlignment = Alignment.Center) {
                if (transcript.isNotBlank()) {
                    Text(
                        "“$transcript”",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                } else if (state is VoiceUiState.Idle) {
                    Text(
                        stringResource(R.string.voice_example),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (permanentlyDenied) {
                TextButton(onClick = { context.startActivity(AlarmReadiness.appDetails(context)) }) {
                    Text(stringResource(R.string.action_open_settings))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.voice_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MicButton(state: VoiceUiState, onClick: () -> Unit) {
    val listening = state as? VoiceUiState.Listening
    val pulse by animateFloatAsState(
        targetValue = if (listening != null) 1f + 0.35f * listening.level else 1f,
        label = "micPulse",
    )
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(200.dp)) {
        if (listening != null) {
            Box(
                Modifier
                    .size(150.dp)
                    .scale(pulse)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), CircleShape),
            )
        }
        FilledIconButton(
            onClick = onClick,
            enabled = state !is VoiceUiState.Processing,
            modifier = Modifier.size(140.dp),
            colors = IconButtonDefaults.filledIconButtonColors(),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mic),
                contentDescription = stringResource(
                    if (listening != null) R.string.voice_stop_listening else R.string.voice_start_listening,
                ),
                modifier = Modifier.size(64.dp),
            )
        }
    }
}

@Composable
private fun statusText(state: VoiceUiState): String = when (state) {
    VoiceUiState.Idle -> stringResource(R.string.voice_tap_to_speak)
    is VoiceUiState.Listening -> stringResource(if (state.ready) R.string.voice_listening else R.string.voice_starting)
    is VoiceUiState.Processing -> stringResource(R.string.voice_processing)
    is VoiceUiState.Failed -> stringResource(
        when (state.error) {
            SpeechError.NO_SPEECH -> R.string.voice_error_no_speech
            SpeechError.NETWORK -> R.string.voice_error_network
            SpeechError.BUSY -> R.string.voice_error_busy
            SpeechError.PERMISSION -> R.string.voice_error_permission
            SpeechError.LANGUAGE -> R.string.voice_error_language
            SpeechError.UNAVAILABLE -> R.string.voice_error_unavailable
            SpeechError.AUDIO, SpeechError.OTHER -> R.string.voice_error_other
        },
    )
}
