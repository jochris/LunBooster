package com.jochris.lunbooster.data.local

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
@Entity(tableName = "game_profiles")
data class GameProfileEntity(
    @PrimaryKey val packageName: String,
    val displayName: String,
    val genrePreset: String = "CUSTOM",
    val performanceMode: String = "BALANCED",
    val graphicsPreset: String = "AUTO",
    val targetFps: Int = 60,
    val resolutionScalePercent: Int = 100,
    val enableFocusMode: Boolean = true,
    val autoCleanCache: Boolean = true,
    val launchFloatingOverlay: Boolean = true,
    val networkPriorityMonitor: Boolean = false,
    val pauseAutoSync: Boolean = false,
    val autoRestoreOnExit: Boolean = true,
    val targetBrightnessPercent: Int = 75,
    val lockBrightness: Boolean = true,
    val totalPlaytimeMinutes: Int = 0,
    val lastSessionMinutes: Int = 0,
    val lastPlayedAt: Long = 0L,
    val isPinned: Boolean = false,
    val lockPeakRefreshRate: Boolean = true,
    val targetRefreshRateHz: Int = 0,
    val enableAdbBoost: Boolean = true,
    val adbForceStopBackground: Boolean = true,
    val adbCompileSpeedProfile: Boolean = false
)

@Immutable
@Entity(tableName = "quick_chat_apps")
data class QuickChatAppEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val preferFreeformWindow: Boolean = true
)

@Immutable
@Entity(tableName = "boost_session_logs")
data class BoostSessionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val ramFreedMb: Int,
    val cacheCleanedMb: Float,
    val temperatureBeforeC: Float,
    val temperatureAfterC: Float,
    val triggerSource: String
)

