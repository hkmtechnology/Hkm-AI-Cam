package com.hkmtech.luminaaicam.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RenderEffect
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.SurfaceRequest
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.hkmtech.luminaaicam.ai.PhotoAiProcessor
import com.hkmtech.luminaaicam.ai.ShaderAndLutEngine
import com.hkmtech.luminaaicam.model.CameraMode
import com.hkmtech.luminaaicam.model.CameraUiState
import com.hkmtech.luminaaicam.model.DualCamMode
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.FlashMode
import com.hkmtech.luminaaicam.model.GridMode
import com.hkmtech.luminaaicam.model.HighSpeedOrientationMath
import com.hkmtech.luminaaicam.model.IntervalometerOption
import com.hkmtech.luminaaicam.model.LongExposureDuration
import com.hkmtech.luminaaicam.model.LongExposureOutput
import com.hkmtech.luminaaicam.model.LongExposureStyle
import com.hkmtech.luminaaicam.model.PANORAMA_MAX_FRAMES
import com.hkmtech.luminaaicam.model.PhotoFormat
import com.hkmtech.luminaaicam.model.PhotoFps
import com.hkmtech.luminaaicam.model.PhotoResolution
import com.hkmtech.luminaaicam.model.ProColorProfile
import com.hkmtech.luminaaicam.model.SlowMotionSpeed
import com.hkmtech.luminaaicam.model.TimelapseInterval
import com.hkmtech.luminaaicam.model.TimelapseMath
import com.hkmtech.luminaaicam.model.VideoCodec
import com.hkmtech.luminaaicam.model.VideoFps
import com.hkmtech.luminaaicam.model.VideoResolution
import com.hkmtech.luminaaicam.ui.components.AiLabSheet
import com.hkmtech.luminaaicam.ui.components.AiVisionCanvasOverlay
import com.hkmtech.luminaaicam.ui.components.AudioLevelMeterPill
import com.hkmtech.luminaaicam.ui.components.CompositionGridOverlay
import com.hkmtech.luminaaicam.ui.components.FocusReticleOverlay
import com.hkmtech.luminaaicam.ui.components.HorizonLevelIndicator
import com.hkmtech.luminaaicam.ui.components.LiveHistogramWidget
import com.hkmtech.luminaaicam.ui.components.MediaThumbnailImage
import com.hkmtech.luminaaicam.ui.components.ProControlsBar
import com.hkmtech.luminaaicam.ui.theme.LuminaAmber
import com.hkmtech.luminaaicam.ui.theme.LuminaCoral
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import com.hkmtech.luminaaicam.ui.theme.ObsidianBg
import com.hkmtech.luminaaicam.ui.theme.StudioSurface
import com.hkmtech.luminaaicam.ui.theme.StudioSurfaceVariant
import com.hkmtech.luminaaicam.viewmodel.CameraViewModel
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CameraScreen(
    uiState: CameraUiState,
    surfaceRequest: SurfaceRequest?,
    secondarySurfaceRequest: SurfaceRequest?,
    viewModel: CameraViewModel,
    onRequestPermissions: () -> Unit,
    onLaunchDocumentScanner: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coordinateTransformer = remember { MutableCoordinateTransformer() }
    var showFilterStrip by remember { mutableStateOf(false) }
    var showQuickSettings by remember { mutableStateOf(false) }
    var viewfinderSize by remember { mutableStateOf(IntSize(1080, 1440)) }
    var shaderTime by remember { mutableStateOf(0f) }
    var showTeleprompterEditDialog by remember { mutableStateOf(false) }
    var teleprompterDraft by remember(uiState.teleprompterText) { mutableStateOf(uiState.teleprompterText) }
    var stealthDimmed by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        viewModel.refreshStorageEstimate()
    }

    LaunchedEffect(uiState.isSpecialCaptureActive, uiState.aiSettings.oledDimModeEnabled, lastInteractionMs) {
        if (uiState.isSpecialCaptureActive && uiState.aiSettings.oledDimModeEnabled) {
            delay(10_000L)
            stealthDimmed = true
        } else {
            stealthDimmed = false
        }
    }

    val portraitOverlayBitmap by viewModel.portraitOverlayBitmap.collectAsStateWithLifecycle()
    val proAssistOverlayBitmap by viewModel.proAssistOverlayBitmap.collectAsStateWithLifecycle()
    val specialPreviewBitmap by viewModel.specialPreviewBitmap.collectAsStateWithLifecycle()
    val stopMotionOnionBitmap by viewModel.stopMotionOnionBitmap.collectAsStateWithLifecycle()
    val dualReactionPreviewBitmap by viewModel.dualReactionPreviewBitmap.collectAsStateWithLifecycle()
    val topShotCandidates by viewModel.topShotCandidates.collectAsStateWithLifecycle()

    val cubeLutPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = queryDisplayName(context, uri) ?: "Custom.cube"
            viewModel.importCustomCubeLut(uri, name)
        }
    }

    LaunchedEffect(uiState.activeFilter) {
        if (uiState.activeFilter == FilterPreset.AGSL_HALATION) {
            while (true) {
                shaderTime += 0.1f
                delay(120L)
            }
        }
    }

    if (!uiState.hasCameraPermission) {
        PermissionGateScreen(onRequestPermissions = onRequestPermissions)
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // 1. Central Compose-Native CameraXViewfinder with Aspect Ratio Frame (adapts to Foldable Tabletop)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = 62.dp,
                    bottom = if (uiState.isTabletopPosture) 288.dp else 150.dp
                ),
            contentAlignment = Alignment.Center
        ) {
            val frameModifier = Modifier
                .fillMaxWidth()
                .aspectRatio(uiState.aspectRatio.ratioValue)
                .clip(RoundedCornerShape(22.dp))
                .pointerInput(surfaceRequest, coordinateTransformer, uiState.capabilities.minZoom, uiState.capabilities.maxZoom) {
                    val holdTimeoutMs = 420L
                    val dragSpanPx = 150.dp.toPx().coerceAtLeast(180f)
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val downTimeMs = System.currentTimeMillis()
                        var multiTouch = false
                        var movedFar = false
                        var longPressed = false
                        var pointerUp = false
                        var consumedByChild = firstDown.isConsumed
                        var dragStartEvIndex = uiState.proSettings.exposureCompIndex
                        val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop

                        // Phase 1: Wait up to holdTimeoutMs for stationary Press & Hold -> Lock Focus + Brightness Slider
                        while (!consumedByChild && !pointerUp && !multiTouch && !movedFar && !longPressed) {
                            val remaining = (holdTimeoutMs - (System.currentTimeMillis() - downTimeMs)).coerceAtLeast(1L)
                            val event = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                            if (event == null) {
                                longPressed = true
                                dragStartEvIndex = viewModel.uiState.value.proSettings.exposureCompIndex
                                val req = surfaceRequest
                                if (req != null) {
                                    val mapped = with(coordinateTransformer) { downPos.transform() }
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.lockFocusAndExposureAt(
                                        uiX = downPos.x,
                                        uiY = downPos.y,
                                        surfaceX = mapped.x,
                                        surfaceY = mapped.y,
                                        surfaceW = req.resolution.width.toFloat(),
                                        surfaceH = req.resolution.height.toFloat()
                                    )
                                }
                                break
                            }
                            if (event.changes.any { it.isConsumed }) {
                                consumedByChild = true
                                break
                            }
                            val activeChanges = event.changes.filter { it.pressed }
                            if (activeChanges.size > 1) {
                                multiTouch = true
                            } else if (activeChanges.isEmpty()) {
                                pointerUp = true
                            } else {
                                val delta = activeChanges[0].position - downPos
                                if (delta.x * delta.x + delta.y * delta.y > touchSlopSq) {
                                    movedFar = true
                                }
                            }
                        }

                        // Phase 2: Continue handling pinch-zoom OR immediate vertical drag brightness after press & hold
                        if (!consumedByChild && !pointerUp) {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.any { it.isConsumed }) break
                                val activeChanges = event.changes.filter { it.pressed }
                                if (activeChanges.size > 1) {
                                    multiTouch = true
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        viewModel.zoomByFactor(zoom)
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (activeChanges.size == 1 && longPressed && !multiTouch) {
                                    val dragUpPx = downPos.y - activeChanges[0].position.y
                                    val range = viewModel.uiState.value.proSettings.exposureCompRange
                                    if (range.last > range.first) {
                                        val nextEv = com.hkmtech.luminaaicam.model.FocusExposureMath.computeEvIndexForDrag(
                                            startIndex = dragStartEvIndex,
                                            dragUpPx = dragUpPx,
                                            trackSpanPx = dragSpanPx,
                                            range = range
                                        )
                                        if (nextEv != viewModel.uiState.value.proSettings.exposureCompIndex) {
                                            viewModel.setExposureComp(nextEv)
                                        }
                                        viewModel.notifyBrightnessSliderInteraction()
                                    }
                                    activeChanges[0].consume()
                                }
                                if (activeChanges.isEmpty()) break
                            }
                        }

                        // Quick tap: focus once, reset EV compensation to default, and show centered brightness slider
                        if (!consumedByChild && !longPressed && !multiTouch && !movedFar) {
                            val req = surfaceRequest
                            if (req != null) {
                                val mapped = with(coordinateTransformer) { downPos.transform() }
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.tapToFocus(
                                    uiX = downPos.x,
                                    uiY = downPos.y,
                                    surfaceX = mapped.x,
                                    surfaceY = mapped.y,
                                    surfaceW = req.resolution.width.toFloat(),
                                    surfaceH = req.resolution.height.toFloat()
                                )
                            }
                        }
                    }
                }

            Box(modifier = frameModifier.onSizeChanged { viewfinderSize = it }) {
                if (uiState.isHighSpeedCamera2Active) {
                    val hsConfig = viewModel.getHighSpeedConfig()
                    val hsTag = "${uiState.slowMoFps.fps}_${uiState.isFrontCamera}_${hsConfig?.size}"
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).apply {
                                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                        val cfg = viewModel.getHighSpeedConfig() ?: return
                                        st.setDefaultBufferSize(cfg.size.width, cfg.size.height)
                                        setTransform(
                                            computeHighSpeedPreviewMatrix(
                                                viewWidth = w,
                                                viewHeight = h,
                                                bufferW = cfg.size.width,
                                                bufferH = cfg.size.height,
                                                sensorOrientation = cfg.sensorOrientation,
                                                isFrontCamera = cfg.isFrontCamera
                                            )
                                        )
                                        tag = hsTag
                                        viewModel.attachHighSpeedPreviewSurface(Surface(st))
                                    }

                                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                        val cfg = viewModel.getHighSpeedConfig() ?: return
                                        setTransform(
                                            computeHighSpeedPreviewMatrix(
                                                viewWidth = w,
                                                viewHeight = h,
                                                bufferW = cfg.size.width,
                                                bufferH = cfg.size.height,
                                                sensorOrientation = cfg.sensorOrientation,
                                                isFrontCamera = cfg.isFrontCamera
                                            )
                                        )
                                    }

                                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                        viewModel.releaseHighSpeedPreviewSurface()
                                        return true
                                    }

                                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                                }
                            }
                        },
                        update = { tv ->
                            val st = tv.surfaceTexture
                            val cfg = viewModel.getHighSpeedConfig()
                            if (st != null && cfg != null && tv.tag != hsTag) {
                                tv.tag = hsTag
                                st.setDefaultBufferSize(cfg.size.width, cfg.size.height)
                                tv.setTransform(
                                    computeHighSpeedPreviewMatrix(
                                        viewWidth = tv.width,
                                        viewHeight = tv.height,
                                        bufferW = cfg.size.width,
                                        bufferH = cfg.size.height,
                                        sensorOrientation = cfg.sensorOrientation,
                                        isFrontCamera = cfg.isFrontCamera
                                    )
                                )
                                viewModel.attachHighSpeedPreviewSurface(Surface(st))
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (surfaceRequest != null) {
                    val liveEffect = remember(uiState.activeFilter, uiState.proColorProfile, viewfinderSize, shaderTime) {
                        ShaderAndLutEngine.buildLiveRenderEffect(
                            preset = uiState.activeFilter,
                            widthPx = viewfinderSize.width.toFloat(),
                            heightPx = viewfinderSize.height.toFloat(),
                            timeSec = shaderTime,
                            proColorProfile = uiState.proColorProfile
                        )
                    }
                    val viewfinderModifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && liveEffect != null) {
                                renderEffect = liveEffect.asComposeRenderEffect()
                            }
                        }

                    CameraXViewfinder(
                        surfaceRequest = surfaceRequest,
                        modifier = viewfinderModifier,
                        implementationMode = ImplementationMode.EMBEDDED,
                        coordinateTransformer = coordinateTransformer
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF060912)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                color = LuminaCyan,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.5.dp
                            )
                            Text(
                                text = "Starting camera...",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // Dual-Cam PiP Viewfinder (live concurrent stream OR interactive Director PiP card on single-ISP devices)
                if (uiState.cameraMode == CameraMode.DUAL_CAM) {
                    if (secondarySurfaceRequest != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 12.dp, top = 46.dp)
                                .size(width = 112.dp, height = 152.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(2.dp, LuminaCyan, RoundedCornerShape(16.dp))
                        ) {
                            CameraXViewfinder(
                                surfaceRequest = secondarySurfaceRequest,
                                modifier = Modifier.fillMaxSize(),
                                implementationMode = ImplementationMode.EMBEDDED
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 12.dp, top = 46.dp)
                                .size(width = 104.dp, height = 138.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xCC0A111F))
                                .border(1.5.dp, LuminaCyan.copy(alpha = 0.8f), RoundedCornerShape(16.dp))
                                .clickable { viewModel.toggleCamera() },
                            contentAlignment = Alignment.Center
                        ) {
                            if (dualReactionPreviewBitmap != null) {
                                Image(
                                    bitmap = dualReactionPreviewBitmap!!.asImageBitmap(),
                                    contentDescription = "Opposite Lens PiP",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Cameraswitch,
                                        contentDescription = "Swap Lens",
                                        tint = LuminaCyan,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Text(
                                        text = if (uiState.isFrontCamera) "BACK PiP" else "FRONT PiP",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = if (uiState.isFrontCamera) "Tap -> Back" else "Tap -> Front",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .background(Color(0xAA060B14))
                                    .padding(vertical = 3.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                }

                // Stop-Motion Translucent Onion-Skin Overlay
                if (uiState.cameraMode == CameraMode.STOP_MOTION && stopMotionOnionBitmap != null) {
                    Image(
                        bitmap = stopMotionOnionBitmap!!.asImageBitmap(),
                        contentDescription = "Onion Skin Frame",
                        contentScale = ContentScale.Crop,
                        alpha = 0.36f,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Live Portrait AI Background Blur Overlay (subject stays transparent/crisp)
                if (uiState.cameraMode == CameraMode.PORTRAIT && portraitOverlayBitmap != null) {
                    Image(
                        bitmap = portraitOverlayBitmap!!.asImageBitmap(),
                        contentDescription = "Live Portrait Bokeh",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Focus Peaking & Zebra Stripes Overlay (available in Pro & any Quick-Settings toggle)
                if ((uiState.proSettings.focusPeakingEnabled || uiState.proSettings.zebraStripesEnabled) && proAssistOverlayBitmap != null) {
                    Image(
                        bitmap = proAssistOverlayBitmap!!.asImageBitmap(),
                        contentDescription = "Focus Peaking & Zebras",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Live Long Exposure Composite Preview
                if (uiState.cameraMode == CameraMode.LONG_EXPOSURE &&
                    uiState.isSpecialCaptureActive &&
                    specialPreviewBitmap != null
                ) {
                    Image(
                        bitmap = specialPreviewBitmap!!.asImageBitmap(),
                        contentDescription = "Live Long Exposure Preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Panorama Sweep Guide Bar with live captured photo slider progress
                if (uiState.cameraMode == CameraMode.PANORAMA) {
                    PanoramaGuideOverlay(
                        isCapturing = uiState.isSpecialCaptureActive,
                        isStitching = uiState.isCapturing,
                        frameCount = uiState.specialCaptureFrames,
                        yawDeg = uiState.panoramaTargetHintDeg,
                        panDirection = uiState.panoramaPanDirection,
                        previewBitmap = specialPreviewBitmap,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                // Grid & Horizon Level
                CompositionGridOverlay(gridMode = uiState.gridMode)

                HorizonLevelIndicator(
                    horizon = uiState.horizonState,
                    enabled = uiState.aiSettings.horizonLevelEnabled,
                    modifier = Modifier.align(Alignment.Center)
                )

                // Live AI CV Canvas Overlay (Faces, Mesh, Objects, OCR, QR, Pose)
                AiVisionCanvasOverlay(
                    liveAi = uiState.liveAi,
                    aiSettings = uiState.aiSettings,
                    onBarcodeClicked = { code ->
                        if (code.isUrl) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(code.rawValue)))
                            }
                        } else {
                            copyToClipboard(context, "QR Code", code.rawValue)
                            viewModel.showBanner("Copied: ${code.displayValue}")
                        }
                    },
                    onTextClicked = { _ ->
                        val allText = uiState.liveAi.textBlocks.joinToString("\n") { it.text }
                        copyToClipboard(context, "OCR Text", allText)
                        viewModel.showBanner("Copied ${uiState.liveAi.textBlocks.size} text block(s)")
                    }
                )

                // Live Luma Histogram + Sharpness Meter
                if (uiState.aiSettings.liveHistogramEnabled) {
                    LiveHistogramWidget(
                        bins = uiState.liveAi.lumaHistogram,
                        avgLuma = uiState.liveAi.averageLuma,
                        sharpnessScore = uiState.liveAi.sharpnessScore,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                    )
                }

                // Minimal Active Hardware & Capture Status Strip (keeps display uncluttered)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.capabilities.activeExtensionLabel?.let { label ->
                        HudBadge(text = label, accent = LuminaViolet)
                    }
                    if (uiState.proSettings.rawDngEnabled && uiState.proSettings.rawDngSupported) {
                        HudBadge(text = "DNG+", accent = LuminaEmerald)
                    }
                    if (uiState.aeAfLocked) {
                        HudBadge(text = "AE/AF LOCK", accent = LuminaAmber)
                    }
                    if (uiState.liveAi.macroAssistActive) {
                        HudBadge(text = "Macro", accent = LuminaEmerald)
                    }
                    if (uiState.isBurstCapturing) {
                        HudBadge(text = "Burst ${uiState.burstCount}f", accent = LuminaAmber)
                    }
                    if (uiState.intervalometerRunning) {
                        HudBadge(text = "INT ${uiState.intervalometer.label} #${uiState.intervalometerShotCount}", accent = LuminaEmerald)
                    }
                    if (uiState.isRecording && uiState.availableStorageLabel.isNotBlank()) {
                        HudBadge(text = uiState.availableStorageLabel, accent = LuminaCyan)
                    }
                }

                // Creator Teleprompter Overlay near top lens for natural eye contact
                if (uiState.teleprompterEnabled &&
                    (uiState.cameraMode == CameraMode.VIDEO || uiState.cameraMode == CameraMode.DUAL_CAM)
                ) {
                    val prompterScroll = rememberScrollState()
                    LaunchedEffect(uiState.teleprompterPlaying, uiState.teleprompterSpeed, uiState.teleprompterText) {
                        while (uiState.teleprompterPlaying && prompterScroll.value < prompterScroll.maxValue) {
                            delay(40L)
                            val deltaPx = ((uiState.teleprompterSpeed * 1.4f).toInt()).coerceAtLeast(1)
                            prompterScroll.scrollTo((prompterScroll.value + deltaPx).coerceAtMost(prompterScroll.maxValue))
                        }
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 42.dp, start = 24.dp, end = 24.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xBB050912))
                            .border(1.dp, LuminaCyan.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Teleprompter",
                                color = LuminaCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${String.format("%.1fx", uiState.teleprompterSpeed)}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.14f))
                                        .clickable {
                                            val delta = if (uiState.teleprompterSpeed >= 2.2f) -1.2f else 0.4f
                                            viewModel.adjustTeleprompterSpeed(delta)
                                        }
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                                Icon(
                                    imageVector = if (uiState.teleprompterPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (uiState.teleprompterPlaying) "Pause script" else "Play script",
                                    tint = LuminaEmerald,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clickable { viewModel.toggleTeleprompterPlay() }
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit script",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable {
                                            teleprompterDraft = uiState.teleprompterText
                                            showTeleprompterEditDialog = true
                                        }
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp, max = 96.dp)
                                .verticalScroll(prompterScroll)
                        ) {
                            Text(
                                text = uiState.teleprompterText,
                                color = Color.White.copy(alpha = 0.94f),
                                fontSize = uiState.teleprompterFontSp.sp,
                                lineHeight = (uiState.teleprompterFontSp + 5).sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Live Audio Level Meter during Video / Dual-Cam recording
                if (uiState.isRecording && (uiState.cameraMode == CameraMode.VIDEO || uiState.cameraMode == CameraMode.DUAL_CAM)) {
                    AudioLevelMeterPill(
                        levelNorm = uiState.audioLevelNorm,
                        micGainDb = uiState.micGainDb,
                        windCutEnabled = uiState.aiSettings.windCutEnabled,
                        onToggleWindCut = { viewModel.toggleWindCut() },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp)
                    )
                }

                // Tap-to-focus / Press-and-Hold AE/AF Lock Reticle + Vertical Brightness Slider
                FocusReticleOverlay(
                    indicator = uiState.focusIndicator,
                    exposureRange = uiState.proSettings.exposureCompRange,
                    exposureCompIndex = uiState.proSettings.exposureCompIndex,
                    exposureStepEv = uiState.proSettings.exposureStepEv,
                    onExposureChange = { viewModel.setExposureComp(it) },
                    onSliderInteracted = { viewModel.notifyBrightnessSliderInteraction() }
                )

                // Shutter flash pulse
                AnimatedVisibility(
                    visible = uiState.shutterFlashPulse,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.55f))
                    )
                }

                // Countdown Overlay
                if (uiState.countdownSecondsLeft > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${uiState.countdownSecondsLeft}",
                            style = MaterialTheme.typography.displaySmall.copy(fontSize = 72.sp),
                            color = LuminaCyan,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Smart AI Scene Coach Pill (subtle top-center toast only when triggered)
                val coachText = uiState.liveAi.coachingTip
                val suggestedMode = uiState.liveAi.suggestedMode
                AnimatedVisibility(
                    visible = coachText != null && uiState.liveAi.barcodes.isEmpty() && !uiState.isRecording,
                    enter = fadeIn() + slideInVertically { -it / 2 },
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                ) {
                    if (coachText != null) {
                        Surface(
                            modifier = Modifier
                                .clickable(enabled = suggestedMode != null) {
                                    suggestedMode?.let { viewModel.selectMode(it) }
                                },
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xBB0B1220)
                        ) {
                            Row(
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        LuminaCyan.copy(alpha = 0.45f),
                                        RoundedCornerShape(20.dp)
                                    )
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = LuminaCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = coachText,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Unified Single Lens + Zoom Capsule cleanly anchored near bottom of viewfinder
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UnifiedLensZoomBar(
                        cameras = uiState.capabilities.availableCameras,
                        selectedCameraKey = uiState.selectedCameraKey,
                        minZoom = uiState.capabilities.minZoom,
                        maxZoom = uiState.capabilities.maxZoom,
                        currentZoom = uiState.capabilities.currentZoom,
                        baseEquivalentFocalMm = uiState.capabilities.baseEquivalentFocalMm.toFloat(),
                        onSelectLens = { viewModel.selectCameraLens(it) },
                        onOpenAllCameras = { viewModel.setCameraPickerSheetOpen(true) },
                        onSelectZoom = { viewModel.setZoomRatio(it) }
                    )

                    if (uiState.aeAfLocked || uiState.showProBar) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (uiState.aeAfLocked) LuminaAmber else Color(0x940A101E))
                                .border(
                                    1.dp,
                                    if (uiState.aeAfLocked) LuminaAmber else Color.White.copy(alpha = 0.22f),
                                    CircleShape
                                )
                                .clickable { viewModel.toggleAeAfLock() }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (uiState.aeAfLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = "Toggle AE/AF Lock",
                                tint = if (uiState.aeAfLocked) Color(0xFF06131E) else Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            if (uiState.aeAfLocked) {
                                Text(
                                    text = "Locked",
                                    color = Color(0xFF06131E),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Clean Symmetrical Glass Top Bar + Collapsible Quick-Settings Tray
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .fillMaxWidth()
        ) {
            TopCameraToolbar(
                uiState = uiState,
                showFilterStrip = showFilterStrip,
                showQuickSettings = showQuickSettings,
                onToggleQuickSettings = { showQuickSettings = !showQuickSettings },
                onToggleFilters = { showFilterStrip = !showFilterStrip },
                onCycleFlash = { viewModel.cycleFlashMode() },
                onCycleTimer = { viewModel.cycleTimer() },
                onTogglePro = { viewModel.toggleProBar() },
                onOpenAiLab = { viewModel.toggleAiLabSheet(true) }
            )

            AnimatedVisibility(
                visible = showQuickSettings,
                enter = fadeIn() + slideInVertically { -it / 3 },
                exit = fadeOut() + slideOutVertically { -it / 3 }
            ) {
                QuickSettingsDrawer(
                    uiState = uiState,
                    onCycleAspect = { viewModel.cycleAspectRatio() },
                    onTogglePhotoFormat = { viewModel.togglePhotoFormat() },
                    onCyclePhotoResolution = { viewModel.cyclePhotoResolution() },
                    onCyclePhotoFps = {
                        val opts = PhotoFps.entries.filter { it != PhotoFps.FPS_60 || uiState.capabilities.maxVideoFps >= 60 }
                        val next = opts[(opts.indexOf(uiState.photoFps) + 1) % opts.size]
                        viewModel.setPhotoFps(next)
                    },
                    onToggleVideoCodec = {
                        val next = if (uiState.videoCodec == VideoCodec.H264) VideoCodec.H265 else VideoCodec.H264
                        viewModel.setVideoCodec(next)
                    },
                    onCycleVideoResolution = { viewModel.cycleVideoResolution() },
                    onCycleVideoFps = { viewModel.cycleVideoFps() },
                    onCycleGrid = { viewModel.cycleGridMode() },
                    onToggleFocusPeak = { viewModel.toggleFocusPeaking() },
                    onToggleZebras = { viewModel.toggleZebraStripes() },
                    onCycleIntervalometer = { viewModel.cycleIntervalometer() },
                    onCycleProColor = { viewModel.cycleProColorProfile() },
                    onToggleDualSave = { viewModel.toggleSaveCleanAndStyled() },
                    onCycleMicGain = { viewModel.cycleMicGainDb() },
                    onToggleWindCut = { viewModel.toggleWindCut() },
                    onLaunchDocScan = {
                        showQuickSettings = false
                        onLaunchDocumentScanner()
                    }
                )
            }
        }

        // Recording / Special Capture Timer Pill
        AnimatedVisibility(
            visible = uiState.isRecording || uiState.isSpecialCaptureActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = LuminaCoral.copy(alpha = 0.9f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(Color.White, CircleShape)
                    )
                    val label = when (uiState.cameraMode) {
                        CameraMode.PANORAMA -> "PANO ${uiState.specialCaptureFrames}/$PANORAMA_MAX_FRAMES"
                        CameraMode.TIMELAPSE -> {
                            val durTag = if (uiState.timelapseDurationMinutes == 0) "∞" else "${uiState.timelapseDurationMinutes}m"
                            "TL ${uiState.timelapseSpeedX}x ($durTag) • ${formatDuration(uiState.recordingElapsedSec)} • ${uiState.specialCaptureFrames}f"
                        }
                        CameraMode.LONG_EXPOSURE -> "LE ${formatDuration(uiState.recordingElapsedSec)} • ${uiState.specialCaptureFrames}f"
                        CameraMode.SLOW_MOTION -> "${uiState.slowMoFps.label} (${uiState.slowMoFps.multiplierLabel}) ${formatDuration(uiState.recordingElapsedSec)}"
                        else -> formatDuration(uiState.recordingElapsedSec)
                    }
                    Text(
                        text = label,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // Status Banner Toast
        AnimatedVisibility(
            visible = uiState.statusBanner != null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 58.dp, start = 24.dp, end = 24.dp)
        ) {
            uiState.statusBanner?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xDD111A2E),
                    tonalElevation = 8.dp
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .border(1.dp, LuminaCyan.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // 3. Refined Minimalist Bottom Control Deck
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, ObsidianBg.copy(alpha = 0.86f), ObsidianBg.copy(alpha = 0.98f))
                    )
                )
                .navigationBarsPadding()
                .padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AnimatedVisibility(visible = uiState.showProBar) {
                ProControlsBar(
                    pro = uiState.proSettings,
                    onExposureChange = { viewModel.setExposureComp(it) },
                    onIsoChange = { viewModel.setManualIso(it) },
                    onShutterChange = { viewModel.setShutterSpeed(it) },
                    onFocusChange = { viewModel.setManualFocus(it) },
                    onWhiteBalanceChange = { viewModel.setWhiteBalance(it) },
                    onToggleUltraHdr = { viewModel.toggleUltraHdr() },
                    onTogglePeaking = { viewModel.toggleFocusPeaking() },
                    onToggleZebras = { viewModel.toggleZebraStripes() },
                    onToggleRawDng = { viewModel.toggleRawDng() },
                    onToggleAeb = { viewModel.toggleAebBracketing() },
                    focusStackEnabled = uiState.focusStackEnabled,
                    onToggleFocusStack = { viewModel.toggleFocusStack() },
                    proColorProfile = uiState.proColorProfile,
                    onSelectProColor = { viewModel.setProColorProfile(it) },
                    onCycleProColor = { viewModel.cycleProColorProfile() },
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            AnimatedVisibility(visible = showFilterStrip) {
                FilterStripRow(
                    activeFilter = uiState.activeFilter,
                    proColorProfile = uiState.proColorProfile,
                    customLutName = uiState.customLutName,
                    onSelectFilter = { viewModel.selectFilter(it) },
                    onSelectProColor = { viewModel.setProColorProfile(it) },
                    onImportCubeLut = { cubeLutPicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            // Mode-specific quick controls (Portrait Bokeh, Time-Lapse, Slow-Mo, Long Exposure)
            ModeSpecificControlsStrip(
                uiState = uiState,
                viewModel = viewModel,
                modifier = Modifier.padding(bottom = 6.dp)
            )

            // Mode Carousel
            ModeSelectorRow(
                selectedMode = uiState.cameraMode,
                onSelectMode = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.selectMode(it)
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Symmetrical Flagship Shutter Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Recent Thumbnail -> Open Photo Editor + Compact Gallery Button
                val latest = uiState.recentMedia.firstOrNull()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF171E2E))
                            .border(1.2.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                            .clickable {
                                if (latest != null) viewModel.openEditor(latest) else viewModel.openGallery()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (latest != null) {
                            MediaThumbnailImage(
                                uri = latest.uri,
                                isVideo = latest.isVideo,
                                contentDescription = "Recent capture",
                                modifier = Modifier.fillMaxSize()
                            )
                            if (latest.isVideo) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Recorded video",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x88070B14))
                                        .padding(2.dp)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.PhotoLibrary,
                                contentDescription = "Gallery",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.openGallery() },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.09f))
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GridView,
                            contentDescription = "All Media & AI Search",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Morphing Expressive Shutter Button (tap to snap/record, hold in photo modes for Burst)
                val isBurstEligible = uiState.cameraMode == CameraMode.PHOTO ||
                    uiState.cameraMode == CameraMode.AI_AUTO ||
                    uiState.cameraMode == CameraMode.PORTRAIT ||
                    uiState.cameraMode == CameraMode.PRO
                MorphingShutterButton(
                    mode = uiState.cameraMode,
                    dualCamMode = uiState.dualCamMode,
                    isActive = uiState.isRecording || uiState.isSpecialCaptureActive,
                    isCapturing = uiState.isCapturing || uiState.isBurstCapturing,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        lastInteractionMs = System.currentTimeMillis()
                        viewModel.onShutterPressed()
                    },
                    onLongClick = if (isBurstEligible) {
                        {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.captureBurstPhotos()
                        }
                    } else null
                )

                // Right Slot: Pause/Resume (plus live Lens Flip in Dual-Cam Director Video) OR Switch Camera
                if (uiState.isRecording) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (uiState.cameraMode == CameraMode.DUAL_CAM) {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleCamera()
                                },
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(LuminaCyan.copy(alpha = 0.22f))
                                    .border(1.dp, LuminaCyan.copy(alpha = 0.6f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cameraswitch,
                                    contentDescription = "Flip Lens Live",
                                    tint = LuminaCyan
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.togglePauseVideo() },
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                        ) {
                            Icon(
                                imageVector = if (uiState.isRecordingPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = "Pause/Resume",
                                tint = Color.White
                            )
                        }
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .combinedClickable(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.toggleCamera()
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.setCameraPickerSheetOpen(true)
                                }
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = "Switch Camera (Hold for All Lenses)",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        // Front Camera Soft White Ring-Light Torch (when device lacks front hardware LED)
        if (uiState.isFrontCamera &&
            !uiState.capabilities.hasFlash &&
            uiState.flashMode == FlashMode.TORCH &&
            !uiState.isScreenFlashActive
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(42.dp, Color.White.copy(alpha = 0.92f), RoundedCornerShape(28.dp))
            )
        }

        // Front Camera Full-Brightness White Screen Flash Glow during Focus + Capture
        if (uiState.isScreenFlashActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
            )
        }
    }

    if (uiState.showCameraPickerSheet) {
        AllCamerasPickerSheet(
            cameras = uiState.capabilities.availableCameras,
            selectedCameraKey = uiState.selectedCameraKey,
            onSelectLens = { viewModel.selectCameraLens(it) },
            onDismiss = { viewModel.setCameraPickerSheetOpen(false) }
        )
    }

    if (uiState.showAiLabSheet) {
        AiLabSheet(
            aiSettings = uiState.aiSettings,
            genAiCapability = uiState.genAiCapability,
            isDynamicColorEnabled = uiState.isDynamicColorEnabled,
            onUpdateAiSettings = { viewModel.updateAiSettings(it) },
            onToggleDynamicColor = { viewModel.toggleDynamicColor() },
            onDownloadGeminiNano = { viewModel.downloadGeminiNano() },
            onOpenFaceMorph = { viewModel.openFaceMorphStudio() },
            onDismiss = { viewModel.toggleAiLabSheet(false) }
        )
    }

    // Top Shot Blink-Free Burst Picker Sheet
    if (uiState.showTopShotPicker && topShotCandidates.isNotEmpty()) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.dismissTopShotPicker() },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = StudioSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "AI Top Shot • Blink & Smile Picker",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    topShotCandidates.forEachIndexed { idx, candidate ->
                        Column(
                            modifier = Modifier
                                .width(126.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(StudioSurfaceVariant)
                                .border(
                                    width = if (idx == 0) 2.dp else 1.dp,
                                    color = if (idx == 0) LuminaEmerald else Color.White.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { viewModel.selectTopShotCandidate(candidate) }
                                .padding(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Image(
                                bitmap = candidate.bitmap.asImageBitmap(),
                                contentDescription = candidate.summary,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Text(
                                text = if (idx == 0) "Best • ${candidate.summary}" else candidate.summary,
                                color = if (idx == 0) LuminaEmerald else Color.White,
                                fontSize = 10.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showTeleprompterEditDialog) {
        AlertDialog(
            onDismissRequest = { showTeleprompterEditDialog = false },
            containerColor = StudioSurface,
            title = { Text("Creator Teleprompter Script", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = teleprompterDraft,
                    onValueChange = { teleprompterDraft = it },
                    minLines = 4,
                    maxLines = 8,
                    placeholder = { Text("Paste speaking script here...") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setTeleprompterText(teleprompterDraft)
                        showTeleprompterEditDialog = false
                    }
                ) {
                    Text("Apply", color = LuminaCyan, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTeleprompterEditDialog = false }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }

    if (stealthDimmed && uiState.isSpecialCaptureActive && uiState.aiSettings.oledDimModeEnabled) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable {
                    stealthDimmed = false
                    lastInteractionMs = System.currentTimeMillis()
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "OLED Stealth Dim • ${formatDuration(uiState.recordingElapsedSec)} (${uiState.specialCaptureFrames}f)",
                    color = Color.White.copy(alpha = 0.45f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Tap anywhere to wake screen",
                    color = LuminaCyan.copy(alpha = 0.55f),
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun TopCameraToolbar(
    uiState: CameraUiState,
    showFilterStrip: Boolean,
    showQuickSettings: Boolean,
    onToggleQuickSettings: () -> Unit,
    onToggleFilters: () -> Unit,
    onCycleFlash: () -> Unit,
    onCycleTimer: () -> Unit,
    onTogglePro: () -> Unit,
    onOpenAiLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isVideoToolbarMode = uiState.cameraMode == CameraMode.VIDEO ||
        uiState.cameraMode == CameraMode.SLOW_MOTION ||
        uiState.cameraMode == CameraMode.TIMELAPSE ||
        uiState.cameraMode == CameraMode.STOP_MOTION ||
        (uiState.cameraMode == CameraMode.DUAL_CAM && uiState.dualCamMode == DualCamMode.DUAL_VIDEO) ||
        (uiState.cameraMode == CameraMode.LONG_EXPOSURE && uiState.longExposureOutput == LongExposureOutput.VIDEO)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x94090E1A))
            .border(1.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(22.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val flashIcon = when (uiState.flashMode) {
            FlashMode.OFF -> Icons.Rounded.FlashOff
            FlashMode.AUTO -> Icons.Rounded.FlashAuto
            FlashMode.ON -> Icons.Rounded.FlashOn
            FlashMode.TORCH -> Icons.Rounded.FlashlightOn
        }
        ToolbarIconButton(
            icon = flashIcon,
            active = uiState.flashMode != FlashMode.OFF,
            badgeText = if (uiState.isFrontCamera && !uiState.capabilities.hasFlash && uiState.flashMode != FlashMode.OFF) "SCR" else null,
            contentDescription = "Flash",
            onClick = onCycleFlash
        )

        val timerActive = uiState.timerOption.seconds > 0
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (timerActive) LuminaAmber else Color.White.copy(alpha = 0.1f))
                .clickable(onClick = onCycleTimer)
                .padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Timer,
                contentDescription = "Timer ${uiState.timerOption.label}",
                tint = if (timerActive) Color(0xFF06131E) else Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = uiState.timerOption.label,
                color = if (timerActive) Color(0xFF06131E) else Color.White.copy(alpha = 0.9f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Compact Quality / Aspect Drawer Trigger Chip
        val summaryLabel = if (isVideoToolbarMode) {
            "${uiState.videoResolution.label} • ${uiState.videoFps.label}"
        } else {
            "${uiState.aspectRatio.label} • ${uiState.photoResolution.label}"
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(if (showQuickSettings) LuminaCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.1f))
                .border(
                    1.dp,
                    if (showQuickSettings) LuminaCyan.copy(alpha = 0.65f) else Color.Transparent,
                    RoundedCornerShape(14.dp)
                )
                .clickable(onClick = onToggleQuickSettings)
                .padding(horizontal = 9.dp, vertical = 5.dp)
        ) {
            Text(
                text = summaryLabel,
                color = if (showQuickSettings) LuminaCyan else Color.White.copy(alpha = 0.92f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Icon(
                imageVector = if (showQuickSettings) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Camera Settings",
                tint = if (showQuickSettings) LuminaCyan else Color.White.copy(alpha = 0.78f),
                modifier = Modifier.size(15.dp)
            )
        }

        ToolbarIconButton(
            icon = Icons.Rounded.FilterVintage,
            active = showFilterStrip ||
                uiState.activeFilter != FilterPreset.NONE ||
                uiState.proColorProfile != ProColorProfile.STANDARD,
            contentDescription = "Filters & Pro Colour",
            onClick = onToggleFilters
        )

        ToolbarIconButton(
            icon = Icons.Rounded.Tune,
            active = uiState.showProBar,
            contentDescription = "Pro Controls",
            onClick = onTogglePro
        )

        Surface(
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onOpenAiLab),
            color = LuminaCyan.copy(alpha = 0.16f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .border(1.dp, LuminaCyan.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "AI Lab",
                    tint = LuminaCyan,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "AI",
                    color = LuminaCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun QuickSettingsDrawer(
    uiState: CameraUiState,
    onCycleAspect: () -> Unit,
    onTogglePhotoFormat: () -> Unit,
    onCyclePhotoResolution: () -> Unit,
    onCyclePhotoFps: () -> Unit,
    onToggleVideoCodec: () -> Unit,
    onCycleVideoResolution: () -> Unit,
    onCycleVideoFps: () -> Unit,
    onCycleGrid: () -> Unit,
    onToggleFocusPeak: () -> Unit,
    onToggleZebras: () -> Unit,
    onCycleIntervalometer: () -> Unit,
    onCycleProColor: () -> Unit,
    onToggleDualSave: () -> Unit,
    onCycleMicGain: () -> Unit,
    onToggleWindCut: () -> Unit,
    onLaunchDocScan: () -> Unit
) {
    val isVideoToolbarMode = uiState.cameraMode == CameraMode.VIDEO ||
        uiState.cameraMode == CameraMode.SLOW_MOTION ||
        uiState.cameraMode == CameraMode.TIMELAPSE ||
        uiState.cameraMode == CameraMode.STOP_MOTION ||
        (uiState.cameraMode == CameraMode.DUAL_CAM && uiState.dualCamMode == DualCamMode.DUAL_VIDEO) ||
        (uiState.cameraMode == CameraMode.LONG_EXPOSURE && uiState.longExposureOutput == LongExposureOutput.VIDEO)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xDE0B1120))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QuickSettingChip(
            label = "Ratio ${uiState.aspectRatio.label}",
            active = true,
            onClick = onCycleAspect
        )
        if (isVideoToolbarMode) {
            QuickSettingChip(
                label = uiState.videoCodec.label,
                active = uiState.videoCodec == VideoCodec.H265,
                onClick = onToggleVideoCodec
            )
            QuickSettingChip(
                label = "Res ${uiState.videoResolution.label}",
                active = true,
                onClick = onCycleVideoResolution
            )
            QuickSettingChip(
                label = uiState.videoFps.label,
                active = uiState.videoFps != VideoFps.FPS_30,
                accent = LuminaCoral,
                onClick = onCycleVideoFps
            )
        } else {
            QuickSettingChip(
                label = uiState.photoFormat.label,
                active = uiState.photoFormat == PhotoFormat.HEIC,
                onClick = onTogglePhotoFormat
            )
            QuickSettingChip(
                label = "Res ${uiState.photoResolution.label}",
                active = uiState.photoResolution != PhotoResolution.MAX,
                onClick = onCyclePhotoResolution
            )
            QuickSettingChip(
                label = if (uiState.photoFps == PhotoFps.AUTO) "FPS Auto" else uiState.photoFps.label,
                active = uiState.photoFps != PhotoFps.AUTO,
                onClick = onCyclePhotoFps
            )
            QuickSettingChip(
                label = if (uiState.proColorProfile == ProColorProfile.STANDARD) "Pro Colour Off" else uiState.proColorProfile.label,
                active = uiState.proColorProfile != ProColorProfile.STANDARD,
                accent = LuminaAmber,
                onClick = onCycleProColor
            )
        }
        QuickSettingChip(
            label = "Grid ${uiState.gridMode.label}",
            active = uiState.gridMode != GridMode.NONE,
            accent = LuminaAmber,
            onClick = onCycleGrid
        )
        QuickSettingChip(
            label = if (uiState.proSettings.focusPeakingEnabled) "Peak ON" else "Peak",
            active = uiState.proSettings.focusPeakingEnabled,
            accent = LuminaCyan,
            onClick = onToggleFocusPeak
        )
        QuickSettingChip(
            label = if (uiState.proSettings.zebraStripesEnabled) "Zebra ON" else "Zebras",
            active = uiState.proSettings.zebraStripesEnabled,
            accent = LuminaCoral,
            onClick = onToggleZebras
        )
        if (!isVideoToolbarMode) {
            QuickSettingChip(
                label = if (uiState.intervalometer == IntervalometerOption.OFF) "Interval" else "Int ${uiState.intervalometer.label}",
                active = uiState.intervalometer != IntervalometerOption.OFF,
                accent = LuminaEmerald,
                onClick = onCycleIntervalometer
            )
            QuickSettingChip(
                label = if (uiState.aiSettings.saveCleanAndStyled) "Dual Clean+LUT" else "LUT Only",
                active = uiState.aiSettings.saveCleanAndStyled,
                accent = LuminaViolet,
                onClick = onToggleDualSave
            )
        } else {
            val gVal = uiState.micGainDb.toInt()
            val gainStr = if (gVal == 0) "Mic 0dB" else "Mic ${if (gVal > 0) "+" else ""}${gVal}dB"
            QuickSettingChip(
                label = gainStr,
                active = gVal != 0,
                accent = LuminaEmerald,
                onClick = onCycleMicGain
            )
            QuickSettingChip(
                label = if (uiState.aiSettings.windCutEnabled) "Wind Cut ON" else "Wind Cut",
                active = uiState.aiSettings.windCutEnabled,
                accent = LuminaCyan,
                onClick = onToggleWindCut
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(LuminaCyan.copy(alpha = 0.14f))
                .border(1.dp, LuminaCyan.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                .clickable(onClick = onLaunchDocScan)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DocumentScanner,
                contentDescription = "AI Doc Scan",
                tint = LuminaCyan,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "Doc Scan",
                color = LuminaCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun QuickSettingChip(
    label: String,
    active: Boolean,
    accent: Color = LuminaCyan,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (active) accent else Color.White.copy(alpha = 0.85f),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.08f))
            .border(
                1.dp,
                if (active) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    )
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    active: Boolean,
    contentDescription: String,
    badgeText: String? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) LuminaAmber else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(20.dp)
        )
        if (badgeText != null) {
            Text(
                text = badgeText,
                color = LuminaAmber,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xE6080D18))
                    .padding(horizontal = 2.dp)
            )
        }
    }
}

@Composable
private fun UnifiedLensZoomBar(
    cameras: List<com.hkmtech.luminaaicam.model.AvailableCameraLens>,
    selectedCameraKey: String?,
    minZoom: Float,
    maxZoom: Float,
    currentZoom: Float,
    baseEquivalentFocalMm: Float,
    onSelectLens: (com.hkmtech.luminaaicam.model.AvailableCameraLens) -> Unit,
    onOpenAllCameras: () -> Unit,
    onSelectZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val candidates = listOf(0.6f, 1.0f, 2.0f, 5.0f).filter { it >= minZoom - 0.05f && it <= maxZoom + 0.05f }
    val zoomPresets = if (candidates.isEmpty()) listOf(1.0f) else candidates
    val closestPreset = zoomPresets.minByOrNull { kotlin.math.abs(currentZoom - it.coerceIn(minZoom, maxZoom)) } ?: zoomPresets.first()
    val eqFocalMm = (baseEquivalentFocalMm * currentZoom).toInt().coerceAtLeast(10)
    val rearLenses = cameras.filter { !it.isFront }

    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x94080D19))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Show rear hardware lenses directly if >1 rear camera exists
        if (rearLenses.size > 1) {
            rearLenses.forEach { lens ->
                val selected = lens.key == selectedCameraKey
                Text(
                    text = if (selected) "${lens.shortLabel} • ${lens.equivalentFocalMm}mm" else lens.shortLabel,
                    color = if (selected) Color(0xFF04121D) else Color.White.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) LuminaAmber else Color.Transparent)
                        .clickable { onSelectLens(lens) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Standard Zoom Preset Pills (with live equivalent focal length)
        zoomPresets.forEach { z ->
            val clamped = z.coerceIn(minZoom, maxZoom)
            val isClosest = z == closestPreset
            val label = if (isClosest) "${String.format("%.1fx", currentZoom)} • ${eqFocalMm}mm"
            else if (z == 1.0f || z == 2.0f || z == 5.0f) "${z.toInt()}x"
            else String.format("%.1fx", z)

            Text(
                text = label,
                color = if (isClosest) Color(0xFF04121D) else Color.White.copy(alpha = 0.88f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isClosest) LuminaAmber else Color.Transparent)
                    .clickable { onSelectZoom(clamped) }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        // Subtle Hardware Camera Sheet button when multiple cameras exist
        if (cameras.size > 1) {
            Icon(
                imageVector = Icons.Rounded.PhotoCamera,
                contentDescription = "All Hardware Cameras",
                tint = LuminaCyan,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(LuminaCyan.copy(alpha = 0.14f))
                    .clickable(onClick = onOpenAllCameras)
                    .padding(6.dp)
                    .size(14.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllCamerasPickerSheet(
    cameras: List<com.hkmtech.luminaaicam.model.AvailableCameraLens>,
    selectedCameraKey: String?,
    onSelectLens: (com.hkmtech.luminaaicam.model.AvailableCameraLens) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Select Hardware Camera (${cameras.size})",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Tap any rear, front, or external lens to use it for photos and videos.",
                color = Color.White.copy(alpha = 0.68f),
                fontSize = 12.sp
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cameras.forEach { lens ->
                    val selected = lens.key == selectedCameraKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) LuminaCyan.copy(alpha = 0.16f) else StudioSurfaceVariant)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) LuminaCyan else Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectLens(lens) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${lens.facing.label} • ${lens.displayTitle}",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = lens.shortLabel,
                                    color = if (selected) Color(0xFF04121D) else LuminaCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (selected) LuminaCyan else LuminaCyan.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                text = "${lens.detailSubtitle} • Zoom ${String.format("%.1f", lens.minZoomRatio)}x–${String.format("%.1f", lens.maxZoomRatio)}x" +
                                    if (lens.hasFlash) " • Flash LED" else "",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 11.sp
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Active Camera",
                                tint = LuminaCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ModeSelectorRow(
    selectedMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CameraMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val textColor by animateColorAsState(
                targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.56f),
                label = "modeTxt"
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = mode.label,
                    color = textColor,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .width(if (selected) 16.dp else 0.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(if (selected) LuminaCyan else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun FilterStripRow(
    activeFilter: FilterPreset,
    proColorProfile: ProColorProfile,
    customLutName: String?,
    onSelectFilter: (FilterPreset) -> Unit,
    onSelectProColor: (ProColorProfile) -> Unit,
    onImportCubeLut: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "PRO COLOUR",
                color = LuminaAmber,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(LuminaAmber.copy(alpha = 0.16f))
                    .border(1.dp, LuminaAmber.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
            ProColorProfile.entries.forEach { profile ->
                val selected = profile == proColorProfile
                val activeChipColor = if (profile == ProColorProfile.STANDARD) LuminaCyan else LuminaAmber
                Text(
                    text = profile.label,
                    color = if (selected) Color(0xFF07131E) else Color.White,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) activeChipColor else Color.White.copy(alpha = 0.1f))
                        .clickable { onSelectProColor(profile) }
                        .padding(horizontal = 11.dp, vertical = 5.dp)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "+ .cube",
                color = LuminaCyan,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(LuminaCyan.copy(alpha = 0.16f))
                    .border(1.dp, LuminaCyan.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onImportCubeLut)
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            )
            FilterPreset.entries.forEach { preset ->
                if (preset == FilterPreset.CUSTOM_LUT && customLutName == null) return@forEach
                val selected = preset == activeFilter
                val label = if (preset == FilterPreset.CUSTOM_LUT) customLutName ?: preset.label else preset.label
                Text(
                    text = label,
                    color = if (selected) Color(0xFF07131E) else Color.White,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) LuminaViolet else Color.White.copy(alpha = 0.1f))
                        .clickable { onSelectFilter(preset) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MorphingShutterButton(
    mode: CameraMode,
    dualCamMode: DualCamMode = DualCamMode.DUAL_VIDEO,
    isActive: Boolean,
    isCapturing: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val isDualVideo = mode == CameraMode.DUAL_CAM && dualCamMode == DualCamMode.DUAL_VIDEO
    val isVideoLike = mode == CameraMode.VIDEO ||
        isDualVideo ||
        mode == CameraMode.SLOW_MOTION ||
        mode == CameraMode.TIMELAPSE ||
        mode == CameraMode.LONG_EXPOSURE ||
        mode == CameraMode.PANORAMA

    val innerSize by animateDpAsState(
        targetValue = when {
            isActive -> 28.dp
            isCapturing -> 48.dp
            else -> 58.dp
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "shutterSize"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isActive) 8.dp else 29.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "shutterCorner"
    )
    val innerColor by animateColorAsState(
        targetValue = when {
            isActive -> LuminaCoral
            mode == CameraMode.VIDEO || isDualVideo || mode == CameraMode.SLOW_MOTION -> LuminaCoral
            mode == CameraMode.TIMELAPSE || mode == CameraMode.LONG_EXPOSURE -> LuminaAmber
            mode == CameraMode.PANORAMA || mode == CameraMode.AI_AUTO || mode == CameraMode.DUAL_CAM -> LuminaCyan
            else -> Color.White
        },
        label = "shutterColor"
    )

    Box(
        modifier = Modifier
            .size(76.dp)
            .clip(CircleShape)
            .border(3.5.dp, if (isVideoLike && isActive) LuminaCoral else Color.White, CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerCorner))
                .background(innerColor)
        )
    }
}

@Composable
private fun ModeSpecificControlsStrip(
    uiState: CameraUiState,
    viewModel: CameraViewModel,
    modifier: Modifier = Modifier
) {
    when (uiState.cameraMode) {
        CameraMode.PORTRAIT -> {
            val fStop = String.format("f/%.1f", 1.4f + (1f - uiState.portraitBokehStrength) * 6.6f)
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xBB0C1220))
                        .border(1.dp, LuminaCyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Bokeh $fStop",
                        color = LuminaCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Slider(
                        value = uiState.portraitBokehStrength,
                        onValueChange = { viewModel.setPortraitBokehStrength(it) },
                        valueRange = 0.15f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = LuminaCyan,
                            activeTrackColor = LuminaCyan
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    PhotoFormat.entries.forEach { fmt ->
                        ModeOptionChip(
                            label = fmt.label,
                            selected = uiState.photoFormat == fmt,
                            accent = LuminaAmber,
                            onClick = { viewModel.setPhotoFormat(fmt) }
                        )
                    }
                }
                PhotoResolutionAndFpsRow(uiState = uiState, viewModel = viewModel)
            }
        }

        CameraMode.VIDEO -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                VideoResolutionAndFpsRow(uiState = uiState, viewModel = viewModel)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        VideoCodec.entries.forEach { codec ->
                            ModeOptionChip(
                                label = codec.label,
                                selected = uiState.videoCodec == codec,
                                accent = LuminaCoral,
                                onClick = { viewModel.setVideoCodec(codec) }
                            )
                        }
                        ModeOptionChip(
                            label = if (uiState.videoStabilizationEnabled) "Stabilize ON" else "Stabilize OFF",
                            selected = uiState.videoStabilizationEnabled,
                            accent = LuminaCyan,
                            onClick = { viewModel.toggleVideoStabilization() }
                        )
                        ModeOptionChip(
                            label = "Mic: ${uiState.audioInputSource.label}",
                            selected = uiState.audioInputSource.name != "AUTO",
                            accent = LuminaEmerald,
                            onClick = { viewModel.cycleAudioInputSource() }
                        )
                        ModeOptionChip(
                            label = "Script",
                            selected = uiState.teleprompterEnabled,
                            accent = LuminaViolet,
                            onClick = { viewModel.toggleTeleprompter() }
                        )
                    }
                }
            }
        }

        CameraMode.TIMELAPSE -> {
            var activeTlTab by remember { mutableStateOf("speed") }
            val intervalMs = TimelapseMath.intervalMsFor(uiState.timelapseSpeedX, uiState.videoFps.fps)
            val intervalStr = if (intervalMs < 1000L) "${intervalMs}ms" else String.format("%.1fs", intervalMs / 1000f)
            val durLabel = if (uiState.timelapseDurationMinutes == 0) "∞" else "${uiState.timelapseDurationMinutes}m"

            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeOptionChip(
                        label = "Speed ${uiState.timelapseSpeedX}x",
                        selected = activeTlTab == "speed",
                        accent = LuminaAmber,
                        onClick = { activeTlTab = "speed" }
                    )
                    ModeOptionChip(
                        label = "Duration $durLabel",
                        selected = activeTlTab == "duration",
                        accent = LuminaCyan,
                        onClick = { activeTlTab = "duration" }
                    )
                    VideoCodec.entries.forEach { codec ->
                        ModeOptionChip(
                            label = codec.label,
                            selected = uiState.videoCodec == codec,
                            accent = LuminaCyan,
                            onClick = { viewModel.setVideoCodec(codec) }
                        )
                    }
                    uiState.capabilities.supportedVideoFps.filter { it.fps in 24..60 }.forEach { fps ->
                        ModeOptionChip(
                            label = fps.label,
                            selected = uiState.videoFps == fps,
                            accent = LuminaCoral,
                            onClick = { viewModel.setVideoFps(fps) }
                        )
                    }
                    if (uiState.specialCaptureFrames > 0) {
                        val outSec = uiState.specialCaptureFrames / uiState.videoFps.fps.coerceIn(24, 60).toFloat()
                        HudBadge(
                            text = "${uiState.specialCaptureFrames}f (${String.format("%.1fs", outSec)})",
                            accent = LuminaEmerald
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x9E080D19))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (activeTlTab == "speed") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Speed: ${uiState.timelapseSpeedX}x  (1 frame / $intervalStr)",
                                color = LuminaAmber,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "4x – 1800x",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 10.sp
                            )
                        }
                        Slider(
                            value = TimelapseMath.fractionFromSpeed(uiState.timelapseSpeedX),
                            onValueChange = { frac ->
                                viewModel.setTimelapseSpeedX(TimelapseMath.speedFromFraction(frac))
                            },
                            enabled = !uiState.isSpecialCaptureActive,
                            colors = SliderDefaults.colors(
                                thumbColor = LuminaAmber,
                                activeTrackColor = LuminaAmber,
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                            )
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(4, 15, 30, 60, 120, 300, 900, 1800).forEach { s ->
                                ModeOptionChip(
                                    label = "${s}x",
                                    selected = uiState.timelapseSpeedX == s,
                                    accent = LuminaAmber,
                                    onClick = { viewModel.setTimelapseSpeedX(s) }
                                )
                            }
                        }
                    } else {
                        val estSec = TimelapseMath.estimatedOutputSeconds(uiState.timelapseDurationMinutes, uiState.timelapseSpeedX)
                        val durSummary = if (uiState.timelapseDurationMinutes == 0) {
                            "Duration: ∞ (Infinity)"
                        } else {
                            "Duration: ${uiState.timelapseDurationMinutes} min (~${String.format("%.1fs", estSec)} clip)"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = durSummary,
                                color = LuminaCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "∞ – 240m",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 10.sp
                            )
                        }
                        Slider(
                            value = TimelapseMath.fractionFromDuration(uiState.timelapseDurationMinutes),
                            onValueChange = { frac ->
                                viewModel.setTimelapseDurationMinutes(TimelapseMath.durationFromFraction(frac))
                            },
                            enabled = !uiState.isSpecialCaptureActive,
                            colors = SliderDefaults.colors(
                                thumbColor = LuminaCyan,
                                activeTrackColor = LuminaCyan,
                                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                            )
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0, 5, 15, 30, 60, 120, 240).forEach { m ->
                                ModeOptionChip(
                                    label = if (m == 0) "∞" else "${m}m",
                                    selected = uiState.timelapseDurationMinutes == m,
                                    accent = LuminaCyan,
                                    onClick = { viewModel.setTimelapseDurationMinutes(m) }
                                )
                            }
                        }
                    }
                }
            }
        }

        CameraMode.SLOW_MOTION -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val badgeText = if (uiState.highSpeedInfoLabel.isNotBlank()) {
                        uiState.highSpeedInfoLabel
                    } else {
                        "${uiState.capabilities.maxHighSpeedHardwareFps}fps Sensor"
                    }
                    HudBadge(text = badgeText, accent = LuminaCoral)
                    uiState.capabilities.supportedSlowMoFps.forEach { fpsOpt ->
                        ModeOptionChip(
                            label = fpsOpt.label,
                            selected = uiState.slowMoFps == fpsOpt,
                            accent = LuminaCoral,
                            onClick = { viewModel.setSlowMoFps(fpsOpt) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VideoCodec.entries.forEach { codec ->
                        ModeOptionChip(
                            label = codec.label,
                            selected = uiState.videoCodec == codec,
                            accent = LuminaCyan,
                            onClick = { viewModel.setVideoCodec(codec) }
                        )
                    }
                    if (!uiState.isHighSpeedCamera2Active) {
                        SlowMotionSpeed.entries.forEach { speed ->
                            ModeOptionChip(
                                label = speed.label,
                                selected = uiState.slowMotionSpeed == speed,
                                accent = LuminaCoral,
                                onClick = { viewModel.setSlowMotionSpeed(speed) }
                            )
                        }
                    } else {
                        HudBadge(
                            text = "${uiState.slowMoFps.multiplierLabel} Slow Playback",
                            accent = LuminaEmerald
                        )
                    }
                }
            }
        }

        CameraMode.DUAL_CAM -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudBadge(
                        text = if (uiState.capabilities.isDualConcurrentSupported) "Concurrent PiP" else "Director Switch",
                        accent = LuminaCyan
                    )
                    DualCamMode.entries.forEach { dualOpt ->
                        ModeOptionChip(
                            label = dualOpt.label,
                            selected = uiState.dualCamMode == dualOpt,
                            accent = LuminaCyan,
                            onClick = { viewModel.setDualCamMode(dualOpt) }
                        )
                    }
                    if (uiState.dualCamMode == DualCamMode.DUAL_VIDEO) {
                        VideoCodec.entries.forEach { codec ->
                            ModeOptionChip(
                                label = codec.label,
                                selected = uiState.videoCodec == codec,
                                accent = LuminaCoral,
                                onClick = { viewModel.setVideoCodec(codec) }
                            )
                        }
                        ModeOptionChip(
                            label = if (uiState.videoStabilizationEnabled) "OIS/EIS" else "Stab Off",
                            selected = uiState.videoStabilizationEnabled,
                            accent = LuminaCyan,
                            onClick = { viewModel.toggleVideoStabilization() }
                        )
                        ModeOptionChip(
                            label = "Mic: ${uiState.audioInputSource.label}",
                            selected = uiState.audioInputSource.name != "AUTO",
                            accent = LuminaEmerald,
                            onClick = { viewModel.cycleAudioInputSource() }
                        )
                        ModeOptionChip(
                            label = "Script",
                            selected = uiState.teleprompterEnabled,
                            accent = LuminaViolet,
                            onClick = { viewModel.toggleTeleprompter() }
                        )
                    } else {
                        PhotoFormat.entries.forEach { fmt ->
                            ModeOptionChip(
                                label = fmt.label,
                                selected = uiState.photoFormat == fmt,
                                accent = LuminaAmber,
                                onClick = { viewModel.setPhotoFormat(fmt) }
                            )
                        }
                    }
                }
                if (uiState.dualCamMode == DualCamMode.DUAL_VIDEO) {
                    VideoResolutionAndFpsRow(uiState = uiState, viewModel = viewModel)
                } else {
                    PhotoResolutionAndFpsRow(uiState = uiState, viewModel = viewModel)
                }
            }
        }

        CameraMode.LONG_EXPOSURE -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LongExposureOutput.entries.forEach { output ->
                        ModeOptionChip(
                            label = output.label,
                            selected = uiState.longExposureOutput == output,
                            accent = LuminaCyan,
                            onClick = { viewModel.setLongExposureOutput(output) }
                        )
                    }
                    LongExposureStyle.entries.forEach { style ->
                        ModeOptionChip(
                            label = style.label,
                            selected = uiState.longExposureStyle == style,
                            accent = LuminaViolet,
                            onClick = { viewModel.setLongExposureStyle(style) }
                        )
                    }
                    if (uiState.longExposureOutput == LongExposureOutput.PHOTO) {
                        LongExposureDuration.entries.forEach { dur ->
                            ModeOptionChip(
                                label = dur.label,
                                selected = uiState.longExposureDuration == dur,
                                accent = LuminaAmber,
                                onClick = { viewModel.setLongExposureDuration(dur) }
                            )
                        }
                        PhotoFormat.entries.forEach { fmt ->
                            ModeOptionChip(
                                label = fmt.label,
                                selected = uiState.photoFormat == fmt,
                                accent = LuminaAmber,
                                onClick = { viewModel.setPhotoFormat(fmt) }
                            )
                        }
                    } else {
                        VideoCodec.entries.forEach { codec ->
                            ModeOptionChip(
                                label = codec.label,
                                selected = uiState.videoCodec == codec,
                                accent = LuminaCoral,
                                onClick = { viewModel.setVideoCodec(codec) }
                            )
                        }
                    }
                }
                if (uiState.longExposureOutput == LongExposureOutput.PHOTO) {
                    PhotoResolutionAndFpsRow(uiState = uiState, viewModel = viewModel)
                }
                if (uiState.isSpecialCaptureActive && uiState.longExposureOutput == LongExposureOutput.PHOTO && uiState.longExposureDuration.seconds > 0) {
                    LinearProgressIndicator(
                        progress = { uiState.specialCaptureProgress },
                        color = LuminaAmber,
                        trackColor = Color.White.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        CameraMode.NIGHT -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeOptionChip(
                        label = if (uiState.aiSettings.astroStackEnabled) "Astro Stack (6f) ON" else "Astro Stack (6f) Off",
                        selected = uiState.aiSettings.astroStackEnabled,
                        accent = LuminaViolet,
                        onClick = { viewModel.updateAiSettings { it.copy(astroStackEnabled = !it.astroStackEnabled) } }
                    )
                    PhotoFormat.entries.forEach { fmt ->
                        ModeOptionChip(
                            label = fmt.label,
                            selected = uiState.photoFormat == fmt,
                            accent = LuminaAmber,
                            onClick = { viewModel.setPhotoFormat(fmt) }
                        )
                    }
                }
                PhotoResolutionAndFpsRow(uiState = uiState, viewModel = viewModel)
            }
        }

        CameraMode.STOP_MOTION -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudBadge(text = "${uiState.stopMotionFrameCount}f", accent = LuminaCyan)
                VideoCodec.entries.forEach { codec ->
                    ModeOptionChip(
                        label = codec.label,
                        selected = uiState.videoCodec == codec,
                        accent = LuminaCyan,
                        onClick = { viewModel.setVideoCodec(codec) }
                    )
                }
                listOf(6, 12, 24).forEach { fps ->
                    ModeOptionChip(
                        label = "${fps}fps",
                        selected = uiState.stopMotionFps == fps,
                        accent = LuminaAmber,
                        onClick = { viewModel.setStopMotionFps(fps) }
                    )
                }
                if (uiState.stopMotionFrameCount > 0) {
                    ModeOptionChip(
                        label = "Undo",
                        selected = false,
                        accent = Color.White,
                        onClick = { viewModel.undoStopMotionFrame() }
                    )
                }
                if (uiState.stopMotionFrameCount >= 2) {
                    ModeOptionChip(
                        label = "Export MP4",
                        selected = true,
                        accent = LuminaEmerald,
                        onClick = { viewModel.exportStopMotionVideo() }
                    )
                }
            }
        }

        CameraMode.AI_AUTO, CameraMode.PHOTO, CameraMode.PRO, CameraMode.PANORAMA, CameraMode.SCAN_AI -> {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudBadge(text = "Format", accent = LuminaAmber)
                    PhotoFormat.entries.forEach { fmt ->
                        ModeOptionChip(
                            label = fmt.label,
                            selected = uiState.photoFormat == fmt,
                            accent = LuminaAmber,
                            onClick = { viewModel.setPhotoFormat(fmt) }
                        )
                    }
                    ModeOptionChip(
                        label = "Morph",
                        selected = false,
                        accent = LuminaViolet,
                        onClick = { viewModel.openFaceMorphStudio() }
                    )
                    if (uiState.capabilities.activePhotoResolutionLabel.isNotBlank()) {
                        HudBadge(
                            text = uiState.capabilities.activePhotoResolutionLabel,
                            accent = LuminaCyan
                        )
                    }
                }
                PhotoResolutionAndFpsRow(uiState = uiState, viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun PhotoResolutionAndFpsRow(
    uiState: CameraUiState,
    viewModel: CameraViewModel
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudBadge(text = "Res", accent = LuminaCyan)
            PhotoResolution.entries.forEach { res ->
                ModeOptionChip(
                    label = res.label,
                    selected = uiState.photoResolution == res,
                    accent = LuminaCyan,
                    onClick = { viewModel.setPhotoResolution(res) }
                )
            }
            HudBadge(text = "FPS", accent = LuminaViolet)
            PhotoFps.entries
                .filter { it != PhotoFps.FPS_60 || uiState.capabilities.maxVideoFps >= 60 }
                .forEach { fps ->
                    ModeOptionChip(
                        label = fps.label,
                        selected = uiState.photoFps == fps,
                        accent = LuminaViolet,
                        onClick = { viewModel.setPhotoFps(fps) }
                    )
                }
            ModeOptionChip(
                label = if (uiState.proColorProfile == ProColorProfile.STANDARD) "Pro Colour" else uiState.proColorProfile.shortLabel,
                selected = uiState.proColorProfile != ProColorProfile.STANDARD,
                accent = LuminaAmber,
                onClick = { viewModel.cycleProColorProfile() }
            )
        }
    }
}

@Composable
private fun VideoResolutionAndFpsRow(
    uiState: CameraUiState,
    viewModel: CameraViewModel
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudBadge(text = "Res", accent = LuminaCyan)
            uiState.capabilities.supportedVideoResolutions.forEach { res ->
                ModeOptionChip(
                    label = res.label,
                    selected = uiState.videoResolution == res,
                    accent = LuminaCyan,
                    onClick = { viewModel.setVideoResolution(res) }
                )
            }
            HudBadge(text = "FPS", accent = LuminaCoral)
            uiState.capabilities.supportedVideoFps.forEach { fps ->
                ModeOptionChip(
                    label = fps.label,
                    selected = uiState.videoFps == fps,
                    accent = LuminaCoral,
                    onClick = { viewModel.setVideoFps(fps) }
                )
            }
        }
    }
}

@Composable
private fun ModeOptionChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (selected) Color(0xFF07131E) else Color.White,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent else Color(0xAA101728))
            .border(1.dp, if (selected) accent else Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp)
    )
}

@Composable
private fun PanoramaGuideOverlay(
    isCapturing: Boolean,
    isStitching: Boolean,
    frameCount: Int,
    yawDeg: Float,
    panDirection: Int,
    previewBitmap: Bitmap?,
    modifier: Modifier = Modifier
) {
    val active = isCapturing || isStitching
    val targetFrac = if (active) (frameCount / PANORAMA_MAX_FRAMES.toFloat()).coerceIn(0f, 1f) else 0f
    val animatedFrac by animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = tween(durationMillis = 180),
        label = "panoProgress"
    )
    val fillAlign = if (panDirection < 0) Alignment.CenterEnd else Alignment.CenterStart

    Column(
        modifier = modifier
            .fillMaxWidth(0.90f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x9E080D19))
            .border(1.dp, LuminaCyan.copy(alpha = 0.48f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when {
                    isStitching -> "Stitching $frameCount Frames..."
                    isCapturing -> {
                        val dirArrow = when {
                            panDirection < 0 -> "← "
                            panDirection > 0 -> "→ "
                            else -> "↔ "
                        }
                        "${dirArrow}Sweep Steadily • $frameCount / $PANORAMA_MAX_FRAMES"
                    }
                    else -> "Tap Shutter & Pan Left or Right"
                },
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (active) "${(targetFrac * 100f).roundToInt()}%" else "WIDE",
                color = LuminaCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(LuminaCyan.copy(alpha = 0.16f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }

        // Photo-filled Panorama Progress Slider Track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xCC060912))
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
        ) {
            // Subtle horizontal level line across the track
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.24f))
            )

            // Subtle 10% step tick marks along the slider track
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(9) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(12.dp)
                            .background(Color.White.copy(alpha = 0.14f))
                    )
                }
            }

            if (!active) {
                // Idle directional chevrons + live yaw alignment dot before capture begins
                val idleBias = ((yawDeg % 90f) / 90f).coerceIn(-0.45f, 0.45f)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("‹", color = LuminaCyan.copy(alpha = 0.7f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f + idleBias * 0.4f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(LuminaCyan.copy(alpha = 0.45f))
                    )
                    Text("›", color = LuminaCyan.copy(alpha = 0.7f), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            } else if (animatedFrac > 0.005f) {
                // Captured panoramic photo strip growing inside the slider as slider progress
                Box(
                    modifier = Modifier
                        .align(fillAlign)
                        .fillMaxWidth(animatedFrac)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(LuminaCyan.copy(alpha = 0.28f))
                        .border(1.5.dp, LuminaCyan, RoundedCornerShape(8.dp))
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap.asImageBitmap(),
                            contentDescription = "Captured Panorama Slider Progress",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    // Leading edge glowing playhead line marking active progress frontier
                    Box(
                        modifier = Modifier
                            .align(if (panDirection < 0) Alignment.CenterStart else Alignment.CenterEnd)
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(Color.White.copy(alpha = 0.92f))
                    )
                }
            }
        }
    }
}

