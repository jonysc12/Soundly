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
import com.soundly.data.model.FolderSummary
import com.soundly.feature.biblioteca.ShimmerBibliotecaListRows
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.SoundlyStaggeredReveal
import com.soundly.ui.componentes.listas.ItemFolderList
import com.soundly.ui.componentes.rememberSoundlyRevealTracker
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.WithContainerSection

@Composable
fun FoldersListPage(
    folders: List<FolderSummary>,
    onFolderClick: (String) -> Unit,
    onFolderLongClick: (FolderSummary, Rect?) -> Unit = { _, _ -> },
    pinnedFolders: Set<String> = emptySet(),
    isLoading: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    headerContent: @Composable () -> Unit = {}
) {
    val navStackHeight = com.soundly.ui.componentes.LocalNavStackHeight.current
    val revealTracker = rememberSoundlyRevealTracker("bib_folders_ready_${folders.isNotEmpty()}")

    WithContainerSection("bib_folders_tab") {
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

            if (isLoading && folders.isEmpty()) {
                item(key = "folders_shimmer", contentType = "shimmer") {
                    ShimmerBibliotecaListRows(
                        count = 6,
                        circularThumb = false,
                        modifier = soundlyAnimateItem()
                    )
                }
            } else if (folders.isEmpty()) {
                item(key = "empty_state", contentType = "empty") {
                    Box(modifier = soundlyAnimateItem()) {
                        BibliotecaInlineEmptyState(
                            title = stringResource(R.string.folders_empty_title),
                            message = stringResource(R.string.folders_empty_message)
                        )
                    }
                }
            } else {
                itemsIndexed(folders, key = { _, it -> it.path }, contentType = { _, _ -> "folder" }) { index, folder ->
                    SoundlyStaggeredReveal(
                        index = index,
                        itemKey = "local_folder_${folder.path}",
                        tracker = revealTracker,
                        modifier = soundlyAnimateItem(),
                    ) {
                        ItemFolderList(
                            folderName = folder.name,
                            songCount = folder.songCount,
                            onClick = { onFolderClick(folder.path) },
                            onLongClick = { origin -> onFolderLongClick(folder, origin) },
                            isPinned = folder.path in pinnedFolders,
                            transitionKey = "bib-folder-${folder.path}"
                        )
                    }
                }
            }
        }
    }
}
