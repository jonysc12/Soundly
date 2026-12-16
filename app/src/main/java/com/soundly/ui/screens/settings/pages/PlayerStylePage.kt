package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import com.soundly.R
import com.soundly.data.repository.ArtworkShape
import com.soundly.data.repository.PlayerType
import com.soundly.data.repository.ProgressBarType
import com.soundly.ui.componentes.PlayerStylePreview
import com.soundly.ui.componentes.CurrentLyricStrip
import com.soundly.ui.componentes.previewLyricPlayerState
import com.soundly.ui.screens.settings.SettingsLayout
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSliderDefaults
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.MochiCounterText
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import kotlinx.collections.immutable.persistentListOf

import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.rememberArtworkShape
import ir.mahozad.multiplatform.wavyslider.WaveDirection
import com.soundly.ui.componentes.SoundlyWavySlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi

@Composable
fun PlayerStylePage(
    onBack: () -> Unit,
    viewModel: AnimationsViewModel = hiltViewModel()
) {
    val progressBarType by viewModel.progressBarType.collectAsStateWithLifecycle()
    val showThumb by viewModel.showThumb.collectAsStateWithLifecycle()
    val thickness by viewModel.progressBarThickness.collectAsStateWithLifecycle()
    val artworkShape by viewModel.artworkShape.collectAsStateWithLifecycle()
    val textAlignCentered by viewModel.textAlignCentered.collectAsStateWithLifecycle()
    val marqueeTextEnabled by viewModel.marqueeTextEnabled.collectAsStateWithLifecycle()
    val carouselEnabled by viewModel.carouselEnabled.collectAsStateWithLifecycle()
    val showLyricsPreview by viewModel.showPlayerLyricsPreview.collectAsStateWithLifecycle()
    val fullBleedArtwork by viewModel.modernFullBleedArtwork.collectAsStateWithLifecycle()
    val playerType by viewModel.playerType.collectAsStateWithLifecycle()
    val videoAllowed by viewModel.playerVideoAllowed.collectAsStateWithLifecycle()

    PlayerStyleContent(
        progressBarType = progressBarType,
        showThumb = showThumb,
        thickness = thickness,
        artworkShape = artworkShape,
        textAlignCentered = textAlignCentered,
        marqueeTextEnabled = marqueeTextEnabled,
        carouselEnabled = carouselEnabled,
        showLyricsPreview = showLyricsPreview,
        fullBleedArtwork = fullBleedArtwork,
        playerType = playerType,
        videoAllowed = videoAllowed,
        onBack = onBack,
        onTypeSelected = viewModel::setProgressBarType,
        onShowThumbChanged = viewModel::setShowThumb,
        onThicknessChanged = viewModel::setProgressBarThickness,
        onArtworkShapeSelected = viewModel::setArtworkShape,
        onTextAlignCenteredChanged = viewModel::setTextAlignCentered,
        onMarqueeTextEnabledChanged = viewModel::setMarqueeTextEnabled,
        onCarouselEnabledChanged = viewModel::setCarouselEnabled,
        onShowLyricsPreviewChanged = viewModel::setShowPlayerLyricsPreview,
        onFullBleedArtworkChanged = viewModel::setModernFullBleedArtwork,
    )
}

