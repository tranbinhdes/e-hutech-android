package vn.ehutech.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.ehutech.pro.data.model.HutechCampuses
import vn.ehutech.pro.data.remote.HutechPortalClient
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.ui.AppUiState
import vn.ehutech.pro.ui.UtilitiesSubTab
import vn.ehutech.pro.ui.components.BentoCard
import vn.ehutech.pro.ui.components.SectionHeader
import vn.ehutech.pro.ui.components.StatusPill
import vn.ehutech.pro.ui.theme.HutechColors

@Composable
fun UtilitiesScreen(
    state: AppUiState,
    onSelectSubTab: (UtilitiesSubTab) -> Unit,
    onSelectNoticeCategory: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onAddSv5tEvidence: (String, String) -> Unit,
    onRemoveSv5tEvidence: (Int) -> Unit,
    onSelectCampus: (String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onLogoutAccount: (String) -> Unit,
    onOpenAddAccount: () -> Unit,
    onUpdateReminderSettings: (vn.ehutech.pro.data.model.ReminderSettings) -> Unit,
    onCheckGitHubUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
) {
    var evidenceTitle by remember { mutableStateOf("") }
    var selectedCriterion by remember { mutableStateOf("Học tập tốt") }
    val criteria = remember {
        listOf("Đạo đức tốt", "Học tập tốt", "Thể lực tốt", "Tình nguyện tốt", "Hội nhập tốt")
    }
    val drl = remember(state.gpaAnalysis, state.sv5tEvidences) {
        AcademicAnalyzer.estimateDrl(state.gpaAnalysis?.cumulativeGpa4, state.sv5tEvidences.size)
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
        item {
            Text("Tiện ích & Hệ thống", style = MaterialTheme.typography.headlineMedium)
        }

        // Segmented Tabs
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                UtilSegButton("Thông báo", state.utilitiesSubTab == UtilitiesSubTab.NOTICES, Modifier.weight(1f)) {
                    onSelectSubTab(UtilitiesSubTab.NOTICES)
                }
                UtilSegButton("SV5T & ĐRL", state.utilitiesSubTab == UtilitiesSubTab.SV5T, Modifier.weight(1f)) {
                    onSelectSubTab(UtilitiesSubTab.SV5T)
                }
                UtilSegButton("Hệ thống", state.utilitiesSubTab == UtilitiesSubTab.SYSTEM, Modifier.weight(1f)) {
                    onSelectSubTab(UtilitiesSubTab.SYSTEM)
                }
            }
        }

        when (state.utilitiesSubTab) {
            UtilitiesSubTab.NOTICES -> {
                item {
                    val acc = state.activeAccount
                    val mssv = acc?.username.orEmpty()
                    val classCode = acc?.classCode.orEmpty()
                    val allSources = remember(mssv, classCode) {
                        val list = HutechPortalClient.SOURCES.toMutableList()
                        if (mssv.isNotBlank()) {
                            list.add(1, HutechPortalClient.facultySourceFor(mssv, classCode))
                        }
                        list
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(allSources) { src ->
                            val active = src.key == state.noticeCategory
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectNoticeCategory(src.key) },
                            ) {
                                Text(
                                    text = src.name,
                                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

                if (state.isLoadingNotices) {
                    item {
                        Row(modifier = Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else {
                    items(state.notices) { notice ->
                        BentoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenUrl(notice.url) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusPill(notice.categoryName, MaterialTheme.colorScheme.primary)
                                        if (notice.dateStr.isNotBlank()) {
                                            Text(notice.dateStr, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Text(notice.title, style = MaterialTheme.typography.titleMedium)
                                }
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Mở", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            UtilitiesSubTab.SV5T -> {
                item {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("Ước tính Điểm Rèn Luyện", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("${drl.estimatedScore} / 100", fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = HutechColors.Emerald)
                                Text(
                                    "Nền: ${drl.basePoints}đ • Học tập: +${drl.gpaPoints}đ • Hoạt động: +${drl.activityPoints}đ",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            StatusPill(drl.rankLabel, if (drl.estimatedScore >= 80) HutechColors.Emerald else HutechColors.Amber)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (drl.gapTo80 > 0) "Cần thêm ${drl.gapTo80} điểm để đạt mức Tốt (>=80đ — chuẩn SV5T)."
                            else if (drl.gapTo90 > 0) "Đã đạt chuẩn Tốt! Cần thêm ${drl.gapTo90} điểm để chạm Xuất sắc (90đ)."
                            else "Tuyệt vời! Bạn đã đạt ngưỡng Điểm Rèn Luyện Xuất sắc.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                item {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Thêm minh chứng Sinh viên 5 tốt", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(criteria) { c ->
                                val active = c == selectedCriterion
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { selectedCriterion = c },
                                ) {
                                    Text(
                                        c,
                                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = evidenceTitle,
                                onValueChange = { evidenceTitle = it },
                                placeholder = { Text("VD: Giải chạy bộ HUTECH, Hiến máu...", fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    onAddSv5tEvidence(selectedCriterion, evidenceTitle)
                                    evidenceTitle = ""
                                },
                                enabled = evidenceTitle.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.height(54.dp),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Thêm")
                            }
                        }
                    }
                }

                // Đường link nhanh đánh giá ĐRL cá nhân, đánh giá giảng viên & dịch vụ SV
                item {
                    val evalLinks = remember {
                        listOf(
                            Triple("Đánh giá Điểm rèn luyện cá nhân", "Chấm điểm ĐRL học kỳ & nộp minh chứng", "https://sinhvien.hutech.edu.vn/workspace"),
                            Triple("Đánh giá Giảng viên / Khảo sát", "Khảo sát hoạt động giảng dạy (bắt buộc để xem điểm)", "https://sinhvien.hutech.edu.vn/workspace"),
                            Triple("Học vụ điện tử & Giấy xác nhận", "Xem học phí, xin giấy xác nhận sinh viên, bảng điểm", "https://hocvudientu.hutech.edu.vn"),
                            Triple("Đăng ký học phần (ĐKHP)", "Cổng đăng ký môn học chính thức", "https://daotao.hutech.edu.vn/course-registration/"),
                            Triple("Cổng Sinh viên 5 tốt (Phòng CTSV)", "Tiêu chuẩn, đợt xét & hướng dẫn SV5T", "https://www.hutech.edu.vn/phongctsv/sinh-vien-5-tot"),
                            Triple("Phản ánh - Góp ý & Hỗ trợ SV", "Gửi phản ánh, đề xuất trực tuyến tới nhà trường", "https://sinhvien.hutech.edu.vn/workspace"),
                        )
                    }
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Text("Đánh giá & Dịch vụ Sinh viên", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        evalLinks.forEachIndexed { idx, (title, sub, url) ->
                            if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onOpenUrl(url) }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                                    Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                if (state.sv5tEvidences.isNotEmpty()) {
                    item { SectionHeader("Minh chứng đã lưu (${state.sv5tEvidences.size})") }
                    items(state.sv5tEvidences.indices.toList()) { idx ->
                        val (crit, title) = state.sv5tEvidences[idx]
                        BentoCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    StatusPill(crit, HutechColors.Emerald)
                                    Spacer(Modifier.height(4.dp))
                                    Text(title, style = MaterialTheme.typography.titleMedium)
                                }
                                IconButton(onClick = { onRemoveSv5tEvidence(idx) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Xóa", tint = HutechColors.Crimson)
                                }
                            }
                        }
                    }
                }
            }

            UtilitiesSubTab.SYSTEM -> {
                // 1. Tài khoản đã lưu — đặt ngay trên cùng để dễ nhìn & chuyển nhanh
                item {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Tài khoản đã lưu (${state.accounts.size})", style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(onClick = onOpenAddAccount, shape = RoundedCornerShape(12.dp)) {
                                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Thêm", fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        state.accounts.forEachIndexed { idx, acc ->
                            val isActive = acc.username == state.activeAccount?.username
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSwitchAccount(acc.username) }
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
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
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
                                IconButton(onClick = { onLogoutAccount(acc.username) }) {
                                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Đăng xuất", tint = HutechColors.Crimson)
                                }
                            }
                        }
                    }
                }

                // 2. Cập nhật trực tiếp trong app
                item {
                    val u = state.updateInfo
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text("Cập nhật ứng dụng", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "v${vn.ehutech.pro.BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = onCheckGitHubUpdate,
                                enabled = !state.isCheckingUpdate && !state.isDownloadingUpdate,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(if (state.isCheckingUpdate) "Đang kiểm..." else "Kiểm tra", fontSize = 12.sp)
                            }
                        }
                        if (state.isDownloadingUpdate) {
                            Spacer(Modifier.height(10.dp))
                            if (state.updateDownloadProgress < 0) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                )
                            } else {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { (state.updateDownloadProgress / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (state.updateDownloadProgress < 0) "Đang tải bản cập nhật..." else "Đang tải bản cập nhật: ${state.updateDownloadProgress}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else if (u != null) {
                            Spacer(Modifier.height(8.dp))
                            if (u.hasUpdate) {
                                Button(
                                    onClick = {
                                        if (!u.downloadUrl.isNullOrBlank()) onDownloadUpdate()
                                        else onOpenUrl(u.releasePageUrl)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        if (!u.downloadUrl.isNullOrBlank()) "Tải & Cài ngay v${u.latestVersion}" else "Mở bản v${u.latestVersion} trên GitHub",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            } else {
                                StatusPill("Đang là bản mới nhất", HutechColors.Emerald)
                            }
                        }
                        if (!state.isDownloadingUpdate && !state.updateError.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(state.updateError, color = HutechColors.Crimson, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // 3. Tùy chọn bật/tắt thông báo thông minh
                item {
                    val rs = state.reminderSettings
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = HutechColors.GoldDark)
                            Text("Tùy chọn thông báo", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(10.dp))
                        StatusPill("Ưu tiên hằng ngày", HutechColors.Emerald)
                        Spacer(Modifier.height(4.dp))
                        NotificationToggleRow("Nhắc trước giờ học (${rs.minutesBefore}p)", rs.enabled) {
                            onUpdateReminderSettings(rs.copy(enabled = it))
                        }
                        NotificationToggleRow("Bản tin sáng 06:00", rs.dailyBriefEnabled) {
                            onUpdateReminderSettings(rs.copy(dailyBriefEnabled = it))
                        }
                        NotificationToggleRow("Nhắc lịch thi", rs.examReminderEnabled) {
                            onUpdateReminderSettings(rs.copy(examReminderEnabled = it))
                        }
                        NotificationToggleRow("Đào tạo / ĐKHP / Học phí", rs.urgentAcademicNews) {
                            onUpdateReminderSettings(rs.copy(urgentAcademicNews = it))
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outline)
                        StatusPill("Tùy chọn thêm", MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        NotificationToggleRow("Khoa / Viện của bạn", rs.facultyNews) {
                            onUpdateReminderSettings(rs.copy(facultyNews = it))
                        }
                        NotificationToggleRow("CTSV, ĐRL & Học bổng", rs.ctsvScholarshipNews) {
                            onUpdateReminderSettings(rs.copy(ctsvScholarshipNews = it))
                        }
                        NotificationToggleRow("Hoạt động SV & SV5T", rs.activitiesSv5tNews) {
                            onUpdateReminderSettings(rs.copy(activitiesSv5tNews = it))
                        }
                        NotificationToggleRow("Tốt nghiệp & Học vụ", rs.graduationNews) {
                            onUpdateReminderSettings(rs.copy(graduationNews = it))
                        }
                    }
                }

                // Cơ sở điểm danh mặc định
                item {
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Cơ sở HUTECH mặc định", style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            HutechCampuses.ALL.forEach { campus ->
                                val selected = campus.name == state.preferredCampus
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onSelectCampus(campus.name) },
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            campus.shortName,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            campus.address,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun UtilSegButton(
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
            fontSize = 12.sp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 10.dp).fillMaxWidth(),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
