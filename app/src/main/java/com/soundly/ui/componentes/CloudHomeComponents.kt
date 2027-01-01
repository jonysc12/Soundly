package com.soundly.ui.componentes

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Size as CoilSize
import coil.transform.Transformation
import com.soundly.R
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.feature.home.ShimmerItemOverlay
import com.soundly.ui.navigation.recordContainerCacheKey
import com.soundly.ui.navigation.rememberStableCoverRequest
import com.soundly.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

internal val CloudPaletteColorCache = LruCache<String, Color>(128)
private val inFlightPaletteKeys = ConcurrentHashMap.newKeySet<String>()
internal val CARD_SHAPE_32 = RoundedCornerShape(32.dp)
internal val COVER_SHAPE_24 = RoundedCornerShape(24.dp)
internal val TILTED_COVER_SHAPE_22 = RoundedCornerShape(22.dp)
internal val TILTED_COVER_SHAPE_20 = RoundedCornerShape(20.dp)
internal val TILTED_TILE_SHAPE_18 = RoundedCornerShape(18.dp)
internal val MINI_COVER_SHAPE_16 = RoundedCornerShape(16.dp)
internal val RANK_BADGE_SHAPE_8 = RoundedCornerShape(8.dp)
internal val ARTIST_SHAPE_28 = RoundedCornerShape(28.dp)

private val PREVIEW_ACCENT_COLORS = listOf(
    Color(0xFFE05A47), // Coral editorial
    Color(0xFF4C6EF5), // Azul cobalto
    Color(0xFF12B886), // Esmeralda
    Color(0xFF9C36B5), // Ciruela vibrante
    Color(0xFFF08C00), // Ámbar cálido
    Color(0xFF0CA678)  // Turquesa profundo
)

internal val MOOD_ACCENT_COLORS = listOf(
    Color(0xFFE91E63), // Pink
    Color(0xFF9C27B0), // Purple
    Color(0xFF673AB7), // Deep Purple
    Color(0xFF3F51B5), // Indigo
    Color(0xFF2196F3), // Blue
    Color(0xFF00BCD4), // Cyan
    Color(0xFF009688), // Teal
    Color(0xFF4CAF50), // Green
    Color(0xFFFFC107), // Amber
    Color(0xFFFF9800), // Orange
    Color(0xFFFF5722)  // Deep Orange
)

private val TILTED_COVER_FADE_BRUSH = Brush.verticalGradient(
    0f to Color.Transparent,
    0.46f to Color.Transparent,
    1f to Color.Black.copy(alpha = 0.72f)
)

/**
 * Pre-difumina el backdrop de 72x72px UNA sola vez en el hilo IO de Coil (3 pasadas de box blur
 * separable ≈ Gaussiano de ~28dp al escalar por textura bilinear en GPU) y extrae el color vibrante
 * para [CloudPaletteColorCache] antes de difuminar.
 * Conserva exactamente el mismo aspecto difuminado eliminando el RenderEffect `Modifier.blur(28.dp)`
 * en tiempo real durante el scroll (y habilita el blur también en Android 10–11).
 */
private class BackdropBlurAndPaletteTransformation(
    private val cacheUrl: String?,
    private val radius: Int = 6,
) : Transformation {
    override val cacheKey: String = "soundly_backdrop_blur_v1_r$radius"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        val srcBmp = if (input.config == Bitmap.Config.HARDWARE) {
            input.copy(Bitmap.Config.ARGB_8888, false) ?: return input
        } else {
            input
        }
        try {
            if (!cacheUrl.isNullOrEmpty() && CloudPaletteColorCache.get(cacheUrl) == null) {
                val scaled = Bitmap.createScaledBitmap(srcBmp, 24, 24, false)
                try {
                    val palette = Palette.from(scaled).maximumColorCount(12).generate()
                    val vibrantInt = palette.vibrantSwatch?.rgb
                        ?: palette.lightVibrantSwatch?.rgb
                        ?: palette.darkVibrantSwatch?.rgb
                        ?: palette.getDominantColor(0)
                    if (vibrantInt != 0) {
                        CloudPaletteColorCache.put(cacheUrl, Color(vibrantInt))
                    }
                } finally {
                    if (scaled !== srcBmp && !scaled.isRecycled) scaled.recycle()
                }
            }
            val w = srcBmp.width
            val h = srcBmp.height
            if (w <= 2 || h <= 2 || radius <= 0) {
                return if (srcBmp === input) input.copy(Bitmap.Config.ARGB_8888, false) ?: input else srcBmp
            }
            val effR = radius.coerceAtMost(minOf(w, h) / 2).coerceAtLeast(1)
            val pixels = IntArray(w * h)
            val temp = IntArray(w * h)
            srcBmp.getPixels(pixels, 0, w, 0, 0, w, h)
            repeat(3) {
                boxBlurPassH(pixels, temp, w, h, effR)
                boxBlurPassV(temp, pixels, w, h, effR)
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            return out
        } finally {
            if (srcBmp !== input && !srcBmp.isRecycled) srcBmp.recycle()
        }
    }
}

