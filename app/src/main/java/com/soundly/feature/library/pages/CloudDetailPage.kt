package com.soundly.feature.library.pages

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.feature.home.ProvideSharedShimmerClock
import com.soundly.feature.home.ShimmerAlbumCarouselSection
import com.soundly.feature.home.ShimmerArtistCardsSection
import com.soundly.feature.home.ShimmerPlaylistGridSection
import com.soundly.feature.home.ShimmerSongColumnsSection
import com.soundly.feature.home.ShimmerWideItemRowSection
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenuButton
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.cloudDetailSectionItems
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import kotlinx.coroutines.delay

enum class ExploreDetailKind(
    @StringRes val subtitleRes: Int,
    val accentColor: Color,
    val icon: ImageVector
) {
    GENERIC(
        subtitleRes = R.string.explore_generic_subtitle,
        accentColor = Color(0xFF6B7280),
        icon = Icons.Rounded.LibraryMusic
    ),
    NEW_RELEASES(
        subtitleRes = R.string.explore_new_releases_subtitle,
        accentColor = Color(0xFF1DB954),
        icon = Icons.Rounded.NewReleases
    ),
    RANKINGS(
        subtitleRes = R.string.explore_rankings_subtitle,
        accentColor = Color(0xFFFF6D00),
        icon = Icons.Rounded.TrendingUp
    ),
    MOODS_GENRES(
        subtitleRes = R.string.explore_moods_genres_subtitle,
        accentColor = Color(0xFF9C27B0),
        icon = Icons.Rounded.Mood
    ),
    PODCASTS(
        subtitleRes = R.string.explore_podcasts_subtitle,
        accentColor = Color(0xFF2196F3),
        icon = Icons.Rounded.Podcasts
    )
}

