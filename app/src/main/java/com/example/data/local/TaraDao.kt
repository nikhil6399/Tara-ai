package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaraDao {
    // Chat History
    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    suspend fun getAllMessages(): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(msg: ChatMessageEntity)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAllMessages()

    // Local Memory Facts
    @Query("SELECT * FROM memory_facts ORDER BY timestamp DESC")
    fun observeMemories(): Flow<List<MemoryFactEntity>>

    @Query("SELECT * FROM memory_facts ORDER BY timestamp DESC")
    suspend fun getAllMemories(): List<MemoryFactEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryFactEntity)

    @Query("DELETE FROM memory_facts WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("DELETE FROM memory_facts")
    suspend fun clearAllMemories()

    // Daily Reminders
    @Query("SELECT * FROM daily_reminders ORDER BY hour ASC, minute ASC")
    fun observeReminders(): Flow<List<DailyReminderEntity>>

    @Query("SELECT * FROM daily_reminders WHERE isEnabled = 1")
    suspend fun getEnabledReminders(): List<DailyReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: DailyReminderEntity)

    @Query("UPDATE daily_reminders SET isEnabled = :enabled WHERE id = :id")
    suspend fun setReminderEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM daily_reminders WHERE id = :id")
    suspend fun deleteReminder(id: String)

    @Query("DELETE FROM daily_reminders")
    suspend fun clearAllReminders()
}
