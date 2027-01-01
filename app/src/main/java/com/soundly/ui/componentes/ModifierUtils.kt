package com.soundly.ui.componentes

import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Aplica un degradado en los bordes para desvanecer el contenido.
 * Útil para textos con marquee o listas.
 */
fun Modifier.fadingEdge(brush: Brush) = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(brush = brush, blendMode = BlendMode.DstIn)
    }

/** Desvanece arriba y abajo la fracción [edge] del alto. El degradado se crea una vez por tamaño, no por fotograma. */
internal fun Modifier.verticalFade(edge: Float): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithCache {
        val mask = Brush.verticalGradient(
            0f to Color.Transparent,
            edge to Color.Black,
            1f - edge to Color.Black,
            1f to Color.Transparent,
        )
        onDrawWithContent {
            drawContent()
            drawRect(brush = mask, blendMode = BlendMode.DstIn)
        }
    }

/** Como `Modifier.blur(radio, Unbounded)`, pero con el radio leído en la capa: animarlo no recompone. */
internal fun Modifier.layerBlur(radius: () -> Dp): Modifier =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        this
    } else {
        graphicsLayer {
            val px = radius().takeIf { it > 0.05.dp }?.toPx() ?: 0f
            renderEffect = if (px > 0f) BlurEffect(px, px, TileMode.Decal) else null
        }
    }
