package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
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
import androidx.glance.unit.ColorProvider
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.PlayerType
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.adaptDominantInstant
import com.soundly.ui.componentes.blendOnSurface
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Los colores planos del reproductor clásico, sacados de la portada igual que `PlayerColorScheme`. */
internal class ClassicColors(val container: Color, val on: Color, val sub: Color) {
    companion object {
        fun from(uiState: PlayerUiState, session: WidgetSessionState): ClassicColors {
            val palette = WidgetArtRenderer.showcasePalette(session, null)
            val surface = palette.surface
            val accent = WidgetArtRenderer.resolveAccent(uiState.artworkBitmap, uiState.currentBackgroundColor)
            val dominant = adaptDominantInstant(
                rawColor = if (accent == 0) Color.Transparent else Color(accent).copy(alpha = 1f),
                isDarkTheme = session.isDark,
                fallback = surface,
                isVivid = session.vividColors,
            )
            if (!session.isDark && session.vividColors) {
                return ClassicColors(blendOnSurface(dominant, surface, 0.12f), dominant, dominant.copy(alpha = 0.80f))
            }
            val container = blendOnSurface(dominant, surface, if (session.vividColors) 0.65f else 0.32f)
            val neutral = if (container.luminance() < 0.52f) Color.White else Color.Black
            val on = blendOnSurface(dominant, neutral, if (session.vividColors) 0.25f else 0.70f)
            return ClassicColors(container, on, on.copy(alpha = if (session.vividColors) 0.85f else 0.82f))
        }
    }
}

/** El reproductor clásico: color plano de la portada, carátula con la forma elegida, onda y botones grandes. */
@UnstableApi
@Composable
internal fun ClassicPlayerWidget(
    context: Context,
    uiState: PlayerUiState,
    session: WidgetSessionState,
    size: DpSize,
) {
    val colors = ClassicColors.from(uiState, session)
    val scope = ClassicScope(context, uiState, session, colors)
    // Casi cuadrado: no hay ancho para poner la carátula al lado de los botones.
    val isNarrow = size.width < PLAYER_NARROW_WIDTH || (size.width < 300.dp && size.height >= 170.dp)
    PlayerWidgetFrame(context, ClassicWidgetArt.plain(colors.container)) {
        when {
            isNarrow && size.height < 150.dp -> TinyClassic(scope, size)
            isNarrow -> NarrowClassic(scope, size)
            size.height < PLAYER_STRIP_HEIGHT -> StripClassic(scope, size)
            size.height < 270.dp -> WideClassic(scope, size)
            else -> TallClassic(scope, size)
        }
    }
}

private class ClassicScope(
    val context: Context,
    val uiState: PlayerUiState,
    val session: WidgetSessionState,
    val colors: ClassicColors,
) {
    val fonts get() = session.fonts
    val density = resolveWidgetDensity(context)
    val title = uiState.widgetTitle(context)
    val artist = uiState.widgetArtist(context)

    fun creditsHeight(titleSize: Float, artistSize: Float) =
        context.homeTextHeight(fonts, WidgetFontWeight.SemiBold, titleSize) +
            context.homeTextHeight(fonts, WidgetFontWeight.Regular, artistSize)

    val timesHeight get() = context.homeTextHeight(fonts, WidgetFontWeight.SemiBold, 11f)
}

private val WaveHeight = 22.dp

@UnstableApi
@Composable
private fun TinyClassic(scope: ClassicScope, size: DpSize) {
    val margin = 12.dp
    val width = size.width - margin * 2
    val credits = scope.creditsHeight(13f, 11.5f)
    val cover = min(size.height - margin * 2 - credits - 6.dp, width * 0.55f)
    Column(modifier = GlanceModifier.fillMaxSize().padding(margin)) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ClassicCover(scope, cover)
            Spacer(GlanceModifier.defaultWeight())
            MainButton(scope, min(44.dp, width - cover - 6.dp))
        }
        Spacer(GlanceModifier.defaultWeight())
        ClassicCredits(scope, 13f, 11.5f, width)
    }
}

@UnstableApi
@Composable
private fun NarrowClassic(scope: ClassicScope, size: DpSize) {
    val margin = 14.dp
    val width = size.width - margin * 2
    val credits = scope.creditsHeight(16f, 13f)
    val main = 48.dp
    val cover = (size.height - margin * 2 - credits - WaveHeight - main - 14.dp).coerceIn(40.dp, width)
    val isRoomy = cover > width * 0.50f
    Column(modifier = GlanceModifier.fillMaxSize().padding(margin)) {
        if (isRoomy) Spacer(GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            if (isRoomy) Spacer(GlanceModifier.defaultWeight())
            ClassicCover(scope, cover)
            Spacer(GlanceModifier.defaultWeight())
            if (!isRoomy) HeartButton(scope, 38.dp)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                ClassicCredits(scope, 16f, 13f, if (isRoomy) width - 46.dp else width)
            }
            if (isRoomy) {
                Spacer(GlanceModifier.width(8.dp))
                HeartButton(scope, 38.dp)
            }
        }
        Spacer(GlanceModifier.height(4.dp))
        ClassicWave(scope, width, showsTimes = false)
        Spacer(GlanceModifier.height(4.dp))
        ClassicTransport(scope, main = main, side = 40.dp, gap = 8.dp)
    }
}

