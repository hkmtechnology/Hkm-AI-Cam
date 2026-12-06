package com.hkmtech.luminaaicam.ui.screens

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FaceRetouchingNatural
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hkmtech.luminaaicam.model.CapturedMediaItem
import com.hkmtech.luminaaicam.ui.components.MediaThumbnailImage
import com.hkmtech.luminaaicam.ui.theme.LuminaAmber
import com.hkmtech.luminaaicam.ui.theme.LuminaCoral
import com.hkmtech.luminaaicam.ui.theme.LuminaCyan
import com.hkmtech.luminaaicam.ui.theme.LuminaEmerald
import com.hkmtech.luminaaicam.ui.theme.LuminaViolet
import com.hkmtech.luminaaicam.ui.theme.ObsidianBg
import com.hkmtech.luminaaicam.ui.theme.StudioSurface
import com.hkmtech.luminaaicam.ui.theme.StudioSurfaceVariant

@Composable
fun GalleryScreen(
    mediaItems: List<CapturedMediaItem>,
    searchQuery: String,
    vaultUris: Set<String> = emptySet(),
    isVaultUnlocked: Boolean = false,
    hasVaultPin: Boolean = false,
    onUnlockVaultDevice: () -> Unit = {},
    onUnlockVaultPin: (String) -> Boolean = { false },
    onLockVault: () -> Unit = {},
    onToggleVaultItem: (CapturedMediaItem) -> Unit = {},
    onSearchQueryChange: (String) -> Unit,
    onSelectMedia: (CapturedMediaItem) -> Unit,
    onOpenFaceMorph: () -> Unit = {},
    onDeleteMedia: (CapturedMediaItem) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var pendingDeleteItem by remember { mutableStateOf<CapturedMediaItem?>(null) }
    var viewingVault by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    val vaultCredentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            onUnlockVaultDevice()
            viewingVault = true
        }
    }

    val vaultItems = remember(mediaItems, vaultUris) {
        mediaItems.filter { it.uri.toString() in vaultUris }
    }
    val visibleItems = remember(mediaItems, vaultUris, viewingVault, isVaultUnlocked) {
        if (viewingVault && isVaultUnlocked) {
            mediaItems.filter { it.uri.toString() in vaultUris }
        } else {
            mediaItems.filterNot { it.uri.toString() in vaultUris }
        }
    }

    val filtered = remember(visibleItems, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) visibleItems
        else visibleItems.filter { item ->
            item.displayName.lowercase().contains(q) ||
                (item.aiCaption?.lowercase()?.contains(q) == true) ||
                (item.ocrText?.lowercase()?.contains(q) == true) ||
                item.aiTags.any { it.lowercase().contains(q) } ||
                (q == "video" && item.isVideo) ||
                (q == "photo" && !item.isVideo)
        }
    }

    val quickTags = remember(mediaItems) {
        buildList {
            add("Video")
            add("Photo")
            add("Panorama")
            add("Document")
            mediaItems.flatMap { it.aiTags }.distinct().take(6).forEach { tag ->
                if (!contains(tag)) add(tag)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                    text = if (viewingVault && isVaultUnlocked) "Private Vault" else "hkmtech Gallery",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = "${filtered.size} items • ${if (viewingVault && isVaultUnlocked) "Hidden Vault" else "AI semantic search"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f)
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (viewingVault && isVaultUnlocked) LuminaAmber.copy(alpha = 0.22f) else StudioSurfaceVariant)
                    .border(
                        1.dp,
                        if (viewingVault && isVaultUnlocked) LuminaAmber else Color.White.copy(alpha = 0.22f),
                        RoundedCornerShape(14.dp)
                    )
                    .clickable {
                        if (viewingVault && isVaultUnlocked) {
                            viewingVault = false
                            onLockVault()
                        } else if (isVaultUnlocked) {
                            viewingVault = true
                        } else {
                            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                            @Suppress("DEPRECATION")
                            val intent = if (km != null && km.isDeviceSecure && !hasVaultPin) {
                                km.createConfirmDeviceCredentialIntent(
                                    "Unlock Private Vault",
                                    "Verify screen lock to view hidden photos"
                                )
                            } else null
                            if (intent != null) {
                                vaultCredentialLauncher.launch(intent)
                            } else {
                                pinInput = ""
                                pinError = null
                                showPinDialog = true
                            }
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (viewingVault && isVaultUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                    contentDescription = "Private Vault",
                    tint = if (viewingVault && isVaultUnlocked) LuminaAmber else LuminaEmerald,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (viewingVault && isVaultUnlocked) "Exit Vault" else "Vault (${vaultItems.size})",
                    color = if (viewingVault && isVaultUnlocked) LuminaAmber else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(LuminaCyan.copy(alpha = 0.18f))
                    .border(1.dp, LuminaCyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenFaceMorph)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FaceRetouchingNatural,
                    contentDescription = "Face Morph Video",
                    tint = LuminaCyan,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Face Morph",
                    color = LuminaCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = LuminaCyan
            )
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Search captions, #tags, OCR text...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = LuminaCyan) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }) {
                        Icon(Icons.Rounded.Clear, "Clear", tint = Color.White.copy(alpha = 0.7f))
                    }
                }
            },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = LuminaCyan,
                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickTags.forEach { tag ->
                val selected = searchQuery.equals(tag, ignoreCase = true)
                Text(
                    text = tag,
                    color = if (selected) Color(0xFF06131E) else Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) LuminaViolet else StudioSurfaceVariant)
                        .clickable { onSearchQueryChange(if (selected) "" else tag) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (mediaItems.isEmpty()) "Capture photos or videos to see them here"
                    else "No media matches \"$searchQuery\"",
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 13.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.uri.toString() }) { item ->
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioSurfaceVariant)
                            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                            .clickable { onSelectMedia(item) }
                    ) {
                        MediaThumbnailImage(
                            uri = item.uri,
                            isVideo = item.isVideo,
                            contentDescription = item.aiCaption ?: item.displayName,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (item.isVideo) {
                            Icon(
                                imageVector = Icons.Rounded.PlayCircleOutline,
                                contentDescription = "Video",
                                tint = Color.White,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(32.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(5.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(0xBB070B14))
                                .clickable { onToggleVaultItem(item) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (viewingVault && isVaultUnlocked) Icons.Rounded.LockOpen else Icons.Rounded.VisibilityOff,
                                contentDescription = if (viewingVault && isVaultUnlocked) "Restore to Gallery" else "Move to Vault",
                                tint = LuminaAmber,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(5.dp)
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(0xBB070B14))
                                .clickable { pendingDeleteItem = item },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete",
                                tint = LuminaCoral,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        val badge = item.aiTags.firstOrNull()
                        if (badge != null) {
                            Text(
                                text = badge,
                                color = Color.White,
                                fontSize = 9.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(4.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xAA070B14))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeleteItem?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            containerColor = StudioSurface,
            title = {
                Text(
                    text = if (target.isVideo) "Delete Video?" else "Delete Photo?",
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
                        pendingDeleteItem = null
                        onDeleteMedia(target)
                    }
                ) {
                    Text("Delete", color = LuminaCoral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }

    if (showPinDialog) {
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            containerColor = StudioSurface,
            title = {
                Text(
                    text = if (hasVaultPin) "Unlock Private Vault" else "Create 4-Digit Vault PIN",
                    color = Color.White
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (hasVaultPin) "Enter your Vault passcode to reveal hidden items."
                        else "Set a 4+ digit passcode to lock your hidden Vault.",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { txt ->
                            pinInput = txt.filter { it.isDigit() }.take(8)
                            pinError = null
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        placeholder = { Text("Enter 4+ digit PIN") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LuminaAmber,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )
                    if (pinError != null) {
                        Text(pinError!!, color = LuminaCoral, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (pinInput.length < 4) {
                            pinError = "PIN must be at least 4 digits"
                        } else if (onUnlockVaultPin(pinInput)) {
                            showPinDialog = false
                            viewingVault = true
                        } else {
                            pinError = "Incorrect Vault PIN"
                        }
                    }
                ) {
                    Text(if (hasVaultPin) "Unlock" else "Set & Open", color = LuminaAmber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) {
                    Text("Cancel", color = Color.White)
                }
            }
        )
    }
}
