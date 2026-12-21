package br.com.jarvis.vision

import java.text.Normalizer

private fun fold(text: String) = Normalizer.normalize(text.lowercase().trim(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "")

fun resolveLabel(query: String, labels: List<String>): String? {
    val name = when (val key = fold(query)) {
        "computador", "laptop" -> "notebook"
        "telefone", "smartphone" -> "celular"
        "cao" -> "cachorro"
        else -> key
    }
    return labels.firstOrNull { it != "objeto" && fold(it) == name }
}

// CameraX applies the same viewport and zoom to both streams. The bitmap is already
// cropped and rotated upright. Only PreviewView mirrors the front lens.
internal fun project(label: String, x: Float, y: Float, right: Float, bottom: Float,
                     front: Boolean, score: Float?): Box {
    val leftEdge = if (front) 1f - right else x
    val rightEdge = if (front) 1f - x else right
    return Box(label, leftEdge.coerceIn(0f, 1f), y.coerceIn(0f, 1f),
        rightEdge.coerceIn(0f, 1f), bottom.coerceIn(0f, 1f), confidence = score)
}

internal val Box.position get() = ((x + right) * 1.5f).toInt().coerceIn(0, 2)

internal fun visible(boxes: List<Box>, controls: Controls) = when {
    !controls.analyzing -> emptyList()
    controls.survey -> boxes
    else -> boxes.filter { it.label == controls.search }
}

internal data class Totals(val people: Int, val animals: Int, val objects: Int)

internal fun totals(boxes: List<Box>, labels: List<String>): Totals {
    val objects = boxes.filter { it.confidence != null }
    val people = objects.count { it.label == labels.first() }
    // COCO category IDs 16 through 25 are the ten animal classes.
    val animals = objects.count { it.label in labels.subList(15, 25) }
    return Totals(people, animals, objects.size - animals - people)
}

internal data class CaptionSlot(val left: Float, val top: Float, val width: Float)

internal fun placeCaption(x: Float, y: Float, width: Float, height: Float, pad: Float,
                          minY: Float, maxX: Float, maxY: Float, occupied: Collection<CaptionSlot>): CaptionSlot? {
    if (maxX < width + pad || maxY < minY + height) return null
    val left = (x + pad * 2).coerceIn(pad, maxX - width)
    val preferred = (y - height - pad * 2).coerceIn(minY, maxY - height)
    for (step in 0..occupied.size + 1) {
        for (direction in listOf(-1, 1)) {
            val top = preferred + direction * step * (height + pad)
            if (top < minY || top + height > maxY) continue
            if (occupied.none { left < it.left + it.width && left + width > it.left &&
                    top < it.top + height && top + height > it.top }) return CaptionSlot(left, top, width)
        }
    }
    return null
}

internal class RecentLabels {
    private val seen = linkedMapOf<String, Long>()
    fun update(boxes: List<Box>, time: Long): List<String> {
        seen.entries.removeAll { time - it.value >= 15000 }
        boxes.filter { it.confidence != null }.map { it.label }.distinct().forEach {
            seen.remove(it)
            seen[it] = time
        }
        return seen.keys.toList().takeLast(3).reversed()
    }
}
