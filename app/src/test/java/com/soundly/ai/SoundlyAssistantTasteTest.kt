package com.soundly.ai

import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Song
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MoodFilterKind
import com.soundly.data.repository.TasteTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** El asistente parte de los gustos de la persona, no cuela sonidos y crea playlists cuando se le pide. */
class SoundlyAssistantTasteTest {

    private fun song(title: String, artist: String, minutes: Double = 3.5) = Song(
        id = (title + artist).hashCode().toLong(),
        title = title,
        artist = artist,
        artistId = 0L,
        album = "",
        albumId = 0L,
        dateAdded = 0L,
        duration = (minutes * 60_000).toLong(),
        path = "",
    )

    private fun tasteTrack(id: String, artist: String, score: Float) = TasteTrack(
        CloudSong(id, "Tema $id", artist, "", "", "", null, ""),
        score,
    )

    private fun plan(prompt: String, profile: LocalTasteProfile = rockFan) =
        SmartLocalIntentParser.parseSessionPlan(prompt = prompt, tasteProfile = profile)

    private val rockFan = LocalTasteProfile(
        artistScores = mapOf("soda stereo" to 9f, "caifanes" to 6f, "maná" to 4f, "zoé" to 2f),
        favoriteArtistNames = setOf("soda stereo"),
        topArtistsRanked = listOf("soda stereo", "caifanes", "maná", "zoé"),
        hasPersonalData = true,
    )

    // ── Entender la petición ─────────────────────────────────────────────────

    @Test
    fun askingForSomethingILikeUsesOnlyMyTaste() {
        listOf(
            "Hazme algo que crees que me guste",
            "Pon algo que me guste",
            "Sorpréndeme",
            "Descubrir música nueva parecida a mis gustos",
            "play something I like",
        ).forEach { prompt ->
            val plan = plan(prompt)
            assertTrue(prompt, plan.isTasteOnly)
            assertTrue(prompt, plan.phases.all { it.queries.isEmpty() })
            assertEquals(prompt, "Hecha para ti", plan.title)
            assertEquals(prompt, AudioScope.SONGS, plan.audioScope)
        }
        assertTrue(plan("Descubrir música nueva parecida a mis gustos").discoveryRatio >= 0.8f)
        assertTrue(plan("algo con mis favoritas").discoveryRatio <= 0.2f)
    }

    @Test
    fun moodsAreSearchedAsPlaylistsOfRealSongsAroundMyArtists() {
        val plan = plan("algo tranquilo")
        assertFalse(plan.isTasteOnly)
        assertEquals(MoodFilterKind.RELAX, plan.phases.first().mood)
        val queries = plan.phases.flatMap { it.queries }
        assertTrue(queries.toString(), "soda stereo tranquilas" in queries)
        assertTrue(queries.toString(), queries.none { "chill" in it || "relax" in it || "ambient" in it })
    }

    @Test
    fun whatIsRemovedDoesNotDescribeWhatIsWanted() {
        val plan = plan("algo para bailar, nada triste, sin reggaetón")
        assertEquals(MoodFilterKind.PARTY, plan.phases.last().mood)
        assertEquals(listOf("reggaeton"), plan.excludedGenres)
    }

    @Test
    fun shortWordsInsideOthersAreNotMoods() {
        // "sol" en "solo", "rain" en "train".
        assertTrue(plan("solo lo que me gusta").isTasteOnly)
        assertFalse(plan("música del soul train").phases.any { it.mood == MoodFilterKind.RELAX && it.name == "Calma total" })
    }

    @Test
    fun namingAnArtistAsksForThatArtist() {
        val known = plan("canciones de Soda Stereo")
        assertEquals(listOf("Soda Stereo"), known.referenceArtists)
        assertTrue(known.strictReference)

        val similar = plan("algo parecido a Soda Stereo")
        assertEquals(listOf("Soda Stereo"), similar.referenceArtists)
        assertFalse(similar.strictReference)

        // Fuera del historial queda como tema, y el catálogo decide si es un artista.
        assertEquals("queen", plan("canciones de Queen").topic)
        assertEquals("los 80", plan("música de los 80").topic)
    }

