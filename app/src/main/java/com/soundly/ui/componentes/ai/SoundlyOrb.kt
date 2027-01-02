package com.soundly.ui.componentes.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.ui.componentes.LocalPlayerAwake
import com.soundly.ui.componentes.awaitAmbientFrame
import com.soundly.ui.componentes.awaitPlayerAwake
import ui.feice.mochi.anim.mochiReduceMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/** El azul de Soundly. Es siempre el mismo, sea cual sea el color de la carátula o del tema. */
internal val SoundlyBlue = Color(0xFF3A8CFF)
internal val SoundlyNight = Color(0xFF081230)
private val Cobalt = Color(0xFF1C4EE8)
internal val SoundlySky = Color(0xFF8EC9FF)
private val Ice = Color(0xFFE2F3FF)

/** Qué está haciendo Soundly: de ello depende cómo se mueve su círculo. */
internal enum class OrbMood { REST, THINKING, SPEAKING }

/**
 * La cara de Soundly: un aro de cinta azul que se dobla por un lado y, al doblarse, gira y enseña su revés claro. Se
 * dobla con cada palabra al hablar, rueda mientras busca música y en reposo no gasta ni un fotograma.
 *
 * [words] dice cuántas palabras lleva dichas, para doblarse justo con cada una; si es negativo habla a su aire.
 * [frameMs] limita los fotogramas donde redibujar sale caro (ver `rememberAmbientClock`).
 */
@Composable
internal fun SoundlyOrb(
    size: Dp,
    mood: OrbMood,
    modifier: Modifier = Modifier,
    frameMs: Long = 0L,
    words: () -> Int = { OWN_PACE },
) {
    val pose = remember { OrbPose() }
    val sketch = remember { OrbSketch() }
    val frame = remember { mutableLongStateOf(0L) }
    val currentWords by rememberUpdatedState(words)
    val isStill = mochiReduceMotion()
    val awake = LocalPlayerAwake.current
    LaunchedEffect(mood, isStill, frameMs, awake) {
        if (isStill) {
            pose.reset()
            frame.longValue++
            return@LaunchedEffect
        }
        awaitPlayerAwake(awake)
        var last = withFrameMillis { it }
        var said = currentWords()
        while (mood != OrbMood.REST || !pose.isSettled) {
            val now = if (frameMs > 0L) awaitAmbientFrame(frameMs) else withFrameMillis { it }
            if (!awake()) {
                awaitPlayerAwake(awake)
                last = withFrameMillis { it }
                continue
            }
            val spoken = currentWords()
            if (spoken > said) pose.sayWord()
            said = spoken
            pose.advance(mood, (now - last) / 1000f, speaksAlone = spoken < 0)
            last = now
            frame.longValue = now
        }
    }
    Canvas(modifier.size(size)) {
        frame.longValue
        val side = size.toPx()
        with(sketch) { drawOrb(pose, holeFor(side), hasEchoes = hasEchoes(side)) }
    }
}

/** En pequeño la cinta va más ancha y sin estelas, para que se siga viendo. */
private fun DrawScope.holeFor(side: Float): Float = when {
    side < 24.dp.toPx() -> 0.58f
    side < 64.dp.toPx() -> 0.68f
    else -> 0.76f
}

private fun DrawScope.hasEchoes(side: Float): Boolean = side >= 40.dp.toPx()

/** El círculo quieto, a medio gesto de [mood]: así se ve en un widget, que no puede moverse. */
internal fun DrawScope.drawStillOrb(side: Float, mood: OrbMood) {
    val pose = OrbPose()
    if (mood != OrbMood.REST) repeat(if (mood == OrbMood.THINKING) 7 else 5) { pose.advance(mood, 0.1f, speaksAlone = true) }
    with(OrbSketch()) { drawOrb(pose, holeFor(side), hasEchoes(side), Size(side, side)) }
}

/** Cómo está doblado el aro. Lo mueve un muelle flojo al que cada palabra da un empujón. */
internal class OrbPose {
    /** Cuánto se enrolla el lado que más se mueve, en radianes por radio; a partir de π/2 enseña el revés. */
    var curl = REST_CURL
        private set

    /** Lo mismo para el lado contrario. */
    var tail = REST_TAIL
        private set

    /** Hacia dónde mira el doblez, en radianes. */
    var turn = REST_TURN
        private set

