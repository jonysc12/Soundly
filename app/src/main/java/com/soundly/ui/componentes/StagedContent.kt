package com.soundly.ui.componentes

import android.app.ActivityManager
import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeLayoutState
import androidx.compose.ui.layout.SubcomposeSlotReusePolicy
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.soundly.QuietUi
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Trabajo máximo por fotograma mientras se prepara contenido que todavía no se ve. */
private const val STAGE_SLICE_NANOS = 3_000_000L

/** Un fotograma que ya gastó esto en lo que sí se ve (un scroll, una animación) no admite además un trozo. */
private const val STAGE_BUSY_FRAME_NANOS = 3_500_000L

/** Tras tantos fotogramas ocupados seguidos se avanza un trozo igualmente, para acabar algún día. */
private const val STAGE_MAX_SKIPPED_FRAMES = 24

/** Sin nadie tocando, lo único que se mueve son adornos: se avanza casi en cada fotograma para llegar a tiempo. */
private const val STAGE_MAX_SKIPPED_FRAMES_QUIET = 2
private const val STAGE_QUIET_MS = 400L

/** Trozo por fotograma cuando su hueco ya se ve y todavía se mueve. */
private const val STAGE_VISIBLE_SLICE_NANOS = 8_000_000L

/** Lo más que se reparte con el hueco a la vista: pasado esto se termina de una vez, aunque siga moviéndose. */
private const val STAGE_VISIBLE_LIMIT_NANOS = 700_000_000L

/** Fundido del contenido que llega cuando su hueco ya se veía. */
private const val STAGE_LATE_FADE_MS = 160

/** Lo que sobrevive el contenido tras ocultarse, para no destruirlo en el último fotograma de la animación. */
private const val STAGE_LINGER_MS = 100L

private object StageSlot

/**
 * Si lo que hay debajo se está viendo. El reproductor se compone antes de abrirlo, y mientras espera nada de lo
 * que se mueve solo debe pedir fotogramas: los relojes lo consultan con [awaitPlayerAwake].
 */
internal val LocalPlayerAwake = staticCompositionLocalOf<() -> Boolean> { { true } }

/** Sigue de inmediato si [awake]; si no, espera a que lo esté sin gastar fotogramas. */
internal suspend fun awaitPlayerAwake(awake: () -> Boolean) {
    if (!awake()) snapshotFlow { awake() }.first { it }
}

/** Los teléfonos con poca memoria componen el reproductor al abrirlo, como siempre. */
@Composable
internal fun rememberCanStageContent(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        manager?.isLowRamDevice == false
    }
}

@Stable
private class StageHolder<T>(input: T, content: @Composable (T) -> Unit) {
    val subcompose = SubcomposeLayoutState(SubcomposeSlotReusePolicy(0))

    /** Los datos con los que está compuesto. Solo cambian mientras se ve o al empezar a prepararse. */
    var shown by mutableStateOf(input)
    var content by mutableStateOf(content)

    /** Lo último que pidió quien llama. No es estado: oculto, un cambio no recompone nada. */
    var latest: T = input
    var lingering by mutableStateOf(false)
    var used = false

    /** Se acaba de cerrar: se prepara enseguida, por si se vuelve a abrir. */
    var justHidden = false
    var constraints: Constraints? = null

    /** Preparado del todo. Solo cuenta si el contenido puede llegar tarde (`arrivesLate`). */
    var ready by mutableStateOf(false)

    /** La medida ya se quedó con lo preparado: soltarlo le toca a ella. */
    var taken = false

    /** Cambia cada vez que se oculta. Abrirlo no la cambia: así no se tira lo que llevaba preparado. */
    var epoch = 0
    var wasShowing = false
    var hiddenInput: T = input

    /** Opacidad del contenido que terminó con su hueco ya a la vista. */
    val lateFade = Animatable(1f)

    /** Lambda estable: cambiar los datos recompone en su fase, no dentro de la medida. */
    val slot: @Composable () -> Unit = { this.content(shown) }
}

/**
 * Contenido pesado que se prepara antes de enseñarse.
 *
 * Montar un reproductor entero cuesta varios fotogramas, y hacerlo en el primero de la animación es el tirón que
 * se nota al abrirlo. Con [prepare], el contenido se compone mientras está oculto en trozos de
 * [STAGE_SLICE_NANOS] y queda medido; al pasar [visible] a cierto solo hay que colocarlo. Cada vez que se oculta
 * se destruye y se prepara otro nuevo, así que siempre se abre en su estado inicial.
 *
 * Oculto no se coloca: no dibuja, no recibe toques y no aparece en accesibilidad.
 *
 * @param prepare cuándo se puede empezar a preparar. Una vez que sí, ya no se vuelve a consultar.
 * @param prepareDelayMs lo que se espera antes de empezar, salvo si se acaba de cerrar: volver a abrirlo es lo más
 * probable, así que entonces se prepara otra vez enseguida.
 * @param urgent si está a punto de verse: se prepara ya y sin esperar a fotogramas libres.
 * @param input datos del contenido. Oculto, uno nuevo no recompone lo preparado de una vez: se tira y se vuelve a
 * preparar por trozos.
 * @param hiddenConstraints medidas con las que se mide mientras está oculto, si su hueco es otro entonces.
 * @param arrivesLate si se abre sin haber terminado, deja el hueco vacío y sigue por trozos en vez de montar lo que
 * falta de golpe, que congela la animación. Para contenido cuyo hueco ya se ve bien vacío.
 * @param moving con [arrivesLate], si el hueco se está moviendo. Quieto ya no hay animación que cortar, así que se
 * termina de una vez: lo que importa entonces es no dejarlo vacío.
 */
