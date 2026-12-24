package vn.ehutech.pro.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream

class GitHubUpdateCheckerTest {

    @Test
    fun parseVersionCode_readsMonotonicMetadata() {
        assertEquals(277, GitHubUpdateChecker.parseVersionCode("Release v1.0\nversionCode: 277"))
        assertEquals(278, GitHubUpdateChecker.parseVersionCode("versionCode=278"))
        assertNull(GitHubUpdateChecker.parseVersionCode("No metadata here"))
    }

    @Test
    fun isNewerRelease_prefersMonotonicVersionCodeOverSemver() {
        assertTrue(GitHubUpdateChecker.isNewerRelease("v1.0", "versionCode: 277", "2.7.6", 276))
        assertFalse(GitHubUpdateChecker.isNewerRelease("v1.0", "versionCode: 277", "1.0", 277))
        assertTrue(GitHubUpdateChecker.isNewerRelease("v1.0.1", "versionCode: 278", "1.0", 277))
        assertFalse(GitHubUpdateChecker.isNewerRelease("v2.7.6", "versionCode: 276", "1.0", 277))
    }

    @Test
    fun isNewerRelease_blocksLegacy2xDowngradeWhenMetadataMissing() {
        assertFalse(GitHubUpdateChecker.isNewerRelease("v2.7.6", "legacy notes", "1.0", 277))
        assertTrue(GitHubUpdateChecker.isNewerRelease("v1.1", "no code yet", "1.0", 277))
    }

    @Test
    fun trustedReleaseAssetUrl_enforcesExactRepoHttpsNoUserInfoNoUnexpectedPort() {
        assertTrue(
            GitHubUpdateChecker.isTrustedReleaseAssetUrl(
                "https://github.com/tranbinhdes/e-hutech-android/releases/download/v1.0/eHutech-Pro-v1.0.apk",
            ),
        )
        assertFalse(
            GitHubUpdateChecker.isTrustedReleaseAssetUrl(
                "https://github.com/other-user/e-hutech-android/releases/download/v1.0/eHutech-Pro-v1.0.apk",
            ),
        )
        assertFalse(
            GitHubUpdateChecker.isTrustedReleaseAssetUrl(
                "http://github.com/tranbinhdes/e-hutech-android/releases/download/v1.0/eHutech-Pro-v1.0.apk",
            ),
        )
        assertFalse(
            GitHubUpdateChecker.isTrustedReleaseAssetUrl(
                "https://user:pass@github.com/tranbinhdes/e-hutech-android/releases/download/v1.0/eHutech-Pro-v1.0.apk",
            ),
        )
        assertFalse(
            GitHubUpdateChecker.isTrustedReleaseAssetUrl(
                "https://github.com:8443/tranbinhdes/e-hutech-android/releases/download/v1.0/eHutech-Pro-v1.0.apk",
            ),
        )
        assertFalse(
            GitHubUpdateChecker.isTrustedReleaseAssetUrl(
                "https://github.com/tranbinhdes/e-hutech-android/releases/download/v1.0/../../other/evil.apk",
            ),
        )
        assertFalse(
            GitHubUpdateChecker.isTrustedReleaseAssetUrl(
                "https://github.com/tranbinhdes/e-hutech-android/releases/download/v1.0/notes.txt",
            ),
        )
    }

