package com.jochris.lunbooster.system

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.jochris.lunbooster.BuildConfig
import com.jochris.lunbooster.MainActivity
import com.jochris.lunbooster.R
import com.jochris.lunbooster.data.model.AppUpdateInfo
import com.jochris.lunbooster.data.model.RemoteAppConfig
import com.jochris.lunbooster.data.model.RemoteFeedResponse
import com.jochris.lunbooster.data.model.RemoteNotice
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed class UpdateCheckResult {
    data class UpdateAvailable(
        val info: AppUpdateInfo,
        val feed: RemoteFeedResponse? = null,
        val requiresForceUpdate: Boolean = false
    ) : UpdateCheckResult()

    data class UpToDate(
        val currentVersion: String,
        val latestRemoteTag: String,
        val remoteInfo: AppUpdateInfo? = null,
        val feed: RemoteFeedResponse? = null,
        val requiresForceUpdate: Boolean = false
    ) : UpdateCheckResult()

    data class NoReleaseFound(val repo: String) : UpdateCheckResult()
    data class Error(val repo: String, val reason: String) : UpdateCheckResult()
}

sealed class UpdateDownloadOutcome {
    data class QueuedInDownloadManager(val fileName: String) : UpdateDownloadOutcome()
    data object OpenedInBrowser : UpdateDownloadOutcome()
    data object InvalidUrl : UpdateDownloadOutcome()
}

