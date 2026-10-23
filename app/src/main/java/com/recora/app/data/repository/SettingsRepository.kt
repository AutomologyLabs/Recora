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
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {

    // Keystore access is deferred to the first API-key read/write so app start
    // and preference-only flows do not require AndroidKeyStore.
    private val masterKeyAlias: String by lazy { MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC) }
    private val encryptedPrefs: android.content.SharedPreferences by lazy {
        try {
            EncryptedSharedPreferences.create(
                "secure_settings",
                masterKeyAlias,
                context,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            // The Android Keystore master key never transfers between devices, so after a
            // cloud/device restore the encrypted file cannot be decrypted and create() throws.
            // Fall back to volatile in-memory prefs so the app still launches; the user
            // simply has to re-enter their API key. Never fall back to plaintext storage.
            android.util.Log.e("SettingsRepository", "Encrypted prefs unavailable; using volatile fallback", e)
            InMemorySharedPreferences()
        }
    }

    private object PreferencesKeys {
        val API_KEY_PLAINTEXT = stringPreferencesKey("api_key") // Old key for migration
        val AUTO_INDEX_SCREENSHOTS = booleanPreferencesKey("auto_index_screenshots")
        val AUTO_INDEX_PHOTOS = booleanPreferencesKey("auto_index_photos")
        val EMBEDDING_MODEL_PATH = stringPreferencesKey("embedding_model_path")
        val CLOUD_ENRICHMENT_ENABLED = booleanPreferencesKey("cloud_enrichment_enabled")
        val BACKGROUND_PROCESSING_PAUSED = booleanPreferencesKey("background_processing_paused")
        val CAPTURE_BASELINE_SECONDS = longPreferencesKey("capture_baseline_seconds")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NOTIFICATION_FILTER = stringPreferencesKey("notification_filter") // "ALL", "EVENTS", "TODOS"
        val SHOW_IN_SHARE_SHEET = booleanPreferencesKey("show_in_share_sheet")
        val IS_ONBOARDING_COMPLETED = booleanPreferencesKey("is_onboarding_completed")
        val TASK_SCREEN_ENABLED = booleanPreferencesKey("task_screen_enabled")
        val DYNAMIC_THEMING_ENABLED = booleanPreferencesKey("dynamic_theming_enabled")
        val APP_THEME_MODE = stringPreferencesKey("app_theme_mode") // "LIGHT", "DARK", "SYSTEM"
        val AMOLED_MODE_ENABLED = booleanPreferencesKey("amoled_mode_enabled")
        val SELECTED_COLOR = intPreferencesKey("selected_color")
        val SHOW_HIGHLIGHTS = booleanPreferencesKey("show_highlights")
        val USER_SYSTEM_PROMPT = stringPreferencesKey("user_system_prompt")
        val USER_CONTEXT_SUMMARY = stringPreferencesKey("user_context_summary")
        val USER_CONTEXT_GENERATION_FREQUENCY = stringPreferencesKey("user_context_generation_frequency") // "ALWAYS", "DAILY", "WEEKLY", "MANUAL"
        val LAST_CONTEXT_GENERATION_TIMESTAMP = longPreferencesKey("last_context_generation_timestamp")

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

        // AI Provider
        val AI_PROVIDER = stringPreferencesKey("ai_provider") // "GEMINI", "GROQ"
        val GEMINI_MODEL_ID = stringPreferencesKey("gemini_model_id")
        val GROQ_MODEL_ID = stringPreferencesKey("groq_model_id")
        val MAX_TOOL_CALLS = intPreferencesKey("max_tool_calls")
        val EXTERNAL_TASK_MANAGER = stringPreferencesKey("external_task_manager") // "NONE", "TICKTICK", "GOOGLE_TASKS", "TODOIST", "SHARE"
        val LOCAL_MODEL_PATH = stringPreferencesKey("local_model_path")

        // Version Tracking
        val LAST_SEEN_VERSION = stringPreferencesKey("last_seen_version")
        val LATEST_AVAILABLE_VERSION = stringPreferencesKey("latest_available_version")
        val LATEST_CHANGE_LOG = stringPreferencesKey("latest_change_log")
        val HAS_SHOWN_UPDATE_LOG = booleanPreferencesKey("has_shown_update_log")


        // Custom Provider
        val CUSTOM_BASE_URL = stringPreferencesKey("custom_base_url")
        val CUSTOM_MODEL_NAME = stringPreferencesKey("custom_model_name")

        // Deletion Sync
        val SYNC_DELETION_ENABLED = booleanPreferencesKey("sync_deletion_enabled")
    }

    init {
        // Run blocking is acceptable here as it's a one-time operation during app init
        // and needs to complete before the repository is used.
        runBlocking {
            migrateApiKeyIfNeeded()
        }
    }

    private suspend fun migrateApiKeyIfNeeded() {
        val oldApiKey = context.dataStore.data.map { it[PreferencesKeys.API_KEY_PLAINTEXT] }.first()
        if (!oldApiKey.isNullOrBlank()) {
            saveApiKey(oldApiKey) // Save to new encrypted prefs
            context.dataStore.edit { settings ->
                settings.remove(PreferencesKeys.API_KEY_PLAINTEXT) // Remove old plaintext key
            }
        }
    }

    val apiKeyFlow: Flow<String?> = flow {
        emit(encryptedPrefs.getString("api_key_secure", null))
    }

    suspend fun saveApiKey(apiKey: String) {
        with(encryptedPrefs.edit()) {
            putString("api_key_secure", apiKey)
            apply()
        }
    }

    suspend fun clearApiKey() {
        with(encryptedPrefs.edit()) {
            remove("api_key_secure")
            apply()
        }
    }

    // AI Provider Selection
    val aiProviderFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.AI_PROVIDER] ?: "AUTO"
        }

    suspend fun setAiProvider(provider: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.AI_PROVIDER] = provider
        }
    }

    // Groq API Key (encrypted)
    val groqApiKeyFlow: Flow<String?> = flow {
        emit(encryptedPrefs.getString("groq_api_key_secure", null))
    }

    suspend fun saveGroqApiKey(apiKey: String) {
        with(encryptedPrefs.edit()) {
            putString("groq_api_key_secure", apiKey)
            apply()
        }
    }

    suspend fun clearGroqApiKey() {
        with(encryptedPrefs.edit()) {
            remove("groq_api_key_secure")
            apply()
        }
    }

    // Hidden-view gate: only a salted hash of the PIN is stored, never the
    // PIN itself. The device-lock preference swaps the PIN for whatever the
    // user's screen lock (fingerprint, face, pattern, or device PIN) is.
    val hiddenPinSaltFlow: Flow<String?> = flow {
        emit(encryptedPrefs.getString("hidden_pin_salt", null))
    }

    val hiddenPinHashFlow: Flow<String?> = flow {
        emit(encryptedPrefs.getString("hidden_pin_hash", null))
    }

    val hiddenUseDeviceLockFlow: Flow<Boolean> = flow {
        emit(encryptedPrefs.getBoolean("hidden_use_device_lock", false))
    }

    suspend fun saveHiddenPin(salt: String, pinHash: String) {
        with(encryptedPrefs.edit()) {
            putString("hidden_pin_salt", salt)
            putString("hidden_pin_hash", pinHash)
            apply()
        }
    }

    suspend fun clearHiddenPin() {
        with(encryptedPrefs.edit()) {
            remove("hidden_pin_salt")
            remove("hidden_pin_hash")
            apply()
        }
    }

    suspend fun setHiddenUseDeviceLock(enabled: Boolean) {
        with(encryptedPrefs.edit()) {
            putBoolean("hidden_use_device_lock", enabled)
            apply()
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

    val cloudEnrichmentEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.CLOUD_ENRICHMENT_ENABLED] ?: false
        }

    suspend fun setCloudEnrichmentEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.CLOUD_ENRICHMENT_ENABLED] = enabled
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

    // Task Screen
    val taskScreenEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.TASK_SCREEN_ENABLED] ?: true
        }

    suspend fun setTaskScreenEnabled(enabled: Boolean) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.TASK_SCREEN_ENABLED] = enabled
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

    // User Context Summary
    val userContextSummaryFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.USER_CONTEXT_SUMMARY] ?: ""
        }

    suspend fun saveUserContextSummary(summary: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.USER_CONTEXT_SUMMARY] = summary
            settings[PreferencesKeys.LAST_CONTEXT_GENERATION_TIMESTAMP] = System.currentTimeMillis()
        }
    }

    // User Context Configuration
    val userContextGenerationFrequencyFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.USER_CONTEXT_GENERATION_FREQUENCY] ?: "DAILY"
        }

    suspend fun setUserContextGenerationFrequency(frequency: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.USER_CONTEXT_GENERATION_FREQUENCY] = frequency
        }
    }

    val lastContextGenerationTimestampFlow: Flow<Long> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.LAST_CONTEXT_GENERATION_TIMESTAMP] ?: 0L
        }

    suspend fun setLastContextGenerationTimestamp(timestamp: Long) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.LAST_CONTEXT_GENERATION_TIMESTAMP] = timestamp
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


    // Gemini Model Selection
    val geminiModelIdFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.GEMINI_MODEL_ID] ?: "gemini-3.1-flash-lite"
        }

    suspend fun setGeminiModelId(modelId: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.GEMINI_MODEL_ID] = modelId
        }
    }

    // Groq Model Selection
    val groqModelIdFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.GROQ_MODEL_ID] ?: "meta-llama/llama-4-maverick-17b-128e-instruct"
        }

    suspend fun setGroqModelId(modelId: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.GROQ_MODEL_ID] = modelId
        }
    }

    // Max Tool Calls
    val maxToolCallsFlow: Flow<Int> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.MAX_TOOL_CALLS] ?: 3
        }

    suspend fun setMaxToolCalls(count: Int) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.MAX_TOOL_CALLS] = count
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

    // Custom / OpenAI Compatible Provider
    val customBaseUrlFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.CUSTOM_BASE_URL] ?: "https://api.openai.com/v1/"
        }

    val customModelNameFlow: Flow<String> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.CUSTOM_MODEL_NAME] ?: "gpt-4o"
        }

    val customApiKeyFlow: Flow<String?> = flow {
        emit(encryptedPrefs.getString("custom_api_key_secure", null))
    }

    suspend fun setCustomBaseUrl(url: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.CUSTOM_BASE_URL] = url
        }
    }

    suspend fun setCustomModelName(modelName: String) {
        context.dataStore.edit { settings ->
            settings[PreferencesKeys.CUSTOM_MODEL_NAME] = modelName
        }
    }

    suspend fun saveCustomApiKey(apiKey: String) {
        with(encryptedPrefs.edit()) {
            putString("custom_api_key_secure", apiKey)
            apply()
        }
    }

    suspend fun clearCustomApiKey() {
        with(encryptedPrefs.edit()) {
            remove("custom_api_key_secure")
            apply()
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

/**
 * Volatile, in-memory SharedPreferences implementation used only when
 * EncryptedSharedPreferences cannot be created (e.g. after a device restore
 * where the Keystore master key did not transfer). Data is never persisted to
 * disk, so no plaintext secrets are written. Values vanish on process death,
 * which is the intended degradation: the user re-enters their API key.
 */
private class InMemorySharedPreferences : android.content.SharedPreferences {
    private val map = java.util.concurrent.ConcurrentHashMap<String, Any>()
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<android.content.SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun getAll(): MutableMap<String, *> = HashMap(map)
    override fun getString(key: String?, defValue: String?): String? = (map[key] as? String) ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        (map[key] as? Set<String>)?.toMutableSet() ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Number)?.toInt() ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Number)?.toLong() ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = (map[key] as? Number)?.toFloat() ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = (map[key] as? Boolean) ?: defValue
    override fun contains(key: String?): Boolean = map.containsKey(key)

    private fun notifyChange(key: String) {
        listeners.forEach { it.onSharedPreferenceChanged(this, key) }
    }

    override fun edit(): android.content.SharedPreferences.Editor {
        return InMemoryEditor()
    }

    override fun registerOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {
        if (listener != null) listeners.add(listener)
    }
    override fun unregisterOnSharedPreferenceChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener?) {
        listeners.remove(listener)
    }

    private inner class InMemoryEditor : android.content.SharedPreferences.Editor {
        private val pendingRemovals = mutableSetOf<String>()
        private val pendingValues = mutableMapOf<String, Any>()

        private fun applyPending() {
            pendingRemovals.forEach {
                map.remove(it)
                notifyChange(it)
            }
            pendingValues.forEach { (k, v) ->
                map[k] = v
                notifyChange(k)
            }
        }

        override fun putString(key: String?, value: String?): android.content.SharedPreferences.Editor {
            if (key != null) value?.let { pendingValues[key] = it } ?: pendingRemovals.add(key)
            return this
        }
        override fun putStringSet(key: String?, values: MutableSet<String>?): android.content.SharedPreferences.Editor {
            if (key != null) values?.let { pendingValues[key] = it.toSet() } ?: pendingRemovals.add(key)
            return this
        }
        override fun putInt(key: String?, value: Int): android.content.SharedPreferences.Editor {
            if (key != null) pendingValues[key] = value
            return this
        }
        override fun putLong(key: String?, value: Long): android.content.SharedPreferences.Editor {
            if (key != null) pendingValues[key] = value
            return this
        }
        override fun putFloat(key: String?, value: Float): android.content.SharedPreferences.Editor {
            if (key != null) pendingValues[key] = value
            return this
        }
        override fun putBoolean(key: String?, value: Boolean): android.content.SharedPreferences.Editor {
            if (key != null) pendingValues[key] = value
            return this
        }
        override fun remove(key: String?): android.content.SharedPreferences.Editor {
            if (key != null) { pendingValues.remove(key); pendingRemovals.add(key) }
            return this
        }
        override fun clear(): android.content.SharedPreferences.Editor { pendingRemovals.addAll(this@InMemorySharedPreferences.map.keys); pendingValues.clear(); return this }
        override fun commit(): Boolean { applyPending(); return true }
        override fun apply() { applyPending() }
    }
}
