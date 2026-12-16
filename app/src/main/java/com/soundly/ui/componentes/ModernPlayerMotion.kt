package com.soundly.ui.componentes

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.soundly.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val PressScaleSpring = spring<Float>(dampingRatio = 0.65f, stiffness = 900f)
private val PlayPauseReturnSpring = spring<Float>(dampingRatio = 0.62f, stiffness = 320f)
private val SkipConveyorEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val PLAY_PAUSE_CROSSFADE_MS = 260
private const val PLAY_PAUSE_DIP_MS = 85
private const val PLAY_PAUSE_DIP_SCALE = 0.42f
private const val SKIP_CONVEYOR_MS = 520

/**
 * Círculo de feedback al pulsar botones de transporte del reproductor.
 */
internal fun Modifier.playerPressCircle(
    pressed: Boolean,
    color: Color = Color.White,
    diameter: Dp = 60.dp,
    alpha: Float = 0.11f,
    pressDownMs: Int = 90,
    pressUpMs: Int = 200,
): Modifier = composed {
    val progress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (pressed) pressDownMs else pressUpMs,
            easing = FastOutSlowInEasing,
        ),
        label = "playerPressCircle",
    )
    drawBehind {
        if (progress > 0.001f) {
            drawCircle(
                color = color.copy(alpha = alpha * progress),
                radius = (diameter.toPx() / 2f) * (0.82f + 0.18f * progress),
            )
        }
    }
}

/**
 * Transición orgánica entre Play y Pausa replicada de BitChord: caída breve de escala,
 * desenfoque óptico transitorio en el cruce y regreso elástico con muelle.
 */
@Composable
internal fun ExpandedPlayPauseMotion(
    playing: Boolean,
    color: Color,
    iconSize: Dp,
    pressed: Boolean,
    playDescription: String,
    pauseDescription: String,
    modifier: Modifier = Modifier,
) {
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = PressScaleSpring,
        label = "playPausePress",
    )
    val transition = remember { Animatable(if (playing) 1f else 0f) }
    val dipScale = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }

    LaunchedEffect(playing) {
        val target = if (playing) 1f else 0f
        if (!initialized) {
            initialized = true
            transition.snapTo(target)
            dipScale.snapTo(1f)
        } else {
            coroutineScope {
                launch {
                    transition.animateTo(
                        targetValue = target,
                        animationSpec = tween(PLAY_PAUSE_CROSSFADE_MS, easing = FastOutSlowInEasing),
                    )
                }
                launch {
                    dipScale.animateTo(
                        targetValue = PLAY_PAUSE_DIP_SCALE,
                        animationSpec = tween(PLAY_PAUSE_DIP_MS, easing = FastOutSlowInEasing),
                    )
                    dipScale.animateTo(
                        targetValue = 1f,
                        animationSpec = PlayPauseReturnSpring,
                    )
                }
            }
        }
    }

    val density = LocalDensity.current
    val maxBlurPx = with(density) { 6.5.dp.toPx() }
    val playPainter = painterResource(R.drawable.ic_player_play)
    val pausePainter = painterResource(R.drawable.ic_player_pause)

    Box(
        modifier = modifier
            .size(iconSize)
            .graphicsLayer {
                val combined = pressScale * dipScale.value
                scaleX = combined
                scaleY = combined
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val mid = sin(PI * transition.value).toFloat().coerceIn(0f, 1f)
                    val blurPx = mid * maxBlurPx
                    renderEffect = if (blurPx > 0.5f) {
                        BlurEffect(blurPx, blurPx, TileMode.Decal)
                    } else {
                        null
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val p = smootherStep(transition.value)
        val playAlpha = 1f - p
        val pauseAlpha = p
        if (playAlpha > 0.01f) {
            Icon(
                painter = playPainter,
                contentDescription = if (!playing) playDescription else null,
                tint = color,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = playAlpha },
            )
        }
        if (pauseAlpha > 0.01f) {
            Icon(
                painter = pausePainter,
                contentDescription = if (playing) pauseDescription else null,
                tint = color,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = pauseAlpha },
            )
        }
    }
}

private data class SkipGlyphSplit(
    val viewportWidth: Float,
    val viewportHeight: Float,
    val trailingPath: Path,
    val leadingPath: Path,
    val trailingPivotX: Float,
    val trailingPivotY: Float,
    val leadingPivotX: Float,
    val leadingPivotY: Float,
)

private fun extractSkipGlyphSplit(vector: ImageVector): SkipGlyphSplit? {
    fun collectPaths(group: VectorGroup, out: MutableList<VectorPath>) {
        for (i in 0 until group.size) {
            when (val child = group[i]) {
                is VectorPath -> out.add(child)
                is VectorGroup -> collectPaths(child, out)
            }
        }
    }
    val vectorPaths = mutableListOf<VectorPath>()
    collectPaths(vector.root, vectorPaths)
    val nodes = vectorPaths.firstOrNull()?.pathData ?: return null

    val subpaths = mutableListOf<MutableList<PathNode>>()
    for (node in nodes) {
        if (node is PathNode.MoveTo) {
            subpaths.add(mutableListOf(node))
        } else if (subpaths.isNotEmpty()) {
            subpaths.last().add(node)
        }
    }
    if (subpaths.size != 2) return null

    val trailing = subpaths[0].toPath()
    val leading = subpaths[1].toPath()
    val trailingBounds = trailing.getBounds()
    val leadingBounds = leading.getBounds()
    return SkipGlyphSplit(
        viewportWidth = vector.viewportWidth,
        viewportHeight = vector.viewportHeight,
        trailingPath = trailing,
        leadingPath = leading,
        trailingPivotX = trailingBounds.center.x,
        trailingPivotY = trailingBounds.center.y,
        leadingPivotX = leadingBounds.center.x,
        leadingPivotY = leadingBounds.center.y,
    )
}