@Composable
private fun HudBadge(text: String, accent: Color) {
    Text(
        text = text,
        color = accent,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x990A101E))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun PermissionGateScreen(onRequestPermissions: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = LuminaCyan,
                modifier = Modifier.size(56.dp)
            )
            Text(
                text = "Hkm AI cam",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White
            )
            Text(
                text = "Grant Camera & Microphone permissions to unlock on-device Gemini Nano vision, 468-pt face mesh, Pro RAW/manual controls, and 4K video.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.72f)
            )
            Button(onClick = onRequestPermissions) {
                Text("Enable Camera Studio")
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun formatDuration(sec: Long): String {
    val m = sec / 60
    val s = sec % 60
    return String.format("%02d:%02d", m, s)
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

private fun computeHighSpeedPreviewMatrix(
    viewWidth: Int,
    viewHeight: Int,
    bufferW: Int,
    bufferH: Int,
    sensorOrientation: Int,
    @Suppress("UNUSED_PARAMETER") isFrontCamera: Boolean
): Matrix {
    val matrix = Matrix()
    if (viewWidth <= 0 || viewHeight <= 0 || bufferW <= 0 || bufferH <= 0) return matrix
    val cx = viewWidth / 2f
    val cy = viewHeight / 2f
    val (sx, sy) = HighSpeedOrientationMath.computePreviewCenterCropScale(
        viewWidth = viewWidth,
        viewHeight = viewHeight,
        bufferW = bufferW,
        bufferH = bufferH,
        sensorOrientation = sensorOrientation
    )
    matrix.setScale(sx, sy, cx, cy)
    return matrix
}
