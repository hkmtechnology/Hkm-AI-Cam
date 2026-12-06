package com.hkmtech.luminaaicam.viewmodel

import android.app.Application
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Surface
import androidx.camera.core.SurfaceRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.hkmtech.luminaaicam.ai.AiMediaIndex
import com.hkmtech.luminaaicam.ai.BitmapVideoEncoder
import com.hkmtech.luminaaicam.ai.ComputationalPhotoEngine
import com.hkmtech.luminaaicam.ai.CreatorProEngine
import com.hkmtech.luminaaicam.ai.CubeLut3D
import com.hkmtech.luminaaicam.ai.FaceMorphEngine
import com.hkmtech.luminaaicam.ai.GenAiEngine
import com.hkmtech.luminaaicam.ai.HorizonSensor
import com.hkmtech.luminaaicam.ai.LiveTranslator
import com.hkmtech.luminaaicam.ai.LiveVisionAnalyzer
import com.hkmtech.luminaaicam.ai.LongExposureAccumulator
import com.hkmtech.luminaaicam.ai.LookRecipeStore
import com.hkmtech.luminaaicam.ai.PanoramaStitcher
import com.hkmtech.luminaaicam.ai.PhotoAiProcessor
import com.hkmtech.luminaaicam.ai.ShaderAndLutEngine
import com.hkmtech.luminaaicam.ai.VaultStore
import com.hkmtech.luminaaicam.ai.VideoMediaStoreUtils
import com.hkmtech.luminaaicam.ai.VoiceShutterController
import com.hkmtech.luminaaicam.camera.Camera2HighResCapturer
import com.hkmtech.luminaaicam.camera.CameraManager
import com.hkmtech.luminaaicam.model.AiSettings
import com.hkmtech.luminaaicam.model.AspectRatioMode
import com.hkmtech.luminaaicam.model.AudioInputSource
import com.hkmtech.luminaaicam.model.AvailableCameraLens
import com.hkmtech.luminaaicam.model.CameraMode
import com.hkmtech.luminaaicam.model.CameraUiState
import com.hkmtech.luminaaicam.model.CapturedMediaItem
import com.hkmtech.luminaaicam.model.ColorTuneSettings
import com.hkmtech.luminaaicam.model.DualCamMode
import com.hkmtech.luminaaicam.model.FaceMorphState
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.FlashMode
import com.hkmtech.luminaaicam.model.FlashPolicy
import com.hkmtech.luminaaicam.model.FocusExposureMath
import com.hkmtech.luminaaicam.model.FocusIndicatorState
import com.hkmtech.luminaaicam.model.GridMode
import com.hkmtech.luminaaicam.model.IntervalometerOption
import com.hkmtech.luminaaicam.model.LiveAiOverlayState
import com.hkmtech.luminaaicam.model.LongExposureDuration
import com.hkmtech.luminaaicam.model.LongExposureOutput
import com.hkmtech.luminaaicam.model.LongExposureStyle
import com.hkmtech.luminaaicam.model.PANORAMA_MAX_FRAMES
import com.hkmtech.luminaaicam.model.PhotoFormat
import com.hkmtech.luminaaicam.model.PhotoFps
import com.hkmtech.luminaaicam.model.PhotoResolution
import com.hkmtech.luminaaicam.model.ProColorProfile
import com.hkmtech.luminaaicam.model.SavedLookRecipe
import com.hkmtech.luminaaicam.model.SlowMoFps
import com.hkmtech.luminaaicam.model.SlowMotionSpeed
import com.hkmtech.luminaaicam.model.TimelapseInterval
import com.hkmtech.luminaaicam.model.TimelapseMath
import com.hkmtech.luminaaicam.model.TimerOption
import com.hkmtech.luminaaicam.model.TopShotCandidate
import com.hkmtech.luminaaicam.model.TranslateTargetLang
import com.hkmtech.luminaaicam.model.VideoCodec
import com.hkmtech.luminaaicam.model.VideoFps
import com.hkmtech.luminaaicam.model.VideoResolution
import com.hkmtech.luminaaicam.model.WatermarkStyle
import com.hkmtech.luminaaicam.model.WhiteBalancePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

class CameraViewModel(application: Application) : AndroidViewModel(application) {

    val cameraManager = CameraManager(application)
    val photoAiProcessor = PhotoAiProcessor(application)
    val genAiEngine = GenAiEngine(application, photoAiProcessor)
    private val aiMediaIndex = AiMediaIndex(application)
    private val lookRecipeStore = LookRecipeStore(application)
    private val vaultStore = VaultStore(application)
    private val horizonSensor = HorizonSensor(application)
    private val liveTranslator = LiveTranslator()

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    val surfaceRequest: StateFlow<SurfaceRequest?> = cameraManager.surfaceRequest
    val secondarySurfaceRequest: StateFlow<SurfaceRequest?> = cameraManager.secondarySurfaceRequest

    private val _portraitOverlayBitmap = MutableStateFlow<Bitmap?>(null)
    val portraitOverlayBitmap: StateFlow<Bitmap?> = _portraitOverlayBitmap.asStateFlow()

    private val _proAssistOverlayBitmap = MutableStateFlow<Bitmap?>(null)
    val proAssistOverlayBitmap: StateFlow<Bitmap?> = _proAssistOverlayBitmap.asStateFlow()

    private val _specialPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val specialPreviewBitmap: StateFlow<Bitmap?> = _specialPreviewBitmap.asStateFlow()

    private val _stopMotionOnionBitmap = MutableStateFlow<Bitmap?>(null)
    val stopMotionOnionBitmap: StateFlow<Bitmap?> = _stopMotionOnionBitmap.asStateFlow()

    private val _dualReactionPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val dualReactionPreviewBitmap: StateFlow<Bitmap?> = _dualReactionPreviewBitmap.asStateFlow()

    private val _topShotCandidates = MutableStateFlow<List<TopShotCandidate>>(emptyList())
    val topShotCandidates: StateFlow<List<TopShotCandidate>> = _topShotCandidates.asStateFlow()

    private val faceMorphEngine = FaceMorphEngine(application)
    private val _faceMorphPreviewBitmap = MutableStateFlow<Bitmap?>(null)
    val faceMorphPreviewBitmap: StateFlow<Bitmap?> = _faceMorphPreviewBitmap.asStateFlow()
    private var cachedMorphPair: FaceMorphEngine.MorphPair? = null
    private var morphPrepareJob: Job? = null
    private var morphExportJob: Job? = null

    var customCubeLut: CubeLut3D? = null
        private set

    private var lastAutoShutterMs = 0L
    private var lastAutoFrameAdjustMs = 0L
    private var countdownJob: Job? = null
    private var intervalometerJob: Job? = null
    private var bannerJob: Job? = null
    private var focusHideJob: Job? = null
    private var specialTimerJob: Job? = null
    private var translateJob: Job? = null
    private var lastLifecycleOwner: LifecycleOwner? = null
    private var pendingBindLifecycleOwner: LifecycleOwner? = null
    private var isCameraInitializing = true
    private var cameraRecoveryJob: Job? = null
    private var lastRecoveryAttemptMs = 0L
    private var lastBackCameraKey: String? = null
    private var lastFrontCameraKey: String? = null
    private val highResCapturer = Camera2HighResCapturer(application)
    private var halNative50MpBlocked = false

    private val specialExecutor = Executors.newSingleThreadExecutor()
    private val panoramaFrames = mutableListOf<Bitmap>()
    private val stopMotionFrames = mutableListOf<Bitmap>()
    private var lastPanoramaYawDeg = 0f
    private var lastPanoramaCaptureMs = 0L
    private var lastTimelapseFrameMs = 0L
    private var videoEncoder: BitmapVideoEncoder? = null
    private var videoEncoderFile: File? = null
    private var longExposureAccumulator: LongExposureAccumulator? = null
    private var latestLongExposureBitmap: Bitmap? = null
    private var specialCaptureStartMs = 0L
    private var specialFinishing = false
    private var lastFocusNormX = 0.5f
    private var lastFocusNormY = 0.5f
    private var highSpeedTempFile: File? = null

    private val voiceShutterController = VoiceShutterController(
        context = application,
        onCommand = { cmd -> handleVoiceCommand(cmd) },
        onListeningChanged = { listening ->
            _uiState.update { it.copy(voiceListeningActive = listening) }
        }
    )

    private val liveVisionAnalyzer = LiveVisionAnalyzer(
        onAnalysisResult = { overlay -> handleLiveAiResult(overlay) },
        onPortraitBokehOverlay = { overlayBmp ->
            if (_uiState.value.cameraMode == CameraMode.PORTRAIT) {
                _portraitOverlayBitmap.value = overlayBmp
            } else if (_portraitOverlayBitmap.value != null) {
                _portraitOverlayBitmap.value = null
            }
        },
        onProAssistOverlay = { assistBmp ->
            val st = _uiState.value
            if (st.proSettings.focusPeakingEnabled || st.proSettings.zebraStripesEnabled) {
                _proAssistOverlayBitmap.value = assistBmp
            } else if (_proAssistOverlayBitmap.value != null) {
                _proAssistOverlayBitmap.value = null
            }
        },
        onSpecialFrame = { frame -> handleSpecialCaptureFrame(frame) }
    )

    init {
        cameraManager.setCameraRecoveryCallback { scheduleCameraRecovery() }
        _uiState.update {
            it.copy(
                lookRecipes = lookRecipeStore.loadAll(),
                vaultUris = vaultStore.loadVaultUris(),
                hasVaultPin = vaultStore.hasPin(),
                availableStorageLabel = CreatorProEngine.queryAvailableStorageSummary()
            )
        }
        viewModelScope.launch {
            initializeCameraEngineAndBindIfPending()
        }
        viewModelScope.launch {
            val genCap = genAiEngine.checkCapability()
            _uiState.update { it.copy(genAiCapability = genCap) }
        }
        photoAiProcessor.requestOptionalModules()
        horizonSensor.start(
            onHorizon = { horizon ->
                if (_uiState.value.aiSettings.horizonLevelEnabled) {
                    _uiState.update {
                        it.copy(
                            horizonState = horizon,
                            horizonRollDeg = horizon.tiltFromLevelDeg,
                            isHorizonLevel = horizon.isLevel
                        )
                    }
                }
            },
            onPanYaw = { yawDeg ->
                if (_uiState.value.cameraMode == CameraMode.PANORAMA) {
                    _uiState.update { it.copy(panoramaTargetHintDeg = yawDeg) }
                }
            }
        )
    }

    fun onPermissionsUpdated(hasCamera: Boolean, hasAudio: Boolean) {
        _uiState.update {
            it.copy(hasCameraPermission = hasCamera, hasAudioPermission = hasAudio)
        }
        if (hasCamera) {
            refreshRecentMedia()
            val owner = pendingBindLifecycleOwner ?: lastLifecycleOwner
            if (owner != null && !cameraManager.hasActiveCamera()) {
                bindCamera(owner)
            }
        }
    }

    fun setTabletopPosture(isTabletop: Boolean) {
        _uiState.update { it.copy(isTabletopPosture = isTabletop) }
    }

    private suspend fun initializeCameraEngineAndBindIfPending() {
        isCameraInitializing = true
        val caps = runCatching { cameraManager.initialize() }.getOrNull()
        isCameraInitializing = false
        if (caps != null) {
            _uiState.update { cur ->
                val defaultLens = resolveDefaultLens(caps.availableCameras, cur.isFrontCamera, cur.selectedCameraKey)
                cur.copy(
                    capabilities = caps,
                    selectedCameraKey = cur.selectedCameraKey ?: defaultLens?.key
                )
            }
        }
        val state = _uiState.value
        val pendingOwner = pendingBindLifecycleOwner ?: lastLifecycleOwner
        if (pendingOwner != null &&
            state.hasCameraPermission &&
            state.selectedMediaForEditor == null &&
            !state.showGalleryScreen &&
            !cameraManager.hasActiveCamera()
        ) {
            pendingBindLifecycleOwner = null
            bindCamera(pendingOwner)
        }
    }

    fun ensureCameraBound(lifecycleOwner: LifecycleOwner) {
        val state = _uiState.value
        if (!state.hasCameraPermission || state.selectedMediaForEditor != null || state.showGalleryScreen) return
        if (!cameraManager.hasActiveCamera() || surfaceRequest.value == null) {
            bindCamera(lifecycleOwner)
        }
    }

