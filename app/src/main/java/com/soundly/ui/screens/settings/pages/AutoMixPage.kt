package com.soundly.ui.screens.settings.pages

import com.soundly.ui.componentes.SheetColumnsRow
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiProgressBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.player.AutomixModels
import com.soundly.player.PlayerUiState
import com.soundly.player.crossmix.CrossmixCurve
import com.soundly.player.crossmix.CrossmixLength
import com.soundly.player.crossmix.CrossmixMode
import com.soundly.player.crossmix.CrossmixPlan
import com.soundly.player.crossmix.CrossmixPreset
import com.soundly.player.crossmix.CrossmixPreview
import com.soundly.player.crossmix.CrossmixStyle
import com.soundly.player.crossmix.CrossmixTempoMatch
import com.soundly.player.crossmix.CrossmixTiming
import com.soundly.player.crossmix.HarmonicMatch
import com.soundly.player.crossmix.StyleCurves
import com.soundly.player.crossmix.StyleTag
import com.soundly.player.crossmix.StyleUse
import com.soundly.player.crossmix.TransportEffect
import com.soundly.player.crossmix.VocalProtectionMode
import com.soundly.player.crossmix.sampleCrossmixStyle
import com.soundly.player.crossmix.sampleManualCurve
import com.soundly.player.crossmix.sampleTransportEffect
import com.soundly.ui.screens.settings.SettingsLayout
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.navigation.rememberMochiNavSettled
import ui.feice.mochi.utils.rememberMochiHaptics
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
private data class AutoMixPlayerSnapshot(
    val canTestTransition: Boolean,
    val isPlaying: Boolean,
    val mixing: Boolean,
    val mixProgress: Float,
    val auditioningStyle: CrossmixStyle?,
    val durationMs: Long,
    val title: String,
    val artworkUri: Uri?,
    val nextTitle: String?,
    val preview: CrossmixPreview?,
) {
    companion object {
        fun from(state: PlayerUiState): AutoMixPlayerSnapshot = AutoMixPlayerSnapshot(
            canTestTransition = state.currentSongId != null && state.canSkipNext && !state.isCasting &&
                state.repeatMode != androidx.media3.common.Player.REPEAT_MODE_ONE,
            isPlaying = state.isPlaying,
            mixing = state.isMixing,
            mixProgress = state.crossmixProgress,
            auditioningStyle = state.auditioningStyle,
            durationMs = state.durationMs,
            title = state.title,
            artworkUri = state.artworkUri,
            nextTitle = state.nextSongTitle,
            preview = state.crossmixPreview,
        )
    }
}

private enum class StyleGalleryFilter {
    ALL,
    FAVORITES,
    CLUB,
    VOCAL,
    ENERGY,
    CREATIVE,
}

