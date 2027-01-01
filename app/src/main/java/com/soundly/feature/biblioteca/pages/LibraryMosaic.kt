package com.soundly.feature.biblioteca.pages

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.feature.biblioteca.LIKED_TILES
import com.soundly.feature.biblioteca.LibraryEntry
import com.soundly.feature.biblioteca.LikedPreview
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.feature.library.components.MediaPreviewBacking
import com.soundly.feature.library.components.mediaItemClickable
import com.soundly.ui.componentes.TiltedCoverFade
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.navigation.rememberScopedContainerKey
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonGroup
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.shape.MochiExpressiveShapes
import ui.feice.mochi.theme.LocalContentColor

private val HeroCard = LibraryCardShape(32.dp)
private val HeroGlow = LibraryGlow(x = 0.2f, y = 0.26f, radius = 0.68f)
private val HeroCoverRadius = 24.dp
private val HeroCoverShape: Shape = RoundedCornerShape(HeroCoverRadius)
private val HeroButtonHeight = 38.dp

private val TileCard = LibraryCardShape(24.dp)
private val TileRowCard = LibraryCardShape(20.dp)
private val TileGlow = LibraryGlow(x = 0.16f, y = 0.24f, radius = 0.85f)
private val TileGap = 12.dp

private val SongRadius = 18.dp
private val SongShape: Shape = RoundedCornerShape(SongRadius)
private val SongTilts = floatArrayOf(-8f, 5f, -6f, 8f)
private val SongLifts = arrayOf(14.dp, 0.dp, 16.dp, 4.dp)

/** Acceso rápido bajo «Me gusta», con la tarjeta de «Explorar» de Inicio. */
@Immutable
internal data class LibraryTile(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val accent: Color,
    val supporting: String? = null,
    val entry: LibraryEntry? = null,
    val onClick: () -> Unit,
)

/**
 * Lo primero de la Biblioteca: «Me gusta» con sus últimas canciones y los accesos rápidos debajo.
 * En ventanas anchas van uno al lado del otro.
 */
