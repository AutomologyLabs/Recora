package com.recora.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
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
import androidx.compose.ui.platform.LocalResources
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
import com.google.accompanist.flowlayout.FlowRow
import com.recora.app.R
import com.recora.app.data.remote.dto.ActionDto
import com.recora.app.domain.ViewerDetails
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
 * the shown memory inside the viewer and a vertical swipe down closes it
 * again. The panel belongs to the viewer, so the detail route behind it stays
 * untouched.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullscreenImageViewer(
    pages: List<ViewerPage>,
    initialPage: Int = 0,
    details: ViewerDetails? = null,
    onDismissRequest: () -> Unit,
    onShare: () -> Unit = {},
    onEdit: () -> Unit = {},
    onCopyOcr: (String) -> Unit = {},
    onTrash: () -> Unit = {},
    onCreateTask: (ActionDto) -> Unit = {},
    onOpenDetails: () -> Unit = {},
    onPageChanged: (ViewerPage) -> Unit = {},
    onPageEdge: (forward: Boolean) -> Unit = {}
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        var showUiOverlay by remember { mutableStateOf(false) }
        var detailsVisible by remember { mutableStateOf(false) }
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
            // Nothing was shown yet: the pages arrived after the viewer
            // opened, so the restored selection decides the first page.
            val target = com.recora.app.domain.viewerTargetPage(pages, lastPage, initialPage)
            if (target != pagerState.currentPage) {
                pagerState.scrollToPage(target)
            }
        }

        LaunchedEffect(currentPage) {
            if (currentPage != null) {
                lastPage = currentPage
                onPageChanged(currentPage)
            }
        }

        // The window of the browsing context is bounded, so the viewer asks
        // for more neighbours when it reaches an edge.
        LaunchedEffect(pagerState.currentPage, pages.size) {
            if (pages.isEmpty()) return@LaunchedEffect
            if (pagerState.currentPage >= pages.size - 2) onPageEdge(true)
            if (pagerState.currentPage <= 1) onPageEdge(false)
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
                            onSwipeUp = { detailsVisible = true },
                            onSwipeDown = { detailsVisible = false }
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
                                        detailsVisible = true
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

                // The details panel belongs to the viewer: a swipe up opens it
                // here, so the detail route behind the viewer is untouched.
                details?.let { visibleDetails ->
                    AnimatedVisibility(
                        visible = detailsVisible,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter)
                    ) {
                        ViewerDetailsPanel(
                            details = visibleDetails,
                            onShare = onShare,
                            onEdit = onEdit,
                            onCopyOcr = onCopyOcr,
                            onTrash = onTrash,
                            onCreateTask = onCreateTask,
                            onOpenDetails = onOpenDetails,
                            modifier = Modifier.navigationBarsPadding()
                        )
                    }
                }
            }
        }
    }
}

/**
 * The bottom details panel of the full-screen viewer. It shows the metadata
 * and the actions of the memory that is currently visible.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ViewerDetailsPanel(
    details: ViewerDetails,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onCopyOcr: (String) -> Unit,
    onTrash: () -> Unit,
    onCreateTask: (ActionDto) -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val locale = LocalResources.current.configuration.locales[0]
    val statusLabel = when (details.status) {
        "PENDING" -> stringResource(R.string.indexing_status_queued)
        "PROCESSING" -> stringResource(R.string.indexing_status_processing)
        "FAILED" -> stringResource(R.string.indexing_status_failed)
        else -> null
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = 8.dp,
        shadowElevation = 16.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(40.dp)
                    .height(4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), CircleShape)
            )
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = details.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = SimpleDateFormat("MMM dd, yyyy", locale)
                        .format(Date(details.timestamp)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                details.sourceName?.takeIf { it.isNotBlank() }?.let { source ->
                    Text(
                        text = source,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            statusLabel?.let { label ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            details.originalDate?.let { original ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        R.string.memory_detail_original_date,
                        SimpleDateFormat("MMMM dd, yyyy", locale).format(Date(original))
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            details.summary?.let { summary ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (details.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    details.tags.take(4).forEach { tag ->
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.secondaryContainer,
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            details.ocrText?.let { ocr ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.memory_detail_section_ocr),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = ocr,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (details.actions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                details.actions.take(2).forEach { action ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(
                            onClick = { onCreateTask(action) },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = stringResource(R.string.memory_detail_cd_do_action),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = action.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ViewerPanelAction(
                    icon = Icons.Default.Share,
                    label = stringResource(R.string.common_share),
                    onClick = onShare
                )
                ViewerPanelAction(
                    icon = Icons.Default.Edit,
                    label = stringResource(R.string.common_edit),
                    onClick = onEdit
                )
                details.ocrText?.let { ocr ->
                    ViewerPanelAction(
                        icon = Icons.Default.ContentCopy,
                        label = stringResource(R.string.memory_detail_copy_ocr),
                        onClick = { onCopyOcr(ocr) }
                    )
                }
                details.actions.firstOrNull()?.let { action ->
                    ViewerPanelAction(
                        icon = Icons.Default.AddTask,
                        label = stringResource(R.string.tasks_cd_add_task),
                        onClick = { onCreateTask(action) }
                    )
                }
                ViewerPanelAction(
                    icon = Icons.Default.Delete,
                    label = stringResource(R.string.gallery_button_move_to_trash),
                    onClick = onTrash
                )
                ViewerPanelAction(
                    icon = Icons.Default.OpenInNew,
                    label = stringResource(R.string.viewer_open_details),
                    onClick = onOpenDetails
                )
            }
        }
    }
}

/** One action button of the viewer's details panel. */
@Composable
private fun ViewerPanelAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    TextButton(onClick = onClick) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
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
