package com.soundly.ui.screens.settings.pages

import com.soundly.ui.componentes.SheetColumnsRow
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawWithCache
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.player.eq.EqLayout
import com.soundly.player.eq.EqTuning
import com.soundly.player.eq.EqualizerMode
import com.soundly.player.eq.EqualizerPreset
import com.soundly.ui.screens.settings.SettingsLayout
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.mochiSheetBackdrop
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.utils.MochiHaptics
import ui.feice.mochi.utils.rememberMochiHaptics
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

private const val GRAPH_MIN_HZ = 20f
private const val GRAPH_MAX_HZ = 20_000f
private const val GRAPH_MAX_DB = 15f

private val QUICK_PRESETS = listOf(
    EqualizerPreset.FLAT,
    EqualizerPreset.BASS_BOOST,
    EqualizerPreset.VOCAL,
    EqualizerPreset.ELECTRONIC,
    EqualizerPreset.ROCK,
    EqualizerPreset.POP,
    EqualizerPreset.HIP_HOP,
    EqualizerPreset.JAZZ,
    EqualizerPreset.CLASSICAL,
    EqualizerPreset.LOUDNESS,
)

private val ALL_SELECTABLE_PRESETS = EqualizerPreset.entries.filter { it != EqualizerPreset.CUSTOM }

