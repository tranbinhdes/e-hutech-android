package vn.ehutech.pro.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import vn.ehutech.pro.MainActivity
import vn.ehutech.pro.R
import vn.ehutech.pro.data.local.CryptoVault
import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.repository.HutechRepository
import vn.ehutech.pro.domain.AcademicAnalyzer
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class EhutechWidgetSmallProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        EhutechWidgetUpdater.updateSmall(context, appWidgetManager, appWidgetIds)
    }
}

class EhutechWidgetMediumProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        EhutechWidgetUpdater.updateMedium(context, appWidgetManager, appWidgetIds)
    }
}

class EhutechWidgetLargeProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        EhutechWidgetUpdater.updateLarge(context, appWidgetManager, appWidgetIds)
    }
}

object EhutechWidgetUpdater {
    const val EXTRA_WIDGET_ACTION = "widget_action"
    const val ACTION_OPEN_QR = "open_qr"
    const val ACTION_OPEN_ATTENDANCE = "open_attendance"
    const val ACTION_OPEN_TKB = "open_tkb"

    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun refreshAll(context: Context) {
        runCatching {
            val mgr = AppWidgetManager.getInstance(context)
            val smallIds = mgr.getAppWidgetIds(ComponentName(context, EhutechWidgetSmallProvider::class.java))
            if (smallIds.isNotEmpty()) updateSmall(context, mgr, smallIds)

            val medIds = mgr.getAppWidgetIds(ComponentName(context, EhutechWidgetMediumProvider::class.java))
            if (medIds.isNotEmpty()) updateMedium(context, mgr, medIds)

            val largeIds = mgr.getAppWidgetIds(ComponentName(context, EhutechWidgetLargeProvider::class.java))
            if (largeIds.isNotEmpty()) updateLarge(context, mgr, largeIds)
        }
    }

    private data class WidgetSnapshot(
        val badge: String,
        val subject: String,
        val timeRoom: String,
        val countLabel: String,
        val todayLines: String,
        val nextExamLine: String,
    )

