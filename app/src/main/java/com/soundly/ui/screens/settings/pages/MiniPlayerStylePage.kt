package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.SettingsSuggest
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.data.repository.ArtworkShape
import com.soundly.data.repository.MiniProgressBarType
import com.soundly.data.repository.MiniProgressBarThickness
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.data.repository.NavBarStyle
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.rememberSoundlyBackdrop
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import com.soundly.R
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.rememberArtworkShape
import com.soundly.ui.componentes.MiniPlayer
import com.soundly.ui.componentes.MiniPlayerMetadata
import com.soundly.ui.componentes.MochiSoundlyNavBar
import ui.feice.mochi.effect.glass.mochiBackdropSource

@Composable
fun MiniPlayerStylePage(
    onBack: () -> Unit,
    viewModel: AnimationsViewModel = hiltViewModel()
) {
    val miniArtworkShape by viewModel.miniArtworkShape.collectAsStateWithLifecycle()
    val miniProgressBarType by viewModel.miniProgressBarType.collectAsStateWithLifecycle()
    val miniProgressBarThickness by viewModel.miniProgressBarThickness.collectAsStateWithLifecycle()
    val showMiniPrevious by viewModel.showMiniPrevious.collectAsStateWithLifecycle()
    val swipeToDismiss by viewModel.swipeToDismiss.collectAsStateWithLifecycle()
    val marqueeTextEnabled by viewModel.marqueeTextEnabled.collectAsStateWithLifecycle()
    val navBarStyle by viewModel.navBarStyle.collectAsStateWithLifecycle()
    val miniPlayerStyle by viewModel.miniPlayerStyle.collectAsStateWithLifecycle()
    val vividColors by viewModel.vividColors.collectAsStateWithLifecycle()
    val mochiBlur by viewModel.mochiNavBlurEnabled.collectAsStateWithLifecycle()
    val mochiLiquidGlass by viewModel.mochiNavLiquidGlassEnabled.collectAsStateWithLifecycle()

    MiniPlayerStyleContent(
        miniArtworkShape = miniArtworkShape,
        miniProgressBarType = miniProgressBarType,
        miniProgressBarThickness = miniProgressBarThickness,
        showMiniPrevious = showMiniPrevious,
        swipeToDismiss = swipeToDismiss,
        marqueeTextEnabled = marqueeTextEnabled,
        onBack = onBack,
        onArtworkShapeSelected = viewModel::setMiniArtworkShape,
        onMiniProgressBarTypeSelected = viewModel::setMiniProgressBarType,
        onMiniProgressBarThicknessSelected = viewModel::setMiniProgressBarThickness,
        onShowMiniPreviousChanged = viewModel::setShowMiniPrevious,
        onSwipeToDismissChanged = viewModel::setSwipeToDismiss,
        onMarqueeTextEnabledChanged = viewModel::setMarqueeTextEnabled,
        navBarStyle = navBarStyle,
        miniPlayerStyle = miniPlayerStyle,
        vividColors = vividColors,
        mochiBlur = mochiBlur,
        mochiLiquidGlass = mochiLiquidGlass,
    )
}

