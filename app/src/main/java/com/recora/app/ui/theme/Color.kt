package com.recora.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Brand: deep teal green primary, picked to sit with the Automology Labs blue.
// Soft teal-tinted surfaces, amber tertiary for highlights.

// Logo field. Fixed so the white mark stays readable in every theme.
val LogoBackground = Color(0xFF00564D)

// Same gradient as ic_launcher_background: light at the surface, deep below.
val LogoGradient = Brush.verticalGradient(
    0f to Color(0xFF0B7A6C),
    1f to Color(0xFF003B36)
)

// Glass edge, lit from the top left. A launcher crops its own shape, so only in-app logos draw it.
val LogoEdge = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.95f),
    0.42f to Color.White.copy(alpha = 0.20f),
    0.68f to Color.White.copy(alpha = 0.15f),
    1f to Color.White.copy(alpha = 0.60f)
)

// Light scheme
val PrimaryLight = Color(0xFF00564D)
val OnPrimaryLight = Color(0xFFFFFFFF)
val PrimaryContainerLight = Color(0xFFA6F1E3)
val OnPrimaryContainerLight = Color(0xFF00201C)
val SecondaryLight = Color(0xFF4A635E)
val OnSecondaryLight = Color(0xFFFFFFFF)
val SecondaryContainerLight = Color(0xFFCCE8E1)
val OnSecondaryContainerLight = Color(0xFF06201B)
val TertiaryLight = Color(0xFF7A5900)
val OnTertiaryLight = Color(0xFFFFFFFF)
val TertiaryContainerLight = Color(0xFFFFDE95)
val OnTertiaryContainerLight = Color(0xFF261A00)
val BackgroundLight = Color(0xFFF4FAF7)
val OnBackgroundLight = Color(0xFF171D1B)
val SurfaceLight = Color(0xFFF8FCFA)
val SurfaceContainerLowLight = Color(0xFFEEF4F1)
val SurfaceContainerLight = Color(0xFFE8EFEC)
val SurfaceContainerHighLight = Color(0xFFE2EAE6)
val SurfaceContainerHighestLight = Color(0xFFDCE5E1)
val SurfaceVariantLight = Color(0xFFDAE5E1)
val OnSurfaceVariantLight = Color(0xFF3F4946)
val OutlineLight = Color(0xFF6F7976)
val OutlineVariantLight = Color(0xFFBEC9C5)
val InverseSurfaceLight = Color(0xFF2B3230)
val InverseOnSurfaceLight = Color(0xFFECF2EF)
val InversePrimaryLight = Color(0xFF82D5C8)

// Dark scheme
val PrimaryDark = Color(0xFF82D5C8)
val OnPrimaryDark = Color(0xFF003731)
val PrimaryContainerDark = Color(0xFF00564D)
val OnPrimaryContainerDark = Color(0xFFA6F1E3)
val SecondaryDark = Color(0xFFB1CCC6)
val OnSecondaryDark = Color(0xFF1C3530)
val SecondaryContainerDark = Color(0xFF334B46)
val OnSecondaryContainerDark = Color(0xFFCCE8E1)
val TertiaryDark = Color(0xFFF0CB68)
val OnTertiaryDark = Color(0xFF3F2D00)
val TertiaryContainerDark = Color(0xFF5B4300)
val OnTertiaryContainerDark = Color(0xFFFFDE95)
val BackgroundDark = Color(0xFF0E1513)
val OnBackgroundDark = Color(0xFFDEE4E1)
val SurfaceDark = Color(0xFF121A18)
val SurfaceContainerLowestDark = Color(0xFF090F0E)
val SurfaceContainerLowDark = Color(0xFF161F1D)
val SurfaceContainerDark = Color(0xFF1A2422)
val SurfaceContainerHighDark = Color(0xFF212C29)
val SurfaceContainerHighestDark = Color(0xFF273733)
val SurfaceVariantDark = Color(0xFF3F4946)
val OnSurfaceVariantDark = Color(0xFFBEC9C5)
val OutlineDark = Color(0xFF899390)
val OutlineVariantDark = Color(0xFF3F4946)
val InverseSurfaceDark = Color(0xFFDEE4E1)
val InverseOnSurfaceDark = Color(0xFF2B3230)
val InversePrimaryDark = Color(0xFF00564D)
