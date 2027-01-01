package com.soundly.ui.componentes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.sin

private const val WAVE_PERIOD_MS = 2_000
private const val WAVY_TWO_PI = (2.0 * Math.PI).toFloat()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundlyWavySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    thumbColor: Color = activeColor,
    showThumb: Boolean = true,
    isWave: Boolean = true,
    waveHeight: () -> Dp = { 7.dp },
    waveLength: Dp = 32.dp,
    waveThickness: Dp = 4.dp,
    trackThickness: Dp = 4.dp
) {
    val state = remember(valueRange) { SliderState(value, 0, valueRange) }
    state.value = value
    Slider(
        state = state,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            activeTrackColor = Color.Transparent,
            inactiveTrackColor = Color.Transparent,
            thumbColor = if (showThumb) thumbColor else Color.Transparent
        ),
        thumb = {
            // Siempre declaramos el tamaño del thumb para que el padding sea constante
            Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center
            ) {
                if (showThumb) {
                    SliderDefaults.Thumb(
                        interactionSource = remember { MutableInteractionSource() },
                        colors = SliderDefaults.colors(thumbColor = thumbColor),
                        enabled = enabled,
                        thumbSize = androidx.compose.ui.unit.DpSize(20.dp, 20.dp)
                    )
                }
            }
        },
        track = { sliderState ->
            WavyTrack(
                sliderState = sliderState,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                isWave = isWave,
                waveHeight = waveHeight,
                waveLength = waveLength,
                waveThickness = waveThickness,
                trackThickness = trackThickness
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WavyTrack(
    sliderState: SliderState,
    activeColor: Color,
    inactiveColor: Color,
    isWave: Boolean,
    waveHeight: () -> Dp,
    waveLength: Dp,
    waveThickness: Dp,
    trackThickness: Dp
) {
    // La altura se anima al reproducir y pausar: aquí solo interesa si hay onda, y el dibujo lee cuánta.
    val latestHeight by rememberUpdatedState(waveHeight)
    val hasHeight by remember { derivedStateOf { latestHeight() > 0.dp } }
    val animateWave = isWave && hasHeight
    val waveClock = rememberAmbientClock(running = animateWave, frameMs = AMBIENT_SMOOTH_FRAME_MS)
    val density = LocalDensity.current
    val wavePath = remember { Path() }
    val waveStroke = remember(density, waveThickness) {
        with(density) {
            Stroke(
                width = waveThickness.toPx(),
                join = StrokeJoin.Round,
                cap = StrokeCap.Round
            )
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
    ) {
        val width = size.width
        val centerY = size.height / 2
        val waveThickPx = waveThickness.toPx()
        val trackThickPx = trackThickness.toPx()

        val sliderValuePx = width * sliderState.coercedValueAsFraction

        // 1. Inactive Track (Plane)
        drawLine(
            color = inactiveColor,
            start = Offset(sliderValuePx, centerY),
            end = Offset(width, centerY),
            strokeWidth = trackThickPx,
            cap = StrokeCap.Round
        )

        // 2. Active Track (Wavy or Plane)
        if (animateWave) {
            val path = wavePath
            path.reset()
            val waveLenPx = waveLength.toPx()
            val waveHeightPx = latestHeight().toPx()
            val phaseOffset = ambientPhase(waveClock.longValue, WAVE_PERIOD_MS) * waveLenPx

            path.moveTo(0f, centerY)

            // Recurrence avoids calling sin() hundreds of times per frame while matching the wave shape.
            val step = 4f
            val angleStep = (step / waveLenPx) * WAVY_TWO_PI
            val cosStep = kotlin.math.cos(angleStep)
            val sinStep = kotlin.math.sin(angleStep)
            val startAngle = (phaseOffset / waveLenPx) * WAVY_TWO_PI
            var sinA = kotlin.math.sin(startAngle)
            var cosA = kotlin.math.cos(startAngle)
            val halfWaveHeight = waveHeightPx / 2f
            var x = 0f
            while (x <= sliderValuePx) {
                path.lineTo(x, centerY + sinA * halfWaveHeight)
                val nextSin = sinA * cosStep + cosA * sinStep
                val nextCos = cosA * cosStep - sinA * sinStep
                sinA = nextSin
                cosA = nextCos
                x += step
            }
            path.lineTo(sliderValuePx, centerY)

            drawPath(
                path = path,
                color = activeColor,
                style = waveStroke
            )
        } else {
            drawLine(
                color = activeColor,
                start = Offset(0f, centerY),
                end = Offset(sliderValuePx, centerY),
                strokeWidth = waveThickPx,
                cap = StrokeCap.Round
            )
        }
    }
}
