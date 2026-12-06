package com.hkmtech.luminaaicam

import com.hkmtech.luminaaicam.ai.ComputationalPhotoEngine
import com.hkmtech.luminaaicam.ai.CreatorProEngine
import com.hkmtech.luminaaicam.ai.FaceMorphEngine
import com.hkmtech.luminaaicam.ai.HeicPhotoEncoder
import com.hkmtech.luminaaicam.ai.PanoramaStitcher
import com.hkmtech.luminaaicam.ai.PhotoAiProcessor
import com.hkmtech.luminaaicam.ai.ShaderAndLutEngine
import com.hkmtech.luminaaicam.ai.VaultStore
import com.hkmtech.luminaaicam.ai.VideoMediaStoreUtils
import com.hkmtech.luminaaicam.model.AspectRatioMode
import com.hkmtech.luminaaicam.model.AudioInputSource
import com.hkmtech.luminaaicam.model.CameraLensCatalog
import com.hkmtech.luminaaicam.model.CameraLensFacing
import com.hkmtech.luminaaicam.model.CameraMode
import com.hkmtech.luminaaicam.model.RawCameraDescriptor
import com.hkmtech.luminaaicam.model.CameraUiState
import com.hkmtech.luminaaicam.model.ColorTuneSettings
import com.hkmtech.luminaaicam.model.CropRatioPreset
import com.hkmtech.luminaaicam.model.CutoutEffect
import com.hkmtech.luminaaicam.model.DistortQuad
import com.hkmtech.luminaaicam.model.DoubleExposureBlendMode
import com.hkmtech.luminaaicam.model.DualCamMode
import com.hkmtech.luminaaicam.model.EditorEditSnapshot
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.FlashMode
import com.hkmtech.luminaaicam.model.FlashPolicy
import com.hkmtech.luminaaicam.model.FocusExposureMath
import com.hkmtech.luminaaicam.model.GalleryFrameStyle
import com.hkmtech.luminaaicam.model.GridMode
import com.hkmtech.luminaaicam.model.HighSpeedOrientationMath
import com.hkmtech.luminaaicam.model.HorizonMath
import com.hkmtech.luminaaicam.model.IntervalometerOption
import com.hkmtech.luminaaicam.model.LongExposureDuration
import com.hkmtech.luminaaicam.model.LongExposureOutput
import com.hkmtech.luminaaicam.model.LongExposureStyle
import com.hkmtech.luminaaicam.model.PANORAMA_MAX_FRAMES
import com.hkmtech.luminaaicam.model.PhotoFormat
import com.hkmtech.luminaaicam.model.PhotoFps
import com.hkmtech.luminaaicam.model.PhotoResolution
import com.hkmtech.luminaaicam.model.ProColorProfile
import com.hkmtech.luminaaicam.model.ProSettings
import com.hkmtech.luminaaicam.model.RelightMode
import com.hkmtech.luminaaicam.model.SelectiveMaskType
import com.hkmtech.luminaaicam.model.SkyStyle
import com.hkmtech.luminaaicam.model.SlowMoFps
import com.hkmtech.luminaaicam.model.SlowMotionSpeed
import com.hkmtech.luminaaicam.model.ToneCurveChannel
import com.hkmtech.luminaaicam.model.TimelapseInterval
import com.hkmtech.luminaaicam.model.TimelapseMath
import com.hkmtech.luminaaicam.model.TimerOption
import com.hkmtech.luminaaicam.model.TranslateTargetLang
import com.hkmtech.luminaaicam.model.VideoCodec
import com.hkmtech.luminaaicam.model.VideoFps
import com.hkmtech.luminaaicam.model.VideoResolution
import com.hkmtech.luminaaicam.model.WatermarkStyle
import com.hkmtech.luminaaicam.model.WhiteBalancePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraModelsAndAiTest {

    @Test
    fun `camera ui defaults enable core ai features and 4_3 aspect`() {
        val state = CameraUiState()
        assertEquals(CameraMode.AI_AUTO, state.cameraMode)
        assertEquals(AspectRatioMode.RATIO_4_3, state.aspectRatio)
        assertEquals(TimerOption.OFF, state.timerOption)
        assertEquals(FilterPreset.NONE, state.activeFilter)
        assertEquals(TimelapseInterval.ONE_SEC, state.timelapseInterval)
        assertEquals(SlowMotionSpeed.QUARTER, state.slowMotionSpeed)
        assertEquals(LongExposureOutput.PHOTO, state.longExposureOutput)
        assertEquals(LongExposureStyle.LIGHT_TRAILS, state.longExposureStyle)
        assertEquals(LongExposureDuration.SEC_4, state.longExposureDuration)
        assertEquals(DualCamMode.DUAL_VIDEO, state.dualCamMode)
        assertEquals(PhotoFormat.JPEG, state.photoFormat)
        assertEquals(VideoCodec.H264, state.videoCodec)
        assertEquals(12, state.stopMotionFps)
        assertTrue(state.portraitBokehStrength in 0.15f..1f)
        assertTrue(state.aiSettings.sceneCoachEnabled)
        assertTrue(state.aiSettings.liveHistogramEnabled)
        assertTrue(state.aiSettings.horizonLevelEnabled)
        assertTrue(state.aiSettings.autoCaptionOnCapture)
        assertFalse(state.aiSettings.smileShutterEnabled)
        assertFalse(state.aiSettings.voiceShutterEnabled)
    }

    @Test
    fun `pro settings defaults stay in auto exposure and auto focus`() {
        val pro = ProSettings()
        assertNull(pro.manualIso)
        assertNull(pro.shutterSpeedNs)
        assertNull(pro.focusDistance)
        assertEquals(WhiteBalancePreset.AUTO, pro.whiteBalance)
        assertTrue(pro.ultraHdrEnabled)
        assertFalse(pro.focusPeakingEnabled)
        assertFalse(pro.zebraStripesEnabled)
        assertFalse(pro.rawDngEnabled)
        assertFalse(pro.aebBracketingEnabled)
    }

    @Test
    fun `all camera modes filters cutout effects and languages have non-blank labels`() {
        val requiredModes = setOf(
            CameraMode.PORTRAIT,
            CameraMode.PANORAMA,
            CameraMode.TIMELAPSE,
            CameraMode.SLOW_MOTION,
            CameraMode.LONG_EXPOSURE,
            CameraMode.DUAL_CAM,
            CameraMode.STOP_MOTION
        )
        assertTrue(CameraMode.entries.containsAll(requiredModes))
        CameraMode.entries.forEach { mode ->
            assertTrue(mode.label.isNotBlank())
            assertTrue(mode.shortTag.isNotBlank())
        }
        FilterPreset.entries.forEach { preset ->
            assertTrue(preset.label.isNotBlank())
        }
        CutoutEffect.entries.forEach { effect ->
            assertTrue(effect.label.isNotBlank())
        }
        DualCamMode.entries.forEach { dualMode ->
            assertTrue(dualMode.label.isNotBlank())
        }
        assertEquals("image/heic", PhotoFormat.HEIC.mimeType)
        assertEquals("heic", PhotoFormat.HEIC.extension)
        assertEquals("video/avc", VideoCodec.H264.mimeType)
        assertEquals("video/hevc", VideoCodec.H265.mimeType)
        TranslateTargetLang.entries.forEach { lang ->
            assertTrue(lang.label.isNotBlank())
        }
    }

    @Test
    fun `panorama stitcher aligns shifted frames compensates exposure and handles reverse sweep`() {
        val sceneW = 640
        val sceneH = 240
        val scene = IntArray(sceneW * sceneH)
        // Rich deterministic vertical+diagonal pattern so alignment locks uniquely
        for (y in 0 until sceneH) {
            for (x in 0 until sceneW) {
                val r = ((x * 5 + y * 2) % 210) + 20
                val g = (((x / 16) * 43 + y * 3) % 210) + 20
                val b = ((((x - y).let { if (it < 0) -it else it }) * 4) % 210) + 20
                val stripe = if (x % 37 < 4) 35 else 0
                scene[y * sceneW + x] = (0xFF shl 24) or
                    (((r + stripe).coerceAtMost(255)) shl 16) or
                    (g shl 8) or
                    b
            }
        }

        val frameW = 240
        val frameH = sceneH
        fun cropScene(startX: Int, gain: Float = 1f): IntArray {
            val out = IntArray(frameW * frameH)
            for (y in 0 until frameH) {
                for (x in 0 until frameW) {
                    val c = scene[y * sceneW + (startX + x)]
                    val r = (((c shr 16) and 0xFF) * gain).toInt().coerceIn(0, 255)
                    val g = (((c shr 8) and 0xFF) * gain).toInt().coerceIn(0, 255)
                    val b = ((c and 0xFF) * gain).toInt().coerceIn(0, 255)
                    out[y * frameW + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            return out
        }

        val f0 = cropScene(0, 1.0f)
        val fDup = cropScene(2, 1.0f) // tiny drift (< 4.5% width) should be deduplicated
        val f1 = cropScene(90, 1.18f) // +18% brightness shift
        val f2 = cropScene(180, 0.92f)

        val fwd = PanoramaStitcher.stitchPixelBuffers(
            targetW = frameW,
            targetH = frameH,
            rawFrames = listOf(f0, fDup, f1, f2),
            applyCylindrical = false
        )!!
        // Total scene span is ~420px wide across frames (cropped margins give > 360px wide)
        assertTrue("Expected wide stitched width >= 360, was ${fwd.first}", fwd.first >= 360)
        assertEquals(frameH, fwd.second)

        // Reverse pan direction (right-to-left) must also auto-reverse and stitch wide
        val rev = PanoramaStitcher.stitchPixelBuffers(
            targetW = frameW,
            targetH = frameH,
            rawFrames = listOf(f2, f1, f0),
            applyCylindrical = false
        )!!
        assertTrue("Expected reverse-pan stitched width >= 360, was ${rev.first}", rev.first >= 360)

        // Live preview strip must grow monotonically with each captured frame at constant height
        val strip1 = PanoramaStitcher.buildLivePreviewStripFromBuffers(frameW, frameH, listOf(f0))!!
        val strip2 = PanoramaStitcher.buildLivePreviewStripFromBuffers(frameW, frameH, listOf(f0, f1))!!
        val strip3 = PanoramaStitcher.buildLivePreviewStripFromBuffers(frameW, frameH, listOf(f0, f1, f2))!!
        assertEquals(frameW, strip1.first)
        assertEquals(frameH, strip1.second)
        assertTrue("Expected live strip2 (${strip2.first}) > strip1 (${strip1.first})", strip2.first > strip1.first)
        assertTrue("Expected live strip3 (${strip3.first}) > strip2 (${strip2.first})", strip3.first > strip2.first)
        assertEquals(frameH, strip3.second)
    }

    @Test
    fun `portrait bokeh excludes foreground red subject from leaking into blue background`() {
        val w = 120
        val h = 120
        val pix = IntArray(w * h)
        val mask = FloatArray(w * h)
        val subjectRed = (0xFF shl 24) or (255 shl 16) or (10 shl 8) or 10
        val bgBlue = (0xFF shl 24) or (10 shl 16) or (30 shl 8) or 220

        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val inside = x in 40..79 && y in 30..89
                pix[i] = if (inside) subjectRed else bgBlue
                mask[i] = if (inside) 1.0f else 0.0f
            }
        }

        val bokehBg = PhotoAiProcessor.computeBackgroundOnlyBokehBuffer(
            smallPix = pix,
            smallMask = mask,
            bw = w,
            bh = h,
            strength = 0.9f
        )

        // Check pixels immediately outside the red subject border (x = 38, y = 60): red channel must remain near bg level (10), NOT haloed
        val borderOutside = bokehBg[60 * w + 38]
        val rOut = (borderOutside shr 16) and 0xFF
        val bOut = borderOutside and 0xFF
        assertTrue("Expected zero red halo bleed outside border, got R=$rOut", rOut <= 18)
        assertTrue("Expected pure blue background retained outside border, got B=$bOut", bOut >= 200)
    }

    @Test
    fun `portrait bilateral mask refiner snaps soft edge to sharp rgb contour`() {
        val w = 40
        val h = 40
        val pix = IntArray(w * h)
        val blurryMask = FloatArray(w * h)
        val leftWhite = (0xFF shl 24) or (250 shl 16) or (250 shl 8) or 250
        val rightDark = (0xFF shl 24) or (20 shl 16) or (20 shl 8) or 20

        for (y in 0 until h) {
            for (x in 0 until w) {
                pix[y * w + x] = if (x < 20) leftWhite else rightDark
                // Coarse blurry linear ramp spanning x = 15..25
                blurryMask[y * w + x] = when {
                    x <= 15 -> 1f
                    x >= 25 -> 0f
                    else -> (25 - x) / 10f
                }
            }
        }

        val refined = PhotoAiProcessor.refineMaskBilateralAtWorkingRes(pix, blurryMask, w, h)
        // Bright left side pixel right next to contour (x = 18) should snap high toward foreground,
        // dark right side pixel right across boundary (x = 22) should drop clearly below blurry input
        assertTrue("Expected left side x=18 >= 0.85, was ${refined[20 * w + 18]}", refined[20 * w + 18] >= 0.85f)
        assertTrue("Expected right side x=22 <= 0.20, was ${refined[20 * w + 22]}", refined[20 * w + 22] <= 0.20f)
    }

    @Test
    fun `magic eraser removes interior and border objects cleanly with background texture`() {
        val w = 160
        val h = 120
        val pix = IntArray(w * h)
        // Textured green grass-like background with subtle horizontal stripes
        for (y in 0 until h) {
            for (x in 0 until w) {
                val mod = ((x * 3 + y * 5) % 24)
                val r = 35 + mod / 2
                val g = 140 + (y % 6) * 4 + mod
                val b = 45 + mod / 3
                pix[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        // Bright red object in center (x=68..92, y=48..72) AND edge-touching object (x=0..16, y=50..66)
        val redObj = (0xFF shl 24) or (245 shl 16) or (20 shl 8) or 20
        for (y in 48..72) {
            for (x in 68..92) {
                pix[y * w + x] = redObj
            }
        }
        for (y in 50..66) {
            for (x in 0..16) {
                pix[y * w + x] = redObj
            }
        }

        // Single tap stroke on center + drag stroke touching x=0 border
        val strokes = listOf(
            listOf(0.5f to 0.5f, 0.52f to 0.52f),
            listOf(0.02f to 0.48f, 0.08f to 0.48f)
        )

        val result = ComputationalPhotoEngine.inpaintPixelBuffer(
            sourcePixels = pix,
            w = w,
            h = h,
            strokes = strokes,
            brushRadiusFraction = 0.14f
        )

        val centerPix = result[60 * w + 80]
        val centerR = (centerPix shr 16) and 0xFF
        val centerG = (centerPix shr 8) and 0xFF
        assertTrue("Center red object should be replaced by green bg, got R=$centerR G=$centerG", centerG > centerR + 40)

        val borderPix = result[58 * w + 0]
        val borderR = (borderPix shr 16) and 0xFF
        val borderG = (borderPix shr 8) and 0xFF
        assertTrue("Border x=0 red object should also be replaced by green bg, got R=$borderR G=$borderG", borderG > borderR + 40)

        // Verify erased interior retains sharp background texture variation (not blurred flat)
        var minG = 255
        var maxG = 0
        for (yy in 52..68) {
            for (xx in 72..88) {
                val g = (result[yy * w + xx] shr 8) and 0xFF
                if (g < minG) minG = g
                if (g > maxG) maxG = g
            }
        }
        assertTrue("Expected crisp texture contrast >= 14 inside erased patch, got range ${maxG - minG}", maxG - minG >= 14)
    }

    @Test
    fun `creator pro defaults and color tune pixel math behave deterministically`() {
        val state = CameraUiState()
        assertTrue(state.videoStabilizationEnabled)
        assertEquals(PhotoResolution.MAX, state.photoResolution)
        assertEquals(PhotoFps.AUTO, state.photoFps)
        assertEquals(VideoResolution.FHD_1080, state.videoResolution)
        assertEquals(VideoFps.FPS_30, state.videoFps)
        PhotoResolution.entries.forEach { assertTrue(it.label.isNotBlank()) }
        PhotoFps.entries.forEach { assertTrue(it.label.isNotBlank()) }
        VideoResolution.entries.forEach { res ->
            assertTrue(res.label.isNotBlank())
            assertTrue(res.width > res.height)
        }
        VideoFps.entries.forEach { fps ->
            assertTrue(fps.label.isNotBlank())
            assertTrue(fps.fps in 24..120)
        }
        assertFalse(state.aeAfLocked)
        assertEquals(AudioInputSource.AUTO, state.audioInputSource)
        assertEquals(WatermarkStyle.OFF, state.aiSettings.watermarkStyle)
        assertEquals(CropRatioPreset.ORIGINAL, CropRatioPreset.entries.first())

        val neutral = ColorTuneSettings()
        assertTrue(neutral.isNeutral)
        assertFalse(neutral.copy(exposure = 0.4f).isNeutral)
        assertFalse(neutral.copy(saturation = 1.4f).isNeutral)

        val w = 32
        val h = 32
        val basePix = IntArray(w * h) { (0xFF shl 24) or (120 shl 16) or (80 shl 8) or 60 }

        // Neutral returns identical pixels
        val outNeutral = CreatorProEngine.computeColorTunePixels(basePix, w, h, neutral)
        assertEquals(basePix[0], outNeutral[0])

        // Positive exposure increases brightness cleanly
        val bright = CreatorProEngine.computeColorTunePixels(basePix, w, h, ColorTuneSettings(exposure = 0.6f))
        val brightR = (bright[0] shr 16) and 0xFF
        assertTrue("Expected brighter red channel > 120, was $brightR", brightR > 150)

        // Zero saturation yields monochrome grayscale (R == G == B)
        val mono = CreatorProEngine.computeColorTunePixels(basePix, w, h, ColorTuneSettings(saturation = 0f))
        val mR = (mono[0] shr 16) and 0xFF
        val mG = (mono[0] shr 8) and 0xFF
        val mB = mono[0] and 0xFF
        assertTrue("Expected monochrome R≈G≈B, got ($mR,$mG,$mB)", kotlin.math.abs(mR - mG) <= 1 && kotlin.math.abs(mG - mB) <= 1)

        // Vignette darkens corners more than center
        val vigOut = CreatorProEngine.computeColorTunePixels(basePix, w, h, ColorTuneSettings(vignette = 0.9f))
        val centerR = (vigOut[(h / 2) * w + (w / 2)] shr 16) and 0xFF
        val cornerR = (vigOut[0] shr 16) and 0xFF
        assertTrue("Expected center ($centerR) brighter than corner ($cornerR)", centerR > cornerR + 20)

        // Deterministic grain introduces controlled variation without NaNs/overflow
        val grainA = CreatorProEngine.computeColorTunePixels(basePix, w, h, ColorTuneSettings(filmGrain = 0.8f))
        val grainB = CreatorProEngine.computeColorTunePixels(basePix, w, h, ColorTuneSettings(filmGrain = 0.8f))
        assertEquals(grainA[10 * w + 7], grainB[10 * w + 7])
    }

    @Test
    fun `face morph mesh warps landmarks geometrically without seams across full canvas`() {
        val w = 64
        val h = 80
        // Neutral neutral-gray background
        val bgColor = (0xFF shl 24) or (90 shl 16) or (90 shl 8) or 90
        val pixA = IntArray(w * h) { bgColor }
        val pixB = IntArray(w * h) { bgColor }

        // Put bright red dot centered on nose landmark at (32, 32) in A, and blue dot at (32, 48) in B
        val redDot = (0xFF shl 24) or (240 shl 16) or (20 shl 8) or 20
        val blueDot = (0xFF shl 24) or (20 shl 16) or (40 shl 8) or 240
        for (dy in -3..3) {
            for (dx in -3..3) {
                pixA[(32 + dy) * w + (32 + dx)] = redDot
                pixB[(48 + dy) * w + (32 + dx)] = blueDot
            }
        }

        // 5-vertex simple star-mesh: index 0 = center nose, 1..4 = outer face diamond
        val lmAX = floatArrayOf(32f, 32f, 48f, 32f, 16f)
        val lmAY = floatArrayOf(32f, 18f, 34f, 52f, 34f)
        val lmBX = floatArrayOf(32f, 32f, 48f, 32f, 16f)
        val lmBY = floatArrayOf(48f, 24f, 42f, 62f, 42f)
        val oval = listOf(1, 2, 3, 4)
        val innerTris = intArrayOf(
            0, 1, 2,
            0, 2, 3,
            0, 3, 4,
            0, 4, 1
        )

        val mesh = FaceMorphEngine.buildFullCanvasMesh(
            width = w,
            height = h,
            lmAX = lmAX,
            lmAY = lmAY,
            lmBX = lmBX,
            lmBY = lmBY,
            ovalOrderedIndices = oval,
            baseFaceTriangles = innerTris
        )
        assertEquals(5 + 4 + 16, mesh.ax.size)
        assertTrue(mesh.triangles.all { it in 0 until mesh.ax.size })

        val pair = FaceMorphEngine.MorphPair(
            width = w,
            height = h,
            pixelsA = pixA,
            pixelsB = pixB,
            ptsAX = mesh.ax,
            ptsAY = mesh.ay,
            ptsBX = mesh.bx,
            ptsBY = mesh.by,
            triangles = mesh.triangles
        )

        val frameStart = FaceMorphEngine.renderMorphFramePixels(pair, 0f, useSmoothstep = false)
        val startNose = frameStart[32 * w + 32]
        assertTrue("t=0 should reproduce Face A red nose, got ${Integer.toHexString(startNose)}", ((startNose shr 16) and 0xFF) > 200)

        val frameMid = FaceMorphEngine.renderMorphFramePixels(pair, 0.5f, useSmoothstep = false)
        // Nose vertex interpolated smoothly to y = (32 + 48) / 2 = 40; should carry purple (high R + high B, low G)
        val midNose = frameMid[40 * w + 32]
        val midR = (midNose shr 16) and 0xFF
        val midG = (midNose shr 8) and 0xFF
        val midB = midNose and 0xFF
        assertTrue("t=0.5 midpoint nose (32,40) should blend red+blue -> purple, got ($midR,$midG,$midB)", midR > 110 && midB > 110 && midG < 60)

        val frameEnd = FaceMorphEngine.renderMorphFramePixels(pair, 1f, useSmoothstep = false)
        val endNose = frameEnd[48 * w + 32]
        assertTrue("t=1 should reproduce Face B blue nose, got ${Integer.toHexString(endNose)}", (endNose and 0xFF) > 200)
        assertTrue("All morphed pixels should remain fully opaque", frameMid.all { (it ushr 24) == 0xFF })
    }

    @Test
    fun `face morph lip cavity closure and photometric tone harmonization work accurately`() {
        val w = 64
        val h = 64
        val bgA = (0xFF shl 24) or (210 shl 16) or (170 shl 8) or 145
        val bgB = (0xFF shl 24) or (130 shl 16) or (100 shl 8) or 90
        val pixA = IntArray(w * h) { bgA }
        val pixB = IntArray(w * h) { bgB }

        // Put bright teeth/mouth interior at (32, 46) in open-smile Face A, and dark lip seam at (32, 46) in Face B
        val teethA = (0xFF shl 24) or (250 shl 16) or (245 shl 8) or 235
        val lipB = (0xFF shl 24) or (140 shl 16) or (60 shl 8) or 70
        for (dy in -3..3) {
            for (dx in -4..4) {
                pixA[(46 + dy) * w + (32 + dx)] = teethA
                pixB[(46 + dy) * w + (32 + dx)] = lipB
            }
        }

        // Vertices: 0..3 left eye ring, 4..7 right eye ring, 8..10 upper lip bottom, 11..13 lower lip top, 14..17 face oval
        val ax = floatArrayOf(
            20f, 22f, 24f, 22f,
            40f, 42f, 44f, 42f,
            24f, 32f, 40f,
            24f, 32f, 40f,
            12f, 32f, 52f, 32f
        )
        val ay = floatArrayOf(
            24f, 22f, 24f, 26f,
            24f, 22f, 24f, 26f,
            46f, 42f, 46f,
            46f, 50f, 46f,
            32f, 10f, 32f, 56f
        )
        val bx = ax.copyOf()
        val by = floatArrayOf(
            24f, 22f, 24f, 26f,
            24f, 22f, 24f, 26f,
            46f, 45.5f, 46f,
            46f, 46.5f, 46f,
            12f, 10f, 52f, 56f
        )

        val aug = FaceMorphEngine.appendEyeAndMouthCavityCenters(
            lmCount = 18,
            mappedAX = ax,
            mappedAY = ay,
            mappedBX = bx,
            mappedBY = by,
            leftEyeIndices = listOf(0, 1, 2, 3),
            rightEyeIndices = listOf(4, 5, 6, 7),
            upperLipBottomIndices = listOf(8, 9, 10),
            lowerLipTopIndices = listOf(11, 12, 13),
            baseTriangles = intArrayOf()
        )
        // 3 cavity centers appended: leftEye + rightEye + innerMouth
        assertEquals(21, aug.ax.size)
        assertTrue("Expected triangles closing eyes and mouth", aug.triangles.size >= 14 * 3)

        val statsA = FaceMorphEngine.computeFaceColorStats(pixA, w, h, ax, ay, listOf(14, 15, 16, 17))
        val statsB = FaceMorphEngine.computeFaceColorStats(pixB, w, h, bx, by, listOf(14, 15, 16, 17))
        val pair = FaceMorphEngine.MorphPair(
            width = w, height = h,
            pixelsA = pixA, pixelsB = pixB,
            ptsAX = aug.ax, ptsAY = aug.ay,
            ptsBX = aug.bx, ptsBY = aug.by,
            triangles = aug.triangles,
            statsA = statsA, statsB = statsB
        )
        val f0 = FaceMorphEngine.renderMorphFramePixels(pair, 0f, useSmoothstep = false)
        val fMid = FaceMorphEngine.renderMorphFramePixels(pair, 0.5f, useSmoothstep = false)
        val f1 = FaceMorphEngine.renderMorphFramePixels(pair, 1f, useSmoothstep = false)
        assertEquals(pixA[46 * w + 32], f0[46 * w + 32])
        assertEquals(pixB[46 * w + 32], f1[46 * w + 32])
        val midCenterR = (fMid[46 * w + 32] shr 16) and 0xFF
        assertTrue("Expected smooth harmonized mouth blend at midpoint, got R=$midCenterR", midCenterR in 130..235)

        val delTris = FaceMorphEngine.delaunayTriangulate(ax, ay, w.toFloat(), h.toFloat())
        assertTrue("Delaunay should produce valid non-empty triangulation", delTris.size >= 12)
        assertTrue(delTris.all { it in ax.indices })
    }

    @Test
    fun `slow mo high fps options include 120 to 960 and motion interpolation shifts moving blocks smoothly`() {
        val rates = SlowMoFps.entries.map { it.fps }
        assertTrue(rates.containsAll(listOf(60, 120, 240, 480, 960)))
        assertEquals(SlowMoFps.FPS_120, CameraUiState().slowMoFps)

        // Motion-compensated 2x synthesis for 480 -> 960fps slow-mo:
        // Move bright white block from x=16..31 in frame A to x=20..35 in frame B (dx = +4)
        val w = 64
        val h = 48
        val dark = (0xFF shl 24) or (20 shl 16) or (20 shl 8) or 20
        val bright = (0xFF shl 24) or (240 shl 16) or (240 shl 8) or 240
        val pixA = IntArray(w * h) { dark }
        val pixB = IntArray(w * h) { dark }
        for (y in 16 until 32) {
            for (x in 16 until 32) pixA[y * w + x] = bright
            for (x in 20 until 36) pixB[y * w + x] = bright
        }

        val mid = VideoMediaStoreUtils.motionInterpolatePixels(pixA, pixB, w, h, alpha = 0.5f)
        // At alpha=0.5 with dx=+4, interpolated block center sits around x=18..33 -> (25, 24) should be bright!
        val midSample = mid[24 * w + 25]
        val midR = (midSample shr 16) and 0xFF
        assertTrue("Expected motion-interpolated block center at x=25 to stay bright (>180), was $midR", midR > 180)
    }

    @Test
    fun `crop corner normalized rect and aspect lock compute exact pixel bounds`() {
        val box = CreatorProEngine.computeCropPixelsRect(1000, 800, 0.1f, 0.25f, 0.9f, 0.75f)
        assertEquals(100, box[0])
        assertEquals(200, box[1])
        assertEquals(800, box[2])
        assertEquals(400, box[3])

        val sqBox = CreatorProEngine.computeAspectLockedNormalizedRect(1000, 500, 1f)
        // Square crop inside 2:1 image should span [0.25..0.75] horizontally and [0..1] vertically
        assertEquals(0.25f, sqBox[0], 0.005f)
        assertEquals(0.0f, sqBox[1], 0.005f)
        assertEquals(0.75f, sqBox[2], 0.005f)
        assertEquals(1.0f, sqBox[3], 0.005f)
    }

    @Test
    fun `front camera uses hardware led when present else full screen flash when dim or forced`() {
        // Phone WITH hardware front flash LED: hardware flash used, screen flash disabled
        assertTrue(FlashPolicy.shouldUseHardwareFlash(hasHardwareFlash = true, FlashMode.ON))
        assertFalse(FlashPolicy.shouldUseScreenFlash(isFrontCamera = true, hasHardwareFlash = true, FlashMode.ON, avgLuma = 0.1f))

        // Phone WITHOUT hardware front flash LED: ON and TORCH trigger white screen flash; AUTO triggers in dim scenes
        assertTrue(FlashPolicy.shouldUseScreenFlash(isFrontCamera = true, hasHardwareFlash = false, FlashMode.ON, avgLuma = 0.8f))
        assertTrue(FlashPolicy.shouldUseScreenFlash(isFrontCamera = true, hasHardwareFlash = false, FlashMode.TORCH, avgLuma = 0.8f))
        assertTrue(FlashPolicy.shouldUseScreenFlash(isFrontCamera = true, hasHardwareFlash = false, FlashMode.AUTO, avgLuma = 0.2f))
        assertFalse(FlashPolicy.shouldUseScreenFlash(isFrontCamera = true, hasHardwareFlash = false, FlashMode.AUTO, avgLuma = 0.7f))
        assertFalse(FlashPolicy.shouldUseScreenFlash(isFrontCamera = true, hasHardwareFlash = false, FlashMode.OFF, avgLuma = 0.1f))

        // Rear camera without flash never triggers front white screen glow
        assertFalse(FlashPolicy.shouldUseScreenFlash(isFrontCamera = false, hasHardwareFlash = false, FlashMode.ON, avgLuma = 0.1f))
    }

    @Test
    fun `camera lens catalog classifies and sorts multi camera arrays accurately`() {
        val raw = listOf(
            RawCameraDescriptor("0", null, CameraLensFacing.BACK, equivalentFocalMm = 24, pixelCount = 12_582_912L, hasFlash = true),
            RawCameraDescriptor("0", "2", CameraLensFacing.BACK, equivalentFocalMm = 15, pixelCount = 8_081_920L, hasFlash = true),
            RawCameraDescriptor("0", "3", CameraLensFacing.BACK, equivalentFocalMm = 60, pixelCount = 12_533_760L, hasFlash = true),
            RawCameraDescriptor("0", "5", CameraLensFacing.BACK, equivalentFocalMm = 22, pixelCount = 2_000_000L, hasFlash = true, minFocusDistance = 12f),
            RawCameraDescriptor("1", null, CameraLensFacing.FRONT, equivalentFocalMm = 21, pixelCount = 5_038_848L, hasFlash = false),
            RawCameraDescriptor("4", null, CameraLensFacing.BACK, equivalentFocalMm = 24, pixelCount = 12_582_912L, hasFlash = true, minZoomRatio = 0.6f, maxZoomRatio = 10f, isLogicalMultiCam = true, physicalMemberCount = 3)
        )
        val lenses = CameraLensCatalog.classifyAndSort(raw)
        assertEquals(6, lenses.size)
        // Ultrawide, Main 1x, Macro, Telephoto sorted before Auto and Front
        assertEquals("0:2", lenses[0].key)
        assertEquals("0.6x", lenses[0].shortLabel)
        assertEquals("Ultrawide Lens", lenses[0].displayTitle)

        val macro = lenses.first { it.key == "0:5" }
        assertEquals("Macro", macro.shortLabel)

        val tele = lenses.first { it.key == "0:3" }
        assertEquals("2.5x", tele.shortLabel)
        assertEquals("Telephoto Lens", tele.displayTitle)

        val auto = lenses.first { it.key == "4" }
        assertEquals("Auto", auto.shortLabel)

        val front = lenses.last()
        assertEquals("1", front.key)
        assertTrue(front.isFront)
        assertEquals("Front", front.shortLabel)
    }

    @Test
    fun `focus brightness slider maps vertical drag and progress accurately across ev range`() {
        val range = -12..12
        assertEquals(0, FocusExposureMath.defaultEvIndex(range))
        assertEquals(5, FocusExposureMath.defaultEvIndex(2..8))
        assertEquals(0.5f, FocusExposureMath.evIndexToProgress(0, range), 0.001f)
        assertEquals(1.0f, FocusExposureMath.evIndexToProgress(12, range), 0.001f)
        assertEquals(0.0f, FocusExposureMath.evIndexToProgress(-12, range), 0.001f)

        assertEquals(0, FocusExposureMath.progressToEvIndex(0.5f, range))
        assertEquals(12, FocusExposureMath.progressToEvIndex(1.0f, range))
        assertEquals(-12, FocusExposureMath.progressToEvIndex(0.0f, range))

        // Dragging finger up half the slider track from center EV=0 should increase to +12? No: half track = +12 steps (+12)
        val draggedUp = FocusExposureMath.computeEvIndexForDrag(startIndex = 0, dragUpPx = 100f, trackSpanPx = 400f, range = range)
        assertEquals(6, draggedUp)

        // Dragging finger down should decrease EV and clamp cleanly at min/max
        val draggedDown = FocusExposureMath.computeEvIndexForDrag(startIndex = -8, dragUpPx = -200f, trackSpanPx = 400f, range = range)
        assertEquals(-12, draggedDown)
    }

    @Test
    fun `horizon math stays level across portrait landscape upside down and flat postures`() {
        // 1. Portrait upright level (x=0, y=9.81, z=0) -> 0 deg, level=true
        val portraitLevel = HorizonMath.computeReading(0f, 9.81f, 0f, 0f, 0f, false, smoothingAlpha = 1f)
        assertTrue(portraitLevel.isLevel)
        assertEquals(0f, portraitLevel.cardinalDeg, 0.01f)
        assertEquals(0f, portraitLevel.canvasHorizonDeg, 0.01f)

        // 2. Landscape rotated 90 deg (x=9.81, y=0, z=0) -> snaps cardinal to +90, level=true, tilt=0
        val landscapeLeft = HorizonMath.computeReading(9.81f, 0f, 0f, portraitLevel.canvasHorizonDeg, portraitLevel.cardinalDeg, false, smoothingAlpha = 1f)
        assertTrue(landscapeLeft.isLevel)
        assertEquals(90f, landscapeLeft.cardinalDeg, 0.01f)
        assertEquals(90f, landscapeLeft.canvasHorizonDeg, 0.01f)
        assertEquals(0f, landscapeLeft.tiltFromLevelDeg, 0.01f)

        // 3. Opposite Landscape rotated -90 deg (x=-9.81, y=0, z=0) -> snaps cardinal to -90, level=true
        val landscapeRight = HorizonMath.computeReading(-9.81f, 0f, 0f, 0f, 0f, false, smoothingAlpha = 1f)
        assertTrue(landscapeRight.isLevel)
        assertEquals(-90f, landscapeRight.cardinalDeg, 0.01f)
        assertEquals(-90f, landscapeRight.canvasHorizonDeg, 0.01f)

        // 4. Upside down wrap-around across 180 <-> -179 deg moves by +3 deg smoothly, not 357 deg
        val upsideA = HorizonMath.computeReading(0.3f, -9.8f, 0f, 175f, 180f, false, smoothingAlpha = 1f)
        val upsideB = HorizonMath.computeReading(-0.3f, -9.8f, 0f, upsideA.canvasHorizonDeg, upsideA.cardinalDeg, false, smoothingAlpha = 1f)
        assertTrue("Expected smooth unwrapped step across 180°, was ${upsideB.canvasHorizonDeg} vs ${upsideA.canvasHorizonDeg}",
            kotlin.math.abs(upsideB.canvasHorizonDeg - upsideA.canvasHorizonDeg) < 10f
        )

        // 5. Flat overhead posture (x=0.05, y=0.05, z=9.81) -> enters 2D flat bubble mode and is level
        val flatLevel = HorizonMath.computeReading(0.05f, 0.05f, 9.81f, 0f, 0f, false, smoothingAlpha = 1f)
        assertTrue(flatLevel.isFlatMode)
        assertTrue(flatLevel.isLevel)
    }

    @Test
    fun `agsl shader sources avoid invalid half literal suffixes`() {
        val invalidHalfLiteral = Regex("[0-9]h\\b")
        ShaderAndLutEngine.allAgslShaderSources().forEach { src ->
            assertFalse(
                "AGSL shader contains unsupported numeric 'h' suffix: $src",
                invalidHalfLiteral.containsMatchIn(src)
            )
        }
    }

    @Test
    fun `high speed slow mo computes upright preview crop scale and recorder orientation hint`() {
        // 1920x1080 landscape sensor buffer displayed in 1080x1440 (4:3) TextureView with sensor=90
        val (sx, sy) = HighSpeedOrientationMath.computePreviewCenterCropScale(
            viewWidth = 1080,
            viewHeight = 1440,
            bufferW = 1920,
            bufferH = 1080,
            sensorOrientation = 90
        )
        assertEquals(1f, sx, 0.01f)
        assertEquals(1.333f, sy, 0.01f)

        // Back sensor 90°: portrait=90, landscape top-left (+90)=0, landscape top-right (-90)=180, upsideDown=270
        assertEquals(90, HighSpeedOrientationMath.computeRecorderOrientationHint(90, isFrontCamera = false, deviceCardinalDeg = 0))
        assertEquals(0, HighSpeedOrientationMath.computeRecorderOrientationHint(90, isFrontCamera = false, deviceCardinalDeg = 90))
        assertEquals(180, HighSpeedOrientationMath.computeRecorderOrientationHint(90, isFrontCamera = false, deviceCardinalDeg = -90))
        assertEquals(270, HighSpeedOrientationMath.computeRecorderOrientationHint(90, isFrontCamera = false, deviceCardinalDeg = 180))

        // Front sensor 270°: portrait=270, landscape top-left (+90)=0, landscape top-right (-90)=180
        assertEquals(270, HighSpeedOrientationMath.computeRecorderOrientationHint(270, isFrontCamera = true, deviceCardinalDeg = 0))
        assertEquals(0, HighSpeedOrientationMath.computeRecorderOrientationHint(270, isFrontCamera = true, deviceCardinalDeg = 90))
        assertEquals(180, HighSpeedOrientationMath.computeRecorderOrientationHint(270, isFrontCamera = true, deviceCardinalDeg = -90))
    }

    @Test
    fun `crop geometry supports 90 degree rotation flip h v and angle by angle roll and hv perspective`() {
        // 4x2 asymmetric test pattern
        val p00 = 0xFFFF0101.toInt() // Top-Left: red
        val p30 = 0xFF01FF01.toInt() // Top-Right: green
        val p01 = 0xFF0101FF.toInt() // Bottom-Left: blue
        val p31 = 0xFFFFFF01.toInt() // Bottom-Right: yellow
        val mid = 0xFF808080.toInt()
        val rect4x2 = intArrayOf(
            p00, mid, mid, p30,
            p01, mid, mid, p31
        )

        // 1. 90° CW rotation swaps 4x2 -> 2x4 and rotates corners clockwise
        val rot90 = CreatorProEngine.transformGeometryPixels(rect4x2, 4, 2, rotate90Steps = 1)
        assertEquals(2, rot90.width)
        assertEquals(4, rot90.height)
        assertEquals(p01, rot90.pixels[0 * 2 + 0]) // Top-Left is old Bottom-Left
        assertEquals(p00, rot90.pixels[0 * 2 + 1]) // Top-Right is old Top-Left
        assertEquals(p31, rot90.pixels[3 * 2 + 0]) // Bottom-Left is old Bottom-Right
        assertEquals(p30, rot90.pixels[3 * 2 + 1]) // Bottom-Right is old Top-Right

        // 2. Flip Horizontal swaps left & right columns
        val flipH = CreatorProEngine.transformGeometryPixels(rect4x2, 4, 2, flipHorizontal = true)
        assertEquals(4, flipH.width)
        assertEquals(2, flipH.height)
        assertEquals(p30, flipH.pixels[0])
        assertEquals(p00, flipH.pixels[3])
        assertEquals(p31, flipH.pixels[4])
        assertEquals(p01, flipH.pixels[7])

        // 3. Flip Vertical swaps top & bottom rows
        val flipV = CreatorProEngine.transformGeometryPixels(rect4x2, 4, 2, flipVertical = true)
        assertEquals(p01, flipV.pixels[0])
        assertEquals(p31, flipV.pixels[3])
        assertEquals(p00, flipV.pixels[4])
        assertEquals(p30, flipV.pixels[7])

        // 4. Continuous angle-by-angle Z-roll and H/V 3D perspective on a 32x32 smooth gradient grid
        val w = 32
        val h = 32
        val grad = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val r = (40 + (x * 180) / (w - 1)).coerceIn(0, 255)
                val g = (40 + (y * 180) / (h - 1)).coerceIn(0, 255)
                grad[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or 100
            }
        }

        val zRotated = CreatorProEngine.transformGeometryPixels(grad, w, h, angleDeg = 18f)
        assertEquals(w, zRotated.width)
        assertEquals(h, zRotated.height)
        for (px in zRotated.pixels) {
            assertEquals(0xFF, (px ushr 24) and 0xFF)
            assertTrue("Expected non-black inscribed pixel", ((px ushr 16) and 0xFF) >= 40)
        }
        assertTrue("Expected top-right pixel to change after 18° roll", zRotated.pixels[w - 1] != grad[w - 1])

        val horizTilt = CreatorProEngine.transformGeometryPixels(grad, w, h, tiltHorizontalDeg = 22f)
        val vertTilt = CreatorProEngine.transformGeometryPixels(grad, w, h, tiltVerticalDeg = -22f)
        for (px in horizTilt.pixels) {
            assertEquals(0xFF, (px ushr 24) and 0xFF)
            assertTrue(((px ushr 16) and 0xFF) >= 40)
        }
        for (px in vertTilt.pixels) {
            assertEquals(0xFF, (px ushr 24) and 0xFF)
            assertTrue(((px ushr 8) and 0xFF) >= 40)
        }
        assertTrue("Expected horizontal tilt to warp corner geometry", horizTilt.pixels[2] != grad[2])
        assertTrue("Expected vertical tilt to warp corner geometry", vertTilt.pixels[2 * w] != grad[2 * w])

        // 5. Undo snapshot captures all crop geometry fields & DistortQuad warps 4 corners accurately
        val snapA = EditorEditSnapshot(rotate90Steps = 1, flipHorizontal = true, tiltHorizontalDeg = 12f)
        val snapB = EditorEditSnapshot(rotate90Steps = 1, flipHorizontal = true, tiltHorizontalDeg = 12f, tiltVerticalDeg = -5f)
        assertFalse(snapA == snapB)

        assertEquals(null, CropRatioPreset.FREE.ratio)
        assertTrue(DistortQuad().isIdentity)
        val distortedQuad = DistortQuad(tlX = 0.25f, tlY = 0.25f, trX = 0.85f, trY = 0.1f)
        assertFalse(distortedQuad.isIdentity)
        assertFalse(EditorEditSnapshot() == EditorEditSnapshot(distortQuad = distortedQuad))
        val distortOut = CreatorProEngine.transformGeometryPixels(grad, w, h, distortQuad = distortedQuad)
        assertEquals(w, distortOut.width)
        assertEquals(h, distortOut.height)
        assertEquals(0, (distortOut.pixels[0] ushr 24) and 0xFF) // Top-Left pulled inward -> (0,0) outside quad is transparent
        assertEquals(0xFF, (distortOut.pixels[(h / 2) * w + (w / 2)] ushr 24) and 0xFF) // Center remains opaque
        assertTrue("Expected distorted interior pixel to remap source color", distortOut.pixels[10 * w + 10] != grad[10 * w + 10])
    }

    @Test
    fun `extended adjust pipeline processes brightness lightness range curve hsl posterize tint fade sharpness clarity denoise and dispersion`() {
        val w = 24
        val h = 24
        // Mixed dark (25), mid (128), bright (220), muted green (110,130,115), and pure red edge stripe
        val img = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val base = when {
                    x < 6 -> (0xFF shl 24) or (25 shl 16) or (25 shl 8) or 25
                    x < 12 -> (0xFF shl 24) or (220 shl 16) or (220 shl 8) or 220
                    x < 18 -> (0xFF shl 24) or (110 shl 16) or (135 shl 8) or 115
                    else -> (0xFF shl 24) or (220 shl 16) or (40 shl 8) or 40
                }
                img[y * w + x] = base
            }
        }

        // Brightness & Lightness raise midtones while DarkRange/LightRange target darks/brights selectively
        val brightOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(brightness = 0.5f))
        assertTrue(((brightOut[0] shr 16) and 0xFF) > 50)
        val lightOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(lightness = 0.5f))
        assertTrue(((lightOut[0] shr 16) and 0xFF) > 80)
        val darkBoost = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(darkRange = 0.8f))
        val darkDelta = ((darkBoost[0] shr 16) and 0xFF) - 25
        val lightOnDarkDelta = ((darkBoost[8] shr 16) and 0xFF) - 220
        assertTrue("Expected Dark Range to affect dark pixels ($darkDelta) far more than bright ($lightOnDarkDelta)", darkDelta > 20 && darkDelta > lightOnDarkDelta + 15)

        val lightCut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(lightRange = -0.8f))
        assertTrue(((lightCut[8] shr 16) and 0xFF) < 200)

        // Vibrance boosts muted pixel chroma
        val mutedOrig = img[14]
        val vibOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(vibrance = 0.9f))
        val origSpread = ((mutedOrig shr 8) and 0xFF) - ((mutedOrig shr 16) and 0xFF)
        val vibSpread = ((vibOut[14] shr 8) and 0xFF) - ((vibOut[14] shr 16) and 0xFF)
        assertTrue("Expected Vibrance to widen muted green chroma ($vibSpread > $origSpread)", vibSpread > origSpread)

        // Tone curve LUT + pipeline (White, Red, Green, Blue channels)
        val lut = CreatorProEngine.buildToneCurveLut(shadows = -0.5f, midtones = 0.5f, highlights = 0.4f)
        assertTrue(lut[128] > 140f)
        assertTrue(lut[64] < 64f)

        val redBoostCurve = listOf(0f, 0.25f, 0.85f, 0.90f, 1f)
        val blueCutCurve = listOf(0f, 0.10f, 0.15f, 0.50f, 1f)
        val rgbCurveTune = ColorTuneSettings()
            .withCurvePoints(ToneCurveChannel.RED, redBoostCurve)
            .withCurvePoints(ToneCurveChannel.BLUE, blueCutCurve)
        assertTrue(rgbCurveTune.hasCurve)
        assertTrue(rgbCurveTune.isChannelCurveModified(ToneCurveChannel.RED))
        assertTrue(rgbCurveTune.isChannelCurveModified(ToneCurveChannel.BLUE))
        assertFalse(rgbCurveTune.isChannelCurveModified(ToneCurveChannel.GREEN))
        val neutralGray = IntArray(w * h) { (0xFF shl 24) or (128 shl 16) or (128 shl 8) or 128 }
        val rgbCurveOut = CreatorProEngine.computeColorTunePixels(neutralGray, w, h, rgbCurveTune)
        val cr = (rgbCurveOut[0] shr 16) and 0xFF
        val cg = (rgbCurveOut[0] shr 8) and 0xFF
        val cb = rgbCurveOut[0] and 0xFF
        assertTrue("Expected Red curve boost ($cr) > Green ($cg) > Blue curve cut ($cb)", cr > cg + 60 && cg > cb + 60)

        // Tint shifts green vs magenta
        val magentaTint = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(tint = 0.8f))
        assertTrue(((magentaTint[14] shr 8) and 0xFF) < 135)

        // Fade lifts blacks
        val fadeOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(fade = 0.9f))
        assertTrue("Expected Fade to lift black level > 50, got ${(fadeOut[0] shr 16) and 0xFF}", ((fadeOut[0] shr 16) and 0xFF) >= 50)

        // Posterize reduces unique intensity values sharply
        val posterOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(posterize = 1f))
        assertFalse(ColorTuneSettings() == ColorTuneSettings(posterize = 1f))
        val pDark = (posterOut[0] shr 16) and 0xFF
        assertTrue("Expected binary quantized posterize channel 0 or 255, was $pDark", pDark == 0 || pDark == 255)

        // HSL reduces Red band saturation (band 0) to gray on pure red pixel x=20
        val desatRed = List(8) { idx -> if (idx == 0) -1f else 0f }
        val hslOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(hslSatShifts = desatRed))
        val redPx = hslOut[20]
        assertTrue(
            "Expected HSL Red desaturation to equalize R/G/B on red pixel, got R=${(redPx shr 16) and 0xFF} G=${(redPx shr 8) and 0xFF}",
            kotlin.math.abs(((redPx shr 16) and 0xFF) - ((redPx shr 8) and 0xFF)) <= 4
        )

        // Sharpness & Clarity boost edge transition at x=6 (dark -> bright border)
        val sharpOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(sharpness = 0.8f))
        assertTrue(((sharpOut[12 * w + 6] shr 16) and 0xFF) > 220)
        val clarityOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(clarity = 0.8f))
        assertFalse(ColorTuneSettings(clarity = 0.8f).isNeutral)
        assertTrue(clarityOut.size == img.size)

        // De-noise smooths realistic sensor noise inside flat region while keeping size & edges
        val noisy = img.copyOf()
        noisy[3 * w + 3] = (0xFF shl 24) or (50 shl 16) or (50 shl 8) or 50 // +25 noise over 25 background
        val denoised = CreatorProEngine.computeColorTunePixels(noisy, w, h, ColorTuneSettings(denoise = 0.9f))
        val denoisedR = (denoised[3 * w + 3] shr 16) and 0xFF
        assertTrue("Expected denoise to reduce noise toward 25 (< 42), got $denoisedR", denoisedR < 42)

        // Dispersion shifts RGB fringe channels near outer edge and responds to intensity, hue, and size
        val dispA = CreatorProEngine.computeColorTunePixels(
            img, w, h,
            ColorTuneSettings(dispersionIntensity = 1f, dispersionHue = 0f, dispersionSize = 1f)
        )
        val dispB = CreatorProEngine.computeColorTunePixels(
            img, w, h,
            ColorTuneSettings(dispersionIntensity = 1f, dispersionHue = 0.65f, dispersionSize = 1f)
        )
        val edgeIdx = 1 * w + 17 // right next to red boundary near top-right
        assertTrue(
            "Expected dispersion hue to shift prism channel distribution",
            dispA[edgeIdx] != dispB[edgeIdx] || dispA[1 * w + 6] != dispB[1 * w + 6]
        )
    }

    @Test
    fun `split tone mask halation bloom glitch double exposure histogram and sky replacement work accurately`() {
        val w = 32
        val h = 32
        val img = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                img[y * w + x] = when {
                    y < 14 -> (0xFF shl 24) or (155 shl 16) or (195 shl 8) or 235 // Upper sky band
                    y < 22 -> (0xFF shl 24) or (245 shl 16) or (245 shl 8) or 245 // Bright highlight stripe
                    else -> (0xFF shl 24) or (45 shl 16) or (55 shl 8) or 45      // Dark ground foreground
                }
            }
        }

        // 1. Split Toning pushes shadow pixels toward cool cyan (200°) & highlights toward warm gold (38°)
        val splitTune = ColorTuneSettings(splitShadowHue = 210f, splitShadowSat = 0.9f, splitHighHue = 35f, splitHighSat = 0.9f)
        assertTrue(splitTune.hasSplitTone)
        val splitOut = CreatorProEngine.computeColorTunePixels(img, w, h, splitTune)
        val darkPx = splitOut[28 * w + 16]
        assertTrue("Expected shadow blue > shadow red after 210° split tint", (darkPx and 0xFF) > ((darkPx shr 16) and 0xFF))

        // 2. Selective Radial Mask boosts center exposure while leaving corner unchanged
        val radialTune = ColorTuneSettings(
            maskType = SelectiveMaskType.RADIAL,
            maskCenterX = 0.5f,
            maskCenterY = 0.5f,
            maskRadiusX = 0.25f,
            maskRadiusY = 0.25f,
            maskFeather = 0.2f,
            maskExposure = 0.8f
        )
        assertTrue(radialTune.hasMask)
        assertEquals(1f, CreatorProEngine.computeMaskWeight(16, 16, w, h, radialTune), 0.05f)
        assertEquals(0f, CreatorProEngine.computeMaskWeight(0, 0, w, h, radialTune), 0.05f)
        val maskOut = CreatorProEngine.computeColorTunePixels(img, w, h, radialTune)
        assertEquals(img[0], maskOut[0]) // Corner unaffected

        // 3. Halation & Bloom scatter red-orange & bright glow beside high-luma stripe
        val halOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(halation = 0.95f))
        val justBelowHi = halOut[22 * w + 16]
        assertTrue("Expected halation red scatter on dark row next to highlight", ((justBelowHi shr 16) and 0xFF) > 55)
        val bloomOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(bloom = 0.9f))
        assertTrue(((bloomOut[22 * w + 16] shr 8) and 0xFF) > 65)

        // 4. Chromatic Glitch & Double Exposure Blend
        val glitchOut = CreatorProEngine.computeColorTunePixels(img, w, h, ColorTuneSettings(glitchAmount = 0.85f))
        assertEquals(img.size, glitchOut.size)
        val over = IntArray(w * h) { (0xFF shl 24) or (200 shl 16) or (80 shl 8) or 80 }
        val screenOut = CreatorProEngine.applyDoubleExposurePixels(img, over, w, h, DoubleExposureBlendMode.SCREEN, 1f)
        assertTrue(((screenOut[28 * w + 16] shr 16) and 0xFF) > 190)
        val multOut = CreatorProEngine.applyDoubleExposurePixels(img, over, w, h, DoubleExposureBlendMode.MULTIPLY, 1f)
        assertTrue(((multOut[16 * w + 16] shr 8) and 0xFF) < 120)

        // 5. RGB Histogram returns 4 channels (White, R, G, B)
        val hist = CreatorProEngine.computeRgbHistogramPixels(img, bins = 48)
        assertEquals(4, hist.size)
        hist.forEach { ch -> assertEquals(48, ch.size) }

        // 6. AI Sky Replacement replaces top sky band with warm sunset & relights ground softly
        val skyOut = CreatorProEngine.applySkyReplacementPixels(img, w, h, SkyStyle.GOLDEN_SUNSET, relightStrength = 0.7f)
        val topSky = skyOut[2 * w + 24]
        assertTrue("Expected golden sunset sky red > blue", ((topSky shr 16) and 0xFF) > (topSky and 0xFF))
        val ground = skyOut[30 * w + 16]
        assertTrue("Expected warm foreground relight", ((ground shr 16) and 0xFF) > 45)

        // 7. New camera/editor enums & history snapshot label integrity
        assertTrue(GridMode.FIBONACCI_SPIRAL.label.isNotBlank())
        assertTrue(GridMode.GOLDEN_TRIANGLE.label.isNotBlank())
        assertTrue(IntervalometerOption.SEC_3.seconds == 3)
        val snap = EditorEditSnapshot(label = "Sky: Sunset Sky", skyStyle = SkyStyle.GOLDEN_SUNSET)
        assertEquals("Sky: Sunset Sky", snap.label)
    }

    @Test
    fun `macro focus stack, color match, wide lens fix, 3D relight, skin retouch, cube LUT and vault math work`() {
        val w = 32
        val h = 32

        // 1. Macro Focus Stack picks sharp left region from frame A and sharp right region from frame B
        val flatGray = (0xFF shl 24) or (120 shl 16) or (120 shl 8) or 120
        val frameNear = IntArray(w * h) { idx ->
            val x = idx % w; val y = idx / w
            if (x < w / 2) {
                val c = if (((x + y) and 1) == 0) 220 else 30
                (0xFF shl 24) or (c shl 16) or (c shl 8) or c
            } else flatGray
        }
        val frameFar = IntArray(w * h) { idx ->
            val x = idx % w; val y = idx / w
            if (x >= w / 2) {
                val c = if (((x + y) and 1) == 0) 210 else 40
                (0xFF shl 24) or (c shl 16) or (c shl 8) or c
            } else flatGray
        }
        val stacked = ComputationalPhotoEngine.mergeFocusStackPixels(listOf(frameNear, frameFar), w, h)
        val leftWhite = (stacked[6 * w + 6] shr 16) and 0xFF
        val leftBlack = (stacked[6 * w + 7] shr 16) and 0xFF
        val rightWhite = (stacked[6 * w + 22] shr 16) and 0xFF
        val rightBlack = (stacked[6 * w + 23] shr 16) and 0xFF
        assertTrue("Expected sharp left checkerboard in merged stack", kotlin.math.abs(leftWhite - leftBlack) > 80)
        assertTrue("Expected sharp right checkerboard in merged stack", kotlin.math.abs(rightWhite - rightBlack) > 80)

        // 2. AI Color Match shifts mid-gray toward bright warm reference look
        val midSrc = IntArray(w * h) { (0xFF shl 24) or (110 shl 16) or (110 shl 8) or 110 }
        val warmRef = IntArray(w * h) { idx ->
            val t = idx % w
            val r = 180 + t
            val b = 50 + (t / 3)
            (0xFF shl 24) or (r shl 16) or (135 shl 8) or b
        }
        val matched = CreatorProEngine.applyColorMatchPixels(midSrc, w, h, warmRef, w, h, 1f)
        val matchedR = (matched[0] shr 16) and 0xFF
        val matchedB = matched[0] and 0xFF
        assertTrue("Expected matched red > blue after warm look transfer, got $matchedR vs $matchedB", matchedR > matchedB + 50)

        // 3. Wide-Angle Corner Falloff Fix brightens corners more than center
        val uniformDark = IntArray(w * h) { (0xFF shl 24) or (100 shl 16) or (100 shl 8) or 100 }
        val lensOut = CreatorProEngine.applyWideLensCorrectionPixels(uniformDark, w, h, dewarp = 0.5f, falloffFix = 0.9f)
        val cornerVal = (lensOut[0] shr 16) and 0xFF
        val centerVal = (lensOut[(h / 2) * w + (w / 2)] shr 16) and 0xFF
        assertTrue("Expected corner ($cornerVal) lifted more than center ($centerVal)", cornerVal > centerVal + 20)

        // 4. 3D Portrait Relight Studio (KEY / RIM / NEON_SPLIT)
        val mask = FloatArray(w * h) { idx ->
            val dx = ((idx % w) - 16f) / 8f
            val dy = ((idx / w) - 16f) / 8f
            if (dx * dx + dy * dy <= 1f) 1f else 0f
        }
        val relitKey = CreatorProEngine.applyPortraitRelightPixels(
            uniformDark, w, h, mask, RelightMode.KEY, lightX = 0.25f, lightY = 0.25f, strength = 0.9f
        )
        assertTrue("Expected Key relight on subject > original 100", ((relitKey[16 * w + 16] shr 16) and 0xFF) > 105)
        val relitRim = CreatorProEngine.applyPortraitRelightPixels(
            uniformDark, w, h, mask, RelightMode.RIM, lightX = 0.1f, lightY = 0.5f, strength = 0.9f
        )
        val rimEdge = (relitRim[16 * w + 8] shr 16) and 0xFF
        assertTrue("Expected bright rim silhouette glow at x=8, got $rimEdge", rimEdge > 140)
        val relitNeon = CreatorProEngine.applyPortraitRelightPixels(
            uniformDark, w, h, mask, RelightMode.NEON_SPLIT, lightX = 0.5f, lightY = 0.5f, strength = 0.9f
        )
        val leftNeonB = relitNeon[16 * w + 9] and 0xFF
        val rightNeonR = (relitNeon[16 * w + 23] shr 16) and 0xFF
        assertTrue("Expected cyan blue on left and magenta red on right", leftNeonB > 120 && rightNeonR > 120)

        // 5. Portrait Skin Retouch smooths skin blemish noise
        val skinNoisy = IntArray(w * h) { idx ->
            val n = if (((idx % w) xor (idx / w)) and 1 == 0) 18 else -18
            val r = (205 + n).coerceIn(0, 255)
            val g = (158 + n).coerceIn(0, 255)
            val b = (130 + n).coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val retouched = ComputationalPhotoEngine.applySkinRetouchPixels(skinNoisy, w, h, skinSmooth = 0.9f, eyeTeethBrighten = 0.5f)
        val diffOrig = kotlin.math.abs(((skinNoisy[16 * w + 16] shr 16) and 0xFF) - ((skinNoisy[16 * w + 17] shr 16) and 0xFF))
        val diffRetouch = kotlin.math.abs(((retouched[16 * w + 16] shr 16) and 0xFF) - ((retouched[16 * w + 17] shr 16) and 0xFF))
        assertTrue("Expected retouched neighbor diff ($diffRetouch) < noisy diff ($diffOrig)", diffRetouch < diffOrig)

        // 6. Export .cube 3D LUT emits valid header & 17^3 = 4913 data entries
        val cubeText = CreatorProEngine.buildCubeLutContent(
            ColorTuneSettings(exposure = 0.25f, warmth = 0.2f),
            size = 17,
            title = "Test_Grade"
        )
        assertTrue(cubeText.contains("LUT_3D_SIZE 17"))
        assertTrue(cubeText.contains("DOMAIN_MIN 0.0 0.0 0.0"))
        val dataLines = cubeText.lines().filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith("TITLE") && !it.startsWith("LUT_3D") && !it.startsWith("DOMAIN") }
        assertEquals(17 * 17 * 17, dataLines.size)

        // 7. Privacy Mosaic Pixelation, 3D Parallax Frame, Vault PIN Hash, & Enums
        val boxes = listOf(intArrayOf(4, 4, 18, 18))
        val privacyPix = PhotoAiProcessor.pixelateBoxesPixels(frameNear, w, h, boxes)
        assertEquals(privacyPix.size, frameNear.size)
        val parallax = PhotoAiProcessor.renderParallaxFramePixels(uniformDark, w, h, mask, shiftX = 4f)
        assertEquals(uniformDark.size, parallax.size)
        val hash = VaultStore.hashPin("2580")
        assertTrue(VaultStore.verifyPinHash("2580", hash))
        assertFalse(VaultStore.verifyPinHash("1234", hash))
        assertFalse(VaultStore.verifyPinHash("12", hash))
        GalleryFrameStyle.entries.forEach { assertTrue(it.label.isNotBlank()) }
        RelightMode.entries.forEach { assertTrue(it.label.isNotBlank()) }
    }

    @Test
    fun `high quality panorama supports 24 dense frames and restores edge crispness`() {
        assertEquals(24, PANORAMA_MAX_FRAMES)

        // Generate 14 overlapping textured strips shifting horizontally across a wide scene
        val sceneW = 380
        val frameW = 96
        val frameH = 72
        val scene = IntArray(sceneW * frameH) { idx ->
            val x = idx % sceneW
            val y = idx / sceneW
            val ridge = if (((x / 9) + (y / 9)) % 2 == 0) 210 else 60
            val r = (ridge + (x * 40) / sceneW).coerceIn(0, 255)
            val g = (ridge + 20).coerceIn(0, 255)
            val b = (255 - (x * 160) / sceneW).coerceIn(0, 255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        val denseFrames = (0 until 14).map { stepIdx ->
            val startX = stepIdx * 18
            IntArray(frameW * frameH) { pIdx ->
                val fx = pIdx % frameW
                val fy = pIdx / frameW
                scene[fy * sceneW + (startX + fx).coerceIn(0, sceneW - 1)]
            }
        }
        val stitched = PanoramaStitcher.stitchPixelBuffers(
            targetW = frameW,
            targetH = frameH,
            rawFrames = denseFrames,
            applyCylindrical = false
        )
        assertTrue("Expected non-null 14-frame stitched panorama", stitched != null)
        val (outW, outH, outPix) = stitched!!
        assertTrue("Expected wide stitched width > 240, got $outW", outW > 240)
        assertTrue("Expected cropped height > 36, got $outH", outH > 36)

        // Unsharp detail enhancer restores contrast on soft edge
        val edgePix = IntArray(16 * 16) { idx ->
            val x = idx % 16
            val v = if (x < 7) 90 else if (x == 7) 115 else 170
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val sharpened = PanoramaStitcher.applyPanoramaSharpenPixels(edgePix, 16, 16, 0.35f)
        val softStep = kotlin.math.abs(((edgePix[8 * 16 + 8] shr 16) and 0xFF) - ((edgePix[8 * 16 + 7] shr 16) and 0xFF))
        val sharpStep = kotlin.math.abs(((sharpened[8 * 16 + 8] shr 16) and 0xFF) - ((sharpened[8 * 16 + 7] shr 16) and 0xFF))
        assertTrue("Expected panorama sharpen step ($sharpStep) >= soft step ($softStep)", sharpStep >= softStep)
        assertEquals(outW * outH, outPix.size)
    }

    @Test
    fun `timelapse speed 4x to 1800x and duration infinity to 240m math work accurately`() {
        assertEquals(4, TimelapseMath.clampSpeedX(1))
        assertEquals(1800, TimelapseMath.clampSpeedX(3000))
        assertEquals(0, TimelapseMath.clampDurationMinutes(-5))
        assertEquals(240, TimelapseMath.clampDurationMinutes(500))

        // At 30fps playback: 4x -> 133ms, 30x -> 1000ms, 1800x -> 60000ms
        assertEquals(133L, TimelapseMath.intervalMsFor(4, 30))
        assertEquals(1000L, TimelapseMath.intervalMsFor(30, 30))
        assertEquals(60_000L, TimelapseMath.intervalMsFor(1800, 30))

        // Logarithmic slider bounds and round-trip
        assertEquals(4, TimelapseMath.speedFromFraction(0f))
        assertEquals(1800, TimelapseMath.speedFromFraction(1f))
        val midFrac = TimelapseMath.fractionFromSpeed(120)
        assertTrue(midFrac in 0.45f..0.7f)
        assertEquals(120, TimelapseMath.speedFromFraction(midFrac))

        // Duration slider: leftmost -> Infinity (0), rightmost -> 240 min
        assertEquals(0, TimelapseMath.durationFromFraction(0f))
        assertEquals(0, TimelapseMath.durationFromFraction(0.019f))
        assertEquals(1, TimelapseMath.durationFromFraction(0.020f))
        assertEquals(240, TimelapseMath.durationFromFraction(1f))
        assertEquals(120, TimelapseMath.durationFromFraction(TimelapseMath.fractionFromDuration(120)))

        // Estimated output duration: 60 min at 60x -> 60s
        assertEquals(60f, TimelapseMath.estimatedOutputSeconds(60, 60), 0.1f)
        assertEquals(0f, TimelapseMath.estimatedOutputSeconds(0, 60), 0.01f)
    }

    @Test
    fun `heic encoder block16 alignment and yuv420 conversion produce accurate plane sizes and chroma`() {
        assertEquals(512, HeicPhotoEncoder.alignDimension16(320, minVal = 512))
        assertEquals(1088, HeicPhotoEncoder.alignDimension16(1080, minVal = 512))
        assertEquals(1920, HeicPhotoEncoder.alignDimension16(1920, minVal = 512))

        val w = 16
        val h = 16
        val redImg = IntArray(w * h) { (0xFF shl 24) or (255 shl 16) }
        val (yP, uP, vP) = HeicPhotoEncoder.argbToYuv420Planes(redImg, w, h)
        assertEquals(w * h, yP.size)
        assertEquals((w / 2) * (h / 2), uP.size)
        assertEquals((w / 2) * (h / 2), vP.size)
        // Pure red: Y ~ 82, U ~ 90 (< 128), V ~ 240 (> 200)
        assertTrue((yP[0].toInt() and 0xFF) in 75..90)
        assertTrue((uP[0].toInt() and 0xFF) < 105)
        assertTrue((vP[0].toInt() and 0xFF) > 225)
    }

    @Test
    fun `post capture detail enhancer sharpens edges without amplifying flat noise or halos`() {
        val w = 24
        val h = 24
        val img = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            // Left half: flat sky with +-1 LSB noise (should NOT be amplified by noise coring)
            // Right half: soft step transition around x = 16
            if (x < 12) {
                val tinyNoise = if ((x + y) and 1 == 0) 1 else -1
                val v = 140 + tinyNoise
                (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            } else {
                val base = when {
                    x < 16 -> 90
                    x == 16 -> 118
                    else -> 170
                }
                (0xFF shl 24) or (base shl 16) or ((base - 10) shl 8) or (base - 20)
            }
        }

        val enhanced = ComputationalPhotoEngine.enhancePhotoDetailsPixels(img, w, h, strength = 0.5f)
        assertEquals(img.size, enhanced.size)

        // Flat +-1 noise region stays identical (noise coring)
        assertEquals(img[8 * w + 5], enhanced[8 * w + 5])

        // Crisp step on bright side x=17 vs dark side x=15 increases separation cleanly
        val origDiff = ((img[12 * w + 17] shr 16) and 0xFF) - ((img[12 * w + 15] shr 16) and 0xFF)
        val enhDiff = ((enhanced[12 * w + 17] shr 16) and 0xFF) - ((enhanced[12 * w + 15] shr 16) and 0xFF)
        assertTrue("Expected edge separation ($enhDiff) > original ($origDiff)", enhDiff > origDiff)

        // Halo clamp bounds overshoot safely (<= 26 above 170)
        val haloBright = (enhanced[12 * w + 17] shr 16) and 0xFF
        assertTrue("Expected halo overshoot bounded <= 198, was $haloBright", haloBright <= 198)
        assertTrue(CameraUiState().aiSettings.detailEnhancementEnabled)
    }

    @Test
    fun `quad bayer 50mp rear camera exposes 50mp ultra res and full sensor label in camera list`() {
        val raw = listOf(
            RawCameraDescriptor(
                cameraId = "0",
                facing = CameraLensFacing.BACK,
                equivalentFocalMm = 24,
                pixelCount = 4096L * 3072L,
                maxResolutionPixelCount = 8192L * 6144L,
                hasFlash = true,
                minZoomRatio = 1f,
                maxZoomRatio = 10f
            ),
            RawCameraDescriptor(
                cameraId = "1",
                facing = CameraLensFacing.FRONT,
                equivalentFocalMm = 21,
                pixelCount = 2592L * 1944L,
                maxResolutionPixelCount = 5184L * 3888L,
                hasFlash = false
            )
        )
        val lenses = CameraLensCatalog.classifyAndSort(raw)
        assertTrue("Expected at least 3 entries (1x, 50MP, Front), got ${lenses.size}", lenses.size == 3)
        val main1x = lenses.first { it.shortLabel == "1x" }
        val main50mp = lenses.first { it.shortLabel == "50MP" }
        val front = lenses.first { it.facing == CameraLensFacing.FRONT }
        assertEquals("50MP", main1x.megapixelLabel)
        assertTrue(main50mp.isUltraHighRes)
        assertEquals("0", main50mp.cameraId)
        assertEquals("50MP Ultra-Res", main50mp.displayTitle)
        assertEquals("20MP", front.megapixelLabel)
    }

    @Test
    fun `50mp super res strip 2x catmull rom doubles 3072x4096 aspect cleanly to 6144x8192 ratio`() {
        val sw = 16
        val sh = 12
        val src = IntArray(sw * sh) { idx ->
            val x = idx % sw
            val y = idx / sw
            val v = if (x >= 8) 200 else 60
            val c = (v + y * 3).coerceIn(0, 255)
            (0xFF shl 24) or (c shl 16) or (c shl 8) or c
        }
        val dw = sw * 2
        val dh = sh * 2
        val strip = IntArray(dw * dh)
        ComputationalPhotoEngine.renderSuperRes2xStrip(src, sw, sh, 0, dh, strip)
        assertEquals(dw * dh, strip.size)
        // Exact sampled pixels match original grid at even coordinates
        assertEquals(src[2 * sw + 3], strip[4 * dw + 6])
        // Interpolated transition keeps clean range without clipping
        val midR = (strip[4 * dw + 15] shr 16) and 0xFF
        assertTrue("Expected crisp transition value in range, got $midR", midR in 50..220)
    }

    @Test
    fun `pro colour profiles grade vivid natural film and mono deterministically while keeping standard noop`() {
        assertEquals(ProColorProfile.STANDARD, CameraUiState().proColorProfile)

        // Pixel 0: muted teal, Pixel 1: warm skin tone, Pixel 2: dark shadow, Pixel 3: near-clipped highlight
        val base = intArrayOf(
            0xFF447788.toInt(),
            0xFFD09872.toInt(),
            0xFF282830.toInt(),
            0xFFFAFAF5.toInt()
        )

        val std = base.copyOf()
        ShaderAndLutEngine.applyProColorPixels(std, std.size, ProColorProfile.STANDARD)
        assertTrue(base.contentEquals(std))

        val vivid = base.copyOf()
        ShaderAndLutEngine.applyProColorPixels(vivid, vivid.size, ProColorProfile.PRO_VIVID)
        val baseTealSpan = ((base[0] shr 8) and 0xFF) - ((base[0] shr 16) and 0xFF)
        val vividTealSpan = (vivid[0] and 0xFF) - ((vivid[0] shr 16) and 0xFF)
        assertTrue("Pro Vivid should separate cool teal chroma cleanly", vividTealSpan > baseTealSpan)

        val nat = base.copyOf()
        ShaderAndLutEngine.applyProColorPixels(nat, nat.size, ProColorProfile.PRO_NATURAL)
        val skinR = (nat[1] ushr 16) and 0xFF
        val skinG = (nat[1] ushr 8) and 0xFF
        val skinB = nat[1] and 0xFF
        assertTrue("Pro Natural preserves healthy skin tone R > G > B", skinR > skinG && skinG > skinB)
        // Highlight shoulder prevents harsh full clipping on bright whites below max
        val hiR = (nat[3] ushr 16) and 0xFF
        assertTrue("Highlight shoulder rolls smoothly <= 255", hiR in 225..255)

        val film = base.copyOf()
        ShaderAndLutEngine.applyProColorPixels(film, film.size, ProColorProfile.PRO_CINEMA)
        val shadowR = (film[2] ushr 16) and 0xFF
        val shadowB = film[2] and 0xFF
        assertTrue("Pro Film cools deep shadow floor", shadowB > shadowR)

        val mono = base.copyOf()
        ShaderAndLutEngine.applyProColorPixels(mono, mono.size, ProColorProfile.PRO_MONO)
        for (px in mono) {
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            assertEquals("Pro Mono outputs exact neutral grayscale", r, g)
            assertEquals("Pro Mono outputs exact neutral grayscale", g, b)
        }
    }
}
