package com.soundly.feature.biblioteca

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.soundly.feature.home.ShimmerBlock
import com.soundly.feature.home.ShimmerFill

private val OnlineCardSize = 162.dp
private val OnlineCardShape = RoundedCornerShape(20.dp)
private val OnlineRowPadding = PaddingValues(horizontal = 20.dp)
private val TextBarShape = RoundedCornerShape(6.dp)
private val OfflineThumbShape = RoundedCornerShape(16.dp)

@Composable
fun ShimmerBibliotecaHeaderRow(
    titleWidth: Int = 132,
    showActionPill: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShimmerBlock(
            width = titleWidth.dp,
            height = 22.dp,
            shape = RoundedCornerShape(8.dp),
        )
        if (showActionPill) {
            ShimmerBlock(
                width = 76.dp,
                height = 32.dp,
                shape = CircleShape,
            )
        }
    }
}

/** Esqueleto shimmer de la fila horizontal de Playlists (portadas cuadradas con 2 líneas de texto). */
@Composable
fun ShimmerBibliotecaPlaylistsRow(
    modifier: Modifier = Modifier,
    count: Int = 4,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ShimmerBibliotecaHeaderRow(titleWidth = 112, showActionPill = true)
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = OnlineRowPadding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            userScrollEnabled = false,
        ) {
            items(
                count = count,
                key = { idx -> "bib_playlist_shimmer_$idx" },
                contentType = { "bib_playlist_shimmer" },
            ) { idx ->
                Column(modifier = Modifier.width(OnlineCardSize)) {
                    ShimmerBlock(
                        width = OnlineCardSize,
                        height = OnlineCardSize,
                        shape = OnlineCardShape,
                    )
                    Spacer(Modifier.height(10.dp))
                    ShimmerFill(
                        height = 15.dp,
                        fraction = if (idx % 2 == 0) 0.82f else 0.68f,
                        shape = TextBarShape,
                    )
                    Spacer(Modifier.height(6.dp))
                    ShimmerFill(
                        height = 12.dp,
                        fraction = if (idx % 2 == 0) 0.52f else 0.44f,
                        shape = TextBarShape,
                    )
                }
            }
        }
    }
}

/** Esqueleto shimmer de la fila horizontal de Carpetas locales en Biblioteca Online. */
@Composable
fun ShimmerBibliotecaFoldersRow(
    modifier: Modifier = Modifier,
    count: Int = 3,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ShimmerBibliotecaHeaderRow(titleWidth = 104, showActionPill = false)
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = OnlineRowPadding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            userScrollEnabled = false,
        ) {
            items(
                count = count,
                key = { idx -> "bib_folder_shimmer_$idx" },
                contentType = { "bib_folder_shimmer" },
            ) { idx ->
                Column(modifier = Modifier.width(OnlineCardSize)) {
                    ShimmerBlock(
                        width = OnlineCardSize,
                        height = OnlineCardSize,
                        shape = OnlineCardShape,
                    )
                    Spacer(Modifier.height(10.dp))
                    ShimmerFill(
                        height = 15.dp,
                        fraction = if (idx % 2 == 0) 0.74f else 0.62f,
                        shape = TextBarShape,
                    )
                    Spacer(Modifier.height(6.dp))
                    ShimmerFill(
                        height = 12.dp,
                        fraction = 0.45f,
                        shape = TextBarShape,
                    )
                }
            }
        }
    }
}

/** Esqueleto shimmer de Suscripciones (avatares circulares de 162dp con nombre centrado). */
@Composable
fun ShimmerBibliotecaSubscriptionsRow(
    modifier: Modifier = Modifier,
    count: Int = 4,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ShimmerBibliotecaHeaderRow(titleWidth = 148, showActionPill = false)
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = OnlineRowPadding,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            userScrollEnabled = false,
        ) {
            items(
                count = count,
                key = { idx -> "bib_sub_shimmer_$idx" },
                contentType = { "bib_sub_shimmer" },
            ) { idx ->
                Column(
                    modifier = Modifier.width(OnlineCardSize),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ShimmerBlock(
                        width = OnlineCardSize,
                        height = OnlineCardSize,
                        shape = CircleShape,
                    )
                    Spacer(Modifier.height(10.dp))
                    ShimmerFill(
                        height = 15.dp,
                        fraction = if (idx % 2 == 0) 0.72f else 0.58f,
                        shape = TextBarShape,
                    )
                }
            }
        }
    }
}