@UnstableApi
@Composable
private fun StripClassic(scope: ClassicScope, size: DpSize) {
    val margin = 12.dp
    val width = size.width - margin * 2
    val cover = min(size.height - margin * 2, 68.dp)
    val main = min(size.height - margin * 2, 52.dp)
    val side = 40.dp
    val showsPrevious = size.width >= 340.dp
    val showsNext = size.width >= PLAYER_TINY_STRIP_WIDTH
    val buttons = main + (side + 8.dp) * (if (showsPrevious) 2 else if (showsNext) 1 else 0)
    val textWidth = width - cover - 12.dp - buttons - 10.dp
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(horizontal = margin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ClassicCover(scope, cover)
        Spacer(GlanceModifier.width(12.dp))
        Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
            ClassicCredits(scope, 15f, 12.5f, textWidth)
        }
        Spacer(GlanceModifier.width(10.dp))
        if (showsPrevious) {
            SideButton(scope, isNext = false, size = side)
            Spacer(GlanceModifier.width(8.dp))
        }
        MainButton(scope, main)
        if (showsNext) {
            Spacer(GlanceModifier.width(8.dp))
            SideButton(scope, isNext = true, size = side)
        }
    }
}

@UnstableApi
@Composable
private fun WideClassic(scope: ClassicScope, size: DpSize) {
    val margin = 16.dp
    val cover = min(size.height - margin * 2, size.width * 0.42f)
    val width = size.width - margin * 2 - cover - 16.dp
    val showsTimes = size.height >= 176.dp
    val showsHeart = width >= 150.dp
    val main = if (size.height >= 176.dp) 56.dp else 48.dp
    Row(
        modifier = GlanceModifier.fillMaxSize().padding(margin),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ClassicCover(scope, cover)
        Spacer(GlanceModifier.width(16.dp))
        Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                    ClassicCredits(scope, 17f, 14f, if (showsHeart) width - 46.dp else width)
                }
                if (showsHeart) {
                    Spacer(GlanceModifier.width(8.dp))
                    HeartButton(scope, 38.dp)
                }
            }
            Spacer(GlanceModifier.height(4.dp))
            ClassicWave(scope, width, showsTimes)
            Spacer(GlanceModifier.height(6.dp))
            ClassicTransport(scope, main = main, side = 44.dp, gap = ((width - main - 88.dp) / 4).coerceIn(4.dp, 12.dp))
        }
    }
}

@UnstableApi
@Composable
private fun TallClassic(scope: ClassicScope, size: DpSize) {
    val margin = 18.dp
    val width = size.width - margin * 2
    val showsSecondary = size.height >= 430.dp
    val credits = scope.creditsHeight(20f, 16f)
    val main = 64.dp
    val fixed = credits + WaveHeight + scope.timesHeight + main + 34.dp + if (showsSecondary) 68.dp else 0.dp
    val cover = (size.height - margin * 2 - fixed).coerceIn(48.dp, width)
    Column(
        modifier = GlanceModifier.fillMaxSize().padding(margin),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ClassicCover(scope, cover)
        Spacer(GlanceModifier.defaultWeight())
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                ClassicCredits(scope, 20f, 16f, if (showsSecondary) width else width - 52.dp)
            }
            if (!showsSecondary) {
                Spacer(GlanceModifier.width(8.dp))
                HeartButton(scope, 44.dp)
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        ClassicWave(scope, width, showsTimes = true)
        Spacer(GlanceModifier.height(8.dp))
        ClassicTransport(scope, main = main, side = 54.dp, gap = 14.dp)
        if (showsSecondary) {
            Spacer(GlanceModifier.height(12.dp))
            SecondaryControls(scope)
        }
    }
}

@Composable
private fun ClassicCover(scope: ClassicScope, size: Dp) {
    Image(
        provider = ImageProvider(
            WidgetArtRenderer.renderShapedArtwork(
                artwork = scope.uiState.artworkBitmap,
                sizePx = (size.value * scope.density).roundToInt().coerceIn(8, 560),
                shape = scope.session.artworkShape,
                context = scope.context,
            ),
        ),
        contentDescription = scope.context.getString(R.string.cd_artwork),
        modifier = GlanceModifier.size(size),
        contentScale = ContentScale.Fit,
    )
}