@Composable
fun EqualizerPage(
    onBack: () -> Unit,
    viewModel: EqualizerViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val haptics = rememberMochiHaptics()
    val presetSheetState = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Large))

    var activeBandIndex by remember { mutableIntStateOf(-1) }

    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
    val activePreset = remember(settings.equalizerPreset) {
        EqualizerPreset.fromName(settings.equalizerPreset)
    }
    val liveTuning = remember(settings) { settings.toEqTuning() }

    val statusText = if (!settings.equalizerEnabled) {
        stringResource(R.string.equalizer_status_off)
    } else if (settings.equalizerMode == EqualizerMode.DYNAMIC) {
        stringResource(R.string.equalizer_status_dynamic)
    } else {
        stringResource(presetLabelRes(activePreset))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            SettingsLayout(
                title = stringResource(R.string.equalizer_title),
                onBack = onBack
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 36.dp)
                ) {
                    // 1. Hero Header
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
                                .mochiBounce(settings.equalizerEnabled),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(38.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = stringResource(R.string.equalizer_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (settings.equalizerEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (settings.equalizerEnabled) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    // 2. Master Switch Card
                    Surface(
                        onClick = {
                            haptics.confirm()
                            viewModel.toggleEqualizer(!settings.equalizerEnabled)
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
                                        if (settings.equalizerEnabled) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Equalizer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.equalizer_enable_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.equalizer_enable_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            MochiSwitch(
                                checked = settings.equalizerEnabled,
                                onCheckedChange = {
                                    haptics.confirm()
                                    viewModel.toggleEqualizer(it)
                                }
                            )
                        }
                    }

                    // 3. Main DSP Controls (animated on master toggle)
                    AnimatedVisibility(
                        visible = settings.equalizerEnabled,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(14.dp))

                            // Mode Switch + Live Frequency Response Curve Card
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(28.dp),
                                color = cardColor
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    MochiSegmentedControl(
                                        items = persistentListOf(
                                            stringResource(R.string.equalizer_mode_graphic),
                                            stringResource(R.string.equalizer_mode_dynamic),
                                        ),
                                        selectedIndex = if (settings.equalizerMode == EqualizerMode.GRAPHIC) 0 else 1,
                                        onSelect = { idx ->
                                            haptics.confirm()
                                            viewModel.setMode(
                                                if (idx == 0) EqualizerMode.GRAPHIC else EqualizerMode.DYNAMIC
                                            )
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    FrequencyResponseCard(
                                        tuning = liveTuning,
                                        mode = settings.equalizerMode,
                                        activeBandIndex = activeBandIndex,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(152.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            if (settings.equalizerMode == EqualizerMode.GRAPHIC) {
                                // Presets Header + Browse All
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 28.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = stringResource(R.string.equalizer_section_presets),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                haptics.tapOpen()
                                                presetSheetState.show()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.equalizer_presets_all),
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

                                // Quick Preset Chips
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 20.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    QUICK_PRESETS.forEach { preset ->
                                        MochiChip(
                                            label = stringResource(presetLabelRes(preset)),
                                            selected = activePreset == preset,
                                            onClick = {
                                                haptics.confirm()
                                                viewModel.selectPreset(preset)
                                            }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                EqualizerGroupHeader(stringResource(R.string.equalizer_section_bands))

                                // 10-Band Precision Faders (zero scroll conflict!)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(28.dp),
                                    color = cardColor
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                                            val fitAllOnScreen = maxWidth >= 310.dp
                                            val rowModifier = if (fitAllOnScreen) {
                                                Modifier
                                                    .fillMaxWidth()
                                                    .height(228.dp)
                                            } else {
                                                Modifier
                                                    .fillMaxWidth()
                                                    .height(228.dp)
                                                    .horizontalScroll(rememberScrollState())
                                            }
                                            Row(
                                                modifier = rowModifier,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                for (index in 0 until EqLayout.BAND_COUNT) {
                                                    val gainDb = settings.equalizerBandsDb.getOrElse(index) { 0f }
                                                    EqVerticalFader(
                                                        label = EqLayout.BAND_LABELS[index],
                                                        gainDb = gainDb,
                                                        isActive = activeBandIndex == index,
                                                        haptics = haptics,
                                                        onActiveChanged = { dragging ->
                                                            activeBandIndex = if (dragging) index else -1
                                                        },
                                                        onValueChange = { db ->
                                                            viewModel.setBandGainDb(index, db)
                                                        },
                                                        onCommit = { viewModel.commitPendingChanges() },
                                                        onReset = { viewModel.resetBand(index) },
                                                        modifier = if (fitAllOnScreen) {
                                                            Modifier
                                                                .weight(1f)
                                                                .fillMaxHeight()
                                                        } else {
                                                            Modifier
                                                                .width(34.dp)
                                                                .fillMaxHeight()
                                                        }
                                                    )
                                                }
                                            }
                                        }

                                        Text(
                                            text = stringResource(R.string.equalizer_bands_hint),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp)
                                        )
                                    }
                                }
                            } else {
                                // Dynamic 11x11 Tone Pad Mode
                                EqualizerGroupHeader(stringResource(R.string.equalizer_section_tone))

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(28.dp),
                                    color = cardColor
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        DynamicTonePad(
                                            toneX = settings.equalizerToneX,
                                            toneY = settings.equalizerToneY,
                                            haptics = haptics,
                                            onToneChange = { x, y -> viewModel.setTonePad(x, y) },
                                            onCommit = { viewModel.commitPendingChanges() },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(232.dp)
                                        )

                                        MochiSegmentedControl(
                                            items = persistentListOf(
                                                stringResource(R.string.equalizer_tone_broad),
                                                stringResource(R.string.equalizer_tone_focused),
                                            ),
                                            selectedIndex = if (settings.equalizerToneFocused) 1 else 0,
                                            onSelect = { idx ->
                                                haptics.confirm()
                                                viewModel.setToneFocused(idx == 1)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )

                                        Text(
                                            text = stringResource(R.string.equalizer_tone_hint),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(18.dp))

                            // 4. Preamp, Auto-Limiter & DSP Effects Card
                            EqualizerGroupHeader(stringResource(R.string.equalizer_section_effects))

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(28.dp),
                                color = cardColor
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(18.dp)
                                ) {
                                    // Preamp
                                    EqControlSliderRow(
                                        title = stringResource(R.string.equalizer_preamp),
                                        valueLabel = formatSignedDb(settings.equalizerPreampDb),
                                        highlighted = abs(settings.equalizerPreampDb) >= 0.1f,
                                    ) {
                                        MochiSlider(
                                            value = settings.equalizerPreampDb,
                                            onValueChange = { viewModel.setPreampDb(it) },
                                            onValueChangeFinished = { viewModel.commitPendingChanges() },
                                            valueRange = -EqLayout.PREAMP_RANGE_DB..EqLayout.PREAMP_RANGE_DB,
                                            origin = 0f,
                                            detents = listOf(0f),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    // Auto-Limiter toggle
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f))
                                            .clickable {
                                                haptics.confirm()
                                                viewModel.toggleLimiter(!settings.equalizerLimiterEnabled)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.GppGood,
                                            contentDescription = null,
                                            tint = if (settings.equalizerLimiterEnabled) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.equalizer_limiter_title),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = stringResource(R.string.equalizer_limiter_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        MochiSwitch(
                                            checked = settings.equalizerLimiterEnabled,
                                            onCheckedChange = {
                                                haptics.confirm()
                                                viewModel.toggleLimiter(it)
                                            }
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                                    // Bass Boost (80 Hz DSP)
                                    EqCounterSliderRow(
                                        title = stringResource(R.string.equalizer_bass_boost),
                                        percent = (settings.bassBoostStrength / 10f).roundToInt(),
                                    ) {
                                        MochiSlider(
                                            value = settings.bassBoostStrength.toFloat(),
                                            onValueChange = { viewModel.setBassBoost(it.roundToInt()) },
                                            onValueChangeFinished = { viewModel.commitPendingChanges() },
                                            valueRange = 0f..1000f,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    // Stereo Width (Bass-anchored Mid/Side DSP)
                                    EqCounterSliderRow(
                                        title = stringResource(R.string.equalizer_virtualizer),
                                        percent = (settings.virtualizerStrength / 10f).roundToInt(),
                                    ) {
                                        MochiSlider(
                                            value = settings.virtualizerStrength.toFloat(),
                                            onValueChange = { viewModel.setStereoWidth(it.roundToInt()) },
                                            onValueChangeFinished = { viewModel.commitPendingChanges() },
                                            valueRange = 0f..1000f,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    // L/R Balance
                                    val balancePct = (abs(settings.equalizerBalance) * 100f).roundToInt()
                                    val balanceLabel = when {
                                        balancePct < 2 -> stringResource(R.string.equalizer_balance_center)
                                        settings.equalizerBalance < 0f -> stringResource(R.string.equalizer_balance_left, balancePct)
                                        else -> stringResource(R.string.equalizer_balance_right, balancePct)
                                    }
                                    EqControlSliderRow(
                                        title = stringResource(R.string.equalizer_balance),
                                        valueLabel = balanceLabel,
                                        highlighted = balancePct >= 2,
                                    ) {
                                        MochiSlider(
                                            value = settings.equalizerBalance,
                                            onValueChange = { viewModel.setBalance(it) },
                                            onValueChangeFinished = { viewModel.commitPendingChanges() },
                                            valueRange = -1f..1f,
                                            origin = 0f,
                                            detents = listOf(0f),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // 5. Mono Audio Card (always accessible inside Equalizer)
                    Surface(
                        onClick = {
                            haptics.confirm()
                            viewModel.toggleMono(!settings.monoEnabled)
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
                                        if (settings.monoEnabled) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .mochiBounce(settings.monoEnabled),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Audiotrack,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.audio_mono_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.audio_mono_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            MochiSwitch(
                                checked = settings.monoEnabled,
                                onCheckedChange = {
                                    haptics.confirm()
                                    viewModel.toggleMono(it)
                                }
                            )
                        }
                    }

                    // 6. Action Buttons Row (System EQ + Reset)
                    AnimatedVisibility(
                        visible = settings.equalizerEnabled,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(14.dp))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                MochiButton(
                                    onClick = {
                                        haptics.tapOpen()
                                        viewModel.openSystemEqualizer()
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
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.equalizer_system),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                MochiButton(
                                    onClick = {
                                        haptics.confirm()
                                        viewModel.resetEqualizer()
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
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.equalizer_reset),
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
            }
        }

        // Full 16-Preset Picker MochiSheet
        MochiSheet(state = presetSheetState) {
            MochiSheetScaffold(
                header = {
                    MochiSheetHeader(
                        title = stringResource(R.string.equalizer_section_presets),
                        actions = {
                            MochiBarIconButton(onClick = { presetSheetState.hide() }) {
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
                SheetColumnsRow(items = ALL_SELECTABLE_PRESETS, rowsPerColumn = 5, gutter = 0.dp, rowSpacing = 10.dp) { _, preset ->
                    PresetPickerRow(
                        preset = preset,
                        selected = activePreset == preset,
                        onClick = {
                            haptics.confirm()
                            viewModel.selectPreset(preset)
                            presetSheetState.hide()
                        }
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun EqualizerGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 6.dp)
    )
}

@Composable
private fun FrequencyResponseCard(
    tuning: EqTuning,
    mode: EqualizerMode,
    activeBandIndex: Int,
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
                .padding(top = 6.dp, bottom = 16.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) {
                        return@drawWithCache onDrawBehind {}
                    }

                    val midY = h * 0.5f
                    val logMin = ln(GRAPH_MIN_HZ)
                    val logSpan = ln(GRAPH_MAX_HZ / GRAPH_MIN_HZ)
                    fun xForHz(hz: Float): Float = ((ln(hz.coerceIn(GRAPH_MIN_HZ, GRAPH_MAX_HZ)) - logMin) / logSpan) * w
                    fun yForDb(db: Float): Float = midY - (db / GRAPH_MAX_DB).coerceIn(-1f, 1f) * (h * 0.48f)

                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                    val gridColor = onSurfaceVariant.copy(alpha = 0.16f)
                    val axisColor = onSurfaceVariant.copy(alpha = 0.36f)
                    val gridStrokeW = 1.dp.toPx()
                    val axisStrokeW = 1.2.dp.toPx()
                    val dbLines = floatArrayOf(yForDb(-12f), yForDb(-6f), yForDb(6f), yForDb(12f))
                    val hzLines = floatArrayOf(xForHz(64f), xForHz(250f), xForHz(1_000f), xForHz(4_000f), xForHz(16_000f))

                    // Sample exact analog-prototype frequency response across 96 log-spaced points
                    val samples = 96
                    val strokePath = Path()
                    val fillPath = Path()
                    for (i in 0 until samples) {
                        val frac = i.toFloat() / (samples - 1)
                        val hz = (GRAPH_MIN_HZ * (GRAPH_MAX_HZ / GRAPH_MIN_HZ).pow(frac))
                        val x = frac * w
                        val y = yForDb(tuning.responseDbAt(hz))
                        if (i == 0) {
                            strokePath.moveTo(x, y)
                            fillPath.moveTo(x, midY)
                            fillPath.lineTo(x, y)
                        } else {
                            strokePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(w, midY)
                    fillPath.close()

                    val fillBrush = Brush.verticalGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.30f),
                            primary.copy(alpha = 0.06f),
                            primary.copy(alpha = 0.22f),
                        ),
                        startY = 0f,
                        endY = h,
                    )
                    val strokeStyle = Stroke(
                        width = 2.6.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val markers = if (mode == EqualizerMode.GRAPHIC) {
                        EqLayout.BAND_FREQUENCIES_HZ
                    } else {
                        floatArrayOf(250f, 1_000f, 4_000f)
                    }
                    val markerOffsets = Array(markers.size) { idx ->
                        val hz = markers[idx]
                        Offset(xForHz(hz), yForDb(tuning.responseDbAt(hz)))
                    }
                    val haloColor = primary.copy(alpha = 0.25f)
                    val haloRadius = 9.dp.toPx()
                    val activeRadius = 4.5.dp.toPx()
                    val idleRadius = 2.6.dp.toPx()

                    onDrawBehind {
                        for (y in dbLines) {
                            drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = gridStrokeW, pathEffect = dash)
                        }
                        drawLine(axisColor, Offset(0f, midY), Offset(w, midY), strokeWidth = axisStrokeW)
                        for (x in hzLines) {
                            drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = gridStrokeW, pathEffect = dash)
                        }
                        drawPath(path = fillPath, brush = fillBrush)
                        drawPath(path = strokePath, color = primary, style = strokeStyle)
                        for (idx in markerOffsets.indices) {
                            val pt = markerOffsets[idx]
                            val highlighted = mode == EqualizerMode.GRAPHIC && idx == activeBandIndex
                            if (highlighted) {
                                drawCircle(color = haloColor, radius = haloRadius, center = pt)
                            }
                            drawCircle(
                                color = primary,
                                radius = if (highlighted) activeRadius else idleRadius,
                                center = pt,
                            )
                        }
                    }
                }
        )

        // Subtle dB scale labels on the top/bottom left
        Text(
            text = "+12",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.TopStart)
        )
        Text(
            text = "-12",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 14.dp)
        )

        // Frequency footer axis
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("32", "125", "500", "2k", "8k", "16k").forEach { tick ->
                Text(
                    text = tick,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
        }
    }
}

@Composable
private fun EqVerticalFader(
    label: String,
    gainDb: Float,
    isActive: Boolean,
    haptics: MochiHaptics,
    onActiveChanged: (Boolean) -> Unit,
    onValueChange: (Float) -> Unit,
    onCommit: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
    val zeroTickColor = onSurfaceVariant.copy(alpha = 0.42f)

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnCommit by rememberUpdatedState(onCommit)
    val latestOnReset by rememberUpdatedState(onReset)
    val latestOnActive by rememberUpdatedState(onActiveChanged)
    val latestGain by rememberUpdatedState(gainDb)

    var lastTapUpMs by remember { mutableStateOf(0L) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Text(
            text = formatCompactDb(gainDb),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (isActive || abs(gainDb) >= 0.1f) FontWeight.Bold else FontWeight.Medium,
            ),
            color = when {
                isActive -> primary
                abs(gainDb) >= 0.1f -> onSurface
                else -> onSurfaceVariant.copy(alpha = 0.65f)
            },
            maxLines = 1,
            softWrap = false,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(label) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        latestOnActive(true)

                        val startPos = down.position
                        var moved = 0f
                        val padY = 12.dp.toPx()
                        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

                        fun yToDb(y: Float): Float {
                            val frac = ((y - padY) / usableH).coerceIn(0f, 1f)
                            val raw = (1f - 2f * frac) * EqLayout.RANGE_DB
                            return if (abs(raw) < 0.45f) {
                                0f
                            } else {
                                (raw * 2f).roundToInt() / 2f
                            }
                        }

                        var prevDb = latestGain
                        val initialDb = yToDb(down.position.y)
                        if (abs(initialDb - prevDb) >= 0.25f) {
                            if (initialDb == 0f) haptics.tick()
                            prevDb = initialDb
                            latestOnChange(initialDb)
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChanged()) {
                                moved = maxOf(moved, hypot(change.position.x - startPos.x, change.position.y - startPos.y))
                                change.consume()
                                val nextDb = yToDb(change.position.y)
                                if (nextDb != prevDb) {
                                    if (nextDb == 0f || nextDb.roundToInt() != prevDb.roundToInt()) {
                                        haptics.tick()
                                    }
                                    prevDb = nextDb
                                    latestOnChange(nextDb)
                                }
                            }
                        }

                        latestOnActive(false)
                        val now = SystemClock.uptimeMillis()
                        if (moved < 10.dp.toPx()) {
                            if (now - lastTapUpMs < 280L) {
                                lastTapUpMs = 0L
                                haptics.confirm()
                                latestOnReset()
                            } else {
                                lastTapUpMs = now
                                latestOnCommit()
                            }
                        } else {
                            lastTapUpMs = 0L
                            latestOnCommit()
                        }
                    }
                }
        ) {
            val cx = size.width * 0.5f
            val padY = 12.dp.toPx()
            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
            val midY = padY + usableH * 0.5f
            val norm = (gainDb / EqLayout.RANGE_DB).coerceIn(-1f, 1f)
            val thumbY = midY - norm * (usableH * 0.5f)

            val trackW = if (isActive) 8.dp.toPx() else 6.dp.toPx()
            // Background track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(cx - trackW * 0.5f, padY),
                size = Size(trackW, usableH),
                cornerRadius = CornerRadius(trackW * 0.5f, trackW * 0.5f),
            )

            // Center 0 dB reference tick
            val tickW = 14.dp.toPx()
            drawLine(
                color = zeroTickColor,
                start = Offset(cx - tickW * 0.5f, midY),
                end = Offset(cx + tickW * 0.5f, midY),
                strokeWidth = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Active fill from 0 dB center to thumb
            val fillTop = minOf(midY, thumbY)
            val fillHeight = abs(thumbY - midY)
            if (fillHeight > 1f) {
                drawRoundRect(
                    color = primary.copy(alpha = if (isActive) 1f else 0.85f),
                    topLeft = Offset(cx - trackW * 0.5f, fillTop),
                    size = Size(trackW, fillHeight),
                    cornerRadius = CornerRadius(trackW * 0.5f, trackW * 0.5f),
                )
            }

            // Pill thumb
            val thumbW = if (isActive) 22.dp.toPx() else 18.dp.toPx()
            val thumbH = if (isActive) 11.dp.toPx() else 9.dp.toPx()
            if (isActive) {
                drawCircle(
                    color = primary.copy(alpha = 0.22f),
                    radius = 15.dp.toPx(),
                    center = Offset(cx, thumbY),
                )
            }
            drawRoundRect(
                color = if (isActive || abs(gainDb) >= 0.1f) primary else onSurface.copy(alpha = 0.82f),
                topLeft = Offset(cx - thumbW * 0.5f, thumbY - thumbH * 0.5f),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH * 0.5f, thumbH * 0.5f),
            )
            // Tiny center highlight line inside thumb
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = Offset(cx - thumbW * 0.24f, thumbY),
                end = Offset(cx + thumbW * 0.24f, thumbY),
                strokeWidth = 1.6.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (isActive) primary else onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun DynamicTonePad(
    toneX: Int,
    toneY: Int,
    haptics: MochiHaptics,
    onToneChange: (Int, Int) -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)

    val latestOnChange by rememberUpdatedState(onToneChange)
    val latestOnCommit by rememberUpdatedState(onCommit)
    val latestX by rememberUpdatedState(toneX)
    val latestY by rememberUpdatedState(toneY)

    var isPressed by remember { mutableStateOf(false) }
    var lastTapUpMs by remember { mutableStateOf(0L) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(bgColor)
            .border(
                width = 1.dp,
                color = if (isPressed) primary.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                shape = RoundedCornerShape(22.dp),
            )
            .padding(10.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 18.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        isPressed = true

                        val startPos = down.position
                        var moved = 0f

                        fun posToCoords(pos: Offset): Pair<Int, Int> {
                            val fx = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val fy = (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val x = ((fx * 2f - 1f) * EqLayout.TONE_STEPS).roundToInt()
                                .coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
                            val y = ((1f - fy * 2f) * EqLayout.TONE_STEPS).roundToInt()
                                .coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
                            return x to y
                        }

                        var prevX = latestX
                        var prevY = latestY
                        val (ix, iy) = posToCoords(down.position)
                        if (ix != prevX || iy != prevY) {
                            haptics.tick()
                            prevX = ix
                            prevY = iy
                            latestOnChange(ix, iy)
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            if (change.positionChanged()) {
                                moved = maxOf(moved, hypot(change.position.x - startPos.x, change.position.y - startPos.y))
                                change.consume()
                                val (nx, ny) = posToCoords(change.position)
                                if (nx != prevX || ny != prevY) {
                                    haptics.tick()
                                    prevX = nx
                                    prevY = ny
                                    latestOnChange(nx, ny)
                                }
                            }
                        }

                        isPressed = false
                        val now = SystemClock.uptimeMillis()
                        if (moved < 10.dp.toPx()) {
                            if (now - lastTapUpMs < 280L) {
                                lastTapUpMs = 0L
                                haptics.confirm()
                                latestOnChange(0, 0)
                                latestOnCommit()
                            } else {
                                lastTapUpMs = now
                                latestOnCommit()
                            }
                        } else {
                            lastTapUpMs = 0L
                            latestOnCommit()
                        }
                    }
                }
        ) {
            val w = size.width
            val h = size.height
            val steps = EqLayout.TONE_STEPS

            // Crosshair axes
            drawLine(
                color = onSurfaceVariant.copy(alpha = 0.25f),
                start = Offset(0f, h * 0.5f),
                end = Offset(w, h * 0.5f),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = onSurfaceVariant.copy(alpha = 0.25f),
                start = Offset(w * 0.5f, 0f),
                end = Offset(w * 0.5f, h),
                strokeWidth = 1.dp.toPx(),
            )

            // 11x11 dot grid
            val dotRadius = 1.8.dp.toPx()
            for (gx in -steps..steps) {
                val px = (gx + steps).toFloat() / (steps * 2) * w
                for (gy in -steps..steps) {
                    val py = (steps - gy).toFloat() / (steps * 2) * h
                    val isCenter = gx == 0 && gy == 0
                    drawCircle(
                        color = onSurfaceVariant.copy(alpha = if (isCenter) 0.55f else 0.22f),
                        radius = if (isCenter) 3.dp.toPx() else dotRadius,
                        center = Offset(px, py),
                    )
                }
            }

            // Active thumb position
            val activeX = (toneX + steps).toFloat() / (steps * 2) * w
            val activeY = (steps - toneY).toFloat() / (steps * 2) * h
            val center = Offset(activeX, activeY)

            // Line from center (0,0) to thumb
            drawLine(
                color = primary.copy(alpha = 0.45f),
                start = Offset(w * 0.5f, h * 0.5f),
                end = center,
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )

            // Halo + thumb
            drawCircle(
                color = primary.copy(alpha = if (isPressed) 0.28f else 0.16f),
                radius = if (isPressed) 26.dp.toPx() else 20.dp.toPx(),
                center = center,
            )
            drawCircle(
                color = primary,
                radius = if (isPressed) 11.dp.toPx() else 9.dp.toPx(),
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.9f),
                radius = 3.5.dp.toPx(),
                center = center,
            )
        }

        // Edge labels
        Text(
            text = stringResource(R.string.equalizer_tone_present),
            style = MaterialTheme.typography.labelSmall,
            color = onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.align(Alignment.TopCenter)
        )
        Text(
            text = stringResource(R.string.equalizer_tone_scooped),
            style = MaterialTheme.typography.labelSmall,
            color = onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.align(Alignment.BottomCenter)
        )
        Text(
            text = stringResource(R.string.equalizer_tone_warm),
            style = MaterialTheme.typography.labelSmall,
            color = onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.align(Alignment.CenterStart)
        )
        Text(
            text = stringResource(R.string.equalizer_tone_bright),
            style = MaterialTheme.typography.labelSmall,
            color = onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun EqControlSliderRow(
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
                color = if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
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
private fun EqCounterSliderRow(
    title: String,
    percent: Int,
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
            MochiCounterText(
                value = percent.toLong(),
                format = { "$it%" },
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (percent > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        slider()
    }
}

@Composable
private fun PresetPickerRow(
    preset: EqualizerPreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val previewTuning = remember(preset) {
        EqTuning.build(
            enabled = true,
            mode = EqualizerMode.GRAPHIC,
            bandsDb = preset.bands,
            toneX = 0,
            toneY = 0,
            toneFocused = false,
            preampDb = 0f,
            autoLimiter = false,
            bassBoostStrength = 0,
            virtualizerStrength = 0,
            balance = 0f,
        )
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.97f)
            .clip(RoundedCornerShape(22.dp))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                shape = RoundedCornerShape(22.dp)
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            PresetCurveThumbnail(
                tuning = previewTuning,
                selected = selected,
                modifier = Modifier
                    .width(74.dp)
                    .height(40.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(presetLabelRes(preset)),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(presetDescRes(preset)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PresetCurveThumbnail(
    tuning: EqTuning,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val strokeColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)

    Spacer(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f
                val axisColor = strokeColor.copy(alpha = 0.25f)
                val axisWidth = 1.dp.toPx()
                val path = Path()
                val points = 32
                for (i in 0 until points) {
                    val frac = i.toFloat() / (points - 1)
                    val hz = GRAPH_MIN_HZ * (GRAPH_MAX_HZ / GRAPH_MIN_HZ).pow(frac)
                    val db = tuning.responseDbAt(hz)
                    val x = frac * w
                    val y = midY - (db / 10f).coerceIn(-1f, 1f) * (h * 0.44f)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    drawLine(
                        color = axisColor,
                        start = Offset(0f, midY),
                        end = Offset(w, midY),
                        strokeWidth = axisWidth,
                    )
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = stroke,
                    )
                }
            }
    )
}

private fun formatCompactDb(db: Float): String {
    val rounded = (db * 2f).roundToInt() / 2f
    if (abs(rounded) < 0.05f) return "0"
    val isWhole = abs(rounded - rounded.roundToInt()) < 0.05f
    return if (isWhole) {
        String.format(Locale.US, "%+d", rounded.roundToInt())
    } else {
        String.format(Locale.US, "%+.1f", rounded)
    }
}

private fun formatSignedDb(db: Float): String {
    val rounded = (db * 2f).roundToInt() / 2f
    if (abs(rounded) < 0.05f) return "0.0 dB"
    return String.format(Locale.US, "%+.1f dB", rounded)
}

@StringRes
private fun presetLabelRes(preset: EqualizerPreset): Int = when (preset) {
    EqualizerPreset.FLAT -> R.string.equalizer_preset_flat
    EqualizerPreset.BASS_BOOST -> R.string.equalizer_preset_bass_boost
    EqualizerPreset.VOCAL -> R.string.equalizer_preset_vocal
    EqualizerPreset.ACOUSTIC -> R.string.equalizer_preset_acoustic
    EqualizerPreset.ELECTRONIC -> R.string.equalizer_preset_electronic
    EqualizerPreset.ROCK -> R.string.equalizer_preset_rock
    EqualizerPreset.POP -> R.string.equalizer_preset_pop
    EqualizerPreset.HIP_HOP -> R.string.equalizer_preset_hip_hop
    EqualizerPreset.JAZZ -> R.string.equalizer_preset_jazz
    EqualizerPreset.CLASSICAL -> R.string.equalizer_preset_classical
    EqualizerPreset.RNB -> R.string.equalizer_preset_rnb
    EqualizerPreset.METAL -> R.string.equalizer_preset_metal
    EqualizerPreset.PODCAST -> R.string.equalizer_preset_podcast
    EqualizerPreset.LATE_NIGHT -> R.string.equalizer_preset_late_night
    EqualizerPreset.SMALL_SPEAKERS -> R.string.equalizer_preset_small_speakers
    EqualizerPreset.LOUDNESS -> R.string.equalizer_preset_loudness
    EqualizerPreset.CUSTOM -> R.string.equalizer_preset_custom
}

@StringRes
private fun presetDescRes(preset: EqualizerPreset): Int = when (preset) {
    EqualizerPreset.FLAT -> R.string.equalizer_preset_flat_desc
    EqualizerPreset.BASS_BOOST -> R.string.equalizer_preset_bass_boost_desc
    EqualizerPreset.VOCAL -> R.string.equalizer_preset_vocal_desc
    EqualizerPreset.ACOUSTIC -> R.string.equalizer_preset_acoustic_desc
    EqualizerPreset.ELECTRONIC -> R.string.equalizer_preset_electronic_desc
    EqualizerPreset.ROCK -> R.string.equalizer_preset_rock_desc
    EqualizerPreset.POP -> R.string.equalizer_preset_pop_desc
    EqualizerPreset.HIP_HOP -> R.string.equalizer_preset_hip_hop_desc
    EqualizerPreset.JAZZ -> R.string.equalizer_preset_jazz_desc
    EqualizerPreset.CLASSICAL -> R.string.equalizer_preset_classical_desc
    EqualizerPreset.RNB -> R.string.equalizer_preset_rnb_desc
    EqualizerPreset.METAL -> R.string.equalizer_preset_metal_desc
    EqualizerPreset.PODCAST -> R.string.equalizer_preset_podcast_desc
    EqualizerPreset.LATE_NIGHT -> R.string.equalizer_preset_late_night_desc
    EqualizerPreset.SMALL_SPEAKERS -> R.string.equalizer_preset_small_speakers_desc
    EqualizerPreset.LOUDNESS -> R.string.equalizer_preset_loudness_desc
    EqualizerPreset.CUSTOM -> R.string.equalizer_preset_flat_desc
}
