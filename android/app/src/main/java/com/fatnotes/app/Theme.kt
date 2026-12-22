package com.fatnotes.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FatNotesColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0B0F19),
    secondary = Color(0xFFA78BFA),
    background = Color(0xFF0B0F19),
    onBackground = Color(0xFFE5E7EB),
    surface = Color(0xFF121A2B),
    onSurface = Color(0xFFE5E7EB),
    error = Color(0xFFF87171),
)

@Composable
fun FatNotesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FatNotesColors, content = content)
}
