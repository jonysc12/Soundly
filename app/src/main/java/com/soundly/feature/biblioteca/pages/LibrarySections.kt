package com.soundly.feature.biblioteca.pages

import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.feature.biblioteca.LibraryEntry
import com.soundly.feature.biblioteca.LibraryLayout
import com.soundly.ui.componentes.HeaderMode
import com.soundly.ui.componentes.LibraryFilter
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.componentes.MixedAlbumStackedDeck
import com.soundly.ui.componentes.MochiRefreshLazyColumn
import com.soundly.ui.componentes.SoundlyUserHeader
import com.soundly.ui.componentes.soundlyAnimateItem
import com.soundly.ui.navigation.WithContainerSection
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonGroup
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipDefaults
import ui.feice.mochi.basic.MochiChipGroup
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSkeleton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.scroll.MochiScrollTransitions
import ui.feice.mochi.effect.scroll.mochiScrollTransition
import ui.feice.mochi.shape.MochiExpressiveShapes
import ui.feice.mochi.theme.LocalContentColor
import ui.feice.mochi.theme.MochiTheme

private val CellGap = 12.dp
private val StripGap = 10.dp
private val EdgePadding = PaddingValues(horizontal = LibraryEdge)

/** Ancho de las columnas de tarjetas pequeñas. */
private val StripColumnWidth = 248.dp

/** Álbumes que caben en el mazo del resumen; el resto, en «Ver todo». */
private const val DECK_ALBUMS = 12

/** Filas de la cuadrícula que enseña el resumen antes de «Ver todo». */
internal const val OVERVIEW_GRID_ROWS = 2

/** Columnas de tarjetas grandes: dos en un teléfono y más cuando la ventana es ancha. */
@Composable
internal fun rememberLibraryColumns(): Int {
    val width = LocalWindowInfo.current.containerDpSize.width
    return (width / 190.dp).toInt().coerceIn(2, 6)
}

/** Abre una sección completa desde el resumen recordando por dónde iba el usuario. */
internal fun interface LibrarySeeAll {
    fun open(filter: LibraryFilter)
}

/**
 * Estructura común de la Biblioteca online y offline: cabecera, filtros y una sola lista cuyo contenido cambia
 * con el filtro. Al no cruzar dos páginas enteras, cambiar de filtro no compone la Biblioteca dos veces.
 */
@Composable
internal fun LibraryScaffold(
    filter: LibraryFilter?,
    showAlbumsFilter: Boolean,
    showFoldersFilter: Boolean,
    backEnabled: Boolean,
    onFilterSelected: (LibraryFilter?) -> Unit,
    onRefresh: suspend () -> Unit,
    content: LazyListScope.(seeAll: LibrarySeeAll) -> Unit,
) {
    val listState = rememberLazyListState()
    var shownFilter by rememberSaveable { mutableStateOf(filter) }
    var openedFromOverview by rememberSaveable { mutableStateOf(false) }
    var overviewIndex by rememberSaveable { mutableIntStateOf(0) }
    var overviewOffset by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(filter) {
        if (filter == shownFilter) return@LaunchedEffect
        shownFilter = filter
        if (filter == null && openedFromOverview) {
            openedFromOverview = false
            listState.scrollToItem(overviewIndex, overviewOffset)
        } else {
            listState.scrollToItem(0)
        }
    }
    BackHandler(enabled = backEnabled && openedFromOverview && filter != null) { onFilterSelected(null) }

    val seeAll = remember(listState, onFilterSelected) {
        LibrarySeeAll { target ->
            overviewIndex = listState.firstVisibleItemIndex
            overviewOffset = listState.firstVisibleItemScrollOffset
            openedFromOverview = true
            onFilterSelected(target)
        }
    }

    Box(Modifier.fillMaxSize()) {
        MochiRefreshLazyColumn(
            onRefresh = onRefresh,
            listState = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalNavStackHeight.current + 32.dp),
            indicatorModifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 8.dp),
        ) {
            item(key = "header", contentType = "header") {
                LibraryHeader(
                    filter = filter,
                    showAlbumsFilter = showAlbumsFilter,
                    showFoldersFilter = showFoldersFilter,
                    onFilterSelected = onFilterSelected,
                )
            }
            content(seeAll)
        }
        StatusBarFade(listState)
    }
}

