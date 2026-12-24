package vn.ehutech.pro.domain

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookExcerptSummaryTest {

    @Test
    fun prepare_requiresExplicitConsentAndBookName() {
        val sample = "Thuật toán sắp xếp nhanh chia mảng theo phần tử chốt và xử lý đệ quy từng nửa độc lập. " +
            "Độ phức tạp trung bình là O(n log n) giúp tối ưu hiệu năng thực tế."
        assertNull(
            BookExcerptSummary.prepare(
                input = BookExcerptSummary.Input.USER_PROVIDED_TEXT,
                confirmedAllowedToCopy = false,
                citation = BookExcerptSummary.Citation("Cấu trúc dữ liệu", "Chương 2", "45"),
                excerpt = sample,
            ),
        )
        assertNull(
            BookExcerptSummary.prepare(
                input = BookExcerptSummary.Input.USER_PROVIDED_TEXT,
                confirmedAllowedToCopy = true,
                citation = BookExcerptSummary.Citation("   ", "Chương 2", "45"),
                excerpt = sample,
            ),
        )
    }

    @Test
    fun prepare_rejectsOverLimitAndReturnsGroundedSummaryWithCitation() {
        val tooLong = "a".repeat(BookExcerptSummary.MAX_EXCERPT_CHARS + 1)
        assertNull(
            BookExcerptSummary.prepare(
                input = BookExcerptSummary.Input.USER_PROVIDED_TEXT,
                confirmedAllowedToCopy = true,
                citation = BookExcerptSummary.Citation("Giáo trình", "", ""),
                excerpt = tooLong,
            ),
        )

        val sample = "Học tập chủ động giúp sinh viên nắm vững kiến thức nền tảng lâu hơn. " +
            "Ghi chú ngắn gọn theo từng chương hỗ trợ ôn thi nhanh và chính xác hơn."
        val draft = BookExcerptSummary.prepare(
            input = BookExcerptSummary.Input.USER_PROVIDED_TEXT,
            confirmedAllowedToCopy = true,
            citation = BookExcerptSummary.Citation("Kỹ năng học đại học", "Chương 1", "12-14"),
            excerpt = sample,
        )
        assertNotNull(draft)
        assertTrue(draft!!.subject.contains("Kỹ năng học đại học"))
        assertTrue(draft.content.contains("Sách: Kỹ năng học đại học"))
        assertTrue(draft.content.contains("Trang: 12-14"))
        assertTrue(draft.points.isNotEmpty())
    }
}
