package br.com.jarvis.tool

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.io.StringReader

internal object ToolCallJson {
    private val identifier = Regex("[A-Za-z][A-Za-z0-9]{0,47}")
    private val integer = Regex("-?(0|[1-9][0-9]{0,9})")

    fun parse(raw: String): ToolCall? {
        if (raw.length > 4096) return null
        return try {
            JsonReader(StringReader(raw)).use { reader ->
                reader.strictness = Strictness.STRICT
                var name: String? = null
                var parameters: Map<String, ToolValue>? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "name" -> {
                            if (name != null || reader.peek() != JsonToken.STRING) return null
                            name = reader.nextString().takeIf(identifier::matches) ?: return null
                        }
                        "parameters" -> {
                            if (parameters != null) return null
                            parameters = reader.parameters() ?: return null
                        }
                        else -> return null
                    }
                }
                reader.endObject()
                if (reader.peek() != JsonToken.END_DOCUMENT) return null
                ToolCall(name ?: return null, parameters ?: return null)
            }
        } catch (_: IOException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun JsonReader.parameters(): Map<String, ToolValue>? {
        val values = linkedMapOf<String, ToolValue>()
        beginObject()
        while (hasNext()) {
            val key = nextName()
            if (!identifier.matches(key) || key in values || values.size >= 8) return null
            val value = when (peek()) {
                JsonToken.STRING -> ToolValue.Text(nextString())
                JsonToken.NUMBER -> {
                    val number = nextString()
                    if (!integer.matches(number)) return null
                    ToolValue.Integer(number.toIntOrNull() ?: return null)
                }
                else -> return null
            }
            values[key] = value
        }
        endObject()
        return values.toMap()
    }
}