/** Funde el contenido con el fondo bajo la barra de estado para que la hora se lea al desplazar. */
@Composable
private fun StatusBarFade(listState: LazyListState) {
    val background = MaterialTheme.colorScheme.background
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val brush = remember(background) {
        Brush.verticalGradient(0f to background.copy(alpha = 0.94f), 0.55f to background.copy(alpha = 0.72f), 1f to background.copy(alpha = 0f))
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(statusBar + 28.dp)
            .graphicsLayer {
                val scrolled = if (listState.firstVisibleItemIndex > 0) Float.MAX_VALUE else listState.firstVisibleItemScrollOffset.toFloat()
                alpha = (scrolled / 48.dp.toPx()).coerceIn(0f, 1f)
            }
            .drawBehind { drawRect(brush) },
    )
}

@Composable
private fun LibraryHeader(
    filter: LibraryFilter?,
    showAlbumsFilter: Boolean,
    showFoldersFilter: Boolean,
    onFilterSelected: (LibraryFilter?) -> Unit,
) {
    // El mismo título que Inicio, al mismo tamaño y a la misma altura: al cambiar de pestaña no se mueve.
    val headerStyle = MaterialTheme.typography.headlineMedium
    val titleStyle = remember(headerStyle) {
        headerStyle.copy(
            fontSize = headerStyle.fontSize.let { if (it.isSpecified) it * HEADER_SCALE else it },
            lineHeight = headerStyle.lineHeight.let { if (it.isSpecified) it * HEADER_SCALE else it },
        )
    }
    Column(Modifier.padding(bottom = 24.dp)) {
        SoundlyUserHeader(
            mode = HeaderMode.BIBLIOTECA,
            useStatusBarsPadding = true,
            // El título ya trae 4 dp de margen propio.
            horizontalPadding = LibraryEdge - 4.dp,
            titleStyle = titleStyle,
        )
        MochiChipGroup(contentPadding = EdgePadding) {
            FilterChip(R.string.home_filter_all, filter == null) { onFilterSelected(null) }
            FilterChip(R.string.filter_playlists, filter == LibraryFilter.PLAYLISTS) {
                onFilterSelected(LibraryFilter.PLAYLISTS)
            }
            if (showAlbumsFilter) {
                FilterChip(R.string.filter_albums, filter == LibraryFilter.ALBUMS) {
                    onFilterSelected(LibraryFilter.ALBUMS)
                }
            }
            FilterChip(R.string.filter_artists, filter == LibraryFilter.ARTISTS) {
                onFilterSelected(LibraryFilter.ARTISTS)
            }
            if (showFoldersFilter) {
                FilterChip(R.string.filter_folders, filter == LibraryFilter.FOLDERS) {
                    onFilterSelected(LibraryFilter.FOLDERS)
                }
            }
        }
    }
}

private const val HEADER_SCALE = 1.1f

/** Chip de Mochi con los grises de los filtros de Inicio: el elegido se aclara, sin saltar a blanco. */
@Composable
private fun FilterChip(label: Int, selected: Boolean, onClick: () -> Unit) {
    val onSurface = MochiTheme.colorScheme.onSurface
    val colors = MochiChipDefaults.colors().copy(
        container = libraryFill(),
        content = onSurface,
        selectedContainer = libraryFill(selected = true),
        selectedContent = onSurface,
    )
    MochiChip(label = stringResource(label), selected = selected, onClick = onClick, modifier = Modifier.height(40.dp), colors = colors)
}

// ────────────────────────────────────────────────────────────────────────────
// Títulos
// ────────────────────────────────────────────────────────────────────────────

