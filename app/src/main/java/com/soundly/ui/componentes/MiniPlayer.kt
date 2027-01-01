package com.soundly.ui.componentes

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.ui.theme.soundlySoftShadow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.data.repository.MiniPlayerStyle
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.theme.MochiTheme
import com.soundly.data.repository.ArtworkShape
import com.soundly.data.repository.MiniProgressBarType
import com.soundly.data.repository.MiniProgressBarThickness
import com.soundly.ui.theme.rememberArtworkShape
import kotlinx.coroutines.delay
import com.soundly.R
import com.soundly.ui.componentes.adaptDominantInstant
import com.soundly.ui.componentes.ai.OrbMood
import com.soundly.ui.componentes.ai.SoundlyOrb
import com.soundly.ui.componentes.blendOnSurface
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics


internal object NavDimens {
    const val PILL_HEIGHT_DP = 40
    const val NAV_PADDING_DP = 8
    const val TOTAL_HEIGHT_DP = PILL_HEIGHT_DP + (NAV_PADDING_DP * 2)
}

private val SpringSnappy = spring<Float>(dampingRatio = 0.75f, stiffness = 600f)
private val SpringBouncy = spring<Float>(dampingRatio = 0.45f, stiffness = 480f)
private val SpringSmooth = spring<Float>(dampingRatio = 0.88f, stiffness = 340f)

internal val PlayEnterTransition = scaleIn(initialScale = 0.3f, animationSpec = spring(dampingRatio = 0.40f, stiffness = 500f)) +
        fadeIn(tween(120, easing = FastOutLinearInEasing))
internal val PlayExitTransition = scaleOut(targetScale = 0.3f, animationSpec = tween(90, easing = FastOutLinearInEasing)) +
        fadeOut(tween(70))

internal val TextEnterTransition = slideInVertically(initialOffsetY = { it }, animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f)) +
        fadeIn(tween(180, easing = FastOutSlowInEasing))
internal val TextExitTransition = slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(130, easing = FastOutLinearInEasing)) +
        fadeOut(tween(100))

internal val ArtworkEnterTransition = fadeIn(tween(280, easing = FastOutSlowInEasing)) +
        scaleIn(initialScale = 0.88f, animationSpec = tween(280, easing = FastOutSlowInEasing))
internal val ArtworkExitTransition = fadeOut(tween(160)) +
        scaleOut(targetScale = 0.88f, animationSpec = tween(160))

@Immutable
data class MiniPlayerMetadata(
    val songName: String = "Song name",
    val artistName: String = "Artist",
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val isBuffering: Boolean = false,
    val artwork: Any? = R.drawable.carga,
    val pausedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** La canción la puso Soundly en el modo Dirigir. */
    val isDirected: Boolean = false,
    /** Soundly está presentando el tema que empieza. */
    val isPresented: Boolean = false,
)

// Mantenemos MiniPlayerState por compatibilidad si es necesario, pero marcamos como obsoleto o lo usamos solo como DTO
@Immutable
data class MiniPlayerState(
    val songName: String = "Song name",
    val artistName: String = "Artist",
    val isPlaying: Boolean = false,
    val artwork: Any? = R.drawable.carga,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

@Composable
internal fun rememberPressState(duration: Long = 100L): Pair<Boolean, () -> Unit> {
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        if (pressed) {
            delay(duration)
            pressed = false
        }
    }
    val trigger = remember { { if (!pressed) pressed = true } }
    return pressed to trigger
}

