package com.soundly.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val ShimmerShape6 = RoundedCornerShape(6.dp)
private val ShimmerShape8 = RoundedCornerShape(8.dp)
private val ShimmerShape10 = RoundedCornerShape(10.dp)
private val ShimmerShape12 = RoundedCornerShape(12.dp)
private val ShimmerShape18 = RoundedCornerShape(18.dp)
private val ShimmerShape20 = RoundedCornerShape(20.dp)
private val ShimmerShape24 = RoundedCornerShape(24.dp)
private val ShimmerShape28 = RoundedCornerShape(28.dp)
private val ShimmerShape33 = RoundedCornerShape(33.dp)

private val ShimmerAnimSpec = infiniteRepeatable<Float>(
    animation = tween(durationMillis = 1100, easing = LinearEasing),
    repeatMode = RepeatMode.Restart
)
private val ShimmerOverlayEnter = fadeIn(tween(150))
private val ShimmerOverlayExit = fadeOut(tween(260))

private const val SHIMMER_BAND_WIDTH_PX = 600f

/**
 * Reloj compartido de shimmer para que todos los bloques visibles compartan una única
 * `InfiniteTransition` en lugar de crear decenas de animaciones simultáneas.
 */
val LocalSharedShimmerProgress = compositionLocalOf<State<Float>?> { null }
private val LocalSharedShimmerDemand = compositionLocalOf<ShimmerClockDemand?> { null }

private class ShimmerClockDemand {
    var activeOverlays by mutableIntStateOf(0)
}

private class DelegatingFloatState(initial: State<Float>) : State<Float> {
    var delegate by mutableStateOf(initial)
    override val value: Float get() = delegate.value
}

@Composable
private fun ShimmerClockDriver(
    active: Boolean,
    hostVisible: Boolean,
    demand: ShimmerClockDemand,
    staticState: State<Float>,
    progressState: DelegatingFloatState,
) {
    val running = hostVisible && (active || demand.activeOverlays > 0)
    progressState.delegate = if (running) {
        val transition = rememberInfiniteTransition(label = "shared_shimmer")
        transition.animateFloat(
            initialValue = -2f,
            targetValue = 2f,
            animationSpec = ShimmerAnimSpec,
            label = "shared_shimmer_offset",
        )
    } else {
        staticState
    }
}

@Composable
fun ProvideSharedShimmerClock(
    active: Boolean,
    hostVisible: Boolean = true,
    content: @Composable () -> Unit,
) {
    val staticState = remember { mutableFloatStateOf(-2f) }
    val progressState = remember { DelegatingFloatState(staticState) }
    val demand = remember { ShimmerClockDemand() }
    ShimmerClockDriver(
        active = active,
        hostVisible = hostVisible,
        demand = demand,
        staticState = staticState,
        progressState = progressState,
    )
    CompositionLocalProvider(
        LocalSharedShimmerProgress provides progressState,
        LocalSharedShimmerDemand provides demand,
        content = content,
    )
}

@Composable
private fun rememberShimmerProgress(): State<Float> {
    val shared = LocalSharedShimmerProgress.current
    if (shared != null) return shared
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(
        initialValue = -2f,
        targetValue = 2f,
        animationSpec = ShimmerAnimSpec,
        label = "shimmer_offset"
    )
}

/**
 * Dibuja un efecto shimmer sin asignar `Brush`/`Shader` por frame: crea el gradiente una sola
 * vez en `drawWithCache` y lo desplaza mediante `translate` en la fase de dibujo.
 */
fun Modifier.shimmerEffect(
    baseColor: Color,
    highlightColor: Color,
    progressState: State<Float>,
): Modifier = drawWithCache {
    val brush = Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset.Zero,
        end = Offset(SHIMMER_BAND_WIDTH_PX, 0f)
    )
    onDrawBehind {
        drawRect(color = baseColor)
        val startX = progressState.value * 400f
        translate(left = startX) {
            drawRect(
                brush = brush,
                size = Size(SHIMMER_BAND_WIDTH_PX, size.height)
            )
        }
    }
}

/**
 * Bloque rectangular con efecto shimmer. Base para todos los placeholders.
 */
@Composable
fun ShimmerBlock(
    width: Dp,
    height: Dp,
    shape: Shape = ShimmerShape12,
    modifier: Modifier = Modifier
) {
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val highlight = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
    val progressState = rememberShimmerProgress()
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(shape)
            .shimmerEffect(base, highlight, progressState)
    )
}

/**
 * Fila horizontal ligera de tarjetas esqueleto (canciones / álbumes).
 */
@Composable
fun HomeShimmerCardRow(
    cardCount: Int = 4,
    cardSize: Dp = 160.dp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(cardCount) {
            Column {
                ShimmerBlock(width = cardSize, height = cardSize, shape = ShimmerShape20)
                Spacer(Modifier.height(8.dp))
                ShimmerBlock(width = cardSize * 0.78f, height = 14.dp, shape = ShimmerShape6)
                Spacer(Modifier.height(4.dp))
                ShimmerBlock(width = cardSize * 0.52f, height = 11.dp, shape = ShimmerShape6)
            }
        }
    }
}

