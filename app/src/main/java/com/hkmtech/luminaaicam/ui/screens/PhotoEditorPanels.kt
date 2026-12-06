package com.hkmtech.luminaaicam.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hkmtech.luminaaicam.ai.CreatorProEngine
import com.hkmtech.luminaaicam.model.ColorTuneSettings
import com.hkmtech.luminaaicam.model.DEFAULT_TONE_CURVE_POINTS
import com.hkmtech.luminaaicam.model.EditorEditSnapshot
import com.hkmtech.luminaaicam.model.GalleryFrameStyle
import com.hkmtech.luminaaicam.model.HslColorBand
import com.hkmtech.luminaaicam.model.RelightMode
import com.hkmtech.luminaaicam.model.SelectiveMaskType
import com.hkmtech.luminaaicam.model.ToneCurveChannel
import com.hkmtech.luminaaicam.ui.theme.LuminaAmber
import com.hkmtech.luminaaicam.ui.theme.LuminaCoral
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import com.hkmtech.luminaaicam.ui.theme.StudioSurface
import com.hkmtech.luminaaicam.ui.theme.StudioSurfaceVariant
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun EditorAdjustDeckPanel(
    colorTune: ColorTuneSettings,
    curveHistogram: List<List<Float>>,
    selectedAdjustParam: String,
    selectedCurveChannel: ToneCurveChannel,
    selectedCurveNodeIndex: Int,
    selectedHslBandIndex: Int,
    selectedHslChannel: String,
    selectedDispersionParam: String,
    selectedSplitZone: String,
    selectedMaskParam: String,
    onSelectAdjustParam: (String) -> Unit,
    onSelectCurveChannel: (ToneCurveChannel) -> Unit,
    onSelectCurveNodeIndex: (Int) -> Unit,
    onSelectHslBandIndex: (Int) -> Unit,
    onSelectHslChannel: (String) -> Unit,
    onSelectDispersionParam: (String) -> Unit,
    onSelectSplitZone: (String) -> Unit,
    onSelectMaskParam: (String) -> Unit,
    onPushUndo: (String) -> Unit,
    onUpdateColorTune: (ColorTuneSettings) -> Unit
) {
    var sliderUndoArmed by remember { mutableStateOf(true) }

    val adjustDefs = listOf(
        "exposure" to ("Exposure" to (abs(colorTune.exposure) > 0.01f)),
        "brightness" to ("Brightness" to (abs(colorTune.brightness) > 0.01f)),
        "lightness" to ("Lightness" to (abs(colorTune.lightness) > 0.01f)),
        "contrast" to ("Contrast" to (abs(colorTune.contrast) > 0.01f)),
        "highlights" to ("Highlights" to (abs(colorTune.highlights) > 0.01f)),
        "shadows" to ("Shadows" to (abs(colorTune.shadows) > 0.01f)),
        "lightRange" to ("Light Range" to (abs(colorTune.lightRange) > 0.01f)),
        "darkRange" to ("Dark Range" to (abs(colorTune.darkRange) > 0.01f)),
        "curve" to ("Curve" to colorTune.hasCurve),
        "vibrance" to ("Vibrance" to (abs(colorTune.vibrance) > 0.01f)),
        "saturation" to ("Saturation" to (abs(colorTune.saturation - 1f) > 0.01f)),
        "warmth" to ("Warmth" to (abs(colorTune.warmth) > 0.01f)),
        "tint" to ("Tint" to (abs(colorTune.tint) > 0.01f)),
        "hsl" to ("HSL" to colorTune.hasHsl),
        "posterize" to ("Posterize" to (colorTune.posterize > 0.01f)),
        "fade" to ("Fade" to (colorTune.fade > 0.01f)),
        "sharpness" to ("Sharpness" to (colorTune.sharpness > 0.01f)),
        "clarity" to ("Clarity" to (abs(colorTune.clarity) > 0.01f)),
        "grain" to ("Grain" to (colorTune.filmGrain > 0.01f)),
        "denoise" to ("De-Noise" to (colorTune.denoise > 0.01f)),
        "vignette" to ("Vignette" to (colorTune.vignette > 0.01f)),
        "dispersion" to ("Dispersion" to (colorTune.dispersionIntensity > 0.01f)),
        "halation" to ("Halation" to (colorTune.halation > 0.01f)),
        "bloom" to ("Bloom" to (colorTune.bloom > 0.01f)),
        "glitch" to ("Glitch" to (colorTune.glitchAmount > 0.01f)),
        "splitTone" to ("Split Tone" to colorTune.hasSplitTone),
        "mask" to ("Mask" to (colorTune.maskType != SelectiveMaskType.OFF)),
        "relight" to ("3D Relight" to (colorTune.relightMode != RelightMode.OFF)),
        "skinRetouch" to ("Skin Retouch" to (colorTune.skinRetouch > 0.01f)),
        "eyeBrighten" to ("Eyes/Teeth" to (colorTune.eyeTeethBrighten > 0.01f)),
        "wideDewarp" to ("Wide De-Warp" to (colorTune.wideDewarp > 0.01f)),
        "wideFalloff" to ("Corner Fix" to (colorTune.wideFalloffFix > 0.01f))
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        adjustDefs.forEach { (key, labelActive) ->
            val (lbl, activeVal) = labelActive
            val sel = selectedAdjustParam == key
            Text(
                text = if (activeVal) "$lbl*" else lbl,
                color = if (sel) Color(0xFF06131E) else if (activeVal) LuminaCyan else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (sel) LuminaCyan else StudioSurfaceVariant)
                    .clickable { onSelectAdjustParam(key) }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
        if (!colorTune.isNeutral) {
            Text(
                text = "Reset",
                color = LuminaCoral,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioSurfaceVariant)
                    .clickable {
                        onPushUndo("Reset Adjust")
                        onUpdateColorTune(ColorTuneSettings())
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }

    when (selectedAdjustParam) {
        "curve" -> {
            val channelColor = Color(selectedCurveChannel.dotArgb)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToneCurveChannel.entries.forEach { channel ->
                    val isSel = selectedCurveChannel == channel
                    val mod = colorTune.isChannelCurveModified(channel)
                    val dotColor = Color(channel.dotArgb)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) dotColor.copy(alpha = 0.22f) else StudioSurfaceVariant)
                            .border(
                                width = if (isSel) 1.2.dp else 0.75.dp,
                                color = if (isSel) dotColor else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable { onSelectCurveChannel(channel) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = if (mod) "${channel.label}*" else channel.label,
                            color = if (isSel || mod) dotColor else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (colorTune.isChannelCurveModified(selectedCurveChannel)) {
                    Text(
                        text = "Reset ${selectedCurveChannel.label}",
                        color = LuminaCoral,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(StudioSurfaceVariant)
                            .clickable {
                                onPushUndo("Reset ${selectedCurveChannel.label} Curve")
                                val cleared = colorTune.withCurvePoints(selectedCurveChannel, DEFAULT_TONE_CURVE_POINTS).let { updated ->
                                    if (selectedCurveChannel == ToneCurveChannel.WHITE) {
                                        updated.copy(curveShadows = 0f, curveMidtones = 0f, curveHighlights = 0f)
                                    } else updated
                                }
                                onUpdateColorTune(cleared)
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            val latestTune by rememberUpdatedState(colorTune)
            val latestChannel by rememberUpdatedState(selectedCurveChannel)
            val latestNodeIdx by rememberUpdatedState(selectedCurveNodeIndex)

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF070D17))
                    .border(1.dp, channelColor.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        val padPx = 10.dp.toPx()
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)
                            val usableH = (size.height - padPx * 2f).coerceAtLeast(1f)
                            val targetIdx = (((down.position.x - padPx) / usableW) * 4f).roundToInt().coerceIn(0, 4)
                            onSelectCurveNodeIndex(targetIdx)
                            onPushUndo("Curve: ${latestChannel.label}")

                            fun updatePointAt(posY: Float) {
                                val newY = (1f - ((posY - padPx) / usableH)).coerceIn(0f, 1f)
                                val ch = latestChannel
                                val basePts = latestTune.curvePointsFor(ch)
                                val nextPts = List(5) { idx ->
                                    if (idx == targetIdx) newY else basePts.getOrElse(idx) { DEFAULT_TONE_CURVE_POINTS[idx] }
                                }
                                onUpdateColorTune(latestTune.withCurvePoints(ch, nextPts))
                            }

                            updatePointAt(down.position.y)
                            down.consume()
                            while (true) {
                                val ev = awaitPointerEvent()
                                val active = ev.changes.firstOrNull { it.pressed } ?: break
                                updatePointAt(active.position.y)
                                active.consume()
                            }
                        }
                    }
            ) {
                val pad = 10.dp.toPx()
                val w = (size.width - pad * 2f).coerceAtLeast(1f)
                val h = (size.height - pad * 2f).coerceAtLeast(1f)

                val histList = curveHistogram.getOrNull(selectedCurveChannel.ordinal)
                if (!histList.isNullOrEmpty()) {
                    val hPath = Path().apply {
                        moveTo(pad, pad + h)
                        histList.forEachIndexed { bIdx, normVal ->
                            val hx = pad + (bIdx.toFloat() / (histList.size - 1).coerceAtLeast(1)) * w
                            val hy = pad + h - (normVal.coerceIn(0f, 1f) * h * 0.85f)
                            lineTo(hx, hy)
                        }
                        lineTo(pad + w, pad + h)
                        close()
                    }
                    drawPath(hPath, color = channelColor.copy(alpha = 0.22f))
                }

                for (k in 1..3) {
                    val gx = pad + w * (k / 4f)
                    val gy = pad + h * (k / 4f)
                    drawLine(Color.White.copy(alpha = 0.10f), Offset(gx, pad), Offset(gx, pad + h), strokeWidth = 1f)
                    drawLine(Color.White.copy(alpha = 0.10f), Offset(pad, gy), Offset(pad + w, gy), strokeWidth = 1f)
                }
                drawLine(Color.White.copy(alpha = 0.22f), Offset(pad, pad + h), Offset(pad + w, pad), strokeWidth = 1.2f)

                fun drawCurveChannel(pts: List<Float>, color: Color, strokeWidth: Float, alpha: Float) {
                    val lut = CreatorProEngine.buildToneCurveLut(pts)
                    val path = Path()
                    for (step in 0..48) {
                        val idx = ((step * 255) / 48).coerceIn(0, 255)
                        val px = pad + (step / 48f) * w
                        val py = pad + h - (lut[idx] / 255f) * h
                        if (step == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(path, color = color.copy(alpha = alpha), style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
                }

                ToneCurveChannel.entries.forEach { otherCh ->
                    if (otherCh != selectedCurveChannel && colorTune.isChannelCurveModified(otherCh)) {
                        drawCurveChannel(colorTune.curvePointsFor(otherCh), Color(otherCh.dotArgb), 1.6.dp.toPx(), 0.36f)
                    }
                }

                val activePts = colorTune.curvePointsFor(selectedCurveChannel)
                drawCurveChannel(activePts, channelColor, 2.6.dp.toPx(), 1f)

                for (k in 0..4) {
                    val kx = pad + (k / 4f) * w
                    val ky = pad + h - activePts.getOrElse(k) { DEFAULT_TONE_CURVE_POINTS[k] }.coerceIn(0f, 1f) * h
                    val isNodeSelected = k == latestNodeIdx
                    drawCircle(
                        color = if (isNodeSelected) Color.White else channelColor.copy(alpha = 0.85f),
                        radius = if (isNodeSelected) 6.5.dp.toPx() else 4.5.dp.toPx(),
                        center = Offset(kx, ky)
                    )
                    drawCircle(
                        color = channelColor,
                        radius = if (isNodeSelected) 4.dp.toPx() else 2.5.dp.toPx(),
                        center = Offset(kx, ky)
                    )
                }
            }
        }

        "hsl" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HslColorBand.entries.forEachIndexed { idx, band ->
                    val isBandSelected = selectedHslBandIndex == idx
                    val bandModified = abs(colorTune.hslHueShifts.getOrElse(idx) { 0f }) > 0.01f ||
                        abs(colorTune.hslSatShifts.getOrElse(idx) { 0f }) > 0.01f ||
                        abs(colorTune.hslLumShifts.getOrElse(idx) { 0f }) > 0.01f
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(band.dotArgb))
                            .border(
                                width = if (isBandSelected) 2.2.dp else if (bandModified) 1.5.dp else 0.75.dp,
                                color = if (isBandSelected) Color.White else if (bandModified) LuminaCyan else Color.Black.copy(alpha = 0.4f),
                                shape = CircleShape
                            )
                            .clickable { onSelectHslBandIndex(idx) }
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                listOf("hue" to "Hue", "sat" to "Sat", "lum" to "Lum").forEach { (chKey, chLabel) ->
                    val sel = selectedHslChannel == chKey
                    Text(
                        text = chLabel,
                        color = if (sel) Color(0xFF06131E) else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) LuminaCyan else StudioSurfaceVariant)
                            .clickable { onSelectHslChannel(chKey) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        "dispersion" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    "intensity" to ("Intensity" to (colorTune.dispersionIntensity > 0.01f)),
                    "hue" to ("Hue" to (abs(colorTune.dispersionHue) > 0.01f)),
                    "size" to ("Size" to (abs(colorTune.dispersionSize - 0.35f) > 0.01f))
                ).forEach { (dKey, lblActive) ->
                    val (dLbl, dMod) = lblActive
                    val sel = selectedDispersionParam == dKey
                    Text(
                        text = if (dMod) "$dLbl*" else dLbl,
                        color = if (sel) Color(0xFF06131E) else if (dMod) LuminaViolet else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) LuminaViolet else StudioSurfaceVariant)
                            .clickable { onSelectDispersionParam(dKey) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        "splitTone" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    "shadows" to ("Shadows" to (colorTune.splitShadowSat > 0.01f)),
                    "midtones" to ("Midtones" to (colorTune.splitMidSat > 0.01f)),
                    "highlights" to ("Highlights" to (colorTune.splitHighSat > 0.01f)),
                    "balance" to ("Balance" to (abs(colorTune.splitBalance) > 0.01f))
                ).forEach { (zKey, lblMod) ->
                    val (zLbl, mod) = lblMod
                    val sel = selectedSplitZone == zKey
                    Text(
                        text = if (mod) "$zLbl*" else zLbl,
                        color = if (sel) Color(0xFF06131E) else if (mod) LuminaAmber else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) LuminaAmber else StudioSurfaceVariant)
                            .clickable { onSelectSplitZone(zKey) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
            if (selectedSplitZone != "balance") {
                val zoneHue = when (selectedSplitZone) {
                    "midtones" -> colorTune.splitMidHue
                    "highlights" -> colorTune.splitHighHue
                    else -> colorTune.splitShadowHue
                }
                val zoneSat = when (selectedSplitZone) {
                    "midtones" -> colorTune.splitMidSat
                    "highlights" -> colorTune.splitHighSat
                    else -> colorTune.splitShadowSat
                }
                val latestTune by rememberUpdatedState(colorTune)
                val latestZone by rememberUpdatedState(selectedSplitZone)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    onPushUndo("Split Tone: ${latestZone.replaceFirstChar { it.uppercase() }}")
                                    fun updateFromPos(pos: Offset) {
                                        val r = (size.width * 0.5f).coerceAtLeast(1f)
                                        val dx = pos.x - r
                                        val dy = pos.y - r
                                        val dist = (hypot(dx, dy) / r).coerceIn(0f, 1f)
                                        val deg = (((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()) + 360f) % 360f)
                                        val next = when (latestZone) {
                                            "midtones" -> latestTune.copy(splitMidHue = deg, splitMidSat = dist)
                                            "highlights" -> latestTune.copy(splitHighHue = deg, splitHighSat = dist)
                                            else -> latestTune.copy(splitShadowHue = deg, splitShadowSat = dist)
                                        }
                                        onUpdateColorTune(next)
                                    }
                                    updateFromPos(down.position)
                                    down.consume()
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull { it.pressed } ?: break
                                        updateFromPos(ch.position)
                                        ch.consume()
                                    }
                                }
                            }
                    ) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                listOf(
                                    Color(0xFFFF4D5A),
                                    Color(0xFFFFD84D),
                                    Color(0xFF4CE07A),
                                    Color(0xFF2CE3FF),
                                    Color(0xFF4D94FF),
                                    Color(0xFFFF5EC4),
                                    Color(0xFFFF4D5A)
                                )
                            )
                        )
                        drawCircle(brush = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f), Color.Transparent)))
                        val r = size.width * 0.5f
                        val rad = Math.toRadians(zoneHue.toDouble())
                        val kx = r + cos(rad).toFloat() * zoneSat * r * 0.88f
                        val ky = r + sin(rad).toFloat() * zoneSat * r * 0.88f
                        drawCircle(Color.Black, radius = 5.5.dp.toPx(), center = Offset(kx, ky), style = Stroke(width = 2.dp.toPx()))
                        drawCircle(Color.White, radius = 4.dp.toPx(), center = Offset(kx, ky))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Drag Color Wheel (${selectedSplitZone.replaceFirstChar { it.uppercase() }})",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Hue ${zoneHue.roundToInt()}° • Sat ${(zoneSat * 100).roundToInt()}%",
                            color = LuminaAmber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        "mask" -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectiveMaskType.entries.forEach { mType ->
                    val sel = colorTune.maskType == mType
                    Text(
                        text = mType.label,
                        color = if (sel) Color(0xFF06131E) else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) LuminaCyan else StudioSurfaceVariant)
                            .clickable {
                                onPushUndo("Mask: ${mType.label}")
                                onUpdateColorTune(colorTune.copy(maskType = mType))
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
                if (colorTune.maskType != SelectiveMaskType.OFF) {
                    Text(
                        text = if (colorTune.maskInvert) "Inverted" else "Invert",
                        color = if (colorTune.maskInvert) Color(0xFF06131E) else LuminaAmber,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (colorTune.maskInvert) LuminaAmber else StudioSurfaceVariant)
                            .clickable {
                                onPushUndo("Invert Mask")
                                onUpdateColorTune(colorTune.copy(maskInvert = !colorTune.maskInvert))
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                    listOf(
                        "exposure" to "Exp",
                        "clarity" to "Clarity",
                        "vibrance" to "Vib",
                        "warmth" to "Temp",
                        "blur" to "Blur",
                        "feather" to "Feather",
                        "centerX" to "Center X",
                        "centerY" to "Center Y",
                        "radius" to "Size",
                        "angle" to "Angle"
                    ).forEach { (mKey, mLbl) ->
                        val sel = selectedMaskParam == mKey
                        Text(
                            text = mLbl,
                            color = if (sel) Color(0xFF06131E) else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) LuminaEmerald else StudioSurfaceVariant)
                                .clickable { onSelectMaskParam(mKey) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        "relight" -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RelightMode.entries.forEach { mode ->
                        val sel = colorTune.relightMode == mode
                        Text(
                            text = mode.label,
                            color = if (sel) Color(0xFF06131E) else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (sel) LuminaAmber else StudioSurfaceVariant)
                                .clickable {
                                    onPushUndo("Relight: ${mode.label}")
                                    onUpdateColorTune(colorTune.copy(relightMode = mode))
                                }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
                if (colorTune.relightMode != RelightMode.OFF) {
                    val curTune by rememberUpdatedState(colorTune)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0E1628))
                                .border(1.dp, LuminaAmber.copy(alpha = 0.55f), CircleShape)
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        onPushUndo("3D Light Angle")
                                        fun upd(pos: Offset) {
                                            val nx = (pos.x / size.width.toFloat()).coerceIn(0f, 1f)
                                            val ny = (pos.y / size.height.toFloat()).coerceIn(0f, 1f)
                                            onUpdateColorTune(curTune.copy(relightX = nx, relightY = ny))
                                        }
                                        upd(down.position)
                                        while (true) {
                                            val ev = awaitPointerEvent()
                                            val ptr = ev.changes.firstOrNull() ?: break
                                            if (!ptr.pressed) break
                                            ptr.consume()
                                            upd(ptr.position)
                                        }
                                    }
                                }
                        ) {
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val lx = curTune.relightX * size.width
                                val ly = curTune.relightY * size.height
                                drawCircle(
                                    color = LuminaAmber.copy(alpha = 0.35f),
                                    radius = 16.dp.toPx(),
                                    center = Offset(lx, ly)
                                )
                                drawCircle(
                                    color = LuminaAmber,
                                    radius = 6.dp.toPx(),
                                    center = Offset(lx, ly)
                                )
                            }
                        }
                        Text(
                            text = "Drag orb to position virtual 3D studio light around subject\nX ${(colorTune.relightX * 100).roundToInt()}% • Y ${(colorTune.relightY * 100).roundToInt()}%",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 10.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    val (range, currentVal) = when (selectedAdjustParam) {
        "exposure" -> (-1f..1f) to colorTune.exposure
        "brightness" -> (-1f..1f) to colorTune.brightness
        "lightness" -> (-1f..1f) to colorTune.lightness
        "contrast" -> (-1f..1f) to colorTune.contrast
        "highlights" -> (-1f..1f) to colorTune.highlights
        "shadows" -> (-1f..1f) to colorTune.shadows
        "lightRange" -> (-1f..1f) to colorTune.lightRange
        "darkRange" -> (-1f..1f) to colorTune.darkRange
        "curve" -> (0f..1f) to colorTune.curvePointsFor(selectedCurveChannel)
            .getOrElse(selectedCurveNodeIndex) { DEFAULT_TONE_CURVE_POINTS[selectedCurveNodeIndex] }
        "vibrance" -> (-1f..1f) to colorTune.vibrance
        "saturation" -> (0f..2f) to colorTune.saturation
        "warmth" -> (-1f..1f) to colorTune.warmth
        "tint" -> (-1f..1f) to colorTune.tint
        "hsl" -> (-1f..1f) to when (selectedHslChannel) {
            "hue" -> colorTune.hslHueShifts.getOrElse(selectedHslBandIndex) { 0f }
            "lum" -> colorTune.hslLumShifts.getOrElse(selectedHslBandIndex) { 0f }
            else -> colorTune.hslSatShifts.getOrElse(selectedHslBandIndex) { 0f }
        }
        "posterize" -> (0f..1f) to colorTune.posterize
        "fade" -> (0f..1f) to colorTune.fade
        "sharpness" -> (0f..1f) to colorTune.sharpness
        "clarity" -> (-1f..1f) to colorTune.clarity
        "grain" -> (0f..1f) to colorTune.filmGrain
        "denoise" -> (0f..1f) to colorTune.denoise
        "vignette" -> (0f..1f) to colorTune.vignette
        "dispersion" -> when (selectedDispersionParam) {
            "hue" -> (-1f..1f) to colorTune.dispersionHue
            "size" -> (0f..1f) to colorTune.dispersionSize
            else -> (0f..1f) to colorTune.dispersionIntensity
        }
        "halation" -> (0f..1f) to colorTune.halation
        "bloom" -> (0f..1f) to colorTune.bloom
        "glitch" -> (0f..1f) to colorTune.glitchAmount
        "splitTone" -> when (selectedSplitZone) {
            "midtones" -> (0f..1f) to colorTune.splitMidSat
            "highlights" -> (0f..1f) to colorTune.splitHighSat
            "balance" -> (-1f..1f) to colorTune.splitBalance
            else -> (0f..1f) to colorTune.splitShadowSat
        }
        "mask" -> when (selectedMaskParam) {
            "clarity" -> (-1f..1f) to colorTune.maskClarity
            "vibrance" -> (-1f..1f) to colorTune.maskVibrance
            "warmth" -> (-1f..1f) to colorTune.maskWarmth
            "blur" -> (0f..1f) to colorTune.maskBlur
            "feather" -> (0.05f..1f) to colorTune.maskFeather
            "centerX" -> (0f..1f) to colorTune.maskCenterX
            "centerY" -> (0f..1f) to colorTune.maskCenterY
            "radius" -> (0.08f..0.9f) to colorTune.maskRadiusX
            "angle" -> (-180f..180f) to colorTune.maskAngleDeg
            else -> (-1f..1f) to colorTune.maskExposure
        }
        "relight" -> (0f..1f) to colorTune.relightStrength
        "skinRetouch" -> (0f..1f) to colorTune.skinRetouch
        "eyeBrighten" -> (0f..1f) to colorTune.eyeTeethBrighten
        "wideDewarp" -> (0f..1f) to colorTune.wideDewarp
        "wideFalloff" -> (0f..1f) to colorTune.wideFalloffFix
        else -> (-1f..1f) to colorTune.exposure
    }

    fun updateSelectedAdjust(nv: Float): ColorTuneSettings = when (selectedAdjustParam) {
        "exposure" -> colorTune.copy(exposure = nv)
        "brightness" -> colorTune.copy(brightness = nv)
        "lightness" -> colorTune.copy(lightness = nv)
        "contrast" -> colorTune.copy(contrast = nv)
        "highlights" -> colorTune.copy(highlights = nv)
        "shadows" -> colorTune.copy(shadows = nv)
        "lightRange" -> colorTune.copy(lightRange = nv)
        "darkRange" -> colorTune.copy(darkRange = nv)
        "curve" -> {
            val basePts = colorTune.curvePointsFor(selectedCurveChannel)
            val nextPts = List(5) { idx ->
                if (idx == selectedCurveNodeIndex) nv.coerceIn(0f, 1f)
                else basePts.getOrElse(idx) { DEFAULT_TONE_CURVE_POINTS[idx] }
            }
            colorTune.withCurvePoints(selectedCurveChannel, nextPts)
        }
        "vibrance" -> colorTune.copy(vibrance = nv)
        "saturation" -> colorTune.copy(saturation = nv)
        "warmth" -> colorTune.copy(warmth = nv)
        "tint" -> colorTune.copy(tint = nv)
        "hsl" -> when (selectedHslChannel) {
            "hue" -> colorTune.copy(hslHueShifts = colorTune.hslHueShifts.mapIndexed { idx, v -> if (idx == selectedHslBandIndex) nv else v })
            "lum" -> colorTune.copy(hslLumShifts = colorTune.hslLumShifts.mapIndexed { idx, v -> if (idx == selectedHslBandIndex) nv else v })
            else -> colorTune.copy(hslSatShifts = colorTune.hslSatShifts.mapIndexed { idx, v -> if (idx == selectedHslBandIndex) nv else v })
        }
        "posterize" -> colorTune.copy(posterize = nv)
        "fade" -> colorTune.copy(fade = nv)
        "sharpness" -> colorTune.copy(sharpness = nv)
        "clarity" -> colorTune.copy(clarity = nv)
        "grain" -> colorTune.copy(filmGrain = nv)
        "denoise" -> colorTune.copy(denoise = nv)
        "vignette" -> colorTune.copy(vignette = nv)
        "dispersion" -> when (selectedDispersionParam) {
            "hue" -> colorTune.copy(dispersionHue = nv)
            "size" -> colorTune.copy(dispersionSize = nv)
            else -> colorTune.copy(dispersionIntensity = nv)
        }
        "halation" -> colorTune.copy(halation = nv)
        "bloom" -> colorTune.copy(bloom = nv)
        "glitch" -> colorTune.copy(glitchAmount = nv)
        "splitTone" -> when (selectedSplitZone) {
            "midtones" -> colorTune.copy(splitMidSat = nv)
            "highlights" -> colorTune.copy(splitHighSat = nv)
            "balance" -> colorTune.copy(splitBalance = nv)
            else -> colorTune.copy(splitShadowSat = nv)
        }
        "mask" -> when (selectedMaskParam) {
            "clarity" -> colorTune.copy(maskClarity = nv)
            "vibrance" -> colorTune.copy(maskVibrance = nv)
            "warmth" -> colorTune.copy(maskWarmth = nv)
            "blur" -> colorTune.copy(maskBlur = nv)
            "feather" -> colorTune.copy(maskFeather = nv)
            "centerX" -> colorTune.copy(maskCenterX = nv)
            "centerY" -> colorTune.copy(maskCenterY = nv)
            "radius" -> colorTune.copy(maskRadiusX = nv, maskRadiusY = nv * 0.9f)
            "angle" -> colorTune.copy(maskAngleDeg = nv)
            else -> colorTune.copy(maskExposure = nv)
        }
        "relight" -> colorTune.copy(
            relightStrength = nv,
            relightMode = if (colorTune.relightMode == RelightMode.OFF && nv > 0.02f) RelightMode.KEY else colorTune.relightMode
        )
        "skinRetouch" -> colorTune.copy(skinRetouch = nv)
        "eyeBrighten" -> colorTune.copy(eyeTeethBrighten = nv)
        "wideDewarp" -> colorTune.copy(wideDewarp = nv)
        "wideFalloff" -> colorTune.copy(wideFalloffFix = nv)
        else -> colorTune
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = String.format("%+.2f", currentVal),
            color = LuminaCyan,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .width(46.dp)
                .clickable {
                    val defVal = when {
                        selectedAdjustParam == "saturation" -> 1f
                        selectedAdjustParam == "curve" -> DEFAULT_TONE_CURVE_POINTS.getOrElse(selectedCurveNodeIndex) { 0.5f }
                        selectedAdjustParam == "dispersion" && selectedDispersionParam == "size" -> 0.35f
                        else -> 0f
                    }
                    if (abs(currentVal - defVal) > 0.005f) {
                        onPushUndo("Reset $selectedAdjustParam")
                        onUpdateColorTune(updateSelectedAdjust(defVal))
                    }
                }
        )
        Slider(
            value = currentVal,
            onValueChange = { nv ->
                if (sliderUndoArmed) {
                    onPushUndo("Adjust: $selectedAdjustParam")
                    sliderUndoArmed = false
                }
                onUpdateColorTune(updateSelectedAdjust(nv))
            },
            onValueChangeFinished = { sliderUndoArmed = true },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = LuminaCyan,
                activeTrackColor = LuminaCyan
            ),
            modifier = Modifier.weight(1f)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorHistoryTimelineSheet(
    undoStack: List<EditorEditSnapshot>,
    redoStack: List<EditorEditSnapshot>,
    currentSnapshot: EditorEditSnapshot,
    onJumpToIndex: (timelineIndex: Int, timeline: List<EditorEditSnapshot>) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Edit History Timeline",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${undoStack.size} undo • ${redoStack.size} redo",
                    color = LuminaCyan,
                    fontSize = 11.sp
                )
            }
            val timeline = undoStack + currentSnapshot + redoStack.reversed()
            val currentTimelineIdx = undoStack.size
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(timeline.size) { idx ->
                    val step = timeline[idx]
                    val isCurrent = idx == currentTimelineIdx
                    val tag = when {
                        idx < currentTimelineIdx -> "Step ${idx + 1}"
                        isCurrent -> "Active"
                        else -> "Redo"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCurrent) LuminaCyan.copy(alpha = 0.16f) else StudioSurfaceVariant)
                            .border(
                                1.dp,
                                if (isCurrent) LuminaCyan else Color.White.copy(alpha = 0.08f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable(enabled = !isCurrent) {
                                onJumpToIndex(idx, timeline)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = step.label,
                            color = if (isCurrent) LuminaCyan else Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                        )
                        Text(
                            text = tag,
                            color = if (isCurrent) LuminaEmerald else Color.White.copy(alpha = 0.6f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/**
 * Modular Studio Tools deck panel containing AI Color Match, 1-Tap Privacy Blur,
 * Gallery Mat/Polaroid/Cinema Frames, .cube 3D LUT Export, and 3D Parallax Wiggle MP4.
 */
@Composable
internal fun EditorProStudioDeckPanel(
    galleryFrameStyle: GalleryFrameStyle,
    privacyRedactEnabled: Boolean,
    isProcessing: Boolean,
    onSelectGalleryFrame: (GalleryFrameStyle) -> Unit,
    onTogglePrivacyRedact: () -> Unit,
    onPickColorMatchReference: () -> Unit,
    onExportCubeLut: () -> Unit,
    onExportParallaxWiggle: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Steal Look (Color Match)",
                color = Color(0xFF06131E),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(LuminaCyan)
                    .clickable(enabled = !isProcessing) { onPickColorMatchReference() }
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            )
            Text(
                text = if (privacyRedactEnabled) "Privacy Blur ON" else "1-Tap Privacy Blur",
                color = if (privacyRedactEnabled) Color(0xFF06131E) else Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (privacyRedactEnabled) LuminaAmber else StudioSurfaceVariant)
                    .border(
                        1.dp,
                        if (privacyRedactEnabled) LuminaAmber else Color.White.copy(alpha = 0.2f),
                        RoundedCornerShape(10.dp)
                    )
                    .clickable(enabled = !isProcessing) { onTogglePrivacyRedact() }
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            )
            Text(
                text = "Export .cube LUT",
                color = LuminaViolet,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioSurfaceVariant)
                    .border(1.dp, LuminaViolet.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .clickable(enabled = !isProcessing) { onExportCubeLut() }
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            )
            Text(
                text = "3D Parallax MP4",
                color = LuminaEmerald,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioSurfaceVariant)
                    .border(1.dp, LuminaEmerald.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .clickable(enabled = !isProcessing) { onExportParallaxWiggle() }
                    .padding(horizontal = 11.dp, vertical = 6.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Frame:",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            GalleryFrameStyle.entries.forEach { style ->
                val sel = galleryFrameStyle == style
                Text(
                    text = style.label,
                    color = if (sel) Color(0xFF06131E) else Color.White,
                    fontSize = 11.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) LuminaAmber else StudioSurfaceVariant)
                        .clickable { onSelectGalleryFrame(style) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}