@Composable
private fun ClassicCredits(scope: ClassicScope, titleSize: Float, artistSize: Float, width: Dp) {
    val fitted = scope.context.playerTitleSize(scope.title, scope.fonts, WidgetFontWeight.SemiBold, titleSize, width)
    Column {
        HomeText(scope.context, scope.title, scope.fonts, scope.colors.on, fitted, width, WidgetFontWeight.SemiBold)
        HomeText(scope.context, scope.artist, scope.fonts, scope.colors.sub, artistSize, width)
    }
}

@Composable
private fun ClassicWave(scope: ClassicScope, width: Dp, showsTimes: Boolean) {
    val uiState = scope.uiState
    val wave = ClassicWidgetArt.wave(
        widthPx = (width.value * scope.density).roundToInt(),
        heightPx = (WaveHeight.value * scope.density).roundToInt(),
        dp = scope.density,
        progress = uiState.widgetProgress,
        color = scope.colors.on,
        isWaving = uiState.isPlaying,
    )
    Column(modifier = GlanceModifier.width(width)) {
        Image(
            provider = ImageProvider(wave),
            contentDescription = null,
            modifier = GlanceModifier.width(width).height(WaveHeight),
            contentScale = ContentScale.FillBounds,
        )
        if (showsTimes) {
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                HomeText(
                    scope.context, formatWidgetDuration(uiState.positionMs), scope.fonts, scope.colors.sub, 11f, 72.dp,
                    WidgetFontWeight.SemiBold,
                )
                Spacer(GlanceModifier.defaultWeight())
                HomeText(
                    scope.context, formatWidgetDuration(uiState.durationMs), scope.fonts, scope.colors.sub, 11f, 72.dp,
                    WidgetFontWeight.SemiBold,
                )
            }
        }
    }
}

@UnstableApi
@Composable
private fun ClassicTransport(scope: ClassicScope, main: Dp, side: Dp, gap: Dp) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SideButton(scope, isNext = false, size = side)
        Spacer(GlanceModifier.width(gap))
        MainButton(scope, main)
        Spacer(GlanceModifier.width(gap))
        SideButton(scope, isNext = true, size = side)
    }
}

