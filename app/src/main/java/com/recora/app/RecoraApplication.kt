package com.recora.app

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.hilt.work.HiltWorkerFactory
import com.recora.app.service.MemoryProcessingWorker
import com.recora.app.service.ScreenshotObserver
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
import dagger.hilt.android.HiltAndroidApp
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class RecoraApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var screenshotObserver: ScreenshotObserver

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var memoryDao: MemoryDao

    @Inject
    lateinit var memoryRepository: MemoryRepository

    private val applicationScope = CoroutineScope(Dispatchers.IO + SupervisorJob())



    @Inject
    lateinit var hiltWorkerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        purgeExpiredTrash()
        recoverInterruptedProcessing()
        ifPaused { screenshotObserver.start() }
        ifNotPaused { enqueueMemoryProcessingWorker() }
        checkAndStartEdgeGestureService()
    }

    private fun purgeExpiredTrash() {
        applicationScope.launch {
            memoryRepository.purgeExpiredTrash()
        }
    }

    private fun ifNotPaused(action: () -> Unit) {
        applicationScope.launch {
            if (!settingsRepository.backgroundProcessingPausedFlow.first()) action()
        }
    }

    private fun ifPaused(action: () -> Unit) {
        applicationScope.launch {
            if (settingsRepository.backgroundProcessingPausedFlow.first()) action()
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
        val workRequest = PeriodicWorkRequestBuilder<MemoryProcessingWorker>(
            repeatInterval = 15, // Repeat every 15 minutes
            repeatIntervalTimeUnit = TimeUnit.MINUTES
        )
            .setInitialDelay(10, TimeUnit.SECONDS) // Initial delay to allow app to start
            .build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "MemoryProcessingWork",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }

    override val workManagerConfiguration: Configuration
        get() {
            Log.d("RecoraApp", "Providing WorkManager Configuration with HiltWorkerFactory")
            return Configuration.Builder()
                .setWorkerFactory(hiltWorkerFactory)
                .build()
        }
}