private data class MiniColorScheme(
    val bg: Color,
    val accent: Color,
    val sub: Color,
    val btn: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiniPlayer(
    metadata: MiniPlayerMetadata,
    progress: () -> Float,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit = {},
    onPreviousClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onDismiss: () -> Unit = {},
    accentColor: Color = Color.Unspecified,
    miniPlayerStyle: MiniPlayerStyle = MiniPlayerStyle.SOLID,
    artworkShape: ArtworkShape = ArtworkShape.CIRCLE,
    miniProgressBarType: MiniProgressBarType = MiniProgressBarType.WAVE,
    miniProgressBarThickness: MiniProgressBarThickness = MiniProgressBarThickness.NORMAL,
    showPrevious: Boolean = false,
    swipeToDismiss: Boolean = true,
    vividColors: Boolean = false,
    marqueeTextEnabled: Boolean = false,
    mochiBackdrop: MochiBackdrop? = null,
) {
    val haptic = LocalHapticFeedback.current
    val (isPillPressed, triggerPillPress) = rememberPressState(duration = 85L)
    val pillInteractionSource = remember { MutableInteractionSource() }

    val pillScaleState = animateFloatAsState(
        targetValue = if (isPillPressed) 0.968f else 1f,
        animationSpec = if (isPillPressed) SpringSnappy else SpringSmooth,
        label = "pillScale",
    )
    val pillScaleProvider = remember { { pillScaleState.value } }

    val onPillClick = remember(triggerPillPress, onClick) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            triggerPillPress()
            onClick()
        }
    }

    val baseSurface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val activeBackdrop = mochiBackdrop.takeIf { miniPlayerStyle == MiniPlayerStyle.BLUR }
    val isDark = baseSurface.luminance() < 0.5f
    
    val colorScheme = remember(accentColor, isDark, baseSurface, surfaceVariant, vividColors, miniPlayerStyle) {
        val accentInstant = adaptDominantInstant(
            rawColor = accentColor.takeIf { it != Color.Unspecified } ?: Color.Transparent,
            isDarkTheme = isDark,
            fallback = baseSurface,
            isVivid = vividColors
        )
        
        val bg: Color
        val accent: Color
        val sub: Color
        val btn: Color

        if (!isDark && vividColors) {
            bg = when (miniPlayerStyle) {
                MiniPlayerStyle.BLUR -> baseSurface
                MiniPlayerStyle.SOLID -> blendOnSurface(accentInstant, baseSurface, 0.12f)
                MiniPlayerStyle.TINTED -> blendOnSurface(accentInstant, baseSurface, 0.15f)
            }
            accent = accentInstant
            sub = accent.copy(alpha = 0.80f)
            btn = accentInstant.copy(alpha = 0.18f)
        } else {
            bg = when(miniPlayerStyle) {
                MiniPlayerStyle.SOLID -> baseSurface
                MiniPlayerStyle.TINTED -> blendOnSurface(accentInstant, baseSurface, if (vividColors) 0.65f else 0.25f)
                MiniPlayerStyle.BLUR -> baseSurface
            }
            val effectiveBg = if (miniPlayerStyle == MiniPlayerStyle.BLUR) baseSurface else bg
            val onColorBase = if (effectiveBg.luminance() < 0.52f) Color.White else Color.Black
            val vividFactor = if (vividColors) 0.25f else 0.70f
            accent = blendOnSurface(accentInstant, onColorBase, vividFactor)
            sub = accent.copy(alpha = if (vividColors) 0.85f else 0.82f)
            btn = if (miniPlayerStyle == MiniPlayerStyle.BLUR) {
                resolveSoundlyTintPillColor(
                    adaptedAccent = accentInstant,
                    surfaceVariant = surfaceVariant,
                    onBase = onColorBase,
                    isDark = isDark,
                    vividColors = vividColors,
                    isBlur = true,
                )
            } else {
                blendOnSurface(onColorBase, effectiveBg, if (vividColors) 0.25f else 0.15f) // OPACO
            }
        }
        
        MiniColorScheme(bg, accent, sub, btn)
    }

    val rawBgColor = colorScheme.bg
    val rawAccentVibrant = colorScheme.accent
    val rawSubColor = colorScheme.sub
    val rawButtonBg = colorScheme.btn

    val bgColor by animateColorAsState(rawBgColor, tween(800), label = "miniBg")
    val accentVibrant by animateColorAsState(rawAccentVibrant, tween(800), label = "miniAccent")
    val subColor by animateColorAsState(rawSubColor, tween(800), label = "miniSub")
    val buttonBg by animateColorAsState(rawButtonBg, tween(800), label = "miniBtn")

    if (swipeToDismiss) {
        val dismissState = rememberSwipeToDismissBoxState()
        SwipeToDismissBox(
            state = dismissState,
            backgroundContent = {},
            enableDismissFromStartToEnd = true,
            enableDismissFromEndToStart = true,
            modifier = modifier
        ) {
            LaunchedEffect(dismissState.currentValue) {
                if (dismissState.currentValue == SwipeToDismissBoxValue.StartToEnd || 
                    dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
                    onDismiss()
                }
            }
            MiniPlayerContent(
                pillScale = pillScaleProvider,
                pillInteractionSource = pillInteractionSource,
                onPillClick = onPillClick,
                bgColor = bgColor,
                miniPlayerStyle = miniPlayerStyle,
                mochiBackdrop = activeBackdrop,
                metadata = metadata,
                onPlayPauseClick = onPlayPauseClick,
                onNextClick = onNextClick,
                onPreviousClick = onPreviousClick,
                accentVibrant = accentVibrant,
                subColor = subColor,
                buttonBg = buttonBg,
                artworkShape = artworkShape,
                miniProgressBarType = miniProgressBarType,
                miniProgressBarThickness = miniProgressBarThickness,
                showPrevious = showPrevious,
                marqueeTextEnabled = marqueeTextEnabled,
                progress = progress
            )
        }
    } else {
        MiniPlayerContent(
            modifier = modifier,
            pillScale = pillScaleProvider,
            pillInteractionSource = pillInteractionSource,
            onPillClick = onPillClick,
            bgColor = bgColor,
            miniPlayerStyle = miniPlayerStyle,
            mochiBackdrop = activeBackdrop,
            metadata = metadata,
            onPlayPauseClick = onPlayPauseClick,
            onNextClick = onNextClick,
            onPreviousClick = onPreviousClick,
            accentVibrant = accentVibrant,
            subColor = subColor,
            buttonBg = buttonBg,
            artworkShape = artworkShape,
            miniProgressBarType = miniProgressBarType,
            miniProgressBarThickness = miniProgressBarThickness,
            showPrevious = showPrevious,
            marqueeTextEnabled = marqueeTextEnabled,
            progress = progress
        )
    }
}

