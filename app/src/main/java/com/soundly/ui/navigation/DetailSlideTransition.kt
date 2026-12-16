package com.soundly.ui.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import com.soundly.cloud.ContainerCloseEasing
import com.soundly.cloud.ContainerCloseMillis
import com.soundly.cloud.ContainerOpenDamping
import com.soundly.cloud.ContainerOpenStiffness
import java.util.concurrent.CancellationException
import kotlinx.coroutines.launch

/**
 * Estado que anima un host de detalles: la profundidad de la pila junto al destino superior.
 */
data class DetailSlideState<T>(val depth: Int, val destination: T?)

private const val SLIDE_DURATION_MS = 420
private const val PARALLAX_DIVISOR = 3

/**
 * Transición lateral de respaldo cuando una ruta no utilice container transform.
 */
fun <T> AnimatedContentTransitionScope<DetailSlideState<T>>.iosDetailTransition(): ContentTransform {
    val goingForward = targetState.depth >= initialState.depth
    val spec = tween<IntOffset>(durationMillis = SLIDE_DURATION_MS, easing = FastOutSlowInEasing)

    return if (goingForward) {
        (slideInHorizontally(animationSpec = spec) { fullWidth -> fullWidth } togetherWith
            slideOutHorizontally(animationSpec = spec) { fullWidth -> -(fullWidth / PARALLAX_DIVISOR) })
            .apply { targetContentZIndex = 1f }
    } else {
        (slideInHorizontally(animationSpec = spec) { fullWidth -> -(fullWidth / PARALLAX_DIVISOR) } togetherWith
            slideOutHorizontally(animationSpec = spec) { fullWidth -> fullWidth })
            .apply { targetContentZIndex = -1f }
    }
}

/**
 * Transición sincronizada exactamente con los relojes de Mochy-Music (`NavigationBuilder.kt` +
 * `ContainerTransform.kt`):
 *
 *  - Al abrir (PUSH): la pantalla destino aparece con `fadeIn(tween(300))` mientras su contenedor
 *    crece desde la tarjeta pulsada con el muelle `0.88f / 150f`. La pantalla de origen retrocede
 *    en **ese mismo muelle** (`scaleOut(0.92f) + fadeOut(0.45f)`).
 *  - Al volver (POP / Predictive Back): la pantalla de origen regresa en el **mismo reloj de 560ms
 *    y curva `CubicBezierEasing(0.4f, 0f, 0.1f, 1f)`** con el que encoge el contenedor hacia su
 *    tarjeta. Si el detalle se abrió sin tarjeta (p. ej. desde un menú o el reproductor), cae de
 *    forma limpia a `scaleOut(0.82f) + fadeOut(180ms)`.
 */
fun <T> AnimatedContentTransitionScope<DetailSlideState<T>>.containerOpenTransition(): ContentTransform {
    val goingForward = targetState.depth >= initialState.depth
    val cardOrigin = TransformOrigin(0.5f, 0.22f)

    val recedeSpring = spring<Float>(
        dampingRatio = ContainerOpenDamping,
        stiffness = ContainerOpenStiffness,
        visibilityThreshold = 0.001f,
    )
    val returnSpec = tween<Float>(
        durationMillis = ContainerCloseMillis,
        easing = ContainerCloseEasing,
    )

    return if (goingForward) {
        (fadeIn(animationSpec = tween(300)) togetherWith
            (scaleOut(animationSpec = recedeSpring, targetScale = 0.92f) +
                fadeOut(animationSpec = recedeSpring, targetAlpha = 0.45f)))
            .apply { targetContentZIndex = 1f }
    } else {
        ((scaleIn(animationSpec = returnSpec, initialScale = 0.92f) +
            fadeIn(animationSpec = returnSpec, initialAlpha = 0.45f)) togetherWith
            (scaleOut(
                animationSpec = tween(260),
                targetScale = 0.82f,
                transformOrigin = cardOrigin,
            ) + fadeOut(animationSpec = tween(180))))
            .apply { targetContentZIndex = -1f }
    }
}

