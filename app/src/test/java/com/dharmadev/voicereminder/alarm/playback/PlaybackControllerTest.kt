package com.dharmadev.voicereminder.alarm.playback

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.dharmadev.voicereminder.domain.SoundMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

private class FakeSound(val kind: SoundKind, private val failImmediately: Boolean = false) : AlarmSound {
    var started = false
    var stopped = false
    var failure: (() -> Unit)? = null

    override fun start(onFailure: () -> Unit) {
        started = true
        failure = onFailure
        if (failImmediately) onFailure()
    }

    override fun stop() {
        stopped = true
    }
}

@RunWith(AndroidJUnit4::class)
class PlaybackControllerTest {

    private val created = mutableListOf<FakeSound>()

    private fun controller(failing: Set<SoundKind> = emptySet()) = PlaybackController { kind ->
        FakeSound(kind, failImmediately = kind in failing).also { created += it }
    }

    @Test
    fun `spoken mode plays speech, ringtone mode plays ringtone`() {
        controller().apply { start(SoundMode.SPEAK_TITLE) }.also { assertEquals(SoundKind.SPEECH, it.activeKind) }
        controller().apply { start(SoundMode.DEFAULT_RINGTONE) }.also { assertEquals(SoundKind.RINGTONE, it.activeKind) }
        assertEquals(listOf(SoundKind.SPEECH, SoundKind.RINGTONE), created.map { it.kind })
    }

    @Test
    fun `speech failure falls back to ringtone, never silent`() {
        val c = controller()
        c.start(SoundMode.SPEAK_TITLE)
        created[0].failure!!.invoke() // e.g. TTS engine missing, discovered asynchronously

        assertTrue(created[0].stopped)
        assertEquals(SoundKind.RINGTONE, c.activeKind)
    }

    @Test
    fun `speech and ringtone failure falls back to generated tone`() {
        val c = controller(failing = setOf(SoundKind.SPEECH, SoundKind.RINGTONE))
        c.start(SoundMode.SPEAK_TITLE)
        assertEquals(listOf(SoundKind.SPEECH, SoundKind.RINGTONE, SoundKind.TONE), created.map { it.kind })
        assertEquals(SoundKind.TONE, c.activeKind)
    }

    @Test
    fun `failure reported after stop does not restart sound`() {
        val c = controller()
        c.start(SoundMode.SPEAK_TITLE)
        c.stop()
        created[0].failure!!.invoke()

        assertEquals(1, created.size)
        assertNull(c.activeKind)
        assertTrue(created[0].stopped)
    }

    @Test
    fun `a late failure from an already replaced sound is ignored`() {
        val c = controller()
        c.start(SoundMode.SPEAK_TITLE)
        val speech = created[0]
        speech.failure!!.invoke()
        speech.failure!!.invoke() // duplicate callback

        assertEquals(listOf(SoundKind.SPEECH, SoundKind.RINGTONE), created.map { it.kind })
    }
}
