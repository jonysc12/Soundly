package com.soundly.feature.biblioteca

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.feature.library.components.MediaContextMenuDialog
import com.soundly.feature.library.components.MediaContextMenuHeader
import com.soundly.feature.library.components.MenuItemWithIcon

private val LibraryMenuArtworkShape = RoundedCornerShape(16.dp)

@Immutable
sealed class LibraryItemMenuType {
    data class UserPlaylist(val id: String) : LibraryItemMenuType()
    data class AutoPlaylist(val id: String) : LibraryItemMenuType()
    data class Album(val id: Long) : LibraryItemMenuType()
    data class Artist(val id: Long) : LibraryItemMenuType()
    data class Folder(val path: String) : LibraryItemMenuType()
}

@Immutable
data class LibraryItemMenuData(
    val title: String,
    val subtitle: String,
    val artworkUri: Any?, // Uri, Int (Resource), or null
    val type: LibraryItemMenuType,
    val isPinned: Boolean,
    val isFromHome: Boolean = false,
    val isFromTodo: Boolean = false,
    val isFavorite: Boolean = false,
    val isYouTubePlaylist: Boolean = false,
    val origin: Rect? = null,
)

@Composable
fun LibraryItemMenuBottomSheet(
    visible: Boolean,
    data: LibraryItemMenuData?,
    onDismiss: () -> Unit,
    onPinClick: () -> Unit,
    onShowOnHomeClick: () -> Unit = {},
    onEditClick: () -> Unit = {},
    onDeleteClick: () -> Unit = {}
) {
    if (!visible || data == null) return

    val fallbackIcon = when (data.type) {
        is LibraryItemMenuType.Folder -> Icons.Rounded.Folder
        is LibraryItemMenuType.Album -> Icons.Rounded.Album
        is LibraryItemMenuType.Artist -> Icons.Rounded.Person
        is LibraryItemMenuType.UserPlaylist,
        is LibraryItemMenuType.AutoPlaylist -> Icons.AutoMirrored.Rounded.QueueMusic
    }
    val isArtist = data.type is LibraryItemMenuType.Artist
    val (deleteText, showDelete) = when (data.type) {
        is LibraryItemMenuType.UserPlaylist -> stringResource(R.string.menu_delete_playlist) to true
        is LibraryItemMenuType.Album -> stringResource(R.string.menu_remove_from_favorites) to true
        is LibraryItemMenuType.Artist -> stringResource(R.string.menu_remove_from_favorites) to true
        is LibraryItemMenuType.Folder -> if (data.isFromTodo) stringResource(R.string.menu_remove_from_favorites) to true else "" to false
        else -> "" to false
    }
    MediaContextMenuDialog(
        itemKey = data.type,
        onDismissRequest = onDismiss,
        origin = data.origin,
        header = { close ->
            MediaContextMenuHeader(
                title = data.title,
                subtitle = data.subtitle,
                artwork = if (data.type is LibraryItemMenuType.Folder) null else data.artworkUri ?: R.drawable.playlist_favicon,
                fallbackIcon = fallbackIcon,
                artworkShape = if (isArtist) CircleShape else LibraryMenuArtworkShape,
                onClose = close,
            )
        },
    ) {
        if (data.type is LibraryItemMenuType.Folder && !data.isFromTodo) {
            item(key = "folder_favorite", contentType = "menu_item") {
                MenuItemWithIcon(
                    text = if (data.isFavorite) stringResource(R.string.menu_remove_from_favorites) else stringResource(R.string.cd_add_to_favorites),
                    icon = if (data.isFavorite) Icons.Rounded.Delete else Icons.Rounded.Folder,
                    onClick = { onDeleteClick(); onDismiss() }
                )
            }
        } else {
            item(key = "pin", contentType = "menu_item") {
                MenuItemWithIcon(
                    text = if (data.isPinned) stringResource(R.string.menu_unpin) else stringResource(R.string.menu_pin),
                    icon = Icons.Rounded.PushPin,
                    onClick = { onPinClick(); onDismiss() }
                )
            }
        }

        if ((data.type is LibraryItemMenuType.UserPlaylist || data.type is LibraryItemMenuType.AutoPlaylist) && !data.isYouTubePlaylist) {
            item(key = "show_on_home", contentType = "menu_item") {
                MenuItemWithIcon(
                    text = if (data.isFromHome) stringResource(R.string.menu_remove_from_home) else stringResource(R.string.menu_show_on_home),
                    icon = Icons.Rounded.PushPin,
                    onClick = { onShowOnHomeClick(); onDismiss() }
                )
            }
        }

        if (data.type is LibraryItemMenuType.UserPlaylist && !data.isYouTubePlaylist) {
            item(key = "edit", contentType = "menu_item") {
                MenuItemWithIcon(
                    text = stringResource(R.string.menu_edit),
                    icon = Icons.Rounded.Edit,
                    onClick = { onEditClick(); onDismiss() }
                )
            }
        }

        if (showDelete) {
            item(key = "delete", contentType = "menu_item") {
                MenuItemWithIcon(
                    text = deleteText,
                    icon = Icons.Rounded.Delete,
                    tintOverride = MaterialTheme.colorScheme.error,
                    onClick = { onDeleteClick(); onDismiss() }
                )
            }
        }
    }
}