internal fun LazyListScope.librarySectionTitle(key: String, title: String, count: Int = 0, onSeeAll: (() -> Unit)? = null) {
    item(key = "title_$key", contentType = "section_title") {
        LibrarySectionTitle(title = title, count = count, onSeeAll = onSeeAll, modifier = soundlyAnimateItem())
    }
}

/** Título de sección. Si lleva a la colección completa, se pulsa entero: es más fácil de acertar que un «Ver todo». */
@Composable
private fun LibrarySectionTitle(title: String, count: Int, onSeeAll: (() -> Unit)?, modifier: Modifier = Modifier) {
    val press = if (onSeeAll != null) rememberLibraryPress() else null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = LibraryEdge, end = LibraryEdge, top = 12.dp, bottom = 2.dp)
            .then(
                if (press != null && onSeeAll != null) {
                    Modifier
                        .mochiPressDeform(scale = 0.98f)
                        .clickable(
                            interactionSource = press.source,
                            indication = null,
                            onClickLabel = stringResource(R.string.button_see_all),
                            onClick = onSeeAll,
                        )
                } else {
                    Modifier
                }
            )
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = sectionTitleStyle(),
            color = MochiTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (press != null) {
            if (count > 0) {
                Text(
                    text = count.toString(),
                    style = MochiTheme.textStyles.subhead,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MochiTheme.colorScheme.onSurfaceVariant,
                // La flecha trae aire a los lados: se compensa para que acabe justo en el margen.
                modifier = Modifier.offset(x = 6.dp).size(22.dp),
            )
        }
    }
}

/** El título de sección de Inicio. */
@Composable
private fun sectionTitleStyle(): TextStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp)

