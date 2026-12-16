package com.soundly.ui.componentes.canvas

import android.graphics.Matrix
import android.util.Log
import android.view.TextureView
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.soundly.data.canvas.CanvasArtwork
import com.soundly.data.canvas.CanvasCache
import com.soundly.data.canvas.CanvasRepository
import com.soundly.data.canvas.canvasVideoClient
import com.soundly.data.model.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import java.util.Locale

private const val TAG = "CanvasArtworkPlayer"

/**
 * Cuánto tiempo tiene un clip para pintarse en una superficie que acaba de
 * recibir antes de devolver la carátula fija al frente. Suficiente para cubrir
 * un decodificador recreándose en frío, y bastante poco para que un clip que no
 * va a volver no se quede como un agujero.
 */
private const val REPAINT_TIMEOUT_MS = 700L

/**
 * La carátula animada que va encima de la carátula fija de un tema, lista para
 * colgar en cualquiera de los tres reproductores.
 *
 * No dibuja nada mientras no haya clip o mientras el clip no tenga un fotograma
 * en pantalla: la carátula estática se queda debajo todo el tiempo, así que un
 * proveedor lento o caído simplemente deja ver la carátula de siempre en lugar
 * de un hueco negro.
 */
@Composable
fun CanvasArtworkOverlay(
    song: Song?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    /**
     * Cuánto del clip está realmente en pantalla ahora mismo, de 0 a 1.
     *
     * Un llamador que apila una carátula fija debajo del clip necesita esto para
     * quitarla de debajo en el mismo compás: apagar la fija con `1f - esteValor`
     * convierte dos fundidos independientes (el de la fija y el del clip) en un
     * solo cruce, de manera que nunca se ven los dos cambiando a la vez.
     */
    onCoverChanged: (Float) -> Unit = {},
) {
    // En vista previa no hay decodificador: dejar sólo la carátula fija.
    if (LocalInspectionMode.current) return
    val artwork = rememberCanvasArtwork(song) ?: return
    CanvasArtworkPlayer(
        artwork = artwork,
        isPlaying = isPlaying,
        modifier = modifier,
        onCoverChanged = onCoverChanged,
    )
}

/**
 * La carátula animada de [song], o null mientras no se sepa.
 *
 * Pinta primero lo que ya esté en caché — reabrir el reproductor en un tema
 * resuelto hace un minuto no debería volver a esperar la cadena de proveedores —
 * y sólo después sale a la red. Al cambiar de tema se limpia de inmediato, para
 * no dejar un instante el vídeo del tema anterior sobre la carátula nueva.
 */
@Composable
fun rememberCanvasArtwork(song: Song?): CanvasArtwork? {
    val key = song?.id
    var artwork by remember(key) { mutableStateOf(song?.let { CanvasRepository.cached(it) }) }
    LaunchedEffect(key) {
        val current = song ?: run { artwork = null; return@LaunchedEffect }
        artwork = CanvasRepository.cached(current)
        artwork = CanvasRepository.canvasFor(current)
    }
    return artwork
}

/**
 * El vídeo en bucle que reproduce sobre la carátula.
 *
 * Un segundo ExoPlayer deliberadamente discreto: mudo, con la pista de audio
 * desactivada del todo para no descargar siquiera la banda sonora del clip, y
 * sin atributos de audio — tomar el foco aquí atenuaría la música que esto
 * decora. Sigue al transporte, así que pausar el tema detiene también la
 * carátula animada.
 *
 * No se dibuja nada hasta que llega el primer fotograma, y el fundido desde ahí
 * hace que un clip fallido o lento deje simplemente la carátula fija en lugar de
 * destellar un cuadrado negro encima. [CanvasArtwork.fallbackUrl] tiene un
 * intento si la primera codificación no decodifica.
 */
