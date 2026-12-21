package com.recora.app.ui.media

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.recora.app.ai.dto.ActionDto
import com.recora.app.data.local.entity.MemoryEntity
import com.recora.app.ui.components.ContributionGraph
import com.recora.app.ui.components.MemoryCard
import com.recora.app.ui.components.sheets.AddTaskSheet
import com.recora.app.ui.components.sheets.QuickTextSheet
import com.recora.app.ui.theme.RecoraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class UiMediaRenderTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun capture(name: String) {
        val bitmap = composeRule.onRoot().captureToImage().asAndroidBitmap()
        val out = File("/tmp/opencode/shots/$name.png")
        out.parentFile.mkdirs()
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun memory(
        id: Int,
        title: String,
        text: String?,
        tags: List<String>,
        daysAgo: Int,
        kind: String = "NOTE"
    ): MemoryEntity {
        val created = LocalDate.now().minusDays(daysAgo.toLong())
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return MemoryEntity(
            id = id,
            userText = if (kind == "NOTE") text else null,
            imageUri = null,
            audioFilePath = if (kind == "AUDIO") "memo.m4a" else null,
            bookmarkUrl = if (kind == "URL") text else null,
            bookmarkTitle = if (kind == "URL") title else null,
            aiTitle = title,
            aiSummary = null,
            aiTags = tags,
            aiActions = listOf<ActionDto>(),
            aiImageAnalysis = null,
            aiAudioTranscription = null,
            ocrText = text,
            creationTimestamp = created,
            status = "COMPLETED"
        )
    }

    @Test
    fun renderGallery() {
        val memories = listOf(
            memory(1, "Guest Wi-Fi password", "Router admin page, guest network: CedarLake47", listOf("wifi", "screenshot"), 0, "SCREENSHOT"),
            memory(2, "One-pan tomato pasta", "https://recipes.example.com/one-pan-tomato-pasta", listOf("recipe", "dinner"), 1, "URL"),
            memory(3, "Flight booking confirmation", "Booking reference Q7M4PK, December 22, seat 14A", listOf("travel", "ticket"), 2),
            memory(4, "Grocery receipt", "Milk, rice, apples, bread — total $48.31", listOf("receipt"), 3, "SCREENSHOT"),
            memory(5, "Grandma's bread recipe", "Audio note: mix flour, warm water, yeast; bake thirty minutes", listOf("recipe", "audio"), 5, "AUDIO"),
            memory(6, "Dentist appointment", "Tuesday at 3 PM, bring the insurance card", listOf("reminder"), 6)
        )
        composeRule.setContent {
            RecoraTheme {
                GalleryGrid(memories)
            }
        }
        composeRule.waitForIdle()
        capture("gallery")
    }

    @Test
    fun renderQuickTextCapture() {
        composeRule.setContent {
            RecoraTheme {
                QuickTextSheet(onDismiss = {}, onSaveText = {})
            }
        }
        composeRule.waitForIdle()
        capture("capture-text")
    }

    @Test
    fun renderAddTask() {
        composeRule.setContent {
            RecoraTheme {
                AddTaskSheet(taskToEdit = null, onDismiss = {}, onSave = { _, _, _, _, _, _, _ -> })
            }
        }
        composeRule.waitForIdle()
        capture("add-task")
    }

    @Test
    fun renderActivityGraph() {
        val today = LocalDate.now()
        val data = buildMap {
            (0 until 120).forEach { offset ->
                val day = today.minusDays(offset.toLong())
                val value = ((offset * 31 + 7) % 11) / 4
                if (value > 0) put(day, value)
            }
        }
        composeRule.setContent {
            RecoraTheme {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Text("Activity", style = MaterialTheme.typography.titleLarge)
                    ContributionGraph(data = data)
                }
            }
        }
        composeRule.waitForIdle()
        capture("activity")
    }
}

@Composable
private fun GalleryGrid(memories: List<MemoryEntity>) {
    Column(Modifier.fillMaxSize()) {
        Text(
            "Recora",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(memories, key = { it.id }) { memory ->
                MemoryCard(memory = memory, isSelected = false, onClick = {}, onLongClick = {})
            }
        }
    }
}
