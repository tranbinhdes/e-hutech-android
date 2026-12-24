package vn.ehutech.pro.data.remote

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import vn.ehutech.pro.data.model.PortalNotice

/** Pure policy and DOM parser: Jsoup.parse only; no network or browser scripting. */
internal object NoticePublicationDate {
    const val UNKNOWN = "Chưa rõ ngày"
    private val FORMAT = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
    private val VN = ZoneId.of("Asia/Ho_Chi_Minh")
    private const val HOST = "https://www.hutech.edu.vn"
    private val article = Regex("^/(?:[a-zA-Z0-9-]+/)+[0-9]{6,}-[a-zA-Z0-9-]+/?$")
    private val sources = mapOf(
        "daotao" to ("/daotao/thong-bao-moi" to "/daotao/"),
        "dkhp" to ("/daotao/dang-ky-hoc-phan" to "/daotao/"),
        "taichinh" to ("/taichinh" to "/taichinh/"),
        "lichthi" to ("/daotao/lich-thi" to "/daotao/"),
        "ctsv" to ("/phongctsv" to "/phongctsv/"),
        "hocbong" to ("/phongctsv/hoc-bong" to "/phongctsv/"),
        "sv5t" to ("/phongctsv/sinh-vien-5-tot" to "/phongctsv/"),
        "hoatdong" to ("/homepage/tin-tuc/hoat-dong-sinh-vien" to "/tin-tuc/"),
        "hocvu" to ("/daotao/xet-hoc-vu" to "/daotao/"),
        "totnghiep" to ("/daotao/thong-tin-tot-nghiep" to "/daotao/")
    )
    private val faculty = setOf("khoacntt","khoahttt","khoaqtkd","khoakt","khoamkt","khoaluat",
        "khoaqtnhks","tienganh","khoanhatban","khoahqh","khoatqh","truyenthongthietke","khoakhxhqhcc",
        "khoaxd","vienkythuat","khoacnshtpmt","khoaduoc","khoadieuduong","khoathuy","vjit","vkit","quocte","vienannt","sdh")
    fun sourceUrl(key: String, url: String, filter: String): Boolean {
        val src = sources[key]
        if (src != null) return url == HOST + src.first && filter == src.second
        if (key != "faculty") return false
        return faculty.any { url == HOST + "/" + it && filter == "/" + it + "/" }
    }
    fun articleUrl(url: String, filter: String = "/"): Boolean = runCatching {
        val u = URI(url)
        u.scheme == "https" && u.host == "www.hutech.edu.vn" && u.userInfo == null &&
            u.port == -1 && u.rawQuery == null && u.rawFragment == null && article.matches(u.rawPath) &&
            u.rawPath.contains(filter)
    }.getOrDefault(false)
    fun parse(value: String): LocalDate? = runCatching {
        when {
            Regex("\\d{2}/\\d{2}/\\d{4}").matches(value) -> LocalDate.parse(value, FORMAT)
            else -> OffsetDateTime.parse(value).atZoneSameInstant(VN).toLocalDate()
        }.takeIf { it.year in 1900..2100 }
    }.getOrNull()

