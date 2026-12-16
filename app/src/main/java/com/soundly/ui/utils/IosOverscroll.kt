package com.soundly.ui.utils

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

// Constantes del "feel" iOS: salen de la curva self-limiting de UIScrollView.
private const val RUBBER_BAND_CONSTANT = 0.55f
private const val FALLBACK_CONTAINER_PX = 2_000f
private const val MAX_BOUNCE_VELOCITY = 10_000f
private const val HIGH_VELOCITY_THRESHOLD = 5_000f
private const val NORMAL_BOUNCE_STIFFNESS = 247f
private const val FAST_BOUNCE_STIFFNESS = 130f

/**
 * Convierte la distancia de arrastre cruda en la curva rubber-band auto-limitada de UIKit.
 *
 * A diferencia de un factor fijo, cuanto más se arrastra menos crece el desplazamiento,
 * así que el contenido nunca se "despega" de la pantalla por más que se insista.
 */
private fun rubberBand(rawDistance: Float, containerPx: Float): Float {
    val dimension = containerPx.takeIf { it > 0f } ?: FALLBACK_CONTAINER_PX
    val distance = abs(rawDistance)
    val banded = (1f - 1f / (distance * RUBBER_BAND_CONSTANT / dimension + 1f)) *
        dimension / RUBBER_BAND_CONSTANT
    return banded * sign(rawDistance)
}

/**
 * Overscroll estilo iOS cuyo desplazamiento elástico —ya convertido por la curva rubber
 * band— puede leerse desde fuera del contenedor con scroll.
 *
 * Sirve para que un elemento hermano al scroll (por ejemplo un header fijo) acompañe
 * exactamente el mismo estiramiento, sin duplicar el efecto ni su curva.
 */
interface IosPullOverscroll : OverscrollEffect {
    /** Desplazamiento vertical en píxeles, ya pasado por la curva rubber band. */
    val offsetY: Float
}

/**
 * Overscroll estilo iOS para cualquier contenedor con scroll de Compose.
 *
 * Sustituye el glow/stretch de Android por un rubber band tipo UIScrollView durante el
 * arrastre y, al soltar, devuelve el contenido a su reposo con un crítico amortiguado
 * (sin rebote artificial): el desplazamiento se aplica vía [IosOverscrollNode] mediante
 * `translationX/Y` en una capa, sin recomponer la lista.
 *
 * @param translateInNode si es `false` el estiramiento no lo aplica el nodo del efecto,
 * sino quien lea [offsetY]. Necesario cuando el scroll y el elemento a desplazar son
 * hermanos: el scroll aporta los eventos y el llamante mueve la capa completa.
 *
 * Referencia de comportamiento: `BitChord` (kushagrasinghx), `ui/utils/IosOverscroll.kt`.
 */
