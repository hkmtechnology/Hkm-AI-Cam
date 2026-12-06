package com.hkmtech.luminaaicam.ui.components

import android.graphics.Rect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hkmtech.luminaaicam.model.AiSettings
import com.hkmtech.luminaaicam.model.DetectedBarcodeUi
import com.hkmtech.luminaaicam.model.DetectedTextUi
import com.hkmtech.luminaaicam.model.FocusExposureMath
import com.hkmtech.luminaaicam.model.FocusIndicatorState
import com.hkmtech.luminaaicam.model.GridMode
import com.hkmtech.luminaaicam.model.HorizonState
import com.hkmtech.luminaaicam.model.LiveAiOverlayState
import com.hkmtech.luminaaicam.ui.theme.LuminaAmber
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Maps ML Kit ImageAnalysis pixel coordinates into Compose Canvas coordinates assuming ContentScale.Crop.
 */
private class AnalysisCoordinateMapper(
    imageWidth: Int,
    imageHeight: Int,
    rotationDegrees: Int,
    private val viewWidth: Float,
    private val viewHeight: Float,
    private val isFrontCamera: Boolean
) {
    private val uprightW: Float
    private val uprightH: Float
    private val scale: Float
    private val offsetX: Float
    private val offsetY: Float

    init {
        val swap = rotationDegrees == 90 || rotationDegrees == 270
        uprightW = (if (swap) imageHeight else imageWidth).coerceAtLeast(1).toFloat()
        uprightH = (if (swap) imageWidth else imageHeight).coerceAtLeast(1).toFloat()
        scale = max(viewWidth / uprightW, viewHeight / uprightH)
        offsetX = (viewWidth - uprightW * scale) / 2f
        offsetY = (viewHeight - uprightH * scale) / 2f
    }

    fun mapPoint(x: Float, y: Float): Offset {
        val mappedX = if (isFrontCamera) (uprightW - x) * scale + offsetX else x * scale + offsetX
        val mappedY = y * scale + offsetY
        return Offset(mappedX, mappedY)
    }

    fun mapRect(rect: Rect): ComposeRect {
        val leftRaw = rect.left.toFloat() * scale + offsetX
        val rightRaw = rect.right.toFloat() * scale + offsetX
        val left = if (isFrontCamera) viewWidth - rightRaw else leftRaw
        val right = if (isFrontCamera) viewWidth - leftRaw else rightRaw
        val top = rect.top.toFloat() * scale + offsetY
        val bottom = rect.bottom.toFloat() * scale + offsetY
        return ComposeRect(left, top, right, bottom)
    }
}

