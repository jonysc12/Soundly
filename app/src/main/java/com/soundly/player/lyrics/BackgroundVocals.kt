package com.soundly.player.lyrics

/**
 * Saca la voz de respuesta de una línea y la cuelga debajo, como
 * [LyricLine.background].
 *
 * Sólo el TTML de Apple dice estructuralmente qué tramos son la voz de fondo
 * (`ttm:role="x-bg"`, leído en [TtmlLyrics]). Los demás proveedores — LyricsPlus,
 * el rich sync de SimpMusic, LRCLIB — lo escriben como paréntesis al final:
 *
 * ```
 * I'm foolishly patient (Foolishly patient)
 * ```
 *
 * Las palabras dentro se cantan *sobre* la línea siguiente, así que el cursor
 * pasaba con el paréntesis a medio barrer. Separado, conserva sus tiempos y se
 * dibuja debajo de la voz principal.
 */
fun List<LyricLine>.withBackgroundVocals(): List<LyricLine> =
    map { it.splitTrailingBracket() }

private fun LyricLine.splitTrailingBracket(): LyricLine {
    // Una fuente que ya marcó su propia voz de fondo ha dicho todo lo que
    // adivinar por puntuación podría, y mejor.
    if (background != null || isGap) return this

    val open = bracketStart(text) ?: return this
    val lead = text.substring(0, open).trimEnd()
    val backing = text.substring(open).trim()
    if (lead.isEmpty() || !backing.any { it.isLetterOrDigit() }) return this

    if (words.isEmpty()) {
        // Sincronizada por línea: no hay tiempo que dividir, así que las dos
        // mitades comparten la marca de la línea y simplemente se apilan.
        return copy(
            text = lead,
            background = LyricLine(timeMs, backing, sungUntilMs = sungUntilMs),
        )
    }

    // [text] es las palabras unidas por espacios simples en todos los parsers
    // con tiempo por palabra, así que el desplazamiento del paréntesis es un
    // límite de palabra — salvo que abra a mitad de palabra ("wait(ing)").
    val split = words.indexOfFirstStartingAt(open) ?: return this
    if (split <= 0) return this

    val backingWords = words.drop(split)
    return copy(
        text = lead,
        words = words.take(split),
        background = LyricLine(
            timeMs = backingWords.first().startMs,
            text = backing,
            words = backingWords,
        ),
    )
}

/**
 * Índice de la palabra que empieza en el carácter [offset] del texto unido, o
 * null si ninguna palabra empieza ahí.
 */
private fun List<LyricWord>.indexOfFirstStartingAt(offset: Int): Int? {
    var at = 0
    forEachIndexed { index, word ->
        if (at == offset) return index
        if (at > offset) return null
        // El espacio que une esta palabra con la siguiente.
        at += word.text.length + 1
    }
    return null
}

/**
 * Dónde abre el paréntesis que cierra la línea, o null si la línea no termina
 * en uno. Se recorre desde el final contando profundidad, para que un paréntesis
 * anidado no parta la línea por el par interno.
 */
private fun bracketStart(text: String): Int? {
    if (!text.endsWith(')')) return null
    var depth = 0
    for (index in text.indices.reversed()) {
        when (text[index]) {
            ')' -> depth++
            '(' -> {
                depth--
                if (depth == 0) return index.takeIf { it > 0 }
            }
        }
    }
    return null
}
