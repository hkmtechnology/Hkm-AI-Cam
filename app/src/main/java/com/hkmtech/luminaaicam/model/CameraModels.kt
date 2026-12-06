package com.hkmtech.luminaaicam.model

import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class CameraMode(val label: String, val shortTag: String) {
    AI_AUTO("AI Auto", "AI"),
    PHOTO("Photo", "1x"),
    PORTRAIT("Portrait", "f/1.8"),
    NIGHT("Night", "NIGHT"),
    PRO("Pro", "PRO"),
    VIDEO("Video", "4K"),
    DUAL_CAM("Dual Cam", "PIP"),
    SLOW_MOTION("Slow-Mo", "120fps"),
    TIMELAPSE("Time-Lapse", "TL"),
    LONG_EXPOSURE("Long Exp", "LE"),
    PANORAMA("Panorama", "PANO"),
    STOP_MOTION("Stop-Mo", "ANIM"),
    SCAN_AI("Lens AI", "OCR")
}

enum class TimelapseInterval(val intervalMs: Long, val label: String) {
    HALF_SEC(500L, "0.5s"),
    ONE_SEC(1000L, "1s"),
    TWO_SEC(2000L, "2s"),
    FIVE_SEC(5000L, "5s")
}

object TimelapseMath {
    const val MIN_SPEED_X: Int = 4
    const val MAX_SPEED_X: Int = 1800
    const val MAX_DURATION_MINUTES: Int = 240 // 0 = Infinity

    fun clampSpeedX(speedX: Int): Int = speedX.coerceIn(MIN_SPEED_X, MAX_SPEED_X)

    fun clampDurationMinutes(minutes: Int): Int = minutes.coerceIn(0, MAX_DURATION_MINUTES)

    /**
     * Computes real-world frame capture period (ms) so playback at [outputFps] runs at [speedX]x.
     */
    fun intervalMsFor(speedX: Int, outputFps: Int): Long {
        val safeSpeed = clampSpeedX(speedX)
        val safeFps = outputFps.coerceIn(24, 60)
        return ((safeSpeed * 1000.0) / safeFps).roundToLong().coerceAtLeast(33L)
    }

    /**
     * Logarithmic slider mapping from 0f..1f to 4x..1800x for ergonomic tuning at both low & high speeds.
     */
    fun speedFromFraction(fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f).toDouble()
        val ratio = MAX_SPEED_X.toDouble() / MIN_SPEED_X.toDouble()
        return (MIN_SPEED_X.toDouble() * ratio.pow(f)).roundToInt().coerceIn(MIN_SPEED_X, MAX_SPEED_X)
    }

    fun fractionFromSpeed(speedX: Int): Float {
        val s = clampSpeedX(speedX).toDouble()
        val ratio = MAX_SPEED_X.toDouble() / MIN_SPEED_X.toDouble()
        return (ln(s / MIN_SPEED_X.toDouble()) / ln(ratio)).toFloat().coerceIn(0f, 1f)
    }

    /**
     * Duration slider mapping: leftmost < 0.02f selects Infinity (0), else maps smoothly across 1..240 minutes.
     */
    fun durationFromFraction(fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        if (f < 0.02f) return 0
        val norm = ((f - 0.02f) / 0.98f).coerceIn(0f, 1f)
        return (1 + (norm * (MAX_DURATION_MINUTES - 1)).roundToInt()).coerceIn(1, MAX_DURATION_MINUTES)
    }

    fun fractionFromDuration(minutes: Int): Float {
        val m = clampDurationMinutes(minutes)
        if (m == 0) return 0f
        val norm = (m - 1).toFloat() / (MAX_DURATION_MINUTES - 1).toFloat()
        return (0.02f + norm * 0.98f).coerceIn(0f, 1f)
    }

    fun estimatedOutputSeconds(durationMinutes: Int, speedX: Int): Float {
        val m = clampDurationMinutes(durationMinutes)
        if (m <= 0) return 0f
        return (m * 60f) / clampSpeedX(speedX).toFloat()
    }
}

enum class SlowMotionSpeed(val factor: Int, val label: String) {
    HALF(2, "0.5x"),
    QUARTER(4, "0.25x"),
    EIGHTH(8, "0.125x")
}

enum class SlowMoFps(val fps: Int, val label: String, val multiplierLabel: String) {
    FPS_60(60, "60fps", "2x"),
    FPS_120(120, "120fps", "4x"),
    FPS_240(240, "240fps", "8x"),
    FPS_480(480, "480fps", "16x"),
    FPS_960(960, "960fps", "32x")
}

enum class LongExposureOutput(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video")
}

enum class DualCamMode(val label: String) {
    DUAL_VIDEO("Director Video"),
    DUAL_PHOTO("Dual Photo")
}

enum class PhotoFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPG", "jpg", "image/jpeg"),
    HEIC("HEIC", "heic", "image/heic")
}

enum class PhotoResolution(val label: String, val targetWidth: Int, val targetHeight: Int) {
    MAX("Max", 0, 0),
    MP_12("12 MP", 4000, 3000),
    MP_8("8 MP", 3264, 2448),
    MP_5("5 MP", 2592, 1944)
}

enum class PhotoFps(val fps: Int?, val label: String) {
    AUTO(null, "Auto"),
    FPS_30(30, "30fps"),
    FPS_60(60, "60fps")
}

enum class VideoCodec(val label: String, val mimeType: String) {
    H264("H.264", "video/avc"),
    H265("H.265", "video/hevc")
}

enum class VideoResolution(val label: String, val width: Int, val height: Int) {
    UHD_4K("4K", 3840, 2160),
    FHD_1080("1080p", 1920, 1080),
    HD_720("720p", 1280, 720),
    SD_480("480p", 720, 480)
}

enum class VideoFps(val fps: Int, val label: String) {
    FPS_24(24, "24fps"),
    FPS_30(30, "30fps"),
    FPS_60(60, "60fps"),
    FPS_120(120, "120fps")
}

enum class WatermarkStyle(val label: String) {
    OFF("Off"),
    CLEAN_BAR("hkmtech Bar"),
    MINIMAL("Corner Stamp")
}

enum class AudioInputSource(val label: String) {
    AUTO("Auto"),
    PHONE_MIC("Phone"),
    WIRED("Wired"),
    BLUETOOTH("BT Mic")
}

