package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.ChatMessage
import com.example.data.model.DailyReminder
import com.example.data.model.MemoryFact
import com.example.data.model.MessageSender

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val id: String,
    val text: String,
    val sender: String,
    val timestamp: Long,
    val executedAction: String?
) {
    fun toModel(): ChatMessage {
        val msgSender = try {
            MessageSender.valueOf(sender)
        } catch (_: Exception) {
            MessageSender.ASSISTANT
        }
        return ChatMessage(
            id = id,
            text = text,
            sender = msgSender,
            timestamp = timestamp,
            executedAction = executedAction
        )
    }

    companion object {
        fun fromModel(model: ChatMessage) = ChatMessageEntity(
            id = model.id,
            text = model.text,
            sender = model.sender.name,
            timestamp = model.timestamp,
            executedAction = model.executedAction
        )
    }
}

@Entity(tableName = "memory_facts")
data class MemoryFactEntity(
    @PrimaryKey val id: String,
    val fact: String,
    val category: String,
    val timestamp: Long
) {
    fun toModel() = MemoryFact(
        id = id,
        fact = fact,
        category = category,
        timestamp = timestamp
    )

    companion object {
        fun fromModel(model: MemoryFact) = MemoryFactEntity(
            id = model.id,
            fact = model.fact,
            category = model.category,
            timestamp = model.timestamp
        )
    }
}

@Entity(tableName = "daily_reminders")
data class DailyReminderEntity(
    @PrimaryKey val id: String,
    val title: String,
    val hour: Int,
    val minute: Int,
    val isDaily: Boolean,
    val isEnabled: Boolean,
    val createdAt: Long
) {
    fun toModel() = DailyReminder(
        id = id,
        title = title,
        hour = hour,
        minute = minute,
        isDaily = isDaily,
        isEnabled = isEnabled,
        createdAt = createdAt
    )

    companion object {
        fun fromModel(model: DailyReminder) = DailyReminderEntity(
            id = model.id,
            title = model.title,
            hour = model.hour,
            minute = model.minute,
            isDaily = model.isDaily,
            isEnabled = model.isEnabled,
            createdAt = model.createdAt
        )
    }
}
