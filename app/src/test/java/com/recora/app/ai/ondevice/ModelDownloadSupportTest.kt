package com.recora.app.ai.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDownloadSupportTest {

    @Test
    fun parsesContentRange() {
        val range = ModelDownloadSupport.parseContentRange("bytes 100-199/1000")
        assertEquals(100L, range?.start)
        assertEquals(199L, range?.end)
        assertEquals(1000L, range?.total)
    }

    @Test
    fun rejectsMalformedContentRange() {
        assertNull(ModelDownloadSupport.parseContentRange(null))
        assertNull(ModelDownloadSupport.parseContentRange("items 1-2/3"))
        assertNull(ModelDownloadSupport.parseContentRange("bytes 1-2"))
        assertNull(ModelDownloadSupport.parseContentRange("bytes a-b/10"))
        assertNull(ModelDownloadSupport.parseContentRange("bytes 5-1/10"))
    }

    @Test
    fun resumesOnlyWithBytesOnDisk() {
        assertFalse(ModelDownloadSupport.shouldResume(0, 100))
        assertTrue(ModelDownloadSupport.shouldResume(1, 100))
        assertTrue(ModelDownloadSupport.shouldResume(99, 100))
        // A file that is already complete is not resumed.
        assertFalse(ModelDownloadSupport.shouldResume(100, 100))
        assertFalse(ModelDownloadSupport.shouldResume(150, 100))
    }

    @Test
    fun acceptsResumeOnlyWhenOffsetAndTotalMatch() {
        val range = ModelDownloadSupport.parseContentRange("bytes 40-99/100")
        assertTrue(ModelDownloadSupport.isValidResume(range, 40, 100))
        // Wrong offset: the prefix on disk cannot be trusted.
        assertFalse(ModelDownloadSupport.isValidResume(range, 30, 100))
        // Wrong total: the file changed on the server.
        assertFalse(ModelDownloadSupport.isValidResume(range, 40, 120))
        assertFalse(ModelDownloadSupport.isValidResume(null, 40, 100))
    }
}
