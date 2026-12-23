package vn.ehutech.pro.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject
import vn.ehutech.pro.ui.theme.HutechColors

private data class PortalTab(val label: String, val url: String, val matchHost: String)

private val PORTAL_TABS = listOf(
    PortalTab("LMS", "https://lms.hutech.edu.vn", "lms.hutech.edu.vn"),
    PortalTab("Thư viện", "https://lib.hutech.edu.vn", "lib.hutech.edu.vn"),
    PortalTab("Workspace", "https://sinhvien.hutech.edu.vn/workspace", "sinhvien.hutech.edu.vn"),
    PortalTab("Học phí", "https://hocvudientu.hutech.edu.vn", "hocvudientu.hutech.edu.vn"),
    PortalTab("ĐKHP", "https://daotao.hutech.edu.vn/course-registration/", "daotao.hutech.edu.vn"),
    PortalTab("SSO", "https://sso.hutech.edu.vn/", "sso.hutech.edu.vn"),
)

private const val DESKTOP_CHROME_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/**
 * Cổng LMS / Thư viện / Workspace / ĐKHP / HUTECH ID SSO tích hợp trong app:
 * - Gửi Desktop User-Agent để mở đủ tính năng bản máy tính.
 * - Hỗ trợ upload file (nộp bài LMS), tải tài liệu (DownloadListener), liên kết tel:/mailto:.
 * - Dọn dẹp WebView khi đóng (chống rò rỉ bộ nhớ).
 * - Không ép overflow-x: hidden hay height: auto lên SVG/iframe (tránh vỡ icon/bảng ĐKHP).
 * - Tự điền an toàn trên HUTECH ID (sso.hutech.edu.vn) và *.hutech.edu.vn (dừng ngay khi có CAPTCHA hiển thị).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppPortalScreen(
    initialUrl: String,
    darkTheme: Boolean,
    username: String,
    password: String,
    onAutoSaveTheory: (String, String) -> Unit,
    onOpenStudentQr: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var activeUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val autoLoginDoneHosts = remember { mutableSetOf<String>() }
    var fileUploadCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        fileUploadCallback?.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null)
        fileUploadCallback = null
    }

    DisposableEffect(Unit) {
        onDispose {
            fileUploadCallback?.onReceiveValue(null)
            fileUploadCallback = null
            runCatching {
                webViewRef?.stopLoading()
                webViewRef?.destroy()
            }
            webViewRef = null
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
            .navigationBarsPadding(),
    ) {
        // Thanh điều hướng đồng nhất eHutech Pro
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    val wv = webViewRef
                    if (wv != null && wv.canGoBack()) wv.goBack() else onClose()
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                }
                IconButton(onClick = {
                    autoLoginDoneHosts.clear()
                    webViewRef?.reload()
                }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Tải lại")
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenStudentQr),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(Icons.Rounded.Badge, contentDescription = null, tint = HutechColors.GoldDark, modifier = Modifier.size(16.dp))
                        Text("QR", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng")
                }
            }
        }

        // Thanh chuyển nhanh các cổng HUTECH
        val activeHost = remember(activeUrl) {
            runCatching { Uri.parse(activeUrl).host?.lowercase() }.getOrNull().orEmpty()
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(PORTAL_TABS) { tab ->
                val selected = activeHost == tab.matchHost
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            activeUrl = tab.url
                            webViewRef?.loadUrl(tab.url)
                        },
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }

        AndroidView(
            modifier = Modifier.fillMaxSize(),
            update = { wv ->
                wv.evaluateJavascript(buildUnifiedThemeJs(darkTheme), null)
            },
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(
                        if (darkTheme) android.graphics.Color.parseColor("#0B0F17")
                        else android.graphics.Color.parseColor("#F4F7FC"),
                    )
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.userAgentString = DESKTOP_CHROME_UA
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = true
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW

                    setDownloadListener(DownloadListener { url, _, _, _, _ ->
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            Toast.makeText(context, "Không thể tải tệp này.", Toast.LENGTH_SHORT).show()
                        }
                    })

                    fun triggerAutoLogin(view: WebView?, url: String?) {
                        val host = runCatching { Uri.parse(url ?: "").host?.lowercase() }.getOrNull().orEmpty()
                        if (
                            username.isNotBlank() &&
                            password.isNotBlank() &&
                            (host == "sso.hutech.edu.vn" || host == "hutech.edu.vn" || host.endsWith(".hutech.edu.vn")) &&
                            host !in autoLoginDoneHosts
                        ) {
                            view?.evaluateJavascript(
                                buildSafeAutoLoginJs(username, password, isSso = host == "sso.hutech.edu.vn"),
                            ) { res ->
                                if (res == "\"SUBMITTED\"") {
                                    autoLoginDoneHosts.add(host)
                                }
                            }
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme?.lowercase().orEmpty()
                            if (scheme == "http" || scheme == "https") {
                                return false
                            }
                            // Xử lý tel:, mailto:, intent:... bằng ứng dụng hệ thống thay vì lỗi ERR_UNKNOWN_URL_SCHEME
                            return runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                true
                            }.getOrDefault(true)
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            if (!url.isNullOrBlank()) activeUrl = url
                            triggerAutoLogin(view, url)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            if (!url.isNullOrBlank()) activeUrl = url
                            CookieManager.getInstance().flush()
                            view?.evaluateJavascript(buildUnifiedThemeJs(darkTheme), null)
                            triggerAutoLogin(view, url)

                            val uri = runCatching { Uri.parse(url ?: "") }.getOrNull()
                            val host = uri?.host?.lowercase().orEmpty()
                            val path = uri?.path?.lowercase().orEmpty()
                            val looksLikeStudyContent = Regex("(course|book|doc|chapter|lesson|module|resource|page|lecture|tailieu|bai-giang)").containsMatchIn(path)
                            if ((host == "lms.hutech.edu.vn" || host == "lib.hutech.edu.vn") && looksLikeStudyContent) {
                                view?.evaluateJavascript(buildAutoExtractTheoryJs()) { raw ->
                                    if (!raw.isNullOrBlank() && raw != "null") {
                                        runCatching {
                                            val jsonStr = JSONObject("{\"v\":$raw}").optString("v")
                                            if (jsonStr.isNotBlank()) {
                                                val obj = JSONObject(jsonStr)
                                                val title = obj.optString("title").trim()
                                                val text = obj.optString("text").trim()
                                                if (title.isNotBlank() && text.length >= 220) {
                                                    onAutoSaveTheory(title, text.take(15_000))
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
                            return runCatching {
                                val accept = fileChooserParams?.acceptTypes?.filter { it.isNotBlank() }?.toTypedArray()
                                fileChooserLauncher.launch(if (!accept.isNullOrEmpty()) accept else arrayOf("*/*"))
                                true
                            }.getOrElse {
                                fileUploadCallback?.onReceiveValue(null)
                                fileUploadCallback = null
                                false
                            }
                        }
                    }

                    webViewRef = this
                    loadUrl(initialUrl)
                }
            },
        )
    }
}

