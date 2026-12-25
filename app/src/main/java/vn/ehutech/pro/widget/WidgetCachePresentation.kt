package vn.ehutech.pro.widget

import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.repository.CachedRows
import vn.ehutech.pro.domain.AcademicAnalyzer
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal data class WidgetSnapshot(
    val badge: String,
    val badgeCompact: String = badge,
    val subject: String,
    val timeRoom: String,
    val timeRoomCompact: String,
    val lecturerLine: String,
    val countShort: String,
    val countFull: String,
    val linesHeader: String,
    val todayLinesShort: String,
    val todayLinesFull: String,
    val nextExamLine: String,
    val mssv: String,
)


/** Pure presentation: unavailable cache is not a verified empty schedule. */
internal object WidgetCachePresentation {
    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val shortDateFmt = DateTimeFormatter.ofPattern("dd/MM")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun build(schedule: CachedRows<ScheduleSession>, exams: CachedRows<ExamItem>,
              now: LocalDateTime, mssv: String): WidgetSnapshot {
        // Each category has its own availability; an unreadable schedule must not hide a valid exam.
        val examLine = when (exams) {
            CachedRows.Absent -> "Chưa có dữ liệu lịch thi"
            CachedRows.Unreadable -> "Chưa đọc được lịch thi"
            is CachedRows.Available -> {
                val upcoming = exams.rows.filter { (it.daysUntil ?: -1L) >= 0L }
                    .minByOrNull { it.daysUntil ?: Long.MAX_VALUE }
                upcoming?.let { ex ->
                    val d = ex.daysUntil ?: 0L
                    val whenStr = if (d == 0L) "Hôm nay" else "Còn ${d} ngày"
                    "Lịch thi đã lưu: ${ex.subjectName} ($whenStr • ${ex.examDate})"
                } ?: "Lịch thi đã lưu: không có kỳ sắp tới"
            }
        }
        if (schedule !is CachedRows.Available) {
            val absent = schedule === CachedRows.Absent
            val message = if (absent) "Chưa có dữ liệu lịch học" else "Chưa đọc được lịch học"
            return WidgetSnapshot(
                badge = "CHƯA RÕ LỊCH", subject = message,
                timeRoom = "Mở ứng dụng để cập nhật", timeRoomCompact = "Mở app cập nhật",
                lecturerLine = "", countShort = "— buổi", countFull = "— buổi",
                linesHeader = "LỊCH TRONG NGÀY", todayLinesShort = message, todayLinesFull = message,
                nextExamLine = examLine, mssv = mssv,
            )
        }
        val allSessions = schedule.rows
        val today = now.toLocalDate()
        val todayStr = today.format(dateFmt)
        val tomorrowStr = today.plusDays(1).format(dateFmt)
        val dayName = AcademicAnalyzer.dayLabel(if (today.dayOfWeek.value == 7) 8 else today.dayOfWeek.value + 1)

        val todaySessions = allSessions.filter { it.dateStr == todayStr }.sortedBy { it.startPeriod }
        val tomorrowSessions = allSessions.filter { it.dateStr == tomorrowStr }.sortedBy { it.startPeriod }

        var badge = if (todaySessions.isNotEmpty()) "ĐÃ QUA" else "HÔM NAY"
        var nextSession: ScheduleSession? = null
        for (s in todaySessions) {
            val start = runCatching { LocalDateTime.of(today, LocalTime.parse(s.startTime.take(5), timeFmt)) }.getOrNull() ?: continue
            val end = runCatching { LocalDateTime.of(today, LocalTime.parse(s.endTime.take(5), timeFmt)) }.getOrNull() ?: continue
            if (now.isBefore(start)) {
                val mins = Duration.between(now, start).toMinutes()
                badge = if (mins >= 60) "SAU ${mins / 60}G ${mins % 60}P" else "SAU ${mins}P"
                nextSession = s
                break
            }
            if (!now.isAfter(end)) {
                badge = "ĐẾN GIỜ"
                nextSession = s
                break
            }
        }
        if (nextSession == null && tomorrowSessions.isNotEmpty()) {
            nextSession = tomorrowSessions.first()
            badge = "NGÀY MAI"
        }

        val subject = nextSession?.subjectName ?: if (todaySessions.isNotEmpty()) "Lịch hôm nay đã qua" else "Lịch lưu: hôm nay không có tiết"
        val dayPrefix = if (nextSession?.dateStr == tomorrowStr) "Mai · " else ""
        val timeRoom = nextSession?.let { "$dayPrefix${it.startTime}–${it.endTime} • ${it.room}" } ?: "Lịch đã lưu · Mở thời khóa biểu"
        val timeRoomCompact = nextSession?.let { "$dayPrefix${it.startTime} • ${it.room}" } ?: "Mở lịch đã lưu"
        val lecturerLine = nextSession?.lecturer?.takeIf { it.isNotBlank() && it != "—" }?.let { "GV: $it" }.orEmpty()
        val countShort = "${todaySessions.size} buổi"
        val countFull = "$dayName, ${today.format(shortDateFmt)} • ${todaySessions.size} buổi"

        val linesHeader = when {
            todaySessions.isNotEmpty() -> "LỊCH LƯU HÔM NAY (${todaySessions.size} BUỔI)"
            tomorrowSessions.isNotEmpty() -> "LỊCH LƯU NGÀY MAI (${tomorrowSessions.size} BUỔI)"
            else -> "LỊCH ĐÃ LƯU"
        }

        fun formatLines(maxItems: Int): String = when {
            todaySessions.isNotEmpty() -> todaySessions.take(maxItems).joinToString("\n") { s ->
                "• ${s.startTime}–${s.endTime} | ${s.room} • ${s.subjectName}"
            }
            tomorrowSessions.isNotEmpty() -> tomorrowSessions.take(maxItems).joinToString("\n") { s ->
                "• ${s.startTime}–${s.endTime} | ${s.room} • ${s.subjectName}"
            }
            else -> "Lịch đã lưu: hôm nay và ngày mai trống."
        }

        return WidgetSnapshot(
            badge = "ĐÃ LƯU · $badge",
            badgeCompact = badge,
            subject = subject,
            timeRoom = timeRoom,
            timeRoomCompact = timeRoomCompact,
            lecturerLine = lecturerLine,
            countShort = countShort,
            countFull = countFull,
            linesHeader = linesHeader,
            todayLinesShort = formatLines(4),
            todayLinesFull = formatLines(7),
            nextExamLine = examLine,
            mssv = mssv,
        )
    }

}
