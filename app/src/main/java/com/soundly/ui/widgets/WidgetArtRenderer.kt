package com.soundly.ui.widgets

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.DpSize
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.soundly.R
import com.soundly.data.repository.ArtworkShape
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal data class WidgetShowcasePalette(
    val isDark: Boolean,
    val homeBackground: Color,
    val accent: Color,
    val cardBackground: Color,
    val cardBorderStart: Color,
    val cardBorderMid: Color,
    val titleColor: Color,
    val subtitleColor: Color,
    val badgeBackground: Color,
    val badgeContent: Color,
    val accentGlow: Color,
    val coverPlaceholderBg: Color,
    val coverRimStart: Color,
    val playButtonBackground: Color,
    val playButtonContent: Color,
    val playHaloColor: Color,
    val vinylDiscColor: Color,
    val vinylGrooveColor: Color,
    val surface: Color,
)

private object WidgetMonoColors {
    val LightBackground = Color(0xFFFFFFFF)
    val LightSurface = Color(0xFFFAFAFA)
    val LightSurfaceVariant = Color(0xFFD0D0D0)
    val LightOnBackground = Color(0xFF0A0A0A)
    val LightOnSurfaceVariant = Color(0xFF555555)

    val DarkBackground = Color(0xFF0A0A0A)
    val DarkSurface = Color(0xFF141414)
    val DarkSurfaceVariant = Color(0xFF1E1E1E)
    val DarkOnBackground = Color.White
    val DarkOnSurfaceVariant = Color(0xFFAAAAAA)
    val DarkSurfaceLowest = Color.Black
}

private fun lerpScalar(start: Float, stop: Float, fraction: Float): Float =
    start + (stop - start) * fraction

internal fun computeWidgetHomeBackground(isDark: Boolean, seedColor: Int = 0): Color {
    val base = if (isDark) WidgetMonoColors.DarkBackground else WidgetMonoColors.LightBackground
    if (seedColor == 0) return base
    val seed = Color(seedColor).copy(alpha = 1f)
    return lerp(base, seed, if (isDark) 0.06f else 0.03f)
}

internal fun buildWidgetShowcasePalette(
    isDark: Boolean,
    accent: Color?,
    focus: Float = 1f,
    seedColor: Int = 0,
): WidgetShowcasePalette {
    val f = focus.coerceIn(0f, 1f)
    val hasSeed = seedColor != 0
    val seed = if (hasSeed) Color(seedColor).copy(alpha = 1f) else Color.Transparent
    val homeBg = computeWidgetHomeBackground(isDark, seedColor)
    val surface = if (isDark) {
        if (hasSeed) lerp(WidgetMonoColors.DarkSurface, seed, 0.08f) else WidgetMonoColors.DarkSurface
    } else {
        if (hasSeed) lerp(WidgetMonoColors.LightSurface, seed, 0.04f) else WidgetMonoColors.LightSurface
    }
    val surfaceLowest = if (isDark) {
        WidgetMonoColors.DarkSurfaceLowest
    } else {
        if (hasSeed) lerp(WidgetMonoColors.LightBackground, seed, 0.03f) else WidgetMonoColors.LightBackground
    }
    val onSurface = if (isDark) WidgetMonoColors.DarkOnBackground else WidgetMonoColors.LightOnBackground
    val onSurfaceVariant = if (isDark) WidgetMonoColors.DarkOnSurfaceVariant else WidgetMonoColors.LightOnSurfaceVariant
    val fallbackAccent = if (hasSeed) seed else onSurface
    val resolvedAccent = accent
        ?.takeIf { it != Color.Transparent && it != Color.Black }
        ?.copy(alpha = 1f)
        ?: fallbackAccent

    val cardBackground = if (isDark) {
        lerp(surface, resolvedAccent, lerpScalar(0.04f, 0.09f, f))
    } else {
        lerp(surfaceLowest, resolvedAccent, lerpScalar(0.025f, 0.055f, f))
    }
    val borderStart = if (isDark) {
        lerp(
            Color.White.copy(alpha = 0.09f),
            lerp(Color.White.copy(alpha = 0.16f), resolvedAccent.copy(alpha = 0.24f), 0.35f),
            f,
        )
    } else {
        lerp(
            onSurface.copy(alpha = 0.06f),
            lerp(onSurface.copy(alpha = 0.12f), resolvedAccent.copy(alpha = 0.20f), 0.30f),
            f,
        )
    }
    val badgeBackground = if (isDark) {
        lerp(Color.White.copy(alpha = 0.10f), resolvedAccent.copy(alpha = 0.24f), 0.65f)
    } else {
        lerp(onSurface.copy(alpha = 0.06f), resolvedAccent.copy(alpha = 0.14f), 0.70f)
    }
    val badgeContent = if (isDark) {
        Color.White.copy(alpha = 0.92f)
    } else {
        onSurface.copy(alpha = 0.88f)
    }

    return WidgetShowcasePalette(
        isDark = isDark,
        homeBackground = homeBg,
        accent = resolvedAccent,
        cardBackground = cardBackground,
        cardBorderStart = borderStart,
        cardBorderMid = borderStart.copy(alpha = borderStart.alpha * 0.32f),
        titleColor = onSurface,
        subtitleColor = onSurfaceVariant,
        badgeBackground = badgeBackground,
        badgeContent = badgeContent,
        accentGlow = resolvedAccent.copy(
            alpha = if (isDark) lerpScalar(0.18f, 0.34f, f) else lerpScalar(0.10f, 0.22f, f),
        ),
        coverPlaceholderBg = if (isDark) {
            lerp(Color(0xFF262629), resolvedAccent, 0.20f)
        } else {
            lerp(Color(0xFFECECEF), resolvedAccent, 0.16f)
        },
        coverRimStart = Color.White.copy(alpha = if (isDark) 0.22f else 0.55f),
        playButtonBackground = if (isDark) Color.White else onSurface,
        playButtonContent = if (isDark) Color(0xFF0A0A0A) else surfaceLowest,
        playHaloColor = resolvedAccent.copy(alpha = if (isDark) 0.20f else 0.13f),
        vinylDiscColor = if (isDark) Color(0xFF0B0B0D) else Color(0xFF17171A),
        vinylGrooveColor = Color.White.copy(alpha = 0.14f),
        surface = surface,
    )
}

internal fun wcagLuminance(color: Color): Float {
    fun linearize(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    }
    return 0.2126f * linearize(color.red) +
        0.7152f * linearize(color.green) +
        0.0722f * linearize(color.blue)
}

internal fun wcagContrastRatio(a: Color, b: Color): Float {
    val l1 = wcagLuminance(a)
    val l2 = wcagLuminance(b)
    return (max(l1, l2) + 0.05f) / (min(l1, l2) + 0.05f)
}

internal fun applyVibrantChromeColor(
    backdrop: Color,
    ink: Color = WidgetInk.ArtistInk,
    floor: Float = WidgetInk.DEFAULT_FLOOR,
): Color {
    val sa = ink.alpha.coerceIn(0f, 1f)
    val floorGain = sa * floor.coerceAtLeast(0f)
    fun blendChannel(dc: Float, sc: Float): Float {
        val d = dc.coerceIn(0f, 1f)
        val s = sc.coerceIn(0f, 1f)
        val mid = (d + s * floorGain).coerceIn(0f, 1f)
        val dodged = when {
            mid <= 0f -> 0f
            s >= 1f -> 1f
            else -> min(1f, mid / (1f - s))
        }
        return (sa * dodged + (1f - sa) * mid).coerceIn(0f, 1f)
    }
    return Color(
        red = blendChannel(backdrop.red, ink.red),
        green = blendChannel(backdrop.green, ink.green),
        blue = blendChannel(backdrop.blue, ink.blue),
        alpha = 1f,
    )
}

internal fun ensureContrastByLightening(
    color: Color,
    referenceBgLuminance: Float,
    minContrast: Float = WidgetInk.MIN_CONTRAST_RATIO,
): Color {
    val bgLum = referenceBgLuminance.coerceIn(0f, 1f)
    val exactTargetLum = minContrast * (bgLum + 0.05f) - 0.05f
    val quantizedInitial = Color(color.copy(alpha = 1f).toArgb())
    if (wcagLuminance(quantizedInitial) >= exactTargetLum) return quantizedInitial
    if (exactTargetLum >= 1f) return Color.White

    // Pequeño margen para que la cuantización a 8 bits por canal no caiga por debajo de 4.5:1.
    val paddedTargetLum = ((minContrast + 0.03f) * (bgLum + 0.05f) - 0.05f).coerceAtMost(1f)
    if (paddedTargetLum >= 0.999f) return Color.White

    var lo = 0f
    var hi = 1f
    val opaque = color.copy(alpha = 1f)
    repeat(14) {
        val mid = (lo + hi) * 0.5f
        val candidate = lerp(opaque, Color.White, mid)
        if (wcagLuminance(candidate) >= paddedTargetLum) {
            hi = mid
        } else {
            lo = mid
        }
    }
    val quantized = Color(lerp(opaque, Color.White, hi).toArgb())
    return if (wcagLuminance(quantized) >= exactTargetLum) quantized else Color.White
}

