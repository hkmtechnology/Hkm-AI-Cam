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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hkmtech.luminaaicam.model.ProColorProfile
import com.hkmtech.luminaaicam.model.ProSettings
import com.hkmtech.luminaaicam.model.WhiteBalancePreset
import com.hkmtech.luminaaicam.ui.theme.LuminaAmber
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import kotlin.math.roundToInt

private enum class ProTab(val label: String) {
    EV("EV"),
    ISO("ISO"),
    SHUTTER("Shutter"),
    FOCUS("Focus"),
    WB("WB"),
    COLOUR("Colour")
}

@Composable
fun ProControlsBar(
    pro: ProSettings,
    onExposureChange: (Int) -> Unit,
    onIsoChange: (Int?) -> Unit,
    onShutterChange: (Long?) -> Unit,
    onFocusChange: (Float?) -> Unit,
    onWhiteBalanceChange: (WhiteBalancePreset) -> Unit,
    onToggleUltraHdr: () -> Unit,
    onTogglePeaking: () -> Unit,
    onToggleZebras: () -> Unit,
    onToggleRawDng: () -> Unit,
    onToggleAeb: () -> Unit,
    focusStackEnabled: Boolean = false,
    onToggleFocusStack: () -> Unit = {},
    proColorProfile: ProColorProfile = ProColorProfile.STANDARD,
    onSelectProColor: (ProColorProfile) -> Unit = {},
    onCycleProColor: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(ProTab.EV) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xC80C111E))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val valueSummary = when (tab) {
                    ProTab.EV -> String.format("%+.1f", pro.exposureCompIndex * pro.exposureStepEv)
                    ProTab.ISO -> pro.manualIso?.toString() ?: "Auto"
                    ProTab.SHUTTER -> formatShutterLabel(pro.shutterSpeedNs)
                    ProTab.FOCUS -> if (pro.focusDistance == null) "AF" else String.format("%.1fD", pro.focusDistance)
                    ProTab.WB -> pro.whiteBalance.label
                    ProTab.COLOUR -> proColorProfile.shortLabel
                }
                ProPill(
                    title = tab.label,
                    value = valueSummary,
                    selected = selected || (tab == ProTab.COLOUR && proColorProfile != ProColorProfile.STANDARD),
                    accent = if (tab == ProTab.COLOUR) LuminaAmber else LuminaCyan,
                    onClick = {
                        if (tab == ProTab.COLOUR && activeTab == ProTab.COLOUR) {
                            onCycleProColor()
                        } else {
                            activeTab = tab
                        }
                    }
                )
            }

            if (pro.ultraHdrSupported) {
                ProPill(
                    title = "10-bit",
                    value = if (pro.ultraHdrEnabled) "UHDR" else "SDR",
                    selected = pro.ultraHdrEnabled,
                    accent = LuminaEmerald,
                    onClick = onToggleUltraHdr
                )
            }
            ProPill(
                title = "Focus",
                value = if (pro.focusPeakingEnabled) "PEAK" else "Off",
                selected = pro.focusPeakingEnabled,
                accent = LuminaCyan,
                onClick = onTogglePeaking
            )
            ProPill(
                title = "Macro",
                value = if (focusStackEnabled) "STACK" else "1x",
                selected = focusStackEnabled,
                accent = LuminaEmerald,
                onClick = onToggleFocusStack
            )
            ProPill(
                title = "Clip",
                value = if (pro.zebraStripesEnabled) "ZEBRA" else "Off",
                selected = pro.zebraStripesEnabled,
                accent = LuminaAmber,
                onClick = onToggleZebras
            )
            if (pro.rawDngSupported) {
                ProPill(
                    title = "Format",
                    value = if (pro.rawDngEnabled) "DNG+" else "JPG",
                    selected = pro.rawDngEnabled,
                    accent = LuminaEmerald,
                    onClick = onToggleRawDng
                )
            }
            ProPill(
                title = "HDR",
                value = if (pro.aebBracketingEnabled) "AEB3" else "Off",
                selected = pro.aebBracketingEnabled,
                accent = LuminaAmber,
                onClick = onToggleAeb
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        when (activeTab) {
            ProTab.EV -> {
                val range = pro.exposureCompRange
                if (range.first < range.last) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = String.format("EV %+.1f", pro.exposureCompIndex * pro.exposureStepEv),
                            color = LuminaAmber,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Slider(
                            value = pro.exposureCompIndex.toFloat(),
                            onValueChange = { onExposureChange(it.roundToInt()) },
                            valueRange = range.first.toFloat()..range.last.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = LuminaAmber,
                                activeTrackColor = LuminaAmber
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Text(
                        text = "Hardware EV range controlled automatically",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 12.sp
                    )
                }
            }

            ProTab.ISO -> {
                val isoOptions: List<Int?> = listOf(null, 100, 200, 400, 800, 1600, 3200)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    isoOptions.forEach { iso ->
                        ValueChip(
                            label = iso?.toString() ?: "Auto",
                            selected = pro.manualIso == iso,
                            onClick = { onIsoChange(iso) }
                        )
                    }
                }
            }

            ProTab.SHUTTER -> {
                val shutterOptions: List<Long?> = listOf(
                    null,
                    1_000_000L,      // 1/1000s
                    2_000_000L,      // 1/500s
                    4_000_000L,      // 1/250s
                    16_666_666L,     // 1/60s
                    66_666_666L,     // 1/15s
                    250_000_000L     // 1/4s
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    shutterOptions.forEach { ns ->
                        ValueChip(
                            label = formatShutterLabel(ns),
                            selected = pro.shutterSpeedNs == ns,
                            onClick = { onShutterChange(ns) }
                        )
                    }
                }
            }

            ProTab.FOCUS -> {
                val focusPresets: List<Pair<String, Float?>> = listOf(
                    "Auto AF" to null,
                    "Macro" to 8.0f,
                    "Close" to 3.5f,
                    "Mid" to 1.2f,
                    "Infinity" to 0.0f
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    focusPresets.forEach { (label, dist) ->
                        ValueChip(
                            label = label,
                            selected = pro.focusDistance == dist,
                            onClick = { onFocusChange(dist) }
                        )
                    }
                }
            }

            ProTab.WB -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WhiteBalancePreset.entries.forEach { preset ->
                        ValueChip(
                            label = preset.label,
                            selected = pro.whiteBalance == preset,
                            onClick = { onWhiteBalanceChange(preset) }
                        )
                    }
                }
            }

            ProTab.COLOUR -> {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ProColorProfile.entries.forEach { profile ->
                            ValueChip(
                                label = profile.label,
                                selected = proColorProfile == profile,
                                accent = if (profile == ProColorProfile.STANDARD) LuminaCyan else LuminaAmber,
                                onClick = { onSelectProColor(profile) }
                            )
                        }
                    }
                    Text(
                        text = proColorProfile.description,
                        color = if (proColorProfile == ProColorProfile.STANDARD) Color.White.copy(alpha = 0.65f) else LuminaAmber,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun ProPill(
    title: String,
    value: String,
    selected: Boolean,
    accent: Color = LuminaCyan,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.06f))
            .border(
                width = 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            color = Color.White.copy(alpha = 0.65f),
            fontSize = 10.sp
        )
        Text(
            text = value,
            color = if (selected) accent else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun ValueChip(
    label: String,
    selected: Boolean,
    accent: Color = LuminaCyan,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (selected) Color(0xFF06131D) else Color.White,
        fontSize = 12.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent else Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

private fun formatShutterLabel(ns: Long?): String = when (ns) {
    null -> "Auto"
    1_000_000L -> "1/1000"
    2_000_000L -> "1/500"
    4_000_000L -> "1/250"
    16_666_666L -> "1/60"
    66_666_666L -> "1/15"
    250_000_000L -> "1/4s"
    else -> "${ns / 1_000_000L}ms"
}