    private fun scheduleCameraRecovery() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRecoveryAttemptMs < 1100L) return
        lastRecoveryAttemptMs = now
        cameraRecoveryJob?.cancel()
        cameraRecoveryJob = viewModelScope.launch {
            delay(450L)
            val owner = lastLifecycleOwner ?: return@launch
            val state = _uiState.value
            if (state.hasCameraPermission &&
                state.selectedMediaForEditor == null &&
                !state.showGalleryScreen &&
                owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) &&
                !cameraManager.hasActiveCamera()
            ) {
                bindCamera(owner)
            }
        }
    }

    fun bindCamera(lifecycleOwner: LifecycleOwner) {
        lastLifecycleOwner = lifecycleOwner
        val state = _uiState.value
        if (!state.hasCameraPermission) return

        if (!cameraManager.isReady) {
            pendingBindLifecycleOwner = lifecycleOwner
            if (!isCameraInitializing) {
                viewModelScope.launch { initializeCameraEngineAndBindIfPending() }
            }
            return
        }
        pendingBindLifecycleOwner = null

        val selectedLens = state.capabilities.availableCameras.firstOrNull { it.key == state.selectedCameraKey }
            ?: resolveDefaultLens(state.capabilities.availableCameras, state.isFrontCamera, null)
        val effectiveIsFront = selectedLens?.isFront ?: state.isFrontCamera

        liveVisionAnalyzer.aiSettings = state.aiSettings
        liveVisionAnalyzer.cameraMode = state.cameraMode
        liveVisionAnalyzer.isFrontCamera = effectiveIsFront
        liveVisionAnalyzer.portraitBokehStrength = state.portraitBokehStrength
        liveVisionAnalyzer.focusPeakingEnabled = state.proSettings.focusPeakingEnabled
        liveVisionAnalyzer.zebraStripesEnabled = state.proSettings.zebraStripesEnabled
        liveVisionAnalyzer.captureFramesForSpecialMode = state.isSpecialCaptureActive

        cameraManager.bindCamera(
            lifecycleOwner = lifecycleOwner,
            mode = state.cameraMode,
            isFrontCamera = effectiveIsFront,
            selectedLens = selectedLens,
            aspectRatioMode = state.aspectRatio,
            flashMode = state.flashMode,
            proSettings = state.proSettings,
            analyzer = liveVisionAnalyzer,
            dualCamMode = state.dualCamMode,
            photoResolution = state.photoResolution,
            photoFps = state.photoFps,
            videoCodec = state.videoCodec,
            videoResolution = state.videoResolution,
            videoFps = state.videoFps,
            slowMoFps = state.slowMoFps,
            videoStabilizationEnabled = state.videoStabilizationEnabled,
            onCapabilitiesUpdated = { caps, pro ->
                val activeHsCfg = cameraManager.pendingHighSpeedConfig
                _uiState.update { current ->
                    val safeVideoRes = if (current.videoResolution in caps.supportedVideoResolutions) {
                        current.videoResolution
                    } else {
                        caps.supportedVideoResolutions.firstOrNull() ?: VideoResolution.FHD_1080
                    }
                    val safeVideoFps = if (current.videoFps in caps.supportedVideoFps) {
                        current.videoFps
                    } else {
                        caps.supportedVideoFps.firstOrNull { it == VideoFps.FPS_30 }
                            ?: caps.supportedVideoFps.firstOrNull()
                            ?: VideoFps.FPS_30
                    }
                    val safePhotoFps = if (current.photoFps == PhotoFps.FPS_60 && caps.maxVideoFps < 60) {
                        PhotoFps.AUTO
                    } else {
                        current.photoFps
                    }
                    val safeSlowMoFps = if (current.slowMoFps in caps.supportedSlowMoFps) {
                        current.slowMoFps
                    } else {
                        caps.supportedSlowMoFps.lastOrNull() ?: SlowMoFps.FPS_60
                    }
                    val hsLabel = if (activeHsCfg != null) {
                        val heightLabel = "${activeHsCfg.size.height}p"
                        if (activeHsCfg.isInterpolated) {
                            "$heightLabel • ${activeHsCfg.captureFps}→${activeHsCfg.targetSlowMoFps.fps}fps"
                        } else {
                            "$heightLabel • ${activeHsCfg.captureFps}fps HW"
                        }
                    } else ""
                    val syncedKey = current.selectedCameraKey
                        ?: resolveDefaultLens(caps.availableCameras, current.isFrontCamera, null)?.key
                    current.copy(
                        capabilities = caps,
                        selectedCameraKey = syncedKey,
                        proSettings = pro,
                        videoResolution = safeVideoRes,
                        videoFps = safeVideoFps,
                        photoFps = safePhotoFps,
                        slowMoFps = safeSlowMoFps,
                        isHighSpeedCamera2Active = activeHsCfg != null,
                        highSpeedInfoLabel = hsLabel
                    )
                }
            }
        )
    }

    private fun rebindIfActive() {
        lastLifecycleOwner?.let { bindCamera(it) }
    }

    fun unbindCamera() {
        cameraManager.unbind()
    }

    fun refreshRecentMedia() {
        viewModelScope.launch {
            val media = photoAiProcessor.queryRecentMedia(limit = 60, aiIndex = aiMediaIndex)
            _uiState.update { it.copy(recentMedia = media) }
        }
    }

    private fun handleLiveAiResult(overlay: LiveAiOverlayState) {
        val state = _uiState.value
        _uiState.update { it.copy(liveAi = overlay) }

        // Live Translation for OCR text blocks when enabled
        if (state.aiSettings.liveTranslateEnabled && overlay.textBlocks.isNotEmpty() && translateJob?.isActive != true) {
            val texts = overlay.textBlocks.map { it.text }
            val src = state.aiSettings.translateSourceLang.code
            val tgt = state.aiSettings.translateTargetLang.code
            translateJob = viewModelScope.launch {
                val map = liveTranslator.translateBatch(texts, src, tgt)
                if (map.isNotEmpty()) {
                    _uiState.update { cur ->
                        val updatedBlocks = cur.liveAi.textBlocks.map { b ->
                            b.copy(translatedText = map[b.text] ?: b.translatedText)
                        }
                        cur.copy(liveAi = cur.liveAi.copy(textBlocks = updatedBlocks))
                    }
                }
            }
        }

        // AI Auto-Framing smooth zoom tracking during Video mode
        if (state.cameraMode == CameraMode.VIDEO && state.aiSettings.autoFrameVideoEnabled) {
            val nowMs = SystemClock.elapsedRealtime()
            if (nowMs - lastAutoFrameAdjustMs > 600L) {
                val targetHeightRatio = overlay.faces.firstOrNull()?.boundingBox?.height()?.toFloat()
                    ?.div(overlay.imageHeight.coerceAtLeast(1))
                    ?: overlay.objects.firstOrNull()?.boundingBox?.height()?.toFloat()
                        ?.div(overlay.imageHeight.coerceAtLeast(1))
                if (targetHeightRatio != null) {
                    val curZoom = cameraManager.getCurrentZoom()
                    val desired = when {
                        targetHeightRatio < 0.20f -> (curZoom + 0.12f)
                        targetHeightRatio > 0.54f -> (curZoom - 0.12f)
                        else -> curZoom
                    }.coerceIn(state.capabilities.minZoom, minOf(state.capabilities.maxZoom, 4f))
                    if (abs(desired - curZoom) >= 0.05f) {
                        lastAutoFrameAdjustMs = nowMs
                        setZoomRatio(desired)
                    }
                }
            }
        }

        val shouldAutoTrigger = (overlay.smileTriggerReady || overlay.poseTriggerReady || overlay.motionTriggerReady) &&
            state.cameraMode != CameraMode.VIDEO &&
            state.cameraMode != CameraMode.DUAL_CAM &&
            state.cameraMode != CameraMode.SLOW_MOTION &&
            state.cameraMode != CameraMode.TIMELAPSE &&
            state.cameraMode != CameraMode.PANORAMA &&
            state.cameraMode != CameraMode.LONG_EXPOSURE &&
            state.cameraMode != CameraMode.STOP_MOTION &&
            !state.isCapturing &&
            !state.isSpecialCaptureActive &&
            state.countdownSecondsLeft == 0 &&
            state.selectedMediaForEditor == null &&
            !state.showGalleryScreen

        val now = System.currentTimeMillis()
        val cooldown = if (overlay.motionTriggerReady && !overlay.smileTriggerReady && !overlay.poseTriggerReady) 3000L else 4500L
        if (shouldAutoTrigger && now - lastAutoShutterMs > cooldown) {
            val poseCountdown = if (overlay.poseTriggerReady && !overlay.smileTriggerReady && !overlay.motionTriggerReady) {
                state.aiSettings.poseCountdownSec.coerceIn(0, 5)
            } else 0
            lastAutoShutterMs = now + poseCountdown * 1000L
            if (poseCountdown > 0) {
                showBanner("Palm Detected! Capturing in ${poseCountdown}s...")
                countdownJob?.cancel()
                countdownJob = viewModelScope.launch {
                    for (rem in poseCountdown downTo 1) {
                        _uiState.update { it.copy(countdownSecondsLeft = rem) }
                        delay(1000L)
                    }
                    _uiState.update { it.copy(countdownSecondsLeft = 0) }
                    dispatchPhotoCapture()
                }
            } else {
                val reason = when {
                    overlay.smileTriggerReady -> "Smile Shutter!"
                    overlay.poseTriggerReady -> "Pose Gesture Shutter!"
                    else -> "Motion Trap Triggered!"
                }
                showBanner(reason)
                capturePhotoNow()
            }
        }
    }

    private fun handleVoiceCommand(cmd: VoiceShutterController.VoiceCommand) {
        val state = _uiState.value
        if (state.selectedMediaForEditor != null || state.showGalleryScreen) return
        when (cmd) {
            VoiceShutterController.VoiceCommand.CAPTURE -> {
                if (state.cameraMode != CameraMode.VIDEO && !state.isCapturing) {
                    showBanner("Voice Shutter!")
                    onShutterPressed()
                }
            }
            VoiceShutterController.VoiceCommand.START_VIDEO -> {
                if ((state.cameraMode == CameraMode.VIDEO || state.cameraMode == CameraMode.SLOW_MOTION) && !state.isRecording) {
                    showBanner("Voice Record!")
                    onShutterPressed()
                }
            }
            VoiceShutterController.VoiceCommand.STOP -> {
                if (state.isRecording || state.isSpecialCaptureActive) {
                    showBanner("Voice Stop!")
                    onShutterPressed()
                }
            }
        }
    }

    fun selectMode(mode: CameraMode) {
        if (_uiState.value.isRecording || _uiState.value.isSpecialCaptureActive) return
        val showPro = mode == CameraMode.PRO
        if (mode != CameraMode.PORTRAIT) _portraitOverlayBitmap.value = null
        if (mode != CameraMode.PRO) _proAssistOverlayBitmap.value = null
        if (mode != CameraMode.STOP_MOTION) _stopMotionOnionBitmap.value = null
        _specialPreviewBitmap.value = null

        val updatedAi = if (mode == CameraMode.PORTRAIT) {
            _uiState.value.aiSettings.copy(faceMeshOverlayEnabled = false)
        } else {
            _uiState.value.aiSettings
        }

        _uiState.update {
            it.copy(
                cameraMode = mode,
                showProBar = showPro,
                aiSettings = updatedAi,
                specialCaptureFrames = 0,
                specialCaptureProgress = 0f,
                panoramaPanDirection = 0
            )
        }
        rebindIfActive()
    }

    fun setDualCamMode(dualMode: DualCamMode) {
        if (_uiState.value.isRecording || _uiState.value.isSpecialCaptureActive) return
        _uiState.update { it.copy(dualCamMode = dualMode) }
        rebindIfActive()
    }

    fun setPhotoFormat(format: PhotoFormat) {
        val state = _uiState.value
        if (format == PhotoFormat.HEIC && !state.capabilities.isHeicSupported) {
            showBanner("HEIC encoding not supported on this device")
            return
        }
        _uiState.update { it.copy(photoFormat = format) }
        showBanner("Photo format: ${format.label}")
    }

    fun togglePhotoFormat() {
        val next = if (_uiState.value.photoFormat == PhotoFormat.JPEG) PhotoFormat.HEIC else PhotoFormat.JPEG
        setPhotoFormat(next)
    }

    fun setVideoCodec(codec: VideoCodec) {
        val state = _uiState.value
        if (state.isRecording || state.isSpecialCaptureActive) return
        if (codec == VideoCodec.H265 && !state.capabilities.isH265Supported) {
            showBanner("H.265 / HEVC encoder unavailable on this device")
            return
        }
        _uiState.update { it.copy(videoCodec = codec) }
        showBanner("Video encoder: ${codec.label}")
        rebindIfActive()
    }

    fun setPhotoResolution(res: PhotoResolution) {
        if (_uiState.value.isCapturing || _uiState.value.isSpecialCaptureActive) return
        _uiState.update { it.copy(photoResolution = res) }
        showBanner("Photo resolution: ${res.label}")
        rebindIfActive()
    }

    fun cyclePhotoResolution() {
        val entries = PhotoResolution.entries
        val next = entries[(_uiState.value.photoResolution.ordinal + 1) % entries.size]
        setPhotoResolution(next)
    }

    fun setPhotoFps(fps: PhotoFps) {
        val state = _uiState.value
        if (state.isCapturing || state.isSpecialCaptureActive) return
        if (fps == PhotoFps.FPS_60 && state.capabilities.maxVideoFps < 60) {
            showBanner("60fps preview not supported on this lens")
            return
        }
        _uiState.update { it.copy(photoFps = fps) }
        showBanner("Photo live FPS: ${fps.label}")
        rebindIfActive()
    }

    fun setVideoResolution(res: VideoResolution) {
        val state = _uiState.value
        if (state.isRecording || state.isSpecialCaptureActive) return
        if (res !in state.capabilities.supportedVideoResolutions) {
            showBanner("${res.label} not supported on current lens")
            return
        }
        _uiState.update { it.copy(videoResolution = res) }
        showBanner("Video resolution: ${res.label}")
        rebindIfActive()
    }

    fun cycleVideoResolution() {
        val supported = _uiState.value.capabilities.supportedVideoResolutions.ifEmpty {
            listOf(VideoResolution.FHD_1080, VideoResolution.HD_720)
        }
        val idx = supported.indexOf(_uiState.value.videoResolution)
        val next = supported[(idx + 1) % supported.size]
        setVideoResolution(next)
    }

    fun setVideoFps(fps: VideoFps) {
        val state = _uiState.value
        if (state.isRecording || state.isSpecialCaptureActive) return
        if (fps !in state.capabilities.supportedVideoFps) {
            showBanner("${fps.label} not supported on current lens")
            return
        }
        _uiState.update { it.copy(videoFps = fps) }
        showBanner("Video frame rate: ${fps.label}")
        rebindIfActive()
    }

    fun cycleVideoFps() {
        val supported = _uiState.value.capabilities.supportedVideoFps.ifEmpty { listOf(VideoFps.FPS_30) }
        val idx = supported.indexOf(_uiState.value.videoFps)
        val next = supported[(idx + 1) % supported.size]
        setVideoFps(next)
    }

    fun toggleVideoStabilization() {
        if (_uiState.value.isRecording) return
        val next = !_uiState.value.videoStabilizationEnabled
        _uiState.update { it.copy(videoStabilizationEnabled = next) }
        showBanner("Video Stabilization ${if (next) "ON" else "OFF"}")
        rebindIfActive()
    }

    fun cycleIntervalometer() {
        if (_uiState.value.intervalometerRunning) stopIntervalometer()
        val entries = IntervalometerOption.entries
        val next = entries[(_uiState.value.intervalometer.ordinal + 1) % entries.size]
        _uiState.update { it.copy(intervalometer = next) }
        showBanner(if (next == IntervalometerOption.OFF) "Intervalometer Off" else "Intervalometer: Every ${next.label}")
    }

    fun stopIntervalometer() {
        intervalometerJob?.cancel()
        intervalometerJob = null
        _uiState.update { it.copy(intervalometerRunning = false, intervalometerShotCount = 0) }
    }

    fun toggleSaveCleanAndStyled() {
        val next = !_uiState.value.aiSettings.saveCleanAndStyled
        _uiState.update { it.copy(aiSettings = it.aiSettings.copy(saveCleanAndStyled = next)) }
        showBanner(if (next) "Dual Save ON: Clean + Styled Filter Copy" else "Dual Save OFF (Filter Applied Only)")
    }

    fun cycleMicGainDb() {
        val steps = listOf(0f, 6f, 12f, -6f)
        val cur = _uiState.value.micGainDb
        val nextIdx = (steps.indexOfFirst { kotlin.math.abs(it - cur) < 0.5f } + 1) % steps.size
        val next = steps[nextIdx]
        _uiState.update { it.copy(micGainDb = next) }
        val lbl = if (next == 0f) "0 dB" else "${if (next > 0f) "+" else ""}${next.toInt()} dB"
        showBanner("Mic Gain: $lbl")
    }

    fun toggleWindCut() {
        val next = !_uiState.value.aiSettings.windCutEnabled
        _uiState.update { it.copy(aiSettings = it.aiSettings.copy(windCutEnabled = next)) }
        showBanner("Wind-Cut Filter ${if (next) "ON" else "OFF"}")
    }

    fun toggleAeAfLock() {
        val next = !_uiState.value.aeAfLocked
        if (!next) {
            focusHideJob?.cancel()
            cameraManager.unlockFocusAndMetering()
            val defaultEv = FocusExposureMath.defaultEvIndex(_uiState.value.proSettings.exposureCompRange)
            if (_uiState.value.proSettings.exposureCompIndex != defaultEv) {
                _uiState.update { it.copy(proSettings = it.proSettings.copy(exposureCompIndex = defaultEv)) }
                cameraManager.setExposureCompensation(defaultEv)
            }
        } else {
            cameraManager.setAeAfLock(true)
        }
        _uiState.update { cur ->
            val updatedFocus = if (!next) null else cur.focusIndicator?.copy(isLocked = true)
            cur.copy(aeAfLocked = next, focusIndicator = updatedFocus)
        }
        showBanner(if (next) "AE / AF Locked" else "AE / AF Unlocked")
    }

    fun cycleAudioInputSource() {
        val entries = AudioInputSource.entries
        val next = entries[(_uiState.value.audioInputSource.ordinal + 1) % entries.size]
        _uiState.update { it.copy(audioInputSource = next) }
        val status = cameraManager.applyAudioInputRoute(next)
        showBanner(status)
    }

    fun toggleTeleprompter() {
        _uiState.update {
            it.copy(
                teleprompterEnabled = !it.teleprompterEnabled,
                teleprompterPlaying = false
            )
        }
    }

    fun toggleTeleprompterPlay() {
        _uiState.update { it.copy(teleprompterPlaying = !it.teleprompterPlaying) }
    }

    fun setTeleprompterText(text: String) {
        _uiState.update { it.copy(teleprompterText = text) }
    }

    fun adjustTeleprompterSpeed(delta: Float) {
        _uiState.update {
            it.copy(teleprompterSpeed = (it.teleprompterSpeed + delta).coerceIn(0.4f, 2.8f))
        }
    }

    fun saveLookRecipe(
        name: String,
        filterPreset: FilterPreset,
        autoEnhance: Boolean,
        tune: ColorTuneSettings,
        bokehStrength: Float
    ) {
        val cleanName = name.trim().ifBlank { "hkmtech Look" }
        val recipe = SavedLookRecipe(
            id = "look_${System.currentTimeMillis()}",
            name = cleanName,
            filterPreset = filterPreset,
            autoEnhance = autoEnhance,
            tune = tune,
            bokehStrength = bokehStrength
        )
        val updated = lookRecipeStore.saveRecipe(recipe)
        _uiState.update { it.copy(lookRecipes = updated) }
        showBanner("Saved Look Recipe: $cleanName")
    }

    fun deleteLookRecipe(id: String) {
        val updated = lookRecipeStore.deleteRecipe(id)
        _uiState.update { it.copy(lookRecipes = updated) }
    }

    fun refreshStorageEstimate() {
        _uiState.update { it.copy(availableStorageLabel = CreatorProEngine.queryAvailableStorageSummary()) }
    }

    fun captureBurstPhotos() {
        val state = _uiState.value
        val allowBurst = state.cameraMode == CameraMode.AI_AUTO ||
            state.cameraMode == CameraMode.PHOTO ||
            state.cameraMode == CameraMode.PRO
        if (!allowBurst || state.isCapturing || state.isBurstCapturing || state.isRecording) return

        _uiState.update { it.copy(isBurstCapturing = true, burstCount = 0) }
        showBanner("Capturing 6-frame rapid burst...")

        viewModelScope.launch {
            val frames = mutableListOf<Bitmap>()
            for (i in 1..6) {
                val bmp = captureSingleMemoryBitmap(state.isFrontCamera)
                if (bmp != null) {
                    frames.add(bmp)
                    _uiState.update { it.copy(burstCount = frames.size) }
                }
                delay(70L)
            }
            if (frames.isNotEmpty()) {
                val scored = ComputationalPhotoEngine.scoreTopShotBurst(frames)
                _topShotCandidates.value = scored
                val best = scored.first()
                val graded = maybeApplyProColor(best.bitmap, state.proColorProfile)
                val uri = photoAiProcessor.saveBitmapToGallery(
                    graded,
                    isPng = false,
                    asHeic = state.photoFormat == PhotoFormat.HEIC,
                    fileNamePrefix = "hkmtech_BURST"
                )
                if (uri != null) {
                    val item = buildCapturedItemAndMaybeCaption(uri, state.aiSettings.autoCaptionOnCapture)
                    _uiState.update { cur ->
                        cur.copy(
                            isBurstCapturing = false,
                            burstCount = 0,
                            recentMedia = listOf(item) + cur.recentMedia,
                            showTopShotPicker = scored.size > 1,
                            availableStorageLabel = CreatorProEngine.queryAvailableStorageSummary()
                        )
                    }
                    showBanner("Burst (${frames.size}f) saved! Pick best frame")
                    return@launch
                }
            }
            _uiState.update { it.copy(isBurstCapturing = false, burstCount = 0) }
            showBanner("Burst capture failed")
        }
    }

    private fun resolveDefaultLens(
        cameras: List<AvailableCameraLens>,
        wantFront: Boolean,
        preferredKey: String?
    ): AvailableCameraLens? {
        if (cameras.isEmpty()) return null
        if (preferredKey != null) {
            cameras.firstOrNull { it.key == preferredKey }?.let { return it }
        }
        val pool = cameras.filter { it.isFront == wantFront }.ifEmpty { cameras }
        return if (!wantFront) {
            pool.firstOrNull { it.shortLabel == "1x" && !it.isLogicalMultiCam }
                ?: pool.firstOrNull { !it.isLogicalMultiCam && it.physicalCameraId == null }
                ?: pool.firstOrNull()
        } else {
            pool.firstOrNull { it.physicalCameraId == null } ?: pool.firstOrNull()
        }
    }

    fun selectCameraLens(lens: AvailableCameraLens) {
        val state = _uiState.value
        val allowRecordingSwitch = state.isRecording &&
            state.cameraMode == CameraMode.DUAL_CAM &&
            state.dualCamMode == DualCamMode.DUAL_VIDEO
        if (state.isRecording && !allowRecordingSwitch) {
            showBanner("Stop recording to switch camera")
            return
        }
        if (state.isSpecialCaptureActive) {
            showBanner("Finish active capture first")
            return
        }
        if (lens.isFront) {
            lastFrontCameraKey = lens.key
        } else {
            lastBackCameraKey = lens.key
        }
        if (state.cameraMode == CameraMode.DUAL_CAM && lens.isFront != state.isFrontCamera) {
            liveVisionAnalyzer.requestSingleFrame { bmp ->
                _dualReactionPreviewBitmap.value = bmp
            }
        }
        _uiState.update {
            it.copy(
                selectedCameraKey = lens.key,
                isFrontCamera = lens.isFront,
                photoResolution = if (lens.isUltraHighRes) PhotoResolution.MAX else it.photoResolution,
                showCameraPickerSheet = false
            )
        }
        showBanner("${lens.displayTitle} • ${lens.detailSubtitle}")
        rebindIfActive()
    }

    fun setCameraPickerSheetOpen(open: Boolean) {
        _uiState.update { it.copy(showCameraPickerSheet = open) }
    }

    fun toggleCamera() {
        val state = _uiState.value
        val allowRecordingFlip = state.isRecording &&
            state.cameraMode == CameraMode.DUAL_CAM &&
            state.dualCamMode == DualCamMode.DUAL_VIDEO
        if ((state.isRecording && !allowRecordingFlip) || state.isSpecialCaptureActive) return

        val cams = state.capabilities.availableCameras
        val curKey = state.selectedCameraKey
        if (curKey != null) {
            if (state.isFrontCamera) lastFrontCameraKey = curKey else lastBackCameraKey = curKey
        }
        val targetFront = !state.isFrontCamera
        val preferred = if (targetFront) lastFrontCameraKey else lastBackCameraKey
        val nextLens = resolveDefaultLens(cams, targetFront, preferred)

        if (state.cameraMode == CameraMode.DUAL_CAM) {
            liveVisionAnalyzer.requestSingleFrame { bmp ->
                _dualReactionPreviewBitmap.value = bmp
            }
        }
        _uiState.update {
            it.copy(
                isFrontCamera = nextLens?.isFront ?: targetFront,
                selectedCameraKey = nextLens?.key ?: curKey
            )
        }
        if (nextLens != null) {
            showBanner("${nextLens.displayTitle} • ${nextLens.detailSubtitle}")
        }
        rebindIfActive()
    }

    fun cycleAspectRatio() {
        if (_uiState.value.isRecording || _uiState.value.isSpecialCaptureActive) return
        val values = AspectRatioMode.entries
        val next = values[(_uiState.value.aspectRatio.ordinal + 1) % values.size]
        _uiState.update { it.copy(aspectRatio = next) }
        rebindIfActive()
    }

    fun cycleFlashMode() {
        val state = _uiState.value
        val values = FlashMode.entries
        val next = values[(state.flashMode.ordinal + 1) % values.size]
        _uiState.update { it.copy(flashMode = next) }
        cameraManager.setFlashMode(next)
        if (state.isFrontCamera) {
            val suffix = when {
                next == FlashMode.OFF -> ""
                state.capabilities.hasFlash -> " (Front LED)"
                next == FlashMode.TORCH -> " (Screen Ring-Light)"
                else -> " (Screen Flash)"
            }
            showBanner("Flash: ${next.label}$suffix")
        } else {
            showBanner("Flash: ${next.label}")
        }
    }

    fun cycleGridMode() {
        val values = GridMode.entries
        val next = values[(_uiState.value.gridMode.ordinal + 1) % values.size]
        _uiState.update { it.copy(gridMode = next) }
    }

    fun cycleTimer() {
        val values = TimerOption.entries
        val next = values[(_uiState.value.timerOption.ordinal + 1) % values.size]
        _uiState.update { it.copy(timerOption = next) }
        showBanner("Timer: ${next.label}")
    }

    fun selectFilter(filter: FilterPreset) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun setProColorProfile(profile: ProColorProfile) {
        _uiState.update { it.copy(proColorProfile = profile) }
        showBanner(
            if (profile == ProColorProfile.STANDARD) "Colour: Standard"
            else "Pro Colour: ${profile.label} — ${profile.description}"
        )
    }

    fun cycleProColorProfile() {
        val entries = ProColorProfile.entries
        val next = entries[(_uiState.value.proColorProfile.ordinal + 1) % entries.size]
        setProColorProfile(next)
    }

    private fun maybeApplyProColor(
        bitmap: Bitmap,
        profile: ProColorProfile = _uiState.value.proColorProfile
    ): Bitmap = if (profile == ProColorProfile.STANDARD) {
        bitmap
    } else {
        ShaderAndLutEngine.applyProColorInPlace(bitmap, profile)
    }

    fun importCustomCubeLut(uri: Uri, fileName: String) {
        viewModelScope.launch {
            val lut = ShaderAndLutEngine.parseCubeLut(getApplication(), uri, fileName)
            if (lut != null) {
                customCubeLut = lut
                _uiState.update {
                    it.copy(
                        activeFilter = FilterPreset.CUSTOM_LUT,
                        customLutName = lut.name
                    )
                }
                showBanner("Loaded LUT: ${lut.name} (${lut.size}³)")
            } else {
                showBanner("Invalid .cube LUT file")
            }
        }
    }

    fun setPortraitBokehStrength(strength: Float) {
        val clamped = strength.coerceIn(0.15f, 1f)
        liveVisionAnalyzer.portraitBokehStrength = clamped
        _uiState.update { it.copy(portraitBokehStrength = clamped) }
    }

    fun setTimelapseInterval(interval: TimelapseInterval) {
        if (_uiState.value.isSpecialCaptureActive) return
        val fps = _uiState.value.videoFps.fps.coerceIn(24, 60)
        val equivSpeed = TimelapseMath.clampSpeedX(((interval.intervalMs * fps) / 1000.0).roundToInt())
        _uiState.update { it.copy(timelapseInterval = interval, timelapseSpeedX = equivSpeed) }
    }

    fun setTimelapseSpeedX(speedX: Int) {
        if (_uiState.value.isSpecialCaptureActive) return
        _uiState.update { it.copy(timelapseSpeedX = TimelapseMath.clampSpeedX(speedX)) }
    }

    fun setTimelapseDurationMinutes(minutes: Int) {
        if (_uiState.value.isSpecialCaptureActive) return
        _uiState.update { it.copy(timelapseDurationMinutes = TimelapseMath.clampDurationMinutes(minutes)) }
    }

    fun setSlowMotionSpeed(speed: SlowMotionSpeed) {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(slowMotionSpeed = speed) }
    }

    fun setSlowMoFps(fps: SlowMoFps) {
        val state = _uiState.value
        if (state.isRecording || state.isCapturing) return
        if (fps !in state.capabilities.supportedSlowMoFps) {
            showBanner("${fps.label} not supported on current lens")
            return
        }
        _uiState.update { it.copy(slowMoFps = fps) }
        showBanner("Slow-Mo Frame Rate: ${fps.label} (${fps.multiplierLabel})")
        rebindIfActive()
    }

    fun getHighSpeedConfig() = cameraManager.pendingHighSpeedConfig

    fun attachHighSpeedPreviewSurface(surface: Surface) {
        cameraManager.attachHighSpeedPreviewSurface(
            surface = surface,
            onReady = {},
            onError = { err ->
                showBanner(err)
                _uiState.update {
                    it.copy(
                        isHighSpeedCamera2Active = false,
                        highSpeedInfoLabel = "",
                        slowMoFps = SlowMoFps.FPS_60
                    )
                }
                rebindIfActive()
            }
        )
    }

    fun releaseHighSpeedPreviewSurface() {
        cameraManager.releaseHighSpeedSession()
    }

    fun setLongExposureOutput(output: LongExposureOutput) {
        if (_uiState.value.isSpecialCaptureActive) return
        _uiState.update { it.copy(longExposureOutput = output) }
    }

    fun setLongExposureStyle(style: LongExposureStyle) {
        if (_uiState.value.isSpecialCaptureActive) return
        _uiState.update { it.copy(longExposureStyle = style) }
    }

    fun setLongExposureDuration(duration: LongExposureDuration) {
        if (_uiState.value.isSpecialCaptureActive) return
        _uiState.update { it.copy(longExposureDuration = duration) }
    }

    fun setStopMotionFps(fps: Int) {
        _uiState.update { it.copy(stopMotionFps = fps) }
    }

    fun undoStopMotionFrame() {
        if (stopMotionFrames.isNotEmpty()) {
            stopMotionFrames.removeAt(stopMotionFrames.lastIndex)
            _stopMotionOnionBitmap.value = stopMotionFrames.lastOrNull()
            _uiState.update { it.copy(stopMotionFrameCount = stopMotionFrames.size) }
        }
    }

    fun clearStopMotionFrames() {
        stopMotionFrames.clear()
        _stopMotionOnionBitmap.value = null
        _uiState.update { it.copy(stopMotionFrameCount = 0) }
    }

    fun exportStopMotionVideo() {
        if (stopMotionFrames.size < 2) {
            showBanner("Capture at least 2 Stop-Motion frames")
            return
        }
        val frames = stopMotionFrames.toList()
        val fps = _uiState.value.stopMotionFps
        _uiState.update { it.copy(isCapturing = true) }
        viewModelScope.launch {
            val savedUri = withContext(Dispatchers.Default) {
                val outFile = File(getApplication<Application>().cacheDir, "stopmo_${System.currentTimeMillis()}.mp4")
                val enc = BitmapVideoEncoder(
                    outFile,
                    frames.first().width,
                    frames.first().height,
                    fps = fps,
                    mimeType = _uiState.value.videoCodec.mimeType
                )
                val ok = runCatching {
                    enc.start()
                    frames.forEach { enc.encodeBitmap(it) }
                    enc.finish()
                }.getOrDefault(false)
                val uri = if (ok) VideoMediaStoreUtils.saveMp4ToGallery(getApplication(), outFile, "hkmtech_STOPMO") else null
                outFile.delete()
                uri
            }
            if (savedUri != null) {
                clearStopMotionFrames()
                val item = CapturedMediaItem(uri = savedUri, isVideo = true)
                _uiState.update { cur ->
                    cur.copy(isCapturing = false, recentMedia = listOf(item) + cur.recentMedia)
                }
                showBanner("Stop-Motion (${frames.size}f @ ${fps}fps) saved!")
            } else {
                _uiState.update { it.copy(isCapturing = false) }
                showBanner("Failed to export Stop-Motion video")
            }
        }
    }

    fun setZoomRatio(ratio: Float) {
        val actual = cameraManager.setZoomRatio(ratio)
        _uiState.update { it.copy(capabilities = it.capabilities.copy(currentZoom = actual)) }
    }

    fun zoomByFactor(zoomChange: Float) {
        val cur = cameraManager.getCurrentZoom()
        setZoomRatio(cur * zoomChange)
    }

    fun tapToFocus(
        uiX: Float,
        uiY: Float,
        surfaceX: Float,
        surfaceY: Float,
        surfaceW: Float,
        surfaceH: Float
    ) {
        if (surfaceW > 0f && surfaceH > 0f) {
            lastFocusNormX = (surfaceX / surfaceW).coerceIn(0.1f, 0.9f)
            lastFocusNormY = (surfaceY / surfaceH).coerceIn(0.1f, 0.9f)
        }
        if (_uiState.value.aeAfLocked) {
            cameraManager.setAeAfLock(false)
        }
        val defaultEvIndex = FocusExposureMath.defaultEvIndex(_uiState.value.proSettings.exposureCompRange)
        val prevPro = _uiState.value.proSettings
        if (prevPro.exposureCompIndex != defaultEvIndex) {
            cameraManager.setExposureCompensation(defaultEvIndex)
        }
        cameraManager.tapToFocus(surfaceX, surfaceY, surfaceW, surfaceH)
        val ts = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                aeAfLocked = false,
                proSettings = if (it.proSettings.exposureCompIndex != defaultEvIndex) {
                    it.proSettings.copy(exposureCompIndex = defaultEvIndex)
                } else {
                    it.proSettings
                },
                focusIndicator = FocusIndicatorState(
                    xPx = uiX,
                    yPx = uiY,
                    timestampMs = ts,
                    isLocked = false,
                    showBrightnessSlider = true
                )
            )
        }
        scheduleFocusOverlayHide(ts, delayMs = 2600L)
    }

    fun lockFocusAndExposureAt(
        uiX: Float,
        uiY: Float,
        surfaceX: Float,
        surfaceY: Float,
        surfaceW: Float,
        surfaceH: Float
    ) {
        if (surfaceW > 0f && surfaceH > 0f) {
            lastFocusNormX = (surfaceX / surfaceW).coerceIn(0.1f, 0.9f)
            lastFocusNormY = (surfaceY / surfaceH).coerceIn(0.1f, 0.9f)
        }
        cameraManager.setAeAfLock(false)
        cameraManager.lockFocusAt(surfaceX, surfaceY, surfaceW, surfaceH)
        val ts = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                aeAfLocked = true,
                focusIndicator = FocusIndicatorState(
                    xPx = uiX,
                    yPx = uiY,
                    timestampMs = ts,
                    isLocked = true,
                    showBrightnessSlider = true
                )
            )
        }
        showBanner("Focus Locked • Slide ☀️ for Brightness")
        scheduleFocusOverlayHide(ts, delayMs = 5500L)
    }

    fun notifyBrightnessSliderInteraction() {
        val current = _uiState.value.focusIndicator ?: return
        val newTs = System.currentTimeMillis()
        _uiState.update {
            it.copy(focusIndicator = current.copy(timestampMs = newTs, showBrightnessSlider = true))
        }
        val delayMs = if (current.isLocked) 5500L else 2800L
        scheduleFocusOverlayHide(newTs, delayMs)
    }

    private fun scheduleFocusOverlayHide(ts: Long, delayMs: Long) {
        focusHideJob?.cancel()
        focusHideJob = viewModelScope.launch {
            delay(delayMs)
            _uiState.update { current ->
                val curFocus = current.focusIndicator
                if (curFocus?.timestampMs == ts) {
                    if (curFocus.isLocked) {
                        current.copy(focusIndicator = curFocus.copy(showBrightnessSlider = false))
                    } else {
                        current.copy(focusIndicator = null)
                    }
                } else current
            }
        }
    }

    // --- Pro Controls ---

    fun toggleProBar() {
        _uiState.update { it.copy(showProBar = !it.showProBar) }
    }

    fun setExposureComp(index: Int) {
        val prev = _uiState.value.proSettings
        val updated = prev.copy(
            exposureCompIndex = index,
            manualIso = null,
            shutterSpeedNs = null
        )
        _uiState.update { it.copy(proSettings = updated) }
        if (prev.manualIso != null || prev.shutterSpeedNs != null) {
            cameraManager.applyProControls(updated)
        }
        cameraManager.setExposureCompensation(index)
    }

    fun setManualIso(iso: Int?) {
        val updated = _uiState.value.proSettings.copy(manualIso = iso)
        _uiState.update { it.copy(proSettings = updated) }
        cameraManager.applyProControls(updated)
    }

    fun setShutterSpeed(ns: Long?) {
        val updated = _uiState.value.proSettings.copy(shutterSpeedNs = ns)
        _uiState.update { it.copy(proSettings = updated) }
        cameraManager.applyProControls(updated)
    }

    fun setManualFocus(distance: Float?) {
        if (distance != null && cameraManager.minFocusDistance <= 0f) {
            showBanner("Fixed-focus lens: manual focus unavailable")
            return
        }
        val clamped = distance?.coerceIn(0f, cameraManager.minFocusDistance)
        val updated = _uiState.value.proSettings.copy(focusDistance = clamped)
        _uiState.update { it.copy(proSettings = updated) }
        cameraManager.applyProControls(updated)
    }

    fun setWhiteBalance(preset: WhiteBalancePreset) {
        val updated = _uiState.value.proSettings.copy(whiteBalance = preset)
        _uiState.update { it.copy(proSettings = updated) }
        cameraManager.applyProControls(updated)
    }

    fun toggleUltraHdr() {
        val updated = _uiState.value.proSettings.copy(ultraHdrEnabled = !_uiState.value.proSettings.ultraHdrEnabled)
        _uiState.update { it.copy(proSettings = updated) }
        rebindIfActive()
    }

    fun toggleFocusPeaking() {
        val next = !_uiState.value.proSettings.focusPeakingEnabled
        liveVisionAnalyzer.focusPeakingEnabled = next
        _uiState.update { it.copy(proSettings = it.proSettings.copy(focusPeakingEnabled = next)) }
        if (!next && !_uiState.value.proSettings.zebraStripesEnabled) {
            _proAssistOverlayBitmap.value = null
        }
    }

    fun toggleZebraStripes() {
        val next = !_uiState.value.proSettings.zebraStripesEnabled
        liveVisionAnalyzer.zebraStripesEnabled = next
        _uiState.update { it.copy(proSettings = it.proSettings.copy(zebraStripesEnabled = next)) }
        if (!next && !_uiState.value.proSettings.focusPeakingEnabled) {
            _proAssistOverlayBitmap.value = null
        }
    }

    fun toggleRawDng() {
        val updated = _uiState.value.proSettings.copy(rawDngEnabled = !_uiState.value.proSettings.rawDngEnabled)
        _uiState.update { it.copy(proSettings = updated) }
        rebindIfActive()
    }

    fun toggleAebBracketing() {
        val updated = _uiState.value.proSettings.copy(aebBracketingEnabled = !_uiState.value.proSettings.aebBracketingEnabled)
        _uiState.update { it.copy(proSettings = updated) }
    }

    // --- AI Lab Settings ---

    fun toggleAiLabSheet(show: Boolean) {
        _uiState.update { it.copy(showAiLabSheet = show) }
    }

    fun updateAiSettings(transform: (AiSettings) -> AiSettings) {
        val prevVoice = _uiState.value.aiSettings.voiceShutterEnabled
        val updated = transform(_uiState.value.aiSettings)
        liveVisionAnalyzer.aiSettings = updated
        _uiState.update { it.copy(aiSettings = updated) }
        if (updated.voiceShutterEnabled != prevVoice) {
            if (updated.voiceShutterEnabled && !_uiState.value.hasAudioPermission) {
                showBanner("Microphone permission required for Voice Shutter")
            } else {
                voiceShutterController.setEnabled(updated.voiceShutterEnabled)
            }
        }
    }

    fun setTranslateTargetLang(lang: TranslateTargetLang) {
        updateAiSettings { it.copy(translateTargetLang = lang) }
    }

    fun toggleDynamicColor() {
        _uiState.update { it.copy(isDynamicColorEnabled = !it.isDynamicColorEnabled) }
    }

    fun downloadGeminiNano() {
        viewModelScope.launch {
            val res = genAiEngine.downloadModel { progressState ->
                _uiState.update { it.copy(genAiCapability = progressState) }
            }
            _uiState.update { it.copy(genAiCapability = res) }
        }
    }

    // --- Shutter & Capture Dispatch ---

    fun onShutterPressed() {
        val state = _uiState.value
        when (state.cameraMode) {
            CameraMode.VIDEO -> {
                if (state.isRecording) cameraManager.stopVideoRecording()
                else startVideoRecording()
                return
            }
            CameraMode.DUAL_CAM -> {
                if (state.dualCamMode == DualCamMode.DUAL_VIDEO) {
                    if (state.isRecording) cameraManager.stopVideoRecording()
                    else startVideoRecording(persistent = !state.capabilities.isDualConcurrentSupported)
                } else {
                    captureDualPipPhoto()
                }
                return
            }
            CameraMode.SLOW_MOTION -> {
                if (state.isRecording) {
                    if (state.isHighSpeedCamera2Active) stopHighSpeedSlowMoRecording()
                    else cameraManager.stopVideoRecording()
                } else {
                    startSlowMotionRecording()
                }
                return
            }
            CameraMode.PANORAMA -> {
                if (state.isSpecialCaptureActive) finishPanoramaCapture()
                else startPanoramaCapture()
                return
            }
            CameraMode.TIMELAPSE -> {
                if (state.isSpecialCaptureActive) finishTimelapseCapture()
                else startTimelapseCapture()
                return
            }
            CameraMode.LONG_EXPOSURE -> {
                if (state.isSpecialCaptureActive) finishLongExposureCapture()
                else startLongExposureCapture()
                return
            }
            CameraMode.STOP_MOTION -> {
                snapStopMotionFrame()
                return
            }
            else -> Unit
        }

        if (state.intervalometerRunning) {
            stopIntervalometer()
            showBanner("Intervalometer Stopped (${state.intervalometerShotCount} shots)")
            return
        }

        if (state.intervalometer != IntervalometerOption.OFF) {
            _uiState.update { it.copy(intervalometerRunning = true, intervalometerShotCount = 0) }
            intervalometerJob?.cancel()
            intervalometerJob = viewModelScope.launch {
                while (_uiState.value.intervalometerRunning) {
                    if (!_uiState.value.isCapturing) {
                        _uiState.update { it.copy(intervalometerShotCount = it.intervalometerShotCount + 1) }
                        dispatchPhotoCapture()
                    }
                    delay(_uiState.value.intervalometer.seconds * 1000L)
                }
            }
            return
        }

        if (state.countdownSecondsLeft > 0) {
            countdownJob?.cancel()
            _uiState.update { it.copy(countdownSecondsLeft = 0) }
            return
        }

        if (state.isCapturing) return

        val delaySec = state.timerOption.seconds
        if (delaySec > 0) {
            countdownJob = viewModelScope.launch {
                for (rem in delaySec downTo 1) {
                    _uiState.update { it.copy(countdownSecondsLeft = rem) }
                    delay(1000L)
                }
                _uiState.update { it.copy(countdownSecondsLeft = 0) }
                dispatchPhotoCapture()
            }
        } else {
            dispatchPhotoCapture()
        }
    }

    private fun dispatchPhotoCapture() {
        val state = _uiState.value
        val useScreenFlash = FlashPolicy.shouldUseScreenFlash(
            isFrontCamera = state.isFrontCamera,
            hasHardwareFlash = state.capabilities.hasFlash,
            flashMode = state.flashMode,
            avgLuma = state.liveAi.averageLuma
        )
        if (useScreenFlash) {
            viewModelScope.launch {
                _uiState.update { it.copy(isCapturing = true, isScreenFlashActive = true) }
                // Allow display brightness to hit 100% white before locking AF/AE on lit face
                delay(280L)
                cameraManager.triggerCenterFocusForFlash(timeoutMs = 950L)
                runModeSpecificPhotoCapture(_uiState.value)
            }
        } else {
            runModeSpecificPhotoCapture(state)
        }
    }

    private fun runModeSpecificPhotoCapture(state: CameraUiState) {
        val activeLens = state.capabilities.availableCameras.firstOrNull { it.key == state.selectedCameraKey }
        when {
            activeLens?.isUltraHighRes == true -> capture50MpUltraResPhoto(activeLens)
            state.focusStackEnabled && (state.cameraMode == CameraMode.PRO || state.cameraMode == CameraMode.AI_AUTO) ->
                captureFocusStackPhoto()
            state.cameraMode == CameraMode.PRO && state.proSettings.aebBracketingEnabled -> captureAebHdrPhoto()
            state.cameraMode == CameraMode.NIGHT && state.aiSettings.astroStackEnabled -> captureAstroStackPhoto()
            state.aiSettings.topShotEnabled -> captureTopShotPhoto()
            else -> capturePhotoNow()
        }
    }

    private fun capture50MpUltraResPhoto(lens: AvailableCameraLens) {
        val state = _uiState.value
        _uiState.update { it.copy(isCapturing = true, shutterFlashPulse = true) }
        showBanner("Capturing 50MP Ultra-Res (6144x8192)...")

        viewModelScope.launch {
            delay(100)
            _uiState.update { it.copy(shutterFlashPulse = false) }

            // 1. Try native hardware Camera2 8192x6144 capture first (unbound temporarily)
            if (!halNative50MpBlocked) {
                cameraManager.unbind()
                delay(120L)
                val wantFlash = state.flashMode == FlashMode.ON
                when (val nativeRes = highResCapturer.captureNative50MpJpeg(lens.cameraId, enableFlash = wantFlash)) {
                    is Camera2HighResCapturer.HighResResult.Captured -> {
                        if (state.proColorProfile != ProColorProfile.STANDARD) {
                            photoAiProcessor.applyProColorToSavedUri(nativeRes.uri, state.proColorProfile)
                        }
                        rebindIfActive()
                        _uiState.update { it.copy(isScreenFlashActive = false) }
                        val proTag = if (state.proColorProfile != ProColorProfile.STANDARD) {
                            " • ${state.proColorProfile.label}"
                        } else ""
                        emitFastCapturedItem(
                            uri = nativeRes.uri,
                            autoCaption = state.aiSettings.autoCaptionOnCapture,
                            bannerMessage = "Saved Native 50MP (${nativeRes.width}×${nativeRes.height})$proTag!",
                            postEnhanceBeforeIndex = false
                        )
                        return@launch
                    }
                    Camera2HighResCapturer.HighResResult.HalBlockedFallback -> {
                        halNative50MpBlocked = true
                        rebindIfActive()
                        delay(450L)
                    }
                }
            }

            // 2. Clean 2-frame aligned Super-Res 2x Merge into true 6144x8192 / 8192x6144 (50.3MP)
            val frames = mutableListOf<Bitmap>()
            repeat(2) { idx ->
                val bmp = captureSingleMemoryBitmap(state.isFrontCamera)
                if (bmp != null) frames.add(bmp)
                if (idx == 0) delay(90L)
            }
            _uiState.update { it.copy(isScreenFlashActive = false) }

            val merged50Mp = ComputationalPhotoEngine.mergeAndUpscale50MpSuperRes(frames)?.let {
                maybeApplyProColor(it, state.proColorProfile)
            }
            val outW = merged50Mp?.width ?: 0
            val outH = merged50Mp?.height ?: 0
            val uri = if (merged50Mp != null) {
                photoAiProcessor.saveBitmapToGallery(
                    merged50Mp,
                    isPng = false,
                    asHeic = false,
                    fileNamePrefix = "hkmtech_50MP",
                    jpegQuality = 96
                ).also { merged50Mp.recycle() }
            } else null

            if (uri != null) {
                val proTag = if (state.proColorProfile != ProColorProfile.STANDARD) {
                    " • ${state.proColorProfile.label}"
                } else ""
                emitFastCapturedItem(
                    uri = uri,
                    autoCaption = state.aiSettings.autoCaptionOnCapture,
                    bannerMessage = "Saved 50MP (${outW}×${outH})$proTag!",
                    postEnhanceBeforeIndex = false
                )
            } else {
                _uiState.update { it.copy(isCapturing = false) }
                showBanner("50MP capture failed")
            }
        }
    }

    private fun capturePhotoNow() {
        val state = _uiState.value
        val screenFlashOn = state.isScreenFlashActive
        _uiState.update { it.copy(isCapturing = true, shutterFlashPulse = !screenFlashOn) }

        if (!screenFlashOn) {
            viewModelScope.launch {
                delay(140)
                _uiState.update { it.copy(shutterFlashPulse = false) }
            }
        }

        val saveRaw = state.cameraMode == CameraMode.PRO &&
            state.proSettings.rawDngEnabled &&
            state.proSettings.rawDngSupported

        val wantHeic = state.photoFormat == PhotoFormat.HEIC && !saveRaw
        if (wantHeic) {
            val tempFile = File(getApplication<Application>().cacheDir, "heic_src_${System.currentTimeMillis()}.jpg")
            cameraManager.capturePhotoToTempFile(
                tempFile = tempFile,
                isFrontCamera = state.isFrontCamera,
                onCaptured = {
                    _uiState.update { it.copy(isScreenFlashActive = false) }
                    viewModelScope.launch {
                        val (savedUri, encodedAsHeic) = photoAiProcessor.convertTempCaptureToGallery(
                            tempFile = tempFile,
                            asHeic = true,
                            applyPortraitBokeh = state.cameraMode == CameraMode.PORTRAIT,
                            bokehStrength = state.portraitBokehStrength,
                            focusX = lastFocusNormX,
                            focusY = lastFocusNormY,
                            filterPreset = state.activeFilter,
                            customLut = customCubeLut,
                            watermarkStyle = state.aiSettings.watermarkStyle,
                            watermarkTagline = state.aiSettings.watermarkTagline,
                            enhanceDetails = state.aiSettings.detailEnhancementEnabled,
                            proColorProfile = state.proColorProfile
                        )
                        tempFile.delete()
                        if (savedUri != null) {
                            emitFastCapturedItem(
                                uri = savedUri,
                                autoCaption = state.aiSettings.autoCaptionOnCapture,
                                bannerMessage = when {
                                    state.cameraMode == CameraMode.PORTRAIT && encodedAsHeic -> "Portrait HEIC saved!"
                                    encodedAsHeic && state.proColorProfile != ProColorProfile.STANDARD ->
                                        "Saved HEIC (${state.proColorProfile.label})!"
                                    encodedAsHeic -> "Saved HEIC to Pictures/hkmtech"
                                    else -> "HEIC fallback: saved JPG"
                                }
                            )
                        } else {
                            _uiState.update { it.copy(isCapturing = false) }
                            showBanner("Failed to save HEIC photo")
                        }
                    }
                },
                onError = { msg ->
                    tempFile.delete()
                    _uiState.update { it.copy(isCapturing = false, isScreenFlashActive = false) }
                    showBanner(msg)
                }
            )
            return
        }

        cameraManager.capturePhoto(
            isFrontCamera = state.isFrontCamera,
            saveRawDng = saveRaw,
            onSaved = { uri ->
                val isPortrait = state.cameraMode == CameraMode.PORTRAIT
                val filter = state.activeFilter
                val proColor = state.proColorProfile
                val watermark = state.aiSettings.watermarkStyle
                val enhanceDetails = state.aiSettings.detailEnhancementEnabled
                val hasHeavyUserFx = isPortrait ||
                    filter != FilterPreset.NONE ||
                    proColor != ProColorProfile.STANDARD ||
                    watermark != WatermarkStyle.OFF

                if (!hasHeavyUserFx) {
                    _uiState.update { it.copy(isScreenFlashActive = false, isCapturing = false) }
                    emitFastCapturedItem(
                        uri = uri,
                        autoCaption = state.aiSettings.autoCaptionOnCapture,
                        bannerMessage = if (saveRaw) "Saved RAW (.dng) + Crisp JPEG!"
                        else if (enhanceDetails) "Saved & Enhanced Details!"
                        else "Saved to Pictures/hkmtech",
                        postEnhanceBeforeIndex = enhanceDetails
                    )
                } else {
                    _uiState.update { it.copy(isScreenFlashActive = false) }
                    viewModelScope.launch {
                        val extraStyledUri = photoAiProcessor.processSavedPhotoSinglePass(
                            uri = uri,
                            applyPortraitBokeh = isPortrait,
                            bokehStrength = state.portraitBokehStrength,
                            focusX = lastFocusNormX,
                            focusY = lastFocusNormY,
                            filterPreset = filter,
                            customLut = customCubeLut,
                            keepOriginalCleanCopy = state.aiSettings.saveCleanAndStyled,
                            watermarkStyle = watermark,
                            watermarkTagline = state.aiSettings.watermarkTagline,
                            enhanceDetails = enhanceDetails,
                            proColorProfile = proColor
                        )
                        emitFastCapturedItem(
                            uri = uri,
                            extraUri = extraStyledUri,
                            autoCaption = state.aiSettings.autoCaptionOnCapture,
                            bannerMessage = when {
                                saveRaw -> "Saved RAW (.dng) + JPEG!"
                                isPortrait -> "Portrait Bokeh saved!"
                                proColor != ProColorProfile.STANDARD -> "Saved with ${proColor.label}!"
                                else -> "Saved to Pictures/hkmtech"
                            }
                        )
                    }
                }
            },
            onError = { msg ->
                _uiState.update { it.copy(isCapturing = false, isScreenFlashActive = false) }
                showBanner(msg)
            }
        )
    }

    // --- AEB 3-Frame HDR ---

    private fun captureAebHdrPhoto() {
        val state = _uiState.value
        val range = state.proSettings.exposureCompRange
        val origEv = state.proSettings.exposureCompIndex
        val lowEv = (range.first + (range.last - range.first) / 4).coerceAtMost(0)
        val highEv = (range.last - (range.last - range.first) / 4).coerceAtLeast(0)
        val evSteps = listOf(lowEv, origEv, highEv)

        _uiState.update { it.copy(isCapturing = true, shutterFlashPulse = true) }
        showBanner("Capturing 3-Frame AEB HDR...")

        viewModelScope.launch {
            delay(120)
            _uiState.update { it.copy(shutterFlashPulse = false) }
            val frames = mutableListOf<Bitmap>()
            for (ev in evSteps) {
                cameraManager.setExposureCompensation(ev)
                delay(240L)
                val bmp = captureSingleMemoryBitmap(state.isFrontCamera)
                if (bmp != null) frames.add(bmp)
            }
            cameraManager.setExposureCompensation(origEv)
            _uiState.update { it.copy(isScreenFlashActive = false) }

            val merged = ComputationalPhotoEngine.mergeHdrExposureBrackets(frames)?.let {
                maybeApplyProColor(it, state.proColorProfile)
            }
            val uri = if (merged != null) {
                photoAiProcessor.saveBitmapToGallery(
                    merged,
                    isPng = false,
                    asHeic = state.photoFormat == PhotoFormat.HEIC,
                    fileNamePrefix = "hkmtech_HDR"
                )
            } else null

            if (uri != null) {
                emitFastCapturedItem(
                    uri = uri,
                    autoCaption = state.aiSettings.autoCaptionOnCapture,
                    bannerMessage = "3-Frame AEB HDR merged & saved!"
                )
            } else {
                _uiState.update { it.copy(isCapturing = false) }
                showBanner("AEB HDR capture failed")
            }
        }
    }

    // --- Macro Focus Stacking ---

    fun toggleFocusStack() {
        val next = !_uiState.value.focusStackEnabled
        _uiState.update { it.copy(focusStackEnabled = next) }
        showBanner(
            if (next) "Focus Stack ON: captures 4 focal planes & blends deep DoF"
            else "Focus Stack OFF"
        )
    }

    private fun captureFocusStackPhoto() {
        val state = _uiState.value
        val maxD = cameraManager.minFocusDistance.coerceAtLeast(2.0f)
        val origPro = state.proSettings
        val steps = listOf(maxD * 0.92f, maxD * 0.56f, maxD * 0.25f, maxD * 0.04f)

        _uiState.update { it.copy(isCapturing = true, shutterFlashPulse = true) }
        showBanner("Focus Stacking 4 focal planes...")

        viewModelScope.launch {
            delay(110)
            _uiState.update { it.copy(shutterFlashPulse = false) }
            val frames = mutableListOf<Bitmap>()
            for (dist in steps) {
                cameraManager.applyProControls(origPro.copy(focusDistance = dist))
                delay(240L)
                val bmp = captureSingleMemoryBitmap(state.isFrontCamera)
                if (bmp != null) frames.add(bmp)
            }
            cameraManager.applyProControls(origPro)
            _uiState.update { it.copy(isScreenFlashActive = false) }

            val merged = ComputationalPhotoEngine.mergeFocusStack(frames)?.let {
                maybeApplyProColor(it, state.proColorProfile)
            }
            val uri = if (merged != null) {
                photoAiProcessor.saveBitmapToGallery(
                    merged,
                    isPng = false,
                    asHeic = state.photoFormat == PhotoFormat.HEIC,
                    fileNamePrefix = "hkmtech_FSTACK"
                )
            } else null

            if (uri != null) {
                emitFastCapturedItem(
                    uri = uri,
                    autoCaption = state.aiSettings.autoCaptionOnCapture,
                    bannerMessage = "Macro Focus Stack (${frames.size}f) saved!"
                )
            } else {
                _uiState.update { it.copy(isCapturing = false) }
                showBanner("Focus Stack capture failed")
            }
        }
    }

    // --- Night Astro Stack ---

    private fun captureAstroStackPhoto() {
        val state = _uiState.value
        _uiState.update { it.copy(isCapturing = true) }
        showBanner("Stacking 6 Astro Night frames...")

        viewModelScope.launch {
            val frames = mutableListOf<Bitmap>()
            repeat(6) {
                val bmp = captureSingleMemoryBitmap(state.isFrontCamera)
                if (bmp != null) frames.add(bmp)
                delay(140L)
            }
            _uiState.update { it.copy(isScreenFlashActive = false) }
            val stacked = ComputationalPhotoEngine.stackAstroNightFrames(frames)?.let {
                maybeApplyProColor(it, state.proColorProfile)
            }
            val uri = if (stacked != null) {
                photoAiProcessor.saveBitmapToGallery(
                    stacked,
                    isPng = false,
                    asHeic = state.photoFormat == PhotoFormat.HEIC,
                    fileNamePrefix = "hkmtech_ASTRO"
                )
            } else null

            if (uri != null) {
                emitFastCapturedItem(
                    uri = uri,
                    autoCaption = state.aiSettings.autoCaptionOnCapture,
                    bannerMessage = "Astro Night Stack (${frames.size}f) saved!"
                )
            } else {
                _uiState.update { it.copy(isCapturing = false) }
                showBanner("Astro Stack failed")
            }
        }
    }

    // --- Top Shot Blink-Free Burst ---

    private fun captureTopShotPhoto() {
        val state = _uiState.value
        _uiState.update { it.copy(isCapturing = true, shutterFlashPulse = true) }
        showBanner("Scoring Top Shot burst...")

        viewModelScope.launch {
            delay(110)
            _uiState.update { it.copy(shutterFlashPulse = false) }
            val candidates = liveVisionAnalyzer.snapshotTopShotFrames().toMutableList()
            val primary = captureSingleMemoryBitmap(state.isFrontCamera)
            _uiState.update { it.copy(isScreenFlashActive = false) }
            if (primary != null) candidates.add(primary)

            val scored = ComputationalPhotoEngine.scoreTopShotBurst(candidates)
            val best = scored.firstOrNull()
            if (best != null) {
                _topShotCandidates.value = scored
                val graded = ShaderAndLutEngine.applyProColorToBitmap(best.bitmap, state.proColorProfile)
                val uri = photoAiProcessor.saveBitmapToGallery(
                    graded,
                    isPng = false,
                    asHeic = state.photoFormat == PhotoFormat.HEIC,
                    fileNamePrefix = "hkmtech_TOPSHOT"
                )
                if (uri != null) {
                    val item = buildCapturedItemAndMaybeCaption(uri, state.aiSettings.autoCaptionOnCapture)
                    _uiState.update { cur ->
                        cur.copy(
                            isCapturing = false,
                            recentMedia = listOf(item) + cur.recentMedia,
                            showTopShotPicker = scored.size > 1
                        )
                    }
                    showBanner("Top Shot: ${best.summary}")
                    return@launch
                }
            }
            _uiState.update { it.copy(isCapturing = false) }
            showBanner("Top Shot failed")
        }
    }

    fun selectTopShotCandidate(candidate: TopShotCandidate) {
        viewModelScope.launch {
            val graded = ShaderAndLutEngine.applyProColorToBitmap(candidate.bitmap, _uiState.value.proColorProfile)
            val uri = photoAiProcessor.saveBitmapToGallery(
                graded,
                isPng = false,
                asHeic = _uiState.value.photoFormat == PhotoFormat.HEIC,
                fileNamePrefix = "hkmtech_PICK"
            )
            if (uri != null) {
                val item = buildCapturedItemAndMaybeCaption(uri, _uiState.value.aiSettings.autoCaptionOnCapture)
                _uiState.update { cur ->
                    cur.copy(
                        recentMedia = listOf(item) + cur.recentMedia,
                        showTopShotPicker = false
                    )
                }
                showBanner("Saved selected Top Shot frame")
            } else {
                _uiState.update { it.copy(showTopShotPicker = false) }
            }
        }
    }

    fun dismissTopShotPicker() {
        _uiState.update { it.copy(showTopShotPicker = false) }
    }

    private suspend fun captureSingleMemoryBitmap(isFront: Boolean): Bitmap? =
        suspendCancellableCoroutine { cont ->
            cameraManager.captureBitmapInMemory(
                isFrontCamera = isFront,
                onCaptured = { bmp -> if (cont.isActive) cont.resume(bmp) },
                onError = { if (cont.isActive) cont.resume(null) }
            )
        }

    // --- Stop Motion ---

    private fun snapStopMotionFrame() {
        _uiState.update { it.copy(shutterFlashPulse = true) }
        viewModelScope.launch {
            delay(100)
            _uiState.update { it.copy(shutterFlashPulse = false) }
        }
        liveVisionAnalyzer.requestSingleFrame { bmp ->
            stopMotionFrames.add(bmp)
            _stopMotionOnionBitmap.value = bmp
            _uiState.update { it.copy(stopMotionFrameCount = stopMotionFrames.size) }
        }
    }

    // --- Panorama ---

    private fun startPanoramaCapture() {
        synchronized(panoramaFrames) {
            panoramaFrames.clear()
        }
        horizonSensor.resetPanYaw()
        lastPanoramaYawDeg = 0f
        lastPanoramaCaptureMs = 0L
        specialFinishing = false
        specialCaptureStartMs = SystemClock.elapsedRealtime()
        _specialPreviewBitmap.value = null
        liveVisionAnalyzer.captureFramesForSpecialMode = true
        _uiState.update {
            it.copy(
                isSpecialCaptureActive = true,
                specialCaptureFrames = 0,
                specialCaptureProgress = 0f,
                panoramaTargetHintDeg = 0f,
                panoramaPanDirection = 0
            )
        }
        showBanner("Pan slowly left or right • Tap shutter to stitch")
    }

    private fun finishPanoramaCapture() {
        if (specialFinishing) return
        specialFinishing = true
        liveVisionAnalyzer.captureFramesForSpecialMode = false
        _uiState.update { it.copy(isSpecialCaptureActive = false, isCapturing = true) }

        val framesCopy = synchronized(panoramaFrames) {
            panoramaFrames.toList().also { panoramaFrames.clear() }
        }

        viewModelScope.launch {
            showBanner("Stitching ${framesCopy.size} panorama frames...")
            val stitched = PanoramaStitcher.stitchHorizontal(framesCopy)?.let {
                maybeApplyProColor(it, _uiState.value.proColorProfile)
            }
            val uri = if (stitched != null) {
                photoAiProcessor.saveBitmapToGallery(
                    stitched,
                    isPng = false,
                    asHeic = _uiState.value.photoFormat == PhotoFormat.HEIC,
                    fileNamePrefix = "hkmtech_PANO",
                    jpegQuality = 98
                )
            } else null

            _specialPreviewBitmap.value = null
            if (uri != null) {
                val item = CapturedMediaItem(
                    uri = uri,
                    isVideo = false,
                    aiCaption = "Wide Panorama (${framesCopy.size} frames)",
                    aiTags = listOf("Panorama", "Wide")
                )
                aiMediaIndex.saveMetadata(uri, item.aiCaption, item.aiTags, null)
                _uiState.update { cur ->
                    cur.copy(
                        isCapturing = false,
                        specialCaptureFrames = 0,
                        specialCaptureProgress = 0f,
                        panoramaPanDirection = 0,
                        recentMedia = listOf(item) + cur.recentMedia
                    )
                }
                showBanner("Panorama saved to Pictures/hkmtech")
            } else {
                _uiState.update {
                    it.copy(
                        isCapturing = false,
                        specialCaptureFrames = 0,
                        specialCaptureProgress = 0f,
                        panoramaPanDirection = 0
                    )
                }
                showBanner("Panorama stitch failed — pan steadier")
            }
            specialFinishing = false
        }
    }

    // --- Time-Lapse ---

    private fun startTimelapseCapture() {
        val state = _uiState.value
        val outFile = File(getApplication<Application>().cacheDir, "tl_${System.currentTimeMillis()}.mp4")
        videoEncoderFile = outFile
        videoEncoder = null
        lastTimelapseFrameMs = 0L
        specialFinishing = false
        specialCaptureStartMs = SystemClock.elapsedRealtime()
        liveVisionAnalyzer.captureFramesForSpecialMode = true

        val durMin = TimelapseMath.clampDurationMinutes(state.timelapseDurationMinutes)
        val maxSec = durMin * 60
        _uiState.update {
            it.copy(
                isSpecialCaptureActive = true,
                specialCaptureFrames = 0,
                specialCaptureProgress = 0f,
                recordingElapsedSec = 0L
            )
        }
        startSpecialElapsedTimer(maxSec = maxSec) {
            finishTimelapseCapture()
        }
        val durLabel = if (durMin == 0) "∞" else "${durMin}m"
        showBanner("Time-Lapse started (${state.timelapseSpeedX}x • $durLabel)")
    }

    private fun finishTimelapseCapture() {
        if (specialFinishing) return
        specialFinishing = true
        specialTimerJob?.cancel()
        liveVisionAnalyzer.captureFramesForSpecialMode = false
        _uiState.update { it.copy(isSpecialCaptureActive = false, isCapturing = true) }

        specialExecutor.execute {
            val ok = videoEncoder?.finish() ?: false
            videoEncoder = null
            val file = videoEncoderFile
            videoEncoderFile = null

            viewModelScope.launch {
                val uri = if (ok && file != null) {
                    VideoMediaStoreUtils.saveMp4ToGallery(getApplication(), file, "hkmtech_TL")
                } else null
                file?.delete()

                if (uri != null) {
                    val item = CapturedMediaItem(uri = uri, isVideo = true, aiTags = listOf("Time-Lapse"))
                    aiMediaIndex.saveMetadata(uri, "Time-Lapse Video", item.aiTags, null)
                    _uiState.update { cur ->
                        cur.copy(isCapturing = false, recentMedia = listOf(item) + cur.recentMedia)
                    }
                    showBanner("Time-Lapse saved to Movies/hkmtech")
                } else {
                    _uiState.update { it.copy(isCapturing = false) }
                    showBanner("Time-Lapse needs at least 2 frames")
                }
                specialFinishing = false
            }
        }
    }

    // --- Long Exposure (Photo & Video) ---

    private fun startLongExposureCapture() {
        val state = _uiState.value
        longExposureAccumulator = null
        latestLongExposureBitmap = null
        videoEncoder = null
        videoEncoderFile = if (state.longExposureOutput == LongExposureOutput.VIDEO) {
            File(getApplication<Application>().cacheDir, "le_vid_${System.currentTimeMillis()}.mp4")
        } else null

        specialFinishing = false
        specialCaptureStartMs = SystemClock.elapsedRealtime()
        liveVisionAnalyzer.captureFramesForSpecialMode = true

        _uiState.update {
            it.copy(
                isSpecialCaptureActive = true,
                specialCaptureFrames = 0,
                specialCaptureProgress = 0f,
                recordingElapsedSec = 0L
            )
        }

        val maxDurSec = if (state.longExposureOutput == LongExposureOutput.PHOTO) {
            state.longExposureDuration.seconds
        } else 0
        startSpecialElapsedTimer(maxSec = maxDurSec) {
            finishLongExposureCapture()
        }
    }

    private fun finishLongExposureCapture() {
        if (specialFinishing) return
        specialFinishing = true
        specialTimerJob?.cancel()
        liveVisionAnalyzer.captureFramesForSpecialMode = false
        val isVideo = _uiState.value.longExposureOutput == LongExposureOutput.VIDEO
        _uiState.update { it.copy(isSpecialCaptureActive = false, isCapturing = true) }

        specialExecutor.execute {
            if (isVideo) {
                val ok = videoEncoder?.finish() ?: false
                videoEncoder = null
                val file = videoEncoderFile
                videoEncoderFile = null
                longExposureAccumulator = null
                latestLongExposureBitmap = null
                _specialPreviewBitmap.value = null

                viewModelScope.launch {
                    val uri = if (ok && file != null) {
                        VideoMediaStoreUtils.saveMp4ToGallery(getApplication(), file, "hkmtech_LEVID")
                    } else null
                    file?.delete()

                    if (uri != null) {
                        val item = CapturedMediaItem(uri = uri, isVideo = true, aiTags = listOf("Long Exposure", "Video"))
                        aiMediaIndex.saveMetadata(uri, "Long Exposure Trail Video", item.aiTags, null)
                        _uiState.update { cur ->
                            cur.copy(isCapturing = false, recentMedia = listOf(item) + cur.recentMedia)
                        }
                        showBanner("Long Exposure Video saved!")
                    } else {
                        _uiState.update { it.copy(isCapturing = false) }
                        showBanner("Long Exposure Video too short")
                    }
                    specialFinishing = false
                }
            } else {
                val finalBmp = latestLongExposureBitmap
                longExposureAccumulator = null
                latestLongExposureBitmap = null
                _specialPreviewBitmap.value = null

                viewModelScope.launch {
                    val graded = finalBmp?.let { maybeApplyProColor(it, _uiState.value.proColorProfile) }
                    val uri = if (graded != null) {
                        photoAiProcessor.saveBitmapToGallery(
                            graded,
                            isPng = false,
                            asHeic = _uiState.value.photoFormat == PhotoFormat.HEIC,
                            fileNamePrefix = "hkmtech_LONGEXP"
                        )
                    } else null

                    if (uri != null) {
                        emitFastCapturedItem(
                            uri = uri,
                            autoCaption = _uiState.value.aiSettings.autoCaptionOnCapture,
                            bannerMessage = "Long Exposure Photo saved!"
                        )
                    } else {
                        _uiState.update { it.copy(isCapturing = false) }
                        showBanner("Long Exposure failed")
                    }
                    specialFinishing = false
                }
            }
        }
    }

    private fun startSpecialElapsedTimer(maxSec: Int, onAutoComplete: (() -> Unit)? = null) {
        specialTimerJob?.cancel()
        specialTimerJob = viewModelScope.launch {
            while (_uiState.value.isSpecialCaptureActive) {
                val elapsedMs = SystemClock.elapsedRealtime() - specialCaptureStartMs
                val sec = elapsedMs / 1000L
                val prog = if (maxSec > 0) (elapsedMs.toFloat() / (maxSec * 1000f)).coerceIn(0f, 1f) else 0f
                _uiState.update { it.copy(recordingElapsedSec = sec, specialCaptureProgress = prog) }
                if (maxSec > 0 && elapsedMs >= maxSec * 1000L) {
                    onAutoComplete?.invoke()
                    break
                }
                delay(150L)
            }
        }
    }

    private fun handleSpecialCaptureFrame(frame: Bitmap) {
        val state = _uiState.value
        if (!state.isSpecialCaptureActive || specialFinishing) return

        when (state.cameraMode) {
            CameraMode.PANORAMA -> {
                val now = SystemClock.elapsedRealtime()
                val yaw = state.panoramaTargetHintDeg
                val yawDelta = abs(yaw - lastPanoramaYawDeg)
                val maxFrames = PANORAMA_MAX_FRAMES
                val framesSnapshot: List<Bitmap>? = synchronized(panoramaFrames) {
                    val shouldGrab = panoramaFrames.isEmpty() ||
                        (horizonSensor.hasGyroscope && yawDelta >= 5.5f) ||
                        (!horizonSensor.hasGyroscope && now - lastPanoramaCaptureMs >= 480L)

                    if (shouldGrab && panoramaFrames.size < maxFrames) {
                        lastPanoramaYawDeg = yaw
                        lastPanoramaCaptureMs = now
                        panoramaFrames.add(frame)
                        panoramaFrames.toList()
                    } else null
                }

                if (framesSnapshot != null) {
                    val count = framesSnapshot.size
                    if (count == 1 && _specialPreviewBitmap.value == null) {
                        _specialPreviewBitmap.value = frame
                    }
                    val inferredDir = when {
                        state.panoramaPanDirection != 0 -> state.panoramaPanDirection
                        abs(yaw) >= 5f -> if (yaw >= 0f) 1 else -1
                        else -> 0
                    }
                    _uiState.update {
                        it.copy(
                            specialCaptureFrames = count,
                            specialCaptureProgress = count / maxFrames.toFloat(),
                            panoramaPanDirection = inferredDir
                        )
                    }
                    specialExecutor.execute {
                        val liveStrip = PanoramaStitcher.buildLivePreviewStrip(framesSnapshot)
                        if (liveStrip != null && (_uiState.value.isSpecialCaptureActive || specialFinishing)) {
                            _specialPreviewBitmap.value = liveStrip.bitmap
                            val resolvedDir = if (liveStrip.isRightToLeft) -1 else inferredDir
                            if (resolvedDir != 0 && _uiState.value.panoramaPanDirection != resolvedDir) {
                                _uiState.update { cur -> cur.copy(panoramaPanDirection = resolvedDir) }
                            }
                        }
                    }
                    if (count >= maxFrames) {
                        viewModelScope.launch { finishPanoramaCapture() }
                    }
                }
            }

            CameraMode.TIMELAPSE -> {
                val now = SystemClock.elapsedRealtime()
                val intervalMs = TimelapseMath.intervalMsFor(state.timelapseSpeedX, state.videoFps.fps)
                if (now - lastTimelapseFrameMs >= intervalMs) {
                    lastTimelapseFrameMs = now
                    specialExecutor.execute {
                        if (!_uiState.value.isSpecialCaptureActive || specialFinishing) return@execute
                        val file = videoEncoderFile ?: return@execute
                        if (videoEncoder == null) {
                            val enc = BitmapVideoEncoder(
                                file,
                                frame.width,
                                frame.height,
                                fps = state.videoFps.fps.coerceIn(24, 60),
                                mimeType = state.videoCodec.mimeType
                            )
                            runCatching { enc.start() }.onSuccess { videoEncoder = enc }
                        }
                        videoEncoder?.encodeBitmap(frame)
                        _uiState.update { it.copy(specialCaptureFrames = it.specialCaptureFrames + 1) }
                    }
                }
            }

            CameraMode.LONG_EXPOSURE -> {
                specialExecutor.execute {
                    if (!_uiState.value.isSpecialCaptureActive || specialFinishing) return@execute
                    val isVideo = state.longExposureOutput == LongExposureOutput.VIDEO
                    val acc = longExposureAccumulator ?: LongExposureAccumulator(
                        width = frame.width,
                        height = frame.height,
                        style = state.longExposureStyle,
                        isVideoTrail = isVideo
                    ).also { longExposureAccumulator = it }

                    val blended = acc.addFrame(frame)
                    latestLongExposureBitmap = blended
                    _specialPreviewBitmap.value = blended

                    if (isVideo) {
                        val file = videoEncoderFile ?: return@execute
                        if (videoEncoder == null) {
                            val enc = BitmapVideoEncoder(
                                file,
                                blended.width,
                                blended.height,
                                fps = 24,
                                mimeType = state.videoCodec.mimeType
                            )
                            runCatching { enc.start() }.onSuccess { videoEncoder = enc }
                        }
                        videoEncoder?.encodeBitmap(blended)
                    }
                    _uiState.update { it.copy(specialCaptureFrames = acc.framesAccumulated) }
                }
            }

            else -> Unit
        }
    }

    // --- Video & Slow Motion ---

    private fun startSlowMotionRecording() {
        val state = _uiState.value
        val hsConfig = cameraManager.pendingHighSpeedConfig
        if (state.isHighSpeedCamera2Active && hsConfig != null) {
            val outFile = File(getApplication<Application>().cacheDir, "hs_slomo_${System.currentTimeMillis()}.mp4")
            highSpeedTempFile = outFile
            cameraManager.startHighSpeedSlowMoRecording(
                outFile = outFile,
                useHevc = state.videoCodec == VideoCodec.H265,
                deviceCardinalDeg = state.horizonState.cardinalDeg,
                onStarted = {
                    _uiState.update {
                        it.copy(isRecording = true, isRecordingPaused = false, recordingElapsedSec = 0L)
                    }
                },
                onDurationTick = { sec ->
                    _uiState.update { it.copy(recordingElapsedSec = sec) }
                },
                onError = { err ->
                    outFile.delete()
                    highSpeedTempFile = null
                    _uiState.update {
                        it.copy(isRecording = false, isRecordingPaused = false, recordingElapsedSec = 0L)
                    }
                    showBanner(err)
                }
            )
            return
        }

        val speed = state.slowMotionSpeed
        cameraManager.startSlowMotionRecording(
            onStarted = {
                _uiState.update {
                    it.copy(isRecording = true, isRecordingPaused = false, recordingElapsedSec = 0L)
                }
            },
            onDurationTick = { sec ->
                _uiState.update { it.copy(recordingElapsedSec = sec) }
            },
            onFinalized = { tempFile, err ->
                _uiState.update {
                    it.copy(isRecording = false, isRecordingPaused = false, recordingElapsedSec = 0L)
                }
                if (tempFile != null) {
                    viewModelScope.launch {
                        _uiState.update { it.copy(isCapturing = true) }
                        showBanner("Rendering ${speed.label} Slow-Mo video...")
                        val savedUri = VideoMediaStoreUtils.retimeMp4SlowMotion(
                            context = getApplication(),
                            inputUri = Uri.fromFile(tempFile),
                            slowFactor = speed.factor,
                            expectedCaptureFps = 60
                        )
                        tempFile.delete()
                        if (savedUri != null) {
                            val item = CapturedMediaItem(uri = savedUri, isVideo = true, aiTags = listOf("Slow Motion"))
                            aiMediaIndex.saveMetadata(savedUri, "Slow Motion Video (${speed.label})", item.aiTags, null)
                            _uiState.update { cur ->
                                cur.copy(isCapturing = false, recentMedia = listOf(item) + cur.recentMedia)
                            }
                            showBanner("${speed.label} Slow-Mo saved to Movies/hkmtech")
                        } else {
                            _uiState.update { it.copy(isCapturing = false) }
                            showBanner("Failed to process Slow-Mo clip")
                        }
                    }
                } else if (err != null) {
                    showBanner(err)
                }
            }
        )
    }

    private fun stopHighSpeedSlowMoRecording() {
        val cfg = cameraManager.pendingHighSpeedConfig
        val useHevc = _uiState.value.videoCodec == VideoCodec.H265
        cameraManager.stopHighSpeedSlowMoRecording { ok, err ->
            _uiState.update {
                it.copy(isRecording = false, isRecordingPaused = false, recordingElapsedSec = 0L)
            }
            val rawFile = highSpeedTempFile
            highSpeedTempFile = null
            if (!ok || rawFile == null || !rawFile.exists() || rawFile.length() == 0L) {
                rawFile?.delete()
                showBanner(err ?: "Slow-Mo clip was too short")
                return@stopHighSpeedSlowMoRecording
            }

            viewModelScope.launch {
                _uiState.update { it.copy(isCapturing = true) }
                val targetFps = cfg?.targetSlowMoFps ?: _uiState.value.slowMoFps
                val captureFps = cfg?.captureFps ?: 120
                val isInterp = cfg?.isInterpolated == true
                val recordedHint = cameraManager.getLastHighSpeedOrientationHint()

                val savedUri = if (isInterp && targetFps.fps > captureFps) {
                    showBanner("Synthesizing ${targetFps.label} Ultra Slow-Mo (${captureFps}→${targetFps.fps}fps)...")
                    VideoMediaStoreUtils.synthesizeUltraSlowMoMp4(
                        context = getApplication(),
                        inputFile = rawFile,
                        captureFps = captureFps,
                        targetEffectiveFps = targetFps.fps,
                        useHevc = useHevc,
                        fallbackRotationDeg = recordedHint
                    )
                } else {
                    showBanner("Finalizing ${targetFps.label} (${targetFps.multiplierLabel}) Slow-Mo...")
                    VideoMediaStoreUtils.retimeMp4SlowMotion(
                        context = getApplication(),
                        inputUri = Uri.fromFile(rawFile),
                        slowFactor = (captureFps / 30).coerceAtLeast(2),
                        expectedCaptureFps = captureFps,
                        fallbackRotationDeg = recordedHint
                    )
                }
                rawFile.delete()
                if (savedUri != null) {
                    val item = CapturedMediaItem(
                        uri = savedUri,
                        isVideo = true,
                        aiTags = listOf("Slow Motion", targetFps.label)
                    )
                    aiMediaIndex.saveMetadata(savedUri, "Slow Motion ${targetFps.label} (${targetFps.multiplierLabel})", item.aiTags, null)
                    _uiState.update { cur ->
                        cur.copy(isCapturing = false, recentMedia = listOf(item) + cur.recentMedia)
                    }
                    showBanner("${targetFps.label} Slow-Mo saved to Movies/hkmtech")
                } else {
                    _uiState.update { it.copy(isCapturing = false) }
                    showBanner("Failed to process ${targetFps.label} Slow-Mo")
                }
            }
        }
    }

    private fun captureDualPipPhoto() {
        val state = _uiState.value
        if (state.isCapturing) return
        val startFront = state.isFrontCamera
        val owner = lastLifecycleOwner
        _uiState.update { it.copy(isCapturing = true, shutterFlashPulse = true) }
        showBanner("Capturing Dual Front+Back Photo...")

        viewModelScope.launch {
            delay(100)
            _uiState.update { it.copy(shutterFlashPulse = false) }
            val primaryBmp = captureSingleMemoryBitmap(startFront)
            var secondaryBmp: Bitmap? = null
            if (primaryBmp != null && owner != null) {
                _dualReactionPreviewBitmap.value = primaryBmp
                cameraManager.bindCamera(
                    lifecycleOwner = owner,
                    mode = CameraMode.DUAL_CAM,
                    isFrontCamera = !startFront,
                    aspectRatioMode = state.aspectRatio,
                    flashMode = state.flashMode,
                    proSettings = state.proSettings,
                    analyzer = liveVisionAnalyzer,
                    dualCamMode = DualCamMode.DUAL_PHOTO,
                    onCapabilitiesUpdated = { _, _ -> }
                )
                delay(650L)
                secondaryBmp = captureSingleMemoryBitmap(!startFront)
                rebindIfActive()
            }

            val finalBmp = if (primaryBmp != null && secondaryBmp != null) {
                _dualReactionPreviewBitmap.value = secondaryBmp
                withContext(Dispatchers.Default) {
                    compositeDualPipBitmap(mainBmp = primaryBmp, pipBmp = secondaryBmp)
                }
            } else {
                primaryBmp
            }

            val gradedDual = finalBmp?.let { maybeApplyProColor(it, state.proColorProfile) }
            val uri = if (gradedDual != null) {
                photoAiProcessor.saveBitmapToGallery(
                    gradedDual,
                    isPng = false,
                    asHeic = state.photoFormat == PhotoFormat.HEIC,
                    fileNamePrefix = "hkmtech_DUAL"
                )
            } else null

            if (uri != null) {
                val item = CapturedMediaItem(
                    uri = uri,
                    isVideo = false,
                    aiCaption = "Dual Front + Back PiP Photo",
                    aiTags = listOf("Dual Cam", "PiP")
                )
                aiMediaIndex.saveMetadata(uri, item.aiCaption, item.aiTags, null)
                _uiState.update { cur ->
                    cur.copy(isCapturing = false, recentMedia = listOf(item) + cur.recentMedia)
                }
                showBanner("Dual Photo saved to Pictures/hkmtech!")
            } else {
                _uiState.update { it.copy(isCapturing = false) }
                showBanner("Dual Photo capture failed")
            }
        }
    }

    private fun compositeDualPipBitmap(mainBmp: Bitmap, pipBmp: Bitmap): Bitmap {
        val out = mainBmp.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val pipW = (out.width * 0.29f).coerceIn(140f, out.width * 0.42f)
        val pipH = pipW * (pipBmp.height.toFloat() / pipBmp.width.coerceAtLeast(1))
        val margin = (out.width * 0.04f).coerceAtLeast(18f)
        val rect = RectF(margin, margin, margin + pipW, margin + pipH)
        val cornerRadius = (pipW * 0.12f).coerceAtLeast(14f)

        val clipPath = Path().apply { addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawBitmap(pipBmp, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        canvas.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (out.width * 0.005f).coerceAtLeast(4f)
            color = Color.argb(235, 56, 189, 248)
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)
        return out
    }

    private fun startVideoRecording(persistent: Boolean = false) {
        val hasAudio = _uiState.value.hasAudioPermission
        cameraManager.startVideoRecording(
            enableAudio = hasAudio,
            persistent = persistent,
            onStarted = {
                _uiState.update {
                    it.copy(isRecording = true, isRecordingPaused = false, recordingElapsedSec = 0L, audioLevelNorm = 0f)
                }
            },
            onDurationTick = { sec ->
                _uiState.update { it.copy(recordingElapsedSec = sec) }
            },
            onAudioAmplitude = { level ->
                val cur = _uiState.value
                val gainMul = Math.pow(10.0, cur.micGainDb / 20.0).toFloat()
                val windFactor = if (cur.aiSettings.windCutEnabled) 0.82f else 1f
                val scaled = (level * gainMul * windFactor).coerceIn(0f, 1f)
                _uiState.update { it.copy(audioLevelNorm = scaled) }
            },
            onFinalized = { uri, err ->
                _uiState.update {
                    it.copy(isRecording = false, isRecordingPaused = false, recordingElapsedSec = 0L, audioLevelNorm = 0f)
                }
                if (uri != null) {
                    val item = CapturedMediaItem(
                        uri = uri,
                        isVideo = true,
                        timestampMs = System.currentTimeMillis(),
                        aiTags = listOf("Video")
                    )
                    _uiState.update { current ->
                        current.copy(recentMedia = listOf(item) + current.recentMedia)
                    }
                    showBanner("Video saved to Movies/hkmtech")
                    viewModelScope.launch(Dispatchers.IO) {
                        aiMediaIndex.saveMetadata(uri, "Recorded Video", item.aiTags, null)
                    }
                } else if (err != null) {
                    showBanner(err)
                }
            }
        )
    }

    fun togglePauseVideo() {
        val paused = _uiState.value.isRecordingPaused
        if (paused) cameraManager.resumeRecording() else cameraManager.pauseRecording()
        _uiState.update { it.copy(isRecordingPaused = !paused) }
    }

    // --- Gallery, Editor & Delete ---

    fun openGallery() {
        refreshRecentMedia()
        _uiState.update { it.copy(showGalleryScreen = true) }
    }

    fun closeGallery() {
        _uiState.update { it.copy(showGalleryScreen = false, gallerySearchQuery = "") }
    }

    fun setGallerySearchQuery(query: String) {
        _uiState.update { it.copy(gallerySearchQuery = query) }
    }

    private fun emitFastCapturedItem(
        uri: Uri,
        autoCaption: Boolean,
        bannerMessage: String,
        extraUri: Uri? = null,
        postEnhanceBeforeIndex: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val roll = _uiState.value.horizonRollDeg
        val quickPrimary = CapturedMediaItem(uri = uri, isVideo = false, timestampMs = now, rollDegAtCapture = roll)
        val quickExtra = extraUri?.takeIf { it != uri }?.let {
            CapturedMediaItem(uri = it, isVideo = false, timestampMs = now, rollDegAtCapture = roll)
        }
        _uiState.update { current ->
            val inserted = listOfNotNull(quickExtra, quickPrimary)
            val updatedList = inserted + current.recentMedia.filterNot { it.uri == uri || it.uri == extraUri }
            current.copy(isCapturing = false, recentMedia = updatedList)
        }
        showBanner(bannerMessage)

        viewModelScope.launch(Dispatchers.IO) {
            if (postEnhanceBeforeIndex) {
                photoAiProcessor.processSavedPhotoSinglePass(
                    uri = uri,
                    applyPortraitBokeh = false,
                    bokehStrength = 0f,
                    focusX = 0.5f,
                    focusY = 0.5f,
                    filterPreset = FilterPreset.NONE,
                    customLut = null,
                    keepOriginalCleanCopy = false,
                    watermarkStyle = WatermarkStyle.OFF,
                    watermarkTagline = "",
                    enhanceDetails = true
                )
            }
            val enriched = buildCapturedItemAndMaybeCaption(uri, autoCaption)
            val storageLabel = CreatorProEngine.queryAvailableStorageSummary()
            _uiState.update { cur ->
                val patched = cur.recentMedia.map { item -> if (item.uri == uri) enriched else item }
                cur.copy(recentMedia = patched, availableStorageLabel = storageLabel)
            }
        }
    }

    private suspend fun buildCapturedItemAndMaybeCaption(uri: Uri, autoCaption: Boolean): CapturedMediaItem {
        val exif = photoAiProcessor.readExifSummary(uri)
        var caption: String? = null
        var tags: List<String> = emptyList()
        var ocr: String? = null
        if (autoCaption) {
            val bmp = photoAiProcessor.loadBitmapFromUri(uri, maxDim = 960)
            if (bmp != null) {
                val (desc, extractedTags, _) = genAiEngine.describePhoto(bmp)
                val (_, extractedOcr) = photoAiProcessor.extractTagsAndOcr(bmp)
                caption = desc
                tags = extractedTags
                ocr = extractedOcr.takeIf { it.isNotBlank() }
                aiMediaIndex.saveMetadata(uri, caption, tags, ocr)
            }
        }
        return CapturedMediaItem(
            uri = uri,
            isVideo = false,
            timestampMs = System.currentTimeMillis(),
            aiCaption = caption,
            aiTags = tags,
            ocrText = ocr,
            exifSummary = exif,
            rollDegAtCapture = _uiState.value.horizonRollDeg
        )
    }

    fun openEditor(item: CapturedMediaItem) {
        _uiState.update { it.copy(selectedMediaForEditor = item, showGalleryScreen = false) }
    }

    fun closeEditor() {
        _uiState.update { it.copy(selectedMediaForEditor = null) }
    }

    fun requestDeleteMedia(
        item: CapturedMediaItem,
        onNeedsUserConfirmation: (IntentSender) -> Unit
    ) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val deletedDirectly = withContext(Dispatchers.IO) {
                try {
                    resolver.delete(item.uri, null, null) > 0
                } catch (sec: SecurityException) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val pi = MediaStore.createDeleteRequest(resolver, listOf(item.uri))
                        withContext(Dispatchers.Main) {
                            onNeedsUserConfirmation(pi.intentSender)
                        }
                        return@withContext null
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                        withContext(Dispatchers.Main) {
                            onNeedsUserConfirmation(sec.userAction.actionIntent.intentSender)
                        }
                        return@withContext null
                    }
                    false
                } catch (_: Exception) {
                    false
                }
            }

            if (deletedDirectly == true) {
                onMediaDeletedConfirmed(item)
            } else if (deletedDirectly == false) {
                showBanner("Unable to delete file")
            }
        }
    }

    fun onMediaDeletedConfirmed(deletedItem: CapturedMediaItem) {
        aiMediaIndex.removeMetadata(deletedItem.uri)
        _uiState.update { current ->
            val remaining = current.recentMedia.filterNot { it.uri == deletedItem.uri }
            val nextSelected = if (current.selectedMediaForEditor != null) remaining.firstOrNull() else null
            current.copy(
                recentMedia = remaining,
                selectedMediaForEditor = nextSelected
            )
        }
        showBanner("Deleted from device")
    }

    fun onDocumentScanned(pagesUris: List<Uri>, pdfUri: Uri?) {
        if (pagesUris.isNotEmpty()) {
            val newItems = pagesUris.map { uri ->
                aiMediaIndex.saveMetadata(uri, "AI Scanned Document", listOf("Document", "Scanned"), null)
                CapturedMediaItem(
                    uri = uri,
                    isVideo = false,
                    aiCaption = "AI Scanned Document",
                    aiTags = listOf("Document", "Scanned")
                )
            }
            _uiState.update { current ->
                current.copy(
                    recentMedia = newItems + current.recentMedia,
                    selectedMediaForEditor = newItems.first()
                )
            }
            showBanner("Scanned ${pagesUris.size} page(s)${if (pdfUri != null) " + PDF" else ""}")
        }
    }

    fun openFaceMorphStudio(initialFaceAUri: Uri? = null) {
        _uiState.update { current ->
            val resolvedA = initialFaceAUri ?: current.faceMorph.faceAUri
            val resolvedB = if (resolvedA != null && current.faceMorph.faceBUri == resolvedA) null else current.faceMorph.faceBUri
            current.copy(
                showAiLabSheet = false,
                faceMorph = current.faceMorph.copy(
                    isOpen = true,
                    faceAUri = resolvedA,
                    faceBUri = resolvedB,
                    errorMessage = null,
                    statusMessage = null,
                    resultVideoUri = null
                )
            )
        }
        prepareMorphIfReady()
    }

    fun closeFaceMorphStudio() {
        morphPrepareJob?.cancel()
        _uiState.update { it.copy(faceMorph = it.faceMorph.copy(isOpen = false)) }
    }

    fun setMorphFaceA(uri: Uri) {
        _uiState.update {
            it.copy(
                faceMorph = it.faceMorph.copy(
                    faceAUri = uri,
                    errorMessage = null,
                    statusMessage = null,
                    resultVideoUri = null
                )
            )
        }
        prepareMorphIfReady()
    }

    fun setMorphFaceB(uri: Uri) {
        _uiState.update {
            it.copy(
                faceMorph = it.faceMorph.copy(
                    faceBUri = uri,
                    errorMessage = null,
                    statusMessage = null,
                    resultVideoUri = null
                )
            )
        }
        prepareMorphIfReady()
    }

    fun swapMorphFaces() {
        val m = _uiState.value.faceMorph
        if (m.isRendering) return
        _uiState.update {
            it.copy(
                faceMorph = m.copy(
                    faceAUri = m.faceBUri,
                    faceBUri = m.faceAUri,
                    errorMessage = null,
                    statusMessage = null,
                    resultVideoUri = null
                )
            )
        }
        prepareMorphIfReady()
    }

    fun updateMorphOptions(
        durationSec: Int? = null,
        boomerang: Boolean? = null,
        alignFaces: Boolean? = null
    ) {
        val old = _uiState.value.faceMorph
        if (old.isRendering) return
        val needReprepare = alignFaces != null && alignFaces != old.alignFaces
        _uiState.update {
            it.copy(
                faceMorph = old.copy(
                    durationSec = durationSec ?: old.durationSec,
                    boomerang = boomerang ?: old.boomerang,
                    alignFaces = alignFaces ?: old.alignFaces,
                    resultVideoUri = null
                )
            )
        }
        if (needReprepare) prepareMorphIfReady()
    }

    fun updateMorphPreviewT(t: Float) {
        val clamped = t.coerceIn(0f, 1f)
        _uiState.update { it.copy(faceMorph = it.faceMorph.copy(previewT = clamped)) }
        val pair = cachedMorphPair ?: return
        viewModelScope.launch {
            _faceMorphPreviewBitmap.value = faceMorphEngine.renderPreviewBitmap(pair, clamped)
        }
    }

    private fun prepareMorphIfReady() {
        val m = _uiState.value.faceMorph
        val uriA = m.faceAUri
        val uriB = m.faceBUri
        if (uriA == null || uriB == null) {
            cachedMorphPair = null
            _faceMorphPreviewBitmap.value = null
            return
        }
        morphPrepareJob?.cancel()
        morphPrepareJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    faceMorph = it.faceMorph.copy(
                        isPreparing = true,
                        errorMessage = null,
                        statusMessage = "Aligning 468 facial landmarks..."
                    )
                )
            }
            when (val res = faceMorphEngine.prepareMorphPair(uriA, uriB, alignFaces = m.alignFaces)) {
                is FaceMorphEngine.PrepareResult.Ready -> {
                    cachedMorphPair = res.pair
                    val previewBmp = faceMorphEngine.renderPreviewBitmap(res.pair, _uiState.value.faceMorph.previewT)
                    _faceMorphPreviewBitmap.value = previewBmp
                    _uiState.update {
                        it.copy(
                            faceMorph = it.faceMorph.copy(
                                isPreparing = false,
                                statusMessage = "Faces aligned! Scrub slider or tap Create Video",
                                errorMessage = null
                            )
                        )
                    }
                }
                is FaceMorphEngine.PrepareResult.Error -> {
                    cachedMorphPair = null
                    _faceMorphPreviewBitmap.value = null
                    _uiState.update {
                        it.copy(
                            faceMorph = it.faceMorph.copy(
                                isPreparing = false,
                                statusMessage = null,
                                errorMessage = res.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun generateFaceMorphVideo() {
        val state = _uiState.value
        val m = state.faceMorph
        if (m.isRendering || m.isPreparing) return
        val uriA = m.faceAUri ?: return
        val uriB = m.faceBUri ?: return

        morphExportJob?.cancel()
        morphExportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    faceMorph = it.faceMorph.copy(
                        isRendering = true,
                        progress = 0f,
                        errorMessage = null,
                        resultVideoUri = null,
                        statusMessage = "Preparing facial mesh..."
                    )
                )
            }
            val pair = cachedMorphPair ?: when (
                val res = faceMorphEngine.prepareMorphPair(uriA, uriB, alignFaces = m.alignFaces)
            ) {
                is FaceMorphEngine.PrepareResult.Ready -> {
                    cachedMorphPair = res.pair
                    res.pair
                }
                is FaceMorphEngine.PrepareResult.Error -> {
                    _uiState.update {
                        it.copy(
                            faceMorph = it.faceMorph.copy(
                                isRendering = false,
                                errorMessage = res.message,
                                statusMessage = null
                            )
                        )
                    }
                    return@launch
                }
            }

            _uiState.update {
                it.copy(
                    faceMorph = it.faceMorph.copy(statusMessage = "Synthesizing smooth morph frames...")
                )
            }

            val savedUri = faceMorphEngine.exportMorphVideoMp4(
                pair = pair,
                durationSec = m.durationSec,
                fps = 30,
                boomerang = m.boomerang,
                videoCodec = state.videoCodec,
                onProgress = { p ->
                    _uiState.update { cur ->
                        cur.copy(
                            faceMorph = cur.faceMorph.copy(
                                progress = p,
                                statusMessage = "Encoding MP4... ${(p * 100).toInt()}%"
                            )
                        )
                    }
                }
            )

            if (savedUri != null) {
                val item = CapturedMediaItem(
                    uri = savedUri,
                    isVideo = true,
                    displayName = "hkmtech_MORPH_${System.currentTimeMillis()}.mp4",
                    aiCaption = "AI 468-pt Face Morph Video (${m.durationSec}s)",
                    aiTags = listOf("FaceMorph", "Video", "AI")
                )
                aiMediaIndex.saveMetadata(savedUri, item.aiCaption.orEmpty(), item.aiTags, null)
                _uiState.update { cur ->
                    val updatedList = listOf(item) + cur.recentMedia.filterNot { it.uri == savedUri }
                    cur.copy(
                        recentMedia = updatedList,
                        faceMorph = cur.faceMorph.copy(
                            isRendering = false,
                            progress = 1f,
                            resultVideoUri = savedUri,
                            statusMessage = "Saved Morph MP4 to Movies/hkmtech!"
                        )
                    )
                }
                showBanner("Face Morph video saved!")
            } else {
                _uiState.update {
                    it.copy(
                        faceMorph = it.faceMorph.copy(
                            isRendering = false,
                            errorMessage = "Video encoding failed — try 2s or H.264",
                            statusMessage = null
                        )
                    )
                }
            }
        }
    }

    fun openMorphResultInPlayer(uri: Uri) {
        val existing = _uiState.value.recentMedia.firstOrNull { it.uri == uri }
            ?: CapturedMediaItem(
                uri = uri,
                isVideo = true,
                displayName = "Face Morph Video"
            )
        _uiState.update {
            it.copy(
                faceMorph = it.faceMorph.copy(isOpen = false),
                showGalleryScreen = false,
                selectedMediaForEditor = existing
            )
        }
    }

    // --- Private Vault ---

    fun unlockVaultWithDeviceCredential() {
        _uiState.update { it.copy(isVaultUnlocked = true) }
        showBanner("Private Vault Unlocked")
    }

    fun unlockOrCreateVaultPin(pin: String): Boolean {
        val clean = pin.trim()
        if (clean.length < 4) return false
        return if (!vaultStore.hasPin()) {
            vaultStore.setPin(clean)
            _uiState.update { it.copy(isVaultUnlocked = true, hasVaultPin = true) }
            showBanner("Vault PIN Set & Unlocked")
            true
        } else if (vaultStore.verifyPin(clean)) {
            _uiState.update { it.copy(isVaultUnlocked = true) }
            showBanner("Private Vault Unlocked")
            true
        } else {
            showBanner("Incorrect Vault PIN")
            false
        }
    }

    fun lockVault() {
        _uiState.update { it.copy(isVaultUnlocked = false) }
    }

    fun toggleItemInVault(item: CapturedMediaItem) {
        val key = item.uri.toString()
        val currentlyInVault = key in _uiState.value.vaultUris
        val updated = if (currentlyInVault) vaultStore.removeFromVault(key) else vaultStore.addToVault(key)
        _uiState.update { it.copy(vaultUris = updated) }
        showBanner(if (currentlyInVault) "Restored to Gallery" else "Moved to Private Vault")
    }

    fun showBanner(message: String) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(2800L)
            _uiState.update { it.copy(statusBanner = null) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        intervalometerJob?.cancel()
        specialTimerJob?.cancel()
        translateJob?.cancel()
        liveVisionAnalyzer.captureFramesForSpecialMode = false
        voiceShutterController.release()
        liveTranslator.close()
        runCatching { videoEncoder?.finish() }
        runCatching { specialExecutor.shutdownNow() }
        horizonSensor.stop()
        liveVisionAnalyzer.close()
        cameraManager.release()
        genAiEngine.close()
    }
}
