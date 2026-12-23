package vn.ehutech.pro.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import vn.ehutech.pro.MainActivity
import vn.ehutech.pro.R
import vn.ehutech.pro.data.local.CryptoVault
import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.repository.HutechRepository
import vn.ehutech.pro.domain.AcademicAnalyzer
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

enum class WidgetTier { SMALL, MEDIUM, LARGE }

abstract class BaseEhutechWidgetProvider(
    private val defaultTier: WidgetTier,
) : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        EhutechWidgetUpdater.updateWidgets(context, appWidgetManager, appWidgetIds, defaultTier)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        EhutechWidgetUpdater.updateSingleWidget(context, appWidgetManager, appWidgetId, newOptions, defaultTier)
    }
}

class EhutechWidgetSmallProvider : BaseEhutechWidgetProvider(WidgetTier.SMALL)
class EhutechWidgetMediumProvider : BaseEhutechWidgetProvider(WidgetTier.MEDIUM)
class EhutechWidgetLargeProvider : BaseEhutechWidgetProvider(WidgetTier.LARGE)

object EhutechWidgetUpdater {
    const val EXTRA_WIDGET_ACTION = "widget_action"
    const val ACTION_OPEN_QR = "open_qr"
    const val ACTION_OPEN_ATTENDANCE = "open_attendance"
    const val ACTION_SCAN_QR_DIRECT = "scan_qr_direct"
    const val ACTION_OPEN_TKB = "open_tkb"

    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val shortDateFmt = DateTimeFormatter.ofPattern("dd/MM")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    @Volatile
    private var cachedQrKey: String? = null
    @Volatile
    private var cachedQrBitmap: Bitmap? = null

    fun refreshAll(context: Context) {
        runCatching {
            val mgr = AppWidgetManager.getInstance(context)
            val smallIds = mgr.getAppWidgetIds(ComponentName(context, EhutechWidgetSmallProvider::class.java))
            if (smallIds.isNotEmpty()) updateWidgets(context, mgr, smallIds, WidgetTier.SMALL)

            val medIds = mgr.getAppWidgetIds(ComponentName(context, EhutechWidgetMediumProvider::class.java))
            if (medIds.isNotEmpty()) updateWidgets(context, mgr, medIds, WidgetTier.MEDIUM)

            val largeIds = mgr.getAppWidgetIds(ComponentName(context, EhutechWidgetLargeProvider::class.java))
            if (largeIds.isNotEmpty()) updateWidgets(context, mgr, largeIds, WidgetTier.LARGE)
        }
    }

    private data class WidgetSnapshot(
        val badge: String,
        val subject: String,
        val timeRoom: String,
        val lecturerLine: String,
        val countShort: String,
        val countFull: String,
        val linesHeader: String,
        val todayLinesShort: String,
        val todayLinesFull: String,
        val nextExamLine: String,
        val mssv: String,
    )