internal class WidgetInk internal constructor(
    val colors: IntArray,
    val positions: FloatArray? = null,
) {
    val stops: List<Color>
        get() = colors.map { Color(it) }

    internal val cacheKey: String = buildString(8 + colors.size * 9) {
        append("ink:")
        colors.forEachIndexed { index, argb ->
            if (index > 0) append(',')
            append(Integer.toHexString(argb))
        }
    }

    internal fun createShader(startX: Float, endX: Float): LinearGradient {
        val safeEndX = if (endX <= startX + 0.5f) startX + 1f else endX
        return if (colors.size >= 2) {
            LinearGradient(startX, 0f, safeEndX, 0f, colors, positions, Shader.TileMode.CLAMP)
        } else {
            val single = colors.firstOrNull() ?: 0xFFFFFFFF.toInt()
            LinearGradient(startX, 0f, safeEndX, 0f, intArrayOf(single, single), null, Shader.TileMode.CLAMP)
        }
    }

    companion object {
        const val DEFAULT_FLOOR = 0.12f
        const val MIN_CONTRAST_RATIO = 4.5f
        private const val SAMPLE_STOPS = 8
        private const val MAX_BG_LUM_FOR_WHITE_45 = (1.05f / MIN_CONTRAST_RATIO) - 0.05f

        val ArtistInk = Color(0xFFAAAAAA)
        val ScrubberActiveInk = Color(0xFFB0B0B0)
        val ScrubberTrackInk = Color(0xFFB0B0B0).copy(alpha = 0.60f)

        fun solid(color: Color): WidgetInk {
            val argb = color.toArgb()
            return WidgetInk(intArrayOf(argb, argb))
        }

        internal fun fromSamples(
            backdropSamples: List<Color>,
            ink: Color = ArtistInk,
            floor: Float = DEFAULT_FLOOR,
            minContrast: Float = MIN_CONTRAST_RATIO,
        ): WidgetInk {
            if (backdropSamples.isEmpty()) return solid(Color.White)
            val bandAvgLum = backdropSamples.sumOf { wcagLuminance(it).toDouble() }.toFloat() / backdropSamples.size
            val resolved = IntArray(max(2, backdropSamples.size))
            if (backdropSamples.size == 1) {
                val bg = backdropSamples[0]
                val dodged = applyVibrantChromeColor(bg, ink, floor)
                val contrasted = ensureContrastByLightening(dodged, wcagLuminance(bg), minContrast)
                val argb = contrasted.toArgb()
                resolved[0] = argb
                resolved[1] = argb
                return WidgetInk(resolved)
            }
            for (i in backdropSamples.indices) {
                val bg = backdropSamples[i]
                val localLum = wcagLuminance(bg)
                val refLum = if (bandAvgLum <= MAX_BG_LUM_FOR_WHITE_45) {
                    max(localLum, bandAvgLum)
                } else {
                    localLum
                }
                val dodged = applyVibrantChromeColor(bg, ink, floor)
                val contrasted = ensureContrastByLightening(dodged, refLum, minContrast)
                resolved[i] = contrasted.toArgb()
            }
            return WidgetInk(resolved)
        }

        /**
         * Muestrea una franja del fondo (coordenadas normalizadas 0..1 o en píxeles si > 1),
         * aplica el piso aditivo + ColorDodge de vibrantChrome y asegura contraste >= 4.5:1.
         */
        fun fromBackdrop(
            backdrop: Bitmap,
            bandTop: Float,
            bandBottom: Float,
            left: Float = 0f,
            right: Float = 1f,
            ink: Color = ArtistInk,
            floor: Float = DEFAULT_FLOOR,
        ): WidgetInk {
            if (backdrop.isRecycled || backdrop.width <= 0 || backdrop.height <= 0) {
                val fallback = ensureContrastByLightening(
                    applyVibrantChromeColor(Color(0xFF121212), ink, floor),
                    wcagLuminance(Color(0xFF121212)),
                )
                return solid(fallback)
            }
            val safe = if (backdrop.config == Bitmap.Config.HARDWARE) {
                backdrop.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                backdrop
            } ?: return solid(Color.White)

            val w = safe.width
            val h = safe.height
            val normTop = if (bandTop > 1.001f || bandBottom > 1.001f) bandTop / h.toFloat() else bandTop
            val normBottom = if (bandTop > 1.001f || bandBottom > 1.001f) bandBottom / h.toFloat() else bandBottom
            val normLeft = if (left > 1.001f || right > 1.001f) left / w.toFloat() else left
            val normRight = if (left > 1.001f || right > 1.001f) right / w.toFloat() else right

            val t0 = min(normTop, normBottom).coerceIn(0f, 1f)
            val t1 = max(normTop, normBottom).coerceIn(t0, 1f)
            val l0 = min(normLeft, normRight).coerceIn(0f, 1f)
            val l1 = max(normLeft, normRight).coerceIn(l0, 1f)

            val y0 = (t0 * h).toInt().coerceIn(0, h - 1)
            val y1 = ceil(t1 * h).toInt().coerceIn(y0 + 1, h)
            val x0 = (l0 * w).toInt().coerceIn(0, w - 1)
            val x1 = ceil(l1 * w).toInt().coerceIn(x0 + 1, w)
            val spanW = (x1 - x0).coerceAtLeast(1)
            val spanH = (y1 - y0).coerceAtLeast(1)

            val raw = Array(SAMPLE_STOPS) { stop ->
                val sxStart = x0 + (stop * spanW) / SAMPLE_STOPS
                val sxEnd = (x0 + ((stop + 1) * spanW) / SAMPLE_STOPS).coerceAtLeast(sxStart + 1).coerceAtMost(w)
                val sliceW = (sxEnd - sxStart).coerceAtLeast(1)
                val stepX = (sliceW / 5).coerceAtLeast(1)
                val stepY = (spanH / 5).coerceAtLeast(1)
                var rSum = 0f
                var gSum = 0f
                var bSum = 0f
                var count = 0
                var py = y0
                while (py < y1) {
                    var px = sxStart
                    while (px < sxEnd) {
                        val c = safe.getPixel(px, py)
                        rSum += ((c ushr 16) and 0xFF) / 255f
                        gSum += ((c ushr 8) and 0xFF) / 255f
                        bSum += (c and 0xFF) / 255f
                        count++
                        px += stepX
                    }
                    py += stepY
                }
                val denom = count.coerceAtLeast(1).toFloat()
                Color(
                    red = (rSum / denom).coerceIn(0f, 1f),
                    green = (gSum / denom).coerceIn(0f, 1f),
                    blue = (bSum / denom).coerceIn(0f, 1f),
                    alpha = 1f,
                )
            }

            // Suavizado horizontal 1D para evitar picos bruscos sobre detalles nítidos del héroe.
            val smoothed = List(SAMPLE_STOPS) { i ->
                val prev = raw[(i - 1).coerceAtLeast(0)]
                val curr = raw[i]
                val next = raw[(i + 1).coerceAtMost(SAMPLE_STOPS - 1)]
                Color(
                    red = (prev.red * 0.2f + curr.red * 0.6f + next.red * 0.2f).coerceIn(0f, 1f),
                    green = (prev.green * 0.2f + curr.green * 0.6f + next.green * 0.2f).coerceIn(0f, 1f),
                    blue = (prev.blue * 0.2f + curr.blue * 0.6f + next.blue * 0.2f).coerceIn(0f, 1f),
                    alpha = 1f,
                )
            }
            return fromSamples(smoothed, ink = ink, floor = floor, minContrast = MIN_CONTRAST_RATIO)
        }
    }
}

internal object WidgetArtRenderer {

