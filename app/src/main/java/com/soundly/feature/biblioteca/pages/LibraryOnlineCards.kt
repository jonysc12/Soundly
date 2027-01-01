package com.soundly.feature.biblioteca.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.data.model.Playlist
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.CacheDownloadProgress
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.CachedContentType
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.spotify.ActiveSpotifyImport
import com.soundly.data.spotify.SpotifyImportPhase
import com.soundly.feature.biblioteca.ProviderBrandIcon
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.rememberScopedContainerKey
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.theme.MochiTheme

/** Lo que solo existe online: artistas seguidos, descargas, pódcast e importaciones. */

private val SquareRadius = 24.dp
private val SquareShape: Shape = RoundedCornerShape(SquareRadius)
private val DoneColor = Color(0xFF1DB954)

/** Artista de YouTube Music seguido o guardado. Usa el menú general de artistas en la nube. */
@Composable
internal fun LibrarySubscriptionCard(
    subscription: ArtistSubscription,
    section: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cover = subscription.thumbnailUrl.takeIf { it.isNotBlank() }
    val containerKey = rememberScopedContainerKey(null, "bib_${section}_sub_${subscription.id}")
    val press = rememberLibraryPress()
    val item = remember(subscription) {
        CloudHomeItem(subscription.id, subscription.name, "", subscription.thumbnailUrl, ResultType.ARTIST)
    }
    ArtistPortrait(
        name = subscription.name,
        detail = null,
        cover = cover,
        containerKey = containerKey,
        press = press,
        modifier = modifier
            .mochiPressDeform()
            .mediaItemClickable(
                item = item,
                onClick = {
                    markContainerTransformTap(containerKey, cover)
                    onClick()
                },
                interactionSource = press.source,
            ),
    )
}

@Composable
internal fun LibraryDownloadedCard(
    item: DownloadedContent,
    activeDownloads: StateFlow<Map<String, CacheDownloadProgress>>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Cada tarjeta observa solo su descarga: el avance de una no recompone las demás.
    val progressFlow = remember(activeDownloads, item.key) {
        activeDownloads.map { it[item.key] }.distinctUntilChanged()
    }
    val progress by progressFlow.collectAsStateWithLifecycle(initialValue = null)
    val active = progress

    val isDownloadsPlaylist = item.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID
    val title = if (isDownloadsPlaylist) stringResource(R.string.downloads_playlist_title) else item.title
    val cover = item.artworkUrl.takeIf { it.isNotBlank() }
    val opensDetail = !(item.type == CachedContentType.ALBUM && item.isLocal && item.id.toLongOrNull() == null)
    val menuItem = remember(item, title) { item.toMenuItem(title, isDownloadsPlaylist) }
    val containerKey = rememberScopedContainerKey(null, "bib_online_dl_${item.id}")
    val press = rememberLibraryPress()
    val emblem = rememberEmblem(title)
    val accent = rememberCoverAccent(cover, emblem.accent)

    val detail = when {
        active != null && active.totalSongs > 0 -> "${active.completedSongs}/${active.totalSongs} · ${active.overallPercent}%"
        !item.isComplete && !item.isLocal && item.songCount > 0 -> "${item.downloadedVideoIds.size}/${item.songCount}"
        item.subtitle.isNotBlank() -> item.subtitle
        item.songCount > 0 -> songsCountText(item.songCount)
        else -> ""
    }

    LibraryStrip(
        title = title,
        detail = detail,
        tint = rememberLibraryTint(accent.color, STRIP_FOCUS),
        size = LibraryStripSize.Mini,
        modifier = modifier
            .mochiPressDeform()
            .mediaItemClickable(
                item = menuItem,
                onClick = {
                    if (opensDetail) markContainerTransformTap(containerKey, cover)
                    onClick()
                },
                previewBacking = MediaPreviewBacking.Rounded(LibraryStripCard.radius),
                interactionSource = press.source,
            ),
        trailing = { DownloadState(item, active) },
    ) { thumb ->
        LibraryCover(
            model = cover,
            fallback = emblem,
            containerKey = if (opensDetail) containerKey else null,
            cornerRadius = ThumbRadius,
            shape = ThumbShape,
            sizePx = THUMB_COVER_PX,
            onLoaded = accent::onCoverLoaded,
            modifier = thumb,
        )
    }
}

private fun DownloadedContent.toMenuItem(title: String, isDownloadsPlaylist: Boolean): Any = when {
    isLocal && type == CachedContentType.ALBUM && id.toLongOrNull() != null ->
        CloudHomeItem("local_album:$id", title, subtitle, artworkUrl, ResultType.ALBUM)
    isLocal && type == CachedContentType.PLAYLIST ->
        Playlist(id, title, songCount, false, updatedAt = 0L)
    isDownloadsPlaylist -> Playlist(
        id = id,
        name = title,
        songCount = songCount,
        isAutoGenerated = true,
        artworkUri = artworkUrl.takeIf { it.isNotBlank() }?.let(android.net.Uri::parse),
    )
    else -> CloudHomeItem(
        id,
        title,
        subtitle,
        artworkUrl,
        if (type == CachedContentType.ALBUM) ResultType.ALBUM else ResultType.PLAYLIST,
    )
}

