package com.soundly.feature.biblioteca.pages

import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.feature.biblioteca.BibliotecaPlaylistOrigin
import com.soundly.feature.biblioteca.LibraryEntry
import com.soundly.feature.biblioteca.classifyBibliotecaPlaylistOrigin
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.componentes.MediaTypeBadge
import com.soundly.ui.componentes.ShowcasePlayCircleButton
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.recordCoverModelCacheKey
import com.soundly.ui.navigation.rememberScopedContainerKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.shape.MochiExpressiveShapes
import ui.feice.mochi.theme.MochiTheme

/** Márgenes de Inicio, para que al cambiar de pestaña nada salte de sitio. */
internal val LibraryEdge = 24.dp

/** Anchos de las tarjetas en las tiras: los de «Recientes» y los círculos de artistas. */
internal val LibrarySpotlightWidth = 182.dp
internal val LibraryArtistWidth = 116.dp
internal val LibraryFolderWidth = 196.dp
internal val LibrarySquareWidth = 156.dp

private val SpotlightCard = LibraryCardShape(26.dp)
private val SpotlightGlow = LibraryGlow(x = 0.28f, y = 0.28f, radius = 0.9f)
private val SpotlightCoverRadius = 16.dp
private val SpotlightCoverSide = 92.dp
private const val SPOTLIGHT_FOCUS = 0.85f

private val FolderCard = LibraryCardShape(24.dp)
private val FolderGlow = LibraryGlow(x = 0.16f, y = 0.24f, radius = 0.85f)

internal val LibraryStripCard = LibraryCardShape(22.dp)
internal val ThumbRadius = 14.dp
internal const val STRIP_FOCUS = 0.38f

/** Los mismos tamaños que pide Inicio: una carátula que ya está en memoria sirve para las dos páginas. */
internal const val SPOTLIGHT_COVER_PX = 360
internal const val THUMB_COVER_PX = 220

private val PinColor = Color(0xCC131217)

/** Abrir, reproducir y menú contextual de cualquier elemento de la Biblioteca, con una sola instancia para todas las tarjetas. */
@Stable
internal class LibraryEntryActions(
    val open: (LibraryEntry) -> Unit,
    val showMenu: (LibraryEntry, Rect?) -> Unit,
    /** Reproduce la colección sin abrirla; sin él, las tarjetas no enseñan el botón. */
    val play: ((LibraryEntry) -> Unit)? = null,
    val shuffle: ((LibraryEntry) -> Unit)? = null,
    /** Reproduce una canción de la tarjeta de «Me gusta» y deja las demás en la cola. */
    val playLiked: ((Song) -> Unit)? = null,
)

// ────────────────────────────────────────────────────────────────────────────
// Datos comunes de cada elemento
// ────────────────────────────────────────────────────────────────────────────

internal val LibraryEntry.source: Any
    get() = when (this) {
        is LibraryEntry.PlaylistItem -> playlist
        is LibraryEntry.AlbumItem -> album
        is LibraryEntry.ArtistItem -> artist
        is LibraryEntry.FolderItem -> folder
    }

/** En una carpeta, la primera de sus carátulas. */
internal val LibraryEntry.cover: Any?
    get() = when (this) {
        is LibraryEntry.PlaylistItem -> playlist.artworkUri
        is LibraryEntry.AlbumItem -> artwork
        is LibraryEntry.ArtistItem -> artwork
        is LibraryEntry.FolderItem -> folder.previewArtworkUris.firstOrNull()
    }

@Composable
internal fun libraryPlaylistName(playlist: Playlist): String =
    if (playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID) stringResource(R.string.liked_songs_title)
    else playlist.name

@Composable
private fun LibraryEntry.title(): String = when (this) {
    is LibraryEntry.PlaylistItem -> libraryPlaylistName(playlist)
    is LibraryEntry.AlbumItem -> album.name
    is LibraryEntry.ArtistItem -> artist.name
    is LibraryEntry.FolderItem -> folder.name
}

@Composable
internal fun songsCountText(count: Int): String =
    stringResource(if (count == 1) R.string.song_count_singular else R.string.songs_count, count)