    private val bitmapCache by lazy {
        object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
        }
    }
    private val accentCache by lazy { LruCache<String, Int>(64) }

    private const val PLAYER_BACKDROP_EDGE_PX = 760

    // Solo son manchas suaves: con pocos píxeles se ve igual.
    private const val MESH_BACKDROP_EDGE_PX = 360


    private const val MESH_GRID = 6
    private const val MESH_TEX = 32
    private const val MESH_SAMPLE = 128
    private const val MESH_VIBRANCE = 1.12f
    private const val MESH_FLOOR = 0.045f
    private const val MESH_BLUR_RADIUS = 1
    private const val MESH_BLUR_PASSES = 3
    private const val FALLBACK_PLAYER_BACKDROP = 0xFF121212.toInt()
    private const val HERO_FRACTION = 0.68f

    private val PLACEHOLDER_BG_COLORS = setOf(
        0,
        0xFF121212.toInt(),
        0xFF18181F.toInt(),
        0xFF1E1E28.toInt(),
        0xFF282834.toInt(),
    )

    private val BAYER_8X8 = intArrayOf(
        0, 32, 8, 40, 2, 34, 10, 42,
        48, 16, 56, 24, 50, 18, 58, 26,
        12, 44, 4, 36, 14, 46, 6, 38,
        60, 28, 52, 20, 62, 30, 54, 22,
        3, 35, 11, 43, 1, 33, 9, 41,
        51, 19, 59, 27, 49, 17, 57, 25,
        15, 47, 7, 39, 13, 45, 5, 37,
        63, 31, 55, 23, 61, 29, 53, 21,
    )

    fun homeBackground(session: WidgetSessionState? = null): Color =
        computeWidgetHomeBackground(
            isDark = session?.isDark ?: true,
            seedColor = session?.seedColor ?: 0,
        )

    fun showcasePalette(
        session: WidgetSessionState?,
        accent: Color?,
        focus: Float = 1f,
    ): WidgetShowcasePalette = buildWidgetShowcasePalette(
        isDark = session?.isDark ?: true,
        accent = accent,
        focus = focus,
        seedColor = session?.seedColor ?: 0,
    )

    /** Extrae el acento con la misma prioridad de swatches que extractVibrantColorCached. */
    fun extractCoverAccent(artwork: Bitmap?): Color? {
        val valid = artwork?.takeUnless { it.isRecycled } ?: return null
        val key = "${valid.width}x${valid.height}:${valid.generationId}"
        synchronized(accentCache) {
            accentCache.get(key)?.let { cached ->
                return if (cached != 0) Color(cached) else null
            }
        }
        val software = if (valid.config == Bitmap.Config.HARDWARE) {
            valid.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            valid
        } ?: return null

        val vibrantInt = runCatching {
            val scaled = Bitmap.createScaledBitmap(software, 24, 24, false)
            val palette = Palette.from(scaled).maximumColorCount(12).generate()
            palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.getDominantColor(0)
        }.getOrDefault(0)

        synchronized(accentCache) { accentCache.put(key, vibrantInt) }
        return if (vibrantInt != 0) Color(vibrantInt) else null
    }

    fun resolveAccent(artwork: Bitmap?, fallback: Int): Int {
        extractCoverAccent(artwork)?.let { return it.toArgb() }
        return if (fallback !in PLACEHOLDER_BG_COLORS) fallback else 0
    }

    private fun tuneMeshBase(rawColor: Int): Int {
        if (rawColor == 0 || rawColor == FALLBACK_PLAYER_BACKDROP) return FALLBACK_PLAYER_BACKDROP
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(rawColor, hsl)
        if (hsl[1] < 0.10f) return FALLBACK_PLAYER_BACKDROP
        hsl[1] = (hsl[1] * MESH_VIBRANCE).coerceAtMost(0.75f)
        hsl[2] = hsl[2].coerceIn(0.14f, 0.30f)
        return ColorUtils.HSLToColor(hsl)
    }

    internal fun getOrRenderCached(key: String, producer: () -> Bitmap): Bitmap {
        synchronized(bitmapCache) {
            bitmapCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }
        }
        val created = producer()
        synchronized(bitmapCache) {
            bitmapCache.put(key, created)
        }
        return created
    }

    private fun getOrRender(key: String, producer: () -> Bitmap): Bitmap =
        getOrRenderCached(key, producer)

    fun clearCache() {
        synchronized(bitmapCache) { bitmapCache.evictAll() }
    }

    /**
     * Fondo del reproductor moderno a la medida del widget: la portada nítida ocupa [coverFraction] del alto y se
     * disuelve hacia abajo, o del ancho y hacia el otro lado si [isSide].
     */
    fun renderPlayerBackdrop(
        context: Context,
        size: DpSize,
        baseColor: Int,
        artwork: Bitmap?,
        isSide: Boolean,
        coverFraction: Float,
    ): Bitmap {
        val scale = backdropScale(context, size, PLAYER_BACKDROP_EDGE_PX)
        val w = (size.width.value * scale).roundToInt().coerceAtLeast(2)
        val h = (size.height.value * scale).roundToInt().coerceAtLeast(2)
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "none"
        val fraction = (coverFraction * 200f).roundToInt() / 200f
        return getOrRender("play_bg|$isSide|$fraction|${w}x${h}|c$baseColor|$artId") {
            val pixels = if (isSide) {
                // La misma disolución, tumbada: se calcula con los ejes cambiados y se devuelve a su sitio.
                val upright = valid?.let { ensureSoftwareBitmap(it) }?.let { transposed(it) }
                transpose(buildPlayerHeroBackdropPixels(h, w, baseColor, upright, fraction), h, w)
            } else {
                buildPlayerHeroBackdropPixels(w, h, baseColor, valid, fraction)
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            shadeBrightZone(out, pixels, isSide, from = fraction * 0.55f, to = fraction)
            if (valid == null) {
                // Sin portada, la nota de la app ocupa su sitio.
                val coverW = if (isSide) w * fraction * 0.8f else w.toFloat()
                val coverH = if (isSide) h.toFloat() else h * fraction * 0.8f
                val half = (min(coverW, coverH) * 0.20f).roundToInt()
                ContextCompat.getDrawable(context, R.drawable.ic_widget_music_note)?.mutate()?.let { icon ->
                    val cx = (coverW / 2f).roundToInt()
                    val cy = (coverH / 2f).roundToInt()
                    icon.setBounds(cx - half, cy - half, cx + half, cy + half)
                    icon.setTint(Color.White.copy(alpha = 0.26f).toArgb())
                    icon.draw(Canvas(out))
                }
            }
            out
        }
    }

    /** Fondo de la letra a pantalla completa: los colores de la portada difuminados, oscurecidos con [dim]. */
    fun renderPlayerMesh(context: Context, size: DpSize, baseColor: Int, artwork: Bitmap?, dim: Float): Bitmap {
        val scale = backdropScale(context, size, MESH_BACKDROP_EDGE_PX)
        val w = (size.width.value * scale).roundToInt().coerceAtLeast(2)
        val h = (size.height.value * scale).roundToInt().coerceAtLeast(2)
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "none"
        return getOrRender("mesh_bg|${w}x${h}|$dim|c$baseColor|$artId") {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val pixels = buildModernArtworkMeshPixels(w, h, baseColor, valid)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            Canvas(out).drawColor(Color.Black.copy(alpha = max(dim, legibilityShade(pixels, w, h, 0f, 0f))).toArgb())
            out
        }
    }

    /** Cuánto hay que oscurecer un fondo para que el texto blanco se lea: nada, salvo en portadas claras. */
    private fun legibilityShade(pixels: IntArray, w: Int, h: Int, fromX: Float, fromY: Float): Float {
        var sum = 0.0
        var count = 0
        val step = max(1, max(w, h) / 48)
        for (y in (h * fromY).toInt() until h step step) for (x in (w * fromX).toInt() until w step step) {
            sum += ColorUtils.calculateLuminance(pixels[y * w + x])
            count++
        }
        val luminance = if (count == 0) 0f else (sum / count).toFloat()
        return ((luminance - 0.16f) / 0.40f).coerceIn(0f, 1f) * 0.46f
    }

    private fun shadeBrightZone(target: Bitmap, pixels: IntArray, isSide: Boolean, from: Float, to: Float) {
        val w = target.width
        val h = target.height
        val shade = legibilityShade(pixels, w, h, if (isSide) to else 0f, if (isSide) 0f else to)
        if (shade < 0.02f) return
        val dark = Color.Black.copy(alpha = shade).toArgb()
        val clear = Color.Black.copy(alpha = 0f).toArgb()
        val paint = Paint(Paint.DITHER_FLAG).apply {
            shader = if (isSide) {
                LinearGradient(w * from, 0f, w * to, 0f, clear, dark, Shader.TileMode.CLAMP)
            } else {
                LinearGradient(0f, h * from, 0f, h * to, clear, dark, Shader.TileMode.CLAMP)
            }
        }
        Canvas(target).drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun transposed(src: Bitmap): Bitmap {
        val pixels = IntArray(src.width * src.height)
        src.getPixels(pixels, 0, src.width, 0, 0, src.width, src.height)
        return Bitmap.createBitmap(transpose(pixels, src.width, src.height), src.height, src.width, Bitmap.Config.ARGB_8888)
    }

    private fun transpose(pixels: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(pixels.size)
        for (y in 0 until h) for (x in 0 until w) out[x * h + y] = pixels[y * w + x]
        return out
    }

    /** El disco de `GlassDiscPair` con el borde de `glassRim`; el desenfoque no existe en un widget. */
    fun renderGlassDisc(sizePx: Int, strokePx: Float, isActive: Boolean): Bitmap =
        renderGlassCapsule(
            widthPx = sizePx,
            heightPx = sizePx,
            strokePx = strokePx,
            // Gris y no blanco: aclara los fondos oscuros, pero también se ve sobre una portada blanca.
            fill = if (isActive) Color.White.copy(alpha = 0.32f) else Color(0xFF8C8C8C).copy(alpha = 0.34f),
            rim = Color.White.copy(alpha = 0.42f),
        )

    /** Cápsula translúcida con el borde de luz [rim], que se apaga hacia abajo. */
    fun renderGlassCapsule(
        widthPx: Int,
        heightPx: Int,
        strokePx: Float,
        fill: Color,
        rim: Color,
    ): Bitmap = getOrRender("glass|$widthPx|$heightPx|${fill.toArgb()}|${rim.toArgb()}") {
        val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val radius = heightPx / 2f
        val whole = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
        canvas.drawRoundRect(whole, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill.toArgb() })
        val inner = RectF(whole).apply { inset(strokePx / 2f, strokePx / 2f) }
        canvas.drawRoundRect(inner, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            shader = LinearGradient(
                0f, 0f, 0f, heightPx.toFloat(),
                intArrayOf(
                    rim.toArgb(),
                    rim.copy(alpha = rim.alpha * 0.52f).toArgb(),
                    rim.copy(alpha = rim.alpha * 0.33f).toArgb(),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
        })
        out
    }

    fun renderShowcaseSurface(
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        palette: WidgetShowcasePalette,
        glow: Boolean = false,
        midStop: Float = 0.30f,
        fadeStop: Float = 0.54f,
        strokeWidthPx: Float = defaultDensityPx(),
    ): Bitmap {
        val w = widthPx.coerceAtLeast(2)
        val h = heightPx.coerceAtLeast(2)
        val r = radiusPx.coerceAtLeast(0f)
        val stroke = strokeWidthPx.coerceAtLeast(1f)
        val key = buildString(96) {
            append("sc_surf|").append(w).append('x').append(h)
            append("|r").append((r * 10f).roundToInt())
            append("|s").append((stroke * 10f).roundToInt())
            append("|bg").append(Integer.toHexString(palette.cardBackground.toArgb()))
            append("|bs").append(Integer.toHexString(palette.cardBorderStart.toArgb()))
            append("|bm").append(Integer.toHexString(palette.cardBorderMid.toArgb()))
            append("|g").append(if (glow) Integer.toHexString(palette.accentGlow.toArgb()) else "0")
            append("|m").append((midStop * 100f).roundToInt())
            append("|f").append((fadeStop * 100f).roundToInt())
        }
        return getOrRender(key) {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val wf = w.toFloat()
            val hf = h.toFloat()
            val rect = RectF(0f, 0f, wf, hf)
            val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }

            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(
                rect,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.cardBackground.toArgb() },
            )
            if (glow && palette.accentGlow.alpha > 0.001f) {
                val cx = wf * 0.28f
                val cy = hf * 0.28f
                val glowR = (wf * 0.9f).coerceAtLeast(1f)
                val glowStart = palette.accentGlow.toArgb()
                val glowEnd = palette.accentGlow.copy(alpha = 0f).toArgb()
                canvas.drawCircle(
                    cx,
                    cy,
                    glowR,
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                        shader = RadialGradient(cx, cy, glowR, glowStart, glowEnd, Shader.TileMode.CLAMP)
                    },
                )
            }
            canvas.restore()

            drawHalfFadeBorder(
                canvas = canvas,
                width = wf,
                height = hf,
                radius = r,
                strokeWidth = stroke,
                startColor = palette.cardBorderStart,
                midColor = palette.cardBorderMid,
                midStop = midStop,
                fadeStop = fadeStop,
            )
            out
        }
    }

    fun renderShowcasePlayButton(
        context: Context,
        sizePx: Int,
        haloPadPx: Int,
        palette: WidgetShowcasePalette,
        haloAlpha: Float = 1f,
    ): Bitmap {
        val innerPx = sizePx.coerceAtLeast(4)
        val totalPx = (innerPx + haloPadPx.coerceAtLeast(0)).coerceAtLeast(innerPx)
        val clampedHalo = haloAlpha.coerceIn(0f, 1f)
        val haloColor = palette.playHaloColor.copy(alpha = palette.playHaloColor.alpha * clampedHalo)
        val key = buildString(80) {
            append("sc_play|").append(innerPx).append('|').append(totalPx).append('|')
            append(Integer.toHexString(palette.playButtonBackground.toArgb())).append('|')
            append(Integer.toHexString(palette.playButtonContent.toArgb())).append('|')
            append(Integer.toHexString(haloColor.toArgb()))
        }
        return getOrRender(key) {
            val out = Bitmap.createBitmap(totalPx, totalPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val center = totalPx / 2f
            if (haloColor.alpha > 0.001f) {
                canvas.drawCircle(
                    center,
                    center,
                    center,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = haloColor.toArgb() },
                )
            }
            canvas.drawCircle(
                center,
                center,
                innerPx / 2f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.playButtonBackground.toArgb() },
            )
            runCatching { ContextCompat.getDrawable(context, R.drawable.ic_play_rounded) }.getOrNull()?.mutate()?.let { d ->
                val iconPx = (innerPx * 0.56f).roundToInt().coerceAtLeast(2)
                val left = ((totalPx - iconPx) / 2f).roundToInt()
                d.setBounds(left, left, left + iconPx, left + iconPx)
                d.setTint(palette.playButtonContent.toArgb())
                d.draw(canvas)
            }
            out
        }
    }

    fun renderShowcaseCover(
        artwork: Bitmap?,
        sizePx: Int,
        radiusPx: Float,
        palette: WidgetShowcasePalette,
        showPlayingBars: Boolean = false,
        strokeWidthPx: Float = defaultDensityPx(),
        context: Context? = null,
    ): Bitmap {
        val s = sizePx.coerceAtLeast(4)
        val r = radiusPx.coerceAtLeast(0f)
        val stroke = strokeWidthPx.coerceAtLeast(1f)
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "none"
        val key = buildString(96) {
            append("sc_cov|").append(artId).append('|').append(s)
            append("|r").append((r * 10f).roundToInt())
            append("|s").append((stroke * 10f).roundToInt())
            append("|ph").append(Integer.toHexString(palette.coverPlaceholderBg.toArgb()))
            append("|rm").append(Integer.toHexString(palette.coverRimStart.toArgb()))
            append("|pb").append(if (showPlayingBars) '1' else '0')
        }
        return getOrRender(key) {
            val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val sf = s.toFloat()
            val rect = RectF(0f, 0f, sf, sf)
            val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }

            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(
                rect,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.coverPlaceholderBg.toArgb() },
            )
            if (valid != null) {
                val safeBmp = if (valid.config == Bitmap.Config.HARDWARE) {
                    valid.copy(Bitmap.Config.ARGB_8888, false) ?: valid
                } else {
                    valid
                }
                drawCenterCrop(
                    canvas = canvas,
                    src = safeBmp,
                    dstW = sf,
                    dstH = sf,
                    verticalBias = 0.5f,
                    paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )
            } else {
                context?.let { ctx ->
                    runCatching { ContextCompat.getDrawable(ctx, R.drawable.ic_widget_music_note) }.getOrNull()?.mutate()?.let { d ->
                        val noteSize = (s * 0.42f).roundToInt().coerceAtLeast(4)
                        val pad = (s - noteSize) / 2
                        d.setBounds(pad, pad, pad + noteSize, pad + noteSize)
                        d.setTint(palette.titleColor.copy(alpha = 0.42f).toArgb())
                        d.draw(canvas)
                    }
                }
            }
            if (showPlayingBars) {
                drawRecentsPlayingBarsOverlay(canvas, sf, stroke)
            }
            canvas.restore()

            // Borde diagonal de portada con los mismos stops que RecentsSpotlightCard (0.38 / 0.56).
            drawHalfFadeBorder(
                canvas = canvas,
                width = sf,
                height = sf,
                radius = r,
                strokeWidth = stroke,
                startColor = palette.coverRimStart,
                midColor = palette.coverRimStart.copy(alpha = palette.coverRimStart.alpha * 0.25f),
                midStop = 0.38f,
                fadeStop = 0.56f,
            )
            out
        }
    }

    fun renderPlayerScrubber(
        widthPx: Int,
        heightPx: Int,
        progress: Float,
        ink: WidgetInk,
        trackInk: WidgetInk? = null,
        trackAlpha: Float = 0.36f,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(4)
        val h = heightPx.coerceAtLeast(2)
        val clamped = progress.coerceIn(0f, 1f)
        val filledPx = if (clamped <= 0.002f) 0 else (w * clamped).roundToInt().coerceIn(h, w)
        val key = buildString(80) {
            append("p_scrub|").append(w).append('x').append(h)
            append("|f").append(filledPx)
            append('|').append(ink.cacheKey)
            append('|').append(trackInk?.cacheKey ?: (trackAlpha * 100f).roundToInt())
        }
        return getOrRender(key) {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val wf = w.toFloat()
            val hf = h.toFloat()
            val r = hf / 2f

            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                if (trackInk != null) {
                    shader = trackInk.createShader(0f, wf)
                    alpha = (trackAlpha.coerceIn(0f, 1f) * 255f).roundToInt()
                } else {
                    shader = ink.createShader(0f, wf)
                    alpha = (trackAlpha.coerceIn(0f, 1f) * 255f).roundToInt()
                }
            }
            canvas.drawRoundRect(RectF(0f, 0f, wf, hf), r, r, trackPaint)

            if (filledPx > 0) {
                val activePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = ink.createShader(0f, wf)
                }
                canvas.drawRoundRect(RectF(0f, 0f, filledPx.toFloat(), hf), r, r, activePaint)
            }
            out
        }
    }

    private fun drawHalfFadeBorder(
        canvas: Canvas,
        width: Float,
        height: Float,
        radius: Float,
        strokeWidth: Float,
        startColor: Color,
        midColor: Color,
        midStop: Float,
        fadeStop: Float,
    ) {
        if (startColor.alpha <= 0.001f || width <= strokeWidth || height <= strokeWidth) return
        val inset = strokeWidth / 2f
        val corner = (radius - inset).coerceAtLeast(0f)
        val clearArgb = midColor.copy(alpha = 0f).toArgb()
        val mStop = midStop.coerceIn(0.01f, 0.98f)
        val fStop = fadeStop.coerceIn(mStop + 0.01f, 0.99f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            shader = LinearGradient(
                0f,
                0f,
                width,
                height,
                intArrayOf(startColor.toArgb(), midColor.toArgb(), clearArgb, clearArgb),
                floatArrayOf(0f, mStop, fStop, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(RectF(inset, inset, width - inset, height - inset), corner, corner, paint)
    }

    private fun drawRecentsPlayingBarsOverlay(canvas: Canvas, coverSizePx: Float, dpPx: Float) {
        val unit = min(dpPx.coerceAtLeast(1f), (coverSizePx * 0.72f) / 24f)
        val plateSize = 24f * unit
        val plateLeft = (coverSizePx - plateSize) / 2f
        val plateTop = (coverSizePx - plateSize) / 2f
        val plateRadius = 6f * unit

        canvas.drawRoundRect(
            RectF(plateLeft, plateTop, plateLeft + plateSize, plateTop + plateSize),
            plateRadius,
            plateRadius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.Black.copy(alpha = 0.52f).toArgb()
            },
        )

        val barW = 3f * unit
        val gap = 2f * unit
        val maxH = 14f * unit
        val barR = 2f * unit
        val totalW = barW * 3f + gap * 2f
        val startX = (coverSizePx - totalW) / 2f
        val bottomY = (coverSizePx + maxH) / 2f
        val heights = floatArrayOf(maxH * 0.80f, maxH * 0.98f, maxH * 0.58f)
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE }

        for (i in heights.indices) {
            val bx = startX + i * (barW + gap)
            val bh = heights[i]
            canvas.drawRoundRect(RectF(bx, bottomY - bh, bx + barW, bottomY), barR, barR, barPaint)
        }
    }

    /**
     * Reproduce la malla de ModernPlayerBackdrop: rejilla 6x6 con fila 0 en la costura,
     * filas inferiores volteadas y rotadas con semilla determinista, realce HSL (1.12 / piso 0.045),
     * remuestreo smoothstep a 32x32, 3 pases de box blur en flotante y scrim 0.06..0.30 sin bandas.
     */
    private fun buildModernArtworkMeshPixels(w: Int, h: Int, baseColor: Int, artwork: Bitmap?): IntArray {
        val out = IntArray(w * h)
        val safeArt = artwork?.let { ensureSoftwareBitmap(it) }
        if (safeArt == null) {
            val fallback = tuneMeshBase(baseColor)
            val fr = ((fallback ushr 16) and 0xFF).toFloat()
            val fg = ((fallback ushr 8) and 0xFF).toFloat()
            val fb = (fallback and 0xFF).toFloat()
            for (y in 0 until h) {
                val u = y / (h - 1f).coerceAtLeast(1f)
                val keep = 1f - lerpScalar(0.06f, 0.30f, u)
                val rowOff = y * w
                val bayerRow = (y and 7) * 8
                for (x in 0 until w) {
                    val dither = (BAYER_8X8[bayerRow + (x and 7)] - 31.5f) * (0.9f / 64f)
                    val r = (fr * keep + dither).roundToInt().coerceIn(0, 255)
                    val g = (fg * keep + dither).roundToInt().coerceIn(0, 255)
                    val b = (fb * keep + dither).roundToInt().coerceIn(0, 255)
                    out[rowOff + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            return out
        }

        val mesh = computeMeshFloat32FromBitmap(safeArt)
        for (y in 0 until h) {
            val u = y / (h - 1f).coerceAtLeast(1f)
            val keep = 1f - lerpScalar(0.06f, 0.30f, u)
            val fy = (y + 0.5f) / h * MESH_TEX - 0.5f
            val rowOff = y * w
            val bayerRow = (y and 7) * 8
            for (x in 0 until w) {
                val fx = (x + 0.5f) / w * MESH_TEX - 0.5f
                val dither = (BAYER_8X8[bayerRow + (x and 7)] - 31.5f) * (0.9f / 64f)
                val mr = sampleFloatRgbChannel(mesh, MESH_TEX, MESH_TEX, fx, fy, 0)
                val mg = sampleFloatRgbChannel(mesh, MESH_TEX, MESH_TEX, fx, fy, 1)
                val mb = sampleFloatRgbChannel(mesh, MESH_TEX, MESH_TEX, fx, fy, 2)
                val r = (mr * keep + dither).roundToInt().coerceIn(0, 255)
                val g = (mg * keep + dither).roundToInt().coerceIn(0, 255)
                val b = (mb * keep + dither).roundToInt().coerceIn(0, 255)
                out[rowOff + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    /**
     * Héroe estilo Player.png: portada nítida arriba que se disuelve mediante desenfoque
     * progresivamente más fuerte (pirámide CPU box blur) hacia la malla difuminada inferior.
     */
    private fun buildPlayerHeroBackdropPixels(
        w: Int,
        h: Int,
        baseColor: Int,
        artwork: Bitmap?,
        heroFraction: Float = HERO_FRACTION,
    ): IntArray {
        val safeArt = artwork?.let { ensureSoftwareBitmap(it) }
            ?: return buildModernArtworkMeshPixels(w, h, baseColor, null)

        val heroH = (h * heroFraction).roundToInt().coerceIn(8, h)
        // Los tramos del fundido están pensados para [HERO_FRACTION] y se estiran con la portada.
        val reach = heroFraction / HERO_FRACTION
        val level0 = cropBitmapBilinear(safeArt, w, heroH, verticalBias = 0.24f)

        val w1 = (w / 3).coerceIn(16, 240)
        val h1 = (heroH / 3).coerceIn(12, 180)
        val level1 = boxBlurArgbBuffer(
            src = downscaleArgbBuffer(level0, w, heroH, w1, h1),
            width = w1,
            height = h1,
            radius = 2,
            passes = 3,
        )

        val w2 = (w / 6).coerceIn(12, 120)
        val h2 = (heroH / 6).coerceIn(8, 90)
        val level2 = boxBlurArgbBuffer(
            src = downscaleArgbBuffer(level1, w1, h1, w2, h2),
            width = w2,
            height = h2,
            radius = 3,
            passes = 3,
        )

        val w3 = (w / 12).coerceIn(8, 60)
        val h3 = (heroH / 12).coerceIn(6, 48)
        val level3 = boxBlurArgbBuffer(
            src = downscaleArgbBuffer(level2, w2, h2, w3, h3),
            width = w3,
            height = h3,
            radius = 4,
            passes = 3,
        )

        // La malla nace del borde inferior real del recorte héroe para que la costura sea invisible.
        val mesh = computeMeshFloat32FromPixels(level0, w, heroH)
        val topShadeMax = headerShadeFromBuffer(level0, w, heroH)
        val meshSeamStart = 0.44f * reach
        val meshSeamEnd = 0.72f * reach
        val blurStart = 0.24f * reach
        val blurEnd = 0.64f * reach
        val out = IntArray(w * h)
        val sampleScratchA = FloatArray(3)
        val sampleScratchB = FloatArray(3)

        for (y in 0 until h) {
            val u = y / (h - 1f).coerceAtLeast(1f)
            val heroNormY = (y.toFloat() / (heroH - 1f).coerceAtLeast(1f)).coerceIn(0f, 1f)
            val blurProgress = smootherStep01((u - blurStart) / (blurEnd - blurStart)) * 3f
            val meshMix = smootherStep01((u - meshSeamStart) / (meshSeamEnd - meshSeamStart))
            val meshNormY = ((u - meshSeamStart) / (1f - meshSeamStart)).coerceIn(0f, 1f)
            val meshFy = meshNormY * (MESH_TEX - 1f)

            val topScrim = if (u < 0.22f) {
                val factor = (1f - u / 0.22f).toDouble().pow(1.5).toFloat()
                topShadeMax * factor
            } else {
                0f
            }
            val backdropScrim = lerpScalar(0.06f, 0.30f, u) * smootherStep01((u - 0.20f * reach) / (0.52f * reach))
            val keep = (1f - max(topScrim, backdropScrim)).coerceIn(0f, 1f)

            val rowOff = y * w
            val bayerRow = (y and 7) * 8
            val clampedHeroY = y.coerceAtMost(heroH - 1)

            for (x in 0 until w) {
                var cr = 0f
                var cg = 0f
                var cb = 0f

                if (meshMix < 0.999f) {
                    val normX = (x + 0.5f) / w
                    when {
                        blurProgress <= 0.001f -> {
                            val p = level0[clampedHeroY * w + x]
                            cr = ((p ushr 16) and 0xFF).toFloat()
                            cg = ((p ushr 8) and 0xFF).toFloat()
                            cb = (p and 0xFF).toFloat()
                        }
                        blurProgress <= 1f -> {
                            val p = level0[clampedHeroY * w + x]
                            val r0 = ((p ushr 16) and 0xFF).toFloat()
                            val g0 = ((p ushr 8) and 0xFF).toFloat()
                            val b0 = (p and 0xFF).toFloat()
                            sampleArgbBilinear(level1, w1, h1, normX, heroNormY, sampleScratchB)
                            cr = lerpScalar(r0, sampleScratchB[0], blurProgress)
                            cg = lerpScalar(g0, sampleScratchB[1], blurProgress)
                            cb = lerpScalar(b0, sampleScratchB[2], blurProgress)
                        }
                        blurProgress <= 2f -> {
                            val t = blurProgress - 1f
                            sampleArgbBilinear(level1, w1, h1, normX, heroNormY, sampleScratchA)
                            sampleArgbBilinear(level2, w2, h2, normX, heroNormY, sampleScratchB)
                            cr = lerpScalar(sampleScratchA[0], sampleScratchB[0], t)
                            cg = lerpScalar(sampleScratchA[1], sampleScratchB[1], t)
                            cb = lerpScalar(sampleScratchA[2], sampleScratchB[2], t)
                        }
                        else -> {
                            val t = (blurProgress - 2f).coerceIn(0f, 1f)
                            sampleArgbBilinear(level2, w2, h2, normX, heroNormY, sampleScratchA)
                            sampleArgbBilinear(level3, w3, h3, normX, heroNormY, sampleScratchB)
                            cr = lerpScalar(sampleScratchA[0], sampleScratchB[0], t)
                            cg = lerpScalar(sampleScratchA[1], sampleScratchB[1], t)
                            cb = lerpScalar(sampleScratchA[2], sampleScratchB[2], t)
                        }
                    }
                }

                if (meshMix > 0.001f) {
                    val meshFx = (x + 0.5f) / w * MESH_TEX - 0.5f
                    val mr = sampleFloatRgbChannel(mesh, MESH_TEX, MESH_TEX, meshFx, meshFy, 0)
                    val mg = sampleFloatRgbChannel(mesh, MESH_TEX, MESH_TEX, meshFx, meshFy, 1)
                    val mb = sampleFloatRgbChannel(mesh, MESH_TEX, MESH_TEX, meshFx, meshFy, 2)
                    cr = lerpScalar(cr, mr, meshMix)
                    cg = lerpScalar(cg, mg, meshMix)
                    cb = lerpScalar(cb, mb, meshMix)
                }

                val dither = (BAYER_8X8[bayerRow + (x and 7)] - 31.5f) * (0.9f / 64f)
                val rOut = (cr * keep + dither).roundToInt().coerceIn(0, 255)
                val gOut = (cg * keep + dither).roundToInt().coerceIn(0, 255)
                val bOut = (cb * keep + dither).roundToInt().coerceIn(0, 255)
                out[rowOff + x] = (0xFF shl 24) or (rOut shl 16) or (gOut shl 8) or bOut
            }
        }
        return out
    }

    internal fun ensureSoftwareBitmap(src: Bitmap): Bitmap? {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
        return if (src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            src
        }
    }

    private fun headerShadeFromBuffer(pixels: IntArray, w: Int, h: Int): Float {
        if (w <= 0 || h <= 0) return 0.22f
        val y = ((h - 1) / 8).coerceIn(0, h - 1)
        var brightest = 0.0
        for (col in 1..7) {
            val x = (((w - 1) * col) / 8).coerceIn(0, w - 1)
            val lum = ColorUtils.calculateLuminance(pixels[y * w + x])
            if (lum > brightest) brightest = lum
        }
        return (0.08f + brightest.toFloat() * 0.36f).coerceIn(0.08f, 0.44f)
    }

    private fun computeMeshFloat32FromBitmap(source: Bitmap): FloatArray {
        val width = source.width
        val height = source.height
        val cols = MESH_GRID.coerceAtMost(width)
        val rows = MESH_GRID.coerceAtMost(height)
        val rowStep = (height / MESH_SAMPLE).coerceAtLeast(1)
        val colStep = (width / MESH_SAMPLE).coerceAtLeast(1)
        val cells = rows * cols
        val red = LongArray(cells)
        val green = LongArray(cells)
        val blue = LongArray(cells)
        val count = IntArray(cells)
        val line = IntArray(width)

        var y = 0
        while (y < height) {
            source.getPixels(line, 0, width, 0, y, width, 1)
            val rowBase = ((height - 1 - y) * rows / height) * cols
            var x = 0
            while (x < width) {
                val cell = rowBase + x * cols / width
                val pixel = line[x]
                red[cell] += (pixel ushr 16) and 0xFF
                green[cell] += (pixel ushr 8) and 0xFF
                blue[cell] += pixel and 0xFF
                count[cell]++
                x += colStep
            }
            y += rowStep
        }
        return buildSmoothedMeshFloat32(red, green, blue, count, cols, rows)
    }

    private fun computeMeshFloat32FromPixels(pixels: IntArray, width: Int, height: Int): FloatArray {
        val cols = MESH_GRID.coerceAtMost(width)
        val rows = MESH_GRID.coerceAtMost(height)
        val rowStep = (height / MESH_SAMPLE).coerceAtLeast(1)
        val colStep = (width / MESH_SAMPLE).coerceAtLeast(1)
        val cells = rows * cols
        val red = LongArray(cells)
        val green = LongArray(cells)
        val blue = LongArray(cells)
        val count = IntArray(cells)

        var y = 0
        while (y < height) {
            val srcRow = y * width
            val rowBase = ((height - 1 - y) * rows / height) * cols
            var x = 0
            while (x < width) {
                val cell = rowBase + x * cols / width
                val pixel = pixels[srcRow + x]
                red[cell] += (pixel ushr 16) and 0xFF
                green[cell] += (pixel ushr 8) and 0xFF
                blue[cell] += pixel and 0xFF
                count[cell]++
                x += colStep
            }
            y += rowStep
        }
        return buildSmoothedMeshFloat32(red, green, blue, count, cols, rows)
    }

    private fun buildSmoothedMeshFloat32(
        red: LongArray,
        green: LongArray,
        blue: LongArray,
        count: IntArray,
        cols: Int,
        rows: Int,
    ): FloatArray {
        val cells = rows * cols
        val hsl = FloatArray(3)
        val grid = IntArray(cells) { cell ->
            val n = count[cell].coerceAtLeast(1)
            val avg = (0xFF shl 24) or
                ((red[cell] / n).toInt() shl 16) or
                ((green[cell] / n).toInt() shl 8) or
                (blue[cell] / n).toInt()
            ColorUtils.colorToHSL(avg, hsl)
            hsl[1] = (hsl[1] * MESH_VIBRANCE).coerceAtMost(1f)
            hsl[2] = hsl[2].coerceAtLeast(MESH_FLOOR)
            ColorUtils.HSLToColor(hsl)
        }

        val seed = grid.contentHashCode()
        val rotated = if (rows <= 1) {
            grid
        } else {
            val random = Random(seed)
            val mirror = random.nextBoolean()
            val shift = random.nextInt(cols)
            val copy = grid.copyOf()
            for (row in 1 until rows) {
                val base = row * cols
                for (x in 0 until cols) {
                    val srcX = if (mirror) cols - 1 - x else x
                    copy[base + x] = grid[base + (srcX + shift) % cols]
                }
            }
            copy
        }

        var texels = FloatArray(MESH_TEX * MESH_TEX * 3)
        for (ty in 0 until MESH_TEX) {
            val fy = (ty + 0.5f) / MESH_TEX * rows - 0.5f
            val y0 = floor(fy).toInt().coerceIn(0, rows - 1)
            val y1 = (y0 + 1).coerceAtMost(rows - 1)
            val wy = smoothstep01(fy - y0)
            for (tx in 0 until MESH_TEX) {
                val fx = (tx + 0.5f) / MESH_TEX * cols - 0.5f
                val x0 = floor(fx).toInt().coerceIn(0, cols - 1)
                val x1 = (x0 + 1).coerceAtMost(cols - 1)
                val wx = smoothstep01(fx - x0)

                val c00 = rotated[y0 * cols + x0]
                val c10 = rotated[y0 * cols + x1]
                val c01 = rotated[y1 * cols + x0]
                val c11 = rotated[y1 * cols + x1]

                val idx = (ty * MESH_TEX + tx) * 3
                texels[idx] = bilerpChannel(c00, c10, c01, c11, 16, wx, wy)
                texels[idx + 1] = bilerpChannel(c00, c10, c01, c11, 8, wx, wy)
                texels[idx + 2] = bilerpChannel(c00, c10, c01, c11, 0, wx, wy)
            }
        }
        texels = boxBlurFloatRgb(texels, MESH_TEX, MESH_TEX, MESH_BLUR_RADIUS, MESH_BLUR_PASSES)
        return texels
    }

    private fun bilerpChannel(
        c00: Int,
        c10: Int,
        c01: Int,
        c11: Int,
        shift: Int,
        wx: Float,
        wy: Float,
    ): Float {
        val v00 = ((c00 ushr shift) and 0xFF).toFloat()
        val v10 = ((c10 ushr shift) and 0xFF).toFloat()
        val v01 = ((c01 ushr shift) and 0xFF).toFloat()
        val v11 = ((c11 ushr shift) and 0xFF).toFloat()
        val top = v00 + (v10 - v00) * wx
        val bot = v01 + (v11 - v01) * wx
        return top + (bot - top) * wy
    }

    private fun boxBlurFloatRgb(
        src: FloatArray,
        width: Int,
        height: Int,
        radius: Int,
        passes: Int,
    ): FloatArray {
        if (radius <= 0 || passes <= 0) return src
        val curr = src.copyOf()
        val temp = FloatArray(curr.size)
        val invSpan = 1f / (radius * 2 + 1).toFloat()
        repeat(passes) {
            for (y in 0 until height) {
                val rowOff = y * width
                var rSum = 0f
                var gSum = 0f
                var bSum = 0f
                for (k in -radius..radius) {
                    val idx = (rowOff + k.coerceIn(0, width - 1)) * 3
                    rSum += curr[idx]
                    gSum += curr[idx + 1]
                    bSum += curr[idx + 2]
                }
                for (x in 0 until width) {
                    val dstIdx = (rowOff + x) * 3
                    temp[dstIdx] = rSum * invSpan
                    temp[dstIdx + 1] = gSum * invSpan
                    temp[dstIdx + 2] = bSum * invSpan
                    val outIdx = (rowOff + (x - radius).coerceIn(0, width - 1)) * 3
                    val inIdx = (rowOff + (x + radius + 1).coerceIn(0, width - 1)) * 3
                    rSum += curr[inIdx] - curr[outIdx]
                    gSum += curr[inIdx + 1] - curr[outIdx + 1]
                    bSum += curr[inIdx + 2] - curr[outIdx + 2]
                }
            }
            for (x in 0 until width) {
                var rSum = 0f
                var gSum = 0f
                var bSum = 0f
                for (k in -radius..radius) {
                    val idx = (k.coerceIn(0, height - 1) * width + x) * 3
                    rSum += temp[idx]
                    gSum += temp[idx + 1]
                    bSum += temp[idx + 2]
                }
                for (y in 0 until height) {
                    val dstIdx = (y * width + x) * 3
                    curr[dstIdx] = rSum * invSpan
                    curr[dstIdx + 1] = gSum * invSpan
                    curr[dstIdx + 2] = bSum * invSpan
                    val outIdx = ((y - radius).coerceIn(0, height - 1) * width + x) * 3
                    val inIdx = ((y + radius + 1).coerceIn(0, height - 1) * width + x) * 3
                    rSum += temp[inIdx] - temp[outIdx]
                    gSum += temp[inIdx + 1] - temp[outIdx + 1]
                    bSum += temp[inIdx + 2] - temp[outIdx + 2]
                }
            }
        }
        return curr
    }

    private fun sampleFloatRgbChannel(
        buf: FloatArray,
        w: Int,
        h: Int,
        fx: Float,
        fy: Float,
        channel: Int,
    ): Float {
        val x0 = floor(fx).toInt().coerceIn(0, w - 1)
        val x1 = (x0 + 1).coerceIn(0, w - 1)
        val wx = (fx - floor(fx)).coerceIn(0f, 1f)
        val y0 = floor(fy).toInt().coerceIn(0, h - 1)
        val y1 = (y0 + 1).coerceIn(0, h - 1)
        val wy = (fy - floor(fy)).coerceIn(0f, 1f)

        val v00 = buf[(y0 * w + x0) * 3 + channel]
        val v10 = buf[(y0 * w + x1) * 3 + channel]
        val v01 = buf[(y1 * w + x0) * 3 + channel]
        val v11 = buf[(y1 * w + x1) * 3 + channel]
        val top = v00 + (v10 - v00) * wx
        val bot = v01 + (v11 - v01) * wx
        return top + (bot - top) * wy
    }

    private fun cropBitmapBilinear(src: Bitmap, dstW: Int, dstH: Int, verticalBias: Float): IntArray {
        val sw = src.width
        val sh = src.height
        val srcPixels = IntArray(sw * sh)
        src.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)

        val scale = max(dstW.toFloat() / sw.toFloat(), dstH.toFloat() / sh.toFloat())
        val cropW = (dstW / scale).coerceAtMost(sw.toFloat())
        val cropH = (dstH / scale).coerceAtMost(sh.toFloat())
        val startX = (sw - cropW) * 0.5f
        val startY = (sh - cropH) * verticalBias.coerceIn(0f, 1f)

        val out = IntArray(dstW * dstH)
        for (y in 0 until dstH) {
            val sy = startY + (y + 0.5f) / dstH * cropH - 0.5f
            val y0 = floor(sy).toInt().coerceIn(0, sh - 1)
            val y1 = (y0 + 1).coerceAtMost(sh - 1)
            val wy = (sy - floor(sy)).coerceIn(0f, 1f)
            val row0 = y0 * sw
            val row1 = y1 * sw
            val dstRow = y * dstW
            for (x in 0 until dstW) {
                val sx = startX + (x + 0.5f) / dstW * cropW - 0.5f
                val x0 = floor(sx).toInt().coerceIn(0, sw - 1)
                val x1 = (x0 + 1).coerceAtMost(sw - 1)
                val wx = (sx - floor(sx)).coerceIn(0f, 1f)

                val c00 = srcPixels[row0 + x0]
                val c10 = srcPixels[row0 + x1]
                val c01 = srcPixels[row1 + x0]
                val c11 = srcPixels[row1 + x1]

                val r = bilerpChannel(c00, c10, c01, c11, 16, wx, wy).roundToInt().coerceIn(0, 255)
                val g = bilerpChannel(c00, c10, c01, c11, 8, wx, wy).roundToInt().coerceIn(0, 255)
                val b = bilerpChannel(c00, c10, c01, c11, 0, wx, wy).roundToInt().coerceIn(0, 255)
                out[dstRow + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun downscaleArgbBuffer(src: IntArray, srcW: Int, srcH: Int, dstW: Int, dstH: Int): IntArray {
        val out = IntArray(dstW * dstH)
        for (dy in 0 until dstH) {
            val y0 = (dy * srcH) / dstH
            val y1 = (((dy + 1) * srcH) / dstH).coerceAtLeast(y0 + 1).coerceAtMost(srcH)
            for (dx in 0 until dstW) {
                val x0 = (dx * srcW) / dstW
                val x1 = (((dx + 1) * srcW) / dstW).coerceAtLeast(x0 + 1).coerceAtMost(srcW)
                var rSum = 0
                var gSum = 0
                var bSum = 0
                var n = 0
                for (sy in y0 until y1) {
                    val row = sy * srcW
                    for (sx in x0 until x1) {
                        val c = src[row + sx]
                        rSum += (c ushr 16) and 0xFF
                        gSum += (c ushr 8) and 0xFF
                        bSum += c and 0xFF
                        n++
                    }
                }
                val div = n.coerceAtLeast(1)
                out[dy * dstW + dx] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            }
        }
        return out
    }

    private fun boxBlurArgbBuffer(
        src: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        passes: Int,
    ): IntArray {
        if (radius <= 0 || passes <= 0 || width <= 1 || height <= 1) return src
        val effR = radius.coerceAtMost(min(width, height) / 2).coerceAtLeast(1)
        val curr = src.copyOf()
        val temp = IntArray(width * height)
        val div = 2 * effR + 1
        repeat(passes) {
            for (y in 0 until height) {
                val row = y * width
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -effR..effR) {
                    val px = curr[row + i.coerceIn(0, width - 1)]
                    rSum += (px ushr 16) and 0xFF
                    gSum += (px ushr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (x in 0 until width) {
                    temp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val rem = curr[row + (x - effR).coerceIn(0, width - 1)]
                    val add = curr[row + (x + effR + 1).coerceIn(0, width - 1)]
                    rSum += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
                    gSum += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
                    bSum += (add and 0xFF) - (rem and 0xFF)
                }
            }
            for (x in 0 until width) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (i in -effR..effR) {
                    val px = temp[i.coerceIn(0, height - 1) * width + x]
                    rSum += (px ushr 16) and 0xFF
                    gSum += (px ushr 8) and 0xFF
                    bSum += px and 0xFF
                }
                for (y in 0 until height) {
                    curr[y * width + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val rem = temp[(y - effR).coerceIn(0, height - 1) * width + x]
                    val add = temp[(y + effR + 1).coerceIn(0, height - 1) * width + x]
                    rSum += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
                    gSum += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
                    bSum += (add and 0xFF) - (rem and 0xFF)
                }
            }
        }
        return curr
    }

    private fun sampleArgbBilinear(
        buf: IntArray,
        w: Int,
        h: Int,
        normX: Float,
        normY: Float,
        outRgb: FloatArray,
    ) {
        val fx = normX * w - 0.5f
        val fy = normY * h - 0.5f
        val x0 = floor(fx).toInt().coerceIn(0, w - 1)
        val x1 = (x0 + 1).coerceIn(0, w - 1)
        val wx = (fx - floor(fx)).coerceIn(0f, 1f)
        val y0 = floor(fy).toInt().coerceIn(0, h - 1)
        val y1 = (y0 + 1).coerceIn(0, h - 1)
        val wy = (fy - floor(fy)).coerceIn(0f, 1f)

        val c00 = buf[y0 * w + x0]
        val c10 = buf[y0 * w + x1]
        val c01 = buf[y1 * w + x0]
        val c11 = buf[y1 * w + x1]
        outRgb[0] = bilerpChannel(c00, c10, c01, c11, 16, wx, wy)
        outRgb[1] = bilerpChannel(c00, c10, c01, c11, 8, wx, wy)
        outRgb[2] = bilerpChannel(c00, c10, c01, c11, 0, wx, wy)
    }

    private fun smoothstep01(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun smootherStep01(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * x * (x * (x * 6f - 15f) + 10f)
    }

    private fun defaultDensityPx(): Float =
        runCatching { Resources.getSystem().displayMetrics.density }.getOrDefault(1f).coerceAtLeast(1f)

    fun renderShapedArtwork(
        artwork: Bitmap?,
        sizePx: Int,
        shape: ArtworkShape = ArtworkShape.DEFAULT,
        context: Context? = null,
        fallbackColor: Int = 0xFF23232A.toInt(),
    ): Bitmap {
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "fb_$fallbackColor"
        val key = "shaped|$artId|$sizePx|$shape"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val path = buildArtworkShapePath(sizePx.toFloat(), shape)
            canvas.save()
            canvas.clipPath(path)
            if (valid != null) {
                val safe = ensureSoftwareBitmap(valid) ?: valid
                drawCenterCrop(canvas, safe, sizePx.toFloat(), sizePx.toFloat(), 0.45f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                drawMusicPlaceholder(canvas, sizePx, sizePx, fallbackColor, context)
            }
            canvas.restore()
            canvas.drawPath(
                path,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                    color = AndroidColor.argb(48, 255, 255, 255)
                },
            )
            out
        }
    }

    fun renderRoundedArtwork(
        artwork: Bitmap?,
        sizePx: Int,
        radiusPx: Float,
        context: Context? = null,
        fallbackColor: Int = 0xFF23232A.toInt(),
    ): Bitmap {
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "fb_$fallbackColor"
        val key = "art3|$artId|$sizePx|r${radiusPx.toInt()}"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
            val path = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            if (valid != null) {
                val safe = ensureSoftwareBitmap(valid) ?: valid
                drawCenterCrop(canvas, safe, sizePx.toFloat(), sizePx.toFloat(), 0.45f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                drawMusicPlaceholder(canvas, sizePx, sizePx, fallbackColor, context)
            }
            canvas.restore()
            drawHalfFadeBorder(
                canvas = canvas,
                width = sizePx.toFloat(),
                height = sizePx.toFloat(),
                radius = radiusPx,
                strokeWidth = 1.6f,
                startColor = Color.White.copy(alpha = 0.22f),
                midColor = Color.White.copy(alpha = 0.055f),
                midStop = 0.38f,
                fadeStop = 0.56f,
            )
            out
        }
    }

    fun renderProfileAvatar(
        context: Context,
        avatar: Bitmap?,
        displayName: String,
        sizePx: Int,
        isDark: Boolean,
    ): Bitmap {
        val valid = avatar?.takeUnless { it.isRecycled }
        val key = if (valid != null) "avatar|${valid.generationId}|$sizePx|$isDark"
        else "avatar_init|${displayName.take(1)}|$sizePx|$isDark"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val c = sizePx / 2f
            val r = sizePx / 2f - 2f
            val path = Path().apply { addCircle(c, c, r, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            if (valid != null) {
                val safe = ensureSoftwareBitmap(valid) ?: valid
                drawCenterCrop(canvas, safe, sizePx.toFloat(), sizePx.toFloat(), 0.35f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                canvas.drawCircle(
                    c, c, r,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
                            if (isDark) 0xFF343440.toInt() else 0xFFD9DCE5.toInt(),
                            if (isDark) 0xFF1F1F26.toInt() else 0xFFB8BDC9.toInt(),
                            Shader.TileMode.CLAMP,
                        )
                    },
                )
                val initial = displayName.trim().firstOrNull()?.uppercase() ?: "O"
                val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isDark) AndroidColor.WHITE else 0xFF141418.toInt()
                    textSize = sizePx * 0.44f
                    textAlign = Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val baseY = c - (txtPaint.descent() + txtPaint.ascent()) / 2f
                canvas.drawText(initial, c, baseY, txtPaint)
            }
            canvas.restore()
            canvas.drawCircle(
                c, c, r,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = 2f
                    color = if (isDark) AndroidColor.argb(72, 255, 255, 255) else AndroidColor.argb(42, 0, 0, 0)
                },
            )
            out
        }
    }

    private fun buildArtworkShapePath(size: Float, shape: ArtworkShape): Path {
        val path = Path()
        val c = size / 2f
        val r = size * 0.49f
        when (shape) {
            ArtworkShape.CIRCLE -> path.addCircle(c, c, r, Path.Direction.CW)
            ArtworkShape.SQUARE -> path.addRoundRect(RectF(0f, 0f, size, size), size * 0.14f, size * 0.14f, Path.Direction.CW)
            ArtworkShape.PILL -> path.addRoundRect(RectF(0f, size * 0.08f, size, size * 0.92f), r, r, Path.Direction.CW)
            ArtworkShape.ARCH -> {
                path.moveTo(0f, size)
                path.lineTo(0f, c)
                path.arcTo(RectF(0f, 0f, size, size), 180f, 180f, false)
                path.lineTo(size, size)
                path.close()
            }
            ArtworkShape.COOKIE_4 -> return scallopedPath(c, r, lobes = 4, depth = 0.10f)
            ArtworkShape.COOKIE_6 -> return scallopedPath(c, r, lobes = 6, depth = 0.09f)
            ArtworkShape.COOKIE_7 -> return scallopedPath(c, r, lobes = 7, depth = 0.085f)
            ArtworkShape.CLOVER_4 -> return scallopedPath(c, r, lobes = 4, depth = 0.19f)
            ArtworkShape.PENTAGON -> return polygonPath(c, r, sides = 5)
            ArtworkShape.ARROW,
            ArtworkShape.DEFAULT -> path.addRoundRect(RectF(0f, 0f, size, size), size * 0.22f, size * 0.22f, Path.Direction.CW)
        }
        return path
    }

    private fun scallopedPath(c: Float, r: Float, lobes: Int, depth: Float): Path {
        val path = Path()
        val steps = 96
        for (i in 0..steps) {
            val angle = (2.0 * PI * i) / steps - PI / 2.0
            val mod = 1.0 - depth + depth * cos(angle * lobes)
            val x = c + (r * mod * cos(angle)).toFloat()
            val y = c + (r * mod * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun polygonPath(c: Float, r: Float, sides: Int): Path {
        val path = Path()
        for (i in 0 until sides) {
            val angle = (2.0 * PI * i) / sides - PI / 2.0
            val x = c + (r * cos(angle)).toFloat()
            val y = c + (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun drawMusicPlaceholder(canvas: Canvas, w: Int, h: Int, baseColor: Int, context: Context?) {
        val top = ColorUtils.blendARGB(baseColor, AndroidColor.WHITE, 0.14f)
        val bot = ColorUtils.blendARGB(baseColor, AndroidColor.BLACK, 0.24f)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), top, bot, Shader.TileMode.CLAMP) })
        context?.let {
            ContextCompat.getDrawable(it, R.drawable.ic_widget_music_note)?.mutate()?.let { d ->
                val s = (min(w, h) * 0.44f).toInt()
                val l = (w - s) / 2
                val t = (h - s) / 2
                d.setBounds(l, t, l + s, t + s)
                d.setTint(AndroidColor.argb(195, 255, 255, 255))
                d.draw(canvas)
            }
        }
    }

    private fun drawCenterCrop(canvas: Canvas, src: Bitmap, dstW: Float, dstH: Float, verticalBias: Float, paint: Paint) {
        val scale = max(dstW / src.width, dstH / src.height)
        val dx = (dstW - src.width * scale) / 2f
        val dy = (dstH - src.height * scale) * verticalBias
        canvas.drawBitmap(src, Matrix().apply { setScale(scale, scale); postTranslate(dx, dy) }, paint)
    }

    internal fun drawCenterCropIntoRect(canvas: Canvas, src: Bitmap, dst: RectF) {
        val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = max(dst.width() / src.width, dst.height() / src.height)
        val dx = dst.left + (dst.width() - src.width * scale) / 2f
        val dy = dst.top + (dst.height() - src.height * scale) / 2f
        shader.setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(dx, dy) })
        canvas.drawRect(dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
    }
}