/** Barra de una sección completa: cuántos elementos hay, crear una lista y elegir cuadrícula o lista. */
@Composable
internal fun LibraryCollectionBar(
    countText: String,
    layout: LibraryLayout?,
    onLayoutChange: (LibraryLayout) -> Unit,
    modifier: Modifier = Modifier,
    onCreate: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = LibraryEdge, end = LibraryEdge, bottom = 14.dp)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = countText,
            style = sectionTitleStyle(),
            color = MochiTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (onCreate != null || layout != null) {
            // Los botones del grupo se funden entre sí al pulsarlos.
            MochiButtonGroup(modifier = Modifier.padding(start = 12.dp), spacing = 6.dp) {
                if (onCreate != null) {
                    BarButton(Icons.Rounded.Add, R.string.online_create_playlist_btn, isSelected = false, onClick = onCreate)
                }
                if (layout != null) {
                    BarButton(Icons.Rounded.GridView, R.string.library_layout_grid, layout == LibraryLayout.GRID) {
                        onLayoutChange(LibraryLayout.GRID)
                    }
                    BarButton(Icons.AutoMirrored.Rounded.ViewList, R.string.library_layout_list, layout == LibraryLayout.LIST) {
                        onLayoutChange(LibraryLayout.LIST)
                    }
                }
            }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, description: Int, isSelected: Boolean, onClick: () -> Unit) {
    MochiIconButton(
        onClick = onClick,
        style = MochiButtonStyle.Tonal,
        colors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
            container = libraryFill(isSelected),
            content = MochiTheme.colorScheme.onSurface,
        ),
        size = 42.dp,
        modifier = Modifier.semantics { selected = isSelected },
    ) {
        Icon(icon, stringResource(description), Modifier.size(21.dp), LocalContentColor.current)
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Cuadrículas, listas y tiras
// ────────────────────────────────────────────────────────────────────────────

/** Reparte [count] celdas en filas de la lista principal, así solo se componen las que se ven. */
internal fun LazyListScope.libraryGrid(
    key: String,
    count: Int,
    columns: Int,
    cellKey: (Int) -> String,
    rowGap: Dp = CellGap,
    cell: @Composable (index: Int, modifier: Modifier) -> Unit,
) {
    val rows = (count + columns - 1) / columns
    items(
        count = rows,
        key = { row -> "$key:${cellKey(row * columns)}" },
        contentType = { "grid_$key" },
    ) { row ->
        val first = row * columns
        val last = minOf(first + columns, count)
        Row(
            modifier = soundlyAnimateItem()
                .fillMaxWidth()
                .padding(start = LibraryEdge, end = LibraryEdge, bottom = if (row == rows - 1) 4.dp else rowGap),
            horizontalArrangement = Arrangement.spacedBy(CellGap),
        ) {
            for (index in first until last) {
                cell(index, Modifier.weight(1f))
            }
            repeat(columns - (last - first)) { Spacer(Modifier.weight(1f)) }
        }
    }
}

internal fun LazyListScope.libraryEntries(
    section: String,
    entries: List<LibraryEntry>,
    layout: LibraryLayout,
    columns: Int,
    actions: LibraryEntryActions,
) {
    when (layout) {
        LibraryLayout.GRID -> libraryGrid(
            key = section,
            count = entries.size,
            columns = columns,
            cellKey = { entries[it].key },
            // Los artistas no llevan tarjeta: necesitan más aire entre filas.
            rowGap = if (entries.firstOrNull() is LibraryEntry.ArtistItem) 20.dp else CellGap,
        ) { index, modifier ->
            LibraryEntryCard(entry = entries[index], section = section, actions = actions, modifier = modifier)
        }

        LibraryLayout.LIST -> items(
            items = entries,
            key = { entry -> "$section:${entry.key}" },
            contentType = { "row_$section" },
        ) { entry ->
            LibraryEntryStrip(
                entry = entry,
                section = section,
                actions = actions,
                size = LibraryStripSize.Compact,
                modifier = soundlyAnimateItem().padding(start = LibraryEdge, end = LibraryEdge, bottom = 8.dp),
            )
        }
    }
}

/**
 * Fijados con el orden de «Recientes» en Inicio: el primero, destacado, y los demás en columnas de dos.
 * Con uno o dos no hay tira: llenan el ancho.
 */
internal fun LazyListScope.libraryPinned(title: String, entries: List<LibraryEntry>, columns: Int, actions: LibraryEntryActions) {
    if (entries.isEmpty()) return
    librarySectionTitle(key = "pinned", title = title)
    item(key = "pinned", contentType = "pinned") {
        val modifier = soundlyAnimateItem()
        when {
            entries.size == 1 && columns <= 3 -> LibraryEntryStrip(
                entry = entries.first(),
                section = "pinned",
                actions = actions,
                size = LibraryStripSize.Mini,
                modifier = modifier.padding(horizontal = LibraryEdge),
                showPin = false,
            )

            entries.size == 2 && columns <= 3 -> Row(modifier.padding(horizontal = LibraryEdge), Arrangement.spacedBy(CellGap)) {
                entries.forEach { entry -> LibrarySpotlight(entry, "pinned", actions, Modifier.weight(1f), showType = true) }
            }

            else -> {
                val groups = remember(entries) { listOf(entries.take(1)) + entries.drop(1).chunked(2) }
                LibraryLazyRow(groups, itemKey = { it.first().key }, contentType = { it.size }, modifier = modifier) { group ->
                    if (group.size == 1) {
                        LibrarySpotlight(group.first(), "pinned", actions, Modifier.width(LibrarySpotlightWidth), showType = true)
                    } else {
                        LibraryStripColumn {
                            group.forEach { LibraryEntryStrip(it, "pinned", actions, LibraryStripSize.Mini, showPin = false) }
                        }
                    }
                }
            }
        }
    }
}

/** Columna de tarjetas pequeñas, tan alta como una destacada. */
@Composable
private fun LibraryStripColumn(modifier: Modifier = Modifier.width(StripColumnWidth), content: @Composable () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(StripGap)) { content() }
}

