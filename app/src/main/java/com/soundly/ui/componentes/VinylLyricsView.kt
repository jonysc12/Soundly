package com.soundly.ui.componentes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.feature.library.components.MediaMenuAnchor
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationAdapter
import com.soundly.ui.componentes.lyrics_line.SoundlyLineScriptAdapter
import ui.feice.mochi.effect.elastic.mochiPressDeform
import kotlin.math.exp

private const val MINI_VINYL_TARGET_DEG_PER_SEC = 52f
private const val MINI_VINYL_SPIN_UP_TAU = 0.28f
private const val MINI_VINYL_COAST_TAU = 0.34f

/**
 * Rounded circular menu button with vertical three dots and elastic press feedback,
 * placed to the left of the song title & artist in the Vinyl player.
 */
@Composable
internal fun VinylMenuButton(
    tint: Color,
    onClick: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    val label = stringResource(R.string.cd_more_options)
    val anchor = remember { MediaMenuAnchor() }
    Box(
        modifier = modifier
            .then(anchor.modifier)
            .size(size)
            .mochiPressDeform(scale = 0.88f)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f))
            .border(0.8.dp, tint.copy(alpha = 0.14f), CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onClick(anchor.bounds()) },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MoreVert,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Compact circular Modern Play/Pause pill used in the Vinyl lyrics header so playback
 * remains one tap away while reading lyrics.
 */
@Composable
internal fun VinylHeaderPlayButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    val label = stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play)
    Box(
        modifier = modifier
            .size(size)
            .mochiPressDeform(scale = 0.88f)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f))
            .border(0.8.dp, tint.copy(alpha = 0.14f), CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (isLoading) {
            PlayerLoadingDots(color = Color.White, dotSize = 3.5.dp, spaceBetween = 2.5.dp)
        } else {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(
                        initialScale = 0.65f,
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 480f),
                    ) + fadeIn(tween(150))) togetherWith (scaleOut(
                        targetScale = 0.7f,
                        animationSpec = tween(110),
                    ) + fadeOut(tween(110)))
                },
                label = "vinylHeaderPlayIcon",
            ) { playing ->
                Icon(
                    painter = painterResource(if (playing) R.drawable.ic_player_pause else R.drawable.ic_player_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/**
 * Full-bleed Vinyl lyrics stage supporting all user-configured [LyricsStyle]s from Settings
 * (Lista, Escritura, Constelación), plus floating translation and neural vocal controls.
 * Designed to rise smoothly beneath the morphing Vinyl header without any inline style clutter.
 */
@Composable
internal fun VinylLyricsStage(
    state: PlayerUiState,
    lyricsStyle: LyricsStyle,
    onSeek: (Long) -> Unit,
    onVocalLevelChange: (Float) -> Unit,
    positionNow: (() -> Long)?,
    active: Boolean,
    preview: Boolean,
    modifier: Modifier = Modifier,
) {
    val ink = LocalPlayerTint.current
    val modernLyricLines = remember(state.lyrics) { prepareModernLyricLines(state) }
    val hasLyrics = state.lyrics.syncedLines.isNotEmpty() ||
        state.lyrics.structuredLines.isNotEmpty() ||
        !state.lyrics.plainText.isNullOrBlank()

    val translationUi = rememberLyricsTranslation(
        trackId = remember(state.currentSongId, state.title) {
            (state.currentSongId?.toString() ?: state.title).ifBlank { "unknown" }
        },
        lines = modernLyricLines,
    )

    val isCanvasStyle = remember(lyricsStyle, state.lyrics, modernLyricLines) {
        (lyricsStyle == LyricsStyle.MOCHI_WRITING &&
            SoundlyLineScriptAdapter.canRender(state.lyrics, modernLyricLines)) ||
            (lyricsStyle == LyricsStyle.CONSTELLATION &&
                SoundlyConstellationAdapter.canRender(state.lyrics, modernLyricLines))
    }

    // Completely transparent container so the player's continuous vertical backdrop flows
    // seamlessly across the header, lyrics stage, and bottom bar with zero contrast seams.
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isCanvasStyle) {
                        Modifier
                    } else {
                        Modifier.padding(horizontal = 24.dp)
                    },
                ),
        ) {
            LyricsPanel(
                state = state,
                subLines = translationUi.subLines,
                position = rememberPlayhead(state),
                isPlaying = state.isPlaying && !preview,
                onSeekToLine = onSeek,
                trackKey = state.currentSongId,
                translateCurrentLineOnly = translationUi.translateCurrentLineOnly,
                allowTranslation = translationUi.translationEnabled,
                positionNow = positionNow,
                active = active,
                fullBleed = false,
                modifier = Modifier.fillMaxSize(),
            )
        }

        val showTranslationButton = hasLyrics && translationUi.translationEnabled
        if (showTranslationButton || state.vocalModelAvailable) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (showTranslationButton) {
                    TranslationToggleButton(
                        state = translationUi.translationState,
                        showingTranslation = translationUi.showingTranslation,
                        enabled = true,
                        onClick = translationUi.toggleTranslation,
                        tint = ink,
                    )
                }
                if (state.vocalModelAvailable) {
                    VocalControlButton(
                        vocalLevel = state.vocalLevel,
                        onVocalLevelChange = onVocalLevelChange,
                        isProcessing = state.isVocalProcessing,
                        tint = ink,
                    )
                }
            }
        }
    }
}