@Composable
private fun MiniPlayerContent(
    modifier: Modifier = Modifier,
    pillScale: () -> Float,
    pillInteractionSource: MutableInteractionSource,
    onPillClick: () -> Unit,
    bgColor: Color,
    miniPlayerStyle: MiniPlayerStyle,
    mochiBackdrop: MochiBackdrop?,
    metadata: MiniPlayerMetadata,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onPreviousClick: () -> Unit,
    accentVibrant: Color,
    subColor: Color,
    buttonBg: Color,
    artworkShape: ArtworkShape,
    miniProgressBarType: MiniProgressBarType,
    miniProgressBarThickness: MiniProgressBarThickness,
    showPrevious: Boolean,
    marqueeTextEnabled: Boolean,
    progress: () -> Float
) {
    val visualEffects = LocalVisualEffects.current
    val useBlur = mochiBackdrop != null &&
        (visualEffects?.isBlurActive ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)) &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val useShadows = visualEffects?.shadowsEnabled ?: true
    val isDark = MochiTheme.colorScheme.isDark
    val pillModifier = modifier
        .height(NavDimens.TOTAL_HEIGHT_DP.dp)
        .graphicsLayer {
            val s = pillScale()
            scaleX = s
            scaleY = s
        }
        .clickable(
            interactionSource = pillInteractionSource,
            indication = null,
            onClick = onPillClick,
        )

    if (useBlur) {
        val frostedTint = if (visualEffects?.isLiquidGlassActive == true) {
            bgColor.copy(alpha = if (isDark) 0.22f else 0.14f)
        } else {
            bgColor.copy(alpha = 0.57f)
        }
        SoundlyMochiSurface(
            modifier = pillModifier,
            shape = RoundedCornerShape(50.dp),
            cornerRadius = 28.dp,
            surfaceColor = bgColor,
            isDark = isDark,
            backdrop = mochiBackdrop,
            forceFrosted = false,
            tint = frostedTint,
            solidAlpha = 0.94f,
            contentAlignment = Alignment.Center,
        ) {
            MiniPlayerBody(
                metadata = metadata,
                onPlayPauseClick = onPlayPauseClick,
                onNextClick = onNextClick,
                onPreviousClick = onPreviousClick,
                textColor = accentVibrant,
                subTextColor = subColor,
                buttonBg = buttonBg,
                buttonIconColor = accentVibrant,
                progress = progress,
                artworkShape = artworkShape,
                miniProgressBarType = miniProgressBarType,
                miniProgressBarThickness = miniProgressBarThickness,
                showPrevious = showPrevious,
                marqueeTextEnabled = marqueeTextEnabled,
            )
        }
    } else {
        Surface(
            modifier = modifier
                .height(NavDimens.TOTAL_HEIGHT_DP.dp)
                .then(if (useShadows) Modifier.soundlySoftShadow(cornerRadius = 28.dp) else Modifier)
                .graphicsLayer {
                    val s = pillScale()
                    scaleX = s
                    scaleY = s
                }
                .clickable(
                    interactionSource = pillInteractionSource,
                    indication = null,
                    onClick = onPillClick,
                ),
            shape = RoundedCornerShape(50.dp),
            color = bgColor,
            tonalElevation = if (miniPlayerStyle == MiniPlayerStyle.BLUR || !useShadows) 0.dp else 2.dp,
            shadowElevation = 0.dp,
        ) {
            MiniPlayerBody(
                metadata = metadata,
                onPlayPauseClick = onPlayPauseClick,
                onNextClick = onNextClick,
                onPreviousClick = onPreviousClick,
                textColor = accentVibrant,
                subTextColor = subColor,
                buttonBg = buttonBg,
                buttonIconColor = accentVibrant,
                progress = progress,
                artworkShape = artworkShape,
                miniProgressBarType = miniProgressBarType,
                miniProgressBarThickness = miniProgressBarThickness,
                showPrevious = showPrevious,
                marqueeTextEnabled = marqueeTextEnabled,
            )
        }
    }
}

