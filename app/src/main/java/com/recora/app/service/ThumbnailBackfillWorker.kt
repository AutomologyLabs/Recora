package com.recora.app.service

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.recora.app.data.local.dao.MemoryDao
import com.recora.app.data.repository.MemoryRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

private const val TAG = "ThumbnailBackfill"

/**
 * Makes the gallery previews for the memories that were saved before the
 * thumbnails existed.
 *
 * The work runs in the background: the app never waits for it, and a memory
 * that already has a preview is left alone.
 */
@HiltWorker
class ThumbnailBackfillWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val memoryDao: MemoryDao,
    private val memoryRepository: MemoryRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val pending = memoryDao.getMemoriesWithoutThumbnail()
        if (pending.isEmpty()) return Result.success()

        var created = 0
        pending.forEach { reference ->
            // One memory that cannot be read must not stop the whole
            // library: the next one is still worth a preview.
            runCatching {
                val memory = memoryDao.getMemoryById(reference.id).first() ?: return@runCatching
                val before = memory.thumbnailUri
                val updated = memoryRepository.ensureThumbnail(memory)
                if (updated.thumbnailUri != null && updated.thumbnailUri != before) created++
            }.onFailure {
                Log.w(TAG, "Preview skipped for memory ${reference.id}: ${it.message}")
            }
        }
        Log.d(TAG, "Created $created gallery previews")
        return Result.success()
    }
}