@Composable
fun PlayerStyleContent(
    progressBarType: ProgressBarType,
    showThumb: Boolean,
    thickness: Float,
    artworkShape: ArtworkShape,
    textAlignCentered: Boolean,
    marqueeTextEnabled: Boolean,
    carouselEnabled: Boolean,
    playerType: PlayerType,
    onBack: () -> Unit,
    onTypeSelected: (ProgressBarType) -> Unit,
    onShowThumbChanged: (Boolean) -> Unit,
    onThicknessChanged: (Float) -> Unit,
    onArtworkShapeSelected: (ArtworkShape) -> Unit,
    onTextAlignCenteredChanged: (Boolean) -> Unit,
    onMarqueeTextEnabledChanged: (Boolean) -> Unit,
    onCarouselEnabledChanged: (Boolean) -> Unit,
    showLyricsPreview: Boolean = true,
    onShowLyricsPreviewChanged: (Boolean) -> Unit = {},
    fullBleedArtwork: Boolean = true,
    onFullBleedArtworkChanged: (Boolean) -> Unit = {},
    videoAllowed: Boolean = true,
) {
    val isModern = playerType == PlayerType.MODERN

    SettingsLayout(title = stringResource(R.string.settings_style_design_title), onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Preview Section
            PlayerPreview(
                progressBarType = progressBarType,
                showThumb = showThumb,
                thickness = thickness,
                artworkShape = artworkShape,
                textAlignCentered = textAlignCentered,
                marqueeTextEnabled = marqueeTextEnabled,
                showLyricsPreview = showLyricsPreview,
                fullBleedArtwork = fullBleedArtwork,
                playerType = playerType,
                videoAllowed = videoAllowed,
            )

            // Options Section
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                if (playerType == PlayerType.CLASSIC) {
                    ProgressBarSelector(
                        selectedType = progressBarType,
                        onTypeSelected = onTypeSelected,
                        showThumb = showThumb,
                        onShowThumbChanged = onShowThumbChanged,
                        thickness = thickness,
                        onThicknessChanged = onThicknessChanged,
                        isModern = isModern
                    )
                }

                if (playerType == PlayerType.CLASSIC) {
                    ArtworkShapeSelector(
                        selectedShape = artworkShape,
                        onShapeSelected = onArtworkShapeSelected
                    )
                }

                PlayerFunctionalitySettings(
                    textAlignCentered = textAlignCentered,
                    onTextAlignCenteredChanged = onTextAlignCenteredChanged,
                    marqueeTextEnabled = marqueeTextEnabled,
                    onMarqueeTextEnabledChanged = onMarqueeTextEnabledChanged,
                    carouselEnabled = carouselEnabled,
                    onCarouselEnabledChanged = onCarouselEnabledChanged,
                    showCarousel = playerType == PlayerType.CLASSIC,
                    showLyricsPreviewOption = true,
                    showLyricsPreview = showLyricsPreview,
                    onShowLyricsPreviewChanged = onShowLyricsPreviewChanged,
                    fullBleedArtwork = fullBleedArtwork,
                    onFullBleedArtworkChanged = onFullBleedArtworkChanged,
                    isModern = isModern
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun PlayerFunctionalitySettings(
    textAlignCentered: Boolean,
    onTextAlignCenteredChanged: (Boolean) -> Unit,
    marqueeTextEnabled: Boolean,
    onMarqueeTextEnabledChanged: (Boolean) -> Unit,
    carouselEnabled: Boolean,
    onCarouselEnabledChanged: (Boolean) -> Unit,
    isModern: Boolean = false,
    showCarousel: Boolean = true,
    showLyricsPreviewOption: Boolean = false,
    showLyricsPreview: Boolean = true,
    onShowLyricsPreviewChanged: (Boolean) -> Unit = {},
    fullBleedArtwork: Boolean = true,
    onFullBleedArtworkChanged: (Boolean) -> Unit = {},
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            if (isModern) {
                ListItem(
                    leadingContent = {
                        Icon(Icons.Rounded.Fullscreen, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text(stringResource(R.string.settings_full_bleed_artwork_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_full_bleed_artwork_desc)) },
                    trailingContent = {
                        MochiSwitch(
                            checked = fullBleedArtwork,
                            onCheckedChange = onFullBleedArtworkChanged
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onFullBleedArtworkChanged(!fullBleedArtwork) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }

            if (!isModern) {
                ListItem(
                    leadingContent = {
                        Icon(Icons.Rounded.FormatAlignCenter, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text(stringResource(R.string.settings_center_text_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_center_text_desc)) },
                    trailingContent = {
                        MochiSwitch(
                            checked = textAlignCentered,
                            onCheckedChange = onTextAlignCenteredChanged
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onTextAlignCenteredChanged(!textAlignCentered) }
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }

            ListItem(
                leadingContent = {
                    Icon(Icons.Rounded.TextRotationNone, null, tint = MaterialTheme.colorScheme.primary)
                },
                headlineContent = { Text(stringResource(R.string.settings_marquee_title)) },
                supportingContent = { Text(stringResource(R.string.settings_marquee_desc_player)) },
                trailingContent = {
                    MochiSwitch(
                        checked = marqueeTextEnabled,
                        onCheckedChange = onMarqueeTextEnabledChanged
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onMarqueeTextEnabledChanged(!marqueeTextEnabled) }
            )

            if (showCarousel) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ListItem(
                    leadingContent = {
                        Icon(Icons.Rounded.ViewCarousel, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text(stringResource(R.string.settings_carousel_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_carousel_desc)) },
                    trailingContent = {
                        MochiSwitch(
                            checked = carouselEnabled,
                            onCheckedChange = onCarouselEnabledChanged
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onCarouselEnabledChanged(!carouselEnabled) }
                )
            }

            if (showLyricsPreviewOption) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                ListItem(
                    leadingContent = {
                        Icon(Icons.Rounded.Lyrics, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text(stringResource(R.string.settings_show_lyrics_preview_title)) },
                    supportingContent = { Text(stringResource(R.string.settings_show_lyrics_preview_desc)) },
                    trailingContent = {
                        MochiSwitch(
                            checked = showLyricsPreview,
                            onCheckedChange = onShowLyricsPreviewChanged
                        )
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { onShowLyricsPreviewChanged(!showLyricsPreview) }
                )
            }
        }
    }
}


@Composable
private fun PlayerPreview(
    progressBarType: ProgressBarType,
    showThumb: Boolean,
    thickness: Float,
    artworkShape: ArtworkShape,
    textAlignCentered: Boolean,
    marqueeTextEnabled: Boolean,
    showLyricsPreview: Boolean,
    fullBleedArtwork: Boolean,
    playerType: PlayerType,
    videoAllowed: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_player_preview_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (playerType != PlayerType.CLASSIC) 44.dp else 64.dp),
            contentAlignment = Alignment.Center
        ) {
            if (playerType != PlayerType.CLASSIC) {
                PlayerStylePreview(
                    videoAllowed = videoAllowed,
                    vinyl = playerType == PlayerType.VINYL,
                    fullBleedArtwork = fullBleedArtwork,
                    progressBarType = progressBarType,
                    showThumb = showThumb,
                    thickness = thickness,
                    textAlignCentered = textAlignCentered,
                    marqueeTextEnabled = marqueeTextEnabled,
                    showLyricsPreview = showLyricsPreview,
                    modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)),
                )
            } else {
                ClassicPlayerSkeleton(
                    progressBarType = progressBarType,
                    showThumb = showThumb,
                    thickness = thickness,
                    artworkShape = artworkShape,
                    textAlignCentered = textAlignCentered,
                    showLyricsPreview = showLyricsPreview,
                )
            }
        }
    }
}

@Composable
private fun ClassicPlayerSkeleton(
    progressBarType: ProgressBarType,
    showThumb: Boolean,
    thickness: Float,
    artworkShape: ArtworkShape,
    textAlignCentered: Boolean,
    showLyricsPreview: Boolean = true,
) {
    val bgColor = MaterialTheme.colorScheme.surface
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val onColor = MaterialTheme.colorScheme.onSurface
    val subColor = MaterialTheme.colorScheme.onSurfaceVariant
    val buttonSurface = MaterialTheme.colorScheme.surfaceContainerHigh
    val currentArtworkShape = rememberArtworkShape(artworkShape)

    Column(
        modifier = Modifier
            .width(280.dp)
            .clip(RoundedCornerShape(32.dp))
            .background(bgColor)
            .padding(
                top = 56.dp,
                bottom = 32.dp,
                start = 8.dp,
                end = 8.dp
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ){
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.KeyboardArrowDown, null, tint = subColor, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.player_header_playing), style = MaterialTheme.typography.labelSmall, color = subColor, fontSize = 7.sp, letterSpacing = 1.sp)
            Icon(Icons.Default.MoreVert, null, tint = subColor, modifier = Modifier.size(20.dp))
        }

        // Artwork
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp)
                .aspectRatio(1f)
                .clip(currentArtworkShape)
                .background(surfaceColor),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.carga),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        
        // Info
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalAlignment = if (textAlignCentered) Alignment.CenterHorizontally else Alignment.Start
        ) {
            Text(
                text = "Song Title",
                style = MaterialTheme.typography.bodyMedium,
                color = onColor,
                fontWeight = FontWeight.Bold,
                textAlign = if (textAlignCentered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Artist Name",
                style = MaterialTheme.typography.bodySmall,
                color = subColor,
                textAlign = if (textAlignCentered) TextAlign.Center else TextAlign.Start,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showLyricsPreview) {
            val lyric = stringResource(R.string.player_preview_lyric)
            val previewState = remember(lyric) { previewLyricPlayerState(lyric) }
            CurrentLyricStrip(
                state = previewState,
                playheadMs = previewState.positionMs,
                isPlaying = false,
                trackKey = previewState.currentSongId,
                onClick = {},
                preview = true,
                compact = true,
                color = onColor,
                centerWhenFits = textAlignCentered,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 26.dp),
            )
        }

        // Progress Section
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            if (progressBarType == ProgressBarType.DEFAULT) {
                MochiSlider(
                    value = 0.4f,
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth().height(24.dp),
                    colors = MochiSliderDefaults.colors(
                        activeTrack = onColor,
                        inactiveTrack = onColor.copy(alpha = 0.25f),
                        thumb = onColor,
                    )
                )
            } else {
                SoundlyWavySlider(
                    value = 0.4f,
                    onValueChange = {},
                    modifier = Modifier.fillMaxWidth().height(24.dp),
                    activeColor = onColor,
                    inactiveColor = onColor.copy(alpha = 0.25f),
                    thumbColor = onColor,
                    showThumb = showThumb,
                    isWave = progressBarType == ProgressBarType.WAVE,
                    waveHeight = 7.dp,
                    waveLength = 32.dp,
                    waveThickness = (thickness * 0.85f).dp,
                    trackThickness = (thickness * 0.85f).dp
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp), 
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("1:24", style = MaterialTheme.typography.labelSmall, color = subColor, fontSize = 8.sp)
                Text("3:45", style = MaterialTheme.typography.labelSmall, color = subColor, fontSize = 8.sp)
            }
        }

        // Main Controls Row
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.SkipPrevious, null, tint = onColor, modifier = Modifier.size(28.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = buttonSurface, modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = onColor, modifier = Modifier.size(24.dp))
                }
            }
            Icon(Icons.Rounded.SkipNext, null, tint = onColor, modifier = Modifier.size(28.dp))
        }

        // SECONDARY CONTROLS (Pill style)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(onColor.copy(alpha = 0.10f))
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier.size(width = 40.dp, height = 28.dp).clip(RoundedCornerShape(topStart = 14.dp, bottomStart = 14.dp, topEnd = 6.dp, bottomEnd = 6.dp)).background(onColor.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Shuffle, null, tint = onColor.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                }
                Box(
                    modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(onColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Favorite, null, tint = onColor, modifier = Modifier.size(14.dp))
                }
                Box(
                    modifier = Modifier.size(width = 40.dp, height = 28.dp).clip(RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 14.dp, bottomEnd = 14.dp)).background(onColor.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Repeat, null, tint = onColor.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressBarSelector(
    selectedType: ProgressBarType,
    onTypeSelected: (ProgressBarType) -> Unit,
    showThumb: Boolean,
    onShowThumbChanged: (Boolean) -> Unit,
    thickness: Float,
    onThicknessChanged: (Float) -> Unit,
    isModern: Boolean = false
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.settings_progressbar_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            
            Spacer(modifier = Modifier.height(16.dp))

            val defaultPbLabel = stringResource(R.string.pb_type_default).split(" ")[0]
            val wavePbLabel = stringResource(R.string.pb_type_wave).split(" ")[0]
            val planePbLabel = stringResource(R.string.pb_type_plane).split(" ")[0]
            val progressBarLabels = remember(defaultPbLabel, wavePbLabel, planePbLabel) {
                persistentListOf(defaultPbLabel, wavePbLabel, planePbLabel)
            }
            MochiSegmentedControl(
                selectedIndex = ProgressBarType.entries.indexOf(selectedType).coerceAtLeast(0),
                onSelect = { index -> onTypeSelected(ProgressBarType.entries[index]) },
                items = progressBarLabels,
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedContent(
                targetState = selectedType != ProgressBarType.DEFAULT,
                transitionSpec = {
                    (expandVertically(animationSpec = tween(400)) + fadeIn())
                        .togetherWith(shrinkVertically(animationSpec = tween(400)) + fadeOut())
                },
                label = "ProgressBarSettings"
            ) { hasSubSettings ->
                if (hasSubSettings) {
                    Column(modifier = Modifier.padding(top = 16.dp)) {
                        // Show Thumb option (disabled if Modern + Plane as it's forced off)
                        val isThumbDisabled = isModern && selectedType == ProgressBarType.PLANE
                        
                        ListItem(
                            headlineContent = { 
                                Text(
                                    text = stringResource(R.string.settings_show_thumb_title),
                                    color = if (isThumbDisabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else Color.Unspecified
                                ) 
                            },
                            supportingContent = { 
                                Text(
                                    text = if (isThumbDisabled) "No disponible en estilo Moderno + Plano" else stringResource(R.string.settings_show_thumb_desc),
                                    color = if (isThumbDisabled) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else Color.Unspecified
                                ) 
                            },
                            trailingContent = {
                                MochiSwitch(
                                    checked = if (isThumbDisabled) false else showThumb,
                                    onCheckedChange = if (isThumbDisabled) null else onShowThumbChanged,
                                    enabled = !isThumbDisabled
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = if (isThumbDisabled) Modifier else Modifier.clickable { onShowThumbChanged(!showThumb) }
                        )

                        // Hide thickness slider if Modern (forced to 11dp)
                        if (!isModern) {
                            Spacer(modifier = Modifier.height(12.dp))

                            var sliderThickness by remember(thickness) { mutableFloatStateOf(thickness) }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.extraLarge)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(20.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.LineWeight, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.settings_bar_thickness_title),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ) {
                                        MochiCounterText(
                                            value = sliderThickness.roundToInt().toLong(),
                                            format = { "${it}dp" },
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                
                                Spacer(modifier = Modifier.height(8.dp))
                                
                                MochiSlider(
                                    value = sliderThickness,
                                    onValueChange = { sliderThickness = it },
                                    onValueChangeFinished = { onThicknessChanged(sliderThickness) },
                                    valueRange = 2f..12f,
                                    steps = 10,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(stringResource(R.string.settings_thickness_normal), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(stringResource(R.string.settings_thickness_bold), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArtworkShapeSelector(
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
                val chunks = shapes.chunked(3) // 3 items per row for better grid
                chunks.forEach { rowShapes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowShapes.forEach { shape ->
                            ShapeItem(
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeItem(
    shapeType: ArtworkShape,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = rememberArtworkShape(shapeType)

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

    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.05f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "scale"
    )

    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor,
        border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier
            .height(110.dp)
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
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(primaryColor, tertiaryColor)
                )
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(shape)
                    .then(
                        if (isSelected) Modifier.background(brush = selectedBrush)
                        else Modifier.background(contentColor)
                    )
            )
            Spacer(modifier = Modifier.height(10.dp))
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

@Preview(showBackground = true, name = "Wave Style")
@Composable
fun PlayerStylePageWavePreview() {
    SoundlyTheme {
        PlayerStyleContent(
            progressBarType = ProgressBarType.WAVE,
            showThumb = true,
            thickness = 7f,
            artworkShape = ArtworkShape.DEFAULT,
            textAlignCentered = false,
            marqueeTextEnabled = false,
            carouselEnabled = false,
            playerType = PlayerType.CLASSIC,
            onBack = {},
            onTypeSelected = {},
            onShowThumbChanged = {},
            onThicknessChanged = {},
            onArtworkShapeSelected = {},
            onTextAlignCenteredChanged = {},
            onMarqueeTextEnabledChanged = {},
            onCarouselEnabledChanged = {},
        )
    }
}

@Preview(showBackground = true, name = "Material 3 Style")
@Composable
fun PlayerStylePageDefaultPreview() {
    SoundlyTheme {
        PlayerStyleContent(
            progressBarType = ProgressBarType.DEFAULT,
            showThumb = false,
            thickness = 7f,
            artworkShape = ArtworkShape.COOKIE_6,
            textAlignCentered = true,
            marqueeTextEnabled = true,
            carouselEnabled = true,
            playerType = PlayerType.CLASSIC,
            onBack = {},
            onTypeSelected = {},
            onShowThumbChanged = {},
            onThicknessChanged = {},
            onArtworkShapeSelected = {},
            onTextAlignCenteredChanged = {},
            onMarqueeTextEnabledChanged = {},
            onCarouselEnabledChanged = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 750, name = "Modern player")
@Composable
private fun ModernPlayerStylePagePreview() {
    SoundlyTheme {
        PlayerStylePreview(
            videoAllowed = true,
            modifier = Modifier.width(280.dp).clip(RoundedCornerShape(28.dp)),
        )
    }
}