/**
 * Sección esqueleto completa: título + fila de tarjetas.
 */
@Composable
fun HomeShimmerSection(
    modifier: Modifier = Modifier,
    cardCount: Int = 4,
    cardSize: Dp = 160.dp
) {
    Column(modifier = modifier) {
        ShimmerBlock(
            width = 150.dp,
            height = 22.dp,
            shape = ShimmerShape8,
            modifier = Modifier.padding(start = 24.dp)
        )
        Spacer(Modifier.height(12.dp))
        HomeShimmerCardRow(cardCount = cardCount, cardSize = cardSize)
        Spacer(Modifier.height(24.dp))
    }
}

/* ------------------------------------------------------------------------------------------------
 * Helpers del skeleton del Home
 * ---------------------------------------------------------------------------------------------- */

/** Bloque que ocupa el ancho disponible (para líneas de texto dentro de columnas con `weight`). */
@Composable
fun ShimmerFill(
    height: Dp,
    fraction: Float = 1f,
    shape: Shape = ShimmerShape6,
    modifier: Modifier = Modifier
) {
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val highlight = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
    val progressState = rememberShimmerProgress()
    Box(
        modifier = modifier
            .fillMaxWidth(fraction)
            .height(height)
            .clip(shape)
            .shimmerEffect(base, highlight, progressState)
    )
}

/** Título de sección (barra gris alineada al padding del Home). */
@Composable
fun ShimmerSectionTitle(width: Dp) {
    ShimmerBlock(
        width = width,
        height = 22.dp,
        shape = ShimmerShape8,
        modifier = Modifier.padding(start = 24.dp)
    )
}

/** Fila de chips de modos (mismo alto, radio y separación que los OptionPill reales). */
@Composable
fun ShimmerChipRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        repeat(4) { index ->
            val chipWidth = when (index) {
                0 -> 56.dp
                1 -> 78.dp
                2 -> 68.dp
                else -> 88.dp
            }
            ShimmerBlock(width = chipWidth, height = 42.dp, shape = ShimmerShape20)
        }
    }
}

/** Tarjeta ancha estilo `HomeItemCancion` (playlists y canciones rápidas). */
@Composable
fun ShimmerWideItem(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShimmerBlock(width = 60.dp, height = 60.dp, shape = ShimmerShape18)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            ShimmerFill(height = 14.dp, fraction = 0.9f)
            Spacer(Modifier.height(6.dp))
            ShimmerFill(height = 11.dp, fraction = 0.55f)
        }
    }
}

/* ------------------------------------------------------------------------------------------------
 * Secciones espejo del Home online (misma estructura y medidas que el contenido real)
 * ---------------------------------------------------------------------------------------------- */

/** Sección 1 — Playlists: parrilla 2 columnas de `HomeItemCancion` (sin título, como en el Home). */
@Composable
fun ShimmerPlaylistGrid(rows: Int = 2, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ShimmerWideItem(modifier = Modifier.weight(1f))
                ShimmerWideItem(modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Sección 2 — Canciones: 2 columnas de 3 filas estilo `ItemCancion` (carátula 60 dp + textos). */
@Composable
fun ShimmerSongColumns(columns: Int = 2, rowsPerColumn: Int = 3, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(columns) {
            Column(
                modifier = Modifier.width(320.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(rowsPerColumn) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp, horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ShimmerBlock(width = 60.dp, height = 60.dp, shape = ShimmerShape18)
                        Spacer(Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            ShimmerFill(height = 14.dp, fraction = 0.85f)
                            Spacer(Modifier.height(6.dp))
                            ShimmerFill(height = 11.dp, fraction = 0.5f)
                        }
                    }
                }
            }
        }
    }
}

/** Sección 3 — Álbumes: carrusel grande con recorte del siguiente elemento. */
@Composable
fun ShimmerAlbumCarousel(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ShimmerBlock(width = 200.dp, height = 200.dp, shape = ShimmerShape33)
        ShimmerBlock(width = 200.dp, height = 200.dp, shape = ShimmerShape33)
    }
}

/** Sección 4 — Artistas: tarjetas anchas con avatar circular y lista de canciones. */
@Composable
fun ShimmerArtistCards(count: Int = 2, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        repeat(count) {
            Column(
                modifier = Modifier
                    .width(320.dp)
                    .clip(ShimmerShape28)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f))
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ShimmerBlock(width = 76.dp, height = 76.dp, shape = CircleShape)
                    Column(modifier = Modifier.weight(1f)) {
                        ShimmerFill(height = 18.dp, fraction = 0.7f)
                        Spacer(Modifier.height(6.dp))
                        ShimmerFill(height = 12.dp, fraction = 0.4f)
                    }
                }
                repeat(3) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ShimmerBlock(width = 40.dp, height = 40.dp, shape = ShimmerShape10)
                        Column(modifier = Modifier.weight(1f)) {
                            ShimmerFill(height = 13.dp, fraction = 0.8f)
                            Spacer(Modifier.height(5.dp))
                            ShimmerFill(height = 11.dp, fraction = 0.45f)
                        }
                    }
                }
            }
        }
    }
}

