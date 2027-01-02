package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private const val MAX_WIDGET_FONT_SCALE = 1.15f
private const val TITLE_LINE_HEIGHT = 1.2f
internal val HomeWidgetCorner = 28.dp

/** Reparto de un widget de Inicio según el tamaño que le da el lanzador. */
internal class HomeWidgetLayout(size: DpSize) {
    val isNarrow = size.width < 235.dp
    val isShort = size.height < 150.dp
    val margin: Dp = if (isNarrow || isShort) 12.dp else 16.dp
    val width: Dp = size.width - margin * 2
    val height: Dp = size.height - margin * 2
    val headerHeight: Dp = if (isNarrow) 24.dp else 34.dp
    val headerGap: Dp = if (isNarrow) 8.dp else 10.dp
    val showsHeader = !isShort
    val bodyHeight: Dp = if (showsHeader) height - headerHeight - headerGap else height
}

/**
 * Tamaño de texto que sigue el ajuste del teléfono, pero con tope: en un widget no se puede
 * desplazar lo que no cabe.
 */
internal fun Context.homeTextSize(size: Float): TextUnit {
    val scale = resources.configuration.fontScale.takeIf { it > 0f } ?: 1f
    return (size * minOf(scale, MAX_WIDGET_FONT_SCALE) / scale).sp
}

private fun Context.homeTextPaint(fonts: WidgetFonts, weight: WidgetFontWeight, size: Float) = TextPaint().apply {
    typeface = fonts.resolvePaintStyle(weight).first
    textSize = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_SP,
        homeTextSize(size).value,
        resources.displayMetrics,
    )
}

/** Alto que ocupará el texto, para repartir el espacio antes de dibujarlo. */
internal fun Context.homeTextHeight(
    fonts: WidgetFonts,
    weight: WidgetFontWeight,
    size: Float,
    lines: Int = 1,
): Dp {
    val paint = homeTextPaint(fonts, weight, size)
    val metrics = paint.fontMetrics
    val firstLine = metrics.bottom - metrics.top
    val otherLines = (lines - 1) * paint.textSize * TITLE_LINE_HEIGHT
    return (ceil(firstLine + otherLines + 2f) / resolveWidgetDensity(this)).dp
}

internal fun Context.homeTextFits(
    text: String,
    fonts: WidgetFonts,
    weight: WidgetFontWeight,
    size: Float,
    width: Dp,
): Boolean = homeTextPaint(fonts, weight, size).measureText(text) + 3f <= width.value * resolveWidgetDensity(this)

internal fun Context.homeTextWidth(text: String, fonts: WidgetFonts, weight: WidgetFontWeight, size: Float): Dp =
    (ceil(homeTextPaint(fonts, weight, size).measureText(text) + 3f) / resolveWidgetDensity(this)).dp

/** Cuántas líneas ocupa partiendo solo entre palabras; muchas si alguna palabra no cabe entera. */
internal fun Context.homeTextLines(text: String, fonts: WidgetFonts, weight: WidgetFontWeight, size: Float, width: Dp): Int {
    val paint = homeTextPaint(fonts, weight, size)
    val room = width.value * resolveWidgetDensity(this) - 3f
    var lines = 1
    var line = ""
    for (word in text.split(' ')) {
        if (paint.measureText(word) > room) return Int.MAX_VALUE
        val longer = if (line.isEmpty()) word else "$line $word"
        if (paint.measureText(longer) <= room) line = longer else { lines++; line = word }
    }
    return lines
}

/** Dos líneas solo si hacen falta y ninguna palabra se partiría por la mitad. */
internal fun Context.homeTitleLines(
    text: String,
    fonts: WidgetFonts,
    weight: WidgetFontWeight,
    size: Float,
    width: Dp,
): Int {
    if (homeTextFits(text, fonts, weight, size, width)) return 1
    val words = text.split(' ')
    return if (words.size > 1 && words.all { homeTextFits(it, fonts, weight, size, width) }) 2 else 1
}

