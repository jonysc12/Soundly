package com.soundly.inicio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** How the emblem answers the finger: it swells and leans while pressed, and ripples when released. */
@Stable
internal class InkTouch {
    private val finger = Animatable(Offset.Zero, Offset.VectorConverter)
    private val pressure = Animatable(0f)
    private val wave = Animatable(1f)

    val position: Offset get() = finger.value
    val press: Float get() = pressure.value
    val ripple: Float get() = wave.value

    suspend fun down(at: Offset) {
        finger.snapTo(at)
        pressure.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 420f))
    }

    suspend fun follow(at: Offset) {
        finger.animateTo(at, spring(dampingRatio = 0.86f, stiffness = 520f))
    }

    suspend fun release() = coroutineScope {
        launch { pressure.animateTo(0f, spring(dampingRatio = 0.34f, stiffness = 240f)) }
        wave.snapTo(0f)
        wave.animateTo(1f, tween(900, easing = RippleEase))
    }

    private companion object {
        val RippleEase = CubicBezierEasing(0.18f, 0.60f, 0.35f, 1f)
    }
}

internal fun Modifier.inkTouch(touch: InkTouch, enabled: Boolean, onPress: () -> Unit): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(touch) {
            coroutineScope {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    onPress()
                    launch { touch.down(down.position) }
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) launch { touch.follow(change.position) }
                    } while (change.pressed)
                    launch { touch.release() }
                }
            }
        }
    }

/** Leans the emblem towards the finger. */
internal fun GraphicsLayerScope.leanTowards(touch: InkTouch, area: Size) {
    if (area.width <= 0f || area.height <= 0f) return
    val x = (touch.position.x / area.width - 0.5f).coerceIn(-0.7f, 0.7f)
    val y = (touch.position.y / area.height - 0.5f).coerceIn(-0.7f, 0.7f)
    val press = touch.press
    cameraDistance = 14f * density
    rotationY = x * 15f * press
    rotationX = -y * 15f * press
    translationX = x * area.width * 0.07f * press
    translationY += y * area.height * 0.07f * press
}
