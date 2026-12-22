package com.recora.app.ui.widget

import android.content.Context
import android.os.Build
import androidx.compose.ui.graphics.Color

// Mirrors com.recora.app.ui.theme.Color so widget reads as
// the same surface the rest of the app does.
internal val WidgetDefaultAccent = Color(0xFF00564D)        // theme.PrimaryLight
internal val WidgetDefaultAccentDark = Color(0xFF82D5C8)    // theme.PrimaryDark
internal val WidgetBackgroundDark = Color(0xFF0E1513)        // theme.BackgroundDark
internal val WidgetBackgroundLight = Color(0xFFF4FAF7)       // theme.BackgroundLight
internal val WidgetAmoledBlack = Color(0xFF000000)

internal data class WidgetPalette(
    val background: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val accent: Color,
    val railAlpha: Float,
    val haloAlpha: Float
)

internal fun resolvePalette(
    context: Context,
    themeMode: String,
    amoledMode: Boolean,
    customColor: Int,
    dynamicTheming: Boolean,
    isSystemDark: Boolean
): WidgetPalette {
    val isDark = when (themeMode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemDark
    }

    // Resolution mirrors ui/theme/Theme.kt:
    //   1. dynamicTheming wins on Android 12+ (Material You system colors)
    //   2. else customColor seed if set
    //   3. else app default Primary
    val useDynamic = dynamicTheming && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val accent: Color = when {
        useDynamic -> {
            val accentRes = if (isDark) android.R.color.system_accent1_200
                            else android.R.color.system_accent1_600
            Color(context.getColor(accentRes))
        }
        customColor != -1 -> Color(customColor)
        isDark -> WidgetDefaultAccentDark
        else -> WidgetDefaultAccent
    }

    return if (isDark) {
        val bg: Color = when {
            amoledMode -> WidgetAmoledBlack
            useDynamic -> Color(context.getColor(android.R.color.system_neutral1_900))
            else -> WidgetBackgroundDark
        }
        val onSurface: Color = when {
            useDynamic -> Color(context.getColor(android.R.color.system_neutral1_50))
            else -> Color(0xFFDEE4E1)
        }
        val onSurfaceMuted: Color = when {
            useDynamic -> Color(context.getColor(android.R.color.system_neutral2_200))
                .copy(alpha = 0.70f)
            else -> Color(0x99BEC9C5)
        }
        WidgetPalette(
            background = bg,
            onSurface = onSurface,
            onSurfaceMuted = onSurfaceMuted,
            accent = accent,
            railAlpha = 0.12f,
            haloAlpha = 0.18f
        )
    } else {
        val bg: Color = when {
            useDynamic -> Color(context.getColor(android.R.color.system_neutral1_50))
            else -> WidgetBackgroundLight
        }
        val onSurface: Color = when {
            useDynamic -> Color(context.getColor(android.R.color.system_neutral1_900))
            else -> Color(0xFF171D1B)
        }
        val onSurfaceMuted: Color = when {
            useDynamic -> Color(context.getColor(android.R.color.system_neutral2_700))
                .copy(alpha = 0.75f)
            else -> Color(0xB03F4946)
        }
        WidgetPalette(
            background = bg,
            onSurface = onSurface,
            onSurfaceMuted = onSurfaceMuted,
            accent = accent,
            railAlpha = 0.18f,
            haloAlpha = 0.20f
        )
    }
}
