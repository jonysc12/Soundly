package com.soundly.cloud

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Tarjetas montadas en las páginas de un `MochiNavHost`. Mochi no expone cuáles tiene registradas, y
 * un `push` con un origen inexistente no se expande desde ningún sitio.
 */
class MochiContainerSources {
    private val mounted = HashMap<String, Int>()

    internal fun mount(sourceKey: String) {
        mounted[sourceKey] = (mounted[sourceKey] ?: 0) + 1
    }

    internal fun unmount(sourceKey: String) {
        val left = (mounted[sourceKey] ?: 0) - 1
        if (left > 0) mounted[sourceKey] = left else mounted.remove(sourceKey)
    }

    /** Clave de origen de la tarjeta [cardKey] en la página [page], o `null` si no está en pantalla. */
    fun find(page: String, cardKey: String?): String? {
        if (cardKey.isNullOrBlank()) return null
        return mochiSourceKey(page, cardKey).takeIf(mounted::containsKey)
    }
}

/** El mismo álbum puede estar a la vez en Inicio y en un detalle: la clave incluye su página. */
internal fun mochiSourceKey(page: String, cardKey: String): String = "$page|$cardKey"

/**
 * Página de un `MochiNavHost` que contiene al contenido, o `null` si vive en un
 * `SharedTransitionLayout`. En un host Mochi las tarjetas se registran como origen de Mochi, que es
 * quien anima la página entera; los destinos no deben animarse por su cuenta.
 */
@Immutable
class MochiContainerHost(val page: String, val sources: MochiContainerSources)

val LocalMochiContainerHost = staticCompositionLocalOf<MochiContainerHost?> { null }

private val SwipeBackCommitDistance = 56.dp

/**
 * Reserva el deslizamiento hacia la derecha para una capa interna (catálogo del artista, resultado
 * de la nube). Sin esto, el gesto a pantalla completa de `MochiNavHost` cerraría la página entera.
 * Fuera de un host Mochi no hace nada.
 */
@Composable
fun Modifier.interceptSwipeBack(enabled: Boolean, onSwipeBack: () -> Unit): Modifier {
    val currentOnSwipeBack by rememberUpdatedState(onSwipeBack)
    if (!enabled || LocalMochiContainerHost.current == null) return this
    return pointerInput(Unit) {
        val slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dx = 0f
            var dy = 0f
            var claimed = false
            while (true) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    ?: return@awaitEachGesture
                if (!change.pressed) break
                if (!claimed && change.isConsumed) return@awaitEachGesture
                dx += change.position.x - change.previousPosition.x
                dy += change.position.y - change.previousPosition.y
                if (!claimed) {
                    if (dx < -slop || (abs(dy) > slop && abs(dy) >= abs(dx))) return@awaitEachGesture
                    claimed = dx > slop
                }
                if (claimed) change.consume()
            }
            if (claimed && dx > SwipeBackCommitDistance.toPx()) currentOnSwipeBack()
        }
    }
}
