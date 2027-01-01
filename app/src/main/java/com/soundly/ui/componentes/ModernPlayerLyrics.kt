package com.soundly.ui.componentes

import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.LinearOutSlowInEasing
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.LyricLane
import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.PlayerUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationAdapter
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationStage
import com.soundly.ui.componentes.lyrics_line.SoundlyContinuousLineStage
import com.soundly.ui.componentes.lyrics_line.SoundlyLineScriptAdapter
import com.soundly.ui.screens.settings.pages.LyricsViewModel
import com.soundly.ui.componentes.Lyrics_fullscreen.GLOW_ALPHA
import com.soundly.ui.componentes.Lyrics_fullscreen.GLOW_RADIUS_DP
import com.soundly.ui.componentes.Lyrics_fullscreen.PHASE_AFTER
import com.soundly.ui.componentes.Lyrics_fullscreen.PHASE_BEFORE
import com.soundly.ui.componentes.Lyrics_fullscreen.PHASE_MOVING
import com.soundly.ui.componentes.Lyrics_fullscreen.WORD_RISE_DP
import com.soundly.ui.componentes.Lyrics_fullscreen.CharGrowth
import com.soundly.ui.componentes.Lyrics_fullscreen.animatesFromMs
import com.soundly.ui.componentes.Lyrics_fullscreen.animatesUntilMs
import com.soundly.ui.componentes.Lyrics_fullscreen.buildLineText
import com.soundly.ui.componentes.Lyrics_fullscreen.glowGrown
import com.soundly.ui.componentes.Lyrics_fullscreen.growingWords
import com.soundly.ui.componentes.Lyrics_fullscreen.rememberLyricClock
import com.soundly.ui.componentes.Lyrics_fullscreen.resolveActiveLine
import com.soundly.ui.componentes.Lyrics_fullscreen.revealedChars
import com.soundly.ui.componentes.Lyrics_fullscreen.riseWith
import com.soundly.ui.componentes.Lyrics_fullscreen.sweepSpans
import com.soundly.ui.componentes.Lyrics_fullscreen.sweepTo
import com.soundly.ui.componentes.Lyrics_fullscreen.LYRIC_JUMP_EASING
import com.soundly.ui.componentes.Lyrics_fullscreen.LYRIC_SETTLE_MS
import com.soundly.ui.componentes.Lyrics_fullscreen.LyricAnchorMode
import com.soundly.ui.componentes.Lyrics_fullscreen.LyricJumpController
import com.soundly.ui.componentes.Lyrics_fullscreen.computeLyricScrollLead
import com.soundly.ui.componentes.Lyrics_fullscreen.rememberLyricJumpController
import com.soundly.ui.componentes.Lyrics_fullscreen.toStructuredFallback
import com.soundly.ui.componentes.Lyrics_fullscreen.toTextAlign
import com.soundly.ui.componentes.Lyrics_fullscreen.wordSpans
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

// ---- Constantes del panel — copiadas tal cual de BitChord (PlayerLyrics.kt) ----
private val LINE_FALLOFF_ALPHA = floatArrayOf(1f, 0.8f, 0.7f, 0.58f, 0.46f)
private val LINE_FALLOFF_BLUR = arrayOf(0.dp, 1.dp, 1.dp, 1.7.dp, 2.4.dp)
private const val INACTIVE_SCALE = 0.98f
private const val PRESSED_SCALE = 0.96f
private const val UNSUNG_ALPHA = 0.45f
private val GLOW_ROOM = 10.dp

/** Qué lee una línea mientras la lista se desplaza a mano. */
private const val BROWSING_ALPHA = 0.8f

/**
 * La pausa entre versos, contada en vez de marcada.
 *
 * Del mismo tamaño que los 34sp en que van las líneas, así que una pausa se
 * sienta en la lista con el peso de las palabras de uno y otro lado.
 * [GAP_DOT_REST] es lo que aún muestra un punto apagado: suficiente para decir
 * cuántos vienen, no tanto como para leerse como ya contados.
 */
private const val GAP_DOTS = 3
private val GAP_DOT_SIZE = 13.dp
private val GAP_DOT_GAP = 5.dp
private const val GAP_DOT_REST = 0.25f
private const val GAP_REST_SCALE = 0.76f
private val GAP_ROW_HEIGHT = 40.dp
private val GAP_ROW_SPACING = 16.dp

/** La pausa está corriendo: los puntos leen el reloj. */
private const val GAP_RUNNING = -1f

/** El carril que canta la otra voz, dejado libre. */
private val DUET_LANE = 44.dp

/**
 * Un encabezado de sección de Genius: `[Verse 1]`, `[Chorus]`, … Sólo se lee
 * como tal cuando la canción no trae tiempos, que es cuando los corchetes
 * sobreviven al parseo.
 */
private fun isGeniusSectionHeader(text: String): Boolean {
    val trimmed = text.trim()
    return trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length in 3..60
}

// ---- El desplazamiento del panel — unificado con LyricJumpAnimation ----

/**
 * Cada voz sin terminar sigue visible, incluyendo los solapamientos que abarcan
 * más de dos filas.
 */
internal fun activeLyricRows(lines: List<StructuredLyricLine>, positionMs: Long): List<Int> {
    // Se consulta en cada fotograma: recorre sin crear nada hasta que hay algo que devolver.
    val latest = latestLyricRow(lines, positionMs)
    if (latest < 0) return emptyList()
    var rows: ArrayList<Int>? = null
    for (index in 0 until latest) {
        if (isStillSung(lines[index], positionMs)) {
            (rows ?: ArrayList<Int>(3).also { rows = it }).add(index)
        }
    }
    return rows?.apply { add(latest) } ?: listOf(latest)
}

/** El primero de [activeLyricRows], o -1. */
internal fun firstActiveLyricRow(lines: List<StructuredLyricLine>, positionMs: Long): Int {
    val latest = latestLyricRow(lines, positionMs)
    for (index in 0 until latest) if (isStillSung(lines[index], positionMs)) return index
    return latest
}

private fun latestLyricRow(lines: List<StructuredLyricLine>, positionMs: Long): Int {
    var index = lines.lastIndex
    while (index >= 0 && lines[index].startMs > positionMs) index--
    return index
}

private fun isStillSung(line: StructuredLyricLine, positionMs: Long): Boolean =
    line.text.isNotEmpty() && line.endMs > line.startMs && line.startMs <= positionMs && positionMs < line.endMs

/**
 * Las líneas del panel, tal y como BitChord las prepara: las estructuradas si
 * las hay y, si no, el respaldo línea a línea de nuestros métodos.
 */
