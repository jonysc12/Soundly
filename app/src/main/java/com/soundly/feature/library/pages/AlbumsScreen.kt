package com.soundly.feature.library.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.soundly.data.model.Album
import com.soundly.debug.DebugRecompose
import com.soundly.feature.library.LibrarySortOption
import com.soundly.feature.library.LibraryViewModel
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.ScrollFadeContainer
import com.soundly.ui.componentes.listas.ItemAlbum
import com.soundly.ui.navigation.WithContainerSection

@Composable
fun AlbumsScreen(
    viewModel: LibraryViewModel,
    albums: LazyPagingItems<Album>,
    onAlbumClick: (Long) -> Unit,
    gridState: LazyGridState,
    sortOption: LibrarySortOption,
    topPadding: Dp = 0.dp
) {
    DebugRecompose("AlbumsScreen", logEvery = 20)
    val navStackHeight = LocalNavStackHeight.current

    WithContainerSection("library_albums_grid") {
        Box(modifier = Modifier.fillMaxSize()) {
            ScrollFadeContainer(
                gridState = gridState,
                bottomPadding = navStackHeight + 16.dp,
                showTopFade = false,
            ) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = topPadding,
                        bottom = navStackHeight,
                        start = 20.dp,
                        end = 20.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        count = albums.itemCount,
                        key = albums.itemKey { it.id },
                        contentType = albums.itemContentType { "album_item" }
                    ) { index ->
                        val album = albums[index] ?: return@items
                        val artUri = remember(album.id) { viewModel.getAlbumArtUri(album.id) }
                        ItemAlbum(
                            album = album,
                            caratulaUri = artUri
                        ) { onAlbumClick(album.id) }
                    }
                }
            }
        }
    }
}
