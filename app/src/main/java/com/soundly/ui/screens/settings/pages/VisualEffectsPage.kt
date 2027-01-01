package com.soundly.ui.screens.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.VisualEffectsState
import com.soundly.ui.theme.VisualGraphicsTier
import com.soundly.ui.theme.VisualRenderMode
import com.soundly.ui.theme.VisualTopBarStyle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.mochiListDivider
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.rememberMochiHaptics

@Composable
fun VisualEffectsPage(
    onBack: () -> Unit,
    viewModel: InterfaceViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val capabilities = remember(context) { DeviceGraphicsCapabilities.evaluate(context) }
    val state by viewModel.visualEffects.collectAsStateWithLifecycle()

    VisualEffectsPageContent(
        state = state,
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
    val tierMid = stringResource(R.string.visual_tier_mid)
    val tierHigh = stringResource(R.string.visual_tier_high)
    val tierUltra = stringResource(R.string.visual_tier_ultra)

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
        bottomContentPadding = 32.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            MochiListSection(
                header = stringResource(R.string.visual_effects_render_mode_section),
            ) {
                MochiListRow(
                    title = stringResource(R.string.visual_mode_auto_title),
                    subtitle = stringResource(R.string.visual_mode_auto_desc, bestModeLabel),
                    checked = state.renderMode == VisualRenderMode.AUTO,
                    onClick = {
                        haptics.tick()
                        onSetRenderMode(VisualRenderMode.AUTO)
                    },
                )

                val agslSupported = capabilities.supportsHardwareAgsl
                MochiListRow(
                    title = stringResource(R.string.visual_mode_liquid_title),
                    subtitle = if (agslSupported) {
                        stringResource(R.string.visual_mode_liquid_desc)
                    } else {
                        capabilities.hardwareAgslUnsupportedReason
                            ?: stringResource(R.string.visual_mode_unsupported_android_13)
                    },
                    checked = state.renderMode == VisualRenderMode.LIQUID_GLASS,
                    enabled = agslSupported,
                    onClick = {
                        if (state.renderMode != VisualRenderMode.LIQUID_GLASS) {
                            haptics.tick()
                            showLiquidGlassWarning = true
                        }
                    },
                )

                val blurSupported = capabilities.supportsMochiFrostedBlur
                MochiListRow(
                    title = stringResource(R.string.visual_mode_frosted_title),
                    subtitle = if (blurSupported) {
                        stringResource(R.string.visual_mode_frosted_desc)
                    } else {
                        capabilities.mochiFrostedUnsupportedReason
                            ?: stringResource(R.string.visual_mode_unsupported_android_12)
                    },
                    checked = state.renderMode == VisualRenderMode.FROSTED_GLASS,
                    enabled = blurSupported,
                    onClick = {
                        haptics.tick()
                        onSetRenderMode(VisualRenderMode.FROSTED_GLASS)
                    },
                )

                MochiListRow(
                    title = stringResource(R.string.visual_mode_shadows_title),
                    subtitle = stringResource(R.string.visual_mode_shadows_desc),
                    checked = state.renderMode == VisualRenderMode.SHADOWS_ONLY,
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
                    Text(
                        text = stringResource(R.string.visual_effects_tier_label),
                        style = MochiTheme.textStyles.body,
                        fontWeight = FontWeight.Medium,
                        color = MochiTheme.colorScheme.onSurface,
                    )
                    MochiSegmentedControl(
                        items = persistentListOf(tierMid, tierHigh, tierUltra),
                        selectedIndex = state.graphicsTier.ordinal,
                        onSelect = { idx ->
                            haptics.tick()
                            onSetGraphicsTier(VisualGraphicsTier.entries[idx])
                        },
                        modifier = Modifier.fillMaxWidth(),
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
                )

                MochiListRow(
                    title = stringResource(R.string.visual_shadows_title),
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