@Composable
internal fun HomeText(
    context: Context,
    text: String,
    fonts: WidgetFonts,
    color: Color,
    size: Float,
    maxWidth: Dp,
    weight: WidgetFontWeight = WidgetFontWeight.Regular,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
    brush: WidgetInk? = null,
) {
    val sp = context.homeTextSize(size)
    WidgetText(
        text = text,
        fonts = fonts,
        color = color,
        fontSize = sp,
        maxWidth = maxWidth,
        weight = weight,
        maxLines = maxLines,
        align = align,
        lineHeight = if (maxLines > 1) (sp.value * TITLE_LINE_HEIGHT).sp else null,
        brush = brush,
    )
}

/** Color del título de la canción que suena: el `primary` de la app, legible sobre la tarjeta. */
internal fun homePrimary(session: WidgetSessionState): Color {
    val palette = WidgetArtRenderer.showcasePalette(session, null)
    if (session.seedColor == 0) return palette.titleColor
    val seed = Color(session.seedColor).copy(alpha = 1f)
    return if (session.isDark) {
        ensureContrastByLightening(seed, wcagLuminance(palette.homeBackground))
    } else if (wcagContrastRatio(seed, palette.homeBackground) >= WidgetInk.MIN_CONTRAST_RATIO) {
        seed
    } else {
        palette.titleColor
    }
}

/** Reproduce una canción del catálogo dentro de la lista de la que salió. */
@UnstableApi
internal fun playCatalogSong(song: WidgetSongItem, source: String): Action = actionRunCallback<PlayCatalogSongAction>(
    actionParametersOf(
        PlayCatalogSongAction.KEY_SONG_ID to song.id,
        PlayCatalogSongAction.KEY_SOURCE to source,
        PlayCatalogSongAction.KEY_IS_CLOUD to song.isCloud,
        PlayCatalogSongAction.KEY_CLOUD_ID to song.cloudId,
        PlayCatalogSongAction.KEY_VIDEO_URL to song.videoUrl,
        PlayCatalogSongAction.KEY_TITLE to song.title,
        PlayCatalogSongAction.KEY_ARTIST to song.artist,
        PlayCatalogSongAction.KEY_THUMB to song.thumbnailUrl,
    )
)

/** Superficie lisa de los mosaicos de Inicio: sin acento ni borde. */
private fun homeSurfacePalette(session: WidgetSessionState): WidgetShowcasePalette =
    WidgetArtRenderer.showcasePalette(session, null).let {
        it.copy(
            cardBackground = it.surface,
            cardBorderStart = Color.Transparent,
            cardBorderMid = Color.Transparent,
        )
    }

@Composable
internal fun HomeWidgetFrame(
    session: WidgetSessionState,
    padding: Dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(HomeWidgetCorner)
            .background(ColorProvider(WidgetArtRenderer.homeBackground(session)))
            .padding(padding),
        content = content,
    )
}

/** Marco con el título de la sección encima, como cada bloque de Inicio. */
@UnstableApi
@Composable
internal fun HomeSectionFrame(
    context: Context,
    title: String,
    session: WidgetSessionState,
    layout: HomeWidgetLayout,
    onTitleClick: Action,
    content: @Composable () -> Unit,
) {
    HomeWidgetFrame(session, layout.margin) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            if (layout.showsHeader) {
                HomeHeader(context, title, session, layout, onTitleClick)
                Spacer(GlanceModifier.height(layout.headerGap))
            }
            Box(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), content = content)
        }
    }
}

