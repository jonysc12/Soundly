package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.media3.common.Player
import com.soundly.R
import com.soundly.player.PlayerUiState
import java.util.Locale

internal object WidgetStateKeys {
    val TITLE = stringPreferencesKey("title")
    val ARTIST = stringPreferencesKey("artist")
    val IS_PLAYING = booleanPreferencesKey("is_playing")
    val POSITION = longPreferencesKey("position_ms")
    val DURATION = longPreferencesKey("duration_ms")
    val IS_FAVORITE = booleanPreferencesKey("is_favorite")
    val IS_SHUFFLE = booleanPreferencesKey("is_shuffle")
    val REPEAT_MODE = intPreferencesKey("repeat_mode")
    val BG_COLOR = intPreferencesKey("bg_color")
    val REVISION = intPreferencesKey("revision")
    val CATALOG_REVISION = intPreferencesKey("catalog_revision")
}

internal fun mergePlayerStateWithPrefs(live: PlayerUiState, prefs: Preferences): PlayerUiState = live.copy(
    title = prefs[WidgetStateKeys.TITLE] ?: live.title,
    artist = prefs[WidgetStateKeys.ARTIST] ?: live.artist,
    isPlaying = prefs[WidgetStateKeys.IS_PLAYING] ?: live.isPlaying,
    positionMs = prefs[WidgetStateKeys.POSITION] ?: live.positionMs,
    durationMs = prefs[WidgetStateKeys.DURATION] ?: live.durationMs,
    isCurrentSongFavorite = prefs[WidgetStateKeys.IS_FAVORITE] ?: live.isCurrentSongFavorite,
    isShuffleEnabled = prefs[WidgetStateKeys.IS_SHUFFLE] ?: live.isShuffleEnabled,
    repeatMode = prefs[WidgetStateKeys.REPEAT_MODE] ?: live.repeatMode,
    currentBackgroundColor = prefs[WidgetStateKeys.BG_COLOR] ?: live.currentBackgroundColor,
)

internal fun formatWidgetDuration(ms: Long): String {
    val safeSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = safeSec / 60L
    val secs = safeSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

internal fun formatWidgetRemaining(positionMs: Long, durationMs: Long): String {
    val remaining = (durationMs - positionMs).coerceAtLeast(0L)
    return "-${formatWidgetDuration(remaining)}"
}

internal data class WidgetLyricsWindow(
    val previous: String?,
    val current: String,
    val next: String?,
    val isSynced: Boolean,
)

internal fun resolveCurrentLyricsWindow(uiState: PlayerUiState): WidgetLyricsWindow? {
    val synced = uiState.lyrics.syncedLines.filter { it.text.isNotBlank() }
    if (synced.isNotEmpty()) {
        val pos = uiState.positionMs
        var activeIdx = 0
        for (i in synced.indices) {
            val ts = synced[i].timestampMs ?: continue
            if (ts <= pos + 150L) activeIdx = i else break
        }
        return WidgetLyricsWindow(
            previous = synced.getOrNull(activeIdx - 1)?.text,
            current = synced[activeIdx].text,
            next = synced.getOrNull(activeIdx + 1)?.text,
            isSynced = true,
        )
    }
    val plainLines = uiState.lyrics.plainText
        ?.lineSequence()?.map { it.trim() }?.filter { it.isNotEmpty() }?.toList().orEmpty()
    if (plainLines.isNotEmpty()) {
        val fraction = if (uiState.durationMs > 0L) (uiState.positionMs.toFloat() / uiState.durationMs.toFloat()).coerceIn(0f, 0.99f) else 0f
        val idx = (fraction * plainLines.size).toInt().coerceIn(0, plainLines.lastIndex)
        return WidgetLyricsWindow(plainLines.getOrNull(idx - 1), plainLines[idx], plainLines.getOrNull(idx + 1), false)
    }
    return null
}

internal fun computeMatchedBgSize(size: DpSize, longEdgePx: Int = 340): Pair<Int, Int> {
    val w = size.width.value.coerceAtLeast(80f)
    val h = size.height.value.coerceAtLeast(56f)
    return if (w >= h) {
        val ratio = (h / w).coerceIn(0.22f, 1f)
        longEdgePx to (longEdgePx * ratio).toInt().coerceAtLeast(80)
    } else {
        val ratio = (w / h).coerceIn(0.45f, 1f)
        (longEdgePx * ratio).toInt().coerceAtLeast(120) to longEdgePx
    }
}

@Composable
internal fun WidgetCardFrame(
    cacheTag: String,
    cornerRadiusDp: Dp = 26.dp,
    baseColor: Int,
    artwork: Bitmap?,
    style: WidgetBackdropStyle,
    isDark: Boolean = true,
    paddingDp: Dp = 16.dp,
    onBackgroundClick: Action? = null,
    content: @Composable () -> Unit,
) {
    val size = LocalSize.current
    val (bgW, bgH) = computeMatchedBgSize(size)
    val bgBitmap = WidgetArtRenderer.renderCardBackground(
        cacheTag = cacheTag,
        widthPx = bgW,
        heightPx = bgH,
        baseColor = baseColor,
        artwork = artwork,
        style = style,
        isDark = isDark,
    )
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(cornerRadiusDp)
            .then(if (onBackgroundClick != null) GlanceModifier.clickable(onBackgroundClick) else GlanceModifier),
    ) {
        Image(
            provider = ImageProvider(bgBitmap),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize().cornerRadius(cornerRadiusDp),
            contentScale = ContentScale.Crop,
        )
        Box(
            modifier = GlanceModifier.fillMaxSize().padding(paddingDp),
            content = content,
        )
    }
}

