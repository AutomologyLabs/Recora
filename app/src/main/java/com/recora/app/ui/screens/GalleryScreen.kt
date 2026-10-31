package com.recora.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.recora.app.R
import com.recora.app.navigation.Screen
import com.recora.app.ui.components.MemoryCard
import com.recora.app.ui.components.canUseBiometricOrDeviceCredential
import com.recora.app.ui.components.rememberBiometricPrompt
import com.recora.app.ui.components.memoryPlaceholderGradient
import com.recora.app.ui.components.HiddenPinSetupDialog
import com.recora.app.ui.components.HiddenPinVerifyDialog
import com.recora.app.ui.viewmodels.GalleryViewModel
import com.recora.app.data.local.entity.MemoryEntity
import kotlinx.coroutines.launch

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import coil.compose.rememberAsyncImagePainter
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import java.util.Random
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.saveable.rememberSaveable
import com.recora.app.domain.TimelineZoom
import com.recora.app.domain.SECTION_TITLE_TODAY
import com.recora.app.domain.SECTION_TITLE_YESTERDAY
import com.recora.app.domain.groupMemoriesByZoom
import com.recora.app.domain.zoomedIn
import com.recora.app.domain.zoomedOut
import java.time.ZoneId
import java.util.Locale
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.drawBehind
import com.recora.app.ui.components.CollectionCard
import com.recora.app.ui.components.sheets.CreateCollectionSheet
import com.recora.app.ui.components.sheets.SelectCollectionSheet
import android.provider.MediaStore

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun GalleryScreen(
    navController: NavController,
    viewModel: GalleryViewModel = hiltViewModel(),
    openAddSheet: Boolean = false
) {
    val collections by viewModel.collections.collectAsState()
    val memories by viewModel.memories.collectAsState()
    val searchText by viewModel.searchText.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val hasActiveSearch by viewModel.hasActiveSearch.collectAsState()
    val recentQueries by viewModel.recentQueries.collectAsState()
    val indexingCounts by viewModel.indexingCounts.collectAsState()
    val failedMemories by viewModel.failedMemories.collectAsState()
    val backgroundProcessingPaused by viewModel.backgroundProcessingPaused.collectAsState()
    val localModelReady by viewModel.localModelReady.collectAsState()
    var timelineZoom by rememberSaveable { mutableStateOf(TimelineZoom.DAYS) }
    val sections = remember(memories, timelineZoom, selectedFilter) {
        if (selectedFilter == "Trash" || selectedFilter == "Hidden") emptyList()
        else groupMemoriesByZoom(
            memories,
            timelineZoom,
            ZoneId.systemDefault(),
            System.currentTimeMillis(),
            Locale.getDefault()
        )
    }
    val highlightTag by viewModel.highlightTag.collectAsState()
    val highlightMemories by viewModel.highlightMemories.collectAsState()
    val selectionModeActive by viewModel.selectionModeActive.collectAsState()
    val selectedMemoryIds by viewModel.selectedMemoryIds.collectAsState()

    // The viewer gets a small browsing context instead of the whole list of
    // ids: the gallery (or the active search) and the selected memory.
    val galleryViewerContext: (Int) -> com.recora.app.domain.ViewerContext = { memoryId ->
        val query = searchText.trim()
        if (query.isBlank()) {
            com.recora.app.domain.ViewerContext.gallery(memoryId)
        } else {
            com.recora.app.domain.ViewerContext.search(memoryId, query, selectedFilter)
        }
    }

    // ==================== HIDDEN VIEW GATE ====================
    val hiddenHasPin by viewModel.hiddenHasPin.collectAsState()
    val hiddenUnlocked by viewModel.hiddenUnlocked.collectAsState()
    val hiddenUseDeviceLock by viewModel.hiddenUseDeviceLock.collectAsState()
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val deviceLockAvailable = remember(appContext) { canUseBiometricOrDeviceCredential(appContext) }
    val promptDeviceLock = rememberBiometricPrompt { viewModel.unlockHiddenWithDeviceLock() }
    val deviceLockTitle = stringResource(R.string.hidden_pin_use_device_lock)

    fun launchDeviceLock() {
        promptDeviceLock(deviceLockTitle)
    }

    // Leaving the Hidden view re-locks it; entering refreshes the stored PIN
    // state so a freshly set or cleared PIN is always reflected.
    LaunchedEffect(selectedFilter) {
        if (selectedFilter == "Hidden") {
            viewModel.refreshHiddenPinState()
        } else {
            viewModel.lockHidden()
        }
    }

    val showHiddenGate = selectedFilter == "Hidden" && !hiddenUnlocked
    var showForgotPinConfirm by remember { mutableStateOf(false) }

    // When the user prefers device-lock auth, fire the system prompt the
    // moment the gate appears instead of showing a PIN field.
    LaunchedEffect(showHiddenGate, hiddenUseDeviceLock) {
        if (showHiddenGate && hiddenUseDeviceLock && deviceLockAvailable) {
            launchDeviceLock()
        }
    }

    val sheetState = rememberModalBottomSheetState()
    var showBottomSheet by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Primary destinations live in a navigation drawer, not in a popup menu.
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val closeDrawer: (() -> Unit) -> Unit = { action ->
        coroutineScope.launch {
            drawerState.close()
            action()
        }
    }

    // Reversible actions (trash, hide) offer a one-tap undo.
    val showUndo: (Int, () -> Unit) -> Unit = { messageRes, action ->
        coroutineScope.launch {
            val result = snackbarHostState.showSnackbar(
                message = appContext.getString(messageRes),
                actionLabel = appContext.getString(R.string.common_undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) {
                action()
            }
        }
    }
    val gridState = rememberLazyGridState()

    // Pinch controls grid density: 2 columns (large photos) to 5 (max
    // quantity). Persisted in Settings so it survives app restarts, and
    // scroll position is preserved across the reflow, matching Immich.
    val gridColumns by viewModel.gridColumnsFlow
        .collectAsState(initial = 3)
    val hapticFeedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    var restoreIndex by remember { mutableStateOf(0) }

    // Deletion Permission Launcher
    val pendingDeletionIntent by viewModel.pendingDeletionIntent.collectAsState()
    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            // User approved deletion, retry the operation
            // Since we don't know which specific memory caused it in the batch,
            // simplest specific retry or continue batch would be needed.
            // For now, re-triggering batch delete handles remaining selected items.
            viewModel.deleteSelectedMemories()
        } else {
            viewModel.clearPendingDeletionIntent()
        }
    }

    LaunchedEffect(pendingDeletionIntent) {
        pendingDeletionIntent?.let { intent ->
            deleteLauncher.launch(
                androidx.activity.result.IntentSenderRequest.Builder(intent).build()
            )
        }
    }

    // Manual image import uses the system Photo Picker: it needs no broad
    // media permission and can return many images in one operation.
    var isStagingImport by remember { mutableStateOf(false) }

    // Stages the picked images into app-private storage and opens the
    // composer. A single image goes straight there; several images travel
    // through the pending import store so routes never carry a URI list.
    val startImport: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty() && !isStagingImport) {
            coroutineScope.launch {
                isStagingImport = true
                try {
                    val staged = viewModel.stageImportImages(uris)
                    if (staged.uris.isEmpty()) {
                        Unit
                    } else if (staged.uris.size == 1) {
                        navController.navigate(Screen.PostCapture.createRoute(imageUri = staged.uris.first())) {
                            popUpTo(Screen.Gallery.route) { inclusive = false }
                        }
                    } else {
                        viewModel.savePendingImport(staged.uris)
                        navController.navigate(
                            Screen.PostCapture.createRoute(pendingImages = staged.uris.size)
                        ) {
                            popUpTo(Screen.Gallery.route) { inclusive = false }
                        }
                    }
                    // Images that could not be read are reported instead of
                    // silently disappearing from the selection.
                    if (staged.failedCount > 0) {
                        snackbarHostState.showSnackbar(
                            appContext.getString(R.string.import_failed_count, staged.failedCount)
                        )
                    }
                } finally {
                    isStagingImport = false
                }
            }
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            maxItems = MediaStore.getPickImagesMaxLimit()
        )
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) startImport(uris)
    }

    var showMemoryOptionsSheet by remember { mutableStateOf(false) }
    var selectedMemoryForOptions by remember { mutableStateOf<MemoryEntity?>(null) }
    var showDeleteMultipleMemoriesDialog by remember { mutableStateOf(false) }
    var showCreateCollectionDialog by remember { mutableStateOf(false) }
    var showAddToCollectionSheet by remember { mutableStateOf(false) }
    var showStatsSheet by remember { mutableStateOf(false) }
    var showIndexingSheet by remember { mutableStateOf(false) }
    
    val heatMapData by viewModel.heatMapData.collectAsState()

    // Filters and the timeline zoom chips only appear while the search
    // field is being used (or a filter is already active), keeping the
    // home screen clean: search bar and memories, nothing else.
    val searchInteractionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val searchFocused by searchInteractionSource.collectIsFocusedAsState()

    // Header Height State for Padding
    val localDensity = LocalDensity.current
    var headerHeightDp by remember { mutableStateOf(0.dp) }

    // The search controls scroll with the grid, so they are only reachable
    // again by scrolling back to the top of the list.
    val scrolledAwayFromTop by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0
        }
    }

    // Restore scroll position after a pinch column change so the
    // same content stays in view instead of jumping to the top.
    LaunchedEffect(gridColumns) {
        if (restoreIndex > 0) {
            runCatching { gridState.scrollToItem(restoreIndex, 0) }
            restoreIndex = 0
        }
    }

    // Handle shortcut to open add sheet
    LaunchedEffect(openAddSheet) {
        if (openAddSheet) {
            showBottomSheet = true
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            // The sheet keeps the drawer narrow and leaves the rest of the
            // screen as a scrim that closes the drawer when it is tapped.
            ModalDrawerSheet {
                GalleryDrawerContent(
                    selectedFilter = selectedFilter,
                    indexingFailed = indexingCounts.failed,
                    onSelectFilter = { filter -> closeDrawer { viewModel.onFilterSelected(filter) } },
                    onTasks = { closeDrawer { navController.navigate(Screen.TaskManager.createRoute()) } },
                    onActivityStats = { closeDrawer { showStatsSheet = true } },
                    onIndexingStatus = { closeDrawer { showIndexingSheet = true } },
                    onSettings = { closeDrawer { navController.navigate(Screen.Settings.route) } }
                )
            }
        }
    ) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            when {
                // Copying the selection into app-private storage takes a
                // moment for large selections, so it is shown as progress.
                isStagingImport -> {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(40.dp)
                    )
                }
                !selectionModeActive -> {
                    if (selectedFilter == "Collections") {
                        FloatingActionButton(
                            onClick = { showCreateCollectionDialog = true },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = stringResource(R.string.gallery_cd_create_collection))
                        }
                    } else {
                        FloatingActionButton(
                            onClick = { showBottomSheet = true },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ) {
                            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.gallery_cd_add_memory))
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            if (selectedFilter == "Collections") {
                 LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = headerHeightDp + 16.dp,
                        bottom = padding.calculateBottomPadding() + 80.dp,
                        start = 16.dp,
                        end = 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(collections, key = { it.id }) { collection ->
                        CollectionCard(
                            name = collection.name,
                            description = collection.description,
                            onClick = { navController.navigate(Screen.CollectionDetail.createRoute(collection.id)) }
                        )
                    }
                    if (collections.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.surfaceVariant)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(stringResource(R.string.gallery_no_collections), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            } else {
                val isTrashView = selectedFilter == "Trash"
                val isHiddenView = selectedFilter == "Hidden"
                // key(gridColumns) forces the grid to fully re-create and
                // re-measure every tile when the column count changes,
                // so aspectRatio(1f) computes the correct height for the
                // new cell width instead of reusing cached measurements.
                androidx.compose.runtime.key(gridColumns) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(gridColumns.coerceIn(2, 5)),
                    modifier = Modifier
                        .fillMaxSize()
                        .pinchZoomDetector(
                            enabled = !selectionModeActive,
                            onZoomOut = {
                                restoreIndex = gridState.firstVisibleItemIndex
                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                viewModel.setGridColumns((gridColumns - 1).coerceAtLeast(2))
                            },
                            onZoomIn = {
                                restoreIndex = gridState.firstVisibleItemIndex
                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                viewModel.setGridColumns((gridColumns + 1).coerceAtMost(5))
                            }
                        ),
                    contentPadding = PaddingValues(
                        // Content starts exactly where the header ends
                        top = headerHeightDp + 16.dp,
                        bottom = padding.calculateBottomPadding() + 80.dp,
                        start = 12.dp,
                        end = 12.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {

                    // The search controls live inside the scrolling grid, so
                    // a vertical gesture over them scrolls the results.
                    item(span = { GridItemSpan(gridColumns.coerceIn(2, 5)) }, key = "search-controls") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Collapsible Search Bar & Filters (Drop Down)
                            AnimatedVisibility(
                                visible = !selectionModeActive,
                                enter = androidx.compose.animation.expandVertically() + fadeIn(),
                                exit = androidx.compose.animation.shrinkVertically() + fadeOut()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                ) {
                                    // Search Bar
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                    ) {
                                        TextField(
                                            value = searchText,
                                            onValueChange = viewModel::onSearchTextChange,
                                            interactionSource = searchInteractionSource,
                                            modifier = Modifier.fillMaxWidth(),
                                            placeholder = { Text(stringResource(R.string.gallery_search_placeholder), style = MaterialTheme.typography.bodyLarge) },
                                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = stringResource(R.string.gallery_cd_search)) },
                                            trailingIcon = {
                                                if (searchText.isNotEmpty()) {
                                                    IconButton(
                                                        onClick = { viewModel.clearSearchQuery() },
                                                        modifier = Modifier.size(48.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Default.Close,
                                                            contentDescription = stringResource(R.string.gallery_search_clear_query)
                                                        )
                                                    }
                                                }
                                            },
                                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                                imeAction = androidx.compose.ui.text.input.ImeAction.Search
                                            ),
                                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                                onSearch = {
                                                    viewModel.submitSearch(searchText)
                                                }
                                            ),
                                            shape = RoundedCornerShape(24.dp),
                                            colors = TextFieldDefaults.colors(
                                                focusedIndicatorColor = Color.Transparent,
                                                unfocusedIndicatorColor = Color.Transparent,
                                                disabledIndicatorColor = Color.Transparent,
                                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                            singleLine = true
                                        )
                                    }

                                    // Filters appear only while the search bar is in
                                    // use, or when a filter beyond All is active so the
                                    // current view stays indicated and one tap away
                                    // from being cleared.
                                    val filtersRelevant = searchFocused || selectedFilter != "All"
                                    androidx.compose.animation.AnimatedVisibility(visible = filtersRelevant) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                    ) {
                                        val filters = listOf("All", "Images", "Notes", "Audio", "Bookmarks", "Collections", "Trash", "Hidden")
                                        filters.forEach { filter ->
                                                val isSelected = selectedFilter == filter
                                                val filterLabel = when (filter) {
                                                    "All" -> stringResource(R.string.gallery_filter_all)
                                                    "Images" -> stringResource(R.string.gallery_filter_images)
                                                    "Notes" -> stringResource(R.string.gallery_filter_notes)
                                                    "Audio" -> stringResource(R.string.gallery_filter_audio)
                                                    "Bookmarks" -> stringResource(R.string.gallery_filter_bookmarks)
                                                    "Collections" -> stringResource(R.string.gallery_filter_collections)
                                                    "Trash" -> stringResource(R.string.gallery_filter_trash)
                                                    "Hidden" -> stringResource(R.string.gallery_filter_hidden)
                                                    else -> filter
                                                }
                                                FilterChip(
                                                    selected = isSelected,
                                                    onClick = { viewModel.onFilterSelected(filter) },
                                                    label = { Text(filterLabel) },
                                                    colors = FilterChipDefaults.filterChipColors(
                                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                                    ),
                                                    border = FilterChipDefaults.filterChipBorder(
                                                        enabled = true,
                                                        selected = isSelected,
                                                        borderColor = if (isSelected) Color.Transparent else MaterialTheme.colorScheme.outlineVariant
                                                    )
                                                )
                                        }
                                    }
                                    }

                                    // Thin, non-blocking hint while a query resolves.
                                    if (isSearching) {
                                        androidx.compose.material3.LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp)
                                                .height(2.dp),
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                        )
                                    }

                                    // Active query + filter, always visible and resettable.
                                    if (hasActiveSearch) {
                                        Row(
                                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = if (searchText.isBlank()) {
                                                    stringResource(
                                                        R.string.gallery_search_active_filter,
                                                        galleryFilterLabel(selectedFilter)
                                                    )
                                                } else {
                                                    stringResource(
                                                        R.string.gallery_search_active_summary,
                                                        searchText.trim(),
                                                        galleryFilterLabel(selectedFilter)
                                                    )
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { viewModel.clearSearchAndFilters() }) {
                                                Text(stringResource(R.string.gallery_search_reset))
                                            }
                                        }
                                    }

                                    // Recent searches: stored on device only, wipeable here.
                                    if (searchFocused && searchText.isBlank() && recentQueries.isNotEmpty()) {
                                        Row(
                                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.gallery_recent_queries_title),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { viewModel.clearRecentQueries() }) {
                                                Text(stringResource(R.string.gallery_recent_queries_clear))
                                            }
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp)
                                        ) {
                                            recentQueries.forEach { query ->
                                                AssistChip(
                                                    onClick = {
                                                        viewModel.onSearchTextChange(query)
                                                    },
                                                    label = { Text(query, maxLines = 1) },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Default.History,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Timeline zoom: days / months / years sections; visible only
                            // while the search flow is active so the home stays clean.
                            if (searchFocused && !selectionModeActive && memories.isNotEmpty() && selectedFilter != "Collections" && selectedFilter != "Trash" && selectedFilter != "Hidden") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                ) {
                                    listOf(
                                        TimelineZoom.DAYS to stringResource(R.string.timeline_zoom_days),
                                        TimelineZoom.MONTHS to stringResource(R.string.timeline_zoom_months),
                                        TimelineZoom.YEARS to stringResource(R.string.timeline_zoom_years)
                                    ).forEach { (zoom, label) ->
                                        FilterChip(
                                            selected = timelineZoom == zoom,
                                            onClick = { timelineZoom = zoom },
                                            label = { Text(label) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ),
                                            border = FilterChipDefaults.filterChipBorder(
                                                enabled = true,
                                                selected = timelineZoom == zoom,
                                                borderColor = if (timelineZoom == zoom) Color.Transparent else MaterialTheme.colorScheme.outlineVariant
                                            )
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.gallery_pinch_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (isHiddenView && !hiddenUnlocked) {
                        // Never render hidden items while the gate is closed.
                        item(span = { GridItemSpan(gridColumns.coerceIn(2, 5)) }, key = "hidden-locked") {
                            GalleryEmptyState(
                                icon = Icons.Default.Lock,
                                message = stringResource(R.string.hidden_locked_placeholder)
                            )
                        }
                    } else if (isTrashView || isHiddenView) {
                        item(span = { GridItemSpan(gridColumns.coerceIn(2, 5)) }, key = "view-banner") {
                            ViewBanner(
                                text = stringResource(
                                    if (isTrashView) R.string.gallery_trash_banner
                                    else R.string.gallery_hidden_banner
                                ),
                                icon = if (isTrashView) Icons.Default.DeleteOutline else Icons.Default.VisibilityOff
                            )
                        }
                    }

                    // Highlight Section
                    if (highlightTag != null && highlightMemories.isNotEmpty() && !isTrashView && !isHiddenView && searchText.isBlank()) {
                        item(span = { GridItemSpan(gridColumns.coerceIn(2, 5)) }) {
                            highlightMemories.firstOrNull()?.let { highlightMemory ->
                                HighlightMemoryCard(
                                    memory = highlightMemory,
                                    tag = highlightTag!!,
                                    onClick = {
                                        navController.navigate(
                                            Screen.Detail.createRoute(
                                                highlightMemory.id,
                                                galleryViewerContext(highlightMemory.id)
                                            )
                                        )
                                    }
                                )
                            }
                        }
                        item(span = { GridItemSpan(gridColumns.coerceIn(2, 5)) }) {
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                        item(span = { GridItemSpan(gridColumns.coerceIn(2, 5)) }) {
                            Text(
                                text = stringResource(R.string.gallery_section_all_memories),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }

                    if (memories.isEmpty()) {
                        item(span = { GridItemSpan(gridColumns.coerceIn(2, 5)) }, key = "empty-state") {
                            if (!isTrashView && !isHiddenView && hasActiveSearch) {
                                GallerySearchEmptyState(
                                    query = searchText.trim(),
                                    filterLabel = galleryFilterLabel(selectedFilter),
                                    pendingCount = indexingCounts.outstanding,
                                    onClearSearch = { viewModel.clearSearchAndFilters() },
                                    onUseQuery = { viewModel.onSearchTextChange(it) }
                                )
                            } else {
                                GalleryEmptyState(
                                    icon = when {
                                        isTrashView -> Icons.Default.DeleteOutline
                                        isHiddenView -> Icons.Default.VisibilityOff
                                        else -> Icons.Default.PhotoLibrary
                                    },
                                    message = stringResource(
                                        when {
                                            isTrashView -> R.string.gallery_trash_empty
                                            isHiddenView -> R.string.gallery_hidden_empty
                                            else -> R.string.gallery_empty_memories
                                        }
                                    )
                                )
                            }
                        }
                    } else if (sections.isEmpty()) {
                        // Trash and Hidden have no timeline sections; render flat.
                        items(memories, key = { it.id }) { memory ->
                            MemoryGridCard(
                                memory = memory,
                                selectedMemoryIds = selectedMemoryIds,
                                selectionModeActive = selectionModeActive,
                                onToggleSelection = viewModel::toggleMemorySelection,
                                onLongPressSelect = { id ->
                                    viewModel.toggleSelectionMode()
                                    viewModel.toggleMemorySelection(id)
                                },
                                navController = navController,
                                viewerContext = { memoryId -> galleryViewerContext(memoryId) },
                                isTrashView = isTrashView,
                                isHiddenView = isHiddenView,
                                onOpenOptions = { memoryForOptions ->
                                    selectedMemoryForOptions = memoryForOptions
                                    showMemoryOptionsSheet = true
                                }
                            )
                        }
                    } else {
                        sections.forEach { section ->
                            item(
                                span = { GridItemSpan(gridColumns.coerceIn(2, 5)) },
                                key = "header-${section.key}"
                            ) {
                                SectionHeader(
                                    title = when (section.title) {
                                        SECTION_TITLE_TODAY -> stringResource(R.string.timeline_today)
                                        SECTION_TITLE_YESTERDAY -> stringResource(R.string.timeline_yesterday)
                                        else -> section.title
                                    },
                                    count = section.memories.size
                                )
                            }
                            items(section.memories, key = { it.id }) { memory ->
                                MemoryGridCard(
                                    memory = memory,
                                    selectedMemoryIds = selectedMemoryIds,
                                    selectionModeActive = selectionModeActive,
                                    onToggleSelection = viewModel::toggleMemorySelection,
                                    onLongPressSelect = { id ->
                                        viewModel.toggleSelectionMode()
                                        viewModel.toggleMemorySelection(id)
                                    },
                                    navController = navController,
                                    viewerContext = { memoryId -> galleryViewerContext(memoryId) },
                                    isTrashView = isTrashView,
                                    isHiddenView = isHiddenView,
                                    onOpenOptions = { memoryForOptions ->
                                        selectedMemoryForOptions = memoryForOptions
                                        showMemoryOptionsSheet = true
                                    }
                                )
                            }
                        }
                    }
                }
                }
            }

            // Floating Header with Seamless Gradient Blur
            val backgroundColor = MaterialTheme.colorScheme.background
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .onGloballyPositioned { coordinates ->
                        val measuredHeightDp = with(localDensity) { coordinates.size.height.toDp() }
                        if (measuredHeightDp != headerHeightDp) {
                            headerHeightDp = measuredHeightDp
                        }
                    }
                    .drawBehind {
                        // Solid background with very subtle fade at the bottom
                        // to prevent content bleeding through during scroll
                        val solidStop = 0.95f 
                        
                        val brush = Brush.verticalGradient(
                            0.0f to backgroundColor,
                            solidStop to backgroundColor,
                            1.0f to backgroundColor.copy(alpha = 0.7f)
                        )
                        drawRect(brush)
                    }
            ) {
                if (selectionModeActive) {
                    TopAppBar(
                        title = { Text(stringResource(R.string.gallery_selection_count, selectedMemoryIds.size)) },
                        navigationIcon = {
                            IconButton(onClick = { viewModel.clearSelection() }) {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.gallery_cd_cancel_selection))
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    if (selectedMemoryIds.size >= 1) {
                                        showAddToCollectionSheet = true
                                    }
                                },
                                enabled = selectedMemoryIds.isNotEmpty()
                            ) {
                                Icon(Icons.Default.Folder, contentDescription = stringResource(R.string.gallery_cd_add_to_collection))
                            }
                            IconButton(
                                onClick = {
                                    if (selectedMemoryIds.size == 1) {
                                        val singleSelectedMemoryId = selectedMemoryIds.first()
                                        selectedMemoryForOptions = memories.firstOrNull { it.id == singleSelectedMemoryId }
                                        showMemoryOptionsSheet = true
                                    } else if (selectedMemoryIds.size > 1) {
                                        showDeleteMultipleMemoriesDialog = true
                                    }
                                },
                                enabled = selectedMemoryIds.isNotEmpty()
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.gallery_cd_delete_selected))
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent // Transparent to let the gradient background show
                        )
                    )
                } else {
                    // Fixed Header for Normal Mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding() // Adds padding for status bar
                            .padding(horizontal = 24.dp)
                            .padding(top = 8.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.gallery_brand),
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Search Icon: appears once the user scrolled the
                            // search controls out of view and brings them back.
                            AnimatedVisibility(
                                visible = scrolledAwayFromTop,
                                enter = fadeIn(),
                                exit = fadeOut()
                            ) {
                                IconButton(
                                    onClick = {
                                        coroutineScope.launch { gridState.animateScrollToItem(0) }
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = stringResource(R.string.gallery_cd_search),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            
                        Spacer(modifier = Modifier.width(8.dp))

                            // Navigation drawer: Gallery, Tasks, Collections,
                            // Activity Stats, Trash, Hidden, Indexing status
                            // and Settings.
                            IconButton(
                                onClick = { coroutineScope.launch { drawerState.open() } },
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                            ) {
                                Icon(
                                    Icons.Default.Menu,
                                    contentDescription = stringResource(R.string.gallery_cd_open_navigation),
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                }

            }
        }

        if (showStatsSheet) {
            ModalBottomSheet(
                onDismissRequest = { showStatsSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                 Column(
                     modifier = Modifier
                         .fillMaxWidth()
                         .padding(16.dp)
                         .padding(bottom = 32.dp),
                     horizontalAlignment = Alignment.CenterHorizontally
                 ) {
                     Text(
                         stringResource(R.string.gallery_stats_title),
                         style = MaterialTheme.typography.titleLarge,
                         fontWeight = FontWeight.Bold,
                         modifier = Modifier.padding(bottom = 24.dp)
                     )
                     
                     com.recora.app.ui.components.ContributionGraph(
                         data = heatMapData,
                         modifier = Modifier.fillMaxWidth()
                     )
                     
                     Spacer(modifier = Modifier.height(24.dp))
                 }
            }
        }

        if (showIndexingSheet) {
            ModalBottomSheet(
                onDismissRequest = { showIndexingSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                com.recora.app.ui.components.sheets.IndexingStatusSheet(
                    counts = indexingCounts,
                    failedMemories = failedMemories,
                    backgroundPaused = backgroundProcessingPaused,
                    localModelReady = localModelReady,
                    onRetryFailed = viewModel::retryFailedMemories,
                    onOpenSettings = {
                        showIndexingSheet = false
                        navController.navigate(Screen.Settings.route)
                    }
                )
            }
        }

        if (showBottomSheet) {
            ModalBottomSheet(
                onDismissRequest = { showBottomSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                com.recora.app.ui.components.sheets.AddMemorySheet(
                    onTextNote = {
                        coroutineScope.launch { sheetState.hide() }.invokeOnCompletion { showBottomSheet = false }
                        navController.navigate(Screen.TextInput.createRoute())
                    },
                    onUploadImage = {
                        coroutineScope.launch { sheetState.hide() }.invokeOnCompletion { showBottomSheet = false }
                        imagePickerLauncher.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    },
                    onTakePhoto = {
                        coroutineScope.launch { sheetState.hide() }.invokeOnCompletion { showBottomSheet = false }
                        navController.navigate(Screen.CameraCapture.route)
                    },
                    onRecordAudio = {
                        coroutineScope.launch { sheetState.hide() }.invokeOnCompletion { showBottomSheet = false }
                        navController.navigate(Screen.AudioCapture.createRoute())
                    },
                    onSaveBookmark = {
                        coroutineScope.launch { sheetState.hide() }.invokeOnCompletion { showBottomSheet = false }
                        navController.navigate(Screen.BookmarkInput.createRoute())
                    }
                )
            }
        }
        
        if (showCreateCollectionDialog) {
            ModalBottomSheet(
                onDismissRequest = { showCreateCollectionDialog = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                com.recora.app.ui.components.sheets.CreateCollectionSheet(
                    onDismiss = { showCreateCollectionDialog = false },
                    onCreate = { name, desc ->
                        // If we are in selection mode or have selected memories, add them
                        val memoriesToAdd = if (selectionModeActive || selectedMemoryIds.isNotEmpty()) {
                            selectedMemoryIds.toList()
                        } else {
                            emptyList()
                        }
                        viewModel.createCollection(name, desc, memoriesToAdd)
                        showCreateCollectionDialog = false
                    }
                )
            }
        }
        
        if (showAddToCollectionSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAddToCollectionSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                SelectCollectionSheet(
                    collections = collections,
                    onSelect = { collectionId ->
                        viewModel.addSelectedMemoriesToCollection(collectionId)
                        showAddToCollectionSheet = false
                    },
                    onCreateNew = {
                        showAddToCollectionSheet = false
                        showCreateCollectionDialog = true
                    },
                    onDismiss = { showAddToCollectionSheet = false }
                )
            }
        }

        if (showMemoryOptionsSheet) {
            selectedMemoryForOptions?.let { memory ->
                ModalBottomSheet(
                    onDismissRequest = { showMemoryOptionsSheet = false },
                    sheetState = sheetState
                ) {
                    MemoryOptionsSheet(
                        memory = memory,
                        onDismiss = { showMemoryOptionsSheet = false },
                        viewModel = viewModel,
                        navController = navController,
                        isTrashView = selectedFilter == "Trash",
                        isHiddenView = selectedFilter == "Hidden",
                        onShowUndo = showUndo
                    )
                }
            }
        }

         if (showDeleteMultipleMemoriesDialog) {
            AlertDialog(
                onDismissRequest = { showDeleteMultipleMemoriesDialog = false },
                title = { Text(stringResource(R.string.gallery_dialog_confirm_delete_title)) },
                text = { Text(stringResource(R.string.gallery_dialog_confirm_bulk_delete_body, selectedMemoryIds.size)) },
                confirmButton = {
                    Button(onClick = {
                        val deletedIds = selectedMemoryIds.toList()
                        viewModel.deleteSelectedMemories()
                        showDeleteMultipleMemoriesDialog = false
                        showUndo(R.string.gallery_moved_to_trash) {
                            deletedIds.forEach { id -> viewModel.restoreFromTrash(id) }
                        }
                    }) {
                        Text(stringResource(R.string.gallery_button_delete_all))
                    }
                },
                dismissButton = {
                    Button(onClick = { showDeleteMultipleMemoriesDialog = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            )
        }

        // Hidden view gate. Shown whenever the Hidden filter is active while
        // the view is locked. First visit offers PIN setup; later visits ask
        // for the PIN, offer device-lock auth, and the forgot-PIN reset.
        if (showHiddenGate) {
            if (hiddenHasPin) {
                HiddenPinVerifyDialog(
                    onDismiss = { viewModel.onFilterSelected("All") },
                    onVerify = { pin ->
                        if (viewModel.checkHiddenPin(pin)) null
                        else appContext.getString(R.string.hidden_pin_wrong)
                    },
                    onUseDeviceLock = {
                        if (deviceLockAvailable) launchDeviceLock()
                    },
                    deviceLockAvailable = deviceLockAvailable,
                    onForgot = { showForgotPinConfirm = true }
                )
            } else if (deviceLockAvailable) {
                // Device lock is set up: skip the PIN dialog entirely and
                // authenticate directly with fingerprint/face/PIN.
                LaunchedEffect(Unit) {
                    viewModel.setHiddenUseDeviceLock(true)
                    launchDeviceLock()
                }
            } else {
                HiddenPinSetupDialog(
                    onDismiss = { viewModel.onFilterSelected("All") },
                    onSave = { pin, confirm ->
                        when (viewModel.setHiddenPin(pin, confirm)) {
                            "format" -> appContext.getString(R.string.hidden_pin_error_format)
                            "mismatch" -> appContext.getString(R.string.hidden_pin_error_mismatch)
                            else -> null
                        }
                    },
                    onUseDeviceLock = { },
                    deviceLockAvailable = deviceLockAvailable
                )
            }
        }

        if (showForgotPinConfirm) {
            AlertDialog(
                onDismissRequest = { showForgotPinConfirm = false },
                title = { Text(stringResource(R.string.hidden_pin_forgot)) },
                text = { Text(stringResource(R.string.hidden_pin_forgot_warning)) },
                confirmButton = {
                    Button(onClick = {
                        showForgotPinConfirm = false
                        coroutineScope.launch {
                            viewModel.forgotHiddenPin()
                            android.widget.Toast.makeText(
                                appContext,
                                appContext.getString(R.string.hidden_pin_forgot_done),
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                        viewModel.onFilterSelected("All")
                    }) {
                        Text(stringResource(R.string.common_delete))
                    }
                },
                dismissButton = {
                    Button(onClick = { showForgotPinConfirm = false }) {
                        Text(stringResource(R.string.common_cancel))
                    }
                }
            )
        }
    }
    }
}

/**
 * Primary destinations of the app.
 *
 * The hidden view keeps its gate: picking it only switches the filter, the
 * gate still decides whether hidden memories are shown.
 */
@Composable
private fun GalleryDrawerContent(
    selectedFilter: String,
    indexingFailed: Int,
    onSelectFilter: (String) -> Unit,
    onTasks: () -> Unit,
    onActivityStats: () -> Unit,
    onIndexingStatus: () -> Unit,
    onSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp)
    ) {
        Text(
            text = stringResource(R.string.gallery_brand),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 16.dp)
        )

        NavigationDrawerItem(
            label = { Text(stringResource(R.string.nav_gallery)) },
            selected = selectedFilter == "All",
            icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
            onClick = { onSelectFilter("All") }
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.nav_tasks)) },
            selected = false,
            icon = { Icon(Icons.Default.Checklist, contentDescription = null) },
            onClick = onTasks
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.gallery_filter_collections)) },
            selected = selectedFilter == "Collections",
            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
            onClick = { onSelectFilter("Collections") }
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.gallery_cd_activity_stats)) },
            selected = false,
            icon = { Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null) },
            onClick = onActivityStats
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.gallery_filter_trash)) },
            selected = selectedFilter == "Trash",
            icon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
            onClick = { onSelectFilter("Trash") }
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.gallery_filter_hidden)) },
            selected = selectedFilter == "Hidden",
            icon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
            onClick = { onSelectFilter("Hidden") }
        )
        NavigationDrawerItem(
            label = {
                Text(
                    if (indexingFailed > 0) {
                        stringResource(R.string.indexing_status_menu_failed, indexingFailed)
                    } else {
                        stringResource(R.string.indexing_status_title)
                    }
                )
            },
            selected = false,
            icon = { Icon(Icons.Default.Insights, contentDescription = null) },
            onClick = onIndexingStatus
        )
        NavigationDrawerItem(
            label = { Text(stringResource(R.string.gallery_cd_settings)) },
            selected = false,
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            onClick = onSettings
        )
    }
}

