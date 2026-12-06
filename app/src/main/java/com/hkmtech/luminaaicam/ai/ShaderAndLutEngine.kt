package com.hkmtech.luminaaicam.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.ProColorProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.math.floor
import kotlin.math.roundToInt

data class CubeLut3D(
    val name: String,
    val size: Int,
    val table: FloatArray // size^3 * 3 (RGB)
)

/**
 * Programmable AGSL RuntimeShaders (API 33+) and standard .cube 3D LUT parser/renderer.
 */
object ShaderAndLutEngine {

    private const val HALATION_AGSL = """
        uniform shader inputShader;
        uniform float2 iResolution;
        uniform float iTime;

        float hash(float2 p) {
            return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
        }

        half4 main(float2 fragCoord) {
            half4 col = inputShader.eval(fragCoord);
            float2 uv = fragCoord / max(iResolution, float2(1.0));
            // Subtle warm halation bleed from bright pixels
            float2 off = float2(3.0, 3.0);
            half4 n1 = inputShader.eval(fragCoord + off);
            half4 n2 = inputShader.eval(fragCoord - off);
            half bright = max(n1.r, n2.r);
            float halo = smoothstep(0.72, 1.0, float(bright)) * 0.22;
            col.r = clamp(col.r + half(halo), half(0.0), half(1.0));
            col.g = clamp(col.g + half(halo * 0.45), half(0.0), half(1.0));
            // Cinematic film grain
            float grain = (hash(fragCoord + iTime * 17.0) - 0.5) * 0.065;
            col.rgb = clamp(col.rgb + half3(grain), half3(0.0), half3(1.0));
            // Gentle vignette
            float dist = distance(uv, float2(0.5, 0.5));
            float vig = smoothstep(0.92, 0.32, dist);
            col.rgb *= half3(mix(0.72, 1.0, vig));
            return col;
        }
    """

    private const val TILT_SHIFT_AGSL = """
        uniform shader inputShader;
        uniform float2 iResolution;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(iResolution, float2(1.0));
            float band = abs(uv.y - 0.5);
            float blurAmt = smoothstep(0.14, 0.46, band) * 5.5;
            half4 sum = inputShader.eval(fragCoord);
            if (blurAmt > 0.2) {
                sum += inputShader.eval(fragCoord + float2(blurAmt, 0.0));
                sum += inputShader.eval(fragCoord - float2(blurAmt, 0.0));
                sum += inputShader.eval(fragCoord + float2(0.0, blurAmt));
                sum += inputShader.eval(fragCoord - float2(0.0, blurAmt));
                sum *= half(0.2);
            }
            // Boost miniature saturation slightly
            half luma = dot(sum.rgb, half3(0.299, 0.587, 0.114));
            sum.rgb = clamp(mix(half3(luma), sum.rgb, half(1.24)), half3(0.0), half3(1.0));
            return sum;
        }
    """

    private const val CHROMATIC_AGSL = """
        uniform shader inputShader;
        uniform float2 iResolution;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(iResolution, float2(1.0));
            float2 dir = (uv - 0.5) * 6.5;
            half r = inputShader.eval(fragCoord + dir).r;
            half g = inputShader.eval(fragCoord).g;
            half b = inputShader.eval(fragCoord - dir).b;
            half a = inputShader.eval(fragCoord).a;
            float dist = distance(uv, float2(0.5, 0.5));
            float vig = smoothstep(0.95, 0.35, dist);
            half3 rgb = half3(r, g, b) * half3(mix(0.68, 1.0, vig));
            return half4(rgb, a);
        }
    """

