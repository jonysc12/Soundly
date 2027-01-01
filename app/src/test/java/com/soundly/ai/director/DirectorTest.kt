package com.soundly.ai.director

import com.soundly.data.model.Song
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.FeatureStatusResult.UnavailableReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.random.Random
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.GenAiException

/** El modo Dirigir: de qué temas dispone, en qué orden van y cuándo cambia. */
class DirectorTest {

    private val zone = ZoneId.of("America/Mexico_City")
    private val today = LocalDate.of(2026, 12, 21) // lunes

    private fun plays(songId: Long, vararg days: LocalDate) =
        days.map { ListeningFacts.Play(songId, it.atTime(23, 30).atZone(zone).toInstant().toEpochMilli()) }

    private fun factsOf(vararg plays: List<ListeningFacts.Play>) = ListeningFacts.from(plays.flatMap { it }, today, zone)

    // ── Lo que cuentan las reproducciones ────────────────────────────────────

    @Test
    fun withoutHistoryThereAreNoMemories() {
        val facts = factsOf()
        assertEquals(DayOfWeek.MONDAY, facts.today)
        assertTrue(facts.top.isEmpty() && facts.months.isEmpty() && facts.weekday.isEmpty() && facts.forgotten.isEmpty())
    }

    @Test
    fun aMonthIsAMemoryOnlyWhenItIsFarAndHasEnoughSongs() {
        val january = LocalDate.of(2026, 1, 31)
        val facts = factsOf(
            *(1L..5L).map { plays(it, january) }.toTypedArray(),
            plays(3L, january),
            *(1L..3L).map { plays(it, LocalDate.of(2026, 3, 10)) }.toTypedArray(),
            *(1L..6L).map { plays(it, LocalDate.of(2026, 11, 10), today) }.toTypedArray(),
        )
        // Las 23:30 del 31 siguen siendo enero para quien las oyó.
        assertEquals(setOf(YearMonth.of(2026, 1)), facts.months.keys)
        assertEquals(3L, facts.months.getValue(YearMonth.of(2026, 1)).first())
    }

    @Test
    fun weekdaySongsAreTheOnesThatBelongToThatDay() {
        val mondays = arrayOf(today.minusWeeks(1), today.minusWeeks(2), today.minusWeeks(3))
        val everyDay = (1L..20L).map { today.minusDays(it) }.toTypedArray()
        val facts = factsOf(*(1L..4L).map { plays(it, *mondays) }.toTypedArray(), plays(9L, *everyDay))
        assertEquals(setOf(1L, 2L, 3L, 4L), facts.weekday.toSet())
    }

    @Test
    fun forgottenSongsWerePlayedALotAndNotLately() {
        val longAgo = (60L..63L).map { today.minusDays(it) }.toTypedArray()
        val facts = factsOf(*(1L..4L).map { plays(it, *longAgo) }.toTypedArray(), plays(5L, *longAgo, today.minusDays(3)), plays(6L, longAgo[0]))
        assertEquals(setOf(1L, 2L, 3L, 4L), facts.forgotten.toSet())
        assertEquals(listOf(5L), facts.top)
    }

    // ── El orden de los temas ────────────────────────────────────────────────

    private val knowledge = DirectorKnowledge(
        facts = ListeningFacts(
            top = listOf(1, 2, 3, 4),
            months = mapOf(YearMonth.of(2026, 1) to listOf(1L, 2L, 3L, 4L)),
            today = DayOfWeek.MONDAY,
            weekday = listOf(1, 2, 3, 4),
            forgotten = listOf(5, 6, 7, 8),
        ),
        artists = listOf("Zoé", "Mon Laferte", "Dua Lipa"),
        genres = listOf("cumbia"),
    )

    @Test
    fun knownAndNewTakeTurns() {
        repeat(40) { seed ->
            val planner = DirectorPlanner(Random(seed))
            val past = ArrayList<DirectorTheme>()
            repeat(8) { past += planner.next(past, knowledge).first() }
            past.forEachIndexed { i, theme -> assertEquals("$past", i % 2 == 0, theme.isFamiliar) }
            past.filter { it is DirectorTheme.Month || it is DirectorTheme.ArtistTime || it is DirectorTheme.CloseTo }
                .let { assertEquals("$past", it.size, it.distinct().size) }
        }
    }

