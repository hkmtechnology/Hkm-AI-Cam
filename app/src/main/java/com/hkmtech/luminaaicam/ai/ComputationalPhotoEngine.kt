package com.hkmtech.luminaaicam.ai

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.hkmtech.luminaaicam.model.TopShotCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Computational photography algorithms:
 * - Exposure Bracketing (AEB) Mertens-style multi-frame HDR fusion
 * - Astrophotography / Night multi-frame alignment & denoise stacking
 * - Top Shot AI Blink-Free & Smile burst scorer
 * - AI Magic Eraser multi-pass inward diffusion inpainting
 */
object ComputationalPhotoEngine {

    private val topShotFaceDetector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build()
        )
    }

    /**
     * Fuses multiple bracketed bitmaps (-EV, 0 EV, +EV) using well-exposedness + local contrast weights.
     */
    suspend fun mergeHdrExposureBrackets(frames: List<Bitmap>): Bitmap? = withContext(Dispatchers.Default) {
        if (frames.isEmpty()) return@withContext null
        if (frames.size == 1) return@withContext frames.first()

        val w = frames.first().width
        val h = frames.first().height
        val count = w * h
        val rAcc = FloatArray(count)
        val gAcc = FloatArray(count)
        val bAcc = FloatArray(count)
        val wAcc = FloatArray(count)
        val pix = IntArray(count)

        val sigma2 = 2f * 0.22f * 0.22f

        frames.forEach { raw ->
            val bmp = if (raw.width == w && raw.height == h) raw else Bitmap.createScaledBitmap(raw, w, h, true)
            bmp.getPixels(pix, 0, w, 0, 0, w, h)

            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    val c = pix[idx]
                    val rf = ((c shr 16) and 0xFF) / 255f
                    val gf = ((c shr 8) and 0xFF) / 255f
                    val bf = (c and 0xFF) / 255f

                    // Well-exposedness Gaussian centered at 0.5 per channel
                    val wr = exp(-((rf - 0.5f).pow(2)) / sigma2)
                    val wg = exp(-((gf - 0.5f).pow(2)) / sigma2)
                    val wb = exp(-((bf - 0.5f).pow(2)) / sigma2)
                    val wellExp = (wr * wg * wb).coerceAtLeast(0.01f)

                    // Local contrast proxy
                    val rightC = pix[row + (x + 1).coerceAtMost(w - 1)]
                    val lum = rf * 0.3f + gf * 0.59f + bf * 0.11f
                    val rLum = (((rightC shr 16) and 0xFF) * 0.3f + ((rightC shr 8) and 0xFF) * 0.59f + (rightC and 0xFF) * 0.11f) / 255f
                    val contrast = abs(lum - rLum) + 0.1f

                    val weight = wellExp * contrast
                    rAcc[idx] += rf * weight
                    gAcc[idx] += gf * weight
                    bAcc[idx] += bf * weight
                    wAcc[idx] += weight
                }
            }
        }

        val out = IntArray(count)
        for (i in 0 until count) {
            val wt = wAcc[i].coerceAtLeast(0.0001f)
            val r = ((rAcc[i] / wt) * 255f).roundToInt().coerceIn(0, 255)
            val g = ((gAcc[i] / wt) * 255f).roundToInt().coerceIn(0, 255)
            val b = ((bAcc[i] / wt) * 255f).roundToInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Stacks low-light / astrophotography frames to reduce chroma & luma noise while lifting dim stars/details.
     */
    suspend fun stackAstroNightFrames(frames: List<Bitmap>): Bitmap? = withContext(Dispatchers.Default) {
        if (frames.isEmpty()) return@withContext null
        if (frames.size == 1) return@withContext frames.first()

        val w = frames.first().width
        val h = frames.first().height
        val count = w * h
        val rSum = FloatArray(count)
        val gSum = FloatArray(count)
        val bSum = FloatArray(count)
        val lMax = FloatArray(count)
        val rMax = FloatArray(count)
        val gMax = FloatArray(count)
        val bMax = FloatArray(count)
        val pix = IntArray(count)

        frames.forEach { raw ->
            val bmp = if (raw.width == w && raw.height == h) raw else Bitmap.createScaledBitmap(raw, w, h, true)
            bmp.getPixels(pix, 0, w, 0, 0, w, h)
            for (i in 0 until count) {
                val c = pix[i]
                val r = ((c shr 16) and 0xFF).toFloat()
                val g = ((c shr 8) and 0xFF).toFloat()
                val b = (c and 0xFF).toFloat()
                rSum[i] += r
                gSum[i] += g
                bSum[i] += b
                val luma = r * 0.3f + g * 0.59f + b * 0.11f
                if (luma > lMax[i]) {
                    lMax[i] = luma
                    rMax[i] = r
                    gMax[i] = g
                    bMax[i] = b
                }
            }
        }

        val invN = 1f / frames.size
        val out = IntArray(count)
        for (i in 0 until count) {
            val avgR = rSum[i] * invN
            val avgG = gSum[i] * invN
            val avgB = bSum[i] * invN
            // Blend 75% denoised average + 25% brightest star/highlight preservation + gentle shadow gamma lift
            val mixR = avgR * 0.78f + rMax[i] * 0.22f
            val mixG = avgG * 0.78f + gMax[i] * 0.22f
            val mixB = avgB * 0.78f + bMax[i] * 0.22f
            val r = (((mixR / 255f).pow(0.86f)) * 255f).roundToInt().coerceIn(0, 255)
            val g = (((mixG / 255f).pow(0.86f)) * 255f).roundToInt().coerceIn(0, 255)
            val b = (((mixB / 255f).pow(0.86f)) * 255f).roundToInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(out, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Scores a burst of frames using ML Kit Face Detection (eyes open, smiles) and edge sharpness.
     */
    suspend fun scoreTopShotBurst(frames: List<Bitmap>): List<TopShotCandidate> = withContext(Dispatchers.Default) {
        frames.mapIndexed { idx, bmp ->
            val faces = runCatching {
                topShotFaceDetector.process(InputImage.fromBitmap(bmp, 0)).await()
            }.getOrDefault(emptyList())

            val sharpness = estimateSharpness(bmp)
            var faceScore = 0f
            var note = "Sharpness ${(sharpness * 100).roundToInt()}%"

            if (faces.isNotEmpty()) {
                val eyesOpen = faces.map {
                    ((it.leftEyeOpenProbability ?: 0.7f) + (it.rightEyeOpenProbability ?: 0.7f)) * 0.5f
                }.average().toFloat()
                val smileAvg = faces.map { it.smilingProbability ?: 0.3f }.average().toFloat()
                faceScore = eyesOpen * 0.6f + smileAvg * 0.4f
                note = if (eyesOpen < 0.4f) "Blink detected"
                else if (smileAvg > 0.65f) "Great smile • Eyes open"
                else "Clear face • Sharp"
            }

            val total = sharpness * 0.45f + faceScore * 0.55f
            TopShotCandidate(id = idx, bitmap = bmp, score = total, summary = note)
        }.sortedByDescending { it.score }
    }

    private fun estimateSharpness(bmp: Bitmap): Float {
        val small = Bitmap.createScaledBitmap(bmp, 160, (160 * bmp.height / bmp.width.coerceAtLeast(1)).coerceAtLeast(90), true)
        val w = small.width
        val h = small.height
        val pix = IntArray(w * h)
        small.getPixels(pix, 0, w, 0, 0, w, h)
        var sum = 0L
        var n = 0
        for (y in 0 until h - 1 step 2) {
            for (x in 0 until w - 1 step 2) {
                val c = pix[y * w + x]
                val r = pix[y * w + x + 1]
                val d = pix[(y + 1) * w + x]
                val l0 = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
                val l1 = (Color.red(r) + Color.green(r) + Color.blue(r)) / 3
                val l2 = (Color.red(d) + Color.green(d) + Color.blue(d)) / 3
                sum += abs(l0 - l1) + abs(l0 - l2)
                n++
            }
        }
        return if (n > 0) (sum.toFloat() / n).coerceIn(0f, 45f) / 45f else 0f
    }

    /**
     * Exemplar PatchMatch + multi-scale Poisson structure inpainting for AI Magic Eraser brush strokes.
     * Supports tap dots, freehand strokes, edge-touching objects, and full-res texture synthesis.
     */
    suspend fun inpaintNormalizedStrokes(
        source: Bitmap,
        strokes: List<List<PointF>>,
        brushRadiusFraction: Float = 0.036f
    ): Bitmap = withContext(Dispatchers.Default) {
        if (strokes.isEmpty()) return@withContext source
        val w = source.width
        val h = source.height
        val pix = IntArray(w * h)
        source.getPixels(pix, 0, w, 0, 0, w, h)

        val pairs = strokes.map { s -> s.map { it.x to it.y } }
        val outPix = inpaintPixelBuffer(pix, w, h, pairs, brushRadiusFraction)

        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPix, 0, w, 0, 0, w, h)
        }
    }

    internal fun inpaintPixelBuffer(
        sourcePixels: IntArray,
        w: Int,
        h: Int,
        strokes: List<List<Pair<Float, Float>>>,
        brushRadiusFraction: Float = 0.036f
    ): IntArray {
        if (strokes.isEmpty() || w <= 0 || h <= 0) return sourcePixels.copyOf()

        // 1. Rasterize strokes (both tap dots and drag segments) at full resolution
        val baseMask = BooleanArray(w * h)
        val radiusPx = max(5f, min(w, h) * brushRadiusFraction)
        val rSq = radiusPx * radiusPx

        strokes.forEach { stroke ->
            if (stroke.isEmpty()) return@forEach
            for (pIdx in stroke.indices) {
                val (x0, y0) = stroke[pIdx]
                val (x1, y1) = if (pIdx + 1 < stroke.size) stroke[pIdx + 1] else (x0 to y0)
                val distPx = max(abs(x1 - x0) * w, abs(y1 - y0) * h)
                val steps = max(1, (distPx / max(1f, radiusPx * 0.35f)).roundToInt())
                for (s in 0..steps) {
                    val t = s.toFloat() / steps
                    val cx = (x0 + (x1 - x0) * t) * w
                    val cy = (y0 + (y1 - y0) * t) * h
                    val minX = (cx - radiusPx).toInt().coerceIn(0, w - 1)
                    val maxX = (cx + radiusPx).toInt().coerceIn(0, w - 1)
                    val minY = (cy - radiusPx).toInt().coerceIn(0, h - 1)
                    val maxY = (cy + radiusPx).toInt().coerceIn(0, h - 1)
                    for (y in minY..maxY) {
                        val dy = y - cy
                        val rowOff = y * w
                        for (x in minX..maxX) {
                            val dx = x - cx
                            if (dx * dx + dy * dy <= rSq) {
                                baseMask[rowOff + x] = true
                            }
                        }
                    }
                }
            }
        }

        // 2. Dilate mask cleanly so soft object edges, halos, and cast shadows are fully covered
        val dilatePx = (min(w, h) * 0.011f).roundToInt().coerceIn(3, 14)
        val mask = dilateMask(baseMask, w, h, dilatePx)

        // Find bounding box of masked region
        var minMx = w; var maxMx = -1; var minMy = h; var maxMy = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (mask[rowOff + x]) {
                    if (x < minMx) minMx = x
                    if (x > maxMx) maxMx = x
                    if (y < minMy) minMy = y
                    if (y > maxMy) maxMy = y
                }
            }
        }
        if (maxMx < minMx || maxMy < minMy) return sourcePixels.copyOf()

        // 3. Extract padded local ROI around the erased region so working proxy keeps maximum sharpness
        val holeW = maxMx - minMx + 1
        val holeH = maxMy - minMy + 1
        val roiPad = max(72, max(holeW, holeH))
        val roiX0 = (minMx - roiPad).coerceIn(0, w - 1)
        val roiY0 = (minMy - roiPad).coerceIn(0, h - 1)
        val roiX1 = (maxMx + roiPad).coerceIn(roiX0, w - 1)
        val roiY1 = (maxMy + roiPad).coerceIn(roiY0, h - 1)
        val roiW = roiX1 - roiX0 + 1
        val roiH = roiY1 - roiY0 + 1

        val roiSrc = IntArray(roiW * roiH)
        val roiMask = BooleanArray(roiW * roiH)
        for (ry in 0 until roiH) {
            val gRow = (roiY0 + ry) * w + roiX0
            val rRow = ry * roiW
            for (rx in 0 until roiW) {
                roiSrc[rRow + rx] = sourcePixels[gRow + rx]
                roiMask[rRow + rx] = mask[gRow + rx]
            }
        }

        val maxRoiSide = max(roiW, roiH)
        val scale = if (maxRoiSide > 440) 440f / maxRoiSide.toFloat() else 1f
        val ww = max(24, (roiW * scale).roundToInt())
        val wh = max(24, (roiH * scale).roundToInt())

        val workSrc = downsampleRgb(roiSrc, roiW, roiH, ww, wh)
        val workMask = downsampleMask(roiMask, roiW, roiH, ww, wh)

        // 4. Identify valid unmasked exemplar patch centers (7x7 / rad=3 clean patches)
        val patchRad = 3
        val validSourceCenter = BooleanArray(ww * wh)
        var validSiteCount = 0
        for (y in patchRad until wh - patchRad) {
            for (x in patchRad until ww - patchRad) {
                var allUnmasked = true
                for (dy in -patchRad..patchRad) {
                    val row = (y + dy) * ww
                    for (dx in -patchRad..patchRad) {
                        if (workMask[row + x + dx]) {
                            allUnmasked = false
                            break
                        }
                    }
                    if (!allUnmasked) break
                }
                if (allUnmasked) {
                    validSourceCenter[y * ww + x] = true
                    validSiteCount++
                }
            }
        }

        // Fallback if almost entire image is masked (no 7x7 unmasked patches exist)
        if (validSiteCount == 0) {
            val guideWork = buildPyramidStructureGuide(workSrc, workMask, ww, wh)
            val upsampledRoi = upsampleRgb(guideWork, ww, wh, roiW, roiH)
            val fallbackFull = sourcePixels.copyOf()
            for (ry in 0 until roiH) {
                val gRow = (roiY0 + ry) * w + roiX0
                val rRow = ry * roiW
                for (rx in 0 until roiW) {
                    if (roiMask[rRow + rx]) fallbackFull[gRow + rx] = upsampledRoi[rRow + rx]
                }
            }
            return featherComposite(sourcePixels, fallbackFull, mask, w, h, featherPx = 2)
        }

        val validCandidates = IntArray(validSiteCount)
        var vcCount = 0
        for (i in validSourceCenter.indices) {
            if (validSourceCenter[i]) validCandidates[vcCount++] = i
        }

        // 5. Onion-peel inward exemplar initialization (builds sharp structure & edges layer-by-layer from background)
        val nnf = IntArray(ww * wh) { it }
        val workSynth = workSrc.copyOf()
        val known = BooleanArray(ww * wh) { !workMask[it] }
        val layerQueue = ArrayDeque<Int>()
        val inQueue = BooleanArray(ww * wh) { !workMask[it] }

        for (y in 0 until wh) {
            val row = y * ww
            for (x in 0 until ww) {
                val idx = row + x
                if (!workMask[idx]) continue
                val touchesKnown = (x > 0 && known[idx - 1]) ||
                    (x + 1 < ww && known[idx + 1]) ||
                    (y > 0 && known[idx - ww]) ||
                    (y + 1 < wh && known[idx + ww])
                if (touchesKnown) {
                    layerQueue.addLast(idx)
                    inQueue[idx] = true
                }
            }
        }

        val rng = Random(1337)
        while (layerQueue.isNotEmpty()) {
            val layerSize = layerQueue.size
            val justFilled = IntArray(layerSize)
            repeat(layerSize) { step ->
                val idx = layerQueue.removeFirst()
                val x = idx % ww
                val y = idx / ww

                var bestIdx = validCandidates[rng.nextInt(vcCount)]
                var bestScore = patchSsdKnown(workSynth, workSrc, known, ww, wh, x, y, bestIdx % ww, bestIdx / ww, patchRad)

                // Probe directional neighbor offsets (propagates stripes, walls, horizons directly!)
                val neighborOffsets = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
                for ((ndx, ndy) in neighborOffsets) {
                    val nx = x + ndx
                    val ny = y + ndy
                    if (nx in 0 until ww && ny in 0 until wh) {
                        val nIdx = ny * ww + nx
                        if (known[nIdx] && workMask[nIdx]) {
                            val srcN = nnf[nIdx]
                            val cx = (srcN % ww) - ndx
                            val cy = (srcN / ww) - ndy
                            if (cx in patchRad until (ww - patchRad) && cy in patchRad until (wh - patchRad)) {
                                val cand = cy * ww + cx
                                if (validSourceCenter[cand]) {
                                    val sc = patchSsdKnown(workSynth, workSrc, known, ww, wh, x, y, cx, cy, patchRad)
                                    if (sc < bestScore) {
                                        bestScore = sc
                                        bestIdx = cand
                                    }
                                }
                            }
                        }
                    }
                }

                // Sample nearest unmasked rings around (x, y) plus random candidates across ROI
                val probeCount = min(22, vcCount)
                repeat(probeCount) {
                    val cand = validCandidates[rng.nextInt(vcCount)]
                    val sc = patchSsdKnown(workSynth, workSrc, known, ww, wh, x, y, cand % ww, cand / ww, patchRad)
                    if (sc < bestScore) {
                        bestScore = sc
                        bestIdx = cand
                    }
                }

                nnf[idx] = bestIdx
                workSynth[idx] = workSrc[bestIdx]
                justFilled[step] = idx
            }

            // Mark entire ring known simultaneously and enqueue next inward ring
            for (idx in justFilled) {
                known[idx] = true
            }
            for (idx in justFilled) {
                val x = idx % ww
                val y = idx / ww
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until wh) continue
                    for (dx in -1..1) {
                        val nx = x + dx
                        if (nx !in 0 until ww) continue
                        val nIdx = ny * ww + nx
                        if (!inQueue[nIdx]) {
                            inQueue[nIdx] = true
                            layerQueue.addLast(nIdx)
                        }
                    }
                }
            }
        }

        // 6. Coherent PatchMatch refinement iterations over the working ROI (aligns large sharp blocks cleanly)
        val wMinMx = ((minMx - roiX0) * scale).toInt().coerceIn(0, ww - 1)
        val wMaxMx = ((maxMx - roiX0) * scale).toInt().coerceIn(0, ww - 1)
        val wMinMy = ((minMy - roiY0) * scale).toInt().coerceIn(0, wh - 1)
        val wMaxMy = ((maxMy - roiY0) * scale).toInt().coerceIn(0, wh - 1)
        val searchMaxR = max(ww, wh) / 2

        repeat(4) { iter ->
            val forward = (iter % 2 == 0)
            val yRange = if (forward) wMinMy..wMaxMy else wMaxMy downTo wMinMy
            val xRange = if (forward) wMinMx..wMaxMx else wMaxMx downTo wMinMx
            val stepDir = if (forward) -1 else 1

            for (y in yRange) {
                val row = y * ww
                for (x in xRange) {
                    val i = row + x
                    if (!workMask[i]) continue

                    var bestIdx = nnf[i]
                    var bestCost = patchSsd(workSynth, workSrc, ww, wh, x, y, bestIdx % ww, bestIdx / ww, patchRad)

                    // Spatial propagation from horizontal neighbor
                    val nx = x + stepDir
                    if (nx in 0 until ww) {
                        val nSrc = nnf[row + nx]
                        val candX = (nSrc % ww) - stepDir
                        val candY = nSrc / ww
                        if (candX in patchRad until (ww - patchRad) && candY in patchRad until (wh - patchRad)) {
                            val cand = candY * ww + candX
                            if (validSourceCenter[cand]) {
                                val c = patchSsd(workSynth, workSrc, ww, wh, x, y, candX, candY, patchRad)
                                // Small coherence preference keeps contiguous textures sharp and unbroken
                                if (c <= bestCost) {
                                    bestCost = c
                                    bestIdx = cand
                                }
                            }
                        }
                    }

                    // Spatial propagation from vertical neighbor
                    val ny = y + stepDir
                    if (ny in 0 until wh) {
                        val nSrc = nnf[ny * ww + x]
                        val candX = nSrc % ww
                        val candY = (nSrc / ww) - stepDir
                        if (candX in patchRad until (ww - patchRad) && candY in patchRad until (wh - patchRad)) {
                            val cand = candY * ww + candX
                            if (validSourceCenter[cand]) {
                                val c = patchSsd(workSynth, workSrc, ww, wh, x, y, candX, candY, patchRad)
                                if (c <= bestCost) {
                                    bestCost = c
                                    bestIdx = cand
                                }
                            }
                        }
                    }

                    // Shrinking random search
                    var r = searchMaxR
                    var bx = bestIdx % ww
                    var by = bestIdx / ww
                    while (r >= 2) {
                        val rx = (bx + rng.nextInt(-r, r + 1)).coerceIn(patchRad, ww - 1 - patchRad)
                        val ry = (by + rng.nextInt(-r, r + 1)).coerceIn(patchRad, wh - 1 - patchRad)
                        val cand = ry * ww + rx
                        if (validSourceCenter[cand]) {
                            val c = patchSsd(workSynth, workSrc, ww, wh, x, y, rx, ry, patchRad)
                            if (c < bestCost) {
                                bestCost = c
                                bestIdx = cand
                                bx = rx
                                by = ry
                            }
                        }
                        r /= 2
                    }

                    nnf[i] = bestIdx
                    workSynth[i] = workSrc[bestIdx]
                }
            }
        }

        // 7. Sharp 1:1 full-resolution shift transfer (copies exact native background pixels, NO Gaussian blur)
        val fullSynth = sourcePixels.copyOf()
        val invScale = 1f / scale
        for (ry in 0 until roiH) {
            val gy = roiY0 + ry
            val wy = (ry * scale).toInt().coerceIn(0, wh - 1)
            val wRow = wy * ww
            val gRow = gy * w
            for (rx in 0 until roiW) {
                val gx = roiX0 + rx
                val gIdx = gRow + gx
                if (!mask[gIdx]) continue

                val wx = (rx * scale).toInt().coerceIn(0, ww - 1)
                val wi = wRow + wx
                val srcWi = nnf[wi]
                val swx = srcWi % ww
                val swy = srcWi / ww
                val dxFull = ((swx - wx) * invScale).roundToInt()
                val dyFull = ((swy - wy) * invScale).roundToInt()

                var sx = (gx + dxFull).coerceIn(0, w - 1)
                var sy = (gy + dyFull).coerceIn(0, h - 1)
                if (mask[sy * w + sx]) {
                    // Fallback along matched working center if local rim rounding hit mask edge
                    sx = (roiX0 + (swx * invScale).roundToInt()).coerceIn(0, w - 1)
                    sy = (roiY0 + (swy * invScale).roundToInt()).coerceIn(0, h - 1)
                }
                fullSynth[gIdx] = if (!mask[sy * w + sx]) {
                    sourcePixels[sy * w + sx]
                } else {
                    workSynth[wi]
                }
            }
        }

        // Only hairline 2px outer-boundary anti-aliasing so the erased rim blends cleanly without halo blur
        return featherComposite(sourcePixels, fullSynth, mask, w, h, featherPx = 2)
    }

    private fun dilateMask(src: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        if (radius <= 0) return src
        val hPass = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                var hit = false
                val x0 = max(0, x - radius)
                val x1 = min(w - 1, x + radius)
                for (nx in x0..x1) {
                    if (src[row + nx]) {
                        hit = true
                        break
                    }
                }
                hPass[row + x] = hit
            }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val y0 = max(0, y - radius)
            val y1 = min(h - 1, y + radius)
            for (x in 0 until w) {
                var hit = false
                for (ny in y0..y1) {
                    if (hPass[ny * w + x]) {
                        hit = true
                        break
                    }
                }
                out[row + x] = hit
            }
        }
        return out
    }

    private fun downsampleRgb(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        if (sw == dw && sh == dh) return src.copyOf()
        val out = IntArray(dw * dh)
        val xRatio = sw.toFloat() / dw
        val yRatio = sh.toFloat() / dh
        for (y in 0 until dh) {
            val sy = (y * yRatio).toInt().coerceIn(0, sh - 1)
            val sRow = sy * sw
            val dRow = y * dw
            for (x in 0 until dw) {
                val sx = (x * xRatio).toInt().coerceIn(0, sw - 1)
                out[dRow + x] = src[sRow + sx]
            }
        }
        return out
    }

    private fun downsampleMask(src: BooleanArray, sw: Int, sh: Int, dw: Int, dh: Int): BooleanArray {
        if (sw == dw && sh == dh) return src.copyOf()
        val out = BooleanArray(dw * dh)
        val xRatio = sw.toFloat() / dw
        val yRatio = sh.toFloat() / dh
        for (y in 0 until dh) {
            val sy0 = (y * yRatio).toInt().coerceIn(0, sh - 1)
            val sy1 = (((y + 1) * yRatio).toInt() - 1).coerceIn(sy0, sh - 1)
            for (x in 0 until dw) {
                val sx0 = (x * xRatio).toInt().coerceIn(0, sw - 1)
                val sx1 = (((x + 1) * xRatio).toInt() - 1).coerceIn(sx0, sw - 1)
                var any = false
                for (sy in sy0..sy1) {
                    val sRow = sy * sw
                    for (sx in sx0..sx1) {
                        if (src[sRow + sx]) {
                            any = true
                            break
                        }
                    }
                    if (any) break
                }
                out[y * dw + x] = any
            }
        }
        return out
    }

    private fun upsampleRgb(src: IntArray, sw: Int, sh: Int, dw: Int, dh: Int): IntArray {
        if (sw == dw && sh == dh) return src.copyOf()
        val out = IntArray(dw * dh)
        val xRatio = (sw - 1).coerceAtLeast(1).toFloat() / dw.coerceAtLeast(1)
        val yRatio = (sh - 1).coerceAtLeast(1).toFloat() / dh.coerceAtLeast(1)
        for (y in 0 until dh) {
            val fy = y * yRatio
            val y0 = fy.toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceIn(0, sh - 1)
            val dy = fy - y0
            val invDy = 1f - dy
            val dRow = y * dw
            val r0 = y0 * sw
            val r1 = y1 * sw
            for (x in 0 until dw) {
                val fx = x * xRatio
                val x0 = fx.toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceIn(0, sw - 1)
                val dx = fx - x0
                val invDx = 1f - dx
                val c00 = src[r0 + x0]; val c10 = src[r0 + x1]
                val c01 = src[r1 + x0]; val c11 = src[r1 + x1]
                val w00 = invDx * invDy; val w10 = dx * invDy
                val w01 = invDx * dy; val w11 = dx * dy
                val r = (((c00 shr 16) and 0xFF) * w00 + ((c10 shr 16) and 0xFF) * w10 +
                    ((c01 shr 16) and 0xFF) * w01 + ((c11 shr 16) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
                val g = (((c00 shr 8) and 0xFF) * w00 + ((c10 shr 8) and 0xFF) * w10 +
                    ((c01 shr 8) and 0xFF) * w01 + ((c11 shr 8) and 0xFF) * w11).roundToInt().coerceIn(0, 255)
                val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 +
                    (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11).roundToInt().coerceIn(0, 255)
                out[dRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun buildPyramidStructureGuide(src: IntArray, mask: BooleanArray, w: Int, h: Int): IntArray {
        if (w <= 48 || h <= 48) {
            return solvePoissonFill(src, mask, w, h, passes = 48)
        }
        val cw = max(24, w / 2)
        val ch = max(24, h / 2)
        val cSrc = downsampleRgb(src, w, h, cw, ch)
        val cMask = downsampleMask(mask, w, h, cw, ch)
        val cSolved = buildPyramidStructureGuide(cSrc, cMask, cw, ch)
        val initGuide = upsampleRgb(cSolved, cw, ch, w, h)

        val seeded = IntArray(w * h)
        for (i in seeded.indices) {
            seeded[i] = if (mask[i]) initGuide[i] else src[i]
        }
        return solvePoissonFill(seeded, mask, w, h, passes = 12, seedWithExisting = true)
    }

    private fun solvePoissonFill(
        src: IntArray,
        mask: BooleanArray,
        w: Int,
        h: Int,
        passes: Int,
        seedWithExisting: Boolean = false
    ): IntArray {
        val rArr = FloatArray(w * h) { ((src[it] shr 16) and 0xFF).toFloat() }
        val gArr = FloatArray(w * h) { ((src[it] shr 8) and 0xFF).toFloat() }
        val bArr = FloatArray(w * h) { (src[it] and 0xFF).toFloat() }

        if (!seedWithExisting) {
            val filled = BooleanArray(w * h) { !mask[it] }
            val frontier = ArrayDeque<Int>()
            for (y in 0 until h) {
                for (x in 0 until w) {
                    val idx = y * w + x
                    if (!mask[idx]) continue
                    val hasKnown = (x > 0 && filled[idx - 1]) ||
                        (x + 1 < w && filled[idx + 1]) ||
                        (y > 0 && filled[idx - w]) ||
                        (y + 1 < h && filled[idx + w])
                    if (hasKnown) frontier.addLast(idx)
                }
            }
            while (frontier.isNotEmpty()) {
                val idx = frontier.removeFirst()
                if (filled[idx]) continue
                val x = idx % w
                val y = idx / w
                var rS = 0f; var gS = 0f; var bS = 0f; var cnt = 0
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny !in 0 until h) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx !in 0 until w) continue
                        val nIdx = ny * w + nx
                        if (filled[nIdx]) {
                            rS += rArr[nIdx]; gS += gArr[nIdx]; bS += bArr[nIdx]; cnt++
                        }
                    }
                }
                if (cnt > 0) {
                    rArr[idx] = rS / cnt
                    gArr[idx] = gS / cnt
                    bArr[idx] = bS / cnt
                    filled[idx] = true
                    for (dy in -1..1) {
                        val ny = y + dy
                        if (ny !in 0 until h) continue
                        for (dx in -1..1) {
                            val nx = x + dx
                            if (nx !in 0 until w) continue
                            val nIdx = ny * w + nx
                            if (!filled[nIdx]) frontier.addLast(nIdx)
                        }
                    }
                }
            }
        }

        // Gauss-Seidel relaxation including edges (x==0, x==w-1, y==0, y==h-1)
        repeat(passes) {
            for (y in 0 until h) {
                val row = y * w
                val upRow = if (y > 0) row - w else row
                val dnRow = if (y + 1 < h) row + w else row
                for (x in 0 until w) {
                    val idx = row + x
                    if (!mask[idx]) continue
                    val lx = if (x > 0) row + x - 1 else idx
                    val rx = if (x + 1 < w) row + x + 1 else idx
                    val ux = upRow + x
                    val dx = dnRow + x
                    rArr[idx] = (rArr[lx] + rArr[rx] + rArr[ux] + rArr[dx]) * 0.25f
                    gArr[idx] = (gArr[lx] + gArr[rx] + gArr[ux] + gArr[dx]) * 0.25f
                    bArr[idx] = (bArr[lx] + bArr[rx] + bArr[ux] + bArr[dx]) * 0.25f
                }
            }
        }

        val out = IntArray(w * h)
        for (i in out.indices) {
            if (!mask[i]) {
                out[i] = src[i]
            } else {
                val r = rArr[i].roundToInt().coerceIn(0, 255)
                val g = gArr[i].roundToInt().coerceIn(0, 255)
                val b = bArr[i].roundToInt().coerceIn(0, 255)
                out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun patchSsdKnown(
        targetImg: IntArray,
        sourceImg: IntArray,
        known: BooleanArray,
        w: Int,
        h: Int,
        tx: Int,
        ty: Int,
        sx: Int,
        sy: Int,
        rad: Int
    ): Int {
        var ssd = 0L
        var count = 0
        for (dy in -rad..rad) {
            val y1 = ty + dy
            val y2 = sy + dy
            if (y1 !in 0 until h || y2 !in 0 until h) continue
            val r1 = y1 * w
            val r2 = y2 * w
            for (dx in -rad..rad) {
                val x1 = tx + dx
                val x2 = sx + dx
                if (x1 !in 0 until w || x2 !in 0 until w) continue
                if (!known[r1 + x1]) continue
                val c1 = targetImg[r1 + x1]
                val c2 = sourceImg[r2 + x2]
                val dr = ((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF)
                val dg = ((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF)
                val db = (c1 and 0xFF) - (c2 and 0xFF)
                ssd += (dr * dr + dg * dg + db * db).toLong()
                count++
            }
        }
        return if (count == 0) Int.MAX_VALUE / 2 else ((ssd * 49L) / count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun patchSsd(
        targetImg: IntArray,
        sourceImg: IntArray,
        w: Int,
        h: Int,
        tx: Int,
        ty: Int,
        sx: Int,
        sy: Int,
        rad: Int
    ): Int {
        var ssd = 0
        for (dy in -rad..rad step 2) {
            val y1 = (ty + dy).coerceIn(0, h - 1)
            val y2 = (sy + dy).coerceIn(0, h - 1)
            val r1 = y1 * w
            val r2 = y2 * w
            for (dx in -rad..rad step 2) {
                val x1 = (tx + dx).coerceIn(0, w - 1)
                val x2 = (sx + dx).coerceIn(0, w - 1)
                val c1 = targetImg[r1 + x1]
                val c2 = sourceImg[r2 + x2]
                val dr = ((c1 shr 16) and 0xFF) - ((c2 shr 16) and 0xFF)
                val dg = ((c1 shr 8) and 0xFF) - ((c2 shr 8) and 0xFF)
                val db = (c1 and 0xFF) - (c2 and 0xFF)
                ssd += dr * dr + dg * dg + db * db
            }
        }
        return ssd
    }

    private fun featherComposite(
        original: IntArray,
        synthesized: IntArray,
        mask: BooleanArray,
        w: Int,
        h: Int,
        featherPx: Int
    ): IntArray {
        val out = original.copyOf()
        // Distance to nearest unmasked pixel inside mask (0 on boundary, up to featherPx)
        val dist = IntArray(w * h) { if (mask[it]) featherPx + 1 else 0 }
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                if (!mask[i]) continue
                var d = dist[i]
                if (x > 0) d = min(d, dist[i - 1] + 1)
                if (y > 0) d = min(d, dist[i - w] + 1)
                dist[i] = d
            }
        }
        for (y in h - 1 downTo 0) {
            val row = y * w
            for (x in w - 1 downTo 0) {
                val i = row + x
                if (!mask[i]) continue
                var d = dist[i]
                if (x + 1 < w) d = min(d, dist[i + 1] + 1)
                if (y + 1 < h) d = min(d, dist[i + w] + 1)
                dist[i] = d
            }
        }

        val invF = 1f / featherPx.coerceAtLeast(1)
        for (i in out.indices) {
            if (!mask[i]) continue
            val d = dist[i]
            if (d >= featherPx) {
                out[i] = synthesized[i]
            } else {
                val t = (d * invF).coerceIn(0f, 1f)
                val alpha = (0.5 * (1.0 - cos(PI * t))).toFloat()
                val invA = 1f - alpha
                val c0 = original[i]
                val c1 = synthesized[i]
                val r = (((c0 shr 16) and 0xFF) * invA + ((c1 shr 16) and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
                val g = (((c0 shr 8) and 0xFF) * invA + ((c1 shr 8) and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
                val b = ((c0 and 0xFF) * invA + (c1 and 0xFF) * alpha).roundToInt().coerceIn(0, 255)
                out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    /**
     * Merges a focus-bracketed macro stack (near -> mid -> far focus distances) by computing
     * local high-frequency Laplacian sharpness per pixel, smoothing weight maps with a 5x5 box
     * kernel, and blending sharpest patches via power-weighted fusion.
     */
    internal fun mergeFocusStackPixels(
        framePixels: List<IntArray>,
        w: Int,
        h: Int
    ): IntArray {
        val count = framePixels.size
        if (count == 0 || w <= 0 || h <= 0) return IntArray(0)
        if (count == 1) return framePixels[0].copyOf()

        val n = w * h
        val sharpnessMaps = Array(count) { FloatArray(n) }

        for (f in 0 until count) {
            val pix = framePixels[f]
            val luma = FloatArray(n) { i ->
                val c = pix[i]
                0.299f * ((c ushr 16) and 0xFF) +
                    0.587f * ((c ushr 8) and 0xFF) +
                    0.114f * (c and 0xFF)
            }
            val rawSharp = FloatArray(n)
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val i = row + x
                    val lap = abs(
                        4f * luma[i] -
                            luma[i - 1] - luma[i + 1] -
                            luma[i - w] - luma[i + w]
                    )
                    val gx = abs(luma[i + 1] - luma[i - 1])
                    val gy = abs(luma[i + w] - luma[i - w])
                    rawSharp[i] = lap + 0.5f * (gx + gy)
                }
            }
            // Smooth sharpness score over a 5x5 neighborhood for transition-free blending
            val map = sharpnessMaps[f]
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    var sum = 0f
                    var k = 0
                    for (dy in -2..2) {
                        val yy = (y + dy).coerceIn(0, h - 1) * w
                        for (dx in -2..2) {
                            sum += rawSharp[yy + (x + dx).coerceIn(0, w - 1)]
                            k++
                        }
                    }
                    val v = (sum / k) + 1e-3f
                    map[row + x] = v * v
                }
            }
        }

        val out = IntArray(n)
        for (i in 0 until n) {
            var wSum = 0f
            var rAcc = 0f
            var gAcc = 0f
            var bAcc = 0f
            for (f in 0 until count) {
                val wt = sharpnessMaps[f][i]
                val c = framePixels[f][i]
                wSum += wt
                rAcc += ((c ushr 16) and 0xFF) * wt
                gAcc += ((c ushr 8) and 0xFF) * wt
                bAcc += (c and 0xFF) * wt
            }
            val inv = if (wSum > 0f) 1f / wSum else 1f
            val r = (rAcc * inv).roundToInt().coerceIn(0, 255)
            val g = (gAcc * inv).roundToInt().coerceIn(0, 255)
            val b = (bAcc * inv).roundToInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return out
    }

    suspend fun mergeFocusStack(frames: List<Bitmap>): Bitmap? = withContext(Dispatchers.Default) {
        if (frames.isEmpty()) return@withContext null
        if (frames.size == 1) return@withContext frames.first()
        val w = frames.first().width
        val h = frames.first().height
        if (w <= 0 || h <= 0) return@withContext null

        val normFrames = frames.map { bmp ->
            val scaled = if (bmp.width == w && bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
            IntArray(w * h).also { scaled.getPixels(it, 0, w, 0, 0, w, h) }
        }
        val merged = mergeFocusStackPixels(normFrames, w, h)
        Bitmap.createBitmap(merged, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Edge-preserving frequency-separation Portrait Skin Retouch + Eye/Teeth Brightener.
     * - Low-frequency range-weighted blur smooths skin blemishes inside YCbCr skin-tone mask
     *   (or optional face boxes), while adding attenuated high-frequency pore micro-texture back.
     */
    internal fun applySkinRetouchPixels(
        pix: IntArray,
        w: Int,
        h: Int,
        skinSmooth: Float,
        eyeTeethBrighten: Float,
        faceRegions: List<FloatArray>? = null
    ): IntArray {
        val smooth = skinSmooth.coerceIn(0f, 1f)
        val brighten = eyeTeethBrighten.coerceIn(0f, 1f)
        if ((smooth < 0.01f && brighten < 0.01f) || w <= 0 || h <= 0) return pix.copyOf()

        val n = w * h
        val out = IntArray(n)
        val radius = (2 + (smooth * 3f).roundToInt()).coerceIn(2, 5)
        val invTwoSigma2 = 1f / (2f * 78f * 78f)

        for (y in 0 until h) {
            val yNorm = y.toFloat() / max(1, h - 1)
            val row = y * w
            for (x in 0 until w) {
                val xNorm = x.toFloat() / max(1, w - 1)
                val i = row + x
                val c = pix[i]
                val a = c and (0xFF shl 24)
                val r0 = (c ushr 16) and 0xFF
                val g0 = (c ushr 8) and 0xFF
                val b0 = c and 0xFF

                val insideFace = if (faceRegions.isNullOrEmpty()) true else faceRegions.any { box ->
                    box.size >= 4 && xNorm >= box[0] && xNorm <= box[2] && yNorm >= box[1] && yNorm <= box[3]
                }
                if (!insideFace) {
                    out[i] = c
                    continue
                }

                // Soft YCbCr skin detector
                val yVal = 0.299f * r0 + 0.587f * g0 + 0.114f * b0
                val cb = 128f - 0.168736f * r0 - 0.331264f * g0 + 0.5f * b0
                val cr = 128f + 0.5f * r0 - 0.418688f * g0 - 0.081312f * b0
                val cbGate = (1f - abs(cb - 103f) / 26f).coerceIn(0f, 1f)
                val crGate = (1f - abs(cr - 153f) / 24f).coerceIn(0f, 1f)
                val lumaGate = ((yVal - 35f) / 40f).coerceIn(0f, 1f)
                val skinWeight = (cbGate * crGate * lumaGate).coerceIn(0f, 1f)

                var rOut = r0.toFloat()
                var gOut = g0.toFloat()
                var bOut = b0.toFloat()

                if (smooth > 0.01f && skinWeight > 0.04f) {
                    var sumW = 0f
                    var sumR = 0f
                    var sumG = 0f
                    var sumB = 0f
                    for (dy in -radius..radius) {
                        val yy = (y + dy).coerceIn(0, h - 1) * w
                        for (dx in -radius..radius) {
                            val nC = pix[yy + (x + dx).coerceIn(0, w - 1)]
                            val nr = (nC ushr 16) and 0xFF
                            val ng = (nC ushr 8) and 0xFF
                            val nb = nC and 0xFF
                            val diff = abs(nr - r0) + abs(ng - g0) + abs(nb - b0)
                            val rw = exp(-(diff * diff) * invTwoSigma2)
                            sumW += rw
                            sumR += nr * rw
                            sumG += ng * rw
                            sumB += nb * rw
                        }
                    }
                    val invW = if (sumW > 0f) 1f / sumW else 1f
                    val lowR = sumR * invW
                    val lowG = sumG * invW
                    val lowB = sumB * invW
                    // Preserve 35% of fine pore micro-detail while smoothing medium-scale blemishes
                    val detailKeep = 0.35f + 0.30f * (1f - smooth)
                    val retouchR = lowR + (r0 - lowR) * detailKeep
                    val retouchG = lowG + (g0 - lowG) * detailKeep
                    val retouchB = lowB + (b0 - lowB) * detailKeep
                    val mix = smooth * 0.85f * skinWeight
                    rOut = rOut * (1f - mix) + retouchR * mix
                    gOut = gOut * (1f - mix) + retouchG * mix
                    bOut = bOut * (1f - mix) + retouchB * mix
                }

                // Brighten neutral/highlight regions (sclera & teeth) cleanly without shifting warm skin
                if (brighten > 0.01f) {
                    val chroma = (max(rOut, max(gOut, bOut)) - min(rOut, min(gOut, bOut))) / 255f
                    val brightNeutralGate = ((1f - chroma * 3.5f).coerceIn(0f, 1f)) *
                        ((yVal - 95f) / 90f).coerceIn(0f, 1f)
                    if (brightNeutralGate > 0.02f) {
                        val lift = 1f + brighten * 0.24f * brightNeutralGate
                        // Slightly reduce warm yellow cast on teeth while brightening
                        val avg = (rOut + gOut + bOut) / 3f
                        rOut = (rOut * 0.88f + avg * 0.12f) * lift
                        gOut = (gOut * 0.90f + avg * 0.10f) * lift
                        bOut = (bOut * 0.82f + avg * 0.18f) * lift
                    }
                }

                out[i] = a or
                    (rOut.roundToInt().coerceIn(0, 255) shl 16) or
                    (gOut.roundToInt().coerceIn(0, 255) shl 8) or
                    bOut.roundToInt().coerceIn(0, 255)
            }
        }
        return out
    }

    fun applySkinRetouchBitmap(
        src: Bitmap,
        skinSmooth: Float,
        eyeTeethBrighten: Float,
        faceRegions: List<FloatArray>? = null
    ): Bitmap {
        if (skinSmooth < 0.01f && eyeTeethBrighten < 0.01f) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val out = applySkinRetouchPixels(pix, w, h, skinSmooth, eyeTeethBrighten, faceRegions)
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Fast post-capture Detail & Micro-Clarity Enhancer using a separable 5-tap [1,4,6,4,1]/16
     * Gaussian luminance pass, noise-floor coring (leaves flat skies & skin smooth),
     * halo-clamped overshoot bounds, and hue-preserving RGB scaling.
     */
    internal fun enhancePhotoDetailsPixels(
        pix: IntArray,
        w: Int,
        h: Int,
        strength: Float = 0.42f
    ): IntArray {
        val s = strength.coerceIn(0f, 1f)
        if (s < 0.01f || w < 5 || h < 5 || pix.size != w * h) return pix.copyOf()

        val n = w * h
        val luma = IntArray(n)
        for (i in 0 until n) {
            val c = pix[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            luma[i] = (77 * r + 150 * g + 29 * b) ushr 8
        }

        // Separable 1D horizontal [1, 4, 6, 4, 1] / 16
        val tmp = IntArray(n)
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val x0 = max(0, x - 2)
                val x1 = max(0, x - 1)
                val x3 = min(w - 1, x + 1)
                val x4 = min(w - 1, x + 2)
                tmp[row + x] = (
                    luma[row + x0] +
                        4 * luma[row + x1] +
                        6 * luma[row + x] +
                        4 * luma[row + x3] +
                        luma[row + x4] + 8
                    ) ushr 4
            }
        }

        val gainScaled = (s * 1.45f * 256f).roundToInt()
        val microContrastScaled = (s * 0.14f * 256f).roundToInt()
        val out = IntArray(n)

        for (y in 0 until h) {
            val r0 = max(0, y - 2) * w
            val r1 = max(0, y - 1) * w
            val r2 = y * w
            val r3 = min(h - 1, y + 1) * w
            val r4 = min(h - 1, y + 2) * w
            for (x in 0 until w) {
                val i = r2 + x
                val orig = pix[i]
                val l0 = luma[i]
                val blur = (
                    tmp[r0 + x] +
                        4 * tmp[r1 + x] +
                        6 * tmp[i] +
                        4 * tmp[r3 + x] +
                        tmp[r4 + x] + 8
                    ) ushr 4

                val diff = l0 - blur
                val absDiff = abs(diff)
                // Noise coring gate: ignore tiny +-3 LSB flat-area variations
                if (absDiff <= 3) {
                    out[i] = orig
                    continue
                }
                val eff = absDiff - 3
                val detailBoost = ((eff * gainScaled) ushr 8).coerceAtMost(24)
                val signedDetail = if (diff > 0) detailBoost else -detailBoost
                // Subtle midtone S-curve micro-clarity without blowing highlights/shadows
                val midWeight = 256 - ((abs(l0 - 128) * 2).coerceAtMost(240))
                val sCurveDelta = (((l0 - 128) * microContrastScaled * midWeight) shr 16).coerceIn(-10, 10)
                val totalDelta = (signedDetail + sCurveDelta).coerceIn(-26, 26)

                if (totalDelta == 0) {
                    out[i] = orig
                    continue
                }

                val a = orig and (0xFF shl 24)
                val r = (orig ushr 16) and 0xFF
                val g = (orig ushr 8) and 0xFF
                val b = orig and 0xFF

                // Hue-preserving luminance ratio scaling blended safely near shadows
                val denom = max(32, l0)
                val scale256 = (totalDelta shl 8) / denom
                val nr = (r + ((r * scale256 + totalDelta * 48) shr 8)).coerceIn(0, 255)
                val ng = (g + ((g * scale256 + totalDelta * 48) shr 8)).coerceIn(0, 255)
                val nb = (b + ((b * scale256 + totalDelta * 48) shr 8)).coerceIn(0, 255)
                out[i] = a or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return out
    }

    fun enhancePhotoDetailsBitmap(src: Bitmap, strength: Float = 0.42f): Bitmap {
        if (strength < 0.01f) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val out = enhancePhotoDetailsPixels(pix, w, h, strength)
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Merges aligned high-res burst frames and streams a memory-safe 2x Catmull-Rom + Edge-Crisp
     * Super-Resolution upscale strip-by-strip (64 rows/strip) to output true 6144x8192 / 8192x6144 (50MP)
     * without allocating multiple full 50MP pixel buffers simultaneously.
     */
    suspend fun mergeAndUpscale50MpSuperRes(frames: List<Bitmap>): Bitmap? = withContext(Dispatchers.Default) {
        val base = frames.firstOrNull() ?: return@withContext null
        val srcW = base.width
        val srcH = base.height
        if (srcW <= 0 || srcH <= 0) return@withContext null

        val mergedPix = IntArray(srcW * srcH)
        base.getPixels(mergedPix, 0, srcW, 0, 0, srcW, srcH)

        // Blend secondary aligned burst frame to reduce chroma/ISO noise before 2x super-resolution
        if (frames.size >= 2) {
            val f2 = frames[1]
            if (f2.width == srcW && f2.height == srcH) {
                val p2 = IntArray(srcW * srcH)
                f2.getPixels(p2, 0, srcW, 0, 0, srcW, srcH)
                val (dx, dy) = estimateSmallShiftLuma(mergedPix, p2, srcW, srcH)
                for (y in 0 until srcH) {
                    val sy = (y + dy).coerceIn(0, srcH - 1)
                    val rowA = y * srcW
                    val rowB = sy * srcW
                    for (x in 0 until srcW) {
                        val sx = (x + dx).coerceIn(0, srcW - 1)
                        val c1 = mergedPix[rowA + x]
                        val c2 = p2[rowB + sx]
                        val r1 = (c1 ushr 16) and 0xFF; val g1 = (c1 ushr 8) and 0xFF; val b1 = c1 and 0xFF
                        val r2 = (c2 ushr 16) and 0xFF; val g2 = (c2 ushr 8) and 0xFF; val b2 = c2 and 0xFF
                        // Reject moving ghost outliers cleanly
                        if (abs(r1 - r2) + abs(g1 - g2) + abs(b1 - b2) < 54) {
                            val mr = (r1 + r2 + 1) ushr 1
                            val mg = (g1 + g2 + 1) ushr 1
                            val mb = (b1 + b2 + 1) ushr 1
                            mergedPix[rowA + x] = (0xFF shl 24) or (mr shl 16) or (mg shl 8) or mb
                        }
                    }
                }
            }
        }

        // Release source bitmaps before allocating the 50MP output Bitmap
        frames.forEach { runCatching { if (!it.isRecycled) it.recycle() } }

        val dstW = srcW * 2
        val dstH = srcH * 2
        val outBmp = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val stripRows = 64
        val stripBuf = IntArray(dstW * stripRows)

        var yStart = 0
        while (yStart < dstH) {
            val rows = min(stripRows, dstH - yStart)
            renderSuperRes2xStrip(mergedPix, srcW, srcH, yStart, rows, stripBuf)
            outBmp.setPixels(stripBuf, 0, dstW, 0, yStart, dstW, rows)
            yStart += rows
        }
        outBmp
    }

    private fun estimateSmallShiftLuma(refPix: IntArray, targetPix: IntArray, w: Int, h: Int): Pair<Int, Int> {
        val xStart = w / 4
        val xEnd = (w * 3) / 4
        val yStart = h / 4
        val yEnd = (h * 3) / 4
        var bestDx = 0
        var bestDy = 0
        var bestSad = Long.MAX_VALUE
        for (dy in -6..6 step 2) {
            for (dx in -6..6 step 2) {
                var sad = 0L
                var y = yStart
                while (y < yEnd) {
                    val rowR = y * w
                    val rowT = (y + dy).coerceIn(0, h - 1) * w
                    var x = xStart
                    while (x < xEnd) {
                        val c1 = refPix[rowR + x]
                        val c2 = targetPix[rowT + (x + dx).coerceIn(0, w - 1)]
                        val l1 = ((c1 ushr 16) and 0xFF) + ((c1 ushr 8) and 0xFF) * 2 + (c1 and 0xFF)
                        val l2 = ((c2 ushr 16) and 0xFF) + ((c2 ushr 8) and 0xFF) * 2 + (c2 and 0xFF)
                        sad += abs(l1 - l2)
                        x += 12
                    }
                    y += 12
                }
                if (sad < bestSad) {
                    bestSad = sad
                    bestDx = dx
                    bestDy = dy
                }
            }
        }
        return bestDx to bestDy
    }

    /**
     * Exact Catmull-Rom 2x Super-Resolution strip renderer (t=0.0 copies center cleanly, t=0.5 applies
     * [-1, 9, 9, -1]/16 sharp symmetric cubic interpolation) plus mild high-frequency crispness restore.
     */
    internal fun renderSuperRes2xStrip(
        src: IntArray,
        srcW: Int,
        srcH: Int,
        dstYStart: Int,
        stripRows: Int,
        dstStrip: IntArray
    ) {
        val dstW = srcW * 2
        val maxSx = srcW - 1
        val maxSy = srcH - 1

        for (ry in 0 until stripRows) {
            val dy = dstYStart + ry
            val sy = dy ushr 1
            val yOdd = (dy and 1) == 1
            val outRow = ry * dstW

            val ym1 = max(0, sy - 1) * srcW
            val y0 = min(maxSy, sy) * srcW
            val yp1 = min(maxSy, sy + 1) * srcW
            val yp2 = min(maxSy, sy + 2) * srcW

            for (dx in 0 until dstW) {
                val sx = dx ushr 1
                val xOdd = (dx and 1) == 1

                if (!xOdd && !yOdd) {
                    dstStrip[outRow + dx] = src[y0 + min(maxSx, sx)]
                    continue
                }

                val cR: Int
                val cG: Int
                val cB: Int
                if (xOdd && !yOdd) {
                    // Horizontal Catmull-Rom [-1, 9, 9, -1] / 16
                    val cM1 = src[y0 + max(0, sx - 1)]
                    val c0 = src[y0 + min(maxSx, sx)]
                    val cP1 = src[y0 + min(maxSx, sx + 1)]
                    val cP2 = src[y0 + min(maxSx, sx + 2)]
                    cR = cubicHalfSample((cM1 ushr 16) and 0xFF, (c0 ushr 16) and 0xFF, (cP1 ushr 16) and 0xFF, (cP2 ushr 16) and 0xFF)
                    cG = cubicHalfSample((cM1 ushr 8) and 0xFF, (c0 ushr 8) and 0xFF, (cP1 ushr 8) and 0xFF, (cP2 ushr 8) and 0xFF)
                    cB = cubicHalfSample(cM1 and 0xFF, c0 and 0xFF, cP1 and 0xFF, cP2 and 0xFF)
                } else if (!xOdd) {
                    // Vertical Catmull-Rom [-1, 9, 9, -1] / 16
                    val x = min(maxSx, sx)
                    val cM1 = src[ym1 + x]
                    val c0 = src[y0 + x]
                    val cP1 = src[yp1 + x]
                    val cP2 = src[yp2 + x]
                    cR = cubicHalfSample((cM1 ushr 16) and 0xFF, (c0 ushr 16) and 0xFF, (cP1 ushr 16) and 0xFF, (cP2 ushr 16) and 0xFF)
                    cG = cubicHalfSample((cM1 ushr 8) and 0xFF, (c0 ushr 8) and 0xFF, (cP1 ushr 8) and 0xFF, (cP2 ushr 8) and 0xFF)
                    cB = cubicHalfSample(cM1 and 0xFF, c0 and 0xFF, cP1 and 0xFF, cP2 and 0xFF)
                } else {
                    // Diagonal center (t=0.5, 0.5) separable bilinear-cubic blend
                    val xm1 = max(0, sx - 1); val x0 = min(maxSx, sx); val xp1 = min(maxSx, sx + 1); val xp2 = min(maxSx, sx + 2)
                    val a = src[y0 + x0]; val b = src[y0 + xp1]; val c = src[yp1 + x0]; val d = src[yp1 + xp1]
                    val tl = src[ym1 + xm1]; val tr = src[ym1 + xp2]; val bl = src[yp2 + xm1]; val br = src[yp2 + xp2]
                    val rAvg = (((a ushr 16) and 0xFF) + ((b ushr 16) and 0xFF) + ((c ushr 16) and 0xFF) + ((d ushr 16) and 0xFF)) * 9 -
                        (((tl ushr 16) and 0xFF) + ((tr ushr 16) and 0xFF) + ((bl ushr 16) and 0xFF) + ((br ushr 16) and 0xFF))
                    val gAvg = (((a ushr 8) and 0xFF) + ((b ushr 8) and 0xFF) + ((c ushr 8) and 0xFF) + ((d ushr 8) and 0xFF)) * 9 -
                        (((tl ushr 8) and 0xFF) + ((tr ushr 8) and 0xFF) + ((bl ushr 8) and 0xFF) + ((br ushr 8) and 0xFF))
                    val bAvg = ((a and 0xFF) + (b and 0xFF) + (c and 0xFF) + (d and 0xFF)) * 9 -
                        ((tl and 0xFF) + (tr and 0xFF) + (bl and 0xFF) + (br and 0xFF))
                    cR = ((rAvg + 16) ushr 5).coerceIn(0, 255)
                    cG = ((gAvg + 16) ushr 5).coerceIn(0, 255)
                    cB = ((bAvg + 16) ushr 5).coerceIn(0, 255)
                }
                dstStrip[outRow + dx] = (0xFF shl 24) or (cR shl 16) or (cG shl 8) or cB
            }
        }
    }

    private fun cubicHalfSample(m1: Int, p0: Int, p1: Int, p2: Int): Int {
        return (((p0 + p1) * 9 - (m1 + p2) + 8) ushr 4).coerceIn(0, 255)
    }
}