private fun boxBlurPassH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (y in 0 until h) {
        val row = y * w
        var aSum = 0; var rSum = 0; var gSum = 0; var bSum = 0
        for (i in -r..r) {
            val px = src[row + i.coerceIn(0, w - 1)]
            aSum += (px ushr 24) and 0xFF
            rSum += (px ushr 16) and 0xFF
            gSum += (px ushr 8) and 0xFF
            bSum += px and 0xFF
        }
        for (x in 0 until w) {
            dst[row + x] = ((aSum / div) shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val rem = src[row + (x - r).coerceIn(0, w - 1)]
            val add = src[row + (x + r + 1).coerceIn(0, w - 1)]
            aSum += ((add ushr 24) and 0xFF) - ((rem ushr 24) and 0xFF)
            rSum += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
            gSum += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
            bSum += (add and 0xFF) - (rem and 0xFF)
        }
    }
}

private fun boxBlurPassV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
    val div = 2 * r + 1
    for (x in 0 until w) {
        var aSum = 0; var rSum = 0; var gSum = 0; var bSum = 0
        for (i in -r..r) {
            val px = src[i.coerceIn(0, h - 1) * w + x]
            aSum += (px ushr 24) and 0xFF
            rSum += (px ushr 16) and 0xFF
            gSum += (px ushr 8) and 0xFF
            bSum += px and 0xFF
        }
        for (y in 0 until h) {
            dst[y * w + x] = ((aSum / div) shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val rem = src[(y - r).coerceIn(0, h - 1) * w + x]
            val add = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
            aSum += ((add ushr 24) and 0xFF) - ((rem ushr 24) and 0xFF)
            rSum += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
            gSum += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
            bSum += (add and 0xFF) - (rem and 0xFF)
        }
    }
}

internal fun createHalfFadeBorderBrush(
    startColor: Color,
    midColor: Color = startColor.copy(alpha = startColor.alpha * 0.28f),
    midStop: Float = 0.30f,
    fadeStop: Float = 0.54f,
    startOffset: Offset = Offset.Zero,
    endOffset: Offset = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
): Brush = Brush.linearGradient(
    colorStops = arrayOf(
        0.00f to startColor,
        midStop to midColor,
        fadeStop to Color.Transparent,
        1.00f to Color.Transparent
    ),
    start = startOffset,
    end = endOffset
)

@Composable
internal fun rememberBackdropRequest(url: String?): ImageRequest {
    val context = LocalContext.current
    return remember(url, context) {
        ImageRequest.Builder(context)
            .data(url?.ifEmpty { R.drawable.carga } ?: R.drawable.carga)
            .crossfade(false)
            .allowHardware(false)
            .size(72)
            .transformations(BackdropBlurAndPaletteTransformation(url))
            .build()
    }
}

internal suspend fun extractVibrantColorCached(url: String?, bitmap: Bitmap): Color? {
    if (!url.isNullOrEmpty()) {
        CloudPaletteColorCache.get(url)?.let { return it }
    }
    return withContext(Dispatchers.Default) {
        val softwareBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        } ?: return@withContext null
        val scaled = Bitmap.createScaledBitmap(softwareBitmap, 24, 24, false)
        val vibrantInt = try {
            val palette = Palette.from(scaled).maximumColorCount(12).generate()
            palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.getDominantColor(0)
        } finally {
            if (scaled !== softwareBitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
            if (softwareBitmap !== bitmap && !softwareBitmap.isRecycled) {
                softwareBitmap.recycle()
            }
        }
        if (vibrantInt != 0) {
            Color(vibrantInt).also { color ->
                if (!url.isNullOrEmpty()) {
                    CloudPaletteColorCache.put(url, color)
                }
            }
        } else {
            null
        }
    }
}

