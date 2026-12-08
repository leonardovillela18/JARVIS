package br.com.jarvis.tool

class ToolRegistry(definitions: List<ToolDefinition>) {
    private val tools = definitions.associateBy(ToolDefinition::name)

    init {
        require(tools.size == definitions.size)
        require(definitions.all { it.name.matches(Regex("[A-Za-z][A-Za-z0-9]{0,47}")) })
    }

    fun lookup(name: String): ToolDefinition? = tools[name]

    internal val promptSchema = tools.values.filterNot { it.localOnly }.joinToString("\n", prefix = "\n") { tool ->
        val arguments = tool.parameters.entries.joinToString(", ") { (name, parameter) ->
            "$name: ${parameter.schema()["type"]} (${parameter.description})"
        }
        "${tool.name}($arguments): ${tool.description}"
    }
}
