package com.hkmtech.luminaaicam.ai

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * High-precision horizontal panorama stitcher featuring:
 * - Cylindrical projection warping (eliminates rectilinear vertical bowing)
 * - Auto pan-direction detection (supports both left-to-right and right-to-left sweeps)
 * - Coarse-to-fine zero-mean luminance + Sobel-gradient alignment (AE/WB invariant)
 * - Overlap RGB gain compensation (smooths auto-exposure shifts across frames)
 * - Dynamic-programming minimum-cost seam cut with narrow raised-cosine feathering
 * - Rectangular border crop for clean seam-free results
 */
object PanoramaStitcher {

    data class PanoramaLiveStrip(
        val bitmap: Bitmap,
        val isRightToLeft: Boolean
    )

    private data class WarpedFrame(
        val width: Int,
        val height: Int,
        val pixels: IntArray // alpha = 255 for valid image pixels, alpha = 0 for empty warp borders
    )

    private data class AlignmentProxy(
        val w: Int,
        val h: Int,
        val luma: IntArray,
        val grad: IntArray,
        val valid: BooleanArray
    )

    private data class MatchResult(
        val dx: Int,
        val dy: Int,
        val normalizedScore: Long
    )

    suspend fun stitchHorizontal(frames: List<Bitmap>): Bitmap? = withContext(Dispatchers.Default) {
        if (frames.isEmpty()) return@withContext null
        if (frames.size == 1) return@withContext frames.first()

        val srcW = frames.first().width.coerceAtLeast(1)
        val srcH = frames.first().height.coerceAtLeast(1)
        val aspect = srcH.toFloat() / srcW.toFloat()
        // Allow up to 1600px width (or capped so long edge stays <= 1600px for 24-frame memory safety)
        val targetW = if (srcH > srcW) {
            (1600f / aspect).roundToInt().coerceAtMost(srcW).coerceAtLeast(64)
        } else {
            srcW.coerceAtMost(1600)
        }
        val targetH = (aspect * targetW).roundToInt().coerceAtLeast(1)

        val rawBuffers = ArrayList<IntArray>(frames.size)
        for (bmp in frames) {
            val scaled = if (bmp.width == targetW && bmp.height == targetH) bmp
            else Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
            val pix = IntArray(targetW * targetH).also { scaled.getPixels(it, 0, targetW, 0, 0, targetW, targetH) }
            if (scaled !== bmp) scaled.recycle()
            rawBuffers.add(pix)
        }

        val result = stitchPixelBuffers(targetW, targetH, rawBuffers, applyCylindrical = true)
            ?: return@withContext frames.first()
        rawBuffers.clear()

        val (outW, outH, outPixels) = result
        Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, outW, 0, 0, outW, outH)
        }
    }

    /**
     * Builds a lightweight stitched horizontal strip bitmap for real-time Panorama slider progress.
     */
    fun buildLivePreviewStrip(frames: List<Bitmap>, stripHeight: Int = 96): PanoramaLiveStrip? {
        if (frames.isEmpty()) return null
        val targetH = stripHeight.coerceIn(48, 160)
        val first = frames.first()
        val targetW = ((first.width.toFloat() / first.height.coerceAtLeast(1)) * targetH)
            .roundToInt().coerceIn(36, 220)

        val rawThumbs = frames.map { bmp ->
            val scaled = if (bmp.width == targetW && bmp.height == targetH) bmp
            else Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
            IntArray(targetW * targetH).also { scaled.getPixels(it, 0, targetW, 0, 0, targetW, targetH) }
        }

        val (outW, outH, outPixels, isRtl) = stitchPixelBuffersInternal(
            targetW = targetW,
            targetH = targetH,
            rawFrames = rawThumbs,
            applyCylindrical = false,
            forceKeepAll = true,
            cropBorders = false
        ) ?: return null

        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, outW, 0, 0, outW, outH)
        }
        return PanoramaLiveStrip(bitmap = bmp, isRightToLeft = isRtl)
    }

    private data class StitchBufferResult(
        val width: Int,
        val height: Int,
        val pixels: IntArray,
        val isRightToLeft: Boolean
    )

    internal fun stitchPixelBuffers(
        targetW: Int,
        targetH: Int,
        rawFrames: List<IntArray>,
        applyCylindrical: Boolean = true
    ): Triple<Int, Int, IntArray>? {
        val res = stitchPixelBuffersInternal(
            targetW = targetW,
            targetH = targetH,
            rawFrames = rawFrames,
            applyCylindrical = applyCylindrical,
            forceKeepAll = false,
            cropBorders = true
        ) ?: return null
        return Triple(res.width, res.height, res.pixels)
    }

    internal fun buildLivePreviewStripFromBuffers(
        targetW: Int,
        targetH: Int,
        rawFrames: List<IntArray>
    ): Triple<Int, Int, IntArray>? {
        val res = stitchPixelBuffersInternal(
            targetW = targetW,
            targetH = targetH,
            rawFrames = rawFrames,
            applyCylindrical = false,
            forceKeepAll = true,
            cropBorders = false
        ) ?: return null
        return Triple(res.width, res.height, res.pixels)
    }

    private fun stitchPixelBuffersInternal(
        targetW: Int,
        targetH: Int,
        rawFrames: List<IntArray>,
        applyCylindrical: Boolean,
        forceKeepAll: Boolean,
        cropBorders: Boolean
    ): StitchBufferResult? {
        if (rawFrames.isEmpty()) return null
        if (rawFrames.size == 1) return StitchBufferResult(targetW, targetH, rawFrames.first().copyOf(), false)

        var warped = if (applyCylindrical) {
            val focalPx = max(targetW, targetH) * 0.96f
            val warpTable = buildCylindricalWarpTable(targetW, targetH, focalPx)
            rawFrames.map { pix -> applyCylindricalWarp(pix, targetW, targetH, warpTable) }
        } else {
            rawFrames.map { pix -> WarpedFrame(targetW, targetH, pix.copyOf()) }
        }

        // Detect pan direction from the first pair that exhibits noticeable sweep movement
        var isRightToLeft = false
        if (warped.size >= 2) {
            val proxy0 = buildProxy(warped[0], targetW.coerceIn(72, 180))
            val minDetectDx = (proxy0.w * 0.05f).roundToInt().coerceAtLeast(4)
            for (probeIdx in 1 until warped.size) {
                val proxyProbe = buildProxy(warped[probeIdx], targetW.coerceIn(72, 180))
                val fwd = findBestStepCoarse(proxy0, proxyProbe)
                val rev = findBestStepCoarse(proxyProbe, proxy0)
                if (fwd.dx >= minDetectDx || rev.dx >= minDetectDx) {
                    if (rev.normalizedScore + 35L < fwd.normalizedScore) {
                        warped = warped.reversed()
                        isRightToLeft = true
                    }
                    break
                }
            }
        }

        // Align sequential frames & drop near-stationary duplicates
        val keptFrames = mutableListOf(warped.first())
        val stepOffsets = mutableListOf<Pair<Int, Int>>() // (stepX, stepY) relative to previous kept frame
        val minKeepStepX = (targetW * 0.03f).roundToInt().coerceAtLeast(if (forceKeepAll) 4 else 8)
        val fallbackPreviewStepX = (targetW * 0.28f).roundToInt().coerceAtLeast(8)

        for (i in 1 until warped.size) {
            val prev = keptFrames.last()
            val curr = warped[i]
            val (estX, estY) = estimateStepCoarseToFine(prev, curr)
            val stepX = if (estX < minKeepStepX) {
                if (forceKeepAll) fallbackPreviewStepX else continue
            } else estX
            val stepY = if (forceKeepAll) estY.coerceIn(-(targetH / 8), targetH / 8) else estY
            keptFrames.add(curr)
            stepOffsets.add(stepX to stepY)
        }

        if (keptFrames.size == 1) {
            return StitchBufferResult(targetW, targetH, rawFrames.first().copyOf(), isRightToLeft)
        }

        // Compute canvas placement coordinates
        val placements = ArrayList<Pair<Int, Int>>(keptFrames.size)
        var curX = 0
        var curY = 0
        var minY = 0
        var maxY = targetH
        placements.add(0 to 0)
        for ((dx, dy) in stepOffsets) {
            curX += dx
            curY += dy
            placements.add(curX to curY)
            minY = min(minY, curY)
            maxY = max(maxY, curY + targetH)
        }

        val outW = (curX + targetW).coerceIn(targetW, 14000)
        val outH = (maxY - minY).coerceIn(targetH, 3400)
        val yShift = -minY

        val canvas = IntArray(outW * outH) // starts transparent (alpha == 0)

        // Blit frame 0 cleanly into canvas
        blitInitialFrame(
            frame = keptFrames[0],
            canvas = canvas,
            canvasW = outW,
            canvasH = outH,
            ox = placements[0].first,
            oy = placements[0].second + yShift
        )

        var currentRightEdge = (placements[0].first + targetW).coerceAtMost(outW)

        // Incrementally blend each subsequent frame using gain compensation + DP min-cost seam cut
        for (idx in 1 until keptFrames.size) {
            val frame = keptFrames[idx]
            val ox = placements[idx].first
            val oy = placements[idx].second + yShift
            if (ox >= outW) break

            val adjustedFrame = compensateOverlapGain(
                canvas = canvas,
                canvasW = outW,
                canvasH = outH,
                incoming = frame,
                ox = ox,
                oy = oy,
                overlapRightLimit = min(currentRightEdge, ox + frame.width)
            )

            compositeWithOptimalSeam(
                canvas = canvas,
                canvasW = outW,
                canvasH = outH,
                incoming = adjustedFrame,
                frameW = frame.width,
                frameH = frame.height,
                ox = ox,
                oy = oy,
                overlapRightLimit = min(currentRightEdge, ox + frame.width)
            )

            currentRightEdge = max(currentRightEdge, min(outW, ox + frame.width))
        }

        if (cropBorders) {
            val (cw, ch, cpix) = cropCleanPanorama(canvas, outW, outH, frameH = targetH)
            val sharpPix = if (cw >= 64 && ch >= 64) applyPanoramaSharpenPixels(cpix, cw, ch, 0.24f) else cpix
            return StitchBufferResult(cw, ch, sharpPix, isRightToLeft)
        }

        // Fixed-height live preview band aligned to frame 0 vertical center
        val stripW = currentRightEdge.coerceIn(targetW, outW)
        val stripH = targetH
        val stripPixels = IntArray(stripW * stripH)
        val bandTop = yShift.coerceIn(0, (outH - stripH).coerceAtLeast(0))
        for (y in 0 until stripH) {
            val srcRow = (bandTop + y) * outW
            val dstRow = y * stripW
            for (x in 0 until stripW) {
                val p = canvas[srcRow + x]
                stripPixels[dstRow + x] = if ((p ushr 24) > 128) p else -0x1000000
            }
        }
        return StitchBufferResult(stripW, stripH, stripPixels, isRightToLeft)
    }

    private fun buildCylindricalWarpTable(w: Int, h: Int, focalPx: Float): IntArray {
        val cx = w * 0.5f
        val cy = h * 0.5f
        // Flat interleaved table [packedSrcX_fixed8, packedSrcY_fixed8] or -1 if out of bounds
        val table = IntArray(w * h * 2)
        val maxXFix = (w - 2) shl 8
        val maxYFix = (h - 2) shl 8

        for (y in 0 until h) {
            val dy = y - cy
            val rowOff = y * w * 2
            for (x in 0 until w) {
                val theta = (x - cx) / focalPx
                val cosT = cos(theta.toDouble()).toFloat()
                if (cosT < 0.25f) {
                    table[rowOff + x * 2] = -1
                    continue
                }
                val tanT = tan(theta.toDouble()).toFloat()
                val sx = (focalPx * tanT + cx) * 256f
                val sy = (dy / cosT + cy) * 256f
                val sxFix = sx.roundToInt()
                val syFix = sy.roundToInt()
                if (sxFix in 0..maxXFix && syFix in 0..maxYFix) {
                    table[rowOff + x * 2] = sxFix
                    table[rowOff + x * 2 + 1] = syFix
                } else {
                    table[rowOff + x * 2] = -1
                }
            }
        }
        return table
    }

    private fun applyCylindricalWarp(srcPix: IntArray, w: Int, h: Int, table: IntArray): WarpedFrame {
        val dstPix = IntArray(w * h)

        for (i in 0 until w * h) {
            val sxFix = table[i * 2]
            if (sxFix < 0) {
                dstPix[i] = 0 // transparent sentinel
                continue
            }
            val syFix = table[i * 2 + 1]
            val x0 = sxFix shr 8
            val y0 = syFix shr 8
            val fx = sxFix and 0xFF
            val fy = syFix and 0xFF
            val invFx = 256 - fx
            val invFy = 256 - fy

            val row0 = y0 * w + x0
            val row1 = row0 + w
            val c00 = srcPix[row0]
            val c10 = srcPix[row0 + 1]
            val c01 = srcPix[row1]
            val c11 = srcPix[row1 + 1]

            val w00 = invFx * invFy
            val w10 = fx * invFy
            val w01 = invFx * fy
            val w11 = fx * fy

            val r = (((c00 shr 16) and 0xFF) * w00 + ((c10 shr 16) and 0xFF) * w10 +
                ((c01 shr 16) and 0xFF) * w01 + ((c11 shr 16) and 0xFF) * w11) ushr 16
            val g = (((c00 shr 8) and 0xFF) * w00 + ((c10 shr 8) and 0xFF) * w10 +
                ((c01 shr 8) and 0xFF) * w01 + ((c11 shr 8) and 0xFF) * w11) ushr 16
            val b = ((c00 and 0xFF) * w00 + (c10 and 0xFF) * w10 +
                (c01 and 0xFF) * w01 + (c11 and 0xFF) * w11) ushr 16

            dstPix[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return WarpedFrame(w, h, dstPix)
    }

    private fun buildProxy(frame: WarpedFrame, targetW: Int): AlignmentProxy {
        val dw = targetW.coerceAtLeast(64)
        val dh = ((frame.height.toFloat() / frame.width.coerceAtLeast(1)) * dw).roundToInt().coerceAtLeast(64)
        val luma = IntArray(dw * dh)
        val grad = IntArray(dw * dh)
        val valid = BooleanArray(dw * dh)

        val scaleX = frame.width.toFloat() / dw.toFloat()
        val scaleY = frame.height.toFloat() / dh.toFloat()

        for (y in 0 until dh) {
            val sy = (y * scaleY).toInt().coerceIn(0, frame.height - 1)
            val srcRow = sy * frame.width
            val dstRow = y * dw
            for (x in 0 until dw) {
                val sx = (x * scaleX).toInt().coerceIn(0, frame.width - 1)
                val c = frame.pixels[srcRow + sx]
                if ((c ushr 24) > 128) {
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    luma[dstRow + x] = (r * 77 + g * 150 + b * 29) shr 8
                    valid[dstRow + x] = true
                }
            }
        }

        for (y in 1 until dh - 1) {
            val row = y * dw
            for (x in 1 until dw - 1) {
                val i = row + x
                if (valid[i] && valid[i - 1] && valid[i + 1] && valid[i - dw] && valid[i + dw]) {
                    val gx = abs(luma[i + 1] - luma[i - 1])
                    val gy = abs(luma[i + dw] - luma[i - dw])
                    grad[i] = (gx + gy).coerceAtMost(255)
                }
            }
        }
        return AlignmentProxy(dw, dh, luma, grad, valid)
    }

    private fun estimateStepCoarseToFine(prev: WarpedFrame, curr: WarpedFrame): Pair<Int, Int> {
        val coarseW = prev.width.coerceIn(72, 180)
        val pCoarse = buildProxy(prev, coarseW)
        val cCoarse = buildProxy(curr, coarseW)
        val coarse = findBestStepCoarse(pCoarse, cCoarse)

        if (prev.width < 220) {
            val outScaleX = prev.width.toFloat() / pCoarse.w.toFloat()
            val outScaleY = prev.height.toFloat() / pCoarse.h.toFloat()
            return (coarse.dx * outScaleX).roundToInt() to (coarse.dy * outScaleY).roundToInt()
        }

        // Refine on higher-resolution 420px proxy around coarse estimate
        val pFine = buildProxy(prev, 420)
        val cFine = buildProxy(curr, 420)
        val fineRatio = pFine.w.toFloat() / pCoarse.w.toFloat()
        val estDx = (coarse.dx * fineRatio).roundToInt()
        val estDy = (coarse.dy * fineRatio).roundToInt()

        val fine = searchWindow(
            prev = pFine,
            curr = cFine,
            dxRange = (estDx - 10).coerceAtLeast(0)..(estDx + 10).coerceAtMost((pFine.w * 0.78f).roundToInt()),
            dyRange = (estDy - 8).coerceAtLeast(-(pFine.h / 5))..(estDy + 8).coerceAtMost(pFine.h / 5),
            stepXInc = 1,
            stepYInc = 1,
            sampleStep = 2
        )

        val outScaleX = prev.width.toFloat() / pFine.w.toFloat()
        val outScaleY = prev.height.toFloat() / pFine.h.toFloat()
        return (fine.dx * outScaleX).roundToInt() to (fine.dy * outScaleY).roundToInt()
    }

    private fun findBestStepCoarse(prev: AlignmentProxy, curr: AlignmentProxy): MatchResult {
        val maxStepX = (prev.w * 0.74f).roundToInt().coerceAtLeast(16)
        val maxDy = (prev.h * 0.16f).roundToInt().coerceAtLeast(12)
        return searchWindow(
            prev = prev,
            curr = curr,
            dxRange = 0..maxStepX,
            dyRange = -maxDy..maxDy,
            stepXInc = 2,
            stepYInc = 2,
            sampleStep = 2
        )
    }

    private fun searchWindow(
        prev: AlignmentProxy,
        curr: AlignmentProxy,
        dxRange: IntRange,
        dyRange: IntRange,
        stepXInc: Int,
        stepYInc: Int,
        sampleStep: Int
    ): MatchResult {
        val dw = prev.w
        val dh = prev.h
        var bestDx = ((dxRange.first + dxRange.last) / 2).coerceAtLeast(1)
        var bestDy = 0
        var bestScore = Long.MAX_VALUE

        for (stepX in dxRange step stepXInc) {
            val overlapW = dw - stepX
            if (overlapW < dw / 6) continue

            for (dy in dyRange step stepYInc) {
                var sumP = 0L
                var sumC = 0L
                var count = 0

                val yStart = max(4, max(0, dy) + 4)
                val yEnd = min(dh - 4, dh + dy - 4)
                if (yEnd - yStart < dh / 3) continue

                // Pass 1: overlap mean luma so AE exposure shift doesn't distort structural match
                var y = yStart
                while (y < yEnd) {
                    val py = y
                    val cy = y - dy
                    val pRow = py * dw
                    val cRow = cy * dw
                    var ox = 4
                    while (ox < overlapW - 4) {
                        val pi = pRow + stepX + ox
                        val ci = cRow + ox
                        if (prev.valid[pi] && curr.valid[ci]) {
                            sumP += prev.luma[pi]
                            sumC += curr.luma[ci]
                            count++
                        }
                        ox += sampleStep
                    }
                    y += sampleStep
                }

                if (count < 60) continue
                val meanP = (sumP / count).toInt()
                val meanC = (sumC / count).toInt()
                val gainFix = ((meanP.coerceAtLeast(1) shl 8) / meanC.coerceAtLeast(1)).coerceIn(170, 380)

                // Pass 2: exposure-normalized luminance difference + gradient edge difference
                var err = 0L
                y = yStart
                while (y < yEnd) {
                    val py = y
                    val cy = y - dy
                    val pRow = py * dw
                    val cRow = cy * dw
                    var ox = 4
                    while (ox < overlapW - 4) {
                        val pi = pRow + stepX + ox
                        val ci = cRow + ox
                        if (prev.valid[pi] && curr.valid[ci]) {
                            val normCurrL = ((curr.luma[ci] - meanC) * gainFix) shr 8
                            val normCurrG = (curr.grad[ci] * gainFix) shr 8
                            val dL = abs((prev.luma[pi] - meanP) - normCurrL)
                            val dG = abs(prev.grad[pi] - normCurrG)
                            err += dL + ((dG * 3) shr 1)
                        }
                        ox += sampleStep
                    }
                    y += sampleStep
                }

                val norm = (err * 100L) / count + (abs(dy) * 35L)
                if (norm < bestScore) {
                    bestScore = norm
                    bestDx = stepX
                    bestDy = dy
                }
            }
        }
        return MatchResult(bestDx, bestDy, bestScore)
    }

    private fun blitInitialFrame(
        frame: WarpedFrame,
        canvas: IntArray,
        canvasW: Int,
        canvasH: Int,
        ox: Int,
        oy: Int
    ) {
        for (y in 0 until frame.height) {
            val dstY = oy + y
            if (dstY !in 0 until canvasH) continue
            val srcRow = y * frame.width
            val dstRow = dstY * canvasW
            for (x in 0 until frame.width) {
                val dstX = ox + x
                if (dstX !in 0 until canvasW) continue
                val p = frame.pixels[srcRow + x]
                if ((p ushr 24) > 128) {
                    canvas[dstRow + dstX] = p
                }
            }
        }
    }

    private fun compensateOverlapGain(
        canvas: IntArray,
        canvasW: Int,
        canvasH: Int,
        incoming: WarpedFrame,
        ox: Int,
        oy: Int,
        overlapRightLimit: Int
    ): IntArray {
        val overlapW = (overlapRightLimit - ox).coerceAtLeast(0)
        if (overlapW < 12) return incoming.pixels

        var sumCanR = 0L; var sumCanG = 0L; var sumCanB = 0L
        var sumIncR = 0L; var sumIncG = 0L; var sumIncB = 0L
        var count = 0

        for (y in 0 until incoming.height step 2) {
            val dstY = oy + y
            if (dstY !in 0 until canvasH) continue
            val srcRow = y * incoming.width
            val dstRow = dstY * canvasW
            for (x in 4 until (overlapW - 4).coerceAtLeast(4) step 2) {
                val cPix = canvas[dstRow + ox + x]
                val fPix = incoming.pixels[srcRow + x]
                if ((cPix ushr 24) > 128 && (fPix ushr 24) > 128) {
                    sumCanR += (cPix shr 16) and 0xFF
                    sumCanG += (cPix shr 8) and 0xFF
                    sumCanB += cPix and 0xFF
                    sumIncR += (fPix shr 16) and 0xFF
                    sumIncG += (fPix shr 8) and 0xFF
                    sumIncB += fPix and 0xFF
                    count++
                }
            }
        }

        if (count < 100) return incoming.pixels

        val avgCanL = ((sumCanR + sumCanG + sumCanB) / 3.0).coerceAtLeast(1.0)
        val avgIncL = ((sumIncR + sumIncG + sumIncB) / 3.0).coerceAtLeast(1.0)
        val lumGain = (avgCanL / avgIncL).toFloat().coerceIn(0.76f, 1.32f)

        val rawR = (sumCanR.toFloat() / sumIncR.coerceAtLeast(1L)).coerceIn(0.76f, 1.32f)
        val rawG = (sumCanG.toFloat() / sumIncG.coerceAtLeast(1L)).coerceIn(0.76f, 1.32f)
        val rawB = (sumCanB.toFloat() / sumIncB.coerceAtLeast(1L)).coerceIn(0.76f, 1.32f)

        // Blend 70% global luma gain + 30% channel WB gain to avoid unnatural color cast
        val gR = lumGain * 0.7f + rawR * 0.3f
        val gG = lumGain * 0.7f + rawG * 0.3f
        val gB = lumGain * 0.7f + rawB * 0.3f

        if (abs(gR - 1f) < 0.015f && abs(gG - 1f) < 0.015f && abs(gB - 1f) < 0.015f) {
            return incoming.pixels
        }

        // Precompute 256-entry LUTs per channel for fast linear scaling
        val lutR = IntArray(256) { i -> (i * gR).roundToInt().coerceIn(0, 255) }
        val lutG = IntArray(256) { i -> (i * gG).roundToInt().coerceIn(0, 255) }
        val lutB = IntArray(256) { i -> (i * gB).roundToInt().coerceIn(0, 255) }

        val out = IntArray(incoming.pixels.size)
        for (i in out.indices) {
            val p = incoming.pixels[i]
            val a = p ushr 24
            if (a > 128) {
                out[i] = (0xFF shl 24) or
                    (lutR[(p shr 16) and 0xFF] shl 16) or
                    (lutG[(p shr 8) and 0xFF] shl 8) or
                    lutB[p and 0xFF]
            }
        }
        return out
    }

    private fun compositeWithOptimalSeam(
        canvas: IntArray,
        canvasW: Int,
        canvasH: Int,
        incoming: IntArray,
        frameW: Int,
        frameH: Int,
        ox: Int,
        oy: Int,
        overlapRightLimit: Int
    ) {
        val overlapW = (overlapRightLimit - ox).coerceAtLeast(0).coerceAtMost(frameW)
        val seamX = if (overlapW >= 24) {
            findOptimalSeam(
                canvas = canvas,
                canvasW = canvasW,
                canvasH = canvasH,
                incoming = incoming,
                frameW = frameW,
                frameH = frameH,
                ox = ox,
                oy = oy,
                overlapW = overlapW
            )
        } else {
            IntArray(frameH) { overlapW / 2 }
        }

        val featherHalf = (overlapW / 7).coerceIn(6, 20)

        for (y in 0 until frameH) {
            val dstY = oy + y
            if (dstY !in 0 until canvasH) continue
            val srcRow = y * frameW
            val dstRow = dstY * canvasW
            val cut = seamX[y]

            for (x in 0 until frameW) {
                val dstX = ox + x
                if (dstX !in 0 until canvasW) continue

                val incPix = incoming[srcRow + x]
                val incValid = (incPix ushr 24) > 128
                if (!incValid) continue

                val canPix = canvas[dstRow + dstX]
                val canValid = (canPix ushr 24) > 128

                if (!canValid) {
                    canvas[dstRow + dstX] = incPix
                } else if (x >= overlapW) {
                    canvas[dstRow + dstX] = incPix
                } else {
                    val leftFeather = cut - featherHalf
                    val rightFeather = cut + featherHalf
                    when {
                        x <= leftFeather -> {
                            // keep 100% canvas (no ghosting)
                        }
                        x >= rightFeather -> {
                            canvas[dstRow + dstX] = incPix
                        }
                        else -> {
                            val t = (x - leftFeather).toFloat() / (rightFeather - leftFeather).coerceAtLeast(1)
                            val alpha = (0.5 * (1.0 - cos(PI * t))).toFloat().coerceIn(0f, 1f)
                            canvas[dstRow + dstX] = lerpOpaqueRgb(canPix, incPix, alpha)
                        }
                    }
                }
            }
        }
    }

    private fun findOptimalSeam(
        canvas: IntArray,
        canvasW: Int,
        canvasH: Int,
        incoming: IntArray,
        frameW: Int,
        frameH: Int,
        ox: Int,
        oy: Int,
        overlapW: Int
    ): IntArray {
        val margin = min(8, overlapW / 6)
        val mid = overlapW / 2
        val dpPrev = IntArray(overlapW)
        val dpCurr = IntArray(overlapW)
        val backPtr = ByteArray(frameH * overlapW)

        // Initialize row 0
        for (x in 0 until overlapW) {
            val edgePenalty = if (x < margin || x >= overlapW - margin) 1500 else abs(x - mid) / 5
            dpPrev[x] = pixelSeamCost(canvas, canvasW, canvasH, incoming, frameW, ox, oy, x, 0) + edgePenalty
        }

        val stepPenalty = 14
        for (y in 1 until frameH) {
            val rowOff = y * overlapW
            for (x in 0 until overlapW) {
                val c0 = dpPrev[x]
                var bestVal = c0
                var dir = 0
                if (x > 0) {
                    val cLeft = dpPrev[x - 1] + stepPenalty
                    if (cLeft < bestVal) {
                        bestVal = cLeft
                        dir = -1
                    }
                }
                if (x + 1 < overlapW) {
                    val cRight = dpPrev[x + 1] + stepPenalty
                    if (cRight < bestVal) {
                        bestVal = cRight
                        dir = 1
                    }
                }
                val edgePenalty = if (x < margin || x >= overlapW - margin) 1500 else abs(x - mid) / 5
                dpCurr[x] = bestVal + pixelSeamCost(canvas, canvasW, canvasH, incoming, frameW, ox, oy, x, y) + edgePenalty
                backPtr[rowOff + x] = dir.toByte()
            }
            System.arraycopy(dpCurr, 0, dpPrev, 0, overlapW)
        }

        // Backtrack minimum-energy vertical seam
        val seam = IntArray(frameH)
        var bestX = mid
        var bestEndCost = Int.MAX_VALUE
        for (x in margin until (overlapW - margin).coerceAtLeast(margin + 1)) {
            if (dpPrev[x] < bestEndCost) {
                bestEndCost = dpPrev[x]
                bestX = x
            }
        }

        var curX = bestX
        for (y in frameH - 1 downTo 0) {
            seam[y] = curX
            val dir = backPtr[y * overlapW + curX].toInt()
            curX = (curX + dir).coerceIn(0, overlapW - 1)
        }
        return seam
    }

    private fun pixelSeamCost(
        canvas: IntArray,
        canvasW: Int,
        canvasH: Int,
        incoming: IntArray,
        frameW: Int,
        ox: Int,
        oy: Int,
        x: Int,
        y: Int
    ): Int {
        val dstY = oy + y
        val dstX = ox + x
        if (dstY !in 0 until canvasH || dstX !in 0 until canvasW) return 400
        val cPix = canvas[dstY * canvasW + dstX]
        val fPix = incoming[y * frameW + x]
        if ((cPix ushr 24) <= 128 || (fPix ushr 24) <= 128) return 20
        val dr = abs(((cPix shr 16) and 0xFF) - ((fPix shr 16) and 0xFF))
        val dg = abs(((cPix shr 8) and 0xFF) - ((fPix shr 8) and 0xFF))
        val db = abs((cPix and 0xFF) - (fPix and 0xFF))
        // Emphasize green luminance + highlight structural disagreement sharply
        val diff = (dr + dg * 2 + db) shr 2
        return (diff * diff) shr 4
    }

    private fun lerpOpaqueRgb(c1: Int, c2: Int, t: Float): Int {
        val inv = 1f - t
        val r = (((c1 shr 16) and 0xFF) * inv + ((c2 shr 16) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val g = (((c1 shr 8) and 0xFF) * inv + ((c2 shr 8) and 0xFF) * t).roundToInt().coerceIn(0, 255)
        val b = ((c1 and 0xFF) * inv + (c2 and 0xFF) * t).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun cropCleanPanorama(canvas: IntArray, outW: Int, outH: Int, frameH: Int): Triple<Int, Int, IntArray> {
        var left = outW
        var right = -1
        for (x in 0 until outW) {
            var validColCount = 0
            for (y in 0 until outH step 4) {
                if ((canvas[y * outW + x] ushr 24) > 128) validColCount++
            }
            if (validColCount > frameH / 8) {
                if (x < left) left = x
                right = x
            }
        }
        if (right <= left + 16) {
            left = 0
            right = outW - 1
        }

        // Trim cylindrical outer edges slightly (2% of frame height or small pad) and keep tightest interior vertical span
        val spanW = right - left + 1
        val edgeTrim = min(14, spanW / 40)
        val cropLeft = (left + edgeTrim).coerceIn(0, outW - 2)
        val cropRight = (right - edgeTrim).coerceIn(cropLeft + 1, outW - 1)

        var cropTop = 0
        var cropBottom = outH - 1
        for (x in cropLeft..cropRight step 4) {
            var firstY = -1
            var lastY = -1
            for (y in 0 until outH) {
                if ((canvas[y * outW + x] ushr 24) > 128) {
                    if (firstY < 0) firstY = y
                    lastY = y
                }
            }
            if (firstY >= 0) {
                cropTop = max(cropTop, firstY)
                cropBottom = min(cropBottom, lastY)
            }
        }

        if (cropBottom - cropTop < frameH / 2) {
            // Fallback safe center vertical band if extreme vertical tilt occurred
            cropTop = ((outH - frameH) / 2).coerceIn(0, (outH - 2).coerceAtLeast(0))
            cropBottom = (cropTop + frameH - 1).coerceAtMost(outH - 1)
        }

        val finalW = (cropRight - cropLeft + 1).coerceAtLeast(1)
        val finalH = (cropBottom - cropTop + 1).coerceAtLeast(1)
        val outPixels = IntArray(finalW * finalH)

        for (y in 0 until finalH) {
            val srcY = cropTop + y
            val srcRow = srcY * outW + cropLeft
            val dstRow = y * finalW
            for (x in 0 until finalW) {
                val p = canvas[srcRow + x]
                outPixels[dstRow + x] = if ((p ushr 24) > 128) p else -0x1000000
            }
        }

        return Triple(finalW, finalH, outPixels)
    }

    /**
     * Gentle high-frequency detail restoration (unsharp mask) to counteract cylindrical
     * bilinear resampling softness across stitched panorama seams.
     */
    internal fun applyPanoramaSharpenPixels(
        pix: IntArray,
        w: Int,
        h: Int,
        strength: Float = 0.24f
    ): IntArray {
        val k = strength.coerceIn(0f, 0.8f)
        if (k < 0.01f || w < 3 || h < 3 || pix.size != w * h) return pix.copyOf()
        val out = pix.copyOf()
        for (y in 1 until h - 1) {
            val rowM = (y - 1) * w
            val row = y * w
            val rowP = (y + 1) * w
            for (x in 1 until w - 1) {
                val i = row + x
                val c = pix[i]
                val a = c and (0xFF shl 24)
                val r0 = (c ushr 16) and 0xFF
                val g0 = (c ushr 8) and 0xFF
                val b0 = c and 0xFF

                val cL = pix[i - 1]; val cR = pix[i + 1]
                val cU = pix[rowM + x]; val cD = pix[rowP + x]
                val avgR = (((cL ushr 16) and 0xFF) + ((cR ushr 16) and 0xFF) +
                    ((cU ushr 16) and 0xFF) + ((cD ushr 16) and 0xFF)) * 0.25f
                val avgG = (((cL ushr 8) and 0xFF) + ((cR ushr 8) and 0xFF) +
                    ((cU ushr 8) and 0xFF) + ((cD ushr 8) and 0xFF)) * 0.25f
                val avgB = ((cL and 0xFF) + (cR and 0xFF) + (cU and 0xFF) + (cD and 0xFF)) * 0.25f

                val nr = (r0 + (r0 - avgR) * k).roundToInt().coerceIn(0, 255)
                val ng = (g0 + (g0 - avgG) * k).roundToInt().coerceIn(0, 255)
                val nb = (b0 + (b0 - avgB) * k).roundToInt().coerceIn(0, 255)
                out[i] = a or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return out
    }
}
