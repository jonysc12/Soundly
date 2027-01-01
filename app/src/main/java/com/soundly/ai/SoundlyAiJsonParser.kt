package com.soundly.ai

import com.soundly.data.repository.MoodFilterKind

/**
 * Lee la respuesta de Gemini Nano y la suma al plan del motor local. Es Kotlin puro (sin `org.json`
 * ni Android) y tolera respuestas cortadas: el modelo se queda sin espacio a mitad de frase a menudo.
 *
 * El modelo solo aporta lo que hace bien (título, artistas afines, cómo buscarlo). Lo que se pidió
 * quitar, la cantidad y si es una playlist lo decide siempre el motor local.
 */
object SoundlyAiJsonParser {

    fun applyInsight(rawText: String, plan: SessionArcPlan): SessionArcPlan? {
        val root = readObject(rawText) ?: return null
        return applyIdeas(plan, root.stringList("artists"), root.stringList("playlists"), root.string("title"), root.string("mood"))
    }

    /** Suma a [plan] lo que se le ocurrió al modelo, quitando lo que no se quiere oír. Nulo si no queda nada. */
    fun applyIdeas(
        plan: SessionArcPlan,
        ideas: List<String>,
        playlists: List<String> = emptyList(),
        name: String? = null,
        feel: String? = null,
    ): SessionArcPlan? {
        val excluded = plan.excludedArtists.map(NaturalLanguageQueryDetector::normalize)
        fun isAllowed(text: String): Boolean {
            val norm = NaturalLanguageQueryDetector.normalize(text)
            return excluded.none { norm.contains(it) } && plan.excludedKeywords.none { norm.contains(it) }
        }

        val artists = ideas
            .filter { it.length in 2..40 && isAllowed(it) }
            .distinctBy { it.lowercase() }
            .take(6)
        val searches = playlists
            .filter { it.length in 4..60 && isAllowed(it) && !FunctionalAudioFilter.isFunctionalPlaylist(it, plan.audioScope) }
            .distinctBy { it.lowercase() }
            .take(2)
        if (artists.isEmpty() && searches.isEmpty()) return null

        val title = name?.trim('"', '.', ' ')?.takeIf { it.length in 3..40 && isAllowed(it) }
        // El motor local ya entiende los ambientes habituales; el modelo decide solo cuando él no supo.
        val mood = if (plan.moodRequested || plan.topic == null) null else parseMood(feel).takeIf { it != MoodFilterKind.ALL }

        return plan.copy(
            title = title ?: plan.title,
            suggestedArtists = artists,
            moodRequested = plan.moodRequested || mood != null,
            phases = plan.phases.map { phase ->
                phase.copy(mood = mood ?: phase.mood, queries = (phase.queries + searches).distinct().take(5))
            },
            engineSource = AiEngineSource.GEMINI_NANO,
        )
    }

    /** El primer objeto JSON de [rawText], aunque venga cortado; nulo si no hay ninguno. */
    internal fun readObject(rawText: String): Map<*, *>? {
        val slice = extractJsonObject(rawText) ?: return null
        return runCatching { MiniJsonReader(slice).readValue() as? Map<*, *> }.getOrNull()
    }

    internal fun extractJsonObject(rawText: String): String? {
        val cleaned = rawText
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        if (start < 0) return null
        val end = cleaned.lastIndexOf('}')
        return if (end > start) cleaned.substring(start, end + 1) else cleaned.substring(start)
    }

    private fun parseMood(raw: String?): MoodFilterKind {
        val key = raw?.trim()?.uppercase()?.replace('-', '_')?.replace(' ', '_') ?: return MoodFilterKind.ALL
        return MoodFilterKind.entries.firstOrNull { it.name == key } ?: when {
            key.contains("CHILL") || key.contains("CALM") -> MoodFilterKind.RELAX
            key.contains("GYM") || key.contains("RUN") -> MoodFilterKind.WORKOUT
            key.contains("STUDY") || key.contains("WORK") -> MoodFilterKind.FOCUS
            key.contains("DRIVE") || key.contains("NIGHT") -> MoodFilterKind.COMMUTE
            key.contains("HAPPY") -> MoodFilterKind.FEEL_GOOD
            else -> MoodFilterKind.ALL
        }
    }

    private fun Map<*, *>.string(key: String): String? = (this[key] as? String)?.trim()

    private fun Map<*, *>.stringList(key: String): List<String> = when (val v = this[key]) {
        is List<*> -> v.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
        is String -> v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }

    private class MiniJsonReader(private val src: String) {
        private var pos = 0
        private var truncatedString = false

        fun readValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++ // '{'
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWhitespace()
                if (pos >= src.length) break
                if (src[pos] != '"') error("Expected key at $pos")
                val key = readString()
                skipWhitespace()
                if (pos >= src.length) break
                if (src[pos] != ':') error("Expected ':' at $pos")
                pos++
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                    skipWhitespace()
                    if (pos < src.length && src[pos] == '}') { // Tolerar coma final
                        pos++
                        break
                    }
                } else if (pos < src.length && src[pos] == '}') {
                    pos++
                    break
                } else if (pos >= src.length) {
                    break
                } else {
                    error("Expected ',' or '}' at $pos")
                }
            }
            return map
        }

        private fun readArray(): List<Any?> {
            val list = ArrayList<Any?>()
            pos++ // '['
            skipWhitespace()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                val value = readValue()
                // Un texto a medias al final del corte sería un nombre inventado: se descarta.
                if (!truncatedString) list += value
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                    skipWhitespace()
                    if (pos < src.length && src[pos] == ']') {
                        pos++
                        break
                    }
                } else if (pos < src.length && src[pos] == ']') {
                    pos++
                    break
                } else if (pos >= src.length) {
                    break
                } else {
                    error("Expected ',' or ']' at $pos")
                }
            }
            return list
        }

        private fun readString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' && pos < src.length -> {
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> if (pos + 4 <= src.length) {
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            truncatedString = true
            return sb.toString()
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                error("Invalid boolean at $pos")
            }
        }

        private fun readNull(): Any? {
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            error("Invalid null at $pos")
        }

        private fun readNumber(): Number {
            val start = pos
            if (pos < src.length && (src[pos] == '-' || src[pos] == '+')) pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '-' || src[pos] == '+')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos] <= ' ') pos++
        }
    }
}
