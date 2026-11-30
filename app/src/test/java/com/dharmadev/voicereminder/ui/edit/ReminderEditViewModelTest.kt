package com.dharmadev.voicereminder.ui.edit

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dharmadev.voicereminder.alarm.AlarmArming
import com.dharmadev.voicereminder.alarm.ReminderAlarms
import com.dharmadev.voicereminder.data.ReminderRepository
import com.dharmadev.voicereminder.data.db.AppDatabase
import com.dharmadev.voicereminder.data.settings.SettingsRepository
import com.dharmadev.voicereminder.domain.Reminder
import com.dharmadev.voicereminder.domain.TimeAnchor
import com.dharmadev.voicereminder.parse.ReminderParser
import com.dharmadev.voicereminder.parse.TimeQuestion
import com.dharmadev.voicereminder.parse.toPrefill
import com.dharmadev.voicereminder.speech.VoiceDraftStore
import com.dharmadev.voicereminder.testutil.FakeTimeSource
import com.dharmadev.voicereminder.testutil.KOLKATA
import com.dharmadev.voicereminder.ui.nav.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime
import java.time.ZonedDateTime

private class InMemoryPreferences : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    override val data: StateFlow<Preferences> = state
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        transform(state.value).also { state.value = it }
}

private class NoopArming : AlarmArming {
    override fun canScheduleExact() = true
    override fun schedule(reminder: Reminder) = Unit
    override fun cancel(reminderId: Long) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ReminderEditViewModelTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: ReminderRepository
    private lateinit var drafts: VoiceDraftStore
    private lateinit var vm: ReminderEditViewModel

    // 10:00:42 IST on Monday 30 November 2026.
    private val now = ZonedDateTime.of(2026, 11, 30, 10, 0, 42, 0, KOLKATA)
    private val time = FakeTimeSource(now.toInstant(), KOLKATA)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()
        repository = ReminderRepository(db.reminderDao(), time)
        drafts = VoiceDraftStore()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun openReview(sentence: String) {
        drafts.put(ReminderParser().parse(sentence, now).toPrefill(now.toLocalDate()))
        vm = ReminderEditViewModel(
            SavedStateHandle(mapOf(Routes.ARG_FROM_VOICE to true)),
            repository,
            ReminderAlarms(repository, NoopArming(), time),
            SettingsRepository(InMemoryPreferences()),
            drafts,
            time,
        )
    }

    private fun saved(): List<Reminder> = runBlocking { repository.getAll() }

    @Test
    fun `clear sentence is pre-filled and saves as spoken`() {
        openReview("Remind me at 8 PM to take my protein shake")
        assertEquals("Remind me at 8 PM to take my protein shake", vm.uiState.value.transcript)

        vm.save()

        val r = saved().single()
        assertEquals("Take my protein shake", r.title)
        assertEquals(ZonedDateTime.of(2026, 11, 30, 20, 0, 0, 0, KOLKATA).toInstant(), r.triggerAt)
        assertTrue(vm.uiState.value.finished)
    }

    @Test
    fun `ambiguous time cannot be saved until AM or PM is chosen`() {
        openReview("remind me at 7 to go for a walk")
        assertEquals(TimeQuestion.AmOrPm, vm.uiState.value.question)

        vm.save()
        assertEquals(EditError.TIME_NOT_CHOSEN, vm.uiState.value.error)
        assertTrue(saved().isEmpty())

        vm.onChoice(vm.uiState.value.choices[1]) // 7 PM today
        vm.save()

        assertEquals(ZonedDateTime.of(2026, 11, 30, 19, 0, 0, 0, KOLKATA).toInstant(), saved().single().triggerAt)
    }

    @Test
    fun `missing time blocks saving until the user picks one`() {
        openReview("remind me to take my medicine")
        assertNull(vm.uiState.value.time)

        vm.save()
        assertEquals(EditError.TIME_NOT_CHOSEN, vm.uiState.value.error)

        vm.onTimeChange(LocalTime.of(21, 0))
        vm.save()
        assertEquals(1, saved().size)
    }

    @Test
    fun `relative reminder keeps its exact moment and fixed anchor`() {
        openReview("In 30 minutes, remind me to switch off the washing machine")
        vm.save()

        val r = saved().single()
        assertEquals(now.plusMinutes(30).toInstant(), r.triggerAt)
        assertEquals(TimeAnchor.FIXED_INSTANT, r.timeAnchor)
    }

    @Test
    fun `editing a relative time turns it into a normal clock time`() {
        openReview("In 30 minutes, remind me to switch off the washing machine")
        vm.onTimeChange(LocalTime.of(11, 0))
        vm.save()

        val r = saved().single()
        assertEquals(ZonedDateTime.of(2026, 11, 30, 11, 0, 0, 0, KOLKATA).toInstant(), r.triggerAt)
        assertEquals(TimeAnchor.WALL_CLOCK, r.timeAnchor)
    }

    @Test
    fun `missing title is reported, nothing saved`() {
        openReview("remind me at 8 pm")
        vm.save()
        assertEquals(EditError.BLANK_TITLE, vm.uiState.value.error)
        assertFalse(vm.uiState.value.finished)
        assertTrue(saved().isEmpty())
    }
}
