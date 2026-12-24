package vn.ehutech.pro.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.coroutineContext
import org.jsoup.Jsoup
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.withContext
import vn.ehutech.pro.data.model.PortalNotice
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

import java.util.concurrent.ConcurrentHashMap

data class PortalSource(
    val key: String,
    val name: String,
    val url: String,
    val pathFilter: String,
)

/**
 * Thu thập thông báo công khai từ Web chính thức `www.hutech.edu.vn` (SSR HTML, không đăng nhập).
 * Kế thừa nguồn & cơ chế cache TTL 30 phút của `hutech_portal_service.py`.
 */
class HutechPortalClient {

    private val memoryCache = ConcurrentHashMap<String, Pair<Long, List<PortalNotice>>>()
    private val foreground = NoticeForegroundFence<PortalSource, List<PortalNotice>>()

    suspend fun fetchNotices(
        categoryKey: String,
        forceRefresh: Boolean = false,
        customSource: PortalSource? = null,
        includePublicationDates: Boolean = false,
    ): List<PortalNotice> =
        withContext(Dispatchers.IO) {
            val source = customSource ?: SOURCES.firstOrNull { it.key == categoryKey } ?: SOURCES.first()
            if (includePublicationDates) return@withContext fetchForeground(source, forceRefresh)
            val cacheKey = source.url
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                memoryCache[cacheKey]?.let { (ts, items) ->
                    if (now - ts < CACHE_TTL_MS && items.isNotEmpty()) return@withContext items
                }
            }

