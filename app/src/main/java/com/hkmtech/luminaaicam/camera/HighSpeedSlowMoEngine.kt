package com.hkmtech.luminaaicam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager as SystemCamera2Manager
import android.hardware.camera2.CaptureRequest
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Range
import android.util.Size
import android.view.Surface
import com.hkmtech.luminaaicam.model.HighSpeedOrientationMath
import com.hkmtech.luminaaicam.model.SlowMoFps
import java.io.File
import kotlin.math.roundToInt

/**
 * Dedicated Camera2 [CameraConstrainedHighSpeedCaptureSession] controller supporting native
 * hardware 120fps / 240fps / 480fps capture plus 960fps ultra slow-motion (native when supported,
 * or highest hardware FPS + 2x optical motion synthesis).
 */
class HighSpeedSlowMoEngine(private val context: Context) {

    data class HighSpeedConfig(
        val cameraId: String,
        val size: Size,
        val fpsRange: Range<Int>,
        val captureFps: Int,
        val targetSlowMoFps: SlowMoFps,
        val sensorOrientation: Int,
        val isFrontCamera: Boolean,
        val isInterpolated: Boolean
    )

    data class HighSpeedCapabilities(
        val cameraId: String,
        val maxHardwareFps: Int,
        val isConstrainedHighSpeedSupported: Boolean,
        val supportedOptions: List<SlowMoFps>
    )

    private var handlerThread: HandlerThread? = null
    private var bgHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var cameraDevice: CameraDevice? = null
    private var activeSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var previewSurface: Surface? = null
    private var activeConfig: HighSpeedConfig? = null
    @Volatile
    var lastRecordedOrientationHint: Int = 90
        private set
    private var isRecording = false
    private var recordStartMs = 0L
    private var durationCallback: ((Long) -> Unit)? = null

    private val durationTicker = object : Runnable {
        override fun run() {
            if (!isRecording) return
            val elapsedSec = ((System.currentTimeMillis() - recordStartMs) / 1000L).coerceAtLeast(0L)
            durationCallback?.invoke(elapsedSec)
            mainHandler.postDelayed(this, 250L)
        }
    }

    private fun ensureBgHandler(): Handler {
        bgHandler?.let { return it }
        val thread = HandlerThread("hkmtech_high_speed").apply { start() }
        handlerThread = thread
        return Handler(thread.looper).also { bgHandler = it }
    }

    fun queryCapabilities(
        isFrontCamera: Boolean,
        preferredCameraId: String? = null
    ): HighSpeedCapabilities {
        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as SystemCamera2Manager
        val wantedFacing = if (isFrontCamera) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val camId = preferredCameraId?.takeIf { id ->
            runCatching {
                camMgr.cameraIdList.contains(id) &&
                    camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == wantedFacing
            }.getOrDefault(false)
        } ?: camMgr.cameraIdList.firstOrNull { id ->
            runCatching {
                camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == wantedFacing
            }.getOrDefault(false)
        } ?: return HighSpeedCapabilities("0", 60, false, listOf(SlowMoFps.FPS_60))

        val chars = runCatching { camMgr.getCameraCharacteristics(camId) }.getOrNull()
            ?: return HighSpeedCapabilities(camId, 60, false, listOf(SlowMoFps.FPS_60))

        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val hsSupported = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val hsSizes = if (hsSupported && map != null) map.highSpeedVideoSizes.orEmpty() else emptyArray()

        var maxHwFps = chars.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            ?.maxOfOrNull { it.upper } ?: 30
        val availableRates = mutableSetOf<Int>()
        hsSizes.forEach { sz ->
            map?.getHighSpeedVideoFpsRangesFor(sz)?.forEach { r ->
                if (r.upper >= 120) {
                    availableRates.add(r.upper)
                    if (r.upper > maxHwFps) maxHwFps = r.upper
                }
            }
        }

        val options = buildList {
            add(SlowMoFps.FPS_60)
            if (availableRates.any { it >= 120 }) add(SlowMoFps.FPS_120)
            if (availableRates.any { it >= 240 }) add(SlowMoFps.FPS_240)
            if (availableRates.any { it >= 480 }) add(SlowMoFps.FPS_480)
            // Unlock 960fps whenever constrained high-speed (>= 120fps) is available (native 960 or optical interpolation)
            if (availableRates.any { it >= 120 }) add(SlowMoFps.FPS_960)
        }
        return HighSpeedCapabilities(
            cameraId = camId,
            maxHardwareFps = maxHwFps,
            isConstrainedHighSpeedSupported = hsSupported && availableRates.any { it >= 120 },
            supportedOptions = options
        )
    }

