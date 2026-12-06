package com.hkmtech.luminaaicam.ai

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import com.hkmtech.luminaaicam.model.ColorTuneSettings
import com.hkmtech.luminaaicam.model.CropRatioPreset
import com.hkmtech.luminaaicam.model.DEFAULT_TONE_CURVE_POINTS
import com.hkmtech.luminaaicam.model.DistortQuad
import com.hkmtech.luminaaicam.model.DoubleExposureBlendMode
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.GalleryFrameStyle
import com.hkmtech.luminaaicam.model.HslColorBand
import com.hkmtech.luminaaicam.model.RelightMode
import com.hkmtech.luminaaicam.model.SelectiveMaskType
import com.hkmtech.luminaaicam.model.SkyStyle
import com.hkmtech.luminaaicam.model.ToneCurveChannel
import com.hkmtech.luminaaicam.model.WatermarkStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Creator & Pro photo/video post-processing toolkit:
 * - Fine color grading (Exposure, Contrast, Highlights, Shadows, Warmth, Saturation, Vignette, Grain)
 * - Auto-straighten horizon leveling & aspect ratio cropping (1:1, 4:5, 16:9, 9:16)
 * - Branded "Shot on hkmtech" EXIF frame & corner watermark stamping
 * - Lossless MP4 video trimming & high-res still frame extraction
 * - Device free-storage & remaining recording time estimator
 */
object CreatorProEngine {

    fun applyColorTuneToBitmap(
        src: Bitmap,
        tune: ColorTuneSettings,
        externalMask: FloatArray? = null
    ): Bitmap {
        if (tune.isNeutral) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val out = computeColorTunePixels(pix, w, h, tune, externalMask)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    internal fun computeColorTunePixels(
        pix: IntArray,
        w: Int,
        h: Int,
        tune: ColorTuneSettings,
        externalMask: FloatArray? = null
    ): IntArray {
        if (tune.isNeutral || w <= 0 || h <= 0 || pix.isEmpty()) return pix.copyOf()

        var working = pix
        if (tune.wideDewarp > 0.01f || tune.wideFalloffFix > 0.01f) {
            working = applyWideLensCorrectionPixels(working, w, h, tune.wideDewarp, tune.wideFalloffFix)
        }
        if (tune.skinRetouch > 0.01f || tune.eyeTeethBrighten > 0.01f) {
            working = ComputationalPhotoEngine.applySkinRetouchPixels(
                working,
                w,
                h,
                skinSmooth = tune.skinRetouch,
                eyeTeethBrighten = tune.eyeTeethBrighten
            )
        }
        val denoiseAmt = tune.denoise.coerceIn(0f, 1f)
        if (denoiseAmt > 0.01f) {
            working = applyDenoisePass(working, w, h, denoiseAmt)
        }

        val dispInt = tune.dispersionIntensity.coerceIn(0f, 1f)
        if (dispInt > 0.01f) {
            working = applyDispersionPass(
                pix = working,
                w = w,
                h = h,
                intensity = dispInt,
                hueShiftNorm = tune.dispersionHue.coerceIn(-1f, 1f),
                sizeNorm = tune.dispersionSize.coerceIn(0f, 1f)
            )
        }

        val clarityAmt = tune.clarity.coerceIn(-1f, 1f)
        val sharpAmt = tune.sharpness.coerceIn(0f, 1f)
        val clarityBlur = if (abs(clarityAmt) > 0.01f) {
            val clarityRadius = (min(w, h) / 72).coerceIn(2, 16)
            boxBlurRgbSeparable(working, w, h, clarityRadius)
        } else null
        val sharpBlur = if (sharpAmt > 0.01f) {
            boxBlurRgbSeparable(working, w, h, radius = 1)
        } else null

        val out = IntArray(pix.size)
        val expGain = 2f.pow(tune.exposure.coerceIn(-1f, 1f) * 1.25f)
        val brightnessShift = tune.brightness.coerceIn(-1f, 1f) * 76f
        val lightnessAmt = tune.lightness.coerceIn(-1f, 1f)
        val lightRangeAmt = tune.lightRange.coerceIn(-1f, 1f) * 70f
        val darkRangeAmt = tune.darkRange.coerceIn(-1f, 1f) * 70f
        val contrastFactor = 1f + tune.contrast.coerceIn(-1f, 1f) * 0.65f
        val sat = tune.saturation.coerceIn(0f, 2f)
        val vibranceAmt = tune.vibrance.coerceIn(-1f, 1f)
        val warmShift = tune.warmth.coerceIn(-1f, 1f) * 32f
        val tintShift = tune.tint.coerceIn(-1f, 1f) * 28f
        val hiStrength = tune.highlights.coerceIn(-1f, 1f) * 55f
        val shStrength = tune.shadows.coerceIn(-1f, 1f) * 65f
        val fadeLift = tune.fade.coerceIn(0f, 1f) * 52f
        val posterizeAmt = tune.posterize.coerceIn(0f, 1f)
        val posterizeLevels = if (posterizeAmt > 0.01f) (24f - posterizeAmt * 22f).roundToInt().coerceIn(2, 24) else 0
        val vig = tune.vignette.coerceIn(0f, 1f) * 0.68f
        val grainAmp = tune.filmGrain.coerceIn(0f, 1f) * 26f
        val hasCurve = tune.hasCurve
        val curveLutR: FloatArray?
        val curveLutG: FloatArray?
        val curveLutB: FloatArray?
        if (hasCurve) {
            val whitePts = FloatArray(5) { idx ->
                val base = tune.whiteCurvePoints.getOrElse(idx) { DEFAULT_TONE_CURVE_POINTS[idx] }
                val delta = when (idx) {
                    1 -> tune.curveShadows.coerceIn(-1f, 1f) * 0.20f
                    2 -> tune.curveMidtones.coerceIn(-1f, 1f) * 0.24f
                    3 -> tune.curveHighlights.coerceIn(-1f, 1f) * 0.20f
                    else -> 0f
                }
                (base + delta).coerceIn(0f, 1f)
            }.toList()
            val whiteLut = buildToneCurveLut(whitePts)
            curveLutR = composeCurveLuts(whiteLut, buildToneCurveLut(tune.redCurvePoints))
            curveLutG = composeCurveLuts(whiteLut, buildToneCurveLut(tune.greenCurvePoints))
            curveLutB = composeCurveLuts(whiteLut, buildToneCurveLut(tune.blueCurvePoints))
        } else {
            curveLutR = null
            curveLutG = null
            curveLutB = null
        }
        val applyHsl = tune.hasHsl
        val hslHue = tune.hslHueShifts
        val hslSat = tune.hslSatShifts
        val hslLum = tune.hslLumShifts
        val applySplit = tune.hasSplitTone
        val splitShRgb = if (applySplit) hueSatToTintRgb(tune.splitShadowHue, tune.splitShadowSat) else null
        val splitMidRgb = if (applySplit) hueSatToTintRgb(tune.splitMidHue, tune.splitMidSat) else null
        val splitHiRgb = if (applySplit) hueSatToTintRgb(tune.splitHighHue, tune.splitHighSat) else null
        val splitPivot = (0.5f - tune.splitBalance.coerceIn(-1f, 1f) * 0.25f).coerceIn(0.18f, 0.82f)

        val halfW = (w * 0.5f).coerceAtLeast(1f)
        val halfH = (h * 0.5f).coerceAtLeast(1f)
        val rgbScratch = if (applyHsl) FloatArray(3) else null

        for (y in 0 until h) {
            val ny = (y - halfH) / halfH
            val ny2 = ny * ny
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val c = working[i]
                val a = c and 0xFF000000.toInt()
                val baseR = ((c shr 16) and 0xFF).toFloat()
                val baseG = ((c shr 8) and 0xFF).toFloat()
                val baseB = (c and 0xFF).toFloat()

                var r = baseR
                var g = baseG
                var b = baseB

                // 1. Local clarity (midtone local contrast) & unsharp sharpness
                if (clarityBlur != null) {
                    val cb = clarityBlur[i]
                    val br = ((cb shr 16) and 0xFF).toFloat()
                    val bg = ((cb shr 8) and 0xFF).toFloat()
                    val bb = (cb and 0xFF).toFloat()
                    val lum01 = ((0.299f * r + 0.587f * g + 0.114f * b) / 255f).coerceIn(0f, 1f)
                    val midWeight = (4f * lum01 * (1f - lum01)).coerceIn(0.15f, 1f)
                    val gain = clarityAmt * 1.45f * midWeight
                    r += (r - br) * gain
                    g += (g - bg) * gain
                    b += (b - bb) * gain
                }
                if (sharpBlur != null) {
                    val sb = sharpBlur[i]
                    val sr = ((sb shr 16) and 0xFF).toFloat()
                    val sg = ((sb shr 8) and 0xFF).toFloat()
                    val sblue = (sb and 0xFF).toFloat()
                    val k = sharpAmt * 2.1f
                    r += ((baseR - sr) * k).coerceIn(-55f, 55f)
                    g += ((baseG - sg) * k).coerceIn(-55f, 55f)
                    b += ((baseB - sblue) * k).coerceIn(-55f, 55f)
                }

                // 2. Exposure & Brightness
                if (expGain != 1f) {
                    r *= expGain
                    g *= expGain
                    b *= expGain
                }
                if (brightnessShift != 0f) {
                    r += brightnessShift
                    g += brightnessShift
                    b += brightnessShift
                }

                // 3. Perceptual Lightness (moves smoothly toward white or black)
                if (lightnessAmt > 0f) {
                    val lMix = lightnessAmt * 0.72f
                    r += (255f - r.coerceIn(0f, 255f)) * lMix
                    g += (255f - g.coerceIn(0f, 255f)) * lMix
                    b += (255f - b.coerceIn(0f, 255f)) * lMix
                } else if (lightnessAmt < 0f) {
                    val dMul = (1f + lightnessAmt * 0.72f).coerceIn(0.15f, 1f)
                    r *= dMul
                    g *= dMul
                    b *= dMul
                }

                // 4. Highlights/Shadows + Selective Light Range / Dark Range
                val lum = ((0.299f * r + 0.587f * g + 0.114f * b) / 255f).coerceIn(0f, 1f)
                val toneDelta = ((1f - lum) * (1f - lum) * shStrength) + (lum * lum * hiStrength)
                val darkBandW = if (lum < 0.45f) {
                    val t = 1f - (lum / 0.45f)
                    t * t * (3f - 2f * t)
                } else 0f
                val lightBandW = if (lum > 0.55f) {
                    val t = (lum - 0.55f) / 0.45f
                    t * t * (3f - 2f * t)
                } else 0f
                val rangeDelta = darkBandW * darkRangeAmt + lightBandW * lightRangeAmt
                val totalLumShift = toneDelta + rangeDelta
                if (totalLumShift != 0f) {
                    r += totalLumShift
                    g += totalLumShift
                    b += totalLumShift
                }

                // 5. RGB + White Master Tone Curve LUTs
                if (curveLutR != null) {
                    r = sampleCurveLut(curveLutR, r)
                    g = sampleCurveLut(curveLutG!!, g)
                    b = sampleCurveLut(curveLutB!!, b)
                }

                // 6. Contrast around mid-gray 128
                if (contrastFactor != 1f) {
                    r = (r - 128f) * contrastFactor + 128f
                    g = (g - 128f) * contrastFactor + 128f
                    b = (b - 128f) * contrastFactor + 128f
                }

                // 7. Matte Film Fade (lifts blacks cleanly while preserving peak roll-off)
                if (fadeLift > 0f) {
                    val scale = (255f - fadeLift * 0.65f) / 255f
                    r = fadeLift + r.coerceIn(0f, 255f) * scale
                    g = fadeLift + g.coerceIn(0f, 255f) * scale
                    b = fadeLift + b.coerceIn(0f, 255f) * scale
                }

                // 8. Warmth & Tint (Green <-> Magenta orthogonal axis)
                if (warmShift != 0f) {
                    r += warmShift
                    g += warmShift * 0.15f
                    b -= warmShift
                }
                if (tintShift != 0f) {
                    r += tintShift * 0.5f
                    g -= tintShift
                    b += tintShift * 0.5f
                }

                // 9. Smart Vibrance (boosts muted colors while protecting skin & saturated tones) + Saturation
                if (vibranceAmt != 0f) {
                    val maxCh = max(r, max(g, b))
                    val minCh = min(r, min(g, b))
                    val curSat = if (maxCh > 1f) ((maxCh - minCh) / maxCh).coerceIn(0f, 1f) else 0f
                    val skinProtect = if (r > g && g > b && (r - b) > 15f) 0.55f else 1f
                    val vibScale = 1f + vibranceAmt * (1f - curSat) * skinProtect * 0.95f
                    val gray = 0.299f * r + 0.587f * g + 0.114f * b
                    r = gray + (r - gray) * vibScale
                    g = gray + (g - gray) * vibScale
                    b = gray + (b - gray) * vibScale
                }
                if (sat != 1f) {
                    val gray = 0.299f * r + 0.587f * g + 0.114f * b
                    r = gray + (r - gray) * sat
                    g = gray + (g - gray) * sat
                    b = gray + (b - gray) * sat
                }

                // 10. 8-Band Selective HSL (Hue / Saturation / Luminance)
                if (rgbScratch != null) {
                    rgbScratch[0] = (r / 255f).coerceIn(0f, 1f)
                    rgbScratch[1] = (g / 255f).coerceIn(0f, 1f)
                    rgbScratch[2] = (b / 255f).coerceIn(0f, 1f)
                    applyHslBandShift(rgbScratch, hslHue, hslSat, hslLum)
                    r = rgbScratch[0] * 255f
                    g = rgbScratch[1] * 255f
                    b = rgbScratch[2] * 255f
                }

                // 10.5. 3-Zone Split Toning / Color Wheels (Shadows, Midtones, Highlights)
                if (applySplit && splitShRgb != null && splitMidRgb != null && splitHiRgb != null) {
                    val splitLum = ((0.299f * r + 0.587f * g + 0.114f * b) / 255f).coerceIn(0f, 1f)
                    val shW = ((splitPivot - splitLum) / splitPivot).coerceIn(0f, 1f)
                    val hiW = ((splitLum - splitPivot) / (1f - splitPivot)).coerceIn(0f, 1f)
                    val midW = (1f - abs(splitLum - splitPivot) / max(splitPivot, 1f - splitPivot)).coerceIn(0f, 1f)
                    val tintR = (splitShRgb[0] * shW + splitMidRgb[0] * midW + splitHiRgb[0] * hiW) * 95f
                    val tintG = (splitShRgb[1] * shW + splitMidRgb[1] * midW + splitHiRgb[1] * hiW) * 95f
                    val tintB = (splitShRgb[2] * shW + splitMidRgb[2] * midW + splitHiRgb[2] * hiW) * 95f
                    r += tintR
                    g += tintG
                    b += tintB
                }

                // 11. Posterize tone quantization
                if (posterizeLevels >= 2) {
                    val denom = (posterizeLevels - 1).toFloat()
                    r = (floor((r.coerceIn(0f, 255f) / 255f) * posterizeLevels).coerceIn(0f, denom) / denom) * 255f
                    g = (floor((g.coerceIn(0f, 255f) / 255f) * posterizeLevels).coerceIn(0f, denom) / denom) * 255f
                    b = (floor((b.coerceIn(0f, 255f) / 255f) * posterizeLevels).coerceIn(0f, denom) / denom) * 255f
                }

                // 12. Radial vignette
                if (vig > 0f) {
                    val nx = (x - halfW) / halfW
                    val dist2 = ((nx * nx + ny2) * 0.5f).coerceIn(0f, 1.4f)
                    val vigMul = (1f - dist2 * vig).coerceIn(0.25f, 1f)
                    r *= vigMul
                    g *= vigMul
                    b *= vigMul
                }

                // 13. Deterministic analog film grain
                if (grainAmp > 0f) {
                    var hVal = (x * 374761393 + y * 668265263) xor 0x5bf03635
                    hVal = (hVal xor (hVal ushr 13)) * 1274126177
                    val noise = (((hVal and 0xFF) / 127.5f) - 1f) * grainAmp
                    r += noise
                    g += noise
                    b += noise
                }

                val ir = r.roundToInt().coerceIn(0, 255)
                val ig = g.roundToInt().coerceIn(0, 255)
                val ib = b.roundToInt().coerceIn(0, 255)
                out[i] = a or (ir shl 16) or (ig shl 8) or ib
            }
        }
        var post = out
        if (tune.hasMask) {
            post = applySelectiveMaskPass(post, w, h, tune)
        }
        if (tune.halation > 0.01f || tune.bloom > 0.01f) {
            post = applyHalationAndBloomPass(post, w, h, tune.halation, tune.bloom)
        }
        if (tune.glitchAmount > 0.01f) {
            post = applyChromaticGlitchPass(post, w, h, tune.glitchAmount)
        }
        if (tune.relightMode != RelightMode.OFF && tune.relightStrength > 0.01f) {
            post = applyPortraitRelightPixels(
                pix = post,
                w = w,
                h = h,
                mask = externalMask,
                mode = tune.relightMode,
                lightX = tune.relightX,
                lightY = tune.relightY,
                strength = tune.relightStrength
            )
        }
        return post
    }

