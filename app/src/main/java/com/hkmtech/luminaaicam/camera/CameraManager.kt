package com.hkmtech.luminaaicam.camera

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureRequest
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Range
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.DynamicRange
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.hkmtech.luminaaicam.ai.HeicPhotoEncoder
import com.hkmtech.luminaaicam.ai.LiveVisionAnalyzer
import com.hkmtech.luminaaicam.model.AspectRatioMode
import com.hkmtech.luminaaicam.model.AudioInputSource
import com.hkmtech.luminaaicam.model.AvailableCameraLens
import com.hkmtech.luminaaicam.model.CameraCapabilitiesState
import com.hkmtech.luminaaicam.model.CameraLensCatalog
import com.hkmtech.luminaaicam.model.CameraLensFacing
import com.hkmtech.luminaaicam.model.CameraMode
import com.hkmtech.luminaaicam.model.DualCamMode
import com.hkmtech.luminaaicam.model.FlashMode
import com.hkmtech.luminaaicam.model.PhotoFps
import com.hkmtech.luminaaicam.model.PhotoResolution
import com.hkmtech.luminaaicam.model.ProSettings
import com.hkmtech.luminaaicam.model.RawCameraDescriptor
import com.hkmtech.luminaaicam.model.SlowMoFps
import com.hkmtech.luminaaicam.model.VideoCodec
import com.hkmtech.luminaaicam.model.VideoFps
import com.hkmtech.luminaaicam.model.VideoResolution
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Core CameraX 1.7.0 engine supporting:
 * - Compose-native SurfaceRequest stream for CameraXViewfinder
 * - Dynamic Hardware Extensions (Night, Bokeh, HDR)
 * - Ultra HDR JPEG capture when supported
 * - Live Camera2Interop manual Pro controls (ISO, Shutter, Focus, AWB)
 * - VideoCapture with pause/resume & live duration callbacks
 */
class CameraManager(private val context: Context) {

    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val _secondarySurfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val secondarySurfaceRequest: StateFlow<SurfaceRequest?> = _secondarySurfaceRequest.asStateFlow()

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainExecutor = ContextCompat.getMainExecutor(context)

    private var cameraProvider: ProcessCameraProvider? = null
    private var extensionsManager: ExtensionsManager? = null
    private var activeCamera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var persistentDualVideoCapture: VideoCapture<Recorder>? = null
    private var customHevcVideoCapture: VideoCapture<HevcMediaRecorderOutput>? = null
    private var activeHevcOutput: HevcMediaRecorderOutput? = null
    private var imageAnalysis: ImageAnalysis? = null
    private var activeRecording: Recording? = null
    private val heicSupported: Boolean by lazy { HeicPhotoEncoder.isHeicSupported() }
    private val h265Supported: Boolean by lazy { HeicPhotoEncoder.isH265Supported() }
    private val highSpeedEngine = HighSpeedSlowMoEngine(context)
    var pendingHighSpeedConfig: HighSpeedSlowMoEngine.HighSpeedConfig? = null
        private set
    private var cachedAvailableCameras: List<AvailableCameraLens> = emptyList()
    private var onCameraRecoverNeeded: (() -> Unit)? = null

    val isReady: Boolean
        get() = cameraProvider != null

    fun hasActiveCamera(): Boolean =
        activeCamera != null && (_surfaceRequest.value != null || pendingHighSpeedConfig != null)

    fun setCameraRecoveryCallback(cb: () -> Unit) {
        onCameraRecoverNeeded = cb
    }

    var isoRange: Range<Int>? = null
        private set
    var exposureTimeRangeNs: Range<Long>? = null
        private set
    var minFocusDistance: Float = 0f
        private set

    @OptIn(ExperimentalCamera2Interop::class)
    private fun extractRawCameraDescriptor(
        info: androidx.camera.core.CameraInfo,
        parentLogicalId: String? = null,
        hasFlashOverride: Boolean? = null
    ): RawCameraDescriptor? {
        val c2Info = runCatching { Camera2CameraInfo.from(info) }.getOrNull() ?: return null
        val camId = c2Info.cameraId
        val facing = when (info.lensFacing) {
            CameraSelector.LENS_FACING_FRONT -> CameraLensFacing.FRONT
            CameraSelector.LENS_FACING_EXTERNAL -> CameraLensFacing.EXTERNAL
            else -> CameraLensFacing.BACK
        }
        val focalArr = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        val physSize = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val eqFocalMm = if (focalArr != null && focalArr.isNotEmpty() && physSize != null) {
            val diag = hypot(physSize.width.toDouble(), physSize.height.toDouble()).toFloat()
            if (diag > 0.5f && focalArr[0] > 0.5f) {
                (focalArr[0] * 43.266f / diag).roundToInt().coerceIn(10, 240)
            } else 24
        } else 24

        val pixelArrSize = c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val binnedPixelCount = if (pixelArrSize != null) {
            pixelArrSize.width.toLong() * pixelArrSize.height.toLong()
        } else 12_000_000L
        val maxResPixelCount = resolveFullSensorPixelCount(c2Info, binnedPixelCount)

        val minFocus = c2Info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val caps = c2Info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        val physInfos = runCatching { info.physicalCameraInfos }.getOrDefault(emptySet())
        val isLogical = parentLogicalId == null && (
            caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA) ||
                physInfos.size > 1
            )
        val zs = info.zoomState.value
        val hasFlash = hasFlashOverride ?: runCatching { info.hasFlashUnit() }.getOrDefault(false)

