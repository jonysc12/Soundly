package com.soundly.player.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.soundly.cloud.StreamHeaders
import com.soundly.cloud.sharedHttpClient
import com.soundly.player.ClientRoutingDataSource
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import kotlin.math.abs

/**
 * Representa el vídeo a reproducir y su desfase respecto a la canción.
 */
data class PlayingVideo(
    val videoId: String,
    val url: String,
    val mimeType: String?,
    /** Vídeo = posición canción + offsetMs. 0 cuando son el mismo vídeo. */
    val offsetMs: Long,
)

/**
 * Sesión única de reproducción para videoclips en Soundly (inspirada en Mochy Music).
 *
 * Características:
 * - Un solo ExoPlayer esclavo mudo (volumen 0, sin pista de audio) en su propio bucle.
 * - Sincronización cada 250 ms:
 *     * < 40 ms de diferencia: velocidad 1.0f.
 *     * Hasta 1,2 s: ajusta velocidad ±12% (0.88f a 1.12f) SIN hacer seek.
 *     * > 1,2 s: salta con compensación de latencia del seek anterior.
 *     * Si está cargando/buffering, NO vuelve a saltar.
 * - Retención de 1,5 s al desmontar vistas (para que el paso de carátula a pantalla completa no corte la imagen).
 * - Recorte suave de barras negras.
 */
@OptIn(UnstableApi::class)
object YouTubeVideoSession {