    // No computed CSS/browser visibility claim; reject explicitly hidden or nonsemantic subtree.
    private val forbidden = setOf("script","style","template","noscript","textarea","svg","math","head")
    private val hiddenClasses = setOf("d-none","hidden","sr-only","visually-hidden","invisible","screen-reader-text")
    fun semanticVisible(e: Element): Boolean {
        var cur: Element? = e
        while (cur != null) {
            // Only the observed benign inline width:auto is allowed. Other styling (including CSS
            // comments, opacity and unknown declarations) is not proof of visible publication metadata.
            val rawStyle = cur.attr("style").trim()
            val style = rawStyle.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), "")
            if (cur.normalName() in forbidden || cur.hasAttr("hidden") || cur.attr("aria-hidden").trim().equals("true", true) ||
                cur.classNames().any { it.lowercase(java.util.Locale.ROOT) in hiddenClasses } ||
                (rawStyle.isNotEmpty() && style !in setOf("width:auto","width:auto;"))) return false
            cur = cur.parent()
        }
        return true
    }

    fun listAnchorTitle(a: Element): String? {
        if (!semanticVisible(a)) return null
        // Decorative empty hidden icons are harmless; hidden text must not alter the article identity.
        if (a.select("*").any { !semanticVisible(it) && it.text().isNotBlank() }) return null
        return a.text().trim().takeIf { it.length in 18..220 }
    }

    fun fromDetail(html: String, expectedTitle: String): String? {
        val doc = Jsoup.parse(html)
        val headings = doc.select("h1").toList().filter { it.text() == expectedTitle }
        if (headings.size != 1) return null
        val h = headings.single()
        if (!semanticVisible(h) || !h.hasClass("title-block") || !h.hasClass("name") ||
            h.select("*").any { !semanticVisible(it) }) return null
        val header = h.parent() ?: return null
        val root = header.parent() ?: return null
        if (!root.hasClass("content-block")) return null
        val tools = header.nextElementSibling() ?: return null
        if (!tools.hasClass("article-tools") || !semanticVisible(tools)) return null
        val dl = tools.children().toList().filter { it.normalName() == "dl" && it.hasClass("article-info") }
        if (dl.size != 1 || !semanticVisible(dl.single())) return null
        val metadata = root.select("dd.create")
        if (metadata.size != 1) return null
        val dd = metadata.single()
        if (dd.parent() !== dl.single() || !semanticVisible(dd)) return null
        val children = dd.children()
        if (children.size != 2 || children[0].normalName() != "i" || !children[0].hasClass("fa-calendar") ||
            children[1].normalName() != "span" || children[1].childrenSize() != 0 || children[0].text().isNotBlank() ||
            !semanticVisible(children[1]) || dd.ownText().isNotBlank()) return null
        val raw = children[1].text()
        if (!Regex("\\d{2}/\\d{2}/\\d{4}").matches(raw)) return null
        return parse(raw)?.format(FORMAT)
    }
    fun ordered(items: List<PortalNotice>): List<PortalNotice> =
        items.sortedWith(compareByDescending<PortalNotice> { parse(it.dateStr) })

    /** Require a real EOF at or below cap; never parse truncated or expired bodies. */
    fun readComplete(stream: InputStream, cap: Int, live: () -> Boolean): ByteArray? {
        if (cap <= 0) return null
        val result = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        while (live()) {
            val remaining = cap - result.size()
            val n = stream.read(buffer, 0, minOf(buffer.size, remaining + 1))
            if (!live()) return null
            if (n < 0) return result.toByteArray()
            if (n == 0 || n > remaining) return null
            result.write(buffer, 0, n)
        }
        return null
    }
}

/** Same-source cache plus exact latest foreground generation; monotonic time only. */
internal class NoticeForegroundFence<K,V> {
    class Ticket<K>(val key: K)
    private data class Entry<K,V>(val owner: Ticket<K>, val createdNs: Long, val value: V)
    private var current: Ticket<K>? = null
    private val cache = LinkedHashMap<K, Entry<K,V>>()
    @Synchronized fun begin(key: K, admit: () -> Unit = {}): Ticket<K> {
        // A cancelled request that resumes late must not evict the latest live owner.
        admit()
        return Ticket(key).also { current = it }
    }
    @Synchronized fun owns(ticket: Ticket<K>) = current === ticket
    @Synchronized fun cached(ticket: Ticket<K>, now: Long): V? {
        if (!owns(ticket)) return null
        val entry = cache[ticket.key] ?: return null
        return entry.value.takeIf { now - entry.createdNs in 0 until 1_800_000_000_000L }
    }
    @Synchronized fun publish(ticket: Ticket<K>, now: Long, value: V, checkOwner: () -> Unit): Boolean {
        if (!owns(ticket)) return false
        checkOwner()
        if (!owns(ticket)) return false
        if (cache.size >= 64 && !cache.containsKey(ticket.key)) cache.remove(cache.keys.first())
        cache[ticket.key] = Entry(ticket, now, value)
        return true
    }
    @Synchronized fun discard(ticket: Ticket<K>) {
        if (cache[ticket.key]?.owner === ticket) cache.remove(ticket.key)
    }
}
