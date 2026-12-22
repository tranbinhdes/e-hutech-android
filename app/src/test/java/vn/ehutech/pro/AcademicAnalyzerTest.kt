package vn.ehutech.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.ehutech.pro.data.repository.DemoDataProvider
import vn.ehutech.pro.domain.AcademicAnalyzer

class AcademicAnalyzerTest {

    @Test
    fun analyzeGrades_computesGpaAndRetakeRoi() {
        val analysis = AcademicAnalyzer.analyzeGrades(DemoDataProvider.demoGrades())
        assertEquals(3.44, analysis.cumulativeGpa4, 0.01)
        assertEquals(86, analysis.earnedCredits)
        assertEquals("Giỏi", analysis.classification)
        assertTrue(analysis.lowCourses.isNotEmpty())
        assertTrue(analysis.retakeRoi.isNotEmpty())
        assertTrue(analysis.retakeRoi.first().gpaGainIfA > 0.0)
    }

    @Test
    fun whatIfCalculator_detectsFeasibleAndInfeasibleTargets() {
        val feasible = AcademicAnalyzer.calculateWhatIf(
            currentGpa = 3.40,
            earnedCredits = 80,
            targetGpa = 3.55,
            remainingCredits = 30,
        )
        assertTrue(feasible.feasible)
        assertEquals(3.95, feasible.requiredGpa ?: 0.0, 0.02)

        val infeasible = AcademicAnalyzer.calculateWhatIf(
            currentGpa = 2.50,
            earnedCredits = 100,
            targetGpa = 3.60,
            remainingCredits = 10,
        )
        assertFalse(infeasible.feasible)
    }

    @Test
    fun attendanceCodeExtraction_parsesRawAndQrPayload() {
        assertEquals("4829", AcademicAnalyzer.extractAttendanceCode("4829"))
        assertEquals("7310", AcademicAnalyzer.extractAttendanceCode("https://hutech.edu.vn/qr?code=7310&key=DIEM_DANH"))
        assertEquals(null, AcademicAnalyzer.extractAttendanceCode("no-digits-here"))
    }

    @Test
    fun exportIcsAndCsv_generateValidFormat() {
        val ics = AcademicAnalyzer.generateIcs(DemoDataProvider.demoSchedule())
        assertTrue(ics.contains("BEGIN:VCALENDAR"))
        assertTrue(ics.contains("BEGIN:VEVENT"))
        assertTrue(ics.contains("END:VCALENDAR"))

        val csv = AcademicAnalyzer.generateGradesCsv(DemoDataProvider.demoGrades())
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("Mã HP,Tên học phần"))
    }

    @Test
    fun reminderSettingsDefaults_prioritizeDailyStudentImpact() {
        val defaults = vn.ehutech.pro.data.model.ReminderSettings()
        assertTrue(defaults.enabled)
        assertTrue(defaults.dailyBriefEnabled)
        assertTrue(defaults.examReminderEnabled)
        assertTrue(defaults.urgentAcademicNews)

        assertFalse(defaults.facultyNews)
        assertFalse(defaults.ctsvScholarshipNews)
        assertFalse(defaults.activitiesSv5tNews)
        assertFalse(defaults.graduationNews)
    }

    @Test
    fun parseHutechClassCode_detectsVjitVkitAndCntt() {
        val vjit = AcademicAnalyzer.parseHutechClassCode("25DTHJA1")
        assertEquals("vjit", vjit?.facultySlug)
        assertTrue(vjit?.facultyName?.contains("Việt - Nhật") == true)

        val vkit = AcademicAnalyzer.parseHutechClassCode("25DTHKA1")
        assertEquals("vkit", vkit?.facultySlug)

        val cntt = AcademicAnalyzer.parseHutechClassCode("25DTHA1")
        assertEquals("khoacntt", cntt?.facultySlug)
    }

    @Test
    fun inProgressCourses_areExcludedFromLowAndRetakeEvaluations() {
        val ungraded = vn.ehutech.pro.data.model.CourseGrade(
            subjectCode = "CMP9999",
            subjectName = "Môn đang học chưa thi",
            credits = 3,
            kt1 = "8.0",
            kt2 = "",
            finalExam = "",
            score10 = 0.0,
            score4 = 0.0,
            letterGrade = "—",
        )
        val activeF = vn.ehutech.pro.data.model.CourseGrade(
            subjectCode = "ECO2011",
            subjectName = "Đổi mới sáng tạo và tư duy khởi nghiệp",
            credits = 3,
            kt1 = "",
            kt2 = "",
            finalExam = "",
            score10 = 0.0,
            score4 = 0.0,
            letterGrade = "F",
        )
        assertFalse(AcademicAnalyzer.isCourseGraded(activeF, setOf("ECO2011")))
        assertFalse(AcademicAnalyzer.isCourseGraded(ungraded))
        val sem = vn.ehutech.pro.data.model.SemesterGrades(
            semesterKey = "20252",
            semesterName = "HK2",
            semesterGpa4 = null,
            cumulativeGpa4 = null,
            earnedCredits = 0,
            cumulativeCredits = 0,
            courses = listOf(ungraded, activeF),
        )
        val analysis = AcademicAnalyzer.analyzeGrades(listOf(sem), setOf("ECO2011"))
        assertEquals(2, analysis.inProgressCourses.size)
        assertEquals(0, analysis.lowCourses.size)
        assertEquals(0, analysis.retakeRoi.size)
    }

    @Test
    fun studyNotesEngine_searchesSummarizesAndGeneratesFlashcardsOffline() {
        val note = vn.ehutech.pro.domain.StudyNote(
            id = "n1",
            subject = "Cấu trúc dữ liệu",
            content = """
                Ngăn xếp (Stack): Cấu trúc dữ liệu hoạt động theo nguyên tắc LIFO (vào sau ra trước).
                Hàng đợi (Queue) là cấu trúc dữ liệu hoạt động theo nguyên tắc FIFO (vào trước ra trước).
                Cây nhị phân tìm kiếm cho phép tìm kiếm, chèn và xóa trung bình trong O(log n).
            """.trimIndent(),
        )
        val answers = vn.ehutech.pro.domain.StudyNotesEngine.searchTheory("nguyen tac stack lifo", listOf(note))
        assertTrue(answers.isNotEmpty())
        assertTrue(answers.first().excerpt.contains("LIFO"))

        val summary = vn.ehutech.pro.domain.StudyNotesEngine.summarizeNote(note.content, maxPoints = 2)
        assertEquals(2, summary.size)

        val cards = vn.ehutech.pro.domain.StudyNotesEngine.generateFlashcards(listOf(note))
        assertTrue(cards.size >= 2)
    }
}