/**
 * Extrae el color vibrante sin copiar bitmaps `HARDWARE` de alta resolución desde GPU a CPU.
 * Tras un `onSuccess` de Coil, lee una miniatura software de 32×32 desde caché en disco (sin red)
 * y la memoriza en [CloudPaletteColorCache].
 */
internal suspend fun extractVibrantColorFromModelCached(
    context: android.content.Context,
    model: Any?,
    urlKey: String?,
): Color? {
    if (!urlKey.isNullOrEmpty()) {
        CloudPaletteColorCache.get(urlKey)?.let { return it }
    }
    if (model == null) return null
    val key = urlKey ?: model.toString()
    if (!inFlightPaletteKeys.add(key)) return null
    return try {
        val isRemote = when (model) {
            is String -> model.startsWith("http://") || model.startsWith("https://")
            is android.net.Uri -> model.scheme == "http" || model.scheme == "https"
            else -> false
        }
        val request = ImageRequest.Builder(context)
            .data(model)
            .size(32)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .apply {
                if (isRemote) {
                    diskCachePolicy(CachePolicy.READ_ONLY)
                    networkCachePolicy(CachePolicy.DISABLED)
                }
            }
            .build()
        val result = withContext(Dispatchers.IO) {
            context.imageLoader.execute(request)
        }
        val bmp = (result.drawable as? BitmapDrawable)?.bitmap ?: return null
        extractVibrantColorCached(urlKey, bmp)
    } catch (c: kotlinx.coroutines.CancellationException) {
        throw c
    } catch (_: Exception) {
        null
    } finally {
        inFlightPaletteKeys.remove(key)
    }
}

internal fun previewAccentColorForTitle(title: String): Color {
    val hash = title.hashCode()
    val index = if (hash == Int.MIN_VALUE) 0 else abs(hash)
    return PREVIEW_ACCENT_COLORS[index % PREVIEW_ACCENT_COLORS.size]
}

@Immutable
internal data class SoundlyShowcasePalette(
    val isDark: Boolean,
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
    val vinylGrooveColor: Color
)

/**
 * Las dos puntas de una paleta que cambia con el foco. Los colores que dependen del foco varían en línea recta
 * entre [rest] (foco 0) y [focused] (foco 1), así que las capas de dibujo interpolan entre ambas y mover el foco
 * no recompone la tarjeta. Los colores de texto, insignia y botón son iguales en las dos.
 */
@Immutable
internal data class SoundlyShowcaseFocusPalette(
    val rest: SoundlyShowcasePalette,
    val focused: SoundlyShowcasePalette,
)

@Composable
internal fun rememberSoundlyShowcasePalette(
    accentColor: Color?,
    focusFraction: Float = 1f,
    animateAccent: Boolean = true,
): SoundlyShowcasePalette {
    val scheme = MaterialTheme.colorScheme
    val isDark = LocalIsDarkTheme.current || scheme.surface.luminance() < 0.5f
    val animatedAccent = rememberShowcaseAccent(accentColor, scheme.primary, animateAccent)
    return remember(scheme, isDark, animatedAccent, focusFraction) {
        buildSoundlyShowcasePalette(scheme, isDark, animatedAccent, focusFraction)
    }
}

/** Como [rememberSoundlyShowcasePalette], para tarjetas cuyo foco se anima o sigue al dedo. */
@Composable
internal fun rememberSoundlyShowcaseFocusPalette(accentColor: Color?): SoundlyShowcaseFocusPalette {
    val scheme = MaterialTheme.colorScheme
    val isDark = LocalIsDarkTheme.current || scheme.surface.luminance() < 0.5f
    val animatedAccent = rememberShowcaseAccent(accentColor, scheme.primary, animateAccent = true)
    return remember(scheme, isDark, animatedAccent) {
        SoundlyShowcaseFocusPalette(
            rest = buildSoundlyShowcasePalette(scheme, isDark, animatedAccent, 0f),
            focused = buildSoundlyShowcasePalette(scheme, isDark, animatedAccent, 1f),
        )
    }
}

@Composable
private fun rememberShowcaseAccent(accentColor: Color?, fallback: Color, animateAccent: Boolean): Color {
    val targetAccent = accentColor?.takeIf {
        it != Color.Transparent && it != Color.Black
    } ?: fallback
    if (!animateAccent) return targetAccent
    return animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 320),
        label = "showcaseAccent"
    ).value
}

