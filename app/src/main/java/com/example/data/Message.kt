package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "messages")
data class Message(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val sender: String, // "user", "assistant"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isEmergency: Boolean = false,
    val locationPin: String? = null // e.g. "Dubai Mall" or "Sheikh Zayed Road"
)
