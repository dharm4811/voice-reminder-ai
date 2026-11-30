package com.dharmadev.voicereminder.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Local reminder store. Schema JSON is exported to app/schemas; every future version bump needs an explicit,
 * tested Migration. Destructive migration is deliberately NOT enabled: silently losing reminders is worse than
 * a migration failure caught in testing.
 */
@Database(
    entities = [ReminderEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        // v2: autoSnoozeCount column (defaults to 0 for existing reminders).
        AutoMigration(from = 1, to = 2),
    ],
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun reminderDao(): ReminderDao

    companion object {
        private const val NAME = "voice_reminder.db"

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME).build()
    }
}
