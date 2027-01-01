package com.soundly.feature.library.pages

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.cloud.forceSquareHighRes
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.feature.home.ProvideSharedShimmerClock
import com.soundly.feature.home.ShimmerBlock
import com.soundly.feature.home.ShimmerSongColumnsSection
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenuButton
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemCancionAlbum
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.detailViewModel
import com.soundly.ui.navigation.hasCachedCover
import com.soundly.ui.navigation.rememberStableCoverRequest
import com.soundly.ui.theme.SoundlyGlassScrollEffect

private val MoodHeroShape = RoundedCornerShape(26.dp)
private val MoodCoverShape = RoundedCornerShape(24.dp)
private val MoodPlayPillShape = RoundedCornerShape(50.dp)
private val MoodAccentColor = Color(0xFF9C27B0)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MoodDetailScreen(
    moodId: String,
    moodTitle: String,
    moodThumbnailUrl: String? = null,
    viewModel: MoodDetailViewModel = detailViewModel(),
    onBack: () -> Unit = {},
    onViewQueue: () -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onPlayCollection: (List<Song>, Boolean) -> Unit = { _, _ -> }
) {
    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val cloudSongs by viewModel.cloudSongs.collectAsStateWithLifecycle()
    val isLoading by viewModel.isCloudLoading.collectAsStateWithLifecycle()
    val handedCover = LocalActiveContainerCover.current

    LaunchedEffect(moodId, moodTitle) {
        viewModel.loadMoodDetail(moodId, moodTitle)
    }

    val songs = remember(cloudSongs, moodTitle) {
        cloudSongs.map { s ->
            Song(
                id = s.id.hashCode().toLong(),
                title = s.title,
                artist = s.artist,
                artistId = generateArtistId(s.artist),
                album = s.album.ifEmpty { moodTitle },
                albumId = 0L,
                dateAdded = 0L,
                duration = s.durationSeconds * 1000L,
                path = s.streamUrl ?: s.videoUrl,
                thumbnailUrl = s.thumbnailUrl.forceSquareHighRes()
            )
        }
    }

    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembershipBySong by viewModel.playlistMembershipBySong.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()
    SoundlyGlassScrollEffect(listState)
    val fallbackPainter = rememberCargaPainter()

    RegisterDetailHeader(
        title = moodTitle,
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
            if (isLoading && songs.isEmpty()) {
                MoodDetailLoadingSkeleton()
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 72.dp, bottom = 120.dp)
                ) {
                    item(key = "mood_header", contentType = "header") {
                        MoodDetailHeroCard(
                            moodTitle = moodTitle,
                            songCount = songs.size,
                            coverData = moodThumbnailUrl?.takeIf { it.isNotEmpty() } ?: handedCover ?: R.drawable.carga,
                            fallbackPainter = fallbackPainter,
                            canPlay = songs.isNotEmpty(),
                            onPlay = { onPlayCollection(songs, false) },
                            onShuffle = { onPlayCollection(songs, true) }
                        )
                    }

                    itemsIndexed(
                        items = songs,
                        key = { index, s -> "mood_song_${s.id}_$index" },
                        contentType = { _, _ -> "mood_song" }
                    ) { index, song ->
                        val isFavorite = song.id in favoriteSongIds
                        val songMemberships = playlistMembershipBySong[song.id].orEmpty()
                        val cancion = remember(song.title, song.artist, song.artworkUri) {
                            Cancion(
                                caratulaUri = song.artworkUri,
                                titulo = song.title,
                                artista = song.artist
                            )
                        }

                        ItemCancionAlbum(
                            cancion = cancion,
                            trackNumber = index + 1,
                            onClick = { onPlaySong(song, songs) },
                            menuContent = {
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
                                    onAddToPlaylist = { pId -> viewModel.addSongToPlaylist(pId, song.id) },
                                    onToggleFavorite = { viewModel.toggleSongFavorite(song.id) },
                                    onDeleteSong = {},
                                    onViewQueue = onViewQueue,
                                    showDeleteOption = false
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoodDetailHeroCard(
    moodTitle: String,
    songCount: Int,
    coverData: Any,
    fallbackPainter: androidx.compose.ui.graphics.painter.Painter,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val palette = rememberSoundlyShowcasePalette(
        accentColor = MoodAccentColor,
        focusFraction = 0.85f
    )
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(palette.cardBorderStart, palette.cardBorderMid)
    }
    val moodCoverRequest = rememberStableCoverRequest(
        model = coverData,
        targetSizePx = 400
    )
    val hasMoodCache = hasCachedCover(coverData)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .clip(MoodHeroShape)
            .background(palette.cardBackground)
            .border(width = 1.dp, brush = borderBrush, shape = MoodHeroShape)
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(palette.accentGlow, Color.Transparent),
                        center = Offset(360f, 120f),
                        radius = 520f
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.size(164.dp),
                shape = MoodCoverShape,
                color = scheme.surfaceContainerHigh,
                tonalElevation = 2.dp
            ) {
                AsyncImage(
                    model = moodCoverRequest,
                    placeholder = if (hasMoodCache) null else fallbackPainter,
                    error = fallbackPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                shape = CircleShape,
                color = MoodAccentColor.copy(alpha = if (palette.isDark) 0.22f else 0.12f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mood,
                        contentDescription = null,
                        tint = MoodAccentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Estado de ánimo y género",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MoodAccentColor
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = moodTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = palette.titleColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "$songCount canciones listas para escuchar",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.subtitleColor,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onPlay,
                    enabled = canPlay,
                    shape = MoodPlayPillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = scheme.onSurface,
                        contentColor = scheme.surface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = "Reproducir", fontWeight = FontWeight.SemiBold)
                }

                FilledTonalButton(
                    onClick = onShuffle,
                    enabled = canPlay,
                    shape = MoodPlayPillShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = scheme.surfaceContainerHigh,
                        contentColor = scheme.onSurface
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(text = "Aleatorio", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun MoodDetailLoadingSkeleton() {
    ProvideSharedShimmerClock(active = true) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = false,
            contentPadding = PaddingValues(top = 72.dp, bottom = 120.dp)
        ) {
            item(key = "mood_loading_hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ShimmerBlock(width = 164.dp, height = 164.dp, shape = MoodCoverShape)
                    ShimmerBlock(width = 180.dp, height = 24.dp, shape = RoundedCornerShape(8.dp))
                    ShimmerBlock(width = 130.dp, height = 14.dp, shape = RoundedCornerShape(6.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        ShimmerBlock(width = 140.dp, height = 44.dp, shape = CircleShape)
                        ShimmerBlock(width = 140.dp, height = 44.dp, shape = CircleShape)
                    }
                }
            }
            item(key = "mood_loading_tracks") {
                ShimmerSongColumnsSection()
            }
        }
    }
}
