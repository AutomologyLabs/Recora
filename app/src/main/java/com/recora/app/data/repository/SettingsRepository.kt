package com.recora.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "SettingsRepository"

/** Internal so the credential-purge test can seed the legacy entries. */
internal val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {

    companion object {
        /** How many recent search queries are kept on the device. */
        const val MAX_RECENT_SEARCH_QUERIES = 5

        /** The Keystore alias the retired encrypted preferences used. */
        private const val LEGACY_MASTER_KEY_ALIAS =
            "__androidx_security_crypto_encrypted_prefs_key__"
    }

    private object PreferencesKeys {
        val AUTO_INDEX_SCREENSHOTS = booleanPreferencesKey("auto_index_screenshots")
        val AUTO_INDEX_PHOTOS = booleanPreferencesKey("auto_index_photos")
        val EMBEDDING_MODEL_PATH = stringPreferencesKey("embedding_model_path")
        val BACKGROUND_PROCESSING_PAUSED = booleanPreferencesKey("background_processing_paused")
        val CAPTURE_BASELINE_SECONDS = longPreferencesKey("capture_baseline_seconds")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIFICATION_FILTER = stringPreferencesKey("notification_filter") // "ALL", "EVENTS", "TODOS"
        val SHOW_IN_SHARE_SHEET = booleanPreferencesKey("show_in_share_sheet")
        val IS_ONBOARDING_COMPLETED = booleanPreferencesKey("is_onboarding_completed")
        val DYNAMIC_THEMING_ENABLED = booleanPreferencesKey("dynamic_theming_enabled")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode") // "LIGHT", "DARK", "SYSTEM"
        val AMOLED_MODE_ENABLED = booleanPreferencesKey("amoled_mode_enabled")
        val SELECTED_COLOR = intPreferencesKey("selected_color")
        val SHOW_HIGHLIGHTS = booleanPreferencesKey("show_highlights")
        val USER_SYSTEM_PROMPT = stringPreferencesKey("user_system_prompt")

        // Edge Gesture
        val EDGE_GESTURE_ENABLED = booleanPreferencesKey("edge_gesture_enabled")
        val EDGE_GESTURE_SIDE = stringPreferencesKey("edge_gesture_side") // "LEFT", "RIGHT"
        val EDGE_GESTURE_ACTION_SWIPE_UP = stringPreferencesKey("edge_gesture_action_swipe_up")
        val EDGE_GESTURE_ACTION_SWIPE_DOWN = stringPreferencesKey("edge_gesture_action_swipe_down")
        val EDGE_GESTURE_ACTION_DOUBLE_TAP = stringPreferencesKey("edge_gesture_action_double_tap")

        // Edge Gesture Appearance
        val EDGE_GESTURE_POSITION_Y = intPreferencesKey("edge_gesture_position_y") // 0-100 percentage
        val EDGE_GESTURE_HEIGHT_PERCENT = intPreferencesKey("edge_gesture_height_percent") // 10-100
        val EDGE_GESTURE_WIDTH = intPreferencesKey("edge_gesture_width") // dp
        val EDGE_GESTURE_DUAL_HANDLES = booleanPreferencesKey("edge_gesture_dual_handles")
        val EDGE_GESTURE_VISIBLE = booleanPreferencesKey("edge_gesture_visible")

        // Behavior
        val AUDIO_AUTO_START = booleanPreferencesKey("audio_auto_start")
        val POST_CAPTURE_BEHAVIOR = stringPreferencesKey("post_capture_behavior") // "BACKGROUND", "FOREGROUND"
        val AUTO_REMINDERS_ENABLED = booleanPreferencesKey("auto_reminders_enabled")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")

        // AI
        val EXTERNAL_TASK_MANAGER = stringPreferencesKey("external_task_manager") // "NONE", "TICKTICK", "GOOGLE_TASKS", "TODOIST", "SHARE"
        val LOCAL_MODEL_PATH = stringPreferencesKey("local_model_path")

        // Search
        val RECENT_SEARCH_QUERIES = stringPreferencesKey("recent_search_queries")

        // Version Tracking
        val LAST_SEEN_VERSION = stringPreferencesKey("last_seen_version")
        val LATEST_AVAILABLE_VERSION = stringPreferencesKey("latest_available_version")
        val LATEST_CHANGE_LOG = stringPreferencesKey("latest_change_log")
        val HAS_SHOWN_UPDATE_LOG = booleanPreferencesKey("has_shown_update_log")

        // Deletion Sync
        val SYNC_DELETION_ENABLED = booleanPreferencesKey("sync_deletion_enabled")
    }

    /**
     * Removes the API-key leftovers of the retired cloud providers: the
     * plaintext key in the settings store, the encrypted preferences file
     * that held the provider keys, and the Keystore master key that
     * encrypted it.
     *
     * Each step is guarded on its own, so one failing step cannot skip the
     * others. The application runs this on its background scope at startup.
     */
    internal suspend fun purgeLegacyApiCredentials() {
        runCatching {
            context.dataStore.edit { settings ->
                settings.remove(stringPreferencesKey("api_key"))
            }
        }.onFailure { android.util.Log.w(TAG, "Could not purge the plaintext API key", it) }

        runCatching {
            context.deleteSharedPreferences("secure_settings")
        }.onFailure { android.util.Log.w(TAG, "Could not delete the encrypted preferences", it) }

        runCatching {
            deleteLegacyMasterKey()
        }.onFailure { android.util.Log.w(TAG, "Could not delete the legacy master key", it) }
    }

    /**
     * The Keystore alias `EncryptedSharedPreferences` created for the API
     * keys. Nothing uses it any more, so it goes with the keys.
     */
    private fun deleteLegacyMasterKey() {
        val keyStore = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(LEGACY_MASTER_KEY_ALIAS)) {
            keyStore.deleteEntry(LEGACY_MASTER_KEY_ALIAS)
        }
    }

    val autoIndexScreenshotsFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.AUTO_INDEX_SCREENSHOTS] ?: true
        }

    suspend fun setAutoIndexScreenshots(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.AUTO_INDEX_SCREENSHOTS] = enabled
        }
    }

    val autoIndexPhotosFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.AUTO_INDEX_PHOTOS] ?: true
        }

    suspend fun setAutoIndexPhotos(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.AUTO_INDEX_PHOTOS] = enabled
        }
    }

    val embeddingModelPathFlow: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EMBEDDING_MODEL_PATH]
        }

    suspend fun setEmbeddingModelPath(path: String?) {
        context.dataStore.edit { settings ->
            if (path == null) {
                settings.remove(PreferencesKeys.EMBEDDING_MODEL_PATH)
            } else {
                settings[PreferencesKeys.EMBEDDING_MODEL_PATH] = path
            }
        }
    }

    val backgroundProcessingPausedFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.BACKGROUND_PROCESSING_PAUSED] ?: false
        }

    suspend fun setBackgroundProcessingPaused(paused: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.BACKGROUND_PROCESSING_PAUSED] = paused
        }
    }

    // Wall-clock seconds (MediaStore DATE_ADDED units) from which capture
    // indexing starts. Media added before this is treated as history and is
    // never backfilled into the gallery in bulk.
    val captureBaselineSecondsFlow: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.CAPTURE_BASELINE_SECONDS] ?: 0L
        }

    suspend fun setCaptureBaselineSeconds(seconds: Long) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.CAPTURE_BASELINE_SECONDS] = seconds
        }
    }

    // Notification Preferences
    val notificationsEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.NOTIFICATIONS_ENABLED] ?: true
        }

    val notificationFilterFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.NOTIFICATION_FILTER] ?: "ALL"
        }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setNotificationFilter(filter: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.NOTIFICATION_FILTER] = filter
        }
    }

    // Share Sheet Preferences
    val showInShareSheetFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.SHOW_IN_SHARE_SHEET] ?: true
        }

    suspend fun setShowInShareSheet(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.SHOW_IN_SHARE_SHEET] = enabled
        }
    }

    // Onboarding
    val isOnboardingCompletedFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.IS_ONBOARDING_COMPLETED] ?: false
        }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.IS_ONBOARDING_COMPLETED] = completed
        }
    }

    // Highlights
    val showHighlightsFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.SHOW_HIGHLIGHTS] ?: true
        }

    suspend fun setShowHighlights(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.SHOW_HIGHLIGHTS] = enabled
        }
    }

    // Theme Preferences
    val dynamicThemingEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.DYNAMIC_THEMING_ENABLED] ?: false
        }

    suspend fun setDynamicThemingEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.DYNAMIC_THEMING_ENABLED] = enabled
        }
        com.recora.app.ui.widget.WidgetRefreshManager.refreshWidget(context)
    }

    val appThemeModeFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.APP_THEME_MODE] ?: "SYSTEM"
        }

    suspend fun setAppThemeMode(mode: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.APP_THEME_MODE] = mode
        }
        com.recora.app.ui.widget.WidgetRefreshManager.refreshWidget(context)
    }

    val amoledModeEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.AMOLED_MODE_ENABLED] ?: false
        }

    suspend fun setAmoledModeEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.AMOLED_MODE_ENABLED] = enabled
        }
        com.recora.app.ui.widget.WidgetRefreshManager.refreshWidget(context)
    }

    val selectedColorFlow: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.SELECTED_COLOR] ?: -1 // -1 indicates no custom color selected (use default)
        }

    suspend fun setSelectedColor(color: Int) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.SELECTED_COLOR] = color
        }
        com.recora.app.ui.widget.WidgetRefreshManager.refreshWidget(context)
    }

    // User System Prompt
    val userSystemPromptFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.USER_SYSTEM_PROMPT] ?: ""
        }

    suspend fun saveUserSystemPrompt(prompt: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.USER_SYSTEM_PROMPT] = prompt
        }
    }

    // Edge Gesture - Flows
    val edgeGestureEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EDGE_GESTURE_ENABLED] ?: false
        }

    val edgeGestureSideFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EDGE_GESTURE_SIDE] ?: "RIGHT"
        }

    val edgeGestureActionSwipeUpFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EDGE_GESTURE_ACTION_SWIPE_UP] ?: "NONE"
        }

    val edgeGestureActionSwipeDownFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EDGE_GESTURE_ACTION_SWIPE_DOWN] ?: "NONE"
        }

    val edgeGestureActionDoubleTapFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EDGE_GESTURE_ACTION_DOUBLE_TAP] ?: "NONE"
        }

    val edgeGesturePositionYFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[PreferencesKeys.EDGE_GESTURE_POSITION_Y] ?: 50 } // Center default

    val edgeGestureHeightPercentFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[PreferencesKeys.EDGE_GESTURE_HEIGHT_PERCENT] ?: 30 }

    val edgeGestureWidthFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> preferences[PreferencesKeys.EDGE_GESTURE_WIDTH] ?: 20 }

    val edgeGestureDualHandlesFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[PreferencesKeys.EDGE_GESTURE_DUAL_HANDLES] ?: false }

    val edgeGestureVisibleFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[PreferencesKeys.EDGE_GESTURE_VISIBLE] ?: true }

    val audioAutoStartFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> preferences[PreferencesKeys.AUDIO_AUTO_START] ?: true }

    val postCaptureBehaviorFlow: Flow<String> = context.dataStore.data
        .map { preferences -> preferences[PreferencesKeys.POST_CAPTURE_BEHAVIOR] ?: "FOREGROUND" }

    // ==================== RECENT SEARCH QUERIES ====================
    // Stored in the app's private DataStore only: never leaves the device and
    // the user can wipe the list at any time.

    val recentSearchQueriesFlow: Flow<List<String>> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.RECENT_SEARCH_QUERIES]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
        }

    suspend fun addRecentSearchQuery(query: String) {
        // Newlines are the storage separator, so they cannot survive a query.
        val trimmed = query.trim().replace("\n", " ")
        if (trimmed.isBlank()) return
        context.dataStore.edit { preferences ->
            val existing = preferences[PreferencesKeys.RECENT_SEARCH_QUERIES]
                ?.split('\n')
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            val updated = (listOf(trimmed) + existing.filterNot { it.equals(trimmed, ignoreCase = true) })
                .take(MAX_RECENT_SEARCH_QUERIES)
            preferences[PreferencesKeys.RECENT_SEARCH_QUERIES] = updated.joinToString("\n")
        }
    }

    suspend fun clearRecentSearchQueries() {
        context.dataStore.edit { preferences ->
            preferences.remove(PreferencesKeys.RECENT_SEARCH_QUERIES)
        }
    }

    // Edge Gesture - Setters
    suspend fun setEdgeGestureEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.EDGE_GESTURE_ENABLED] = enabled
        }
    }

    suspend fun setEdgeGestureSide(side: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.EDGE_GESTURE_SIDE] = side
        }
    }

    suspend fun setEdgeGestureActionSwipeUp(action: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.EDGE_GESTURE_ACTION_SWIPE_UP] = action
        }
    }

    suspend fun setEdgeGestureActionSwipeDown(action: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.EDGE_GESTURE_ACTION_SWIPE_DOWN] = action
        }
    }

    suspend fun setEdgeGestureActionDoubleTap(action: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.EDGE_GESTURE_ACTION_DOUBLE_TAP] = action
        }
    }

    suspend fun setEdgeGesturePositionY(percent: Int) {
        context.dataStore.edit { settings -> settings[PreferencesKeys.EDGE_GESTURE_POSITION_Y] = percent }
    }

    suspend fun setEdgeGestureHeightPercent(percent: Int) {
        context.dataStore.edit { settings -> settings[PreferencesKeys.EDGE_GESTURE_HEIGHT_PERCENT] = percent }
    }

    suspend fun setEdgeGestureWidth(widthDp: Int) {
        context.dataStore.edit { settings -> settings[PreferencesKeys.EDGE_GESTURE_WIDTH] = widthDp }
    }

    suspend fun setEdgeGestureDualHandles(enabled: Boolean) {
        context.dataStore.edit { settings -> settings[PreferencesKeys.EDGE_GESTURE_DUAL_HANDLES] = enabled }
    }

    suspend fun setEdgeGestureVisible(visible: Boolean) {
        context.dataStore.edit { settings -> settings[PreferencesKeys.EDGE_GESTURE_VISIBLE] = visible }
    }

    suspend fun setAudioAutoStart(enabled: Boolean) {
        context.dataStore.edit { settings -> settings[PreferencesKeys.AUDIO_AUTO_START] = enabled }
    }

    suspend fun setPostCaptureBehavior(behavior: String) {
        context.dataStore.edit { settings -> settings[PreferencesKeys.POST_CAPTURE_BEHAVIOR] = behavior }
    }

    val autoRemindersEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.AUTO_REMINDERS_ENABLED] ?: true
        }

    suspend fun setAutoRemindersEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.AUTO_REMINDERS_ENABLED] = enabled
        }
    }

    // Gallery grid density (columns), persisted across sessions
    val gridColumnsFlow: Flow<Int> = context.dataStore.data
        .map { preferences ->
            (preferences[PreferencesKeys.GRID_COLUMNS] ?: 3).coerceIn(2, 5)
        }

    suspend fun setGridColumns(columns: Int) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.GRID_COLUMNS] = columns.coerceIn(2, 5)
        }
    }


    // External Task Manager Integration
    val externalTaskManagerFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.EXTERNAL_TASK_MANAGER] ?: "NONE"
        }

    suspend fun setExternalTaskManager(manager: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.EXTERNAL_TASK_MANAGER] = manager
        }
    }

    // Local LLM
    val localModelPathFlow: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.LOCAL_MODEL_PATH]
        }

    suspend fun setLocalModelPath(path: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.LOCAL_MODEL_PATH] = path
        }
    }

    // Deletion Sync
    val syncDeletionEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.SYNC_DELETION_ENABLED] ?: false
        }

    suspend fun setSyncDeletionEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.SYNC_DELETION_ENABLED] = enabled
        }
    }
}
