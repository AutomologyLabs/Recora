package com.recora.app.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.recora.app.MainActivity
import com.recora.app.R
import com.recora.app.data.remote.dto.ActionDto
import com.recora.app.data.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ActionNotificationHandler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) {
    companion object {
        private const val CHANNEL_ID = "action_notifications"
    }

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_action_alerts_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_action_alerts_desc)
            }

            val notificationManager = context.getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    suspend fun notifyAction(action: ActionDto, memoryId: Int) {
        // Check if notifications are enabled
        val notificationsEnabled = settingsRepository.notificationsEnabledFlow.first()
        if (!notificationsEnabled) return

        // Check filter
        val filter = settingsRepository.notificationFilterFlow.first()
        val shouldNotify = when (filter) {
            "ALL" -> true
            "EVENTS" -> action.type == "EVENT"
            "TODOS" -> action.type == "TODO"
            else -> false
        }

        if (!shouldNotify) return

        // Build notification
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("memoryId", memoryId)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            memoryId,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getActionTitle(action.type))
            .setContentText(action.description)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                // Permission not granted, skip notification
                return
            }
        }

        NotificationManagerCompat.from(context).notify(memoryId, notification)
    }

    private fun getActionTitle(type: String): String {
        return when (type) {
            "EVENT" -> context.getString(R.string.notif_title_event)
            "TODO" -> context.getString(R.string.notif_title_todo)
            "REMINDER" -> context.getString(R.string.notif_title_reminder)
            else -> context.getString(R.string.notif_title_action)
        }
    }

    // Posted after a captured item is indexed so the user can add tags
    // without opening the app first.
    suspend fun notifyCaptureReady(memoryId: Int, sourceName: String?) {
        val notificationsEnabled = settingsRepository.notificationsEnabledFlow.first()
        if (!notificationsEnabled) return

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("recora://post-capture-edit/$memoryId")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        // Negative request codes keep capture notifications from colliding with
        // action notifications that use the positive memoryId space.
        val pendingIntent = PendingIntent.getActivity(
            context,
            -(10_000 + memoryId),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notif_capture_ready_title))
            .setContentText(
                sourceName?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.notif_capture_ready_body)
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(context).notify(-(10_000 + memoryId), notification)
    }
}
