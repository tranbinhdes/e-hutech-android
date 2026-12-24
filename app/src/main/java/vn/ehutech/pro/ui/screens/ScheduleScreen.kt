package vn.ehutech.pro.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.ui.AppUiState
import vn.ehutech.pro.ui.ScheduleSubTab
import vn.ehutech.pro.ui.components.BentoCard
import vn.ehutech.pro.ui.components.StatusPill
import vn.ehutech.pro.ui.theme.HutechColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs

private enum class TimetableViewMode { WEEK, SEMESTER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    state: AppUiState,
    onSelectSubTab: (ScheduleSubTab) -> Unit,
    onChangeWeek: (Int) -> Unit,
    onExportIcs: () -> Unit,
) {
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val shortDayFmt = remember { DateTimeFormatter.ofPattern("dd/MM") }
    val today = remember { LocalDate.now() }
    val targetMonday = remember(state.weekOffset) {
        today.with(DayOfWeek.MONDAY).plusWeeks(state.weekOffset.toLong())
    }
    val targetSunday = remember(targetMonday) { targetMonday.plusDays(6) }

    var viewMode by remember { mutableStateOf(TimetableViewMode.WEEK) }
    var selectedSession by remember { mutableStateOf<ScheduleSession?>(null) }

    // Tra cứu số tín chỉ & giảng viên bổ sung từ lớp học phần / bảng điểm nếu TKB API không trả
    val creditsByCode = remember(state.courseSections, state.grades) {
        buildMap<String, String> {
            state.grades.flatMap { it.courses }.forEach { c ->
                if (c.subjectCode.isNotBlank() && c.credits > 0) {
                    put(c.subjectCode.uppercase(), c.credits.toString())
                }
            }
            state.courseSections.forEach { s ->
                if (s.subjectCode.isNotBlank() && s.credits.isNotBlank()) {
                    put(s.subjectCode.uppercase(), s.credits)
                }
            }
        }
    }
    val lecturerByCode = remember(state.courseSections) {
        buildMap<String, String> {
            state.courseSections.forEach { s ->
                if (s.subjectCode.isNotBlank() && s.lecturer.isNotBlank()) {
                    put(s.subjectCode.uppercase(), s.lecturer)
                }
            }
        }
    }

    val weekSessions = remember(state.schedule, targetMonday, targetSunday) {
        state.schedule.filter { s ->
            val d = runCatching { LocalDate.parse(s.dateStr, dateFmt) }.getOrNull()
            d != null && !d.isBefore(targetMonday) && !d.isAfter(targetSunday)
        }.sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }))
    }

    val groupedWeek = remember(weekSessions, creditsByCode, lecturerByCode) {
        weekSessions
            .map { enrichSession(it, creditsByCode, lecturerByCode) }
            .groupBy { it.dayOfWeek to it.dateStr }
    }

    val semesterGroups = remember(state.schedule, creditsByCode, lecturerByCode) {
        buildSemesterSubjectBlocks(state.schedule, creditsByCode, lecturerByCode, dateFmt, shortDayFmt)
    }
    var semesterExpanded by remember { mutableStateOf(true) }
    val activeSemesterTitle = remember(state.semesters, semesterGroups) {
        state.semesters.firstOrNull()?.name?.takeIf { it.isNotBlank() }
            ?: "Học kỳ hiện tại (${semesterGroups.size} môn)"
    }

    val weekRangeLabel = remember(targetMonday, targetSunday) {
        if (targetMonday.month == targetSunday.month && targetMonday.year == targetSunday.year) {
            "${targetMonday.dayOfMonth} – ${targetSunday.format(dateFmt)}"
        } else {
            "${targetMonday.format(shortDayFmt)} – ${targetSunday.format(dateFmt)}"
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        val compactFont = LocalConfiguration.current.fontScale > 1.25f

        // Header 2 tầng gọn gàng: Tầng 1 full tiêu đề + nút xuất .ics, Tầng 2 segmented Tuần / Học kỳ / Thi (không cắt chữ ở 320dp & font200)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (state.scheduleSubTab == ScheduleSubTab.TIMETABLE) "Thời khóa biểu" else "Lịch thi",
                    style = MaterialTheme.typography.headlineMedium,
                    fontSize = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (state.scheduleSubTab == ScheduleSubTab.TIMETABLE) {
                    IconButton(onClick = onExportIcs, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = "Xuất lịch .ics",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Segmented compact full-width: Tuần | Học kỳ | Thi
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                CompactSegChip(
                    label = "Tuần",
                    selected = state.scheduleSubTab == ScheduleSubTab.TIMETABLE && viewMode == TimetableViewMode.WEEK,
                    onClick = {
                        onSelectSubTab(ScheduleSubTab.TIMETABLE)
                        viewMode = TimetableViewMode.WEEK
                    },
                    modifier = Modifier.weight(1f),
                )
                CompactSegChip(
                    label = "Học kỳ",
                    selected = state.scheduleSubTab == ScheduleSubTab.TIMETABLE && viewMode == TimetableViewMode.SEMESTER,
                    onClick = {
                        onSelectSubTab(ScheduleSubTab.TIMETABLE)
                        viewMode = TimetableViewMode.SEMESTER
                    },
                    modifier = Modifier.weight(1f),
                )
                CompactSegChip(
                    label = "Thi",
                    selected = state.scheduleSubTab == ScheduleSubTab.EXAMS,
                    onClick = { onSelectSubTab(ScheduleSubTab.EXAMS) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Thanh điều hướng tuần gọn gàng (< 21 – 27/12/2026 > | Tuần này), tự xếp 2 dòng gọn khi fontScale > 1.25f (tránh vỡ dọc)
        if (state.scheduleSubTab == ScheduleSubTab.TIMETABLE && viewMode == TimetableViewMode.WEEK) {
            if (compactFont) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onChangeWeek(state.weekOffset - 1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Tuần trước", tint = MaterialTheme.colorScheme.onBackground)
                        }
                        Text(
                            text = weekRangeLabel,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 4.dp),
                        )
                        IconButton(onClick = { onChangeWeek(state.weekOffset + 1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Tuần sau", tint = MaterialTheme.colorScheme.onBackground)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onChangeWeek(0) }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Tuần này",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onChangeWeek(state.weekOffset - 1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Tuần trước", tint = MaterialTheme.colorScheme.onBackground)
                        }
                        Text(
                            text = weekRangeLabel,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 4.dp),
                        )
                        IconButton(onClick = { onChangeWeek(state.weekOffset + 1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Tuần sau", tint = MaterialTheme.colorScheme.onBackground)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onChangeWeek(0) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Tuần này",
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
        }

        // Nội dung danh sách
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.scheduleSubTab == ScheduleSubTab.TIMETABLE) {
                if (viewMode == TimetableViewMode.WEEK) {
                    if (groupedWeek.isEmpty()) {
                        item {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Tuần này không có lịch học", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    } else {
                        groupedWeek.forEach { (dayPair, sessions) ->
                            val (dayOfWeek, dateStr) = dayPair
                            val parsedDate = runCatching { LocalDate.parse(dateStr, dateFmt) }.getOrNull()
                            val isToday = parsedDate == today
                            val shortDate = parsedDate?.format(shortDayFmt) ?: dateStr

                            item(key = "hdr_${dayOfWeek}_$dateStr") {
                                Row(
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = AcademicAnalyzer.dayLabel(dayOfWeek),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                                    )
                                    Text(
                                        text = shortDate,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (isToday) {
                                        Text(
                                            text = "• Hôm nay",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            items(
                                items = sessions,
                                key = { s -> "${s.dateStr}_${s.subjectCode}_${s.group}_${s.startPeriod}_${s.room}" },
                            ) { enriched ->
                                ClassicTimetableCard(
                                    session = enriched,
                                    onClick = { selectedSession = enriched },
                                )
                            }
                        }
                    }
                } else {
                    // Chế độ xem TKB cả Học kỳ giống e-HUTECH gốc
                    if (semesterGroups.isEmpty()) {
                        item {
                            BentoCard(modifier = Modifier.fillMaxWidth()) {
                                Text("Chưa có dữ liệu học kỳ", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    } else {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Header học kỳ có nút thu gọn/mở rộng
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { semesterExpanded = !semesterExpanded }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = activeSemesterTitle,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = if (semesterExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    if (semesterExpanded) {
                                        semesterGroups.forEachIndexed { idx, block ->
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
                                            SemesterSubjectSection(
                                                block = block,
                                                onClickSession = { selectedSession = it },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // LỊCH THI
                if (state.exams.isEmpty()) {
                    item {
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Chưa có lịch thi", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else {
                    items(
                        items = state.exams,
                        key = { e -> "${e.semesterKey}_${e.subjectCode}_${e.examDate}_${e.examTime}_${e.room}" },
                    ) { exam ->
                        val badgeColor = when {
                            exam.daysUntil == null -> MaterialTheme.colorScheme.primary
                            exam.daysUntil < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                            exam.daysUntil <= 5 -> HutechColors.Crimson
                            exam.daysUntil <= 14 -> HutechColors.Amber
                            else -> HutechColors.Emerald
                        }
                        val badgeText = when {
                            exam.daysUntil == null -> exam.examDate
                            exam.daysUntil < 0 -> "Đã thi"
                            exam.daysUntil == 0L -> "Thi hôm nay!"
                            else -> "Còn ${exam.daysUntil} ngày"
                        }
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.AutoMirrored.Rounded.EventNote, contentDescription = null, tint = badgeColor, modifier = Modifier.size(18.dp))
                                    Text("${exam.examDate} • ${exam.examTime}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = badgeColor)
                                }
                                StatusPill(badgeText, badgeColor)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(exam.subjectName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${exam.subjectCode} • Phòng ${exam.room} • ${exam.durationMinutes}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = exam.format,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheet chi tiết buổi học giống hệt ảnh mẫu
    val active = selectedSession
    if (active != null) {
        ModalBottomSheet(
            onDismissRequest = { selectedSession = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        ) {
            SessionDetailSheetContent(session = active)
        }
    }
}

private fun enrichSession(
    s: ScheduleSession,
    creditsByCode: Map<String, String>,
    lecturerByCode: Map<String, String>,
): ScheduleSession {
    val codeKey = s.subjectCode.uppercase()
    val resolvedCredits = s.credits.ifBlank { creditsByCode[codeKey].orEmpty() }
    val resolvedLecturers = if (s.lecturers.isNotEmpty()) {
        s.lecturers
    } else {
        val raw = s.lecturer.ifBlank { lecturerByCode[codeKey].orEmpty() }
        raw.split(",", ";", "\n", "|").map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }
    return s.copy(
        credits = resolvedCredits,
        lecturers = resolvedLecturers,
        lecturer = resolvedLecturers.joinToString(", "),
    )
}

@Composable
private fun ClassicTimetableCard(
    session: ScheduleSession,
    extraRightLabel: String? = null,
    onClick: () -> Unit,
) {
    val stripePalette = listOf(
        Color(0xFF9F1239), // Burgundy / Crimson
        Color(0xFF1D4ED8), // Royal Blue
        Color(0xFF047857), // Emerald
        Color(0xFFB45309), // Amber
        Color(0xFF0E7490), // Cyan/Teal
    )
    val stripeColor = stripePalette[Math.floorMod(session.subjectCode.hashCode(), stripePalette.size)]
    val endPeriod = session.startPeriod + session.numPeriods - 1
    val lecturerSummary = remember(session.lecturers, session.lecturer) {
        when {
            session.lecturers.size > 1 -> "${session.lecturers.first()} +${session.lecturers.size - 1}"
            session.lecturers.size == 1 -> session.lecturers.first()
            else -> session.lecturer
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
        ) {
            // Thanh màu nhấn dọc sát cạnh trái
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(stripeColor),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = session.subjectName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (extraRightLabel != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = extraRightLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }

                if (lecturerSummary.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Rounded.PersonOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = lecturerSummary,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Tiết ${session.startPeriod}–$endPeriod",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "• ${session.startTime}–${session.endTime}",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = session.room,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SessionDetailSheetContent(session: ScheduleSession) {
    val context = LocalContext.current
    val endPeriod = session.startPeriod + session.numPeriods - 1
    val lecturers = session.lecturers.ifEmpty {
        listOfNotNull(session.lecturer.takeIf { it.isNotBlank() })
    }
    val roomInfo = remember(session.room) { AcademicAnalyzer.parseHutechRoom(session.room) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(
            text = session.subjectCode,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = session.subjectName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(16.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                DetailRow("Thời gian", "${AcademicAnalyzer.dayLabel(session.dayOfWeek)}, ${session.dateStr}")
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                DetailRow("Giờ học", "${session.startTime} – ${session.endTime}")
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                DetailRow("Tiết", "${session.startPeriod}–$endPeriod (${session.numPeriods} tiết)")
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                DetailRow("Phòng", session.room)
                if (lecturers.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    DetailMultiLineRow("Giảng viên", lecturers)
                }
                if (session.group.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    DetailRow("Nhóm", session.group)
                }
                if (session.credits.isNotBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    DetailRow("Số tín chỉ", session.credits)
                }
            }
        }

        if (roomInfo != null) {
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${roomInfo.campusName} • ${roomInfo.detail}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = roomInfo.address,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!roomInfo.isOnline && roomInfo.lat != null && roomInfo.lng != null) {
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = {
                                val label = Uri.encode("HUTECH ${roomInfo.campusName}")
                                val geoUri = Uri.parse("geo:${roomInfo.lat},${roomInfo.lng}?q=${roomInfo.lat},${roomInfo.lng}($label)")
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, geoUri)) }
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Chỉ đường", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun DetailMultiLineRow(label: String, values: List<String>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            values.forEach { v ->
                Text(
                    text = v,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun CompactSegChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)) else null,
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

private data class SemesterScheduleRun(
    val dayOfWeek: Int,
    val startPeriod: Int,
    val numPeriods: Int,
    val room: String,
    val dateRangeLabel: String,
    val sampleSession: ScheduleSession,
)

private data class SemesterSubjectBlock(
    val subjectCode: String,
    val subjectName: String,
    val metaLine: String,
    val runs: List<SemesterScheduleRun>,
)

private fun buildSemesterSubjectBlocks(
    schedule: List<ScheduleSession>,
    creditsByCode: Map<String, String>,
    lecturerByCode: Map<String, String>,
    dateFmt: DateTimeFormatter,
    shortDayFmt: DateTimeFormatter,
): List<SemesterSubjectBlock> {
    return schedule
        .groupBy { "${it.subjectCode}_${it.group}" }
        .values
        .map { rawList ->
            val enrichedList = rawList
                .map { enrichSession(it, creditsByCode, lecturerByCode) }
                .sortedWith(
                    compareBy<ScheduleSession>(
                        { runCatching { LocalDate.parse(it.dateStr, dateFmt) }.getOrNull() ?: LocalDate.MAX },
                        { it.startPeriod },
                    ),
                )
            val first = enrichedList.first()
            val metaParts = buildList {
                add(first.subjectCode)
                if (first.group.isNotBlank()) add("Nhóm ${first.group}")
                if (first.credits.isNotBlank()) add("${first.credits} TC")
            }

            // Phân nhóm theo (Thứ, Tiết BĐ, Số tiết, Phòng) TRƯỚC khi gộp tuần liên tiếp
            // (sửa lỗi vỡ thành 20 dòng riêng khi 1 môn học ≥2 buổi/tuần như Thứ 4 + Thứ 7)
            data class SlotKey(val dayOfWeek: Int, val startPeriod: Int, val numPeriods: Int, val room: String)

            val runsWithStart = mutableListOf<Pair<LocalDate, SemesterScheduleRun>>()
            enrichedList
                .groupBy { SlotKey(it.dayOfWeek, it.startPeriod, it.numPeriods, it.room) }
                .values
                .forEach { slotSessions ->
                    val sortedSlot = slotSessions.sortedBy {
                        runCatching { LocalDate.parse(it.dateStr, dateFmt) }.getOrNull() ?: LocalDate.MAX
                    }
                    var curStartDate: LocalDate? = null
                    var curEndDate: LocalDate? = null
                    var curSample: ScheduleSession? = null

                    fun flushRun() {
                        val s = curSample ?: return
                        val d1 = curStartDate
                        val d2 = curEndDate
                        val rangeStr = if (d1 != null && d2 != null) {
                            val mon = d1.with(DayOfWeek.MONDAY)
                            val sun = d2.with(DayOfWeek.SUNDAY)
                            "${mon.format(shortDayFmt)} – ${sun.format(dateFmt)}"
                        } else {
                            s.dateStr
                        }
                        runsWithStart.add(
                            (d1 ?: LocalDate.MAX) to SemesterScheduleRun(
                                dayOfWeek = s.dayOfWeek,
                                startPeriod = s.startPeriod,
                                numPeriods = s.numPeriods,
                                room = s.room,
                                dateRangeLabel = rangeStr,
                                sampleSession = s,
                            ),
                        )
                    }

                    for (item in sortedSlot) {
                        val parsed = runCatching { LocalDate.parse(item.dateStr, dateFmt) }.getOrNull()
                        val prevEnd = curEndDate
                        val canMerge = curSample != null &&
                            parsed != null &&
                            prevEnd != null &&
                            !parsed.isAfter(prevEnd.plusDays(7))
                        if (canMerge) {
                            curEndDate = parsed
                        } else {
                            flushRun()
                            curSample = item
                            curStartDate = parsed
                            curEndDate = parsed
                        }
                    }
                    flushRun()
                }

            val runs = runsWithStart
                .sortedWith(compareBy({ it.first }, { it.second.dayOfWeek }, { it.second.startPeriod }))
                .map { it.second }

            SemesterSubjectBlock(
                subjectCode = first.subjectCode,
                subjectName = first.subjectName,
                metaLine = metaParts.joinToString(" · "),
                runs = runs,
            )
        }
        .sortedBy { it.subjectName }
}

@Composable
private fun SemesterSubjectSection(
    block: SemesterSubjectBlock,
    onClickSession: (ScheduleSession) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = block.metaLine,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = block.subjectName,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))

        block.runs.forEachIndexed { idx, run ->
            val endP = run.startPeriod + run.numPeriods - 1
            if (idx > 0) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onClickSession(run.sampleSession) }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${AcademicAnalyzer.dayLabel(run.dayOfWeek)} · Tiết ${run.startPeriod}–$endP",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = run.dateRangeLabel,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = run.room,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}
