package com.soundly.home.ui

import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.cloud.LocalMochiContainerHost
import com.soundly.cloud.MochiContainerHost
import com.soundly.ui.componentes.DetailHeaderController
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.DetailHeaderRegistration
import com.soundly.ui.componentes.LocalDetailHeaderController
import com.soundly.ui.navigation.ArtistCatalogPage
import com.soundly.ui.navigation.BackGateHost
import com.soundly.ui.navigation.DetailPageViewModels
import com.soundly.ui.navigation.LocalArtistCatalogPage
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.ui.theme.glassStripSource
import com.soundly.ui.componentes.FloatingTabFilterRegistration
import com.soundly.ui.theme.rememberSoundlyBackdrop
import kotlin.math.roundToInt
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiBarIconDropdown
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiPageMenuHost
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiNavDefaults
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.theme.MochiTheme

/** Identidades compartidas: Mochi empareja por ellas el contenido de los botones entre páginas. */
internal const val OPTIONS_NAV_ID = "detail.options"
internal const val AVATAR_NAV_ID = "profile"

internal val BarSpacing = 12.dp

/**
 * Captura para el vidrio de la barra inferior: de la página a la vista o, si hay más de una, de la pantalla entera.
 *
 * Los botones de la cabecera ya son vidrio que lee la página: si la barra captura también esos botones,
 * cada cambio obliga a procesar la página una vez por cada combinación de los dos. Por eso, mientras
 * [readsPage], lee solo la página; al deslizar entre pestañas, por ejemplo, necesita la pantalla.
 * Las fuentes están siempre montadas y se relevan al dibujar (ver [glassStripSource]).
 */
@Stable
internal class DockGlassSource(
    private val backdrop: MochiBackdrop?,
    private val heightPx: () -> Int,
    private val readsPage: () -> Boolean,
) {
    val screen: Modifier = Modifier.glassStripSource(backdrop, heightPx, enabled = { !readsPage() })

    fun page(active: () -> Boolean): Modifier =
        Modifier.glassStripSource(backdrop, heightPx, enabled = { readsPage() && active() })
}

internal val LocalDockGlassSource = compositionLocalOf<DockGlassSource?> { null }

/**
 * El avatar como botón de la barra: presente en todas las páginas, se queda fijo y `⋯` brota de él.
 *
 * [visible] dice si la página está quieta. Al deslizar entre pestañas, el avatar y el filtro de la página los dibuja la
 * cabecera flotante: dentro de la página serían vidrio dentro de la franja que captura el propio avatar, y cada
 * fotograma desenfocaría la pantalla una vez por cada combinación.
 */
@Stable
internal class HomeBarAvatar(
    val visible: () -> Boolean,
    val button: @Composable (Modifier) -> Unit,
) {
    /** Filtro que la cabecera flotante dibuja mientras se desliza; null si la pestaña no tiene o hay un detalle abierto. */
    var floatingFilter: FloatingTabFilterRegistration? by mutableStateOf(null)
}

/**
 * Host de una pantalla (pestaña o Cuentas) y sus detalles sobre `MochiNavHost`.
 *
 * Una tarjeta se expande hasta ser la página y lo que se abre sin tarjeta entra de lado. En ambos casos
 * la barra es una sola, por encima de las páginas, y sus botones se transforman en su sitio
 * ([SyncBarWithPages]). Cada detalle recibe su propio [DetailHeaderController]: las pantallas siguen
 * llamando a `RegisterDetailHeader` sin cambios y la barra dibuja ese registro. Sin [avatar], la barra
 * solo existe en los detalles.
 */
