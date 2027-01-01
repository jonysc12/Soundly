package com.soundly.ui.componentes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import ui.feice.mochi.effect.elastic.mochiPressDeform
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import com.soundly.R
import com.soundly.ui.componentes.ai.DirectorCaption
import com.soundly.ui.componentes.ai.LocalDirecting
import com.soundly.ui.theme.SoundlyMochiSurface
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** The three playback modes the capsule swaps into while the queue is up. */
object RepeatModes {
    const val OFF = 0
    const val ALL = 1
    const val ONE = 2
}

/**
 * "Playing from …" — what the player is playing *out of*, in the words the
 * caption uses.
 */
internal fun modernPlayerPlayingFromText(album: String?, fallback: String = "Queue"): String =
    if (album.isNullOrBlank()) fallback else album

/**
 * The small caption naming what the player is playing out of. Tappable, back
 * to that place. While Soundly directs it says so instead, and opens the chat.
 */
@Composable
internal fun PlaybackOriginCaption(
    text: String,
    onClick: () -> Unit,
    textAlign: TextAlign,
    contentPadding: androidx.compose.foundation.layout.PaddingValues,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalPlayerChrome.current
    val style = MaterialTheme.typography.labelSmall.copy(
        shadow = Shadow(
            color = Color.Black.copy(alpha = if (chrome) 0.22f else 0.45f),
            offset = Offset(0f, 1f),
            blurRadius = if (chrome) 2.5f else 4f,
        ),
    )
    val color = if (chrome) chromeWhite(CHROME_FULL_ALPHA) else LocalPlayerTint.current
    LocalDirecting.current?.let { directing ->
        DirectorCaption(
            directing = directing,
            style = style,
            color = color,
            contentPadding = contentPadding,
            isCentered = textAlign == TextAlign.Center,
            modifier = modifier,
            textModifier = Modifier.additiveChrome(chrome),
        )
        return
    }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = textAlign,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(contentPadding)
            .additiveChrome(chrome),
    )
}

@Composable
internal fun modernPlaybackOrigin(queueTitle: String?, album: String?): String {
    val source = queueTitle?.takeIf { it.isNotBlank() }
        ?: modernPlayerPlayingFromText(album, stringResource(R.string.nav_library))
    return stringResource(R.string.modern_player_playing_from, source)
}

internal const val MODERN_VIDEO_ASPECT = 16f / 9f

/** Samples the top of the already decoded cover once, where the white system icons sit. */
internal fun modernHeaderShade(art: android.graphics.Bitmap?): Float {
    if (art == null || art.isRecycled || art.config == android.graphics.Bitmap.Config.HARDWARE) return 0.22f
    val y = (art.height - 1) / 8
    val brightest = (1..7).maxOf { column ->
        val x = ((art.width - 1) * column) / 8
        androidx.core.graphics.ColorUtils.calculateLuminance(art.getPixel(x, y))
    }
    return (0.08f + brightest.toFloat() * 0.36f).coerceIn(0.08f, 0.44f)
}

internal fun modernFormatLabel(output: com.soundly.player.AudioOutputSnapshot): String? {
    val mime = output.mimeType?.takeIf { it.isNotBlank() } ?: return null
    val lower = mime.lowercase()
    val isLosslessCodec = lower.contains("flac") ||
        lower.contains("alac") ||
        lower.contains("wav") ||
        lower.contains("raw") ||
        lower.contains("pcm") ||
        lower.contains("dsd")
    val sampleRate = output.inputSampleRateHz ?: 0
    val isHiRes = sampleRate > 48_000
    // Igual que en BitChord, no mostramos formatos comprimidos estándar (AAC · 44.1 kHz, Opus, MP3)
    // de forma permanente bajo la barra; ese hueco se reserva para Lossless / Hi-Res y "Mezclando".
    if (!isLosslessCodec && !isHiRes) return null
    val format = codecLabel(mime)
    val rate = sampleRate.takeIf { it > 0 }?.let(com.soundly.player.AudioOutputStatus::formatSampleRate)
    return if (rate == null) format else "$format · $rate"
}

