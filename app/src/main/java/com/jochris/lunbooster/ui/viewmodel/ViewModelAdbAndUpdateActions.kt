package com.jochris.lunbooster.ui.viewmodel

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.model.AdbConnectionStatus
import com.jochris.lunbooster.data.model.RecordedVideoItem
import com.jochris.lunbooster.data.model.RemoteFeedResponse
import com.jochris.lunbooster.system.AppUpdateManager
import com.jochris.lunbooster.system.FloatingBoosterService
import com.jochris.lunbooster.system.InternalAdbEngine
import com.jochris.lunbooster.system.OverlayMediaCaptureEngine
import com.jochris.lunbooster.system.ScreenCapturePermissionActivity
import com.jochris.lunbooster.system.UpdateCheckResult
import com.jochris.lunbooster.system.UpdateDownloadOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun LunBoosterViewModel.isAdbConnected(): Boolean {
    return preferences.value.adbPaired ||
        adbRuntimeState.value.status == AdbConnectionStatus.CONNECTED_READY
}

fun LunBoosterViewModel.setAdbEngineEnabled(enabled: Boolean) {
    if (!isAdbConnected()) {
        _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
        return
    }
    updatePrefsInstant(
        transform = { it.copy(adbEngineEnabled = enabled) },
        persist = { repository.setAdbEngineEnabled(enabled) }
    )
}

fun LunBoosterViewModel.setAdbForceStopBackground(enabled: Boolean) {
    if (!isAdbConnected()) {
        _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
        return
    }
    updatePrefsInstant(
        transform = { it.copy(adbForceStopBackground = enabled) },
        persist = { repository.setAdbForceStopBackground(enabled) }
    )
}

fun LunBoosterViewModel.setAdbGameModePerformance(enabled: Boolean) {
    if (!isAdbConnected()) {
        _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
        return
    }
    updatePrefsInstant(
        transform = { it.copy(adbGameModePerformance = enabled) },
        persist = { repository.setAdbGameModePerformance(enabled) }
    )
}

fun LunBoosterViewModel.setAdbTrimSystemCache(enabled: Boolean) {
    if (!isAdbConnected()) {
        _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
        return
    }
    updatePrefsInstant(
        transform = { it.copy(adbTrimSystemCache = enabled) },
        persist = { repository.setAdbTrimSystemCache(enabled) }
    )
}

fun LunBoosterViewModel.setAdbCompileSpeedProfile(enabled: Boolean) {
    if (!isAdbConnected()) {
        _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
        return
    }
    updatePrefsInstant(
        transform = { it.copy(adbCompileSpeedProfile = enabled) },
        persist = { repository.setAdbCompileSpeedProfile(enabled) }
    )
}

fun LunBoosterViewModel.startAdbPortDiscovery() {
    InternalAdbEngine.startPortDiscovery(appContext)
}

fun LunBoosterViewModel.stopAdbPortDiscovery() {
    InternalAdbEngine.stopPortDiscovery(appContext)
}

fun LunBoosterViewModel.startAdbNotificationPairing() {
    InternalAdbEngine.startNotificationPairingFlow(
        context = appContext,
        openDeveloperSettings = true
    )
}

fun LunBoosterViewModel.cancelAdbPairing() {
    InternalAdbEngine.cancelPairingFlow(appContext)
}

fun LunBoosterViewModel.submitManualAdbPairing(
    pairingCode: String,
    pairingPort: Int,
    connectPort: Int
) {
    InternalAdbEngine.processPairingInputAsync(
        context = appContext,
        rawInput = pairingCode,
        explicitPairingPort = pairingPort,
        explicitConnectPort = connectPort
    ) { _, message ->
        _snackbarMessage.value = message
    }
}

fun LunBoosterViewModel.disconnectAdbEngine() {
    viewModelScope.launch {
        InternalAdbEngine.disconnectAdbEngine(appContext)
        _snackbarMessage.value = appContext.getString(R.string.adb_status_disconnected_detail)
    }
}

