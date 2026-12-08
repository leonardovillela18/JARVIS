package br.com.jarvis.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import br.com.jarvis.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class CoreState(
    val label: Int,
    val tint: Color,
    val durationMillis: Int,
    val sweep: Float,
    val hasWaveform: Boolean = false,
) {
    Idle(R.string.core_idle, Cyan, 18000, 48f),
    Listening(R.string.core_listening, Color(0xFF5EF5C8), 9500, 68f, true),
    Processing(R.string.core_processing, Color(0xFF88AFFF), 3600, 104f),
    Speaking(R.string.core_speaking, Color(0xFF66DFFF), 6800, 78f, true),
    Executing(R.string.core_executing, Color(0xFFD1B2FF), 5300, 128f),
    Error(R.string.core_error, Color(0xFFFFA0A7), 0, 24f),
}

@Composable
internal fun JarvisCore(state: CoreState, animate: Boolean, modifier: Modifier = Modifier) {
    val animatedTint = if (animate) animateColorAsState(state.tint, label = "core tint") else null
    val rotation = if (animate && state.durationMillis > 0) {
        val transition = rememberInfiniteTransition(label = "core")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(state.durationMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "orbit",
        )
    } else {
        null
    }
    val sweep = if (animate) {
        animateFloatAsState(state.sweep, label = "arc length")
    } else {
        null
    }

    Canvas(modifier.aspectRatio(1f)) {
        val tint = animatedTint?.value ?: state.tint
        val angle = rotation?.value ?: 0f
        val arcLength = sweep?.value ?: state.sweep
        val radius = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(listOf(tint.copy(alpha = .24f), Color.Transparent), center, radius),
            radius = radius,
        )

        for (tick in 0 until 60) {
            val angle = tick * PI / 30
            val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
            val major = tick % 5 == 0
            drawLine(
                color = tint.copy(alpha = if (major) .55f else .21f),
                start = center + direction * radius * (if (major) .84f else .88f),
                end = center + direction * radius * .92f,
                strokeWidth = if (major) 1.6.dp.toPx() else 1.dp.toPx(),
            )
        }

        drawCircle(tint.copy(alpha = .26f), radius * .79f, style = Stroke(1.dp.toPx()))
        drawCircle(tint.copy(alpha = .35f), radius * .58f, style = Stroke(1.dp.toPx()))
        for (index in 0 until 3) {
            val orbit = radius * .72f
            val start = angle - 90f + index * 120f
            val topLeft = center - Offset(orbit, orbit)
            val bounds = Size(orbit * 2, orbit * 2)
            drawArc(tint.copy(alpha = .14f), start, arcLength, false, topLeft, bounds, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
            drawArc(tint, start, arcLength, false, topLeft, bounds, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
        }
        drawCircle(
            brush = Brush.radialGradient(listOf(tint.copy(alpha = .30f), Abyss), center, radius * .47f),
            radius = radius * .47f,
        )
        val emblem = radius * .18f
        val first = if (state == CoreState.Error) Offset(emblem, emblem) else Offset(0f, emblem)
        val second = if (state == CoreState.Error) Offset(-emblem, emblem) else Offset(emblem, 0f)
        drawLine(tint, center + first, center - first, 2.dp.toPx(), StrokeCap.Round)
        drawLine(tint, center + second, center - second, 2.dp.toPx(), StrokeCap.Round)
        drawCircle(tint, radius * .045f)
    }
}

@Composable
internal fun SoundWave(state: CoreState, animate: Boolean, modifier: Modifier = Modifier) {
    val phase = if (state.hasWaveform && animate) {
        val transition = rememberInfiniteTransition(label = "sound wave")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "wave phase",
        )
    } else {
        null
    }
    Canvas(modifier) {
        val position = phase?.value ?: 0f
        val bars = 29
        val step = size.width / bars
        val thickness = step * .32f
        for (bar in 0 until bars) {
            val envelope = sin(PI * (bar + 1) / (bars + 1)).toFloat()
            val amplitude = if (state.hasWaveform) {
                .12f + .75f * envelope * (.5f + .5f * sin(position + bar * .67f))
            } else {
                .08f + .05f * envelope
            }
            val height = size.height * amplitude
            drawRoundRect(
                color = state.tint.copy(alpha = if (state.hasWaveform) .9f else .36f),
                topLeft = Offset(step * (bar + .5f) - thickness / 2, center.y - height / 2),
                size = Size(thickness, height),
                cornerRadius = CornerRadius(thickness / 2),
            )
        }
    }
}