    @Test
    fun aRequestDoesNotBreakTheTurns() {
        val past = listOf(DirectorTheme.Favorites, DirectorTheme.Request("Zoé"))
        repeat(20) { assertFalse(DirectorPlanner(Random(it)).next(past, knowledge).first().isFamiliar) }
    }

    @Test
    fun aLikedSongComesBackOnTheNextTurnToExplore() {
        val planner = DirectorPlanner(Random(1))
        val liked = listOf("Natalia Lafourcade")
        assertTrue(planner.next(emptyList(), knowledge, liked).none { it is DirectorTheme.CloseTo && it.isFromLike })
        assertEquals(DirectorTheme.CloseTo("Natalia Lafourcade", isFromLike = true), planner.next(listOf(DirectorTheme.Favorites), knowledge, liked).first())
        val after = listOf(DirectorTheme.CloseTo("Natalia Lafourcade", isFromLike = true), DirectorTheme.Favorites)
        assertTrue(planner.next(after, knowledge, liked).none { it is DirectorTheme.CloseTo && it.artist == "Natalia Lafourcade" })
    }

    @Test
    fun rejectedKindsWaitTheirTurn() {
        repeat(20) { seed ->
            val next = DirectorPlanner(Random(seed)).next(listOf(DirectorTheme.Favorites), knowledge, rejected = setOf(DirectorTheme.CloseTo::class))
            assertFalse("$next", next.first() is DirectorTheme.CloseTo)
        }
    }

    @Test
    fun avoidedArtistsNeverGiveATheme() {
        val avoiding = knowledge.copy(avoided = setOf("zoe"))
        repeat(20) { seed ->
            val names = DirectorPlanner(Random(seed)).next(emptyList(), avoiding).mapNotNull { (it as? DirectorTheme.ArtistTime)?.artist ?: (it as? DirectorTheme.CloseTo)?.artist }
            assertFalse("Zoé" in names)
        }
    }

    @Test
    fun offlineThereIsNothingThatNeedsTheInternet() {
        val offline = knowledge.copy(isOnline = false)
        repeat(20) { seed ->
            val themes = DirectorPlanner(Random(seed)).next(listOf(DirectorTheme.Favorites), offline, liked = listOf("Zoé"))
            assertTrue("$themes", themes.none { it is DirectorTheme.CloseTo || it is DirectorTheme.Genre || it == DirectorTheme.Fresh })
            assertEquals(DirectorTheme.Unplayed, themes.first())
        }
        assertEquals(listOf(DirectorTheme.Unplayed), DirectorPlanner().next(emptyList(), DirectorKnowledge(isOnline = false)))
    }

    @Test
    fun withoutTasteItStartsWithWhatIsPlayingEverywhere() =
        assertEquals(listOf(DirectorTheme.Trending), DirectorPlanner().next(emptyList(), DirectorKnowledge()))

    // ── Saltos ───────────────────────────────────────────────────────────────

    @Test
    fun twoQuickSkipsInARowAreNoticed() {
        val watcher = SkipWatcher()
        assertFalse(watcher.onPlayer(1, 0, true, 0))
        assertTrue(watcher.onPlayer(2, 1, true, 5_000))
        assertTrue(watcher.onPlayer(3, 2, true, 9_000))
        assertEquals(2, watcher.skipsInARow)
        assertFalse(watcher.isSettled(30_000))
        assertTrue(watcher.isSettled(39_500))
        assertFalse(watcher.onPlayer(4, 3, true, 60_000))
        assertEquals(0, watcher.skipsInARow)
    }

    @Test
    fun pausedTimeDoesNotCountAsListening() {
        val watcher = SkipWatcher()
        watcher.onPlayer(1, 0, true, 0)
        watcher.onPlayer(1, 0, false, 4_000)
        assertTrue(watcher.onPlayer(2, 1, true, 900_000))
    }

