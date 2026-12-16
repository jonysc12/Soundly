package com.soundly.ui.screens.settings.pages

import androidx.compose.ui.res.stringResource
import com.soundly.R
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ui.feice.mochi.navigation.rememberMochiNavSettled
import com.soundly.data.repository.AnimationSpeed
import com.soundly.data.repository.PlayerExpansionMode
import com.soundly.ui.screens.settings.SettingsLayout
import ui.feice.mochi.basic.MochiSlider
import com.soundly.ui.componentes.blendOnSurface
import com.soundly.ui.componentes.ProgressiveEasing
import com.soundly.ui.theme.SoundlyTheme
import kotlin.math.roundToInt

@Composable
fun PlayerAnimationsPage(
    onBack: () -> Unit,
    viewModel: AnimationsViewModel = hiltViewModel()
) {
    val currentMode by viewModel.expansionMode.collectAsStateWithLifecycle()
    val expansionSpeed by viewModel.expansionSpeed.collectAsStateWithLifecycle()
    val elevationSpeed by viewModel.elevationSpeed.collectAsStateWithLifecycle()
    
    PlayerAnimationsContent(
        onBack = onBack,
        currentMode = currentMode,
        expansionSpeed = expansionSpeed,
        elevationSpeed = elevationSpeed,
        onModeSelected = viewModel::setExpansionMode,
        onExpansionSpeedSelected = viewModel::setExpansionSpeed,
        onElevationSpeedSelected = viewModel::setElevationSpeed
    )
}

