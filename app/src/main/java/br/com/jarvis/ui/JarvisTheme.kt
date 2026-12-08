package br.com.jarvis.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import br.com.jarvis.R

internal val Abyss = Color(0xFF040910)
internal val Navy = Color(0xFF101D2D)
internal val Frame = Color(0xFF23374C)
internal val Steel = Color(0xFFAEBDD0)

internal enum class JarvisAccent(val id: String, val label: Int, val color: Color) {
    Cyan("cyan", R.string.color_cyan, Color(0xFF64E9FF)),
    Orange("orange", R.string.color_orange, Color(0xFFFFAB58)),
    Green("green", R.string.color_green, Color(0xFF71F2A1)),
    Red("red", R.string.color_red, Color(0xFFFF7982)),
    Pink("pink", R.string.color_pink, Color(0xFFFF95D3)),
    Purple("purple", R.string.color_purple, Color(0xFFC3A2FF)),
    Blue("blue", R.string.color_blue, Color(0xFF90B7FF)),
    Gold("gold", R.string.color_gold, Color(0xFFFFD975)),
}

private val jarvisColors = darkColorScheme(
    primary = JarvisAccent.Cyan.color,
    onPrimary = Abyss,
    primaryContainer = Color(0xFF163548),
    onPrimaryContainer = JarvisAccent.Cyan.color,
    background = Abyss,
    onBackground = Color(0xFFF0F6FE),
    surface = Navy,
    onSurface = Color(0xFFF0F6FE),
    onSurfaceVariant = Steel,
    outline = Frame,
    error = Color(0xFFFFA0A7),
)

@Composable
internal fun JarvisTheme(accent: JarvisAccent, content: @Composable () -> Unit) {
    val colors = remember(accent) {
        jarvisColors.copy(
            primary = accent.color,
            primaryContainer = lerp(Abyss, accent.color, .18f),
            onPrimaryContainer = accent.color,
            secondary = accent.color,
            onSecondary = Abyss,
            secondaryContainer = lerp(Abyss, accent.color, .15f),
            onSecondaryContainer = accent.color,
            surfaceTint = accent.color,
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
