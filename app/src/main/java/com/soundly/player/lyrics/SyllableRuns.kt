package com.soundly.player.lyrics

/**
 * Pega [runs] en palabras, cada una conservando sus tramos como
 * [LyricSyllable]s.
 *
 * Todo formato que marca sílabas dice cuáles van juntas de la misma forma:
 * dejando el espacio fuera. Un tramo que ni termina en espacio ni va seguido de
 * uno que empiece con él es el principio de una palabra que continúa. Un tramo
 * vacío termina la palabra en curso.
 *
 * Han, kana y tailandés se escriben sin espacios, así que dejar el espacio fuera
 * no es una decisión sobre palabras: cada tramo queda como palabra propia.
 * [spacingIsExplicit] dice que el llamador reconstruyó el espaciado a partir de
 * un flag propio, así que incluso una línea que es una sola palabra partida se
 * cree.
 */
internal fun wordsFromRuns(runs: List<TimedRun>, spacingIsExplicit: Boolean = false): List<LyricWord> {
    val glue = spacingIsExplicit || runs.any { run -> run.raw.any(Char::isWhitespace) }

    val words = ArrayList<LyricWord>()
    val current = StringBuilder()
    val parts = ArrayList<LyricSyllable>()
    var start = 0L
    var end = 0L

    fun flush() {
        if (current.isNotEmpty()) {
            val text = current.toString()
            words += LyricWord(start, maxOf(start, end), text, LyricSyllable.normalized(parts, text.length))
        }
        current.setLength(0)
        parts.clear()
    }

    for (run in runs) {
        val content = run.raw.trim()
        if (content.isEmpty()) {
            flush()
            continue
        }
        val joins = glue && current.isNotEmpty() && !run.raw.first().isWhitespace() &&
            !current.last().isUnspacedScript() && !content.first().isUnspacedScript()
        if (!joins) flush()
        if (current.isEmpty()) {
            start = run.startMs
            end = run.startMs
        }
        val from = current.length
        current.append(content)
        val runEnd = maxOf(run.startMs, run.endMs)
        parts += LyricSyllable(run.startMs, runEnd, from, current.length)
        end = maxOf(end, runEnd)
        if (!glue || run.raw.last().isWhitespace()) flush()
    }
    flush()
    return words
}

/** Escrituras sin espacios entre palabras. */
private fun Char.isUnspacedScript(): Boolean =
    this in '\u3400'..'\u9FFF' || // Han
        this in '\u3040'..'\u30FF' || // hiragana y katakana
        this in '\u3000'..'\u303F' || // puntuación CJK
        this in '\uFF00'..'\uFFEF' || // formas de ancho completo
        this in '\u0E00'..'\u0E7F' // tailandés