internal fun <T> LazyListScope.libraryCarousel(
    key: String,
    title: String,
    items: List<T>,
    itemKey: (T) -> Any,
    onSeeAll: (() -> Unit)? = null,
    itemContent: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) return
    librarySectionTitle(key = key, title = title, count = items.size, onSeeAll = onSeeAll)
    item(key = "carousel_$key", contentType = "carousel_$key") {
        LibraryLazyRow(items, itemKey, contentType = { key }, soundlyAnimateItem(), itemContent)
    }
}

/** Tarjetas pequeñas en columnas de dos, como en «Recientes». Con una o dos llenan el ancho. */
internal fun <T> LazyListScope.libraryStripCarousel(
    key: String,
    title: String,
    items: List<T>,
    itemKey: (T) -> Any,
    columns: Int,
    itemContent: @Composable (T, Modifier) -> Unit,
) {
    if (items.isEmpty()) return
    librarySectionTitle(key = key, title = title)
    item(key = "carousel_$key", contentType = "carousel_$key") {
        val modifier = soundlyAnimateItem()
        if (items.size <= 2 && columns <= 3) {
            LibraryStripColumn(modifier.padding(horizontal = LibraryEdge)) { items.forEach { itemContent(it, Modifier) } }
        } else {
            val groups = remember(items) { items.chunked(2) }
            LibraryLazyRow(groups, itemKey = { itemKey(it.first()) }, contentType = { key }, modifier) { group ->
                LibraryStripColumn { group.forEach { itemContent(it, Modifier) } }
            }
        }
    }
}

/** La tira de Inicio: al soltarla, una tarjeta queda siempre alineada con el margen. */
@Composable
private fun <T> LibraryLazyRow(
    items: List<T>,
    itemKey: (T) -> Any,
    contentType: (T) -> Any,
    modifier: Modifier,
    itemContent: @Composable (T) -> Unit,
) {
    val listState = rememberLazyListState()
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        state = listState,
        contentPadding = EdgePadding,
        horizontalArrangement = Arrangement.spacedBy(CellGap),
        flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Start),
    ) {
        items(items = items, key = itemKey, contentType = contentType) { item ->
            // Las tarjetas se recogen al salir por los lados.
            Box(soundlyAnimateItem().mochiScrollTransition(Orientation.Horizontal, transition = CarouselTransition)) {
                itemContent(item)
            }
        }
    }
}

private val CarouselTransition = MochiScrollTransitions.carousel()

/** El mazo de álbumes de Inicio con los del dispositivo: la tarjeta abre el álbum y su botón lo reproduce. */
internal fun LazyListScope.libraryAlbumDeck(title: String, albums: List<LibraryEntry>, actions: LibraryEntryActions, onSeeAll: () -> Unit) {
    if (albums.isEmpty()) return
    librarySectionTitle(key = "todo_albums", title = title, count = albums.size, onSeeAll = onSeeAll)
    item(key = "deck_albums", contentType = "deck") {
        val unknownArtist = stringResource(R.string.unknown_artist)
        val shown = remember(albums, unknownArtist) {
            albums.take(DECK_ALBUMS).filterIsInstance<LibraryEntry.AlbumItem>().associateBy { it.toDeckItem(unknownArtist) }
        }
        val play = actions.play
        Box(soundlyAnimateItem()) {
            WithContainerSection("bib_deck") {
                MixedAlbumStackedDeck(
                    albums = remember(shown) { shown.keys.toImmutableList() },
                    viewModel = null,
                    onItemClick = { shown[it]?.let(actions.open) },
                    sectionKey = "bib_deck",
                    onPlayItem = if (play != null) ({ item -> shown[item]?.let(play) }) else null,
                    onMenuAt = { item, origin -> shown[item]?.let { actions.showMenu(it, origin) } },
                    nextLabel = stringResource(R.string.cd_next),
                )
            }
        }
    }
}

private fun LibraryEntry.AlbumItem.toDeckItem(unknownArtist: String) = CloudHomeItem(
    id = "local_album:${album.id}",
    title = album.name,
    subtitle = album.artist.takeUnless { it == MediaStore.UNKNOWN_STRING } ?: unknownArtist,
    thumbnailUrl = artwork.toString(),
    type = ResultType.ALBUM,
)

