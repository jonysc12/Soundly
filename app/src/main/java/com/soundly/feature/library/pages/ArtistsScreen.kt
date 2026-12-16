package com.soundly.feature.library.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.soundly.data.model.Artist
import com.soundly.debug.DebugRecompose
import com.soundly.feature.library.ArtistsLayoutMode
import com.soundly.feature.library.LibraryViewModel
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.ScrollFadeContainer
import com.soundly.ui.componentes.listas.ItemArtista
import com.soundly.ui.componentes.listas.ItemArtistaList
import com.soundly.ui.navigation.WithContainerSection

@Composable
fun ArtistsScreen(
    viewModel: LibraryViewModel,
    artists: LazyPagingItems<Artist>,
    onArtistClick: (Long) -> Unit,
    gridState: LazyGridState,
    listState: LazyListState,
    layoutMode: ArtistsLayoutMode,
    topPadding: Dp = 0.dp
) {
    DebugRecompose("ArtistsScreen", logEvery = 20)
    val navStackHeight = LocalNavStackHeight.current

    Box(modifier = Modifier.fillMaxSize()) {
        when (layoutMode) {
            ArtistsLayoutMode.Grid -> {
                WithContainerSection("library_artists_grid") {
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
                                bottom = navStackHeight,
                                start = 20.dp,
                                end = 20.dp,
                                top = topPadding
                            )
                        ) {
                            items(
                                count = artists.itemCount,
                                key = artists.itemKey { it.id },
                                contentType = artists.itemContentType { "artist_grid_item" }
                            ) { index ->
                                val artist = artists[index] ?: return@items
                                ItemArtista(
                                    artist = artist,
                                    caratulaUri = artist.artworkUri
                                ) { onArtistClick(artist.id) }
                            }
                        }
                    }
                }
            }

            ArtistsLayoutMode.List -> {
                WithContainerSection("library_artists_list") {
                    ScrollFadeContainer(
                        listState = listState,
                        bottomPadding = navStackHeight + 16.dp,
                        showTopFade = false,
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                bottom = navStackHeight,
                                start = 20.dp,
                                end = 20.dp,
                                top = topPadding
                            ),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(
                                count = artists.itemCount,
                                key = artists.itemKey { it.id },
                                contentType = artists.itemContentType { "artist_list_item" }
                            ) { index ->
                                val artist = artists[index] ?: return@items
                                ItemArtistaList(
                                    artist = artist,
                                    caratulaUri = artist.artworkUri,
                                    onClick = { onArtistClick(artist.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
