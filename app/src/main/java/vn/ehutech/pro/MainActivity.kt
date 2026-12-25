package vn.ehutech.pro

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import vn.ehutech.pro.ui.MainTab
import vn.ehutech.pro.ui.MainViewModel
import vn.ehutech.pro.ui.components.FloatingGlassNavBar
import vn.ehutech.pro.ui.components.StudentIdCardDialog
import vn.ehutech.pro.ui.screens.AcademicsScreen
import vn.ehutech.pro.ui.screens.AttendanceBottomSheet
import vn.ehutech.pro.ui.screens.AttendanceSuccessDialog
import vn.ehutech.pro.ui.screens.HomeScreen
import vn.ehutech.pro.ui.screens.LoginScreen
import vn.ehutech.pro.ui.screens.ScheduleScreen
import vn.ehutech.pro.ui.screens.UtilitiesScreen
import vn.ehutech.pro.ui.theme.EHutechProTheme
import vn.ehutech.pro.ui.theme.HutechRadius
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var pendingInstallApk: File? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Người dùng có thể thay đổi lại bất cứ lúc nào trong Cài đặt */ }

    private val unknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        val file = pendingInstallApk
        pendingInstallApk = null
        if (file != null && file.exists() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.canRequestPackageInstalls()) {
            launchApkInstaller(file)
        }
    }

    private val qrScanLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val wantManual = result.data?.getBooleanExtra(QrScannerActivity.EXTRA_MANUAL_ENTRY, false) == true
            if (wantManual) {
                viewModel.openAttendanceSheet(true)
            } else {
                val raw = result.data?.getStringExtra(QrScannerActivity.EXTRA_QR_RESULT).orEmpty()
                if (raw.isNotBlank()) {
                    viewModel.submitAttendance(raw)
                }
            }
        }
    }

    private val studyFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> viewModel.receiveStudyFile(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Dọn tệp APK cập nhật cũ nếu đã cài xong
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { File(cacheDir, "exports/ehutech_update.apk").delete() }
        }
        handleWidgetIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsState()
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(Unit) {
                runCatching { requestNotificationPermissionIfNeeded() }
            }

            LaunchedEffect(state.pendingApkFile) {
                state.pendingApkFile?.let { apkFile ->
                    viewModel.consumePendingApkFile()
                    installApkFile(apkFile)
                }
            }

            LaunchedEffect(state.bannerMessage) {
                state.bannerMessage?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearBanner()
                }
            }

            EHutechProTheme(darkTheme = state.darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                if (state.activeAccount == null) {
                    LoginScreen(
                        isLoading = state.isLoggingIn,
                        errorMessage = state.loginError,
                        onLogin = { u, p -> viewModel.login(u, p) },
                    )
                } else {
                    BackHandler(enabled = state.selectedSection != null || state.selectedTab != MainTab.HOME) {
                        when {
                            state.selectedSection != null -> viewModel.selectCourseSection(null)
                            state.selectedTab != MainTab.HOME -> viewModel.selectTab(MainTab.HOME)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                            when (state.selectedTab) {
                                MainTab.HOME -> HomeScreen(
                                    state = state,
                                    onToggleTheme = { viewModel.toggleTheme() },
                                    onRefresh = { viewModel.refreshAllData(force = true) },
                                    onOpenStudentId = { viewModel.openStudentIdDialog(true) },
                                    onOpenAttendance = { startAttendanceQrScan() },
                                    onOpenSchedule = { viewModel.openSchedule(it) },
                                    onOpenAcademics = { viewModel.openAcademics(it) },
                                    onOpenUrl = { openExternalUrl(it) },
                                    onOpenAppOrUrl = { packages, url -> openAppOrExternalUrl(packages, url) },
                                    onSwitchAccount = { viewModel.switchAccount(it) },
                                    onLogoutAccount = { viewModel.logoutAccount(it) },
                                    onOpenAddAccount = { viewModel.openAddAccountDialog(true) },
                                )
                                MainTab.SCHEDULE -> ScheduleScreen(
                                    state = state,
                                    onSelectSubTab = { viewModel.openSchedule(it) },
                                    onChangeWeek = { viewModel.setWeekOffset(it) },
                                    onExportIcs = {
                                        shareExportFile(
                                            filename = "tkb_hutech.ics",
                                            mimeType = "text/calendar",
                                            content = viewModel.buildIcsContent(),
                                        )
                                    },
                                )
                                MainTab.ACADEMICS -> AcademicsScreen(
                                    state = state,
                                    onSelectSubTab = { viewModel.openAcademics(it) },
                                    onExportGradesCsv = {
                                        shareExportFile(
                                            filename = "bang_diem_hutech.csv",
                                            mimeType = "text/csv",
                                            content = viewModel.buildGradesCsvContent(),
                                        )
                                    },
                                    onSelectSemester = { viewModel.loadCourseSections(it) },
                                    onSelectSection = { viewModel.selectCourseSection(it) },
                                    onOpenStudyEditor = { viewModel.openStudyEditor() },
                                    onEditStudySubject = { id,text -> viewModel.editStudySubject(id,text) },
                                    onEditStudyContent = { id,text -> viewModel.editStudyContent(id,text) },
                                    onNextStudyEditor = { viewModel.nextStudyEditor() },
                                    onAddStudyNote = { editor,rev -> viewModel.submitStudyEditor(editor,rev) },
                                    onRemoveStudyNote = { id,rev -> viewModel.removeStudyNote(id,rev) },
                                    onImportStudyFile = {
                                        val reservation=viewModel.reserveStudyFile(state.studyNoteRevision)
                                        if(reservation!=null){
                                            try {studyFileLauncher.launch(arrayOf("text/*"))}
                                            catch(ignored:Exception){
                                                viewModel.cancelStudyFile(reservation)
                                                Toast.makeText(this@MainActivity,"Không mở được trình chọn tệp.",Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                )
                                MainTab.UTILITIES -> UtilitiesScreen(
                                    state = state,
                                    onSelectSubTab = { viewModel.openUtilities(it) },
                                    onSelectNoticeCategory = { viewModel.loadNotices(it, force = false) },
                                    onOpenUrl = { url -> openExternalUrl(url) },
                                    onAddSv5tEvidence = { c, t, d, p -> viewModel.addSv5tEvidence(c, t, d, p) },
                                    onRemoveSv5tEvidence = { viewModel.removeSv5tEvidence(it) },
                                    onSelectCampus = { viewModel.setPreferredCampus(it) },
                                    onSwitchAccount = { viewModel.switchAccount(it) },
                                    onLogoutAccount = { viewModel.logoutAccount(it) },
                                    onOpenAddAccount = { viewModel.openAddAccountDialog(true) },
                                    onUpdateReminderSettings = { viewModel.updateReminderSettings(it) },
                                    onCheckGitHubUpdate = { viewModel.checkGitHubUpdate() },
                                    onDownloadUpdate = { viewModel.downloadAndInstallUpdate() },
                                )
                            }
                        }

                        FloatingGlassNavBar(
                            selectedTab = state.selectedTab,
                            onSelectTab = { viewModel.selectTab(it) },
                            onQuickAttendance = { startAttendanceQrScan() },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )

                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 94.dp, start = 16.dp, end = 16.dp),
                        )
                    }

                    if (state.showAttendanceSheet) {
                        AttendanceBottomSheet(
                            preferredCampus = state.preferredCampus,
                            isSubmitting = state.isSubmittingAttendance,
                            feedback = state.attendanceFeedback,
                            onSelectCampus = { viewModel.setPreferredCampus(it) },
                            onSubmitCode = { viewModel.submitAttendance(it) },
                            onScanQrCamera = { startAttendanceQrScan() },
                            onDismiss = { viewModel.openAttendanceSheet(false) },
                        )
                    }

                    state.attendanceSuccessReceipt?.let { receipt ->
                        AttendanceSuccessDialog(
                            receipt = receipt,
                            onContinueToAttendanceTable = { viewModel.completeAttendanceSuccessAndOpenSubject() },
                        )
                    }

                    if (state.showStudentIdDialog) {
                        state.activeAccount?.let { acc ->
                            StudentIdCardDialog(
                                account = acc,
                                onDismiss = { viewModel.openStudentIdDialog(false) },
                            )
                        }
                    }

                    if (state.showAddAccountDialog) {
                        AddAccountDialog(
                            isLoading = state.isLoggingIn,
                            error = state.loginError,
                            onLogin = { u, p -> viewModel.login(u, p) },
                            onDismiss = { viewModel.openAddAccountDialog(false) },
                        )
                    }

                    if (state.showUpdateDialog) {
                        state.updateInfo?.takeIf { it.hasUpdate }?.let { info ->
                            UpdateAvailableDialog(
                                info = info,
                                isDownloading = state.isDownloadingUpdate,
                                downloadProgress = state.updateDownloadProgress,
                                errorMessage = state.updateError,
                                onUpdateNow = {
                                    if (!info.downloadUrl.isNullOrBlank()) viewModel.downloadAndInstallUpdate()
                                    else openExternalUrl(info.releasePageUrl)
                                },
                                onDismiss = { viewModel.dismissUpdateDialog() },
                            )
                        }
                    }
                }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    private fun handleWidgetIntent(intent: Intent?) {
        val action = intent?.getStringExtra(vn.ehutech.pro.widget.EhutechWidgetUpdater.EXTRA_WIDGET_ACTION) ?: return
        intent.removeExtra(vn.ehutech.pro.widget.EhutechWidgetUpdater.EXTRA_WIDGET_ACTION)
        when (action) {
            vn.ehutech.pro.widget.EhutechWidgetUpdater.ACTION_OPEN_QR -> viewModel.openStudentIdDialog(true)
            vn.ehutech.pro.widget.EhutechWidgetUpdater.ACTION_OPEN_ATTENDANCE -> viewModel.openAttendanceSheet(true)
            vn.ehutech.pro.widget.EhutechWidgetUpdater.ACTION_SCAN_QR_DIRECT -> {
                if (viewModel.uiState.value.activeAccount != null) {
                    startAttendanceQrScan()
                }
            }
            vn.ehutech.pro.widget.EhutechWidgetUpdater.ACTION_OPEN_TKB -> viewModel.openSchedule(vn.ehutech.pro.ui.ScheduleSubTab.TIMETABLE)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun startAttendanceQrScan() {
        runCatching {
            qrScanLauncher.launch(Intent(this, QrScannerActivity::class.java))
        }.onFailure { err ->
            Toast.makeText(this, "Không mở được camera: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun installApkFile(apkFile: File) {
        val verify = vn.ehutech.pro.data.remote.ApkUpdateVerifier.verifyDownloadedApk(this, apkFile)
        if (verify.isFailure) {
            runCatching { apkFile.delete() }
            val reason = verify.exceptionOrNull()?.message ?: "Tệp APK không hợp lệ."
            Toast.makeText(this, "Từ chối cài đặt: $reason", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            pendingInstallApk = apkFile
            Toast.makeText(this, "Vui lòng cấp quyền cài đặt ứng dụng cho eHutech Pro.", Toast.LENGTH_LONG).show()
            runCatching {
                unknownSourcesLauncher.launch(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
                )
            }.onFailure {
                pendingInstallApk = null
                Toast.makeText(this, "Không thể mở cài đặt quyền cài đặt APK.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        launchApkInstaller(apkFile)
    }

    private fun launchApkInstaller(apkFile: File) {
        val verify = vn.ehutech.pro.data.remote.ApkUpdateVerifier.verifyDownloadedApk(this, apkFile)
        if (verify.isFailure) {
            runCatching { apkFile.delete() }
            val reason = verify.exceptionOrNull()?.message ?: "Tệp APK không hợp lệ."
            Toast.makeText(this, "Từ chối cài đặt: $reason", Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }.onFailure {
            Toast.makeText(this, "Không thể mở trình cài đặt APK.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openAppOrExternalUrl(packageNames: List<String>, fallbackUrl: String) {
        for (pkg in packageNames) {
            val launchIntent = runCatching { packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val opened = runCatching { startActivity(launchIntent); true }.getOrDefault(false)
                if (opened) return
            }
        }
        openExternalUrl(fallbackUrl)
    }

    private fun openExternalUrl(url: String) {
        val parsed = runCatching { Uri.parse(url.trim()) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        if (parsed == null || (scheme != "https" && scheme != "http")) {
            Toast.makeText(this, "Liên kết không hợp lệ.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val browserIntent = Intent(Intent.ACTION_VIEW, parsed).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            startActivity(browserIntent)
        }.onFailure {
            Toast.makeText(this, "Không tìm thấy trình duyệt để mở liên kết.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareExportFile(filename: String, mimeType: String, content: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val uriRes = runCatching {
                val dir = File(cacheDir, "exports").apply { mkdirs() }
                val file = File(dir, filename)
                file.writeText(content, Charsets.UTF_8)
                FileProvider.getUriForFile(this@MainActivity, "${packageName}.fileprovider", file)
            }
            withContext(Dispatchers.Main) {
                uriRes.onSuccess { uri ->
                    runCatching {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = mimeType
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(intent, "Chia sẻ $filename"))
                    }.onFailure {
                        Toast.makeText(this@MainActivity, "Không thể mở trình chia sẻ.", Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    Toast.makeText(this@MainActivity, "Không thể xuất tệp: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun AddAccountDialog(
    isLoading: Boolean,
    error: String?,
    onLogin: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm tài khoản HUTECH") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("MSSV") },
                    singleLine = true,
                    shape = HutechRadius.Control,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Mật khẩu") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = HutechRadius.Control,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!error.isNullOrBlank()) {
                    Text(error, color = vn.ehutech.pro.ui.theme.HutechColors.Crimson)
                }
            }
        },
        confirmButton = {
            Button(shape = HutechRadius.Control, 
                onClick = { onLogin(username, password) },
                enabled = !isLoading && username.isNotBlank() && password.isNotBlank(),
            ) {
                Text(if (isLoading) "Đang kiểm tra..." else "Đăng nhập")
            }
        },
        dismissButton = {
            TextButton(shape = HutechRadius.Compact, onClick = onDismiss) { Text("Hủy") }
        },
    )
}

@Composable
private fun UpdateAvailableDialog(
    info: vn.ehutech.pro.data.remote.AppUpdateInfo,
    isDownloading: Boolean,
    downloadProgress: Int,
    errorMessage: String?,
    onUpdateNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        shape = HutechRadius.Hero,
        title = { Text("Có bản cập nhật mới v${info.latestVersion}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Phiên bản hiện tại: v${info.currentVersion} → Mới: v${info.latestVersion}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (info.releaseNotes.isNotBlank()) {
                    Text(
                        text = info.releaseNotes.take(420),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isDownloading) {
                    if (downloadProgress < 0) {
                        androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (downloadProgress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        text = if (downloadProgress < 0) "Đang tải bản cập nhật..." else "Đang tải: $downloadProgress%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (!isDownloading && !errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = vn.ehutech.pro.ui.theme.HutechColors.Crimson,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onUpdateNow,
                enabled = !isDownloading,
                shape = HutechRadius.Control,
            ) {
                Text(if (isDownloading) "Đang tải..." else "Cập nhật ngay")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isDownloading,
                shape = HutechRadius.Compact,
            ) {
                Text("Để sau")
            }
        },
    )
}
