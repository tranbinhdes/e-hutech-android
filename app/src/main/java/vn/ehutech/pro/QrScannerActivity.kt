@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package vn.ehutech.pro

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.hardware.Camera
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class QrScannerActivity : ComponentActivity(), SurfaceHolder.Callback, Camera.PreviewCallback {

    private var camera: Camera? = null
    private lateinit var surfaceView: SurfaceView
    private lateinit var scaleDetector: ScaleGestureDetector
    private val decoded = AtomicBoolean(false)
    private val decodingBusy = AtomicBoolean(false)
    private val decodeExecutor = Executors.newSingleThreadExecutor()
    private var surfaceReady = false
    private var previewWidth = 0
    private var previewHeight = 0
    private var lastFrameMs = 0L
    private var currentZoomIdx = 0
    private var zoomFloat = 0f
    private var maxZoomIdx = 0
    private var torchOn = false
    private lateinit var zoomLabel: TextView
    private lateinit var torchBtn: TextView

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }

    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startCameraIfReady()
        } else {
            Toast.makeText(this, "Cần cấp quyền Camera để quét mã QR điểm danh.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dp = resources.displayMetrics.density

        scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    if (maxZoomIdx <= 0) return false
                    val delta = ((detector.scaleFactor - 1f) * maxZoomIdx * 0.8f).toInt()
                    if (delta != 0) {
                        applyZoom((currentZoomIdx + delta).coerceIn(0, maxZoomIdx))
                    }
                    return true
                }
            },
        )

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        surfaceView = SurfaceView(this)
        surfaceView.holder.addCallback(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(-1, -1))

        // Khung ngắm QR ở giữa
        val boxPx = (240 * dp).toInt()
        val reticle = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke((3 * dp).toInt(), Color.parseColor("#4C8DFF"))
                cornerRadius = 20 * dp
            }
        }
        root.addView(reticle, FrameLayout.LayoutParams(boxPx, boxPx, Gravity.CENTER))

        // Thanh điều khiển phía dưới: Zoom 1x / 2x / 3x + Đèn + Đóng
        val bottomCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        zoomLabel = TextView(this).apply {
            text = "Zoom 1.0x"
            setTextColor(Color.WHITE)
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding((14 * dp).toInt(), (5 * dp).toInt(), (14 * dp).toInt(), (5 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#990F172A"))
                cornerRadius = 16 * dp
            }
        }
        val zoomLabelLp = LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = (10 * dp).toInt()
        }
        bottomCol.addView(zoomLabel, zoomLabelLp)

        val zoomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        listOf("1x" to 100, "2x" to 200, "3x" to 300, "Max" to Int.MAX_VALUE).forEach { (label, targetRatio) ->
            val pill = makePillButton(label, dp) {
                applyZoomByRatio(targetRatio)
            }
            val lp = LinearLayout.LayoutParams(-2, -2).apply {
                setMargins((6 * dp).toInt(), 0, (6 * dp).toInt(), (12 * dp).toInt())
            }
            zoomRow.addView(pill, lp)
        }
        bottomCol.addView(zoomRow)

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        torchBtn = makePillButton("Đèn: Tắt", dp) { toggleTorch() }
        val closeBtn = makePillButton("Đóng", dp) { finish() }
        val btnLp = LinearLayout.LayoutParams(-2, -2).apply {
            setMargins((8 * dp).toInt(), 0, (8 * dp).toInt(), 0)
        }
        actionRow.addView(torchBtn, btnLp)
        actionRow.addView(closeBtn, btnLp)
        bottomCol.addView(actionRow)

        val bottomLp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = (36 * dp).toInt()
        }
        root.addView(bottomCol, bottomLp)
        setContentView(root)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun makePillButton(text: String, dp: Float, onClick: () -> Unit): TextView =
        TextView(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding((18 * dp).toInt(), (10 * dp).toInt(), (18 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#B30F172A"))
                setStroke((1 * dp).toInt(), Color.parseColor("#55FFFFFF"))
                cornerRadius = 24 * dp
            }
            setOnClickListener { onClick() }
        }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        return super.onTouchEvent(event)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
        startCameraIfReady()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        releaseCamera()
    }

    override fun onResume() {
        super.onResume()
        if (surfaceReady) startCameraIfReady()
    }

    override fun onPause() {
        super.onPause()
        releaseCamera()
    }

    override fun onDestroy() {
        super.onDestroy()
        decodeExecutor.shutdownNow()
    }

    private fun startCameraIfReady() {
        if (!surfaceReady) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        if (camera != null) return
        var opened: Camera? = null
        runCatching {
            val cam = Camera.open()
            opened = cam
            val info = Camera.CameraInfo()
            Camera.getCameraInfo(0, info)
            cam.setDisplayOrientation(if (info.orientation == 270) 270 else 90)
            val params = cam.parameters
            if (params.supportedFocusModes?.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE) == true) {
                params.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
            }
            if (params.isZoomSupported) {
                maxZoomIdx = params.maxZoom
                currentZoomIdx = 0
                zoomFloat = 0f
            }
            val hasFlash = params.supportedFlashModes?.contains(Camera.Parameters.FLASH_MODE_TORCH) == true
            torchBtn.visibility = if (hasFlash) View.VISIBLE else View.GONE
            cam.parameters = params
            val ps = cam.parameters.previewSize
            previewWidth = ps.width
            previewHeight = ps.height
            cam.setPreviewDisplay(surfaceView.holder)
            cam.setPreviewCallback(this)
            cam.startPreview()
            camera = cam
        }.onFailure {
            runCatching { opened?.release() }
            Toast.makeText(this, "Không thể khởi động camera.", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun applyZoomByRatio(targetPercent: Int) {
        val cam = camera ?: return
        runCatching {
            val params = cam.parameters
            if (!params.isZoomSupported) return
            val ratios = params.zoomRatios
            val idx = if (targetPercent == Int.MAX_VALUE || ratios.isNullOrEmpty()) {
                params.maxZoom
            } else {
                ratios.indices.minByOrNull { kotlin.math.abs(ratios[it] - targetPercent) } ?: 0
            }
            applyZoom(idx)
        }
    }

    private fun applyZoom(targetIdx: Int) {
        val cam = camera ?: return
        runCatching {
            val params = cam.parameters
            if (params.isZoomSupported) {
                val clamped = targetIdx.coerceIn(0, params.maxZoom)
                params.zoom = clamped
                cam.parameters = params
                currentZoomIdx = clamped
                zoomFloat = clamped.toFloat()
                val ratio = params.zoomRatios?.getOrNull(clamped)?.let { it / 100f } ?: (1f + clamped * 0.1f)
                zoomLabel.text = String.format(Locale.US, "Zoom %.1fx", ratio)
            }
        }
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        runCatching {
            val params = cam.parameters
            val supported = params.supportedFlashModes ?: return
            if (!torchOn && supported.contains(Camera.Parameters.FLASH_MODE_TORCH)) {
                params.flashMode = Camera.Parameters.FLASH_MODE_TORCH
                cam.parameters = params
                torchOn = true
                torchBtn.text = "Đèn: Bật"
            } else if (supported.contains(Camera.Parameters.FLASH_MODE_OFF)) {
                params.flashMode = Camera.Parameters.FLASH_MODE_OFF
                cam.parameters = params
                torchOn = false
                torchBtn.text = "Đèn: Tắt"
            }
        }
    }

    override fun onPreviewFrame(data: ByteArray?, cam: Camera?) {
        if (data == null || cam == null || decoded.get() || previewWidth <= 0 || previewHeight <= 0) return
        val now = System.currentTimeMillis()
        if (now - lastFrameMs < 180L) return
        if (!decodingBusy.compareAndSet(false, true)) return
        lastFrameMs = now

        val copy = data.copyOf()
        val w = previewWidth
        val h = previewHeight
        decodeExecutor.execute {
            try {
                if (decoded.get()) return@execute
                val source = PlanarYUVLuminanceSource(copy, w, h, 0, 0, w, h, false)
                val bitmap = BinaryBitmap(HybridBinarizer(source))
                val result = runCatching { reader.decodeWithState(bitmap) }.getOrNull()
                if (result != null && result.text.isNotBlank() && decoded.compareAndSet(false, true)) {
                    runOnUiThread {
                        setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_QR_RESULT, result.text))
                        finish()
                    }
                }
            } finally {
                reader.reset()
                decodingBusy.set(false)
            }
        }
    }

    private fun releaseCamera() {
        runCatching {
            camera?.setPreviewCallback(null)
            camera?.stopPreview()
            camera?.release()
        }
        camera = null
        torchOn = false
        if (::torchBtn.isInitialized) torchBtn.text = "Đèn: Tắt"
        if (::zoomLabel.isInitialized) zoomLabel.text = "Zoom 1.0x"
    }

    companion object {
        const val EXTRA_QR_RESULT = "qr_result"
    }
}
