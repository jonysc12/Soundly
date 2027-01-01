package com.soundly.ui.componentes

import ui.feice.mochi.theme.MochiTheme
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.repository.MusicRepository
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor

/** Margen lateral del contenido de una hoja; los carruseles lo usan para llegar al borde. */
internal val SheetGutter = 20.dp

private val CompactDetents = listOf(MochiSheetDetent.Medium, MochiSheetDetent.Large)
private val ExpandedDetents = listOf(MochiSheetDetent.Large)
private val PlaylistCardWidth = 136.dp
private val PlaylistCoverShape = RoundedCornerShape(22.dp)
private val OptionCardShape = RoundedCornerShape(22.dp)

/**
 * Hoja inferior única de la app. Se abre sola al entrar en composición, así que basta con
 * `if (visible) SoundlyMochiSheet(...)`; [onDismissRequest] llega cuando la hoja ya terminó de
 * cerrarse, venga de un gesto, del botón o de la función `close` que recibe el contenido.
 *
 * El contenido no lleva margen lateral para que las listas horizontales lleguen al borde: usa
 * [SheetGutter] en lo demás.
 *
 * @param expanded abre a pantalla completa en lugar de a media altura.
 * @param scrollable desactívalo si el contenido trae su propio scroll vertical.
 * @param header sustituye a la cabecera estándar (título y botón de cerrar).
 */
@Composable
fun SoundlyMochiSheet(
    title: String,
    onDismissRequest: () -> Unit,
    expanded: Boolean = false,
    scrollable: Boolean = true,
    color: Color = Color.Unspecified,
    header: (@Composable (close: () -> Unit) -> Unit)? = null,
    content: @Composable ColumnScope.(close: () -> Unit) -> Unit,
) {
    val detents = if (expanded) ExpandedDetents else CompactDetents
    val state = rememberMochiSheetState(detents = detents, initial = detents.first())
    val latestDismiss by rememberUpdatedState(onDismissRequest)
    val close = remember(state) { { state.hide() } }

    LaunchedEffect(state) { state.show() }

    MochiSheet(
        state = state,
        color = color.takeOrElse { MochiTheme.colorScheme.surfaceContainerLow },
        onDismiss = { latestDismiss() },
    ) {
        if (header != null) header(close) else SheetTitleBar(title, close)
        if (scrollable) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                content(close)
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                content(close)
            }
        }
    }
}

@Composable
private fun SheetTitleBar(title: String, onClose: () -> Unit) {
    MochiSheetHeader(
        title = title,
        actions = {
            MochiBarIconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.button_close),
                    tint = MochiContentColor.current,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
    )
}

/** Texto de apoyo bajo el título de una hoja. */
@Composable
internal fun SheetDescription(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(horizontal = SheetGutter),
    )
}

/** Hoja para elegir una playlist en un carrusel horizontal de portadas. */
@Composable
fun PlaylistPickerSheet(
    title: String,
    playlists: List<Playlist>,
    onDismissRequest: () -> Unit,
    onSelect: (Playlist) -> Unit,
    description: String? = null,
    addedLabel: String = stringResource(R.string.playlist_item_already_added),
    isAdded: (Playlist) -> Boolean = { false },
) {
    SoundlyMochiSheet(title = title, onDismissRequest = onDismissRequest) { close ->
        // La hoja sigue visible mientras se cierra: solo cuenta el primer toque.
        var picked by remember { mutableStateOf(false) }

        SheetDescription(
            if (playlists.isEmpty()) stringResource(R.string.menu_no_playlists) else description.orEmpty(),
        )
        if (playlists.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                contentPadding = PaddingValues(horizontal = SheetGutter),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(playlists, key = { it.id }, contentType = { "playlist_card" }) { playlist ->
                    PlaylistCard(
                        playlist = playlist,
                        added = isAdded(playlist),
                        addedLabel = addedLabel,
                        onClick = {
                            if (!picked) {
                                picked = true
                                onSelect(playlist)
                                close()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistCard(
    playlist: Playlist,
    added: Boolean,
    addedLabel: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val cover = remember(context, playlist.artworkUri) {
        ImageRequest.Builder(context)
            .data(playlist.artworkUri ?: R.drawable.playlist_favicon)
            .size(480)
            .crossfade(true)
            .build()
    }

    Column(
        modifier = Modifier
            .width(PlaylistCardWidth)
            .mochiPressDeform(scale = 0.96f)
            .clip(PlaylistCoverShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = added }
            .padding(bottom = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(PlaylistCoverShape)
                .background(colors.surfaceContainerHigh),
        ) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = rememberPlaylistFaviconPainter(),
                error = rememberPlaylistFaviconPainter(),
                modifier = Modifier.fillMaxSize(),
            )
            if (added) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID) {
                stringResource(R.string.liked_songs_title)
            } else {
                playlist.name
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            text = if (added) addedLabel else stringResource(R.string.songs_count, playlist.songCount),
            style = MaterialTheme.typography.bodySmall,
            color = if (added) colors.primary else colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

/** Tarjeta para un carrusel de opciones dentro de una hoja. */
@Composable
internal fun SheetOptionCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    description: String? = null,
    selected: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .mochiPressDeform(scale = 0.97f)
            .clip(OptionCardShape)
            .background(colors.surfaceContainerHigh.copy(alpha = 0.7f))
            .then(if (selected) Modifier.border(1.5.dp, colors.primary, OptionCardShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .size(26.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
        )
        if (description != null) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

/**
 * Lista larga de filas repartida en columnas que se recorren en horizontal, para no obligar a
 * bajar por toda la hoja. Se asoma el borde de la siguiente columna como pista de que hay más.
 */
@Composable
internal fun <T> SheetColumnsRow(
    items: List<T>,
    modifier: Modifier = Modifier,
    rowsPerColumn: Int = 4,
    gutter: Dp = SheetGutter,
    rowSpacing: Dp = 8.dp,
    itemContent: @Composable (index: Int, item: T) -> Unit,
) {
    val columns = remember(items, rowsPerColumn) { items.chunked(rowsPerColumn) }
    val listState = rememberLazyListState()
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = gutter),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        flingBehavior = rememberSnapFlingBehavior(listState),
    ) {
        itemsIndexed(columns, contentType = { _, _ -> "sheet_column" }) { columnIndex, column ->
            Column(
                modifier = Modifier.fillParentMaxWidth(if (columns.size > 1) 0.9f else 1f),
                verticalArrangement = Arrangement.spacedBy(rowSpacing),
            ) {
                column.forEachIndexed { rowIndex, item ->
                    itemContent(columnIndex * rowsPerColumn + rowIndex, item)
                }
            }
        }
    }
}