internal fun prepareModernLyricLines(state: PlayerUiState): List<StructuredLyricLine> =
    state.lyrics.structuredLines.ifEmpty { state.lyrics.toStructuredFallback() }

/**
 * El panel de letras del reproductor, con la animación exacta de BitChord.
 */
@Composable
internal fun LyricsPanel(
    state: PlayerUiState,
    subLines: List<StructuredLyricLine>? = null,
    position: () -> Long,
    isPlaying: Boolean,
    onSeekToLine: (Long) -> Unit,
    trackKey: Long?,
    translateCurrentLineOnly: Boolean = false,
    allowTranslation: Boolean = true,
    positionNow: (() -> Long)? = null,
    active: Boolean = true,
    fullBleed: Boolean = false,
    onBackgroundTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val lyricsStyle = if (androidx.compose.ui.platform.LocalInspectionMode.current) {
        LyricsStyle.STANDARD
    } else {
        hiltViewModel<LyricsViewModel>().lyricsStyle.collectAsStateWithLifecycle().value
    }
    val lines = remember(state.lyrics) { prepareModernLyricLines(state) }
    val clock = rememberLyricClock(key = lines, position = position, isPlaying = isPlaying)
    val effectiveSubLines = if (allowTranslation) subLines else null
    val subReveal = rememberSubLyricsReveal(effectiveSubLines, trackKey)

    val writes = remember(lyricsStyle, state.lyrics, lines) {
        lyricsStyle == LyricsStyle.MOCHI_WRITING && SoundlyLineScriptAdapter.canRender(state.lyrics, lines)
    }
    if (writes) {
        IsolatedScope { SoundlyContinuousLineStage(
            lyrics = state.lyrics,
            lines = lines,
            translatedLines = effectiveSubLines,
            allowTranslations = allowTranslation,
            trackKey = trackKey?.toString() ?: "${state.title}_${state.artist}",
            title = state.title,
            durationMs = state.durationMs,
            positionMs = position(),
            isPlaying = isPlaying,
            inkColor = Color.White,
            accentColor = LocalPlayerTint.current,
            positionNow = positionNow,
            active = active,
            onSeek = onSeekToLine,
            onBackgroundTap = onBackgroundTap,
            modifier = modifier
                .then(if (fullBleed) Modifier.bleedHorizontally(PLAYER_GUTTER) else Modifier)
                .fadingEdges(),
        ) }
        return
    }

    val constellates = remember(lyricsStyle, state.lyrics, lines) {
        lyricsStyle == LyricsStyle.CONSTELLATION && SoundlyConstellationAdapter.canRender(state.lyrics, lines)
    }
    if (constellates) {
        IsolatedScope { SoundlyConstellationStage(
            lyrics = state.lyrics,
            lines = lines,
            translatedLines = effectiveSubLines,
            allowTranslations = allowTranslation,
            trackKey = trackKey?.toString() ?: "${state.title}_${state.artist}",
            title = state.title,
            durationMs = state.durationMs,
            positionMs = position(),
            isPlaying = isPlaying,
            inkColor = Color.White,
            accentColor = LocalPlayerTint.current,
            positionNow = positionNow,
            active = active,
            onSeek = onSeekToLine,
            onBackgroundTap = onBackgroundTap,
            modifier = modifier
                .then(if (fullBleed) Modifier.bleedHorizontally(PLAYER_GUTTER) else Modifier)
                .fadingEdges(),
        ) }
        return
    }

    if (lines.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = state.lyrics.plainText ?: "No lyrics available",
                style = MaterialTheme.typography.titleMedium,
                color = LocalPlayerTint.current.copy(alpha = 0.5f),
            )
        }
        return
    }

    val synced = state.lyrics.timingMode != LyricsTimingMode.NONE
    // Sólo una canción con tiempos reales se sigue sola.
    val isSynced = synced && lines.any { it.startMs > 0L }
    // Sólo una canción que nombre de verdad una segunda voz se dispone como
    // tal. Una de una sola voz ya tiene cada línea a la izquierda, así que
    // partir el panel en carriles sólo la haría más estrecha.
    val duet = remember(lines) {
        lines.any { it.lane == LyricLane.RIGHT || it.lane == LyricLane.DUET }
    }

    val activeRows by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) emptyList() else activeLyricRows(lines, clock.longValue)
        }
    }
    // La voz sin terminar más arriba es dueña del ancla del desplazamiento hasta
    // su final, aunque las filas siguientes empiecen sus propias animaciones.
    val scrollLine = activeRows.firstOrNull() ?: -1
    // Hacia dónde va el panel, que va un compás por delante de dónde se canta.
    // El movimiento que arranca en el tiempo fuerte llega después de él: la línea
    // ya se está cantando cuando se asienta, y la lees tarde. Arrancando durante
    // la carrera de arranque, las palabras están bajo tu ojo cuando aterrizan.
    //
    // Aparte de [scrollLine] a propósito: esto se adelanta, y el barrido no debe.
    val leadLine by remember(lines, isSynced) {
        derivedStateOf {
            if (!isSynced) {
                -1
            } else {
                val now = clock.longValue
                firstActiveLyricRow(lines, now + computeLyricScrollLead(lines, now))
            }
        }
    }
    // Alrededor de qué se arregla la pila. La línea saliente empieza a apagarse
    // cuando el panel la abandona en vez de cuando acaba su última palabra, así
    // que el apagado, el desenfoque y el movimiento son un solo gesto.
    val focusLine = if (leadLine >= 0) leadLine else scrollLine

    val lineStyle: TextStyle = if (synced) {
        MaterialTheme.typography.headlineLarge.copy(
            fontSize = 34.sp,
            lineHeight = 41.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Start,
        )
    } else {
        MaterialTheme.typography.headlineMedium.copy(
            fontSize = 30.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Start,
        )
    }

    val listState = rememberLazyListState()
    // LayoutInfo changes on every scroll frame. Only the height is observed so
    // the entire lyrics list is not recomposed for every scrolling pixel.
    val viewportHeight by remember(listState) {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }
    var browsingByDrag by remember { mutableStateOf(false) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) browsingByDrag = true
        }
    }
    val jumpController = rememberLyricJumpController(
        listState = listState,
        lines = lines,
        trackKey = trackKey,
        targetIndex = focusLine,
        // Oculto no se mueve: al enseñarse se coloca de golpe en la línea que toca.
        enabled = isSynced && !browsingByDrag && active,
        anchorMode = LyricAnchorMode.TOP,
        positionMsProvider = { clock.longValue },
    )

    LazyColumn(
        state = listState,
        modifier = modifier
            // The panel runs a glow's width past the column on either side and
            // each row carries that much back, so the words sit exactly where
            // the player's own column puts them — see BitChord's LyricsPanel.
            .bleedHorizontally(GLOW_ROOM)
            .fadingEdges(),
        // Each row carries GLOW_ROOM of its own inset for the halo, so the
        // list hands that much back — otherwise the lines would sit a glow's
        // width further apart and further in than they used to. The tail of
        // the panel is a viewport's worth of room so the last line can be read
        // against the top of the screen rather than pinned to its bottom.
        contentPadding = PaddingValues(
            top = 40.dp - GLOW_ROOM,
            bottom = with(LocalDensity.current) { viewportHeight.toDp() } * 0.8f,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        itemsIndexed(lines, key = { index, line -> "${trackKey}_${line.startMs}_$index" }) { index, line ->
            if (!isSynced && isGeniusSectionHeader(line.text)) {
                LyricsSectionHeader(text = line.text, first = index == 0)
                return@itemsIndexed
            }

            if (!isSynced && line.text.isEmpty()) {
                Spacer(Modifier.height(14.dp))
                return@itemsIndexed
            }

            // Off the line being sung, not off the line the panel is heading
            // for. Brightness is what says "these are the words right now", so
            // it cannot run ahead of them.
            val offset = if (scrollLine < 0) 0 else index - scrollLine
            val distance = abs(offset)
            val isActive = isSynced && index in activeRows
            // Symmetric either side of the playing line, and shallow: the two
            // rows around it stay readable so you can follow back over what was
            // just sung as well as ahead.
            val step = distance.coerceAtMost(LINE_FALLOFF_ALPHA.lastIndex)
            val targetBlur = when {
                !isSynced || browsingByDrag || isActive -> 0.dp
                else -> LINE_FALLOFF_BLUR[step]
            }
            val targetAlpha = when {
                !isSynced -> 0.95f
                isActive -> 1f
                // Reading by hand is not following along: the stack flattens
                // to one brightness so no row is being pointed at.
                browsingByDrag -> BROWSING_ALPHA
                else -> LINE_FALLOFF_ALPHA[step]
            }

            if (line.text.isEmpty()) {
                val blur = lyricRowBlur(targetBlur)
                val lineAlpha = lyricRowAlpha(targetAlpha)
                InstrumentalBreakRow(
                    line = line,
                    until = lines.getOrNull(index + 1)?.startMs ?: line.endMs,
                    clock = clock,
                    isActive = isActive,
                    lineAlpha = { lineAlpha.value },
                    blur = { blur.value },
                    onSeekToLine = onSeekToLine,
                )
                return@itemsIndexed
            }

            val showSub = allowTranslation && (!translateCurrentLineOnly || isActive)
            LyricsPanelRow(
                line = line,
                sub = if (showSub) subReveal.lines.value?.getOrNull(index) else null,
                showSub = showSub,
                subProgress = subReveal.progress,
                index = index,
                clock = clock,
                style = lineStyle,
                isActive = isActive,
                // La cola que ya se cantó se queda encendida; la que aún no, en el
                // tono apagado con el que el barrido la va a relevar.
                sung = offset < 0,
                isSynced = isSynced,
                duet = duet,
                targetBlur = targetBlur,
                targetAlpha = targetAlpha,
                jumpController = jumpController,
                onSeekToLine = onSeekToLine,
            )
        }
    }
}

