package com.recora.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/** Haptic used for ordinary taps: a short keyboard-style tick. */
val TapHapticType: HapticFeedbackType = HapticFeedbackType.KeyboardTap

/** Click feedback for taps, played on the given haptic channel. */
fun tapFeedback(haptic: HapticFeedback): () -> Unit = {
    haptic.performHapticFeedback(TapHapticType)
}

/**
 * Light click feedback for taps.
 *
 * Uses the platform haptic channel, so the system touch-feedback setting still
 * decides whether the user feels it and no extra permission is needed.
 */
@Composable
fun rememberTapHaptics(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) { tapFeedback(haptic) }
}
