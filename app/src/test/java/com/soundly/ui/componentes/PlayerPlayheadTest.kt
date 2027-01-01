package com.soundly.ui.componentes

import com.soundly.player.PlayerUiState
import com.soundly.player.StructuredLyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.random.Random

class PlayerPlayheadTest {

    @Test
    fun `la fraccion no se sale de rango ni divide entre cero`() {
        assertEquals(0f, playheadFraction(5_000L, 0L), 0f)
        assertEquals(0f, playheadFraction(5_000L, -1L), 0f)
        assertEquals(0f, playheadFraction(-20L, 1_000L), 0f)
        assertEquals(0.25f, playheadFraction(250L, 1_000L), 1e-6f)
        assertEquals(1f, playheadFraction(1_400L, 1_000L), 0f)
    }

    @Test
    fun `avanzar la cancion no cambia el estado que recibe el reproductor`() {
        val state = PlayerUiState(currentSongId = 7L, title = "Tema", durationMs = 200_000L, positionMs = 1_000L)
        assertEquals(
            state.forPlayer(),
            state.copy(positionMs = 90_000L, bufferedPositionMs = 120_000L, crossmixProgress = 0.4f).forPlayer(),
        )
    }

    @Test
    fun `lo que si se ve sigue llegando al reproductor`() {
        val state = PlayerUiState(currentSongId = 7L, title = "Tema", durationMs = 200_000L)
        assertNotEquals(state.forPlayer(), state.copy(isPlaying = true).forPlayer())
        assertNotEquals(state.forPlayer(), state.copy(title = "Otro").forPlayer())
        assertNotEquals(state.forPlayer(), state.copy(durationMs = 180_000L).forPlayer())
        assertNotEquals(state.forPlayer(), state.copy(vocalLevel = 0.5f).forPlayer())
        assertNotEquals(state.forPlayer(), state.copy(isMixing = true).forPlayer())
    }

    @Test
    fun `las filas activas son las mismas que daba el filtro original`() {
        val random = Random(20_261_223)
        repeat(400) {
            var start = random.nextLong(0L, 900L)
            val lines = List(random.nextInt(0, 14)) {
                start += random.nextLong(0L, 1_200L)
                StructuredLyricLine(
                    text = if (random.nextInt(6) == 0) "" else "verso",
                    startMs = start,
                    endMs = start + random.nextLong(-50L, 3_600L),
                )
            }
            for (position in -100L..18_000L step 370L) {
                val expected = referenceRows(lines, position)
                assertEquals(expected, activeLyricRows(lines, position))
                assertEquals(expected.firstOrNull() ?: -1, firstActiveLyricRow(lines, position))
            }
        }
    }

    /** El filtro de antes, que creaba una lista nueva en cada fotograma. */
    private fun referenceRows(lines: List<StructuredLyricLine>, positionMs: Long): List<Int> {
        val latest = lines.indexOfLast { it.startMs <= positionMs }
        return lines.indices.filter { index ->
            val line = lines[index]
            index == latest || (
                line.text.isNotEmpty() && line.endMs > line.startMs &&
                    line.startMs <= positionMs && positionMs < line.endMs
                )
        }
    }
}
