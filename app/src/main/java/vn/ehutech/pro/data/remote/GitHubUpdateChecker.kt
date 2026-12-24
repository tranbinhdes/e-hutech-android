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

    private const val TRUSTED_ASSET_PREFIX = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/"
    private const val TRUSTED_RELEASE_PAGE_PREFIX = "/$REPO_OWNER/$REPO_NAME/releases"
    private val TRUSTED_REDIRECT_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )
    private const val MAX_REDIRECTS = 5
    internal const val MAX_METADATA_BYTES = 1 * 1024 * 1024       // 1 MiB JSON cap
    internal const val MAX_APK_BYTES = 32L * 1024L * 1024L        // 32 MiB APK cap

    private fun parseSafeHttpsUrl(url: String): URL? {
        val parsed = runCatching { URL(url) }.getOrNull() ?: return null
        if (!parsed.protocol.equals("https", ignoreCase = true)) return null
        if (!parsed.userInfo.isNullOrEmpty()) return null
        if (parsed.port != -1 && parsed.port != 443) return null
        return parsed
    }

    internal fun isTrustedReleaseAssetUrl(url: String): Boolean {
        val parsed = parseSafeHttpsUrl(url) ?: return false
        if (!parsed.host.equals("github.com", ignoreCase = true)) return false
        val normalized = "https://github.com${parsed.path}"
        return normalized.startsWith(TRUSTED_ASSET_PREFIX) &&
            normalized.endsWith(".apk", ignoreCase = true) &&
            !normalized.contains("..")
    }

    internal fun isTrustedRedirectUrl(url: String): Boolean {
        val parsed = parseSafeHttpsUrl(url) ?: return false
        return parsed.host.lowercase() in TRUSTED_REDIRECT_HOSTS
    }

    internal fun sanitizeReleasePageUrl(candidate: String): String {
        val parsed = parseSafeHttpsUrl(candidate.trim()) ?: return RELEASES_URL
        if (!parsed.host.equals("github.com", ignoreCase = true)) return RELEASES_URL
        val path = parsed.path.orEmpty()
        if (!path.startsWith(TRUSTED_RELEASE_PAGE_PREFIX) || path.contains("..")) return RELEASES_URL
        return candidate.trim()
    }

    internal fun readBoundedText(stream: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) {
                error("Phản hồi siêu dữ liệu phát hành vượt quá giới hạn cho phép.")
            }
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    internal fun validateApkByteCount(bytes: Long) {
        if (bytes > MAX_APK_BYTES) {
            error("Tệp APK tải về vượt quá giới hạn kích thước cho phép (32 MiB).")
        }
    }

    internal fun selectTrustedApkAsset(assets: List<Pair<String, String>>): String? {
        val trusted = assets.filter { (name, url) ->
            name.endsWith(".apk", ignoreCase = true) && isTrustedReleaseAssetUrl(url)
        }
        if (trusted.isEmpty()) return null
        val preferred = trusted.firstOrNull { (name, _) ->
            name.startsWith("eHutech-Pro-", ignoreCase = true) ||
                name.startsWith("ehutech-pro-", ignoreCase = true)
        }
        return (preferred ?: trusted.first()).second
    }

    suspend fun checkLatest(): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            var conn: HttpURLConnection? = null
            val body: String
            val code: Int
            try {
                conn = (URL(LATEST_API).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "eHutechPro/${BuildConfig.VERSION_NAME}")
                }
                code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                body = stream?.use { readBoundedText(it, MAX_METADATA_BYTES) } ?: ""
            } finally {
                conn?.disconnect()
            }
            if (code !in 200..299) {
                error("Chưa có bản phát hành trên GitHub ($code)")
            }

            val json = JSONObject(body)
            val tag = json.optString("tag_name", "").trim().removePrefix("v").removePrefix("V").trim()
            val htmlUrl = sanitizeReleasePageUrl(json.optString("html_url", RELEASES_URL))
            val notes = json.optString("body", "").trim()
            val assetPairs = buildList {
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        val url = a.optString("browser_download_url", "")
                        if (name.isNotBlank() && url.isNotBlank()) {
                            add(name to url)
                        }
                    }
                }
            }
            val apkUrl = selectTrustedApkAsset(assetPairs)

            val current = BuildConfig.VERSION_NAME
            val hasUpdate = isNewerRelease(tag, notes, current, BuildConfig.VERSION_CODE)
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

    private val versionCodeRegex = Regex("(?i)\\bversionCode\\s*[:=]\\s*(\\d+)")

    internal fun parseVersionCode(releaseNotes: String): Int? =
        versionCodeRegex.find(releaseNotes)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }

    /**
     * Monotonic release comparison:
     * 1) If release metadata declares `versionCode: NNN`, compare strictly by monotonic code (`latestCode > currentCode`).
     * 2) Fallback when metadata is absent: never offer legacy 2.x releases as newer to 1.0+ era builds (versionCode >= 277).
     */
    internal fun isNewerRelease(
        latestTag: String,
        latestNotes: String,
        currentVersion: String,
        currentVersionCode: Int,
    ): Boolean {
        val latestCode = parseVersionCode(latestNotes)
        if (latestCode != null) {
            return latestCode > currentVersionCode
        }
        val cleanLatest = latestTag.trim().removePrefix("v").removePrefix("V").trim()
        if (currentVersionCode >= 277 && cleanLatest.startsWith("2.")) {
            return false
        }
        return isNewerVersion(latestTag, currentVersion)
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
            if (!isTrustedReleaseAssetUrl(downloadUrl)) {
                error("Đường dẫn tải APK không thuộc bản phát hành chính thức của kho lưu trữ.")
            }
            var conn: HttpURLConnection? = null
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val partFile = File(dir, "ehutech_update.apk.part")
            val outFile = File(dir, "ehutech_update.apk")
            if (partFile.exists()) partFile.delete()
            try {
                var currentUrl = downloadUrl
                var redirects = 0
                var code: Int
                while (true) {
                    conn?.disconnect()
                    conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", "eHutechPro/${BuildConfig.VERSION_NAME}")
                    }
                    code = conn.responseCode
                    if (code in 301..303 || code == 307 || code == 308) {
                        val location = conn.getHeaderField("Location").orEmpty().trim()
                        if (location.isBlank() || redirects >= MAX_REDIRECTS) {
                            error("Chuyển hướng tải APK không hợp lệ.")
                        }
                        val resolved = URL(URL(currentUrl), location).toString()
                        if (!isTrustedRedirectUrl(resolved)) {
                            error("Từ chối chuyển hướng tải APK tới máy chủ không tin cậy.")
                        }
                        currentUrl = resolved
                        redirects++
                        continue
                    }
                    break
                }
                if (code !in 200..299) {
                    error("Không tải được bản cập nhật ($code)")
                }
                val contentType = conn.contentType?.lowercase().orEmpty()
                if (contentType.startsWith("text/html")) {
                    error("Liên kết phát hành chưa đính kèm tệp APK.")
                }
                val total = conn.contentLengthLong
                if (total > 0L) validateApkByteCount(total)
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
                            readTotal += n
                            validateApkByteCount(readTotal)
                            output.write(buf, 0, n)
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
                val verifyResult = ApkUpdateVerifier.verifyDownloadedApk(context, outFile)
                if (verifyResult.isFailure) {
                    outFile.delete()
                    throw verifyResult.exceptionOrNull()
                        ?: SecurityException("Tệp APK tải về không vượt qua kiểm tra chữ ký và siêu dữ liệu.")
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
