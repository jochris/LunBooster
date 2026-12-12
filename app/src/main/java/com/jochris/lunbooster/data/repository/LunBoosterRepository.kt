package com.jochris.lunbooster.data.repository

import com.jochris.lunbooster.data.local.BoostSessionLogDao
import com.jochris.lunbooster.data.local.BoostSessionLogEntity
import com.jochris.lunbooster.data.local.GameProfileDao
import com.jochris.lunbooster.data.local.GameProfileEntity
import com.jochris.lunbooster.data.local.QuickChatAppDao
import com.jochris.lunbooster.data.local.QuickChatAppEntity
import com.jochris.lunbooster.data.local.UserPreferencesRepository
import com.jochris.lunbooster.data.model.AppIconVariant
import com.jochris.lunbooster.data.model.CrosshairColor
import com.jochris.lunbooster.data.model.CrosshairStyle
import com.jochris.lunbooster.data.model.DarkModeOption
import com.jochris.lunbooster.data.model.OverlaySide
import com.jochris.lunbooster.data.model.OverlayStyle
import com.jochris.lunbooster.data.model.RecorderAudioSource
import com.jochris.lunbooster.data.model.RecorderBitrate
import com.jochris.lunbooster.data.model.RecorderFps
import com.jochris.lunbooster.data.model.RecorderResolution
import com.jochris.lunbooster.data.model.ThemePalette
import com.jochris.lunbooster.data.model.UserPreferences
import kotlinx.coroutines.flow.Flow

