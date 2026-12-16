package com.soundly.ui.componentes

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils.colorToHSL
import androidx.core.graphics.ColorUtils.HSLToColor
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * The colour every secondary line and glyph in the player is set in — artist,
 * timestamps, the lyrics/output/queue row, the menu glyphs. Apple Music sets
 * those in the sleeve's own colour lifted pale rather than a translucent white.
 * Provided at the top of the player; plain white anywhere it isn't decided.
 */
val LocalPlayerTint = compositionLocalOf { Color.White }

/** Pre-seeds the swatch cache off the main thread so the first frame of expansion has its tint ready. */
fun seedPlayerTintCache(bitmap: Bitmap?) {
    if (bitmap == null) return
    runCatching { swatchesOf(bitmap) }
}

/**
 * The player's secondary colour, lifted pale from the artwork bitmap Soundly
 * already decodes for background colours — BitChord's [_playerTint] ported.
 *
 * Apple Music sets the artist line, timestamps, quality badge and the
 * lyrics/output/queue row in the sleeve's own colour lifted pale, not a
 * translucent white. Mirroring BitChord exactly, the tint starts from the
 * first colour actually visible on the cover — the dominant swatch if it has
 * real chroma, else the vibrant one — and returns [fallback] (plain white) when
 * there is no colour worth echoing, so a greyscale or near-black sleeve leaves
 * the player's plain white rather than manufacturing a hue.
 */
/** Devuelve el tint ya cacheado para [bitmap] en O(1) sin escalar ni leer píxeles, o null si falta. */
fun cachedPlayerTintFromArtwork(bitmap: Bitmap?, fallback: Color = Color.White): Color? {
    if (bitmap == null) return fallback
    val cached = synchronized(swatchCacheLock) { swatchCache[bitmap] } ?: return null
    return tintFromSwatches(cached, fallback)
}

fun playerTintFromArtwork(bitmap: Bitmap?, fallback: Color = Color.White): Color {
    if (bitmap == null) return fallback
    val swatches = try {
        swatchesOf(bitmap)
    } catch (_: Exception) {
        return fallback
    }
    return tintFromSwatches(swatches, fallback)
}

private fun tintFromSwatches(swatches: List<Swatch>, fallback: Color): Color {
    if (swatches.isEmpty()) return fallback
    val dominant = swatches.maxByOrNull { it.population } ?: return fallback
    // The accent has to earn its place twice over: enough of it to see, and
    // enough colour to count. Scoring saturation against the square root of
    // population is what stops a four-fifths-black sleeve accenting in black.
    val vibrant = swatches.maxByOrNull { it.saturation * sqrt(it.population.toFloat()) } ?: dominant
    val source = listOf(dominant.color, vibrant.color).firstOrNull { it.chroma() >= TINT_MIN_CHROMA }
        ?: return fallback
    return source.withHslPlayer(
        saturation = { adaptedArtworkSaturation(it, minimum = 0.18f, maximum = PLAYER_TINT_MAX_SATURATION) },
        lightness = { PLAYER_TINT_LIGHTNESS },
    )
}

/** One quantised colour from the sleeve, with how much of the cover it makes up. */
private class Swatch(val color: Color, val population: Int, val saturation: Float)

/** Colours already read, keyed by the bitmap instance — a cover is read once. */
private val swatchCacheLock = Any()
private val swatchCache = java.util.WeakHashMap<Bitmap, List<Swatch>>()

