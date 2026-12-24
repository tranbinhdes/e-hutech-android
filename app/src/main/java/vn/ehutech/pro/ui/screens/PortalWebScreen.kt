package vn.ehutech.pro.ui.screens

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import vn.ehutech.pro.data.local.Sv5tPhotoStore
import vn.ehutech.pro.data.model.Sv5tEvidence
import vn.ehutech.pro.domain.BookExcerptSummary
import vn.ehutech.pro.domain.InitialUrlLoadTracker
import vn.ehutech.pro.domain.PortalUiLayoutPolicy
import vn.ehutech.pro.ui.theme.HutechColors
import java.io.File

private val STUDY_CONTENT_REGEX = Regex("(course|book|doc|chapter|lesson|module|resource|page|lecture|tailieu|bai-giang)")

private val ALLOWED_EXTERNAL_SCHEMES = setOf("tel", "mailto", "sms", "geo")
private val AUTO_LOGIN_HOSTS = setOf(
    "sso.hutech.edu.vn",
    "lms.hutech.edu.vn",
    "daotao.hutech.edu.vn",
    "sinhvien.hutech.edu.vn",
    "hocvudientu.hutech.edu.vn",
    "lib.hutech.edu.vn",
)

private fun buildDesktopUserAgent(context: Context): String {
    val defaultUa = runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault("")
    val chromeVer = Regex("Chrome/([0-9.]+)").find(defaultUa)?.groupValues?.getOrNull(1) ?: "131.0.0.0"
    return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVer Safari/537.36"
}

/** Xóa sạch cookie & WebStorage của cổng Web khi chuyển tài khoản hoặc đăng xuất. */
fun clearPortalSession() {
    runCatching {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
    }
}