/** Esqueleto shimmer de Podcasts (tarjetas cuadradas redondeadas + 2 líneas de metadatos). */
@Composable
fun ShimmerBibliotecaPodcastsRow(
    modifier: Modifier = Modifier,
    count: Int = 4,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        ShimmerBibliotecaHeaderRow(titleWidth = 108, showActionPill = false)
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = OnlineRowPadding,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            userScrollEnabled = false,
        ) {
            items(
                count = count,
                key = { idx -> "bib_podcast_shimmer_$idx" },
                contentType = { "bib_podcast_shimmer" },
            ) { idx ->
                Column(modifier = Modifier.width(OnlineCardSize)) {
                    ShimmerBlock(
                        width = OnlineCardSize,
                        height = OnlineCardSize,
                        shape = OnlineCardShape,
                    )
                    Spacer(Modifier.height(10.dp))
                    ShimmerFill(
                        height = 15.dp,
                        fraction = if (idx % 2 == 0) 0.86f else 0.72f,
                        shape = TextBarShape,
                    )
                    Spacer(Modifier.height(6.dp))
                    ShimmerFill(
                        height = 12.dp,
                        fraction = 0.56f,
                        shape = TextBarShape,
                    )
                }
            }
        }
    }
}

/** Fila shimmer equivalente a los ítems de `BibliotecaList` (84dp de carátula + título y subtítulo). */
@Composable
fun ShimmerBibliotecaRowItem(
    circularThumb: Boolean = false,
    titleFraction: Float = 0.65f,
    subtitleFraction: Float = 0.42f,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShimmerBlock(
            width = 84.dp,
            height = 84.dp,
            shape = if (circularThumb) CircleShape else OfflineThumbShape,
        )
        Spacer(Modifier.width(14.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShimmerFill(
                height = 17.dp,
                fraction = titleFraction,
                shape = TextBarShape,
            )
            ShimmerFill(
                height = 13.dp,
                fraction = subtitleFraction,
                shape = TextBarShape,
            )
        }
        Spacer(Modifier.width(12.dp))
        ShimmerBlock(
            width = 20.dp,
            height = 20.dp,
            shape = CircleShape,
        )
    }
}

/** Lista vertical completa shimmer para pestañas de Biblioteca (Playlists, Álbumes, Artistas, Carpetas, Todo). */
@Composable
fun ShimmerBibliotecaListRows(
    count: Int = 6,
    circularThumb: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(count) { idx ->
            ShimmerBibliotecaRowItem(
                circularThumb = circularThumb,
                titleFraction = when (idx % 3) {
                    0 -> 0.72f
                    1 -> 0.56f
                    else -> 0.64f
                },
                subtitleFraction = if (idx % 2 == 0) 0.44f else 0.36f,
            )
        }
    }
}

/** Esqueleto completo para la pestaña "Todo" mientras termina la carga inicial de catálogo/listas. */
@Composable
fun ShimmerBibliotecaTodoContent(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ShimmerBibliotecaHeaderRow(titleWidth = 108)
        ShimmerBibliotecaListRows(count = 3, circularThumb = false)
        ShimmerBibliotecaHeaderRow(titleWidth = 96)
        ShimmerBibliotecaListRows(count = 2, circularThumb = false)
        ShimmerBibliotecaHeaderRow(titleWidth = 102)
        ShimmerBibliotecaListRows(count = 2, circularThumb = true)
    }
}
