package com.soundly.ui.componentes.Lyrics_fullscreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import com.soundly.ui.componentes.LocalPlayerAwake
import com.soundly.ui.componentes.awaitPlayerAwake
import kotlin.math.abs

/**
 * El cabezal de lectura de las letras: un reloj que corre con sus propios
 * fotogramas y al que el reproductor *dirige* en vez de fijar.
 *
 * Port de `LyricClock.kt` de BitChord. El reproductor sólo dice dónde va la
 * canción un par de veces por segundo; las letras tienen que moverse a la
 * velocidad de la pantalla. Este reloj avanza solo cada fotograma y va cerrando
 * la distancia con la última lectura del reproductor, así que el barrido corre
 * suave aunque las lecturas lleguen a saltos.
 */
internal class LyricClock(startMs: Long) {
    /** Dónde se dibujan las letras, en milisegundos de la canción. */
    var displayedMs: Double = startMs.toDouble()
        private set

    private var lastNowMs = Double.NaN

    // La lectura nueva más reciente, para distinguirla de la misma otra vez.
    private var lastReportMs = Long.MIN_VALUE
    private var lastSampledAtMs = Double.NaN

    /** Cuándo se vio la reproducción parada por última vez; una lectura anterior se tomó quieta. */
    private var heldAtMs = Double.NEGATIVE_INFINITY

    private var lastDiscontinuity: Long? = null
    private var jumpPending = false

    // La lectura nueva que se cree: dónde estaba la canción, y cuándo.
    private var anchorAtMs = Double.NaN
    private var anchorMs = 0.0

    /** La velocidad de reproducción, aprendida de cuánto avanza la canción entre lecturas. */
    private var rate = 1.0

    // Lecturas creídas desde el último salto, de la más vieja a la más nueva: sobre
    // ellas se mide la velocidad. Ver [learnRate].
    private val historyAt = DoubleArray(HISTORY)
    private val historyMs = DoubleArray(HISTORY)
    private var historySize = 0

    /** Si la velocidad se ha medido sobre un tramo lo bastante largo como para creerla. */
    private var rateSettled = false

    // Una lectura que no concordaba con el ancla, guardada hasta que la siguiente
    // diga si la canción se movió de verdad o la lectura estaba mal.
    private var suspectAtMs = Double.NaN
    private var suspectMs = 0L
    private var rejections = 0

    private var glideStartMs = Double.NaN
    private var glideOffsetMs = 0.0

    /**
     * Olvida el tramo recorrido: los fotogramas dejaron de llegar —la
     * reproducción se paró, o la pantalla se abandonó— y el siguiente [frame]
     * empieza uno nuevo.
     */
    fun restart() {
        lastNowMs = Double.NaN
        jumpPending = false
        glideStartMs = Double.NaN
        clearSuspect()
    }

    /**
     * La reproducción no se mueve: las letras se asientan en [positionMs] de
     * plano. Se llama otra vez por cada lectura que llega estando parada, que es
     * como un salto hecho en pausa mueve igual las palabras.
     */
    fun hold(positionMs: Long, nowMs: Double) {
        restart()
        displayedMs = positionMs.toDouble()
        heldAtMs = nowMs
    }