    private var curlSpeed = 0f
    private var tailSpeed = 0f
    private var turnSpeed = 0f
    private var turnGoal = REST_TURN
    private var spoken = 0
    private var untilNextWord = 0f

    val isSettled: Boolean
        get() = abs(curl - REST_CURL) + abs(tail - REST_TAIL) + abs(turn - turnGoal) < 0.01f &&
            abs(curlSpeed) + abs(tailSpeed) + abs(turnSpeed) < 0.05f

    fun reset() {
        curl = REST_CURL
        tail = REST_TAIL
        turn = REST_TURN
        turnGoal = REST_TURN
        curlSpeed = 0f
        tailSpeed = 0f
        turnSpeed = 0f
    }

    fun sayWord() {
        // Sin azar: cada palabra pesa y mira distinto, pero siempre en el mismo orden.
        val weight = 0.75f + 0.35f * abs(sin(spoken * 2.3f))
        curlSpeed += 42f * weight
        tailSpeed += (if (spoken % 3 == 1) 20f else 3f) * weight
        turnGoal = nearestTurn(REST_TURN + LOOKS[spoken % LOOKS.size])
        spoken++
    }

    fun advance(mood: OrbMood, seconds: Float, speaksAlone: Boolean) {
        // Tras una pausa larga se sigue donde se estaba, no se recupera lo perdido.
        var left = seconds.coerceIn(0f, MAX_JUMP_S)
        while (left > 0f) {
            val dt = minOf(left, STEP_S)
            step(mood, dt, speaksAlone)
            left -= dt
        }
    }

    private fun step(mood: OrbMood, dt: Float, speaksAlone: Boolean) {
        val curlGoal: Float
        val tailGoal: Float
        when (mood) {
            OrbMood.REST -> {
                curlGoal = REST_CURL
                tailGoal = REST_TAIL
                turnGoal = nearestTurn(REST_TURN)
            }
            OrbMood.THINKING -> {
                curlGoal = 2.7f
                tailGoal = 0.6f
                turnGoal += 3.2f * dt
            }
            OrbMood.SPEAKING -> {
                curlGoal = 1.15f
                tailGoal = 0.45f
                if (speaksAlone) {
                    untilNextWord -= dt
                    if (untilNextWord <= 0f) {
                        sayWord()
                        untilNextWord = PAUSES[spoken % PAUSES.size]
                    }
                }
            }
        }
        curlSpeed += ((curlGoal - curl) * 190f - curlSpeed * 13f) * dt
        tailSpeed += ((tailGoal - tail) * 120f - tailSpeed * 10f) * dt
        turnSpeed += ((turnGoal - turn) * 60f - turnSpeed * 11f) * dt
        curl = (curl + curlSpeed * dt).coerceIn(0.1f, 3.1f)
        tail = (tail + tailSpeed * dt).coerceIn(0f, 2.2f)
        turn += turnSpeed * dt
    }

    /** El mismo ángulo en la vuelta más cercana, para no desenrollar lo que haya rodado. */
    private fun nearestTurn(angle: Float): Float = angle + round((turn - angle) / FULL_TURN) * FULL_TURN

    companion object {
        const val REST_CURL = 2.65f
        const val REST_TAIL = 0.35f
        const val REST_TURN = -0.75f
        private const val FULL_TURN = 2f * PI.toFloat()
        private const val STEP_S = 1f / 120f
        private const val MAX_JUMP_S = 0.1f
        private val LOOKS = floatArrayOf(0f, 0.55f, -0.35f, 0.8f, -0.1f, 0.4f)
        private val PAUSES = floatArrayOf(0.24f, 0.31f, 0.22f, 0.38f, 0.27f, 0.5f)
    }
}

/** A qué distancia del centro la cinta queda de canto con esta curvatura; más allá enseña el revés. Infinita si no llega. */
internal fun edgeOn(curl: Float): Float = if (curl * (1f - FOLD_AT) > HALF_PI) FOLD_AT + HALF_PI / curl else Float.POSITIVE_INFINITY

/** Un borde de la cinta, el de fuera o el del hueco, enrollado alrededor de un cilindro a partir del doblez. */
internal class OrbRim {
    /** Distancia al doblez, visto de frente. */
    val x = FloatArray(POINTS)

    /** Medio ancho del aro en cada punto, algo mayor cuanto más se acerca a quien mira. */
    val y = FloatArray(POINTS)

