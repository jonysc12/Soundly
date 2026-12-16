@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.soundly.ui.dynamicisland

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.ui.componentes.ExpandedPlayPauseMotion
import com.soundly.ui.componentes.PlayerLoadingDots
import com.soundly.ui.componentes.PlayerSkipMotion
import com.soundly.ui.componentes.ThinSlider
import com.soundly.ui.componentes.blendOnSurface
import com.soundly.ui.componentes.cachedPlayerTintFromArtwork
import com.soundly.ui.componentes.fadingEdges
import com.soundly.ui.componentes.modernFormatTime
import com.soundly.ui.componentes.playerPressCircle
import com.soundly.ui.componentes.playerTintFromArtwork
import com.soundly.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassStyle
import com.soundly.ui.theme.soundlySoftShadow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Callbacks de interacción de la Isla Dinámica compartidos entre modo interno, servicio global y vista previa.
 */
data class DynamicIslandCallbacks(
    val onToggleExpand: () -> Unit = {},
    val onExpand: () -> Unit = {},
    val onCollapse: () -> Unit = {},
    val onPlayPause: () -> Unit = {},
    val onSkipNext: () -> Unit = {},
    val onSkipPrevious: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onToggleFavorite: () -> Unit = {},
    val onOpenApp: () -> Unit = {},
    val onInteraction: () -> Unit = {},
)

/**
 * Host raíz en modo interno (MainActivity / Settings).
 * Se dibuja por encima de la navegación y pantallas sin pedir permisos del sistema,
 * sincronizado con [DynamicIslandController.shouldShowInAppOverlay] para evitar duplicados
 * cuando el usuario sale de la app y entra el servicio de accesibilidad.
 */
@Composable
fun DynamicIslandInAppHost(
    controller: DynamicIslandController,
    mochiBackdrop: MochiBackdrop?,
    modifier: Modifier = Modifier,
) {
    val shouldShow by controller.shouldShowInAppOverlay.collectAsStateWithLifecycle()
    if (!shouldShow) return

    val state by controller.state.collectAsStateWithLifecycle()
    val cutout = rememberDynamicIslandCutoutMetrics()
    val context = LocalContext.current
    val capabilities = remember(context) { DeviceGraphicsCapabilities.evaluate(context) }

    val callbacks = remember(controller) {
        DynamicIslandCallbacks(
            onToggleExpand = controller::toggleExpanded,
            onExpand = controller::expand,
            onCollapse = controller::collapse,
            onPlayPause = controller::playPause,
            onSkipNext = controller::skipNext,
            onSkipPrevious = controller::skipPrevious,
            onSeek = controller::seekTo,
            onToggleFavorite = controller::toggleFavorite,
            onOpenApp = controller::openSoundlyApp,
            onInteraction = controller::bumpInteraction,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(999f),
    ) {
        // Scrim ligero solo mientras está expandida para contraer al tocar fuera.
        AnimatedVisibility(
            visible = state.isExpanded,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            val collapseLabel = stringResource(R.string.dynamic_island_preview_collapse)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.22f))
                    .semantics {
                        contentDescription = collapseLabel
                        role = Role.Button
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClickLabel = collapseLabel,
                        onClick = controller::collapse,
                    ),
            )
        }

        val prefs = state.preferences
        val compactPillHeight = (cutout.cutoutHeightDp + 6f).coerceIn(34f, 44f)
        val baseTopDp = cutout.pillTopDp(compactPillHeight)
        val finalTopDp = (baseTopDp + prefs.offsetYdp).coerceAtLeast(2f)

        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(x = prefs.offsetXdp.dp, y = finalTopDp.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            DynamicIsland(
                state = state,
                callbacks = callbacks,
                capabilities = capabilities,
                cutout = cutout,
                pillTopDp = finalTopDp,
                mochiBackdrop = mochiBackdrop,
                scaleOverride = prefs.scale,
            )
        }
    }
}

/**
 * Composable único y real de la Isla Dinámica de Soundly.
 *
 * Hereda el lenguaje visual del Reproductor Moderno (carátula con tintado cromático,
 * `ThinSlider`, `ExpandedPlayPauseMotion`, `PlayerSkipMotion`, tipografía con marquee
 * suavizado `fadingEdges`, y pipeline escalonado Mochi Liquid Glass → Vidrio esmerilado → Sólido).
 */
