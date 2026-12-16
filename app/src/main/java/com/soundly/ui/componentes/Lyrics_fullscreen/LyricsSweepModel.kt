package com.soundly.ui.componentes.Lyrics_fullscreen

import com.soundly.player.TimedWord

/**
 * Port exacto del modelo de animación de BitChord.
 *
 * Fuente autoritativa:
 * `.bitchord-ref/shared/src/jvmSharedMain/kotlin/com/music/bitchord/data/lyrics/LyricLine.kt`
 *
 * Aquí sólo hay matemática pura: el barrido revela caracteres fraccionarios, la
 * elevación se corta por palabra, y una palabra sostenida lo bastante se anima
 * letra a letra. Nada de Compose, para poder probarlo.
 *
 * Funciones en lugar de propiedades: en Soundly el texto que se dibuja no es
 * `StructuredLyricLine.text` (que puede traer las etiquetas `<mm:ss.xx>` del
 * LRC enriquecido), sino `buildLineText(words)`. Pasar el texto explícitamente
 * mantiene los índices de carácter alineados con lo que se mide.
 */

// ==========================
// Texto de la línea
// ==========================

internal fun buildLineText(words: List<TimedWord>): String {
    val builder = StringBuilder()
    words.forEachIndexed { index, word ->
        if (needsLeadingGap(words, index)) builder.append(' ')
        builder.append(word.text)
    }
    return builder.toString()
}

internal fun needsLeadingGap(words: List<TimedWord>, index: Int): Boolean {
    if (index <= 0) return false
    val current = words[index].text
    if (current.all { !it.isLetterOrDigit() }) return false
    val previous = words[index - 1].text
    return previous.any { it.isLetterOrDigit() || it == '"' || it == '\'' }
}

// ==========================
// Barrido
// ==========================

/** Cuántos caracteres de la palabra se han cantado en [positionMs], en fracción. */
internal fun TimedWord.charsSungAt(positionMs: Long): Float {
    if (positionMs <= startMs) return 0f
    if (positionMs >= endMs) return text.length.toFloat()
    if (syllables.isEmpty()) {
        val span = (endMs - startMs).coerceAtLeast(1L)
        return (positionMs - startMs).toFloat() / span * text.length
    }
    for (syllable in syllables) {
        if (positionMs < syllable.startMs) return syllable.startChar.toFloat()
        if (positionMs < syllable.endMs) {
            val span = (syllable.endMs - syllable.startMs).coerceAtLeast(1L)
            val through = (positionMs - syllable.startMs).toFloat() / span
            return syllable.startChar + through * (syllable.endChar - syllable.startChar)
        }
    }
    return text.length.toFloat()
}

/**
 * Dónde cae cada palabra dentro de [text], como rangos de caracteres. Se
 * recorre desde donde acabó la anterior en vez de buscar desde el principio,
 * así una palabra repetida en la línea se alinea con su propia aparición.
 */
internal fun wordSpans(text: String, words: List<TimedWord>): List<IntRange> {
    var offset = 0
    return words.map { word ->
        val start = text.indexOf(word.text, offset).takeIf { it >= 0 } ?: offset
        val end = start + word.text.length
        offset = end
        start until end
    }
}

/**
 * Dónde cae cada tramo con tiempo propio: las sílabas donde la fuente las
 * separó, la palabra entera donde no. El barrido cruza cada uno a su ritmo.
 */
internal fun sweepSpans(words: List<TimedWord>, spans: List<IntRange>): List<IntRange> =
    words.flatMapIndexed { index, word ->
        val span = spans[index]
        if (word.syllables.isEmpty()) {
            listOf(span)
        } else {
            word.syllables.map { (span.first + it.startChar) until (span.first + it.endChar) }
        }
    }

/**
 * Cuánto ha avanzado el canto por la línea, 0..1, como índice fraccionario en
 * [text]. El hueco entre dos palabras se reparte en la pausa entre ellas, así
 * el brillo sigue avanzando en vez de quedarse parado en la última letra.
 */