@Composable
internal fun WidgetIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    tint: Color,
    onClick: Action,
    buttonSize: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    backgroundColor: Color? = null,
) {
    Box(
        modifier = GlanceModifier
            .size(buttonSize)
            .cornerRadius(buttonSize / 2)
            .then(if (backgroundColor != null) GlanceModifier.background(ColorProvider(backgroundColor)) else GlanceModifier)
            .clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = contentDescription,
            modifier = GlanceModifier.size(iconSize),
            colorFilter = ColorFilter.tint(ColorProvider(tint)),
        )
    }
}

/**
 * Exact MiniPlayPauseButton from MiniPlayer.kt: circular progress ring wrapping Play/Pause!
 */
@Composable
internal fun WidgetRingPlayButton(
    context: Context,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    tokens: WidgetThemeTokens,
    onClick: Action,
    sizeDp: Dp = 40.dp,
    bgColor: Color = tokens.pillFill,
    inkColor: Color = tokens.primaryText,
) {
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val bmp = WidgetArtRenderer.renderMiniProgressPlayButton(
        context = context,
        isPlaying = isPlaying,
        progress = progress,
        sizePx = 112,
        bgColor = bgColor,
        inkColor = inkColor,
    )
    Image(
        provider = ImageProvider(bmp),
        contentDescription = context.getString(R.string.widget_play_pause_cd),
        modifier = GlanceModifier.size(sizeDp).clickable(onClick),
        contentScale = ContentScale.Fit,
    )
}

/**
 * Exact ShowcasePlayCircleButton from CloudHomeComponents.kt: solid button inside translucent halo!
 */
@Composable
internal fun WidgetHaloPlayButton(
    context: Context,
    tokens: WidgetThemeTokens,
    onClick: Action,
    sizeDp: Dp = 38.dp,
) {
    val bmp = WidgetArtRenderer.renderShowcasePlayHalo(
        context = context,
        sizePx = 112,
        buttonBg = tokens.playCircleBg,
        iconTint = tokens.playCircleFg,
        haloColor = tokens.playHaloColor,
    )
    Image(
        provider = ImageProvider(bmp),
        contentDescription = context.getString(R.string.widget_play),
        modifier = GlanceModifier.size(sizeDp).clickable(onClick),
        contentScale = ContentScale.Fit,
    )
}