/** Sección 5 — Selecciones rápidas: fila de tarjetas anchas de 2 columnas. */
@Composable
fun ShimmerWideItemRow(itemCount: Int = 4, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .padding(start = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(itemCount) {
            ShimmerWideItem(modifier = Modifier.width(300.dp))
        }
    }
}

/* ------------------------------------------------------------------------------------------------
 * Shimmers individuales por sección e ítem para carga progresiva 1-a-1 en HomePage
 * ---------------------------------------------------------------------------------------------- */

/** Placeholder shimmer para el header de usuario mientras `uiState.isLoading` es true. */
@Composable
fun ShimmerUserHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ShimmerBlock(width = 210.dp, height = 30.dp, shape = ShimmerShape8)
    }
}

/** Sección shimmer individual para canciones en columnas (título + columnas de canciones). */
@Composable
fun ShimmerSongColumnsSection(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        ShimmerSectionTitle(width = 120.dp)
        Spacer(Modifier.height(12.dp))
        ShimmerSongColumns()
        Spacer(Modifier.height(24.dp))
    }
}

/** Sección shimmer individual para carrusel de álbumes (título + carrusel). */
@Composable
fun ShimmerAlbumCarouselSection(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        ShimmerSectionTitle(width = 90.dp)
        Spacer(Modifier.height(12.dp))
        ShimmerAlbumCarousel()
        Spacer(Modifier.height(24.dp))
    }
}

/** Sección shimmer individual para tarjetas de artistas (título + tarjetas). */
@Composable
fun ShimmerArtistCardsSection(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        ShimmerSectionTitle(width = 100.dp)
        Spacer(Modifier.height(12.dp))
        ShimmerArtistCards()
        Spacer(Modifier.height(24.dp))
    }
}

/** Sección shimmer individual para selecciones rápidas (título + fila de tarjetas anchas). */
@Composable
fun ShimmerWideItemRowSection(modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        ShimmerSectionTitle(width = 170.dp)
        Spacer(Modifier.height(12.dp))
        ShimmerWideItemRow()
        Spacer(Modifier.height(24.dp))
    }
}

/** Esqueleto shimmer equivalente a `HomeRecentsSection` (filas compactas o tarjetas). */
@Composable
fun ShimmerRecentsSection(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShimmerBlock(width = 128.dp, height = 22.dp, shape = ShimmerShape8)
            ShimmerBlock(width = 64.dp, height = 28.dp, shape = CircleShape)
        }
        Spacer(Modifier.height(12.dp))
        ShimmerSongColumns(columns = 2, rowsPerColumn = 3)
    }
}

/** Esqueleto shimmer de la cuadrícula 2x2 de playlists del usuario en modo offline. */
@Composable
fun ShimmerPlaylistGridSection(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
    ) {
        ShimmerSectionTitle(width = 140.dp)
        Spacer(Modifier.height(12.dp))
        ShimmerPlaylistGrid(rows = 2)
    }
}

/** Esqueleto shimmer de la cuadrícula 2x2 de Explorar. */
@Composable
fun ShimmerExploreGridSection(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 16.dp),
    ) {
        ShimmerSectionTitle(width = 110.dp)
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            repeat(2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    repeat(2) {
                        ShimmerFill(
                            height = 120.dp,
                            fraction = 1f,
                            shape = ShimmerShape24,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Capa shimmer por ítem para superponer sobre carátulas mientras Coil carga la imagen.
 * Se desvanece suavemente cuando `visible` pasa a false.
 */
@Composable
fun ShimmerItemOverlay(
    visible: Boolean,
    shape: Shape = ShimmerShape20,
    modifier: Modifier = Modifier
) {
    // Si la carátula ya empieza en caché (visible = false desde el primer frame), evitamos crear
    // nodos de DisposableEffect/Transition/AnimatedVisibility innecesarios en cada tarjeta del Home.
    var everVisible by remember { mutableStateOf(visible) }
    if (visible && !everVisible) everVisible = true
    if (!everVisible) return

    val demand = LocalSharedShimmerDemand.current
    if (visible && demand != null) {
        DisposableEffect(demand) {
            demand.activeOverlays++
            onDispose { demand.activeOverlays-- }
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = ShimmerOverlayEnter,
        exit = ShimmerOverlayExit,
        modifier = modifier
    ) {
        val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        val highlight = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
        val progressState = rememberShimmerProgress()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .shimmerEffect(base, highlight, progressState)
        )
    }
}
