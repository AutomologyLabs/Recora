package com.recora.app.data.remote.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.recora.app.data.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AIProviderFactory"

/**
 * Factory to select and provide the correct AI provider based on user settings.
 */
@Singleton
class AIProviderFactory @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: Context,
    private val geminiProvider: GeminiProvider,
    private val groqProvider: GroqProvider,
    private val localAIProvider: LocalAIProvider,
    private val openAICompatibleProvider: OpenAICompatibleProvider,
    private val settingsRepository: SettingsRepository
) {
    
    /**
     * True when the device currently has a usable internet connection.
     */
    private fun isOnline(): Boolean = try {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } catch (e: Exception) {
        false
    }

    /**
     * The cloud provider the AUTO mode prefers: the first one the user has
     * actually configured a key for, in Gemini, Groq, custom order.
     */
    private suspend fun configuredCloudProvider(): AIProvider? {
        if (!settingsRepository.apiKeyFlow.first().isNullOrBlank()) return geminiProvider
        if (!settingsRepository.groqApiKeyFlow.first().isNullOrBlank()) return groqProvider
        if (!settingsRepository.customApiKeyFlow.first().isNullOrBlank()) return openAICompatibleProvider
        return null
    }

    /**
     * Get the currently selected AI provider.
     * Initializes the provider with the stored API key if not already initialized.
     */
    suspend fun getProvider(): AIProvider {
        val providerType = getProviderType()
        val provider = when (providerType) {
            AIProviderType.AUTO -> {
                // Hybrid: the best cloud model when the internet is there,
                // the bundled on-device model when it is not or no cloud
                // key is configured.
                if (isOnline()) configuredCloudProvider() ?: localAIProvider else localAIProvider
            }
            AIProviderType.GROQ -> groqProvider
            AIProviderType.LOCAL -> localAIProvider
            AIProviderType.OPENAI_COMPATIBLE -> openAICompatibleProvider
            else -> geminiProvider
        }
        
        // Initialize if not already
        if (!provider.isEnabled()) {
            val apiKey = getApiKey(providerType)
            // Local provider might not need a key, or uses path as key
            if (!apiKey.isNullOrBlank() || providerType == AIProviderType.LOCAL || providerType == AIProviderType.OPENAI_COMPATIBLE) {
                // OpenAI compatible might rely on internal config fetching, but initialize expects a key.
                // We pass the key if available, or empty string if it relies on repo internal fetch. 
                // Provider implementation handles this.
                provider.initialize(apiKey ?: "")
                Log.i(TAG, "Initialized ${provider.providerName} provider")
            }
        }
        
        return provider
    }
    
    /**
     * Get the currently selected provider type from settings.
     */
    suspend fun getProviderType(): AIProviderType {
        val providerString = settingsRepository.aiProviderFlow.first()
        return when (providerString.uppercase()) {
            "AUTO" -> AIProviderType.AUTO
            "GROQ" -> AIProviderType.GROQ
            "LOCAL" -> AIProviderType.LOCAL
            "OPENAI_COMPATIBLE" -> AIProviderType.OPENAI_COMPATIBLE
            else -> AIProviderType.GEMINI
        }
    }
    
    /**
     * Get the API key for the currently selected provider type.
     */
    suspend fun getApiKey(): String? {
        return getApiKey(getProviderType())
    }

    /**
     * Get the API key for the specified provider type.
     */
    suspend fun getApiKey(providerType: AIProviderType): String? {
        return when (providerType) {
            AIProviderType.AUTO -> when (configuredCloudProvider()) {
                geminiProvider -> settingsRepository.apiKeyFlow.first()
                groqProvider -> settingsRepository.groqApiKeyFlow.first()
                openAICompatibleProvider -> settingsRepository.customApiKeyFlow.first()
                else -> null
            }
            AIProviderType.GROQ -> settingsRepository.groqApiKeyFlow.first()
            AIProviderType.GEMINI -> settingsRepository.apiKeyFlow.first()
            AIProviderType.LOCAL -> settingsRepository.localModelPathFlow.first()
            AIProviderType.OPENAI_COMPATIBLE -> settingsRepository.customApiKeyFlow.first()
        }
    }
    
    /**
     * Get provider synchronously (for use in non-suspend contexts)
     */
    fun getProviderSync(): AIProvider = runBlocking { getProvider() }
    
    /**
     * Check if the current provider is properly configured
     */
    suspend fun isProviderConfigured(): Boolean {
        val type = getProviderType()
        if (type == AIProviderType.AUTO) {
            // Always usable: cloud when configured and online, otherwise
            // the model bundled in the APK.
            return true
        }
        if (type == AIProviderType.LOCAL) return true
        if (type == AIProviderType.OPENAI_COMPATIBLE) {
             val url = settingsRepository.customBaseUrlFlow.first()
             return url.isNotBlank()
        }
        val apiKey = getApiKey()
        return !apiKey.isNullOrBlank()
    }
    
    /**
     * Initialize the current provider with the stored API key
     */
    suspend fun initializeCurrentProvider(): Boolean {
        val providerType = getProviderType()

        if (providerType == AIProviderType.AUTO || providerType == AIProviderType.LOCAL) {
            // The AUTO hybrid and the bundled on-device provider need no key.
            val resolved = getProvider()
            resolved.initialize("")
            Log.i(TAG, "Initialized ${resolved.providerName} provider")
            return true
        }

        val apiKey = getApiKey(providerType)
        
        if (apiKey.isNullOrBlank() && providerType != AIProviderType.OPENAI_COMPATIBLE) {
            Log.w(TAG, "No API key configured for $providerType")
            return false
        }
        
        val provider = when (providerType) {
            AIProviderType.GROQ -> groqProvider
            AIProviderType.GEMINI -> geminiProvider
            AIProviderType.LOCAL -> localAIProvider
            AIProviderType.OPENAI_COMPATIBLE -> openAICompatibleProvider
            AIProviderType.AUTO -> localAIProvider
        }
        
        provider.initialize(apiKey ?: "")
        Log.i(TAG, "Initialized ${provider.providerName} provider")
        return true
    }
    
    /**
     * Disable all providers (e.g., when clearing API keys)
     */
    fun disableAllProviders() {
        geminiProvider.disable()
        groqProvider.disable()
        localAIProvider.disable()
        openAICompatibleProvider.disable()
        Log.i(TAG, "All providers disabled")
    }
}
