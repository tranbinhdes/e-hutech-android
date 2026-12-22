package vn.ehutech.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.ehutech.pro.data.model.HutechCampuses
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.ui.AcademicsSubTab
import vn.ehutech.pro.ui.AppUiState
import vn.ehutech.pro.ui.ScheduleSubTab
import vn.ehutech.pro.ui.UtilitiesSubTab
import vn.ehutech.pro.ui.components.BentoCard
import vn.ehutech.pro.ui.components.SectionHeader
import vn.ehutech.pro.ui.components.StatusPill
import vn.ehutech.pro.ui.theme.HutechColors
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private data class QuickUtilityItem(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val onClick: () -> Unit,
)

@Composable
fun HomeScreen(
    state: AppUiState,
    onToggleTheme: () -> Unit,
    onRefresh: () -> Unit,
    onOpenStudentId: () -> Unit,
    onOpenAttendance: () -> Unit,
    onOpenSchedule: (ScheduleSubTab) -> Unit,
    onOpenAcademics: (AcademicsSubTab) -> Unit,
    onOpenUtilities: (UtilitiesSubTab) -> Unit,
    onToggleReminder: (Boolean) -> Unit,
    onSelectReminderMinutes: (Int) -> Unit,
) {
    val account = state.activeAccount ?: return
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val today = remember { LocalDate.now() }
    val tomorrow = remember { today.plusDays(1) }
    val todayStr = remember { today.format(dateFmt) }
    val tomorrowStr = remember { tomorrow.format(dateFmt) }

    val todaySessions = remember(state.schedule) {
        state.schedule.filter { it.dateStr == todayStr }.sortedBy { it.startPeriod }
    }
    val tomorrowSessions = remember(state.schedule) {
        state.schedule.filter { it.dateStr == tomorrowStr }.sortedBy { it.startPeriod }
    }
    val nextSessionInfo = remember(todaySessions, tomorrowSessions) {
        findNextSession(todaySessions, tomorrowSessions, dateFmt, timeFmt)
    }

    val upcomingExams14d = remember(state.exams) {
        state.exams.filter { it.daysUntil != null && it.daysUntil in 0..14 }
    }
    val nearestExam = upcomingExams14d.firstOrNull() ?: state.exams.firstOrNull { (it.daysUntil ?: -1) >= 0 }
    val campus = remember(state.preferredCampus) { HutechCampuses.findByName(state.preferredCampus) }

    val greeting = remember {
        when (LocalTime.now().hour) {
            in 5..11 -> "Chào buổi sáng"
            in 12..17 -> "Chào buổi chiều"
            else -> "Chào buổi tối"
        }
    }

    val utilities = remember(onOpenAttendance, onOpenSchedule, onOpenAcademics, onOpenUtilities) {
        listOf(
            QuickUtilityItem("Điểm danh", "Mã 4 số / QR", Icons.Rounded.QrCodeScanner, HutechColors.CobaltDark, onOpenAttendance),
            QuickUtilityItem("TKB Tuần", "Xuất .ics", Icons.Rounded.CalendarMonth, HutechColors.Sky) { onOpenSchedule(ScheduleSubTab.TIMETABLE) },
            QuickUtilityItem("Bảng điểm", "Xuất Excel", Icons.Rounded.School, HutechColors.Emerald) { onOpenAcademics(AcademicsSubTab.GRADES) },
            QuickUtilityItem("GPA What-If", "ROI cải thiện", Icons.Rounded.AutoGraph, HutechColors.GoldDark) { onOpenAcademics(AcademicsSubTab.GPA) },
            QuickUtilityItem("Lịch thi", "Đếm ngược", Icons.Rounded.EventNote, HutechColors.Crimson) { onOpenSchedule(ScheduleSubTab.EXAMS) },
            QuickUtilityItem("Học phần", "DS lớp & ĐD", Icons.Rounded.Groups, Color(0xFF06B6D4)) { onOpenAcademics(AcademicsSubTab.COURSES) },
            QuickUtilityItem("Thông báo", "Web HUTECH", Icons.Rounded.Campaign, HutechColors.Amber) { onOpenUtilities(UtilitiesSubTab.NOTICES) },
            QuickUtilityItem("SV5T & ĐRL", "Ước tính điểm", Icons.Rounded.EmojiEvents, Color(0xFF22C55E)) { onOpenUtilities(UtilitiesSubTab.SV5T) },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Header Sinh viên + Trạng thái API + Nút Thẻ SV & Theme
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = greeting,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (account.isDemo) {
                            StatusPill("DEMO", HutechColors.GoldDark)
                        } else {
                            val pingLabel = if (state.healthMetrics.reachable) "${state.healthMetrics.latencyMs}ms" else "Offline"
                            StatusPill(pingLabel, if (state.healthMetrics.reachable) HutechColors.Emerald else HutechColors.Amber)
                        }
                    }
                    Text(
                        text = account.fullName,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(account.username)
                            if (account.classCode.isNotBlank()) append(" • ${account.classCode}")
                            if (account.faculty.isNotBlank()) append(" • ${account.faculty}")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallHeaderIconButton(Icons.Rounded.Badge, "Thẻ SV số", onOpenStudentId)
                    SmallHeaderIconButton(
                        if (state.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        "Đổi giao diện",
                        onToggleTheme,
                    )
                    SmallHeaderIconButton(Icons.Rounded.Refresh, "Làm mới", onRefresh)
                }
            }
        }

        // 2. Hero Card — Tiết học tiếp theo / Hôm nay + Nút Điểm Danh 1 Chạm
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF0A2A66), Color(0xFF0057D9), Color(0xFF14429E)),
                        ),
                    )
                    .padding(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = nextSessionInfo.badge,
                                color = HutechColors.GoldDark,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        Text(
                            text = "${todaySessions.size} buổi hôm nay",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    val next = nextSessionInfo.session
                    if (next != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = next.subjectName,
                                color = Color.White,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${next.startTime} – ${next.endTime}  •  Phòng ${next.room}  •  Tiết ${next.startPeriod}–${next.startPeriod + next.numPeriods - 1}",
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            if (next.lecturer.isNotBlank()) {
                                Text(
                                    text = "GV: ${next.lecturer}",
                                    color = Color.White.copy(alpha = 0.75f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Hôm nay không có tiết học",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = onOpenAttendance,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF0A2A66),
                            ),
                            modifier = Modifier.weight(1f).height(44.dp),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Điểm danh ngay", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onOpenStudentId),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Icon(Icons.Rounded.Badge, contentDescription = null, tint = HutechColors.GoldDark, modifier = Modifier.size(17.dp))
                                Text("QR Thư viện", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        // 3. Bento Metric Row (2 cột: GPA Tích lũy + Lịch thi sắp tới)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val gpa = state.gpaAnalysis
                BentoCard(
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenAcademics(AcademicsSubTab.GPA) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("GPA Tích lũy", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(Icons.Rounded.AutoGraph, contentDescription = null, tint = HutechColors.Emerald, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = gpa?.let { "%.2f".format(it.cumulativeGpa4) } ?: "—",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPill(
                            text = gpa?.classification ?: "Chưa tải",
                            color = if ((gpa?.cumulativeGpa4 ?: 0.0) >= 3.2) HutechColors.Emerald else HutechColors.GoldDark,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${gpa?.earnedCredits ?: 0} tín chỉ đạt",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                BentoCard(
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenSchedule(ScheduleSubTab.EXAMS) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Lịch thi 14 ngày", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(Icons.Rounded.EventNote, contentDescription = null, tint = HutechColors.Crimson, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${upcomingExams14d.size} môn",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (nearestExam != null) {
                        StatusPill(
                            text = "Còn ${nearestExam.daysUntil ?: 0} ngày",
                            color = if ((nearestExam.daysUntil ?: 99) <= 5) HutechColors.Crimson else HutechColors.Amber,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = nearestExam.subjectName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        StatusPill("An toàn", HutechColors.Emerald)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Chưa có lịch thi gần",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 4. Lưới 8 Tiện Ích Cần Dùng Nhất Ngay Trên Trang Chủ (4x2)
        item {
            SectionHeader(title = "Tiện ích nhanh 1 chạm")
            Spacer(Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                utilities.chunked(4).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { util ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable(onClick = util.onClick),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(util.tint.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(util.icon, contentDescription = util.title, tint = util.tint, modifier = Modifier.size(21.dp))
                                    }
                                    Text(
                                        text = util.title,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Card Nhắc Lịch Thông Minh & Cơ Sở Mặc Định
        item {
            BentoCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(HutechColors.GoldDark.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = HutechColors.GoldDark, modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text("Nhắc lịch & Bản tin 06:00", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Nhắc trước ${state.reminderSettings.minutesBefore} phút • ${campus.shortName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = state.reminderSettings.enabled,
                        onCheckedChange = onToggleReminder,
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(15, 30, 60).forEach { mins ->
                        val active = state.reminderSettings.minutesBefore == mins
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectReminderMinutes(mins) },
                        ) {
                            Text(
                                text = "${mins}p trước",
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenUtilities(UtilitiesSubTab.SYSTEM) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("Đổi cơ sở", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // 6. Lịch học hôm nay (Timeline nhanh)
        if (todaySessions.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Lịch học hôm nay ($todayStr)",
                    actionLabel = "Cả tuần",
                    onAction = { onOpenSchedule(ScheduleSubTab.TIMETABLE) },
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    todaySessions.forEach { session ->
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${session.startTime} – ${session.endTime}",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                    )
                                    Text(
                                        text = session.subjectName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Mã HP: ${session.subjectCode} • Tiết ${session.startPeriod}–${session.startPeriod + session.numPeriods - 1}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(session.room, HutechColors.CobaltDark)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallHeaderIconButton(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.size(40.dp),
    ) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = desc, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
        }
    }
}

private data class NextSessionInfo(
    val badge: String,
    val session: ScheduleSession?,
)

private fun findNextSession(
    todaySessions: List<ScheduleSession>,
    tomorrowSessions: List<ScheduleSession>,
    dateFmt: DateTimeFormatter,
    timeFmt: DateTimeFormatter,
): NextSessionInfo {
    val now = LocalDateTime.now()
    for (s in todaySessions) {
        val d = runCatching { LocalDate.parse(s.dateStr, dateFmt) }.getOrNull() ?: continue
        val start = runCatching { LocalDateTime.of(d, LocalTime.parse(s.startTime, timeFmt)) }.getOrNull() ?: continue
        val end = runCatching { LocalDateTime.of(d, LocalTime.parse(s.endTime, timeFmt)) }.getOrNull() ?: continue
        if (now.isBefore(start)) {
            val mins = Duration.between(now, start).toMinutes()
            val label = if (mins >= 60) "Bắt đầu sau ${mins / 60}g ${mins % 60}p" else "Bắt đầu sau $mins phút"
            return NextSessionInfo("SẮP VÀO LỚP • $label", s)
        }
        if (!now.isAfter(end)) {
            return NextSessionInfo("ĐANG DIỄN RA NGAY BÂY GIỜ", s)
        }
    }
    val tmr = tomorrowSessions.firstOrNull()
    if (tmr != null) {
        return NextSessionInfo("NGÀY MAI • ${AcademicAnalyzer.dayLabel(tmr.dayOfWeek)}", tmr)
    }
    return NextSessionInfo("HÔM NAY THẢNH THƠI", null)
}