internal fun buildSoundlyShowcasePalette(
    scheme: ColorScheme,
    isDark: Boolean,
    accent: Color,
    focusFraction: Float,
): SoundlyShowcasePalette {
    val cardBackground = if (isDark) {
        lerp(scheme.surface, accent, lerpFloat(0.04f, 0.09f, focusFraction))
    } else {
        lerp(scheme.surfaceContainerLowest, accent, lerpFloat(0.025f, 0.055f, focusFraction))
    }
    val borderStart = if (isDark) {
        lerp(
            Color.White.copy(alpha = 0.09f),
            lerp(Color.White.copy(alpha = 0.16f), accent.copy(alpha = 0.24f), 0.35f),
            focusFraction
        )
    } else {
        lerp(
            scheme.onSurface.copy(alpha = 0.06f),
            lerp(scheme.onSurface.copy(alpha = 0.12f), accent.copy(alpha = 0.20f), 0.30f),
            focusFraction
        )
    }
    val badgeBackground = if (isDark) {
        lerp(Color.White.copy(alpha = 0.10f), accent.copy(alpha = 0.24f), 0.65f)
    } else {
        lerp(scheme.onSurface.copy(alpha = 0.06f), accent.copy(alpha = 0.14f), 0.70f)
    }
    val badgeContent = if (isDark) {
        Color.White.copy(alpha = 0.92f)
    } else {
        scheme.onSurface.copy(alpha = 0.88f)
    }

    return SoundlyShowcasePalette(
        isDark = isDark,
        cardBackground = cardBackground,
        cardBorderStart = borderStart,
        cardBorderMid = borderStart.copy(alpha = borderStart.alpha * 0.32f),
        titleColor = scheme.onSurface,
        subtitleColor = scheme.onSurfaceVariant,
        badgeBackground = badgeBackground,
        badgeContent = badgeContent,
        accentGlow = accent.copy(
            alpha = if (isDark) lerpFloat(0.18f, 0.34f, focusFraction) else lerpFloat(0.10f, 0.22f, focusFraction)
        ),
        coverPlaceholderBg = if (isDark) {
            lerp(Color(0xFF262629), accent, 0.20f)
        } else {
            lerp(Color(0xFFECECEF), accent, 0.16f)
        },
        coverRimStart = Color.White.copy(alpha = if (isDark) 0.22f else 0.55f),
        playButtonBackground = if (isDark) Color.White else scheme.onSurface,
        playButtonContent = if (isDark) Color(0xFF0A0A0A) else scheme.surfaceContainerLowest,
        playHaloColor = accent.copy(alpha = if (isDark) 0.20f else 0.13f),
        vinylDiscColor = if (isDark) Color(0xFF0B0B0D) else Color(0xFF17171A),
        vinylGrooveColor = Color.White.copy(alpha = 0.14f)
    )
}

/** Escalones del borde entre foco 0 y 1: su degradado se rehace como mucho estas veces por animación. */
private const val SHOWCASE_BORDER_STEPS = 16

/**
 * Fondo y borde de una tarjeta que cambia con el foco, resueltos al dibujar: leer [focus] aquí solo redibuja.
 * Va después del `clip`; el borde se pinta encima del contenido, igual que `Modifier.border`.
 * [mirrored] lleva el brillo del borde a la esquina superior derecha.
 */
internal fun Modifier.showcaseFocusSurface(
    palette: SoundlyShowcaseFocusPalette,
    cornerRadius: Dp,
    midStop: Float,
    fadeStop: Float,
    mirrored: Boolean = false,
    focus: () -> Float,
): Modifier = drawWithCache {
    val strokePx = 1.dp.toPx()
    val inset = strokePx / 2f
    val stroke = Stroke(width = strokePx)
    val borderSize = Size(
        (size.width - strokePx).coerceAtLeast(0f),
        (size.height - strokePx).coerceAtLeast(0f),
    )
    val borderCorner = CornerRadius((cornerRadius.toPx() - inset).coerceAtLeast(0f))
    val brushStart = if (mirrored) Offset(size.width, 0f) else Offset.Zero
    val brushEnd = if (mirrored) Offset(0f, size.height) else Offset(size.width, size.height)
    var brushStep = -1
    var borderBrush: Brush? = null

    onDrawWithContent {
        val f = focus().coerceIn(0f, 1f)
        drawRect(lerp(palette.rest.cardBackground, palette.focused.cardBackground, f))
        drawContent()
        val step = (f * SHOWCASE_BORDER_STEPS).roundToInt()
        val brush = borderBrush?.takeIf { step == brushStep } ?: run {
            val t = step / SHOWCASE_BORDER_STEPS.toFloat()
            createHalfFadeBorderBrush(
                startColor = lerp(palette.rest.cardBorderStart, palette.focused.cardBorderStart, t),
                midColor = lerp(palette.rest.cardBorderMid, palette.focused.cardBorderMid, t),
                midStop = midStop,
                fadeStop = fadeStop,
                startOffset = brushStart,
                endOffset = brushEnd,
            ).also {
                borderBrush = it
                brushStep = step
            }
        }
        drawRoundRect(
            brush = brush,
            topLeft = Offset(inset, inset),
            size = borderSize,
            cornerRadius = borderCorner,
            style = stroke,
        )
    }
}