internal fun revealedChars(
    text: String,
    words: List<TimedWord>,
    lineStartMs: Long,
    positionMs: Long,
): Float {
    if (words.isEmpty()) return if (positionMs >= lineStartMs) text.length.toFloat() else 0f
    var offset = 0
    words.forEachIndexed { index, word ->
        val start = text.indexOf(word.text, offset).takeIf { it >= 0 } ?: offset
        val end = start + word.text.length
        if (positionMs < word.startMs) return start.toFloat()
        if (positionMs < word.endMs) return start + word.charsSungAt(positionMs)
        val next = words.getOrNull(index + 1)
        if (next != null && positionMs < next.startMs) {
            val gapStart = text.indexOf(next.text, end).takeIf { it >= 0 } ?: end
            val pause = (next.startMs - word.endMs).coerceAtLeast(1L)
            val through = (positionMs - word.endMs).toFloat() / pause
            return end + through * (gapStart - end)
        }
        offset = end
    }
    return text.length.toFloat()
}

// ==========================
// Elevación
// ==========================

/** Ease in/out por los extremos, para que la elevación no tenga esquinas. */
internal fun smooth(fraction: Float): Float = fraction * fraction * (3f - 2f * fraction)

/**
 * Cuánto sube una palabra, como fracción de la elevación completa, según lo que
 * se sostiene: una palabra cantada en [LIFT_QUICK_MS] o menos apenas se mueve
 * ([LIFT_FLOOR]); una sostenida [LIFT_HELD_MS] o más sube del todo.
 */
private fun liftHeight(word: TimedWord): Float {
    if (word.endMs <= word.startMs) return 0f
    val held = (word.endMs - word.startMs).toFloat()
    val through = ((held - LIFT_QUICK_MS) / (LIFT_HELD_MS - LIFT_QUICK_MS)).coerceIn(0f, 1f)
    return LIFT_FLOOR + (1f - LIFT_FLOOR) * smooth(through)
}

/**
 * Cuánto ha subido la palabra [index] en [positionMs], 0..1. Sube a lo largo de
 * su propia duración (así una palabra rápida sube poco y rápido) y se asienta
 * de vuelta a lo largo de [RISE_MS] desde su final.
 */
internal fun wordLift(words: List<TimedWord>, index: Int, positionMs: Long): Float {
    val word = words.getOrNull(index) ?: return 0f
    val riseMs = (word.endMs - word.startMs).toFloat().coerceIn(RISE_MIN_MS, RISE_MS)
    val rising = ((positionMs - word.startMs) / riseMs).coerceIn(0f, 1f)
    val falling = (1f - (positionMs - word.endMs) / RISE_MS).coerceIn(0f, 1f)
    return liftHeight(word) * smooth(minOf(rising, falling))
}

/**
 * Cuánto queda de la elevación de una palabra en [positionMs]: entera mientras
 * se canta, cayendo a 0 a lo largo de [RISE_MS] una vez pasada. Se separa de
 * [wordLift] porque una palabra animada letra a letra tiene su propia subida
 * pero baja igual que todas; son la misma caída.
 */
internal fun wordFall(words: List<TimedWord>, index: Int, positionMs: Long): Float {
    val word = words.getOrNull(index) ?: return 0f
    val falling = (1f - (positionMs - word.endMs) / RISE_MS).coerceIn(0f, 1f)
    return liftHeight(word) * smooth(falling)
}

/**
 * Si algo de la línea está fuera del suelo en [positionMs]. Dos comparaciones,
 * para que las líneas que no se cantan lo resuelvan sin recorrer sus palabras.
 */
internal fun isLifted(words: List<TimedWord>, growing: List<GrowingWord>, positionMs: Long): Boolean {
    val first = words.firstOrNull() ?: return false
    if (positionMs <= first.startMs) return false
    return positionMs < words.last().endMs + RISE_MS || isGrowing(growing, positionMs)
}

// ==========================
// Ventana de animación
// ==========================

/** Desde cuándo algo de esta línea se mueve. */
internal fun animatesFromMs(lineStartMs: Long, words: List<TimedWord>): Long =
    minOf(lineStartMs, words.firstOrNull()?.startMs ?: lineStartMs)

/**
 * Hasta cuándo algo de esta línea se mueve: el barrido, la elevación y su
 * asentado, y el movimiento de una palabra sostenida. Fuera de esa ventana la
 * línea se dibuja igual en cada fotograma.
 */
internal fun animatesUntilMs(
    lineEndMs: Long,
    words: List<TimedWord>,
    growing: List<GrowingWord>,
): Long {
    val settled = words.lastOrNull()?.let { it.endMs + RISE_MS.toLong() } ?: lineEndMs
    val grown = growing.maxOfOrNull { it.restsAtMs } ?: Long.MIN_VALUE
    return maxOf(lineEndMs, settled, grown)
}

