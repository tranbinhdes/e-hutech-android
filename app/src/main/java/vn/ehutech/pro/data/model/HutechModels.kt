package vn.ehutech.pro.data.model

data class CampusLocation(
    val name: String,
    val shortName: String,
    val address: String,
    val lat: Double,
    val lng: Double,
)

object HutechCampuses {
    val ALL: List<CampusLocation> = listOf(
        CampusLocation(
            name = "Sai Gon Campus",
            shortName = "Sài Gòn (ĐBP)",
            address = "475A Điện Biên Phủ, Bình Thạnh",
            lat = 10.8021417,
            lng = 106.7149192,
        ),
        CampusLocation(
            name = "Thu Duc Campus",
            shortName = "Thủ Đức (Khu E)",
            address = "Khu Công nghệ cao, TP. Thủ Đức",
            lat = 10.8550845,
            lng = 106.7853143,
        ),
        CampusLocation(
            name = "Ung Van Khiem Campus",
            shortName = "Ung Văn Khiêm",
            address = "31/36 Ung Văn Khiêm, Bình Thạnh",
            lat = 10.8098001,
            lng = 106.714906,
        ),
        CampusLocation(
            name = "Hitech Park Campus",
            shortName = "Hitech Park (Khu R)",
            address = "Lô E1, Khu CNC, TP. Thủ Đức",
            lat = 10.8408075,
            lng = 106.8088987,
        ),
        CampusLocation(
            name = "Medical Campus",
            shortName = "Medical (Y Dược)",
            address = "276–282 Điện Biên Phủ, Bình Thạnh",
            lat = 10.7990696,
            lng = 106.7067423,
        ),
    )

    fun findByName(name: String?): CampusLocation =
        ALL.firstOrNull { it.name == name } ?: ALL.first()
}

data class SavedAccount(
    val username: String,
    val password: String,
    val deviceUuid: String,
    val token: String,
    val fullName: String,
    val email: String = "",
    val phone: String = "",
    val classCode: String = "",
    val faculty: String = "",
    val major: String = "",
    val cohort: String = "",
    val isDemo: Boolean = false,
)

data class ScheduleSession(
    val subjectCode: String,
    val subjectName: String,
    val group: String,
    val dateStr: String,       // dd/MM/yyyy
    val dayOfWeek: Int,        // 2..8 (T2..CN)
    val startPeriod: Int,
    val numPeriods: Int,
    val startTime: String,     // HH:mm
    val endTime: String,       // HH:mm
    val room: String,
    val lecturer: String = "",
    val lecturers: List<String> = emptyList(),
    val credits: String = "",
)

data class ExamItem(
    val semesterKey: String,
    val semesterName: String,
    val subjectCode: String,
    val subjectName: String,
    val examDate: String,      // dd/MM/yyyy
    val isoDate: String,       // yyyy-MM-dd
    val examTime: String,
    val room: String,
    val format: String,
    val durationMinutes: String,
    val daysUntil: Long? = null,
)

data class CourseGrade(
    val subjectCode: String,
    val subjectName: String,
    val credits: Int,
    val kt1: String,
    val kt2: String,
    val finalExam: String,
    val score10: Double?,
    val score4: Double?,
    val letterGrade: String,
)

data class SemesterGrades(
    val semesterKey: String,
    val semesterName: String,
    val semesterGpa4: Double?,
    val cumulativeGpa4: Double?,
    val earnedCredits: Int,
    val cumulativeCredits: Int,
    val courses: List<CourseGrade>,
)

data class RetakeRoiItem(
    val subjectName: String,
    val credits: Int,
    val currentScore4: Double,
    val letterGrade: String,
    val gpaGainIfA: Double,
)

data class GpaAnalysis(
    val cumulativeGpa4: Double,
    val cumulativeGpa10: Double,
    val earnedCredits: Int,
    val totalCourses: Int,
    val gradedCoursesCount: Int = 0,
    val inProgressCourses: List<CourseGrade> = emptyList(),
    val classification: String,
    val scholarshipSummary: String,
    val semesters: List<SemesterGrades>,
    val lowCourses: List<CourseGrade>,
    val retakeRoi: List<RetakeRoiItem>,
)

data class WhatIfResult(
    val requiredGpa: Double?,
    val feasible: Boolean,
    val maxPossibleGpa: Double?,
    val message: String,
)

data class SemesterOption(
    val code: String,
    val name: String,
)

data class CourseSection(
    val keyCheck: String,
    val semesterCode: String,
    val subjectCode: String,
    val subjectName: String,
    val group: String,
    val credits: String,
    val lecturer: String,
    val room: String,
    val scheduleText: String,
)

data class AttendanceLogItem(
    val date: String,
    val period: String,
    val status: String,        // Có mặt / Vắng / Chưa điểm danh
    val isPresent: Boolean,
    val isAbsent: Boolean,
)

data class ClassStudent(
    val mssv: String,
    val fullName: String,
    val classCode: String,
)

data class PortalNotice(
    val categoryKey: String,
    val categoryName: String,
    val title: String,
    val url: String,
    val dateStr: String = "",
)

data class ReminderSettings(
    // Nhóm ưu tiên tác động trực tiếp hằng ngày (Mặc định BẬT)
    val enabled: Boolean = true,
    val minutesBefore: Int = 30,             // 15, 30, 60
    val dailyBriefEnabled: Boolean = true,
    val dailyBriefHour: Int = 6,
    val dailyBriefMinute: Int = 0,
    val examReminderEnabled: Boolean = true, // Nhắc lịch thi trước 3 ngày / 1 ngày / sáng thi
    val urgentAcademicNews: Boolean = true,  // Đào tạo, ĐKHP & Học phí (tác động trực tiếp)

    // Nhóm thông báo bổ sung (Mặc định TẮT — sinh viên tự bật khi cần)
    val facultyNews: Boolean = false,        // Tin riêng Khoa / Viện
    val ctsvScholarshipNews: Boolean = false,// CTSV, ĐRL & Học bổng
    val activitiesSv5tNews: Boolean = false, // Hoạt động SV & SV5T
    val graduationNews: Boolean = false,     // Tốt nghiệp, Chứng chỉ & Học vụ
)

data class ApiHealthMetrics(
    val reachable: Boolean = true,
    val latencyMs: Long = 0L,
    val statusCode: Int = 200,
    val circuitState: String = "CLOSED",
    val totalRequests: Int = 0,
    val failedRequests: Int = 0,
    val reauthCount: Int = 0,
)

data class DrlEstimate(
    val estimatedScore: Int,
    val gpaPoints: Int,
    val activityPoints: Int,
    val basePoints: Int,
    val gapTo80: Int,
    val gapTo90: Int,
    val rankLabel: String,
)

data class Sv5tEvidence(
    val id: String,
    val criterion: String,
    val title: String,
    val eventDate: String = "",
    val photoPath: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
)
