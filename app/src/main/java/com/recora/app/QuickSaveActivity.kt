package com.recora.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.recora.app.data.repository.MemoryRepository
import com.recora.app.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class QuickSaveActivity : ComponentActivity() {

    @Inject
    lateinit var memoryRepository: MemoryRepository

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Check if share handling is enabled
        lifecycleScope.launch {
            val enabled = settingsRepository.showInShareSheetFlow.first()
            if (!enabled && intent?.action == Intent.ACTION_SEND) {
                finish()
                return@launch
            }

            if (intent?.action == Intent.ACTION_SEND) {
                handleQuickSave()
            } else {
                finish()
            }
        }
    }

    private fun handleQuickSave() {
        lifecycleScope.launch {
            try {
                val imageUri = if (intent.type?.startsWith("image/") == true) {
                    com.recora.app.utils.InputGuard.sanitizeSharedImageUri(
                        androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
                        "$packageName.provider"
                    )?.toString()
                } else null

                val text = com.recora.app.utils.InputGuard.sanitizeSharedText(intent.getStringExtra(Intent.EXTRA_TEXT))

                // Extract URL from text if present
                val urlRegex = "(https?://\\S+)".toRegex()
                val urlMatch = text?.let { urlRegex.find(it) }

                val bookmarkUrl: String?
                val userText: String?

                if (urlMatch != null) {
                    // URL found - extract it and get remaining text
                    bookmarkUrl = com.recora.app.utils.InputGuard.sanitizeUrl(urlMatch.value)
                    val remainingText = bookmarkUrl?.let { text?.replace(it, "") }?.trim()
                    userText = remainingText?.takeIf { it.isNotBlank() }
                } else {
                    // No URL - treat as regular text
                    bookmarkUrl = null
                    userText = text
                }

                // Save to database
                memoryRepository.savePendingMemory(
                    imageUris = listOfNotNull(imageUri),
                    audioUri = null,
                    userText = userText,
                    bookmarkUrl = bookmarkUrl
                )

                runOnUiThread {
                    Toast.makeText(this@QuickSaveActivity, getString(R.string.quicksave_saved), Toast.LENGTH_SHORT).show()
                    finish()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this@QuickSaveActivity, getString(R.string.quicksave_failed), Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }
}
