package com.soundly.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song
import com.soundly.ui.componentes.CloudLibraryArtistCard
import com.soundly.ui.componentes.CloudPlaylistCardWithSongs
import com.soundly.ui.theme.SoundlyTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CloudLibrarySongsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun slidesIntoAHorizontalCarouselAndFoldsBackAfterIdle() {
        val songs = (1..7).map { CloudHomeItem(it.toString(), "Track $it", "Artist", "", ResultType.SONG) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val openLabel = context.getString(R.string.home_expand_library_songs)
        compose.setContent {
            SoundlyTheme {
                LazyColumn {
                    item {
                        Box(Modifier.width(350.dp)) {
                            CloudLibraryArtistCard(artistName = "Artist", songs = songs, onSongClick = {})
                        }
                    }
                }
            }
        }
        compose.mainClock.autoAdvance = false

        val carousel = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
        val pile = compose.onNodeWithContentDescription(openLabel)
        compose.onNodeWithText(context.getString(R.string.songs_count, songs.size)).assertDoesNotExist()
        carousel.assertDoesNotExist()
        pile.performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Track 1").assertIsDisplayed()
        carousel.performScrollToIndex(6)
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Track 7").assertIsDisplayed()

        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("Track 7").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_200)
        carousel.assertDoesNotExist()
        pile.assertIsDisplayed().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Track 1").assertIsDisplayed()
    }

    @Test
    fun pullingPastTheStartOnlyFoldsTheCarouselWhenReleasedBeyondTheThreshold() {
        val songs = (1..7).map { CloudHomeItem(it.toString(), "Track $it", "Artist", "", ResultType.SONG) }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pile = compose.onNodeWithContentDescription(context.getString(R.string.home_expand_library_songs))
        val backArrow = compose.onNodeWithContentDescription(context.getString(R.string.cd_back))
        val carousel = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
        compose.setContent {
            SoundlyTheme {
                Box(Modifier.width(350.dp)) {
                    CloudLibraryArtistCard(artistName = "Artist", songs = songs, onSongClick = {})
                }
            }
        }
        compose.mainClock.autoAdvance = false
        pile.performClick()
        compose.mainClock.advanceTimeBy(500)
        backArrow.assertDoesNotExist()

        carousel.performTouchInput {
            swipeRight(startX = width * 0.25f, endX = width * 0.39f)
        }
        compose.mainClock.advanceTimeBy(500)
        carousel.assertIsDisplayed()
        backArrow.assertDoesNotExist()

        carousel.performTouchInput {
            down(Offset(width * 0.24f, centerY))
            moveBy(Offset(width * 0.20f, 0f))
            moveBy(Offset(width * 0.35f, 0f))
        }
        compose.mainClock.advanceTimeBy(350)
        backArrow.assertIsDisplayed()
        carousel.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(700)
        carousel.assertDoesNotExist()
        pile.assertIsDisplayed()
    }

    @Test
    fun artworkColorsReachTheBackgroundBelowThePortrait() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val artwork = File.createTempFile("library-artwork-", ".png", context.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(0xFFFF6040.toInt())
                artwork.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                bitmap.recycle()
            }
            val song = CloudHomeItem("1", "Track", "Artist", Uri.fromFile(artwork).toString(), ResultType.SONG)
            compose.setContent {
                SoundlyTheme {
                    Box(Modifier.width(350.dp).testTag("artist_background")) {
                        CloudLibraryArtistCard(artistName = "Artist", songs = listOf(song), onSongClick = {})
                    }
                }
            }

            compose.waitUntil(timeoutMillis = 10_000) {
                val image = compose.onNodeWithTag("artist_background").captureToImage()
                val background = image.toPixelMap()[image.width / 4, image.height * 9 / 10]
                background.red - background.blue > 0.12f
            }
        } finally {
            artwork.delete()
        }
    }

    @Test
    fun playlistCardKeepsItsSizeAndDisappearsWhenEmpty() {
        val count = mutableIntStateOf(1)
        val playlist = CloudHomeItem("PL123", "Playlist", "", "", ResultType.PLAYLIST)
        val songs = (1..4).map { Song(it.toString(), "Track $it", "Artist", "", "", "", null, "") }
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(320.dp).testTag("playlist")) {
                    CloudPlaylistCardWithSongs(
                        playlistItem = playlist,
                        playlistSongs = songs.take(count.intValue),
                        onPlaylistClick = {},
                        onSongClick = {},
                    )
                }
            }
        }

        val card = compose.onNodeWithTag("playlist")
        val initialSize = card.getUnclippedBoundsInRoot()
        compose.runOnIdle { count.intValue = 4 }
        assertEquals(initialSize, card.getUnclippedBoundsInRoot())
        compose.runOnIdle { count.intValue = 0 }
        compose.onNodeWithText(playlist.title).assertDoesNotExist()
    }
}
