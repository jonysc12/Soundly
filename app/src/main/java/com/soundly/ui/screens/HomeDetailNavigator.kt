package com.soundly.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.soundly.cloud.MochiContainerSources
import com.soundly.data.model.artistNameOf
import com.soundly.data.model.generateArtistId
import com.soundly.data.model.splitArtistNames
import com.soundly.ui.componentes.DetailHeaderController
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.navigation.rememberMochiNavigator

internal const val HOME_ROOT_ROUTE = "home"

private const val ROUTE_KEY_SEPARATOR = '\u001F'

/** Une el destino serializado con la clave de la tarjeta que lo abrió. */
internal fun encodeHomeRoute(destination: String, transitionKey: String?): String =
    if (transitionKey.isNullOrEmpty()) destination else "$destination$ROUTE_KEY_SEPARATOR$transitionKey"

internal fun decodeHomeRoute(route: String): Pair<String, String?> {
    val parts = route.split(ROUTE_KEY_SEPARATOR)
    return parts[0] to parts.getOrNull(1)?.ifEmpty { null }
}

/** El mismo álbum abierto con la misma tarjeta puede estar dos veces en la pila: cada página es distinta. */
internal fun uniqueHomeRoute(route: String, backStack: Collection<String>): String {
    if (route !in backStack) return route
    val base = if (ROUTE_KEY_SEPARATOR in route) route else "$route$ROUTE_KEY_SEPARATOR"
    return generateSequence(2) { it + 1 }.map { "$base$ROUTE_KEY_SEPARATOR$it" }.first { it !in backStack }
}

internal fun homeRouteToDetail(route: String): DetailDestination? {
    if (route == HOME_ROOT_ROUTE) return null
    val (destination, transitionKey) = decodeHomeRoute(route)
    return persistedValueToDetail(destination)?.withTransitionKey(transitionKey)
}

private fun DetailDestination.withTransitionKey(key: String?): DetailDestination = when (this) {
    is DetailDestination.Album -> copy(transitionKey = key)
    is DetailDestination.Artist -> copy(transitionKey = key)
    is DetailDestination.Playlist -> copy(transitionKey = key)
    is DetailDestination.Folder -> copy(transitionKey = key)
    is DetailDestination.CloudAlbum -> copy(transitionKey = key)
    is DetailDestination.CloudArtist -> copy(transitionKey = key)
    is DetailDestination.CloudPlaylist -> copy(transitionKey = key)
    is DetailDestination.Mood -> copy(transitionKey = key)
    is DetailDestination.CloudHome -> copy(transitionKey = key)
    is DetailDestination.NewReleases -> copy(transitionKey = key)
    is DetailDestination.Rankings -> copy(transitionKey = key)
    is DetailDestination.MoodsGenres -> copy(transitionKey = key)
    is DetailDestination.Podcasts -> copy(transitionKey = key)
    is DetailDestination.SearchCollection -> copy(transitionKey = key)
    is DetailDestination.Account -> copy(transitionKey = key)
    is DetailDestination.ArtistCatalog -> copy(transitionKey = key)
}

/**
 * Los artistas se abren por un ID calculado de su nombre. El nombre viaja en la ruta: sin él, un artista
 * que no está en la biblioteca abriría una página vacía. De una colaboración se abre el primero, porque
 * "A, B" no existe como artista.
 */
internal fun DetailDestination.withArtistName(): DetailDestination {
    if (this !is DetailDestination.Artist || name.isNotBlank()) return this
    val known = artistNameOf(id) ?: return this
    val primary = splitArtistNames(known).firstOrNull() ?: known
    return copy(id = generateArtistId(primary), name = primary)
}

/**
 * Pila de detalles de una pestaña respaldada por [MochiNavigator], que es la única fuente de verdad:
 * Mochi puede desapilar por su cuenta (gesto a pantalla completa o atrás predictivo).
 *
 * Se expone como una lista viva (raíz excluida) para que los consumidores la observen dentro de
 * `derivedStateOf` sin recomponer HomeScreen en cada navegación.
 */
@Stable
internal class HomeDetailNavigator(
    val host: String,
    val navigator: MochiNavigator,
    val bar: MochiNavigator,
) : AbstractList<DetailDestination>() {
    val sources = MochiContainerSources()
    private val headers = HashMap<String, DetailHeaderController>()

    private val destinations by derivedStateOf {
        navigator.backStack.mapNotNull(::homeRouteToDetail)
    }

    override val size: Int get() = destinations.size

    override fun get(index: Int): DetailDestination = destinations[index]

    /** Se expande desde la tarjeta pulsada; sin tarjeta (menús, reproductor) entra con un push lateral. */
    fun open(requested: DetailDestination) {
        val destination = requested.withArtistName()
        if (lastOrNull().sameEntityAs(destination)) return
        navigator.push(
            route = uniqueHomeRoute(
                encodeHomeRoute(destination.toPersistedValue(), destination.transitionKey),
                navigator.backStack,
            ),
            from = sources.find(page = navigator.current, cardKey = destination.transitionKey),
        )
    }

    fun pop() {
        navigator.pop()
    }

    /** Lo que registra la página [route] y dibuja su barra, que vive fuera de ella. */
    fun headerOf(route: String): DetailHeaderController = headers.getOrPut(route, ::DetailHeaderController)

    fun releaseHeader(route: String) {
        if (route !in navigator.backStack) headers.remove(route)
    }

    override fun equals(other: Any?): Boolean = this === other

    override fun hashCode(): Int = System.identityHashCode(this)
}

@Composable
internal fun rememberHomeDetailNavigator(host: String): HomeDetailNavigator {
    val navigator = rememberMochiNavigator(HOME_ROOT_ROUTE)
    val bar = rememberMochiNavigator(HOME_ROOT_ROUTE)
    return remember(host, navigator, bar) { HomeDetailNavigator(host, navigator, bar) }
}
