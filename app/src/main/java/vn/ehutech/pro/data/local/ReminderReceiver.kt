package vn.ehutech.pro.data.local

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import vn.ehutech.pro.MainActivity
import vn.ehutech.pro.data.model.ExamItem
import vn.ehutech.pro.data.model.ReminderSettings
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.data.remote.HutechPortalClient
import vn.ehutech.pro.data.repository.HutechRepository
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                // Tự khôi phục toàn bộ lịch nhắc (lớp, bản tin 06:00, lịch thi, tin mới) sau khi khởi động lại hoặc cập nhật app
                val vault = CryptoVault(context)
                val acc = vault.getActiveAccount()
                val settings = vault.getReminderSettings()
                if (acc != null) {
                    val repo = HutechRepository(vault)
                    val sessions = repo.loadCachedSchedule(acc)
                    val exams = repo.loadCachedExams(acc)
                    ReminderScheduler.scheduleAll(context, settings, sessions, exams)
                    vn.ehutech.pro.widget.EhutechWidgetUpdater.refreshAll(context)
                } else {
                    ReminderScheduler.cancelAll(context)
                }
                return
            }
            ACTION_DAILY_BRIEF -> {
                val vault = CryptoVault(context)
                val acc = vault.getActiveAccount()
                val settings = vault.getReminderSettings()
                if (acc != null && settings.dailyBriefEnabled) {
                    val repo = HutechRepository(vault)
                    val sessions = repo.loadCachedSchedule(acc)
                    val todayStr = LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                    val daySessions = sessions.filter { it.dateStr == todayStr }.sortedBy { it.startPeriod }
                    val briefBody = if (daySessions.isEmpty()) {
                        "Hôm nay ($todayStr) bạn không có lịch học. Chúc một ngày hiệu quả!"
                    } else {
                        val lines = daySessions.joinToString("\n") { "• ${it.startTime} ${it.subjectName} (${it.room})" }
                        "Hôm nay bạn có ${daySessions.size} buổi học:\n$lines"
                    }
                    showNotification(
                        context = context,
                        notifId = 2000,
                        channelId = CHANNEL_DAILY,
                        title = "Bản tin sáng HUTECH ($todayStr)",
                        body = briefBody,
                    )
                    // Tự đặt tiếp bản tin 06:00 cho ngày mai để lặp đều mỗi ngày
                    ReminderScheduler.scheduleNextDailyBrief(context, settings)
                    vn.ehutech.pro.widget.EhutechWidgetUpdater.refreshAll(context)
                }
                return
            }
            ACTION_CHECK_PORTAL_NEWS -> {
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        withTimeoutOrNull(8_500L) {
                            checkAndNotifyPortalNews(context)
                        }
                    } finally {
                        pendingResult.finish()
                    }
                }
                return
            }
        }

        val title = intent.getStringExtra(EXTRA_TITLE) ?: "e-HUTECH Pro"
        val body = intent.getStringExtra(EXTRA_BODY) ?: "Bạn có lịch học sắp bắt đầu."
        val notifId = intent.getIntExtra(EXTRA_NOTIF_ID, 1001)
        val channelId = intent.getStringExtra(EXTRA_CHANNEL_ID) ?: CHANNEL_DAILY
        showNotification(context, notifId, channelId, title, body)
    }

    private suspend fun checkAndNotifyPortalNews(context: Context) {
        val vault = CryptoVault(context)
        val settings = vault.getReminderSettings()
        val categories = buildList {
            if (settings.urgentAcademicNews) {
                add("daotao")
                add("dkhp")
                add("taichinh")
            }
            if (settings.facultyNews) add("faculty")
            if (settings.ctsvScholarshipNews) {
                add("ctsv")
                add("hocbong")
            }
            if (settings.activitiesSv5tNews) {
                add("hoatdong")
                add("sv5t")
            }
            if (settings.graduationNews) {
                add("totnghiep")
                add("hocvu")
            }
        }
        if (categories.isEmpty()) return

        val client = HutechPortalClient()
        val seen = vault.getSeenNoticeUrls()
        val activeAcc = vault.getActiveAccount()
        val mssv = activeAcc?.username.orEmpty()
        val classCode = activeAcc?.classCode.orEmpty()
        val newlyDiscovered = mutableListOf<String>()
        var sentCount = 0

        for (cat in categories) {
            val custom = if (cat == "faculty" && mssv.isNotBlank()) {
                HutechPortalClient.facultySourceFor(mssv, classCode)
            } else {
                null
            }
            val items = client.fetchNotices(cat, forceRefresh = true, customSource = custom)
                .filterNot { it.dateStr == "Trực tuyến" || it.title.startsWith("Mở trang thông báo chính thức:") }
            if (items.isEmpty()) continue

            // Lần đầu tiên: đánh dấu đã biết để không spam loạt tin cũ
            if (seen.isEmpty()) {
                newlyDiscovered.addAll(items.map { it.url })
                continue
            }

            val fresh = items.firstOrNull { it.url !in seen }
            if (fresh != null) {
                newlyDiscovered.add(fresh.url)
                if (sentCount < 2) {
                    val ch = if (cat in setOf("daotao", "dkhp", "taichinh")) CHANNEL_DAILY else CHANNEL_OPTIONAL
                    showNotification(
                        context = context,
                        notifId = 3100 + cat.hashCode().and(0xFF),
                        channelId = ch,
                        title = "Thông báo mới • ${fresh.categoryName}",
                        body = fresh.title,
                    )
                    sentCount++
                }
            }
        }
        if (newlyDiscovered.isNotEmpty()) {
            vault.markNoticeUrlsSeen(newlyDiscovered)
        }
    }

    companion object {
        const val CHANNEL_DAILY = "ehutech_daily_priority"
        const val CHANNEL_OPTIONAL = "ehutech_optional_news"
        const val ACTION_CHECK_PORTAL_NEWS = "vn.ehutech.pro.ACTION_CHECK_PORTAL_NEWS"
        const val ACTION_DAILY_BRIEF = "vn.ehutech.pro.ACTION_DAILY_BRIEF"
        const val EXTRA_TITLE = "title"
        const val EXTRA_BODY = "body"
        const val EXTRA_NOTIF_ID = "notif_id"
        const val EXTRA_CHANNEL_ID = "channel_id"

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_DAILY,
                        "Ưu tiên hằng ngày (Lịch học, Thi, ĐKHP/Học phí)",
                        NotificationManager.IMPORTANCE_HIGH,
                    ).apply {
                        description = "Nhắc trước giờ học, bản tin sáng 06:00, lịch thi và thông báo học vụ quan trọng"
                    },
                )
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_OPTIONAL,
                        "Thông báo tùy chọn (Khoa, CTSV, Hoạt động, SV5T)",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = "Thông báo phụ theo tùy chọn bật/tắt của sinh viên"
                    },
                )
            }
        }

        fun showNotification(
            context: Context,
            notifId: Int,
            channelId: String,
            title: String,
            body: String,
        ) {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(
                    if (channelId == CHANNEL_DAILY) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT,
                )
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(notifId, notification)
        }
    }
}