@UnstableApi
@Composable
private fun MainButton(scope: ClassicScope, size: Dp) {
    val isPlaying = scope.uiState.isPlaying
    PlayerIconButton(
        icon = if (isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
        description = scope.context.getString(if (isPlaying) R.string.cd_pause else R.string.cd_play),
        tint = scope.colors.container,
        onClick = actionRunCallback<PlayPauseAction>(),
        width = size,
        height = size,
        iconSize = size * 0.56f,
        fill = scope.colors.on,
        corner = size * 0.31f,
    )
}

@UnstableApi
@Composable
private fun SideButton(scope: ClassicScope, isNext: Boolean, size: Dp) {
    PlayerIconButton(
        icon = if (isNext) R.drawable.ic_skip_next_rounded else R.drawable.ic_skip_previous_rounded,
        description = scope.context.getString(if (isNext) R.string.cd_next else R.string.cd_previous),
        tint = scope.colors.on,
        onClick = if (isNext) actionRunCallback<NextAction>() else actionRunCallback<PreviousAction>(),
        width = size,
        height = size,
        iconSize = size * 0.56f,
        fill = scope.colors.on.copy(alpha = 0.10f),
    )
}

@UnstableApi
@Composable
private fun HeartButton(scope: ClassicScope, size: Dp) {
    val isFavorite = scope.uiState.isCurrentSongFavorite
    PlayerIconButton(
        icon = widgetFavoriteIconRes(PlayerType.CLASSIC, isFavorite),
        description = scope.context.getString(R.string.cd_favorite),
        tint = scope.colors.on,
        onClick = actionRunCallback<ToggleFavoriteAction>(),
        width = size,
        height = size,
        iconSize = size * 0.47f,
        fill = scope.colors.on.copy(alpha = if (isFavorite) 0.20f else 0.08f),
        corner = size * 0.32f,
    )
}

/** Aleatorio, corazón y repetir dentro de la misma pastilla. */
@UnstableApi
@Composable
private fun SecondaryControls(scope: ClassicScope) {
    val on = scope.colors.on
    val uiState = scope.uiState
    Box(contentAlignment = Alignment.Center) {
        ShapeImage(scope, 204.dp, 56.dp, 28.dp, 28.dp, on.copy(alpha = 0.10f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OvalButton(
                scope = scope,
                icon = R.drawable.ic_shuffle,
                description = scope.context.getString(R.string.cd_shuffle),
                isActive = uiState.isShuffleEnabled,
                isLeft = true,
                onClick = actionRunCallback<ToggleShuffleAction>(),
            )
            Spacer(GlanceModifier.width(6.dp))
            HeartButton(scope, 44.dp)
            Spacer(GlanceModifier.width(6.dp))
            OvalButton(
                scope = scope,
                icon = if (uiState.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                description = scope.context.getString(R.string.widget_repeat_cd),
                isActive = uiState.repeatMode != Player.REPEAT_MODE_OFF,
                isLeft = false,
                onClick = actionRunCallback<CycleRepeatAction>(),
            )
        }
    }
}

@Composable
private fun OvalButton(
    scope: ClassicScope,
    icon: Int,
    description: String,
    isActive: Boolean,
    isLeft: Boolean,
    onClick: Action,
) {
    val on = scope.colors.on
    Box(
        modifier = GlanceModifier.width(66.dp).height(44.dp).clickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        ShapeImage(
            scope, 66.dp, 44.dp,
            left = if (isLeft) 22.dp else 10.dp,
            right = if (isLeft) 10.dp else 22.dp,
            color = on.copy(alpha = if (isActive) 0.20f else 0.08f),
        )
        Image(
            provider = ImageProvider(icon),
            contentDescription = description,
            modifier = GlanceModifier.size(20.dp),
            colorFilter = ColorFilter.tint(ColorProvider(on.copy(alpha = if (isActive) 1f else 0.55f))),
        )
    }
}

@Composable
private fun ShapeImage(scope: ClassicScope, width: Dp, height: Dp, left: Dp, right: Dp, color: Color) {
    val density = scope.density
    Image(
        provider = ImageProvider(
            ClassicWidgetArt.shape(
                widthPx = (width.value * density).roundToInt(),
                heightPx = (height.value * density).roundToInt(),
                leftRadius = left.value * density,
                rightRadius = right.value * density,
                color = color,
            ),
        ),
        contentDescription = null,
        modifier = GlanceModifier.width(width).height(height),
    )
}

private object ClassicWidgetArt {
    private const val WAVE_LENGTH_DP = 32f
    private const val WAVE_SWING_DP = 7f
    private const val LINE_DP = 5f
    private const val THUMB_DP = 15f

    fun plain(color: Color): Bitmap = WidgetArtRenderer.getOrRenderCached("plain|${color.toArgb()}") {
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(color.toArgb()) }
    }

    fun shape(widthPx: Int, heightPx: Int, leftRadius: Float, rightRadius: Float, color: Color): Bitmap =
        WidgetArtRenderer.getOrRenderCached("shape|$widthPx|$heightPx|$leftRadius|$rightRadius|${color.toArgb()}") {
            val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val path = Path().apply {
                addRoundRect(
                    RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()),
                    floatArrayOf(
                        leftRadius, leftRadius, rightRadius, rightRadius,
                        rightRadius, rightRadius, leftRadius, leftRadius,
                    ),
                    Path.Direction.CW,
                )
            }
            Canvas(out).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() })
            out
        }

    /** La barra de `SoundlyWavySlider`: lo sonado ondea y lo que falta es una línea recta. En pausa, toda recta. */
    fun wave(widthPx: Int, heightPx: Int, dp: Float, progress: Float, color: Color, isWaving: Boolean): Bitmap {
        val w = widthPx.coerceAtLeast(8)
        val h = heightPx.coerceAtLeast(8)
        val thumb = THUMB_DP * dp / 2f
        val line = LINE_DP * dp
        val x = (thumb + (w - thumb * 2f) * progress.coerceIn(0f, 1f)).roundToInt()
        return WidgetArtRenderer.getOrRenderCached("wave|$w|$h|$x|$isWaving|${color.toArgb()}") {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val y = h / 2f
            val start = line / 2f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = line
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            if (x + thumb < w - start) {
                paint.color = color.copy(alpha = color.alpha * 0.25f).toArgb()
                canvas.drawLine(x.toFloat(), y, w - start, y, paint)
            }
            paint.color = color.toArgb()
            if (isWaving) {
                val path = Path().apply { moveTo(start, y) }
                val swing = WAVE_SWING_DP * dp / 2f
                var px = start
                while (px < x) {
                    // La onda se aplana al llegar al botón para que no asome por detrás.
                    val calm = ((x - px) / (thumb * 1.4f)).coerceIn(0f, 1f)
                    val angle = (px - start) / (WAVE_LENGTH_DP * dp) * 2f * PI.toFloat()
                    path.lineTo(px, y + sin(angle) * swing * calm)
                    px += 2f
                }
                path.lineTo(x.toFloat(), y)
                canvas.drawPath(path, paint)
            } else {
                canvas.drawLine(start, y, x.toFloat(), y, paint)
            }
            canvas.drawCircle(x.toFloat(), y, thumb, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() })
            out
        }
    }
}
