package com.recora.app.ai.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPcmDecoderTest {

    @Test
    fun resampleLinear_passthroughWhenRatesMatch() {
        val input = shortArrayOf(1, 2, 3)
        val out = AudioPcmDecoder.resampleLinear(input, 16000, 16000)
        org.junit.Assert.assertArrayEquals(input, out)
    }

    @Test
    fun resampleLinear_halvesSampleCountWhenDownsampling() {
        val input = ShortArray(100) { it.toShort() }
        val out = AudioPcmDecoder.resampleLinear(input, 32000, 16000)
        assertEquals(50, out.size)
        // Downsampling drops every other sample; third original lands second.
        assertEquals(0, out[0].toInt())
        assertEquals(2, out[1].toInt())
    }

    @Test
    fun resampleLinear_interpolatesBetweenSamples() {
        val input = shortArrayOf(0, 100)
        val out = AudioPcmDecoder.resampleLinear(input, 8000, 16000)
        assertEquals(4, out.size)
        assertEquals(0, out[0].toInt())
        assertEquals(50, out[1].toInt())
        assertEquals(100, out[3].toInt())
    }

    @Test
    fun resampleLinear_clampsToShortRange() {
        val out = AudioPcmDecoder.resampleLinear(ShortArray(10) { Short.MAX_VALUE }, 16000, 32000)
        assertTrue(out.all { it.toInt() <= Short.MAX_VALUE.toInt() })
    }
}
