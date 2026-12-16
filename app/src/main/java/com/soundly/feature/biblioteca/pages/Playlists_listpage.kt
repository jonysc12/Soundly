package com.soundly.feature.biblioteca.pages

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.feature.biblioteca.ShimmerBibliotecaListRows
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.SoundlyStaggeredReveal
import com.soundly.ui.componentes.listas.ItemBibliotecaCreatePlaylist
import com.soundly.ui.componentes.listas.ItemBibliotecaPlaylistList
import com.soundly.ui.componentes.rememberSoundlyRevealTracker
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.WithContainerSection

@Composable
fun PlaylistsListPage(
    playlists: List<Playlist>,
    youtubePlaylists: List<Playlist> = emptyList(),
    soundlyCloudPlaylists: List<Playlist> = emptyList(),
    isRemotePlaylistsExpanded: Boolean = false,
    onToggleRemotePlaylists: () -> Unit = {},
    onPlaylistClick: (String) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onPlaylistLongClick: (Playlist, Rect?) -> Unit = { _, _ -> },
    pinnedPlaylists: Set<String> = emptySet(),
    isLoading: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    headerContent: @Composable () -> Unit = {}
) {
    val navStackHeight = com.soundly.ui.componentes.LocalNavStackHeight.current
    val hasRemotePlaylists = youtubePlaylists.isNotEmpty() || soundlyCloudPlaylists.isNotEmpty()
    val hasAnyContent = playlists.isNotEmpty() || hasRemotePlaylists
    val revealTracker = rememberSoundlyRevealTracker("bib_playlists_ready_$hasAnyContent")

    WithContainerSection("bib_playlists_tab") {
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

            item(key = "create_playlist", contentType = "action") {
                SoundlyStaggeredReveal(
                    index = 0,
                    itemKey = "create_playlist_btn",
                    tracker = revealTracker,
                    modifier = soundlyAnimateItem(),
                ) {
                    ItemBibliotecaCreatePlaylist(onClick = onCreatePlaylistClick)
                }
            }

            if (hasRemotePlaylists) {
                item(key = "remote_playlists_bridge_card", contentType = "remote_bridge_card") {
                    SoundlyStaggeredReveal(
                        index = 1,
                        itemKey = "playlists_remote_bridge",
                        tracker = revealTracker,
                        modifier = soundlyAnimateItem(),
                    ) {
                        CloudPlaylistsSeparatorCard(
                            youtubePlaylists = youtubePlaylists,
                            soundlyCloudPlaylists = soundlyCloudPlaylists,
                            pinnedPlaylists = pinnedPlaylists,
                            isExpanded = isRemotePlaylistsExpanded,
                            transitionScope = "bib_playlists_tab",
                            onToggleExpand = onToggleRemotePlaylists,
                            onPlaylistClick = onPlaylistClick,
                            onPlaylistLongClick = onPlaylistLongClick,
                        )
                    }
                }
            }

            if (isLoading && !hasAnyContent) {
                item(key = "playlists_shimmer", contentType = "shimmer") {
                    ShimmerBibliotecaListRows(
                        count = 6,
                        circularThumb = false,
                        modifier = soundlyAnimateItem()
                    )
                }
            } else if (!hasAnyContent) {
                item(key = "empty_state", contentType = "empty") {
                    Box(modifier = soundlyAnimateItem()) {
                        BibliotecaInlineEmptyState(
                            title = stringResource(R.string.playlists_empty_title),
                            message = stringResource(R.string.playlists_empty_message)
                        )
                    }
                }
            } else if (playlists.isNotEmpty()) {
                val baseStep = if (hasRemotePlaylists) 2 else 1
                itemsIndexed(
                    items = playlists,
                    key = { _, it -> it.id },
                    contentType = { _, _ -> "playlist" },
                ) { index, playlist ->
                    SoundlyStaggeredReveal(
                        index = baseStep + index,
                        itemKey = "local_pl_${playlist.id}",
                        tracker = revealTracker,
                        modifier = soundlyAnimateItem(),
                    ) {
                        ItemBibliotecaPlaylistList(
                            playlist = playlist,
                            onClick = { onPlaylistClick(playlist.id) },
                            onLongClick = { origin -> onPlaylistLongClick(playlist, origin) },
                            isPinned = playlist.id in pinnedPlaylists
                        )
                    }
                }
            }
        }
    }
}