internal fun LazyListScope.libraryMosaic(
    liked: LibraryEntry.PlaylistItem?,
    likedPreview: LikedPreview,
    isLikedLoading: Boolean,
    tiles: List<LibraryTile>,
    isWide: Boolean,
    actions: LibraryEntryActions,
) {
    item(key = "mosaic", contentType = "mosaic") {
        val showsLiked = liked != null || isLikedLoading
        val modifier = soundlyAnimateItem().fillMaxWidth().padding(start = LibraryEdge, end = LibraryEdge, bottom = 8.dp)
        if (isWide && showsLiked) {
            Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                LikedShowcase(liked, likedPreview, actions, Modifier.weight(1f))
                // Con uno o dos accesos, apilados: lado a lado quedarían altos y vacíos.
                QuickTiles(tiles, columns = if (tiles.size > 2) 2 else 1, actions, Modifier.weight(1f).fillMaxHeight(), fillHeight = true)
            }
        } else {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(TileGap)) {
                if (showsLiked) LikedShowcase(liked, likedPreview, actions, Modifier)
                QuickTiles(tiles, columns = if (isWide) 4 else 2, actions, Modifier.fillMaxWidth())
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Me gusta
// ────────────────────────────────────────────────────────────────────────────

/**
 * La tarjeta de lista con canciones de Inicio. Las últimas que marcaste suenan al tocarlas, con el resto en la cola.
 * Sin [entry] todavía está cargando: ocupa lo mismo, así al llegar los datos nada de lo de abajo se mueve.
 */
@Composable
private fun LikedShowcase(entry: LibraryEntry.PlaylistItem?, preview: LikedPreview, actions: LibraryEntryActions, modifier: Modifier) {
    val containerKey = rememberScopedContainerKey(null, "bib_quick_liked")
    val anchor = remember { MediaMenuAnchor(MediaPreviewBacking.Rounded(HeroCard.radius)) }
    val press = rememberLibraryPress()
    val tint = rememberLibraryTint(LikedAccent, focus = 0.9f)
    val isCompact = LocalWindowInfo.current.containerDpSize.width < 380.dp
    val count = entry?.playlist?.songCount ?: 0
    val hasSongs = entry == null || count > 0
    val clickable = if (entry == null) Modifier else Modifier
        // La tarjeta es grande: con la escala normal se movería demasiado.
        .mochiPressDeform(scale = 0.985f)
        .containerTransformSource(key = containerKey, cornerRadius = HeroCard.radius, coverModel = null)
        .then(anchor.modifier)
        .mediaItemClickable(
            item = entry.source,
            anchor = anchor,
            onClick = {
                markContainerTransformTap(containerKey, null)
                actions.open(entry)
            },
            onMenuAt = { origin -> actions.showMenu(entry, origin) },
            interactionSource = press.source,
        )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(clickable)
            .librarySurface(tint, HeroCard, HeroGlow)
            .padding(if (isCompact) 16.dp else 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Image(
                painter = remember { LibraryEmblemPainter(MochiExpressiveShapes.Heart, LikedAccent) },
                contentDescription = null,
                modifier = Modifier.size(if (isCompact) 80.dp else 96.dp).clip(HeroCoverShape),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = stringResource(R.string.liked_songs_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                    color = tint.palette.titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                HeroDetail(if (entry == null) "" else songsCountText(count), tint)
                if (hasSongs) {
                    HeroDetail(preview.artists, tint)
                    Box(Modifier.padding(top = 8.dp).heightIn(min = HeroButtonHeight)) {
                        if (entry != null) LikedButtons(entry, tint, actions)
                    }
                }
            }
        }
        if (hasSongs) LikedSongs(preview, actions)
    }
}

@Composable
private fun HeroDetail(text: String, tint: LibraryTint) {
    Text(
        text = text,
        style = LibraryTexts.detail.copy(fontSize = 13.sp),
        color = tint.palette.subtitleColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Los botones del grupo se funden entre sí al pulsarlos. */
@Composable
private fun LikedButtons(entry: LibraryEntry, tint: LibraryTint, actions: LibraryEntryActions) {
    if (actions.play == null) return
    val palette = tint.palette
    MochiButtonGroup(spacing = 8.dp) {
        MochiButton(
            onClick = { actions.play.invoke(entry) },
            colors = MochiButtonDefaults.colors().copy(container = palette.playButtonBackground, content = palette.playButtonContent),
            contentPadding = PaddingValues(start = 11.dp, end = 16.dp),
            minHeight = HeroButtonHeight,
        ) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.padding(end = 5.dp).size(20.dp), LocalContentColor.current)
            Text(
                text = stringResource(R.string.library_btn_play),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = LocalContentColor.current,
                maxLines = 1,
            )
        }
        if (actions.shuffle != null) {
            MochiIconButton(
                onClick = { actions.shuffle.invoke(entry) },
                colors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
                    container = palette.badgeBackground.compositeOver(palette.cardBackground),
                    content = palette.badgeContent,
                ),
                size = HeroButtonHeight,
            ) {
                Icon(Icons.Rounded.Shuffle, stringResource(R.string.cd_shuffle), Modifier.size(19.dp), LocalContentColor.current)
            }
        }
    }
}

@Composable
private fun LikedSongs(preview: LikedPreview, actions: LibraryEntryActions) {
    // En una tableta, las carátulas no crecen más que en un teléfono grande.
    Row(Modifier.widthIn(max = 440.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(LIKED_TILES) { index ->
            val song = preview.songs.getOrNull(index)
            if (song != null) LikedSong(song, index, actions) else TiltedCover(index, remember(index) { heartCover(index) })
        }
    }
}

@Composable
private fun RowScope.LikedSong(song: Song, index: Int, actions: LibraryEntryActions) {
    val press = rememberLibraryPress()
    val cover = song.artworkUri
    val clickable = if (actions.playLiked == null) Modifier else Modifier.mediaItemClickable(
        item = song,
        onClick = { actions.playLiked.invoke(song) },
        previewBacking = MediaPreviewBacking.Rounded(SongRadius),
        interactionSource = press.source,
    )
    TiltedSlot(index) {
        Box(
            // Al pulsarla, la carátula se endereza.
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    rotationZ = SongTilts[index] * (1f - press.amount)
                    shape = SongShape
                    clip = true
                    shadowElevation = 10.dp.toPx()
                }
                .background(Color.White.copy(alpha = 0.08f))
                .then(clickable),
        ) {
            LibraryCover(cover, rememberEmblem(song.album), null, SongRadius, SongShape, THUMB_COVER_PX, Modifier.fillMaxSize())
            TiltedCoverFade()
            Text(
                text = song.title,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 13.sp),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 7.dp, vertical = 8.dp),
            )
        }
    }
}

/** Carátula inclinada sin canción: la de [index] en la fila, con [painter] de portada. */
@Composable
internal fun RowScope.TiltedCover(index: Int, painter: Painter) {
    TiltedSlot(index) {
        Image(
            painter = painter,
            contentDescription = null,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer {
                rotationZ = SongTilts[index]
                shape = SongShape
                clip = true
                shadowElevation = 10.dp.toPx()
            },
        )
    }
}