@Composable
internal fun HomeDetailMochiHost(
    navigator: HomeDetailNavigator,
    avatar: HomeBarAvatar?,
    backEnabled: Boolean,
    modifier: Modifier = Modifier,
    root: @Composable () -> Unit,
    detail: @Composable (DetailDestination) -> Unit,
) {
    val background = MaterialTheme.colorScheme.background
    val backdrop = rememberSoundlyBackdrop(background)
    val dock = LocalDockGlassSource.current
    val hostActive = rememberUpdatedState(LocalDetailHeaderHostActive.current)
    val dockSource = remember(dock) { dock?.page { hostActive.value } ?: Modifier }
    SyncBarWithPages(pages = navigator.navigator, bar = navigator.bar)
    Box(modifier) {
        BackGateHost(
            enabled = backEnabled,
            follower = { restoreOwner -> HomeDetailBar(navigator, avatar, backdrop, restoreOwner) },
        ) { restoreOwner ->
            MochiNavHost(
                navigator = navigator.navigator,
                modifier = Modifier.mochiBackdropSource(backdrop).then(dockSource),
                spec = MochiNavDefaults.spec(pushBackdrop = background),
            ) { route ->
                val destination = remember(route) { homeRouteToDetail(route) }
                val containerHost = remember(navigator, route) { MochiContainerHost(route, navigator.sources) }
                restoreOwner {
                    CompositionLocalProvider(LocalMochiContainerHost provides containerHost) {
                        MochiPageMenuHost {
                            Box(Modifier.fillMaxSize().background(background)) {
                                if (destination == null) {
                                    CompositionLocalProvider(
                                        LocalDetailHeaderController provides remember(navigator, route) { navigator.headerOf(route) },
                                        content = root,
                                    )
                                } else {
                                    HomeDetailPage(destination, route, navigator) {
                                        ArtistCatalogHost(destination, navigator, detail)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** El "Ver todo" de un artista se dibuja con la misma pantalla que lo abrió, sea cual sea la pestaña. */
@Composable
private fun ArtistCatalogHost(
    destination: DetailDestination,
    navigator: HomeDetailNavigator,
    detail: @Composable (DetailDestination) -> Unit,
) {
    val catalog = destination as? DetailDestination.ArtistCatalog
    val artist = remember(destination) {
        if (catalog == null) destination else persistedValueToDetail(catalog.artist)
    } ?: return
    val page = remember(navigator, destination) {
        ArtistCatalogPage(title = catalog?.title) { title ->
            navigator.open(DetailDestination.ArtistCatalog(artist.toPersistedValue(), title))
        }
    }
    CompositionLocalProvider(LocalArtistCatalogPage provides page) { detail(artist) }
}

@Composable
private fun HomeDetailPage(
    destination: DetailDestination,
    route: String,
    navigator: HomeDetailNavigator,
    content: @Composable () -> Unit,
) {
    val controller = remember(navigator, route) { navigator.headerOf(route) }
    CompositionLocalProvider(LocalDetailHeaderController provides controller) {
        DetailPageViewModels(host = navigator.host, page = route, backStack = { navigator.navigator.backStack }) {
            DetailEntrance(destination, content)
        }
    }
}

/**
 * La barra, en su propia pila de Mochi: transparente salvo por los botones.
 *
 * Cada página de Mochi se queda con los toques de todo su tamaño, así que la pila no ocupa casi nada y
 * los botones sobresalen de ella: lo que no sea un botón sigue siendo de la página de debajo.
 */
@Composable
private fun HomeDetailBar(
    navigator: HomeDetailNavigator,
    avatar: HomeBarAvatar?,
    backdrop: MochiBackdrop?,
    restoreOwner: @Composable (@Composable () -> Unit) -> Unit,
) {
    CompositionLocalProvider(LocalMochiBackdrop provides (backdrop ?: LocalMochiBackdrop.current)) {
        MochiNavHost(
            navigator = navigator.bar,
            modifier = Modifier.height(1.dp),
            spec = MochiNavDefaults.spec(scrim = Color.Transparent, pushBackdrop = Color.Transparent),
            windowGlass = false,
        ) { route ->
            val destination = remember(route) { homeRouteToDetail(route) }
            val controller = remember(navigator, route) { navigator.headerOf(route) }
            DisposableEffect(navigator, route) { onDispose { navigator.releaseHeader(route) } }
            val onBack = { (controller.current?.onBack ?: navigator::pop)() }
            restoreOwner {
                Row(
                    modifier = Modifier
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .statusBarsPadding()
                        .padding(start = 20.dp, top = 20.dp, end = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(BarSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // SoundlyCloudScreen dibuja su propio botón de volver.
                    if (destination != null && destination !is DetailDestination.CloudHome) {
                        DetailBarItems(destination, controller, navigator, backdrop, onBack)
                    } else {
                        Spacer(Modifier.weight(1f))
                        controller.tabFilter?.let { filter ->
                            if (avatar != null && !navigator.isNotEmpty()) {
                                DisposableEffect(avatar, filter) {
                                    avatar.floatingFilter = filter
                                    onDispose { if (avatar.floatingFilter === filter) avatar.floatingFilter = null }
                                }
                            }
                            TabFilterMenu(filter, Modifier.graphicsLayer { alpha = if (avatar == null || avatar.visible()) 1f else 0f })
                        }
                    }
                    avatar?.button?.invoke(Modifier.graphicsLayer { alpha = if (avatar.visible()) 1f else 0f })
                }
            }
        }
    }
}

@Composable
private fun RowScope.DetailBarItems(
    destination: DetailDestination,
    controller: DetailHeaderController,
    navigator: HomeDetailNavigator,
    backdrop: MochiBackdrop?,
    onBack: () -> Unit,
) {
    val registration = controller.current
    val transitioning by remember(navigator) {
        derivedStateOf { navigator.bar.isTransitioning || navigator.navigator.isTransitioning }
    }
    MochiBackButton(onClick = onBack)
    Box(Modifier.weight(1f)) {
        if (registration != null) DetailTitlePill(registration, transitioning, backdrop)
    }
    // La pantalla se registra al cargar, tras la animación; el botón debe estar desde el primer frame
    // para poder brotar del avatar.
    val options = registration?.options?.invoke()
    if (options?.isNotEmpty() ?: destination.hasOptions) {
        DetailOptionsMenu(options.orEmpty(), controller)
    }
}

private val DetailDestination.hasOptions: Boolean
    get() = when (this) {
        is DetailDestination.Album,
        is DetailDestination.CloudAlbum,
        is DetailDestination.Artist,
        is DetailDestination.CloudArtist,
        is DetailDestination.ArtistCatalog,
        is DetailDestination.Playlist,
        is DetailDestination.CloudPlaylist,
        is DetailDestination.Folder,
        is DetailDestination.SearchCollection,
        is DetailDestination.Account,
        -> true
        else -> false
    }

/** El título aparece cuando el nombre del hero ya no se ve por el scroll. */
@Composable
private fun DetailTitlePill(
    registration: DetailHeaderRegistration,
    transitioning: Boolean,
    backdrop: MochiBackdrop?,
) {
    val reveal: () -> Float = remember(registration) {
        { ((registration.scrollProgress() - 0.35f) / 0.5f).coerceIn(0f, 1f) }
    }
    // El título viaja con su página: se retira durante la transición para no cruzar los botones fijos.
    val settled = animateFloatAsState(
        targetValue = if (transitioning) 0f else 1f,
        animationSpec = tween(durationMillis = 140),
        label = "detailTitleSettled",
    )
    val visible by remember(reveal) { derivedStateOf { reveal() * settled.value > 0.001f } }
    if (!visible || registration.title.isBlank()) return

    SoundlyMochiSurface(
        modifier = Modifier
            .graphicsLayer {
                val progress = reveal() * settled.value
                alpha = progress
                scaleX = 0.9f + 0.1f * progress
                scaleY = scaleX
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .height(MochiButtonDefaults.BarItemSize),
        shape = MochiCapsule,
        cornerRadius = MochiButtonDefaults.BarItemSize / 2,
        surfaceColor = MaterialTheme.colorScheme.surface,
        backdrop = backdrop,
        solidAlpha = 0.94f,
        contentAlignment = Alignment.Center,
    ) {
        MochiBlurText(
            text = registration.title,
            modifier = Modifier.padding(horizontal = 16.dp),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DetailOptionsMenu(options: List<DetailHeaderOption>, controller: DetailHeaderController) {
    var expanded by remember { mutableStateOf(false) }
    val currentOptions by rememberUpdatedState(options)
    val description = stringResource(R.string.cd_more_options)
    val cancelLabel = stringResource(R.string.exit_dialog_cancel)
    val items = remember(options, cancelLabel) {
        options.map { option ->
            MochiItem(
                // El texto completo de la descarga no cabe en el ancho del menú de Mochi.
                label = option.progress?.let { "${(it * 100).roundToInt()}% · $cancelLabel" } ?: option.label,
                destructive = option.isDestructive,
                icon = { tint -> DetailOptionIcon(option, tint) },
            )
        }.toImmutableList()
    }
    // Algunas pantallas abren este menú desde un botón propio.
    var handledRequest by remember { mutableIntStateOf(controller.optionsRequest) }
    LaunchedEffect(controller.optionsRequest) {
        if (controller.optionsRequest != handledRequest) {
            handledRequest = controller.optionsRequest
            expanded = currentOptions.isNotEmpty()
        }
    }
    OpenMenuBackHandler(expanded) { expanded = false }
    MochiBarIconDropdown(
        expanded = expanded,
        onExpandedChange = { expanded = it && currentOptions.isNotEmpty() },
        items = items,
        onItemClick = { index ->
            expanded = false
            currentOptions.getOrNull(index)?.onClick?.invoke()
        },
        modifier = Modifier.semantics { contentDescription = description },
        navId = OPTIONS_NAV_ID,
        contentKey = "more",
    ) {
        Icon(
            imageVector = Icons.Rounded.MoreHoriz,
            contentDescription = null,
            tint = MochiTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** Con una descarga en curso, el icono (cancelar) queda rodeado por un anillo de progreso. */
@Composable
private fun DetailOptionIcon(option: DetailHeaderOption, tint: Color) {
    val progress = option.progress
    if (progress == null) {
        Icon(option.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        return
    }
    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxSize(),
            color = tint,
            trackColor = tint.copy(alpha = 0.2f),
            strokeWidth = 2.dp,
        )
        Icon(option.icon, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
    }
}