    private fun buildSnapshot(context: Context): WidgetSnapshot {
        val vault = CryptoVault(context)
        val acc = vault.getActiveAccount()
        if (acc == null) {
            return WidgetSnapshot(
                badge = "eHutech Pro",
                subject = "Chưa đăng nhập",
                timeRoom = "Nhấn để đăng nhập HUTECH",
                lecturerLine = "",
                countShort = "",
                countFull = "eHutech Pro",
                linesHeader = "LỊCH TRONG NGÀY",
                todayLinesShort = "Nhấn để đăng nhập tài khoản HUTECH",
                todayLinesFull = "Nhấn để đăng nhập tài khoản HUTECH",
                nextExamLine = "",
                mssv = "",
            )
        }
        val repo = HutechRepository(vault)
        val allSessions = repo.loadCachedSchedule(acc)
        val allExams = repo.loadCachedExams(acc)

        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val todayStr = today.format(dateFmt)
        val tomorrowStr = today.plusDays(1).format(dateFmt)
        val dayName = AcademicAnalyzer.dayLabel(if (today.dayOfWeek.value == 7) 8 else today.dayOfWeek.value + 1)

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
        val lecturerLine = nextSession?.lecturer?.takeIf { it.isNotBlank() && it != "—" }?.let { "GV: $it" }.orEmpty()
        val countShort = "${todaySessions.size} buổi"
        val countFull = "$dayName, ${today.format(shortDateFmt)} • ${todaySessions.size} buổi"

        val linesHeader = when {
            todaySessions.isNotEmpty() -> "LỊCH HÔM NAY (${todaySessions.size} BUỔI)"
            tomorrowSessions.isNotEmpty() -> "LỊCH NGÀY MAI (${tomorrowSessions.size} BUỔI)"
            else -> "LỊCH TRONG NGÀY"
        }

        fun formatLines(maxItems: Int): String = when {
            todaySessions.isNotEmpty() -> todaySessions.take(maxItems).joinToString("\n") { s ->
                "• ${s.startTime}–${s.endTime} | ${s.room} • ${s.subjectName}"
            }
            tomorrowSessions.isNotEmpty() -> tomorrowSessions.take(maxItems).joinToString("\n") { s ->
                "• ${s.startTime}–${s.endTime} | ${s.room} • ${s.subjectName}"
            }
            else -> "Hôm nay và ngày mai đều trống lịch học."
        }

        val upcomingExam: ExamItem? = allExams
            .filter { it.daysUntil != null && it.daysUntil >= 0 }
            .minByOrNull { it.daysUntil ?: Long.MAX_VALUE }
        val examLine = upcomingExam?.let { ex ->
            val d = ex.daysUntil ?: 0L
            val whenStr = if (d == 0L) "Hôm nay" else "Còn ${d} ngày"
            "Thi gần nhất: ${ex.subjectName} ($whenStr • ${ex.examDate})"
        }.orEmpty()

        return WidgetSnapshot(
            badge = badge,
            subject = subject,
            timeRoom = timeRoom,
            lecturerLine = lecturerLine,
            countShort = countShort,
            countFull = countFull,
            linesHeader = linesHeader,
            todayLinesShort = formatLines(4),
            todayLinesFull = formatLines(7),
            nextExamLine = examLine,
            mssv = acc.username.trim(),
        )
    }

    private fun getOrBuildQrBitmap(mssv: String): Bitmap? {
        if (mssv.isBlank()) return null
        if (cachedQrKey == mssv && cachedQrBitmap != null && !cachedQrBitmap!!.isRecycled) {
            return cachedQrBitmap
        }
        val sizePx = 220
        val bmp = runCatching {
            val hints = mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1,
                EncodeHintType.CHARACTER_SET to "UTF-8",
            )
            val matrix = MultiFormatWriter().encode(mssv, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        }.getOrNull()
        if (bmp != null) {
            cachedQrKey = mssv
            cachedQrBitmap = bmp
        }
        return bmp
    }

