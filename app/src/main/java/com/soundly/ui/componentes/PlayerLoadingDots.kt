package com.soundly.ui.componentes

import androidx.compose.animation.core.*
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

private val DotAnimSpec0 = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 400, easing = FastOutSlowInEasing, delayMillis = 0),
    repeatMode = RepeatMode.Reverse
)
private val DotAnimSpec1 = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 400, easing = FastOutSlowInEasing, delayMillis = 180),
    repeatMode = RepeatMode.Reverse
)
private val DotAnimSpec2 = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 400, easing = FastOutSlowInEasing, delayMillis = 360),
    repeatMode = RepeatMode.Reverse
)

@Composable
fun PlayerLoadingDots(
    color: Color,
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp,
    spaceBetween: Dp = 4.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "loadingDots")
    val scale0 = infiniteTransition.animateFloat(0.4f, 1f, DotAnimSpec0, label = "dotScale_0")
    val scale1 = infiniteTransition.animateFloat(0.4f, 1f, DotAnimSpec1, label = "dotScale_1")
    val scale2 = infiniteTransition.animateFloat(0.4f, 1f, DotAnimSpec2, label = "dotScale_2")

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spaceBetween),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer { val s = scale0.value; scaleX = s; scaleY = s }
                .clip(CircleShape)
                .background(color)
        )
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer { val s = scale1.value; scaleX = s; scaleY = s }
                .clip(CircleShape)
                .background(color)
        )
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer { val s = scale2.value; scaleX = s; scaleY = s }
                .clip(CircleShape)
                .background(color)
        )
    }
}
