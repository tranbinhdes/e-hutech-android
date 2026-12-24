package vn.ehutech.pro.data.repository

import org.json.JSONArray
import org.json.JSONObject
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.data.local.VaultCacheLoad
import vn.ehutech.pro.data.model.ScheduleSession
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

internal sealed class CachedRows<out T> {
    object Absent : CachedRows<Nothing>()
    object Unreadable : CachedRows<Nothing>()
    data class Available<T>(val rows: List<T>) : CachedRows<T>()
}

/** Only known structurally complete cache rows may claim an empty schedule. */
internal object ReminderCachePolicy {
    val scheduleDate = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
    val examDate = DateTimeFormatter.ISO_LOCAL_DATE

    private fun actualSubject(value: Any?): Boolean =
        value is String && value.isNotBlank() && value.trim() !in setOf("null", "—", "-")

    private fun period(value: Any?): Int? = when (value) {
        is Int -> value.takeIf { it in 1..15 }
        is Long -> value.takeIf { it in 1L..15L }?.toInt()
        else -> null
    }

    // Same accepted clock shape as the parser, but reject invalid ranges and trailing data.
    // Return minute precision since the existing timetable parser drops seconds.
    private val clockShape = Regex("[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?")
    private fun time(value: Any?): LocalTime? {
        if (value !is String) return null
        val text = value.trim()
        if (!clockShape.matches(text)) return null
        val parts = text.split(':').map { it.toInt() }
        return runCatching { LocalTime.of(parts[0], parts[1], parts.getOrElse(2) { 0 })
            .withSecond(0) }.getOrNull()
    }

    private fun absent(value: Any?): Boolean =
        value == null || value == JSONObject.NULL || (value is String && value.isBlank())

    private fun scheduleRow(group: JSONObject, row: JSONObject): Boolean {
        if (!actualSubject(group.opt("ten_hp"))) return false
        val startValue = row.opt("gio_bd")
        val endValue = row.opt("gio_kt")
        val start = time(startValue)
        val end = time(endValue)
        if ((!absent(startValue) && start == null) || (!absent(endValue) && end == null)) return false
        val periodValue = row.opt("tiet_bd")
        val countValue = row.opt("so_tiet")
        val p = period(periodValue)
        val n = period(countValue)
        if ((!absent(periodValue) && p == null) || (!absent(countValue) && n == null)) return false
        val validPeriods = p != null && n != null && p + n - 1 <= 15
        if (p != null && n != null && !validPeriods) return false
        if ((start == null || end == null) && !validPeriods) return false
        val resolvedStart = start ?: LocalTime.parse(AcademicAnalyzer.periodToStartTime(checkNotNull(p)))
        val resolvedEnd = end ?: LocalTime.parse(AcademicAnalyzer.periodToEndTime(checkNotNull(p), checkNotNull(n)))
        return resolvedEnd.isAfter(resolvedStart)
    }

    private fun examRow(row: JSONObject): Boolean =
        actualSubject(row.opt("ten_hp")) && time(row.opt("gio_thi")) != null

    fun <T> read(load: VaultCacheLoad, childKey: String, dateKey: String,
                 dateFormat: DateTimeFormatter, decode: (String) -> List<T>): CachedRows<T> {
        return when (load) {
            VaultCacheLoad.Absent -> CachedRows.Absent
            VaultCacheLoad.Unreadable -> CachedRows.Unreadable
            is VaultCacheLoad.Loaded -> runCatching {
                val groups = JSONArray(load.payload)
                var expected = 0
                for (i in 0 until groups.length()) {
                    val group = groups.getJSONObject(i)
                    val children = group.getJSONArray(childKey)
                    for (j in 0 until children.length()) {
                        val row = children.getJSONObject(j)
                        val date = row.opt(dateKey) as? String ?: return CachedRows.Unreadable
                        LocalDate.parse(date, dateFormat)
                        val valid = when (childKey) {
                            "chi_tiet_tkb" -> scheduleRow(group, row)
                            "lich_thi" -> examRow(row)
                            else -> false
                        }
                        if (!valid) return CachedRows.Unreadable
                        expected++
                    }
                }
                val rows = decode(load.payload)
                if (rows.size == expected) CachedRows.Available(rows) else CachedRows.Unreadable
            }.getOrDefault(CachedRows.Unreadable)
        }
    }

    fun <T> available(state: CachedRows<T>): List<T>? = when (state) {
        is CachedRows.Available -> state.rows
        else -> null
    }

    fun dailyBrief(state: CachedRows<ScheduleSession>, today: String): String = when (state) {
        CachedRows.Absent -> "Chưa có dữ liệu lịch học đã lưu. Mở ứng dụng để cập nhật."
        CachedRows.Unreadable -> "Chưa đọc được dữ liệu lịch học đã lưu. Mở ứng dụng để cập nhật."
        is CachedRows.Available -> {
            val sessions = state.rows.filter { it.dateStr == today }.sortedBy { it.startPeriod }
            if (sessions.isEmpty()) "Hôm nay ($today) bạn không có lịch học. Chúc một ngày hiệu quả!"
            else {
                val lines = sessions.joinToString("\n") { "• ${it.startTime} ${it.subjectName} (${it.room})" }
                "Hôm nay bạn có ${sessions.size} buổi học:\n$lines"
            }
        }
    }
}
