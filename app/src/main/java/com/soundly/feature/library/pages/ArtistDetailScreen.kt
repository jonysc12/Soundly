package com.soundly.feature.library.pages

import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.data.canvas.AppleArtistArtRepository
import com.soundly.data.canvas.ArtistSignature
import com.soundly.data.canvas.ArtistSignatureRepository
import com.soundly.data.canvas.CanvasArtwork
import com.soundly.data.canvas.SignatureInkTransformation
import com.soundly.data.model.Album
import com.soundly.data.model.Artist
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.feature.library.components.DetailActionsRow
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenuButton
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.feature.library.components.toActionSong
import com.soundly.feature.library.utils.getDetailNameColor
import com.soundly.feature.library.utils.getImmersiveBackgroundColor
import com.soundly.feature.library.utils.rememberAdaptedAccentColor
import com.soundly.feature.library.utils.rememberAlbumColors
import com.soundly.player.ArtistUiState
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.canvas.CanvasArtworkPlayer
import com.soundly.ui.componentes.fadingEdge
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemAlbum
import com.soundly.ui.componentes.listas.ItemCancionAlbum
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.LocalBackStackCoordinator
import com.soundly.ui.navigation.WithContainerSection
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.hasCachedCover
import com.soundly.ui.navigation.isContainerTransitionActive
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val SONGS_PREVIEW_COUNT = 5
private const val SVG_DECODE_WIDTH = 640

private val DIACRITICS_REGEX = Regex("\\p{M}")
private val EP_REGEX = Regex("\\bep(s)?\\b")
private val CORE_CATALOG_CATEGORIES = setOf("songs", "albums", "singles", "videos")
private val ALREADY_RENDERED_ARTIST_TITLES = setOf(
    "canciones más escuchadas", "canciones", "top songs", "top tracks",
    "álbumes", "albumes", "albums",
    "singles y eps", "singles", "singles & eps",
    "vídeos", "videos", "music videos"
)

private val SpotlightCoverShape = RoundedCornerShape(22.dp)
private val VideoThumbShape = RoundedCornerShape(20.dp)

private val SharpHeroFadeMask = Brush.verticalGradient(
    0.00f to Color.Black,
    0.58f to Color.Black,
    0.88f to Color.Transparent,
    1.00f to Color.Transparent,
)

private val BlurredHeroFadeMask = Brush.verticalGradient(
    0.00f to Color.Transparent,
    0.48f to Color.Transparent,
    0.72f to Color.Black,
    0.88f to Color.Black,
    0.98f to Color.Transparent,
    1.00f to Color.Transparent,
)

private data class PreparedArtistExtraSection(
    val index: Int,
    val title: String,
    val songs: List<Song>,
    val cards: List<PreparedArtistSectionCard>,
    val isArtistShelf: Boolean,
)

private data class PreparedArtistSectionCard(
    val raw: CloudHomeItem,
    val album: Album,
    val artUri: Uri,
)

