package com.hkmtech.luminaaicam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager as PlatformCameraManager
import android.hardware.camera2.CaptureFailure
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.TotalCaptureResult
import android.media.ImageReader
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Size
import android.view.WindowManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Attempts genuine hardware Camera2 Ultra-High-Resolution (e.g. 50MP 8192x6144 / 6144x8192)
 * JPEG capture on sensors exposing Maximum Resolution or Quadra-CFA stream configurations.
 * Returns [HighResResult.HalBlockedFallback] quickly if OEM HAL restricts high-res streams.
 */
class Camera2HighResCapturer(private val context: Context) {

    sealed interface HighResResult {
        data class Captured(val uri: Uri, val width: Int, val height: Int) : HighResResult
        data object HalBlockedFallback : HighResResult
    }

    @SuppressLint("MissingPermission")
    suspend fun captureNative50MpJpeg(
        cameraId: String,
        enableFlash: Boolean = false
    ): HighResResult = withContext(Dispatchers.IO) {
        val mgr = context.getSystemService(Context.CAMERA_SERVICE) as? PlatformCameraManager
            ?: return@withContext HighResResult.HalBlockedFallback

        val chars = runCatching { mgr.getCameraCharacteristics(cameraId) }.getOrNull()
            ?: return@withContext HighResResult.HalBlockedFallback
        val targetSize = findMax50MpJpegSize(chars)
            ?: return@withContext HighResResult.HalBlockedFallback

        val isUltraCap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
            caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR)
        } else false

        val sensorOrient = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: CameraCharacteristics.LENS_FACING_BACK
        val jpegOrientation = computeJpegOrientation(sensorOrient, facing == CameraCharacteristics.LENS_FACING_FRONT)

        val ht = HandlerThread("HighRes50MpCam2").apply { start() }
        val handler = Handler(ht.looper)

        val jpegBytes = withTimeoutOrNull(3200L) {
            suspendCancellableCoroutine<ByteArray?> { cont ->
                val done = AtomicBoolean(false)
                var device: CameraDevice? = null
                var session: CameraCaptureSession? = null
                var reader: ImageReader? = null

                fun finish(bytes: ByteArray?) {
                    if (done.compareAndSet(false, true)) {
                        runCatching { session?.close() }
                        runCatching { device?.close() }
                        runCatching { reader?.close() }
                        if (cont.isActive) cont.resume(bytes)
                    }
                }

                cont.invokeOnCancellation { finish(null) }

                try {
                    reader = ImageReader.newInstance(targetSize.width, targetSize.height, ImageFormat.JPEG, 1).apply {
                        setOnImageAvailableListener({ ir ->
                            val img = runCatching { ir.acquireLatestImage() }.getOrNull()
                            if (img != null) {
                                val bytes = runCatching {
                                    val buf = img.planes[0].buffer
                                    ByteArray(buf.remaining()).also { buf.get(it) }
                                }.getOrNull()
                                img.close()
                                finish(bytes)
                            } else {
                                finish(null)
                            }
                        }, handler)
                    }

                    val rdrSurface = reader!!.surface
                    mgr.openCamera(cameraId, object : CameraDevice.StateCallback() {
                        override fun onOpened(cam: CameraDevice) {
                            device = cam
                            runCatching {
                                @Suppress("DEPRECATION")
                                cam.createCaptureSession(listOf(rdrSurface), object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(capSession: CameraCaptureSession) {
                                        session = capSession
                                        runCatching {
                                            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                                                addTarget(rdrSurface)
                                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                                set(CaptureRequest.JPEG_QUALITY, 97.toByte())
                                                set(CaptureRequest.JPEG_ORIENTATION, jpegOrientation)
                                                if (enableFlash) {
                                                    set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_SINGLE)
                                                }
                                                if (isUltraCap && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                    set(
                                                        CaptureRequest.SENSOR_PIXEL_MODE,
                                                        CaptureRequest.SENSOR_PIXEL_MODE_MAXIMUM_RESOLUTION
                                                    )
                                                }
                                            }.build()

                                            capSession.capture(req, object : CameraCaptureSession.CaptureCallback() {
                                                override fun onCaptureFailed(
                                                    s: CameraCaptureSession,
                                                    r: CaptureRequest,
                                                    f: CaptureFailure
                                                ) {
                                                    finish(null)
                                                }
                                            }, handler)
                                        }.onFailure { finish(null) }
                                    }

                                    override fun onConfigureFailed(capSession: CameraCaptureSession) {
                                        finish(null)
                                    }
                                }, handler)
                            }.onFailure { finish(null) }
                        }

                        override fun onDisconnected(cam: CameraDevice) = finish(null)
                        override fun onError(cam: CameraDevice, error: Int) = finish(null)
                    }, handler)
                } catch (_: Throwable) {
                    finish(null)
                }
            }
        }

        runCatching { ht.quitSafely() }

        if (jpegBytes == null || jpegBytes.size < 65_536) {
            return@withContext HighResResult.HalBlockedFallback
        }

        val uri = writeJpegBytesToGallery(jpegBytes)
            ?: return@withContext HighResResult.HalBlockedFallback
        val portraitRotated = jpegOrientation == 90 || jpegOrientation == 270
        val outW = if (portraitRotated) targetSize.height else targetSize.width
        val outH = if (portraitRotated) targetSize.width else targetSize.height
        HighResResult.Captured(uri, outW, outH)
    }

    private fun findMax50MpJpegSize(chars: CameraCharacteristics): Size? {
        var best: Size? = null
        var bestArea = 0L

        fun consider(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            val area = w.toLong() * h.toLong()
            if (area >= 40_000_000L && area > bestArea) {
                bestArea = area
                best = Size(w, h)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
            }.getOrNull()?.getOutputSizes(ImageFormat.JPEG)?.forEach { s ->
                consider(s.width, s.height)
            }
        }

        runCatching {
            val key = CameraCharacteristics.Key("xiaomi.scaler.availableSuperResolutionStreamConfigurations", IntArray::class.java)
            chars.get(key)
        }.getOrNull()?.let { arr ->
            var i = 0
            while (i + 3 < arr.size) {
                if (arr[i] == ImageFormat.JPEG && arr[i + 3] == 0) {
                    consider(arr[i + 1], arr[i + 2])
                }
                i += 4
            }
        }

        runCatching {
            val key = CameraCharacteristics.Key("org.codeaurora.qcamera3.quadra_cfa.availableStreamConfigurations", IntArray::class.java)
            chars.get(key)
        }.getOrNull()?.let { arr ->
            var i = 0
            while (i + 3 < arr.size) {
                if (arr[i] == ImageFormat.JPEG && arr[i + 3] == 0) {
                    consider(arr[i + 1], arr[i + 2])
                }
                i += 4
            }
        }

        return best
    }

    private fun computeJpegOrientation(sensorOrientation: Int, isFront: Boolean): Int {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        @Suppress("DEPRECATION")
        val rot = wm?.defaultDisplay?.rotation ?: 0
        val deviceDeg = when (rot) {
            1 -> 90
            2 -> 180
            3 -> 270
            else -> 0
        }
        return if (isFront) {
            (sensorOrientation + deviceDeg) % 360
        } else {
            (sensorOrientation - deviceDeg + 360) % 360
        }
    }

    private fun writeJpegBytesToGallery(bytes: ByteArray): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "hkmtech_50MP_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/hkmtech")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                BufferedOutputStream(out, 262_144).use { buf ->
                    buf.write(bytes)
                    buf.flush()
                }
            } != null
        }.getOrDefault(false)
        if (!ok) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }
}
