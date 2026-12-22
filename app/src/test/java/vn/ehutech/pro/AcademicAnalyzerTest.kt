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
        assertTrue(analysis.cumulativeGpa4 > 3.0)
        assertTrue(analysis.earnedCredits >= 60)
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
}