class AppUpdateManager(
    private val context: Context,
    private val thermalNotifier: ThermalAlertNotifier
) {
    private val prefs = context.getSharedPreferences("lunbooster_app_updater", Context.MODE_PRIVATE)

    companion object {
        const val REMOTE_FEED_URL = "https://app.jochris.lol/api/feed"
        const val REMOTE_FEED_LABEL = "app.jochris.lol/api/feed"
        private const val FEED_TIMEOUT_MS = 10_000

        private const val KEY_GITHUB_REPO = "github_repo"
        private const val KEY_GITHUB_REPO_CUSTOM = "github_repo_custom"
        private const val KEY_NOTIFIED_VERSION = "notified_version"
        private const val KEY_DISMISSED_VERSION = "dismissed_version"
        private const val DEFAULT_FALLBACK_REPO = "jochris/LunBooster"
        private const val DEFAULT_DOWNLOAD_URL = "https://github.com/jochris/LunBooster/releases/latest"

        fun isSafeHttpsUrl(rawUrl: String?): Boolean {
            if (rawUrl.isNullOrBlank()) return false
            val trimmed = rawUrl.trim()
            if (trimmed.any { it.isWhitespace() }) return false
            val parsed = runCatching { URL(trimmed) }.getOrNull() ?: return false
            return parsed.protocol.equals("https", ignoreCase = true) && !parsed.host.isNullOrBlank()
        }
    }

    fun getGitHubRepo(): String {
        val isCustom = prefs.getBoolean(KEY_GITHUB_REPO_CUSTOM, false)
        val saved = prefs.getString(KEY_GITHUB_REPO, "")?.trim().orEmpty()
        if (isCustom && saved.isNotBlank()) return saved
        val buildRepo = normalizeRepoSlug(BuildConfig.DEFAULT_GITHUB_REPO)
        if (buildRepo.isNotBlank()) {
            if (saved != buildRepo) {
                prefs.edit().putString(KEY_GITHUB_REPO, buildRepo).apply()
            }
            return buildRepo
        }
        if (saved.isNotBlank()) return saved
        return DEFAULT_FALLBACK_REPO
    }

    fun setGitHubRepo(rawInput: String): String {
        val cleaned = normalizeRepoSlug(rawInput)
        if (cleaned.isBlank()) {
            val defaultRepo = normalizeRepoSlug(BuildConfig.DEFAULT_GITHUB_REPO)
                .ifBlank { DEFAULT_FALLBACK_REPO }
            prefs.edit()
                .remove(KEY_GITHUB_REPO)
                .putBoolean(KEY_GITHUB_REPO_CUSTOM, false)
                .remove(KEY_DISMISSED_VERSION)
                .apply()
            return defaultRepo
        }
        prefs.edit()
            .putString(KEY_GITHUB_REPO, cleaned)
            .putBoolean(KEY_GITHUB_REPO_CUSTOM, true)
            .remove(KEY_DISMISSED_VERSION)
            .apply()
        return cleaned
    }

    fun normalizeRepoSlug(rawInput: String): String {
        val trimmed = rawInput.trim()
            .removeSuffix("/")
            .removeSuffix(".git")
            .substringBefore("?")
            .substringBefore("#")
        if (trimmed.isBlank()) return ""
        val afterDomain = trimmed
            .substringAfter("github.com/", trimmed)
            .substringAfter("api.github.com/repos/", trimmed)
            .trim('/')
        val parts = afterDomain.split("/").filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else ""
    }

    fun getCurrentVersionName(): String = BuildConfig.VERSION_NAME

    fun dismissUpdateBanner(version: String) {
        prefs.edit().putString(KEY_DISMISSED_VERSION, version).apply()
    }

    fun isVersionDismissed(version: String): Boolean =
        prefs.getString(KEY_DISMISSED_VERSION, "") == version

    suspend fun fetchRemoteFeed(): RemoteFeedResponse = withContext(Dispatchers.IO) {
        val conn = (URL(REMOTE_FEED_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            useCaches = false
            connectTimeout = FEED_TIMEOUT_MS
            readTimeout = FEED_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("Pragma", "no-cache")
            setRequestProperty("User-Agent", "LunBooster-Android/${BuildConfig.VERSION_NAME}")
        }
        try {
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("HTTP $code")
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            parseFeedJson(body)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    fun parseFeedJson(rawJson: String): RemoteFeedResponse {
        val root = JSONObject(rawJson)
        val appObj = root.optJSONObject("app") ?: JSONObject()

        val latestVersion = normalizeVersionTag(
            appObj.optString("latest_version", getCurrentVersionName())
        )
        val minVersion = normalizeVersionTag(
            appObj.optString("min_version", "1.0.0")
        )
        val forceUpdate = appObj.optBoolean("force_update", false)
        val rawDownloadUrl = appObj.optString("download_url", DEFAULT_DOWNLOAD_URL).trim()
        val downloadUrl = if (isSafeHttpsUrl(rawDownloadUrl)) rawDownloadUrl else DEFAULT_DOWNLOAD_URL

        val appConfig = RemoteAppConfig(
            latestVersion = latestVersion,
            minVersion = minVersion,
            forceUpdate = forceUpdate,
            downloadUrl = downloadUrl
        )

        val noticesList = mutableListOf<RemoteNotice>()
        val noticesArray: JSONArray? = root.optJSONArray("notices")
        if (noticesArray != null) {
            for (i in 0 until noticesArray.length()) {
                val item = noticesArray.optJSONObject(i) ?: continue
                val id = item.optString("id", "").trim()
                val title = item.optString("title", "").trim()
                val message = item.optString("message", "").trim()
                if (id.isBlank() || (title.isBlank() && message.isBlank())) continue

                val type = item.optString("type", "announcement").trim().lowercase(Locale.ROOT)
                    .ifBlank { "announcement" }
                val actionLabel = item.optNullableString("action_label")
                val rawActionUrl = item.optNullableString("action_url")
                val actionUrl = rawActionUrl?.takeIf { isSafeHttpsUrl(it) }
                val notify = item.optBoolean("notify", false)
                val expiresAt = item.optNullableString("expires_at")
                val createdAt = item.optNullableString("created_at")

                noticesList.add(
                    RemoteNotice(
                        id = id,
                        type = type,
                        title = title,
                        message = message,
                        actionLabel = actionLabel,
                        actionUrl = actionUrl,
                        notify = notify,
                        expiresAt = expiresAt,
                        createdAt = createdAt
                    )
                )
            }
        }

        return RemoteFeedResponse(
            app = appConfig,
            notices = noticesList
        )
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = optString(key, "").trim()
        return value.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    }

    fun isNoticeExpired(expiresAt: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (expiresAt.isNullOrBlank()) return false
        val parsedMs = parseIso8601Millis(expiresAt) ?: return false
        return nowMs > parsedMs
    }

    fun parseIso8601Millis(isoString: String): Long? {
        val raw = isoString.trim()
        if (raw.isBlank()) return null

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    if (pattern.endsWith("'Z'") || !pattern.contains("X") && !pattern.endsWith("Z")) {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }
                }
                val date = sdf.parse(raw)
                if (date != null) return date.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    suspend fun checkForUpdatesDetailed(forceNotify: Boolean = false): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val feed = fetchRemoteFeed()
                val appConfig = feed.app

                val currentVersion = normalizeVersionTag(getCurrentVersionName())
                val latestVersion = normalizeVersionTag(appConfig.latestVersion)
                val minVersion = normalizeVersionTag(appConfig.minVersion)

                val inferredRepo = normalizeRepoSlug(appConfig.downloadUrl)
                    .ifBlank { getGitHubRepo() }
                if (inferredRepo.isNotBlank() && !prefs.getBoolean(KEY_GITHUB_REPO_CUSTOM, false)) {
                    prefs.edit().putString(KEY_GITHUB_REPO, inferredRepo).apply()
                }

                val isNewerAvailable = isRemoteVersionNewer(currentVersion, latestVersion)
                val isBelowMinVersion = minVersion.isNotBlank() &&
                    isRemoteVersionNewer(currentVersion, minVersion)
                val requiresForceUpdate = isBelowMinVersion ||
                    (appConfig.forceUpdate && isNewerAvailable)

                val updateNotice = feed.notices.firstOrNull {
                    it.type.equals("update", ignoreCase = true) && !isNoticeExpired(it.expiresAt)
                }

                val updateInfo = AppUpdateInfo(
                    latestVersion = latestVersion.ifBlank { currentVersion },
                    currentVersion = currentVersion,
                    releaseNotes = updateNotice?.message.orEmpty(),
                    downloadUrl = appConfig.downloadUrl,
                    releasePageUrl = appConfig.downloadUrl,
                    repoSlug = REMOTE_FEED_LABEL,
                    publishedAt = updateNotice?.createdAt?.take(10).orEmpty(),
                    minVersion = minVersion,
                    forceUpdate = requiresForceUpdate
                )

                if (!isNewerAvailable && !requiresForceUpdate) {
                    return@withContext UpdateCheckResult.UpToDate(
                        currentVersion = currentVersion,
                        latestRemoteTag = latestVersion.ifBlank { currentVersion },
                        remoteInfo = updateInfo,
                        feed = feed,
                        requiresForceUpdate = false
                    )
                }

                val alreadyNotified = prefs.getString(KEY_NOTIFIED_VERSION, "") == updateInfo.latestVersion
                if (forceNotify || !alreadyNotified) {
                    if (sendUpdateNotification(updateInfo)) {
                        prefs.edit().putString(KEY_NOTIFIED_VERSION, updateInfo.latestVersion).apply()
                    }
                }

                UpdateCheckResult.UpdateAvailable(
                    info = updateInfo,
                    feed = feed,
                    requiresForceUpdate = requiresForceUpdate
                )
            }.getOrElse { e ->
                UpdateCheckResult.Error(
                    repo = REMOTE_FEED_LABEL,
                    reason = e.localizedMessage ?: "Network offline"
                )
            }
        }

    fun normalizeVersionTag(rawTag: String): String {
        val trimmed = rawTag.trim()
        val afterPrefix = trimmed
            .removePrefix("LunBooster-")
            .removePrefix("lunbooster-")
            .removePrefix("release-")
            .removePrefix("v")
            .removePrefix("V")
            .trim()
        return afterPrefix.ifBlank { trimmed }
    }

    fun compareSemver(v1: String, v2: String): Int {
        val parts1 = parseVersionNumbers(v1)
        val parts2 = parseVersionNumbers(v2)
        if (parts1.isEmpty() && parts2.isEmpty()) return 0
        val maxLen = maxOf(parts1.size, parts2.size)
        for (i in 0 until maxLen) {
            val p1 = parts1.getOrElse(i) { 0 }
            val p2 = parts2.getOrElse(i) { 0 }
            if (p1 != p2) return p1.compareTo(p2)
        }
        return 0
    }

    fun isRemoteVersionNewer(current: String, remote: String): Boolean {
        if (parseVersionNumbers(remote).isEmpty()) return false
        return compareSemver(remote, current) > 0
    }

    private fun parseVersionNumbers(version: String): List<Int> {
        val cleaned = normalizeVersionTag(version)
        return Regex("\\d+").findAll(cleaned)
            .mapNotNull { it.value.toIntOrNull() }
            .toList()
    }

    fun openUpdateDownload(url: String) {
        if (!isSafeHttpsUrl(url)) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun downloadOrOpenUpdate(info: AppUpdateInfo): UpdateDownloadOutcome {
        val targetUrl = info.downloadUrl.takeIf { isSafeHttpsUrl(it) }
            ?: info.releasePageUrl.takeIf { isSafeHttpsUrl(it) }
            ?: return UpdateDownloadOutcome.InvalidUrl

        val urlPath = runCatching { URL(targetUrl).path.lowercase(Locale.US) }.getOrDefault("")
        if (urlPath.endsWith(".apk")) {
            val safeVersion = normalizeVersionTag(info.latestVersion)
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "latest" }
            val fileName = "LunBooster-$safeVersion.apk"
            val enqueued = runCatching {
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                    ?: return@runCatching false
                val request = DownloadManager.Request(Uri.parse(targetUrl)).apply {
                    setTitle("LunBooster v$safeVersion")
                    setDescription(context.getString(R.string.update_downloading_desc, safeVersion))
                    setMimeType("application/vnd.android.package-archive")
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                }
                dm.enqueue(request)
                true
            }.getOrDefault(false)
            if (enqueued) {
                return UpdateDownloadOutcome.QueuedInDownloadManager(fileName)
            }
        }

        openUpdateDownload(targetUrl)
        return UpdateDownloadOutcome.OpenedInBrowser
    }

    fun openGitHubReleasesPage(repo: String = getGitHubRepo()) {
        val slug = normalizeRepoSlug(repo).ifBlank { DEFAULT_FALLBACK_REPO }
        openUpdateDownload("https://github.com/$slug/releases")
    }

    fun sendUpdateNotification(info: AppUpdateInfo): Boolean {
        if (!thermalNotifier.hasNotificationPermission()) return false
        thermalNotifier.ensureChannels()

        val safeUrl = info.downloadUrl.takeIf { isSafeHttpsUrl(it) }
            ?: info.releasePageUrl.takeIf { isSafeHttpsUrl(it) }
            ?: DEFAULT_DOWNLOAD_URL
        val downloadIntent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ThermalAlertNotifier.UPDATE_NOTIFICATION_ID,
            downloadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = context.getString(R.string.update_notif_title, info.latestVersion)
        val body = context.getString(R.string.update_notif_body, info.latestVersion)

        val notification = NotificationCompat.Builder(context, ThermalAlertNotifier.CHANNEL_UPDATE_ID)
            .setSmallIcon(R.drawable.ic_lun_update_download)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                R.drawable.ic_lun_update_download,
                context.getString(R.string.update_download_button),
                pendingIntent
            )
            .build()

        return runCatching {
            NotificationManagerCompat.from(context)
                .notify(ThermalAlertNotifier.UPDATE_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun sendNoticeNotification(notice: RemoteNotice): Boolean {
        if (!thermalNotifier.hasNotificationPermission()) return false
        thermalNotifier.ensureChannels()

        val notificationId = ThermalAlertNotifier.ANNOUNCEMENT_BASE_NOTIFICATION_ID +
            (abs(notice.id.hashCode()) % 5000)

        val targetUrl = notice.actionUrl?.trim()?.takeIf { isSafeHttpsUrl(it) }.orEmpty()
        val clickIntent = if (targetUrl.isNotBlank()) {
            Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            clickIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val iconRes = when (notice.type.lowercase(Locale.ROOT)) {
            "update" -> R.drawable.ic_lun_update_download
            "maintenance" -> R.drawable.ic_lun_thermal_alert
            "tip" -> R.drawable.ic_lun_sparkle_history
            else -> R.drawable.ic_lun_bolt
        }

        val builder = NotificationCompat.Builder(context, ThermalAlertNotifier.CHANNEL_ANNOUNCEMENT_ID)
            .setSmallIcon(iconRes)
            .setContentTitle(notice.title.ifBlank { context.getString(R.string.app_name) })
            .setContentText(notice.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (targetUrl.isNotBlank()) {
            val actionLabel = notice.actionLabel?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.notice_action_open_fallback)
            builder.addAction(iconRes, actionLabel, pendingIntent)
        }

        return runCatching {
            NotificationManagerCompat.from(context)
                .notify(notificationId, builder.build())
            true
        }.getOrDefault(false)
    }
}

