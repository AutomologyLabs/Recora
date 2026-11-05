package com.recora.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.recora.app.R
import com.recora.app.data.local.model.GalleryMemory
import com.recora.app.utils.appImagePath

/**
 * Immich-style gallery tile. Photos are the tile: square aspect, no text
 * scrim, one type badge, animated selection with a check circle. Text and
 * audio memories get type-specific layouts so they feel intentional, not
 * like photo cards with text pasted over them.
 */
@androidx.compose.foundation.ExperimentalFoundationApi
@Composable
fun GalleryTile(
    memory: GalleryMemory,
    isSelected: Boolean,
    onClick: (GalleryMemory) -> Unit,
    onLongClick: (GalleryMemory) -> Unit
) {
    val context = LocalContext.current
    val tapHaptics = rememberTapHaptics()
    // The thumbnail is a small preview: the full-size image is only decoded
    // for the viewer. The path check does not touch the disk, so a tile never
    // waits for the file system while it draws.
    val imagePath = appImagePath(
        context.filesDir,
        memory.thumbnailUri ?: memory.imageUri ?: memory.bookmarkImageUrl
    )
    val hasPhoto = imagePath != null

    // Animated selection: inset shrinks, corners round, matte tint fades.
    val inset by animateDpAsState(
        targetValue = if (isSelected) 5.dp else 0.dp,
        animationSpec = tween(durationMillis = 120),
        label = "selection-inset"
    )
    val corner by animateDpAsState(
        targetValue = if (isSelected) 12.dp else 4.dp,
        animationSpec = tween(durationMillis = 120),
        label = "selection-corner"
    )
    val matte by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 120),
        label = "selection-matte"
    )

    val hasAudio = memory.audioFilePath != null
    val hasText = !memory.userText.isNullOrBlank() || !memory.aiTitle.isNullOrBlank()
    val hasBookmark = memory.bookmarkUrl != null

    // TalkBack label for the tile: type plus what the memory is about.
    val typeLabel = when {
        hasPhoto -> stringResource(R.string.gallery_tile_type_photo)
        hasAudio -> stringResource(R.string.gallery_tile_type_audio)
        hasBookmark -> stringResource(R.string.gallery_tile_type_bookmark)
        else -> stringResource(R.string.gallery_tile_type_note)
    }
    val memoryTitle = com.recora.app.domain.displayTitle(
        userTitle = memory.userTitle,
        aiTitle = memory.aiTitle,
        sourceName = memory.sourceName,
        fallback = ""
    ).takeIf { it.isNotBlank() }
    val tileDescription = if (memoryTitle != null) {
        "$typeLabel: $memoryTitle"
    } else {
        typeLabel
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f, matchHeightConstraintsFirst = false)
            .padding(inset)
            .clip(RoundedCornerShape(corner))
            .combinedClickable(
                onClick = {
                    tapHaptics()
                    onClick(memory)
                },
                onLongClick = { onLongClick(memory) }
            )
    ) {
        if (hasPhoto) {
            // Photo tile: the image IS the tile, clean square crop. The
            // gradient behind it shows when the preview is gone.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(memoryPlaceholderGradient(memory.id))
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(imagePath)
                        .crossfade(100)
                        .build(),
                    contentDescription = tileDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            // Non-photo tiles: type-specific layouts.
            when {
                hasAudio -> AudioTile(memory)
                hasBookmark -> BookmarkTile(memory)
                hasText -> TextTile(memory)
                else -> {
                    // Fallback: gradient placeholder for pending captures.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(memoryPlaceholderGradient(memory.id))
                    )
                }
            }
        }

        // Selection matte + check circle
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(matte)
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = stringResource(R.string.common_selected),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(20.dp)
            )
        }

        // Type badge: one small icon top-right, only for non-photo types.
        if (!hasPhoto) {
            val badgeIcon = when {
                hasAudio -> Icons.Outlined.Mic
                hasBookmark -> Icons.Outlined.Bookmark
                hasText -> Icons.Outlined.EditNote
                else -> null
            }
            badgeIcon?.let { icon ->
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(14.dp)
                )
            }
        }

        // Audio-attached badge on photo tiles: small mic bottom-left.
        if (hasPhoto && hasAudio) {
            Icon(
                imageVector = Icons.Filled.Mic,
                contentDescription = "Has audio",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .size(14.dp)
            )
        }

        // Processing indicator: visible overlay badge with spinner for
        // memories waiting for or undergoing AI enrichment.
        if (memory.status == "PENDING" || memory.status == "PROCESSING") {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(18.dp)
                    .background(
                        Color.Black.copy(alpha = 0.5f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.CircularProgressIndicator(
                    strokeWidth = 1.5.dp,
                    color = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/** Text note tile: gradient background with the title, no photo simulation. */
@Composable
private fun TextTile(memory: GalleryMemory) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(memoryPlaceholderGradient(memory.id))
            .padding(10.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = memory.aiTitle ?: memory.userTitle ?: memory.userText ?: stringResource(R.string.memory_card_untitled),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.95f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp
        )
        if (!memory.aiSummary.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = memory.aiSummary!!,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.7f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 11.sp
            )
        }
    }
}

/** Audio tile: gradient with a mic icon + transcript preview. */
@Composable
private fun AudioTile(memory: GalleryMemory) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(memoryPlaceholderGradient(memory.id))
            .padding(10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.Mic,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = memory.aiTitle ?: memory.aiAudioTranscription?.take(60)
                ?: stringResource(R.string.memory_card_untitled),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 12.sp
        )
    }
}

/** Bookmark tile: gradient with a bookmark icon + title. */
@Composable
private fun BookmarkTile(memory: GalleryMemory) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(memoryPlaceholderGradient(memory.id))
            .padding(10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.Bookmark,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = memory.bookmarkTitle ?: memory.aiTitle ?: stringResource(R.string.memory_card_untitled),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 12.sp
        )
    }
}
