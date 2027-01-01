package com.soundly.ui.screens.settings.pages

import ui.feice.mochi.theme.LocalContentColor as MochiContentColor
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListButton
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.basic.MochiProgressRing
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiButton
import com.soundly.ui.componentes.SoundlyMochiSheet
import com.soundly.ui.componentes.SheetGutter
import com.soundly.ui.componentes.SheetDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.Info
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.player.vocal.VocalEngineTelemetry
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
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.utils.rememberMochiHaptics
import java.util.Locale
import kotlin.math.roundToInt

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

    var showComparison by remember { mutableStateOf(false) }

    SettingsLayout(
        title = stringResource(R.string.vocal_studio_screen_title),
        onBack = onBack,
    ) {
        SettingsPageColumn {
            VocalStatusCard(
                status = heroStatus,
                downloadFraction = activeDownload?.fraction,
                active = isReadyAndEnabled,
                telemetry = telemetry.takeIf { isReadyAndEnabled && it.engineActive },
                enabled = isDeviceCapable && settings.vocalRemovalEnabled,
                supported = isDeviceCapable,
                onEnabledChange = {
                    haptics.confirm()
                    viewModel.toggleVocalRemoval(it)
                },
            )

            SettingsGroup(title = stringResource(R.string.vocal_studio_section_models)) {
                VocalModelId.entries.forEach { model ->
                    val state = modelStates[model] ?: VocalModels.State.Missing
                    VocalModelRow(
                        model = model,
                        state = state,
                        isActive = state == VocalModels.State.Ready && effectiveModel == model,
                        onSelect = {
                            haptics.confirm()
                            viewModel.selectVocalModel(model)
                            if (isDeviceCapable && !settings.vocalRemovalEnabled) viewModel.toggleVocalRemoval(true)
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
                SettingsLinkRow(
                    title = stringResource(R.string.vocal_studio_compare_models),
                    icon = Icons.Rounded.Info,
                    onClick = { showComparison = true },
                )
            }

            SettingsGroup(
                title = stringResource(R.string.vocal_studio_section_quality),
                footer = deviceAdvice,
            ) {
                MochiListPickerRow(
                    title = stringResource(R.string.vocal_studio_performance),
                    options = persistentListOf(
                        stringResource(R.string.audio_vocal_quality_balanced),
                        stringResource(R.string.audio_vocal_quality_studio),
                    ),
                    selectedIndex = if (settings.vocalRemovalQuality == VocalQualityMode.STUDIO) 1 else 0,
                    onSelect = { index ->
                        haptics.confirm()
                        viewModel.setVocalQualityMode(
                            if (index == 0) VocalQualityMode.BALANCED else VocalQualityMode.STUDIO,
                        )
                    },
                    leading = { SettingsRowIcon(Icons.Rounded.Speed) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.vocal_studio_deep_clean_short),
                    subtitle = stringResource(R.string.vocal_studio_deep_clean_short_desc),
                    icon = Icons.Rounded.AutoAwesome,
                    checked = settings.vocalDeepCleanEnabled,
                    onCheckedChange = {
                        haptics.confirm()
                        viewModel.toggleVocalDeepClean(it)
                    },
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.vocal_studio_bass_air_short),
                    subtitle = stringResource(R.string.vocal_studio_bass_air_short_desc),
                    icon = Icons.Rounded.Tune,
                    checked = settings.vocalPreserveBassAir,
                    onCheckedChange = {
                        haptics.confirm()
                        viewModel.toggleVocalPreserveBassAir(it)
                    },
                )
            }

            SettingsGroup(
                title = stringResource(R.string.vocal_studio_section_storage),
                footer = stringResource(R.string.vocal_studio_storage_cache_desc),
            ) {
                MochiListRow(
                    title = stringResource(R.string.vocal_studio_storage_models_label),
                    value = formatMegabytes(installedBytes),
                )
                val hasCache = cacheStats.bytes > 0L
                MochiListRow(
                    title = stringResource(R.string.vocal_studio_storage_cache_label),
                    value = if (hasCache) {
                        stringResource(
                            R.string.vocal_studio_storage_cache_value,
                            formatMegabytes(cacheStats.bytes),
                            cacheStats.trackCount,
                        )
                    } else {
                        stringResource(R.string.vocal_studio_storage_cache_empty)
                    },
                )
                if (hasCache) {
                    MochiListButton(
                        text = stringResource(R.string.vocal_studio_storage_clear_cache),
                        onClick = {
                            haptics.confirm()
                            viewModel.clearVocalStemCache()
                        },
                    )
                }
            }
        }
    }

    if (showComparison) {
        VocalModelComparisonSheet(onDismiss = { showComparison = false })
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

/** Interruptor principal con un anillo que muestra la descarga en curso o el motor listo. */
@Composable
private fun VocalStatusCard(
    status: String,
    downloadFraction: Float?,
    active: Boolean,
    telemetry: VocalEngineTelemetry?,
    enabled: Boolean,
    supported: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val thermalLabel = when (telemetry?.thermalState) {
        VocalThermalState.WARM -> stringResource(R.string.vocal_studio_pill_thermal_warm)
        VocalThermalState.THROTTLED -> stringResource(R.string.vocal_studio_pill_thermal_throttled)
        VocalThermalState.COOL, null -> null
    }
    SettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = enabled,
                    enabled = supported,
                    role = Role.Switch,
                    onValueChange = onEnabledChange,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MochiProgressRing(
                progress = downloadFraction?.coerceIn(0f, 1f) ?: if (active) 1f else 0f,
                size = 60.dp,
                strokeWidth = 5.dp,
                color = colors.primary,
                trackColor = colors.surfaceContainerHighest,
            ) {
                Icon(
                    imageVector = Icons.Rounded.RecordVoiceOver,
                    contentDescription = null,
                    tint = if (active || downloadFraction != null) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.audio_vocal_removal_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                )
                Text(
                    text = if (supported) {
                        listOfNotNull(status, thermalLabel).joinToString(" · ")
                    } else {
                        stringResource(R.string.audio_vocal_removal_device_unsupported)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            MochiSwitch(checked = enabled, enabled = supported, onCheckedChange = onEnabledChange)
        }
        Text(
            text = stringResource(R.string.vocal_studio_enable_desc),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun VocalModelRow(
    model: VocalModelId,
    state: VocalModels.State,
    isActive: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val subtitle = when (state) {
        is VocalModels.State.Downloading -> stringResource(
            R.string.audio_vocal_model_downloading,
            ((state.downloadedBytes + 500_000L) / 1_000_000L).toInt().coerceAtMost(model.sizeMb),
            model.sizeMb,
            (state.fraction * 100f).roundToInt().coerceIn(0, 100),
        )
        is VocalModels.State.Failed -> stringResource(R.string.audio_vocal_model_failed)
        VocalModels.State.Ready ->
            if (isActive) stringResource(R.string.audio_vocal_model_in_use)
            else stringResource(R.string.audio_vocal_model_ready, model.sizeMb)
        VocalModels.State.Missing -> "${model.badge()} · ${model.sizeMb} MB"
    }
    MochiListRow(
        title = modelTitle(model),
        subtitle = subtitle,
        leading = { SettingsRowIcon(model.icon) },
        leadingStyle = MochiListLeadingStyle.Symbol,
        onClick = {
            when (state) {
                VocalModels.State.Ready -> onSelect()
                VocalModels.State.Missing, is VocalModels.State.Failed -> onDownload()
                is VocalModels.State.Downloading -> Unit
            }
        },
        trailing = {
            when (state) {
                VocalModels.State.Ready -> Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRequestDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.audio_vocal_model_delete_confirm),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    MochiSelectionCheck(selected = isActive)
                }
                is VocalModels.State.Downloading -> IconButton(onClick = onCancel) {
                    MochiProgressRing(
                        progress = state.fraction.coerceIn(0f, 1f),
                        size = 32.dp,
                        strokeWidth = 3.dp,
                        color = colors.primary,
                        trackColor = colors.surfaceContainerHighest,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.audio_vocal_model_cancel),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                VocalModels.State.Missing, is VocalModels.State.Failed -> MochiButton(
                    onClick = onDownload,
                    style = MochiButtonStyle.Tonal,
                    minHeight = 36.dp,
                ) {
                    Text(
                        text = stringResource(
                            if (state is VocalModels.State.Failed) R.string.audio_vocal_model_retry
                            else R.string.quick_action_download
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MochiContentColor.current,
                    )
                }
            }
        },
    )
}

/** Compara los modelos lado a lado, deslizando en horizontal. */
@Composable
private fun VocalModelComparisonSheet(onDismiss: () -> Unit) {
    SoundlyMochiSheet(
        title = stringResource(R.string.vocal_studio_compare_models),
        onDismissRequest = onDismiss,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = SheetGutter)
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VocalModelId.entries.forEach { model ->
                VocalModelComparisonCard(
                    model = model,
                    modifier = Modifier
                        .width(272.dp)
                        .fillMaxHeight(),
                )
            }
        }
        SheetDescription(
            text = stringResource(R.string.vocal_studio_anti_whine_desc),
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun VocalModelComparisonCard(model: VocalModelId, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val description = when (model) {
        VocalModelId.BALANCED -> R.string.audio_vocal_model_balanced_desc
        VocalModelId.STUDIO_HQ -> R.string.audio_vocal_model_studio_desc
    }
    val genres = when (model) {
        VocalModelId.BALANCED -> R.string.vocal_studio_model_balanced_genres
        VocalModelId.STUDIO_HQ -> R.string.vocal_studio_model_studio_genres
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceContainerHigh.copy(alpha = 0.7f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsRowIcon(model.icon)
            Text(
                text = modelTitle(model),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${model.sizeMb} MB",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(description),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        model.scores.forEach { (label, score) ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                MochiProgressBar(
                    progress = score,
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.primary,
                    trackColor = colors.surfaceContainerHighest,
                )
            }
        }
        Text(
            text = stringResource(genres),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

private val VocalModelId.icon: ImageVector
    get() = when (this) {
        VocalModelId.BALANCED -> Icons.Rounded.Bolt
        VocalModelId.STUDIO_HQ -> Icons.Rounded.AutoAwesome
    }

/** Valoración relativa entre modelos, de 0 a 1. */
private val VocalModelId.scores: List<Pair<Int, Float>>
    get() = when (this) {
        VocalModelId.BALANCED -> listOf(0.84f, 0.97f, 0.95f)
        VocalModelId.STUDIO_HQ -> listOf(0.98f, 0.78f, 0.82f)
    }.let { (separation, speed, coolness) ->
        listOf(
            R.string.vocal_studio_metric_separation to separation,
            R.string.vocal_studio_metric_speed to speed,
            R.string.vocal_studio_metric_coolness to coolness,
        )
    }

@Composable
private fun VocalModelId.badge(): String = when (this) {
    VocalModelId.BALANCED -> stringResource(R.string.audio_vocal_model_balanced_badge)
    VocalModelId.STUDIO_HQ -> stringResource(R.string.audio_vocal_model_studio_badge)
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
