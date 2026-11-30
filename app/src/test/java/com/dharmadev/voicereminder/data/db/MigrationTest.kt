package com.dharmadev.voicereminder.data.db

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Upgrading must keep every existing reminder. Uses the exported schemas in app/schemas. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun `v1 to v2 keeps reminders and starts the auto-snooze count at zero`() {
        helper.createDatabase(dbPath(), 1).use { db ->
            db.execSQL(
                """
                INSERT INTO reminders (id, title, triggerAtUtcMillis, zoneId, timeAnchor, enabled, soundMode,
                    ringtoneUri, vibrate, snoozeDurationMinutes, spokenAlarmDurationSeconds, snoozedUntilUtcMillis,
                    lastFiredAtUtcMillis, status, repeatRule, createdAtUtcMillis, updatedAtUtcMillis)
                VALUES (7, 'Take my protein shake', 1764514800000, 'Asia/Kolkata', 'WALL_CLOCK', 1, 'SPEAK_TITLE',
                    NULL, 1, 10, 300, NULL, NULL, 'SCHEDULED', NULL, 1764460800000, 1764460800000)
                """.trimIndent(),
            )
        }

        helper.runMigrationsAndValidate(dbPath(), 2, true).use { db ->
            db.query("SELECT id, title, autoSnoozeCount FROM reminders").use { c ->
                assertEquals(1, c.count)
                c.moveToFirst()
                assertEquals(7L, c.getLong(0))
                assertEquals("Take my protein shake", c.getString(1))
                assertEquals(0, c.getInt(2))
            }
        }
    }

    // Full path: Room 2.8's helper compares the requested name with the path it opened under Robolectric.
    private fun dbPath(): String =
        ApplicationProvider.getApplicationContext<Context>().getDatabasePath(DB).absolutePath

    private companion object {
        const val DB = "migration-test"
    }
}
