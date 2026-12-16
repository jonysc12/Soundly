package com.soundly.feature.search

import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.forceSquareHighRes
import com.soundly.data.model.Artist
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.model.generateArtistId
import com.soundly.feature.library.LibraryViewModel
import com.soundly.feature.library.components.DetailActionsRow
import com.soundly.feature.library.components.DetailBackgroundHeader
import com.soundly.feature.library.components.SongMenuSource
import com.soundly.feature.library.components.SongOverflowMenuButton
import com.soundly.feature.library.utils.getDetailNameColor
import com.soundly.feature.library.utils.getImmersiveBackgroundColor
import com.soundly.feature.library.utils.rememberAdaptedAccentColor
import com.soundly.feature.library.utils.rememberAlbumColors
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.AlbumAddToPlaylistSheet
import com.soundly.ui.componentes.CloudMoodChip
import com.soundly.ui.componentes.CloudPaletteColorCache
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.MediaTypeBadge
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.SoundlyRevealTracker
import com.soundly.ui.componentes.SoundlyShowcasePalette
import com.soundly.ui.componentes.SoundlyStaggeredReveal
import com.soundly.ui.componentes.SoundlyTiltedCoverDuo
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.extractVibrantColorCached
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemAlbum
import com.soundly.ui.componentes.listas.ItemArtistaList
import com.soundly.ui.componentes.listas.ItemCancion
import com.soundly.ui.componentes.listas.ItemCancionAlbum
import com.soundly.ui.componentes.listas.ItemPlaylist
import com.soundly.ui.componentes.rememberSoundlyRevealTracker
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.WithContainerSection
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import kotlinx.coroutines.launch

private val DiscoveryCardShape = RoundedCornerShape(22.dp)
private val ContextCardShape = RoundedCornerShape(24.dp)
private val TiltedMiniCoverShape = RoundedCornerShape(14.dp)
private val ActionChipShape = RoundedCornerShape(50)

internal typealias SearchRevealTracker = SoundlyRevealTracker

@Composable
internal fun rememberSearchRevealTracker(scopeKey: Any?): SearchRevealTracker =
    rememberSoundlyRevealTracker(scopeKey)

@Composable
internal fun SearchStaggeredReveal(
    index: Int,
    itemKey: String,
    tracker: SearchRevealTracker? = null,
    modifier: Modifier = Modifier,
    staggerStepMs: Int = 34,
    maxStaggerIndex: Int = 7,
    slideOffsetDp: Dp = 14.dp,
    content: @Composable () -> Unit,
) = SoundlyStaggeredReveal(
    index = index,
    itemKey = itemKey,
    tracker = tracker,
    modifier = modifier,
    staggerStepMs = staggerStepMs,
    maxStaggerIndex = maxStaggerIndex,
    slideOffsetDp = slideOffsetDp,
    content = content,
)