fun LunBoosterViewModel.runOnDemandAdbBoostNow() {
    if (!isAdbConnected()) {
        _snackbarMessage.value = appContext.getString(R.string.adb_modules_locked_notice)
        return
    }
    viewModelScope.launch {
        val currentPrefs = preferences.value
        val whitelist = quickChatApps.value
            .filter { it.isEnabled }
            .map { it.packageName }
            .toSet()
        val batch = InternalAdbEngine.executeOnDemandOptimization(
            context = appContext,
            prefs = currentPrefs,
            targetGamePackages = gameProfiles.value.map { it.packageName },
            whitelistedPackages = whitelist,
            forceRunEvenIfDisabled = true
        )
        if (batch.summaryText.isNotBlank()) {
            _snackbarMessage.value = batch.summaryText
        }
    }
}

fun LunBoosterViewModel.testAdbConnectionNow() {
    viewModelScope.launch {
        val result = InternalAdbEngine.testAdbConnection(
            context = appContext,
            prefs = preferences.value
        )
        _snackbarMessage.value = result.detail
    }
}

fun LunBoosterViewModel.openWirelessDebuggingSettings() {
    openDeveloperOptionsForFreeform()
}

fun LunBoosterViewModel.toggleScreenRecording() {
    if (FloatingBoosterService.isRecording.value) {
        FloatingBoosterService.stopActiveRecording(appContext)
        viewModelScope.launch {
            delay(500)
            refreshRecordedVideos()
        }
    } else {
        ScreenCapturePermissionActivity.launch(
            appContext,
            ScreenCapturePermissionActivity.MODE_RECORD
        )
    }
}

fun LunBoosterViewModel.togglePauseScreenRecording() {
    if (FloatingBoosterService.isRecording.value) {
        FloatingBoosterService.togglePauseActiveRecording(appContext)
    }
}

fun LunBoosterViewModel.takeQuickScreenshot() {
    ScreenCapturePermissionActivity.launch(
        appContext,
        ScreenCapturePermissionActivity.MODE_SCREENSHOT
    )
}

fun LunBoosterViewModel.refreshRecordedVideos() {
    viewModelScope.launch(Dispatchers.IO) {
        _recordedVideos.value = OverlayMediaCaptureEngine.queryRecordedVideos(appContext)
    }
}

fun LunBoosterViewModel.playRecordedVideo(item: RecordedVideoItem) {
    runCatching {
        val uri = Uri.parse(item.contentUri)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/mp4")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        appContext.startActivity(intent)
    }.onFailure {
        _snackbarMessage.value = appContext.getString(R.string.recorder_open_video_error)
    }
}

fun LunBoosterViewModel.shareRecordedVideo(item: RecordedVideoItem) {
    runCatching {
        val uri = Uri.parse(item.contentUri)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, item.displayName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        appContext.startActivity(chooser)
    }
}

fun LunBoosterViewModel.deleteRecordedVideo(item: RecordedVideoItem) {
    viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(item.contentUri)
            appContext.contentResolver.delete(uri, null, null)
        }
        _recordedVideos.value = OverlayMediaCaptureEngine.queryRecordedVideos(appContext)
    }
}

fun LunBoosterViewModel.checkForAppUpdates(userInitiated: Boolean = false) {
    if (_isCheckingUpdate.value) return
    viewModelScope.launch(Dispatchers.IO) {
        _isCheckingUpdate.value = true
        try {
            when (val result = appUpdateManager.checkForUpdatesDetailed(forceNotify = userInitiated)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val update = result.info
                    val activeRepo = update.repoSlug.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                    _githubRepo.value = activeRepo
                    _syncedReleaseInfo.value = update
                    _forceUpdateInfo.value = if (result.requiresForceUpdate) update else null

                    if (result.requiresForceUpdate || userInitiated || !appUpdateManager.isVersionDismissed(update.latestVersion)) {
                        _availableUpdate.value = update
                    }

                    processRemoteFeedNotices(result.feed)

                    val foundMsg = appContext.getString(
                        R.string.update_found_toast,
                        update.latestVersion
                    )
                    _updateStatusText.value = foundMsg
                    if (userInitiated) {
                        _snackbarMessage.value = foundMsg
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    _availableUpdate.value = null
                    _forceUpdateInfo.value = null
                    _syncedReleaseInfo.value = result.remoteInfo
                    val activeRepo = result.remoteInfo?.repoSlug?.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                        ?: AppUpdateManager.REMOTE_FEED_LABEL
                    _githubRepo.value = activeRepo

                    processRemoteFeedNotices(result.feed)

                    val msg = appContext.getString(
                        R.string.update_up_to_date,
                        result.currentVersion
                    )
                    _updateStatusText.value = msg
                    if (userInitiated) {
                        _snackbarMessage.value = msg
                    }
                }
                is UpdateCheckResult.NoReleaseFound -> {
                    _availableUpdate.value = null
                    _syncedReleaseInfo.value = null
                    val activeRepo = result.repo.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                    _githubRepo.value = activeRepo
                    val msg = appContext.getString(
                        R.string.update_no_releases,
                        currentAppVersion
                    )
                    _updateStatusText.value = msg
                    if (userInitiated) {
                        _snackbarMessage.value = msg
                    }
                }
                is UpdateCheckResult.Error -> {
                    val activeRepo = result.repo.ifBlank { AppUpdateManager.REMOTE_FEED_LABEL }
                    _githubRepo.value = activeRepo
                    val msg = appContext.getString(
                        R.string.update_check_error
                    )
                    _updateStatusText.value = msg
                    if (userInitiated) {
                        _snackbarMessage.value = msg
                    }
                }
            }
        } finally {
            _isCheckingUpdate.value = false
        }
    }
}