    /**
     * Avanza al fotograma en [nowMs] y devuelve dónde deberían dibujarse las
     * letras.
     *
     * [reportedMs] es la última lectura del reproductor y [sampledAtMs] cuándo se
     * tomó, o NaN cuando nadie lo dijo: entonces se fecha con el primer fotograma
     * que la ve, que es lo mejor que se puede hacer. [discontinuity] es cualquier
     * valor que cambie cuando el cabezal salta a propósito; sólo importa que cambie.
     */
    fun frame(nowMs: Double, reportedMs: Long, sampledAtMs: Double, discontinuity: Long): Long {
        val firstOfRun = lastNowMs.isNaN()
        if (discontinuity != lastDiscontinuity) {
            if (lastDiscontinuity != null && !firstOfRun) jumpPending = true
            lastDiscontinuity = discontinuity
        }
        val isNew = reportedMs != lastReportMs ||
            (!sampledAtMs.isNaN() && sampledAtMs != lastSampledAtMs)
        lastReportMs = reportedMs
        lastSampledAtMs = sampledAtMs

        if (firstOfRun) {
            lastNowMs = nowMs
            // Tomada con la reproducción quieta —la última lectura antes de una
            // pausa, o una hecha durante ella—, es donde la canción sigue ahora,
            // por mucho que haya pasado. Tomada sonando, la canción ha avanzado
            // desde entonces justo lo que hace que se tomara.
            val takenAt = when {
                sampledAtMs.isNaN() || sampledAtMs <= heldAtMs -> nowMs
                else -> minOf(sampledAtMs, nowMs)
            }
            anchor(takenAt, reportedMs)
            displayedMs = targetAt(nowMs)
            return displayedMs.toLong()
        }

        // Arrastrado hasta este fotograma con lo que se sabía antes de él, y sólo
        // entonces corregido por lo nuevo: un salto metido primero avanzaría un
        // fotograma más y se contaría dos veces.
        val dt = (nowMs - lastNowMs).coerceAtLeast(0.0)
        lastNowMs = nowMs
        advance(nowMs, dt)

        if (isNew) {
            // Un sello del futuro es un reloj de fotogramas que va un pelo por
            // detrás de la lectura; uno de antes del ancla está fuera de orden y
            // no dice nada que el ancla no diga.
            val takenAt = if (sampledAtMs.isNaN()) nowMs else minOf(sampledAtMs, nowMs)
            if (takenAt >= anchorAtMs || jumpPending) take(nowMs, takenAt, reportedMs)
        }
        return displayedMs.toLong()
    }

    /** Mete una lectura nueva dentro — o la retiene, si no concuerda con la canción hasta ahora. */
    private fun take(nowMs: Double, takenAt: Double, reportedMs: Long) {
        if (jumpPending) {
            // La lectura con la que se anunció el salto: dónde aterrizó la canción.
            jumpPending = false
            clearSuspect()
            anchor(takenAt, reportedMs)
            jumpTo(nowMs)
            return
        }
        val elapsed = takenAt - anchorAtMs
        if (abs(reportedMs - (anchorMs + elapsed * rate)) <= tolerance(elapsed)) {
            clearSuspect()
            anchor(takenAt, reportedMs, continues = true)
            return
        }
        // Fuera de sitio y sin nada anunciado. Una lectura así es una lectura
        // mala; una segunda que concuerde con ella es la canción en otro lugar.
        // Y una ristra de ellas, concuerden como concuerden, significa que la
        // imagen hasta ahora es lo que está mal — se toma en vez de rechazarla
        // para siempre, que es un reloj que ha dejado de escuchar.
        val sinceSuspect = takenAt - suspectAtMs
        val agrees = !suspectAtMs.isNaN() && sinceSuspect >= 0 &&
            abs(reportedMs - (suspectMs + sinceSuspect * rate)) <= tolerance(sinceSuspect)
        rejections++
        if (agrees) {
            // Las dos concuerdan entre sí, así que entre las dos son el comienzo
            // del nuevo tramo de la canción — y su primera medida de velocidad.
            val firstAt = suspectAtMs
            val first = suspectMs
            clearSuspect()
            anchor(firstAt, first)
            anchor(takenAt, reportedMs, continues = true)
        } else if (rejections > MAX_REJECTIONS) {
            clearSuspect()
            anchor(takenAt, reportedMs)
            // Desde aquí [advance] cierra la distancia: por delante de las
            // palabras se desliza hacia delante; por detrás frena — sin ir nunca
            // hacia atrás.
        } else {
            suspectAtMs = takenAt
            suspectMs = reportedMs
        }
    }