    private const val PRO_COLOR_AGSL = """
        uniform shader inputShader;
        uniform float uProfileId;

        float proShoulder(float x, float contrast, float blackLift, float knee) {
            float c = clamp(x, 0.0, 1.0);
            float mid = (c - 0.5) * contrast + 0.5;
            float lifted = mid * (1.0 - blackLift) + blackLift;
            float rolled = lifted > knee
                ? knee + (lifted - knee) / (1.0 + (lifted - knee) * 2.2)
                : lifted;
            return clamp(rolled, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            half4 col = inputShader.eval(fragCoord);
            float r = float(col.r);
            float g = float(col.g);
            float b = float(col.b);

            if (uProfileId > 3.5) {
                float lum = clamp(r * 0.36 + g * 0.52 + b * 0.12, 0.0, 1.0);
                float mono = proShoulder(lum, 1.30, 0.0, 0.84);
                return half4(half(mono), half(mono), half(mono), col.a);
            }

            float mr = r;
            float mg = g;
            float mb = b;
            float contrast = 1.12;
            float blackLift = 0.0;
            float knee = 0.86;
            float vibGain = 0.18;

            if (uProfileId < 1.5) {
                mr = 1.05 * r - 0.02 * g - 0.03 * b;
                mg = -0.01 * r + 1.04 * g - 0.03 * b;
                mb = -0.03 * r + 0.02 * g + 1.05 * b;
            } else if (uProfileId < 2.5) {
                mr = 1.12 * r - 0.04 * g - 0.04 * b;
                mg = -0.03 * r + 1.10 * g - 0.04 * b;
                mb = -0.04 * r + 0.02 * g + 1.12 * b;
                contrast = 1.24;
                knee = 0.84;
                vibGain = 0.28;
            } else {
                mr = 1.08 * r + 0.02 * g - 0.04 * b;
                mg = 1.03 * g - 0.01 * b;
                mb = -0.05 * r + 0.04 * g + 1.06 * b;
                contrast = 1.16;
                blackLift = 0.025;
                knee = 0.82;
                vibGain = 0.14;
            }

            mr = proShoulder(mr, contrast, blackLift, knee);
            mg = proShoulder(mg, contrast, blackLift, knee);
            mb = proShoulder(mb, contrast, blackLift, knee);

            float lum = mr * 0.299 + mg * 0.587 + mb * 0.114;
            float maxC = max(mr, max(mg, mb));
            float minC = min(mr, min(mg, mb));
            float sat = maxC - minC;
            float skinProtect = (mr > mg && mg > mb) ? 0.55 : 1.0;
            float vibBoost = 1.0 + vibGain * (1.0 - clamp(sat * 1.4, 0.0, 1.0)) * skinProtect;

            mr = clamp(lum + (mr - lum) * vibBoost, 0.0, 1.0);
            mg = clamp(lum + (mg - lum) * vibBoost, 0.0, 1.0);
            mb = clamp(lum + (mb - lum) * vibBoost, 0.0, 1.0);

            if (uProfileId > 2.5 && uProfileId < 3.5) {
                float shadowW = clamp((0.38 - lum) / 0.38, 0.0, 1.0);
                float highW = clamp((lum - 0.62) / 0.38, 0.0, 1.0);
                mr = clamp(mr - 0.015 * shadowW + 0.018 * highW, 0.0, 1.0);
                mg = clamp(mg + 0.008 * shadowW + 0.008 * highW, 0.0, 1.0);
                mb = clamp(mb + 0.022 * shadowW - 0.014 * highW, 0.0, 1.0);
            }

            return half4(half(mr), half(mg), half(mb), col.a);
        }
    """

    fun buildLiveRenderEffect(
        preset: FilterPreset,
        widthPx: Float,
        heightPx: Float,
        timeSec: Float = 0f,
        proColorProfile: ProColorProfile = ProColorProfile.STANDARD
    ): RenderEffect? {
        val proEffect = buildProColorRenderEffect(proColorProfile)
        val filterEffect = buildFilterRenderEffect(preset, widthPx, heightPx, timeSec)
        if (proEffect != null && filterEffect != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return RenderEffect.createChainEffect(filterEffect, proEffect)
        }
        return filterEffect ?: proEffect
    }

