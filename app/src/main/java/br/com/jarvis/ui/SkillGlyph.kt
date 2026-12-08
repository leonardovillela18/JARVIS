package br.com.jarvis.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale

internal enum class SkillGlyph { Torch, Contact, Phone, Tag, Apps, Camera, Clock, Timer, Volume, Battery, Silent, Storage, Settings, Update }

internal fun skillGlyphFor(tool: String) = when (tool) {
    "ligarLanterna", "desligarLanterna", "estadoLanterna" -> SkillGlyph.Torch
    "consultarContato" -> SkillGlyph.Contact
    "discarContato", "ligacaoDiretaContato", "abrirDiscador" -> SkillGlyph.Phone
    "salvarApelidoContato", "removerApelidoContato" -> SkillGlyph.Tag
    "abrirAplicativo" -> SkillGlyph.Apps
    "abrirCamera" -> SkillGlyph.Camera
    "configurarAlarme" -> SkillGlyph.Clock
    "configurarTemporizador" -> SkillGlyph.Timer
    "ajustarVolume" -> SkillGlyph.Volume
    "consultarBateria" -> SkillGlyph.Battery
    "ativarSilencioso" -> SkillGlyph.Silent
    "consultarArmazenamento" -> SkillGlyph.Storage
    "abrirConfiguracao" -> SkillGlyph.Settings
    else -> SkillGlyph.Update
}

@Composable
internal fun SkillGlyph(glyph: SkillGlyph, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        scale(unit, unit, Offset.Zero) {
            val stroke = Stroke(1.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun line(x: Float, y: Float, toX: Float, toY: Float) =
                drawLine(color, Offset(x, y), Offset(toX, toY), stroke.width, StrokeCap.Round)
            fun circle(x: Float, y: Float, radius: Float) =
                drawCircle(color, radius, Offset(x, y), style = stroke)
            fun rect(x: Float, y: Float, width: Float, height: Float, radius: Float = 2f) =
                drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(radius), style = stroke)
            fun shape(points: List<Offset>, closed: Boolean = false) {
                val path = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                    if (closed) close()
                }
                drawPath(path, color, style = stroke)
            }
            when (glyph) {
                SkillGlyph.Torch -> {
                    shape(listOf(Offset(7f, 4f), Offset(17f, 4f), Offset(17f, 8f), Offset(15f, 11f),
                        Offset(15f, 21f), Offset(9f, 21f), Offset(9f, 11f), Offset(7f, 8f)), true)
                    line(7f, 8f, 17f, 8f)
                    line(12f, 13f, 12f, 15f)
                }
                SkillGlyph.Contact -> {
                    rect(4f, 3f, 16f, 18f)
                    circle(12f, 9f, 2.5f)
                    drawArc(color, 180f, 180f, false, Offset(7.5f, 14f), Size(9f, 7f), style = stroke)
                }
                SkillGlyph.Phone -> shape(listOf(Offset(4f, 4f), Offset(8f, 3f), Offset(10f, 8f), Offset(8f, 10f),
                    Offset(10f, 14f), Offset(14f, 16f), Offset(16f, 14f), Offset(21f, 16f), Offset(20f, 20f),
                    Offset(17f, 21f), Offset(11f, 19f), Offset(6f, 14f), Offset(3f, 8f)), true)
                SkillGlyph.Tag -> {
                    shape(listOf(Offset(3f, 4f), Offset(12f, 4f), Offset(21f, 13f), Offset(13f, 21f), Offset(3f, 11f)), true)
                    circle(7f, 8f, 1f)
                }
                SkillGlyph.Apps -> {
                    rect(3.5f, 3.5f, 6f, 6f)
                    rect(14.5f, 3.5f, 6f, 6f)
                    rect(3.5f, 14.5f, 6f, 6f)
                    rect(14.5f, 14.5f, 6f, 6f)
                }
                SkillGlyph.Camera -> {
                    rect(3f, 7f, 18f, 13f)
                    shape(listOf(Offset(8f, 7f), Offset(9.5f, 4f), Offset(14.5f, 4f), Offset(16f, 7f)))
                    circle(12f, 13.5f, 3.5f)
                }
                SkillGlyph.Clock, SkillGlyph.Timer -> {
                    circle(12f, 13f, 7.5f)
                    shape(listOf(Offset(12f, 8.5f), Offset(12f, 13f), Offset(15f, 14.5f)))
                    if (glyph == SkillGlyph.Timer) line(9.5f, 3f, 14.5f, 3f)
                    else {
                        line(3.5f, 7f, 7f, 3.5f)
                        line(17f, 3.5f, 20.5f, 7f)
                    }
                }
                SkillGlyph.Volume, SkillGlyph.Silent -> {
                    shape(listOf(Offset(3f, 9f), Offset(7f, 9f), Offset(12f, 5f), Offset(12f, 19f),
                        Offset(7f, 15f), Offset(3f, 15f)), true)
                    if (glyph == SkillGlyph.Silent) {
                        line(15f, 9f, 21f, 15f)
                        line(21f, 9f, 15f, 15f)
                    } else {
                        drawArc(color, -52f, 104f, false, Offset(8f, 7f), Size(9f, 10f), style = stroke)
                        drawArc(color, -52f, 104f, false, Offset(8f, 3.5f), Size(13f, 17f), style = stroke)
                    }
                }
                SkillGlyph.Battery -> {
                    rect(3f, 7f, 16.5f, 10f)
                    line(22f, 10.5f, 22f, 13.5f)
                    shape(listOf(Offset(11.5f, 9f), Offset(9f, 12.5f), Offset(13f, 12.5f), Offset(10.5f, 15f)))
                }
                SkillGlyph.Storage -> {
                    rect(4f, 5f, 16f, 6f)
                    rect(4f, 13f, 16f, 6f)
                    line(8f, 8f, 9f, 8f)
                    line(8f, 16f, 9f, 16f)
                }
                SkillGlyph.Settings -> {
                    for ((row, knob) in listOf(6f to 9f, 12f to 16f, 18f to 8f)) {
                        line(4f, row, knob - 2f, row)
                        line(knob + 2f, row, 20f, row)
                        circle(knob, row, 2f)
                    }
                }
                SkillGlyph.Update -> {
                    drawArc(color, 26f, 294f, false, Offset(4f, 4f), Size(16f, 16f), style = stroke)
                    shape(listOf(Offset(20f, 5f), Offset(20f, 10f), Offset(15f, 10f)))
                }
            }
        }
    }
}
