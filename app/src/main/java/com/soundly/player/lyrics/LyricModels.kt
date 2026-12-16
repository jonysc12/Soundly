package com.soundly.player.lyrics

/**
 * Modelos internos de los proveedores de letras (portados de BitChord).
 *
 * Se usan sólo dentro de este paquete: al salir se convierten a los modelos de
 * Soundly (`StructuredLyricLine`, `TimedWord`, ...) en [LyricsProviderMapper].
 */

/**
 * Una palabra de una línea con el tramo de la canción sobre el que se canta.
 *
 * Apple divide palabras largas en sílabas: la palabra sigue siendo la unidad que
 * se resalta ("e" y "nough" son una sola palabra en pantalla), por lo que
 * [startMs] es el inicio de la primera sílaba y [endMs] el final de la última.
 */
data class LyricWord(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val syllables: List<LyricSyllable> = emptyList(),
)

/**
 * Una pieza de [LyricWord] con su propio tiempo: los caracteres [startChar]
 * hasta [endChar] del texto de la palabra.
 */
data class LyricSyllable(
    val startMs: Long,
    val endMs: Long,
    val startChar: Int,
    val endChar: Int,
) {
    companion object {
        /**
         * Ordena las sílabas recolectadas por un parser a lo que espera el
         * consumidor: en orden, de punta a punta sin caracteres entre ellas y
         * cubriendo toda la palabra de [length] caracteres. Vacío cuando no hay
         * nada que dividir — una sílaba es simplemente la palabra.
         */
        fun normalized(parts: List<LyricSyllable>, length: Int): List<LyricSyllable> {
            val usable = parts
                .filter { it.endChar > it.startChar && it.startChar < length }
                .sortedBy { it.startChar }
            if (usable.size < 2) return emptyList()
            return usable.mapIndexed { index, part ->
                LyricSyllable(
                    startMs = part.startMs,
                    endMs = maxOf(part.startMs, part.endMs),
                    startChar = if (index == 0) 0 else part.startChar,
                    endChar = usable.getOrNull(index + 1)?.startChar ?: length,
                )
            }
        }
    }
}

/**
 * De qué lado del panel se canta una línea. Un dueto se escribe en TTML con un
 * `ttm:agent` por línea — ver [TtmlLyrics] y [lineAlignments].
 */
enum class LyricAlignment { Start, End }

/**
 * Una línea sincronizada. [timeMs] es cuándo empieza; un [text] vacío es un
 * tramo instrumental (el LRC los marca con una marca de tiempo desnuda).
 *
 * [words] sólo lo llenan los proveedores con tiempo por palabra.
 * [sungUntilMs] es el final propio de la línea cuando el proveedor lo indica.
 * [background] es la voz de respuesta ("x-bg" en TTML, o un paréntesis final).
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val sungUntilMs: Long? = null,
    val background: LyricLine? = null,
    val alignment: LyricAlignment = LyricAlignment.Start,
) {
    val isGap: Boolean get() = text.isEmpty()

    val isWordSynced: Boolean get() = words.isNotEmpty()

    /**
     * Si algo dijo realmente cuándo termina el canto, no sólo cuándo empieza.
     * Los tiempos por palabra lo llevan, y también [sungUntilMs].
     */
    val hasKnownEnd: Boolean get() = words.isNotEmpty() || sungUntilMs != null

    /** Cuándo termina la última palabra (o el final propio de la línea). */
    val endMs: Long
        get() {
            val lead = words.lastOrNull()?.endMs ?: sungUntilMs ?: timeMs
            return maxOf(lead, background?.endMs ?: lead)
        }
}

/**
 * Un tramo de texto con marca de tiempo tal como lo escribió el proveedor, con
 * su espaciado intacto: una palabra, o una sílaba de una. El espaciado es lo
 * único que dice dónde termina una palabra — ver [wordsFromRuns].
 */
internal class TimedRun(val startMs: Long, val endMs: Long, val raw: String)