    private fun buildFilterRenderEffect(
        preset: FilterPreset,
        widthPx: Float,
        heightPx: Float,
        timeSec: Float
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val shaderEffect = runCatching {
                when (preset) {
                    FilterPreset.AGSL_HALATION -> buildHalationEffect(widthPx, heightPx, timeSec)
                    FilterPreset.AGSL_TILT_SHIFT -> buildTiltShiftEffect(widthPx, heightPx)
                    FilterPreset.AGSL_CHROMATIC -> buildChromaticEffect(widthPx, heightPx)
                    else -> null
                }
            }.getOrNull()
            if (shaderEffect != null) return shaderEffect
        }
        val matrix = PhotoAiProcessor.buildColorMatrixForFilter(preset) ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(matrix))
        } else null
    }

    private fun buildProColorRenderEffect(profile: ProColorProfile): RenderEffect? {
        if (profile == ProColorProfile.STANDARD) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val profileId = when (profile) {
                ProColorProfile.STANDARD -> 0f
                ProColorProfile.PRO_NATURAL -> 1f
                ProColorProfile.PRO_VIVID -> 2f
                ProColorProfile.PRO_CINEMA -> 3f
                ProColorProfile.PRO_MONO -> 4f
            }
            val shaderEffect = runCatching {
                val shader = RuntimeShader(PRO_COLOR_AGSL).apply {
                    setFloatUniform("uProfileId", profileId)
                }
                RenderEffect.createRuntimeShaderEffect(shader, "inputShader")
            }.getOrNull()
            if (shaderEffect != null) return shaderEffect
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cm = buildColorMatrixForProColor(profile) ?: return null
            return RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(cm))
        }
        return null
    }

    fun buildColorMatrixForProColor(profile: ProColorProfile): ColorMatrix? = when (profile) {
        ProColorProfile.STANDARD -> null
        ProColorProfile.PRO_NATURAL -> ColorMatrix(
            floatArrayOf(
                1.09f, -0.02f, -0.03f, 0f, -3f,
                -0.01f, 1.08f, -0.03f, 0f, -3f,
                -0.03f, 0.02f, 1.09f, 0f, -3f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        ProColorProfile.PRO_VIVID -> ColorMatrix(
            floatArrayOf(
                1.22f, -0.05f, -0.05f, 0f, -10f,
                -0.04f, 1.20f, -0.05f, 0f, -10f,
                -0.05f, 0.02f, 1.22f, 0f, -10f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        ProColorProfile.PRO_CINEMA -> ColorMatrix(
            floatArrayOf(
                1.14f, 0.02f, -0.04f, 0f, 4f,
                0f, 1.09f, -0.01f, 0f, 3f,
                -0.05f, 0.04f, 1.12f, 0f, 4f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        ProColorProfile.PRO_MONO -> ColorMatrix(
            floatArrayOf(
                0.44f, 0.64f, 0.15f, 0f, -18f,
                0.44f, 0.64f, 0.15f, 0f, -18f,
                0.44f, 0.64f, 0.15f, 0f, -18f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    internal fun allAgslShaderSources(): List<String> = listOf(HALATION_AGSL, TILT_SHIFT_AGSL, CHROMATIC_AGSL, PRO_COLOR_AGSL)

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun buildHalationEffect(w: Float, h: Float, t: Float): RenderEffect {
        val shader = RuntimeShader(HALATION_AGSL).apply {
            setFloatUniform("iResolution", w.coerceAtLeast(1f), h.coerceAtLeast(1f))
            setFloatUniform("iTime", t)
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "inputShader")
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun buildTiltShiftEffect(w: Float, h: Float): RenderEffect {
        val shader = RuntimeShader(TILT_SHIFT_AGSL).apply {
            setFloatUniform("iResolution", w.coerceAtLeast(1f), h.coerceAtLeast(1f))
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "inputShader")
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun buildChromaticEffect(w: Float, h: Float): RenderEffect {
        val shader = RuntimeShader(CHROMATIC_AGSL).apply {
            setFloatUniform("iResolution", w.coerceAtLeast(1f), h.coerceAtLeast(1f))
        }
        return RenderEffect.createRuntimeShaderEffect(shader, "inputShader")
    }

    suspend fun parseCubeLut(context: Context, uri: Uri, fallbackName: String): CubeLut3D? =
        withContext(Dispatchers.IO) {
            runCatching {
                var lutSize = 0
                var title = fallbackName
                val values = mutableListOf<Float>()

                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream)).forEachLine { rawLine ->
                        val line = rawLine.trim()
                        if (line.isEmpty() || line.startsWith("#")) return@forEachLine
                        when {
                            line.startsWith("TITLE") -> {
                                title = line.removePrefix("TITLE").trim().trim('"').ifBlank { fallbackName }
                            }
                            line.startsWith("LUT_3D_SIZE") -> {
                                lutSize = line.split(Regex("\\s+")).getOrNull(1)?.toIntOrNull() ?: 0
                            }
                            line.startsWith("DOMAIN_") -> Unit
                            else -> {
                                val parts = line.split(Regex("\\s+"))
                                if (parts.size >= 3) {
                                    val r = parts[0].toFloatOrNull()
                                    val g = parts[1].toFloatOrNull()
                                    val b = parts[2].toFloatOrNull()
                                    if (r != null && g != null && b != null) {
                                        values.add(r.coerceIn(0f, 1f))
                                        values.add(g.coerceIn(0f, 1f))
                                        values.add(b.coerceIn(0f, 1f))
                                    }
                                }
                            }
                        }
                    }
                }

                if (lutSize in 2..65 && values.size >= lutSize * lutSize * lutSize * 3) {
                    CubeLut3D(title, lutSize, values.take(lutSize * lutSize * lutSize * 3).toFloatArray())
                } else null
            }.getOrNull()
        }

    fun applyCubeLutToBitmap(src: Bitmap, lut: CubeLut3D): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        val n = lut.size
        val maxIdx = n - 1
        val tbl = lut.table
        val out = IntArray(pixels.size)

        for (i in pixels.indices) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            val r = ((c shr 16) and 0xFF) / 255f * maxIdx
            val g = ((c shr 8) and 0xFF) / 255f * maxIdx
            val b = (c and 0xFF) / 255f * maxIdx

            val r0 = floor(r).toInt().coerceIn(0, maxIdx)
            val g0 = floor(g).toInt().coerceIn(0, maxIdx)
            val b0 = floor(b).toInt().coerceIn(0, maxIdx)
            val r1 = (r0 + 1).coerceAtMost(maxIdx)
            val g1 = (g0 + 1).coerceAtMost(maxIdx)
            val b1 = (b0 + 1).coerceAtMost(maxIdx)

            val dr = r - r0
            val dg = g - g0
            val db = b - b0

            fun sample(ri: Int, gi: Int, bi: Int, ch: Int): Float {
                val idx = ((bi * n + gi) * n + ri) * 3 + ch
                return tbl[idx]
            }

            fun trilinear(ch: Int): Int {
                val c000 = sample(r0, g0, b0, ch)
                val c100 = sample(r1, g0, b0, ch)
                val c010 = sample(r0, g1, b0, ch)
                val c110 = sample(r1, g1, b0, ch)
                val c001 = sample(r0, g0, b1, ch)
                val c101 = sample(r1, g0, b1, ch)
                val c011 = sample(r0, g1, b1, ch)
                val c111 = sample(r1, g1, b1, ch)

                val c00 = c000 + (c100 - c000) * dr
                val c10 = c010 + (c110 - c010) * dr
                val c01 = c001 + (c101 - c001) * dr
                val c11 = c011 + (c111 - c011) * dr

                val c0 = c00 + (c10 - c00) * dg
                val c1 = c01 + (c11 - c01) * dg
                val finalVal = c0 + (c1 - c0) * db
                return (finalVal * 255f).roundToInt().coerceIn(0, 255)
            }

            out[i] = (a shl 24) or (trilinear(0) shl 16) or (trilinear(1) shl 8) or trilinear(2)
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Deterministic pixel pipeline for AGSL effects during offscreen bitmap export.
     */
    fun applyAgslEffectToBitmap(src: Bitmap, preset: FilterPreset): Bitmap {
        return applyCpuEffectFallback(src, preset)
    }

    private fun applyCpuEffectFallback(src: Bitmap, preset: FilterPreset): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val out = IntArray(pix.size)

        when (preset) {
            FilterPreset.AGSL_HALATION -> {
                for (y in 0 until h) {
                    val ny = y.toFloat() / h - 0.5f
                    for (x in 0 until w) {
                        val nx = x.toFloat() / w - 0.5f
                        val vig = (1f - (nx * nx + ny * ny) * 0.65f).coerceIn(0.65f, 1f)
                        val c = pix[y * w + x]
                        var r = ((c shr 16) and 0xFF) * vig
                        var g = ((c shr 8) and 0xFF) * vig
                        var b = (c and 0xFF) * vig
                        if (r > 195f) r = (r + 18f).coerceAtMost(255f)
                        out[y * w + x] = (0xFF shl 24) or (r.roundToInt() shl 16) or (g.roundToInt() shl 8) or b.roundToInt()
                    }
                }
            }
            FilterPreset.AGSL_CHROMATIC -> {
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        val dx = ((x - w / 2f) / w * 8f).roundToInt()
                        val rx = (x + dx).coerceIn(0, w - 1)
                        val bx = (x - dx).coerceIn(0, w - 1)
                        val r = (pix[y * w + rx] shr 16) and 0xFF
                        val g = (pix[y * w + x] shr 8) and 0xFF
                        val b = pix[y * w + bx] and 0xFF
                        out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            FilterPreset.AGSL_TILT_SHIFT -> {
                val blurred = Bitmap.createScaledBitmap(
                    Bitmap.createScaledBitmap(src, (w / 10).coerceAtLeast(16), (h / 10).coerceAtLeast(16), true),
                    w, h, true
                )
                val bPix = IntArray(w * h)
                blurred.getPixels(bPix, 0, w, 0, 0, w, h)
                for (y in 0 until h) {
                    val band = kotlin.math.abs(y.toFloat() / h - 0.5f)
                    val t = ((band - 0.14f) / 0.28f).coerceIn(0f, 1f)
                    for (x in 0 until w) {
                        val idx = y * w + x
                        val c1 = pix[idx]; val c2 = bPix[idx]
                        val r = (((c1 shr 16) and 0xFF) * (1f - t) + ((c2 shr 16) and 0xFF) * t).roundToInt()
                        val g = (((c1 shr 8) and 0xFF) * (1f - t) + ((c2 shr 8) and 0xFF) * t).roundToInt()
                        val b = ((c1 and 0xFF) * (1f - t) + (c2 and 0xFF) * t).roundToInt()
                        out[idx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
            }
            else -> return src
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Streams calibrated Pro Colour grading across a [Bitmap] in 64-row strips (~2 MB scratch buffer
     * even at 50MP 6144x8192) to avoid OOM while matching the live AGSL shader output.
     */
    fun applyProColorInPlace(bitmap: Bitmap, profile: ProColorProfile): Bitmap {
        if (profile == ProColorProfile.STANDARD || bitmap.width <= 0 || bitmap.height <= 0) return bitmap
        val target = if (bitmap.isMutable) {
            bitmap
        } else {
            Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        }
        return streamProColorStrips(src = bitmap, dst = target, profile = profile)
    }

    fun applyProColorToBitmap(src: Bitmap, profile: ProColorProfile): Bitmap {
        if (profile == ProColorProfile.STANDARD || src.width <= 0 || src.height <= 0) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        return streamProColorStrips(src = src, dst = out, profile = profile)
    }

    private fun streamProColorStrips(src: Bitmap, dst: Bitmap, profile: ProColorProfile): Bitmap {
        val w = src.width
        val h = src.height
        val stripRows = 64
        val stripBuf = IntArray(w * stripRows)
        var y = 0
        while (y < h) {
            val rows = kotlin.math.min(stripRows, h - y)
            src.getPixels(stripBuf, 0, w, 0, y, w, rows)
            applyProColorPixels(stripBuf, w * rows, profile)
            dst.setPixels(stripBuf, 0, w, 0, y, w, rows)
            y += rows
        }
        return dst
    }

    internal fun applyProColorPixels(pixels: IntArray, count: Int, profile: ProColorProfile) {
        if (profile == ProColorProfile.STANDARD) return
        val limit = count.coerceAtMost(pixels.size)
        val isMono = profile == ProColorProfile.PRO_MONO
        val isFilm = profile == ProColorProfile.PRO_CINEMA

        val contrast: Float
        val blackLift: Float
        val knee: Float
        val vibGain: Float
        when (profile) {
            ProColorProfile.PRO_NATURAL -> {
                contrast = 1.12f; blackLift = 0f; knee = 0.86f; vibGain = 0.18f
            }
            ProColorProfile.PRO_VIVID -> {
                contrast = 1.24f; blackLift = 0f; knee = 0.84f; vibGain = 0.28f
            }
            ProColorProfile.PRO_CINEMA -> {
                contrast = 1.16f; blackLift = 0.025f; knee = 0.82f; vibGain = 0.14f
            }
            ProColorProfile.PRO_MONO -> {
                contrast = 1.30f; blackLift = 0f; knee = 0.84f; vibGain = 0f
            }
            ProColorProfile.STANDARD -> return
        }

        for (i in 0 until limit) {
            val c = pixels[i]
            val a = (c ushr 24) and 0xFF
            val r = ((c ushr 16) and 0xFF) / 255f
            val g = ((c ushr 8) and 0xFF) / 255f
            val b = (c and 0xFF) / 255f

            if (isMono) {
                val lum = (r * 0.36f + g * 0.52f + b * 0.12f).coerceIn(0f, 1f)
                val mono = proShoulderCurve(lum, contrast, blackLift, knee)
                val v = (mono * 255f).roundToInt().coerceIn(0, 255)
                pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
                continue
            }

            var mr: Float
            var mg: Float
            var mb: Float
            when (profile) {
                ProColorProfile.PRO_NATURAL -> {
                    mr = 1.05f * r - 0.02f * g - 0.03f * b
                    mg = -0.01f * r + 1.04f * g - 0.03f * b
                    mb = -0.03f * r + 0.02f * g + 1.05f * b
                }
                ProColorProfile.PRO_VIVID -> {
                    mr = 1.12f * r - 0.04f * g - 0.04f * b
                    mg = -0.03f * r + 1.10f * g - 0.04f * b
                    mb = -0.04f * r + 0.02f * g + 1.12f * b
                }
                ProColorProfile.PRO_CINEMA -> {
                    mr = 1.08f * r + 0.02f * g - 0.04f * b
                    mg = 1.03f * g - 0.01f * b
                    mb = -0.05f * r + 0.04f * g + 1.06f * b
                }
                else -> {
                    mr = r; mg = g; mb = b
                }
            }

            mr = proShoulderCurve(mr, contrast, blackLift, knee)
            mg = proShoulderCurve(mg, contrast, blackLift, knee)
            mb = proShoulderCurve(mb, contrast, blackLift, knee)

            val lum = mr * 0.299f + mg * 0.587f + mb * 0.114f
            val maxC = maxOf(mr, maxOf(mg, mb))
            val minC = minOf(mr, minOf(mg, mb))
            val sat = maxC - minC
            val skinProtect = if (mr > mg && mg > mb) 0.55f else 1.0f
            val satAtten = 1f - (sat * 1.4f).coerceIn(0f, 1f)
            val vibBoost = 1f + vibGain * satAtten * skinProtect

            mr = (lum + (mr - lum) * vibBoost).coerceIn(0f, 1f)
            mg = (lum + (mg - lum) * vibBoost).coerceIn(0f, 1f)
            mb = (lum + (mb - lum) * vibBoost).coerceIn(0f, 1f)

            if (isFilm) {
                val shadowW = ((0.38f - lum) / 0.38f).coerceIn(0f, 1f)
                val highW = ((lum - 0.62f) / 0.38f).coerceIn(0f, 1f)
                mr = (mr - 0.015f * shadowW + 0.018f * highW).coerceIn(0f, 1f)
                mg = (mg + 0.008f * shadowW + 0.008f * highW).coerceIn(0f, 1f)
                mb = (mb + 0.022f * shadowW - 0.014f * highW).coerceIn(0f, 1f)
            }

            val ri = (mr * 255f).roundToInt().coerceIn(0, 255)
            val gi = (mg * 255f).roundToInt().coerceIn(0, 255)
            val bi = (mb * 255f).roundToInt().coerceIn(0, 255)
            pixels[i] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }

    private fun proShoulderCurve(x: Float, contrast: Float, blackLift: Float, knee: Float): Float {
        val c = x.coerceIn(0f, 1f)
        val mid = (c - 0.5f) * contrast + 0.5f
        val lifted = mid * (1f - blackLift) + blackLift
        val rolled = if (lifted > knee) {
            knee + (lifted - knee) / (1f + (lifted - knee) * 2.2f)
        } else {
            lifted
        }
        return rolled.coerceIn(0f, 1f)
    }
}
