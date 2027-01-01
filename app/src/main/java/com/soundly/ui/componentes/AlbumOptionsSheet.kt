package com.soundly.ui.componentes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.model.Playlist

/** Elige la playlist destino de las canciones de un álbum. */
@Composable
fun AlbumAddToPlaylistSheet(
    userPlaylists: List<Playlist>,
    onDismissRequest: () -> Unit,
    onAddSongsToPlaylist: (String) -> Unit
) {
    PlaylistPickerSheet(
        title = stringResource(R.string.menu_add_album_to_playlist_title),
        playlists = userPlaylists,
        onDismissRequest = onDismissRequest,
        onSelect = { onAddSongsToPlaylist(it.id) },
    )
}

/**
 * Diálogo para elegir a qué artista ir cuando el álbum tiene varios.
 */
@Composable
fun SelectArtistDialog(
    artistNames: List<String>,
    onDismissRequest: () -> Unit,
    onSelectArtist: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(R.string.button_cancel)) }
        },
        title = { Text(stringResource(R.string.dialog_select_artist_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                artistNames.forEach { name ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onDismissRequest()
                                onSelectArtist(name)
                            }
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Person, null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(24.dp)
    )
}
