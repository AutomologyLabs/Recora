package com.recora.app.ui.screens

import android.text.method.ScrollingMovementMethod
import android.util.TypedValue
import android.widget.TextView
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil.compose.rememberAsyncImagePainter
import com.recora.app.R
import com.recora.app.ui.components.canUseBiometricOrDeviceCredential
import com.recora.app.ui.components.rememberBiometricPrompt
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.remote.dto.ActionDto
import com.recora.app.ui.components.AudioPlayer
import com.recora.app.ui.components.HiddenGateLockedContent
import com.recora.app.ui.components.FullscreenImageViewer
import com.recora.app.ui.components.MarkdownText
import com.recora.app.ui.components.sheets.AddTaskSheet
import com.recora.app.domain.toViewerDetails
import com.recora.app.ui.viewmodels.MemoryDetailViewModel
import com.recora.app.utils.ActionHandler
import com.recora.app.utils.safeAppImagePath
import com.google.accompanist.flowlayout.FlowCrossAxisAlignment
import com.google.accompanist.flowlayout.FlowMainAxisAlignment
import com.google.accompanist.flowlayout.FlowRow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryDetailScreen(
    navController: NavController,
    memoryId: Int,
    viewerContext: com.recora.app.domain.ViewerContext? = null,
    viewModel: MemoryDetailViewModel = hiltViewModel()
) {
    // Viewer session state is persisted so a process death or task switch
    // returns to the same memory and attachment instead of the top.
    var viewerOpen by rememberSaveable { mutableStateOf(false) }
    var viewerMemoryId by rememberSaveable { mutableStateOf(memoryId) }
    var viewerAttachmentIndex by rememberSaveable { mutableStateOf(0) }

    // The browsing context is a small descriptor: the kind of list, its
    // identifier and the selected memory. It never carries the list itself,
    // so a gallery with tens of thousands of memories stays cheap.
    val browsingContext = remember(viewerContext, memoryId) {
        viewerContext ?: com.recora.app.domain.ViewerContext.single(memoryId)
    }

    LaunchedEffect(viewerMemoryId) {
        viewModel.loadMemory(viewerMemoryId)
    }
    LaunchedEffect(browsingContext) {
        viewModel.loadViewerContext(browsingContext)
    }
    val memory by viewModel.memory.collectAsState()
    val viewerMemories by viewModel.viewerMemories.collectAsState()
    val viewerVisibleMemoryId by viewModel.viewerVisibleMemoryId.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val audioProgress by viewModel.audioProgress.collectAsState()
    val audioCurrentTime by viewModel.audioCurrentTime.collectAsState()
    val audioTotalTime by viewModel.audioTotalTime.collectAsState()
    val context = LocalContext.current

    // ==================== HIDDEN VIEW GATE ====================
    // Deep links (recora://detail/{id}) can land directly on a hidden
    // memory. Nothing from the memory renders until the same PIN or
    // device-lock check used by the gallery has passed.
    val hiddenUnlocked by viewModel.hiddenUnlocked.collectAsState()
    val hiddenHasPin by viewModel.hiddenHasPin.collectAsState()
    val hiddenUseDeviceLock by viewModel.hiddenUseDeviceLock.collectAsState()
    val needsHiddenGate = memory?.isHidden == true && !hiddenUnlocked

    LaunchedEffect(memory?.isHidden == true) {
        if (memory?.isHidden == true) viewModel.refreshHiddenGate()
    }

    val deviceLockAvailable = remember(context) { canUseBiometricOrDeviceCredential(context) }
    val promptDeviceLock = rememberBiometricPrompt { viewModel.unlockHiddenWithDeviceLock() }
    val deviceLockTitle = stringResource(R.string.hidden_pin_use_device_lock)
    LaunchedEffect(needsHiddenGate, hiddenUseDeviceLock) {
        if (needsHiddenGate && hiddenUseDeviceLock && deviceLockAvailable) {
            promptDeviceLock(deviceLockTitle)
        }
    }

    if (needsHiddenGate) {
        // When no PIN is set and device lock is available, authenticate
        // directly with biometric instead of showing any PIN dialog.
        if (!hiddenHasPin && deviceLockAvailable) {
            LaunchedEffect(Unit) { promptDeviceLock(deviceLockTitle) }
        }
        HiddenGateLockedContent(
            hasPin = hiddenHasPin || deviceLockAvailable,
            deviceLockAvailable = deviceLockAvailable,
            onDismiss = { navController.navigateUp() },
            onVerify = { pin ->
                if (viewModel.checkHiddenPin(pin)) null
                else context.getString(R.string.hidden_pin_wrong)
            },
            onSetup = { _, _ -> context.getString(R.string.hidden_pin_wrong) },
            onUseDeviceLock = {
                promptDeviceLock(deviceLockTitle)
            }
        )
        return
    }

    val pendingDeletionIntent by viewModel.pendingDeletionIntent.collectAsState()
    val deletionComplete by viewModel.deletionComplete.collectAsState()

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onDeletionConfirmedExternally()
        } else {
            viewModel.clearPendingDeletionIntent()
        }
    }

    LaunchedEffect(pendingDeletionIntent) {
        pendingDeletionIntent?.let { intent ->
            deleteLauncher.launch(
                IntentSenderRequest.Builder(intent).build()
            )
        }
    }

    LaunchedEffect(deletionComplete) {
        if (deletionComplete) {
            // The memory is gone: the viewer must not keep showing it.
            viewerOpen = false
            navController.navigateUp()
        }
    }

    val notePrefix = stringResource(R.string.memory_detail_share_note_prefix)
    val shareChooserTitle = stringResource(R.string.memory_detail_share_chooser_title)
    val shareMemory = { mem: MemoryEntity ->
        val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"

            val sb = StringBuilder()
            if (!mem.aiTitle.isNullOrBlank()) sb.append(mem.aiTitle).append("\n\n")
            if (!mem.aiSummary.isNullOrBlank()) sb.append(mem.aiSummary).append("\n\n")
            if (!mem.userText.isNullOrBlank()) sb.append(notePrefix).append(mem.userText).append("\n\n")
            if (!mem.bookmarkUrl.isNullOrBlank()) sb.append(mem.bookmarkUrl)
            
            putExtra(android.content.Intent.EXTRA_TEXT, sb.toString())
            
            // Share image if available
            val imagePath = safeAppImagePath(context.filesDir, mem.imageUri ?: mem.imageUris?.firstOrNull())
            if (imagePath != null) {
                try {
                    val shareUri = androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.provider",
                        java.io.File(imagePath)
                    )
                    putExtra(android.content.Intent.EXTRA_STREAM, shareUri)
                    type = "image/*"
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: Exception) {
                }
            }
        }
        context.startActivity(android.content.Intent.createChooser(shareIntent, shareChooserTitle))
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    memory?.let { shareMemory(it) }
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Icon(Icons.Default.Share, contentDescription = stringResource(R.string.common_share))
            }
        }
    ) { padding ->
        memory?.let {
            MemoryDetailContent(
                memory = it,
                onNavigateUp = { navController.navigateUp() },
                onEdit = { memory -> navController.navigate("post_capture_edit/${memory.id}") },
                onShare = { memory -> shareMemory(memory) },
                bottomPadding = padding.calculateBottomPadding(),
                onCreateTask = { memory, title, desc, date, time, type ->
                    viewModel.createTask(memory.id, title, desc, date, time, type)
                },
                isPlaying = isPlaying,
                audioProgress = audioProgress,
                audioCurrentTime = audioCurrentTime,
                audioTotalTime = audioTotalTime,
                onPlayAudio = viewModel::playAudio,
                onPauseAudio = viewModel::pauseAudio,
                onSeekAudio = viewModel::seekAudio,
                onDelete = viewModel::deleteMemory,
                onRename = viewModel::renameMemory,
                onOpenRelated = { relatedId ->
                    navController.navigate(com.recora.app.navigation.Screen.Detail.createRoute(relatedId))
                },
                relatedMemories = viewModel.relatedMemories.collectAsState().value,
                viewerMemories = viewerMemories,
                viewerVisibleMemoryId = viewerVisibleMemoryId,
                viewerOpen = viewerOpen,
                viewerMemoryId = viewerMemoryId,
                viewerAttachmentIndex = viewerAttachmentIndex,
                onOpenViewer = { attachmentIndex ->
                    viewerAttachmentIndex = attachmentIndex
                    viewerMemoryId = it.id
                    viewerOpen = true
                },
                onCloseViewer = { viewerOpen = false },
                onViewerPageChanged = { page ->
                    viewerMemoryId = page.memoryId
                    viewerAttachmentIndex = page.attachmentIndex
                    viewModel.onViewerPageChanged(page)
                },
                onViewerPageEdge = { forward ->
                    viewModel.extendViewerWindow(forward)
                },
                onOpenFullDetails = { visibleMemoryId ->
                    // The detail route stays the authoritative place for the
                    // full metadata and the related items.
                    viewerOpen = false
                    navController.navigate(com.recora.app.navigation.Screen.Detail.createRoute(visibleMemoryId))
                }
            )
        } ?: run {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryDetailContent(
    memory: MemoryEntity,
    onNavigateUp: () -> Unit,
    onEdit: (MemoryEntity) -> Unit,
    onShare: (MemoryEntity) -> Unit,
    onCreateTask: (MemoryEntity, String, String, String?, String?, String) -> Unit,
    bottomPadding: Dp,
    isPlaying: Boolean = false,
    audioProgress: Float = 0f,
    audioCurrentTime: String = "00:00",
    audioTotalTime: String = "00:00",
    onPlayAudio: (String) -> Unit = {},
    onPauseAudio: () -> Unit = {},
    onSeekAudio: (Float) -> Unit = {},
    onDelete: (MemoryEntity) -> Unit = {},
    onRename: (String) -> Unit = {},
    onOpenRelated: (Int) -> Unit = {},
    relatedMemories: List<MemoryEntity> = emptyList(),
    viewerMemories: List<MemoryEntity> = emptyList(),
    viewerVisibleMemoryId: Int? = null,
    viewerOpen: Boolean = false,
    viewerMemoryId: Int = 0,
    viewerAttachmentIndex: Int = 0,
    onOpenViewer: (Int) -> Unit = {},
    onCloseViewer: () -> Unit = {},
    onViewerPageChanged: (com.recora.app.domain.ViewerPage) -> Unit = {},
    onViewerPageEdge: (Boolean) -> Unit = {},
    onOpenFullDetails: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val safeImageUris = (memory.imageUris ?: listOfNotNull(memory.imageUri))
        .mapNotNull { safeAppImagePath(context.filesDir, it) }
    // The viewer pages through every image of every memory in the bounded
    // window of the browsing context.
    val viewerFallbackTitle = stringResource(R.string.memory_detail_fallback)
    val viewerEntries = remember(viewerMemories) {
        viewerMemories.map { sibling ->
            com.recora.app.domain.ViewerEntry(
                memoryId = sibling.id,
                uris = (sibling.imageUris ?: listOfNotNull(sibling.imageUri))
                    .mapNotNull { safeAppImagePath(context.filesDir, it) },
                title = com.recora.app.domain.displayTitle(
                    userTitle = sibling.userTitle,
                    aiTitle = sibling.aiTitle,
                    sourceName = sibling.sourceName,
                    fallback = viewerFallbackTitle
                ),
                timestamp = sibling.creationTimestamp
            )
        }
    }
    val viewerPages = remember(viewerEntries) { com.recora.app.domain.buildViewerPages(viewerEntries) }
    val viewerInitialPage = remember(viewerPages, viewerMemoryId, viewerAttachmentIndex) {
        com.recora.app.domain.initialViewerPage(viewerPages, viewerMemoryId, viewerAttachmentIndex)
    }
    // The panel shows the metadata of the memory that is on screen.
    val viewerVisibleMemory = remember(viewerMemories, viewerVisibleMemoryId) {
        viewerMemories.firstOrNull { it.id == viewerVisibleMemoryId }
    }
    val viewerDetails = remember(viewerVisibleMemory, viewerFallbackTitle) {
        viewerVisibleMemory?.toViewerDetails(viewerFallbackTitle)
    }
    var showAddTaskSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current
    var copyConfirmation by remember { mutableStateOf(false) }
    val showDetailsLabel = stringResource(R.string.memory_detail_show_details)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val density = LocalDensity.current
    val listState = rememberLazyListState()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val hasImage = safeImageUris.isNotEmpty()
        
        // Anchors:
        // Top (Expanded): 0f (Sheet covers everything)
        // Collapsed (Bottom): the image stays the hero; only a lip of the sheet
        // peeks above the bottom edge and is dragged up for details.
        // Without an image there is nothing to show behind the sheet, so it
        // starts expanded.

        val expandedOffset = 0f
        val collapsedOffset = if (hasImage) screenHeightPx - with(density) { 80.dp.toPx() } else 0f
        val initialOffset = collapsedOffset
        
        // State for sheet offset
        var sheetOffset by remember { mutableStateOf(initialOffset) }

        // Switching between an image memory and a text memory changes what the
        // sheet should cover, so reset it.
        LaunchedEffect(hasImage) {
            sheetOffset = initialOffset
        }

        // Nested Scroll Connection
        val nestedScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val delta = available.y
                    
                    // If scrolling UP (delta < 0) and sheet is not fully expanded
                    if (delta < 0 && sheetOffset > expandedOffset) {
                        val newOffset = (sheetOffset + delta).coerceAtLeast(expandedOffset)
                        val consumed = newOffset - sheetOffset
                        sheetOffset = newOffset
                        return Offset(0f, consumed) // Consume all delta used for expanding
                    }
                    
                    // If scrolling DOWN (delta > 0) and list is at the top
                    if (delta > 0) {
                        val isAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                        if (isAtTop) {
                            val newOffset = (sheetOffset + delta).coerceAtMost(collapsedOffset)
                            val consumed = newOffset - sheetOffset
                            sheetOffset = newOffset
                            return Offset(0f, consumed) // Consume all delta used for collapsing
                        }
                    }

                    return Offset.Zero
                }
            }
        }

        // 1. Background Image (Fixed) - Carousel if multiple
        val imageUris = safeImageUris
        if (imageUris.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { imageUris.size })
                // Keep the hero image on the attachment the viewer is showing.
                LaunchedEffect(viewerAttachmentIndex, imageUris.size) {
                    if (viewerAttachmentIndex in imageUris.indices && pagerState.currentPage != viewerAttachmentIndex) {
                        pagerState.scrollToPage(viewerAttachmentIndex)
                    }
                }
                androidx.compose.foundation.pager.HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    Image(
                        painter = rememberAsyncImagePainter(model = imageUris[page]),
                        contentDescription = com.recora.app.domain.displayTitle(
                            userTitle = memory.userTitle,
                            aiTitle = memory.aiTitle,
                            sourceName = memory.sourceName,
                            fallback = stringResource(R.string.gallery_untitled_memory)
                        ),
                        // Show the photo as it is; cropping would hide content.
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { onOpenViewer(page) }
                    )
                }
                
                // Page Indicator
                if (imageUris.size > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 100.dp) // Adjust based on sheet position logic
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        repeat(imageUris.size) { iteration ->
                            val color = if (pagerState.currentPage == iteration) Color.White else Color.White.copy(alpha = 0.5f)
                            Box(
                                modifier = Modifier
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .size(8.dp)
                            )
                        }
                    }
                }

                // Gradient overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.3f),
                                    Color.Transparent, 
                                    Color.Black.copy(alpha = 0.7f)
                                )
                            )
                        )
                )
            }
        } else {
             Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
        }

        // 2. Draggable Sheet
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .offset { IntOffset(x = 0, y = sheetOffset.roundToInt()) }
                .nestedScroll(nestedScrollConnection), // Attach nested scroll here
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = MaterialTheme.colorScheme.background,
            tonalElevation = 8.dp,
            shadowElevation = 16.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Drag Handle
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { sheetOffset = expandedOffset }
                        .semantics {
                            contentDescription = showDetailsLabel
                            role = Role.Button
                        }
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                val newOffset = (sheetOffset + delta).coerceIn(expandedOffset, collapsedOffset)
                                sheetOffset = newOffset
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                    )
                }

                // Content List
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 0.dp) 
                ) {
                    // Clears the overlaid back/edit buttons at the top.
                    item { Spacer(modifier = Modifier.height(88.dp)) }

                    // Title & Date
                    item {
                        Text(
                            text = com.recora.app.domain.displayTitle(
                                userTitle = memory.userTitle,
                                aiTitle = memory.aiTitle,
                                sourceName = memory.sourceName,
                                fallback = stringResource(R.string.gallery_untitled_memory)
                            ),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.clickable { showRenameDialog = true }
                        )
                        Text(
                            text = stringResource(R.string.memory_detail_rename_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { showRenameDialog = true }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // Original date only when the source metadata is reliable.
                        val originalDate = memory.sourceModifiedAt?.takeIf { it > 0L }
                        if (originalDate != null) {
                            Text(
                                text = stringResource(
                                    R.string.memory_detail_original_date,
                                    SimpleDateFormat("MMMM dd, yyyy", Locale.getDefault())
                                        .format(Date(originalDate))
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.memory_detail_saved_date,
                                SimpleDateFormat("MMMM dd, yyyy • hh:mm a", Locale.getDefault())
                                    .format(Date(memory.creationTimestamp))
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!memory.sourceName.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.memory_detail_source, memory.sourceName),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        // Share and Edit inside the details panel, so they are
                        // reachable without leaving the sheet.
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { onShare(memory) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.common_share))
                            }
                            OutlinedButton(
                                onClick = { onEdit(memory) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.common_edit))
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }

                    // Text read from the image, copyable in one tap.
                    if (!memory.ocrText.isNullOrBlank()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.TextFields,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            stringResource(R.string.memory_detail_section_ocr),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = memory.ocrText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 5,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    TextButton(
                                        onClick = {
                                            clipboardManager.setText(
                                                androidx.compose.ui.text.AnnotatedString(memory.ocrText)
                                            )
                                            copyConfirmation = true
                                        },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            stringResource(
                                                if (copyConfirmation) R.string.memory_detail_ocr_copied
                                                else R.string.memory_detail_copy_ocr
                                            )
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }

                    // Bookmark Details
                    if (memory.bookmarkUrl != null) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                                shape = RoundedCornerShape(16.dp),
                            onClick = {
                                val bookmarkUri = memory.bookmarkUrl
                                val scheme = runCatching { android.net.Uri.parse(bookmarkUri).scheme }.getOrNull()
                                if (scheme == "http" || scheme == "https") {
                                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(bookmarkUri))
                                    androidx.core.content.ContextCompat.startActivity(context, intent, null)
                                }
                            }
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.memory_detail_section_bookmark), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    
                                    if (!memory.bookmarkTitle.isNullOrBlank()) {
                                        Text(memory.bookmarkTitle, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }
                                    
                                    if (!memory.bookmarkDescription.isNullOrBlank()) {
                                        Text(memory.bookmarkDescription, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        Spacer(modifier = Modifier.height(8.dp))
                                    }
                                    
                                    Text(memory.bookmarkUrl, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }

                    // AI Summary
                    if (!memory.aiSummary.isNullOrBlank()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                                ),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.memory_detail_section_ai_summary), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(memory.aiSummary, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }

                    // Audio Player
                    if (memory.audioFilePath != null) {
                        item {
                            AudioPlayer(
                                audioUri = memory.audioFilePath,
                                isPlaying = isPlaying,
                                progress = audioProgress,
                                durationString = audioTotalTime,
                                currentPositionString = audioCurrentTime,
                                onPlayClick = { if (isPlaying) onPauseAudio() else onPlayAudio(memory.audioFilePath) },
                                onSeek = onSeekAudio
                            )
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }

                    // User Note (Expandable)
                    if (memory.userText != null) {
                        item {
                            ExpandableSection(title = stringResource(R.string.memory_detail_section_your_note), content = memory.userText)
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }

                    // AI Analysis Sections (Expandable)
                    if (memory.aiImageAnalysis != null) {
                        item {
                            ExpandableSection(title = stringResource(R.string.memory_detail_section_image_analysis), content = memory.aiImageAnalysis)
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                    
                    if (memory.aiAudioTranscription != null) {
                        item {
                            ExpandableSection(title = stringResource(R.string.memory_detail_section_audio_transcription), content = memory.aiAudioTranscription)
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }

                    // Tags
                    if (!memory.aiTags.isNullOrEmpty()) {
                        item {
                            Text(stringResource(R.string.memory_detail_section_tags), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                mainAxisAlignment = FlowMainAxisAlignment.Start,
                                crossAxisAlignment = FlowCrossAxisAlignment.Center,
                                mainAxisSpacing = 8.dp,
                                crossAxisSpacing = 8.dp
                            ) {
                                memory.aiTags.forEach { tag ->
                                    SuggestionChip(
                                        onClick = { /* No action */ },
                                        label = { Text(tag) },
                                        colors = SuggestionChipDefaults.suggestionChipColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            labelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        ),
                                        border = null
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                    }

                    // Actions
                    item {
                        Text(stringResource(R.string.memory_detail_section_suggested_actions), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    
                    if (!memory.aiActions.isNullOrEmpty()) {
                        item {
                            val context = LocalContext.current
                            memory.aiActions.forEach { action ->
                                ActionCard(action = action, onAction = {
                                    // Create internal task instead of firing external intent
                                    onCreateTask(
                                        memory,
                                        action.description,
                                        action.description, // Use description as both title and desc for now
                                        action.date,
                                        action.time,
                                        action.type
                                    )
                                })
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }

                    // Related Memories
                    if (relatedMemories.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.memory_detail_related_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            androidx.compose.foundation.lazy.LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(relatedMemories.size) { index ->
                                    val related = relatedMemories[index]
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        ),
                                        onClick = { onOpenRelated(related.id) },
                                        modifier = Modifier.width(140.dp)
                                    ) {
                                        Column {
                                            val relatedImagePath = safeAppImagePath(context.filesDir, related.imageUri)
                                            if (relatedImagePath != null) {
                                                coil.compose.AsyncImage(
                                                    model = relatedImagePath,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(90.dp)
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(90.dp)
                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                                                )
                                            }
                                            Text(
                                                text = com.recora.app.domain.displayTitle(
                                                    userTitle = related.userTitle,
                                                    aiTitle = related.aiTitle,
                                                    sourceName = related.sourceName,
                                                    fallback = stringResource(R.string.gallery_untitled_memory)
                                                ),
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Manual Reminder Button
                    item {
                        OutlinedButton(
                            onClick = { showAddTaskSheet = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.memory_detail_add_manual_reminder), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.memory_detail_add_manual_reminder))
                        }
                    }
                    
                    // Bottom padding
                    item {
                        Spacer(modifier = Modifier.height(bottomPadding + 80.dp))
                    }
                }
            }
        }

        // Top Bar Actions (Floating)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 48.dp, start = 16.dp, end = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onNavigateUp,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }

            IconButton(
                onClick = { onEdit(memory) },
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.common_edit))
            }
        }

        // Stepping to a memory without images leaves nothing to view.
        LaunchedEffect(memory.id, safeImageUris.isEmpty()) {
            if (viewerOpen && safeImageUris.isEmpty()) onCloseViewer()
        }

        if (viewerOpen && viewerPages.isNotEmpty()) {
            FullscreenImageViewer(
                pages = viewerPages,
                initialPage = viewerInitialPage,
                details = viewerDetails,
                onDismissRequest = onCloseViewer,
                onShare = { viewerVisibleMemory?.let { onShare(it) } },
                onEdit = { viewerVisibleMemory?.let { onEdit(it) } },
                onCopyOcr = { text ->
                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(text))
                    copyConfirmation = true
                },
                onTrash = { viewerVisibleMemory?.let { onDelete(it) } },
                onCreateTask = { action ->
                    viewerVisibleMemory?.let { visible ->
                        onCreateTask(
                            visible,
                            action.description,
                            action.description,
                            action.date,
                            action.time,
                            action.type
                        )
                    }
                },
                onOpenDetails = { viewerVisibleMemory?.let { onOpenFullDetails(it.id) } },
                onPageChanged = onViewerPageChanged,
                onPageEdge = onViewerPageEdge
            )
        }

        if (showRenameDialog) {
            androidx.compose.material3.AlertDialog(
                modifier = Modifier.imePadding(),
                onDismissRequest = { showRenameDialog = false },
                title = { Text(stringResource(R.string.memory_detail_rename_title)) },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.memory_detail_rename_placeholder)) }
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            onRename(renameText.trim())
                            showRenameDialog = false
                        }
                    ) { Text(stringResource(R.string.common_save)) }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showRenameDialog = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            )
        }
        
        if (showAddTaskSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAddTaskSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                AddTaskSheet(
                    taskToEdit = null,
                    onDismiss = { showAddTaskSheet = false },
                    onSave = { title, description, date, time, type, _, _ ->
                        onCreateTask(memory, title, description, date.toString(), time, type)
                        showAddTaskSheet = false
                    }
                )
            }
        }
    }
}

@Composable
fun ExpandableSection(title: String, content: String) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) stringResource(R.string.memory_detail_cd_collapse) else stringResource(R.string.memory_detail_cd_expand)
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column {
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    MarkdownText(content, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun ActionCard(action: ActionDto, onAction: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(action.type, style = MaterialTheme.typography.labelMedium)
                Text(action.description, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton(onClick = onAction) {
                Icon(Icons.Default.Check, contentDescription = stringResource(R.string.memory_detail_cd_do_action))
            }
        }
    }
}
