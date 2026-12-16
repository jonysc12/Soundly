// Pre-rendered celestial star sprites (AETHER LightCross + chromatic glow + comet sparkle)
// adapted to draw cleanly and transparently over ANY light, dark, AGSL, or artwork backdrop.
package com.soundly.ui.componentes.lyrics_constellation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * Pre-rendered celestial sprites stamped at 60/120 Hz without per-frame gradient allocation:
 * - [cross]: AETHER's tall-beam star cross of light, harmonized with [inkColor] & [accentColor].
 * - [glow]: soft radial halo around active words & stars.
 * - [accentGlow]: subtle chromatic nebula aura echoing the track's artwork/theme palette.
 * - [sparkle]: tiny 4-point diamond spark for comet heads & shooting stars.
 * - [isLightInk]: true on dark/vibrant/artwork backdrops (additive light), false on bright light surfaces.
 */
internal class ConstellationSprites(
    val cross: ImageBitmap,
    val glow: ImageBitmap,
    val accentGlow: ImageBitmap,
    val sparkle: ImageBitmap,
    val isLightInk: Boolean,
) {
    val stampBlendMode: BlendMode
        get() = if (isLightInk) BlendMode.Plus else BlendMode.SrcOver
}

internal fun makeConstellationSprites(
    density: Density,
    inkColor: Color,
    accentColor: Color,
): ConstellationSprites {
    val opaqueInk = inkColor.copy(alpha = 1f)
    val opaqueAccent = accentColor.copy(alpha = 1f)
    val isLightInk = opaqueInk.luminance() > 0.45f
    // For light ink on dark/rich backdrops, lift the accent subtly toward ink so it feels like
    // tinted starlight; for dark ink on light surfaces, keep the accent rich so it reads cleanly.
    val starAccent = if (isLightInk) lerp(opaqueAccent, Color.White, 0.38f) else lerp(opaqueAccent, opaqueInk, 0.35f)

    fun paint(px: Int, block: DrawScope.() -> Unit): ImageBitmap {
        val image = ImageBitmap(px, px)
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(image), Size(px.toFloat(), px.toFloat()), block)
        return image
    }

    val cross = paint(176) {
        drawLightCross(
            inkColor = opaqueInk,
            accentColor = starAccent,
            isLightInk = isLightInk,
            intensity = 1f,
            centre = center,
            extent = size.minDimension,
        )
    }

    val glow = paint(128) {
        val peak = if (isLightInk) 1f else 0.42f
        val mid = if (isLightInk) 0.36f else 0.14f
        drawCircle(
            brush = Brush.radialGradient(
                0f to opaqueInk.copy(alpha = peak),
                0.35f to opaqueInk.copy(alpha = mid),
                1f to Color.Transparent,
                center = center,
                radius = size.minDimension / 2f,
            ),
            radius = size.minDimension / 2f,
        )
    }

    val accentGlow = paint(128) {
        val peak = if (isLightInk) 0.78f else 0.34f
        val mid = if (isLightInk) 0.28f else 0.11f
        drawCircle(
            brush = Brush.radialGradient(
                0f to starAccent.copy(alpha = peak),
                0.42f to starAccent.copy(alpha = mid),
                1f to Color.Transparent,
                center = center,
                radius = size.minDimension / 2f,
            ),
            radius = size.minDimension / 2f,
        )
    }

    val sparkle = paint(64) {
        val blend = if (isLightInk) BlendMode.Plus else BlendMode.SrcOver
        val s = size.minDimension
        drawCircle(
            brush = Brush.radialGradient(
                0f to opaqueInk.copy(alpha = 0.95f),
                0.45f to starAccent.copy(alpha = 0.35f),
                1f to Color.Transparent,
                center = center,
                radius = s * 0.48f,
            ),
            radius = s * 0.48f,
            blendMode = blend,
        )
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color.Transparent, opaqueInk.copy(alpha = 0.9f), Color.Transparent),
                startY = center.y - s * 0.44f,
                endY = center.y + s * 0.44f,
            ),
            topLeft = Offset(center.x - s * 0.03f, center.y - s * 0.44f),
            size = Size(s * 0.06f, s * 0.88f),
            blendMode = blend,
        )
        drawRect(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, opaqueInk.copy(alpha = 0.9f), Color.Transparent),
                startX = center.x - s * 0.44f,
                endX = center.x + s * 0.44f,
            ),
            topLeft = Offset(center.x - s * 0.44f, center.y - s * 0.03f),
            size = Size(s * 0.88f, s * 0.06f),
            blendMode = blend,
        )
    }

    return ConstellationSprites(
        cross = cross,
        glow = glow,
        accentGlow = accentGlow,
        sparkle = sparkle,
        isLightInk = isLightInk,
    )
}

