package com.recora.app.service

import android.content.Context
import android.net.Uri
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.recora.app.data.local.dao.MemoryDao
import com.recora.app.data.repository.MemoryRepository
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.ai.MediaPipeTextEmbedder
import com.recora.app.data.remote.ai.AIProviderFactory
import com.recora.app.data.remote.ai.LocalAIProvider
import com.recora.app.processing.OcrTextExtractor
import com.google.gson.Gson
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import android.util.Log
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.recora.app.R
import android.content.pm.ServiceInfo

private const val TAG = "MemoryProcessingWorker"

@HiltWorker
class MemoryProcessingWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val memoryRepository: MemoryRepository,
    private val memoryDao: MemoryDao,
    private val ocrTextExtractor: OcrTextExtractor,
    private val textEmbedder: MediaPipeTextEmbedder,
    private val settingsRepository: SettingsRepository,
    private val providerFactory: AIProviderFactory,
    private val gson: Gson,
    private val actionNotificationHandler: ActionNotificationHandler,
    private val diagnostics: com.recora.app.ai.ondevice.DiagnosticsBuffer
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val KEY_IMAGE_URI = "image_uri"
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return createForegroundInfo()
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "doWork started")
        try {
            setForeground(createForegroundInfo())
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException on Android 12+ if app is in background
            Log.w(TAG, "Failed to run as foreground service: ${e.message}. Continuing as background worker.")
        }

        val imageUriString = inputData.getString(KEY_IMAGE_URI)
        if (imageUriString != null) {
            Log.d(TAG, "Processing screenshot source")
            val imageUri = Uri.parse(imageUriString)
            memoryRepository.createMemoryFromUri(imageUri)
            // Captures deleted from the system gallery right after being taken
            // (or before this run) must not linger as readable memories.
            runCatching { memoryRepository.trashMemoriesWithMissingSources() }
                .onFailure { Log.w(TAG, "Source reconciliation skipped: ${it.message}") }
            return Result.success()
        }

        // Any sweep is also a chance to reconcile captures the user deleted
        // from the system gallery since the last run.
        runCatching { memoryRepository.trashMemoriesWithMissingSources() }
            .onFailure { Log.w(TAG, "Source reconciliation skipped: ${it.message}") }

        val pendingMemories = memoryDao.getAllMemories().first().filter { it.status == "PENDING" || it.status == "FAILED" }
        if (pendingMemories.isEmpty()) {
            Log.d(TAG, "No pending memories to process")
            return Result.success()
        }

        Log.d(TAG, "Found ${pendingMemories.size} pending memories to process")

        // Resolved once for the whole run: the consent gate and every
        // provider call below see the same instance, so a settings flip
        // mid-run can never reroute a memory.
        val provider = providerFactory.getProvider()

        for (memory in pendingMemories) {
            // Atomic check to ensure only one worker processes this memory
            if (memoryDao.markAsProcessing(memory.id) != 1) {
                Log.d(TAG, "Memory ${memory.id} is already being processed or finished by another worker. Skipping.")
                continue
            }
            
            Log.d(TAG, "Processing memory ${memory.id}")

            // Use imageUris if available, otherwise fallback to single imageUri wrapped in list
            val imagesToProcess = memory.imageUris ?: listOfNotNull(memory.imageUri)
            val freshMemory = memoryDao.getMemoryById(memory.id).first() ?: memory

            // Local OCR runs first so searchable text survives without network or AI
            val primaryImage = imagesToProcess.firstOrNull()
            if (primaryImage != null && freshMemory.ocrText == null) {
                ocrTextExtractor.extractText(Uri.parse(primaryImage))
                    .onSuccess { text ->
                        if (text.isNotEmpty()) {
                            memoryDao.updateMemory(
                                freshMemory.copy(
                                    ocrText = text,
                                    ocrProcessorVersion = OcrTextExtractor.PROCESSOR_VERSION
                                )
                            )
                        }
                    }
                    .onFailure { e ->
                        Log.w(TAG, "OCR failed for memory ${memory.id}: ${e.message}")
                    }
            }

            // Re-read after the OCR writeback: every later writeback must
            // carry the OCR columns, or Room's full-row update erases them.
            val latestMemory = memoryDao.getMemoryById(memory.id).first() ?: freshMemory

            // Local embeddings make semantic retrieval work offline at query time
            generateEmbeddingIfNeeded(latestMemory)

            // For CHAT memories the conversation lives in chatExport; route it into userText
            // so the AI actually sees text content to summarize/tag.
            val textForAi = if (memory.type == "CHAT") memory.chatExport else memory.userText

            // Cloud enrichment is explicit opt-in. A per-item override (null =
            // follow global) wins over the global consent setting.
            // The on-device provider is exempt: it never sends data off the
            // phone, so consent to cloud processing does not apply to it.
            // The provider is resolved once so a mid-run settings flip can
            // never route a no-consent memory to a cloud provider.
            val isOnDeviceProvider = provider is LocalAIProvider
            val globalConsent = settingsRepository.cloudEnrichmentEnabledFlow.first()
            val cloudConsent = latestMemory.allowCloudProcessing ?: globalConsent
            if (!cloudConsent && !isOnDeviceProvider) {
                memoryDao.updateMemory(latestMemory.copy(status = "COMPLETED"))
                Log.d(TAG, "Cloud enrichment disabled; memory ${memory.id} completed with local data")
                notifyCaptureReadyIfCaptured(latestMemory)
                continue
            }

            // EXIF GPS location: the app's internal image copy is
            // re-encoded and loses GPS, so the authoritative read goes to
            // the ORIGINAL source URI recorded on the memory row first,
            // and the private copy is only the fallback.
            val copyLocation = imagesToProcess.firstOrNull()
                ?.let { uri -> runCatching { memoryRepository.readSourceLocationTag(android.net.Uri.parse(uri)) }.getOrNull() }
            val sourceLocation = freshMemory.originalMediaUri
                ?.let { orig -> runCatching { memoryRepository.readSourceLocationTag(android.net.Uri.parse(orig)) }.getOrNull() }
            val resolvedLocation = sourceLocation ?: copyLocation
            if (resolvedLocation != null) {
                diagnostics.log("Recorai.Location", "memory ${memory.id}: enriching with location=$resolvedLocation")
            }

            val result = memoryRepository.processMemoryWithAI(
                memoryId = memory.id,
                imageUris = imagesToProcess,
                audioUri = memory.audioFilePath,
                userText = textForAi,
                bookmarkUrl = memory.bookmarkUrl,
                bookmarkTitle = memory.bookmarkTitle,
                bookmarkDescription = memory.bookmarkDescription,
                bookmarkImageUrl = memory.bookmarkImageUrl,
                resolvedProvider = provider,
                photoLocation = resolvedLocation
            )

            if (result.isSuccess) {
                Log.d(TAG, "Memory ${memory.id} successfully processed")
                val analysis = result.getOrNull()
                if (analysis?.actions?.isNotEmpty() == true) {
                    // Trigger notifications for each action
                    analysis.actions.forEach { action ->
                        actionNotificationHandler.notifyAction(action, memory.id)
                    }
                }
                notifyCaptureReadyIfCaptured(freshMemory)
            } else {
                val e = result.exceptionOrNull()
                Log.e(TAG, "Failed to process memory ${memory.id}", e)

                // The in-memory `memory` row predates this run's OCR and
                // embedding writes; re-read the latest row so a failure
                // writeback cannot revert them (Room updates replace the
                // whole row).
                val latest = memoryDao.getMemoryById(memory.id).first() ?: memory
                diagnostics.log("Recorai.Worker", "Enrichment failed for memory ${memory.id}: ${e?.javaClass?.simpleName}: ${e?.message}")
                if (isNetworkError(e)) {
                    Log.w(TAG, "Network error encountered. Retrying work.")
                    // Revert status to PENDING so it's picked up on retry
                    memoryDao.updateMemory(latest.copy(status = "PENDING"))
                    return Result.retry()
                } else {
                    memoryDao.updateMemory(latest.copy(status = "FAILED"))
                }
            }
        }

        // The burst is done. Loaded models are hundreds of MB of resident
        // memory; on 6 GB phones keeping them alive makes Recora the first
        // target of the low memory killer and drags the whole device.
        runCatching { provider.releaseMemory() }

        return Result.success()
    }

    private suspend fun notifyCaptureReadyIfCaptured(memory: com.recora.app.data.local.entity.MemoryEntity) {
        // Only memories the capture observer created get the tag prompt; manual
        // saves already went through the tagging screen.
        if (!memory.isAutoCapture) return
        actionNotificationHandler.notifyCaptureReady(memory.id, memory.sourceName)
    }

    private suspend fun generateEmbeddingIfNeeded(memory: com.recora.app.data.local.entity.MemoryEntity) {
        if (memory.embedding != null) return
        val modelPath = settingsRepository.embeddingModelPathFlow.first() ?: return
        if (!textEmbedder.isModelAvailable(modelPath)) return

        val searchableText = listOfNotNull(memory.ocrText, memory.userText, memory.aiSummary)
            .joinToString(" ")
            .ifBlank { return }

        val embedding = textEmbedder.embed(searchableText, modelPath).getOrNull() ?: return
        memoryDao.updateMemory(
            memory.copy(
                embedding = gson.toJson(embedding),
                embeddingModelVersion = com.recora.app.ai.MediaPipeTextEmbedder.PROCESSOR_VERSION
            )
        )
    }

    private fun isNetworkError(t: Throwable?): Boolean {
        var cause = t
        while (cause != null) {
            if (cause is java.io.IOException || cause is java.net.UnknownHostException) {
                return true
            }
            cause = cause.cause
        }
        return false
    }

    private fun createForegroundInfo(): ForegroundInfo {
        val id = "memory_processing_channel"
        val title = applicationContext.getString(R.string.notif_processing_title)
        val cancel = applicationContext.getString(R.string.notif_processing_cancel)

        // Create a Notification channel if necessary
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = applicationContext.getString(R.string.notif_channel_processing_name)
            val description = applicationContext.getString(R.string.notif_channel_processing_desc)
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(id, name, importance)
            channel.description = description

            val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(applicationContext, id)
            .setContentTitle(title)
            .setTicker(title)
            .setContentText(applicationContext.getString(R.string.notif_processing_text))
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(1001, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(1001, notification)
        }
    }

    private fun sendActionNotification(memoryId: Int, actions: List<com.recora.app.data.remote.dto.ActionDto>) {
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "ai_actions_channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                applicationContext.getString(R.string.notif_channel_actions_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = applicationContext.getString(R.string.notif_channel_actions_desc)
            }
            notificationManager.createNotificationChannel(channel)
        }

        actions.forEachIndexed { index, action ->
            val intent = com.recora.app.utils.ActionHandler.getActionIntent(applicationContext, action)
            val pendingIntent = if (intent != null) {
                android.app.PendingIntent.getActivity(
                    applicationContext,
                    memoryId * 100 + index, // Unique request code
                    intent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
            } else null

            val builder = NotificationCompat.Builder(applicationContext, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(applicationContext.getString(R.string.notif_action_detected, action.type))
                .setContentText(action.description)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)

            if (pendingIntent != null) {
                val actionLabel = if (action.type == "EVENT") {
                    applicationContext.getString(R.string.notif_action_add_to_calendar)
                } else {
                    applicationContext.getString(R.string.notif_action_save_action)
                }
                builder.addAction(R.drawable.ic_launcher_foreground, actionLabel, pendingIntent)
                builder.setContentIntent(pendingIntent) // Also make the notification body clickable
            }

            notificationManager.notify(memoryId * 100 + index, builder.build())
        }
    }
}
