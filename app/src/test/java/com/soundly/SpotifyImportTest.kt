package com.soundly

import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.spotify.SpotifyImporter
import com.soundly.data.spotify.SpotifyTrackMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpotifyImportTest {

    @Test
    fun parsePlaylistId_acceptsStandardAndRegionalAndUriFormats() {
        val validId = "37i9dQZF1DXcBWIGoYBM5M"
        assertEquals(
            validId,
            SpotifyImporter.parsePlaylistId("https://open.spotify.com/playlist/$validId?si=abc123")
        )
        assertEquals(
            validId,
            SpotifyImporter.parsePlaylistId("  https://open.spotify.com/intl-es/playlist/$validId/  ")
        )
        assertEquals(
            validId,
            SpotifyImporter.parsePlaylistId("spotify:playlist:$validId")
        )
    }

    @Test
    fun parsePlaylistId_rejectsNonPlaylistOrExternalHosts() {
        assertNull(SpotifyImporter.parsePlaylistId(""))
        assertNull(SpotifyImporter.parsePlaylistId("https://open.spotify.com/track/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(SpotifyImporter.parsePlaylistId("https://open.spotify.com/album/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(SpotifyImporter.parsePlaylistId("https://evil.example.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertNull(SpotifyImporter.parsePlaylistId("https://open.spotify.com/playlist/too_short"))
    }

    @Test
    fun trackMatcher_prefersStudioOriginalOverLiveOrRemix() {
        val remix = CloudSong(
            id = "remix_1",
            title = "vampire (sped up remix)",
            artist = "Olivia Rodrigo",
            album = "GUTS",
            duration = "2:45",
            thumbnailUrl = "",
            streamUrl = null,
            videoUrl = "https://youtube.com/watch?v=remix_1",
            durationSeconds = 165,
            resultType = ResultType.SONG
        )
        val live = CloudSong(
            id = "live_1",
            title = "vampire (Live from Paris)",
            artist = "Olivia Rodrigo",
            album = "Live",
            duration = "3:50",
            thumbnailUrl = "",
            streamUrl = null,
            videoUrl = "https://youtube.com/watch?v=live_1",
            durationSeconds = 230,
            resultType = ResultType.SONG
        )
        val studio = CloudSong(
            id = "studio_1",
            title = "vampire",
            artist = "Olivia Rodrigo",
            album = "GUTS",
            duration = "3:39",
            thumbnailUrl = "",
            streamUrl = null,
            videoUrl = "https://youtube.com/watch?v=studio_1",
            durationSeconds = 219,
            resultType = ResultType.SONG
        )

        val chosen = SpotifyTrackMatcher.best(
            candidates = listOf(remix, live, studio),
            target = SpotifyTrackMatcher.Target(
                title = "vampire",
                artist = "Olivia Rodrigo",
                durationSec = 219,
                album = "GUTS"
            )
        )
        assertEquals("studio_1", chosen?.id)
    }

    @Test
    fun trackMatcher_prefersMatchingArtistOverWrongArtist() {
        val wrongArtist = CloudSong(
            id = "cover_1",
            title = "bad idea right?",
            artist = "Random Cover Band",
            album = "Covers",
            duration = "3:04",
            thumbnailUrl = "",
            streamUrl = null,
            videoUrl = "https://youtube.com/watch?v=cover_1",
            durationSeconds = 184,
            resultType = ResultType.SONG
        )
        val official = CloudSong(
            id = "official_1",
            title = "bad idea right?",
            artist = "Olivia Rodrigo",
            album = "GUTS",
            duration = "3:04",
            thumbnailUrl = "",
            streamUrl = null,
            videoUrl = "https://youtube.com/watch?v=official_1",
            durationSeconds = 184,
            resultType = ResultType.SONG
        )

        val chosen = SpotifyTrackMatcher.best(
            candidates = listOf(wrongArtist, official),
            target = SpotifyTrackMatcher.Target(
                title = "bad idea right?",
                artist = "Olivia Rodrigo",
                durationSec = 184,
                album = "GUTS"
            )
        )
        assertEquals("official_1", chosen?.id)
    }
}
