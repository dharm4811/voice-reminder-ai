package com.dharmadev.voicereminder.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.domain.SoundMode

/** "When it rings": tone or voice. Radio buttons, so exactly one is always chosen and both options are visible. */
@Composable
fun SoundModeChoice(
    label: String,
    selected: SoundMode,
    onSelect: (SoundMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.selectableGroup()) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        SoundOption(
            title = stringResource(R.string.sound_option_tone),
            hint = stringResource(R.string.sound_option_tone_hint),
            selected = selected == SoundMode.DEFAULT_RINGTONE,
            onClick = { onSelect(SoundMode.DEFAULT_RINGTONE) },
        )
        SoundOption(
            title = stringResource(R.string.sound_option_voice),
            hint = stringResource(R.string.sound_option_voice_hint),
            selected = selected == SoundMode.SPEAK_TITLE,
            onClick = { onSelect(SoundMode.SPEAK_TITLE) },
        )
    }
}

@Composable
private fun SoundOption(title: String, hint: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