private fun buildUnifiedThemeJs(darkTheme: Boolean): String {
    val bg = if (darkTheme) "#0B0F17" else "#F4F7FC"
    val surface = if (darkTheme) "#131A27" else "#FFFFFF"
    val border = if (darkTheme) "#243047" else "#DDE5F2"
    val text = if (darkTheme) "#F1F5F9" else "#0F172A"
    val darkExtra = if (darkTheme) {
        """
        body, main, #page, .card, .panel, .modal-content {
            background-color: $bg !important;
            color: $text !important;
        }
        .card, .panel, .list-group-item, input, select, textarea {
            background-color: $surface !important;
            color: $text !important;
            border-color: $border !important;
        }
        """.trimIndent()
    } else {
        ""
    }

    // Không ép overflow-x: hidden hay height: auto lên SVG/iframe/table để không vỡ icon và bảng ĐKHP
    val css = """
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

/**
 * Tự điền MSSV & mật khẩu tương thích HUTECH ID (Angular SPA tại sso.hutech.edu.vn) và *.hutech.edu.vn.
 * - Chỉ bỏ qua khi thấy widget CAPTCHA hiển thị thật (tránh nhầm thư viện reCAPTCHA nền chưa kích hoạt).
 * - Không bao giờ giải hoặc vượt CAPTCHA.
 */
private fun buildSafeAutoLoginJs(username: String, password: String, isSso: Boolean): String {
    val uJson = JSONObject.quote(username)
    val pJson = JSONObject.quote(password)
    return """
        (function() {
            if (window.__ehutechAutoLoginDone) return 'SUBMITTED';
            var u = $uJson;
            var p = $pJson;
            var isSso = ${if (isSso) "true" else "false"};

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

            function findUserInput(scope) {
                var preferred = scope.querySelector(
                    'input[name*="user" i], input[name*="mssv" i], input[name*="email" i], input[name*="account" i], input[formcontrolname*="user" i], input[formcontrolname*="email" i], input[formcontrolname*="account" i], input[id*="user" i], input[id*="username" i], input[type="email"], input[autocomplete="username"]'
                );
                if (preferred && isVisible(preferred)) return preferred;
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
                var direct = scope.querySelector('button[type="submit"], input[type="submit"], button[class*="login" i], button[class*="submit" i], button[id*="login" i]');
                if (direct) return direct;
                var btns = scope.querySelectorAll('button, input[type="button"], a[role="button"]');
                for (var i = 0; i < btns.length; i++) {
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

            function tryFillAndSubmit() {
                if (window.__ehutechAutoLoginDone) return 'SUBMITTED';
                var passInput = document.querySelector('input[type="password"]:not([disabled])');
                if (!passInput || !isVisible(passInput)) return 'NO_FORM';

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
                    }, 350);
                    return 'SUBMITTED';
                }
                return 'FILLED';
            }

            var first = tryFillAndSubmit();
            if (first === 'SUBMITTED' || first === 'HAS_CAPTCHA') return first;

            if (!window.__ehutechAutoLoginTimer) {
                var tries = 0;
                var maxTries = isSso ? 30 : 12;
                window.__ehutechAutoLoginTimer = setInterval(function() {
                    tries++;
                    var r = tryFillAndSubmit();
                    if (r === 'SUBMITTED' || r === 'HAS_CAPTCHA' || tries >= maxTries) {
                        clearInterval(window.__ehutechAutoLoginTimer);
                        window.__ehutechAutoLoginTimer = null;
                    }
                }, 400);
            }
            return 'WATCHING';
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
