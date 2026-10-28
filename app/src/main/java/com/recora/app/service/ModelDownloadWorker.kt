package com.recora.app.service

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.recora.app.ai.ondevice.OnDeviceModelManager
import com.recora.app.ai.ondevice.OnDeviceModelRegistry
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

private const val TAG = "ModelDownloadWorker"

/**
 * Downloads an on-device model in the background. The download survives the
 * app being closed; an interrupted attempt continues from the bytes already
 * on disk the next time the worker runs.
 */
@HiltWorker
class ModelDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val modelManager: OnDeviceModelManager
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        const val KEY_MODEL_ID = "model_id"
        const val WORK_NAME = "on-device-model-download"
    }

    override suspend fun doWork(): Result {
        val modelId = inputData.getString(KEY_MODEL_ID) ?: return Result.failure()
        val model = OnDeviceModelRegistry.byId(modelId) ?: return Result.failure()
        if (!modelManager.isSupported(model)) {
            Log.w(TAG, "Device cannot run ${model.id}; download skipped")
            return Result.failure()
        }
        return modelManager.download(model).fold(
            onSuccess = { Result.success() },
            onFailure = { error ->
                Log.e(TAG, "Model download failed for ${model.id}: ${error.message}")
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            }
        )
    }
}