internal fun classifyArtistSectionCategory(title: String): String {
    val name = java.text.Normalizer.normalize(title.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(DIACRITICS_REGEX, "")
    return when {
        name.contains("single") || EP_REGEX.containsMatchIn(name) -> "singles"
        name.contains("album") -> "albums"
        name.contains("video") -> "videos"
        name.contains("song") || name.contains("cancion") || name.contains("track") -> "songs"
        else -> name
    }
}

private fun formatTrackDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    artistId: Long,
    cloudArtistId: String? = null,
    cloudName: String? = null,
    cloudThumbnailUrl: String? = null,
    cloudUrl: String? = null,
    viewModel: ArtistDetailViewModel = hiltViewModel(),
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onCloudAlbumClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onBack: () -> Unit = {},
    onViewQueue: () -> Unit = {},
    applySystemBarStyle: Boolean = true,
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onPlayCollection: (List<Song>, Boolean) -> Unit = { _, _ -> },
    onCloudPlaylistClick: ((String, String, String, String) -> Unit)? = null,
) {
    val mediaNavigation = com.soundly.feature.library.components.LocalMediaNavigation.current
    fun openPlaylist(item: CloudHomeItem) {
        if (onCloudPlaylistClick != null) onCloudPlaylistClick(item.id, item.title, item.subtitle, item.thumbnailUrl)
        else mediaNavigation?.openPlaylist?.invoke(
            com.soundly.data.model.Playlist(
                id = item.id,
                name = item.title,
                songCount = 0,
                isAutoGenerated = false,
                artworkUri = item.thumbnailUrl.takeIf { it.isNotBlank() }?.let(Uri::parse),
            )
        )
    }

    val density = LocalDensity.current
    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val lyricsViewModel: com.soundly.ui.screens.settings.pages.LyricsViewModel = hiltViewModel()
    val configuration = LocalConfiguration.current
    val navStackHeight = LocalNavStackHeight.current

    val appMode by viewModel.appMode.collectAsStateWithLifecycle()
    val isOfflineMode = appMode == AppMode.OFFLINE

    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val finalArtistId = artistId

    val localMatch = remember(artists, finalArtistId, cloudName) {
        artists.find {
            (finalArtistId != 0L && (it.id == finalArtistId || com.soundly.data.model.generateArtistId(it.name) == finalArtistId)) ||
                (!cloudName.isNullOrBlank() && it.name.equals(cloudName, ignoreCase = true))
        }
    }

    val initialPlayerFallback = remember(finalArtistId, cloudName, cloudThumbnailUrl, localMatch, isOfflineMode) {
        if (isOfflineMode) {
            // En Modo Offline jamás se infieren nombres o carátulas desde la nube ni de una pista ajena en curso.
            return@remember (null to "")
        }
        val snap = playbackViewModel.uiState.value
        val playingSong = snap.queue.getOrNull(snap.currentSongIndex)?.takeIf { it.id == snap.currentSongId }
            ?: snap.queue.find { it.id == snap.currentSongId }
        val resolvedName = if (!cloudName.isNullOrBlank()) {
            cloudName
        } else if (finalArtistId != 0L) {
            val fromSongList = playingSong?.artistNames?.find {
                com.soundly.data.model.generateArtistId(it) == finalArtistId
            }
            val fromArtistsInfo = snap.artistsInfo.find {
                com.soundly.data.model.generateArtistId(it.name) == finalArtistId
            }?.name
            val fromMainInfo = snap.artistInfo.name.takeIf {
                it.isNotBlank() && com.soundly.data.model.generateArtistId(it) == finalArtistId
            }
            fromSongList
                ?: fromArtistsInfo
                ?: fromMainInfo
                ?: localMatch?.name
        } else {
            localMatch?.name
        }
        val resolvedThumb = if (!cloudThumbnailUrl.isNullOrBlank()) {
            cloudThumbnailUrl
        } else if (!resolvedName.isNullOrBlank()) {
            val songMatchesArtist = playingSong?.artistNames?.any { it.equals(resolvedName, ignoreCase = true) } == true
            snap.artistsInfo.find {
                it.name.equals(resolvedName, ignoreCase = true)
            }?.imageUrl?.takeIf { it.isNotBlank() }
                ?: snap.artistInfo.takeIf { it.name.equals(resolvedName, ignoreCase = true) }
                    ?.imageUrl?.takeIf { it.isNotBlank() }
                ?: playingSong?.takeIf { songMatchesArtist }?.thumbnailUrl.orEmpty()
        } else {
            ""
        }
        resolvedName to resolvedThumb
    }
    val effectiveCloudName = initialPlayerFallback.first
    val effectiveCloudThumbnailUrl = initialPlayerFallback.second

    // Separación estricta de contexto: en Modo Offline la vista de detalle de Artista es 100% local.
    val isCloud = !isOfflineMode && (
        !cloudArtistId.isNullOrBlank() ||
            !cloudName.isNullOrBlank() ||
            !cloudUrl.isNullOrBlank() ||
            (localMatch == null && !effectiveCloudName.isNullOrBlank())
        )

    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val favoriteArtistIds by viewModel.favoriteArtistIds.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembershipBySong by viewModel.playlistMembershipBySong.collectAsStateWithLifecycle()

    val rawCloudDetail by viewModel.cloudArtistDetail.collectAsStateWithLifecycle()
    val activeCloudArtistId by viewModel.activeCloudArtistId.collectAsStateWithLifecycle()
    val rawIsCloudLoading by viewModel.isCloudLoading.collectAsStateWithLifecycle()

    val targetCloudArtistId = remember(isCloud, cloudArtistId, effectiveCloudName) {
        if (!isCloud || effectiveCloudName.isNullOrBlank()) null
        else (cloudArtistId ?: "").ifBlank {
            com.soundly.data.model.generateArtistId(effectiveCloudName).toString()
        }
    }

    // Nunca se expone el estado cacheado de otro artista consultado previamente ni datos nube en Modo Offline.
    val cloudDetail = remember(isOfflineMode, isCloud, targetCloudArtistId, activeCloudArtistId, rawCloudDetail) {
        if (!isOfflineMode && isCloud && targetCloudArtistId != null && activeCloudArtistId == targetCloudArtistId) {
            rawCloudDetail
        } else {
            null
        }
    }
    val isCloudLoading = !isOfflineMode &&
        isCloud &&
        targetCloudArtistId != null &&
        activeCloudArtistId == targetCloudArtistId &&
        rawIsCloudLoading

    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(isOfflineMode, isCloud, targetCloudArtistId, cloudUrl, effectiveCloudName) {
        if (isOfflineMode || !isCloud) {
            viewModel.clearRemoteArtistState(evictCaches = isOfflineMode)
        } else if (targetCloudArtistId != null && !effectiveCloudName.isNullOrBlank()) {
            val dummyArtist = com.soundly.cloud.Artist(
                id = targetCloudArtistId,
                name = effectiveCloudName,
                thumbnailUrl = effectiveCloudThumbnailUrl ?: "",
                url = (cloudUrl ?: "").ifBlank {
                    "https://music.youtube.com/search?q=${java.net.URLEncoder.encode(effectiveCloudName, "UTF-8")}"
                }
            )
            viewModel.loadCloudArtistDetail(dummyArtist)
        }
    }

    val artist by remember(localMatch, effectiveCloudName, isCloud, isOfflineMode, cloudDetail) {
        derivedStateOf {
            if (isCloud && !isOfflineMode) {
                Artist(
                    id = localMatch?.id ?: 0L,
                    name = effectiveCloudName ?: "Artista",
                    songCount = cloudDetail?.songs?.size ?: localMatch?.songCount ?: 0,
                    albumCount = cloudDetail?.albums?.size ?: localMatch?.albumCount ?: 0,
                )
            } else {
                localMatch
            }
        }
    }

    val resolvedLocalArtistId = localMatch?.id ?: finalArtistId
    val localArtistSongs by remember(resolvedLocalArtistId) {
        viewModel.getSongsForArtist(resolvedLocalArtistId)
    }.collectAsStateWithLifecycle(initialValue = viewModel.getSongsSnapshotForArtist(resolvedLocalArtistId))

    val artistSongs = remember(localArtistSongs, cloudDetail, isCloud, isOfflineMode) {
        if (isCloud && !isOfflineMode) {
            if (cloudDetail != null) {
                cloudDetail.songs
                    .filter { it.resultType == ResultType.SONG || it.resultType == ResultType.VIDEO }
                    .map { s ->
                        Song(
                            id = s.id.hashCode().toLong(),
                            title = s.title,
                            artist = s.artist,
                            artistId = 0L,
                            album = s.album.ifEmpty { "Cloud Album" },
                            albumId = 0L,
                            dateAdded = 0L,
                            duration = s.durationSeconds * 1000L,
                            path = s.streamUrl ?: s.videoUrl,
                            thumbnailUrl = s.thumbnailUrl,
                        )
                    }
            } else emptyList()
        } else {
            localArtistSongs
        }
    }

    val artistAlbums = remember(albums, localArtistSongs, artist?.name, cloudDetail, isCloud, isOfflineMode) {
        when {
            isCloud && !isOfflineMode && cloudDetail != null && cloudDetail.albums.isNotEmpty() -> {
                cloudDetail.albums.map { a ->
                    Album(
                        id = a.id.hashCode().toLong(),
                        name = a.title,
                        artist = a.artist,
                        songCount = a.songCount,
                        artworkUri = if (a.thumbnailUrl.isNotBlank()) Uri.parse(a.thumbnailUrl) else null,
                    )
                }
            }
            isCloud && !isOfflineMode -> emptyList()
            else -> {
                val currentArtistName = artist?.name
                val localAlbumIds = localArtistSongs.mapNotNull { it.albumId.takeIf { id -> id != 0L } }.toSet()
                if (currentArtistName.isNullOrBlank() && localAlbumIds.isEmpty()) {
                    return@remember emptyList<Album>()
                }
                albums.filter { album ->
                    (album.id != 0L && album.id in localAlbumIds) ||
                        (!currentArtistName.isNullOrBlank() &&
                            com.soundly.data.model.splitArtistNames(album.artist)
                                .any { it.equals(currentArtistName, ignoreCase = true) })
                }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            }
        }
    }

    val artistSingles = remember(cloudDetail, isCloud, isOfflineMode) {
        if (!isCloud || isOfflineMode) return@remember emptyList<Album>()
        cloudDetail?.singles?.map { a ->
            Album(
                id = a.id.hashCode().toLong(),
                name = a.title,
                artist = a.artist,
                songCount = a.songCount,
                artworkUri = if (a.thumbnailUrl.isNotBlank()) Uri.parse(a.thumbnailUrl) else null,
            )
        } ?: emptyList()
    }

    val latestAlbum = remember(artistAlbums, artistSingles) {
        artistAlbums.firstOrNull() ?: artistSingles.firstOrNull()
    }

    val artistVideos = remember(cloudDetail, isCloud, isOfflineMode) {
        if (!isCloud || isOfflineMode) return@remember emptyList<Song>()
        cloudDetail?.videos?.map { s ->
            Song(
                id = s.id.hashCode().toLong(),
                title = s.title,
                artist = s.artist,
                artistId = 0L,
                album = s.album.ifEmpty { "Vídeo" },
                albumId = 0L,
                dateAdded = 0L,
                duration = s.durationSeconds * 1000L,
                path = s.streamUrl ?: s.videoUrl,
                thumbnailUrl = s.thumbnailUrl,
            )
        } ?: emptyList()
    }

    val topAlbums = remember(artistAlbums) { artistAlbums.take(8) }
    val topSingles = remember(artistSingles) { artistSingles.take(8) }
    val topVideos = remember(artistVideos) { artistVideos.take(8) }

    val extraCloudSections = remember(cloudDetail, isCloud, isOfflineMode) {
        if (!isCloud || isOfflineMode || cloudDetail == null) return@remember emptyList<PreparedArtistExtraSection>()
        cloudDetail.sections.mapIndexedNotNull { secIdx, section ->
            val normalizedTitle = section.title.trim().lowercase()
            if (normalizedTitle in ALREADY_RENDERED_ARTIST_TITLES || section.items.isEmpty()) {
                return@mapIndexedNotNull null
            }
            val sectionSongs = section.items.mapNotNull { s ->
                if (s.type != ResultType.SONG && s.type != ResultType.VIDEO) return@mapNotNull null
                Song(
                    id = s.id.hashCode().toLong(),
                    title = s.title,
                    artist = s.subtitle,
                    artistId = 0L,
                    album = section.title,
                    albumId = 0L,
                    dateAdded = 0L,
                    duration = 0L,
                    path = s.videoUrl,
                    thumbnailUrl = s.thumbnailUrl,
                )
            }
            val sectionCards = section.items.mapNotNull { cloudItem ->
                if (cloudItem.type == ResultType.SONG || cloudItem.type == ResultType.VIDEO) return@mapNotNull null
                val uri = if (cloudItem.thumbnailUrl.isNotBlank()) Uri.parse(cloudItem.thumbnailUrl) else Uri.EMPTY
                PreparedArtistSectionCard(
                    raw = cloudItem,
                    album = Album(
                        id = cloudItem.id.hashCode().toLong(),
                        name = cloudItem.title,
                        artist = cloudItem.subtitle,
                        songCount = 0,
                        artworkUri = if (uri != Uri.EMPTY) uri else null,
                    ),
                    artUri = uri,
                )
            }
            if (sectionSongs.isEmpty() && sectionCards.isEmpty()) return@mapIndexedNotNull null
            val isArtistShelf = sectionCards.isNotEmpty() && sectionCards.all { it.raw.type == ResultType.ARTIST }
            PreparedArtistExtraSection(
                index = secIdx,
                title = section.title,
                songs = sectionSongs,
                cards = sectionCards,
                isArtistShelf = isArtistShelf,
            )
        }.orEmpty()
    }

    val artistName = artist?.name ?: stringResource(R.string.library_label_artist)
    val isFavorite = resolvedLocalArtistId != 0L && resolvedLocalArtistId in favoriteArtistIds

    var catalogTitle by rememberSaveable(cloudArtistId, artistId) { mutableStateOf<String?>(null) }
    var catalogCategoryKey by rememberSaveable(cloudArtistId, artistId) { mutableStateOf("") }
    var renderedCatalogTitle by remember(cloudArtistId, artistId) { mutableStateOf(catalogTitle) }
    var renderedCatalogCategoryKey by remember(cloudArtistId, artistId) { mutableStateOf(catalogCategoryKey) }
    val catalogProgress = remember(cloudArtistId, artistId) { Animatable(if (catalogTitle != null) 1f else 0f) }
    var isPredictiveBackActive by remember(cloudArtistId, artistId) { mutableStateOf(false) }
    var predictiveBackEdge by remember(cloudArtistId, artistId) { mutableIntStateOf(0) }
    val catalogScope = rememberCoroutineScope()
    val catalogState by viewModel.catalog.collectAsStateWithLifecycle()
    val albumsLabel = stringResource(R.string.library_option_albums)
    val songsLabel = stringResource(R.string.library_option_songs)
    val singlesLabel = stringResource(R.string.media_singles)
    val videosLabel = stringResource(R.string.media_videos)

    fun resolveCatalogCategoryKey(title: String): String = when (title) {
        albumsLabel -> "albums"
        songsLabel -> "songs"
        singlesLabel -> "singles"
        videosLabel -> "videos"
        else -> classifyArtistSectionCategory(title)
    }

    fun buildCatalogSection(title: String): CloudHomeSection? {
        fun makeSection(label: String, type: String, seed: List<CloudHomeItem>): CloudHomeSection {
            val source = if (isCloud && !isOfflineMode) {
                cloudDetail?.sections?.firstOrNull { classifyArtistSectionCategory(it.title) == type }
            } else null
            return CloudHomeSection(label, seed, "ARTIST_CATALOG", browseId = source?.browseId, browseParams = source?.browseParams)
        }
        return when (title) {
            albumsLabel -> {
                val items = if (isCloud && !isOfflineMode) {
                    cloudDetail?.albums.orEmpty().map { CloudHomeItem(it.id, it.title, it.artist, it.thumbnailUrl, ResultType.ALBUM) }
                } else {
                    artistAlbums.map {
                        val artUri = it.artworkUri ?: viewModel.getAlbumArtUri(it.id)
                        CloudHomeItem("local_album:" + it.id, it.name, it.artist, artUri.toString(), ResultType.ALBUM)
                    }
                }
                makeSection(albumsLabel, "albums", items)
            }
            songsLabel -> {
                val items = if (isCloud && !isOfflineMode) {
                    cloudDetail?.songs.orEmpty()
                        .filter { it.resultType == ResultType.SONG || it.resultType == ResultType.VIDEO }
                        .map { CloudHomeItem(it.id, it.title, it.artist, it.thumbnailUrl, it.resultType) }
                } else {
                    artistSongs.map { CloudHomeItem("local_song:" + it.id, it.title, it.artist, it.artworkUri.toString(), ResultType.SONG) }
                }
                makeSection(songsLabel, "songs", items)
            }
            singlesLabel -> {
                if (isOfflineMode || !isCloud) null
                else makeSection(
                    singlesLabel,
                    "singles",
                    cloudDetail?.singles.orEmpty().map { CloudHomeItem(it.id, it.title, it.artist, it.thumbnailUrl, ResultType.ALBUM) }
                )
            }
            videosLabel -> {
                if (isOfflineMode || !isCloud) null
                else makeSection(
                    videosLabel,
                    "videos",
                    cloudDetail?.videos.orEmpty().map { CloudHomeItem(it.id, it.title, it.artist, it.thumbnailUrl, ResultType.VIDEO) }
                )
            }
            else -> {
                if (isOfflineMode || !isCloud) null
                else cloudDetail?.sections.orEmpty().firstOrNull {
                    classifyArtistSectionCategory(it.title) !in CORE_CATALOG_CATEGORIES && it.title == title
                }
            }
        }
    }
    fun openCatalog(title: String) {
        buildCatalogSection(title)?.let { section ->
            val category = resolveCatalogCategoryKey(title)
            viewModel.openCatalog(section)
            isPredictiveBackActive = false
            catalogCategoryKey = category
            renderedCatalogCategoryKey = category
            renderedCatalogTitle = title
            catalogTitle = title
        }
    }
    val requestCloseCatalog: () -> Unit = remember {
        {
            isPredictiveBackActive = false
            catalogTitle = null
        }
    }

    val visibleSongs = remember(artistSongs, searchActive, searchQuery) {
        if (searchActive && searchQuery.isNotBlank()) {
            artistSongs.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.artist.contains(searchQuery, ignoreCase = true) ||
                    it.album.contains(searchQuery, ignoreCase = true)
            }
        } else {
            artistSongs.take(SONGS_PREVIEW_COUNT)
        }
    }

    val cloudAvatarUrl = if (isOfflineMode) null else cloudDetail?.avatarUrl?.takeIf { it.isNotBlank() }
    val handedCover = LocalActiveContainerCover.current
    val artistArtUri = remember(artist, artists, artistAlbums, effectiveCloudThumbnailUrl, cloudAvatarUrl, handedCover, isOfflineMode) {
        val localUri = artist?.let { if (it.id != 0L) viewModel.getArtistArtUri(it.id) else null }
            ?: artistAlbums.firstOrNull()?.let { it.artworkUri ?: if (it.id != 0L) viewModel.getAlbumArtUri(it.id) else null }
        val remoteUrl = if (isOfflineMode) null else (cloudAvatarUrl ?: effectiveCloudThumbnailUrl?.takeIf { it.isNotBlank() })
        when {
            localUri != null -> localUri
            remoteUrl != null -> Uri.parse(remoteUrl.toHighResArtworkUrl())
            !isOfflineMode -> (handedCover as? Uri) ?: (handedCover as? String)?.toHighResArtworkUrl()?.let(Uri::parse)
            else -> (handedCover as? Uri)?.takeIf { it.scheme != "http" && it.scheme != "https" }
        }
    }
    val rawArtistInfo by viewModel.currentArtistInfo.collectAsStateWithLifecycle()
    val artistInfo = remember(isOfflineMode, rawArtistInfo, artistName) {
        if (isOfflineMode) null
        else rawArtistInfo?.takeIf { it.name.equals(artistName, ignoreCase = true) }
    }

    val isArtistOnline = !isOfflineMode && (isCloud || (cloudName?.isNotBlank() == true))
    val isYouTubeSignedIn by viewModel.isYouTubeSignedIn.collectAsStateWithLifecycle()
    val showYouTubeSubscription = isArtistOnline && isYouTubeSignedIn
    val subscribedArtistIds by viewModel.subscribedArtistIds.collectAsStateWithLifecycle()
    val onlineChannelId = (cloudArtistId ?: "")
        .ifBlank { cloudDetail?.id ?: "" }
        .ifBlank { cloudUrl?.substringAfter("/channel/", "")?.substringBefore("/") ?: "" }
    val isSubscribed = onlineChannelId.isNotBlank() && onlineChannelId in subscribedArtistIds

    val headerOptions: List<DetailHeaderOption> = buildList {
        if (artistSongs.isNotEmpty()) {
            add(
                DetailHeaderOption(
                    icon = if (searchActive) Icons.Rounded.Close else Icons.Rounded.Search,
                    label = if (searchActive) stringResource(R.string.menu_search_close) else stringResource(R.string.menu_search_in_list),
                ) {
                    if (searchActive) {
                        searchQuery = ""
                        searchActive = false
                    } else {
                        searchActive = true
                    }
                }
            )
        }
        if (isArtistOnline) {
            val addedLabel = if (showYouTubeSubscription) {
                stringResource(R.string.action_subscribed)
            } else {
                stringResource(R.string.cd_remove_from_library)
            }
            val addLabel = if (showYouTubeSubscription) {
                stringResource(R.string.action_subscribe)
            } else {
                stringResource(R.string.library_add_album)
            }
            val addIcon = if (showYouTubeSubscription) {
                Icons.Filled.PersonAdd
            } else {
                Icons.Filled.AddCircleOutline
            }
            add(
                DetailHeaderOption(
                    icon = if (isSubscribed) Icons.Filled.CheckCircle else addIcon,
                    label = if (isSubscribed) addedLabel else addLabel,
                ) {
                    viewModel.toggleArtistSubscription(
                        onlineChannelId,
                        artistName,
                        artistArtUri?.toString() ?: "",
                    )
                }
            )
        } else {
            add(
                DetailHeaderOption(
                    icon = if (isFavorite) Icons.Filled.Delete else Icons.Filled.AddCircleOutline,
                    label = if (isFavorite) stringResource(R.string.library_remove_favorite)
                    else stringResource(R.string.library_add_album),
                ) {
                    if (resolvedLocalArtistId != 0L) viewModel.toggleArtistFavorite(resolvedLocalArtistId)
                }
            )
        }
    }

    LaunchedEffect(onlineChannelId, isYouTubeSignedIn, isOfflineMode) {
        if (!isOfflineMode && isArtistOnline && isYouTubeSignedIn && onlineChannelId.isNotBlank()) {
            viewModel.refreshSubscriptions()
        }
    }

    val unknownArtist = stringResource(R.string.unknown_artist)

    val animatedArtistArtEnabled by viewModel.animatedArtistArt.collectAsStateWithLifecycle()
    val artistLogoEnabled by viewModel.artistLogoEnabled.collectAsStateWithLifecycle()
    val signatureApiEnabled by viewModel.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureApiUrl by viewModel.signatureApiUrl.collectAsStateWithLifecycle()

    var appleArtistArt by remember(artistName, isOfflineMode) {
        mutableStateOf(
            if (!isOfflineMode && animatedArtistArtEnabled && artistName.isNotBlank() && artistName != unknownArtist) {
                AppleArtistArtRepository.cached(artistName)
            } else null
        )
    }
    var appleArtSettled by remember(artistName, isOfflineMode) { mutableStateOf(isOfflineMode) }
    LaunchedEffect(artistName, animatedArtistArtEnabled, isOfflineMode) {
        if (isOfflineMode || !animatedArtistArtEnabled || artistName.isBlank() || artistName == unknownArtist) {
            appleArtistArt = null
            appleArtSettled = true
            return@LaunchedEffect
        }
        appleArtSettled = false
        appleArtistArt = AppleArtistArtRepository.cached(artistName)
        AppleArtistArtRepository.artFor(artistName)?.let { appleArtistArt = it }
        appleArtSettled = true
    }

    LaunchedEffect(artistName, isOfflineMode) {
        if (!isOfflineMode && artistName.isNotBlank() && artistName != unknownArtist) {
            val fallback = artistArtUri?.toString() ?: appleArtistArt?.heroUrl
            viewModel.fetchArtistInfo(artistName, fallback)
        }
    }

    val hasAppleLogo = !isOfflineMode && appleArtistArt?.logoUrl != null
    val signatureUpdates by if (!isOfflineMode && signatureApiEnabled) {
        ArtistSignatureRepository.updates.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(0) }
    }
    var artistSignature by remember(artistName, isOfflineMode) { mutableStateOf<ArtistSignature?>(null) }
    LaunchedEffect(
        artistName, signatureApiEnabled, signatureApiUrl, signatureUpdates,
        appleArtSettled, hasAppleLogo, isOfflineMode,
    ) {
        if (isOfflineMode) {
            artistSignature = null
            return@LaunchedEffect
        }
        val base = ArtistSignatureRepository.effectiveBaseUrl(signatureApiEnabled, signatureApiUrl)
        if (!appleArtSettled || hasAppleLogo || base == null ||
            artistName.isBlank() || artistName == unknownArtist
        ) {
            artistSignature = null
            return@LaunchedEffect
        }
        artistSignature = ArtistSignatureRepository.cached(artistName, base)
            ?: ArtistSignatureRepository.signatureFor(artistName, base)
            ?: artistSignature
    }

    val artistHeaderModel: Any? = if (!isOfflineMode && animatedArtistArtEnabled) {
        appleArtistArt?.heroUrl ?: artistArtUri
    } else {
        artistArtUri
    }
    val artistColorKeyUri: Uri? = remember(artistHeaderModel, artistArtUri) {
        when (val m = artistHeaderModel) {
            is Uri -> m
            is String -> Uri.parse(m)
            else -> artistArtUri
        }
    }
    val artistMotionUrl = appleArtistArt?.videoUrl.takeIf { !isOfflineMode && animatedArtistArtEnabled }

    val artistLogoUrl = appleArtistArt?.logoUrl.takeIf { !isOfflineMode && artistLogoEnabled }
    val artistSignatureModel = artistSignature.takeIf { !isOfflineMode && artistLogoEnabled && artistLogoUrl == null }
    val artistCustomTextUrl = artistLogoUrl ?: artistSignatureModel?.imageUrl

    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val baseBackground = MaterialTheme.colorScheme.background

    val albumColors = rememberAlbumColors(uri = artistColorKeyUri, isDark = isDark)
    val rawColor = albumColors[0]
    val hasColor = rawColor != Color.Transparent

    val targetImmersiveBg = remember(rawColor, isDark, baseBackground) {
        getImmersiveBackgroundColor(rawColor, isDark, baseBackground)
    }
    val immersiveBgState = animateColorAsState(
        targetValue = targetImmersiveBg,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "artistImmersiveBg",
    )

    val artistNameColor = remember(rawColor, isDark) { getDetailNameColor(rawColor, isDark) }
    val accentColor = rememberAdaptedAccentColor(rawColor, isDark)
    val actionColor = if (hasColor) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
    val artistPalette = remember(albumColors, hasColor, isDark, artistNameColor, actionColor) {
        ArtistImmersivePalette(
            rawColor = albumColors[0],
            lightTint = albumColors[1],
            saturatedTint = albumColors[2],
            hasColor = hasColor,
            isDark = isDark,
            titleColor = artistNameColor,
            actionColor = actionColor,
        )
    }

    val playNonVideoSong: (Song, List<Song>) -> Unit = remember(lyricsViewModel, onPlaySong) {
        { s, q ->
            lyricsViewModel.setMusicVideoEnabled(false)
            onPlaySong(s, q)
        }
    }
    val playNonVideoCollection: (List<Song>, Boolean) -> Unit = remember(lyricsViewModel, onPlayCollection) {
        { q, shuf ->
            lyricsViewModel.setMusicVideoEnabled(false)
            onPlayCollection(q, shuf)
        }
    }
    val playVideoSong: (Song, List<Song>) -> Unit = remember(lyricsViewModel, onPlaySong) {
        { s, q ->
            lyricsViewModel.setMusicVideoEnabled(true)
            onPlaySong(s, q)
        }
    }
    val playVideoCollection: (List<Song>, Boolean) -> Unit = remember(lyricsViewModel, onPlayCollection) {
        { q, shuf ->
            lyricsViewModel.setMusicVideoEnabled(true)
            onPlayCollection(q, shuf)
        }
    }

    LaunchedEffect(catalogTitle, cloudDetail) {
        val selected = catalogTitle ?: return@LaunchedEffect
        val category = resolveCatalogCategoryKey(selected)
        catalogCategoryKey = category
        renderedCatalogCategoryKey = category
        renderedCatalogTitle = selected
        buildCatalogSection(selected)?.let(viewModel::openCatalog)
    }

    LaunchedEffect(catalogTitle) {
        if (catalogTitle != null) {
            renderedCatalogTitle = catalogTitle
            if (catalogProgress.value < 0.999f) {
                catalogProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.88f,
                        stiffness = 340f,
                        visibilityThreshold = 0.001f,
                    ),
                )
            }
        } else if (renderedCatalogTitle != null) {
            if (catalogProgress.value > 0.001f) {
                catalogProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 300,
                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f),
                    ),
                )
            }
            isPredictiveBackActive = false
            viewModel.closeCatalog()
            renderedCatalogTitle = null
        }
    }

    val isCatalogTargetOpen = catalogTitle != null
    val isCatalogLayerVisible by remember {
        derivedStateOf { catalogTitle != null || (renderedCatalogTitle != null && catalogProgress.value > 0.001f) }
    }
    val isCatalogCoveringArtist by remember {
        derivedStateOf { catalogProgress.value >= 0.98f }
    }

    val listState = rememberLazyListState()
    val isHostActive = LocalDetailHeaderHostActive.current
    val isHeroVisible by remember(listState, isHostActive) {
        derivedStateOf { isHostActive && listState.firstVisibleItemIndex == 0 }
    }

    var headerHeightPx by remember { mutableIntStateOf(0) }
    val fallbackHeaderHeightPx = remember(configuration, density) {
        with(density) { (configuration.screenWidthDp.dp / 0.84f).roundToPx() }
    }
    val effectiveHeaderHeightPx = if (headerHeightPx > 0) headerHeightPx else fallbackHeaderHeightPx
    val statusBarHeightPx = WindowInsets.statusBars.getTop(density).toFloat()
    val topBarHeightPx = statusBarHeightPx + with(density) { 56.dp.toPx() }

    val scrollProgressLambda = remember(listState, headerHeightPx, topBarHeightPx) {
        {
            if (headerHeightPx == 0) 0f
            else {
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "artist_header" }
                if (item == null) 1f
                else {
                    val scrolled = -item.offset.toFloat()
                    (scrolled / (headerHeightPx - topBarHeightPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
            }
        }
    }

    var overscrollPx by remember { mutableFloatStateOf(0f) }
    val maxOverscrollPx = remember(density) { with(density) { 140.dp.toPx() } }

    val elasticScroll = remember(maxOverscrollPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (overscrollPx <= 0f || available.y >= 0f) return Offset.Zero
                val consumed = available.y.coerceAtLeast(-overscrollPx)
                overscrollPx = (overscrollPx + consumed).coerceAtLeast(0f)
                return Offset(0f, consumed)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                overscrollPx = (overscrollPx + available.y * 0.4f).coerceIn(0f, maxOverscrollPx)
                return Offset(0f, available.y)
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                animate(
                    overscrollPx,
                    0f,
                    animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow),
                ) { v, _ -> overscrollPx = v }
                return Velocity.Zero
            }
        }
    }

    val isFollowing = if (isArtistOnline) isSubscribed else isFavorite
    val backStackCoordinator = LocalBackStackCoordinator.current

    PredictiveBackHandler(enabled = isCatalogTargetOpen && !backStackCoordinator.isOverlayActive) { progress ->
        isPredictiveBackActive = true
        try {
            progress.collect { event ->
                predictiveBackEdge = event.swipeEdge
                val eased = 1f - (event.progress * 0.65f)
                catalogProgress.snapTo(eased.coerceIn(0.25f, 1f))
            }
            catalogTitle = null
        } catch (cancelled: CancellationException) {
            isPredictiveBackActive = false
            catalogScope.launch {
                catalogProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.82f,
                        stiffness = 400f,
                        visibilityThreshold = 0.001f,
                    ),
                )
            }
            throw cancelled
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(immersiveBgState.value) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = catalogProgress.value.coerceIn(0f, 1f)
                    if (p > 0.001f) {
                        val s = 1f - 0.055f * p
                        scaleX = s
                        scaleY = s
                        translationX = -size.width * 0.06f * p
                        alpha = 1f - 0.55f * p
                    }
                }
                .nestedScroll(elasticScroll)
                .graphicsLayer { translationY = overscrollPx },
        ) {
            ArtistOpenHeroBackground(
                heroModel = artistHeaderModel,
                motionUrl = artistMotionUrl,
                isHeroVisible = isHeroVisible && !isCatalogCoveringArtist,
                backgroundColorProvider = { immersiveBgState.value },
                scrollProgress = scrollProgressLambda,
                headerHeightPx = effectiveHeaderHeightPx,
            )

        if (isCloudLoading && artistSongs.isEmpty() && artistAlbums.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = with(density) { effectiveHeaderHeightPx.toDp() }),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = actionColor)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = navStackHeight + 24.dp),
        ) {
            // ── 1. Hero Header (Open typography directly on the blurred melt) ──
            item(key = "artist_header", contentType = "header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { headerHeightPx = it.height },
                ) {
                    Spacer(
                        modifier = Modifier
                            .aspectRatio(0.84f)
                            .fillMaxWidth(),
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 22.dp)
                            .graphicsLayer {
                                alpha = (1f - scrollProgressLambda() * 2.5f).coerceIn(0f, 1f)
                            },
                    ) {
                        if (artistCustomTextUrl != null) {
                            ArtistCustomText(
                                url = artistCustomTextUrl,
                                aspect = (
                                    if (artistLogoUrl != null) appleArtistArt?.logoAspect
                                    else artistSignatureModel?.aspect
                                )?.coerceIn(0.4f, 6f) ?: 2.5f,
                                vectorSignature = artistLogoUrl == null &&
                                    artistSignatureModel?.format == "svg",
                                scannedSignature = artistLogoUrl == null &&
                                    artistSignatureModel != null &&
                                    artistSignatureModel.format != "svg",
                                fallbackText = artistName,
                                textColor = artistNameColor,
                                maxHeight = 72.dp,
                                modifier = Modifier.widthIn(max = 300.dp),
                            )
                        } else if (artistName.isNotBlank()) {
                            Text(
                                text = artistName,
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontSize = 34.sp,
                                    lineHeight = 38.sp,
                                    letterSpacing = (-0.8).sp,
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                color = artistNameColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        val subs = cloudDetail?.subscriberCount?.takeIf { it.isNotBlank() }
                        val localStats = buildList {
                            if (artistSongs.isNotEmpty()) {
                                val songRes = if (artistSongs.size == 1) R.string.song_count_singular else R.string.songs_count
                                add(stringResource(songRes, artistSongs.size))
                            }
                            if (artistAlbums.isNotEmpty()) {
                                val albRes = if (artistAlbums.size == 1) R.string.artist_albums_count_singular else R.string.artist_albums_count_plural
                                add(stringResource(albRes, artistAlbums.size))
                            }
                        }.joinToString(" · ")

                        val subtitleText = subs ?: localStats
                        if (subtitleText.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = artistNameColor.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // ── 2. Clean Action Row (Follow Circle + Play/Search Morph Pill + Shuffle Circle) ──
            item(key = "artist_actions", contentType = "actions") {
                DetailActionsRow(
                    actionColor = actionColor,
                    isSearchActive = searchActive,
                    searchQuery = searchQuery,
                    searchPlaceholder = stringResource(R.string.detail_search_hint),
                    onSearchQueryChange = { searchQuery = it },
                    onExitSearch = {
                        searchQuery = ""
                        searchActive = false
                    },
                    onPlay = { if (artistSongs.isNotEmpty()) playNonVideoCollection(artistSongs, false) },
                    onShuffle = { if (artistSongs.isNotEmpty()) playNonVideoCollection(artistSongs, true) },
                    leading = {
                        val followIcon = when {
                            isFollowing -> Icons.Filled.CheckCircle
                            showYouTubeSubscription -> Icons.Filled.PersonAdd
                            else -> Icons.Filled.AddCircleOutline
                        }
                        IconButton(
                            onClick = {
                                if (isArtistOnline) {
                                    viewModel.toggleArtistSubscription(
                                        onlineChannelId,
                                        artistName,
                                        artistArtUri?.toString() ?: "",
                                    )
                                } else if (resolvedLocalArtistId != 0L) {
                                    viewModel.toggleArtistFavorite(resolvedLocalArtistId)
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(actionColor.copy(alpha = 0.16f)),
                        ) {
                            Icon(
                                imageVector = followIcon,
                                contentDescription = null,
                                tint = if (isFollowing) MaterialTheme.colorScheme.primary else actionColor,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                )
            }

            // ── 3. Open Latest Release Feature (No card wrapper!) ──
            if (!searchActive && latestAlbum != null) {
                item(key = "latest_release", contentType = "latest_release") {
                    val originalRelease = remember(cloudDetail, latestAlbum) {
                        cloudDetail?.albums?.find { it.id.hashCode().toLong() == latestAlbum.id }
                            ?: cloudDetail?.singles?.find { it.id.hashCode().toLong() == latestAlbum.id }
                    }
                    val latestArtModel: Any? = remember(latestAlbum, isCloud) {
                        latestAlbum.artworkUri ?: if (!isCloud && latestAlbum.id != 0L) viewModel.getAlbumArtUri(latestAlbum.id) else null
                    }
                    ArtistOpenLatestReleaseRow(
                        album = latestAlbum,
                        cloudId = originalRelease?.id,
                        artModel = latestArtModel,
                        accentColor = actionColor,
                        onClick = {
                            if (!isOfflineMode && originalRelease != null) {
                                onCloudAlbumClick(originalRelease.id, originalRelease.title, originalRelease.artist, originalRelease.thumbnailUrl)
                            } else if (!isOfflineMode && isCloud) {
                                onCloudAlbumClick("", latestAlbum.name, latestAlbum.artist, latestAlbum.artworkUri?.toString() ?: "")
                            } else if (latestAlbum.id != 0L) {
                                onAlbumClick(latestAlbum.id)
                            }
                        },
                    )
                }
            }

            // ── 4. Top Songs (Open rows directly on the canvas — NO colored card!) ──
            if (visibleSongs.isNotEmpty()) {
                if (!searchActive) {
                    item(key = "songs_title", contentType = "section_title") {
                        ArtistOpenSectionHeader(
                            title = songsLabel,
                            actionColor = actionColor,
                            onSeeAll = if (artistSongs.size > SONGS_PREVIEW_COUNT || (!isOfflineMode && isCloud)) {
                                { openCatalog(songsLabel) }
                            } else null,
                        )
                    }
                }

                itemsIndexed(
                    items = visibleSongs,
                    key = { idx, song -> "artist_song_${song.id}_$idx" },
                    contentType = { _, _ -> "artist_song" },
                ) { index, song ->
                    val cancion = remember(song.title, song.artist, song.artworkUri) {
                        Cancion(
                            caratulaUri = song.artworkUri,
                            titulo = song.title,
                            artista = song.artist,
                        )
                    }
                    ItemCancionAlbum(
                        cancion = cancion,
                        trackNumber = index + 1,
                        onClick = { playNonVideoSong(song, artistSongs) },
                        menuContent = {
                            SongOverflowMenuButton(
                                song = song,
                                source = SongMenuSource.Library,
                                userPlaylists = userPlaylists,
                                playlistIdsContainingSong = playlistMembershipBySong[song.id].orEmpty(),
                                isFavorite = song.id in favoriteSongIds,
                                onPlayNext = { playbackViewModel.playNext(song) },
                                onAddToQueue = { playbackViewModel.addToQueue(song) },
                                onOpenAlbum = { aId ->
                                    if (isOfflineMode) {
                                        if (aId != 0L) onAlbumClick(aId)
                                    } else {
                                        val original = cloudDetail?.albums?.find { it.id.hashCode().toLong() == aId }
                                        if (original != null) {
                                            onCloudAlbumClick(original.id, original.title, original.artist, original.thumbnailUrl)
                                        } else if (isCloud) {
                                            onCloudAlbumClick("", song.album, song.artist, song.thumbnailUrl ?: "")
                                        } else if (aId != 0L) {
                                            onAlbumClick(aId)
                                        } else if (song.album.isNotBlank()) {
                                            onCloudAlbumClick("", song.album, song.artist, song.thumbnailUrl ?: "")
                                        }
                                    }
                                },
                                onOpenArtist = { aId ->
                                    if (isOfflineMode) {
                                        if (aId != 0L) onArtistClick(aId)
                                    } else if (isCloud) {
                                        onCloudArtistClick(cloudArtistId ?: "", cloudName ?: "", cloudThumbnailUrl ?: "", cloudUrl ?: "")
                                    } else if (aId != 0L) {
                                        onArtistClick(aId)
                                    } else {
                                        onCloudArtistClick("", song.artist, "", "")
                                    }
                                },
                                onAddToPlaylist = { playlistId -> viewModel.addSongToPlaylist(playlistId, song.id) },
                                onToggleFavorite = { viewModel.toggleSongFavorite(song.id) },
                                onDeleteSong = { viewModel.hideSong(song.id) },
                                onViewQueue = onViewQueue,
                            )
                        },
                    )
                }
            }

            // ── 5. Albums Shelf (Open ItemAlbum cards) ──
            if (!searchActive && artistAlbums.isNotEmpty()) {
                item(key = "albums_title", contentType = "section_title") {
                    ArtistOpenSectionHeader(
                        title = albumsLabel,
                        actionColor = actionColor,
                        onSeeAll = { openCatalog(albumsLabel) },
                    )
                }
                item(key = "albums_row", contentType = "albums_row") {
                    WithContainerSection("artist_albums_$artistId") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = topAlbums,
                                key = { it.id },
                                contentType = { "artist_album" },
                            ) { album ->
                                val artUri = album.artworkUri ?: viewModel.getAlbumArtUri(album.id)
                                Box(Modifier.width(160.dp)) {
                                    ItemAlbum(
                                        album = album,
                                        caratulaUri = artUri,
                                        onClick = {
                                            val original = if (!isOfflineMode) {
                                                cloudDetail?.albums?.find { it.id.hashCode().toLong() == album.id }
                                            } else null
                                            if (original != null) {
                                                onCloudAlbumClick(original.id, original.title, original.artist, original.thumbnailUrl)
                                            } else if (!isOfflineMode && isCloud) {
                                                onCloudAlbumClick("", album.name, album.artist, album.artworkUri?.toString() ?: "")
                                            } else if (album.id != 0L) {
                                                onAlbumClick(album.id)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── 6. Singles & EPs Shelf ──
            if (!searchActive && artistSingles.isNotEmpty()) {
                item(key = "singles_title", contentType = "section_title") {
                    ArtistOpenSectionHeader(
                        title = singlesLabel,
                        actionColor = actionColor,
                        onSeeAll = { openCatalog(singlesLabel) },
                    )
                }
                item(key = "singles_row", contentType = "singles_row") {
                    WithContainerSection("artist_singles_$artistId") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = topSingles,
                                key = { it.id },
                                contentType = { "artist_single" },
                            ) { single ->
                                Box(Modifier.width(160.dp)) {
                                    ItemAlbum(
                                        album = single,
                                        caratulaUri = single.artworkUri ?: Uri.EMPTY,
                                        onClick = {
                                            val original = cloudDetail?.singles?.find { it.id.hashCode().toLong() == single.id }
                                            if (original != null) {
                                                onCloudAlbumClick(original.id, original.title, original.artist, original.thumbnailUrl)
                                            } else {
                                                onCloudAlbumClick("", single.name, single.artist, single.artworkUri?.toString() ?: "")
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── 7. Open Widescreen 16:9 Videos Shelf ──
            if (!searchActive && artistVideos.isNotEmpty()) {
                item(key = "videos_title", contentType = "section_title") {
                    ArtistOpenSectionHeader(
                        title = videosLabel,
                        actionColor = actionColor,
                        onSeeAll = { openCatalog(videosLabel) },
                    )
                }
                item(key = "videos_row", contentType = "videos_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(
                            items = topVideos,
                            key = { "video_${it.id}_${it.title.hashCode()}" },
                            contentType = { "video_card" },
                        ) { video ->
                            ArtistOpenVideoItem(
                                video = video,
                                onClick = { playVideoSong(video, artistVideos) },
                                menuContent = {
                                    SongOverflowMenuButton(
                                        song = video,
                                        source = SongMenuSource.Library,
                                        userPlaylists = userPlaylists,
                                        playlistIdsContainingSong = playlistMembershipBySong[video.id] ?: emptySet(),
                                        isFavorite = video.id in favoriteSongIds,
                                        onPlayNext = { playbackViewModel.playNext(video) },
                                        onAddToQueue = { playbackViewModel.addToQueue(video) },
                                        onOpenAlbum = {
                                            if (video.albumId != 0L) onAlbumClick(video.albumId)
                                            else onCloudAlbumClick("", video.album, video.artist, video.thumbnailUrl.orEmpty())
                                        },
                                        onOpenArtist = {
                                            onCloudArtistClick(cloudArtistId.orEmpty(), artistName, cloudThumbnailUrl.orEmpty(), cloudUrl.orEmpty())
                                        },
                                        onAddToPlaylist = { playlistId -> viewModel.addSongToPlaylist(playlistId, video.id) },
                                        onToggleFavorite = { viewModel.toggleSongFavorite(video.id) },
                                        onDeleteSong = { viewModel.hideSong(video.id) },
                                        onViewQueue = onViewQueue,
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // ── 8. Extra Cloud Sections (Open rows & shelves) ──
            if (!searchActive) {
                extraCloudSections.forEach { section ->
                    val secIdx = section.index
                    val sectionSongs = section.songs
                    val sectionCards = section.cards

                    item(key = "cloud_sec_${secIdx}_title", contentType = "section_title") {
                        ArtistOpenSectionHeader(
                            title = section.title,
                            actionColor = actionColor,
                            onSeeAll = { openCatalog(section.title) },
                        )
                    }

                    if (sectionSongs.isNotEmpty()) {
                        itemsIndexed(
                            items = sectionSongs,
                            key = { idx, s -> "cloud_sec_${secIdx}_song_${s.id}_$idx" },
                            contentType = { _, _ -> "artist_song" },
                        ) { index, song ->
                            val cancion = remember(song.title, song.artist, song.thumbnailUrl) {
                                Cancion(
                                    caratulaUri = if (!song.thumbnailUrl.isNullOrBlank()) Uri.parse(song.thumbnailUrl) else Uri.EMPTY,
                                    titulo = song.title,
                                    artista = song.artist,
                                )
                            }
                            ItemCancionAlbum(
                                cancion = cancion,
                                trackNumber = index + 1,
                                onClick = { playNonVideoSong(song, sectionSongs) },
                                menuContent = {
                                    SongOverflowMenuButton(
                                        song = song,
                                        source = SongMenuSource.Library,
                                        userPlaylists = userPlaylists,
                                        playlistIdsContainingSong = playlistMembershipBySong[song.id].orEmpty(),
                                        isFavorite = song.id in favoriteSongIds,
                                        onPlayNext = { playbackViewModel.playNext(song) },
                                        onAddToQueue = { playbackViewModel.addToQueue(song) },
                                        onOpenAlbum = {
                                            if (song.albumId != 0L) onAlbumClick(song.albumId)
                                            else onCloudAlbumClick("", song.album, song.artist, song.thumbnailUrl.orEmpty())
                                        },
                                        onOpenArtist = {
                                            onCloudArtistClick("", song.artist, "", "")
                                        },
                                        onAddToPlaylist = { playlistId -> viewModel.addSongToPlaylist(playlistId, song.id) },
                                        onToggleFavorite = { viewModel.toggleSongFavorite(song.id) },
                                        onDeleteSong = { viewModel.hideSong(song.id) },
                                        onViewQueue = onViewQueue,
                                    )
                                },
                            )
                        }
                    }

                    if (sectionCards.isNotEmpty()) {
                        item(key = "cloud_sec_${secIdx}_row", contentType = "section_row") {
                            WithContainerSection("artist_cloud_${cloudArtistId ?: artistId}_$secIdx") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(
                                        items = sectionCards,
                                        key = { it.raw.id },
                                        contentType = { if (section.isArtistShelf) "related_artist" else "cloud_section_album" },
                                    ) { card ->
                                        val cloudItem = card.raw
                                        val onCardClick = {
                                            when (cloudItem.type) {
                                                ResultType.ALBUM -> onCloudAlbumClick(cloudItem.id, cloudItem.title, cloudItem.subtitle, cloudItem.thumbnailUrl)
                                                ResultType.PLAYLIST -> openPlaylist(cloudItem)
                                                ResultType.ARTIST -> onCloudArtistClick(cloudItem.id, cloudItem.title, cloudItem.thumbnailUrl, cloudItem.videoUrl)
                                                else -> {
                                                    val songObj = Song(
                                                        id = cloudItem.id.hashCode().toLong(),
                                                        title = cloudItem.title,
                                                        artist = cloudItem.subtitle,
                                                        artistId = 0L,
                                                        album = section.title,
                                                        albumId = 0L,
                                                        dateAdded = 0L,
                                                        duration = 0L,
                                                        path = cloudItem.videoUrl,
                                                        thumbnailUrl = cloudItem.thumbnailUrl,
                                                    )
                                                    playNonVideoSong(songObj, listOf(songObj))
                                                }
                                            }
                                        }
                                        if (section.isArtistShelf || cloudItem.type == ResultType.ARTIST) {
                                            ArtistOpenRelatedCircle(
                                                item = cloudItem,
                                                artUri = card.artUri,
                                                onClick = onCardClick,
                                            )
                                        } else {
                                            Box(Modifier.width(160.dp)) {
                                                ItemAlbum(
                                                    album = card.album,
                                                    caratulaUri = card.artUri,
                                                    actionItem = cloudItem,
                                                    onClick = onCardClick,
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

            // ── 9. Open Biography / About Section (No card wrapper!) ──
            val info = artistInfo
            if (!searchActive && info != null && info.name.isNotBlank() && info.description.isNotBlank() && !info.isLoading) {
                item(key = "artist_bio", contentType = "bio") {
                    ArtistOpenBioSection(
                        info = info,
                        actionColor = actionColor,
                    )
                }
            }
        }

        RegisterDetailHeader(
            title = artistName,
            scrollProgress = scrollProgressLambda,
            onBack = onBack,
            options = headerOptions,
        )
        }

        if (isCatalogLayerVisible) {
            val activeCatalogTitle = catalogTitle ?: renderedCatalogTitle
            if (activeCatalogTitle != null) {
                val activeCategoryKey = renderedCatalogCategoryKey.ifBlank { resolveCatalogCategoryKey(activeCatalogTitle) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val p = catalogProgress.value.coerceIn(0f, 1f)
                            val inv = 1f - p
                            val slideDir = if (isPredictiveBackActive && predictiveBackEdge == 1) -1f else 1f
                            val shiftFraction = if (isPredictiveBackActive) 0.14f else 0.18f
                            translationX = slideDir * size.width * shiftFraction * inv
                            val s = if (isPredictiveBackActive) 1f - 0.08f * inv else 0.96f + 0.04f * p
                            scaleX = s
                            scaleY = s
                            transformOrigin = when {
                                !isPredictiveBackActive -> TransformOrigin.Center
                                predictiveBackEdge == 1 -> TransformOrigin(0.15f, 0.5f)
                                else -> TransformOrigin(0.85f, 0.5f)
                            }
                            alpha = (p / 0.42f).coerceIn(0f, 1f)
                            if (p < 0.995f) {
                                shape = RoundedCornerShape(lerp(28.dp, 0.dp, p))
                                clip = true
                                shadowElevation = (16.dp.toPx() * p * inv * 4f).coerceAtLeast(0f)
                            } else {
                                clip = false
                                shadowElevation = 0f
                            }
                        },
                ) {
                    ArtistCatalogScreen(
                        artistName = artistName,
                        title = activeCatalogTitle,
                        categoryKey = activeCategoryKey,
                        artwork = artistHeaderModel ?: artistArtUri,
                        avatarArtwork = artistArtUri ?: artistHeaderModel,
                        palette = artistPalette,
                        backgroundColorProvider = { immersiveBgState.value },
                        state = catalogState,
                        registerHeader = isCatalogTargetOpen,
                        onBack = requestCloseCatalog,
                        onLoadNext = viewModel::loadCatalogPage,
                        onPlayAll = { activeQueue, shuffle ->
                            val isLocalQueue = activeQueue.any { it.id.startsWith("local_song:") }
                            if (isLocalQueue) {
                                val songsById = artistSongs.associateBy { it.id }
                                val songs = activeQueue.mapNotNull { item ->
                                    item.id.substringAfter("local_song:", "").toLongOrNull()?.let(songsById::get)
                                }.ifEmpty { artistSongs }
                                if (songs.isNotEmpty()) playNonVideoCollection(songs, shuffle)
                            } else {
                                val playableItems = activeQueue.filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
                                val knownById = (artistSongs + artistVideos).associateBy { it.id }
                                val songs = playableItems.map { item ->
                                    knownById[item.id.hashCode().toLong()] ?: item.toActionSong()
                                }
                                if (songs.isNotEmpty()) {
                                    if (activeCategoryKey == "videos") playVideoCollection(songs, shuffle)
                                    else playNonVideoCollection(songs, shuffle)
                                }
                            }
                        },
                        onItemClick = { item, activeQueue ->
                            when {
                                item.id.startsWith("local_album:") -> item.id.substringAfter(':').toLongOrNull()?.let(onAlbumClick)
                                item.id.startsWith("local_song:") -> {
                                    val songsById = artistSongs.associateBy { it.id }
                                    val queue = activeQueue.mapNotNull { entry ->
                                        entry.id.substringAfter("local_song:", "").toLongOrNull()?.let(songsById::get)
                                    }.ifEmpty { artistSongs }
                                    val target = item.id.substringAfter(':').toLongOrNull()?.let(songsById::get)
                                    if (target != null) playNonVideoSong(target, queue)
                                }
                                isOfflineMode -> Unit
                                item.type == ResultType.ARTIST -> onCloudArtistClick(item.id, item.title, item.thumbnailUrl, item.videoUrl)
                                item.type == ResultType.ALBUM -> onCloudAlbumClick(item.id, item.title, item.subtitle, item.thumbnailUrl)
                                item.type == ResultType.PLAYLIST -> openPlaylist(item)
                                else -> {
                                    val knownById = (artistSongs + artistVideos).associateBy { it.id }
                                    val song = knownById[item.id.hashCode().toLong()] ?: item.toActionSong()
                                    val queue = activeQueue
                                        .filter { it.type == ResultType.SONG || it.type == ResultType.VIDEO }
                                        .map { entry -> knownById[entry.id.hashCode().toLong()] ?: entry.toActionSong() }
                                    if (item.type == ResultType.VIDEO) playVideoSong(song, queue)
                                    else playNonVideoSong(song, queue)
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistOpenHeroBackground(
    heroModel: Any?,
    motionUrl: String?,
    isHeroVisible: Boolean,
    backgroundColorProvider: () -> Color,
    scrollProgress: () -> Float,
    headerHeightPx: Int,
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val fallbackHeightPx = remember(configuration, density) {
        with(density) { (configuration.screenWidthDp.dp / 0.84f).roundToPx() }
    }
    val effectiveHeaderHeightPx = if (headerHeightPx > 0) headerHeightPx else fallbackHeightPx
    val handedCover = LocalActiveContainerCover.current
    val isMorphActive = isContainerTransitionActive()
    val displayHero = if (isMorphActive && handedCover != null) handedCover else (heroModel ?: handedCover)

    val showSeparateHandedLayer = isMorphActive &&
        handedCover != null &&
        handedCover.toString() != displayHero?.toString()

    val sharpHandedRequest = if (showSeparateHandedLayer) {
        rememberStableCoverRequest(model = handedCover, targetSizePx = 1000)
    } else null
    val sharpHeroRequest = rememberStableCoverRequest(model = displayHero, targetSizePx = 1000)

    val blurHandedRequest = if (showSeparateHandedLayer) {
        rememberStableCoverRequest(model = handedCover, targetSizePx = 256)
    } else null
    val blurHeroRequest = rememberStableCoverRequest(model = displayHero, targetSizePx = 256)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { effectiveHeaderHeightPx.toDp() })
            .clipToBounds()
            .graphicsLayer {
                alpha = (1f - scrollProgress() * 1.4f).coerceIn(0f, 1f)
            },
    ) {
        // 1. Sharp upper hero layer
        ArtistHeroCoverLayer(
            showSeparateHandedLayer = showSeparateHandedLayer,
            handedCover = handedCover,
            handedRequest = sharpHandedRequest,
            displayHero = displayHero,
            heroRequest = sharpHeroRequest,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdge(SharpHeroFadeMask),
        )

        // 2. Live 32.dp blurred lower melt layer
        ArtistHeroCoverLayer(
            showSeparateHandedLayer = showSeparateHandedLayer,
            handedCover = handedCover,
            handedRequest = blurHandedRequest,
            displayHero = displayHero,
            heroRequest = blurHeroRequest,
            modifier = Modifier
                .fillMaxSize()
                .blur(radius = 32.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                .fadingEdge(BlurredHeroFadeMask),
        )

        // 3. Optional Apple Music-style Motion Canvas
        if (!motionUrl.isNullOrBlank() && !isMorphActive) {
            CanvasArtworkPlayer(
                artwork = remember(motionUrl) { CanvasArtwork(url = motionUrl) },
                isPlaying = isHeroVisible,
                modifier = Modifier
                    .fillMaxSize()
                    .fadingEdge(SharpHeroFadeMask),
            )
        }

        // 4. Seamless top scrim + bottom melt into immersive background
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val h = size.height
                    val w = size.width
                    val topScrimHeight = 110.dp.toPx().coerceAtMost(h * 0.35f)
                    val topScrim = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = topScrimHeight,
                    )
                    var cachedBgColor = Color.Unspecified
                    var cachedBottomFade: Brush? = null

                    onDrawBehind {
                        val bg = backgroundColorProvider()
                        val bottomFade = if (cachedBottomFade != null && cachedBgColor == bg) {
                            cachedBottomFade!!
                        } else {
                            cachedBgColor = bg
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.46f to Color.Transparent,
                                0.66f to bg.copy(alpha = 0.32f),
                                0.82f to bg.copy(alpha = 0.74f),
                                0.94f to bg.copy(alpha = 0.95f),
                                1.00f to bg,
                                startY = 0f,
                                endY = h,
                            ).also { cachedBottomFade = it }
                        }

                        drawRect(brush = topScrim, size = Size(w, topScrimHeight))
                        drawRect(brush = bottomFade, size = Size(w, h))
                    }
                },
        )
    }
}

@Composable
private fun ArtistHeroCoverLayer(
    showSeparateHandedLayer: Boolean,
    handedCover: Any?,
    handedRequest: ImageRequest?,
    displayHero: Any?,
    heroRequest: ImageRequest?,
    modifier: Modifier = Modifier,
) {
    if (!showSeparateHandedLayer) {
        if ((displayHero != null || handedCover == null) && heroRequest != null) {
            val fallbackPainter = if (handedCover != null) null else painterResource(R.drawable.carga)
            AsyncImage(
                model = heroRequest,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier,
            )
        } else {
            Box(modifier = modifier)
        }
        return
    }

    Box(modifier = modifier) {
        if (handedRequest != null) {
            AsyncImage(
                model = handedRequest,
                placeholder = null,
                error = null,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (heroRequest != null) {
            AsyncImage(
                model = heroRequest,
                placeholder = null,
                error = null,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ArtistCustomText(
    url: String,
    aspect: Float,
    vectorSignature: Boolean,
    scannedSignature: Boolean,
    fallbackText: String,
    textColor: Color,
    maxHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var logoShown by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }

    val request = remember(url, vectorSignature, scannedSignature) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(true)
            .apply {
                if (vectorSignature) {
                    size(SVG_DECODE_WIDTH, (SVG_DECODE_WIDTH / aspect).roundToInt())
                    decoderFactory(SvgDecoder.Factory())
                }
                if (scannedSignature) transformations(SignatureInkTransformation)
            }
            .build()
    }

    val logoAlpha by animateFloatAsState(
        targetValue = if (logoShown) 1f else 0f,
        animationSpec = tween(320),
        label = "artistLogoAlpha",
    )
    val textAlpha by animateFloatAsState(
        targetValue = if (logoShown) 0f else 1f,
        animationSpec = tween(200),
        label = "artistNameAlpha",
    )

    Box(modifier = modifier, contentAlignment = Alignment.BottomStart) {
        Text(
            text = fallbackText,
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 34.sp,
                lineHeight = 38.sp,
                letterSpacing = (-0.8).sp,
            ),
            fontWeight = FontWeight.ExtraBold,
            color = textColor,
            textAlign = TextAlign.Start,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = textAlpha },
        )
        if (!failed) {
            AsyncImage(
                model = request,
                contentDescription = fallbackText,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                colorFilter = if (vectorSignature) ColorFilter.tint(textColor) else null,
                onState = { state ->
                    when (state) {
                        is AsyncImagePainter.State.Success -> logoShown = true
                        is AsyncImagePainter.State.Error -> failed = true
                        else -> Unit
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .graphicsLayer { alpha = logoAlpha },
            )
        }
    }
}

@Composable
private fun ArtistOpenSectionHeader(
    title: String,
    actionColor: Color,
    onSeeAll: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 24.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onSeeAll != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.media_see_all),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = actionColor,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = actionColor,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ArtistOpenLatestReleaseRow(
    album: Album,
    cloudId: String?,
    artModel: Any?,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = null,
        defaultEntityKey = "album-latest-${cloudId ?: album.id}-${album.name.hashCode()}",
    )
    val imageRequest = rememberStableCoverRequest(
        model = artModel,
        containerKey = resolvedKey,
        targetSizePx = 300,
    )
    val hasCache = hasCachedCover(artModel, resolvedKey)
    val fallbackPainter = painterResource(R.drawable.carga)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                markContainerTransformTap(resolvedKey, artModel)
                onClick()
            }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AsyncImage(
            model = imageRequest,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentDescription = album.name,
            contentScale = ContentScale.Crop,
            onSuccess = { recordContainerCacheKey(resolvedKey, it.result.memoryCacheKey) },
            modifier = Modifier
                .size(86.dp)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = 22.dp,
                    coverModel = artModel,
                )
                .clip(SpotlightCoverShape),
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.artist_latest_release).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
                color = accentColor,
            )
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = when {
                album.songCount > 0 -> stringResource(
                    if (album.songCount == 1) R.string.song_count_singular else R.string.songs_count,
                    album.songCount,
                )
                album.artist.isNotBlank() -> album.artist
                else -> ""
            }
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun ArtistOpenRelatedCircle(
    item: CloudHomeItem,
    artUri: Uri,
    onClick: () -> Unit,
) {
    val resolvedKey = rememberScopedContainerKey(
        explicitKey = null,
        defaultEntityKey = "artist-${item.id}-${item.title.hashCode()}",
    )
    val imageRequest = rememberStableCoverRequest(
        model = artUri,
        containerKey = resolvedKey,
        targetSizePx = 300,
    )
    val fallbackPainter = painterResource(R.drawable.carga)

    Column(
        modifier = Modifier
            .width(124.dp)
            .mediaItemClickable(
                item,
                onClick = {
                    markContainerTransformTap(resolvedKey, artUri)
                    onClick()
                },
            )
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            placeholder = fallbackPainter,
            error = fallbackPainter,
            onSuccess = { recordContainerCacheKey(resolvedKey, it.result.memoryCacheKey) },
            modifier = Modifier
                .size(112.dp)
                .containerTransformSource(
                    key = resolvedKey,
                    cornerRadius = 56.dp,
                    coverModel = artUri,
                )
                .clip(CircleShape),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArtistOpenVideoItem(
    video: Song,
    onClick: () -> Unit,
    menuContent: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val thumbUrl = video.thumbnailUrl?.takeIf { it.isNotBlank() }?.toHighResArtworkUrl()
    val request = remember(context, thumbUrl) {
        ImageRequest.Builder(context)
            .data(thumbUrl)
            .size(560, 315)
            .crossfade(true)
            .allowHardware(true)
            .build()
    }
    val durationLabel = remember(video.duration) { formatTrackDuration(video.duration) }
    val fallbackPainter = painterResource(R.drawable.carga)

    Column(
        modifier = Modifier
            .width(240.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(VideoThumbShape),
        ) {
            AsyncImage(
                model = request,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(R.string.library_btn_play),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (durationLabel.isNotBlank()) {
                Text(
                    text = durationLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (video.artist.isNotBlank()) {
                    Text(
                        text = video.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            menuContent()
        }
    }
}

@Composable
private fun ArtistOpenBioSection(
    info: ArtistUiState,
    actionColor: Color,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 28.dp, bottom = 12.dp)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                )
            ),
    ) {
        Text(
            text = stringResource(R.string.artist_about_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = info.description,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
        )
        if (info.description.length > 180) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(
                    if (expanded) R.string.button_see_less else R.string.button_see_more_bio
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = actionColor,
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { expanded = !expanded },
                ),
            )
        }
    }
}

internal fun String.toHighResArtworkUrl(): String {
    if (isBlank()) return this
    val clean = substringBefore("?")
    return when {
        clean.contains("googleusercontent.com") || clean.contains("yt3.ggpht.com") -> {
            val base = if (clean.contains("=")) clean.substringBefore("=") else clean
            "$base=w1080-h1080-l90-rj"
        }
        clean.contains("i.ytimg.com") -> {
            val videoId = clean.substringAfter("/vi/").substringAfter("/vi_webp/").substringBefore("/")
            if (videoId.isNotBlank() && videoId.length in 8..15 && !videoId.contains(".")) {
                "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"
            } else {
                this
            }
        }
        else -> this
    }
}
