package com.soundly.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import android.util.LruCache
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.data.model.Song
import com.soundly.data.repository.MusicRepository
import com.soundly.ui.componentes.Lyrics_fullscreen.resolveActiveLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordina la decodificación de carátulas, paleta de color, cachés visuales LRU y actualización
 * de widgets mediante [PlaybackUiBridge], sin importar ningún símbolo de `com.soundly.ui`.
 */
internal class PlaybackArtworkCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val powerManager: PowerManager,
    private val repository: MusicRepository,
    private val uiBridge: PlaybackUiBridge,
) {
    internal data class CachedVisuals(
        val bitmap: Bitmap,
        val bgColor: Int,
        val gradientSquare: Bitmap?,
        val gradientWide: Bitmap?,
    )

    private val visualCache = LruCache<Uri, CachedVisuals>(6)
    @Volatile
    private var lastVisualArtworkUri: Uri? = null

    private var visualJob: Job? = null
    private var queueArtworksJob: Job? = null
    private var widgetUpdateJob: Job? = null

    private var lastWidgetUpdateMs: Long = 0L
    private var lastWidgetLyricRow = -1
    private var lastWidgetTitle: String? = null
    private var lastWidgetIsPlaying: Boolean = false
    private var lastWidgetArtwork: Uri? = null
    private var lastWidgetArtworkBitmap: Bitmap? = null
    private var lastWidgetFavorite: Boolean = false
    private var lastWidgetShuffle: Boolean = false
    private var lastWidgetRepeat: Int = -1
    private var widgetRevision: Int = 0

    fun refreshWidgetPresenceAsync() {
        scope.launch(Dispatchers.IO) {
            uiBridge.refreshWidgetPresence()
        }
    }

    fun hasWidgetsCached(): Boolean = uiBridge.hasWidgetsCached()

    fun cachedBitmapFor(uri: Uri?): Bitmap? = uri?.let { u ->
        synchronized(visualCache) { visualCache.get(u)?.bitmap }
    }

    fun clearCurrentVisualUri() {
        lastVisualArtworkUri = null
    }

    fun cancelAll() {
        visualJob?.cancel()
        queueArtworksJob?.cancel()
        widgetUpdateJob?.cancel()
        lastVisualArtworkUri = null
    }

    fun processArtworkForTrack(
        artUri: Uri?,
        isTrackTransition: Boolean,
        currentUiState: PlayerUiState,
        activeDispatcherProvider: () -> CoroutineDispatcher,
        onImmediateVisuals: (CachedVisuals?) -> Unit,
        onClearVisuals: () -> Unit,
        onAsyncVisualsReady: (CachedVisuals?) -> Unit,
    ) {
        val hasWidgets = uiBridge.hasWidgetsCached()
        val sameArtworkReady = artUri != null &&
            artUri == lastVisualArtworkUri &&
            currentUiState.artworkBitmap != null &&
            (!hasWidgets || currentUiState.backgroundGradientSquare != null)

        if (sameArtworkReady) return

        visualJob?.cancel()
        lastVisualArtworkUri = artUri

        if (artUri == null) {
            onClearVisuals()
            return
        }

        val cached = synchronized(visualCache) { visualCache.get(artUri) }
        if (cached != null && (!hasWidgets || (cached.gradientSquare != null && cached.gradientWide != null))) {
            onImmediateVisuals(cached)
            return
        }

        if (isTrackTransition || artUri != currentUiState.artworkUri) {
            onClearVisuals()
        }

        visualJob = scope.launch(activeDispatcherProvider()) {
            val computed = withContext(Dispatchers.Default) {
                try {
                    val request = ImageRequest.Builder(context)
                        .data(artUri)
                        .size(500, 500)
                        .allowHardware(false)
                        .build()
                    val result = context.imageLoader.execute(request)
                    if (result is SuccessResult) {
                        val bmp = result.drawable.toBitmap()
                        val palette = Palette.from(bmp)
                            .resizeBitmapArea(48 * 48)
                            .maximumColorCount(16)
                            .generate()
                        val bgColor = palette.getDarkVibrantColor(
                            palette.getDominantColor(0xFF121212.toInt())
                        )
                        val accentColor = palette.vibrantSwatch?.rgb
                            ?: palette.dominantSwatch?.rgb
                            ?: palette.mutedSwatch?.rgb
                        uiBridge.onArtworkExtracted(artUri, accentColor, bmp)
                        val needGradients = uiBridge.hasWidgetsCached()
                        val gradientSquare: Bitmap?
                        val gradientWide: Bitmap?
                        if (needGradients) {
                            val startColor = ColorUtils.blendARGB(bgColor, Color.WHITE, 0.25f)
                            val endColor = ColorUtils.blendARGB(bgColor, Color.BLACK, 0.15f)
                            gradientSquare = createVisualBackground(startColor, endColor, 500, 500)
                            gradientWide = createVisualBackground(startColor, endColor, 500, 240)
                        } else {
                            gradientSquare = null
                            gradientWide = null
                        }
                        CachedVisuals(bmp, bgColor, gradientSquare, gradientWide).also {
                            synchronized(visualCache) { visualCache.put(artUri, it) }
                        }
                    } else null
                } catch (c: CancellationException) {
                    throw c
                } catch (e: Exception) {
                    Log.e("PlaybackArtwork", "Visual processing error", e)
                    null
                }
            }

            if (lastVisualArtworkUri != artUri) return@launch
            onAsyncVisualsReady(computed)
        }
    }

    fun loadQueueArtworks(
        playlist: List<Song>,
        currentIndex: Int,
        existingSnapshot: Map<Long, Bitmap>,
        activeDispatcherProvider: () -> CoroutineDispatcher,
        onArtworksUpdated: (Map<Long, Bitmap>) -> Unit,
    ) {
        queueArtworksJob?.cancel()
        if (!uiBridge.hasWidgetsCached()) return
        val nextItems = playlist.drop(currentIndex + 1).take(10)
        if (nextItems.isEmpty()) return
        queueArtworksJob = scope.launch(Dispatchers.IO) {
            val boundedArtworks = LinkedHashMap<Long, Bitmap>(nextItems.size)
            nextItems.forEach { song ->
                val existing = existingSnapshot[song.id]
                if (existing != null) {
                    boundedArtworks[song.id] = existing
                } else {
                    val artData: Any = song.thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: repository.getAlbumArtUri(song.albumId)
                    try {
                        val request = ImageRequest.Builder(context)
                            .data(artData)
                            .size(150, 150)
                            .allowHardware(true)
                            .build()
                        val result = context.imageLoader.execute(request)
                        if (result is SuccessResult) {
                            boundedArtworks[song.id] = result.drawable.toBitmap()
                        }
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        Log.e("PlaybackArtwork", "Error loading queue artwork for ${song.title}", e)
                    }
                }
            }

            if (boundedArtworks != existingSnapshot) {
                withContext(activeDispatcherProvider()) {
                    onArtworksUpdated(boundedArtworks)
                }
            }
        }
    }

    fun maybeUpdateWidget(stateSnapshot: PlayerUiState, posMs: Long, durMs: Long) {
        if (!uiBridge.hasWidgetsCached()) return

        val now = System.currentTimeMillis()
        val titleChanged = lastWidgetTitle != stateSnapshot.title
        val playStateChanged = lastWidgetIsPlaying != stateSnapshot.isPlaying
        val artworkChanged = lastWidgetArtwork != stateSnapshot.artworkUri
        val artworkBitmapChanged = lastWidgetArtworkBitmap != stateSnapshot.artworkBitmap
        val favChanged = lastWidgetFavorite != stateSnapshot.isCurrentSongFavorite
        val shuffleChanged = lastWidgetShuffle != stateSnapshot.isShuffleEnabled
        val repeatChanged = lastWidgetRepeat != stateSnapshot.repeatMode

        // La letra cambia de línea a su ritmo: sin esto el widget la enseñaría hasta dos segundos tarde.
        val lyricRow = resolveActiveLine(stateSnapshot.lyrics.structuredLines, posMs)
        val lyricChanged = stateSnapshot.isPlaying && lyricRow != lastWidgetLyricRow && now - lastWidgetUpdateMs >= 500L
        val shouldUpdateProgress = stateSnapshot.isPlaying && now - lastWidgetUpdateMs >= 2_000L

        if (titleChanged || playStateChanged || artworkChanged || artworkBitmapChanged ||
            favChanged || shuffleChanged || repeatChanged || lyricChanged || shouldUpdateProgress
        ) {
            lastWidgetUpdateMs = now
            lastWidgetLyricRow = lyricRow
            lastWidgetTitle = stateSnapshot.title
            lastWidgetIsPlaying = stateSnapshot.isPlaying
            lastWidgetArtwork = stateSnapshot.artworkUri
            lastWidgetArtworkBitmap = stateSnapshot.artworkBitmap
            lastWidgetFavorite = stateSnapshot.isCurrentSongFavorite
            lastWidgetShuffle = stateSnapshot.isShuffleEnabled
            lastWidgetRepeat = stateSnapshot.repeatMode
            if (artworkChanged || artworkBitmapChanged) widgetRevision++
            val revSnapshot = widgetRevision

            if (!powerManager.isInteractive) return

            widgetUpdateJob?.cancel()
            widgetUpdateJob = scope.launch(Dispatchers.IO) {
                uiBridge.updateWidget(stateSnapshot, posMs, durMs, revSnapshot)
            }
        }
    }

    private fun createVisualBackground(startColor: Int, endColor: Int, w: Int, h: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply { isAntiAlias = true; isDither = true }

        val gradient = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), startColor, endColor, Shader.TileMode.CLAMP)
        paint.shader = gradient
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        val strokeWidth = 3f
        val radius = 38f
        val borderPaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }
        val borderGradient = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            Color.argb(180, 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP,
        )
        borderPaint.shader = borderGradient

        val inset = strokeWidth / 2f
        canvas.drawRoundRect(
            inset,
            inset,
            w.toFloat() - inset,
            h.toFloat() - inset,
            radius,
            radius,
            borderPaint,
        )

        return bitmap
    }
}