private val QUICK_PROFILES = listOf(
    CrossmixPreset.CLUB,
    CrossmixPreset.PURIST,
    CrossmixPreset.FESTIVAL,
    CrossmixPreset.CHILL,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutoMixPage(
    onBack: () -> Unit,
    viewModel: AudioViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val automixModelState by viewModel.automixModelState.collectAsStateWithLifecycle()
    var confirmDeleteModel by remember { mutableStateOf(false) }
    var sheetPairOverrideMode by remember { mutableStateOf(false) }
    var galleryFilter by remember { mutableStateOf(StyleGalleryFilter.ALL) }
    var lastActiveMode by remember {
        mutableStateOf(
            if (settings.crossmixMode == CrossmixMode.OFF) CrossmixMode.CROSSMIX else settings.crossmixMode
        )
    }
    LaunchedEffect(settings.crossmixMode) {
        if (settings.crossmixMode != CrossmixMode.OFF) lastActiveMode = settings.crossmixMode
    }

    val playerSnapshot by remember(viewModel) {
        viewModel.playerState
            .map(AutoMixPlayerSnapshot::from)
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = AutoMixPlayerSnapshot.from(viewModel.playerState.value)
    )
    val haptics = rememberMochiHaptics()
    val styleSheetState = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Large))
    val advancedSheetState = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Large))

    DisposableEffect(Unit) {
        onDispose { viewModel.cancelStylePreview() }
    }

    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
    val isEnabled = settings.crossmixMode != CrossmixMode.OFF
    val isSmart = settings.crossmixMode == CrossmixMode.CROSSMIX
    val isSmooth = settings.crossmixMode == CrossmixMode.AUTO
    val isManual = settings.crossmixMode == CrossmixMode.MANUAL
    val selectedStyle = remember(settings.crossmixStyle) { CrossmixStyle.fromSetting(settings.crossmixStyle) }

    val preview = playerSnapshot.preview.takeIf { !isManual }
    val plan = preview?.plan
    val nextTitle = preview?.incomingTitle?.ifBlank { null } ?: playerSnapshot.nextTitle
    val hasPair = !nextTitle.isNullOrBlank() && playerSnapshot.title.isNotBlank()
    val manualLength = if (isManual) {
        (settings.crossfadeDuration * 1_000L).coerceAtMost((playerSnapshot.durationMs / 2).coerceAtLeast(1_000L))
    } else null
    val showActions = playerSnapshot.canTestTransition &&
        playerSnapshot.durationMs >= (if (isManual) 1_000L else 45_000L) &&
        !playerSnapshot.mixing

    val presetLabel = stringResource(presetLabelRes(settings.crossmixPreset))
    val heroStatus = when (settings.crossmixMode) {
        CrossmixMode.OFF -> stringResource(R.string.automix_status_off)
        CrossmixMode.MANUAL -> "${stringResource(R.string.automix_mode_manual)} · ${settings.crossfadeDuration} s"
        CrossmixMode.AUTO -> stringResource(R.string.automix_mode_smooth)
        CrossmixMode.CROSSMIX -> {
            val plannedStyle = plan?.style?.takeIf { it != CrossmixStyle.EqualPower }?.label
            when {
                selectedStyle != null -> "${stringResource(R.string.automix_mode_smart_title)} · ${selectedStyle.label}"
                plannedStyle != null -> "${stringResource(R.string.automix_mode_smart_title)} · $plannedStyle"
                else -> "${stringResource(R.string.automix_mode_smart_title)} · $presetLabel"
            }
        }
    }

    val vocalShortLabel = when (settings.crossmixVocalMode) {
        VocalProtectionMode.OFF -> null
        VocalProtectionMode.MID_SIDE_POCKET -> stringResource(R.string.automix_vocal_mode_pocket_short)
        VocalProtectionMode.NEURAL_STEM -> stringResource(R.string.automix_vocal_mode_stem)
    }
    val transportShortLabel = stringResource(R.string.automix_transport_short)
    val advancedSummary = remember(
        settings.crossmixMode,
        settings.crossmixVocalMode,
        settings.crossmixHarmonicPriority,
        settings.useOnnxAnalysis,
        settings.transportFadeEnabled,
        settings.blendSkips,
        vocalShortLabel,
        transportShortLabel,
    ) {
        buildList {
            if (!isManual && vocalShortLabel != null) add(vocalShortLabel)
            if (isSmart && settings.crossmixHarmonicPriority) add("Camelot")
            if (!isManual && settings.useOnnxAnalysis) add("ONNX")
            if (settings.transportFadeEnabled || settings.blendSkips) add(transportShortLabel)
        }.joinToString(" · ")
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsLayout(
            title = stringResource(R.string.automix_screen_title),
            onBack = onBack
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 36.dp)
            ) {
                // ── 1. HERO HEADER (EqualizerPage visual twin) ───────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                                    )
                                )
                            )
                            .mochiBounce(isEnabled),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(38.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.automix_screen_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = heroStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isEnabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (isEnabled) FontWeight.SemiBold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp)
                    )
                }

                // ── 2. MASTER SWITCH CARD (EqualizerPage visual twin) ────────
                Surface(
                    onClick = {
                        haptics.confirm()
                        viewModel.setCrossmixMode(if (isEnabled) CrossmixMode.OFF else lastActiveMode)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .mochiPressDeform(scale = 0.98f),
                    shape = RoundedCornerShape(28.dp),
                    color = cardColor
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isEnabled) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.automix_enable_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.automix_enable_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        MochiSwitch(
                            checked = isEnabled,
                            onCheckedChange = { on ->
                                haptics.confirm()
                                viewModel.setCrossmixMode(if (on) lastActiveMode else CrossmixMode.OFF)
                            }
                        )
                    }
                }

                // ── 3. MAIN ACTIVE CONTROLS (Airy EqualizerPage rhythm) ──────
                AnimatedVisibility(
                    visible = isEnabled,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(14.dp))

                        // ── 3A. MODE + CLEAN CURVE CARD ──────────────────────
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(28.dp),
                            color = cardColor
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val modeIndex = when (settings.crossmixMode) {
                                    CrossmixMode.CROSSMIX -> 0
                                    CrossmixMode.AUTO -> 1
                                    CrossmixMode.MANUAL -> 2
                                    CrossmixMode.OFF -> 0
                                }
                                MochiSegmentedControl(
                                    items = persistentListOf(
                                        stringResource(R.string.automix_mode_smart),
                                        stringResource(R.string.automix_mode_smooth),
                                        stringResource(R.string.automix_mode_manual),
                                    ),
                                    selectedIndex = modeIndex,
                                    onSelect = { idx ->
                                        haptics.confirm()
                                        val nextMode = when (idx) {
                                            0 -> CrossmixMode.CROSSMIX
                                            1 -> CrossmixMode.AUTO
                                            else -> CrossmixMode.MANUAL
                                        }
                                        viewModel.setCrossmixMode(nextMode)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                val activeCurves = remember(plan, settings.manualCrossfadeCurve, settings.crossmixMode, selectedStyle) {
                                    when {
                                        isManual -> sampleManualCurve(settings.manualCrossfadeCurve)
                                        plan != null -> sampleCrossmixStyle(plan.style, plan = plan)
                                        isSmooth -> sampleCrossmixStyle(CrossmixStyle.EqualPower)
                                        else -> sampleCrossmixStyle(selectedStyle ?: CrossmixStyle.ClubIsolator)
                                    }
                                }
                                TransitionCurveCard(
                                    curves = activeCurves,
                                    outWaveform = plan?.outWaveform ?: FloatArray(0),
                                    inWaveform = plan?.inWaveform ?: FloatArray(0),
                                    liveProgress = if (playerSnapshot.mixing) playerSnapshot.mixProgress else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(148.dp)
                                )

                                // Minimalist 1-line pair + inline metric summary (zero pill clutter)
                                if (hasPair) {
                                    SlimPairFooter(
                                        outTitle = preview?.outgoingTitle?.ifBlank { playerSnapshot.title } ?: playerSnapshot.title,
                                        outArt = preview?.outgoingArtworkUri ?: playerSnapshot.artworkUri,
                                        inTitle = nextTitle.orEmpty(),
                                        inArt = preview?.incomingArtworkUri,
                                        plan = plan,
                                        manualDurationMs = manualLength,
                                        manualCurveLabel = if (isManual) curveLabel(settings.manualCrossfadeCurve) else null,
                                        canChangeStyle = isSmart && plan != null,
                                        onChangeStyle = {
                                            haptics.tapOpen()
                                            sheetPairOverrideMode = true
                                            galleryFilter = StyleGalleryFilter.ALL
                                            styleSheetState.show()
                                        },
                                    )
                                } else {
                                    Text(
                                        text = stringResource(
                                            when {
                                                isSmart -> R.string.automix_mode_smart_desc
                                                isSmooth -> R.string.automix_mode_smooth_desc
                                                else -> R.string.automix_mode_manual_desc
                                            }
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (isSmart || isSmooth) {
                                    val djFlowOn = settings.crossmixTiming == CrossmixTiming.DJ_FLOW
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f))
                                            .clickable {
                                                haptics.confirm()
                                                viewModel.setCrossmixTiming(
                                                    if (djFlowOn) CrossmixTiming.OUTRO else CrossmixTiming.DJ_FLOW
                                                )
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = if (djFlowOn) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.automix_timing_dj_flow_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = stringResource(R.string.automix_timing_dj_flow_hint),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        MochiSwitch(
                                            checked = djFlowOn,
                                            onCheckedChange = { on ->
                                                haptics.confirm()
                                                viewModel.setCrossmixTiming(
                                                    if (on) CrossmixTiming.DJ_FLOW else CrossmixTiming.OUTRO
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        // ── 3B. DJ PROFILES (EqualizerPage Quick Presets twin!) ──
                        if (isSmart) {
                            Spacer(modifier = Modifier.height(18.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 28.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.automix_section_profiles),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            haptics.tapOpen()
                                            sheetPairOverrideMode = false
                                            styleSheetState.show()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.automix_styles_count, CrossmixStyle.djEntries.size),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QUICK_PROFILES.forEach { preset ->
                                    MochiChip(
                                        label = stringResource(presetLabelRes(preset)),
                                        selected = settings.crossmixPreset == preset,
                                        onClick = {
                                            haptics.confirm()
                                            viewModel.applyCrossmixPreset(preset)
                                        }
                                    )
                                }
                                if (settings.crossmixPreset == CrossmixPreset.CUSTOM) {
                                    MochiChip(
                                        label = stringResource(R.string.automix_preset_custom),
                                        selected = true,
                                        onClick = {},
                                    )
                                }
                            }

                            // Only show a slim bar if user manually pinned a single style instead of Modo inteligente
                            if (selectedStyle != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(R.string.automix_fixed_style_banner, selectedStyle.label),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = stringResource(R.string.automix_back_to_smart),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                haptics.confirm()
                                                viewModel.setCrossmixStyle("Automatic")
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // ── 3C. SINGLE CLEAN TUNING CARD (EqualizerPage Effects twin!) ─
                        Spacer(modifier = Modifier.height(16.dp))
                        AutoMixGroupHeader(stringResource(R.string.automix_engine_title))

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(28.dp),
                            color = cardColor
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                if (isManual) {
                                    var sliderCrossfade by remember(settings.crossfadeDuration) {
                                        mutableFloatStateOf(settings.crossfadeDuration.toFloat())
                                    }
                                    MixSliderRow(
                                        title = stringResource(R.string.audio_crossfade_duration),
                                        valueLabel = "${sliderCrossfade.roundToInt()} s",
                                        highlighted = true,
                                    ) {
                                        MochiSlider(
                                            value = sliderCrossfade,
                                            onValueChange = { sliderCrossfade = it },
                                            onValueChangeFinished = {
                                                viewModel.setCrossfadeDuration(sliderCrossfade.roundToInt())
                                            },
                                            valueRange = 1f..15f,
                                            steps = 14,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CrossmixCurve.entries.forEach { curve ->
                                            MochiChip(
                                                label = curveLabel(curve),
                                                selected = settings.manualCrossfadeCurve == curve,
                                                onClick = {
                                                    haptics.confirm()
                                                    viewModel.setManualCrossfadeCurve(curve)
                                                }
                                            )
                                        }
                                    }
                                } else {
                                    // Blend length
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = stringResource(R.string.automix_length_title),
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        MochiSegmentedControl(
                                            items = persistentListOf(
                                                stringResource(R.string.automix_length_short),
                                                stringResource(R.string.automix_length_medium),
                                                stringResource(R.string.automix_length_long),
                                            ),
                                            selectedIndex = settings.crossmixLength.ordinal,
                                            onSelect = { idx ->
                                                haptics.confirm()
                                                viewModel.setCrossmixLength(CrossmixLength.entries[idx])
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    if (isSmart) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = stringResource(R.string.automix_tempo_title),
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            MochiSegmentedControl(
                                                items = persistentListOf(
                                                    stringResource(R.string.automix_tempo_off),
                                                    stringResource(R.string.automix_tempo_gentle),
                                                    stringResource(R.string.automix_tempo_full),
                                                    stringResource(R.string.automix_tempo_bridge_short),
                                                ),
                                                selectedIndex = settings.crossmixTempoMatch.ordinal,
                                                onSelect = { idx ->
                                                    haptics.confirm()
                                                    viewModel.setCrossmixTempoMatch(CrossmixTempoMatch.entries[idx])
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    // Recessed LUFS pill (exact EqualizerPage Auto-Limiter twin!)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f))
                                            .clickable {
                                                haptics.confirm()
                                                viewModel.toggleCrossmixLoudnessMatch(!settings.crossmixLoudnessMatch)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Tune,
                                            contentDescription = null,
                                            tint = if (settings.crossmixLoudnessMatch) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.automix_loudness_match_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = stringResource(R.string.automix_loudness_match_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        MochiSwitch(
                                            checked = settings.crossmixLoudnessMatch,
                                            onCheckedChange = {
                                                haptics.confirm()
                                                viewModel.toggleCrossmixLoudnessMatch(it)
                                            }
                                        )
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                                // Single clean entry point to all Pro / DSP / Neural / Transport controls
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            haptics.tapOpen()
                                            advancedSheetState.show()
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.automix_advanced_title),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = advancedSummary.ifBlank { stringResource(R.string.automix_advanced_desc_off) },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // ── 3D. BOTTOM ACTION BUTTONS (Exact EqualizerPage footer!) ──
                        if (showActions) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MochiButton(
                                    onClick = {
                                        haptics.confirm()
                                        viewModel.testAutoMix()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .mochiPressDeform(scale = 0.96f),
                                    style = MochiButtonStyle.Tonal,
                                    cornerRadius = 22.dp,
                                    colors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
                                        container = cardColor,
                                        content = MaterialTheme.colorScheme.onSurface,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.automix_test_mix),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                MochiButton(
                                    onClick = {
                                        haptics.confirm()
                                        viewModel.mixNow()
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .mochiPressDeform(scale = 0.96f),
                                    style = MochiButtonStyle.Tonal,
                                    cornerRadius = 22.dp,
                                    colors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
                                        container = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                        content = MaterialTheme.colorScheme.primary,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bolt,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.automix_mix_now),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // When Auto Mix is OFF, keep Transport & Neural controls 1 tap away without cluttering the screen
                if (!isEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        onClick = {
                            haptics.tapOpen()
                            advancedSheetState.show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                            .mochiPressDeform(scale = 0.98f),
                        shape = RoundedCornerShape(24.dp),
                        color = cardColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.automix_advanced_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.automix_advanced_desc_off),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // ── SHEET 1: 33 DJ STYLES + MODO INTELIGENTE ─────────────────────────
        MochiSheet(state = styleSheetState) {
            val isAutoGlobal = settings.crossmixStyle == "Automatic"
            val currentOverrideStyle = playerSnapshot.preview?.takeIf { it.styleOverridden }?.plan?.style
            val auditionHint = stringResource(R.string.automix_audition_hint)

            MochiSheetScaffold(
                header = {
                    MochiSheetHeader(
                        title = if (sheetPairOverrideMode) {
                            stringResource(R.string.automix_studio_title)
                        } else {
                            stringResource(R.string.automix_style_title)
                        },
                        actions = {
                            if (!sheetPairOverrideMode && settings.crossmixEnabledStyles.isNotEmpty()) {
                                TextButton(onClick = {
                                    haptics.confirm()
                                    viewModel.resetStylePool()
                                }) {
                                    Text(stringResource(R.string.automix_pool_reset), fontWeight = FontWeight.SemiBold)
                                }
                            }
                            MochiBarIconButton(
                                onClick = {
                                    viewModel.cancelStylePreview()
                                    styleSheetState.hide()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(android.R.string.cancel),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    )
                },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StyleGalleryFilter.entries.forEach { filter ->
                        MochiChip(
                            label = filterLabel(filter),
                            selected = galleryFilter == filter,
                            onClick = {
                                haptics.confirm()
                                galleryFilter = filter
                            },
                        )
                    }
                }

                if (galleryFilter == StyleGalleryFilter.ALL) {
                    StyleGalleryRow(
                        title = stringResource(R.string.automix_mode_smart_title),
                        subtitle = stringResource(R.string.automix_mode_smart_desc),
                        style = null,
                        selected = if (sheetPairOverrideMode) currentOverrideStyle == null else isAutoGlobal,
                        auditioning = false,
                        isFavorite = false,
                        inPool = true,
                        showPoolToggle = false,
                        onSelect = {
                            haptics.confirm()
                            viewModel.cancelStylePreview()
                            if (sheetPairOverrideMode) {
                                viewModel.overrideNextCrossmixStyle(null)
                            } else {
                                viewModel.setCrossmixStyle("Automatic")
                            }
                            styleSheetState.hide()
                        },
                        onAudition = null,
                        onToggleFavorite = null,
                        onTogglePool = null,
                    )
                }

                val filteredStyles = remember(galleryFilter, settings.crossmixFavoriteStyles) {
                    CrossmixStyle.djEntries.filter { style ->
                        when (galleryFilter) {
                            StyleGalleryFilter.ALL -> true
                            StyleGalleryFilter.FAVORITES -> style.name in settings.crossmixFavoriteStyles
                            StyleGalleryFilter.CLUB -> StyleTag.BEAT_SYNC in style.tags || StyleTag.EQ_MIX in style.tags || StyleTag.LOOP in style.tags
                            StyleGalleryFilter.VOCAL -> StyleTag.VOCAL_SAFE in style.tags
                            StyleGalleryFilter.ENERGY -> style.use == StyleUse.Lift || style.use == StyleUse.Fall || StyleTag.ENERGY_UP in style.tags || StyleTag.ENERGY_DOWN in style.tags
                            StyleGalleryFilter.CREATIVE -> style.use == StyleUse.Flavour || StyleTag.TURNTABLE in style.tags || StyleTag.SPATIAL in style.tags
                        }
                    }
                }

                SheetColumnsRow(items = filteredStyles, rowsPerColumn = 5, gutter = 0.dp, rowSpacing = 10.dp) { _, style ->
                    val isSelected = if (sheetPairOverrideMode) {
                        currentOverrideStyle == style
                    } else {
                        settings.crossmixStyle == style.name
                    }
                    val isFav = style.name in settings.crossmixFavoriteStyles
                    val isInPool = settings.crossmixEnabledStyles.isEmpty() || style.name in settings.crossmixEnabledStyles
                    val isAuditioning = playerSnapshot.auditioningStyle == style

                    StyleGalleryRow(
                        title = style.label,
                        subtitle = styleDescription(style),
                        style = style,
                        selected = isSelected,
                        auditioning = isAuditioning,
                        isFavorite = isFav,
                        inPool = isInPool,
                        showPoolToggle = !sheetPairOverrideMode && isAutoGlobal,
                        onSelect = {
                            haptics.confirm()
                            viewModel.cancelStylePreview()
                            if (sheetPairOverrideMode) {
                                viewModel.overrideNextCrossmixStyle(style)
                            } else {
                                viewModel.setCrossmixStyle(style.name)
                            }
                            styleSheetState.hide()
                        },
                        onAudition = {
                            haptics.confirm()
                            if (!playerSnapshot.isPlaying) {
                                Toast.makeText(context, auditionHint, Toast.LENGTH_SHORT).show()
                            } else {
                                viewModel.previewCrossmixStyle(style)
                            }
                        },
                        onToggleFavorite = {
                            haptics.confirm()
                            viewModel.toggleFavoriteStyle(style)
                        },
                        onTogglePool = {
                            haptics.confirm()
                            viewModel.toggleStyleInPool(style)
                        },
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // ── SHEET 2: ADVANCED PRO / DSP / NEURAL / TRANSPORT ─────────────────
        MochiSheet(state = advancedSheetState) {
            MochiSheetScaffold(
                header = {
                    MochiSheetHeader(
                        title = stringResource(R.string.automix_advanced_title),
                        actions = {
                            MochiBarIconButton(onClick = { advancedSheetState.hide() }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(android.R.string.cancel),
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    )
                },
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. Live Transition Inspector & Bar Nudge (only when a transition is planned)
                if (plan != null) {
                    SheetSectionLabel(stringResource(R.string.automix_sheet_section_inspector))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = cardColor,
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isSmart) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.automix_bar_nudge_label),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                                .clickable {
                                                    haptics.confirm()
                                                    viewModel.nudgeNextCrossmixBars(-1)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Remove,
                                                contentDescription = stringResource(R.string.automix_bar_nudge_dec_cd),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Text(
                                            text = if (plan.barNudge == 0) "0" else "${if (plan.barNudge > 0) "+" else ""}${plan.barNudge}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                                .clickable {
                                                    haptics.confirm()
                                                    viewModel.nudgeNextCrossmixBars(1)
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = stringResource(R.string.automix_bar_nudge_inc_cd),
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                            }
                            InspectorRow(
                                stringResource(R.string.automix_inspector_exit_point),
                                "${formatClockMs(plan.outStartMs)} · ${
                                    stringResource(
                                        if (plan.isDjEarlyExit) R.string.automix_timing_dj_flow
                                        else R.string.automix_timing_outro
                                    )
                                }",
                            )
                            InspectorRow(
                                stringResource(R.string.automix_inspector_tempo),
                                String.format("A %.2fx · B %.2fx", plan.outSpeed, plan.inSpeed),
                            )
                            InspectorRow(
                                stringResource(R.string.automix_inspector_loudness),
                                String.format("%+.1f dB (×%.2f)", plan.loudnessDeltaDb, plan.inGainTrim),
                            )
                            InspectorRow(
                                stringResource(R.string.automix_inspector_vocals),
                                plan.vocalSourceLabel.ifBlank { "—" },
                            )
                            InspectorRow(
                                stringResource(R.string.automix_inspector_latency),
                                String.format("%.0f ms", preview.learnedLatencyMs),
                            )
                            if (abs(preview.beatLockErrorMs) > 0.05) {
                                InspectorRow(
                                    stringResource(R.string.automix_inspector_lock),
                                    String.format("%+.1f ms", preview.beatLockErrorMs),
                                )
                            }
                        }
                    }
                }

                // 2. Musical Intelligence & DSP
                if (isSmart || isSmooth) {
                    SheetSectionLabel(stringResource(R.string.automix_sheet_section_dsp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        color = cardColor,
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.automix_vocal_mode_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                MochiSegmentedControl(
                                    items = persistentListOf(
                                        stringResource(R.string.automix_vocal_mode_off),
                                        stringResource(R.string.automix_vocal_mode_pocket_short),
                                        stringResource(R.string.automix_vocal_mode_stem),
                                    ),
                                    selectedIndex = settings.crossmixVocalMode.ordinal,
                                    onSelect = { idx ->
                                        haptics.confirm()
                                        viewModel.setCrossmixVocalMode(VocalProtectionMode.entries[idx])
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                            if (isSmart) {
                                InsetToggleRow(
                                    title = stringResource(R.string.automix_stunts_title),
                                    description = stringResource(R.string.automix_stunts_desc),
                                    checked = settings.crossmixStunts,
                                    onCheckedChange = {
                                        haptics.confirm()
                                        viewModel.toggleCrossmixStunts(it)
                                    },
                                )
                                InsetToggleRow(
                                    title = stringResource(R.string.automix_harmonic_priority_title),
                                    description = stringResource(R.string.automix_harmonic_priority_desc),
                                    checked = settings.crossmixHarmonicPriority,
                                    onCheckedChange = {
                                        haptics.confirm()
                                        viewModel.toggleCrossmixHarmonicPriority(it)
                                    },
                                )
                                InsetToggleRow(
                                    title = stringResource(R.string.automix_anti_repeat_title),
                                    description = stringResource(R.string.automix_anti_repeat_desc),
                                    checked = settings.crossmixAntiRepeat,
                                    onCheckedChange = {
                                        haptics.confirm()
                                        viewModel.toggleCrossmixAntiRepeat(it)
                                    },
                                )
                                InsetToggleRow(
                                    title = stringResource(R.string.automix_pitch_lock_title),
                                    description = stringResource(R.string.automix_pitch_lock_desc),
                                    checked = settings.crossmixPitchLock,
                                    onCheckedChange = {
                                        haptics.confirm()
                                        viewModel.toggleCrossmixPitchLock(it)
                                    },
                                )
                                InsetToggleRow(
                                    title = stringResource(R.string.automix_always_mix_title),
                                    description = stringResource(R.string.automix_always_mix_desc),
                                    checked = settings.crossmixAlwaysMix,
                                    onCheckedChange = {
                                        haptics.confirm()
                                        viewModel.toggleCrossmixAlwaysMix(it)
                                    },
                                )
                            }

                            if (settings.crossmixTiming == CrossmixTiming.OUTRO) {
                                InsetToggleRow(
                                    title = stringResource(R.string.automix_preserve_intros_title),
                                    description = stringResource(R.string.automix_preserve_intros_desc),
                                    checked = settings.crossmixPreserveIntros,
                                    onCheckedChange = {
                                        haptics.confirm()
                                        viewModel.setCrossmixPreserveIntros(it)
                                    },
                                )
                            }
                            InsetToggleRow(
                                title = stringResource(R.string.automix_gapless_albums_title),
                                description = stringResource(R.string.automix_gapless_albums_desc),
                                checked = settings.crossmixDisableForGapless,
                                onCheckedChange = {
                                    haptics.confirm()
                                    viewModel.toggleCrossmixDisableForGapless(it)
                                },
                            )
                        }
                    }
                }

                // 3. Neural Engine (Beat This! ONNX)
                SheetSectionLabel(stringResource(R.string.automix_section_neural))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = cardColor,
                ) {
                    Box(modifier = Modifier.padding(18.dp)) {
                        NeuralModelSection(
                            enabled = settings.useOnnxAnalysis,
                            modelState = automixModelState,
                            onToggleEnabled = {
                                haptics.confirm()
                                viewModel.toggleUseOnnxAnalysis(it)
                            },
                            onDownload = {
                                haptics.confirm()
                                viewModel.downloadAutomixModel()
                            },
                            onRequestDelete = {
                                haptics.confirm()
                                confirmDeleteModel = true
                            },
                        )
                    }
                }

                // 4. Transport Fade & Skip Blending
                SheetSectionLabel(stringResource(R.string.automix_sheet_section_transport))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = cardColor,
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptics.confirm()
                                    viewModel.toggleTransportFade(!settings.transportFadeEnabled)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SlowMotionVideo,
                                contentDescription = null,
                                tint = if (settings.transportFadeEnabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.automix_transport_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.automix_transport_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            MochiSwitch(
                                checked = settings.transportFadeEnabled,
                                onCheckedChange = {
                                    haptics.confirm()
                                    viewModel.toggleTransportFade(it)
                                }
                            )
                        }

                        AnimatedVisibility(
                            visible = settings.transportFadeEnabled,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                var sliderTransportFade by remember(settings.transportFadeSeconds) {
                                    mutableFloatStateOf(settings.transportFadeSeconds)
                                }
                                FadeCurvePicture(
                                    effect = settings.transportEffect,
                                    seconds = sliderTransportFade,
                                    animate = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(64.dp)
                                )
                                MixSliderRow(
                                    title = stringResource(R.string.automix_transport_duration),
                                    valueLabel = String.format("%.1f s", sliderTransportFade),
                                    highlighted = true,
                                ) {
                                    MochiSlider(
                                        value = sliderTransportFade,
                                        onValueChange = { sliderTransportFade = it },
                                        onValueChangeFinished = {
                                            viewModel.setTransportFadeSeconds(sliderTransportFade)
                                        },
                                        valueRange = 0.2f..3.0f,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TransportEffect.entries.forEach { effect ->
                                        MochiChip(
                                            label = transportEffectLabel(effect),
                                            selected = settings.transportEffect == effect,
                                            onClick = {
                                                haptics.confirm()
                                                viewModel.setTransportEffect(effect)
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                        InsetToggleRow(
                            title = stringResource(R.string.automix_blend_skips_title),
                            description = stringResource(R.string.automix_blend_skips_desc),
                            checked = settings.blendSkips,
                            onCheckedChange = {
                                haptics.confirm()
                                viewModel.toggleBlendSkips(it)
                            },
                        )

                        AnimatedVisibility(
                            visible = settings.blendSkips,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            InsetToggleRow(
                                title = stringResource(R.string.automix_blend_ahead_title),
                                description = stringResource(R.string.automix_blend_ahead_desc),
                                checked = settings.blendAhead,
                                onCheckedChange = {
                                    haptics.confirm()
                                    viewModel.toggleBlendAhead(it)
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        val modelMb = ((AutomixModels.totalBytes + 500_000L) / 1_000_000L).toInt()
        MochiDialog(
            visible = confirmDeleteModel,
            onDismissRequest = { confirmDeleteModel = false },
            title = stringResource(R.string.automix_model_delete_title),
            message = stringResource(R.string.automix_model_delete_warning, modelMb),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(android.R.string.cancel),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { confirmDeleteModel = false },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.automix_model_delete),
                    role = MochiDialogActionRole.Destructive,
                    onClick = {
                        confirmDeleteModel = false
                        viewModel.deleteAutomixModel()
                    },
                ),
            ),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// EQUALIZER-GRADE TRANSITION CURVE CARD (Twin of FrequencyResponseCard)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun TransitionCurveCard(
    curves: StyleCurves,
    outWaveform: FloatArray,
    inWaveform: FloatArray,
    liveProgress: Float?,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(surfaceBg)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 6.dp, bottom = 18.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawWithCache onDrawBehind {}

                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                    val gridColor = onSurfaceVariant.copy(alpha = 0.14f)
                    val axisColor = onSurfaceVariant.copy(alpha = 0.28f)
                    val gridStrokeW = 1.dp.toPx()
                    val swapX = w * curves.swapShare.coerceIn(0.05f, 0.95f)
                    val bars = (curves.lengthBeats / 4).coerceIn(2, 8)
                    val hasWave = outWaveform.isNotEmpty() || inWaveform.isNotEmpty()

                    val outStroke = Path()
                    val outFill = Path()
                    val inStroke = Path()
                    val inFill = Path()
                    val n = curves.out.size.coerceAtLeast(2)

                    for (i in 0 until n) {
                        val x = w * (i.toFloat() / (n - 1))
                        val yOut = h * (1f - curves.out[i].coerceIn(0f, 1f))
                        val yIn = h * (1f - curves.inc[i].coerceIn(0f, 1f))
                        if (i == 0) {
                            outStroke.moveTo(x, yOut)
                            outFill.moveTo(x, h)
                            outFill.lineTo(x, yOut)
                            inStroke.moveTo(x, yIn)
                            inFill.moveTo(x, h)
                            inFill.lineTo(x, yIn)
                        } else {
                            outStroke.lineTo(x, yOut)
                            outFill.lineTo(x, yOut)
                            inStroke.lineTo(x, yIn)
                            inFill.lineTo(x, yIn)
                        }
                    }
                    outFill.lineTo(w, h); outFill.close()
                    inFill.lineTo(w, h); inFill.close()

                    val outFillBrush = Brush.verticalGradient(
                        colors = listOf(onSurfaceVariant.copy(alpha = 0.10f), Color.Transparent),
                        startY = 0f,
                        endY = h,
                    )
                    val inFillBrush = Brush.verticalGradient(
                        colors = listOf(primary.copy(alpha = 0.24f), primary.copy(alpha = 0.02f)),
                        startY = 0f,
                        endY = h,
                    )
                    val outStrokeStyle = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val inStrokeStyle = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

                    val swapIdx = (curves.swapShare * (n - 1)).roundToInt().coerceIn(0, n - 1)
                    val swapY = h * (1f - maxOf(curves.out[swapIdx], curves.inc[swapIdx]).coerceIn(0f, 1f))
                    val haloColor = primary.copy(alpha = 0.22f)
                    val haloRadius = 8.5.dp.toPx()
                    val dotRadius = 3.8.dp.toPx()

                    onDrawBehind {
                        drawLine(gridColor, Offset(0f, h * 0.25f), Offset(w, h * 0.25f), strokeWidth = gridStrokeW, pathEffect = dash)
                        drawLine(gridColor, Offset(0f, h * 0.50f), Offset(w, h * 0.50f), strokeWidth = gridStrokeW, pathEffect = dash)
                        drawLine(gridColor, Offset(0f, h * 0.75f), Offset(w, h * 0.75f), strokeWidth = gridStrokeW, pathEffect = dash)
                        drawLine(axisColor, Offset(0f, h), Offset(w, h), strokeWidth = gridStrokeW)

                        for (b in 1 until bars) {
                            val gx = w * (b.toFloat() / bars)
                            drawLine(gridColor, Offset(gx, 0f), Offset(gx, h), strokeWidth = gridStrokeW, pathEffect = dash)
                        }

                        // Whisper-subtle waveform texture only when real audio analysis is present
                        if (hasWave) {
                            val barCount = 36
                            val step = w / barCount
                            val barW = (step * 0.36f).coerceAtLeast(1.5f)
                            for (b in 0 until barCount) {
                                val frac = b.toFloat() / (barCount - 1)
                                val ci = (frac * (n - 1)).roundToInt().coerceIn(0, n - 1)
                                val x = b * step + (step - barW) * 0.5f
                                val waveOut = if (outWaveform.isNotEmpty()) {
                                    outWaveform[(frac * (outWaveform.size - 1)).roundToInt().coerceIn(0, outWaveform.lastIndex)]
                                } else 0.35f
                                val waveIn = if (inWaveform.isNotEmpty()) {
                                    inWaveform[(frac * (inWaveform.size - 1)).roundToInt().coerceIn(0, inWaveform.lastIndex)]
                                } else 0.35f
                                val env = maxOf(waveOut * curves.out[ci], waveIn * curves.inc[ci])
                                val bh = (env * h * 0.62f).coerceAtLeast(2f)
                                drawRoundRect(
                                    color = onSurfaceVariant.copy(alpha = 0.06f),
                                    topLeft = Offset(x, h - bh),
                                    size = Size(barW, bh),
                                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                                )
                            }
                        }

                        drawPath(outFill, brush = outFillBrush)
                        drawPath(inFill, brush = inFillBrush)
                        drawPath(outStroke, color = onSurfaceVariant.copy(alpha = 0.68f), style = outStrokeStyle)
                        drawPath(inStroke, color = primary, style = inStrokeStyle)

                        drawLine(primary.copy(alpha = 0.24f), Offset(swapX, 0f), Offset(swapX, h), strokeWidth = gridStrokeW, pathEffect = dash)
                        drawCircle(color = haloColor, radius = haloRadius, center = Offset(swapX, swapY))
                        drawCircle(color = primary, radius = dotRadius, center = Offset(swapX, swapY))

                        if (liveProgress != null) {
                            val px = w * liveProgress.coerceIn(0f, 1f)
                            drawLine(primary, Offset(px, 0f), Offset(px, h), strokeWidth = 2.dp.toPx())
                            drawCircle(primary, radius = 3.5.dp.toPx(), center = Offset(px, 0f))
                        }
                    }
                }
        )

        val totalBeats = curves.lengthBeats.coerceAtLeast(4)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val labels = listOf(0, totalBeats / 4, totalBeats / 2, (totalBeats * 3) / 4, totalBeats)
            labels.forEachIndexed { idx, b ->
                Text(
                    text = if (idx == labels.lastIndex) "${b}b" else "$b",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = onSurfaceVariant.copy(alpha = 0.64f),
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// MINIMALIST PAIR FOOTER (Zero pill clutter)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SlimPairFooter(
    outTitle: String,
    outArt: Uri?,
    inTitle: String,
    inArt: Uri?,
    plan: CrossmixPlan?,
    manualDurationMs: Long?,
    manualCurveLabel: String?,
    canChangeStyle: Boolean,
    onChangeStyle: () -> Unit,
) {
    val context = LocalContext.current
    val mixDurationMs = plan?.mixDurationMs ?: manualDurationMs
    val djExitLabel = if (plan != null && plan.isDjEarlyExit) {
        stringResource(R.string.automix_exit_at, formatClockMs(plan.outStartMs))
    } else null
    val metaLine = remember(plan, mixDurationMs, manualCurveLabel, djExitLabel) {
        buildList {
            if (!djExitLabel.isNullOrBlank()) add(djExitLabel)
            if (plan != null) add("${plan.lengthBeats} beats")
            if (mixDurationMs != null && djExitLabel == null) {
                val sec = NumberFormat.getNumberInstance()
                    .apply { maximumFractionDigits = 1 }
                    .format(mixDurationMs / 1_000.0)
                add("$sec s")
            }
            if (plan != null && plan.harmonicMatch != HarmonicMatch.UNKNOWN &&
                !plan.outCamelot.isNullOrBlank() && !plan.inCamelot.isNullOrBlank()
            ) {
                add("${plan.outCamelot}→${plan.inCamelot}")
            }
            if (plan?.beatMatched == true && djExitLabel == null) {
                val bpm = (60_000.0 * plan.outSpeed / plan.outBeatMs).roundToInt()
                add("$bpm BPM")
            }
            if (!manualCurveLabel.isNullOrBlank()) add(manualCurveLabel)
        }.joinToString(" · ")
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SlimArtThumb(uri = outArt, context = context)
            Text(
                text = outTitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = inTitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
            SlimArtThumb(uri = inArt, context = context)
        }

        if (metaLine.isNotEmpty() || (plan != null && plan.style != CrossmixStyle.EqualPower)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (plan != null && plan.style != CrossmixStyle.EqualPower) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .then(
                                if (canChangeStyle) {
                                    Modifier.clickable(
                                        onClickLabel = stringResource(R.string.automix_override_style),
                                        onClick = onChangeStyle,
                                    )
                                } else Modifier
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = plan.style.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                        if (canChangeStyle) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    if (metaLine.isNotEmpty()) {
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        )
                    }
                }
                if (metaLine.isNotEmpty()) {
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlimArtThumb(uri: Uri?, context: android.content.Context) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
        contentAlignment = Alignment.Center,
    ) {
        if (uri != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(uri)
                    .crossfade(true)
                    .size(80)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun CompactActionPill(
    text: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val fg = if (highlighted) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1,
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// STYLE GALLERY ROW (EqualizerPage PresetPickerRow twin + Audition/Star/Pool)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun StyleGalleryRow(
    title: String,
    subtitle: String,
    style: CrossmixStyle?,
    selected: Boolean,
    auditioning: Boolean,
    isFavorite: Boolean,
    inPool: Boolean,
    showPoolToggle: Boolean,
    onSelect: () -> Unit,
    onAudition: (() -> Unit)?,
    onToggleFavorite: (() -> Unit)?,
    onTogglePool: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val rowAlpha = if (showPoolToggle && !inPool) 0.55f else 1f
    val borderCol = when {
        auditioning -> colors.primary
        selected -> colors.primary
        else -> colors.outlineVariant.copy(alpha = 0.30f)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(rowAlpha)
            .mochiPressDeform(scale = 0.98f)
            .clip(RoundedCornerShape(22.dp))
            .border(
                width = if (selected || auditioning) 2.dp else 1.dp,
                color = borderCol,
                shape = RoundedCornerShape(22.dp)
            )
            .clickable(onClick = onSelect),
        shape = RoundedCornerShape(22.dp),
        color = if (selected || auditioning) colors.primaryContainer.copy(alpha = 0.40f)
        else colors.surfaceContainerLow.copy(alpha = 0.72f)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (style == null) {
                Box(
                    modifier = Modifier
                        .width(74.dp)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                TransitionPicture(
                    style = style,
                    animate = selected || auditioning,
                    modifier = Modifier
                        .width(74.dp)
                        .height(40.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) colors.primary else colors.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (style != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (onAudition != null) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (auditioning) colors.primary
                                    else colors.primary.copy(alpha = 0.12f)
                                )
                                .clickable(onClick = onAudition),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (auditioning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (auditioning) R.string.automix_audition_stop_cd else R.string.automix_audition_play_cd
                                ),
                                tint = if (auditioning) colors.onPrimary else colors.primary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                    if (onToggleFavorite != null) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onToggleFavorite),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = stringResource(
                                    if (isFavorite) R.string.cd_remove_from_favorites else R.string.cd_add_to_favorites
                                ),
                                tint = if (isFavorite) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    if (showPoolToggle && onTogglePool != null) {
                        MochiCheckbox(
                            checked = inPool,
                            onCheckedChange = { onTogglePool() },
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// CURVE THUMBNAILS (Public API preserved)
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun TransitionPicture(
    style: CrossmixStyle,
    animate: Boolean,
    modifier: Modifier = Modifier,
    plan: CrossmixPlan? = null,
) {
    val curves = remember(style, plan) { sampleCrossmixStyle(style, plan = plan) }
    CurveThumbnailBase(curves = curves, animate = animate, modifier = modifier)
}

@Composable
fun FadeCurvePicture(
    effect: TransportEffect,
    seconds: Float,
    modifier: Modifier = Modifier,
    animate: Boolean = false,
) {
    val curves = remember(effect, seconds) { sampleTransportEffect(effect, seconds) }
    CurveThumbnailBase(curves = curves, animate = animate, modifier = modifier)
}

@Composable
private fun CurveThumbnailBase(
    curves: StyleCurves,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val progress = remember(curves) { mutableFloatStateOf(0f) }
    val settled by rememberMochiNavSettled()
    LaunchedEffect(curves, animate, settled) {
        if (!animate) {
            progress.floatValue = 1f
            return@LaunchedEffect
        }
        if (!settled) return@LaunchedEffect
        var lastNs = withFrameNanos { it }
        while (isActive) {
            val nowNs = withFrameNanos { it }
            val dtSec = ((nowNs - lastNs).coerceIn(0L, 64_000_000L)) / 1_000_000_000f
            lastNs = nowNs
            progress.floatValue = (progress.floatValue + dtSec * 0.36f) % 1f
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.70f)
    val surface = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
    val guide = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Spacer(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(surface)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val pad = 6.dp.toPx()
                val innerW = (w - pad * 2).coerceAtLeast(1f)
                val innerH = (h - pad * 2).coerceAtLeast(1f)
                val baseY = pad + innerH
                val swapX = pad + innerW * curves.swapShare
                val dash = PathEffect.dashPathEffect(floatArrayOf(4f, 5f), 0f)

                val outPath = Path()
                val inPath = Path()
                val inFill = Path()
                val n = curves.out.size.coerceAtLeast(2)
                for (i in 0 until n) {
                    val x = pad + innerW * (i.toFloat() / (n - 1))
                    val yOut = pad + innerH * (1f - curves.out[i])
                    val yIn = pad + innerH * (1f - curves.inc[i])
                    if (i == 0) {
                        outPath.moveTo(x, yOut)
                        inPath.moveTo(x, yIn)
                        inFill.moveTo(x, baseY)
                        inFill.lineTo(x, yIn)
                    } else {
                        outPath.lineTo(x, yOut)
                        inPath.lineTo(x, yIn)
                        inFill.lineTo(x, yIn)
                    }
                }
                inFill.lineTo(pad + innerW, baseY)
                inFill.close()

                val inBrush = Brush.verticalGradient(listOf(primary.copy(alpha = 0.22f), Color.Transparent), pad, baseY)
                val outStroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val inStroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

                onDrawBehind {
                    drawLine(guide, Offset(swapX, pad), Offset(swapX, baseY), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                    drawPath(inFill, brush = inBrush)
                    drawPath(outPath, color = secondary, style = outStroke)
                    drawPath(inPath, color = primary, style = inStroke)
                    if (animate) {
                        val playX = pad + innerW * progress.floatValue
                        drawLine(primary.copy(alpha = 0.65f), Offset(playX, pad), Offset(playX, baseY), strokeWidth = 1.4.dp.toPx())
                    }
                }
            }
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// SHARED EQUALIZER-STYLE PRIMITIVES
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun AutoMixGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp)
    )
}

@Composable
private fun SheetSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp)
    )
}

@Composable
private fun MixSliderRow(
    title: String,
    valueLabel: String,
    highlighted: Boolean,
    slider: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Surface(
                shape = CircleShape,
                color = if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (highlighted) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
        slider()
    }
}

@Composable
private fun InsetToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MochiSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun InspectorRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun NeuralModelSection(
    enabled: Boolean,
    modelState: AutomixModels.State,
    onToggleEnabled: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val modelMb = ((AutomixModels.totalBytes + 500_000L) / 1_000_000L).toInt()
    val isDownloading = modelState is AutomixModels.State.Downloading
    val statusIcon = when (modelState) {
        AutomixModels.State.Ready -> Icons.Rounded.CheckCircle
        AutomixModels.State.Failed -> Icons.Rounded.Refresh
        else -> Icons.Rounded.CloudDownload
    }
    val modelSubtitle = when (modelState) {
        AutomixModels.State.Ready -> stringResource(R.string.automix_model_ready, modelMb)
        AutomixModels.State.Missing -> stringResource(R.string.automix_model_missing)
        AutomixModels.State.Failed -> stringResource(R.string.automix_model_failed)
        is AutomixModels.State.Downloading -> stringResource(
            R.string.automix_model_downloading,
            modelMb,
            (modelState.fraction * 100f).roundToInt().coerceIn(0, 100),
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onToggleEnabled(!enabled) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Speed,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.automix_onnx_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.automix_onnx_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MochiSwitch(checked = enabled, onCheckedChange = onToggleEnabled)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = statusIcon,
                contentDescription = null,
                tint = if (modelState is AutomixModels.State.Failed) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = modelSubtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!isDownloading) {
                when (modelState) {
                    AutomixModels.State.Ready -> {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f))
                                .clickable(onClick = onRequestDelete)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                            Text(
                                text = stringResource(R.string.automix_model_delete),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    AutomixModels.State.Failed -> {
                        CompactActionPill(
                            text = stringResource(R.string.automix_model_retry),
                            highlighted = true,
                            onClick = onDownload,
                        )
                    }
                    AutomixModels.State.Missing -> {
                        CompactActionPill(
                            text = stringResource(R.string.automix_model_download, modelMb),
                            highlighted = true,
                            onClick = onDownload,
                        )
                    }
                    is AutomixModels.State.Downloading -> Unit
                }
            }
        }

        if (modelState is AutomixModels.State.Downloading) {
            MochiProgressBar(
                progress = modelState.fraction.coerceIn(0f, 1f),
                modifier = Modifier.fillMaxWidth(),
                height = 6.dp,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// LABELS & DESCRIPTIONS
// ─────────────────────────────────────────────────────────────────────────────

private fun formatClockMs(ms: Long): String {
    val total = (ms / 1_000L).coerceAtLeast(0L)
    return "%d:%02d".format(total / 60L, total % 60L)
}

private fun presetLabelRes(preset: CrossmixPreset): Int = when (preset) {
    CrossmixPreset.PURIST -> R.string.automix_preset_purist
    CrossmixPreset.CLUB -> R.string.automix_preset_club
    CrossmixPreset.FESTIVAL -> R.string.automix_preset_festival
    CrossmixPreset.CHILL -> R.string.automix_preset_chill
    CrossmixPreset.CUSTOM -> R.string.automix_preset_custom
}

@Composable
private fun curveLabel(curve: CrossmixCurve): String = stringResource(
    when (curve) {
        CrossmixCurve.EQUAL_POWER -> R.string.automix_curve_equal_power
        CrossmixCurve.S_CURVE -> R.string.automix_curve_s_curve
        CrossmixCurve.LINEAR -> R.string.automix_curve_linear
        CrossmixCurve.DJ_CUT -> R.string.automix_curve_dj_cut
    }
)

@Composable
private fun transportEffectLabel(effect: TransportEffect): String = stringResource(
    when (effect) {
        TransportEffect.OFF -> R.string.automix_transport_fx_volume
        TransportEffect.ECHO -> R.string.automix_transport_fx_echo
        TransportEffect.REWIND -> R.string.automix_transport_fx_rewind
        TransportEffect.TAPE_STOP -> R.string.automix_transport_fx_tape_stop
        TransportEffect.FAR_AWAY -> R.string.automix_transport_fx_far_away
        TransportEffect.REVERB -> R.string.automix_transport_fx_reverb
        TransportEffect.FILTER -> R.string.automix_transport_fx_filter
    }
)

@Composable
private fun filterLabel(filter: StyleGalleryFilter): String = stringResource(
    when (filter) {
        StyleGalleryFilter.ALL -> R.string.automix_filter_all
        StyleGalleryFilter.FAVORITES -> R.string.automix_filter_favorites
        StyleGalleryFilter.CLUB -> R.string.automix_filter_club
        StyleGalleryFilter.VOCAL -> R.string.automix_filter_vocal
        StyleGalleryFilter.ENERGY -> R.string.automix_filter_energy
        StyleGalleryFilter.CREATIVE -> R.string.automix_filter_creative
    }
)

private fun styleDescription(style: CrossmixStyle): String = when (style) {
    CrossmixStyle.SilkBlend -> "Cruce suave con cambio limpio de graves y filtro en agudos."
    CrossmixStyle.BassSwap -> "Sincroniza el compás e intercambia los graves LR4 justo en el golpe."
    CrossmixStyle.ClubIsolator -> "Mezcla estilo consola DJM de 3 bandas: agudos, medios y cambio exacto de bajo."
    CrossmixStyle.VocalBridge -> "Flota la última voz saliente con reverb y eco sobre el ritmo entrante sin choques."
    CrossmixStyle.OutroLoopExtend -> "Captura un loop rítmico limpio del cierre y lo disuelve mientras entra el siguiente tema."
    CrossmixStyle.TempoGlide -> "Puente filtrado resonante diseñado para deslizar el BPM entre tempos distintos."
    CrossmixStyle.FilterSweep -> "Barrido de filtro paso-bajo y paso-alto para separar ambas pistas."
    CrossmixStyle.HighPassLift -> "Eleva el filtro paso-alto hasta la caída del siguiente tema."
    CrossmixStyle.EchoOut -> "Repite el último compás con eco al ritmo antes de entrar."
    CrossmixStyle.DubThrow -> "Eco ping-pong cálido y reverberación amplia en la salida."
    CrossmixStyle.ReverbWash -> "Disuelve la canción saliente en una cola de reverberación de sala."
    CrossmixStyle.SpiralWash -> "Eco espiral modulado y apertura estéreo etérea estilo Pioneer DJM."
    CrossmixStyle.Backspin -> "Frena y rebobina el plato como un DJ antes del corte."
    CrossmixStyle.RewindWash -> "Rebobinado rápido envuelto en reverberación."
    CrossmixStyle.TapeStop -> "Desacelera la cinta hasta detenerse por completo."
    CrossmixStyle.VinylBrakeEcho -> "Freno analógico de vinilo capturado por una cola de eco sincronizado al beat."
    CrossmixStyle.PowerDown -> "Apagado analógico lento con caída de tono y eco ambiental."
    CrossmixStyle.LoopRoll -> "Acelera un loop de 1 beat a 1/8 de beat hacia la caída."
    CrossmixStyle.StutterGate -> "Cortes rítmicos sincronizados al tempo durante la mezcla."
    CrossmixStyle.RiserBuild -> "Ruido ascendente y subida de energía antes del drop."
    CrossmixStyle.Downlifter -> "Barrido descendente ideal cuando baja la energía."
    CrossmixStyle.PhaserGlide -> "Modulación flanger/phaser suave entre ambas canciones."
    CrossmixStyle.LofiMelt -> "Bitcrush y saturación cálida lo-fi que se funden con el siguiente tema."
    CrossmixStyle.SpatialOrbit -> "Orbita el audio saliente alrededor mientras entra el nuevo."
    CrossmixStyle.DopplerPass -> "Efecto de paso lateral de izquierda a derecha."
    CrossmixStyle.VocalHandoff -> "Aísla y deja resonar la última frase vocal mientras entra la siguiente."
    CrossmixStyle.DropCut -> "Corte limpio de graves justo antes del drop entrante."
    CrossmixStyle.GateFade -> "Puerta rítmica gradual en negras y corcheas."
    CrossmixStyle.HarmonicGlide -> "Cruce progresivo de medios pensado para tonalidades afines."
    CrossmixStyle.BreakdownBridge -> "Puente filtrado que abre paso al nuevo tema."
    CrossmixStyle.ThunderDrop -> "Eco + caída potente de graves en el impacto."
    CrossmixStyle.FarAway -> "Aleja la canción saliente en el espacio mientras la nueva llega al frente."
    CrossmixStyle.Dampen -> "Atenúa la canción saliente detrás de un muro cálido y suave."
    CrossmixStyle.EqualPower -> ""
}