@Composable
internal fun MediaTypeBadge(
    label: String,
    icon: ImageVector,
    palette: SoundlyShowcasePalette,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(palette.badgeBackground)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.badgeContent,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.7.sp,
                fontSize = 10.sp
            ),
            color = palette.badgeContent,
            maxLines = 1
        )
    }
}

@Composable
internal fun ShowcasePlayCircleButton(
    palette: SoundlyShowcasePalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    enabled: Boolean = true,
    haloProgress: () -> Float = { 1f }
) {
    val haloColor = palette.playHaloColor
    Box(
        modifier = modifier
            .size(size + 8.dp)
            .drawBehind { drawCircle(haloColor, alpha = haloProgress().coerceIn(0f, 1f)) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(palette.playButtonBackground)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "Reproducir",
                tint = palette.playButtonContent,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

private val SharedTiltedMiniCoverShape = RoundedCornerShape(14.dp)

@Composable
internal fun SoundlyTiltedCoverDuo(
    backModel: Any?,
    frontModel: Any?,
    transitionKey: String?,
    palette: SoundlyShowcasePalette,
    onFrontBitmap: (Bitmap) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val backRequest = rememberStableCoverRequest(model = backModel ?: R.drawable.carga, targetSizePx = 180)
    val frontRequest = rememberStableCoverRequest(
        model = frontModel ?: R.drawable.carga,
        containerKey = transitionKey,
        targetSizePx = 220,
    )
    val rimColor = palette.coverRimStart

    Box(modifier = modifier, contentAlignment = Alignment.BottomEnd) {
        SoundlyTiltedMiniArtworkTile(
            request = backRequest,
            fallbackTint = palette.coverPlaceholderBg,
            rimColor = rimColor.copy(alpha = rimColor.alpha * 0.65f),
            size = 52.dp,
            rotation = -12f,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 2.dp, y = 16.dp),
        )
        SoundlyTiltedMiniArtworkTile(
            request = frontRequest,
            fallbackTint = palette.coverPlaceholderBg,
            rimColor = rimColor,
            size = 58.dp,
            rotation = 8f,
            onSuccess = onFrontBitmap,
            onCacheKey = { memKey ->
                recordContainerCacheKey(transitionKey, memKey)
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-6).dp, y = (-6).dp),
        )
    }
}

@Composable
private fun SoundlyTiltedMiniArtworkTile(
    request: ImageRequest,
    fallbackTint: Color,
    rimColor: Color,
    size: Dp,
    rotation: Float,
    onSuccess: (Bitmap) -> Unit = {},
    onCacheKey: (MemoryCache.Key?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val fallbackPainter = rememberCargaPainter()
    val hasCache = request.placeholderMemoryCacheKey != null
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                rotationZ = rotation
                shape = SharedTiltedMiniCoverShape
                clip = true
                shadowElevation = 10.dp.toPx()
            }
            .background(fallbackTint)
            .border(BorderStroke(1.dp, rimColor), SharedTiltedMiniCoverShape),
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            placeholder = if (hasCache) null else fallbackPainter,
            error = fallbackPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onSuccess = { state ->
                onCacheKey(state.result.memoryCacheKey)
                val bitmap = (state.result.drawable as? BitmapDrawable)?.bitmap
                if (bitmap != null) onSuccess(bitmap)
            },
        )
    }
}

@Composable
internal fun PreviewArtworkSleeve(
    title: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val secondary = lerp(accentColor, Color(0xFF141418), 0.42f)
    Box(
        modifier = modifier.background(
            Brush.linearGradient(
                colors = listOf(accentColor, secondary),
                start = Offset(0f, 0f),
                end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.24f), Color.Transparent),
                        center = Offset(24f, 24f),
                        radius = 220f
                    )
                )
        )
        Icon(
            imageVector = Icons.Rounded.Album,
            contentDescription = title.ifEmpty { null },
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(34.dp)
        )
    }
}