@Composable
internal fun <T> StagedContent(
    visible: () -> Boolean,
    input: T,
    modifier: Modifier = Modifier,
    prepare: () -> Boolean = { true },
    prepareDelayMs: Long = 0L,
    urgent: () -> Boolean = { false },
    hiddenConstraints: Constraints? = null,
    arrivesLate: Boolean = false,
    moving: () -> Boolean = { false },
    content: @Composable (T) -> Unit,
) {
    val holder = remember { StageHolder(input, content) }
    val isVisible by rememberUpdatedState(visible)
    val canPrepare by rememberUpdatedState(prepare)
    val isUrgent by rememberUpdatedState(urgent)
    val isMoving by rememberUpdatedState(moving)
    val showing = visible()
    holder.latest = input
    if (holder.content !== content) holder.content = content
    if (showing && holder.shown != input) holder.shown = input
    if (holder.wasShowing && !showing) holder.epoch++
    holder.wasShowing = showing
    if (!showing) holder.hiddenInput = input

    LaunchedEffect(holder, showing) {
        if (showing) {
            holder.lingering = true
            holder.used = true
            holder.justHidden = true
        } else if (holder.lingering) {
            delay(STAGE_LINGER_MS)
            holder.lingering = false
        }
    }
    LaunchedEffect(
        holder,
        if (arrivesLate) holder.epoch else showing,
        prepareDelayMs,
        hiddenConstraints,
        if (arrivesLate) holder.hiddenInput else input,
    ) {
        if (isVisible() && (!arrivesLate || holder.ready)) return@LaunchedEffect
        val rush = { isUrgent() || (arrivesLate && isVisible()) }
        // Espera a que lo anterior se haya ido y a que dejen de llegar cambios.
        if (!isVisible()) snapshotFlow { holder.lingering }.first { !it }
        holder.ready = false
        holder.taken = false
        snapshotFlow { canPrepare() || rush() }.first { it }
        if (!holder.justHidden) withTimeoutOrNull(prepareDelayMs) { snapshotFlow { rush() }.first { it } }
        holder.justHidden = false
        // Lo anterior lo suelta la medida: dos fotogramas para que haya pasado.
        if (holder.used) withFrameNanos { }
        withFrameNanos { }
        val constraints = hiddenConstraints ?: holder.constraints ?: return@LaunchedEffect
        holder.shown = holder.latest
        holder.used = true
        prepareInSlices(
            holder, constraints, arrivesLate,
            isVisible = { isVisible() }, isUrgent = { isUrgent() }, isMoving = { isMoving() },
        )
    }

    SubcomposeLayout(holder.subcompose, modifier) { incoming ->
        holder.constraints = incoming
        val place = isVisible()
        val pending = arrivesLate && !holder.ready
        if (pending || (!place && !holder.lingering)) {
            layout(incoming.minWidth, incoming.minHeight) { }
        } else {
            holder.taken = true
            val constraints = if (place) incoming else hiddenConstraints ?: incoming
            val placeables = subcompose(StageSlot, holder.slot).map { it.measure(constraints) }
            if (!place) {
                layout(incoming.minWidth, incoming.minHeight) { }
            } else {
                layout(
                    placeables.maxOfOrNull { it.width } ?: incoming.minWidth,
                    placeables.maxOfOrNull { it.height } ?: incoming.minHeight,
                ) {
                    if (arrivesLate) {
                        placeables.forEach { it.placeWithLayer(0, 0) { alpha = holder.lateFade.value } }
                    } else {
                        placeables.forEach { it.place(0, 0) }
                    }
                }
            }
        }
    }
}

/**
 * Compone y mide el contenido repartido entre fotogramas, y lo deja listo hasta que se cancele. Los trozos corren
 * por el `Handler`, detrás del dibujo de cada fotograma, para no retrasarlo. Si hace falta antes de acabar, la
 * medida de [StagedContent] termina lo que quede y aquí ya no se toca nada.
 */
