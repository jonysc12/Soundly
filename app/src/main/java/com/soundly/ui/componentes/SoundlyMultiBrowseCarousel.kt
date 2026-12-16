package com.soundly.ui.componentes

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.soundly.ui.navigation.isContainerTransitionActive
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Estado persistente para [SoundlyMultiBrowseCarousel].
 *
 * Conserva el progreso exacto de scroll (`scrollProgress`) mediante `rememberSaveable` para que,
 * al volver atrás desde cualquier pantalla de detalle, el carrusel mida y coloque cada tarjeta en
 * su coordenada final real desde el frame 1 del pase Lookahead, sin saltos ni desplazamientos.
 */
@Stable
class SoundlyCarouselState(
    initialProgress: Float = 0f,
    internal var itemCountProvider: () -> Int,
) {
    internal var rawProgress by mutableFloatStateOf(initialProgress.coerceAtLeast(0f))
    internal var stepPx: Float = 450f

    val itemCount: Int
        get() = itemCountProvider().coerceAtLeast(0)

    val maxProgress: Float
        get() = (itemCount - 1).coerceAtLeast(0).toFloat()

    val currentProgress: Float
        get() {
            val count = itemCount
            return if (count <= 0) rawProgress else rawProgress.coerceIn(0f, (count - 1).toFloat())
        }

    private val currentItemState = derivedStateOf {
        currentProgress.roundToInt().coerceIn(0, (itemCount - 1).coerceAtLeast(0))
    }

    val currentItem: Int
        get() = currentItemState.value

    internal val scrollableState = ScrollableState { deltaPx ->
        val count = itemCount
        if (count <= 1 || stepPx <= 1f) return@ScrollableState 0f
        val maxP = (count - 1).toFloat()
        val prev = rawProgress.coerceIn(0f, maxP)
        val next = (prev - deltaPx / stepPx).coerceIn(0f, maxP)
        val consumedProgress = prev - next
        rawProgress = next
        consumedProgress * stepPx
    }

    companion object {
        fun saver(itemCountProvider: () -> Int): Saver<SoundlyCarouselState, Float> = Saver(
            save = { it.rawProgress },
            restore = { saved -> SoundlyCarouselState(saved, itemCountProvider) },
        )
    }
}

@Composable
fun rememberSoundlyCarouselState(
    initialItem: Int = 0,
    itemCount: () -> Int,
): SoundlyCarouselState {
    val state = rememberSaveable(saver = SoundlyCarouselState.saver(itemCount)) {
        SoundlyCarouselState(initialItem.toFloat(), itemCount)
    }
    state.itemCountProvider = itemCount
    return state
}

@Stable
interface SoundlyCarouselItemScope {
    /** Fracción `0f..1f` que indica cuánto está expandida esta tarjeta (`1f` = focal grande, `0f` = pequeña). */
    val isExpanded: Boolean
}

private object ExpandedCarouselScope : SoundlyCarouselItemScope {
    override val isExpanded: Boolean = true
}

private object CollapsedCarouselScope : SoundlyCarouselItemScope {
    override val isExpanded: Boolean = false
}

private val CAROUSEL_SNAP_SPRING = spring<Float>(dampingRatio = 0.82f, stiffness = 310f)

private data class CarouselSlot(
    val index: Int,
    val xPx: Float,
    val widthPx: Float,
)

