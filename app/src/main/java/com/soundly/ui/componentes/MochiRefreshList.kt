package com.soundly.ui.componentes

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import ui.feice.mochi.effect.mask.mochiScrollEdgeBlur
import ui.feice.mochi.basic.MochiProgressDefaults
import ui.feice.mochi.basic.MochiRefreshIndicator
import ui.feice.mochi.basic.mochiRefreshHold
import ui.feice.mochi.basic.rememberMochiRefreshState
import ui.feice.mochi.effect.overscroll.MochiScrollDefaults
import ui.feice.mochi.effect.overscroll.rememberMochiOverscrollEffect
import com.soundly.ui.theme.SoundlyGlassScrollEffect

private const val MochiBounceFillKey = "soundly_mochi_bounce_fill"

/** Especificaciones compartidas para que ítems, shimmers y tarjetas aparezcan y se reordenen sin saltos secos. */
object SoundlyListMotionDefaults {
    val itemFadeInSpec: FiniteAnimationSpec<Float> = tween(
        durationMillis = 280,
        easing = FastOutSlowInEasing,
    )
    val itemFadeOutSpec: FiniteAnimationSpec<Float> = tween(
        durationMillis = 200,
        easing = FastOutSlowInEasing,
    )
    val itemPlacementSpec: FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )
}

/** Aplica transición suave de aparición, salida y reordenamiento dentro de un LazyColumn / LazyRow. */
fun LazyItemScope.soundlyAnimateItem(
    modifier: Modifier = Modifier,
): Modifier = modifier.animateItem(
    fadeInSpec = SoundlyListMotionDefaults.itemFadeInSpec,
    placementSpec = SoundlyListMotionDefaults.itemPlacementSpec,
    fadeOutSpec = SoundlyListMotionDefaults.itemFadeOutSpec,
)

/**
 * Contenedor `LazyColumn` con pull-to-refresh oficial de Mochi ([MochiRefreshIndicator] +
 * [rememberMochiOverscrollEffect] + [mochiRefreshHold]).
 *
 * Incluye un espaciador dinámico al final ([MochiBounceFillKey]) siguiendo el patrón de
 * `MochiLargeTitleScaffold` para que listas cortas o vacías también permitan estirar hacia abajo
 * y activar la recarga sin requerir contenido largo.
 */
@Composable
fun MochiRefreshLazyColumn(
    onRefresh: (suspend () -> Unit)?,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    userScrollEnabled: Boolean = true,
    scrollEdgeBlurTop: Dp = Dp.Unspecified,
    scrollEdgeBlurAlpha: () -> Float = { 1f },
    indicatorModifier: Modifier = Modifier,
    indicatorColor: Color = MochiProgressDefaults.activityColor(),
    overlayContent: @Composable BoxScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val overscroll = rememberMochiOverscrollEffect()
    SoundlyGlassScrollEffect(listState)
    val flingBehavior = MochiScrollDefaults.flingBehavior()
    val refreshState = rememberMochiRefreshState(
        overscroll = overscroll,
        listState = listState,
        onRefresh = onRefresh,
    )
    val density = LocalDensity.current

    // Garantiza al menos +1px de recorrido vertical cuando el contenido no llena el viewport,
    // sin alterar el tamaño cuando la lista ya desborda ni crear retroalimentación al desplazarse.
    // Leer firstVisibleItemIndex antes de layoutInfo evita suscribir este derivedStateOf a cada
    // píxel de scroll una vez que el usuario supera el primer ítem.
    val bounceFillPx by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) return@derivedStateOf 0
            val info = listState.layoutInfo
            val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(0)
            if (viewportHeight == 0) return@derivedStateOf 0

            val visible = info.visibleItemsInfo
            val firstVisible = visible.firstOrNull()
            if (firstVisible != null && firstVisible.index > 0) return@derivedStateOf 0

            val lastReal = visible.lastOrNull { it.key != MochiBounceFillKey }
            if (lastReal == null) {
                val emptyFill = info.viewportEndOffset - info.afterContentPadding + 1
                return@derivedStateOf emptyFill.coerceAtLeast(1)
            }
            if (lastReal.index < info.totalItemsCount - 2) return@derivedStateOf 0

            val unScrolledLastEnd = lastReal.offset + lastReal.size + listState.firstVisibleItemScrollOffset
            (info.viewportEndOffset - info.afterContentPadding - unScrolledLastEnd + 1)
                .coerceAtLeast(0)
        }
    }

    Box(modifier = modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (scrollEdgeBlurTop != Dp.Unspecified) {
                        Modifier.mochiScrollEdgeBlur(
                            top = scrollEdgeBlurTop,
                            alpha = scrollEdgeBlurAlpha,
                        )
                    } else {
                        Modifier
                    }
                )
                .mochiRefreshHold(refreshState),
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            flingBehavior = flingBehavior,
            overscrollEffect = overscroll,
            userScrollEnabled = userScrollEnabled,
        ) {
            content()

            item(key = MochiBounceFillKey, contentType = MochiBounceFillKey) {
                val fillHeightDp = with(density) { bounceFillPx.toDp() }
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(fillHeightDp),
                )
            }
        }

        overlayContent()

        MochiRefreshIndicator(
            state = refreshState,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(2f)
                .then(indicatorModifier),
            color = indicatorColor,
        )
    }
}

/** Controla qué elementos ya completaron su animación de entrada dentro de un mismo [scopeKey] para evitar parpadeos al hacer scroll. */
class SoundlyRevealTracker {
    private val seenKeys = HashSet<String>()

    fun markAndShouldAnimate(key: String): Boolean = seenKeys.add(key)
}

@Composable
fun rememberSoundlyRevealTracker(scopeKey: Any?): SoundlyRevealTracker =
    remember(scopeKey) { SoundlyRevealTracker() }

/**
 * Envuelve un ítem de lista o cuadrícula para que entre suavemente en cascada (fade + slide vertical + escala)
 * la primera vez que se muestra en pantalla sin aparecer de golpe.
 */
@Composable
fun SoundlyStaggeredReveal(
    index: Int,
    itemKey: String,
    tracker: SoundlyRevealTracker? = null,
    modifier: Modifier = Modifier,
    staggerStepMs: Int = 32,
    maxStaggerIndex: Int = 7,
    slideOffsetDp: Dp = 14.dp,
    content: @Composable () -> Unit,
) {
    val shouldAnimate = remember(tracker, itemKey) {
        tracker?.markAndShouldAnimate(itemKey) ?: true
    }
    val progress = remember(tracker, itemKey) { Animatable(if (shouldAnimate) 0f else 1f) }
    val slideOffsetPx = with(LocalDensity.current) { slideOffsetDp.toPx() }

    LaunchedEffect(tracker, itemKey, shouldAnimate) {
        if (shouldAnimate && progress.value < 1f) {
            val stepDelay = index.coerceIn(0, maxStaggerIndex) * staggerStepMs.toLong()
            if (stepDelay > 0L) delay(stepDelay)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
            )
        }
    }

    Box(
        modifier = modifier.graphicsLayer {
            val p = progress.value
            alpha = p
            translationY = (1f - p) * slideOffsetPx
            val s = 0.975f + (0.025f * p)
            scaleX = s
            scaleY = s
        },
    ) {
        content()
    }
}
