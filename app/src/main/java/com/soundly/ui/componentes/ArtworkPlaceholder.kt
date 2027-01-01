package com.soundly.ui.componentes

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import com.soundly.R

/**
 * Imagen de recursos que se decodifica una sola vez por proceso.
 *
 * `painterResource` decodifica el PNG en el hilo principal una vez por cada ítem nuevo que entra al viewport en
 * `LazyColumn`/`LazyRow`. Compartir un único `BitmapPainter` evita decenas de decodificaciones redundantes durante
 * el scroll. [preloadSharedPainters] las adelanta en segundo plano.
 *
 * @param sampleSize divide el tamaño al decodificar, para imágenes mucho mayores que el hueco en el que se pintan.
 */
private class SharedBitmapPainter(@DrawableRes private val id: Int, private val sampleSize: Int = 1) {
    @Volatile
    private var cached: BitmapPainter? = null

    fun get(resources: Resources): BitmapPainter = cached ?: synchronized(this) {
        cached ?: decode(resources).also { cached = it }
    }

    private fun decode(resources: Resources): BitmapPainter {
        val options = BitmapFactory.Options().apply {
            // Sin escalar por densidad: los PNG están en `drawable/` y crecerían varias veces.
            inScaled = false
            inSampleSize = sampleSize
        }
        return BitmapPainter(BitmapFactory.decodeResource(resources, id, options).asImageBitmap())
    }
}

private val carga = SharedBitmapPainter(R.drawable.carga)

/** 1024 px en origen. A 512 px cubre las tarjetas de 162 dp y ocupa 1 MB en vez de 4. */
private val playlistFavicon = SharedBitmapPainter(R.drawable.playlist_favicon, sampleSize = 2)

/** 1024 px para una marca de agua de 18 dp: a 128 px sobra y no se dentea al reducirla. */
private val monoLogo = SharedBitmapPainter(R.drawable.mono_soundly_logo, sampleSize = 8)

@Composable
private fun rememberShared(shared: SharedBitmapPainter): Painter {
    val resources = LocalContext.current.resources
    return remember(shared, resources) { shared.get(resources) }
}

/** Carátula de fallback `R.drawable.carga`. */
@Composable
internal fun rememberCargaPainter(): Painter = rememberShared(carga)

/** Carátula de las playlists sin imagen, `R.drawable.playlist_favicon`. */
@Composable
internal fun rememberPlaylistFaviconPainter(): Painter = rememberShared(playlistFavicon)

/** Logo de un color para marcas de agua pequeñas. */
@Composable
internal fun rememberMonoLogoWatermarkPainter(): Painter = rememberShared(monoLogo)

/** Decodifica por adelantado las imágenes compartidas. Llamar fuera del hilo principal. */
internal fun preloadSharedPainters(resources: Resources) {
    monoLogo.get(resources)
    carga.get(resources)
    playlistFavicon.get(resources)
}
