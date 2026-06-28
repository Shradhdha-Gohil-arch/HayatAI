package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY timestamp ASC")
    fun getAllMessages(): Flow<List<Message>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: Message)

    @Query("DELETE FROM messages")
    suspend fun clearAllMessages()
}

@Dao
interface IncidentSummaryDao {
    @Query("SELECT * FROM incident_summaries ORDER BY timestamp DESC")
    fun getAllSummaries(): Flow<List<IncidentSummary>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSummary(summary: IncidentSummary)

    @Query("DELETE FROM incident_summaries WHERE id = :id")
    suspend fun deleteSummaryById(id: Int)

    @Query("DELETE FROM incident_summaries")
    suspend fun clearAllSummaries()
}

@Database(entities = [Message::class, IncidentSummary::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun incidentSummaryDao(): IncidentSummaryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hayatai_database"
                ).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
