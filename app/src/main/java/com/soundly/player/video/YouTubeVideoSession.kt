package com.soundly.player.video

import android.content.Context
import android.graphics.Matrix
import android.graphics.Rect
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
import kotlin.math.roundToInt

/**
 * Representa el vídeo a reproducir y cómo casa con la canción.
 */
data class PlayingVideo(
    val videoId: String,
    val url: String,
    val mimeType: String?,
    /** Dónde va el vídeo en cada momento de la canción. */
    val sync: VideoSyncMap,
)

/**
 * Sesión única de reproducción para videoclips en Soundly (inspirada en Mochy Music).
 *
 * Características:
 * - Un solo ExoPlayer esclavo mudo (volumen 0, sin pista de audio) en su propio bucle.
 * - Sincronización cada 100 ms contra la posición real del audio (ver [VideoSyncControl]):
 *     * Hasta 0,7 s: lo alcanza cambiando la velocidad, SIN hacer seek.
 *     * Más: salta, adelantándose lo que tardó de más o de menos el salto anterior.
 *     * Si está cargando/buffering, NO vuelve a saltar.
 * - Retención de 1,5 s al desmontar vistas (para que el paso de carátula a pantalla completa no corte la imagen).
 * - La imagen nunca se deforma: entera o llenando la vista (ver [pictureTransform]).
 */
@OptIn(UnstableApi::class)
object YouTubeVideoSession {

    private val scope = CoroutineScope(Dispatchers.Main.immediate)

    private var player: ExoPlayer? = null
    private var currentVideo: PlayingVideo? = null
    private var attachedTextureView: WeakReference<TextureView>? = null

    private var positionProvider: (() -> Long)? = null
    private var isPlayingProvider: (() -> Boolean)? = null
    private var fillProvider: () -> Float = { 1f }

    private var syncJob: Job? = null
    private var releaseCountdownJob: Job? = null

    private val _firstFrameRendered = MutableStateFlow(false)
    val firstFrameRendered: StateFlow<Boolean> = _firstFrameRendered.asStateFlow()

    private val _videoAspect = MutableStateFlow(0f)
    val videoAspect: StateFlow<Float> = _videoAspect.asStateFlow()

    private val _videoBars = MutableStateFlow(VideoBars.None)
    val videoBars: StateFlow<VideoBars> = _videoBars.asStateFlow()

    private val _playbackErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val playbackErrors: SharedFlow<String> = _playbackErrors.asSharedFlow()

    private var isSeeking = false
    private var lastSeekTime = 0L
    private var seekStartTime = 0L

    /** Lo que se adelanta un salto para caer donde la canción estará, no donde estaba. */
    private var seekLeadMs = 150L
    private var checkLanding = false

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
        fill: () -> Float = { 1f },
    ) {
        // Cancelar cuenta regresiva de liberación si veníamos de otra vista
        releaseCountdownJob?.cancel()
        releaseCountdownJob = null

        val p = getOrCreatePlayer(context)
        positionProvider = posProvider
        isPlayingProvider = playingProvider
        fillProvider = fill

        if (currentVideo?.videoId != video.videoId) _videoBars.value = VideoBars.None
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
            val songPos = posProvider()
            val startPos = (songPos + video.sync.offsetAt(songPos)).coerceAtLeast(0L)
            checkLanding = false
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

    /** Franjas negras medidas en la imagen; sólo valen para el vídeo que se está viendo. */
    fun reportBars(videoId: String, bars: VideoBars) {
        if (currentVideo?.videoId != videoId || _videoBars.value == bars) return
        _videoBars.value = bars
        applyCropToCurrentView()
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
        _videoBars.value = VideoBars.None
        fillProvider = { 1f }
        isSeeking = false
        checkLanding = false
    }

    private fun startSyncLoop() {
        if (syncJob?.isActive == true) return
        syncJob = scope.launch {
            while (isActive) {
                val p = player ?: break
                val vid = currentVideo ?: break
                val songPos = positionProvider?.invoke() ?: break
                val playing = isPlayingProvider?.invoke() ?: false

                // El tramo se mira un poco por delante: así el salto de un corte del videoclip
                // se pide antes de llegar y la imagen cae a tiempo.
                val offset = vid.sync.offsetAt(if (playing) songPos + seekLeadMs else songPos)
                val target = songPos + offset
                val duration = p.duration
                val inRange = target >= 0L && (duration <= 0L || target < duration - 250L)
                p.playWhenReady = playing && inRange

                if (isSeeking && SystemClock.uptimeMillis() - seekStartTime > 3_000L) {
                    isSeeking = false
                }
                if (p.playbackState == Player.STATE_READY && !isSeeking && inRange) {
                    steer(p, target, playing, duration)
                }

                delay(SYNC_TICK_MS)
            }
        }
    }

    private fun steer(p: ExoPlayer, target: Long, playing: Boolean, duration: Long) {
        val drift = p.currentPosition - target
        val sinceSeek = SystemClock.uptimeMillis() - lastSeekTime
        if (!playing) {
            if (abs(drift) > VideoSyncControl.PAUSED_JUMP_MS && sinceSeek > PAUSED_SEEK_GAP_MS) {
                jumpTo(p, target, duration)
            }
            return
        }
        if (checkLanding) {
            checkLanding = false
            seekLeadMs = VideoSyncControl.learnLead(seekLeadMs, drift)
        }
        when (val correction = VideoSyncControl.correct(drift)) {
            is VideoCorrection.Speed -> setSpeed(p, correction.value)
            VideoCorrection.Jump -> if (sinceSeek > SEEK_GAP_MS) {
                jumpTo(p, target + seekLeadMs, duration)
                checkLanding = true
            }
        }
    }

    private fun setSpeed(p: ExoPlayer, speed: Float) {
        val current = p.playbackParameters.speed
        if (speed == current) return
        if (speed == 1f || abs(current - speed) > 0.01f) p.setPlaybackSpeed(speed)
    }

    private fun jumpTo(p: ExoPlayer, positionMs: Long, duration: Long) {
        val now = SystemClock.uptimeMillis()
        seekStartTime = now
        lastSeekTime = now
        isSeeking = true
        setSpeed(p, 1f)
        val last = if (duration > 0L) duration - 1L else Long.MAX_VALUE
        p.seekTo(positionMs.coerceIn(0L, last))
    }

    fun applyCropToCurrentView() {
        val view = attachedTextureView?.get() ?: return
        val bars = _videoBars.value
        val picture = pictureTransform(
            viewWidth = view.width.toFloat(),
            viewHeight = view.height.toFloat(),
            videoAspect = _videoAspect.value,
            fill = fillProvider(),
            bars = bars,
        )
        view.pivotX = 0f
        view.pivotY = 0f
        view.setTransform(Matrix())
        view.scaleX = picture.scaleX
        view.scaleY = picture.scaleY
        view.translationX = picture.translationX
        view.translationY = picture.translationY
        // Las franjas no se dibujan: detrás va el ambiente, no negro.
        view.clipBounds = if (bars == VideoBars.None) {
            null
        } else {
            Rect(
                (view.width * bars.left).roundToInt(),
                (view.height * bars.top).roundToInt(),
                (view.width * (1f - bars.right)).roundToInt(),
                (view.height * (1f - bars.bottom)).roundToInt(),
            )
        }
    }

    private const val SYNC_TICK_MS = 100L
    private const val SEEK_GAP_MS = 1_000L
    private const val PAUSED_SEEK_GAP_MS = 400L
}
