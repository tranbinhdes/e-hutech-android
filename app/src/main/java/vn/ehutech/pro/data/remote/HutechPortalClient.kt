package vn.ehutech.pro.data.remote

import kotlinx.coroutines.Dispatchers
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

data class QuickPortalLink(
    val title: String,
    val subtitle: String,
    val url: String,
)

/**
 * Thu thập thông báo công khai từ Web chính thức `www.hutech.edu.vn` (SSR HTML, không đăng nhập).
 * Kế thừa nguồn & cơ chế cache TTL 30 phút của `hutech_portal_service.py`.
 */
class HutechPortalClient {

    private val memoryCache = ConcurrentHashMap<String, Pair<Long, List<PortalNotice>>>()

    suspend fun fetchNotices(
        categoryKey: String,
        forceRefresh: Boolean = false,
        customSource: PortalSource? = null,
    ): List<PortalNotice> =
        withContext(Dispatchers.IO) {
            val source = customSource ?: SOURCES.firstOrNull { it.key == categoryKey } ?: SOURCES.first()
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
        val regex = Regex(
            """<a\s+[^>]*href=["']([^"']+)["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        val seen = HashSet<String>()
        val list = mutableListOf<PortalNotice>()

        for (match in regex.findAll(html)) {
            val rawHref = match.groupValues[1].trim()
            val rawText = match.groupValues[2]
                .replace(Regex("<[^>]+>"), " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&nbsp;", " ")
                .replace(Regex("\\s+"), " ")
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

            val dateMatch = Regex("""(\d{2}/\d{2}/\d{4})""").find(rawText)
            list.add(
                PortalNotice(
                    categoryKey = source.key,
                    categoryName = source.name,
                    title = rawText,
                    url = fullUrl,
                    dateStr = dateMatch?.groupValues?.getOrNull(1) ?: "",
                ),
            )
            if (list.size >= 15) break
        }
        return list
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

        val QUICK_LINKS = listOf(
            QuickPortalLink("LMS E-Learning", "lms.hutech.edu.vn", "https://lms.hutech.edu.vn"),
            QuickPortalLink("Thư viện HUTECH", "lib.hutech.edu.vn", "https://lib.hutech.edu.vn"),
            QuickPortalLink("Cổng Sinh viên", "sinhvien.hutech.edu.vn", "https://sinhvien.hutech.edu.vn"),
            QuickPortalLink("Đăng ký học phần", "daotao.hutech.edu.vn", "https://daotao.hutech.edu.vn/course-registration/"),
            QuickPortalLink("Học vụ điện tử", "hocvudientu.hutech.edu.vn", "https://hocvudientu.hutech.edu.vn"),
            QuickPortalLink("Sinh viên 5 tốt", "phongctsv / sinh-vien-5-tot", "https://www.hutech.edu.vn/phongctsv/sinh-vien-5-tot"),
        )
    }
}
