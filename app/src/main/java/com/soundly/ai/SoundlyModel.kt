package com.soundly.ai

/** Algo que el modelo puede pedir que se haga. Lo hace la app: el modelo solo dice qué y con qué datos. */
internal class ModelTool(val name: String, val description: String, val inputs: List<Input> = emptyList()) {
    class Input(
        val name: String,
        val description: String,
        val options: List<String> = emptyList(),
        val isNumber: Boolean = false,
        val isRequired: Boolean = false,
    )
}

/** Una herramienta elegida por el modelo. Los datos llegan como texto y sin comprobar. */
internal data class ToolCall(val name: String, val inputs: Map<String, String> = emptyMap())

internal data class ModelTurn(val isUser: Boolean, val text: String)

internal class ModelRequest(
    /** Quién es y cómo se comporta. Menos de 150 palabras: con más, el modelo del teléfono se despista. */
    val instructions: String,
    /** La conversación; termina en un turno de quien escucha. */
    val turns: List<ModelTurn>,
    val tools: List<ModelTool> = emptyList(),
    val maxOutputTokens: Int = 256,
    val temperature: Float = 0.4f,
    val timeoutMs: Long = 8_000L,
    /** Que razone antes de contestar, si sabe: acierta más y tarda más. */
    val thinksFirst: Boolean = false,
    /** Nadie está esperando: se interrumpe si entretanto hace falta el modelo para otra cosa. */
    val canWait: Boolean = false,
)

internal data class ModelAnswer(val text: String, val calls: List<ToolCall> = emptyList())

/**
 * Cómo se le explican las herramientas a un modelo que no las trae de serie, y cómo se lee lo que contesta.
 * Es texto y nada más, así que sirve para cualquier versión de Gemini Nano.
 */
internal object ToolProtocol {
    /** Con las herramientas de serie no hay dónde escribir la frase: se le pide como un dato más. */
    const val SAY = "say"
    const val SAY_DESCRIPTION = "What you tell them while it happens, in their language: one short, warm sentence"

    fun explain(tools: List<ModelTool>): String = buildString {
        appendLine("## Tools (* = required)")
        tools.forEach { tool ->
            append("- ").append(tool.name)
            append(tool.inputs.joinToString(", ", "(", ")") { it.name + if (it.isRequired) "*" else "" })
            append(": ").append(tool.description)
            tool.inputs.forEach { input ->
                val detail = if (input.options.isEmpty()) input.description else input.options.joinToString("|")
                if (detail.isNotEmpty()) append(" ").append(input.name).append(" = ").append(detail).append('.')
            }
            appendLine()
        }
        appendLine("## Answer with ONE line of JSON and nothing else")
        appendLine("""{"say":"what you tell them","do":[{"tool":"name","input name":"value"}]}""")
        append("""If you are only talking, "do" is [].""")
    }

    /** Nulo si no hay nada que se pueda aprovechar. */
    fun read(raw: String): ModelAnswer? {
        val root = SoundlyAiJsonParser.readObject(raw)
            // A veces contesta de palabra, como si nada: también vale.
            ?: return raw.trim().takeIf { it.isNotEmpty() && '{' !in it }?.let { ModelAnswer(it) }
        val steps = when (val todo = root["do"]) {
            is List<*> -> todo
            is Map<*, *> -> listOf(todo)
            else -> if ("tool" in root) listOf(root) else emptyList()
        }
        val calls = steps.filterIsInstance<Map<*, *>>().mapNotNull { step ->
            val name = (step["tool"] ?: step["name"]) as? String ?: return@mapNotNull null
            // Unas veces los pone junto al nombre y otras dentro de un objeto aparte.
            val nested = step.values.filterIsInstance<Map<*, *>>().firstOrNull().orEmpty()
            ToolCall(name, textOf((if ("tool" in step) step - "tool" else step - "name") + nested))
        }
        val words = (root[SAY] as? String)?.trim().orEmpty()
        return ModelAnswer(words, calls).takeIf { words.isNotEmpty() || calls.isNotEmpty() }
    }

    fun textOf(inputs: Map<*, *>): Map<String, String> = buildMap {
        inputs.forEach { (key, value) ->
            val text = when (value) {
                is List<*> -> value.filterNotNull().joinToString(", ")
                is Map<*, *>, null -> ""
                else -> value.toString()
            }.trim()
            if (key is String && text.isNotEmpty() && !text.equals("null", ignoreCase = true)) put(key, text)
        }
    }
}
