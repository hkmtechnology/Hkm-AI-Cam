package com.hkmtech.luminaaicam.ui.components

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.hkmtech.luminaaicam.model.CapturedMediaItem
import com.hkmtech.luminaaicam.model.FaceMorphState
import com.hkmtech.luminaaicam.ui.theme.LuminaAmber
import com.hkmtech.luminaaicam.ui.theme.LuminaCoral
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import com.hkmtech.luminaaicam.ui.theme.StudioSurface
import com.hkmtech.luminaaicam.ui.theme.StudioSurfaceVariant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FaceMorphSheet(
    state: FaceMorphState,
    previewBitmap: Bitmap?,
    recentPhotos: List<CapturedMediaItem>,
    onSelectFaceA: (Uri) -> Unit,
    onSelectFaceB: (Uri) -> Unit,
    onSwapFaces: () -> Unit,
    onUpdateOptions: (durationSec: Int?, boomerang: Boolean?, alignFaces: Boolean?) -> Unit,
    onPreviewTChange: (Float) -> Unit,
    onGenerateVideo: () -> Unit,
    onPlayResult: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeSlot by remember { mutableStateOf("B") } // Recent tap fills active slot ("A" or "B")

    val pickFaceALauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onSelectFaceA(uri)
    }
    val pickFaceBLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onSelectFaceB(uri)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FaceRetouchingNatural,
                    contentDescription = null,
                    tint = LuminaCyan,
                    modifier = Modifier.size(26.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI 468-pt Face Morph Video",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Piecewise triangular mesh warp + eye pose alignment",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.68f)
                    )
                }
            }

            // Face A & Face B Picker Slots
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FaceSlotCard(
                    title = "Face A (Start)",
                    uri = state.faceAUri,
                    isTargetSlot = activeSlot == "A",
                    accent = LuminaCyan,
                    onClickSlot = { activeSlot = "A" },
                    onPickGallery = {
                        pickFaceALauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = onSwapFaces,
                    enabled = !state.isRendering,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(StudioSurfaceVariant)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = "Swap Faces",
                        tint = LuminaCyan
                    )
                }

                FaceSlotCard(
                    title = "Face B (Target)",
                    uri = state.faceBUri,
                    isTargetSlot = activeSlot == "B",
                    accent = LuminaViolet,
                    onClickSlot = { activeSlot = "B" },
                    onPickGallery = {
                        pickFaceBLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Quick Recent Captures strip to fill selected slot (A or B) in 1 tap
            if (recentPhotos.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Quick fill Face $activeSlot from recent shots:",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        recentPhotos.take(12).forEach { item ->
                            val isA = state.faceAUri == item.uri
                            val isB = state.faceBUri == item.uri
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(
                                        width = if (isA || isB) 2.dp else 1.dp,
                                        color = when {
                                            isA -> LuminaCyan
                                            isB -> LuminaViolet
                                            else -> Color.White.copy(alpha = 0.16f)
                                        },
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable(enabled = !state.isRendering) {
                                        if (activeSlot == "A") {
                                            onSelectFaceA(item.uri)
                                            if (state.faceBUri == null) activeSlot = "B"
                                        } else {
                                            onSelectFaceB(item.uri)
                                        }
                                    }
                            ) {
                                MediaThumbnailImage(
                                    uri = item.uri,
                                    isVideo = false,
                                    contentDescription = item.displayName,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (isA || isB) {
                                    Text(
                                        text = if (isA && isB) "A/B" else if (isA) "A" else "B",
                                        color = Color(0xFF04131E),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .background(if (isA) LuminaCyan else LuminaViolet, RoundedCornerShape(topStart = 6.dp))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Live Interactive Morph Preview + Scrubber
            if (state.isPreparing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioSurfaceVariant)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = LuminaCyan, strokeWidth = 2.5.dp)
                    Text(
                        text = state.statusMessage ?: "Detecting 468 facial landmarks...",
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
            } else if (previewBitmap != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioSurfaceVariant)
                        .border(1.dp, LuminaCyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "Morph preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .height(210.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Morph ${(state.previewT * 100).toInt()}%",
                            color = LuminaCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(66.dp)
                        )
                        Slider(
                            value = state.previewT,
                            onValueChange = onPreviewTChange,
                            colors = SliderDefaults.colors(
                                thumbColor = LuminaCyan,
                                activeTrackColor = LuminaCyan
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Morph Options (Duration, Boomerang, Eye Alignment)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(2, 3, 5).forEach { sec ->
                    val sel = state.durationSec == sec
                    Text(
                        text = "${sec}s",
                        color = if (sel) Color(0xFF04131E) else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sel) LuminaCyan else StudioSurfaceVariant)
                            .clickable(enabled = !state.isRendering) { onUpdateOptions(sec, null, null) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = if (state.boomerang) "Boomerang A→B→A" else "One-Way A→B",
                    color = if (state.boomerang) Color(0xFF04131E) else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (state.boomerang) LuminaViolet else StudioSurfaceVariant)
                        .clickable(enabled = !state.isRendering) { onUpdateOptions(null, !state.boomerang, null) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Text(
                    text = if (state.alignFaces) "Eye Align ON" else "Eye Align OFF",
                    color = if (state.alignFaces) Color(0xFF04131E) else Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (state.alignFaces) LuminaAmber else StudioSurfaceVariant)
                        .clickable(enabled = !state.isRendering) { onUpdateOptions(null, null, !state.alignFaces) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            state.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = LuminaCoral,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (!state.isPreparing && state.errorMessage == null && state.statusMessage != null) {
                Text(
                    text = state.statusMessage,
                    color = LuminaEmerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            if (state.isRendering) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    color = LuminaCyan,
                    trackColor = Color.White.copy(alpha = 0.18f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    enabled = state.faceAUri != null && state.faceBUri != null && !state.isRendering && !state.isPreparing,
                    onClick = onGenerateVideo,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LuminaCyan,
                        contentColor = Color(0xFF04131E)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (state.isRendering) "Rendering..." else "Create Morph Video",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                state.resultVideoUri?.let { outUri ->
                    Button(
                        onClick = { onPlayResult(outUri) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = LuminaEmerald,
                            contentColor = Color(0xFF04131E)
                        )
                    ) {
                        Icon(Icons.Rounded.PlayCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Play", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun FaceSlotCard(
    title: String,
    uri: Uri?,
    isTargetSlot: Boolean,
    accent: Color,
    onClickSlot: () -> Unit,
    onPickGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(StudioSurfaceVariant)
            .border(
                width = if (isTargetSlot) 2.dp else 1.dp,
                color = if (isTargetSlot) accent else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClickSlot)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.85f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF0B111E))
                .clickable(onClick = onPickGallery),
            contentAlignment = Alignment.Center
        ) {
            if (uri != null) {
                AsyncImage(
                    model = uri,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = accent.copy(alpha = 0.85f),
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "Pick Photo",
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 10.sp
                    )
                }
            }
        }
        Text(
            text = if (uri == null) "Tap image to browse" else "Tap image to change",
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 9.sp
        )
    }
}
