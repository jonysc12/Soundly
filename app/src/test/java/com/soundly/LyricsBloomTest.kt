package com.soundly.ui.componentes.Lyrics_fullscreen

import com.soundly.player.TimedSyllable
import com.soundly.player.TimedWord
import com.soundly.player.lyrics.LyricsSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La matemática pura de la animación de letras, portada de BitChord
 * (`LyricLine.kt`). Nada aquí toca Compose ni red: es la lógica que decide
 * dónde está la frontera del barrido, cuánto sube cada palabra y qué palabras
 * sostenidas se animan letra a letra.
 */
class LyricsBloomTest {

    // ── buildLineText / needsLeadingGap ──

    @Test
    fun `las palabras se enlazan con espacios y la puntuacion se pega`() {
        val words = listOf(
            TimedWord("hola", 0, 400),
            TimedWord("mundo", 400, 900),
            TimedWord(",", 900, 950),
        )
        assertEquals("hola mundo,", buildLineText(words))
        // La puntuación no lleva espacio delante.
        assertFalse(needsLeadingGap(words, 2))
    }

    // ── wordLift: la elevación por palabra ──

    @Test
    fun `una palabra antes de cantarse no se eleva`() {
        val words = listOf(TimedWord(text = "golden", startMs = 1_000, endMs = 1_600))
        assertEquals(0f, wordLift(words, 0, 999L), 0.001f)
        assertEquals(0f, wordLift(words, 0, 0L), 0.001f)
    }

    @Test
    fun `la elevación llega a pleno al terminar la palabra`() {
        val words = listOf(TimedWord(text = "golden", startMs = 1_000, endMs = 1_600))
        // Al final de la palabra min(subiendo=1, cayendo=1) → su altura completa.
        val held = 600f // dentro de la ventana de subida
        val through = ((held - 150f) / (900f - 150f)).coerceIn(0f, 1f)
        val expectedHeight = 0.25f + 0.75f * (through * through * (3f - 2f * through))
        assertEquals(expectedHeight, wordLift(words, 0, 1_600L), 0.01f)
        assertEquals(0f, wordLift(words, 0, -10L), 0.001f)
    }

    @Test
    fun `una palabra cantada rapido sube menos que una sostenida`() {
        val quick = listOf(TimedWord(text = "sol", startMs = 0, endMs = 200))
        val heldLong = listOf(TimedWord(text = "sol", startMs = 0, endMs = 1_200))
        val quickPeak = wordLift(quick, 0, 200L)
        val longPeak = wordLift(heldLong, 0, 1_200L)
        assertTrue(quickPeak < longPeak)
        assertTrue(quickPeak <= 0.25f + 0.001f) // toca el suelo en lo muy corto
    }

    @Test
    fun `la palabra se asienta y cae a cero tras RISE_MS`() {
        val words = listOf(TimedWord(text = "golden", startMs = 1_000, endMs = 1_600))
        // RISE_MS = 700: pasados esos 700 ms ya no queda nada.
        assertEquals(0f, wordLift(words, 0, 1_600L + 701L), 0.01f)
        // A mitad de la caída sigue visible.
        assertTrue(wordLift(words, 0, 1_600L + 350L) > 0.3f)
    }

    @Test
    fun `una palabra con tiempos invalidos nunca se eleva`() {
        val words = listOf(TimedWord(text = "x", startMs = 500, endMs = 500))
        assertEquals(0f, wordLift(words, 0, 600L), 0.001f)
    }

    // ── revealedChars: el barrido por la línea ──

    @Test
    fun `sin silabas el barrido recorre la palabra linealmente`() {
        val words = listOf(TimedWord(text = "plata", startMs = 1_000, endMs = 2_000))
        assertEquals(0f, revealedChars("plata", words, 1_000L, 999L), 0.001f)
        assertEquals(2.5f, revealedChars("plata", words, 1_000L, 1_500L), 0.05f)
        assertEquals(5f, revealedChars("plata", words, 1_000L, 2_000L), 0.001f)
    }

