package com.dharmadev.voicereminder.speech

import com.dharmadev.voicereminder.parse.VoicePrefill

/**
 * Hands the parsed sentence from the voice screen to the review screen. In memory only (transcripts are never
 * persisted); if the process dies in between, the review screen simply starts empty.
 */
class VoiceDraftStore {
    private var pending: VoicePrefill? = null

    fun put(prefill: VoicePrefill) {
        pending = prefill
    }

    /** Returns the pending draft once; later calls return null. */
    fun take(): VoicePrefill? = pending.also { pending = null }
}
