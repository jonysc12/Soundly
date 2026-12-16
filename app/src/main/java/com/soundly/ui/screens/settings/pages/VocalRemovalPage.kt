package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.player.vocal.VocalDeviceAdvice
import com.soundly.player.vocal.VocalModelId
import com.soundly.player.vocal.VocalModels
import com.soundly.player.vocal.VocalQualityMode
import com.soundly.player.vocal.VocalThermalState
import com.soundly.ui.screens.settings.SettingsLayout
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.utils.rememberMochiHaptics
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VocalRemovalPage(
    onBack: () -> Unit,
    viewModel: AudioViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptics = rememberMochiHaptics()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val modelStates by viewModel.vocalModelStates.collectAsStateWithLifecycle()
    val telemetry by viewModel.vocalTelemetry.collectAsStateWithLifecycle()
    val cacheStats by viewModel.vocalDiskCacheStats.collectAsStateWithLifecycle()
    var pendingDeleteModel by remember { mutableStateOf<VocalModelId?>(null) }

    LaunchedEffect(Unit) {
        VocalModels.refreshStates()
        viewModel.refreshVocalDiskCacheStats()
    }

    val deviceCapability = remember(context) { VocalDeviceAdvice.evaluate(context) }
    val isDeviceCapable = deviceCapability.isCapable
    val deviceAdvice = remember(context) { VocalDeviceAdvice.warning(context) }
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
    val installedModels = remember(modelStates) {
        VocalModelId.entries.filter { modelStates[it] == VocalModels.State.Ready }
    }
    val activeDownload = remember(modelStates) {
        modelStates.values.filterIsInstance<VocalModels.State.Downloading>().firstOrNull()
    }
    val effectiveModel = remember(settings.vocalRemovalModel, installedModels) {
        if (settings.vocalRemovalModel in installedModels) settings.vocalRemovalModel
        else installedModels.firstOrNull()
    }
    val isReadyAndEnabled = settings.vocalRemovalEnabled && effectiveModel != null
    val installedBytes = remember(modelStates) { VocalModels.installedTotalBytes(modelStates) }

    val activeModelLabel = effectiveModel?.let { modelTitle(it) }
    val heroStatus = when {
        activeDownload != null -> stringResource(
            R.string.audio_vocal_removal_active_downloading,
            (activeDownload.fraction * 100f).roundToInt().coerceIn(0, 100),
        )
        isReadyAndEnabled && telemetry.engineActive && telemetry.fromDiskCache ->
            stringResource(R.string.vocal_studio_status_cached, activeModelLabel.orEmpty())
        isReadyAndEnabled && telemetry.engineActive && telemetry.speedFactor > 0.1f ->
            stringResource(
                R.string.vocal_studio_status_live_speed,
                activeModelLabel.orEmpty(),
                String.format(Locale.ROOT, "%.1f", telemetry.speedFactor),
            )
        isReadyAndEnabled ->
            stringResource(R.string.vocal_studio_status_ready_pill, activeModelLabel.orEmpty())
        settings.vocalRemovalEnabled ->
            stringResource(R.string.vocal_studio_status_need_model)
        else ->
            stringResource(R.string.vocal_studio_status_off)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsLayout(
            title = stringResource(R.string.vocal_studio_screen_title),
            onBack = onBack,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 40.dp),
            ) {
                // ── 1. HERO HEADER (AutoMixPage / EqualizerPage visual twin) ─────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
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
                                    ),
                                ),
                            )
                            .mochiBounce(isReadyAndEnabled),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            modifier = Modifier.size(38.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = stringResource(R.string.vocal_studio_screen_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = heroStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (isReadyAndEnabled || activeDownload != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (isReadyAndEnabled || activeDownload != null) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                    )

                    AnimatedVisibility(
                        visible = isReadyAndEnabled,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        FlowRow(
                            modifier = Modifier.padding(top = 12.dp, start = 20.dp, end = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HeroStatusPill(
                                icon = Icons.Rounded.GppGood,
                                label = stringResource(R.string.vocal_studio_pill_anti_whine),
                                highlighted = true,
                            )
                            HeroStatusPill(
                                icon = Icons.Rounded.Bolt,
                                label = stringResource(R.string.vocal_studio_pill_fp16),
                                highlighted = false,
                            )
                            if (telemetry.engineActive && telemetry.fromDiskCache) {
                                HeroStatusPill(
                                    icon = Icons.Rounded.Speed,
                                    label = stringResource(R.string.vocal_studio_pill_cache_hit),
                                    highlighted = true,
                                )
                            } else {
                                val thermalLabel = when (telemetry.thermalState) {
                                    VocalThermalState.COOL -> stringResource(R.string.vocal_studio_pill_thermal_cool)
                                    VocalThermalState.WARM -> stringResource(R.string.vocal_studio_pill_thermal_warm)
                                    VocalThermalState.THROTTLED -> stringResource(R.string.vocal_studio_pill_thermal_throttled)
                                }
                                HeroStatusPill(
                                    icon = Icons.Rounded.Speed,
                                    label = thermalLabel,
                                    highlighted = false,
                                )
                            }
                        }
                    }
                }

                // ── 2. MASTER SWITCH CARD ────────────────────────────────────────
                Surface(
                    onClick = {
                        if (isDeviceCapable) {
                            haptics.confirm()
                            viewModel.toggleVocalRemoval(!settings.vocalRemovalEnabled)
                        }
                    },
                    enabled = isDeviceCapable,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .let { if (isDeviceCapable) it.mochiPressDeform(scale = 0.98f) else it },
                    shape = RoundedCornerShape(28.dp),
                    color = if (isDeviceCapable) cardColor else cardColor.copy(alpha = 0.45f),
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isDeviceCapable && settings.vocalRemovalEnabled) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                )
                                .mochiBounce(isDeviceCapable && settings.vocalRemovalEnabled),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = if (isDeviceCapable) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.vocal_studio_enable_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isDeviceCapable) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            )
                            Text(
                                text = if (isDeviceCapable) {
                                    stringResource(R.string.vocal_studio_enable_desc)
                                } else {
                                    stringResource(R.string.audio_vocal_removal_device_unsupported)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        MochiSwitch(
                            checked = isDeviceCapable && settings.vocalRemovalEnabled,
                            enabled = isDeviceCapable,
                            onCheckedChange = {
                                if (isDeviceCapable) {
                                    haptics.confirm()
                                    viewModel.toggleVocalRemoval(it)
                                }
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // ── 3. AI MODELS DOWNLOAD CATALOG ────────────────────────────────
                VocalSectionHeader(
                    title = stringResource(R.string.vocal_studio_section_models),
                    subtitle = stringResource(R.string.vocal_studio_models_subtitle),
                )

                VocalModelId.entries.forEach { model ->
                    val state = modelStates[model] ?: VocalModels.State.Missing
                    val isActive = state == VocalModels.State.Ready && effectiveModel == model
                    VocalStudioModelCard(
                        model = model,
                        state = state,
                        isActive = isActive,
                        cardColor = cardColor,
                        onSelect = {
                            haptics.confirm()
                            viewModel.selectVocalModel(model)
                            if (!settings.vocalRemovalEnabled) {
                                viewModel.toggleVocalRemoval(true)
                            }
                        },
                        onDownload = {
                            haptics.confirm()
                            viewModel.downloadVocalModel(model)
                        },
                        onCancel = {
                            haptics.confirm()
                            viewModel.cancelVocalModelDownload(model)
                        },
                        onRequestDelete = {
                            haptics.confirm()
                            pendingDeleteModel = model
                        },
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                // ── 4. QUALITY, ANTI-WHINE & THERMAL TUNING ──────────────────────
                VocalSectionHeader(
                    title = stringResource(R.string.vocal_studio_section_quality),
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = cardColor,
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        // Always-on anti-whine protection strip
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GppGood,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.vocal_studio_anti_whine_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(R.string.vocal_studio_anti_whine_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Deep Clean (UVR5 dual-pass phase inversion)
                        VocalOptionSwitchRow(
                            icon = Icons.Rounded.AutoAwesome,
                            title = stringResource(R.string.vocal_studio_deep_clean_title),
                            description = stringResource(R.string.vocal_studio_deep_clean_desc),
                            checked = settings.vocalDeepCleanEnabled,
                            onCheckedChange = {
                                haptics.confirm()
                                viewModel.toggleVocalDeepClean(it)
                            },
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                        // Sub-bass (<70 Hz) & Studio Air (>17.6 kHz) preservation
                        VocalOptionSwitchRow(
                            icon = Icons.Rounded.Tune,
                            title = stringResource(R.string.vocal_studio_bass_air_title),
                            description = stringResource(R.string.vocal_studio_bass_air_desc),
                            checked = settings.vocalPreserveBassAir,
                            onCheckedChange = {
                                haptics.confirm()
                                viewModel.toggleVocalPreserveBassAir(it)
                            },
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                        // Thermal / overlap profile segmented control
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.audio_vocal_quality_header),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val selectedIdx = when (settings.vocalRemovalQuality) {
                                VocalQualityMode.BALANCED -> 0
                                VocalQualityMode.STUDIO -> 1
                            }
                            MochiSegmentedControl(
                                items = persistentListOf(
                                    stringResource(R.string.audio_vocal_quality_balanced),
                                    stringResource(R.string.audio_vocal_quality_studio),
                                ),
                                selectedIndex = selectedIdx,
                                onSelect = { idx ->
                                    haptics.confirm()
                                    viewModel.setVocalQualityMode(
                                        if (idx == 0) VocalQualityMode.BALANCED else VocalQualityMode.STUDIO,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = stringResource(
                                    if (settings.vocalRemovalQuality == VocalQualityMode.BALANCED) {
                                        R.string.vocal_studio_quality_balanced_desc
                                    } else {
                                        R.string.vocal_studio_quality_studio_desc
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = deviceAdvice,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // ── 5. STORAGE & SEPARATED TRACK CACHE ───────────────────────────
                VocalSectionHeader(
                    title = stringResource(R.string.vocal_studio_section_storage),
                )

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = cardColor,
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.vocal_studio_storage_models_label),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = formatMegabytes(installedBytes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.vocal_studio_storage_cache_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = if (cacheStats.bytes > 0L) {
                                        stringResource(
                                            R.string.vocal_studio_storage_cache_value,
                                            formatMegabytes(cacheStats.bytes),
                                            cacheStats.trackCount,
                                        )
                                    } else {
                                        stringResource(R.string.vocal_studio_storage_cache_empty)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (cacheStats.bytes > 0L) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                Text(
                                    text = stringResource(R.string.vocal_studio_storage_cache_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }

                            val hasCache = cacheStats.bytes > 0L
                            Surface(
                                onClick = {
                                    if (hasCache) {
                                        haptics.confirm()
                                        viewModel.clearVocalStemCache()
                                    }
                                },
                                enabled = hasCache,
                                shape = CircleShape,
                                color = if (hasCache) {
                                    MaterialTheme.colorScheme.surfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.mochiPressDeform(scale = 0.96f),
                            ) {
                                Text(
                                    text = stringResource(R.string.vocal_studio_storage_clear_cache),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasCache) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Confirm deletion dialog
    val deleteTarget = pendingDeleteModel
    if (deleteTarget != null) {
        MochiDialog(
            visible = true,
            onDismissRequest = { pendingDeleteModel = null },
            title = stringResource(R.string.audio_vocal_model_delete_title, modelTitle(deleteTarget)),
            message = stringResource(R.string.audio_vocal_model_delete_body, deleteTarget.sizeMb),
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.audio_vocal_model_delete_confirm),
                    role = MochiDialogActionRole.Destructive,
                    onClick = {
                        pendingDeleteModel = null
                        viewModel.deleteVocalModel(deleteTarget)
                    },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.audio_vocal_removal_not_yet),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { pendingDeleteModel = null },
                ),
            ),
        )
    }
}

@Composable
private fun VocalSectionHeader(
    title: String,
    subtitle: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun HeroStatusPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
) {
    Surface(
        shape = CircleShape,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f)
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VocalStudioModelCard(
    model: VocalModelId,
    state: VocalModels.State,
    isActive: Boolean,
    cardColor: Color,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val title = modelTitle(model)
    val badge = when (model) {
        VocalModelId.BALANCED -> stringResource(R.string.audio_vocal_model_balanced_badge)
        VocalModelId.STUDIO_HQ -> stringResource(R.string.audio_vocal_model_studio_badge)
    }
    val desc = when (model) {
        VocalModelId.BALANCED -> stringResource(R.string.audio_vocal_model_balanced_desc)
        VocalModelId.STUDIO_HQ -> stringResource(R.string.audio_vocal_model_studio_desc)
    }
    val genres = when (model) {
        VocalModelId.BALANCED -> stringResource(R.string.vocal_studio_model_balanced_genres)
        VocalModelId.STUDIO_HQ -> stringResource(R.string.vocal_studio_model_studio_genres)
    }
    val icon = when (model) {
        VocalModelId.BALANCED -> Icons.Rounded.Bolt
        VocalModelId.STUDIO_HQ -> Icons.Rounded.AutoAwesome
    }
    val separationScore = when (model) {
        VocalModelId.BALANCED -> 0.84f
        VocalModelId.STUDIO_HQ -> 0.98f
    }
    val speedScore = when (model) {
        VocalModelId.BALANCED -> 0.97f
        VocalModelId.STUDIO_HQ -> 0.78f
    }
    val coolnessScore = when (model) {
        VocalModelId.BALANCED -> 0.95f
        VocalModelId.STUDIO_HQ -> 0.82f
    }

    val containerBg by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f)
        } else {
            cardColor
        },
        label = "vocalModelBg",
    )
    val border = if (isActive) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f))
    }

    Surface(
        onClick = {
            when (state) {
                VocalModels.State.Ready -> onSelect()
                VocalModels.State.Missing, is VocalModels.State.Failed -> onDownload()
                is VocalModels.State.Downloading -> Unit
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.985f),
        shape = RoundedCornerShape(28.dp),
        color = containerBg,
        border = border,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header row: icon + title + badge + size
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                            else MaterialTheme.colorScheme.surfaceVariant,
                        )
                        .mochiBounce(isActive),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = if (isActive) 0.20f else 0.12f),
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Text(
                        text = genres,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                Text(
                    text = "${model.sizeMb} MB",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Compact 3-bar visual profile (Separation / Speed / Coolness)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricBar(
                    label = stringResource(R.string.vocal_studio_metric_separation),
                    fraction = separationScore,
                    modifier = Modifier.weight(1f),
                )
                MetricBar(
                    label = stringResource(R.string.vocal_studio_metric_speed),
                    fraction = speedScore,
                    modifier = Modifier.weight(1f),
                )
                MetricBar(
                    label = stringResource(R.string.vocal_studio_metric_coolness),
                    fraction = coolnessScore,
                    modifier = Modifier.weight(1f),
                )
            }

            // State-driven action footer
            when (state) {
                VocalModels.State.Missing -> {
                    Surface(
                        onClick = onDownload,
                        modifier = Modifier
                            .fillMaxWidth()
                            .mochiPressDeform(scale = 0.97f),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 11.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.audio_vocal_model_download, model.sizeMb),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }

                is VocalModels.State.Downloading -> {
                    val doneMb = ((state.downloadedBytes + 500_000L) / 1_000_000L)
                        .toInt()
                        .coerceAtMost(model.sizeMb)
                    val pct = (state.fraction * 100f).roundToInt().coerceIn(0, 100)
                    val animFraction by animateFloatAsState(
                        targetValue = state.fraction.coerceIn(0f, 1f),
                        animationSpec = spring(stiffness = Spring.StiffnessLow),
                        label = "dlProg",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.audio_vocal_model_downloading, doneMb, model.sizeMb, pct),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                onClick = onCancel,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.audio_vocal_model_cancel),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { animFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                        )
                    }
                }

                VocalModels.State.Ready -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.audio_vocal_model_ready, model.sizeMb),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        if (isActive) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                            ) {
                                Text(
                                    text = stringResource(R.string.audio_vocal_model_in_use),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        } else {
                            Surface(
                                onClick = onSelect,
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.mochiPressDeform(scale = 0.95f),
                            ) {
                                Text(
                                    text = stringResource(R.string.audio_vocal_model_use),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                )
                            }
                        }

                        Surface(
                            onClick = onRequestDelete,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier.mochiPressDeform(scale = 0.94f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.audio_vocal_model_delete_confirm),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier
                                    .padding(7.dp)
                                    .size(18.dp),
                            )
                        }
                    }
                }

                is VocalModels.State.Failed -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.audio_vocal_model_failed),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            onClick = onDownload,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = stringResource(R.string.audio_vocal_model_retry),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBar(
    label: String,
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun VocalOptionSwitchRow(
    icon: ImageVector,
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
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun modelTitle(model: VocalModelId): String = when (model) {
    VocalModelId.BALANCED -> stringResource(R.string.audio_vocal_model_balanced_title)
    VocalModelId.STUDIO_HQ -> stringResource(R.string.audio_vocal_model_studio_title)
}

private fun formatMegabytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / 1_000_000.0
    return if (mb < 10.0) {
        String.format(Locale.ROOT, "%.1f MB", mb)
    } else {
        "${mb.roundToInt()} MB"
    }
}
