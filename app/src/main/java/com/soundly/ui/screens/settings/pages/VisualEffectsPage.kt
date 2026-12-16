package com.soundly.ui.screens.settings.pages

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.ResolvedVisualEffects
import com.soundly.ui.theme.VisualEffectsState
import com.soundly.ui.theme.VisualGraphicsTier
import com.soundly.ui.theme.VisualRenderMode
import com.soundly.ui.theme.VisualTopBarStyle
import com.soundly.ui.theme.resolveVisualEffects
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.ui.theme.soundlySoftShadow
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListStatusChip
import ui.feice.mochi.list.mochiListDivider
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VisualEffectsPage(
    onBack: () -> Unit,
    viewModel: InterfaceViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val capabilities = remember(context) { DeviceGraphicsCapabilities.evaluate(context) }
    val state by viewModel.visualEffects.collectAsStateWithLifecycle()
    val resolved = LocalVisualEffects.current ?: remember(state, capabilities) {
        resolveVisualEffects(state, capabilities)
    }

    VisualEffectsPageContent(
        state = state,
        resolved = resolved,
        capabilities = capabilities,
        onBack = onBack,
        onSetRenderMode = viewModel::setVisualRenderMode,
        onSetGraphicsTier = viewModel::setVisualGraphicsTier,
        onSetTopBarStyle = viewModel::setVisualTopBarStyle,
        onSetShadowsEnabled = viewModel::setVisualShadowsEnabled,
        onSetReduceMotion = viewModel::setVisualReduceMotion,
        onResetDefaults = viewModel::resetVisualEffectsDefaults,
    )
}