object ReminderScheduler {
    private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun scheduleAll(
        context: Context,
        settings: ReminderSettings,
        sessions: List<ScheduleSession>,
        exams: List<ExamItem> = emptyList(),
    ) {
        ReminderReceiver.ensureChannels(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        // Hủy các lịch cũ trong dải 2000..2060
        for (id in 2000..2060) {
            cancelAlarm(context, alarmManager, id)
        }

        val now = LocalDateTime.now()

        // 1. Nhắc trước giờ học (15/30/60p)
        if (settings.enabled) {
            val upcoming = sessions.mapNotNull { session ->
                runCatching {
                    val d = LocalDate.parse(session.dateStr, dateFmt)
                    val t = LocalTime.parse(session.startTime.take(5), timeFmt)
                    val trigger = LocalDateTime.of(d, t).minusMinutes(settings.minutesBefore.toLong())
                    if (trigger.isAfter(now)) session to trigger else null
                }.getOrNull()
            }.sortedBy { it.second }.take(20)

            upcoming.forEachIndexed { idx, (session, triggerTime) ->
                scheduleOne(
                    context = context,
                    alarmManager = alarmManager,
                    requestCode = 2001 + idx,
                    triggerAtMs = triggerTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    title = "Sắp vào lớp (${settings.minutesBefore} phút nữa)",
                    body = "${session.subjectName} • ${session.startTime}-${session.endTime} • Phòng ${session.room}",
                )
            }
        }

        // 2. Bản tin sáng 06:00 (tự lặp hằng ngày qua ACTION_DAILY_BRIEF)
        cancelAlarm(context, alarmManager, 2000, ReminderReceiver.ACTION_DAILY_BRIEF)
        if (settings.dailyBriefEnabled) {
            scheduleNextDailyBrief(context, settings)
        }

        // 3. Nhắc lịch thi (lọc kỳ thi chưa diễn ra trước khi lấy 10 kỳ thi gần nhất)
        if (settings.examReminderEnabled) {
            val today = LocalDate.now()
            var examReqCode = 2030
            exams
                .mapNotNull { exam ->
                    val d = runCatching { LocalDate.parse(exam.examDate, dateFmt) }.getOrNull()
                    if (d != null && !d.isBefore(today)) exam to d else null
                }
                .sortedBy { it.second }
                .take(10)
                .forEach { (exam, examDate) ->
                    val triggers = listOf(
                        examDate.minusDays(3).atTime(20, 0) to "Còn 3 ngày tới kỳ thi: ${exam.subjectName}",
                        examDate.minusDays(1).atTime(20, 0) to "Ngày mai thi: ${exam.subjectName} (${exam.examTime} • ${exam.room})",
                        examDate.atTime(6, 15) to "Hôm nay thi: ${exam.subjectName} lúc ${exam.examTime} tại ${exam.room}",
                    )
                    triggers.forEach { (dt, msg) ->
                        if (dt.isAfter(now) && examReqCode <= 2059) {
                            scheduleOne(
                                context = context,
                                alarmManager = alarmManager,
                                requestCode = examReqCode++,
                                triggerAtMs = dt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                                title = "Nhắc lịch thi HUTECH",
                                body = msg,
                            )
                        }
                    }
                }
        }

        // 4. Quét tin tức Web HUTECH định kỳ theo các kênh người dùng đang BẬT
        schedulePortalCheck(context, settings)
    }

    fun schedulePortalCheck(context: Context, settings: ReminderSettings) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val anyNewsEnabled = settings.urgentAcademicNews || settings.facultyNews ||
            settings.ctsvScholarshipNews || settings.activitiesSv5tNews || settings.graduationNews

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_CHECK_PORTAL_NEWS
        }
        val pi = PendingIntent.getBroadcast(
            context,
            2099,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        alarmManager.cancel(pi)
        if (anyNewsEnabled) {
            val intervalMs = AlarmManager.INTERVAL_HALF_DAY / 4 // ~3 giờ/lần, tiết kiệm pin
            runCatching {
                alarmManager.setInexactRepeating(
                    AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + 30 * 60 * 1000L,
                    intervalMs,
                    pi,
                )
            }
        }
    }

