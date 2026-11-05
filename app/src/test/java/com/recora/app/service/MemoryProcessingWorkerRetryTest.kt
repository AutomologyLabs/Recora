package com.recora.app.service

import androidx.datastore.core.CorruptionException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * The worker retries a memory only when the failure can still succeed later.
 * A corrupt preferences file never can, so it must not keep the memory
 * pending forever.
 */
class MemoryProcessingWorkerRetryTest {

    @Test
    fun aCorruptPreferencesFileIsNotTransient() {
        assertFalse(isTransientFailure(CorruptionException("broken preferences")))
        assertFalse(isTransientFailure(RuntimeException(CorruptionException("broken preferences"))))
    }

    @Test
    fun ioErrorsAreTransient() {
        assertTrue(isTransientFailure(IOException("disk hiccup")))
        assertTrue(isTransientFailure(RuntimeException(IOException("disk hiccup"))))
    }

    @Test
    fun otherErrorsAreNotTransient() {
        assertFalse(isTransientFailure(IllegalStateException("broken")))
        assertFalse(isTransientFailure(null))
    }
}
