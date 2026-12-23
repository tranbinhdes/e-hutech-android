package vn.ehutech.pro.data.remote

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import vn.ehutech.pro.BuildConfig
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val hasUpdate: Boolean,
    val releaseNotes: String,
    val downloadUrl: String?,
    val releasePageUrl: String,
)

object GitHubUpdateChecker {
    const val REPO_OWNER = "tranbinhdes"
    const val REPO_NAME = "e-hutech-android"
    private const val LATEST_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private fun isAllowedDownloadHost(url: String): Boolean {
        val parsed = runCatching { URL(url) }.getOrNull() ?: return false
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host.lowercase()
        return host == "github.com" ||
            host.endsWith(".github.com") ||
            host == "githubusercontent.com" ||
            host.endsWith(".githubusercontent.com")
    }

    suspend fun checkLatest(): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            var conn: HttpURLConnection? = null
            val body: String
            val code: Int
            try {
                conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "eHutechPro/${BuildConfig.VERSION_NAME}")
                }
                code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } } ?: ""
            } finally {
                conn?.disconnect()
            }
            if (code !in 200..299) {
                error("Chưa có bản phát hành trên GitHub ($code)")
            }

            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim().removePrefix("v").removePrefix("V").trim()
            val htmlUrl = json.optString("html_url", RELEASES_URL).ifBlank { RELEASES_URL }
            val notes = json.optString("body", "").trim()
            var apkUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        val candidate = a.optString("browser_download_url", "")
                        if (candidate.isNotBlank() && isAllowedDownloadHost(candidate)) {
                            apkUrl = candidate
                            break
                        }
                    }
                }
            }

            val current = BuildConfig.VERSION_NAME
            val hasUpdate = isNewerVersion(tag, current)
            AppUpdateInfo(
                currentVersion = current,
                latestVersion = tag.ifBlank { current },
                hasUpdate = hasUpdate,
                releaseNotes = notes,
                downloadUrl = apkUrl,
                releasePageUrl = htmlUrl,
            )
        }
    }

    internal fun isNewerVersion(latest: String, current: String): Boolean {
        fun parseCore(raw: String): Pair<List<Int>, Boolean> {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore("+")
            val isPre = cleaned.contains("-")
            val core = cleaned.substringBefore("-").split(".").mapNotNull { it.toIntOrNull() }
            return core to isPre
        }
        val (lParts, lPre) = parseCore(latest)
        val (cParts, cPre) = parseCore(current)
        if (lParts.isEmpty()) return false
        val maxLen = maxOf(lParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val l = lParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (l != c) return l > c
        }
        // Bản chính thức (không prerelease) mới hơn bản prerelease cùng số phiên bản
        return !lPre && cPre
    }

    /** Tải trực tiếp tệp APK trong app kèm tiến độ 0..100% (hoặc -1 nếu không rõ kích thước). */
    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Int) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isAllowedDownloadHost(downloadUrl)) {
                error("Đường dẫn tải APK không hợp lệ.")
            }
            var conn: HttpURLConnection? = null
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val partFile = File(dir, "ehutech_update.apk.part")
            val outFile = File(dir, "ehutech_update.apk")
            if (partFile.exists()) partFile.delete()
            try {
                conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "eHutechPro/${BuildConfig.VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("Không tải được bản cập nhật ($code)")
                }
                val contentType = conn.contentType?.lowercase().orEmpty()
                if (contentType.startsWith("text/html")) {
                    error("Liên kết phát hành chưa đính kèm tệp APK.")
                }
                val total = conn.contentLengthLong
                if (total <= 0L) onProgress(-1)

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        var readTotal = 0L
                        var lastPct = -1
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            if (total > 0) {
                                val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                if (outFile.exists()) outFile.delete()
                if (!partFile.renameTo(outFile)) {
                    partFile.copyTo(outFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(100)
                outFile
            } catch (t: Throwable) {
                partFile.delete()
                throw t
            } finally {
                conn?.disconnect()
            }
        }
    }
}