    @Test
    fun choosingAnotherSongOrChangingThemeIsNotASkip() {
        val watcher = SkipWatcher()
        watcher.onPlayer(1, 0, true, 0)
        assertFalse(watcher.onPlayer(4, 3, true, 2_000))
        assertFalse(watcher.onPlayer(3, 2, true, 4_000))
        watcher.forgive()
        assertFalse(watcher.onPlayer(5, 3, true, 6_000))
        assertTrue(watcher.onPlayer(6, 4, true, 8_000))
        assertEquals(1, watcher.skipsInARow)
    }

    // ── Secciones ────────────────────────────────────────────────────────────

    private fun song(id: Long, artist: String, title: String = "Canción $id") =
        Song(id = id, title = title, artist = artist, artistId = 0L, album = "", albumId = 0L, dateAdded = 0L, duration = 200_000L, path = "/$id.mp3")

    @Test
    fun aSectionMixesArtists() {
        val options = (1L..12L).map { song(it, listOf("Zoé", "Zoé", "Zoé", "Porter", "Siddhartha", "Caifanes")[(it % 6).toInt()]) }
        repeat(50) { seed ->
            val section = DirectorSongs.pickSection(options, maxPerArtist = 2, random = Random(seed))
            assertEquals(DirectorSongs.SECTION_SIZE, section.size)
            assertTrue(section.groupBy { it.artist }.all { it.value.size <= 2 })
            section.zipWithNext { a, b -> assertFalse("$section", a.artist == b.artist) }
        }
    }

    @Test
    fun aSectionOfOneArtistDoesNotRepeatSongs() {
        val options = (1L..8L).map { song(it, "Zoé") } + song(20, "Zoé", "Canción 1")
        val section = DirectorSongs.pickSection(options, maxPerArtist = 5, random = Random(3))
        assertEquals(5, section.size)
        assertEquals(5, section.map { it.title }.distinct().size)
    }

    private val sections = listOf(
        DirectorSection(0, DirectorTheme.Month(YearMonth.of(2026, 1)), listOf(1, 2, 3), "Zoé"),
        DirectorSection(1, DirectorTheme.CloseTo("Porter", isFromLike = true), listOf(4, 5, 6), "Siddhartha"),
        DirectorSection(2, DirectorTheme.Request("Algo: de\tZoé"), listOf(7), "Zoé"),
    )

    @Test
    fun aRunIsSavedAndComesBack() {
        val restored = DirectorRun.decode(DirectorRun.encode(sections))
        assertEquals(sections.take(2), restored.take(2))
        assertEquals(DirectorTheme.Request("Algo: de Zoé"), restored[2].theme)
        assertTrue(DirectorRun.decode("cualquier cosa\n\n1\t\tZoé\tfavorites\nx\t1\tZoé\tfavorites\n1\t1\tZoé\tno_existe").isEmpty())
    }

    @Test
    fun everyThemeSurvivesBeingSaved() {
        listOf(
            DirectorTheme.Favorites, DirectorTheme.Month(YearMonth.of(2025, 12)), DirectorTheme.Weekday(DayOfWeek.SUNDAY), DirectorTheme.Forgotten,
            DirectorTheme.ArtistTime("AC/DC: En vivo"), DirectorTheme.CloseTo("Zoé"), DirectorTheme.CloseTo("Zoé", isFromLike = true), DirectorTheme.Genre("cumbia"),
            DirectorTheme.Fresh, DirectorTheme.Unplayed, DirectorTheme.Trending, DirectorTheme.Request("Zoé"),
        ).forEach { assertEquals(it, DirectorTheme.decode(it.encoded())) }
        assertNull(DirectorTheme.decode("month:enero"))
    }

    @Test
    fun theQueueIsSplitByTheme() {
        val state = DirectorState(isActive = true, sections = sections, current = sections[0])
        assertEquals(sections[1], state.next)
        // La 99 se añadió a mano y se queda con el tema que la rodea.
        val groups = state.byTheme(listOf(3L, 99L, 4L, 5L)) { it }
        assertEquals(listOf(sections[0] to listOf(3L, 99L), sections[1] to listOf(4L, 5L)), groups)
        assertEquals(listOf(null to listOf(98L), sections[2] to listOf(7L)), state.byTheme(listOf(98L, 7L)) { it })
        assertTrue(state.byTheme(emptyList<Long>()) { it }.isEmpty())
    }

