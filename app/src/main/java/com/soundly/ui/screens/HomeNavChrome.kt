package com.soundly.home.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.repository.NavBarStyle
import com.soundly.debug.DebugRecompose
import com.soundly.feature.search.SearchViewModel
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.DetailHeaderController
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.DetailHeaderRegistration
import com.soundly.ui.componentes.FloatingTabFilterRegistration
import com.soundly.ui.componentes.MiniPlayerMetadata
import com.soundly.ui.componentes.MochiSoundlyNavBar
import com.soundly.ui.componentes.SoundlyNavStack
import com.soundly.ui.componentes.SoundlyVerticalSegmentedControl
import com.soundly.ui.componentes.adaptDominantInstant
import com.soundly.ui.componentes.rememberDominantColor
import com.soundly.ui.componentes.rememberSoundlySegmentedColors
import com.soundly.ui.screens.settings.pages.AnimationsViewModel
import com.soundly.ui.theme.SoundlyMochiSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiSegmentedDefaults
import ui.feice.mochi.basic.MochiTabBarScrollBehavior
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.max
import kotlin.math.roundToInt

private val ZERO_PROGRESS_PROVIDER: () -> Float = { 0f }

/**
 * Barra inferior adaptativa que aloja la navegación Mochi o el NavStack clásico junto con el mini-reproductor.
 */
@Composable
internal fun PlayerDock(
    onNavigate: () -> Unit,
    playbackViewModel: PlaybackViewModel,
    searchViewModel: SearchViewModel,
    animationsViewModel: AnimationsViewModel,
    pagerState: PagerState,
    onPlayPause: () -> Unit,
    onSearchToggle: () -> Unit,
    onMiniPlayerClick: () -> Unit,
    miniPlayerModifier: Modifier,
    modifier: Modifier = Modifier,
    onPrevious: () -> Unit,
    showHomePage: Boolean,
    mochiTabBarScrollBehavior: MochiTabBarScrollBehavior? = null,
    mochiBackdrop: MochiBackdrop? = null,
    playerProgressState: State<Float> = remember { mutableFloatStateOf(0f) },
) {
    DebugRecompose("PlayerDock", logEvery = 20)

    // Recolectar chromeState aquí aísla HomeScreen por completo de cambios de pista/play/pause.
    val playbackChrome by playbackViewModel.chromeState.collectAsStateWithLifecycle()
    val hasTrack = playbackChrome.hasTrack
    val miniPlayerMetadata = remember(playbackChrome) {
        MiniPlayerMetadata(
            songName = if (playbackChrome.title.isNotBlank()) playbackChrome.title else "Song name",
            artistName = if (playbackChrome.artist.isNotBlank()) playbackChrome.artist else "Artist",
            isPlaying = playbackChrome.isPlaying,
            isLoading = playbackChrome.isLoading,
            isBuffering = playbackChrome.isBuffering,
            artwork = playbackChrome.artworkUri,
            pausedPositionMs = playbackChrome.pausedPositionMs,
            durationMs = playbackChrome.durationMs,
        )
    }

    val appMode by animationsViewModel.appMode.collectAsStateWithLifecycle()
    val navBarStyle by animationsViewModel.navBarStyle.collectAsStateWithLifecycle()
    val swipeToDismiss by animationsViewModel.swipeToDismiss.collectAsStateWithLifecycle()
    val marqueeTextEnabled by animationsViewModel.marqueeTextEnabled.collectAsStateWithLifecycle()

    if (navBarStyle == NavBarStyle.MOCHI) {
        val mochiNavBlurEnabled by animationsViewModel.mochiNavBlurEnabled.collectAsStateWithLifecycle()
        val mochiNavLiquidGlassEnabled by animationsViewModel.mochiNavLiquidGlassEnabled.collectAsStateWithLifecycle()
        MochiSoundlyNavBar(
            onNavigate = onNavigate,
            pagerState = pagerState,
            miniPlayerMetadata = miniPlayerMetadata,
            onPlayPause = onPlayPause,
            onMiniPlayerClick = onMiniPlayerClick,
            miniPlayerModifier = miniPlayerModifier,
            showMini = hasTrack,
            showHomePage = showHomePage,
            appMode = appMode,
            searchViewModel = searchViewModel,
            scrollBehavior = mochiTabBarScrollBehavior,
            mochiNavBlurEnabled = mochiNavBlurEnabled,
            mochiNavLiquidGlassEnabled = mochiNavLiquidGlassEnabled,
            mochiBackdrop = mochiBackdrop,
            playerProgressState = playerProgressState,
            swipeToDismiss = swipeToDismiss,
            onDismiss = remember(playbackViewModel) { { playbackViewModel.stop() } },
            marqueeTextEnabled = marqueeTextEnabled,
            modifier = modifier,
        )
    } else {
        val miniPlayerStyle by animationsViewModel.miniPlayerStyle.collectAsStateWithLifecycle()
        val miniArtworkShape by animationsViewModel.miniArtworkShape.collectAsStateWithLifecycle()
        val miniProgressBarType by animationsViewModel.miniProgressBarType.collectAsStateWithLifecycle()
        val miniProgressBarThickness by animationsViewModel.miniProgressBarThickness.collectAsStateWithLifecycle()
        val showMiniPrevious by animationsViewModel.showMiniPrevious.collectAsStateWithLifecycle()
        val vividColors by animationsViewModel.vividColors.collectAsStateWithLifecycle()
        val dominantColor = rememberDominantColor(playbackChrome.artworkUri)
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val surfaceColor = MaterialTheme.colorScheme.surface
        val accentColor = remember(dominantColor, isDark, surfaceColor) {
            adaptDominantInstant(rawColor = dominantColor, isDarkTheme = isDark, fallback = surfaceColor)
        }
        SoundlyNavStack(
            onNavigate = onNavigate,
            pagerState = pagerState,
            miniPlayerMetadata = miniPlayerMetadata,
            miniPlayerProgress = ZERO_PROGRESS_PROVIDER,
            onPlayPause = onPlayPause,
            onNext = remember(playbackViewModel) { { playbackViewModel.onNext() } },
            onSearchToggle = onSearchToggle,
            onMiniPlayerClick = onMiniPlayerClick,
            miniPlayerModifier = miniPlayerModifier,
            accentColor = accentColor,
            showMini = hasTrack,
            searchViewModel = searchViewModel,
            miniPlayerStyle = miniPlayerStyle,
            modifier = modifier,
            artworkShape = miniArtworkShape,
            miniProgressBarType = miniProgressBarType,
            miniProgressBarThickness = miniProgressBarThickness,
            showMiniPrevious = showMiniPrevious,
            swipeToDismiss = swipeToDismiss,
            onPrevious = onPrevious,
            vividColors = vividColors,
            onDismiss = remember(playbackViewModel) { { playbackViewModel.stop() } },
            showHomePage = showHomePage,
            appMode = appMode,
            placeholderOnly = true,
            mochiBackdrop = mochiBackdrop,
        )
    }
}