    /**
     * Cuánto puede desviarse una lectura [elapsedMs] después de la última antes
     * de que se dude de ella: un margen fijo para el propio ruido del
     * reproductor, y un poco más cuanto mayor es el hueco, por una velocidad aún
     * no aprendida del todo.
     */
    private fun tolerance(elapsedMs: Double): Double =
        OUTLIER_MS + abs(elapsedMs) * if (rateSettled) RATE_SLACK else UNSETTLED_RATE_SLACK

    /**
     * Cree una lectura. [continues] dice que sigue a la anterior —la canción no
     * ha saltado entre las dos—, así que las dos sirven para medir la velocidad.
     */
    private fun anchor(atMs: Double, positionMs: Long, continues: Boolean = false) {
        anchorAtMs = atMs
        anchorMs = positionMs.toDouble()
        if (!continues) historySize = 0
        if (historySize == HISTORY) {
            historyAt.copyInto(historyAt, 0, 1, HISTORY)
            historyMs.copyInto(historyMs, 0, 1, HISTORY)
            historySize--
        }
        historyAt[historySize] = atMs
        historyMs[historySize] = anchorMs
        historySize++
        learnRate()
    }

    /**
     * La velocidad, medida de la lectura más vieja dentro de [RATE_WINDOW_MS] a
     * la más nueva. Medida entre vecinas a medio segundo, unos pocos
     * milisegundos del propio temblor del reproductor eran unos pocos por ciento
     * de velocidad, y suavizar eso tardaba tanto que una canción a 1,5x se había
     * ido un tercio de segundo antes de que el reloj estuviera de acuerdo.
     * Medida a lo largo de segundos, el mismo temblor es una fracción de un por
     * ciento; y una velocidad que cambia de verdad —Automix suavizando un
     * tempo— se sigue igualmente dentro de la ventana.
     */
    private fun learnRate() {
        val newest = historySize - 1
        if (newest < 1) return
        var oldest = 0
        while (oldest < newest && historyAt[newest] - historyAt[oldest] > RATE_WINDOW_MS) oldest++
        val span = historyAt[newest] - historyAt[oldest]
        if (span >= MIN_RATE_SPAN_MS) {
            rate = ((historyMs[newest] - historyMs[oldest]) / span).coerceIn(MIN_RATE, MAX_RATE)
            rateSettled = true
            return
        }
        // Todavía no hay tramo suficiente: un paso tosco desde las dos últimas,
        // para que el primer segundo de una canción a 1,5x no se pase creyendo
        // que va a 1x.
        val pairSpan = historyAt[newest] - historyAt[newest - 1]
        if (!rateSettled && pairSpan >= MIN_PAIR_SPAN_MS) {
            val measured = ((historyMs[newest] - historyMs[newest - 1]) / pairSpan)
                .coerceIn(MIN_RATE, MAX_RATE)
            rate += (measured - rate) * PAIR_LEARNING
        }
    }

    private fun clearSuspect() {
        suspectAtMs = Double.NaN
        rejections = 0
    }

    private fun advance(nowMs: Double, dt: Double) {
        val target = targetAt(nowMs)
        // Cuánto mueven las palabras este fotograma por sí solas, y a cuánto
        // quedan de la canción.
        val step = dt * rate
        val error = target - (displayedMs + step)
        when {
            !glideStartMs.isNaN() -> {
                val progress = (nowMs - glideStartMs) / GLIDE_MS
                if (progress >= 1.0) {
                    displayedMs = target
                    glideStartMs = Double.NaN
                } else {
                    // El desfase se apaga mientras el objetivo sigue moviéndose,
                    // así el deslizamiento aterriza en un cabezal que aún corre.
                    displayedMs = target + glideOffsetMs * (1.0 - smoothstep(progress))
                }
            }
            // Confirmado, sin anunciar y lejos: la canción está en otro sitio
            // entero y no hay frenada que llegue hasta allí.
            error <= -LOST_MS || error >= LOST_MS -> displayedMs = target
            error >= GLIDE_FROM_MS -> {
                startGlide(nowMs - dt, displayedMs - (target - step))
                displayedMs = target + glideOffsetMs * (1.0 - smoothstep(dt / GLIDE_MS))
            }
            else -> {
                // Por detrás corre rápido, por delante corre lento — y lo lento
                // tiene un suelo bien por encima de cero, así las palabras nunca
                // se paran a esperar. La parte de la distancia que se cierra
                // crece con el fotograma pero nunca llega a todo, así que un
                // fotograma largo tras un atasco no puede pasar las palabras de
                // la canción.
                val closing = error * (dt / (dt + CORRECTION_MS))
                displayedMs += step + closing.coerceIn(-MAX_SLOW * step, MAX_SLEW * step)
            }
        }
    }

