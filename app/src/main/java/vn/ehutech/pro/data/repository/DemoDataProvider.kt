package vn.ehutech.pro.data.repository

import vn.ehutech.pro.data.model.AttendanceLogItem
import vn.ehutech.pro.data.model.ClassStudent
import vn.ehutech.pro.data.model.CourseGrade
import vn.ehutech.pro.data.model.CourseSection
import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.SavedAccount
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.model.SemesterGrades
import vn.ehutech.pro.data.model.SemesterOption
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * Dữ liệu mẫu sinh viên HUTECH chân thực (tự động bám theo ngày hiện tại)
 * để người dùng có thể trải nghiệm ngay toàn bộ tính năng trước khi đăng nhập thật.
 */
object DemoDataProvider {

    private val ddMMyyyy = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val yyyyMMdd = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun demoAccount(): SavedAccount = SavedAccount(
        username = "2380601234",
        password = "",
        deviceUuid = "demo-device-uuid",
        token = "demo-token",
        fullName = "Nguyễn Minh Khôi",
        email = "2380601234@hutech.edu.vn",
        phone = "0909 123 456",
        classCode = "23DTHA2",
        faculty = "Khoa Công nghệ thông tin",
        major = "Công nghệ thông tin",
        cohort = "Khóa 2023 • Đại học chính quy",
        isDemo = true,
    )

    fun demoSchedule(): List<ScheduleSession> {
        val today = LocalDate.now()
        val monday = today.with(DayOfWeek.MONDAY)
        val result = mutableListOf<ScheduleSession>()

        // Tạo 3 tuần: tuần trước (-1), tuần này (0), tuần tới (+1)
        for (weekOffset in -1..1) {
            val base = monday.plusWeeks(weekOffset.toLong())
            val d2 = base
            val d3 = base.plusDays(1)
            val d4 = base.plusDays(2)
            val d5 = base.plusDays(3)
            val d6 = base.plusDays(4)
            val d7 = base.plusDays(5)

            result.addAll(
                listOf(
                    ScheduleSession("CMP3025", "Lập trình ứng dụng di động", "02", d2.format(ddMMyyyy), 2, 1, 3, "06:45", "09:00", "E1-05.04", "TS. Trần Văn An"),
                    ScheduleSession("CMP3074", "Phát triển phần mềm mã nguồn mở", "01", d2.format(ddMMyyyy), 2, 7, 3, "12:30", "14:45", "E2-03.02", "ThS. Lê Hoàng Nam"),
                    ScheduleSession("CMP3018", "Trí tuệ nhân tạo ứng dụng", "03", d3.format(ddMMyyyy), 3, 4, 3, "09:20", "11:35", "E1-07.01", "PGS.TS. Phạm Quốc Bảo"),
                    ScheduleSession("CMP3042", "An toàn bảo mật hệ thống thông tin", "01", d4.format(ddMMyyyy), 4, 7, 3, "12:30", "14:45", "B-08.05", "ThS. Nguyễn Thị Lan"),
                    ScheduleSession("CMP3025", "TH Lập trình ứng dụng di động", "02", d5.format(ddMMyyyy), 5, 1, 3, "06:45", "09:00", "E1-10.02 (Lab)", "TS. Trần Văn An"),
                    ScheduleSession("ECO2011", "Đổi mới sáng tạo & Tư duy khởi nghiệp", "04", d5.format(ddMMyyyy), 5, 10, 3, "15:05", "17:20", "A-04.03", "ThS. Võ Minh Trí"),
                    ScheduleSession("CMP3051", "Kiến trúc & Thiết kế phần mềm", "02", d6.format(ddMMyyyy), 6, 4, 3, "09:20", "11:35", "E2-06.04", "TS. Đặng Hữu Phúc"),
                    ScheduleSession("CMP3018", "TH Trí tuệ nhân tạo ứng dụng", "03", d7.format(ddMMyyyy), 7, 7, 3, "12:30", "14:45", "E1-11.01 (Lab)", "PGS.TS. Phạm Quốc Bảo"),
                ),
            )
        }
        return result
    }

    fun demoExams(): List<ExamItem> {
        val today = LocalDate.now()
        val e1 = today.plusDays(4)
        val e2 = today.plusDays(9)
        val e3 = today.plusDays(13)
        val e4 = today.plusDays(19)
        return listOf(
            ExamItem("20252", "HK2 — 2025-2026", "CMP3025", "Lập trình ứng dụng di động", e1.format(ddMMyyyy), e1.format(yyyyMMdd), "07:30", "E1-06.02", "Thực hành phòng máy", "90 phút", 4),
            ExamItem("20252", "HK2 — 2025-2026", "CMP3018", "Trí tuệ nhân tạo ứng dụng", e2.format(ddMMyyyy), e2.format(yyyyMMdd), "09:30", "B-09.04", "Trắc nghiệm + Tự luận", "75 phút", 9),
            ExamItem("20252", "HK2 — 2025-2026", "CMP3042", "An toàn bảo mật hệ thống", e3.format(ddMMyyyy), e3.format(yyyyMMdd), "13:30", "E2-04.01", "Trắc nghiệm", "60 phút", 13),
            ExamItem("20252", "HK2 — 2025-2026", "ECO2011", "Đổi mới sáng tạo & Khởi nghiệp", e4.format(ddMMyyyy), e4.format(yyyyMMdd), "15:30", "A-05.02", "Vấn đáp / Đồ án", "60 phút", 19),
        )
    }

