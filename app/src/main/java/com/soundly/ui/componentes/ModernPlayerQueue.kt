package com.soundly.ui.componentes

import android.content.ContentUris
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.player.QueueTier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.rememberMochiSheetState
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Motor **Next Songs** estilo BitChord para el reproductor **Moderno** (vertical y horizontal)
 * y utilidades compartidas de partición de cola (`splitQueue`, `QueueTracks`, `QueueSection`).
 *
 * - Cabecera fija ("A continuación" / "Seleccionar") alineada al borde exacto de la carátula y barra de progreso.
 * - Sangrado horizontal (`bleedHorizontally`) en vertical para evitar doble padding y permitir gestos de borde a borde.
 * - Secciones: **Reproducidas anteriormente** (sobre el ancla inicial), **Siguiente en la cola** (+ Limpiar y Añadir todo),
 *   **Siguiente de <origen>** (+ Añadir todo) y **Reproducción automática** (+ Añadir todo).
 * - Deslizar a la izquierda para quitar, a la derecha para "Siguiente en la cola", arrastre preciso por asa
 *   limitado a cada sección con auto-scroll, multiselección atómica y Deshacer flotante con auto-cierre.
 */

internal fun modernKeepScrollInList(listState: LazyListState) = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = available

    override suspend fun onPreFling(available: Velocity): Velocity =
        if (available.y > 0f && !listState.canScrollBackward) available else Velocity.Zero

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
}

/** Sección a la que pertenece un renglón reordenable de la cola. */
enum class QueueSection {
    USER,
    CONTEXT,
    AUTOPLAY,
}

/** Una pista dentro de la cola y su posición exacta en el timeline del reproductor. */
data class QueueTrack(
    val song: Song,
    val timelineIndex: Int,
    val key: String,
    val section: QueueSection? = null,
)

/**
 * La cola dividida exactamente como BitChord (`splitQueue`):
 * - [history]: pistas anteriores a [currentIndex] (arriba del ancla inicial).
 * - [user]: pistas encoladas manualmente por delante (`QueueTier.USER_QUEUE`).
 * - [context]: pistas del álbum/playlist/contexto actual (`QueueTier.CONTEXT`).
 * - [autoplay]: pistas de radio/similares (`QueueTier.AUTOPLAY`).
 */
data class QueueTracks(
    val history: List<QueueTrack>,
    val user: List<QueueTrack>,
    val context: List<QueueTrack>,
    val autoplay: List<QueueTrack>,
) {
    val rows: List<QueueTrack> get() = history + user + context + autoplay
    val upcomingCount: Int get() = user.size + context.size + autoplay.size
    val isEmpty: Boolean get() = history.isEmpty() && upcomingCount == 0

    operator fun get(section: QueueSection): List<QueueTrack> = when (section) {
        QueueSection.USER -> user
        QueueSection.CONTEXT -> context
        QueueSection.AUTOPLAY -> autoplay
    }

    /** Primer índice visible en el `LazyColumn` para arrancar en lo próximo (ocultando el historial arriba). */
    fun firstUpcomingItemIndex(hasTopToolbar: Boolean = false): Int {
        var idx = if (hasTopToolbar) 1 else 0
        if (history.isNotEmpty()) {
            idx += 1 + history.size // cabecera "Reproducidas anteriormente" + filas
        }
        return idx
    }

    companion object {
        val EMPTY = QueueTracks(emptyList(), emptyList(), emptyList(), emptyList())
    }
}

/**
 * Divide el timeline plano + niveles en las cuatro secciones de BitChord,
 * generando claves estables por ocurrencia de cada canción dentro de cada sección.
 */
fun splitQueue(
    queue: List<Song>,
    tiers: List<QueueTier>,
    currentIndex: Int,
): QueueTracks {
    if (queue.isEmpty()) return QueueTracks.EMPTY
    val safeCurrent = currentIndex.coerceIn(-1, queue.lastIndex)
    val seen = HashMap<String, Int>()
    fun makeTrack(index: Int, prefix: String, section: QueueSection?): QueueTrack {
        val song = queue[index]
        val base = "$prefix:${song.id}"
        val n = (seen[base] ?: 0) + 1
        seen[base] = n
        return QueueTrack(
            song = song,
            timelineIndex = index,
            key = "$base#$n",
            section = section,
        )
    }

    val history = ArrayList<QueueTrack>()
    val user = ArrayList<QueueTrack>()
    val context = ArrayList<QueueTrack>()
    val autoplay = ArrayList<QueueTrack>()

    for (i in queue.indices) {
        when {
            i < safeCurrent -> history.add(makeTrack(i, "h", null))
            i == safeCurrent -> Unit // La canción actual vive en la cabecera del reproductor.
            else -> when (tiers.getOrNull(i) ?: QueueTier.CONTEXT) {
                QueueTier.USER_QUEUE -> user.add(makeTrack(i, "u", QueueSection.USER))
                QueueTier.CONTEXT -> context.add(makeTrack(i, "c", QueueSection.CONTEXT))
                QueueTier.AUTOPLAY -> autoplay.add(makeTrack(i, "a", QueueSection.AUTOPLAY))
            }
        }
    }
    return QueueTracks(history = history, user = user, context = context, autoplay = autoplay)
}

/** Estado de multiselección de la cola (vive fuera de las filas lazy para sobrevivir al scroll). */
class QueueSelectionState {
    var active by mutableStateOf(false)
        private set
    private var keys by mutableStateOf(emptySet<String>())

    fun start(initialTrack: QueueTrack? = null) {
        active = true
        keys = if (initialTrack != null) setOf(initialTrack.key) else emptySet()
    }

    fun isSelected(track: QueueTrack): Boolean = track.key in keys

    fun selected(rows: List<QueueTrack>): List<QueueTrack> = rows.filter(::isSelected)

    fun selectedCount(rows: List<QueueTrack>): Int = rows.count(::isSelected)

    fun toggle(track: QueueTrack) {
        keys = if (track.key in keys) keys - track.key else keys + track.key
    }

