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
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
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

    private val endTimes = mapOf(
        1 to "07:30", 2 to "08:15", 3 to "09:00",
        4 to "10:05", 5 to "10:50", 6 to "11:35",
        7 to "13:15", 8 to "14:00", 9 to "14:45",
        10 to "15:50", 11 to "16:35", 12 to "17:20",
        13 to "18:45", 14 to "19:30", 15 to "20:15",
    )

    fun periodToStartTime(startPeriod: Int): String = startTimes[startPeriod] ?: "07:30"

    fun periodToEndTime(startPeriod: Int, numPeriods: Int): String {
        if (startPeriod !in startTimes) return "09:00"
        val endPeriod = (startPeriod + max(1, numPeriods) - 1).coerceIn(1, 15)
        return endTimes[endPeriod] ?: "20:15"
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

    private val validLetterGrades = setOf("A+", "A", "B+", "B", "C+", "C", "D+", "D", "F")

    /**
     * Phân biệt môn đã học xong/có điểm thật với môn đang học hoặc chưa có điểm thi.
     * Đối chiếu thêm với `activeSubjectCodes` từ TKB: HUTECH thường điền tạm `F / 0.0` cho môn đang học chưa thi.
     */
    fun isCourseGraded(c: CourseGrade, activeSubjectCodes: Set<String> = emptySet()): Boolean {
        val codeNorm = c.subjectCode.trim().uppercase()
        val exam = c.finalExam.trim()
        val hasExamScore = exam.isNotBlank() && exam !in setOf("—", "-", "N/A", "null")
        val letter = c.letterGrade.trim().uppercase()

        // Nếu môn đang có trong TKB và chưa có điểm thi cuối kỳ (hoặc bị gắn tạm F / 0.0) -> Đang học!
        if (codeNorm.isNotBlank() && codeNorm in activeSubjectCodes) {
            if (!hasExamScore || (letter == "F" && (c.score10 ?: 0.0) == 0.0)) {
                return false
            }
        }

        // Kể cả khi chưa tải TKB: điểm 0.0 + F nhưng chưa có điểm thi cuối kỳ -> chưa thi xong, không phải rớt
        if (letter == "F" && (c.score10 ?: 0.0) == 0.0 && !hasExamScore) {
            return false
        }

        if (letter in validLetterGrades) return true
        if (hasExamScore && (c.score10 != null || c.score4 != null)) return true
        if ((c.score10 ?: 0.0) > 0.0 && (c.score4 ?: 0.0) > 0.0) return true
        return false
    }

    fun analyzeGrades(
        semesters: List<SemesterGrades>,
        activeSubjectCodes: Set<String> = emptySet(),
    ): GpaAnalysis {
        var weighted4 = 0.0
        var weighted10 = 0.0
        var credits4 = 0
        var credits10 = 0
        var totalCourses = 0
        var gradedCourses = 0
        var latestCumGpa4: Double? = null
        var latestCumCredits: Int? = null

        val inProgressCourses = mutableListOf<CourseGrade>()
        val bestGradedByCode = linkedMapOf<String, CourseGrade>()
        var anonymousIdx = 0

        semesters.forEach { sem ->
            // semesters đã sắp xếp mới nhất -> cũ nhất, chỉ lấy học kỳ mới nhất có số liệu tích lũy
            if (latestCumGpa4 == null && (sem.cumulativeGpa4 ?: 0.0) > 0.0) latestCumGpa4 = sem.cumulativeGpa4
            if (latestCumCredits == null && sem.cumulativeCredits > 0) latestCumCredits = sem.cumulativeCredits

            sem.courses.forEach { c ->
                totalCourses++
                if (!isCourseGraded(c, activeSubjectCodes)) {
                    inProgressCourses.add(c)
                    return@forEach
                }
                val codeKey = c.subjectCode.trim().uppercase().ifBlank { "ANON_${anonymousIdx++}" }
                val prev = bestGradedByCode[codeKey]
                if (prev == null || (c.score4 ?: -1.0) > (prev.score4 ?: -1.0)) {
                    bestGradedByCode[codeKey] = c
                }
            }
        }

        val lowCourses = mutableListOf<CourseGrade>()
        val retakeCandidates = mutableListOf<CourseGrade>()
        bestGradedByCode.values.forEach { c ->
            gradedCourses++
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
            gradedCoursesCount = gradedCourses,
            inProgressCourses = inProgressCourses,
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
        if (earnedCredits < 0 || currentGpa < 0.0 || currentGpa > 4.0) {
            return WhatIfResult(null, false, null, "Dữ liệu GPA hiện tại không hợp lệ.")
        }
        if (remainingCredits <= 0 || remainingCredits > 300) {
            return WhatIfResult(null, false, null, "Số tín chỉ còn lại phải nằm trong khoảng 1 đến 300.")
        }
        if (targetGpa < 0.0 || targetGpa > 4.0) {
            return WhatIfResult(null, false, null, "GPA mục tiêu phải nằm trong khoảng 0.00 đến 4.00.")
        }
        val totalCredits = earnedCredits.toLong() + remainingCredits.toLong()
        val rawRequired = (targetGpa * totalCredits - currentGpa * earnedCredits) / remainingCredits
        val required = round2(rawRequired)
        val maxPossible = round2((currentGpa * earnedCredits + 4.0 * remainingCredits) / totalCredits)

        return when {
            rawRequired <= 0.0 -> WhatIfResult(
                requiredGpa = 0.0,
                feasible = true,
                maxPossibleGpa = maxPossible,
                message = String.format(Locale.US, "Bạn đã vượt mục tiêu %.2f! Chỉ cần duy trì ổn định.", targetGpa),
            )
            rawRequired > 4.0 -> WhatIfResult(
                requiredGpa = required,
                feasible = false,
                maxPossibleGpa = maxPossible,
                message = String.format(
                    Locale.US,
                    "Cần %.2f/4.00 — không khả thi nếu không học cải thiện môn điểm thấp. Mức tối đa nếu đạt toàn A là %.2f/4.00.",
                    required,
                    maxPossible,
                ),
            )
            else -> WhatIfResult(
                requiredGpa = required,
                feasible = true,
                maxPossibleGpa = maxPossible,
                message = String.format(
                    Locale.US,
                    "Để chạm %.2f sau %d tín chỉ tới, bạn cần đạt trung bình tối thiểu %.2f/4.00.",
                    targetGpa,
                    remainingCredits,
                    required,
                ),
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

    data class ParsedClassInfo(
        val classCode: String,
        val cohort: String,
        val majorName: String,
        val facultySlug: String,
        val facultyName: String,
    )

    private val facultyNames = mapOf(
        "khoacntt" to "Khoa Công nghệ thông tin",
        "khoahttt" to "Khoa Hệ thống thông tin quản lý",
        "khoaqtkd" to "Khoa Quản trị kinh doanh",
        "khoakt" to "Khoa Tài chính - Thương mại",
        "khoamkt" to "Khoa Marketing - Kinh doanh quốc tế",
        "khoaluat" to "Khoa Luật",
        "khoaqtnhks" to "Khoa QT Du lịch - Nhà hàng - Khách sạn",
        "tienganh" to "Khoa Tiếng Anh",
        "khoanhatban" to "Khoa Nhật Bản học",
        "khoahqh" to "Khoa Hàn Quốc học",
        "khoatqh" to "Khoa Trung Quốc học",
        "truyenthongthietke" to "Khoa Truyền thông và Thiết kế",
        "khoakhxhqhcc" to "Khoa KHXH và Quan hệ Công chúng",
        "khoaxd" to "Khoa Kiến trúc - Xây dựng",
        "vienkythuat" to "Trường Kỹ thuật HUTECH",
        "khoacnshtpmt" to "Khoa Thẩm mỹ và Khoa học sự sống",
        "khoaduoc" to "Khoa Dược",
        "khoadieuduong" to "Khoa Điều dưỡng - Kỹ thuật y học",
        "khoathuy" to "Khoa Thú y",
        "vjit" to "Viện Công Nghệ Việt - Nhật (VJIT)",
        "vkit" to "Viện Công Nghệ Việt - Hàn (VKIT)",
        "quocte" to "Viện Đào Tạo Quốc tế",
        "vienannt" to "Viện Văn hóa - Nghệ thuật - Thể thao",
        "sdh" to "Viện Đào tạo Sau Đại học",
    )

    private val classMajorRules = listOf(
        Triple("VJIT", "Chương trình Việt - Nhật", "vjit"),
        Triple("VJ", "Chương trình Việt - Nhật", "vjit"),
        Triple("VKIT", "Chương trình Việt - Hàn", "vkit"),
        Triple("VK", "Chương trình Việt - Hàn", "vkit"),
        Triple("KTPM", "Kỹ thuật phần mềm", "khoacntt"),
        Triple("CNTT", "Công nghệ thông tin", "khoacntt"),
        Triple("ATTT", "An toàn thông tin", "khoacntt"),
        Triple("ATT", "An toàn thông tin", "khoacntt"),
        Triple("KHMT", "Khoa học máy tính", "khoacntt"),
        Triple("TTNT", "Trí tuệ nhân tạo", "khoacntt"),
        Triple("KHDL", "Khoa học dữ liệu", "khoacntt"),
        Triple("HTTT", "Hệ thống thông tin quản lý", "khoahttt"),
        Triple("TMDT", "Thương mại điện tử", "khoahttt"),
        Triple("HT", "Hệ thống thông tin quản lý", "khoahttt"),
        Triple("TH", "Công nghệ thông tin", "khoacntt"),
        Triple("AI", "Trí tuệ nhân tạo", "khoacntt"),
        Triple("QTNL", "Quản trị nhân lực", "khoaqtkd"),
        Triple("QTKD", "Quản trị kinh doanh", "khoaqtkd"),
        Triple("LOG", "Logistics & Chuỗi cung ứng", "khoaqtkd"),
        Triple("KDQT", "Kinh doanh quốc tế", "khoamkt"),
        Triple("MKT", "Marketing", "khoamkt"),
        Triple("DMK", "Digital Marketing", "khoamkt"),
        Triple("MK", "Marketing", "khoamkt"),
        Triple("TCNH", "Tài chính - Ngân hàng", "khoakt"),
        Triple("FINT", "Công nghệ tài chính (Fintech)", "khoakt"),
        Triple("KTO", "Kế toán", "khoakt"),
        Triple("TC", "Tài chính - Ngân hàng", "khoakt"),
        Triple("KT", "Kế toán - Tài chính", "khoakt"),
        Triple("QTDL", "Quản trị dịch vụ du lịch", "khoaqtnhks"),
        Triple("QTKS", "Quản trị khách sạn", "khoaqtnhks"),
        Triple("QTNH", "Quản trị nhà hàng", "khoaqtnhks"),
        Triple("DL", "Du lịch & Lữ hành", "khoaqtnhks"),
        Triple("KS", "Quản trị khách sạn", "khoaqtnhks"),
        Triple("QT", "Quản trị kinh doanh", "khoaqtkd"),
        Triple("LKT", "Luật kinh tế", "khoaluat"),
        Triple("LQT", "Luật quốc tế", "khoaluat"),
        Triple("LU", "Luật", "khoaluat"),
        Triple("NNA", "Ngôn ngữ Anh", "tienganh"),
        Triple("NA", "Ngôn ngữ Anh", "tienganh"),
        Triple("NNB", "Ngôn ngữ Nhật", "khoanhatban"),
        Triple("NB", "Ngôn ngữ Nhật", "khoanhatban"),
        Triple("NHQ", "Ngôn ngữ Hàn Quốc", "khoahqh"),
        Triple("HQ", "Ngôn ngữ Hàn Quốc", "khoahqh"),
        Triple("NTQ", "Ngôn ngữ Trung Quốc", "khoatqh"),
        Triple("TQ", "Ngôn ngữ Trung Quốc", "khoatqh"),
        Triple("QHCC", "Quan hệ công chúng", "khoakhxhqhcc"),
        Triple("TLH", "Tâm lý học", "khoakhxhqhcc"),
        Triple("TTD", "Truyền thông đa phương tiện", "truyenthongthietke"),
        Triple("TKD", "Thiết kế đồ họa", "truyenthongthietke"),
        Triple("TKT", "Thiết kế thời trang", "truyenthongthietke"),
        Triple("TKN", "Thiết kế nội thất", "truyenthongthietke"),
        Triple("TT", "Truyền thông đa phương tiện", "truyenthongthietke"),
        Triple("DH", "Thiết kế đồ họa", "truyenthongthietke"),
        Triple("TK", "Thiết kế", "truyenthongthietke"),
        Triple("KTR", "Kiến trúc", "khoaxd"),
        Triple("XD", "Kỹ thuật xây dựng", "khoaxd"),
        Triple("CDT", "Kỹ thuật cơ điện tử", "vienkythuat"),
        Triple("DDT", "Kỹ thuật điện - điện tử", "vienkythuat"),
        Triple("OT", "Công nghệ kỹ thuật ô tô", "vienkythuat"),
        Triple("CK", "Kỹ thuật cơ khí", "vienkythuat"),
        Triple("DT", "Điện tử - Viễn thông", "vienkythuat"),
        Triple("TD", "Điều khiển & Tự động hóa", "vienkythuat"),
        Triple("RB", "Kỹ thuật robot", "vienkythuat"),
        Triple("CNSH", "Công nghệ sinh học", "khoacnshtpmt"),
        Triple("CNTP", "Công nghệ thực phẩm", "khoacnshtpmt"),
        Triple("DUOC", "Dược học", "khoaduoc"),
        Triple("DU", "Dược học", "khoaduoc"),
        Triple("DIEU", "Điều dưỡng", "khoadieuduong"),
        Triple("DD", "Điều dưỡng", "khoadieuduong"),
        Triple("THUY", "Thú y", "khoathuy"),
        Triple("TY", "Thú y", "khoathuy"),
        Triple("AN", "Thanh nhạc / Nghệ thuật", "vienannt"),
    )

    private val programCodes = mapOf(
        'D' to "Đại học chính quy",
        'C' to "Cao đẳng chính quy",
        'L' to "Đại học liên thông",
        'V' to "Văn bằng 2",
        'M' to "Sau đại học (Thạc sĩ)",
        'S' to "Sau đại học",
        'Q' to "Chương trình Quốc tế",
    )

    /** Giải mã mã lớp HUTECH (vd: 25DTHJA1 -> VJIT, 25DTHKA1 -> VKIT, 25DTHA1 -> Khoa CNTT). */
    fun parseHutechClassCode(classCode: String?): ParsedClassInfo? {
        if (classCode.isNullOrBlank()) return null
        val clean = classCode.replace(Regex("[^A-Za-z0-9]"), "").uppercase()
        val match = Regex("""^(\d{2})([A-Z])([A-Z]{2,8})(\d{1,3})$""").find(clean) ?: return null
        val yy = match.groupValues[1].toIntOrNull() ?: return null
        val progCh = match.groupValues[2].first()
        val letters = match.groupValues[3]
        val cohort = if (yy in 15..35) "Khóa 20$yy • ${programCodes[progCh] ?: "Đại học"}" else ""

        if (progCh == 'Q') {
            return ParsedClassInfo(clean, cohort, "Chương trình Quốc tế", "quocte", facultyNames["quocte"]!!)
        }
        // 1. Khớp chính xác mã ngành
        for ((prefix, major, slug) in classMajorRules) {
            if (letters == prefix) {
                return ParsedClassInfo(clean, cohort, major, slug, facultyNames[slug] ?: "")
            }
        }
        // 2. Khớp mã ngành + hậu tố Viện đặc thù (J = VJIT Việt - Nhật, K = VKIT Việt - Hàn)
        for ((prefix, major, slug) in classMajorRules) {
            if (slug in setOf("vjit", "vkit") || !letters.startsWith(prefix)) continue
            val rem = letters.removePrefix(prefix)
            if (rem.length in 1..2 && (rem[0] == 'J' || rem[0] == 'K')) {
                val instSlug = if (rem[0] == 'J') "vjit" else "vkit"
                val instLabel = if (rem[0] == 'J') "Việt - Nhật" else "Việt - Hàn"
                return ParsedClassInfo(clean, cohort, "$major ($instLabel)", instSlug, facultyNames[instSlug]!!)
            }
        }
        // 3. Khớp mã ngành + 1 ký tự nhóm lớp (vd: 25DTHA1 -> TH + A)
        for ((prefix, major, slug) in classMajorRules) {
            if (letters.startsWith(prefix) && letters.length <= prefix.length + 1) {
                return ParsedClassInfo(clean, cohort, major, slug, facultyNames[slug] ?: "")
            }
        }
        return null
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
            code == "8080" || code3 == "880" -> "Viện Công Nghệ Việt - Nhật (VJIT)"
            code == "8081" || code3 == "881" -> "Viện Công Nghệ Việt - Hàn (VKIT)"
            else -> "Đại học Công nghệ TP.HCM (HUTECH)"
        }
    }

    /** Trích xuất mã điểm danh 4 chữ số từ chuỗi QR hoặc text bất kỳ. */
    fun extractAttendanceCode(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.length == 4 && trimmed.all { it.isDigit() }) return trimmed
        val keyed = Regex("""(?:code|ma|otp|qr_code)[\s:=/"']+?(\d{4})(?!\d)""", RegexOption.IGNORE_CASE).find(trimmed)
        if (keyed != null) return keyed.groupValues[1]
        val match = Regex("""(?<!\d)(\d{4})(?!\d)""").find(trimmed)
        return match?.groupValues?.getOrNull(1)
    }

    /** Xuất TKB sang định dạng iCalendar (.ics) chuẩn RFC 5545. */
    fun generateIcs(sessions: List<ScheduleSession>): String {
        val inDate = DateTimeFormatter.ofPattern("dd/MM/yyyy")
        val inTime = DateTimeFormatter.ofPattern("HH:mm")
        val outFmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        val dtStamp = LocalDateTime.now(ZoneOffset.UTC).format(outFmt) + "Z"

        val lines = mutableListOf(
            "BEGIN:VCALENDAR",
            "VERSION:2.0",
            "PRODID:-//e-HUTECH Pro//Android//VI",
            "CALSCALE:GREGORIAN",
            "X-WR-TIMEZONE:Asia/Ho_Chi_Minh",
            "BEGIN:VTIMEZONE",
            "TZID:Asia/Ho_Chi_Minh",
            "BEGIN:STANDARD",
            "DTSTART:19700101T000000",
            "TZOFFSETFROM:+0700",
            "TZOFFSETTO:+0700",
            "TZNAME:+07",
            "END:STANDARD",
            "END:VTIMEZONE",
        )

        sessions.forEachIndexed { idx, s ->
            runCatching {
                val date = LocalDate.parse(s.dateStr, inDate)
                val start = LocalDateTime.of(date, LocalTime.parse(s.startTime.take(5), inTime))
                val end = LocalDateTime.of(date, LocalTime.parse(s.endTime.take(5), inTime))
                val safeCode = s.subjectCode.replace(Regex("[^A-Za-z0-9_-]"), "")
                lines.add("BEGIN:VEVENT")
                lines.add("UID:ehutech-$safeCode-$date-${s.startPeriod}-$idx@ehutech.pro")
                lines.add("DTSTAMP:$dtStamp")
                lines.add("DTSTART;TZID=Asia/Ho_Chi_Minh:${start.format(outFmt)}")
                lines.add("DTEND;TZID=Asia/Ho_Chi_Minh:${end.format(outFmt)}")
                lines.add("SUMMARY:${escapeIcs("${s.subjectName} (${s.subjectCode})")}")
                lines.add("LOCATION:${escapeIcs(s.room)}")
                lines.add("DESCRIPTION:${escapeIcs("Nhóm: ${s.group} | Tiết ${s.startPeriod} (${s.numPeriods} tiết) | GV: ${s.lecturer}")}")
                lines.add("END:VEVENT")
            }
        }
        lines.add("END:VCALENDAR")
        return lines.joinToString("\r\n") + "\r\n"
    }

    /** Xuất bảng điểm sang CSV UTF-8 BOM (mở thẳng Excel hiển thị đủ dấu tiếng Việt, chống formula injection). */
    fun generateGradesCsv(semesters: List<SemesterGrades>): String {
        val rows = mutableListOf("\uFEFFHọc kỳ,Mã HP,Tên học phần,STC,KT1,KT2,Thi,Điểm 10,Điểm 4,Điểm chữ")
        fun csvCell(raw: String): String {
            val safe = if (raw.isNotEmpty() && raw[0] in setOf('=', '+', '-', '@', '\t', '\r')) "'$raw" else raw
            return "\"${safe.replace("\"", "\"\"")}\""
        }
        semesters.forEach { sem ->
            sem.courses.forEach { c ->
                rows.add(
                    listOf(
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
                    ).joinToString(",") { csvCell(it) },
                )
            }
        }
        return rows.joinToString("\r\n") + "\r\n"
    }

    private fun escapeIcs(value: String): String =
        value
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace("\\", "\\\\")
            .replace(",", "\\,")
            .replace(";", "\\;")
            .replace("\n", "\\n")

    data class RoomLocationInfo(
        val campusName: String,
        val address: String,
        val detail: String,
        val lat: Double?,
        val lng: Double?,
        val isOnline: Boolean = false,
    )

    /** Phân tích mã phòng học HUTECH (VD: B-08.09, E1-04.02, R-02.01, U-03.05, ONLINE67) ra Cơ sở + Tòa + Tầng + GPS. */
    fun parseHutechRoom(room: String): RoomLocationInfo? {
        val clean = room.trim().uppercase()
        if (clean.isBlank() || clean == "—") return null
        if (clean.contains("ONLINE") || clean.contains("TRỰC TUYẾN") || clean.contains("TEAMS")) {
            return RoomLocationInfo(
                campusName = "Học trực tuyến (Online)",
                address = "LMS HUTECH / Microsoft Teams",
                detail = "Phòng $clean",
                lat = null,
                lng = null,
                isOnline = true,
            )
        }
        val match = Regex("""^([A-Z]\d?)[-.\s]?(\d{2})\.?(\d{2})?""").find(clean)
        val building = match?.groupValues?.getOrNull(1) ?: clean.take(1)
        val floor = match?.groupValues?.getOrNull(2)?.toIntOrNull()
        val roomNo = match?.groupValues?.getOrNull(3)?.takeIf { it.isNotBlank() }
        val detail = buildList {
            add("Tòa $building")
            if (floor != null) add("Tầng $floor")
            if (roomNo != null) add("Phòng $roomNo")
        }.joinToString(" • ")

        val campus = when {
            building.startsWith("E") -> vn.ehutech.pro.data.model.HutechCampuses.ALL[1] // Thủ Đức Khu E
            building.startsWith("U") -> vn.ehutech.pro.data.model.HutechCampuses.ALL[2] // Ung Văn Khiêm
            building.startsWith("R") -> vn.ehutech.pro.data.model.HutechCampuses.ALL[3] // Hitech Park Khu R
            building.startsWith("D") || building.startsWith("M") -> vn.ehutech.pro.data.model.HutechCampuses.ALL[4] // Medical
            else -> vn.ehutech.pro.data.model.HutechCampuses.ALL[0] // Sài Gòn (A, B, C)
        }
        return RoomLocationInfo(
            campusName = campus.shortName,
            address = campus.address,
            detail = detail,
            lat = campus.lat,
            lng = campus.lng,
            isOnline = false,
        )
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}