@Composable
private fun lyricRowBlur(target: Dp): State<Dp> = animateDpAsState(
    targetValue = target,
    animationSpec = tween(durationMillis = LYRIC_SETTLE_MS, easing = LYRIC_JUMP_EASING),
    label = "lyricBlur",
)

@Composable
private fun lyricRowAlpha(target: Float): State<Float> = animateFloatAsState(
    targetValue = target,
    animationSpec = tween(durationMillis = LYRIC_SETTLE_MS, easing = LYRIC_JUMP_EASING),
    label = "lyricAlpha",
)

/**
 * Una línea del panel. Es una función aparte para que al cambiar de verso solo se recompongan las filas a las que
 * les cambia algo, y sus animaciones se leen al dibujar: un relevo no recompone nada mientras dura.
 */
@Composable
private fun LyricsPanelRow(
    line: StructuredLyricLine,
    sub: StructuredLyricLine?,
    showSub: Boolean,
    subProgress: State<Float>,
    index: Int,
    clock: MutableLongState,
    style: TextStyle,
    isActive: Boolean,
    sung: Boolean,
    isSynced: Boolean,
    duet: Boolean,
    targetBlur: Dp,
    targetAlpha: Float,
    jumpController: LyricJumpController,
    onSeekToLine: (Long) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val blur = lyricRowBlur(targetBlur)
    val lineAlpha = lyricRowAlpha(targetAlpha)
    // SweptLyricLine takes the alignment from the line's own lane, so
    // only the lane itself is left to reserve here.
    val alignEnd = duet && line.lane == LyricLane.RIGHT
    // La línea que se canta es blanca; todas las demás — cantadas o por
    // cantar — toman el tinte de la carátula, como el resto del texto
    // secundario del reproductor (ver [LocalPlayerTint]). Se funde en la
    // entrega en vez de cortarse, así una línea se entibia a blanco
    // cuando se alcanza y se enfría cuando se deja. Las letras sin
    // tiempos no tienen línea que se cante, y quedan blancas.
    val lineColor = animateColorAsState(
        targetValue = if (isActive || !isSynced) Color.White else LocalPlayerTint.current,
        label = "lyricLineColor",
    )
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale = animateFloatAsState(
        targetValue = when {
            isPressed -> PRESSED_SCALE
            isActive -> 1f
            else -> INACTIVE_SCALE
        },
        animationSpec = tween(
            durationMillis = if (isPressed) 120 else LYRIC_SETTLE_MS,
            easing = LYRIC_JUMP_EASING,
        ),
        label = "lyricScale",
    )
    val tail = animateFloatAsState(
        targetValue = if (sung) 1f else UNSUNG_ALPHA,
        label = "lyricTail",
    )
    // Apple's bloom on the line being sung. Fades in and out with the
    // line rather than switching, so a handover is one line's light
    // going down as the next one's comes up.
    val glow = animateFloatAsState(
        targetValue = if (isActive) GLOW_ALPHA else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "lyricGlow",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            // El carril en el que canta la otra voz, dejado libre.
            // Aplicado antes de la capa de abajo para que la fila
            // escale sobre el borde desde el que de verdad se escribe.
            .padding(
                start = if (alignEnd) DUET_LANE else 0.dp,
                end = if (duet && !alignEnd) DUET_LANE else 0.dp,
            )
            // Anchored to the edge the words are written from, so they
            // don't slide sideways under the highlight.
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                transformOrigin = TransformOrigin(if (alignEnd) 1f else 0f, 0.5f)
                alpha = lineAlpha.value
                translationY = jumpController.staggerTranslationY(index)
            }
            .layerBlur { blur.value }
            .clip(LYRIC_ROW_SHAPE)
            .clickable(
                enabled = isSynced,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onSeekToLine(line.startMs)
            },
    ) {
        val below = remember(sub, showSub, line) {
            if (!showSub) null else sub ?: line.translation?.let {
                StructuredLyricLine(text = it, startMs = line.startMs, endMs = line.endMs)
            }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            SweptLyricLine(
                line = line,
                clock = clock,
                style = style,
                dimAlpha = { tail.value },
                glowAlpha = { glow.value },
                glowRoom = GLOW_ROOM,
                feather = isActive,
                color = { lineColor.value },
                modifier = Modifier.fillMaxWidth(),
            )
            below?.let { subLine ->
                val subStyle = remember(style) {
                    style.copy(
                        fontSize = 20.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                SweptLyricLine(
                    line = subLine,
                    clock = clock,
                    style = subStyle,
                    dimAlpha = { tail.value * 0.85f },
                    glowAlpha = { 0f },
                    glowRoom = GLOW_ROOM,
                    feather = false,
                    color = { lineColor.value.copy(alpha = 0.82f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .revealBelow(subProgress)
                        .offset(y = (-6).dp),
                )
            }
        }
    }
}

private val LYRIC_ROW_SHAPE = RoundedCornerShape(10.dp)

/**
 * El encabezado de una sección de Genius en un panel sin tiempos: una píldora
 * con el nombre de la sección en mayúsculas, para que las estrofas se lean
 * como partes de la canción y no como versos sueltos. Copiado tal cual de
 * BitChord.
 */
@Composable
private fun LyricsSectionHeader(text: String, first: Boolean) {
    val sectionTitle = text.removePrefix("[").removeSuffix("]").trim()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (first) 6.dp else 24.dp, bottom = 8.dp)
            .padding(horizontal = GLOW_ROOM),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.14f))
                .padding(horizontal = 11.dp, vertical = 4.dp),
        ) {
            Text(
                text = sectionTitle.uppercase(),
                style = MaterialTheme.typography.labelMedium.copy(
                    letterSpacing = 1.3.sp,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                ),
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

/**
 * La pausa instrumental: tres puntos que se van encendiendo de izquierda a
 * derecha a lo largo del interludio, para que uno largo se lea como tiempo
 * agotándose en vez de un símbolo aparcado en pantalla esperando que vuelva el
 * canto. Copiado tal cual de BitChord.
 */
@Composable
private fun InstrumentalBreakRow(
    line: StructuredLyricLine,
    until: Long,
    clock: MutableLongState,
    isActive: Boolean,
    lineAlpha: () -> Float,
    blur: () -> Dp,
    onSeekToLine: (Long) -> Unit,
) {
    // Cómo de avanzada va la pausa, retenida en 0 antes y en 1 después: los
    // puntos leen el reloj sólo mientras corre, así que una pausa que no suena
    // nunca se redibuja.
    val gapFill = remember(line, until, clock) {
        derivedStateOf(structuralEqualityPolicy()) {
            val now = clock.longValue
            when {
                now <= line.startMs -> 0f
                now >= until -> 1f
                else -> GAP_RUNNING
            }
        }
    }
    // La fila misma se abre y se cierra con la pausa, así que la lista no
    // arrastra espacio muerto por los versos de uno y otro lado — que es
    // también lo que impide que el panel pase de largo por un hueco para
    // alcanzar la siguiente línea que sí se canta.
    val swell by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isActive) 400 else 350,
            easing = LYRIC_JUMP_EASING,
        ),
        label = "gapSwell",
    )
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .height((GAP_ROW_HEIGHT + GAP_ROW_SPACING) * swell)
            .clipToBounds(),
    ) {
        Box(
            modifier = Modifier
                .layerBlur(blur)
                .clip(LYRIC_ROW_SHAPE)
                .clickable { onSeekToLine(line.startMs) }
                // El mismo margen que lleva cada línea cantada, para que el
                // ritmo de la lista no se rompa en una pausa.
                .padding(GLOW_ROOM)
                .size(
                    width = GAP_DOT_SIZE * 3 + GAP_DOT_GAP * 2,
                    height = GAP_DOT_SIZE,
                )
                .graphicsLayer {
                    val grow = GAP_REST_SCALE + (1f - GAP_REST_SCALE) * swell
                    scaleX = grow
                    scaleY = grow
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    alpha = lineAlpha() * swell
                }
                .drawBehind {
                    // Leído aquí y no en composición: el relleno se mueve cada
                    // fotograma, y así una pausa cuesta el redibujado de tres
                    // círculos, no una recomposición.
                    val span = (until - line.startMs).coerceAtLeast(1L)
                    val through = gapFill.value.takeUnless { it == GAP_RUNNING }
                        ?: ((clock.longValue - line.startMs).toFloat() / span).coerceIn(0f, 1f)
                    val radius = GAP_DOT_SIZE.toPx() / 2f
                    val stride = (GAP_DOT_SIZE + GAP_DOT_GAP).toPx()
                    repeat(GAP_DOTS) { dot ->
                        // Cada punto es dueño de su parte de la pausa y se
                        // rellena a lo largo de ella, así que se encienden de
                        // izquierda a derecha.
                        val lit = (through * GAP_DOTS - dot).coerceIn(0f, 1f)
                        drawCircle(
                            color = Color.White.copy(
                                alpha = GAP_DOT_REST + (1f - GAP_DOT_REST) * lit,
                            ),
                            radius = radius,
                            center = Offset(radius + dot * stride, size.height / 2f),
                        )
                    }
                }
                .semantics { contentDescription = "Instrumental" },
        )
    }
}