@Composable
internal fun WidgetRepeatIconButton(
    context: Context,
    repeatMode: Int,
    tokens: WidgetThemeTokens,
    onClick: Action,
    buttonSize: Dp = 32.dp,
    iconSize: Dp = 18.dp,
) {
    val iconRes = if (repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat
    val active = repeatMode != Player.REPEAT_MODE_OFF
    WidgetIconButton(
        iconRes = iconRes,
        contentDescription = context.getString(R.string.widget_repeat_cd),
        tint = if (active) tokens.primaryText else tokens.mutedText,
        onClick = onClick,
        buttonSize = buttonSize,
        iconSize = iconSize,
        backgroundColor = if (active) tokens.pillFill else null,
    )
}

/**
 * Exact ThinSlider + ScrubberTimestampsRow from ModernPlayerControls.kt (elapsed left, -remaining right!).
 */
@Composable
internal fun WidgetThinScrubber(
    positionMs: Long,
    durationMs: Long,
    tokens: WidgetThemeTokens,
    showTimestamps: Boolean = true,
    barWidthPx: Int = 340,
    barHeightPx: Int = 12,
    barHeightDp: Dp = 5.dp,
) {
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val barBmp = WidgetArtRenderer.renderCapsuleProgress(barWidthPx, barHeightPx, progress, tokens.progressFill, tokens.progressTrack)
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Image(
            provider = ImageProvider(barBmp),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxWidth().height(barHeightDp),
            contentScale = ContentScale.FillBounds,
        )
        if (showTimestamps) {
            Spacer(GlanceModifier.height(4.dp))
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatWidgetDuration(positionMs),
                    style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 11.sp),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    text = if (durationMs > 0L) formatWidgetRemaining(positionMs, durationMs) else "0:00",
                    style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 11.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Real Soundly session header used on catalog widgets:
 * circular user avatar (local/guest/YouTube Music) + title + live mode chip ("LOCAL" / "INVITADO" / "YT MUSIC").
 */
@Composable
internal fun WidgetSessionHeader(
    context: Context,
    title: String,
    session: WidgetSessionState,
    tokens: WidgetThemeTokens,
    trailingActionIconRes: Int? = null,
    trailingActionCd: String? = null,
    trailingAction: Action? = null,
    onTitleClick: Action? = null,
) {
    val avatarBmp = WidgetArtRenderer.renderProfileAvatar(
        context = context,
        avatar = session.avatarBitmap,
        displayName = session.displayName,
        sizePx = 72,
        isDark = tokens.isDark,
    )
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(avatarBmp),
            contentDescription = session.displayName,
            modifier = GlanceModifier.size(28.dp).clickable(WidgetLaunchRequests.action(context, WidgetDestination.AccountCenter)),
            contentScale = ContentScale.Crop,
        )
        Spacer(GlanceModifier.width(9.dp))
        Column(
            modifier = GlanceModifier.defaultWeight()
                .then(if (onTitleClick != null) GlanceModifier.clickable(onTitleClick) else GlanceModifier),
        ) {
            Text(
                text = title,
                style = TextStyle(color = ColorProvider(tokens.primaryText), fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                text = "${session.displayName} · ${session.modeLabel}",
                style = TextStyle(color = ColorProvider(tokens.mutedText), fontSize = 10.sp),
                maxLines = 1,
            )
        }
        if (trailingActionIconRes != null && trailingAction != null) {
            WidgetIconButton(
                iconRes = trailingActionIconRes,
                contentDescription = trailingActionCd.orEmpty(),
                tint = tokens.primaryText,
                onClick = trailingAction,
                buttonSize = 28.dp,
                iconSize = 15.dp,
                backgroundColor = tokens.pillFill,
            )
        }
    }
}

/** Exact MediaTypeBadge from CloudHomeComponents.kt. */
@Composable
internal fun WidgetMediaBadge(
    label: String,
    tokens: WidgetThemeTokens,
    @DrawableRes iconRes: Int? = null,
) {
    Row(
        modifier = GlanceModifier
            .cornerRadius(99.dp)
            .background(ColorProvider(tokens.badgeFill))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = null,
                modifier = GlanceModifier.size(10.dp),
                colorFilter = ColorFilter.tint(ColorProvider(tokens.badgeContent)),
            )
            Spacer(GlanceModifier.width(4.dp))
        }
        Text(
            text = label.uppercase(Locale.getDefault()),
            style = TextStyle(color = ColorProvider(tokens.badgeContent), fontSize = 9.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

/** Bare-number Artist.png-style track row (no boxy rank squares!). */
@Composable
internal fun WidgetSoundlyTrackRow(
    title: String,
    artist: String,
    artworkBmp: Bitmap,
    tokens: WidgetThemeTokens,
    onClick: Action,
    thumbSize: Dp = 40.dp,
    rank: Int? = null,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .cornerRadius(12.dp)
            .background(ColorProvider(if (isCurrent) tokens.pillFill else Color.Transparent))
            .clickable(onClick)
            .padding(horizontal = 4.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Box(
                modifier = GlanceModifier.width(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = rank.toString(),
                    style = TextStyle(
                        color = ColorProvider(if (isCurrent) tokens.accentColor else tokens.mutedText),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(6.dp))
        }
        Image(
            provider = ImageProvider(artworkBmp),
            contentDescription = title,
            modifier = GlanceModifier.size(thumbSize),
            contentScale = ContentScale.Crop,
        )
        Spacer(GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = title,
                style = TextStyle(
                    color = ColorProvider(if (isCurrent) tokens.accentColor else tokens.primaryText),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Text(
                text = artist,
                style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 11.sp),
                maxLines = 1,
            )
        }
        if (isCurrent) {
            Spacer(GlanceModifier.width(6.dp))
            Image(
                provider = ImageProvider(WidgetArtRenderer.renderEqBarsBadge(tokens.primaryText, isPlaying, 28, 22)),
                contentDescription = null,
                modifier = GlanceModifier.width(14.dp).height(11.dp),
            )
        }
    }
}

@Composable
internal fun WidgetEmptyCatalog(
    context: Context,
    message: String,
    tokens: WidgetThemeTokens,
    actionLabel: String,
    onAction: Action,
) {
    Column(
        modifier = GlanceModifier.fillMaxSize().padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            provider = ImageProvider(R.drawable.mono_soundly_logo),
            contentDescription = null,
            modifier = GlanceModifier.size(26.dp),
            colorFilter = ColorFilter.tint(ColorProvider(tokens.secondaryText)),
        )
        Spacer(GlanceModifier.height(6.dp))
        Text(
            text = message,
            style = TextStyle(color = ColorProvider(tokens.secondaryText), fontSize = 12.sp, textAlign = TextAlign.Center),
            maxLines = 2,
        )
        Spacer(GlanceModifier.height(8.dp))
        Box(
            modifier = GlanceModifier
                .cornerRadius(99.dp)
                .background(ColorProvider(tokens.playCircleBg))
                .clickable(onAction)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = actionLabel,
                style = TextStyle(color = ColorProvider(tokens.playCircleFg), fontSize = 11.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
    }
}