enum class CropRatioPreset(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    FREE("Free", null),
    RATIO_1_1("1:1", 1f),
    RATIO_4_5("4:5", 4f / 5f),
    RATIO_16_9("16:9", 16f / 9f),
    RATIO_9_16("9:16", 9f / 16f)
}

@Immutable
data class DistortQuad(
    val tlX: Float = 0f,
    val tlY: Float = 0f,
    val trX: Float = 1f,
    val trY: Float = 0f,
    val blX: Float = 0f,
    val blY: Float = 1f,
    val brX: Float = 1f,
    val brY: Float = 1f
) {
    val isIdentity: Boolean
        get() = kotlin.math.abs(tlX) < 0.002f &&
            kotlin.math.abs(tlY) < 0.002f &&
            kotlin.math.abs(trX - 1f) < 0.002f &&
            kotlin.math.abs(trY) < 0.002f &&
            kotlin.math.abs(blX) < 0.002f &&
            kotlin.math.abs(blY - 1f) < 0.002f &&
            kotlin.math.abs(brX - 1f) < 0.002f &&
            kotlin.math.abs(brY - 1f) < 0.002f
}

enum class HslColorBand(val label: String, val centerDeg: Float, val dotArgb: Long) {
    RED("Red", 0f, 0xFFFF4D4D),
    ORANGE("Orange", 30f, 0xFFFF9436),
    YELLOW("Yellow", 60f, 0xFFFFE14D),
    GREEN("Green", 120f, 0xFF4CE07A),
    CYAN("Cyan", 180f, 0xFF2CE3FF),
    BLUE("Blue", 240f, 0xFF4D88FF),
    PURPLE("Purple", 275f, 0xFFA66BFF),
    MAGENTA("Magenta", 320f, 0xFFFF5EC4)
}

enum class ToneCurveChannel(val label: String, val dotArgb: Long) {
    WHITE("White", 0xFFFFFFFF),
    RED("Red", 0xFFFF4D5A),
    GREEN("Green", 0xFF4CE07A),
    BLUE("Blue", 0xFF4D94FF)
}

val DEFAULT_TONE_CURVE_POINTS: List<Float> = listOf(0f, 0.25f, 0.50f, 0.75f, 1f)

const val PANORAMA_MAX_FRAMES: Int = 24

private val NEUTRAL_HSL_BANDS = List(HslColorBand.entries.size) { 0f }

@Immutable
data class ColorTuneSettings(
    val exposure: Float = 0f,               // -1f..1f
    val brightness: Float = 0f,             // -1f..1f
    val lightness: Float = 0f,              // -1f..1f
    val lightRange: Float = 0f,             // -1f..1f
    val darkRange: Float = 0f,              // -1f..1f
    val contrast: Float = 0f,               // -1f..1f
    val highlights: Float = 0f,             // -1f..1f
    val shadows: Float = 0f,                // -1f..1f
    val curveShadows: Float = 0f,           // -1f..1f
    val curveMidtones: Float = 0f,          // -1f..1f
    val curveHighlights: Float = 0f,        // -1f..1f
    val whiteCurvePoints: List<Float> = DEFAULT_TONE_CURVE_POINTS,
    val redCurvePoints: List<Float> = DEFAULT_TONE_CURVE_POINTS,
    val greenCurvePoints: List<Float> = DEFAULT_TONE_CURVE_POINTS,
    val blueCurvePoints: List<Float> = DEFAULT_TONE_CURVE_POINTS,
    val warmth: Float = 0f,                 // -1f..1f
    val tint: Float = 0f,                   // -1f..1f
    val vibrance: Float = 0f,               // -1f..1f
    val saturation: Float = 1f,             // 0f..2f
    val hslHueShifts: List<Float> = NEUTRAL_HSL_BANDS,
    val hslSatShifts: List<Float> = NEUTRAL_HSL_BANDS,
    val hslLumShifts: List<Float> = NEUTRAL_HSL_BANDS,
    val posterize: Float = 0f,              // 0f..1f
    val fade: Float = 0f,                   // 0f..1f
    val sharpness: Float = 0f,              // 0f..1f
    val clarity: Float = 0f,                // -1f..1f
    val denoise: Float = 0f,                // 0f..1f
    val vignette: Float = 0f,               // 0f..1f
    val filmGrain: Float = 0f,              // 0f..1f
    val dispersionIntensity: Float = 0f,    // 0f..1f
    val dispersionHue: Float = 0f,          // -1f..1f
    val dispersionSize: Float = 0.35f,      // 0f..1f
    val halation: Float = 0f,               // 0f..1f
    val bloom: Float = 0f,                  // 0f..1f
    val glitchAmount: Float = 0f,           // 0f..1f
    val splitShadowHue: Float = 200f,       // 0..360 deg
    val splitShadowSat: Float = 0f,         // 0f..1f
    val splitMidHue: Float = 45f,           // 0..360 deg
    val splitMidSat: Float = 0f,            // 0f..1f
    val splitHighHue: Float = 38f,          // 0..360 deg
    val splitHighSat: Float = 0f,           // 0f..1f
    val splitBalance: Float = 0f,           // -1f..1f
    val maskType: SelectiveMaskType = SelectiveMaskType.OFF,
    val maskCenterX: Float = 0.5f,          // 0f..1f
    val maskCenterY: Float = 0.5f,          // 0f..1f
    val maskRadiusX: Float = 0.38f,         // 0.08f..1f
    val maskRadiusY: Float = 0.34f,         // 0.08f..1f
    val maskAngleDeg: Float = 0f,           // -180f..180f
    val maskFeather: Float = 0.45f,         // 0.05f..1f
    val maskInvert: Boolean = false,
    val maskExposure: Float = 0f,           // -1f..1f
    val maskClarity: Float = 0f,            // -1f..1f
    val maskVibrance: Float = 0f,           // -1f..1f
    val maskWarmth: Float = 0f,             // -1f..1f
    val maskBlur: Float = 0f,               // 0f..1f
    val skinRetouch: Float = 0f,            // 0f..1f
    val eyeTeethBrighten: Float = 0f,       // 0f..1f
    val wideDewarp: Float = 0f,             // 0f..1f
    val wideFalloffFix: Float = 0f,         // 0f..1f
    val relightMode: RelightMode = RelightMode.OFF,
    val relightX: Float = 0.25f,            // 0f..1f
    val relightY: Float = 0.22f,            // 0f..1f
    val relightStrength: Float = 0.65f      // 0f..1f
) {
    fun curvePointsFor(channel: ToneCurveChannel): List<Float> = when (channel) {
        ToneCurveChannel.WHITE -> whiteCurvePoints
        ToneCurveChannel.RED -> redCurvePoints
        ToneCurveChannel.GREEN -> greenCurvePoints
        ToneCurveChannel.BLUE -> blueCurvePoints
    }

    fun withCurvePoints(channel: ToneCurveChannel, points: List<Float>): ColorTuneSettings = when (channel) {
        ToneCurveChannel.WHITE -> copy(whiteCurvePoints = points)
        ToneCurveChannel.RED -> copy(redCurvePoints = points)
        ToneCurveChannel.GREEN -> copy(greenCurvePoints = points)
        ToneCurveChannel.BLUE -> copy(blueCurvePoints = points)
    }

    fun isChannelCurveModified(channel: ToneCurveChannel): Boolean {
        val pts = curvePointsFor(channel)
        val ptsChanged = pts.indices.any { idx ->
            kotlin.math.abs(pts[idx] - DEFAULT_TONE_CURVE_POINTS.getOrElse(idx) { idx * 0.25f }) > 0.004f
        }
        if (ptsChanged) return true
        return channel == ToneCurveChannel.WHITE && (
            kotlin.math.abs(curveShadows) > 0.005f ||
                kotlin.math.abs(curveMidtones) > 0.005f ||
                kotlin.math.abs(curveHighlights) > 0.005f
            )
    }

    val hasCurve: Boolean
        get() = ToneCurveChannel.entries.any { isChannelCurveModified(it) }

    val hasHsl: Boolean
        get() = hslHueShifts.any { kotlin.math.abs(it) > 0.005f } ||
            hslSatShifts.any { kotlin.math.abs(it) > 0.005f } ||
            hslLumShifts.any { kotlin.math.abs(it) > 0.005f }

    val hasSplitTone: Boolean
        get() = splitShadowSat > 0.005f || splitMidSat > 0.005f || splitHighSat > 0.005f

    val hasMask: Boolean
        get() = maskType != SelectiveMaskType.OFF && (
            kotlin.math.abs(maskExposure) > 0.005f ||
                kotlin.math.abs(maskClarity) > 0.005f ||
                kotlin.math.abs(maskVibrance) > 0.005f ||
                kotlin.math.abs(maskWarmth) > 0.005f ||
                maskBlur > 0.005f
            )

    val isNeutral: Boolean
        get() = exposure == 0f &&
            brightness == 0f &&
            lightness == 0f &&
            lightRange == 0f &&
            darkRange == 0f &&
            contrast == 0f &&
            highlights == 0f &&
            shadows == 0f &&
            !hasCurve &&
            warmth == 0f &&
            tint == 0f &&
            vibrance == 0f &&
            saturation == 1f &&
            !hasHsl &&
            !hasSplitTone &&
            !hasMask &&
            posterize == 0f &&
            fade == 0f &&
            sharpness == 0f &&
            clarity == 0f &&
            denoise == 0f &&
            vignette == 0f &&
            filmGrain == 0f &&
            dispersionIntensity == 0f &&
            halation == 0f &&
            bloom == 0f &&
            glitchAmount == 0f &&
            skinRetouch == 0f &&
            eyeTeethBrighten == 0f &&
            wideDewarp == 0f &&
            wideFalloffFix == 0f &&
            relightMode == RelightMode.OFF
}

