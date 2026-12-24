package vn.ehutech.pro.domain

/**
 * Review-only, offline extractive summary. Caller supplies an excerpt that they are
 * allowed to copy, plus its citation. Never accesses a WebView, file, URL or network.
 * Caller must preview and submit through the revision-bound manual note editor.
 */
object BookExcerptSummary {
    const val MAX_EXCERPT_CHARS = 12_000

    enum class Input { USER_PROVIDED_TEXT, OWNER_PROVIDED_PDF_TEXT }
    data class Citation(val book: String, val chapter: String, val pages: String)
    data class Draft(val subject: String, val content: String, val points: List<String>)

    private fun metadata(value: String, required: Boolean): String? {
        val clean = value.trim()
        if ((required && clean.isEmpty()) || clean.length > 180 ||
            clean.any { it.isISOControl() }) return null
        return clean
    }

    fun prepare(
        input: Input,
        confirmedAllowedToCopy: Boolean,
        citation: Citation,
        excerpt: String,
    ): Draft? {
        if (!confirmedAllowedToCopy || excerpt.length > MAX_EXCERPT_CHARS) return null
        val book = metadata(citation.book, true) ?: return null
        val chapter = metadata(citation.chapter, false) ?: return null
        val pages = metadata(citation.pages, false) ?: return null
        if (excerpt.isBlank() || excerpt.any { it.isISOControl() && it !in "\n\r\t" }) return null

        // Use the existing offline ranker, but retain only complete exact source segments.
        // Long sentences dropped by the ranker are not presented as complete thoughts.
        val segments = excerpt.split(Regex("[\\n]+|(?<=[.!?])\\s+"))
            .map { it.trim().removePrefix("-").removePrefix("•").removePrefix("*").trim() }
            .filter { it.length in 20..260 }
            .toSet()
        if (segments.isEmpty()) return null
        val points = StudyNotesEngine.summarizeNote(excerpt, 5)
            .filter { it in segments && excerpt.contains(it) }.distinct()
        if (points.isEmpty()) return null
        val origin = when (input) {
            Input.USER_PROVIDED_TEXT -> "Đoạn văn bản người dùng cung cấp"
            Input.OWNER_PROVIDED_PDF_TEXT -> "Đoạn văn bản từ PDF người dùng cung cấp"
        }
        val source = "Sách: $book\nChương/mục: ${chapter.ifBlank { "Chưa cung cấp" }}\nTrang: ${pages.ifBlank { "chưa ghi trang" }}"
        val subject = "Ôn tập: $book" + (if (chapter.isBlank()) "" else " · $chapter") +
            (if (pages.isBlank()) "" else " · tr. $pages")
        val content = buildString {
            append("Ý chính trích chọn từ đoạn đã nhập (không phải toàn bộ sách).\n")
            append("Nguồn do người dùng ghi; chưa xác minh với bản gốc.\n")
            append(origin).append('\n').append(source).append("\n\n")
            points.forEach { append("• ").append(it).append('\n') }
        }.trimEnd()
        return Draft(subject, content, points.toList())
    }
}