@Composable
private fun LibraryEntry.subtitle(): String = when (this) {
    is LibraryEntry.PlaylistItem -> playlistSubtitle(playlist)
    is LibraryEntry.AlbumItem -> album.artist.takeUnless { it == MediaStore.UNKNOWN_STRING } ?: stringResource(R.string.unknown_artist)
    is LibraryEntry.ArtistItem -> songsCountText(artist.songCount)
    is LibraryEntry.FolderItem -> songsCountText(folder.songCount)
}

@Composable
private fun playlistSubtitle(playlist: Playlist): String {
    val origin = when (classifyBibliotecaPlaylistOrigin(playlist.id)) {
        BibliotecaPlaylistOrigin.YOUTUBE_MUSIC -> stringResource(R.string.biblioteca_source_youtube)
        BibliotecaPlaylistOrigin.SOUNDLY_CLOUD -> stringResource(R.string.biblioteca_source_soundly_cloud)
        BibliotecaPlaylistOrigin.LOCAL_DEVICE -> null
    }
    // YouTube no siempre informa del número de canciones: «0 canciones» sería falso.
    return when {
        origin == null -> songsCountText(playlist.songCount)
        playlist.songCount <= 0 -> origin
        else -> "${songsCountText(playlist.songCount)} · $origin"
    }
}

/** Portada de reserva; su color tiñe la tarjeta de lo que no tiene carátula. */
@Composable
private fun LibraryEntry.emblem(): LibraryEmblemPainter = when (this) {
    is LibraryEntry.PlaylistItem -> rememberPlaylistEmblem(playlist)
    is LibraryEntry.AlbumItem -> rememberEmblem(album.name)
    is LibraryEntry.ArtistItem -> rememberEmblem(artist.name)
    is LibraryEntry.FolderItem -> rememberEmblem(folder.name)
}

private val LibraryEntry.typeLabel: Int
    get() = when (this) {
        is LibraryEntry.PlaylistItem -> R.string.widget_badge_playlist
        is LibraryEntry.AlbumItem -> R.string.info_label_album
        is LibraryEntry.ArtistItem -> R.string.library_label_artist
        is LibraryEntry.FolderItem -> R.string.library_label_folder
    }

private val LibraryEntry.typeIcon: ImageVector
    get() = when (this) {
        is LibraryEntry.PlaylistItem -> Icons.AutoMirrored.Rounded.QueueMusic
        is LibraryEntry.AlbumItem -> Icons.Rounded.Album
        is LibraryEntry.ArtistItem -> Icons.Rounded.Person
        is LibraryEntry.FolderItem -> Icons.Rounded.Folder
    }

// ────────────────────────────────────────────────────────────────────────────
// Piezas comunes
// ────────────────────────────────────────────────────────────────────────────

/** Los textos de las tarjetas de Inicio: nombre en negrita y detalle pequeño. */
internal object LibraryTexts {
    val card: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 18.sp)

    val row: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 17.sp)

    val detail: TextStyle
        @Composable @ReadOnlyComposable
        get() = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
}

/** Suma a un alto fijo lo que crecen [textHeight] sp de texto con la letra grande del sistema. */
@Composable
@ReadOnlyComposable
internal fun Dp.plusFontGrowth(textHeight: Int): Dp =
    this + (with(LocalDensity.current) { textHeight.sp.toDp() } - textHeight.dp).coerceAtLeast(0.dp)

/**
 * Carátula única para toda la Biblioteca. Pide un tamaño fijo, así Coil no espera a la medida, y no guarda
 * estado de carga: el hueco teñido se ve hasta que llega la imagen.
 */
@Composable
internal fun LibraryCover(
    model: Any?,
    fallback: Painter,
    containerKey: String?,
    cornerRadius: Dp,
    shape: Shape,
    sizePx: Int,
    modifier: Modifier = Modifier,
    onLoaded: (() -> Unit)? = null,
) {
    val coverModifier = modifier
        .containerTransformSource(key = containerKey, cornerRadius = cornerRadius, coverModel = model)
        .clip(shape)
        .border(1.dp, rememberCoverRim(), shape)
    if (model == null) {
        Image(painter = fallback, contentDescription = null, contentScale = ContentScale.Crop, modifier = coverModifier)
        return
    }
    val request = rememberStableCoverRequest(model = model, containerKey = containerKey, targetSizePx = sizePx)
    AsyncImage(
        model = request,
        // Mientras carga se ve el fondo neutro: la carátula de reserva parecería la definitiva.
        error = fallback,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = {
            if (containerKey != null) recordContainerCacheKey(containerKey, it.result.memoryCacheKey)
            else recordCoverModelCacheKey(model, it.result.memoryCacheKey)
            onLoaded?.invoke()
        },
        modifier = coverModifier.background(libraryFill()),
    )
}