@UnstableApi
@Composable
private fun HomeHeader(
    context: Context,
    title: String,
    session: WidgetSessionState,
    layout: HomeWidgetLayout,
    onTitleClick: Action,
) {
    val palette = WidgetArtRenderer.showcasePalette(session, null)
    val titleWidth = if (layout.isNarrow) layout.width else layout.width - 76.dp
    val titleSizes = if (layout.isNarrow) listOf(16f, 14.5f) else listOf(20f, 18f, 16f, 14.5f)
    val titleSize = titleSizes.firstOrNull { context.homeTextFits(title, session.fonts, WidgetFontWeight.Bold, it, titleWidth) }
        ?: titleSizes.last()
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(layout.headerHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier.defaultWeight().fillMaxHeight().clickable(onTitleClick),
            contentAlignment = Alignment.CenterStart,
        ) {
            HomeText(
                context = context,
                text = title,
                fonts = session.fonts,
                color = palette.titleColor,
                size = titleSize,
                maxWidth = titleWidth,
                weight = WidgetFontWeight.Bold,
            )
        }
        if (!layout.isNarrow) {
            WidgetIconButton(
                iconRes = R.drawable.ic_widget_refresh,
                contentDescription = context.getString(R.string.widget_refresh_cd),
                tint = palette.subtitleColor,
                onClick = actionRunCallback<RefreshCatalogAction>(),
                buttonSize = layout.headerHeight,
                iconSize = 18.dp,
            )
            Spacer(GlanceModifier.width(6.dp))
            Image(
                provider = ImageProvider(HomeWidgetArt.avatar(context, session, 34.dp)),
                contentDescription = context.getString(R.string.widget_switch_profile_cd),
                modifier = GlanceModifier
                    .size(34.dp)
                    .clickable(WidgetLaunchRequests.action(context, WidgetDestination.AccountCenter)),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

/** La tarjeta grande de "Recientes", a escala de lo que mida el hueco. */
@Composable
internal fun HomeSpotlightCard(
    context: Context,
    song: WidgetSongItem,
    width: Dp,
    height: Dp,
    cornerRadius: Dp,
    session: WidgetSessionState,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: Action,
) {
    val fonts = session.fonts
    val palette = WidgetArtRenderer.showcasePalette(
        session = session,
        accent = WidgetArtRenderer.extractCoverAccent(song.artwork),
        focus = if (isCurrent) 1f else 0.85f,
    )
    val scale = minOf(width / 182.dp, height / 208.dp).coerceIn(0.55f, 1.3f)
    val pad = (14f * scale).coerceIn(9f, 16f).dp
    val innerWidth = width - pad * 2
    val innerHeight = height - pad * 2
    val gap = (5f * scale).coerceIn(2f, 6f).dp
    val titleSize = (15f * scale).coerceIn(12.5f, 18f)
    val artistSize = (12f * scale).coerceIn(11f, 14f)
    val playSize = (34f * scale).coerceIn(28f, 40f).dp

    val badgeHeight = context.homeTextHeight(fonts, WidgetFontWeight.ExtraBold, 10f) + 8.dp + gap
    val artistHeight = context.homeTextHeight(fonts, WidgetFontWeight.Regular, artistSize)
    val oneLine = context.homeTextHeight(fonts, WidgetFontWeight.Bold, titleSize)
    val twoLines = context.homeTextHeight(fonts, WidgetFontWeight.Bold, titleSize, lines = 2)
    val idealCover = min((92f * scale).dp, innerWidth - playSize - 12.dp)

    fun room(title: Dp, badge: Boolean) = innerHeight - title - artistHeight - gap - if (badge) badgeHeight else 0.dp
    val badgeLabel = context.getString(
        if (isCurrent && isPlaying) R.string.widget_badge_playing else R.string.widget_badge_recent,
    ).uppercase(Locale.getDefault())
    val badgeTextWidth = innerWidth - 34.dp
    // El margen cubre el espaciado entre letras de la insignia.
    val showBadge = room(oneLine, badge = true) >= min(idealCover, 52.dp) &&
        context.homeTextFits(badgeLabel, fonts, WidgetFontWeight.ExtraBold, 10f, badgeTextWidth * 0.9f)
    val wantedLines = context.homeTitleLines(song.title, fonts, WidgetFontWeight.Bold, titleSize, innerWidth)
    val titleLines = if (wantedLines == 2 && room(twoLines, showBadge) >= idealCover * 0.82f) 2 else 1
    val cover = room(if (titleLines == 2) twoLines else oneLine, showBadge)
        .coerceAtMost(min(idealCover * 1.12f, innerWidth - playSize - 12.dp))
        .coerceAtLeast(24.dp)

    WidgetShowcaseCard(
        width = width,
        height = height,
        cornerRadius = cornerRadius,
        palette = palette,
        glow = true,
        onClick = onClick,
        contentPadding = pad,
    ) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                WidgetShowcaseCover(
                    artwork = song.artwork,
                    size = cover,
                    palette = palette,
                    isPlaying = isCurrent && isPlaying,
                    variant = WidgetCoverVariant.Spotlight,
                )
                Spacer(GlanceModifier.defaultWeight())
                WidgetShowcasePlayButton(
                    palette = palette,
                    onClick = onClick,
                    size = playSize,
                    haloAlpha = if (isCurrent) 1f else 0.7f,
                )
            }
            Spacer(GlanceModifier.defaultWeight())
            if (showBadge) {
                WidgetShowcaseBadge(
                    label = badgeLabel,
                    palette = palette,
                    iconRes = R.drawable.ic_widget_history,
                    fonts = fonts,
                    fontSize = context.homeTextSize(10f),
                    maxWidth = badgeTextWidth,
                )
                Spacer(GlanceModifier.height(gap))
            }
            HomeText(
                context = context,
                text = song.title,
                fonts = fonts,
                color = if (isCurrent) homePrimary(session) else palette.titleColor,
                size = titleSize,
                maxWidth = innerWidth,
                weight = WidgetFontWeight.Bold,
                maxLines = titleLines,
            )
            HomeText(context, song.artist, fonts, palette.subtitleColor, artistSize, innerWidth)
        }
    }
}

