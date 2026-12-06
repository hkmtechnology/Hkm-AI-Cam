package com.hkmtech.luminaaicam.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Shader
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.facemesh.FaceMesh
import com.google.mlkit.vision.facemesh.FaceMeshDetection
import com.google.mlkit.vision.facemesh.FaceMeshDetectorOptions
import com.hkmtech.luminaaicam.model.VideoCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Photorealistic 468-triangle Face Mesh morphing & video synthesis engine.
 *
 * Upgrades for accuracy & realism:
 * 1. Multi-stage resilient face detector:
 *    - Stage 1: Full 468-pt ML Kit [FaceMeshDetection] across all 8 EXIF orientations.
 *    - Stage 2: Zoomed head-crop detection via [FaceDetection] across rotations (0/90/270/180)
 *      when the face is small or slightly tilted, then mapped back into full frame coordinates.
 *    - Stage 3: 133-pt [FaceContour] + Bowyer-Watson Delaunay fallback when 468-pt mesh rejects
 *      glasses/partial occlusion/angles.
 * 2. Complete facial cavity closure: explicitly triangulates `LEFT_EYE`, `RIGHT_EYE`, and the
 *    inner mouth cavity (`UPPER_LIP_BOTTOM` <-> `LOWER_LIP_TOP`) around computed pupil & mouth
 *    center anchors so open/closed smiles, lips, teeth, and pupils morph smoothly without ghosting.
 * 3. Head-balanced similarity alignment + photometric RGB skin-tone matching LUTs + subtle
 *    mid-morph unsharp crispness for natural, high-definition transitions.
 */
class FaceMorphEngine(private val context: Context) {

    data class FaceColorStats(
        val meanR: Float,
        val stdR: Float,
        val meanG: Float,
        val stdG: Float,
        val meanB: Float,
        val stdB: Float
    )

    data class MorphPair(
        val width: Int,
        val height: Int,
        val pixelsA: IntArray,
        val pixelsB: IntArray,
        val ptsAX: FloatArray,
        val ptsAY: FloatArray,
        val ptsBX: FloatArray,
        val ptsBY: FloatArray,
        val triangles: IntArray,
        val statsA: FaceColorStats? = null,
        val statsB: FaceColorStats? = null
    )

    sealed class PrepareResult {
        data class Ready(val pair: MorphPair) : PrepareResult()
        data class Error(val message: String) : PrepareResult()
    }

    private sealed class DetectedLandmarks {
        data class Mesh468(
            val uprightBitmap: Bitmap,
            val points468: FloatArray, // 468 * 2
            val ovalIndices: List<Int>,
            val leftEyeIndices: List<Int>,
            val rightEyeIndices: List<Int>,
            val upperLipBottomIndices: List<Int>,
            val lowerLipTopIndices: List<Int>,
            val baseTriangles: IntArray,
            val leftEyeCenter: PointF,
            val rightEyeCenter: PointF,
            val mouthCenter: PointF
        ) : DetectedLandmarks()

        data class ContoursFallback(
            val uprightBitmap: Bitmap,
            val face: Face
        ) : DetectedLandmarks()
    }

    private val meshDetector by lazy {
        FaceMeshDetection.getClient(
            FaceMeshDetectorOptions.Builder()
                .setUseCase(FaceMeshDetectorOptions.FACE_MESH)
                .build()
        )
    }

