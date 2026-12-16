package com.soundly.player

import com.soundly.data.model.Song
import com.soundly.player.crossmix.CrossmixMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La lógica pura de la mezcla automática, portada de BitChord
 * (`planTransition`). Nada aquí toca el reproductor: son las guardas y el
 * cálculo de dónde empieza y cuánto dura cada transición.
 */
class AutoMixPlannerTest {

    private fun song(
        id: Long,
        title: String = "Cancion",
        artist: String = "Artista",
        album: String = "Album",
        albumId: Long = 1L,
        durationMs: Long = 200_000L,
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        artistId = 0L,
        album = album,
        albumId = albumId,
        dateAdded = 0L,
        duration = durationMs,
        path = "/tmp/$id.mp3",
    )

    @Test
    fun `una pista demasiado corta no se mezcla`() {
        val plan = AutoMixPlanner.plan(
            current = song(1, durationMs = 30_000),
            next = song(2, album = "Otro", albumId = 2),
            positionMs = 0,
            durationMs = 30_000,
            repeatOne = false,
            hasNext = true,
        )
        assertTrue(plan.blocked)
        assertEquals("short-duration-guard", plan.reason)
        assertFalse(plan.shouldStart)
    }

    @Test
    fun `repetir una sola pista y no tener siguiente bloquean la mezcla`() {
        val current = song(1, album = "A", albumId = 1)
        val next = song(2, album = "B", albumId = 2)

        assertEquals(
            "repeat-one",
            AutoMixPlanner.plan(current, next, 190_000, 200_000, repeatOne = true, hasNext = true).reason,
        )
        assertEquals(
            "nothing-to-mix",
            AutoMixPlanner.plan(current, null, 190_000, 200_000, repeatOne = false, hasNext = false).reason,
        )
    }

    @Test
    fun `el habla y los directos nunca se mezclan`() {
        val plan = AutoMixPlanner.plan(
            current = song(1, title = "Podcast Episode 12"),
            next = song(2),
            positionMs = 190_000,
            durationMs = 200_000,
            repeatOne = false,
            hasNext = true,
        )
        assertTrue(plan.blocked)
        assertEquals("blocked-speech-or-live", plan.reason)
    }

    @Test
    fun `los hermanos de album secuencial se empalman en vez de mezclarse`() {
        val plan = AutoMixPlanner.plan(
            current = song(1, album = "Mismo", albumId = 7),
            next = song(2, album = "Mismo", albumId = 7),
            positionMs = 190_000,
            durationMs = 200_000,
            repeatOne = false,
            hasNext = true,
            albumSequential = true,
        )
        assertFalse(plan.blocked)
        assertEquals(MixStyle.GAPLESS, plan.style)
        assertEquals(200_000L, plan.endMs)
        assertTrue("el empalme debe ser corto: ${plan.fadeMs}", plan.fadeMs <= 3_000L)
    }

    @Test
    fun `la mezcla normal dura entre cuatro y dieciseis segundos y cabe en la ventana`() {
        val plan = AutoMixPlanner.plan(
            current = song(1, album = "A", albumId = 1, durationMs = 240_000),
            next = song(2, album = "B", albumId = 2, durationMs = 200_000),
            positionMs = 0,
            durationMs = 240_000,
            repeatOne = false,
            hasNext = true,
            crossmixMode = CrossmixMode.AUTO,
        )
        assertFalse(plan.blocked)
        assertEquals(MixStyle.EQUAL_POWER, plan.style)
        assertTrue("solape fuera de rango: ${plan.fadeMs}", plan.fadeMs in 4_000L..16_000L)
        assertEquals(240_000L, plan.endMs)
        assertEquals(240_000L - plan.fadeMs, plan.startMs)
        // Nada de mezclar 30 s antes del final.
        assertTrue(plan.startMs >= 240_000L - 30_000L)
    }

    @Test
    fun `la siguiente pista corta acorta la mezcla a su cuarta parte`() {
        val plan = AutoMixPlanner.plan(
            current = song(1, album = "A", albumId = 1, durationMs = 240_000),
            next = song(2, album = "B", albumId = 2, durationMs = 16_000),
            positionMs = 0,
            durationMs = 240_000,
            repeatOne = false,
            hasNext = true,
            crossmixMode = CrossmixMode.AUTO,
        )
        assertTrue("solape: ${plan.fadeMs}", plan.fadeMs <= 4_000L)
    }

    @Test
    fun `solo arranca cuando el playhead llega al plan`() {
        val current = song(1, album = "A", albumId = 1, durationMs = 200_000)
        val next = song(2, album = "B", albumId = 2, durationMs = 200_000)

        val before = AutoMixPlanner.plan(current, next, 150_000, 200_000, repeatOne = false, hasNext = true)
        assertFalse(before.shouldStart)

        val atStart = AutoMixPlanner.plan(current, next, before.startMs, 200_000, repeatOne = false, hasNext = true)
        assertTrue(atStart.shouldStart)
    }

    @Test
    fun `sin duracion no hay plan`() {
        val plan = AutoMixPlanner.plan(
            current = song(1),
            next = song(2),
            positionMs = 0,
            durationMs = 0L,
            repeatOne = false,
            hasNext = true,
        )
        assertEquals("no-duration", plan.reason)
    }

    @Test
    fun `canciones de Cloud o del mismo artista en cola se mezclan con audio fluido`() {
        val current = song(1, album = "Cloud", artist = "Justin Bieber", durationMs = 200_000)
        val next = song(2, album = "Cloud", artist = "Justin Bieber", durationMs = 200_000)

        val plan = AutoMixPlanner.plan(
            current,
            next,
            0,
            200_000,
            repeatOne = false,
            hasNext = true,
            crossmixMode = CrossmixMode.AUTO,
        )
        assertFalse(plan.blocked)
        assertEquals(MixStyle.EQUAL_POWER, plan.style)
        assertTrue("la mezcla debe mantener el audio con solape generoso: ${plan.fadeMs}", plan.fadeMs >= 8_000L)
    }

    @Test
    fun `la mezcla con downbeats ONNX alinea el inicio al compas musical`() {
        val current = song(1, album = "A", albumId = 1, durationMs = 200_000)
        val next = song(2, album = "B", albumId = 2, durationMs = 200_000)
        val analysis = TrackAnalysis(
            bpm = TrackAnalyzer.BpmEstimate(bpm = 128f),
            downbeats = TrackAnalyzer.DownbeatStructure(
                downbeatPositionsMs = listOf(185_000L, 189_000L, 193_000L),
                bpm = 128f,
            ),
            vocalProbability = 0.2f,
        )

        val plan = AutoMixPlanner.plan(
            current,
            next,
            0,
            200_000,
            repeatOne = false,
            hasNext = true,
            analysis = analysis,
            crossmixMode = CrossmixMode.AUTO,
        )
        assertFalse(plan.blocked)
        assertTrue("el inicio debe alinearse con un downbeat: ${plan.startMs}", plan.startMs in listOf(185_000L, 189_000L, 193_000L))
    }
}
