package com.soundly.ui.widgets

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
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
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import com.soundly.R
import com.soundly.data.repository.PlayerType
import com.soundly.player.PlayerUiState
import java.util.Locale
import kotlin.math.roundToInt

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

internal fun resolveWidgetDensity(context: Context): Float =
    runCatching { context.resources.displayMetrics.density }
        .getOrNull()
        ?.takeIf { it > 0f }
        ?: runCatching { Resources.getSystem().displayMetrics.density }.getOrDefault(2f).coerceAtLeast(1f)

@Composable
internal fun WidgetShowcaseCard(
    width: Dp,
    height: Dp,
    cornerRadius: Dp = 26.dp,
    palette: WidgetShowcasePalette,
    glow: Boolean = false,
    onClick: Action? = null,
    modifier: GlanceModifier = GlanceModifier,
    contentPadding: Dp = 14.dp,
    midStop: Float = if (glow) 0.30f else 0.28f,
    fadeStop: Float = if (glow) 0.54f else 0.52f,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val density = resolveWidgetDensity(context)
    val widthPx = (width.value * density).roundToInt().coerceAtLeast(2)
    val heightPx = (height.value * density).roundToInt().coerceAtLeast(2)
    val radiusPx = (cornerRadius.value * density).coerceAtLeast(0f)
    val surfaceBmp = WidgetArtRenderer.renderShowcaseSurface(
        widthPx = widthPx,
        heightPx = heightPx,
        radiusPx = radiusPx,
        palette = palette,
        glow = glow,
        midStop = midStop,
        fadeStop = fadeStop,
        strokeWidthPx = density,
    )
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .cornerRadius(cornerRadius)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
    ) {
        Image(
            provider = ImageProvider(surfaceBmp),
            contentDescription = null,
            modifier = GlanceModifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
        Box(
            modifier = GlanceModifier.fillMaxSize().padding(contentPadding),
            content = content,
        )
    }
}

@Composable
internal fun WidgetShowcaseBadge(
    label: String,
    palette: WidgetShowcasePalette,
    @DrawableRes iconRes: Int? = null,
    fonts: WidgetFonts = WidgetFonts.System,
    fontSize: TextUnit = 10.sp,
    maxWidth: Dp = 140.dp,
    modifier: GlanceModifier = GlanceModifier,
) {
    if (label.isBlank()) return
    Row(
        modifier = modifier
            .cornerRadius(999.dp)
            .background(ColorProvider(palette.badgeBackground))
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = null,
                modifier = GlanceModifier.size(12.dp),
                colorFilter = ColorFilter.tint(ColorProvider(palette.badgeContent)),
            )
            Spacer(GlanceModifier.width(4.dp))
        }
        // 0.7sp sobre 10sp equivale a 0.07em en TextPaint.letterSpacing.
        WidgetText(
            text = label,
            fonts = fonts,
            color = palette.badgeContent,
            fontSize = fontSize,
            maxWidth = maxWidth,
            weight = WidgetFontWeight.ExtraBold,
            maxLines = 1,
            letterSpacing = 0.07f,
        )
    }
}

@Composable
internal fun WidgetShowcasePlayButton(
    palette: WidgetShowcasePalette,
    onClick: Action,
    size: Dp = 42.dp,
    haloAlpha: Float = 1f,
    contentDescription: String? = null,
    modifier: GlanceModifier = GlanceModifier,
) {
    val context = LocalContext.current
    val density = resolveWidgetDensity(context)
    val innerPx = (size.value * density).roundToInt().coerceAtLeast(4)
    val haloPadPx = (8f * density).roundToInt().coerceAtLeast(2)
    val bmp = WidgetArtRenderer.renderShowcasePlayButton(
        context = context,
        sizePx = innerPx,
        haloPadPx = haloPadPx,
        palette = palette,
        haloAlpha = haloAlpha,
    )
    val resolvedCd = contentDescription
        ?: runCatching { context.getString(R.string.widget_play) }.getOrDefault("Play")
    Image(
        provider = ImageProvider(bmp),
        contentDescription = resolvedCd,
        modifier = modifier.size(size + 8.dp).clickable(onClick),
        contentScale = ContentScale.Fit,
    )
}

