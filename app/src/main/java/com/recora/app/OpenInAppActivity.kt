package com.recora.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.recora.app.data.repository.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class OpenInAppActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Check if share handling is enabled
        lifecycleScope.launch {
            val enabled = settingsRepository.showInShareSheetFlow.first()
            val isShare = intent?.action == Intent.ACTION_SEND || intent?.action == Intent.ACTION_SEND_MULTIPLE
            if (!enabled && isShare) {
                finish()
                return@launch
            }

            if (isShare) {
                if (intent?.action == Intent.ACTION_SEND_MULTIPLE) {
                    forwardMultipleImages()
                } else {
                    forwardToMainActivity()
                }
            } else {
                finish()
            }
        }
    }

    /**
     * Forwards several shared images to MainActivity, which stages them like
     * images picked inside the app.
     */
    private fun forwardMultipleImages() {
        val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            ?.mapNotNull {
                com.recora.app.utils.InputGuard.sanitizeSharedImageUri(it, "$packageName.provider")
            }
            .orEmpty()

        if (uris.isEmpty()) {
            finish()
            return
        }

        val mainIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND_MULTIPLE
            type = intent.type
            putExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        startActivity(mainIntent)
        finish()
    }

    private fun forwardToMainActivity() {
        val imageUri = if (intent.type?.startsWith("image/") == true) {
            com.recora.app.utils.InputGuard.sanitizeSharedImageUri(
                androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
                "$packageName.provider"
            )
        } else null

        val text = com.recora.app.utils.InputGuard.sanitizeSharedText(intent.getStringExtra(Intent.EXTRA_TEXT))

        // Forward to MainActivity which will handle routing to PostCaptureScreen
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = intent.type
            if (text != null) {
                putExtra(Intent.EXTRA_TEXT, text)
            }
            if (imageUri != null) {
                putExtra(Intent.EXTRA_STREAM, imageUri)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        
        startActivity(mainIntent)
        finish()
    }
}