@Immutable
data class SavedLookRecipe(
    val id: String,
    val name: String,
    val filterPreset: FilterPreset = FilterPreset.NONE,
    val autoEnhance: Boolean = false,
    val tune: ColorTuneSettings = ColorTuneSettings(),
    val bokehStrength: Float = 0.6f
)

enum class LongExposureStyle(val label: String) {
    LIGHT_TRAILS("Light Trails"),
    MOTION_BLUR("Motion Blur")
}

enum class LongExposureDuration(val seconds: Int, val label: String) {
    SEC_2(2, "2s"),
    SEC_4(4, "4s"),
    SEC_8(8, "8s"),
    MANUAL(0, "Hold")
}

enum class AspectRatioMode(val label: String, val ratioValue: Float) {
    RATIO_4_3("4:3", 3f / 4f),
    RATIO_16_9("16:9", 9f / 16f),
    RATIO_1_1("1:1", 1f)
}

enum class FlashMode(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch")
}

object FlashPolicy {
    fun shouldUseHardwareFlash(
        hasHardwareFlash: Boolean,
        flashMode: FlashMode
    ): Boolean = hasHardwareFlash && (flashMode == FlashMode.ON || flashMode == FlashMode.AUTO)

    fun shouldUseScreenFlash(
        isFrontCamera: Boolean,
        hasHardwareFlash: Boolean,
        flashMode: FlashMode,
        avgLuma: Float
    ): Boolean {
        if (!isFrontCamera || hasHardwareFlash) return false
        return when (flashMode) {
            FlashMode.ON, FlashMode.TORCH -> true
            FlashMode.AUTO -> avgLuma < 0.36f
            FlashMode.OFF -> false
        }
    }
}

enum class GridMode(val label: String) {
    NONE("Off"),
    RULE_OF_THIRDS("3x3"),
    GOLDEN_RATIO("Phi"),
    FIBONACCI_SPIRAL("Spiral"),
    GOLDEN_TRIANGLE("Tri"),
    DIAGONAL("Diag")
}

enum class SelectiveMaskType(val label: String) {
    OFF("Off"),
    RADIAL("Radial"),
    LINEAR("Linear")
}

enum class RelightMode(val label: String) {
    OFF("Off"),
    KEY("3D Key"),
    RIM("Rim Studio"),
    NEON_SPLIT("Neon Split")
}

enum class GalleryFrameStyle(val label: String) {
    NONE("No Frame"),
    MUSEUM_MAT("Museum Mat"),
    POLAROID_EXIF("Polaroid EXIF"),
    CINEMA_239("Cinema 2.39:1")
}

enum class DoubleExposureBlendMode(val label: String) {
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    MULTIPLY("Multiply"),
    LIGHTEN("Lighten")
}