        return RawCameraDescriptor(
            cameraId = parentLogicalId ?: camId,
            physicalCameraId = if (parentLogicalId != null) camId else null,
            facing = facing,
            equivalentFocalMm = eqFocalMm,
            pixelCount = binnedPixelCount,
            maxResolutionPixelCount = maxResPixelCount,
            hasFlash = hasFlash,
            minFocusDistance = minFocus,
            minZoomRatio = zs?.minZoomRatio ?: 1f,
            maxZoomRatio = zs?.maxZoomRatio ?: 1f,
            isLogicalMultiCam = isLogical,
            physicalMemberCount = physInfos.size
        )
    }

    /**
     * Queries Android 12+ Maximum Resolution sensor arrays, StreamConfigurationMap high-res JPEG sizes,
     * and Qualcomm Quadra-CFA (`qcfa_dimension` / `quadra_cfa.availableStreamConfigurations`) vendor keys
     * so 50MP/64MP/108MP pixel-binned Quad-Bayer sensors report their true full sensor megapixel count.
     */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun resolveFullSensorPixelCount(
        c2Info: Camera2CameraInfo,
        fallbackBinnedPixels: Long
    ): Long {
        var best = fallbackBinnedPixels

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                c2Info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION)
            }.getOrNull()?.let { sz ->
                best = maxOf(best, sz.width.toLong() * sz.height.toLong())
            }
            runCatching {
                c2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)
            }.getOrNull()?.getOutputSizes(ImageFormat.JPEG)?.forEach { sz ->
                best = maxOf(best, sz.width.toLong() * sz.height.toLong())
            }
        }

        runCatching {
            c2Info.getCameraCharacteristic(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        }.getOrNull()?.let { map ->
            map.getOutputSizes(ImageFormat.JPEG)?.forEach { sz ->
                best = maxOf(best, sz.width.toLong() * sz.height.toLong())
            }
            map.getHighResolutionOutputSizes(ImageFormat.JPEG)?.forEach { sz ->
                best = maxOf(best, sz.width.toLong() * sz.height.toLong())
            }
        }

        // Qualcomm Quadra-CFA vendor tags (common on 50MP / 20MP Xiaomi, OnePlus, Motorola, Nothing sensors)
        runCatching {
            val qcfaDimKey = CameraCharacteristics.Key("org.codeaurora.qcamera3.quadra_cfa.qcfa_dimension", IntArray::class.java)
            c2Info.getCameraCharacteristic(qcfaDimKey)
        }.getOrNull()?.let { arr ->
            if (arr.size >= 2 && arr[0] > 0 && arr[1] > 0) {
                best = maxOf(best, arr[0].toLong() * arr[1].toLong())
            }
        }

        runCatching {
            val qcfaStreamsKey = CameraCharacteristics.Key("org.codeaurora.qcamera3.quadra_cfa.availableStreamConfigurations", IntArray::class.java)
            c2Info.getCameraCharacteristic(qcfaStreamsKey)
        }.getOrNull()?.let { arr ->
            var idx = 0
            while (idx + 3 < arr.size) {
                val w = arr[idx + 1]
                val h = arr[idx + 2]
                val isInput = arr[idx + 3]
                if (isInput == 0 && w > 0 && h > 0) {
                    best = maxOf(best, w.toLong() * h.toLong())
                }
                idx += 4
            }
        }

        return best
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun discoverAvailableCameras(provider: ProcessCameraProvider): List<AvailableCameraLens> {
        val rawDescriptors = mutableListOf<RawCameraDescriptor>()
        val infos = runCatching { provider.availableCameraInfos }.getOrDefault(emptyList())
        for (info in infos) {
            val logicalDesc = extractRawCameraDescriptor(info) ?: continue
            rawDescriptors.add(logicalDesc)
            val physSet = runCatching { info.physicalCameraInfos }.getOrDefault(emptySet())
            if (physSet.size > 1) {
                for (physInfo in physSet) {
                    val physId = runCatching { Camera2CameraInfo.from(physInfo).cameraId }.getOrNull() ?: continue
                    if (physId == logicalDesc.cameraId) continue
                    extractRawCameraDescriptor(
                        info = physInfo,
                        parentLogicalId = logicalDesc.cameraId,
                        hasFlashOverride = logicalDesc.hasFlash
                    )?.let { rawDescriptors.add(it) }
                }
            }
        }
        val classified = CameraLensCatalog.classifyAndSort(rawDescriptors)
        android.util.Log.i(
            "LuminaCamera",
            "Discovered ${classified.size} selectable cameras: " +
                classified.joinToString { "${it.shortLabel}[${it.key},${it.facing.label},${it.equivalentFocalMm}mm]" }
        )
        cachedAvailableCameras = classified
        return classified
    }

    @OptIn(ExperimentalCamera2Interop::class)
    private fun buildCameraSelectorForLens(
        lens: AvailableCameraLens?,
        fallbackIsFront: Boolean
    ): CameraSelector {
        if (lens == null) {
            return if (fallbackIsFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        }
        val targetFacing = when (lens.facing) {
            CameraLensFacing.FRONT -> CameraSelector.LENS_FACING_FRONT
            CameraLensFacing.EXTERNAL -> CameraSelector.LENS_FACING_EXTERNAL
            CameraLensFacing.BACK -> CameraSelector.LENS_FACING_BACK
        }
        val builder = CameraSelector.Builder()
            .addCameraFilter { infos ->
                val exact = infos.filter {
                    runCatching { Camera2CameraInfo.from(it).cameraId == lens.cameraId }.getOrDefault(false)
                }
                exact.ifEmpty {
                    infos.filter { it.lensFacing == targetFacing }.ifEmpty { infos }
                }
            }
        if (lens.physicalCameraId != null) {
            builder.setPhysicalCameraId(lens.physicalCameraId)
        }
        return builder.build()
    }

    suspend fun initialize(): CameraCapabilitiesState {
        val provider = cameraProvider ?: ProcessCameraProvider.getInstance(context).await().also {
            cameraProvider = it
        }
        val extMgr = extensionsManager ?: withTimeoutOrNull(1200L) {
            runCatching {
                ExtensionsManager.getInstanceAsync(context, provider).await()
            }.getOrNull()
        }.also {
            extensionsManager = it
        }

        val discovered = discoverAvailableCameras(provider)
        val hasBack = runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false)
        val hasFront = runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false)
        val baseSelector = if (hasBack) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA

        val supportedExt = buildSet {
            if (extMgr != null) {
                if (extMgr.isExtensionAvailable(baseSelector, ExtensionMode.NIGHT)) add(CameraMode.NIGHT)
                if (extMgr.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH)) add(CameraMode.PORTRAIT)
                if (extMgr.isExtensionAvailable(baseSelector, ExtensionMode.HDR)) add(CameraMode.AI_AUTO)
            }
        }

        val concurrentDual = runCatching {
            provider.availableConcurrentCameraInfos.any { group ->
                val facings = group.map { it.lensFacing }.toSet()
                facings.contains(CameraSelector.LENS_FACING_BACK) &&
                    facings.contains(CameraSelector.LENS_FACING_FRONT)
            }
        }.getOrDefault(false)

        val hsCaps = highSpeedEngine.queryCapabilities(isFrontCamera = !hasBack)

        return CameraCapabilitiesState(
            hasBackCamera = hasBack || discovered.any { it.facing == CameraLensFacing.BACK },
            hasFrontCamera = hasFront || discovered.any { it.facing == CameraLensFacing.FRONT },
            supportedExtensions = supportedExt,
            isDualConcurrentSupported = concurrentDual,
            isHeicSupported = heicSupported,
            isH265Supported = h265Supported,
            maxHighSpeedHardwareFps = hsCaps.maxHardwareFps,
            isConstrainedHighSpeedSupported = hsCaps.isConstrainedHighSpeedSupported,
            supportedSlowMoFps = hsCaps.supportedOptions,
            availableCameras = discovered
        )
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        mode: CameraMode,
        isFrontCamera: Boolean,
        selectedLens: AvailableCameraLens? = null,
        aspectRatioMode: AspectRatioMode,
        flashMode: FlashMode,
        proSettings: ProSettings,
        analyzer: LiveVisionAnalyzer,
        dualCamMode: DualCamMode = DualCamMode.DUAL_VIDEO,
        photoResolution: PhotoResolution = PhotoResolution.MAX,
        photoFps: PhotoFps = PhotoFps.AUTO,
        videoCodec: VideoCodec = VideoCodec.H264,
        videoResolution: VideoResolution = VideoResolution.FHD_1080,
        videoFps: VideoFps = VideoFps.FPS_30,
        slowMoFps: SlowMoFps = SlowMoFps.FPS_120,
        videoStabilizationEnabled: Boolean = true,
        onCapabilitiesUpdated: (CameraCapabilitiesState, ProSettings) -> Unit
    ) {
        val provider = cameraProvider ?: return
        val discoveredCameras = cachedAvailableCameras.ifEmpty { discoverAvailableCameras(provider) }
        val effectiveIsFront = selectedLens?.isFront ?: isFrontCamera
        val hsCaps = highSpeedEngine.queryCapabilities(
            isFrontCamera = effectiveIsFront,
            preferredCameraId = selectedLens?.cameraId
        )
        val hasBack = runCatching { provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false) ||
            discoveredCameras.any { it.facing == CameraLensFacing.BACK }
        val hasFront = runCatching { provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false) ||
            discoveredCameras.any { it.facing == CameraLensFacing.FRONT }

        if (mode == CameraMode.SLOW_MOTION && slowMoFps.fps >= 120 && hsCaps.isConstrainedHighSpeedSupported) {
            val resolved = highSpeedEngine.resolveConfigForTarget(
                isFrontCamera = effectiveIsFront,
                target = slowMoFps,
                preferFullHd = videoResolution != VideoResolution.HD_720,
                preferredCameraId = selectedLens?.cameraId
            )
            if (resolved != null) {
                runCatching { provider.unbindAll() }
                runCatching { activeHevcOutput?.release() }
                activeHevcOutput = null
                activeCamera = null
                _surfaceRequest.value = null
                _secondarySurfaceRequest.value = null
                pendingHighSpeedConfig = resolved
                onCapabilitiesUpdated(
                    CameraCapabilitiesState(
                        hasBackCamera = hasBack,
                        hasFrontCamera = hasFront,
                        maxVideoFps = hsCaps.maxHardwareFps,
                        isHeicSupported = heicSupported,
                        isH265Supported = h265Supported,
                        maxHighSpeedHardwareFps = hsCaps.maxHardwareFps,
                        isConstrainedHighSpeedSupported = true,
                        supportedSlowMoFps = hsCaps.supportedOptions,
                        availableCameras = discoveredCameras
                    ),
                    proSettings
                )
                return
            }
        }

        pendingHighSpeedConfig = null
        highSpeedEngine.release()
        val facingDefaultSelector = if (effectiveIsFront) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        val baseSelector = buildCameraSelectorForLens(selectedLens, effectiveIsFront)
        val allowExtensions = selectedLens == null ||
            (selectedLens.physicalCameraId == null && !selectedLens.isLogicalMultiCam &&
                (selectedLens.cameraId == "0" || selectedLens.cameraId == "1"))

        val (selector, extLabel) = resolveCameraSelector(baseSelector, mode, allowExtensions)

        val aspectStrategy = when (aspectRatioMode) {
            AspectRatioMode.RATIO_16_9 -> AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            AspectRatioMode.RATIO_4_3, AspectRatioMode.RATIO_1_1 -> AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        }

        val previewResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(aspectStrategy)
            .build()

        val preview = Preview.Builder()
            .setResolutionSelector(previewResolutionSelector)
            .build()
            .apply {
                setSurfaceProvider(mainExecutor) { request ->
                    _surfaceRequest.value = request
                }
            }

        val analysisTarget = if (mode == CameraMode.PANORAMA) Size(2560, 1920) else Size(960, 720)
        val analysisResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(aspectStrategy)
            .setResolutionStrategy(
                ResolutionStrategy(
                    analysisTarget,
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(analysisResolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .apply {
                setAnalyzer(analysisExecutor, analyzer)
            }
        imageAnalysis = analysis

        val useCaseGroupWithAnalysis = UseCaseGroup.Builder()
            .addUseCase(preview)
            .addUseCase(analysis)

        val useCaseGroupNoAnalysis = UseCaseGroup.Builder()
            .addUseCase(preview)

        _secondarySurfaceRequest.value = null

        // Concurrent Dual-Cam (Back + Front simultaneous PiP when hardware supports it)
        if (mode == CameraMode.DUAL_CAM && dualCamMode == DualCamMode.DUAL_VIDEO && activeRecording == null) {
            val concurrentPair = runCatching {
                provider.availableConcurrentCameraInfos.firstOrNull { group ->
                    val facings = group.map { it.lensFacing }.toSet()
                    facings.contains(CameraSelector.LENS_FACING_BACK) &&
                        facings.contains(CameraSelector.LENS_FACING_FRONT)
                }
            }.getOrNull()

            if (concurrentPair != null) {
                val backInfo = concurrentPair.first { it.lensFacing == CameraSelector.LENS_FACING_BACK }
                val frontInfo = concurrentPair.first { it.lensFacing == CameraSelector.LENS_FACING_FRONT }

                val backPreview = Preview.Builder()
                    .setResolutionSelector(previewResolutionSelector)
                    .build().apply {
                        setSurfaceProvider { _surfaceRequest.value = it }
                    }
                val frontPreview = Preview.Builder()
                    .setResolutionSelector(previewResolutionSelector)
                    .build().apply {
                        setSurfaceProvider { _secondarySurfaceRequest.value = it }
                    }
                val recorder = buildRecorder(toQualityOrder(videoResolution))
                val vc = VideoCapture.Builder(recorder)
                    .setVideoStabilizationEnabled(videoStabilizationEnabled)
                    .build()
                videoCapture = vc
                imageCapture = null

                val backConfig = ConcurrentCamera.SingleCameraConfig(
                    backInfo.cameraSelector,
                    UseCaseGroup.Builder().addUseCase(backPreview).addUseCase(analysis).addUseCase(vc).build(),
                    lifecycleOwner
                )
                val frontConfig = ConcurrentCamera.SingleCameraConfig(
                    frontInfo.cameraSelector,
                    UseCaseGroup.Builder().addUseCase(frontPreview).build(),
                    lifecycleOwner
                )

                val dualResult = runCatching {
                    provider.unbindAll()
                    val concurrent = provider.bindToLifecycle(listOf(backConfig, frontConfig))
                    activeCamera = concurrent.cameras.firstOrNull()
                    true
                }.getOrDefault(false)

                if (dualResult) {
                    val info = activeCamera?.cameraInfo
                    val zs = info?.zoomState?.value
                    val dualQualities = info?.let {
                        runCatching {
                            Recorder.getVideoCapabilities(it).getSupportedQualities(DynamicRange.SDR)
                        }.getOrNull()
                    }
                    onCapabilitiesUpdated(
                        CameraCapabilitiesState(
                            hasBackCamera = true,
                            hasFrontCamera = true,
                            hasFlash = info?.hasFlashUnit() ?: false,
                            minZoom = zs?.minZoomRatio ?: 1f,
                            maxZoom = zs?.maxZoomRatio ?: 1f,
                            currentZoom = zs?.zoomRatio ?: 1f,
                            isDualConcurrentSupported = true,
                            isHeicSupported = heicSupported,
                            isH265Supported = h265Supported,
                            supportedVideoResolutions = supportedResolutionsFromQualities(dualQualities),
                            availableCameras = discoveredCameras
                        ),
                        proSettings
                    )
                    return
                } else {
                    _secondarySurfaceRequest.value = null
                }
            }
        }

        val isVideoBind = mode == CameraMode.VIDEO ||
            mode == CameraMode.SLOW_MOTION ||
            (mode == CameraMode.DUAL_CAM && dualCamMode == DualCamMode.DUAL_VIDEO)

        val previousHevcOutput = activeHevcOutput
        val preInfo = runCatching { provider.getCameraInfo(selector) }.getOrNull()
        val preC2Info = preInfo?.let { runCatching { Camera2CameraInfo.from(it) }.getOrNull() }
        val preFpsRanges = preC2Info?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
        val requestedVideoFpsRange = if (mode != CameraMode.SLOW_MOTION) {
            findTargetFpsRange(preFpsRanges, videoFps.fps)
        } else null
        val effectiveHevcFps = requestedVideoFpsRange?.upper ?: videoFps.fps

        if (isVideoBind) {
            val useHevcRecorder = videoCodec == VideoCodec.H265 &&
                h265Supported &&
                mode != CameraMode.DUAL_CAM

            if (useHevcRecorder) {
                val hevcOut = HevcMediaRecorderOutput(
                    context = context,
                    callbackExecutor = mainExecutor,
                    useHevc = true,
                    targetFps = effectiveHevcFps
                )
                val targetRes = if (mode == CameraMode.SLOW_MOTION && videoResolution == VideoResolution.UHD_4K) {
                    Size(1920, 1080)
                } else {
                    Size(videoResolution.width, videoResolution.height)
                }
                val resSel = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspectStrategy)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            targetRes,
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()
                val vcBuilder = VideoCapture.Builder(hevcOut)
                    .setResolutionSelector(resSel)
                    .setVideoStabilizationEnabled(videoStabilizationEnabled)
                if (requestedVideoFpsRange != null) {
                    vcBuilder.setTargetFrameRate(requestedVideoFpsRange)
                }
                val vc = vcBuilder.build()
                activeHevcOutput = hevcOut
                customHevcVideoCapture = vc
                videoCapture = null
                persistentDualVideoCapture = null
                imageCapture = null
                useCaseGroupWithAnalysis.addUseCase(vc)
                useCaseGroupNoAnalysis.addUseCase(vc)
            } else {
                activeHevcOutput = null
                customHevcVideoCapture = null
                val reusePersistent = activeRecording != null &&
                    mode == CameraMode.DUAL_CAM &&
                    persistentDualVideoCapture != null

                val vc = if (reusePersistent) {
                    persistentDualVideoCapture!!
                } else {
                    val baseOrder = toQualityOrder(videoResolution)
                    val qualityList = if (mode == CameraMode.SLOW_MOTION && videoResolution == VideoResolution.UHD_4K) {
                        listOf(Quality.FHD, Quality.HD)
                    } else {
                        baseOrder
                    }
                    val recorder = buildRecorder(qualityList)
                    val vcBuilder = VideoCapture.Builder(recorder)
                        .setVideoStabilizationEnabled(videoStabilizationEnabled)
                    if (requestedVideoFpsRange != null) {
                        vcBuilder.setTargetFrameRate(requestedVideoFpsRange)
                    }
                    vcBuilder.build().also { created ->
                        persistentDualVideoCapture = if (mode == CameraMode.DUAL_CAM) created else null
                    }
                }
                videoCapture = vc
                imageCapture = null
                useCaseGroupWithAnalysis.addUseCase(vc)
                useCaseGroupNoAnalysis.addUseCase(vc)
            }
        } else {
            activeHevcOutput = null
            customHevcVideoCapture = null
            if (activeRecording == null) {
                persistentDualVideoCapture = null
            }
            if (mode == CameraMode.PANORAMA) {
                imageCapture = null
                videoCapture = null
            } else {
                val effectiveRes = if (selectedLens?.isUltraHighRes == true) PhotoResolution.MAX else photoResolution
                val photoResStrategy = if (effectiveRes == PhotoResolution.MAX) {
                    ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
                } else {
                    ResolutionStrategy(
                        photoResolutionTargetSize(effectiveRes, aspectRatioMode),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                }
                val photoResolutionSelector = ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspectStrategy)
                    .setResolutionStrategy(photoResStrategy)
                    .build()

                val captureMode = if (mode == CameraMode.NIGHT || mode == CameraMode.PRO || selectedLens?.isUltraHighRes == true) {
                    ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
                } else {
                    ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                }
                val icBuilder = ImageCapture.Builder()
                    .setCaptureMode(captureMode)
                    .setJpegQuality(if (selectedLens?.isUltraHighRes == true) 98 else 95)
                    .setResolutionSelector(photoResolutionSelector)
                    .setFlashMode(mapFlashMode(flashMode))

                // Enable RAW+JPEG or Ultra HDR when hardware supports it and not in extension mode
                val supportedFormats = preInfo?.let {
                    runCatching { ImageCapture.getImageCaptureCapabilities(it).supportedOutputFormats }.getOrNull()
                }
                if (mode == CameraMode.PRO &&
                    proSettings.rawDngEnabled &&
                    supportedFormats?.contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG) == true
                ) {
                    icBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                    proSettings.ultraHdrEnabled &&
                    extLabel == null &&
                    supportedFormats?.contains(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR) == true
                ) {
                    icBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
                }

                val ic = icBuilder.build()
                imageCapture = ic
                videoCapture = null
                useCaseGroupWithAnalysis.addUseCase(ic)
                useCaseGroupNoAnalysis.addUseCase(ic)
            }
        }

        runCatching {
            provider.unbindAll()
            if (previousHevcOutput != null && previousHevcOutput !== activeHevcOutput) {
                previousHevcOutput.release()
            }
            var finalExtLabel = extLabel
            val camera = try {
                provider.bindToLifecycle(
                    lifecycleOwner,
                    selector,
                    useCaseGroupWithAnalysis.build()
                )
            } catch (_: Exception) {
                // Many OEM CameraX Extensions (Bokeh/Night/HDR) reject ImageAnalysis or 3-stream combos.
                if (extLabel != null && (mode == CameraMode.NIGHT || mode == CameraMode.PORTRAIT)) {
                    try {
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            selector,
                            useCaseGroupNoAnalysis.build()
                        )
                    } catch (_: Exception) {
                        finalExtLabel = null
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            baseSelector,
                            useCaseGroupWithAnalysis.build()
                        )
                    }
                } else {
                    finalExtLabel = null
                    provider.unbindAll()
                    try {
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            baseSelector,
                            useCaseGroupWithAnalysis.build()
                        )
                    } catch (_: Exception) {
                        provider.unbindAll()
                        try {
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                baseSelector,
                                useCaseGroupNoAnalysis.build()
                            )
                        } catch (_: Exception) {
                            provider.unbindAll()
                            provider.bindToLifecycle(
                                lifecycleOwner,
                                facingDefaultSelector,
                                useCaseGroupNoAnalysis.build()
                            )
                        }
                    }
                }
            }
            activeCamera = camera

            val info = camera.cameraInfo
            info.cameraState.observe(lifecycleOwner) { camState ->
                val err = camState.error
                if (err != null) {
                    android.util.Log.w("LuminaCamera", "CameraState error code=${err.code} critical=${err.cause}")
                    onCameraRecoverNeeded?.invoke()
                }
            }
            val zoomState = info.zoomState.value
            val expState = info.exposureState
            val c2Info = runCatching { Camera2CameraInfo.from(info) }.getOrNull()
            isoRange = c2Info?.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            exposureTimeRangeNs = c2Info?.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            minFocusDistance = c2Info?.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f

            val ultraHdrCapable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching {
                    ImageCapture.getImageCaptureCapabilities(info)
                        .supportedOutputFormats
                        .contains(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
                }.getOrDefault(false)
            } else false

            val rawDngCapable = runCatching {
                ImageCapture.getImageCaptureCapabilities(info)
                    .supportedOutputFormats
                    .contains(ImageCapture.OUTPUT_FORMAT_RAW_JPEG)
            }.getOrDefault(false)

            // Apply initial torch state if TORCH selected and hardware flash is available
            if (info.hasFlashUnit()) {
                camera.cameraControl.enableTorch(flashMode == FlashMode.TORCH)
            }

            val expRange = expState.exposureCompensationRange
            val updatedPro = proSettings.copy(
                exposureCompRange = expRange.lower..expRange.upper,
                exposureCompIndex = expState.exposureCompensationIndex,
                exposureStepEv = expState.exposureCompensationStep.toFloat(),
                ultraHdrSupported = ultraHdrCapable,
                rawDngSupported = rawDngCapable
            )

            val supportedExt = buildSet {
                val extMgr = extensionsManager
                if (extMgr != null) {
                    if (extMgr.isExtensionAvailable(baseSelector, ExtensionMode.NIGHT)) add(CameraMode.NIGHT)
                    if (extMgr.isExtensionAvailable(baseSelector, ExtensionMode.BOKEH)) add(CameraMode.PORTRAIT)
                    if (extMgr.isExtensionAvailable(baseSelector, ExtensionMode.HDR)) add(CameraMode.AI_AUTO)
                }
            }

            val fpsRanges = c2Info?.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            val maxFps = fpsRanges?.maxOfOrNull { it.upper } ?: 30
            val desiredFpsRange: Range<Int>? = when {
                mode == CameraMode.SLOW_MOTION && fpsRanges != null -> {
                    fpsRanges
                        .filter { it.upper >= 60 }
                        .maxWithOrNull(compareBy<Range<Int>> { it.upper }.thenBy { it.lower })
                        ?: fpsRanges.maxWithOrNull(compareBy<Range<Int>> { it.upper }.thenBy { it.lower })
                }
                isVideoBind -> findTargetFpsRange(fpsRanges, videoFps.fps)
                photoFps.fps != null -> findTargetFpsRange(fpsRanges, photoFps.fps)
                else -> null
            }
            if (desiredFpsRange != null && (mode != CameraMode.PRO || proSettings.shutterSpeedNs == null)) {
                runCatching {
                    val c2Control = Camera2CameraControl.from(camera.cameraControl)
                    c2Control.setCaptureRequestOptions(
                        CaptureRequestOptions.Builder()
                            .setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, desiredFpsRange)
                            .build()
                    )
                }
            }

            val videoQualities = runCatching {
                Recorder.getVideoCapabilities(info).getSupportedQualities(DynamicRange.SDR)
            }.getOrNull()
            val supportedRes = supportedResolutionsFromQualities(videoQualities)
            val supportedFps = supportedFpsFromRanges(fpsRanges)
            val boundPhotoRes = if (!isVideoBind) {
                imageCapture?.resolutionInfo?.resolution?.let { "${it.width}x${it.height}" }.orEmpty()
            } else ""

            val concurrentDual = runCatching {
                provider.availableConcurrentCameraInfos.any { group ->
                    val facings = group.map { it.lensFacing }.toSet()
                    facings.contains(CameraSelector.LENS_FACING_BACK) &&
                        facings.contains(CameraSelector.LENS_FACING_FRONT)
                }
            }.getOrDefault(false)

            val focalArr = c2Info?.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val physSize = c2Info?.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val eqFocalMm = if (focalArr != null && focalArr.isNotEmpty() && physSize != null) {
                val diag = hypot(physSize.width.toDouble(), physSize.height.toDouble()).toFloat()
                if (diag > 0.5f && focalArr[0] > 0.5f) {
                    (focalArr[0] * 43.266f / diag).roundToInt().coerceIn(10, 200)
                } else 24
            } else 24

            val newCaps = CameraCapabilitiesState(
                hasBackCamera = hasBack,
                hasFrontCamera = hasFront,
                hasFlash = info.hasFlashUnit(),
                minZoom = zoomState?.minZoomRatio ?: 1f,
                maxZoom = zoomState?.maxZoomRatio ?: 1f,
                currentZoom = zoomState?.zoomRatio ?: 1f,
                supportedExtensions = supportedExt,
                activeExtensionLabel = finalExtLabel,
                maxVideoFps = maxFps,
                isDualConcurrentSupported = concurrentDual,
                isHeicSupported = heicSupported,
                isH265Supported = h265Supported,
                baseEquivalentFocalMm = selectedLens?.equivalentFocalMm ?: eqFocalMm,
                supportedVideoResolutions = supportedRes,
                supportedVideoFps = supportedFps,
                activePhotoResolutionLabel = boundPhotoRes,
                maxHighSpeedHardwareFps = hsCaps.maxHardwareFps,
                isConstrainedHighSpeedSupported = hsCaps.isConstrainedHighSpeedSupported,
                supportedSlowMoFps = hsCaps.supportedOptions,
                availableCameras = discoveredCameras
            )

            if (mode == CameraMode.PRO) {
                applyProControls(updatedPro)
            }

            onCapabilitiesUpdated(newCaps, updatedPro)
        }.onFailure { err ->
            android.util.Log.e("LuminaCamera", "bindCamera failed", err)
            activeCamera = null
            _surfaceRequest.value = null
            onCameraRecoverNeeded?.invoke()
        }
    }

    fun unbind() {
        highSpeedEngine.release()
        pendingHighSpeedConfig = null
        runCatching { cameraProvider?.unbindAll() }
        activeCamera = null
        _surfaceRequest.value = null
        _secondarySurfaceRequest.value = null
    }

    fun attachHighSpeedPreviewSurface(
        surface: Surface,
        onReady: () -> Unit,
        onError: (String) -> Unit
    ) {
        val cfg = pendingHighSpeedConfig ?: return
        highSpeedEngine.openPreviewSession(cfg, surface, onReady, onError)
    }

    fun startHighSpeedSlowMoRecording(
        outFile: java.io.File,
        useHevc: Boolean,
        deviceCardinalDeg: Float = 0f,
        onStarted: () -> Unit,
        onDurationTick: (Long) -> Unit,
        onError: (String) -> Unit
    ) {
        highSpeedEngine.startRecording(outFile, useHevc, deviceCardinalDeg, onStarted, onDurationTick, onError)
    }

    fun getLastHighSpeedOrientationHint(): Int = highSpeedEngine.lastRecordedOrientationHint

    fun stopHighSpeedSlowMoRecording(onFinished: (Boolean, String?) -> Unit) {
        highSpeedEngine.stopRecording(onFinished)
    }

    fun releaseHighSpeedSession() {
        highSpeedEngine.release()
    }

    private fun resolveCameraSelector(
        base: CameraSelector,
        mode: CameraMode,
        allowExtensions: Boolean = true
    ): Pair<CameraSelector, String?> {
        if (!allowExtensions) return base to null
        val extMgr = extensionsManager ?: return base to null
        val targetExt = when (mode) {
            CameraMode.NIGHT -> ExtensionMode.NIGHT to "Night HW"
            CameraMode.AI_AUTO -> ExtensionMode.HDR to "HDR HW"
            else -> return base to null
        }
        return if (runCatching { extMgr.isExtensionAvailable(base, targetExt.first) }.getOrDefault(false)) {
            extMgr.getExtensionEnabledCameraSelector(base, targetExt.first) to targetExt.second
        } else {
            base to null
        }
    }

    private fun mapFlashMode(mode: FlashMode): Int = when (mode) {
        FlashMode.OFF, FlashMode.TORCH -> ImageCapture.FLASH_MODE_OFF
        FlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
        FlashMode.ON -> ImageCapture.FLASH_MODE_ON
    }

    fun setFlashMode(mode: FlashMode) {
        imageCapture?.flashMode = mapFlashMode(mode)
        val hasUnit = activeCamera?.cameraInfo?.hasFlashUnit() == true
        if (hasUnit) {
            activeCamera?.cameraControl?.enableTorch(mode == FlashMode.TORCH)
        }
    }

    /**
     * Triggers center AF + AE + AWB metering (e.g. while screen-flash illuminates the subject)
     * and awaits completion up to [timeoutMs] before snapping the photo.
     */
    suspend fun triggerCenterFocusForFlash(timeoutMs: Long = 950L): Boolean {
        val control = activeCamera?.cameraControl ?: return false
        val factory = SurfaceOrientedMeteringPointFactory(1f, 1f)
        val centerPt = factory.createPoint(0.5f, 0.5f)
        val action = FocusMeteringAction.Builder(
            centerPt,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        return runCatching {
            withTimeoutOrNull(timeoutMs) {
                control.startFocusAndMetering(action).await().isFocusSuccessful
            } ?: true
        }.getOrDefault(false)
    }

    fun setZoomRatio(ratio: Float): Float {
        val info = activeCamera?.cameraInfo ?: return ratio
        val zoom = info.zoomState.value ?: return ratio
        val clamped = ratio.coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
        activeCamera?.cameraControl?.setZoomRatio(clamped)
        return clamped
    }

    fun getCurrentZoom(): Float = activeCamera?.cameraInfo?.zoomState?.value?.zoomRatio ?: 1f

    fun tapToFocus(surfaceX: Float, surfaceY: Float, surfaceWidth: Float, surfaceHeight: Float) {
        val control = activeCamera?.cameraControl ?: return
        if (surfaceWidth <= 0f || surfaceHeight <= 0f) return
        val factory = SurfaceOrientedMeteringPointFactory(surfaceWidth, surfaceHeight)
        val point = factory.createPoint(surfaceX, surfaceY)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        )
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()
        control.startFocusAndMetering(action)
    }

    /**
     * Locks focus and metering at [surfaceX], [surfaceY] persistently (disableAutoCancel)
     * while leaving exposure compensation adjustable via the brightness slider.
     */
    fun lockFocusAt(surfaceX: Float, surfaceY: Float, surfaceWidth: Float, surfaceHeight: Float) {
        val control = activeCamera?.cameraControl ?: return
        if (surfaceWidth <= 0f || surfaceHeight <= 0f) return
        val factory = SurfaceOrientedMeteringPointFactory(surfaceWidth, surfaceHeight)
        val point = factory.createPoint(surfaceX, surfaceY)
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE or FocusMeteringAction.FLAG_AWB
        )
            .disableAutoCancel()
            .build()
        control.startFocusAndMetering(action)
    }

    fun unlockFocusAndMetering() {
        activeCamera?.cameraControl?.cancelFocusAndMetering()
        setAeAfLock(false)
    }

    fun setExposureCompensation(index: Int) {
        activeCamera?.cameraControl?.setExposureCompensationIndex(index)
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun setAeAfLock(locked: Boolean) {
        val cam = activeCamera ?: return
        runCatching {
            val c2Control = Camera2CameraControl.from(cam.cameraControl)
            val builder = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, locked)
                .setCaptureRequestOption(
                    CaptureRequest.CONTROL_AF_MODE,
                    if (locked) CaptureRequest.CONTROL_AF_MODE_AUTO
                    else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                )
            c2Control.setCaptureRequestOptions(builder.build())
        }
    }

    fun applyAudioInputRoute(source: AudioInputSource): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "Default mic"
        val inputs = am.getDevices(AudioManager.GET_DEVICES_INPUTS)
        val matched = when (source) {
            AudioInputSource.WIRED -> inputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            AudioInputSource.BLUETOOTH -> inputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
            AudioInputSource.PHONE_MIC -> inputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            AudioInputSource.AUTO -> null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                if (matched != null) {
                    am.setCommunicationDevice(matched)
                } else {
                    am.clearCommunicationDevice()
                }
            }
        }
        return when {
            source == AudioInputSource.AUTO -> "Audio: Auto mic"
            matched != null -> "Audio: ${source.label} connected"
            else -> "${source.label} not connected • using Phone Mic"
        }
    }

    @OptIn(ExperimentalCamera2Interop::class)
    fun applyProControls(pro: ProSettings) {
        val cam = activeCamera ?: return
        val c2Control = runCatching { Camera2CameraControl.from(cam.cameraControl) }.getOrNull() ?: return
        val builder = CaptureRequestOptions.Builder()

        // White balance
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, pro.whiteBalance.awbMode)

        // Manual ISO / Shutter (both must be provided in AE_MODE_OFF for reliable HAL output)
        if (pro.manualIso != null || pro.shutterSpeedNs != null) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val rawIso = pro.manualIso ?: 200
            val clampedIso = isoRange?.let { rawIso.coerceIn(it.lower, it.upper) } ?: rawIso
            val rawExp = pro.shutterSpeedNs ?: 16_666_666L
            val clampedExp = exposureTimeRangeNs?.let { rawExp.coerceIn(it.lower, it.upper) } ?: rawExp
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, clampedIso)
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, clampedExp)
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        }

        // Manual focus (skip on fixed-focus lenses where minFocusDistance <= 0)
        if (pro.focusDistance != null && minFocusDistance > 0f) {
            val clampedFocus = pro.focusDistance.coerceIn(0f, minFocusDistance)
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, clampedFocus)
        } else {
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
        }

        c2Control.setCaptureRequestOptions(builder.build())
    }

    private fun buildRecorder(qualities: List<Quality>): Recorder {
        return Recorder.Builder()
            .setQualitySelector(QualitySelector.fromOrderedList(qualities))
            .build()
    }

    private fun photoResolutionTargetSize(res: PhotoResolution, aspect: AspectRatioMode): Size {
        val w = res.targetWidth.coerceAtLeast(1280)
        val h = when (aspect) {
            AspectRatioMode.RATIO_4_3 -> res.targetHeight.coerceAtLeast(960)
            AspectRatioMode.RATIO_16_9 -> (w * 9) / 16
            AspectRatioMode.RATIO_1_1 -> w
        }
        return Size(w, h)
    }

    private fun toQualityOrder(preferred: VideoResolution): List<Quality> {
        val target = when (preferred) {
            VideoResolution.UHD_4K -> Quality.UHD
            VideoResolution.FHD_1080 -> Quality.FHD
            VideoResolution.HD_720 -> Quality.HD
            VideoResolution.SD_480 -> Quality.SD
        }
        val fallback = listOf(Quality.FHD, Quality.HD, Quality.UHD, Quality.SD)
        return (listOf(target) + fallback).distinct()
    }

    private fun supportedResolutionsFromQualities(qualities: List<Quality>?): List<VideoResolution> {
        if (qualities.isNullOrEmpty()) {
            return listOf(VideoResolution.FHD_1080, VideoResolution.HD_720)
        }
        val mapped = buildList {
            if (Quality.UHD in qualities) add(VideoResolution.UHD_4K)
            if (Quality.FHD in qualities) add(VideoResolution.FHD_1080)
            if (Quality.HD in qualities) add(VideoResolution.HD_720)
            if (Quality.SD in qualities) add(VideoResolution.SD_480)
        }
        return mapped.ifEmpty { listOf(VideoResolution.FHD_1080, VideoResolution.HD_720) }
    }

    private fun supportedFpsFromRanges(ranges: Array<Range<Int>>?): List<VideoFps> {
        if (ranges.isNullOrEmpty()) return listOf(VideoFps.FPS_24, VideoFps.FPS_30)
        val list = VideoFps.entries.filter { target ->
            target == VideoFps.FPS_30 || ranges.any { it.upper == target.fps }
        }
        return list.ifEmpty { listOf(VideoFps.FPS_30) }
    }

    private fun findTargetFpsRange(ranges: Array<Range<Int>>?, targetFps: Int): Range<Int>? {
        if (ranges.isNullOrEmpty()) return null
        return ranges.firstOrNull { it.lower == targetFps && it.upper == targetFps }
            ?: ranges.filter { it.upper == targetFps }.maxByOrNull { it.lower }
    }

    fun capturePhotoToTempFile(
        tempFile: java.io.File,
        isFrontCamera: Boolean,
        onCaptured: () -> Unit,
        onError: (String) -> Unit
    ) {
        val ic = imageCapture ?: run {
            onError("Camera not ready for capture")
            return
        }
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile)
            .setMetadata(
                ImageCapture.Metadata().apply {
                    isReversedHorizontal = isFrontCamera
                }
            )
            .build()
        ic.takePicture(
            outputOptions,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    onCaptured()
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception.message ?: "Capture failed")
                }
            }
        )
    }

    fun capturePhoto(
        isFrontCamera: Boolean,
        saveRawDng: Boolean = false,
        onSaved: (Uri) -> Unit,
        onError: (String) -> Unit
    ) {
        val ic = imageCapture ?: run {
            onError("Camera not ready for photo capture")
            return
        }

        val ts = System.currentTimeMillis()
        val jpegValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "hkmtech_$ts.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/hkmtech")
            }
        }

        val jpegOptions = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            jpegValues
        ).apply {
            setMetadata(
                ImageCapture.Metadata().apply {
                    isReversedHorizontal = isFrontCamera
                }
            )
        }.build()

        val callback = object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                val savedUri = outputFileResults.savedUri
                if (savedUri != null) {
                    onSaved(savedUri)
                } else {
                    onError("Photo saved without URI")
                }
            }

            override fun onError(exception: ImageCaptureException) {
                onError(exception.message ?: "Capture failed")
            }
        }

        if (saveRawDng && ic.outputFormat == ImageCapture.OUTPUT_FORMAT_RAW_JPEG) {
            val rawValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "hkmtech_$ts.dng")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/x-adobe-dng")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/hkmtech")
                }
            }
            val rawOptions = ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                rawValues
            ).build()
            ic.takePicture(rawOptions, jpegOptions, mainExecutor, callback)
        } else {
            ic.takePicture(jpegOptions, mainExecutor, callback)
        }
    }

    fun captureBitmapInMemory(
        isFrontCamera: Boolean,
        onCaptured: (android.graphics.Bitmap) -> Unit,
        onError: (String) -> Unit
    ) {
        val ic = imageCapture ?: run {
            onError("Camera not ready")
            return
        }
        ic.takePicture(
            mainExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val raw = image.toBitmap()
                        val rot = image.imageInfo.rotationDegrees
                        val matrix = android.graphics.Matrix()
                        if (rot != 0) matrix.postRotate(rot.toFloat())
                        if (isFrontCamera) matrix.postScale(-1f, 1f)
                        val upright = if (rot != 0 || isFrontCamera) {
                            android.graphics.Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, false)
                        } else raw
                        onCaptured(upright)
                    } catch (e: Exception) {
                        onError(e.message ?: "Frame capture failed")
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception.message ?: "Capture failed")
                }
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun startVideoRecording(
        enableAudio: Boolean,
        persistent: Boolean = false,
        onStarted: () -> Unit,
        onDurationTick: (Long) -> Unit,
        onAudioAmplitude: (Float) -> Unit = {},
        onFinalized: (Uri?, String?) -> Unit
    ) {
        val hevcOut = activeHevcOutput
        if (hevcOut != null && customHevcVideoCapture != null) {
            hevcOut.startToMediaStore(
                enableAudio = enableAudio,
                onStarted = onStarted,
                onDurationTick = onDurationTick,
                onAudioAmplitude = onAudioAmplitude,
                onFinalized = onFinalized
            )
            return
        }

        val vc = videoCapture ?: run {
            onFinalized(null, "VideoCapture not bound")
            return
        }

        val name = "hkmtech_VID_${System.currentTimeMillis()}.mp4"
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/hkmtech")
            }
        }

        val outputOptions = MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )
            .setContentValues(contentValues)
            .build()

        val pending = vc.output.prepareRecording(context, outputOptions).apply {
            if (enableAudio) {
                withAudioEnabled()
            }
            if (persistent) {
                asPersistentRecording()
            }
        }

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Status -> {
                    val sec = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos)
                    onDurationTick(sec)
                    val amp = event.recordingStats.audioStats.audioAmplitude
                    val norm = if (amp > 0.0) (amp / 32767.0).toFloat().coerceIn(0f, 1f) else 0f
                    onAudioAmplitude(norm)
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (event.hasError()) {
                        onFinalized(null, event.cause?.message ?: "Recording failed")
                    } else {
                        onFinalized(event.outputResults.outputUri, null)
                    }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startSlowMotionRecording(
        onStarted: () -> Unit,
        onDurationTick: (Long) -> Unit,
        onFinalized: (java.io.File?, String?) -> Unit
    ) {
        val tempFile = java.io.File(context.cacheDir, "slomo_raw_${System.currentTimeMillis()}.mp4")
        val hevcOut = activeHevcOutput
        if (hevcOut != null && customHevcVideoCapture != null) {
            hevcOut.startToTempFile(
                tempFile = tempFile,
                onStarted = onStarted,
                onDurationTick = onDurationTick,
                onFinalized = onFinalized
            )
            return
        }

        val vc = videoCapture ?: run {
            tempFile.delete()
            onFinalized(null, "Slow-Mo VideoCapture not bound")
            return
        }

        val outputOptions = FileOutputOptions.Builder(tempFile).build()
        val pending = vc.output.prepareRecording(context, outputOptions)

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Start -> onStarted()
                is VideoRecordEvent.Status -> {
                    val sec = TimeUnit.NANOSECONDS.toSeconds(event.recordingStats.recordedDurationNanos)
                    onDurationTick(sec)
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    if (event.hasError()) {
                        tempFile.delete()
                        onFinalized(null, event.cause?.message ?: "Slow-Mo recording failed")
                    } else {
                        onFinalized(tempFile, null)
                    }
                }
            }
        }
    }

    fun togglePauseRecording(): Boolean {
        val rec = activeRecording ?: return false
        return false // Tracked by ViewModel state; helper methods below
    }

    fun pauseRecording() {
        activeHevcOutput?.pause()
        activeRecording?.pause()
    }

    fun resumeRecording() {
        activeHevcOutput?.resume()
        activeRecording?.resume()
    }

    fun stopVideoRecording() {
        activeHevcOutput?.stop()
        activeRecording?.stop()
    }

    fun release() {
        highSpeedEngine.release()
        runCatching { activeHevcOutput?.release() }
        activeHevcOutput = null
        runCatching { activeRecording?.stop() }
        runCatching { cameraProvider?.unbindAll() }
        runCatching { analysisExecutor.shutdown() }
    }
}