@Composable
internal fun ModernOutputFooter(name: String, icon: ImageVector, onOpenOutput: () -> Unit) {
    val chromeRow = brightRowChrome()
    val chromeInk = brightRowInk()
    Spacer(Modifier.height(18.dp))
    Row(
        Modifier.fillMaxWidth().height(20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            null,
            tint = chromeInk,
            modifier = Modifier.size(14.dp).then(chromeRow),
        )
        Spacer(Modifier.width(6.dp))
        OutputCaption(text = name, onOpenOutput = onOpenOutput)
    }
}

/** Playback format between the elapsed and remaining times. */
@Composable
internal fun ModernQualityLabel(
    modifier: Modifier = Modifier,
    text: String? = null,
) {
    if (text == null) return
    val chrome = LocalPlayerChrome.current
    val chromeRow = brightRowChrome()
    val ink = if (chrome) brightRowInk() else LocalPlayerTint.current.copy(alpha = 0.45f)
    val style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
    )
    val highQuality = remember(text) {
        text.contains("FLAC", ignoreCase = true) ||
            text.contains("ALAC", ignoreCase = true) ||
            text.contains("WAV", ignoreCase = true) ||
            text.contains("DSD", ignoreCase = true) ||
            text.contains("PCM", ignoreCase = true) ||
            text.contains("Lossless", ignoreCase = true) ||
            text.contains("Hi-Res", ignoreCase = true) ||
            text.contains("kHz", ignoreCase = true)
    }
    Row(
        modifier = modifier.fillMaxWidth(0.52f).then(chromeRow),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (highQuality) {
            ShimmerText(
                text = text,
                style = style,
                color = ink,
            )
        } else {
            Text(
                text = text,
                style = style,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ShimmerText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    durationMillis: Int = 2200,
) {
    val clock = rememberAmbientClock(frameMs = AMBIENT_SMOOTH_FRAME_MS)
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val band = size.width * 0.45f
                val phase = -0.35f + 1.7f * ambientPhase(clock.longValue, durationMillis)
                val startX = phase * size.width - band * 0.5f
                if (startX < size.width && startX + band > 0f && size.width > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.5f to Color.White.copy(alpha = 0.65f),
                            1f to Color.Transparent,
                            startX = startX,
                            endX = startX + band,
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                }
            },
    )
}



/**
 * Lyrics, the capsule, and the queue — the row both layouts end on.
 * Exact replication of BitChord's PlayerActionRow with BitChordIcons.
 *
 * The capsule swaps: output normally, the three playback modes while the queue
 * is up, since that is when they are what you are about to reach for. With the
 * queue up the lyrics glyph steps aside and the capsule slides over into its
 * place, leaving the queue glyph — lit — as the way back.
 */