/** Cómo está en el dispositivo: el anillo enseña lo descargado y el icono, si está completo, a medias o es local. */
@Composable
private fun DownloadState(item: DownloadedContent, progress: CacheDownloadProgress?) {
    val cs = MochiTheme.colorScheme
    if (progress == null && (item.isComplete || item.isLocal)) {
        LibraryIconBadge(
            icon = if (item.isComplete) Icons.Rounded.DownloadDone else Icons.Rounded.Smartphone,
            accent = if (item.isComplete) DoneColor else cs.onSurface,
            description = stringResource(if (item.isComplete) R.string.downloaded_badge_saved else R.string.downloaded_badge_local),
            size = 30.dp,
        )
        return
    }
    val fraction = progress?.let { it.overallPercent / 100f }
        ?: if (item.songCount > 0) item.downloadedVideoIds.size.toFloat() / item.songCount else 0f
    MochiProgressRing(progress = fraction, size = 30.dp, strokeWidth = 3.dp, color = if (cs.isDark) Color.White else cs.onSurface) {
        Icon(Icons.Rounded.CloudDownload, null, Modifier.size(14.dp), cs.onSurface.copy(alpha = 0.8f))
    }
}

/** Pódcast: la tarjeta cuadrada de la nube de Inicio, con un micrófono si no tiene carátula. */
@Composable
internal fun LibraryPodcastCard(item: CloudHomeItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cover = item.thumbnailUrl.takeIf { it.isNotBlank() }
    val containerKey = rememberScopedContainerKey(null, "bib_online_pod_${item.id}")
    val press = rememberLibraryPress()
    val cs = MochiTheme.colorScheme
    Column(
        modifier
            .mochiPressDeform()
            .mediaItemClickable(
                item = item,
                onClick = {
                    markContainerTransformTap(containerKey, cover)
                    onClick()
                },
                interactionSource = press.source,
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val coverModifier = Modifier.fillMaxWidth().aspectRatio(1f)
        if (cover == null) {
            Box(
                modifier = coverModifier
                    .containerTransformSource(key = containerKey, cornerRadius = SquareRadius, coverModel = null)
                    .background(libraryFill(), SquareShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Podcasts, null, Modifier.size(48.dp), cs.onSurface)
            }
        } else {
            LibraryCover(cover, rememberEmblem(item.title), containerKey, SquareRadius, SquareShape, SPOTLIGHT_COVER_PX, coverModifier)
        }
        Text(
            text = item.title,
            style = LibraryTexts.row.copy(fontWeight = FontWeight.Bold),
            color = cs.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (item.subtitle.isNotBlank()) {
            Text(item.subtitle, style = LibraryTexts.detail, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Playlist que se está importando: el avance se lee en una barra fija, sin animaciones continuas. */
@Composable
internal fun LibraryImportRow(item: ActiveSpotifyImport, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val fraction = if (item.phase == SpotifyImportPhase.MATCHING_TRACKS && item.totalTracks > 0) {
        (item.completedTracks.toFloat() / item.totalTracks).coerceIn(0f, 1f)
    } else {
        0f
    }
    val phase = when (item.phase) {
        SpotifyImportPhase.FETCHING_PLAYLIST -> stringResource(R.string.spotify_import_fetching)
        SpotifyImportPhase.MATCHING_TRACKS ->
            stringResource(R.string.spotify_import_phase_matching, item.completedTracks, item.totalTracks)
        SpotifyImportPhase.SAVING_PLAYLIST -> stringResource(R.string.spotify_import_saving)
    }
    val press = rememberLibraryPress()
    val emblem = rememberEmblem(item.title)
    val cover = item.thumbnailUrl?.takeIf { it.isNotBlank() }
    val accent = rememberCoverAccent(cover, emblem.accent)
    val tint = rememberLibraryTint(accent.color, focus = 0.72f)
    val barColor = accent.color ?: emblem.accent
    Row(
        modifier = modifier
            .padding(horizontal = LibraryEdge)
            .fillMaxWidth()
            .mochiPressDeform()
            .clickable(interactionSource = press.source, indication = null, onClick = onClick)
            .librarySurface(tint, LibraryStripCard)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box {
            LibraryCover(
                model = cover,
                fallback = emblem,
                containerKey = null,
                cornerRadius = ThumbRadius,
                shape = ThumbShape,
                sizePx = THUMB_COVER_PX,
                onLoaded = accent::onCoverLoaded,
                modifier = Modifier.size(LibraryStripSize.Compact.thumb),
            )
            ProviderBrandIcon(
                provider = item.provider,
                size = 22.dp,
                cornerRadius = 7.dp,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardTexts(item.title, phase, tint)
            MochiProgressBar(
                progress = fraction,
                height = 5.dp,
                color = if (tint.palette.isDark) lerp(barColor, Color.White, 0.36f) else lerp(barColor, Color.Black, 0.12f),
            )
        }
    }
}
