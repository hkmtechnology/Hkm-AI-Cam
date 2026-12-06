package com.hkmtech.luminaaicam.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MotionPhotosAuto
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SentimentSatisfiedAlt
import androidx.compose.material.icons.rounded.TagFaces
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hkmtech.luminaaicam.model.AiSettings
import com.hkmtech.luminaaicam.model.GenAiCapabilityState
import com.hkmtech.luminaaicam.model.TranslateTargetLang
import com.hkmtech.luminaaicam.model.WatermarkStyle
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import com.hkmtech.luminaaicam.ui.theme.StudioSurface
import com.hkmtech.luminaaicam.ui.theme.StudioSurfaceVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiLabSheet(
    aiSettings: AiSettings,
    genAiCapability: GenAiCapabilityState,
    isDynamicColorEnabled: Boolean,
    onUpdateAiSettings: ((AiSettings) -> AiSettings) -> Unit,
    onToggleDynamicColor: () -> Unit,
    onDownloadGeminiNano: () -> Unit,
    onOpenFaceMorph: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = LuminaCyan,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "hkmtech AI Studio",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White
                )
            }

            // Gemini Nano AICore Status Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(StudioSurfaceVariant)
                    .border(
                        1.dp,
                        if (genAiCapability.isGeminiNanoAvailable) LuminaEmerald.copy(alpha = 0.6f)
                        else LuminaViolet.copy(alpha = 0.5f),
                        RoundedCornerShape(18.dp)
                    )
                    .padding(14.dp)
            ) {
                Text(
                    text = "On-Device GenAI Engine",
                    style = MaterialTheme.typography.labelLarge,
                    color = LuminaCyan
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = genAiCapability.statusLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Medium
                )
                if (genAiCapability.downloadProgress != null) {
                    Text(
                        text = "Downloaded: ${genAiCapability.downloadProgress}",
                        style = MaterialTheme.typography.bodySmall,
                        color = LuminaCyan
                    )
                }
                if (genAiCapability.isDownloadable && !genAiCapability.isDownloading) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = onDownloadGeminiNano) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Download Gemini Nano Model")
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(LuminaCyan.copy(alpha = 0.14f))
                    .border(1.dp, LuminaCyan.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenFaceMorph)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FaceRetouchingNatural,
                    contentDescription = null,
                    tint = LuminaCyan,
                    modifier = Modifier.size(24.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI 468-pt Face Morph Studio",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Morph Face A → Face B smoothly into an MP4 video",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                }
                Text(
                    text = "Open",
                    color = Color(0xFF06131E),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(LuminaCyan)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }

            AiToggleRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "AI Scene & Composition Coach",
                subtitle = "Real-time lighting, mode & Rule-of-Thirds suggestions",
                checked = aiSettings.sceneCoachEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(sceneCoachEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.SentimentSatisfiedAlt,
                title = "Smile Auto-Shutter",
                subtitle = "Automatically snaps when faces smile with eyes open",
                checked = aiSettings.smileShutterEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(smileShutterEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.TagFaces,
                title = "Hands-Up Pose Shutter",
                subtitle = "Raise a hand above head level for hands-free capture",
                checked = aiSettings.poseShutterEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(poseShutterEnabled = v) } }
            )
            if (aiSettings.poseShutterEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Palm Countdown:",
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    listOf(0 to "Instant", 2 to "2s", 3 to "3s", 5 to "5s").forEach { (sec, label) ->
                        val sel = aiSettings.poseCountdownSec == sec
                        Text(
                            text = label,
                            color = if (sel) Color(0xFF06131E) else Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) LuminaCyan else StudioSurfaceVariant)
                                .clickable { onUpdateAiSettings { it.copy(poseCountdownSec = sec) } }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            AiToggleRow(
                icon = Icons.Rounded.FaceRetouchingNatural,
                title = "468-Point 3D Face Mesh",
                subtitle = "Visualize real-time ML Kit facial geometry landmarks",
                checked = aiSettings.faceMeshOverlayEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(faceMeshOverlayEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.QrCodeScanner,
                title = "Live OCR & QR/Barcode Lens",
                subtitle = "Detect & tap text blocks or QR links on viewfinder",
                checked = aiSettings.liveOcrEnabled || aiSettings.liveQrEnabled,
                onCheckedChange = { v ->
                    onUpdateAiSettings { it.copy(liveOcrEnabled = v, liveQrEnabled = v) }
                }
            )
            AiToggleRow(
                icon = Icons.Rounded.BurstMode,
                title = "AI Top Shot (Blink-Free Burst)",
                subtitle = "Scores burst frames for open eyes, smiles & sharpness",
                checked = aiSettings.topShotEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(topShotEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.Mic,
                title = "Voice Shutter (\"Cheese\" / \"Record\")",
                subtitle = "Hands-free speech trigger for photos & video",
                checked = aiSettings.voiceShutterEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(voiceShutterEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.Translate,
                title = "Live AR Text Translation",
                subtitle = "Translate detected signs & menus on-device",
                checked = aiSettings.liveTranslateEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(liveTranslateEnabled = v, liveOcrEnabled = true) } }
            )
            if (aiSettings.liveTranslateEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "From:",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    TranslateTargetLang.entries.forEach { lang ->
                        val sel = aiSettings.translateSourceLang == lang
                        Text(
                            text = lang.label,
                            color = if (sel) Color(0xFF06131E) else Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) LuminaCyan else StudioSurfaceVariant)
                                .clickable { onUpdateAiSettings { it.copy(translateSourceLang = lang) } }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "→",
                        color = LuminaCyan
                    )
                    TranslateTargetLang.entries.forEach { lang ->
                        val sel = aiSettings.translateTargetLang == lang
                        Text(
                            text = lang.label,
                            color = if (sel) Color(0xFF06131E) else Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) LuminaEmerald else StudioSurfaceVariant)
                                .clickable { onUpdateAiSettings { it.copy(translateTargetLang = lang) } }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            AiToggleRow(
                icon = Icons.Rounded.CenterFocusStrong,
                title = "AI Auto-Framing Video",
                subtitle = "Smoothly tracks & zooms around subject in Video mode",
                checked = aiSettings.autoFrameVideoEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(autoFrameVideoEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.NightsStay,
                title = "Astro Night Multi-Frame Stack",
                subtitle = "Aligns & stacks 6 low-light frames in Night mode",
                checked = aiSettings.astroStackEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(astroStackEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "AI Detail Clarity Post-Process",
                subtitle = "Edge-aware micro-contrast & sharpness recovery right after capture",
                checked = aiSettings.detailEnhancementEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(detailEnhancementEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Auto-Caption Photos with AI",
                subtitle = "Tag and describe captures automatically in background",
                checked = aiSettings.autoCaptionOnCapture,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(autoCaptionOnCapture = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Live Luma Histogram & Focus Meter",
                subtitle = "Display real-time exposure distribution & AF sharpness",
                checked = aiSettings.liveHistogramEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(liveHistogramEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Electronic Horizon Level",
                subtitle = "Gravity-sensor pitch/roll leveling bar on viewfinder",
                checked = aiSettings.horizonLevelEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(horizonLevelEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.MotionPhotosAuto,
                title = "Motion-Detection Trap Shutter",
                subtitle = "Auto-captures when subject movement enters center frame",
                checked = aiSettings.motionTriggerEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(motionTriggerEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.VisibilityOff,
                title = "OLED Stealth Dim Mode",
                subtitle = "Dims viewfinder during long Astro, Timelapse & Pano shoots",
                checked = aiSettings.oledDimModeEnabled,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(oledDimModeEnabled = v) } }
            )
            AiToggleRow(
                icon = Icons.Rounded.PrivacyTip,
                title = "Scrub EXIF & GPS on Share",
                subtitle = "Strip camera metadata & GPS location before sharing photos",
                checked = aiSettings.stripExifOnShare,
                onCheckedChange = { v -> onUpdateAiSettings { it.copy(stripExifOnShare = v) } }
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(StudioSurfaceVariant.copy(alpha = 0.6f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BrandingWatermark,
                        contentDescription = null,
                        tint = LuminaCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Shot on hkmtech Watermark Stamp",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Adds branded frame or corner stamp + EXIF summary",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.68f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatermarkStyle.entries.forEach { style ->
                        val sel = aiSettings.watermarkStyle == style
                        Text(
                            text = style.label,
                            color = if (sel) Color(0xFF06131E) else Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) LuminaCyan else StudioSurface)
                                .clickable { onUpdateAiSettings { it.copy(watermarkStyle = style) } }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
                if (aiSettings.watermarkStyle != WatermarkStyle.OFF) {
                    OutlinedTextField(
                        value = aiSettings.watermarkTagline,
                        onValueChange = { txt ->
                            onUpdateAiSettings { it.copy(watermarkTagline = txt.take(40)) }
                        },
                        singleLine = true,
                        label = { Text("Watermark Tagline") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LuminaCyan,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedLabelColor = LuminaCyan,
                            unfocusedLabelColor = Color.White.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            AiToggleRow(
                icon = Icons.Rounded.AutoAwesome,
                title = "Material You Dynamic Accent",
                subtitle = "Blend system wallpaper palette with Material 3 Expressive",
                checked = isDynamicColorEnabled,
                onCheckedChange = { onToggleDynamicColor() }
            )

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun AiToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioSurfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) LuminaCyan else Color.White.copy(alpha = 0.5f),
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f)
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