    @Test
    fun trustedRedirectUrl_rejectsUntrustedHostsHttpUserInfoAndBadPort() {
        assertTrue(GitHubUpdateChecker.isTrustedRedirectUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))
        assertTrue(GitHubUpdateChecker.isTrustedRedirectUrl("https://release-assets.githubusercontent.com/asset/123"))
        assertFalse(GitHubUpdateChecker.isTrustedRedirectUrl("http://objects.githubusercontent.com/asset/123"))
        assertFalse(GitHubUpdateChecker.isTrustedRedirectUrl("https://user@objects.githubusercontent.com/asset/123"))
        assertFalse(GitHubUpdateChecker.isTrustedRedirectUrl("https://objects.githubusercontent.com:8443/asset/123"))
        assertFalse(GitHubUpdateChecker.isTrustedRedirectUrl("https://evil.example.com/eHutech-Pro-v1.0.apk"))
        assertFalse(GitHubUpdateChecker.isTrustedRedirectUrl("https://evil.github.com/eHutech-Pro-v1.0.apk"))
    }

    @Test
    fun sanitizeReleasePageUrl_enforcesExactRepoReleaseScope() {
        val ok = "https://github.com/tranbinhdes/e-hutech-android/releases/tag/v1.0"
        assertEquals(ok, GitHubUpdateChecker.sanitizeReleasePageUrl(ok))
        assertEquals(
            GitHubUpdateChecker.RELEASES_URL,
            GitHubUpdateChecker.sanitizeReleasePageUrl("https://evil.example.com/releases/tag/v1.0"),
        )
        assertEquals(
            GitHubUpdateChecker.RELEASES_URL,
            GitHubUpdateChecker.sanitizeReleasePageUrl("https://user@github.com/tranbinhdes/e-hutech-android/releases/tag/v1.0"),
        )
        assertEquals(
            GitHubUpdateChecker.RELEASES_URL,
            GitHubUpdateChecker.sanitizeReleasePageUrl("https://github.com:8443/tranbinhdes/e-hutech-android/releases/tag/v1.0"),
        )
        assertEquals(
            GitHubUpdateChecker.RELEASES_URL,
            GitHubUpdateChecker.sanitizeReleasePageUrl("https://github.com/other/repo/releases/tag/v1.0"),
        )
    }

    @Test
    fun boundedStreams_enforceMetadataAndApkByteCaps() {
        val small = ByteArrayInputStream("{\"tag_name\":\"v1.0\"}".toByteArray(Charsets.UTF_8))
        assertEquals("{\"tag_name\":\"v1.0\"}", GitHubUpdateChecker.readBoundedText(small, 64))

        val oversized = ByteArrayInputStream(ByteArray(128) { 'a'.code.toByte() })
        try {
            GitHubUpdateChecker.readBoundedText(oversized, 64)
            fail("Expected bounded metadata reader to reject oversized stream")
        } catch (_: IllegalStateException) {
            // expected
        }

        GitHubUpdateChecker.validateApkByteCount(GitHubUpdateChecker.MAX_APK_BYTES)
        try {
            GitHubUpdateChecker.validateApkByteCount(GitHubUpdateChecker.MAX_APK_BYTES + 1L)
            fail("Expected APK byte cap to reject > 32 MiB")
        } catch (_: IllegalStateException) {
            // expected
        }
    }

    @Test
    fun selectTrustedApkAsset_prefersNamedAppApkAndRejectsForeignAssets() {
        val validUrl = "https://github.com/tranbinhdes/e-hutech-android/releases/download/v1.1/eHutech-Pro-v1.1.apk"
        val foreignUrl = "https://github.com/attacker/repo/releases/download/v1.1/eHutech-Pro-v1.1.apk"
        val picked = GitHubUpdateChecker.selectTrustedApkAsset(
            listOf(
                "eHutech-Pro-v1.1.apk" to foreignUrl,
                "other.apk" to "https://github.com/tranbinhdes/e-hutech-android/releases/download/v1.1/other.apk",
                "eHutech-Pro-v1.1.apk" to validUrl,
            ),
        )
        assertEquals(validUrl, picked)
        assertNull(GitHubUpdateChecker.selectTrustedApkAsset(listOf("eHutech-Pro-v1.1.apk" to foreignUrl)))
    }

    @Test
    fun apkUpdateVerifier_enforcesPackageStrictVersionCodeAndSignerCert() {
        val certA = setOf("98a9cde0720a645411f7e2f9672aa67fc8d975cb6c086ea9c73e75db0a20e7fc")
        val certB = setOf("0000000000000000000000000000000000000000000000000000000000000000")

        assertTrue(
            ApkUpdateVerifier.verifyMetadata(
                archivePackage = "vn.ehutech.pro",
                archiveVersionCode = 278L,
                archiveCertSha256s = certA,
                expectedPackage = "vn.ehutech.pro",
                currentVersionCode = 277L,
                expectedCertSha256s = certA,
            ).isSuccess,
        )
        assertTrue(
            ApkUpdateVerifier.verifyMetadata(
                archivePackage = "com.unrelated.app",
                archiveVersionCode = 278L,
                archiveCertSha256s = certA,
                expectedPackage = "vn.ehutech.pro",
                currentVersionCode = 277L,
                expectedCertSha256s = certA,
            ).isFailure,
        )
        assertTrue(
            ApkUpdateVerifier.verifyMetadata(
                archivePackage = "vn.ehutech.pro",
                archiveVersionCode = 277L,
                archiveCertSha256s = certA,
                expectedPackage = "vn.ehutech.pro",
                currentVersionCode = 277L,
                expectedCertSha256s = certA,
            ).isFailure,
        )
        assertTrue(
            ApkUpdateVerifier.verifyMetadata(
                archivePackage = "vn.ehutech.pro",
                archiveVersionCode = 278L,
                archiveCertSha256s = certB,
                expectedPackage = "vn.ehutech.pro",
                currentVersionCode = 277L,
                expectedCertSha256s = certA,
            ).isFailure,
        )
        assertTrue(
            ApkUpdateVerifier.verifyMetadata(
                archivePackage = "vn.ehutech.pro",
                archiveVersionCode = 278L,
                archiveCertSha256s = emptySet(),
                expectedPackage = "vn.ehutech.pro",
                currentVersionCode = 277L,
                expectedCertSha256s = certA,
            ).isFailure,
        )
    }
}