@Composable
internal fun PlayerActionRow(
    lyricsOpen: Boolean,
    queueOpen: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    autoplayEnabled: Boolean,
    hasUserQueue: Boolean,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onOpenOutput: () -> Unit,
    hasLyrics: Boolean,
    videoAllowed: Boolean = true,
    musicVideoEnabled: Boolean = false,
    onToggleMusicVideo: (Boolean) -> Unit = {},
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val widestRow = BOTTOM_ACTION_SIZE * 2 + pillWidth(3)
        val edgeInset = ((maxWidth - widestRow) / 4).coerceAtLeast(0.dp)
        val toStart = animateFloatAsState(
            targetValue = if (queueOpen) 1f else 0f,
            animationSpec = tween(PILL_SLIDE_MS, easing = FastOutSlowInEasing),
            label = "playerBottomPillSlide",
        )
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = edgeInset),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Gone while the queue is up: the playback modes take its place.
            AnimatedVisibility(
                visible = !queueOpen,
                enter = fadeIn(tween(180, delayMillis = 120)),
                exit = fadeOut(tween(120)),
                modifier = Modifier.align(Alignment.CenterStart),
            ) {
                BottomGlyph(
                    icon = BitChordIcons.LyricsQuote,
                    contentDescription = if (lyricsOpen) "Close lyrics" else "Open lyrics",
                    onClick = onToggleLyrics,
                    highlighted = lyricsOpen && hasLyrics,
                )
            }
            AnimatedContent(
                modifier = Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0))
                    layout(constraints.maxWidth, placeable.height) {
                        val centred = (constraints.maxWidth - placeable.width) / 2f
                        placeable.place((centred * (1f - toStart.value)).roundToInt(), 0)
                    }
                },
                targetState = queueOpen,
                transitionSpec = {
                    (fadeIn(tween(180, delayMillis = 140)) togetherWith fadeOut(tween(140)))
                        .using(SizeTransform(clip = false) { _, _ -> tween(220) })
                },
                label = "playerBottomPill",
            ) { showQueueModes ->
                if (showQueueModes) {
                    Pill {
                        PillSegment(
                            icon = BitChordIcons.Shuffle,
                            contentDescription = if (shuffleEnabled) "Shuffle on" else "Shuffle off",
                            onClick = onToggleShuffle,
                            highlighted = shuffleEnabled,
                        )
                        PillDivider()
                        PillSegment(
                            icon = if (repeatMode == RepeatModes.ONE) null else BitChordIcons.Repeat,
                            label = if (repeatMode == RepeatModes.ONE) "1" else null,
                            contentDescription = when (repeatMode) {
                                RepeatModes.ONE -> "Repeat one"
                                RepeatModes.ALL -> "Repeat all"
                                else -> "Repeat off"
                            },
                            onClick = onCycleRepeat,
                            highlighted = repeatMode != RepeatModes.OFF,
                        )
                        PillDivider()
                        PillSegment(
                            icon = BitChordIcons.Infinity,
                            contentDescription = if (autoplayEnabled) "AutoPlay on" else "AutoPlay off",
                            onClick = onToggleAutoplay,
                            highlighted = autoplayEnabled,
                        )
                    }
                } else {
                    OutputPill(
                        onOutput = onOpenOutput,
                        videoAllowed = videoAllowed,
                        musicVideoEnabled = musicVideoEnabled,
                        onToggleMusicVideo = onToggleMusicVideo,
                    )
                }
            }
            Box(Modifier.align(Alignment.CenterEnd)) {
                BottomGlyph(
                    icon = BitChordIcons.Queue,
                    contentDescription = "Up next",
                    onClick = onToggleQueue,
                    highlighted = queueOpen,
                )
            }
        }
    }
}

/**
 * Translucent circular button used for the track menu and the like control.
 */
@Composable
internal fun CircleGlyph(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    active: Boolean = false,
    size: Dp = 36.dp,
    frosted: Boolean = true,
) {
    val chrome = LocalPlayerChrome.current
    val playerBackdrop = LocalPlayerMochiBackdrop.current
    val discColor = discFillColor(active)
    val rimMod = if (chrome) {
        Modifier.glassRim(CircleShape)
    } else {
        Modifier.background(Color.Transparent)
    }
    val innerContent: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .then(rimMod)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .vibrantChrome(chrome)
                    .drawBehind { drawCircle(discColor) },
            )
            Crossfade(
                targetState = icon,
                animationSpec = tween(durationMillis = 180),
                label = "playerMenuGlyph",
            ) { glyph ->
                Icon(
                    imageVector = glyph,
                    contentDescription = contentDescription,
                    tint = if (chrome) chromeWhite(0.96f) else Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }

    if (chrome && frosted) {
        SoundlyMochiSurface(
            modifier = Modifier
                .size(size)
                .mochiPressDeform(scale = 0.90f),
            shape = CircleShape,
            cornerRadius = size / 2,
            surfaceColor = GlassFrostBase,
            isDark = true,
            backdrop = playerBackdrop,
            forceFrosted = true,
            tint = GlassFrostBase.copy(alpha = 0.22f),
            solidAlpha = 0.42f * 0.60f,
            borderAlpha = 0f,
            shadowVisibility = { 0f },
            contentAlignment = Alignment.Center,
        ) {
            innerContent()
        }
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .mochiPressDeform(scale = 0.90f),
            contentAlignment = Alignment.Center,
        ) {
            innerContent()
        }
    }
}

