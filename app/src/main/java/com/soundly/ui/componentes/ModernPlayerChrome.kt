package com.soundly.ui.componentes

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import com.soundly.ui.theme.SoundlyMochiSurface
import ui.feice.mochi.effect.glass.MochiBackdrop
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.pow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSupported
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Sistema cromático y de vidrio translúcido replicado de BitChord para el reproductor Modern:
 * combina una base aditiva suave ([BlendMode.Plus]) con [BlendMode.ColorDodge] para refractar
 * y amplificar el color real de la carátula/malla detrás de sliders, badges y botones.
 */
internal val LocalPlayerChrome = compositionLocalOf { false }

/**
 * En fondos de malla de color puro (sin portada full-bleed detrás), reduce ligeramente la tinta
 * para que ColorDodge no queme los medios tonos hacia neón plano.
 */
internal val LocalChromeSoftened = compositionLocalOf { false }

/** Backdrop Mochi compartido del reproductor Modern para vidrios esmerilados (círculos, píldoras, barra). */
internal val LocalPlayerMochiBackdrop = compositionLocalOf<MochiBackdrop?> { null }

internal const val CHROME_FULL_ALPHA = 0.73f
internal const val CHROME_ALPHA_DROP = 0.15f
internal const val VIBRANT_CHROME_FLOOR = 0.12f

internal val VibrantChromeInk = Color(0xFF999999).copy(alpha = 1f - CHROME_ALPHA_DROP)
internal val BrightChromeInk = Color(0xFFAAAAAA)
internal val SoftenedChromeInk = Color(0xFFA2A2A2)
internal val SliderChromeInk = Color(0xFFB0B0B0)
internal val SoftenedSliderInk = Color(0xFFA8A8A8)
internal const val SLIDER_TRACK_ALPHA = 0.60f

internal const val CIRCLE_DISC_DODGE_GAIN = 2.5f
internal const val CIRCLE_DISC_ALPHA = 0.18f
internal const val CIRCLE_DISC_ACTIVE_ALPHA = 0.34f
internal const val GLASS_SLAB_ALPHA = 0.38f
internal const val GLASS_FLAT_ALPHA = 0.72f
internal val PLAYER_RIM_STROKE = 1.dp

internal const val BOTTOM_ACTIVE_TILE_ALPHA = 0.62f
internal val BOTTOM_ACTIVE_TILE_SIZE = 35.dp
internal val BOTTOM_ACTIVE_TILE_CORNER = 7.dp

internal val LINE_FADE = 36.dp
internal const val FADE_CURVE_STOPS = 16

internal const val PLAYER_STATUS_SCRIM_MIN_ALPHA = 0.08f
internal const val PLAYER_STATUS_SCRIM_MAX_ALPHA = 0.44f

internal fun chromeWhite(alpha: Float): Color =
    Color.White.copy(alpha = (alpha - CHROME_ALPHA_DROP).coerceAtLeast(0f))

internal fun smootherStep(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * c * (c * (c * 6f - 15f) + 10f)
}

internal fun topBandScrimAlpha(artworkLuminance: Float?): Float {
    val luminance = artworkLuminance?.coerceIn(0f, 1f) ?: 0f
    return PLAYER_STATUS_SCRIM_MIN_ALPHA +
        (PLAYER_STATUS_SCRIM_MAX_ALPHA - PLAYER_STATUS_SCRIM_MIN_ALPHA) * luminance
}

internal fun topScrimBrush(
    alpha: Float,
    startY: Float = 0f,
    endY: Float = Float.POSITIVE_INFINITY,
): Brush {
    val stops = Array(FADE_CURVE_STOPS) { i ->
        val t = i.toFloat() / (FADE_CURVE_STOPS - 1)
        val factor = (1f - t).toDouble().pow(1.5).toFloat()
        t to Color.Black.copy(alpha = alpha * factor)
    }
    return Brush.verticalGradient(colorStops = stops, startY = startY, endY = endY)
}

