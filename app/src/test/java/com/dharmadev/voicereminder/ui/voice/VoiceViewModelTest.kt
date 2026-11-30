package com.dharmadev.voicereminder.ui.voice

import com.dharmadev.voicereminder.parse.ReminderParser
import com.dharmadev.voicereminder.speech.SpeechError
import com.dharmadev.voicereminder.speech.SpeechEvent
import com.dharmadev.voicereminder.speech.SpeechInput
import com.dharmadev.voicereminder.speech.VoiceDraftStore
import com.dharmadev.voicereminder.testutil.FakeTimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/** A recogniser driven by the test; records whether the microphone session was closed. */
private class FakeSpeech(var available: Boolean = true) : SpeechInput {
    val events = Channel<SpeechEvent>(Channel.UNLIMITED)
    var sessions = 0
    var closed = 0

    override fun isAvailable() = available

    override fun listen(): Flow<SpeechEvent> {
        sessions++
        return events.receiveAsFlow().onCompletion { closed++ }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var speech: FakeSpeech
    private lateinit var drafts: VoiceDraftStore
    private lateinit var vm: VoiceViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        speech = FakeSpeech()
        drafts = VoiceDraftStore()
        vm = VoiceViewModel(speech, ReminderParser(), drafts, FakeTimeSource(Instant.parse("2026-11-30T04:30:00Z")))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `final sentence is parsed, handed to review and listening ends`() = runTest(dispatcher) {
        vm.start()
        runCurrent()
        speech.events.send(SpeechEvent.Ready)
        speech.events.send(SpeechEvent.Partial("remind me at 8"))
        runCurrent()
        assertEquals(VoiceUiState.Listening(partial = "remind me at 8", ready = true), vm.state.value)

        speech.events.send(SpeechEvent.Final("Remind me at 8 PM to take my protein shake"))
        speech.events.close()
        runCurrent()

        vm.openReview.first()
        val prefill = drafts.take()
        assertNotNull(prefill)
        assertEquals("Take my protein shake", prefill!!.title)
        assertEquals(VoiceUiState.Idle, vm.state.value)
        assertEquals(1, speech.closed)
    }

    @Test
    fun `recogniser error is shown with what was heard`() = runTest(dispatcher) {
        vm.start()
        runCurrent()
        speech.events.send(SpeechEvent.Partial("remind me"))
        speech.events.send(SpeechEvent.Failed(SpeechError.NETWORK))
        speech.events.close()
        runCurrent()

        assertEquals(VoiceUiState.Failed(SpeechError.NETWORK, "remind me"), vm.state.value)
        assertNull(drafts.take())
    }

    @Test
    fun `microphone is never left open - hard timeout`() = runTest(dispatcher) {
        vm.start()
        runCurrent()
        advanceTimeBy(20_001)
        runCurrent()

        assertEquals(VoiceUiState.Failed(SpeechError.NO_SPEECH, ""), vm.state.value)
        assertEquals(1, speech.closed)
    }

    @Test
    fun `cancel stops listening immediately`() = runTest(dispatcher) {
        vm.start()
        runCurrent()
        vm.cancel()
        runCurrent()

        assertEquals(VoiceUiState.Idle, vm.state.value)
        assertEquals(1, speech.closed)
    }

    @Test
    fun `unavailable recogniser fails without opening the microphone`() = runTest(dispatcher) {
        speech.available = false
        vm.start()
        assertEquals(VoiceUiState.Failed(SpeechError.UNAVAILABLE), vm.state.value)
        assertEquals(0, speech.sessions)
    }

    @Test
    fun `second start while listening does not open a second session`() = runTest(dispatcher) {
        vm.start()
        runCurrent()
        vm.start()
        runCurrent()
        assertEquals(1, speech.sessions)
        assertTrue(vm.state.value is VoiceUiState.Listening)
        vm.cancel()
    }
}