    fun demoGrades(): List<SemesterGrades> = listOf(
        SemesterGrades(
            semesterKey = "20251",
            semesterName = "Học kỳ 1 — 2025-2026",
            semesterGpa4 = 3.52,
            cumulativeGpa4 = 3.44,
            earnedCredits = 17,
            cumulativeCredits = 86,
            courses = listOf(
                CourseGrade("CMP3010", "Công nghệ phần mềm", 3, "8.5", "9.0", "8.8", 8.8, 4.0, "A"),
                CourseGrade("CMP3014", "Mạng máy tính nâng cao", 3, "8.0", "8.2", "7.8", 8.0, 3.5, "B+"),
                CourseGrade("CMP3021", "Cơ sở dữ liệu phân tán", 3, "9.0", "8.5", "8.6", 8.7, 4.0, "A"),
                CourseGrade("CMP3033", "Phân tích thiết kế giải thuật", 3, "6.5", "7.0", "6.2", 6.5, 2.5, "C+"),
                CourseGrade("CMP3040", "Lập trình Web nâng cao", 3, "9.0", "9.5", "9.0", 9.1, 4.0, "A"),
                CourseGrade("ENG2012", "Tiếng Anh chuyên ngành CNTT", 2, "8.0", "8.0", "7.6", 7.8, 3.0, "B"),
            ),
        ),
        SemesterGrades(
            semesterKey = "20242",
            semesterName = "Học kỳ 2 — 2024-2025",
            semesterGpa4 = 3.35,
            cumulativeGpa4 = 3.41,
            earnedCredits = 16,
            cumulativeCredits = 69,
            courses = listOf(
                CourseGrade("CMP2012", "Cấu trúc dữ liệu & Giải thuật", 4, "8.5", "8.8", "8.5", 8.6, 4.0, "A"),
                CourseGrade("CMP2019", "Hệ điều hành", 3, "7.0", "7.5", "7.2", 7.2, 3.0, "B"),
                CourseGrade("CMP2028", "Lập trình hướng đối tượng", 3, "9.0", "9.0", "8.8", 8.9, 4.0, "A"),
                CourseGrade("MAT2014", "Xác suất thống kê", 3, "5.5", "5.0", "5.2", 5.2, 1.5, "D+"),
                CourseGrade("CMP2031", "Cơ sở dữ liệu", 3, "8.5", "8.0", "8.2", 8.2, 3.5, "B+"),
            ),
        ),
    )

    fun demoSemesters(): List<SemesterOption> = listOf(
        SemesterOption("20252", "Học kỳ 2 — 2025-2026"),
        SemesterOption("20251", "Học kỳ 1 — 2025-2026"),
    )

    fun demoCourseSections(): List<CourseSection> = listOf(
        CourseSection("demo_cmp3025", "20252", "CMP3025", "Lập trình ứng dụng di động", "02", "3", "TS. Trần Văn An", "E1-05.04", "Thứ 2 (Tiết 1–3) • Thứ 5 (Tiết 1–3)"),
        CourseSection("demo_cmp3018", "20252", "CMP3018", "Trí tuệ nhân tạo ứng dụng", "03", "3", "PGS.TS. Phạm Quốc Bảo", "E1-07.01", "Thứ 3 (Tiết 4–6) • Thứ 7 (Tiết 7–9)"),
        CourseSection("demo_cmp3042", "20252", "CMP3042", "An toàn bảo mật hệ thống thông tin", "01", "3", "ThS. Nguyễn Thị Lan", "B-08.05", "Thứ 4 (Tiết 7–9)"),
        CourseSection("demo_cmp3051", "20252", "CMP3051", "Kiến trúc & Thiết kế phần mềm", "02", "3", "TS. Đặng Hữu Phúc", "E2-06.04", "Thứ 6 (Tiết 4–6)"),
        CourseSection("demo_eco2011", "20252", "ECO2011", "Đổi mới sáng tạo & Tư duy khởi nghiệp", "04", "3", "ThS. Võ Minh Trí", "A-04.03", "Thứ 5 (Tiết 10–12)"),
    )

    fun demoAttendanceLogs(): List<AttendanceLogItem> = listOf(
        AttendanceLogItem("09/11/2026", "Tiết 1–3", "Có mặt", isPresent = true, isAbsent = false),
        AttendanceLogItem("16/11/2026", "Tiết 1–3", "Có mặt", isPresent = true, isAbsent = false),
        AttendanceLogItem("23/11/2026", "Tiết 1–3", "Có mặt", isPresent = true, isAbsent = false),
        AttendanceLogItem("30/11/2026", "Tiết 1–3", "Vắng có phép", isPresent = false, isAbsent = true),
        AttendanceLogItem("07/12/2026", "Tiết 1–3", "Có mặt", isPresent = true, isAbsent = false),
        AttendanceLogItem("14/12/2026", "Tiết 1–3", "Có mặt", isPresent = true, isAbsent = false),
    )

    fun demoClassStudents(): List<ClassStudent> = listOf(
        ClassStudent("2380601234", "Nguyễn Minh Khôi", "23DTHA2"),
        ClassStudent("2380601088", "Trần Gia Bảo", "23DTHA2"),
        ClassStudent("2380601142", "Lê Ngọc Hân", "23DTHA2"),
        ClassStudent("2380601195", "Phạm Hoàng Phúc", "23DTHA2"),
        ClassStudent("2380601260", "Võ Thanh Thảo", "23DTHA2"),
        ClassStudent("2380601311", "Đỗ Quang Huy", "23DTHA2"),
    )
}
