package com.soundly.feature.biblioteca.pages

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.feature.biblioteca.ShimmerBibliotecaFoldersRow
import com.soundly.feature.biblioteca.ShimmerBibliotecaPlaylistsRow
import com.soundly.feature.biblioteca.ShimmerBibliotecaPodcastsRow
import com.soundly.feature.biblioteca.ShimmerBibliotecaSubscriptionsRow
import com.soundly.feature.home.ShimmerItemOverlay
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.data.model.FolderSummary
import com.soundly.data.model.Playlist
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.CacheDownloadProgress
import com.soundly.data.repository.CachedContentType
import com.soundly.data.repository.DownloadedContent
import com.soundly.data.repository.MusicRepository
import com.soundly.data.spotify.ActiveSpotifyImport
import com.soundly.data.spotify.SpotifyImportPhase
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.hasCachedCover
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import com.soundly.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Biblioteca en **Modo Online**.
 *
 * Usa un [LazyColumn] virtualizado para no componer secciones inferiores fuera de pantalla
 * (clave con `beyondViewportPageCount = 1`) y aísla los flujos de progreso en cada tarjeta/sección.
 */
@Composable
fun BibliotecaOnlinePage(
    downloadedContent: List<DownloadedContent>,
    activeDownloadsFlow: StateFlow<Map<String, CacheDownloadProgress>>,
    folders: List<FolderSummary>,
    playlists: List<Playlist>,
    activeSpotifyImportsFlow: StateFlow<List<ActiveSpotifyImport>>,
    subscriptions: List<ArtistSubscription>,
    podcastItems: List<CloudHomeItem>,
    isYouTubeSignedIn: Boolean = true,
    isHostPageVisible: Boolean = true,
    isPlaylistsLoading: Boolean = false,
    isSubscriptionsLoading: Boolean = false,
    isPodcastsLoading: Boolean = false,
    isFoldersLoading: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    onDownloadedClick: (DownloadedContent) -> Unit = {},
    onFolderClick: (String) -> Unit,
    onCreatePlaylistClick: () -> Unit,
    onImportSpotifyClick: () -> Unit = {},
    onImportingSpotifyClick: (ActiveSpotifyImport) -> Unit = {},
    onPlaylistClick: (String) -> Unit,
    onPlaylistLongClick: (Playlist, Rect?) -> Unit = { _, _ -> },
    onArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onPodcastClick: (CloudHomeItem) -> Unit = {},
    headerContent: @Composable () -> Unit = {}
) {
    val verticalState = rememberLazyListState()
    val downloadedRowState = rememberLazyListState()
    val foldersRowState = rememberLazyListState()
    val playlistsRowState = rememberLazyListState()
    val subscriptionsRowState = rememberLazyListState()
    val podcastsRowState = rememberLazyListState()

    MochiRefreshLazyColumn(
        onRefresh = onRefresh,
        listState = verticalState,
        modifier = Modifier.fillMaxSize(),
        indicatorModifier = Modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = 8.dp),
    ) {
        item(key = "header", contentType = "header") {
            headerContent()
        }

        // ── 1. En el dispositivo ─────────────────────────────────────────────
        if (downloadedContent.isNotEmpty()) {
            item(key = "sec_downloaded", contentType = "section_downloaded") {
                Column(modifier = soundlyAnimateItem().fillMaxWidth()) {
                    SectionTitle(stringResource(R.string.online_device_section_title))
                    LazyRow(
                        state = downloadedRowState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = RowHorizontalPadding,
                        horizontalArrangement = RowSpaced14
                    ) {
                        items(
                            items = downloadedContent,
                            key = { it.key },
                            contentType = { "downloaded_card" }
                        ) { item ->
                            Box(modifier = soundlyAnimateItem()) {
                                DownloadedCard(
                                    item = item,
                                    activeDownloadsFlow = activeDownloadsFlow,
                                    onClick = { onDownloadedClick(item) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── 2. Descargas y música local ──────────────────────────────────────
        if (folders.isNotEmpty() || isFoldersLoading) {
            item(key = "sec_folders", contentType = "section_folders") {
                Box(modifier = soundlyAnimateItem()) {
                    Crossfade(
                        targetState = isFoldersLoading && folders.isEmpty(),
                        animationSpec = tween(durationMillis = 280),
                        label = "online_folders_fade",
                    ) { showShimmer ->
                        if (showShimmer) {
                            ShimmerBibliotecaFoldersRow()
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SectionTitle(stringResource(R.string.online_downloads_local_section_title))
                                LazyRow(
                                    state = foldersRowState,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = RowHorizontalPadding,
                                    horizontalArrangement = RowSpaced14
                                ) {
                                    items(
                                        items = folders,
                                        key = { it.path },
                                        contentType = { "folder_card" }
                                    ) { folder ->
                                        Box(modifier = soundlyAnimateItem()) {
                                            FolderCard(folder = folder, onClick = { onFolderClick(folder.path) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── 3. Listas de reproducción ────────────────────────────────────────
        item(key = "sec_playlists", contentType = "section_playlists") {
            Box(modifier = soundlyAnimateItem()) {
                Crossfade(
                    targetState = isPlaylistsLoading && playlists.isEmpty(),
                    animationSpec = tween(durationMillis = 280),
                    label = "online_playlists_fade",
                ) { showShimmer ->
                    if (showShimmer) {
                        ShimmerBibliotecaPlaylistsRow()
                    } else {
                        PlaylistsSectionRow(
                            rowState = playlistsRowState,
                            playlists = playlists,
                            activeSpotifyImportsFlow = activeSpotifyImportsFlow,
                            isYouTubeSignedIn = isYouTubeSignedIn,
                            isHostPageVisible = isHostPageVisible,
                            onCreatePlaylistClick = onCreatePlaylistClick,
                            onImportSpotifyClick = onImportSpotifyClick,
                            onImportingSpotifyClick = onImportingSpotifyClick,
                            onPlaylistClick = onPlaylistClick,
                            onPlaylistLongClick = onPlaylistLongClick
                        )
                    }
                }
            }
        }

        // ── 4. Artistas (Suscripciones si hay cuenta YT / En tu biblioteca si es Guest) ──
        if (subscriptions.isNotEmpty() || isSubscriptionsLoading) {
            item(key = "sec_subscriptions", contentType = "section_subscriptions") {
                Box(modifier = soundlyAnimateItem()) {
                    Crossfade(
                        targetState = isSubscriptionsLoading && subscriptions.isEmpty(),
                        animationSpec = tween(durationMillis = 280),
                        label = "online_subscriptions_fade",
                    ) { showShimmer ->
                        if (showShimmer) {
                            ShimmerBibliotecaSubscriptionsRow()
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SectionTitle(
                                    stringResource(
                                        if (isYouTubeSignedIn) R.string.online_subscriptions_section_title
                                        else R.string.guest_artists_section_title
                                    )
                                )
                                LazyRow(
                                    state = subscriptionsRowState,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = RowHorizontalPadding,
                                    horizontalArrangement = RowSpaced16
                                ) {
                                    items(
                                        items = subscriptions,
                                        key = { it.id },
                                        contentType = { "subscription_card" }
                                    ) { subscription ->
                                        Box(modifier = soundlyAnimateItem()) {
                                            SubscriptionCard(
                                                subscription = subscription,
                                                onClick = {
                                                    onArtistClick(
                                                        subscription.id,
                                                        subscription.name,
                                                        subscription.thumbnailUrl,
                                                        "https://music.youtube.com/channel/${subscription.id}"
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── 5. Podcasts (solo con cuenta YT Music activa) ────────────────────
        if (isYouTubeSignedIn && (podcastItems.isNotEmpty() || isPodcastsLoading)) {
            item(key = "sec_podcasts", contentType = "section_podcasts") {
                Box(modifier = soundlyAnimateItem()) {
                    Crossfade(
                        targetState = isPodcastsLoading && podcastItems.isEmpty(),
                        animationSpec = tween(durationMillis = 280),
                        label = "online_podcasts_fade",
                    ) { showShimmer ->
                        if (showShimmer) {
                            ShimmerBibliotecaPodcastsRow()
                        } else {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SectionTitle(stringResource(R.string.online_podcasts_section_title))
                                LazyRow(
                                    state = podcastsRowState,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = RowHorizontalPadding,
                                    horizontalArrangement = RowSpaced14
                                ) {
                                    itemsIndexed(
                                        items = podcastItems,
                                        key = { index, item -> "${item.id}_${item.title}_$index" },
                                        contentType = { _, _ -> "podcast_card" }
                                    ) { _, item ->
                                        Box(modifier = soundlyAnimateItem()) {
                                            PodcastCard(item = item, onClick = { onPodcastClick(item) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "bottom_spacer", contentType = "spacer") {
            val navStackHeight = LocalNavStackHeight.current
            Spacer(modifier = Modifier.height(navStackHeight + 32.dp))
        }
    }
}

@Composable
private fun PlaylistsSectionRow(
    rowState: LazyListState,
    playlists: List<Playlist>,
    activeSpotifyImportsFlow: StateFlow<List<ActiveSpotifyImport>>,
    isYouTubeSignedIn: Boolean,
    isHostPageVisible: Boolean,
    onCreatePlaylistClick: () -> Unit,
    onImportSpotifyClick: () -> Unit,
    onImportingSpotifyClick: (ActiveSpotifyImport) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onPlaylistLongClick: (Playlist, Rect?) -> Unit
) {
    val activeSpotifyImports by activeSpotifyImportsFlow.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(stringResource(R.string.online_playlists_section_title))
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = RowHorizontalPadding,
            horizontalArrangement = RowSpaced14
        ) {
            item(key = "new_playlist", contentType = "new_playlist") {
                Box(modifier = soundlyAnimateItem()) {
                    NewPlaylistCard(
                        isYouTubeSignedIn = isYouTubeSignedIn,
                        onClick = onCreatePlaylistClick,
                    )
                }
            }
            item(key = "import_spotify", contentType = "import_spotify") {
                Box(modifier = soundlyAnimateItem()) {
                    ImportSpotifyCard(
                        isYouTubeSignedIn = isYouTubeSignedIn,
                        onClick = onImportSpotifyClick,
                    )
                }
            }
            items(
                items = activeSpotifyImports,
                key = { "importing_${it.importId}" },
                contentType = { "importing_spotify" }
            ) { importing ->
                SpotifyImportingPlaylistCard(
                    item = importing,
                    isHostPageVisible = isHostPageVisible,
                    onClick = { onImportingSpotifyClick(importing) },
                    modifier = soundlyAnimateItem()
                )
            }
            items(
                items = playlists,
                key = { "playlist_${it.id}" },
                contentType = { "playlist" }
            ) { playlist ->
                PlaylistCard(
                    playlist = playlist,
                    onClick = { onPlaylistClick(playlist.id) },
                    onLongClick = { origin -> onPlaylistLongClick(playlist, origin) },
                    modifier = soundlyAnimateItem()
                )
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Secciones y constantes hoisteadas
// ────────────────────────────────────────────────────────────────────────────

private val RowHorizontalPadding = PaddingValues(horizontal = 20.dp)
private val RowSpaced14 = Arrangement.spacedBy(14.dp)
private val RowSpaced16 = Arrangement.spacedBy(16.dp)

private val LibraryCardWidth = 162.dp
private val LibraryCardArtwork = 162.dp
private val LibraryCardShape = RoundedCornerShape(20.dp)
private val DownloadBadgeShape = RoundedCornerShape(50)
private val FolderBadgeShape = RoundedCornerShape(12.dp)
private val FolderTileShape12 = RoundedCornerShape(12.dp)
private val FolderTileShape13 = RoundedCornerShape(13.dp)
private val FolderTileShape15 = RoundedCornerShape(15.dp)
private val FolderTileShape16 = RoundedCornerShape(16.dp)

private val DownloadScrimBrush = Brush.verticalGradient(
    0.48f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.62f)
)
private val FolderScrimBrush = Brush.verticalGradient(
    0.48f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.7f)
)
private val FolderLightScrimBrush = Brush.verticalGradient(
    0.58f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.22f)
)
private val DownloadBadgeBorder = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f))
private val SpotifyBadgeBorder = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f))
private val FolderBadgeBorder = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
private val FolderLightBadgeBorder = BorderStroke(1.dp, Color.Black.copy(alpha = 0.08f))
private val SpotifyGreen = Color(0xFF1DB954)
private val SpotifyShimmerColors = listOf(
    Color.Transparent,
    Color.White.copy(alpha = 0.16f),
    SpotifyGreen.copy(alpha = 0.22f),
    Color.White.copy(alpha = 0.16f),
    Color.Transparent
)

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.ExtraBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp)
    )
}

@Composable
private fun MediaArtwork(
    artwork: Any?,
    fallback: Int = R.drawable.playlist_favicon,
    transitionKey: String? = null,
    coverModel: Any? = artwork,
    modifier: Modifier = Modifier
) {
    val modelData = coverModel ?: artwork ?: fallback
    val stableRequest = rememberStableCoverRequest(
        model = modelData,
        containerKey = transitionKey,
        targetSizePx = 400
    )
    val hasCache = hasCachedCover(modelData, transitionKey)
    val fallbackPainter = painterResource(fallback)
    var isImageLoading by remember(stableRequest) {
        mutableStateOf(!hasCache && coverModel != null && modelData != fallback)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .containerTransformSource(
                key = transitionKey,
                cornerRadius = 18.dp,
                coverModel = coverModel,
            )
            .clip(LibraryCardShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        AsyncImage(
            model = stableRequest,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onLoading = { if (!hasCache && coverModel != null && modelData != fallback) isImageLoading = true },
            onError = { isImageLoading = false },
            onSuccess = {
                isImageLoading = false
                if (coverModel != null) {
                    recordContainerCacheKey(transitionKey, it.result.memoryCacheKey)
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        ShimmerItemOverlay(
            visible = isImageLoading,
            shape = LibraryCardShape,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun CardTexts(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DownloadedCard(
    item: DownloadedContent,
    activeDownloadsFlow: StateFlow<Map<String, CacheDownloadProgress>>,
    onClick: () -> Unit
) {
    val progressFlow = remember(activeDownloadsFlow, item.key) {
        activeDownloadsFlow
            .map { it[item.key] }
            .distinctUntilChanged()
    }
    val progress by progressFlow.collectAsStateWithLifecycle(initialValue = null)

    val coverModel = item.artworkUrl.takeIf { it.isNotBlank() }
    val opensDetail = !(item.type == CachedContentType.ALBUM && item.isLocal && item.id.toLongOrNull() == null)
    val actionItem: Any = remember(item.id, item.type, item.isLocal, item.title, item.subtitle, item.artworkUrl, item.songCount) {
        when {
            item.isLocal && item.type == CachedContentType.ALBUM && item.id.toLongOrNull() != null ->
                CloudHomeItem("local_album:" + item.id, item.title, item.subtitle, item.artworkUrl, ResultType.ALBUM)
            item.isLocal && item.type == CachedContentType.PLAYLIST ->
                Playlist(item.id, item.title, item.songCount, false, updatedAt = 0L)
            else -> CloudHomeItem(
                item.id,
                item.title,
                item.subtitle,
                item.artworkUrl,
                if (item.type == CachedContentType.ALBUM) ResultType.ALBUM else ResultType.PLAYLIST
            )
        }
    }
    val resolvedKey = rememberScopedContainerKey(null, "bib_online_dl_${item.id}")

    val statusSubtitle = when {
        progress != null && progress!!.totalSongs > 0 ->
            "${progress!!.completedSongs}/${progress!!.totalSongs} · ${progress!!.overallPercent}%"
        progress != null -> "${progress!!.overallPercent}%"
        item.songCount > 0 && item.subtitle.isNotBlank() ->
            "${item.subtitle} · ${stringResource(R.string.songs_count, item.songCount)}"
        item.songCount > 0 -> stringResource(R.string.songs_count, item.songCount)
        else -> item.subtitle
    }

    Column(
        modifier = Modifier
            .width(LibraryCardWidth)
            .mediaItemClickable(actionItem, onClick = {
                if (opensDetail) {
                    markContainerTransformTap(resolvedKey, coverModel)
                }
                onClick()
            })
    ) {
        Box(
            modifier = Modifier
                .size(LibraryCardArtwork)
                .clip(LibraryCardShape)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    shape = LibraryCardShape
                )
        ) {
            MediaArtwork(
                artwork = coverModel,
                transitionKey = if (opensDetail) resolvedKey else null,
                coverModel = coverModel,
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DownloadScrimBrush)
            )

            Surface(
                shape = DownloadBadgeShape,
                color = Color(0xCC131217),
                border = DownloadBadgeBorder,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 9.dp, vertical = if (progress != null) 12.dp else 9.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    when {
                        progress != null -> {
                            Text(
                                text = "${progress!!.overallPercent}%",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        item.isComplete -> {
                            Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = null,
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(R.string.downloaded_badge_saved),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }

                        item.isLocal -> {
                            val primary = MaterialTheme.colorScheme.primary
                            Icon(
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = if (primary.luminance() > 0.45f) primary else Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = stringResource(R.string.downloaded_badge_local),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }

                        else -> {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(13.dp)
                            )
                            if (item.songCount > 0) {
                                Text(
                                    text = "${item.downloadedVideoIds.size}/${item.songCount}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            if (progress != null) {
                val p = progress!!
                LinearProgressIndicator(
                    progress = { (p.overallPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        CardTexts(
            title = item.title,
            subtitle = statusSubtitle
        )
    }
}

@Composable
private fun FolderCard(folder: FolderSummary, onClick: () -> Unit) {
    val context = LocalContext.current
    val resolvedKey = rememberScopedContainerKey(null, "bib_online_folder_${folder.path.hashCode()}")
    val previewUris = folder.previewArtworkUris
    val scheme = MaterialTheme.colorScheme
    val isDark = LocalIsDarkTheme.current || scheme.surface.luminance() < 0.5f
    val primaryColor = scheme.primary
    val cardBaseBg = if (isDark) Color(0xFF191720) else Color(0xFFF0EFF4)
    val singleBaseBg = if (isDark) Color(0xFF17151D) else Color(0xFFEBEAEF)
    val stackBackBg1 = if (isDark) Color(0xFF2A2635) else Color(0xFFDCD9E5)
    val stackBackBg2 = if (isDark) Color(0xFF221F2B) else Color(0xFFE4E1EC)
    val tileRimColor = if (isDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.08f)
    val badgeBgColor = if (isDark) Color(0xCC141218) else Color.White.copy(alpha = 0.94f)
    val badgeBorder = if (isDark) FolderBadgeBorder else FolderLightBadgeBorder
    val badgeIconTint = if (isDark) {
        if (primaryColor.luminance() > 0.45f) primaryColor else Color.White
    } else {
        if (primaryColor.luminance() < 0.55f) primaryColor else scheme.onSurface
    }
    val emptyIconTint = if (isDark) {
        if (primaryColor.luminance() > 0.45f) primaryColor else Color.White
    } else {
        if (primaryColor.luminance() < 0.65f) primaryColor else scheme.onSurface
    }

    val emptyRadialBrush = remember(primaryColor, cardBaseBg, isDark) {
        Brush.radialGradient(
            colors = listOf(primaryColor.copy(alpha = if (isDark) 0.22f else 0.12f), cardBaseBg)
        )
    }
    val singleRadialBrush = remember(primaryColor, singleBaseBg, isDark) {
        Brush.radialGradient(
            colors = listOf(primaryColor.copy(alpha = if (isDark) 0.16f else 0.10f), singleBaseBg)
        )
    }

    Column(
        modifier = Modifier
            .width(LibraryCardWidth)
            .clickable {
                markContainerTransformTap(resolvedKey, null)
                onClick()
            }
    ) {
        Box(
            modifier = Modifier
                .size(LibraryCardArtwork)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = 18.dp,
                    coverModel = null,
                )
                .clip(LibraryCardShape)
                .background(cardBaseBg)
                .border(
                    width = 1.dp,
                    color = scheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.40f),
                    shape = LibraryCardShape
                )
        ) {
            when (previewUris.size) {
                0 -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(emptyRadialBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = emptyIconTint,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                }

                1 -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(singleRadialBrush),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .offset(x = (-6).dp, y = (-4).dp)
                                .size(92.dp)
                                .graphicsLayer { rotationZ = 6f }
                                .clip(FolderTileShape16)
                                .background(stackBackBg1)
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = 5.dp, y = 2.dp)
                                .size(92.dp)
                                .graphicsLayer { rotationZ = 12f }
                                .clip(FolderTileShape16)
                                .background(stackBackBg2)
                        )
                        FolderArtworkTile(
                            model = previewUris[0],
                            context = context,
                            size = 94.dp,
                            shape = FolderTileShape16,
                            isDark = isDark,
                            modifier = Modifier
                                .graphicsLayer { rotationZ = 18f }
                                .border(
                                    width = 1.dp,
                                    color = tileRimColor,
                                    shape = FolderTileShape16
                                )
                        )
                    }
                }

                2 -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        FolderArtworkTile(
                            model = previewUris[0],
                            context = context,
                            size = 76.dp,
                            shape = FolderTileShape15,
                            isDark = isDark,
                            modifier = Modifier
                                .offset(x = (-20).dp, y = (-18).dp)
                                .graphicsLayer { rotationZ = 18f }
                                .border(
                                    width = 1.dp,
                                    color = tileRimColor,
                                    shape = FolderTileShape15
                                )
                        )
                        FolderArtworkTile(
                            model = previewUris[1],
                            context = context,
                            size = 76.dp,
                            shape = FolderTileShape15,
                            isDark = isDark,
                            modifier = Modifier
                                .offset(x = 20.dp, y = 12.dp)
                                .graphicsLayer { rotationZ = 24f }
                                .border(
                                    width = 1.dp,
                                    color = tileRimColor,
                                    shape = FolderTileShape15
                                )
                        )
                    }
                }

                3 -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .wrapContentSize(unbounded = true)
                                .offset(y = (-6).dp)
                                .graphicsLayer { rotationZ = 22f },
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            FolderArtworkTile(
                                model = previewUris[0],
                                context = context,
                                size = 66.dp,
                                shape = FolderTileShape13,
                                isDark = isDark
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FolderArtworkTile(
                                    model = previewUris[1],
                                    context = context,
                                    size = 66.dp,
                                    shape = FolderTileShape13,
                                    isDark = isDark
                                )
                                FolderArtworkTile(
                                    model = previewUris[2],
                                    context = context,
                                    size = 66.dp,
                                    shape = FolderTileShape13,
                                    isDark = isDark
                                )
                            }
                        }
                    }
                }

                else -> {
                    // 4 o más carátulas: collage diagonal 2x2 de 4 tiles distintos (sin duplicar decodes)
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier
                                .wrapContentSize(unbounded = true)
                                .offset(x = (-2).dp, y = (-6).dp)
                                .graphicsLayer { rotationZ = 24f },
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                FolderArtworkTile(model = previewUris[0], context = context, size = 72.dp, shape = FolderTileShape12, isDark = isDark)
                                FolderArtworkTile(model = previewUris[1], context = context, size = 72.dp, shape = FolderTileShape12, isDark = isDark)
                            }
                            Row(
                                modifier = Modifier.padding(start = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                FolderArtworkTile(model = previewUris[2], context = context, size = 72.dp, shape = FolderTileShape12, isDark = isDark)
                                FolderArtworkTile(model = previewUris[3], context = context, size = 72.dp, shape = FolderTileShape12, isDark = isDark)
                            }
                        }
                    }
                }
            }

            if (previewUris.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isDark) FolderScrimBrush else FolderLightScrimBrush)
                )

                Surface(
                    shape = FolderBadgeShape,
                    color = badgeBgColor,
                    border = badgeBorder,
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = badgeIconTint,
                        modifier = Modifier
                            .padding(7.dp)
                            .size(20.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        CardTexts(
            title = folder.name,
            subtitle = stringResource(
                if (folder.songCount == 1) R.string.song_count_singular else R.string.songs_count,
                folder.songCount
            )
        )
    }
}

@Composable
private fun FolderArtworkTile(
    model: Any?,
    context: Context,
    size: Dp = 60.dp,
    shape: Shape = FolderTileShape12,
    isDark: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tileBg = if (isDark) Color(0xFF282532) else Color(0xFFE0DDE8)
    if (model != null) {
        val request = remember(context, model) {
            ImageRequest.Builder(context)
                .data(model)
                .size(180)
                .crossfade(true)
                .build()
        }
        val placeholderPainter = painterResource(R.drawable.playlist_favicon)
        val hasTileCache = request.placeholderMemoryCacheKey != null
        var isTileLoading by remember(request) { mutableStateOf(!hasTileCache) }
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(tileBg)
        ) {
            AsyncImage(
                model = request,
                placeholder = if (hasTileCache) null else placeholderPainter,
                error = placeholderPainter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onLoading = { if (!hasTileCache) isTileLoading = true },
                onError = { isTileLoading = false },
                onSuccess = { isTileLoading = false },
                modifier = Modifier.fillMaxSize()
            )
            ShimmerItemOverlay(
                visible = isTileLoading,
                shape = shape,
                modifier = Modifier.fillMaxSize()
            )
        }
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(tileBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.22f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun NewPlaylistCard(
    isYouTubeSignedIn: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(LibraryCardWidth)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(LibraryCardArtwork)
                .clip(LibraryCardShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        CardTexts(
            title = stringResource(R.string.online_create_playlist_btn),
            subtitle = stringResource(
                if (isYouTubeSignedIn) R.string.online_create_playlist_desc
                else R.string.online_create_playlist_desc_guest
            )
        )
    }
}

@Composable
private fun ImportSpotifyCard(
    isYouTubeSignedIn: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(LibraryCardWidth)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(LibraryCardArtwork)
                .clip(LibraryCardShape)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    shape = LibraryCardShape,
                ),
            contentAlignment = Alignment.Center
        ) {
            com.soundly.feature.biblioteca.MultiProviderLibraryArt(
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        CardTexts(
            title = stringResource(R.string.import_playlists_card_title),
            subtitle = stringResource(R.string.import_playlists_card_subtitle),
        )
    }
}

@Composable
private fun SpotifyImportingPlaylistCard(
    item: ActiveSpotifyImport,
    isHostPageVisible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val phaseSubtitle = when (item.phase) {
        SpotifyImportPhase.FETCHING_PLAYLIST ->
            stringResource(R.string.spotify_import_fetching)
        SpotifyImportPhase.MATCHING_TRACKS ->
            stringResource(R.string.spotify_import_phase_matching, item.completedTracks, item.totalTracks)
        SpotifyImportPhase.SAVING_PLAYLIST ->
            stringResource(R.string.spotify_import_saving)
    }
    val fraction = if (item.phase == SpotifyImportPhase.MATCHING_TRACKS && item.totalTracks > 0) {
        (item.completedTracks.toFloat() / item.totalTracks.toFloat()).coerceIn(0f, 1f)
    } else null

    val shimmerProgressState = if (isHostPageVisible) {
        val infiniteTransition = rememberInfiniteTransition(label = "spotify_import_shimmer")
        infiniteTransition.animateFloat(
            initialValue = -0.6f,
            targetValue = 1.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1350, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_sweep"
        )
    } else {
        null
    }

    val coverRequest = remember(context, item.thumbnailUrl) {
        item.thumbnailUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(400)
                .crossfade(true)
                .build()
        }
    }

    Column(
        modifier = modifier
            .width(LibraryCardWidth)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(LibraryCardArtwork)
                .clip(LibraryCardShape)
                .background(Color(0xFF181C1A)),
            contentAlignment = Alignment.Center
        ) {
            if (coverRequest != null) {
                val fallbackPainter = painterResource(R.drawable.playlist_favicon)
                AsyncImage(
                    model = coverRequest,
                    placeholder = fallbackPainter,
                    error = fallbackPainter,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (coverRequest == null) 0.18f else 0.48f))
            )

            if (shimmerProgressState != null) {
                Spacer(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val band = size.width * 0.65f
                            val brush = Brush.linearGradient(
                                colors = SpotifyShimmerColors,
                                start = Offset(-band, 0f),
                                end = Offset(band, size.height)
                            )
                            onDrawBehind {
                                val centerX = shimmerProgressState.value * size.width
                                translate(left = centerX) {
                                    drawRect(
                                        brush = brush,
                                        topLeft = Offset(-band, 0f),
                                        size = androidx.compose.ui.geometry.Size(band * 2f, size.height)
                                    )
                                }
                            }
                        }
                )
            }

            val providerAccent = if (item.provider == com.soundly.data.importer.ImportProvider.TIDAL) {
                Color.White
            } else {
                item.provider.brandColor
            }
            Box(contentAlignment = Alignment.Center) {
                if (fraction != null) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        color = providerAccent,
                        trackColor = Color.White.copy(alpha = 0.24f),
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(52.dp)
                    )
                    Text(
                        text = "${(fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                } else if (isHostPageVisible) {
                    CircularProgressIndicator(
                        color = providerAccent,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(48.dp)
                    )
                } else {
                    CircularProgressIndicator(
                        progress = { 0.35f },
                        color = providerAccent,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
            ) {
                com.soundly.feature.biblioteca.ProviderBrandIcon(
                    provider = item.provider,
                    size = 28.dp,
                    cornerRadius = 9.dp,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        CardTexts(
            title = item.title,
            subtitle = phaseSubtitle
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistCard(
    playlist: Playlist,
    onClick: () -> Unit,
    onLongClick: (Rect?) -> Unit,
    modifier: Modifier = Modifier
) {
    val coverModel: Any? = playlist.artworkUri
    val artwork: Any? = playlist.artworkUri ?: R.drawable.playlist_favicon
    val resolvedKey = rememberScopedContainerKey(null, "bib_online_pl_${playlist.id}")
    val name = if (playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID) {
        stringResource(R.string.liked_songs_title)
    } else {
        playlist.name
    }
    Column(
        modifier = modifier
            .width(LibraryCardWidth)
            .mediaItemClickable(
                item = playlist,
                onClick = {
                    markContainerTransformTap(resolvedKey, coverModel)
                    onClick()
                },
                onMenuAt = onLongClick
            )
    ) {
        MediaArtwork(
            artwork = artwork,
            transitionKey = resolvedKey,
            coverModel = coverModel,
        )
        Spacer(modifier = Modifier.height(6.dp))
        CardTexts(
            title = name,
            subtitle = stringResource(R.string.songs_count, playlist.songCount)
        )
    }
}

@Composable
private fun SubscriptionCard(subscription: ArtistSubscription, onClick: () -> Unit) {
    val coverModel = subscription.thumbnailUrl.takeIf { it.isNotBlank() }
    val resolvedKey = rememberScopedContainerKey(null, "bib_online_sub_${subscription.id}")
    val actionItem = remember(subscription.id, subscription.name, subscription.thumbnailUrl) {
        CloudHomeItem(subscription.id, subscription.name, "", subscription.thumbnailUrl, ResultType.ARTIST)
    }
    val fallbackPainter = painterResource(R.drawable.playlist_favicon)
    Column(
        modifier = Modifier
            .width(LibraryCardWidth)
            .mediaItemClickable(actionItem, onClick = {
                markContainerTransformTap(resolvedKey, coverModel)
                onClick()
            }),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val modelData = coverModel ?: R.drawable.playlist_favicon
        val stableRequest = rememberStableCoverRequest(
            model = modelData,
            containerKey = resolvedKey,
            targetSizePx = 400
        )
        val hasCache = hasCachedCover(modelData, resolvedKey)
        var isAvatarLoading by remember(stableRequest) {
            mutableStateOf(!hasCache && coverModel != null)
        }

        Box(
            modifier = Modifier
                .size(LibraryCardArtwork)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = CircleCornerRadius,
                    coverModel = coverModel,
                )
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = stableRequest,
                placeholder = if (hasCache) null else fallbackPainter,
                error = fallbackPainter,
                contentDescription = subscription.name,
                contentScale = ContentScale.Crop,
                onLoading = { if (!hasCache && coverModel != null) isAvatarLoading = true },
                onError = { isAvatarLoading = false },
                onSuccess = {
                    isAvatarLoading = false
                    if (coverModel != null) {
                        recordContainerCacheKey(resolvedKey, it.result.memoryCacheKey)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            ShimmerItemOverlay(
                visible = isAvatarLoading,
                shape = CircleShape,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = subscription.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PodcastCard(item: CloudHomeItem, onClick: () -> Unit) {
    val coverModel = item.thumbnailUrl.takeIf { it.isNotBlank() }
    val resolvedKey = rememberScopedContainerKey(null, "bib_online_pod_${item.id}")
    val fallbackIcon = if (item.type == ResultType.SONG || item.type == ResultType.VIDEO) {
        Icons.Rounded.Podcasts
    } else null
    Column(
        modifier = Modifier
            .width(LibraryCardWidth)
            .mediaItemClickable(item, onClick = {
                markContainerTransformTap(resolvedKey, coverModel)
                onClick()
            })
    ) {
        if (fallbackIcon != null && item.thumbnailUrl.isBlank()) {
            Box(
                modifier = Modifier
                    .size(LibraryCardArtwork)
                    .containerTransformSource(
                        key = resolvedKey,
                        cornerRadius = 18.dp,
                        coverModel = null,
                    )
                    .clip(LibraryCardShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fallbackIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
            }
        } else {
            MediaArtwork(
                artwork = coverModel,
                transitionKey = resolvedKey,
                coverModel = coverModel,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        CardTexts(title = item.title, subtitle = item.subtitle)
    }
}