    fun scheduleNextDailyBrief(context: Context, settings: ReminderSettings) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = LocalDateTime.now()
        var nextBrief = LocalDateTime.of(
            LocalDate.now(),
            LocalTime.of(settings.dailyBriefHour, settings.dailyBriefMinute),
        )
        if (!nextBrief.isAfter(now)) nextBrief = nextBrief.plusDays(1)
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_DAILY_BRIEF
        }
        val pi = PendingIntent.getBroadcast(
            context,
            2000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactCompat(
            alarmManager,
            nextBrief.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            pi,
        )
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        for (id in 2000..2060) {
            cancelAlarm(context, alarmManager, id)
        }
        cancelAlarm(context, alarmManager, 2000, ReminderReceiver.ACTION_DAILY_BRIEF)
        cancelAlarm(context, alarmManager, 2099, ReminderReceiver.ACTION_CHECK_PORTAL_NEWS)
    }

    private fun scheduleOne(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        triggerAtMs: Long,
        title: String,
        body: String,
    ) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra(ReminderReceiver.EXTRA_TITLE, title)
            putExtra(ReminderReceiver.EXTRA_BODY, body)
            putExtra(ReminderReceiver.EXTRA_NOTIF_ID, requestCode)
            putExtra(ReminderReceiver.EXTRA_CHANNEL_ID, ReminderReceiver.CHANNEL_DAILY)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        scheduleExactCompat(alarmManager, triggerAtMs, pi)
    }

    private fun scheduleExactCompat(alarmManager: AlarmManager, triggerAtMs: Long, pi: PendingIntent) {
        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        }.onFailure {
            runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi) }
        }
    }

    private fun cancelAlarm(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        action: String? = null,
    ) {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            if (action != null) this.action = action
        }
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pi != null) {
            alarmManager.cancel(pi)
            pi.cancel()
        }
    }
}