/**
 * Estado que determina si la vista previa de letras muestra una estrofa cantada,
 * puntos de intermedio instrumental o permanece oculta antes de la primera entrada.
 */
internal data class LyricTickerSlot(val kind: Int, val index: Int) {
    companion object {
        const val LINE = 0
        const val GAP = 1
        const val NONE = 2
    }
}

internal fun isTimedLyricPreview(
    lyrics: LyricsUiState,
    lines: List<StructuredLyricLine>,
): Boolean {
    if (lines.isEmpty()) return false
    val positiveTimed = lines.count { it.endMs > it.startMs && it.startMs > 0L }
    if (positiveTimed >= 2) return true
    return lyrics.timingMode != LyricsTimingMode.NONE && lines.any { it.endMs > it.startMs }
}

internal fun hasTimedLyricStrip(state: PlayerUiState): Boolean =
    isTimedLyricPreview(state.lyrics, prepareModernLyricLines(state))

/** Estado corto para la previsualización de la tira en ajustes. */
internal fun previewLyricPlayerState(lyric: String): PlayerUiState {
    val tokens = lyric.split(' ').filter { it.isNotBlank() }
    val start = 78_000L
    val end = 90_000L
    val step = if (tokens.isNotEmpty()) (end - start) / tokens.size else 0L
    val words = tokens.mapIndexed { index, token ->
        com.soundly.player.TimedWord(
            text = token,
            startMs = start + index * step,
            endMs = if (index == tokens.lastIndex) end else start + (index + 1) * step,
        )
    }
    return PlayerUiState(
        currentSongId = 1L,
        isPlaying = true,
        durationMs = 225_000L,
        positionMs = 84_000L,
        lyrics = com.soundly.player.LyricsUiState(
            syncedLines = listOf(com.soundly.player.LyricLine(start, lyric)),
            structuredLines = listOf(
                com.soundly.player.StructuredLyricLine(
                    text = lyric,
                    startMs = start,
                    endMs = end,
                    words = words,
                ),
            ),
            timingMode = com.soundly.player.LyricsTimingMode.WORD,
        ),
    )
}

