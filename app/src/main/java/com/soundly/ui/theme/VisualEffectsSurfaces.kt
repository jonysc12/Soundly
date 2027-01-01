package com.soundly.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.MochiGlassSurface
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.effect.shadow.drawMochiShadow
import ui.feice.mochi.navigation.MochiScrollEdgeDefaults
import ui.feice.mochi.navigation.mochiScrollEdgeFade
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiShadowLevel
import ui.feice.mochi.theme.MochiTheme

/**
 * Dibuja la sombra suave de doble capa de Mochi únicamente cuando las sombras globales están activas.
 */
fun Modifier.soundlySoftShadow(
    cornerRadius: Dp,
    level: MochiShadowLevel? = null,
    shadowColor: Color? = null,
    visibility: () -> Float = { 1f },
): Modifier = composed {
    val effects = LocalVisualEffects.current
    if (effects?.shadowsEnabled == false) return@composed this

    val targetLevel = level ?: MochiTheme.shadows.raised
    val color = shadowColor ?: MochiTheme.colorScheme.shadow
    val dark = MochiTheme.colorScheme.isDark
    val density = LocalDensity.current

    this.drawBehind {
        val vis = visibility().coerceIn(0f, 1f)
        if (vis <= 0.001f || size.width <= 0f || size.height <= 0f) return@drawBehind
        val resolved = targetLevel.resolve(density, dark, vis)
        val radiusPx = cornerRadius.toPx().coerceAtMost(size.minDimension / 2f)
        drawMochiShadow(
            rect = Rect(Offset.Zero, size),
            cornerRadius = radiusPx,
            shadow = resolved,
            color = color,
        )
    }
}

/**
 * Contenedor flotante unificado respaldado al 100 % por **Mochi Glass** (`Frosted` o `Regular`):
 * - Cuando el desenfoque y [backdrop] están disponibles: renderiza [MochiGlassSurface] (vidrio líquido AGSL si está activo y [forceFrosted] es false, o vidrio esmerilado Mochi / RenderEffect en API 31+) sin recorte externo conflictivo.
 * - Cuando `Solo sombras` está activo, en API < 31 o sin backdrop: pinta superficie sólida limpia con sombra suave Mochi o borde fino.
 */
@Composable
fun SoundlyMochiSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MochiCapsule,
    cornerRadius: Dp? = null,
    surfaceColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    isDark: Boolean = MochiTheme.colorScheme.isDark,
    backdrop: MochiBackdrop? = LocalMochiBackdrop.current,
    forceFrosted: Boolean = false,
    tint: Color? = null,
    adaptive: Boolean = false,
    solidAlpha: Float = 0.96f,
    borderAlpha: Float = if (isDark) 0.14f else 0.08f,
    shadowLevel: MochiShadowLevel? = null,
    shadowVisibility: () -> Float = { 1f },
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val effects = LocalVisualEffects.current
    val resolvedTint = tint ?: if (effects?.isLiquidGlassActive == true && !forceFrosted) {
        null
    } else {
        surfaceColor.copy(alpha = if (isDark) 0.40f else 0.44f)
    }
    val fallbackColor = remember(surfaceColor, solidAlpha) {
        surfaceColor.copy(alpha = solidAlpha)
    }
    val glassMaterial: MochiGlass? = when {
        effects != null -> effects.resolveSurfaceGlass(
            forceFrosted = forceFrosted,
            tint = resolvedTint,
            adaptive = adaptive,
            fallback = fallbackColor,
        )
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> MochiGlass(
            style = MochiGlassStyle.Frosted,
            tint = resolvedTint,
            adaptive = adaptive,
            fallback = fallbackColor,
        )
        else -> null
    }
    val useShadows = effects?.shadowsEnabled ?: true
    val shadowModifier = if (useShadows) {
        Modifier.soundlySoftShadow(
            cornerRadius = cornerRadius ?: 28.dp,
            level = shadowLevel,
            visibility = shadowVisibility,
        )
    } else {
        Modifier
    }

    if (glassMaterial != null && backdrop != null) {
        MochiGlassSurface(
            modifier = modifier.then(shadowModifier),
            material = glassMaterial,
            backdrop = backdrop,
            cornerRadius = cornerRadius,
            contentAlignment = contentAlignment,
            content = content,
        )
    } else {
        val borderColor = remember(isDark, borderAlpha) {
            (if (isDark) Color.White else Color.Black).copy(alpha = borderAlpha)
        }
        Box(
            modifier = modifier
                .then(shadowModifier)
                .clip(shape)
                .background(fallbackColor, shape)
                .then(
                    if (borderAlpha > 0f) Modifier.border(width = 0.75.dp, color = borderColor, shape = shape)
                    else Modifier,
                ),
            contentAlignment = contentAlignment,
            content = content,
        )
    }
}

/**
 * Avisa al motor de vidrio de Mochi de que [state] se está desplazando.
 *
 * Mientras dura el scroll, Mochi captura el fondo a 0,25x en lugar de 0,5x y recupera la calidad completa al
 * detenerse. Ese aviso es interno y solo se emite desde [MochiScrollEdgeDefaults.progress], así que se invoca por
 * ese efecto y se descarta el progreso que devuelve.
 */
@Composable
fun SoundlyGlassScrollEffect(state: LazyListState) {
    if (LocalVisualEffects.current?.isBlurActive == false) return
    MochiScrollEdgeDefaults.progress(state)
}

/** Variante para cuadrículas de [SoundlyGlassScrollEffect]. */
@Composable
fun SoundlyGlassScrollEffect(state: LazyGridState) {
    if (LocalVisualEffects.current?.isBlurActive == false) return
    MochiScrollEdgeDefaults.progress(state)
}

/**
 * Crea y recuerda un [MochiBackdrop] sólo cuando el motor de desenfoque está activo.
 */
@Composable
fun rememberSoundlyBackdrop(
    background: Color = MaterialTheme.colorScheme.background,
    enabled: Boolean = true,
): MochiBackdrop? {
    val visualEffects = LocalVisualEffects.current
    val isBlurActive = enabled && (visualEffects?.isBlurActive ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S))
    return if (isBlurActive) rememberMochiBackdrop(background = background) else null
}

/**
 * Fundido de borde superior gobernado por `MochiTheme.materials.scrollEdge` (`Frosted`, `GradientBlur`, `TranslucentFade`, `SolidFade`),
 * pensado para combinarse con `Modifier.mochiScrollEdgeBlur(...)` sobre el contenedor desplazable sin usar Haze.
 */
fun Modifier.soundlyTopEdgeScrim(
    pageBackground: Color,
    extent: Dp = 24.dp,
    alpha: () -> Float = { 1f },
): Modifier = this.mochiScrollEdgeFade(
    color = pageBackground,
    bottom = false,
    extent = extent,
    alpha = alpha,
)
