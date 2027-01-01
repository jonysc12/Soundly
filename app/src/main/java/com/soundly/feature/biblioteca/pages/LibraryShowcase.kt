package com.soundly.feature.biblioteca.pages

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.ui.componentes.CloudPaletteColorCache
import com.soundly.ui.componentes.SoundlyShowcasePalette
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.componentes.extractVibrantColorFromModelCached
import com.soundly.ui.componentes.rememberSoundlyShowcasePalette
import kotlinx.coroutines.delay
import ui.feice.mochi.theme.MochiTheme

/*
 * Lo que la Biblioteca toma de las tarjetas de Inicio: el fondo, el resplandor y el borde salen del color de la
 * carátula, y detrás de ella asoma algo que dice qué es, como en los elementos de la nube: láminas torcidas si es una
 * lista y el vinilo si es un álbum.
 */

/** Los dos grises de los filtros de Inicio, para todo lo que no es una carátula: [selected] es el más claro. */
@Composable
@ReadOnlyComposable
internal fun libraryFill(selected: Boolean = false): Color =
    MochiTheme.colorScheme.onSurface.copy(alpha = if (selected) 0.20f else 0.08f)

// ────────────────────────────────────────────────────────────────────────────
// Color
// ────────────────────────────────────────────────────────────────────────────

/** Color dominante de una carátula. Se calcula una sola vez, cuando la imagen ya está en pantalla. */
@Stable
internal class CoverAccent(initial: Color?) {
    var color by mutableStateOf(initial)
    var isLoaded by mutableStateOf(false)
        private set

    fun onCoverLoaded() {
        isLoaded = true
    }
}

/** [own] es el color de lo que no tiene carátula. */
@Composable
internal fun rememberCoverAccent(cover: Any?, own: Color? = null): CoverAccent {
    val context = LocalContext.current
    val key = cover?.toString()
    val accent = remember(key, own) { CoverAccent(if (key == null) own else CloudPaletteColorCache.get(key)) }
    LaunchedEffect(accent, accent.isLoaded) {
        if (!accent.isLoaded || accent.color != null || key == null) return@LaunchedEffect
        accent.color = extractVibrantColorFromModelCached(context, cover, key)
        if (accent.color == null) {
            // Otra tarjeta con la misma carátula la está analizando: su resultado llega por la caché.
            delay(400)
            accent.color = CloudPaletteColorCache.get(key)
        }
    }
    return accent
}

/** Colores de una tarjeta: grises mientras no se sabe el de su carátula y teñidos después. */
@Stable
internal class LibraryTint(
    val neutral: SoundlyShowcasePalette,
    val palette: SoundlyShowcasePalette,
    private val amountState: State<Float>,
) {
    /** Cuánto ha entrado el color, de 0 a 1. Solo se lee al dibujar: teñirse no recompone la tarjeta. */
    val amount: Float get() = amountState.value

    inline fun mix(color: SoundlyShowcasePalette.() -> Color): Color = lerp(neutral.color(), palette.color(), amount)
}

/** [focus] es el mismo de Inicio: de 0, casi neutra, a 1, la más teñida. */
@Composable
internal fun rememberLibraryTint(accent: Color?, focus: Float): LibraryTint {
    val cs = MochiTheme.colorScheme
    val neutral = rememberSoundlyShowcasePalette(lerp(cs.surface, cs.onSurface, 0.5f), focus, animateAccent = false)
    val tinted = if (accent == null) neutral else rememberSoundlyShowcasePalette(accent, focus, animateAccent = false)
    val amount = animateFloatAsState(if (accent == null) 0f else 1f, TintSpec, label = "libraryTint")
    return remember(neutral, tinted) { LibraryTint(neutral, tinted, amount) }
}

private val TintSpec = tween<Float>(durationMillis = 320)

// ────────────────────────────────────────────────────────────────────────────
// Tarjeta
// ────────────────────────────────────────────────────────────────────────────

/** Radio y forma de una tarjeta: el recorte, el borde, la transición y el menú usan el mismo. */
@Immutable
internal class LibraryCardShape(val radius: Dp) {
    val shape: Shape = RoundedCornerShape(radius)
}

/** Dónde nace el resplandor, en partes del ancho y del alto, y hasta dónde llega, en partes del ancho. */
@Immutable
internal class LibraryGlow(val x: Float, val y: Float, val radius: Float)