    fun resolveConfigForTarget(
        isFrontCamera: Boolean,
        target: SlowMoFps,
        preferFullHd: Boolean = true,
        preferredCameraId: String? = null
    ): HighSpeedConfig? {
        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as SystemCamera2Manager
        val wantedFacing = if (isFrontCamera) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        val camId = preferredCameraId?.takeIf { id ->
            runCatching {
                camMgr.cameraIdList.contains(id) &&
                    camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == wantedFacing
            }.getOrDefault(false)
        } ?: camMgr.cameraIdList.firstOrNull { id ->
            runCatching {
                camMgr.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) == wantedFacing
            }.getOrDefault(false)
        } ?: return null

        val chars = runCatching { camMgr.getCameraCharacteristics(camId) }.getOrNull() ?: return null
        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        if (!caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO)) {
            return null
        }
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return null
        val sensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val sizes = map.highSpeedVideoSizes.orEmpty()
        if (sizes.isEmpty()) return null

        data class Candidate(val size: Size, val range: Range<Int>)
        val candidates = mutableListOf<Candidate>()
        for (sz in sizes) {
            // Keep clean 720p..1080p aspect ratios first
            if (sz.width < 640 || sz.height < 480) continue
            map.getHighSpeedVideoFpsRangesFor(sz)?.forEach { r ->
                if (r.upper >= 120) {
                    candidates.add(Candidate(sz, r))
                }
            }
        }
        if (candidates.isEmpty()) return null

        val maxNative = candidates.maxOf { it.range.upper }
        val desiredHardwareFps = minOf(target.fps, maxNative)
        val interpolated = target.fps > maxNative

        // Choose exact or highest supported range <= desiredHardwareFps, favoring fixed (lower == upper)
        // and larger video resolution (e.g., 1920x1080 for 120fps, 1280x720 for 240/480fps)
        val filtered = candidates.filter { it.range.upper >= desiredHardwareFps }
            .ifEmpty { candidates.filter { it.range.upper == maxNative } }

        val best = filtered.sortedWith(
            compareBy<Candidate> { absDiff(it.range.upper, desiredHardwareFps) }
                .thenByDescending { if (it.range.lower == it.range.upper) 1 else 0 }
                .thenByDescending { if (preferFullHd) it.size.width * it.size.height else -(it.size.width * it.size.height) }
        ).firstOrNull() ?: return null

        return HighSpeedConfig(
            cameraId = camId,
            size = best.size,
            fpsRange = best.range,
            captureFps = best.range.upper,
            targetSlowMoFps = target,
            sensorOrientation = sensorOrientation,
            isFrontCamera = isFrontCamera,
            isInterpolated = interpolated
        )
    }

    @SuppressLint("MissingPermission")
    fun openPreviewSession(
        config: HighSpeedConfig,
        surface: Surface,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        val bg = ensureBgHandler()
        closeCameraAndSessionOnly()
        previewSurface = surface
        activeConfig = config

        val camMgr = context.getSystemService(Context.CAMERA_SERVICE) as SystemCamera2Manager
        try {
            camMgr.openCamera(
                config.cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        cameraDevice = camera
                        startIdlePreviewSession(camera, surface, onReady, onError)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        camera.close()
                        cameraDevice = null
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        camera.close()
                        cameraDevice = null
                        mainHandler.post { onError("High-speed camera error ($error)") }
                    }
                },
                bg
            )
        } catch (t: Throwable) {
            mainHandler.post { onError(t.message ?: "Unable to open high-speed camera") }
        }
    }

    private fun startIdlePreviewSession(
        camera: CameraDevice,
        surface: Surface,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        val bg = ensureBgHandler()
        runCatching {
            activeSession?.close()
            activeSession = null
            @Suppress("DEPRECATION")
            camera.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        activeSession = session
                        runCatching {
                            val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(surface)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            }.build()
                            session.setRepeatingRequest(req, null, bg)
                            mainHandler.post(onReady)
                        }.onFailure { err ->
                            mainHandler.post { onError(err.message ?: "Preview failed") }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        mainHandler.post { onError("High-speed preview configure failed") }
                    }
                },
                bg
            )
        }.onFailure {
            mainHandler.post { onError(it.message ?: "Failed creating preview session") }
        }
    }

    fun startRecording(
        outFile: File,
        useHevc: Boolean,
        deviceCardinalDeg: Float = 0f,
        onStarted: () -> Unit,
        onDurationTick: (Long) -> Unit,
        onError: (String) -> Unit
    ) {
        val camera = cameraDevice ?: run {
            onError("High-speed camera not open")
            return
        }
        val surface = previewSurface ?: run {
            onError("Preview surface missing")
            return
        }
        val config = activeConfig ?: run {
            onError("No high-speed configuration selected")
            return
        }
        val bg = ensureBgHandler()

        bg.post {
            try {
                runCatching {
                    activeSession?.stopRepeating()
                    activeSession?.close()
                }
                activeSession = null

                val pixels = config.size.width.toLong() * config.size.height.toLong()
                val fpsMul = (config.captureFps / 30.0).coerceIn(2.0, 12.0)
                val bitrate = ((pixels * 3.8 * fpsMul)).roundToInt().coerceIn(16_000_000, 75_000_000)

                val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                rec.setVideoSource(MediaRecorder.VideoSource.SURFACE)
                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                rec.setVideoEncoder(
                    if (useHevc) MediaRecorder.VideoEncoder.HEVC
                    else MediaRecorder.VideoEncoder.H264
                )
                rec.setVideoSize(config.size.width, config.size.height)
                rec.setVideoFrameRate(config.captureFps)
                rec.setVideoEncodingBitRate(bitrate)
                val orientationHint = HighSpeedOrientationMath.computeRecorderOrientationHint(
                    sensorOrientation = config.sensorOrientation,
                    isFrontCamera = config.isFrontCamera,
                    deviceCardinalDeg = deviceCardinalDeg.roundToInt()
                )
                lastRecordedOrientationHint = orientationHint
                rec.setOrientationHint(orientationHint)
                rec.setOutputFile(outFile.absolutePath)
                rec.prepare()
                val recSurface = rec.surface
                mediaRecorder = rec

                @Suppress("DEPRECATION")
                camera.createConstrainedHighSpeedCaptureSession(
                    listOf(surface, recSurface),
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            activeSession = session
                            val hsSession = session as? CameraConstrainedHighSpeedCaptureSession
                            if (hsSession == null) {
                                cleanupRecorderOnError(rec)
                                mainHandler.post { onError("High-speed session unavailable") }
                                return
                            }
                            try {
                                val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                                    addTarget(surface)
                                    addTarget(recSurface)
                                    set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, config.fpsRange)
                                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                                }
                                val burstRequests = hsSession.createHighSpeedRequestList(builder.build())
                                hsSession.setRepeatingBurst(burstRequests, null, bg)

                                rec.start()
                                isRecording = true
                                recordStartMs = System.currentTimeMillis()
                                durationCallback = onDurationTick
                                mainHandler.post {
                                    mainHandler.postDelayed(durationTicker, 250L)
                                    onStarted()
                                }
                            } catch (t: Throwable) {
                                cleanupRecorderOnError(rec)
                                mainHandler.post { onError(t.message ?: "Failed starting high-speed capture") }
                            }
                        }

                        override fun onConfigureFailed(session: CameraCaptureSession) {
                            cleanupRecorderOnError(rec)
                            mainHandler.post {
                                onError("Sensor rejected ${config.size.width}x${config.size.height}@${config.captureFps}fps")
                            }
                        }
                    },
                    bg
                )
            } catch (t: Throwable) {
                cleanupRecorderOnError(mediaRecorder)
                mainHandler.post { onError(t.message ?: "Unable to start high-speed recording") }
            }
        }
    }

    fun stopRecording(onFinished: (Boolean, String?) -> Unit) {
        val bg = ensureBgHandler()
        bg.post {
            isRecording = false
            mainHandler.removeCallbacks(durationTicker)
            val rec = mediaRecorder
            mediaRecorder = null
            var ok = false
            var errMsg: String? = null

            runCatching {
                activeSession?.stopRepeating()
                activeSession?.abortCaptures()
                activeSession?.close()
            }
            activeSession = null

            if (rec != null) {
                try {
                    rec.stop()
                    ok = true
                } catch (t: Throwable) {
                    errMsg = t.message ?: "Recording too short"
                    ok = false
                } finally {
                    runCatching { rec.reset(); rec.release() }
                }
            }

            // Resume live preview cleanly if camera stays open in Slow-Mo mode
            val cam = cameraDevice
            val surf = previewSurface
            if (cam != null && surf != null && surf.isValid) {
                startIdlePreviewSession(cam, surf, onReady = {}, onError = {})
            }

            mainHandler.post { onFinished(ok, errMsg) }
        }
    }

    private fun cleanupRecorderOnError(rec: MediaRecorder?) {
        isRecording = false
        mainHandler.removeCallbacks(durationTicker)
        if (rec != null) {
            runCatching { rec.reset(); rec.release() }
        }
        if (mediaRecorder === rec) mediaRecorder = null
    }

    private fun closeCameraAndSessionOnly() {
        isRecording = false
        mainHandler.removeCallbacks(durationTicker)
        cleanupRecorderOnError(mediaRecorder)
        runCatching {
            activeSession?.stopRepeating()
            activeSession?.close()
        }
        activeSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
    }

    fun release() {
        closeCameraAndSessionOnly()
        previewSurface = null
        activeConfig = null
        runCatching { handlerThread?.quitSafely() }
        handlerThread = null
        bgHandler = null
    }

    private fun absDiff(a: Int, b: Int): Int = kotlin.math.abs(a - b)
}
