package com.soundly.ui.componentes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.collections.immutable.ImmutableList
import ui.feice.mochi.basic.MochiSegmentedColors
import ui.feice.mochi.basic.MochiSegmentedDefaults
import ui.feice.mochi.theme.MochiTheme

/**
 * Una acción del menú de opciones (⋯) que se muestra en el popup flotante del header.
 *
 * @param icon Icono de la fila.
 * @param label Texto ya resuelto (stringResource) de la fila.
 * @param progress Progreso 0..1 de una tarea en curso (una descarga). Si no es `null` la fila
 *                 muestra una barra de progreso bajo el texto; el icono suele ser el de cancelar.
 * @param onClick Acción a ejecutar al pulsar la fila.
 */
@Immutable
data class DetailHeaderOption(
    val icon: ImageVector,
    val label: String,
    val progress: Float? = null,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Datos que una pantalla de detalle publica para que el header flotante (la píldora que
 * vive junto al avatar de perfil en [com.soundly.ui.screens.HomeScreen]) pueda renderizar
 * el botón de volver atrás, el título animado y las acciones (⋯) sin que la pantalla tenga
 * su propia barra superior.
 *
 * @param title Título de la pantalla. Se muestra en la píldora izquierda cuando el hero
 *              ya no es visible (según [scrollProgress]).
 * @param subtitle Subtítulo opcional (artista, ruta de carpeta, etc.).
 * @param scrollProgress Progreso 0..1 del colapso del hero. La píldora revela el título a
 *                       partir de ~0.35. Pantallas sin hero pasan { 1f } ⇒ título siempre visible.
 * @param onBack Acción de "volver atrás" (apila el stack correcto de cada host).
 * @param options Acciones del popup (⋯). Si la lista está vacía no se muestra el botón ⋯.
 */
data class DetailHeaderRegistration(
    val title: String,
    val subtitle: String? = null,
    val scrollProgress: () -> Float = { 1f },
    val onBack: () -> Unit,
    val options: () -> List<DetailHeaderOption> = { emptyList() },
)

/**
 * Datos de pestañas/filtros de una pantalla principal (como Música: Canciones, Álbumes, Artistas)
 * para mostrarlos en el header flotante cuando la barra en página se colapsa al hacer scroll.
 */
data class FloatingTabFilterRegistration(
    val title: String,
    val options: ImmutableList<String>,
    val selectedIndex: () -> Int,
    val revealProgress: () -> Float,
    val onSelect: (Int) -> Unit,
)

/**
 * Registro compartido entre las pantallas de detalle y el header flotante.
 *
 * Varias pantallas de detalle pueden estar compuestas a la vez (por ejemplo, dos páginas
 * vecinas del pager), por eso cada registro lleva una bandera [active] que indica si su
 * host está visible. El header flotante siempre lee el último registro activo.
 */
@Stable
class DetailHeaderController {

    private class Entry(
        val registration: DetailHeaderRegistration,
        var active: Boolean,
    )

    private class TabFilterEntry(
        val registration: FloatingTabFilterRegistration,
        var active: Boolean,
    )

    private val entries = mutableStateListOf<Entry>()
    private val tabEntries = mutableStateListOf<TabFilterEntry>()

    /**
     * Contador que se incrementa cuando una pantalla quiere abrir el popup de opciones sin pasar
     * por el botón ⋯ del header (por ejemplo, el botón ⋯ de la barra de acciones del artista).
     */
    var optionsRequest by mutableStateOf(0)
        private set

    /** Solicita a la píldora del header que abra el popup de opciones. */
    fun requestOptions() {
        optionsRequest++
    }

    /** Registro visible actualmente (solo de hosts activos), o `null` si no hay ninguno. */
    val current: DetailHeaderRegistration?
        get() = entries.lastOrNull { it.active }?.registration

    /** Registro de filtro/pestañas flotante activo actualmente, o `null` si no aplica. */
    val currentTabFilter: FloatingTabFilterRegistration?
        get() = tabEntries.lastOrNull { it.active }?.registration

    /** Verdadero cuando hay una pantalla de detalle publicando su header. */
    val isActive: Boolean
        get() = current != null

    fun register(registration: DetailHeaderRegistration, active: Boolean): Any {
        val entry = Entry(registration, active)
        entries.add(entry)
        return entry
    }

    fun unregister(token: Any) {
        if (token is Entry) entries.remove(token)
    }

    fun registerTabFilter(registration: FloatingTabFilterRegistration, active: Boolean): Any {
        val entry = TabFilterEntry(registration, active)
        tabEntries.add(entry)
        return entry
    }

    fun unregisterTabFilter(token: Any) {
        if (token is TabFilterEntry) tabEntries.remove(token)
    }
}

private val EmptyDetailHeaderController = DetailHeaderController()

/** Controller compartido. El host (HomeScreen) provee una instancia real. */
val LocalDetailHeaderController = staticCompositionLocalOf { EmptyDetailHeaderController }

/**
 * Indica si el host (página del pager) que compone la pantalla de detalle está visible.
 * Evita que un detalle de una página vecina "secuestre" la píldora del header.
 */
val LocalDetailHeaderHostActive = compositionLocalOf { true }

/**
 * Registra una pantalla de detalle en el [LocalDetailHeaderController]. Se debe invocar una
 * sola vez por pantalla; se limpia automáticamente al salir de composición.
 */
@Composable
fun RegisterDetailHeader(
    title: String,
    onBack: () -> Unit,
    subtitle: String? = null,
    scrollProgress: () -> Float = { 1f },
    options: List<DetailHeaderOption> = emptyList(),
) {
    val controller = LocalDetailHeaderController.current
    val hostActive = LocalDetailHeaderHostActive.current

    val latestOnBack by rememberUpdatedState(onBack)
    val latestScroll by rememberUpdatedState(scrollProgress)
    val latestOptions by rememberUpdatedState(options)

    DisposableEffect(controller, hostActive, title, subtitle) {
        val token = controller.register(
            DetailHeaderRegistration(
                title = title,
                subtitle = subtitle,
                scrollProgress = { latestScroll() },
                onBack = { latestOnBack() },
                options = { latestOptions },
            ),
            active = hostActive,
        )
        onDispose { controller.unregister(token) }
    }
}

/**
 * Registra un selector de pestañas/filtros en el header flotante mientras la pantalla esté activa.
 */
@Composable
fun RegisterFloatingTabFilter(
    title: String,
    options: ImmutableList<String>,
    selectedIndex: () -> Int,
    revealProgress: () -> Float,
    onSelect: (Int) -> Unit,
    enabled: Boolean = true,
) {
    val controller = LocalDetailHeaderController.current
    val hostActive = LocalDetailHeaderHostActive.current && enabled

    val latestSelectedIndex by rememberUpdatedState(selectedIndex)
    val latestRevealProgress by rememberUpdatedState(revealProgress)
    val latestOnSelect by rememberUpdatedState(onSelect)

    DisposableEffect(controller, hostActive, title, options) {
        val token = controller.registerTabFilter(
            FloatingTabFilterRegistration(
                title = title,
                options = options,
                selectedIndex = { latestSelectedIndex() },
                revealProgress = { latestRevealProgress() },
                onSelect = { latestOnSelect(it) },
            ),
            active = hostActive,
        )
        onDispose { controller.unregisterTabFilter(token) }
    }
}

@Composable
internal fun rememberSoundlySegmentedColors(): MochiSegmentedColors {
    val cs = MochiTheme.colorScheme
    val neutralBg = if (cs.isDark) Color(0xFF0A0A0A) else Color.White
    val neutralInk = if (cs.isDark) Color.White else Color(0xFF0A0A0A)
    val track = remember(cs.isDark) {
        neutralInk.copy(alpha = if (cs.isDark) 0.14f else 0.075f).compositeOver(neutralBg)
    }
    val thumb = remember(cs.isDark) {
        if (cs.isDark) {
            neutralInk.copy(alpha = 0.24f).compositeOver(neutralBg)
        } else {
            Color.White
        }
    }
    return MochiSegmentedDefaults.colors(
        track = track,
        thumb = thumb,
        selectedContent = neutralInk,
        content = if (cs.isDark) Color(0xFFB5B5B5) else Color(0xFF555555),
    )
}