@OptIn(UnstableApi::class)
@Composable
fun CanvasArtworkPlayer(
    artwork: CanvasArtwork,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onCoverChanged: (Float) -> Unit = {},
) {
    val context = LocalContext.current

    var url by remember(artwork) { mutableStateOf(artwork.url) }
    var rendered by remember(artwork) { mutableStateOf(false) }
    // Aspecto del propio clip. Cero hasta que el decodificador lo reporta, que
    // es también la señal de que todavía no hay nada sensato a lo que recortar.
    var clipAspect by remember(artwork) { mutableFloatStateOf(0f) }
    var textureView by remember(artwork) { mutableStateOf<TextureView?>(null) }
    val liveBackdropSink by androidx.compose.runtime.rememberUpdatedState(
        com.soundly.ui.componentes.LocalLiveBackdropBitmapSink.current
    )

    val ownerKey = remember(artwork.url) { "canvas:${artwork.url}" }

    LaunchedEffect(textureView, rendered, isPlaying, ownerKey) {
        val view = textureView ?: return@LaunchedEffect
        var sentInitial = false
        // Doble búfer reutilizable de 24x24: evita asignar un Bitmap nuevo cada 90ms y dispara
        // la actualización de Compose alternando la referencia entre ambos.
        val buffers = arrayOf(
            android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888),
            android.graphics.Bitmap.createBitmap(24, 24, android.graphics.Bitmap.Config.ARGB_8888),
        )
        var bufferIdx = 0
        while (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) {
            val sink = liveBackdropSink
            if (sink != null && rendered && view.isAvailable && view.width >= 8 && view.height >= 8 && (isPlaying || !sentInitial)) {
                val target = buffers[bufferIdx]
                val frame = view.getBitmap(target)
                bufferIdx = 1 - bufferIdx
                sink(ownerKey, frame)
                sentInitial = true
                kotlinx.coroutines.delay(90L)
            } else {
                kotlinx.coroutines.delay(180L)
            }
        }
    }

    DisposableEffect(ownerKey) {
        onDispose {
            liveBackdropSink?.invoke(ownerKey, null)
        }
    }
    // Los fotogramas se cuentan en vez de marcarse, porque [rendered] no puede
    // responder a lo que el repintado de abajo tiene que preguntar: "¿ha llegado
    // un fotograma a *esta* superficie", no "¿ha llegado alguno alguna vez".
    var frameTick by remember(artwork) { mutableIntStateOf(0) }
    // Se incrementa cada vez que a la vista se le entrega una superficie para
    // sustituir a otra que le fue quitada — en la práctica, cada vez que el
    // reproductor cambia de layout o vuelve del segundo plano. No se toca para
    // la primera superficie de todas, que llega sin nada que hacerle.
    var surfaceGeneration by remember(artwork) { mutableIntStateOf(0) }

    val player = remember {
        ExoPlayer.Builder(context)
            // El clip se lee pasando antes por CanvasCache. No es un extra: el
            // bucle depende de ello. ExoPlayer suelta el búfer de cada muestra
            // al consumirla, así que al cerrar la vuelta vuelve a pedir esos
            // bytes, y sin caché esa segunda petición falla y se lleva por
            // delante la carátula animada. Ver CanvasCache.
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    CanvasCache.dataSourceFactory(context, OkHttpDataSource.Factory(canvasVideoClient)),
                ),
            )
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val width = videoSize.width * videoSize.pixelWidthHeightRatio
                clipAspect = if (width.isFinite() && width > 0f && videoSize.height > 0) {
                    width / videoSize.height
                } else 0f
                textureView?.applyCrop(clipAspect)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "el clip falló (${error.errorCodeName}): $url", error)
                // Un reintento, en la otra codificación. Si esa es justo la que
                // ha fallado no queda a dónde ir: dejar la carátula fija en vez
                // de dar vueltas por una URL rota.
                val alternate = artwork.fallbackUrl
                if (alternate != null && alternate != url) {
                    url = alternate
                } else {
                    rendered = false
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(url) {
        rendered = false
        clipAspect = 0f
        val item = MediaItem.Builder().setUri(url)
        mimeTypeOf(url)?.let { item.setMimeType(it) }
        player.setMediaItem(item.build())
        player.prepare()
    }

    LaunchedEffect(url, isPlaying) {
        player.playWhenReady = isPlaying
    }

    // Repintar sobre una superficie que acaba de ser entregada.
    //
    // La SurfaceTexture de una TextureView no sobrevive a todos los cambios de
    // layout ni a todas las idas y venidas del segundo plano, y ExoPlayer no
    // repinta la superficie de reemplazo: ya dio su "primer fotograma" en la
    // vieja. Sin esto, el clip se queda mudo sobre una superficie nueva y vacía,
    // onSurfaceTextureUpdated deja de llegar, la carátula animada se apaga y no
    // vuelve — el clip se vio una vez y nunca más. Mantener la carátula fija
    // mientras tanto, pedirle al decodificador que pinte en su posición actual,
    // y devolver el turno al clip sólo cuando un fotograma confirma que hay
    // píxeles debajo.
    LaunchedEffect(surfaceGeneration) {
        if (surfaceGeneration == 0) return@LaunchedEffect
        rendered = false
        val before = frameTick
        if (player.playbackState != Player.STATE_IDLE) {
            player.seekTo(player.currentPosition)
        }
        delay(REPAINT_TIMEOUT_MS)
        if (frameTick == before) {
            Log.w(TAG, "la superficie nueva no repintó en ${REPAINT_TIMEOUT_MS}ms")
            rendered = false
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (rendered) 1f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "canvasAlpha",
    )

    // Publicar el fundido, píxel a píxel, a quien apile una carátula fija debajo.
    // Continuo y no un flag de "ya está": la fija tiene que apagarse *al ritmo*
    // del clip, no después, o durante el cruce se ven las dos cambiando. El
    // llamador se guarda en un State actualizado para que un lambda recreado en
    // cada recomposición siga escribiendo en el estado vivo del llamador.
    val reportCover by rememberUpdatedState(onCoverChanged)
    LaunchedEffect(Unit) {
        snapshotFlow { alpha }.collect { reportCover(it) }
    }
    DisposableEffect(Unit) {
        onDispose { reportCover(0f) }
    }

    AndroidView(
        factory = { viewContext ->
            TextureView(viewContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                // Fundir en vez de perforar: la carátula fija sigue visible
                // debajo durante el fundido.
                isOpaque = false
                this.alpha = 0f
                player.setVideoTextureView(this)
                // setVideoTextureView instala el listener propio de ExoPlayer, y
                // el reproductor tiene que conservarlo — es como la superficie
                // llega al renderer de vídeo. Así que se envuelve en lugar de
                // reemplazarlo: todo pasa tal cual, y la única llamada que
                // importa aquí se anota de camino.
                val delegate = surfaceTextureListener
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    /** Si la próxima superficie sustituye a una que fue retirada. */
                    private var replacing = false

                    override fun onSurfaceTextureAvailable(
                        surface: android.graphics.SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        delegate?.onSurfaceTextureAvailable(surface, width, height)
                        // La primera superficie no necesita nada: prepare() la pinta.
                        if (!replacing) return
                        replacing = false
                        Log.d(TAG, "superficie recreada (gen $surfaceGeneration), esperando fotograma")
                        surfaceGeneration++
                    }

                    override fun onSurfaceTextureSizeChanged(
                        surface: android.graphics.SurfaceTexture,
                        width: Int,
                        height: Int,
                    ) {
                        delegate?.onSurfaceTextureSizeChanged(surface, width, height)
                        textureView?.applyCrop(clipAspect)
                    }

                    override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                        replacing = true
                        Log.d(TAG, "superficie destruida, rendered=$rendered")
                        // El búfer viejo ya no está, no cuando ExoPlayer reporte
                        // más tarde otro primer fotograma. Devolver la carátula
                        // fija de inmediato para que una superficie de reemplazo
                        // vacía no sea nunca la única capa de carátula visible.
                        rendered = false
                        return delegate?.onSurfaceTextureDestroyed(surface) ?: true
                    }

                    override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {
                        delegate?.onSurfaceTextureUpdated(surface)
                        // Esta llamada es la prueba de que la TextureView actual,
                        // y no alguna superficie destruida antes, contiene un
                        // búfer de vídeo dibujable.
                        if (!rendered) {
                            rendered = true
                            // Sólo en la transición: contar cada fotograma aquí
                            // recompondría el reproductor sesenta veces por
                            // segundo para nada.
                            frameTick++
                            Log.d(TAG, "primer fotograma en la superficie (tick $frameTick, gen $surfaceGeneration)")
                        }
                    }
                }
            }.also { textureView = it }
        },
        update = { view ->
            // Puesta en la vista misma: una capa de alpha de Compose sobre una
            // TextureView no se compone de forma fiable, y es el mismo fundido.
            view.alpha = alpha
            view.applyCrop(clipAspect)
        },
        modifier = modifier,
    )
}

