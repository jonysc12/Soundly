package com.soundly.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lo que el chat pide al motor: artistas ya comprobados, lo que no se quiere oír y qué resultado encaja. */
class SoundlyChatPlansTest {

    private fun plan(prompt: String, artists: List<String> = emptyList()) =
        SmartLocalIntentParser.parseSessionPlan(prompt, artists = artists)

    @Test
    fun checkedArtistsAreTheWholeSession() {
        val plan = plan("canciones tristes de", artists = listOf("Queen", "Coldplay"))
        assertTrue(plan.strictReference)
        assertEquals(listOf("Queen", "Coldplay"), plan.referenceArtists)
        assertEquals("Queen y Coldplay", plan.title)
        assertTrue(plan.moodRequested)
        assertTrue(plan.phases.flatMap { it.queries }.toString(), plan.phases.flatMap { it.queries }.all { it.startsWith("Queen") || it.startsWith("Coldplay") })
        // El nombre del dúo no es una exclusión, aunque empiece por "sin".
        assertTrue(plan("canciones de", artists = listOf("Sin Bandera")).excludedArtists.isEmpty())
    }

    @Test
    fun whatIsNotWantedStaysOutUnlessAskedFor() {
        val avoided = listOf("reggaetón", "Maná")
        val party = SmartLocalIntentParser.avoiding(plan("música de fiesta").copy(originalPrompt = "música de fiesta"), avoided)
        assertTrue("mana" in party.excludedArtists)
        assertTrue(party.excludedGenres.toString(), "reggaeton" in party.excludedGenres)

        val asked = SmartLocalIntentParser.avoiding(plan("canciones de Maná"), avoided)
        assertFalse("mana" in asked.excludedArtists)
        assertTrue("reggaeton" in asked.excludedGenres)
    }

    @Test
    fun trackCountIsExact() {
        val workout = plan("entrenar: empieza suave, sube y relaja")
        assertTrue(workout.phases.size > 1)
        listOf(1, 5, 9, 10, 17, 60).forEach { assertEquals(it, workout.withTrackCount(it).totalPlannedTracks) }
        assertEquals(1, workout.withTrackCount(1).phases.size)
    }

    @Test
    fun catalogResultsAreMatchedByTitleAndArtist() {
        fun score(wanted: String, title: String, artist: String) = CatalogMatch.score(wanted, title, artist)
        assertTrue(score("Parachutes de Coldplay", "Parachutes", "Coldplay") >= 2f)
        assertTrue(score("Bohemian Rhapsody", "Bohemian Rhapsody (Remastered 2011)", "Queen") >= CatalogMatch.SURE)
        // El título también puede llevar "de".
        assertTrue(score("Un verano sin ti", "Un Verano Sin Ti", "Bad Bunny") >= CatalogMatch.SURE)
        assertTrue(score("Hijo de la luna de Mecano", "Hijo de la Luna", "Mecano") >= 2f)
        assertTrue(score("Yellow de Coldplay", "Yellow", "Coldplay") > score("Yellow de Coldplay", "Yellow", "Karaoke Hits"))
        assertTrue(score("Yellow de Coldplay", "Yellow", "Karaoke Hits") < CatalogMatch.SURE)
    }

    @Test
    fun aSharedTitleGoesToAnArtistTheUserKnows() {
        val found = listOf("Yellow" to "Emi Secrest", "Yellow" to "405diego", "Yellow" to "Coldplay", "Yellow Brick Road" to "Elton John")
        fun best(wanted: String, vararg familiar: String) =
            CatalogMatch.best(wanted, found, familiar.toSet(), { it.first }, { it.second })?.second
        assertEquals("Coldplay", best("Yellow", "coldplay", "elton john"))
        // Sin nadie conocido manda el orden del catálogo, y lo que se pidió con artista no se cambia.
        assertEquals("Emi Secrest", best("Yellow", "elton john"))
        assertEquals("405diego", best("Yellow de 405diego", "coldplay"))
    }

    @Test
    fun onlyRealDoubtsAreAskedAbout() {
        val found = listOf(
            "Yellow" to "Coldplay", "Yellow" to "Karaoke Hits", "Yellow (Live)" to "Pop Mage", "Yellow" to "Nate & Kalynn", "Yellow" to "Coldplay",
        )
        fun match(wanted: String, vararg familiar: String, songs: List<Pair<String, String>> = found) =
            CatalogMatch.match(wanted, songs, familiar.toSet(), { it.first }, { it.second })!!
        match("Yellow").let {
            assertTrue(it.isDoubtful)
            assertEquals("Coldplay", it.singers.first())
            assertEquals(2, it.singers.size)
        }
        // Escucha a uno solo de ellos, dijo de quién era, o no hay más que una.
        assertFalse(match("Yellow", "coldplay").isDoubtful)
        assertFalse(match("Yellow de Coldplay").isDoubtful)
        assertFalse(match("Yellow", songs = found.take(3)).isDoubtful)
    }

    @Test
    fun lovedArtistsLeadTheProfile() {
        val profile = com.soundly.data.repository.LocalTasteProfile(artistScores = mapOf("queen" to 9f), topArtistsRanked = listOf("queen"))
            .withLoved(listOf("Natalia Lafourcade", "rock"))
        assertEquals(listOf("natalia lafourcade", "queen"), profile.topArtistsRanked)
        assertEquals(9f, profile.artistScores.getValue("natalia lafourcade"))
        assertTrue(profile.hasPersonalData)
    }
}
