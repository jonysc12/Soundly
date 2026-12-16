package com.soundly

import com.soundly.data.importer.ImportProvider
import com.soundly.data.importer.MultiProviderLinkImporter
import com.soundly.data.model.Song
import com.soundly.feature.home.TopPick
import com.soundly.feature.home.TopPickKind
import com.soundly.feature.home.TopPickMood
import com.soundly.feature.home.TopPicksEngine
import com.soundly.player.QueueTier
import com.soundly.ui.componentes.QueueSection
import com.soundly.ui.componentes.edgeScrollSpeed
import com.soundly.ui.componentes.splitQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import kotlin.random.Random

class NextSongsAndImportTest {

    private fun song(id: Long, title: String = "Song $id") = Song(
        id = id,
        title = title,
        artist = "Artist $id",
        artistId = id,
        album = "Album",
        albumId = id,
        dateAdded = 0L,
        duration = 180_000L,
        path = "",
    )

    @Test
    fun `splitQueue separates history user context and autoplay cleanly`() {
        val queue = listOf(song(1), song(2), song(3), song(4), song(5), song(6))
        val tiers = listOf(
            QueueTier.CONTEXT,     // 0: history
            QueueTier.CONTEXT,     // 1: current
            QueueTier.USER_QUEUE,  // 2: user
            QueueTier.CONTEXT,     // 3: context
            QueueTier.AUTOPLAY,    // 4: autoplay
            QueueTier.AUTOPLAY,    // 5: autoplay
        )
        val split = splitQueue(queue, tiers, currentIndex = 1)
        assertEquals(listOf(0), split.history.map { it.timelineIndex })
        assertEquals(listOf(2), split.user.map { it.timelineIndex })
        assertEquals(listOf(3), split.context.map { it.timelineIndex })
        assertEquals(listOf(4, 5), split.autoplay.map { it.timelineIndex })
        assertEquals(QueueSection.USER, split.user.first().section)
        assertEquals(QueueSection.CONTEXT, split.context.first().section)
        assertEquals(QueueSection.AUTOPLAY, split.autoplay.first().section)
        // Toolbar (1) + History header (1) + 1 history item = index 3
        assertEquals(3, split.firstUpcomingItemIndex(hasTopToolbar = true))
    }

    @Test
    fun `splitQueue keeps unique keys for duplicate songs in same section`() {
        val dup = song(42)
        val queue = listOf(song(1), dup, dup)
        val tiers = listOf(QueueTier.CONTEXT, QueueTier.USER_QUEUE, QueueTier.USER_QUEUE)
        val split = splitQueue(queue, tiers, currentIndex = 0)
        assertEquals(2, split.user.size)
        assertTrue(split.user[0].key != split.user[1].key)
    }

    @Test
    fun `edgeScrollSpeed returns zero outside edge zones and signed speed near edges`() {
        assertEquals(0f, edgeScrollSpeed(200f, 260f, 0, 800, zone = 40f, speed = 300f), 0.01f)
        assertTrue(edgeScrollSpeed(10f, 70f, 0, 800, zone = 40f, speed = 300f) < 0f)
        assertTrue(edgeScrollSpeed(730f, 790f, 0, 800, zone = 40f, speed = 300f) > 0f)
    }

    @Test
    fun `detectLinkProvider identifies all five supported services and share text`() {
        assertEquals(
            ImportProvider.SPOTIFY,
            MultiProviderLinkImporter.detectLinkProvider("Check this out! https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=abc"),
        )
        assertEquals(
            ImportProvider.APPLE_MUSIC,
            MultiProviderLinkImporter.detectLinkProvider("https://music.apple.com/mx/playlist/favoritas/pl.u-12345"),
        )
        assertEquals(
            ImportProvider.YOUTUBE_MUSIC,
            MultiProviderLinkImporter.detectLinkProvider("https://music.youtube.com/playlist?list=PL123456"),
        )
        assertEquals(
            ImportProvider.DEEZER,
            MultiProviderLinkImporter.detectLinkProvider("https://www.deezer.com/es/playlist/908622995"),
        )
        assertEquals(
            ImportProvider.SOUNDCLOUD,
            MultiProviderLinkImporter.detectLinkProvider("https://soundcloud.com/user/sets/chill-vibes"),
        )
        assertNull(MultiProviderLinkImporter.detectLinkProvider("https://example.com/playlist/123"))
    }

