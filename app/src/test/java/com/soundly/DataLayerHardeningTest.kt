package com.soundly

import com.soundly.data.local.CloudTrackEntity
import com.soundly.data.local.FavoriteAlbumEntity
import com.soundly.data.local.FavoriteArtistEntity
import com.soundly.data.local.FavoriteSongEntity
import com.soundly.data.local.JoinedSongRow
import com.soundly.data.local.PlayEventEntity
import com.soundly.data.local.PlayHistoryEntity
import com.soundly.data.local.PlaylistEntity
import com.soundly.data.local.PlaylistSongEntity
import com.soundly.data.local.SongEntity
import com.soundly.data.local.SoundlyDatabase
import com.soundly.data.local.TasteSignalEntity
import com.soundly.data.local.mapper.toDomain
import com.soundly.data.local.mapper.toEntity
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.data.repository.CatalogAdaptationScorer
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MoodFilterKind
import com.soundly.data.repository.TrackVibeFeatures
import com.soundly.data.service.PlaylistImportService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets

class DataLayerHardeningTest {

    @Test
    fun songMappers_roundTripLocalEntitiesAndNormalizeCloudRows() {
        val original = Song(
            id = 42L,
            title = "Midnight City",
            artist = "M83",
            artistId = 7L,
            album = "Hurry Up, We're Dreaming",
            albumId = 9L,
            dateAdded = 1700000L,
            duration = 243_000L,
            path = "/storage/emulated/0/Music/midnight.flac",
        )
        val entity = original.toEntity()
        assertEquals("midnight city", entity.titleNormalized)
        assertEquals(original, entity.toDomain())

        val cloudRow = JoinedSongRow(
            id = 999L,
            title = "Cloud Song",
            artist = "Daft Punk",
            artistId = 0L,
            album = "",
            albumId = 0L,
            dateAdded = 1700001L,
            duration = 190_000L,
            path = "",
            thumbnailUrl = "   ",
            videoId = "abcdefghijk",
            isLocal = false,
        )
        val cloudDomain = cloudRow.toDomain()
        assertEquals("https://www.youtube.com/watch?v=abcdefghijk", cloudDomain.path)
        assertEquals("Soundly Cloud", cloudDomain.album)
        assertNull(cloudDomain.thumbnailUrl)
        assertEquals(generateArtistId("Daft Punk"), cloudDomain.artistId)
    }

