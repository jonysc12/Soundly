package com.soundly.ui.screens.settings.pages

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.animateColorAsState
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.soundly.R
import com.soundly.data.repository.NavBarStyle
import com.soundly.data.repository.ThemeMode
import com.soundly.ui.componentes.FeatureInDevelopmentRequest
import com.soundly.ui.componentes.LocalFeatureInDevelopmentSheet
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.VisualGraphicsTier
import com.soundly.ui.theme.VisualRenderMode
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.MochiTextField

@Composable
fun InterfacePage(
    onBack: () -> Unit,
    onThemeClick: () -> Unit = {},
    onVisualEffectsClick: () -> Unit = {},
    onDynamicIslandClick: () -> Unit = {},
    onPlayerClick: () -> Unit = {},
    onMiniPlayerClick: () -> Unit = {},
    onHomeSettingsClick: () -> Unit = {},
    onLyricsClick: () -> Unit = {},
    viewModel: InterfaceViewModel = hiltViewModel()
) {
    val showHomePage by viewModel.showHomePage.collectAsStateWithLifecycle()
    val useLegacyAlbumDesigns by viewModel.useLegacyAlbumDesigns.collectAsStateWithLifecycle()
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val animatedArtistArt by viewModel.animatedArtistArt.collectAsStateWithLifecycle()
    val artistLogoEnabled by viewModel.artistLogoEnabled.collectAsStateWithLifecycle()
    val signatureApiEnabled by viewModel.signatureApiEnabled.collectAsStateWithLifecycle()
    val signatureApiUrl by viewModel.signatureApiUrl.collectAsStateWithLifecycle()
    val navBarStyle by viewModel.navBarStyle.collectAsStateWithLifecycle()
    val mochiNavBlurEnabled by viewModel.mochiNavBlurEnabled.collectAsStateWithLifecycle()
    val mochiNavLiquidGlassEnabled by viewModel.mochiNavLiquidGlassEnabled.collectAsStateWithLifecycle()
    val soundlyMiniPlayerBlur by viewModel.soundlyMiniPlayerBlur.collectAsStateWithLifecycle()
    val visualEffects by viewModel.visualEffects.collectAsStateWithLifecycle()
    val resolvedVisualEffects = LocalVisualEffects.current

    val visualEffectsSummary = if (resolvedVisualEffects != null) {
        val modeLabel = when (resolvedVisualEffects.effectiveMode) {
            VisualRenderMode.LIQUID_GLASS -> stringResource(R.string.visual_effects_preview_badge_liquid)
            VisualRenderMode.FROSTED_GLASS -> stringResource(R.string.visual_effects_preview_badge_frosted)
            else -> stringResource(R.string.visual_effects_preview_badge_shadows)
        }
        val tierLabel = when (visualEffects.graphicsTier) {
            VisualGraphicsTier.MID -> stringResource(R.string.visual_tier_mid)
            VisualGraphicsTier.HIGH -> stringResource(R.string.visual_tier_high)
            VisualGraphicsTier.ULTRA -> stringResource(R.string.visual_tier_ultra)
        }
        stringResource(R.string.visual_effects_pipeline_summary_format, modeLabel, tierLabel)
    } else {
        stringResource(R.string.visual_effects_card_desc)
    }
    InterfacePageContent(
        showHomePage = showHomePage,
        useLegacyAlbumDesigns = useLegacyAlbumDesigns,
        themeMode = themeMode,
        navBarStyle = navBarStyle,
        mochiNavBlurEnabled = mochiNavBlurEnabled,
        mochiNavLiquidGlassEnabled = mochiNavLiquidGlassEnabled,
        soundlyMiniPlayerBlur = soundlyMiniPlayerBlur,
        visualEffectsSummary = visualEffectsSummary,
        animatedArtistArt = animatedArtistArt,
        artistLogoEnabled = artistLogoEnabled,
        signatureApiEnabled = signatureApiEnabled,
        signatureApiUrl = signatureApiUrl,
        onBack = onBack,
        onThemeClick = onThemeClick,
        onVisualEffectsClick = onVisualEffectsClick,
        onDynamicIslandClick = onDynamicIslandClick,
        onPlayerClick = onPlayerClick,
        onMiniPlayerClick = onMiniPlayerClick,
        onHomeSettingsClick = onHomeSettingsClick,
        onLyricsClick = onLyricsClick,
        onSetShowHomePage = { viewModel.setShowHomePage(it) },
        onSetUseLegacyAlbumDesigns = { viewModel.setUseLegacyAlbumDesigns(it) },
        onSetNavBarStyle = { viewModel.setNavBarStyle(it) },
        onSetMochiNavBlurEnabled = { viewModel.setMochiNavBlurEnabled(it) },
        onSetMochiNavLiquidGlassEnabled = { viewModel.setMochiNavLiquidGlassEnabled(it) },
        onSetSoundlyMiniPlayerBlur = viewModel::setSoundlyMiniPlayerBlur,
        onSetAnimatedArtistArt = { viewModel.setAnimatedArtistArt(it) },
        onSetArtistLogoEnabled = { viewModel.setArtistLogoEnabled(it) },
        onSetSignatureApiEnabled = { viewModel.setSignatureApiEnabled(it) },
        onSetSignatureApiUrl = { viewModel.setSignatureApiUrl(it) },
        onCheckSignatureApi = { url, result -> viewModel.checkSignatureApi(url, result) }
    )
}