internal enum class WidgetCoverVariant {
    Spotlight,
    Mini,
}

internal fun showcaseCoverCornerRadius(
    size: Dp,
    variant: WidgetCoverVariant = if (size >= 82.dp) WidgetCoverVariant.Spotlight else WidgetCoverVariant.Mini,
): Dp {
    val ratio = when (variant) {
        WidgetCoverVariant.Spotlight -> 16f / 92f
        WidgetCoverVariant.Mini -> 14f / 72f
    }
    return size * ratio
}

@Composable
internal fun WidgetShowcaseCover(
    artwork: Bitmap?,
    size: Dp,
    palette: WidgetShowcasePalette,
    isPlaying: Boolean = false,
    variant: WidgetCoverVariant = if (size >= 82.dp) WidgetCoverVariant.Spotlight else WidgetCoverVariant.Mini,
    cornerRadius: Dp = showcaseCoverCornerRadius(size, variant),
    contentDescription: String? = null,
    onClick: Action? = null,
    modifier: GlanceModifier = GlanceModifier,
) {
    val context = LocalContext.current
    val density = resolveWidgetDensity(context)
    val sizePx = (size.value * density).roundToInt().coerceAtLeast(4)
    val radiusPx = (cornerRadius.value * density).coerceAtLeast(0f)
    val bmp = WidgetArtRenderer.renderShowcaseCover(
        artwork = artwork,
        sizePx = sizePx,
        radiusPx = radiusPx,
        palette = palette,
        showPlayingBars = isPlaying,
        strokeWidthPx = density,
        context = context,
    )
    Image(
        provider = ImageProvider(bmp),
        contentDescription = contentDescription,
        modifier = modifier
            .size(size)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
        contentScale = ContentScale.Fit,
    )
}

internal enum class WidgetTransportKind {
    Previous,
    Play,
    Pause,
    Next;

    companion object {
        fun playPause(isPlaying: Boolean): WidgetTransportKind =
            if (isPlaying) Pause else Play
    }
}

@DrawableRes
internal fun widgetFavoriteIconRes(playerType: PlayerType, isFavorite: Boolean): Int =
    if (playerType == PlayerType.MODERN) {
        if (isFavorite) R.drawable.ic_widget_star else R.drawable.ic_widget_star_border
    } else {
        if (isFavorite) R.drawable.ic_widget_heart else R.drawable.ic_widget_heart_outline
    }

@Composable
internal fun WidgetPlayerScrubber(
    positionMs: Long,
    durationMs: Long,
    activeInk: WidgetInk,
    fonts: WidgetFonts = WidgetFonts.System,
    timestampInk: WidgetInk? = activeInk,
    fallbackColor: Color = Color.White.copy(alpha = 0.74f),
    showTimestamps: Boolean = true,
    barWidthDp: Dp = 280.dp,
    barHeightDp: Dp = 6.dp,
) {
    val context = LocalContext.current
    val density = resolveWidgetDensity(context)
    val timeSize = context.homeTextSize(11f)
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val widthPx = (barWidthDp.value * density).roundToInt().coerceAtLeast(24)
    val heightPx = (barHeightDp.value * density).roundToInt().coerceAtLeast(4)
    val barBmp = WidgetArtRenderer.renderPlayerScrubber(
        widthPx = widthPx,
        heightPx = heightPx,
        progress = progress,
        ink = activeInk,
    )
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
                WidgetText(
                    text = formatWidgetDuration(positionMs),
                    fonts = fonts,
                    color = fallbackColor,
                    fontSize = timeSize,
                    maxWidth = 72.dp,
                    weight = WidgetFontWeight.Bold,
                    brush = timestampInk,
                )
                Spacer(GlanceModifier.defaultWeight())
                WidgetText(
                    text = if (durationMs > 0L) formatWidgetRemaining(positionMs, durationMs) else "0:00",
                    fonts = fonts,
                    color = fallbackColor,
                    fontSize = timeSize,
                    maxWidth = 72.dp,
                    weight = WidgetFontWeight.Bold,
                    align = TextAlign.End,
                    brush = timestampInk,
                )
            }
        }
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