    private val scope = CoroutineScope(Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var currentVideo: PlayingVideo? = null
    private var attachedTextureView: WeakReference<TextureView>? = null

    private var positionProvider: (() -> Long)? = null
    private var isPlayingProvider: (() -> Boolean)? = null

    private var syncJob: Job? = null
    private var releaseCountdownJob: Job? = null

    private val _firstFrameRendered = MutableStateFlow(false)
    val firstFrameRendered: StateFlow<Boolean> = _firstFrameRendered.asStateFlow()

    private val _videoAspect = MutableStateFlow(0f)
    val videoAspect: StateFlow<Float> = _videoAspect.asStateFlow()

    private val _playbackErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val playbackErrors: SharedFlow<String> = _playbackErrors.asSharedFlow()

    private var isSeeking = false
    private var lastSeekTime = 0L
    private var seekStartTime = 0L
    private var lastSeekLatencyMs = 60L

    val currentVideoId: String? get() = currentVideo?.videoId

    private val videoHttpClient by lazy {
        sharedHttpClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private fun getOrCreatePlayer(context: Context): ExoPlayer {
        player?.let { return it }

        val http = { agent: String ->
            OkHttpDataSource.Factory(videoHttpClient)
                .setUserAgent(agent)
                .createDataSource()
        }
        val routing = ClientRoutingDataSource.Factory(
            createDataSourceFor = http,
            fallback = OkHttpDataSource.Factory(videoHttpClient)
                .setUserAgent("com.google.android.apps.youtube.music/6.42.52 (Linux; U; Android 14; es_MX)"),
        )
        val resolving = ResolvingDataSource.Factory(routing) { spec ->
            val extra = StreamHeaders.extraHeadersFor(spec.uri.toString())
            if (extra.isEmpty()) spec else spec.withRequestHeaders(extra)
        }

        val newPlayer = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(10_000, 40_000, 500, 1_000)
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build(),
            )
            .setAudioAttributes(AudioAttributes.DEFAULT, false)
            .build()
            .apply {
                volume = 0f
                videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
            }

        newPlayer.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val width = videoSize.width * videoSize.pixelWidthHeightRatio
                val aspect = if (width > 0f && videoSize.height > 0) width / videoSize.height else 0f
                _videoAspect.value = aspect
                applyCropToCurrentView()
            }

            override fun onRenderedFirstFrame() {
                _firstFrameRendered.value = true
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && isSeeking) {
                    val now = SystemClock.uptimeMillis()
                    lastSeekLatencyMs = (now - seekStartTime).coerceIn(20L, 600L)
                    isSeeking = false
                } else if (playbackState == Player.STATE_ENDED) {
                    // Si el vídeo terminó antes que la canción, volver suavemente a la carátula
                    // en lugar de dejar un fotograma negro congelado.
                    isSeeking = false
                    _firstFrameRendered.value = false
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("YouTubeVideoSession", "onPlayerError: ${error.errorCodeName} - ${error.message}")
                _firstFrameRendered.value = false
                isSeeking = false
                currentVideo?.videoId?.let { _playbackErrors.tryEmit(it) }
            }
        })

        player = newPlayer
        return newPlayer
    }

    /**
     * Vincula un TextureView a la sesión actual.
     * Si la sesión ya tiene este vídeo cargado, simplemente conecta la superficie y continúa
     * sin interrumpir la reproducción ni recargar el búfer.
     */
    fun attach(
        context: Context,
        textureView: TextureView,
        video: PlayingVideo,
        posProvider: () -> Long,
        playingProvider: () -> Boolean,
        forceReload: Boolean = false,
    ) {
        // Cancelar cuenta regresiva de liberación si veníamos de otra vista
        releaseCountdownJob?.cancel()
        releaseCountdownJob = null

        val p = getOrCreatePlayer(context)
        positionProvider = posProvider
        isPlayingProvider = playingProvider

        val sameVideo = !forceReload &&
            currentVideo?.videoId == video.videoId &&
            currentVideo?.url == video.url &&
            p.playerError == null
        val previousTexture = attachedTextureView?.get()
        currentVideo = video

        if (previousTexture !== textureView) {
            if (previousTexture != null) {
                cropLayoutListener?.let { previousTexture.removeOnLayoutChangeListener(it) }
                p.clearVideoTextureView(previousTexture)
            }
            val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                applyCropToCurrentView()
            }
            cropLayoutListener = layoutListener
            textureView.addOnLayoutChangeListener(layoutListener)
            attachedTextureView = WeakReference(textureView)
            // Dejar que ExoPlayer gestione el SurfaceTextureListener de forma nativa:
            // envolverlo rompía el ciclo de vida del Surface (Surface::createEvilTwin /
            // SurfaceTextureListener already unset or replaced) y dejaba la pantalla negra.
            p.setVideoTextureView(textureView)
        }

        if (!sameVideo) {
            _firstFrameRendered.value = false
            val startPos = (posProvider() + video.offsetMs).coerceAtLeast(0L)
            val item = MediaItem.Builder().setUri(video.url).setMediaId(video.videoId)
            video.mimeType?.let { mime ->
                when {
                    mime.contains("webm") -> item.setMimeType(MimeTypes.VIDEO_WEBM)
                    mime.contains("mp4") -> item.setMimeType(MimeTypes.VIDEO_MP4)
                }
            }
            p.setMediaItem(item.build(), startPos)
            p.prepare()
        } else {
            // Ya estaba listo, mantener posición y aspecto
            if (p.playbackState == Player.STATE_READY && textureView.isAvailable) {
                _firstFrameRendered.value = true
            }
            applyCropToCurrentView()
        }

        startSyncLoop()
    }

    /**
     * Actualiza el desfase (intro del videoclip) cuando se resuelve de forma asíncrona
     * después de que el vídeo ya empezó a reproducirse, sin recargar el stream.
     */
    fun updateVideoOffset(video: PlayingVideo) {
        val current = currentVideo ?: return
        if (current.videoId == video.videoId && current.offsetMs != video.offsetMs) {
            currentVideo = current.copy(offsetMs = video.offsetMs)
        }
    }

    /**
     * Desvincula el TextureView. Conserva el ExoPlayer durante 1,5 s antes de liberar.
     */
    fun detach(textureView: TextureView) {
        if (attachedTextureView?.get() == textureView) {
            cropLayoutListener?.let { textureView.removeOnLayoutChangeListener(it) }
            cropLayoutListener = null
            attachedTextureView = null
            _firstFrameRendered.value = false
            player?.clearVideoTextureView(textureView)
        }

        // Si ninguna vista está activa, esperar 1,5 s antes de apagar
        if (attachedTextureView?.get() == null) {
            _firstFrameRendered.value = false
            releaseCountdownJob?.cancel()
            releaseCountdownJob = scope.launch {
                delay(1500L)
                if (attachedTextureView?.get() == null) {
                    releasePlayer()
                }
            }
        }
    }

    /**
     * Libera de inmediato la sesión (por ejemplo, al cambiar de canción).
     */
    fun releaseImmediately() {
        releaseCountdownJob?.cancel()
        releaseCountdownJob = null
        releasePlayer()
    }

    private var cropLayoutListener: View.OnLayoutChangeListener? = null

    private fun releasePlayer() {
        syncJob?.cancel()
        syncJob = null
        attachedTextureView?.get()?.let { view ->
            cropLayoutListener?.let { view.removeOnLayoutChangeListener(it) }
        }
        cropLayoutListener = null
        attachedTextureView = null
        positionProvider = null
        isPlayingProvider = null
        player?.let { p ->
            p.stop()
            p.clearMediaItems()
            p.release()
        }
        player = null
        currentVideo = null
        _firstFrameRendered.value = false
        _videoAspect.value = 0f
        isSeeking = false
    }

    private fun startSyncLoop() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (isActive) {
                val p = player ?: break
                val vid = currentVideo ?: break
                val pos = positionProvider?.invoke() ?: break
                val playing = isPlayingProvider?.invoke() ?: false

                val target = (pos + vid.offsetMs).coerceAtLeast(0L)
                val duration = p.duration

                p.playWhenReady = playing && (duration <= 0L || target < duration - 250L)

                val state = p.playbackState
                val isBuffering = state == Player.STATE_BUFFERING
                if (isSeeking && SystemClock.uptimeMillis() - seekStartTime > 3_000L) {
                    isSeeking = false
                }

                // No evaluar salto si está cargando o en pleno seek
                if (!isBuffering && state == Player.STATE_READY && !isSeeking) {
                    val drift = p.currentPosition - target
                    val absDrift = abs(drift)

                    when {
                        absDrift < 40L -> {
                            // Menos de 40 ms: velocidad normal 1.0f
                            if (abs(p.playbackParameters.speed - 1.0f) > 0.005f) {
                                p.setPlaybackSpeed(1.0f)
                            }
                        }
                        absDrift <= 1200L -> {
                            // Hasta 1,2 s: acelera o frena como máximo 12% SIN hacer seek
                            // drift > 0 => vídeo va adelantado => frenar (speed < 1f)
                            // drift < 0 => vídeo va atrasado => acelerar (speed > 1f)
                            val adjust = (-drift.toFloat() / 1200f) * 0.12f
                            val targetSpeed = (1.0f + adjust).coerceIn(0.88f, 1.12f)
                            if (abs(p.playbackParameters.speed - targetSpeed) > 0.01f) {
                                p.setPlaybackSpeed(targetSpeed)
                            }
                        }
                        else -> {
                            // Más de 1,2 s: salto compensado
                            val now = SystemClock.uptimeMillis()
                            if (now - lastSeekTime > 1500L) {
                                val seekLead = lastSeekLatencyMs.coerceIn(0L, 500L)
                                val seekTarget = (target + seekLead).let {
                                    if (duration > 0L) it.coerceAtMost(duration - 1L) else it
                                }
                                seekStartTime = now
                                lastSeekTime = now
                                isSeeking = true
                                p.seekTo(seekTarget)
                                p.setPlaybackSpeed(1.0f)
                            }
                        }
                    }
                }

                delay(250L)
            }
        }
    }

    private fun setupSurfaceTextureListener(textureView: TextureView) {
        val originalListener = textureView.surfaceTextureListener
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                originalListener?.onSurfaceTextureAvailable(surface, width, height)
                applyCropToCurrentView()
            }

            override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, width: Int, height: Int) {
                originalListener?.onSurfaceTextureSizeChanged(surface, width, height)
                applyCropToCurrentView()
            }

            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                _firstFrameRendered.value = false
                return originalListener?.onSurfaceTextureDestroyed(surface) ?: true
            }

            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {
                originalListener?.onSurfaceTextureUpdated(surface)
                if (!_firstFrameRendered.value) {
                    _firstFrameRendered.value = true
                }
            }
        }
    }

    fun applyCropToCurrentView() {
        val view = attachedTextureView?.get() ?: return
        val aspect = _videoAspect.value
        cropViewToFill(view, aspect)
    }

    private fun cropViewToFill(view: TextureView, videoAspect: Float) {
        view.pivotX = 0f
        view.pivotY = 0f
        view.setTransform(Matrix())
        if (view.width <= 0 || view.height <= 0 || videoAspect <= 0f) {
            view.scaleX = 1f
            view.scaleY = 1f
            view.translationX = 0f
            view.translationY = 0f
            return
        }
        val viewWidth = view.width.toFloat()
        val viewHeight = view.height.toFloat()
        val pictureWidth: Float
        val pictureHeight: Float
        if (videoAspect > viewWidth / viewHeight) {
            pictureHeight = viewHeight
            pictureWidth = viewHeight * videoAspect
        } else {
            pictureWidth = viewWidth
            pictureHeight = viewWidth / videoAspect
        }
        view.scaleX = pictureWidth / viewWidth
        view.scaleY = pictureHeight / viewHeight
        view.translationX = (viewWidth - pictureWidth) / 2f
        view.translationY = (viewHeight - pictureHeight) / 2f
    }
}
