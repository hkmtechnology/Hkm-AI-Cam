package com.hkmtech.luminaaicam.camera

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Size
import android.view.Surface
import androidx.camera.core.SurfaceRequest
import androidx.camera.video.VideoOutput
import java.io.File
import java.util.concurrent.Executor
import kotlin.math.roundToInt

/**
 * Public CameraX [VideoOutput] implementation backed by [MediaRecorder] + a persistent
 * [MediaCodec] input surface so 8-bit SDR H.265/HEVC (and H.264) recording works cleanly
 * on any device without restricted CameraX internal APIs.
 */
class HevcMediaRecorderOutput(
    private val context: Context,
    private val callbackExecutor: Executor,
    private val useHevc: Boolean,
    private val targetFps: Int = 30
) : VideoOutput {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var persistentSurface: Surface? = null
    private var currentResolution: Size = Size(1920, 1080)
    private var currentRotationDegrees: Int = 0

    private var mediaRecorder: MediaRecorder? = null
    private var activePfd: ParcelFileDescriptor? = null
    private var activeMediaUri: Uri? = null
    private var activeTempFile: File? = null
    private var isRecording = false
    private var isPaused = false
    private var recordingStartMs = 0L
    private var accumulatedPausedMs = 0L
    private var pauseStartedMs = 0L

    private var onDurationCallback: ((Long) -> Unit)? = null
    private var onAmplitudeCallback: ((Float) -> Unit)? = null
    private var onFinalizeUriCallback: ((Uri?, String?) -> Unit)? = null
    private var onFinalizeFileCallback: ((File?, String?) -> Unit)? = null

    private val tickerRunnable = object : Runnable {
        override fun run() {
            if (!isRecording) return
            val now = System.currentTimeMillis()
            if (!isPaused) {
                val activeMs = (now - recordingStartMs - accumulatedPausedMs).coerceAtLeast(0L)
                onDurationCallback?.invoke(activeMs / 1000L)
                val amp = runCatching { mediaRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
                onAmplitudeCallback?.invoke((amp / 32767f).coerceIn(0f, 1f))
            }
            mainHandler.postDelayed(this, 250L)
        }
    }

    override fun onSurfaceRequested(request: SurfaceRequest) {
        currentResolution = request.resolution
        request.setTransformationInfoListener(callbackExecutor) { info ->
            currentRotationDegrees = info.rotationDegrees
        }
        val surface = persistentSurface ?: MediaCodec.createPersistentInputSurface().also {
            persistentSurface = it
        }
        request.provideSurface(surface, callbackExecutor) {
            // Surface remains reusable while bound; cleaned up explicitly in release().
        }
    }

    fun startToMediaStore(
        enableAudio: Boolean,
        onStarted: () -> Unit,
        onDurationTick: (Long) -> Unit,
        onAudioAmplitude: (Float) -> Unit,
        onFinalized: (Uri?, String?) -> Unit
    ) {
        val name = "hkmtech_VID_${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/hkmtech")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        val pfd = uri?.let { runCatching { context.contentResolver.openFileDescriptor(it, "rw") }.getOrNull() }
        if (uri == null || pfd == null) {
            uri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
            onFinalized(null, "Unable to allocate video file in Gallery")
            return
        }

        activeMediaUri = uri
        activeTempFile = null
        activePfd = pfd
        onDurationCallback = onDurationTick
        onAmplitudeCallback = onAudioAmplitude
        onFinalizeUriCallback = onFinalized
        onFinalizeFileCallback = null

        val err = prepareAndStartRecorder(pfd.fileDescriptor, enableAudio)
        if (err != null) {
            runCatching { pfd.close() }
            runCatching { context.contentResolver.delete(uri, null, null) }
            activePfd = null
            activeMediaUri = null
            onFinalized(null, err)
            return
        }
        onStarted()
    }

    fun startToTempFile(
        tempFile: File,
        onStarted: () -> Unit,
        onDurationTick: (Long) -> Unit,
        onFinalized: (File?, String?) -> Unit
    ) {
        val pfd = runCatching {
            ParcelFileDescriptor.open(
                tempFile,
                ParcelFileDescriptor.MODE_READ_WRITE or
                    ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE
            )
        }.getOrNull()
        if (pfd == null) {
            onFinalized(null, "Unable to create Slow-Mo temp file")
            return
        }

        activeTempFile = tempFile
        activeMediaUri = null
        activePfd = pfd
        onDurationCallback = onDurationTick
        onAmplitudeCallback = null
        onFinalizeFileCallback = onFinalized
        onFinalizeUriCallback = null

        val err = prepareAndStartRecorder(pfd.fileDescriptor, enableAudio = false)
        if (err != null) {
            runCatching { pfd.close() }
            tempFile.delete()
            activePfd = null
            activeTempFile = null
            onFinalized(null, err)
            return
        }
        onStarted()
    }

    private fun prepareAndStartRecorder(
        fd: java.io.FileDescriptor,
        enableAudio: Boolean
    ): String? {
        val surface = persistentSurface ?: return "Recorder surface not ready yet"
        val res = currentResolution
        val evenW = (res.width and 1.inv()).coerceAtLeast(320)
        val evenH = (res.height and 1.inv()).coerceAtLeast(240)
        val effectiveFps = targetFps.coerceIn(15, 120)
        val pixels = evenW.toLong() * evenH.toLong()
        val fpsScale = (effectiveFps / 30.0).coerceIn(0.8, 2.5)
        val bitrate = if (useHevc) {
            (pixels * 5.2 * fpsScale).roundToInt().coerceIn(5_000_000, 48_000_000)
        } else {
            (pixels * 7.5 * fpsScale).roundToInt().coerceIn(6_000_000, 60_000_000)
        }

        return try {
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            if (enableAudio) {
                rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            }
            rec.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            rec.setInputSurface(surface)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setVideoEncoder(
                if (useHevc) MediaRecorder.VideoEncoder.HEVC
                else MediaRecorder.VideoEncoder.H264
            )
            rec.setVideoSize(evenW, evenH)
            rec.setVideoFrameRate(effectiveFps)
            rec.setVideoEncodingBitRate(bitrate)
            if (enableAudio) {
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                rec.setAudioEncodingBitRate(128_000)
                rec.setAudioSamplingRate(44_100)
            }
            rec.setOrientationHint(currentRotationDegrees)
            rec.setOutputFile(fd)
            rec.prepare()
            rec.start()

            mediaRecorder = rec
            isRecording = true
            isPaused = false
            recordingStartMs = System.currentTimeMillis()
            accumulatedPausedMs = 0L
            mainHandler.postDelayed(tickerRunnable, 250L)
            null
        } catch (t: Throwable) {
            runCatching { mediaRecorder?.reset(); mediaRecorder?.release() }
            mediaRecorder = null
            t.message ?: "Failed to start ${if (useHevc) "H.265" else "H.264"} encoder"
        }
    }

    fun pause() {
        if (!isRecording || isPaused) return
        runCatching {
            mediaRecorder?.pause()
            isPaused = true
            pauseStartedMs = System.currentTimeMillis()
        }
    }

    fun resume() {
        if (!isRecording || !isPaused) return
        runCatching {
            mediaRecorder?.resume()
            accumulatedPausedMs += (System.currentTimeMillis() - pauseStartedMs).coerceAtLeast(0L)
            isPaused = false
        }
    }

    fun stop() {
        if (!isRecording) return
        isRecording = false
        mainHandler.removeCallbacks(tickerRunnable)

        val uri = activeMediaUri
        val tempFile = activeTempFile
        val pfd = activePfd
        val uriCb = onFinalizeUriCallback
        val fileCb = onFinalizeFileCallback

        activeMediaUri = null
        activeTempFile = null
        activePfd = null
        onFinalizeUriCallback = null
        onFinalizeFileCallback = null
        onDurationCallback = null
        onAmplitudeCallback = null

        ioExecutor.execute {
            val stopOk = runCatching {
                mediaRecorder?.stop()
                true
            }.getOrDefault(false)
            runCatching { mediaRecorder?.reset() }
            runCatching { mediaRecorder?.release() }
            mediaRecorder = null
            runCatching { pfd?.close() }

            if (uri != null) {
                if (stopOk) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val values = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                        runCatching { context.contentResolver.update(uri, values, null, null) }
                    }
                    mainHandler.post { uriCb?.invoke(uri, null) }
                } else {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    mainHandler.post { uriCb?.invoke(null, "Recording stopped before frames finalized") }
                }
            } else if (tempFile != null) {
                if (stopOk && tempFile.exists() && tempFile.length() > 0L) {
                    mainHandler.post { fileCb?.invoke(tempFile, null) }
                } else {
                    tempFile.delete()
                    mainHandler.post { fileCb?.invoke(null, "Slow-Mo recording too short") }
                }
            }
        }
    }

    fun release() {
        if (isRecording) stop()
        mainHandler.removeCallbacks(tickerRunnable)
        runCatching { persistentSurface?.release() }
        runCatching { ioExecutor.shutdown() }
        persistentSurface = null
    }
}
