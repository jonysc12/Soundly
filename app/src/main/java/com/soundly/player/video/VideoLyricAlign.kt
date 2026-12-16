package com.soundly.player.video

import com.soundly.cloud.TimedCaption
import com.soundly.player.StructuredLyricLine
import kotlin.math.abs

/**
 * Dónde está la canción dentro de un videoclip distinto.
 *
 * Devuelve el desfase que hay que sumar a la posición de la canción para caer
 * en el vídeo (`vídeo = canción + desfase`). Un intro del videoclip sale
 * positivo. Null cuando los subtítulos no coinciden con las letras lo bastante
 * como para fiarse: mejor no mostrar el vídeo que mostrarlo corrido.
 */
fun videoOffsetMs(lines: List<StructuredLyricLine>, cues: List<TimedCaption>): Long? {
    val verses = lines.filter { it.text.isNotBlank() && it.endMs > it.startMs }
    if (verses.size < 4 || cues.size < 4) return null

    val deltas = ArrayList<Long>(verses.size)
    for (line in verses) {
        val words = tokens(line.text)
        if (words.isEmpty()) continue
        var bestScore = 0
        var bestStart = 0L
        for (cue in cues) {
            val score = overlap(words, tokens(cue.text))
            if (score > bestScore) {
                bestScore = score
                bestStart = cue.startMs
            }
        }
        if (bestScore >= 2 && bestScore * 2 >= words.size) {
            deltas.add(bestStart - line.startMs)
        }
    }
    if (deltas.size < 4 || deltas.size * 3 < verses.size) return null
    deltas.sort()
    val median = deltas[deltas.size / 2]
    val drift = deltas.map { abs(it - median) }.sorted()[deltas.size / 2]
    if (drift > 1_500L) return null
    return median
}

private fun tokens(text: String): List<String> =
    text.lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .split(' ')
        .filter { it.length >= 2 }

private fun overlap(verse: List<String>, cue: List<String>): Int {
    if (cue.isEmpty()) return 0
    val bag = cue.groupingBy { it }.eachCount().toMutableMap()
    var hits = 0
    for (word in verse) {
        val left = bag[word] ?: continue
        if (left <= 0) continue
        bag[word] = left - 1
        hits++
    }
    return hits
}