@Composable
fun DynamicIsland(
    state: DynamicIslandState,
    callbacks: DynamicIslandCallbacks,
    capabilities: DeviceGraphicsCapabilities.Report,
    cutout: CutoutMetrics = CutoutMetrics(),
    pillTopDp: Float = 10f,
    mochiBackdrop: MochiBackdrop? = null,
    scaleOverride: Float = state.preferences.scale,
    isPreview: Boolean = false,
    maxWidthDp: Dp = 368.dp,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isDarkTheme = LocalIsDarkTheme.current
    val prefs = state.preferences

    val effectiveStyle = remember(prefs.style, capabilities) {
        capabilities.coerceCompatibleStyle(prefs.style)
    }
    val renderTier = remember(effectiveStyle, prefs.renderMode, capabilities) {
        capabilities.resolveTier(effectiveStyle, prefs.renderMode)
    }

    // Color cromático extraído de la carátula con el mismo algoritmo que el Reproductor Moderno.
    val cachedTint = remember(state.artworkBitmap) {
        cachedPlayerTintFromArtwork(state.artworkBitmap, fallback = Color.Unspecified)
    }
    val artworkTint by produceState(
        initialValue = cachedTint?.takeIf { it != Color.Unspecified } ?: Color(state.accentArgb),
        key1 = state.artworkBitmap,
        key2 = state.accentArgb,
    ) {
        value = if (state.artworkBitmap != null) {
            withContext(Dispatchers.Default) {
                playerTintFromArtwork(state.artworkBitmap, fallback = Color(state.accentArgb))
            }
        } else if (state.accentArgb != 0xFF121212.toInt() && state.accentArgb != 0xFF1C1C1E.toInt()) {
            Color(state.accentArgb)
        } else {
            Color(0xFF7C8CFF)
        }
    }
    val animatedAccent by animateColorAsState(
        targetValue = artworkTint,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "diAccent",
    )

    // Paleta resuelta según estilo visual y tema.
    val palette = rememberIslandPalette(
        style = effectiveStyle,
        renderTier = renderTier,
        accent = animatedAccent,
        isDarkTheme = isDarkTheme,
        hasTrack = state.hasTrack,
    )

    // Curvas físicas de animación según selector de usuario.
    val motionSpec = remember(prefs.animation) { motionSpecFor(prefs.animation) }

    // Progreso unificado en fase (0f = cápsula compacta, 1f = tarjeta expandida) sin saltos snapTo.
    // Permite sobreimpulso natural (Liquid Elastic / Jelly Bounce) o despliegue sedoso (Silk Smooth).
    val expandProgress = remember {
        Animatable(if (state.mode == DynamicIslandMode.EXPANDED) 1f else 0f)
    }
    val activeProgress = remember {
        Animatable(if (state.isActiveContent) 1f else 0f)
    }
    val tapPulse = remember { Animatable(0f) }

    LaunchedEffect(state.mode, prefs.animation) {
        val target = if (state.mode == DynamicIslandMode.EXPANDED) 1f else 0f
        expandProgress.animateTo(
            targetValue = target,
            animationSpec = motionSpec.morphSpring,
        )
    }

    LaunchedEffect(state.isActiveContent, prefs.animation) {
        activeProgress.animateTo(
            targetValue = if (state.isActiveContent) 1f else 0f,
            animationSpec = motionSpec.compactSpring,
        )
    }

    // Feedback elástico de arrastre (swipe horizontal en cápsula / swipe arriba en tarjeta).
    var horizontalDragPx by remember { mutableFloatStateOf(0f) }
    var verticalDragPx by remember { mutableFloatStateOf(0f) }
    val dragOffsetX by animateFloatAsState(
        targetValue = horizontalDragPx,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "diDragX",
    )
    val dragOffsetY by animateFloatAsState(
        targetValue = verticalDragPx,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "diDragY",
    )

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
    ) {
        val availableWidthDp = minOf(maxWidth, maxWidthDp).value.coerceAtLeast(240f)
        val deadZoneDp = if (isPreview) 26f else cutout.centerDeadZoneWidthDp
        val topClearanceDp = if (isPreview) 14f else cutout.expandedTopClearanceDp(pillTopDp)

        val idleW = maxOf(deadZoneDp + 74f, 118f).coerceAtMost(availableWidthDp - 32f)
        val idleH = if (isPreview) 34f else (cutout.cutoutHeightDp + 6f).coerceIn(34f, 44f)

        val activeW = (if (deadZoneDp > 0f) maxOf(deadZoneDp + 116f, 186f) else 224f)
            .coerceAtMost(availableWidthDp - 20f)
        val activeH = if (isPreview) 38f else (cutout.cutoutHeightDp + 8f).coerceIn(38f, 46f)

        val expandedW = minOf(availableWidthDp - 12f, 344f).coerceAtLeast(276f)
        val taskBonus = if (state.activeTask != null) 34f else 0f
        val expandedH = topClearanceDp + 168f + taskBonus

        val actP = activeProgress.value.coerceIn(0f, 1f)
        val compactW = idleW + (activeW - idleW) * actP
        val compactH = idleH + (activeH - idleH) * actP
        val compactCorner = compactH / 2f
        val expandedCorner = 34f

        val p = expandProgress.value
        val currentWidthDp = (compactW + (expandedW - compactW) * p)
            .coerceIn(idleW * 0.88f, availableWidthDp)
        val currentHeightDp = (compactH + (expandedH - compactH) * p)
            .coerceAtLeast(idleH * 0.88f)
        val currentCornerDp = (compactCorner + (expandedCorner - compactCorner) * p.coerceIn(0f, 1.15f))
            .coerceIn(14f, currentHeightDp / 2f)
        val currentCornerPx = with(density) { currentCornerDp.dp.toPx() }

        val effectiveScale = scaleOverride.coerceIn(0.80f, 1.25f)
        val swipeThresholdPx = with(density) { 42.dp.toPx() }
        val collapseThresholdPx = with(density) { 38.dp.toPx() }

        val islandTitle = stringResource(R.string.dynamic_island_title)
        val expandActionLabel = stringResource(R.string.dynamic_island_preview_expand)
        val compactPillDescription = when {
            state.hasTrack && state.artist.isNotBlank() -> "$islandTitle: ${state.title}, ${state.artist}"
            state.hasTrack -> "$islandTitle: ${state.title}"
            state.activeTask != null -> "$islandTitle: ${state.activeTask.title}"
            else -> islandTitle
        }

        // Gestos de la cápsula compacta + TalkBack semantics.
        val gestureModifier = Modifier
            .pointerInput(state.mode, state.hasTrack, state.canSkipNext, state.canSkipPrevious) {
                if (state.mode == DynamicIslandMode.EXPANDED) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (verticalDragPx < -collapseThresholdPx) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                callbacks.onCollapse()
                            }
                            verticalDragPx = 0f
                        },
                        onDragCancel = { verticalDragPx = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            val next = (verticalDragPx + dragAmount * 0.45f).coerceIn(-120f, 24f)
                            verticalDragPx = next
                            callbacks.onInteraction()
                        },
                    )
                } else if (state.hasTrack) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            when {
                                horizontalDragPx < -swipeThresholdPx && state.canSkipNext -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    callbacks.onSkipNext()
                                }
                                horizontalDragPx > swipeThresholdPx && state.canSkipPrevious -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    callbacks.onSkipPrevious()
                                }
                            }
                            horizontalDragPx = 0f
                        },
                        onDragCancel = { horizontalDragPx = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            horizontalDragPx = (horizontalDragPx + dragAmount * 0.35f).coerceIn(-90f, 90f)
                        },
                    )
                }
            }
            .then(
                if (state.mode != DynamicIslandMode.EXPANDED) {
                    Modifier
                        .semantics(mergeDescendants = true) {
                            contentDescription = compactPillDescription
                            role = Role.Button
                        }
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = expandActionLabel,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (!state.isActiveContent) {
                                    scope.launch {
                                        tapPulse.animateTo(1f, spring(dampingRatio = 0.65f, stiffness = 700f))
                                        tapPulse.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 360f))
                                    }
                                }
                                callbacks.onToggleExpand()
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                callbacks.onExpand()
                            },
                        )
                } else {
                    Modifier
                }
            )

        val shape = MochiRoundedRectangle(currentCornerDp.dp)
        // Solo aplicamos sombra Material cuando NO usamos MochiGlassSurface (Mochi dibuja su propia
        // sombra óptica y poner .shadow() detrás de un cristal transparente ensucia la refracción).
        val useOuterShadow = renderTier != IslandRenderTier.MOCHI_LIQUID_GLASS
        val elevationDp = (8f + 14f * p.coerceIn(0f, 1f)).dp

        // Estiramiento orgánico continuo en el punto medio del recorrido (cero saltos instantáneos al tocar).
        val midFlightWave = sin(p.coerceIn(0f, 1f) * PI).toFloat()
        val pulseBoost = tapPulse.value * 0.045f
        val fluidStretchX = 1f + midFlightWave * motionSpec.liquidStretchFactor + pulseBoost
        val fluidStretchY = 1f - midFlightWave * (motionSpec.liquidStretchFactor * 0.55f) - pulseBoost * 0.4f

        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = effectiveScale * fluidStretchX
                    scaleY = effectiveScale * fluidStretchY
                    translationX = dragOffsetX
                    translationY = dragOffsetY
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .size(width = currentWidthDp.dp, height = currentHeightDp.dp)
                .then(
                    if (useOuterShadow) {
                        Modifier.shadow(
                            elevation = elevationDp,
                            shape = shape,
                            ambientColor = palette.shadowColor,
                            spotColor = palette.shadowColor,
                        )
                    } else {
                        Modifier
                    }
                )
                .then(gestureModifier),
        ) {
            DynamicIslandSurface(
                shape = shape,
                cornerRadius = currentCornerDp.dp,
                cornerRadiusPx = { currentCornerPx },
                style = effectiveStyle,
                renderTier = renderTier,
                palette = palette,
                accentColor = animatedAccent,
                mochiBackdrop = mochiBackdrop,
                shadowScale = { 0.72f + 0.28f * p.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    // Contenido compacto (Reposo / Activo): mantiene su tamaño natural sin estirarse
                    // y se disuelve limpiamente durante el primer 28% de la expansión.
                    val compactAlpha = (1f - p.coerceIn(0f, 1f) * 3.4f).coerceIn(0f, 1f)
                    if (compactAlpha > 0.01f) {
                        val compactScale = 1f - (1f - compactAlpha) * 0.10f
                        Box(
                            modifier = Modifier
                                .requiredSize(width = compactW.dp, height = compactH.dp)
                                .graphicsLayer {
                                    alpha = compactAlpha
                                    scaleX = compactScale
                                    scaleY = compactScale
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.isActiveContent) {
                                CompactActiveCapsuleContent(
                                    state = state,
                                    palette = palette,
                                    accentColor = animatedAccent,
                                    deadZoneDp = deadZoneDp,
                                )
                            } else {
                                IdleCapsuleContent(
                                    palette = palette,
                                    deadZoneDp = deadZoneDp,
                                )
                            }
                        }
                    }

                    // Contenido expandido: florece con suavidad desde el centro superior dentro del
                    // recorte fluido de la cápsula, sin cortes ni saltos de layout.
                    if (p > 0.06f) {
                        val reveal = ((p - 0.20f) / 0.74f).coerceIn(0f, 1f)
                        val expScale = 0.88f + 0.12f * reveal
                        val expShiftY = (1f - reveal) * with(density) { (-12).dp.toPx() }
                        Box(
                            modifier = Modifier
                                .requiredSize(width = expandedW.dp, height = expandedH.dp)
                                .graphicsLayer {
                                    alpha = reveal
                                    scaleX = expScale
                                    scaleY = expScale
                                    translationY = expShiftY
                                    transformOrigin = TransformOrigin(0.5f, 0f)
                                },
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            ExpandedIslandCardContent(
                                state = state,
                                callbacks = callbacks,
                                palette = palette,
                                accentColor = animatedAccent,
                                topClearanceDp = topClearanceDp,
                                staggeredReveal = prefs.animation == DynamicIslandAnimation.JELLY_BOUNCE,
                                isPreview = isPreview,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Pipeline de renderizado escalonado: Mochi (Nivel 1) → Haze (Nivel 2) → Sólido (Nivel 3)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun DynamicIslandSurface(
    shape: Shape,
    cornerRadius: Dp,
    cornerRadiusPx: () -> Float,
    style: DynamicIslandStyle,
    renderTier: IslandRenderTier,
    palette: IslandVisualPalette,
    accentColor: Color,
    mochiBackdrop: MochiBackdrop?,
    shadowScale: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    when (renderTier) {
        IslandRenderTier.MOCHI_LIQUID_GLASS,
        IslandRenderTier.MOCHI_FROSTED_GLASS -> {
            // Mochi Glass real con shader AGSL (Liquid Glass o Vidrio esmerilado) y RenderEffect en Android 12.
            val isFrosted = renderTier == IslandRenderTier.MOCHI_FROSTED_GLASS
            val glassMaterial = remember(
                isFrosted,
                style,
                palette.glassTint,
                palette.frostedBase,
                palette.frostedAlpha,
                palette.solidBase,
            ) {
                if (isFrosted) {
                    MochiGlass(
                        style = MochiGlassStyle.Frosted,
                        tint = palette.frostedBase.copy(alpha = palette.frostedAlpha),
                        adaptive = false,
                        fallback = palette.solidBase,
                    )
                } else {
                    MochiGlass(
                        style = if (style == DynamicIslandStyle.FROSTED_MINIMAL) {
                            MochiGlassStyle.Thick
                        } else {
                            MochiGlassStyle.Regular
                        },
                        tint = palette.glassTint,
                        adaptive = false,
                        fallback = palette.solidBase,
                    )
                }
            }

            if (mochiBackdrop != null) {
                MochiGlassSurface(
                    modifier = modifier.soundlySoftShadow(
                        cornerRadius = cornerRadius,
                        visibility = shadowScale,
                    ),
                    material = glassMaterial,
                    backdrop = mochiBackdrop,
                    cornerRadius = cornerRadius,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(width = palette.rimWidth, brush = palette.rimBrush, shape = shape),
                        content = content,
                    )
                }
            } else {
                // En el overlay global del sistema (donde no existe un hermano Compose del fondo),
                // sintetizamos un MochiBackdrop luminoso de alto contraste para que el motor de Mochi
                // produzca refracción o esmerilado real sobre cualquier app.
                val localBackdrop = rememberMochiBackdrop(background = palette.solidBase)
                Box(modifier = modifier.clip(shape)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .mochiBackdropSource(localBackdrop),
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRect(brush = if (isFrosted) palette.frostedFallbackBrush else palette.solidBrush)
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(accentColor.copy(alpha = 0.65f), Color.Transparent),
                                    center = Offset(size.width * 0.22f, size.height * 0.28f),
                                    radius = size.maxDimension * 0.45f,
                                ),
                                center = Offset(size.width * 0.22f, size.height * 0.28f),
                                radius = size.maxDimension * 0.45f,
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(Color.White.copy(alpha = 0.32f), Color.Transparent),
                                    center = Offset(size.width * 0.80f, size.height * 0.72f),
                                    radius = size.maxDimension * 0.42f,
                                ),
                                center = Offset(size.width * 0.80f, size.height * 0.72f),
                                radius = size.maxDimension * 0.42f,
                            )
                        }
                    }
                    MochiGlassSurface(
                        modifier = Modifier
                            .fillMaxSize()
                            .soundlySoftShadow(
                                cornerRadius = cornerRadius,
                                visibility = shadowScale,
                            ),
                        material = glassMaterial,
                        backdrop = localBackdrop,
                        cornerRadius = cornerRadius,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .border(width = palette.rimWidth, brush = palette.rimBrush, shape = shape),
                            content = content,
                        )
                    }
                }
            }
        }

        IslandRenderTier.SOLID -> {
            // Superficie sólida/tonal de alto rendimiento (también usada por Obsidian OLED).
            Box(
                modifier = modifier
                    .clip(shape)
                    .background(palette.solidBrush, shape)
                    .border(width = palette.rimWidth, brush = palette.rimBrush, shape = shape),
                content = content,
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Estado 1: Reposo (Cápsula compacta minimalista)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun IdleCapsuleContent(
    palette: IslandVisualPalette,
    deadZoneDp: Float,
) {
    val pulseTransition = rememberInfiniteTransition(label = "diIdlePulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "diIdleDot",
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Slot izquierdo: indicador ambiental sutil de Soundly
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(palette.accent.copy(alpha = dotAlpha)),
            )
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = palette.secondaryInk.copy(alpha = 0.72f),
                modifier = Modifier.size(13.dp),
            )
        }

        if (deadZoneDp > 0f) {
            Spacer(modifier = Modifier.width(deadZoneDp.dp))
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        // Slot derecho: mini espectrograma inactivo
        AudioWaveformBars(
            isPlaying = false,
            color = palette.secondaryInk.copy(alpha = 0.50f),
            barCount = 4,
            modifier = Modifier.size(width = 18.dp, height = 13.dp),
        )
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Estado 2: Activo Compacto (Cápsula dinámica con slots izquierdo/derecho)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun CompactActiveCapsuleContent(
    state: DynamicIslandState,
    palette: IslandVisualPalette,
    accentColor: Color,
    deadZoneDp: Float,
) {
    val artScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.90f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "diCompactArtScale",
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Slot izquierdo: carátula miniatura (o icono de tarea si no hay música)
        Box(
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = artScale
                    scaleY = artScale
                },
            contentAlignment = Alignment.Center,
        ) {
            if (state.hasTrack) {
                IslandArtwork(
                    artworkUri = state.artworkUri,
                    artworkBitmap = state.artworkBitmap,
                    title = state.title,
                    accent = accentColor,
                    cornerRadius = 7.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (state.activeTask != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(palette.accent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = iconForTask(state.activeTask.kind),
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        // Zona central despejada alrededor de la cámara frontal (o título mini si no hay cámara centrada)
        if (deadZoneDp > 0f) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                // Solo mostramos una pista ultra sutil si sobra espacio a los lados de la lente
            }
            Spacer(modifier = Modifier.width(deadZoneDp.dp))
            Spacer(modifier = Modifier.weight(1f))
        } else {
            Spacer(modifier = Modifier.width(9.dp))
            Text(
                text = state.title.ifBlank { state.activeTask?.title.orEmpty() },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                ),
                color = palette.primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .fadingEdges(width = 10.dp, start = false, end = true),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }

        // Slot derecho: ondas de audio animadas, puntos de carga o progreso circular
        Box(
            modifier = Modifier.size(width = 26.dp, height = 22.dp),
            contentAlignment = Alignment.Center,
        ) {
            val task = state.activeTask
            when {
                task?.progress != null && !state.isPlaying -> {
                    CircularProgressIndicator(
                        progress = { task.progress.coerceIn(0.05f, 1f) },
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.2.dp,
                        color = palette.accent,
                        trackColor = palette.primaryInk.copy(alpha = 0.16f),
                        strokeCap = StrokeCap.Round,
                    )
                }
                state.isLoading || state.isBuffering -> {
                    PlayerLoadingDots(
                        color = palette.accent,
                        dotSize = 3.5.dp,
                        spaceBetween = 2.dp,
                    )
                }
                state.isPlaying -> {
                    AudioWaveformBars(
                        isPlaying = true,
                        color = palette.accent,
                        barCount = 4,
                        modifier = Modifier.size(width = 20.dp, height = 15.dp),
                    )
                }
                state.hasTrack -> {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { state.progressFraction.coerceIn(0.04f, 1f) },
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent.copy(alpha = 0.85f),
                            trackColor = palette.primaryInk.copy(alpha = 0.16f),
                            strokeCap = StrokeCap.Round,
                        )
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = palette.primaryInk.copy(alpha = 0.85f),
                            modifier = Modifier.size(10.dp),
                        )
                    }
                }
                else -> {
                    AudioWaveformBars(
                        isPlaying = false,
                        color = palette.accent,
                        barCount = 4,
                        modifier = Modifier.size(width = 18.dp, height = 14.dp),
                    )
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Estado 3: Expandido (Cuadradito / Tarjeta interactiva con ADN de Reproductor Moderno)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun ExpandedIslandCardContent(
    state: DynamicIslandState,
    callbacks: DynamicIslandCallbacks,
    palette: IslandVisualPalette,
    accentColor: Color,
    topClearanceDp: Float,
    staggeredReveal: Boolean,
    isPreview: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    // Revelado escalonado cuando el usuario selecciona Jelly Bounce.
    var stage1 by remember(staggeredReveal) { mutableStateOf(!staggeredReveal) }
    var stage2 by remember(staggeredReveal) { mutableStateOf(!staggeredReveal) }
    var stage3 by remember(staggeredReveal) { mutableStateOf(!staggeredReveal) }
    LaunchedEffect(staggeredReveal) {
        if (staggeredReveal) {
            stage1 = true
            delay(55)
            stage2 = true
            delay(60)
            stage3 = true
        } else {
            stage1 = true
            stage2 = true
            stage3 = true
        }
    }

    val headerAlpha by animateFloatAsState(if (stage1) 1f else 0f, tween(210), label = "st1a")
    val headerShift by animateFloatAsState(if (stage1) 0f else 10f, spring(0.65f, 400f), label = "st1y")
    val scrubAlpha by animateFloatAsState(if (stage2) 1f else 0f, tween(220), label = "st2a")
    val scrubShift by animateFloatAsState(if (stage2) 0f else 14f, spring(0.62f, 380f), label = "st2y")
    val controlsAlpha by animateFloatAsState(if (stage3) 1f else 0f, tween(230), label = "st3a")
    val controlsShift by animateFloatAsState(if (stage3) 0f else 18f, spring(0.58f, 360f), label = "st3y")

    // Estado de scrub local para deslizar la barra suavemente sin tirones.
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(state.progressFraction) }
    val shownFractionProvider: () -> Float = remember(state.progressFraction, isScrubbing, scrubValue) {
        { if (isScrubbing) scrubValue else state.progressFraction }
    }
    val artworkScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.92f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 340f),
        label = "diExpArtScale",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = 18.dp,
                end = 18.dp,
                top = topClearanceDp.dp,
                bottom = 14.dp,
            ),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 1. Cabecera: Carátula + Título/Artista con marquee + Ondas de audio
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = headerAlpha
                    translationY = headerShift
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .graphicsLayer {
                        scaleX = artworkScale
                        scaleY = artworkScale
                    }
                    .shadow(8.dp, RoundedCornerShape(14.dp), ambientColor = Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbacks.onOpenApp()
                        },
                    ),
            ) {
                IslandArtwork(
                    artworkUri = state.artworkUri,
                    artworkBitmap = state.artworkBitmap,
                    title = state.title,
                    accent = accentColor,
                    cornerRadius = 14.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = state.title.ifBlank { stringResource(R.string.dynamic_island_idle_title) },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp,
                    ),
                    color = palette.primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fadingEdges(width = 16.dp, start = false, end = true)
                        .basicMarquee(iterations = Int.MAX_VALUE),
                )
                Text(
                    text = state.artist.ifBlank { stringResource(R.string.dynamic_island_idle_subtitle) },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                    ),
                    color = palette.tintedSecondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fadingEdges(width = 14.dp, start = false, end = true)
                        .basicMarquee(iterations = Int.MAX_VALUE),
                )
            }

            // Indicador vivo de ondas a la derecha (estilo iOS Now Playing)
            AudioWaveformBars(
                isPlaying = state.isPlaying,
                color = palette.accent,
                barCount = 5,
                modifier = Modifier
                    .padding(end = 2.dp)
                    .size(width = 24.dp, height = 18.dp),
            )
        }

        // Franja opcional de tarea activa (descarga / importación / AutoMix / temporizador)
        val task = state.activeTask
        if (task != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.chipContainer)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = iconForTask(task.kind),
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = if (task.subtitle.isNotBlank()) "${task.title} · ${task.subtitle}" else task.title,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.primaryInk.copy(alpha = 0.90f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (task.progress != null) {
                    LinearProgressIndicator(
                        progress = { task.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .width(46.dp)
                            .height(4.dp)
                            .clip(CircleShape),
                        color = palette.accent,
                        trackColor = palette.primaryInk.copy(alpha = 0.18f),
                    )
                }
            }
        }

        // 2. Barra de progreso interactiva (ThinSlider del Reproductor Moderno) + tiempos tabulares
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = scrubAlpha
                    translationY = scrubShift
                },
        ) {
            ThinSlider(
                value = shownFractionProvider,
                onValueChange = { frac ->
                    isScrubbing = true
                    scrubValue = frac
                    callbacks.onInteraction()
                },
                onValueChangeFinished = {
                    val targetMs = (scrubValue * state.durationMs).toLong().coerceIn(0L, state.durationMs)
                    isScrubbing = false
                    callbacks.onSeek(targetMs)
                },
                loading = state.isLoading || state.isBuffering,
                idleHeight = 5.dp,
                activeHeight = 9.dp,
                activeColor = palette.sliderActive,
                inactiveColor = palette.sliderInactive,
                vibrant = false,
            )
            val displayedMs = if (isScrubbing) {
                (scrubValue * state.durationMs).toLong()
            } else {
                state.positionMs
            }
            val remainingMs = (state.durationMs - displayedMs).coerceAtLeast(0L)
            val timeStyle = MaterialTheme.typography.labelSmall.copy(
                fontFeatureSettings = "tnum",
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = (-8).dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = modernFormatTime(displayedMs),
                    style = timeStyle,
                    color = palette.secondaryInk,
                    maxLines = 1,
                )
                Text(
                    text = "-" + modernFormatTime(remainingMs),
                    style = timeStyle,
                    color = palette.secondaryInk,
                    maxLines = 1,
                )
            }
        }

        // 3. Controles de reproducción heredados del Reproductor Moderno
        var prevTrigger by remember { mutableIntStateOf(0) }
        var nextTrigger by remember { mutableIntStateOf(0) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = controlsAlpha
                    translationY = controlsShift
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Favorito
            IslandIconAction(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    callbacks.onToggleFavorite()
                },
                color = palette.primaryInk,
            ) {
                Icon(
                    imageVector = if (state.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = stringResource(R.string.cd_favorite),
                    tint = if (state.isFavorite) palette.accent else palette.secondaryInk,
                    modifier = Modifier.size(21.dp),
                )
            }

            // Anterior (PlayerSkipMotion del Reproductor Moderno)
            val prevInteraction = remember { MutableInteractionSource() }
            val prevPressed by prevInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .playerPressCircle(
                        pressed = prevPressed && (state.canSkipPrevious || isPreview),
                        color = palette.primaryInk,
                        diameter = 40.dp,
                    )
                    .clickable(
                        interactionSource = prevInteraction,
                        indication = null,
                        role = Role.Button,
                        enabled = state.canSkipPrevious || isPreview,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            prevTrigger++
                            callbacks.onSkipPrevious()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PlayerSkipMotion(
                    forward = false,
                    trigger = prevTrigger,
                    color = palette.primaryInk.copy(alpha = if (state.canSkipPrevious || isPreview) 0.94f else 0.35f),
                    iconSize = 28.dp,
                    pressed = prevPressed,
                    contentDescription = stringResource(R.string.cd_previous),
                    modifier = Modifier.graphicsLayer { scaleY = 0.85f },
                )
            }

            // Play / Pause (ExpandedPlayPauseMotion del Reproductor Moderno)
            val playInteraction = remember { MutableInteractionSource() }
            val playPressed by playInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .playerPressCircle(
                        pressed = playPressed,
                        color = palette.primaryInk,
                        diameter = 48.dp,
                    )
                    .clickable(
                        interactionSource = playInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            callbacks.onPlayPause()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(
                        color = palette.primaryInk,
                        strokeWidth = 2.6.dp,
                        modifier = Modifier.size(26.dp),
                    )
                } else {
                    ExpandedPlayPauseMotion(
                        playing = state.isPlaying,
                        color = palette.primaryInk,
                        iconSize = 36.dp,
                        pressed = playPressed,
                        playDescription = stringResource(R.string.cd_play),
                        pauseDescription = stringResource(R.string.cd_pause),
                    )
                }
            }

            // Siguiente (PlayerSkipMotion del Reproductor Moderno)
            val nextInteraction = remember { MutableInteractionSource() }
            val nextPressed by nextInteraction.collectIsPressedAsState()
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .playerPressCircle(
                        pressed = nextPressed && (state.canSkipNext || isPreview),
                        color = palette.primaryInk,
                        diameter = 40.dp,
                    )
                    .clickable(
                        interactionSource = nextInteraction,
                        indication = null,
                        role = Role.Button,
                        enabled = state.canSkipNext || isPreview,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            nextTrigger++
                            callbacks.onSkipNext()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PlayerSkipMotion(
                    forward = true,
                    trigger = nextTrigger,
                    color = palette.primaryInk.copy(alpha = if (state.canSkipNext || isPreview) 0.94f else 0.35f),
                    iconSize = 28.dp,
                    pressed = nextPressed,
                    contentDescription = stringResource(R.string.cd_next),
                    modifier = Modifier.graphicsLayer { scaleY = 0.85f },
                )
            }

            // Abrir Soundly / Contraer en vista previa
            IslandIconAction(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (isPreview) callbacks.onCollapse() else callbacks.onOpenApp()
                },
                color = palette.primaryInk,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.dynamic_island_open_app),
                    tint = palette.secondaryInk,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun IslandIconAction(
    onClick: () -> Unit,
    color: Color,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(38.dp)
            .playerPressCircle(pressed = pressed, color = color, diameter = 36.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// Carátula y Visualizador de Ondas de Audio
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun IslandArtwork(
    artworkUri: android.net.Uri?,
    artworkBitmap: android.graphics.Bitmap?,
    title: String,
    accent: Color,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val context = LocalContext.current
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        accent.copy(alpha = 0.55f),
                        accent.copy(alpha = 0.22f),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        val safeBitmap = artworkBitmap?.takeIf { !it.isRecycled }
        when {
            safeBitmap != null -> {
                val imageBitmap = remember(safeBitmap) { safeBitmap.asImageBitmap() }
                Image(
                    bitmap = imageBitmap,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            artworkUri != null -> {
                val request = remember(context, artworkUri) {
                    ImageRequest.Builder(context)
                        .data(artworkUri)
                        .size(160)
                        .crossfade(160)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.fillMaxSize(0.55f),
                )
            }
        }
    }
}

/**
 * Visualizador orgánico de barras de audio fluidas estilo iOS Dynamic Island.
 * Cuando [isPlaying] es false no lanza animaciones infinitas (0 coste de CPU/GPU en pausa/reposo).
 */
@Composable
private fun AudioWaveformBars(
    isPlaying: Boolean,
    color: Color,
    barCount: Int = 4,
    modifier: Modifier = Modifier,
) {
    if (!isPlaying) {
        Canvas(modifier = modifier) {
            if (size.width < 2f || size.height < 2f) return@Canvas
            val count = barCount.coerceAtLeast(3)
            val gap = size.width * 0.14f
            val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
            val restFractions = floatArrayOf(0.32f, 0.55f, 0.42f, 0.62f, 0.36f)
            for (i in 0 until count) {
                val h = size.height * restFractions[i % restFractions.size]
                val x = i * (barW + gap)
                val y = (size.height - h) / 2f
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }
        return
    }

    val transition = rememberInfiniteTransition(label = "diWaveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "diWavePhase",
    )

    Canvas(modifier = modifier) {
        if (size.width < 2f || size.height < 2f) return@Canvas
        val count = barCount.coerceAtLeast(3)
        val gap = size.width * 0.13f
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        for (i in 0 until count) {
            // Mezcla de dos armónicos con desfase por barra para una onda musical viva y orgánica.
            val offset = i * 1.18f
            val wave1 = sin(phase + offset) * 0.5f + 0.5f
            val wave2 = sin(phase * 2f - offset * 0.7f) * 0.5f + 0.5f
            val amp = (0.24f + 0.76f * (wave1 * 0.65f + wave2 * 0.35f)).coerceIn(0.22f, 1f)
            val h = size.height * amp
            val x = i * (barW + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

private fun iconForTask(kind: DynamicIslandTaskKind) = when (kind) {
    DynamicIslandTaskKind.DOWNLOAD -> Icons.Rounded.CloudDownload
    DynamicIslandTaskKind.IMPORT -> Icons.Rounded.PlaylistAdd
    DynamicIslandTaskKind.AUTOMIX -> Icons.Rounded.AutoAwesome
    DynamicIslandTaskKind.VOCAL_PROCESSING -> Icons.Rounded.RecordVoiceOver
    DynamicIslandTaskKind.SLEEP_TIMER -> Icons.Rounded.Timer
}

// ═════════════════════════════════════════════════════════════════════════════
// Paletas visuales por estilo y físicas configurables
// ═════════════════════════════════════════════════════════════════════════════

private data class IslandMotionSpec(
    val morphSpring: SpringSpec<Float>,
    val compactSpring: SpringSpec<Float>,
    val liquidStretchFactor: Float,
)

private fun motionSpecFor(animation: DynamicIslandAnimation): IslandMotionSpec = when (animation) {
    DynamicIslandAnimation.LIQUID_ELASTIC -> IslandMotionSpec(
        morphSpring = spring(dampingRatio = 0.68f, stiffness = 310f),
        compactSpring = spring(dampingRatio = 0.70f, stiffness = 340f),
        liquidStretchFactor = 0.044f,
    )
    DynamicIslandAnimation.SILK_SMOOTH -> IslandMotionSpec(
        morphSpring = spring(dampingRatio = 0.94f, stiffness = 360f),
        compactSpring = spring(dampingRatio = 0.94f, stiffness = 380f),
        liquidStretchFactor = 0.008f,
    )
    DynamicIslandAnimation.JELLY_BOUNCE -> IslandMotionSpec(
        morphSpring = spring(dampingRatio = 0.50f, stiffness = 275f),
        compactSpring = spring(dampingRatio = 0.54f, stiffness = 310f),
        liquidStretchFactor = 0.068f,
    )
    DynamicIslandAnimation.SNAPPY_POP -> IslandMotionSpec(
        morphSpring = spring(dampingRatio = 0.84f, stiffness = 680f),
        compactSpring = spring(dampingRatio = 0.84f, stiffness = 700f),
        liquidStretchFactor = 0.018f,
    )
}

private data class IslandVisualPalette(
    val isLightSurface: Boolean,
    val primaryInk: Color,
    val secondaryInk: Color,
    val tintedSecondaryInk: Color,
    val accent: Color,
    val solidBase: Color,
    val solidBrush: Brush,
    val glassTint: Color?,
    val frostedBase: Color,
    val frostedAlpha: Float,
    val frostedFallbackBrush: Brush,
    val rimWidth: Dp,
    val rimBrush: Brush,
    val sliderActive: Color,
    val sliderInactive: Color,
    val chipContainer: Color,
    val shadowColor: Color,
)

@Composable
private fun rememberIslandPalette(
    style: DynamicIslandStyle,
    renderTier: IslandRenderTier,
    accent: Color,
    isDarkTheme: Boolean,
    hasTrack: Boolean,
): IslandVisualPalette {
    val safeAccent = remember(accent, hasTrack) {
        if (!hasTrack) Color(0xFF9EA8FF) else accent
    }
    return remember(style, renderTier, safeAccent, isDarkTheme) {
        when (style) {
            DynamicIslandStyle.LIQUID_GLASS -> {
                // Cristal líquido puro: tint = null en Mochi para exponer 100% de la refracción AGSL
                // y reflejos Fresnel; se adapta automáticamente a tema claro y oscuro.
                val useLightGlass = !isDarkTheme && renderTier != IslandRenderTier.SOLID
                if (useLightGlass) {
                    val darkInk = Color(0xFF0E1118)
                    val accentDark = if (safeAccent.luminance() > 0.52f) {
                        blendOnSurface(Color(0xFF1A2236), safeAccent, 0.45f)
                    } else {
                        safeAccent
                    }
                    IslandVisualPalette(
                        isLightSurface = true,
                        primaryInk = darkInk.copy(alpha = 0.94f),
                        secondaryInk = darkInk.copy(alpha = 0.62f),
                        tintedSecondaryInk = blendOnSurface(accentDark, darkInk, 0.55f).copy(alpha = 0.84f),
                        accent = accentDark,
                        solidBase = Color(0xECF5F7FC),
                        solidBrush = Brush.verticalGradient(listOf(Color(0xF5F8FAFF), Color(0xF2E9EDF7))),
                        glassTint = null,
                        frostedBase = Color(0xFFF6F8FC),
                        frostedAlpha = 0.28f,
                        frostedFallbackBrush = Brush.verticalGradient(listOf(Color(0xDDF7F9FE), Color(0xDCEAF0FA))),
                        rimWidth = 0.75.dp,
                        rimBrush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.82f),
                            0.5f to Color.White.copy(alpha = 0.26f),
                            1f to Color.Black.copy(alpha = 0.08f),
                        ),
                        sliderActive = darkInk.copy(alpha = 0.88f),
                        sliderInactive = darkInk.copy(alpha = 0.18f),
                        chipContainer = darkInk.copy(alpha = 0.08f),
                        shadowColor = Color.Black.copy(alpha = 0.20f),
                    )
                } else {
                    val accentLight = blendOnSurface(Color.White, safeAccent, 0.35f)
                    IslandVisualPalette(
                        isLightSurface = false,
                        primaryInk = Color.White.copy(alpha = 0.97f),
                        secondaryInk = Color.White.copy(alpha = 0.70f),
                        tintedSecondaryInk = blendOnSurface(safeAccent, Color.White, 0.52f).copy(alpha = 0.90f),
                        accent = accentLight,
                        solidBase = Color(0xF4161922),
                        solidBrush = Brush.verticalGradient(
                            listOf(Color(0xFA1F2330), Color(0xFA12151D)),
                        ),
                        glassTint = null,
                        frostedBase = Color(0xFF141822),
                        frostedAlpha = 0.26f,
                        frostedFallbackBrush = Brush.verticalGradient(
                            listOf(Color(0xD8202636), Color(0xE2121620)),
                        ),
                        rimWidth = 0.75.dp,
                        rimBrush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.42f),
                            0.45f to Color.White.copy(alpha = 0.12f),
                            1f to accentLight.copy(alpha = 0.24f),
                        ),
                        sliderActive = Color.White.copy(alpha = 0.94f),
                        sliderInactive = Color.White.copy(alpha = 0.24f),
                        chipContainer = Color.White.copy(alpha = 0.12f),
                        shadowColor = Color.Black.copy(alpha = 0.52f),
                    )
                }
            }

            DynamicIslandStyle.OBSIDIAN_OLED -> {
                val accentBright = blendOnSurface(Color.White, safeAccent, 0.28f)
                IslandVisualPalette(
                    isLightSurface = false,
                    primaryInk = Color.White.copy(alpha = 0.96f),
                    secondaryInk = Color.White.copy(alpha = 0.64f),
                    tintedSecondaryInk = blendOnSurface(safeAccent, Color.White, 0.45f).copy(alpha = 0.86f),
                    accent = accentBright,
                    solidBase = Color.Black,
                    solidBrush = Brush.verticalGradient(listOf(Color.Black, Color(0xFF040406))),
                    glassTint = Color.Black,
                    frostedBase = Color.Black,
                    frostedAlpha = 0.98f,
                    frostedFallbackBrush = Brush.verticalGradient(listOf(Color.Black, Color.Black)),
                    rimWidth = 0.65.dp,
                    rimBrush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.14f),
                        0.5f to Color.White.copy(alpha = 0.06f),
                        1f to Color.White.copy(alpha = 0.04f),
                    ),
                    sliderActive = Color.White.copy(alpha = 0.94f),
                    sliderInactive = Color.White.copy(alpha = 0.22f),
                    chipContainer = Color.White.copy(alpha = 0.10f),
                    shadowColor = Color.Black.copy(alpha = 0.72f),
                )
            }

            DynamicIslandStyle.ADAPTIVE_CHROMA -> {
                val deepTint = blendOnSurface(safeAccent, Color(0xFF0B0D14), 0.44f)
                val deeperTint = blendOnSurface(safeAccent, Color(0xFF06070C), 0.26f)
                val brightAccent = blendOnSurface(Color.White, safeAccent, 0.46f)
                IslandVisualPalette(
                    isLightSurface = false,
                    primaryInk = Color.White.copy(alpha = 0.97f),
                    secondaryInk = brightAccent.copy(alpha = 0.82f),
                    tintedSecondaryInk = brightAccent.copy(alpha = 0.94f),
                    accent = brightAccent,
                    solidBase = deepTint,
                    solidBrush = Brush.linearGradient(listOf(deepTint, deeperTint)),
                    // Cristal teñido cromáticamente por el shader AGSL (liquidTintMatrix) de Mochi.
                    glassTint = safeAccent.copy(alpha = 0.50f),
                    frostedBase = deepTint,
                    frostedAlpha = 0.44f,
                    frostedFallbackBrush = Brush.linearGradient(
                        listOf(deepTint.copy(alpha = 0.88f), deeperTint.copy(alpha = 0.94f)),
                    ),
                    rimWidth = 0.9.dp,
                    rimBrush = Brush.linearGradient(
                        listOf(
                            brightAccent.copy(alpha = 0.62f),
                            safeAccent.copy(alpha = 0.30f),
                            Color.White.copy(alpha = 0.24f),
                        ),
                    ),
                    sliderActive = brightAccent,
                    sliderInactive = Color.White.copy(alpha = 0.24f),
                    chipContainer = brightAccent.copy(alpha = 0.16f),
                    shadowColor = safeAccent.copy(alpha = 0.38f),
                )
            }

            DynamicIslandStyle.FROSTED_MINIMAL -> {
                val useLightFrost = !isDarkTheme
                if (useLightFrost) {
                    val darkInk = Color(0xFF101218)
                    val accentDark = if (safeAccent.luminance() > 0.55f) {
                        blendOnSurface(Color(0xFF181C28), safeAccent, 0.45f)
                    } else {
                        safeAccent
                    }
                    IslandVisualPalette(
                        isLightSurface = true,
                        primaryInk = darkInk.copy(alpha = 0.94f),
                        secondaryInk = darkInk.copy(alpha = 0.62f),
                        tintedSecondaryInk = darkInk.copy(alpha = 0.72f),
                        accent = accentDark,
                        solidBase = Color(0xF5F3F5F9),
                        solidBrush = Brush.verticalGradient(listOf(Color(0xFAF7F8FC), Color(0xF5E9ECF4))),
                        // Mochi Thick usa su matriz esmerilada satinada nativa sin taparla con tint opaco.
                        glassTint = null,
                        frostedBase = Color(0xFFF3F5FA),
                        frostedAlpha = 0.58f,
                        frostedFallbackBrush = Brush.verticalGradient(
                            listOf(Color(0xECF7F8FB), Color(0xE8E9ECF2)),
                        ),
                        rimWidth = 0.85.dp,
                        rimBrush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.88f),
                            1f to Color.Black.copy(alpha = 0.12f),
                        ),
                        sliderActive = darkInk.copy(alpha = 0.88f),
                        sliderInactive = darkInk.copy(alpha = 0.18f),
                        chipContainer = darkInk.copy(alpha = 0.08f),
                        shadowColor = Color.Black.copy(alpha = 0.22f),
                    )
                } else {
                    val accentLight = blendOnSurface(Color.White, safeAccent, 0.38f)
                    IslandVisualPalette(
                        isLightSurface = false,
                        primaryInk = Color.White.copy(alpha = 0.96f),
                        secondaryInk = Color.White.copy(alpha = 0.68f),
                        tintedSecondaryInk = Color.White.copy(alpha = 0.80f),
                        accent = accentLight,
                        solidBase = Color(0xF422252E),
                        solidBrush = Brush.verticalGradient(listOf(Color(0xFA2A2E38), Color(0xFA1D2028))),
                        glassTint = null,
                        frostedBase = Color(0xFF22252E),
                        frostedAlpha = 0.58f,
                        frostedFallbackBrush = Brush.verticalGradient(
                            listOf(Color(0xEA2B2F39), Color(0xF01C1F27)),
                        ),
                        rimWidth = 0.85.dp,
                        rimBrush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.36f),
                            1f to Color.White.copy(alpha = 0.12f),
                        ),
                        sliderActive = Color.White.copy(alpha = 0.92f),
                        sliderInactive = Color.White.copy(alpha = 0.22f),
                        chipContainer = Color.White.copy(alpha = 0.12f),
                        shadowColor = Color.Black.copy(alpha = 0.50f),
                    )
                }
            }
        }
    }
}
