package com.recora.app.ui.components

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Brand-harmonious placeholder gradients for memories without media.
// shortcut: five fixed duotones; add more only if variety feels repetitive.
private val MemoryGradients = listOf(
    listOf(Color(0xFF12402B), Color(0xFF3D8B68)), // forest
    listOf(Color(0xFF274E4A), Color(0xFF6FA79A)), // sage teal
    listOf(Color(0xFF3B4A2E), Color(0xFF8FA06A)), // moss olive
    listOf(Color(0xFF6B4A0E), Color(0xFFC9A253)), // archive amber
    listOf(Color(0xFF0F5132), Color(0xFF57B387)) // deep mint
)

fun memoryPlaceholderGradient(seed: Int): Brush {
    val random = java.util.Random(seed.toLong())
    return Brush.verticalGradient(MemoryGradients[random.nextInt(MemoryGradients.size)])
}