enum class SkyStyle(val label: String) {
    OFF("Original Sky"),
    GOLDEN_SUNSET("Sunset Sky"),
    DEEP_AZURE("Deep Azure"),
    DRAMATIC_STORM("Storm Sky"),
    TWILIGHT_STARS("Starry Dusk")
}

enum class IntervalometerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC_3(3, "3s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s")
}

enum class TimerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC_3(3, "3s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s")
}

enum class WhiteBalancePreset(val label: String, val awbMode: Int) {
    AUTO("Auto", 1),
    DAYLIGHT("Day", 5),
    CLOUDY("Cloud", 6),
    TUNGSTEN("Warm", 2),
    FLUORESCENT("Cool", 3)
}

enum class ProColorProfile(
    val label: String,
    val shortLabel: String,
    val description: String
) {
    STANDARD("Standard", "Std", "Default camera sensor color"),
    PRO_NATURAL("Pro Natural", "Pro Nat", "True-to-life wide-gamut tone curve & skin fidelity"),
    PRO_VIVID("Pro Vivid", "Pro Viv", "Flagship calibrated depth & crisp color separation"),
    PRO_CINEMA("Pro Film", "Pro Film", "Filmic shoulder roll-off, warm midtones & cool shadows"),
    PRO_MONO("Pro Mono", "Pro B&W", "Fine-art panchromatic monochrome with silver contrast")
}

enum class FilterPreset(val label: String) {
    NONE("Original"),
    AI_VIVID("AI Vivid"),
    CINEMATIC("Teal & Orange"),
    LEICA_MONO("Mono Pro"),
    WARM_FILM("Analog 400"),
    CYBER_NEON("Cyber Neon"),
    AGSL_HALATION("Halation Film"),
    AGSL_TILT_SHIFT("Tilt-Shift"),
    AGSL_CHROMATIC("Anamorphic"),
    CUSTOM_LUT("Custom .cube")
}

enum class CutoutEffect(val label: String) {
    NONE("Off"),
    BOKEH_BLUR("AI Bokeh"),
    COLOR_POP("Color Pop"),
    STUDIO_RELIGHT("Studio Light"),
    BG_CYBER("Cyber BG"),
    BG_SUNSET("Sunset BG"),
    BG_CUSTOM("Custom BG"),
    TRANSPARENT_STICKER("Sticker PNG")
}

enum class TranslateTargetLang(val code: String, val label: String) {
    ENGLISH(TranslateLanguage.ENGLISH, "EN"),
    SPANISH(TranslateLanguage.SPANISH, "ES"),
    FRENCH(TranslateLanguage.FRENCH, "FR"),
    GERMAN(TranslateLanguage.GERMAN, "DE"),
    HINDI(TranslateLanguage.HINDI, "HI"),
    JAPANESE(TranslateLanguage.JAPANESE, "JA")
}

@Immutable
data class ProSettings(
    val exposureCompIndex: Int = 0,
    val exposureCompRange: IntRange = 0..0,
    val exposureStepEv: Float = 0.25f,
    val manualIso: Int? = null,
    val shutterSpeedNs: Long? = null,
    val focusDistance: Float? = null,
    val whiteBalance: WhiteBalancePreset = WhiteBalancePreset.AUTO,
    val ultraHdrEnabled: Boolean = true,
    val ultraHdrSupported: Boolean = false,
    val focusPeakingEnabled: Boolean = false,
    val zebraStripesEnabled: Boolean = false,
    val rawDngEnabled: Boolean = false,
    val rawDngSupported: Boolean = false,
    val aebBracketingEnabled: Boolean = false
)

@Immutable
data class AiSettings(
    val sceneCoachEnabled: Boolean = true,
    val objectTrackingEnabled: Boolean = true,
    val smileShutterEnabled: Boolean = false,
    val poseShutterEnabled: Boolean = false,
    val liveOcrEnabled: Boolean = true,
    val liveQrEnabled: Boolean = true,
    val faceMeshOverlayEnabled: Boolean = false,
    val liveHistogramEnabled: Boolean = true,
    val horizonLevelEnabled: Boolean = true,
    val autoCaptionOnCapture: Boolean = true,
    val topShotEnabled: Boolean = false,
    val liveTranslateEnabled: Boolean = false,
    val translateSourceLang: TranslateTargetLang = TranslateTargetLang.SPANISH,
    val translateTargetLang: TranslateTargetLang = TranslateTargetLang.ENGLISH,
    val voiceShutterEnabled: Boolean = false,
    val autoFrameVideoEnabled: Boolean = false,
    val astroStackEnabled: Boolean = false,
    val motionTriggerEnabled: Boolean = false,
    val oledDimModeEnabled: Boolean = true,
    val watermarkStyle: WatermarkStyle = WatermarkStyle.OFF,
    val watermarkTagline: String = "Shot on hkmtech",
    val stripExifOnShare: Boolean = false,
    val saveCleanAndStyled: Boolean = false,
    val windCutEnabled: Boolean = false,
    val poseCountdownSec: Int = 3,
    val detailEnhancementEnabled: Boolean = true
)

@Immutable
data class DetectedFaceUi(
    val trackingId: Int?,
    val boundingBox: Rect,
    val smileProbability: Float,
    val leftEyeOpenProbability: Float,
    val rightEyeOpenProbability: Float,
    val meshPoints: List<Pair<Float, Float>> = emptyList()
)

@Immutable
data class DetectedObjectUi(
    val trackingId: Int?,
    val label: String,
    val confidence: Float,
    val boundingBox: Rect
)

@Immutable
data class DetectedTextUi(
    val text: String,
    val boundingBox: Rect,
    val translatedText: String? = null
)

@Immutable
data class DetectedBarcodeUi(
    val rawValue: String,
    val displayValue: String,
    val formatLabel: String,
    val isUrl: Boolean,
    val boundingBox: Rect
)

@Immutable
data class DetectedPoseLandmarkUi(
    val x: Float,
    val y: Float,
    val inFrameLikelihood: Float
)

@Immutable
data class DetectedPoseUi(
    val landmarks: List<DetectedPoseLandmarkUi>,
    val connections: List<Pair<Int, Int>>,
    val isHandsRaised: Boolean
)