/** Las tarjetas pequeñas que acompañan a la grande en "Recientes". */
@Composable
internal fun HomeMiniCard(
    context: Context,
    song: WidgetSongItem,
    width: Dp,
    height: Dp,
    session: WidgetSessionState,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: Action,
) {
    val fonts = session.fonts
    val palette = WidgetArtRenderer.showcasePalette(
        session = session,
        accent = WidgetArtRenderer.extractCoverAccent(song.artwork),
        focus = if (isCurrent) 0.90f else 0.38f,
    )
    val scale = minOf(height / 99.dp, width / 160.dp).coerceIn(0.55f, 1.15f)
    val pad = (10f * scale).coerceIn(6f, 11f).dp
    val gap = (10f * scale).coerceIn(7f, 11f).dp
    val cover = min(height - pad * 2, width * 0.38f)
    val textWidth = width - pad * 2 - cover - gap
    val titleSize = (13.5f * scale).coerceIn(12.5f, 15f)
    val artistSize = (12f * scale).coerceIn(11f, 13f)
    val wantedLines = context.homeTitleLines(song.title, fonts, WidgetFontWeight.SemiBold, titleSize, textWidth)
    val twoLinesHeight = context.homeTextHeight(fonts, WidgetFontWeight.SemiBold, titleSize, lines = 2) +
        context.homeTextHeight(fonts, WidgetFontWeight.Regular, artistSize)

    WidgetShowcaseCard(
        width = width,
        height = height,
        cornerRadius = (22f * scale).coerceIn(15f, 22f).dp,
        palette = palette,
        onClick = onClick,
        contentPadding = 0.dp,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = pad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetShowcaseCover(
                artwork = song.artwork,
                size = cover,
                palette = palette,
                isPlaying = isCurrent && isPlaying,
                variant = WidgetCoverVariant.Mini,
            )
            Spacer(GlanceModifier.width(gap))
            Column(modifier = GlanceModifier.defaultWeight()) {
                HomeText(
                    context = context,
                    text = song.title,
                    fonts = fonts,
                    color = if (isCurrent) homePrimary(session) else palette.titleColor,
                    size = titleSize,
                    maxWidth = textWidth,
                    weight = WidgetFontWeight.SemiBold,
                    maxLines = if (twoLinesHeight <= height - 6.dp) wantedLines else 1,
                )
                HomeText(context, song.artist, fonts, palette.subtitleColor, artistSize, textWidth)
            }
        }
    }
}

