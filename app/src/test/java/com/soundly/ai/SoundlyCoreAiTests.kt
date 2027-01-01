package com.soundly.ai

import com.soundly.data.model.Song
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MoodFilterKind
import com.soundly.data.repository.TrackVibeFeatures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundlyCoreAiTests {

    private fun song(
        id: Long,
        title: String,
        artist: String,
        album: String = "Album",
        durationMs: Long = 210_000L,
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        artistId = id,
        album = album,
        albumId = id,
        dateAdded = 0L,
        duration = durationMs,
        path = "https://www.youtube.com/watch?v=vid$id",
    )

    // ── NaturalLanguageQueryDetector ─────────────────────────────────────────

    @Test
    fun naturalQueryDetector_ignoresSimpleArtistAndTrackQueries() {
        assertFalse(NaturalLanguageQueryDetector.isNaturalMusicPrompt("Bad Bunny"))
        assertFalse(NaturalLanguageQueryDetector.isNaturalMusicPrompt("Coldplay"))
        assertFalse(NaturalLanguageQueryDetector.isNaturalMusicPrompt("Bohemian Rhapsody"))
        assertFalse(NaturalLanguageQueryDetector.isNaturalMusicPrompt("Daft Punk"))
        assertFalse(NaturalLanguageQueryDetector.isNaturalMusicPrompt("Tame Impala"))
    }

    @Test
    fun naturalQueryDetector_detectsDescriptiveMoodAndNegativePrompts() {
        assertTrue(NaturalLanguageQueryDetector.isNaturalMusicPrompt("música tranquila para estudiar sin letra"))
        assertTrue(NaturalLanguageQueryDetector.isNaturalMusicPrompt("entrenar 30 min arranca suave y sube fuerte"))
        assertTrue(NaturalLanguageQueryDetector.isNaturalMusicPrompt("algo triste en español sin reggaetón"))
        assertTrue(NaturalLanguageQueryDetector.isNaturalMusicPrompt("late night driving chill music without vocals"))
        assertTrue(NaturalLanguageQueryDetector.isNaturalMusicPrompt("parecido a Tame Impala de noche"))
    }

    // ── SmartLocalIntentParser ───────────────────────────────────────────────

    @Test
    fun smartLocalParser_extractsNegativeFiltersInstrumentalAndReferenceArtist() {
        val plan = SmartLocalIntentParser.parseSessionPlan(
            prompt = "algo tranquilo para programar de noche, sin reggaetón, sin Bad Bunny, sin letra, tipo Tame Impala",
            tasteProfile = LocalTasteProfile(),
            settings = SoundlyAiSettings(),
        )

        assertTrue(plan.instrumentalOnly)
        assertTrue(plan.excludedKeywords.any { it.contains("reggaeton") })
        assertTrue(plan.excludedArtists.any { it.contains("bad bunny", ignoreCase = true) })
        assertTrue(plan.referenceArtists.any { it.contains("Tame Impala", ignoreCase = true) })
        assertTrue(plan.phases.isNotEmpty())
        assertTrue(plan.phases.all { it.queries.isNotEmpty() })

        // También sin comas (caso típico de dictado por voz)
        val spokenPlan = SmartLocalIntentParser.parseSessionPlan(
            prompt = "musica chill de noche sin reggaeton sin Bad Bunny sin letra tipo Soda Stereo",
            tasteProfile = LocalTasteProfile(),
            settings = SoundlyAiSettings(),
        )
        assertTrue(spokenPlan.instrumentalOnly)
        assertTrue(spokenPlan.excludedKeywords.any { it.contains("reggaeton") })
        assertTrue(spokenPlan.excludedArtists.any { it.contains("bad bunny", ignoreCase = true) })
        assertTrue(spokenPlan.referenceArtists.any { it.contains("Soda Stereo", ignoreCase = true) })
    }

    @Test
    fun smartLocalParser_detectsWorkoutEnergyArcAndDuration() {
        val plan = SmartLocalIntentParser.parseSessionPlan(
            prompt = "Voy a correr 45 min: calentamiento suave, sube fuerte a la mitad y relaja al final",
            tasteProfile = LocalTasteProfile(topArtistsRanked = listOf("daft punk", "justice"), hasPersonalData = true),
            settings = SoundlyAiSettings(autoCrossmixArc = true),
        )

        assertEquals(EnergyCurveKind.WORKOUT_ARC, plan.curve)
        assertEquals(3, plan.phases.size)
        assertTrue(plan.phases[1].targetEnergy > plan.phases[0].targetEnergy)
        assertTrue(plan.phases[1].targetEnergy > plan.phases[2].targetEnergy)
        assertTrue(plan.enableCrossmix)
        assertTrue(plan.totalPlannedTracks in 12..18)
    }

    @Test
    fun smartLocalParser_buildsQueueDirectionSkipArtistExcludesCurrentArtist() {
        val current = song(1L, "Track A", "Bad Bunny")
        val plan = SmartLocalIntentParser.buildQueueDirectionPlan(
            preset = QueueDirectionPreset.SKIP_ARTIST,
            customPrompt = "",
            currentSong = current,
            tasteProfile = LocalTasteProfile(topArtistsRanked = listOf("bad bunny", "feid", "rauw alejandro"), hasPersonalData = true),
            settings = SoundlyAiSettings(),
        )

        assertTrue(plan.excludedArtists.any { it.equals("Bad Bunny", ignoreCase = true) })
        assertTrue(plan.phases.flatMap { it.queries }.none { it.contains("bad bunny", ignoreCase = true) })
    }

    // ── SoundlyAiJsonParser ─────────────────────────────────────────────────────

    @Test
    fun jsonParser_addsTheModelIdeasWithoutTouchingWhatTheUserAskedFor() {
        val plan = SmartLocalIntentParser.parseSessionPlan("crea una playlist de rock para manejar sin reggaetón ni Maluma")
        val raw = """
            ```json
            {"title": "Ruta de Noche", "mood": "SLEEP",
             "artists": ["Soda Stereo", "Maluma", "Caifanes"],
             "playlists": ["rock en español carretera", "reggaeton viejito", "rain sounds for sleep"]}
            ```
        """.trimIndent()

        val enriched = SoundlyAiJsonParser.applyInsight(raw, plan)!!
        assertEquals(AiEngineSource.GEMINI_NANO, enriched.engineSource)
        assertEquals("Ruta de Noche", enriched.title)
        assertEquals(listOf("Soda Stereo", "Caifanes"), enriched.suggestedArtists)
        assertTrue(enriched.phases.all { "rock en español carretera" in it.queries })
        assertTrue(enriched.phases.flatMap { it.queries }.none { "reggaeton" in it || "rain" in it })
        // El ambiente ya lo había entendido el motor local: el modelo no lo cambia.
        assertEquals(plan.phases.map { it.mood }, enriched.phases.map { it.mood })
        assertEquals(plan.playlist, enriched.playlist)
        assertEquals(plan.totalPlannedTracks, enriched.totalPlannedTracks)
    }

    @Test
    fun jsonParser_survivesAReplyCutInHalf() {
        val plan = SmartLocalIntentParser.parseSessionPlan("rock para manejar")
        val cut = """{"title":"Ruta","mood":"COMMUTE","artists":["Soda Stereo","Caifanes","Los Enani"""
        assertEquals(listOf("Soda Stereo", "Caifanes"), SoundlyAiJsonParser.applyInsight(cut, plan)?.suggestedArtists)
    }

    @Test
    fun jsonParser_returnsNullGracefullyOnMalformedOutput() {
        val plan = SmartLocalIntentParser.parseSessionPlan("rock para manejar")
        assertNull(SoundlyAiJsonParser.applyInsight("not json at all", plan))
        assertNull(SoundlyAiJsonParser.applyInsight("""{"title":"Sin ideas"}""", plan))
    }

    // ── SoundlySessionTrackRanker ───────────────────────────────────────────────

    @Test
    fun trackRanker_filtersExcludedArtistsKeywordsSuppressedAndOrdersBuildUp() {
        val plan = SessionArcPlan(
            title = "Subida Nocturna",
            subtitle = "De suave a intenso",
            curve = EnergyCurveKind.BUILD_UP,
            phases = listOf(
                SessionPhase("Arranque", MoodFilterKind.RELAX, 0.35f, 85, 105, listOf("chill"), 3),
                SessionPhase("Clímax", MoodFilterKind.PARTY, 0.85f, 120, 140, listOf("party"), 2),
            ),
            excludedArtists = listOf("Bad Bunny"),
            excludedKeywords = listOf("reggaeton"),
        )

        val candidatesPhase1 = listOf(
            song(1L, "Blocked Artist Song", "Bad Bunny"),
            song(2L, "Perreo Reggaeton Mix", "DJ X"),
            song(3L, "Suppressed Track", "Artist Z"),
            song(4L, "Mid Energy", "Artist A"),
            song(5L, "Low Energy", "Artist B"),
            song(6L, "Low Energy (Live)", "Artist B"), // duplicado normalizado de título+artista
            song(7L, "High Energy", "Artist C"),
        )
        val candidatesPhase2 = listOf(
            song(8L, "Club Peak 1", "Artist D"),
            song(9L, "Club Peak 2", "Artist E"),
        )

        val vibes = mapOf(
            4L to TrackVibeFeatures(bpm = 100f, energy = 0.45f),
            5L to TrackVibeFeatures(bpm = 88f, energy = 0.25f),
            7L to TrackVibeFeatures(bpm = 110f, energy = 0.65f),
            8L to TrackVibeFeatures(bpm = 128f, energy = 0.82f),
            9L to TrackVibeFeatures(bpm = 132f, energy = 0.91f),
        )

        val profile = LocalTasteProfile(suppressedSongIds = setOf(3L))
        val (tracks, markers) = SoundlySessionTrackRanker.assemblePhasedTracks(
            plan = plan,
            candidatesByPhase = listOf(candidatesPhase1, candidatesPhase2),
            profile = profile,
            vibeLookup = { vibes[it.id] },
            maxPerArtist = 2,
        )

        assertTrue(tracks.none { it.artist.contains("Bad Bunny", ignoreCase = true) })
        assertTrue(tracks.none { it.title.contains("Reggaeton", ignoreCase = true) })
        assertTrue(tracks.none { it.id == 3L })
        assertEquals(1, tracks.count { it.title.startsWith("Low Energy") })
        assertEquals(5, tracks.size)
        assertEquals(2, markers.size)
        assertEquals(0, markers[0].startIndex)
        assertEquals(3, markers[1].startIndex)

        // Dentro de la fase 1 (BUILD_UP), las pistas con vibe conocido quedan ordenadas de menor a mayor energía
        val phase1Energies = tracks.take(3).map { vibes[it.id]!!.energy }
        assertEquals(phase1Energies.sorted(), phase1Energies)
    }
}