    fun selectAll(rows: List<QueueTrack>) {
        keys = rows.mapTo(HashSet()) { it.key }
    }

    fun retain(rows: List<QueueTrack>) {
        if (!active) return
        val valid = rows.mapTo(HashSet()) { it.key }
        keys = keys.intersect(valid)
        if (valid.isEmpty()) active = false
    }

    fun clear() {
        active = false
        keys = emptySet()
    }
}

private enum class QueueSwipeAction { REMOVE, QUEUE }

/**
 * Movimiento solo de posición (sin fade-in/fade-out), fiel a BitChord:
 * al tener fondo transparente, un fade-out dibujaría la canción saliente encima
 * de la que ocupa su sitio.
 */
private val QUEUE_ROW_MOTION = tween<IntOffset>(durationMillis = 200, easing = FastOutSlowInEasing)

private fun LazyItemScope.queueMotion(base: Modifier = Modifier): Modifier =
    base.animateItem(
        fadeInSpec = null,
        placementSpec = QUEUE_ROW_MOTION,
        fadeOutSpec = null,
    )

@Composable
internal fun InlineQueue(
    queue: List<Song>,
    currentIndex: Int,
    tiers: List<QueueTier>,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    queueSourceTitle: String? = null,
    autoplayEnabled: Boolean = true,
    onToggleAutoplay: (() -> Unit)? = null,
    onQueueTrack: ((Int, Boolean) -> Unit)? = null,
    onQueueTracks: ((List<Int>, Boolean) -> Unit)? = null,
    onRemoveMultiple: ((List<Int>) -> Unit)? = null,
    canUndo: Boolean = false,
    onUndo: (() -> Unit)? = null,
    onDismissUndo: (() -> Unit)? = null,
    userPlaylists: List<Playlist> = emptyList(),
    onAddSongsToPlaylist: ((String, List<Song>) -> Unit)? = null,
    selection: QueueSelectionState = remember { QueueSelectionState() },
    showToolbar: Boolean = true,
    gesturesEnabled: Boolean = true,
    /**
     * true cuando el contenedor padre YA aplica `.padding(horizontal = gutter)` (Modern Portrait),
     * de modo que la cabecera queda alineada al padre y el `LazyColumn` sangra de borde a borde
     * sin duplicar márgenes. false en Landscape donde el panel ocupa el ancho completo.
     */
    bleedParentGutter: Boolean = true,
    contentColor: Color = Color.White,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    surfaceColor: Color = Color(0xFF282828),
    gutter: Dp = PLAYER_GUTTER,
    bottomPadding: Dp = 8.dp,
    onScrollStateChange: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val tracks = remember(queue, tiers, currentIndex) {
        splitQueue(queue, tiers, currentIndex)
    }
    val allRows = remember(tracks) { tracks.rows }
    LaunchedEffect(allRows) {
        selection.retain(allRows)
    }

    val initialAnchor = remember {
        tracks.firstUpcomingItemIndex(hasTopToolbar = false)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialAnchor)
    var footerOverlayHeight by remember { mutableStateOf(0.dp) }

    val drag = rememberQueueDrag(
        listState = listState,
        tracks = tracks,
        onMove = onMove,
        haptics = haptics,
    )

    // Cancelar cualquier arrastre activo si cambia el modo selección o se oculta el panel.
    LaunchedEffect(selection.active, gesturesEnabled) {
        if (selection.active || !gesturesEnabled) {
            drag.cancelActive()
        }
        if (!gesturesEnabled && selection.active) {
            selection.clear()
        }
    }

    // Re-anclar suavemente al cambiar de pista actual solo si el usuario no está arrastrando ni seleccionando.
    var anchoredSongId by remember { mutableStateOf(queue.getOrNull(currentIndex)?.id) }
    val currentSongId = queue.getOrNull(currentIndex)?.id
    LaunchedEffect(currentSongId, tracks.history.size) {
        if (currentSongId != anchoredSongId) {
            anchoredSongId = currentSongId
            if (drag.held == null && !selection.active) {
                val target = tracks.firstUpcomingItemIndex(hasTopToolbar = false)
                if (listState.firstVisibleItemIndex != target || listState.firstVisibleItemScrollOffset != 0) {
                    runCatching { listState.scrollToItem(target) }
                }
            }
        }
    }

    var playlistPickerSongs by remember { mutableStateOf<List<Song>?>(null) }

    LaunchedEffect(listState.isScrollInProgress) {
        onScrollStateChange?.invoke(listState.isScrollInProgress)
    }

    val topFade = 12.dp
    val bottomFade = 20.dp
    val sectionTitleStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val headerHorizontalPad = if (bleedParentGutter) 0.dp else gutter

    Column(modifier = modifier.fillMaxSize()) {
        // Cabecera fija arriba del LazyColumn (nunca queda escondida por el historial y alinea 1:1 con el header)
        if (showToolbar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = headerHorizontalPad)
                    .padding(top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selection.active) {
                    val count = selection.selectedCount(allRows)
                    val allSelected = allRows.isNotEmpty() && count == allRows.size
                    Text(
                        text = stringResource(R.string.queue_selected_count, count),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.queue_select_all),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (allSelected) contentColor.copy(alpha = 0.45f) else contentColor.copy(alpha = 0.85f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(enabled = allRows.isNotEmpty()) {
                                if (allSelected) selection.start(null) else selection.selectAll(allRows)
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { selection.clear() },
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.queue_done),
                            tint = contentColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.queue_playing_next),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (allRows.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.queue_select),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = contentColor.copy(alpha = 0.76f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { selection.start(null) }
                                .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                        )
                    }
                }
            }
        }

        // Contenedor de la lista: sangra hasta los bordes del viewport en vertical para cero doble margen
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(if (bleedParentGutter) Modifier.bleedHorizontally(gutter) else Modifier),
        ) {
            val keepScroll = remember(listState) { modernKeepScrollInList(listState) }
            val nextInQueueTitle = stringResource(R.string.queue_next_in_queue)
            val contextSectionTitle = if (!queueSourceTitle.isNullOrBlank()) {
                stringResource(R.string.queue_next_from, queueSourceTitle)
            } else {
                stringResource(R.string.queue_next_songs)
            }

            val hasHistory = tracks.history.isNotEmpty()
            val hasUser = tracks.user.isNotEmpty()
            val hasContext = tracks.context.isNotEmpty()

            LazyColumn(
                state = listState,
                userScrollEnabled = drag.held == null,
                contentPadding = PaddingValues(
                    start = gutter,
                    end = gutter,
                    top = 4.dp,
                    bottom = bottomPadding + footerOverlayHeight,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(keepScroll)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val topPx = topFade.toPx().coerceAtMost(size.height / 6f)
                        val bottomPx = bottomFade.toPx().coerceAtMost(size.height / 5f)
                        if (topPx > 0f) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    1f to Color.Black,
                                    startY = 0f,
                                    endY = topPx,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        if (bottomPx > 0f) {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Black,
                                    1f to Color.Transparent,
                                    startY = size.height - bottomPx,
                                    endY = size.height,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
            ) {
                // 1. Reproducidas anteriormente (arriba del ancla inicial)
                if (hasHistory) {
                    item(key = "heading:history", contentType = "heading") {
                        QueueHeading(
                            title = stringResource(R.string.queue_previously_played),
                            contentColor = contentColor,
                            modifier = queueMotion()
                                .padding(top = 6.dp, bottom = 4.dp),
                        )
                    }
                    items(
                        items = tracks.history,
                        key = { it.key },
                        contentType = { "row_history" },
                    ) { track ->
                        QueueTrackItem(
                            track = track,
                            drag = drag,
                            selection = selection,
                            gesturesEnabled = gesturesEnabled && !selection.active && drag.held == null,
                            draggable = false,
                            canSwipeRemove = true,
                            canSwipeQueue = onQueueTrack != null || onQueueTracks != null,
                            contentColor = contentColor,
                            accentColor = accentColor,
                            dimmed = true,
                            onTap = {
                                if (selection.active) selection.toggle(track)
                                else onJumpTo(track.timelineIndex)
                            },
                            onLongPress = {
                                if (!selection.active) selection.start(track)
                            },
                            onSwipeRemove = {
                                onRemove(track.timelineIndex)
                                true
                            },
                            onSwipeQueue = {
                                if (onQueueTrack != null) {
                                    onQueueTrack(track.timelineIndex, true)
                                    true
                                } else if (onQueueTracks != null) {
                                    onQueueTracks(listOf(track.timelineIndex), true)
                                    true
                                } else false
                            },
                            modifier = queueMotion(),
                        )
                    }
                }

                // 2. Siguiente en la cola (manual: USER_QUEUE)
                if (hasUser) {
                    queueSection(
                        id = "user",
                        section = QueueSection.USER,
                        title = nextInQueueTitle,
                        rows = tracks.user,
                        isFirstVisibleUpcoming = !hasHistory,
                        drag = drag,
                        selection = selection,
                        gesturesEnabled = gesturesEnabled,
                        contentColor = contentColor,
                        accentColor = accentColor,
                        surfaceColor = surfaceColor,
                        onTap = { track ->
                            if (selection.active) selection.toggle(track)
                            else onJumpTo(track.timelineIndex)
                        },
                        onRemove = onRemove,
                        onQueueTrack = onQueueTrack ?: onQueueTracks?.let { fn -> { idx, next -> fn(listOf(idx), next) } },
                        headingTrailing = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (onAddSongsToPlaylist != null && userPlaylists.isNotEmpty()) {
                                    QueueAddAllButton(
                                        locked = selection.active,
                                        contentColor = contentColor,
                                        surfaceColor = surfaceColor,
                                        onClick = { playlistPickerSongs = tracks.user.map { it.song } },
                                    )
                                }
                                QueueClearButton(
                                    style = sectionTitleStyle,
                                    locked = selection.active,
                                    contentColor = contentColor,
                                    onClear = onClear,
                                )
                            }
                        },
                    )
                }

                // 3. Siguiente de <origen> (CONTEXT)
                if (hasContext) {
                    queueSection(
                        id = "context",
                        section = QueueSection.CONTEXT,
                        title = contextSectionTitle,
                        rows = tracks.context,
                        isFirstVisibleUpcoming = !hasHistory && !hasUser,
                        drag = drag,
                        selection = selection,
                        gesturesEnabled = gesturesEnabled,
                        contentColor = contentColor,
                        accentColor = accentColor,
                        surfaceColor = surfaceColor,
                        onTap = { track ->
                            if (selection.active) selection.toggle(track)
                            else onJumpTo(track.timelineIndex)
                        },
                        onRemove = onRemove,
                        onQueueTrack = onQueueTrack ?: onQueueTracks?.let { fn -> { idx, next -> fn(listOf(idx), next) } },
                        headingTrailing = {
                            if (onAddSongsToPlaylist != null && userPlaylists.isNotEmpty()) {
                                QueueAddAllButton(
                                    locked = selection.active,
                                    contentColor = contentColor,
                                    surfaceColor = surfaceColor,
                                    onClick = { playlistPickerSongs = tracks.context.map { it.song } },
                                )
                            }
                        },
                    )
                }

                // 4. Reproducción automática (AUTOPLAY)
                val showAutoplayBlock = tracks.autoplay.isNotEmpty() || autoplayEnabled
                if (showAutoplayBlock) {
                    item(key = "heading:autoplay", contentType = "autoplay_heading") {
                        AutoplayHeading(
                            hasTracks = tracks.autoplay.isNotEmpty(),
                            autoplayEnabled = autoplayEnabled,
                            isFirstSection = !hasHistory && !hasUser && !hasContext,
                            contentColor = contentColor,
                            onToggleAutoplay = onToggleAutoplay,
                            modifier = queueMotion(),
                            trailing = {
                                if (tracks.autoplay.isNotEmpty() && onAddSongsToPlaylist != null && userPlaylists.isNotEmpty()) {
                                    QueueAddAllButton(
                                        locked = selection.active,
                                        contentColor = contentColor,
                                        surfaceColor = surfaceColor,
                                        onClick = { playlistPickerSongs = tracks.autoplay.map { it.song } },
                                    )
                                }
                            },
                        )
                    }
                    if (tracks.autoplay.isNotEmpty()) {
                        items(
                            items = tracks.autoplay,
                            key = { it.key },
                            contentType = { "row_autoplay" },
                        ) { track ->
                            val isHeld = drag.held?.key == track.key
                            if (isHeld) {
                                DisposableEffect(track.key) {
                                    onDispose { drag.end(track.key) }
                                }
                            }
                            QueueTrackItem(
                                track = track,
                                drag = drag,
                                selection = selection,
                                gesturesEnabled = gesturesEnabled && !selection.active && drag.held == null,
                                draggable = tracks.autoplay.size > 1,
                                canSwipeRemove = true,
                                canSwipeQueue = onQueueTrack != null || onQueueTracks != null,
                                contentColor = contentColor,
                                accentColor = accentColor,
                                onTap = {
                                    if (selection.active) selection.toggle(track)
                                    else onJumpTo(track.timelineIndex)
                                },
                                onLongPress = {
                                    if (!selection.active) selection.start(track)
                                },
                                onSwipeRemove = {
                                    onRemove(track.timelineIndex)
                                    true
                                },
                                onSwipeQueue = {
                                    if (onQueueTrack != null) {
                                        onQueueTrack(track.timelineIndex, true)
                                        true
                                    } else if (onQueueTracks != null) {
                                        onQueueTracks(listOf(track.timelineIndex), true)
                                        true
                                    } else false
                                },
                                onDragStart = { drag.start(track.key, QueueSection.AUTOPLAY) },
                                onDrag = drag::drag,
                                onDragEnd = { drag.end(track.key) },
                                modifier = if (isHeld) Modifier else queueMotion(),
                            )
                        }
                    }
                }

                if (tracks.isEmpty && !autoplayEnabled) {
                    item(key = "queue_empty", contentType = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = contentColor.copy(alpha = 0.35f),
                                modifier = Modifier.size(40.dp),
                            )
                            Text(
                                text = stringResource(R.string.queue_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = contentColor.copy(alpha = 0.8f),
                            )
                            Text(
                                text = stringResource(R.string.queue_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = contentColor.copy(alpha = 0.52f),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            // Fila levantada dibujada sobre la lista durante el reordenamiento por arrastre
            drag.held?.let { heldTrack ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = gutter)
                        .offset { IntOffset(0, drag.heldTop.roundToInt()) },
                ) {
                    InlineQueueRow(
                        trackKey = heldTrack.key,
                        song = heldTrack.song,
                        onClick = {},
                        draggable = true,
                        lifted = true,
                        contentColor = contentColor,
                        accentColor = accentColor,
                    )
                }
            }

            // Avisos flotantes inferiores (Deshacer temporal + barra de multiselección)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = gutter, vertical = 6.dp)
                    .onSizeChanged { size ->
                        footerOverlayHeight = with(density) { size.height.toDp() }
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AnimatedVisibility(
                    visible = canUndo && onUndo != null && !selection.active,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    label = "queue-undo-pill",
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = surfaceColor.copy(alpha = 0.94f),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .border(
                                width = 1.dp,
                                color = contentColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(50),
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onUndo?.invoke() }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                                    contentDescription = null,
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(R.string.queue_undo),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = contentColor,
                                )
                            }
                            if (onDismissUndo != null) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onDismissUndo() },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_close),
                                        tint = contentColor.copy(alpha = 0.6f),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                QueueSelectionBar(
                    selection = selection,
                    rows = allRows,
                    contentColor = contentColor,
                    surfaceColor = surfaceColor,
                    canAddToPlaylist = onAddSongsToPlaylist != null && userPlaylists.isNotEmpty(),
                    canPlayNext = onQueueTracks != null || onQueueTrack != null,
                    onAddToPlaylist = { songs ->
                        playlistPickerSongs = songs
                    },
                    onPlayNextSelected = { selectedTracks ->
                        val indices = selectedTracks.map { it.timelineIndex }
                        if (onQueueTracks != null) {
                            onQueueTracks(indices, true)
                        } else if (onQueueTrack != null) {
                            // Respaldo seguro en orden inverso solo si no hay callback atómico
                            indices.forEach { onQueueTrack(it, false) }
                        }
                        selection.clear()
                    },
                    onRemoveSelected = { selectedTracks ->
                        val indices = selectedTracks.map { it.timelineIndex }
                        if (onRemoveMultiple != null) {
                            onRemoveMultiple(indices)
                        } else {
                            indices.sortedDescending().forEach(onRemove)
                        }
                        selection.clear()
                    },
                )
            }
        }
    }

    // Hoja Mochi para elegir playlist destino al pulsar "Añadir todo" o desde multiselección
    val songsToAdd = playlistPickerSongs
    if (songsToAdd != null && onAddSongsToPlaylist != null) {
        QueuePlaylistPickerSheet(
            playlists = userPlaylists,
            onDismiss = { playlistPickerSongs = null },
            onSelectPlaylist = { playlist ->
                onAddSongsToPlaylist(playlist.id, songsToAdd)
                playlistPickerSongs = null
                selection.clear()
                Toast.makeText(
                    context,
                    context.getString(R.string.queue_added_to_playlist, songsToAdd.size, playlist.name),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        )
    }
}

private fun LazyListScope.queueSection(
    id: String,
    section: QueueSection,
    title: String,
    rows: List<QueueTrack>,
    isFirstVisibleUpcoming: Boolean,
    drag: QueueDrag,
    selection: QueueSelectionState,
    gesturesEnabled: Boolean,
    contentColor: Color,
    accentColor: Color,
    surfaceColor: Color,
    onTap: (QueueTrack) -> Unit,
    onRemove: (Int) -> Unit,
    onQueueTrack: ((Int, Boolean) -> Unit)?,
    headingTrailing: @Composable () -> Unit = {},
) {
    item(key = "heading:$id", contentType = "heading") {
        QueueHeading(
            title = title,
            contentColor = contentColor,
            trailing = headingTrailing,
            modifier = queueMotion()
                .padding(top = if (isFirstVisibleUpcoming) 4.dp else 12.dp, bottom = 4.dp),
        )
    }
    items(
        items = rows,
        key = { it.key },
        contentType = { "row_$id" },
    ) { track ->
        val isHeld = drag.held?.key == track.key
        if (isHeld) {
            DisposableEffect(track.key) {
                onDispose { drag.end(track.key) }
            }
        }
        QueueTrackItem(
            track = track,
            drag = drag,
            selection = selection,
            gesturesEnabled = gesturesEnabled && !selection.active && drag.held == null,
            draggable = rows.size > 1,
            canSwipeRemove = true,
            canSwipeQueue = onQueueTrack != null && section != QueueSection.USER,
            contentColor = contentColor,
            accentColor = accentColor,
            onTap = { onTap(track) },
            onLongPress = {
                if (!selection.active) selection.start(track)
            },
            onSwipeRemove = {
                onRemove(track.timelineIndex)
                true
            },
            onSwipeQueue = {
                onQueueTrack?.invoke(track.timelineIndex, true)
                onQueueTrack != null
            },
            onDragStart = { drag.start(track.key, section) },
            onDrag = drag::drag,
            onDragEnd = { drag.end(track.key) },
            modifier = if (isHeld) Modifier else queueMotion(),
        )
    }
}

@Composable
private fun QueueTrackItem(
    track: QueueTrack,
    drag: QueueDrag,
    selection: QueueSelectionState,
    gesturesEnabled: Boolean,
    draggable: Boolean,
    canSwipeRemove: Boolean,
    canSwipeQueue: Boolean,
    contentColor: Color,
    accentColor: Color,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onSwipeRemove: suspend () -> Boolean,
    onSwipeQueue: suspend () -> Boolean,
    dimmed: Boolean = false,
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val isHeld = drag.held?.key == track.key
    val selectionChecked = if (selection.active) selection.isSelected(track) else null
    val canSwipe = gesturesEnabled && !isHeld && (canSwipeRemove || canSwipeQueue)

    QueueSwipeRow(
        track = track,
        enabled = canSwipe,
        accentColor = accentColor,
        canCommit = { _, action ->
            when (action) {
                QueueSwipeAction.REMOVE -> canSwipeRemove
                QueueSwipeAction.QUEUE -> canSwipeQueue
            }
        },
        onCommit = { _, action ->
            when (action) {
                QueueSwipeAction.REMOVE -> onSwipeRemove()
                QueueSwipeAction.QUEUE -> onSwipeQueue()
            }
        },
        modifier = modifier.alpha(if (isHeld) 0f else if (dimmed) 0.72f else 1f),
    ) { interactive ->
        InlineQueueRow(
            trackKey = track.key,
            song = track.song,
            onClick = { if (interactive) onTap() },
            onLongPress = if (interactive) onLongPress else null,
            selectionChecked = selectionChecked,
            controlsVisible = interactive,
            draggable = draggable && !selection.active,
            contentColor = contentColor,
            accentColor = accentColor,
            onDragStart = onDragStart,
            onDrag = onDrag,
            onDragEnd = onDragEnd,
        )
    }
}

@Composable
private fun QueueSwipeRow(
    track: QueueTrack,
    enabled: Boolean,
    accentColor: Color,
    canCommit: (QueueTrack, QueueSwipeAction) -> Boolean,
    onCommit: suspend (QueueTrack, QueueSwipeAction) -> Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (interactive: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val motion = remember(track.key) { Animatable(0f) }
    val height = remember(track.key) { Animatable(1f) }
    val arrival = remember(track.key) { Animatable(1f) }
    var offset by remember(track.key) { mutableFloatStateOf(0f) }
    var width by remember(track.key) { mutableFloatStateOf(0f) }
    var dragging by remember(track.key) { mutableStateOf(false) }
    var committing by remember(track.key) { mutableStateOf(false) }
    var settling by remember(track.key) { mutableStateOf(false) }
    var releaseId by remember(track.key) { mutableIntStateOf(0) }
    var armed by remember(track.key) { mutableStateOf(false) }
    var gestureTrack by remember(track.key) { mutableStateOf(track) }
    var releaseJob by remember(track.key) { mutableStateOf<Job?>(null) }

    val currentTrack by rememberUpdatedState(track)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentCanCommit by rememberUpdatedState(canCommit)
    val currentCommit by rememberUpdatedState(onCommit)
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr

    val removeLabel = stringResource(R.string.queue_remove_action)
    val queueLabel = stringResource(R.string.queue_play_next_action)

    fun accessibilityAction(label: String, action: QueueSwipeAction) = CustomAccessibilityAction(label) {
        val target = currentTrack
        if (!currentEnabled || !currentCanCommit(target, action)) return@CustomAccessibilityAction false
        scope.launch { currentCommit(target, action) }
        true
    }

    fun actionAt(displacement: Float): QueueSwipeAction =
        if ((displacement < 0f) == ltr) QueueSwipeAction.REMOVE else QueueSwipeAction.QUEUE

    fun release(cancelled: Boolean) {
        if (!dragging) return
        dragging = false
        armed = false
        val releasedTrack = gestureTrack
        val action = actionAt(offset)
        val commit = !cancelled && currentEnabled && width > 0f &&
            abs(offset) >= width * 0.42f && currentCanCommit(releasedTrack, action)
        val destination = if (offset < 0f) -width else width
        committing = commit
        settling = true
        val id = ++releaseId
        releaseJob?.cancel()
        releaseJob = scope.launch {
            try {
                motion.snapTo(offset)
                if (commit) {
                    height.snapTo(1f)
                    arrival.snapTo(1f)
                    motion.animateTo(destination, tween(170, easing = FastOutSlowInEasing)) {
                        offset = value
                    }
                    height.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
                    arrival.snapTo(0f)
                    val accepted = if (currentEnabled && currentCanCommit(releasedTrack, action)) {
                        try {
                            currentCommit(releasedTrack, action)
                        } catch (c: CancellationException) {
                            throw c
                        } catch (_: Exception) {
                            false
                        }
                    } else false
                    if (accepted && action == QueueSwipeAction.QUEUE) {
                        withFrameNanos { }
                        height.snapTo(1f)
                        motion.snapTo(0f)
                        offset = 0f
                        arrival.animateTo(1f, tween(160))
                        return@launch
                    }
                    if (accepted) {
                        delay(1_500)
                    }
                    arrival.snapTo(1f)
                    height.animateTo(1f, tween(160))
                }
                motion.animateTo(0f, tween(200, easing = FastOutSlowInEasing)) {
                    offset = value
                }
            } finally {
                if (releaseId == id) {
                    offset = 0f
                    committing = false
                    settling = false
                }
            }
        }
    }

    DisposableEffect(track.key) {
        onDispose { releaseJob?.cancel() }
    }
    LaunchedEffect(enabled) {
        if (!enabled) {
            ++releaseId
            releaseJob?.cancel()
            dragging = false
            committing = false
            settling = false
            armed = false
            offset = 0f
            motion.snapTo(0f)
            height.snapTo(1f)
            arrival.snapTo(1f)
        }
    }

    val action = actionAt(offset)
    val eligibleForVisual = currentCanCommit(gestureTrack, action)
    val tint = if (action == QueueSwipeAction.REMOVE) Color(0xFFE35B67) else accentColor

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val visibleFraction = if (committing) height.value else 1f
                val collapsedHeight = (placeable.height * visibleFraction).roundToInt()
                layout(placeable.width, collapsedHeight.coerceAtLeast(if (committing) 1 else 0)) {
                    placeable.place(0, 0)
                }
            }
            .onSizeChanged { width = it.width.toFloat() }
            .semantics {
                customActions = buildList {
                    if (enabled && currentCanCommit(track, QueueSwipeAction.REMOVE)) {
                        add(accessibilityAction(removeLabel, QueueSwipeAction.REMOVE))
                    }
                    if (enabled && currentCanCommit(track, QueueSwipeAction.QUEUE)) {
                        add(accessibilityAction(queueLabel, QueueSwipeAction.QUEUE))
                    }
                }
            }
            .pointerInput(track.key, enabled, committing, ltr) {
                if (!enabled || committing) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = {
                        ++releaseId
                        releaseJob?.cancel()
                        gestureTrack = currentTrack
                        dragging = true
                        settling = false
                        armed = false
                    },
                    onDragEnd = { release(cancelled = false) },
                    onDragCancel = { release(cancelled = true) },
                    onHorizontalDrag = { _, amount ->
                        val nextOffset = offset + amount
                        val nextAction = actionAt(nextOffset)
                        val eligible = currentCanCommit(gestureTrack, nextAction)
                        offset = if (eligible) {
                            nextOffset.coerceIn(-width, width)
                        } else {
                            (offset + amount * 0.22f).coerceIn(-width * 0.2f, width * 0.2f)
                        }
                        val pastThreshold = width > 0f && abs(offset) >= width * 0.42f && eligible
                        if (pastThreshold && !armed) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            armed = true
                        } else if (!eligible || abs(offset) < width * 0.34f) {
                            armed = false
                        }
                    },
                )
            },
    ) {
        if (offset != 0f) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithContent {
                        if (offset > 0f) {
                            clipRect(right = offset) { this@drawWithContent.drawContent() }
                        } else if (offset < 0f) {
                            clipRect(left = size.width + offset) { this@drawWithContent.drawContent() }
                        }
                    }
                    .background(tint.copy(alpha = if (eligibleForVisual) 0.22f else 0.08f))
                    .padding(horizontal = 16.dp),
                contentAlignment = if (action == QueueSwipeAction.REMOVE) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                if (eligibleForVisual) {
                    Icon(
                        imageVector = if (action == QueueSwipeAction.REMOVE) {
                            Icons.Rounded.Delete
                        } else {
                            Icons.Rounded.QueuePlayNext
                        },
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        Box(
            Modifier.graphicsLayer {
                translationX = offset
                alpha = if (committing) arrival.value else 1f
            },
        ) {
            content(!dragging && !committing && !settling)
        }
    }
}

@Composable
private fun QueueHeading(
    title: String,
    contentColor: Color,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor.copy(alpha = 0.78f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueAddAllButton(
    locked: Boolean,
    contentColor: Color,
    surfaceColor: Color,
    onClick: () -> Unit,
) {
    val label = stringResource(R.string.queue_add_all_to_playlist)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = {
            PlainTooltip(containerColor = surfaceColor, contentColor = contentColor) {
                Text(label, color = contentColor)
            }
        },
        state = rememberTooltipState(),
        focusable = false,
        enableUserInput = !locked,
    ) {
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 32.dp)
                .clip(RoundedCornerShape(50))
                .clickable(enabled = !locked, onClick = onClick),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                contentDescription = label,
                tint = contentColor.copy(alpha = if (locked) 0.25f else 0.78f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun QueueClearButton(
    style: TextStyle,
    locked: Boolean,
    contentColor: Color,
    onClear: () -> Unit,
) {
    Text(
        text = stringResource(R.string.queue_clear),
        style = style,
        color = contentColor.copy(alpha = if (locked) 0.25f else 0.78f),
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .clickable(enabled = !locked, onClick = onClear)
            .padding(start = 8.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
    )
}

@Composable
private fun AutoplayHeading(
    hasTracks: Boolean,
    autoplayEnabled: Boolean,
    isFirstSection: Boolean,
    contentColor: Color,
    onToggleAutoplay: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (onToggleAutoplay != null) Modifier.clickable(onClick = onToggleAutoplay)
                else Modifier,
            )
            .padding(top = if (isFirstSection) 6.dp else 14.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.AllInclusive,
            contentDescription = null,
            tint = contentColor.copy(alpha = if (autoplayEnabled) 0.85f else 0.45f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.queue_autoplay_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
            )
            Text(
                text = stringResource(
                    if (hasTracks) R.string.queue_autoplay_desc else R.string.queue_autoplay_empty_desc,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@Composable
internal fun QueueSelectionBar(
    selection: QueueSelectionState,
    rows: List<QueueTrack>,
    contentColor: Color,
    surfaceColor: Color,
    canAddToPlaylist: Boolean,
    canPlayNext: Boolean,
    onAddToPlaylist: (List<Song>) -> Unit,
    onPlayNextSelected: (List<QueueTrack>) -> Unit,
    onRemoveSelected: (List<QueueTrack>) -> Unit,
    reduceAnimation: Boolean = false,
) {
    AnimatedVisibility(
        visible = selection.active,
        enter = if (reduceAnimation) EnterTransition.None else
            slideInVertically { it } + expandVertically() + fadeIn(),
        exit = if (reduceAnimation) ExitTransition.None else
            slideOutVertically { it } + shrinkVertically() + fadeOut(),
        label = "queue-selection-bar",
    ) {
        val selected = selection.selected(rows)
        val enabled = selected.isNotEmpty()
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = surfaceColor.copy(alpha = 0.96f),
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = contentColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(20.dp),
                ),
        ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canAddToPlaylist) {
                    BulkActionButton(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = stringResource(R.string.queue_add_to_playlist),
                        enabled = enabled,
                        contentColor = contentColor,
                        onClick = { onAddToPlaylist(selected.map { it.song }) },
                    )
                }
                if (canPlayNext) {
                    BulkActionButton(
                        icon = Icons.Rounded.QueuePlayNext,
                        label = stringResource(R.string.queue_play_next_action),
                        enabled = enabled,
                        contentColor = contentColor,
                        onClick = { onPlayNextSelected(selected) },
                    )
                }
                BulkActionButton(
                    icon = Icons.Rounded.Delete,
                    label = stringResource(R.string.queue_remove_selected),
                    enabled = enabled,
                    contentColor = Color(0xFFE35B67),
                    onClick = { onRemoveSelected(selected) },
                )
            }
        }
    }
}

@Composable
private fun RowScope.BulkActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.36f)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(21.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private val QUEUE_EDGE_SCROLL_ZONE = 40.dp
private val QUEUE_EDGE_SCROLL_SPEED = 340.dp

internal fun edgeScrollSpeed(
    top: Float,
    bottom: Float,
    viewportStart: Int,
    viewportEnd: Int,
    zone: Float,
    speed: Float,
): Float {
    if (zone <= 0f) return 0f
    val intoStart = (viewportStart + zone) - top
    val intoEnd = bottom - (viewportEnd - zone)
    val reach = when {
        intoStart > 0f && intoEnd <= 0f -> -intoStart
        intoEnd > 0f && intoStart <= 0f -> intoEnd
        else -> return 0f
    }
    val ramp = speed * (0.2f + 0.8f * (abs(reach) / zone).coerceAtMost(1f))
    return if (reach < 0f) -ramp else ramp
}

@Composable
private fun rememberQueueDrag(
    listState: LazyListState,
    tracks: QueueTracks,
    onMove: (Int, Int) -> Unit,
    haptics: HapticFeedback,
): QueueDrag {
    val drag = remember(listState) { QueueDrag(listState) }
    drag.tracks = tracks
    drag.onMove = onMove
    drag.haptics = haptics
    with(LocalDensity.current) {
        drag.edgeZone = QUEUE_EDGE_SCROLL_ZONE.toPx()
        drag.edgeSpeed = QUEUE_EDGE_SCROLL_SPEED.toPx()
    }
    val direction = drag.autoScrollDir
    LaunchedEffect(drag, direction) {
        if (direction == 0) return@LaunchedEffect
        listState.scroll {
            var previous = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val seconds = ((now - previous) / 1_000_000_000f).coerceAtMost(1f / 30f)
                previous = now
                if (scrollBy(drag.autoScrollSpeed * seconds) == 0f) break
                drag.scrolled()
            }
        }
    }
    return drag
}

private class QueueDrag(private val listState: LazyListState) {
    var tracks = QueueTracks.EMPTY
    var onMove: (Int, Int) -> Unit = { _, _ -> }
    var haptics: HapticFeedback? = null
    var edgeZone = 0f
    var edgeSpeed = 0f

    var held by mutableStateOf<QueueTrack?>(null)
        private set
    var heldTop by mutableFloatStateOf(0f)
        private set
    var autoScrollDir by mutableIntStateOf(0)
        private set
    var autoScrollSpeed = 0f
        private set

    private var section = QueueSection.USER
    private var heldCenter = 0f
    private var heldSize = 0
    private var awaiting: Int? = null

    fun start(key: String, section: QueueSection) {
        val track = tracks[section].firstOrNull { it.key == key } ?: return
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        this.section = section
        heldSize = item.size
        heldCenter = item.offset + item.size / 2f
        // Convierte el offset relativo al contentPadding en coordenada visual real del contenedor Box
        heldTop = (item.offset - info.viewportStartOffset).toFloat().coerceAtLeast(0f)
        awaiting = null
        held = track
        haptics?.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun drag(deltaY: Float) = settle(deltaY)

    fun scrolled() = settle(0f)

    fun end(key: String) {
        if (held?.key != key) return
        cancelActive()
    }

    fun cancelActive() {
        held = null
        awaiting = null
        setAutoScroll(0f)
    }

    private fun settle(deltaY: Float) {
        val key = held?.key ?: return
        val rows = tracks[section]
        val info = listState.layoutInfo
        val items = info.visibleItemsInfo
        val half = heldSize / 2f

        var center = heldCenter + deltaY
        rows.firstOrNull()?.let { first ->
            items.firstOrNull { it.key == first.key }?.let { center = center.coerceAtLeast(it.offset + half) }
        }
        rows.lastOrNull()?.let { last ->
            items.firstOrNull { it.key == last.key }?.let { center = center.coerceAtMost(it.offset + it.size - half) }
        }
        heldCenter = center
        val topInList = center - half
        val visualTop = topInList - info.viewportStartOffset
        val maxVisualTop = (info.viewportSize.height - heldSize).coerceAtLeast(0).toFloat()
        heldTop = visualTop.coerceIn(0f, maxVisualTop)

        val dragged = items.firstOrNull { it.key == key } ?: return setAutoScroll(0f)
        aimAutoScroll(topInList, key, rows)

        awaiting?.let {
            if (dragged.index != it) return
            awaiting = null
        }
        val target = items
            .filter { item -> item.key != key && rows.any { it.key == item.key } }
            .minByOrNull { abs(it.offset + it.size / 2f - center) }
            ?: return
        if (abs(center - (target.offset + target.size / 2f)) > target.size / 2f) return
        if (target.index == listState.firstVisibleItemIndex && listState.canScrollBackward) return
        val from = rows.firstOrNull { it.key == key }?.timelineIndex ?: return
        val to = rows.firstOrNull { it.key == target.key }?.timelineIndex ?: return
        if (from == to) return
        haptics?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onMove(from, to)
        awaiting = target.index
    }

    private fun aimAutoScroll(top: Float, key: String, rows: List<QueueTrack>) {
        val info = listState.layoutInfo
        val speed = edgeScrollSpeed(
            top = top,
            bottom = top + heldSize,
            viewportStart = info.viewportStartOffset,
            viewportEnd = info.viewportEndOffset - info.afterContentPadding,
            zone = edgeZone,
            speed = edgeSpeed,
        )
        val blocked = when {
            speed < 0f -> rows.firstOrNull()?.key == key || !listState.canScrollBackward
            speed > 0f -> rows.lastOrNull()?.key == key || !listState.canScrollForward
            else -> true
        }
        setAutoScroll(if (blocked) 0f else speed)
    }

    private fun setAutoScroll(speed: Float) {
        autoScrollSpeed = speed
        val direction = when {
            speed > 0f -> 1
            speed < 0f -> -1
            else -> 0
        }
        if (autoScrollDir != direction) autoScrollDir = direction
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InlineQueueRow(
    trackKey: String,
    song: Song,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    selectionChecked: Boolean? = null,
    controlsVisible: Boolean = true,
    draggable: Boolean = false,
    lifted: Boolean = false,
    contentColor: Color = Color.White,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val currentControlsVisible by rememberUpdatedState(controlsVisible)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val artModel: Any? = remember(song.id, song.albumId, song.thumbnailUrl, song.artworkUri) {
        song.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: song.artworkUri
            ?: if (song.albumId > 0L) {
                ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), song.albumId)
            } else null
    }
    val artRequest = remember(context, artModel) {
        ImageRequest.Builder(context)
            .data(artModel)
            .size(160)
            .crossfade(true)
            .build()
    }

    val handle: @Composable () -> Unit = {
        if (draggable) {
            Box(
                modifier = Modifier
                    .size(width = 38.dp, height = 44.dp)
                    .alpha(if (controlsVisible) 1f else 0f)
                    .then(if (controlsVisible) Modifier else Modifier.clearAndSetSemantics {})
                    .pointerInput(trackKey) {
                        var active = false
                        detectDragGestures(
                            onDragStart = {
                                if (currentControlsVisible) {
                                    active = true
                                    currentOnDragStart()
                                }
                            },
                            onDragEnd = {
                                if (active) {
                                    active = false
                                    currentOnDragEnd()
                                }
                            },
                            onDragCancel = {
                                if (active) {
                                    active = false
                                    currentOnDragEnd()
                                }
                            },
                            onDrag = { change, amount ->
                                if (active) {
                                    change.consume()
                                    currentOnDrag(amount.y)
                                }
                            },
                        )
                    },
                contentAlignment = if (ltr) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DragHandle,
                    contentDescription = stringResource(R.string.queue_drag_to_reorder),
                    tint = contentColor.copy(alpha = 0.45f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    lifted -> contentColor.copy(alpha = 0.12f)
                    selectionChecked == true -> accentColor.copy(alpha = 0.16f)
                    else -> Color.Transparent
                },
            )
            .then(
                if (selectionChecked != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongPress,
                    )
                },
            )
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectionChecked != null) {
            MochiCheckbox(
                checked = selectionChecked,
                onCheckedChange = { onClick() },
            )
            Spacer(Modifier.width(10.dp))
        } else if (!ltr) {
            handle()
        }

        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(contentColor.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            if (artModel != null) {
                AsyncImage(
                    model = artRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    error = painterResource(R.drawable.playlist_favicon),
                    placeholder = painterResource(R.drawable.playlist_favicon),
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = contentColor.copy(alpha = 0.45f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = contentColor.copy(alpha = 0.95f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        when {
            selectionChecked != null -> Spacer(Modifier.width(4.dp))
            ltr -> handle()
        }
    }
}

@Composable
private fun QueuePlaylistPickerSheet(
    playlists: List<Playlist>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (Playlist) -> Unit,
) {
    val sheetState = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Medium, MochiSheetDetent.Large))
    LaunchedEffect(Unit) { sheetState.show() }

    MochiSheet(
        state = sheetState,
        onDismiss = onDismiss,
    ) {
        MochiSheetScaffold(
            header = {
                MochiSheetHeader(
                    title = stringResource(R.string.queue_pick_playlist_title),
                    actions = {
                        MochiBarIconButton(onClick = { sheetState.hide() }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(android.R.string.cancel),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                )
            },
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            playlists.filterNot { it.isAutoGenerated }.forEach { playlist ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                        .clickable {
                            onSelectPlaylist(playlist)
                            sheetState.hide()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playlist.artworkUri != null) {
                            AsyncImage(
                                model = playlist.artworkUri,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.songs_count, playlist.songCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
