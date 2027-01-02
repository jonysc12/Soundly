package com.soundly.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfficialVideoPickerTest {

    private fun official(id: String, title: String, artist: String) =
        MusicVideoCandidate(id, title, artist, "MUSIC_VIDEO_TYPE_OMV")

    private fun fan(id: String, title: String, artist: String) =
        MusicVideoCandidate(id, title, artist, "MUSIC_VIDEO_TYPE_UGC")

    private fun pick(title: String, artist: String, vararg videos: MusicVideoCandidate): String? =
        OfficialVideoPicker.pick(videos.toList(), title, artist)?.videoId

    @Test
    fun onlyTheOfficialUploadCounts() {
        val fans = arrayOf(
            fan("lyrics", "Sabrina Carpenter - Tears (Lyrics)", "Musixa"),
            fan("fake", "Sabrina Carpenter - Tears (Official Video)", "Un fan"),
        )
        assertEquals(
            "real",
            pick("Tears", "Sabrina Carpenter", *fans, official("real", "Tears (Official Video)", "Sabrina Carpenter")),
        )
        assertNull(pick("Tears", "Sabrina Carpenter", *fans))
    }

    @Test
    fun otherVersionsAreNotTheVideoclip() {
        assertNull(
            pick(
                "Tears", "Sabrina Carpenter",
                official("live", "Tears (Live from the Short n' Sweet Tour)", "Sabrina Carpenter"),
                official("lyric", "Tears (Official Lyric Video)", "Sabrina Carpenter"),
                official("audio", "Tears (Official Audio)", "Sabrina Carpenter"),
                official("acoustic", "Tears (Acoustic Video)", "Sabrina Carpenter"),
            ),
        )
    }

    @Test
    fun aSongNamedLikeAVersionIsStillFound() {
        assertEquals("x", pick("Live Forever", "Oasis", official("x", "Oasis - Live Forever (Official Video)", "Oasis")))
        assertEquals("y", pick("Alive", "Sia", official("y", "Sia - Alive (Official Video)", "Sia")))
    }

    @Test
    fun shortTitlesDoNotMatchLongerOnes() {
        val other = official("away", "Run Away (Official Video)", "Artista")
        assertNull(pick("Run", "Artista", other))
        assertEquals("run", pick("Run", "Artista", other, official("run", "Artista - Run (Official Video)", "Artista")))
        assertNull(pick("If", "Artista", official("x", "Life (Official Video)", "Artista")))
    }

    @Test
    fun anyOfTheArtistsIsEnough() {
        val video = official("tqg", "KAROL G, Shakira - TQG (Official Video)", "KAROL G")
        assertEquals("tqg", pick("TQG", "Shakira & KAROL G", video))
        assertEquals("tqg", pick("TQG (feat. Shakira)", "KAROL G", video))
        assertNull(pick("TQG", "Otra Persona", video))
        assertEquals("v", pick("Tears", "Sabrina Carpenter", official("v", "Tears (Official Video)", "SabrinaCarpenterVEVO")))
        assertEquals("s", pick("September", "Earth, Wind & Fire", official("s", "September (Official HD Video)", "Earth, Wind & Fire")))
    }

    @Test
    fun accentsAndOtherAlphabets() {
        assertEquals(
            "titi",
            pick("Tití Me Preguntó", "Bad Bunny", official("titi", "Bad Bunny - Titi Me Pregunto (Video Oficial) | Un Verano Sin Ti", "Bad Bunny")),
        )
        assertEquals("yoru", pick("夜に駆ける", "YOASOBI", official("yoru", "YOASOBI「夜に駆ける」 Official Music Video", "Ayase / YOASOBI")))
        assertNull(pick("夜に駆ける", "YOASOBI", official("idol", "YOASOBI「アイドル」 Official Music Video", "Ayase / YOASOBI")))
        assertEquals("dyn", pick("Dynamite", "BTS", official("dyn", "BTS (방탄소년단) 'Dynamite' Official MV", "HYBE LABELS, BTS")))
    }

    @Test
    fun theClipBeatsTheVisualizerAndYouTubeOrderBreaksTies() {
        val visualizer = official("vis", "Tears (Official Visualizer)", "Sabrina Carpenter")
        val plain = official("plain", "Tears", "Sabrina Carpenter")
        val clip = official("clip", "Tears (Official Music Video)", "Sabrina Carpenter")
        assertEquals("clip", pick("Tears", "Sabrina Carpenter", visualizer, plain, clip))
        assertEquals("plain", pick("Tears", "Sabrina Carpenter", visualizer, plain))
        assertEquals("vis", pick("Tears", "Sabrina Carpenter", visualizer))
        assertEquals("clip", pick("Tears", "Sabrina Carpenter", clip, clip.copy(videoId = "second")))
    }

    @Test
    fun remasterTagsAndLongTitles() {
        assertEquals("a", pick("Africa - 2018 Remaster", "TOTO", official("a", "Toto - Africa (Official HD Video)", "TOTO")))
        assertEquals(
            "s53",
            pick("Shakira: Bzrp Music Sessions, Vol. 53", "Bizarrap, Shakira", official("s53", "SHAKIRA || BZRP Music Sessions #53", "Bizarrap")),
        )
    }
}
