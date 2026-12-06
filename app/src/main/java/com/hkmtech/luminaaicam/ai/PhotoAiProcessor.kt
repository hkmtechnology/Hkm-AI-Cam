package com.hkmtech.luminaaicam.ai

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.hkmtech.luminaaicam.model.CapturedMediaItem
import com.hkmtech.luminaaicam.model.ColorTuneSettings
import com.hkmtech.luminaaicam.model.CropRatioPreset
import com.hkmtech.luminaaicam.model.CutoutEffect
import com.hkmtech.luminaaicam.model.DistortQuad
import com.hkmtech.luminaaicam.model.DoubleExposureBlendMode
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.GalleryFrameStyle
import com.hkmtech.luminaaicam.model.ProColorProfile
import com.hkmtech.luminaaicam.model.RelightMode
import com.hkmtech.luminaaicam.model.SkyStyle
import com.hkmtech.luminaaicam.model.WatermarkStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Post-capture on-device AI image processing:
 * - ML Kit Subject Segmentation (AI Bokeh, Color Pop, Transparent Sticker PNG)
 * - AI Auto-Enhance (adaptive tonal stretch + vibrance)
 * - Cinematic / Analog / Mono LUT ColorMatrix filters
 * - EXIF inspector & MediaStore persistence
 */
class PhotoAiProcessor(private val context: Context) {

    private val subjectSegmenter by lazy {
        SubjectSegmentation.getClient(
            SubjectSegmenterOptions.Builder()
                .enableForegroundConfidenceMask()
                .enableForegroundBitmap()
                .build()
        )
    }

