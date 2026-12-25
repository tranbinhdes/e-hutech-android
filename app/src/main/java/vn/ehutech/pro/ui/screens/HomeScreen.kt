package vn.ehutech.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import vn.ehutech.pro.R
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.ehutech.pro.data.model.ScheduleSession
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.ui.AcademicsSubTab
import vn.ehutech.pro.ui.AppUiState
import vn.ehutech.pro.ui.ScheduleSubTab
import vn.ehutech.pro.ui.components.BentoCard
import vn.ehutech.pro.ui.components.SectionHeader
import vn.ehutech.pro.ui.components.StatusPill
import vn.ehutech.pro.ui.theme.HutechColors
import vn.ehutech.pro.ui.theme.HutechRadius
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private data class QuickTile(
    val title: String,
    val icon: ImageVector,
    val tint: Color,
    val onClick: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: AppUiState,
    onToggleTheme: () -> Unit,
    onRefresh: () -> Unit,
    onOpenStudentId: () -> Unit,
    onOpenAttendance: () -> Unit,
    onOpenSchedule: (ScheduleSubTab) -> Unit,
    onOpenAcademics: (AcademicsSubTab) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenAppOrUrl: (List<String>, String) -> Unit = { _, url -> onOpenUrl(url) },
    onSwitchAccount: (String) -> Unit,
    onLogoutAccount: (String) -> Unit,
    onOpenAddAccount: () -> Unit,
) {
    val account = state.activeAccount ?: return
    var showAccountSwitcher by remember { mutableStateOf(false) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val timeFmt = remember { DateTimeFormatter.ofPattern("HH:mm") }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            now = LocalDateTime.now()
        }
    }
    val today = now.toLocalDate()
    val tomorrow = today.plusDays(1)
    val todayStr = today.format(dateFmt)
    val tomorrowStr = tomorrow.format(dateFmt)

    val todaySessions = remember(state.schedule, todayStr) {
        state.schedule.filter { it.dateStr == todayStr }.sortedBy { it.startPeriod }
    }
    val tomorrowSessions = remember(state.schedule, tomorrowStr) {
        state.schedule.filter { it.dateStr == tomorrowStr }.sortedBy { it.startPeriod }
    }
    val nextSessionInfo = remember(todaySessions, tomorrowSessions, now) {
        findNextSession(todaySessions, tomorrowSessions, dateFmt, timeFmt, now)
    }

    val upcomingExams14d = remember(state.exams) {
        state.exams.filter { it.daysUntil != null && it.daysUntil in 0..14 }
    }
    val gpa = state.gpaAnalysis

    val greeting = when (now.hour) {
        in 5..11 -> "Chào buổi sáng"
        in 12..17 -> "Chào buổi chiều"
        else -> "Chào buổi tối"
    }

    // Dịch vụ Cổng Sinh viên (sinhvien.hutech.edu.vn/workspace) — không trùng với thanh điều hướng dưới
    val workspaceServices = remember(onOpenUrl, onOpenAppOrUrl) {
        listOf(
            QuickTile("Học phí", Icons.Rounded.AccountBalanceWallet, HutechColors.GoldDark) { onOpenUrl("https://hocvudientu.hutech.edu.vn") },
            QuickTile("Đánh giá ĐRL", Icons.Rounded.EmojiEvents, HutechColors.Emerald) { onOpenUrl("https://sinhvien.hutech.edu.vn/workspace") },
            QuickTile("Đánh giá GV", Icons.AutoMirrored.Rounded.Assignment, HutechColors.Sky) { onOpenUrl("https://sinhvien.hutech.edu.vn/workspace") },
            QuickTile("Xác nhận SV", Icons.Rounded.VerifiedUser, HutechColors.CobaltDark) { onOpenUrl("https://sinhvien.hutech.edu.vn/workspace") },
            QuickTile("ĐKHP", Icons.Rounded.CalendarMonth, HutechColors.Amber) { onOpenUrl("https://hocvudientu.hutech.edu.vn") },
            QuickTile("LMS", Icons.Rounded.LaptopMac, Color(0xFF2563EB)) {
                onOpenAppOrUrl(
                    listOf("vn.edu.hutech.lms", "com.goamazing.hutech", "com.moodle.moodlemobile"),
                    "https://lms.hutech.edu.vn",
                )
            },
            QuickTile("Thư viện", Icons.AutoMirrored.Rounded.MenuBook, Color(0xFF06B6D4)) {
                onOpenAppOrUrl(
                    listOf("vn.edu.hutech.lib", "vn.edu.hutech.library", "com.psc.libhutech"),
                    "https://lib.hutech.edu.vn",
                )
            },
        )
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp + navBarBottom),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Header Sinh viên
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.hutech_logo_crest),
                    contentDescription = "Biểu trưng HUTECH",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(34.dp),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(HutechRadius.Compact)
                        .clickable { showAccountSwitcher = true }
                        .padding(vertical = 2.dp),
                ) {
                    Text(
                        text = greeting,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = account.fullName,
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = "Chuyển tài khoản",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallHeaderIconButton(
                        if (state.darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        "Giao diện",
                        onToggleTheme,
                    )
                    SmallHeaderIconButton(
                        icon = Icons.Rounded.Refresh,
                        desc = "Làm mới",
                        onClick = onRefresh,
                        isLoading = state.isRefreshing,
                    )
                }
            }
        }

        // 2. Hero Card: Tiết tiếp theo + Quét QR Điểm danh + QR Thư viện
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(HutechRadius.Hero)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF0A2A66), Color(0xFF0057D9), Color(0xFF14429E)),
                        ),
                    )
                    .padding(16.dp),
            ) {
                val largeFont = LocalConfiguration.current.fontScale > 1.3f
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (largeFont) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                shape = HutechRadius.Pill,
                                color = Color.White.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = nextSessionInfo.badge,
                                    color = HutechColors.GoldDark,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = "${todaySessions.size} buổi hôm nay",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = HutechRadius.Pill,
                                color = Color.White.copy(alpha = 0.16f),
                            ) {
                                Text(
                                    text = nextSessionInfo.badge,
                                    color = HutechColors.GoldDark,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = "${todaySessions.size} buổi hôm nay",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val next = nextSessionInfo.session
                    if (next != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = next.subjectName,
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${next.startTime} – ${next.endTime}  •  Phòng ${next.room}  •  Tiết ${next.startPeriod}–${next.startPeriod + next.numPeriods - 1}",
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            if (next.lecturer.isNotBlank()) {
                                Text(
                                    text = "GV: ${next.lecturer}",
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (todaySessions.isNotEmpty()) "Đã hoàn thành lịch học hôm nay" else "Hôm nay không có tiết học",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    if (largeFont) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onOpenAttendance,
                                shape = HutechRadius.Control,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF0A2A66),
                                ),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Điểm danh QR",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = HutechRadius.Control,
                                color = Color.White.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                                    .clip(HutechRadius.Control)
                                    .clickable(onClick = onOpenStudentId),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Rounded.Badge, contentDescription = null, tint = HutechColors.GoldDark, modifier = Modifier.size(17.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Thẻ QR",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onOpenAttendance,
                                shape = HutechRadius.Control,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color(0xFF0A2A66),
                                ),
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                            ) {
                                Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Điểm danh QR",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = HutechRadius.Control,
                                color = Color.White.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .clip(HutechRadius.Control)
                                    .clickable(onClick = onOpenStudentId),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Rounded.Badge, contentDescription = null, tint = HutechColors.GoldDark, modifier = Modifier.size(17.dp))
                                    Text(
                                        text = "QR",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Hàng 3 chỉ số học tập gọn (GPA • Tín chỉ • Lịch thi)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CompactMetricCard(
                    label = "GPA Hệ 4",
                    value = gpa?.let { "%.2f".format(it.cumulativeGpa4) } ?: "—",
                    sub = gpa?.classification ?: "",
                    accent = HutechColors.Emerald,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenAcademics(AcademicsSubTab.GPA) },
                )
                CompactMetricCard(
                    label = "Tín chỉ đạt",
                    value = "${gpa?.earnedCredits ?: 0}",
                    sub = if ((gpa?.inProgressCourses?.size ?: 0) > 0) "${gpa?.inProgressCourses?.size} đang học" else "Tích lũy",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenAcademics(AcademicsSubTab.GRADES) },
                )
                CompactMetricCard(
                    label = "Thi 14 ngày",
                    value = "${upcomingExams14d.size}",
                    sub = upcomingExams14d.mapNotNull { it.daysUntil }.minOrNull()?.let { "Còn ${it}n" } ?: "Trống",
                    accent = if (upcomingExams14d.isNotEmpty()) HutechColors.Crimson else HutechColors.Emerald,
                    modifier = Modifier.weight(1f),
                    onClick = { onOpenSchedule(ScheduleSubTab.EXAMS) },
                )
            }
        }

        // 4. Lịch học hôm nay (hiện ngay trên đầu nếu có tiết)
        if (todaySessions.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Lịch học hôm nay ($todayStr)",
                    actionLabel = "Cả tuần",
                    onAction = { onOpenSchedule(ScheduleSubTab.TIMETABLE) },
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    todaySessions.forEach { session ->
                        BentoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenSchedule(ScheduleSubTab.TIMETABLE) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${session.startTime} – ${session.endTime} • Tiết ${session.startPeriod}–${session.startPeriod + session.numPeriods - 1}",
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                    )
                                    Text(
                                        text = session.subjectName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                StatusPill(session.room, HutechColors.CobaltDark)
                            }
                        }
                    }
                }
            }
        }

        // 5. Không gian Sinh viên HUTECH (sinhvien.hutech.edu.vn/workspace) — 3x2
        item {
            SectionHeader(
                title = "Dịch vụ Sinh viên",
                actionLabel = "Mở Workspace",
                onAction = { onOpenUrl("https://sinhvien.hutech.edu.vn/workspace") },
            )
            Spacer(Modifier.height(2.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                workspaceServices.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowItems.forEach { tile ->
                            TileCard(tile, Modifier.weight(1f))
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (showAccountSwitcher) {
        ModalBottomSheet(
            onDismissRequest = { showAccountSwitcher = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = HutechRadius.SheetTop,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Tài khoản (${state.accounts.size})", style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(
                        onClick = {
                            showAccountSwitcher = false
                            onOpenAddAccount()
                        },
                        shape = HutechRadius.Compact,
                    ) {
                        Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Thêm", fontSize = 12.sp)
                    }
                }

                state.accounts.forEachIndexed { idx, acc ->
                    val isActive = acc.username == state.activeAccount.username
                    if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(HutechRadius.Compact)
                            .clickable {
                                showAccountSwitcher = false
                                onSwitchAccount(acc.username)
                            }
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = acc.fullName,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (isActive) StatusPill("Đang dùng", HutechColors.Emerald)
                            }
                            val subInfo = listOf(acc.username, acc.classCode, acc.faculty, acc.email)
                                .filter { it.isNotBlank() }
                                .joinToString(" • ")
                            Text(
                                text = subInfo,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = {
                                showAccountSwitcher = false
                                onLogoutAccount(acc.username)
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Đăng xuất", tint = HutechColors.Crimson)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactMetricCard(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier.clip(HutechRadius.Tile).clickable(onClick = onClick),
        shape = HutechRadius.Tile,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = accent, maxLines = 1)
            if (sub.isNotBlank()) {
                Text(sub, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TileCard(tile: QuickTile, modifier: Modifier) {
    Surface(
        modifier = modifier.clip(HutechRadius.Tile).clickable(onClick = tile.onClick),
        shape = HutechRadius.Tile,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 11.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(HutechRadius.Compact)
                    .background(tile.tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(tile.icon, contentDescription = tile.title, tint = tile.tint, modifier = Modifier.size(20.dp))
            }
            Text(
                text = tile.title,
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

@Composable
private fun SmallHeaderIconButton(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    isLoading: Boolean = false,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.size(38.dp),
    ) {
        IconButton(onClick = onClick, enabled = !isLoading) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(17.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(icon, contentDescription = desc, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(19.dp))
            }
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
    now: LocalDateTime = LocalDateTime.now(),
): NextSessionInfo {
    for (s in todaySessions) {
        val d = runCatching { LocalDate.parse(s.dateStr, dateFmt) }.getOrNull() ?: continue
        val start = runCatching { LocalDateTime.of(d, LocalTime.parse(s.startTime.take(5), timeFmt)) }.getOrNull() ?: continue
        val end = runCatching { LocalDateTime.of(d, LocalTime.parse(s.endTime.take(5), timeFmt)) }.getOrNull() ?: continue
        if (now.isBefore(start)) {
            val mins = Duration.between(now, start).toMinutes()
            val label = if (mins >= 60) "Sau ${mins / 60}g ${mins % 60}p" else "Sau $mins phút"
            return NextSessionInfo("SẮP VÀO LỚP • $label", s)
        }
        if (!now.isAfter(end)) {
            return NextSessionInfo("ĐANG DIỄN RA", s)
        }
    }
    val tmr = tomorrowSessions.firstOrNull()
    if (tmr != null) {
        return NextSessionInfo("NGÀY MAI • ${AcademicAnalyzer.dayLabel(tmr.dayOfWeek)}", tmr)
    }
    return NextSessionInfo(if (todaySessions.isNotEmpty()) "HOÀN THÀNH" else "HÔM NAY", null)
}