    @Test
    fun playlistImportService_enforces512KbBoundEvenWhenContentLengthIsUnknown() {
        val limit = 512 * 1024
        assertTrue(PlaylistImportService.isDeclaredSizeAllowed(PlaylistImportService.UNKNOWN_LENGTH))
        assertTrue(PlaylistImportService.isDeclaredSizeAllowed(null))
        assertTrue(PlaylistImportService.isDeclaredSizeAllowed(limit.toLong()))
        assertFalse(PlaylistImportService.isDeclaredSizeAllowed(0L))
        assertFalse(PlaylistImportService.isDeclaredSizeAllowed(limit + 1L))

        val exactBytes = ByteArray(limit) { 'A'.code.toByte() }
        assertEquals(limit, PlaylistImportService.readBoundedBytes(ByteArrayInputStream(exactBytes)).size)

        val oversizedBytes = ByteArray(limit + 1) { 'B'.code.toByte() }
        var failed = false
        try {
            PlaylistImportService.readBoundedBytes(ByteArrayInputStream(oversizedBytes))
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue("Expected oversized stream (>512 KB) to throw", failed)

        val m3u = """
            #EXTM3U
            #EXTINF:210,Nujabes - Feather
            C:\Music\Nujabes\Feather.mp3
            #EXTINF:185,Horizon
            /sdcard/Music/Horizon.flac
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        val parsed = PlaylistImportService.parseM3U(ByteArrayInputStream(m3u))
        assertEquals(2, parsed.size)
        assertEquals("Nujabes", parsed[0].artist)
        assertEquals("Feather", parsed[0].title)

        val library = listOf(
            Song(1L, "Feather", "Nujabes", 1L, "Modal Soul", 1L, 0L, 210_000L, "C:/Music/Nujabes/Feather.mp3"),
            Song(2L, "Horizon", "Daft Punk", 2L, "Discovery", 2L, 0L, 185_000L, "/other/Horizon.flac"),
        )
        assertEquals(1L, PlaylistImportService.findMatch(parsed[0], library.associateBy { it.path }, emptyMap(), emptyMap())?.id)
        assertEquals(
            2L,
            PlaylistImportService.findMatch(
                parsed[1],
                emptyMap(),
                library.groupBy { PlaylistImportService.getFileNameWithoutExtension(it.path).lowercase() },
                emptyMap()
            )?.id
        )
    }

    @Test
    fun roomSchema11_matchesEntitiesFieldsAndCompositeIndices() {
        val candidates = listOf(
            File("schemas/com.soundly.data.local.SoundlyDatabase/11.json"),
            File("app/schemas/com.soundly.data.local.SoundlyDatabase/11.json"),
        )
        val schemaFile = candidates.firstOrNull { it.isFile }
        assertNotNull("Expected Room schema 11.json at schemas/ or app/schemas/", schemaFile)
        val jsonText = schemaFile!!.readText(StandardCharsets.UTF_8)

        assertTrue(jsonText.contains("\"version\": 11"))
        assertTrue(jsonText.contains("\"identityHash\": \"a210e24c7d53c35fc03237ae5bf48a94\""))

        val expectedTablesAndFields: Map<String, Set<String>> = mapOf(
            "songs" to SongEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "favorite_songs" to FavoriteSongEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "favorite_albums" to FavoriteAlbumEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "favorite_artists" to FavoriteArtistEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "playlists" to PlaylistEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "playlist_songs" to PlaylistSongEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "play_history" to PlayHistoryEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "play_events" to PlayEventEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "cloud_tracks" to CloudTrackEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
            "taste_signals" to TasteSignalEntity::class.java.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet(),
        )

        expectedTablesAndFields.forEach { (table, fields) ->
            assertTrue("Missing table $table in 11.json", jsonText.contains("\"tableName\": \"$table\""))
            fields.filterNot { it.startsWith("$") }.forEach { fieldName ->
                assertTrue(
                    "Missing column/field '$fieldName' for table '$table' in 11.json",
                    jsonText.contains("\"fieldPath\": \"$fieldName\"")
                )
            }
        }

        val compositeIndices = listOf(
            "index_songs_titleNormalized_id",
            "index_songs_dateAdded_titleNormalized",
            "index_playlist_songs_profileId_addedAt",
            "index_play_history_profileId_lastPlayedAt",
            "index_play_history_profileId_playCount",
            "index_play_events_profileId_timestamp",
            "index_taste_signals_profileId_timestamp",
        )
        compositeIndices.forEach { idx ->
            assertTrue("Missing composite index $idx in 11.json", jsonText.contains("\"name\": \"$idx\""))
        }
        assertEquals(10, SoundlyDatabase.MIGRATION_10_11.startVersion)
        assertEquals(11, SoundlyDatabase.MIGRATION_10_11.endVersion)
    }

    @Test
    fun catalogAdaptationScorer_enforcesDiversityCapsMoodsAndSimilarity() {
        assertEquals(MoodFilterKind.ALL, CatalogAdaptationScorer.moodFromHomeParams(null))
        assertEquals(MoodFilterKind.ALL, CatalogAdaptationScorer.moodFromHomeParams("unknown_param"))
        assertEquals(
            listOf("daft punk", "pharrell williams", "nile rodgers"),
            CatalogAdaptationScorer.extractSplitArtists("Daft Punk feat. Pharrell Williams & Nile Rodgers")
        )

        val sameVibe = TrackVibeFeatures(bpm = 120f, energy = 0.8f, danceability = 0.7f, brightness = 0.6f)
        val distantVibe = TrackVibeFeatures(bpm = 65f, energy = 0.1f, danceability = 0.2f, brightness = 0.2f, minor = true)
        assertEquals(1.0f, CatalogAdaptationScorer.vibeSimilarity(sameVibe, sameVibe), 1e-5f)
        assertTrue(CatalogAdaptationScorer.vibeSimilarity(sameVibe, distantVibe) < 0.5f)

        val songs = listOf(
            Song(1L, "Track 1", "Same Artist", 1L, "A", 1L, 0L, 180_000L, "/1.mp3"),
            Song(2L, "Track 2", "Same Artist", 1L, "A", 1L, 0L, 180_000L, "/2.mp3"),
            Song(3L, "Track 3", "Same Artist", 1L, "A", 1L, 0L, 180_000L, "/3.mp3"),
            Song(4L, "Track 4", "Second Artist", 2L, "B", 2L, 0L, 180_000L, "/4.mp3"),
        )
        val profile = LocalTasteProfile(
            artistScores = mapOf("same artist" to 5f, "second artist" to 1f),
            hasPersonalData = true,
        )
        val selected = CatalogAdaptationScorer.selectAdaptiveLocalRecommendations(
            allSongs = songs,
            profile = profile,
            recentIds = emptySet(),
            limit = 3,
            maxPerArtist = 2,
        )
        assertEquals(3, selected.size)
        assertEquals(2, selected.count { it.artist == "Same Artist" })
        assertTrue(selected.any { it.artist == "Second Artist" })
    }
}
