package com.soundly.ai.chat

import java.text.Normalizer

/**
 * Una frase y su versión para comparar: sin acentos y en minúsculas, pero con las mismas posiciones.
 * Así lo que se reconoce en [key] se recorta de [raw] tal como lo escribió la persona.
 */
internal class ChatPhrase(text: String) {
    val raw: String = Normalizer.normalize(text, Normalizer.Form.NFC)
    val key: String = fold(raw)

    fun matches(regex: Regex): Boolean = regex.containsMatchIn(key)

    fun find(regex: Regex): MatchResult? = regex.find(key)

    /** Lo capturado por [group] con la escritura original, sin signos alrededor. */
    fun capture(regex: Regex, group: Int = 1): String? =
        regex.find(key)?.groups?.get(group)?.range?.let { raw.substring(it).trim(*EDGES) }?.takeIf { it.isNotBlank() }

    fun without(range: IntRange): ChatPhrase = ChatPhrase((raw.substring(0, range.first) + " " + raw.substring(range.last + 1)).trim(*EDGES))

    fun from(start: Int): ChatPhrase = ChatPhrase(raw.substring(start).trim(*EDGES))

    fun until(end: Int): ChatPhrase = ChatPhrase(raw.substring(0, end).trim(*EDGES))

    companion object {
        private val EDGES = charArrayOf(' ', '\n', '\t', ',', '.', ';', ':', '!', '¡', '?', '¿', '"', '“', '”', '«', '»')

        fun fold(text: String): String = buildString(text.length) {
            text.forEach { char ->
                val base = if (char.code < 128) char else Normalizer.normalize(char.toString(), Normalizer.Form.NFD)[0]
                append(if (base == '\n' || base == '\t') ' ' else base.lowercaseChar())
            }
        }
    }
}