    // ── Playlists ────────────────────────────────────────────────────────────

    @Test
    fun playlistOrdersAreSplitIntoNameCountAndMusic() {
        PlaylistCommandParser.parse("Crea una playlist de rock en español de 25 canciones llamada Noche de rock").let {
            assertEquals(PlaylistRequest("Noche de rock"), it.playlist)
            assertEquals(25, it.trackCount)
            assertEquals("rock en español", it.musicRequest)
        }
        PlaylistCommandParser.parse("hazme una lista de reproducción para correr").let {
            assertEquals(PlaylistRequest(null), it.playlist)
            assertEquals("para correr", it.musicRequest)
        }
        PlaylistCommandParser.parse("Quiero una playlist con mis favoritas que se llame «Las de siempre»").let {
            assertEquals("Las de siempre", it.playlist?.name)
            assertEquals("mis favoritas", it.musicRequest)
        }
        PlaylistCommandParser.parse("make a playlist of sad songs with 15 songs").let {
            assertEquals(PlaylistRequest(null), it.playlist)
            assertEquals(15, it.trackCount)
            assertTrue(it.musicRequest, "sad" in it.musicRequest)
        }
        PlaylistCommandParser.parse("rock para manejar y guárdalo como playlist").let {
            assertEquals(PlaylistRequest(null), it.playlist)
            assertEquals("rock para manejar", it.musicRequest)
            assertFalse(it.refersToCurrent)
        }
    }

    @Test
    fun nothingIsSavedUnlessAPlaylistIsAskedFor() {
        listOf(
            "Hazme algo que crees que me guste", "algo para correr", "quiero estar lista para la fiesta",
            "ponme mi playlist de rock", "20 canciones tristes", "hazla más movida",
        ).forEach { assertNull(it, PlaylistCommandParser.parse(it).playlist) }
        assertEquals(20, PlaylistCommandParser.parse("20 canciones tristes").trackCount)
    }

    @Test
    fun playlistsAreLongerAndRespectTheRequestedCount() {
        assertEquals(30, plan("crea una playlist de rock").totalPlannedTracks)
        assertEquals(12, plan("crea una playlist de rock de 12 canciones").totalPlannedTracks)
        assertEquals(PlaylistCommandParser.MAX_TRACKS, plan("crea una playlist de 500 canciones de rock").totalPlannedTracks)
        assertTrue(plan("crea una playlist con lo que me gusta").isTasteOnly)
    }

    @Test
    fun savingTheCurrentSessionIsNotANewRequest() {
        PlaylistCommandParser.parse("guárdala como playlist llamada Domingo").let {
            assertTrue(it.refersToCurrent)
            assertEquals("Domingo", it.playlist?.name)
        }
        assertTrue(PlaylistCommandParser.parse("guárdala").refersToCurrent)
        assertFalse(PlaylistCommandParser.parse("guarda una playlist de rock").refersToCurrent)
    }

    @Test
    fun followUpsAdjustTheSessionOnScreen() {
        assertTrue(FollowUpDetector.isFollowUp("más movida"))
        assertTrue(FollowUpDetector.isFollowUp("quita a Maná"))
        assertTrue(FollowUpDetector.isFollowUp("sin reggaetón"))
        assertFalse(FollowUpDetector.isFollowUp("rock en español"))
        assertFalse(FollowUpDetector.isFollowUp("más canciones de Queen"))

        val combined = FollowUpDetector.combine("rock en español", "quita a Maná")
        assertEquals("rock en español, sin Maná", combined)
        assertEquals(listOf("mana"), plan(combined).excludedArtists)
        assertEquals("rock en español, más movida", FollowUpDetector.combine("rock en español", "hazla más movida"))
    }

    // ── Ni sonidos ni relleno ────────────────────────────────────────────────

