package com.badmintonvision.ai.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.badmintonvision.ai.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseUpdateInfo(
    val versionTag: String,
    val cleanVersion: String,
    val releaseTitle: String,
    val changelog: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val isNewer: Boolean
)

class AppUpdateManager(private val context: Context) {

    private val prefs = context.getSharedPreferences("badminton_ota_prefs", Context.MODE_PRIVATE)

    fun getConfiguredRepo(): String {
        val saved = prefs.getString(KEY_GITHUB_REPO, null)?.trim().orEmpty()
        return if (saved.isNotEmpty()) saved else BuildConfig.DEFAULT_GITHUB_REPO.trim()
    }

    fun saveConfiguredRepo(repo: String) {
        val normalized = normalizeRepoInput(repo)
        prefs.edit().putString(KEY_GITHUB_REPO, normalized).apply()
    }

    private fun normalizeRepoInput(raw: String): String {
        var s = raw.trim()
        s = s.removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        val parts = s.split("/").filter { it.isNotBlank() }
        return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else s
    }

    suspend fun checkLatestRelease(repoOverride: String? = null): Result<ReleaseUpdateInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val repo = normalizeRepoInput(repoOverride ?: getConfiguredRepo())
                require(repo.contains("/") && repo.split("/").size == 2) {
                    "Chưa cấu hình kho GitHub (dạng username/BadmintonVisionAI)."
                }

                val apiUrl = "https://api.github.com/repos/$repo/releases/latest"
                val conn = (URL(apiUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "BadmintonVisionAI/${BuildConfig.VERSION_NAME}")
                }

                val code = conn.responseCode
                if (code == 404) {
                    throw IllegalStateException("Chưa có bản phát hành (Release) nào trên kho $repo.")
                }
                if (code !in 200..299) {
                    throw IllegalStateException("Không thể kết nối GitHub API (Mã HTTP $code).")
                }

                val bodyText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(bodyText)

                val tagName = json.optString("tag_name", "").trim()
                val releaseName = json.optString("name", tagName).ifBlank { tagName }
                val notes = json.optString("body", "").ifBlank { "Bản cập nhật tối ưu hiệu năng và thông số AI." }

                val assets = json.optJSONArray("assets")
                var apkUrl = ""
                var apkSize = 0L
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "")
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }
                }

                if (apkUrl.isBlank()) {
                    throw IllegalStateException("Release $tagName chưa đính kèm file cài đặt .apk.")
                }

                val cleanRemote = tagName.trimStart('v', 'V').trim()
                val cleanLocal = BuildConfig.VERSION_NAME.trimStart('v', 'V').substringBefore("-").trim()
                val newer = isRemoteVersionNewer(cleanRemote, cleanLocal)

                ReleaseUpdateInfo(
                    versionTag = tagName,
                    cleanVersion = cleanRemote,
                    releaseTitle = releaseName,
                    changelog = notes,
                    apkDownloadUrl = apkUrl,
                    apkSizeBytes = apkSize,
                    isNewer = newer
                )
            }
        }

    suspend fun downloadApk(
        downloadUrl: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long, percent: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val targetApk = File(updatesDir, "BadmintonVisionAI-update.apk")
            if (targetApk.exists()) targetApk.delete()

            var currentUrl = downloadUrl
            var redirects = 0
            var conn: HttpURLConnection

            while (true) {
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "BadmintonVisionAI/${BuildConfig.VERSION_NAME}")
                }
                val status = conn.responseCode
                if (status in 301..308 && redirects < 5) {
                    currentUrl = conn.getHeaderField("Location")
                        ?: throw IllegalStateException("Lỗi chuyển hướng tải APK.")
                    conn.disconnect()
                    redirects++
                } else if (status !in 200..299) {
                    throw IllegalStateException("Tải APK thất bại (HTTP $status).")
                } else {
                    break
                }
            }

            val totalBytes = conn.contentLengthLong
            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(targetApk).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastReportedPct = -1
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val pct = if (totalBytes > 0L) {
                            ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            onProgress(downloaded, totalBytes, pct)
                        }
                    }
                    output.flush()
                }
            }

            if (targetApk.length() < 1024 * 100) {
                throw IllegalStateException("File APK tải về bị lỗi hoặc không đầy đủ.")
            }

            targetApk
        }
    }

    fun canInstallUnknownApps(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(apkFile: File) {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    private fun isRemoteVersionNewer(remote: String, local: String): Boolean {
        if (remote.isBlank()) return false
        val rParts = remote.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val lParts = local.split(".", "-", "_").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv > lv) return true
            if (rv < lv) return false
        }
        return remote != local
    }

    companion object {
        private const val KEY_GITHUB_REPO = "github_repo_slug"
    }
}
