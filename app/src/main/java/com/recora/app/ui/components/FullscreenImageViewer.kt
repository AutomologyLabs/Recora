package com.recora.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Precision
import com.recora.app.R
import com.recora.app.domain.ViewerPage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Full-screen image viewer.
 *
 * The viewer opens on the image alone: no title, date or action bar. A tap
 * toggles that overlay, and it stays until the user acts again. Horizontal
 * swipes page through the images of the memories in the active list (gallery,
 * search or collection order), a vertical swipe up opens the details panel of
 * the shown memory and a vertical swipe down closes it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullscreenImageViewer(
    pages: List<ViewerPage>,
    initialPage: Int = 0,
    onDismissRequest: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onPageChanged: (ViewerPage) -> Unit = {},
    onShowDetails: () -> Unit = {},
    onCollapseDetails: () -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        var showUiOverlay by remember { mutableStateOf(false) }
        val pagerState = rememberPagerState(
            initialPage = initialPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
            pageCount = { pages.size }
        )
        var scale by remember { mutableStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        val state = rememberTransformableState { zoomChange, offsetChange, _ ->
            scale = (scale * zoomChange).coerceIn(1f, 5f)
            if (scale > 1f) {
                offset += offsetChange
            } else {
                offset = Offset.Zero
            }
        }

        val currentPage = pages.getOrNull(pagerState.currentPage)

        LaunchedEffect(pagerState.currentPage) {
            // Reset zoom when the page changes
            scale = 1f
            offset = Offset.Zero
        }

        // Keep the shown page stable when the list of pages changes (for
        // example when the sibling memories finish loading).
        var lastPage by remember { mutableStateOf<ViewerPage?>(null) }
        LaunchedEffect(pages) {
            val anchor = lastPage
            val target = if (anchor != null) {
                pages.indexOfFirst { it.memoryId == anchor.memoryId && it.attachmentIndex == anchor.attachmentIndex }
            } else {
                -1
            }
            if (target >= 0 && target != pagerState.currentPage) {
                pagerState.scrollToPage(target)
            }
        }

        LaunchedEffect(currentPage) {
            if (currentPage != null) {
                lastPage = currentPage
                onPageChanged(currentPage)
            }
        }

        // Memory-level navigation for the chevrons: the page list is flat, so
        // the neighbouring memories are the neighbouring distinct ids.
        val memoryOrder = pages.map { it.memoryId }.distinct()
        val currentMemoryPosition = currentPage?.let { memoryOrder.indexOf(it.memoryId) } ?: -1
        val previousMemoryPage = memoryOrder.getOrNull(currentMemoryPosition - 1)
            ?.let { id -> pages.indexOfFirst { it.memoryId == id } }
            ?.takeIf { it >= 0 }
        val nextMemoryPage = memoryOrder.getOrNull(currentMemoryPosition + 1)
            ?.let { id -> pages.indexOfFirst { it.memoryId == id } }
            ?.takeIf { it >= 0 }

        val density = LocalDensity.current
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val showDetailsLabel = stringResource(R.string.viewer_show_details)

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectVerticalSwipe(
                            onSwipeUp = onShowDetails,
                            onSwipeDown = onCollapseDetails
                        )
                    }
            ) {
                // Cap every decode at the viewport: swiping must not hold
                // several full-resolution bitmaps in memory.
                val viewportWidthPx = with(density) { maxWidth.roundToPx() }
                val viewportHeightPx = with(density) { maxHeight.roundToPx() }
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    userScrollEnabled = scale == 1f // Disable horizontal scroll when zoomed in
                ) { page ->
                    val pageData = pages.getOrNull(page)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .transformable(state = state, canPan = { scale > 1f })
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { showUiOverlay = !showUiOverlay }
                            .semantics {
                                customActions = listOf(
                                    CustomAccessibilityAction(showDetailsLabel) {
                                        onShowDetails()
                                        true
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (pageData == null) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.BrokenImage,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.6f),
                                    modifier = Modifier.size(48.dp)
                                )
                            }
                        } else {
                            val painter = rememberAsyncImagePainter(
                                model = ImageRequest.Builder(context)
                                    .data(pageData.uri)
                                    .size(viewportWidthPx, viewportHeightPx)
                                    .precision(Precision.INEXACT)
                                    .build()
                            )
                            val painterState = painter.state
                            if (painterState is AsyncImagePainter.State.Error) {
                                // The file is gone or unreadable: say so
                                // instead of showing an empty screen.
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.BrokenImage,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.6f),
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.viewer_image_unavailable),
                                        color = Color.White.copy(alpha = 0.8f),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            } else {
                                Image(
                                    painter = painter,
                                    contentDescription = stringResource(
                                        R.string.fullscreen_cd_image_index,
                                        pageData.title,
                                        page + 1
                                    ),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer(
                                            scaleX = scale,
                                            scaleY = scale,
                                            translationX = offset.x,
                                            translationY = offset.y
                                        ),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    }
                }

                // Memory-wide navigation: jump to the previous/next memory.
                // It belongs to the overlay, so the viewer opens on the image.
                if (showUiOverlay && previousMemoryPage != null) {
                    IconButton(
                        onClick = { scope.launch { pagerState.scrollToPage(previousMemoryPage) } },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 12.dp)
                            .size(48.dp)
                            .background(Color.White.copy(alpha = 0.15f), CircleShape)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.viewer_previous_memory),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                if (showUiOverlay && nextMemoryPage != null) {
                    IconButton(
                        onClick = { scope.launch { pagerState.scrollToPage(nextMemoryPage) } },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 12.dp)
                            .size(48.dp)
                            .background(Color.White.copy(alpha = 0.15f), CircleShape)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.viewer_next_memory),
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Top Overlay
                AnimatedVisibility(
                    visible = showUiOverlay,
                    enter = fadeIn(animationSpec = tween(400)),
                    exit = fadeOut(animationSpec = tween(400)),
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.7f),
                                        Color.Black.copy(alpha = 0.4f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .statusBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Back Button
                            IconButton(
                                onClick = onDismissRequest,
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(Color.White.copy(alpha = 0.15f), CircleShape)
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.common_back),
                                    tint = Color.White,
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            // Action Buttons
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                IconButton(
                                    onClick = onShare,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(Color.White.copy(alpha = 0.15f), CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.Share,
                                        contentDescription = stringResource(R.string.common_share),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        onDismissRequest()
                                        onEdit()
                                    },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(Color.White.copy(alpha = 0.15f), CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.common_edit),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Overlay
                AnimatedVisibility(
                    visible = showUiOverlay,
                    enter = fadeIn(animationSpec = tween(400)),
                    exit = fadeOut(animationSpec = tween(400)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.4f),
                                        Color.Black.copy(alpha = 0.7f)
                                    )
                                )
                            )
                            .navigationBarsPadding()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 24.dp)
                        ) {
                            Text(
                                text = currentPage?.title.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fullscreen_image_caption, pagerState.currentPage + 1, pages.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                                Box(modifier = Modifier.size(3.dp).background(Color.White.copy(alpha = 0.5f), CircleShape))
                                Text(
                                    text = currentPage?.timestamp?.let {
                                        SimpleDateFormat("MMM dd, yyyy", Locale.US).format(Date(it))
                                    }.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Watches raw pointer moves and reports a mostly vertical swipe. It runs in
 * the initial pass, so a vertical swipe is seen before the pager or the zoom
 * gesture can consume it; horizontal moves are left alone.
 */
private suspend fun PointerInputScope.detectVerticalSwipe(
    onSwipeUp: () -> Unit,
    onSwipeDown: () -> Unit
) {
    val threshold = viewConfiguration.touchSlop * 3
    awaitPointerEventScope {
        while (true) {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var totalX = 0f
            var totalY = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val delta = change.positionChange()
                totalX += delta.x
                totalY += delta.y
                if (abs(totalY) > threshold && abs(totalY) > abs(totalX)) {
                    change.consume()
                    if (totalY < 0) onSwipeUp() else onSwipeDown()
                    break
                }
            }
        }
    }
}
