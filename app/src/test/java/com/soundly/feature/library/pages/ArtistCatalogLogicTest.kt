package com.soundly.feature.library.pages

import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistCatalogLogicTest {

    private fun item(id: String, type: ResultType) = CloudHomeItem(
        id = id,
        title = "Item $id",
        subtitle = "Artist",
        thumbnailUrl = "",
        type = type,
    )

    @Test
    fun `resolveArtistCatalogKind respects explicit core categories`() {
        assertEquals(ArtistCatalogKind.SONGS, resolveArtistCatalogKind("songs", emptyList()))
        assertEquals(ArtistCatalogKind.VIDEOS, resolveArtistCatalogKind("videos", emptyList()))
        assertEquals(ArtistCatalogKind.ALBUMS, resolveArtistCatalogKind("albums", emptyList()))
        assertEquals(ArtistCatalogKind.ALBUMS, resolveArtistCatalogKind("singles", emptyList()))
    }

    @Test
    fun `resolveArtistCatalogKind infers kind from extra section items`() {
        val artists = listOf(item("a1", ResultType.ARTIST), item("a2", ResultType.ARTIST))
        assertEquals(ArtistCatalogKind.ARTISTS, resolveArtistCatalogKind("fans_also_like", artists))

        val videos = listOf(item("v1", ResultType.VIDEO), item("v2", ResultType.VIDEO))
        assertEquals(ArtistCatalogKind.VIDEOS, resolveArtistCatalogKind("live", videos))

        val songs = listOf(item("s1", ResultType.SONG), item("s2", ResultType.SONG), item("v1", ResultType.VIDEO))
        assertEquals(ArtistCatalogKind.SONGS, resolveArtistCatalogKind("featured_tracks", songs))

        val playlists = listOf(item("p1", ResultType.PLAYLIST), item("p2", ResultType.PLAYLIST))
        assertEquals(ArtistCatalogKind.PLAYLISTS, resolveArtistCatalogKind("featured_on", playlists))

        val mixed = listOf(item("a1", ResultType.ALBUM), item("p1", ResultType.PLAYLIST))
        assertEquals(ArtistCatalogKind.MIXED, resolveArtistCatalogKind("other", mixed))
        assertEquals(ArtistCatalogKind.MIXED, resolveArtistCatalogKind("other", emptyList()))
    }

    @Test
    fun `classifyArtistSectionCategory normalizes Spanish and English titles`() {
        assertEquals("songs", classifyArtistSectionCategory("Canciones más escuchadas"))
        assertEquals("albums", classifyArtistSectionCategory("Álbumes"))
        assertEquals("singles", classifyArtistSectionCategory("Sencillos y EPs"))
        assertEquals("videos", classifyArtistSectionCategory("Vídeos musicales"))
    }

    @Test
    fun `toHighResArtworkUrl upscales YouTube thumbnails cleanly`() {
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w1080-h1080-l90-rj",
            "https://lh3.googleusercontent.com/abc123=w120-h120-l90-rj".toHighResArtworkUrl(),
        )
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg",
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg?sqp=123".toHighResArtworkUrl(),
        )
        assertEquals("", "".toHighResArtworkUrl())
    }
}