@Composable
private fun MemoryOptionsSheet(
    memory: MemoryEntity,
    onDismiss: () -> Unit,
    viewModel: GalleryViewModel,
    navController: NavController,
    isTrashView: Boolean = false,
    isHiddenView: Boolean = false,
    onShowUndo: (Int, () -> Unit) -> Unit = { _, _ -> }
) {
    var showDeleteMediaDialog by remember { mutableStateOf(false) }
    var showDeleteFullMemoryDialog by remember { mutableStateOf(false) }
    var showHideMemoryPrompt by remember { mutableStateOf(false) } // For after media deletion

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(
                R.string.gallery_options_for,
                com.recora.app.domain.displayTitle(
                    userTitle = memory.userTitle,
                    aiTitle = memory.aiTitle,
                    sourceName = memory.sourceName,
                    fallback = stringResource(R.string.gallery_options_memory_fallback)
                )
            ),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))

        when {
            isTrashView -> {
                Button(
                    onClick = {
                        viewModel.restoreFromTrash(memory.id)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.gallery_button_restore))
                }
                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = { showDeleteFullMemoryDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.gallery_button_delete_permanently))
                }
                Spacer(modifier = Modifier.height(16.dp))

                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.common_dismiss))
                }
            }
            isHiddenView -> {
                Button(
                    onClick = {
                        viewModel.unhideMemory(memory.id)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.gallery_button_unhide))
                }
                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = {
                        viewModel.deleteFullMemory(memory.id)
                        onDismiss()
                        onShowUndo(R.string.gallery_moved_to_trash) {
                            viewModel.restoreFromTrash(memory.id)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.gallery_button_move_to_trash))
                }
                Spacer(modifier = Modifier.height(16.dp))

                Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.common_dismiss))
                }
            }
            else -> {

        Button(
            onClick = { showDeleteMediaDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.gallery_button_delete_media))
        }
        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = { showDeleteFullMemoryDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.gallery_button_delete_full_memory))
        }
        Spacer(modifier = Modifier.height(8.dp))

        Button(
            onClick = {
                viewModel.hideMemory(memory.id)
                // Leaving selection mode on after the item vanishes keeps a
                // stale "1 selected" bar over the gallery.
                viewModel.clearSelection()
                onDismiss()
                onShowUndo(R.string.gallery_memory_hidden) {
                    viewModel.unhideMemory(memory.id)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.gallery_button_hide_memory))
        }
        Spacer(modifier = Modifier.height(16.dp))

        Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.common_dismiss))
        }
            }
        }
    }

    // Dialogs
    if (showDeleteMediaDialog) {
        DeleteMediaDialog(
            memory = memory,
            onDismiss = { showDeleteMediaDialog = false },
            onConfirm = { deleteImage, deleteAudio ->
                viewModel.deleteMedia(memory.id, deleteImage, deleteAudio)
                // Check if all media is deleted to prompt for hiding
                if ((deleteImage && memory.imageUri != null) && (deleteAudio && memory.audioFilePath != null)) {
                    showHideMemoryPrompt = true
                } else if (deleteImage && memory.imageUri != null && memory.audioFilePath == null) {
                    showHideMemoryPrompt = true
                } else if (deleteAudio && memory.audioFilePath != null && memory.imageUri == null) {
                    showHideMemoryPrompt = true
                }
                showDeleteMediaDialog = false
                onDismiss()
            }
        )
    }

    if (showDeleteFullMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteFullMemoryDialog = false },
            title = { Text(stringResource(R.string.gallery_dialog_confirm_delete_title)) },
            text = { Text(stringResource(R.string.gallery_dialog_confirm_single_delete_body)) },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteFullMemory(memory.id)
                    viewModel.clearSelection()
                    showDeleteFullMemoryDialog = false
                    onDismiss()
                    onShowUndo(R.string.gallery_moved_to_trash) {
                        viewModel.restoreFromTrash(memory.id)
                    }
                }) {
                    Text(stringResource(R.string.common_delete))
                }
            },
            dismissButton = {
                Button(onClick = { showDeleteFullMemoryDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showHideMemoryPrompt) {
        AlertDialog(
            onDismissRequest = { showHideMemoryPrompt = false },
            title = { Text(stringResource(R.string.gallery_dialog_hide_title)) },
            text = { Text(stringResource(R.string.gallery_dialog_hide_body)) },
            confirmButton = {
                Button(onClick = {
                    viewModel.hideMemory(memory.id)
                    showHideMemoryPrompt = false
                    onDismiss()
                    onShowUndo(R.string.gallery_memory_hidden) {
                        viewModel.unhideMemory(memory.id)
                    }
                }) {
                    Text(stringResource(R.string.gallery_button_hide))
                }
            },
            dismissButton = {
                Button(onClick = { showHideMemoryPrompt = false }) {
                    Text(stringResource(R.string.gallery_button_keep_visible))
                }
            }
        )
    }
}

@Composable
private fun DeleteMediaDialog(
    memory: MemoryEntity,
    onDismiss: () -> Unit,
    onConfirm: (deleteImage: Boolean, deleteAudio: Boolean) -> Unit
) {
    var deleteImage by remember { mutableStateOf(false) }
    var deleteAudio by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gallery_dialog_delete_media_title)) },
        text = {
            Column {
                Text(stringResource(R.string.gallery_dialog_delete_media_question))
                Spacer(modifier = Modifier.height(8.dp))
                if (memory.imageUri != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = deleteImage, onCheckedChange = { deleteImage = it })
                        Text(stringResource(R.string.gallery_checkbox_image))
                    }
                }
                if (memory.audioFilePath != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = deleteAudio, onCheckedChange = { deleteAudio = it })
                        Text(stringResource(R.string.gallery_checkbox_audio))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(deleteImage, deleteAudio) },
                enabled = deleteImage || deleteAudio
            ) {
                Text(stringResource(R.string.common_delete))
            }
        },
        dismissButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