private fun computeMultiBrowseSlots(
    itemCount: Int,
    progress: Float,
    startPadPx: Float,
    contentWidthPx: Float,
    preferredWidthPx: Float,
    spacingPx: Float,
    minSmallPx: Float,
    maxSmallPx: Float,
    minMedPx: Float,
): Pair<List<CarouselSlot>, Float> {
    if (itemCount <= 0 || contentWidthPx <= 1f) return emptyList<CarouselSlot>() to preferredWidthPx

    if (itemCount == 1) {
        return listOf(CarouselSlot(0, startPadPx, contentWidthPx)) to contentWidthPx
    }

    if (itemCount == 2) {
        val u = progress.coerceIn(0f, 1f)
        val avail = (contentWidthPx - spacingPx).coerceAtLeast(2f)
        val wLarge = preferredWidthPx.coerceIn(avail * 0.56f, avail * 0.72f)
        val wMed = (avail - wLarge).coerceAtLeast(1f)
        val w0 = lerp(wLarge, wMed, u)
        val w1 = avail - w0
        return listOf(
            CarouselSlot(0, startPadPx, w0),
            CarouselSlot(1, startPadPx + w0 + spacingPx, w1),
        ) to wLarge
    }

    val avail3 = (contentWidthPx - 2f * spacingPx).coerceAtLeast(3f)
    val minLarge3 = preferredWidthPx * 0.78f
    val canFitThree = avail3 >= (minLarge3 + minMedPx + minSmallPx)

    if (!canFitThree) {
        val avail2 = (contentWidthPx - spacingPx).coerceAtLeast(2f)
        val l2 = preferredWidthPx.coerceIn(avail2 * 0.58f, avail2 * 0.70f)
        val m2 = (avail2 - l2).coerceAtLeast(1f)
        val u = progress.coerceIn(0f, (itemCount - 1).toFloat())
        val slots = ArrayList<CarouselSlot>(3)
        if (u >= (itemCount - 2).toFloat()) {
            val t = (u - (itemCount - 2).toFloat()).coerceIn(0f, 1f)
            val wPrev = lerp(l2, m2, t)
            val wLast = (avail2 - wPrev).coerceAtLeast(1f)
            slots.add(CarouselSlot(itemCount - 2, startPadPx, wPrev))
            slots.add(CarouselSlot(itemCount - 1, startPadPx + wPrev + spacingPx, wLast))
        } else {
            val k = floor(u).toInt().coerceIn(0, itemCount - 3)
            val t = (u - k.toFloat()).coerceIn(0f, 1f)
            val wLeave = lerp(l2, 0f, t)
            val wCur = lerp(m2, l2, t)
            val wEnter = lerp(0f, m2, t)
            val gap01 = spacingPx * (1f - t)
            val gap12 = spacingPx * t
            val x0 = startPadPx
            val x1 = x0 + wLeave + gap01
            val x2 = x1 + wCur + gap12
            if (wLeave > 0.5f) slots.add(CarouselSlot(k, x0, wLeave))
            slots.add(CarouselSlot(k + 1, x1, wCur))
            if (wEnter > 0.5f) slots.add(CarouselSlot(k + 2, x2, wEnter))
        }
        return slots to l2
    }

    val s = (avail3 * 0.16f).coerceIn(minSmallPx, maxSmallPx.coerceAtLeast(minSmallPx))
    val targetM = (avail3 * 0.25f).coerceIn(minMedPx, (preferredWidthPx * 0.62f).coerceAtLeast(minMedPx))
    val l = (avail3 - s - targetM).coerceAtLeast(avail3 * 0.52f)
    val m = (avail3 - l - s).coerceAtLeast(s)

    val u = progress.coerceIn(0f, (itemCount - 1).toFloat())
    val slots = ArrayList<CarouselSlot>(4)

    when {
        u <= 1f -> {
            val t = u
            val w0 = lerp(l, s, t)
            val w1 = lerp(m, l, t)
            val w2 = (avail3 - w0 - w1).coerceAtLeast(1f)
            val x0 = startPadPx
            val x1 = x0 + w0 + spacingPx
            val x2 = x1 + w1 + spacingPx
            slots.add(CarouselSlot(0, x0, w0))
            slots.add(CarouselSlot(1, x1, w1))
            slots.add(CarouselSlot(2, x2, w2))
        }
        u >= (itemCount - 2).toFloat() -> {
            val t = (u - (itemCount - 2).toFloat()).coerceIn(0f, 1f)
            val wPrev = lerp(l, m, t)
            val wLast = (avail3 - s - wPrev).coerceAtLeast(1f)
            val x0 = startPadPx
            val x1 = x0 + s + spacingPx
            val x2 = x1 + wPrev + spacingPx
            slots.add(CarouselSlot(itemCount - 3, x0, s))
            slots.add(CarouselSlot(itemCount - 2, x1, wPrev))
            slots.add(CarouselSlot(itemCount - 1, x2, wLast))
        }
        else -> {
            val k = floor(u).toInt().coerceIn(1, itemCount - 3)
            val t = (u - k.toFloat()).coerceIn(0f, 1f)
            val wLeave = lerp(s, 0f, t)
            val wCur = lerp(l, s, t)
            val wNext = lerp(m, l, t)
            val wEnter = lerp(0f, m, t)
            val gap01 = spacingPx * (1f - t)
            val gap12 = spacingPx
            val gap23 = spacingPx * t
            val x0 = startPadPx
            val x1 = x0 + wLeave + gap01
            val x2 = x1 + wCur + gap12
            val x3 = x2 + wNext + gap23
            if (wLeave > 0.5f) slots.add(CarouselSlot(k - 1, x0, wLeave))
            slots.add(CarouselSlot(k, x1, wCur))
            slots.add(CarouselSlot(k + 1, x2, wNext))
            if (wEnter > 0.5f) slots.add(CarouselSlot(k + 2, x3, wEnter))
        }
    }

    return slots to l
}

