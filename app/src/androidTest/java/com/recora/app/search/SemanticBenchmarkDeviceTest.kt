package com.recora.app.search

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import com.recora.app.ai.MediaPipeTextEmbedder
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class SemanticBenchmarkDeviceTest {
    @Test
    fun measuresSemanticAndHybridAgainstLexicalBaseline() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val corpus = loadCorpus(context)
        val scenarios = loadScenarios(context)
        val embedder = loadEmbedder(context)
        val wrapper = MediaPipeTextEmbedder(context)

        try {
            val embeddedItems = corpus.map { item ->
                val embedding = embedder.embed(item.body ?: item.title ?: item.id)
                EmbeddedContent(item.id, embedding.embeddingResult().embeddings().first().floatEmbedding())
            }

            val lexical = evaluate(scenarios) { query -> LexicalSearchEngine.search(query, corpus).map { it.id } }
            val semantic = evaluate(scenarios) { query ->
                val vector = wrapper.embed(query, modelPath(context)).getOrThrow()
                SemanticSearchEngine.search(vector, embeddedItems).map { it.id }
            }
            val hybrid = evaluate(scenarios) { query ->
                val vector = wrapper.embed(query, modelPath(context)).getOrThrow()
                HybridSearchEngine.search(query, vector, corpus, embeddedItems).map { it.id }
            }

            logMetrics("lexical", scenarios, lexical)
            logMetrics("semantic", scenarios, semantic)
            logMetrics("hybrid", scenarios, hybrid)

            assertTrue("Lexical baseline has zero-result scenarios", lexical.zeroResultIds.isEmpty())
            assertTrue("Semantic baseline has zero-result scenarios", semantic.zeroResultIds.isEmpty())
            assertTrue(
                "Hybrid Top-5 ${hybrid.top5Rate} regressed below lexical Top-5 ${lexical.top5Rate}",
                hybrid.top5Rate >= lexical.top5Rate - 0.05
            )
            assertTrue("Hybrid Top-5 ${hybrid.top5Rate} below baseline gate", hybrid.top5Rate >= 0.8)
        } finally {
            wrapper.close()
            embedder.close()
        }
    }

    private fun evaluate(scenarios: List<Scenario>, rank: (String) -> List<String>): Metrics = Metrics().also { metrics ->
        scenarios.forEach { scenario ->
            val ranked = rank(scenario.query)
            val relevant = scenario.expected + scenario.acceptable
            metrics.record(scenario.id, relevant, ranked)
        }
    }

    private fun logMetrics(label: String, scenarios: List<Scenario>, metrics: Metrics) {
        println(
            "BENCHMARK $label: top1=${"%.2f".format(metrics.top1Rate)} top3=${"%.2f".format(metrics.top3Rate)} " +
                "top5=${"%.2f".format(metrics.top5Rate)} zeroResults=${metrics.zeroResultIds.size}/${scenarios.size} " +
                "zeroScenarioIds=${metrics.zeroResultIds}"
        )
    }

    private fun modelPath(context: Context): String {
        val model = File(context.filesDir, "universal_sentence_encoder.tflite")
        if (!model.exists()) {
            testAssets(context).open("universal_sentence_encoder.tflite").use { input ->
                model.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return model.absolutePath
    }

    // Test-apk assets live in the instrumentation context, not the app context
    private fun testAssets(context: Context) =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets

    private fun loadEmbedder(context: Context): TextEmbedder =
        TextEmbedder.createFromFile(context, File(modelPath(context)))

    private fun loadCorpus(context: Context): List<IndexedContent> {
        val root = readAssetsJson(context, "scenarios/r1-scenarios.json")
        val corpus = root.getJSONArray("corpus")
        return (0 until corpus.length()).map { index ->
            val item = corpus.getJSONObject(index)
            IndexedContent(
                id = item.getString("id"),
                title = item.optString("title").takeIf { it.isNotEmpty() },
                body = item.optString("text").takeIf { it.isNotEmpty() },
                kind = item.optString("kind").takeIf { it.isNotEmpty() },
                date = item.optString("date").takeIf { it.isNotEmpty() }
            )
        }
    }

    private fun loadScenarios(context: Context): List<Scenario> {
        val root = readAssetsJson(context, "scenarios/r1-scenarios.json")
        val scenarios = root.getJSONArray("scenarios")
        return (0 until scenarios.length()).map { index ->
            val scenario = scenarios.getJSONObject(index)
            Scenario(
                id = scenario.getString("id"),
                query = scenario.getString("query"),
                expected = scenario.getJSONArray("expected").toStringList(),
                acceptable = scenario.getJSONArray("acceptable").toStringList()
            )
        }
    }

    private fun readAssetsJson(context: Context, path: String): JSONObject {
        val text = testAssets(context).open(path).use { it.bufferedReader().readText() }
        return JSONObject(text)
    }

    private fun JSONArray.toStringList(): List<String> = (0 until length()).map { getString(it) }

    private data class Scenario(
        val id: String,
        val query: String,
        val expected: List<String>,
        val acceptable: List<String>
    )

    private class Metrics {
        val zeroResultIds = mutableListOf<String>()
        private var top1 = 0
        private var top3 = 0
        private var top5 = 0
        private var total = 0

        fun record(scenarioId: String, relevant: List<String>, ranked: List<String>) {
            total++
            if (ranked.isEmpty()) {
                zeroResultIds.add(scenarioId)
                return
            }
            if (ranked.take(1).any { it in relevant }) top1++
            if (ranked.take(3).any { it in relevant }) top3++
            if (ranked.take(5).any { it in relevant }) top5++
        }

        val top1Rate: Double get() = if (total == 0) 0.0 else top1.toDouble() / total
        val top3Rate: Double get() = if (total == 0) 0.0 else top3.toDouble() / total
        val top5Rate: Double get() = if (total == 0) 0.0 else top5.toDouble() / total
    }
}
