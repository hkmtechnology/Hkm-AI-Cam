package com.hkmtech.luminaaicam.ai

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import com.hkmtech.luminaaicam.model.LongExposureStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hardware-accelerated MediaCodec + MediaMuxer MP4 encoder for Time-Lapse and Long-Exposure Video,
 * plus lossless MediaExtractor/MediaMuxer timestamp retiming for Slow Motion Video.
 */
class BitmapVideoEncoder(
    private val outputFile: File,
    private val width: Int,
    private val height: Int,
    private val fps: Int = 30,
    private val bitrate: Int = 6_000_000,
    private val mimeType: String = MediaFormat.MIMETYPE_VIDEO_AVC
) {
    private val evenWidth = if (width % 2 == 0) width else width - 1
    private val evenHeight = if (height % 2 == 0) height else height - 1

    private var codec: MediaCodec? = null
    private var inputSurface: Surface? = null
    private var muxer: MediaMuxer? = null
    private var trackIndex = -1
    private var muxerStarted = false
    private var frameCount = 0L
    private val bufferInfo = MediaCodec.BufferInfo()

    fun start() {
        val format = MediaFormat.createVideoFormat(mimeType, evenWidth, evenHeight).apply {
            setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
            )
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }

        val enc = MediaCodec.createEncoderByType(mimeType)
        enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        inputSurface = enc.createInputSurface()
        enc.start()
        codec = enc
        muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    fun encodeBitmap(bitmap: Bitmap) {
        val surface = inputSurface ?: return
        val enc = codec ?: return

        drainEncoder(endOfStream = false)

        val canvas = surface.lockHardwareCanvas()
        try {
            canvas.drawColor(Color.BLACK)
            val dst = Rect(0, 0, evenWidth, evenHeight)
            canvas.drawBitmap(bitmap, null, dst, null)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
        frameCount++
        drainEncoder(endOfStream = false)
    }

    fun finish(): Boolean {
        val enc = codec ?: return false
        runCatching {
            enc.signalEndOfInputStream()
            drainEncoder(endOfStream = true)
        }
        runCatching { inputSurface?.release() }
        runCatching { enc.stop(); enc.release() }
        runCatching {
            if (muxerStarted) muxer?.stop()
            muxer?.release()
        }
        codec = null
        inputSurface = null
        muxer = null
        return frameCount > 0 && outputFile.exists() && outputFile.length() > 0
    }

    private fun drainEncoder(endOfStream: Boolean) {
        val enc = codec ?: return
        val mx = muxer ?: return
        val timeoutUs = if (endOfStream) 10_000L else 0L

        while (true) {
            val index = enc.dequeueOutputBuffer(bufferInfo, timeoutUs)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        trackIndex = mx.addTrack(enc.outputFormat)
                        mx.start()
                        muxerStarted = true
                    }
                }
                index >= 0 -> {
                    val encodedData = enc.getOutputBuffer(index)
                    if (encodedData != null && bufferInfo.size > 0 &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                        muxerStarted
                    ) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        // Enforce steady 30fps presentation timestamps
                        bufferInfo.presentationTimeUs = (frameCount * 1_000_000L) / fps
                        mx.writeSampleData(trackIndex, encodedData, bufferInfo)
                    }
                    enc.releaseOutputBuffer(index, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
            }
        }
    }
}

/**
 * Real-time float RGB frame accumulator for Computational Long Exposure Photo & Video.
 */