private suspend fun prepareInSlices(
    holder: StageHolder<*>,
    constraints: Constraints,
    arrivesLate: Boolean,
    isVisible: () -> Boolean,
    isUrgent: () -> Boolean,
    isMoving: () -> Boolean,
) = withContext(Dispatchers.Main) {
    var visibleSince = 0L
    suspend fun nextSlice(): Boolean {
        if (arrivesLate && isVisible()) {
            if (visibleSince == 0L) visibleSince = System.nanoTime()
            if (isMoving()) withFrameNanos { }
            return true
        }
        repeat(STAGE_MAX_SKIPPED_FRAMES) { skipped ->
            val vsync = withFrameNanos { it }
            if (isVisible()) return arrivesLate
            if (skipped >= STAGE_MAX_SKIPPED_FRAMES_QUIET && QuietUi.isQuiet(STAGE_QUIET_MS)) return true
            if (isUrgent() || System.nanoTime() - vsync < STAGE_BUSY_FRAME_NANOS) return true
        }
        return arrivesLate || !isVisible()
    }

    val paused = holder.subcompose.createPausedPrecomposition(StageSlot, holder.slot)
    var handle: SubcomposeLayoutState.PrecomposedSlotHandle? = null
    try {
        // Aplicar va en su propio fotograma. Si entre tanto cambió algo de lo que lee, Compose lo da otra vez por
        // incompleto: se completa y se aplica seguido, o un contenido que cambia sin parar no acabaría nunca.
        var composedOnce = false
        while (true) {
            if (!nextSlice()) return@withContext
            if (paused.isComplete) break
            val now = System.nanoTime()
            val deadline = when {
                visibleSince == 0L -> now + STAGE_SLICE_NANOS
                isMoving() && now - visibleSince < STAGE_VISIBLE_LIMIT_NANOS -> now + STAGE_VISIBLE_SLICE_NANOS
                else -> Long.MAX_VALUE
            }
            val complete = paused.resume { System.nanoTime() >= deadline }
            if (complete && composedOnce) break
            composedOnce = composedOnce || complete
        }
        val ready = paused.apply()
        handle = ready
        for (index in 0 until ready.placeablesCount) {
            if (!nextSlice()) return@withContext
            ready.premeasure(index, constraints)
        }
        val late = arrivesLate && isVisible()
        holder.lateFade.snapTo(if (late) 0f else 1f)
        holder.ready = true
        if (late) holder.lateFade.animateTo(1f, tween(STAGE_LATE_FADE_MS))
        awaitCancellation()
    } finally {
        // Lo que ya colocó la medida le pertenece a ella.
        val owned = if (arrivesLate) holder.taken else isVisible()
        if (!owned) handle?.dispose() ?: paused.cancel()
    }
}

// ============================ Medida conocida =============================

/** Tamaño que tendrá el reproductor abierto, para no descubrirlo midiendo. `IntSize.Zero` si no se sabe. */
internal val LocalPlayerViewport = compositionLocalOf { IntSize.Zero }

private class KnownSizeScope(
    box: BoxScope,
    private val density: Density,
    private val size: IntSize,
) : BoxWithConstraintsScope, BoxScope by box {
    override val constraints: Constraints = Constraints.fixed(size.width, size.height)
    override val minWidth: Dp get() = maxWidth
    override val maxWidth: Dp get() = with(density) { size.width.toDp() }
    override val minHeight: Dp get() = maxHeight
    override val maxHeight: Dp get() = with(density) { size.height.toDp() }
}

/**
 * Un [BoxWithConstraints] que llena el reproductor y cuyo tamaño ya se conoce. El original compone su contenido
 * durante la medida, de una vez y sin poder repartirse; este lo compone con el resto. Sin [LocalPlayerViewport]
 * (vistas previas de ajustes) es el original.
 */
@Composable
internal fun PlayerViewportBox(
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    KnownSizeBox(LocalPlayerViewport.current, modifier, content)
}

/** Lo mismo para un hueco cualquiera: [expected] es lo que se calcula que medirá, y si al medir es otro, manda ese. */
@Composable
internal fun KnownSizeBox(
    expected: IntSize,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    if (expected.width <= 0 || expected.height <= 0) {
        BoxWithConstraints(modifier) { content() }
        return
    }
    val density = LocalDensity.current
    var size by remember(expected) { mutableStateOf(expected) }
    Box(modifier.onSizeChanged { if (it != IntSize.Zero) size = it }) {
        val scope = remember(this, density, size) { KnownSizeScope(this, density, size) }
        scope.content()
    }
}

/** Marca los fotogramas en los que se pone al día lo que durmió oculto: ahí los cambios no se animan. */
@Stable
internal class WakeSettling {
    var active = false
        internal set
}

@Composable
internal fun rememberWakeSettling(): WakeSettling {
    val awake = LocalPlayerAwake.current
    val settling = remember { WakeSettling() }
    LaunchedEffect(awake) {
        while (true) {
            snapshotFlow { awake() }.first { !it }
            settling.active = true
            awaitPlayerAwake(awake)
            repeat(WAKE_SETTLE_FRAMES) { withFrameNanos { } }
            settling.active = false
        }
    }
    return settling
}

private const val WAKE_SETTLE_FRAMES = 4