internal val BOTTOM_ACTION_SIZE = 44.dp

/** One half of the output capsule — wider than it is tall. */
private val PILL_SEGMENT_WIDTH = 64.dp

/** How long the capsule takes to cross the row as the queue opens, and back. */
private const val PILL_SLIDE_MS = 320

private val PILL_HEADPHONES_SIZE = 23.dp
private val PILL_PARTY_SIZE = 22.dp
private val PILL_ICON_SIZE = 24.dp

/** How wide a capsule of [segments] comes out, dividers included. */
private fun pillWidth(segments: Int): Dp =
    PILL_SEGMENT_WIDTH * segments + 1.dp * (segments - 1)

/** A row of controls joined into one frosted-blur capsule without an outer border. */
@Composable
private fun Pill(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val chrome = LocalPlayerChrome.current
    val playerBackdrop = LocalPlayerMochiBackdrop.current
    SoundlyMochiSurface(
        modifier = modifier.height(BOTTOM_ACTION_SIZE),
        shape = CircleShape,
        cornerRadius = BOTTOM_ACTION_SIZE / 2,
        surfaceColor = GlassFrostBase,
        isDark = true,
        backdrop = playerBackdrop,
        forceFrosted = true,
        tint = GlassFrostBase.copy(alpha = 0.28f),
        solidAlpha = 0.46f * 0.60f,
        borderAlpha = 0f,
        shadowVisibility = { 0f },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (chrome) {
                Box(
                    Modifier
                        .matchParentSize()
                        .vibrantChrome(true)
                        .background(VibrantChromeInk.copy(alpha = 0.12f)),
                )
            }
            Row(
                modifier = Modifier.fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

@Composable
private fun PillDivider() {
    val chrome = LocalPlayerChrome.current
    Box(
        Modifier
            .width(1.dp)
            .fillMaxHeight()
            .additiveChrome(chrome)
            .background(Color.White.copy(alpha = 0.18f)),
    )
}

/**
 * Mode capsule shared by Modern & Vinyl players:
 * - Left segment always reflects the currently selected mode (Audio = MusicNote, Video = SmartDisplay).
 * - Right segment shows Person at rest (tapping opens audio output/device control).
 * - Tapping the left segment reveals the alternate mode (Video when in Audio, Audio when in Video)
 *   on the right segment for 3 seconds. Tapping that revealed icon within 3 seconds switches to it
 *   and restores Person on the right; otherwise it automatically returns to Person after 3 seconds.
 */
@Composable
internal fun OutputPill(
    onOutput: () -> Unit,
    videoAllowed: Boolean,
    musicVideoEnabled: Boolean,
    onToggleMusicVideo: (Boolean) -> Unit,
) {
    if (!videoAllowed) {
        Pill {
            PillSegment(
                icon = Icons.Rounded.Person,
                contentDescription = stringResource(R.string.pipeline_output_device),
                onClick = onOutput,
            )
        }
        return
    }

    val haptic = LocalHapticFeedback.current
    var modePickerOpen by remember { mutableStateOf(false) }
    var pickerTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(modePickerOpen, pickerTick) {
        if (modePickerOpen) {
            kotlinx.coroutines.delay(3000L)
            modePickerOpen = false
        }
    }

    val leftIcon = if (musicVideoEnabled) Icons.Rounded.SmartDisplay else Icons.Rounded.MusicNote
    val alternateIcon = if (musicVideoEnabled) Icons.Rounded.MusicNote else Icons.Rounded.SmartDisplay
    val rightIcon = if (modePickerOpen) alternateIcon else Icons.Rounded.Person

    Pill {
        PillSegment(
            icon = leftIcon,
            iconSize = PILL_HEADPHONES_SIZE,
            contentDescription = if (musicVideoEnabled) "Video mode" else "Song mode",
            highlighted = !modePickerOpen,
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                modePickerOpen = true
                pickerTick++
            },
        )
        PillDivider()
        PillSegment(
            icon = rightIcon,
            iconSize = PILL_PARTY_SIZE,
            contentDescription = when {
                modePickerOpen && musicVideoEnabled -> "Switch to song"
                modePickerOpen -> "Switch to video"
                else -> stringResource(R.string.pipeline_output_device)
            },
            highlighted = modePickerOpen,
            onClick = {
                if (modePickerOpen) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleMusicVideo(!musicVideoEnabled)
                    modePickerOpen = false
                } else {
                    onOutput()
                }
            },
            width = PILL_SEGMENT_WIDTH,
        )
    }
}

/**
 * One control inside a [Pill] — [BottomGlyph]'s twin, squared off.
 */
@Composable
private fun PillSegment(
    contentDescription: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    iconSize: Dp = PILL_ICON_SIZE,
    label: String? = null,
    highlighted: Boolean = false,
    width: Dp = PILL_SEGMENT_WIDTH,
) {
    val chrome = LocalPlayerChrome.current
    val bgColor by animateColorAsState(
        targetValue = if (highlighted) Color.White.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "pillSegmentBg",
    )
    val tint by animateColorAsState(
        targetValue = when {
            chrome && highlighted -> Color.White.copy(alpha = 0.92f)
            chrome -> brightRowInk()
            else -> LocalPlayerTint.current.copy(alpha = if (highlighted) 1f else 0.72f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "pillSegmentTint",
    )
    Box(
        modifier = Modifier
            .width(width)
            .height(BOTTOM_ACTION_SIZE)
            .mochiPressDeform(scale = 0.90f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        if (bgColor.alpha > 0.005f) {
            Box(
                Modifier
                    .matchParentSize()
                    .additiveChrome(chrome)
                    .background(bgColor),
            )
        }
        val iconChrome = if (chrome && !highlighted) brightRowChrome() else Modifier
        if (icon != null) {
            AnimatedContent(
                targetState = icon,
                transitionSpec = {
                    (scaleIn(
                        initialScale = 0.66f,
                        animationSpec = spring(dampingRatio = 0.66f, stiffness = 460f),
                    ) + fadeIn(tween(170))) togetherWith (scaleOut(
                        targetScale = 0.72f,
                        animationSpec = tween(120),
                    ) + fadeOut(tween(120)))
                },
                label = "pillSegmentIcon",
            ) { currentIcon ->
                Icon(
                    imageVector = currentIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(iconSize).then(iconChrome),
                )
            }
        } else if (label != null) {
            Text(
                text = label,
                color = tint,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = iconChrome,
            )
        }
    }
}

@Composable
internal fun BottomGlyph(
    icon: ImageVector?,
    contentDescription: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(BOTTOM_ACTION_SIZE)
            .mochiPressDeform(scale = 0.88f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            VibrantBottomTileBox(
                selected = highlighted,
                size = BOTTOM_ACTIVE_TILE_SIZE,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/** The output caption under the bottom row. */
@Composable
internal fun OutputCaption(
    text: String,
    onOpenOutput: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chromeRow = brightRowChrome()
    val chromeInk = brightRowInk()
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = chromeInk,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clickable(onClick = onOpenOutput)
            .then(chromeRow),
    )
}
