package br.com.jarvis.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val Abyss = Color(0xFF040910)
internal val Navy = Color(0xFF101D2D)
internal val Frame = Color(0xFF23374C)
internal val Cyan = Color(0xFF64E9FF)
internal val Steel = Color(0xFFAEBDD0)

private val jarvisColors = darkColorScheme(
    primary = Cyan,
    onPrimary = Abyss,
    primaryContainer = Color(0xFF163548),
    onPrimaryContainer = Cyan,
    background = Abyss,
    onBackground = Color(0xFFF0F6FE),
    surface = Navy,
    onSurface = Color(0xFFF0F6FE),
    onSurfaceVariant = Steel,
    outline = Frame,
    error = Color(0xFFFFA0A7),
)

@Composable
internal fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = jarvisColors, content = content)
}