    private fun resolveTier(options: Bundle?, defaultTier: WidgetTier): Pair<WidgetTier, Boolean> {
        val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
        val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0
        if (minW <= 0 || minH <= 0) return defaultTier to false
        val tier = when {
            minW < 210 -> WidgetTier.SMALL
            minH >= 190 -> WidgetTier.LARGE
            else -> WidgetTier.MEDIUM
        }
        val isExtraTall = minH >= 260
        return tier to isExtraTall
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

    fun updateWidgets(context: Context, mgr: AppWidgetManager, ids: IntArray, defaultTier: WidgetTier) {
        val snap = buildSnapshot(context)
        val qrBitmap = getOrBuildQrBitmap(snap.mssv)
        ids.forEach { id ->
            val options = runCatching { mgr.getAppWidgetOptions(id) }.getOrNull()
            val (tier, extraTall) = resolveTier(options, defaultTier)
            val rv = buildRemoteViews(context, snap, qrBitmap, tier, extraTall)
            mgr.updateAppWidget(id, rv)
        }
    }

    fun updateSingleWidget(
        context: Context,
        mgr: AppWidgetManager,
        id: Int,
        options: Bundle,
        defaultTier: WidgetTier,
    ) {
        val snap = buildSnapshot(context)
        val qrBitmap = getOrBuildQrBitmap(snap.mssv)
        val (tier, extraTall) = resolveTier(options, defaultTier)
        val rv = buildRemoteViews(context, snap, qrBitmap, tier, extraTall)
        mgr.updateAppWidget(id, rv)
    }

    private fun buildRemoteViews(
        context: Context,
        snap: WidgetSnapshot,
        qrBitmap: Bitmap?,
        tier: WidgetTier,
        extraTall: Boolean,
    ): RemoteViews {
        return when (tier) {
            WidgetTier.SMALL -> RemoteViews(context.packageName, R.layout.widget_ehutech_small).apply {
                setTextViewText(R.id.widget_badge, snap.badge)
                setTextViewText(R.id.widget_subject, snap.subject)
                setTextViewText(R.id.widget_time_room, snap.timeRoom)
                setOnClickPendingIntent(R.id.widget_root, actionPendingIntent(context, ACTION_OPEN_TKB, 9001))
                setOnClickPendingIntent(R.id.widget_btn_attendance, actionPendingIntent(context, ACTION_SCAN_QR_DIRECT, 9003))
                setOnClickPendingIntent(R.id.widget_btn_qr, actionPendingIntent(context, ACTION_OPEN_QR, 9002))
            }

            WidgetTier.MEDIUM -> RemoteViews(context.packageName, R.layout.widget_ehutech_medium).apply {
                setTextViewText(R.id.widget_badge, snap.badge)
                setTextViewText(R.id.widget_count, snap.countShort)
                setTextViewText(R.id.widget_subject, snap.subject)
                setTextViewText(R.id.widget_time_room, snap.timeRoom)
                if (qrBitmap != null) {
                    setImageViewBitmap(R.id.widget_qr_image, qrBitmap)
                    setTextViewText(R.id.widget_qr_mssv, snap.mssv)
                } else {
                    setImageViewResource(R.id.widget_qr_image, R.drawable.ic_widget_qr_placeholder)
                    setTextViewText(R.id.widget_qr_mssv, "THẺ QR")
                }
                setOnClickPendingIntent(R.id.widget_root, actionPendingIntent(context, ACTION_OPEN_TKB, 9011))
                setOnClickPendingIntent(R.id.widget_btn_attendance, actionPendingIntent(context, ACTION_SCAN_QR_DIRECT, 9012))
                setOnClickPendingIntent(R.id.widget_btn_manual, actionPendingIntent(context, ACTION_OPEN_ATTENDANCE, 9014))
                setOnClickPendingIntent(R.id.widget_qr_container, actionPendingIntent(context, ACTION_OPEN_QR, 9013))
            }

            WidgetTier.LARGE -> RemoteViews(context.packageName, R.layout.widget_ehutech_large).apply {
                setTextViewText(R.id.widget_badge, snap.badge)
                setTextViewText(R.id.widget_count, snap.countFull)
                setTextViewText(R.id.widget_subject, snap.subject)
                setTextViewText(R.id.widget_time_room, snap.timeRoom)
                setTextViewText(R.id.widget_lecturer, snap.lecturerLine)
                setViewVisibility(R.id.widget_lecturer, if (snap.lecturerLine.isNotBlank()) View.VISIBLE else View.GONE)
                setTextViewText(R.id.widget_lines_header, snap.linesHeader)
                setTextViewText(R.id.widget_lines, if (extraTall) snap.todayLinesFull else snap.todayLinesShort)
                setTextViewText(R.id.widget_exam_line, snap.nextExamLine)
                setViewVisibility(R.id.widget_exam_line, if (snap.nextExamLine.isNotBlank()) View.VISIBLE else View.GONE)
                if (qrBitmap != null) {
                    setImageViewBitmap(R.id.widget_qr_image, qrBitmap)
                    setTextViewText(R.id.widget_qr_mssv, snap.mssv)
                } else {
                    setImageViewResource(R.id.widget_qr_image, R.drawable.ic_widget_qr_placeholder)
                    setTextViewText(R.id.widget_qr_mssv, "THẺ QR")
                }
                setOnClickPendingIntent(R.id.widget_root, actionPendingIntent(context, ACTION_OPEN_TKB, 9021))
                setOnClickPendingIntent(R.id.widget_btn_attendance, actionPendingIntent(context, ACTION_SCAN_QR_DIRECT, 9022))
                setOnClickPendingIntent(R.id.widget_btn_manual, actionPendingIntent(context, ACTION_OPEN_ATTENDANCE, 9026))
                setOnClickPendingIntent(R.id.widget_qr_container, actionPendingIntent(context, ACTION_OPEN_QR, 9023))
                setOnClickPendingIntent(R.id.widget_btn_qr, actionPendingIntent(context, ACTION_OPEN_QR, 9025))
                setOnClickPendingIntent(R.id.widget_btn_tkb, actionPendingIntent(context, ACTION_OPEN_TKB, 9024))
            }
        }
    }
}
