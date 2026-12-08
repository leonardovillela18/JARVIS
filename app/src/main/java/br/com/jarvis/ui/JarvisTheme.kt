package br.com.jarvis.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import br.com.jarvis.R

internal val Abyss: Color @Composable get() = MaterialTheme.colorScheme.background
internal val Navy: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainer
internal val Frame: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val Steel: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val Ink = Color(0xFF08090C)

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

@Composable
internal fun JarvisTheme(accent: JarvisAccent, content: @Composable () -> Unit) {
    val colors = remember(accent) {
        val tone: (Float) -> Color = { lerp(Ink, accent.color, it) }
        val foreground = lerp(Color.White, accent.color, .12f)
        darkColorScheme(
            primary = accent.color,
            onPrimary = Ink,
            primaryContainer = tone(.25f),
            onPrimaryContainer = foreground,
            secondary = accent.color,
            onSecondary = Ink,
            secondaryContainer = tone(.24f),
            onSecondaryContainer = foreground,
            tertiary = accent.color,
            onTertiary = Ink,
            tertiaryContainer = tone(.26f),
            onTertiaryContainer = foreground,
            background = tone(.065f),
            onBackground = foreground,
            surface = tone(.09f),
            surfaceBright = tone(.23f),
            surfaceDim = tone(.075f),
            onSurface = foreground,
            surfaceVariant = tone(.22f),
            onSurfaceVariant = lerp(Color(0xFFD0D0D3), accent.color, .24f),
            surfaceContainerLowest = tone(.045f),
            surfaceContainerLow = tone(.11f),
            surfaceContainer = tone(.15f),
            surfaceContainerHigh = tone(.19f),
            surfaceContainerHighest = tone(.23f),
            outline = tone(.57f),
            outlineVariant = tone(.31f),
            inverseSurface = lerp(Color.White, accent.color, .18f),
            inverseOnSurface = Ink,
            inversePrimary = tone(.39f),
            error = Color(0xFFFFA0A7),
            surfaceTint = accent.color,
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}
