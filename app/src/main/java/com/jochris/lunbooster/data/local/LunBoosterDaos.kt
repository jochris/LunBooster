package com.jochris.lunbooster.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GameProfileDao {
    @Query("SELECT * FROM game_profiles ORDER BY isPinned DESC, lastPlayedAt DESC, displayName ASC")
    fun observeAllProfiles(): Flow<List<GameProfileEntity>>

    @Query("SELECT * FROM game_profiles WHERE packageName = :packageName LIMIT 1")
    suspend fun getByPackage(packageName: String): GameProfileEntity?

    @Query("SELECT * FROM game_profiles ORDER BY lastPlayedAt DESC, isPinned DESC, displayName ASC LIMIT 1")
    suspend fun getMostRecentProfile(): GameProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: GameProfileEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(profiles: List<GameProfileEntity>)

    @Query("DELETE FROM game_profiles WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)

    @Query("UPDATE game_profiles SET lastPlayedAt = :timestamp WHERE packageName = :packageName")
    suspend fun updateLastPlayed(packageName: String, timestamp: Long)

    @Query("UPDATE game_profiles SET totalPlaytimeMinutes = totalPlaytimeMinutes + :addedMinutes, lastSessionMinutes = :addedMinutes WHERE packageName = :packageName")
    suspend fun recordPlaytimeSession(packageName: String, addedMinutes: Int)
}

@Dao
interface QuickChatAppDao {
    @Query("SELECT * FROM quick_chat_apps ORDER BY sortOrder ASC, label ASC")
    fun observeAll(): Flow<List<QuickChatAppEntity>>

    @Query("SELECT * FROM quick_chat_apps WHERE isEnabled = 1 ORDER BY sortOrder ASC, label ASC")
    fun observeEnabled(): Flow<List<QuickChatAppEntity>>

    @Query("SELECT * FROM quick_chat_apps WHERE isEnabled = 1 ORDER BY sortOrder ASC, label ASC")
    suspend fun getEnabledNow(): List<QuickChatAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(app: QuickChatAppEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(apps: List<QuickChatAppEntity>)

    @Query("DELETE FROM quick_chat_apps WHERE packageName = :packageName")
    suspend fun deleteByPackage(packageName: String)
}

@Dao
interface BoostSessionLogDao {
    @Query("SELECT * FROM boost_session_logs ORDER BY timestamp DESC LIMIT 12")
    fun observeRecentLogs(): Flow<List<BoostSessionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: BoostSessionLogEntity)

    @Query("DELETE FROM boost_session_logs WHERE id NOT IN (SELECT id FROM boost_session_logs ORDER BY timestamp DESC LIMIT 30)")
    suspend fun pruneOldLogs()
}