    internal fun hueSatToTintRgb(hueDeg: Float, sat: Float): FloatArray {
        val s = sat.coerceIn(0f, 1f)
        if (s <= 0.001f) return floatArrayOf(0f, 0f, 0f)
        val h = ((hueDeg % 360f) + 360f) % 360f
        val x = 1f - abs((h / 60f) % 2f - 1f)
        val (r, g, b) = when {
            h < 60f -> Triple(1f, x, 0f)
            h < 120f -> Triple(x, 1f, 0f)
            h < 180f -> Triple(0f, 1f, x)
            h < 240f -> Triple(0f, x, 1f)
            h < 300f -> Triple(x, 0f, 1f)
            else -> Triple(1f, 0f, x)
        }
        // Center around neutral average so tint shifts chroma cleanly without inflating luma
        val mean = (r + g + b) / 3f
        return floatArrayOf((r - mean) * s, (g - mean) * s, (b - mean) * s)
    }

    internal fun computeMaskWeight(x: Int, y: Int, w: Int, h: Int, tune: ColorTuneSettings): Float {
        if (tune.maskType == SelectiveMaskType.OFF || w <= 0 || h <= 0) return 0f
        val nx = x.toFloat() / (w - 1).coerceAtLeast(1)
        val ny = y.toFloat() / (h - 1).coerceAtLeast(1)
        val feather = tune.maskFeather.coerceIn(0.05f, 1f)
        val rad = Math.toRadians(tune.maskAngleDeg.toDouble())
        val ca = cos(rad).toFloat()
        val sa = sin(rad).toFloat()
        val dx = nx - tune.maskCenterX
        val dy = ny - tune.maskCenterY
        val rx = dx * ca + dy * sa
        val ry = -dx * sa + dy * ca

        var weight = when (tune.maskType) {
            SelectiveMaskType.RADIAL -> {
                val radX = tune.maskRadiusX.coerceAtLeast(0.06f)
                val radY = tune.maskRadiusY.coerceAtLeast(0.06f)
                val d = hypot(rx / radX, ry / radY)
                val inner = (1f - feather * 0.7f).coerceIn(0.05f, 0.98f)
                val outer = 1f + feather * 0.45f
                if (d <= inner) 1f else if (d >= outer) 0f else {
                    val t = 1f - (d - inner) / (outer - inner).coerceAtLeast(1e-4f)
                    t * t * (3f - 2f * t)
                }
            }
            SelectiveMaskType.LINEAR -> {
                val span = feather.coerceAtLeast(0.08f) * 0.65f
                val t = ((ry + span) / (2f * span)).coerceIn(0f, 1f)
                t * t * (3f - 2f * t)
            }
            SelectiveMaskType.OFF -> 0f
        }
        if (tune.maskInvert) weight = 1f - weight
        return weight.coerceIn(0f, 1f)
    }

