package com.soundly.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicLinkTest {
    private val id = "dQw4w9WgXcQ"
    private val track = MusicLink.Track(id)

    @Test
    fun `every shape of a song link gives the same song`() {
        listOf(
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=abc_DEF-123",
            "http://www.youtube.com/watch?v=$id",
            "https://m.youtube.com/watch?feature=share&v=$id",
            "https://music.youtube.com/watch?v=$id&si=xyz",
            "https://youtube.com/shorts/$id?feature=share",
            "https://www.youtube.com/live/$id",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube-nocookie.com/embed/$id",
            "https://www.youtube.com/v/$id",
            "https://www.youtube.com/attribution_link?a=x&u=%2Fwatch%3Fv%3D$id%26feature%3Dshare",
            "vnd.youtube:$id",
            "vnd.youtube://www.youtube.com/watch?v=$id",
        ).forEach { assertEquals(it, track, MusicLink.parse(it)) }
    }

    @Test
    fun `the start time is read in every format`() {
        assertEquals(90, (MusicLink.parse("https://youtu.be/$id?t=90") as MusicLink.Track).startSeconds)
        assertEquals(90, (MusicLink.parse("https://youtu.be/$id?t=90s") as MusicLink.Track).startSeconds)
        assertEquals(3723, (MusicLink.parse("https://www.youtube.com/watch?v=$id&t=1h2m3s") as MusicLink.Track).startSeconds)
        assertEquals(12, (MusicLink.parse("https://www.youtube.com/embed/$id?start=12") as MusicLink.Track).startSeconds)
        assertEquals(0, (MusicLink.parse("https://youtu.be/$id?t=pronto") as MusicLink.Track).startSeconds)
    }

    @Test
    fun `a song inside a playlist keeps the playlist but not a mix`() {
        assertEquals(MusicLink.Track(id, playlistId = "PLabc123"), MusicLink.parse("https://www.youtube.com/watch?v=$id&list=PLabc123&index=4"))
        assertEquals(track, MusicLink.parse("https://music.youtube.com/watch?v=$id&list=RDAMVM$id"))
    }

    @Test
    fun `playlists albums artists and searches`() {
        assertEquals(MusicLink.Playlist("PLabc123"), MusicLink.parse("https://music.youtube.com/playlist?list=PLabc123&si=x"))
        assertEquals(MusicLink.Playlist("OLAK5uy_abc"), MusicLink.parse("https://music.youtube.com/playlist?list=OLAK5uy_abc"))
        assertEquals(MusicLink.Playlist("RDCLAK5uy_abc"), MusicLink.parse("https://music.youtube.com/playlist?list=RDCLAK5uy_abc"))
        assertEquals(MusicLink.Playlist("PLabc123"), MusicLink.parse("https://music.youtube.com/browse/VLPLabc123"))
        assertEquals(MusicLink.Playlist("PLabc123"), MusicLink.parse("https://www.youtube.com/embed/videoseries?list=PLabc123"))
        assertEquals(track, MusicLink.parse("https://www.youtube.com/playlist?list=RD$id"))
        assertEquals(MusicLink.Album("MPREb_abc"), MusicLink.parse("https://music.youtube.com/browse/MPREb_abc"))
        assertEquals(MusicLink.Artist("UCabc-1"), MusicLink.parse("https://music.youtube.com/channel/UCabc-1"))
        assertEquals(MusicLink.Search("bad bunny"), MusicLink.parse("https://music.youtube.com/search?q=bad+bunny"))
    }

    @Test
    fun `the link is found inside what other apps share`() {
        assertEquals(track, MusicLink.find("Mira esto: https://youtu.be/$id?si=abc, está genial"))
        assertEquals(track, MusicLink.find("youtube.com/watch?v=$id"))
        assertEquals(track, MusicLink.find("https://ejemplo.com/a y luego (https://youtu.be/$id)"))
    }

    @Test
    fun `anything else is not ours`() {
        listOf(
            "https://ejemplo.com/watch?v=$id",
            "https://youtube.com.ejemplo.com/watch?v=$id",
            "https://www.youtube.com/",
            "https://www.youtube.com/watch?v=corto",
            "https://www.youtube.com/results?search_query=queen",
            "hola, ¿qué tal?",
            "",
        ).forEach { assertNull(it, MusicLink.find(it)) }
    }
}