@Composable
fun InterfacePageContent(
    showHomePage: Boolean,
    useLegacyAlbumDesigns: Boolean = false,
    themeMode: ThemeMode,
    navBarStyle: NavBarStyle = NavBarStyle.DEFAULT,
    mochiNavBlurEnabled: Boolean = false,
    mochiNavLiquidGlassEnabled: Boolean = false,
    soundlyMiniPlayerBlur: Boolean = false,
    visualEffectsSummary: String = "",
    animatedArtistArt: Boolean,
    artistLogoEnabled: Boolean,
    signatureApiEnabled: Boolean,
    signatureApiUrl: String,
    onBack: () -> Unit,
    onThemeClick: () -> Unit,
    onVisualEffectsClick: () -> Unit = {},
    onDynamicIslandClick: () -> Unit = {},
    onPlayerClick: () -> Unit,
    onMiniPlayerClick: () -> Unit,
    onHomeSettingsClick: () -> Unit,
    onLyricsClick: () -> Unit,
    onSetShowHomePage: (Boolean) -> Unit,
    onSetUseLegacyAlbumDesigns: (Boolean) -> Unit = {},
    onSetNavBarStyle: (NavBarStyle) -> Unit = {},
    onSetMochiNavBlurEnabled: (Boolean) -> Unit = {},
    onSetMochiNavLiquidGlassEnabled: (Boolean) -> Unit = {},
    onSetSoundlyMiniPlayerBlur: (Boolean) -> Unit = {},
    onSetAnimatedArtistArt: (Boolean) -> Unit,
    onSetArtistLogoEnabled: (Boolean) -> Unit,
    onSetSignatureApiEnabled: (Boolean) -> Unit,
    onSetSignatureApiUrl: (String) -> Unit,
    onCheckSignatureApi: (String, (Boolean) -> Unit) -> Unit
) {
    val themeDescription = when (themeMode) {
        ThemeMode.LIGHT -> stringResource(R.string.interface_theme_light)
        ThemeMode.DARK -> stringResource(R.string.interface_theme_dark)
        ThemeMode.SYSTEM -> stringResource(R.string.interface_theme_system)
    }

    val themeIcon = when (themeMode) {
        ThemeMode.LIGHT -> Icons.Rounded.LightMode
        ThemeMode.DARK -> Icons.Rounded.DarkMode
        ThemeMode.SYSTEM -> Icons.Rounded.Android
    }
    val showFeatureInDevelopment = LocalFeatureInDevelopmentSheet.current
    val dynamicIslandTitle = stringResource(R.string.dynamic_island_title)

    SettingsLayout(
        title = stringResource(R.string.settings_interface_title),
        onBack = onBack
    ) {
        SettingsPageColumn {
            SettingsGroup(title = stringResource(R.string.interface_section_appearance)) {
                SettingsLinkRow(
                    title = stringResource(R.string.interface_theme_title),
                    value = themeDescription,
                    icon = themeIcon,
                    onClick = onThemeClick
                )
                SettingsLinkRow(
                    title = stringResource(R.string.visual_effects_title),
                    subtitle = visualEffectsSummary.ifBlank { null },
                    icon = Icons.Rounded.BlurOn,
                    onClick = onVisualEffectsClick
                )
                SettingsLinkRow(
                    title = dynamicIslandTitle,
                    subtitle = stringResource(R.string.feature_in_development_badge),
                    icon = Icons.Rounded.AutoAwesome,
                    onClick = {
                        showFeatureInDevelopment(
                            FeatureInDevelopmentRequest(
                                featureName = dynamicIslandTitle,
                                icon = Icons.Rounded.AutoAwesome,
                            )
                        )
                    }
                )
            }

            NavBarStyleCard(
                style = navBarStyle,
                onStyleChange = onSetNavBarStyle,
                soundlyBlur = soundlyMiniPlayerBlur,
                onSoundlyBlurChange = onSetSoundlyMiniPlayerBlur
            )

            SettingsGroup(title = stringResource(R.string.interface_section_home)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.interface_enable_home_title),
                    icon = Icons.Rounded.Home,
                    checked = showHomePage,
                    onCheckedChange = onSetShowHomePage
                )
                if (showHomePage) {
                    SettingsLinkRow(
                        title = stringResource(R.string.interface_customize_home_title),
                        icon = Icons.Rounded.DashboardCustomize,
                        onClick = onHomeSettingsClick
                    )
                }
                SettingsSwitchRow(
                    title = stringResource(R.string.home_settings_legacy_albums_title),
                    icon = Icons.Rounded.History,
                    checked = useLegacyAlbumDesigns,
                    onCheckedChange = onSetUseLegacyAlbumDesigns
                )
            }

            SettingsGroup(title = stringResource(R.string.interface_section_player)) {
                SettingsLinkRow(
                    title = stringResource(R.string.interface_player_title),
                    icon = Icons.Rounded.PlayCircle,
                    onClick = onPlayerClick
                )
                SettingsLinkRow(
                    title = stringResource(R.string.interface_mini_player_title),
                    icon = Icons.Rounded.PictureInPicture,
                    onClick = onMiniPlayerClick
                )
                SettingsLinkRow(
                    title = stringResource(R.string.interface_lyrics_title),
                    icon = Icons.Rounded.Lyrics,
                    onClick = onLyricsClick
                )
            }

            SettingsGroup(title = stringResource(R.string.interface_section_artist)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.interface_artist_animated_title),
                    icon = Icons.Rounded.Movie,
                    checked = animatedArtistArt,
                    onCheckedChange = onSetAnimatedArtistArt
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.interface_artist_logo_title),
                    icon = Icons.Rounded.Draw,
                    checked = artistLogoEnabled,
                    onCheckedChange = onSetArtistLogoEnabled
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.interface_signature_title),
                    subtitle = stringResource(R.string.interface_signature_desc),
                    icon = Icons.Rounded.Gesture,
                    checked = signatureApiEnabled,
                    onCheckedChange = onSetSignatureApiEnabled
                )
            }

            AnimatedVisibility(visible = signatureApiEnabled) {
                SettingsCard {
                    SignatureApiField(
                        url = signatureApiUrl,
                        onUrlChange = onSetSignatureApiUrl,
                        onCheck = onCheckSignatureApi
                    )
                }
            }
        }
    }
}

