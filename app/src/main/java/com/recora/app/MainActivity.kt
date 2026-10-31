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
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.lifecycleScope
import com.recora.app.data.repository.MemoryRepository
import com.recora.app.data.repository.SettingsRepository
import com.recora.app.importer.PendingImportStore
import com.recora.app.navigation.AppNavigation
import com.recora.app.ui.theme.RecoraTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var memoryRepository: MemoryRepository

    @Inject
    lateinit var pendingImportStore: PendingImportStore

    // Number of staged images from a multi-image share, ready for the composer.
    private var sharedPendingImages by mutableIntStateOf(0)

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

        // Several shared images are staged like images picked inside the app,
        // so the composer can offer the same organization choice.
        if (!sharedData?.imageUris.isNullOrEmpty()) {
            lifecycleScope.launch {
                val staged = memoryRepository.stageImageUris(
                    sharedData.imageUris.map { Uri.parse(it) }
                )
                if (staged.uris.isNotEmpty()) {
                    pendingImportStore.put(staged.uris)
                    sharedPendingImages = staged.uris.size
                }
            }
        }

        setContent {
            val isOnboardingCompleted by settingsRepository.isOnboardingCompletedFlow.collectAsState(initial = true)
            val dynamicTheming by settingsRepository.dynamicThemingEnabledFlow.collectAsState(initial = false)
            val appThemeMode by settingsRepository.appThemeModeFlow.collectAsState(initial = "SYSTEM")
            val amoledMode by settingsRepository.amoledModeEnabledFlow.collectAsState(initial = false)
            val selectedColor by settingsRepository.selectedColorFlow.collectAsState(initial = -1)
            
            val showInShareSheet by settingsRepository.showInShareSheetFlow.collectAsState(initial = true)

            // Handle share sheet permission check
            if ((intent?.action == Intent.ACTION_SEND || intent?.action == Intent.ACTION_SEND_MULTIPLE) && !showInShareSheet) {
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
                    sharedPendingImages = sharedPendingImages,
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
        if (intent?.action != Intent.ACTION_SEND && intent?.action != Intent.ACTION_SEND_MULTIPLE) return null

        val result = when (intent.action) {
            Intent.ACTION_SEND -> {
                when (intent.type) {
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
            }
            // Several shared images go through the same staging and import
            // pipeline as images picked in the app.
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                    ?.mapNotNull {
                        com.recora.app.utils.InputGuard.sanitizeSharedImageUri(it, "$packageName.provider")
                    }
                    ?.map { it.toString() }
                    .orEmpty()
                if (uris.isEmpty()) null else SharedData(imageUris = uris)
            }
            else -> null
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
        val imageUris: List<String> = emptyList(),
        val text: String? = null
    )
}
