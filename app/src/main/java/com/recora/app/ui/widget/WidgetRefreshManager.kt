package com.recora.app.ui.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object WidgetRefreshManager {
    fun refreshWidget(context: Context) {
        val workRequest = androidx.work.OneTimeWorkRequestBuilder<com.recora.app.worker.WidgetUpdateWorker>()
            .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        androidx.work.WorkManager.getInstance(context).enqueue(workRequest)
    }
}