class LongExposureAccumulator(
    private val width: Int,
    private val height: Int,
    private val style: LongExposureStyle,
    private val isVideoTrail: Boolean
) {
    private val count = width * height
    private val rBuf = FloatArray(count)
    private val gBuf = FloatArray(count)
    private val bBuf = FloatArray(count)
    private val pixelTmp = IntArray(count)
    private val outTmp = IntArray(count)
    var framesAccumulated = 0
        private set

    fun addFrame(bitmap: Bitmap): Bitmap {
        val scaled = if (bitmap.width == width && bitmap.height == height) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        }
        scaled.getPixels(pixelTmp, 0, width, 0, 0, width, height)
        framesAccumulated++

        when {
            style == LongExposureStyle.LIGHT_TRAILS && !isVideoTrail -> {
                // Max-lighten blend preserves bright trails across entire exposure
                for (i in 0 until count) {
                    val c = pixelTmp[i]
                    val r = ((c shr 16) and 0xFF).toFloat()
                    val g = ((c shr 8) and 0xFF).toFloat()
                    val b = (c and 0xFF).toFloat()
                    if (framesAccumulated == 1) {
                        rBuf[i] = r; gBuf[i] = g; bBuf[i] = b
                    } else {
                        if (r > rBuf[i]) rBuf[i] = r
                        if (g > gBuf[i]) gBuf[i] = g
                        if (b > bBuf[i]) bBuf[i] = b
                    }
                }
            }
            style == LongExposureStyle.LIGHT_TRAILS && isVideoTrail -> {
                // Exponential decay max-blend creates glowing moving light trails in video
                val decay = 0.90f
                for (i in 0 until count) {
                    val c = pixelTmp[i]
                    val r = ((c shr 16) and 0xFF).toFloat()
                    val g = ((c shr 8) and 0xFF).toFloat()
                    val b = (c and 0xFF).toFloat()
                    if (framesAccumulated == 1) {
                        rBuf[i] = r; gBuf[i] = g; bBuf[i] = b
                    } else {
                        rBuf[i] = max(r, rBuf[i] * decay)
                        gBuf[i] = max(g, gBuf[i] * decay)
                        bBuf[i] = max(b, bBuf[i] * decay)
                    }
                }
            }
            isVideoTrail -> {
                // Silky motion-blur video using exponential moving average
                val alpha = 0.22f
                val inv = 1f - alpha
                for (i in 0 until count) {
                    val c = pixelTmp[i]
                    val r = ((c shr 16) and 0xFF).toFloat()
                    val g = ((c shr 8) and 0xFF).toFloat()
                    val b = (c and 0xFF).toFloat()
                    if (framesAccumulated == 1) {
                        rBuf[i] = r; gBuf[i] = g; bBuf[i] = b
                    } else {
                        rBuf[i] = rBuf[i] * inv + r * alpha
                        gBuf[i] = gBuf[i] * inv + g * alpha
                        bBuf[i] = bBuf[i] * inv + b * alpha
                    }
                }
            }
            else -> {
                // True cumulative average for Long Exposure Photo motion blur
                val invN = 1f / framesAccumulated.toFloat()
                val prevWeight = (framesAccumulated - 1) * invN
                for (i in 0 until count) {
                    val c = pixelTmp[i]
                    val r = ((c shr 16) and 0xFF).toFloat()
                    val g = ((c shr 8) and 0xFF).toFloat()
                    val b = (c and 0xFF).toFloat()
                    rBuf[i] = rBuf[i] * prevWeight + r * invN
                    gBuf[i] = gBuf[i] * prevWeight + g * invN
                    bBuf[i] = bBuf[i] * prevWeight + b * invN
                }
            }
        }

        for (i in 0 until count) {
            val r = rBuf[i].roundToInt().coerceIn(0, 255)
            val g = gBuf[i].roundToInt().coerceIn(0, 255)
            val b = bBuf[i].roundToInt().coerceIn(0, 255)
            outTmp[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(outTmp, 0, width, 0, 0, width, height)
        }
    }
}

object VideoMediaStoreUtils {