/** Mosaico de playlist de Inicio. Con sitio de sobra pone la portada encima del nombre. */
@Composable
internal fun HomeTile(
    context: Context,
    title: String,
    subtitle: String,
    width: Dp,
    height: Dp,
    session: WidgetSessionState,
    onClick: Action,
    cornerRadius: Dp? = null,
    cover: @Composable (size: Dp, radius: Dp) -> Unit,
) {
    val fonts = session.fonts
    val palette = homeSurfacePalette(session)
    val isStacked = height >= 118.dp && height >= width * 0.62f
    val scale = if (isStacked) (width / 160.dp).coerceIn(0.85f, 1.2f) else minOf(height / 76.dp, width / 176.dp).coerceIn(0.7f, 1.2f)
    val titleSize = (14f * scale).coerceIn(12.5f, 16f)
    val subtitleSize = (13f * scale).coerceIn(11.5f, 14f)
    val titleHeight = context.homeTextHeight(fonts, WidgetFontWeight.SemiBold, titleSize)
    val subtitleHeight = context.homeTextHeight(fonts, WidgetFontWeight.Regular, subtitleSize)
    val pad = if (isStacked) 10.dp else (8f * scale).coerceIn(6f, 10f).dp

    WidgetShowcaseCard(
        width = width,
        height = height,
        cornerRadius = cornerRadius ?: if (isStacked) 22.dp else (22f * scale).coerceIn(16f, 24f).dp,
        palette = palette,
        onClick = onClick,
        contentPadding = pad,
    ) {
        if (isStacked) {
            val size = min(width - pad * 2, height - pad * 2 - titleHeight - subtitleHeight - 8.dp)
            Column(modifier = GlanceModifier.fillMaxSize()) {
                cover(size, 16.dp)
                Spacer(GlanceModifier.defaultWeight())
                HomeText(context, title, fonts, palette.titleColor, titleSize, width - pad * 2, WidgetFontWeight.SemiBold)
                HomeText(context, subtitle, fonts, palette.subtitleColor, subtitleSize, width - pad * 2)
            }
        } else {
            val size = min(height - pad * 2, width * 0.34f)
            val gap = (12f * scale).coerceIn(8f, 12f).dp
            val textWidth = width - pad * 2 - size - gap
            Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                cover(size, size * 0.3f)
                Spacer(GlanceModifier.width(gap))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    HomeText(context, title, fonts, palette.titleColor, titleSize, textWidth, WidgetFontWeight.SemiBold)
                    HomeText(context, subtitle, fonts, palette.subtitleColor, subtitleSize, textWidth)
                }
            }
        }
    }
}

/** Lista de canciones como las de la app: filas enteras que llenan justo el alto disponible. */
@Composable
internal fun HomeTrackList(
    context: Context,
    songs: List<WidgetSongItem>,
    width: Dp,
    height: Dp,
    session: WidgetSessionState,
    currentSongId: Long?,
    isPlaying: Boolean,
    showRank: Boolean,
    onClick: (WidgetSongItem) -> Action,
) {
    val visible = (height / 46.dp).toInt().coerceIn(1, songs.size.coerceAtLeast(1))
    val scrolls = visible < songs.size
    val rowHeight = if (scrolls) height / visible else (height / visible).coerceAtMost(76.dp)
    val row: @Composable (Int, WidgetSongItem) -> Unit = { index, song ->
        HomeTrackRow(
            context = context,
            song = song,
            rank = if (showRank) index + 1 else null,
            width = width,
            height = rowHeight,
            session = session,
            isCurrent = song.id == currentSongId,
            isPlaying = isPlaying,
            onClick = onClick(song),
        )
    }
    if (!scrolls) {
        Column(modifier = GlanceModifier.fillMaxSize()) {
            songs.forEachIndexed { index, song -> row(index, song) }
        }
    } else {
        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            itemsIndexed(songs) { index, song -> row(index, song) }
        }
    }
}

