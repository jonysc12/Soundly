package com.soundly.ui.navigation

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner

/**
 * Dispatcher privado al que la compuerta reenvía el gesto. Es un `NavigationEventDispatcher` porque es el
 * primero que consultan `BackHandler` y `PredictiveBackHandler` desde activity 1.12; si solo se sustituyera
 * `LocalOnBackPressedDispatcherOwner`, se registrarían en el de la actividad y se saltarían la compuerta.
 */
private class BackRelay : NavigationEventDispatcherOwner {
    val input = DirectNavigationEventInput()
    override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(input) }
}

/** Reparte el gesto de volver entre el contenido y su acompañante solo mientras [callback] está habilitado. */
private class BackGate {
    val content = BackRelay()

    /** Segundo componente que acompaña el mismo gesto con su propia pila. */
    val follower = BackRelay()

    val callback = object : OnBackPressedCallback(false) {
        private var dragging = false

        override fun handleOnBackStarted(backEvent: BackEventCompat) {
            dragging = true
            val event = backEvent.toNavigationEvent()
            content.input.backStarted(event)
            follower.input.backStarted(event)
        }

        override fun handleOnBackProgressed(backEvent: BackEventCompat) {
            val event = backEvent.toNavigationEvent()
            content.input.backProgressed(event)
            follower.input.backProgressed(event)
        }

        override fun handleOnBackPressed() {
            // Sin arrastre no hay nada que acompañar: el seguidor se cierra al ver cerrarse la página.
            if (dragging) follower.input.backCompleted()
            dragging = false
            content.input.backCompleted()
        }

        override fun handleOnBackCancelled() {
            dragging = false
            content.input.backCancelled()
            follower.input.backCancelled()
        }
    }
}

/**
 * Condiciona a [enabled] el manejo de "atrás" de un componente que no permite desactivarlo, como
 * `MochiNavHost`, que intercepta siempre que tenga páginas apiladas aunque su pestaña no se vea.
 *
 * La compuerta se registra una sola vez, antes que los handlers del contenido, de modo que estos
 * conservan la prioridad. [content] recibe un envoltorio que restaura el dispatcher real y que debe
 * aplicarse a las páginas para que sus propios `BackHandler` no pasen por la compuerta. [follower] se
 * dibuja encima y recibe el mismo gesto a la vez que [content].
 */
@Composable
internal fun BackGateHost(
    enabled: Boolean,
    follower: @Composable (restoreOwner: @Composable (@Composable () -> Unit) -> Unit) -> Unit = {},
    content: @Composable (restoreOwner: @Composable (@Composable () -> Unit) -> Unit) -> Unit,
) {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val outer = LocalNavigationEventDispatcherOwner.current
    if (dispatcher == null || outer == null) {
        content { page -> page() }
        follower { page -> page() }
        return
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val gate = remember(dispatcher) { BackGate() }
    SideEffect { gate.callback.isEnabled = enabled }
    DisposableEffect(gate, lifecycleOwner) {
        dispatcher.addCallback(lifecycleOwner, gate.callback)
        onDispose { gate.callback.remove() }
    }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides gate.content) {
        content { page ->
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides outer, content = page)
        }
    }
    CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides gate.follower) {
        follower { page ->
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides outer, content = page)
        }
    }
}