// ==========================
// Palabras sostenidas (letra a letra)
// ==========================

/**
 * Si esta palabra se sostiene lo bastante — y es lo bastante corta — para
 * animarse letra a letra.
 *
 * Los umbrales son más exigentes en palabras cortas de lo que la duración sola
 * sugeriría: una de dos letras sostenida un segundo es una nota larga, mientras
 * que una de siete letras sostenida ese mismo segundo sólo está siendo cantada
 * a ritmo normal, y sólo la primera tiene algo que mostrar.
 *
 * Los sistemas de escritura cuyas letras no se disponen en fila de forma
 * independiente se dejan en paz: han, kana y hangul dibujan bloques, y los
 * sistemas de derecha a izquierda se unen, así que mover una letra de una
 * palabra se desarmaría en vez de hincharse. Una palabra con guion son en
 * realidad dos y se rompería en el guion.
 */
internal fun canGrow(word: TimedWord): Boolean {
    val length = word.text.length
    if (length == 0 || length > GROW_MAX_CHARS) return false
    if ('-' in word.text || word.text.any { it.isBlockScript() || it.isJoinedScript() }) return false
    val held = word.endMs - word.startMs
    return when {
        length == 1 -> held >= GROW_MIN_SOLO_MS
        length <= 3 -> held >= GROW_MIN_SHORT_MS + (length - 2) * GROW_SHORT_STEP_MS
        length == 4 -> held >= GROW_MIN_FOUR_MS
        else -> held >= GROW_MIN_LONG_MS && held >= length * GROW_MS_PER_CHAR
    }
}

/** Las palabras de la línea sostenidas lo bastante para animarse letra a letra. */
internal fun growingWords(words: List<TimedWord>): List<GrowingWord> =
    words.mapIndexedNotNull { index, word ->
        if (canGrow(word)) GrowingWord(index, word) else null
    }

/** Si alguna palabra de la línea está en vuelo en [positionMs]. */
internal fun isGrowing(growing: List<GrowingWord>, positionMs: Long): Boolean =
    growing.any { positionMs >= it.startMs && positionMs <= it.restsAtMs }

/**
 * Cuánto del movimiento se le quita a las últimas letras de una palabra. Una
 * palabra larga es mucha letra por la que pasar una onda, y una sostenida justo
 * lo suficiente no tiene sitio para onda alguna, así que se amortigua entera
 * hacia un único latido.
 */
private fun decayRate(length: Int, heldMs: Float): Float {
    val long = length > GROW_DECAY_LONG_CHARS
    val quick = heldMs < GROW_DECAY_QUICK_MS
    if (!long && !quick) return 0f
    var strength = 0f
    if (long) {
        strength += minOf((length - GROW_DECAY_LONG_CHARS) / 5f, 1f) * GROW_DECAY_LONG
    }
    if (quick) {
        val short = maxOf(0f, 1f - (heldMs - GROW_DECAY_QUICK_FLOOR_MS) / 400f)
        strength += short * if (length > 3) GROW_DECAY_QUICK else GROW_DECAY_QUICK_TINY
    }
    return minOf(strength, GROW_DECAY_MAX)
}

private fun Char.isBlockScript(): Boolean =
    this in '\u4e00'..'\u9fff' || this in '\u3040'..'\u309f' ||
        this in '\u30a0'..'\u30ff' || this in '\uac00'..'\ud7af'

private fun Char.isJoinedScript(): Boolean = this in '\u0590'..'\u08ff'

/**
 * Una palabra sostenida lo bastante para animarse letra a letra.
 *
 * Cada letra recorre el mismo movimiento de tres tiempos — hincharse y avanzar,
 * aguantar, y asentarse en la pequeña elevación que lleva toda palabra cantada
 * — pero cada una arranca [GROW_STAGGER] de la duración de la palabra después
 * de la anterior, así el movimiento viaja por la palabra en vez de pulsar toda
 * a la vez.
 *
 * Los picos también cambian letra a letra: las últimas de una palabra larga, y
 * todas las de una que sólo llega al mínimo, se mueven e iluminan menos.
 *
 * Los picos se calculan aquí porque sólo dependen de la palabra — su longitud y
 * cuánto se sostiene — mientras el fotograma sólo pregunta dónde va una letra.
 */
