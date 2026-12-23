package br.com.jarvis.tool

import br.com.jarvis.ai.AIFunction
import br.com.jarvis.ai.FunctionParameter

class ToolRegistry(definitions: List<ToolDefinition>) {
    private val tools = definitions.associateBy(ToolDefinition::name)

    init {
        require(tools.size == definitions.size)
        require(definitions.all { it.name.matches(Regex("[A-Za-z][A-Za-z0-9]{0,47}")) })
    }

    fun lookup(name: String): ToolDefinition? = tools[name]

    val catalog get() = tools.values.toList()
    internal fun shortlist(message: String): ToolRegistry {
        val allowed = tools.values.filterNot { it.localOnly || it.privateTurn }
        if (allowed.size <= 16) return ToolRegistry(allowed)
        fun terms(text: String) = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in listOf("para","com","meu","uma","que") }.map { it.take(5) }.toSet()
        val query = terms(message)
        return ToolRegistry(allowed.map { tool ->
            val label = tool.name.replace(Regex("[A-Z]"), " $0")
            tool to (terms(label).intersect(query).size*3 + terms(tool.description).intersect(query).size)
        }.filter { it.second>0 }.sortedByDescending { it.second }.take(12).map { it.first })
    }

    internal fun cloudFunctions(includeNative: Boolean) = tools.values.filter {
        !it.localOnly && !it.privateTurn && (includeNative || it.cloudAllowed)
    }.map { tool ->
        AIFunction(tool.name, tool.description, tool.parameters.mapValues { (_, param) ->
            FunctionParameter(param.schema().getValue("type").toString(), param.description)
        })
    }

    internal val promptSchema = tools.values.filterNot { it.localOnly }.joinToString("\n", prefix = "\n") { tool ->
        val arguments = tool.parameters.entries.joinToString(", ") { (name, parameter) ->
            "$name: ${parameter.schema()["type"]} (${parameter.description})"
        }
        "${tool.name}($arguments): ${tool.description}"
    }
}
