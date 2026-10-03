package com.recora.app.data.remote

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Gemini's automatic function calling reflects over ChatTools method
 * parameter names. Without real names the provider fails with
 * "Failed to retrieve the parameter name from reflection". This test
 * pins the compiler configuration that keeps those names in bytecode.
 */
class ChatToolsParameterNamesTest {
    @Test
    fun chatToolParameterNamesArePresentInBytecode() {
        val methods = listOf(
            ChatTools::class.java.methods.first { it.name == "queryDatabase" },
            ChatTools::class.java.methods.first { it.name == "webSearch" },
            ChatTools::class.java.methods.first { it.name == "displayMemoriesById" },
            ChatTools::class.java.methods.first { it.name == "getDatabaseSchema" }
        )

        methods.forEach { method ->
            assertTrue(
                "Expected real parameter names on ${method.name}; " +
                    "compile with -parameters / -java-parameters",
                method.parameters.dropLast(0).all { it.isNamePresent && it.name != "arg0" && it.name != "p0" }
            )
        }
    }
}