/**
 * Contenedor común de las pantallas de detalle de la nube / Explorar. Aplana las secciones
 * directamente en un listado virtualizado con cabecera editorial, pull-to-refresh y skeletons
 * acordes al tipo de pantalla.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudDetailPage(
    title: String,
    viewModel: BaseCloudDetailViewModel,
    kind: ExploreDetailKind = ExploreDetailKind.GENERIC,
    onBack: () -> Unit = {},
    onItemClick: (CloudHomeItem) -> Unit = {},
    onMoodClick: (String, String, String) -> Unit = { _, _, _ -> },
    emptyMessage: String = stringResource(R.string.explore_empty_default)
) {
    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val hasLoaded by viewModel.hasLoaded.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val membership by viewModel.playlistMembershipBySong.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) { viewModel.loadSections() }

    RegisterDetailHeader(
        title = title,
        onBack = onBack
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when {
                isLoading && sections.isEmpty() -> {
                    ExploreDetailLoadingSkeleton(kind = kind)
                }

                hasLoaded && sections.isEmpty() -> {
                    ExploreDetailEmptyState(
                        kind = kind,
                        emptyMessage = emptyMessage,
                        onRetry = { viewModel.loadSections(forceRefresh = true) }
                    )
                }

                else -> {
                    val onSongPlay = remember(viewModel, playbackViewModel) {
                        { item: CloudHomeItem -> viewModel.playCloudItem(item, playbackViewModel) }
                    }
                    val onSongPlayInQueue = remember(viewModel, playbackViewModel) {
                        { item: CloudHomeItem, queue: List<CloudHomeItem> ->
                            viewModel.playCloudItem(item, playbackViewModel, queue)
                        }
                    }

                    MochiRefreshLazyColumn(
                        onRefresh = {
                            viewModel.loadSections(forceRefresh = true)
                            delay(450)
                        },
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 72.dp, bottom = 120.dp)
                    ) {
                        if (kind != ExploreDetailKind.GENERIC) {
                            item(
                                key = "explore_context_header_${kind.name}",
                                contentType = "explore_context_header"
                            ) {
                                ExploreContextHeaderCard(
                                    kind = kind,
                                    sections = sections
                                )
                            }
                        }

                        sections.forEachIndexed { sectionIndex, section ->
                            cloudDetailSectionItems(
                                section = section,
                                sectionIndex = sectionIndex,
                                onItemClick = onItemClick,
                                onMoodClick = onMoodClick,
                                onSongPlay = onSongPlay,
                                songMenu = { item ->
                                    val songId = item.id.hashCode().toLong()
                                    val videoUrl = item.videoUrl.ifEmpty {
                                        "https://www.youtube.com/watch?v=${item.id}"
                                    }
                                    val song = Song(
                                        id = songId,
                                        title = item.title,
                                        artist = item.subtitle,
                                        artistId = generateArtistId(item.subtitle),
                                        album = section.title,
                                        albumId = 0L,
                                        dateAdded = 0L,
                                        duration = 0L,
                                        path = videoUrl,
                                        thumbnailUrl = item.thumbnailUrl
                                    )
                                    val isFavorite = songId in favoriteSongIds
                                    val songMemberships = membership[songId].orEmpty()
                                    SongOverflowMenuButton(
                                        song = song,
                                        source = SongMenuSource.Library,
                                        userPlaylists = userPlaylists,
                                        playlistIdsContainingSong = songMemberships,
                                        isFavorite = isFavorite,
                                        onPlayNext = { playbackViewModel.playNext(song) },
                                        onAddToQueue = { playbackViewModel.addToQueue(song) },
                                        onOpenAlbum = null,
                                        onOpenArtist = null,
                                        onAddToPlaylist = { playlistId ->
                                            viewModel.addSongToPlaylist(playlistId, song.id)
                                        },
                                        onToggleFavorite = { viewModel.toggleSongFavorite(song.id) },
                                        onDeleteSong = {},
                                        showDeleteOption = false
                                    )
                                },
                                totalSections = sections.size,
                                showTrackRanks = kind == ExploreDetailKind.RANKINGS,
                                onSongPlayInQueue = onSongPlayInQueue
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreContextHeaderCard(
    kind: ExploreDetailKind,
    sections: List<CloudHomeSection>,
    modifier: Modifier = Modifier
) {
    val palette = rememberSoundlyShowcasePalette(
        accentColor = kind.accentColor,
        focusFraction = 0.85f
    )
    val totalItems = remember(sections) { sections.sumOf { it.items.size } }
    val shape = RoundedCornerShape(22.dp)
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(palette.cardBorderStart, palette.cardBorderMid)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(shape)
            .background(palette.cardBackground)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.accentGlow, Color.Transparent),
                        center = Offset(720f, 36f),
                        radius = 420f
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(kind.accentColor.copy(alpha = if (palette.isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = kind.icon,
                    contentDescription = null,
                    tint = kind.accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(kind.subtitleRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (sections.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.explore_collections_summary, sections.size, totalItems),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ExploreDetailLoadingSkeleton(kind: ExploreDetailKind) {
    ProvideSharedShimmerClock(active = true) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = false,
            contentPadding = PaddingValues(top = 72.dp, bottom = 120.dp)
        ) {
            if (kind != ExploreDetailKind.GENERIC) {
                item(key = "explore_loading_header") {
                    ExploreContextHeaderCard(kind = kind, sections = emptyList())
                    Spacer(Modifier.height(8.dp))
                }
            }
            item(key = "explore_loading_body") {
                when (kind) {
                    ExploreDetailKind.RANKINGS -> {
                        ShimmerSongColumnsSection()
                        ShimmerArtistCardsSection()
                        ShimmerWideItemRowSection()
                    }
                    ExploreDetailKind.MOODS_GENRES -> {
                        ShimmerPlaylistGridSection()
                        ShimmerPlaylistGridSection()
                        ShimmerAlbumCarouselSection()
                    }
                    ExploreDetailKind.NEW_RELEASES -> {
                        ShimmerAlbumCarouselSection()
                        ShimmerWideItemRowSection()
                        ShimmerSongColumnsSection()
                    }
                    ExploreDetailKind.PODCASTS,
                    ExploreDetailKind.GENERIC -> {
                        ShimmerAlbumCarouselSection()
                        ShimmerWideItemRowSection()
                        ShimmerAlbumCarouselSection()
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreDetailEmptyState(
    kind: ExploreDetailKind,
    emptyMessage: String,
    onRetry: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                modifier = Modifier.size(64.dp),
                shape = CircleShape,
                color = kind.accentColor.copy(alpha = 0.14f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = kind.icon,
                        contentDescription = null,
                        tint = kind.accentColor,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = onRetry,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.onSurface,
                    contentColor = scheme.surface
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.button_retry),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
