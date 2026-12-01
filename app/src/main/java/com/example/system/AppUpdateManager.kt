package com.example.system

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AppUpdateInfo
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

sealed class UpdateCheckResult {
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String, val latestRemoteTag: String) : UpdateCheckResult()
    data class NoReleaseFound(val repo: String) : UpdateCheckResult()
    data class Error(val repo: String, val reason: String) : UpdateCheckResult()
}

class AppUpdateManager(
    private val context: Context,
    private val thermalNotifier: ThermalAlertNotifier
) {
    private val prefs = context.getSharedPreferences("lunbooster_app_updater", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_GITHUB_REPO = "github_repo"
        private const val KEY_NOTIFIED_VERSION = "notified_version"
        private const val KEY_DISMISSED_VERSION = "dismissed_version"
    }

    fun getGitHubRepo(): String {
        val saved = prefs.getString(KEY_GITHUB_REPO, "")?.trim().orEmpty()
        if (saved.isNotBlank()) return saved
        return BuildConfig.DEFAULT_GITHUB_REPO.ifBlank { "jochris/LunBooster" }
    }

    fun setGitHubRepo(rawInput: String): String {
        val cleaned = normalizeRepoSlug(rawInput)
        prefs.edit().putString(KEY_GITHUB_REPO, cleaned).apply()
        return cleaned
    }

    fun normalizeRepoSlug(rawInput: String): String {
        val trimmed = rawInput.trim().removeSuffix("/").removeSuffix(".git")
        if (trimmed.isBlank()) return ""
        val afterDomain = trimmed
            .substringAfter("github.com/", trimmed)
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

    suspend fun checkForUpdatesDetailed(forceNotify: Boolean = false): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val repo = getGitHubRepo()
            if (repo.isBlank() || !repo.contains("/")) {
                return@withContext UpdateCheckResult.Error(repo, "Invalid repository format")
            }

            runCatching {
                val releaseJson = fetchLatestReleaseJson(repo)
                    ?: return@withContext UpdateCheckResult.NoReleaseFound(repo)

                val tagName = releaseJson.optString("tag_name", "").trim()
                if (tagName.isBlank()) {
                    return@withContext UpdateCheckResult.NoReleaseFound(repo)
                }

                val htmlUrl = releaseJson.optString("html_url", "https://github.com/$repo/releases")
                val releaseNotes = releaseJson.optString("body", "").trim()

                var apkDownloadUrl = htmlUrl
                val assets = releaseJson.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        val url = asset.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()) {
                            apkDownloadUrl = url
                            break
                        }
                    }
                }

                val currentVersion = getCurrentVersionName()
                val cleanRemote = tagName.removePrefix("v").removePrefix("V")
                val cleanCurrent = currentVersion.removePrefix("v").removePrefix("V")

                if (!isRemoteVersionNewer(cleanCurrent, cleanRemote)) {
                    return@withContext UpdateCheckResult.UpToDate(
                        currentVersion = cleanCurrent,
                        latestRemoteTag = cleanRemote
                    )
                }

                val updateInfo = AppUpdateInfo(
                    latestVersion = cleanRemote,
                    currentVersion = cleanCurrent,
                    releaseNotes = releaseNotes,
                    downloadUrl = apkDownloadUrl,
                    releasePageUrl = htmlUrl
                )

                val alreadyNotified = prefs.getString(KEY_NOTIFIED_VERSION, "") == updateInfo.latestVersion
                if (forceNotify || !alreadyNotified) {
                    if (sendUpdateNotification(updateInfo)) {
                        prefs.edit().putString(KEY_NOTIFIED_VERSION, updateInfo.latestVersion).apply()
                    }
                }

                UpdateCheckResult.UpdateAvailable(updateInfo)
            }.getOrElse { e ->
                UpdateCheckResult.Error(repo, e.localizedMessage ?: "Network error")
            }
        }

    private fun fetchLatestReleaseJson(repo: String): JSONObject? {
        // 1. Try /releases/latest first
        val latestUrl = URL("https://api.github.com/repos/$repo/releases/latest")
        val latestConn = (latestUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "LunBooster-Android/${BuildConfig.VERSION_NAME}")
        }

        if (latestConn.responseCode == HttpURLConnection.HTTP_OK) {
            val body = BufferedReader(InputStreamReader(latestConn.inputStream)).use { it.readText() }
            latestConn.disconnect()
            return JSONObject(body)
        }
        latestConn.disconnect()

        // 2. Fallback to /releases?per_page=10 (catches pre-releases or newly tagged releases)
        val listUrl = URL("https://api.github.com/repos/$repo/releases?per_page=10")
        val listConn = (listUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "LunBooster-Android/${BuildConfig.VERSION_NAME}")
        }

        if (listConn.responseCode != HttpURLConnection.HTTP_OK) {
            val code = listConn.responseCode
            listConn.disconnect()
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                throw IllegalStateException("Repo $repo not found or private (HTTP 404)")
            }
            throw IllegalStateException("GitHub API HTTP $code")
        }

        val listBody = BufferedReader(InputStreamReader(listConn.inputStream)).use { it.readText() }
        listConn.disconnect()

        val arr = JSONArray(listBody)
        var highestObj: JSONObject? = null
        var highestTag = ""

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (item.optBoolean("draft", false)) continue
            val tag = item.optString("tag_name", "").trim()
            if (tag.isBlank()) continue
            if (highestObj == null || isRemoteVersionNewer(highestTag, tag)) {
                highestObj = item
                highestTag = tag
            }
        }
        return highestObj
    }

    fun isRemoteVersionNewer(current: String, remote: String): Boolean {
        val currentParts = parseVersionNumbers(current)
        val remoteParts = parseVersionNumbers(remote)
        if (remoteParts.isEmpty()) return false
        val maxLen = maxOf(currentParts.size, remoteParts.size)
        for (i in 0 until maxLen) {
            val c = currentParts.getOrElse(i) { 0 }
            val r = remoteParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    private fun parseVersionNumbers(version: String): List<Int> {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
            .substringBefore("-")
        return cleaned.split(".")
            .mapNotNull { it.filter { ch -> ch.isDigit() }.toIntOrNull() }
    }

    fun openUpdateDownload(url: String) {
        if (url.isBlank()) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun sendUpdateNotification(info: AppUpdateInfo): Boolean {
        if (!thermalNotifier.hasNotificationPermission()) return false
        thermalNotifier.ensureChannels()

        val downloadIntent = Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl)).apply {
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
}