@Composable
private fun HomeTrackRow(
    context: Context,
    song: WidgetSongItem,
    rank: Int?,
    width: Dp,
    height: Dp,
    session: WidgetSessionState,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: Action,
) {
    val fonts = session.fonts
    val palette = WidgetArtRenderer.showcasePalette(session, null)
    val cover = (height - 8.dp).coerceIn(32.dp, 60.dp)
    val scale = (cover / 60.dp).coerceIn(0.8f, 1f)
    val rankWidth = if (rank != null) 26.dp else 0.dp
    val gap = (16f * scale).dp
    val textWidth = width - rankWidth - cover - gap
    Row(
        modifier = GlanceModifier.width(width).height(height).clickable(onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Box(modifier = GlanceModifier.width(rankWidth), contentAlignment = Alignment.CenterStart) {
                HomeText(
                    context = context,
                    text = rank.toString(),
                    fonts = fonts,
                    color = palette.subtitleColor,
                    size = 14f,
                    maxWidth = rankWidth,
                    weight = WidgetFontWeight.Bold,
                )
            }
        }
        Image(
            provider = ImageProvider(
                HomeWidgetArt.cover(context, listOfNotNull(song.artwork), cover, cover * 0.3f, palette, isCurrent && isPlaying)
            ),
            contentDescription = null,
            modifier = GlanceModifier.size(cover),
            contentScale = ContentScale.Fit,
        )
        Spacer(GlanceModifier.width(gap))
        Column(modifier = GlanceModifier.defaultWeight()) {
            HomeText(
                context = context,
                text = song.title,
                fonts = fonts,
                color = if (isCurrent) homePrimary(session) else palette.titleColor,
                size = (15f * scale).coerceAtLeast(13f),
                maxWidth = textWidth,
                weight = WidgetFontWeight.Bold,
            )
            HomeText(context, song.artist, fonts, palette.subtitleColor, (14f * scale).coerceAtLeast(12f), textWidth)
        }
    }
}

/** Cápsula de acción de la app: blanca la principal, gris las demás. */
@Composable
internal fun HomePill(
    context: Context,
    label: String,
    iconRes: Int?,
    width: Dp?,
    height: Dp,
    maxTextWidth: Dp,
    session: WidgetSessionState,
    isPrimary: Boolean,
    onClick: Action,
) {
    val palette = WidgetArtRenderer.showcasePalette(session, null)
    val background = if (isPrimary) palette.playButtonBackground else homeChipColor(session)
    val content = if (isPrimary) palette.playButtonContent else palette.titleColor
    val iconSpace = if (iconRes != null) 22.dp else 0.dp
    val fits = context.homeTextFits(label, session.fonts, WidgetFontWeight.SemiBold, 13f, maxTextWidth - iconSpace)
    Box(
        modifier = (if (width != null) GlanceModifier.width(width) else GlanceModifier)
            .height(height)
            .cornerRadius(height / 2)
            .background(ColorProvider(background))
            .clickable(onClick)
            .padding(horizontal = if (width != null) 0.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (iconRes != null) {
                Image(
                    provider = ImageProvider(iconRes),
                    contentDescription = label,
                    modifier = GlanceModifier.size(if (fits) 16.dp else 20.dp),
                    colorFilter = ColorFilter.tint(ColorProvider(content)),
                )
            }
            if (iconRes == null || fits) {
                if (iconRes != null) Spacer(GlanceModifier.width(6.dp))
                HomeText(
                    context = context,
                    text = label,
                    fonts = session.fonts,
                    color = content,
                    size = 13f,
                    maxWidth = maxTextWidth - iconSpace,
                    weight = WidgetFontWeight.SemiBold,
                )
            }
        }
    }
}

internal fun homeChipColor(session: WidgetSessionState): Color {
    val palette = WidgetArtRenderer.showcasePalette(session, null)
    return palette.titleColor.copy(alpha = if (session.isDark) 0.09f else 0.06f).compositeOver(palette.homeBackground)
}

@Composable
internal fun HomeEmptyState(
    context: Context,
    message: String,
    session: WidgetSessionState,
    layout: HomeWidgetLayout,
    onAction: Action,
) {
    val palette = WidgetArtRenderer.showcasePalette(session, null)
    val isTight = layout.bodyHeight < 120.dp
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isTight) {
            Image(
                provider = ImageProvider(R.drawable.mono_soundly_logo),
                contentDescription = null,
                modifier = GlanceModifier.size(28.dp),
                colorFilter = ColorFilter.tint(ColorProvider(palette.subtitleColor)),
            )
            Spacer(GlanceModifier.height(8.dp))
        }
        HomeText(
            context = context,
            text = message,
            fonts = session.fonts,
            color = palette.subtitleColor,
            size = if (layout.isNarrow) 12f else 14f,
            maxWidth = layout.width,
            maxLines = if (layout.isNarrow) 3 else 2,
            align = TextAlign.Center,
        )
        Spacer(GlanceModifier.height(if (isTight) 8.dp else 12.dp))
        HomePill(
            context = context,
            label = context.getString(R.string.widget_open_app),
            iconRes = null,
            width = null,
            height = if (layout.isNarrow) 32.dp else 36.dp,
            maxTextWidth = layout.width - 32.dp,
            session = session,
            isPrimary = true,
            onClick = onAction,
        )
    }
}