internal fun resolveLyricTickerSlot(
    lines: List<StructuredLyricLine>,
    positionMs: Long,
): LyricTickerSlot {
    if (lines.isEmpty()) return LyricTickerSlot(LyricTickerSlot.NONE, -1)
    val index = resolveActiveLine(lines, positionMs)
    if (index >= lines.size) return LyricTickerSlot(LyricTickerSlot.NONE, lines.lastIndex)
    if (index < 0) {
        val first = lines.firstOrNull()
        return if (first != null && first.startMs >= 3500L && positionMs < first.startMs) {
            LyricTickerSlot(LyricTickerSlot.GAP, -1)
        } else if (first != null && positionMs >= first.startMs - 1500L) {
            LyricTickerSlot(LyricTickerSlot.LINE, 0)
        } else {
            LyricTickerSlot(LyricTickerSlot.NONE, -1)
        }
    }
    val current = lines.getOrNull(index)
    if (current != null && current.text.isBlank()) {
        return LyricTickerSlot(LyricTickerSlot.GAP, index)
    }
    val next = lines.getOrNull(index + 1)
    if (current != null && next != null) {
        val end = current.endMs
        // Si hay una pausa instrumental >= 3500ms entre estrofas:
        if (next.startMs - end >= 3500L && positionMs > end && positionMs < next.startMs) {
            return LyricTickerSlot(LyricTickerSlot.GAP, index)
        }
    }
    return LyricTickerSlot(LyricTickerSlot.LINE, index)
}

internal fun resolveGapWindow(
    lines: List<StructuredLyricLine>,
    slot: LyricTickerSlot,
): Pair<Long, Long> {
    if (slot.index < 0) {
        val firstStart = lines.firstOrNull()?.startMs ?: 4000L
        return 0L to firstStart
    }
    val current = lines.getOrNull(slot.index)
    val next = lines.getOrNull(slot.index + 1)
    if (current != null && current.text.isBlank()) {
        val startMs = current.startMs
        val endMs = next?.startMs?.takeIf { it > startMs }
            ?: current.endMs.takeIf { it > startMs }
            ?: (startMs + 4000L)
        return startMs to endMs
    }
    val startMs = current?.endMs ?: 0L
    val endMs = next?.startMs ?: (startMs + 4000L)
    return startMs to endMs
}

internal val STRIP_LINE_HEIGHT = 56.dp
private val STRIP_COMPACT_HEIGHT = 42.dp
private val VIDEO_LINE_CHANGE_BLUR = 8.dp

/**
 * Contenido animado compartido entre la previsualización de letras del reproductor de vídeo
 * (`VideoRegularLyricLine`) y la tira de letras de los estilos Moderno y Vinilo (`CurrentLyricStrip`):
 * transición vertical con resorte suave, fundido y desenfoque gaussiano, barrido con brillo/elevación
 * y puntos sincronizados en pausas instrumentales.
 */
@Composable
internal fun VideoStyledLyricTicker(
    slot: LyricTickerSlot,
    lines: List<StructuredLyricLine>,
    clock: MutableLongState,
    textStyle: TextStyle,
    dotsAlignment: (LyricTickerSlot) -> Alignment,
    maxLines: Int,
    glowRoom: Dp,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart,
    dotsHeight: Dp = 48.dp,
    animatedDots: Boolean = true,
    followTime: Boolean = false,
    color: Color = Color.White,
    centerWhenFits: Boolean = false,
) {
    val settling = rememberWakeSettling()
    AnimatedContent(
        targetState = slot,
        transitionSpec = {
            if (settling.active) {
                // Recién abierto, la línea que toca aparece ya puesta.
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                // Un verso corto cambia más rápido, para que la animación nunca se coma la línea.
                val ms = lyricChangeMs(lines, targetState)
                // Al retroceder en la canción, las líneas bajan en vez de subir.
                val direction = if (targetState.index >= initialState.index) 1 else -1
                val origin = TransformOrigin(if (centerWhenFits) 0.5f else 0f, 0.5f)
                val enter = slideInVertically(tween(ms, easing = LYRIC_JUMP_EASING)) { direction * it * 11 / 20 } +
                    fadeIn(tween(ms * 3 / 4, delayMillis = ms / 6, easing = LinearOutSlowInEasing)) +
                    scaleIn(tween(ms, easing = LYRIC_JUMP_EASING), initialScale = 0.94f, transformOrigin = origin)
                val exit = slideOutVertically(tween(ms, easing = LYRIC_JUMP_EASING)) { -direction * it * 11 / 20 } +
                    fadeOut(tween(ms * 11 / 20, easing = FastOutSlowInEasing)) +
                    scaleOut(tween(ms, easing = LYRIC_JUMP_EASING), targetScale = 0.94f, transformOrigin = origin)
                enter.togetherWith(exit).using(SizeTransform(clip = false))
            }
        },
        contentAlignment = contentAlignment,
        modifier = modifier,
        label = "videoLyricLineAnim",
    ) { currentSlot ->
        val blur by transition.animateFloat(
            transitionSpec = { tween(lyricChangeMs(lines, slot), easing = FastOutSlowInEasing) },
            label = "videoLyricBlur",
        ) { if (it == EnterExitState.Visible) 0f else 1f }

        val blurModifier = Modifier.graphicsLayer {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val r = blur * VIDEO_LINE_CHANGE_BLUR.toPx()
                renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
            }
        }

        when (currentSlot.kind) {
            LyricTickerSlot.LINE -> {
                val row = lines.getOrNull(currentSlot.index) ?: return@AnimatedContent
                val textAlign = when (row.lane) {
                    LyricLane.RIGHT -> TextAlign.End
                    LyricLane.CENTER, LyricLane.DUET -> TextAlign.Center
                    else -> TextAlign.Start
                }
                if (followTime) {
                    TimeFollowLyricLine(
                        line = row,
                        clock = clock,
                        textStyle = textStyle,
                        glowRoom = glowRoom,
                        color = color,
                        centerWhenFits = centerWhenFits,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(blurModifier),
                    )
                } else {
                    SweptLyricLine(
                        line = row,
                        clock = clock,
                        style = textStyle.copy(textAlign = textAlign),
                        dimAlpha = 0.45f,
                        glowAlpha = GLOW_ALPHA,
                        glowRadius = GLOW_RADIUS_DP,
                        glowRoom = glowRoom,
                        feather = true,
                        rise = true,
                        color = color,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(blurModifier),
                    )
                }
            }

            LyricTickerSlot.GAP -> {
                val (startMs, endMs) = resolveGapWindow(lines, currentSlot)
                LyricsInterludeDots(
                    startMs = startMs,
                    endMs = endMs,
                    clock = clock,
                    alignment = dotsAlignment(currentSlot),
                    height = dotsHeight,
                    animated = animatedDots,
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(blurModifier),
                )
            }

            else -> Spacer(Modifier.size(1.dp))
        }
    }
}

