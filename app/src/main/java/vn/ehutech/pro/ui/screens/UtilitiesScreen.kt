package vn.ehutech.pro.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import vn.ehutech.pro.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.ehutech.pro.data.local.Sv5tPhotoStore
import vn.ehutech.pro.data.model.HutechCampuses
import vn.ehutech.pro.data.model.Sv5tEvidence
import vn.ehutech.pro.data.remote.HutechPortalClient
import vn.ehutech.pro.domain.AcademicAnalyzer
import vn.ehutech.pro.ui.AppUiState
import vn.ehutech.pro.ui.UtilitiesSubTab
import vn.ehutech.pro.ui.components.BentoCard
import vn.ehutech.pro.ui.components.SectionHeader
import vn.ehutech.pro.ui.components.StatusPill
import vn.ehutech.pro.ui.theme.HutechColors
import vn.ehutech.pro.ui.theme.HutechRadius
import java.io.File

@Composable
fun UtilitiesScreen(
    state: AppUiState,
    onSelectSubTab: (UtilitiesSubTab) -> Unit,
    onSelectNoticeCategory: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onAddSv5tEvidence: (String, String, String, String) -> Unit,
    onRemoveSv5tEvidence: (String) -> Unit,
    onSelectCampus: (String) -> Unit,
    onSwitchAccount: (String) -> Unit,
    onLogoutAccount: (String) -> Unit,
    onOpenAddAccount: () -> Unit,
    onUpdateReminderSettings: (vn.ehutech.pro.data.model.ReminderSettings) -> Unit,
    onCheckGitHubUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var evidenceTitle by remember { mutableStateOf("") }
    var selectedCriterion by remember { mutableStateOf("Học tập tốt") }
    var pendingPhotoPath by remember { mutableStateOf("") }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var filterCriterion by remember { mutableStateOf("Tất cả") }
    var viewingEvidence by remember { mutableStateOf<Sv5tEvidence?>(null) }
    var viewingLegalDoc by remember { mutableStateOf<Pair<String, String>?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { ok ->
        val f = pendingCameraFile
        pendingCameraFile = null
        if (ok && f != null) {
            scope.launch(Dispatchers.IO) {
                val compressed = Sv5tPhotoStore.compressInPlace(f)
                withContext(Dispatchers.Main) {
                    if (!compressed.isNullOrBlank()) {
                        pendingPhotoPath = compressed
                    }
                }
            }
        } else {
            f?.delete()
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            runCatching {
                val file = Sv5tPhotoStore.createNewPhotoFile(context)
                pendingCameraFile = file
                takePictureLauncher.launch(Sv5tPhotoStore.uriForFile(context, file))
            }.onFailure {
                Toast.makeText(context, "Không thể mở Camera.", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Cần quyền Camera để chụp ảnh minh chứng.", Toast.LENGTH_SHORT).show()
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val saved = Sv5tPhotoStore.saveCompressedFromUri(context, uri)
                withContext(Dispatchers.Main) {
                    if (!saved.isNullOrBlank()) {
                        pendingPhotoPath = saved
                    } else {
                        Toast.makeText(context, "Không đọc được ảnh đã chọn.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun launchSv5tCamera() {
        val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            runCatching {
                val file = Sv5tPhotoStore.createNewPhotoFile(context)
                pendingCameraFile = file
                takePictureLauncher.launch(Sv5tPhotoStore.uriForFile(context, file))
            }.onFailure {
                Toast.makeText(context, "Không thể mở Camera.", Toast.LENGTH_SHORT).show()
            }
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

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
                    .clip(HutechRadius.Tile)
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
                                shape = HutechRadius.Compact,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .clip(HutechRadius.Compact)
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
                                    shape = HutechRadius.Compact,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.clip(HutechRadius.Compact).clickable { selectedCriterion = c },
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
                        OutlinedTextField(
                            value = evidenceTitle,
                            onValueChange = { evidenceTitle = it },
                            placeholder = { Text("Tên sự kiện (VD: Giải chạy bộ HUTECH, Hiến máu...)", fontSize = 12.sp) },
                            singleLine = true,
                            shape = HutechRadius.Control,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { launchSv5tCamera() },
                                shape = HutechRadius.Control,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Chụp ảnh", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { galleryPickerLauncher.launch("image/*") },
                                shape = HutechRadius.Control,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Chọn ảnh", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (pendingPhotoPath.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            var previewBmp by remember(pendingPhotoPath) { mutableStateOf<android.graphics.Bitmap?>(null) }
                            LaunchedEffect(pendingPhotoPath) {
                                previewBmp = withContext(Dispatchers.IO) { Sv5tPhotoStore.decodeThumbnail(pendingPhotoPath, 600) }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(HutechRadius.Control)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                previewBmp?.let { bmp ->
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Ảnh minh chứng",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            runCatching { File(pendingPhotoPath).delete() }
                                            pendingPhotoPath = ""
                                        },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Bỏ ảnh", tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                onAddSv5tEvidence(selectedCriterion, evidenceTitle, "", pendingPhotoPath)
                                evidenceTitle = ""
                                pendingPhotoPath = ""
                                Toast.makeText(context, "Đã lưu vào Kho minh chứng SV5T!", Toast.LENGTH_SHORT).show()
                            },
                            enabled = evidenceTitle.isNotBlank(),
                            shape = HutechRadius.Control,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Lưu minh chứng", fontWeight = FontWeight.Bold)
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
                            Triple("Đăng ký học phần (ĐKHP)", "Cổng học vụ điện tử & đăng ký môn học chính thức", "https://hocvudientu.hutech.edu.vn"),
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
                                    .clip(HutechRadius.Control)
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
                    val filteredEvidences = if (filterCriterion == "Tất cả") {
                        state.sv5tEvidences
                    } else {
                        state.sv5tEvidences.filter { it.criterion == filterCriterion }
                    }
                    item {
                        SectionHeader("Sự kiện đã đi (${state.sv5tEvidences.size})")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf("Tất cả") + criteria) { c ->
                                val active = c == filterCriterion
                                Surface(
                                    shape = HutechRadius.Compact,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.clip(HutechRadius.Compact).clickable { filterCriterion = c },
                                ) {
                                    Text(
                                        c,
                                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                    items(filteredEvidences, key = { it.id }) { ev ->
                        var thumbBmp by remember(ev.photoPath) { mutableStateOf<android.graphics.Bitmap?>(null) }
                        LaunchedEffect(ev.photoPath) {
                            thumbBmp = if (ev.photoPath.isNotBlank()) {
                                withContext(Dispatchers.IO) { Sv5tPhotoStore.decodeThumbnail(ev.photoPath, 220) }
                            } else null
                        }
                        BentoCard(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { viewingEvidence = ev },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(58.dp)
                                        .clip(HutechRadius.Micro)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumbBmp != null) {
                                        Image(
                                            bitmap = thumbBmp!!.asImageBitmap(),
                                            contentDescription = ev.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(
                                            Icons.Rounded.Image,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusPill(ev.criterion, HutechColors.Emerald)
                                        if (ev.eventDate.isNotBlank()) {
                                            Text(ev.eventDate, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Text(
                                        text = ev.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { onRemoveSv5tEvidence(ev.id) }) {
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
                            OutlinedButton(onClick = onOpenAddAccount, shape = HutechRadius.Compact) {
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
                                    .clip(HutechRadius.Compact)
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

                // 2. Tùy chọn bật/tắt thông báo thông minh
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
                        if (rs.enabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(10, 15, 30, 45, 60).forEach { mins ->
                                    val selected = rs.minutesBefore == mins
                                    Surface(
                                        shape = HutechRadius.Compact,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(HutechRadius.Compact)
                                            .clickable { onUpdateReminderSettings(rs.copy(minutesBefore = mins)) },
                                    ) {
                                        Text(
                                            text = "${mins}p",
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            modifier = Modifier.padding(vertical = 7.dp),
                                        )
                                    }
                                }
                            }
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

                // 3. Cơ sở điểm danh mặc định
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
                                    shape = HutechRadius.Control,
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(HutechRadius.Control)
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

                // 4. Giới thiệu, Cập nhật & Giấy phép (About)
                item {
                    val u = state.updateInfo
                    BentoCard(modifier = Modifier.fillMaxWidth()) {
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "eHutech Pro · v${vn.ehutech.pro.BuildConfig.VERSION_NAME} (${vn.ehutech.pro.BuildConfig.VERSION_CODE})",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Tri thức - Đạo đức - Sáng tạo",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Tác giả: Hira Takahashi · © 2026 Hira Takahashi",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = onCheckGitHubUpdate,
                                enabled = !state.isCheckingUpdate && !state.isDownloadingUpdate,
                                shape = HutechRadius.Control,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = if (state.isCheckingUpdate) "Đang kiểm..." else "Kiểm tra",
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                )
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
                                    shape = HutechRadius.Control,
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
                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outline)
                        Text(
                            text = "Giới thiệu, Giấy phép & Quyền riêng tư",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val txt = runCatching {
                                        context.assets.open("LICENSE.txt").bufferedReader().use { it.readText() }
                                    }.getOrDefault("Không thể đọc tệp LICENSE.txt ngoại tuyến.")
                                    viewingLegalDoc = "Giấy phép MIT (SPDX: MIT)" to txt
                                },
                                shape = HutechRadius.Compact,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(0.75f),
                            ) {
                                Text("MIT", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val txt = runCatching {
                                        context.assets.open("THIRD_PARTY_NOTICES.txt").bufferedReader().use { it.readText() }
                                    }.getOrDefault("Không thể đọc tệp THIRD_PARTY_NOTICES.txt ngoại tuyến.")
                                    viewingLegalDoc = "Ghi nhận bên thứ ba" to txt
                                },
                                shape = HutechRadius.Compact,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1.15f),
                            ) {
                                Text("Bên thứ ba", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val txt = runCatching {
                                        context.assets.open("APACHE-2.0.txt").bufferedReader().use { it.readText() }
                                    }.getOrDefault("Không thể đọc tệp APACHE-2.0.txt ngoại tuyến.")
                                    viewingLegalDoc = "Apache License 2.0 (Bên thứ ba)" to txt
                                },
                                shape = HutechRadius.Compact,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1.1f),
                            ) {
                                Text("Apache 2.0", fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "• Độc lập & Bản quyền: Ứng dụng tiện ích cá nhân không chính thức của Hira Takahashi (© 2026 Hira Takahashi, mã nguồn riêng cấp phép MIT), không liên kết hay được bảo trợ bởi HUTECH. Tên, biểu trưng và khẩu hiệu HUTECH thuộc quyền sở hữu riêng của Trường Đại học Công nghệ TP.HCM (không thuộc giấy phép MIT).",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "• Độ chính xác & Miễn trừ: Cổng thông tin chính thức của HUTECH là nguồn có giá trị cuối cùng cho lịch học, điểm số, học phí và thông báo. Dữ liệu hiển thị có thể trễ, sai lệch hoặc tạm gián đoạn; ứng dụng cung cấp nguyên trạng (as-is), không bảo đảm. Người dùng tự đối chiếu nguồn chính thức và tự chịu trách nhiệm theo pháp luật hiện hành.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "• Quyền riêng tư & Lưu trữ (theo mã nguồn thực tế): Lần ghi hồ sơ tài khoản mới (accounts_enc) và cache thời khóa biểu/lịch thi/điểm số (cache_data_*) bắt buộc mã hóa bằng Android Keystore / AES-256-GCM (fail-closed, không ghi Base64 fallback); dữ liệu cũ (nếu có) chỉ được nâng cấp khi mã hóa và ghi thành công, nếu thất bại bản cũ vẫn được giữ và khóa thao tác ghi để tránh mất dữ liệu; tên tài khoản đang dùng, ghi chú học tập và minh chứng SV5T lưu riêng trong ứng dụng. Ứng dụng kết nối trực tiếp tới hệ thống/cổng HUTECH khi bạn sử dụng, mở liên kết cổng web qua trình duyệt mặc định, tự kiểm tra tin cổng HUTECH nền qua ReminderReceiver nếu bạn bật thông báo tin mới, và tự kiểm tra bản phát hành mới trên GitHub Releases khi mở app (tối đa 1 lần / 6 giờ) hoặc khi bạn bấm kiểm tra thủ công; không có máy chủ trung gian hay telemetry bên thứ ba.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    val legalDoc = viewingLegalDoc
    if (legalDoc != null) {
        Dialog(
            onDismissRequest = { viewingLegalDoc = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp),
                shape = HutechRadius.Hero,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = legalDoc.first,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { viewingLegalDoc = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Đóng")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = legalDoc.second,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Button(
                        onClick = { viewingLegalDoc = null },
                        shape = HutechRadius.Control,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Đóng")
                    }
                }
            }
        }
    }

    // Hộp thoại xem lại chi tiết sự kiện & ảnh minh chứng (nộp lên web hoặc chia sẻ)
    val activeEv = viewingEvidence
    if (activeEv != null) {
        var fullBmp by remember(activeEv.photoPath) { mutableStateOf<android.graphics.Bitmap?>(null) }
        LaunchedEffect(activeEv.photoPath) {
            fullBmp = if (activeEv.photoPath.isNotBlank()) {
                withContext(Dispatchers.IO) { Sv5tPhotoStore.decodeThumbnail(activeEv.photoPath, 1200) }
            } else null
        }
        Dialog(
            onDismissRequest = { viewingEvidence = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                shape = HutechRadius.Hero,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill(activeEv.criterion, HutechColors.Emerald)
                        IconButton(onClick = { viewingEvidence = null }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Đóng")
                        }
                    }
                    Text(activeEv.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (activeEv.eventDate.isNotBlank()) {
                        Text("Ngày tham gia: ${activeEv.eventDate}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (fullBmp != null) {
                        Image(
                            bitmap = fullBmp!!.asImageBitmap(),
                            contentDescription = activeEv.title,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(HutechRadius.Control),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                viewingEvidence = null
                                onOpenUrl("https://sinhvien.hutech.edu.vn/workspace")
                            },
                            shape = HutechRadius.Control,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Nộp lên Web", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        if (activeEv.photoPath.isNotBlank() && File(activeEv.photoPath).exists()) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val uri = Sv5tPhotoStore.uriForFile(context, File(activeEv.photoPath))
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/jpeg"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_TEXT, "${activeEv.title} (${activeEv.criterion})")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Chia sẻ ảnh minh chứng"))
                                    }
                                },
                                shape = HutechRadius.Control,
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Chia sẻ", fontSize = 13.sp)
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
        modifier = modifier.clip(HutechRadius.Control).clickable(onClick = onClick),
        shape = HutechRadius.Control,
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