/** Dibujos propios de los widgets de Inicio, con la misma caché que el resto. */
internal object HomeWidgetArt {

    fun avatar(context: Context, session: WidgetSessionState, size: Dp): Bitmap {
        val px = context.toPx(size)
        val inner = (px * 0.78f).roundToInt()
        val photo = WidgetArtRenderer.renderProfileAvatar(
            context = context,
            avatar = session.avatarBitmap,
            displayName = session.displayName,
            sizePx = inner,
            isDark = session.isDark,
        )
        val ring = homeChipColor(session).toArgb()
        return WidgetArtRenderer.getOrRenderCached("home_avatar|$px|$ring|${photo.generationId}") {
            val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawCircle(px / 2f, px / 2f, px / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ring })
            canvas.drawBitmap(photo, (px - inner) / 2f, (px - inner) / 2f, null)
            out
        }
    }

    /** Portada sola, o mosaico de cuatro sin separación, como en los mosaicos de Inicio. */
    fun cover(
        context: Context,
        artworks: List<Bitmap>,
        size: Dp,
        radius: Dp,
        palette: WidgetShowcasePalette,
        showPlayingBars: Boolean = false,
    ): Bitmap {
        val valid = artworks.filterNot { it.isRecycled }
        if (valid.size < 4) {
            return WidgetArtRenderer.renderShowcaseCover(
                artwork = valid.firstOrNull(),
                sizePx = context.toPx(size),
                radiusPx = radius.value * resolveWidgetDensity(context),
                palette = palette.copy(coverRimStart = Color.Transparent),
                showPlayingBars = showPlayingBars,
                strokeWidthPx = resolveWidgetDensity(context),
                context = context,
            )
        }
        val px = context.toPx(size)
        val radiusPx = radius.value * resolveWidgetDensity(context)
        val ids = valid.take(4).joinToString(",") { it.generationId.toString() }
        return WidgetArtRenderer.getOrRenderCached("home_mosaic|$ids|$px|$radiusPx") {
            rounded(px, px, radiusPx) { canvas ->
                val half = px / 2f
                val end = px.toFloat()
                listOf(
                    RectF(0f, 0f, half, half),
                    RectF(half, 0f, end, half),
                    RectF(0f, half, half, end),
                    RectF(half, half, end, end),
                ).forEachIndexed { index, cell ->
                    WidgetArtRenderer.drawCenterCropIntoRect(canvas, valid[index], cell)
                }
            }
        }
    }

    /** La portada de "Me gusta" es la imagen de la app, no una imitación. */
    fun likedCover(context: Context, size: Dp, radius: Dp): Bitmap {
        val px = context.toPx(size)
        val radiusPx = radius.value * resolveWidgetDensity(context)
        return WidgetArtRenderer.getOrRenderCached("home_liked|$px|$radiusPx") {
            val options = BitmapFactory.Options().apply {
                inScaled = false
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeResource(context.resources, R.drawable.playlist_favicon, options)
            options.inJustDecodeBounds = false
            options.inSampleSize = (options.outWidth / px).takeHighestOneBit().coerceAtLeast(1)
            val art = BitmapFactory.decodeResource(context.resources, R.drawable.playlist_favicon, options)
            rounded(px, px, radiusPx) { canvas ->
                if (art != null) {
                    WidgetArtRenderer.drawCenterCropIntoRect(canvas, art, RectF(0f, 0f, px.toFloat(), px.toFloat()))
                }
            }
        }
    }

    /**
     * Póster de "Lo mejor para ti": la portada se disuelve en su propio fondo difuminado cuando el
     * hueco es más alto que ancho, y debajo va el velo que hace legible el texto.
     */
    fun poster(context: Context, artwork: Bitmap?, width: Dp, height: Dp, radius: Dp): Bitmap {
        val w = context.toPx(width)
        val h = context.toPx(height)
        val radiusPx = radius.value * resolveWidgetDensity(context)
        val source = artwork?.takeUnless { it.isRecycled }
        val id = source?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "none"
        return WidgetArtRenderer.getOrRenderCached("home_poster|$id|${w}x$h|$radiusPx") {
            val frame = RectF(0f, 0f, w.toFloat(), h.toFloat())
            rounded(w, h, radiusPx) { canvas ->
                canvas.drawColor(POSTER_BACKGROUND)
                when {
                    source == null -> drawPosterIcon(context, canvas, w, h)
                    h <= w * 1.08f -> WidgetArtRenderer.drawCenterCropIntoRect(canvas, source, frame)
                    else -> {
                        WidgetArtRenderer.drawCenterCropIntoRect(canvas, soften(source), frame)
                        val square = RectF(0f, 0f, w.toFloat(), w.toFloat())
                        canvas.saveLayer(square, null)
                        WidgetArtRenderer.drawCenterCropIntoRect(canvas, source, square)
                        canvas.drawRect(square, Paint().apply {
                            xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
                            shader = LinearGradient(0f, 0f, 0f, square.bottom, COVER_FADE, COVER_FADE_STOPS, Shader.TileMode.CLAMP)
                        })
                        canvas.restore()
                    }
                }
                canvas.drawRect(frame, Paint(Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(0f, 0f, 0f, frame.bottom, POSTER_SCRIM, POSTER_SCRIM_STOPS, Shader.TileMode.CLAMP)
                })
                val stroke = 0.8f * resolveWidgetDensity(context)
                val edge = RectF(stroke / 2f, stroke / 2f, w - stroke / 2f, h - stroke / 2f)
                canvas.drawRoundRect(edge, radiusPx, radiusPx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    color = Color.White.copy(alpha = 0.14f).toArgb()
                })
            }
        }
    }

    private val POSTER_BACKGROUND = 0xFF151419.toInt()
    private val POSTER_SCRIM = floatArrayOf(0f, 0f, 0.14f, 0.42f, 0.64f, 0.78f).toBlackAlphas()
    private val POSTER_SCRIM_STOPS = floatArrayOf(0f, 0.40f, 0.52f, 0.66f, 0.82f, 1f)
    private val COVER_FADE = floatArrayOf(1f, 1f, 0.72f, 0.22f, 0f).toBlackAlphas()
    private val COVER_FADE_STOPS = floatArrayOf(0f, 0.56f, 0.72f, 0.88f, 1f)

    private fun FloatArray.toBlackAlphas() = IntArray(size) { Color.Black.copy(alpha = this[it]).toArgb() }

    private fun Context.toPx(size: Dp): Int =
        (size.value * resolveWidgetDensity(this)).roundToInt().coerceAtLeast(4)

    /** Reducir y volver a ampliar por pasos basta como desenfoque detrás de una portada. */
    private fun soften(source: Bitmap): Bitmap =
        intArrayOf(12, 36, 108).fold(source) { bitmap, size -> Bitmap.createScaledBitmap(bitmap, size, size, true) }

    private fun drawPosterIcon(context: Context, canvas: Canvas, w: Int, h: Int) {
        val icon = androidx.core.content.ContextCompat.getDrawable(context, R.drawable.ic_widget_album)?.mutate() ?: return
        val side = (max(w, h) * 0.24f).roundToInt()
        val left = (w - side) / 2
        val top = (h * 0.36f - side / 2f).roundToInt()
        icon.setBounds(left, top, left + side, top + side)
        icon.setTint(Color.White.copy(alpha = 0.42f).toArgb())
        icon.draw(canvas)
    }

    private inline fun rounded(w: Int, h: Int, radius: Float, draw: (Canvas) -> Unit): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, Path.Direction.CW) })
        draw(canvas)
        return out
    }
}
