package com.recora.app.ui.components

import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Taps answer with a short tick on the platform haptic channel, so the app
 * feels responsive without asking for the vibration permission.
 */
class TapFeedbackTest {

    @Test
    fun tapPlaysAShortTick() {
        val haptic = RecordingHaptic()

        tapFeedback(haptic)()

        assertEquals(listOf(HapticFeedbackType.KeyboardTap), haptic.performed)
    }

    @Test
    fun everyTapIsReported() {
        val haptic = RecordingHaptic()
        val feedback = tapFeedback(haptic)

        feedback()
        feedback()

        assertEquals(2, haptic.performed.size)
    }

    private class RecordingHaptic : HapticFeedback {
        val performed = mutableListOf<HapticFeedbackType>()

        override fun performHapticFeedback(type: HapticFeedbackType) {
            performed += type
        }
    }
}
