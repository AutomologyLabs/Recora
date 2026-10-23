package com.recora.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.navigation.AppNavigation
import com.recora.app.ui.theme.RecoraTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    override fun onResume() {
        super.onResume()
        (application as? RecoraApplication)?.screenshotObserver?.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Extract shared data and shortcuts immediately
        val sharedData = extractSharedData(intent)
        val shortcutAction = intent.getStringExtra("shortcut_action")
        val navigateToRoute = intent.getStringExtra("navigate_to")

        setContent {
            val isOnboardingCompleted by settingsRepository.isOnboardingCompletedFlow.collectAsState(initial = true)
            val dynamicTheming by settingsRepository.dynamicThemingEnabledFlow.collectAsState(initial = false)
            val appThemeMode by settingsRepository.appThemeModeFlow.collectAsState(initial = "SYSTEM")
            val amoledMode by settingsRepository.amoledModeEnabledFlow.collectAsState(initial = false)
            val selectedColor by settingsRepository.selectedColorFlow.collectAsState(initial = -1)
            
            val showInShareSheet by settingsRepository.showInShareSheetFlow.collectAsState(initial = true)

            // Handle share sheet permission check
            if (intent?.action == Intent.ACTION_SEND && !showInShareSheet) {
                finish()
                return@setContent
            }

            RecoraTheme(
                dynamicColor = dynamicTheming,
                appThemeMode = appThemeMode,
                amoledMode = amoledMode,
                customColor = selectedColor
            ) {
                AppNavigation(
                    isOnboardingCompleted = isOnboardingCompleted,
                    sharedImageUri = sharedData?.imageUri,
                    sharedText = sharedData?.text,
                    shortcutAction = shortcutAction,
                    navigateToRoute = navigateToRoute
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Recreate to handle the new intent
        recreate()
    }

    private fun extractSharedData(intent: Intent?): SharedData? {
        if (intent?.action != Intent.ACTION_SEND) return null

        val result = when (intent.type) {
            "text/plain" -> {
                val text = com.recora.app.utils.InputGuard.sanitizeSharedText(intent.getStringExtra(Intent.EXTRA_TEXT))
                    ?: com.recora.app.utils.InputGuard.sanitizeSharedText(intent.getStringExtra("shared_text"))
                SharedData(text = text)
            }
            else -> {
                if (intent.type?.startsWith("image/") == true) {
                    val imageUri = com.recora.app.utils.InputGuard.sanitizeSharedImageUri(
                        androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
                        "$packageName.provider"
                    )
                    SharedData(imageUri = imageUri?.toString())
                } else null
            }
        }
        
        // Clear the intent action to prevent reprocessing on activity recreation
        if (result != null) {
            intent.action = null
            intent.removeExtra(Intent.EXTRA_TEXT)
            intent.removeExtra(Intent.EXTRA_STREAM)
        }
        
        return result
    }

    data class SharedData(
        val imageUri: String? = null,
        val text: String? = null
    )
}
