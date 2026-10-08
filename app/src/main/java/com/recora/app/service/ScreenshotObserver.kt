package com.recora.app.service

import android.Manifest
import android.content.Context
import android.content.ContentUris
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.recora.app.data.local.dao.MemoryDao
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.service.MemoryProcessingWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ScreenshotObserver"
private const val CAPTURE_WORK_NAME = "capture-processing"

@Singleton
class ScreenshotObserver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val memoryDao: MemoryDao
) : ContentObserver(Handler(Looper.getMainLooper())) {

    private val workManager by lazy { WorkManager.getInstance(context) }

    private val job = SupervisorJob()
    private val scope = CoroutineScope(Dispatchers.IO + job)
    private var isStarted = false
    private var registeredPermission: Boolean? = null
    private var lastAutoIndexSetting: Boolean? = null

    init {
        Log.d(TAG, "ScreenshotObserver instance created: ${System.identityHashCode(this)}")
    }

    fun start() {
        val hasPermission = hasImagePermission()
        if (registeredPermission == hasPermission) {
            if (hasPermission && !isStarted) registerObserver()
            return
        }

        if (isStarted) {
            context.contentResolver.unregisterContentObserver(this)
            isStarted = false
        }
        lastAutoIndexSetting = null
        registeredPermission = hasPermission
        if (!hasPermission) return

        registerObserver()
        scope.launch {
            initializeCaptureBaseline()
            scanIfIndexingEnabled()
        }
    }

    fun refresh() {
        if (registeredPermission != hasImagePermission()) {
            start()
            return
        }
        if (isStarted) scope.launch { scanIfIndexingEnabled() }
    }

    private fun registerObserver() {
        context.contentResolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            true,
            this
        )
        isStarted = true
    }

    fun stop() {
        if (isStarted) context.contentResolver.unregisterContentObserver(this)
        isStarted = false
        registeredPermission = null
        lastAutoIndexSetting = null
        Log.d(TAG, "ScreenshotObserver stopped")
    }


    override fun onChange(selfChange: Boolean, uri: Uri?) {
        super.onChange(selfChange, uri)
        if (!isStarted) return
        if (uri == null) {
            scope.launch {
                scanIfIndexingEnabled()
            }
            return
        }

        scope.launch {
            val isScreenshot = !isPendingOrTrashed(uri) && isScreenshot(uri)
            val enabled = if (isScreenshot) {
                settingsRepository.autoIndexScreenshotsFlow.first()
            } else {
                settingsRepository.autoIndexPhotosFlow.first()
            }
            // The background-processing kill switch wins over both auto-index
            // toggles: while paused, new captures are tracked only on next resume.
            val paused = settingsRepository.backgroundProcessingPausedFlow.first()
            if (enabled && !paused) {
                enqueueScreenshot(uri)
            }
        }
    }

    private suspend fun initializeCaptureBaseline() {
        if (settingsRepository.captureBaselineSecondsFlow.first() != 0L) return
        settingsRepository.setCaptureBaselineSeconds(System.currentTimeMillis() / 1000)
    }

    private suspend fun scanIfIndexingEnabled() {
        // A scan must never observe a missing baseline: refresh() can race
        // start()'s initialization, and a zero baseline would backfill the
        // user's entire photo history. initializeCaptureBaseline() is
        // idempotent, so calling it here first closes the race.
        initializeCaptureBaseline()
        val screenshotsEnabled = settingsRepository.autoIndexScreenshotsFlow.first()
        val photosEnabled = settingsRepository.autoIndexPhotosFlow.first()
        val shouldScan = (screenshotsEnabled || photosEnabled) &&
            lastAutoIndexSetting != true
        lastAutoIndexSetting = screenshotsEnabled || photosEnabled
        if (!shouldScan) return
        scanExistingImages(screenshotsEnabled, photosEnabled)
    }

    private suspend fun scanExistingImages(screenshotsEnabled: Boolean, photosEnabled: Boolean) {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.SIZE
        )
        // Only media added after the capture baseline is considered; the photo
        // history that predates Recora's capture watching is never backfilled.
        val baselineSeconds = settingsRepository.captureBaselineSecondsFlow.first()
        val (selection, selectionArgs) = captureBackfillSelection(baselineSeconds)
        val indexedBySource = memoryDao.getAllMemoriesIncludingHidden()
            .first()
            .mapNotNull { memory -> memory.originalMediaUri?.let { it to memory } }
            .toMap()

        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
            val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIndex).orEmpty()
                val isScreenshot = isScreenshotName(name)
                val enabled = if (isScreenshot) screenshotsEnabled else photosEnabled
                if (!enabled) continue
                val imageUri = ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    cursor.getLong(idIndex)
                )
                val existing = indexedBySource[imageUri.toString()]
                val sourceChanged = existing == null ||
                    existing.sourceModifiedAt != cursor.getLong(modifiedIndex) ||
                    existing.sourceSizeBytes != cursor.getLong(sizeIndex)
                val interrupted = existing?.status == "PENDING" || existing?.status == "PROCESSING"
                if (sourceChanged || interrupted) enqueueScreenshot(imageUri)
            }
        }
    }

    private fun enqueueScreenshot(uri: Uri) {
        val inputData = Data.Builder()
            .putString(MemoryProcessingWorker.KEY_IMAGE_URI, uri.toString())
            .build()
        val workRequest = OneTimeWorkRequestBuilder<MemoryProcessingWorker>()
            .setInputData(inputData)
            .build()
        // A single appends-to chain means a camera burst results in one
        // background pass (one foreground notification, one OCR batch)
        // instead of one expedited foreground worker per photo, which
        // drained the battery during rapid capture.
        workManager.enqueueUniqueWork(
            CAPTURE_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            workRequest
        )
    }

    private fun hasImagePermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun isPendingOrTrashed(uri: Uri): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        
        val projection = arrayOf(
            MediaStore.MediaColumns.IS_PENDING,
            MediaStore.MediaColumns.IS_TRASHED
        )
        
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val isPending = cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_PENDING)) == 1
                    val isTrashed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        cursor.getInt(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_TRASHED)) == 1
                    } else false
                    
                    return isPending || isTrashed
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to check pending/trashed status: ${e.message}")
        }
        return false
    }

    private fun isScreenshot(uri: Uri): Boolean {
        val projection = arrayOf(MediaStore.Images.Media.DISPLAY_NAME)
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val displayName = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME))
                    val isScreen = isScreenshotName(displayName)
                    Log.d(TAG, "Is screenshot? $isScreen")
                    return isScreen
                } else {
                    Log.d(TAG, "Cursor is empty")
                }
            } ?: run {
                Log.d(TAG, "Query returned null cursor")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking if screenshot", e)
        }
        return false
    }

    private fun isScreenshotName(displayName: String): Boolean =
        displayName.contains("screenshot", ignoreCase = true) &&
            !displayName.contains("thumbnail", ignoreCase = true)
}

/**
 * Selection for the backfill scan. Skips pending/trashed rows and, crucially,
 * restricts the query to media added at or after the capture baseline so a
 * fresh permission grant never dumps the user's whole photo history.
 * The baseline is in MediaStore DATE_ADDED units (wall-clock seconds).
 */
internal fun captureBackfillSelection(
    baselineSeconds: Long
): Pair<String?, Array<String>> {
    val clauses = mutableListOf<String>()
    val args = mutableListOf<String>()

    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        clauses.add("${MediaStore.MediaColumns.IS_PENDING} = 0")
    }
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
        clauses.add("${MediaStore.MediaColumns.IS_TRASHED} = 0")
    }
    if (baselineSeconds > 0) {
        clauses.add("${MediaStore.Images.Media.DATE_ADDED} >= ?")
        args.add(baselineSeconds.toString())
    }

    val selection = clauses.takeIf { it.isNotEmpty() }?.joinToString(" AND ")
    return selection to args.toTypedArray()
}