internal fun Modifier.additiveChrome(enabled: Boolean = true): Modifier =
    if (!enabled) {
        this
    } else {
        drawWithCache {
            val layer = obtainGraphicsLayer().apply {
                blendMode = BlendMode.Plus
            }
            onDrawWithContent {
                layer.record { this@onDrawWithContent.drawContent() }
                drawLayer(layer)
            }
        }
    }

internal fun Modifier.vibrantChrome(enabled: Boolean = true): Modifier =
    if (!enabled || !BlendMode.ColorDodge.isSupported()) {
        additiveChrome(enabled)
    } else {
        drawWithCache {
            val floor = obtainGraphicsLayer().apply {
                blendMode = BlendMode.Plus
                alpha = VIBRANT_CHROME_FLOOR
            }
            val dodge = obtainGraphicsLayer().apply {
                blendMode = BlendMode.ColorDodge
            }
            onDrawWithContent {
                floor.record { this@onDrawWithContent.drawContent() }
                drawLayer(floor)
                dodge.record { this@onDrawWithContent.drawContent() }
                drawLayer(dodge)
            }
        }
    }

@Composable
internal fun brightRowChrome(
    @Suppress("UNUSED_PARAMETER")
    softened: Boolean = LocalChromeSoftened.current,
): Modifier {
    if (!LocalPlayerChrome.current) return Modifier
    return Modifier.vibrantChrome(true)
}

@Composable
internal fun brightRowInk(): Color {
    val chrome = LocalPlayerChrome.current
    val softened = LocalChromeSoftened.current
    val target = when {
        !chrome -> LocalPlayerTint.current.copy(alpha = 0.55f)
        softened -> SoftenedChromeInk
        else -> BrightChromeInk
    }
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(260),
        label = "brightRowInk",
    )
    return animated
}

internal data class SliderPalette(
    val active: Color,
    val inactive: Color,
    val marker: Color,
    val vibrant: Boolean,
)

@Composable
internal fun sliderInk(): SliderPalette {
    val chrome = LocalPlayerChrome.current
    val softened = LocalChromeSoftened.current
    if (!chrome) {
        val tint = LocalPlayerTint.current
        return SliderPalette(
            active = tint.copy(alpha = 0.85f),
            inactive = tint.copy(alpha = 0.25f),
            marker = tint.copy(alpha = 0.50f),
            vibrant = false,
        )
    }
    val targetInk = if (softened) SoftenedSliderInk else SliderChromeInk
    val ink by animateColorAsState(
        targetValue = targetInk,
        animationSpec = tween(260),
        label = "sliderInk",
    )
    return SliderPalette(
        active = ink,
        inactive = ink.copy(alpha = SLIDER_TRACK_ALPHA),
        marker = ink.copy(alpha = 0.75f),
        vibrant = true,
    )
}

@Composable
internal fun discFillColor(active: Boolean): Color {
    val chrome = LocalPlayerChrome.current
    val tint = LocalPlayerTint.current
    val target = if (chrome) {
        val base = if (active) CIRCLE_DISC_ACTIVE_ALPHA else CIRCLE_DISC_ALPHA
        VibrantChromeInk.copy(alpha = (base * CIRCLE_DISC_DODGE_GAIN).coerceAtMost(1f))
    } else {
        tint.copy(alpha = if (active) 0.28f else 0.14f)
    }
    val animated by animateColorAsState(
        targetValue = target,
        animationSpec = tween(220),
        label = "discFillColor",
    )
    return animated
}

internal fun Modifier.glassRim(
    shape: Shape,
    stroke: Dp = PLAYER_RIM_STROKE,
): Modifier = border(
    width = stroke,
    brush = Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.42f),
        0.5f to Color.White.copy(alpha = 0.22f),
        1f to Color.White.copy(alpha = 0.14f),
    ),
    shape = shape,
)

internal val GlassFrostBase = Color(0xFF1C1C1E)

/**
 * Par de discos circulares sobre vidrio esmerilado de Mochi independiente para cada botón
 * (sin puente oscuro entre botones).
 */