    @Test
    fun `con silabas la frontera sigue el tramo activo`() {
        val word = TimedWord(
            text = "golden",
            startMs = 1_000,
            endMs = 2_000,
            syllables = listOf(
                TimedSyllable(startMs = 1_000, endMs = 1_400, startChar = 0, endChar = 4),
                TimedSyllable(startMs = 1_400, endMs = 2_000, startChar = 4, endChar = 6),
            ),
        )
        val words = listOf(word)
        // A mitad de "gold" (4 chars): la mitad de ellos.
        assertEquals(2f, revealedChars("golden", words, 1_000L, 1_200L), 0.05f)
        // Dentro de "en": 4 + la mitad de 2.
        assertEquals(5f, revealedChars("golden", words, 1_000L, 1_700L), 0.05f)
        // Tras el final de la última: toda la palabra.
        assertEquals(6f, revealedChars("golden", words, 1_000L, 2_000L), 0.001f)
    }

    @Test
    fun `el hueco entre palabras se llena durante la pausa`() {
        val words = listOf(
            TimedWord(text = "oh", startMs = 0, endMs = 500),
            TimedWord(text = "no", startMs = 1_000, endMs = 2_000),
        )
        val text = buildLineText(words) // "oh no"
        // A mitad de la pausa (750): desde el final de "oh" (char 2) hacia el
        // inicio de "no" (char 3), por la mitad → 2.5. La luz avanza en silencio.
        assertEquals(2.5f, revealedChars(text, words, 0L, 750L), 0.05f)
        // Justo cuando arranca "no": frontera en su primera letra.
        assertEquals(3f, revealedChars(text, words, 0L, 1_000L), 0.05f)
    }

    // ── wordSpans / sweepSpans ──

    @Test
    fun `las apariciones repetidas se alinean con su propia posicion`() {
        val words = listOf(
            TimedWord("no", 0, 200),
            TimedWord("no", 200, 400),
        )
        val text = "no no"
        val spans = wordSpans(text, words)
        assertEquals(0 until 2, spans[0])
        assertEquals(3 until 5, spans[1])
    }

    @Test
    fun `sin silabas el barrido cruza la palabra entera de una vez`() {
        val words = listOf(TimedWord("plata", 0, 500))
        val spans = wordSpans("plata", words)
        assertEquals(listOf(0 until 5), sweepSpans(words, spans))
    }

    // ── canGrow / growingWords: palabras sostenidas ──

    @Test
    fun `una nota corta no se anima letra a letra`() {
        assertFalse(canGrow(TimedWord("a", 0, 500)))
        assertFalse(canGrow(TimedWord("hey", 0, 500)))
    }

    @Test
    fun `una nota sostenida lo bastante si se anima`() {
        assertTrue(canGrow(TimedWord("a", 0, 1_200)))
        assertTrue(canGrow(TimedWord("oh", 0, 1_400)))
        assertTrue(canGrow(TimedWord("gold", 0, 1_100)))
    }

    @Test
    fun `las palabras con guion o de escritura de bloque no crecen`() {
        assertFalse(canGrow(TimedWord("oh-no", 0, 3_000)))
        assertFalse(canGrow(TimedWord("\u4e00\u4e8c", 0, 3_000)))
    }

    @Test
    fun `growingWords conserva el indice de cada palabra sostenida`() {
        val words = listOf(
            TimedWord("a", 0, 400),
            TimedWord("oh", 400, 2_000),
        )
        val growing = growingWords(words)
        assertEquals(1, growing.size)
        assertEquals(1, growing.single().index)
    }

    // ── GrowingWord.sampleInto / CharGrowth ──

    @Test
    fun `una letra arranca en reposo y se hincha con el tiempo`() {
        val word = TimedWord("oh", 0, 2_000)
        val growing = GrowingWord(1, word)
        val growth = CharGrowth()

        growing.sampleInto(0, 0L, growth)
        assertEquals(1f, growth.scale, 0.001f)
        assertEquals(0f, growth.bloom, 0.001f)

        growing.sampleInto(0, 1_000L, growth)
        assertTrue("la letra se hincha: ${growth.scale}", growth.scale > 1f)
        assertTrue("la letra sube: ${growth.rise}", growth.rise > 0f)
        assertTrue("la letra florece: ${growth.bloom}", growth.bloom > 0f)
    }

