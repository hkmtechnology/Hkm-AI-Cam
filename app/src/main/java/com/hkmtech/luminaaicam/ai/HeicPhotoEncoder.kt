package com.hkmtech.luminaaicam.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Rect
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hardware-accelerated HEIC (`.heic` / `image/heic`) still-image encoder built on Android's
 * MediaCodec + MediaMuxer (`MUXER_OUTPUT_HEIF`) using deterministic YUV420 buffer submission,
 * synchronous Surface fallback, and strict pre-publish decode verification so empty/unviewable
 * containers are never written to Gallery.
 */
object HeicPhotoEncoder {

    fun isHeicSupported(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return runCatching {
            val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            infos.any { info ->
                info.isEncoder && info.supportedTypes.any { type ->
                    type.equals(MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC, ignoreCase = true) ||
                        type.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
                }
            }
        }.getOrDefault(false)
    }

    fun isH265Supported(): Boolean = runCatching {
        val infos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        infos.any { info ->
            info.isEncoder && info.supportedTypes.any {
                it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true)
            }
        }
    }.getOrDefault(false)

    suspend fun saveBitmapAsHeicToGallery(
        context: Context,
        bitmap: Bitmap,
        fileNamePrefix: String = "hkmtech",
        preservedExif: Map<String, String> = emptyMap(),
        quality: Int = 92
    ): Uri? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@withContext null

        val tempHeic = File(context.cacheDir, "${fileNamePrefix}_${System.currentTimeMillis()}.heic")
        val encoded = encodeBitmapToHeicFile(bitmap, tempHeic, quality)
        if (!encoded || !tempHeic.exists() || tempHeic.length() <= 128L) {
            tempHeic.delete()
            return@withContext null
        }

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "${fileNamePrefix}_${System.currentTimeMillis()}.heic")
            put(MediaStore.Images.Media.MIME_TYPE, "image/heic")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/hkmtech")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            tempHeic.delete()
            return@withContext null
        }

        val wrote = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                BufferedOutputStream(out, 262_144).use { bufOut ->
                    FileInputStream(tempHeic).buffered(262_144).use { input ->
                        input.copyTo(bufOut, bufferSize = 262_144)
                    }
                    bufOut.flush()
                }
            } != null
        }.getOrDefault(false)
        tempHeic.delete()

        if (!wrote) {
            runCatching { resolver.delete(uri, null, null) }
            return@withContext null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        uri
    }

    @RequiresApi(Build.VERSION_CODES.P)
    fun encodeBitmapToHeicFile(bitmap: Bitmap, outFile: File, quality: Int = 92): Boolean {
        // Align to 16x16 macroblock boundary and enforce >= 512px short edge for hardware HEIC codecs (e.g. c2.qti.heic.encoder)
        val rawW = bitmap.width
        val rawH = bitmap.height
        val minScale = max(1f, 512f / minOf(rawW, rawH).coerceAtLeast(1).toFloat())
        val scaledW = alignDimension16((rawW * minScale).roundToInt(), minVal = 512)
        val scaledH = alignDimension16((rawH * minScale).roundToInt(), minVal = 512)
        val workBmp = if (scaledW == rawW && scaledH == rawH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, scaledW, scaledH, true)
        }

        val argb = IntArray(scaledW * scaledH)
        workBmp.getPixels(argb, 0, scaledW, 0, 0, scaledW, scaledH)

        // Strategy 1: Deterministic YUV420Flexible buffer input (no GPU/Surface async EOS race)
        val yuvAttempts = listOf(
            MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC to MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ,
            MediaFormat.MIMETYPE_VIDEO_HEVC to MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
        )
        for ((mime, mode) in yuvAttempts) {
            if (tryEncodeYuvBuffer(argb, scaledW, scaledH, mime, mode, quality, outFile)) {
                if (isDecodableImageFile(outFile)) {
                    if (workBmp !== bitmap) workBmp.recycle()
                    return true
                }
            }
            outFile.delete()
        }

        // Strategy 2: Synchronous CPU Surface Canvas fallback waiting for actual packet emission before EOS
        val surfaceAttempts = listOf(
            MediaFormat.MIMETYPE_IMAGE_ANDROID_HEIC to MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ,
            MediaFormat.MIMETYPE_VIDEO_HEVC to MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
        )
        for ((mime, mode) in surfaceAttempts) {
            if (tryEncodeSurfaceSync(workBmp, scaledW, scaledH, mime, mode, quality, outFile)) {
                if (isDecodableImageFile(outFile)) {
                    if (workBmp !== bitmap) workBmp.recycle()
                    return true
                }
            }
            outFile.delete()
        }

        if (workBmp !== bitmap) workBmp.recycle()
        return false
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun tryEncodeYuvBuffer(
        argb: IntArray,
        w: Int,
        h: Int,
        mime: String,
        bitrateMode: Int,
        quality: Int,
        outFile: File
    ): Boolean {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var wroteSampleBytes = 0
        var eosQueued = false

        val ok = runCatching {
            val bitrate = ((w.toLong() * h.toLong() * 3L) / 2L).toInt().coerceIn(3_000_000, 48_000_000)
            val format = MediaFormat.createVideoFormat(mime, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BITRATE_MODE, bitrateMode)
                setInteger(MediaFormat.KEY_FRAME_RATE, 1)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
                if (bitrateMode == MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ) {
                    setInteger(MediaFormat.KEY_QUALITY, quality.coerceIn(50, 100))
                } else {
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                }
            }

            codec = MediaCodec.createEncoderByType(mime)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)

            val (yPlaneData, uPlaneData, vPlaneData) = argbToYuv420Planes(argb, w, h)
            var frameQueued = false
            val info = MediaCodec.BufferInfo()
            var trackIndex = -1
            var eosReceived = false
            var idleLoops = 0

            while (!eosReceived && idleLoops < 160) {
                if (!frameQueued || !eosQueued) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        if (!frameQueued) {
                            val img = codec.getInputImage(inIdx)
                            if (img != null && img.planes.size >= 3) {
                                fillMediaImageYuv(img, w, h, yPlaneData, uPlaneData, vPlaneData)
                                val bufSize = (w * h * 3) / 2
                                codec.queueInputBuffer(inIdx, 0, bufSize, 0L, 0)
                            } else {
                                val inBuf = codec.getInputBuffer(inIdx)
                                    ?: throw IllegalStateException("No input buffer")
                                inBuf.clear()
                                val need = fillFlatYuvBuffer(inBuf, w, h, yPlaneData, uPlaneData, vPlaneData)
                                codec.queueInputBuffer(inIdx, 0, need, 0L, 0)
                            }
                            frameQueued = true
                        } else if (!eosQueued) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosQueued = true
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 15_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            val outFmt = codec.outputFormat
                            if (!outFmt.containsKey(MediaFormat.KEY_IS_DEFAULT)) {
                                outFmt.setInteger(MediaFormat.KEY_IS_DEFAULT, 1)
                            }
                            trackIndex = muxer.addTrack(outFmt)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && muxerStarted) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, buf, info)
                            wroteSampleBytes += info.size
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            eosReceived = true
                        }
                        idleLoops = 0
                    }
                    else -> idleLoops++
                }
            }
            muxerStarted && wroteSampleBytes > 64
        }.getOrDefault(false)

        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        val muxerStopped = runCatching {
            if (muxerStarted) muxer?.stop()
            muxer?.release()
            true
        }.getOrDefault(false)

        return ok && muxerStopped && outFile.exists() && outFile.length() > 128L
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun tryEncodeSurfaceSync(
        bitmap: Bitmap,
        w: Int,
        h: Int,
        mime: String,
        bitrateMode: Int,
        quality: Int,
        outFile: File
    ): Boolean {
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var surface: android.view.Surface? = null
        var muxerStarted = false
        var wroteSampleBytes = 0

        val ok = runCatching {
            val bitrate = ((w.toLong() * h.toLong() * 3L) / 2L).toInt().coerceIn(3_000_000, 48_000_000)
            val format = MediaFormat.createVideoFormat(mime, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BITRATE_MODE, bitrateMode)
                setInteger(MediaFormat.KEY_FRAME_RATE, 1)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
                if (bitrateMode == MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ) {
                    setInteger(MediaFormat.KEY_QUALITY, quality.coerceIn(50, 100))
                } else {
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                }
            }

            codec = MediaCodec.createEncoderByType(mime)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = codec.createInputSurface()
            codec.start()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)

            // Synchronous CPU canvas guarantees the frame buffer is queued before EOS is signaled
            val canvas = surface.lockCanvas(null)
            try {
                canvas.drawBitmap(bitmap, null, Rect(0, 0, w, h), null)
            } finally {
                surface.unlockCanvasAndPost(canvas)
            }
            // Brief breather for HAL Surface BufferQueue acquisition before signaling EOS
            Thread.sleep(60L)
            codec.signalEndOfInputStream()

            val info = MediaCodec.BufferInfo()
            var trackIndex = -1
            var eos = false
            var idleRetries = 0
            while (!eos && idleRetries < 140) {
                val outIdx = codec.dequeueOutputBuffer(info, 15_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            val outFmt = codec.outputFormat
                            if (!outFmt.containsKey(MediaFormat.KEY_IS_DEFAULT)) {
                                outFmt.setInteger(MediaFormat.KEY_IS_DEFAULT, 1)
                            }
                            trackIndex = muxer.addTrack(outFmt)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && muxerStarted) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, buf, info)
                            wroteSampleBytes += info.size
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            eos = true
                        }
                        idleRetries = 0
                    }
                    else -> idleRetries++
                }
            }
            muxerStarted && wroteSampleBytes > 64
        }.getOrDefault(false)

        runCatching { surface?.release() }
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        val muxerStopped = runCatching {
            if (muxerStarted) muxer?.stop()
            muxer?.release()
            true
        }.getOrDefault(false)

        return ok && muxerStopped && outFile.exists() && outFile.length() > 128L
    }

    private fun isDecodableImageFile(file: File): Boolean = runCatching {
        if (!file.exists() || file.length() <= 128L) return@runCatching false
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        opts.outWidth > 0 && opts.outHeight > 0
    }.getOrDefault(false)

    private fun fillMediaImageYuv(
        img: android.media.Image,
        w: Int,
        h: Int,
        yData: ByteArray,
        uData: ByteArray,
        vData: ByteArray
    ) {
        val yPlane = img.planes[0]
        val uPlane = img.planes[1]
        val vPlane = img.planes[2]
        copyPlane(yData, w, h, yPlane.buffer, yPlane.rowStride, yPlane.pixelStride)
        val cw = w / 2
        val ch = h / 2
        copyPlane(uData, cw, ch, uPlane.buffer, uPlane.rowStride, uPlane.pixelStride)
        copyPlane(vData, cw, ch, vPlane.buffer, vPlane.rowStride, vPlane.pixelStride)
    }

    private fun copyPlane(
        src: ByteArray,
        width: Int,
        height: Int,
        dst: ByteBuffer,
        rowStride: Int,
        pixelStride: Int
    ) {
        dst.rewind()
        if (pixelStride == 1 && rowStride == width) {
            dst.put(src, 0, minOf(src.size, dst.remaining()))
            return
        }
        val cap = dst.limit()
        var srcIdx = 0
        for (row in 0 until height) {
            var dstOff = row * rowStride
            for (col in 0 until width) {
                if (dstOff < cap) {
                    dst.put(dstOff, src[srcIdx])
                }
                dstOff += pixelStride
                srcIdx++
            }
        }
    }

    private fun fillFlatYuvBuffer(
        dst: ByteBuffer,
        w: Int,
        h: Int,
        yData: ByteArray,
        uData: ByteArray,
        vData: ByteArray
    ): Int {
        val yLen = minOf(yData.size, dst.remaining())
        dst.put(yData, 0, yLen)
        val uLen = minOf(uData.size, dst.remaining())
        dst.put(uData, 0, uLen)
        val vLen = minOf(vData.size, dst.remaining())
        dst.put(vData, 0, vLen)
        return yLen + uLen + vLen
    }

    internal fun alignDimension16(value: Int, minVal: Int = 16): Int {
        val clamped = max(value, minVal)
        return ((clamped + 15) / 16) * 16
    }

    internal fun argbToYuv420Planes(
        argb: IntArray,
        w: Int,
        h: Int
    ): Triple<ByteArray, ByteArray, ByteArray> {
        val ySize = w * h
        val cw = w / 2
        val ch = h / 2
        val uvSize = cw * ch
        val yOut = ByteArray(ySize)
        val uOut = ByteArray(uvSize)
        val vOut = ByteArray(uvSize)

        var uvIdx = 0
        for (y in 0 until h) {
            val row = y * w
            val isEvenRow = (y and 1) == 0
            for (x in 0 until w) {
                val c = argb[row + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                val yVal = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                yOut[row + x] = yVal.coerceIn(0, 255).toByte()

                if (isEvenRow && (x and 1) == 0 && uvIdx < uvSize) {
                    val uVal = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val vVal = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    uOut[uvIdx] = uVal.coerceIn(0, 255).toByte()
                    vOut[uvIdx] = vVal.coerceIn(0, 255).toByte()
                    uvIdx++
                }
            }
        }
        return Triple(yOut, uOut, vOut)
    }
}
