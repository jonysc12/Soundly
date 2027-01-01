package com.soundly.ui.componentes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Ida y vuelta de cada punto, y cuánto va por detrás del anterior. */
private const val DOT_PERIOD_MS = 960
private const val DOT_STAGGER_MS = 160L

@Composable
fun PlayerLoadingDots(
    color: Color,
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp,
    spaceBetween: Dp = 4.dp
) {
    val clock = rememberAmbientClock(frameMs = AMBIENT_SMOOTH_FRAME_MS)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spaceBetween),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(3) { index ->
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .graphicsLayer {
                        val s = 0.4f + 0.6f * ambientPulse(clock.longValue - index * DOT_STAGGER_MS, DOT_PERIOD_MS)
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}