@Composable
internal fun GlassDiscPair(
    size: Dp,
    spacing: Dp,
    backdrop: MochiBackdrop?,
    modifier: Modifier = Modifier,
    leftContent: @Composable () -> Unit,
    rightContent: @Composable () -> Unit,
) {
    val chrome = LocalPlayerChrome.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(leftContent, rightContent).forEach { slotContent ->
            if (chrome) {
                SoundlyMochiSurface(
                    modifier = Modifier.size(size),
                    shape = CircleShape,
                    cornerRadius = size / 2,
                    surfaceColor = GlassFrostBase,
                    isDark = true,
                    backdrop = backdrop,
                    forceFrosted = true,
                    tint = GlassFrostBase.copy(alpha = 0.14f),
                    solidAlpha = 0.22f * 0.60f,
                    borderAlpha = 0f,
                    shadowVisibility = { 0f },
                    contentAlignment = Alignment.Center,
                ) {
                    slotContent()
                }
            } else {
                Box(Modifier.size(size), contentAlignment = Alignment.Center) { slotContent() }
            }
        }
    }
}

/**
 * Suavizado exponencial bilateral para textos marquee o franjas con desbordamiento horizontal.
 */
internal fun Modifier.fadingEdges(
    width: Dp = LINE_FADE,
    start: Boolean = true,
    end: Boolean = true,
): Modifier {
    if (!start && !end) return this
    return this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val fadePx = width.toPx().coerceAtMost(size.width * 0.45f)
            if (fadePx <= 0.5f) return@drawWithContent
            if (start) {
                val stops = Array(FADE_CURVE_STOPS) { i ->
                    val t = i.toFloat() / (FADE_CURVE_STOPS - 1)
                    t to Color.Black.copy(alpha = smootherStep(t))
                }
                drawRect(
                    brush = Brush.horizontalGradient(
                        colorStops = stops,
                        startX = 0f,
                        endX = fadePx,
                    ),
                    size = Size(fadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (end) {
                val startX = (size.width - fadePx).coerceAtLeast(0f)
                val stops = Array(FADE_CURVE_STOPS) { i ->
                    val t = i.toFloat() / (FADE_CURVE_STOPS - 1)
                    t to Color.Black.copy(alpha = 1f - smootherStep(t))
                }
                drawRect(
                    brush = Brush.horizontalGradient(
                        colorStops = stops,
                        startX = startX,
                        endX = size.width,
                    ),
                    topLeft = Offset(startX, 0f),
                    size = Size(fadePx, size.height),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
}

/**
 * Icono inferior con placa activa luminosa perforada mediante [BlendMode.SrcOut] dentro del layer
 * vibrante, exactamente como los toggles de letras/cola en BitChord.
 */
@Composable
internal fun VibrantBottomTileBox(
    selected: Boolean,
    size: Dp = BOTTOM_ACTIVE_TILE_SIZE,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val chrome = LocalPlayerChrome.current
    val tint = LocalPlayerTint.current
    val ink = brightRowInk()
    val tileColor = remember(chrome, tint, selected) {
        if (!selected) {
            Color.Transparent
        } else if (chrome) {
            VibrantChromeInk.copy(alpha = BOTTOM_ACTIVE_TILE_ALPHA)
        } else {
            tint.copy(alpha = 0.24f)
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .then(if (chrome) Modifier.vibrantChrome(true) else Modifier)
            .then(
                if (chrome && selected) {
                    Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            // Primero dibujamos el glifo (Dst) y luego la placa con SrcOut
                            // para perforar el icono dejando ver el fondo luminoso detrás.
                            drawContent()
                            val radius = BOTTOM_ACTIVE_TILE_CORNER.toPx()
                            drawRoundRect(
                                color = tileColor,
                                cornerRadius = CornerRadius(radius, radius),
                                blendMode = BlendMode.SrcOut,
                            )
                        }
                } else if (selected) {
                    Modifier.drawWithContent {
                        val radius = BOTTOM_ACTIVE_TILE_CORNER.toPx()
                        drawRoundRect(
                            color = tileColor,
                            cornerRadius = CornerRadius(radius, radius),
                        )
                        drawContent()
                    }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        val glyphColor = when {
            chrome && selected -> Color.White
            chrome -> ink
            selected -> tint
            else -> tint.copy(alpha = 0.55f)
        }
        CompositionLocalProvider(LocalContentColor provides glyphColor) {
            content()
        }
    }
}