/**
 * AETHER's signature star cross of light (long vertical beam, shorter horizontal beam, faint 45°
 * diagonal glints, luminous core in a soft chromatic halo), generalized for transparent light and
 * dark backdrops.
 */
internal fun DrawScope.drawLightCross(
    inkColor: Color = Color.White,
    accentColor: Color = inkColor,
    isLightInk: Boolean = true,
    intensity: Float = 1f,
    centre: Offset = center,
    extent: Float = size.minDimension,
) {
    val i = intensity.coerceIn(0f, 1.5f)
    val s = extent
    val blend = if (isLightInk) BlendMode.Plus else BlendMode.SrcOver
    val haloPeak = if (isLightInk) 0.40f else 0.24f
    val haloOuter = if (isLightInk) 0.10f else 0.06f

    // Chromatic star halo (echoes the song's accent color around the crisp ink cross).
    drawCircle(
        brush = Brush.radialGradient(
            listOf(
                lerp(inkColor, accentColor, 0.45f).copy(alpha = haloPeak * i),
                accentColor.copy(alpha = haloOuter * i),
                Color.Transparent,
            ),
            center = centre,
            radius = s * 0.32f,
        ),
        radius = s * 0.32f,
        center = centre,
        blendMode = blend,
    )

    fun beam(halfLength: Float, thickness: Float, alpha: Float, vertical: Boolean, tint: Color = inkColor) {
        val brush = if (vertical) {
            Brush.verticalGradient(
                listOf(Color.Transparent, tint.copy(alpha = alpha.coerceIn(0f, 1f)), Color.Transparent),
                centre.y - halfLength,
                centre.y + halfLength,
            )
        } else {
            Brush.horizontalGradient(
                listOf(Color.Transparent, tint.copy(alpha = alpha.coerceIn(0f, 1f)), Color.Transparent),
                centre.x - halfLength,
                centre.x + halfLength,
            )
        }
        val topLeft = if (vertical) {
            Offset(centre.x - thickness / 2f, centre.y - halfLength)
        } else {
            Offset(centre.x - halfLength, centre.y - thickness / 2f)
        }
        val sz = if (vertical) Size(thickness, halfLength * 2f) else Size(halfLength * 2f, thickness)
        drawRect(brush, topLeft, sz, blendMode = blend)
    }

    // Long vertical, shorter horizontal: a celestial cross, not a plus.
    val coreThicknessBoost = if (isLightInk) 1f else 1.35f
    beam(s * 0.50f, s * 0.012f * coreThicknessBoost, 0.95f * i, vertical = true)
    beam(s * 0.50f, s * 0.050f, (if (isLightInk) 0.20f else 0.13f) * i, vertical = true, tint = accentColor)
    beam(s * 0.30f, s * 0.011f * coreThicknessBoost, 0.90f * i, vertical = false)
    beam(s * 0.30f, s * 0.045f, (if (isLightInk) 0.16f else 0.11f) * i, vertical = false, tint = accentColor)

    // Faint diagonal glints.
    rotate(45f, centre) {
        beam(s * 0.12f, s * 0.009f * coreThicknessBoost, 0.54f * i, vertical = true)
        beam(s * 0.12f, s * 0.009f * coreThicknessBoost, 0.54f * i, vertical = false)
    }

    // Crisp core.
    val coreColor = if (isLightInk) lerp(inkColor, Color.White, 0.6f) else inkColor
    drawCircle(
        brush = Brush.radialGradient(
            listOf(coreColor.copy(alpha = i.coerceAtMost(1f)), coreColor.copy(alpha = 0f)),
            center = centre,
            radius = s * (if (isLightInk) 0.044f else 0.052f),
        ),
        radius = s * (if (isLightInk) 0.044f else 0.052f),
        center = centre,
        blendMode = blend,
    )
}

/** Stamps [image] centred on [at], [extent] pixels tall (stretched horizontally by [stretch]). */
internal fun DrawScope.stampSprite(
    image: ImageBitmap,
    at: Offset,
    extent: Float,
    alpha: Float,
    blendMode: BlendMode,
    stretch: Float = 1f,
) {
    if (alpha <= 0.004f || extent <= 0.5f) return
    val sx = extent * stretch / image.width
    val sy = extent / image.height
    withTransform({
        translate(at.x - extent * stretch / 2f, at.y - extent / 2f)
        scale(sx, sy, pivot = Offset.Zero)
    }) {
        drawImage(image, alpha = alpha.coerceIn(0f, 1f), blendMode = blendMode)
    }
}