/**
 * Selector vertical de pestañas desplegable desde la píldora de filtro de biblioteca.
 */
@Composable
internal fun LibraryTabsPanel(
    filter: FloatingTabFilterRegistration,
    content: () -> Float,
    onClose: () -> Unit,
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val currentSelected = filter.selectedIndex().coerceIn(0, (filter.options.size - 1).coerceAtLeast(0))
    val rowHeightPx = remember(density) { with(density) { 42.dp.toPx() } }
    val collapsedPillHeightPx = remember(density) { with(density) { 46.dp.roundToPx() } }

    Column(
        modifier = Modifier
            .width(204.dp)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val raw = ((content() - 0.14f) / 0.50f).coerceIn(0f, 1f)
                    val ease = raw * raw * (3f - 2f * raw)
                    alpha = ease
                    translationY = (1f - ease) * (-8.dp).toPx()
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = filter.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(start = 4.dp),
            )

            IconButton(
                onClick = onClose,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.button_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // La píldora de vista previa se desenrolla verticalmente desde la opción activa
        // hacia el selector vertical Mochi conservando el diseño original.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(23.dp))
                .graphicsLayer {
                    val m = content().coerceIn(0f, 1f)
                    val alphaRaw = ((m - 0.05f) / 0.28f).coerceIn(0f, 1f)
                    alpha = alphaRaw
                    val scaleEase = ((m - 0.04f) / 0.66f).coerceIn(0f, 1f)
                    val sEase = scaleEase * scaleEase * (3f - 2f * scaleEase)
                    scaleX = 0.90f + 0.10f * sEase
                    scaleY = 0.94f + 0.06f * sEase
                    transformOrigin = TransformOrigin(0.5f, 0f)
                }
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val raw = ((content() - 0.06f) / 0.84f).coerceIn(0f, 1f)
                    val ease = raw * raw * (3f - 2f * raw)
                    val startH = collapsedPillHeightPx.coerceAtMost(placeable.height)
                    val h = (startH + (placeable.height - startH) * ease).roundToInt()
                        .coerceIn(0, placeable.height)
                    val focusY = (currentSelected * rowHeightPx * (1f - ease)).roundToInt()
                        .coerceIn(0, (placeable.height - h).coerceAtLeast(0))
                    layout(placeable.width, h) {
                        placeable.place(0, -focusY)
                    }
                }
        ) {
            SoundlyVerticalSegmentedControl(
                selectedIndex = currentSelected,
                onSelect = { index ->
                    if (index == currentSelected) {
                        onClose()
                    } else {
                        filter.onSelect(index)
                        scope.launch {
                            delay(220L)
                            onClose()
                        }
                    }
                },
                items = filter.options,
                colors = rememberSoundlySegmentedColors(),
                behavior = MochiSegmentedDefaults.behavior(height = 42.dp),
                rowHeight = 42.dp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Contenido del popup de opciones (⋯) de un detalle. Reutiliza el mismo lenguaje visual y la
 * misma animación que la tarjeta de perfil ([liquidReveal] escalonado sobre [content]).
 */
@Composable
internal fun DetailOptionsPanel(
    title: String,
    options: List<DetailHeaderOption>,
    content: () -> Float,
    onClose: () -> Unit,
    onOptionClick: (DetailHeaderOption) -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(min = 262.dp, max = 318.dp)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidReveal(0, content),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title.ifBlank { stringResource(R.string.cd_more_options) },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )

            IconButton(
                onClick = onClose,
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.button_close),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEachIndexed { index, option ->
                Surface(
                    onClick = { onOptionClick(option) },
                    shape = RoundedCornerShape(14.dp),
                    color = Color.Transparent,
                    modifier = Modifier.liquidReveal(index + 1, content)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val iconTint = if (option.isDestructive) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        val labelColor = if (option.isDestructive) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = labelColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Descarga en curso: barra + porcentaje dentro del propio popup.
                            option.progress?.let { progress ->
                                Spacer(modifier = Modifier.height(6.dp))
                                MochiProgressBar(
                                    progress = progress.coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 4.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Contenedor animado con morphing elástico entre píldora colapsada y tarjeta expandida.
 */
@Composable
internal fun LiquidMorphLayout(
    widthProgress: () -> Float,
    heightProgress: () -> Float,
    collapsedSize: Dp,
    expandedMaxWidth: Dp,
    showExpanded: Boolean,
    modifier: Modifier = Modifier,
    collapsed: @Composable () -> Unit,
    expanded: @Composable () -> Unit
) {
    Layout(
        content = {
            Box(Modifier.layoutId("collapsed")) { collapsed() }
            if (showExpanded) Box(Modifier.layoutId("expanded")) { expanded() }
        },
        modifier = modifier
    ) { measurables, _ ->
        val cPx = collapsedSize.roundToPx()
        val maxW = expandedMaxWidth.roundToPx()
        // El estado colapsado puede ser un círculo (50dp) o una píldora más ancha.
        val c = measurables.first { it.layoutId == "collapsed" }
            .measure(Constraints(minWidth = cPx, maxWidth = maxW))
        val e = measurables.firstOrNull { it.layoutId == "expanded" }
            ?.measure(Constraints(maxWidth = maxW))

        val cW = max(cPx, c.width)
        val cH = max(cPx, c.height)
        val eW = e?.width ?: cW
        val eH = e?.height ?: cH

        // Se leen aquí => solo invalida layout, no recompone. Overshoot permitido (>1).
        val w = max(cW, lerp(cW.toFloat(), eW.toFloat(), widthProgress()).toInt())
        val h = max(cH, lerp(cH.toFloat(), eH.toFloat(), heightProgress()).toInt())

        layout(w, h) {
            // Ambos anclados a la esquina superior derecha: el contenedor "revela" el contenido
            c.place(w - cW, 0)
            e?.place(w - eW, 0)
        }
    }
}

internal fun Modifier.liquidReveal(index: Int, progress: () -> Float) = graphicsLayer {
    val start = 0.18f + index * 0.07f
    val t = ((progress() - start) / 0.4f).coerceIn(0f, 1f)
    val eased = FastOutSlowInEasing.transform(t)
    alpha = eased
    translationY = (1f - eased) * 14.dp.toPx()
    val s = 0.96f + 0.04f * eased
    scaleX = s; scaleY = s
    transformOrigin = TransformOrigin(1f, 0f)
}

/**
 * Revela un elemento de la píldora encogiéndolo horizontalmente según [progress] (0..1),
 * además de atenuarlo. Se lee en fase de layout => no recomppone.
 */
internal fun Modifier.detailReveal(progress: () -> Float): Modifier =
    horizontalReveal(progress = progress)

internal fun Modifier.horizontalReveal(
    progress: () -> Float,
    alphaStart: Float = 0f,
    scaleFrom: Float = 1f,
    scalePivot: TransformOrigin = TransformOrigin.Center,
): Modifier = this
    .graphicsLayer {
        val p = progress().coerceIn(0f, 1f)
        alpha = if (alphaStart <= 0f) p else ((p - alphaStart) / (1f - alphaStart)).coerceIn(0f, 1f)
        if (scaleFrom != 1f) {
            val s = scaleFrom + (1f - scaleFrom) * p
            scaleX = s
            scaleY = s
            transformOrigin = scalePivot
        }
    }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val p = progress().coerceIn(0f, 1f)
        val w = (placeable.width * p).roundToInt()
        layout(w, placeable.height) { placeable.place(0, 0) }
    }

@Composable
internal fun DetailPillDivider(progress: () -> Float) {
    Box(
        modifier = Modifier
            .detailReveal(progress)
            .padding(horizontal = 2.dp)
            .size(width = 1.dp, height = 18.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))
    )
}

/**
 * Píldora izquierda del header flotante mientras hay un Detail visible: [← │ Título].
 * El título es estático (siempre visible durante el Detail).
 */
@Composable
internal fun FloatingDetailBackPill(
    detailHeaderController: DetailHeaderController,
    mochiBackdrop: MochiBackdrop?,
    modifier: Modifier = Modifier
) {
    val detail = detailHeaderController.current
    val detailActive = detail != null
    // Conservamos el último registro durante la animación de salida.
    val lastDetail = remember { mutableStateOf<DetailHeaderRegistration?>(null) }
    SideEffect {
        if (detail != null && lastDetail.value !== detail) lastDetail.value = detail
    }
    val pillDetail = detail ?: lastDetail.value ?: return

    val presence = remember { Animatable(0f) }
    LaunchedEffect(detailActive) {
        presence.animateTo(
            if (detailActive) 1f else 0f,
            spring(dampingRatio = 0.72f, stiffness = 190f)
        )
    }

    val isPillVisible by remember(detailActive) {
        derivedStateOf { detailActive || presence.value > 0.001f }
    }
    if (!isPillVisible) return

    val surfaceColor = MaterialTheme.colorScheme.surface
    val reveal: () -> Float = { presence.value.coerceIn(0f, 1f) }
    // El título entra cuando el nombre del hero ya no se ve por el scroll (~0.35 → 0.85).
    val titleReveal: () -> Float = {
        val s = pillDetail.scrollProgress()
        presence.value.coerceIn(0f, 1f) * ((s - 0.35f) / 0.5f).coerceIn(0f, 1f)
    }

    val isDark = MochiTheme.colorScheme.isDark
    SoundlyMochiSurface(
        modifier = modifier
            .graphicsLayer {
                val t = reveal()
                alpha = t
                val s = 0.9f + 0.1f * t
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .height(50.dp),
        shape = MochiCapsule,
        cornerRadius = 25.dp,
        surfaceColor = surfaceColor,
        isDark = isDark,
        backdrop = mochiBackdrop,
        forceFrosted = false,
        solidAlpha = 0.94f,
    ) {
        Row(
            modifier = Modifier.height(50.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // ← Volver atrás
            Box(modifier = Modifier.detailReveal(reveal)) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .clickable { pillDetail.onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.button_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Separador (solo cuando el título es visible)
            Box(modifier = Modifier.detailReveal(titleReveal)) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .size(width = 1.dp, height = 18.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))
                )
            }

            // Título (aparece cuando el del hero ya no se ve)
            Box(modifier = Modifier.detailReveal(titleReveal)) {
                Text(
                    text = pillDetail.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 200.dp)
                        .padding(end = 16.dp)
                )
            }
        }
    }
}