/**
 * Tira de la línea activa, compartida por todos los estilos de reproductor.
 * Si la línea no cabe, se desplaza en horizontal siguiendo el tiempo de reproducción.
 */
@Composable
internal fun CurrentLyricStrip(
    state: PlayerUiState,
    position: () -> Long,
    isPlaying: Boolean,
    trackKey: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
    compact: Boolean = false,
    color: Color = Color.White,
    centerWhenFits: Boolean = false,
) {
    val lines = remember(state.lyrics) { prepareModernLyricLines(state) }
    val isTimed = remember(state.lyrics, lines) { isTimedLyricPreview(state.lyrics, lines) }
    if (!isTimed) return

    val clock = rememberLyricClock(
        key = trackKey to lines,
        position = position,
        isPlaying = isPlaying,
    )

    val currentSlot by remember(lines, preview) {
        derivedStateOf {
            val resolved = resolveLyricTickerSlot(lines, lyricTickerPosition(lines, clock.longValue))
            if (preview && resolved.kind == LyricTickerSlot.NONE) {
                LyricTickerSlot(LyricTickerSlot.LINE, 0)
            } else {
                resolved
            }
        }
    }

    val stripHeight = if (compact) STRIP_COMPACT_HEIGHT else STRIP_LINE_HEIGHT
    val textStyle = if (compact) {
        MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 20.sp,
        )
    } else {
        MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 21.sp,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stripHeight)
            .clipToBounds()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        VideoStyledLyricTicker(
            slot = currentSlot,
            lines = lines,
            clock = clock,
            textStyle = textStyle,
            dotsAlignment = { slot ->
                val nextLine = lines.getOrNull(slot.index + 1)
                val lane = if (slot.index >= 0 && lines.getOrNull(slot.index)?.text.isNullOrBlank()) {
                    nextLine?.lane ?: lines.getOrNull(slot.index)?.lane ?: LyricLane.CENTER
                } else {
                    nextLine?.lane ?: LyricLane.CENTER
                }
                when (lane) {
                    LyricLane.RIGHT -> Alignment.BottomEnd
                    LyricLane.DUET -> Alignment.BottomCenter
                    else -> Alignment.BottomStart
                }
            },
            maxLines = if (compact) 1 else 2,
            glowRoom = 7.dp,
            dotsHeight = if (compact) 38.dp else 48.dp,
            contentAlignment = Alignment.CenterStart,
            animatedDots = !preview,
            followTime = true,
            color = color,
            centerWhenFits = centerWhenFits,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Puntos sincronizados para pausas instrumentales (Apple Music / Mochy style):
 * Cuentan hacia la próxima estrofa, respiran suavemente y emiten una pulsación final antes de la entrada.
 */
@Composable
internal fun LyricsInterludeDots(
    startMs: Long,
    endMs: Long,
    clock: MutableLongState,
    alignment: Alignment,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    animated: Boolean = true,
    color: Color = Color.White,
) {
    val span = (endMs - startMs).coerceAtLeast(1L)
    val awake = LocalPlayerAwake.current
    val fills = remember { Array(3) { mutableFloatStateOf(0f) } }
    val glows = remember { Array(3) { mutableFloatStateOf(0f) } }
    val finale = remember { mutableFloatStateOf(0f) }
    val clockMs = remember { mutableLongStateOf(0L) }
    val pops = remember { Array(3) { Animatable(if (animated) 0f else 1f) } }

    LaunchedEffect(startMs, endMs, animated) {
        if (!animated) {
            pops.forEach { it.snapTo(1f) }
            return@LaunchedEffect
        }
        pops.forEachIndexed { index, pop ->
            launch {
                delay(index * 70L)
                pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
            }
        }
    }

    LaunchedEffect(startMs, endMs, clock, animated) {
        fun sampleAt(now: Long, frameMs: Long) {
            clockMs.longValue = frameMs
            val progress = ((now - startMs).toFloat() / span).coerceIn(0f, 1f)
            val finaleNow = interludeSmoothstep((progress - 0.88f) / 0.12f)
            finale.floatValue = finaleNow
            for (index in 0 until 3) {
                val sliceStart = index.toFloat() / 3f
                val within = (progress - sliceStart) * 3f / 0.55f
                val fill = interludeSmoothstep(within)
                fills[index].floatValue = fill

                val litAt = sliceStart + 0.55f / 3f
                val glow = if (progress < litAt) {
                    fill
                } else {
                    kotlin.math.exp(-((progress - litAt) * span) / 900f)
                }
                glows[index].floatValue = maxOf(glow, sin(kotlin.math.PI.toFloat() * finaleNow) * 0.7f)
            }
        }
        if (!animated) {
            sampleAt(clock.longValue, 0L)
            return@LaunchedEffect
        }
        while (true) {
            awaitPlayerAwake(awake)
            withFrameMillis { frameMs ->
                sampleAt(clock.longValue, frameMs)
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = when (alignment) {
            Alignment.BottomEnd -> Arrangement.End
            Alignment.BottomCenter -> Arrangement.Center
            else -> Arrangement.Start
        },
    ) {
        repeat(3) { index ->
            Spacer(
                modifier = Modifier
                    .size(12.dp)
                    .graphicsLayer {
                        val fill = fills[index].floatValue
                        val swell = finale.floatValue
                        val pop = pops[index].value
                        val s = (0.8f + (1.1f - 0.8f) * fill + 0.14f * swell) * pop
                        scaleX = s
                        scaleY = s
                        alpha = (0.3f + 0.7f * maxOf(fill, swell)) * pop.coerceIn(0f, 1f)
                        val phase = clockMs.longValue / 2600f * 2f * kotlin.math.PI.toFloat() - index * 0.9f
                        translationY = sin(phase) * 1.8.dp.toPx()
                    }
                    .drawBehind {
                        val fill = fills[index].floatValue
                        val glow = glows[index].floatValue
                        val radius = size.minDimension / 2f
                        if (glow > 0.01f) {
                            val glowRadius = radius * 2.8f
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        color.copy(alpha = 0.65f * glow),
                                        Color.Transparent,
                                    ),
                                    center = center,
                                    radius = glowRadius,
                                ),
                                radius = glowRadius,
                            )
                        }
                        drawCircle(color.copy(alpha = 0.75f + 0.25f * fill), radius)
                    },
            )
            if (index < 2) Spacer(modifier = Modifier.size(7.dp))
        }
    }
}

