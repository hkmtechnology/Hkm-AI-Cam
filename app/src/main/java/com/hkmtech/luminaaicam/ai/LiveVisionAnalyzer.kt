package com.hkmtech.luminaaicam.ai

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.facemesh.FaceMeshDetection
import com.google.mlkit.vision.facemesh.FaceMeshDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.PoseLandmark
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.hkmtech.luminaaicam.model.AiSettings
import com.hkmtech.luminaaicam.model.CameraMode
import com.hkmtech.luminaaicam.model.DetectedBarcodeUi
import com.hkmtech.luminaaicam.model.DetectedFaceUi
import com.hkmtech.luminaaicam.model.DetectedObjectUi
import com.hkmtech.luminaaicam.model.DetectedPoseLandmarkUi
import com.hkmtech.luminaaicam.model.DetectedPoseUi
import com.hkmtech.luminaaicam.model.DetectedTextUi
import com.hkmtech.luminaaicam.model.LiveAiOverlayState
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Multi-modal real-time CameraX ImageAnalysis pipeline running on-device ML Kit models
 * plus Y-plane histogram & focus sharpness telemetry.
 */
class LiveVisionAnalyzer(
    private val onAnalysisResult: (LiveAiOverlayState) -> Unit,
    private val onPortraitBokehOverlay: (Bitmap?) -> Unit = {},
    private val onProAssistOverlay: (Bitmap?) -> Unit = {},
    private val onSpecialFrame: (Bitmap) -> Unit = {}
) : ImageAnalysis.Analyzer {

    private val isProcessing = AtomicBoolean(false)
    @Volatile
    var aiSettings: AiSettings = AiSettings()
    @Volatile
    var cameraMode: CameraMode = CameraMode.AI_AUTO
    @Volatile
    var isFrontCamera: Boolean = false
    @Volatile
    var captureFramesForSpecialMode: Boolean = false
    @Volatile
    var portraitBokehStrength: Float = 0.72f
    @Volatile
    var focusPeakingEnabled: Boolean = false
    @Volatile
    var zebraStripesEnabled: Boolean = false

    private val topShotRing = ArrayDeque<Bitmap>(6)
    @Volatile
    private var singleSnapshotCallback: ((Bitmap) -> Unit)? = null

    fun requestSingleFrame(callback: (Bitmap) -> Unit) {
        singleSnapshotCallback = callback
    }

    fun snapshotTopShotFrames(): List<Bitmap> = synchronized(topShotRing) {
        topShotRing.toList()
    }

    private var frameCounter = 0L
    private var lastAnalysisTimestampMs = 0L
    private var cachedSceneTags: List<Pair<String, Float>> = emptyList()
    private var cachedTextBlocks: List<DetectedTextUi> = emptyList()
    private var cachedBarcodes: List<DetectedBarcodeUi> = emptyList()
    private var prevMotionGrid: IntArray? = null

    private val faceDetector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .enableTracking()
                .build()
        )
    }

    private val faceMeshDetector by lazy {
        FaceMeshDetection.getClient(
            FaceMeshDetectorOptions.Builder()
                .setUseCase(FaceMeshDetectorOptions.FACE_MESH)
                .build()
        )
    }

    private val objectDetector by lazy {
        ObjectDetection.getClient(
            ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
        )
    }

    private val imageLabeler by lazy {
        ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.62f)
                .build()
        )
    }

    private val textRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val barcodeScanner by lazy {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
                .build()
        )
    }

    private val poseDetector by lazy {
        PoseDetection.getClient(
            PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.STREAM_MODE)
                .build()
        )
    }

    private val liveSelfieSegmenter by lazy {
        Segmentation.getClient(
            SelfieSegmenterOptions.Builder()
                .setDetectorMode(SelfieSegmenterOptions.STREAM_MODE)
                .build()
        )
    }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val specialModeActive = captureFramesForSpecialMode
        val mode = cameraMode
        val front = isFrontCamera
        val rotation = imageProxy.imageInfo.rotationDegrees

        val singleCb = singleSnapshotCallback
        if (singleCb != null) {
            singleSnapshotCallback = null
            if (isProcessing.compareAndSet(false, true)) {
                try {
                    val bmp = toUprightBitmap(imageProxy, rotation, front, maxWidth = 1280)
                    if (bmp != null) singleCb(bmp)
                } finally {
                    isProcessing.set(false)
                    imageProxy.close()
                }
                return
            }
        }

        if (specialModeActive) {
            if (isProcessing.compareAndSet(false, true)) {
                try {
                    val targetMaxW = if (mode == CameraMode.PANORAMA) 1920 else 960
                    val bmp = toUprightBitmap(imageProxy, rotation, front, maxWidth = targetMaxW)
                    if (bmp != null) onSpecialFrame(bmp)
                } finally {
                    isProcessing.set(false)
                    imageProxy.close()
                }
            } else {
                imageProxy.close()
            }
            return
        }

        val now = android.os.SystemClock.elapsedRealtime()
        val throttleMs = if (mode == CameraMode.PORTRAIT) 85L else 240L
        if (now - lastAnalysisTimestampMs < throttleMs || !isProcessing.compareAndSet(false, true)) {
            imageProxy.close()
            return
        }
        lastAnalysisTimestampMs = now

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            isProcessing.set(false)
            imageProxy.close()
            return
        }

        frameCounter++
        val settings = aiSettings

        if (settings.topShotEnabled && frameCounter % 2L == 0L) {
            toUprightBitmap(imageProxy, rotation, front, maxWidth = 720)?.let { ringBmp ->
                synchronized(topShotRing) {
                    if (topShotRing.size >= 5) topShotRing.removeFirst()
                    topShotRing.addLast(ringBmp)
                }
            }
        }

        if (focusPeakingEnabled || zebraStripesEnabled) {
            val assist = buildProAssistOverlay(
                imageProxy = imageProxy,
                rotationDegrees = rotation,
                mirrorHorizontal = front,
                peaking = focusPeakingEnabled,
                zebras = zebraStripesEnabled
            )
            onProAssistOverlay(assist)
        } else {
            onProAssistOverlay(null)
        }

        val (histogram, avgLuma, sharpness) = if (settings.liveHistogramEnabled || settings.sceneCoachEnabled) {
            computeLumaStats(imageProxy)
        } else {
            Triple(emptyList(), 0.5f, 0f)
        }
        val (motionDetected, macroHint) = computeMotionAndMacro(imageProxy, settings.motionTriggerEnabled)

        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)

        // Pre-extract crisp upright bitmap for live Portrait Bokeh background blur
        val portraitSmallBitmap = if (mode == CameraMode.PORTRAIT) {
            toUprightBitmap(imageProxy, rotation, front, maxWidth = 320)
        } else {
            onPortraitBokehOverlay(null)
            null
        }
        val portraitTask = if (portraitSmallBitmap != null) {
            liveSelfieSegmenter.process(InputImage.fromBitmap(portraitSmallBitmap, 0))
        } else null

        val runFaces = mode == CameraMode.PORTRAIT ||
            mode == CameraMode.AI_AUTO ||
            settings.smileShutterEnabled ||
            (mode == CameraMode.VIDEO && settings.autoFrameVideoEnabled)
        val runFaceMesh = settings.faceMeshOverlayEnabled
        val runObjects = (settings.objectTrackingEnabled && (mode == CameraMode.AI_AUTO || mode == CameraMode.PHOTO)) ||
            (mode == CameraMode.VIDEO && settings.autoFrameVideoEnabled)
        val runLabels = settings.sceneCoachEnabled && (frameCounter % 3L == 0L)
        val runOcr = settings.liveOcrEnabled && (mode == CameraMode.SCAN_AI || frameCounter % 4L == 0L)
        val runBarcode = settings.liveQrEnabled && (mode == CameraMode.SCAN_AI || frameCounter % 3L == 0L)
        val runPose = settings.poseShutterEnabled

        val facesTask = if (runFaces && !runFaceMesh) faceDetector.process(inputImage) else null
        val meshTask = if (runFaceMesh) faceMeshDetector.process(inputImage) else null
        val objectTask = if (runObjects) objectDetector.process(inputImage) else null
        val labelTask = if (runLabels) imageLabeler.process(inputImage) else null
        val ocrTask = if (runOcr) textRecognizer.process(inputImage) else null
        val barcodeTask = if (runBarcode) barcodeScanner.process(inputImage) else null
        val poseTask = if (runPose) poseDetector.process(inputImage) else null

        val allTasks = listOfNotNull(
            portraitTask,
            facesTask,
            meshTask,
            objectTask,
            labelTask,
            ocrTask,
            barcodeTask,
            poseTask
        )

        if (allTasks.isEmpty()) {
            onAnalysisResult(
                LiveAiOverlayState(
                    imageWidth = imageProxy.width,
                    imageHeight = imageProxy.height,
                    rotationDegrees = rotation,
                    isFrontCamera = front,
                    lumaHistogram = histogram,
                    averageLuma = avgLuma,
                    sharpnessScore = sharpness,
                    motionTriggerReady = motionDetected,
                    macroAssistActive = macroHint
                )
            )
            isProcessing.set(false)
            imageProxy.close()
            return
        }

        Tasks.whenAllComplete(allTasks)
            .addOnCompleteListener {
                try {
                    if (portraitTask != null && portraitTask.isSuccessful && portraitSmallBitmap != null) {
                        val mask = portraitTask.result
                        val overlay = buildLivePortraitBlurOverlay(
                            smallUpright = portraitSmallBitmap,
                            mask = mask,
                            strength = portraitBokehStrength
                        )
                        onPortraitBokehOverlay(overlay)
                    } else if (mode != CameraMode.PORTRAIT) {
                        onPortraitBokehOverlay(null)
                    }
                    val detectedFaces = buildList {
                        if (meshTask != null && meshTask.isSuccessful) {
                            meshTask.result.forEach { mesh ->
                                add(
                                    DetectedFaceUi(
                                        trackingId = null,
                                        boundingBox = mesh.boundingBox,
                                        smileProbability = 0f,
                                        leftEyeOpenProbability = 1f,
                                        rightEyeOpenProbability = 1f,
                                        meshPoints = mesh.allPoints.map { pt ->
                                            pt.position.x to pt.position.y
                                        }
                                    )
                                )
                            }
                        } else if (facesTask != null && facesTask.isSuccessful) {
                            facesTask.result.forEach { face ->
                                add(
                                    DetectedFaceUi(
                                        trackingId = face.trackingId,
                                        boundingBox = face.boundingBox,
                                        smileProbability = face.smilingProbability ?: 0f,
                                        leftEyeOpenProbability = face.leftEyeOpenProbability ?: 1f,
                                        rightEyeOpenProbability = face.rightEyeOpenProbability ?: 1f
                                    )
                                )
                            }
                        }
                    }

                    val detectedObjects = if (objectTask != null && objectTask.isSuccessful) {
                        objectTask.result.map { obj ->
                            val topLabel = obj.labels.maxByOrNull { it.confidence }
                            DetectedObjectUi(
                                trackingId = obj.trackingId,
                                label = topLabel?.text ?: "Subject",
                                confidence = topLabel?.confidence ?: 0.7f,
                                boundingBox = obj.boundingBox
                            )
                        }
                    } else emptyList()

                    val sceneTags = if (labelTask != null && labelTask.isSuccessful) {
                        labelTask.result.take(4).map { it.text to it.confidence }.also { cachedSceneTags = it }
                    } else if (settings.sceneCoachEnabled) cachedSceneTags else emptyList()

                    val textBlocks = if (ocrTask != null && ocrTask.isSuccessful) {
                        ocrTask.result.textBlocks
                            .filter { it.text.isNotBlank() && it.boundingBox != null }
                            .take(8)
                            .map { block ->
                                DetectedTextUi(
                                    text = block.text.trim(),
                                    boundingBox = block.boundingBox ?: Rect()
                                )
                            }.also { cachedTextBlocks = it }
                    } else if (settings.liveOcrEnabled) cachedTextBlocks else emptyList()

                    val barcodes = if (barcodeTask != null && barcodeTask.isSuccessful) {
                        barcodeTask.result.mapNotNull { barcode ->
                            val raw = barcode.rawValue ?: return@mapNotNull null
                            val box = barcode.boundingBox ?: return@mapNotNull null
                            DetectedBarcodeUi(
                                rawValue = raw,
                                displayValue = barcode.displayValue ?: raw,
                                formatLabel = formatBarcodeType(barcode.valueType),
                                isUrl = barcode.valueType == Barcode.TYPE_URL ||
                                    raw.startsWith("http://") || raw.startsWith("https://"),
                                boundingBox = box
                            )
                        }.also { cachedBarcodes = it }
                    } else if (settings.liveQrEnabled) cachedBarcodes else emptyList()

                    val poseUi = if (poseTask != null && poseTask.isSuccessful) {
                        val pose = poseTask.result
                        val allLandmarks = pose.allPoseLandmarks
                        if (allLandmarks.isNotEmpty()) {
                            val indexed = allLandmarks.associateBy { it.landmarkType }
                            val uiLandmarks = POSE_ORDER.mapNotNull { type ->
                                indexed[type]?.let { lm ->
                                    DetectedPoseLandmarkUi(
                                        x = lm.position.x,
                                        y = lm.position.y,
                                        inFrameLikelihood = lm.inFrameLikelihood
                                    )
                                }
                            }
                            val leftWrist = indexed[PoseLandmark.LEFT_WRIST]
                            val rightWrist = indexed[PoseLandmark.RIGHT_WRIST]
                            val nose = indexed[PoseLandmark.NOSE]
                            val handsRaised = nose != null && (
                                (leftWrist != null && leftWrist.inFrameLikelihood > 0.6f && leftWrist.position.y < nose.position.y) ||
                                    (rightWrist != null && rightWrist.inFrameLikelihood > 0.6f && rightWrist.position.y < nose.position.y)
                                )
                            DetectedPoseUi(
                                landmarks = uiLandmarks,
                                connections = POSE_CONNECTIONS,
                                isHandsRaised = handsRaised
                            )
                        } else null
                    } else null

                    val smileReady = settings.smileShutterEnabled &&
                        detectedFaces.isNotEmpty() &&
                        detectedFaces.all {
                            it.smileProbability >= 0.72f &&
                                it.leftEyeOpenProbability >= 0.45f &&
                                it.rightEyeOpenProbability >= 0.45f
                        }

                    val poseReady = settings.poseShutterEnabled && (poseUi?.isHandsRaised == true)

                    val (tip, suggestedMode) = buildCoachingInsight(
                        mode = mode,
                        avgLuma = avgLuma,
                        sharpness = sharpness,
                        faces = detectedFaces,
                        objects = detectedObjects,
                        textCount = textBlocks.size,
                        barcodeCount = barcodes.size,
                        sceneTags = sceneTags,
                        imageWidth = if (rotation == 90 || rotation == 270) imageProxy.height else imageProxy.width,
                        imageHeight = if (rotation == 90 || rotation == 270) imageProxy.width else imageProxy.height
                    )

                    onAnalysisResult(
                        LiveAiOverlayState(
                            imageWidth = imageProxy.width,
                            imageHeight = imageProxy.height,
                            rotationDegrees = rotation,
                            isFrontCamera = front,
                            sceneTags = sceneTags,
                            faces = detectedFaces,
                            objects = detectedObjects,
                            textBlocks = textBlocks,
                            barcodes = barcodes,
                            pose = poseUi,
                            lumaHistogram = histogram,
                            averageLuma = avgLuma,
                            sharpnessScore = sharpness,
                            coachingTip = if (settings.sceneCoachEnabled) tip else null,
                            suggestedMode = if (settings.sceneCoachEnabled) suggestedMode else null,
                            smileTriggerReady = smileReady,
                            poseTriggerReady = poseReady,
                            motionTriggerReady = motionDetected,
                            macroAssistActive = macroHint
                        )
                    )
                } finally {
                    isProcessing.set(false)
                    imageProxy.close()
                }
            }
    }

    private fun computeLumaStats(imageProxy: ImageProxy): Triple<List<Float>, Float, Float> {
        val plane = imageProxy.planes.firstOrNull() ?: return Triple(emptyList(), 0.5f, 0f)
        val buffer = plane.buffer.duplicate()
        buffer.rewind()
        val rowStride = plane.rowStride
        val width = imageProxy.width
        val height = imageProxy.height
        val bins = IntArray(32)
        var sumLuma = 0L
        var count = 0
        var edgeSum = 0L
        var edgeCount = 0

        val step = 6
        var y = 0
        while (y < height - step) {
            val rowOffset = y * rowStride
            val nextRowOffset = (y + step) * rowStride
            var x = 0
            while (x < width - step) {
                val idx = rowOffset + x
                if (idx < buffer.limit()) {
                    val luma = buffer.get(idx).toInt() and 0xFF
                    bins[(luma * 31) / 255]++
                    sumLuma += luma
                    count++

                    val rightIdx = rowOffset + x + step
                    val downIdx = nextRowOffset + x
                    if (rightIdx < buffer.limit() && downIdx < buffer.limit()) {
                        val right = buffer.get(rightIdx).toInt() and 0xFF
                        val down = buffer.get(downIdx).toInt() and 0xFF
                        edgeSum += abs(luma - right) + abs(luma - down)
                        edgeCount++
                    }
                }
                x += step
            }
            y += step
        }

        val maxBin = (bins.maxOrNull() ?: 1).coerceAtLeast(1)
        val normalized = bins.map { it.toFloat() / maxBin.toFloat() }
        val avg = if (count > 0) (sumLuma.toFloat() / count) / 255f else 0.5f
        val sharpness = if (edgeCount > 0) (edgeSum.toFloat() / edgeCount).coerceIn(0f, 50f) / 50f else 0f
        return Triple(normalized, avg, sharpness)
    }

    private fun computeMotionAndMacro(
        imageProxy: ImageProxy,
        motionEnabled: Boolean
    ): Pair<Boolean, Boolean> {
        val plane = imageProxy.planes.firstOrNull() ?: return false to false
        val buffer = plane.buffer.duplicate()
        buffer.rewind()
        val rowStride = plane.rowStride
        val w = imageProxy.width
        val h = imageProxy.height

        // Sample 12x12 grid in center 20%..80% ROI
        val gridN = 12
        val curGrid = IntArray(gridN * gridN)
        var centerGradSum = 0L
        var centerGradCnt = 0
        var outerGradSum = 0L
        var outerGradCnt = 0

        for (gy in 0 until gridN) {
            val y = ((0.18f + 0.64f * (gy.toFloat() / (gridN - 1))) * h).toInt().coerceIn(2, h - 3)
            val rowOff = y * rowStride
            for (gx in 0 until gridN) {
                val x = ((0.18f + 0.64f * (gx.toFloat() / (gridN - 1))) * w).toInt().coerceIn(2, w - 3)
                val idx = rowOff + x
                if (idx + 2 < buffer.limit() && idx + rowStride * 2 < buffer.limit()) {
                    val l0 = buffer.get(idx).toInt() and 0xFF
                    curGrid[gy * gridN + gx] = l0
                    val grad = abs(l0 - (buffer.get(idx + 2).toInt() and 0xFF)) +
                        abs(l0 - (buffer.get(idx + rowStride * 2).toInt() and 0xFF))
                    val inCenter = gx in 4..7 && gy in 4..7
                    if (inCenter) {
                        centerGradSum += grad; centerGradCnt++
                    } else {
                        outerGradSum += grad; outerGradCnt++
                    }
                }
            }
        }

        val centerGrad = if (centerGradCnt > 0) centerGradSum.toFloat() / centerGradCnt else 0f
        val outerGrad = if (outerGradCnt > 0) outerGradSum.toFloat() / outerGradCnt else 0f
        // Shallow-depth close-up macro heuristic: strong center texture with softer background periphery
        val macroHint = centerGrad > 24f && outerGrad < centerGrad * 0.56f

        if (!motionEnabled) {
            prevMotionGrid = null
            return false to macroHint
        }
        val prev = prevMotionGrid
        prevMotionGrid = curGrid
        if (prev == null || prev.size != curGrid.size) return false to macroHint

        var movedCells = 0
        for (i in curGrid.indices) {
            if (abs(curGrid[i] - prev[i]) >= 22) movedCells++
        }
        val triggered = movedCells >= (curGrid.size * 0.16f)
        return triggered to macroHint
    }

    private fun buildCoachingInsight(
        mode: CameraMode,
        avgLuma: Float,
        sharpness: Float,
        faces: List<DetectedFaceUi>,
        objects: List<DetectedObjectUi>,
        textCount: Int,
        barcodeCount: Int,
        sceneTags: List<Pair<String, Float>>,
        imageWidth: Int,
        imageHeight: Int
    ): Pair<String?, CameraMode?> {
        if (barcodeCount > 0) {
            return "QR / Barcode detected — tap pill to open" to null
        }
        if (avgLuma < 0.20f && mode != CameraMode.NIGHT) {
            return "Low light scene • Switch to Night AI for cleaner detail" to CameraMode.NIGHT
        }
        if (faces.isNotEmpty()) {
            val leadFace = faces.first()
            val cx = leadFace.boundingBox.centerX().toFloat() / imageWidth.coerceAtLeast(1)
            val cy = leadFace.boundingBox.centerY().toFloat() / imageHeight.coerceAtLeast(1)
            if (cx < 0.22f || cx > 0.78f || cy < 0.15f || cy > 0.85f) {
                return "Center subject near Rule-of-Thirds intersections" to null
            }
            if (mode == CameraMode.AI_AUTO && faces.size <= 2) {
                return "Portrait framing ready • Tap Portrait for f/1.8 bokeh" to CameraMode.PORTRAIT
            }
            if (leadFace.smileProbability > 0.7f) {
                return "Great expression locked!" to null
            }
        }
        if (textCount >= 3 && mode != CameraMode.SCAN_AI) {
            return "Document/Text detected • Try Lens AI or Doc Scan" to CameraMode.SCAN_AI
        }
        if (objects.isNotEmpty()) {
            val obj = objects.first()
            val label = obj.label
            return "Tracking $label • Hold steady for crisp focus" to null
        }
        if (sharpness < 0.12f) {
            return "Soft focus • Tap subject to lock AF" to null
        }
        val topScene = sceneTags.firstOrNull()?.first
        return if (topScene != null) "AI Scene: $topScene" to null else null to null
    }

    private fun formatBarcodeType(type: Int): String = when (type) {
        Barcode.TYPE_URL -> "URL"
        Barcode.TYPE_WIFI -> "Wi-Fi"
        Barcode.TYPE_EMAIL -> "Email"
        Barcode.TYPE_PHONE -> "Phone"
        Barcode.TYPE_CONTACT_INFO -> "Contact"
        else -> "Code"
    }

    fun close() {
        runCatching { faceDetector.close() }
        runCatching { faceMeshDetector.close() }
        runCatching { objectDetector.close() }
        runCatching { imageLabeler.close() }
        runCatching { textRecognizer.close() }
        runCatching { barcodeScanner.close() }
        runCatching { poseDetector.close() }
        runCatching { liveSelfieSegmenter.close() }
    }

    private fun buildProAssistOverlay(
        imageProxy: ImageProxy,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        peaking: Boolean,
        zebras: Boolean
    ): Bitmap? {
        val plane = imageProxy.planes.firstOrNull() ?: return null
        val buffer = plane.buffer.duplicate()
        buffer.rewind()
        val w = imageProxy.width
        val h = imageProxy.height
        val rowStride = plane.rowStride

        val step = 4
        val outW = (w / step).coerceAtLeast(16)
        val outH = (h / step).coerceAtLeast(16)
        val pixels = IntArray(outW * outH)

        for (oy in 1 until outH - 1) {
            val y = oy * step
            val rowOff = y * rowStride
            val nextRowOff = (y + step) * rowStride
            for (ox in 1 until outW - 1) {
                val x = ox * step
                val idx = rowOff + x
                if (idx >= buffer.limit()) continue
                val luma = buffer.get(idx).toInt() and 0xFF

                if (zebras && luma >= 242 && ((ox + oy) % 3 == 0)) {
                    pixels[oy * outW + ox] = 0xCCFF3B30.toInt()
                    continue
                }
                if (peaking) {
                    val rIdx = rowOff + x + step
                    val dIdx = nextRowOff + x
                    if (rIdx < buffer.limit() && dIdx < buffer.limit()) {
                        val right = buffer.get(rIdx).toInt() and 0xFF
                        val down = buffer.get(dIdx).toInt() and 0xFF
                        val grad = abs(luma - right) + abs(luma - down)
                        if (grad > 44) {
                            pixels[oy * outW + ox] = 0xE638BDF8.toInt()
                        }
                    }
                }
            }
        }

        val rawBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, outW, 0, 0, outW, outH)
        }
        val matrix = Matrix()
        if (rotationDegrees != 0) matrix.postRotate(rotationDegrees.toFloat())
        if (mirrorHorizontal) matrix.postScale(-1f, 1f)
        return if (rotationDegrees != 0 || mirrorHorizontal) {
            Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, matrix, false)
        } else rawBmp
    }

    private fun toUprightBitmap(
        imageProxy: ImageProxy,
        rotationDegrees: Int,
        mirrorHorizontal: Boolean,
        maxWidth: Int
    ): Bitmap? = runCatching {
        val raw = imageProxy.toBitmap()
        val matrix = Matrix()
        if (rotationDegrees != 0) matrix.postRotate(rotationDegrees.toFloat())
        if (mirrorHorizontal) matrix.postScale(-1f, 1f)
        val upright = if (rotationDegrees != 0 || mirrorHorizontal) {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, false)
        } else raw
        if (upright.width <= maxWidth) upright
        else {
            val scale = maxWidth.toFloat() / upright.width.toFloat()
            Bitmap.createScaledBitmap(
                upright,
                maxWidth,
                (upright.height * scale).toInt().coerceAtLeast(1),
                true
            )
        }
    }.getOrNull()

    private fun buildLivePortraitBlurOverlay(
        smallUpright: Bitmap,
        mask: com.google.mlkit.vision.segmentation.SegmentationMask,
        strength: Float
    ): Bitmap? {
        val w = smallUpright.width
        val h = smallUpright.height
        val mW = mask.width
        val mH = mask.height
        val buf = mask.buffer
        buf.rewind()
        val rawMask = FloatArray(mW * mH)
        for (i in rawMask.indices) {
            rawMask[i] = if (buf.remaining() >= 4) buf.float else 0f
        }
        if (rawMask.none { it > 0.42f }) return null

        val srcPixels = IntArray(w * h)
        smallUpright.getPixels(srcPixels, 0, w, 0, 0, w, h)

        // 1. Bilinearly upsample mask to overlay dimensions and run fast 1-pass joint-bilateral edge snap
        val maskFull = bilinearUpsampleMask(rawMask, mW, mH, w, h)
        val refinedMask = refineLiveEdgeMask(srcPixels, maskFull, w, h)

        // 2. Background-only premultiplied optical blur (zero foreground bleeding halo)
        val downFactor = (1.9f + strength * 1.6f).coerceIn(1.9f, 3.5f)
        val blurW = max(48, (w / downFactor).roundToInt())
        val blurH = max(48, (h / downFactor).roundToInt())
        val tinyBmp = Bitmap.createScaledBitmap(smallUpright, blurW, blurH, true)
        val tinyPix = IntArray(blurW * blurH)
        tinyBmp.getPixels(tinyPix, 0, blurW, 0, 0, blurW, blurH)
        val tinyMask = bilinearUpsampleMask(refinedMask, w, h, blurW, blurH)

        var rAcc = FloatArray(blurW * blurH)
        var gAcc = FloatArray(blurW * blurH)
        var bAcc = FloatArray(blurW * blurH)
        var wAcc = FloatArray(blurW * blurH)
        for (i in tinyPix.indices) {
            val fg = smoothstep(0.18f, 0.78f, tinyMask[i])
            val bgW = (1f - fg) * (1f - fg)
            val c = tinyPix[i]
            val r = ((c shr 16) and 0xFF).toFloat()
            val g = ((c shr 8) and 0xFF).toFloat()
            val b = (c and 0xFF).toFloat()
            rAcc[i] = (r * r) * bgW
            gAcc[i] = (g * g) * bgW
            bAcc[i] = (b * b) * bgW
            wAcc[i] = bgW
        }

        val tmpR = FloatArray(blurW * blurH)
        val tmpG = FloatArray(blurW * blurH)
        val tmpB = FloatArray(blurW * blurH)
        val tmpW = FloatArray(blurW * blurH)
        val passes = if (strength > 0.55f) 3 else 2
        repeat(passes) {
            for (y in 0 until blurH) {
                val rowOff = y * blurW
                for (x in 0 until blurW) {
                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
                    for (dx in -2..2) {
                        val nx = (x + dx).coerceIn(0, blurW - 1)
                        val idx = rowOff + nx
                        val k = (3 - abs(dx)).toFloat()
                        sr += rAcc[idx] * k; sg += gAcc[idx] * k; sb += bAcc[idx] * k; sw += wAcc[idx] * k
                    }
                    tmpR[rowOff + x] = sr; tmpG[rowOff + x] = sg; tmpB[rowOff + x] = sb; tmpW[rowOff + x] = sw
                }
            }
            for (x in 0 until blurW) {
                for (y in 0 until blurH) {
                    var sr = 0f; var sg = 0f; var sb = 0f; var sw = 0f
                    for (dy in -2..2) {
                        val ny = (y + dy).coerceIn(0, blurH - 1)
                        val idx = ny * blurW + x
                        val k = (3 - abs(dy)).toFloat()
                        sr += tmpR[idx] * k; sg += tmpG[idx] * k; sb += tmpB[idx] * k; sw += tmpW[idx] * k
                    }
                    val di = y * blurW + x
                    rAcc[di] = sr; gAcc[di] = sg; bAcc[di] = sb; wAcc[di] = sw
                }
            }
        }

        for (i in tinyPix.indices) {
            val tw = wAcc[i]
            if (tw > 0.001f) {
                val invW = 1f / tw
                val r = sqrt((rAcc[i] * invW).coerceIn(0f, 65025f)).roundToInt().coerceIn(0, 255)
                val g = sqrt((gAcc[i] * invW).coerceIn(0f, 65025f)).roundToInt().coerceIn(0, 255)
                val b = sqrt((bAcc[i] * invW).coerceIn(0f, 65025f)).roundToInt().coerceIn(0, 255)
                tinyPix[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val blurredSmall = Bitmap.createBitmap(blurW, blurH, Bitmap.Config.ARGB_8888).apply {
            setPixels(tinyPix, 0, blurW, 0, 0, blurW, blurH)
        }
        val upscaledBlur = Bitmap.createScaledBitmap(blurredSmall, w, h, true)

        val outPixels = IntArray(w * h)
        upscaledBlur.getPixels(outPixels, 0, w, 0, 0, w, h)
        val maxAlpha = (224 + (strength * 31f)).roundToInt().coerceIn(195, 255)

        for (i in outPixels.indices) {
            val fgConf = refinedMask[i]
            val bgWeight = 1f - smoothstep(0.18f, 0.76f, fgConf)
            val alpha = (bgWeight * maxAlpha).roundToInt().coerceIn(0, 255)
            outPixels[i] = (alpha shl 24) or (outPixels[i] and 0x00FFFFFF)
        }
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, w, 0, 0, w, h)
        }
    }

    private fun refineLiveEdgeMask(pix: IntArray, mask: FloatArray, w: Int, h: Int): FloatArray {
        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val v = mask[i]
                if (v <= 0.04f || v >= 0.96f) {
                    out[i] = v
                    continue
                }
                val cc = pix[i]
                val cr = (cc shr 16) and 0xFF
                val cg = (cc shr 8) and 0xFF
                val cb = cc and 0xFF
                var sumM = 0f
                var sumW = 0f
                for (dy in -2..2) {
                    val ny = (y + dy).coerceIn(0, h - 1)
                    val nRow = ny * w
                    for (dx in -2..2) {
                        val nx = (x + dx).coerceIn(0, w - 1)
                        val ni = nRow + nx
                        val nc = pix[ni]
                        val dr = ((nc shr 16) and 0xFF) - cr
                        val dg = ((nc shr 8) and 0xFF) - cg
                        val db = (nc and 0xFF) - cb
                        val c2 = (dr * dr + dg * dg + db * db).toFloat()
                        val wVal = (1f / (1f + (dx * dx + dy * dy) * 0.25f)) / (1f + c2 / 1600f)
                        sumM += mask[ni] * wVal
                        sumW += wVal
                    }
                }
                out[i] = if (sumW > 0f) (sumM / sumW).coerceIn(0f, 1f) else v
            }
        }
        return out
    }

    private fun bilinearUpsampleMask(src: FloatArray, srcW: Int, srcH: Int, dstW: Int, dstH: Int): FloatArray {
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

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    companion object {
        private val POSE_ORDER = listOf(
            PoseLandmark.NOSE,              // 0
            PoseLandmark.LEFT_SHOULDER,     // 1
            PoseLandmark.RIGHT_SHOULDER,    // 2
            PoseLandmark.LEFT_ELBOW,        // 3
            PoseLandmark.RIGHT_ELBOW,       // 4
            PoseLandmark.LEFT_WRIST,        // 5
            PoseLandmark.RIGHT_WRIST,       // 6
            PoseLandmark.LEFT_HIP,          // 7
            PoseLandmark.RIGHT_HIP          // 8
        )

        private val POSE_CONNECTIONS = listOf(
            1 to 2, // Shoulders
            1 to 3, 3 to 5, // Left arm
            2 to 4, 4 to 6, // Right arm
            1 to 7, 2 to 8, 7 to 8 // Torso
        )
    }
}
