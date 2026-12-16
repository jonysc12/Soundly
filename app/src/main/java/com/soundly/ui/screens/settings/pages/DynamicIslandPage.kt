package com.soundly.ui.screens.settings.pages

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Badge
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.ui.dynamicisland.CutoutMetrics
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import com.soundly.ui.dynamicisland.DynamicIsland
import com.soundly.ui.dynamicisland.DynamicIslandAnimation
import com.soundly.ui.dynamicisland.DynamicIslandCallbacks
import com.soundly.ui.dynamicisland.DynamicIslandPreferences
import com.soundly.ui.dynamicisland.DynamicIslandRenderMode
import com.soundly.ui.dynamicisland.DynamicIslandState
import com.soundly.ui.dynamicisland.DynamicIslandStyle
import com.soundly.ui.dynamicisland.IslandRenderTier
import com.soundly.ui.screens.settings.SettingsLayout
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.shape.MochiCapsule
import java.util.Locale
import kotlin.math.roundToInt

private enum class PreviewSourceMode {
    SAMPLE,
    LIVE,
    IDLE,
}

private data class SampleTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val accentArgb: Int,
)

private val SAMPLE_TRACKS = listOf(
    SampleTrack(
        id = -101L,
        title = "Midnight Refraction",
        artist = "Soundly Sessions · Hi-Res",
        durationMs = 214_000L,
        accentArgb = 0xFF5D7CFF.toInt(),
    ),
    SampleTrack(
        id = -102L,
        title = "Velvet Horizon",
        artist = "Aurora & The Waves",
        durationMs = 198_000L,
        accentArgb = 0xFFFF5C8A.toInt(),
    ),
    SampleTrack(
        id = -103L,
        title = "Emerald Echoes (Live)",
        artist = "Kaito Nocturne",
        durationMs = 242_000L,
        accentArgb = 0xFF22CFA0.toInt(),
    ),
)

