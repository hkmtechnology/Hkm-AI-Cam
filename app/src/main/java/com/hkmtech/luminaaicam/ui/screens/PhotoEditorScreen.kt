package com.hkmtech.luminaaicam.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PointF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hkmtech.luminaaicam.ai.ComputationalPhotoEngine
import com.hkmtech.luminaaicam.ai.CreatorProEngine
import com.hkmtech.luminaaicam.ai.CubeLut3D
import com.hkmtech.luminaaicam.ai.GenAiEngine
import com.hkmtech.luminaaicam.ai.PhotoAiProcessor
import com.hkmtech.luminaaicam.model.AiChatMessage
import com.hkmtech.luminaaicam.model.CapturedMediaItem
import com.hkmtech.luminaaicam.model.ColorTuneSettings
import com.hkmtech.luminaaicam.model.CopiedEditorEdits
import com.hkmtech.luminaaicam.model.CropRatioPreset
import com.hkmtech.luminaaicam.model.CutoutEffect
import com.hkmtech.luminaaicam.model.DEFAULT_TONE_CURVE_POINTS
import com.hkmtech.luminaaicam.model.DistortQuad
import com.hkmtech.luminaaicam.model.DoubleExposureBlendMode
import com.hkmtech.luminaaicam.model.EditorEditSnapshot
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.model.GalleryFrameStyle
import com.hkmtech.luminaaicam.model.GridMode
import com.hkmtech.luminaaicam.model.HslColorBand
import com.hkmtech.luminaaicam.model.SavedLookRecipe
import com.hkmtech.luminaaicam.model.SelectiveMaskType
import com.hkmtech.luminaaicam.model.SkyStyle
import com.hkmtech.luminaaicam.model.ToneCurveChannel
import com.hkmtech.luminaaicam.model.WatermarkStyle
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import com.hkmtech.luminaaicam.ui.components.InAppVideoPlayer
import com.hkmtech.luminaaicam.ui.components.MediaThumbnailImage
import com.hkmtech.luminaaicam.ui.theme.LuminaAmber
import com.hkmtech.luminaaicam.ui.theme.LuminaCoral
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import com.hkmtech.luminaaicam.ui.theme.ObsidianBg
import com.hkmtech.luminaaicam.ui.theme.StudioSurface
import com.hkmtech.luminaaicam.ui.theme.StudioSurfaceVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PhotoEditorScreen(
    mediaItem: CapturedMediaItem,
    recentMedia: List<CapturedMediaItem>,
    initialFilter: FilterPreset,
    customCubeLut: CubeLut3D?,
    photoAiProcessor: PhotoAiProcessor,
    genAiEngine: GenAiEngine,
    stripExifOnShare: Boolean = false,
    defaultWatermarkStyle: WatermarkStyle = WatermarkStyle.OFF,
    defaultWatermarkTagline: String = "Shot on hkmtech",
    asHeicFrameGrab: Boolean = false,
    lookRecipes: List<SavedLookRecipe> = emptyList(),
    onSaveLookRecipe: (String, FilterPreset, Boolean, ColorTuneSettings, Float) -> Unit = { _, _, _, _, _ -> },
    onDeleteLookRecipe: (String) -> Unit = {},
    onOpenFaceMorph: (Uri) -> Unit = {},
    onSelectMedia: (CapturedMediaItem) -> Unit,
    onSavedToGallery: (String) -> Unit,
    onDeleteMedia: (CapturedMediaItem) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDeleteDialog by remember { mutableStateOf(false) }

    var currentItem by remember(mediaItem.uri) { mutableStateOf(mediaItem) }
    var sourceBitmap by remember(currentItem.uri) { mutableStateOf<Bitmap?>(null) }
    var displayBitmap by remember(currentItem.uri) { mutableStateOf<Bitmap?>(null) }
    var cachedSubjectMask by remember(currentItem.uri) { mutableStateOf<FloatArray?>(null) }

    var autoEnhance by remember(currentItem.uri) { mutableStateOf(false) }
    var filterPreset by remember(currentItem.uri) { mutableStateOf(initialFilter) }
    var cutoutEffect by remember(currentItem.uri) { mutableStateOf(CutoutEffect.NONE) }
    var bokehStrength by remember(currentItem.uri) { mutableFloatStateOf(0.6f) }
    var colorTune by remember(currentItem.uri) { mutableStateOf(ColorTuneSettings()) }
    var rotate90Steps by remember(currentItem.uri) { mutableIntStateOf(0) }
    var flipHorizontal by remember(currentItem.uri) { mutableStateOf(false) }
    var flipVertical by remember(currentItem.uri) { mutableStateOf(false) }
    var straightenAngleDeg by remember(currentItem.uri) { mutableFloatStateOf(0f) }
    var tiltHorizontalDeg by remember(currentItem.uri) { mutableFloatStateOf(0f) }
    var tiltVerticalDeg by remember(currentItem.uri) { mutableFloatStateOf(0f) }
    var distortQuad by remember(currentItem.uri) { mutableStateOf(DistortQuad()) }
    var cropEditMode by remember(currentItem.uri) { mutableStateOf("crop") }
    var cropRatio by remember(currentItem.uri) { mutableStateOf(CropRatioPreset.ORIGINAL) }
    var cropLeft by remember(currentItem.uri) { mutableFloatStateOf(0f) }
    var cropTop by remember(currentItem.uri) { mutableFloatStateOf(0f) }
    var cropRight by remember(currentItem.uri) { mutableFloatStateOf(1f) }
    var cropBottom by remember(currentItem.uri) { mutableFloatStateOf(1f) }
    var viewerScale by remember(currentItem.uri) { mutableFloatStateOf(1f) }
    var viewerOffset by remember(currentItem.uri) { mutableStateOf(Offset.Zero) }
    var watermarkStyle by remember(currentItem.uri) { mutableStateOf(defaultWatermarkStyle) }
    var splitCompareActive by remember(currentItem.uri) { mutableStateOf(false) }
    var splitFraction by remember(currentItem.uri) { mutableFloatStateOf(0.5f) }
    var activeDeckTab by remember(currentItem.uri) { mutableStateOf("filters") }
    var selectedAdjustParam by remember { mutableStateOf("exposure") }
    var selectedCurveChannel by remember { mutableStateOf(ToneCurveChannel.WHITE) }
    var selectedCurveNodeIndex by remember { mutableIntStateOf(2) }
    var selectedHslBandIndex by remember { mutableIntStateOf(0) }
    var selectedHslChannel by remember { mutableStateOf("sat") }
    var selectedDispersionParam by remember { mutableStateOf("intensity") }
    var selectedSplitZone by remember { mutableStateOf("shadows") }
    var selectedMaskParam by remember { mutableStateOf("exposure") }
    var selectedCropTransformAxis by remember { mutableStateOf("rotate") }
    var editorCropGrid by remember { mutableStateOf(GridMode.RULE_OF_THIRDS) }
    var showSaveLookDialog by remember { mutableStateOf(false) }
    var lookNameDraft by remember { mutableStateOf("") }
    var customBgBitmap by remember(currentItem.uri) { mutableStateOf<Bitmap?>(null) }
    var skyStyle by remember(currentItem.uri) { mutableStateOf(SkyStyle.OFF) }
    var skyRelightStrength by remember(currentItem.uri) { mutableFloatStateOf(0.55f) }
    var doubleExposureBitmap by remember(currentItem.uri) { mutableStateOf<Bitmap?>(null) }
    var doubleExposureOpacity by remember(currentItem.uri) { mutableFloatStateOf(0f) }
    var doubleExposureBlend by remember(currentItem.uri) { mutableStateOf(DoubleExposureBlendMode.SCREEN) }
    var doubleExposureScale by remember(currentItem.uri) { mutableFloatStateOf(1f) }
    var galleryFrameStyle by remember(currentItem.uri) { mutableStateOf(GalleryFrameStyle.NONE) }
    var privacyRedactEnabled by remember(currentItem.uri) { mutableStateOf(false) }
    var eraserMode by remember(currentItem.uri) { mutableStateOf(false) }
    var eraserBrushFraction by remember(currentItem.uri) { mutableFloatStateOf(0.036f) }
    var eraserStrokes by remember(currentItem.uri) { mutableStateOf<List<List<PointF>>>(emptyList()) }
    var activeStroke by remember(currentItem.uri) { mutableStateOf<List<PointF>>(emptyList()) }
    var undoStack by remember(currentItem.uri) { mutableStateOf<List<EditorEditSnapshot>>(emptyList()) }
    var redoStack by remember(currentItem.uri) { mutableStateOf<List<EditorEditSnapshot>>(emptyList()) }
    var copiedEdits by remember { mutableStateOf<CopiedEditorEdits?>(null) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var curveHistogram by remember(currentItem.uri) { mutableStateOf<List<List<Float>>>(emptyList()) }
    var sliderUndoArmed by remember(currentItem.uri) { mutableStateOf(true) }
    var viewportSize by remember { mutableStateOf(IntSize(1, 1)) }
    var isProcessing by remember { mutableStateOf(false) }
    var isComparingOriginal by remember { mutableStateOf(false) }
    var editorNotice by remember(currentItem.uri) { mutableStateOf<String?>(null) }

    fun describeEditLabel(): String = when (activeDeckTab) {
        "adjust" -> when (selectedAdjustParam) {
            "curve" -> "Curve: ${selectedCurveChannel.label}"
            "hsl" -> "HSL: ${HslColorBand.entries.getOrNull(selectedHslBandIndex)?.label ?: "Color"}"
            "splitTone" -> "Split Tone: ${selectedSplitZone.replaceFirstChar { it.uppercase() }}"
            "mask" -> "Mask (${colorTune.maskType.label})"
            "dispersion" -> "Dispersion ($selectedDispersionParam)"
            else -> "Adjust: ${selectedAdjustParam.replaceFirstChar { it.uppercase() }}"
        }
        "crop" -> if (cropEditMode == "distort") "Crop: Distort" else "Crop & Transform"
        "sky" -> "Sky: ${skyStyle.label}"
        "blend" -> "Double Exposure (${doubleExposureBlend.label})"
        "studio" -> "Pro Studio"
        "looks" -> "Look Preset"
        else -> if (filterPreset != FilterPreset.NONE) "Filter: ${filterPreset.label}" else "Photo Edit"
    }

    fun captureSnapshot(label: String = describeEditLabel()) = EditorEditSnapshot(
        label = label,
        sourceBitmap = sourceBitmap,
        autoEnhance = autoEnhance,
        filterPreset = filterPreset,
        cutoutEffect = cutoutEffect,
        bokehStrength = bokehStrength,
        customBgBitmap = customBgBitmap,
        skyStyle = skyStyle,
        skyRelightStrength = skyRelightStrength,
        doubleExposureBitmap = doubleExposureBitmap,
        doubleExposureOpacity = doubleExposureOpacity,
        doubleExposureBlend = doubleExposureBlend,
        doubleExposureScale = doubleExposureScale,
        colorTune = colorTune,
        rotate90Steps = rotate90Steps,
        flipHorizontal = flipHorizontal,
        flipVertical = flipVertical,
        straightenAngleDeg = straightenAngleDeg,
        tiltHorizontalDeg = tiltHorizontalDeg,
        tiltVerticalDeg = tiltVerticalDeg,
        distortQuad = distortQuad,
        cropRatio = cropRatio,
        cropLeft = cropLeft,
        cropTop = cropTop,
        cropRight = cropRight,
        cropBottom = cropBottom,
        watermarkStyle = watermarkStyle,
        galleryFrameStyle = galleryFrameStyle,
        privacyRedactEnabled = privacyRedactEnabled,
        eraserStrokes = eraserStrokes
    )

    fun restoreSnapshot(snap: EditorEditSnapshot) {
        sliderUndoArmed = true
        if (snap.sourceBitmap !== sourceBitmap) {
            cachedSubjectMask = null
            sourceBitmap = snap.sourceBitmap
            if (snap.sourceBitmap != null) displayBitmap = snap.sourceBitmap
        }
        autoEnhance = snap.autoEnhance
        filterPreset = snap.filterPreset
        cutoutEffect = snap.cutoutEffect
        bokehStrength = snap.bokehStrength
        customBgBitmap = snap.customBgBitmap
        skyStyle = snap.skyStyle
        skyRelightStrength = snap.skyRelightStrength
        doubleExposureBitmap = snap.doubleExposureBitmap
        doubleExposureOpacity = snap.doubleExposureOpacity
        doubleExposureBlend = snap.doubleExposureBlend
        doubleExposureScale = snap.doubleExposureScale
        colorTune = snap.colorTune
        rotate90Steps = snap.rotate90Steps
        flipHorizontal = snap.flipHorizontal
        flipVertical = snap.flipVertical
        straightenAngleDeg = snap.straightenAngleDeg
        tiltHorizontalDeg = snap.tiltHorizontalDeg
        tiltVerticalDeg = snap.tiltVerticalDeg
        distortQuad = snap.distortQuad
        cropRatio = snap.cropRatio
        cropLeft = snap.cropLeft
        cropTop = snap.cropTop
        cropRight = snap.cropRight
        cropBottom = snap.cropBottom
        watermarkStyle = snap.watermarkStyle
        galleryFrameStyle = snap.galleryFrameStyle
        privacyRedactEnabled = snap.privacyRedactEnabled
        eraserStrokes = snap.eraserStrokes
    }

    fun pushUndoSnapshot(label: String = describeEditLabel()) {
        val snap = captureSnapshot(label)
        val last = undoStack.lastOrNull()
        if (last == null || last.copy(label = snap.label) != snap) {
            undoStack = (undoStack + snap).takeLast(30)
            redoStack = emptyList()
        }
    }

    fun performUndo() {
        val prev = undoStack.lastOrNull() ?: return
        val cur = captureSnapshot("Undoable State")
        undoStack = undoStack.dropLast(1)
        redoStack = (redoStack + cur).takeLast(30)
        restoreSnapshot(prev)
        editorNotice = "Undid: ${prev.label}"
    }

    fun performRedo() {
        val next = redoStack.lastOrNull() ?: return
        val cur = captureSnapshot("Prior State")
        redoStack = redoStack.dropLast(1)
        undoStack = (undoStack + cur).takeLast(30)
        restoreSnapshot(next)
        editorNotice = "Redid edit"
    }

    val customBgPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        if (pickedUri != null) {
            scope.launch {
                pushUndoSnapshot("Custom Backdrop")
                customBgBitmap = photoAiProcessor.loadBitmapFromUri(pickedUri, maxDim = 1440)
                cutoutEffect = CutoutEffect.BG_CUSTOM
            }
        }
    }

    val doubleExposurePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        if (pickedUri != null) {
            scope.launch {
                pushUndoSnapshot("Double Exposure Layer")
                doubleExposureBitmap = photoAiProcessor.loadBitmapFromUri(pickedUri, maxDim = 1440)
                if (doubleExposureOpacity < 0.05f) doubleExposureOpacity = 0.55f
                activeDeckTab = "blend"
            }
        }
    }

    val colorMatchPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        val curSrc = sourceBitmap ?: return@rememberLauncherForActivityResult
        if (pickedUri != null) {
            scope.launch {
                isProcessing = true
                val refBmp = photoAiProcessor.loadBitmapFromUri(pickedUri, maxDim = 480)
                if (refBmp != null) {
                    pushUndoSnapshot("AI Color Match")
                    val matched = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        CreatorProEngine.applyColorMatch(curSrc, refBmp, strength = 0.85f)
                    }
                    cachedSubjectMask = null
                    sourceBitmap = matched
                    displayBitmap = matched
                    editorNotice = "AI Color Match applied!"
                }
                isProcessing = false
            }
        }
    }

    var exifSummary by remember(currentItem.uri) { mutableStateOf(currentItem.exifSummary.orEmpty()) }
    var aiCaption by remember(currentItem.uri) { mutableStateOf(currentItem.aiCaption) }
    var aiTags by remember(currentItem.uri) { mutableStateOf(currentItem.aiTags) }

    var showAskAiSheet by remember { mutableStateOf(false) }
    var askPromptText by remember { mutableStateOf("") }
    var isAiAnswering by remember { mutableStateOf(false) }
    val nextMsgId = remember { java.util.concurrent.atomic.AtomicLong(1L) }
    val chatMessages = remember(currentItem.uri) { mutableStateListOf<AiChatMessage>() }

    LaunchedEffect(editorNotice) {
        if (editorNotice != null) {
            kotlinx.coroutines.delay(1800L)
            editorNotice = null
        }
    }

    // Load original photo + AI caption/EXIF
    LaunchedEffect(currentItem.uri, currentItem.isVideo) {
        if (currentItem.isVideo) return@LaunchedEffect
        isProcessing = true
        val bmp = photoAiProcessor.loadBitmapFromUri(currentItem.uri, maxDim = 1440)
        sourceBitmap = bmp
        displayBitmap = bmp
        if (exifSummary.isBlank()) {
            exifSummary = photoAiProcessor.readExifSummary(currentItem.uri)
        }
        if (bmp != null && aiCaption.isNullOrBlank()) {
            val (desc, tags, src) = genAiEngine.describePhoto(bmp)
            aiCaption = desc
            aiTags = tags
            chatMessages.add(
                AiChatMessage(
                    id = nextMsgId.getAndIncrement(),
                    isUser = false,
                    text = desc,
                    sourceLabel = src
                )
            )
        } else if (!aiCaption.isNullOrBlank()) {
            chatMessages.add(
                AiChatMessage(
                    id = nextMsgId.getAndIncrement(),
                    isUser = false,
                    text = aiCaption!!,
                    sourceLabel = "Auto-Caption"
                )
            )
        }
        isProcessing = false
    }

    // Compute 4-channel RGB/Luma histogram whenever base sourceBitmap loads or updates
    LaunchedEffect(sourceBitmap) {
        val src = sourceBitmap
        curveHistogram = if (src != null) {
            withContext(Dispatchers.Default) {
                CreatorProEngine.computeRgbHistogram(src, bins = 48)
            }
        } else {
            emptyList()
        }
    }

    // Re-run pixel/segmentation/tune/crop/watermark effects whenever controls change
    LaunchedEffect(
        sourceBitmap,
        autoEnhance,
        filterPreset,
        cutoutEffect,
        bokehStrength,
        customBgBitmap,
        skyStyle,
        skyRelightStrength,
        doubleExposureBitmap,
        doubleExposureOpacity,
        doubleExposureBlend,
        doubleExposureScale,
        colorTune,
        rotate90Steps,
        flipHorizontal,
        flipVertical,
        straightenAngleDeg,
        tiltHorizontalDeg,
        tiltVerticalDeg,
        distortQuad,
        cropRatio,
        cropLeft,
        cropTop,
        cropRight,
        cropBottom,
        activeDeckTab,
        watermarkStyle,
        galleryFrameStyle,
        privacyRedactEnabled,
        exifSummary
    ) {
        val src = sourceBitmap ?: return@LaunchedEffect
        val isInCropTab = activeDeckTab == "crop"
        val effLeft = if (isInCropTab) 0f else cropLeft
        val effTop = if (isInCropTab) 0f else cropTop
        val effRight = if (isInCropTab) 1f else cropRight
        val effBottom = if (isInCropTab) 1f else cropBottom
        val hasCustomCrop = effLeft > 0.005f || effTop > 0.005f || effRight < 0.995f || effBottom < 0.995f
        val effCropPreset = if (isInCropTab || hasCustomCrop || cropRatio == CropRatioPreset.FREE) CropRatioPreset.ORIGINAL else cropRatio

        val noTransforms = !autoEnhance &&
            filterPreset == FilterPreset.NONE &&
            cutoutEffect == CutoutEffect.NONE &&
            skyStyle == SkyStyle.OFF &&
            (doubleExposureBitmap == null || doubleExposureOpacity <= 0.01f) &&
            colorTune.isNeutral &&
            rotate90Steps == 0 &&
            !flipHorizontal &&
            !flipVertical &&
            abs(straightenAngleDeg) < 0.05f &&
            abs(tiltHorizontalDeg) < 0.05f &&
            abs(tiltVerticalDeg) < 0.05f &&
            distortQuad.isIdentity &&
            effCropPreset == CropRatioPreset.ORIGINAL &&
            !hasCustomCrop &&
            watermarkStyle == WatermarkStyle.OFF &&
            galleryFrameStyle == GalleryFrameStyle.NONE &&
            !privacyRedactEnabled
        if (noTransforms) {
            editorNotice = null
            displayBitmap = src
            return@LaunchedEffect
        }
        // Coalesce rapid slider gestures so intermediate frames never queue up
        kotlinx.coroutines.delay(16L)
        isProcessing = true
        val (processed, mask) = photoAiProcessor.applyEffectsPipeline(
            source = src,
            autoEnhance = autoEnhance,
            filterPreset = filterPreset,
            cutoutEffect = cutoutEffect,
            bokehStrength = bokehStrength,
            cachedMask = cachedSubjectMask,
            customLut = customCubeLut,
            customBgBitmap = customBgBitmap,
            skyStyle = skyStyle,
            skyRelightStrength = skyRelightStrength,
            doubleExposureBitmap = doubleExposureBitmap,
            doubleExposureOpacity = doubleExposureOpacity,
            doubleExposureBlend = doubleExposureBlend,
            doubleExposureScale = doubleExposureScale,
            colorTune = colorTune,
            rotate90Steps = rotate90Steps,
            flipHorizontal = flipHorizontal,
            flipVertical = flipVertical,
            straightenAngleDeg = straightenAngleDeg,
            tiltHorizontalDeg = tiltHorizontalDeg,
            tiltVerticalDeg = tiltVerticalDeg,
            distortQuad = distortQuad,
            cropRatio = effCropPreset,
            cropLeft = effLeft,
            cropTop = effTop,
            cropRight = effRight,
            cropBottom = effBottom,
            watermarkStyle = watermarkStyle,
            watermarkTagline = defaultWatermarkTagline,
            exifSummary = exifSummary,
            privacyRedact = privacyRedactEnabled,
            galleryFrameStyle = galleryFrameStyle
        )
        cachedSubjectMask = mask
        editorNotice = if (cutoutEffect != CutoutEffect.NONE && mask == null) {
            "No foreground subject found (or AI segmentation module is still downloading)"
        } else {
            null
        }
        displayBitmap = processed
        isProcessing = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (currentItem.isVideo) "Video Clip" else "AI Photo Studio",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (exifSummary.isNotBlank()) {
                        Text(
                            text = exifSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!currentItem.isVideo) {
                    IconButton(
                        onClick = { performUndo() },
                        enabled = undoStack.isNotEmpty(),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = "Undo Edit",
                            tint = if (undoStack.isNotEmpty()) LuminaAmber else Color.White.copy(alpha = 0.28f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { performRedo() },
                        enabled = redoStack.isNotEmpty(),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Redo,
                            contentDescription = "Redo Edit",
                            tint = if (redoStack.isNotEmpty()) LuminaCyan else Color.White.copy(alpha = 0.28f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { showHistorySheet = true },
                        enabled = undoStack.isNotEmpty() || redoStack.isNotEmpty(),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Edit History",
                            tint = if (undoStack.isNotEmpty() || redoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.28f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            splitCompareActive = !splitCompareActive
                            if (splitCompareActive) eraserMode = false
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerticalSplit,
                            contentDescription = "Before/After Wipe",
                            tint = if (splitCompareActive) LuminaCyan else Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { showAskAiSheet = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Ask Gemini Nano",
                            tint = LuminaCyan,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            val bmp = displayBitmap ?: sourceBitmap ?: return@IconButton
                            scope.launch {
                                val toSave = if (eraserStrokes.isNotEmpty()) {
                                    isProcessing = true
                                    val base = sourceBitmap ?: bmp
                                    val cleaned = ComputationalPhotoEngine.inpaintNormalizedStrokes(
                                        base,
                                        eraserStrokes,
                                        eraserBrushFraction
                                    )
                                    sourceBitmap = cleaned
                                    displayBitmap = cleaned
                                    eraserStrokes = emptyList()
                                    eraserMode = false
                                    isProcessing = false
                                    cleaned
                                } else bmp
                                val croppedOut = if (activeDeckTab == "crop") {
                                    CreatorProEngine.cropNormalizedRect(toSave, cropLeft, cropTop, cropRight, cropBottom)
                                } else toSave
                                val isSticker = cutoutEffect == CutoutEffect.TRANSPARENT_STICKER
                                val saved = photoAiProcessor.saveBitmapToGallery(croppedOut, isPng = isSticker)
                                onSavedToGallery(
                                    if (saved != null) "Saved AI edit to Pictures/hkmtech"
                                    else "Failed to save image"
                                )
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Save Edit",
                            tint = LuminaEmerald
                        )
                    }
                    IconButton(
                        onClick = {
                            val bmp = displayBitmap ?: return@IconButton
                            val shareBmp = if (activeDeckTab == "crop") {
                                CreatorProEngine.cropNormalizedRect(bmp, cropLeft, cropTop, cropRight, cropBottom)
                            } else bmp
                            scope.launch {
                                val shareUri = photoAiProcessor.saveBitmapToCacheForShare(
                                    shareBmp,
                                    stripExifAsJpeg = stripExifOnShare
                                ) ?: currentItem.uri
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/*"
                                    putExtra(Intent.EXTRA_STREAM, shareUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                val title = if (stripExifOnShare) "Share Clean Photo (EXIF Scrubbed)" else "Share AI Photo"
                                context.startActivity(Intent.createChooser(intent, title))
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share",
                            tint = Color.White
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "video/*"
                                putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(Intent.createChooser(intent, "Share Video")) }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share Video",
                            tint = Color.White
                        )
                    }
                }
                IconButton(onClick = { showDeleteDialog = true }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete",
                        tint = LuminaCoral
                    )
                }
            }
        }

        // Recent Media Quick Strip
        if (recentMedia.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                recentMedia.take(12).forEach { item ->
                    val isSelected = item.uri == currentItem.uri
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) LuminaCyan else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                currentItem = item
                                onSelectMedia(item)
                            }
                    ) {
                        MediaThumbnailImage(
                            uri = item.uri,
                            isVideo = item.isVideo,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

            val hasCropApplied = cropLeft > 0.005f || cropTop > 0.005f || cropRight < 0.995f || cropBottom < 0.995f
            val centerPt = Offset(viewportSize.width * 0.5f, viewportSize.height * 0.5f)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(StudioSurface)
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(
                        currentItem.isVideo,
                        sourceBitmap,
                        displayBitmap,
                        eraserMode,
                        activeDeckTab,
                        cropEditMode,
                        splitCompareActive,
                        cropRatio,
                        viewportSize
                    ) {
                        if (currentItem.isVideo) return@pointerInput
                        val touchSlopSq = viewConfiguration.touchSlop * viewConfiguration.touchSlop
                        var lastTapMs = 0L

                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val bmp = displayBitmap ?: sourceBitmap
                            val unzoomedDown = screenToUnzoomed(firstDown.position, viewportSize, viewerScale, viewerOffset)
                            val inCropMode = activeDeckTab == "crop"

                            var multiTouch = false
                            var movedFar = false
                            var activeCropCorner: String? = null
                            var draggingWipe = false
                            var prevPos = firstDown.position
                            var prevUnzoomedNorm = if (bmp != null) {
                                mapViewportToNormalizedBitmap(unzoomedDown, viewportSize, bmp.width, bmp.height)
                            } else null

                            // Hit-test Distort corners OR 4 Crop corners / 4 Edge midpoints / box body in Crop mode
                            if (inCropMode && bmp != null) {
                                val hitRadius = (32.dp.toPx() / viewerScale).coerceAtLeast(24f)
                                fun dist(a: Offset, b: Offset) = kotlin.math.hypot(a.x - b.x, a.y - b.y)
                                if (cropEditMode == "distort") {
                                    val dtl = mapNormalizedBitmapToViewport(PointF(distortQuad.tlX, distortQuad.tlY), viewportSize, bmp.width, bmp.height)
                                    val dtr = mapNormalizedBitmapToViewport(PointF(distortQuad.trX, distortQuad.trY), viewportSize, bmp.width, bmp.height)
                                    val dbl = mapNormalizedBitmapToViewport(PointF(distortQuad.blX, distortQuad.blY), viewportSize, bmp.width, bmp.height)
                                    val dbr = mapNormalizedBitmapToViewport(PointF(distortQuad.brX, distortQuad.brY), viewportSize, bmp.width, bmp.height)
                                    val bestDistort = listOf(
                                        "D_TL" to dist(unzoomedDown, dtl),
                                        "D_TR" to dist(unzoomedDown, dtr),
                                        "D_BL" to dist(unzoomedDown, dbl),
                                        "D_BR" to dist(unzoomedDown, dbr)
                                    ).minByOrNull { it.second }
                                    if (bestDistort != null && bestDistort.second <= hitRadius * 1.15f) {
                                        activeCropCorner = bestDistort.first
                                        pushUndoSnapshot()
                                    }
                                } else {
                                    val tl = mapNormalizedBitmapToViewport(PointF(cropLeft, cropTop), viewportSize, bmp.width, bmp.height)
                                    val tr = mapNormalizedBitmapToViewport(PointF(cropRight, cropTop), viewportSize, bmp.width, bmp.height)
                                    val bl = mapNormalizedBitmapToViewport(PointF(cropLeft, cropBottom), viewportSize, bmp.width, bmp.height)
                                    val br = mapNormalizedBitmapToViewport(PointF(cropRight, cropBottom), viewportSize, bmp.width, bmp.height)
                                    val tm = Offset((tl.x + tr.x) * 0.5f, tl.y)
                                    val bm = Offset((bl.x + br.x) * 0.5f, bl.y)
                                    val lm = Offset(tl.x, (tl.y + bl.y) * 0.5f)
                                    val rm = Offset(tr.x, (tr.y + br.y) * 0.5f)

                                    val bestCorner = listOf(
                                        "TL" to dist(unzoomedDown, tl),
                                        "TR" to dist(unzoomedDown, tr),
                                        "BL" to dist(unzoomedDown, bl),
                                        "BR" to dist(unzoomedDown, br)
                                    ).minByOrNull { it.second }

                                    val bestEdge = listOf(
                                        "T" to dist(unzoomedDown, tm),
                                        "B" to dist(unzoomedDown, bm),
                                        "L" to dist(unzoomedDown, lm),
                                        "R" to dist(unzoomedDown, rm)
                                    ).minByOrNull { it.second }

                                    if (bestCorner != null && bestCorner.second <= hitRadius) {
                                        activeCropCorner = bestCorner.first
                                        pushUndoSnapshot()
                                    } else if (bestEdge != null && bestEdge.second <= hitRadius) {
                                        activeCropCorner = bestEdge.first
                                        pushUndoSnapshot()
                                    } else if (unzoomedDown.x in tl.x..br.x && unzoomedDown.y in tl.y..br.y) {
                                        activeCropCorner = "MOVE"
                                        pushUndoSnapshot()
                                    }
                                }
                            } else if (eraserMode && bmp != null) {
                                prevUnzoomedNorm?.let { activeStroke = listOf(it) }
                            }
                            if (splitCompareActive && activeCropCorner == null && !eraserMode) {
                                val lineScreenX = ((viewportSize.width * splitFraction) - centerPt.x) * viewerScale + centerPt.x + viewerOffset.x
                                if (abs(firstDown.position.x - lineScreenX) <= 36.dp.toPx()) {
                                    draggingWipe = true
                                }
                            }

                            var comparingThisPress = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    multiTouch = true
                                    comparingThisPress = false
                                    isComparingOriginal = false
                                    activeStroke = emptyList()
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val nextScale = (viewerScale * zoom).coerceIn(1f, 6f)
                                    val ratio = if (viewerScale > 0f) nextScale / viewerScale else 1f
                                    val relC = centroid - centerPt
                                    val nextOff = clampViewerOffset(
                                        offset = relC - (relC - viewerOffset) * ratio + pan,
                                        scale = nextScale,
                                        vpSize = viewportSize
                                    )
                                    viewerScale = nextScale
                                    viewerOffset = nextOff
                                    event.changes.forEach { it.consume() }
                                } else if (pressed.size == 1 && !multiTouch) {
                                    val ch = pressed[0]
                                    val delta = ch.position - prevPos
                                    val totalDelta = ch.position - firstDown.position
                                    if (totalDelta.x * totalDelta.x + totalDelta.y * totalDelta.y > touchSlopSq) {
                                        movedFar = true
                                    }

                                    when {
                                        inCropMode && activeCropCorner != null && bmp != null -> {
                                            val curUnzoomed = screenToUnzoomed(ch.position, viewportSize, viewerScale, viewerOffset)
                                            val curNorm = mapViewportToNormalizedBitmap(curUnzoomed, viewportSize, bmp.width, bmp.height)
                                            val prevNorm = prevUnzoomedNorm ?: curNorm
                                            if (curNorm != null && prevNorm != null) {
                                                val minSpan = 0.12f
                                                if (activeCropCorner!!.startsWith("D_")) {
                                                    val minGap = 0.12f
                                                    val q = distortQuad
                                                    distortQuad = when (activeCropCorner) {
                                                        "D_TL" -> q.copy(
                                                            tlX = curNorm.x.coerceIn(0f, minOf(q.trX, q.brX) - minGap),
                                                            tlY = curNorm.y.coerceIn(0f, minOf(q.blY, q.brY) - minGap)
                                                        )
                                                        "D_TR" -> q.copy(
                                                            trX = curNorm.x.coerceIn(maxOf(q.tlX, q.blX) + minGap, 1f),
                                                            trY = curNorm.y.coerceIn(0f, minOf(q.brY, q.blY) - minGap)
                                                        )
                                                        "D_BL" -> q.copy(
                                                            blX = curNorm.x.coerceIn(0f, minOf(q.brX, q.trX) - minGap),
                                                            blY = curNorm.y.coerceIn(maxOf(q.tlY, q.trY) + minGap, 1f)
                                                        )
                                                        else -> q.copy(
                                                            brX = curNorm.x.coerceIn(maxOf(q.blX, q.tlX) + minGap, 1f),
                                                            brY = curNorm.y.coerceIn(maxOf(q.trY, q.tlY) + minGap, 1f)
                                                        )
                                                    }
                                                } else {
                                                    val lockedRatio = cropRatio.ratio?.let { it * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1)) }
                                                    if (activeCropCorner == "MOVE") {
                                                        val wBox = cropRight - cropLeft
                                                        val hBox = cropBottom - cropTop
                                                        val dx = curNorm.x - prevNorm.x
                                                        val dy = curNorm.y - prevNorm.y
                                                        val nl = (cropLeft + dx).coerceIn(0f, (1f - wBox).coerceAtLeast(0f))
                                                        val nt = (cropTop + dy).coerceIn(0f, (1f - hBox).coerceAtLeast(0f))
                                                        cropLeft = nl
                                                        cropRight = nl + wBox
                                                        cropTop = nt
                                                        cropBottom = nt + hBox
                                                    } else {
                                                        var nl = cropLeft; var nt = cropTop; var nr = cropRight; var nb = cropBottom
                                                        when (activeCropCorner) {
                                                            "TL" -> {
                                                                nl = curNorm.x.coerceIn(0f, nr - minSpan)
                                                                nt = curNorm.y.coerceIn(0f, nb - minSpan)
                                                                if (lockedRatio != null) {
                                                                    val cw = (nr - nl).coerceIn(minSpan, nr)
                                                                    val chSpan = (cw / lockedRatio).coerceIn(minSpan, nb)
                                                                    val finalW = (chSpan * lockedRatio).coerceIn(minSpan, nr)
                                                                    nl = nr - finalW
                                                                    nt = nb - (finalW / lockedRatio)
                                                                }
                                                            }
                                                            "TR" -> {
                                                                nr = curNorm.x.coerceIn(nl + minSpan, 1f)
                                                                nt = curNorm.y.coerceIn(0f, nb - minSpan)
                                                                if (lockedRatio != null) {
                                                                    val cw = (nr - nl).coerceIn(minSpan, 1f - nl)
                                                                    val chSpan = (cw / lockedRatio).coerceIn(minSpan, nb)
                                                                    val finalW = (chSpan * lockedRatio).coerceIn(minSpan, 1f - nl)
                                                                    nr = nl + finalW
                                                                    nt = nb - (finalW / lockedRatio)
                                                                }
                                                            }
                                                            "BL" -> {
                                                                nl = curNorm.x.coerceIn(0f, nr - minSpan)
                                                                nb = curNorm.y.coerceIn(nt + minSpan, 1f)
                                                                if (lockedRatio != null) {
                                                                    val cw = (nr - nl).coerceIn(minSpan, nr)
                                                                    val chSpan = (cw / lockedRatio).coerceIn(minSpan, 1f - nt)
                                                                    val finalW = (chSpan * lockedRatio).coerceIn(minSpan, nr)
                                                                    nl = nr - finalW
                                                                    nb = nt + (finalW / lockedRatio)
                                                                }
                                                            }
                                                            "BR" -> {
                                                                nr = curNorm.x.coerceIn(nl + minSpan, 1f)
                                                                nb = curNorm.y.coerceIn(nt + minSpan, 1f)
                                                                if (lockedRatio != null) {
                                                                    val cw = (nr - nl).coerceIn(minSpan, 1f - nl)
                                                                    val chSpan = (cw / lockedRatio).coerceIn(minSpan, 1f - nt)
                                                                    val finalW = (chSpan * lockedRatio).coerceIn(minSpan, 1f - nl)
                                                                    nr = nl + finalW
                                                                    nb = nt + (finalW / lockedRatio)
                                                                }
                                                            }
                                                            "L" -> {
                                                                nl = curNorm.x.coerceIn(0f, nr - minSpan)
                                                                if (lockedRatio != null) {
                                                                    val midY = (nt + nb) * 0.5f
                                                                    val halfMaxY = minOf(midY, 1f - midY)
                                                                    val cw = (nr - nl).coerceIn(minSpan, (halfMaxY * 2f * lockedRatio).coerceAtLeast(minSpan))
                                                                    val chHalf = (cw / lockedRatio) * 0.5f
                                                                    nl = nr - cw
                                                                    nt = (midY - chHalf).coerceIn(0f, 1f - minSpan)
                                                                    nb = (midY + chHalf).coerceIn(nt + minSpan, 1f)
                                                                }
                                                            }
                                                            "R" -> {
                                                                nr = curNorm.x.coerceIn(nl + minSpan, 1f)
                                                                if (lockedRatio != null) {
                                                                    val midY = (nt + nb) * 0.5f
                                                                    val halfMaxY = minOf(midY, 1f - midY)
                                                                    val cw = (nr - nl).coerceIn(minSpan, (halfMaxY * 2f * lockedRatio).coerceAtLeast(minSpan))
                                                                    val chHalf = (cw / lockedRatio) * 0.5f
                                                                    nr = nl + cw
                                                                    nt = (midY - chHalf).coerceIn(0f, 1f - minSpan)
                                                                    nb = (midY + chHalf).coerceIn(nt + minSpan, 1f)
                                                                }
                                                            }
                                                            "T" -> {
                                                                nt = curNorm.y.coerceIn(0f, nb - minSpan)
                                                                if (lockedRatio != null) {
                                                                    val midX = (nl + nr) * 0.5f
                                                                    val halfMaxX = minOf(midX, 1f - midX)
                                                                    val ch = (nb - nt).coerceIn(minSpan, (halfMaxX * 2f / lockedRatio).coerceAtLeast(minSpan))
                                                                    val cwHalf = (ch * lockedRatio) * 0.5f
                                                                    nt = nb - ch
                                                                    nl = (midX - cwHalf).coerceIn(0f, 1f - minSpan)
                                                                    nr = (midX + cwHalf).coerceIn(nl + minSpan, 1f)
                                                                }
                                                            }
                                                            "B" -> {
                                                                nb = curNorm.y.coerceIn(nt + minSpan, 1f)
                                                                if (lockedRatio != null) {
                                                                    val midX = (nl + nr) * 0.5f
                                                                    val halfMaxX = minOf(midX, 1f - midX)
                                                                    val ch = (nb - nt).coerceIn(minSpan, (halfMaxX * 2f / lockedRatio).coerceAtLeast(minSpan))
                                                                    val cwHalf = (ch * lockedRatio) * 0.5f
                                                                    nb = nt + ch
                                                                    nl = (midX - cwHalf).coerceIn(0f, 1f - minSpan)
                                                                    nr = (midX + cwHalf).coerceIn(nl + minSpan, 1f)
                                                                }
                                                            }
                                                        }
                                                        cropLeft = nl; cropTop = nt; cropRight = nr; cropBottom = nb
                                                    }
                                                }
                                                prevUnzoomedNorm = curNorm
                                            }
                                            ch.consume()
                                        }
                                        eraserMode && bmp != null -> {
                                            val curUnzoomed = screenToUnzoomed(ch.position, viewportSize, viewerScale, viewerOffset)
                                            val moveNorm = mapViewportToNormalizedBitmap(curUnzoomed, viewportSize, bmp.width, bmp.height)
                                            if (moveNorm != null) activeStroke = activeStroke + moveNorm
                                            ch.consume()
                                        }
                                        draggingWipe -> {
                                            val wPx = (viewportSize.width * viewerScale).coerceAtLeast(1f)
                                            splitFraction = (splitFraction + delta.x / wPx).coerceIn(0.05f, 0.95f)
                                            ch.consume()
                                        }
                                        viewerScale > 1.02f && movedFar -> {
                                            viewerOffset = clampViewerOffset(viewerOffset + delta, viewerScale, viewportSize)
                                            ch.consume()
                                        }
                                        !movedFar && activeCropCorner == null && !eraserMode && !draggingWipe &&
                                            (ch.uptimeMillis - firstDown.uptimeMillis > 240L) -> {
                                            comparingThisPress = true
                                            isComparingOriginal = true
                                        }
                                    }
                                    prevPos = ch.position
                                } else if (pressed.isEmpty()) {
                                    if (eraserMode && activeStroke.isNotEmpty() && !multiTouch) {
                                        pushUndoSnapshot()
                                        eraserStrokes = eraserStrokes + listOf(activeStroke)
                                    }
                                    activeStroke = emptyList()
                                    if (comparingThisPress) isComparingOriginal = false

                                    // Double-tap toggles 1x <-> 2.5x zoom seamlessly in any photo mode
                                    if (!multiTouch && !movedFar && !comparingThisPress && !eraserMode && !inCropMode) {
                                        val now = android.os.SystemClock.uptimeMillis()
                                        if (now - lastTapMs < 280L) {
                                            if (viewerScale > 1.2f) {
                                                viewerScale = 1f
                                                viewerOffset = Offset.Zero
                                            } else {
                                                viewerScale = 2.5f
                                                val rel = firstDown.position - centerPt
                                                viewerOffset = clampViewerOffset(-rel * 1.5f, 2.5f, viewportSize)
                                            }
                                            lastTapMs = 0L
                                        } else {
                                            lastTapMs = now
                                        }
                                    }
                                    break
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
            if (currentItem.isVideo) {
                InAppVideoPlayer(
                    videoUri = currentItem.uri,
                    modifier = Modifier.fillMaxSize(),
                    asHeicFrameGrab = asHeicFrameGrab,
                    onSavedToGallery = { _, isVideo ->
                        onSavedToGallery(
                            if (isVideo) "Saved trimmed MP4 clip to Movies/hkmtech"
                            else "Saved video frame to Pictures/hkmtech"
                        )
                    }
                )
            } else {
                val shownBitmap = if (isComparingOriginal) sourceBitmap else displayBitmap

                // Pinch-zoom & pan wrapper applied uniformly to every effect, cutout, filter, wipe, eraser & crop overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = viewerScale
                            scaleY = viewerScale
                            translationX = viewerOffset.x
                            translationY = viewerOffset.y
                        }
                ) {
                    // Checkerboard backdrop for Transparent Sticker PNG mode
                    if (cutoutEffect == CutoutEffect.TRANSPARENT_STICKER && !isComparingOriginal) {
                        CheckerboardBackground(modifier = Modifier.fillMaxSize())
                    }

                    if (shownBitmap != null) {
                        Image(
                            bitmap = shownBitmap.asImageBitmap(),
                            contentDescription = "Edited photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (splitCompareActive && !eraserMode && !isComparingOriginal && sourceBitmap != null) {
                            Image(
                                bitmap = sourceBitmap!!.asImageBitmap(),
                                contentDescription = "Original before wipe",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        clipRect(right = size.width * splitFraction) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                            )
                            Box(modifier = Modifier.fillMaxSize()) {
                                val lineX = (viewportSize.width * splitFraction).roundToInt()
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(lineX - 2, 0) }
                                        .width(2.dp)
                                        .fillMaxHeight()
                                        .background(LuminaCyan)
                                )
                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(lineX - 15, (viewportSize.height / 2) - 15) }
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(LuminaCyan),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Compare,
                                        contentDescription = "Drag Wipe",
                                        tint = Color(0xFF04131E),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(
                                    text = "BEFORE",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0x99000000))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                                Text(
                                    text = "AFTER • Save B|A",
                                    color = LuminaCyan,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xCC06131E))
                                        .border(1.dp, LuminaCyan.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                        .clickable {
                                            val beforeBmp = sourceBitmap ?: return@clickable
                                            val afterBmp = displayBitmap ?: beforeBmp
                                            scope.launch {
                                                val card = withContext(Dispatchers.Default) {
                                                    CreatorProEngine.composeBeforeAfterCard(beforeBmp, afterBmp)
                                                }
                                                val savedUri = photoAiProcessor.saveBitmapToGallery(card, isPng = false)
                                                onSavedToGallery(
                                                    if (savedUri != null) "Saved Before/After comparison card to Pictures/hkmtech"
                                                    else "Failed to save comparison card"
                                                )
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Selective Radial / Linear Mask Visual Guide when editing Mask
                        if (activeDeckTab == "adjust" && selectedAdjustParam == "mask" && colorTune.maskType != SelectiveMaskType.OFF) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val cPt = mapNormalizedBitmapToViewport(
                                    PointF(colorTune.maskCenterX, colorTune.maskCenterY),
                                    viewportSize,
                                    shownBitmap.width,
                                    shownBitmap.height
                                )
                                val imgTL = mapNormalizedBitmapToViewport(PointF(0f, 0f), viewportSize, shownBitmap.width, shownBitmap.height)
                                val imgBR = mapNormalizedBitmapToViewport(PointF(1f, 1f), viewportSize, shownBitmap.width, shownBitmap.height)
                                val drawnW = (imgBR.x - imgTL.x).coerceAtLeast(1f)
                                val drawnH = (imgBR.y - imgTL.y).coerceAtLeast(1f)
                                val maskColor = if (colorTune.maskInvert) LuminaAmber else LuminaCyan
                                if (colorTune.maskType == SelectiveMaskType.RADIAL) {
                                    val rw = colorTune.maskRadiusX * drawnW * 2f
                                    val rh = colorTune.maskRadiusY * drawnH * 2f
                                    drawOval(
                                        color = maskColor.copy(alpha = 0.78f),
                                        topLeft = Offset(cPt.x - rw * 0.5f, cPt.y - rh * 0.5f),
                                        size = Size(rw, rh),
                                        style = Stroke(width = 2.dp.toPx())
                                    )
                                } else {
                                    val rad = Math.toRadians(colorTune.maskAngleDeg.toDouble())
                                    val dx = cos(rad).toFloat() * drawnW
                                    val dy = sin(rad).toFloat() * drawnH
                                    drawLine(
                                        color = maskColor.copy(alpha = 0.85f),
                                        start = Offset(cPt.x - dx, cPt.y - dy),
                                        end = Offset(cPt.x + dx, cPt.y + dy),
                                        strokeWidth = 2.dp.toPx()
                                    )
                                }
                                drawCircle(maskColor, radius = 6.dp.toPx(), center = cPt)
                            }
                        }

                        if (eraserMode && (eraserStrokes.isNotEmpty() || activeStroke.isNotEmpty())) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val allStrokes = eraserStrokes + listOfNotNull(activeStroke.takeIf { it.isNotEmpty() })
                                val fitScale = minOf(
                                    size.width / shownBitmap.width.coerceAtLeast(1),
                                    size.height / shownBitmap.height.coerceAtLeast(1)
                                )
                                val drawnMin = minOf(shownBitmap.width * fitScale, shownBitmap.height * fitScale)
                                val strokePx = (eraserBrushFraction * 2f * drawnMin).coerceAtLeast(10f)
                                allStrokes.forEach { stroke ->
                                    val path = Path()
                                    stroke.forEachIndexed { i, pt ->
                                        val vp = mapNormalizedBitmapToViewport(pt, viewportSize, shownBitmap.width, shownBitmap.height)
                                        if (i == 0) path.moveTo(vp.x, vp.y) else path.lineTo(vp.x, vp.y)
                                    }
                                    if (stroke.size == 1) {
                                        val vp = mapNormalizedBitmapToViewport(stroke.first(), viewportSize, shownBitmap.width, shownBitmap.height)
                                        drawCircle(
                                            color = LuminaCoral.copy(alpha = 0.60f),
                                            radius = strokePx / 2f,
                                            center = vp
                                        )
                                    } else {
                                        drawPath(
                                            path = path,
                                            color = LuminaCoral.copy(alpha = 0.60f),
                                            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                        )
                                    }
                                }
                            }
                        }

                        // Interactive Crop Box (4 Corners + 4 Edge Handles) OR Distort Quad Perspective Mesh
                        if (activeDeckTab == "crop") {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                if (cropEditMode == "distort") {
                                    val tl = mapNormalizedBitmapToViewport(PointF(distortQuad.tlX, distortQuad.tlY), viewportSize, shownBitmap.width, shownBitmap.height)
                                    val tr = mapNormalizedBitmapToViewport(PointF(distortQuad.trX, distortQuad.trY), viewportSize, shownBitmap.width, shownBitmap.height)
                                    val bl = mapNormalizedBitmapToViewport(PointF(distortQuad.blX, distortQuad.blY), viewportSize, shownBitmap.width, shownBitmap.height)
                                    val br = mapNormalizedBitmapToViewport(PointF(distortQuad.brX, distortQuad.brY), viewportSize, shownBitmap.width, shownBitmap.height)

                                    fun lerpPt(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                                    for (k in 1..2) {
                                        val t = k / 3f
                                        drawLine(Color.White.copy(alpha = 0.42f), lerpPt(tl, tr, t), lerpPt(bl, br, t), strokeWidth = 1.dp.toPx())
                                        drawLine(Color.White.copy(alpha = 0.42f), lerpPt(tl, bl, t), lerpPt(tr, br, t), strokeWidth = 1.dp.toPx())
                                    }

                                    val qPath = Path().apply {
                                        moveTo(tl.x, tl.y)
                                        lineTo(tr.x, tr.y)
                                        lineTo(br.x, br.y)
                                        lineTo(bl.x, bl.y)
                                        close()
                                    }
                                    drawPath(qPath, color = LuminaAmber, style = Stroke(width = 2.2.dp.toPx() / viewerScale.coerceAtLeast(1f)))
                                    val dKnobR = (8.dp.toPx() / viewerScale).coerceAtLeast(5f)
                                    listOf(tl, tr, bl, br).forEach { corner ->
                                        drawCircle(LuminaAmber, radius = dKnobR, center = corner)
                                        drawCircle(Color.White, radius = dKnobR * 0.42f, center = corner)
                                    }
                                } else {
                                    val tl = mapNormalizedBitmapToViewport(PointF(cropLeft, cropTop), viewportSize, shownBitmap.width, shownBitmap.height)
                                    val br = mapNormalizedBitmapToViewport(PointF(cropRight, cropBottom), viewportSize, shownBitmap.width, shownBitmap.height)
                                    val imgTL = mapNormalizedBitmapToViewport(PointF(0f, 0f), viewportSize, shownBitmap.width, shownBitmap.height)
                                    val imgBR = mapNormalizedBitmapToViewport(PointF(1f, 1f), viewportSize, shownBitmap.width, shownBitmap.height)

                                    val scrim = Color(0x99000000)
                                    // Top, Bottom, Left, Right darkened bands outside active crop box
                                    if (tl.y > imgTL.y) {
                                        drawRect(scrim, topLeft = imgTL, size = Size(imgBR.x - imgTL.x, tl.y - imgTL.y))
                                    }
                                    if (br.y < imgBR.y) {
                                        drawRect(scrim, topLeft = Offset(imgTL.x, br.y), size = Size(imgBR.x - imgTL.x, imgBR.y - br.y))
                                    }
                                    if (tl.x > imgTL.x) {
                                        drawRect(scrim, topLeft = Offset(imgTL.x, tl.y), size = Size(tl.x - imgTL.x, br.y - tl.y))
                                    }
                                    if (br.x < imgBR.x) {
                                        drawRect(scrim, topLeft = Offset(br.x, tl.y), size = Size(imgBR.x - br.x, br.y - tl.y))
                                    }

                                    val boxW = (br.x - tl.x).coerceAtLeast(1f)
                                    val boxH = (br.y - tl.y).coerceAtLeast(1f)
                                    val guideColor = Color.White.copy(alpha = 0.36f)
                                    val guideStroke = 1.dp.toPx()
                                    when (editorCropGrid) {
                                        GridMode.RULE_OF_THIRDS -> {
                                            for (k in 1..2) {
                                                val gx = tl.x + boxW * (k / 3f)
                                                val gy = tl.y + boxH * (k / 3f)
                                                drawLine(guideColor, Offset(gx, tl.y), Offset(gx, br.y), strokeWidth = guideStroke)
                                                drawLine(guideColor, Offset(tl.x, gy), Offset(br.x, gy), strokeWidth = guideStroke)
                                            }
                                        }
                                        GridMode.GOLDEN_RATIO -> {
                                            listOf(0.382f, 0.618f).forEach { r ->
                                                val gx = tl.x + boxW * r
                                                val gy = tl.y + boxH * r
                                                drawLine(guideColor, Offset(gx, tl.y), Offset(gx, br.y), strokeWidth = guideStroke)
                                                drawLine(guideColor, Offset(tl.x, gy), Offset(br.x, gy), strokeWidth = guideStroke)
                                            }
                                        }
                                        GridMode.FIBONACCI_SPIRAL -> {
                                            val phi = 0.618f
                                            drawLine(guideColor, Offset(tl.x + boxW * phi, tl.y), Offset(tl.x + boxW * phi, br.y), strokeWidth = guideStroke)
                                            drawLine(guideColor, Offset(tl.x + boxW * phi, tl.y + boxH * phi), Offset(br.x, tl.y + boxH * phi), strokeWidth = guideStroke)
                                            drawArc(
                                                color = LuminaCyan.copy(alpha = 0.48f),
                                                startAngle = 180f,
                                                sweepAngle = 90f,
                                                useCenter = false,
                                                topLeft = tl,
                                                size = Size(boxW * phi * 2f, boxH * 2f),
                                                style = Stroke(width = 1.4.dp.toPx())
                                            )
                                        }
                                        GridMode.GOLDEN_TRIANGLE -> {
                                            drawLine(guideColor, Offset(tl.x, br.y), Offset(br.x, tl.y), strokeWidth = guideStroke)
                                            val denom = (boxW * boxW + boxH * boxH).coerceAtLeast(1f)
                                            val t1 = (boxH * boxH) / denom
                                            drawLine(guideColor, tl, Offset(tl.x + t1 * boxW, tl.y + boxH * (1f - t1)), strokeWidth = guideStroke)
                                            val t2 = (boxW * boxW) / denom
                                            drawLine(guideColor, br, Offset(tl.x + t2 * boxW, tl.y + boxH * (1f - t2)), strokeWidth = guideStroke)
                                        }
                                        GridMode.DIAGONAL -> {
                                            drawLine(guideColor, tl, br, strokeWidth = guideStroke)
                                            drawLine(guideColor, Offset(br.x, tl.y), Offset(tl.x, br.y), strokeWidth = guideStroke)
                                        }
                                        GridMode.NONE -> Unit
                                    }
                                    // Crop Box Frame
                                    drawRect(
                                        color = Color.White,
                                        topLeft = tl,
                                        size = Size(boxW, boxH),
                                        style = Stroke(width = 1.8.dp.toPx())
                                    )
                                    val arm = (20.dp.toPx() / viewerScale).coerceIn(10f, minOf(boxW, boxH) * 0.35f)
                                    val strokeW = (3.4.dp.toPx() / viewerScale).coerceAtLeast(2f)
                                    val knobR = (6.5.dp.toPx() / viewerScale).coerceAtLeast(4f)
                                    val tr = Offset(br.x, tl.y)
                                    val bl = Offset(tl.x, br.y)
                                    val handleAccent = if (cropRatio == CropRatioPreset.FREE) LuminaEmerald else LuminaCyan

                                    // 4 Corners
                                    drawLine(handleAccent, tl, Offset(tl.x + arm, tl.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawLine(handleAccent, tl, Offset(tl.x, tl.y + arm), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawCircle(handleAccent, radius = knobR, center = tl)
                                    drawLine(handleAccent, tr, Offset(tr.x - arm, tr.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawLine(handleAccent, tr, Offset(tr.x, tr.y + arm), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawCircle(handleAccent, radius = knobR, center = tr)
                                    drawLine(handleAccent, bl, Offset(bl.x + arm, bl.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawLine(handleAccent, bl, Offset(bl.x, bl.y - arm), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawCircle(handleAccent, radius = knobR, center = bl)
                                    drawLine(handleAccent, br, Offset(br.x - arm, br.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawLine(handleAccent, br, Offset(br.x, br.y - arm), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawCircle(handleAccent, radius = knobR, center = br)

                                    // 4 Side Midpoint Bars for free/ratio edge dragging
                                    val edgeHalf = (12.dp.toPx() / viewerScale).coerceIn(6f, minOf(boxW, boxH) * 0.22f)
                                    val midX = (tl.x + br.x) * 0.5f
                                    val midY = (tl.y + br.y) * 0.5f
                                    drawLine(handleAccent, Offset(midX - edgeHalf, tl.y), Offset(midX + edgeHalf, tl.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawLine(handleAccent, Offset(midX - edgeHalf, br.y), Offset(midX + edgeHalf, br.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawLine(handleAccent, Offset(tl.x, midY - edgeHalf), Offset(tl.x, midY + edgeHalf), strokeWidth = strokeW, cap = StrokeCap.Round)
                                    drawLine(handleAccent, Offset(br.x, midY - edgeHalf), Offset(br.x, midY + edgeHalf), strokeWidth = strokeW, cap = StrokeCap.Round)
                                }
                            }
                        }
                    }
                }

                // Zoom Level Reset Pill (visible whenever user pinches or double-taps to zoom)
                if (viewerScale > 1.05f) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .clickable {
                                viewerScale = 1f
                                viewerOffset = Offset.Zero
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xBB070B14)
                    ) {
                        Text(
                            text = "${String.format("%.1fx", viewerScale)} • Reset",
                            color = LuminaCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                // Live Crop Dimensions Pill when dragging 4 corners
                if (activeDeckTab == "crop" && shownBitmap != null) {
                    val pxBox = CreatorProEngine.computeCropPixelsRect(
                        shownBitmap.width,
                        shownBitmap.height,
                        cropLeft,
                        cropTop,
                        cropRight,
                        cropBottom
                    )
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xBB070B14)
                    ) {
                        Text(
                            text = if (hasCropApplied) "Drag corners • ${pxBox[2]}×${pxBox[3]}" else "Drag 4 corners to crop",
                            color = LuminaEmerald,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                if (isProcessing) {
                    CircularProgressIndicator(
                        color = LuminaCyan,
                        modifier = Modifier.size(36.dp)
                    )
                }

                editorNotice?.let { notice ->
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(12.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xCC111827)
                    ) {
                        Text(
                            text = notice,
                            color = LuminaAmber,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }

                if (isComparingOriginal) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = Color.Black.copy(alpha = 0.72f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Compare, null, tint = LuminaAmber, modifier = Modifier.size(14.dp))
                            Text("Original", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // AI Caption & Tags Banner
        if (!currentItem.isVideo && !aiCaption.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable { showAskAiSheet = true },
                shape = RoundedCornerShape(16.dp),
                color = StudioSurfaceVariant
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = LuminaCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = aiCaption!!,
                            color = Color.White,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Ask AI",
                            color = LuminaCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (aiTags.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            aiTags.forEach { tag ->
                                Text(
                                    text = "#$tag",
                                    color = LuminaViolet,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(LuminaViolet.copy(alpha = 0.16f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Editing Controls Deck
        if (!currentItem.isVideo) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // AI Subject Cutout + Auto-Enhance Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorChip(
                        label = "AI Enhance",
                        icon = Icons.Rounded.AutoFixHigh,
                        selected = autoEnhance,
                        accent = LuminaAmber,
                        onClick = {
                            pushUndoSnapshot()
                            autoEnhance = !autoEnhance
                        }
                    )
                    EditorChip(
                        label = "Magic Eraser",
                        icon = Icons.Rounded.AutoFixHigh,
                        selected = eraserMode,
                        accent = LuminaCoral,
                        onClick = { eraserMode = !eraserMode }
                    )
                    EditorChip(
                        label = "Face Morph",
                        icon = Icons.Rounded.FaceRetouchingNatural,
                        selected = false,
                        accent = LuminaViolet,
                        onClick = { onOpenFaceMorph(currentItem.uri) }
                    )
                    EditorChip(
                        label = "Copy Edits",
                        icon = Icons.Rounded.ContentCopy,
                        selected = copiedEdits != null,
                        accent = LuminaCyan,
                        onClick = {
                            copiedEdits = CopiedEditorEdits(
                                autoEnhance = autoEnhance,
                                filterPreset = filterPreset,
                                colorTune = colorTune,
                                watermarkStyle = watermarkStyle,
                                skyStyle = skyStyle,
                                skyRelightStrength = skyRelightStrength
                            )
                            editorNotice = "Copied edits to clipboard"
                        }
                    )
                    if (copiedEdits != null) {
                        EditorChip(
                            label = "Paste",
                            icon = Icons.Rounded.ContentPaste,
                            selected = false,
                            accent = LuminaEmerald,
                            onClick = {
                                val c = copiedEdits ?: return@EditorChip
                                pushUndoSnapshot("Paste Edits")
                                autoEnhance = c.autoEnhance
                                filterPreset = c.filterPreset
                                colorTune = c.colorTune
                                watermarkStyle = c.watermarkStyle
                                skyStyle = c.skyStyle
                                skyRelightStrength = c.skyRelightStrength
                                editorNotice = "Pasted edits onto photo"
                            }
                        )
                    }
                    val photoSiblings = recentMedia.filter { !it.isVideo && it.uri != currentItem.uri }.take(5)
                    if (photoSiblings.isNotEmpty() && (!colorTune.isNeutral || filterPreset != FilterPreset.NONE || autoEnhance || skyStyle != SkyStyle.OFF)) {
                        EditorChip(
                            label = "Batch (${photoSiblings.size})",
                            icon = Icons.Rounded.Layers,
                            selected = false,
                            accent = LuminaAmber,
                            onClick = {
                                scope.launch {
                                    isProcessing = true
                                    var savedCount = 0
                                    val srcEdits = CopiedEditorEdits(
                                        autoEnhance = autoEnhance,
                                        filterPreset = filterPreset,
                                        colorTune = colorTune,
                                        watermarkStyle = watermarkStyle,
                                        skyStyle = skyStyle,
                                        skyRelightStrength = skyRelightStrength
                                    )
                                    photoSiblings.forEach { target ->
                                        val loaded = photoAiProcessor.loadBitmapFromUri(target.uri, maxDim = 2048)
                                        if (loaded != null) {
                                            val (outBmp, _) = photoAiProcessor.applyEffectsPipeline(
                                                source = loaded,
                                                autoEnhance = srcEdits.autoEnhance,
                                                filterPreset = srcEdits.filterPreset,
                                                cutoutEffect = CutoutEffect.NONE,
                                                bokehStrength = bokehStrength,
                                                cachedMask = null,
                                                customLut = customCubeLut,
                                                skyStyle = srcEdits.skyStyle,
                                                skyRelightStrength = srcEdits.skyRelightStrength,
                                                colorTune = srcEdits.colorTune,
                                                watermarkStyle = srcEdits.watermarkStyle,
                                                watermarkTagline = defaultWatermarkTagline
                                            )
                                            if (photoAiProcessor.saveBitmapToGallery(outBmp, isPng = false) != null) {
                                                savedCount++
                                            }
                                        }
                                    }
                                    isProcessing = false
                                    onSavedToGallery("Batch applied edits to $savedCount photo(s)")
                                }
                            }
                        )
                    }
                    CutoutEffect.entries.forEach { effect ->
                        EditorChip(
                            label = effect.label,
                            icon = if (effect != CutoutEffect.NONE) Icons.Rounded.ContentCut else null,
                            selected = cutoutEffect == effect,
                            accent = LuminaCyan,
                            onClick = {
                                if (effect == CutoutEffect.BG_CUSTOM) {
                                    customBgPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                } else {
                                    if (cutoutEffect != effect) {
                                        pushUndoSnapshot()
                                        cutoutEffect = effect
                                    }
                                }
                            }
                        )
                    }
                }

                AnimatedVisibility(visible = eraserMode) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Brush",
                                color = LuminaCoral,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Slider(
                                value = eraserBrushFraction,
                                onValueChange = { eraserBrushFraction = it },
                                valueRange = 0.018f..0.072f,
                                colors = SliderDefaults.colors(
                                    thumbColor = LuminaCoral,
                                    activeTrackColor = LuminaCoral
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            if (undoStack.isNotEmpty()) {
                                EditorChip(
                                    label = "Undo",
                                    icon = null,
                                    selected = false,
                                    accent = LuminaAmber,
                                    onClick = { performUndo() }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (eraserStrokes.isEmpty()) "Tap or paint over object to erase" else "${eraserStrokes.size} stroke(s) marked",
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (eraserStrokes.isNotEmpty()) {
                                EditorChip(
                                    label = "Clear",
                                    icon = null,
                                    selected = false,
                                    accent = Color.White,
                                    onClick = {
                                        pushUndoSnapshot()
                                        eraserStrokes = emptyList()
                                    }
                                )
                                EditorChip(
                                    label = "Erase Object",
                                    icon = Icons.Rounded.AutoFixHigh,
                                    selected = true,
                                    accent = LuminaCoral,
                                    onClick = {
                                        val base = sourceBitmap ?: displayBitmap ?: return@EditorChip
                                        val strokes = eraserStrokes
                                        val brush = eraserBrushFraction
                                        scope.launch {
                                            isProcessing = true
                                            pushUndoSnapshot()
                                            val inpainted = ComputationalPhotoEngine.inpaintNormalizedStrokes(
                                                source = base,
                                                strokes = strokes,
                                                brushRadiusFraction = brush
                                            )
                                            cachedSubjectMask = null
                                            sourceBitmap = inpainted
                                            displayBitmap = inpainted
                                            eraserStrokes = emptyList()
                                            editorNotice = "Object removed! Tap Save to keep in gallery"
                                            isProcessing = false
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(visible = cutoutEffect == CutoutEffect.BOKEH_BLUR) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Bokeh f/${String.format("%.1f", 1.4f + (1f - bokehStrength) * 8f)}",
                            color = LuminaCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(86.dp)
                        )
                        Slider(
                            value = bokehStrength,
                            onValueChange = {
                                if (sliderUndoArmed) {
                                    pushUndoSnapshot()
                                    sliderUndoArmed = false
                                }
                                bokehStrength = it
                            },
                            onValueChangeFinished = { sliderUndoArmed = true },
                            colors = SliderDefaults.colors(
                                thumbColor = LuminaCyan,
                                activeTrackColor = LuminaCyan
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Editor Deck Tabs (Filters / Adjust / Crop & Stamp / Looks)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorChip(
                        label = "Filters",
                        icon = null,
                        selected = activeDeckTab == "filters",
                        accent = LuminaViolet,
                        onClick = { activeDeckTab = "filters" }
                    )
                    EditorChip(
                        label = if (colorTune.isNeutral) "Adjust" else "Adjust *",
                        icon = Icons.Rounded.Tune,
                        selected = activeDeckTab == "adjust",
                        accent = LuminaCyan,
                        onClick = { activeDeckTab = "adjust" }
                    )
                    EditorChip(
                        label = if (skyStyle == SkyStyle.OFF) "Sky" else "Sky *",
                        icon = Icons.Rounded.Cloud,
                        selected = activeDeckTab == "sky",
                        accent = LuminaCyan,
                        onClick = { activeDeckTab = "sky" }
                    )
                    EditorChip(
                        label = if (doubleExposureBitmap != null && doubleExposureOpacity > 0.01f) "Blend *" else "Blend",
                        icon = Icons.Rounded.Layers,
                        selected = activeDeckTab == "blend",
                        accent = LuminaViolet,
                        onClick = { activeDeckTab = "blend" }
                    )
                    EditorChip(
                        label = "Crop & Stamp",
                        icon = Icons.Rounded.Crop,
                        selected = activeDeckTab == "crop",
                        accent = LuminaEmerald,
                        onClick = { activeDeckTab = "crop" }
                    )
                    EditorChip(
                        label = if (galleryFrameStyle != GalleryFrameStyle.NONE || privacyRedactEnabled) "Studio *" else "Studio",
                        icon = Icons.Rounded.AutoFixHigh,
                        selected = activeDeckTab == "studio",
                        accent = LuminaAmber,
                        onClick = { activeDeckTab = "studio" }
                    )
                    EditorChip(
                        label = "Looks (${lookRecipes.size})",
                        icon = Icons.Rounded.BookmarkAdd,
                        selected = activeDeckTab == "looks",
                        accent = LuminaAmber,
                        onClick = { activeDeckTab = "looks" }
                    )
                }

                when (activeDeckTab) {
                    "filters" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterPreset.entries.forEach { preset ->
                                if (preset == FilterPreset.CUSTOM_LUT && customCubeLut == null) return@forEach
                                val selected = preset == filterPreset
                                Text(
                                    text = if (preset == FilterPreset.CUSTOM_LUT) (customCubeLut?.name ?: preset.label) else preset.label,
                                    color = if (selected) Color(0xFF07121E) else Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) LuminaViolet else StudioSurfaceVariant)
                                        .clickable {
                                            if (filterPreset != preset) {
                                                pushUndoSnapshot()
                                                filterPreset = preset
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    "adjust" -> {
                        EditorAdjustDeckPanel(
                            colorTune = colorTune,
                            curveHistogram = curveHistogram,
                            selectedAdjustParam = selectedAdjustParam,
                            selectedCurveChannel = selectedCurveChannel,
                            selectedCurveNodeIndex = selectedCurveNodeIndex,
                            selectedHslBandIndex = selectedHslBandIndex,
                            selectedHslChannel = selectedHslChannel,
                            selectedDispersionParam = selectedDispersionParam,
                            selectedSplitZone = selectedSplitZone,
                            selectedMaskParam = selectedMaskParam,
                            onSelectAdjustParam = { selectedAdjustParam = it },
                            onSelectCurveChannel = { selectedCurveChannel = it },
                            onSelectCurveNodeIndex = { selectedCurveNodeIndex = it },
                            onSelectHslBandIndex = { selectedHslBandIndex = it },
                            onSelectHslChannel = { selectedHslChannel = it },
                            onSelectDispersionParam = { selectedDispersionParam = it },
                            onSelectSplitZone = { selectedSplitZone = it },
                            onSelectMaskParam = { selectedMaskParam = it },
                            onPushUndo = { lbl -> pushUndoSnapshot(lbl) },
                            onUpdateColorTune = { updated -> colorTune = updated }
                        )
                    }

                    "sky" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SkyStyle.entries.forEach { st ->
                                val sel = skyStyle == st
                                EditorChip(
                                    label = st.label,
                                    icon = if (st != SkyStyle.OFF) Icons.Rounded.Cloud else null,
                                    selected = sel,
                                    accent = LuminaCyan,
                                    onClick = {
                                        if (skyStyle != st) {
                                            pushUndoSnapshot("Sky: ${st.label}")
                                            skyStyle = st
                                        }
                                    }
                                )
                            }
                        }
                        if (skyStyle != SkyStyle.OFF) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Relight ${(skyRelightStrength * 100).roundToInt()}%",
                                    color = LuminaCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(74.dp)
                                )
                                Slider(
                                    value = skyRelightStrength,
                                    onValueChange = {
                                        if (sliderUndoArmed) {
                                            pushUndoSnapshot("Sky Relight")
                                            sliderUndoArmed = false
                                        }
                                        skyRelightStrength = it
                                    },
                                    onValueChangeFinished = { sliderUndoArmed = true },
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = LuminaCyan,
                                        activeTrackColor = LuminaCyan
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    "blend" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorChip(
                                label = if (doubleExposureBitmap == null) "Pick 2nd Photo" else "Change Photo",
                                icon = Icons.Rounded.Layers,
                                selected = doubleExposureBitmap != null,
                                accent = LuminaViolet,
                                onClick = {
                                    doubleExposurePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            )
                            DoubleExposureBlendMode.entries.forEach { bm ->
                                EditorChip(
                                    label = bm.label,
                                    icon = null,
                                    selected = doubleExposureBlend == bm,
                                    accent = LuminaCyan,
                                    onClick = {
                                        if (doubleExposureBlend != bm) {
                                            pushUndoSnapshot("Blend: ${bm.label}")
                                            doubleExposureBlend = bm
                                        }
                                    }
                                )
                            }
                            if (doubleExposureBitmap != null) {
                                EditorChip(
                                    label = "Clear",
                                    icon = null,
                                    selected = false,
                                    accent = LuminaCoral,
                                    onClick = {
                                        pushUndoSnapshot("Clear Blend")
                                        doubleExposureBitmap = null
                                        doubleExposureOpacity = 0f
                                    }
                                )
                            }
                        }
                        if (doubleExposureBitmap != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Mix ${(doubleExposureOpacity * 100).roundToInt()}%",
                                    color = LuminaViolet,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.width(62.dp)
                                )
                                Slider(
                                    value = doubleExposureOpacity,
                                    onValueChange = {
                                        if (sliderUndoArmed) {
                                            pushUndoSnapshot("Double Exposure Mix")
                                            sliderUndoArmed = false
                                        }
                                        doubleExposureOpacity = it
                                    },
                                    onValueChangeFinished = { sliderUndoArmed = true },
                                    valueRange = 0f..1f,
                                    colors = SliderDefaults.colors(
                                        thumbColor = LuminaViolet,
                                        activeTrackColor = LuminaViolet
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${String.format("%.1fx", doubleExposureScale)}",
                                    color = LuminaCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(StudioSurfaceVariant)
                                        .clickable {
                                            pushUndoSnapshot("Blend Scale")
                                            doubleExposureScale = when {
                                                doubleExposureScale < 1.15f -> 1.3f
                                                doubleExposureScale < 1.5f -> 1.7f
                                                else -> 1.0f
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    "crop" -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorChip(
                                label = "Apply Crop",
                                icon = Icons.Rounded.Crop,
                                selected = true,
                                accent = LuminaCyan,
                                onClick = {
                                    cropEditMode = "crop"
                                    activeDeckTab = "filters"
                                    editorNotice = "Crop & distort applied"
                                }
                            )
                            EditorChip(
                                label = if (!distortQuad.isIdentity) "Distort*" else "Distort",
                                icon = Icons.Rounded.Transform,
                                selected = cropEditMode == "distort",
                                accent = LuminaAmber,
                                onClick = {
                                    cropEditMode = if (cropEditMode == "distort") "crop" else "distort"
                                    if (cropEditMode == "distort") {
                                        editorNotice = "Drag any corner to free-distort perspective"
                                    }
                                }
                            )
                            EditorChip(
                                label = if (rotate90Steps == 0) "Rotate 90°" else "90° (${rotate90Steps * 90}°)",
                                icon = Icons.Rounded.Rotate90DegreesCw,
                                selected = rotate90Steps != 0,
                                accent = LuminaCyan,
                                onClick = {
                                    pushUndoSnapshot()
                                    rotate90Steps = (rotate90Steps + 1) % 4
                                    if (flipHorizontal != flipVertical) {
                                        val tmpFlip = flipHorizontal
                                        flipHorizontal = flipVertical
                                        flipVertical = tmpFlip
                                    }
                                    cropRatio = CropRatioPreset.ORIGINAL
                                    cropLeft = 0f; cropTop = 0f; cropRight = 1f; cropBottom = 1f
                                }
                            )
                            EditorChip(
                                label = "Flip H",
                                icon = Icons.Rounded.Flip,
                                selected = flipHorizontal,
                                accent = LuminaCyan,
                                onClick = {
                                    pushUndoSnapshot()
                                    flipHorizontal = !flipHorizontal
                                }
                            )
                            EditorChip(
                                label = "Flip V",
                                icon = Icons.Rounded.SwapVert,
                                selected = flipVertical,
                                accent = LuminaCyan,
                                onClick = {
                                    pushUndoSnapshot()
                                    flipVertical = !flipVertical
                                }
                            )
                            CropRatioPreset.entries.forEach { preset ->
                                EditorChip(
                                    label = preset.label,
                                    icon = if (preset == CropRatioPreset.FREE) Icons.Rounded.CropFree else null,
                                    selected = cropEditMode == "crop" && cropRatio == preset,
                                    accent = LuminaEmerald,
                                    onClick = {
                                        pushUndoSnapshot()
                                        cropEditMode = "crop"
                                        cropRatio = preset
                                        if (preset == CropRatioPreset.FREE) {
                                            editorNotice = "Free edit: drag any corner or side freely"
                                        } else {
                                            val bmp = displayBitmap ?: sourceBitmap
                                            if (bmp != null) {
                                                val box = CreatorProEngine.computeAspectLockedNormalizedRect(bmp.width, bmp.height, preset.ratio)
                                                cropLeft = box[0]
                                                cropTop = box[1]
                                                cropRight = box[2]
                                                cropBottom = box[3]
                                            }
                                        }
                                    }
                                )
                            }
                            EditorChip(
                                label = "Grid ${editorCropGrid.label}",
                                icon = Icons.Rounded.GridOn,
                                selected = editorCropGrid != GridMode.NONE,
                                accent = LuminaCyan,
                                onClick = {
                                    val grids = GridMode.entries
                                    editorCropGrid = grids[(editorCropGrid.ordinal + 1) % grids.size]
                                }
                            )
                            EditorChip(
                                label = "Auto-Level ${String.format("%+.1f°", -currentItem.rollDegAtCapture)}",
                                icon = null,
                                selected = abs(straightenAngleDeg) > 0.1f,
                                accent = LuminaCyan,
                                onClick = {
                                    pushUndoSnapshot()
                                    val target = (-currentItem.rollDegAtCapture).coerceIn(-45f, 45f)
                                    straightenAngleDeg = if (abs(straightenAngleDeg - target) < 0.2f) 0f else target
                                }
                            )
                            EditorChip(
                                label = "Reset",
                                icon = null,
                                selected = false,
                                accent = LuminaCoral,
                                onClick = {
                                    pushUndoSnapshot()
                                    cropEditMode = "crop"
                                    cropRatio = CropRatioPreset.ORIGINAL
                                    cropLeft = 0f; cropTop = 0f; cropRight = 1f; cropBottom = 1f
                                    rotate90Steps = 0
                                    flipHorizontal = false
                                    flipVertical = false
                                    straightenAngleDeg = 0f
                                    tiltHorizontalDeg = 0f
                                    tiltVerticalDeg = 0f
                                    distortQuad = DistortQuad()
                                }
                            )
                            WatermarkStyle.entries.forEach { style ->
                                EditorChip(
                                    label = style.label,
                                    icon = Icons.Rounded.BrandingWatermark,
                                    selected = watermarkStyle == style,
                                    accent = LuminaAmber,
                                    onClick = {
                                        if (watermarkStyle != style) {
                                            pushUndoSnapshot()
                                            watermarkStyle = style
                                        }
                                    }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val angleModes = listOf(
                                Triple("rotate", "Angle", straightenAngleDeg),
                                Triple("horizontal", "Horiz Tilt", tiltHorizontalDeg),
                                Triple("vertical", "Vert Tilt", tiltVerticalDeg)
                            )
                            angleModes.forEach { (key, label, value) ->
                                val active = selectedCropTransformAxis == key
                                val nonZero = abs(value) >= 0.05f
                                EditorChip(
                                    label = if (nonZero) "$label ${String.format("%+.1f°", value)}" else label,
                                    icon = when (key) {
                                        "horizontal" -> Icons.Rounded.SwapHoriz
                                        "vertical" -> Icons.Rounded.SwapVert
                                        else -> Icons.Rounded.Rotate90DegreesCw
                                    },
                                    selected = active,
                                    accent = if (nonZero) LuminaEmerald else LuminaCyan,
                                    onClick = { selectedCropTransformAxis = key }
                                )
                            }
                        }
                        val (activeAngleValue, activeAngleRange) = when (selectedCropTransformAxis) {
                            "horizontal" -> tiltHorizontalDeg to (-35f..35f)
                            "vertical" -> tiltVerticalDeg to (-35f..35f)
                            else -> straightenAngleDeg to (-45f..45f)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = String.format("%+.1f°", activeAngleValue),
                                color = LuminaEmerald,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .width(50.dp)
                                    .clickable {
                                        if (abs(activeAngleValue) >= 0.05f) {
                                            pushUndoSnapshot()
                                            when (selectedCropTransformAxis) {
                                                "horizontal" -> tiltHorizontalDeg = 0f
                                                "vertical" -> tiltVerticalDeg = 0f
                                                else -> straightenAngleDeg = 0f
                                            }
                                        }
                                    }
                            )
                            Slider(
                                value = activeAngleValue,
                                onValueChange = { nv ->
                                    if (sliderUndoArmed) {
                                        pushUndoSnapshot()
                                        sliderUndoArmed = false
                                    }
                                    when (selectedCropTransformAxis) {
                                        "horizontal" -> tiltHorizontalDeg = nv
                                        "vertical" -> tiltVerticalDeg = nv
                                        else -> straightenAngleDeg = nv
                                    }
                                },
                                onValueChangeFinished = { sliderUndoArmed = true },
                                valueRange = activeAngleRange,
                                colors = SliderDefaults.colors(
                                    thumbColor = LuminaEmerald,
                                    activeTrackColor = LuminaEmerald
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    "studio" -> {
                        EditorProStudioDeckPanel(
                            galleryFrameStyle = galleryFrameStyle,
                            privacyRedactEnabled = privacyRedactEnabled,
                            isProcessing = isProcessing,
                            onSelectGalleryFrame = { style ->
                                if (galleryFrameStyle != style) {
                                    pushUndoSnapshot("Frame: ${style.label}")
                                    galleryFrameStyle = style
                                }
                            },
                            onTogglePrivacyRedact = {
                                pushUndoSnapshot("Privacy Blur")
                                privacyRedactEnabled = !privacyRedactEnabled
                            },
                            onPickColorMatchReference = {
                                colorMatchPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onExportCubeLut = {
                                scope.launch {
                                    isProcessing = true
                                    val lutUri = CreatorProEngine.exportCubeLutToDocuments(context, colorTune)
                                    isProcessing = false
                                    editorNotice = if (lutUri != null) {
                                        "Exported .cube LUT to Downloads/hkmtech_LUTs!"
                                    } else {
                                        "Could not export .cube LUT"
                                    }
                                }
                            },
                            onExportParallaxWiggle = {
                                val bmp = displayBitmap ?: sourceBitmap ?: return@EditorProStudioDeckPanel
                                scope.launch {
                                    isProcessing = true
                                    val mp4Uri = photoAiProcessor.exportParallaxWiggleMp4(bmp, cachedSubjectMask)
                                    isProcessing = false
                                    if (mp4Uri != null) {
                                        onSavedToGallery("Saved 3D Parallax MP4 to Movies/hkmtech!")
                                    } else {
                                        editorNotice = "3D Parallax export failed"
                                    }
                                }
                            }
                        )
                    }

                    else -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorChip(
                                label = "+ Save Look",
                                icon = Icons.Rounded.BookmarkAdd,
                                selected = true,
                                accent = LuminaAmber,
                                onClick = {
                                    lookNameDraft = ""
                                    showSaveLookDialog = true
                                }
                            )
                            if (lookRecipes.isEmpty()) {
                                Text(
                                    text = "Save filter & color adjustments into reusable 1-tap presets",
                                    color = Color.White.copy(alpha = 0.65f),
                                    fontSize = 11.sp
                                )
                            } else {
                                lookRecipes.forEach { recipe ->
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(StudioSurfaceVariant)
                                            .border(1.dp, LuminaCyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                            .clickable {
                                                pushUndoSnapshot()
                                                filterPreset = recipe.filterPreset
                                                autoEnhance = recipe.autoEnhance
                                                colorTune = recipe.tune
                                                bokehStrength = recipe.bokehStrength
                                                editorNotice = "Applied recipe: ${recipe.name}"
                                            }
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = recipe.name,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Delete recipe",
                                            tint = LuminaCoral,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable { onDeleteLookRecipe(recipe.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveLookDialog) {
        AlertDialog(
            onDismissRequest = { showSaveLookDialog = false },
            containerColor = StudioSurface,
            title = { Text("Save Look Recipe", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = lookNameDraft,
                    onValueChange = { lookNameDraft = it.take(28) },
                    singleLine = true,
                    placeholder = { Text("e.g. Moody Street, Clean Portrait") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = LuminaCyan,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveLookRecipe(lookNameDraft, filterPreset, autoEnhance, colorTune, bokehStrength)
                        showSaveLookDialog = false
                    }
                ) {
                    Text("Save", color = LuminaAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveLookDialog = false }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }

    if (showHistorySheet) {
        EditorHistoryTimelineSheet(
            undoStack = undoStack,
            redoStack = redoStack,
            currentSnapshot = captureSnapshot("Current State"),
            onJumpToIndex = { idx, timeline ->
                undoStack = timeline.take(idx)
                val target = timeline[idx]
                redoStack = timeline.drop(idx + 1).reversed()
                restoreSnapshot(target)
                editorNotice = "Jumped to: ${target.label}"
                showHistorySheet = false
            },
            onDismiss = { showHistorySheet = false }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = StudioSurface,
            title = {
                Text(
                    text = if (currentItem.isVideo) "Delete Video?" else "Delete Photo?",
                    color = Color.White
                )
            },
            text = {
                Text(
                    text = "This will permanently remove the captured file from your device gallery.",
                    color = Color.White.copy(alpha = 0.78f)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteMedia(currentItem)
                    }
                ) {
                    Text("Delete", color = LuminaCoral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }

    // Ask Gemini Nano / Vision AI Modal Sheet
    if (showAskAiSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAskAiSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = StudioSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = LuminaCyan)
                    Text(
                        text = "Ask hkmtech AI (On-Device)",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                }

                val quickPrompts = listOf(
                    "Describe this photo in detail",
                    "Read all text (OCR)",
                    "Instagram caption + hashtags",
                    "How can I improve this shot?"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPrompts.forEach { prompt ->
                        Text(
                            text = prompt,
                            color = LuminaCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(LuminaCyan.copy(alpha = 0.14f))
                                .border(1.dp, LuminaCyan.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                .clickable {
                                    val bmp = displayBitmap ?: sourceBitmap ?: return@clickable
                                    if (!isAiAnswering) {
                                        chatMessages.add(AiChatMessage(nextMsgId.getAndIncrement(), true, prompt))
                                        isAiAnswering = true
                                        scope.launch {
                                            val (ans, src) = genAiEngine.askAboutPhoto(bmp, prompt)
                                            chatMessages.add(AiChatMessage(nextMsgId.getAndIncrement(), false, ans, src))
                                            isAiAnswering = false
                                        }
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(chatMessages, key = { it.id }) { msg ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (msg.isUser) LuminaCyan.copy(alpha = 0.22f) else StudioSurfaceVariant
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(text = msg.text, color = Color.White, fontSize = 13.sp)
                                    if (!msg.isUser && msg.sourceLabel.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = msg.sourceLabel,
                                            color = LuminaCyan.copy(alpha = 0.8f),
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isAiAnswering) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Analyzing photo on-device...", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = askPromptText,
                        onValueChange = { askPromptText = it },
                        placeholder = { Text("Ask anything about this photo...", fontSize = 13.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LuminaCyan,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        enabled = askPromptText.isNotBlank() && !isAiAnswering,
                        onClick = {
                            val q = askPromptText.trim()
                            val bmp = displayBitmap ?: sourceBitmap ?: return@IconButton
                            askPromptText = ""
                            chatMessages.add(AiChatMessage(nextMsgId.getAndIncrement(), true, q))
                            isAiAnswering = true
                            scope.launch {
                                val (ans, src) = genAiEngine.askAboutPhoto(bmp, q)
                                chatMessages.add(AiChatMessage(nextMsgId.getAndIncrement(), false, ans, src))
                                isAiAnswering = false
                            }
                        },
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(LuminaCyan)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = Color(0xFF05131D)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.22f) else StudioSurfaceVariant)
            .border(
                1.dp,
                if (selected) accent else Color.White.copy(alpha = 0.12f),
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            color = if (selected) accent else Color.White,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun CheckerboardBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val tile = 16.dp.toPx()
        val cols = (size.width / tile).toInt() + 1
        val rows = (size.height / tile).toInt() + 1
        val light = Color(0xFF283042)
        val dark = Color(0xFF1A202E)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) light else dark,
                    topLeft = Offset(c * tile, r * tile),
                    size = Size(tile, tile)
                )
            }
        }
    }
}

private fun mapViewportToNormalizedBitmap(
    pos: Offset,
    viewportSize: IntSize,
    bmpW: Int,
    bmpH: Int
): PointF? {
    if (viewportSize.width <= 0 || viewportSize.height <= 0 || bmpW <= 0 || bmpH <= 0) return null
    val scale = minOf(viewportSize.width.toFloat() / bmpW, viewportSize.height.toFloat() / bmpH)
    val drawnW = bmpW * scale
    val drawnH = bmpH * scale
    val left = (viewportSize.width - drawnW) / 2f
    val top = (viewportSize.height - drawnH) / 2f
    val nx = ((pos.x - left) / drawnW).coerceIn(0f, 1f)
    val ny = ((pos.y - top) / drawnH).coerceIn(0f, 1f)
    return PointF(nx, ny)
}

private fun mapNormalizedBitmapToViewport(
    pt: PointF,
    viewportSize: IntSize,
    bmpW: Int,
    bmpH: Int
): Offset {
    val scale = minOf(viewportSize.width.toFloat() / bmpW.coerceAtLeast(1), viewportSize.height.toFloat() / bmpH.coerceAtLeast(1))
    val drawnW = bmpW * scale
    val drawnH = bmpH * scale
    val left = (viewportSize.width - drawnW) / 2f
    val top = (viewportSize.height - drawnH) / 2f
    return Offset(left + pt.x * drawnW, top + pt.y * drawnH)
}

private fun clampViewerOffset(offset: Offset, scale: Float, vpSize: IntSize): Offset {
    if (scale <= 1.02f || vpSize.width <= 0 || vpSize.height <= 0) return Offset.Zero
    val maxX = ((scale - 1f) * vpSize.width) * 0.5f
    val maxY = ((scale - 1f) * vpSize.height) * 0.5f
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

private fun screenToUnzoomed(pos: Offset, vpSize: IntSize, scale: Float, offset: Offset): Offset {
    if (scale <= 0f || vpSize.width <= 0 || vpSize.height <= 0) return pos
    val cx = vpSize.width * 0.5f
    val cy = vpSize.height * 0.5f
    return Offset(
        (pos.x - cx - offset.x) / scale + cx,
        (pos.y - cy - offset.y) / scale + cy
    )
}
