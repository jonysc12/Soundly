package com.soundly.ui.componentes.ai

import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil

/** La tarjeta azul de Elise con su círculo, dibujada en una imagen: un widget no puede pintar por su cuenta. */
internal object EliseArt {
    /** Medidas en dp; [scale] son los píxeles por dp de la imagen. Con [fades], el círculo se pierde hacia abajo. */
    fun backdrop(width: Float, height: Float, corner: Float, orb: Rect, fades: Boolean, mood: OrbMood, scale: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(ceil(width * scale).toInt().coerceAtLeast(1), ceil(height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val size = Size(bitmap.width.toFloat(), bitmap.height.toFloat())
        CanvasDrawScope().draw(Density(scale), LayoutDirection.Ltr, Canvas(bitmap.asImageBitmap()), size) {
            drawRect(Brush.linearGradient(SeaColors, start = Offset.Zero, end = Offset(size.width, size.height)))
            val side = orb.width * scale
            val at = orb.topLeft * scale
            glow(at, side)
            orb(at, side, mood, fades)
            rim(corner * scale, 1f * scale)
        }
        return bitmap
    }

    /** Un resplandor detrás, para que el círculo no parezca pegado. */
    private fun DrawScope.glow(at: Offset, side: Float) {
        val center = Offset(at.x + side / 2f, at.y + side / 2f)
        drawCircle(Brush.radialGradient(listOf(SoundlyBlue.copy(alpha = 0.34f), SoundlyBlue.copy(alpha = 0f)), center, side * 0.85f), side * 0.85f, center)
    }

    private fun DrawScope.orb(at: Offset, side: Float, mood: OrbMood, fades: Boolean) {
        val area = Rect(at, Size(side, side))
        drawIntoCanvas { it.saveLayer(area, Paint()) }
        translate(at.x, at.y) { drawStillOrb(side, mood) }
        // Se pierde hacia abajo, donde está el texto.
        if (fades) {
            val fade = Brush.verticalGradient(
                0.36f to Color.Black, 0.70f to Color.Black.copy(alpha = 0.38f), 0.95f to Color.Transparent,
                startY = area.top, endY = area.bottom,
            )
            drawRect(fade, area.topLeft, area.size, blendMode = BlendMode.DstIn)
        }
        drawIntoCanvas { it.restore() }
    }

    private fun DrawScope.rim(corner: Float, width: Float) {
        val brush = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.5f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.10f))
        drawRoundRect(brush, Offset(width / 2f, width / 2f), Size(size.width - width, size.height - width), CornerRadius(corner), style = Stroke(width))
    }
}