    @Test
    fun `extractLinkUrl strips surrounding share text and trailing punctuation`() {
        val url = MultiProviderLinkImporter.extractLinkUrl("Mira mi lista (https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M).")
        assertEquals("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", url)
    }

    @Test
    fun `TopPicksEngine moodForTime rotates away from excluded moods on refresh`() {
        val morning = LocalDateTime.of(2026, 11, 25, 8, 30)
        val night = LocalDateTime.of(2026, 11, 25, 23, 15)
        assertEquals("2026-11-25T08", TopPicksEngine.currentHourSlot(morning))
        assertEquals(TopPicksEngine.moodForTime(morning), TopPicksEngine.moodForTime(morning.plusMinutes(20)))
        assertTrue(
            TopPicksEngine.moodForTime(night) in setOf(
                TopPickMood.AFTER_HOURS,
                TopPickMood.CHILL,
                TopPickMood.SLEEP,
                TopPickMood.ALONE_TIME,
                TopPickMood.RELAX,
            ),
        )
        val first = TopPicksEngine.moodForTime(morning)
        val second = TopPicksEngine.moodForTime(
            now = morning,
            excludedPickIds = setOf("mood:${first.name}"),
            rng = Random(42L),
        )
        assertNotEquals(first, second)
    }

    @Test
    fun `TopPicksEngine extractArtistName strips release metadata and counts`() {
        assertEquals("Kenia Os", TopPicksEngine.extractArtistName("Sencillo • Kenia Os • 2026"))
        assertEquals("Gracie Abrams", TopPicksEngine.extractArtistName("Gracie Abrams • 14M reproducciones"))
        assertEquals("Mon Laferte", TopPicksEngine.extractArtistName("Mon Laferte, Natalia Lafourcade"))
        assertEquals("", TopPicksEngine.extractArtistName("Álbum • 2026"))
        assertEquals("", TopPicksEngine.extractArtistName("YouTube Music"))
    }

    @Test
    fun `TopPicksEngine prioritizeFresh puts unseen items ahead of previously shown ones`() {
        val items = listOf("a", "b", "c", "d", "e")
        val excluded = setOf("a", "b", "c")
        val rotated = TopPicksEngine.prioritizeFresh(
            items = items,
            keySelector = { it },
            excludedKeys = excluded,
            rng = Random(1234L),
        )
        assertEquals(setOf("d", "e"), rotated.take(2).toSet())
        assertEquals(setOf("a", "b", "c"), rotated.drop(2).toSet())
    }

    @Test
    fun `TopPicksEngine supports personalized album and mix kinds and handles missing cache safely`() {
        val albumPick = TopPick(
            id = "album:MPREb_123",
            kind = TopPickKind.RECOMMENDED_ALBUM,
            title = "K23",
            subtitle = "Kenia Os • 2022",
            artistName = "Kenia Os",
            reasonArtist = "Kenia Os",
            images = listOf("https://example.com/art.jpg"),
            browseId = "MPREb_123",
        )
        val mixPick = TopPick(
            id = "mix:RDCLAK_1",
            kind = TopPickKind.PERSONAL_MIX,
            title = "Mi Mix 2",
            subtitle = "Mon Laferte, Gracie Abrams y más",
            playlistId = "RDCLAK_1",
        )
        assertEquals(TopPickKind.RECOMMENDED_ALBUM, albumPick.kind)
        assertEquals("Kenia Os", albumPick.reasonArtist)
        assertEquals(TopPickKind.PERSONAL_MIX, mixPick.kind)
        assertNull(TopPicksEngine.readCache(File("non_existent_top_picks_cache.json"), "user_1", "2026-11-25T23"))
    }
}
