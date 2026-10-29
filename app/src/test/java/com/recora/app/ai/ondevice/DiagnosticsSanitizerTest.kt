package com.recora.app.ai.ondevice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The support report may carry the device and the error, never the user's
 * files: paths and file names are stripped before anything is shared.
 */
class DiagnosticsSanitizerTest {

    @Test
    fun removesAbsolutePaths() {
        val sanitized = DiagnosticsBuffer.sanitize(
            "Engine load failed for /data/user/0/com.recora.app/files/ondevice_models/model.litertlm"
        )

        assertFalse(sanitized.contains("/data/user/0"))
        assertTrue(sanitized.contains("[path]"))
    }

    @Test
    fun removesFileNames() {
        val sanitized = DiagnosticsBuffer.sanitize("could not read IMG_20261028_181133.jpg from disk")

        assertFalse(sanitized.contains("IMG_20261028_181133.jpg"))
        assertTrue(sanitized.contains("[file]"))
    }

    @Test
    fun keepsTheUsefulParts() {
        val sanitized = DiagnosticsBuffer.sanitize(
            "Enrichment failed for memory 42: IllegalStateException"
        )

        assertTrue(sanitized.contains("memory 42"))
        assertTrue(sanitized.contains("IllegalStateException"))
    }
}
