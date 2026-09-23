package com.example.recora.service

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
import com.example.recora.data.local.dao.MemoryDao
import com.example.recora.data.repository.SettingsRepository
import com.example.recora.service.MemoryProcessingWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ScreenshotObserver"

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
        scope.launch { scanIfIndexingEnabled() }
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

    private val handler = Handler(Looper.getMainLooper())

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
            if (enabled) {
                enqueueScreenshot(uri, showToast = isScreenshot)
            }
        }
    }

    private suspend fun scanIfIndexingEnabled() {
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
        val selection = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                "${MediaStore.MediaColumns.IS_PENDING} = 0 AND ${MediaStore.MediaColumns.IS_TRASHED} = 0"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                "${MediaStore.MediaColumns.IS_PENDING} = 0"
            else -> null
        }
        val indexedBySource = memoryDao.getAllMemoriesIncludingHidden()
            .first()
            .mapNotNull { memory -> memory.originalMediaUri?.let { it to memory } }
            .toMap()

        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            null,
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
                if (sourceChanged || interrupted) enqueueScreenshot(imageUri, showToast = false)
            }
        }
    }

    private fun enqueueScreenshot(uri: Uri, showToast: Boolean) {
        val inputData = Data.Builder()
            .putString(MemoryProcessingWorker.KEY_IMAGE_URI, uri.toString())
            .build()
        val workRequest = OneTimeWorkRequestBuilder<MemoryProcessingWorker>()
            .setInputData(inputData)
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        val workName = "screenshot-${UUID.nameUUIDFromBytes(uri.toString().toByteArray())}"
        workManager.enqueueUniqueWork(workName, ExistingWorkPolicy.KEEP, workRequest)

        if (showToast) {
            handler.post {
                android.widget.Toast.makeText(
                    context,
                    "Screenshot saved to Recora!",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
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
            Log.w(TAG, "Failed to check pending/trashed status for $uri: ${e.message}")
        }
        return false
    }

    private fun isScreenshot(uri: Uri): Boolean {
        Log.d(TAG, "isScreenshot checking URI: $uri")
        val projection = arrayOf(MediaStore.Images.Media.DISPLAY_NAME)
        try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val displayName = cursor.getString(cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME))
                    Log.d(TAG, "Checking file: $displayName")
                    val isScreen = isScreenshotName(displayName)
                    Log.d(TAG, "Is screenshot? $isScreen")
                    return isScreen
                } else {
                    Log.d(TAG, "Cursor is empty for URI: $uri")
                }
            } ?: run {
                Log.d(TAG, "Query returned null cursor for URI: $uri")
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