    private fun applySelectiveMaskPass(pix: IntArray, w: Int, h: Int, tune: ColorTuneSettings): IntArray {
        val blurAmt = tune.maskBlur.coerceIn(0f, 1f)
        val clarityAmt = tune.maskClarity.coerceIn(-1f, 1f)
        val needSoft = blurAmt > 0.01f
        val needClarity = abs(clarityAmt) > 0.01f
        val softBlur = if (needSoft) boxBlurRgbSeparable(pix, w, h, (2 + blurAmt * (min(w, h) / 48f)).roundToInt().coerceIn(2, 18)) else null
        val clarityBlur = if (needClarity) boxBlurRgbSeparable(pix, w, h, (min(w, h) / 72).coerceIn(2, 14)) else null

        val expGain = 2f.pow(tune.maskExposure.coerceIn(-1f, 1f) * 1.25f)
        val warmShift = tune.maskWarmth.coerceIn(-1f, 1f) * 34f
        val vibAmt = tune.maskVibrance.coerceIn(-1f, 1f)
        val out = IntArray(pix.size)

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val c = pix[i]
                val m = computeMaskWeight(x, y, w, h, tune)
                if (m <= 0.002f) {
                    out[i] = c
                    continue
                }
                val a = c and 0xFF000000.toInt()
                val origR = ((c shr 16) and 0xFF).toFloat()
                val origG = ((c shr 8) and 0xFF).toFloat()
                val origB = (c and 0xFF).toFloat()

                var r = origR
                var g = origG
                var b = origB

                if (softBlur != null) {
                    val sc = softBlur[i]
                    r += (((sc shr 16) and 0xFF) - r) * blurAmt
                    g += (((sc shr 8) and 0xFF) - g) * blurAmt
                    b += ((sc and 0xFF) - b) * blurAmt
                }
                if (clarityBlur != null) {
                    val cb = clarityBlur[i]
                    val br = ((cb shr 16) and 0xFF).toFloat()
                    val bg = ((cb shr 8) and 0xFF).toFloat()
                    val bb = (cb and 0xFF).toFloat()
                    val lum01 = ((0.299f * r + 0.587f * g + 0.114f * b) / 255f).coerceIn(0f, 1f)
                    val midW = (4f * lum01 * (1f - lum01)).coerceIn(0.15f, 1f)
                    val gGain = clarityAmt * 1.4f * midW
                    r += (r - br) * gGain
                    g += (g - bg) * gGain
                    b += (b - bb) * gGain
                }
                if (expGain != 1f) {
                    r *= expGain
                    g *= expGain
                    b *= expGain
                }
                if (warmShift != 0f) {
                    r += warmShift
                    g += warmShift * 0.15f
                    b -= warmShift
                }
                if (vibAmt != 0f) {
                    val maxCh = max(r, max(g, b))
                    val minCh = min(r, min(g, b))
                    val curSat = if (maxCh > 1f) ((maxCh - minCh) / maxCh).coerceIn(0f, 1f) else 0f
                    val scale = 1f + vibAmt * (1f - curSat)
                    val gray = 0.299f * r + 0.587f * g + 0.114f * b
                    r = gray + (r - gray) * scale
                    g = gray + (g - gray) * scale
                    b = gray + (b - gray) * scale
                }

                val fr = (origR + (r.coerceIn(0f, 255f) - origR) * m).roundToInt().coerceIn(0, 255)
                val fg = (origG + (g.coerceIn(0f, 255f) - origG) * m).roundToInt().coerceIn(0, 255)
                val fb = (origB + (b.coerceIn(0f, 255f) - origB) * m).roundToInt().coerceIn(0, 255)
                out[i] = a or (fr shl 16) or (fg shl 8) or fb
            }
        }
        return out
    }

    private fun applyHalationAndBloomPass(
        pix: IntArray,
        w: Int,
        h: Int,
        halation: Float,
        bloom: Float
    ): IntArray {
        val hal = halation.coerceIn(0f, 1f)
        val blm = bloom.coerceIn(0f, 1f)
        val hiMask = IntArray(pix.size)
        for (i in pix.indices) {
            val c = pix[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            if (lum > 175f) {
                val gain = ((lum - 175f) / 80f).coerceIn(0f, 1f)
                val hr = (r * gain).roundToInt().coerceIn(0, 255)
                val hg = (g * gain).roundToInt().coerceIn(0, 255)
                val hb = (b * gain).roundToInt().coerceIn(0, 255)
                hiMask[i] = (hr shl 16) or (hg shl 8) or hb
            }
        }
        val radius = (min(w, h) / 48).coerceIn(2, 22)
        val glow = boxBlurRgbSeparable(hiMask, w, h, radius)
        val out = IntArray(pix.size)
        for (i in pix.indices) {
            val c = pix[i]
            val a = c and 0xFF000000.toInt()
            val br = ((c shr 16) and 0xFF) / 255f
            val bg = ((c shr 8) and 0xFF) / 255f
            val bb = (c and 0xFF) / 255f

            val gc = glow[i]
            val gr = ((gc shr 16) and 0xFF) / 255f
            val gg = ((gc shr 8) and 0xFF) / 255f
            val gb = (gc and 0xFF) / 255f

            // Screen blend for Bloom (warm-white glow) and Halation (orange-red emulsion scatter)
            val addR = (gr * blm * 0.85f + gr * hal * 1.15f).coerceIn(0f, 1f)
            val addG = (gg * blm * 0.85f + gr * hal * 0.34f).coerceIn(0f, 1f)
            val addB = (gb * blm * 0.80f + gr * hal * 0.08f).coerceIn(0f, 1f)

            val outR = ((1f - (1f - br) * (1f - addR)) * 255f).roundToInt().coerceIn(0, 255)
            val outG = ((1f - (1f - bg) * (1f - addG)) * 255f).roundToInt().coerceIn(0, 255)
            val outB = ((1f - (1f - bb) * (1f - addB)) * 255f).roundToInt().coerceIn(0, 255)
            out[i] = a or (outR shl 16) or (outG shl 8) or outB
        }
        return out
    }

    private fun applyChromaticGlitchPass(pix: IntArray, w: Int, h: Int, amount: Float): IntArray {
        val gAmt = amount.coerceIn(0f, 1f)
        val out = IntArray(pix.size)
        val sliceH = (h / 18).coerceIn(2, 24)
        val maxShift = (2 + gAmt * (w * 0.045f)).roundToInt().coerceAtLeast(2)
        val rgbSplit = (1 + gAmt * (w * 0.024f)).roundToInt().coerceAtLeast(1)

        for (y in 0 until h) {
            val band = y / sliceH
            var hash = (band * 2654435761L.toInt()) xor 0x3A5B7C9D
            hash = (hash xor (hash ushr 15)) * 0x45D9F3B
            val trigger = (hash and 0xFF) / 255f
            val rowShift = if (trigger > (1f - gAmt * 0.72f)) {
                (((hash ushr 8) and 0xFF) - 128) * maxShift / 128
            } else 0
            val rowOff = y * w
            for (x in 0 until w) {
                val baseX = (x + rowShift).coerceIn(0, w - 1)
                val rx = (baseX + rgbSplit).coerceIn(0, w - 1)
                val bx = (baseX - rgbSplit).coerceIn(0, w - 1)
                val cBase = pix[rowOff + baseX]
                val a = cBase and 0xFF000000.toInt()
                val r = (pix[rowOff + rx] ushr 16) and 0xFF
                val g = (cBase ushr 8) and 0xFF
                val b = pix[rowOff + bx] and 0xFF
                out[rowOff + x] = a or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    internal fun applyDoubleExposurePixels(
        basePix: IntArray,
        overlayPix: IntArray,
        w: Int,
        h: Int,
        mode: DoubleExposureBlendMode,
        opacity: Float
    ): IntArray {
        val op = opacity.coerceIn(0f, 1f)
        if (op <= 0.005f || basePix.size < w * h || overlayPix.size < w * h) return basePix.copyOf()
        val out = IntArray(w * h)
        for (i in 0 until (w * h)) {
            val bc = basePix[i]
            val oc = overlayPix[i]
            val a = bc and 0xFF000000.toInt()
            val br = ((bc shr 16) and 0xFF) / 255f
            val bg = ((bc shr 8) and 0xFF) / 255f
            val bb = (bc and 0xFF) / 255f
            val or = ((oc shr 16) and 0xFF) / 255f
            val og = ((oc shr 8) and 0xFF) / 255f
            val ob = (oc and 0xFF) / 255f

            fun blendCh(b: Float, o: Float): Float = when (mode) {
                DoubleExposureBlendMode.SCREEN -> 1f - (1f - b) * (1f - o)
                DoubleExposureBlendMode.MULTIPLY -> b * o
                DoubleExposureBlendMode.LIGHTEN -> max(b, o)
                DoubleExposureBlendMode.OVERLAY -> if (b < 0.5f) 2f * b * o else 1f - 2f * (1f - b) * (1f - o)
            }

            val rr = ((br + (blendCh(br, or) - br) * op) * 255f).roundToInt().coerceIn(0, 255)
            val rg = ((bg + (blendCh(bg, og) - bg) * op) * 255f).roundToInt().coerceIn(0, 255)
            val rb = ((bb + (blendCh(bb, ob) - bb) * op) * 255f).roundToInt().coerceIn(0, 255)
            out[i] = a or (rr shl 16) or (rg shl 8) or rb
        }
        return out
    }

    fun applyDoubleExposure(
        base: Bitmap,
        overlay: Bitmap,
        mode: DoubleExposureBlendMode,
        opacity: Float,
        scale: Float = 1f
    ): Bitmap {
        val op = opacity.coerceIn(0f, 1f)
        if (op <= 0.005f) return base
        val w = base.width
        val h = base.height
        val scaledOverlay = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(scaledOverlay)
        val s = scale.coerceIn(0.4f, 2.5f)
        val aspectBase = w.toFloat() / h.coerceAtLeast(1)
        val aspectOver = overlay.width.toFloat() / overlay.height.coerceAtLeast(1)
        val fitScale = if (aspectOver > aspectBase) h.toFloat() / overlay.height else w.toFloat() / overlay.width
        val drawW = overlay.width * fitScale * s
        val drawH = overlay.height * fitScale * s
        val left = (w - drawW) * 0.5f
        val top = (h - drawH) * 0.5f
        c.drawBitmap(overlay, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))

        val basePix = IntArray(w * h)
        val overPix = IntArray(w * h)
        base.getPixels(basePix, 0, w, 0, 0, w, h)
        scaledOverlay.getPixels(overPix, 0, w, 0, 0, w, h)
        val blended = applyDoubleExposurePixels(basePix, overPix, w, h, mode, op)
        return Bitmap.createBitmap(blended, w, h, Bitmap.Config.ARGB_8888)
    }

    internal fun computeRgbHistogramPixels(pix: IntArray, bins: Int = 48): List<List<Float>> {
        val bCount = bins.coerceIn(16, 128)
        if (pix.isEmpty()) return List(4) { List(bCount) { 0f } }
        val lumaBins = IntArray(bCount)
        val rBins = IntArray(bCount)
        val gBins = IntArray(bCount)
        val bBins = IntArray(bCount)
        val step = (pix.size / 16000).coerceAtLeast(1)
        var i = 0
        while (i < pix.size) {
            val c = pix[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val lum = (0.299f * r + 0.587f * g + 0.114f * b).roundToInt().coerceIn(0, 255)
            lumaBins[(lum * (bCount - 1)) / 255]++
            rBins[(r * (bCount - 1)) / 255]++
            gBins[(g * (bCount - 1)) / 255]++
            bBins[(b * (bCount - 1)) / 255]++
            i += step
        }
        val maxVal = maxOf(
            lumaBins.maxOrNull() ?: 1,
            rBins.maxOrNull() ?: 1,
            gBins.maxOrNull() ?: 1,
            bBins.maxOrNull() ?: 1
        ).coerceAtLeast(1).toFloat()
        return listOf(
            lumaBins.map { (it / maxVal).coerceIn(0f, 1f) },
            rBins.map { (it / maxVal).coerceIn(0f, 1f) },
            gBins.map { (it / maxVal).coerceIn(0f, 1f) },
            bBins.map { (it / maxVal).coerceIn(0f, 1f) }
        )
    }

    fun computeRgbHistogram(src: Bitmap, bins: Int = 48): List<List<Float>> {
        val sampleW = src.width.coerceAtMost(240)
        val sampleH = ((src.height * sampleW) / src.width.coerceAtLeast(1)).coerceAtLeast(1)
        val scaled = if (src.width > sampleW) Bitmap.createScaledBitmap(src, sampleW, sampleH, false) else src
        val pix = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pix, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        return computeRgbHistogramPixels(pix, bins)
    }

    fun composeBeforeAfterCard(beforeBmp: Bitmap, afterBmp: Bitmap): Bitmap {
        val h = afterBmp.height.coerceAtLeast(240)
        val eachW = ((afterBmp.width.toFloat() / afterBmp.height.coerceAtLeast(1)) * h).roundToInt().coerceAtLeast(180)
        val gap = (eachW * 0.012f).roundToInt().coerceAtLeast(4)
        val totalW = eachW * 2 + gap
        val out = Bitmap.createBitmap(totalW, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(8, 12, 22))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(beforeBmp, null, RectF(0f, 0f, eachW.toFloat(), h.toFloat()), paint)
        canvas.drawBitmap(afterBmp, null, RectF((eachW + gap).toFloat(), 0f, totalW.toFloat(), h.toFloat()), paint)

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(180, 6, 12, 22) }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (h * 0.032f).coerceIn(22f, 52f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val pad = textPaint.textSize * 0.55f
        val bh = textPaint.textSize * 1.65f
        canvas.drawRoundRect(RectF(pad, pad, pad + textPaint.measureText("BEFORE") + pad * 1.4f, pad + bh), 14f, 14f, badgePaint)
        canvas.drawText("BEFORE", pad * 1.7f, pad + textPaint.textSize * 1.15f, textPaint)

        val afterLeft = eachW + gap + pad
        canvas.drawRoundRect(RectF(afterLeft, pad, afterLeft + textPaint.measureText("AFTER") + pad * 1.4f, pad + bh), 14f, 14f, badgePaint)
        textPaint.color = Color.rgb(56, 189, 248)
        canvas.drawText("AFTER", afterLeft + pad * 0.7f, pad + textPaint.textSize * 1.15f, textPaint)
        return out
    }

    private fun applyDenoisePass(pix: IntArray, w: Int, h: Int, strength: Float): IntArray {
        val out = IntArray(pix.size)
        val radius = if (strength > 0.55f) 2 else 1
        val sigmaColor = 14f + strength * 48f
        val invSigmaSq = 1f / (sigmaColor * sigmaColor)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val c = pix[rowOff + x]
                val a = c and 0xFF000000.toInt()
                val cr = (c shr 16) and 0xFF
                val cg = (c shr 8) and 0xFF
                val cb = c and 0xFF

                var sumW = 1f
                var sumR = cr.toFloat()
                var sumG = cg.toFloat()
                var sumB = cb.toFloat()

                for (dy in -radius..radius) {
                    val ny = (y + dy).coerceIn(0, h - 1)
                    val nRow = ny * w
                    for (dx in -radius..radius) {
                        if (dx == 0 && dy == 0) continue
                        val nx = (x + dx).coerceIn(0, w - 1)
                        val nc = pix[nRow + nx]
                        val dr = ((nc shr 16) and 0xFF) - cr
                        val dg = ((nc shr 8) and 0xFF) - cg
                        val db = (nc and 0xFF) - cb
                        val colorDistSq = (dr * dr + dg * dg + db * db).toFloat()
                        val spatialW = if (dx * dx + dy * dy <= 2) 1f else 0.5f
                        val weight = spatialW / (1f + colorDistSq * invSigmaSq)
                        sumW += weight
                        sumR += ((nc shr 16) and 0xFF) * weight
                        sumG += ((nc shr 8) and 0xFF) * weight
                        sumB += (nc and 0xFF) * weight
                    }
                }
                val r = (sumR / sumW).roundToInt().coerceIn(0, 255)
                val g = (sumG / sumW).roundToInt().coerceIn(0, 255)
                val b = (sumB / sumW).roundToInt().coerceIn(0, 255)
                out[rowOff + x] = a or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun applyDispersionPass(
        pix: IntArray,
        w: Int,
        h: Int,
        intensity: Float,
        hueShiftNorm: Float,
        sizeNorm: Float
    ): IntArray {
        val out = IntArray(pix.size)
        val cx = (w - 1) * 0.5f
        val cy = (h - 1) * 0.5f
        val invHalfW = 1f / cx.coerceAtLeast(1f)
        val invHalfH = 1f / cy.coerceAtLeast(1f)
        val maxShiftPx = 2f + sizeNorm * (min(w, h) * 0.036f).coerceAtLeast(4f)
        val hueRad = hueShiftNorm * PI.toFloat()
        val shiftScaleR = cos(hueRad.toDouble()).toFloat()
        val shiftScaleG = cos(hueRad.toDouble() + 2.0 * PI / 3.0).toFloat()
        val shiftScaleB = cos(hueRad.toDouble() + 4.0 * PI / 3.0).toFloat()
        val maxX = w - 1
        val maxY = h - 1

        for (y in 0 until h) {
            val ny = (y - cy) * invHalfH
            val rowOff = y * w
            for (x in 0 until w) {
                val nx = (x - cx) * invHalfW
                val dist = hypot(nx, ny).coerceIn(0f, 1.42f)
                val mag = dist * dist * maxShiftPx
                val dirX: Float
                val dirY: Float
                if (dist > 1e-4f) {
                    dirX = nx / dist
                    dirY = ny / dist
                } else {
                    dirX = 0f
                    dirY = 0f
                }

                val orig = pix[rowOff + x]
                val a = orig and 0xFF000000.toInt()
                val oR = (orig shr 16) and 0xFF
                val oG = (orig shr 8) and 0xFF
                val oB = orig and 0xFF

                val sR = sampleChannelBilinear(pix, w, maxX, maxY, x + dirX * mag * shiftScaleR, y + dirY * mag * shiftScaleR, 16)
                val sG = sampleChannelBilinear(pix, w, maxX, maxY, x + dirX * mag * shiftScaleG, y + dirY * mag * shiftScaleG, 8)
                val sB = sampleChannelBilinear(pix, w, maxX, maxY, x + dirX * mag * shiftScaleB, y + dirY * mag * shiftScaleB, 0)

                val ir = (oR + (sR - oR) * intensity).roundToInt().coerceIn(0, 255)
                val ig = (oG + (sG - oG) * intensity).roundToInt().coerceIn(0, 255)
                val ib = (oB + (sB - oB) * intensity).roundToInt().coerceIn(0, 255)
                out[rowOff + x] = a or (ir shl 16) or (ig shl 8) or ib
            }
        }
        return out
    }

    private fun sampleChannelBilinear(
        pix: IntArray,
        w: Int,
        maxX: Int,
        maxY: Int,
        fxPos: Float,
        fyPos: Float,
        shiftBits: Int
    ): Float {
        val x0 = fxPos.toInt().coerceIn(0, maxX)
        val y0 = fyPos.toInt().coerceIn(0, maxY)
        val x1 = (x0 + 1).coerceAtMost(maxX)
        val y1 = (y0 + 1).coerceAtMost(maxY)
        val tx = (fxPos - x0).coerceIn(0f, 1f)
        val ty = (fyPos - y0).coerceIn(0f, 1f)
        val c00 = (pix[y0 * w + x0] shr shiftBits) and 0xFF
        val c10 = (pix[y0 * w + x1] shr shiftBits) and 0xFF
        val c01 = (pix[y1 * w + x0] shr shiftBits) and 0xFF
        val c11 = (pix[y1 * w + x1] shr shiftBits) and 0xFF
        val top = c00 + (c10 - c00) * tx
        val bot = c01 + (c11 - c01) * tx
        return top + (bot - top) * ty
    }

    private fun boxBlurRgbSeparable(pix: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val r = radius.coerceAtLeast(1)
        val kSize = 2 * r + 1
        val horiz = IntArray(w * h)
        // Horizontal sliding window
        for (y in 0 until h) {
            val rowOff = y * w
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (k in -r..r) {
                val c = pix[rowOff + k.coerceIn(0, w - 1)]
                sumR += (c shr 16) and 0xFF
                sumG += (c shr 8) and 0xFF
                sumB += c and 0xFF
            }
            for (x in 0 until w) {
                horiz[rowOff + x] = ((sumR / kSize) shl 16) or ((sumG / kSize) shl 8) or (sumB / kSize)
                val subC = pix[rowOff + (x - r).coerceIn(0, w - 1)]
                val addC = pix[rowOff + (x + r + 1).coerceIn(0, w - 1)]
                sumR += ((addC shr 16) and 0xFF) - ((subC shr 16) and 0xFF)
                sumG += ((addC shr 8) and 0xFF) - ((subC shr 8) and 0xFF)
                sumB += (addC and 0xFF) - (subC and 0xFF)
            }
        }
        // Vertical sliding window
        val out = IntArray(w * h)
        for (x in 0 until w) {
            var sumR = 0
            var sumG = 0
            var sumB = 0
            for (k in -r..r) {
                val c = horiz[k.coerceIn(0, h - 1) * w + x]
                sumR += (c shr 16) and 0xFF
                sumG += (c shr 8) and 0xFF
                sumB += c and 0xFF
            }
            for (y in 0 until h) {
                out[y * w + x] = ((sumR / kSize) shl 16) or ((sumG / kSize) shl 8) or (sumB / kSize)
                val subC = horiz[(y - r).coerceIn(0, h - 1) * w + x]
                val addC = horiz[(y + r + 1).coerceIn(0, h - 1) * w + x]
                sumR += ((addC shr 16) and 0xFF) - ((subC shr 16) and 0xFF)
                sumG += ((addC shr 8) and 0xFF) - ((subC shr 8) and 0xFF)
                sumB += (addC and 0xFF) - (subC and 0xFF)
            }
        }
        return out
    }

    internal fun buildToneCurveLut(pointsY: List<Float>): FloatArray {
        val ky = FloatArray(5) { idx ->
            pointsY.getOrElse(idx) { idx * 0.25f }.coerceIn(0f, 1f)
        }
        val d = FloatArray(5)
        val dx = 0.25f
        d[0] = (ky[1] - ky[0]) / dx
        d[4] = (ky[4] - ky[3]) / dx
        for (i in 1..3) {
            val sPrev = (ky[i] - ky[i - 1]) / dx
            val sNext = (ky[i + 1] - ky[i]) / dx
            d[i] = if (sPrev * sNext <= 0f) 0f else (sPrev + sNext) * 0.5f
        }
        val lut = FloatArray(256)
        for (i in 0..255) {
            val x = i / 255f
            val seg = (x / dx).toInt().coerceIn(0, 3)
            val t = ((x - seg * dx) / dx).coerceIn(0f, 1f)
            val t2 = t * t
            val t3 = t2 * t
            val h00 = 2f * t3 - 3f * t2 + 1f
            val h10 = t3 - 2f * t2 + t
            val h01 = -2f * t3 + 3f * t2
            val h11 = t3 - t2
            val yVal = h00 * ky[seg] + h10 * dx * d[seg] + h01 * ky[seg + 1] + h11 * dx * d[seg + 1]
            lut[i] = (yVal.coerceIn(0f, 1f)) * 255f
        }
        return lut
    }

    internal fun buildToneCurveLut(shadows: Float, midtones: Float, highlights: Float): FloatArray =
        buildToneCurveLut(
            listOf(
                0f,
                (0.25f + shadows.coerceIn(-1f, 1f) * 0.20f).coerceIn(0.02f, 0.96f),
                (0.50f + midtones.coerceIn(-1f, 1f) * 0.24f).coerceIn(0.04f, 0.96f),
                (0.75f + highlights.coerceIn(-1f, 1f) * 0.20f).coerceIn(0.04f, 0.98f),
                1f
            )
        )

    private fun composeCurveLuts(masterLut: FloatArray, channelLut: FloatArray): FloatArray {
        val composed = FloatArray(256)
        for (i in 0..255) {
            composed[i] = sampleCurveLut(channelLut, masterLut[i])
        }
        return composed
    }

    private fun sampleCurveLut(lut: FloatArray, v: Float): Float {
        val clamped = v.coerceIn(0f, 255f)
        val idx0 = clamped.toInt().coerceIn(0, 255)
        val idx1 = (idx0 + 1).coerceAtMost(255)
        val frac = clamped - idx0
        return lut[idx0] + (lut[idx1] - lut[idx0]) * frac
    }

    private fun applyHslBandShift(
        rgb: FloatArray,
        hueShifts: List<Float>,
        satShifts: List<Float>,
        lumShifts: List<Float>
    ) {
        val r = rgb[0]
        val g = rgb[1]
        val b = rgb[2]
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        if (delta < 1e-4f) return

        var l = (maxC + minC) * 0.5f
        var s = if (l < 0.5f) delta / (maxC + minC).coerceAtLeast(1e-5f) else delta / (2f - maxC - minC).coerceAtLeast(1e-5f)
        var h = when (maxC) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        if (h < 0f) h += 360f

        val bands = HslColorBand.entries
        val nBands = bands.size
        var loIdx = nBands - 1
        for (idx in bands.indices) {
            if (bands[idx].centerDeg <= h) loIdx = idx
        }
        val hiIdx = (loIdx + 1) % nBands
        val loDeg = bands[loIdx].centerDeg
        val hiDeg = if (hiIdx == 0) 360f else bands[hiIdx].centerDeg
        val hWrapped = if (h < loDeg) h + 360f else h
        val t = ((hWrapped - loDeg) / (hiDeg - loDeg).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val satGate = (s / 0.12f).coerceIn(0f, 1f)

        val dHue = (hueShifts.getOrElse(loIdx) { 0f } * (1f - t) + hueShifts.getOrElse(hiIdx) { 0f } * t) * satGate
        val dSat = (satShifts.getOrElse(loIdx) { 0f } * (1f - t) + satShifts.getOrElse(hiIdx) { 0f } * t) * satGate
        val dLum = (lumShifts.getOrElse(loIdx) { 0f } * (1f - t) + lumShifts.getOrElse(hiIdx) { 0f } * t) * satGate

        if (abs(dHue) < 1e-4f && abs(dSat) < 1e-4f && abs(dLum) < 1e-4f) return

        h = (h + dHue * 36f + 360f) % 360f
        s = if (dSat < 0f) (s * (1f + dSat)).coerceIn(0f, 1f) else (s + dSat * (1f - s) * 0.9f).coerceIn(0f, 1f)
        l = (l + dLum * 0.32f * (1f - abs(2f * l - 1f) * 0.35f)).coerceIn(0f, 1f)

        // HSL -> RGB
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c * 0.5f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        rgb[0] = (r1 + m).coerceIn(0f, 1f)
        rgb[1] = (g1 + m).coerceIn(0f, 1f)
        rgb[2] = (b1 + m).coerceIn(0f, 1f)
    }

    internal data class TransformedPixelBuffer(
        val pixels: IntArray,
        val width: Int,
        val height: Int
    )

    internal fun transformGeometryPixels(
        srcPixels: IntArray,
        srcWidth: Int,
        srcHeight: Int,
        rotate90Steps: Int = 0,
        flipHorizontal: Boolean = false,
        flipVertical: Boolean = false,
        angleDeg: Float = 0f,
        tiltHorizontalDeg: Float = 0f,
        tiltVerticalDeg: Float = 0f,
        distortQuad: DistortQuad = DistortQuad()
    ): TransformedPixelBuffer {
        if (srcWidth <= 0 || srcHeight <= 0 || srcPixels.size < srcWidth * srcHeight) {
            return TransformedPixelBuffer(srcPixels, srcWidth, srcHeight)
        }
        val steps = ((rotate90Steps % 4) + 4) % 4
        val cleanZ = angleDeg.coerceIn(-45f, 45f)
        val cleanH = tiltHorizontalDeg.coerceIn(-35f, 35f)
        val cleanV = tiltVerticalDeg.coerceIn(-35f, 35f)

        val hasDiscrete = steps != 0 || flipHorizontal || flipVertical
        val hasContinuous = abs(cleanZ) >= 0.05f || abs(cleanH) >= 0.05f || abs(cleanV) >= 0.05f
        val hasDistort = !distortQuad.isIdentity
        if (!hasDiscrete && !hasContinuous && !hasDistort) {
            return TransformedPixelBuffer(srcPixels, srcWidth, srcHeight)
        }

        val baseW = if (steps % 2 == 1) srcHeight else srcWidth
        val baseH = if (steps % 2 == 1) srcWidth else srcHeight
        val basePixels = if (hasDiscrete) {
            IntArray(baseW * baseH).also { out ->
                for (by in 0 until baseH) {
                    val ry = if (flipVertical) baseH - 1 - by else by
                    val rowOff = by * baseW
                    for (bx in 0 until baseW) {
                        val rx = if (flipHorizontal) baseW - 1 - bx else bx
                        val sx: Int
                        val sy: Int
                        when (steps) {
                            1 -> {
                                sx = ry
                                sy = srcHeight - 1 - rx
                            }
                            2 -> {
                                sx = srcWidth - 1 - rx
                                sy = srcHeight - 1 - ry
                            }
                            3 -> {
                                sx = srcWidth - 1 - ry
                                sy = rx
                            }
                            else -> {
                                sx = rx
                                sy = ry
                            }
                        }
                        out[rowOff + bx] = srcPixels[sy * srcWidth + sx]
                    }
                }
            }
        } else {
            srcPixels
        }

        var curBuffer = if (!hasContinuous || baseW < 2 || baseH < 2) {
            TransformedPixelBuffer(basePixels, baseW, baseH)
        } else {
            null
        }

        if (curBuffer == null) {
            val radZ = Math.toRadians(cleanZ.toDouble())
            val radH = Math.toRadians(cleanH.toDouble())
            val radV = Math.toRadians(cleanV.toDouble())
            val ch = cos(radH)
            val sh = sin(radH)
            val cv = cos(radV)
            val sv = sin(radV)
            val cz = cos(radZ)
            val sz = sin(radZ)

            // M = Rx(v) * Ry(h) applied to plane points (X, Y, 0)
            val m00 = ch
            val m01 = 0.0
            val m10 = sh * sv
            val m11 = cv
            val m20 = sh * cv
            val m21 = -sv

            // R = Rz(z) * M
            val r00 = cz * m00 - sz * m10
            val r01 = cz * m01 - sz * m11
            val r10 = sz * m00 + cz * m10
            val r11 = sz * m01 + cz * m11
            val r20 = m20
            val r21 = m21

            val f = max(baseW, baseH).toDouble() * 1.6
            val h00 = f * r00
            val h01 = f * r01
            val h10 = f * r10
            val h11 = f * r11
            val h20 = r20
            val h21 = r21

            val cx = (baseW - 1) * 0.5
            val cy = (baseH - 1) * 0.5

            val cornerX = doubleArrayOf(-cx, cx, cx, -cx)
            val cornerY = doubleArrayOf(-cy, -cy, cy, cy)
            val projX = DoubleArray(4)
            val projY = DoubleArray(4)
            for (i in 0..3) {
                val sx = cornerX[i]
                val sy = cornerY[i]
                val w = (h20 * sx + h21 * sy + f).coerceAtLeast(1e-4)
                projX[i] = (h00 * sx + h01 * sy) / w
                projY[i] = (h10 * sx + h11 * sy) / w
            }

            var minS = 1.0
            for (j in 0..3) {
                val dx = cornerX[j]
                val dy = cornerY[j]
                for (i in 0..3) {
                    val ni = (i + 1) and 3
                    val q0x = projX[i]
                    val q0y = projY[i]
                    val ex = projX[ni] - q0x
                    val ey = projY[ni] - q0y
                    val denom = dx * ey - dy * ex
                    if (abs(denom) > 1e-9) {
                        val s = (q0x * ey - q0y * ex) / denom
                        if (s > 0.0 && s < minS) {
                            minS = s
                        }
                    }
                }
            }
            val sampleScale = (minS * 0.998).coerceIn(0.05, 1.0)

            val detSub = h00 * h11 - h01 * h10
            val det = f * detSub
            if (abs(det) < 1e-9) {
                curBuffer = TransformedPixelBuffer(basePixels, baseW, baseH)
            } else {
                val invDet = 1.0 / det
                val i00 = (h11 * f) * invDet
                val i01 = (-h01 * f) * invDet
                val i10 = (-h10 * f) * invDet
                val i11 = (h00 * f) * invDet
                val i20 = (h10 * h21 - h11 * h20) * invDet
                val i21 = (h01 * h20 - h00 * h21) * invDet
                val i22 = detSub * invDet

                val out = IntArray(baseW * baseH)
                for (oy in 0 until baseH) {
                    val v = (oy - cy) * sampleScale
                    val basePx = i01 * v
                    val basePy = i11 * v
                    val basePw = i21 * v + i22
                    val rowOff = oy * baseW
                    for (ox in 0 until baseW) {
                        val u = (ox - cx) * sampleScale
                        val pw = i20 * u + basePw
                        val sx = if (abs(pw) > 1e-9) ((i00 * u + basePx) / pw) + cx else ox.toDouble()
                        val sy = if (abs(pw) > 1e-9) ((i10 * u + basePy) / pw) + cy else oy.toDouble()
                        out[rowOff + ox] = sampleBilinearRgba(basePixels, baseW, baseH, sx, sy)
                    }
                }
                curBuffer = TransformedPixelBuffer(out, baseW, baseH)
            }
        }

        if (hasDistort && curBuffer.width >= 2 && curBuffer.height >= 2) {
            val distorted = applyQuadDistortPixels(curBuffer.pixels, curBuffer.width, curBuffer.height, distortQuad)
            return TransformedPixelBuffer(distorted, curBuffer.width, curBuffer.height)
        }
        return curBuffer
    }

    private fun sampleBilinearRgba(pix: IntArray, w: Int, h: Int, sx: Double, sy: Double): Int {
        val maxX = w - 1
        val maxY = h - 1
        val x0 = sx.toInt().coerceIn(0, maxX)
        val y0 = sy.toInt().coerceIn(0, maxY)
        val x1 = (x0 + 1).coerceAtMost(maxX)
        val y1 = (y0 + 1).coerceAtMost(maxY)
        val fx = (sx - x0).toFloat().coerceIn(0f, 1f)
        val fy = (sy - y0).toFloat().coerceIn(0f, 1f)
        val w00 = (1f - fx) * (1f - fy)
        val w10 = fx * (1f - fy)
        val w01 = (1f - fx) * fy
        val w11 = fx * fy

        val c00 = pix[y0 * w + x0]
        val c10 = pix[y0 * w + x1]
        val c01 = pix[y1 * w + x0]
        val c11 = pix[y1 * w + x1]

        val a = (((c00 ushr 24) and 0xFF) * w00 + ((c10 ushr 24) and 0xFF) * w10 +
            ((c01 ushr 24) and 0xFF) * w01 + ((c11 ushr 24) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val r = (((c00 ushr 16) and 0xFF) * w00 + ((c10 ushr 16) and 0xFF) * w10 +
            ((c01 ushr 16) and 0xFF) * w01 + ((c11 ushr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val g = (((c00 ushr 8) and 0xFF) * w00 + ((c10 ushr 8) and 0xFF) * w10 +
            ((c01 ushr 8) and 0xFF) * w01 + ((c11 ushr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
        val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 +
            (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)

        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun applyQuadDistortPixels(pix: IntArray, w: Int, h: Int, quad: DistortQuad): IntArray {
        val x0 = quad.tlX.toDouble()
        val y0 = quad.tlY.toDouble()
        val x1 = quad.trX.toDouble()
        val y1 = quad.trY.toDouble()
        val x2 = quad.brX.toDouble()
        val y2 = quad.brY.toDouble()
        val x3 = quad.blX.toDouble()
        val y3 = quad.blY.toDouble()

        val dx1 = x1 - x2
        val dx2 = x3 - x2
        val sx = x0 - x1 + x2 - x3
        val dy1 = y1 - y2
        val dy2 = y3 - y2
        val sy = y0 - y1 + y2 - y3

        val g: Double
        val hh: Double
        val detQuad = dx1 * dy2 - dx2 * dy1
        if (abs(sx) < 1e-8 && abs(sy) < 1e-8) {
            g = 0.0
            hh = 0.0
        } else if (abs(detQuad) < 1e-9) {
            return pix.copyOf()
        } else {
            g = (sx * dy2 - dx2 * sy) / detQuad
            hh = (dx1 * sy - sx * dy1) / detQuad
        }

        val a = x1 - x0 + g * x1
        val b = x3 - x0 + hh * x3
        val c = x0
        val d = y1 - y0 + g * y1
        val e = y3 - y0 + hh * y3
        val f = y0

        // Invert M = [[a, b, c], [d, e, f], [g, hh, 1]] via cofactor transpose
        val c00 = e - hh * f
        val c01 = -(d - g * f)
        val c02 = d * hh - e * g
        val detM = a * c00 + b * c01 + c * c02
        if (abs(detM) < 1e-10) return pix.copyOf()

        val invDet = 1.0 / detM
        val i00 = c00 * invDet
        val i01 = (c * hh - b) * invDet
        val i02 = (b * f - c * e) * invDet
        val i10 = c01 * invDet
        val i11 = (a - c * g) * invDet
        val i12 = (c * d - a * f) * invDet
        val i20 = c02 * invDet
        val i21 = (b * g - a * hh) * invDet
        val i22 = (a * e - b * d) * invDet

        val maxX = (w - 1).toDouble()
        val maxY = (h - 1).toDouble()
        val edgeFeatherX = (1.25 / maxX.coerceAtLeast(1.0)).toFloat()
        val edgeFeatherY = (1.25 / maxY.coerceAtLeast(1.0)).toFloat()
        val out = IntArray(w * h)
        for (oy in 0 until h) {
            val ny = oy / maxY
            val baseU = i01 * ny + i02
            val baseV = i11 * ny + i12
            val baseW = i21 * ny + i22
            val rowOff = oy * w
            for (ox in 0 until w) {
                val nx = ox / maxX
                val pw = i20 * nx + baseW
                if (abs(pw) < 1e-9) continue
                val u = (i00 * nx + baseU) / pw
                val v = (i10 * nx + baseV) / pw
                if (u < -edgeFeatherX || u > 1.0 + edgeFeatherX || v < -edgeFeatherY || v > 1.0 + edgeFeatherY) {
                    continue
                }
                val sampled = sampleBilinearRgba(pix, w, h, u * maxX, v * maxY)
                if (u in 0.0..1.0 && v in 0.0..1.0) {
                    out[rowOff + ox] = sampled
                } else {
                    val ax = (1.0 - (if (u < 0.0) -u / edgeFeatherX else (u - 1.0) / edgeFeatherX)).coerceIn(0.0, 1.0)
                    val ay = (1.0 - (if (v < 0.0) -v / edgeFeatherY else (v - 1.0) / edgeFeatherY)).coerceIn(0.0, 1.0)
                    val origA = (sampled ushr 24) and 0xFF
                    val aa = (origA * min(ax, ay)).roundToInt().coerceIn(0, 255)
                    out[rowOff + ox] = (aa shl 24) or (sampled and 0x00FFFFFF)
                }
            }
        }
        return out
    }

    fun applyCropGeometry(
        src: Bitmap,
        rotate90Steps: Int = 0,
        flipHorizontal: Boolean = false,
        flipVertical: Boolean = false,
        angleDeg: Float = 0f,
        tiltHorizontalDeg: Float = 0f,
        tiltVerticalDeg: Float = 0f,
        distortQuad: DistortQuad = DistortQuad(),
        cropRatio: CropRatioPreset = CropRatioPreset.ORIGINAL
    ): Bitmap {
        val steps = ((rotate90Steps % 4) + 4) % 4
        val hasGeometry = steps != 0 || flipHorizontal || flipVertical ||
            abs(angleDeg) >= 0.05f || abs(tiltHorizontalDeg) >= 0.05f || abs(tiltVerticalDeg) >= 0.05f ||
            !distortQuad.isIdentity
        val working = if (hasGeometry) {
            val safeSrc = if (src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, false)
            val srcPixels = IntArray(safeSrc.width * safeSrc.height)
            safeSrc.getPixels(srcPixels, 0, safeSrc.width, 0, 0, safeSrc.width, safeSrc.height)
            val transformed = transformGeometryPixels(
                srcPixels = srcPixels,
                srcWidth = safeSrc.width,
                srcHeight = safeSrc.height,
                rotate90Steps = steps,
                flipHorizontal = flipHorizontal,
                flipVertical = flipVertical,
                angleDeg = angleDeg,
                tiltHorizontalDeg = tiltHorizontalDeg,
                tiltVerticalDeg = tiltVerticalDeg,
                distortQuad = distortQuad
            )
            Bitmap.createBitmap(
                transformed.pixels,
                transformed.width,
                transformed.height,
                Bitmap.Config.ARGB_8888
            )
        } else {
            src
        }

        val targetRatio = cropRatio.ratio ?: return working
        val w = working.width
        val h = working.height
        val curRatio = w.toFloat() / h.coerceAtLeast(1)
        if (abs(curRatio - targetRatio) < 0.01f) return working

        val (cropW, cropH) = if (curRatio > targetRatio) {
            (h * targetRatio).roundToInt().coerceIn(16, w) to h
        } else {
            w to (w / targetRatio).roundToInt().coerceIn(16, h)
        }
        val ox = ((w - cropW) / 2).coerceAtLeast(0)
        val oy = ((h - cropH) / 2).coerceAtLeast(0)
        return Bitmap.createBitmap(working, ox, oy, cropW, cropH)
    }

    fun rotateAndCropBitmap(
        src: Bitmap,
        angleDeg: Float,
        cropRatio: CropRatioPreset
    ): Bitmap = applyCropGeometry(
        src = src,
        angleDeg = angleDeg,
        cropRatio = cropRatio
    )

    internal fun computeCropPixelsRect(
        bmpW: Int,
        bmpH: Int,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): IntArray {
        val safeW = bmpW.coerceAtLeast(16)
        val safeH = bmpH.coerceAtLeast(16)
        val l = leftFrac.coerceIn(0f, 0.92f)
        val t = topFrac.coerceIn(0f, 0.92f)
        val r = rightFrac.coerceIn(l + 0.08f, 1f)
        val b = bottomFrac.coerceIn(t + 0.08f, 1f)
        val px = (l * safeW).roundToInt().coerceIn(0, safeW - 16)
        val py = (t * safeH).roundToInt().coerceIn(0, safeH - 16)
        val pw = ((r - l) * safeW).roundToInt().coerceIn(16, safeW - px)
        val ph = ((b - t) * safeH).roundToInt().coerceIn(16, safeH - py)
        return intArrayOf(px, py, pw, ph)
    }

    fun cropNormalizedRect(
        src: Bitmap,
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float
    ): Bitmap {
        if (leftFrac <= 0.005f && topFrac <= 0.005f && rightFrac >= 0.995f && bottomFrac >= 0.995f) {
            return src
        }
        val box = computeCropPixelsRect(src.width, src.height, leftFrac, topFrac, rightFrac, bottomFrac)
        return Bitmap.createBitmap(src, box[0], box[1], box[2], box[3])
    }

    internal fun computeAspectLockedNormalizedRect(
        bmpW: Int,
        bmpH: Int,
        targetRatio: Float?
    ): FloatArray {
        if (targetRatio == null || bmpW <= 0 || bmpH <= 0) {
            return floatArrayOf(0f, 0f, 1f, 1f)
        }
        val imgRatio = bmpW.toFloat() / bmpH.toFloat()
        return if (imgRatio > targetRatio) {
            val wFrac = (targetRatio / imgRatio).coerceIn(0.15f, 1f)
            val padX = (1f - wFrac) * 0.5f
            floatArrayOf(padX, 0f, 1f - padX, 1f)
        } else {
            val hFrac = (imgRatio / targetRatio).coerceIn(0.15f, 1f)
            val padY = (1f - hFrac) * 0.5f
            floatArrayOf(0f, padY, 1f, 1f - padY)
        }
    }

    fun applyWatermarkStamp(
        src: Bitmap,
        style: WatermarkStyle,
        exifSummary: String = "",
        tagline: String = "Shot on hkmtech"
    ): Bitmap {
        if (style == WatermarkStyle.OFF) return src
        val w = src.width
        val h = src.height
        val stampText = tagline.ifBlank { "Shot on hkmtech" }
        val dateText = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date())

        if (style == WatermarkStyle.MINIMAL) {
            val out = src.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(out)
            val textSize = (min(w, h) * 0.026f).coerceIn(18f, 64f)
            val pad = textSize * 0.7f
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                this.textSize = textSize
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setShadowLayer(4f, 0f, 2f, Color.argb(180, 0, 0, 0))
            }
            val bounds = Rect()
            labelPaint.getTextBounds(stampText, 0, stampText.length, bounds)
            val pillW = bounds.width() + pad * 2.2f
            val pillH = bounds.height() + pad * 1.3f
            val right = w - pad
            val bottom = h - pad
            val rect = RectF(right - pillW, bottom - pillH, right, bottom)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(135, 8, 13, 24)
            }
            canvas.drawRoundRect(rect, pillH * 0.45f, pillH * 0.45f, bgPaint)
            canvas.drawText(
                stampText,
                rect.left + pad * 1.1f,
                rect.centerY() + bounds.height() * 0.36f,
                labelPaint
            )
            return out
        }

        // CLEAN_BAR Leica/Flagship-style bottom EXIF frame
        val barH = (min(w, h) * 0.11f).roundToInt().coerceIn(72, 260)
        val out = Bitmap.createBitmap(w, h + barH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(src, 0f, 0f, null)

        val bgPaint = Paint().apply { color = Color.rgb(248, 249, 252) }
        canvas.drawRect(0f, h.toFloat(), w.toFloat(), (h + barH).toFloat(), bgPaint)

        val sidePad = (w * 0.04f).coerceAtLeast(24f)
        val brandSize = (barH * 0.30f).coerceIn(20f, 68f)
        val subSize = (barH * 0.21f).coerceIn(14f, 46f)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(14, 165, 233)
        }
        val dotR = brandSize * 0.34f
        canvas.drawCircle(sidePad + dotR, h + barH * 0.42f, dotR, accentPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 23, 42)
            textSize = brandSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(stampText, sidePad + dotR * 2.7f, h + barH * 0.49f, brandPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(100, 116, 139)
            textSize = subSize
        }
        val subLine = exifSummary.ifBlank { "${w}x${h} • $dateText" }
        canvas.drawText(subLine, sidePad + dotR * 2.7f, h + barH * 0.77f, subPaint)

        val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(51, 65, 85)
            textSize = subSize
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(dateText, w - sidePad, h + barH * 0.56f, rightPaint)
        return out
    }

    @SuppressLint("WrongConstant")
    suspend fun trimMp4Video(
        context: Context,
        inputUri: Uri,
        startMs: Long,
        endMs: Long
    ): Uri? = withContext(Dispatchers.IO) {
        if (endMs <= startMs + 250L) return@withContext null
        val tempOut = File(context.cacheDir, "hkmtech_trim_${System.currentTimeMillis()}.mp4")
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null

        val success = runCatching {
            extractor.setDataSource(context, inputUri, null)
            muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val trackMap = HashMap<Int, Int>()
            var rotation = 0
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    if (mime.startsWith("video/") && fmt.containsKey(MediaFormat.KEY_ROTATION)) {
                        rotation = fmt.getInteger(MediaFormat.KEY_ROTATION)
                    }
                    trackMap[i] = muxer!!.addTrack(fmt)
                    extractor.selectTrack(i)
                }
            }
            if (trackMap.isEmpty()) return@runCatching false

            muxer?.setOrientationHint(rotation)
            muxer?.start()

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var basePtsUs = -1L

            while (true) {
                val trackIdx = extractor.sampleTrackIndex
                if (trackIdx < 0) break
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val ptsUs = extractor.sampleTime
                if (ptsUs > endUs) break

                if (ptsUs >= startUs) {
                    if (basePtsUs < 0L) basePtsUs = ptsUs
                    val outTrack = trackMap[trackIdx]
                    if (outTrack != null) {
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = (ptsUs - basePtsUs).coerceAtLeast(0L)
                        info.flags = extractor.sampleFlags
                        muxer?.writeSampleData(outTrack, buffer, info)
                    }
                }
                extractor.advance()
            }
            basePtsUs >= 0L
        }.getOrDefault(false)

        runCatching { muxer?.stop(); muxer?.release() }
        runCatching { extractor.release() }

        if (!success || !tempOut.exists() || tempOut.length() == 0L) {
            tempOut.delete()
            return@withContext null
        }
        val uri = VideoMediaStoreUtils.saveMp4ToGallery(context, tempOut, "hkmtech_TRIM")
        tempOut.delete()
        uri
    }

    suspend fun extractVideoFrameToGallery(
        context: Context,
        videoUri: Uri,
        positionMs: Long,
        asHeic: Boolean
    ): Uri? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        val frame = runCatching {
            retriever.setDataSource(context, videoUri)
            retriever.getFrameAtTime(positionMs.coerceAtLeast(0L) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
        runCatching { retriever.release() }
        frame ?: return@withContext null

        if (asHeic) {
            val heic = HeicPhotoEncoder.saveBitmapAsHeicToGallery(context, frame, "hkmtech_FRAME")
            if (heic != null) return@withContext heic
        }

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "hkmtech_FRAME_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/hkmtech")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
        runCatching {
            resolver.openOutputStream(uri)?.use { stream ->
                frame.compress(Bitmap.CompressFormat.JPEG, 95, stream)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }.getOrNull()
    }

    fun queryAvailableStorageSummary(): String = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val availBytes = stat.availableBytes
        val availGb = availBytes / (1024.0 * 1024.0 * 1024.0)
        // Assume ~3 MB/sec (~180 MB/min) for high-quality video estimate
        val approxMinutes = (availBytes / (180L * 1024L * 1024L)).coerceAtLeast(0L)
        if (availGb >= 1.0) {
            String.format(Locale.US, "%.1f GB • ~%dm Video", availGb, approxMinutes)
        } else {
            val mb = availBytes / (1024L * 1024L)
            "${mb} MB • ~${approxMinutes}m"
        }
    }.getOrDefault("")

    internal fun applySkyReplacementPixels(
        pix: IntArray,
        w: Int,
        h: Int,
        skyStyle: SkyStyle,
        relightStrength: Float = 0.55f,
        subjectMask: FloatArray? = null
    ): IntArray {
        if (skyStyle == SkyStyle.OFF || w <= 2 || h <= 2 || pix.size < w * h) return pix.copyOf()

        // 1. Seed top-row sky pixels & flood downward within upper 76% frame excluding foreground subject
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var qHead = 0
        var qTail = 0
        val maxSkyY = ((h * 0.78f).roundToInt()).coerceIn(2, h - 1)

        for (x in 0 until w) {
            val idx = x
            val subj = subjectMask?.getOrNull(idx) ?: 0f
            if (subj >= 0.35f) continue
            val c = pix[idx]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val isSkySeed = luma >= 95f || (b >= r - 12 && b >= 65)
            if (isSkySeed) {
                visited[idx] = true
                queue[qTail++] = idx
            }
        }

        val dxArr = intArrayOf(1, -1, 0, 0)
        val dyArr = intArrayOf(0, 0, 1, -1)
        while (qHead < qTail) {
            val cur = queue[qHead++]
            val cx = cur % w
            val cy = cur / w
            val cc = pix[cur]
            val cr = (cc ushr 16) and 0xFF
            val cg = (cc ushr 8) and 0xFF
            val cb = cc and 0xFF
            val cLuma = 0.299f * cr + 0.587f * cg + 0.114f * cb

            for (d in 0..3) {
                val nx = cx + dxArr[d]
                val ny = cy + dyArr[d]
                if (nx < 0 || nx >= w || ny < 0 || ny >= maxSkyY) continue
                val nIdx = ny * w + nx
                if (visited[nIdx]) continue
                val subj = subjectMask?.getOrNull(nIdx) ?: 0f
                if (subj >= 0.35f) continue
                val nc = pix[nIdx]
                val nr = (nc ushr 16) and 0xFF
                val ng = (nc ushr 8) and 0xFF
                val nb = nc and 0xFF
                val nLuma = 0.299f * nr + 0.587f * ng + 0.114f * nb
                if (abs(nLuma - cLuma) < 28f && abs(nb - cb) < 34 && (nLuma >= 82f || nb >= nr - 14)) {
                    visited[nIdx] = true
                    queue[qTail++] = nIdx
                }
            }
        }

        // Soft 3px vertical feather along sky/horizon seam
        val skyAlpha = FloatArray(w * h)
        for (i in skyAlpha.indices) {
            if (visited[i]) skyAlpha[i] = 1f
        }
        for (y in 1 until h - 1) {
            val rowOff = y * w
            for (x in 1 until w - 1) {
                val idx = rowOff + x
                val avg = (skyAlpha[idx] * 2f + skyAlpha[idx - 1] + skyAlpha[idx + 1] +
                    skyAlpha[idx - w] + skyAlpha[idx + w]) / 6f
                skyAlpha[idx] = avg
            }
        }

        val relight = relightStrength.coerceIn(0f, 1f)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ty = (y.toFloat() / maxSkyY.coerceAtLeast(1)).coerceIn(0f, 1f)
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val c = pix[i]
                val a = c and 0xFF000000.toInt()
                val origR = ((c shr 16) and 0xFF).toFloat()
                val origG = ((c shr 8) and 0xFF).toFloat()
                val origB = (c and 0xFF).toFloat()

                val nx = x.toFloat() / w.coerceAtLeast(1)
                val cloudWave = (sin(nx * 9.0 + ty * 4.5) * 0.5 + cos(nx * 17.0 - ty * 7.0) * 0.5).toFloat()

                val (skyR, skyG, skyB) = when (skyStyle) {
                    SkyStyle.GOLDEN_SUNSET -> {
                        val sunGlow = (1f - hypot(nx - 0.65f, ty - 0.85f)).coerceIn(0f, 1f)
                        val r = (146f + ty * 104f + sunGlow * 36f + cloudWave * 10f).coerceIn(0f, 255f)
                        val g = (66f + ty * 98f + sunGlow * 42f + cloudWave * 8f).coerceIn(0f, 255f)
                        val b = (78f - ty * 28f + (1f - ty) * 20f).coerceIn(0f, 255f)
                        Triple(r, g, b)
                    }
                    SkyStyle.DEEP_AZURE -> {
                        val cloud = ((cloudWave + 0.35f) * 32f).coerceIn(0f, 45f)
                        val r = (24f + ty * 110f + cloud).coerceIn(0f, 255f)
                        val g = (92f + ty * 115f + cloud).coerceIn(0f, 255f)
                        val b = (210f + ty * 38f + cloud * 0.5f).coerceIn(0f, 255f)
                        Triple(r, g, b)
                    }
                    SkyStyle.DRAMATIC_STORM -> {
                        val r = (36f + ty * 68f + cloudWave * 18f).coerceIn(0f, 255f)
                        val g = (44f + ty * 78f + cloudWave * 18f).coerceIn(0f, 255f)
                        val b = (62f + ty * 92f + cloudWave * 20f).coerceIn(0f, 255f)
                        Triple(r, g, b)
                    }
                    SkyStyle.TWILIGHT_STARS -> {
                        var starHash = (x * 73856093 xor y * 19349663)
                        starHash = (starHash xor (starHash ushr 13)) * 1274126177
                        val starBoost = if ((starHash and 0xFFF) < 12 && ty < 0.72f) 180f else 0f
                        val r = (14f + ty * 90f + starBoost).coerceIn(0f, 255f)
                        val g = (20f + ty * 48f + starBoost).coerceIn(0f, 255f)
                        val b = (58f + ty * 92f + starBoost).coerceIn(0f, 255f)
                        Triple(r, g, b)
                    }
                    SkyStyle.OFF -> Triple(origR, origG, origB)
                }

                // Foreground color harmonization matching sky temperature
                val (fgR, fgG, fgB) = when (skyStyle) {
                    SkyStyle.GOLDEN_SUNSET -> Triple(
                        origR + 28f * relight,
                        origG + 10f * relight,
                        origB - 18f * relight
                    )
                    SkyStyle.DEEP_AZURE -> Triple(
                        origR - 8f * relight,
                        origG + 4f * relight,
                        origB + 16f * relight
                    )
                    SkyStyle.DRAMATIC_STORM -> Triple(
                        origR * (1f - 0.14f * relight) - 6f * relight,
                        origG * (1f - 0.12f * relight),
                        origB * (1f - 0.08f * relight) + 10f * relight
                    )
                    SkyStyle.TWILIGHT_STARS -> Triple(
                        origR * (1f - 0.24f * relight) + 6f * relight,
                        origG * (1f - 0.25f * relight),
                        origB * (1f - 0.16f * relight) + 18f * relight
                    )
                    SkyStyle.OFF -> Triple(origR, origG, origB)
                }

                val sm = skyAlpha[i].coerceIn(0f, 1f)
                val outR = (fgR * (1f - sm) + skyR * sm).roundToInt().coerceIn(0, 255)
                val outG = (fgG * (1f - sm) + skyG * sm).roundToInt().coerceIn(0, 255)
                val outB = (fgB * (1f - sm) + skyB * sm).roundToInt().coerceIn(0, 255)
                out[i] = a or (outR shl 16) or (outG shl 8) or outB
            }
        }
        return out
    }

    fun applySkyReplacement(
        src: Bitmap,
        skyStyle: SkyStyle,
        relightStrength: Float = 0.55f,
        subjectMask: FloatArray? = null
    ): Bitmap {
        if (skyStyle == SkyStyle.OFF) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val out = applySkyReplacementPixels(pix, w, h, skyStyle, relightStrength, subjectMask)
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * AI Color Match ("Steal the Look"): computes per-channel mean/std and 10%/50%/90% shadow-mid-highlight
     * quantiles from [refPix] and maps [srcPix] color grade onto the same tonal & chromatic distribution.
     */
    internal fun applyColorMatchPixels(
        srcPix: IntArray,
        w: Int,
        h: Int,
        refPix: IntArray,
        refW: Int,
        refH: Int,
        strength: Float = 0.85f
    ): IntArray {
        if (srcPix.isEmpty() || refPix.isEmpty() || w <= 0 || h <= 0 || refW <= 0 || refH <= 0) {
            return srcPix.copyOf()
        }
        val blend = strength.coerceIn(0f, 1f)
        if (blend < 0.01f) return srcPix.copyOf()

        fun statsFor(pix: IntArray): Array<FloatArray> {
            val hist = Array(3) { IntArray(256) }
            val step = max(1, pix.size / 16000)
            var count = 0
            for (i in pix.indices step step) {
                val c = pix[i]
                hist[0][(c ushr 16) and 0xFF]++
                hist[1][(c ushr 8) and 0xFF]++
                hist[2][c and 0xFF]++
                count++
            }
            val total = count.coerceAtLeast(1)
            return Array(3) { ch ->
                val targetP10 = (total * 0.10f).roundToInt()
                val targetP50 = (total * 0.50f).roundToInt()
                val targetP90 = (total * 0.90f).roundToInt()
                var acc = 0
                var p10 = 25f
                var p50 = 128f
                var p90 = 230f
                var got10 = false
                var got50 = false
                for (v in 0..255) {
                    acc += hist[ch][v]
                    if (!got10 && acc >= targetP10) {
                        p10 = v.toFloat(); got10 = true
                    }
                    if (!got50 && acc >= targetP50) {
                        p50 = v.toFloat(); got50 = true
                    }
                    if (acc >= targetP90) {
                        p90 = v.toFloat(); break
                    }
                }
                floatArrayOf(p10, p50, max(p10 + 12f, p90))
            }
        }

        val srcStats = statsFor(srcPix)
        val refStats = statsFor(refPix)

        val luts = Array(3) { ch ->
            val sp10 = srcStats[ch][0]; val sp50 = srcStats[ch][1]; val sp90 = srcStats[ch][2]
            val rp10 = refStats[ch][0]; val rp50 = refStats[ch][1]; val rp90 = refStats[ch][2]
            FloatArray(256) { v ->
                val vf = v.toFloat()
                val mapped = when {
                    vf <= sp10 -> {
                        val t = vf / max(1f, sp10)
                        rp10 * t
                    }
                    vf <= sp50 -> {
                        val t = (vf - sp10) / max(1f, sp50 - sp10)
                        rp10 + (rp50 - rp10) * t
                    }
                    vf <= sp90 -> {
                        val t = (vf - sp50) / max(1f, sp90 - sp50)
                        rp50 + (rp90 - rp50) * t
                    }
                    else -> {
                        val t = (vf - sp90) / max(1f, 255f - sp90)
                        rp90 + (255f - rp90) * t
                    }
                }
                (vf * (1f - blend) + mapped * blend).coerceIn(0f, 255f)
            }
        }

        val out = IntArray(srcPix.size)
        for (i in srcPix.indices) {
            val c = srcPix[i]
            val a = c and (0xFF shl 24)
            val r = luts[0][(c ushr 16) and 0xFF].roundToInt().coerceIn(0, 255)
            val g = luts[1][(c ushr 8) and 0xFF].roundToInt().coerceIn(0, 255)
            val b = luts[2][c and 0xFF].roundToInt().coerceIn(0, 255)
            out[i] = a or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    fun applyColorMatch(src: Bitmap, reference: Bitmap, strength: Float = 0.85f): Bitmap {
        val w = src.width
        val h = src.height
        val srcPix = IntArray(w * h)
        src.getPixels(srcPix, 0, w, 0, 0, w, h)
        val rw = reference.width.coerceAtMost(240)
        val rh = reference.height.coerceAtMost(240)
        val refScaled = if (reference.width == rw && reference.height == rh) reference else Bitmap.createScaledBitmap(reference, rw, rh, true)
        val refPix = IntArray(rw * rh)
        refScaled.getPixels(refPix, 0, rw, 0, 0, rw, rh)
        val out = applyColorMatchPixels(srcPix, w, h, refPix, rw, rh, strength)
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Wide-Angle Barrel De-Warp + cos^4 Radial Corner Falloff Fix.
     */
    internal fun applyWideLensCorrectionPixels(
        pix: IntArray,
        w: Int,
        h: Int,
        dewarp: Float,
        falloffFix: Float
    ): IntArray {
        val dw = dewarp.coerceIn(0f, 1f)
        val ff = falloffFix.coerceIn(0f, 1f)
        if ((dw < 0.01f && ff < 0.01f) || w <= 0 || h <= 0) return pix.copyOf()

        val out = IntArray(w * h)
        val cx = (w - 1) * 0.5
        val cy = (h - 1) * 0.5
        val normScale = hypot(cx, cy).coerceAtLeast(1.0)
        val k1 = -0.34 * dw
        val cropZoom = 1.0 - 0.16 * dw

        for (y in 0 until h) {
            val ny = (y - cy) / normScale
            val row = y * w
            for (x in 0 until w) {
                val nx = (x - cx) / normScale
                val r2 = nx * nx + ny * ny

                val sampled = if (dw >= 0.01f) {
                    val radial = cropZoom * (1.0 + k1 * r2)
                    val sx = (cx + nx * radial * normScale).coerceIn(0.0, (w - 1).toDouble())
                    val sy = (cy + ny * radial * normScale).coerceIn(0.0, (h - 1).toDouble())
                    sampleBilinearRgba(pix, w, h, sx, sy)
                } else {
                    pix[row + x]
                }

                if (ff < 0.01f) {
                    out[row + x] = sampled
                } else {
                    val gain = (1.0 + ff * (0.58 * r2 + 0.25 * r2 * r2)).toFloat()
                    val a = sampled and (0xFF shl 24)
                    val ir = (((sampled ushr 16) and 0xFF) * gain).roundToInt().coerceIn(0, 255)
                    val ig = (((sampled ushr 8) and 0xFF) * gain).roundToInt().coerceIn(0, 255)
                    val ib = ((sampled and 0xFF) * gain).roundToInt().coerceIn(0, 255)
                    out[row + x] = a or (ir shl 16) or (ig shl 8) or ib
                }
            }
        }
        return out
    }

    fun applyWideLensCorrection(src: Bitmap, dewarp: Float, falloffFix: Float): Bitmap {
        if (dewarp < 0.01f && falloffFix < 0.01f) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val out = applyWideLensCorrectionPixels(pix, w, h, dewarp, falloffFix)
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * 3D Portrait Relight Studio: computes surface normal orientation from foreground subject mask gradients
     * (falling back to soft central ellipsoidal contour if mask is absent) and casts directional Key,
     * silhouette Rim highlight, or dual Neon Split lighting.
     */
    internal fun applyPortraitRelightPixels(
        pix: IntArray,
        w: Int,
        h: Int,
        mask: FloatArray?,
        mode: RelightMode,
        lightX: Float,
        lightY: Float,
        strength: Float
    ): IntArray {
        if (mode == RelightMode.OFF || strength < 0.01f || w <= 0 || h <= 0) return pix.copyOf()
        val s = strength.coerceIn(0f, 1f)
        val lx = lightX.coerceIn(0f, 1f)
        val ly = lightY.coerceIn(0f, 1f)
        val hasMask = mask != null && mask.size == w * h
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val yn = y.toFloat() / max(1, h - 1)
            val row = y * w
            val ym = max(0, y - 2) * w
            val yp = min(h - 1, y + 2) * w
            for (x in 0 until w) {
                val xn = x.toFloat() / max(1, w - 1)
                val i = row + x
                val c = pix[i]
                val a = c and (0xFF shl 24)
                var r = ((c ushr 16) and 0xFF).toFloat()
                var g = ((c ushr 8) and 0xFF).toFloat()
                var b = (c and 0xFF).toFloat()

                val m: Float
                val gx: Float
                val gy: Float
                if (hasMask) {
                    val mArr = mask!!
                    m = mArr[i].coerceIn(0f, 1f)
                    val xl = max(0, x - 2)
                    val xr = min(w - 1, x + 2)
                    gx = (mArr[row + xl] - mArr[row + xr]) * 0.5f
                    gy = (mArr[ym + x] - mArr[yp + x]) * 0.5f
                } else {
                    val dx = (xn - 0.5f) / 0.36f
                    val dy = (yn - 0.44f) / 0.42f
                    val d2 = dx * dx + dy * dy
                    m = (1f - d2 * 0.65f).coerceIn(0f, 1f)
                    gx = dx * 0.45f
                    gy = dy * 0.45f
                }

                // Direction vector from pixel to light
                val vx = lx - xn
                val vy = ly - yn
                val vLen = sqrt(vx * vx + vy * vy + 0.35f)
                val ldx = vx / vLen
                val ldy = vy / vLen
                val facing = (0.55f + (gx * ldx + gy * ldy) * 1.4f + (0.7f - vLen) * 0.45f).coerceIn(0f, 1.35f)
                val distSpot = exp(-((vx * vx + vy * vy) / 0.24f)).coerceIn(0f, 1f)
                val edgeWeight = (4f * m * (1f - m) + min(1f, (abs(gx) + abs(gy)) * 2.2f)).coerceIn(0f, 1f)

                when (mode) {
                    RelightMode.KEY -> {
                        val fgBoost = (facing * 0.38f + distSpot * 0.28f) * m * s
                        val bgDim = (1f - m) * (1f - 0.28f * s * (1f - distSpot)) + m
                        r = r * bgDim * (1f + fgBoost * 1.06f) + fgBoost * 24f
                        g = g * bgDim * (1f + fgBoost * 1.01f) + fgBoost * 18f
                        b = b * bgDim * (1f + fgBoost * 0.94f) + fgBoost * 10f
                    }
                    RelightMode.RIM -> {
                        val rimFacing = ((0.35f + (gx * ldx + gy * ldy) * 2.4f).coerceIn(0f, 1f))
                        val rimGlow = edgeWeight * (0.4f + 0.6f * rimFacing) * s
                        r += rimGlow * 145f
                        g += rimGlow * 128f
                        b += rimGlow * 96f
                    }
                    RelightMode.NEON_SPLIT -> {
                        // Left cyan / right magenta contour split driven by normal + light offset
                        val splitSide = ((xn - lx) * 1.4f + gx * 1.5f).coerceIn(-1f, 1f)
                        val cyanMix = ((-splitSide).coerceIn(0f, 1f)) * (0.28f + 0.72f * edgeWeight) * m * s
                        val magMix = (splitSide.coerceIn(0f, 1f)) * (0.28f + 0.72f * edgeWeight) * m * s
                        val bgMod = if (m < 0.25f) 1f - 0.22f * s else 1f
                        r = r * bgMod + magMix * 135f + cyanMix * 18f
                        g = g * bgMod + cyanMix * 115f + magMix * 20f
                        b = b * bgMod + cyanMix * 145f + magMix * 125f
                    }
                    RelightMode.OFF -> Unit
                }

                out[i] = a or
                    (r.roundToInt().coerceIn(0, 255) shl 16) or
                    (g.roundToInt().coerceIn(0, 255) shl 8) or
                    b.roundToInt().coerceIn(0, 255)
            }
        }
        return out
    }

    fun applyPortraitRelight(
        src: Bitmap,
        mask: FloatArray?,
        mode: RelightMode,
        lightX: Float,
        lightY: Float,
        strength: Float
    ): Bitmap {
        if (mode == RelightMode.OFF || strength < 0.01f) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val out = applyPortraitRelightPixels(pix, w, h, mask, mode, lightX, lightY, strength)
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Builds an Adobe .cube 3D LUT file (default 17x17x17, RGB R-fastest ordering matching ShaderAndLutEngine)
     * encoding all global color/tonal adjustments from [tune].
     */
    fun buildCubeLutContent(
        tune: ColorTuneSettings,
        size: Int = 17,
        title: String = "hkmtech_Custom_LUT"
    ): String {
        val n = size.coerceIn(8, 33)
        val count = n * n * n
        val inputPix = IntArray(count)
        var idx = 0
        for (bi in 0 until n) {
            val b = ((bi * 255f) / (n - 1)).roundToInt().coerceIn(0, 255)
            for (gi in 0 until n) {
                val g = ((gi * 255f) / (n - 1)).roundToInt().coerceIn(0, 255)
                for (ri in 0 until n) {
                    val r = ((ri * 255f) / (n - 1)).roundToInt().coerceIn(0, 255)
                    inputPix[idx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        // Only bake spatially invariant tonal/color operations into 3D LUT
        val lutTune = tune.copy(
            sharpness = 0f,
            clarity = 0f,
            denoise = 0f,
            vignette = 0f,
            filmGrain = 0f,
            dispersionIntensity = 0f,
            halation = 0f,
            bloom = 0f,
            glitchAmount = 0f,
            skinRetouch = 0f,
            eyeTeethBrighten = 0f,
            wideDewarp = 0f,
            wideFalloffFix = 0f,
            relightMode = RelightMode.OFF,
            maskType = SelectiveMaskType.OFF
        )
        val outPix = computeColorTunePixels(inputPix, count, 1, lutTune)
        return buildString(count * 26 + 96) {
            append("# Exported by hkmtech AI Camera\n")
            append("TITLE \"$title\"\n")
            append("LUT_3D_SIZE $n\n")
            append("DOMAIN_MIN 0.0 0.0 0.0\n")
            append("DOMAIN_MAX 1.0 1.0 1.0\n")
            for (c in outPix) {
                val rf = ((c ushr 16) and 0xFF) / 255f
                val gf = ((c ushr 8) and 0xFF) / 255f
                val bf = (c and 0xFF) / 255f
                append(String.format(Locale.US, "%.6f %.6f %.6f\n", rf, gf, bf))
            }
        }
    }

    suspend fun exportCubeLutToDocuments(
        context: Context,
        tune: ColorTuneSettings,
        title: String = "hkmtech_LUT_${System.currentTimeMillis()}"
    ): Uri? = withContext(Dispatchers.IO) {
        val content = buildCubeLutContent(tune, size = 17, title = title)
        val fileName = "${title.replace(Regex("[^a-zA-Z0-9_-]"), "_")}.cube"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/hkmtech_LUTs")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        }
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Downloads.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val uri = resolver.insert(collection, values) ?: return@withContext null
        runCatching {
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(content.toByteArray(Charsets.UTF_8))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }.getOrNull()
    }

    /**
     * Wraps [src] inside a Museum Mat, Polaroid EXIF card, or Anamorphic 2.39:1 Cinema Letterbox frame.
     */
    fun composeGalleryFrame(
        src: Bitmap,
        style: GalleryFrameStyle,
        exifSummary: String,
        tagline: String
    ): Bitmap {
        if (style == GalleryFrameStyle.NONE) return src
        val w = src.width
        val h = src.height
        val base = min(w, h)
        return when (style) {
            GalleryFrameStyle.NONE -> src
            GalleryFrameStyle.MUSEUM_MAT -> {
                val pad = (base * 0.085f).roundToInt().coerceAtLeast(24)
                val out = Bitmap.createBitmap(w + pad * 2, h + pad * 2, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(246, 244, 238))
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(40, 20, 20, 24)
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(1f, base * 0.003f)
                }
                canvas.drawBitmap(src, pad.toFloat(), pad.toFloat(), null)
                canvas.drawRect(pad.toFloat(), pad.toFloat(), (pad + w).toFloat(), (pad + h).toFloat(), borderPaint)
                out
            }
            GalleryFrameStyle.POLAROID_EXIF -> {
                val side = (base * 0.055f).roundToInt().coerceAtLeast(18)
                val bottom = (h * 0.20f).roundToInt().coerceAtLeast((base * 0.16f).roundToInt())
                val out = Bitmap.createBitmap(w + side * 2, h + side + bottom, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(248, 248, 244))
                canvas.drawBitmap(src, side.toFloat(), side.toFloat(), null)
                val hairPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(30, 0, 0, 0)
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(1f, base * 0.002f)
                }
                canvas.drawRect(side.toFloat(), side.toFloat(), (side + w).toFloat(), (side + h).toFloat(), hairPaint)
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(22, 24, 30)
                    textSize = (bottom * 0.25f).coerceIn(18f, 44f)
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(92, 98, 110)
                    textSize = (bottom * 0.18f).coerceIn(13f, 30f)
                    typeface = Typeface.MONOSPACE
                }
                val cleanTag = tagline.ifBlank { "Shot on hkmtech" }
                val cleanMeta = exifSummary.ifBlank { "hkmtech Studio Archive" }
                canvas.drawText(cleanTag, side.toFloat() + 4f, side + h + bottom * 0.44f, titlePaint)
                canvas.drawText(cleanMeta, side.toFloat() + 4f, side + h + bottom * 0.74f, metaPaint)
                out
            }
            GalleryFrameStyle.CINEMA_239 -> {
                val targetHeight = max(h, (w / 2.39f).roundToInt())
                val padY = max((base * 0.09f).roundToInt(), ((targetHeight - h) / 2))
                val out = Bitmap.createBitmap(w, h + padY * 2, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                canvas.drawColor(Color.rgb(8, 10, 14))
                canvas.drawBitmap(src, 0f, padY.toFloat(), null)
                val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(185, 226, 232, 240)
                    textSize = (padY * 0.34f).coerceIn(13f, 26f)
                    typeface = Typeface.MONOSPACE
                    textAlign = Paint.Align.CENTER
                }
                val caption = buildString {
                    append(tagline.ifBlank { "HKMTECH CINEMA 2.39:1" }.uppercase(Locale.US))
                    if (exifSummary.isNotBlank()) append("  •  $exifSummary")
                }
                canvas.drawText(caption, w * 0.5f, h + padY * 1.62f, metaPaint)
                out
            }
        }
    }

    /**
     * Exports a video clip with optional trim range, playback speed scaling, audio mute, and color filter LUT.
     */
    @SuppressLint("WrongConstant")
    suspend fun bakeEditedMp4(
        context: Context,
        inputUri: Uri,
        trimStartMs: Long,
        trimEndMs: Long,
        speed: Float = 1f,
        muteAudio: Boolean = false,
        filterPreset: FilterPreset = FilterPreset.NONE
    ): Uri? = withContext(Dispatchers.IO) {
        val safeSpeed = speed.coerceIn(0.25f, 4f)
        if (filterPreset == FilterPreset.NONE && abs(safeSpeed - 1f) < 0.05f && !muteAudio) {
            return@withContext trimMp4Video(context, inputUri, trimStartMs, trimEndMs)
        }
        val startMs = trimStartMs.coerceAtLeast(0L)
        val endMs = trimEndMs.coerceAtLeast(startMs + 250L)

        // Fast zero-reencode mux path when no pixel filter is applied
        if (filterPreset == FilterPreset.NONE) {
            val tempOut = File(context.cacheDir, "hkmtech_vid_edit_${System.currentTimeMillis()}.mp4")
            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            val ok = runCatching {
                extractor.setDataSource(context, inputUri, null)
                muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val trackMap = HashMap<Int, Int>()
                var rotation = 0
                val keepAudio = !muteAudio && abs(safeSpeed - 1f) < 0.05f
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/") || (keepAudio && mime.startsWith("audio/"))) {
                        if (mime.startsWith("video/") && fmt.containsKey(MediaFormat.KEY_ROTATION)) {
                            rotation = fmt.getInteger(MediaFormat.KEY_ROTATION)
                        }
                        trackMap[i] = muxer!!.addTrack(fmt)
                        extractor.selectTrack(i)
                    }
                }
                if (trackMap.isEmpty()) return@runCatching false
                muxer?.setOrientationHint(rotation)
                muxer?.start()
                val startUs = startMs * 1000L
                val endUs = endMs * 1000L
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val buffer = ByteBuffer.allocate(2 * 1024 * 1024)
                val info = MediaCodec.BufferInfo()
                var basePtsUs = -1L
                while (true) {
                    val tIdx = extractor.sampleTrackIndex
                    if (tIdx < 0) break
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    val ptsUs = extractor.sampleTime
                    if (ptsUs > endUs) break
                    if (ptsUs >= startUs) {
                        if (basePtsUs < 0L) basePtsUs = ptsUs
                        trackMap[tIdx]?.let { outTrack ->
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = (((ptsUs - basePtsUs) / safeSpeed).toLong()).coerceAtLeast(0L)
                            info.flags = extractor.sampleFlags
                            muxer?.writeSampleData(outTrack, buffer, info)
                        }
                    }
                    extractor.advance()
                }
                basePtsUs >= 0L
            }.getOrDefault(false)
            runCatching { muxer?.stop(); muxer?.release() }
            runCatching { extractor.release() }
            if (ok && tempOut.exists() && tempOut.length() > 0L) {
                val uri = VideoMediaStoreUtils.saveMp4ToGallery(context, tempOut, "hkmtech_VSTUDIO")
                tempOut.delete()
                return@withContext uri
            }
            tempOut.delete()
            return@withContext null
        }

        // Filtered MP4 bake via frame extraction + ColorMatrix transform + BitmapVideoEncoder
        val retriever = MediaMetadataRetriever()
        val firstFrame = runCatching {
            retriever.setDataSource(context, inputUri)
            retriever.getFrameAtTime(startMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        }.getOrNull()
        if (firstFrame == null) {
            runCatching { retriever.release() }
            return@withContext null
        }

        val scale = (720f / max(firstFrame.width, firstFrame.height).coerceAtLeast(1)).coerceAtMost(1f)
        val encW = ((firstFrame.width * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(64)
        val encH = ((firstFrame.height * scale).roundToInt() and 0x7FFFFFFE).coerceAtLeast(64)
        val outFps = 24
        val tempOut = File(context.cacheDir, "hkmtech_vfilter_${System.currentTimeMillis()}.mp4")
        val encoder = BitmapVideoEncoder(tempOut, encW, encH, fps = outFps)
        val matrix = PhotoAiProcessor.buildColorMatrixForFilter(filterPreset)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (matrix != null) colorFilter = ColorMatrixColorFilter(matrix)
        }
        val outDurationMs = ((endMs - startMs) / safeSpeed).toLong().coerceIn(400L, 12_000L)
        val totalFrames = ((outDurationMs * outFps) / 1000L).toInt().coerceIn(8, 180)
        val workBmp = Bitmap.createBitmap(encW, encH, Bitmap.Config.ARGB_8888)
        val workCanvas = Canvas(workBmp)

        val encodedOk = runCatching {
            encoder.start()
            for (f in 0 until totalFrames) {
                val progress = f.toFloat() / max(1, totalFrames - 1)
                val sampleUs = ((startMs + (endMs - startMs) * progress) * 1000f).toLong()
                val raw = retriever.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: retriever.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: firstFrame
                workCanvas.drawColor(Color.BLACK)
                workCanvas.drawBitmap(raw, null, Rect(0, 0, encW, encH), paint)
                if (raw !== firstFrame) raw.recycle()
                encoder.encodeBitmap(workBmp)
            }
            encoder.finish()
        }.getOrDefault(false)

        runCatching { retriever.release() }
        runCatching { workBmp.recycle() }
        runCatching { firstFrame.recycle() }

        if (!encodedOk || !tempOut.exists() || tempOut.length() == 0L) {
            tempOut.delete()
            return@withContext null
        }
        val savedUri = VideoMediaStoreUtils.saveMp4ToGallery(context, tempOut, "hkmtech_VFILTER")
        tempOut.delete()
        savedUri
    }
}
