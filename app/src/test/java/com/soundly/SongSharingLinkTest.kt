package com.soundly

import com.soundly.feature.library.components.youtubeShareUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SongSharingLinkTest {
    private val id = "dQw4w9WgXcQ"
    private val expected = "https://music.youtube.com/watch?v=$id"

    @Test fun acceptsPublicSongUrlsWithoutSharingExtraTrackingParameters() {
        listOf(
            "https://www.youtube.com/watch?v=$id&list=PL_other",
            "https://music.youtube.com/watch?v=$id&si=tracking",
            "https://youtu.be/$id?t=30",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/embed/$id",
        ).forEach { assertEquals(expected, youtubeShareUrl(it, null)) }
    }

    @Test fun usesKnownVideoIdInsteadOfExpiringAudioUrl() {
        assertEquals(expected, youtubeShareUrl("https://audio.googlevideo.com/videoplayback?expire=1&sig=secret", id))
    }

    @Test fun doesNotMistakeLocalFilesOrOtherSitesForYoutubeLinks() {
        listOf("/storage/emulated/0/Music/song.mp3", "content://media/external/audio/media/12",
            "https://notyoutube.com/watch?v=$id", "https://example.com/watch?v=$id",
            "https://music.youtube.com/watch?v=invalid", "https://audio.googlevideo.com/videoplayback?sig=secret",
        ).forEach { assertNull(youtubeShareUrl(it, null)) }
    }
}