@Composable
private fun MiniPlayPauseButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    onClick: () -> Unit,
    bg: Color,
    iconColor: Color,
    progress: () -> Float,
    progressBarType: MiniProgressBarType = MiniProgressBarType.WAVE,
    progressBarThickness: MiniProgressBarThickness = MiniProgressBarThickness.NORMAL,
) {
    val haptic = LocalHapticFeedback.current
    val (isPressed, triggerPress) = rememberPressState(duration = 75L)
    val interactionSource = remember { MutableInteractionSource() }

    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) 0.78f else 1f,
        animationSpec = if (isPressed) SpringBouncy else SpringSmooth,
        label = "playBtnScale",
    )

    val onBtnClick = remember(triggerPress, onClick) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            triggerPress()
            onClick()
        }
    }

    Box(
        modifier = Modifier
            .size(NavDimens.PILL_HEIGHT_DP.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onBtnClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val animAmpState = animateFloatAsState(
            targetValue = if (isPlaying) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 120f),
            label = "progressAmp"
        )
        
        when (progressBarType) {
            MiniProgressBarType.WAVE -> {
                AmbientWavyRing(
                    progress = progress,
                    amplitude = { animAmpState.value },
                    waving = isPlaying,
                    color = iconColor,
                    trackColor = iconColor.copy(alpha = 0.05f),
                    modifier = Modifier.fillMaxSize()
                )
            }
            MiniProgressBarType.PLANE -> {
                CircularProgressIndicator(
                    progress = progress,
                    color = iconColor,
                    trackColor = iconColor.copy(alpha = 0.05f),
                    strokeWidth = progressBarThickness.value.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            MiniProgressBarType.NONE -> { /* No progress */ }
        }

        if (isLoading) {
            PlayerLoadingDots(
                color = iconColor,
                dotSize = 5.dp,
                spaceBetween = 2.dp
            )
        } else {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = { PlayEnterTransition togetherWith PlayExitTransition },
                label = "playPauseIcon",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = stringResource(if (playing) R.string.cd_pause else R.string.cd_play),
                    tint = iconColor,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniSkipPreviousButton(
    onClick: () -> Unit,
    bg: Color,
    iconColor: Color,
) {
    val haptic = LocalHapticFeedback.current
    val (isPressed, triggerPress) = rememberPressState(duration = 70L)
    val interactionSource = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.85f else 1f,
        animationSpec = SpringBouncy,
        label = "skipPrevScale",
    )
    val onBtnClick = remember(triggerPress, onClick) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            triggerPress()
            onClick()
        }
    }
    Box(
        modifier = Modifier
            .size((NavDimens.PILL_HEIGHT_DP - 6).dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onBtnClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.SkipPrevious,
            contentDescription = stringResource(R.string.cd_previous),
            tint = iconColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun MiniSkipNextButton(
    onClick: () -> Unit,
    bg: Color,
    iconColor: Color,
) {
    val haptic = LocalHapticFeedback.current
    val (isPressed, triggerPress) = rememberPressState(duration = 70L)
    val interactionSource = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.85f else 1f,
        animationSpec = SpringBouncy,
        label = "skipNextScale",
    )
    val onBtnClick = remember(triggerPress, onClick) {
        {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            triggerPress()
            onClick()
        }
    }
    Box(
        modifier = Modifier
            .size((NavDimens.PILL_HEIGHT_DP - 6).dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onBtnClick() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.SkipNext,
            contentDescription = stringResource(R.string.cd_next),
            tint = iconColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun MiniPlayerBody(
    metadata: MiniPlayerMetadata,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit = {},
    onPreviousClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    subTextColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    buttonBg: Color = MaterialTheme.colorScheme.surfaceVariant,
    buttonIconColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    progress: () -> Float = { 0f },
    artworkShape: ArtworkShape = ArtworkShape.CIRCLE,
    miniProgressBarType: MiniProgressBarType = MiniProgressBarType.WAVE,
    miniProgressBarThickness: MiniProgressBarThickness = MiniProgressBarThickness.NORMAL,
    showPrevious: Boolean = false,
    marqueeTextEnabled: Boolean = false,
) {
    val shape = rememberArtworkShape(artworkShape)
    var titleOverflows by remember { mutableStateOf(false) }
    var artistOverflows by remember { mutableStateOf(false) }
    
    var isTitleMoving by remember { mutableStateOf(false) }
    var isArtistMoving by remember { mutableStateOf(false) }

    // Se compone antes de verse; hasta entonces las marquesinas no piden fotogramas.
    val awake = LocalPlayerAwake.current
    val isAwake by remember(awake) { derivedStateOf { awake() } }

    LaunchedEffect(metadata.songName, marqueeTextEnabled, titleOverflows, isAwake) {
        isTitleMoving = false
        if (marqueeTextEnabled && titleOverflows && isAwake) {
            delay(1200)
            isTitleMoving = true
        }
    }
    
    LaunchedEffect(metadata.artistName, marqueeTextEnabled, artistOverflows, isAwake) {
        isArtistMoving = false
        if (marqueeTextEnabled && artistOverflows && isAwake) {
            delay(1200)
            isArtistMoving = true
        }
    }

    val titleFadeBrush = remember(isTitleMoving) {
        Brush.horizontalGradient(
            0f to if (isTitleMoving) Color.Transparent else Color.Black,
            0.05f to Color.Black,
            0.95f to Color.Black,
            1f to if (isTitleMoving) Color.Transparent else Color.Black
        )
    }
    
    val artistFadeBrush = remember(isArtistMoving) {
        Brush.horizontalGradient(
            0f to if (isArtistMoving) Color.Transparent else Color.Black,
            0.05f to Color.Black,
            0.95f to Color.Black,
            1f to if (isArtistMoving) Color.Transparent else Color.Black
        )
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(
                horizontal = NavDimens.NAV_PADDING_DP.dp,
                vertical = NavDimens.NAV_PADDING_DP.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (metadata.artwork is Color) {
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(NavDimens.PILL_HEIGHT_DP.dp)
                    .clip(shape)
                    .background(metadata.artwork as Color)
            )
        } else if (metadata.artwork != null && metadata.artwork != R.drawable.carga) {
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(NavDimens.PILL_HEIGHT_DP.dp)
                    .clip(shape)
            ) {
                AnimatedContent(
                    targetState = metadata.artwork,
                    transitionSpec = { ArtworkEnterTransition togetherWith ArtworkExitTransition },
                    label = "miniArtwork",
                    modifier = Modifier.fillMaxSize()
                ) { art ->
                    val context = LocalContext.current
                    val artRequest = remember(context, art) {
                        ImageRequest.Builder(context)
                            .data(art)
                            .size(128)
                            .crossfade(true)
                            .allowHardware(true)
                            .build()
                    }
                    AsyncImage(
                        model = artRequest,
                        contentDescription = stringResource(R.string.cd_artwork),
                        contentScale = ContentScale.Crop,
                        placeholder = painterResource(id = R.drawable.carga),
                        error = painterResource(id = R.drawable.carga),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(NavDimens.PILL_HEIGHT_DP.dp)
                    .clip(shape)
                    .background(textColor.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SmartButton,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f),
            verticalArrangement = Arrangement.Center,
        ) {
            AnimatedContent(
                targetState = metadata.songName,
                transitionSpec = { TextEnterTransition togetherWith TextExitTransition },
                label = "miniSongName",
            ) { name ->
                val marqueeModifier = if (marqueeTextEnabled && isAwake) Modifier.basicMarquee() else Modifier
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor,
                    maxLines = 1,
                    overflow = if (marqueeTextEnabled) TextOverflow.Visible else TextOverflow.Ellipsis,
                    onTextLayout = { titleOverflows = it.hasVisualOverflow },
                    modifier = Modifier
                        .then(if (marqueeTextEnabled && isTitleMoving) Modifier.fadingEdge(titleFadeBrush) else Modifier)
                        .then(marqueeModifier)
                )
            }
            val artistDisplay = remember(metadata.artistName, metadata.isPlaying, metadata.pausedPositionMs) {
                val timePrefix = if (!metadata.isPlaying && metadata.pausedPositionMs > 0L) {
                    formatMiniPlaybackTime(metadata.pausedPositionMs)
                } else {
                    null
                }
                when {
                    timePrefix != null && metadata.artistName.isNotBlank() -> "$timePrefix · ${metadata.artistName}"
                    timePrefix != null -> timePrefix
                    else -> metadata.artistName
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (metadata.isDirected) {
                    val directing = stringResource(R.string.soundly_chat_dj_caption)
                    SoundlyOrb(
                        size = 13.dp,
                        mood = if (metadata.isPresented) OrbMood.SPEAKING else OrbMood.REST,
                        frameMs = AMBIENT_SMOOTH_FRAME_MS,
                        modifier = Modifier.padding(end = 4.dp).semantics { contentDescription = directing },
                    )
                }
                AnimatedContent(
                    targetState = artistDisplay,
                    transitionSpec = { TextEnterTransition togetherWith TextExitTransition },
                    label = "miniArtistName",
                ) { artist ->
                    val marqueeModifier = if (marqueeTextEnabled && isAwake) Modifier.basicMarquee() else Modifier
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = subTextColor,
                        maxLines = 1,
                        overflow = if (marqueeTextEnabled) TextOverflow.Visible else TextOverflow.Ellipsis,
                        onTextLayout = { artistOverflows = it.hasVisualOverflow },
                        modifier = Modifier
                            .then(if (marqueeTextEnabled && isArtistMoving) Modifier.fadingEdge(artistFadeBrush) else Modifier)
                            .then(marqueeModifier)
                    )
                }
            }
        }

        if (showPrevious) {
            MiniSkipPreviousButton(
                onClick = onPreviousClick,
                bg = Color.Transparent,
                iconColor = buttonIconColor,
            )
        }

        MiniPlayPauseButton(
            isPlaying = metadata.isPlaying,
            isLoading = metadata.isLoading || metadata.isBuffering,
            onClick = onPlayPauseClick,
            bg = buttonBg,
            iconColor = buttonIconColor,
            progress = progress,
            progressBarType = miniProgressBarType,
            progressBarThickness = miniProgressBarThickness,
        )
        MiniSkipNextButton(
            onClick = onNextClick,
            bg = Color.Transparent,
            iconColor = buttonIconColor,
        )
    }
}

internal fun formatMiniPlaybackTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

@Composable
fun CollapsedMiniPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(NavDimens.TOTAL_HEIGHT_DP.dp)
            .fillMaxWidth()
    )
}