    // ── Voz ──────────────────────────────────────────────────────────────────

    @Test
    fun itSpeaksTheSpanishOfThePhone() {
        fun spoken(tag: String) = spokenLocales(Locale.forLanguageTag(tag)).first().toLanguageTag()
        assertEquals("es-US", spoken("es-MX"))
        assertEquals("es-US", spoken("es-419"))
        assertEquals("es-ES", spoken("es-ES"))
        assertEquals("en-US", spoken("en"))
        assertEquals("en-GB", spoken("en-GB"))
    }

    /** Un teléfono compatible con la app de voz sin actualizar salía como "no compatible". */
    @Test
    fun onlyGoogleCanSayThatAPhoneCannotSpeak() {
        fun unavailable(reason: Int?) = voiceStatus(FeatureStatus.UNAVAILABLE, reason)
        assertEquals(SoundlyVoiceState.Status.OUTDATED, unavailable(UnavailableReason.SPEECH_SERVICES_OUTDATED))
        assertEquals(SoundlyVoiceState.Status.OUTDATED, unavailable(UnavailableReason.SPEECH_SERVICES_MISSING))
        assertEquals(SoundlyVoiceState.Status.UNSUPPORTED, unavailable(UnavailableReason.DEVICE_UNSUPPORTED))
        assertEquals(SoundlyVoiceState.Status.UNREACHABLE, unavailable(UnavailableReason.TEMPORARY_ERROR))
        assertEquals(SoundlyVoiceState.Status.UNREACHABLE, voiceStatus(null, null))
        assertEquals(SoundlyVoiceState.Status.READY, voiceStatus(FeatureStatus.AVAILABLE, UnavailableReason.NONE))
        assertEquals(SoundlyVoiceState.Status.DOWNLOADABLE, voiceStatus(FeatureStatus.DOWNLOADABLE, UnavailableReason.NONE))
    }

    /** Con datos móviles Google la deja en cola y lo cuenta como un fallo: Ajustes se quedaba en "0 B" sin salida. */
    @Test
    fun aQueuedVoiceIsNotAFailure() {
        fun failed(message: String) = DownloadStatus.DownloadFailed(GenAiException(message, null, 8)).problem
        assertEquals(null, failed("Model download is scheduled"))
        assertTrue(failed("Model download failed with reason: 4").orEmpty().contains("reason: 4"))

        val state = listOf(DownloadStatus.DownloadStarted(40L), DownloadStatus.DownloadProgress(12L))
            .fold(SoundlyVoiceState(SoundlyVoiceState.Status.DOWNLOADING)) { now, progress -> now.received(progress) }
        assertEquals(12L to 40L, state.downloadedBytes to state.totalBytes)
        assertTrue(state.status.isComing && state.status.isUsable)
        assertTrue(SoundlyVoiceState.Status.READY.isUsable && !SoundlyVoiceState.Status.READY.isComing)
    }

    /** «NullPointerException» a secas no decía en qué parte fallaba. */
    @Test
    fun aVoiceFailureSaysWhereItHappened() {
        val error = NullPointerException().apply { stackTrace = arrayOf(StackTraceElement("com.google.mlkit.Logger", "start", null, 8)) }
        assertEquals("NullPointerException · Logger.start:8", describe(error))
        assertEquals("NullPointerException", describe(NullPointerException().apply { stackTrace = emptyArray() }))

        val log = """
            --------- beginning of main
            Failed to query voice availability
            io.grpc.StatusException: UNAVAILABLE
            	at io.grpc.Status.asException(Status.java:541)
            Caused by: java.lang.SecurityException: not allowed to bind
            	... 12 more
        """.trimIndent()
        assertEquals("java.lang.SecurityException: not allowed to bind", lastCause(log.lineSequence()))
        assertEquals(null, lastCause(sequenceOf("--------- beginning of main")))
    }
}