    @Test
    fun `las letras del movimiento viajan escalonadas por la palabra`() {
        val word = TimedWord("oh", 0, 2_000)
        val growing = GrowingWord(1, word)
        val first = CharGrowth()
        val second = CharGrowth()

        growing.sampleInto(0, 900L, first)
        growing.sampleInto(1, 900L, second)
        // La segunda letra va por detrás de la primera en la misma palabra.
        assertTrue(second.rise <= first.rise)
    }

    @Test
    fun `restsAtMs marca cuando la ultima letra ya se asento`() {
        val word = TimedWord("oh", 0, 2_000)
        val growing = GrowingWord(1, word)
        // (chars-1)*STAGGER + SPAN = 0.09 + 1.5 = 1.59 de la duración.
        assertEquals((2_000 * 1.59f).toLong(), growing.restsAtMs)
    }

    // ── isLifted / ventana de animación ──

    @Test
    fun `una linea no se eleva antes de empezar ni tras asentarse`() {
        val words = listOf(TimedWord("hola", 1_000, 1_500))
        assertFalse(isLifted(words, emptyList(), 1_000L))
        assertTrue(isLifted(words, emptyList(), 1_100L))
        // 1500 + RISE_MS(700) = 2200, a partir de ahí ya nada se mueve.
        assertFalse(isLifted(words, emptyList(), 2_200L))
    }

    @Test
    fun `la ventana de animación abarca barrido, elevación y asentado`() {
        val words = listOf(TimedWord("plata", 1_000, 2_000))
        assertEquals(1_000L, animatesFromMs(1_000L, words))
        // max(fin de línea, fin de palabra + RISE_MS) = max(2000, 2700).
        assertEquals(2_700L, animatesUntilMs(2_000L, words, emptyList()))
    }

    @Test
    fun `la ventana se estira hasta donde descansa una palabra sostenida`() {
        val words = listOf(TimedWord("oh", 0, 2_000))
        val growing = growingWords(words)
        val until = animatesUntilMs(2_000L, words, growing)
        assertTrue(until >= growing.single().restsAtMs)
    }

    // ── LyricsSource.ordered: el orden guardado con la build al día ──

    @Test
    fun `el orden guardado se conserva y la build completa se rellena`() {
        // Alguien eligió que Genius fuera el primero, por encima de LRCLIB.
        val result = LyricsSource.ordered(listOf(LyricsSource.GENIUS, LyricsSource.LRCLIB))

        assertEquals(LyricsSource.offered.size, result.size)
        assertEquals(result.size, result.distinct().size)
        assertTrue(result.containsAll(LyricsSource.offered))
        // El orden elegido manda: GENIUS delante de LRCLIB, aunque en la
        // declaración de la fuente sea al revés.
        assertTrue(result.indexOf(LyricsSource.GENIUS) < result.indexOf(LyricsSource.LRCLIB))
    }

    @Test
    fun `las fuentes ocultas nunca entran en el orden`() {
        val result = LyricsSource.ordered(emptyList())
        assertFalse(result.contains(LyricsSource.SIMP_MUSIC))
        assertFalse(result.contains(LyricsSource.MEGALOBIZ))
        assertFalse(result.contains(LyricsSource.YOUTUBE_TRANSCRIPT))
        // Y por defecto están todas las visibles.
        assertEquals(LyricsSource.offered, result)
    }

    @Test
    fun `una fuente nueva se inserta tras la declarada antes que ella`() {
        // Sólo la primera de la lista guardada: lo demás es build nueva.
        val result = LyricsSource.ordered(listOf(LyricsSource.LRC_RED))
        assertEquals(LyricsSource.offered.size, result.size)
        // BINI_LYRICS se declara justo detrás de LRC_RED, así que a pesar de
        // no estar en lo guardado, aterriza en su sitio y no al final.
        assertEquals(LyricsSource.LRC_RED, result.first())
        assertEquals(LyricsSource.BINI_LYRICS, result[1])
    }
}
