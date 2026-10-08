package com.recora.app.data.remote.ai

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.recora.app.data.local.database.AppDatabase
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.data.remote.ChatTools
import com.recora.app.data.repository.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live round-trip of the chat path: GeminiProvider.sendMessage with the
 * AutomaticFunctionCalling tools enabled, against the real API. The API key
 * is passed via instrumentation argument and never stored in the repo.
 *
 * Run: ./gradlew :app:connectedDebugAndroidTest
 *      -Pandroid.testInstrumentationRunnerArguments.geminiKey=<key>
 */
@RunWith(AndroidJUnit4::class)
class GeminiChatRoundTripTest {

    @Test
    fun chatWithToolsReturnsAnswer() = runBlocking {
        val key = InstrumentationRegistry.getArguments().getString("geminiKey")
            .takeIf { !it.isNullOrBlank() }
            ?: return@runBlocking // no key supplied: skip, do not fail

        val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            ChatTools.memoryDao = database.memoryDao()
            ChatTools.collectionDao = database.collectionDao()
            ChatTools.taskDao = database.taskDao()
            ChatTools.settingsRepository = SettingsRepository(context)
            ChatTools.searchClient = com.google.genai.Client.builder().apiKey(key).build()

            database.memoryDao().insertMemory(
                MemoryEntity(
                    userText = "Bought an RTX 4060 graphics card for 1299 dollars",
                    imageUri = null,
                    audioFilePath = null,
                    aiTitle = "GPU purchase",
                    aiSummary = "Receipt for a graphics card purchase",
                    aiTags = listOf("receipt", "hardware"),
                    aiImageAnalysis = null,
                    aiAudioTranscription = null,
                    aiActions = null,
                    creationTimestamp = System.currentTimeMillis() - 60_000L,
                    status = "COMPLETED"
                )
            )

            val provider = GeminiProvider(context, Gson(), SettingsRepository(context))
            provider.initialize(key)

            val result = provider.sendMessage(
                conversationHistory = "",
                message = "How much did the GPU in my memories cost?",
                systemPrompt = "You are Recora, a personal memory assistant. Use the queryDatabase tool to answer questions about saved memories.",
                toolExecutor = ChatToolsExecutor()
            )

            assertTrue("Chat round-trip failed: ${result.exceptionOrNull()}", result.isSuccess)
            val text = result.getOrNull().orEmpty()
            assertTrue("Expected the price in the answer, got: $text", text.contains("1299"))
        } finally {
            database.close()
        }
    }
}
