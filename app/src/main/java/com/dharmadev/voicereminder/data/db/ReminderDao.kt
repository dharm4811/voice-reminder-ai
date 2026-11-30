package com.dharmadev.voicereminder.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {

    @Query("SELECT * FROM reminders ORDER BY COALESCE(snoozedUntilUtcMillis, triggerAtUtcMillis) ASC, id ASC")
    fun observeAll(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders")
    suspend fun getAll(): List<ReminderEntity>

    /** Reminders that may still need an armed alarm (used for re-sync after boot or time changes). */
    @Query("SELECT * FROM reminders WHERE enabled = 1 AND status IN ('SCHEDULED', 'SNOOZED')")
    suspend fun getActive(): List<ReminderEntity>

    @Insert
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity): Int

    @Query("UPDATE reminders SET enabled = :enabled, updatedAtUtcMillis = :updatedAtUtcMillis WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean, updatedAtUtcMillis: Long): Int

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
