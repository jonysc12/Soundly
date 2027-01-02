package com.soundly.ui.widgets

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity
import com.soundly.MainActivity
import com.soundly.ui.screens.accounts.AccountCenterActivity
import kotlinx.coroutines.flow.MutableStateFlow

sealed interface WidgetDestination {
    data object Home : WidgetDestination
    data object Player : WidgetDestination
    data object Search : WidgetDestination
    data object Library : WidgetDestination
    data object Queue : WidgetDestination
    data object AccountCenter : WidgetDestination
    data class Playlist(val id: String) : WidgetDestination
    data class CloudPlaylist(val id: String, val title: String, val thumbnailUrl: String) : WidgetDestination
    data class Album(val id: Long) : WidgetDestination
    data class CloudAlbum(val id: String, val title: String, val artist: String, val thumbnailUrl: String) : WidgetDestination
    data class Artist(val id: Long) : WidgetDestination

    /** El chat de Elise; con [listens], ya escuchando. */
    data class Elise(val listens: Boolean = false) : WidgetDestination
    data object EliseSettings : WidgetDestination
}

object WidgetLaunchRequests {
    const val EXTRA_WIDGET_DEST = "com.soundly.extra.WIDGET_DEST"
    const val EXTRA_WIDGET_ID = "com.soundly.extra.WIDGET_ID"
    const val EXTRA_WIDGET_TITLE = "com.soundly.extra.WIDGET_TITLE"
    const val EXTRA_WIDGET_SUBTITLE = "com.soundly.extra.WIDGET_SUBTITLE"
    const val EXTRA_WIDGET_THUMB = "com.soundly.extra.WIDGET_THUMB"

    private const val DEST_HOME = "home"
    private const val DEST_PLAYER = "player"
    private const val DEST_SEARCH = "search"
    private const val DEST_LIBRARY = "library"
    private const val DEST_QUEUE = "queue"
    private const val DEST_PLAYLIST = "playlist"
    private const val DEST_CLOUD_PLAYLIST = "cloud_playlist"
    private const val DEST_ALBUM = "album"
    private const val DEST_CLOUD_ALBUM = "cloud_album"
    private const val DEST_ARTIST = "artist"
    private const val DEST_ELISE = "elise"
    private const val DEST_ELISE_VOICE = "elise_voice"
    private const val DEST_ELISE_SETTINGS = "elise_settings"

    val pending = MutableStateFlow<WidgetDestination?>(null)

    fun accept(intent: Intent?) {
        if (intent == null) return
        val dest = intent.getStringExtra(EXTRA_WIDGET_DEST) ?: return
        val rawId = intent.getStringExtra(EXTRA_WIDGET_ID)
        val title = intent.getStringExtra(EXTRA_WIDGET_TITLE).orEmpty()
        val subtitle = intent.getStringExtra(EXTRA_WIDGET_SUBTITLE).orEmpty()
        val thumb = intent.getStringExtra(EXTRA_WIDGET_THUMB).orEmpty()
        val parsed = when (dest) {
            DEST_HOME -> WidgetDestination.Home
            DEST_PLAYER -> WidgetDestination.Player
            DEST_SEARCH -> WidgetDestination.Search
            DEST_LIBRARY -> WidgetDestination.Library
            DEST_QUEUE -> WidgetDestination.Queue
            DEST_PLAYLIST -> rawId?.takeIf { it.isNotBlank() }?.let { WidgetDestination.Playlist(it) }
            DEST_CLOUD_PLAYLIST -> rawId?.takeIf { it.isNotBlank() }?.let {
                WidgetDestination.CloudPlaylist(it, title, thumb)
            }
            DEST_ALBUM -> rawId?.toLongOrNull()?.let { WidgetDestination.Album(it) }
            DEST_CLOUD_ALBUM -> rawId?.takeIf { it.isNotBlank() }?.let {
                WidgetDestination.CloudAlbum(it, title, subtitle, thumb)
            }
            DEST_ELISE -> WidgetDestination.Elise()
            DEST_ELISE_VOICE -> WidgetDestination.Elise(listens = true)
            DEST_ELISE_SETTINGS -> WidgetDestination.EliseSettings
            DEST_ARTIST -> rawId?.toLongOrNull()?.let { WidgetDestination.Artist(it) }
            else -> null
        }
        intent.removeExtra(EXTRA_WIDGET_DEST)
        intent.removeExtra(EXTRA_WIDGET_ID)
        intent.removeExtra(EXTRA_WIDGET_TITLE)
        intent.removeExtra(EXTRA_WIDGET_SUBTITLE)
        intent.removeExtra(EXTRA_WIDGET_THUMB)
        if (parsed != null) {
            pending.value = parsed
        }
    }

    fun createIntent(context: Context, destination: WidgetDestination): Intent {
        if (destination is WidgetDestination.AccountCenter) {
            return AccountCenterActivity.createManageIntent(context).apply {
                data = Uri.parse("soundly://widget/accounts")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        }
        var extraTitle: String? = null
        var extraSubtitle: String? = null
        var extraThumb: String? = null
        val (destKey, idValue, uriPath) = when (destination) {
            WidgetDestination.Home -> Triple(DEST_HOME, null, "home")
            WidgetDestination.Player -> Triple(DEST_PLAYER, null, "player")
            WidgetDestination.Search -> Triple(DEST_SEARCH, null, "search")
            WidgetDestination.Library -> Triple(DEST_LIBRARY, null, "library")
            WidgetDestination.Queue -> Triple(DEST_QUEUE, null, "queue")
            is WidgetDestination.Playlist -> Triple(DEST_PLAYLIST, destination.id, "playlist/${Uri.encode(destination.id)}")
            is WidgetDestination.CloudPlaylist -> {
                extraTitle = destination.title
                extraThumb = destination.thumbnailUrl
                Triple(DEST_CLOUD_PLAYLIST, destination.id, "cloud_playlist/${Uri.encode(destination.id)}")
            }
            is WidgetDestination.Album -> Triple(DEST_ALBUM, destination.id.toString(), "album/${destination.id}")
            is WidgetDestination.CloudAlbum -> {
                extraTitle = destination.title
                extraSubtitle = destination.artist
                extraThumb = destination.thumbnailUrl
                Triple(DEST_CLOUD_ALBUM, destination.id, "cloud_album/${Uri.encode(destination.id)}")
            }
            is WidgetDestination.Artist -> Triple(DEST_ARTIST, destination.id.toString(), "artist/${destination.id}")
            is WidgetDestination.Elise -> if (destination.listens) Triple(DEST_ELISE_VOICE, null, "elise/voice") else Triple(DEST_ELISE, null, "elise")
            WidgetDestination.EliseSettings -> Triple(DEST_ELISE_SETTINGS, null, "elise/settings")
            WidgetDestination.AccountCenter -> Triple(DEST_HOME, null, "home")
        }
        return Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("soundly://widget/$uriPath")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_WIDGET_DEST, destKey)
            if (idValue != null) putExtra(EXTRA_WIDGET_ID, idValue)
            if (extraTitle != null) putExtra(EXTRA_WIDGET_TITLE, extraTitle)
            if (extraSubtitle != null) putExtra(EXTRA_WIDGET_SUBTITLE, extraSubtitle)
            if (extraThumb != null) putExtra(EXTRA_WIDGET_THUMB, extraThumb)
        }
    }

    fun action(context: Context, destination: WidgetDestination): Action =
        actionStartActivity(createIntent(context, destination))
}