@Composable
fun PlayerAnimationsContent(
    onBack: () -> Unit,
    currentMode: PlayerExpansionMode,
    expansionSpeed: AnimationSpeed,
    elevationSpeed: AnimationSpeed,
    onModeSelected: (PlayerExpansionMode) -> Unit,
    onExpansionSpeedSelected: (AnimationSpeed) -> Unit,
    onElevationSpeedSelected: (AnimationSpeed) -> Unit
) {
    SettingsLayout(title = stringResource(R.string.animations_title), onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.animations_expansion_mode_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    PreviewCard(
                        modifier = Modifier.weight(1f),
                        title = stringResource(R.string.animations_mode_expansion),
                        mode = PlayerExpansionMode.EXPANSION,
                        isSelected = currentMode == PlayerExpansionMode.EXPANSION,
                        speed = expansionSpeed,
                        onClick = { onModeSelected(PlayerExpansionMode.EXPANSION) }
                    )
                    PreviewCard(
                        modifier = Modifier.weight(1f),
                        title = stringResource(R.string.animations_mode_elevation),
                        mode = PlayerExpansionMode.ELEVATION,
                        isSelected = currentMode == PlayerExpansionMode.ELEVATION,
                        speed = elevationSpeed,
                        onClick = { onModeSelected(PlayerExpansionMode.ELEVATION) }
                    )
                }
            }

            val selectedSpeed = if (currentMode == PlayerExpansionMode.EXPANSION) expansionSpeed else elevationSpeed

            Column(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.animations_speed_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SpeedSlider(
                        currentSpeed = selectedSpeed,
                        onSpeedSelected = { speed ->
                            if (currentMode == PlayerExpansionMode.EXPANSION) {
                                onExpansionSpeedSelected(speed)
                            } else {
                                onElevationSpeedSelected(speed)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewCard(
    modifier: Modifier = Modifier,
    title: String,
    mode: PlayerExpansionMode,
    isSelected: Boolean,
    speed: AnimationSpeed,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PreviewContainer(
            modifier = Modifier.fillMaxWidth(),
            mode = mode,
            isSelected = isSelected,
            speed = speed,
            onClick = onClick
        )
        
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun SpeedSlider(
    currentSpeed: AnimationSpeed,
    onSpeedSelected: (AnimationSpeed) -> Unit
) {
    val speeds = AnimationSpeed.entries
    val currentIndex = speeds.indexOf(currentSpeed).toFloat()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MochiSlider(
            value = currentIndex,
            onValueChange = {
                val index = it.roundToInt().coerceIn(0, speeds.size - 1)
                onSpeedSelected(speeds[index])
            },
            valueRange = 0f..(speeds.size - 1).toFloat(),
            steps = (speeds.size - 1).coerceAtLeast(1),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            speeds.forEach { speed ->
                val speedLabel = when(speed) {
                    AnimationSpeed.NORMAL -> stringResource(R.string.speed_normal)
                    AnimationSpeed.SLOW -> stringResource(R.string.speed_slow)
                }
                Text(
                    text = speedLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (speed == currentSpeed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (speed == currentSpeed) FontWeight.Bold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun PreviewContainer(
    modifier: Modifier = Modifier,
    mode: PlayerExpansionMode,
    isSelected: Boolean,
    speed: AnimationSpeed,
    onClick: () -> Unit
) {
    val manualProgress = remember { mutableFloatStateOf(0f) }
    var direction by remember { mutableIntStateOf(1) }
    val settled by rememberMochiNavSettled()

    val targetDuration = speed.duration.toFloat()

    LaunchedEffect(targetDuration, isSelected, settled) {
        if (!isSelected) {
            manualProgress.floatValue = 0f
            direction = 1
            return@LaunchedEffect
        }
        if (!settled) return@LaunchedEffect
        var lastTime = withFrameNanos { it }
        while (isSelected) {
            val currentTime = withFrameNanos { it }
            val deltaTimeMs = (currentTime - lastTime) / 1_000_000f
            lastTime = currentTime
            var next = manualProgress.floatValue + (deltaTimeMs / targetDuration) * direction
            if (next >= 1f) { next = 1f; direction = -1 }
            else if (next <= 0f) { next = 0f; direction = 1 }
            manualProgress.floatValue = next
        }
    }

    val baseColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val pillBg = remember(baseColor, surfaceColor) { blendOnSurface(baseColor, surfaceColor, 0.25f) }

    Box(
        modifier = modifier
            .height(220.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(
                width = 2.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else Color.Transparent,
                shape = MaterialTheme.shapes.extraLarge
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(5) { _ ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                )
            }
        }

        // Dibujo directo en Canvas usando el progreso en capa gráfica sin recomponer por frame
        Canvas(modifier = Modifier.fillMaxSize()) {
            val progress = ProgressiveEasing.transform(manualProgress.floatValue)
            val startHeightPx = 64.dp.toPx()
            val containerHeightPx = size.height
            val currentYOffsetPx: Float
            val currentHeightPx: Float
            val currentWidthFraction: Float

            if (mode == PlayerExpansionMode.ELEVATION) {
                val elevationThreshold = 0.20f
                val jumpPx = 32.dp.toPx()
                currentYOffsetPx = if (progress < elevationThreshold) {
                    (progress / elevationThreshold) * jumpPx
                } else {
                    val ep = (progress - elevationThreshold) / (1f - elevationThreshold)
                    jumpPx * (1f - ep)
                }
                if (progress < 0.10f) {
                    currentHeightPx = startHeightPx
                    currentWidthFraction = 0.85f
                } else {
                    val ep = (progress - 0.10f) / 0.90f
                    currentHeightPx = startHeightPx + (containerHeightPx - startHeightPx) * ep
                    currentWidthFraction = 0.85f + (0.15f * ep)
                }
            } else {
                currentYOffsetPx = 16.dp.toPx() * (1f - progress)
                currentHeightPx = startHeightPx + (containerHeightPx - startHeightPx) * progress
                currentWidthFraction = 0.85f + (0.15f * progress)
            }

            val cornerRatio = if (progress > 0.95f) (progress - 0.95f) / 0.05f else 0f
            val cornerPx = 20.dp.toPx() * (1f - cornerRatio)
            val pillWidth = size.width * currentWidthFraction
            val left = (size.width - pillWidth) / 2f
            val top = containerHeightPx - currentYOffsetPx - currentHeightPx
            val corner = CornerRadius(cornerPx)

            drawRoundRect(
                color = pillBg,
                topLeft = Offset(left, top),
                size = Size(pillWidth, currentHeightPx),
                cornerRadius = corner,
            )
            if (progress > 0.30f) {
                val fullAlpha = ((progress - 0.30f) / 0.40f).coerceIn(0f, 1f)
                drawRoundRect(
                    color = onPrimaryColor.copy(alpha = ProgressiveEasing.transform(fullAlpha) * 0.1f),
                    topLeft = Offset(left, top),
                    size = Size(pillWidth, currentHeightPx),
                    cornerRadius = corner,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PlayerAnimationsPagePreview() {
    SoundlyTheme {
        PlayerAnimationsContent(
            onBack = {},
            currentMode = PlayerExpansionMode.EXPANSION,
            expansionSpeed = AnimationSpeed.NORMAL,
            elevationSpeed = AnimationSpeed.NORMAL,
            onModeSelected = {},
            onExpansionSpeedSelected = {},
            onElevationSpeedSelected = {}
        )
    }
}
