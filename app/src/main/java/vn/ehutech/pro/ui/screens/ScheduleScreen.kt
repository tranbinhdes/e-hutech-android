package vn.ehutech.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.ui.AppUiState
import vn.ehutech.pro.ui.ScheduleSubTab
import vn.ehutech.pro.ui.components.BentoCard
import vn.ehutech.pro.ui.components.StatusPill
import vn.ehutech.pro.ui.theme.HutechColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun ScheduleScreen(
    state: AppUiState,
    onSelectSubTab: (ScheduleSubTab) -> Unit,
    onChangeWeek: (Int) -> Unit,
    onExportIcs: () -> Unit,
) {
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val today = remember { LocalDate.now() }
    val targetMonday = remember(state.weekOffset) {
        today.with(DayOfWeek.MONDAY).plusWeeks(state.weekOffset.toLong())
    }
    val targetSunday = remember(targetMonday) { targetMonday.plusDays(6) }

    val weekSessions = remember(state.schedule, targetMonday, targetSunday) {
        state.schedule.filter { s ->
            val d = runCatching { LocalDate.parse(s.dateStr, dateFmt) }.getOrNull()
            d != null && !d.isBefore(targetMonday) && !d.isAfter(targetSunday)
        }.sortedWith(compareBy({ it.dayOfWeek }, { it.startPeriod }))
    }

    val groupedByDay = remember(weekSessions) {
        weekSessions.groupBy { it.dayOfWeek to it.dateStr }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Lịch học & Lịch thi", style = MaterialTheme.typography.headlineMedium)
                if (state.scheduleSubTab == ScheduleSubTab.TIMETABLE) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onExportIcs),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Xuất .ics", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Segmented Switcher
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ScheduleSegButton("Thời khóa biểu", state.scheduleSubTab == ScheduleSubTab.TIMETABLE, Modifier.weight(1f)) {
                    onSelectSubTab(ScheduleSubTab.TIMETABLE)
                }
                ScheduleSegButton("Lịch thi (${state.exams.size})", state.scheduleSubTab == ScheduleSubTab.EXAMS, Modifier.weight(1f)) {
                    onSelectSubTab(ScheduleSubTab.EXAMS)
                }
            }
        }

        if (state.scheduleSubTab == ScheduleSubTab.TIMETABLE) {
            item {
                BentoCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { onChangeWeek(state.weekOffset - 1) }) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Tuần trước")
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when {
                                    state.weekOffset == 0 -> "Tuần hiện tại"
                                    state.weekOffset > 0 -> "Tuần tới (+${state.weekOffset})"
                                    else -> "Tuần trước (${state.weekOffset})"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "${targetMonday.format(dateFmt)} – ${targetSunday.format(dateFmt)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { onChangeWeek(state.weekOffset + 1) }) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Tuần sau")
                        }
                    }
                    if (state.weekOffset != 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Quay lại tuần này",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .clickable { onChangeWeek(0) }
                                .padding(4.dp),
                        )
                    }
                }
            }

            if (groupedByDay.isEmpty()) {
                item {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Không có lịch học trong tuần này", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Bạn có thể bấm mũi tên để xem tuần trước/tuần sau hoặc làm mới dữ liệu.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                groupedByDay.forEach { (dayPair, sessions) ->
                    item {
                        val (dayOfWeek, dateStr) = dayPair
                        val isToday = dateStr == today.format(dateFmt)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Text(
                                text = "${AcademicAnalyzer.dayLabel(dayOfWeek)} • $dateStr",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                            )
                            if (isToday) StatusPill("Hôm nay", MaterialTheme.colorScheme.primary)
                        }
                    }
                    items(sessions) { s ->
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "${s.startTime} – ${s.endTime}  (Tiết ${s.startPeriod}–${s.startPeriod + s.numPeriods - 1})",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.sp,
                                    )
                                    Text(s.subjectName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "Mã HP: ${s.subjectCode}${if (s.group.isNotBlank()) " • Nhóm ${s.group}" else ""}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (s.lecturer.isNotBlank()) {
                                        Text(
                                            text = "GV: ${s.lecturer}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                StatusPill(s.room, HutechColors.CobaltDark)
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
                        Text("Chưa có lịch thi nào", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Khi Phòng Đào tạo công bố lịch thi, app sẽ tự động đếm ngược ngày thi tại đây.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(state.exams) { exam ->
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
                            text = "Mã HP: ${exam.subjectCode} • Phòng: ${exam.room} • ${exam.durationMinutes}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Hình thức: ${exam.format}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleSegButton(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
    ) {
        Text(
            text = label,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            fontSize = 13.sp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 10.dp).fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