/**
 * Una TextureView estira su contenido a sus propias dimensiones. Compensar con
 * una transformación: cubrir (recortando el sobrante), que es lo que hace
 * encajar el clip con la carátula. Un tamaño desconocido limpia la
 * transformación anterior.
 */
private fun TextureView.applyCrop(clipAspect: Float) {
    val boundsWidth = width
    val boundsHeight = height
    if (boundsWidth <= 0 || boundsHeight <= 0 || !clipAspect.isFinite() || clipAspect <= 0f) {
        setTransform(Matrix())
        return
    }
    val viewAspect = boundsWidth.toFloat() / boundsHeight
    val pivotX = boundsWidth / 2f
    val pivotY = boundsHeight / 2f
    val matrix = Matrix().apply {
        if (clipAspect > viewAspect) {
            setScale(clipAspect / viewAspect, 1f, pivotX, pivotY)
        } else {
            setScale(1f, viewAspect / clipAspect, pivotX, pivotY)
        }
    }
    setTransform(matrix)
}

/**
 * Apple sirve HLS, Tidal y el índice comunitario sirven MP4. Nombrar el tipo
 * ahorra a ExoPlayer un sniff, y una URL no reconocida se deja para que la
 * resuelva él.
 */
private fun mimeTypeOf(url: String): String? {
    val path = url.substringBefore('?').lowercase(Locale.ROOT)
    return when {
        path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        path.endsWith(".mp4") -> MimeTypes.VIDEO_MP4
        else -> null
    }
}