private fun <T> stateSaveKey(
    slideState: DetailSlideState<T>,
    keySelector: (T) -> String,
): String =
    if (slideState.depth == 0 || slideState.destination == null) {
        "root"
    } else {
        "depth_${slideState.depth}_${keySelector(slideState.destination)}"
    }

/**
 * Host compartido por todos los stacks de detalle (Inicio, Buscar, Mi música y Biblioteca).
 *
 * Incluye:
 *  - `SharedTransitionLayout` para el container transform de cualquier tarjeta a pantalla completa.
 *  - `SeekableTransitionState` sin deformación temporal (`animateTo(state)` usa los relojes nativos
 *    del muelle `0.88f/150f` y la curva de vuelta `560ms`), más `PredictiveBackHandler` 1:1.
 *  - `SaveableStateHolder` para conservar exactamente el scroll de cada nivel del stack al abrir
 *    detalles anidados (p. ej. Artista -> Álbum -> Atrás vuelve al punto exacto donde estaba la
 *    tarjeta del álbum).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun <T> DetailSlideHost(
    stack: List<T>,
    backEnabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    keySelector: (T) -> String = { it.toString() },
    transitionSpec: (AnimatedContentTransitionScope<DetailSlideState<T>>.() -> ContentTransform)? = null,
    content: @Composable (destination: T?) -> Unit,
) {
    val state = DetailSlideState(stack.size, stack.lastOrNull())
    val transitionState = remember { SeekableTransitionState(state) }
    val transition = rememberTransition(transitionState)
    val scope = rememberCoroutineScope()
    val saveableStateHolder = rememberSaveableStateHolder()
    val activeSaveKeys = remember { mutableStateSetOf<String>() }

    LaunchedEffect(state) {
        transitionState.animateTo(targetState = state)
    }

    // Limpiar el estado guardado de niveles que ya se desapilaron y terminaron su animación de salida.
    LaunchedEffect(transition.currentState, transition.targetState, stack.size) {
        if (transition.currentState == state && transition.targetState == state) {
            val validKeys = buildSet {
                add("root")
                stack.forEachIndexed { index, item ->
                    add(stateSaveKey(DetailSlideState(index + 1, item), keySelector))
                }
            }
            val stale = activeSaveKeys.filter { it !in validKeys }
            stale.forEach { key ->
                saveableStateHolder.removeState(key)
                activeSaveKeys.remove(key)
            }
            if (stack.isEmpty()) {
                com.soundly.cloud.ContainerTransformRegistry.clearActiveTappedKey()
            }
        }
    }

    PredictiveBackHandler(enabled = backEnabled) { progress ->
        val parent = DetailSlideState(state.depth - 1, stack.getOrNull(stack.size - 2))
        try {
            progress.collect { event ->
                transitionState.seekTo(event.progress, parent)
            }
            onBack()
        } catch (e: CancellationException) {
            scope.launch {
                transitionState.animateTo(state)
            }
            throw e
        }
    }

    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val sharedScope = this
        transition.AnimatedContent(
            modifier = modifier,
            contentKey = { slideState -> stateSaveKey(slideState, keySelector) },
            transitionSpec = { transitionSpec?.invoke(this) ?: containerOpenTransition() },
        ) { slideState ->
            val visibilityScope = this
            val saveKey = remember(slideState.depth, slideState.destination, keySelector) {
                stateSaveKey(slideState, keySelector)
            }
            SideEffect {
                if (saveKey !in activeSaveKeys) {
                    activeSaveKeys.add(saveKey)
                }
            }
            saveableStateHolder.SaveableStateProvider(saveKey) {
                CompositionLocalProvider(
                    LocalContainerTransformScope provides sharedScope,
                    LocalContainerTransformVisibility provides visibilityScope,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                    ) {
                        content(slideState.destination)
                    }
                }
            }
        }
    }
}
