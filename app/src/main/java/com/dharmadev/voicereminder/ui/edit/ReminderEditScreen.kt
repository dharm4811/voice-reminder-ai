package com.dharmadev.voicereminder.ui.edit

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dharmadev.voicereminder.R
import com.dharmadev.voicereminder.domain.SoundMode
import com.dharmadev.voicereminder.parse.TimeChoice
import com.dharmadev.voicereminder.parse.TimeQuestion
import com.dharmadev.voicereminder.util.ReminderTimeFormatter
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

private const val MILLIS_PER_DAY = 86_400_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderEditScreen(
    onDone: () -> Unit,
    onRetryVoice: () -> Unit = {},
    viewModel: ReminderEditViewModel = viewModel(factory = ReminderEditViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.finished) { if (state.finished) onDone() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            when {
                                state.transcript != null -> R.string.review_title
                                state.isNew -> R.string.edit_title_new
                                else -> R.string.edit_title_existing
                            },
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        if (state.loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        EditForm(
            state = state,
            onTitleChange = viewModel::onTitleChange,
            onDateChange = viewModel::onDateChange,
            onTimeChange = viewModel::onTimeChange,
            onSpeakTitleChange = viewModel::onSpeakTitleChange,
            onChoice = viewModel::onChoice,
            onRetryVoice = onRetryVoice,
            onSave = viewModel::save,
            modifier = Modifier.padding(padding),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditForm(
    state: ReminderEditUiState,
    onTitleChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    onSpeakTitleChange: (Boolean) -> Unit,
    onChoice: (TimeChoice) -> Unit,
    onRetryVoice: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }
    val today = remember { LocalDate.now() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        state.transcript?.let { transcript ->
            TranscriptCard(transcript = transcript, onRetry = onRetryVoice)
        }
        OutlinedTextField(
            value = state.title,
            onValueChange = onTitleChange,
            label = { Text(stringResource(R.string.field_reminder)) },
            isError = state.error == EditError.BLANK_TITLE,
            supportingText = if (state.error == EditError.BLANK_TITLE) {
                { Text(stringResource(R.string.error_title_blank)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        if (state.question != TimeQuestion.None) {
            TimeQuestionCard(
                question = state.question,
                choices = state.choices,
                today = today,
                is24Hour = is24Hour,
                onChoice = onChoice,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LabeledButton(
                label = stringResource(R.string.field_date),
                value = ReminderTimeFormatter.formatDate(
                    state.date, today, locale,
                    stringResource(R.string.label_today), stringResource(R.string.label_tomorrow),
                ),
                onClick = { showDatePicker = true },
                modifier = Modifier.weight(1f),
            )
            LabeledButton(
                label = stringResource(R.string.field_time),
                value = state.time?.let { ReminderTimeFormatter.formatTime(it, is24Hour, locale) }
                    ?: stringResource(R.string.field_time_choose),
                onClick = { showTimePicker = true },
                modifier = Modifier.weight(1f),
            )
        }
        if (state.error == EditError.NOT_IN_FUTURE || state.error == EditError.TIME_NOT_CHOSEN) {
            Text(
                stringResource(
                    if (state.error == EditError.NOT_IN_FUTURE) R.string.error_time_past else R.string.error_time_missing,
                ),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        val speak = state.soundMode == SoundMode.SPEAK_TITLE
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.field_speak_title), style = MaterialTheme.typography.bodyLarge)
                Text(
                    stringResource(if (speak) R.string.field_speak_title_on_hint else R.string.field_speak_title_off_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = speak, onCheckedChange = onSpeakTitleChange)
        }

        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_save))
        }
    }

    if (showDatePicker) {
        val todayUtcMillis = today.toEpochDay() * MILLIS_PER_DAY
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.date.toEpochDay() * MILLIS_PER_DAY,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtcMillis
                override fun isSelectableYear(year: Int) = year >= today.year
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        onDateChange(LocalDate.ofEpochDay(Math.floorDiv(it, MILLIS_PER_DAY)))
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }

    if (showTimePicker) {
        val initial = state.time ?: LocalTime.now().withMinute(0).plusHours(1)
        val pickerState = rememberTimePickerState(
            initialHour = initial.hour,
            initialMinute = initial.minute,
            is24Hour = is24Hour,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(onClick = {
                    onTimeChange(LocalTime.of(pickerState.hour, pickerState.minute))
                    showTimePicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun TranscriptCard(transcript: String, onRetry: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp)) {
            Text(
                stringResource(R.string.review_you_said),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("“$transcript”", style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.review_try_again))
            }
        }
    }
}

/** Asks the one thing the parser could not decide, with one-tap answers where it has candidates. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeQuestionCard(
    question: TimeQuestion,
    choices: List<TimeChoice>,
    today: LocalDate,
    is24Hour: Boolean,
    onChoice: (TimeChoice) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val todayLabel = stringResource(R.string.label_today)
    val tomorrowLabel = stringResource(R.string.label_tomorrow)
    fun describe(at: ZonedDateTime) =
        ReminderTimeFormatter.formatWhen(at, today, is24Hour, locale, todayLabel, tomorrowLabel)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                when (question) {
                    TimeQuestion.MissingTime -> stringResource(R.string.review_q_missing_time)
                    TimeQuestion.AmOrPm -> stringResource(R.string.review_q_am_pm)
                    is TimeQuestion.InPast -> stringResource(R.string.review_q_in_past, describe(question.requested))
                    TimeQuestion.Several -> stringResource(R.string.review_q_several)
                    TimeQuestion.None -> ""
                },
                style = MaterialTheme.typography.bodyLarge,
            )
            if (choices.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { choice ->
                        AssistChip(onClick = { onChoice(choice) }, label = { Text(describe(choice.at)) })
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledButton(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Text(value)
        }
    }
}
