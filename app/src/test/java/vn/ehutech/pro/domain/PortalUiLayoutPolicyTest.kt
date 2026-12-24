package vn.ehutech.pro.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortalUiLayoutPolicyTest {

    private class FakeWebView {
        var currentUrl: String? = null
        val loadedUrls = mutableListOf<String>()
        val history = mutableListOf<String>()

        fun loadUrl(url: String) {
            loadedUrls.add(url)
            // Simulate async Chromium load: currentUrl stays null until redirect/commit
        }

        fun simulateRedirectOrCommit(url: String) {
            currentUrl = url
            history.add(url)
        }

        fun simulateBack() {
            if (history.size > 1) {
                history.removeAt(history.lastIndex)
                currentUrl = history.last()
            }
        }
    }

    @Test
    fun defaultViewport_isMobileResponsiveNotDesktop() {
        assertFalse(PortalUiLayoutPolicy.DEFAULT_DESKTOP_MODE)
    }

    @Test
    fun portalTabs_haveUniqueIdsAndDisjointHostsWithNoDoubleHighlightOrInferredDkhp() {
        val ids = PortalUiLayoutPolicy.PORTAL_TABS.map { it.id }
        val allHosts = PortalUiLayoutPolicy.PORTAL_TABS.flatMap { it.matchHosts }
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(allHosts.size, allHosts.distinct().size)
        for (tab in PortalUiLayoutPolicy.PORTAL_TABS) {
            assertFalse("Must not infer #/dkhp", tab.url.contains("#/dkhp"))
        }

        assertEquals("workspace", PortalUiLayoutPolicy.resolveActiveTabId("https://sinhvien.hutech.edu.vn/workspace"))
        assertEquals("workspace", PortalUiLayoutPolicy.resolveActiveTabId("https://sinhvien.hutech.edu.vn/login?redirect=%2F"))
        assertEquals("hocvu", PortalUiLayoutPolicy.resolveActiveTabId("https://hocvudientu.hutech.edu.vn/"))
        assertEquals("lms", PortalUiLayoutPolicy.resolveActiveTabId("https://lms.hutech.edu.vn/"))
        assertEquals("lms", PortalUiLayoutPolicy.resolveActiveTabId("https://apps.lms.hutech.edu.vn/home"))
        assertEquals("lib", PortalUiLayoutPolicy.resolveActiveTabId("https://lib.hutech.edu.vn/"))
        assertEquals("sso", PortalUiLayoutPolicy.resolveActiveTabId("https://sso.hutech.edu.vn/login-sso"))
        assertNull(PortalUiLayoutPolicy.resolveActiveTabId("https://example.invalid/"))
    }

    @Test
    fun initialUrlTracker_preventsDuplicateFactoryLoad_evenWhileWebViewUrlIsNull() {
        val tracker = InitialUrlLoadTracker()
        val wv = FakeWebView()
        val initial = "https://sinhvien.hutech.edu.vn/workspace"

        // Factory records before loadUrl; currentUrl is still null (async load)
        tracker.recordFactoryLoad(wv, initial)
        wv.loadUrl(initial)
        assertNull(wv.currentUrl)

        // LaunchedEffect runs immediately after webViewRef assignment -> must NOT duplicate load
        assertFalse(tracker.shouldLoadInEffect(wv, initial))
        assertEquals(listOf(initial), wv.loadedUrls)
    }

    @Test
    fun initialUrlTracker_ignoresSsoRedirects_recompose_andBackNavigation() {
        val tracker = InitialUrlLoadTracker()
        val wv = FakeWebView()
        val initial = "https://sinhvien.hutech.edu.vn/workspace"

        tracker.recordFactoryLoad(wv, initial)
        wv.loadUrl(initial)

        // Redirect chain: /workspace -> /login?redirect=%2F -> sso.hutech.edu.vn/login-sso
        wv.simulateRedirectOrCommit("https://sinhvien.hutech.edu.vn/login?redirect=%2F")
        wv.simulateRedirectOrCommit("https://sso.hutech.edu.vn/login-sso")
        assertFalse(tracker.shouldLoadInEffect(wv, initial))

        // Recompose with same initialUrl & user hits Back
        wv.simulateBack()
        assertEquals("https://sinhvien.hutech.edu.vn/login?redirect=%2F", wv.currentUrl)
        assertFalse(tracker.shouldLoadInEffect(wv, initial))
        assertEquals(listOf(initial), wv.loadedUrls)
    }

    @Test
    fun initialUrlTracker_loadsOnlyGenuinelyNewSuppliedInitialUrl_andHandlesViewReplacement() {
        val tracker = InitialUrlLoadTracker()
        val wv1 = FakeWebView()
        val urlA = "https://sinhvien.hutech.edu.vn/workspace"
        val urlB = "https://lms.hutech.edu.vn"

        tracker.recordFactoryLoad(wv1, urlA)
        wv1.loadUrl(urlA)
        assertFalse(tracker.shouldLoadInEffect(wv1, urlA))

        // Parent supplies genuinely new initialUrl -> loads once
        assertTrue(tracker.shouldLoadInEffect(wv1, urlB))
        wv1.loadUrl(urlB)
        // Recompose with urlB -> does not reload
        assertFalse(tracker.shouldLoadInEffect(wv1, urlB))
        assertEquals(listOf(urlA, urlB), wv1.loadedUrls)

        // WebView released and replaced with wv2 -> factory records urlB, effect does NOT duplicate
        tracker.onViewReleased(wv1)
        val wv2 = FakeWebView()
        tracker.recordFactoryLoad(wv2, urlB)
        wv2.loadUrl(urlB)
        assertFalse(tracker.shouldLoadInEffect(wv2, urlB))
        assertEquals(listOf(urlB), wv2.loadedUrls)

        // Blank initialUrl is never loaded
        assertFalse(tracker.shouldLoadInEffect(wv2, "   "))
    }
}