@Immutable
data class LiveAiOverlayState(
    val imageWidth: Int = 1,
    val imageHeight: Int = 1,
    val rotationDegrees: Int = 0,
    val isFrontCamera: Boolean = false,
    val sceneTags: List<Pair<String, Float>> = emptyList(),
    val faces: List<DetectedFaceUi> = emptyList(),
    val objects: List<DetectedObjectUi> = emptyList(),
    val textBlocks: List<DetectedTextUi> = emptyList(),
    val barcodes: List<DetectedBarcodeUi> = emptyList(),
    val pose: DetectedPoseUi? = null,
    val lumaHistogram: List<Float> = emptyList(),
    val averageLuma: Float = 0.5f,
    val sharpnessScore: Float = 0f,
    val coachingTip: String? = null,
    val suggestedMode: CameraMode? = null,
    val smileTriggerReady: Boolean = false,
    val poseTriggerReady: Boolean = false,
    val motionTriggerReady: Boolean = false,
    val macroAssistActive: Boolean = false
)

@Immutable
data class FocusIndicatorState(
    val xPx: Float,
    val yPx: Float,
    val timestampMs: Long,
    val isLocked: Boolean = false,
    val showBrightnessSlider: Boolean = false
)

object FocusExposureMath {
    fun defaultEvIndex(range: IntRange): Int {
        if (range.last <= range.first) return 0
        return if (0 in range) 0 else (range.first + range.last) / 2
    }

    fun progressToEvIndex(progress: Float, range: IntRange): Int {
        if (range.last <= range.first) return range.first
        val clamped = progress.coerceIn(0f, 1f)
        return (range.first + clamped * (range.last - range.first)).roundToInt()
            .coerceIn(range.first, range.last)
    }

    fun evIndexToProgress(index: Int, range: IntRange): Float {
        if (range.last <= range.first) return 0.5f
        return ((index - range.first).toFloat() / (range.last - range.first).toFloat()).coerceIn(0f, 1f)
    }

    /**
     * Converts a vertical drag delta (positive [dragUpPx] = finger dragged up = brighter)
     * into a clamped exposure-compensation index.
     */
    fun computeEvIndexForDrag(
        startIndex: Int,
        dragUpPx: Float,
        trackSpanPx: Float,
        range: IntRange
    ): Int {
        if (range.last <= range.first || trackSpanPx <= 1f) return startIndex.coerceIn(range.first, range.last)
        val deltaSteps = (dragUpPx / trackSpanPx) * (range.last - range.first)
        return (startIndex + deltaSteps.roundToInt()).coerceIn(range.first, range.last)
    }
}

@Immutable
data class HorizonState(
    val canvasHorizonDeg: Float = 0f,
    val cardinalDeg: Float = 0f,
    val tiltFromLevelDeg: Float = 0f,
    val isLevel: Boolean = true,
    val isFlatMode: Boolean = false,
    val flatOffsetXNorm: Float = 0f,
    val flatOffsetYNorm: Float = 0f
)

object HorizonMath {
    fun shortestAngleDiff(angleDeg: Float, referenceDeg: Float): Float {
        var diff = (angleDeg - referenceDeg) % 360f
        if (diff > 180f) diff -= 360f
        if (diff <= -180f) diff += 360f
        return diff
    }

    /**
     * Evaluates sensor gravity (x, y, z) into continuous Canvas rotation + cardinal snap
     * supporting Portrait (0°), Landscape (±90°), Upside-Down (180°), and Flat overhead shooting.
     */
    fun computeReading(
        x: Float,
        y: Float,
        z: Float,
        prevUnwrappedDeg: Float,
        prevCardinalDeg: Float,
        wasFlatMode: Boolean,
        smoothingAlpha: Float = 0.25f
    ): HorizonState {
        val xyMag = kotlin.math.hypot(x.toDouble(), y.toDouble()).toFloat()
        val gMag = kotlin.math.sqrt(x * x + y * y + z * z).coerceAtLeast(0.1f)
        val flatEnter = 2.2f
        val flatExit = 2.9f
        val isFlat = if (wasFlatMode) xyMag < flatExit else xyMag < flatEnter

        if (isFlat) {
            val nx = (-x / (gMag * 0.35f)).coerceIn(-1f, 1f)
            val ny = (y / (gMag * 0.35f)).coerceIn(-1f, 1f)
            return HorizonState(
                canvasHorizonDeg = prevUnwrappedDeg,
                cardinalDeg = prevCardinalDeg,
                tiltFromLevelDeg = 0f,
                isLevel = xyMag <= 0.30f,
                isFlatMode = true,
                flatOffsetXNorm = nx,
                flatOffsetYNorm = ny
            )
        }

        val rawDeg = Math.toDegrees(kotlin.math.atan2(x.toDouble(), y.toDouble())).toFloat()
        val step = shortestAngleDiff(rawDeg, prevUnwrappedDeg)
        val unwrapped = prevUnwrappedDeg + step * smoothingAlpha

        val distFromCurrent = kotlin.math.abs(shortestAngleDiff(unwrapped, prevCardinalDeg))
        val targetCardinal = if (distFromCurrent > 52f) {
            val snapped = (kotlin.math.round(rawDeg / 90f) * 90f)
            prevCardinalDeg + shortestAngleDiff(snapped, prevCardinalDeg)
        } else {
            prevCardinalDeg
        }

        val tilt = shortestAngleDiff(unwrapped, targetCardinal)
        return HorizonState(
            canvasHorizonDeg = unwrapped,
            cardinalDeg = targetCardinal,
            tiltFromLevelDeg = tilt,
            isLevel = kotlin.math.abs(tilt) <= 1.2f,
            isFlatMode = false,
            flatOffsetXNorm = 0f,
            flatOffsetYNorm = 0f
        )
    }
}

object HighSpeedOrientationMath {
    /**
     * Computes TextureView uniform center-crop scale multipliers `(scaleX, scaleY)` for a
     * Camera2 `SurfaceTexture` stream in natural portrait UI (`Surface.ROTATION_0`).
     * `SurfaceTexture` already applies sensor rotation internally for natural display orientation.
     */
    fun computePreviewCenterCropScale(
        viewWidth: Int,
        viewHeight: Int,
        bufferW: Int,
        bufferH: Int,
        sensorOrientation: Int
    ): Pair<Float, Float> {
        if (viewWidth <= 0 || viewHeight <= 0 || bufferW <= 0 || bufferH <= 0) return 1f to 1f
        val swap = sensorOrientation == 90 || sensorOrientation == 270
        val uprightW = if (swap) bufferH.toFloat() else bufferW.toFloat()
        val uprightH = if (swap) bufferW.toFloat() else bufferH.toFloat()
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
        val bufAspect = uprightW / uprightH
        return if (bufAspect > viewAspect) {
            (bufAspect / viewAspect) to 1f
        } else {
            1f to (viewAspect / bufAspect)
        }
    }

