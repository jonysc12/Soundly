package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.soundly.R
import com.soundly.data.repository.FontMode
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
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.shape.MochiCapsule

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
    val visualEffectsBadge = when (resolvedVisualEffects?.effectiveMode) {
        VisualRenderMode.LIQUID_GLASS -> stringResource(R.string.visual_effects_preview_badge_liquid)
        VisualRenderMode.FROSTED_GLASS -> stringResource(R.string.visual_effects_preview_badge_frosted)
        else -> null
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
        visualEffectsBadge = visualEffectsBadge,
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
    visualEffectsBadge: String? = null,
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
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.settings_interface_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_interface_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Universal Section
        InterfaceGroupHeader(stringResource(R.string.interface_section_universal))

        InterfaceHeroCard(
            title = stringResource(R.string.interface_theme_title),
            description = themeDescription,
            icon = themeIcon,
            onClick = onThemeClick
        )

        InterfaceHeroCard(
            title = stringResource(R.string.visual_effects_title),
            description = visualEffectsSummary.ifBlank { stringResource(R.string.visual_effects_card_desc) },
            icon = Icons.Rounded.BlurOn,
            badgeText = visualEffectsBadge,
            onClick = onVisualEffectsClick
        )

        val showFeatureInDevelopment = LocalFeatureInDevelopmentSheet.current
        val dynamicIslandTitle = stringResource(R.string.dynamic_island_title)
        InterfaceHeroCard(
            title = dynamicIslandTitle,
            description = stringResource(R.string.dynamic_island_interface_desc),
            icon = Icons.Rounded.AutoAwesome,
            visuallyEnabled = false,
            badgeText = stringResource(R.string.feature_in_development_badge),
            onClick = {
                showFeatureInDevelopment(
                    FeatureInDevelopmentRequest(
                        featureName = dynamicIslandTitle,
                        icon = Icons.Rounded.AutoAwesome,
                    )
                )
            }
        )

        // Estilo de Barra de Navegación (Predeterminado vs Mochi)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ViewCarousel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.interface_navbar_style_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.interface_navbar_style_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                MochiSegmentedControl(
                    items = kotlinx.collections.immutable.persistentListOf(
                        stringResource(R.string.interface_navbar_default),
                        stringResource(R.string.interface_navbar_mochi)
                    ),
                    selectedIndex = navBarStyle.ordinal,
                    onSelect = { idx ->
                        onSetNavBarStyle(NavBarStyle.entries[idx])
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                AnimatedVisibility(visible = navBarStyle == NavBarStyle.DEFAULT) {
                    Column {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = stringResource(R.string.interface_soundly_mini_blur_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = stringResource(R.string.interface_soundly_mini_blur_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MochiSwitch(
                                checked = soundlyMiniPlayerBlur,
                                onCheckedChange = onSetSoundlyMiniPlayerBlur,
                            )
                        }
                    }
                }
                AnimatedVisibility(visible = navBarStyle == NavBarStyle.MOCHI) {
                    Column {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onVisualEffectsClick)
                                .padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = stringResource(R.string.nav_bar_visual_effects_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = visualEffectsSummary.ifBlank { stringResource(R.string.nav_bar_visual_effects_desc) },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Home Section
        InterfaceGroupHeader(stringResource(R.string.interface_section_home))

        InterfaceTransformingCard(
            title = stringResource(R.string.interface_enable_home_title),
            description = stringResource(R.string.interface_enable_home_desc),
            icon = Icons.Rounded.Home,
            checked = showHomePage,
            onCheckedChange = { onSetShowHomePage(it) }
        ) {
            InterfaceHeroCard(
                title = stringResource(R.string.interface_customize_home_title),
                description = stringResource(R.string.interface_customize_home_desc),
                icon = Icons.Rounded.DashboardCustomize,
                onClick = onHomeSettingsClick,
                paddingHorizontal = 0.dp,
                paddingVertical = 8.dp,
                backgroundColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            )
        }

        InterfaceSwitchCard(
            title = stringResource(R.string.home_settings_legacy_albums_title),
            description = stringResource(R.string.home_settings_legacy_albums_desc),
            icon = Icons.Rounded.History,
            checked = useLegacyAlbumDesigns,
            onCheckedChange = onSetUseLegacyAlbumDesigns
        )

        Spacer(modifier = Modifier.height(32.dp))

        // Player Section
        InterfaceGroupHeader(stringResource(R.string.interface_section_player))

        InterfaceHeroCard(
            title = stringResource(R.string.interface_player_title),
            description = stringResource(R.string.interface_player_desc),
            icon = Icons.Rounded.PlayCircle,
            onClick = onPlayerClick
        )

        InterfaceHeroCard(
            title = stringResource(R.string.interface_mini_player_title),
            description = stringResource(R.string.interface_mini_player_desc),
            icon = Icons.Rounded.PictureInPicture,
            onClick = onMiniPlayerClick
        )

        InterfaceHeroCard(
            title = stringResource(R.string.interface_lyrics_title),
            description = stringResource(R.string.interface_lyrics_desc),
            icon = Icons.Rounded.Lyrics,
            onClick = onLyricsClick
        )

        Spacer(modifier = Modifier.height(32.dp))

        // Artist Section
        InterfaceGroupHeader(stringResource(R.string.interface_section_artist))

        InterfaceSwitchCard(
            title = stringResource(R.string.interface_artist_animated_title),
            description = stringResource(R.string.interface_artist_animated_desc),
            icon = Icons.Rounded.Movie,
            checked = animatedArtistArt,
            onCheckedChange = { onSetAnimatedArtistArt(it) }
        )

        InterfaceSwitchCard(
            title = stringResource(R.string.interface_artist_logo_title),
            description = stringResource(R.string.interface_artist_logo_desc),
            icon = Icons.Rounded.Draw,
            checked = artistLogoEnabled,
            onCheckedChange = { onSetArtistLogoEnabled(it) }
        )

        InterfaceTransformingCard(
            title = stringResource(R.string.interface_signature_title),
            description = stringResource(R.string.interface_signature_desc),
            icon = Icons.Rounded.Gesture,
            checked = signatureApiEnabled,
            onCheckedChange = { onSetSignatureApiEnabled(it) }
        ) {
            SignatureApiField(
                url = signatureApiUrl,
                onUrlChange = onSetSignatureApiUrl,
                onCheck = onCheckSignatureApi
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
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

    Column(modifier = Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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

@Composable
private fun InterfaceGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp)
    )
}

@Composable
private fun InterfaceHeroCard(
    title: String,
    description: String,
    icon: ImageVector,
    onClick: () -> Unit,
    paddingHorizontal: androidx.compose.ui.unit.Dp = 20.dp,
    paddingVertical: androidx.compose.ui.unit.Dp = 6.dp,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
    visuallyEnabled: Boolean = true,
    badgeText: String? = null,
) {
    val cardBg = if (visuallyEnabled) backgroundColor else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.42f)
    val contentAlpha = if (visuallyEnabled) 1f else 0.48f
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = paddingHorizontal, vertical = paddingVertical)
            .mochiPressDeform(scale = 0.97f),
        shape = RoundedCornerShape(28.dp),
        color = cardBg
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
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (visuallyEnabled) 1f else 0.6f))
                    .graphicsLayer { alpha = contentAlpha },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = contentAlpha }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (badgeText != null) {
                        Surface(
                            shape = MochiCapsule,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (visuallyEnabled) 0.5f else 0.25f)
            )
        }
    }
}

@Composable
private fun InterfaceSwitchCard(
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
private fun InterfaceTransformingCard(
    title: String,
    description: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)

    Surface(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(24.dp),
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
                content()
            }
        }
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
