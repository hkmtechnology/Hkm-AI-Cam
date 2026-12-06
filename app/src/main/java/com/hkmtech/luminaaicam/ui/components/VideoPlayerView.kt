package com.hkmtech.luminaaicam.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import com.hkmtech.luminaaicam.ai.CreatorProEngine
import com.hkmtech.luminaaicam.model.FilterPreset
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * In-app hardware-backed video player composable with scrubbable timeline, speed control,
 * still-frame grabber, MP4 range trimmer, mute toggle, and auto-looping playback.
 */
@Composable
fun InAppVideoPlayer(
    videoUri: Uri,
    modifier: Modifier = Modifier,
    asHeicFrameGrab: Boolean = false,
    onSavedToGallery: ((Uri, Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(videoUri) { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var playbackSpeed by remember(videoUri) { mutableFloatStateOf(1f) }
    var durationMs by remember(videoUri) { mutableIntStateOf(0) }
    var currentMs by remember(videoUri) { mutableIntStateOf(0) }
    var isUserScrubbing by remember { mutableStateOf(false) }
    var playbackError by remember(videoUri) { mutableStateOf<String?>(null) }
    var showTrimPanel by remember(videoUri) { mutableStateOf(false) }
    var showFilterStrip by remember(videoUri) { mutableStateOf(false) }
    var selectedFilter by remember(videoUri) { mutableStateOf(FilterPreset.NONE) }
    var trimStartFrac by remember(videoUri) { mutableFloatStateOf(0f) }
    var trimEndFrac by remember(videoUri) { mutableFloatStateOf(1f) }
    var isBusyAction by remember(videoUri) { mutableStateOf(false) }
    var actionStatus by remember(videoUri) { mutableStateOf<String?>(null) }

    LaunchedEffect(isPlaying, videoUri, videoViewRef) {
        while (isPlaying) {
            val vv = videoViewRef
            if (vv != null && !isUserScrubbing) {
                runCatching {
                    val pos = vv.currentPosition
                    if (pos >= 0) currentMs = pos
                    val dur = vv.duration
                    if (dur > 0) durationMs = dur
                }
            }
            delay(150L)
        }
    }

    DisposableEffect(videoUri) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            mediaPlayerRef = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black)
    ) {
        AndroidView(
            factory = { ctx ->
                val container = FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
                val vv = VideoView(ctx).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                    setOnPreparedListener { mp ->
                        mediaPlayerRef = mp
                        mp.isLooping = true
                        val vol = if (isMuted) 0f else 1f
                        mp.setVolume(vol, vol)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && playbackSpeed != 1f) {
                            runCatching { mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed) }
                        }
                        durationMs = mp.duration.coerceAtLeast(1)
                        playbackError = null
                        if (isPlaying) {
                            start()
                        }
                    }
                    setOnErrorListener { _, what, extra ->
                        playbackError = "Cannot play video (code $what/$extra)"
                        isPlaying = false
                        true
                    }
                }
                container.addView(vv)
                videoViewRef = vv
                vv.setVideoURI(videoUri)
                container
            },
            update = { container ->
                val vv = container.getChildAt(0) as? VideoView
                if (vv != null && vv.tag != videoUri.toString()) {
                    vv.tag = videoUri.toString()
                    vv.stopPlayback()
                    vv.setVideoURI(videoUri)
                    vv.start()
                    isPlaying = true
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Tap surface anywhere to toggle Play/Pause
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    val vv = videoViewRef ?: return@clickable
                    if (vv.isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (selectedFilter != FilterPreset.NONE) {
                val filterTint = when (selectedFilter) {
                    FilterPreset.AI_VIVID -> Color(0x2200E5FF)
                    FilterPreset.CINEMATIC -> Color(0x26FF9800)
                    FilterPreset.LEICA_MONO -> Color(0x44101014)
                    FilterPreset.WARM_FILM -> Color(0x24FFB347)
                    FilterPreset.CYBER_NEON -> Color(0x28D500F9)
                    else -> Color(0x18FFFFFF)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(filterTint)
                )
            }
            if (!isPlaying && playbackError == null) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA070C17)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }
            playbackError?.let { err ->
                Text(
                    text = err,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xCC111827))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }

        // Bottom Scrubber, Creator Tools & Transport Controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xBC070B14))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            actionStatus?.let { msg ->
                Text(
                    text = msg,
                    color = LuminaEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xCC0D1829))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            if (showFilterStrip) {
                val videoFilters = remember {
                    listOf(
                        FilterPreset.NONE,
                        FilterPreset.AI_VIVID,
                        FilterPreset.CINEMATIC,
                        FilterPreset.LEICA_MONO,
                        FilterPreset.WARM_FILM,
                        FilterPreset.CYBER_NEON
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    videoFilters.forEach { preset ->
                        val sel = selectedFilter == preset
                        Text(
                            text = preset.label,
                            color = if (sel) Color(0xFF06131E) else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) LuminaViolet else Color.White.copy(alpha = 0.14f))
                                .clickable { selectedFilter = preset }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (showTrimPanel && durationMs > 500) {
                val trimStartMs = (trimStartFrac * durationMs).toLong().coerceAtLeast(0L)
                val trimEndMs = (trimEndFrac * durationMs).toLong().coerceAtLeast(trimStartMs + 250L)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xDD0F172A))
                        .border(1.dp, LuminaCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Trim ${formatVideoMs(trimStartMs.toInt())} - ${formatVideoMs(trimEndMs.toInt())}",
                            color = LuminaCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Button(
                            enabled = !isBusyAction && trimEndMs - trimStartMs >= 300L,
                            onClick = {
                                if (isBusyAction) return@Button
                                isBusyAction = true
                                actionStatus = "Exporting trimmed clip..."
                                scope.launch {
                                    val outUri = withContext(Dispatchers.IO) {
                                        CreatorProEngine.trimMp4Video(
                                            context = context,
                                            inputUri = videoUri,
                                            startMs = trimStartMs,
                                            endMs = trimEndMs
                                        )
                                    }
                                    isBusyAction = false
                                    if (outUri != null) {
                                        showTrimPanel = false
                                        actionStatus = "Saved trimmed MP4"
                                        onSavedToGallery?.invoke(outUri, true)
                                    } else {
                                        actionStatus = "Trim failed for this clip"
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = LuminaCyan,
                                contentColor = Color(0xFF04131D)
                            )
                        ) {
                            if (isBusyAction) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF04131D)
                                )
                            } else {
                                Text("Export Trim", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    RangeSlider(
                        value = trimStartFrac..trimEndFrac,
                        onValueChange = { range ->
                            val minGap = (300f / durationMs.coerceAtLeast(600)).coerceIn(0.02f, 0.25f)
                            trimStartFrac = range.start.coerceIn(0f, 1f - minGap)
                            trimEndFrac = range.endInclusive.coerceAtLeast(trimStartFrac + minGap).coerceAtMost(1f)
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = LuminaCyan,
                            activeTrackColor = LuminaCyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            val safeDur = durationMs.coerceAtLeast(1)
            Slider(
                value = (currentMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f),
                onValueChange = { frac ->
                    isUserScrubbing = true
                    currentMs = (frac * safeDur).toInt()
                },
                onValueChangeFinished = {
                    val target = currentMs
                    videoViewRef?.seekTo(target)
                    isUserScrubbing = false
                },
                colors = SliderDefaults.colors(
                    thumbColor = LuminaCyan,
                    activeTrackColor = LuminaCyan,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Playback Speed, Frame Grab & Trim row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0.5f, 1f, 1.5f, 2f).forEach { spd ->
                    val sel = playbackSpeed == spd
                    val spdLabel = if (spd == 1f) "1x" else "${spd}x"
                    Text(
                        text = spdLabel,
                        color = if (sel) Color(0xFF05131E) else Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) LuminaCyan else Color.White.copy(alpha = 0.14f))
                            .clickable {
                                playbackSpeed = spd
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                    val mp = mediaPlayerRef
                                    val wasPlaying = videoViewRef?.isPlaying == true
                                    if (mp != null) {
                                        runCatching {
                                            mp.playbackParams = mp.playbackParams.setSpeed(spd)
                                            if (!wasPlaying) videoViewRef?.pause()
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f, fill = false))
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable(enabled = !isBusyAction) {
                            isBusyAction = true
                            val grabMs = currentMs.toLong().coerceAtLeast(0L)
                            scope.launch {
                                val saved = withContext(Dispatchers.IO) {
                                    CreatorProEngine.extractVideoFrameToGallery(
                                        context = context,
                                        videoUri = videoUri,
                                        positionMs = grabMs,
                                        asHeic = asHeicFrameGrab
                                    )
                                }
                                isBusyAction = false
                                if (saved != null) {
                                    actionStatus = "Grabbed ${if (asHeicFrameGrab) "HEIC" else "JPG"} frame"
                                    onSavedToGallery?.invoke(saved, false)
                                } else {
                                    actionStatus = "Could not extract frame"
                                }
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = "Grab Frame",
                        tint = LuminaEmerald,
                        modifier = Modifier.size(13.dp)
                    )
                    Text("Grab Frame", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (showFilterStrip || selectedFilter != FilterPreset.NONE) LuminaViolet.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f))
                        .clickable(enabled = !isBusyAction) { showFilterStrip = !showFilterStrip }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = "Video Filter",
                        tint = LuminaViolet,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (selectedFilter == FilterPreset.NONE) "Filter" else selectedFilter.label,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                val hasEditsToExport = selectedFilter != FilterPreset.NONE ||
                    isMuted ||
                    kotlin.math.abs(playbackSpeed - 1f) > 0.05f ||
                    trimStartFrac > 0.01f ||
                    trimEndFrac < 0.99f
                if (hasEditsToExport && durationMs > 300) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(LuminaEmerald.copy(alpha = 0.25f))
                            .border(1.dp, LuminaEmerald.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                            .clickable(enabled = !isBusyAction) {
                                isBusyAction = true
                                actionStatus = "Exporting edited MP4..."
                                val startMs = (trimStartFrac * durationMs).toLong().coerceAtLeast(0L)
                                val endMs = (trimEndFrac * durationMs).toLong().coerceAtLeast(startMs + 300L)
                                scope.launch {
                                    val outUri = withContext(Dispatchers.IO) {
                                        CreatorProEngine.bakeEditedMp4(
                                            context = context,
                                            inputUri = videoUri,
                                            trimStartMs = startMs,
                                            trimEndMs = endMs,
                                            speed = playbackSpeed,
                                            muteAudio = isMuted,
                                            filterPreset = selectedFilter
                                        )
                                    }
                                    isBusyAction = false
                                    if (outUri != null) {
                                        actionStatus = "Saved edited MP4!"
                                        onSavedToGallery?.invoke(outUri, true)
                                    } else {
                                        actionStatus = "Video export failed"
                                    }
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = "Export Video Mix",
                            tint = LuminaEmerald,
                            modifier = Modifier.size(13.dp)
                        )
                        Text("Save Video", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (showTrimPanel) LuminaCyan.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.14f))
                        .clickable(enabled = durationMs > 500) { showTrimPanel = !showTrimPanel }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCut,
                        contentDescription = "Trim Video",
                        tint = LuminaCyan,
                        modifier = Modifier.size(13.dp)
                    )
                    Text("Trim", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            val vv = videoViewRef ?: return@IconButton
                            if (vv.isPlaying) {
                                vv.pause()
                                isPlaying = false
                            } else {
                                vv.start()
                                isPlaying = true
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = "${formatVideoMs(currentMs)} / ${formatVideoMs(durationMs)}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                IconButton(
                    onClick = {
                        isMuted = !isMuted
                        val v = if (isMuted) 0f else 1f
                        runCatching { mediaPlayerRef?.setVolume(v, v) }
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (isMuted) "Unmute" else "Mute",
                        tint = if (isMuted) Color.White.copy(alpha = 0.6f) else LuminaCyan
                    )
                }
            }
        }
    }
}

private fun formatVideoMs(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format("%02d:%02d", m, s)
}

object VideoThumbnailCache {
    private val cache = LruCache<String, Bitmap>(48)

    suspend fun loadVideoThumbnail(context: Context, uri: Uri): Bitmap? {
        val key = uri.toString()
        cache.get(key)?.let { return it }

        val bmp = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.loadThumbnail(uri, Size(360, 360), null)
                } else {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
            }.getOrNull()
        }
        if (bmp != null) {
            cache.put(key, bmp)
        }
        return bmp
    }
}

@Composable
fun MediaThumbnailImage(
    uri: Uri,
    isVideo: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    if (!isVideo) {
        val context = LocalContext.current
        var fallbackThumb by remember(uri) { mutableStateOf<Bitmap?>(null) }
        var coilFailed by remember(uri) { mutableStateOf(false) }

        LaunchedEffect(coilFailed, uri) {
            if (coilFailed && fallbackThumb == null) {
                fallbackThumb = withContext(Dispatchers.IO) {
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            context.contentResolver.loadThumbnail(uri, Size(480, 480), null)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            val src = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
                            android.graphics.ImageDecoder.decodeBitmap(src) { d, info, _ ->
                                val scale = 480f / maxOf(info.size.width, info.size.height, 1)
                                if (scale < 1f) {
                                    d.setTargetSize(
                                        (info.size.width * scale).toInt().coerceAtLeast(1),
                                        (info.size.height * scale).toInt().coerceAtLeast(1)
                                    )
                                }
                            }
                        } else null
                    }.getOrNull()
                }
            }
        }

        if (fallbackThumb != null) {
            Image(
                bitmap = fallbackThumb!!.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        } else {
            AsyncImage(
                model = uri,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { coilFailed = true },
                modifier = modifier
            )
        }
    } else {
        val context = LocalContext.current
        var videoThumb by remember(uri) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(uri) {
            videoThumb = VideoThumbnailCache.loadVideoThumbnail(context, uri)
        }
        if (videoThumb != null) {
            Image(
                bitmap = videoThumb!!.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        } else {
            Box(modifier = modifier.background(Color(0xFF151C2C)))
        }
    }
}
