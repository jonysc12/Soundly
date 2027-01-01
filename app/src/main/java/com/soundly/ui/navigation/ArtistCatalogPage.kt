package com.soundly.ui.navigation

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * "Ver todo" de un artista como página propia. La provee el host de detalles, así que se abre igual
 * desde cualquier pantalla: [title] es la sección que ocupa la página, o `null` en la del artista.
 */
@Immutable
internal class ArtistCatalogPage(
    val title: String?,
    val open: (title: String) -> Unit,
)

internal val LocalArtistCatalogPage = staticCompositionLocalOf<ArtistCatalogPage?> { null }