internal class GrowingWord(
    /** Cuál de las palabras de la línea es. */
    val index: Int,
    word: TimedWord,
) {
    val startMs: Long = word.startMs
    val endMs: Long = word.endMs

    private val chars: Int = word.text.length
    private val scalePeak = FloatArray(chars)
    private val shiftPeak = FloatArray(chars)
    private val risePeak = FloatArray(chars)
    private val bloomPeak = FloatArray(chars)

    /** Cuándo la última letra ha terminado de moverse y sólo está elevada. */
    val restsAtMs: Long

    init {
        val held = (endMs - startMs).coerceAtLeast(1L).toFloat()
        // Cuánto del tratamiento completo ha ganado esta palabra. Al cubo, así
        // la diferencia entre una sostenida un segundo y otra tres es casi todo
        // el rango y todo lo que baja de un segundo es apenas nada.
        val earned = ((held - GROW_RAMP_MIN_MS) / (GROW_RAMP_MAX_MS - GROW_RAMP_MIN_MS))
            .coerceIn(0f, 1f)
            .let { it * it * it }
        val decay = decayRate(chars, held)
        val bloomPace = minOf(GROW_BLOOM_PACE_MAX, held / GROW_BLOOM_PACE_MS)
        val bloomSpread = when {
            chars <= 3 -> GROW_BLOOM_SHORT
            chars >= 6 -> GROW_BLOOM_LONG
            else -> 1f
        }
        val base = if (chars <= 3) GROW_BASE_SHORT else GROW_BASE_LONG
        val liftPace = (held / GROW_LIFT_PACE_MS).coerceIn(GROW_LIFT_FLOOR, 1f)

        for (i in 0 until chars) {
            val place = if (chars > 1) i.toFloat() / (chars - 1) else 0f
            val reach = earned * (1f - place * decay)
            val scale = 1f + base + reach * GROW_SCALE_RANGE
            scalePeak[i] = scale * GROW_SCALE_TRIM
            bloomPeak[i] = (GROW_BLOOM_FLOOR + reach * GROW_BLOOM_RANGE) * bloomPace * bloomSpread
            // La elevación se lee del hinchazón en vez de fijarse sola: una
            // letra que crece más sube más, que es lo que hace que las dos se
            // lean como un solo movimiento.
            risePeak[i] = ((scale - 1f) / GROW_SCALE_CEILING) * liftPace
            // Las letras se inclinan alejándose del centro de la palabra
            // mientras se hincha, así se abre hacia fuera en vez de deslizarse
            // todas hacia el mismo lado.
            val centre = (i + 0.5f) / chars
            shiftPeak[i] = (centre - 0.5f) * 2f * (scale - 1f) * GROW_SHIFT_EM * GROW_SCALE_TRIM
        }

        val last = (chars - 1).coerceAtLeast(0) * GROW_STAGGER + GROW_SPAN
        restsAtMs = startMs + (held * last).toLong()
    }

    /**
     * Dónde ha llegado la letra [charIndex] en [positionMs], escrito en [into]
     * en vez de devuelto: esto corre por cada letra en cada fotograma, tres
     * veces — copia apagada, copia encendida y bloom.
     */
    fun sampleInto(charIndex: Int, positionMs: Long, into: CharGrowth) {
        val span = (endMs - startMs).coerceAtLeast(1L).toFloat()
        val elapsed = positionMs - startMs - charIndex * span * GROW_STAGGER
        val phase = (elapsed / (span * GROW_SPAN)).coerceIn(0f, 1f)
        val peakScale = scalePeak[charIndex]
        when {
            phase < GROW_IN -> {
                val t = smooth(phase / GROW_IN)
                into.scale = 1f + (peakScale - 1f) * t
                into.shift = shiftPeak[charIndex] * t
                into.rise = risePeak[charIndex] * t
                into.bloom = bloomPeak[charIndex] * t
            }
            phase < GROW_HOLD -> {
                into.scale = peakScale
                into.shift = shiftPeak[charIndex]
                into.rise = risePeak[charIndex]
                into.bloom = bloomPeak[charIndex]
            }
            phase < GROW_OUT -> {
                val t = smooth((phase - GROW_HOLD) / (GROW_OUT - GROW_HOLD))
                into.scale = peakScale + (1f - peakScale) * t
                into.shift = shiftPeak[charIndex] * (1f - t)
                into.rise = risePeak[charIndex] + (GROW_REST - risePeak[charIndex]) * t
                into.bloom = bloomPeak[charIndex] * (1f - t)
            }
            else -> {
                into.scale = 1f
                into.shift = 0f
                into.rise = GROW_REST
                into.bloom = 0f
            }
        }
    }
}

