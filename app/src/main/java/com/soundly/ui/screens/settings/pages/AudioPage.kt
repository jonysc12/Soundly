package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.repository.NormalizationLevel
import com.soundly.player.AudioOutputStatus
import com.soundly.player.eq.EqualizerMode
import com.soundly.player.eq.EqualizerPreset
import com.soundly.player.vocal.VocalDeviceAdvice
import com.soundly.player.vocal.VocalModelId
import com.soundly.player.vocal.VocalModels
import com.soundly.ui.componentes.outputDeviceLabel
import com.soundly.ui.componentes.outputKindIcon
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiAlign
import ui.feice.mochi.basic.MochiDropdown
import ui.feice.mochi.basic.MochiDropdownColors
import ui.feice.mochi.basic.MochiDropdownDefaults
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor
import ui.feice.mochi.theme.MochiTheme
import kotlin.math.roundToInt

@Composable
fun AudioPage(
    onBack: () -> Unit,
    onEqualizerClick: () -> Unit,
    onConnectionClick: () -> Unit,
    onSafePlaybackClick: () -> Unit,
    onAutoMixClick: () -> Unit = {},
    onVocalRemovalClick: () -> Unit = {},
    onAudioOutputClick: () -> Unit = {},
    viewModel: AudioViewModel = hiltViewModel()
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vocalModelStates by viewModel.vocalModelStates.collectAsStateWithLifecycle()
    val output by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isPreview = LocalInspectionMode.current
    val isVocalCapable = remember(context, isPreview) {
        if (isPreview) true else VocalDeviceAdvice.isDeviceCapable(context)
    }
    val primaryColor = MaterialTheme.colorScheme.primary
    val heroCircleBrush = remember(primaryColor) {
        Brush.verticalGradient(
            listOf(
                primaryColor.copy(alpha = 0.2f),
                primaryColor.copy(alpha = 0.05f)
            )
        )
    }

    SettingsLayout(
        title = "",
        onBack = onBack
    ) {
        // Hero Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 32.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(heroCircleBrush),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.settings_audio_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_audio_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Main Action: Safe Playback
        AudioHeroCard(
            title = stringResource(R.string.audio_safe_playback_title),
            description = stringResource(R.string.audio_safe_playback_desc),
            icon = Icons.Rounded.GppGood,
            onClick = onSafePlaybackClick
        )

        Spacer(modifier = Modifier.height(32.dp))

        // ── 1. PLAYBACK GROUP (Ecualizador moved right to the top!) ──────────
        AudioGroupHeader(stringResource(R.string.audio_section_playback))

        run {
            val isEqActive = settings.equalizerEnabled && !settings.pureDirectEnabled
            val eqPresetLabel = stringResource(
                audioEqPresetLabelRes(EqualizerPreset.fromName(settings.equalizerPreset))
            )
            val eqSubtitle = when {
                isEqActive && settings.equalizerMode == EqualizerMode.DYNAMIC ->
                    stringResource(R.string.equalizer_status_dynamic)
                isEqActive ->
                    eqPresetLabel
                settings.monoEnabled && !settings.pureDirectEnabled ->
                    "${stringResource(R.string.audio_equalizer_desc)} · ${stringResource(R.string.audio_mono_title)}"
                else ->
                    stringResource(R.string.audio_equalizer_desc)
            }
            AudioHeroCard(
                title = stringResource(R.string.audio_equalizer_title),
                description = eqSubtitle,
                icon = Icons.Rounded.GraphicEq,
                highlighted = isEqActive,
                onClick = onEqualizerClick
            )
        }

        AudioSwitchCard(
            title = stringResource(R.string.audio_gapless_title),
            description = stringResource(R.string.audio_gapless_desc),
            icon = Icons.Rounded.Timer,
            checked = settings.gaplessEnabled,
            onCheckedChange = { viewModel.toggleGapless(it) }
        )

        AudioTransformingCard(
            title = stringResource(R.string.audio_normalization_title),
            description = stringResource(R.string.audio_normalization_desc),
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            checked = settings.normalizationEnabled,
            onCheckedChange = { viewModel.toggleNormalization(it) }
        ) { cardContainerColor ->
            AudioNormalizationLevelSelector(
                selectedLevel = settings.normalizationLevel,
                onSelectLevel = viewModel::setNormalizationLevel,
                cardContainerColor = cardContainerColor,
            )
        }

        AudioSwitchCard(
            title = stringResource(R.string.audio_focus_title),
            description = stringResource(R.string.audio_focus_desc),
            icon = Icons.Rounded.Hearing,
            checked = settings.audioFocusEnabled,
            onCheckedChange = { viewModel.toggleAudioFocus(it) }
        )

        Spacer(modifier = Modifier.height(32.dp))

        // ── 2. AI FEATURES GROUP (Estudio vocal + Auto mix) ──────────────────
        AudioGroupHeader(stringResource(R.string.audio_section_ai_features))

        // Estudio vocal (solo habilitado si el dispositivo es capaz de correrlo bien)
        run {
            val activeDownload = vocalModelStates.values
                .filterIsInstance<VocalModels.State.Downloading>()
                .firstOrNull()
            val installedModels = VocalModelId.entries.filter { vocalModelStates[it] == VocalModels.State.Ready }
            val effectiveModel = if (settings.vocalRemovalModel in installedModels) {
                settings.vocalRemovalModel
            } else {
                installedModels.firstOrNull()
            }
            val isVocalActive = isVocalCapable && settings.vocalRemovalEnabled && effectiveModel != null
            val vocalDesc = when {
                !isVocalCapable -> stringResource(R.string.audio_vocal_removal_device_unsupported)
                activeDownload != null -> stringResource(
                    R.string.audio_vocal_removal_active_downloading,
                    (activeDownload.fraction * 100f).roundToInt().coerceIn(0, 100),
                )
                isVocalActive -> {
                    val modelLabel = when (effectiveModel) {
                        VocalModelId.BALANCED -> stringResource(R.string.audio_vocal_model_balanced_title)
                        VocalModelId.STUDIO_HQ -> stringResource(R.string.audio_vocal_model_studio_title)
                    }
                    stringResource(R.string.audio_vocal_removal_active_ready, modelLabel)
                }
                settings.vocalRemovalEnabled -> stringResource(R.string.audio_vocal_removal_active_need_model)
                else -> stringResource(R.string.audio_vocal_removal_desc)
            }
            val highlightVocal = isVocalCapable && (isVocalActive || activeDownload != null)
            Surface(
                onClick = {
                    if (isVocalCapable) onVocalRemovalClick()
                },
                enabled = isVocalCapable,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .let { if (isVocalCapable) it.mochiPressDeform(scale = 0.97f) else it.alpha(0.5f) },
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (isVocalActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant,
                            )
                            .mochiBounce(isVocalActive),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = if (isVocalCapable) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.vocal_studio_screen_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = vocalDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (highlightVocal) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (highlightVocal) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    MochiSwitch(
                        checked = isVocalCapable && settings.vocalRemovalEnabled,
                        enabled = isVocalCapable,
                        onCheckedChange = { enabled ->
                            if (isVocalCapable) {
                                viewModel.toggleVocalRemoval(enabled)
                                if (enabled && installedModels.isEmpty()) {
                                    onVocalRemovalClick()
                                }
                            }
                        },
                    )
                    if (isVocalCapable) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        }

        // Auto mix (Crossmix)
        run {
            val isAutoMixOn = settings.crossmixMode != com.soundly.player.crossmix.CrossmixMode.OFF
            val presetLabel = when (settings.crossmixPreset) {
                com.soundly.player.crossmix.CrossmixPreset.PURIST -> stringResource(R.string.automix_preset_purist)
                com.soundly.player.crossmix.CrossmixPreset.CLUB -> stringResource(R.string.automix_preset_club)
                com.soundly.player.crossmix.CrossmixPreset.FESTIVAL -> stringResource(R.string.automix_preset_festival)
                com.soundly.player.crossmix.CrossmixPreset.CHILL -> stringResource(R.string.automix_preset_chill)
                com.soundly.player.crossmix.CrossmixPreset.CUSTOM -> stringResource(R.string.automix_preset_custom)
            }
            val desc = when (settings.crossmixMode) {
                com.soundly.player.crossmix.CrossmixMode.OFF -> stringResource(R.string.audio_automix_desc_off)
                com.soundly.player.crossmix.CrossmixMode.AUTO -> stringResource(R.string.automix_mode_smooth_desc)
                com.soundly.player.crossmix.CrossmixMode.MANUAL -> stringResource(R.string.automix_status_manual, settings.crossfadeDuration)
                com.soundly.player.crossmix.CrossmixMode.CROSSMIX ->
                    "${stringResource(R.string.automix_mode_smart_title)} · $presetLabel"
            }
            Surface(
                onClick = onAutoMixClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .mochiPressDeform(scale = 0.97f),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (isAutoMixOn) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .mochiBounce(isAutoMixOn),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.automix_screen_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isAutoMixOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (isAutoMixOn) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                    MochiSwitch(
                        checked = isAutoMixOn,
                        onCheckedChange = { enabled ->
                            viewModel.setCrossmixMode(
                                if (enabled) com.soundly.player.crossmix.CrossmixMode.CROSSMIX
                                else com.soundly.player.crossmix.CrossmixMode.OFF
                            )
                        }
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // ── 3. OUTPUT GROUP (Full Dedicated Screen Entry) ────────────────────
        AudioGroupHeader(stringResource(R.string.audio_section_output))

        run {
            val deviceLabel = outputDeviceLabel(context, output)
            val actualPrecision = stringResource(
                if (output.floatActive) R.string.audio_pcm_float else R.string.audio_pcm_16
            )
            val actualRate = output.sampleRateHz?.takeIf { it > 0 }?.let {
                " · ${AudioOutputStatus.formatSampleRate(it)}"
            }.orEmpty()
            val highlightOutput = output.floatActive || output.isUsb || settings.pureDirectEnabled
            val outputBadge = when {
                settings.pureDirectEnabled -> stringResource(R.string.audio_output_pill_pure_direct)
                output.isUsb -> stringResource(R.string.audio_output_usb)
                output.floatActive -> "32-bit"
                else -> null
            }

            Surface(
                onClick = onAudioOutputClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .mochiPressDeform(scale = 0.97f),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (highlightOutput) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .mochiBounce(highlightOutput),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = outputKindIcon(output.kind),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.audio_output_config_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "$deviceLabel · $actualPrecision$actualRate",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (highlightOutput) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = if (highlightOutput) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }

                    if (outputBadge != null) {
                        Surface(
                            shape = MochiCapsule,
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            Text(
                                text = outputBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // ── 4. SOUND / CONNECTIVITY GROUP ────────────────────────────────────
        AudioGroupHeader(stringResource(R.string.audio_section_sound))

        AudioHeroCard(
            title = stringResource(R.string.audio_connection_features),
            description = stringResource(R.string.audio_connection_desc),
            icon = Icons.Rounded.Bluetooth,
            onClick = onConnectionClick
        )

        Spacer(modifier = Modifier.height(32.dp))
    }
}

private fun audioEqPresetLabelRes(preset: EqualizerPreset): Int = when (preset) {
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

@Composable
private fun AudioGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)
    )
}

@Composable
private fun AudioHeroCard(
    title: String,
    description: String,
    icon: ImageVector,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.97f),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .mochiBounce(highlighted),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (highlighted) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun AudioSwitchCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)

    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .mochiPressDeform(scale = 0.98f),
        shape = RoundedCornerShape(24.dp),
        color = backgroundColor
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
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .mochiBounce(checked),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MochiSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        }
    }
}

@Composable
private fun AudioNormalizationLevelSelector(
    selectedLevel: NormalizationLevel,
    onSelectLevel: (NormalizationLevel) -> Unit,
    cardContainerColor: Color,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val levels = NormalizationLevel.entries
    val lowLabel = stringResource(R.string.audio_level_low)
    val normalLabel = stringResource(R.string.audio_level_normal)
    val highLabel = stringResource(R.string.audio_level_high)
    val levelItems = remember(lowLabel, normalLabel, highLabel) {
        persistentListOf(
            MochiItem(lowLabel),
            MochiItem(normalLabel),
            MochiItem(highLabel),
        )
    }
    val selectedIndex = levels.indexOf(selectedLevel).coerceAtLeast(0)
    val dropdownColors = rememberAudioDropdownColors(cardContainerColor)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.audio_normalization_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )

        MochiDropdown(
            expanded = menuExpanded,
            onExpandedChange = { menuExpanded = it },
            items = levelItems,
            onItemClick = { index ->
                levels.getOrNull(index)?.let(onSelectLevel)
            },
            selectedIndex = selectedIndex,
            colors = dropdownColors,
            behavior = MochiDropdownDefaults.behavior(
                align = MochiAlign.End,
                liquidCover = false,
            ),
            menuWidth = 184.dp,
            buttonMinHeight = 38.dp,
            buttonPadding = PaddingValues(start = 16.dp, end = 12.dp),
            buttonCornerRadius = MochiDropdownDefaults.ButtonCornerRadius,
        ) {
            MochiBlurText(
                text = levelItems[selectedIndex].label,
                style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold),
                color = MochiContentColor.current,
                maxLines = 1,
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.UnfoldMore,
                contentDescription = null,
                tint = MochiContentColor.current.copy(alpha = 0.72f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun rememberAudioDropdownColors(surfaceColor: Color): MochiDropdownColors {
    val cs = MochiTheme.colorScheme
    val isMonoTonal = cs.secondaryContainer == cs.surface || cs.secondaryContainer == cs.background
    val buttonColor = remember(cs, surfaceColor, isMonoTonal) {
        if (isMonoTonal) {
            cs.onSurface.copy(alpha = if (cs.isDark) 0.14f else 0.085f).compositeOver(surfaceColor)
        } else {
            cs.secondaryContainer.compositeOver(surfaceColor)
        }
    }
    val buttonContentColor = if (isMonoTonal) cs.onSurface else cs.onSecondaryContainer
    val panelColor = if (cs.isDark) cs.surfaceContainerHigh else Color.White
    val isMonoSelected = cs.tertiaryContainer == cs.surface || cs.tertiaryContainer == cs.background
    val selectedColor = remember(cs, panelColor, isMonoSelected) {
        if (isMonoSelected) {
            cs.onSurface.copy(alpha = if (cs.isDark) 0.12f else 0.08f).compositeOver(panelColor)
        } else {
            cs.tertiaryContainer
        }
    }
    val selectedContentColor = if (isMonoSelected) cs.onSurface else cs.onTertiaryContainer

    return MochiDropdownDefaults.dropdownColors(
        buttonColor = buttonColor,
        buttonContentColor = buttonContentColor,
        panelColor = panelColor,
        panelContentColor = cs.onSurface,
        selectedColor = selectedColor,
        selectedContentColor = selectedContentColor,
    )
}

@Composable
private fun AudioTransformingCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable (cardContainerColor: Color) -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
    val cardContainerOpaque = backgroundColor.compositeOver(MaterialTheme.colorScheme.background)

    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(28.dp),
        color = backgroundColor
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .mochiBounce(checked),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (checked) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!checked) {
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                MochiSwitch(
                    checked = checked,
                    onCheckedChange = onCheckedChange
                )
            }

            AnimatedVisibility(
                visible = checked,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                content(cardContainerOpaque)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AudioPagePreview() {
    SoundlyTheme {
        AudioPage(
            onBack = {},
            onEqualizerClick = {},
            onConnectionClick = {},
            onSafePlaybackClick = {}
        )
    }
}