    private val selfieSegmenter by lazy {
        Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
                .build()
        )
    }

    fun requestOptionalModules() {
        runCatching {
            val client = ModuleInstall.getClient(context)
            val request = ModuleInstallRequest.newBuilder()
                .addApi(subjectSegmenter)
                .build()
            client.installModules(request)
        }
    }

    private val imageLabeler by lazy {
        ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.55f)
                .build()
        )
    }

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val privacyFaceDetector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .build()
        )
    }

    suspend fun loadBitmapFromUri(uri: Uri, maxDim: Int = 1600, mutable: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    if (mutable) {
                        decoder.isMutableRequired = true
                    }
                    val w = info.size.width
                    val h = info.size.height
                    val longest = max(w, h)
                    if (longest > maxDim && maxDim > 0) {
                        val scale = maxDim.toFloat() / longest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).roundToInt().coerceAtLeast(1),
                            (h * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
            if (decoded != null) return@withContext decoded
        }
        runCatching {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            var sampleSize = 1
            val longest = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while (longest / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = mutable
            }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return@runCatching null

            applyExifOrientation(uri, decoded)
        }.getOrNull()
    }

    private fun applyExifOrientation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = android.graphics.Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    suspend fun extractTagsAndOcr(bitmap: Bitmap): Pair<List<String>, String> = withContext(Dispatchers.Default) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val labels = runCatching {
            imageLabeler.process(image).await().take(6).map { it.text }
        }.getOrDefault(emptyList())
        val ocr = runCatching {
            textRecognizer.process(image).await().text.trim()
        }.getOrDefault("")
        labels to ocr
    }

    suspend fun extractSubjectMask(
        bitmap: Bitmap,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f,
        allowFocusFallback: Boolean = false
    ): FloatArray? = withContext(Dispatchers.Default) {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        // 1. Try general multi-subject segmentation (GMS optional module — supports people, pets & objects)
        val subjectMask = runCatching {
            val result = subjectSegmenter.process(inputImage).await()
            val buffer: FloatBuffer = result.foregroundConfidenceMask ?: return@runCatching null
            buffer.rewind()
            val arr = FloatArray(buffer.remaining())
            buffer.get(arr)
            if (arr.size == bitmap.width * bitmap.height && arr.any { it > 0.45f }) arr else null
        }.getOrNull()
        if (subjectMask != null) {
            return@withContext refineMaskJointBilateral(bitmap, subjectMask)
        }

        // 2. Ensure Play Services module download is queued if missing, and fall back to bundled SelfieSegmentation
        requestOptionalModules()
        val selfieUpsampled = runCatching {
            val selfieMask = selfieSegmenter.process(inputImage).await()
            val mW = selfieMask.width
            val mH = selfieMask.height
            val buf = selfieMask.buffer
            buf.rewind()
            val src = FloatArray(mW * mH)
            for (i in src.indices) {
                src[i] = if (buf.remaining() >= 4) buf.float else 0f
            }
            if (src.none { it > 0.40f }) return@runCatching null
            bilinearResizeMask(src, mW, mH, bitmap.width, bitmap.height)
        }.getOrNull()

        if (selfieUpsampled != null) {
            return@withContext refineMaskJointBilateral(bitmap, selfieUpsampled)
        }

        // 3. Optional center/tap-focus depth falloff fallback when ML segmentation finds no subject
        if (allowFocusFallback) {
            return@withContext buildRadialFocusFallbackMask(bitmap.width, bitmap.height, focusX, focusY)
        }
        null
    }

    suspend fun bakeFilterToUri(
        uri: Uri,
        preset: FilterPreset,
        customLut: CubeLut3D? = null,
        keepOriginalCleanCopy: Boolean = false
    ): Uri? = withContext(Dispatchers.IO) {
        if (preset == FilterPreset.NONE) return@withContext null
        val bmp = loadBitmapFromUri(uri, maxDim = 4096) ?: return@withContext null
        val filtered = when {
            preset == FilterPreset.CUSTOM_LUT && customLut != null ->
                ShaderAndLutEngine.applyCubeLutToBitmap(bmp, customLut)
            preset == FilterPreset.AGSL_HALATION ||
                preset == FilterPreset.AGSL_TILT_SHIFT ||
                preset == FilterPreset.AGSL_CHROMATIC ->
                ShaderAndLutEngine.applyAgslEffectToBitmap(bmp, preset)
            else -> applyColorFilter(bmp, preset)
        }
        if (keepOriginalCleanCopy) {
            return@withContext saveBitmapToGallery(filtered, isPng = false)
        }
        val wrote = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                filtered.compress(Bitmap.CompressFormat.JPEG, 95, stream)
            } != null
        }.getOrDefault(false)
        if (wrote) uri else null
    }

    suspend fun bakePortraitBokehToUri(
        uri: Uri,
        bokehStrength: Float,
        focusX: Float = 0.5f,
        focusY: Float = 0.5f
    ): Boolean = withContext(Dispatchers.IO) {
        val preservedExif = readPreservedExifTags(uri)
        val bmp = loadBitmapFromUri(uri, maxDim = 3072) ?: return@withContext false
        val mask = extractSubjectMask(
            bitmap = bmp,
            focusX = focusX,
            focusY = focusY,
            allowFocusFallback = true
        ) ?: return@withContext false
        if (mask.size != bmp.width * bmp.height) return@withContext false
        val bokehBmp = applyBokehWithMask(bmp, mask, bokehStrength)
        val wrote = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                bokehBmp.compress(Bitmap.CompressFormat.JPEG, 95, stream)
            } != null
        }.getOrDefault(false)
        if (wrote) {
            writePreservedExifTags(uri, preservedExif)
        }
        wrote
    }

    private fun readPreservedExifTags(uri: Uri): Map<String, String> = runCatching {
        val tags = listOf(
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_DATETIME_ORIGINAL
        )
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            buildMap {
                tags.forEach { tag ->
                    exif.getAttribute(tag)?.let { put(tag, it) }
                }
            }
        } ?: emptyMap()
    }.getOrDefault(emptyMap())

    private fun writePreservedExifTags(uri: Uri, tags: Map<String, String>) {
        if (tags.isEmpty()) return
        runCatching {
            context.contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                val exif = ExifInterface(pfd.fileDescriptor)
                tags.forEach { (k, v) -> exif.setAttribute(k, v) }
                exif.setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL.toString())
                exif.saveAttributes()
            }
        }
    }

    suspend fun bakeWatermarkToUri(
        uri: Uri,
        style: WatermarkStyle,
        tagline: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (style == WatermarkStyle.OFF) return@withContext false
        val preservedExif = readPreservedExifTags(uri)
        val summary = readExifSummary(uri)
        val bmp = loadBitmapFromUri(uri, maxDim = 4096) ?: return@withContext false
        val stamped = CreatorProEngine.applyWatermarkStamp(bmp, style, summary, tagline)
        val wrote = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                java.io.BufferedOutputStream(stream, 65_536).use { bufOut ->
                    stamped.compress(Bitmap.CompressFormat.JPEG, 95, bufOut)
                    bufOut.flush()
                }
            } != null
        }.getOrDefault(false)
        if (wrote) writePreservedExifTags(uri, preservedExif)
        wrote
    }

    /**
     * Single-pass post-capture pipeline (Portrait Bokeh + Color Filter + Watermark) replacing
     * 3 separate MediaStore decode/re-encode cycles with a single pass.
     * Returns optional clean-styled duplicate URI when [keepOriginalCleanCopy] is enabled alongside [filterPreset].
     */
    suspend fun processSavedPhotoSinglePass(
        uri: Uri,
        applyPortraitBokeh: Boolean,
        bokehStrength: Float,
        focusX: Float,
        focusY: Float,
        filterPreset: FilterPreset,
        customLut: CubeLut3D?,
        keepOriginalCleanCopy: Boolean,
        watermarkStyle: WatermarkStyle,
        watermarkTagline: String,
        enhanceDetails: Boolean = false,
        proColorProfile: ProColorProfile = ProColorProfile.STANDARD
    ): Uri? = withContext(Dispatchers.Default) {
        if (!enhanceDetails &&
            !applyPortraitBokeh &&
            proColorProfile == ProColorProfile.STANDARD &&
            filterPreset == FilterPreset.NONE &&
            watermarkStyle == WatermarkStyle.OFF
        ) {
            return@withContext null
        }
        val preservedExif = readPreservedExifTags(uri)
        val exifSummary = if (watermarkStyle != WatermarkStyle.OFF) readExifSummary(uri) else ""
        val maxDim = if (applyPortraitBokeh) 2400 else 3072
        var working = loadBitmapFromUri(uri, maxDim = maxDim, mutable = true) ?: return@withContext null

        if (enhanceDetails) {
            working = ComputationalPhotoEngine.enhancePhotoDetailsBitmap(working, strength = 0.42f)
        }

        if (applyPortraitBokeh) {
            val mask = extractSubjectMask(
                bitmap = working,
                focusX = focusX,
                focusY = focusY,
                allowFocusFallback = true
            )
            if (mask != null && mask.size == working.width * working.height) {
                working = applyBokehWithMask(working, mask, bokehStrength)
            }
        }

        val hasStyleOrProColor = filterPreset != FilterPreset.NONE || proColorProfile != ProColorProfile.STANDARD
        val cleanBase = if (keepOriginalCleanCopy && hasStyleOrProColor) {
            working.copy(working.config ?: Bitmap.Config.ARGB_8888, true)
        } else null

        if (proColorProfile != ProColorProfile.STANDARD) {
            working = ShaderAndLutEngine.applyProColorInPlace(working, proColorProfile)
        }

        if (filterPreset != FilterPreset.NONE) {
            working = when {
                filterPreset == FilterPreset.CUSTOM_LUT && customLut != null ->
                    ShaderAndLutEngine.applyCubeLutToBitmap(working, customLut)
                filterPreset == FilterPreset.AGSL_HALATION ||
                    filterPreset == FilterPreset.AGSL_TILT_SHIFT ||
                    filterPreset == FilterPreset.AGSL_CHROMATIC ->
                    ShaderAndLutEngine.applyAgslEffectToBitmap(working, filterPreset)
                else -> applyColorFilter(working, filterPreset)
            }
        }

        if (keepOriginalCleanCopy && hasStyleOrProColor && cleanBase != null) {
            val styledStamped = if (watermarkStyle != WatermarkStyle.OFF) {
                CreatorProEngine.applyWatermarkStamp(working, watermarkStyle, exifSummary, watermarkTagline)
            } else working
            val cleanStamped = if (watermarkStyle != WatermarkStyle.OFF) {
                CreatorProEngine.applyWatermarkStamp(cleanBase, watermarkStyle, exifSummary, watermarkTagline)
            } else cleanBase
            context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                java.io.BufferedOutputStream(stream, 65_536).use { bufOut ->
                    cleanStamped.compress(Bitmap.CompressFormat.JPEG, 95, bufOut)
                    bufOut.flush()
                }
            }
            writePreservedExifTags(uri, preservedExif)
            val prefix = if (filterPreset != FilterPreset.NONE) "hkmtech_LUT" else "hkmtech_PRO"
            return@withContext saveBitmapToGallery(styledStamped, isPng = false, fileNamePrefix = prefix)
        }

        if (watermarkStyle != WatermarkStyle.OFF) {
            working = CreatorProEngine.applyWatermarkStamp(working, watermarkStyle, exifSummary, watermarkTagline)
        }

        val wrote = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                java.io.BufferedOutputStream(stream, 65_536).use { bufOut ->
                    working.compress(Bitmap.CompressFormat.JPEG, 95, bufOut)
                    bufOut.flush()
                }
            } != null
        }.getOrDefault(false)
        if (wrote) writePreservedExifTags(uri, preservedExif)
        null
    }

    /**
     * Streams calibrated Pro Colour grading onto an already-saved high-resolution (including 50MP 6144x8192)
     * JPEG URI in-place using 64-row strips so full native resolution & EXIF tags are preserved safely.
     */
    suspend fun applyProColorToSavedUri(
        uri: Uri,
        proColorProfile: ProColorProfile
    ): Boolean = withContext(Dispatchers.Default) {
        if (proColorProfile == ProColorProfile.STANDARD) return@withContext false
        runCatching {
            val preservedExif = readPreservedExifTags(uri)
            val bmp = loadBitmapFromUri(uri, maxDim = 8192, mutable = true) ?: return@withContext false
            val graded = ShaderAndLutEngine.applyProColorInPlace(bmp, proColorProfile)
            val wrote = context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                java.io.BufferedOutputStream(stream, 65_536).use { bufOut ->
                    graded.compress(Bitmap.CompressFormat.JPEG, 96, bufOut)
                    bufOut.flush()
                }
            } != null
            if (!bmp.isRecycled) bmp.recycle()
            if (graded !== bmp && !graded.isRecycled) graded.recycle()
            if (wrote) writePreservedExifTags(uri, preservedExif)
            wrote
        }.getOrDefault(false)
    }

    suspend fun applyEffectsPipeline(
        source: Bitmap,
        autoEnhance: Boolean,
        filterPreset: FilterPreset,
        cutoutEffect: CutoutEffect,
        bokehStrength: Float,
        cachedMask: FloatArray?,
        customLut: CubeLut3D? = null,
        customBgBitmap: Bitmap? = null,
        skyStyle: SkyStyle = SkyStyle.OFF,
        skyRelightStrength: Float = 0.55f,
        doubleExposureBitmap: Bitmap? = null,
        doubleExposureOpacity: Float = 0f,
        doubleExposureBlend: DoubleExposureBlendMode = DoubleExposureBlendMode.SCREEN,
        doubleExposureScale: Float = 1f,
        colorTune: ColorTuneSettings = ColorTuneSettings(),
        rotate90Steps: Int = 0,
        flipHorizontal: Boolean = false,
        flipVertical: Boolean = false,
        straightenAngleDeg: Float = 0f,
        tiltHorizontalDeg: Float = 0f,
        tiltVerticalDeg: Float = 0f,
        distortQuad: DistortQuad = DistortQuad(),
        cropRatio: CropRatioPreset = CropRatioPreset.ORIGINAL,
        cropLeft: Float = 0f,
        cropTop: Float = 0f,
        cropRight: Float = 1f,
        cropBottom: Float = 1f,
        watermarkStyle: WatermarkStyle = WatermarkStyle.OFF,
        watermarkTagline: String = "Shot on hkmtech",
        exifSummary: String = "",
        privacyRedact: Boolean = false,
        galleryFrameStyle: GalleryFrameStyle = GalleryFrameStyle.NONE
    ): Pair<Bitmap, FloatArray?> = withContext(Dispatchers.Default) {
        val hasCustomCrop = cropLeft > 0.005f || cropTop > 0.005f || cropRight < 0.995f || cropBottom < 0.995f
        val normSteps = ((rotate90Steps % 4) + 4) % 4
        var working = CreatorProEngine.applyCropGeometry(
            src = source,
            rotate90Steps = normSteps,
            flipHorizontal = flipHorizontal,
            flipVertical = flipVertical,
            angleDeg = straightenAngleDeg,
            tiltHorizontalDeg = tiltHorizontalDeg,
            tiltVerticalDeg = tiltVerticalDeg,
            distortQuad = distortQuad,
            cropRatio = if (hasCustomCrop) CropRatioPreset.ORIGINAL else cropRatio
        )
        if (hasCustomCrop) {
            working = CreatorProEngine.cropNormalizedRect(working, cropLeft, cropTop, cropRight, cropBottom)
        }
        if (autoEnhance) working = autoEnhanceBitmap(working)

        val geometryChanged = normSteps != 0 ||
            flipHorizontal ||
            flipVertical ||
            kotlin.math.abs(straightenAngleDeg) >= 0.05f ||
            kotlin.math.abs(tiltHorizontalDeg) >= 0.05f ||
            kotlin.math.abs(tiltVerticalDeg) >= 0.05f ||
            !distortQuad.isIdentity ||
            (cropRatio != CropRatioPreset.ORIGINAL && cropRatio != CropRatioPreset.FREE) ||
            hasCustomCrop

        val needsSubjectMask = cutoutEffect != CutoutEffect.NONE ||
            skyStyle != SkyStyle.OFF ||
            colorTune.relightMode != RelightMode.OFF
        val mask: FloatArray? = if (!needsSubjectMask) {
            cachedMask
        } else if (!geometryChanged && cachedMask != null && cachedMask.size == working.width * working.height) {
            cachedMask
        } else {
            extractSubjectMask(working)
        }

        if (!colorTune.isNeutral) {
            val validMask = mask?.takeIf { it.size == working.width * working.height }
            working = CreatorProEngine.applyColorTuneToBitmap(working, colorTune, validMask)
        }
        if (filterPreset != FilterPreset.NONE) {
            working = when {
                filterPreset == FilterPreset.CUSTOM_LUT && customLut != null ->
                    ShaderAndLutEngine.applyCubeLutToBitmap(working, customLut)
                filterPreset == FilterPreset.AGSL_HALATION ||
                    filterPreset == FilterPreset.AGSL_TILT_SHIFT ||
                    filterPreset == FilterPreset.AGSL_CHROMATIC ->
                    ShaderAndLutEngine.applyAgslEffectToBitmap(working, filterPreset)
                else -> applyColorFilter(working, filterPreset)
            }
        }
        if (doubleExposureBitmap != null && doubleExposureOpacity > 0.01f) {
            working = CreatorProEngine.applyDoubleExposure(
                base = working,
                overlay = doubleExposureBitmap,
                mode = doubleExposureBlend,
                opacity = doubleExposureOpacity,
                scale = doubleExposureScale
            )
        }

        if (skyStyle != SkyStyle.OFF) {
            val validMask = mask?.takeIf { it.size == working.width * working.height }
            working = CreatorProEngine.applySkyReplacement(working, skyStyle, skyRelightStrength, validMask)
        }

        if (cutoutEffect != CutoutEffect.NONE && mask != null && mask.size == working.width * working.height) {
            working = when (cutoutEffect) {
                CutoutEffect.BOKEH_BLUR -> applyBokehWithMask(working, mask, bokehStrength)
                CutoutEffect.COLOR_POP -> applyColorPopWithMask(working, mask)
                CutoutEffect.STUDIO_RELIGHT -> applyStudioRelightWithMask(working, mask)
                CutoutEffect.BG_CYBER -> applyGradientBackdropWithMask(working, mask, Color.rgb(10, 14, 34), Color.rgb(92, 22, 130))
                CutoutEffect.BG_SUNSET -> applyGradientBackdropWithMask(working, mask, Color.rgb(48, 16, 44), Color.rgb(218, 96, 44))
                CutoutEffect.BG_CUSTOM -> applyCustomBackgroundWithMask(working, mask, customBgBitmap)
                CutoutEffect.TRANSPARENT_STICKER -> applyStickerMask(working, mask)
                CutoutEffect.NONE -> working
            }
        }

        if (privacyRedact) {
            working = redactPrivacyFacesAndText(working)
        }
        if (watermarkStyle != WatermarkStyle.OFF && cutoutEffect != CutoutEffect.TRANSPARENT_STICKER) {
            working = CreatorProEngine.applyWatermarkStamp(working, watermarkStyle, exifSummary, watermarkTagline)
        }
        if (galleryFrameStyle != GalleryFrameStyle.NONE && cutoutEffect != CutoutEffect.TRANSPARENT_STICKER) {
            working = CreatorProEngine.composeGalleryFrame(working, galleryFrameStyle, exifSummary, watermarkTagline)
        }
        working to (if (geometryChanged) null else mask)
    }

    private fun autoEnhanceBitmap(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        var minL = 255
        var maxL = 0
        // Sample every 4th pixel for fast percentile-like range estimation
        for (i in pixels.indices step 4) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val luma = (r * 77 + g * 150 + b * 29) shr 8
            if (luma < minL) minL = luma
            if (luma > maxL) maxL = luma
        }

        val low = (minL + 6).coerceIn(0, 60)
        val high = (maxL - 6).coerceIn(190, 255)
        val scale = if (high > low + 16) 255f / (high - low) else 1f

        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            var r = ((c shr 16) and 0xFF)
            var g = ((c shr 8) and 0xFF)
            var b = (c and 0xFF)

            // Contrast stretch + gentle shadow lift
            r = (((r - low) * scale).roundToInt()).coerceIn(0, 255)
            g = (((g - low) * scale).roundToInt()).coerceIn(0, 255)
            b = (((b - low) * scale).roundToInt()).coerceIn(0, 255)

            // Mild vibrance boost
            val avg = (r + g + b) / 3f
            r = (avg + (r - avg) * 1.18f).roundToInt().coerceIn(0, 255)
            g = (avg + (g - avg) * 1.18f).roundToInt().coerceIn(0, 255)
            b = (avg + (b - avg) * 1.18f).roundToInt().coerceIn(0, 255)

            out[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun applyColorFilter(src: Bitmap, preset: FilterPreset): Bitmap {
        val cm = buildColorMatrixForFilter(preset) ?: return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun applyBokehWithMask(src: Bitmap, mask: FloatArray, strength: Float): Bitmap {
        val w = src.width
        val h = src.height
        val s = strength.coerceIn(0.05f, 1f)
        val blurredBg = buildHaloFreeOpticalBokeh(src, mask, s)

        val fgPixels = IntArray(w * h)
        val bgPixels = IntArray(w * h)
        src.getPixels(fgPixels, 0, w, 0, 0, w, h)
        blurredBg.getPixels(bgPixels, 0, w, 0, 0, w, h)

        val out = IntArray(w * h)
        for (i in out.indices) {
            val conf = smoothstep(0.18f, 0.82f, mask[i])
            out[i] = when {
                conf >= 0.99f -> fgPixels[i]
                conf <= 0.01f -> bgPixels[i]
                else -> blendArgb(bgPixels[i], fgPixels[i], conf)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Separable normalized optical bokeh that weights pixels strictly by background confidence (1 - mask)^2
     * in squared-luminance space so subject colors never bleed outward into a halo, and highlights bloom smoothly.
     */
    private fun buildHaloFreeOpticalBokeh(src: Bitmap, mask: FloatArray, strength: Float): Bitmap {
        val w = src.width
        val h = src.height
        val targetMinDown = (1.6f + strength * 2.2f).coerceIn(1.6f, 3.8f)
        val downFactor = max(w / 680f, targetMinDown).coerceAtLeast(1.4f)
        val bw = max(96, (w / downFactor).roundToInt())
        val bh = max(96, (h / downFactor).roundToInt())

        val smallBmp = Bitmap.createScaledBitmap(src, bw, bh, true)
        val smallMask = bilinearResizeMask(mask, w, h, bw, bh)
        val smallPix = IntArray(bw * bh)
        smallBmp.getPixels(smallPix, 0, bw, 0, 0, bw, bh)

        val outSmall = computeBackgroundOnlyBokehBuffer(smallPix, smallMask, bw, bh, strength)

        val bokehSmallBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).apply {
            setPixels(outSmall, 0, bw, 0, 0, bw, bh)
        }
        return Bitmap.createScaledBitmap(bokehSmallBmp, w, h, true)
    }

    /**
     * Fast edge-aware joint bilateral mask refiner: snaps coarse ML segmentation boundaries cleanly
     * onto actual subject color edges (hair, shoulders, objects) without blurring sharp contours.
     */
    private fun refineMaskJointBilateral(src: Bitmap, rawMask: FloatArray): FloatArray {
        val w = src.width
        val h = src.height
        val refW = min(w, 480)
        val refH = max(1, (h.toFloat() / w.coerceAtLeast(1) * refW).roundToInt())

        val refBmp = if (refW == w && refH == h) src else Bitmap.createScaledBitmap(src, refW, refH, true)
        val refPix = IntArray(refW * refH)
        refBmp.getPixels(refPix, 0, refW, 0, 0, refW, refH)
        val mSmall = if (refW == w && refH == h) rawMask else bilinearResizeMask(rawMask, w, h, refW, refH)
        val mRefined = refineMaskBilateralAtWorkingRes(refPix, mSmall, refW, refH)

        return if (refW == w && refH == h) mRefined else bilinearResizeMask(mRefined, refW, refH, w, h)
    }

    private fun bilinearResizeMask(src: FloatArray, srcW: Int, srcH: Int, dstW: Int, dstH: Int): FloatArray {
        if (srcW == dstW && srcH == dstH) return src
        val out = FloatArray(dstW * dstH)
        val xRatio = (srcW - 1).coerceAtLeast(1).toFloat() / dstW.coerceAtLeast(1)
        val yRatio = (srcH - 1).coerceAtLeast(1).toFloat() / dstH.coerceAtLeast(1)
        for (y in 0 until dstH) {
            val fy = y * yRatio
            val y0 = fy.toInt().coerceIn(0, srcH - 1)
            val y1 = (y0 + 1).coerceIn(0, srcH - 1)
            val dy = fy - y0
            val dstRow = y * dstW
            val row0 = y0 * srcW
            val row1 = y1 * srcW
            for (x in 0 until dstW) {
                val fx = x * xRatio
                val x0 = fx.toInt().coerceIn(0, srcW - 1)
                val x1 = (x0 + 1).coerceIn(0, srcW - 1)
                val dx = fx - x0
                val top = src[row0 + x0] * (1f - dx) + src[row0 + x1] * dx
                val bot = src[row1 + x0] * (1f - dx) + src[row1 + x1] * dx
                out[dstRow + x] = top * (1f - dy) + bot * dy
            }
        }
        return out
    }

    private fun buildRadialFocusFallbackMask(w: Int, h: Int, focusX: Float, focusY: Float): FloatArray {
        val out = FloatArray(w * h)
        val cx = focusX.coerceIn(0.15f, 0.85f) * w
        val cy = focusY.coerceIn(0.15f, 0.85f) * h
        val rx = w * 0.34f
        val ry = h * 0.34f
        for (y in 0 until h) {
            val dy = (y - cy) / ry
            val rowOff = y * w
            for (x in 0 until w) {
                val dx = (x - cx) / rx
                val dist = sqrt(dx * dx + dy * dy)
                out[rowOff + x] = (1f - smoothstep(0.65f, 1.55f, dist)).coerceIn(0f, 1f)
            }
        }
        return out
    }

    private fun applyColorPopWithMask(src: Bitmap, mask: FloatArray): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        for (i in pixels.indices) {
            val c = pixels[i]
            val conf = ((mask[i] - 0.35f) / 0.45f).coerceIn(0f, 1f)
            if (conf >= 0.98f) {
                out[i] = c
            } else {
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val gray = ((r * 77 + g * 150 + b * 29) shr 8).coerceIn(0, 255)
                val bw = (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
                out[i] = if (conf <= 0.02f) bw else blendArgb(bw, c, conf)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun applyStickerMask(src: Bitmap, mask: FloatArray): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        for (i in pixels.indices) {
            val conf = ((mask[i] - 0.4f) / 0.35f).coerceIn(0f, 1f)
            val alpha = (conf * 255f).roundToInt().coerceIn(0, 255)
            out[i] = (alpha shl 24) or (pixels[i] and 0x00FFFFFF)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun applyStudioRelightWithMask(src: Bitmap, mask: FloatArray): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val ny = y.toFloat() / h
            for (x in 0 until w) {
                val i = y * w + x
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val conf = ((mask[i] - 0.35f) / 0.45f).coerceIn(0f, 1f)

                // Warm key light from top-left on subject + moody dimmed background
                val nx = x.toFloat() / w
                val keyGain = 1.12f + (1f - nx) * 0.16f + (1f - ny) * 0.08f
                val fgR = (r * keyGain).roundToInt().coerceIn(0, 255)
                val fgG = (g * (keyGain - 0.02f)).roundToInt().coerceIn(0, 255)
                val fgB = (b * (keyGain - 0.06f)).roundToInt().coerceIn(0, 255)
                val fg = (0xFF shl 24) or (fgR shl 16) or (fgG shl 8) or fgB

                val bg = (0xFF shl 24) or ((r * 0.24f).roundToInt() shl 16) or
                    ((g * 0.24f).roundToInt() shl 8) or (b * 0.28f).roundToInt()
                out[i] = blendArgb(bg, fg, conf)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun applyGradientBackdropWithMask(
        src: Bitmap,
        mask: FloatArray,
        topColor: Int,
        bottomColor: Int
    ): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val t = y.toFloat() / h.coerceAtLeast(1)
            val bg = blendArgb(topColor, bottomColor, t)
            for (x in 0 until w) {
                val i = y * w + x
                val conf = ((mask[i] - 0.35f) / 0.45f).coerceIn(0f, 1f)
                out[i] = blendArgb(bg, pixels[i], conf)
            }
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun applyCustomBackgroundWithMask(
        src: Bitmap,
        mask: FloatArray,
        customBg: Bitmap?
    ): Bitmap {
        if (customBg == null) {
            return applyGradientBackdropWithMask(src, mask, Color.rgb(12, 22, 42), Color.rgb(28, 72, 118))
        }
        val w = src.width
        val h = src.height
        val bgScaled = if (customBg.width == w && customBg.height == h) customBg
        else Bitmap.createScaledBitmap(customBg, w, h, true)

        val fgPix = IntArray(w * h)
        val bgPix = IntArray(w * h)
        src.getPixels(fgPix, 0, w, 0, 0, w, h)
        bgScaled.getPixels(bgPix, 0, w, 0, 0, w, h)

        val out = IntArray(w * h)
        for (i in out.indices) {
            val conf = ((mask[i] - 0.35f) / 0.45f).coerceIn(0f, 1f)
            out[i] = blendArgb(bgPix[i], fgPix[i], conf)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    private fun blendArgb(bg: Int, fg: Int, t: Float): Int {
        val inv = 1f - t
        val r = (((bg shr 16) and 0xFF) * inv + ((fg shr 16) and 0xFF) * t).roundToInt()
        val g = (((bg shr 8) and 0xFF) * inv + ((fg shr 8) and 0xFF) * t).roundToInt()
        val b = ((bg and 0xFF) * inv + (fg and 0xFF) * t).roundToInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }


    suspend fun saveBitmapToGallery(
        bitmap: Bitmap,
        isPng: Boolean,
        asHeic: Boolean = false,
        fileNamePrefix: String = "hkmtech_Edit",
        jpegQuality: Int = 95
    ): Uri? = withContext(Dispatchers.IO) {
        if (asHeic && !isPng) {
            val heicUri = HeicPhotoEncoder.saveBitmapAsHeicToGallery(
                context = context,
                bitmap = bitmap,
                fileNamePrefix = fileNamePrefix
            )
            if (heicUri != null) return@withContext heicUri
        }
        val ext = if (isPng) "png" else "jpg"
        val mime = if (isPng) "image/png" else "image/jpeg"
        val displayName = "${fileNamePrefix}_${System.currentTimeMillis()}.$ext"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/hkmtech")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        runCatching {
            resolver.openOutputStream(uri)?.use { stream ->
                java.io.BufferedOutputStream(stream, 65_536).use { bufOut ->
                    val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    bitmap.compress(format, jpegQuality.coerceIn(75, 100), bufOut)
                    bufOut.flush()
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }.getOrNull()
    }

    suspend fun convertTempCaptureToGallery(
        tempFile: File,
        asHeic: Boolean,
        applyPortraitBokeh: Boolean,
        bokehStrength: Float,
        focusX: Float,
        focusY: Float,
        filterPreset: FilterPreset,
        customLut: CubeLut3D?,
        watermarkStyle: WatermarkStyle = WatermarkStyle.OFF,
        watermarkTagline: String = "Shot on hkmtech",
        enhanceDetails: Boolean = true,
        proColorProfile: ProColorProfile = ProColorProfile.STANDARD
    ): Pair<Uri?, Boolean> = withContext(Dispatchers.IO) {
        val uriFromFile = Uri.fromFile(tempFile)
        val exifTags = readPreservedExifTags(uriFromFile)
        val summary = readExifSummary(uriFromFile)
        val rawBmp = loadBitmapFromUri(uriFromFile, maxDim = 4096, mutable = true) ?: return@withContext (null to false)
        var working = rawBmp

        if (enhanceDetails) {
            working = ComputationalPhotoEngine.enhancePhotoDetailsBitmap(working, strength = 0.42f)
        }

        if (applyPortraitBokeh) {
            val mask = extractSubjectMask(
                bitmap = working,
                focusX = focusX,
                focusY = focusY,
                allowFocusFallback = true
            )
            if (mask != null && mask.size == working.width * working.height) {
                working = applyBokehWithMask(working, mask, bokehStrength)
            }
        }
        if (proColorProfile != ProColorProfile.STANDARD) {
            working = ShaderAndLutEngine.applyProColorInPlace(working, proColorProfile)
        }
        if (filterPreset != FilterPreset.NONE) {
            working = when {
                filterPreset == FilterPreset.CUSTOM_LUT && customLut != null ->
                    ShaderAndLutEngine.applyCubeLutToBitmap(working, customLut)
                filterPreset == FilterPreset.AGSL_HALATION ||
                    filterPreset == FilterPreset.AGSL_TILT_SHIFT ||
                    filterPreset == FilterPreset.AGSL_CHROMATIC ->
                    ShaderAndLutEngine.applyAgslEffectToBitmap(working, filterPreset)
                else -> applyColorFilter(working, filterPreset)
            }
        }
        if (watermarkStyle != WatermarkStyle.OFF) {
            working = CreatorProEngine.applyWatermarkStamp(working, watermarkStyle, summary, watermarkTagline)
        }

        if (asHeic) {
            val heicUri = HeicPhotoEncoder.saveBitmapAsHeicToGallery(
                context = context,
                bitmap = working,
                fileNamePrefix = "hkmtech",
                preservedExif = exifTags
            )
            if (heicUri != null) {
                return@withContext (heicUri to true)
            }
        }

        val jpgUri = saveBitmapToGallery(working, isPng = false, asHeic = false, fileNamePrefix = "hkmtech")
        if (jpgUri != null && exifTags.isNotEmpty()) {
            writePreservedExifTags(jpgUri, exifTags)
        }
        (jpgUri to false)
    }

    suspend fun saveBitmapToCacheForShare(
        bitmap: Bitmap,
        stripExifAsJpeg: Boolean = false
    ): Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val ext = if (stripExifAsJpeg) "jpg" else "png"
            val file = File(context.cacheDir, "hkmtech_share_${System.currentTimeMillis()}.$ext")
            FileOutputStream(file).use { out ->
                val fmt = if (stripExifAsJpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
                bitmap.compress(fmt, 95, out)
            }
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        }.getOrNull()
    }

    suspend fun readExifSummary(uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val w = exif.getAttribute(ExifInterface.TAG_IMAGE_WIDTH) ?: "?"
                val h = exif.getAttribute(ExifInterface.TAG_IMAGE_LENGTH) ?: "?"
                val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                val fNum = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                val exp = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                val model = exif.getAttribute(ExifInterface.TAG_MODEL) ?: android.os.Build.MODEL
                buildString {
                    append("$model • ${w}×${h}")
                    if (fNum != null) append(" • f/$fNum")
                    if (exp != null) append(" • ${exp}s")
                    if (iso != null) append(" • ISO $iso")
                }
            } ?: ""
        }.getOrDefault("")
    }

    suspend fun queryRecentMedia(limit: Int = 60, aiIndex: AiMediaIndex? = null): List<CapturedMediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<CapturedMediaItem>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.SIZE
        )
        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        val selectionArgs = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )
        val sortOrder = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
        val queryUri = MediaStore.Files.getContentUri("external")

        runCatching {
            context.contentResolver.query(queryUri, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                while (cursor.moveToNext() && items.size < limit) {
                    val fileSize = cursor.getLong(sizeCol)
                    if (fileSize in 1L..128L) continue // Skip corrupted/incomplete empty headers
                    val id = cursor.getLong(idCol)
                    val type = cursor.getInt(typeCol)
                    val isVideo = type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    val contentUri = if (isVideo) {
                        Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString())
                    } else {
                        Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id.toString())
                    }
                    val meta = aiIndex?.getMetadata(contentUri)
                    items.add(
                        CapturedMediaItem(
                            uri = contentUri,
                            isVideo = isVideo,
                            displayName = cursor.getString(nameCol) ?: "",
                            timestampMs = cursor.getLong(dateCol) * 1000L,
                            aiCaption = meta?.caption,
                            aiTags = meta?.tags.orEmpty(),
                            ocrText = meta?.ocrText
                        )
                    )
                }
            }
        }
        items
    }

    companion object {
        internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        internal fun computeBackgroundOnlyBokehBuffer(
            smallPix: IntArray,
            smallMask: FloatArray,
            bw: Int,
            bh: Int,
            strength: Float
        ): IntArray {
            val rAcc = FloatArray(bw * bh)
            val gAcc = FloatArray(bw * bh)
            val bAcc = FloatArray(bw * bh)
            val wAcc = FloatArray(bw * bh)

            for (i in smallPix.indices) {
                val fgConf = smoothstep(0.16f, 0.78f, smallMask[i])
                val bgW = (1f - fgConf) * (1f - fgConf)
                val c = smallPix[i]
                val r = ((c shr 16) and 0xFF).toFloat()
                val g = ((c shr 8) and 0xFF).toFloat()
                val b = (c and 0xFF).toFloat()
                // Optical gamma (~2.0) preserves bright background highlights cleanly during blur
                rAcc[i] = (r * r) * bgW
                gAcc[i] = (g * g) * bgW
                bAcc[i] = (b * b) * bgW
                wAcc[i] = bgW
            }

            val passes = if (strength > 0.6f) 4 else if (strength > 0.3f) 3 else 2
            val radius = if (strength > 0.45f) 3 else 2
            val tmpR = FloatArray(bw * bh)
            val tmpG = FloatArray(bw * bh)
            val tmpB = FloatArray(bw * bh)
            val tmpW = FloatArray(bw * bh)

            repeat(passes) {
                separableWeightedHorizontal(rAcc, gAcc, bAcc, wAcc, tmpR, tmpG, tmpB, tmpW, bw, bh, radius)
                separableWeightedVertical(tmpR, tmpG, tmpB, tmpW, rAcc, gAcc, bAcc, wAcc, bw, bh, radius)
            }

            val outSmall = IntArray(bw * bh)
            for (i in outSmall.indices) {
                val tw = wAcc[i]
                if (tw > 0.0005f) {
                    val invW = 1f / tw
                    val r = sqrt((rAcc[i] * invW).coerceIn(0f, 65025f)).roundToInt().coerceIn(0, 255)
                    val g = sqrt((gAcc[i] * invW).coerceIn(0f, 65025f)).roundToInt().coerceIn(0, 255)
                    val b = sqrt((bAcc[i] * invW).coerceIn(0f, 65025f)).roundToInt().coerceIn(0, 255)
                    outSmall[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                } else {
                    outSmall[i] = smallPix[i]
                }
            }
            return outSmall
        }

        private fun separableWeightedHorizontal(
            srcR: FloatArray, srcG: FloatArray, srcB: FloatArray, srcW: FloatArray,
            dstR: FloatArray, dstG: FloatArray, dstB: FloatArray, dstW: FloatArray,
            w: Int, h: Int, radius: Int
        ) {
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
                    for (dx in -radius..radius) {
                        val nx = (x + dx).coerceIn(0, w - 1)
                        val idx = rowOff + nx
                        val k = (radius + 1 - abs(dx)).toFloat()
                        sr += srcR[idx] * k
                        sg += srcG[idx] * k
                        sb += srcB[idx] * k
                        sw += srcW[idx] * k
                    }
                    dstR[rowOff + x] = sr
                    dstG[rowOff + x] = sg
                    dstB[rowOff + x] = sb
                    dstW[rowOff + x] = sw
                }
            }
        }

        private fun separableWeightedVertical(
            srcR: FloatArray, srcG: FloatArray, srcB: FloatArray, srcW: FloatArray,
            dstR: FloatArray, dstG: FloatArray, dstB: FloatArray, dstW: FloatArray,
            w: Int, h: Int, radius: Int
        ) {
            for (x in 0 until w) {
                for (y in 0 until h) {
                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
                    for (dy in -radius..radius) {
                        val ny = (y + dy).coerceIn(0, h - 1)
                        val idx = ny * w + x
                        val k = (radius + 1 - abs(dy)).toFloat()
                        sr += srcR[idx] * k
                        sg += srcG[idx] * k
                        sb += srcB[idx] * k
                        sw += srcW[idx] * k
                    }
                    val dstIdx = y * w + x
                    dstR[dstIdx] = sr
                    dstG[dstIdx] = sg
                    dstB[dstIdx] = sb
                    dstW[dstIdx] = sw
                }
            }
        }

        internal fun refineMaskBilateralAtWorkingRes(
            refPix: IntArray,
            mSmall: FloatArray,
            refW: Int,
            refH: Int
        ): FloatArray {
            val mRefined = FloatArray(refW * refH)
            val radius = 4
            val spatialLut = FloatArray((radius * 2 + 1) * (radius * 2 + 1))
            var sIdx = 0
            for (dy in -radius..radius) {
                for (dx in -radius..radius) {
                    spatialLut[sIdx++] = 1f / (1f + (dx * dx + dy * dy) / 7.5f)
                }
            }

            for (y in 0 until refH) {
                val rowOff = y * refW
                for (x in 0 until refW) {
                    val i = rowOff + x
                    val cVal = mSmall[i]
                    if (cVal <= 0.02f || cVal >= 0.98f) {
                        val leftDiff = if (x > 2) abs(mSmall[i - 3] - cVal) else 0f
                        val rightDiff = if (x + 3 < refW) abs(mSmall[i + 3] - cVal) else 0f
                        val upDiff = if (y > 2) abs(mSmall[i - 3 * refW] - cVal) else 0f
                        val dnDiff = if (y + 3 < refH) abs(mSmall[i + 3 * refW] - cVal) else 0f
                        if (leftDiff < 0.04f && rightDiff < 0.04f && upDiff < 0.04f && dnDiff < 0.04f) {
                            mRefined[i] = cVal
                            continue
                        }
                    }

                    val centerC = refPix[i]
                    val cr = (centerC shr 16) and 0xFF
                    val cg = (centerC shr 8) and 0xFF
                    val cb = centerC and 0xFF

                    var sumM = 0f
                    var sumW = 0f
                    var kIdx = 0
                    for (dy in -radius..radius) {
                        val ny = (y + dy).coerceIn(0, refH - 1)
                        val nRow = ny * refW
                        for (dx in -radius..radius) {
                            val nx = (x + dx).coerceIn(0, refW - 1)
                            val ni = nRow + nx
                            val nc = refPix[ni]
                            val dr = ((nc shr 16) and 0xFF) - cr
                            val dg = ((nc shr 8) and 0xFF) - cg
                            val db = (nc and 0xFF) - cb
                            val colorDiff2 = (dr * dr + dg * dg + db * db).toFloat()
                            val weight = spatialLut[kIdx++] / (1f + colorDiff2 / 1800f)
                            sumM += mSmall[ni] * weight
                            sumW += weight
                        }
                    }
                    val blurredVal = if (sumW > 0f) (sumM / sumW) else cVal
                    val snapped = smoothstep(0.16f, 0.84f, blurredVal)
                    mRefined[i] = (snapped * 0.72f + blurredVal * 0.28f).coerceIn(0f, 1f)
                }
            }
            return mRefined
        }

        fun buildColorMatrixForFilter(preset: FilterPreset): ColorMatrix? = when (preset) {
            FilterPreset.NONE,
            FilterPreset.AGSL_HALATION,
            FilterPreset.AGSL_TILT_SHIFT,
            FilterPreset.AGSL_CHROMATIC,
            FilterPreset.CUSTOM_LUT -> null
            FilterPreset.AI_VIVID -> ColorMatrix().apply {
                setSaturation(1.32f)
                postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.08f, 0f, 0f, 0f, 6f,
                            0f, 1.08f, 0f, 0f, 6f,
                            0f, 0f, 1.10f, 0f, 6f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            FilterPreset.CINEMATIC -> ColorMatrix(
                floatArrayOf(
                    1.14f, -0.05f, -0.05f, 0f, 4f,
                    -0.02f, 1.04f, 0.04f, 0f, 2f,
                    -0.06f, 0.06f, 1.16f, 0f, 10f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            FilterPreset.LEICA_MONO -> ColorMatrix().apply {
                setSaturation(0f)
                postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1.25f, 0f, 0f, 0f, -24f,
                            0f, 1.25f, 0f, 0f, -24f,
                            0f, 0f, 1.25f, 0f, -24f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            FilterPreset.WARM_FILM -> ColorMatrix(
                floatArrayOf(
                    1.12f, 0.04f, 0f, 0f, 12f,
                    0.02f, 1.04f, 0f, 0f, 6f,
                    0f, 0f, 0.86f, 0f, -6f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            FilterPreset.CYBER_NEON -> ColorMatrix(
                floatArrayOf(
                    1.18f, 0f, 0.14f, 0f, 8f,
                    0f, 0.96f, 0.16f, 0f, 4f,
                    0.12f, 0.08f, 1.28f, 0f, 14f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        }

        fun computeColorPaletteSummary(bitmap: Bitmap): String {
            val scaled = Bitmap.createScaledBitmap(bitmap, 32, 32, true)
            val pixels = IntArray(32 * 32)
            scaled.getPixels(pixels, 0, 32, 0, 0, 32, 32)
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            for (c in pixels) {
                sumR += Color.red(c)
                sumG += Color.green(c)
                sumB += Color.blue(c)
            }
            val n = pixels.size
            val r = (sumR / n).toInt()
            val g = (sumG / n).toInt()
            val b = (sumB / n).toInt()
            val brightness = (r * 0.299 + g * 0.587 + b * 0.114) / 255.0
            val tone = when {
                brightness < 0.28 -> "Moody / Low-Key"
                brightness > 0.72 -> "Bright / High-Key"
                else -> "Balanced Exposure"
            }
            val warmth = when {
                r - b > 22 -> "Warm Golden Tone"
                b - r > 22 -> "Cool Blue Tone"
                else -> "Neutral Color Balance"
            }
            return "$tone, $warmth"
        }

        /**
         * Mosaic-pixelates rectangular bounding boxes `[left, top, right, bottom]` inside [pix].
         */
        internal fun pixelateBoxesPixels(
            pix: IntArray,
            w: Int,
            h: Int,
            boxes: List<IntArray>,
            blockDivisor: Int = 14
        ): IntArray {
            if (pix.isEmpty() || boxes.isEmpty() || w <= 0 || h <= 0) return pix.copyOf()
            val out = pix.copyOf()
            for (box in boxes) {
                if (box.size < 4) continue
                val l = box[0].coerceIn(0, w - 1)
                val t = box[1].coerceIn(0, h - 1)
                val r = box[2].coerceIn(l + 1, w)
                val b = box[3].coerceIn(t + 1, h)
                val bw = max(6, (min(r - l, b - t) / blockDivisor).coerceIn(6, 28))
                var by = t
                while (by < b) {
                    val yEnd = min(b, by + bw)
                    var bx = l
                    while (bx < r) {
                        val xEnd = min(r, bx + bw)
                        var sumR = 0; var sumG = 0; var sumB = 0; var cnt = 0
                        for (yy in by until yEnd) {
                            val row = yy * w
                            for (xx in bx until xEnd) {
                                val c = out[row + xx]
                                sumR += (c ushr 16) and 0xFF
                                sumG += (c ushr 8) and 0xFF
                                sumB += c and 0xFF
                                cnt++
                            }
                        }
                        if (cnt > 0) {
                            val avgColor = (0xFF shl 24) or
                                ((sumR / cnt) shl 16) or
                                ((sumG / cnt) shl 8) or
                                (sumB / cnt)
                            for (yy in by until yEnd) {
                                val row = yy * w
                                for (xx in bx until xEnd) {
                                    out[row + xx] = avgColor
                                }
                            }
                        }
                        bx = xEnd
                    }
                    by = yEnd
                }
            }
            return out
        }

        /**
         * Renders a 3D parallax wiggle frame by translating background by `-shiftX * 0.45f`
         * and foreground subject (`mask > 0.35`) by `+shiftX`.
         */
        internal fun renderParallaxFramePixels(
            pix: IntArray,
            w: Int,
            h: Int,
            mask: FloatArray,
            shiftX: Float
        ): IntArray {
            val out = IntArray(w * h)
            val safeEdgeMargin = abs(shiftX).roundToInt().coerceAtLeast(1)
            val scaleCrop = 1f - min(0.12f, (safeEdgeMargin * 2.4f) / max(1, w))
            val bgShift = -shiftX * 0.45f
            val fgShift = shiftX * 0.85f
            val cx = w * 0.5f
            val cy = h * 0.5f

            for (y in 0 until h) {
                val sy = (cy + (y - cy) * scaleCrop).roundToInt().coerceIn(0, h - 1)
                val rowOut = y * w
                val rowSrc = sy * w
                for (x in 0 until w) {
                    val baseX = cx + (x - cx) * scaleCrop
                    val bgX = (baseX + bgShift).roundToInt().coerceIn(0, w - 1)
                    val fgCheckX = (baseX + fgShift).roundToInt().coerceIn(0, w - 1)
                    val fgCheckM = mask[rowSrc + fgCheckX].coerceIn(0f, 1f)
                    val m = fgCheckM
                    if (m <= 0.05f) {
                        out[rowOut + x] = pix[rowSrc + bgX]
                    } else if (m >= 0.95f) {
                        out[rowOut + x] = pix[rowSrc + fgCheckX]
                    } else {
                        val c0 = pix[rowSrc + bgX]
                        val c1 = pix[rowSrc + fgCheckX]
                        val r = (((c0 ushr 16) and 0xFF) * (1f - m) + ((c1 ushr 16) and 0xFF) * m).roundToInt().coerceIn(0, 255)
                        val g = (((c0 ushr 8) and 0xFF) * (1f - m) + ((c1 ushr 8) and 0xFF) * m).roundToInt().coerceIn(0, 255)
                        val b = ((c0 and 0xFF) * (1f - m) + (c1 and 0xFF) * m).roundToInt().coerceIn(0, 255)
                        out[rowOut + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            return out
        }
    }

    /**
     * One-Tap AI Privacy Blur: detects all faces + OCR text blocks (plates, badges, docs)
     * and pixelates them cleanly before saving or sharing.
     */
    suspend fun redactPrivacyFacesAndText(src: Bitmap): Bitmap = withContext(Dispatchers.Default) {
        val input = InputImage.fromBitmap(src, 0)
        val boxes = mutableListOf<IntArray>()
        runCatching {
            val faces = privacyFaceDetector.process(input).await()
            faces.forEach { f ->
                val b = f.boundingBox
                boxes.add(intArrayOf(b.left, b.top, b.right, b.bottom))
            }
        }
        runCatching {
            val visionText = textRecognizer.process(input).await()
            visionText.textBlocks.forEach { block ->
                val b = block.boundingBox ?: return@forEach
                boxes.add(intArrayOf(b.left, b.top, b.right, b.bottom))
            }
        }
        if (boxes.isEmpty()) return@withContext src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val redacted = pixelateBoxesPixels(pix, w, h, boxes)
        Bitmap.createBitmap(redacted, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Generates a looping 3D Parallax Wiggle MP4 (18 frames) separating subject mask from background.
     */
    suspend fun exportParallaxWiggleMp4(
        src: Bitmap,
        cachedMask: FloatArray? = null
    ): Uri? = withContext(Dispatchers.Default) {
        val maxDim = 960
        val scale = (maxDim.toFloat() / max(src.width, src.height).coerceAtLeast(1)).coerceAtMost(1f)
        val w = ((src.width * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(64)
        val h = ((src.height * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(64)
        val workSrc = if (src.width == w && src.height == h) src else Bitmap.createScaledBitmap(src, w, h, true)

        val mask = cachedMask?.takeIf { it.size == w * h }
            ?: extractSubjectMask(workSrc, allowFocusFallback = true)
            ?: buildRadialFocusFallbackMask(w, h, 0.5f, 0.45f)

        val srcPix = IntArray(w * h)
        workSrc.getPixels(srcPix, 0, w, 0, 0, w, h)
        if (workSrc !== src) workSrc.recycle()

        val tempOut = File(context.cacheDir, "hkmtech_parallax_${System.currentTimeMillis()}.mp4")
        val encoder = BitmapVideoEncoder(tempOut, w, h, fps = 24)
        val maxShift = (w * 0.024f).coerceIn(6f, 24f)
        val totalFrames = 24
        val ok = runCatching {
            encoder.start()
            val frameBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            for (f in 0 until totalFrames) {
                val angle = (f.toFloat() / totalFrames) * (2.0 * Math.PI)
                val shift = (kotlin.math.sin(angle) * maxShift).toFloat()
                val pix = renderParallaxFramePixels(srcPix, w, h, mask, shift)
                frameBmp.setPixels(pix, 0, w, 0, 0, w, h)
                encoder.encodeBitmap(frameBmp)
            }
            frameBmp.recycle()
            encoder.finish()
        }.getOrDefault(false)

        if (!ok || !tempOut.exists() || tempOut.length() == 0L) {
            tempOut.delete()
            return@withContext null
        }
        val uri = VideoMediaStoreUtils.saveMp4ToGallery(context, tempOut, "hkmtech_3DWIGGLE")
        tempOut.delete()
        uri
    }
}