private fun interludeSmoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * Línea de la tira que, si no cabe, se desliza en horizontal siguiendo el
 * carácter que se está cantando. El principio se queda quieto hasta que la
 * voz pasa el ancla de lectura; el final se detiene cuando ya se ve entero.
 */
@Composable
private fun TimeFollowLyricLine(
    line: StructuredLyricLine,
    clock: MutableLongState,
    textStyle: TextStyle,
    glowRoom: Dp,
    color: Color = Color.White,
    centerWhenFits: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var measured by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
    var viewport by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val glowPx = with(density) { glowRoom.toPx() }
    val fadePx = with(density) { 28.dp.toPx() }
    val path = remember(line, measured, viewport, glowPx, centerWhenFits) {
        lyricFollowPath(line, measured, viewport, glowPx, centerWhenFits)
    }

    Box(
        modifier = modifier
            .onSizeChanged { viewport = it.width }
            .clipToBounds()
            .graphicsLayer {
                compositingStrategy = if (path.overflow > 1f) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
            }
            .drawWithContent {
                drawContent()
                if (path.overflow <= 1f || size.width <= 1f) return@drawWithContent
                val offset = path.offsetAt(clock.longValue)
                val fade = fadePx.coerceAtMost(size.width * 0.22f)
                val left = fade * (offset / fade).coerceIn(0f, 1f)
                val hiddenRight = path.overflow - offset
                val right = fade * (hiddenRight / fade).coerceIn(0f, 1f)
                val width = size.width
                if (left > 0.5f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            (left / width).coerceIn(0f, 1f) to Color.Black,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
                if (right > 0.5f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            ((width - right) / width).coerceIn(0f, 1f) to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                translationX = if (path.overflow > 1f) -path.offsetAt(clock.longValue) else path.restX
            },
        ) {
            SweptLyricLine(
                line = line,
                clock = clock,
                style = textStyle,
                dimAlpha = 0.45f,
                glowAlpha = GLOW_ALPHA,
                glowRadius = GLOW_RADIUS_DP,
                glowRoom = glowRoom,
                feather = true,
                rise = true,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Visible,
                matchParentWidth = false,
                onMeasured = { measured = it },
                modifier = Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true),
            )
        }
    }
}

/**
 * Recorrido horizontal de una línea que no cabe. Se calcula una vez por línea: en cada fotograma
 * solo se consulta [track], sin volver a medir el texto.
 */
private class LyricFollowPath(
    val restX: Float,
    val overflow: Float,
    private val track: LyricScrollTrack?,
) {
    fun offsetAt(positionMs: Long): Float = track?.offsetAt(positionMs) ?: 0f
}

private fun lyricFollowPath(
    line: StructuredLyricLine,
    layout: TextLayoutResult?,
    viewportPx: Int,
    glowPx: Float,
    centerWhenFits: Boolean,
): LyricFollowPath {
    val view = viewportPx.toFloat()
    if (layout == null || view <= 1f || layout.layoutInput.text.isEmpty()) {
        return LyricFollowPath(0f, 0f, null)
    }
    val block = layout.size.width.toFloat() + glowPx * 2f
    val overflow = block - view
    if (overflow <= 2f) {
        val shift = when {
            line.lane == LyricLane.RIGHT -> (view - block).coerceAtLeast(0f)
            centerWhenFits || line.lane == LyricLane.DUET -> ((view - block) / 2f).coerceAtLeast(0f)
            else -> 0f
        }
        return LyricFollowPath(shift, 0f, null)
    }
    val rtl = layout.lineCount > 0 &&
        layout.getParagraphDirection(0) == ResolvedTextDirection.Rtl
    val anchor = view * if (rtl) 0.62f else 0.38f
    val track = buildLyricScrollTrack(line.startMs, line.endMs) { positionMs ->
        val caret = glowPx + lyricCaretX(layout, lyricFollowRevealed(line, positionMs))
        (caret - anchor).coerceIn(0f, overflow)
    }
    return LyricFollowPath(0f, overflow, track)
}