            val html = runCatching {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(source.url).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 8_000
                        readTimeout = 12_000
                        setRequestProperty(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/128.0 Mobile Safari/537.36",
                        )
                    }
                    if (conn.responseCode !in 200..299) return@runCatching null
                    BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                } finally {
                    conn?.disconnect()
                }
            }.getOrNull() ?: return@withContext fallbackNotices(source)

            val parsed = parseAnchors(html, source)
            if (parsed.isNotEmpty()) {
                memoryCache[cacheKey] = now to parsed
                parsed
            } else {
                fallbackNotices(source)
            }
        }

    private fun parseAnchors(html: String, source: PortalSource): List<PortalNotice> {
        val seen = HashSet<String>()
        val list = mutableListOf<PortalNotice>()

        for (match in ANCHOR_REGEX.findAll(html)) {
            val rawHref = match.groupValues[1].trim()
            val rawText = match.groupValues[2]
                .replace(TAG_REGEX, " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace(WS_REGEX, " ")
                .trim()

            if (rawText.length < 18 || rawText.length > 220) continue
            if (!rawHref.contains(source.pathFilter, ignoreCase = true)) continue

            val fullUrl = when {
                rawHref.startsWith("http") -> rawHref
                rawHref.startsWith("//") -> "https:$rawHref"
                rawHref.startsWith("/") -> "https://www.hutech.edu.vn$rawHref"
                else -> "https://www.hutech.edu.vn/$rawHref"
            }
            if (!seen.add(fullUrl)) continue
            list.add(
                PortalNotice(
                    categoryKey = source.key,
                    categoryName = source.name,
                    title = rawText,
                    url = fullUrl,
                    dateStr = DATE_REGEX.find(rawText)?.groupValues?.getOrNull(1) ?: "",
                ),
            )
            if (list.size >= 15) break
        }
        return list
    }

    // Foreground caller path only; the background ReminderReceiver keeps the old list scan.
    private suspend fun fetchForeground(source: PortalSource, force: Boolean): List<PortalNotice> {
        val context = coroutineContext
        val ticket = foreground.begin(source) { context.ensureActive() }
        fun checkOwner() {
            context.ensureActive()
            if (!foreground.owns(ticket)) throw CancellationException("Notice request replaced")
        }
        checkOwner()
        if (!NoticePublicationDate.sourceUrl(source.key, source.url, source.pathFilter))
            return emptyList()
        if (!force) foreground.cached(ticket, System.nanoTime())?.let {
            checkOwner()
            return it
        }
        val listDeadline = System.nanoTime() + 4_000_000_000L
        val html = completeHtml(source.url, 524288, listDeadline, ::checkOwner)
        checkOwner()
        if (html == null) return fallbackNotices(source)
        val base = parseForegroundList(html, source)
        val detailDeadline = System.nanoTime() + 4_000_000_000L
        val enriched = base.map { item ->
            checkOwner()
            if (System.nanoTime() >= detailDeadline) item else {
                val body = completeHtml(item.url, 262144, detailDeadline, ::checkOwner)
                checkOwner()
                val date = body?.let { NoticePublicationDate.fromDetail(it, item.title) }
                if (date == null) item else item.copy(dateStr = date)
            }
        }
        checkOwner()
        val result = NoticePublicationDate.ordered(enriched)
        if (result.isEmpty()) return fallbackNotices(source)
        // Only the current ticket can publish. A timed-out detail stays explicitly unknown.
        if (!foreground.publish(ticket, System.nanoTime(), result, ::checkOwner))
            throw CancellationException("Notice request replaced")
        try { checkOwner() } catch (e: CancellationException) {
            foreground.discard(ticket)
            throw e
        }
        return result
    }

    private fun parseForegroundList(html: String, source: PortalSource): List<PortalNotice> {
        val seen = HashSet<String>()
        val result = mutableListOf<PortalNotice>()
        for (a in Jsoup.parse(html).select("a[href]")) {
            val label = NoticePublicationDate.listAnchorTitle(a) ?: continue
            val url = runCatching { URI(source.url).resolve(a.attr("href")).toString() }.getOrNull() ?: continue
            if (!NoticePublicationDate.articleUrl(url, source.pathFilter) || !seen.add(url)) continue
            result.add(PortalNotice(source.key, source.name, label, url, NoticePublicationDate.UNKNOWN))
            if (result.size >= 15) break
        }
        return result
    }

    // Soft elapsed budget + per-operation timeout; blocking DNS/IO may finish later, never publish late bytes.
    private fun completeHtml(url: String, cap: Int, deadline: Long, checkOwner: () -> Unit): String? {
        fun live(): Boolean { checkOwner(); return System.nanoTime() < deadline }
        if (!live()) return null
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 800
                readTimeout = 800
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/128.0 Mobile Safari/537.36")
            }
            if (!live()) return null
            val code = conn.responseCode
            if (!live() || code != 200) return null
            if (conn.contentType.orEmpty().substringBefore(';').trim().lowercase(java.util.Locale.ROOT) != "text/html") return null
            if (!live()) return null
            val bytes = conn.inputStream.use {
                if (!live()) return null
                NoticePublicationDate.readComplete(it, cap, ::live)
            } ?: return null
            if (!live()) return null
            return Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            checkOwner()
            return null
        } catch (_: IllegalArgumentException) {
            checkOwner()
            return null
        } finally { conn?.disconnect() }
    }

    private fun fallbackNotices(source: PortalSource): List<PortalNotice> = listOf(
        PortalNotice(
            categoryKey = source.key,
            categoryName = source.name,
            title = "Mở trang thông báo chính thức: ${source.name}",
            url = source.url,
            dateStr = "Trực tuyến",
        ),
    )

    companion object {
        private const val CACHE_TTL_MS = 30 * 60 * 1000L
        private val ANCHOR_REGEX = Regex(
            """<a\s+[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        private val TAG_REGEX = Regex("<[^>]+>")
        private val WS_REGEX = Regex("\\s+")
        private val DATE_REGEX = Regex("""(\d{2}/\d{2}/\d{4})""")

        val SOURCES = listOf(
            PortalSource("daotao", "Phòng Đào tạo", "https://www.hutech.edu.vn/daotao/thong-bao-moi", "/daotao/"),
            PortalSource("dkhp", "ĐKHP & Học phí", "https://www.hutech.edu.vn/daotao/dang-ky-hoc-phan", "/daotao/"),
            PortalSource("taichinh", "Phòng Tài chính", "https://www.hutech.edu.vn/taichinh", "/taichinh/"),
            PortalSource("lichthi", "Lịch thi", "https://www.hutech.edu.vn/daotao/lich-thi", "/daotao/"),
            PortalSource("ctsv", "CTSV & ĐRL", "https://www.hutech.edu.vn/phongctsv", "/phongctsv/"),
            PortalSource("hocbong", "Học bổng", "https://www.hutech.edu.vn/phongctsv/hoc-bong", "/phongctsv/"),
            PortalSource("sv5t", "SV 5 tốt", "https://www.hutech.edu.vn/phongctsv/sinh-vien-5-tot", "/phongctsv/"),
            PortalSource("hoatdong", "Hoạt động SV", "https://www.hutech.edu.vn/homepage/tin-tuc/hoat-dong-sinh-vien", "/tin-tuc/"),
            PortalSource("hocvu", "Học vụ", "https://www.hutech.edu.vn/daotao/xet-hoc-vu", "/daotao/"),
            PortalSource("totnghiep", "Tốt nghiệp", "https://www.hutech.edu.vn/daotao/thong-tin-tot-nghiep", "/daotao/"),
        )

        fun facultySourceFor(mssv: String, classCode: String = ""): PortalSource {
            val parsed = vn.ehutech.pro.domain.AcademicAnalyzer.parseHutechClassCode(classCode)
            if (parsed != null && parsed.facultySlug.isNotBlank()) {
                return PortalSource(
                    key = "faculty",
                    name = parsed.facultyName,
                    url = "https://www.hutech.edu.vn/${parsed.facultySlug}",
                    pathFilter = "/${parsed.facultySlug}/",
                )
            }
            val clean = mssv.trim()
            val code4 = if (clean.length >= 6) clean.substring(2, 6) else ""
            val code3 = if (clean.length >= 5) clean.substring(2, 5) else ""
            val (slug, name) = when {
                code4 in setOf("8006", "1106") || code3 == "806" -> "khoacntt" to "Khoa CNTT"
                code4 == "8019" || code3 == "819" -> "khoahttt" to "Khoa HTTT QL"
                code4 in setOf("8025", "1125") || code3 == "825" -> "khoaqtkd" to "Khoa QTKD"
                code4 in setOf("8023", "1123") || code3 == "823" -> "khoakt" to "Khoa Tài chính - TM"
                code4 in setOf("8028", "1128") || code3 == "828" -> "khoamkt" to "Khoa Marketing"
                code4 in setOf("8038", "1138") || code3 == "838" -> "khoaluat" to "Khoa Luật"
                code4 in setOf("8022", "1122") || code3 == "822" -> "tienganh" to "Khoa Tiếng Anh"
                code4 in setOf("8029", "1129") || code3 == "829" -> "truyenthongthietke" to "Khoa Truyền thông"
                code4 in setOf("8008", "1108") || code3 == "808" -> "vienkythuat" to "Trường Kỹ thuật"
                code4 == "8080" || code3 == "880" -> "vjit" to "Viện Việt - Nhật"
                code4 == "8081" || code3 == "881" -> "vkit" to "Viện Việt - Hàn"
                else -> "khoacntt" to "Khoa của bạn"
            }
            return PortalSource("faculty", name, "https://www.hutech.edu.vn/$slug", "/$slug/")
        }
    }
}