/**
 * Animación tipo cinta transportadora de doble flecha para Siguiente / Anterior:
 * el triángulo frontal se recoge hacia adelante, el trasero avanza ocupando su lugar
 * y un tercer triángulo nace desde atrás.
 */
@Composable
internal fun PlayerSkipMotion(
    forward: Boolean,
    trigger: Int,
    color: Color,
    iconSize: Dp,
    pressed: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = PressScaleSpring,
        label = "skipPress",
    )
    val resId = if (forward) R.drawable.ic_player_next else R.drawable.ic_player_previous
    val vector = ImageVector.vectorResource(resId)
    val split = remember(resId, vector) { extractSkipGlyphSplit(vector) }

    val conveyor = remember { Animatable(0f) }
    var lastTrigger by remember { mutableIntStateOf(trigger) }
    LaunchedEffect(trigger) {
        if (trigger != lastTrigger) {
            lastTrigger = trigger
            conveyor.snapTo(0f)
            conveyor.animateTo(
                targetValue = 1f,
                animationSpec = tween(SKIP_CONVEYOR_MS, easing = SkipConveyorEasing),
            )
            conveyor.snapTo(0f)
        }
    }

    if (split == null) {
        Icon(
            painter = painterResource(resId),
            contentDescription = contentDescription,
            tint = color,
            modifier = modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
        )
        return
    }

    val painter = painterResource(resId)
    @Suppress("UNUSED_VARIABLE")
    val unusedPainter = painter
    Canvas(
        modifier = modifier
            .size(iconSize)
            .semantics { this.contentDescription = contentDescription }
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
    ) {
        val sx = size.width / split.viewportWidth
        val sy = size.height / split.viewportHeight
        val p = conveyor.value
        if (p <= 0.001f || p >= 0.999f) {
            withTransform({ scale(sx, sy, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
                drawPath(split.trailingPath, color = color)
                drawPath(split.leadingPath, color = color)
            }
            return@Canvas
        }

        val stepX = split.leadingPivotX - split.trailingPivotX
        val smooth = smootherStep(p)

        withTransform({ scale(sx, sy, pivot = androidx.compose.ui.geometry.Offset.Zero) }) {
            // 1. Triángulo entrante desde la cola (crece 0 -> 1 en el hueco trasero)
            val enterScale = smooth
            val enterAlpha = smooth
            if (enterAlpha > 0.01f) {
                withTransform({
                    translate(left = -stepX * 0.16f * (1f - smooth))
                    scale(
                        scaleX = enterScale,
                        scaleY = enterScale,
                        pivot = androidx.compose.ui.geometry.Offset(split.trailingPivotX, split.trailingPivotY),
                    )
                }) {
                    drawPath(split.trailingPath, color = color.copy(alpha = color.alpha * enterAlpha))
                }
            }

            // 2. Triángulo trasero original avanzando hasta ocupar la posición frontal
            withTransform({
                translate(left = stepX * smooth)
            }) {
                drawPath(split.trailingPath, color = color)
            }

            // 3. Triángulo frontal saliente (se desliza un poco adelante y se contrae a 0)
            val exitScale = (1f - smooth).coerceAtLeast(0.01f)
            val exitAlpha = 1f - smooth
            if (exitAlpha > 0.01f) {
                withTransform({
                    translate(left = stepX * 0.28f * smooth)
                    scale(
                        scaleX = exitScale,
                        scaleY = exitScale,
                        pivot = androidx.compose.ui.geometry.Offset(split.leadingPivotX, split.leadingPivotY),
                    )
                }) {
                    drawPath(split.leadingPath, color = color.copy(alpha = color.alpha * exitAlpha))
                }
            }
        }
    }
}

/**
 * Deslizador horizontal interactivo para título y créditos durante el gesto de salto de pista
 * o al pulsar Siguiente/Anterior, siguiendo el dedo en tiempo real sin recomponer por píxel.
 */
@Composable
internal fun <T> SlidingSongInfo(
    targetState: T,
    skipDirection: Int,
    dragProgressProvider: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = targetState,
        transitionSpec = {
            val dir = if (skipDirection >= 0) 1 else -1
            val spec = tween<IntOffset>(durationMillis = 360, easing = FastOutSlowInEasing)
            val fadeSpec = tween<Float>(durationMillis = 280, easing = FastOutSlowInEasing)
            ContentTransform(
                targetContentEnter = slideInHorizontally(spec) { width -> (width * 0.34f * dir).roundToInt() } +
                    fadeIn(fadeSpec),
                initialContentExit = slideOutHorizontally(spec) { width -> (-width * 0.34f * dir).roundToInt() } +
                    fadeOut(tween(200)),
                sizeTransform = SizeTransform(clip = false),
            )
        },
        modifier = modifier.graphicsLayer {
            val d = dragProgressProvider().coerceIn(-1f, 1f)
            if (kotlin.math.abs(d) > 0.002f) {
                translationX = d * size.width * 0.42f
                alpha = (1f - kotlin.math.abs(d) * 0.72f).coerceIn(0f, 1f)
            }
        },
        label = "slidingSongInfo",
    ) { state ->
        content(state)
    }
}