    /** Inclinación en cada punto: más de π/2 es el revés. */
    val slope = FloatArray(POINTS)

    /** Recorre el círculo de radio [radius] entre las distancias al centro [from] y [to]. */
    fun trace(radius: Float, from: Float, to: Float, curl: Float) {
        val start = asin((from / radius).coerceAtMost(1f))
        val end = asin((to / radius).coerceAtMost(1f))
        for (i in 0 until POINTS) {
            val out = radius * sin(start + (end - start) * i / (POINTS - 1))
            // Hasta el doblez sigue plana.
            val angle = curl * (out - FOLD_AT).coerceAtLeast(0f)
            val isFlat = angle < 0.001f
            val lift = if (isFlat) 0f else (1f - cos(angle)) / curl
            x[i] = if (isFlat) out else FOLD_AT + sin(angle) / curl
            y[i] = sqrt(max(0f, radius * radius - out * out)) * (1f + DEPTH * lift)
            slope[i] = angle
        }
    }

    companion object {
        const val POINTS = 28
    }
}

/** Un lado del aro: hacia dónde cae y cuánto se enrolla. */
private class OrbSide(val side: Float) {
    val outer = OrbRim()
    val inner = OrbRim()
    var curl = 0f
        private set
    var edge = 0f
        private set

    /** Hasta dónde llega, visto de frente. */
    val reach: Float get() = if (edge < 1f) FOLD_AT + 1f / curl else FOLD_AT + if (curl < 0.001f) 1f - FOLD_AT else sin(curl * (1f - FOLD_AT)) / curl

    fun bend(curl: Float) {
        this.curl = curl
        edge = edgeOn(curl)
    }

    fun traceFront(hole: Float) {
        outer.trace(1f, 0f, minOf(1f, edge), curl)
        inner.trace(hole, 0f, minOf(hole, edge), curl)
    }

    fun traceBack(hole: Float) {
        outer.trace(1f, edge, 1f, curl)
        if (edge < hole) inner.trace(hole, edge, hole, curl)
    }
}

private class OrbSketch {
    private val near = OrbSide(1f)
    private val far = OrbSide(-1f)
    private val path = Path()
    private var isPenDown = false

    fun DrawScope.drawOrb(pose: OrbPose, hole: Float, hasEchoes: Boolean, size: Size = this.size) {
        near.bend(pose.curl)
        far.bend(pose.tail)
        val r = size.minDimension / 2f * FIT
        // Al doblarse se vacía un lado: se recoloca para que siga pareciendo centrado.
        val shift = (far.reach - near.reach) * 0.32f * r
        withTransform({
            translate(size.width / 2f, size.height / 2f)
            rotate(pose.turn * 180f / PI.toFloat(), Offset.Zero)
            translate(shift, 0f)
        }) {
            if (hasEchoes) {
                // Por dónde pasó la cinta antes de doblarse tanto.
                drawRing(r, hole, pose.curl + (OrbPose.REST_TAIL - pose.curl) * 0.62f, echo = 0.18f)
                drawRing(r, hole, pose.curl + (OrbPose.REST_TAIL - pose.curl) * 0.34f, echo = 0.34f)
            }
            drawRing(r, hole, pose.curl, echo = 0f)
        }
    }

    private fun DrawScope.drawRing(r: Float, hole: Float, curl: Float, echo: Float) {
        near.bend(curl)
        near.traceFront(hole)
        far.traceFront(hole)
        outlineFront(hole, r)
        if (echo > 0f) drawPath(path, SoundlyBlue, alpha = echo) else paintFront(r)
        for (side in arrayOf(near, far)) {
            if (side.edge >= 1f) continue
            side.traceBack(hole)
            outlineBack(side, hole, r)
            if (echo > 0f) drawPath(path, SoundlyBlue, alpha = echo) else paintBack(side, r)
        }
    }

