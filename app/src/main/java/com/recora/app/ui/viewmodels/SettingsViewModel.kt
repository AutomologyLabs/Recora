package com.recora.app.ui.viewmodels

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.recora.app.R
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.service.EdgeGestureService
import com.recora.app.service.ScreenshotObserver
import com.recora.app.BuildConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ModelImportUiState {
    object Idle : ModelImportUiState
    object Loading : ModelImportUiState
    data class Success(val message: String) : ModelImportUiState
    data class Error(val message: String) : ModelImportUiState
}

sealed interface BackupUiState {
    object Idle : BackupUiState
    object Loading : BackupUiState
    data class Success(val message: String) : BackupUiState
    data class Error(val message: String) : BackupUiState
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val screenshotObserver: ScreenshotObserver,
    private val backupRepository: com.recora.app.data.repository.BackupRepository,
    private val memoryRepository: com.recora.app.data.repository.MemoryRepository,
    private val onDeviceModelManager: com.recora.app.ai.ondevice.OnDeviceModelManager,
    private val memoryDao: com.recora.app.data.local.dao.MemoryDao,
    private val diagnostics: com.recora.app.ai.ondevice.DiagnosticsBuffer,
    private val crashReporter: com.recora.app.ai.ondevice.CrashReporter
) : ViewModel() {

    // Backup State
    private val _backupUiState = MutableStateFlow<BackupUiState>(BackupUiState.Idle)
    val backupUiState: StateFlow<BackupUiState> = _backupUiState.asStateFlow()


    val autoIndexScreenshots: StateFlow<Boolean> = settingsRepository.autoIndexScreenshotsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val autoIndexPhotos: StateFlow<Boolean> = settingsRepository.autoIndexPhotosFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    data class ProcessingCounts(val queued: Int, val processing: Int, val indexed: Int, val failed: Int)

    val processingCounts: StateFlow<ProcessingCounts> =
        memoryRepository.getMemories().map { memories ->
            ProcessingCounts(
                queued = memories.count { it.status == "PENDING" },
                processing = memories.count { it.status == "PROCESSING" },
                indexed = memories.count { it.status == "COMPLETED" },
                failed = memories.count { it.status == "FAILED" }
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = ProcessingCounts(0, 0, 0, 0)
        )

    val backgroundProcessingPaused: StateFlow<Boolean> = settingsRepository.backgroundProcessingPausedFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    // Notification Preferences
    val notificationsEnabled: StateFlow<Boolean> = settingsRepository.notificationsEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val notificationFilter: StateFlow<String> = settingsRepository.notificationFilterFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "ALL"
        )

    // Share Sheet Preference
    val showInShareSheet: StateFlow<Boolean> = settingsRepository.showInShareSheetFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    // Onboarding State
    val isOnboardingCompleted: StateFlow<Boolean> = settingsRepository.isOnboardingCompletedFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    // Highlights State
    val showHighlights: StateFlow<Boolean> = settingsRepository.showHighlightsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    // User System Prompt State
    private val _userSystemPrompt = MutableStateFlow("")
    val userSystemPrompt: StateFlow<String> = _userSystemPrompt.asStateFlow()

    // Theme Settings
    val dynamicThemingEnabled: StateFlow<Boolean> = settingsRepository.dynamicThemingEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = true
        )

    val appThemeMode: StateFlow<String> = settingsRepository.appThemeModeFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "SYSTEM"
        )

    val amoledModeEnabled: StateFlow<Boolean> = settingsRepository.amoledModeEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val selectedColor: StateFlow<Int> = settingsRepository.selectedColorFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = -1
        )

    // Edge Gesture Settings
    val edgeGestureEnabled: StateFlow<Boolean> = settingsRepository.edgeGestureEnabledFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = false
        )

    val edgeGestureSide: StateFlow<String> = settingsRepository.edgeGestureSideFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "RIGHT"
        )

    val edgeGestureActionSwipeUp: StateFlow<String> = settingsRepository.edgeGestureActionSwipeUpFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "NONE"
        )

    val edgeGestureActionSwipeDown: StateFlow<String> = settingsRepository.edgeGestureActionSwipeDownFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "NONE"
        )

    val edgeGestureActionDoubleTap: StateFlow<String> = settingsRepository.edgeGestureActionDoubleTapFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = "NONE"
        )

    // New Edge Gesture Appearance Settings
    val edgeGesturePositionY: StateFlow<Int> = settingsRepository.edgeGesturePositionYFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = 50)

    val edgeGestureHeightPercent: StateFlow<Int> = settingsRepository.edgeGestureHeightPercentFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = 30)

    val edgeGestureWidth: StateFlow<Int> = settingsRepository.edgeGestureWidthFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = 20)

    val edgeGestureDualHandles: StateFlow<Boolean> = settingsRepository.edgeGestureDualHandlesFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = false)

    val edgeGestureVisible: StateFlow<Boolean> = settingsRepository.edgeGestureVisibleFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = true)

    // New Behavior Settings
    val audioAutoStart: StateFlow<Boolean> = settingsRepository.audioAutoStartFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = true)

    val postCaptureBehavior: StateFlow<String> = settingsRepository.postCaptureBehaviorFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = "FOREGROUND")

    val autoRemindersEnabled: StateFlow<Boolean> = settingsRepository.autoRemindersEnabledFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = true)

    val syncDeletionEnabled: StateFlow<Boolean> = settingsRepository.syncDeletionEnabledFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = false)


    // External Task Manager Integration
    val externalTaskManager: StateFlow<String> = settingsRepository.externalTaskManagerFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = "NONE")

    // Local Model Configuration
    val localModelPath: StateFlow<String?> = settingsRepository.localModelPathFlow
        .stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5000), initialValue = null)

    private val _localModelImportState = MutableStateFlow<ModelImportUiState>(ModelImportUiState.Idle) // Reuse ModelImportUiState for simplicity or create new
    val localModelImportState: StateFlow<ModelImportUiState> = _localModelImportState.asStateFlow()

    // On-Device AI models (curated downloads, fully offline)
    data class OnDeviceModelUi(
        val id: String,
        val displayName: String,
        val description: String,
        val sizeMb: Long,
        val isDownloaded: Boolean,
        /** Whether the installed bytes still match the catalogue entry. */
        val integrity: com.recora.app.ai.ondevice.OnDeviceModelManager.InstallState =
            com.recora.app.ai.ondevice.OnDeviceModelManager.InstallState.NotInstalled,
        /** False when this device lacks the RAM or storage for the model. */
        val isSupported: Boolean,
        val downloadState: com.recora.app.ai.ondevice.ModelDownloadState
    )

    private suspend fun snapshotModels(): List<OnDeviceModelUi> =
        com.recora.app.ai.ondevice.OnDeviceModelRegistry.all.map { model ->
            val state = onDeviceModelManager.installState(model)
            OnDeviceModelUi(
                id = model.id,
                displayName = model.displayName,
                description = model.description,
                sizeMb = model.sizeBytes / (1024 * 1024),
                isDownloaded = state != com.recora.app.ai.ondevice.OnDeviceModelManager.InstallState.NotInstalled,
                integrity = state,
                isSupported = onDeviceModelManager.isSupported(model),
                downloadState = onDeviceModelManager.downloadStates.value[model.id]
                    ?: com.recora.app.ai.ondevice.ModelDownloadState.Idle
            )
        }

    private val _onDeviceModels = MutableStateFlow<List<OnDeviceModelUi>>(emptyList())
    val onDeviceModels: StateFlow<List<OnDeviceModelUi>> = _onDeviceModels.asStateFlow()

    private val _onDeviceStorageBytes = MutableStateFlow(0L)
    val onDeviceStorageBytes: StateFlow<Long> = _onDeviceStorageBytes.asStateFlow()


    // ==================== DIAGNOSTIC REPORT ====================

    /**
     * Builds the full Recorai diagnostic report (device info, model state,
     * database status, recent in-app errors, own logcat when readable)
     * and returns a content:// Uri ready to share, or null on failure.
     */
    fun sendDiagnostics(onReady: (android.net.Uri?) -> Unit) {
        viewModelScope.launch {
            onReady(buildDiagnosticsReport())
        }
    }

    suspend fun buildDiagnosticsReport(): android.net.Uri? = try {
        val version = com.recora.app.BuildConfig.VERSION_NAME + " (" + com.recora.app.BuildConfig.VERSION_CODE + ")"
        val sb = StringBuilder()
        sb.appendLine("Recora diagnostic report")
        sb.appendLine("Generated ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
        sb.appendLine()
        sb.append(diagnostics.deviceSection(version))
        sb.appendLine()

        sb.appendLine("== Recorai (on-device AI) ==")
        sb.append("provider: Recorai (locked, on-device only)").appendLine()
        com.recora.app.ai.ondevice.OnDeviceModelRegistry.all.forEach { m ->
            val installed = onDeviceModelManager.isDownloaded(m)
            val verified = installed && onDeviceModelManager.isUsable(m)
            sb.append("model ").append(m.displayName).append(": ")
                .append(if (installed) "installed" else "not installed")
                .append(if (installed && !verified) " (INTEGRITY CHECK FAILED)" else "")
                .appendLine()
        }
        sb.append("model storage: ").append(onDeviceModelManager.storageUsedBytes() / (1024 * 1024)).appendLine(" MB")
        sb.appendLine()

        sb.appendLine("== Memories ==")
        val counts = HashMap<String, Int>()
        memoryDao.getAllMemories().first().groupBy { it.status }.forEach { (status, list) ->
            counts[status] = list.size
        }
        sb.append("total: ").append(counts.values.sum()).appendLine()
        counts.forEach { (status, n) -> sb.append("status ").append(status).append(": ").append(n).appendLine() }
        sb.appendLine()

        sb.appendLine("== Crash reports (uncaught exceptions from previous sessions) ==")
        val crashes = crashReporter.reports()
        if (crashes.isEmpty()) {
            sb.appendLine("No crashes recorded.")
        } else {
            sb.appendLine("count: " + crashes.size)
            crashes.take(3).forEach { f ->  // newest 3, full text
                sb.appendLine("--- ${f.name} ---")
                sb.appendLine(com.recora.app.ai.ondevice.DiagnosticsBuffer.sanitize(f.readText()))
            }
            crashes.drop(3).forEach { f -> sb.appendLine("(older: ${f.name})") }
        }
        sb.appendLine()

        sb.appendLine("== Recent in-app errors (persistent, survives release builds) ==")
        sb.appendLine(diagnostics.snapshot())
        sb.appendLine()

        sb.appendLine("== App logcat (own process; empty on release builds) ==")
        sb.appendLine(ownLogcat())
        sb.appendLine("== End of report ==")

        val outFile = java.io.File(context.cacheDir, "recorai-diagnostics-${System.currentTimeMillis()}.txt")
        outFile.writeText(sb.toString())
        androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".provider", outFile)
    } catch (e: Exception) {
        android.util.Log.e("SettingsViewModel", "diagnostics report failed", e)
        null
    }

    private fun ownLogcat(): String = try {
        val pid = android.os.Process.myPid()
        val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "--pid=$pid", "-t", "1000"))
        val text = process.inputStream.bufferedReader().readText()
        process.waitFor()
        if (text.isBlank()) {
            "(logcat returned nothing; release builds strip app logs - see the persistent section above)"
        } else {
            com.recora.app.ai.ondevice.DiagnosticsBuffer.sanitize(text)
        }
    } catch (e: Exception) {
        "(logcat unavailable: ${e.message})"
    }

    init {
        // Mirror on-device model manager state for the settings UI.
        viewModelScope.launch {
            onDeviceModelManager.downloadStates.collect {
                _onDeviceModels.value = snapshotModels()
                _onDeviceStorageBytes.value = onDeviceModelManager.storageUsedBytes()
            }
        }
    }

    /**
     * Downloads a model in the background. The worker keeps running when the
     * app is closed and continues an interrupted download where it stopped.
     */
    fun downloadOnDeviceModel(modelId: String) {
        val model = com.recora.app.ai.ondevice.OnDeviceModelRegistry.byId(modelId) ?: return
        if (!onDeviceModelManager.isSupported(model)) {
            viewModelScope.launch { _onDeviceModels.value = snapshotModels() }
            return
        }
        val request = androidx.work.OneTimeWorkRequestBuilder<com.recora.app.service.ModelDownloadWorker>()
            .setInputData(
                androidx.work.Data.Builder()
                    .putString(com.recora.app.service.ModelDownloadWorker.KEY_MODEL_ID, modelId)
                    .build()
            )
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                60,
                java.util.concurrent.TimeUnit.SECONDS
            )
            .build()
        androidx.work.WorkManager.getInstance(context)
            .enqueueUniqueWork(
                com.recora.app.service.ModelDownloadWorker.WORK_NAME + ":" + modelId,
                androidx.work.ExistingWorkPolicy.REPLACE,
                request
            )
    }

    fun deleteOnDeviceModel(modelId: String) {
        viewModelScope.launch {
            val model = com.recora.app.ai.ondevice.OnDeviceModelRegistry.byId(modelId) ?: return@launch
            onDeviceModelManager.delete(model)
            // Re-publish state immediately so the UI reflects the removal.
            _onDeviceModels.value = snapshotModels()
            _onDeviceStorageBytes.value = onDeviceModelManager.storageUsedBytes()
        }
    }

    fun setAutoIndexScreenshots(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoIndexScreenshots(enabled)
            screenshotObserver.refresh()
        }
    }

    fun toggleBackgroundProcessing(paused: Boolean) {
        viewModelScope.launch {
            settingsRepository.setBackgroundProcessingPaused(paused)
            if (paused) screenshotObserver.stop() else screenshotObserver.refresh()
        }
    }

    fun setAutoIndexPhotos(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoIndexPhotos(enabled)
            screenshotObserver.refresh()
        }
    }

    fun setAutoRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAutoRemindersEnabled(enabled)
        }
    }

    fun setSyncDeletionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setSyncDeletionEnabled(enabled)
        }
    }

    // Notification Actions
    fun toggleNotifications(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setNotificationsEnabled(enabled)
        }
    }

    fun setNotificationFilter(filter: String) {
        viewModelScope.launch {
            settingsRepository.setNotificationFilter(filter)
        }
    }

    // Share Sheet Actions
    fun setShowInShareSheet(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowInShareSheet(enabled)
        }
    }

    // Onboarding Actions
    fun completeOnboarding() {
        viewModelScope.launch {
            settingsRepository.setOnboardingCompleted(true)
        }
    }

    // Highlights Actions
    fun setShowHighlights(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setShowHighlights(enabled)
        }
    }

    // User System Prompt Actions
    fun onUserSystemPromptChange(prompt: String) {
        _userSystemPrompt.value = prompt
    }

    fun saveUserSystemPrompt() {
        viewModelScope.launch {
            settingsRepository.saveUserSystemPrompt(_userSystemPrompt.value)
        }
    }

    // User Context Actions
    fun setDynamicThemingEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDynamicThemingEnabled(enabled)
        }
    }

    fun setAppThemeMode(mode: String) {
        viewModelScope.launch {
            settingsRepository.setAppThemeMode(mode)
        }
    }

    fun setAmoledModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setAmoledModeEnabled(enabled)
        }
    }

    fun setSelectedColor(color: Int) {
        viewModelScope.launch {
            settingsRepository.setSelectedColor(color)
        }
    }

    fun setEdgeGestureEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setEdgeGestureEnabled(enabled)
            if (enabled) {
                startEdgeGestureService()
            } else {
                stopEdgeGestureService()
            }
        }
    }

    private fun startEdgeGestureService() {
        val intent = Intent(context, EdgeGestureService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    private fun stopEdgeGestureService() {
        val intent = Intent(context, EdgeGestureService::class.java)
        context.stopService(intent)
    }

    fun setEdgeGestureSide(side: String) {
        viewModelScope.launch {
            settingsRepository.setEdgeGestureSide(side)
        }
    }

    fun setEdgeGestureActionSwipeUp(action: String) {
        viewModelScope.launch {
            settingsRepository.setEdgeGestureActionSwipeUp(action)
        }
    }

    fun setEdgeGestureActionSwipeDown(action: String) {
        viewModelScope.launch {
            settingsRepository.setEdgeGestureActionSwipeDown(action)
        }
    }

    fun setEdgeGestureActionDoubleTap(action: String) {
        viewModelScope.launch {
            settingsRepository.setEdgeGestureActionDoubleTap(action)
        }
    }

    // New Setters
    fun setEdgeGesturePositionY(percent: Int) {
        viewModelScope.launch { settingsRepository.setEdgeGesturePositionY(percent) }
    }

    fun setEdgeGestureHeightPercent(percent: Int) {
        viewModelScope.launch { settingsRepository.setEdgeGestureHeightPercent(percent) }
    }

    fun setEdgeGestureWidth(width: Int) {
        viewModelScope.launch { settingsRepository.setEdgeGestureWidth(width) }
    }

    fun setEdgeGestureDualHandles(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setEdgeGestureDualHandles(enabled) }
    }

    fun setEdgeGestureVisible(visible: Boolean) {
        viewModelScope.launch { settingsRepository.setEdgeGestureVisible(visible) }
    }

    fun setAudioAutoStart(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAudioAutoStart(enabled) }
    }

    fun setPostCaptureBehavior(behavior: String) {
        viewModelScope.launch { settingsRepository.setPostCaptureBehavior(behavior) }
    }


    fun setExternalTaskManager(manager: String) {
        viewModelScope.launch { settingsRepository.setExternalTaskManager(manager) }
    }


    fun importLocalModel(uri: android.net.Uri) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            _localModelImportState.value = ModelImportUiState.Loading
            try {
                // First, delete any existing local model files to prevent accumulation
                context.filesDir.listFiles()?.filter { 
                    it.name.startsWith("local_model_") 
                }?.forEach { oldFile ->
                    oldFile.delete()
                    android.util.Log.d("SettingsViewModel", "Deleted old model: ${oldFile.name}")
                }
                
                // Determine the file extension from the URI
                val contentResolver = context.contentResolver
                val mimeType = contentResolver.getType(uri)
                val extension = when {
                    uri.path?.contains(".task") == true -> "task"
                    uri.path?.contains(".tflite") == true -> "tflite"
                    uri.path?.contains(".literlm") == true -> "literlm"
                    mimeType?.contains("octet-stream") == true -> "bin"
                    else -> uri.lastPathSegment?.substringAfterLast('.', "bin") ?: "bin"
                }
                
                val inputStream = contentResolver.openInputStream(uri) 
                    ?: throw java.io.IOException("Cannot open input stream")
                
                val fileName = "local_model_" + System.currentTimeMillis() + "." + extension
                val file = java.io.File(context.filesDir, fileName)
                
                file.outputStream().use { output ->
                    inputStream.copyTo(output)
                }

                val absolutePath = file.absolutePath
                settingsRepository.setLocalModelPath(absolutePath)
                _localModelImportState.value = ModelImportUiState.Success(context.getString(R.string.vm_local_model_imported))
            } catch (e: Exception) {
                _localModelImportState.value = ModelImportUiState.Error(context.getString(R.string.vm_local_import_failed, e.message ?: ""))
            }
        }
    }

    fun clearLocalModel() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                // Get the current model path before clearing
                val currentPath = settingsRepository.localModelPathFlow.first()
                if (!currentPath.isNullOrBlank()) {
                    val file = java.io.File(currentPath)
                    if (file.exists()) {
                        val deleted = file.delete()
                        android.util.Log.d("SettingsViewModel", "Model file deleted: $deleted, path: $currentPath")
                    }
                }
                
                // Also clean up any orphaned model files in filesDir
                context.filesDir.listFiles()?.filter { 
                    it.name.startsWith("local_model_") 
                }?.forEach { orphanFile ->
                    orphanFile.delete()
                    android.util.Log.d("SettingsViewModel", "Cleaned up orphan model: ${orphanFile.name}")
                }
                
            } catch (e: Exception) {
                android.util.Log.e("SettingsViewModel", "Error deleting model file", e)
            }
            
            // Clear the path reference
            settingsRepository.setLocalModelPath("")
            _localModelImportState.value = ModelImportUiState.Idle
        }
    }

    init {
        viewModelScope.launch {
            _userSystemPrompt.value = settingsRepository.userSystemPromptFlow.first()
        }
    }

    // Backup Actions
    fun exportBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            _backupUiState.value = BackupUiState.Loading
            backupRepository.exportBackup(uri).collect { result ->
                result.onSuccess {
                    _backupUiState.value = BackupUiState.Success(context.getString(R.string.vm_backup_exported))
                }.onFailure { e ->
                    _backupUiState.value = BackupUiState.Error(context.getString(R.string.vm_backup_export_failed, e.localizedMessage ?: ""))
                }
            }
        }
    }

    fun importBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            _backupUiState.value = BackupUiState.Loading
            backupRepository.importBackup(uri).collect { result ->
                result.onSuccess { count ->
                    _backupUiState.value = BackupUiState.Success(context.getString(R.string.vm_backup_imported, count))
                }.onFailure { e ->
                    _backupUiState.value = BackupUiState.Error(context.getString(R.string.vm_backup_import_failed, e.localizedMessage ?: ""))
                }
            }
        }
    }

    fun resetBackupState() {
        _backupUiState.value = BackupUiState.Idle
    }
}