private fun lyricFollowRevealed(line: StructuredLyricLine, positionMs: Long): Float {
    val text = if (line.words.isEmpty()) line.text else buildLineText(line.words)
    if (text.isEmpty()) return 0f
    if (line.words.isNotEmpty()) {
        return revealedChars(text, line.words, line.startMs, positionMs).coerceIn(0f, text.length.toFloat())
    }
    val span = (line.endMs - line.startMs).coerceAtLeast(1L)
    val through = ((positionMs - line.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    return through * text.length
}

private fun lyricCaretX(layout: TextLayoutResult, revealed: Float): Float {
    val length = layout.layoutInput.text.length
    if (length <= 0) return 0f
    val pos = revealed.coerceIn(0f, length.toFloat())
    val index = pos.toInt().coerceIn(0, length)
    val start = layout.getHorizontalPosition(index, usePrimaryDirection = true)
    val fraction = pos - index
    if (index >= length || fraction <= 0f) return start
    val end = layout.getHorizontalPosition((index + 1).coerceAtMost(length), usePrimaryDirection = true)
    return start + (end - start) * fraction
}

/**
 * SweptLyricLine: el render de texto exacto de BitChord.
 *
 * Tres copias del mismo `Text` — apagada, bloom difuminado y encendida — todas
 * alimentadas por un único `TextLayoutResult`, con el barrido por caracteres
 * fraccionarios, la elevación cortada por palabra y las palabras sostenidas
 * animadas letra a letra.
 */
@Composable
internal fun SweptLyricLine(
    line: StructuredLyricLine,
    clock: MutableLongState,
    style: TextStyle,
    dimAlpha: Float,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    glowAlpha: Float = 0f,
    glowRadius: Dp = GLOW_RADIUS_DP,
    glowRoom: Dp = 0.dp,
    feather: Boolean = false,
    rise: Boolean = true,
    color: Color = Color.White,
    matchParentWidth: Boolean = true,
    onMeasured: (TextLayoutResult) -> Unit = {},
) {
    SweptLyricLine(
        line = line,
        clock = clock,
        style = style,
        dimAlpha = { dimAlpha },
        glowAlpha = { glowAlpha },
        color = { color },
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        glowRadius = glowRadius,
        glowRoom = glowRoom,
        feather = feather,
        rise = rise,
        matchParentWidth = matchParentWidth,
        onMeasured = onMeasured,
    )
}

/** La misma línea con brillo y color leídos al dibujar: animarlos no recompone ni vuelve a medir el texto. */
@Composable
internal fun SweptLyricLine(
    line: StructuredLyricLine,
    clock: MutableLongState,
    style: TextStyle,
    dimAlpha: () -> Float,
    glowAlpha: () -> Float,
    color: () -> Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    glowRadius: Dp = GLOW_RADIUS_DP,
    glowRoom: Dp = 0.dp,
    feather: Boolean = false,
    rise: Boolean = true,
    matchParentWidth: Boolean = true,
    onMeasured: (TextLayoutResult) -> Unit = {},
) {
    val words = line.words
    val text = remember(line.text, words) {
        if (words.isEmpty()) line.text else buildLineText(words)
    }
    val spans = remember(text, words) { wordSpans(text, words) }
    val sweeps = remember(words, spans) { sweepSpans(words, spans) }
    val growing = remember(words) { growingWords(words) }

    val animatesFrom = remember(line.startMs, words) { animatesFromMs(line.startMs, words) }
    val animatesUntil = remember(line.endMs, words, growing) {
        animatesUntilMs(line.endMs, words, growing)
    }

    val growth = remember { CharGrowth() }
    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }

    val phase = remember(line, clock) {
        derivedStateOf(structuralEqualityPolicy()) {
            val now = clock.longValue
            when {
                now < animatesFrom -> PHASE_BEFORE
                now > animatesUntil -> PHASE_AFTER
                else -> PHASE_MOVING
            }
        }
    }

    val drawnAt: () -> Long = {
        when (phase.value) {
            PHASE_MOVING -> clock.longValue
            PHASE_BEFORE -> animatesFrom - 1L
            else -> animatesUntil + 1L
        }
    }

    val peak = with(LocalDensity.current) { WORD_RISE_DP.toPx() }
    val alignedStyle = style.copy(
        textAlign = if (matchParentWidth) line.lane.toTextAlign() else TextAlign.Start,
    )
    val lineCount = if (matchParentWidth) maxLines else 1
    val lineOverflow = if (matchParentWidth) overflow else TextOverflow.Visible
    val widthMod = if (matchParentWidth) {
        Modifier.fillMaxWidth()
    } else {
        Modifier.wrapContentWidth(align = Alignment.Start, unbounded = true)
    }

    // Se lleva a las dos copias desde la misma aritmética, que es lo que las
    // mantiene una encima de la otra y lo que mueve el cuadro terminado.
    val riseAgainst: (Modifier) -> Modifier = { inner ->
        if (!rise) {
            inner
        } else {
            Modifier
                .drawWithContent {
                    val measured = layout
                    if (measured == null || words.isEmpty()) {
                        drawContent()
                    } else {
                        riseWith(
                            layout = measured,
                            words = words,
                            growing = growing,
                            positionMs = drawnAt(),
                            peak = peak,
                            growth = growth,
                        )
                    }
                }
                .then(inner)
        }
    }

    val latestGlow by rememberUpdatedState(glowAlpha)
    val glows by remember { derivedStateOf { latestGlow() > 0.01f } }

    val sweep = Modifier.drawWithContent {
        val position = drawnAt()
        when {
            position >= line.endMs -> drawContent()
            position <= line.startMs -> Unit
            else -> layout?.let {
                sweepTo(
                    layout = it,
                    revealedChars = revealedChars(text, words, line.startMs, position),
                    spans = sweeps,
                    feather = feather,
                )
            }
        }
    }

    Box(
        modifier = if (glowRoom > 0.dp) modifier.padding(glowRoom) else modifier,
        contentAlignment = AbsoluteAlignment.TopLeft,
    ) {
        // 1. Apagada. Sube con la encendida: si se quedara quieta, el borde del barrido se vería doble.
        // Una línea más ancha que su hueco necesita capa propia: sin ella, Android descarta los trozos
        // recortados que empiezan fuera de ese hueco, aunque el desplazamiento ya los haya traído a la vista.
        BasicText(
            text = text,
            style = alignedStyle,
            color = { color().copy(alpha = dimAlpha()) },
            maxLines = lineCount,
            softWrap = matchParentWidth,
            overflow = lineOverflow,
            onTextLayout = {
                layout = it
                onMeasured(it)
            },
            modifier = riseAgainst(if (matchParentWidth) widthMod else widthMod.graphicsLayer()),
        )

        // 2. Bloom
        if (glows) {
            BasicText(
                text = text,
                style = alignedStyle,
                color = { color() },
                maxLines = lineCount,
                softWrap = matchParentWidth,
                overflow = lineOverflow,
                modifier = widthMod
                    .graphicsLayer { alpha = latestGlow() }
                    .blur(glowRadius, BlurredEdgeTreatment.Unbounded)
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val measured = layout ?: return@drawWithContent
                        glowGrown(
                            layout = measured,
                            words = words,
                            growing = growing,
                            positionMs = drawnAt(),
                            peak = peak,
                            growth = growth,
                        )
                    },
            )
        }

        // 3. Encendida
        BasicText(
            text = text,
            style = alignedStyle,
            color = { color() },
            maxLines = lineCount,
            softWrap = matchParentWidth,
            overflow = lineOverflow,
            modifier = riseAgainst(
                widthMod
                    .graphicsLayer {
                        compositingStrategy = if (feather) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .then(sweep),
            ),
        )
    }
}