    @Test
    fun theFillerFromTheFirstVersionIsGone() {
        // Lo que recomendó de verdad la primera versión para "algo que me guste".
        listOf(
            song("Chill Beat To Relax", "Lofi Sleep Chill & Study"),
            song("Relax & Chill", "Instrumental Jazz Music Ambient"),
            song("Chill out and Relax", "BGM channel"),
            song("Chill & Relax", "Music to Relax in Free Time"),
            song("Chill Relax Lofi", "Sad Music"),
            song("packing it up - lofi", "lone lavender"),
            song("Rain Sounds for Sleeping", "Nature Sounds"),
            song("Ruido Blanco", "Sonidos para Dormir"),
            song("Lluvia", "Sonidos de la Naturaleza"),
            song("Bohemian Rhapsody (Karaoke Version)", "Sing King"),
            song("Tu Falta de Querer (Sped Up)", "Speedy"),
            song("Mix Rock en Español", "DJ X", minutes = 62.0),
        ).forEach { assertTrue(it.title, FunctionalAudioFilter.isUnwanted(it, AudioScope.SONGS)) }
    }

    @Test
    fun realSongsWithSuspiciousWordsStay() {
        listOf(
            song("Purple Rain", "Prince"), song("Rain On Me", "Lady Gaga, Ariana Grande"), song("Relax", "Frankie Goes To Hollywood"),
            song("White Noise", "Disclosure, AlunaGeorge"), song("Music For a Sushi Restaurant", "Harry Styles"),
            song("Take Me Back To Eden", "Sleep Token"), song("Eres", "Café Tacvba"), song("Calm Down", "Rema"),
            song("Focus", "Ariana Grande"), song("Piano Man", "Billy Joel"), song("The Sound of Silence", "Simon & Garfunkel"),
            song("Lluvia", "Eddie Santiago"), song("Cover Me Up", "Jason Isbell"), song("De Música Ligera", "Soda Stereo"),
            song("Study Session", "Jazz Cartier"), song("No Te Apartes de Mí", "Vicentico"), song("Cama y Mesa", "Roberto Carlos"),
        ).forEach { assertFalse(it.title, FunctionalAudioFilter.isUnwanted(it, AudioScope.SONGS)) }
    }

    @Test
    fun soundsComeBackOnlyWhenAsked() {
        val rain = song("Rain Sounds for Sleeping", "Nature Sounds")
        assertEquals(AudioScope.SOUNDS, plan("sonidos de lluvia para dormir").audioScope)
        assertFalse(FunctionalAudioFilter.isUnwanted(rain, AudioScope.SOUNDS))
        assertEquals(AudioScope.SONGS, plan("algo para dormir").audioScope)
        assertEquals(AudioScope.SONGS, plan("rock, nada de sonidos").audioScope)

        val lofi = song("packing it up - lofi", "lone lavender")
        assertEquals(AudioScope.INSTRUMENTAL, plan("lofi para estudiar").audioScope)
        assertFalse(FunctionalAudioFilter.isUnwanted(lofi, AudioScope.INSTRUMENTAL))
        assertTrue(FunctionalAudioFilter.isUnwanted(rain, AudioScope.INSTRUMENTAL))
    }

    // ── Elegir las canciones ─────────────────────────────────────────────────

    @Test
    fun seedsFavorWhatIListenToMostButVary() {
        val tracks = listOf(tasteTrack("a", "Soda Stereo", 9f), tasteTrack("a2", "Soda Stereo", 8f)) +
            (1..20).map { tasteTrack("x$it", "Artista $it", 0.6f) }
        val draws = (1..200).map { TasteAffinity.pickSeeds(tracks, 3, Random(it)) }

        assertTrue(draws.all { seeds -> seeds.map { it.song.artist }.distinct().size == 3 })
        assertTrue(draws.count { seeds -> seeds.any { it.song.artist == "Soda Stereo" } } > 150)
        assertNotEquals(draws[0].map { it.song.id }, draws[1].map { it.song.id })
        assertTrue(TasteAffinity.pickSeeds(tracks, 3, Random(1), setOf("soda stereo")).none { it.song.artist == "Soda Stereo" })
    }

