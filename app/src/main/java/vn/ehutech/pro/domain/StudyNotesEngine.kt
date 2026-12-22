package vn.ehutech.pro.domain

import java.text.Normalizer
import kotlin.math.ln

data class StudyNote(
    val id: String,
    val subject: String,
    val content: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

data class StudyAnswer(
    val subject: String,
    val excerpt: String,
    val score: Double,
)

data class StudyFlashcard(
    val front: String,
    val back: String,
    val subject: String,
)

/**
 * Công cụ ôn tập lý thuyết 100% offline (không cần API key):
 * - Chuẩn hóa tiếng Việt không dấu để tra cứu chính xác.
 * - Xếp hạng đoạn lý thuyết theo TF-IDF / BM25 nhẹ.
 * - Tóm tắt ý chính & tạo thẻ Flashcard tự ôn từ tài liệu bài giảng của sinh viên.
 */
object StudyNotesEngine {

    private val stopWords = setOf(
        "la", "va", "cua", "cac", "nhung", "mot", "trong", "cho", "voi", "khi",
        "tai", "tu", "den", "duoc", "khong", "co", "nay", "do", "ve", "theo",
        "nhu", "hoac", "thi", "se", "da", "dang", "de", "bao", "gom", "gi", "sao",
    )

    fun normalizeVi(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun tokenize(text: String): List<String> =
        normalizeVi(text).split(" ").filter { it.length >= 2 && it !in stopWords }

    private fun splitChunks(content: String): List<String> {
        val paragraphs = content.split(Regex("\\n\\s*\\n"))
            .map { it.trim() }
            .filter { it.length >= 15 }
        if (paragraphs.size >= 2) return paragraphs
        return content.split(Regex("(?<=[.!?\\n])\\s+"))
            .map { it.trim() }
            .filter { it.length >= 15 }
    }

    /** Trả lời câu hỏi ôn tập bằng cách truy xuất các đoạn lý thuyết liên quan nhất trong tài liệu đã nạp. */
    fun searchTheory(question: String, notes: List<StudyNote>, maxResults: Int = 3): List<StudyAnswer> {
        val qTokens = tokenize(question)
        if (qTokens.isEmpty() || notes.isEmpty()) return emptyList()

        val allChunks = notes.flatMap { note ->
            splitChunks(note.content).map { chunk -> note.subject to chunk }
        }
        if (allChunks.isEmpty()) return emptyList()

        val tokenizedDocs = allChunks.map { (_, chunk) -> tokenize(chunk) }
        val docCount = tokenizedDocs.size.toDouble()
        val df = mutableMapOf<String, Int>()
        tokenizedDocs.forEach { tokens ->
            tokens.toSet().forEach { t -> df[t] = (df[t] ?: 0) + 1 }
        }

        val scored = allChunks.mapIndexedNotNull { idx, (subject, chunk) ->
            val docTokens = tokenizedDocs[idx]
            if (docTokens.isEmpty()) return@mapIndexedNotNull null
            val tf = docTokens.groupingBy { it }.eachCount()
            var score = 0.0
            qTokens.forEach { qt ->
                val count = tf[qt] ?: 0
                if (count > 0) {
                    val idf = ln((docCount + 1.0) / ((df[qt] ?: 0) + 1.0)) + 1.0
                    score += (1.0 + ln(count.toDouble())) * idf
                }
            }
            if (score > 0.0) StudyAnswer(subject, chunk, score) else null
        }

        return scored.sortedByDescending { it.score }.take(maxResults)
    }

    /** Tóm tắt nhanh tối đa 5 ý trọng tâm từ tài liệu lý thuyết. */
    fun summarizeNote(content: String, maxPoints: Int = 5): List<String> {
        val sentences = content.split(Regex("[\\n]+|(?<=[.!?])\\s+"))
            .map { it.trim().removePrefix("-").removePrefix("•").removePrefix("*").trim() }
            .filter { it.length in 20..260 }
        if (sentences.size <= maxPoints) return sentences

        val allTokens = sentences.flatMap { tokenize(it) }
        val freq = allTokens.groupingBy { it }.eachCount()

        return sentences
            .mapIndexed { idx, s ->
                val toks = tokenize(s)
                val sc = if (toks.isEmpty()) 0.0 else toks.sumOf { (freq[it] ?: 0).toDouble() } / toks.size
                Triple(idx, s, sc)
            }
            .sortedByDescending { it.third }
            .take(maxPoints)
            .sortedBy { it.first }
            .map { it.second }
    }

    /** Tự sinh thẻ Flashcard ôn tập từ các định nghĩa dạng "Khái niệm: Giải thích" hoặc "X là ...". */
    fun generateFlashcards(notes: List<StudyNote>, maxCards: Int = 12): List<StudyFlashcard> {
        val cards = mutableListOf<StudyFlashcard>()
        for (note in notes) {
            val lines = note.content.split(Regex("[\\n]+"))
                .map { it.trim().removePrefix("-").removePrefix("•").removePrefix("*").trim() }
            for (line in lines) {
                if (line.length < 18) continue
                val colonIdx = line.indexOf(':')
                if (colonIdx in 3..65 && colonIdx < line.length - 10) {
                    val term = line.substring(0, colonIdx).trim()
                    val def = line.substring(colonIdx + 1).trim()
                    if (term.isNotBlank() && def.length >= 10) {
                        cards.add(StudyFlashcard(front = term, back = def, subject = note.subject))
                    }
                } else {
                    val laMatch = Regex("""^(.{3,55}?)\s+là\s+(.{10,})$""", RegexOption.IGNORE_CASE).find(line)
                    if (laMatch != null) {
                        cards.add(
                            StudyFlashcard(
                                front = "${laMatch.groupValues[1].trim()} là gì?",
                                back = line,
                                subject = note.subject,
                            ),
                        )
                    }
                }
                if (cards.size >= maxCards) return cards
            }
        }
        return cards
    }
}