@Composable
internal fun PinnedBadge(modifier: Modifier = Modifier) {
    Box(modifier.size(26.dp).background(PinColor, MochiExpressiveShapes.Cookie9Sided), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.PushPin, stringResource(R.string.cd_pinned), Modifier.size(13.dp), Color.White)
    }
}

/** Insignia redonda de «Explorar»: el icono y su fondo salen del mismo color. */
@Composable
internal fun LibraryIconBadge(
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    shape: Shape = CircleShape,
    description: String? = null,
) {
    val isDark = MochiTheme.colorScheme.isDark
    Box(
        modifier = modifier.size(size).background(accent.copy(alpha = if (isDark) 0.22f else 0.14f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (isDark) lerp(accent, Color.White, 0.36f) else lerp(accent, Color.Black, 0.28f),
            modifier = Modifier.size(size * 0.56f),
        )
    }
}

/** El botón de los tres puntos de las tarjetas pequeñas de «Recientes». */
@Composable
private fun MoreButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = MochiTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.08f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.MoreVert, stringResource(R.string.cd_more_options), Modifier.size(18.dp), color.copy(alpha = 0.75f))
    }
}

/** Hasta tres carátulas inclinadas, la primera delante. Al pulsar la tarjeta que lo contiene, el abanico se abre. */
@Composable
private fun CoverFan(covers: List<Any>, side: Dp, press: LibraryPress, modifier: Modifier = Modifier, onFrontLoaded: () -> Unit = {}) {
    val shown = covers.take(FanTilts.size)
    val step = side * 0.42f
    val fallback = rememberEmblem(shown.firstOrNull()?.toString().orEmpty())
    Box(modifier.size(width = side + step * (shown.size - 1).coerceAtLeast(0), height = side), contentAlignment = Alignment.CenterEnd) {
        for (index in shown.lastIndex downTo 0) {
            LibraryCover(
                model = shown[index],
                fallback = fallback,
                containerKey = null,
                cornerRadius = FanRadius,
                shape = FanShape,
                sizePx = THUMB_COVER_PX,
                onLoaded = if (index == 0) onFrontLoaded else null,
                modifier = Modifier
                    .size(side - 6.dp * index)
                    .graphicsLayer {
                        val open = press.amount
                        rotationZ = FanTilts[index] * (1f + 0.45f * open)
                        translationX = -step.toPx() * index * (1f + 0.14f * open)
                        shadowElevation = 6.dp.toPx()
                        shape = FanShape
                    },
            )
        }
    }
}

private val FanRadius = 12.dp
private val FanShape: Shape = RoundedCornerShape(FanRadius)
private val FanTilts = floatArrayOf(6f, -5f, -13f)

// ────────────────────────────────────────────────────────────────────────────
// Ilustración: lo que dice qué es cada cosa
// ────────────────────────────────────────────────────────────────────────────

