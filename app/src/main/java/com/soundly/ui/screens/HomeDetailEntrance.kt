package com.soundly.home.ui

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.feature.library.components.DetailBackgroundHeader
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.containerTransformCover
import com.soundly.ui.screens.accounts.AccountCenterRoute
import com.soundly.ui.screens.accounts.AccountDetailDestination
import com.soundly.ui.screens.accounts.decodeAccountRoute
import kotlin.math.abs
import kotlin.math.roundToInt
import ui.feice.mochi.anim.MochiMotionTokens
import ui.feice.mochi.navigation.rememberMochiNavSettled

private const val COVER_ASPECT_RATIO = 0.88f
private const val ARTIST_ASPECT_RATIO = 0.84f
private const val CATALOG_ASPECT_RATIO = 1.4f

/** Desvío máximo, en fracción del ancho, para dar la página por colocada: unos 5 px. */
private const val ARRIVED_TOLERANCE = 0.005f

/**
 * Entrada de un detalle: mientras la página se mueve solo se dibuja una versión ligera (portada ya en
 * memoria, título y huecos). La pantalla real —ViewModels, consultas, paleta, listas— se compone en
 * cuanto la página llega a su sitio y aparece fundiéndose sobre ella.
 *
 * No se espera al final de la transición de Mochi: incluye la cola del muelle y el rebote de los
 * botones, imperceptibles, que casi duplican la espera.
 */
@Composable
internal fun DetailEntrance(
    destination: DetailDestination,
    content: @Composable () -> Unit,
) {
    val settled by rememberMochiNavSettled()
    // Al volver a esta página, o al restaurar el proceso, no se repite la entrada.
    var loaded by rememberSaveable { mutableStateOf(settled) }
    val reveal = remember { Animatable(if (loaded) 1f else 0f) }
    val placeholderVisible by remember { derivedStateOf { reveal.value < 1f } }

    var pageCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(Unit) {
        while (!loaded) {
            withFrameNanos { }
            loaded = settled || pageCoordinates?.hasArrived() == true
        }
    }
    LaunchedEffect(loaded) {
        if (!loaded || reveal.value == 1f) return@LaunchedEffect
        // El primer frame compone la pantalla; el fundido empieza después para no perder pasos.
        withFrameNanos { }
        reveal.animateTo(1f, MochiMotionTokens.Fade)
    }

    Box(Modifier.fillMaxSize().onPlaced { pageCoordinates = it }) {
        if (placeholderVisible) DetailEntrancePlaceholder(destination)
        if (loaded) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }) { content() }
        }
    }
}

/** La página ocupa ya la ventana de lado a lado, venga deslizándose o creciendo desde una tarjeta. */
private fun LayoutCoordinates.hasArrived(): Boolean {
    if (!isAttached || size.width == 0) return false
    val host = findRootCoordinates()
    val left = host.localPositionOf(this, Offset.Zero).x
    val right = host.localPositionOf(this, Offset(size.width.toFloat(), 0f)).x
    val tolerance = size.width * ARRIVED_TOLERANCE
    return abs(left) <= tolerance && abs(right - size.width) <= tolerance
}

private data class EntranceHero(val title: String, val coverUrl: String?, val aspectRatio: Float)