/** Fondo, resplandor y borde de luz de una tarjeta de Inicio. */
internal fun Modifier.librarySurface(tint: LibraryTint, card: LibraryCardShape, glow: LibraryGlow? = null): Modifier = this
    .clip(card.shape)
    .drawWithCache {
        val neutral = surfaceLayer(tint.neutral, card, glow)
        val tinted = if (tint.palette === tint.neutral) neutral else surfaceLayer(tint.palette, card, glow)
        onDrawWithContent {
            val amount = tint.amount
            if (amount < 1f) with(neutral) { drawBackground(1f) }
            if (amount > 0f) with(tinted) { drawBackground(amount) }
            drawContent()
            if (amount < 1f) with(neutral) { drawRim(1f - amount) }
            if (amount > 0f) with(tinted) { drawRim(amount) }
        }
    }

private class SurfaceLayer(
    private val background: Color,
    private val glow: Brush?,
    private val glowCenter: Offset,
    private val glowRadius: Float,
    private val rim: Brush,
    private val rimStroke: Stroke,
    private val rimCorner: CornerRadius,
) {
    fun DrawScope.drawBackground(alpha: Float) {
        drawRect(background, alpha = alpha)
        if (glow != null) drawCircle(glow, glowRadius, glowCenter, alpha)
    }

    fun DrawScope.drawRim(alpha: Float) {
        val inset = rimStroke.width / 2f
        val rimSize = Size(size.width - rimStroke.width, size.height - rimStroke.width)
        drawRoundRect(rim, Offset(inset, inset), rimSize, rimCorner, alpha, rimStroke)
    }
}

private fun CacheDrawScope.surfaceLayer(palette: SoundlyShowcasePalette, card: LibraryCardShape, glow: LibraryGlow?): SurfaceLayer {
    val center = if (glow != null) Offset(size.width * glow.x, size.height * glow.y) else Offset.Zero
    val radius = if (glow != null) size.width * glow.radius else 0f
    val stroke = 1.dp.toPx()
    return SurfaceLayer(
        background = palette.cardBackground,
        glow = if (radius > 0f) Brush.radialGradient(listOf(palette.accentGlow, Color.Transparent), center, radius) else null,
        glowCenter = center,
        glowRadius = radius,
        rim = createHalfFadeBorderBrush(
            startColor = palette.cardBorderStart,
            midColor = palette.cardBorderMid,
            endOffset = Offset(size.width, size.height),
        ),
        rimStroke = Stroke(stroke),
        rimCorner = CornerRadius((card.radius.toPx() - stroke / 2f).coerceAtLeast(0f)),
    )
}

/** Borde de luz de las carátulas de Inicio. */
@Composable
internal fun rememberCoverRim(): Brush {
    val isDark = MochiTheme.colorScheme.isDark
    return remember(isDark) {
        val start = Color.White.copy(alpha = if (isDark) 0.22f else 0.55f)
        createHalfFadeBorderBrush(startColor = start, midColor = start.copy(alpha = start.alpha * 0.25f), midStop = 0.38f, fadeStop = 0.56f)
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Lo que asoma detrás de las carátulas
// ────────────────────────────────────────────────────────────────────────────

/** Las dos láminas torcidas de detrás de una lista. Al pulsar se abren un poco más. */
internal fun DrawScope.drawCoverPlates(color: Color, radius: Dp, amount: Float) {
    val corner = CornerRadius(radius.toPx())
    val tilt = 5f * (1f + 0.6f * amount)
    rotate(tilt * 2f) { drawRoundRect(color, cornerRadius = corner, alpha = 0.45f) }
    rotate(tilt) { drawRoundRect(color, cornerRadius = corner) }
}

/** El vinilo del mazo de álbumes de Inicio, pegado a la derecha. Al pulsar sale un poco más. */
internal fun DrawScope.drawVinyl(tint: LibraryTint, amount: Float) {
    val radius = size.height * 0.42f
    val center = Offset(size.width - radius + 5.dp.toPx() * amount, size.height / 2f)
    val groove = Stroke(0.9.dp.toPx())
    val palette = tint.palette
    drawCircle(palette.vinylDiscColor, radius, center)
    for (ring in VinylRings) drawCircle(palette.vinylGrooveColor, radius * ring, center, style = groove)
    drawCircle(tint.mix { accentGlow }.copy(alpha = 1f), radius * 0.34f, center)
    drawCircle(tint.mix { cardBackground }, radius * 0.11f, center)
}

private val VinylRings = floatArrayOf(0.94f, 0.82f, 0.68f, 0.54f)
