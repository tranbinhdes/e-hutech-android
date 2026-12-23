package vn.ehutech.pro.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import org.json.JSONObject
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import vn.ehutech.pro.ui.theme.HutechColors

private data class PortalTab(val label: String, val url: String)

private val PORTAL_TABS = listOf(
    PortalTab("LMS", "https://lms.hutech.edu.vn"),
    PortalTab("Thư viện", "https://lib.hutech.edu.vn"),
    PortalTab("Workspace", "https://sinhvien.hutech.edu.vn/workspace"),
    PortalTab("Học phí", "https://hocvudientu.hutech.edu.vn"),
    PortalTab("ĐKHP", "https://daotao.hutech.edu.vn/course-registration/"),
    PortalTab("SSO", "https://sso.hutech.edu.vn/"),
)

private const val DESKTOP_CHROME_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

/**
 * Cổng LMS / Thư viện / Workspace tích hợp trong app:
 * - Gửi Desktop User-Agent để mở đủ tính năng bản máy tính (bỏ giới hạn chỉ dùng trên PC).
 * - Tự động tiêm CSS đồng nhất phong cách & bố cục mobile với eHutech Pro (Dark/Light đồng bộ).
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
    var activeUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var progress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val autoLoginDoneHosts = remember { mutableSetOf<String>() }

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
                IconButton(onClick = { webViewRef?.reload() }) {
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

        // Thanh chuyển nhanh 5 cổng
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(PORTAL_TABS) { tab ->
                val selected = activeUrl.startsWith(tab.url, ignoreCase = true)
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
                    settings.userAgentString = DESKTOP_CHROME_UA
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false

                    fun triggerAutoLogin(view: WebView?, url: String?) {
                        val host = runCatching { Uri.parse(url ?: "").host?.lowercase() }.getOrNull().orEmpty()
                        if (
                            username.isNotBlank() &&
                            password.isNotBlank() &&
                            (host == "sso.hutech.edu.vn" || host == "hutech.edu.vn" || host.endsWith(".hutech.edu.vn")) &&
                            host !in autoLoginDoneHosts
                        ) {
                            view?.evaluateJavascript(buildSafeAutoLoginJs(username, password, isSso = host == "sso.hutech.edu.vn")) { res ->
                                if (res == "\"SUBMITTED\"") {
                                    autoLoginDoneHosts.add(host)
                                }
                            }
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            return false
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

                            val host = runCatching { Uri.parse(url ?: "").host?.lowercase() }.getOrNull().orEmpty()
                            // Tự động lưu tài liệu/bài giảng lý thuyết từ LMS & Thư viện (bỏ qua trang đăng nhập và bài kiểm tra)
                            if (host == "lms.hutech.edu.vn" || host == "lib.hutech.edu.vn") {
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
    val primary = if (darkTheme) "#4C8DFF" else "#0057D9"
    val darkExtra = if (darkTheme) {
        """
        body, .container, .container-fluid, main, section, .card, .panel, .modal-content {
            background-color: $bg !important;
            color: $text !important;
        }
        .card, .panel, .box, .list-group-item, table, tr, td, th, input, select, textarea {
            background-color: $surface !important;
            color: $text !important;
            border-color: $border !important;
        }
        a { color: $primary !important; }
        """.trimIndent()
    } else {
        ""
    }

    val css = """
        html, body {
            max-width: 100vw !important;
            overflow-x: hidden !important;
            font-family: -apple-system, Roboto, 'Segoe UI', sans-serif !important;
            background-color: $bg !important;
        }
        img, video { max-width: 100% !important; height: auto !important; }
        table { max-width: 100% !important; }
        .table-responsive { overflow-x: auto !important; -webkit-overflow-scrolling: touch !important; }
        button, .btn, input, select, textarea { border-radius: 10px !important; }
        .btn-primary { background-color: $primary !important; border-color: $primary !important; }
        $darkExtra
    """.trimIndent().replace("\n", " ").replace("'", "\\'")

    return """
        (function() {
            var vp = document.querySelector('meta[name="viewport"]');
            if (!vp) {
                vp = document.createElement('meta');
                vp.name = 'viewport';
                document.head.appendChild(vp);
            }
            vp.content = 'width=device-width, initial-scale=1.0, maximum-scale=2.0';
            var id = 'ehutech-pro-unified-style';
            var st = document.getElementById(id);
            if (!st) {
                st = document.createElement('style');
                st.id = id;
                document.head.appendChild(st);
            }
            st.textContent = '$css';
        })();
    """.trimIndent()
}

/**
 * Tự điền MSSV & mật khẩu tương thích HUTECH SSO (sso.hutech.edu.vn) và React/Next.js/Angular/ASP.NET trên *.hutech.edu.vn.
 * Hỗ trợ form SPA render chậm (tối đa 4 giây), không bao giờ vượt CAPTCHA, chỉ bấm 1 lần tránh lặp.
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

            function hasCaptcha() {
                return !!document.querySelector('iframe[src*="recaptcha"], iframe[src*="turnstile"], iframe[src*="hcaptcha"], .g-recaptcha, .h-captcha, [data-sitekey]');
            }

            function findUserInput(scope) {
                var preferred = scope.querySelector(
                    'input[name*="user" i], input[name*="mssv" i], input[name*="email" i], input[name*="account" i], input[formcontrolname*="user" i], input[formcontrolname*="email" i], input[formcontrolname*="account" i], input[id*="user" i], input[id*="username" i], input[type="email"], input[autocomplete="username"]'
                );
                if (preferred) return preferred;
                var candidates = scope.querySelectorAll('input[type="text"], input:not([type])');
                for (var i = 0; i < candidates.length; i++) {
                    var el = candidates[i];
                    var ph = (el.placeholder || '').toLowerCase();
                    if (ph.indexOf('tìm') !== -1 || ph.indexOf('search') !== -1) continue;
                    if (el.offsetParent === null) continue;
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
                if (hasCaptcha()) return 'HAS_CAPTCHA';
                var passInput = document.querySelector('input[type="password"]:not([disabled])');
                if (!passInput || passInput.offsetParent === null) return 'NO_FORM';

                var form = passInput.closest('form') || document;
                var userInput = findUserInput(form) || findUserInput(document);
                if (!userInput) return 'NO_USER';

                fill(userInput, u);
                fill(passInput, p);

                var btn = findSubmitButton(form) || findSubmitButton(document);
                if (btn) {
                    window.__ehutechAutoLoginDone = true;
                    setTimeout(function() {
                        if (!btn.disabled && !btn.hasAttribute('disabled')) {
                            btn.click();
                        } else {
                            setTimeout(function() {
                                if (!btn.disabled && !btn.hasAttribute('disabled')) btn.click();
                            }, 500);
                        }
                    }, 400);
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

/**
 * Tự động trích xuất nội dung bài giảng / tài liệu đọc từ LMS & Thư viện để nạp vào Trợ lý Ôn tập.
 * Bỏ qua hoàn toàn trang đăng nhập và trang bài kiểm tra / trắc nghiệm.
 */
private fun buildAutoExtractTheoryJs(): String = """
    (function() {
        var url = (window.location.href || '').toLowerCase();
        if (document.querySelector('input[type="password"]')) return '';
        if (/quiz|exam|test|attempt|assessment|problem/.test(url)) return '';
        if (document.querySelectorAll('input[type="radio"], .xblock-student_view-problem, .problem-header').length >= 2) return '';
        var root = document.querySelector('main, article, .course-content, .book-detail, #main-content') || document.body;
        if (!root) return '';
        var text = (root.innerText || '').replace(/\s+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim();
        if (text.length < 220) return '';
        var title = (document.title || 'Tài liệu HUTECH').split('|')[0].trim();
        return JSON.stringify({ title: title, text: text });
    })();
""".trimIndent()