@Composable
fun MiniPlayerStyleContent(
    miniArtworkShape: ArtworkShape,
    miniProgressBarType: MiniProgressBarType,
    miniProgressBarThickness: MiniProgressBarThickness,
    showMiniPrevious: Boolean,
    swipeToDismiss: Boolean,
    marqueeTextEnabled: Boolean,
    onBack: () -> Unit,
    onArtworkShapeSelected: (ArtworkShape) -> Unit,
    onMiniProgressBarTypeSelected: (MiniProgressBarType) -> Unit,
    onMiniProgressBarThicknessSelected: (MiniProgressBarThickness) -> Unit,
    onShowMiniPreviousChanged: (Boolean) -> Unit,
    onSwipeToDismissChanged: (Boolean) -> Unit,
    onMarqueeTextEnabledChanged: (Boolean) -> Unit,
    navBarStyle: NavBarStyle = NavBarStyle.DEFAULT,
    miniPlayerStyle: MiniPlayerStyle = MiniPlayerStyle.TINTED,
    vividColors: Boolean = false,
    mochiBlur: Boolean = false,
    mochiLiquidGlass: Boolean = false,
) {
    val isMochi = navBarStyle == NavBarStyle.MOCHI
    SettingsLayout(title = stringResource(R.string.settings_mini_player_title), onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Preview Section
            MiniPlayerPreview(
                artworkShape = miniArtworkShape,
                miniProgressBarType = miniProgressBarType,
                miniProgressBarThickness = miniProgressBarThickness,
                showMiniPrevious = showMiniPrevious,
                swipeToDismiss = swipeToDismiss,
                marqueeTextEnabled = marqueeTextEnabled,
                isMochi = isMochi,
                miniPlayerStyle = miniPlayerStyle,
                vividColors = vividColors,
                mochiBlur = mochiBlur,
                mochiLiquidGlass = mochiLiquidGlass,
            )

            // Options Section
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (!isMochi) {
                    MiniPlayerStyleSettings(
                        miniProgressBarType = miniProgressBarType,
                        onMiniProgressBarTypeSelected = onMiniProgressBarTypeSelected,
                        miniProgressBarThickness = miniProgressBarThickness,
                        onMiniProgressBarThicknessSelected = onMiniProgressBarThicknessSelected,
                        showMiniPrevious = showMiniPrevious,
                        onShowMiniPreviousChanged = onShowMiniPreviousChanged
                    )
                }

                if (!isMochi) {
                    MiniArtworkShapeSelector(
                        selectedShape = miniArtworkShape,
                        onShapeSelected = onArtworkShapeSelected
                    )
                }

                MiniPlayerFunctionalitySettings(
                    swipeToDismiss = swipeToDismiss,
                    onSwipeToDismissChanged = onSwipeToDismissChanged,
                    marqueeTextEnabled = marqueeTextEnabled,
                    onMarqueeTextEnabledChanged = onMarqueeTextEnabledChanged
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun MiniPlayerStyleSettings(
    miniProgressBarType: MiniProgressBarType,
    onMiniProgressBarTypeSelected: (MiniProgressBarType) -> Unit,
    miniProgressBarThickness: MiniProgressBarThickness,
    onMiniProgressBarThicknessSelected: (MiniProgressBarThickness) -> Unit,
    showMiniPrevious: Boolean,
    onShowMiniPreviousChanged: (Boolean) -> Unit
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.settings_style_design_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.settings_progressbar_design_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            val typeLabels = remember {
                MiniProgressBarType.entries.map { it.label.replace(" (Predeterminado)", "") }.toImmutableList()
            }
            MochiSegmentedControl(
                selectedIndex = MiniProgressBarType.entries.indexOf(miniProgressBarType).coerceAtLeast(0),
                onSelect = { index -> onMiniProgressBarTypeSelected(MiniProgressBarType.entries[index]) },
                items = typeLabels,
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedContent(
                targetState = miniProgressBarType == MiniProgressBarType.PLANE,
                transitionSpec = {
                    (expandVertically(animationSpec = tween(400)) + fadeIn())
                        .togetherWith(shrinkVertically(animationSpec = tween(400)) + fadeOut())
                },
                label = "ThicknessSettings"
            ) { showThickness ->
                if (showThickness) {
                    Column(
                        modifier = Modifier
                            .padding(top = 16.dp)
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_progress_thickness_title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 8.dp, start = 4.dp)
                        )
                        val normalThickness = stringResource(R.string.mini_thickness_normal)
                        val mediumThickness = stringResource(R.string.mini_thickness_medium)
                        val boldThickness = stringResource(R.string.mini_thickness_bold)
                        val thicknessLabels = remember(normalThickness, mediumThickness, boldThickness) {
                            persistentListOf(normalThickness, mediumThickness, boldThickness)
                        }
                        MochiSegmentedControl(
                            selectedIndex = MiniProgressBarThickness.entries.indexOf(miniProgressBarThickness).coerceAtLeast(0),
                            onSelect = { index -> onMiniProgressBarThicknessSelected(MiniProgressBarThickness.entries[index]) },
                            items = thicknessLabels,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            ListItem(
                leadingContent = { Icon(Icons.Rounded.SkipPrevious, null, tint = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(stringResource(R.string.settings_show_previous_title)) },
                supportingContent = { Text(stringResource(R.string.settings_show_previous_desc)) },
                trailingContent = {
                    MochiSwitch(
                        checked = showMiniPrevious,
                        onCheckedChange = onShowMiniPreviousChanged
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onShowMiniPreviousChanged(!showMiniPrevious) }
            )
        }
    }
}

@Composable
private fun MiniPlayerFunctionalitySettings(
    swipeToDismiss: Boolean,
    onSwipeToDismissChanged: (Boolean) -> Unit,
    marqueeTextEnabled: Boolean,
    onMarqueeTextEnabledChanged: (Boolean) -> Unit
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = stringResource(R.string.settings_functionality_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            ListItem(
                leadingContent = { Icon(Icons.Rounded.SwipeRight, null, tint = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(stringResource(R.string.settings_swipe_to_dismiss_title)) },
                supportingContent = { Text(stringResource(R.string.settings_swipe_to_dismiss_desc)) },
                trailingContent = {
                    MochiSwitch(
                        checked = swipeToDismiss,
                        onCheckedChange = onSwipeToDismissChanged
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onSwipeToDismissChanged(!swipeToDismiss) }
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ListItem(
                leadingContent = { Icon(Icons.Rounded.TextRotationNone, null, tint = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(stringResource(R.string.settings_marquee_title)) },
                supportingContent = { Text(stringResource(R.string.settings_marquee_desc)) },
                trailingContent = {
                    MochiSwitch(
                        checked = marqueeTextEnabled,
                        onCheckedChange = onMarqueeTextEnabledChanged
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onMarqueeTextEnabledChanged(!marqueeTextEnabled) }
            )
        }
    }
}

@Composable
private fun MiniArtworkShapeSelector(
    selectedShape: ArtworkShape,
    onShapeSelected: (ArtworkShape) -> Unit
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.settings_artwork_shape_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val shapes = ArtworkShape.entries
                val chunks = shapes.chunked(3)
                chunks.forEach { rowShapes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowShapes.forEach { shape ->
                            MiniShapeItem(
                                shapeType = shape,
                                isSelected = shape == selectedShape,
                                onClick = { onShapeSelected(shape) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowShapes.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniShapeItem(
    shapeType: ArtworkShape,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = rememberArtworkShape(shapeType)
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.05f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "scale"
    )

    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    val contentColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor,
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .height(100.dp)
            .mochiPressDeform(scale = 0.96f)
            .mochiBounce(isSelected)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        tonalElevation = if (isSelected) 4.dp else 0.dp
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val primaryColor = MaterialTheme.colorScheme.primary
            val tertiaryColor = MaterialTheme.colorScheme.tertiary
            val selectedBrush = remember(primaryColor, tertiaryColor) {
                Brush.linearGradient(colors = listOf(primaryColor, tertiaryColor))
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(shape)
                    .then(
                        if (isSelected) Modifier.background(brush = selectedBrush)
                        else Modifier.background(contentColor)
                    )
            )
            Spacer(modifier = Modifier.height(8.dp))
            val shapeLabel = when(shapeType) {
                ArtworkShape.DEFAULT -> stringResource(R.string.shape_default)
                ArtworkShape.CIRCLE -> stringResource(R.string.shape_circle)
                ArtworkShape.SQUARE -> stringResource(R.string.shape_square)
                ArtworkShape.ARCH -> stringResource(R.string.shape_arch)
                ArtworkShape.PILL -> stringResource(R.string.shape_pill)
                ArtworkShape.ARROW -> stringResource(R.string.shape_arrow)
                ArtworkShape.PENTAGON -> stringResource(R.string.shape_pentagon)
                ArtworkShape.COOKIE_4 -> stringResource(R.string.shape_cookie_4)
                ArtworkShape.COOKIE_6 -> stringResource(R.string.shape_cookie_6)
                ArtworkShape.COOKIE_7 -> stringResource(R.string.shape_cookie_7)
                ArtworkShape.CLOVER_4 -> stringResource(R.string.shape_clover_4)
            }
            Text(
                text = shapeLabel,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun MiniPlayerPreview(
    artworkShape: ArtworkShape,
    miniProgressBarType: MiniProgressBarType = MiniProgressBarType.WAVE,
    miniProgressBarThickness: MiniProgressBarThickness = MiniProgressBarThickness.NORMAL,
    showMiniPrevious: Boolean = false,
    swipeToDismiss: Boolean = true,
    marqueeTextEnabled: Boolean = false,
    isMochi: Boolean,
    miniPlayerStyle: MiniPlayerStyle,
    vividColors: Boolean,
    mochiBlur: Boolean,
    mochiLiquidGlass: Boolean,
) {
    var isDismissed by remember(isMochi, swipeToDismiss) { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    val visualEffects = LocalVisualEffects.current
    val surface = MaterialTheme.colorScheme.surface
    val blurWanted = visualEffects?.isBlurActive ?: ((isMochi && mochiBlur) || (!isMochi && miniPlayerStyle == MiniPlayerStyle.BLUR))
    val glassOrBlurWanted = if (isMochi) {
        blurWanted || (visualEffects?.mochiGlass != null) || mochiLiquidGlass
    } else {
        blurWanted
    }
    val mochiBackdrop = rememberSoundlyBackdrop(
        background = surface,
        enabled = glassOrBlurWanted,
    )
    val songName = stringResource(if (marqueeTextEnabled) R.string.mini_preview_long_song else R.string.player_preview_song)
    val artistName = stringResource(R.string.player_preview_artist)
    val metadata = remember(songName, artistName, isPlaying) {
        MiniPlayerMetadata(
            songName = songName,
            artistName = artistName,
            isPlaying = isPlaying,
            artwork = R.drawable.carga,
        )
    }
    
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_preview_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .height(184.dp)
                .background(surface),
            contentAlignment = Alignment.Center
        ) {
            MiniPlayerPreviewBackdrop(
                modifier = Modifier
                    .matchParentSize()
                    .mochiBackdropSource(mochiBackdrop),
            )
            if (isMochi) {
                MochiSoundlyNavBar(
                    pagerState = rememberPagerState { 2 },
                    miniPlayerMetadata = metadata,
                    onPlayPause = { isPlaying = !isPlaying },
                    onMiniPlayerClick = {},
                    showMini = !isDismissed,
                    mochiNavBlurEnabled = mochiBlur,
                    mochiNavLiquidGlassEnabled = mochiLiquidGlass,
                    mochiBackdrop = mochiBackdrop,
                    swipeToDismiss = swipeToDismiss,
                    onDismiss = { isDismissed = true },
                    marqueeTextEnabled = marqueeTextEnabled,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                )
            } else if (!isDismissed) {
                MiniPlayer(
                    metadata = metadata,
                    progress = { 0.4f },
                    onPlayPauseClick = { isPlaying = !isPlaying },
                    artworkShape = artworkShape,
                    accentColor = Color(0xFF527FF1),
                    miniPlayerStyle = miniPlayerStyle,
                    miniProgressBarType = miniProgressBarType,
                    miniProgressBarThickness = miniProgressBarThickness,
                    showPrevious = showMiniPrevious,
                    swipeToDismiss = swipeToDismiss,
                    marqueeTextEnabled = marqueeTextEnabled,
                    vividColors = vividColors,
                    mochiBackdrop = mochiBackdrop,
                    onDismiss = { isDismissed = true },
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            if (isDismissed) {
                MochiButton(
                    onClick = { isDismissed = false },
                    style = MochiButtonStyle.Tonal,
                ) {
                    Text(stringResource(R.string.settings_mini_player_closed_preview))
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerPreviewBackdrop(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val cardShape = RoundedCornerShape(18.dp)
    val cards = remember(scheme) {
        listOf(
            PreviewShelfCard(-0.04f, -0.22f, 0.44f, -8f, scheme.primaryContainer, scheme.primary),
            PreviewShelfCard(0.42f, -0.34f, 0.4f, 7f, scheme.tertiaryContainer, scheme.tertiary),
            PreviewShelfCard(0.58f, 0.28f, 0.46f, -6f, scheme.secondaryContainer, scheme.secondary),
            PreviewShelfCard(0.02f, 0.46f, 0.38f, 5f, scheme.surfaceContainerHighest, scheme.primary),
        )
    }
    val backdropBrush = remember(scheme) {
        Brush.linearGradient(listOf(scheme.surfaceContainerLow, scheme.surfaceContainerHigh))
    }
    BoxWithConstraints(modifier = modifier) {
        Box(
            Modifier
                .matchParentSize()
                .background(backdropBrush)
        )
        cards.forEach { card ->
            Column(
                modifier = Modifier
                    .offset(x = maxWidth * card.x, y = maxHeight * card.y)
                    .width(maxWidth * card.width)
                    .graphicsLayer { rotationZ = card.rotation }
                    .shadow(
                        elevation = 8.dp,
                        shape = cardShape,
                        ambientColor = card.accent.copy(alpha = 0.16f),
                        spotColor = card.accent.copy(alpha = 0.2f),
                    )
                    .clip(cardShape)
                    .background(card.container)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    card.accent.copy(alpha = 0.62f),
                                    card.accent.copy(alpha = 0.16f),
                                )
                            )
                        ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(card.accent.copy(alpha = 0.42f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.4f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(scheme.onSurface.copy(alpha = 0.16f)),
                )
            }
        }
    }
}

private data class PreviewShelfCard(
    val x: Float,
    val y: Float,
    val width: Float,
    val rotation: Float,
    val container: Color,
    val accent: Color,
)

@Preview(showBackground = true)
@Composable
fun MiniPlayerStylePagePreview() {
    SoundlyTheme {
        MiniPlayerStyleContent(
            miniArtworkShape = ArtworkShape.DEFAULT,
            miniProgressBarType = MiniProgressBarType.WAVE,
            miniProgressBarThickness = MiniProgressBarThickness.NORMAL,
            showMiniPrevious = true,
            swipeToDismiss = true,
            marqueeTextEnabled = false,
            onBack = {},
            onArtworkShapeSelected = {},
            onMiniProgressBarTypeSelected = {},
            onMiniProgressBarThicknessSelected = {},
            onShowMiniPreviousChanged = {},
            onSwipeToDismissChanged = {},
            onMarqueeTextEnabledChanged = {}
        )
    }
}

@Preview(showBackground = true, name = "Mochi Liquid Glass")
@Composable
private fun MochiMiniPlayerStylePreview() {
    SoundlyTheme {
        MiniPlayerPreview(
            artworkShape = ArtworkShape.DEFAULT,
            isMochi = true,
            miniPlayerStyle = MiniPlayerStyle.TINTED,
            vividColors = false,
            mochiBlur = false,
            mochiLiquidGlass = true,
        )
    }
}
