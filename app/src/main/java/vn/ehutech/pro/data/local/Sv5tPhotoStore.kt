package vn.ehutech.pro.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max

/**
 * Quản lý ảnh minh chứng Sinh viên 5 tốt trong bộ nhớ riêng của ứng dụng (`filesDir/sv5t_photos/`).
 * Tự nén ảnh về độ phân giải sắc nét (tối đa 1600px, JPEG 85%) để vừa nhẹ máy vừa đạt chuẩn tải lên cổng HUTECH.
 */
object Sv5tPhotoStore {

    fun photoDir(context: Context): File =
        File(context.filesDir, "sv5t_photos").apply { mkdirs() }

    fun createNewPhotoFile(context: Context): File =
        File(photoDir(context), "sv5t_${UUID.randomUUID().toString().take(8)}.jpg")

    fun uriForFile(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** Nén và lưu ảnh từ Uri (Thư viện hoặc Camera) vào bộ nhớ riêng của app. */
    fun saveCompressedFromUri(context: Context, sourceUri: Uri): String? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
        val maxDim = max(opts.outWidth, opts.outHeight)
        var sample = 1
        while (maxDim / sample > 1600) sample *= 2

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = context.contentResolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        val outFile = createNewPhotoFile(context)
        FileOutputStream(outFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, fos)
        }
        bmp.recycle()
        outFile.absolutePath
    }.getOrNull()

    /** Nén lại file ảnh vừa chụp từ Camera để tiết kiệm dung lượng bộ nhớ riêng. */
    fun compressInPlace(file: File): String? = runCatching {
        if (!file.exists() || file.length() == 0L) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val maxDim = max(opts.outWidth, opts.outHeight)
        if (maxDim <= 1600 && file.length() <= 450_000L) return file.absolutePath

        var sample = 1
        while (maxDim / sample > 1600) sample *= 2
        val bmp = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return file.absolutePath
        FileOutputStream(file).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, fos)
        }
        bmp.recycle()
        file.absolutePath
    }.getOrNull()

    /** Giải mã nhanh thumbnail nhỏ cho danh sách (tiết kiệm RAM, cuộn 60 FPS). */
    fun decodeThumbnail(path: String, maxPx: Int = 360): Bitmap? = runCatching {
        if (path.isBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        val maxDim = max(opts.outWidth, opts.outHeight)
        var sample = 1
        while (maxDim / sample > maxPx) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}