@Composable
internal fun SearchCollectionGrid(
    collections: List<SearchCollectionCard>,
    sectionPrefix: String,
    onCollectionClick: (SearchCollectionCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (collections.isEmpty()) return
    val rows = remember(collections) { collections.chunked(2) }
    val revealTracker = rememberSearchRevealTracker(sectionPrefix to collections.firstOrNull()?.id)
    WithContainerSection(sectionPrefix) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            rows.forEachIndexed { rowIndex, pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEachIndexed { colIndex, card ->
                        val cardKey = rememberScopedContainerKey(null, "${sectionPrefix}_${card.id}_${rowIndex}_$colIndex")
                        SearchStaggeredReveal(
                            index = (rowIndex * 2) + colIndex,
                            itemKey = "${sectionPrefix}_${card.id}",
                            tracker = revealTracker,
                            modifier = Modifier.weight(1f),
                        ) {
                            SearchCollectionTiltedCard(
                                collection = card,
                                transitionKey = cardKey,
                                onClick = { onCollectionClick(card) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Tarjeta editorial en cuadrícula para colecciones recomendadas o locales en Buscar.
 * Muestra título y subtítulo a la izquierda y dos carátulas cuadradas inclinadas superpuestas
 * a la derecha sobre un fondo tintado con brillo ambiental estilo Soundly Cloud.
 */
@Composable
internal fun SearchCollectionTiltedCard(
    collection: SearchCollectionCard,
    transitionKey: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryModel: Any? = remember(collection) {
        collection.coverUrls.firstOrNull() ?: collection.localCoverUris.firstOrNull()
    }
    val secondaryModel: Any? = remember(collection) {
        collection.coverUrls.getOrNull(1)
            ?: collection.localCoverUris.getOrNull(1)
            ?: primaryModel
    }
    val urlKey = collection.coverUrls.firstOrNull()
    var accentColor by remember(collection.id, urlKey) {
        mutableStateOf(
            urlKey?.let { CloudPaletteColorCache.get(it) } ?: Color(collection.accentArgb)
        )
    }
    val palette = rememberSoundlyShowcasePalette(accentColor = accentColor, focusFraction = 0.72f)
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(palette.cardBorderStart, palette.cardBorderMid)
    }
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier
            .height(110.dp)
            .containerTransformSource(
                key = transitionKey,
                cornerRadius = 22.dp,
                coverModel = primaryModel,
            ),
        shape = DiscoveryCardShape,
        color = palette.cardBackground,
        border = BorderStroke(1.dp, borderBrush),
        onClick = {
            markContainerTransformTap(transitionKey, primaryModel)
            onClick()
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val glowCenter = Offset(size.width * 0.80f, size.height * 0.55f)
                    val radius = size.width * 0.78f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accentGlow, Color.Transparent),
                            center = glowCenter,
                            radius = radius,
                        ),
                        center = glowCenter,
                        radius = radius,
                    )
                }
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = collection.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.5.sp,
                            lineHeight = 19.sp,
                        ),
                        color = palette.titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = collection.subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = palette.subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                TiltedCoverDuo(
                    backModel = secondaryModel,
                    frontModel = primaryModel,
                    transitionKey = transitionKey,
                    palette = palette,
                    onFrontBitmap = { bitmap ->
                        urlKey?.let { key ->
                            val cached = CloudPaletteColorCache.get(key)
                            if (cached != null) {
                                accentColor = cached
                            } else {
                                scope.launch {
                                    extractVibrantColorCached(key, bitmap)?.let { accentColor = it }
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .width(86.dp)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun TiltedCoverDuo(
    backModel: Any?,
    frontModel: Any?,
    transitionKey: String?,
    palette: SoundlyShowcasePalette,
    onFrontBitmap: (android.graphics.Bitmap) -> Unit = {},
    modifier: Modifier = Modifier,
) = SoundlyTiltedCoverDuo(
    backModel = backModel,
    frontModel = frontModel,
    transitionKey = transitionKey,
    palette = palette,
    onFrontBitmap = onFrontBitmap,
    modifier = modifier,
)

@Composable
internal fun SearchMoodCategoryGrid(
    moods: List<CloudHomeItem>,
    onMoodClick: (String, String, String) -> Unit,
    onSeeAllClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (moods.isEmpty()) return
    val rows = remember(moods) { moods.chunked(2) }
    val revealTracker = rememberSearchRevealTracker(moods.firstOrNull()?.id)
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.search_discovery_moods),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
            TextButton(onClick = onSeeAllClick) {
                Text(
                    text = stringResource(R.string.search_discovery_moods_all),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        WithContainerSection("search_moods_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEachIndexed { rowIdx, row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEachIndexed { colIdx, item ->
                            val key = rememberScopedContainerKey(null, "search_mood_${item.id}_$rowIdx")
                            SearchStaggeredReveal(
                                index = (rowIdx * 2) + colIdx,
                                itemKey = "mood_${item.id}",
                                tracker = revealTracker,
                                modifier = Modifier.weight(1f),
                            ) {
                                CloudMoodChip(
                                    item = item,
                                    transitionKey = key,
                                    onClick = { onMoodClick(item.id, item.title, item.thumbnailUrl) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Tarjeta contextual superior en Modo Online: muestra un resumen aireado y compacto de coincidencias locales
 * (sin saturar la parte superior de la búsqueda) y despliega los resultados al tocarla.
 */
@Composable
internal fun LocalMatchesTopCard(
    localResults: LocalSearchResults,
    libraryViewModel: LibraryViewModel?,
    onSongClick: (Song, List<Song>) -> Unit,
    onSongLongClick: (Song, Rect?) -> Unit,
    onAlbumClick: (Long) -> Unit,
    onArtistClick: (Long) -> Unit,
    onPlaylistClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (localResults.isEmpty) return
    var expanded by remember(
        localResults.songs.firstOrNull()?.id,
        localResults.artists.firstOrNull()?.id,
        localResults.playlists.firstOrNull()?.id,
    ) {
        mutableStateOf(false)
    }

    val palette = rememberSoundlyShowcasePalette(
        accentColor = MaterialTheme.colorScheme.primary,
        focusFraction = if (expanded) 0.80f else 0.56f,
    )
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(palette.cardBorderStart, palette.cardBorderMid)
    }
    val summaryParts = buildList {
        if (localResults.songs.isNotEmpty()) {
            add(pluralStringResource(R.plurals.search_count_songs, localResults.songs.size, localResults.songs.size))
        }
        if (localResults.artists.isNotEmpty()) {
            add(pluralStringResource(R.plurals.search_count_artists, localResults.artists.size, localResults.artists.size))
        }
        if (localResults.albums.isNotEmpty()) {
            add(pluralStringResource(R.plurals.search_count_albums, localResults.albums.size, localResults.albums.size))
        }
        if (localResults.playlists.isNotEmpty()) {
            add(pluralStringResource(R.plurals.search_count_playlists, localResults.playlists.size, localResults.playlists.size))
        }
    }.joinToString(" · ")

    val previewUris = remember(localResults) {
        buildList {
            localResults.albums.forEach { it.artworkUri?.let(::add) }
            localResults.songs.forEach { add(it.artworkUri) }
            localResults.artists.forEach { it.artworkUri?.let(::add) }
            localResults.playlists.forEach { it.artworkUri?.let(::add) }
        }.distinct().take(2)
    }
    val expandTracker = rememberSearchRevealTracker(localResults to expanded)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ContextCardShape,
        color = palette.cardBackground,
        border = BorderStroke(1.dp, borderBrush),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val center = Offset(size.width * 0.86f, size.height * 0.22f)
                    val radius = size.width * 0.58f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accentGlow, Color.Transparent),
                            center = center,
                            radius = radius,
                        ),
                        center = center,
                        radius = radius,
                    )
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(R.string.search_local_results_title),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.2.sp,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Text(
                        text = summaryParts,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            lineHeight = 20.sp,
                        ),
                        color = palette.titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = stringResource(
                                if (expanded) R.string.search_local_results_cta_hide else R.string.search_local_results_cta_show
                            ),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = palette.subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
                            tint = palette.subtitleColor,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                if (previewUris.isNotEmpty()) {
                    TiltedCoverDuo(
                        backModel = previewUris.getOrNull(1) ?: previewUris.first(),
                        frontModel = previewUris.first(),
                        transitionKey = "local_top_card_preview",
                        palette = palette,
                        modifier = Modifier
                            .width(74.dp)
                            .height(60.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(240)) + expandVertically(tween(280, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(220)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = palette.cardBorderStart.copy(alpha = 0.25f))
                    var revealIdx = 0
                    if (localResults.artists.isNotEmpty()) {
                        CompactLocalSubheader(stringResource(R.string.search_section_artists))
                        localResults.artists.take(4).forEach { artist ->
                            val artUri = artist.artworkUri ?: libraryViewModel?.getArtistArtUri(artist.id)
                            val step = revealIdx++
                            SearchStaggeredReveal(
                                index = step,
                                itemKey = "exp_artist_${artist.id}",
                                tracker = expandTracker,
                            ) {
                                ItemArtistaList(
                                    artist = artist,
                                    caratulaUri = artUri,
                                    transitionKey = "search_local_exp_artist_${artist.id}",
                                    onClick = { onArtistClick(artist.id) },
                                )
                            }
                        }
                    }
                    if (localResults.songs.isNotEmpty()) {
                        CompactLocalSubheader(stringResource(R.string.search_section_songs))
                        localResults.songs.take(6).forEach { song ->
                            val step = revealIdx++
                            SearchStaggeredReveal(
                                index = step,
                                itemKey = "exp_song_${song.id}",
                                tracker = expandTracker,
                            ) {
                                ItemCancion(
                                    cancion = Cancion(song.artworkUri, titulo = song.title, artista = song.artist),
                                    onClick = { onSongClick(song, localResults.songs) },
                                    onMenuAt = { origin -> onSongLongClick(song, origin) },
                                )
                            }
                        }
                    }
                    if (localResults.albums.isNotEmpty()) {
                        CompactLocalSubheader(stringResource(R.string.search_section_albums))
                        WithContainerSection("search_local_card_albums") {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(vertical = 4.dp),
                            ) {
                                itemsIndexed(
                                    items = localResults.albums.take(10),
                                    key = { _, album -> "local_card_album_${album.id}" },
                                ) { idx, album ->
                                    val artUri = album.artworkUri ?: libraryViewModel?.getAlbumArtUri(album.id) ?: Uri.EMPTY
                                    SearchStaggeredReveal(
                                        index = idx,
                                        itemKey = "exp_album_${album.id}",
                                        tracker = expandTracker,
                                    ) {
                                        ItemAlbum(
                                            album = album,
                                            caratulaUri = artUri,
                                            onClick = { onAlbumClick(album.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (localResults.playlists.isNotEmpty()) {
                        CompactLocalSubheader(stringResource(R.string.search_section_playlists))
                        localResults.playlists.take(5).forEach { playlist ->
                            val step = revealIdx++
                            SearchStaggeredReveal(
                                index = step,
                                itemKey = "exp_pl_${playlist.id}",
                                tracker = expandTracker,
                            ) {
                                ItemPlaylist(
                                    playlist = playlist,
                                    transitionKey = "search_local_exp_pl_${playlist.id}",
                                    onClick = { onPlaylistClick(playlist.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactLocalSubheader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp, start = 4.dp),
    )
}

/**
 * Tarjeta contextual superior en Modo Offline cuando el usuario activó «Descargas online en búsqueda».
 * Usa el lenguaje visual de `CloudHomeComponents`: insignia editorial, gradiente con brillo ambiental
 * y un escenario lateral con disco de vinilo y carátula Cloud inclinada (sin botones anchos que recorten el texto).
 */
@Composable
internal fun OfflineCloudBridgeCard(
    title: String,
    subtitle: String,
    badgeLabel: String = stringResource(R.string.search_cloud_badge),
    isExpanded: Boolean,
    isLoading: Boolean = false,
    previewCoverUrls: List<String> = emptyList(),
    onToggleClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val leadCoverUrl = previewCoverUrls.firstOrNull()?.takeIf { it.isNotBlank() }
    val defaultCloudAccent = Color(0xFF5B6CFA)
    var dynamicAccent by remember(leadCoverUrl) {
        mutableStateOf(leadCoverUrl?.let { CloudPaletteColorCache.get(it) } ?: defaultCloudAccent)
    }
    val palette = rememberSoundlyShowcasePalette(
        accentColor = dynamicAccent,
        focusFraction = if (isExpanded) 0.94f else 0.80f,
    )
    val borderBrush = remember(palette.cardBorderStart, palette.cardBorderMid) {
        createHalfFadeBorderBrush(palette.cardBorderStart, palette.cardBorderMid)
    }
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ContextCardShape,
        color = palette.cardBackground,
        border = BorderStroke(1.dp, borderBrush),
        onClick = onToggleClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val primaryGlow = Offset(size.width * 0.88f, size.height * 0.25f)
                    val primaryRadius = size.width * 0.72f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accentGlow, Color.Transparent),
                            center = primaryGlow,
                            radius = primaryRadius,
                        ),
                        center = primaryGlow,
                        radius = primaryRadius,
                    )
                    val secondaryGlow = Offset(size.width * 0.14f, size.height * 0.92f)
                    val secondaryRadius = size.width * 0.45f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(palette.accentGlow.copy(alpha = palette.accentGlow.alpha * 0.45f), Color.Transparent),
                            center = secondaryGlow,
                            radius = secondaryRadius,
                        ),
                        center = secondaryGlow,
                        radius = secondaryRadius,
                    )
                }
                .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MediaTypeBadge(
                    label = badgeLabel,
                    icon = Icons.Rounded.AutoAwesome,
                    palette = palette,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        lineHeight = 20.sp,
                    ),
                    color = palette.titleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                    color = palette.subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            CloudVinylShowcaseStage(
                coverUrl = leadCoverUrl,
                palette = palette,
                accentColor = dynamicAccent,
                isExpanded = isExpanded,
                isLoading = isLoading,
                onBitmapReady = { bitmap ->
                    leadCoverUrl?.let { key ->
                        val cached = CloudPaletteColorCache.get(key)
                        if (cached != null) {
                            dynamicAccent = cached
                        } else {
                            scope.launch {
                                extractVibrantColorCached(key, bitmap)?.let { dynamicAccent = it }
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun CloudVinylShowcaseStage(
    coverUrl: String?,
    palette: SoundlyShowcasePalette,
    accentColor: Color,
    isExpanded: Boolean,
    isLoading: Boolean,
    onBitmapReady: (android.graphics.Bitmap) -> Unit,
    modifier: Modifier = Modifier,
) {
    val coverSize = 54.dp
    val vinylSize = 46.dp
    val rimColor = palette.coverRimStart
    val coverRequest = if (coverUrl != null) {
        rememberStableCoverRequest(model = coverUrl, targetSizePx = 200)
    } else {
        null
    }
    val vinylRotation by animateFloatAsState(
        targetValue = if (isExpanded) -14f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "cloudBridgeVinylRotation",
    )
    val sleeveTilt by animateFloatAsState(
        targetValue = if (isExpanded) 5f else -6f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "cloudBridgeSleeveTilt",
    )

    Box(
        modifier = modifier.size(width = 88.dp, height = 68.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        // Disco de vinilo estilo ShowcaseVinylArtwork (CloudHomeComponents)
        val vinylTint = lerp(accentColor, palette.playButtonBackground, 0.28f)
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(vinylSize)
                .graphicsLayer {
                    translationX = 4.dp.toPx()
                    rotationZ = vinylRotation
                },
        ) {
            val radius = size.minDimension / 2f
            drawCircle(color = palette.vinylDiscColor, radius = radius)
            drawCircle(
                color = palette.vinylGrooveColor,
                radius = radius * 0.80f,
                style = Stroke(width = 0.9.dp.toPx()),
            )
            drawCircle(
                color = palette.vinylGrooveColor,
                radius = radius * 0.62f,
                style = Stroke(width = 0.9.dp.toPx()),
            )
            drawCircle(color = vinylTint, radius = radius * 0.34f)
            drawCircle(color = palette.cardBackground, radius = radius * 0.11f)
        }

        // Portada Cloud inclinada delante del vinilo
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = 6.dp)
                .size(coverSize)
                .graphicsLayer {
                    rotationZ = sleeveTilt
                    shape = TiltedMiniCoverShape
                    clip = true
                    shadowElevation = 10.dp.toPx()
                }
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF4F46E5),
                            Color(0xFF7C3AED),
                            Color(0xFF0EA5E9),
                        ),
                    ),
                )
                .border(BorderStroke(1.dp, rimColor), TiltedMiniCoverShape),
            contentAlignment = Alignment.Center,
        ) {
            if (coverRequest != null) {
                AsyncImage(
                    model = coverRequest,
                    contentDescription = null,
                    placeholder = painterResource(R.drawable.carga),
                    error = painterResource(R.drawable.carga),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onSuccess = { state ->
                        val bitmap = (state.result.drawable as? BitmapDrawable)?.bitmap
                        if (bitmap != null) onBitmapReady(bitmap)
                    },
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Cloud,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.94f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        // Botón circular compacto tipo ShowcasePlayCircleButton indicando despliegue o carga
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(28.dp)
                .clip(CircleShape)
                .background(palette.playHaloColor),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(palette.playButtonBackground),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.8.dp,
                        color = palette.playButtonContent,
                    )
                } else {
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = palette.playButtonContent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Pantalla de detalle para cualquier tarjeta de colección en Buscar, basada en el diseño de
 * `AlbumDetailScreen`: cabecera inmersiva difuminada, gradiente adaptado por color dominante,
 * barra de acciones con Play/Shuffle/búsqueda interna y listado numerado de pistas.
 */
@Composable
fun SearchCollectionDetailScreen(
    collectionId: String,
    fallbackTitle: String,
    fallbackSubtitle: String,
    fallbackCoverUrl: String,
    fallbackAccentArgb: Long,
    isLocalFallback: Boolean,
    searchViewModel: SearchViewModel,
    playbackViewModel: PlaybackViewModel = hiltViewModel(),
    onAlbumClick: (Long) -> Unit = {},
    onArtistClick: (Long) -> Unit = {},
    onCloudAlbumClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCloudArtistClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onBack: () -> Unit = {},
    onViewQueue: () -> Unit = {},
    onPlaySong: (Song, List<Song>) -> Unit = { _, _ -> },
    onPlayCollection: (List<Song>, Boolean) -> Unit = { _, _ -> },
) {
    val onlineCols by searchViewModel.onlineCollections.collectAsStateWithLifecycle()
    val localCols by searchViewModel.localCollections.collectAsStateWithLifecycle()
    val isDiscoveryLoading by searchViewModel.isDiscoveryLoading.collectAsStateWithLifecycle()
    val favoriteSongIds by searchViewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by searchViewModel.userPlaylists.collectAsStateWithLifecycle()
    val playlistMembership by searchViewModel.playlistMembershipBySong.collectAsStateWithLifecycle()
    val downloadProgressMap by searchViewModel.downloadProgress.collectAsStateWithLifecycle()

    LaunchedEffect(collectionId) {
        searchViewModel.ensureCollectionAvailable(collectionId)
    }

    val collection = remember(onlineCols, localCols, collectionId) {
        onlineCols.firstOrNull { it.id == collectionId }
            ?: localCols.firstOrNull { it.id == collectionId }
    }

    val title = collection?.title ?: fallbackTitle
    val isLocal = collection?.isLocal ?: isLocalFallback
    val badge = collection?.badge ?: stringResource(
        if (isLocal) R.string.search_col_library_badge else R.string.search_col_for_you
    )
    val cloudSongs = collection?.cloudSongs.orEmpty()

    val songs = remember(collection, cloudSongs, title) {
        if (collection != null) {
            if (collection.cloudSongs.isNotEmpty()) {
                searchViewModel.cloudSongsToDomain(collection.cloudSongs, title)
            } else {
                collection.localSongs
            }
        } else {
            emptyList()
        }
    }

    val artUri: Uri? = remember(collection, fallbackCoverUrl, songs) {
        collection?.coverUrls?.firstOrNull()?.let(Uri::parse)
            ?: collection?.localCoverUris?.firstOrNull()
            ?: fallbackCoverUrl.takeIf { it.isNotBlank() }?.let(Uri::parse)
            ?: songs.firstOrNull()?.artworkUri
    }

    var searchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddToPlaylist by remember { mutableStateOf(false) }

    val visibleSongs = remember(songs, searchActive, searchQuery) {
        if (searchActive && searchQuery.isNotBlank()) {
            songs.filter {
                it.title.contains(searchQuery, ignoreCase = true) ||
                    it.artist.contains(searchQuery, ignoreCase = true) ||
                    it.album.contains(searchQuery, ignoreCase = true)
            }
        } else {
            songs
        }
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val baseBackground = MaterialTheme.colorScheme.background

    val albumColors = rememberAlbumColors(uri = artUri, isDark = isDark)
    val extractedRaw = albumColors[0]
    val fallbackAccent = Color(collection?.accentArgb ?: fallbackAccentArgb)
    val rawColor = if (extractedRaw != Color.Transparent) extractedRaw else fallbackAccent

    val targetImmersiveBg = remember(rawColor, isDark, baseBackground) {
        getImmersiveBackgroundColor(rawColor, isDark, baseBackground)
    }
    val immersiveBgState = animateColorAsState(
        targetValue = targetImmersiveBg,
        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
        label = "searchCollectionBg",
    )
    val titleColor = remember(rawColor, isDark) { getDetailNameColor(rawColor, isDark) }
    val accentColor = rememberAdaptedAccentColor(rawColor, isDark)
    val actionColor = if (rawColor != Color.Transparent) accentColor else MaterialTheme.colorScheme.onSurfaceVariant

    var headerHeightPx by remember { mutableIntStateOf(0) }
    val configuration = LocalConfiguration.current
    val fallbackHeaderHeightPx = remember(configuration, density) {
        with(density) { (configuration.screenWidthDp.dp / 0.88f + 132.dp).roundToPx() }
    }
    val effectiveHeaderHeightPx = if (headerHeightPx > 0) headerHeightPx else fallbackHeaderHeightPx
    val statusBarHeightPx = WindowInsets.statusBars.getTop(density).toFloat()
    val topBarHeightPx = statusBarHeightPx + with(density) { 56.dp.toPx() }

    val scrollProgressLambda = remember(listState, headerHeightPx, topBarHeightPx) {
        {
            if (headerHeightPx == 0) 0f
            else {
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "collection_header" }
                if (item == null) 1f
                else {
                    val scrolled = -item.offset.toFloat()
                    (scrolled / (headerHeightPx - topBarHeightPx)).coerceIn(0f, 1f)
                }
            }
        }
    }

    val context = LocalContext.current
    val anyDownloading = remember(cloudSongs, downloadProgressMap) {
        cloudSongs.any { it.id in downloadProgressMap }
    }

    val headerOptions: List<DetailHeaderOption> = buildList {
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
        if (songs.isNotEmpty()) {
            add(DetailHeaderOption(Icons.Rounded.PlayArrow, stringResource(R.string.quick_action_play_next)) {
                searchViewModel.prepareCloudCollectionPlayback(cloudSongs)
                playbackViewModel.playNext(songs)
            })
            add(DetailHeaderOption(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.quick_action_in_queue)) {
                searchViewModel.prepareCloudCollectionPlayback(cloudSongs)
                playbackViewModel.addToQueue(songs)
            })
            add(DetailHeaderOption(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.menu_add_to_playlist)) {
                showAddToPlaylist = true
            })
        }
        if (cloudSongs.isNotEmpty()) {
            add(DetailHeaderOption(Icons.Rounded.Download, stringResource(R.string.search_collection_save_all)) {
                searchViewModel.downloadCollectionSongs(context, cloudSongs)
            })
        }
    }

    RegisterDetailHeader(
        title = title,
        subtitle = collection?.subtitle ?: fallbackSubtitle,
        onBack = onBack,
        scrollProgress = scrollProgressLambda,
        options = headerOptions,
    )

    val navStackHeight = LocalNavStackHeight.current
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
                animate(overscrollPx, 0f, animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow)) { v, _ -> overscrollPx = v }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(immersiveBgState.value) }
            .nestedScroll(elasticScroll)
            .graphicsLayer { translationY = overscrollPx },
    ) {
        DetailBackgroundHeader(
            artUri = artUri,
            backgroundColorProvider = { immersiveBgState.value },
            scrollProgress = scrollProgressLambda,
            headerHeightPx = effectiveHeaderHeightPx,
        )

        if (songs.isEmpty() && isDiscoveryLoading) {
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
            contentPadding = PaddingValues(bottom = navStackHeight + 16.dp),
        ) {
            item(key = "collection_header", contentType = "header") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { headerHeightPx = it.height },
                ) {
                    Spacer(modifier = Modifier.aspectRatio(0.88f).fillMaxWidth())

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 28.dp)
                            .graphicsLayer {
                                alpha = (1f - scrollProgressLambda() * 2.5f).coerceIn(0f, 1f)
                            },
                    ) {
                        Surface(
                            shape = ActionChipShape,
                            color = actionColor.copy(alpha = 0.22f),
                        ) {
                            Text(
                                text = badge.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.7.sp,
                                ),
                                color = titleColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = titleColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        val countRes = if (songs.size == 1) R.string.song_count_singular else R.string.songs_count
                        Text(
                            text = stringResource(countRes, songs.size),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = titleColor.copy(alpha = 0.82f),
                        )
                    }
                }
            }

            item(key = "collection_actions", contentType = "actions") {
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
                    onPlay = {
                        if (songs.isNotEmpty()) {
                            searchViewModel.prepareCloudCollectionPlayback(cloudSongs)
                            onPlayCollection(songs, false)
                        }
                    },
                    onShuffle = {
                        if (songs.isNotEmpty()) {
                            searchViewModel.prepareCloudCollectionPlayback(cloudSongs)
                            onPlayCollection(songs, true)
                        }
                    },
                    leading = {
                        IconButton(
                            onClick = {
                                if (cloudSongs.isNotEmpty()) {
                                    searchViewModel.downloadCollectionSongs(context, cloudSongs)
                                } else {
                                    showAddToPlaylist = true
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(actionColor.copy(alpha = 0.16f)),
                        ) {
                            if (anyDownloading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = actionColor,
                                )
                            } else {
                                Icon(
                                    imageVector = if (cloudSongs.isNotEmpty()) Icons.Rounded.Download else Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = null,
                                    tint = actionColor,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                )
            }

            itemsIndexed(
                items = visibleSongs,
                key = { index, song -> "search_col_song_${song.id}_$index" },
                contentType = { _, _ -> "album_song" },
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
                    onClick = {
                        searchViewModel.prepareCloudCollectionPlayback(cloudSongs)
                        onPlaySong(song, songs)
                    },
                    menuContent = {
                        SongOverflowMenuButton(
                            song = song,
                            source = SongMenuSource.Library,
                            userPlaylists = userPlaylists,
                            playlistIdsContainingSong = playlistMembership[song.id].orEmpty(),
                            isFavorite = song.id in favoriteSongIds,
                            onPlayNext = {
                                searchViewModel.prepareCloudCollectionPlayback(cloudSongs)
                                playbackViewModel.playNext(song)
                            },
                            onAddToQueue = {
                                searchViewModel.prepareCloudCollectionPlayback(cloudSongs)
                                playbackViewModel.addToQueue(song)
                            },
                            onOpenAlbum = { aId ->
                                if (aId != 0L) onAlbumClick(aId)
                                else if (song.album.isNotBlank()) onCloudAlbumClick("", song.album, song.artist, song.thumbnailUrl.orEmpty())
                            },
                            onOpenArtist = { aId ->
                                if (aId != 0L) onArtistClick(aId)
                                else onCloudArtistClick("", song.artist, "", "")
                            },
                            onAddToPlaylist = { playlistId -> searchViewModel.addSongToPlaylist(playlistId, song.id) },
                            onToggleFavorite = { searchViewModel.toggleSongFavorite(song.id) },
                            onDeleteSong = { searchViewModel.hideSong(song.id) },
                            onViewQueue = onViewQueue,
                            showDeleteOption = isLocal,
                        )
                    },
                )
            }
        }
    }

    if (showAddToPlaylist) {
        AlbumAddToPlaylistSheet(
            userPlaylists = userPlaylists,
            onDismissRequest = { showAddToPlaylist = false },
            onAddSongsToPlaylist = { playlistId ->
                searchViewModel.addSongsToPlaylist(playlistId, songs.map { it.id })
            },
        )
    }
}