/**
 * Cổng LMS / Thư viện / Workspace / Học phí / ĐKHP / HUTECH ID SSO tích hợp trong app:
 * - Thanh tiêu đề đầy đủ ngữ cảnh (Tên trang + khóa HTTPS/domain), Back/Forward, menu tiện ích.
 * - Thanh tiến trình phủ nổi mượt mà (không giật layout 2dp) + tự cuộn tab đang xem.
 * - Hỗ trợ tải tài liệu có kèm Cookie phiên WebView (DownloadManager) & nộp bài nhiều/đơn file (.pdf/.docx).
 * - Màn hình báo lỗi mất mạng/máy chủ thân thiện với nút Thử lại & Mở trình duyệt.
 * - Nền gốc mặc định (tránh vỡ độ tương phản chữ trắng nền trắng), tùy chọn bật Nền tối trong menu.
 * - Tự điền 2 pha an toàn trên HUTECH ID SSO (chỉ truyền mật khẩu khi thấy form thật, dừng ngay nếu có CAPTCHA hiển thị).
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppPortalScreen(
    initialUrl: String,
    darkTheme: Boolean,
    username: String,
    password: String,
    sv5tEvidences: List<Sv5tEvidence> = emptyList(),
    onAutoSaveTheory: suspend (String, String) -> vn.ehutech.pro.ui.StudyNoteActionResult,
    onOpenStudentQr: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val desktopUa = remember { buildDesktopUserAgent(context) }
    val mobileUa = remember { runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault(desktopUa) }

    var activeUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var canGoForward by remember { mutableStateOf(false) }
    var useDesktopMode by remember { mutableStateOf(PortalUiLayoutPolicy.DEFAULT_DESKTOP_MODE) }
    var forceDarkCss by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showPortalSelector by remember { mutableStateOf(false) }
    var showBookSummary by remember { mutableStateOf(false) }
    var clearHistoryOnNextFinish by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val initialUrlTracker = remember { InitialUrlLoadTracker() }
    val autoLoginSubmittedAt = remember { mutableMapOf<String, Long>() }
    val extractedUrls = remember { mutableSetOf<String>() }
    val attemptedNoteSaveUrls=remember{mutableSetOf<String>()}
    val noteScope=rememberCoroutineScope()
    var fileUploadCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var pendingFileMimeTypes by remember { mutableStateOf<Array<String>>(arrayOf("*/*")) }
    var pendingFileMulti by remember { mutableStateOf(false) }
    var showSv5tUploadSheet by remember { mutableStateOf(false) }
    val sv5tWithPhotos = remember(sv5tEvidences) {
        sv5tEvidences.filter { it.photoPath.isNotBlank() && File(it.photoPath).exists() }
    }

    val singleFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        fileUploadCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        fileUploadCallback = null
    }
    val multiFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        fileUploadCallback?.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null)
        fileUploadCallback = null
    }

    val activeTabId = remember(activeUrl) { PortalUiLayoutPolicy.resolveActiveTabId(activeUrl) }
    fun selectPortal(id: String, openHome: Boolean = false) {
        val tab = PortalUiLayoutPolicy.PORTAL_TABS.firstOrNull { it.id == id } ?: return
        val wv = webViewRef ?: return
        if (!openHome && PortalUiLayoutPolicy.resolveActiveTabId(activeUrl) == id) return
        loadError = null
        clearHistoryOnNextFinish = true
        activeUrl = tab.url
        wv.loadUrl(tab.url)
    }

    LaunchedEffect(initialUrl, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (initialUrlTracker.shouldLoadInEffect(wv, initialUrl)) {
            loadError = null
            activeUrl = initialUrl
            wv.loadUrl(initialUrl)
        }
    }

    // Chỉ áp lại CSS khi người dùng đổi tùy chọn Nền tối/Nền gốc (không chạy mỗi nhịp progress!)
    LaunchedEffect(forceDarkCss, webViewRef) {
        webViewRef?.let { wv ->
            wv.setBackgroundColor(
                if (forceDarkCss || darkTheme) android.graphics.Color.parseColor("#0B0F17")
                else android.graphics.Color.parseColor("#F4F7FC"),
            )
            wv.evaluateJavascript(buildUnifiedThemeJs(forceDarkCss), null)
        }
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onClose()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // 1. Thanh App Bar siêu gọn 1 hàng (cảm giác app native, không giống trình duyệt)
        val currentPortalLabel = remember(activeTabId) {
            PortalUiLayoutPolicy.PORTAL_TABS.firstOrNull { it.id == activeTabId }?.label ?: "HUTECH"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Về ứng dụng",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(21.dp),
                )
            }

            Text(
                text = currentPortalLabel,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Box {
                IconButton(onClick = { showMenu = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Tùy chọn $currentPortalLabel", modifier = Modifier.size(20.dp))
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Trang chính $currentPortalLabel") },
                        enabled = activeTabId != null,
                        onClick = {
                            showMenu = false
                            activeTabId?.let { selectPortal(it, openHome = true) }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Mã QR sinh viên") },
                        onClick = {
                            showMenu = false
                            onOpenStudentQr()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Tóm tắt đoạn trích sách") },
                        onClick = {
                            showMenu = false
                            showBookSummary = true
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Tải lại trang") },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            loadError = null
                            autoLoginSubmittedAt.clear()
                            webViewRef?.reload()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Trang tiếp theo") },
                        enabled = canGoForward,
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            webViewRef?.goForward()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (useDesktopMode) "Chuyển bản điện thoại" else "Chuyển bản máy tính") },
                        leadingIcon = {
                            Icon(
                                if (useDesktopMode) Icons.Rounded.PhoneAndroid else Icons.Rounded.Computer,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            showMenu = false
                            useDesktopMode = !useDesktopMode
                            webViewRef?.let { wv ->
                                wv.settings.userAgentString = if (useDesktopMode) desktopUa else mobileUa
                                wv.reload()
                            }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (forceDarkCss) "Dùng màu gốc trang web" else "Bật nền tối trang web") },
                        leadingIcon = { Icon(Icons.Rounded.DarkMode, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            forceDarkCss = !forceDarkCss
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Mở bằng trình duyệt ngoài") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeUrl))) }
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Xóa phiên đăng nhập web") },
                        leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            clearPortalSession()
                            autoLoginSubmittedAt.clear()
                            webViewRef?.reload()
                            Toast.makeText(context, "Đã làm mới phiên web", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Thoát về Trang chủ")
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(horizontal = 8.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { selectPortal("lms") },
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                shape = RoundedCornerShape(6.dp),
            ) {
                Text("LMS", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                OutlinedButton(
                    onClick = { showPortalSelector = true },
                    modifier = Modifier.fillMaxWidth().fillMaxHeight().heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text("Cổng khác", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                DropdownMenu(
                    expanded = showPortalSelector,
                    onDismissRequest = { showPortalSelector = false },
                ) {
                    PortalUiLayoutPolicy.PORTAL_TABS.filter { it.id != "lms" }.forEach { tab ->
                        DropdownMenuItem(
                            text = { Text(tab.label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = {
                                showPortalSelector = false
                                selectPortal(tab.id)
                            },
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

        // 3. Khung WebView + thanh tiến trình phủ nổi (0 giật layout) + màn hình lỗi thân thiện
        val animatedProgress by animateFloatAsState(
            targetValue = (progress / 100f).coerceIn(0f, 1f),
            label = "webProgress",
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                onRelease = { wv ->
                    initialUrlTracker.onViewReleased(wv)
                    fileUploadCallback?.onReceiveValue(null)
                    fileUploadCallback = null
                    runCatching {
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.setDownloadListener(null)
                        wv.webChromeClient = null
                        wv.webViewClient = WebViewClient()
                        wv.removeAllViews()
                        wv.destroy()
                    }
                    if (webViewRef === wv) webViewRef = null
                },
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(
                            if (forceDarkCss || darkTheme) android.graphics.Color.parseColor("#0B0F17")
                            else android.graphics.Color.parseColor("#F4F7FC"),
                        )
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.userAgentString = if (useDesktopMode) desktopUa else mobileUa
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = true
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

                        // Tải tệp có đính kèm Cookie & User-Agent của phiên WebView (tránh lỗi 401 khi tải tài liệu LMS)
                        setDownloadListener(
                            DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                                val parsed = runCatching { Uri.parse(url) }.getOrNull()
                                val scheme = parsed?.scheme?.lowercase().orEmpty()
                                if (scheme == "http" || scheme == "https") {
                                    runCatching {
                                        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                                        val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                                        val cookie = CookieManager.getInstance().getCookie(url)
                                        val req = DownloadManager.Request(parsed).apply {
                                            setMimeType(mimetype)
                                            if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                                            if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                                            setTitle(fileName)
                                            setDescription("Đang tải từ eHutech Pro")
                                            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                                        }
                                        dm.enqueue(req)
                                        Toast.makeText(ctx, "Đang tải: $fileName", Toast.LENGTH_SHORT).show()
                                    }.onFailure {
                                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, parsed)) }
                                    }
                                } else {
                                    Toast.makeText(ctx, "Hãy mở bằng trình duyệt ngoài để tải tệp này.", Toast.LENGTH_SHORT).show()
                                }
                            },
                        )

                        // Tự điền 2 pha: kiểm tra có ô mật khẩu hiển thị trước khi truyền credential vào JS
                        fun triggerSafeAutoLogin(view: WebView?, url: String?) {
                            val host = runCatching { Uri.parse(url ?: "").host?.lowercase() }.getOrNull().orEmpty()
                            if (username.isBlank() || password.isBlank() || host !in AUTO_LOGIN_HOSTS) return
                            val lastAt = autoLoginSubmittedAt[host] ?: 0L
                            if (System.currentTimeMillis() - lastAt < 15_000L) return

                            val isSso = host == "sso.hutech.edu.vn"
                            view?.evaluateJavascript(buildLoginFormProbeJs()) { probe ->
                                if (probe == "\"READY\"") {
                                    view.evaluateJavascript(buildSafeAutoLoginJs(username, password, isSso)) { res ->
                                        if (res == "\"SUBMITTED\"") {
                                            autoLoginSubmittedAt[host] = System.currentTimeMillis()
                                        }
                                    }
                                } else if (isSso) {
                                    // Angular SPA trên sso.hutech.edu.vn có thể render trễ sau khi tải bundle
                                    view.postDelayed(
                                        {
                                            if (System.currentTimeMillis() - (autoLoginSubmittedAt[host] ?: 0L) < 15_000L) return@postDelayed
                                            view.evaluateJavascript(buildLoginFormProbeJs()) { probe2 ->
                                                if (probe2 == "\"READY\"") {
                                                    view.evaluateJavascript(buildSafeAutoLoginJs(username, password, true)) { res2 ->
                                                        if (res2 == "\"SUBMITTED\"") {
                                                            autoLoginSubmittedAt[host] = System.currentTimeMillis()
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        1500L,
                                    )
                                }
                            }
                        }

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val uri = request?.url ?: return false
                                val scheme = uri.scheme?.lowercase().orEmpty()
                                if (scheme == "http" || scheme == "https") {
                                    loadError = null
                                    return false
                                }
                                if (scheme in ALLOWED_EXTERNAL_SCHEMES) {
                                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                                }
                                return true
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                loadError = null
                                if (!url.isNullOrBlank()) activeUrl = url
                                canGoForward = view?.canGoForward() == true
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                if (!url.isNullOrBlank()) activeUrl = url
                                canGoForward = view?.canGoForward() == true
                                triggerSafeAutoLogin(view, url)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                super.onReceivedError(view, request, error)
                                if (request?.isForMainFrame == true) {
                                    loadError = "Không thể kết nối tới cổng HUTECH (${error?.description ?: "Lỗi mạng"})."
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: WebResourceResponse?,
                            ) {
                                super.onReceivedHttpError(view, request, errorResponse)
                                val code = errorResponse?.statusCode ?: 0
                                if (request?.isForMainFrame == true && code >= 500) {
                                    loadError = "Máy chủ HUTECH đang quá tải hoặc bảo trì (HTTP $code)."
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (clearHistoryOnNextFinish) {
                                    clearHistoryOnNextFinish = false
                                    view?.clearHistory()
                                }
                                if (!url.isNullOrBlank()) activeUrl = url
                                canGoForward = view?.canGoForward() == true
                                CookieManager.getInstance().flush()
                                view?.evaluateJavascript(buildUnifiedThemeJs(forceDarkCss), null)
                                triggerSafeAutoLogin(view, url)

                                val uri = runCatching { Uri.parse(url ?: "") }.getOrNull()
                                val host = uri?.host?.lowercase().orEmpty()
                                val path = uri?.path?.lowercase().orEmpty()
                                val cleanUrl = url.orEmpty()
                                val looksLikeStudyContent = STUDY_CONTENT_REGEX.containsMatchIn(path)
                                if ((host == "lms.hutech.edu.vn" || host == "lib.hutech.edu.vn") && looksLikeStudyContent && cleanUrl !in extractedUrls && cleanUrl !in attemptedNoteSaveUrls) {
                                    view?.evaluateJavascript(buildAutoExtractTheoryJs()) { raw ->
                                        if (!raw.isNullOrBlank() && raw != "null") {
                                            runCatching {
                                                val jsonStr = JSONObject("{\"v\":$raw}").optString("v")
                                                if (jsonStr.isNotBlank()) {
                                                    val obj = JSONObject(jsonStr)
                                                    val title = obj.optString("title").trim()
                                                    val text = obj.optString("text").trim()
                                                    if (title.isNotBlank() && text.length >= 220) {
                                                        if(attemptedNoteSaveUrls.add(cleanUrl))noteScope.launch {
                                                            if(onAutoSaveTheory(title,text.take(15_000))==vn.ehutech.pro.ui.StudyNoteActionResult.SAVED)
                                                                extractedUrls.add(cleanUrl)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }

                            override fun onShowFileChooser(
                                webView: WebView?,
                                filePathCallback: ValueCallback<Array<Uri>>?,
                                fileChooserParams: FileChooserParams?,
                            ): Boolean {
                                fileUploadCallback?.onReceiveValue(null)
                                fileUploadCallback = filePathCallback
                                val mimeTypes = resolveAcceptMimeTypes(fileChooserParams?.acceptTypes)
                                val isMulti = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                                if (sv5tWithPhotos.isNotEmpty()) {
                                    pendingFileMimeTypes = mimeTypes
                                    pendingFileMulti = isMulti
                                    showSv5tUploadSheet = true
                                    return true
                                }
                                return runCatching {
                                    if (isMulti) multiFileLauncher.launch(mimeTypes) else singleFileLauncher.launch(mimeTypes)
                                    true
                                }.getOrElse {
                                    fileUploadCallback?.onReceiveValue(null)
                                    fileUploadCallback = null
                                    false
                                }
                            }
                        }

                        initialUrlTracker.recordFactoryLoad(this, initialUrl)
                        webViewRef = this
                        if (initialUrl.isNotBlank()) loadUrl(initialUrl)
                    }
                },
            )

            // Thanh tiến trình phủ nổi mượt mà trên cạnh trên WebView (0 giật layout)
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .align(Alignment.TopCenter)
                    .alpha(if (progress in 1..99) 1f else 0f),
            )

            // Màn hình lỗi kết nối/máy chủ thân thiện thay cho trang lỗi thô của Chromium
            val errMsg = loadError
            if (errMsg != null) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Top,
                    ) {
                        Icon(
                            Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Không tải được trang web",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(20.dp))
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    loadError = null
                                    webViewRef?.reload()
                                },
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Thử lại", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(activeUrl))) }
                                },
                                shape = RoundedCornerShape(7.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            ) {
                                Text("Mở trình duyệt")
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheet chọn nhanh ảnh minh chứng SV5T từ bộ nhớ riêng hoặc mở tệp từ điện thoại
    if (showSv5tUploadSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                showSv5tUploadSheet = false
                fileUploadCallback?.onReceiveValue(null)
                fileUploadCallback = null
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Chọn ảnh nộp minh chứng", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = {
                        showSv5tUploadSheet = false
                        runCatching {
                            if (pendingFileMulti) multiFileLauncher.launch(pendingFileMimeTypes)
                            else singleFileLauncher.launch(pendingFileMimeTypes)
                        }.onFailure {
                            fileUploadCallback?.onReceiveValue(null)
                            fileUploadCallback = null
                        }
                    },
                    shape = RoundedCornerShape(7.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Chọn tệp từ điện thoại", fontWeight = FontWeight.Bold)
                }

                Text(
                    text = "Kho Minh Chứng SV5T (${sv5tWithPhotos.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )

                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sv5tWithPhotos, key = { it.id }) { ev ->
                        var bmp by remember(ev.photoPath) { mutableStateOf<android.graphics.Bitmap?>(null) }
                        LaunchedEffect(ev.photoPath) {
                            bmp = withContext(Dispatchers.IO) { Sv5tPhotoStore.decodeThumbnail(ev.photoPath, 180) }
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    showSv5tUploadSheet = false
                                    val uri = runCatching { Sv5tPhotoStore.uriForFile(context, File(ev.photoPath)) }.getOrNull()
                                    fileUploadCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
                                    fileUploadCallback = null
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surface),
                                ) {
                                    bmp?.let {
                                        Image(
                                            bitmap = it.asImageBitmap(),
                                            contentDescription = ev.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ev.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = listOf(ev.criterion, ev.eventDate).filter { it.isNotBlank() }.joinToString(" • "),
                                        fontSize = 12.sp,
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

    if (showBookSummary) {
        BookExcerptSummaryDialog(onClose = { showBookSummary = false })
    }
}

@Composable
private fun BookExcerptSummaryDialog(
    onClose: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val cfg = LocalConfiguration.current
    val staged = cfg.fontScale > 1.3f
    val bodyMax = (cfg.screenHeightDp * 0.56f).coerceAtLeast(180f).dp

    var step by remember { mutableIntStateOf(0) }
    var book by remember { mutableStateOf("") }
    var chapter by remember { mutableStateOf("") }
    var pages by remember { mutableStateOf("") }
    var excerpt by remember { mutableStateOf("") }
    var allowed by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<BookExcerptSummary.Draft?>(null) }
    var copied by remember { mutableStateOf(false) }

    val bookTooLong = book.trim().length > 180
    val chapterTooLong = chapter.trim().length > 180
    val pagesTooLong = pages.trim().length > 180
    val overLimit = excerpt.length > BookExcerptSummary.MAX_EXCERPT_CHARS
    fun inputAccepted(): Boolean = !bookTooLong && !chapterTooLong && !pagesTooLong && !overLimit
    fun invalidatePreview() {
        preview = null
        copied = false
        warning = null
    }

    val previewAction: @Composable () -> Unit = {
        Button(
            onClick = {
                invalidatePreview()
                if (!allowed || !inputAccepted()) return@Button
                preview = BookExcerptSummary.prepare(
                    input = BookExcerptSummary.Input.USER_PROVIDED_TEXT,
                    confirmedAllowedToCopy = allowed,
                    citation = BookExcerptSummary.Citation(book, chapter, pages),
                    excerpt = excerpt,
                )
                if (preview != null && staged) step = 3
                if (preview == null) warning = "Chưa đủ thông tin hoặc câu hoàn chỉnh. Kiểm tra tên sách và đoạn trích."
            },
            enabled = allowed && book.isNotBlank() && excerpt.isNotBlank() && inputAccepted(),
            modifier = (if (staged) Modifier else Modifier.fillMaxWidth()).heightIn(min = 48.dp),
            shape = RoundedCornerShape(6.dp),
        ) { Text("Xem ý chính", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
    }

    val copyAction: @Composable (BookExcerptSummary.Draft, String) -> Unit = { draft, copyText ->
        OutlinedButton(
            onClick = {
                if (preview !== draft || !allowed || !inputAccepted()) return@OutlinedButton
                copied = false
                warning = null
                runCatching {
                    clipboard.setText(AnnotatedString(copyText))
                }.onSuccess { copied = true }
                    .onFailure { warning = "Không sao chép được. Hãy thử lại." }
            },
            modifier = (if (staged) Modifier else Modifier.fillMaxWidth()).heightIn(min = 48.dp),
            shape = RoundedCornerShape(6.dp),
        ) { Text("Sao chép", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
    }

    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(8.dp),
        title = {
            Text(
                if (!staged) "Tóm tắt sách"
                else listOf("1/4 · Nguồn", "2/4 · Đoạn trích", "3/4 · Quyền sao chép", "4/4 · Xem trước")[step],
            )
        },
        text = {
            androidx.compose.runtime.key(if (staged) step else -1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = bodyMax)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!staged || step == 0) {
                        Text("Dán đoạn được phép sao chép (không tự trích PDF).")
                        OutlinedTextField(
                            value = book,
                            onValueChange = { book = it; invalidatePreview() },
                            label = { Text("Tên sách") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (bookTooLong) Text("Tên sách tối đa 180 ký tự.", color = MaterialTheme.colorScheme.error)
                        OutlinedTextField(
                            value = chapter,
                            onValueChange = { chapter = it; invalidatePreview() },
                            label = { Text("Chương/mục (tùy chọn)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (chapterTooLong) Text("Chương/mục tối đa 180 ký tự.", color = MaterialTheme.colorScheme.error)
                        OutlinedTextField(
                            value = pages,
                            onValueChange = { pages = it; invalidatePreview() },
                            label = { Text("Trang (tùy chọn)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (pagesTooLong) Text("Trang tối đa 180 ký tự.", color = MaterialTheme.colorScheme.error)
                    }
                    if (!staged || step == 1) {
                        OutlinedTextField(
                            value = excerpt,
                            onValueChange = { excerpt = it; invalidatePreview() },
                            label = { Text("Đoạn trích (tối đa 12.000 ký tự)") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (overLimit) {
                            Text("Đoạn trích vượt 12.000 ký tự, hãy rút gọn bớt.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (!staged || step == 2) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = allowed,
                                onCheckedChange = { allowed = it; invalidatePreview() },
                            )
                            Text("Tôi được phép sao chép đoạn và nguồn đang nhập.")
                        }
                        if (!staged) previewAction()
                    }
                    warning?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (!staged || step == 3) {
                        preview?.let { draft ->
                            val copyText = draft.subject + "\n\n" + draft.content
                            Text(copyText)
                            if (!staged) copyAction(draft, copyText)
                            if (copied) Text("Đã sao chép vào bộ nhớ tạm.")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!staged) {
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                ) { Text("Đóng") }
            } else {
                when (step) {
                    0, 1 -> TextButton(
                        onClick = { step++ },
                        enabled = if (step == 0) book.isNotBlank() && !bookTooLong && !chapterTooLong && !pagesTooLong
                        else excerpt.isNotBlank() && !overLimit,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(6.dp),
                    ) { Text("Tiếp") }
                    2 -> previewAction()
                    else -> preview?.let { draft -> copyAction(draft, draft.subject + "\n\n" + draft.content) }
                }
            }
        },
        dismissButton = if (!staged) null else ({
            Row {
                if (step > 0) {
                    TextButton(
                        onClick = { step-- },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(6.dp),
                    ) { Text("Lùi") }
                }
                TextButton(
                    onClick = onClose,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(6.dp),
                ) { Text("Đóng") }
            }
        }),
    )
}

private fun resolveAcceptMimeTypes(acceptTypes: Array<String>?): Array<String> {
    if (acceptTypes.isNullOrEmpty()) return arrayOf("*/*")
    val resolved = mutableListOf<String>()
    for (raw in acceptTypes) {
        val parts = raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
        for (p in parts) {
            if (p.contains("/")) {
                resolved.add(p)
            } else if (p.startsWith(".")) {
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(p.removePrefix(".").lowercase())
                if (!mime.isNullOrBlank()) resolved.add(mime) else return arrayOf("*/*")
            } else {
                return arrayOf("*/*")
            }
        }
    }
    return if (resolved.isEmpty()) arrayOf("*/*") else resolved.distinct().toTypedArray()
}

private fun buildUnifiedThemeJs(forceDarkCss: Boolean): String {
    val darkExtra = if (forceDarkCss) {
        """
        html { filter: invert(0.92) hue-rotate(180deg) !important; background-color: #0B0F17 !important; }
        img, video, picture, canvas, svg { filter: invert(1) hue-rotate(180deg) !important; }
        """.trimIndent()
    } else {
        ""
    }

    val css = """
        html, body { -webkit-overflow-scrolling: touch; overscroll-behavior-y: contain; }
        img, video { max-width: 100%; height: auto; }
        .table-responsive { overflow-x: auto; -webkit-overflow-scrolling: touch; }
        $darkExtra
    """.trimIndent().replace("\n", " ").replace("'", "\\'")

    return """
        (function() {
            var id = 'ehutech-pro-unified-style';
            var st = document.getElementById(id);
            if (!st) {
                st = document.createElement('style');
                st.id = id;
                (document.head || document.documentElement).appendChild(st);
            }
            st.textContent = '$css';
        })();
    """.trimIndent()
}

/** Pha 1 (không chứa mật khẩu): kiểm tra xem trang có ô nhập mật khẩu đang hiển thị thật không. */
private fun buildLoginFormProbeJs(): String = """
    (function() {
        if (window.__ehutechAutoLoginDone) return 'DONE';
        var inputs = document.querySelectorAll('input[type="password"]:not([disabled])');
        for (var i = 0; i < inputs.length; i++) {
            var st = window.getComputedStyle(inputs[i]);
            var r = inputs[i].getBoundingClientRect();
            if (st.display !== 'none' && st.visibility !== 'hidden' && r.width > 10 && r.height > 10) {
                return 'READY';
            }
        }
        return 'NO_FORM';
    })();
""".trimIndent()

/**
 * Pha 2: Tự điền MSSV & mật khẩu tương thích HUTECH ID (Angular SPA tại sso.hutech.edu.vn) và *.hutech.edu.vn.
 * - Kiểm tra `isVisible()` cho cả ô username lẫn nút submit (tránh bấm nhầm nút ẩn).
 * - Dừng ngay nếu thấy widget CAPTCHA hiển thị thật (không bao giờ giải/vượt CAPTCHA).
 */
private fun buildSafeAutoLoginJs(username: String, password: String, isSso: Boolean): String {
    val uJson = JSONObject.quote(username)
    val pJson = JSONObject.quote(password)
    return """
        (function() {
            if (window.__ehutechAutoLoginDone) return 'SUBMITTED';
            var u = $uJson;
            var p = $pJson;

            function isVisible(el) {
                if (!el) return false;
                var style = window.getComputedStyle(el);
                if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') return false;
                var r = el.getBoundingClientRect();
                return r.width > 10 && r.height > 10;
            }

            function hasVisibleCaptcha() {
                var nodes = document.querySelectorAll('iframe[src*="recaptcha/api2/bframe"], iframe[src*="turnstile"], iframe[src*="hcaptcha"], .g-recaptcha iframe, .h-captcha iframe');
                for (var i = 0; i < nodes.length; i++) {
                    if (isVisible(nodes[i])) return true;
                }
                return false;
            }

            function findFirstVisible(scope, selector) {
                var els = scope.querySelectorAll(selector);
                for (var i = 0; i < els.length; i++) {
                    if (isVisible(els[i])) return els[i];
                }
                return null;
            }

            function findUserInput(scope) {
                var preferred = findFirstVisible(
                    scope,
                    'input[name*="user" i], input[name*="mssv" i], input[name*="email" i], input[name*="account" i], input[formcontrolname*="user" i], input[formcontrolname*="email" i], input[formcontrolname*="account" i], input[id*="user" i], input[id*="username" i], input[type="email"], input[autocomplete="username"]'
                );
                if (preferred) return preferred;
                var candidates = scope.querySelectorAll('input[type="text"], input:not([type])');
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var ph = (el.placeholder || '').toLowerCase();
                    if (ph.indexOf('tìm') !== -1 || ph.indexOf('search') !== -1) continue;
                    if (!isVisible(el)) continue;
                    return el;
                }
                return null;
            }

            function findSubmitButton(scope) {
                var direct = findFirstVisible(
                    scope,
                    'button[type="submit"], input[type="submit"], button[class*="login" i], button[class*="submit" i], button[id*="login" i]'
                );
                if (direct) return direct;
                var btns = scope.querySelectorAll('button, input[type="button"], a[role="button"]');
                for (var i = 0; i < btns.length; i++) {
                    if (!isVisible(btns[i])) continue;
                    var t = (btns[i].innerText || btns[i].value || '').trim().toLowerCase();
                    if (t === 'đăng nhập' || t === 'login' || t === 'sign in' || t.indexOf('đăng nhập') !== -1) {
                        return btns[i];
                    }
                }
                return null;
            }

            function fill(el, val) {
                try {
                    var setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;
                    el.focus();
                    setter.call(el, val);
                } catch (e) {
                    el.value = val;
                }
                el.dispatchEvent(new Event('input', { bubbles: true }));
                el.dispatchEvent(new Event('change', { bubbles: true }));
                el.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true }));
                el.dispatchEvent(new Event('blur', { bubbles: true }));
            }

            var passInput = findFirstVisible(document, 'input[type="password"]:not([disabled])');
            if (!passInput) return 'NO_FORM';

            var form = passInput.closest('form') || document;
            var userInput = findUserInput(form) || findUserInput(document);
            if (!userInput) return 'NO_USER';

            fill(userInput, u);
            fill(passInput, p);

            if (hasVisibleCaptcha()) {
                window.__ehutechAutoLoginDone = true;
                return 'HAS_CAPTCHA';
            }

            var btn = findSubmitButton(form) || findSubmitButton(document);
            if (btn) {
                window.__ehutechAutoLoginDone = true;
                setTimeout(function() {
                    if (hasVisibleCaptcha()) return;
                    if (!btn.disabled && !btn.hasAttribute('disabled')) {
                        btn.click();
                    } else {
                        setTimeout(function() {
                            if (!hasVisibleCaptcha() && !btn.disabled && !btn.hasAttribute('disabled')) {
                                btn.click();
                            }
                        }, 500);
                    }
                }, ${if (isSso) 400 else 300});
                return 'SUBMITTED';
            }
            return 'FILLED';
        })();
    """.trimIndent()
}

private fun buildAutoExtractTheoryJs(): String = """
    (function() {
        var url = (window.location.href || '').toLowerCase();
        if (document.querySelector('input[type="password"]')) return '';
        if (/quiz|exam|test|attempt|assessment|problem/.test(url)) return '';
        if (document.querySelectorAll('input[type="radio"], .xblock-student_view-problem, .problem-header').length >= 2) return '';
        var root = document.querySelector('main, article, .course-content, .book-detail, #main-content');
        if (!root) return '';
        var text = (root.innerText || '').replace(/\s+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim();
        if (text.length < 220) return '';
        var title = (document.title || 'Tài liệu HUTECH').split('|')[0].trim();
        return JSON.stringify({ title: title, text: text });
    })();
""".trimIndent()
