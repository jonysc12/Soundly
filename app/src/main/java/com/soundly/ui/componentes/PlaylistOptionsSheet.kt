package com.soundly.ui.componentes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.model.Playlist

private val ExportFormats = listOf(
    "m3u" to R.string.format_m3u_desc,
    "m3u8" to R.string.format_m3u8_desc,
    "xspf" to R.string.format_xspf_desc,
)

/** Elige la playlist destino al transferir las canciones de [playlist]. */
@Composable
fun PlaylistTransferSheet(
    playlist: Playlist,
    userPlaylists: List<Playlist>,
    onDismissRequest: () -> Unit,
    onTransferToPlaylist: (String) -> Unit
) {
    PlaylistPickerSheet(
        title = stringResource(R.string.menu_transfer_playlist_title),
        playlists = remember(userPlaylists, playlist.id) { userPlaylists.filter { it.id != playlist.id } },
        onDismissRequest = onDismissRequest,
        onSelect = { onTransferToPlaylist(it.id) },
    )
}

/** Elige el formato de exportación de una playlist. */
@Composable
fun PlaylistExportSheet(
    onDismissRequest: () -> Unit,
    onExportClick: (String) -> Unit
) {
    SoundlyMochiSheet(
        title = stringResource(R.string.export_info_title),
        onDismissRequest = onDismissRequest,
    ) { close ->
        SheetDescription(stringResource(R.string.export_info_desc))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = SheetGutter)
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExportFormats.forEach { (format, description) ->
                SheetOptionCard(
                    title = format.uppercase(),
                    description = stringResource(description),
                    icon = Icons.Rounded.Description,
                    onClick = {
                        close()
                        onExportClick(format)
                    },
                    modifier = Modifier
                        .width(176.dp)
                        .fillMaxHeight(),
                )
            }
        }
    }
}