private class IosOverscrollEffect(
    private val translateInNode: Boolean = true,
) : IosPullOverscroll {
    private val rawPullX = mutableFloatStateOf(0f)
    private val rawPullY = mutableFloatStateOf(0f)
    private var containerWidthPx = 0f
    private var containerHeightPx = 0f
    private var settleJob: Job? = null

    override val isInProgress: Boolean
        get() = abs(rawPullX.floatValue) >= 0.5f || abs(rawPullY.floatValue) >= 0.5f

    override val offsetY: Float
        get() {
            val y = rawPullY.floatValue
            return if (abs(y) < 0.5f) 0f else rubberBand(y, containerHeightPx)
        }

    override fun applyToScroll(
        delta: Offset,
        source: NestedScrollSource,
        performScroll: (Offset) -> Offset,
    ): Offset {
        // Al interactuar con el dedo, cancelamos inmediatamente cualquier settle en curso
        // y eliminamos residuos para evitar topes o resistencias artificiales al scrollear.
        if (source == NestedScrollSource.UserInput) {
            settleJob?.cancel()
            settleJob = null
            if (abs(rawPullX.floatValue) < 0.5f) rawPullX.floatValue = 0f
            if (abs(rawPullY.floatValue) < 0.5f) rawPullY.floatValue = 0f
        }

        // Si venimos de un stretch previo, primero se "paga" el estiramiento y sólo
        // después se deja scrollear la lista: así el movimiento no da saltos.
        val paidX = payDown(rawPullX, delta.x)
        val paidY = payDown(rawPullY, delta.y)
        val remaining = Offset(delta.x - paidX, delta.y - paidY)
        val consumed = performScroll(remaining)
        val leftover = remaining - consumed

        // Sólo se absorben gestos de dedo. Los sobrantes de un fling se devuelven para
        // que Compose cancele su decaimiento y le pase la velocidad a applyToFling.
        var stretchedX = 0f
        var stretchedY = 0f
        if (source == NestedScrollSource.UserInput) {
            if (leftover.x != 0f) {
                rawPullX.floatValue += leftover.x
                stretchedX = leftover.x
            }
            if (leftover.y != 0f) {
                rawPullY.floatValue += leftover.y
                stretchedY = leftover.y
            }
        }
        return Offset(consumed.x + paidX + stretchedX, consumed.y + paidY + stretchedY)
    }

    override suspend fun applyToFling(
        velocity: Velocity,
        performFling: suspend (Velocity) -> Velocity,
    ) {
        val consumed = performFling(velocity)
        val leftover = velocity - consumed
        if (abs(rawPullX.floatValue) < 0.5f && abs(rawPullY.floatValue) < 0.5f && leftover == Velocity.Zero) {
            rawPullX.floatValue = 0f
            rawPullY.floatValue = 0f
            return
        }

        coroutineScope {
            settleJob?.cancel()
            val job = launch {
                launch { settle(rawPullX, leftover.x) }
                launch { settle(rawPullY, leftover.y) }
            }
            settleJob = job
            try {
                job.join()
            } finally {
                if (settleJob === job) {
                    settleJob = null
                }
            }
        }
    }

    /** Devuelve al estiramiento existente el delta que lo reduce, sin pasarse de cero. */
    private fun payDown(pull: MutableFloatState, delta: Float): Float {
        val current = pull.floatValue
        if (abs(current) < 0.5f) {
            if (current != 0f) pull.floatValue = 0f
            return 0f
        }
        if (delta == 0f || sign(current) == sign(delta)) return 0f
        val target = current + delta
        val next = if (sign(target) != sign(current) || abs(target) < 0.5f) 0f else target
        pull.floatValue = next
        return next - current
    }

    private suspend fun settle(pull: MutableFloatState, leftoverVelocity: Float) {
        if (abs(pull.floatValue) < 0.5f && leftoverVelocity == 0f) {
            pull.floatValue = 0f
            return
        }
        val velocity = leftoverVelocity.coerceIn(-MAX_BOUNCE_VELOCITY, MAX_BOUNCE_VELOCITY)
        try {
            animate(
                initialValue = pull.floatValue,
                targetValue = 0f,
                initialVelocity = velocity,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = if (abs(velocity) > HIGH_VELOCITY_THRESHOLD) {
                        FAST_BOUNCE_STIFFNESS
                    } else {
                        NORMAL_BOUNCE_STIFFNESS
                    },
                ),
            ) { value, _ ->
                pull.floatValue = if (abs(value) < 0.5f) 0f else value
            }
        } finally {
            if (abs(pull.floatValue) < 0.5f) {
                pull.floatValue = 0f
            }
        }
    }

    override val node: DelegatableNode = IosOverscrollNode(
        translate = translateInNode,
        offsetX = {
            val x = rawPullX.floatValue
            if (abs(x) < 0.5f) 0f else rubberBand(x, containerWidthPx)
        },
        offsetY = {
            val y = rawPullY.floatValue
            if (abs(y) < 0.5f) 0f else rubberBand(y, containerHeightPx)
        },
        onMeasured = { width, height ->
            containerWidthPx = width
            containerHeightPx = height
        },
    )
}

/**
 * Aplica el rubber band como traslación de capa: mover el contenido no cuesta recomposición
 * ni re-layout, sólo un `translationY` en la fase de dibujo.
 *
 * Si [translate] es `false` el nodo sólo se mide (para conocer el alto del contenedor que
 * necesita la curva) y deja que sea el llamante quien desplace la capa leyendo el efecto.
 */
private class IosOverscrollNode(
    private val translate: Boolean,
    private val offsetX: () -> Float,
    private val offsetY: () -> Float,
    private val onMeasured: (Float, Float) -> Unit,
) : Modifier.Node(), LayoutModifierNode {
    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        onMeasured(
            (if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width).toFloat(),
            (if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height).toFloat(),
        )
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                if (translate) {
                    translationX = offsetX()
                    translationY = offsetY()
                }
            }
        }
    }
}

private class IosOverscrollFactory(
    private val density: Density,
    private val scope: CoroutineScope,
) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = IosOverscrollEffect()

    override fun equals(other: Any?): Boolean =
        other is IosOverscrollFactory && other.density == density && other.scope === scope

    override fun hashCode(): Int = 31 * density.hashCode() + scope.hashCode()
}

/**
 * Provee el rubber band iOS a **todos** los contenedores con scroll descendientes
 * (LazyColumn, LazyRow, verticalScroll, carruseles...) vía `LocalOverscrollFactory`.
 *
 * Se instala una sola vez en la raíz de la composición para que Home, sus secciones y el
 * resto de pantallas compartan exactamente la misma inercia.
 */
@Composable
fun rememberIosOverscrollFactory(): OverscrollFactory {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    return remember(density, scope) { IosOverscrollFactory(density, scope) }
}

/**
 * Crea un overscroll iOS que **no** traslada por sí mismo: acumula el estiramiento y lo
 * expone en [IosPullOverscroll.offsetY] para que el llamante mueva la capa que quiera.
 *
 * Pensado para alimentarlo desde el propio scroll (`verticalScroll(state, overscrollEffect = …)`)
 * y desplazar con ese `offsetY` un contenedor del que el scroll es hermano (por ejemplo un
 * header fijo), que de otro modo quedaría fuera del recorte del scrollable.
 */
@Composable
fun rememberIosPullOverscroll(): IosPullOverscroll =
    remember { IosOverscrollEffect(translateInNode = false) }
