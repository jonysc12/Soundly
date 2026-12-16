package com.soundly.player.lyrics

/** Los silencios instrumentales más cortos no merecen partir la línea. */
internal const val MIN_GAP_MS = 4_000L

/**
 * Marca los tramos instrumentales con líneas vacías, igual que un LRC los marca
 * con una marca de tiempo desnuda.
 *
 * Un silencio sólo se dibuja donde la línea anterior dice cuándo terminó su
 * canto — ver [LyricLine.hasKnownEnd]. Con eso, la nota aparece en el momento en
 * que termina la voz en vez de varios segundos después, cuando ya tocaba la
 * línea siguiente, que es toda la ventaja sobre la adivinanza marca-a-marca de
 * [LrcLib.parseLrc]. Sin ese fin no hay con qué medir el silencio: la distancia
 * a la marca siguiente es el propio hueco de la línea, y tomar eso por un
 * silencio pondría una nota tras cada línea de una fuente sincronizada por línea.
 */
internal fun List<LyricLine>.withInstrumentalGaps(): List<LyricLine> {
    if (isEmpty()) return this
    val out = ArrayList<LyricLine>(size + 4)
    // Nada representa la intro, así que se le da su propio silencio.
    if (first().timeMs >= MIN_GAP_MS) out += LyricLine(0L, "")
    forEachIndexed { index, line ->
        out += line
        val next = getOrNull(index + 1) ?: return@forEachIndexed
        if (!line.hasKnownEnd) return@forEachIndexed
        val silence = next.timeMs - line.endMs
        // Un marcador que comparte la marca de su línea nunca se alcanzaría: el
        // cursor toma la última línea cuya marca ya pasó, así que la nota se
        // quedaría encima de la línea a la que pertenece y las palabras nunca se
        // encenderían.
        if (silence >= MIN_GAP_MS && line.endMs > line.timeMs) out += LyricLine(line.endMs, "")
    }
    return out
}
