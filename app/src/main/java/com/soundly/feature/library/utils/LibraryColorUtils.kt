package com.soundly.feature.library.utils

import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val albumColorCache = LruCache<String, List<Color>>(64)
private val dominantColorCache = LruCache<String, Color>(64)
private val TransparentTriple = listOf(Color.Transparent, Color.Transparent, Color.Transparent)

@Composable
fun rememberAlbumColors(uri: Uri?, isDark: Boolean): List<Color> {
    val context = LocalContext.current
    val cacheKey = uri?.toString()
    val cachedColors = remember(cacheKey) { cacheKey?.let { albumColorCache.get(it) } }
    var colors by remember(cacheKey) {
        mutableStateOf(cachedColors ?: TransparentTriple)
    }

    LaunchedEffect(cacheKey) {
        if (uri == null || cacheKey == null) {
            colors = TransparentTriple
            return@LaunchedEffect
        }
        albumColorCache.get(cacheKey)?.let { cached ->
            colors = cached
            return@LaunchedEffect
        }
        val result = try {
            val drawable = withContext(Dispatchers.IO) {
                val req = ImageRequest.Builder(context)
                    .data(uri)
                    .size(64)
                    .allowHardware(false)
                    .build()
                (context.imageLoader.execute(req) as? SuccessResult)?.drawable
            } ?: return@LaunchedEffect

            withContext(Dispatchers.Default) {
                val bitmap = drawable.toBitmap()
                val palette = Palette.Builder(bitmap)
                    .maximumColorCount(12)
                    .generate()

                val swatch = palette.vibrantSwatch
                    ?: palette.dominantSwatch
                    ?: palette.lightVibrantSwatch
                    ?: palette.darkVibrantSwatch
                    ?: palette.mutedSwatch
                    ?: palette.swatches.maxByOrNull { it.population }
                val dominant = swatch?.rgb ?: 0
                val hsl = FloatArray(3)
                androidx.core.graphics.ColorUtils.colorToHSL(dominant, hsl)

                val base = Color(dominant)

                val lightHsl = hsl.copyOf()
                lightHsl[2] = (lightHsl[2] + 0.35f).coerceAtMost(0.95f)
                lightHsl[1] = (lightHsl[1] * 0.7f)
                val light = Color(androidx.core.graphics.ColorUtils.HSLToColor(lightHsl))

                val satHsl = hsl.copyOf()
                satHsl[1] = (satHsl[1] + 0.50f).coerceAtMost(1.0f)
                satHsl[2] = (satHsl[2] * 0.8f).coerceAtLeast(0.4f)
                val sat = Color(androidx.core.graphics.ColorUtils.HSLToColor(satHsl))

                listOf(base, light, sat).also { albumColorCache.put(cacheKey, it) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        result?.let { colors = it }
    }
    return colors
}

/**
 * Genera el color de fondo ambiental inmersivo a partir del color predominante de la carátula.
 * En modo oscuro produce un tono profundo y rico (estilo Apple Music/Spotify),
 * y en modo claro un tono pastel suave y luminoso, garantizando excelente contraste y confort visual.
 */
fun getImmersiveBackgroundColor(dominant: Color, isDark: Boolean, fallback: Color): Color {
    if (dominant == Color.Transparent) return fallback
    val hsl = FloatArray(3)
    androidx.core.graphics.ColorUtils.colorToHSL(dominant.toArgb(), hsl)

    val isMonochrome = hsl[1] < 0.06f

    return if (isDark) {
        if (isMonochrome) {
            hsl[1] = 0f
            hsl[2] = 0.08f
        } else {
            hsl[1] = (hsl[1] * 0.75f).coerceIn(0.22f, 0.62f)
            hsl[2] = (hsl[2] * 0.32f).coerceIn(0.08f, 0.13f)
        }
        Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    } else {
        if (isMonochrome) {
            hsl[1] = 0f
            hsl[2] = 0.95f
        } else {
            hsl[1] = (hsl[1] * 0.30f).coerceIn(0.08f, 0.26f)
            hsl[2] = 0.94f
        }
        Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    }
}

@Composable
fun rememberDominantColor(uri: Uri?, isDark: Boolean): Color {
    val context = LocalContext.current
    val cacheKey = remember(uri, isDark) { uri?.let { "$it|$isDark" } }
    val cachedColor = remember(cacheKey) { cacheKey?.let { dominantColorCache.get(it) } }
    var dominantColor by remember(cacheKey) { mutableStateOf(cachedColor ?: Color.Transparent) }

    LaunchedEffect(cacheKey) {
        if (uri == null || cacheKey == null) {
            dominantColor = Color.Transparent
            return@LaunchedEffect
        }
        dominantColorCache.get(cacheKey)?.let { cached ->
            dominantColor = cached
            return@LaunchedEffect
        }
        val color = try {
            val drawable = withContext(Dispatchers.IO) {
                val request = ImageRequest.Builder(context)
                    .data(uri)
                    .size(64)
                    .allowHardware(false)
                    .build()
                (context.imageLoader.execute(request) as? SuccessResult)?.drawable
            } ?: return@LaunchedEffect

            withContext(Dispatchers.Default) {
                val bitmap = drawable.toBitmap()
                val palette = Palette.Builder(bitmap).maximumColorCount(12).generate()
                val argb = palette.vibrantSwatch?.rgb
                    ?: palette.lightVibrantSwatch?.rgb
                    ?: palette.darkVibrantSwatch?.rgb
                    ?: palette.dominantSwatch?.rgb
                    ?: palette.mutedSwatch?.rgb
                argb?.let {
                    val hsl = FloatArray(3)
                    androidx.core.graphics.ColorUtils.colorToHSL(it, hsl)

                    if (isDark) {
                        if (hsl[2] > 0.7f) hsl[2] = 0.4f
                    } else {
                        if (hsl[2] < 0.3f) hsl[2] = 0.7f
                    }
                    Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
                        .also { computed -> dominantColorCache.put(cacheKey, computed) }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (color != null) dominantColor = color
    }
    return dominantColor
}

@Composable
fun Color.rememberAdaptedForTheme(isDark: Boolean): Color {
    return remember(this, isDark) {
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(this.toArgb(), hsl)
        val lum = hsl[2]

        when {
            !isDark && lum < 0.3f -> {
                hsl[2] = 0.65f
                Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
            }
            isDark && lum > 0.7f -> {
                hsl[2] = 0.35f
                Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
            }
            else -> this
        }
    }
}

fun getDetailNameColor(dominant: Color, isDark: Boolean): Color {
    return if (isDark) {
        Color.White
    } else {
        Color(0xFF141414)
    }
}

@Composable
fun rememberAdaptedAccentColor(color: Color, isDark: Boolean): Color {
    return remember(color, isDark) {
        if (color == Color.Transparent) return@remember if (isDark) Color(0xFFE2E2E2) else Color(0xFF222222)
        val hsl = FloatArray(3)
        androidx.core.graphics.ColorUtils.colorToHSL(color.toArgb(), hsl)
        if (isDark) {
            hsl[1] = (hsl[1] * 1.15f).coerceIn(0.40f, 0.90f)
            hsl[2] = hsl[2].coerceIn(0.60f, 0.80f)
        } else {
            hsl[1] = (hsl[1] * 1.15f).coerceIn(0.50f, 0.95f)
            hsl[2] = hsl[2].coerceIn(0.28f, 0.44f)
        }
        Color(androidx.core.graphics.ColorUtils.HSLToColor(hsl))
    }
}