    private fun buildSnapshot(context: Context): WidgetSnapshot {
        val vault = CryptoVault(context)
        val acc = vault.getActiveAccount()
        if (acc == null) {
            return WidgetSnapshot(
                badge = "eHutech Pro",
                subject = "Chưa đăng nhập",
                timeRoom = "Nhấn để đăng nhập tài khoản HUTECH",
                countLabel = "",
                todayLines = "Nhấn để đăng nhập tài khoản HUTECH",
                nextExamLine = "",
            )
        }
        val repo = HutechRepository(vault)
        val allSessions = repo.loadCachedSchedule(acc)
        val allExams = repo.loadCachedExams(acc)

        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val todayStr = today.format(dateFmt)
        val tomorrowStr = today.plusDays(1).format(dateFmt)

        val todaySessions = allSessions.filter { it.dateStr == todayStr }.sortedBy { it.startPeriod }
        val tomorrowSessions = allSessions.filter { it.dateStr == tomorrowStr }.sortedBy { it.startPeriod }

        var badge = if (todaySessions.isNotEmpty()) "HOÀN THÀNH" else "HÔM NAY"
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
                badge = "ĐANG HỌC"
                nextSession = s
                break
            }
        }
        if (nextSession == null && tomorrowSessions.isNotEmpty()) {
            nextSession = tomorrowSessions.first()
            badge = "NGÀY MAI • ${AcademicAnalyzer.dayLabel(nextSession.dayOfWeek).uppercase()}"
        }

        val subject = nextSession?.subjectName ?: if (todaySessions.isNotEmpty()) "Đã học xong hôm nay" else "Hôm nay không có tiết"
        val timeRoom = nextSession?.let { "${it.startTime}–${it.endTime} • ${it.room}" } ?: "Nhấn để mở Thời khóa biểu"
        val countLabel = "${todaySessions.size} buổi hôm nay"

        val todayLines = when {
            todaySessions.isNotEmpty() -> todaySessions.take(4).joinToString("\n") { s ->
                "• ${s.startTime}–${s.endTime} | ${s.subjectName} (${s.room})"
            }
            tomorrowSessions.isNotEmpty() -> "Ngày mai:\n" + tomorrowSessions.take(3).joinToString("\n") { s ->
                "• ${s.startTime}–${s.endTime} | ${s.subjectName} (${s.room})"
            }
            else -> "Hôm nay và ngày mai đều trống lịch học."
        }

        val upcomingExam: ExamItem? = allExams
            .filter { it.daysUntil != null && it.daysUntil >= 0 }
            .minByOrNull { it.daysUntil ?: Long.MAX_VALUE }
        val examLine = upcomingExam?.let { ex ->
            val d = ex.daysUntil ?: 0L
            val whenStr = if (d == 0L) "Thi hôm nay" else "Còn ${d} ngày"
            "Thi: ${ex.subjectName} ($whenStr • ${ex.examDate})"
        }.orEmpty()

        return WidgetSnapshot(badge, subject, timeRoom, countLabel, todayLines, examLine)
    }

    private fun actionPendingIntent(context: Context, action: String?, reqCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (action != null) putExtra(EXTRA_WIDGET_ACTION, action)
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun updateSmall(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        val snap = buildSnapshot(context)
        ids.forEach { id ->
            val rv = RemoteViews(context.packageName, R.layout.widget_ehutech_small).apply {
                setTextViewText(R.id.widget_badge, snap.badge)
                setTextViewText(R.id.widget_subject, snap.subject)
                setTextViewText(R.id.widget_time_room, snap.timeRoom)
                setOnClickPendingIntent(R.id.widget_root, actionPendingIntent(context, ACTION_OPEN_TKB, 9001))
                setOnClickPendingIntent(R.id.widget_btn_qr, actionPendingIntent(context, ACTION_OPEN_QR, 9002))
            }
            mgr.updateAppWidget(id, rv)
        }
    }

    fun updateMedium(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        val snap = buildSnapshot(context)
        ids.forEach { id ->
            val rv = RemoteViews(context.packageName, R.layout.widget_ehutech_medium).apply {
                setTextViewText(R.id.widget_badge, snap.badge)
                setTextViewText(R.id.widget_count, snap.countLabel)
                setTextViewText(R.id.widget_subject, snap.subject)
                setTextViewText(R.id.widget_time_room, snap.timeRoom)
                setOnClickPendingIntent(R.id.widget_root, actionPendingIntent(context, ACTION_OPEN_TKB, 9011))
                setOnClickPendingIntent(R.id.widget_btn_attendance, actionPendingIntent(context, ACTION_OPEN_ATTENDANCE, 9012))
                setOnClickPendingIntent(R.id.widget_btn_qr, actionPendingIntent(context, ACTION_OPEN_QR, 9013))
            }
            mgr.updateAppWidget(id, rv)
        }
    }

    fun updateLarge(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        val snap = buildSnapshot(context)
        ids.forEach { id ->
            val rv = RemoteViews(context.packageName, R.layout.widget_ehutech_large).apply {
                setTextViewText(R.id.widget_badge, snap.badge)
                setTextViewText(R.id.widget_count, snap.countLabel)
                setTextViewText(R.id.widget_lines, snap.todayLines)
                setTextViewText(R.id.widget_exam_line, snap.nextExamLine)
                setViewVisibility(R.id.widget_exam_line, if (snap.nextExamLine.isNotBlank()) View.VISIBLE else View.GONE)
                setOnClickPendingIntent(R.id.widget_root, actionPendingIntent(context, ACTION_OPEN_TKB, 9021))
                setOnClickPendingIntent(R.id.widget_btn_attendance, actionPendingIntent(context, ACTION_OPEN_ATTENDANCE, 9022))
                setOnClickPendingIntent(R.id.widget_btn_qr, actionPendingIntent(context, ACTION_OPEN_QR, 9023))
                setOnClickPendingIntent(R.id.widget_btn_tkb, actionPendingIntent(context, ACTION_OPEN_TKB, 9024))
            }
            mgr.updateAppWidget(id, rv)
        }
    }
}
