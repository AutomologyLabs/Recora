package com.recora.app.search

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [35])
class LexicalBenchmarkTest {
    private val corpus = loadCorpus()
    private val scenarios = loadScenarios()

    @Test
    fun allScenariosReturnAtLeastOneCandidate() {
        val empty = scenarios.mapNotNull { scenario ->
            val results = LexicalSearchEngine.search(scenario.query, corpus)
            if (results.isEmpty()) scenario.id else null
        }

        assertTrue("Zero-result scenarios: $empty", empty.isEmpty())
    }

    @Test
    fun top5InclusiveHitRateMeetsBaselineGate() {
        val hitRate = hitRate(k = 5)
        assertTrue("Top-5 inclusive hit rate $hitRate below 0.8 baseline", hitRate >= 0.8)
    }

    @Test
    fun top1InclusiveHitRateMeetsBaselineGate() {
        val hitRate = hitRate(k = 1)
        assertTrue("Top-1 inclusive hit rate $hitRate below 0.4 baseline", hitRate >= 0.4)
    }

    @Test
    fun knownIrrelevantItemsDoNotDominateTop3() {
        val failures = scenarios.mapNotNull { scenario ->
            val top3 = LexicalSearchEngine.search(scenario.query, corpus).take(3).map { it.id }
            val relevant = scenario.expected + scenario.acceptable
            val irrelevantHits = top3.count { it in scenario.irrelevant }
            if (irrelevantHits >= 3 && relevant.none { it in top3 }) scenario.id else null
        }

        assertTrue("Irrelevant-dominated scenarios: $failures", failures.isEmpty())
    }

    @Test
    fun resultsCarryMatchedFieldEvidence() {
        val results = LexicalSearchEngine.search("gaming laptop price", corpus)

        assertTrue(results.isNotEmpty())
        assertTrue(results.all { it.matchedFields.isNotEmpty() })
    }

    @Test
    fun allQueriesCompleteWithinLatencyBudget() {
        val start = System.nanoTime()
        scenarios.forEach { scenario ->
            LexicalSearchEngine.search(scenario.query, corpus)
        }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000

        assertTrue("30 queries took ${elapsedMs}ms, over the 2000ms diagnostic budget", elapsedMs < 2000)
    }

    private fun hitRate(k: Int): Double {
        if (scenarios.isEmpty()) return 0.0
        val hits = scenarios.count { scenario ->
            val top = LexicalSearchEngine.search(scenario.query, corpus).take(k).map { it.id }
            (scenario.expected + scenario.acceptable).any { it in top }
        }
        return hits.toDouble() / scenarios.size
    }

    private fun loadCorpus(): List<IndexedContent> {
        val root = readBenchmarkJson("scenarios/r1-scenarios.json")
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

    private fun loadScenarios(): List<BenchmarkScenario> {
        val root = readBenchmarkJson("scenarios/r1-scenarios.json")
        val scenarios = root.getJSONArray("scenarios")
        return (0 until scenarios.length()).map { index ->
            val scenario = scenarios.getJSONObject(index)
            BenchmarkScenario(
                id = scenario.getString("id"),
                query = scenario.getString("query"),
                expected = scenario.getJSONArray("expected").toStringList(),
                acceptable = scenario.getJSONArray("acceptable").toStringList(),
                irrelevant = scenario.getJSONArray("irrelevant").toStringList()
            )
        }
    }

    private fun readBenchmarkJson(path: String): JSONObject {
        val text = javaClass.classLoader?.getResourceAsStream(path)?.use {
            it.bufferedReader().readText()
        }
        check(text != null) { "Missing benchmark resource: $path" }
        return JSONObject(text)
    }

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).map { getString(it) }

    private data class BenchmarkScenario(
        val id: String,
        val query: String,
        val expected: List<String>,
        val acceptable: List<String>,
        val irrelevant: List<String>
    )
}