    suspend fun saveMp4ToGallery(
        context: Context,
        sourceFile: File,
        prefix: String
    ): Uri? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return@withContext null
        val displayName = "${prefix}_${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/hkmtech")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        val ok = runCatching {
            resolver.openOutputStream(uri)?.use { rawOut ->
                java.io.BufferedOutputStream(rawOut, 262_144).use { bufOut ->
                    sourceFile.inputStream().buffered(262_144).use { inp ->
                        inp.copyTo(bufOut, bufferSize = 262_144)
                    }
                    bufOut.flush()
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            true
        }.getOrDefault(false)

        if (ok) uri else null
    }

    /**
     * Retimes an MP4 video track cleanly into smooth 30fps slow-motion playback.
     * Detects automatically whether the device HAL wrote real-time high-speed PTS
     * (e.g., 4,166 us at 240fps / 2,083 us at 480fps) or pre-dilated timestamps.
     */
    @SuppressLint("WrongConstant")
    private fun resolveVideoRotationDeg(
        context: Context,
        uri: Uri,
        format: MediaFormat?,
        fallbackRotationDeg: Int?
    ): Int {
        if (format != null && format.containsKey(MediaFormat.KEY_ROTATION)) {
            return format.getInteger(MediaFormat.KEY_ROTATION)
        }
        val mmr = android.media.MediaMetadataRetriever()
        val retrieved = runCatching {
            mmr.setDataSource(context, uri)
            mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
        }.getOrNull()
        runCatching { mmr.release() }
        return retrieved ?: (fallbackRotationDeg ?: 0)
    }

    suspend fun retimeMp4SlowMotion(
        context: Context,
        inputUri: Uri,
        slowFactor: Int,
        expectedCaptureFps: Int = 30,
        fallbackRotationDeg: Int? = null
    ): Uri? = withContext(Dispatchers.IO) {
        val outFile = File(context.cacheDir, "slomo_${System.currentTimeMillis()}.mp4")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        val success = runCatching {
            extractor.setDataSource(context, inputUri, null)
            var videoTrack = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrack = i
                    videoFormat = fmt
                    break
                }
            }
            if (videoTrack < 0 || videoFormat == null) return@runCatching false

            // Probe average source frame interval
            extractor.selectTrack(videoTrack)
            val probeTimes = mutableListOf<Long>()
            while (probeTimes.size < 8) {
                val t = extractor.sampleTime
                if (t < 0) break
                probeTimes.add(t)
                if (!extractor.advance()) break
            }
            val avgDeltaUs = if (probeTimes.size >= 2) {
                ((probeTimes.last() - probeTimes.first()).coerceAtLeast(1L)) / (probeTimes.size - 1)
            } else 33_333L

            extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val rotation = resolveVideoRotationDeg(context, inputUri, videoFormat, fallbackRotationDeg)
            muxer?.setOrientationHint(rotation)

            val outTrack = muxer!!.addTrack(videoFormat)
            muxer?.start()

            val buffer = ByteBuffer.allocate(1536 * 1024)
            val info = MediaCodec.BufferInfo()
            var frameIndex = 0L
            val isRealTimeHighSpeed = expectedCaptureFps >= 100 && avgDeltaUs < 16_000L
            // At >=100fps real-time capture, map every frame onto steady 30fps playback spacing (33,333 us/frame)
            val playbackStepUs = 33_333L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = if (isRealTimeHighSpeed) {
                    frameIndex * playbackStepUs
                } else {
                    extractor.sampleTime * slowFactor.toLong().coerceAtLeast(1L)
                }
                info.flags = extractor.sampleFlags
                muxer?.writeSampleData(outTrack, buffer, info)
                frameIndex++
                extractor.advance()
            }
            frameIndex > 0
        }.getOrDefault(false)

        runCatching { muxer?.stop(); muxer?.release() }
        runCatching { extractor.release() }

        if (!success) {
            outFile.delete()
            return@withContext null
        }

        val prefix = if (expectedCaptureFps >= 100) "hkmtech_SLOMO_${expectedCaptureFps}FPS" else "hkmtech_SLOMO"
        val saved = saveMp4ToGallery(context, outFile, prefix)
        outFile.delete()
        saved
    }

    /**
     * Synthesizes ultra-high-framerate Slow-Mo (e.g., 480fps -> 960fps or 240fps -> 480/960fps)
     * by decoding captured high-speed frames via MediaCodec and generating block-motion-compensated
     * intermediate frames encoded into silky 30fps slow-motion MP4.
     */
    suspend fun synthesizeUltraSlowMoMp4(
        context: Context,
        inputFile: File,
        captureFps: Int,
        targetEffectiveFps: Int,
        useHevc: Boolean,
        fallbackRotationDeg: Int? = null
    ): Uri? = withContext(Dispatchers.Default) {
        val interpMul = (targetEffectiveFps / captureFps.coerceAtLeast(60)).coerceIn(2, 4)
        val decodedFrames = decodeUprightFrames(context, inputFile, maxFrames = 360, fallbackRotationDeg = fallbackRotationDeg)
        if (decodedFrames.size < 2) {
            return@withContext retimeMp4SlowMotion(
                context = context,
                inputUri = Uri.fromFile(inputFile),
                slowFactor = (captureFps / 30).coerceAtLeast(2),
                expectedCaptureFps = captureFps,
                fallbackRotationDeg = fallbackRotationDeg
            )
        }

        val w = decodedFrames[0].width
        val h = decodedFrames[0].height
        val outFile = File(context.cacheDir, "slomo_960_${System.currentTimeMillis()}.mp4")
        val mime = if (useHevc && HeicPhotoEncoder.isH265Supported()) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        val encoder = BitmapVideoEncoder(
            outputFile = outFile,
            width = w,
            height = h,
            fps = 30,
            bitrate = 12_000_000,
            mimeType = mime
        )

        var ok = false
        val pixA = IntArray(w * h)
        val pixB = IntArray(w * h)
        val workBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            encoder.start()
            for (i in 0 until decodedFrames.lastIndex) {
                val bmpA = decodedFrames[i]
                val bmpB = decodedFrames[i + 1]
                encoder.encodeBitmap(bmpA)

                bmpA.getPixels(pixA, 0, w, 0, 0, w, h)
                bmpB.getPixels(pixB, 0, w, 0, 0, w, h)
                for (step in 1 until interpMul) {
                    val alpha = step.toFloat() / interpMul.toFloat()
                    val blended = motionInterpolatePixels(pixA, pixB, w, h, alpha)
                    workBmp.setPixels(blended, 0, w, 0, 0, w, h)
                    encoder.encodeBitmap(workBmp)
                }
            }
            encoder.encodeBitmap(decodedFrames.last())
            ok = encoder.finish()
        } catch (_: Throwable) {
            runCatching { encoder.finish() }
            ok = false
        } finally {
            decodedFrames.forEach { runCatching { if (!it.isRecycled) it.recycle() } }
            runCatching { workBmp.recycle() }
        }

        if (!ok) {
            outFile.delete()
            return@withContext retimeMp4SlowMotion(
                context = context,
                inputUri = Uri.fromFile(inputFile),
                slowFactor = (captureFps / 30).coerceAtLeast(2),
                expectedCaptureFps = captureFps,
                fallbackRotationDeg = fallbackRotationDeg
            )
        }

        val saved = saveMp4ToGallery(context, outFile, "hkmtech_SLOMO_${targetEffectiveFps}FPS")
        outFile.delete()
        saved
    }

    /**
     * Block-based bidirectional motion-compensated frame interpolation between [pixA] and [pixB]
     * at phase [alpha] in (0..1), reducing ghosting on fast-moving subjects.
     */
    internal fun motionInterpolatePixels(
        pixA: IntArray,
        pixB: IntArray,
        w: Int,
        h: Int,
        alpha: Float
    ): IntArray {
        val out = IntArray(w * h)
        val a256 = (alpha.coerceIn(0f, 1f) * 256f).roundToInt()
        val ia256 = 256 - a256
        val block = 16
        val searchRadius = 6

        fun lumaAt(pix: IntArray, x: Int, y: Int): Int {
            val c = pix[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]
            return (((c shr 16) and 0xFF) * 3 + ((c shr 8) and 0xFF) * 6 + (c and 0xFF)) / 10
        }

        var by = 0
        while (by < h) {
            val bh = minOf(block, h - by)
            var bx = 0
            while (bx < w) {
                val bw = minOf(block, w - bx)
                // Estimate horizontal & vertical motion vector per 16x16 macroblock
                var bestDx = 0
                var bestDy = 0
                var bestSad = Int.MAX_VALUE
                for (dy in -searchRadius..searchRadius step 2) {
                    for (dx in -searchRadius..searchRadius step 2) {
                        var sad = 0
                        var sy = 0
                        while (sy < bh) {
                            var sx = 0
                            while (sx < bw) {
                                val lA = lumaAt(pixA, bx + sx, by + sy)
                                val lB = lumaAt(pixB, bx + sx + dx, by + sy + dy)
                                sad += abs(lA - lB)
                                sx += 4
                            }
                            sy += 4
                        }
                        if (sad < bestSad) {
                            bestSad = sad
                            bestDx = dx
                            bestDy = dy
                        }
                    }
                }

                val shiftAX = -(bestDx * alpha).roundToInt()
                val shiftAY = -(bestDy * alpha).roundToInt()
                val shiftBX = (bestDx * (1f - alpha)).roundToInt()
                val shiftBY = (bestDy * (1f - alpha)).roundToInt()

                for (py in by until by + bh) {
                    val row = py * w
                    val ay = (py + shiftAY).coerceIn(0, h - 1) * w
                    val bRow = (py + shiftBY).coerceIn(0, h - 1) * w
                    for (px in bx until bx + bw) {
                        val cA = pixA[ay + (px + shiftAX).coerceIn(0, w - 1)]
                        val cB = pixB[bRow + (px + shiftBX).coerceIn(0, w - 1)]
                        val r = (((cA shr 16) and 0xFF) * ia256 + ((cB shr 16) and 0xFF) * a256) shr 8
                        val g = (((cA shr 8) and 0xFF) * ia256 + ((cB shr 8) and 0xFF) * a256) shr 8
                        val b = ((cA and 0xFF) * ia256 + (cB and 0xFF) * a256) shr 8
                        out[row + px] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
                bx += block
            }
            by += block
        }
        return out
    }

    private fun decodeUprightFrames(
        context: Context,
        file: File,
        maxFrames: Int,
        fallbackRotationDeg: Int?
    ): List<Bitmap> {
        val frames = mutableListOf<Bitmap>()
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var vTrack = -1
            var vFmt: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                if (fmt.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true) {
                    vTrack = i
                    vFmt = fmt
                    break
                }
            }
            if (vTrack < 0 || vFmt == null) return frames
            extractor.selectTrack(vTrack)

            val rotation = resolveVideoRotationDeg(context, Uri.fromFile(file), vFmt, fallbackRotationDeg)
            val mime = vFmt.getString(MediaFormat.KEY_MIME) ?: return frames
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(vFmt, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone && frames.size < maxFrames) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)
                        val size = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (size < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                if (outIdx >= 0) {
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    val img = runCatching { decoder.getOutputImage(outIdx) }.getOrNull()
                    if (img != null) {
                        val bmp = yuv420ImageToUprightBitmap(img, rotation)
                        if (bmp != null) frames.add(bmp)
                        img.close()
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { decoder?.stop(); decoder?.release() }
            runCatching { extractor.release() }
        }
        return frames
    }

    private fun yuv420ImageToUprightBitmap(image: Image, rotationDeg: Int): Bitmap? {
        val w = image.width
        val h = image.height
        val planes = image.planes
        if (planes.size < 3) return null
        val yBuf = planes[0].buffer; val yRowStride = planes[0].rowStride; val yPixStride = planes[0].pixelStride
        val uBuf = planes[1].buffer; val uRowStride = planes[1].rowStride; val uPixStride = planes[1].pixelStride
        val vBuf = planes[2].buffer; val vRowStride = planes[2].rowStride; val vPixStride = planes[2].pixelStride

        val pix = IntArray(w * h)
        for (py in 0 until h) {
            val yRow = py * yRowStride
            val uvRow = (py shr 1) * uRowStride
            val vRow = (py shr 1) * vRowStride
            val outRow = py * w
            for (px in 0 until w) {
                val uvCol = (px shr 1) * uPixStride
                val vCol = (px shr 1) * vPixStride
                val y = (yBuf.get(yRow + px * yPixStride).toInt() and 0xFF) - 16
                val u = (uBuf.get(uvRow + uvCol).toInt() and 0xFF) - 128
                val v = (vBuf.get(vRow + vCol).toInt() and 0xFF) - 128

                val y1192 = 1192 * y.coerceAtLeast(0)
                val r = ((y1192 + 1634 * v) shr 10).coerceIn(0, 255)
                val g = ((y1192 - 833 * v - 400 * u) shr 10).coerceIn(0, 255)
                val b = ((y1192 + 2066 * u) shr 10).coerceIn(0, 255)
                pix[outRow + px] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val base = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(pix, 0, w, 0, 0, w, h)
        }
        if (rotationDeg == 0) return base
        val mat = Matrix().apply { postRotate(rotationDeg.toFloat()) }
        return Bitmap.createBitmap(base, 0, 0, w, h, mat, false).also {
            if (it !== base) base.recycle()
        }
    }
}