private fun DetailDestination.entranceHero(): EntranceHero? = when (this) {
    is DetailDestination.Album -> EntranceHero("", null, COVER_ASPECT_RATIO)
    is DetailDestination.Playlist -> EntranceHero("", null, COVER_ASPECT_RATIO)
    is DetailDestination.CloudAlbum -> EntranceHero(title, thumbnailUrl, COVER_ASPECT_RATIO)
    is DetailDestination.CloudPlaylist -> EntranceHero(title, thumbnailUrl, COVER_ASPECT_RATIO)
    is DetailDestination.SearchCollection -> EntranceHero(title, thumbnailUrl, COVER_ASPECT_RATIO)
    is DetailDestination.Artist -> EntranceHero("", null, ARTIST_ASPECT_RATIO)
    is DetailDestination.ArtistCatalog -> EntranceHero(title, null, CATALOG_ASPECT_RATIO)
    is DetailDestination.CloudArtist -> EntranceHero("", thumbnailUrl, ARTIST_ASPECT_RATIO)
    is DetailDestination.Account -> (decodeAccountRoute(route) as? AccountCenterRoute.Detail)?.destination?.entranceHero()
    is DetailDestination.Folder -> EntranceHero(path.trimEnd('/').substringAfterLast('/'), null, COVER_ASPECT_RATIO)
    is DetailDestination.Mood,
    is DetailDestination.CloudHome,
    is DetailDestination.NewReleases,
    is DetailDestination.Rankings,
    is DetailDestination.MoodsGenres,
    is DetailDestination.Podcasts,
    -> null
}

private fun AccountDetailDestination.entranceHero(): EntranceHero = when (this) {
    is AccountDetailDestination.Playlist ->
        EntranceHero(playlist.name, playlist.artworkUri?.toString(), COVER_ASPECT_RATIO)
    is AccountDetailDestination.Album -> EntranceHero(title.orEmpty(), thumbnailUrl, COVER_ASPECT_RATIO)
    is AccountDetailDestination.Artist -> EntranceHero("", thumbnailUrl, ARTIST_ASPECT_RATIO)
}

@Composable
private fun DetailEntrancePlaceholder(destination: DetailDestination) {
    val background = MaterialTheme.colorScheme.background
    val hero = remember(destination) { destination.entranceHero() }
    val handedCover = remember(destination) { containerTransformCover(destination.transitionKey) }

    Box(Modifier.fillMaxSize().background(background)) {
        if (hero == null) {
            PlaceholderRows(Modifier.statusBarsPadding().padding(top = 96.dp))
            return@Box
        }
        val widthPx = LocalWindowInfo.current.containerSize.width
        val heroHeightPx = (widthPx / hero.aspectRatio).roundToInt()
        val coverUri = remember(hero) { hero.coverUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse) }
        // Sin portada conocida, el encabezado pintaría la imagen genérica gris.
        if (coverUri != null || handedCover != null) {
            CompositionLocalProvider(LocalActiveContainerCover provides handedCover) {
                DetailBackgroundHeader(
                    artUri = coverUri,
                    backgroundColorProvider = { background },
                    scrollProgress = { 0f },
                    headerHeightPx = heroHeightPx,
                )
            }
        }
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(with(LocalDensity.current) { heroHeightPx.toDp() })) {
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 28.dp),
                ) {
                    if (hero.title.isNotBlank()) {
                        Text(
                            text = hero.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    PlaceholderBlock(Modifier.size(width = 88.dp, height = 16.dp))
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaceholderBlock(Modifier.size(48.dp), CircleShape)
                PlaceholderBlock(Modifier.size(width = 128.dp, height = 48.dp), CircleShape)
                PlaceholderBlock(Modifier.size(48.dp), CircleShape)
            }
            // Las filas de canciones llevan delante su número.
            PlaceholderRows(Modifier.padding(start = 28.dp, top = 14.dp))
        }
    }
}

@Composable
private fun PlaceholderRows(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        repeat(6) { index ->
            Row(Modifier.height(76.dp), verticalAlignment = Alignment.CenterVertically) {
                PlaceholderBlock(Modifier.size(60.dp), RoundedCornerShape(16.dp))
                Spacer(Modifier.width(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val titleWidth: Dp = if (index % 2 == 0) 168.dp else 132.dp
                    PlaceholderBlock(Modifier.size(width = titleWidth, height = 14.dp))
                    PlaceholderBlock(Modifier.size(width = 88.dp, height = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun PlaceholderBlock(modifier: Modifier, shape: Shape = RoundedCornerShape(6.dp)) {
    Box(modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), shape))
}