    /**
     * Computes `MediaRecorder.setOrientationHint` from sensor mounting angle and device cardinal
     * gravity angle (`0` upright, `+90` landscape top-left, `-90` landscape top-right, `180` inverted).
     */
    fun computeRecorderOrientationHint(
        sensorOrientation: Int,
        isFrontCamera: Boolean,
        deviceCardinalDeg: Int
    ): Int {
        val ccwSnap = ((Math.round(deviceCardinalDeg / 90.0).toInt() * 90) % 360 + 360) % 360
        return if (isFrontCamera) {
            (sensorOrientation + ccwSnap + 360) % 360
        } else {
            (sensorOrientation - ccwSnap + 360) % 360
        }
    }
}

@Immutable
data class CapturedMediaItem(
    val uri: Uri,
    val isVideo: Boolean = false,
    val displayName: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
    val aiCaption: String? = null,
    val aiTags: List<String> = emptyList(),
    val ocrText: String? = null,
    val exifSummary: String? = null,
    val rollDegAtCapture: Float = 0f
)

@Immutable
data class EditorEditSnapshot(
    val label: String = "Edit",
    val sourceBitmap: Bitmap? = null,
    val autoEnhance: Boolean = false,
    val filterPreset: FilterPreset = FilterPreset.NONE,
    val cutoutEffect: CutoutEffect = CutoutEffect.NONE,
    val bokehStrength: Float = 0.6f,
    val customBgBitmap: Bitmap? = null,
    val skyStyle: SkyStyle = SkyStyle.OFF,
    val skyRelightStrength: Float = 0.55f,
    val doubleExposureBitmap: Bitmap? = null,
    val doubleExposureOpacity: Float = 0f,
    val doubleExposureBlend: DoubleExposureBlendMode = DoubleExposureBlendMode.SCREEN,
    val doubleExposureScale: Float = 1f,
    val colorTune: ColorTuneSettings = ColorTuneSettings(),
    val rotate90Steps: Int = 0,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val straightenAngleDeg: Float = 0f,
    val tiltHorizontalDeg: Float = 0f,
    val tiltVerticalDeg: Float = 0f,
    val distortQuad: DistortQuad = DistortQuad(),
    val cropRatio: CropRatioPreset = CropRatioPreset.ORIGINAL,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val watermarkStyle: WatermarkStyle = WatermarkStyle.OFF,
    val galleryFrameStyle: GalleryFrameStyle = GalleryFrameStyle.NONE,
    val privacyRedactEnabled: Boolean = false,
    val eraserStrokes: List<List<android.graphics.PointF>> = emptyList()
)

@Immutable
data class CopiedEditorEdits(
    val autoEnhance: Boolean = false,
    val filterPreset: FilterPreset = FilterPreset.NONE,
    val colorTune: ColorTuneSettings = ColorTuneSettings(),
    val watermarkStyle: WatermarkStyle = WatermarkStyle.OFF,
    val galleryFrameStyle: GalleryFrameStyle = GalleryFrameStyle.NONE,
    val skyStyle: SkyStyle = SkyStyle.OFF,
    val skyRelightStrength: Float = 0.55f
)

data class TopShotCandidate(
    val id: Int,
    val bitmap: Bitmap,
    val score: Float,
    val summary: String
)

@Immutable
data class AiChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val sourceLabel: String = ""
)

@Immutable
data class GenAiCapabilityState(
    val statusLabel: String = "Checking Gemini Nano...",
    val isGeminiNanoAvailable: Boolean = false,
    val isDownloadable: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: String? = null
)

@Immutable
data class CameraCapabilitiesState(
    val hasBackCamera: Boolean = true,
    val hasFrontCamera: Boolean = true,
    val hasFlash: Boolean = false,
    val minZoom: Float = 1f,
    val maxZoom: Float = 1f,
    val currentZoom: Float = 1f,
    val supportedExtensions: Set<CameraMode> = emptySet(),
    val activeExtensionLabel: String? = null,
    val maxVideoFps: Int = 30,
    val isDualConcurrentSupported: Boolean = false,
    val isHeicSupported: Boolean = true,
    val isH265Supported: Boolean = true,
    val baseEquivalentFocalMm: Int = 24,
    val supportedVideoResolutions: List<VideoResolution> = listOf(VideoResolution.FHD_1080, VideoResolution.HD_720),
    val supportedVideoFps: List<VideoFps> = listOf(VideoFps.FPS_24, VideoFps.FPS_30),
    val activePhotoResolutionLabel: String = "",
    val maxHighSpeedHardwareFps: Int = 60,
    val isConstrainedHighSpeedSupported: Boolean = false,
    val supportedSlowMoFps: List<SlowMoFps> = listOf(SlowMoFps.FPS_60),
    val availableCameras: List<AvailableCameraLens> = emptyList()
)

enum class CameraLensFacing(val label: String) {
    BACK("Back"),
    FRONT("Front"),
    EXTERNAL("External")
}

@Immutable
data class RawCameraDescriptor(
    val cameraId: String,
    val physicalCameraId: String? = null,
    val facing: CameraLensFacing,
    val equivalentFocalMm: Int,
    val pixelCount: Long,
    val maxResolutionPixelCount: Long = 0L,
    val hasFlash: Boolean,
    val minFocusDistance: Float = 0f,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val isLogicalMultiCam: Boolean = false,
    val physicalMemberCount: Int = 0
)

@Immutable
data class AvailableCameraLens(
    val key: String,
    val cameraId: String,
    val physicalCameraId: String? = null,
    val facing: CameraLensFacing,
    val shortLabel: String,
    val displayTitle: String,
    val detailSubtitle: String,
    val equivalentFocalMm: Int,
    val megapixelLabel: String,
    val hasFlash: Boolean,
    val minZoomRatio: Float = 1f,
    val maxZoomRatio: Float = 1f,
    val isLogicalMultiCam: Boolean = false,
    val isUltraHighRes: Boolean = false
) {
    val isFront: Boolean get() = facing == CameraLensFacing.FRONT
}

object CameraLensCatalog {