// ────────────────────────────────────────────────────────────────────────────
// Carga
// ────────────────────────────────────────────────────────────────────────────

/** Lo que se está cargando: su hueco tiene la forma de la tarjeta que llegará. */
internal enum class LibrarySkeletonKind(val height: Dp, val width: Dp) {
    Spotlight(190.dp, LibrarySpotlightWidth),
    Folder(132.dp, LibraryFolderWidth),
    Portrait(150.dp, LibraryArtistWidth),
    Square(200.dp, LibrarySquareWidth),
    Strip(76.dp, StripColumnWidth),
}

internal fun LazyListScope.librarySkeleton(kind: LibrarySkeletonKind, columns: Int, rows: Int = 2, topPadding: Dp = 0.dp) {
    item(key = "skeleton", contentType = "skeleton") {
        LibrarySkeleton(kind, columns, rows, soundlyAnimateItem().padding(start = LibraryEdge, end = LibraryEdge, top = topPadding))
    }
}

internal fun LazyListScope.libraryCarouselSkeleton(key: String, title: String, kind: LibrarySkeletonKind) {
    librarySectionTitle(key = key, title = title)
    item(key = "carousel_skeleton_$key", contentType = "carousel_skeleton") {
        // Sin margen derecho: la tira sigue más allá de la pantalla.
        LibrarySkeleton(kind, columns = 0, rows = 1, soundlyAnimateItem().padding(start = LibraryEdge))
    }
}

/** Con [columns] a 0, una tira. Un solo brillo de Mochi para todas las piezas, y parado si la página no está a la vista. */
@Composable
private fun LibrarySkeleton(kind: LibrarySkeletonKind, columns: Int, rows: Int, modifier: Modifier) {
    val pieces = remember(kind, columns, rows) { SkeletonShape(kind, columns, rows, SkeletonShape.Part.Pieces) }
    val cards = remember(kind, columns, rows) { SkeletonShape(kind, columns, rows, SkeletonShape.Part.Cards) }
    val cardColor = rememberLibraryTint(accent = null, focus = STRIP_FOCUS).neutral.cardBackground
    val box = modifier
        .fillMaxWidth()
        .height(kind.height * rows + CellGap * (rows - 1))
        .background(cardColor, cards)
    if (LocalDetailHeaderHostActive.current) {
        MochiSkeleton(loading = true, shape = pieces, color = libraryFill(), modifier = box) { Spacer(Modifier.fillMaxSize()) }
    } else {
        Spacer(box.background(libraryFill(), pieces))
    }
}

