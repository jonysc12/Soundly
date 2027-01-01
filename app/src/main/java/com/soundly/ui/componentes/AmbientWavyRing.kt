package com.soundly.ui.componentes

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TWO_PI = (2.0 * PI).toFloat()
private const val WAVE_TRAVEL_MS = 1_000

/**
 * Anillo de progreso ondulado con el aspecto de `CircularWavyProgressIndicator`. El de Material se redibuja en cada
 * refresco de la pantalla y, como el mini reproductor va sobre vidrio, arrastra consigo toda la barra. Este avanza
 * con [rememberAmbientClock] y se queda quieto cuando [waving] es falso.
 */
@Composable
internal fun AmbientWavyRing(
    progress: () -> Float,
    amplitude: () -> Float,
    waving: Boolean,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 4.dp,
    gap: Dp = 8.dp,
    wavelength: Dp = 15.dp,
    waveHeight: Dp = 1.6.dp,
) {
    val clock = rememberAmbientClock(running = waving)
    val path = remember { Path() }
    Canvas(modifier.graphicsLayer()) {
        val stroke = strokeWidth.toPx()
        val height = waveHeight.toPx()
        val radius = size.minDimension / 2f - stroke / 2f - height
        if (radius <= 0f) return@Canvas
        val length = TWO_PI * radius
        val sweep = progress().let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) } * TWO_PI
        val waves = (length / wavelength.toPx()).roundToInt().coerceAtLeast(3)
        val swell = height * amplitude().coerceIn(0f, 1f)
        val phase = ambientPhase(clock.longValue, WAVE_TRAVEL_MS) * TWO_PI

        // El hueco cuenta desde el borde redondeado del trazo, no desde su centro.
        val space = (gap.toPx() + stroke) / radius
        val trackStart = sweep + space
        val trackEnd = TWO_PI - space
        if (trackEnd > trackStart) {
            drawArc(
                color = trackColor,
                startAngle = Math.toDegrees(trackStart.toDouble()).toFloat() - 90f,
                sweepAngle = Math.toDegrees((trackEnd - trackStart).toDouble()).toFloat(),
                useCenter = false,
                topLeft = center - Offset(radius, radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }

        val steps = ceil(length * (sweep / TWO_PI) / 1.5.dp.toPx()).toInt().coerceAtLeast(1)
        path.rewind()
        for (step in 0..steps) {
            val angle = sweep * step / steps
            val reach = radius + swell * cos(waves * angle - phase)
            val x = center.x + reach * sin(angle)
            val y = center.y - reach * cos(angle)
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
