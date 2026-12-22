package vn.ehutech.pro.domain

import vn.ehutech.pro.data.model.CourseGrade
import vn.ehutech.pro.data.model.DrlEstimate
import vn.ehutech.pro.data.model.GpaAnalysis
import vn.ehutech.pro.data.model.RetakeRoiItem
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.model.SemesterGrades
import vn.ehutech.pro.data.model.WhatIfResult
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object AcademicAnalyzer {

    private val startTimes = mapOf(
        1 to "06:45", 2 to "07:30", 3 to "08:15",
        4 to "09:20", 5 to "10:05", 6 to "10:50",
        7 to "12:30", 8 to "13:15", 9 to "14:00",
        10 to "15:05", 11 to "15:50", 12 to "16:35",
        13 to "18:00", 14 to "18:45", 15 to "19:30",
    )

    fun periodToStartTime(startPeriod: Int): String = startTimes[startPeriod] ?: "07:30"

    fun periodToEndTime(startPeriod: Int, numPeriods: Int): String {
        if (startPeriod !in startTimes) return "09:00"
        val endPeriod = startPeriod + max(1, numPeriods) - 1
        return when {
            startPeriod >= 1 && endPeriod <= 3 -> "09:00"
            startPeriod >= 4 && endPeriod <= 6 -> "11:35"
            startPeriod >= 7 && endPeriod <= 9 -> "14:45"
            startPeriod >= 10 && endPeriod <= 12 -> "17:20"
            startPeriod >= 13 && endPeriod <= 15 -> "20:15"
            endPeriod <= 6 -> "11:35"
            endPeriod <= 9 -> "14:45"
            endPeriod <= 12 -> "17:20"
            else -> "20:15"
        }
    }

    fun dayLabel(dayOfWeek: Int): String = when (dayOfWeek) {
        2 -> "Thứ 2"
        3 -> "Thứ 3"
        4 -> "Thứ 4"
        5 -> "Thứ 5"
        6 -> "Thứ 6"
        7 -> "Thứ 7"
        8 -> "Chủ Nhật"
        else -> "Thứ $dayOfWeek"
    }

    fun shortDayLabel(dayOfWeek: Int): String = when (dayOfWeek) {
        2 -> "T2"
        3 -> "T3"
        4 -> "T4"
        5 -> "T5"
        6 -> "T6"
        7 -> "T7"
        8 -> "CN"
        else -> "T$dayOfWeek"
    }

    fun classifyGpa4(gpa: Double): String = when {
        gpa >= 3.6 -> "Xuất sắc"
        gpa >= 3.2 -> "Giỏi"
        gpa >= 2.5 -> "Khá"
        gpa >= 2.0 -> "Trung bình"
        else -> "Cảnh báo học vụ"
    }

    fun assessScholarship(gpa4: Double, lowCount: Int): String = when {
        gpa4 >= 3.6 && lowCount == 0 ->
            "Đạt mức Xuất sắc (>= 3.6) — Sáng cửa Học bổng KKHT Xuất sắc & SV5T cấp TP/TW (cần ĐRL >= 80–90)."
        gpa4 >= 3.2 && lowCount == 0 ->
            "Đạt mức Giỏi (>= 3.2) — Đủ chuẩn Học bổng KKHT & SV5T cấp Trường (cần ĐRL >= 80)."
        gpa4 >= 2.5 ->
            "Đủ chuẩn học lực (>= 2.5) cho Học bổng Doanh nghiệp & SV5T cấp Khoa (cần ĐRL >= 80)."
        else ->
            "Nên ưu tiên kéo GPA lên >= 2.5 để mở khóa các suất Học bổng Doanh nghiệp & SV5T."
    }

    fun analyzeGrades(semesters: List<SemesterGrades>): GpaAnalysis {
        var weighted4 = 0.0
        var weighted10 = 0.0
        var credits4 = 0
        var credits10 = 0
        var totalCourses = 0
        var latestCumGpa4: Double? = null
        var latestCumCredits: Int? = null

        val lowCourses = mutableListOf<CourseGrade>()
        val retakeCandidates = mutableListOf<CourseGrade>()

        semesters.forEach { sem ->
            if ((sem.cumulativeGpa4 ?: 0.0) > 0.0) latestCumGpa4 = sem.cumulativeGpa4
            if (sem.cumulativeCredits > 0) latestCumCredits = sem.cumulativeCredits

            sem.courses.forEach { c ->
                totalCourses++
                val stc = c.credits
                if (stc > 0 && c.score4 != null) {
                    weighted4 += c.score4 * stc
                    credits4 += stc
                }
                if (stc > 0 && c.score10 != null) {
                    weighted10 += c.score10 * stc
                    credits10 += stc
                }
                val letter = c.letterGrade.uppercase()
                if (letter in setOf("F", "D", "D+") || (c.score10 != null && c.score10 < 5.5)) {
                    lowCourses.add(c)
                }
                if (stc >= 2 && c.score4 != null && c.score4 < 3.0) {
                    retakeCandidates.add(c)
                }
            }
        }

        val calcGpa4 = if (credits4 > 0) round2(weighted4 / credits4) else 0.0
        val calcGpa10 = if (credits10 > 0) round2(weighted10 / credits10) else 0.0
        val finalGpa4 = latestCumGpa4?.let { round2(it) } ?: calcGpa4
        val finalCredits = latestCumCredits ?: credits4

        val denom = max(max(finalCredits, credits4), 1)
        val retakeRoi = retakeCandidates.map { c ->
            val gain = ((4.0 - (c.score4 ?: 0.0)) * c.credits) / denom
            RetakeRoiItem(
                subjectName = c.subjectName,
                credits = c.credits,
                currentScore4 = c.score4 ?: 0.0,
                letterGrade = c.letterGrade.ifBlank { "—" },
                gpaGainIfA = (gain * 1000.0).roundToInt() / 1000.0,
            )
        }.sortedByDescending { it.gpaGainIfA }

        return GpaAnalysis(
            cumulativeGpa4 = finalGpa4,
            cumulativeGpa10 = calcGpa10,
            earnedCredits = finalCredits,
            totalCourses = totalCourses,
            classification = classifyGpa4(finalGpa4),
            scholarshipSummary = assessScholarship(finalGpa4, lowCourses.size),
            semesters = semesters,
            lowCourses = lowCourses,
            retakeRoi = retakeRoi,
        )
    }

    fun calculateWhatIf(
        currentGpa: Double,
        earnedCredits: Int,
        targetGpa: Double,
        remainingCredits: Int,
    ): WhatIfResult {
        if (remainingCredits <= 0) {
            return WhatIfResult(null, false, null, "Số tín chỉ còn lại phải lớn hơn 0.")
        }
        if (targetGpa < 0.0 || targetGpa > 4.0) {
            return WhatIfResult(null, false, null, "GPA mục tiêu phải nằm trong khoảng 0.00 đến 4.00.")
        }
        val totalCredits = earnedCredits + remainingCredits
        val required = round2((targetGpa * totalCredits - currentGpa * earnedCredits) / remainingCredits)
        val maxPossible = round2((currentGpa * earnedCredits + 4.0 * remainingCredits) / totalCredits)

        return when {
            required <= 0.0 -> WhatIfResult(
                requiredGpa = 0.0,
                feasible = true,
                maxPossibleGpa = maxPossible,
                message = "Bạn đã vượt mục tiêu %.2f! Chỉ cần duy trì ổn định.".format(targetGpa),
            )
            required > 4.0 -> WhatIfResult(
                requiredGpa = required,
                feasible = false,
                maxPossibleGpa = maxPossible,
                message = "Cần %.2f/4.00 — không khả thi nếu không học cải thiện môn điểm thấp. Mức tối đa nếu đạt toàn A là %.2f/4.00."
                    .format(required, maxPossible),
            )
            else -> WhatIfResult(
                requiredGpa = required,
                feasible = true,
                maxPossibleGpa = maxPossible,
                message = "Để chạm %.2f sau %d tín chỉ tới, bạn cần đạt trung bình tối thiểu %.2f/4.00."
                    .format(targetGpa, remainingCredits, required),
            )
        }
    }

    fun estimateDrl(gpa4: Double?, evidenceCount: Int): DrlEstimate {
        val base = 55
        val gpaPts = when {
            gpa4 == null -> 15
            gpa4 >= 3.6 -> 20
            gpa4 >= 3.2 -> 18
            gpa4 >= 2.5 -> 15
            gpa4 >= 2.0 -> 12
            else -> 8
        }
        val actPts = min(25, evidenceCount * 5)
        val total = min(100, base + gpaPts + actPts)
        val rank = when {
            total >= 90 -> "Xuất sắc"
            total >= 80 -> "Tốt"
            total >= 65 -> "Khá"
            total >= 50 -> "Trung bình"
            else -> "Cần cải thiện"
        }
        return DrlEstimate(
            estimatedScore = total,
            gpaPoints = gpaPts,
            activityPoints = actPts,
            basePoints = base,
            gapTo80 = max(0, 80 - total),
            gapTo90 = max(0, 90 - total),
            rankLabel = rank,
        )
    }

    fun inferCohortFromMssv(mssv: String): String {
        val clean = mssv.trim()
        if (clean.length >= 2 && clean.take(2).all { it.isDigit() }) {
            val yy = clean.take(2).toIntOrNull() ?: return ""
            if (yy in 15..35) return "Khóa 20$yy"
        }
        return ""
    }

    fun inferFacultyFromMssv(mssv: String): String {
        val clean = mssv.trim()
        val code = if (clean.length >= 6) clean.substring(2, 6) else ""
        val code3 = if (clean.length >= 5) clean.substring(2, 5) else ""
        return when {
            code in setOf("8006", "1106") || code3 == "806" -> "Khoa Công nghệ thông tin"
            code == "8019" || code3 == "819" -> "Khoa Hệ thống thông tin quản lý"
            code in setOf("8025", "1125") || code3 == "825" -> "Khoa Quản trị kinh doanh"
            code in setOf("8023", "1123") || code3 == "823" -> "Khoa Tài chính - Thương mại"
            code in setOf("8028", "1128") || code3 == "828" -> "Khoa Marketing - KDQT"
            code in setOf("8038", "1138") || code3 == "838" -> "Khoa Luật"
            code in setOf("8022", "1122") || code3 == "822" -> "Khoa Tiếng Anh"
            code in setOf("8029", "1129") || code3 == "829" -> "Khoa Truyền thông & Thiết kế"
            code in setOf("8008", "1108") || code3 == "808" -> "Trường Kỹ thuật HUTECH"
            code == "8080" || code3 == "880" -> "Viện Công nghệ Việt - Nhật (VJIT)"
            code == "8081" || code3 == "881" -> "Viện Công nghệ Việt - Hàn (VKIT)"
            else -> "Đại học Công nghệ TP.HCM (HUTECH)"
        }
    }

    /** Trích xuất mã điểm danh 4 chữ số từ chuỗi QR hoặc text bất kỳ. */
    fun extractAttendanceCode(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.length == 4 && trimmed.all { it.isDigit() }) return trimmed
        val match = Regex("""(?<!\d)(\d{4})(?!\d)""").find(trimmed)
        return match?.groupValues?.getOrNull(1)
    }

    /** Xuất TKB sang định dạng iCalendar (.ics) chuẩn RFC 5545. */
    fun generateIcs(sessions: List<ScheduleSession>): String {
        val inDate = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val inTime = DateTimeFormatter.ofPattern("HH:mm")
        val outFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")

        val sb = StringBuilder()
        sb.appendLine("BEGIN:VCALENDAR")
        sb.appendLine("VERSION:2.0")
        sb.appendLine("PRODID:-//e-HUTECH Pro//Android//VI")
        sb.appendLine("CALSCALE:GREGORIAN")
        sb.appendLine("X-WR-TIMEZONE:Asia/Ho_Chi_Minh")

        sessions.forEachIndexed { idx, s ->
            runCatching {
                val date = LocalDate.parse(s.dateStr, inDate)
                val start = LocalDateTime.of(date, LocalTime.parse(s.startTime, inTime))
                val end = LocalDateTime.of(date, LocalTime.parse(s.endTime, inTime))
                sb.appendLine("BEGIN:VEVENT")
                sb.appendLine("UID:ehutech-${s.subjectCode}-${date}-${s.startPeriod}-$idx@ehutech.pro")
                sb.appendLine("DTSTART;TZID=Asia/Ho_Chi_Minh:${start.format(outFmt)}")
                sb.appendLine("DTEND;TZID=Asia/Ho_Chi_Minh:${end.format(outFmt)}")
                sb.appendLine("SUMMARY:${escapeIcs(s.subjectName)} (${s.subjectCode})")
                sb.appendLine("LOCATION:${escapeIcs(s.room)}")
                sb.appendLine("DESCRIPTION:${escapeIcs("Nhóm: ${s.group} | Tiết ${s.startPeriod} (${s.numPeriods} tiết) | GV: ${s.lecturer}")}")
                sb.appendLine("END:VEVENT")
            }
        }
        sb.appendLine("END:VCALENDAR")
        return sb.toString()
    }

    /** Xuất bảng điểm sang CSV UTF-8 BOM (mở thẳng Excel hiển thị đủ dấu tiếng Việt). */
    fun generateGradesCsv(semesters: List<SemesterGrades>): String {
        val sb = StringBuilder("\uFEFF")
        sb.appendLine("Học kỳ,Mã HP,Tên học phần,STC,KT1,KT2,Thi,Điểm 10,Điểm 4,Điểm chữ")
        semesters.forEach { sem ->
            sem.courses.forEach { c ->
                val row = listOf(
                    sem.semesterName,
                    c.subjectCode,
                    c.subjectName,
                    c.credits.toString(),
                    c.kt1,
                    c.kt2,
                    c.finalExam,
                    c.score10?.toString() ?: "",
                    c.score4?.toString() ?: "",
                    c.letterGrade,
                ).joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" }
                sb.appendLine(row)
            }
        }
        return sb.toString()
    }

    private fun escapeIcs(value: String): String =
        value.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
