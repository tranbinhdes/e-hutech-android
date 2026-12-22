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
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean

@Suppress("DEPRECATION")
class QrScannerActivity : ComponentActivity(), SurfaceHolder.Callback, Camera.PreviewCallback {

    private var camera: Camera? = null
    private lateinit var surfaceView: SurfaceView
    private val decoded = AtomicBoolean(false)
    private var lastFrameMs = 0L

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
        if (granted) startCameraIfReady() else finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        surfaceView = SurfaceView(this)
        surfaceView.holder.addCallback(this)
        root.addView(surfaceView, FrameLayout.LayoutParams(-1, -1))

        // Khung ngắm QR ở giữa
        val boxPx = (240 * resources.displayMetrics.density).toInt()
        val reticle = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke((3 * resources.displayMetrics.density).toInt(), Color.parseColor("#4C8DFF"))
                cornerRadius = 20 * resources.displayMetrics.density
            }
        }
        root.addView(reticle, FrameLayout.LayoutParams(boxPx, boxPx, Gravity.CENTER))

        val closeBtn = TextView(this).apply {
            text = "Đóng"
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(40, 24, 40, 24)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#AA0F172A"))
                cornerRadius = 40f
            }
            setOnClickListener { finish() }
        }
        val lp = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = (48 * resources.displayMetrics.density).toInt()
        }
        root.addView(closeBtn, lp)
        setContentView(root)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        startCameraIfReady()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        releaseCamera()
    }

    override fun onPause() {
        super.onPause()
        releaseCamera()
    }

    private fun startCameraIfReady() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return
        if (camera != null) return
        runCatching {
            val cam = Camera.open()
            cam.setDisplayOrientation(90)
            val params = cam.parameters
            if (params.supportedFocusModes?.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE) == true) {
                params.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
                cam.parameters = params
            }
            cam.setPreviewDisplay(surfaceView.holder)
            cam.setPreviewCallback(this)
            cam.startPreview()
            camera = cam
        }.onFailure {
            finish()
        }
    }

    override fun onPreviewFrame(data: ByteArray?, cam: Camera?) {
        if (data == null || cam == null || decoded.get()) return
        val now = System.currentTimeMillis()
        if (now - lastFrameMs < 180L) return
        lastFrameMs = now

        val size = runCatching { cam.parameters.previewSize }.getOrNull() ?: return
        val w = size.width
        val h = size.height
        runCatching {
            val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val result = reader.decodeWithState(bitmap)
            if (result != null && result.text.isNotBlank() && decoded.compareAndSet(false, true)) {
                runOnUiThread {
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_QR_RESULT, result.text))
                    finish()
                }
            }
        }
        reader.reset()
    }

    private fun releaseCamera() {
        runCatching {
            camera?.setPreviewCallback(null)
            camera?.stopPreview()
            camera?.release()
        }
        camera = null
    }

    companion object {
        const val EXTRA_QR_RESULT = "qr_result"
    }
}