    /**
     * Classifies raw hardware camera descriptors into user-friendly labels
     * (Ultrawide 0.5x/0.6x, Main 1x, Telephoto 2x/3x/5x, Macro, Front, External)
     * and orders them consistently for photo/video selection.
     */
    fun classifyAndSort(rawList: List<RawCameraDescriptor>): List<AvailableCameraLens> {
        if (rawList.isEmpty()) return emptyList()

        val backRaw = rawList.filter { it.facing == CameraLensFacing.BACK }
        val mainBack = backRaw.firstOrNull { !it.isLogicalMultiCam && it.physicalCameraId == null && it.equivalentFocalMm in 20..32 }
            ?: backRaw.firstOrNull { it.physicalCameraId == null }
            ?: backRaw.firstOrNull()
        val refFocalMm = (mainBack?.equivalentFocalMm ?: 24).coerceAtLeast(12)

        val frontCount = rawList.count { it.facing == CameraLensFacing.FRONT }

        val mapped = rawList.flatMap { raw ->
            val effectiveMaxPixels = maxOf(raw.pixelCount, raw.maxResolutionPixelCount)
            val fullMp = ((effectiveMaxPixels / 1_000_000.0).roundToInt()).coerceAtLeast(1)
            val binnedMp = ((raw.pixelCount / 1_000_000.0).roundToInt()).coerceAtLeast(1)
            val hasQuadBayerHiRes = raw.maxResolutionPixelCount >= 40_000_000L &&
                raw.maxResolutionPixelCount > raw.pixelCount * 2L
            val mpLabel = "${fullMp}MP"
            val key = if (raw.physicalCameraId != null) "${raw.cameraId}:${raw.physicalCameraId}" else raw.cameraId

            val (shortLbl, title) = when (raw.facing) {
                CameraLensFacing.EXTERNAL -> {
                    "USB ${raw.cameraId}" to "External Camera ${raw.cameraId}"
                }
                CameraLensFacing.FRONT -> {
                    val frontTag = if (frontCount > 1) {
                        val ratio = raw.equivalentFocalMm.toFloat() / 22f
                        when {
                            ratio <= 0.85f -> "0.8x"
                            ratio >= 1.5f -> "${formatRatio(ratio)}x"
                            else -> "1x"
                        }
                    } else {
                        "Front"
                    }
                    val titleStr = if (frontCount > 1) {
                        if (raw.equivalentFocalMm <= 19) "Front Wide" else "Front Selfie"
                    } else {
                        "Front Selfie"
                    }
                    frontTag to titleStr
                }
                CameraLensFacing.BACK -> {
                    val ratio = raw.equivalentFocalMm.toFloat() / refFocalMm.toFloat()
                    val isMacro = raw.physicalCameraId != null &&
                        raw.minFocusDistance >= 6f &&
                        raw.pixelCount in 1L..5_500_000L
                    when {
                        raw.isLogicalMultiCam && raw.physicalMemberCount > 1 && raw.minZoomRatio < 0.9f -> {
                            "Auto" to "Auto Multi-Lens"
                        }
                        isMacro -> {
                            "Macro" to "Macro Lens"
                        }
                        ratio <= 0.78f -> {
                            "${formatRatio(ratio.coerceIn(0.4f, 0.8f))}x" to "Ultrawide Lens"
                        }
                        ratio >= 1.65f -> {
                            "${formatRatio(ratio)}x" to "Telephoto Lens"
                        }
                        else -> {
                            "1x" to "Main Wide Lens"
                        }
                    }
                }
            }

            val idTag = if (raw.physicalCameraId != null) "ID ${raw.cameraId}/${raw.physicalCameraId}" else "ID ${raw.cameraId}"
            val detail = if (hasQuadBayerHiRes) {
                "${raw.equivalentFocalMm}mm • ${binnedMp}MP (${fullMp}MP Sensor) • $idTag"
            } else {
                "${raw.equivalentFocalMm}mm • $mpLabel • $idTag"
            }
            val primary = AvailableCameraLens(
                key = key,
                cameraId = raw.cameraId,
                physicalCameraId = raw.physicalCameraId,
                facing = raw.facing,
                shortLabel = shortLbl,
                displayTitle = title,
                detailSubtitle = detail,
                equivalentFocalMm = raw.equivalentFocalMm,
                megapixelLabel = mpLabel,
                hasFlash = raw.hasFlash,
                minZoomRatio = raw.minZoomRatio,
                maxZoomRatio = raw.maxZoomRatio,
                isLogicalMultiCam = raw.isLogicalMultiCam,
                isUltraHighRes = false
            )
            if (hasQuadBayerHiRes && raw.facing == CameraLensFacing.BACK && !raw.isLogicalMultiCam) {
                val hiResLens = AvailableCameraLens(
                    key = "${key}:hires",
                    cameraId = raw.cameraId,
                    physicalCameraId = raw.physicalCameraId,
                    facing = raw.facing,
                    shortLabel = "${fullMp}MP",
                    displayTitle = "${fullMp}MP Ultra-Res",
                    detailSubtitle = "${raw.equivalentFocalMm}mm • ${fullMp}MP Full Sensor • $idTag",
                    equivalentFocalMm = raw.equivalentFocalMm,
                    megapixelLabel = mpLabel,
                    hasFlash = raw.hasFlash,
                    minZoomRatio = 1f,
                    maxZoomRatio = 1f,
                    isLogicalMultiCam = false,
                    isUltraHighRes = true
                )
                listOf(primary, hiResLens)
            } else {
                listOf(primary)
            }
        }

        // Deduplicate keys and ensure short labels are distinct when multiple sensors exist per facing
        val deduped = mapped.distinctBy { it.key }
        val sorted = deduped.sortedWith(
            compareBy<AvailableCameraLens> {
                when (it.facing) {
                    CameraLensFacing.BACK -> 0
                    CameraLensFacing.FRONT -> 1
                    CameraLensFacing.EXTERNAL -> 2
                }
            }.thenBy { if (it.isLogicalMultiCam) 1 else 0 }
                .thenBy { it.equivalentFocalMm }
                .thenBy { if (it.isUltraHighRes) 1 else 0 }
                .thenBy { it.cameraId }
        )

        val seenLabels = mutableMapOf<String, Int>()
        return sorted.map { lens ->
            val groupKey = "${lens.facing.name}:${lens.shortLabel}"
            val idx = (seenLabels[groupKey] ?: 0) + 1
            seenLabels[groupKey] = idx
            val uniqueShort = if (idx > 1) "${lens.shortLabel}#$idx" else lens.shortLabel
            if (uniqueShort == lens.shortLabel) lens else lens.copy(shortLabel = uniqueShort)
        }
    }

