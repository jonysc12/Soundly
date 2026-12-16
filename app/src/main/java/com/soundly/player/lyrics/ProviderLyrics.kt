package com.soundly.player.lyrics

import org.json.JSONArray
import org.json.JSONObject

/** Convierte los formatos de cable de los proveedores pequeños a letras de Soundly. */
object ProviderLyrics {

    fun parse(raw: String): List<LyricLine>? {
        val content = unescapeTtml(unwrap(raw) ?: return null)
        val lines = when {
            content.contains(Regex("""<tt(?:\s|>)""", RegexOption.IGNORE_CASE)) ||
                content.contains("http://www.w3.org/ns/ttml", ignoreCase = true) -> TtmlLyrics.parse(content)
            KaraokeLrc.looksLike(content) -> KaraokeLrc.parse(content)
            content.trimStart().startsWith("<") -> emptyList()
            else -> EnhancedLrc.parse(content).ifEmpty { LrcLib.parseLrc(content) }
                .ifEmpty { plain(content) }
        }
        return lines.takeIf { it.any { line -> line.text.isNotBlank() } }
    }

    private fun plain(content: String): List<LyricLine> {
        if (content.contains(Regex("""(?i)\b(?:lyrics? (?:not found|unavailable)|error)\b"""))) return emptyList()
        return content.lineSequence().map(String::trim).filter(String::isNotEmpty)
            .filterNot { it.matches(Regex("""\[[A-Za-z]+:.*]""")) }
            .map { LyricLine(0L, it) }.toList()
    }

    /** Los proveedores a veces envuelven la misma letra en uno o dos sobres JSON. */
    internal fun unwrap(raw: String): String? {
        var value = raw.replace("\uFEFF", "").trim()
        if (value.startsWith("```")) {
            value = value.lineSequence().drop(1).toList()
                .let { if (it.lastOrNull()?.trim() == "```") it.dropLast(1) else it }
                .joinToString("\n").trim()
        }
        if (value.isBlank()) return null
        val json = parseJsonOrNull(value) ?: return value
        return extract(json)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extract(element: Any?): String? {
        return when (element) {
            null, JSONObject.NULL -> null
            is String -> {
                val text = element.trim()
                val nested = parseJsonOrNull(text)
                if (nested != null) extract(nested) else text
            }
            is JSONArray -> (0 until element.length())
                .mapNotNull { extract(element.opt(it)) }
                .joinToString("\n")
                .takeIf { it.isNotBlank() }
            is JSONObject -> {
                if (flaggedError(element)) return null
                CONTENT_KEYS.asSequence()
                    .mapNotNull { key -> if (element.has(key)) extract(element.opt(key)) else null }
                    .firstOrNull()
                    ?: element.optJSONObject("metadata")?.let(::extract)
                    ?: if (element.has("words")) extract(element.opt("words")) else null
            }
            else -> null
        }
    }

    /**
     * Un sobre que se declara erróneo no lleva letra. Los mismos tres indicadores
     * que leía BitChord: `isError`, un `ok` en falso, o un `error` que no sea ni
     * falso ni la cadena vacía.
     */
    private fun flaggedError(value: JSONObject): Boolean {
        if (value.opt("isError") == true) return true
        if (value.has("ok") && value.opt("ok") == false) return true
        if (value.has("error")) {
            val error = value.opt("error")
            if (error != null && error != JSONObject.NULL && error != false &&
                !(error is String && error.isEmpty())
            ) {
                return true
            }
        }
        return false
    }

    private fun unescapeTtml(value: String): String = if (value.contains("&lt;tt", ignoreCase = true)) {
        value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&")
    } else value

    private val CONTENT_KEYS = listOf(
        "ttml", "ttmlContent", "lyrics", "lrc", "content", "text",
        "plainLyrics", "syncedLyrics", "line", "lines", "lyric",
        "data", "result", "response",
    )
}

/** QQ/QRC y NetEase YRC: rangos de línea y palabra en milisegundos. */
object KaraokeLrc {
    private val LINE = Regex("""^\[(\d{1,8}),(\d{1,8})](.*)$""")
    private val PREFIX_WORD = Regex("""\((\d{1,8}),(\d{1,8})(?:,\d{1,8})?\)([^()]*)""")
    private val SUFFIX_WORD = Regex("""([^()]*)\((\d{1,8}),(\d{1,8})(?:,\d{1,8})?\)""")
    private val WORD_TIME = Regex("""\(\d{1,8},\d{1,8}(?:,\d{1,8})?\)""")
    private val CONTENT = Regex("""LyricContent\s*=\s*\"([^\"]*)\"""", RegexOption.IGNORE_CASE)

    fun looksLike(raw: String): Boolean = lyricContent(raw).lineSequence().any { line ->
        LINE.matchEntire(line.trim())?.groupValues?.get(3)?.let {
            PREFIX_WORD.containsMatchIn(it) || SUFFIX_WORD.containsMatchIn(it)
        } == true
    }

    fun parse(raw: String): List<LyricLine> {
        val rows = lyricContent(raw).lineSequence().mapNotNull { source ->
            val match = LINE.matchEntire(source.trim()) ?: return@mapNotNull null
            val lineStart = match.groupValues[1].toLong()
            val lineDuration = match.groupValues[2].toLong()
            val body = match.groupValues[3]
            // QRC y YRC marcan cada sílaba, y dicen cuáles forman una palabra
            // dejando el espacio fuera entre ellas — ver [wordsFromRuns].
            val prefixed = wordsFromRuns(
                PREFIX_WORD.findAll(body).map { word ->
                    timedRun(word.groupValues[3], word.groupValues[1], word.groupValues[2])
                }.toList(),
            )
            val suffixed = wordsFromRuns(
                SUFFIX_WORD.findAll(body).map { word ->
                    timedRun(word.groupValues[1], word.groupValues[2], word.groupValues[3])
                }.toList(),
            )
            val words = if (prefixed.sumOf { it.text.length } >= suffixed.sumOf { it.text.length }) prefixed else suffixed
            if (words.isEmpty()) return@mapNotNull null
            LyricLine(
                timeMs = minOf(lineStart, words.first().startMs),
                text = EnhancedLrc.decodeEntities(body.replace(WORD_TIME, "")).trim(),
                words = words,
                sungUntilMs = (lineStart + lineDuration).takeIf { lineDuration > 0 },
            )
        }.filter { it.text.isNotEmpty() }.sortedBy { it.timeMs }.toList()
        return rows.withInstrumentalGaps()
    }

    private fun timedRun(text: String, start: String, duration: String): TimedRun {
        val startMs = start.toLong()
        return TimedRun(startMs, startMs + duration.toLong(), EnhancedLrc.decodeEntities(text))
    }

    private fun lyricContent(raw: String): String = CONTENT.find(raw)?.groupValues?.get(1)
        ?.replace("&quot;", "\"")
        ?.replace("&apos;", "'")
        ?.replace("&lt;", "<")
        ?.replace("&gt;", ">")
        ?.replace("&amp;", "&")
        ?: raw
    }