    /** Lo que se ve por delante: el aro entero, o abierto por donde la cinta se da la vuelta. */
    private fun outlineFront(hole: Float, r: Float) {
        start()
        val isNearOpen = near.edge < hole
        val isFarOpen = far.edge < hole
        if (isNearOpen && isFarOpen) {
            for (half in HALVES) {
                along(near.outer, 1f, half, r, outwards = false)
                along(far.outer, -1f, half, r, outwards = true)
                along(far.inner, -1f, half, r, outwards = false)
                along(near.inner, 1f, half, r, outwards = true)
                close()
            }
            return
        }
        val from = if (isFarOpen) far else near
        val other = if (isFarOpen) near else far
        along(from.outer, from.side, -1f, r, outwards = false)
        along(other.outer, other.side, -1f, r, outwards = true)
        along(other.outer, other.side, 1f, r, outwards = false)
        along(from.outer, from.side, 1f, r, outwards = true)
        // Con hueco cerrado son dos contornos; abierto, uno solo que vuelve por dentro.
        if (!isNearOpen && !isFarOpen) close()
        along(from.inner, from.side, 1f, r, outwards = false)
        along(other.inner, other.side, 1f, r, outwards = true)
        along(other.inner, other.side, -1f, r, outwards = false)
        along(from.inner, from.side, -1f, r, outwards = true)
        close()
    }

    private fun outlineBack(side: OrbSide, hole: Float, r: Float) {
        start()
        along(side.outer, side.side, -1f, r, outwards = true)
        along(side.outer, side.side, 1f, r, outwards = false)
        if (side.edge < hole) {
            along(side.inner, side.side, 1f, r, outwards = true)
            along(side.inner, side.side, -1f, r, outwards = false)
        }
        close()
    }

    private fun DrawScope.paintFront(r: Float) {
        val last = OrbRim.POINTS - 1
        val start = -far.outer.x[last]
        val span = (near.outer.x[last] - start).coerceAtLeast(0.001f)
        val stops = Array(OrbRim.POINTS * 2) { i ->
            val isFar = i <= last
            val rim = if (isFar) far.outer else near.outer
            val at = if (isFar) last - i else i - last - 1
            val x = if (isFar) -rim.x[at] else rim.x[at]
            ((x - start) / span).coerceIn(0f, 1f) to frontColor(rim.slope[at])
        }
        drawPath(path, Brush.horizontalGradient(*stops, startX = start * r, endX = (start + span) * r))
        drawPath(
            path,
            Brush.verticalGradient(
                0f to SoundlySky.copy(alpha = 0.35f),
                0.35f to Cobalt.copy(alpha = 0.10f),
                1f to Cobalt.copy(alpha = 0.85f),
                startY = -r,
                endY = r,
            ),
        )
    }

    private fun DrawScope.paintBack(side: OrbSide, r: Float) {
        val rim = side.outer
        val first = rim.x[0]
        val tip = rim.x[OrbRim.POINTS - 1]
        if (abs(first - tip) < 0.001f) return
        val stops = Array(OrbRim.POINTS) { i ->
            ((rim.x[i] - first) / (tip - first)).coerceIn(0f, 1f) to lerp(SoundlySky, Ice, ((rim.slope[i] - HALF_PI) / 1.1f).coerceIn(0f, 1f))
        }
        drawPath(path, Brush.linearGradient(*stops, start = Offset(side.side * first * r, 0f), end = Offset(side.side * tip * r, 0f)))
    }

    /** La luz da de lleno a lo que empieza a levantarse y se pierde al ponerse de canto. */
    private fun frontColor(slope: Float): Color = if (slope < 0.9f) {
        lerp(SoundlyBlue, SoundlySky, (slope / 0.9f * 0.55f).coerceAtLeast(0f))
    } else {
        lerp(lerp(SoundlyBlue, SoundlySky, 0.55f), Cobalt, ((slope - 0.9f) / 0.67f).coerceIn(0f, 1f))
    }

    private fun start() {
        path.rewind()
        path.fillType = PathFillType.EvenOdd
        isPenDown = false
    }

    private fun close() {
        path.close()
        isPenDown = false
    }

    private fun along(rim: OrbRim, side: Float, half: Float, r: Float, outwards: Boolean) {
        for (k in 0 until OrbRim.POINTS) {
            val i = if (outwards) k else OrbRim.POINTS - 1 - k
            val px = side * rim.x[i] * r
            val py = half * rim.y[i] * r
            if (isPenDown) path.lineTo(px, py) else path.moveTo(px, py)
            isPenDown = true
        }
    }

    private companion object {
        /** Lo que se acerca a quien mira se ve mayor: con esto nada se sale de su sitio. */
        const val FIT = 0.92f
        val HALVES = floatArrayOf(-1f, 1f)
    }
}

private const val OWN_PACE = -1
private const val HALF_PI = PI.toFloat() / 2f
private const val FOLD_AT = 0.08f
private const val DEPTH = 0.20f