@Composable
fun AiVisionCanvasOverlay(
    liveAi: LiveAiOverlayState,
    aiSettings: AiSettings,
    onBarcodeClicked: (DetectedBarcodeUi) -> Unit,
    onTextClicked: (DetectedTextUi) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val mapper = AnalysisCoordinateMapper(
                imageWidth = liveAi.imageWidth,
                imageHeight = liveAi.imageHeight,
                rotationDegrees = liveAi.rotationDegrees,
                viewWidth = size.width,
                viewHeight = size.height,
                isFrontCamera = liveAi.isFrontCamera
            )

            // Faces & 468-pt Face Mesh
            liveAi.faces.forEach { face ->
                val rect = mapper.mapRect(face.boundingBox)
                val color = if (face.smileProbability >= 0.72f) LuminaEmerald else LuminaCyan
                drawCornerBrackets(rect, color, strokeWidth = 2.5.dp.toPx())

                if (aiSettings.faceMeshOverlayEnabled && face.meshPoints.isNotEmpty()) {
                    face.meshPoints.forEachIndexed { idx, (px, py) ->
                        if (idx % 2 == 0) {
                            val pt = mapper.mapPoint(px, py)
                            drawCircle(
                                color = LuminaViolet.copy(alpha = 0.85f),
                                radius = 1.6.dp.toPx(),
                                center = pt
                            )
                        }
                    }
                }
            }

            // Tracked Objects
            if (aiSettings.objectTrackingEnabled) {
                liveAi.objects.forEach { obj ->
                    val rect = mapper.mapRect(obj.boundingBox)
                    drawRoundRect(
                        color = LuminaAmber.copy(alpha = 0.85f),
                        topLeft = rect.topLeft,
                        size = rect.size,
                        cornerRadius = CornerRadius(12.dp.toPx()),
                        style = Stroke(width = 1.8.dp.toPx())
                    )
                }
            }

            // OCR Text Blocks
            if (aiSettings.liveOcrEnabled) {
                liveAi.textBlocks.forEach { block ->
                    val rect = mapper.mapRect(block.boundingBox)
                    drawRoundRect(
                        color = LuminaCyan.copy(alpha = 0.45f),
                        topLeft = rect.topLeft,
                        size = rect.size,
                        cornerRadius = CornerRadius(6.dp.toPx()),
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
            }

            // QR / Barcodes
            if (aiSettings.liveQrEnabled) {
                liveAi.barcodes.forEach { code ->
                    val rect = mapper.mapRect(code.boundingBox)
                    drawCornerBrackets(rect, LuminaEmerald, strokeWidth = 3.dp.toPx())
                }
            }

            // Pose Skeleton
            if (aiSettings.poseShutterEnabled && liveAi.pose != null) {
                val pose = liveAi.pose
                val pts = pose.landmarks.map { mapper.mapPoint(it.x, it.y) }
                val poseColor = if (pose.isHandsRaised) LuminaEmerald else LuminaViolet
                pose.connections.forEach { (a, b) ->
                    if (a < pts.size && b < pts.size) {
                        drawLine(
                            color = poseColor.copy(alpha = 0.85f),
                            start = pts[a],
                            end = pts[b],
                            strokeWidth = 2.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
                pts.forEach { pt ->
                    drawCircle(color = Color.White, radius = 3.5.dp.toPx(), center = pt)
                }
            }
        }

        // Interactive QR / Barcode Pill at bottom-center above controls
        liveAi.barcodes.firstOrNull()?.let { code ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .clickable { onBarcodeClicked(code) },
                shape = RoundedCornerShape(24.dp),
                color = Color(0xCC0D1829),
                tonalElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .border(1.dp, LuminaEmerald.copy(alpha = 0.7f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = LuminaEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${code.formatLabel}: ${code.displayValue}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(190.dp)
                    )
                    Icon(
                        imageVector = if (code.isUrl) Icons.AutoMirrored.Rounded.OpenInNew else Icons.Rounded.ContentCopy,
                        contentDescription = "Action",
                        tint = LuminaCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Interactive OCR & Live Translation Quick Chip when text detected & no QR active
        if (aiSettings.liveOcrEnabled && liveAi.barcodes.isEmpty() && liveAi.textBlocks.isNotEmpty()) {
            val leadText = liveAi.textBlocks.first()
            val displayStr = leadText.translatedText?.let { "⇄ $it" } ?: leadText.text.replace("\n", " ")
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp, bottom = 14.dp)
                    .clickable { onTextClicked(leadText) },
                shape = RoundedCornerShape(16.dp),
                color = Color(0xCC0D1524)
            ) {
                Row(
                    modifier = Modifier
                        .border(
                            1.dp,
                            if (leadText.translatedText != null) LuminaEmerald.copy(alpha = 0.7f)
                            else LuminaCyan.copy(alpha = 0.5f),
                            RoundedCornerShape(16.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy OCR",
                        tint = if (leadText.translatedText != null) LuminaEmerald else LuminaCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = displayStr,
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(185.dp)
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCornerBrackets(
    rect: ComposeRect,
    color: Color,
    strokeWidth: Float
) {
    val len = minOf(rect.width, rect.height) * 0.24f
    val l = rect.left
    val t = rect.top
    val r = rect.right
    val b = rect.bottom

    // Top-left
    drawLine(color, Offset(l, t + len), Offset(l, t), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(l, t), Offset(l + len, t), strokeWidth, StrokeCap.Round)
    // Top-right
    drawLine(color, Offset(r - len, t), Offset(r, t), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(r, t), Offset(r, t + len), strokeWidth, StrokeCap.Round)
    // Bottom-left
    drawLine(color, Offset(l, b - len), Offset(l, b), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(l, b), Offset(l + len, b), strokeWidth, StrokeCap.Round)
    // Bottom-right
    drawLine(color, Offset(r - len, b), Offset(r, b), strokeWidth, StrokeCap.Round)
    drawLine(color, Offset(r, b), Offset(r, b - len), strokeWidth, StrokeCap.Round)
}

@Composable
fun CompositionGridOverlay(
    gridMode: GridMode,
    modifier: Modifier = Modifier
) {
    if (gridMode == GridMode.NONE) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val lineColor = Color.White.copy(alpha = 0.28f)
        val stroke = 1.dp.toPx()
        when (gridMode) {
            GridMode.RULE_OF_THIRDS -> {
                for (i in 1..2) {
                    val x = size.width * i / 3f
                    val y = size.height * i / 3f
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), stroke)
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), stroke)
                }
            }
            GridMode.GOLDEN_RATIO -> {
                val ratios = listOf(0.382f, 0.618f)
                ratios.forEach { r ->
                    drawLine(lineColor, Offset(size.width * r, 0f), Offset(size.width * r, size.height), stroke)
                    drawLine(lineColor, Offset(0f, size.height * r), Offset(size.width, size.height * r), stroke)
                }
            }
            GridMode.FIBONACCI_SPIRAL -> {
                val phi = 0.618f
                val w = size.width
                val h = size.height
                // Subdivide Golden rectangles and draw continuous quarter-circle Fibonacci spiral
                drawLine(lineColor, Offset(w * phi, 0f), Offset(w * phi, h), stroke)
                drawLine(lineColor, Offset(w * phi, h * phi), Offset(w, h * phi), stroke)
                drawLine(lineColor, Offset(w * (1f - 0.146f), h * phi), Offset(w * (1f - 0.146f), h), stroke)

                val spiralStroke = Stroke(width = stroke * 1.35f, cap = StrokeCap.Round)
                val spiralColor = LuminaCyan.copy(alpha = 0.45f)
                // Arc 1: left major square
                drawArc(
                    color = spiralColor,
                    startAngle = 180f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(0f, 0f),
                    size = Size(w * phi * 2f, h * 2f),
                    style = spiralStroke
                )
                // Arc 2: top-right square
                drawArc(
                    color = spiralColor,
                    startAngle = 270f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * (2f * phi - 1f), 0f),
                    size = Size(w * (1f - phi) * 2f, h * phi * 2f),
                    style = spiralStroke
                )
                // Focal eye dot at (0.618, 0.618)
                drawCircle(spiralColor, radius = 3.5.dp.toPx(), center = Offset(w * phi, h * phi))
            }
            GridMode.GOLDEN_TRIANGLE -> {
                val w = size.width
                val h = size.height
                drawLine(lineColor, Offset(0f, h), Offset(w, 0f), stroke)
                val denom = (w * w + h * h).coerceAtLeast(1f)
                // Perpendicular drop from Top-Left (0, 0) onto (0,h)->(w,0)
                val t1 = (h * h) / denom
                drawLine(lineColor, Offset.Zero, Offset(t1 * w, h * (1f - t1)), stroke)
                // Perpendicular drop from Bottom-Right (w, h) onto (0,h)->(w,0)
                val t2 = (w * w) / denom
                drawLine(lineColor, Offset(w, h), Offset(t2 * w, h * (1f - t2)), stroke)
            }
            GridMode.DIAGONAL -> {
                drawLine(lineColor, Offset(0f, 0f), Offset(size.width, size.height), stroke)
                drawLine(lineColor, Offset(size.width, 0f), Offset(0f, size.height), stroke)
            }
            GridMode.NONE -> Unit
        }
    }
}

@Composable
fun HorizonLevelIndicator(
    horizon: HorizonState,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    val animatedColor by animateColorAsState(
        targetValue = if (horizon.isLevel) LuminaEmerald else Color.White.copy(alpha = 0.78f),
        label = "horizonColor"
    )
    val animatedLineAngle by animateFloatAsState(
        targetValue = horizon.canvasHorizonDeg,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "horizonAngle"
    )
    val animatedCardinal by animateFloatAsState(
        targetValue = horizon.cardinalDeg,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "horizonCardinal"
    )
    val animatedFlatX by animateFloatAsState(
        targetValue = horizon.flatOffsetXNorm,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "flatX"
    )
    val animatedFlatY by animateFloatAsState(
        targetValue = horizon.flatOffsetYNorm,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "flatY"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(120.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val cx = size.width / 2f

            if (horizon.isFlatMode) {
                // Overhead / tabletop 2D bubble level bullseye
                val targetRadius = 14.dp.toPx()
                val maxTravel = 24.dp.toPx()
                drawCircle(
                    color = animatedColor.copy(alpha = 0.55f),
                    radius = targetRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.6.dp.toPx())
                )
                drawLine(
                    color = animatedColor.copy(alpha = 0.35f),
                    start = Offset(cx - 22.dp.toPx(), cy),
                    end = Offset(cx + 22.dp.toPx(), cy),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = animatedColor.copy(alpha = 0.35f),
                    start = Offset(cx, cy - 22.dp.toPx()),
                    end = Offset(cx, cy + 22.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )
                drawCircle(
                    color = animatedColor,
                    radius = 7.dp.toPx(),
                    center = Offset(
                        cx + animatedFlatX * maxTravel,
                        cy + animatedFlatY * maxTravel
                    )
                )
            } else {
                // Fixed cardinal horizon reference ticks (rotate cleanly for Portrait 0°, Landscape ±90°, Upside-Down 180°)
                rotate(degrees = animatedCardinal, pivot = Offset(cx, cy)) {
                    drawLine(
                        color = animatedColor.copy(alpha = 0.52f),
                        start = Offset(cx - 54.dp.toPx(), cy),
                        end = Offset(cx - 34.dp.toPx(), cy),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = animatedColor.copy(alpha = 0.52f),
                        start = Offset(cx + 34.dp.toPx(), cy),
                        end = Offset(cx + 54.dp.toPx(), cy),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // World-horizon line staying parallel to ground across all 360° phone rotations
                rotate(degrees = animatedLineAngle, pivot = Offset(cx, cy)) {
                    drawLine(
                        color = animatedColor,
                        start = Offset(cx - 27.dp.toPx(), cy),
                        end = Offset(cx + 27.dp.toPx(), cy),
                        strokeWidth = 2.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color = animatedColor, radius = 2.6.dp.toPx(), center = Offset(cx, cy))
                }
            }
        }
    }
}

@Composable
fun LiveHistogramWidget(
    bins: List<Float>,
    avgLuma: Float,
    sharpnessScore: Float,
    modifier: Modifier = Modifier
) {
    if (bins.isEmpty()) return
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x880B101D))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .width(104.dp)
    ) {
        Canvas(
            modifier = Modifier
                .width(88.dp)
                .height(30.dp)
        ) {
            val stepX = size.width / bins.size.coerceAtLeast(1)
            val path = Path().apply {
                moveTo(0f, size.height)
                bins.forEachIndexed { idx, value ->
                    val x = idx * stepX + stepX / 2f
                    val y = size.height - (value.coerceIn(0f, 1f) * size.height)
                    lineTo(x, y)
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(LuminaCyan.copy(alpha = 0.75f), LuminaViolet.copy(alpha = 0.15f))
                )
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            modifier = Modifier.width(88.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "EV ${(avgLuma * 100).roundToInt()}%",
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "AF ${(sharpnessScore * 100).roundToInt()}%",
                color = if (sharpnessScore > 0.25f) LuminaEmerald else LuminaAmber,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun FocusReticleOverlay(
    indicator: FocusIndicatorState?,
    exposureRange: IntRange = 0..0,
    exposureCompIndex: Int = 0,
    exposureStepEv: Float = 0.33f,
    onExposureChange: (Int) -> Unit = {},
    onSliderInteracted: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = indicator != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        if (indicator != null) {
            val scale by animateFloatAsState(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "focusRingScale"
            )
            val density = LocalDensity.current
            val reticleSizeDp = if (indicator.isLocked) 68.dp else 64.dp
            val reticleHalfPx = with(density) { (reticleSizeDp / 2f).toPx() }
            val ringColor = if (indicator.isLocked) LuminaAmber else Color.White.copy(alpha = 0.92f)

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val reticleXPx = indicator.xPx.coerceIn(reticleHalfPx + 8f, (containerW - reticleHalfPx - 8f).coerceAtLeast(reticleHalfPx + 8f))
                val reticleYPx = indicator.yPx.coerceIn(reticleHalfPx + 8f, (containerH - reticleHalfPx - 8f).coerceAtLeast(reticleHalfPx + 8f))

                // Focus / Lock Square Reticle
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (reticleXPx - reticleHalfPx).roundToInt(),
                                (reticleYPx - reticleHalfPx).roundToInt()
                            )
                        }
                        .size((reticleSizeDp.value * scale).dp)
                        .border(if (indicator.isLocked) 2.2.dp else 1.8.dp, ringColor, RoundedCornerShape(14.dp))
                        .clickable { onSliderInteracted() }
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(6.dp)
                            .background(ringColor, RoundedCornerShape(3.dp))
                    )
                    if (indicator.isLocked) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 22.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xD90A101E))
                                .border(1.dp, LuminaAmber.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "AF/AE Locked",
                                tint = LuminaAmber,
                                modifier = Modifier.size(10.dp)
                            )
                            Text(
                                text = "AE/AF LOCK",
                                color = LuminaAmber,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Vertical Sun Brightness Slider beside Focus Reticle
                val hasEvSlider = indicator.showBrightnessSlider && exposureRange.last > exposureRange.first
                if (hasEvSlider) {
                    val sliderW = with(density) { 42.dp.toPx() }
                    val sliderH = with(density) { 174.dp.toPx() }
                    val trackSpanPx = with(density) { 126.dp.toPx() }
                    val placeRight = reticleXPx + reticleHalfPx + sliderW + 18f < containerW
                    val sliderXPx = if (placeRight) {
                        reticleXPx + reticleHalfPx + 10f
                    } else {
                        (reticleXPx - reticleHalfPx - sliderW - 10f).coerceAtLeast(6f)
                    }
                    val sliderYPx = (reticleYPx - sliderH * 0.5f)
                        .coerceIn(12f, (containerH - sliderH - 12f).coerceAtLeast(12f))

                    val latestRange by rememberUpdatedState(exposureRange)
                    val latestEv by rememberUpdatedState(exposureCompIndex)
                    val latestOnEv by rememberUpdatedState(onExposureChange)
                    val latestInteract by rememberUpdatedState(onSliderInteracted)

                    val progress = FocusExposureMath.evIndexToProgress(exposureCompIndex, exposureRange)
                    val thumbOffsetPx = (1f - progress) * trackSpanPx
                    val evDelta = exposureCompIndex * exposureStepEv

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .offset { IntOffset(sliderXPx.roundToInt(), sliderYPx.roundToInt()) }
                            .width(42.dp)
                    ) {
                        Text(
                            text = if (exposureCompIndex == 0) "0.0" else String.format("%+.1f", evDelta),
                            color = LuminaAmber,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xCC0A101E))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                        Box(
                            contentAlignment = Alignment.TopCenter,
                            modifier = Modifier
                                .width(38.dp)
                                .height(152.dp)
                                .clip(RoundedCornerShape(19.dp))
                                .background(Color(0x88080D18))
                                .border(1.dp, LuminaAmber.copy(alpha = 0.4f), RoundedCornerShape(19.dp))
                                .pointerInput(latestRange) {
                                    detectTapGestures { pos ->
                                        val frac = (1f - ((pos.y - 13f) / trackSpanPx)).coerceIn(0f, 1f)
                                        val idx = FocusExposureMath.progressToEvIndex(frac, latestRange)
                                        latestOnEv(idx)
                                        latestInteract()
                                    }
                                }
                                .pointerInput(latestRange) {
                                    var dragStartEv = latestEv
                                    var totalUpPx = 0f
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            dragStartEv = latestEv
                                            totalUpPx = 0f
                                            latestInteract()
                                        }
                                    ) { change, dragAmount ->
                                        change.consume()
                                        totalUpPx -= dragAmount
                                        val next = FocusExposureMath.computeEvIndexForDrag(
                                            startIndex = dragStartEv,
                                            dragUpPx = totalUpPx,
                                            trackSpanPx = trackSpanPx,
                                            range = latestRange
                                        )
                                        if (next != latestEv) {
                                            latestOnEv(next)
                                        }
                                        latestInteract()
                                    }
                                }
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false).consume()
                                    }
                                }
                                .padding(vertical = 13.dp)
                        ) {
                            // Vertical rail
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color.White.copy(alpha = 0.32f))
                            )
                            // Sun Brightness Thumb
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .offset { IntOffset(0, thumbOffsetPx.roundToInt() - 12) }
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(LuminaAmber)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = "Brightness",
                                    tint = Color(0xFF0A101E),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioLevelMeterPill(
    levelNorm: Float,
    micGainDb: Float = 0f,
    windCutEnabled: Boolean = false,
    onToggleWindCut: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0x990A101E))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .then(if (onToggleWindCut != null) Modifier.clickable(onClick = onToggleWindCut) else Modifier)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val gainSuffix = if (micGainDb != 0f) " ${if (micGainDb > 0f) "+" else ""}${micGainDb.roundToInt()}dB" else ""
        Text(
            text = "MIC$gainSuffix${if (windCutEnabled) " • WIND" else ""}",
            color = if (windCutEnabled) LuminaCyan else Color.White.copy(alpha = 0.78f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.width(4.dp))
        val bars = 10
        val activeBars = (levelNorm * bars).roundToInt().coerceIn(0, bars)
        for (i in 0 until bars) {
            val active = i < activeBars
            val barColor = when {
                !active -> Color.White.copy(alpha = 0.16f)
                i >= 8 -> Color(0xFFF43F5E)
                i >= 5 -> LuminaAmber
                else -> LuminaEmerald
            }
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(12.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(barColor)
            )
        }
    }
}