@Composable
internal fun CoverArtworkImage(
    coverRequest: Any,
    coverModel: Any?,
    contentDescription: String?,
    previewTitle: String,
    accentColor: Color,
    shape: Shape,
    isImageLoading: Boolean,
    hasCache: Boolean,
    modifier: Modifier = Modifier,
    onLoading: () -> Unit = {},
    onError: () -> Unit = {},
    onSuccess: (AsyncImagePainter.State.Success) -> Unit = {}
) {
    val isInspection = LocalInspectionMode.current
    val fallbackPainter = rememberCargaPainter()
    Box(modifier = modifier.clip(shape)) {
        if (isInspection && coverModel == null) {
            PreviewArtworkSleeve(
                title = previewTitle,
                accentColor = accentColor,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AsyncImage(
                model = coverRequest,
                contentDescription = contentDescription,
                placeholder = if (hasCache) null else fallbackPainter,
                error = fallbackPainter,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                onLoading = { onLoading() },
                onError = { onError() },
                onSuccess = onSuccess
            )
            ShimmerItemOverlay(
                visible = isImageLoading,
                shape = shape,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
internal fun BoxScope.FullBlurBackdrop(
    model: Any?,
    alignment: Alignment,
    zoomOrigin: TransformOrigin,
    zoom: Float,
    tint: Brush,
    onBitmap: (Bitmap) -> Unit
) {
    // El difuminado (~28dp Gaussiano) ya viene pre-aplicado y cacheado en Coil sobre el bitmap
    // 72x72px vía BackdropBlurAndPaletteTransformation, eliminando el stall GPU de Modifier.blur().
    AsyncImage(
        model = model,
        contentDescription = null,
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer {
                val combinedZoom = zoom * 1.45f
                scaleX = combinedZoom
                scaleY = combinedZoom
                transformOrigin = zoomOrigin
            },
        contentScale = ContentScale.Crop,
        alignment = alignment,
        onSuccess = { result ->
            val bitmap = (result.result.drawable as? BitmapDrawable)?.bitmap
            if (bitmap != null) onBitmap(bitmap)
        }
    )
    Box(modifier = Modifier.matchParentSize().background(tint))
}

@Composable
internal fun BoxScope.TiltedCoverFade(imageModel: Any? = null) {
    Box(
        modifier = Modifier
            .matchParentSize()
            .background(TILTED_COVER_FADE_BRUSH)
    )
}

internal fun CloudHomeItem.isDirectPlayItem(): Boolean =
    type == ResultType.SONG ||
        type == ResultType.VIDEO ||
        (!id.startsWith("MPREb_") &&
            !id.startsWith("OLAK5uy_") &&
            !id.startsWith("UC") &&
            !id.startsWith("PL") &&
            !id.startsWith("RDAMPL") &&
            !id.startsWith("VL") &&
            id.length == 11)

internal fun CloudHomeItem.opensDetailScreen(): Boolean =
    id.isNotBlank() && !isDirectPlayItem()

@Composable
internal fun SoundlyPreviewTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = Color.White,
            onPrimary = Color(0xFF0A0A0A),
            primaryContainer = Color(0xFF1E1E1E),
            onPrimaryContainer = Color.White,
            secondary = Color(0xFFAAAAAA),
            onSecondary = Color.Black,
            background = Color(0xFF0A0A0A),
            onBackground = Color.White,
            surface = Color(0xFF141414),
            onSurface = Color.White,
            surfaceVariant = Color(0xFF1E1E1E),
            onSurfaceVariant = Color(0xFFAAAAAA),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF141414),
            surfaceContainer = Color(0xFF1E1E1E),
            outline = Color(0xFF2A2A2A),
            outlineVariant = Color(0xFF2A2A2A)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF0A0A0A),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFD0D0D0),
            onPrimaryContainer = Color(0xFF0A0A0A),
            secondary = Color(0xFF555555),
            onSecondary = Color.White,
            background = Color(0xFFFFFFFF),
            onBackground = Color(0xFF0A0A0A),
            surface = Color(0xFFFAFAFA),
            onSurface = Color(0xFF0A0A0A),
            surfaceVariant = Color(0xFFD0D0D0),
            onSurfaceVariant = Color(0xFF555555),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFFAFAFA),
            surfaceContainer = Color(0xFFFAFAFA),
            outline = Color(0xFF555555).copy(alpha = 0.5f),
            outlineVariant = Color(0xFFD0D0D0).copy(alpha = 0.5f)
        )
    }
    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}
