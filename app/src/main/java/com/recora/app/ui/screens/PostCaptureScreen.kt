package com.recora.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil.compose.rememberAsyncImagePainter
import com.recora.app.R
import com.recora.app.ui.components.HiddenGateLockedContent
import com.recora.app.ui.components.canUseBiometricOrDeviceCredential
import com.recora.app.ui.components.rememberBiometricPrompt
import com.recora.app.ui.components.sheets.ImageImportChoiceSheet
import com.recora.app.importer.ImportChoice
import com.recora.app.importer.ImportMode
import com.recora.app.importer.availableImportChoices
import android.provider.MediaStore
import com.recora.app.navigation.Screen
import com.google.accompanist.flowlayout.FlowRow
import com.recora.app.ui.viewmodels.MemoryCreationViewModel
import com.recora.app.ui.viewmodels.MemoryCreationUiState
import com.recora.app.ui.viewmodels.ImportBatchState
import com.recora.app.ui.viewmodels.StagingState
import com.recora.app.ui.viewmodels.MemoryUpdateViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PostCaptureScreen(
    navController: NavController,
    initialImageUri: String? = null,
    initialVideoUris: List<String>? = null,
    initialAudioUri: String? = null,
    initialUserText: String? = null,
    initialBookmarkUrl: String? = null,
    memoryId: Int? = null,
    pendingImages: Int = 0,
    importMode: String? = null,
    openUrlSheet: Boolean = false,
    creationViewModel: MemoryCreationViewModel = hiltViewModel(),
    updateViewModel: MemoryUpdateViewModel = hiltViewModel()
) {
    val isEditMode = memoryId != null
    val memory by updateViewModel.memory.collectAsState()

    // ==================== HIDDEN VIEW GATE ====================
    // The recora://post-capture-edit deep link can land on a hidden memory;
    // nothing from it renders until the same PIN or device-lock check used
    // by the gallery has passed.
    val hiddenUnlocked by updateViewModel.hiddenUnlocked.collectAsState()
    val hiddenHasPin by updateViewModel.hiddenHasPin.collectAsState()
    val hiddenUseDeviceLock by updateViewModel.hiddenUseDeviceLock.collectAsState()
    val needsHiddenGate = isEditMode && memory?.isHidden == true && !hiddenUnlocked

    LaunchedEffect(memory?.isHidden == true) {
        if (memory?.isHidden == true) updateViewModel.refreshHiddenGate()
    }

    val gateContext = LocalContext.current
    val gateDeviceLockAvailable = remember(gateContext) { canUseBiometricOrDeviceCredential(gateContext) }
    val promptDeviceLock = rememberBiometricPrompt { updateViewModel.unlockHiddenWithDeviceLock() }
    val deviceLockTitle = stringResource(R.string.hidden_pin_use_device_lock)
    LaunchedEffect(needsHiddenGate, hiddenUseDeviceLock) {
        if (needsHiddenGate && hiddenUseDeviceLock && gateDeviceLockAvailable) {
            promptDeviceLock(deviceLockTitle)
        }
    }

    if (needsHiddenGate) {
        val appContext = LocalContext.current
        HiddenGateLockedContent(
            hasPin = hiddenHasPin,
            deviceLockAvailable = gateDeviceLockAvailable,
            onDismiss = { navController.navigateUp() },
            onVerify = { pin ->
                if (updateViewModel.checkHiddenPin(pin)) null
                else appContext.getString(R.string.hidden_pin_wrong)
            },
            onSetup = { _, _ -> appContext.getString(R.string.hidden_pin_wrong) },
            onUseDeviceLock = {
                promptDeviceLock(deviceLockTitle)
            }
        )
        return
    }

    val draftImageUris by creationViewModel.draftImageUris.collectAsState()
    val draftAudioUri by creationViewModel.draftAudioUri.collectAsState()
    val draftUserText by creationViewModel.draftUserText.collectAsState()
    val draftBookmarkUrl by creationViewModel.draftBookmarkUrl.collectAsState()
    val draftVideoUris by creationViewModel.draftVideoUris.collectAsState()
    val uiState by creationViewModel.uiState.collectAsState()

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState()
    val importSheetState = rememberModalBottomSheetState()
    var showAddImageSheet by remember { mutableStateOf(false) }
    var showUrlSheet by remember { mutableStateOf(false) }
    var tempUrl by remember { mutableStateOf("") }
    var tempImageUri by remember { mutableStateOf<Uri?>(null) }

    // Images picked inside the composer. More than one image asks how they
    // should be organized; editing an existing memory never creates a batch.
    var pendingAddUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showImportChoiceSheet by remember { mutableStateOf(false) }
    var importIntoExistingDraft by remember { mutableStateOf(false) }

    LaunchedEffect(openUrlSheet) {
        if (openUrlSheet) {
            showUrlSheet = true
        }
    }

    val batchState by creationViewModel.batchState.collectAsState()
    val stagingState by creationViewModel.stagingState.collectAsState()

    // Leaving before the import choice was made must not leave the staged
    // copies behind, so the cleanup runs before the screen is closed.
    val leaveComposer: (() -> Unit) -> Unit = { afterCleanup ->
        coroutineScope.launch {
            creationViewModel.discardPendingImport()
            afterCleanup()
        }
    }

    BackHandler {
        leaveComposer { navController.popBackStack() }
    }

    // Adds staged images to the current draft.
    val appendStagedImages: (List<String>) -> Unit = { staged ->
        staged.forEach { creationViewModel.addDraftImageUri(it) }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(
            maxItems = MediaStore.getPickImagesMaxLimit()
        )
    ) { uris: List<Uri> ->
        when {
            uris.isEmpty() -> Unit // cancelled
            uris.size == 1 || isEditMode -> {
                // A single image, or an edit of an existing memory, is added
                // to the current record without asking.
                coroutineScope.launch {
                    val staged = creationViewModel.stageImages(uris)
                    appendStagedImages(staged.uris)
                    if (staged.failedCount > 0) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.import_failed_count, staged.failedCount),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }
                showAddImageSheet = false
            }
            else -> {
                pendingAddUris = uris
                importIntoExistingDraft = draftImageUris.isNotEmpty()
                showImportChoiceSheet = true
                showAddImageSheet = false
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            if (success) {
                tempImageUri?.let { creationViewModel.addDraftImageUri(it.toString()) }
            }
            showAddImageSheet = false
        }
    )

    LaunchedEffect(memoryId) {
        if (isEditMode) {
            updateViewModel.loadMemory(memoryId!!)
        }
    }

    LaunchedEffect(memory) {
        if (isEditMode && memory != null) {
            if (initialImageUri == null) {
                // Handle migration from single imageUri to list
                val uris = memory!!.imageUris ?: listOfNotNull(memory!!.imageUri)
                creationViewModel.setDraftImageUris(uris)
            }
            if (initialAudioUri == null) creationViewModel.setDraftAudioUri(memory!!.audioFilePath)
            if (initialUserText == null) creationViewModel.setDraftUserText(memory!!.userText)
            if (initialBookmarkUrl == null) creationViewModel.setDraftBookmarkUrl(memory!!.bookmarkUrl)
            creationViewModel.setDraftTags(memory!!.aiTags.orEmpty())
        }
    }

    // Set initial draft values from navigation arguments
    LaunchedEffect(initialImageUri, initialVideoUris, initialAudioUri, initialUserText, initialBookmarkUrl) {        if (initialImageUri != null && draftImageUris.isEmpty()) {
            initialImageUri.split(",").forEach { uri ->
                if (uri.isNotBlank()) creationViewModel.addDraftImageUri(uri.trim())
            }
        }
        if (!initialVideoUris.isNullOrEmpty() && draftVideoUris.isEmpty()) {
            creationViewModel.setDraftVideoUris(initialVideoUris)
        }
        if (initialAudioUri != null) creationViewModel.setDraftAudioUri(initialAudioUri)
        if (initialBookmarkUrl != null) creationViewModel.setDraftBookmarkUrl(initialBookmarkUrl)
        if (initialUserText != null) {
            // URL decode the text to handle special characters
            val decodedText = try {
                java.net.URLDecoder.decode(initialUserText, "UTF-8")
            } catch (e: Exception) {
                initialUserText
            }
            creationViewModel.setDraftUserText(decodedText)
        }
    }

    // A multi-image import arrives through the pending import store, so the
    // navigation route only carries the image count. The user decides how
    // the images are organized before they reach the composer.
    var pendingImportImages by remember { mutableStateOf<List<String>>(emptyList()) }
    var showPendingImportChoice by remember { mutableStateOf(false) }

    LaunchedEffect(pendingImages) {
        if (pendingImages > 0 && draftImageUris.isEmpty()) {
            val pending = creationViewModel.loadPendingImport()
            if (pending.isNotEmpty()) {
                pendingImportImages = pending
                if (pending.size > 1) {
                    showPendingImportChoice = true
                } else {
                    creationViewModel.addDraftImageUri(pending.first())
                    creationViewModel.clearPendingImport()
                }
            }
        }
    }

    // Navigate back on success
    LaunchedEffect(uiState) {
        if (uiState is MemoryCreationUiState.Success) {
            navController.popBackStack(route = Screen.Gallery.route, inclusive = false)
            creationViewModel.resetState()
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = { Text(if (isEditMode) stringResource(R.string.post_capture_edit_title) else stringResource(R.string.post_capture_new_title)) },
                actions = {
                    IconButton(onClick = {
                        leaveComposer {
                            navController.popBackStack(route = Screen.Gallery.route, inclusive = false)
                            creationViewModel.resetState()
                        }
                    }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.common_close))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Import progress. Copying images and creating memories takes a
            // moment for large selections, so the work is shown while it runs.
            val staging = stagingState as? StagingState.Running
            if (staging != null) {
                LinearProgressIndicator(
                    progress = { staging.processed.toFloat() / staging.total.coerceAtLeast(1) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.import_progress_staging, staging.processed, staging.total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
            } else if (batchState is ImportBatchState.Running) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Captured Content Display
            Column(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Image Carousel or Add Button
                if (draftImageUris.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 360.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        androidx.compose.foundation.lazy.LazyRow(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(8.dp)
                        ) {
                            items(draftImageUris.size) { index ->
                                val uri = draftImageUris[index]
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .aspectRatio(0.8f) // Portrait aspect ratio
                                        .clip(RoundedCornerShape(12.dp))
                                ) {
                                    Image(
                                        painter = rememberAsyncImagePainter(model = Uri.parse(uri)),
                                        contentDescription = stringResource(R.string.post_capture_cd_captured_image, index),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )

                                    // Delete Button Overlay
                                    IconButton(
                                        onClick = { creationViewModel.removeDraftImageUri(uri) },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(32.dp)
                                            .background(Color.Black.copy(alpha = 0.5f), androidx.compose.foundation.shape.CircleShape)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = stringResource(R.string.post_capture_cd_remove_image),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            
                            // Add more images button at the end
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .aspectRatio(0.8f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .clickable { showAddImageSheet = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.post_capture_cd_add_more))
                                        Text(stringResource(R.string.post_capture_label_add), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Empty State - Add Image Button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp, max = 360.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                showAddImageSheet = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.AddAPhoto,
                                contentDescription = stringResource(R.string.post_capture_cd_add_image),
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(stringResource(R.string.post_capture_empty_tap_add), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (draftAudioUri != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Icon(Icons.Default.Mic, contentDescription = stringResource(R.string.post_capture_cd_audio_added))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.post_capture_audio_added_status))
                    }
                }
                if (draftUserText != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Icon(Icons.Default.EditNote, contentDescription = stringResource(R.string.post_capture_cd_text_added))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(draftUserText!!, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                if (draftBookmarkUrl != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Icon(Icons.Default.Link, contentDescription = stringResource(R.string.post_capture_cd_url_added))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(draftBookmarkUrl!!, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Action Button Group
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { navController.navigate(Screen.AudioCapture.createRoute(imageUri = draftImageUris.firstOrNull(), audioUri = draftAudioUri, userText = draftUserText, bookmarkUrl = draftBookmarkUrl, memoryId = memoryId)) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    enabled = draftAudioUri == null
                ) {
                    Icon(Icons.Default.Mic, contentDescription = stringResource(R.string.post_capture_cd_add_audio), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.post_capture_label_audio))
                }
                Button(
                    onClick = { navController.navigate(Screen.TextInput.createRoute(imageUri = draftImageUris.firstOrNull(), audioUri = draftAudioUri, userText = draftUserText, bookmarkUrl = draftBookmarkUrl, memoryId = memoryId)) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.EditNote, contentDescription = stringResource(R.string.post_capture_cd_add_text), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.post_capture_label_text))
                }
                Button(
                    onClick = { showUrlSheet = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), contentColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Default.Link, contentDescription = stringResource(R.string.post_capture_cd_add_url), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.post_capture_label_url))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Tags
            val draftTags by creationViewModel.draftTags.collectAsState()
            Text(
                text = stringResource(R.string.post_capture_tags_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (draftTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    draftTags.forEach { tag ->
                        InputChip(
                            selected = true,
                            onClick = { creationViewModel.removeDraftTag(tag) },
                            label = { Text(tag) },
                            trailingIcon = {
                                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.post_capture_cd_remove_tag), modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            var tagInput by remember { mutableStateOf("") }
            androidx.compose.material3.OutlinedTextField(
                value = tagInput,
                onValueChange = { tagInput = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.post_capture_tags_placeholder)) },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            creationViewModel.addDraftTag(tagInput)
                            tagInput = ""
                        },
                        enabled = tagInput.isNotBlank()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = stringResource(R.string.post_capture_cd_add_tag))
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Result of a separate-memory import: how many memories were
            // created and which images can be retried.
            val finishedBatch = batchState as? ImportBatchState.Finished
            if (finishedBatch != null && (finishedBatch.imported > 0 || finishedBatch.skipped > 0 || finishedBatch.failed.isNotEmpty())) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (finishedBatch.failed.isEmpty()) {
                                stringResource(R.string.import_batch_imported, finishedBatch.imported + finishedBatch.skipped)
                            } else {
                                stringResource(
                                    R.string.import_batch_partial,
                                    finishedBatch.imported + finishedBatch.skipped,
                                    finishedBatch.failed.size
                                )
                            },
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (finishedBatch.failed.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.import_batch_failed_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            TextButton(onClick = { creationViewModel.retryFailedImports() }) {
                                Text(stringResource(R.string.import_batch_retry))
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            // Save Now Button
            Button(
                onClick = {
                    if (isEditMode) {
                        memory?.let { existingMemory ->
                            val updatedMemory = existingMemory.copy(
                                userText = draftUserText,
                                imageUri = draftImageUris.firstOrNull(), // Backward compatibility
                                imageUris = draftImageUris,
                                audioFilePath = draftAudioUri,
                                bookmarkUrl = draftBookmarkUrl,
                                aiTags = draftTags.ifEmpty { null }
                            )
                            updateViewModel.updateMemory(updatedMemory)
                            navController.popBackStack(route = Screen.Gallery.route, inclusive = false)
                        } ?: run {
                            // Memory not loaded yet - log error
                             android.util.Log.e("PostCaptureScreen", "Attempted to update null memory")
                        }
                    } else {
                        creationViewModel.createMemory()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
                enabled = (isEditMode && memory != null) || (!isEditMode && uiState !is MemoryCreationUiState.Loading)
            ) {
                if (uiState is MemoryCreationUiState.Loading && !isEditMode) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else if (isEditMode && memory == null) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Icon(Icons.Default.AddCircle, contentDescription = stringResource(R.string.post_capture_cd_save_now), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isEditMode) stringResource(R.string.common_update) else stringResource(R.string.post_capture_save_now))
                }
            }

            if (uiState is MemoryCreationUiState.Error) {
                Text(text = (uiState as MemoryCreationUiState.Error).message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))
        }

        if (showAddImageSheet) {
            ModalBottomSheet(
                onDismissRequest = { showAddImageSheet = false },
                sheetState = sheetState
            ) {
                AddImageSourceSheet(
                    onGalleryClick = {
                        imagePickerLauncher.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    },
                    onCameraClick = {
                        val newImageUri = createImageUri(context)
                        tempImageUri = newImageUri
                        cameraLauncher.launch(newImageUri)
                    }
                )
            }
        }

        if (showPendingImportChoice) {
            ModalBottomSheet(
                onDismissRequest = {
                    showPendingImportChoice = false
                },
                sheetState = importSheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                ImageImportChoiceSheet(
                    imageCount = pendingImportImages.size,
                    choices = availableImportChoices(isEditing = false),
                    onSelect = { choice ->
                        val pending = pendingImportImages
                        showPendingImportChoice = false
                        pendingImportImages = emptyList()
                        appendStagedImages(pending)
                        creationViewModel.setImportMode(
                            if (choice == ImportChoice.SEPARATE) ImportMode.SEPARATE else ImportMode.GROUP
                        )
                        coroutineScope.launch { creationViewModel.clearPendingImport() }
                    },
                    onCancel = {
                        showPendingImportChoice = false
                        pendingImportImages = emptyList()
                        // The staged copies are dropped, the draft stays as it was.
                        coroutineScope.launch { creationViewModel.discardPendingImport() }
                    }
                )
            }
        }

        if (showImportChoiceSheet) {
            ModalBottomSheet(
                onDismissRequest = {
                    showImportChoiceSheet = false
                    pendingAddUris = emptyList()
                },
                sheetState = importSheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                ImageImportChoiceSheet(
                    imageCount = pendingAddUris.size,
                    choices = availableImportChoices(isEditing = false),
                    groupTitle = if (importIntoExistingDraft) {
                        stringResource(R.string.import_choice_add_to_current_title)
                    } else {
                        stringResource(R.string.import_choice_group_title)
                    },
                    groupDescription = if (importIntoExistingDraft) {
                        stringResource(R.string.import_choice_add_to_current_desc)
                    } else {
                        stringResource(R.string.import_choice_group_desc)
                    },
                    separateTitle = if (importIntoExistingDraft) {
                        stringResource(R.string.import_choice_separate_new_title)
                    } else {
                        stringResource(R.string.import_choice_separate_title)
                    },
                    separateDescription = if (importIntoExistingDraft) {
                        stringResource(R.string.import_choice_separate_new_desc)
                    } else {
                        stringResource(R.string.import_choice_separate_desc)
                    },
                    sharedNoteHint = !importIntoExistingDraft,
                    onSelect = { choice ->
                        val uris = pendingAddUris
                        showImportChoiceSheet = false
                        pendingAddUris = emptyList()
                        coroutineScope.launch {
                            val staged = creationViewModel.stageImages(uris)
                            if (staged.uris.isEmpty()) return@launch
                            if (staged.failedCount > 0) {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(R.string.import_failed_count, staged.failedCount),
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                            if (choice == ImportChoice.SEPARATE && importIntoExistingDraft) {
                                // The current draft stays untouched; the new
                                // images become memories of their own.
                                creationViewModel.importImagesSeparately(staged.uris)
                            } else {
                                appendStagedImages(staged.uris)
                                creationViewModel.setImportMode(
                                    if (choice == ImportChoice.SEPARATE) ImportMode.SEPARATE else ImportMode.GROUP
                                )
                            }
                        }
                    },
                    onCancel = {
                        showImportChoiceSheet = false
                        pendingAddUris = emptyList()
                    }
                )
            }
        }
        
        if (showUrlSheet) {
            ModalBottomSheet(
                onDismissRequest = { showUrlSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                        .navigationBarsPadding() // Handle safe area
                        .imePadding() // Handle keyboard
                ) {
                    Text(
                        text = stringResource(R.string.post_capture_sheet_add_link_title),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.post_capture_sheet_add_link_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    OutlinedTextField(
                        value = tempUrl,
                        onValueChange = { tempUrl = it },
                        placeholder = { Text(stringResource(R.string.common_url_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        leadingIcon = {
                            Icon(Icons.Default.Link, contentDescription = null)
                        }
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    Button(
                        onClick = {
                            creationViewModel.setDraftBookmarkUrl(tempUrl)
                            showUrlSheet = false
                            tempUrl = ""
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.post_capture_button_add_link),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun AddImageSourceSheet(
    onGalleryClick: () -> Unit,
    onCameraClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(stringResource(R.string.post_capture_sheet_add_image), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(bottom = 16.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onGalleryClick).padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Image, contentDescription = stringResource(R.string.post_capture_choose_gallery))
            Spacer(modifier = Modifier.width(16.dp))
            Text(stringResource(R.string.post_capture_choose_gallery), style = MaterialTheme.typography.bodyLarge)
        }
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onCameraClick).padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.PhotoCamera, contentDescription = stringResource(R.string.post_capture_take_picture))
            Spacer(modifier = Modifier.width(16.dp))
            Text(stringResource(R.string.post_capture_take_picture), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun createImageUri(context: Context): Uri {
    val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val imageFileName = "JPEG_${timeStamp}_"
    val storageDir: File? = context.filesDir
    val image = File.createTempFile(
        imageFileName,  /* prefix */
        ".jpg",         /* suffix */
        storageDir      /* directory */
    )
    return FileProvider.getUriForFile(
        Objects.requireNonNull(context),
        context.packageName + ".provider",
        image
    )
}