@Composable
private fun VisualEffectsPageContent(
    state: VisualEffectsState,
    resolved: ResolvedVisualEffects,
    capabilities: DeviceGraphicsCapabilities.Report,
    onBack: () -> Unit,
    onSetRenderMode: (VisualRenderMode) -> Unit,
    onSetGraphicsTier: (VisualGraphicsTier) -> Unit,
    onSetTopBarStyle: (VisualTopBarStyle) -> Unit,
    onSetShadowsEnabled: (Boolean) -> Unit,
    onSetReduceMotion: (Boolean) -> Unit,
    onResetDefaults: () -> Unit,
) {
    val haptics = rememberMochiHaptics()
    var showLiquidGlassWarning by remember { mutableStateOf(false) }

    val bestModeLabel = when (capabilities.bestVisualRenderMode) {
        VisualRenderMode.LIQUID_GLASS -> stringResource(R.string.visual_effects_preview_badge_liquid)
        VisualRenderMode.FROSTED_GLASS -> stringResource(R.string.visual_effects_preview_badge_frosted)
        else -> stringResource(R.string.visual_effects_preview_badge_shadows)
    }
    val activeModeLabel = when (resolved.effectiveMode) {
        VisualRenderMode.LIQUID_GLASS -> stringResource(R.string.visual_effects_preview_badge_liquid)
        VisualRenderMode.FROSTED_GLASS -> stringResource(R.string.visual_effects_preview_badge_frosted)
        else -> stringResource(R.string.visual_effects_preview_badge_shadows)
    }
    val tierMid = stringResource(R.string.visual_tier_mid)
    val tierHigh = stringResource(R.string.visual_tier_high)
    val tierUltra = stringResource(R.string.visual_tier_ultra)
    val activeTierLabel = when (state.graphicsTier) {
        VisualGraphicsTier.MID -> tierMid
        VisualGraphicsTier.HIGH -> tierHigh
        VisualGraphicsTier.ULTRA -> tierUltra
    }

    if (showLiquidGlassWarning) {
        MochiDialog(
            visible = true,
            onDismissRequest = { showLiquidGlassWarning = false },
            title = stringResource(R.string.visual_liquid_glass_warning_title),
            message = stringResource(R.string.visual_liquid_glass_warning_message),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = MochiTheme.colorScheme.primary,
                )
            },
            actions = persistentListOf(
                MochiDialogAction(
                    label = stringResource(R.string.visual_liquid_glass_warning_cancel),
                    role = MochiDialogActionRole.Cancel,
                    onClick = { showLiquidGlassWarning = false },
                ),
                MochiDialogAction(
                    label = stringResource(R.string.visual_liquid_glass_warning_confirm),
                    role = MochiDialogActionRole.Primary,
                    onClick = {
                        haptics.confirm()
                        onSetRenderMode(VisualRenderMode.LIQUID_GLASS)
                        showLiquidGlassWarning = false
                    },
                ),
            ),
        )
    }

    SettingsLayout(
        title = stringResource(R.string.visual_effects_title),
        onBack = onBack,
        bottomContentPadding = 36.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            VisualEffectsLivePreview(
                resolved = resolved,
                activeModeLabel = activeModeLabel,
                activeTierLabel = activeTierLabel,
            )

            MochiListSection(
                header = stringResource(R.string.visual_effects_render_mode_section),
                footer = stringResource(R.string.visual_effects_render_mode_footer),
            ) {
                MochiListRow(
                    title = stringResource(R.string.visual_mode_auto_title),
                    subtitle = stringResource(R.string.visual_mode_auto_desc, bestModeLabel),
                    checked = state.renderMode == VisualRenderMode.AUTO,
                    leading = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    onClick = {
                        haptics.tick()
                        onSetRenderMode(VisualRenderMode.AUTO)
                    },
                )

                val agslSupported = capabilities.supportsHardwareAgsl
                val liquidSubtitle = if (agslSupported) {
                    stringResource(R.string.visual_mode_liquid_desc)
                } else {
                    capabilities.hardwareAgslUnsupportedReason
                        ?: stringResource(R.string.visual_mode_unsupported_android_13)
                }
                MochiListRow(
                    title = stringResource(R.string.visual_mode_liquid_title),
                    subtitle = liquidSubtitle,
                    checked = state.renderMode == VisualRenderMode.LIQUID_GLASS,
                    enabled = agslSupported,
                    leading = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    status = if (resolved.isLiquidGlassActive) {
                        {
                            MochiListStatusChip(
                                text = stringResource(R.string.visual_effects_preview_badge_liquid),
                            )
                        }
                    } else if (!agslSupported) {
                        {
                            MochiListStatusChip(
                                text = stringResource(R.string.visual_diag_not_supported),
                                containerColor = MochiTheme.colorScheme.surfaceVariant,
                                contentColor = MochiTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        if (state.renderMode != VisualRenderMode.LIQUID_GLASS) {
                            haptics.tick()
                            showLiquidGlassWarning = true
                        }
                    },
                )

                val blurSupported = capabilities.supportsMochiFrostedBlur
                val frostedSubtitle = if (blurSupported) {
                    stringResource(R.string.visual_mode_frosted_desc)
                } else {
                    capabilities.mochiFrostedUnsupportedReason
                        ?: stringResource(R.string.visual_mode_unsupported_android_12)
                }
                MochiListRow(
                    title = stringResource(R.string.visual_mode_frosted_title),
                    subtitle = frostedSubtitle,
                    checked = state.renderMode == VisualRenderMode.FROSTED_GLASS,
                    enabled = blurSupported,
                    leading = { Icon(Icons.Rounded.BlurOn, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    onClick = {
                        haptics.tick()
                        onSetRenderMode(VisualRenderMode.FROSTED_GLASS)
                    },
                )

                MochiListRow(
                    title = stringResource(R.string.visual_mode_shadows_title),
                    subtitle = stringResource(R.string.visual_mode_shadows_desc),
                    checked = state.renderMode == VisualRenderMode.SHADOWS_ONLY,
                    leading = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    onClick = {
                        haptics.tick()
                        onSetRenderMode(VisualRenderMode.SHADOWS_ONLY)
                    },
                )
            }

            val topBarOptions = persistentListOf(
                stringResource(R.string.visual_topbar_frosted),
                stringResource(R.string.visual_topbar_gradient_blur),
                stringResource(R.string.visual_topbar_translucent_fade),
                stringResource(R.string.visual_topbar_solid_fade),
            )
            MochiListSection(
                header = stringResource(R.string.visual_effects_quality_section),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochiListDivider(MochiListDefaults.TextRowPadding)
                        .padding(horizontal = MochiListDefaults.RowPadding, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.visual_effects_tier_label),
                            style = MochiTheme.textStyles.body,
                            fontWeight = FontWeight.Medium,
                            color = MochiTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = activeTierLabel,
                            style = MochiTheme.textStyles.subhead,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MochiSegmentedControl(
                        items = persistentListOf(tierMid, tierHigh, tierUltra),
                        selectedIndex = state.graphicsTier.ordinal,
                        onSelect = { idx ->
                            haptics.tick()
                            onSetGraphicsTier(VisualGraphicsTier.entries[idx])
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val tierDescription = when (state.graphicsTier) {
                        VisualGraphicsTier.MID -> stringResource(R.string.visual_tier_mid_desc)
                        VisualGraphicsTier.HIGH -> stringResource(R.string.visual_tier_high_desc)
                        VisualGraphicsTier.ULTRA -> stringResource(R.string.visual_tier_ultra_desc)
                    }
                    Text(
                        text = tierDescription,
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }

                MochiListPickerRow(
                    title = stringResource(R.string.visual_topbar_style_label),
                    options = topBarOptions.toImmutableList(),
                    selectedIndex = state.topBarStyle.ordinal,
                    onSelect = { idx ->
                        haptics.tick()
                        onSetTopBarStyle(VisualTopBarStyle.entries[idx])
                    },
                    leading = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )

                MochiListRow(
                    title = stringResource(R.string.visual_shadows_title),
                    subtitle = stringResource(R.string.visual_shadows_desc),
                    leading = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    trailing = {
                        MochiSwitch(
                            checked = state.shadowsEnabled,
                            onCheckedChange = { enabled ->
                                haptics.tick()
                                onSetShadowsEnabled(enabled)
                            },
                        )
                    },
                    onClick = {
                        haptics.tick()
                        onSetShadowsEnabled(!state.shadowsEnabled)
                    },
                )

                MochiListRow(
                    title = stringResource(R.string.visual_reduce_motion_title),
                    subtitle = stringResource(R.string.visual_reduce_motion_desc),
                    leading = { Icon(Icons.Rounded.MotionPhotosOff, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                    trailing = {
                        MochiSwitch(
                            checked = state.reduceMotion,
                            onCheckedChange = { enabled ->
                                haptics.tick()
                                onSetReduceMotion(enabled)
                            },
                        )
                    },
                    onClick = {
                        haptics.tick()
                        onSetReduceMotion(!state.reduceMotion)
                    },
                )
            }

            val supportedText = stringResource(R.string.visual_diag_supported)
            val unsupportedText = stringResource(R.string.visual_diag_not_supported)
            MochiListSection(
                header = stringResource(R.string.visual_diagnostics_section),
            ) {
                MochiListRow(
                    title = stringResource(R.string.visual_diag_android_api),
                    value = stringResource(
                        R.string.visual_diag_android_api_value,
                        Build.VERSION.RELEASE ?: "?",
                        capabilities.sdkInt,
                    ),
                    leading = { Icon(Icons.Rounded.PhoneAndroid, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                MochiListRow(
                    title = stringResource(R.string.visual_diag_agsl_label),
                    subtitle = capabilities.hardwareAgslUnsupportedReason,
                    value = if (capabilities.supportsHardwareAgsl) supportedText else unsupportedText,
                    leading = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                MochiListRow(
                    title = stringResource(R.string.visual_diag_blur_label),
                    subtitle = capabilities.mochiFrostedUnsupportedReason,
                    value = if (capabilities.supportsMochiFrostedBlur) supportedText else unsupportedText,
                    leading = { Icon(Icons.Rounded.BlurOn, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                MochiListRow(
                    title = stringResource(R.string.visual_diag_shadows_label),
                    value = if (capabilities.supportsSoftShadows) supportedText else unsupportedText,
                    leading = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                MochiListRow(
                    title = stringResource(R.string.visual_diag_refresh_label),
                    value = stringResource(
                        R.string.visual_diag_refresh_value,
                        capabilities.maxRefreshRateHz.toInt(),
                    ),
                    leading = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                MochiListRow(
                    title = stringResource(R.string.visual_diag_device_tier_label),
                    subtitle = capabilities.gpuRenderer.takeIf { it.isNotBlank() },
                    value = stringResource(
                        R.string.visual_diag_device_tier_value,
                        bestModeLabel,
                        String.format("%.1f GB", capabilities.totalRamGb),
                    ),
                    leading = { Icon(Icons.Rounded.Memory, contentDescription = null) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
            }

            MochiButton(
                onClick = {
                    haptics.confirm()
                    onResetDefaults()
                },
                style = MochiButtonStyle.Tonal,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(stringResource(R.string.visual_reset_defaults))
            }
        }
    }
}

@Composable
private fun VisualEffectsLivePreview(
    resolved: ResolvedVisualEffects,
    activeModeLabel: String,
    activeTierLabel: String,
) {
    val isDark = LocalIsDarkTheme.current
    val haptics = rememberMochiHaptics()
    val reduceMotion = mochiReduceMotion()
    var previewPlaying by remember { mutableStateOf(true) }

    val previewShape = remember { MochiRoundedRectangle(28.dp) }
    val previewBackdrop = rememberMochiBackdrop(background = MaterialTheme.colorScheme.background)
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary

    val infiniteTransition = rememberInfiniteTransition(label = "visual_effects_preview")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (reduceMotion) 18000 else 7500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "blob_phase",
    )
    val activePhase = if (reduceMotion || !previewPlaying) 0.8f else phase

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp)
            .then(
                if (resolved.shadowsEnabled) {
                    Modifier.soundlySoftShadow(
                        cornerRadius = 28.dp,
                        level = MochiTheme.shadows.raised,
                    )
                } else {
                    Modifier
                },
            )
            .clip(previewShape),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .mochiBackdropSource(previewBackdrop),
        ) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = if (isDark) {
                        listOf(
                            Color(0xFF151822),
                            primary.copy(alpha = 0.55f),
                            Color(0xFF1A1625),
                        )
                    } else {
                        listOf(
                            Color(0xFFEEF2FF),
                            primary.copy(alpha = 0.28f),
                            Color(0xFFF6EEFA),
                        )
                    },
                ),
            )
            val orbOneCenter = Offset(
                x = size.width * (0.28f + 0.16f * cos(activePhase)),
                y = size.height * (0.38f + 0.14f * sin(activePhase)),
            )
            val orbTwoCenter = Offset(
                x = size.width * (0.74f + 0.14f * sin(activePhase * 0.9f)),
                y = size.height * (0.64f + 0.14f * cos(activePhase * 1.1f)),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.85f), Color.Transparent),
                    center = orbOneCenter,
                    radius = size.minDimension * 0.62f,
                ),
                center = orbOneCenter,
                radius = size.minDimension * 0.62f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tertiary.copy(alpha = 0.78f), Color.Transparent),
                    center = orbTwoCenter,
                    radius = size.minDimension * 0.58f,
                ),
                center = orbTwoCenter,
                radius = size.minDimension * 0.58f,
            )
            drawCircle(
                color = secondary.copy(alpha = 0.45f),
                center = Offset(size.width * 0.52f, size.height * 0.22f),
                radius = size.minDimension * 0.24f,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Barra superior de estado del motor activo
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SoundlyMochiSurface(
                    shape = MochiCapsule,
                    cornerRadius = 999.dp,
                    surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    isDark = isDark,
                    backdrop = previewBackdrop,
                    forceFrosted = true,
                ) {
                    Text(
                        text = stringResource(
                            R.string.visual_effects_pipeline_summary_format,
                            activeModeLabel,
                            activeTierLabel,
                        ),
                        style = MochiTheme.textStyles.footnote,
                        fontWeight = FontWeight.SemiBold,
                        color = MochiTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                if (resolved.shadowsEnabled) {
                    SoundlyMochiSurface(
                        shape = MochiCapsule,
                        cornerRadius = 999.dp,
                        surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        isDark = isDark,
                        backdrop = previewBackdrop,
                        forceFrosted = true,
                    ) {
                        Text(
                            text = stringResource(R.string.visual_effects_preview_badge_shadows),
                            style = MochiTheme.textStyles.footnote,
                            color = MochiTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Tarjeta flotante de prueba usando MochiGlassSurface real (Vidrio líquido o esmerilado) o fallback sólido con sombras
            SoundlyMochiSurface(
                shape = MochiRoundedRectangle(22.dp),
                cornerRadius = 22.dp,
                surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                isDark = isDark,
                backdrop = previewBackdrop,
                forceFrosted = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .mochiPressDeform(scale = 0.985f),
            ) {
                PreviewCardContent(
                    previewPlaying = previewPlaying,
                    onTogglePlay = {
                        haptics.tick()
                        previewPlaying = !previewPlaying
                    },
                )
            }
        }
    }
}

@Composable
private fun PreviewCardContent(
    previewPlaying: Boolean,
    onTogglePlay: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(MochiRoundedRectangle(12.dp))
                .background(MochiTheme.colorScheme.primary.copy(alpha = 0.16f))
                .mochiBounce(previewPlaying),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MochiTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.visual_effects_preview_title),
                style = MochiTheme.textStyles.body,
                fontWeight = FontWeight.SemiBold,
                color = MochiTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.visual_effects_preview_subtitle),
                style = MochiTheme.textStyles.footnote,
                color = MochiTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        MochiButton(
            onClick = onTogglePlay,
            style = MochiButtonStyle.Filled,
            cornerRadius = 999.dp,
        ) {
            Icon(
                imageVector = if (previewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = stringResource(if (previewPlaying) R.string.cd_pause else R.string.cd_play),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