@Composable
private fun RowScope.TiltedSlot(index: Int, content: @Composable () -> Unit) {
    Column(Modifier.weight(1f).padding(top = 4.dp)) {
        Spacer(Modifier.height(SongLifts[index]))
        content()
    }
}

/** Mientras no se sabe qué canciones son: el corazón de la tarjeta en cuatro tonos. */
private fun heartCover(index: Int): Painter = LibraryEmblemPainter(MochiExpressiveShapes.Heart, HeartTones[index], figureAlpha = 0.28f)

private val HeartTones = arrayOf(Color(0xFFB02E52), Color(0xFF8E2A5E), Color(0xFFA53A46), Color(0xFF7A2A55))

// ────────────────────────────────────────────────────────────────────────────
// Accesos rápidos
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun QuickTiles(
    tiles: List<LibraryTile>,
    columns: Int,
    actions: LibraryEntryActions,
    modifier: Modifier,
    fillHeight: Boolean = false,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(TileGap)) {
        tiles.chunked(columns).forEach { row ->
            // Uno suelto ocupa la fila entera, y ahí la tarjeta alta quedaría vacía.
            val isLoose = row.size == 1 && !fillHeight
            Row(
                modifier = Modifier.fillMaxWidth().then(if (fillHeight) Modifier.weight(1f) else Modifier),
                horizontalArrangement = Arrangement.spacedBy(TileGap),
            ) {
                row.forEach { tile ->
                    val height = when {
                        isLoose -> Modifier.height(64.dp.plusFontGrowth(34))
                        fillHeight -> Modifier.fillMaxHeight().heightIn(min = 104.dp)
                        else -> Modifier.height(104.dp.plusFontGrowth(34))
                    }
                    QuickTile(tile, actions, Modifier.weight(1f).then(height), isLoose)
                }
            }
        }
    }
}

@Composable
private fun QuickTile(tile: LibraryTile, actions: LibraryEntryActions, modifier: Modifier, isRow: Boolean) {
    val card = if (isRow) TileRowCard else TileCard
    val entry = tile.entry
    val containerKey = if (entry != null) rememberScopedContainerKey(null, "bib_quick_${tile.id}") else null
    val anchor = remember(card) { MediaMenuAnchor(MediaPreviewBacking.Rounded(card.radius)) }
    val press = rememberLibraryPress()
    val tint = rememberLibraryTint(tile.accent, focus = if (isRow) 0.65f else 0.72f)
    val surface = modifier
        .mochiPressDeform()
        .containerTransformSource(key = containerKey, cornerRadius = card.radius, coverModel = null)
        .then(anchor.modifier)
        .then(
            if (entry != null) {
                Modifier.mediaItemClickable(
                    item = entry.source,
                    anchor = anchor,
                    onClick = {
                        markContainerTransformTap(containerKey, null)
                        tile.onClick()
                    },
                    onMenuAt = { origin -> actions.showMenu(entry, origin) },
                    interactionSource = press.source,
                )
            } else {
                Modifier.clickable(interactionSource = press.source, indication = null, onClick = tile.onClick)
            }
        )
        .librarySurface(tint, card, TileGlow)
        .padding(horizontal = 14.dp, vertical = 12.dp)
    val badge = @Composable {
        LibraryIconBadge(
            icon = tile.icon,
            accent = tile.accent,
            size = if (isRow) 36.dp else 34.dp,
            shape = rememberPressShape(press, MochiExpressiveShapes.Circle, MochiExpressiveShapes.Cookie9Sided),
        )
    }
    if (isRow) {
        Row(surface, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            badge()
            TileTexts(tile, tint, Modifier.weight(1f))
            TileChevron(tint)
        }
    } else {
        Column(surface, verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                badge()
                TileChevron(tint)
            }
            TileTexts(tile, tint, Modifier)
        }
    }
}

@Composable
private fun TileChevron(tint: LibraryTint) {
    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp), tint.palette.subtitleColor.copy(alpha = 0.65f))
}

@Composable
private fun TileTexts(tile: LibraryTile, tint: LibraryTint, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = tile.title,
            style = LibraryTexts.row.copy(fontWeight = FontWeight.Bold),
            color = tint.palette.titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (tile.supporting != null) {
            Text(tile.supporting, style = LibraryTexts.detail, color = tint.palette.subtitleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
