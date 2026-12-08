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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import br.com.jarvis.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class CoreState(
    val label: Int,
    val durationMillis: Int,
    val sweep: Float,
    val hasWaveform: Boolean = false,
) {
    Idle(R.string.core_idle, 18000, 48f),
    Listening(R.string.core_listening, 9500, 68f, true),
    Processing(R.string.core_processing, 3600, 104f),
    Speaking(R.string.core_speaking, 6800, 78f, true),
    Executing(R.string.core_executing, 5300, 128f),
    Error(R.string.core_error, 0, 24f),
}

@Composable
internal fun JarvisCore(state: CoreState, animate: Boolean, modifier: Modifier = Modifier) {
    val accent = if (state == CoreState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val background = Abyss
    val animatedTint = if (animate) animateColorAsState(accent, label = "core tint") else null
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
        val tint = animatedTint?.value ?: accent
        val angle = rotation?.value ?: 0f
        val arcLength = sweep?.value ?: state.sweep
        val radius = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(listOf(tint.copy(alpha = .21f), tint.copy(alpha = .08f), Color.Transparent), center, radius),
            radius = radius,
        )

        for (tick in 0 until 120) {
            val position = tick * PI / 60
            val direction = Offset(cos(position).toFloat(), sin(position).toFloat())
            val major = tick % 10 == 0
            drawLine(
                color = tint.copy(alpha = if (major) .72f else .30f),
                start = center + direction * radius * (if (major) .61f else .64f),
                end = center + direction * radius * .67f,
                strokeWidth = if (major) 1.6.dp.toPx() else 1.dp.toPx(),
            )
        }

        for (ring in guideRings) {
            drawCircle(tint.copy(alpha = .32f), radius * ring, style = Stroke(1.dp.toPx()))
        }
        for (index in 0 until 4) {
            val orbit = radius * .94f
            val start = angle - 90f + index * 90f
            val topLeft = center - Offset(orbit, orbit)
            val bounds = Size(orbit * 2, orbit * 2)
            val sweepAngle = arcLength * if (index % 2 == 0) .56f else .2f
            drawArc(tint.copy(alpha = .15f), start, sweepAngle, false, topLeft, bounds, style = Stroke(8.dp.toPx()))
            drawArc(tint.copy(alpha = .82f), start, sweepAngle, false, topLeft, bounds, style = Stroke(3.dp.toPx()))
        }
        val orbit = radius * .76f
        val orbitBounds = Size(orbit * 2, orbit * 2)
        for (segment in 0 until 42) {
            val start = -angle * .6f + 154f + segment * 3.3f
            val opacity = if (segment % 7 == 0) .88f else .38f
            drawArc(tint.copy(alpha = opacity), start, 1.9f, false, center - Offset(orbit, orbit),
                orbitBounds, style = Stroke(5.dp.toPx()))
        }
        drawCircle(
            brush = Brush.radialGradient(listOf(tint.copy(alpha = .30f), background), center, radius * .47f),
            radius = radius * .47f,
        )
        drawCircle(tint.copy(alpha = .12f), radius * .46f, style = Stroke(12.dp.toPx()))
        drawCircle(tint.copy(alpha = .25f), radius * .46f, style = Stroke(6.dp.toPx()))
        drawCircle(tint, radius * .46f, style = Stroke(2.5.dp.toPx()))
    }
}

private val guideRings = floatArrayOf(.54f, .69f, .80f, .94f)

@Composable
internal fun SoundWave(state: CoreState, animate: Boolean, modifier: Modifier = Modifier) {
    val tint = MaterialTheme.colorScheme.primary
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
                color = tint.copy(alpha = if (state.hasWaveform) .9f else .36f),
                topLeft = Offset(step * (bar + .5f) - thickness / 2, center.y - height / 2),
                size = Size(thickness, height),
                cornerRadius = CornerRadius(thickness / 2),
            )
        }
    }
}
