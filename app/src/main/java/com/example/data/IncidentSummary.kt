package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "incident_summaries")
data class IncidentSummary(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val summaryText: String,
    val timestamp: Long = System.currentTimeMillis(),
    val statusText: String = "Ready" // "Generating", "Ready"
)
