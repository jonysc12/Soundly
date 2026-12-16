package com.soundly.feature.biblioteca.pages

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.model.Album
import com.soundly.feature.biblioteca.ShimmerBibliotecaListRows
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.SoundlyStaggeredReveal
import com.soundly.ui.componentes.listas.ItemBibliotecaAlbumList
import com.soundly.ui.componentes.rememberSoundlyRevealTracker
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.WithContainerSection

@Composable
fun AlbumsListPage(
    albums: List<Album>,
    albumArtProvider: (Long) -> Uri,
    onAlbumClick: (Long) -> Unit,
    onAlbumLongClick: (Album, Rect?) -> Unit = { _, _ -> },
    pinnedAlbums: Set<String> = emptySet(),
    isLoading: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    headerContent: @Composable () -> Unit = {}
) {
    val navStackHeight = com.soundly.ui.componentes.LocalNavStackHeight.current
    val pinnedAlbumLongs = remember(pinnedAlbums) {
        pinnedAlbums.mapNotNullTo(HashSet(pinnedAlbums.size)) { it.toLongOrNull() }
    }
    val revealTracker = rememberSoundlyRevealTracker("bib_albums_ready_${albums.isNotEmpty()}")

    WithContainerSection("bib_albums_tab") {
        MochiRefreshLazyColumn(
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = navStackHeight + 24.dp),
            indicatorModifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp),
        ) {
            item(key = "header_content", contentType = "header") {
                headerContent()
            }

            if (isLoading && albums.isEmpty()) {
                item(key = "albums_shimmer", contentType = "shimmer") {
                    ShimmerBibliotecaListRows(
                        count = 6,
                        circularThumb = false,
                        modifier = soundlyAnimateItem()
                    )
                }
            } else if (albums.isEmpty()) {
                item(key = "empty_state", contentType = "empty") {
                    Box(modifier = soundlyAnimateItem()) {
                        BibliotecaInlineEmptyState(
                            title = stringResource(R.string.albums_empty_title),
                            message = stringResource(R.string.albums_empty_message)
                        )
                    }
                }
            } else {
                itemsIndexed(albums, key = { _, it -> it.id }, contentType = { _, _ -> "album" }) { index, album ->
                    SoundlyStaggeredReveal(
                        index = index,
                        itemKey = "local_album_${album.id}",
                        tracker = revealTracker,
                        modifier = soundlyAnimateItem(),
                    ) {
                        ItemBibliotecaAlbumList(
                            album = album,
                            caratulaUri = albumArtProvider(album.id),
                            onClick = { onAlbumClick(album.id) },
                            onLongClick = { origin -> onAlbumLongClick(album, origin) },
                            isPinned = album.id in pinnedAlbumLongs
                        )
                    }
                }
            }
        }
    }
}
