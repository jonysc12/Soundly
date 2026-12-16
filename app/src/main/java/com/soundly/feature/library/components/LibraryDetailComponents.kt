package com.soundly.feature.library.components

import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Artist
import com.soundly.ui.componentes.fadingEdge
import com.soundly.ui.navigation.LocalActiveContainerCover
import com.soundly.ui.navigation.isContainerTransitionActive
import com.soundly.ui.navigation.rememberStableCoverRequest

val SPRING_COLOR_SLOW = spring<Color>(stiffness = Spring.StiffnessVeryLow)

private val SharpCoverFadeMask = Brush.verticalGradient(
    0.00f to Color.Black,
    0.60f to Color.Black,
    0.88f to Color.Transparent,
    1.00f to Color.Transparent
)

private val BlurredCoverFadeMask = Brush.verticalGradient(
    0.00f to Color.Transparent,
    0.50f to Color.Transparent,
    0.72f to Color.Black,
    0.88f to Color.Black,
    0.98f to Color.Transparent,
    1.00f to Color.Transparent
)

@Composable
fun DetailBackgroundHeader(
    artUri: Uri?,
    colors: List<Color> = emptyList(),
    hasColor: Boolean = false,
    isDark: Boolean = false,
    backgroundColor: Color = Color.Transparent,
    scrollProgress: () -> Float,
    headerHeightPx: Int,
    isLandscape: Boolean = false,
    backgroundColorProvider: (() -> Color)? = null,
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val fallbackHeightPx = remember(configuration, density) {
        with(density) { (configuration.screenWidthDp.dp / 0.88f + 132.dp).roundToPx() }
    }
    val effectiveHeaderHeightPx = if (headerHeightPx > 0) headerHeightPx else fallbackHeightPx
    val handedCover = LocalActiveContainerCover.current
    val isMorphActive = isContainerTransitionActive()
    val effectiveArtUri = remember(isMorphActive, handedCover, artUri) {
        if (isMorphActive && handedCover != null) {
            (handedCover as? Uri) ?: (handedCover as? String)?.let(Uri::parse) ?: artUri
        } else {
            artUri ?: (handedCover as? Uri) ?: (handedCover as? String)?.let(Uri::parse)
        }
    }

    // Solo mantiene capa de handoff cuando la transición morph está activa y difiere de artUri.
    val showSeparateHandedLayer = isMorphActive &&
        handedCover != null &&
        handedCover.toString() != effectiveArtUri?.toString()

    // Capa nítida (1000px) y capa de blur en vivo (256px: idéntico visualmente bajo 32.dp blur, 15x menos ancho de banda GPU)
    val sharpHandedRequest = if (showSeparateHandedLayer) {
        rememberStableCoverRequest(model = handedCover, targetSizePx = 1000)
    } else null
    val sharpArtRequest = rememberStableCoverRequest(model = effectiveArtUri, targetSizePx = 1000)

    val blurHandedRequest = if (showSeparateHandedLayer) {
        rememberStableCoverRequest(model = handedCover, targetSizePx = 256)
    } else null
    val blurArtRequest = rememberStableCoverRequest(model = effectiveArtUri, targetSizePx = 256)

    val effectiveBgProvider = backgroundColorProvider ?: { backgroundColor }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { effectiveHeaderHeightPx.toDp() })
            .clipToBounds()
            .graphicsLayer {
                alpha = (1f - scrollProgress() * 1.4f).coerceIn(0f, 1f)
            }
    ) {
        // ── 1. Capa Nítida Principal ──
        CoverImage(
            showSeparateHandedLayer = showSeparateHandedLayer,
            handedCover = handedCover,
            handedRequest = sharpHandedRequest,
            effectiveArtUri = effectiveArtUri,
            artRequest = sharpArtRequest,
            modifier = Modifier
                .fillMaxSize()
                .fadingEdge(SharpCoverFadeMask)
        )

        // ── 2. Capa de Difuminado en vivo optimizada (source 256px + GPU blur 32.dp) ──
        CoverImage(
            showSeparateHandedLayer = showSeparateHandedLayer,
            handedCover = handedCover,
            handedRequest = blurHandedRequest,
            effectiveArtUri = effectiveArtUri,
            artRequest = blurArtRequest,
            modifier = Modifier
                .fillMaxSize()
                .blur(radius = 32.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                .fadingEdge(BlurredCoverFadeMask)
        )

        // ── 3. Gradiente superior + fondo ambiental en fase Draw (0 recomposiciones al animar color) ──
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val h = size.height
                    val w = size.width
                    val topScrimHeight = 110.dp.toPx().coerceAtMost(h * 0.35f)
                    val topScrim = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.35f),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = topScrimHeight
                    )
                    var cachedBgColor = Color.Unspecified
                    var cachedBottomFade: Brush? = null

                    onDrawBehind {
                        val bg = effectiveBgProvider()
                        val bottomFade = if (cachedBottomFade != null && cachedBgColor == bg) {
                            cachedBottomFade!!
                        } else {
                            cachedBgColor = bg
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.48f to Color.Transparent,
                                0.68f to bg.copy(alpha = 0.30f),
                                0.82f to bg.copy(alpha = 0.70f),
                                0.94f to bg.copy(alpha = 0.95f),
                                1.00f to bg,
                                startY = 0f,
                                endY = h
                            ).also { cachedBottomFade = it }
                        }

                        drawRect(
                            brush = topScrim,
                            size = Size(w, topScrimHeight)
                        )
                        drawRect(
                            brush = bottomFade,
                            size = Size(w, h)
                        )
                    }
                }
        )
    }
}

@Composable
private fun CoverImage(
    showSeparateHandedLayer: Boolean,
    handedCover: Any?,
    handedRequest: ImageRequest?,
    effectiveArtUri: Uri?,
    artRequest: ImageRequest?,
    modifier: Modifier = Modifier
) {
    if (!showSeparateHandedLayer) {
        if ((effectiveArtUri != null || handedCover == null) && artRequest != null) {
            val fallbackPainter = if (handedCover != null) null else painterResource(R.drawable.carga)
            AsyncImage(
                model = artRequest,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        } else {
            Box(modifier = modifier)
        }
        return
    }

    Box(modifier = modifier) {
        if (handedRequest != null) {
            AsyncImage(
                model = handedRequest,
                placeholder = null,
                error = null,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (artRequest != null) {
            AsyncImage(
                model = artRequest,
                placeholder = null,
                error = null,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun CollaborativeArtistsStack(
    artists: List<Artist>,
    getArtistArtUri: (Long) -> Uri?,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp
) {
    val context = LocalContext.current
    val placeholderPainter = painterResource(R.drawable.carga)
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        artists.take(3).forEachIndexed { index, artist ->
            val artUri = remember(artist.id) { getArtistArtUri(artist.id) }
            val artRequest = remember(context, artUri) {
                ImageRequest.Builder(context)
                    .data(artUri)
                    .size(48)
                    .crossfade(true)
                    .allowHardware(true)
                    .build()
            }
            Box(
                modifier = Modifier
                    .padding(start = (index * 10).dp)
                    .size(size)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = artRequest,
                    contentDescription = artist.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    placeholder = placeholderPainter,
                    error = placeholderPainter
                )
            }
        }
    }
}
