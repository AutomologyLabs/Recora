package com.recora.app

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.hilt.work.HiltWorkerFactory
import com.recora.app.service.MemoryProcessingWorker
import com.recora.app.service.ScreenshotObserver
import com.recora.app.service.ThumbnailBackfillWorker
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.service.EdgeGestureService
import com.recora.app.data.local.dao.MemoryDao
import com.recora.app.data.repository.MemoryRepository
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class RecoraApplication : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject
    lateinit var screenshotObserver: ScreenshotObserver

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var memoryDao: MemoryDao

    @Inject
    lateinit var memoryRepository: MemoryRepository

    @Inject
    lateinit var crashReporter: com.recora.app.ai.ondevice.CrashReporter

    private val applicationScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private companion object {
        const val THUMBNAIL_BACKFILL_WORK = "thumbnail-backfill"
    }



    @Inject
    lateinit var hiltWorkerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()

        // Captures any uncaught exception to local storage as the process
        // dies; the Support button shares them with the diagnostic report.
        crashReporter.install()

        purgeExpiredTrash()
        trashMemoriesWithDeletedSources()
        recoverInterruptedProcessing()
        purgeLegacyCloudCredentials()
        enqueueThumbnailBackfill()
        screenshotObserver.start()
        ifNotPaused { enqueueMemoryProcessingWorker() }
        checkAndStartEdgeGestureService()
    }

    private fun purgeExpiredTrash() {
        applicationScope.launch {
            memoryRepository.purgeExpiredTrash()
        }
    }

    /**
     * Recora is local-only: the API keys of the retired cloud providers are
     * deleted from the device. The purge runs on the background scope, so a
     * DataStore write never sits on the launch path.
     */
    private fun purgeLegacyCloudCredentials() {
        applicationScope.launch {
            settingsRepository.purgeLegacyApiCredentials()
        }
    }

    // When the user deletes a capture from the system gallery, its memory is
    // trashed so Recora stops reading and re-processing the removed image.
    private fun trashMemoriesWithDeletedSources() {
        applicationScope.launch {
            try {
                memoryRepository.reconcileMissingSources(force = true)
            } catch (e: Exception) {
                Log.w("RecoraApp", "Source reconciliation skipped (${e.javaClass.simpleName})")
            }
        }
    }

    /**
     * The gallery shows a small preview of every image. The memories that
     * were saved before the previews existed get one in the background; the
     * app never waits for it.
     */
    private fun enqueueThumbnailBackfill() {
        val request = OneTimeWorkRequestBuilder<ThumbnailBackfillWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiresStorageNotLow(true)
                    .build()
            )
            .build()
        WorkManager.getInstance(this).enqueueUniqueWork(
            THUMBNAIL_BACKFILL_WORK,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    private fun ifNotPaused(action: () -> Unit) {
        applicationScope.launch {
            if (!settingsRepository.backgroundProcessingPausedFlow.first()) action()
        }
    }

    // No workers run before WorkManager initializes during onCreate, so any
    // PROCESSING row here was orphaned by a previous process death.
    private fun recoverInterruptedProcessing() {
        applicationScope.launch {
            val reclaimed = memoryDao.reclaimInterruptedProcessing()
            if (reclaimed > 0) {
                Log.d("RecoraApp", "Recovered $reclaimed interrupted memories")
            }
        }
    }

    private fun checkAndStartEdgeGestureService() {
        applicationScope.launch {
            val enabled = settingsRepository.edgeGestureEnabledFlow.first()
            if (enabled) {
                val intent = Intent(this@RecoraApplication, EdgeGestureService::class.java)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                } catch (e: Exception) {
                    // On Android 12+, we cannot start foreground service from background
                    Log.e("RecoraApp", "Failed to start EdgeGestureService: ${e.message}")
                }
            }
        }
    }

    private fun enqueueMemoryProcessingWorker() {
        // Safety net only: captures and manual saves already enqueue processing
        // on demand. A short interval here ran a foreground worker (OCR,
        // embeddings, notifications) every 15 minutes and drained the battery;
        // the long sweep just recovers items missed while the process was dead.
        val workRequest = PeriodicWorkRequestBuilder<MemoryProcessingWorker>(
            repeatInterval = 12,
            repeatIntervalTimeUnit = TimeUnit.HOURS
        )
            .setInitialDelay(10, TimeUnit.SECONDS) // Initial delay to allow app to start
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "MemoryProcessingWork",
            // UPDATE replaces the old 15-minute schedule on existing installs
            ExistingPeriodicWorkPolicy.UPDATE,
            workRequest
        )
    }

    // One image loader for the whole app: bounded disk cache so scrolling back
    // to an image does not decode it from scratch again.
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(64L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()

    override val workManagerConfiguration: Configuration
        get() {
            Log.d("RecoraApp", "Providing WorkManager Configuration with HiltWorkerFactory")
            return Configuration.Builder()
                .setWorkerFactory(hiltWorkerFactory)
                .build()
        }
}
