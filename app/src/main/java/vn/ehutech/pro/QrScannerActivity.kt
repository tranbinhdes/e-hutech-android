@file:Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")

package vn.ehutech.pro

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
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
    private var maxZoomIdx = 0
    private var torchOn = false
    private var selectedZoomSlot = 0
    private lateinit var zoomBadge: TextView
    private lateinit var torchBtn: TextView
    private val zoomButtons = mutableListOf<TextView>()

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
                        applyZoom((currentZoomIdx + delta).coerceIn(0, maxZoomIdx), slot = -1)
                    }
                    return true
                }
            },
        )

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        surfaceView = SurfaceView(this)
        surfaceView.holder.addCallback(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(-1, -1))

        // Top bar kiểu Camera hiện đại: [✕] — Tiêu đề — [Đèn]
        val topBar = FrameLayout(this).apply {
            setPadding((16 * dp).toInt(), (44 * dp).toInt(), (16 * dp).toInt(), (12 * dp).toInt())
        }
        val closeCircle = makeCircleIconButton("✕", dp) { finish() }
        topBar.addView(closeCircle, FrameLayout.LayoutParams((42 * dp).toInt(), (42 * dp).toInt(), Gravity.START or Gravity.CENTER_VERTICAL))

        val titleView = TextView(this).apply {
            text = "Quét QR điểm danh"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#73000000"))
                cornerRadius = 999 * dp
            }
        }
        topBar.addView(titleView, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        torchBtn = makeCircleIconButton("⚡", dp) { toggleTorch() }
        topBar.addView(torchBtn, FrameLayout.LayoutParams((42 * dp).toInt(), (42 * dp).toInt(), Gravity.END or Gravity.CENTER_VERTICAL))
        root.addView(topBar, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        // Khung ngắm QR + hướng dẫn tinh gọn ở giữa
        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val boxPx = (236 * dp).toInt()
        val reticle = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke((2.5f * dp).toInt(), Color.parseColor("#60A5FA"))
                cornerRadius = 24 * dp
            }
        }
        centerCol.addView(reticle, LinearLayout.LayoutParams(boxPx, boxPx))

        val hintText = TextView(this).apply {
            text = "Đưa mã QR vào khung • Chụm 2 ngón để zoom"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (5 * dp).toInt(), (12 * dp).toInt(), (5 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#66000000"))
                cornerRadius = 999 * dp
            }
        }
        centerCol.addView(
            hintText,
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = (16 * dp).toInt() },
        )
        root.addView(centerCol, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // Thanh điều khiển phía dưới tinh gọn kiểu iOS Camera:
        // 1) Segmented Zoom Pill (1x | 2x | 3x | Max)
        // 2) 1 nút chính duy nhất: "Nhập mã số"
        val bottomCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        zoomBadge = TextView(this).apply {
            text = "1.0x"
            setTextColor(Color.parseColor("#FDE68A"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding((10 * dp).toInt(), (3 * dp).toInt(), (10 * dp).toInt(), (3 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#8C000000"))
                cornerRadius = 999 * dp
            }
        }
        bottomCol.addView(
            zoomBadge,
            LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = (8 * dp).toInt() },
        )

        val zoomDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding((5 * dp).toInt(), (5 * dp).toInt(), (5 * dp).toInt(), (5 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#990B1120"))
                setStroke((1 * dp).toInt(), Color.parseColor("#29FFFFFF"))
                cornerRadius = 999 * dp
            }
        }
        zoomButtons.clear()
        val zoomOptions = listOf("1x" to 100, "2x" to 200, "3x" to 300, "Max" to Int.MAX_VALUE)
        zoomOptions.forEachIndexed { idx, (label, targetRatio) ->
            val seg = TextView(this).apply {
                text = label
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                minWidth = (44 * dp).toInt()
                setPadding((12 * dp).toInt(), (7 * dp).toInt(), (12 * dp).toInt(), (7 * dp).toInt())
                setOnClickListener { applyZoomByRatio(targetRatio, idx) }
            }
            zoomButtons.add(seg)
            zoomDock.addView(
                seg,
                LinearLayout.LayoutParams(-2, (34 * dp).toInt()).apply {
                    setMargins((2 * dp).toInt(), 0, (2 * dp).toInt(), 0)
                },
            )
        }
        refreshZoomSegmentStyle(dp)
        bottomCol.addView(
            zoomDock,
            LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = (14 * dp).toInt() },
        )

        val manualBtn = TextView(this).apply {
            text = "Không quét được? Nhập mã số"
            setTextColor(Color.parseColor("#0B1D47"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((24 * dp).toInt(), (12 * dp).toInt(), (24 * dp).toInt(), (12 * dp).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5FFFFFF"))
                cornerRadius = 999 * dp
            }
            setOnClickListener {
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_MANUAL_ENTRY, true))
                finish()
            }
        }
        bottomCol.addView(manualBtn, LinearLayout.LayoutParams(-2, (46 * dp).toInt()))

        val bottomLp = FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = (34 * dp).toInt()
        }
        root.addView(bottomCol, bottomLp)
        setContentView(root)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun makeCircleIconButton(symbol: String, dp: Float, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = symbol
            setTextColor(Color.WHITE)
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#800B1120"))
                setStroke((1 * dp).toInt(), Color.parseColor("#33FFFFFF"))
            }
            setOnClickListener { onClick() }
        }

    private fun refreshZoomSegmentStyle(dp: Float) {
        zoomButtons.forEachIndexed { idx, btn ->
            val active = idx == selectedZoomSlot
            btn.setTextColor(if (active) Color.parseColor("#0B1D47") else Color.parseColor("#E2E8F0"))
            btn.background = if (active) {
                GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = 999 * dp
                }
            } else {
                null
            }
        }
    }

    private fun refreshTorchStyle(dp: Float) {
        torchBtn.setTextColor(if (torchOn) Color.parseColor("#0B1D47") else Color.WHITE)
        torchBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (torchOn) Color.parseColor("#FACC15") else Color.parseColor("#800B1120"))
            setStroke((1 * dp).toInt(), Color.parseColor(if (torchOn) "#FDE047" else "#33FFFFFF"))
        }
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

    private fun applyZoomByRatio(targetPercent: Int, slot: Int) {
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
            applyZoom(idx, slot)
        }
    }

    private fun applyZoom(targetIdx: Int, slot: Int) {
        val cam = camera ?: return
        val dp = resources.displayMetrics.density
        runCatching {
            val params = cam.parameters
            if (params.isZoomSupported) {
                val clamped = targetIdx.coerceIn(0, params.maxZoom)
                params.zoom = clamped
                cam.parameters = params
                currentZoomIdx = clamped
                selectedZoomSlot = slot
                refreshZoomSegmentStyle(dp)
                val ratio = params.zoomRatios?.getOrNull(clamped)?.let { it / 100f } ?: (1f + clamped * 0.1f)
                zoomBadge.text = String.format(Locale.US, "%.1fx", ratio)
                zoomBadge.visibility = if (slot == -1) View.VISIBLE else View.GONE
            }
        }
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        val dp = resources.displayMetrics.density
        runCatching {
            val params = cam.parameters
            val supported = params.supportedFlashModes ?: return
            if (!torchOn && supported.contains(Camera.Parameters.FLASH_MODE_TORCH)) {
                params.flashMode = Camera.Parameters.FLASH_MODE_TORCH
                cam.parameters = params
                torchOn = true
                refreshTorchStyle(dp)
            } else if (supported.contains(Camera.Parameters.FLASH_MODE_OFF)) {
                params.flashMode = Camera.Parameters.FLASH_MODE_OFF
                cam.parameters = params
                torchOn = false
                refreshTorchStyle(dp)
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
        selectedZoomSlot = 0
        val dp = resources.displayMetrics.density
        if (::torchBtn.isInitialized) refreshTorchStyle(dp)
        if (::zoomBadge.isInitialized) zoomBadge.visibility = View.GONE
        if (zoomButtons.isNotEmpty()) refreshZoomSegmentStyle(dp)
    }

    companion object {
        const val EXTRA_QR_RESULT = "qr_result"
        const val EXTRA_MANUAL_ENTRY = "manual_entry"
    }
}
