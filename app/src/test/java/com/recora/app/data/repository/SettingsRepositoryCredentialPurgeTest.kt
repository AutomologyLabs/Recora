package com.recora.app.data.repository

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Recora is local-only: the API keys of the retired cloud providers must
 * disappear from the device, not just stop being read.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class SettingsRepositoryCredentialPurgeTest {

    @Test
    fun legacyCloudCredentialsAreDeletedOnStart() = runBlocking {
        val context = RuntimeEnvironment.getApplication()

        // What an install from before the local-only switch left behind.
        context.dataStore.edit { settings ->
            settings[stringPreferencesKey("api_key")] = "legacy-plaintext-key"
        }
        context.getSharedPreferences("secure_settings", Context.MODE_PRIVATE)
            .edit()
            .putString("api_key_secure", "legacy-encrypted-key")
            .putString("groq_api_key_secure", "legacy-groq-key")
            .commit()

        val repository = SettingsRepository(context)
        // The application purges this at startup on its background scope;
        // run it here so the assertions do not race that job.
        repository.purgeLegacyApiCredentials()

        assertNull(
            "the plaintext API key survived",
            context.dataStore.data.first()[stringPreferencesKey("api_key")]
        )
        val securePrefs = context.getSharedPreferences("secure_settings", Context.MODE_PRIVATE)
        assertNull("the encrypted API key survived", securePrefs.getString("api_key_secure", null))
        assertNull("the Groq API key survived", securePrefs.getString("groq_api_key_secure", null))
    }
}
