package com.boyamakitabim.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Paper = lightColorScheme(
    primary = Color(0xFF215F53),
    primaryContainer = Color(0xFFD7EFE3),
    onPrimaryContainer = Color(0xFF123C31),
    onPrimary = Color.White,
    background = Color(0xFFFFFBF5),
    surface = Color(0xFFFFFBF5),
    surfaceContainerLow = Color(0xFFF1F1E8),
    onSurface = Color(0xFF20302B),
    onSurfaceVariant = Color(0xFF50625A),
    outlineVariant = Color(0xFFC5CFC5),
)

private val DarkPaper = darkColorScheme(
    primary = Color(0xFF98D5C2),
    primaryContainer = Color(0xFF235246),
    onPrimaryContainer = Color(0xFFD7EFE3),
    onPrimary = Color(0xFF073B30),
    background = Color(0xFF151C19),
    surface = Color(0xFF151C19),
    surfaceContainerLow = Color(0xFF212B25),
    onSurface = Color(0xFFE0E8DF),
    onSurfaceVariant = Color(0xFFB9C9BD),
    outlineVariant = Color(0xFF46564B),
)

@Composable
internal fun BookTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkPaper else Paper, content = content)
}
