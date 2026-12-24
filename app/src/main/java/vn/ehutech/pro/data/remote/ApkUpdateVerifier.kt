package vn.ehutech.pro.data.remote

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import vn.ehutech.pro.BuildConfig
import java.io.File
import java.security.MessageDigest

/**
 * Verifies a downloaded update APK before invoking Android's package installer.
 * Requires exact same applicationId, strictly higher versionCode, and exact matching
 * signing certificate SHA-256 fingerprint against the currently installed app.
 */
object ApkUpdateVerifier {

    internal fun verifyMetadata(
        archivePackage: String?,
        archiveVersionCode: Long,
        archiveCertSha256s: Set<String>,
        expectedPackage: String,
        currentVersionCode: Long,
        expectedCertSha256s: Set<String>,
    ): Result<Unit> {
        if (archivePackage.isNullOrBlank() || archivePackage != expectedPackage) {
            return Result.failure(IllegalArgumentException("Gói APK không khớp với ứng dụng hiện tại."))
        }
        if (archiveVersionCode <= currentVersionCode) {
            return Result.failure(IllegalArgumentException("Mã phiên bản APK không cao hơn bản đang cài."))
        }
        if (expectedCertSha256s.isEmpty() || archiveCertSha256s.isEmpty() || archiveCertSha256s != expectedCertSha256s) {
            return Result.failure(SecurityException("Chứng chỉ ký APK không khớp với bản đang cài."))
        }
        return Result.success(Unit)
    }

    fun verifyDownloadedApk(context: Context, apkFile: File): Result<Unit> {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return Result.failure(IllegalArgumentException("Tệp APK tải về không hợp lệ."))
        }
        val pm = context.packageManager
        val installedInfo = runCatching { getInstalledPackageInfo(pm, context.packageName) }.getOrNull()
            ?: return Result.failure(IllegalStateException("Không thể đọc chứng chỉ bản đang cài."))
        val archiveInfo = runCatching { getArchivePackageInfo(pm, apkFile.absolutePath) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Không thể đọc siêu dữ liệu gói APK tải về."))

        val installedCerts = extractCertSha256Set(installedInfo)
        val archiveCerts = extractCertSha256Set(archiveInfo)
        val archiveVersionCode = extractVersionCode(archiveInfo)
        val currentVersionCode = BuildConfig.VERSION_CODE.toLong()

        return verifyMetadata(
            archivePackage = archiveInfo.packageName,
            archiveVersionCode = archiveVersionCode,
            archiveCertSha256s = archiveCerts,
            expectedPackage = context.packageName,
            currentVersionCode = currentVersionCode,
            expectedCertSha256s = installedCerts,
        )
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, pkg: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractVersionCode(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256Set(info: PackageInfo): Set<String> {
        val rawBytesList: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            // Always pin to exact current APK signers (never historical rotated signingCertificateHistory)
            signingInfo.apkContentsSigners?.map { it.toByteArray() }.orEmpty()
        } else {
            info.signatures?.map { it.toByteArray() }.orEmpty()
        }
        return rawBytesList.map { sha256Hex(it) }.toSet()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