/** Carátula con láminas detrás si es una lista, el vinilo si es un álbum, redonda si es un artista y en abanico si es una carpeta. */
@Composable
private fun EntryArt(
    entry: LibraryEntry,
    containerKey: String?,
    emblem: LibraryEmblemPainter,
    accent: CoverAccent,
    tint: LibraryTint,
    press: LibraryPress,
    modifier: Modifier = Modifier,
) {
    when (entry) {
        is LibraryEntry.PlaylistItem -> LibraryCover(
            model = entry.cover,
            fallback = emblem,
            containerKey = containerKey,
            cornerRadius = SpotlightCoverRadius,
            shape = SpotlightCoverShape,
            sizePx = SPOTLIGHT_COVER_PX,
            onLoaded = accent::onCoverLoaded,
            modifier = modifier
                .aspectRatio(1f)
                .drawBehind { drawCoverPlates(tint.mix { coverPlaceholderBg }, SpotlightCoverRadius, press.amount) },
        )

        is LibraryEntry.AlbumItem -> Box(
            modifier.aspectRatio(1f / SLEEVE_FRACTION).drawBehind { drawVinyl(tint, press.amount) },
        ) {
            LibraryCover(
                model = entry.cover,
                fallback = emblem,
                containerKey = containerKey,
                cornerRadius = SpotlightCoverRadius,
                shape = SpotlightCoverShape,
                sizePx = SPOTLIGHT_COVER_PX,
                onLoaded = accent::onCoverLoaded,
                modifier = Modifier.fillMaxWidth(SLEEVE_FRACTION).aspectRatio(1f),
            )
        }

        is LibraryEntry.ArtistItem -> LibraryCover(
            model = entry.cover,
            fallback = emblem,
            containerKey = containerKey,
            cornerRadius = CircleCornerRadius,
            shape = CircleShape,
            sizePx = SPOTLIGHT_COVER_PX,
            onLoaded = accent::onCoverLoaded,
            modifier = modifier.aspectRatio(1f),
        )

        is LibraryEntry.FolderItem -> Box(
            modifier = modifier
                .aspectRatio(1f)
                .containerTransformSource(key = containerKey, cornerRadius = SpotlightCoverRadius, coverModel = null),
            contentAlignment = Alignment.Center,
        ) {
            if (entry.folder.previewArtworkUris.isEmpty()) {
                LibraryIconBadge(Icons.Rounded.Folder, emblem.accent, size = 64.dp)
            } else {
                CoverFan(entry.folder.previewArtworkUris.take(2), 60.dp, press, onFrontLoaded = accent::onCoverLoaded)
            }
        }
    }
}

/** Parte del ancho que ocupa la funda; el resto es del vinilo. */
private const val SLEEVE_FRACTION = 0.86f
private val SpotlightCoverShape: Shape = RoundedCornerShape(SpotlightCoverRadius)

// ────────────────────────────────────────────────────────────────────────────
// Tarjetas
// ────────────────────────────────────────────────────────────────────────────

/** Abrir con la transición de la tarjeta, menú al mantener pulsado y la reacción de Mochi. */
@Composable
private fun Modifier.entryClickable(
    entry: LibraryEntry,
    containerKey: String?,
    anchor: MediaMenuAnchor,
    press: LibraryPress,
    actions: LibraryEntryActions,
): Modifier = this
    .mochiPressDeform()
    .then(anchor.modifier)
    .mediaItemClickable(
        item = entry.source,
        anchor = anchor,
        onClick = {
            markContainerTransformTap(containerKey, if (entry is LibraryEntry.FolderItem) null else entry.cover)
            actions.open(entry)
        },
        onMenuAt = { origin -> actions.showMenu(entry, origin) },
        interactionSource = press.source,
    )

/**
 * Tarjeta de un elemento en una cuadrícula o una tira. [section] distingue el mismo elemento en dos sitios a la vez
 * para que la transición salga de la tarjeta pulsada.
 */
@Composable
internal fun LibraryEntryCard(
    entry: LibraryEntry,
    section: String,
    actions: LibraryEntryActions,
    modifier: Modifier = Modifier,
) {
    when (entry) {
        is LibraryEntry.ArtistItem -> LibraryArtistCard(entry, section, actions, modifier)
        is LibraryEntry.FolderItem -> LibraryFolderCard(entry, section, actions, modifier)
        else -> LibrarySpotlight(entry, section, actions, modifier)
    }
}