private class SkeletonShape(
    private val kind: LibrarySkeletonKind,
    private val columns: Int,
    private val rows: Int,
    private val part: Part,
) : Shape {
    enum class Part { Cards, Pieces }

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val gap = CellGap.toPx()
        val height = kind.height.toPx()
        val width = if (columns > 0) (size.width - gap * (columns - 1)) / columns else kind.width.toPx()
        val count = if (columns > 0) columns else (size.width / (width + gap)).toInt() + 1
        val path = Path()
        for (row in 0 until rows) for (column in 0 until count) {
            val card = Rect(Offset(column * (width + gap), row * (height + gap)), Size(width, height))
            if (part == Part.Cards) path.addCard(card, this) else path.addPieces(card, this)
        }
        Outline.Generic(path)
    }

    private fun Path.addCard(card: Rect, density: Density) = with(density) {
        when (kind) {
            LibrarySkeletonKind.Spotlight -> addPiece(card, 26.dp.toPx())
            LibrarySkeletonKind.Folder -> addPiece(card, 24.dp.toPx())
            LibrarySkeletonKind.Strip -> addPiece(card, LibraryStripCard.radius.toPx())
            LibrarySkeletonKind.Portrait, LibrarySkeletonKind.Square -> Unit
        }
    }

    private fun Path.addPieces(card: Rect, density: Density) = with(density) {
        val pad = 14.dp.toPx()
        fun piece(left: Float, top: Float, width: Float, height: Float, radius: Float) =
            addPiece(Rect(Offset(card.left + left, card.top + top), Size(width, height)), radius)

        /** Dos líneas de texto: el nombre y el detalle. */
        fun lines(left: Float, top: Float, width: Float) {
            piece(left, top, width * 0.72f, 12.dp.toPx(), 6.dp.toPx())
            piece(left, top + 20.dp.toPx(), width * 0.46f, 10.dp.toPx(), 5.dp.toPx())
        }
        when (kind) {
            LibrarySkeletonKind.Spotlight -> {
                val button = 34.dp.toPx()
                val cover = minOf(92.dp.toPx(), card.width - pad * 2 - button - 8.dp.toPx())
                piece(pad, pad, cover, cover, 16.dp.toPx())
                piece(card.width - pad - button, pad + 4.dp.toPx(), button, button, button / 2f)
                lines(pad, card.height - pad - 34.dp.toPx(), card.width - pad * 2)
            }
            LibrarySkeletonKind.Folder -> {
                val badge = 36.dp.toPx()
                piece(pad, pad, badge, badge, badge / 2f)
                piece(card.width - pad - 58.dp.toPx(), pad, 54.dp.toPx(), 54.dp.toPx(), 12.dp.toPx())
                lines(pad, card.height - pad - 32.dp.toPx(), card.width - pad * 2)
            }
            LibrarySkeletonKind.Portrait -> {
                val photo = card.width - 12.dp.toPx()
                piece(6.dp.toPx(), 6.dp.toPx(), photo, photo, photo / 2f)
                val line = card.width * 0.62f
                piece((card.width - line) / 2f, card.width + 8.dp.toPx(), line, 12.dp.toPx(), 6.dp.toPx())
            }
            LibrarySkeletonKind.Square -> {
                piece(0f, 0f, card.width, card.width, 24.dp.toPx())
                lines(0f, card.width + 12.dp.toPx(), card.width)
            }
            LibrarySkeletonKind.Strip -> {
                val thumb = 56.dp.toPx()
                val inset = 10.dp.toPx()
                piece(inset, inset, thumb, thumb, ThumbRadius.toPx())
                lines(inset + thumb + 12.dp.toPx(), 22.dp.toPx(), card.width - thumb - inset * 3 - 12.dp.toPx())
            }
        }
    }

    private fun Path.addPiece(rect: Rect, radius: Float) = addRoundRect(RoundRect(rect, CornerRadius(radius)))
}

// ────────────────────────────────────────────────────────────────────────────
// Vacío
// ────────────────────────────────────────────────────────────────────────────

@Composable
internal fun LibraryEmptyState(title: String, message: String, modifier: Modifier = Modifier, onCreate: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(top = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val covers = remember { EmptyCovers.map { (shape, accent) -> LibraryEmblemPainter(shape, accent) } }
        Row(Modifier.width(300.dp).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            covers.forEachIndexed { index, cover -> TiltedCover(index, cover) }
        }
        MochiEmptyState(
            title = title,
            message = message,
            action = if (onCreate != null) ({ CreateButton(onCreate) }) else null,
        )
    }
}

/** Las canciones inclinadas de «Me gusta», todavía sin canciones. */
private val EmptyCovers = with(MochiExpressiveShapes) {
    listOf(Flower to CreateAccent, Heart to LikedAccent, Sunny to FoldersAccent, Clover4Leaf to DownloadsAccent)
}

@Composable
private fun CreateButton(onClick: () -> Unit) {
    MochiButton(onClick = onClick) {
        Icon(Icons.Rounded.Add, null, Modifier.padding(end = 8.dp).size(20.dp), LocalContentColor.current)
        Text(stringResource(R.string.online_create_playlist_btn), color = LocalContentColor.current, maxLines = 1)
    }
}