/**
 * Miniature spinning vinyl disc used in the lyrics header when transitioning from Video mode
 * or in compact/landscape layouts where the main turntable isn't the morph source.
 */
@Composable
internal fun MiniSpinningVinyl(
    state: PlayerUiState,
    spinning: Boolean,
    preview: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation = remember { mutableFloatStateOf(0f) }
    val velocity = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(spinning) {
        if (!spinning && velocity.floatValue < 0.2f) {
            velocity.floatValue = 0f
            return@LaunchedEffect
        }
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - previous) / 1_000_000_000f).coerceIn(0f, 0.05f)
            previous = now
            val target = if (spinning) MINI_VINYL_TARGET_DEG_PER_SEC else 0f
            val tau = if (spinning) MINI_VINYL_SPIN_UP_TAU else MINI_VINYL_COAST_TAU
            velocity.floatValue += (target - velocity.floatValue) * (1f - exp(-dt / tau))
            rotation.floatValue = (rotation.floatValue + velocity.floatValue * dt) % 360f
            if (!spinning && velocity.floatValue < 0.2f) {
                velocity.floatValue = 0f
                break
            }
        }
    }

    val cd = stringResource(R.string.cd_album_artwork)
    Box(
        modifier = modifier
            .mochiPressDeform(scale = 0.90f)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics { contentDescription = cd },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { rotationZ = rotation.floatValue }
                .drawWithCache {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val r = size.minDimension / 2f
                    val base = Brush.radialGradient(
                        0f to Color(0xFF1A191D),
                        0.65f to Color(0xFF0C0C0E),
                        1f to Color(0xFF28272C),
                        center = c,
                        radius = r,
                    )
                    val groove = Stroke(0.7.dp.toPx())
                    onDrawBehind {
                        drawCircle(base, r, c)
                        drawCircle(Color.White.copy(alpha = 0.09f), r * 0.88f, c, style = groove)
                        drawCircle(Color.White.copy(alpha = 0.07f), r * 0.76f, c, style = groove)
                        drawCircle(Color.White.copy(alpha = 0.22f), r * 0.98f, c, style = groove)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            VinylCover(
                state = state,
                preview = preview,
                modifier = Modifier
                    .fillMaxSize(0.58f)
                    .clip(CircleShape),
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f
            drawCircle(
                brush = Brush.sweepGradient(
                    0.0f to Color.White.copy(alpha = 0.14f),
                    0.22f to Color.Transparent,
                    0.50f to Color.White.copy(alpha = 0.12f),
                    0.75f to Color.Transparent,
                    1.0f to Color.White.copy(alpha = 0.14f),
                    center = c,
                ),
                radius = r * 0.80f,
                center = c,
                style = Stroke(r * 0.40f),
            )
            drawCircle(Color.Black.copy(alpha = 0.75f), 2.8.dp.toPx(), c)
            drawCircle(Color(0xFFDCD9DC), 1.8.dp.toPx(), c)
        }
    }
}
