package com.hkmtech.luminaaicam

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.hkmtech.luminaaicam.model.CameraMode
import com.hkmtech.luminaaicam.model.CapturedMediaItem
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.FlashMode
import com.hkmtech.luminaaicam.model.PhotoFormat
import com.hkmtech.luminaaicam.ui.components.FaceMorphSheet
import com.hkmtech.luminaaicam.ui.screens.CameraScreen
import com.hkmtech.luminaaicam.ui.screens.GalleryScreen
import com.hkmtech.luminaaicam.ui.screens.PhotoEditorScreen
import com.hkmtech.luminaaicam.ui.theme.LuminaAICameraTheme
import com.hkmtech.luminaaicam.viewmodel.CameraViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: CameraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (intent?.action == MediaStore.INTENT_ACTION_VIDEO_CAMERA) {
            viewModel.selectMode(CameraMode.VIDEO)
        }

        // Observe foldable hinge posture for Tabletop mode
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@MainActivity)
                    .windowLayoutInfo(this@MainActivity)
                    .collect { layoutInfo ->
                        val folding = layoutInfo.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                        val isTabletop = folding != null &&
                            folding.state == FoldingFeature.State.HALF_OPENED &&
                            folding.orientation == FoldingFeature.Orientation.HORIZONTAL
                        viewModel.setTabletopPosture(isTabletop)
                    }
            }
        }

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val surfaceRequest by viewModel.surfaceRequest.collectAsStateWithLifecycle()
            val secondarySurfaceRequest by viewModel.secondarySurfaceRequest.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current

            val requiredPermissions = buildList {
                add(Manifest.permission.CAMERA)
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.READ_MEDIA_IMAGES)
                    add(Manifest.permission.READ_MEDIA_VIDEO)
                } else {
                    add(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            }.toTypedArray()

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) { result ->
                val cam = result[Manifest.permission.CAMERA]
                    ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                val aud = result[Manifest.permission.RECORD_AUDIO]
                    ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                viewModel.onPermissionsUpdated(hasCamera = cam, hasAudio = aud)
                viewModel.refreshRecentMedia()
            }

            var pendingDeleteItem by remember { mutableStateOf<CapturedMediaItem?>(null) }

            val deleteMediaLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { activityResult ->
                val target = pendingDeleteItem
                pendingDeleteItem = null
                if (activityResult.resultCode == RESULT_OK && target != null) {
                    viewModel.onMediaDeletedConfirmed(target)
                }
            }

            val docScannerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartIntentSenderForResult()
            ) { activityResult ->
                if (activityResult.resultCode == RESULT_OK) {
                    val scanResult = runCatching {
                        GmsDocumentScanningResult.fromActivityResultIntent(activityResult.data)
                    }.getOrNull()
                    val pages = scanResult?.pages?.mapNotNull { it.imageUri }.orEmpty()
                    val pdf = scanResult?.pdf?.uri
                    if (pages.isNotEmpty()) {
                        viewModel.onDocumentScanned(pages, pdf)
                        return@rememberLauncherForActivityResult
                    }
                }
                if (uiState.hasCameraPermission && uiState.selectedMediaForEditor == null && !uiState.showGalleryScreen) {
                    viewModel.bindCamera(lifecycleOwner)
                }
            }

            LaunchedEffect(Unit) {
                val hasCam = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                val hasAudio = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val missingAny = requiredPermissions.any {
                    ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                }
                viewModel.onPermissionsUpdated(hasCam, hasAudio)
                if (missingAny) {
                    permissionLauncher.launch(requiredPermissions)
                }
            }

            val isCameraActive = uiState.hasCameraPermission &&
                uiState.selectedMediaForEditor == null &&
                !uiState.showGalleryScreen
            LaunchedEffect(isCameraActive, lifecycleOwner) {
                if (isCameraActive) {
                    viewModel.bindCamera(lifecycleOwner)
                } else if (uiState.selectedMediaForEditor != null || uiState.showGalleryScreen) {
                    viewModel.unbindCamera()
                }
            }

            // Re-bind cleanly whenever Activity resumes (e.g. after backgrounding or camera eviction)
            DisposableEffect(lifecycleOwner, isCameraActive) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME && isCameraActive) {
                        viewModel.ensureCameraBound(lifecycleOwner)
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            // Watchdog if cold-start surface request is delayed or dropped while camera is active
            LaunchedEffect(isCameraActive, surfaceRequest, uiState.isHighSpeedCamera2Active) {
                if (isCameraActive && surfaceRequest == null && !uiState.isHighSpeedCamera2Active) {
                    kotlinx.coroutines.delay(900L)
                    if (surfaceRequest == null && !uiState.isHighSpeedCamera2Active) {
                        viewModel.ensureCameraBound(lifecycleOwner)
                    }
                }
            }

            // Full-brightness ramp for front camera Screen Flash & Screen Ring-Light Torch
            var savedWindowBrightness by remember { mutableFloatStateOf(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
            val needFullBrightness = uiState.isScreenFlashActive ||
                (isCameraActive && uiState.isFrontCamera && !uiState.capabilities.hasFlash && uiState.flashMode == FlashMode.TORCH)
            LaunchedEffect(needFullBrightness) {
                val lp = window.attributes
                if (needFullBrightness) {
                    if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL) {
                        savedWindowBrightness = lp.screenBrightness
                        lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
                        window.attributes = lp
                    }
                } else if (lp.screenBrightness == WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL) {
                    lp.screenBrightness = savedWindowBrightness
                    window.attributes = lp
                }
            }

            LuminaAICameraTheme(useDynamicColor = uiState.isDynamicColorEnabled) {
                val selectedItem = uiState.selectedMediaForEditor
                val showingGallery = uiState.showGalleryScreen
                val morphPreviewBitmap by viewModel.faceMorphPreviewBitmap.collectAsStateWithLifecycle()

                BackHandler(enabled = selectedItem != null || showingGallery) {
                    if (selectedItem != null) viewModel.closeEditor()
                    else if (showingGallery) viewModel.closeGallery()
                }

                val screenKey = when {
                    selectedItem != null -> "editor_${selectedItem.uri}"
                    showingGallery -> "gallery"
                    else -> "camera"
                }

                AnimatedContent(
                    targetState = screenKey,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "screenTransition"
                ) { key ->
                    when {
                        key.startsWith("editor_") && selectedItem != null -> {
                            PhotoEditorScreen(
                                mediaItem = selectedItem,
                                recentMedia = uiState.recentMedia,
                                initialFilter = FilterPreset.NONE,
                                customCubeLut = viewModel.customCubeLut,
                                photoAiProcessor = viewModel.photoAiProcessor,
                                genAiEngine = viewModel.genAiEngine,
                                stripExifOnShare = uiState.aiSettings.stripExifOnShare,
                                defaultWatermarkStyle = uiState.aiSettings.watermarkStyle,
                                defaultWatermarkTagline = uiState.aiSettings.watermarkTagline,
                                asHeicFrameGrab = uiState.photoFormat == PhotoFormat.HEIC,
                                lookRecipes = uiState.lookRecipes,
                                onSaveLookRecipe = { name, filter, autoEnh, tune, bokeh ->
                                    viewModel.saveLookRecipe(name, filter, autoEnh, tune, bokeh)
                                },
                                onDeleteLookRecipe = { viewModel.deleteLookRecipe(it) },
                                onOpenFaceMorph = { uri -> viewModel.openFaceMorphStudio(uri) },
                                onSelectMedia = { viewModel.openEditor(it) },
                                onSavedToGallery = { msg ->
                                    viewModel.refreshRecentMedia()
                                    viewModel.showBanner(msg)
                                },
                                onDeleteMedia = { target ->
                                    viewModel.requestDeleteMedia(target) { sender ->
                                        pendingDeleteItem = target
                                        deleteMediaLauncher.launch(
                                            IntentSenderRequest.Builder(sender).build()
                                        )
                                    }
                                },
                                onClose = { viewModel.closeEditor() }
                            )
                        }
                        key == "gallery" -> {
                            GalleryScreen(
                                mediaItems = uiState.recentMedia,
                                searchQuery = uiState.gallerySearchQuery,
                                vaultUris = uiState.vaultUris,
                                isVaultUnlocked = uiState.isVaultUnlocked,
                                hasVaultPin = uiState.hasVaultPin,
                                onUnlockVaultDevice = { viewModel.unlockVaultWithDeviceCredential() },
                                onUnlockVaultPin = { pin -> viewModel.unlockOrCreateVaultPin(pin) },
                                onLockVault = { viewModel.lockVault() },
                                onToggleVaultItem = { item -> viewModel.toggleItemInVault(item) },
                                onSearchQueryChange = { viewModel.setGallerySearchQuery(it) },
                                onSelectMedia = { viewModel.openEditor(it) },
                                onOpenFaceMorph = { viewModel.openFaceMorphStudio() },
                                onDeleteMedia = { target ->
                                    viewModel.requestDeleteMedia(target) { sender ->
                                        pendingDeleteItem = target
                                        deleteMediaLauncher.launch(
                                            IntentSenderRequest.Builder(sender).build()
                                        )
                                    }
                                },
                                onClose = { viewModel.closeGallery() }
                            )
                        }
                        else -> {
                            CameraScreen(
                                uiState = uiState,
                                surfaceRequest = surfaceRequest,
                                secondarySurfaceRequest = secondarySurfaceRequest,
                                viewModel = viewModel,
                                onRequestPermissions = {
                                    permissionLauncher.launch(requiredPermissions)
                                },
                                onLaunchDocumentScanner = {
                                    val options = GmsDocumentScannerOptions.Builder()
                                        .setGalleryImportAllowed(true)
                                        .setPageLimit(5)
                                        .setResultFormats(
                                            GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                                            GmsDocumentScannerOptions.RESULT_FORMAT_PDF
                                        )
                                        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                                        .build()
                                    val scanner = GmsDocumentScanning.getClient(options)
                                    viewModel.unbindCamera()
                                    scanner.getStartScanIntent(this@MainActivity)
                                        .addOnSuccessListener { intentSender ->
                                            docScannerLauncher.launch(
                                                IntentSenderRequest.Builder(intentSender).build()
                                            )
                                        }
                                        .addOnFailureListener { e ->
                                            viewModel.bindCamera(lifecycleOwner)
                                            viewModel.showBanner(e.message ?: "Document Scanner unavailable")
                                        }
                                }
                            )
                        }
                    }
                }

                if (uiState.faceMorph.isOpen) {
                    FaceMorphSheet(
                        state = uiState.faceMorph,
                        previewBitmap = morphPreviewBitmap,
                        recentPhotos = uiState.recentMedia.filter { !it.isVideo },
                        onSelectFaceA = { viewModel.setMorphFaceA(it) },
                        onSelectFaceB = { viewModel.setMorphFaceB(it) },
                        onSwapFaces = { viewModel.swapMorphFaces() },
                        onUpdateOptions = { dur, boom, align ->
                            viewModel.updateMorphOptions(dur, boom, align)
                        },
                        onPreviewTChange = { viewModel.updateMorphPreviewT(it) },
                        onGenerateVideo = { viewModel.generateFaceMorphVideo() },
                        onPlayResult = { uri -> viewModel.openMorphResultInPlayer(uri) },
                        onDismiss = { viewModel.closeFaceMorphStudio() }
                    )
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val state = viewModel.uiState.value
        val onCamera = state.hasCameraPermission &&
            state.selectedMediaForEditor == null &&
            !state.showGalleryScreen
        if (onCamera && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) {
            if (event?.repeatCount == 0) {
                viewModel.onShutterPressed()
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