fun HighlightMemoryCard(
    memory: MemoryEntity,
    tag: String,
    onClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val safeImagePath = com.recora.app.utils.safeAppImagePath(context.filesDir, memory.imageUri)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (safeImagePath != null) {
                Image(
                    painter = rememberAsyncImagePainter(
                        model = coil.request.ImageRequest.Builder(context)
                            .data(safeImagePath)
                            .crossfade(180)
                            .build()
                    ),
                    contentDescription = memory.aiTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(memoryPlaceholderGradient(memory.id))
                )
            }

            // Gradient Overlay
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.4f),
                                Color.Black.copy(alpha = 0.8f)
                            ),
                            startY = 200f
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
            ) {
                SuggestionChip(
                    onClick = { },
                    label = { Text(stringResource(R.string.gallery_chip_featured, tag)) },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                        labelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    border = null
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = com.recora.app.domain.displayTitle(
                        userTitle = memory.userTitle,
                        aiTitle = memory.aiTitle,
                        sourceName = memory.sourceName,
                        fallback = stringResource(R.string.gallery_untitled_memory)
                    ),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (memory.aiSummary != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = memory.aiSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MemoryGridCard(
    memory: MemoryEntity,
    selectedMemoryIds: Set<Int>,
    selectionModeActive: Boolean,
    onToggleSelection: (Int) -> Unit,
    onLongPressSelect: (Int) -> Unit,
    navController: NavController,
    viewerContext: (Int) -> com.recora.app.domain.ViewerContext,
    isTrashView: Boolean = false,
    isHiddenView: Boolean = false,
    onOpenOptions: (MemoryEntity) -> Unit = { }
) {
    val isSelected = selectedMemoryIds.contains(memory.id)
    com.recora.app.ui.components.GalleryTile(
        memory = memory,
        isSelected = isSelected,
        onClick = { clickedMemory ->
            when {
                selectionModeActive -> onToggleSelection(clickedMemory.id)
                isTrashView || isHiddenView -> onOpenOptions(clickedMemory)
                else -> navController.navigate(
                    Screen.Detail.createRoute(clickedMemory.id, viewerContext(clickedMemory.id))
                )
            }
        },
        onLongClick = { longPressedMemory ->
            if (!selectionModeActive && !isTrashView && !isHiddenView) {
                onLongPressSelect(longPressedMemory.id)
            } else if (isTrashView || isHiddenView) {
                onOpenOptions(longPressedMemory)
            }
        }
    )
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun ViewBanner(text: String, icon: ImageVector) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun galleryFilterLabel(filter: String): String = when (filter) {
    "All" -> stringResource(R.string.gallery_filter_all)
    "Images" -> stringResource(R.string.gallery_filter_images)
    "Notes" -> stringResource(R.string.gallery_filter_notes)
    "Audio" -> stringResource(R.string.gallery_filter_audio)
    "Bookmarks" -> stringResource(R.string.gallery_filter_bookmarks)
    "Collections" -> stringResource(R.string.gallery_filter_collections)
    "Trash" -> stringResource(R.string.gallery_filter_trash)
    "Hidden" -> stringResource(R.string.gallery_filter_hidden)
    else -> filter
}

/**
 * Empty result state for an active search: explains what is searched, offers
 * natural-language examples and reports how many items are still indexing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GallerySearchEmptyState(
    query: String,
    filterLabel: String,
    pendingCount: Int,
    onClearSearch: () -> Unit,
    onUseQuery: (String) -> Unit
) {
    val examples = listOf(
        stringResource(R.string.gallery_search_example_1),
        stringResource(R.string.gallery_search_example_2),
        stringResource(R.string.gallery_search_example_3)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.SearchOff,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (query.isNotBlank()) {
                stringResource(R.string.gallery_search_empty_query, query)
            } else {
                stringResource(R.string.gallery_search_empty_filter, filterLabel)
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.gallery_search_supported_types),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (pendingCount > 0) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.gallery_search_indexing_pending, pendingCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.gallery_search_examples_title),
            style = MaterialTheme.typography.labelLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        examples.forEach { example ->
            SuggestionChip(
                onClick = { onUseQuery(example) },
                label = { Text(example) },
                modifier = Modifier.padding(vertical = 2.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onClearSearch) {
            Text(stringResource(R.string.gallery_search_show_all))
        }
    }
}

@Composable
private fun GalleryEmptyState(icon: ImageVector, message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 64.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

@Composable
/**
 * Pinch-to-zoom for the grid: pinching out adds columns (more memories
 * visible), pinching in removes them (bigger previews). Runs on the Initial
 * pointer pass and consumes events only once two pointers are down, so
 * single-finger scrolling is untouched.
 */
private fun Modifier.pinchZoomDetector(
    enabled: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit
): Modifier = this.then(
    if (!enabled) Modifier
    else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            var zoomAccumulator = 1f
            var previousSpread = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.size >= 2) {
                    // The distance between the fingers is compared with the
                    // distance of the previous frame, which works for every
                    // pointer event source.
                    val spread = (pressed[0].position - pressed[1].position).getDistance()
                    if (previousSpread > 0f && spread > 0f) {
                        zoomAccumulator *= spread / previousSpread
                    }
                    previousSpread = spread
                    // Two fingers: the grid must not fight the pinch with a scroll.
                    event.changes.forEach { it.consume() }
                    if (zoomAccumulator > 1.75f) {
                        onZoomOut()
                        zoomAccumulator = 1f
                        previousSpread = 0f
                    } else if (zoomAccumulator < 0.6f) {
                        onZoomIn()
                        zoomAccumulator = 1f
                        previousSpread = 0f
                    }
                } else {
                    previousSpread = 0f
                }
                if (event.changes.none { it.pressed }) break
            }
        }
    }
)