class LunBoosterRepository(
    private val gameProfileDao: GameProfileDao,
    private val quickChatAppDao: QuickChatAppDao,
    private val boostSessionLogDao: BoostSessionLogDao,
    private val preferencesRepository: UserPreferencesRepository
) {
    val gameProfiles: Flow<List<GameProfileEntity>> = gameProfileDao.observeAllProfiles()
    val quickChatApps: Flow<List<QuickChatAppEntity>> = quickChatAppDao.observeAll()
    val enabledQuickChatApps: Flow<List<QuickChatAppEntity>> = quickChatAppDao.observeEnabled()
    val recentBoostLogs: Flow<List<BoostSessionLogEntity>> = boostSessionLogDao.observeRecentLogs()
    val userPreferences: Flow<UserPreferences> = preferencesRepository.preferencesFlow

    suspend fun upsertGameProfile(profile: GameProfileEntity) = gameProfileDao.upsert(profile)

    suspend fun seedDetectedGames(profiles: List<GameProfileEntity>) {
        if (profiles.isNotEmpty()) {
            gameProfileDao.insertAllIgnore(profiles)
        }
    }

    suspend fun deleteGameProfile(packageName: String) = gameProfileDao.deleteByPackage(packageName)

    suspend fun markGamePlayed(packageName: String) {
        gameProfileDao.updateLastPlayed(packageName, System.currentTimeMillis())
    }

    suspend fun recordPlaytimeSession(packageName: String, addedMinutes: Int) {
        if (addedMinutes > 0) {
            gameProfileDao.recordPlaytimeSession(packageName, addedMinutes)
        }
    }

    suspend fun seedQuickChatApps(apps: List<QuickChatAppEntity>) {
        if (apps.isNotEmpty()) {
            quickChatAppDao.insertAllIgnore(apps)
        }
    }

    suspend fun upsertQuickChatApp(app: QuickChatAppEntity) = quickChatAppDao.upsert(app)

    suspend fun removeQuickChatApp(packageName: String) = quickChatAppDao.deleteByPackage(packageName)

    suspend fun getEnabledQuickChatAppsNow(): List<QuickChatAppEntity> = quickChatAppDao.getEnabledNow()

    suspend fun recordBoostLog(log: BoostSessionLogEntity) {
        boostSessionLogDao.insertLog(log)
        boostSessionLogDao.pruneOldLogs()
    }

    suspend fun getPreferencesSnapshot(): UserPreferences = preferencesRepository.getSnapshot()

    suspend fun setThemePalette(palette: ThemePalette) = preferencesRepository.setThemePalette(palette)
    suspend fun setDarkModeOption(option: DarkModeOption) = preferencesRepository.setDarkModeOption(option)
    suspend fun setIconVariant(variant: AppIconVariant) = preferencesRepository.setIconVariant(variant)
    suspend fun setOverlayStyle(style: OverlayStyle) = preferencesRepository.setOverlayStyle(style)
    suspend fun setOverlaySide(side: OverlaySide) = preferencesRepository.setOverlaySide(side)
    suspend fun setThermalAlertEnabled(enabled: Boolean) = preferencesRepository.setThermalAlertEnabled(enabled)
    suspend fun setThermalThresholdCelsius(threshold: Float) = preferencesRepository.setThermalThresholdCelsius(threshold)
    suspend fun setAutoCacheCleanOnStart(enabled: Boolean) = preferencesRepository.setAutoCacheCleanOnStart(enabled)
    suspend fun setMiniHudEnabled(enabled: Boolean) = preferencesRepository.setMiniHudEnabled(enabled)
    suspend fun setCrosshairEnabled(enabled: Boolean) = preferencesRepository.setCrosshairEnabled(enabled)
    suspend fun setCrosshairStyle(style: CrosshairStyle) = preferencesRepository.setCrosshairStyle(style)
    suspend fun setCrosshairColor(color: CrosshairColor) = preferencesRepository.setCrosshairColor(color)
    suspend fun setAutoDetectGameEnabled(enabled: Boolean) = preferencesRepository.setAutoDetectGameEnabled(enabled)
    suspend fun setRecorderAudioSource(source: RecorderAudioSource) = preferencesRepository.setRecorderAudioSource(source)
    suspend fun setRecorderResolution(resolution: RecorderResolution) = preferencesRepository.setRecorderResolution(resolution)
    suspend fun setRecorderFps(fps: RecorderFps) = preferencesRepository.setRecorderFps(fps)
    suspend fun setRecorderBitrate(bitrate: RecorderBitrate) = preferencesRepository.setRecorderBitrate(bitrate)
    suspend fun setRecorderMicGainPercent(gainPercent: Int) = preferencesRepository.setRecorderMicGainPercent(gainPercent)
    suspend fun setRecorderCountdownSeconds(seconds: Int) = preferencesRepository.setRecorderCountdownSeconds(seconds)
    suspend fun setAdbEngineEnabled(enabled: Boolean) = preferencesRepository.setAdbEngineEnabled(enabled)
    suspend fun setAdbForceStopBackground(enabled: Boolean) = preferencesRepository.setAdbForceStopBackground(enabled)
    suspend fun setAdbGameModePerformance(enabled: Boolean) = preferencesRepository.setAdbGameModePerformance(enabled)
    suspend fun setAdbTrimSystemCache(enabled: Boolean) = preferencesRepository.setAdbTrimSystemCache(enabled)
    suspend fun setAdbCompileSpeedProfile(enabled: Boolean) = preferencesRepository.setAdbCompileSpeedProfile(enabled)
    suspend fun setAdbPaired(paired: Boolean) = preferencesRepository.setAdbPaired(paired)
    suspend fun setAdbLastConnectPort(port: Int) = preferencesRepository.setAdbLastConnectPort(port)
    suspend fun setAdbLastPairingPort(port: Int) = preferencesRepository.setAdbLastPairingPort(port)
    suspend fun setNativePeakRefreshRateLock(enabled: Boolean) = preferencesRepository.setNativePeakRefreshRateLock(enabled)
    suspend fun setNativeWifiLowLatencyLock(enabled: Boolean) = preferencesRepository.setNativeWifiLowLatencyLock(enabled)
    suspend fun setNativeZeroPollingAutoSleep(enabled: Boolean) = preferencesRepository.setNativeZeroPollingAutoSleep(enabled)
    suspend fun addDismissedNoticeId(noticeId: String) = preferencesRepository.addDismissedNoticeId(noticeId)
    suspend fun addNotifiedNoticeId(noticeId: String) = preferencesRepository.addNotifiedNoticeId(noticeId)
}


