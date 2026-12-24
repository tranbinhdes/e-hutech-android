package vn.ehutech.pro.domain

import java.net.URI

data class PortalUiTab(
    val id: String,
    val label: String,
    val url: String,
    val matchHosts: Set<String>,
)

/**
 * Pure UI/layout policy for InAppPortalScreen:
 * - Mobile responsive viewport by default (prevents desktop CHỨC NĂNG sidebar collisions on mobile).
 * - Unambiguous unique tab IDs and disjoint host sets (prevents double-highlighting Học phí / ĐKHP,
 *   tracks observed LMS redirect host apps.lms.hutech.edu.vn, and never infers an unverified ĐKHP route).
 */
object PortalUiLayoutPolicy {

    const val DEFAULT_DESKTOP_MODE: Boolean = false

    val PORTAL_TABS: List<PortalUiTab> = listOf(
        PortalUiTab("lms", "LMS", "https://lms.hutech.edu.vn", setOf("lms.hutech.edu.vn", "apps.lms.hutech.edu.vn")),
        PortalUiTab("lib", "Thư viện", "https://lib.hutech.edu.vn", setOf("lib.hutech.edu.vn")),
        PortalUiTab("workspace", "Workspace", "https://sinhvien.hutech.edu.vn/workspace", setOf("sinhvien.hutech.edu.vn")),
        PortalUiTab("hocvu", "Học vụ", "https://hocvudientu.hutech.edu.vn", setOf("hocvudientu.hutech.edu.vn")),
        PortalUiTab("sso", "SSO", "https://sso.hutech.edu.vn/", setOf("sso.hutech.edu.vn")),
    )

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return runCatching { URI(url.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
    }

    fun resolveActiveTabId(activeUrl: String?): String? {
        val host = extractHost(activeUrl)
        if (host.isEmpty()) return null
        return PORTAL_TABS.firstOrNull { host in it.matchHosts }?.id
    }
}

/**
 * Tracks the last parent-supplied `initialUrl` requested for an exact WebView instance (by identity `===`).
 * Never compares against `WebView.url`, which can be null during async first load or changed by SSO redirects/history.
 */
class InitialUrlLoadTracker {
    private var trackedView: Any? = null
    private var lastRequestedInitialUrl: String? = null

    /** Call in AndroidView factory immediately before `loadUrl(initialUrl)`. */
    fun recordFactoryLoad(view: Any, initialUrl: String) {
        if (initialUrl.isBlank()) return
        trackedView = view
        lastRequestedInitialUrl = initialUrl
    }

    /**
     * Call in `LaunchedEffect(initialUrl, webViewRef)`.
     * Returns true only for a genuinely new non-blank supplied `initialUrl` (or untracked replacement view).
     */
    fun shouldLoadInEffect(view: Any, initialUrl: String): Boolean {
        if (initialUrl.isBlank()) return false
        if (trackedView === view && lastRequestedInitialUrl == initialUrl) {
            return false
        }
        trackedView = view
        lastRequestedInitialUrl = initialUrl
        return true
    }

    /** Call in AndroidView `onRelease` so released WebView references are not retained. */
    fun onViewReleased(view: Any) {
        if (trackedView === view) {
            trackedView = null
            lastRequestedInitialUrl = null
        }
    }
}