@Composable
fun DynamicIslandPage(
    onBack: () -> Unit,
    viewModel: DynamicIslandViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val liveState by viewModel.liveIslandState.collectAsStateWithLifecycle()
    val serviceRunning by viewModel.isAccessibilityServiceRunning.collectAsStateWithLifecycle()
    val serviceEnabledInSettings by viewModel.isAccessibilityEnabledInSettings.collectAsStateWithLifecycle()
    val capabilities = viewModel.capabilities

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAccessibilityStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Carátula real de muestra (mismo recurso R.drawable.carga que PlayerStylePreview)
    val sampleArtworkUri = remember(context) {
        Uri.parse("android.resource://${context.packageName}/${R.drawable.carga}")
    }
    val sampleArtworkBitmap = remember(context) {
        runCatching {
            BitmapFactory.decodeResource(
                context.resources,
                R.drawable.carga,
                BitmapFactory.Options().apply { inSampleSize = 4 },
            )
        }.getOrNull()
    }

    var previewSource by remember {
        mutableStateOf(if (liveState.hasTrack) PreviewSourceMode.LIVE else PreviewSourceMode.SAMPLE)
    }
    var previewExpanded by remember { mutableStateOf(false) }
    var sampleTrackIndex by remember { mutableIntStateOf(0) }
    var samplePlaying by remember { mutableStateOf(true) }
    var sampleFavorite by remember { mutableStateOf(true) }
    var samplePositionMs by remember { mutableLongStateOf(64_000L) }
    var animDemoJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(previewSource, samplePlaying, sampleTrackIndex) {
        if (previewSource != PreviewSourceMode.SAMPLE || !samplePlaying) return@LaunchedEffect
        val track = SAMPLE_TRACKS[sampleTrackIndex]
        while (true) {
            delay(500L)
            samplePositionMs = (samplePositionMs + 500L).let { next ->
                if (next >= track.durationMs) 0L else next
            }
        }
    }

    val previewState: DynamicIslandState = remember(
        previewSource,
        previewExpanded,
        sampleTrackIndex,
        samplePlaying,
        sampleFavorite,
        samplePositionMs,
        sampleArtworkUri,
        sampleArtworkBitmap,
        liveState,
        prefs,
    ) {
        when (previewSource) {
            PreviewSourceMode.IDLE -> DynamicIslandState(
                hasTrack = false,
                isPlaying = false,
                isExpanded = previewExpanded,
                preferences = prefs,
            )
            PreviewSourceMode.LIVE -> {
                if (liveState.hasTrack) {
                    liveState.copy(isExpanded = previewExpanded, preferences = prefs)
                } else {
                    val sample = SAMPLE_TRACKS[sampleTrackIndex]
                    DynamicIslandState(
                        hasTrack = true,
                        songId = sample.id,
                        title = sample.title,
                        artist = sample.artist,
                        artworkUri = sampleArtworkUri,
                        artworkBitmap = sampleArtworkBitmap,
                        isPlaying = samplePlaying,
                        isFavorite = sampleFavorite,
                        canSkipNext = true,
                        canSkipPrevious = true,
                        positionMs = samplePositionMs,
                        durationMs = sample.durationMs,
                        accentArgb = sample.accentArgb,
                        isExpanded = previewExpanded,
                        preferences = prefs,
                    )
                }
            }
            PreviewSourceMode.SAMPLE -> {
                val sample = SAMPLE_TRACKS[sampleTrackIndex]
                DynamicIslandState(
                    hasTrack = true,
                    songId = sample.id,
                    title = sample.title,
                    artist = sample.artist,
                    artworkUri = sampleArtworkUri,
                    // Solo usamos bitmap real en el primer track para que al cambiar pista el tintado cambie de color
                    artworkBitmap = if (sampleTrackIndex == 0) sampleArtworkBitmap else null,
                    isPlaying = samplePlaying,
                    isFavorite = sampleFavorite,
                    canSkipNext = true,
                    canSkipPrevious = true,
                    positionMs = samplePositionMs,
                    durationMs = sample.durationMs,
                    accentArgb = sample.accentArgb,
                    isExpanded = previewExpanded,
                    preferences = prefs,
                )
            }
        }
    }

    val previewCallbacks = remember(previewSource, liveState.hasTrack, viewModel.controller) {
        val useRealPlayer = previewSource == PreviewSourceMode.LIVE && liveState.hasTrack
        DynamicIslandCallbacks(
            onToggleExpand = { previewExpanded = !previewExpanded },
            onExpand = { previewExpanded = true },
            onCollapse = { previewExpanded = false },
            onPlayPause = {
                if (useRealPlayer) viewModel.controller.playPause()
                else samplePlaying = !samplePlaying
            },
            onSkipNext = {
                if (useRealPlayer) {
                    viewModel.controller.skipNext()
                } else {
                    sampleTrackIndex = (sampleTrackIndex + 1) % SAMPLE_TRACKS.size
                    samplePositionMs = 18_000L
                    samplePlaying = true
                }
            },
            onSkipPrevious = {
                if (useRealPlayer) {
                    viewModel.controller.skipPrevious()
                } else {
                    sampleTrackIndex = (sampleTrackIndex - 1 + SAMPLE_TRACKS.size) % SAMPLE_TRACKS.size
                    samplePositionMs = 12_000L
                    samplePlaying = true
                }
            },
            onSeek = { targetMs ->
                if (useRealPlayer) viewModel.controller.seekTo(targetMs)
                else samplePositionMs = targetMs
            },
            onToggleFavorite = {
                if (useRealPlayer) viewModel.controller.toggleFavorite()
                else sampleFavorite = !sampleFavorite
            },
            onOpenApp = { previewExpanded = false },
            onInteraction = {},
        )
    }

    val activeRenderTier = remember(prefs.style, prefs.renderMode, capabilities) {
        capabilities.resolveTier(prefs.style, prefs.renderMode)
    }
    val accessibilityActive = serviceRunning || serviceEnabledInSettings

    SettingsLayout(
        title = stringResource(R.string.dynamic_island_title),
        onBack = onBack,
        bottomContentPadding = 32.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // 1. Vista previa limpia e interactiva (mismo patrón visual que MiniPlayerStylePage)
            DynamicIslandPreviewSection(
                state = previewState,
                callbacks = previewCallbacks,
                capabilities = capabilities,
                activeRenderTier = activeRenderTier,
                previewSource = previewSource,
                hasLiveTrack = liveState.hasTrack,
                onPreviewSourceChange = { mode ->
                    previewSource = mode
                    if (mode == PreviewSourceMode.IDLE) previewExpanded = false
                },
                onToggleExpand = { previewExpanded = !previewExpanded },
            )

            // 2. Opciones agrupadas limpias (mismo patrón ElevatedCard + ListItem que PlayerStylePage)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                ActivationSettingsCard(
                    enabled = prefs.enabled,
                    globalEnabled = prefs.globalModeEnabled,
                    serviceActive = accessibilityActive,
                    requiresRestrictedHint = viewModel.requiresRestrictedSettingsHint,
                    onEnabledChange = viewModel::setEnabled,
                    onGlobalToggle = viewModel::setGlobalModeEnabled,
                    onOpenAccessibilitySettings = {
                        runCatching { context.startActivity(viewModel.accessibilitySettingsIntent()) }
                    },
                    onOpenAppInfo = {
                        runCatching { context.startActivity(viewModel.appDetailsSettingsIntent()) }
                    },
                )

                StyleSelectorCard(
                    selectedStyle = prefs.style,
                    capabilities = capabilities,
                    onSelectStyle = viewModel::setStyle,
                )

                RenderEngineCard(
                    capabilities = capabilities,
                    selectedRenderMode = prefs.renderMode,
                    activeTier = activeRenderTier,
                    onSelectRenderMode = viewModel::setRenderMode,
                )

                ExpansionAnimationCard(
                    selectedAnimation = prefs.animation,
                    onSelectAnimation = { anim ->
                        viewModel.setAnimation(anim)
                        // Demostración limpia y visible sobre el Composable real de la vista previa
                        animDemoJob?.cancel()
                        animDemoJob = scope.launch {
                            if (previewExpanded) {
                                previewExpanded = false
                                delay(360L)
                                previewExpanded = true
                            } else {
                                previewExpanded = true
                            }
                        }
                    },
                )

                CalibrationSettingsCard(
                    prefs = prefs,
                    onOffsetYChange = viewModel::setOffsetYdp,
                    onOffsetXChange = viewModel::setOffsetXdp,
                    onScaleChange = viewModel::setScale,
                    onReset = viewModel::resetCalibration,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 1. Vista Previa Limpia e Interactiva (estilo MiniPlayerStylePage / PlayerStylePage)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun DynamicIslandPreviewSection(
    state: DynamicIslandState,
    callbacks: DynamicIslandCallbacks,
    capabilities: DeviceGraphicsCapabilities.Report,
    activeRenderTier: IslandRenderTier,
    previewSource: PreviewSourceMode,
    hasLiveTrack: Boolean,
    onPreviewSourceChange: (PreviewSourceMode) -> Unit,
    onToggleExpand: () -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    val useMochi = activeRenderTier != IslandRenderTier.SOLID
    val mochiBackdropState = rememberMochiBackdrop(background = surface)
    val previewBackdrop = if (useMochi) mochiBackdropState else null

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_preview_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = tierLabel(activeRenderTier),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // Escenario fijo de pantalla de teléfono: nunca salta de altura al expandir la isla
        // y expone tarjetas coloridas y carátula real debajo para apreciar Mochi Liquid Glass y Esmerilado.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(256.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(surface)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(28.dp),
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Capa de fondo real (hermana del cristal) con tarjetas nítidas de alto contraste
            DynamicIslandPreviewBackdrop(
                accentColor = Color(state.accentArgb),
                modifier = Modifier
                    .matchParentSize()
                    .mochiBackdropSource(previewBackdrop)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = state.isExpanded,
                        onClick = callbacks.onCollapse,
                    ),
            )

            // Elementos sutiles de barra de estado del marco simulado
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "9:41",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 14.dp, height = 6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)),
                    )
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)),
                    )
                }
            }

            // Composable REAL de la Isla Dinámica (refleja estilos, motor, físicas y calibración en vivo)
            val previewOffsetX = (state.preferences.offsetXdp * 0.45f).coerceIn(-24f, 24f)
            val previewOffsetY = (state.preferences.offsetYdp * 0.35f).coerceIn(-6f, 20f)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp)
                    .offset(x = previewOffsetX.dp, y = previewOffsetY.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                DynamicIsland(
                    state = state,
                    callbacks = callbacks,
                    capabilities = capabilities,
                    cutout = CutoutMetrics(
                        hasTopCutout = true,
                        isCenteredCutout = true,
                        cutoutWidthDp = 18f,
                        cutoutHeightDp = 18f,
                        cutoutCenterYdp = 30f,
                    ),
                    pillTopDp = 12f,
                    mochiBackdrop = previewBackdrop,
                    scaleOverride = state.preferences.scale,
                    isPreview = true,
                )

                // Lente simulada sutil para visualizar cómo abraza la cámara frontal en modo compacto
                if (!state.isExpanded) {
                    Box(
                        modifier = Modifier
                            .padding(top = 10.dp)
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF040508))
                            .border(0.6.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(4.5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1F356E).copy(alpha = 0.85f)),
                        )
                    }
                }
            }

            // Indicador minimalista en el pie del escenario cuando está contraída
            if (!state.isExpanded) {
                Text(
                    text = stringResource(R.string.dynamic_island_preview_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        // Selector limpio de fuente de vista previa + botón expandir/contraer
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val sampleLabel = stringResource(R.string.dynamic_island_preview_sample)
            val realLabel = stringResource(
                if (hasLiveTrack) R.string.dynamic_island_preview_real else R.string.dynamic_island_preview_real_short,
            )
            val idleLabel = stringResource(R.string.dynamic_island_preview_idle)
            val labels = remember(sampleLabel, realLabel, idleLabel) {
                persistentListOf(sampleLabel, realLabel, idleLabel)
            }
            MochiSegmentedControl(
                items = labels,
                selectedIndex = previewSource.ordinal,
                onSelect = { idx -> onPreviewSourceChange(PreviewSourceMode.entries[idx]) },
                modifier = Modifier.weight(1f),
            )
            Surface(
                onClick = onToggleExpand,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(40.dp)
                    .mochiPressDeform(scale = 0.92f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (state.isExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                        contentDescription = stringResource(
                            if (state.isExpanded) R.string.dynamic_island_preview_collapse
                            else R.string.dynamic_island_preview_expand,
                        ),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

/**
 * Fondo de alto contraste estilo MiniPlayerPreviewBackdrop + NewFeaturesDemosPart2:
 * coloca tarjetas nítidas de Soundly, bloques cromáticos y la carátula real justo detrás
 * de la Isla Dinámica con un suave desplazamiento GPU para que la refracción óptica de Mochi
 * y el desenfoque de Haze sean inmediatamente perceptibles.
 */
@Composable
private fun DynamicIslandPreviewBackdrop(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(18.dp)
    val driftTransition = rememberInfiniteTransition(label = "diBackdropDrift")
    val drift = driftTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8_500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "diDriftX",
    )

    val cards = remember(scheme, accentColor) {
        listOf(
            // Tarjeta central superior directamente detrás de la cápsula compacta para refracción óptica inmediata
            IslandShelfCard(0.24f, 0.04f, 0.52f, -2f, scheme.primaryContainer, accentColor),
            IslandShelfCard(-0.04f, 0.14f, 0.36f, -9f, scheme.tertiaryContainer, scheme.tertiary),
            IslandShelfCard(0.68f, 0.12f, 0.38f, 8f, scheme.secondaryContainer, scheme.secondary),
            IslandShelfCard(0.08f, 0.54f, 0.44f, 5f, scheme.surfaceContainerHighest, accentColor),
            IslandShelfCard(0.54f, 0.52f, 0.42f, -6f, scheme.tertiaryContainer, scheme.primary),
        )
    }
    val bgBrush = remember(scheme) {
        Brush.linearGradient(listOf(scheme.surfaceContainerLow, scheme.surfaceContainerHigh))
    }

    BoxWithConstraints(modifier = modifier) {
        Box(
            Modifier
                .matchParentSize()
                .background(bgBrush),
        )

        // Tarjetas nítidas de fondo que se desplazan suavemente detrás del cristal
        cards.forEachIndexed { index, card ->
            val direction = if (index % 2 == 0) 1f else -1f
            Column(
                modifier = Modifier
                    .offset(x = maxWidth * card.x, y = maxHeight * card.y)
                    .width(maxWidth * card.width)
                    .graphicsLayer {
                        translationX = drift.value * 18f * direction
                        rotationZ = card.rotation
                    }
                    .shadow(
                        elevation = 6.dp,
                        shape = cardShape,
                        ambientColor = card.accent.copy(alpha = 0.18f),
                        spotColor = card.accent.copy(alpha = 0.22f),
                    )
                    .clip(cardShape)
                    .background(card.container)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (index == 0) {
                    Image(
                        painter = painterResource(id = R.drawable.carga),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        card.accent.copy(alpha = 0.78f),
                                        card.accent.copy(alpha = 0.24f),
                                    ),
                                ),
                            ),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(card.accent.copy(alpha = 0.48f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.42f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(scheme.onSurface.copy(alpha = 0.16f)),
                )
            }
        }
    }
}

private data class IslandShelfCard(
    val x: Float,
    val y: Float,
    val width: Float,
    val rotation: Float,
    val container: Color,
    val accent: Color,
)

// ═════════════════════════════════════════════════════════════════════════════
// 2. Activación y Modo Global (ElevatedCard + ListItem + MochiSwitch)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun ActivationSettingsCard(
    enabled: Boolean,
    globalEnabled: Boolean,
    serviceActive: Boolean,
    requiresRestrictedHint: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onGlobalToggle: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppInfo: () -> Unit,
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            ListItem(
                leadingContent = {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                },
                headlineContent = {
                    Text(
                        text = stringResource(R.string.dynamic_island_enable_title),
                        fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
                    )
                },
                supportingContent = { Text(stringResource(R.string.dynamic_island_enable_desc)) },
                trailingContent = {
                    MochiSwitch(checked = enabled, onCheckedChange = onEnabledChange)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onEnabledChange(!enabled) },
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            )

            ListItem(
                leadingContent = {
                    Icon(Icons.Rounded.AccessibilityNew, null, tint = MaterialTheme.colorScheme.primary)
                },
                headlineContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.dynamic_island_global_title),
                            fontWeight = if (globalEnabled) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (globalEnabled) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (serviceActive) Color(0xFF2ECC71) else Color(0xFFFFB020)),
                            )
                        }
                    }
                },
                supportingContent = { Text(stringResource(R.string.dynamic_island_global_desc)) },
                trailingContent = {
                    MochiSwitch(checked = globalEnabled, onCheckedChange = onGlobalToggle)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onGlobalToggle(!globalEnabled) },
            )

            // Controles de accesibilidad mostrados solo cuando el usuario activa el Modo Global
            AnimatedVisibility(
                visible = globalEnabled,
                enter = expandVertically(spring(stiffness = 380f)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = 380f)) + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val statusColor = if (serviceActive) Color(0xFF2ECC71) else Color(0xFFFFB020)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(
                                    if (serviceActive) R.string.dynamic_island_a11y_status_active
                                    else R.string.dynamic_island_a11y_status_inactive,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.dynamic_island_a11y_privacy_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    MochiButton(
                        onClick = onOpenAccessibilitySettings,
                        style = if (serviceActive) MochiButtonStyle.Tonal else MochiButtonStyle.Filled,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.dynamic_island_open_a11y_settings), maxLines = 1)
                    }

                    if (requiresRestrictedHint && !serviceActive) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.dynamic_island_restricted_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = stringResource(R.string.dynamic_island_restricted_steps),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            MochiButton(
                                onClick = onOpenAppInfo,
                                style = MochiButtonStyle.Tonal,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.dynamic_island_open_app_info))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 3. Selector de Estilo Visual (Cuadrícula limpia 2×2 estilo ArtworkShapeSelector)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun StyleSelectorCard(
    selectedStyle: DynamicIslandStyle,
    capabilities: DeviceGraphicsCapabilities.Report,
    onSelectStyle: (DynamicIslandStyle) -> Unit,
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.dynamic_island_section_styles),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 14.dp),
            )

            val rows = remember { DynamicIslandStyle.entries.chunked(2) }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { rowStyles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        rowStyles.forEach { style ->
                            val supported = capabilities.isStyleSupported(style)
                            val lockReason = capabilities.unsupportedReasonForStyle(style)
                            StyleGridTile(
                                style = style,
                                isSelected = style == selectedStyle,
                                supported = supported,
                                lockReason = lockReason,
                                onClick = { if (supported) onSelectStyle(style) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StyleGridTile(
    style: DynamicIslandStyle,
    isSelected: Boolean,
    supported: Boolean,
    lockReason: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (title, pillBrush, pillBorder) = when (style) {
        DynamicIslandStyle.LIQUID_GLASS -> Triple(
            stringResource(R.string.dynamic_island_style_liquid_glass),
            Brush.linearGradient(listOf(Color(0x884B6BFF), Color(0x661C2234), Color(0x888AE2FF))),
            Color.White.copy(alpha = 0.65f),
        )
        DynamicIslandStyle.OBSIDIAN_OLED -> Triple(
            stringResource(R.string.dynamic_island_style_obsidian_oled),
            Brush.linearGradient(listOf(Color.Black, Color(0xFF0A0A0E))),
            Color.White.copy(alpha = 0.20f),
        )
        DynamicIslandStyle.ADAPTIVE_CHROMA -> Triple(
            stringResource(R.string.dynamic_island_style_adaptive_chroma),
            Brush.linearGradient(listOf(Color(0xFFFF5E8E), Color(0xFF6E7BFF), Color(0xFF28D5A3))),
            Color.White.copy(alpha = 0.55f),
        )
        DynamicIslandStyle.FROSTED_MINIMAL -> Triple(
            stringResource(R.string.dynamic_island_style_frosted_minimal),
            Brush.linearGradient(listOf(Color(0xFFEAF0F8), Color(0xFFC5CEE0))),
            Color.White.copy(alpha = 0.85f),
        )
    }

    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.02f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "styleTileScale",
    )

    Surface(
        onClick = onClick,
        enabled = supported,
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor,
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .alpha(if (supported) 1f else 0.52f)
            .mochiPressDeform(scale = 0.96f)
            .mochiBounce(isSelected)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Mini píldora representativa del estilo
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(24.dp)
                    .clip(MochiCapsule)
                    .background(pillBrush)
                    .border(1.dp, pillBorder, MochiCapsule),
                contentAlignment = Alignment.Center,
            ) {
                if (!supported) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (style == DynamicIslandStyle.FROSTED_MINIMAL) Color(0xFF141821) else Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    if (style == DynamicIslandStyle.FROSTED_MINIMAL) Color(0xFF283044)
                                    else Color.White.copy(alpha = 0.85f),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.82f)),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
                            val barColor = if (style == DynamicIslandStyle.FROSTED_MINIMAL) Color(0xFF283044) else Color.White.copy(alpha = 0.9f)
                            Box(Modifier.size(width = 2.dp, height = 6.dp).clip(CircleShape).background(barColor))
                            Box(Modifier.size(width = 2.dp, height = 10.dp).clip(CircleShape).background(barColor))
                            Box(Modifier.size(width = 2.dp, height = 7.dp).clip(CircleShape).background(barColor))
                        }
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                if (!supported && !lockReason.isNullOrBlank()) {
                    Text(
                        text = lockReason,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 4. Motor de Renderizado y Validación de Hardware (Mochi → Haze → Sólido)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun RenderEngineCard(
    capabilities: DeviceGraphicsCapabilities.Report,
    selectedRenderMode: DynamicIslandRenderMode,
    activeTier: IslandRenderTier,
    onSelectRenderMode: (DynamicIslandRenderMode) -> Unit,
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dynamic_island_section_rendering),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Badge(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Text(
                        text = tierShortLabel(activeTier),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            // Fila compacta de 4 motores con bloqueo automático si el hardware no lo soporta
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DynamicIslandRenderMode.entries.forEach { mode ->
                    val supported = capabilities.isRenderModeSupported(mode)
                    val selected = selectedRenderMode == mode
                    val (label, icon) = when (mode) {
                        DynamicIslandRenderMode.AUTO -> "Auto" to Icons.Rounded.AutoAwesome
                        DynamicIslandRenderMode.MOCHI -> "Mochi" to Icons.Rounded.WaterDrop
                        DynamicIslandRenderMode.FROSTED -> stringResource(R.string.visual_effects_preview_badge_frosted) to Icons.Rounded.BlurOn
                        DynamicIslandRenderMode.SOLID -> stringResource(R.string.dynamic_island_tier_solid_short) to Icons.Rounded.Layers
                    }

                    Surface(
                        onClick = { if (supported) onSelectRenderMode(mode) },
                        enabled = supported,
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        border = if (selected) BorderStroke(1.75.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .weight(1f)
                            .alpha(if (supported) 1f else 0.45f)
                            .mochiPressDeform(scale = 0.96f),
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (supported) icon else Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Etiqueta clara si Mochi Liquid Glass o Vidrio esmerilado están bloqueados por el hardware
            val hwLockNotes = remember(capabilities) {
                listOfNotNull(
                    capabilities.mochiUnsupportedReason?.let { "Mochi: $it" },
                    capabilities.mochiFrostedUnsupportedReason?.let { "Frosted: $it" },
                )
            }
            if (hwLockNotes.isNotEmpty()) {
                Text(
                    text = hwLockNotes.joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            val ramText = if (capabilities.totalRamGb > 0f) {
                String.format(Locale.ROOT, "%.1f GB RAM", capabilities.totalRamGb)
            } else {
                ""
            }
            val gpuText = capabilities.gpuRenderer.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            val sep = if (ramText.isNotEmpty()) " · " else ""
            Text(
                text = "Android API ${capabilities.sdkInt}$sep$ramText$gpuText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 5. Selector de Animación de Expansión (Cuadrícula limpia 2×2)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun ExpansionAnimationCard(
    selectedAnimation: DynamicIslandAnimation,
    onSelectAnimation: (DynamicIslandAnimation) -> Unit,
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.dynamic_island_section_animations),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 14.dp),
            )

            val rows = remember { DynamicIslandAnimation.entries.chunked(2) }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { rowAnims ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowAnims.forEach { anim ->
                            AnimationGridTile(
                                animation = anim,
                                isSelected = anim == selectedAnimation,
                                onClick = { onSelectAnimation(anim) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimationGridTile(
    animation: DynamicIslandAnimation,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (title, icon) = when (animation) {
        DynamicIslandAnimation.LIQUID_ELASTIC -> stringResource(R.string.dynamic_island_anim_liquid_elastic) to Icons.Rounded.WaterDrop
        DynamicIslandAnimation.SILK_SMOOTH -> stringResource(R.string.dynamic_island_anim_silk_smooth) to Icons.Rounded.Waves
        DynamicIslandAnimation.JELLY_BOUNCE -> stringResource(R.string.dynamic_island_anim_jelly_bounce) to Icons.Rounded.AutoAwesome
        DynamicIslandAnimation.SNAPPY_POP -> stringResource(R.string.dynamic_island_anim_snappy_pop) to Icons.Rounded.Bolt
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (isSelected) BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .mochiPressDeform(scale = 0.96f)
            .mochiBounce(isSelected),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ═════════════════════════════════════════════════════════════════════════════
// 6. Calibración Fina (estilo sliders con Badge + MochiCounterText de PlayerStylePage)
// ═════════════════════════════════════════════════════════════════════════════

@Composable
private fun CalibrationSettingsCard(
    prefs: DynamicIslandPreferences,
    onOffsetYChange: (Float) -> Unit,
    onOffsetXChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onReset: () -> Unit,
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.dynamic_island_calibration_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                val isModified = prefs.offsetXdp != 0f || prefs.offsetYdp != 0f || prefs.scale != 1.0f
                if (isModified) {
                    Surface(
                        onClick = onReset,
                        shape = MochiCapsule,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.dynamic_island_calibration_reset),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            CalibrationSliderBlock(
                label = stringResource(R.string.dynamic_island_calib_y),
                value = prefs.offsetYdp,
                range = -24f..48f,
                origin = 0f,
                displayValue = prefs.offsetYdp.roundToInt().toLong(),
                format = { "${it}dp" },
                onValueChange = onOffsetYChange,
            )

            CalibrationSliderBlock(
                label = stringResource(R.string.dynamic_island_calib_x),
                value = prefs.offsetXdp,
                range = -48f..48f,
                origin = 0f,
                displayValue = prefs.offsetXdp.roundToInt().toLong(),
                format = { "${it}dp" },
                onValueChange = onOffsetXChange,
            )

            CalibrationSliderBlock(
                label = stringResource(R.string.dynamic_island_calib_scale),
                value = prefs.scale,
                range = 0.80f..1.25f,
                origin = 1.0f,
                displayValue = (prefs.scale * 100f).roundToInt().toLong(),
                format = { "${it}%" },
                onValueChange = onScaleChange,
            )
        }
    }
}

@Composable
private fun CalibrationSliderBlock(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    origin: Float,
    displayValue: Long,
    format: (Long) -> String,
    onValueChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Badge(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                MochiCounterText(
                    value = displayValue,
                    format = format,
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        MochiSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            origin = origin,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun tierLabel(tier: IslandRenderTier): String = when (tier) {
    IslandRenderTier.MOCHI_LIQUID_GLASS -> stringResource(R.string.dynamic_island_tier_mochi)
    IslandRenderTier.MOCHI_FROSTED_GLASS -> stringResource(R.string.dynamic_island_tier_haze)
    IslandRenderTier.SOLID -> stringResource(R.string.dynamic_island_tier_solid)
}

@Composable
private fun tierShortLabel(tier: IslandRenderTier): String = when (tier) {
    IslandRenderTier.MOCHI_LIQUID_GLASS -> "Mochi"
    IslandRenderTier.MOCHI_FROSTED_GLASS -> stringResource(R.string.visual_effects_preview_badge_frosted)
    IslandRenderTier.SOLID -> stringResource(R.string.dynamic_island_tier_solid_short)
}
