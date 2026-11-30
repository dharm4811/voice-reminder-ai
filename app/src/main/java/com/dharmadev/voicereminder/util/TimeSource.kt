package com.dharmadev.voicereminder.util

import java.time.Instant
import java.time.ZoneId

/**
 * Current time and zone, injected everywhere instead of calling `Instant.now()` / `ZoneId.systemDefault()` directly,
 * so parsing and scheduling logic is deterministic under test. The zone is read on every call because the user can
 * change it while the app runs.
 */
interface TimeSource {
    fun now(): Instant
    fun zone(): ZoneId
}

object SystemTimeSource : TimeSource {
    override fun now(): Instant = Instant.now()
    override fun zone(): ZoneId = ZoneId.systemDefault()
}
