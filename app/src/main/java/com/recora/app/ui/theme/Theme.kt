package com.recora.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = PrimaryDark,
    onPrimary = OnPrimaryDark,
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = SecondaryDark,
    onSecondary = OnSecondaryDark,
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = TertiaryDark,
    onTertiary = OnTertiaryDark,
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnBackgroundDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    inverseSurface = InverseSurfaceDark,
    inverseOnSurface = InverseOnSurfaceDark,
    inversePrimary = InversePrimaryDark
)

private val LightColorScheme = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = TertiaryLight,
    onTertiary = OnTertiaryLight,
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnBackgroundLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    inverseSurface = InverseSurfaceLight,
    inverseOnSurface = InverseOnSurfaceLight,
    inversePrimary = InversePrimaryLight
)

// One soft radius scale across the whole app.
private val RecoraShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RecoraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color hides the brand behind Material You; off by default.
    dynamicColor: Boolean = false,
    appThemeMode: String = "SYSTEM",
    amoledMode: Boolean = false,
    customColor: Int = -1,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (appThemeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> darkTheme
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (useDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        customColor != -1 -> {
            val seedColor = Color(customColor)
            if (useDarkTheme) {
                // Fix for Black Theme: If selected color is Black, force accents to White for visibility
                val isBlackTheme = seedColor == Color.Black
                val effectiveColor = if (isBlackTheme) Color.White else seedColor

                darkColorScheme(
                    primary = effectiveColor,
                    onPrimary = Color.Black,
                    primaryContainer = effectiveColor.copy(alpha = 0.3f),
                    onPrimaryContainer = Color.White, // High contrast for dark mode
                    secondary = effectiveColor,
                    onSecondary = Color.Black,
                    secondaryContainer = effectiveColor.copy(alpha = 0.3f),
                    onSecondaryContainer = Color.White,
                    tertiary = effectiveColor,
                    onTertiary = Color.Black,
                    tertiaryContainer = effectiveColor.copy(alpha = 0.3f),
                    onTertiaryContainer = Color.White
                )
            } else {
                lightColorScheme(
                    primary = seedColor,
                    onPrimary = Color.White,
                    primaryContainer = seedColor.copy(alpha = 0.2f), // Slightly more visible container
                    onPrimaryContainer = Color.Black, // High contrast for light mode
                    secondary = seedColor,
                    onSecondary = Color.White,
                    secondaryContainer = seedColor.copy(alpha = 0.2f),
                    onSecondaryContainer = Color.Black,
                    tertiary = seedColor,
                    onTertiary = Color.White,
                    tertiaryContainer = seedColor.copy(alpha = 0.2f),
                    onTertiaryContainer = Color.Black
                )
            }
        }
        useDarkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val finalColorScheme = if (amoledMode && useDarkTheme) {
        colorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainer = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerHigh = Color(0xFF121212) // Slightly lighter for cards
        )
    } else {
        colorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val context = view.context
            if (context is Activity) {
                val window = context.window
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDarkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = finalColorScheme,
        typography = Typography,
        shapes = RecoraShapes,
        content = content
    )
}
