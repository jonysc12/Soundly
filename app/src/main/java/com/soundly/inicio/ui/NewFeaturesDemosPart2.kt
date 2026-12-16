package com.soundly.inicio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.data.repository.FontMode
import com.soundly.player.crossmix.CrossmixStyle
import com.soundly.ui.screens.settings.pages.TransitionPicture
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.getTypographyForMode
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiSegmentedBehavior
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.effect.content.MochiBlurCrossfade
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.picker.MochiSeedPalette
import ui.feice.mochi.theme.MochiGlassDefaults
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.PaletteStyle
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val ShowcaseCrossmixStyles = listOf(
    CrossmixStyle.SilkBlend,
    CrossmixStyle.BassSwap,
    CrossmixStyle.ClubIsolator,
    CrossmixStyle.FilterSweep,
)

// =================================================================================================
// PAGE 4: REAL AUDIO LAB (AUTO MIX TRANSITION PICTURE + VOCAL IA MOCHI SLIDER)
// =================================================================================================

@Composable
internal fun AudioLabShowcasePage(
    isActive: Boolean,
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Auto Mix, 1 = Vocal IA
    var selectedCrossmix by remember { mutableStateOf(CrossmixStyle.SilkBlend) }
    var vocalLevel by remember { mutableFloatStateOf(0.20f) }
    val haptics = rememberMochiHaptics()
    val tabs = remember { persistentListOf("Auto Mix", "Vocal IA") }

    SoundlyEditorialPage(
        title = stringResource(R.string.new_feature_advanced_audio),
        subtitle = stringResource(R.string.new_feature_volume_protection),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SoundlyShowcaseCardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    fadeIn(tween(240, easing = FastOutSlowInEasing))
                        .togetherWith(fadeOut(tween(160, easing = FastOutSlowInEasing)))
                },
                label = "audioLabTabSwitch",
            ) { tab ->
                if (tab == 0) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = selectedCrossmix.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Auto Mix DSP",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // Real AutoMixPage TransitionPicture curve engine
                        TransitionPicture(
                            style = selectedCrossmix,
                            animate = isActive,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp),
                        )

                        // Calm 2x2 style selector
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShowcaseCrossmixStyles.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { style ->
                                        val selected = style == selectedCrossmix
                                        val bg by animateColorAsState(
                                            targetValue = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                            animationSpec = tween(200),
                                            label = "mixStyleBg",
                                        )
                                        val fg by animateColorAsState(
                                            targetValue = if (selected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            animationSpec = tween(200),
                                            label = "mixStyleFg",
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .mochiPressDeform(scale = 0.95f)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(bg)
                                                .clickable {
                                                    haptics.tick()
                                                    selectedCrossmix = style
                                                }
                                                .padding(vertical = 10.dp, horizontal = 12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = style.label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = fg,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    VocalStudioPreviewCard(
                        isActive = isActive,
                        vocalLevel = vocalLevel,
                        onVocalLevelChange = { vocalLevel = it },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        MochiSegmentedControl(
            selectedIndex = selectedTab,
            onSelect = { index ->
                haptics.tick()
                selectedTab = index
            },
            items = tabs,
            behavior = remember { MochiSegmentedBehavior(segmentPadding = 8.dp) },
            modifier = Modifier
                .widthIn(max = 260.dp)
                .fillMaxWidth(),
        )
    }
}

@Composable
private fun VocalStudioPreviewCard(
    isActive: Boolean,
    vocalLevel: Float,
    onVocalLevelChange: (Float) -> Unit,
) {
    val transition = if (isActive) rememberInfiniteTransition(label = "vocal_bars") else null
    val phaseState = transition?.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "vocal_phase",
    )
    val smoothVocal by animateFloatAsState(
        targetValue = vocalLevel,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMedium),
        label = "vocalLevel",
    )

    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val surfaceTrack = MaterialTheme.colorScheme.surfaceContainerHigh

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.RecordVoiceOver,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.new_features_vocal_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${(smoothVocal * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // Minimal tonal 2-stem meter matching Soundly's monochrome/primary language
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(surfaceTrack.copy(alpha = 0.65f))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StemRowMeter(
                label = stringResource(R.string.new_features_vocal_label),
                level = smoothVocal,
                phaseState = phaseState,
                color = primary,
                seedOffset = 0.3f,
            )
            StemRowMeter(
                label = stringResource(R.string.new_features_instrumental_label),
                level = 1f,
                phaseState = phaseState,
                color = muted,
                seedOffset = 1.9f,
            )
        }

        MochiSlider(
            value = vocalLevel,
            onValueChange = onVocalLevelChange,
            valueRange = 0f..1f,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StemRowMeter(
    label: String,
    level: Float,
    phaseState: State<Float>?,
    color: Color,
    seedOffset: Float,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(84.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(26.dp),
        ) {
            val phase = phaseState?.value ?: 0f
            val bars = 24
            val gap = 3.dp.toPx()
            val barW = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(2f)
            val tau = (2.0 * PI).toFloat()
            val barColor = color.copy(alpha = 0.25f + 0.75f * level)
            val minH = 3.dp.toPx()
            val corner = CornerRadius(barW / 2f)
            for (i in 0 until bars) {
                val base = 0.32f + 0.68f * (0.5f + 0.5f * sin(phase * tau + i * 0.55f + seedOffset))
                val h = (size.height * (0.14f + 0.86f * base * level)).coerceAtLeast(minH)
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(i * (barW + gap), (size.height - h) / 2f),
                    size = Size(barW, h),
                    cornerRadius = corner,
                )
            }
        }
    }
}

// =================================================================================================
// PAGE 5: REAL LIQUID GLASS MOCHI TAB BAR + MOCHI SEED PALETTE + REAL FONTS
// =================================================================================================

@Composable
internal fun LiquidGlassDesignShowcasePage(
    isActive: Boolean,
) {
    val context = LocalContext.current
    val haptics = rememberMochiHaptics()
    val isDark = LocalIsDarkTheme.current
    val cs = MochiTheme.colorScheme

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var selectedSeed by remember { mutableStateOf<Color?>(null) }
    var selectedFontIndex by remember { mutableIntStateOf(0) }

    val activeAccent by animateColorAsState(
        targetValue = selectedSeed ?: MaterialTheme.colorScheme.primary,
        animationSpec = tween(260),
        label = "glassAccent",
    )

    val homeLabel = stringResource(R.string.nav_home)
    val libraryLabel = stringResource(R.string.nav_library)
    val searchLabel = stringResource(R.string.search_title)

    val tabItems = remember(homeLabel, libraryLabel, searchLabel) {
        persistentListOf(
            MochiTabItem(
                label = homeLabel,
                icon = { tint ->
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = homeLabel,
                        tint = tint,
                        modifier = Modifier.size(21.dp),
                    )
                },
            ),
            MochiTabItem(
                label = libraryLabel,
                icon = { tint ->
                    Icon(
                        imageVector = Icons.Rounded.LibraryMusic,
                        contentDescription = libraryLabel,
                        tint = tint,
                        modifier = Modifier.size(21.dp),
                    )
                },
            ),
            MochiTabItem(
                label = searchLabel,
                icon = { tint ->
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = searchLabel,
                        tint = tint,
                        modifier = Modifier.size(21.dp),
                    )
                },
            ),
        )
    }

    val fontItems = remember { persistentListOf("Soundly", "Nunito", "Sistema") }
    val selectedFontMode = when (selectedFontIndex) {
        0 -> FontMode.SOUNDLY
        1 -> FontMode.NUNITO
        else -> FontMode.SYSTEM
    }

    val stageBg = MaterialTheme.colorScheme.surfaceContainerLow
    val backdrop = rememberMochiBackdrop(background = stageBg)
    val liquidGlassBar = MochiGlassDefaults.Regular

    val driftTransition = if (isActive) rememberInfiniteTransition(label = "glass_backdrop_drift") else null
    val driftProgress = driftTransition?.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(7_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glass_drift",
    )

    SoundlyEditorialPage(
        title = stringResource(R.string.new_feature_liquid_glass_blur),
        subtitle = "${stringResource(R.string.new_feature_dynamic_colors)} · ${stringResource(R.string.new_feature_custom_font)}",
    ) {
        // Real Liquid Glass MochiTabBar over a real mochiBackdropSource stage
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
                .clip(SoundlyShowcaseCardShape)
                .background(stageBg),
        ) {
            // Backdrop content that visibly refracts through the Liquid Glass tab bar
            // Reads driftProgress strictly in draw/graphicsLayer phases -> 0 recompositions/sec.
            val glowColors = remember(activeAccent, isDark) {
                listOf(
                    activeAccent.copy(alpha = if (isDark) 0.28f else 0.22f),
                    Color.Transparent,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .mochiBackdropSource(backdrop),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val shiftPx = (driftProgress?.value ?: 0f) * 34f
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = glowColors,
                                    center = Offset(320f + shiftPx * 3f, 220f),
                                    radius = 520f,
                                ),
                            )
                        },
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer { translationX = (driftProgress?.value ?: 0f) * 34f }
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.carga),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(20.dp)),
                    )
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        activeAccent.copy(alpha = 0.85f),
                                        activeAccent.copy(alpha = 0.42f),
                                    ),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.mono_soundly_logo),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(Color.White.copy(alpha = 0.90f)),
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(92.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = activeAccent,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
            }

            // Real Soundly MochiTabBar with real iOS Liquid Glass material
            MochiTabBar(
                selectedIndex = selectedTabIndex,
                onSelect = { idx ->
                    haptics.tick()
                    selectedTabIndex = idx
                },
                items = tabItems,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                colors = MochiTabBarDefaults.colors(
                    container = if (isDark) cs.surfaceContainerHigh else Color.White,
                    indicator = activeAccent.copy(alpha = if (isDark) 0.28f else 0.18f),
                    selectedContent = activeAccent,
                ),
                behavior = MochiTabBarDefaults.behavior(
                    showLabels = true,
                    selectedLabelOnly = true,
                    gel = 1f,
                    fuseRadius = 0.dp,
                ),
                windowInsets = WindowInsets(0),
                material = liquidGlassBar,
                backdrop = backdrop,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Calm Soundly card combining real MochiSeedPalette + real Font switcher
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SoundlyShowcaseCardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MochiSeedPalette(
                    selected = selectedSeed,
                    onSelect = { seed ->
                        haptics.tick()
                        selectedSeed = seed
                    },
                    style = PaletteStyle.TonalSpot,
                )

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                )

                MochiBlurCrossfade(targetState = selectedFontMode) { mode ->
                    val typo = remember(context, mode) { getTypographyForMode(context, mode) }
                    val modeLabel = when (mode) {
                        FontMode.SOUNDLY -> fontItems[0]
                        FontMode.NUNITO -> fontItems[1]
                        else -> fontItems[2]
                    }
                    Text(
                        text = stringResource(R.string.app_name) + " · " + modeLabel,
                        style = typo.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                MochiSegmentedControl(
                    selectedIndex = selectedFontIndex,
                    onSelect = { idx ->
                        haptics.tick()
                        selectedFontIndex = idx
                    },
                    items = fontItems,
                    behavior = remember { MochiSegmentedBehavior(segmentPadding = 6.dp) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

// =================================================================================================
// PAGE 6: MORE IMPROVEMENTS (AUTHENTIC SOUNDLY GROUPED SETTINGS CARD)
// =================================================================================================

private data class SoundlyFeatureListItem(
    val icon: ImageVector,
    val titleRes: Int,
)

private val MoreFeatureItems = listOf(
    SoundlyFeatureListItem(Icons.Rounded.TouchApp, R.string.new_features_ios_menu_title),
    SoundlyFeatureListItem(Icons.AutoMirrored.Rounded.ViewQuilt, R.string.new_feature_pages_redesign),
    SoundlyFeatureListItem(Icons.Rounded.Widgets, R.string.new_feature_media_widget),
    SoundlyFeatureListItem(Icons.Rounded.AutoGraph, R.string.new_feature_auto_playlists),
    SoundlyFeatureListItem(Icons.Rounded.CastConnected, R.string.new_feature_bt_chromecast),
    SoundlyFeatureListItem(Icons.Rounded.ImportExport, R.string.new_feature_import_export),
    SoundlyFeatureListItem(Icons.Rounded.Share, R.string.new_feature_share_options),
)

@Composable
internal fun MoreFeaturesShowcasePage() {
    SoundlyEditorialPage(
        title = stringResource(R.string.new_features_cat_library_perf),
        subtitle = stringResource(R.string.new_feature_massive_optimization),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SoundlyShowcaseCardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
            ) {
                MoreFeatureItems.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Text(
                            text = stringResource(item.titleRes),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (index < MoreFeatureItems.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 18.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        )
                    }
                }
            }
        }
    }
}