    /** Un salto anunciado: se rueda hasta él a lo largo de [GLIDE_MS] si está cerca, se toma de golpe si no. */
    private fun jumpTo(nowMs: Double) {
        val offset = displayedMs - targetAt(nowMs)
        if (abs(offset) > GLIDE_MAX_MS) {
            displayedMs = targetAt(nowMs)
            glideStartMs = Double.NaN
        } else {
            startGlide(nowMs, offset)
        }
    }

    private fun startGlide(startMs: Double, offsetMs: Double) {
        glideStartMs = startMs
        glideOffsetMs = offsetMs
    }

    /** Dónde está la canción en [atMs]: la lectura nueva que se cree, arrastrada hacia delante. */
    private fun targetAt(atMs: Double): Double = anchorMs + (atMs - anchorAtMs) * rate
}

private fun smoothstep(fraction: Double): Double {
    val t = fraction.coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
}

/**
 * Una lectura fechada a esta distancia de donde debería ir la canción no es
 * ruido. Fechada bien, las lecturas caen dentro de unas pocas decenas de
 * milisegundos; esto son varias veces eso, y muy dentro de lo que un oyente
 * llamaría desincronizado.
 */
private const val OUTLIER_MS = 250.0

/**
 * Margen extra por milisegundo entre lecturas, por una velocidad no conocida
 * exactamente — y uno más ancho hasta que se ha medido, o una canción a 1,5x
 * parece una ristra de saltos mientras el reloj aún cree que va a 1x.
 */
private const val RATE_SLACK = 0.2
private const val UNSETTLED_RATE_SLACK = 0.75

/** Lecturas rechazadas seguidas antes de que la siguiente se tome diga lo que diga. */
private const val MAX_REJECTIONS = 2

/**
 * La velocidad se mide entre lecturas separadas al menos [MIN_RATE_SPAN_MS] y
 * como mucho [RATE_WINDOW_MS]: más cerca, el propio temblor del reproductor es
 * la mayor parte de lo que dice la medida; más lejos, un cambio real de
 * velocidad se sigue demasiado tarde.
 */
private const val MIN_RATE_SPAN_MS = 900.0
private const val RATE_WINDOW_MS = 4_000.0
private const val HISTORY = 16

/** Antes de eso, un paso tosco desde cada par separado al menos esto. */
private const val MIN_PAIR_SPAN_MS = 300.0
private const val PAIR_LEARNING = 0.5

/** Velocidades que el reloj puede concluir; una medida fuera de estas es ruido. */
private const val MIN_RATE = 0.25
private const val MAX_RATE = 4.0

/**
 * La distancia se cierra con una constante de tiempo de [CORRECTION_MS] —60 ms
 * por detrás corre un 10 % rápido—, con tope de [MAX_SLEW] más rápido y
 * [MAX_SLOW] más lento. La velocidad de un barrido cambia mucho más que eso de
 * una palabra a la siguiente, así que la corrección nunca se lee; y a medio
 * camino de lo más lento, las palabras nunca se leen paradas.
 */
private const val CORRECTION_MS = 600.0
private const val MAX_SLEW = 0.25
private const val MAX_SLOW = 0.5

/** Por detrás esta distancia, las palabras alcanzan a lo largo de [GLIDE_MS] en vez de corriendo. */
private const val GLIDE_FROM_MS = 300.0