    private val fallbackFaceDetector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .setMinFaceSize(0.06f)
                .build()
        )
    }

    suspend fun prepareMorphPair(
        uriA: Uri,
        uriB: Uri,
        width: Int = 640,
        height: Int = 854,
        alignFaces: Boolean = true
    ): PrepareResult = withContext(Dispatchers.Default) {
        val rawA = loadUprightBitmap(uriA, maxDim = 1440)
            ?: return@withContext PrepareResult.Error("Could not load Face A image")
        val rawB = loadUprightBitmap(uriB, maxDim = 1440)
            ?: return@withContext PrepareResult.Error("Could not load Face B image")

        val detA = detectBestFace(rawA, "Face A")
        if (detA.second != null) return@withContext PrepareResult.Error(detA.second!!)
        val detB = detectBestFace(rawB, "Face B")
        if (detB.second != null) return@withContext PrepareResult.Error(detB.second!!)

        val landA = detA.first!!
        val landB = detB.first!!

        val pair = if (landA is DetectedLandmarks.Mesh468 && landB is DetectedLandmarks.Mesh468) {
            buildPairFrom468Meshes(landA, landB, width, height, alignFaces)
        } else {
            // Convert both to unified Contour + Delaunay topology so mixed or occluded pairs work seamlessly!
            val contourA = extractUnifiedContourPoints(landA)
            val contourB = extractUnifiedContourPoints(landB)
            if (contourA == null || contourB == null) {
                return@withContext PrepareResult.Error("Face features obscured — try clearer lighting or less tilt")
            }
            buildPairFromUnifiedContours(contourA, contourB, width, height, alignFaces)
        }

        PrepareResult.Ready(pair)
    }

    private suspend fun detectBestFace(
        sourceBmp: Bitmap,
        label: String
    ): Pair<DetectedLandmarks?, String?> {
        var lastError: String? = null

        // Stage 1: Direct 468-pt FaceMesh on upright image
        try {
            val directMeshes = meshDetector.process(InputImage.fromBitmap(sourceBmp, 0)).await()
            val best = directMeshes.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
            if (best != null && best.allPoints.size >= 468) {
                return meshToDetectedLandmarks(sourceBmp, best, 1f, 0f, 0f) to null
            }
        } catch (t: Throwable) {
            lastError = t.localizedMessage
        }

        // Stage 2: Locate face via FaceDetection across rotations (0, 90, 270, 180), then zoomed head-crop FaceMesh
        for (rotDeg in intArrayOf(0, 90, 270, 180)) {
            val rotatedBmp = if (rotDeg == 0) sourceBmp else rotateBitmapCopy(sourceBmp, rotDeg.toFloat())
            val faces = try {
                fallbackFaceDetector.process(InputImage.fromBitmap(rotatedBmp, 0)).await()
            } catch (t: Throwable) {
                lastError = t.localizedMessage
                emptyList()
            }
            val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() } ?: continue

            // Generous head+hair+neck crop so FaceMesh sees a clear >= 450px face
            val box = face.boundingBox
            val padX = (box.width() * 0.85f).roundToInt()
            val padTop = (box.height() * 1.0f).roundToInt()
            val padBottom = (box.height() * 0.80f).roundToInt()
            val cropLeft = (box.left - padX).coerceIn(0, rotatedBmp.width - 2)
            val cropTop = (box.top - padTop).coerceIn(0, rotatedBmp.height - 2)
            val cropRight = (box.right + padX).coerceIn(cropLeft + 2, rotatedBmp.width)
            val cropBottom = (box.bottom + padBottom).coerceIn(cropTop + 2, rotatedBmp.height)
            val cropW = cropRight - cropLeft
            val cropH = cropBottom - cropTop

            if (cropW >= 32 && cropH >= 32) {
                val desiredCropMax = 960f
                val cropScale = (desiredCropMax / max(cropW, cropH).toFloat()).coerceIn(1f, 4f)
                val scaledCropW = (cropW * cropScale).roundToInt().coerceAtLeast(64)
                val scaledCropH = (cropH * cropScale).roundToInt().coerceAtLeast(64)
                val cropBmp = Bitmap.createBitmap(rotatedBmp, cropLeft, cropTop, cropW, cropH)
                val zoomedCrop = if (scaledCropW != cropW || scaledCropH != cropH) {
                    Bitmap.createScaledBitmap(cropBmp, scaledCropW, scaledCropH, true).also {
                        if (it !== cropBmp) cropBmp.recycle()
                    }
                } else cropBmp

                val zoomedMeshes = runCatching {
                    meshDetector.process(InputImage.fromBitmap(zoomedCrop, 0)).await()
                }.getOrNull().orEmpty()
                val zoomedBest = zoomedMeshes.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                if (zoomedBest != null && zoomedBest.allPoints.size >= 468) {
                    val mapped = meshToDetectedLandmarks(
                        uprightBmp = rotatedBmp,
                        mesh = zoomedBest,
                        invScale = 1f / cropScale,
                        offsetX = cropLeft.toFloat(),
                        offsetY = cropTop.toFloat()
                    )
                    if (zoomedCrop !== rotatedBmp) zoomedCrop.recycle()
                    return mapped to null
                }
                if (zoomedCrop !== rotatedBmp) zoomedCrop.recycle()
            }

            // Stage 3: Fallback using 133-pt FaceContours / landmarks detected on rotatedBmp
            if (face.allContours.isNotEmpty() || face.allLandmarks.isNotEmpty()) {
                return DetectedLandmarks.ContoursFallback(rotatedBmp, face) to null
            }
        }

        val reason = if (!lastError.isNullOrBlank()) {
            "Face scan issue on $label ($lastError)"
        } else {
            "No clear face detected in $label — try brighter lighting or face closer to lens"
        }
        return null to reason
    }

    private fun meshToDetectedLandmarks(
        uprightBmp: Bitmap,
        mesh: FaceMesh,
        invScale: Float,
        offsetX: Float,
        offsetY: Float
    ): DetectedLandmarks.Mesh468 {
        val pts = FloatArray(468 * 2)
        mesh.allPoints.forEach { p ->
            if (p.index in 0 until 468) {
                pts[p.index * 2] = offsetX + p.position.x * invScale
                pts[p.index * 2 + 1] = offsetY + p.position.y * invScale
            }
        }

        fun avgOfIndices(indices: List<Int>, fallbackX: Float, fallbackY: Float): PointF {
            if (indices.isEmpty()) return PointF(fallbackX, fallbackY)
            var sx = 0f
            var sy = 0f
            indices.forEach { idx ->
                sx += pts[idx * 2]
                sy += pts[idx * 2 + 1]
            }
            return PointF(sx / indices.size, sy / indices.size)
        }

        val leftEyeIdx = mesh.getPoints(FaceMesh.LEFT_EYE).map { it.index }.distinct()
        val rightEyeIdx = mesh.getPoints(FaceMesh.RIGHT_EYE).map { it.index }.distinct()
        val upperLipBotIdx = mesh.getPoints(FaceMesh.UPPER_LIP_BOTTOM).map { it.index }.distinct()
        val lowerLipTopIdx = mesh.getPoints(FaceMesh.LOWER_LIP_TOP).map { it.index }.distinct()
        val lowerLipBotIdx = mesh.getPoints(FaceMesh.LOWER_LIP_BOTTOM).map { it.index }.distinct()
        val ovalIdx = mesh.getPoints(FaceMesh.FACE_OVAL).map { it.index }.distinct()

        val lCenter = avgOfIndices(leftEyeIdx, uprightBmp.width * 0.6f, uprightBmp.height * 0.4f)
        val rCenter = avgOfIndices(rightEyeIdx, uprightBmp.width * 0.4f, uprightBmp.height * 0.4f)
        val mouthIndices = (upperLipBotIdx + lowerLipTopIdx + lowerLipBotIdx).distinct()
        val mCenter = avgOfIndices(
            mouthIndices,
            (lCenter.x + rCenter.x) * 0.5f,
            (lCenter.y + rCenter.y) * 0.5f + hypot((lCenter.x - rCenter.x).toDouble(), (lCenter.y - rCenter.y).toDouble()).toFloat() * 0.85f
        )

        val triList = ArrayList<Int>(mesh.allTriangles.size * 3)
        mesh.allTriangles.forEach { tri ->
            val tPts = tri.allPoints
            if (tPts.size == 3) {
                triList.add(tPts[0].index)
                triList.add(tPts[1].index)
                triList.add(tPts[2].index)
            }
        }

        return DetectedLandmarks.Mesh468(
            uprightBitmap = uprightBmp,
            points468 = pts,
            ovalIndices = ovalIdx,
            leftEyeIndices = leftEyeIdx,
            rightEyeIndices = rightEyeIdx,
            upperLipBottomIndices = upperLipBotIdx,
            lowerLipTopIndices = lowerLipTopIdx,
            baseTriangles = triList.toIntArray(),
            leftEyeCenter = lCenter,
            rightEyeCenter = rCenter,
            mouthCenter = mCenter
        )
    }

    private fun buildPairFrom468Meshes(
        landA: DetectedLandmarks.Mesh468,
        landB: DetectedLandmarks.Mesh468,
        width: Int,
        height: Int,
        alignFaces: Boolean
    ): MorphPair {
        val matA = computeBalancedTransform(
            landA.uprightBitmap,
            landA.leftEyeCenter,
            landA.rightEyeCenter,
            landA.mouthCenter,
            width,
            height,
            alignFaces
        )
        val matB = computeBalancedTransform(
            landB.uprightBitmap,
            landB.leftEyeCenter,
            landB.rightEyeCenter,
            landB.mouthCenter,
            width,
            height,
            alignFaces
        )

        val alignedA = warpBitmapClamped(landA.uprightBitmap, matA, width, height)
        val alignedB = warpBitmapClamped(landB.uprightBitmap, matB, width, height)

        val lmCount = 468
        val mappedA = FloatArray(lmCount * 2)
        val mappedB = FloatArray(lmCount * 2)
        matA.mapPoints(mappedA, landA.points468)
        matB.mapPoints(mappedB, landB.points468)

        // Close mouth cavity & eye cavities BEFORE adding halo/border so eyes and lips warp 100% cleanly!
        val augVerts = appendEyeAndMouthCavityCenters(
            lmCount = lmCount,
            mappedAX = FloatArray(lmCount) { mappedA[it * 2] },
            mappedAY = FloatArray(lmCount) { mappedA[it * 2 + 1] },
            mappedBX = FloatArray(lmCount) { mappedB[it * 2] },
            mappedBY = FloatArray(lmCount) { mappedB[it * 2 + 1] },
            leftEyeIndices = landA.leftEyeIndices,
            rightEyeIndices = landA.rightEyeIndices,
            upperLipBottomIndices = landA.upperLipBottomIndices,
            lowerLipTopIndices = landA.lowerLipTopIndices,
            baseTriangles = landA.baseTriangles
        )

        val fullMesh = buildFullCanvasMesh(
            width = width,
            height = height,
            lmAX = augVerts.ax,
            lmAY = augVerts.ay,
            lmBX = augVerts.bx,
            lmBY = augVerts.by,
            ovalOrderedIndices = landA.ovalIndices,
            baseFaceTriangles = augVerts.triangles
        )

        val pixA = IntArray(width * height)
        val pixB = IntArray(width * height)
        alignedA.getPixels(pixA, 0, width, 0, 0, width, height)
        alignedB.getPixels(pixB, 0, width, 0, 0, width, height)

        val statsA = computeFaceColorStats(pixA, width, height, augVerts.ax, augVerts.ay, landA.ovalIndices)
        val statsB = computeFaceColorStats(pixB, width, height, augVerts.bx, augVerts.by, landA.ovalIndices)

        return MorphPair(
            width = width,
            height = height,
            pixelsA = pixA,
            pixelsB = pixB,
            ptsAX = fullMesh.ax,
            ptsAY = fullMesh.ay,
            ptsBX = fullMesh.bx,
            ptsBY = fullMesh.by,
            triangles = fullMesh.triangles,
            statsA = statsA,
            statsB = statsB
        )
    }

    private data class UnifiedContourFace(
        val uprightBitmap: Bitmap,
        val points: List<PointF>,
        val ovalCount: Int,
        val leftEyeCenter: PointF,
        val rightEyeCenter: PointF,
        val mouthCenter: PointF
    )

    private fun extractUnifiedContourPoints(land: DetectedLandmarks): UnifiedContourFace? {
        return when (land) {
            is DetectedLandmarks.Mesh468 -> {
                val contourIndices = buildList {
                    addAll(sampleEvenly(land.ovalIndices, 24))
                    addAll(sampleEvenly(land.leftEyeIndices, 10))
                    addAll(sampleEvenly(land.rightEyeIndices, 10))
                    addAll(sampleEvenly(land.upperLipBottomIndices, 9))
                    addAll(sampleEvenly(land.lowerLipTopIndices, 9))
                }
                val pts = contourIndices.map { idx ->
                    PointF(land.points468[idx * 2], land.points468[idx * 2 + 1])
                }
                UnifiedContourFace(
                    uprightBitmap = land.uprightBitmap,
                    points = pts,
                    ovalCount = min(24, land.ovalIndices.size),
                    leftEyeCenter = land.leftEyeCenter,
                    rightEyeCenter = land.rightEyeCenter,
                    mouthCenter = land.mouthCenter
                )
            }
            is DetectedLandmarks.ContoursFallback -> {
                val face = land.face
                val ovalPts = sampleContourPoints(face.getContour(FaceContour.FACE)?.points, 24)
                if (ovalPts.size < 8) return null
                val lEyePts = sampleContourPoints(face.getContour(FaceContour.LEFT_EYE)?.points, 10)
                val rEyePts = sampleContourPoints(face.getContour(FaceContour.RIGHT_EYE)?.points, 10)
                val uLipPts = sampleContourPoints(face.getContour(FaceContour.UPPER_LIP_BOTTOM)?.points, 9)
                val lLipPts = sampleContourPoints(face.getContour(FaceContour.LOWER_LIP_TOP)?.points, 9)
                val allPts = ovalPts + lEyePts + rEyePts + uLipPts + lLipPts

                val lEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: averagePoints(lEyePts, face.boundingBox.exactCenterX() + face.boundingBox.width() * 0.2f, face.boundingBox.top + face.boundingBox.height() * 0.38f)
                val rEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: averagePoints(rEyePts, face.boundingBox.exactCenterX() - face.boundingBox.width() * 0.2f, face.boundingBox.top + face.boundingBox.height() * 0.38f)
                val mouth = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position ?: averagePoints(uLipPts + lLipPts, face.boundingBox.exactCenterX(), face.boundingBox.top + face.boundingBox.height() * 0.72f)
                UnifiedContourFace(
                    uprightBitmap = land.uprightBitmap,
                    points = allPts,
                    ovalCount = ovalPts.size,
                    leftEyeCenter = lEye,
                    rightEyeCenter = rEye,
                    mouthCenter = mouth
                )
            }
        }
    }

    private fun buildPairFromUnifiedContours(
        cA: UnifiedContourFace,
        cB: UnifiedContourFace,
        width: Int,
        height: Int,
        alignFaces: Boolean
    ): MorphPair {
        val count = min(cA.points.size, cB.points.size)
        val matA = computeBalancedTransform(cA.uprightBitmap, cA.leftEyeCenter, cA.rightEyeCenter, cA.mouthCenter, width, height, alignFaces)
        val matB = computeBalancedTransform(cB.uprightBitmap, cB.leftEyeCenter, cB.rightEyeCenter, cB.mouthCenter, width, height, alignFaces)

        val alignedA = warpBitmapClamped(cA.uprightBitmap, matA, width, height)
        val alignedB = warpBitmapClamped(cB.uprightBitmap, matB, width, height)

        val rawA = FloatArray(count * 2)
        val rawB = FloatArray(count * 2)
        for (i in 0 until count) {
            rawA[i * 2] = cA.points[i].x
            rawA[i * 2 + 1] = cA.points[i].y
            rawB[i * 2] = cB.points[i].x
            rawB[i * 2 + 1] = cB.points[i].y
        }
        val mappedA = FloatArray(count * 2)
        val mappedB = FloatArray(count * 2)
        matA.mapPoints(mappedA, rawA)
        matB.mapPoints(mappedB, rawB)

        val ax = FloatArray(count) { mappedA[it * 2] }
        val ay = FloatArray(count) { mappedA[it * 2 + 1] }
        val bx = FloatArray(count) { mappedB[it * 2] }
        val by = FloatArray(count) { mappedB[it * 2 + 1] }

        val border = buildCanvasPerimeterCcw(width.toFloat(), height.toFloat())
        val totalVerts = count + border.size
        val fullAX = FloatArray(totalVerts)
        val fullAY = FloatArray(totalVerts)
        val fullBX = FloatArray(totalVerts)
        val fullBY = FloatArray(totalVerts)
        System.arraycopy(ax, 0, fullAX, 0, count)
        System.arraycopy(ay, 0, fullAY, 0, count)
        System.arraycopy(bx, 0, fullBX, 0, count)
        System.arraycopy(by, 0, fullBY, 0, count)
        for (i in border.indices) {
            val v = count + i
            fullAX[v] = border[i].first; fullAY[v] = border[i].second
            fullBX[v] = border[i].first; fullBY[v] = border[i].second
        }

        // Delaunay triangulation on midpoint vertices guarantees valid non-overlapping triangles across entire canvas
        val midX = FloatArray(totalVerts) { (fullAX[it] + fullBX[it]) * 0.5f }
        val midY = FloatArray(totalVerts) { (fullAY[it] + fullBY[it]) * 0.5f }
        val tris = delaunayTriangulate(midX, midY, width.toFloat(), height.toFloat())

        val pixA = IntArray(width * height)
        val pixB = IntArray(width * height)
        alignedA.getPixels(pixA, 0, width, 0, 0, width, height)
        alignedB.getPixels(pixB, 0, width, 0, 0, width, height)

        val ovalIndices = (0 until cA.ovalCount.coerceAtMost(count)).toList()
        val statsA = computeFaceColorStats(pixA, width, height, fullAX, fullAY, ovalIndices)
        val statsB = computeFaceColorStats(pixB, width, height, fullBX, fullBY, ovalIndices)

        return MorphPair(
            width = width,
            height = height,
            pixelsA = pixA,
            pixelsB = pixB,
            ptsAX = fullAX,
            ptsAY = fullAY,
            ptsBX = fullBX,
            ptsBY = fullBY,
            triangles = tris,
            statsA = statsA,
            statsB = statsB
        )
    }

    suspend fun renderPreviewBitmap(pair: MorphPair, t: Float): Bitmap = withContext(Dispatchers.Default) {
        val pixels = renderMorphFramePixels(pair, t.coerceIn(0f, 1f), useSmoothstep = false)
        Bitmap.createBitmap(pair.width, pair.height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, pair.width, 0, 0, pair.width, pair.height)
        }
    }

    suspend fun exportMorphVideoMp4(
        pair: MorphPair,
        durationSec: Int,
        fps: Int = 30,
        boomerang: Boolean = false,
        videoCodec: VideoCodec = VideoCodec.H264,
        onProgress: (Float) -> Unit
    ): Uri? = withContext(Dispatchers.Default) {
        val totalFrames = (durationSec.coerceIn(2, 8) * fps.coerceIn(24, 60)).coerceAtLeast(30)
        val tempFile = File(context.cacheDir, "morph_vid_${System.currentTimeMillis()}.mp4")
        val mime = if (videoCodec == VideoCodec.H265 && HeicPhotoEncoder.isH265Supported()) {
            VideoCodec.H265.mimeType
        } else {
            VideoCodec.H264.mimeType
        }
        val bitrate = if (mime == VideoCodec.H265.mimeType) 6_800_000 else 9_000_000
        val encoder = BitmapVideoEncoder(
            outputFile = tempFile,
            width = pair.width,
            height = pair.height,
            fps = fps,
            bitrate = bitrate,
            mimeType = mime
        )

        var ok = false
        val frameBitmap = Bitmap.createBitmap(pair.width, pair.height, Bitmap.Config.ARGB_8888)
        try {
            encoder.start()
            for (f in 0 until totalFrames) {
                val u = f.toFloat() / (totalFrames - 1).coerceAtLeast(1).toFloat()
                val tRaw = if (!boomerang) {
                    ((u - 0.06f) / 0.88f).coerceIn(0f, 1f)
                } else {
                    val loopU = if (u <= 0.5f) u * 2f else (1f - u) * 2f
                    ((loopU - 0.08f) / 0.84f).coerceIn(0f, 1f)
                }
                val framePixels = renderMorphFramePixels(pair, tRaw, useSmoothstep = true)
                frameBitmap.setPixels(framePixels, 0, pair.width, 0, 0, pair.width, pair.height)
                encoder.encodeBitmap(frameBitmap)
                if (f % 3 == 0 || f == totalFrames - 1) {
                    onProgress((f + 1).toFloat() / totalFrames.toFloat())
                }
            }
            ok = encoder.finish()
        } catch (_: Throwable) {
            runCatching { encoder.finish() }
            ok = false
        }

        if (!ok) {
            tempFile.delete()
            return@withContext null
        }

        val saved = VideoMediaStoreUtils.saveMp4ToGallery(context, tempFile, "hkmtech_MORPH")
        tempFile.delete()
        saved
    }

    private fun computeBalancedTransform(
        bmp: Bitmap,
        eyeA: PointF,
        eyeB: PointF,
        mouth: PointF,
        outW: Int,
        outH: Int,
        alignFaces: Boolean
    ): Matrix {
        val m = Matrix()
        if (!alignFaces) {
            val scale = max(outW.toFloat() / bmp.width, outH.toFloat() / bmp.height)
            val dx = (outW - bmp.width * scale) * 0.5f
            val dy = (outH - bmp.height * scale) * 0.5f
            m.setScale(scale, scale)
            m.postTranslate(dx, dy)
            return m
        }

        val eyeMidX = (eyeA.x + eyeB.x) * 0.5f
        val eyeMidY = (eyeA.y + eyeB.y) * 0.5f
        val upX = eyeMidX - mouth.x
        val upY = eyeMidY - mouth.y
        val rightVecX = -upY
        val rightVecY = upX
        val dot = (eyeB.x - eyeA.x) * rightVecX + (eyeB.y - eyeA.y) * rightVecY

        val leftOnScreen = if (dot >= 0f) eyeA else eyeB
        val rightOnScreen = if (dot >= 0f) eyeB else eyeA

        val iod = hypot((rightOnScreen.x - leftOnScreen.x).toDouble(), (rightOnScreen.y - leftOnScreen.y).toDouble()).toFloat().coerceAtLeast(10f)
        val emDist = hypot((eyeMidX - mouth.x).toDouble(), (eyeMidY - mouth.y).toDouble()).toFloat().coerceAtLeast(10f)

        // Blend inter-ocular distance with eye-to-mouth height so vertical proportions also stay consistent
        val desiredIod = outW * 0.28f
        val desiredEm = outH * 0.24f
        val iodScale = desiredIod / iod
        val emScale = desiredEm / emDist
        val scale = (iodScale * 0.65f + emScale * 0.35f).coerceIn(0.15f, 12f)

        val angleDeg = Math.toDegrees(atan2((rightOnScreen.y - leftOnScreen.y).toDouble(), (rightOnScreen.x - leftOnScreen.x).toDouble())).toFloat()

        // Anchor midpoint between eye line & upper nose so forehead, hair, lips, and chin all fit comfortably
        val anchorSrcX = eyeMidX * 0.72f + mouth.x * 0.28f
        val anchorSrcY = eyeMidY * 0.72f + mouth.y * 0.28f

        m.postTranslate(-anchorSrcX, -anchorSrcY)
        m.postRotate(-angleDeg)
        m.postScale(scale, scale)
        m.postTranslate(outW * 0.50f, outH * 0.48f)
        return m
    }

    private fun warpBitmapClamped(src: Bitmap, matrix: Matrix, outW: Int, outH: Int): Bitmap {
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(matrix)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.shader = shader
        }
        canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), paint)
        return out
    }

    private fun rotateBitmapCopy(src: Bitmap, deg: Float): Bitmap {
        if (deg == 0f) return src
        val m = Matrix().apply { postRotate(deg) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun loadUprightBitmap(uri: Uri, maxDim: Int): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

            var sample = 1
            while ((opts.outWidth / sample) > maxDim * 2 || (opts.outHeight / sample) > maxDim * 2) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val orientation = context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL

            val maxCur = max(raw.width, raw.height)
            val downScale = if (maxCur > maxDim) maxDim.toFloat() / maxCur.toFloat() else 1f
            if (orientation == ExifInterface.ORIENTATION_NORMAL && downScale == 1f) return raw

            val mat = Matrix().apply {
                if (downScale < 1f) postScale(downScale, downScale)
                when (orientation) {
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> {
                        postRotate(90f); postScale(-1f, 1f)
                    }
                    ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                    ExifInterface.ORIENTATION_TRANSVERSE -> {
                        postRotate(270f); postScale(-1f, 1f)
                    }
                    ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                }
            }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, mat, true).also {
                if (it !== raw) raw.recycle()
            }
        }.getOrNull()
    }

    private fun sampleEvenly(list: List<Int>, target: Int): List<Int> {
        if (list.size <= target) return list
        return List(target) { i ->
            val idx = ((i.toFloat() / target) * list.size).toInt().coerceIn(0, list.lastIndex)
            list[idx]
        }
    }

    private fun sampleContourPoints(list: List<PointF>?, target: Int): List<PointF> {
        if (list.isNullOrEmpty()) return emptyList()
        if (list.size == target) return list
        return List(target) { i ->
            val f = (i.toFloat() / (target - 1).coerceAtLeast(1)) * (list.size - 1)
            val lo = f.toInt().coerceIn(0, list.lastIndex)
            val hi = (lo + 1).coerceAtMost(list.lastIndex)
            val frac = f - lo
            PointF(
                list[lo].x * (1f - frac) + list[hi].x * frac,
                list[lo].y * (1f - frac) + list[hi].y * frac
            )
        }
    }

    private fun averagePoints(list: List<PointF>, fx: Float, fy: Float): PointF {
        if (list.isEmpty()) return PointF(fx, fy)
        return PointF(list.map { it.x }.average().toFloat(), list.map { it.y }.average().toFloat())
    }

    companion object {

        internal data class AugmentedVerts(
            val ax: FloatArray,
            val ay: FloatArray,
            val bx: FloatArray,
            val by: FloatArray,
            val triangles: IntArray
        )

        internal data class FullCanvasMesh(
            val ax: FloatArray,
            val ay: FloatArray,
            val bx: FloatArray,
            val by: FloatArray,
            val triangles: IntArray
        )

        /**
         * Closes the 3 hollow cavities inside ML Kit FaceMesh (`LEFT_EYE`, `RIGHT_EYE`, and
         * inner mouth between `UPPER_LIP_BOTTOM` and `LOWER_LIP_TOP`) around computed pupil & mouth
         * center vertices so teeth, tongue, lip vermilion edges, and irises morph accurately.
         */
        internal fun appendEyeAndMouthCavityCenters(
            lmCount: Int,
            mappedAX: FloatArray,
            mappedAY: FloatArray,
            mappedBX: FloatArray,
            mappedBY: FloatArray,
            leftEyeIndices: List<Int>,
            rightEyeIndices: List<Int>,
            upperLipBottomIndices: List<Int>,
            lowerLipTopIndices: List<Int>,
            baseTriangles: IntArray
        ): AugmentedVerts {
            val extraAX = ArrayList<Float>(4)
            val extraAY = ArrayList<Float>(4)
            val extraBX = ArrayList<Float>(4)
            val extraBY = ArrayList<Float>(4)
            val triOut = ArrayList<Int>(baseTriangles.size + 180)
            for (v in baseTriangles) triOut.add(v)

            fun addCavityFan(ringIndices: List<Int>) {
                if (ringIndices.size < 3) return
                val ordered = orderIndicesCcwAroundCentroid(ringIndices, mappedAX, mappedAY)
                val centerIdx = lmCount + extraAX.size
                extraAX.add(ordered.map { mappedAX[it] }.average().toFloat())
                extraAY.add(ordered.map { mappedAY[it] }.average().toFloat())
                extraBX.add(ordered.map { mappedBX[it] }.average().toFloat())
                extraBY.add(ordered.map { mappedBY[it] }.average().toFloat())
                for (i in ordered.indices) {
                    val v0 = ordered[i]
                    val v1 = ordered[(i + 1) % ordered.size]
                    triOut.add(v0); triOut.add(v1); triOut.add(centerIdx)
                }
            }

            addCavityFan(leftEyeIndices)
            addCavityFan(rightEyeIndices)

            // Order UPPER_LIP_BOTTOM left->right and LOWER_LIP_TOP right->left along mouth axis
            // so even deep smiles/frowns form a non-crossing closed mouth cavity loop.
            val upperClean = upperLipBottomIndices.distinct()
            val lowerClean = lowerLipTopIndices.distinct()
            val combinedMouth = (upperClean + lowerClean).distinct()
            if (combinedMouth.size >= 4) {
                val minMouthIdx = combinedMouth.minByOrNull { mappedAX[it] } ?: combinedMouth.first()
                val maxMouthIdx = combinedMouth.maxByOrNull { mappedAX[it] } ?: combinedMouth.last()
                val axisX = mappedAX[maxMouthIdx] - mappedAX[minMouthIdx]
                val axisY = mappedAY[maxMouthIdx] - mappedAY[minMouthIdx]
                val len = hypot(axisX.toDouble(), axisY.toDouble()).toFloat().coerceAtLeast(1f)
                val ux = axisX / len
                val uy = axisY / len
                fun mouthProj(idx: Int): Float = (mappedAX[idx] - mappedAX[minMouthIdx]) * ux + (mappedAY[idx] - mappedAY[minMouthIdx]) * uy

                val upperSorted = upperClean.sortedBy { mouthProj(it) }
                val lowerSorted = lowerClean.sortedByDescending { mouthProj(it) }
                val orderedMouthLoop = (upperSorted + lowerSorted).distinct()
                if (orderedMouthLoop.size >= 3) {
                    val mCenterIdx = lmCount + extraAX.size
                    extraAX.add(orderedMouthLoop.map { mappedAX[it] }.average().toFloat())
                    extraAY.add(orderedMouthLoop.map { mappedAY[it] }.average().toFloat())
                    extraBX.add(orderedMouthLoop.map { mappedBX[it] }.average().toFloat())
                    extraBY.add(orderedMouthLoop.map { mappedBY[it] }.average().toFloat())
                    for (i in orderedMouthLoop.indices) {
                        val v0 = orderedMouthLoop[i]
                        val v1 = orderedMouthLoop[(i + 1) % orderedMouthLoop.size]
                        triOut.add(v0); triOut.add(v1); triOut.add(mCenterIdx)
                    }
                }
            }

            val total = lmCount + extraAX.size
            val ax = FloatArray(total)
            val ay = FloatArray(total)
            val bx = FloatArray(total)
            val by = FloatArray(total)
            System.arraycopy(mappedAX, 0, ax, 0, lmCount)
            System.arraycopy(mappedAY, 0, ay, 0, lmCount)
            System.arraycopy(mappedBX, 0, bx, 0, lmCount)
            System.arraycopy(mappedBY, 0, by, 0, lmCount)
            for (i in extraAX.indices) {
                val idx = lmCount + i
                ax[idx] = extraAX[i]; ay[idx] = extraAY[i]
                bx[idx] = extraBX[i]; by[idx] = extraBY[i]
            }
            return AugmentedVerts(ax, ay, bx, by, triOut.toIntArray())
        }

        internal fun buildFullCanvasMesh(
            width: Int,
            height: Int,
            lmAX: FloatArray,
            lmAY: FloatArray,
            lmBX: FloatArray,
            lmBY: FloatArray,
            ovalOrderedIndices: List<Int>,
            baseFaceTriangles: IntArray
        ): FullCanvasMesh {
            val lmCount = lmAX.size
            val cleanOval = orderIndicesCcwAroundCentroid(ovalOrderedIndices, lmAX, lmAY)
            val haloCount = cleanOval.size

            val borderCoords = buildCanvasPerimeterCcw(width.toFloat(), height.toFloat())
            val borderCount = borderCoords.size
            val totalVerts = lmCount + haloCount + borderCount

            val ax = FloatArray(totalVerts)
            val ay = FloatArray(totalVerts)
            val bx = FloatArray(totalVerts)
            val by = FloatArray(totalVerts)

            System.arraycopy(lmAX, 0, ax, 0, lmCount)
            System.arraycopy(lmAY, 0, ay, 0, lmCount)
            System.arraycopy(lmBX, 0, bx, 0, lmCount)
            System.arraycopy(lmBY, 0, by, 0, lmCount)

            val cxA = cleanOval.map { lmAX[it] }.average().toFloat()
            val cyA = cleanOval.map { lmAY[it] }.average().toFloat()
            val cxB = cleanOval.map { lmBX[it] }.average().toFloat()
            val cyB = cleanOval.map { lmBY[it] }.average().toFloat()

            val padX = width * 0.04f
            val padY = height * 0.04f

            for (i in 0 until haloCount) {
                val oi = cleanOval[i]
                val vIdx = lmCount + i
                val dxA = lmAX[oi] - cxA
                val dyA = lmAY[oi] - cyA
                val dxB = lmBX[oi] - cxB
                val dyB = lmBY[oi] - cyB
                ax[vIdx] = (cxA + dxA * 1.48f).coerceIn(padX, width - 1f - padX)
                ay[vIdx] = (cyA + dyA * 1.58f).coerceIn(padY, height - 1f - padY)
                bx[vIdx] = (cxB + dxB * 1.48f).coerceIn(padX, width - 1f - padX)
                by[vIdx] = (cyB + dyB * 1.58f).coerceIn(padY, height - 1f - padY)
            }

            val borderStart = lmCount + haloCount
            for (i in 0 until borderCount) {
                val vIdx = borderStart + i
                val (bxp, byp) = borderCoords[i]
                ax[vIdx] = bxp; ay[vIdx] = byp
                bx[vIdx] = bxp; by[vIdx] = byp
            }

            val triOut = ArrayList<Int>(baseFaceTriangles.size + (haloCount * 3 + borderCount) * 3)
            for (v in baseFaceTriangles) triOut.add(v)

            if (haloCount >= 3) {
                for (i in 0 until haloCount) {
                    val next = (i + 1) % haloCount
                    val o0 = cleanOval[i]
                    val o1 = cleanOval[next]
                    val h0 = lmCount + i
                    val h1 = lmCount + next
                    triOut.add(o0); triOut.add(o1); triOut.add(h1)
                    triOut.add(o0); triOut.add(h1); triOut.add(h0)
                }

                val borderStartOffset = findClosestIndexByAngle(
                    ax[lmCount] - width * 0.5f,
                    ay[lmCount] - height * 0.5f,
                    borderCoords,
                    width * 0.5f,
                    height * 0.5f
                )
                var hi = 0
                var bi = 0
                while (hi < haloCount || bi < borderCount) {
                    val hCur = lmCount + (hi % haloCount)
                    val hNext = lmCount + ((hi + 1) % haloCount)
                    val bCur = borderStart + ((borderStartOffset + bi) % borderCount)
                    val bNext = borderStart + ((borderStartOffset + bi + 1) % borderCount)

                    val ratioH = hi.toFloat() / haloCount.toFloat()
                    val ratioB = bi.toFloat() / borderCount.toFloat()
                    if (hi < haloCount && (bi >= borderCount || ratioH <= ratioB)) {
                        triOut.add(hCur); triOut.add(hNext); triOut.add(bCur)
                        hi++
                    } else {
                        triOut.add(hCur); triOut.add(bNext); triOut.add(bCur)
                        bi++
                    }
                }
            }

            return FullCanvasMesh(ax = ax, ay = ay, bx = bx, by = by, triangles = triOut.toIntArray())
        }

        internal fun computeFaceColorStats(
            pixels: IntArray,
            w: Int,
            h: Int,
            ptsX: FloatArray,
            ptsY: FloatArray,
            ovalIndices: List<Int>
        ): FaceColorStats? {
            if (ovalIndices.isEmpty()) return null
            var minX = w - 1f; var maxX = 0f
            var minY = h - 1f; var maxY = 0f
            ovalIndices.forEach { idx ->
                val x = ptsX[idx]; val y = ptsY[idx]
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
            val x0 = (minX + (maxX - minX) * 0.15f).toInt().coerceIn(0, w - 1)
            val x1 = (maxX - (maxX - minX) * 0.15f).toInt().coerceIn(x0 + 1, w)
            val y0 = (minY + (maxY - minY) * 0.15f).toInt().coerceIn(0, h - 1)
            val y1 = (maxY - (maxY - minY) * 0.15f).toInt().coerceIn(y0 + 1, h)

            var sumR = 0.0; var sumG = 0.0; var sumB = 0.0
            var sqR = 0.0; var sqG = 0.0; var sqB = 0.0
            var n = 0
            for (y in y0 until y1 step 2) {
                val row = y * w
                for (x in x0 until x1 step 2) {
                    val c = pixels[row + x]
                    val r = ((c shr 16) and 0xFF).toDouble()
                    val g = ((c shr 8) and 0xFF).toDouble()
                    val b = (c and 0xFF).toDouble()
                    sumR += r; sumG += g; sumB += b
                    sqR += r * r; sqG += g * g; sqB += b * b
                    n++
                }
            }
            if (n < 16) return null
            val invN = 1.0 / n
            val mR = sumR * invN; val mG = sumG * invN; val mB = sumB * invN
            val sR = sqrt(max(16.0, sqR * invN - mR * mR)).toFloat()
            val sG = sqrt(max(16.0, sqG * invN - mG * mG)).toFloat()
            val sB = sqrt(max(16.0, sqB * invN - mB * mB)).toFloat()
            return FaceColorStats(mR.toFloat(), sR, mG.toFloat(), sG, mB.toFloat(), sB)
        }

        private fun orderIndicesCcwAroundCentroid(
            indices: List<Int>,
            x: FloatArray,
            y: FloatArray
        ): List<Int> {
            if (indices.size < 3) return indices
            val cx = indices.map { x[it] }.average().toFloat()
            val cy = indices.map { y[it] }.average().toFloat()
            return indices.sortedBy { idx ->
                atan2((y[idx] - cy).toDouble(), (x[idx] - cx).toDouble())
            }
        }

        private fun buildCanvasPerimeterCcw(w: Float, h: Float): List<Pair<Float, Float>> {
            val maxX = w - 1f
            val maxY = h - 1f
            return listOf(
                maxX to h * 0.5f,
                maxX to h * 0.75f,
                maxX to maxY,
                w * 0.75f to maxY,
                w * 0.5f to maxY,
                w * 0.25f to maxY,
                0f to maxY,
                0f to h * 0.75f,
                0f to h * 0.5f,
                0f to h * 0.25f,
                0f to 0f,
                w * 0.25f to 0f,
                w * 0.5f to 0f,
                w * 0.75f to 0f,
                maxX to 0f,
                maxX to h * 0.25f
            )
        }

        private fun findClosestIndexByAngle(
            hx: Float,
            hy: Float,
            border: List<Pair<Float, Float>>,
            cx: Float,
            cy: Float
        ): Int {
            val targetAngle = atan2(hy.toDouble(), hx.toDouble())
            var bestIdx = 0
            var bestDiff = Double.MAX_VALUE
            border.forEachIndexed { idx, (bx, by) ->
                val ang = atan2((by - cy).toDouble(), (bx - cx).toDouble())
                var diff = abs(ang - targetAngle)
                if (diff > PI) diff = 2.0 * PI - diff
                if (diff < bestDiff) {
                    bestDiff = diff
                    bestIdx = idx
                }
            }
            return bestIdx
        }

        /**
         * Clean Bowyer-Watson 2D Delaunay triangulation for contour fallback meshes.
         */
        internal fun delaunayTriangulate(
            ptsX: FloatArray,
            ptsY: FloatArray,
            w: Float,
            h: Float
        ): IntArray {
            val n = ptsX.size
            val vx = FloatArray(n + 3)
            val vy = FloatArray(n + 3)
            System.arraycopy(ptsX, 0, vx, 0, n)
            System.arraycopy(ptsY, 0, vy, 0, n)

            // Super-triangle containing full [0..w, 0..h] canvas
            val dMax = max(w, h) * 4f
            vx[n] = -dMax; vy[n] = -dMax
            vx[n + 1] = dMax * 2f; vy[n + 1] = -dMax
            vx[n + 2] = 0f; vy[n + 2] = dMax * 2f

            val tris = ArrayList<Triple<Int, Int, Int>>(n * 2)
            tris.add(Triple(n, n + 1, n + 2))

            fun inCircumcircle(pIdx: Int, tri: Triple<Int, Int, Int>): Boolean {
                val ax = vx[tri.first].toDouble(); val ay = vy[tri.first].toDouble()
                val bx = vx[tri.second].toDouble(); val by = vy[tri.second].toDouble()
                val cx = vx[tri.third].toDouble(); val cy = vy[tri.third].toDouble()
                val px = vx[pIdx].toDouble(); val py = vy[pIdx].toDouble()
                val d = 2.0 * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by))
                if (abs(d) < 1e-6) return false
                val a2 = ax * ax + ay * ay
                val b2 = bx * bx + by * by
                val c2 = cx * cx + cy * cy
                val ux = (a2 * (by - cy) + b2 * (cy - ay) + c2 * (ay - by)) / d
                val uy = (a2 * (cx - bx) + b2 * (ax - cx) + c2 * (bx - ax)) / d
                val r2 = (ax - ux) * (ax - ux) + (ay - uy) * (ay - uy)
                val dist2 = (px - ux) * (px - ux) + (py - uy) * (py - uy)
                return dist2 <= r2 + 1e-5
            }

            for (p in 0 until n) {
                val bad = ArrayList<Triple<Int, Int, Int>>()
                for (t in tris) {
                    if (inCircumcircle(p, t)) bad.add(t)
                }
                val edgeCounts = HashMap<Long, Int>()
                val edgeList = ArrayList<Pair<Int, Int>>()
                fun addEdge(u: Int, v: Int) {
                    val a = min(u, v); val b = max(u, v)
                    val key = (a.toLong() shl 20) or b.toLong()
                    val count = (edgeCounts[key] ?: 0) + 1
                    edgeCounts[key] = count
                    if (count == 1) edgeList.add(a to b)
                }
                for (t in bad) {
                    addEdge(t.first, t.second)
                    addEdge(t.second, t.third)
                    addEdge(t.third, t.first)
                }
                tris.removeAll(bad.toSet())
                for ((e0, e1) in edgeList) {
                    val key = (e0.toLong() shl 20) or e1.toLong()
                    if (edgeCounts[key] == 1) {
                        tris.add(Triple(e0, e1, p))
                    }
                }
            }

            val out = ArrayList<Int>(tris.size * 3)
            for (t in tris) {
                if (t.first < n && t.second < n && t.third < n) {
                    out.add(t.first); out.add(t.second); out.add(t.third)
                }
            }
            return out.toIntArray()
        }

        private fun buildToneLut(
            srcMean: Float,
            srcStd: Float,
            dstMean: Float,
            dstStd: Float,
            blendWeight: Float
        ): IntArray {
            val lut = IntArray(256)
            val gain = (dstStd / srcStd.coerceAtLeast(8f)).coerceIn(0.65f, 1.55f)
            val effGain = 1f + (gain - 1f) * blendWeight
            val tgtMean = srcMean + (dstMean - srcMean) * blendWeight
            for (v in 0..255) {
                val mapped = tgtMean + (v - srcMean) * effGain
                lut[v] = mapped.roundToInt().coerceIn(0, 255)
            }
            return lut
        }

        /**
         * Piecewise affine barycentric warp + photometric skin/lip color matching + subtle mid-morph sharpening.
         */
        internal fun renderMorphFramePixels(
            pair: MorphPair,
            t: Float,
            useSmoothstep: Boolean = true
        ): IntArray {
            val clampedT = t.coerceIn(0f, 1f)
            val sT = if (useSmoothstep) {
                (0.5 - 0.5 * cos(PI * clampedT)).toFloat()
            } else {
                clampedT
            }
            val invT = 1f - sT

            // Prepare photometric skin-tone harmonization LUTs peaking gently at t = 0.5 and vanishing at 0 / 1
            val sA = pair.statsA
            val sB = pair.statsB
            val toneWeight = (sin(PI * sT).toFloat() * 0.70f).coerceIn(0f, 0.70f)
            val useToneLut = sA != null && sB != null && toneWeight > 0.02f
            val lutAR: IntArray?; val lutAG: IntArray?; val lutAB: IntArray?
            val lutBR: IntArray?; val lutBG: IntArray?; val lutBB: IntArray?
            if (useToneLut && sA != null && sB != null) {
                val midMeanR = sA.meanR * invT + sB.meanR * sT
                val midStdR = sA.stdR * invT + sB.stdR * sT
                val midMeanG = sA.meanG * invT + sB.meanG * sT
                val midStdG = sA.stdG * invT + sB.stdG * sT
                val midMeanB = sA.meanB * invT + sB.meanB * sT
                val midStdB = sA.stdB * invT + sB.stdB * sT

                lutAR = buildToneLut(sA.meanR, sA.stdR, midMeanR, midStdR, toneWeight)
                lutAG = buildToneLut(sA.meanG, sA.stdG, midMeanG, midStdG, toneWeight)
                lutAB = buildToneLut(sA.meanB, sA.stdB, midMeanB, midStdB, toneWeight)
                lutBR = buildToneLut(sB.meanR, sB.stdR, midMeanR, midStdR, toneWeight)
                lutBG = buildToneLut(sB.meanG, sB.stdG, midMeanG, midStdG, toneWeight)
                lutBB = buildToneLut(sB.meanB, sB.stdB, midMeanB, midStdB, toneWeight)
            } else {
                lutAR = null; lutAG = null; lutAB = null
                lutBR = null; lutBG = null; lutBB = null
            }

            val w = pair.width
            val h = pair.height
            val nVerts = pair.ptsAX.size
            val mx = FloatArray(nVerts)
            val my = FloatArray(nVerts)
            for (i in 0 until nVerts) {
                mx[i] = pair.ptsAX[i] * invT + pair.ptsBX[i] * sT
                my[i] = pair.ptsAY[i] * invT + pair.ptsBY[i] * sT
            }

            val pixA = pair.pixelsA
            val pixB = pair.pixelsB
            val out = IntArray(w * h)
            val alpha256 = (sT * 256f).roundToInt().coerceIn(0, 256)
            val invAlpha256 = 256 - alpha256
            for (i in out.indices) {
                val cA = pixA[i]
                val cB = pixB[i]
                val r = (((cA shr 16) and 0xFF) * invAlpha256 + ((cB shr 16) and 0xFF) * alpha256) shr 8
                val g = (((cA shr 8) and 0xFF) * invAlpha256 + ((cB shr 8) and 0xFF) * alpha256) shr 8
                val b = ((cA and 0xFF) * invAlpha256 + (cB and 0xFF) * alpha256) shr 8
                out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }

            val tris = pair.triangles
            val ax = pair.ptsAX
            val ay = pair.ptsAY
            val bx = pair.ptsBX
            val by = pair.ptsBY

            var ti = 0
            while (ti + 2 < tris.size) {
                val i0 = tris[ti]
                val i1 = tris[ti + 1]
                val i2 = tris[ti + 2]
                ti += 3

                val x0 = mx[i0]; val y0 = my[i0]
                val x1 = mx[i1]; val y1 = my[i1]
                val x2 = mx[i2]; val y2 = my[i2]

                val denom = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
                if (abs(denom) < 0.05f) continue
                val invDenom = 1f / denom

                val minX = floorToInt(min(x0, min(x1, x2))).coerceIn(0, w - 1)
                val maxX = ceilToInt(max(x0, max(x1, x2))).coerceIn(0, w - 1)
                val minY = floorToInt(min(y0, min(y1, y2))).coerceIn(0, h - 1)
                val maxY = ceilToInt(max(y0, max(y1, y2))).coerceIn(0, h - 1)
                if (minX > maxX || minY > maxY) continue

                val dw0Dx = (y1 - y2) * invDenom
                val dw1Dx = (y2 - y0) * invDenom
                val startPx = minX + 0.5f

                val ax0 = ax[i0]; val ay0 = ay[i0]
                val ax1 = ax[i1]; val ay1 = ay[i1]
                val ax2 = ax[i2]; val ay2 = ay[i2]

                val bx0 = bx[i0]; val by0 = by[i0]
                val bx1 = bx[i1]; val by1 = by[i1]
                val bx2 = bx[i2]; val by2 = by[i2]

                for (py in minY..maxY) {
                    val fpy = py + 0.5f
                    var w0 = ((y1 - y2) * (startPx - x2) + (x2 - x1) * (fpy - y2)) * invDenom
                    var w1 = ((y2 - y0) * (startPx - x2) + (x0 - x2) * (fpy - y2)) * invDenom
                    val rowOff = py * w
                    for (px in minX..maxX) {
                        val w2 = 1f - w0 - w1
                        if (w0 >= -0.002f && w1 >= -0.002f && w2 >= -0.002f) {
                            val cw0 = w0.coerceIn(0f, 1f)
                            val cw1 = w1.coerceIn(0f, 1f)
                            val cw2 = (1f - cw0 - cw1).coerceIn(0f, 1f)

                            val srcAX = cw0 * ax0 + cw1 * ax1 + cw2 * ax2
                            val srcAY = cw0 * ay0 + cw1 * ay1 + cw2 * ay2
                            val srcBX = cw0 * bx0 + cw1 * bx1 + cw2 * bx2
                            val srcBY = cw0 * by0 + cw1 * by1 + cw2 * by2

                            val cA = sampleBilinear(pixA, w, h, srcAX, srcAY)
                            val cB = sampleBilinear(pixB, w, h, srcBX, srcBY)

                            var rA = (cA shr 16) and 0xFF
                            var gA = (cA shr 8) and 0xFF
                            var bA = cA and 0xFF
                            var rB = (cB shr 16) and 0xFF
                            var gB = (cB shr 8) and 0xFF
                            var bB = cB and 0xFF

                            if (lutAR != null && lutAG != null && lutAB != null &&
                                lutBR != null && lutBG != null && lutBB != null
                            ) {
                                rA = lutAR[rA]; gA = lutAG[gA]; bA = lutAB[bA]
                                rB = lutBR[rB]; gB = lutBG[gB]; bB = lutBB[bB]
                            }

                            val r = (rA * invAlpha256 + rB * alpha256) shr 8
                            val g = (gA * invAlpha256 + gB * alpha256) shr 8
                            val b = (bA * invAlpha256 + bB * alpha256) shr 8
                            out[rowOff + px] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        }
                        w0 += dw0Dx
                        w1 += dw1Dx
                    }
                }
            }

            // Subtle mid-morph micro-sharpening restores crispness to lips, eyelashes, and hair strands
            val sharpStrength = (sin(PI * sT).toFloat() * 0.22f)
            if (sharpStrength > 0.04f) {
                applyFastUnsharpMask(out, w, h, sharpStrength)
            }
            return out
        }

        private fun applyFastUnsharpMask(pix: IntArray, w: Int, h: Int, strength: Float) {
            val copy = pix.copyOf()
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val idx = row + x
                    val c = copy[idx]
                    val u = copy[idx - w]
                    val d = copy[idx + w]
                    val l = copy[idx - 1]
                    val r = copy[idx + 1]

                    val cR = (c shr 16) and 0xFF
                    val cG = (c shr 8) and 0xFF
                    val cB = c and 0xFF

                    val avgR = (((u shr 16) and 0xFF) + ((d shr 16) and 0xFF) + ((l shr 16) and 0xFF) + ((r shr 16) and 0xFF)) * 0.25f
                    val avgG = (((u shr 8) and 0xFF) + ((d shr 8) and 0xFF) + ((l shr 8) and 0xFF) + ((r shr 8) and 0xFF)) * 0.25f
                    val avgB = ((u and 0xFF) + (d and 0xFF) + (l and 0xFF) + (r and 0xFF)) * 0.25f

                    val outR = (cR + (cR - avgR) * strength).roundToInt().coerceIn(0, 255)
                    val outG = (cG + (cG - avgG) * strength).roundToInt().coerceIn(0, 255)
                    val outB = (cB + (cB - avgB) * strength).roundToInt().coerceIn(0, 255)
                    pix[idx] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
                }
            }
        }

        private fun sampleBilinear(pix: IntArray, w: Int, h: Int, fx: Float, fy: Float): Int {
            val x = fx.coerceIn(0f, (w - 1).toFloat())
            val y = fy.coerceIn(0f, (h - 1).toFloat())
            val x0 = x.toInt()
            val y0 = y.toInt()
            val x1 = (x0 + 1).coerceAtMost(w - 1)
            val y1 = (y0 + 1).coerceAtMost(h - 1)
            val wx = ((x - x0) * 256f).roundToInt()
            val wy = ((y - y0) * 256f).roundToInt()
            val iwx = 256 - wx
            val iwy = 256 - wy

            val c00 = pix[y0 * w + x0]
            val c10 = pix[y0 * w + x1]
            val c01 = pix[y1 * w + x0]
            val c11 = pix[y1 * w + x1]

            val r = (
                (((c00 shr 16) and 0xFF) * iwx + ((c10 shr 16) and 0xFF) * wx) * iwy +
                    (((c01 shr 16) and 0xFF) * iwx + ((c11 shr 16) and 0xFF) * wx) * wy
                ) shr 16
            val g = (
                (((c00 shr 8) and 0xFF) * iwx + ((c10 shr 8) and 0xFF) * wx) * iwy +
                    (((c01 shr 8) and 0xFF) * iwx + ((c11 shr 8) and 0xFF) * wx) * wy
                ) shr 16
            val b = (
                ((c00 and 0xFF) * iwx + (c10 and 0xFF) * wx) * iwy +
                    ((c01 and 0xFF) * iwx + (c11 and 0xFF) * wx) * wy
                ) shr 16
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        private fun floorToInt(v: Float): Int = kotlin.math.floor(v.toDouble()).toInt()
        private fun ceilToInt(v: Float): Int = kotlin.math.ceil(v.toDouble()).toInt()
    }
}