/** Dónde va una letra de [GrowingWord]; lo rellena [GrowingWord.sampleInto]. */
internal class CharGrowth {
    /** Hinchazón, alrededor del centro de la propia letra. 1 es la letra tal cual. */
    var scale: Float = 1f

    /** Inclinación alejándose del centro de la palabra, en ems. */
    var shift: Float = 0f

    /** Elevación, en múltiplos de la subida normal de una palabra cantada. */
    var rise: Float = 0f

    /** Bloom, 0..1, en su pico a mitad de subida y no en la cima. */
    var bloom: Float = 0f
}

// ==========================
// Constantes — copiadas tal cual de BitChord
// ==========================

/** Cuánto tarda una palabra en subir, y en asentarse una vez pasada. */
private const val RISE_MS = 700f

/** Lo más rápido que sube una palabra: una sílaba de 90 ms subiendo es un tic. */
private const val RISE_MIN_MS = 250f

private const val LIFT_QUICK_MS = 150f
private const val LIFT_HELD_MS = 900f
private const val LIFT_FLOOR = 0.25f

/** Palabra más larga por la que merece la pena pasar una onda. */
private const val GROW_MAX_CHARS = 7

/** Cuánto hay que sostener una palabra de cada longitud para que califique. */
private const val GROW_MIN_SOLO_MS = 1_100L
private const val GROW_MIN_SHORT_MS = 1_360L
private const val GROW_SHORT_STEP_MS = 140L
private const val GROW_MIN_FOUR_MS = 1_050L
private const val GROW_MIN_LONG_MS = 900L
private const val GROW_MS_PER_CHAR = 200L

private const val GROW_DECAY_LONG_CHARS = 5
private const val GROW_DECAY_QUICK_MS = 1_200f
private const val GROW_DECAY_QUICK_FLOOR_MS = 800f
private const val GROW_DECAY_LONG = 0.4f
private const val GROW_DECAY_QUICK = 0.3f
private const val GROW_DECAY_QUICK_TINY = 0.1f
private const val GROW_DECAY_MAX = 0.7f

/** Cada letra arranca esto — de la duración de la palabra — tras la anterior. */
private const val GROW_STAGGER = 0.09f

/** El movimiento entero dura la mitad más que la palabra sostenida. */
private const val GROW_SPAN = 1.5f

/** Sube hasta [GROW_IN], aguanta hasta [GROW_HOLD], asentada en [GROW_OUT]. */
private const val GROW_IN = 0.25f
private const val GROW_HOLD = 0.30f
private const val GROW_OUT = 0.75f

/** Donde se posa una letra: la misma elevación que lleva toda palabra cantada. */
private const val GROW_REST = 1f

/** La ventana en la que sostener más gana más tratamiento. */
private const val GROW_RAMP_MIN_MS = 400f
private const val GROW_RAMP_MAX_MS = 3_000f

/** Hinchazón que recibe toda letra que califica, y lo que añade la duración. */
private const val GROW_BASE_SHORT = 0.05f
private const val GROW_BASE_LONG = 0.04f
private const val GROW_SCALE_RANGE = 0.08f

/** Lo máximo que se hincha una letra, de donde [GrowingWord] lee la elevación. */
private const val GROW_SCALE_CEILING = 0.1f

/** Se le quita al hinchazón para que se quede justo por debajo del techo. */
private const val GROW_SCALE_TRIM = 0.98f

/** Inclinación, como fracción del tamaño de fuente a plena hinchazón. */
private const val GROW_SHIFT_EM = 25f / 34f

/** El suelo del bloom, y lo que le añade la duración. */
private const val GROW_BLOOM_FLOOR = 0.35f
private const val GROW_BLOOM_RANGE = 0.45f
private const val GROW_BLOOM_PACE_MS = 1_500f
private const val GROW_BLOOM_PACE_MAX = 1.1f
private const val GROW_BLOOM_SHORT = 0.85f
private const val GROW_BLOOM_LONG = 1.1f

/** Una palabra sostenida esto sube todo lo que va a subir. */
private const val GROW_LIFT_PACE_MS = 2_000f
private const val GROW_LIFT_FLOOR = 0.3f
