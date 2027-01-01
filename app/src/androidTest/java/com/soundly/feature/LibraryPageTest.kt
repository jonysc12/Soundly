package com.soundly.feature

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.activity.ComponentActivity
import androidx.test.espresso.Espresso
import com.soundly.R
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.FolderSummary
import com.soundly.data.model.Playlist
import com.soundly.data.repository.MusicRepository
import com.soundly.feature.biblioteca.LibraryEntry
import com.soundly.feature.biblioteca.LibraryLayout
import com.soundly.feature.biblioteca.LibraryPins
import com.soundly.feature.biblioteca.OfflineLibraryUi
import com.soundly.feature.biblioteca.PartitionedBibliotecaPlaylists
import com.soundly.feature.biblioteca.buildOfflineLibrary
import com.soundly.feature.biblioteca.pages.LibraryEntryActions
import com.soundly.feature.biblioteca.pages.LibraryOfflinePage
import com.soundly.ui.componentes.LibraryFilter
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.collections.immutable.toImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class LibraryPageTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var filter by mutableStateOf<LibraryFilter?>(null)
    private var layout by mutableStateOf(LibraryLayout.GRID)
    private val opened = mutableListOf<LibraryEntry>()
    private val menus = mutableListOf<LibraryEntry>()

    private fun text(id: Int) = compose.activity.getString(id)

    private fun library(playlistCount: Int = 40, pins: LibraryPins = LibraryPins()): OfflineLibraryUi {
        val liked = Playlist(MusicRepository.LIKED_SONGS_PLAYLIST_ID, "liked", 12, false, null)
        val playlists = listOf(liked) + (1..playlistCount).map { Playlist("user_$it", "Lista $it", it, false, null) }
        return buildOfflineLibrary(
            playlists = PartitionedBibliotecaPlaylists(localPlaylists = playlists.toImmutableList()),
            albums = (1L..30L).map { Album(it, "Álbum $it", "Autor $it", 10) },
            artists = (1L..30L).map { Artist(it, "Artista $it", 10, 2) },
            folders = listOf(FolderSummary("/music/a", "Carpeta A", 4)),
            favoriteFolderPaths = setOf("/music/a"),
            pins = pins,
            albumArtwork = { Uri.EMPTY },
            artistArtwork = { null },
        )
    }

    private fun show(library: OfflineLibraryUi, isLoading: Boolean = false) = compose.setContent {
        SoundlyTheme {
            LibraryOfflinePage(
                library = library,
                filter = filter,
                layout = layout,
                showFoldersFilter = true,
                isLoading = isLoading,
                backEnabled = true,
                actions = LibraryEntryActions(open = { opened += it }, showMenu = { entry, _ -> menus += entry }),
                onFilterSelected = { filter = it },
                onLayoutChange = { layout = it },
                onCreatePlaylistClick = {},
                onRefresh = {},
            )
        }
    }

    /** Los títulos que abren la colección completa lo anuncian a los lectores de pantalla. */
    private val seeAll = SemanticsMatcher("abre la colección completa") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == text(R.string.button_see_all)
    }

    private val verticalList = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    @Test
    fun overviewShowsAFewPlaylistsAndSeeAllOpensThemAndComesBack() {
        show(library())
        compose.onNodeWithText(text(R.string.liked_songs_title)).assertIsDisplayed()
        compose.onNode(verticalList).performScrollToNode(hasText(text(R.string.online_artists_section_title)))
        compose.onNode(verticalList).performScrollToNode(hasText("Lista 1"))
        compose.onAllNodes(seeAll).onFirst().performClick()
        compose.waitForIdle()
        assertEquals(LibraryFilter.PLAYLISTS, filter)
        compose.onNode(verticalList).performScrollToNode(hasText("Lista 40"))
        compose.onNodeWithText("Lista 40").assertIsDisplayed()

        Espresso.pressBack()
        compose.waitForIdle()
        assertNull(filter)
        compose.onNodeWithText("Lista 1").assertIsDisplayed()
    }

    @Test
    fun mosaicOpensTheLikedSongsAndTheFolders() {
        show(library())
        compose.onNodeWithText(text(R.string.liked_songs_title)).performClick()
        assertEquals(listOf("playlist_${MusicRepository.LIKED_SONGS_PLAYLIST_ID}"), opened.map { it.key })
        compose.onNode(hasText(text(R.string.online_folders_section_title)) and hasText(compose.activity.getString(R.string.songs_count, 4))).performClick()
        assertEquals(LibraryFilter.FOLDERS, filter)
    }

    @Test
    fun filtersOpenACollectionAndAllComesBackToTheOverview() {
        show(library(playlistCount = 3))
        compose.onNodeWithText(text(R.string.filter_albums)).performClick()
        assertEquals(LibraryFilter.ALBUMS, filter)
        compose.onNodeWithText(text(R.string.home_filter_all)).performClick()
        assertNull(filter)
        compose.onNodeWithText(text(R.string.liked_songs_title)).assertIsDisplayed()
    }

    @Test
    fun gridAndListShowTheSameItems() {
        filter = LibraryFilter.ALBUMS
        show(library())
        compose.onNode(verticalList).performScrollToNode(hasText("Álbum 30"))
        compose.onNode(verticalList).performScrollToNode(hasText("Álbum 1"))
        compose.onNodeWithContentDescription(text(R.string.library_layout_list)).performClick()
        compose.waitForIdle()
        assertEquals(LibraryLayout.LIST, layout)
        compose.onNode(verticalList).performScrollToNode(hasText("Álbum 30"))
        compose.onNodeWithText("Álbum 30").performClick()
        assertEquals(listOf("album_30"), opened.map { it.key })
    }

    @Test
    fun longPressOpensTheMenuOfTheItem() {
        filter = LibraryFilter.PLAYLISTS
        show(library(playlistCount = 4))
        compose.onNodeWithText("Lista 2").performTouchInput { longClick() }
        compose.waitUntil(3_000) { menus.isNotEmpty() }
        assertEquals("playlist_user_2", menus.single().key)
        assertEquals(emptyList<LibraryEntry>(), opened)
    }

    @Test
    fun pinnedItemsAppearOnceInTheOverview() {
        show(library(playlistCount = 3, pins = LibraryPins(playlists = setOf("user_2"))))
        compose.onNode(verticalList).performScrollToNode(hasText("Lista 2"))
        compose.onNodeWithText("Lista 2").assertIsDisplayed()
        compose.onNode(verticalList).performScrollToNode(hasText("Lista 3"))
        assertEquals(1, compose.onAllNodesWithText("Lista 2").fetchSemanticsNodes().size)
    }

    @Test
    fun emptyLibraryWaitsForTheLoadBeforeSayingItIsEmpty() {
        var loading by mutableStateOf(true)
        compose.setContent {
            SoundlyTheme {
                LibraryOfflinePage(
                    library = OfflineLibraryUi(), filter = null, layout = layout, showFoldersFilter = true, isLoading = loading,
                    backEnabled = true, actions = LibraryEntryActions({}, { _, _ -> }), onFilterSelected = {}, onLayoutChange = {},
                    onCreatePlaylistClick = {}, onRefresh = {},
                )
            }
        }
        compose.onNodeWithText(text(R.string.library_empty_title)).assertDoesNotExist()
        loading = false
        compose.waitForIdle()
        compose.onNodeWithText(text(R.string.library_empty_title)).assertIsDisplayed()
    }
}