internal suspend fun LunBoosterViewModel.processRemoteFeedNotices(feed: RemoteFeedResponse?) {
    val notices = feed?.notices ?: return
    val nowMs = System.currentTimeMillis()
    val nonExpired = notices.filter { !appUpdateManager.isNoticeExpired(it.expiresAt, nowMs) }
    _remoteNotices.value = nonExpired

    val currentPrefs = repository.getPreferencesSnapshot()
    val alreadyNotified = currentPrefs.notifiedNoticeIds
    val dismissed = currentPrefs.dismissedNoticeIds

    for (notice in nonExpired) {
        if (notice.notify && notice.id !in alreadyNotified && notice.id !in dismissed) {
            if (appUpdateManager.sendNoticeNotification(notice)) {
                repository.addNotifiedNoticeId(notice.id)
            }
        }
    }
}

fun LunBoosterViewModel.dismissNotice(noticeId: String) {
    viewModelScope.launch(Dispatchers.IO) {
        repository.addDismissedNoticeId(noticeId)
    }
}

fun LunBoosterViewModel.openNoticeAction(url: String?) {
    if (url.isNullOrBlank()) return
    appUpdateManager.openUpdateDownload(url)
}

fun LunBoosterViewModel.updateGitHubRepo(rawRepo: String) {
    val updated = appUpdateManager.setGitHubRepo(rawRepo)
    _githubRepo.value = AppUpdateManager.REMOTE_FEED_LABEL
    _availableUpdate.value = null
    _syncedReleaseInfo.value = null
    _updateStatusText.value = null
    _snackbarMessage.value = appContext.getString(R.string.update_repo_saved_toast, updated)
    checkForAppUpdates(userInitiated = true)
}

fun LunBoosterViewModel.openGitHubReleases() {
    val releasePage = (_availableUpdate.value ?: _syncedReleaseInfo.value)?.releasePageUrl.orEmpty()
    if (releasePage.isNotBlank()) {
        appUpdateManager.openUpdateDownload(releasePage)
    } else {
        appUpdateManager.openGitHubReleasesPage(appUpdateManager.getGitHubRepo())
    }
}

fun LunBoosterViewModel.downloadLatestUpdate() {
    val info = _forceUpdateInfo.value ?: _availableUpdate.value ?: _syncedReleaseInfo.value
    if (info != null) {
        when (val outcome = appUpdateManager.downloadOrOpenUpdate(info)) {
            is UpdateDownloadOutcome.QueuedInDownloadManager -> {
                _snackbarMessage.value = appContext.getString(
                    R.string.update_download_queued_toast,
                    outcome.fileName
                )
            }
            UpdateDownloadOutcome.OpenedInBrowser -> Unit
            UpdateDownloadOutcome.InvalidUrl -> {
                _snackbarMessage.value = appContext.getString(R.string.update_invalid_url_toast)
            }
        }
    } else {
        appUpdateManager.openGitHubReleasesPage(appUpdateManager.getGitHubRepo())
    }
}

fun LunBoosterViewModel.dismissUpdateBanner() {
    val info = _availableUpdate.value ?: return
    if (info.forceUpdate) return
    appUpdateManager.dismissUpdateBanner(info.latestVersion)
    _availableUpdate.value = null
}