    @Test
    fun artistsFoundInSeveralRadiosAreTheBestDiscoveries() {
        val both = song("Lamento Boliviano", "Enanitos Verdes")
        val once = song("Oye Pablo", "Danna Paola")
        val affinity = TasteAffinity.from(
            rockFan,
            listOf(SeedRadio("Persiana", "Soda Stereo", listOf(both, once)), SeedRadio("Viento", "Caifanes", listOf(both))),
        )
        assertTrue(affinity.of("Soda Stereo") > affinity.of("Zoé"))
        assertTrue(affinity.of("Zoé") > affinity.of("Danna Paola"))
        assertTrue(affinity.of("Enanitos Verdes") > affinity.of("Danna Paola"))
        assertEquals(0f, affinity.of("Desconocido"))
        assertEquals("Soda Stereo", affinity.closestTo("Enanitos Verdes"))
        assertFalse(affinity.isKnown("Enanitos Verdes"))
        assertTrue(affinity.isKnown("Mana"))
    }

    @Test
    fun aSessionMixesWhatIKnowWithWhatIDoNot() {
        val mine = listOf("Soda Stereo", "Caifanes", "Maná", "Zoé").flatMap { a -> (1..6).map { song("$a $it", a) } }
        val radio = (1..30).map { song("Nueva $it", "Grupo $it") }
        val affinity = TasteAffinity.from(rockFan, listOf(SeedRadio("Persiana", "Soda Stereo", radio)))
        fun familiarIn(discovery: Float): Int {
            val plan = plan("algo que me guste").copy(discoveryRatio = discovery)
            val (tracks, _) = SoundlySessionTrackRanker.assemblePhasedTracks(
                plan, listOf(mine + radio), rockFan, maxPerArtist = 5, affinity = affinity,
            )
            assertEquals(20, tracks.size)
            tracks.zipWithNext { a, b -> assertNotEquals(a.artist, b.artist) }
            return tracks.count { affinity.isKnown(it.artist) }
        }
        assertEquals(16, familiarIn(0.20f))
        assertEquals(11, familiarIn(0.45f))
        assertEquals(4, familiarIn(0.80f))
    }

    @Test
    fun anExplicitRequestIsNotFilledWithUnrelatedFavorites() {
        val asked = (1..12).map { song("Balada $it", "Baladista $it") }
        val mine = (1..12).map { song("Rock $it", "Soda Stereo") }
        val askedIds = asked.map { it.id }.toSet()
        val (tracks, _) = SoundlySessionTrackRanker.assemblePhasedTracks(
            plan("baladas tristes"), listOf(mine + asked), rockFan, isRelevant = { _, s -> s.id in askedIds },
        )
        assertEquals(askedIds, tracks.map { it.id }.toSet())
    }

    @Test
    fun artistsOfAnExcludedGenreStayOutEvenIfTheTitleDoesNotSayIt() {
        val (tracks, _) = SoundlySessionTrackRanker.assemblePhasedTracks(
            plan("algo para bailar sin reggaetón"),
            List(3) { listOf(song("Gasolina", "Daddy Yankee"), song("Bailando", "Enrique Iglesias")) },
            rockFan,
            blockedArtists = setOf("daddy yankee"),
        )
        assertEquals(listOf("Bailando"), tracks.map { it.title })
    }

    @Test
    fun oneTapAdjustmentsKeepTheRequest() {
        val base = plan("rock en español")
        assertTrue(SmartLocalIntentParser.refine(base, SessionRefinement.MORE_FAMILIAR, rockFan).discoveryRatio < base.discoveryRatio)
        assertTrue(SmartLocalIntentParser.refine(base, SessionRefinement.MORE_NEW, rockFan).discoveryRatio > base.discoveryRatio)
        val calmer = SmartLocalIntentParser.refine(base, SessionRefinement.CALMER, rockFan)
        assertTrue(calmer.phases.first().targetEnergy < base.phases.first().targetEnergy)
        assertTrue(calmer.phases.first().queries.toString(), calmer.phases.first().queries.any { "rock" in it && "tranquilas" in it })

        val taste = SmartLocalIntentParser.refine(plan("algo que me guste"), SessionRefinement.MORE_ENERGY, rockFan)
        assertTrue(taste.phases.first().queries.toString(), "soda stereo con energía" in taste.phases.first().queries)
    }
}
