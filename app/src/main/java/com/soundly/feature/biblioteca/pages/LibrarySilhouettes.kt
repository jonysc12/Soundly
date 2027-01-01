package com.soundly.feature.biblioteca.pages

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import com.soundly.data.model.Playlist
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.feature.biblioteca.isLikedCollection
import ui.feice.mochi.shape.MochiExpressiveShapes
import ui.feice.mochi.shape.MochiPolygon
import ui.feice.mochi.shape.MochiShapeMorphDefaults
import ui.feice.mochi.shape.rememberMochiMorphShape

/* Lo propio de la Biblioteca sobre las tarjetas de Inicio: cómo reaccionan al pulsarlas y la portada de lo que no tiene. */

internal val LikedAccent = Color(0xFFD9365F)
internal val CreateAccent = Color(0xFF6A4BE8)

/** Los de «Explorar» en Inicio. */
internal val DownloadsAccent = Color(0xFF1DB954)
internal val FoldersAccent = Color(0xFFFF6D00)
internal val ImportAccent = Color(0xFF2196F3)
private val AutoAccent = Color(0xFF3B5BDB)

/** Pulsación de una tarjeta. [amount] va de 0 a 1 con el muelle de Mochi y solo se lee al dibujar. */
@Stable
internal class LibraryPress(val source: MutableInteractionSource, private val pressedState: State<Boolean>, private val amountState: State<Float>) {
    val isPressed: Boolean get() = pressedState.value
    val amount: Float get() = amountState.value
}

@Composable
internal fun rememberLibraryPress(): LibraryPress {
    val source = remember { MutableInteractionSource() }
    val pressedState = source.collectIsPressedAsState()
    val pressed by pressedState
    val amountState = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) MochiShapeMorphDefaults.PressDownSpring else MochiShapeMorphDefaults.PressReleaseSpring,
        label = "libraryPress",
    )
    return remember(source) { LibraryPress(source, pressedState, amountState) }
}

/** Forma que se transforma en [pressed] mientras se pulsa. */
@Composable
internal fun rememberPressShape(press: LibraryPress, rest: MochiPolygon, pressed: MochiPolygon): Shape =
    rememberMochiMorphShape(
        target = if (press.isPressed) pressed else rest,
        spec = if (press.isPressed) MochiShapeMorphDefaults.PressDownSpring else MochiShapeMorphDefaults.PressReleaseSpring,
    )

// ────────────────────────────────────────────────────────────────────────────
// Emblemas: portada propia para lo que no tiene
// ────────────────────────────────────────────────────────────────────────────

private val EmblemShapes: List<MochiPolygon> by lazy(LazyThreadSafetyMode.PUBLICATION) {
    with(MochiExpressiveShapes) {
        listOf(Flower, Clover4Leaf, Cookie7Sided, SoftBurst, Clover8Leaf, Sunny, Gem, Cookie4Sided, PuffyDiamond, Bun, Cookie12Sided, Drop)
    }
}

private val EmblemAccents = listOf(
    Color(0xFF6A4BE8), Color(0xFF2E68DB), Color(0xFF0E8A7A), Color(0xFFC7472E), Color(0xFFC03A74),
    Color(0xFFB9680A), Color(0xFF1F86A8), Color(0xFF8E3FC0), Color(0xFF3C8C46), Color(0xFF8A6D1C),
)

/**
 * Portada generada con una forma de Mochi: la misma lista tiene siempre la misma, y dos listas rara vez coinciden.
 * [accent] tiñe también la tarjeta que la enseña.
 */
internal class LibraryEmblemPainter(private val shape: MochiPolygon, val accent: Color, private val figureAlpha: Float = 0.94f) : Painter() {
    private val halo = Path()
    private val figure = Path()
    private var measured = Size.Unspecified
    private var background: Brush? = null

    override val intrinsicSize: Size get() = Size.Unspecified

    override fun DrawScope.onDraw() {
        if (size.minDimension <= 0f) return
        if (size != measured) {
            measured = size
            shape.writePath(halo, size, rotationDegrees = -18f, scaleFactor = 1.12f, aspectFit = true)
            shape.writePath(figure, size, scaleFactor = 0.5f, aspectFit = true)
            background = Brush.linearGradient(
                listOf(lerp(accent, Color.White, 0.14f), lerp(accent, Color.Black, 0.34f)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
        }
        background?.let { drawRect(it) }
        translate(size.width * 0.2f, size.height * 0.22f) { drawPath(halo, Color.White.copy(alpha = 0.10f)) }
        drawPath(figure, Color.White.copy(alpha = figureAlpha))
    }
}

@Composable
internal fun rememberPlaylistEmblem(playlist: Playlist): LibraryEmblemPainter = remember(playlist.id, playlist.name) {
    when {
        playlist.isLikedCollection -> LibraryEmblemPainter(MochiExpressiveShapes.Heart, LikedAccent)
        playlist.id == CacheDownloadRepository.SINGLE_DOWNLOADS_PLAYLIST_ID -> LibraryEmblemPainter(MochiExpressiveShapes.Drop, DownloadsAccent)
        playlist.isAutoGenerated -> LibraryEmblemPainter(MochiExpressiveShapes.VerySunny, AutoAccent)
        else -> emblemFor(playlist.id)
    }
}

@Composable
internal fun rememberEmblem(id: String): LibraryEmblemPainter = remember(id) { emblemFor(id) }

private fun emblemFor(id: String) = LibraryEmblemPainter(
    shape = EmblemShapes[Math.floorMod(emblemHash(id), EmblemShapes.size)],
    accent = EmblemAccents[Math.floorMod(emblemHash(id) ushr 8, EmblemAccents.size)],
)

/** Reparte bien identificadores parecidos: con el hash de String a secas, nombres similares repiten color y forma. */
private fun emblemHash(id: String): Int {
    var hash = id.hashCode()
    hash = (hash xor (hash ushr 16)) * 0x45D9F3B
    hash = (hash xor (hash ushr 16)) * 0x45D9F3B
    return hash xor (hash ushr 16)
}