/** The artwork quantised into swatches, at BitChord's own four-bits-per-channel grid. */
private fun swatchesOf(bitmap: Bitmap): List<Swatch> {
    synchronized(swatchCacheLock) { swatchCache[bitmap] }?.let { return it }
    val side = 24
    val small = if (bitmap.width == side && bitmap.height == side) {
        bitmap
    } else {
        Bitmap.createScaledBitmap(bitmap, side, side, true)
    }
    val px = IntArray(side * side)
    small.getPixels(px, 0, side, 0, 0, side, side)
    if (small !== bitmap) small.recycle()

    val buckets = IntArray(QUANT_BUCKETS)
    val red = FloatArray(QUANT_BUCKETS)
    val green = FloatArray(QUANT_BUCKETS)
    val blue = FloatArray(QUANT_BUCKETS)
    px.forEach { p ->
        if (AndroidColor.alpha(p) <= 32) return@forEach
        val r = AndroidColor.red(p)
        val g = AndroidColor.green(p)
        val b = AndroidColor.blue(p)
        val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
        buckets[key]++
        red[key] += r
        green[key] += g
        blue[key] += b
    }
    val hsl = FloatArray(3)
    val found = buildList {
        for (key in 0 until QUANT_BUCKETS) {
            val count = buckets[key]
            if (count == 0) continue
            val color = Color(
                red = red[key] / count / 255f,
                green = green[key] / count / 255f,
                blue = blue[key] / count / 255f,
            )
            colorToHSL(AndroidColor.rgb(
                (red[key] / count).toInt(),
                (green[key] / count).toInt(),
                (blue[key] / count).toInt(),
            ), hsl)
            add(Swatch(color, count, hsl[1]))
        }
    }
    synchronized(swatchCacheLock) { swatchCache[bitmap] = found }
    return found
}

private const val QUANT_BUCKETS = 4096

private const val PLAYER_TINT_LIGHTNESS = 0.88f
private const val PLAYER_TINT_MAX_SATURATION = 0.40f

/** Spread between the strongest and weakest channel — colour you can see, unlike HSL saturation. */
private fun Color.chroma(): Float = maxOf(red, green, blue) - minOf(red, green, blue)

/** Below this a swatch is black, white or grey to the eye, whatever hue HSL assigns it. */
private const val TINT_MIN_CHROMA = 0.08f

/** Below this, boosting saturation makes quantisation noise visible as a tint. */
private const val CHROMATIC_SATURATION_THRESHOLD = 0.12f

/**
 * Keeps neutral artwork neutral instead of inventing a hue for it: HSL
 * represents grey with hue zero, so raising it to a saturation floor does not
 * make it "more colourful", it manufactures red.
 */
internal fun adaptedArtworkSaturation(source: Float, minimum: Float, maximum: Float): Float {
    val saturation = source.coerceIn(0f, 1f)
    return if (saturation < CHROMATIC_SATURATION_THRESHOLD) {
        saturation
    } else {
        saturation.coerceIn(minimum, maximum)
    }
}

private fun Color.withHslPlayer(
    saturation: (Float) -> Float = { it },
    lightness: (Float) -> Float = { it },
): Color {
    val hsl = FloatArray(3)
    colorToHSL(AndroidColor.rgb((red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()), hsl)
    hsl[1] = saturation(hsl[1]).coerceIn(0f, 1f)
    hsl[2] = lightness(hsl[2]).coerceIn(0f, 1f)
    return Color(HSLToColor(hsl))
}

/**
 * Measure a child wider than its slot by [gutter] on each side and place it back
 * over that margin, still reporting the original width to the parent.
 *
 * The lists are the only things in the player you can scroll, and the side
 * padding left a strip of bare sheet down each edge. Matching content padding
 * puts every row back exactly where it was drawn.
 */
internal fun Modifier.bleedHorizontally(gutter: Dp): Modifier = layout { measurable, constraints ->
    val extra = gutter.roundToPx() * 2
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(
            minWidth = constraints.minWidth + extra,
            maxWidth = constraints.maxWidth + extra,
        )
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    val width = (placeable.width - extra).coerceAtLeast(0)
    layout(width, placeable.height) {
        placeable.place(-(placeable.width - width) / 2, 0)
    }
}

/** Softens the top and bottom of a list where it meets its header neighbours. */
internal fun Modifier.fadingEdges(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val fade = 28.dp.toPx()
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = 0f,
                endY = fade,
            ),
            blendMode = BlendMode.DstIn,
        )
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color.Black, Color.Transparent),
                startY = size.height - fade,
                endY = size.height,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

internal fun modernFormatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val minutes = TimeUnit.MILLISECONDS.toMinutes(ms)
    val seconds = TimeUnit.MILLISECONDS.toSeconds(ms) % 60
    return "%d:%02d".format(Locale.ROOT, minutes, seconds)
}

/** Unused; keeps a private Offset import meaningful for future extensions. */
internal val PlayerSharedOrigin = Offset.Zero