    private fun formatRatio(r: Float): String {
        val roundedHalf = ((r * 10f).roundToInt()) / 10f
        return if (kotlin.math.abs(roundedHalf - roundedHalf.roundToInt()) < 0.08f) {
            "${roundedHalf.roundToInt()}"
        } else {
            String.format("%.1f", roundedHalf)
        }
    }
}

@Immutable
data class FaceMorphState(
    val isOpen: Boolean = false,
    val faceAUri: Uri? = null,
    val faceBUri: Uri? = null,
    val durationSec: Int = 3,
    val boomerang: Boolean = false,
    val alignFaces: Boolean = true,
    val previewT: Float = 0.5f,
    val isPreparing: Boolean = false,
    val isRendering: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val resultVideoUri: Uri? = null
)

@Immutable
data class CameraUiState(
    val hasCameraPermission: Boolean = false,
    val hasAudioPermission: Boolean = false,
    val cameraMode: CameraMode = CameraMode.AI_AUTO,
    val isFrontCamera: Boolean = false,
    val selectedCameraKey: String? = null,
    val showCameraPickerSheet: Boolean = false,
    val aspectRatio: AspectRatioMode = AspectRatioMode.RATIO_4_3,
    val flashMode: FlashMode = FlashMode.OFF,
    val gridMode: GridMode = GridMode.RULE_OF_THIRDS,
    val timerOption: TimerOption = TimerOption.OFF,
    val proColorProfile: ProColorProfile = ProColorProfile.STANDARD,
    val activeFilter: FilterPreset = FilterPreset.NONE,
    val customLutName: String? = null,
    val portraitBokehStrength: Float = 0.72f,
    val timelapseInterval: TimelapseInterval = TimelapseInterval.ONE_SEC,
    val timelapseSpeedX: Int = 30,
    val timelapseDurationMinutes: Int = 0, // 0 = Infinity, 1..240 minutes
    val slowMotionSpeed: SlowMotionSpeed = SlowMotionSpeed.QUARTER,
    val slowMoFps: SlowMoFps = SlowMoFps.FPS_120,
    val isHighSpeedCamera2Active: Boolean = false,
    val highSpeedInfoLabel: String = "",
    val longExposureOutput: LongExposureOutput = LongExposureOutput.PHOTO,
    val longExposureStyle: LongExposureStyle = LongExposureStyle.LIGHT_TRAILS,
    val longExposureDuration: LongExposureDuration = LongExposureDuration.SEC_4,
    val dualCamMode: DualCamMode = DualCamMode.DUAL_VIDEO,
    val photoFormat: PhotoFormat = PhotoFormat.JPEG,
    val photoResolution: PhotoResolution = PhotoResolution.MAX,
    val photoFps: PhotoFps = PhotoFps.AUTO,
    val videoCodec: VideoCodec = VideoCodec.H264,
    val videoResolution: VideoResolution = VideoResolution.FHD_1080,
    val videoFps: VideoFps = VideoFps.FPS_30,
    val stopMotionFps: Int = 12,
    val stopMotionFrameCount: Int = 0,
    val videoStabilizationEnabled: Boolean = true,
    val aeAfLocked: Boolean = false,
    val audioInputSource: AudioInputSource = AudioInputSource.AUTO,
    val teleprompterEnabled: Boolean = false,
    val teleprompterPlaying: Boolean = false,
    val teleprompterText: String = "Welcome to Hkm AI cam!\nLook straight at the lens while reading your script smoothly.\nSwipe or tap speed controls to adjust reading pace.",
    val teleprompterSpeed: Float = 1.0f,
    val teleprompterFontSp: Float = 18f,
    val isBurstCapturing: Boolean = false,
    val burstCount: Int = 0,
    val availableStorageLabel: String = "",
    val lookRecipes: List<SavedLookRecipe> = emptyList(),
    val isSpecialCaptureActive: Boolean = false,
    val specialCaptureFrames: Int = 0,
    val specialCaptureProgress: Float = 0f,
    val panoramaTargetHintDeg: Float = 0f,
    val panoramaPanDirection: Int = 0, // 0 = auto/idle, 1 = right, -1 = left
    val audioLevelNorm: Float = 0f,
    val micGainDb: Float = 0f,
    val intervalometer: IntervalometerOption = IntervalometerOption.OFF,
    val intervalometerRunning: Boolean = false,
    val intervalometerShotCount: Int = 0,
    val voiceListeningActive: Boolean = false,
    val isTabletopPosture: Boolean = false,
    val proSettings: ProSettings = ProSettings(),
    val aiSettings: AiSettings = AiSettings(),
    val capabilities: CameraCapabilitiesState = CameraCapabilitiesState(),
    val liveAi: LiveAiOverlayState = LiveAiOverlayState(),
    val horizonRollDeg: Float = 0f,
    val isHorizonLevel: Boolean = true,
    val horizonState: HorizonState = HorizonState(),
    val isRecording: Boolean = false,
    val isRecordingPaused: Boolean = false,
    val recordingElapsedSec: Long = 0L,
    val countdownSecondsLeft: Int = 0,
    val isCapturing: Boolean = false,
    val isScreenFlashActive: Boolean = false,
    val shutterFlashPulse: Boolean = false,
    val focusIndicator: FocusIndicatorState? = null,
    val recentMedia: List<CapturedMediaItem> = emptyList(),
    val selectedMediaForEditor: CapturedMediaItem? = null,
    val showGalleryScreen: Boolean = false,
    val gallerySearchQuery: String = "",
    val focusStackEnabled: Boolean = false,
    val vaultUris: Set<String> = emptySet(),
    val isVaultUnlocked: Boolean = false,
    val hasVaultPin: Boolean = false,
    val showTopShotPicker: Boolean = false,
    val showAiLabSheet: Boolean = false,
    val showProBar: Boolean = false,
    val genAiCapability: GenAiCapabilityState = GenAiCapabilityState(),
    val faceMorph: FaceMorphState = FaceMorphState(),
    val statusBanner: String? = null,
    val isDynamicColorEnabled: Boolean = false
)
