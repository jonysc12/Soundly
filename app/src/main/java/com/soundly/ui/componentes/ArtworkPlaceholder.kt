package com.soundly.ui.componentes

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import com.soundly.R

/**
 * Caché a nivel de proceso para el bitmap de fallback `R.drawable.carga` (PNG).
 *
 * `painterResource(R.drawable.carga)` decodifica el PNG mediante `BitmapFactory.decodeResource`
 * una vez por cada ítem nuevo que entra al viewport en `LazyColumn`/`LazyRow`. Compartir un único
 * `BitmapPainter` evita decenas de decodificaciones redundantes en el hilo principal durante el scroll.
 */
@Volatile
private var cachedCargaPainter: BitmapPainter? = null
private val cargaPainterLock = Any()

private fun getOrLoadCargaPainter(resources: Resources): BitmapPainter {
    cachedCargaPainter?.let { return it }
    return synchronized(cargaPainterLock) {
        cachedCargaPainter ?: BitmapPainter(
            ImageBitmap.imageResource(resources, R.drawable.carga)
        ).also { cachedCargaPainter = it }
    }
}

@Composable
internal fun rememberCargaPainter(): Painter {
    val resources = LocalContext.current.resources
    return remember(resources) { getOrLoadCargaPainter(resources) }
}