/** El deslizamiento con la misma curva de suavizado que usa BitChord. */
private const val GLIDE_MS = 260.0

/** Un salto anunciado más lejos que esto se toma de golpe en vez de rodarse. */
private const val GLIDE_MAX_MS = 2_000.0

/** Una distancia confirmada de este ancho en cualquier sentido es otra parte de la canción, y se salta a ella. */
private const val LOST_MS = 3_000.0

/** Una lectura tan lejos de las letras es un salto (seek, cambio de canción), no una deriva. */
private const val JUMP_MS = 1_500.0

/** Un tiempo de fotograma tan cerca de [System.nanoTime] está en el mismo reloj. */
private const val SAME_CLOCK_NANOS = 250_000_000L

private fun nanosToMs(nanos: Long): Double = nanos / 1_000_000.0

/**
 * El reloj que dirige las letras, atado al ciclo de vida de la pantalla.
 *
 * Un solo reloj para toda la pantalla, no una animación por renglón: una canción
 * larga son cien renglones, y cada uno montaría, correría y pararía su propia
 * animación en cada cambio. El valor se lee sólo en el dibujo (ver
 * `ActiveLyricsLine`), así que correr un fotograma cuesta invalidar el dibujo y
 * no una recomposición de cada línea.
 *
 * Cada arranque es un tramo nuevo desde la última lectura, así ni una pausa ni
 * un rato en segundo plano se confunden con un fotograma larguísimo.
 */
@Composable
internal fun rememberLyricClock(
    key: Any?,
    positionMs: Long,
    isPlaying: Boolean,
): MutableLongState {
    val latest by rememberUpdatedState(positionMs)
    val position = remember { { latest } }
    return rememberLyricClock(key, position, isPlaying)
}

/** El mismo reloj, leyendo la posición por su cuenta: quien lo monta no se recompone cuando avanza. */
@Composable
internal fun rememberLyricClock(
    key: Any?,
    position: () -> Long,
    isPlaying: Boolean,
): MutableLongState {
    // Sin observar: leída aquí, la posición recompondría a quien monta el reloj.
    val startMs = remember(key) { Snapshot.withoutReadObservation { position() } }
    val clock = remember(key) { mutableLongStateOf(startMs) }
    val engine = remember(key) { LyricClock(startMs) }
    val latestPosition by rememberUpdatedState(position)
    val awake = LocalPlayerAwake.current

    // Parado: cada lectura es la verdad, incluido un salto hecho en pausa.
    LaunchedEffect(engine, isPlaying) {
        if (isPlaying) return@LaunchedEffect
        snapshotFlow { latestPosition() }.collect { positionMs ->
            engine.hold(positionMs, nanosToMs(System.nanoTime()))
            clock.longValue = positionMs
        }
    }

    LaunchedEffect(engine, isPlaying, awake) {
        if (!isPlaying) return@LaunchedEffect
        awaitPlayerAwake(awake)
        engine.restart()
        // Un salto se anuncia aquí: la lectura se va muy lejos de donde están las
        // letras. Es lo que separa un seek de una deriva, y lo único que puede
        // hacerlas retroceder.
        var discontinuity = 0L
        var lastReported = Long.MIN_VALUE
        while (true) {
            if (!awake()) {
                awaitPlayerAwake(awake)
                engine.restart()
            }
            withFrameNanos { frameNanos ->
                val system = System.nanoTime()
                val now = if (abs(system - frameNanos) < SAME_CLOCK_NANOS) frameNanos else system
                val reported = latestPosition()
                if (reported != lastReported) {
                    lastReported = reported
                    if (abs(reported - clock.longValue) > JUMP_MS) discontinuity++
                }
                clock.longValue = engine.frame(
                    nowMs = nanosToMs(now),
                    reportedMs = reported,
                    sampledAtMs = Double.NaN,
                    discontinuity = discontinuity,
                )
            }
        }
    }

    return clock
}