/** La tarjeta destacada de «Recientes»: carátula y reproducir arriba, y el nombre debajo. [showType] dice qué es. */
@Composable
internal fun LibrarySpotlight(
    entry: LibraryEntry,
    section: String,
    actions: LibraryEntryActions,
    modifier: Modifier = Modifier,
    showType: Boolean = false,
) {
    val containerKey = rememberScopedContainerKey(null, "bib_${section}_${entry.key}")
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(SpotlightCard.radius)) }
    val press = rememberLibraryPress()
    val emblem = entry.emblem()
    val accent = rememberCoverAccent(entry.cover, emblem.accent)
    val tint = rememberLibraryTint(accent.color, SPOTLIGHT_FOCUS)
    Column(
        modifier = modifier
            .height((if (showType) 208.dp else 190.dp).plusFontGrowth(52))
            .entryClickable(entry, containerKey, anchor, press, actions)
            .librarySurface(tint, SpotlightCard, SpotlightGlow)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.weight(1f, fill = false).widthIn(max = if (entry is LibraryEntry.AlbumItem) SpotlightCoverSide / SLEEVE_FRACTION else SpotlightCoverSide)) {
                EntryArt(entry, containerKey, emblem, accent, tint, press)
                // En «Fijado» ya lo dice el título de la sección.
                if (entry.isPinned && !showType) PinnedBadge(Modifier.padding(6.dp))
            }
            if (actions.play != null) {
                ShowcasePlayCircleButton(
                    palette = tint.palette,
                    onClick = { actions.play.invoke(entry) },
                    size = 34.dp,
                    haloProgress = { 0.7f * tint.amount },
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (showType) MediaTypeBadge(stringResource(entry.typeLabel).uppercase(), entry.typeIcon, tint.palette)
            Text(entry.title(), style = LibraryTexts.card, color = tint.palette.titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(entry.subtitle(), style = LibraryTexts.detail, color = tint.palette.subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun LibraryArtistCard(entry: LibraryEntry.ArtistItem, section: String, actions: LibraryEntryActions, modifier: Modifier) {
    val containerKey = rememberScopedContainerKey(null, "bib_${section}_${entry.key}")
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Freeform) }
    val press = rememberLibraryPress()
    ArtistPortrait(
        name = entry.artist.name,
        detail = songsCountText(entry.artist.songCount),
        cover = entry.artwork,
        containerKey = containerKey,
        press = press,
        isPinned = entry.isPinned,
        modifier = modifier.entryClickable(entry, containerKey, anchor, press, actions),
    )
}

/** Artista de la nube de Inicio: la foto redonda sobre el resplandor de su propio color, sin tarjeta. */
@Composable
internal fun ArtistPortrait(
    name: String,
    detail: String?,
    cover: Any?,
    containerKey: String?,
    press: LibraryPress,
    modifier: Modifier,
    isPinned: Boolean = false,
) {
    val emblem = rememberEmblem(name)
    val accent = rememberCoverAccent(cover, emblem.accent)
    val tint = rememberLibraryTint(accent.color, focus = 1f)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .drawWithCache {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = size.width * 0.62f
                    val glow = Brush.radialGradient(0.62f to tint.palette.accentGlow, 1f to Color.Transparent, center = center, radius = radius)
                    val ring = Stroke(2.dp.toPx())
                    val ringColor = tint.palette.accentGlow.copy(alpha = 0.9f)
                    onDrawBehind {
                        drawCircle(glow, radius, center, alpha = tint.amount)
                        if (press.amount > 0f) {
                            drawCircle(ringColor, size.width / 2f - ring.width, center, alpha = press.amount.coerceIn(0f, 1f), style = ring)
                        }
                    }
                }
                .padding(6.dp),
        ) {
            LibraryCover(
                model = cover,
                fallback = emblem,
                containerKey = containerKey,
                cornerRadius = CircleCornerRadius,
                shape = CircleShape,
                sizePx = SPOTLIGHT_COVER_PX,
                onLoaded = accent::onCoverLoaded,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
            if (isPinned) PinnedBadge(Modifier.align(Alignment.BottomEnd))
        }
        Text(
            text = name,
            style = LibraryTexts.row.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            color = tint.palette.titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (!detail.isNullOrBlank()) {
            Text(detail, style = LibraryTexts.detail, color = tint.palette.subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Carpeta: una tarjeta de «Explorar» con las carátulas que guarda. */
@Composable
private fun LibraryFolderCard(entry: LibraryEntry.FolderItem, section: String, actions: LibraryEntryActions, modifier: Modifier) {
    val containerKey = rememberScopedContainerKey(null, "bib_${section}_${entry.key}")
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(FolderCard.radius)) }
    val press = rememberLibraryPress()
    val covers = entry.folder.previewArtworkUris
    val emblem = entry.emblem()
    val accent = rememberCoverAccent(entry.cover, emblem.accent)
    val tint = rememberLibraryTint(accent.color, focus = 0.72f)
    Column(
        modifier = modifier
            .height(132.dp.plusFontGrowth(34))
            .entryClickable(entry, containerKey, anchor, press, actions)
            .containerTransformSource(key = containerKey, cornerRadius = FolderCard.radius, coverModel = null)
            .librarySurface(tint, FolderCard, FolderGlow)
            .padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LibraryIconBadge(Icons.Rounded.Folder, accent.color ?: emblem.accent, size = 36.dp)
                if (entry.isPinned) PinnedBadge()
            }
            if (covers.isNotEmpty()) {
                CoverFan(covers, 54.dp, press, Modifier.padding(top = 2.dp, end = 4.dp), accent::onCoverLoaded)
            }
        }
        CardTexts(entry.title(), entry.subtitle(), tint)
    }
}

@Composable
internal fun CardTexts(title: String, detail: String, tint: LibraryTint, modifier: Modifier = Modifier, titleLines: Int = 1) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = LibraryTexts.row, color = tint.palette.titleColor, maxLines = titleLines, overflow = TextOverflow.Ellipsis)
        if (detail.isNotBlank()) {
            Text(detail, style = LibraryTexts.detail, color = tint.palette.subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Tarjetas apaisadas
// ────────────────────────────────────────────────────────────────────────────

/** Alto de las tarjetas apaisadas: el de «Recientes» y el de las filas de la vista en lista. */
internal enum class LibraryStripSize(val height: Dp, val thumb: Dp) { Mini(99.dp, 72.dp), Compact(76.dp, 56.dp) }

/** Fondo y medidas de la tarjeta pequeña de «Recientes». [modifier] trae ya la pulsación. */
@Composable
internal fun LibraryStrip(
    title: String,
    detail: String,
    tint: LibraryTint,
    size: LibraryStripSize,
    modifier: Modifier,
    trailing: (@Composable () -> Unit)? = null,
    thumb: @Composable (Modifier) -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(size.height.plusFontGrowth(48))
            .librarySurface(tint, LibraryStripCard)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (size == LibraryStripSize.Mini) 10.dp else 12.dp),
    ) {
        thumb(Modifier.size(size.thumb))
        CardTexts(title, detail, tint, Modifier.weight(1f), titleLines = 2)
        trailing?.invoke()
    }
}

/** Elemento en una tarjeta apaisada con su menú a la derecha: las filas de la vista en lista y los fijados pequeños. */
@Composable
internal fun LibraryEntryStrip(
    entry: LibraryEntry,
    section: String,
    actions: LibraryEntryActions,
    size: LibraryStripSize,
    modifier: Modifier = Modifier,
    showPin: Boolean = true,
) {
    val containerKey = rememberScopedContainerKey(null, "bib_${section}_${entry.key}")
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(LibraryStripCard.radius)) }
    val press = rememberLibraryPress()
    val emblem = entry.emblem()
    val accent = rememberCoverAccent(entry.cover, emblem.accent)
    val tint = rememberLibraryTint(accent.color, STRIP_FOCUS)
    LibraryStrip(
        title = entry.title(),
        detail = entry.subtitle(),
        tint = tint,
        size = size,
        modifier = modifier.entryClickable(entry, containerKey, anchor, press, actions),
        trailing = {
            if (showPin && entry.isPinned) PinnedBadge()
            MoreButton(onClick = { anchor.captureAndLaunch { origin -> actions.showMenu(entry, origin) } })
        },
    ) { thumbModifier ->
        val isArtist = entry is LibraryEntry.ArtistItem
        val isFolder = entry is LibraryEntry.FolderItem
        Box {
            LibraryCover(
                model = entry.cover,
                fallback = emblem,
                containerKey = containerKey,
                cornerRadius = if (isArtist) CircleCornerRadius else ThumbRadius,
                shape = if (isArtist) CircleShape else ThumbShape,
                sizePx = THUMB_COVER_PX,
                onLoaded = accent::onCoverLoaded,
                modifier = thumbModifier,
            )
            if (isFolder) {
                Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).size(22.dp).background(PinColor, CircleShape), Alignment.Center) {
                    Icon(Icons.Rounded.Folder, null, Modifier.size(13.dp), Color.White)
                }
            }
        }
    }
}

internal val ThumbShape: Shape = RoundedCornerShape(ThumbRadius)
