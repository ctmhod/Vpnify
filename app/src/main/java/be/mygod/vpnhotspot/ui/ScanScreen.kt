package be.mygod.vpnhotspot.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Camera preview that reads a QR code with the system camera API and ZXing, with no extra library.
 * Nothing is added until the caller accepts the text it hands back.
 */
@Composable
fun ScanScreen(onBack: () -> Unit, onCode: (String) -> Unit) {
    val context = LocalContext.current
    val found = remember { AtomicBoolean(false) }
    var message by remember { mutableStateOf("Point the camera at the QR code") }
    val holder = remember { CameraHolder(context, found) { text ->
        Handler(Looper.getMainLooper()).post { onCode(text) }
    } }
    DisposableEffect(Unit) { onDispose { holder.close() } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val view = TextureView(ctx)
                view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                        holder.start(view, w, h) { why ->
                            Handler(Looper.getMainLooper()).post { message = why }
                        }
                    }
                    override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) { }
                    override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture) = true
                    override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) { }
                }
                view
            },
        )
        Box(Modifier.fillMaxWidth().padding(top = 40.dp, start = 22.dp, end = 22.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Color(0xCCFFFFFF)).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Blue, modifier = Modifier.size(22.dp)) }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(Color.White).padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Scan a server code", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink)
            Spacer(Modifier.height(6.dp))
            Text(message, fontSize = 15.sp, color = Muted)
            Spacer(Modifier.height(4.dp))
            Text("Nothing is added until the code is read.", fontSize = 13.sp, color = Faint)
        }
    }
}

/** Minimal Camera2 plumbing: open the back camera, preview on a TextureView, analyse frames for a QR code. */
private class CameraHolder(
    private val context: Context,
    private val found: AtomicBoolean,
    private val onCode: (String) -> Unit,
) {
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val zxing = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }

    fun start(view: TextureView, width: Int, height: Int, onError: (String) -> Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            onError("Camera permission is needed to scan a code.")
            return
        }
        try {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull { c ->
                manager.getCameraCharacteristics(c).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull() ?: run { onError("No camera on this device."); return }
            val t = HandlerThread("vpnify-camera").also { it.start() }
            thread = t
            val looper = t.looper ?: run { onError("The camera could not start on this device."); return }
            handler = Handler(looper)
            val surfaceTexture = view.surfaceTexture ?: run { onError("The camera preview is not ready."); return }
            val chars = manager.getCameraCharacteristics(id)
            val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val sizes = map?.getOutputSizes(ImageFormat.YUV_420_888)?.toList().orEmpty()
            val pick = sizes.filter { it.width <= 1280 && it.height <= 960 }
                .maxByOrNull { it.width * it.height }
                ?: android.util.Size(640, 480)
            surfaceTexture.setDefaultBufferSize(pick.width, pick.height)
            val preview = Surface(surfaceTexture)
            val r = ImageReader.newInstance(pick.width, pick.height, ImageFormat.YUV_420_888, 2)
            // Turn the preview the right way up for the screen, and fill the view without stretching.
            val sensor = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            val rotation = context.display?.rotation ?: android.view.Surface.ROTATION_0
            val degrees = when (rotation) {
                android.view.Surface.ROTATION_90 -> 90
                android.view.Surface.ROTATION_180 -> 180
                android.view.Surface.ROTATION_270 -> 270
                else -> 0
            }
            val turn = (sensor - degrees + 360) % 360
            view.post {
                val vw = view.width.toFloat()
                val vh = view.height.toFloat()
                if (vw <= 0f || vh <= 0f) return@post
                val m = android.graphics.Matrix()
                m.postRotate(turn.toFloat(), vw / 2f, vh / 2f)
                val rotated = turn % 180 != 0
                val bw = if (rotated) pick.height.toFloat() else pick.width.toFloat()
                val bh = if (rotated) pick.width.toFloat() else pick.height.toFloat()
                val scale = maxOf(vw / bw, vh / bh)
                m.postScale(scale, scale, vw / 2f, vh / 2f)
                view.setTransform(m)
            }
            reader = r
            r.setOnImageAvailableListener({ ir ->
                val image = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    if (!found.get()) {
                        val plane = image.planes[0]
                        val buffer = plane.buffer
                        val w = image.width
                        val h = image.height
                        val stride = plane.rowStride
                        // Copy row by row: the plane usually has padding, and handing ZXing the raw buffer
                        // with the wrong width is what turns the picture into noise.
                        val data = ByteArray(w * h)
                        val row = ByteArray(stride)
                        for (y in 0 until h) {
                            buffer.position(y * stride)
                            val n = minOf(stride, buffer.remaining())
                            buffer.get(row, 0, n)
                            System.arraycopy(row, 0, data, y * w, minOf(n, w))
                        }
                        val source = PlanarYUVLuminanceSource(data, w, h, 0, 0, w, h, false)
                        try {
                            val result = zxing.decodeWithState(BinaryBitmap(HybridBinarizer(source)))
                            val text = result?.text
                            if (!text.isNullOrBlank() && found.compareAndSet(false, true)) onCode(text)
                        } catch (_: Throwable) {
                        } finally {
                            zxing.reset()
                        }
                    }
                } finally {
                    image.close()
                }
            }, handler)
            @Suppress("MissingPermission")
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    try {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(preview)
                            addTarget(r.surface)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                        }.build()
                        camera.createCaptureSession(listOf(preview, r.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                session = s
                                try { s.setRepeatingRequest(request, null, handler) } catch (_: Throwable) { }
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) { onError("The camera could not start.") }
                        }, handler)
                    } catch (e: Throwable) {
                        onError("The camera could not start (${e.javaClass.simpleName}).")
                    }
                }
                override fun onDisconnected(camera: CameraDevice) { camera.close(); device = null }
                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close(); device = null
                    onError("The camera reported an error ($error).")
                }
            }, handler)
        } catch (e: Throwable) {
            onError("The camera did not open (${e.javaClass.simpleName}). Paste the link instead.")
        }
    }

    fun close() {
        try { session?.close() } catch (_: Throwable) { }
        try { device?.close() } catch (_: Throwable) { }
        try { reader?.close() } catch (_: Throwable) { }
        try { thread?.quitSafely() } catch (_: Throwable) { }
        session = null; device = null; reader = null; thread = null; handler = null
    }
}