/**
 * Carrusel Multi-Browse ("Grande, Mediano, Chico") basado en layout real de Compose.
 *
 * A diferencia de `HorizontalMultiBrowseCarousel` de Material 3 (que mide todas las páginas a
 * `220.dp` y aplica `translationX` + `maskRect` únicamente en la capa de dibujo `GraphicsLayer`,
 * invisible para `LookaheadScope` / `SharedTransitionLayout`), este carrusel mide y posiciona
 * cada `Placeable` directamente en su ancho y coordenada X reales tanto en Lookahead como en
 * Layout normal. Así el container transform aterriza con precisión exacta de píxel sin moverse.
 */
@Composable
fun SoundlyMultiBrowseCarousel(
    state: SoundlyCarouselState,
    preferredItemWidth: Dp,
    modifier: Modifier = Modifier,
    itemSpacing: Dp = 10.dp,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable SoundlyCarouselItemScope.(index: Int) -> Unit,
) {
    val count = state.itemCount
    if (count <= 0) {
        Box(modifier = modifier)
        return
    }

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val transitionActive = isContainerTransitionActive()

    val startPadPx = with(density) { contentPadding.calculateStartPadding(layoutDirection).toPx() }
    val endPadPx = with(density) { contentPadding.calculateEndPadding(layoutDirection).toPx() }
    val topPadPx = with(density) { contentPadding.calculateTopPadding().toPx().roundToInt() }
    val bottomPadPx = with(density) { contentPadding.calculateBottomPadding().toPx().roundToInt() }
    val preferredWidthPx = with(density) { preferredItemWidth.toPx() }
    val spacingPx = with(density) { itemSpacing.toPx() }
    val minSmallPx = with(density) { 56.dp.toPx() }
    val maxSmallPx = with(density) { 78.dp.toPx() }
    val minMedPx = with(density) { 86.dp.toPx() }
    val velocityStepThresholdPx = with(density) { 360.dp.toPx() }

    state.stepPx = (preferredWidthPx * 0.82f).coerceAtLeast(120f)

    val flingBehavior = remember(state, velocityStepThresholdPx) {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                val itemCountNow = state.itemCount
                if (itemCountNow <= 1) return 0f
                val maxP = (itemCountNow - 1).toFloat()
                val cur = state.rawProgress.coerceIn(0f, maxP)
                // En horizontal scroll: swipe a la izquierda produce initialVelocity < 0 -> avanza índice
                val targetIndex = when {
                    initialVelocity < -velocityStepThresholdPx -> {
                        val extra = ((-initialVelocity) / (velocityStepThresholdPx * 3.2f)).toInt()
                        (floor(cur).toInt() + 1 + extra).coerceIn(0, itemCountNow - 1)
                    }
                    initialVelocity > velocityStepThresholdPx -> {
                        val extra = (initialVelocity / (velocityStepThresholdPx * 3.2f)).toInt()
                        (ceil(cur).toInt() - 1 - extra).coerceIn(0, itemCountNow - 1)
                    }
                    else -> cur.roundToInt().coerceIn(0, itemCountNow - 1)
                }

                val targetProgress = targetIndex.toFloat()
                var prevProgress = cur
                val initialProgressVelocity = -initialVelocity / state.stepPx
                AnimationState(
                    initialValue = cur,
                    initialVelocity = initialProgressVelocity,
                ).animateTo(
                    targetValue = targetProgress,
                    animationSpec = CAROUSEL_SNAP_SPRING,
                ) {
                    val deltaProgress = value - prevProgress
                    prevProgress = value
                    scrollBy(-deltaProgress * state.stepPx)
                }
                state.rawProgress = targetProgress
                return 0f
            }
        }
    }

    // Aislamiento de recomposición: solo recomponemos el conjunto de ítems cuando cambia
    // la ventana discreta o el índice focal, nunca por cada píxel de desplazamiento.
    val firstComposed by remember(state, count) {
        derivedStateOf { (floor(state.currentProgress).toInt() - 2).coerceAtLeast(0) }
    }
    val lastComposed by remember(state, count) {
        derivedStateOf { (ceil(state.currentProgress).toInt() + 3).coerceAtMost(count - 1) }
    }
    val focalIndex by remember(state, count) {
        derivedStateOf { state.currentProgress.roundToInt().coerceIn(0, count - 1) }
    }

    Layout(
        content = {
            for (index in firstComposed..lastComposed) {
                key(index) {
                    val scope: SoundlyCarouselItemScope = if (index == focalIndex) {
                        ExpandedCarouselScope
                    } else {
                        CollapsedCarouselScope
                    }
                    Box(modifier = Modifier.layoutId(index)) {
                        scope.content(index)
                    }
                }
            }
        },
        modifier = modifier
            .clipToBounds()
            .scrollable(
                state = state.scrollableState,
                orientation = Orientation.Horizontal,
                enabled = !transitionActive && count > 1,
                flingBehavior = flingBehavior,
                reverseDirection = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl,
            ),
    ) { measurables, constraints ->
        val viewportWidth = constraints.maxWidth
        val viewportHeight = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            constraints.minHeight
        }
        val itemHeight = (viewportHeight - topPadPx - bottomPadPx).coerceAtLeast(0)
        val contentWidthPx = (viewportWidth - startPadPx - endPadPx).coerceAtLeast(1f)

        val (slots, _) = computeMultiBrowseSlots(
            itemCount = count,
            progress = state.currentProgress,
            startPadPx = startPadPx,
            contentWidthPx = contentWidthPx,
            preferredWidthPx = preferredWidthPx,
            spacingPx = spacingPx,
            minSmallPx = minSmallPx,
            maxSmallPx = maxSmallPx,
            minMedPx = minMedPx,
        )

        val placed = ArrayList<Pair<androidx.compose.ui.layout.Placeable, Int>>(slots.size)
        for (measurable in measurables) {
            val idx = measurable.layoutId as? Int ?: continue
            var matchedSlot: CarouselSlot? = null
            for (i in 0 until slots.size) {
                val s = slots[i]
                if (s.index == idx) {
                    matchedSlot = s
                    break
                }
            }
            val slot = matchedSlot ?: continue
            val wPx = slot.widthPx.roundToInt().coerceAtLeast(1)
            val placeable = measurable.measure(
                Constraints.fixed(wPx, itemHeight)
            )
            placed.add(placeable to slot.xPx.roundToInt())
        }

        layout(viewportWidth, viewportHeight) {
            for ((placeable, xPx) in placed) {
                placeable.placeRelative(xPx, topPadPx)
            }
        }
    }
}
