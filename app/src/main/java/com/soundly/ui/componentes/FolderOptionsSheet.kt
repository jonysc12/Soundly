package com.soundly.ui.componentes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.soundly.R

@Composable
fun FolderOptionsSheet(
    folderName: String,
    folderPath: String,
    onDismissRequest: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    isFavorite: Boolean
) {
    SoundlyMochiSheet(title = folderName, onDismissRequest = onDismissRequest) { close ->
        @Composable
        fun Action(label: String, icon: ImageVector, action: () -> Unit) = SheetOptionCard(
            title = label,
            icon = icon,
            onClick = {
                close()
                action()
            },
            modifier = Modifier.width(152.dp),
        )

        SheetDescription(folderPath)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = SheetGutter),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Action(stringResource(R.string.quick_action_play_next), Icons.Rounded.PlayArrow, onPlayNext)
            Action(stringResource(R.string.quick_action_in_queue), Icons.AutoMirrored.Rounded.QueueMusic, onAddToQueue)
            Action(
                label = stringResource(if (isFavorite) R.string.menu_remove_from_favorites else R.string.cd_add_to_favorites),
                icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                action = onToggleFavorite,
            )
        }
    }
}