@Composable
private fun NavBarStyleCard(
    style: NavBarStyle,
    onStyleChange: (NavBarStyle) -> Unit,
    soundlyBlur: Boolean,
    onSoundlyBlurChange: (Boolean) -> Unit
) {
    SettingsCard {
        Text(
            text = stringResource(R.string.interface_navbar_style_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        NavBarPreview(floating = style == NavBarStyle.MOCHI)
        MochiSegmentedControl(
            items = persistentListOf(
                stringResource(R.string.interface_navbar_default),
                stringResource(R.string.interface_navbar_mochi)
            ),
            selectedIndex = style.ordinal,
            onSelect = { onStyleChange(NavBarStyle.entries[it]) },
            modifier = Modifier.fillMaxWidth()
        )
        AnimatedVisibility(visible = style == NavBarStyle.DEFAULT) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = soundlyBlur, role = Role.Switch, onValueChange = onSoundlyBlurChange),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.interface_soundly_mini_blur_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                MochiSwitch(checked = soundlyBlur, onCheckedChange = onSoundlyBlurChange)
            }
        }
    }
}

/** Miniatura de cada barra: compacta y opaca la clásica, más ancha y translúcida la de Mochi. */
@Composable
private fun NavBarPreview(floating: Boolean) {
    val colors = MaterialTheme.colorScheme
    val tabsWidth by animateDpAsState(if (floating) 196.dp else 132.dp, label = "navPreviewWidth")
    val barColor by animateColorAsState(
        if (floating) colors.onSurface.copy(alpha = 0.12f) else colors.surfaceContainerLowest,
        label = "navPreviewColor",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceContainerHighest.copy(alpha = 0.55f))
            .padding(bottom = 14.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .size(width = tabsWidth, height = 44.dp)
                    .clip(CircleShape)
                    .background(barColor),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Icon(Icons.Rounded.Home, null, Modifier.size(20.dp), colors.primary)
                Icon(Icons.Rounded.LibraryMusic, null, Modifier.size(20.dp), colors.onSurfaceVariant)
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(barColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Search, null, Modifier.size(20.dp), colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SignatureApiField(
    url: String,
    onUrlChange: (String) -> Unit,
    onCheck: (String, (Boolean) -> Unit) -> Unit
) {
    var draft by remember(url) { mutableStateOf(url) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(draft) {
        if (draft != url) {
            delay(400L)
            onUrlChange(draft)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.interface_signature_url_label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MochiTextField(
            value = draft,
            onValueChange = {
                draft = it
                result = null
            },
            placeholder = "https://…",
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MochiButton(
                onClick = {
                    onUrlChange(draft)
                    testing = true
                    result = null
                    onCheck(draft) {
                        testing = false
                        result = it
                    }
                },
                style = MochiButtonStyle.Filled,
                enabled = !testing && draft.isNotBlank()
            ) {
                Text(stringResource(R.string.interface_signature_test))
            }

            when {
                testing -> MochiActivityIndicator(size = 20.dp)
                result == true -> Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                result == false -> Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }

        Text(
            text = stringResource(R.string.interface_signature_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Preview(showBackground = true)
@Composable
fun InterfacePagePreview() {
    SoundlyTheme {
        InterfacePageContent(
            showHomePage = true,
            themeMode = ThemeMode.SYSTEM,
            animatedArtistArt = true,
            artistLogoEnabled = true,
            signatureApiEnabled = false,
            signatureApiUrl = "",
            onBack = {},
            onThemeClick = {},
            onPlayerClick = {},
            onMiniPlayerClick = {},
            onHomeSettingsClick = {},
            onLyricsClick = {},
            onSetShowHomePage = {},
            onSetAnimatedArtistArt = {},
            onSetArtistLogoEnabled = {},
            onSetSignatureApiEnabled = {},
            onSetSignatureApiUrl = {},
            onCheckSignatureApi = { _, _ -> }
        )
    }
}
