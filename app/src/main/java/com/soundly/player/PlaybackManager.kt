package com.soundly.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.soundly.data.repository.OutputPcmMode
import com.soundly.cloud.StreamHeaders
import android.os.Bundle
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.Futures
import com.google.common.collect.ImmutableList
import androidx.media3.common.HeartRating
import androidx.media3.common.Rating
import androidx.media3.common.ThumbRating
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.DefaultMediaItemConverter
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManager
import com.google.android.gms.cast.framework.SessionManagerListener
import androidx.mediarouter.media.MediaRouter
import androidx.mediarouter.media.MediaRouterParams
import com.soundly.MainActivity
import com.soundly.QuietUi
import com.soundly.R
import android.os.PowerManager
import com.soundly.data.model.Song
import com.soundly.data.repository.AudioSettings
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.NormalizationLevel
import com.soundly.data.repository.OutputBufferProfile
import dagger.hilt.android.qualifiers.ApplicationContext
import com.soundly.player.crossmix.CrossmixAnalysisRepository
import com.soundly.player.crossmix.CrossmixDirector
import com.soundly.player.crossmix.CrossmixMode
import com.soundly.player.crossmix.CrossmixPlanner
import com.soundly.player.crossmix.CrossmixPreview
import com.soundly.player.crossmix.CrossmixRole
import com.soundly.player.crossmix.CrossmixSettings
import com.soundly.player.crossmix.CrossmixStyle
import com.soundly.player.crossmix.CrossmixTransitionAudioProcessor
import com.soundly.player.crossmix.TransportEffect
import com.soundly.player.eq.EqLayout
import com.soundly.player.eq.EqTuning
import com.soundly.player.eq.SoundlyEqualizerProcessor
import com.soundly.player.vocal.SingVocalMixer
import com.soundly.player.vocal.VocalDeviceAdvice
import com.soundly.player.vocal.VocalModelId
import com.soundly.player.vocal.VocalModels
import com.soundly.player.vocal.VocalQualityMode
import com.soundly.player.video.VideoSyncMap
import com.soundly.player.video.VideoSyncRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Cuánto antes del inicio del fundido se arma la pista entrante.
 *
 * BitChord hace lo mismo (`ARM_LEAD_MS` en su `CrossfadeController`): el
 * segundo reproductor abre la pista siguiente, la deja lista y solo entonces
 * empieza a contar el fundido. Armar en el mismo instante en que debe sonar
 * deja el relevo a merced del buffer —y eso es justo lo que hacía que la
 * mezcla se quedara sin siguiente canción—.
 */
private const val ARM_LEAD_MS = 1_800L

/** Tope de espera para que la pista entrante quede lista antes de abortar la mezcla. */
private const val ARM_TIMEOUT_MS = 12_000L

/**
 * Cadencia del fundido. El volumen se recalcula cada 50 ms (no cada 250) para
 * que la rampa de potencia constante no se oiga escalonada: dos pistas
 * sonando a la vez dejan ver cualquier salto del fader.
 */
private const val FADE_STEP_MS = 50L

/** Cada cuánto recalcula el temporizador lo que falta, por si el teléfono estuvo en reposo. */
private const val SLEEP_TIMER_RECHECK_MS = 15_000L

@Singleton
@UnstableApi
class PlaybackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: MusicRepository,
    private val artistRepository: com.soundly.data.repository.ArtistRepository,
    private val audioSettingsRepository: AudioSettingsRepository,
    private val cloudRepository: com.soundly.cloud.CloudRepository,
    private val userSettingsRepository: com.soundly.data.repository.UserSettingsRepository,
    private val cacheDownloadRepository: dagger.Lazy<com.soundly.data.repository.CacheDownloadRepository>,
    private val uiBridge: PlaybackUiBridge,
    private val outsideRequests: dagger.Lazy<com.soundly.assistant.OutsideRequests>,
) {

    /**
     * Hilo dedicado de reproducción (`SoundlyPlayback`): ExoPlayer, MediaSession local,
     * ticker de 500ms, Crossfade/Crossmix, efectos de audio, callbacks de AudioFocus y
     * enrutamiento se ejecutan aquí fuera del hilo Main para no afectar nunca los frames
     * ni el scroll del Home Screen.
     */
    private val playbackThread = HandlerThread(
        "SoundlyPlayback",
        Process.THREAD_PRIORITY_MORE_FAVORABLE
    ).apply { start() }
    private val playbackLooper: Looper = playbackThread.looper
    private val playbackHandler = Handler(playbackLooper)
    private val playbackDispatcher = playbackHandler.asCoroutineDispatcher("SoundlyPlayback")

    private val scope = CoroutineScope(SupervisorJob() + playbackDispatcher)
    private val lyricsRepository by lazy { LyricsRepository(context) }
    private var progressJob: Job? = null
    private var playJob: Job? = null
    private var resumeJob: Job? = null
    private var queuePrefetchJob: Job? = null
    private var crossfadeJob: Job? = null
    private var transportFadeJob: Job? = null
    private var stylePreviewJob: Job? = null
    private var exposureJob: Job? = null
    private var lyricsJob: Job? = null
    private var artistJob: Job? = null
    private var sleepTimerJob: Job? = null
    /** Instante de apagado en la base de [android.os.SystemClock.elapsedRealtime]. */
    private var sleepTimerEndsAtMs: Long? = null
    private var sleepTimerDurationMs: Long = 0L

    private val sessionCreationRequested = AtomicBoolean(false)
    private val statePersistence = PlaybackStatePersistence(
        context = context,
        scope = scope,
        cloudRepository = cloudRepository,
        cacheDownloadRepository = cacheDownloadRepository,
    )
    private val queueController = PlaybackQueueController(
        scope = scope,
        cloudRepository = cloudRepository,
        cacheDownloadRepository = cacheDownloadRepository,
    )
    
    private var lastHighVolNotificationMs: Long = 0L

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    /**
     * Progreso aislado (posición + duración) actualizado cada 500ms en el hilo `SoundlyPlayback`
     * SIN copiar ni emitir `_uiState`, evitando despertar colectores del hilo Main en Home.
     */
    private val _progressState = MutableStateFlow(PlaybackProgressState())
    val progressState: StateFlow<PlaybackProgressState> = _progressState.asStateFlow()

    /**
     * Estado ligero de cromado precomputado directamente en `SoundlyPlayback` (0 trabajo `.map`
     * en el hilo Main cada 500ms).
     */
    private val _chromeState = MutableStateFlow(PlaybackChromeState())
    val chromeState: StateFlow<PlaybackChromeState> = _chromeState.asStateFlow()

    /**
     * Identidad mínima de reproducción (songId + isPlaying) precomputada en `SoundlyPlayback`.
     */
    private val _nowPlayingKey = MutableStateFlow(NowPlayingKey())
    val nowPlayingKey: StateFlow<NowPlayingKey> = _nowPlayingKey.asStateFlow()

    private class PositionAnchor(
        val positionMs: Long,
        val sampledAtElapsedMs: Long,
        val isPlaying: Boolean,
        val speed: Float,
    )

    @Volatile
    private var positionAnchor = PositionAnchor(0L, 0L, false, 1f)

    private fun updatePositionAnchor(posMs: Long, isPlaying: Boolean, speed: Float = 1f) {
        val safeSpeed = if (speed.isFinite() && speed > 0f) speed else 1f
        positionAnchor = PositionAnchor(
            positionMs = posMs.coerceAtLeast(0L),
            sampledAtElapsedMs = android.os.SystemClock.elapsedRealtime(),
            isPlaying = isPlaying,
            speed = safeSpeed,
        )
    }

    /**
     * Posición actual de reproducción con resolución de milisegundo (sin tocar el looper de ExoPlayer),
     * usada por motores de letras sincronizados a 60/120 Hz como ContinuousLine.
     */
    fun positionNowMs(): Long {
        val anchor = positionAnchor
        if (!anchor.isPlaying) return anchor.positionMs
        val elapsed = (android.os.SystemClock.elapsedRealtime() - anchor.sampledAtElapsedMs).coerceAtLeast(0L)
        return (anchor.positionMs + (elapsed * anchor.speed).toLong()).coerceAtLeast(0L)
    }

    /**
     * Cómo casa el videoclip [videoId] con la canción [songId] que está sonando. Null si no son la
     * misma grabación, si no se pudo comparar o si ya suena otra.
     */
    suspend fun videoSyncMap(songId: Long, videoId: String): VideoSyncMap? {
        // Recién cambiada la canción, la nube puede no haber dado todavía su dirección.
        repeat(VIDEO_SYNC_ITEM_TRIES) {
            val item = withContext(activePlayerDispatcher) {
                activePlayer.currentMediaItem?.takeIf { activePlayer.playbackState == Player.STATE_READY }
            }
            if (item?.mediaId == songId.toString() && item.localConfiguration != null) {
                return videoSync.mapFor(item, videoId) {
                    cloudRepository.resolveSingleUrlFast("https://www.youtube.com/watch?v=$videoId")?.streamUrl
                }
            }
            delay(500L)
        }
        return null
    }

    /** Instantánea de PlayerUiState combinada con la posición más reciente (para abrir el reproductor). */
    fun currentLiveUiState(): PlayerUiState = _uiState.value.withLiveProgress(_progressState.value)

    private fun publishUiState(newState: PlayerUiState) {
        _uiState.value = newState
        val pausedPos = if (!newState.isPlaying) newState.positionMs.coerceAtLeast(0L) else 0L
        val nextChrome = PlaybackChromeState(
            currentSongId = newState.currentSongId,
            title = newState.title,
            artist = newState.artist,
            artworkUri = newState.artworkUri,
            isPlaying = newState.isPlaying,
            isLoading = newState.isLoading,
            isBuffering = newState.isBuffering,
            hasTrack = newState.currentSongId != null || newState.title.isNotBlank() || newState.durationMs > 0L || newState.isLoading,
            hasOverlayContent = newState.title.isNotBlank() || newState.durationMs > 0L,
            pausedPositionMs = pausedPos,
            durationMs = newState.durationMs,
        )
        if (_chromeState.value != nextChrome) {
            _chromeState.value = nextChrome
        }
        val nextKey = NowPlayingKey(newState.currentSongId, newState.isPlaying)
        if (_nowPlayingKey.value != nextKey) {
            _nowPlayingKey.value = nextKey
        }
        val nextProg = PlaybackProgressState(
            positionMs = newState.positionMs,
            durationMs = newState.durationMs,
        )
        if (_progressState.value != nextProg) {
            _progressState.value = nextProg
        }
    }

    /**
     * `_uiState` no se emite en cada tick, así que su posición envejece mientras suena la música.
     * Por eso se transforma siempre la instantánea en vivo: partir de `_uiState` a secas haría
     * retroceder `_progressState` a una posición antigua con cualquier cambio ajeno al progreso.
     */
    private inline fun updateUiState(transform: (PlayerUiState) -> PlayerUiState) {
        reduceLiveUiState(_uiState.value, _progressState.value, transform)?.let { publishUiState(it) }
    }

    private val playbackPrefs by lazy {
        context.getSharedPreferences("playback_prefs", Context.MODE_PRIVATE)
    }
    @Volatile private var castingActive: Boolean = false
    @Volatile private var activeCastDeviceName: String? = null
    @Volatile private var castVideoEnabled: Boolean = context
        .getSharedPreferences("playback_prefs", Context.MODE_PRIVATE)
        .getBoolean(KEY_CAST_VIDEO_ENABLED, true)
    @Volatile private var castingVideoActive: Boolean = false
    private var castVideoUpgradeJob: Job? = null
    private var castVideoPrefetchJob: Job? = null
    private var castVideoUpgradedKey: String? = null
    private val castSwitchMutex = Mutex()
    private val audioServerLock = Any()
    private val castListenerRegistered = AtomicBoolean(false)
    @Volatile private var resumeOnFocusGain: Boolean = false
    private var autoplayJob: Job? = null
    private var consecutivePlayerErrors: Int = 0
    private val serviceDestroyInProgress = AtomicBoolean(false)

    private inline fun withShadowPlayer(action: (ExoPlayer) -> Unit) {
        if (castingActive || Looper.myLooper() != playbackLooper) return
        val shadow = shadowPlayer ?: return
        action(shadow)
    }

    private inline fun withCrossmixDirector(action: (CrossmixDirector) -> Unit) {
        if (castingActive || Looper.myLooper() != playbackLooper) return
        action(crossmixDirector)
    }

    private fun replaceMediaItemOnActivePlayer(index: Int, item: MediaItem) {
        if (index < 0 || index >= activePlayer.mediaItemCount) return
        when (val p = activePlayer) {
            is ExoPlayer -> p.replaceMediaItem(index, item)
            else -> runCatching {
                val wasCurrent = p.currentMediaItemIndex == index
                val pos = if (wasCurrent) p.currentPosition.coerceAtLeast(0L) else 0L
                val wasPlaying = p.playWhenReady
                p.replaceMediaItem(index, item)
                if (wasCurrent) {
                    if (pos > 0L) p.seekTo(index, pos)
                    p.playWhenReady = wasPlaying
                }
            }.onFailure { Log.w("PlaybackManager", "Cast replaceMediaItem failed at $index", it) }
        }
    }

    fun setCastVideoEnabled(enabled: Boolean) {
        if (castVideoEnabled == enabled) return
        castVideoEnabled = enabled
        playbackPrefs.edit().putBoolean(KEY_CAST_VIDEO_ENABLED, enabled).apply()
        dispatchToActivePlayer {
            if (isCastingPlayer()) {
                castVideoUpgradeJob?.cancel()
                castVideoPrefetchJob?.cancel()
                castVideoUpgradedKey = null
                if (enabled) {
                    maybeUpgradeCastItemToVideo()
                } else if (castingVideoActive) {
                    castingVideoActive = false
                    val idx = activePlayer.currentMediaItemIndex
                    val song = playlist.getOrNull(idx)
                    if (song != null && idx in 0 until activePlayer.mediaItemCount) {
                        val audioItem = song.toMediaItem(isCasting = true)
                        replaceMediaItemOnActivePlayer(idx, audioItem)
                    }
                }
            }
            pushPlaybackState()
        }
    }

    private val activePlayerDispatcher: CoroutineDispatcher
        get() = if (castingActive) Dispatchers.Main.immediate else playbackDispatcher

    private inline fun dispatchToActivePlayer(crossinline block: () -> Unit) {
        val casting = castingActive
        val targetLooper = if (casting) Looper.getMainLooper() else playbackLooper
        if (Looper.myLooper() == targetLooper) {
            if (!casting) ensurePlayerInitialized()
            block()
        } else {
            val targetDispatcher = if (casting) Dispatchers.Main.immediate else playbackDispatcher
            scope.launch(targetDispatcher) {
                if (!castingActive) ensurePlayerInitialized()
                block()
            }
        }
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioServer by lazy {
        LocalAudioServer(
            context = context,
            allowLanForCast = true,
            httpClientProvider = { cloudRepository.streamingHttpClient },
            userAgentProvider = { url -> StreamHeaders.clientFor(url)?.userAgent ?: YT_MUSIC_USER_AGENT },
            extraHeadersProvider = { url -> StreamHeaders.extraHeadersFor(url) },
        )
    }
    @Volatile private var audioServerStarted = false
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val artworkCoordinator = PlaybackArtworkCoordinator(
        context = context,
        scope = scope,
        powerManager = powerManager,
        repository = repository,
        uiBridge = uiBridge,
    )

    // Permite que el PlaybackService (o cualquier host) pida un refresco de la
    // notificación cuando cambia algo que NO es un evento nativo del Player,
    // por ejemplo marcar/desmarcar favorito. Se setea desde PlaybackService.onCreate()
    // y se limpia en onServiceDestroyed() para no retener una referencia al Service.
    @Volatile var notificationUpdateListener: (() -> Unit)? = null

    // Permite que PlaybackService remueva/registre sesiones cuando cambia el Looper
    // entre ExoPlayer (SoundlyPlayback) y CastPlayer (Main).
    @Volatile var sessionRemovingListener: ((MediaSession) -> Unit)? = null
    @Volatile var sessionAddedListener: ((MediaSession) -> Unit)? = null

    private fun notifyServiceNotificationUpdate() {
        val listener = notificationUpdateListener ?: return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listener.invoke()
        } else {
            scope.launch(Dispatchers.Main.immediate) {
                notificationUpdateListener?.invoke()
            }
        }
    }

    private fun notifySessionAdded(session: MediaSession) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            sessionAddedListener?.invoke(session)
        } else {
            scope.launch(Dispatchers.Main.immediate) {
                sessionAddedListener?.invoke(session)
            }
        }
    }

    private fun notifySessionRemoved(session: MediaSession) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            sessionRemovingListener?.invoke(session)
        } else {
            scope.launch(Dispatchers.Main.immediate) {
                sessionRemovingListener?.invoke(session)
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        dispatchToActivePlayer {
            when (focusChange) {
                AudioManager.AUDIOFOCUS_LOSS -> {
                    resumeOnFocusGain = false
                    activePlayer.pause()
                    withShadowPlayer { it.pause() }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    resumeOnFocusGain = activePlayer.isPlaying || activePlayer.playWhenReady
                    activePlayer.pause()
                    withShadowPlayer { it.pause() }
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    activePlayer.volume = 0.2f
                    withShadowPlayer { it.volume = 0.2f }
                }
                AudioManager.AUDIOFOCUS_GAIN -> {
                    activePlayer.volume = 1.0f
                    withShadowPlayer { it.volume = 1.0f }
                    if (resumeOnFocusGain) {
                        resumeOnFocusGain = false
                        activePlayer.play()
                    }
                }
            }
        }
    }

    private val audioAttrs = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private val monoProcessor1 = MonoAudioProcessor()
    private val monoProcessor2 = MonoAudioProcessor()
    private val eqProcessor1 = SoundlyEqualizerProcessor()
    private val eqProcessor2 = SoundlyEqualizerProcessor()
    private val crossmixProcessor1 = CrossmixTransitionAudioProcessor()
    private val crossmixProcessor2 = CrossmixTransitionAudioProcessor()

    @Volatile private var currentVocalLevel: Float = 1f
    @Volatile private var lastSyncedVocalMediaId: String? = null
    private var vocalRemovalApplied = false
    private var vocalModelAvailableCached = false
    private var activeVocalMixer: SingVocalMixer? = null
    private var vocalProcessor1 = createVocalMixer()
    private var vocalProcessor2 = createVocalMixer()
    private val vocalModelsChangedListener: () -> Unit = {
        scope.launch { refreshVocalAvailability() }
    }

    private fun createVocalMixer() = SingVocalMixer(context) { scope.launch { publishVocalState() } }

    private fun processorFor(player: Player): CrossmixTransitionAudioProcessor? = when {
        player === player1 -> crossmixProcessor1
        player2 != null && player === player2 -> crossmixProcessor2
        else -> null
    }

    private fun vocalProcessorFor(player: Player): SingVocalMixer? = when {
        player === player1 -> vocalProcessor1
        player2 != null && player === player2 -> vocalProcessor2
        else -> null
    }

    private lateinit var player1: ExoPlayer
    private var player2: ExoPlayer? = null
    private var player1Listener: Player.Listener? = null
    private var player2Listener: Player.Listener? = null
    private var castListener: Player.Listener? = null
    private var configuredFloatOutput = false
    private var configuredBufferProfile = OutputBufferProfile.BALANCED
    private var outputReconfigureJob: Job? = null
    private var lastOutputMode: OutputPcmMode? = null
    private var lastPreferUsb: Boolean? = null
    private var lastBufferProfile: OutputBufferProfile? = null
    private var outputCallbackRegistered = false
    /** Reproductor local que se oye ahora. El de sombra no publica el formato. */
    @Volatile private var audibleExo: ExoPlayer? = null

    private val crossmixPrefs by lazy { context.getSharedPreferences("soundly_crossmix", Context.MODE_PRIVATE) }
    private val crossmixAnalyses by lazy { CrossmixAnalysisRepository(context) { analysisDataSourceFactory } }
    private val videoSync by lazy { VideoSyncRepository(context) { analysisDataSourceFactory } }
    private var lastCrossmixMediaId: String? = null
    private var skipCueJob: Job? = null
    private var skipCueMediaId: String? = null
    private var activeTrackedSong: Song? = null

    private fun isCrossmixActive(s: AudioSettings = currentAudioSettings): Boolean =
        !s.pureDirectEnabled && (
            s.crossmixMode == CrossmixMode.CROSSMIX ||
                s.crossmixMode == CrossmixMode.AUTO
            )

    private fun crossmixBlockerReason(): String? {
        if (!isCrossmixActive()) return ""
        if (isCastingPlayer()) return context.getString(R.string.automix_state_cast)
        if (activePlayer.repeatMode == Player.REPEAT_MODE_ONE) return context.getString(R.string.automix_state_repeat_one)
        if (isCrossfading) return context.getString(R.string.automix_state_mixing)
        return null
    }

    private fun LyricsUiState.toLrcForCrossmix(): String? {
        rawContent?.takeIf { Regex("""\[\d{1,2}:\d{2}""").containsMatchIn(it) }?.let { return it }
        if (syncedLines.isEmpty()) return null
        val lrc = syncedLines.mapNotNull { line ->
            val ms = line.timestampMs?.takeIf { line.text.isNotBlank() } ?: return@mapNotNull null
            val totalSec = ms / 1_000L
            val centis = (ms % 1_000L) / 10L
            "[%02d:%02d.%02d]%s".format(totalSec / 60L, totalSec % 60L, centis, line.text)
        }
        return if (lrc.isEmpty()) null else lrc.joinToString("\n")
    }

    private val crossmixDirector: CrossmixDirector by lazy {
        CrossmixDirector(
            scope = scope,
            analyses = crossmixAnalyses,
            host = object : CrossmixDirector.Host {
                override val currentPlayer: ExoPlayer
                    get() = (activePlayer as? ExoPlayer) ?: player1

                override fun processorFor(player: Player): CrossmixTransitionAudioProcessor? =
                    this@PlaybackManager.processorFor(player)

                override fun createIncoming(index: Int, positionMs: Long, parameters: PlaybackParameters): ExoPlayer? {
                    val outgoing = currentPlayer
                    val incoming = ensureShadowPlayer(syncQueue = false)
                    if (incoming === outgoing || index !in playlist.indices) return null
                    incoming.stop()
                    this@PlaybackManager.processorFor(incoming)?.clear()
                    this@PlaybackManager.vocalProcessorFor(incoming)?.setLevel(1f)
                    val count = outgoing.mediaItemCount
                    if (index >= count) return null
                    val items = List(count) { outgoing.getMediaItemAt(it) }
                    incoming.setMediaItems(items, index, positionMs.coerceAtLeast(0L))
                    incoming.repeatMode = outgoing.repeatMode
                    incoming.shuffleModeEnabled = outgoing.shuffleModeEnabled
                    shadowQueueSyncedVersion = queueContentVersion
                    incoming.pauseAtEndOfMediaItems = false
                    incoming.playbackParameters = parameters
                    incoming.volume = 1f
                    incoming.playWhenReady = false
                    return incoming
                }

                override fun promote(incoming: ExoPlayer, outgoing: ExoPlayer) {
                    if (activePlayer === incoming) return
                    val outgoingPosSec = lastTrackedPositionSec
                    cloudRepository.onPlaybackTrackChanged(outgoingPosSec)
                    lastTrackedPositionSec = 0L

                    lastCrossmixMediaId = incoming.currentMediaItem?.mediaId
                    activePlayer = incoming
                    audibleExo = incoming
                    shadowPlayer = outgoing
                    incoming.volume = 1f
                    outgoing.volume = 1f
                    mediaSession?.setPlayer(incoming)
                    updateMetadata(isTrackTransition = true)
                    applyAudioEffects(incoming)
                    pushPlaybackState()
                    progressJob?.cancel()
                    progressJob = null
                    handleProgressTicker()
                    syncActiveVocalTrack()
                    notifyServiceNotificationUpdate()

                    if (incoming.isPlaying) {
                        notifyCurrentTrackPlaying()
                    }
                }

                override fun release(outgoing: ExoPlayer) {
                    if (outgoing === activePlayer) return
                    runCatching {
                        outgoing.pause()
                        outgoing.stop()
                        outgoing.pauseAtEndOfMediaItems = false
                        outgoing.volume = 1f
                        outgoing.playbackParameters = baseParameters()
                    }
                    this@PlaybackManager.processorFor(outgoing)?.clear()
                }

                override fun discard(incoming: ExoPlayer) {
                    if (incoming === activePlayer) return
                    runCatching {
                        incoming.pause()
                        incoming.stop()
                        incoming.pauseAtEndOfMediaItems = false
                        incoming.volume = 1f
                        incoming.playbackParameters = baseParameters()
                    }
                    this@PlaybackManager.processorFor(incoming)?.clear()
                }

                override fun crossmixBlocker(): String? = crossmixBlockerReason()

                override fun nextIndex(): Int = currentPlayer.nextMediaItemIndex

                override fun durationOf(index: Int): Long = playlist.getOrNull(index)?.duration ?: 0L

                override fun artworkUriOf(index: Int): Uri? =
                    playlist.getOrNull(index)?.let { song ->
                        song.artworkUri ?: song.thumbnailUrl?.let(Uri::parse)
                    }

                override suspend fun resolveNextItem(index: Int, item: MediaItem): MediaItem {
                    val song = playlist.getOrNull(index) ?: return item
                    val vid = cloudVideoId(song)
                    if (!vid.isNullOrBlank()) {
                        val localUri = runCatching { cacheDownloadRepository.get().getLocalFileUri(vid) }.getOrNull()
                        if (localUri != null) {
                            val resolvedLocal = song.copy(path = localUri.path ?: localUri.toString())
                            if (resolvedLocal.path != song.path && index in playlist.indices && playlist[index].id == song.id) {
                                queueController.replaceAt(index, resolvedLocal)
                                val newItem = resolvedLocal.toMediaItem()
                                (activePlayer as? ExoPlayer)?.replaceMediaItem(index, newItem)
                                shadowPlayer?.replaceMediaItem(index, newItem)
                                return newItem
                            }
                        }
                    }
                    if (!song.needsCloudResolution()) return item
                    val resolved = withContext(Dispatchers.IO) { resolveSongIfNeeded(song) }
                    if (resolved.isUnresolvedCloud() || resolved.path == song.path) return item
                    if (index in playlist.indices && playlist[index].id == song.id) {
                        queueController.replaceAt(index, resolved)
                        val newItem = resolved.toMediaItem()
                        (activePlayer as? ExoPlayer)?.replaceMediaItem(index, newItem)
                        shadowPlayer?.replaceMediaItem(index, newItem)
                        return newItem
                    }
                    return item
                }

                override suspend fun lyrics(item: MediaItem): String? {
                    if (item.mediaId == currentPlayer.currentMediaItem?.mediaId && !_uiState.value.lyrics.isEmpty) {
                        _uiState.value.lyrics.toLrcForCrossmix()?.let { return it }
                    }
                    val song = playlist.find { it.id.toString() == item.mediaId } ?: return null
                    val uri = item.localConfiguration?.uri
                    val rawPath = song.path
                    val file = when {
                        rawPath.startsWith("file:", ignoreCase = true) -> Uri.parse(rawPath).path?.let(::File)
                        rawPath.startsWith("http", ignoreCase = true) || rawPath.startsWith("content:", ignoreCase = true) -> null
                        else -> File(rawPath)
                    }
                    val videoId = runCatching { cloudVideoId(song) }.getOrNull()
                    return withContext(Dispatchers.IO) {
                        val sources = runCatching { userSettingsRepository.lyricsSourcesEnabledFlow.first() }.getOrNull()
                        val order = runCatching { userSettingsRepository.lyricsSourceOrderFlow.first() }.getOrNull()
                        val loaded = withTimeoutOrNull(2_000L) {
                            lyricsRepository.loadLyrics(
                                audioFile = file,
                                audioUri = uri,
                                title = song.title,
                                artist = song.artist,
                                album = song.album,
                                duration = song.duration,
                                videoId = videoId,
                                sources = sources,
                                order = order,
                            )
                        }
                        loaded?.toLrcForCrossmix()
                    }
                }

                override fun baseParameters(): PlaybackParameters = PlaybackParameters.DEFAULT

                override fun onMixingChanged(mixing: Boolean, activeStyle: CrossmixStyle?) {
                    val styleLabel = if (mixing && activeStyle != CrossmixStyle.EqualPower) activeStyle else null
                    if (_uiState.value.isMixing != mixing || _uiState.value.activeMixStyle != styleLabel) {
                        updateUiState {
                            it.copy(
                                isMixing = mixing,
                                activeMixStyle = styleLabel,
                                crossmixProgress = if (mixing) it.crossmixProgress else 0f,
                            )
                        }
                    }
                }

                override fun onMixProgress(progress: Float, beatLockErrorMs: Double) {
                    val clamped = progress.coerceIn(0f, 1f)
                    if (kotlin.math.abs(_uiState.value.crossmixProgress - clamped) >= 0.015f || clamped == 0f || clamped == 1f) {
                        updateUiState { it.copy(crossmixProgress = clamped) }
                    }
                }

                override fun onStatus(status: String) {
                    if (_uiState.value.crossmixStatus != status) {
                        updateUiState { it.copy(crossmixStatus = status) }
                    }
                }

                override fun onPreview(preview: CrossmixPreview?) {
                    updateUiState { it.copy(crossmixPreview = preview) }
                }

                override fun message(resource: Int, vararg args: Any): String = context.getString(resource, *args)

                override fun areConsecutiveAlbumTracks(outIndex: Int, inIndex: Int): Boolean {
                    if (inIndex != outIndex + 1 || currentPlayer.shuffleModeEnabled) return false
                    val out = playlist.getOrNull(outIndex) ?: return false
                    val inc = playlist.getOrNull(inIndex) ?: return false
                    if (out.albumId > 0L && inc.albumId > 0L) return out.albumId == inc.albumId
                    val album = out.album.trim()
                    return album.isNotBlank() && album.lowercase() !in PLACEHOLDER_ALBUMS &&
                        album.equals(inc.album.trim(), ignoreCase = true) && out.artist.equals(inc.artist, ignoreCase = true)
                }

                override fun settings(): CrossmixSettings = currentAudioSettings.toCrossmixSettings()

                override fun isCleanAutoMode(): Boolean =
                    currentAudioSettings.crossmixMode == CrossmixMode.AUTO

                override fun learnedStartLatencyMs(): Double? =
                    crossmixPrefs.getFloat("start_latency_ms", -1f).takeIf { it > 0f }?.toDouble()

                override fun onStartLatencyLearned(ms: Double) {
                    crossmixPrefs.edit().putFloat("start_latency_ms", ms.toFloat()).apply()
                }
            }
        )
    }

    @Volatile
    private var activePlayerOrNull: Player? = null
    private var activePlayer: Player
        get() = activePlayerOrNull ?: error("activePlayer accessed before initialization")
        set(value) {
            activePlayerOrNull = value
        }
    private var shadowPlayer: ExoPlayer? = null
    private var shadowQueueSyncedVersion: Long = -1L
    private var isCrossfading = false

    /**
     * Pareja ya dejada cargando en el reproductor de sombra para crossfade manual.
     */
    private var preloadedPairKey: String? = null
    private var preloadedIndex: Int = C.INDEX_UNSET
    private var preloadingPairKey: String? = null
    private var preloadJob: Job? = null
    // ── YouTube Music Tracking (patrón BitChord PlaybackTracker) ─────────────
    // Última posición muestreada (segundos) de la pista actual: al cambiar de pista
    // ExoPlayer ya reinició currentPosition a 0, así que este valor conserva lo
    // realmente escuchado para el ping final=1.
    @Volatile private var lastTrackedPositionSec: Long = 0L

    @Volatile
    private var castPlayerInstance: CastPlayer? = null
    private fun isCastingPlayer(player: Player = activePlayer): Boolean =
        castPlayerInstance != null && player === castPlayerInstance

    private fun getOrCreateCastPlayer(): CastPlayer {
        castPlayerInstance?.let { return it }
        val created = CastPlayer(CastContext.getSharedInstance(context), DefaultMediaItemConverter())
        castListener = createPlayerListener(created).also { created.addListener(it) }
        castPlayerInstance = created
        return created
    }

    private fun ensureAudioServerStarted() {
        synchronized(audioServerLock) {
            if (audioServerStarted) return
            runCatching {
                audioServer.start()
                audioServerStarted = true
            }.onFailure { Log.w("PlaybackManager", "LocalAudioServer failed to start", it) }
        }
    }

    private fun stopAudioServerIfRunning() {
        synchronized(audioServerLock) {
            if (!audioServerStarted) return
            runCatching { audioServer.stop() }
            audioServerStarted = false
        }
    }

    /** Donde está puesto [sessionManagerListener]. Solo se usa en el hilo principal. */
    private var castSessionManager: SessionManager? = null

    private fun registerCastListener() {
        if (!castListenerRegistered.compareAndSet(false, true)) return
        scope.launch(Dispatchers.Main) {
            QuietUi.awaitQuiet()
            try {
                // El módulo de Cast se carga en otro hilo; el aviso llega por el principal.
                CastContext.getSharedInstance(context, Dispatchers.IO.asExecutor())
                    .addOnSuccessListener { attachCastListener(it.sessionManager) }
                    .addOnFailureListener(::onCastUnavailable)
            } catch (e: Exception) {
                onCastUnavailable(e)
            }
        }
    }

    private fun attachCastListener(sessionManager: SessionManager) {
        // Mientras cargaba pudo dejar de hacer falta, o haberlo puesto otra petición.
        if (!castListenerRegistered.get() || castSessionManager != null) return
        sessionManager.addSessionManagerListener(sessionManagerListener, CastSession::class.java)
        castSessionManager = sessionManager
    }

    private fun onCastUnavailable(e: Exception) {
        castListenerRegistered.set(false)
        Log.w("PlaybackManager", "Cast SDK not available", e)
    }

    private fun unregisterCastListener() {
        if (!castListenerRegistered.compareAndSet(true, false)) return
        scope.launch(Dispatchers.Main) {
            // Si entre tanto se volvió a pedir, se queda puesto.
            if (castListenerRegistered.get()) return@launch
            try {
                castSessionManager?.removeSessionManagerListener(sessionManagerListener, CastSession::class.java)
            } catch (_: Exception) {}
            castSessionManager = null
        }
    }

    /**
     * Crea perezosamente el segundo ExoPlayer (`player2` / `shadowPlayer`) solo cuando se
     * necesita una transición dual (Crossfade, Crossmix o Blend Skips). En reproducción normal
     * ahorra la mitad de hilos, sinks, efectos de audio y operaciones `setMediaItems`.
     */
    private fun ensureShadowPlayer(syncQueue: Boolean = true): ExoPlayer {
        val existing = shadowPlayer
        val target = if (existing != null) {
            existing
        } else {
            val created = createExoPlayer(monoProcessor2, eqProcessor2, vocalProcessor2, crossmixProcessor2, configuredFloatOutput)
            player2 = created
            player2Listener = createPlayerListener(created).also { created.addListener(it) }
            shadowPlayer = created
            shadowQueueSyncedVersion = -1L
            val pure = currentAudioSettings.pureDirectEnabled
            monoProcessor2.setEnabled(!pure && currentAudioSettings.monoEnabled)
            eqProcessor2.setTuning(if (pure) EqTuning.OFF else currentAudioSettings.toEqTuning())
            applyAudioEffects(created)
            val chosen = AudioRouting.infoFor(audioManager, AudioRouting.selectedId.value)
            val preferred = chosen ?: AudioRouting.preferredUsb(audioManager).takeIf { currentAudioSettings.preferUsbDac }
            runCatching { created.setPreferredAudioDevice(preferred) }
            created
        }
        if (syncQueue && shadowQueueSyncedVersion != queueContentVersion) {
            val source = (activePlayer as? ExoPlayer) ?: player1
            val count = source.mediaItemCount
            if (count > 0) {
                val items = List(count) { source.getMediaItemAt(it) }
                val idx = source.currentMediaItemIndex.takeIf { it in 0 until count } ?: 0
                target.setMediaItems(items, idx, 0L)
            } else {
                target.clearMediaItems()
            }
            target.repeatMode = source.repeatMode
            target.shuffleModeEnabled = source.shuffleModeEnabled
            shadowQueueSyncedVersion = queueContentVersion
        }
        return target
    }

    private val sessionManagerListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) {
            activeCastDeviceName = session.castDevice?.friendlyName
            ensureAudioServerStarted()
            switchToCastPlayer()
        }
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            activeCastDeviceName = session.castDevice?.friendlyName
            ensureAudioServerStarted()
            switchToCastPlayer()
        }
        override fun onSessionEnded(session: CastSession, error: Int) {
            activeCastDeviceName = null
            switchToLocalPlayer()
            stopAudioServerIfRunning()
        }
        override fun onSessionStarting(session: CastSession) {}
        override fun onSessionStartFailed(session: CastSession, error: Int) {}
        override fun onSessionEnding(session: CastSession) {}
        override fun onSessionResuming(session: CastSession, sessionId: String) {}
        override fun onSessionResumeFailed(session: CastSession, error: Int) {}
        override fun onSessionSuspended(session: CastSession, reason: Int) {}
    }

    private class AudioEffectsContainer {
        var loudnessEnhancer: LoudnessEnhancer? = null
        var lastSid: Int = C.AUDIO_SESSION_ID_UNSET

        fun release() {
            loudnessEnhancer?.release(); loudnessEnhancer = null
            lastSid = C.AUDIO_SESSION_ID_UNSET
        }
    }

    private val player1Effects = AudioEffectsContainer()
    private val player2Effects = AudioEffectsContainer()
    private val globallyFailedEffectTypes = mutableSetOf<String>()
    
    private var currentAudioSettings = AudioSettings()

    /** Identidad con la que se descarga cualquier URL sin cliente registrado (el CDN valida coincida). */
    private val YT_MUSIC_USER_AGENT = "com.google.android.apps.youtube.music/6.42.52 (Linux; U; Android 14; es_MX)"

    /**
     * Fábrica HTTP respaldada por OkHttp compartiendo el mismo `ConnectionPool` HTTP/2 que
     * [com.soundly.cloud.CloudRepository.streamingHttpClient]. Reutiliza la conexión TLS 1.3 / h2
     * recién calentada por el sondeo del CDN (0ms handshake al abrir el byte 0) y mantiene
     * conexiones persistentes entre trozos de [BoundedRangeDataSource].
     */
    private fun httpDataSourceFactoryFor(userAgent: String): OkHttpDataSource.Factory =
        OkHttpDataSource.Factory(cloudRepository.streamingHttpClient)
            .setUserAgent(userAgent)

    @Volatile
    private var simpleCacheCreated = false

    private val streamCacheEvictor by lazy { AdjustableLruCacheEvictor(MusicCacheLimit.read(context)) }

    private val simpleCache: SimpleCache by lazy {
        val cacheDir = File(context.cacheDir, "soundly_media_cache")
        val databaseProvider = StandaloneDatabaseProvider(context)
        SimpleCache(
            cacheDir,
            streamCacheEvictor,
            databaseProvider
        ).also { simpleCacheCreated = true }
    }

    /** Guarda el nuevo límite de la caché de streaming y desaloja al momento lo que sobre. */
    suspend fun setStreamCacheLimit(bytes: Long) = withContext(Dispatchers.IO) {
        MusicCacheLimit.write(context, bytes)
        streamCacheEvictor.updateLimit(simpleCache, bytes)
    }

    /** Limpia la caché de streaming de ExoPlayer de forma segura sin corromper SimpleCache activo. */
    suspend fun clearStreamCache() = withContext(Dispatchers.IO) {
        if (simpleCacheCreated) {
            runCatching {
                simpleCache.keys.toList().forEach { key ->
                    runCatching { simpleCache.removeResource(key) }
                }
            }
        } else {
            val dir = File(context.cacheDir, "soundly_media_cache")
            if (dir.exists()) {
                dir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
            }
        }
    }

    private val mediaDataSourceFactory: androidx.media3.datasource.DataSource.Factory by lazy {
        val routingFactory = ClientRoutingDataSource.Factory(
            createDataSourceFor = { userAgent ->
                httpDataSourceFactoryFor(userAgent).createDataSource()
            },
            fallback = httpDataSourceFactoryFor(YT_MUSIC_USER_AGENT),
        )
        val headerResolvingFactory = ResolvingDataSource.Factory(routingFactory) { dataSpec ->
            val extraHeaders = StreamHeaders.extraHeadersFor(dataSpec.uri.toString())
            if (extraHeaders.isEmpty()) dataSpec else dataSpec.withRequestHeaders(extraHeaders)
        }
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(headerResolvingFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val streamFactory = androidx.media3.datasource.DataSource.Factory {
            // «Sin caché»: ir directo a la red evita escribir en disco para desalojar enseguida.
            if (MusicCacheLimit.read(context) == MusicCacheLimit.NONE) {
                headerResolvingFactory.createDataSource()
            } else {
                cacheDataSourceFactory.createDataSource()
            }
        }
        DefaultDataSource.Factory(context, streamFactory)
    }

    /**
     * Read-only CacheDataSource used by Crossmix analysis and ONNX vocal separation so
     * background decoding never acquires or blocks on SimpleCache write locks held by ExoPlayer.
     */
    private val analysisDataSourceFactory: androidx.media3.datasource.DataSource.Factory by lazy {
        val routingFactory = ClientRoutingDataSource.Factory(
            createDataSourceFor = { userAgent ->
                httpDataSourceFactoryFor(userAgent).createDataSource()
            },
            fallback = httpDataSourceFactoryFor(YT_MUSIC_USER_AGENT),
        )
        val headerResolvingFactory = ResolvingDataSource.Factory(routingFactory) { dataSpec ->
            val extraHeaders = StreamHeaders.extraHeadersFor(dataSpec.uri.toString())
            if (extraHeaders.isEmpty()) dataSpec else dataSpec.withRequestHeaders(extraHeaders)
        }
        val readOnlyCacheFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(headerResolvingFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        DefaultDataSource.Factory(context, readOnlyCacheFactory)
    }

    private fun createExoPlayer(
        processor: MonoAudioProcessor,
        equalizer: SoundlyEqualizerProcessor,
        vocal: SingVocalMixer,
        crossmix: CrossmixTransitionAudioProcessor,
        enableFloat: Boolean,
    ): ExoPlayer {
        var owner: ExoPlayer? = null
        val renderersFactory: RenderersFactory = object : DefaultRenderersFactory(context) {
            init {
                setEnableAudioFloatOutput(enableFloat)
            }

            override fun buildAudioSink(ctx: Context, float: Boolean, params: Boolean): AudioSink {
                val bufProfile = currentAudioSettings.outputBufferProfile
                val bufferProvider = androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder()
                    .setMinPcmBufferDurationUs(bufProfile.minDurationUs)
                    .setMaxPcmBufferDurationUs(bufProfile.maxDurationUs)
                    .setPcmBufferMultiplicationFactor(bufProfile.multiplicationFactor)
                    .build()
                val delegate = DefaultAudioSink.Builder(ctx)
                    .setEnableFloatOutput(enableFloat)
                    .setEnableAudioTrackPlaybackParams(true)
                    .setAudioTrackBufferSizeProvider(bufferProvider)
                    .setAudioProcessors(arrayOf(processor, equalizer, crossmix))
                    .build()
                return OutputPrecisionSink(
                    delegate = delegate,
                    enableFloatOutput = enableFloat,
                    mono = processor,
                    equalizer = equalizer,
                    crossmix = crossmix,
                    vocal = vocal,
                    audible = { owner != null && owner === audibleExo },
                )
            }
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 800,
                /* maxBufferMs = */ 20_000,
                /* bufferForPlaybackMs = */ 50,
                /* bufferForPlaybackAfterRebufferMs = */ 150
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(mediaDataSourceFactory)

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setLooper(playbackLooper)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, false)
            .setHandleAudioBecomingNoisy(currentAudioSettings.pauseOnDisconnect)
            .build()
        owner = player
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
            ) {
                if (player !== activePlayer) return
                AudioOutputStatus.updateTrack(
                    mimeType = format.sampleMimeType,
                    sampleRateHz = format.sampleRate,
                    channels = format.channelCount,
                    bitrateBps = format.bitrate,
                )
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                if (player !== activePlayer) return
                AudioOutputStatus.updateDecoder(decoderName)
            }
        })
        return player
    }

    private fun createPlayerListener(owner: Player): Player.Listener = object : Player.Listener {
        private fun isOwnerActive(): Boolean = owner === activePlayer

        override fun onPlayerError(error: PlaybackException) {
            if (!isOwnerActive()) return
            Log.e("PlaybackManager", "ExoPlayer error de reproducción: ${error.message} (Code: ${error.errorCodeName})", error)
            if (activePlayer.playerError != error) return

            // Una URL caducada (403 del CDN) no debe dejar la pista muda para siempre: se reintenta
            // UNA vez resolviendo de nuevo sin memo ni vetos y, si vuelve a fallar, se salta a la
            // siguiente en vez de quedarse atascado en la pista rota.
            val failedIndex = activePlayer.currentMediaItemIndex
            val failedSong = playlist.getOrNull(failedIndex)
            val alreadyRetried = !errorRetriedIndices.add(failedIndex)

            scope.launch(activePlayerDispatcher) {
                if (!alreadyRetried && failedSong != null) {
                    val refreshed = withContext(Dispatchers.IO) {
                        resolveSongIfNeeded(failedSong, forceRefresh = true)
                    }
                    if (!refreshed.isUnresolvedCloud() && refreshed.path != failedSong.path) {
                        if (failedIndex in playlist.indices && playlist[failedIndex].id == failedSong.id) {
                            queueController.replaceAt(failedIndex, refreshed)
                        }
                        val item = refreshed.toMediaItem(isCasting = isCastingPlayer())
                        replaceMediaItemOnActivePlayer(failedIndex, item)
                        withShadowPlayer { it.replaceMediaItem(failedIndex, item) }
                        activePlayer.prepare()
                        activePlayer.playWhenReady = true
                        return@launch
                    }
                }
                if (activePlayer.hasNextMediaItem() && consecutivePlayerErrors < MAX_CONSECUTIVE_PLAYER_ERRORS) {
                    consecutivePlayerErrors++
                    delay(400L * consecutivePlayerErrors)
                    activePlayer.seekToNextMediaItem()
                    activePlayer.playWhenReady = true
                } else {
                    consecutivePlayerErrors = 0
                    activePlayer.playWhenReady = false
                    abandonAudioFocus()
                }
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!isOwnerActive()) return
            if (isRestoringQueue) return
            clearPendingRestoreState()
            val incomingMediaId = mediaItem?.mediaId
            val isSameTrackReplaced = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                incomingMediaId != null && incomingMediaId == currentTrackMediaId
            if (!isSameTrackReplaced) {
                // currentPosition ya pertenece a la nueva pista: cerrar la anterior con
                // la última posición muestreada antes de reiniciarla (patrón BitChord).
                cloudRepository.onPlaybackTrackChanged(lastTrackedPositionSec)
                lastTrackedPositionSec = 0L
                persistCurrentPosition()
            }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                activeTrackedSong?.let { finished ->
                    scope.launch { repository.recordTasteSignal(finished.id, finished.artist, "COMPLETE", 1.5f) }
                }
            }
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                resetVocalToActive()
            }
            syncActiveVocalTrack()
            // Pista nueva (avance, salto o repetición): se le concede de nuevo el intento de
            // reintento. Editar la lista (reemplazar una URL o encolar similares) no cuenta: si no,
            // un reintento se limpiaría a sí mismo y se entraría en bucle.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                errorRetriedIndices.clear()
            }
            val index = activePlayer.currentMediaItemIndex
            if (index in playlist.indices) {
                val song = playlist[index]
                if (song.needsCloudResolution()) {
                    scope.launch {
                        resolveSongAtIndex(index)
                    }
                } else if (activePlayer.isPlaying) {
                    notifyCurrentTrackPlaying(song)
                }

                // Precarga proactiva de la siguiente pista en orden real (diferida 800ms para
                // no competir con el arranque y primer búfer de la pista actual).
                val nextIndex = activePlayer.nextMediaItemIndex
                if (nextIndex != C.INDEX_UNSET && nextIndex in playlist.indices) {
                    val nextSong = playlist[nextIndex]
                    if (nextSong.needsCloudResolution()) {
                        scope.launch(Dispatchers.IO) {
                            delay(800)
                            val resolved = resolveSongIfNeeded(nextSong)
                            if (!resolved.isUnresolvedCloud() && resolved.path != nextSong.path) {
                                withContext(activePlayerDispatcher) {
                                    if (nextIndex in playlist.indices && playlist[nextIndex].id == nextSong.id) {
                                        queueController.replaceAt(nextIndex, resolved)
                                        val item = resolved.toMediaItem(isCasting = isCastingPlayer())
                                        replaceMediaItemOnActivePlayer(nextIndex, item)
                                        withShadowPlayer { it.replaceMediaItem(nextIndex, item) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (!isOwnerActive()) return
                if (reason == Player.DISCONTINUITY_REASON_SEEK &&
                    activePlayer is ExoPlayer &&
                    newPosition.mediaItem?.mediaId == activePlayer.currentMediaItem?.mediaId &&
                    kotlin.math.abs(newPosition.positionMs - activePlayer.currentPosition) < 250L
                ) {
                    vocalProcessorFor(activePlayer)?.reset()
                    withCrossmixDirector { it.onUserSeek() }
                }
            }

            private suspend fun resolveSongAtIndex(index: Int) {
                val targetSong = playlist.getOrNull(index) ?: return
                val resolvedSong = withContext(Dispatchers.IO) { resolveSongIfNeeded(targetSong) }
                if (resolvedSong.isUnresolvedCloud() || resolvedSong.path == targetSong.path) return

                // Registrar el videoId conocido para tracking cuando la pista empiece a sonar.
                val resolvedVideoId = cloudVideoId(targetSong) ?: cloudVideoId(resolvedSong)
                if (!resolvedVideoId.isNullOrBlank()) {
                    cloudRepository.registerVideoId(resolvedVideoId)
                }

                withContext(activePlayerDispatcher) {
                    if (index in playlist.indices && playlist[index].id == targetSong.id) {
                        queueController.replaceAt(index, resolvedSong)
                        val mediaItem = resolvedSong.toMediaItem(isCasting = isCastingPlayer())
                        replaceMediaItemOnActivePlayer(index, mediaItem)
                        withShadowPlayer { it.replaceMediaItem(index, mediaItem) }
                        if (index == activePlayer.currentMediaItemIndex) {
                            if (!resolvedVideoId.isNullOrBlank()) {
                                currentTrackVideoId = resolvedVideoId
                            }
                            activePlayer.prepare()
                            activePlayer.play()
                            syncActiveVocalTrack()
                            if (isCastingPlayer()) maybeUpgradeCastItemToVideo()
                        }
                    }
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (player != activePlayer) return

                var needNotificationRefresh = false
                val hasTrackTransition = events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)
                val hasMetadataChange = events.contains(Player.EVENT_MEDIA_METADATA_CHANGED)
                val hasShuffleChange = events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
                val hasRepeatChange = events.contains(Player.EVENT_REPEAT_MODE_CHANGED)
                val hasPositionDiscontinuity = events.contains(Player.EVENT_POSITION_DISCONTINUITY)
                val hasPlaybackStateChange = events.containsAny(
                    Player.EVENT_PLAY_WHEN_READY_CHANGED,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_TIMELINE_CHANGED,
                )

                if (hasShuffleChange) syncShadowToActive()

                if (hasTrackTransition) {
                    val curId = activePlayer.currentMediaItem?.mediaId
                    if (curId != lastCrossmixMediaId) {
                        lastCrossmixMediaId = curId
                        withCrossmixDirector { it.onItemChanged() }
                    }
                    if (isCastingPlayer()) {
                        val isVideoNow = activePlayer.currentMediaItem?.localConfiguration?.mimeType
                            ?.startsWith("video/", ignoreCase = true) == true
                        castingVideoActive = isVideoNow
                        maybeUpgradeCastItemToVideo()
                    }
                    updateMetadata(isTrackTransition = true)
                    updateCustomLayout(notifyService = false)
                    needNotificationRefresh = true
                } else if (hasMetadataChange) {
                    // Actualización ligera de etiquetas (p. ej. ID3 extraído al preparar): no re-graba
                    // historial ni borra carátula ni vuelve a ejecutar Palette si la URI no cambió.
                    updateMetadata(isTrackTransition = false)
                    needNotificationRefresh = true
                } else if (hasShuffleChange || hasRepeatChange || hasPositionDiscontinuity) {
                    if (hasShuffleChange || hasRepeatChange) {
                        updateCustomLayout(notifyService = false)
                        needNotificationRefresh = true
                    }
                    if (!hasPlaybackStateChange) {
                        pushPlaybackState()
                    }
                }

                if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)) {
                    if (activePlayer.playWhenReady && currentAudioSettings.isResting) {
                        val now = System.currentTimeMillis()
                        if (now < currentAudioSettings.restEndTime) {
                            activePlayer.pause()
                            Log.d("PlaybackManager", "Safe Playback: Rest Mode active. Playback blocked.")
                        } else {
                            scope.launch { audioSettingsRepository.updateIsResting(false, 0L) }
                        }
                    }
                }

                if (hasPlaybackStateChange) {
                    if (activePlayer.isPlaying) {
                        clearPendingRestoreState()
                    }
                    pushPlaybackState()
                    handleProgressTicker()
                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                        vocalProcessorFor(activePlayer)?.setPlaybackActive(activePlayer.isPlaying)
                        if (activePlayer.isPlaying) {
                            notifyCurrentTrackPlaying()
                        } else if (activePlayer.playbackState == Player.STATE_READY) {
                            cloudRepository.onPlaybackPaused(lastTrackedPositionSec)
                            persistCurrentPosition()
                        }
                    }
                    needNotificationRefresh = true
                }

                if (needNotificationRefresh) {
                    notifyServiceNotificationUpdate()
                }

                if (events.containsAny(
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                    )
                ) {
                    withCrossmixDirector { it.schedule() }
                    if (!isCastingPlayer()) prepareSkipCue()
                }
            }

        override fun onPlaybackStateChanged(state: Int) {
            if (!isOwnerActive()) return
            if (state == Player.STATE_READY) {
                consecutivePlayerErrors = 0
            }
            if (state == Player.STATE_READY && !activePlayer.isPlaying && !isRestoringQueue) {
                val curId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull()
                if (curId != null && curId == pendingRestoreSongId) {
                    val dur = activePlayer.duration
                    if (dur != C.TIME_UNSET && dur > 0L) {
                        pendingRestoreDurationMs = dur
                    }
                }
            }
            if (state == Player.STATE_ENDED) {
                // Cerrar la sesión de historial con final=1 cuando la pista termina
                // (último tema de la cola o antes de repetir en REPEAT_MODE_ONE).
                val finalPosSec = maxOf(lastTrackedPositionSec, (activePlayer.currentPosition / 1000L).coerceAtLeast(0L))
                cloudRepository.onPlaybackFinished(finalPosSec)
                lastTrackedPositionSec = 0L
                if (activePlayer.repeatMode == Player.REPEAT_MODE_ONE) {
                    activePlayer.seekTo(activePlayer.currentMediaItemIndex, 0L)
                    activePlayer.playWhenReady = true
                }
            }
        }

        override fun onAudioSessionIdChanged(id: Int) {
            (owner as? ExoPlayer)?.let { applyAudioEffects(it) }
        }
    }

    @Volatile
    var mediaSession: MediaSession? = null
        private set

    private val playlist: List<Song>
        get() = queueController.playlist

    private val queueTiers: List<QueueTier>
        get() = queueController.queueTiers

    private var queueSourceTitle: String?
        get() = queueController.queueSourceTitle
        set(value) {
            queueController.queueSourceTitle = value
        }

    private var autoplayEnabled: Boolean
        get() = queueController.autoplayEnabled
        set(value) {
            queueController.autoplayEnabled = value
        }

    private val queueContentVersion: Long
        get() = queueController.queueContentVersion

    private var hasInitializedQueue = false
    private var restoredQueue = false
    private var lastPersistWallTimeMs: Long = 0L

    @Volatile private var isRestoringQueue = false
    @Volatile private var restoreAttemptStarted = false
    @Volatile private var pendingRestoreSongId: Long? = null
    @Volatile private var pendingRestorePositionMs: Long = 0L
    @Volatile private var pendingRestoreDurationMs: Long = 0L
    @Volatile private var pendingCloudResolutionOnPlay = false

    private fun clearPendingRestoreState() {
        pendingRestoreSongId = null
        pendingRestorePositionMs = 0L
        pendingRestoreDurationMs = 0L
        pendingCloudResolutionOnPlay = false
    }

    private fun resolveEffectivePositionMs(songId: Long?, playerPosMs: Long): Long {
        if (songId != null && songId == pendingRestoreSongId) {
            val isReadyWithRealPos = !pendingCloudResolutionOnPlay &&
                activePlayer.playbackState == Player.STATE_READY &&
                (playerPosMs > 0L || pendingRestorePositionMs == 0L)
            return if (isReadyWithRealPos) playerPosMs else pendingRestorePositionMs.coerceAtLeast(0L)
        }
        return playerPosMs
    }

    private fun resolveEffectiveDurationMs(songId: Long?, playerDurMs: Long): Long {
        if (playerDurMs > 0L) return playerDurMs
        if (songId != null && songId == pendingRestoreSongId && pendingRestoreDurationMs > 0L) {
            return pendingRestoreDurationMs
        }
        return currentSong()?.duration?.takeIf { it > 0L } ?: 0L
    }
    private var lastLyricsRequestKey: String? = null
    private var lastArtistRequestKey: String? = null
    private var favoriteSongIds: Set<Long> = emptySet()
    private var isSessionWarm = false
    private var hasRequestedServiceStart = false

    private var lastRecordedPlayKey: String? = null
    private var playSessionNonce: Long = 0L
    private var currentTrackVideoId: String? = null
    private var currentTrackMediaId: String? = null

    /** Índices de la cola que ya gastaron su reintento tras un error del reproductor. */
    private val errorRetriedIndices = mutableSetOf<Int>()

    /**
     * Inicializa `player1` exclusivamente dentro del hilo `SoundlyPlayback`, evitando bloquear el
     * hilo Main durante la inyección de Hilt o el primer frame del Home Screen.
     */
    private fun ensurePlayerInitialized() {
        if (::player1.isInitialized) return
        player1 = createExoPlayer(monoProcessor1, eqProcessor1, vocalProcessor1, crossmixProcessor1, enableFloat = false)
        activePlayer = player1
        audibleExo = player1
        player1Listener = createPlayerListener(player1).also { player1.addListener(it) }
        registerOutputWatcher()
    }

    init {
        // 1. Inicializar ExoPlayer fuera del hilo Main en el hilo dedicado SoundlyPlayback.
        scope.launch {
            ensurePlayerInitialized()
            if (!hasInitializedQueue && !restoredQueue) {
                restorePersistedPlaybackStateV2()
            }
        }

        // 2. El registro de Cast SDK espera a que la pantalla esté quieta (ver registerCastListener).
        // `LocalAudioServer` y `CastPlayer` solo se crean si hay sesión de Cast.
        scope.launch(Dispatchers.Main) {
            registerCastListener()
        }

        // Comprobar presencia de widgets en IO.
        artworkCoordinator.refreshWidgetPresenceAsync()
        VocalModels.addOnChangedListener(vocalModelsChangedListener)

        scope.launch {
            audioSettingsRepository.audioSettingsFlow.collect {
                ensurePlayerInitialized()
                applyAudioSettings(it)
            }
        }
        scope.launch {
            cloudRepository.historyRevision.collect {
                ensurePlayerInitialized()
                cloudRepository.resetPlaybackTracking()
                withContext(activePlayerDispatcher) {
                    if (activePlayer.isPlaying) {
                        notifyCurrentTrackPlaying()
                    }
                }
            }
        }
        scope.launch {
            AudioRouting.selectedId.collect {
                ensurePlayerInitialized()
                requestOutputReconfiguration()
            }
        }
        scope.launch {
            repository.librarySongsFlow.collect { songs ->
                if (songs.isNotEmpty() && !hasInitializedQueue && !restoredQueue) {
                    ensurePlayerInitialized()
                    restoreSavedQueue(songs)
                }
            }
        }
        scope.launch {
            repository.favoriteSongIdsFlow.collect {
                ensurePlayerInitialized()
                favoriteSongIds = it
                dispatchToActivePlayer { syncFavoriteState() }
            }
        }
    }

    fun prewarm() {
        scope.launch {
            ensurePlayerInitialized()
            ensureSessionInternal(context)
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (!currentAudioSettings.audioFocusEnabled) return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(AndroidAudioAttributes.Builder()
                    .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
                    .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusChangeListener, playbackHandler)
                .build()
            audioFocusRequest = request
            audioManager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        return result != AudioManager.AUDIOFOCUS_REQUEST_FAILED
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
    }

    fun ensureSession(serviceContext: Context = context) {
        mediaSession?.let { existing ->
            isSessionWarm = true
            notifySessionAdded(existing)
            return
        }
        val targetLooper = if (castingActive) Looper.getMainLooper() else playbackLooper
        if (Looper.myLooper() == targetLooper) {
            if (!castingActive) ensurePlayerInitialized()
            ensureSessionInternal(serviceContext)
            mediaSession?.let { created ->
                notifySessionAdded(created)
                notifyServiceNotificationUpdate()
            }
            return
        }
        if (sessionCreationRequested.compareAndSet(false, true)) {
            val handler = if (castingActive) Handler(Looper.getMainLooper()) else playbackHandler
            handler.post {
                try {
                    if (!castingActive) ensurePlayerInitialized()
                    ensureSessionInternal(serviceContext)
                    mediaSession?.let { created ->
                        notifySessionAdded(created)
                        notifyServiceNotificationUpdate()
                    }
                } catch (e: Exception) {
                    Log.e("PlaybackManager", "ensureSession failed on target looper", e)
                } finally {
                    sessionCreationRequested.set(false)
                }
            }
        }
    }

    private fun ensureSessionInternal(serviceContext: Context = context) {
        Log.d("PlaybackManager", "ensureSessionInternal called, current session: $mediaSession")
        registerOutputWatcher()
        registerCastListener()
        if (mediaSession != null) { isSessionWarm = true; return }
        val intent = PendingIntent.getActivity(serviceContext, 0, Intent(serviceContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        val callback = object : MediaSession.Callback {
            override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand("ACTION_LIKE", Bundle.EMPTY))
                    .add(SessionCommand("ACTION_SHUFFLE", Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setCustomLayout(getCustomLayoutList())
                    .build()
            }

            override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, command: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
                when (command.customAction) {
                    "ACTION_LIKE" -> toggleCurrentSongFavorite()
                    "ACTION_SHUFFLE" -> toggleShuffle()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            /** "Reproduce" sin nada cargado. De recuperar la cola se encarga la app, que además resuelve las de la nube. */
            override fun onPlaybackResumption(session: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                outsideRequests.get().resumeLast()
                return Futures.immediateFailedFuture(IllegalStateException("La cola se está recuperando"))
            }

            /**
             * "Pon … en Soundly": el asistente manda lo que se dijo, no una canción. La busca y la pone la app, y
             * el fallo solo evita que la sesión sustituya la cola por lo que no es una canción.
             */
            override fun onSetMediaItems(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
                startIndex: Int,
                startPositionMs: Long,
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                val request = mediaItems.singleOrNull()?.requestMetadata
                val uri = request?.mediaUri
                val query = request?.searchQuery
                when {
                    query != null -> outsideRequests.get().playSearch(query, request.extras)
                    uri != null -> outsideRequests.get().playUri(uri)
                    else -> return super.onSetMediaItems(session, controller, mediaItems, startIndex, startPositionMs)
                }
                return Futures.immediateFailedFuture(UnsupportedOperationException("Lo pone la app"))
            }

            override fun onSetRating(session: MediaSession, controller: MediaSession.ControllerInfo, rating: Rating): ListenableFuture<SessionResult> {
                val isLiked = when (rating) {
                    is HeartRating -> rating.isHeart
                    is ThumbRating -> rating.isThumbsUp
                    else -> return super.onSetRating(session, controller, rating)
                }
                if (uiState.value.isCurrentSongFavorite != isLiked) toggleCurrentSongFavorite()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        }

        mediaSession = MediaSession.Builder(serviceContext, activePlayer)
            .setSessionActivity(intent)
            .setCallback(callback)
            .setCustomLayout(getCustomLayoutList())
            .build()

        isSessionWarm = true
    }

    private fun getCustomLayoutList(): ImmutableList<CommandButton> {
        val id = activePlayer.currentMediaItem?.mediaId?.toLongOrNull()
        val isFav = id != null && id in favoriteSongIds

        val likeBtn = CommandButton.Builder()
            .setDisplayName("Like")
            .setSessionCommand(SessionCommand("ACTION_LIKE", Bundle.EMPTY))
            .setCustomIconResId(if (isFav) R.drawable.ic_favorite else R.drawable.ic_favorite_border)
            .build()

        val shuffleBtn = CommandButton.Builder()
            .setDisplayName("Shuffle")
            .setSessionCommand(SessionCommand("ACTION_SHUFFLE", Bundle.EMPTY))
            .setCustomIconResId(R.drawable.ic_shuffle)
            .setEnabled(true)
            .build()

        return ImmutableList.of(likeBtn, shuffleBtn)
    }

    private fun updateCustomLayout(notifyService: Boolean = true) {
        mediaSession?.setCustomLayout(getCustomLayoutList())
        if (notifyService) {
            notifyServiceNotificationUpdate()
        }
    }

    fun playFromService() {
        dispatchToActivePlayer {
            if (!activePlayer.playWhenReady) {
                playPauseInternal()
            } else {
                activePlayer.play()
            }
        }
    }

    fun pauseFromService() {
        dispatchToActivePlayer {
            if (activePlayer.playWhenReady) {
                playPauseInternal()
            } else {
                activePlayer.pause()
            }
        }
    }

    fun playPause() {
        dispatchToActivePlayer { playPauseInternal() }
    }

    private fun playPauseInternal() {
        transportFadeJob?.cancel()
        cancelStylePreviewInternal()
        val directorMixing = crossmixDirector.isTransitioning
        val currentShadow = shadowPlayer
        val outgoingMixed = if (directorMixing && currentShadow != null) crossmixDirector.hasActiveOutgoing(currentShadow) else false
        if (activePlayer.playWhenReady) {
            // Ping de pausa con la posición escuchada (sin cerrar la sesión para reutilizar CPN al reanudar)
            val pausePosSec = maxOf(lastTrackedPositionSec, (activePlayer.currentPosition / 1000L).coerceAtLeast(0L))
            cloudRepository.onPlaybackPaused(pausePosSec)
            if (directorMixing) {
                activePlayer.pause()
                if (outgoingMixed) currentShadow?.pause()
                abandonAudioFocus()
                persistCurrentPosition()
                return
            }
            stopCrossfade(jumpToFinish = false)
            if (currentAudioSettings.transportFadeEnabled && !isCrossfading) {
                val fadeMs = (currentAudioSettings.transportFadeSeconds * 1_000f).toLong().coerceIn(150L, 3_000L)
                val target = activePlayer
                val fx = currentAudioSettings.transportEffect
                val proc = processorFor(target)
                val useDsp = fx != TransportEffect.OFF && proc != null && proc.canRender && target is ExoPlayer
                transportFadeJob = scope.launch(activePlayerDispatcher) {
                    try {
                        if (useDsp && proc != null) {
                            val nowPos = target.currentPosition.toDouble()
                            val bpm = target.currentMediaItem?.mediaId
                                ?.let { crossmixAnalyses.cached(it)?.effectiveOutBpm } ?: 120f
                            val musicalBeatMs = (60_000.0 / bpm.coerceIn(60f, 200f))
                            proc.arm(
                                CrossmixTransitionAudioProcessor.Script(
                                    role = CrossmixRole.Outgoing,
                                    style = CrossmixStyle.SilkBlend,
                                    variation = 0,
                                    lengthBeats = 8f,
                                    anchorMs = nowPos,
                                    mediaPerBeatMs = (fadeMs / 8.0).coerceAtLeast(25.0),
                                    musicalBeatMs = musicalBeatMs,
                                    endBeat = 8.5f,
                                    calibrationMs = nowPos,
                                    calibrationNanos = System.nanoTime(),
                                    transport = fx,
                                    transportLengthMs = fadeMs.toFloat(),
                                )
                            )
                            delay(fadeMs)
                            target.pause()
                            proc.clear()
                        } else {
                            val steps = (fadeMs / 16L).toInt().coerceIn(5, 80)
                            val stepDelay = (fadeMs / steps).coerceAtLeast(8L)
                            val startVol = target.volume.coerceIn(0f, 1f)
                            for (i in 1..steps) {
                                val t = i.toFloat() / steps
                                val s = 1f - (t * t * (3f - 2f * t))
                                target.volume = startVol * s
                                delay(stepDelay)
                            }
                            target.pause()
                            target.volume = 1f
                        }
                        abandonAudioFocus()
                        persistCurrentPosition()
                    } catch (c: CancellationException) {
                        proc?.clear()
                        target.volume = 1f
                        throw c
                    }
                }
            } else {
                activePlayer.pause()
                activePlayer.volume = 1f
                abandonAudioFocus()
                persistCurrentPosition()
            }
        } else {
            val activeIdx = activePlayer.currentMediaItemIndex
            val current = playlist.getOrNull(activeIdx) ?: currentSong()
            if (current != null && (pendingCloudResolutionOnPlay || (current.needsCloudResolution() && activePlayer.playbackState == Player.STATE_IDLE))) {
                val resumePos = if (pendingRestoreSongId == current.id && pendingRestorePositionMs > 0L) {
                    pendingRestorePositionMs
                } else {
                    activePlayer.currentPosition.coerceAtLeast(0L)
                }
                resolveAndResumeRestoredTrack(
                    index = activeIdx.coerceAtLeast(0),
                    song = current,
                    resumePositionMs = resumePos,
                )
                return
            }
            if (requestAudioFocus()) {
                ensureServiceRunning()
                if (!isSessionWarm) ensureSessionInternal()
                val currentId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull()
                if (currentId != null && currentId == pendingRestoreSongId && pendingRestorePositionMs > 0L && activePlayer.currentPosition == 0L) {
                    activePlayer.seekTo(pendingRestorePositionMs)
                }
                if (activePlayer.playbackState == Player.STATE_IDLE && activePlayer.mediaItemCount > 0) {
                    activePlayer.prepare()
                }
                if (directorMixing) {
                    activePlayer.volume = 1f
                    activePlayer.playWhenReady = true
                    activePlayer.play()
                    if (outgoingMixed && currentShadow != null) {
                        currentShadow.volume = 1f
                        currentShadow.playWhenReady = true
                        currentShadow.play()
                    }
                } else if (currentAudioSettings.transportFadeEnabled && !isCrossfading) {
                    val fadeMs = (currentAudioSettings.transportFadeSeconds * 1_000f).toLong().coerceIn(150L, 3_000L)
                    val target = activePlayer
                    val fx = currentAudioSettings.transportEffect
                    val proc = processorFor(target)
                    val useDsp = fx != TransportEffect.OFF && proc != null && proc.canRender && target is ExoPlayer
                    if (useDsp && proc != null) {
                        val nowPos = target.currentPosition.toDouble()
                        val bpm = target.currentMediaItem?.mediaId
                            ?.let { crossmixAnalyses.cached(it)?.effectiveOutBpm } ?: 120f
                        val musicalBeatMs = (60_000.0 / bpm.coerceIn(60f, 200f))
                        proc.arm(
                            CrossmixTransitionAudioProcessor.Script(
                                role = CrossmixRole.Incoming,
                                style = CrossmixStyle.SilkBlend,
                                variation = 0,
                                lengthBeats = 8f,
                                anchorMs = nowPos,
                                mediaPerBeatMs = (fadeMs / 8.0).coerceAtLeast(25.0),
                                musicalBeatMs = musicalBeatMs,
                                endBeat = 8.5f,
                                calibrationMs = nowPos,
                                calibrationNanos = System.nanoTime(),
                                transport = fx,
                                transportLengthMs = fadeMs.toFloat(),
                            )
                        )
                        target.volume = 1f
                        target.playWhenReady = true
                        target.play()
                        transportFadeJob = scope.launch(activePlayerDispatcher) {
                            try {
                                delay(fadeMs + 60L)
                                proc.finish()
                            } catch (c: CancellationException) {
                                proc.clear()
                                throw c
                            }
                        }
                    } else {
                        target.volume = 0f
                        target.playWhenReady = true
                        target.play()
                        transportFadeJob = scope.launch(activePlayerDispatcher) {
                            val steps = (fadeMs / 16L).toInt().coerceIn(5, 80)
                            val stepDelay = (fadeMs / steps).coerceAtLeast(8L)
                            for (i in 1..steps) {
                                if (!target.playWhenReady) break
                                val t = i.toFloat() / steps
                                target.volume = t * t * (3f - 2f * t)
                                delay(stepDelay)
                            }
                            target.volume = 1f
                        }
                    }
                } else {
                    activePlayer.volume = 1f
                    activePlayer.playWhenReady = true
                    activePlayer.play()
                }
            }
        }
    }

    private fun resolveAndResumeRestoredTrack(index: Int, song: Song, resumePositionMs: Long) {
        resumeJob?.cancel()
        playJob?.cancel()
        queuePrefetchJob?.cancel()
        val sessionNonce = playSessionNonce
        if (!requestAudioFocus()) return
        ensureServiceRunning()
        if (!isSessionWarm) ensureSessionInternal()

        updateUiState { it.copy(isLoading = true) }
        resumeJob = scope.launch(activePlayerDispatcher) {
            try {
                var resolved = withContext(Dispatchers.IO) { resolveSongIfNeeded(song) }
                if (resolved.isUnresolvedCloud()) {
                    resolved = withContext(Dispatchers.IO) { resolveSongIfNeeded(song, forceRefresh = true) }
                }
                if (playSessionNonce != sessionNonce) return@launch
                if (resolved.isUnresolvedCloud()) {
                    Log.e("PlaybackManager", "No se pudo reanudar la canción online guardada: ${song.title}")
                    updateMetadata(isTrackTransition = false)
                    return@launch
                }

                cloudVideoId(song)?.let { cloudRepository.registerVideoId(it) }
                cloudVideoId(resolved)?.let { cloudRepository.registerVideoId(it) }

                val safeIdx = index.coerceIn(0, (playlist.size - 1).coerceAtLeast(0))
                if (safeIdx !in playlist.indices) return@launch

                pendingCloudResolutionOnPlay = false
                pendingRestoreSongId = resolved.id
                pendingRestorePositionMs = resumePositionMs.coerceAtLeast(0L)
                if (resolved.duration > 0L && pendingRestoreDurationMs <= 0L) {
                    pendingRestoreDurationMs = resolved.duration
                }

                val updatedQueue = playlist.toMutableList().apply { set(safeIdx, resolved) }
                val updatedTiers = tiersSnapshot()
                val mediaItem = resolved.toMediaItem(isCasting = isCastingPlayer())

                isRestoringQueue = true
                try {
                    setQueue(updatedQueue, updatedTiers)
                    val exo = activePlayer as? ExoPlayer
                    if (exo != null && exo.mediaItemCount > safeIdx) {
                        exo.replaceMediaItem(safeIdx, mediaItem)
                        exo.seekTo(safeIdx, resumePositionMs.coerceAtLeast(0L))
                    } else {
                        val items = updatedQueue.map { it.toMediaItem(isCasting = isCastingPlayer()) }
                        activePlayer.setMediaItems(items, safeIdx, resumePositionMs.coerceAtLeast(0L))
                    }
                    shadowPlayer?.let { shadow ->
                        if (shadow.mediaItemCount > safeIdx) {
                            shadow.replaceMediaItem(safeIdx, mediaItem)
                        }
                    }
                } finally {
                    isRestoringQueue = false
                }

                activePlayer.volume = 1f
                activePlayer.prepare()
                activePlayer.playWhenReady = true
                activePlayer.play()
                syncActiveVocalTrack()
                updateMetadata(isTrackTransition = false)
                persistCurrentQueueAndState()

                val unresolvedUpcoming = upcomingQueueIndices(5)
                    .filter { it in updatedQueue.indices && it != safeIdx && updatedQueue[it].needsCloudResolution() }
                if (unresolvedUpcoming.isNotEmpty()) {
                    queuePrefetchJob = scope.launch(Dispatchers.IO) {
                        delay(900)
                        for (i in unresolvedUpcoming.take(4)) {
                            val songToResolve = updatedQueue.getOrNull(i) ?: continue
                            val resolvedUpcoming = resolveSongIfNeeded(songToResolve)
                            if (!resolvedUpcoming.isUnresolvedCloud() && resolvedUpcoming.path != songToResolve.path) {
                                withContext(activePlayerDispatcher) {
                                    if (i in playlist.indices && playlist[i].id == songToResolve.id) {
                                        queueController.replaceAt(i, resolvedUpcoming)
                                        val nextItem = resolvedUpcoming.toMediaItem(isCasting = isCastingPlayer())
                                        replaceMediaItemOnActivePlayer(i, nextItem)
                                        withShadowPlayer { it.replaceMediaItem(i, nextItem) }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } finally {
                if (playSessionNonce == sessionNonce) {
                    updateUiState { it.copy(isLoading = false) }
                }
            }
        }
    }

    fun playCollection(queue: List<Song>, startShuffled: Boolean, sourceTitle: String? = null) {
        if (queue.isEmpty()) return
        val startSong = if (startShuffled) queue.random() else queue.first()
        play(song = startSong, queue = queue, forceShuffle = startShuffled, sourceTitle = sourceTitle)
    }

    private fun deriveQueueSourceTitle(queue: List<Song>, explicit: String?): String? =
        queueController.deriveQueueSourceTitle(queue, explicit)

    /** Fija la cola y sus niveles a la vez; sin niveles válidos todo es contexto. */
    private fun setQueue(songs: List<Song>, tiers: List<QueueTier> = emptyList()) =
        queueController.setQueue(songs, tiers)

    /** Los niveles listos para editar, reparando una cola que llegó sin ellos. */
    private fun tiersSnapshot(): MutableList<QueueTier> =
        queueController.tiersSnapshot()

    /**
     * Índice donde termina el bloque de cola manual ("en cola") por delante de
     * [currentIndex].
     */
    private fun userQueueInsertionEnd(currentIndex: Int): Int =
        queueController.userQueueInsertionEnd(currentIndex)

    fun playNext(song: Song) {
        enqueueSongs(listOf(song), insertAfterCurrent = true)
    }

    fun playNext(songs: List<Song>) {
        enqueueSongs(songs, insertAfterCurrent = true)
    }

    fun addToQueue(song: Song) {
        enqueueSongs(listOf(song), insertAfterCurrent = false)
    }

    fun addToQueue(songs: List<Song>) {
        enqueueSongs(songs, insertAfterCurrent = false)
    }

    private fun enqueueSongs(songs: List<Song>, insertAfterCurrent: Boolean) {
        if (songs.isEmpty()) return
        dispatchToActivePlayer {
            if (!hasInitializedQueue || playlist.isEmpty()) {
                play(song = songs.first(), queue = songs, forceShuffle = false)
                return@dispatchToActivePlayer
            }

            scope.launch(Dispatchers.IO) {
                // Resolver todas antes de insertarlas retrasaba segundos las listas largas: las demás se
                // resuelven al acercarse su turno, igual que en `replaceUpcomingQueue`.
                val resolvedSongs = songs.mapIndexed { i, song -> if (i < 2) resolveSongIfNeeded(song) else song }
                withContext(activePlayerDispatcher) {
                    val currentIndex = activePlayer.currentMediaItemIndex.takeIf { it >= 0 } ?: (playlist.lastIndex).coerceAtLeast(0)
                    val insertionIndex = if (insertAfterCurrent) {
                        (currentIndex + 1).coerceAtMost(playlist.size)
                    } else {
                        userQueueInsertionEnd(currentIndex)
                    }

                    val updatedQueue = playlist.toMutableList().apply { addAll(insertionIndex, resolvedSongs) }
                    val updatedTiers = tiersSnapshot().apply {
                        addAll(insertionIndex, List(resolvedSongs.size) { QueueTier.USER_QUEUE })
                    }
                    val items = resolvedSongs.map { it.toMediaItem() }

                    setQueue(updatedQueue, updatedTiers)
                    activePlayer.addMediaItems(insertionIndex, items)
                    withShadowPlayer { it.addMediaItems(insertionIndex, items); shadowQueueSyncedVersion = queueContentVersion }

                    val currentId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: resolvedSongs.first().id
                    persistQueueAndState(updatedQueue, currentId, activePlayer.currentPosition.coerceAtLeast(0L), activePlayer.shuffleModeEnabled, activePlayer.repeatMode)
                    pushPlaybackState()
                }
            }
        }
    }

    fun play(song: Song, queue: List<Song>, forceShuffle: Boolean? = null, sourceTitle: String? = null) {
        scope.launch(activePlayerDispatcher) {
            if (!castingActive) ensurePlayerInitialized()
            playJob?.cancel()
            resumeJob?.cancel()
            queuePrefetchJob?.cancel()
            autoplayJob?.cancel()
            clearPendingRestoreState()
            playSessionNonce++
            playJob = scope.launch(activePlayerDispatcher) {
                withCrossmixDirector { it.onItemChanged() }
                stopCrossfade(jumpToFinish = true)
                resetVocalToActive()
                errorRetriedIndices.clear()
                consecutivePlayerErrors = 0
                normalizeRepeatForManualAction()
                if (!isSessionWarm) ensureSessionInternal()
                if (requestAudioFocus()) {
                    val shuffle = forceShuffle ?: activePlayer.shuffleModeEnabled
                    val repeat = activePlayer.repeatMode
                    val index = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)

                    val targetSong = queue.getOrNull(index) ?: song
                    val isLocalDirect = !targetSong.isUnresolvedCloud() &&
                        !targetSong.path.startsWith("http:", ignoreCase = true) &&
                        !targetSong.path.startsWith("https:", ignoreCase = true)

                    val nextArtUri = targetSong.artworkUri ?: targetSong.thumbnailUrl?.let { u -> Uri.parse(u) }
                    val cachedTargetBitmap = artworkCoordinator.cachedBitmapFor(nextArtUri)
                    updateUiState {
                        val keepBitmap = nextArtUri != null && nextArtUri == it.artworkUri
                        it.copy(
                            currentSongId = targetSong.id,
                            title = targetSong.title,
                            artist = targetSong.artist,
                            artworkUri = nextArtUri,
                            artworkBitmap = if (keepBitmap) it.artworkBitmap else cachedTargetBitmap,
                            isLoading = !isLocalDirect
                        )
                    }

                    try {
                        // Camino ultrarrápido local: 0 saltos a Dispatchers.IO y 0 consultas a CloudRepository.
                        var resolvedSong = if (isLocalDirect) {
                            targetSong
                        } else {
                            withContext(Dispatchers.IO) { resolveSongIfNeeded(targetSong) }
                        }

                        // Un fallo de minteo (o una URL que el CDN ya no acepta) no debe abortar en
                        // silencio: se reintenta sin memo ni vetos antes de darla por irrecuperable.
                        if (!isLocalDirect && resolvedSong.isUnresolvedCloud()) {
                            Log.w("PlaybackManager", "Sin stream directo para ${targetSong.title}; reintentando sin memo ni vetos")
                            resolvedSong = withContext(Dispatchers.IO) {
                                resolveSongIfNeeded(targetSong, forceRefresh = true)
                            }
                        }

                        if (resolvedSong.isUnresolvedCloud()) {
                            Log.e("PlaybackManager", "No se puede reproducir la canción online: no se obtuvo un stream directo.")
                            updateMetadata(isTrackTransition = false)
                            return@launch
                        }

                        val resolvedQueue = if (resolvedSong === targetSong) {
                            queue
                        } else {
                            queue.mapIndexed { i, s -> if (i == index) resolvedSong else s }
                        }

                        val casting = isCastingPlayer()
                        val items = if (resolvedQueue.size < 64) {
                            resolvedQueue.map { it.toMediaItem(isCasting = casting) }
                        } else {
                            withContext(Dispatchers.Default) {
                                resolvedQueue.map { it.toMediaItem(isCasting = casting) }
                            }
                        }

                        cloudVideoId(targetSong)?.let { cloudRepository.registerVideoId(it) }
                        cloudRepository.onPlaybackTrackChanged(lastTrackedPositionSec)
                        lastTrackedPositionSec = 0L

                        queueSourceTitle = deriveQueueSourceTitle(resolvedQueue, sourceTitle)
                        queueController.clearUndoSnapshot()
                        setQueue(resolvedQueue); hasInitializedQueue = true
                        activePlayer.setMediaItems(items, index, 0L)
                        activePlayer.shuffleModeEnabled = shuffle
                        activePlayer.repeatMode = repeat
                        shadowPlayer?.let { shadow ->
                            shadow.setMediaItems(items, index, 0L)
                            shadow.shuffleModeEnabled = shuffle
                            shadow.repeatMode = repeat
                            shadowQueueSyncedVersion = queueContentVersion
                        }

                        activePlayer.prepare(); activePlayer.playWhenReady = true
                        syncActiveVocalTrack()
                        // Próximas pistas en el orden real (aleatorio incluido) para
                        // calentar justo las que la mezcla va a necesitar.
                        val upcomingForPrefetch = upcomingQueueIndices(5)
                        ensureServiceRunning()
                        persistQueueAndState(resolvedQueue, resolvedSong.id, 0L, shuffle, repeat)

                        // Cola dinámica: si se tocó un ítem SIN contexto de playlist y Autoplay está activo,
                        // se encadenan similares (radio) en segundo plano sin retrasar la primera nota.
                        if (autoplayEnabled && queue.size == 1 && !isLocalDirect) {
                            val radioSeed = resolvedSong
                            autoplayJob?.cancel()
                            autoplayJob = scope.launch(Dispatchers.IO) { expandQueueWithAutoplay(radioSeed) }
                        }

                        // Precarga acotada de próximas pistas SOLO si existen pistas online pendientes de resolver.
                        val unresolvedUpcoming = upcomingForPrefetch
                            .filter { it in resolvedQueue.indices && it != index && resolvedQueue[it].needsCloudResolution() }
                        if (unresolvedUpcoming.isNotEmpty()) {
                            queuePrefetchJob = scope.launch(Dispatchers.IO) {
                                // Esperar a que la pista actual comience a sonar para no competir por
                                // red/CPU/BotGuard con el arranque del decodificador y primer búfer.
                                kotlinx.coroutines.delay(900)

                                val nextTargets = unresolvedUpcoming.take(3)
                                val bufferedTargets = unresolvedUpcoming.drop(3).take(2)

                                coroutineScope {
                                    nextTargets.forEach { i ->
                                        launch(Dispatchers.IO) {
                                            val songToResolve = resolvedQueue.getOrNull(i) ?: return@launch
                                            val resolved = resolveSongIfNeeded(songToResolve)
                                            if (!resolved.isUnresolvedCloud() && resolved.path != songToResolve.path) {
                                                withContext(activePlayerDispatcher) {
                                                    if (i in playlist.indices && playlist[i].id == songToResolve.id) {
                                                        queueController.replaceAt(i, resolved)
                                                        val mediaItem = resolved.toMediaItem(isCasting = isCastingPlayer())
                                                        replaceMediaItemOnActivePlayer(i, mediaItem)
                                                        withShadowPlayer { it.replaceMediaItem(i, mediaItem) }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                bufferedTargets.forEach { i ->
                                    val songToResolve = resolvedQueue.getOrNull(i) ?: return@forEach
                                    val resolved = resolveSongIfNeeded(songToResolve)
                                    if (!resolved.isUnresolvedCloud() && resolved.path != songToResolve.path) {
                                        withContext(activePlayerDispatcher) {
                                            if (i in playlist.indices && playlist[i].id == songToResolve.id) {
                                                queueController.replaceAt(i, resolved)
                                                val mediaItem = resolved.toMediaItem(isCasting = isCastingPlayer())
                                                replaceMediaItemOnActivePlayer(i, mediaItem)
                                                withShadowPlayer { it.replaceMediaItem(i, mediaItem) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } catch (c: CancellationException) {
                        throw c
                    } finally {
                        updateUiState { it.copy(isLoading = false) }
                    }
                }
            }
        }
    }

    /**
     * Añade similares a la cola cuando se tocó una canción sin contexto de playlist (radio),
     * replicando lo que hace YouTube Music. Se ejecuta DESPUÉS de que el tema tocado ya está
     * sonando: la búsqueda no retrasa la primera nota, la cola simplemente "crece".
     * Con pistas locales o si la canción no tiene videoId no hace nada.
     */
    private suspend fun expandQueueWithAutoplay(seed: Song) {
        val videoId = cloudVideoId(seed) ?: return
        val similars = runCatching {
            cloudRepository.getAutoplayQueue(videoId, seed.title, seed.artist)
        }.getOrNull().orEmpty()
        if (similars.isEmpty()) return

        withContext(activePlayerDispatcher) {
            if (!autoplayEnabled) return@withContext
            val existingIds = playlist.map { it.id }.toHashSet()
            val additions = similars.map { it.toLocalSong() }.filter { it.id !in existingIds }
            if (additions.isEmpty()) return@withContext

            val updatedTiers = tiersSnapshot().apply {
                addAll(List(additions.size) { QueueTier.AUTOPLAY })
            }
            setQueue(playlist + additions, updatedTiers)
            val items = additions.map { it.toMediaItem(isCasting = isCastingPlayer()) }
            activePlayer.addMediaItems(items)
            withShadowPlayer { it.addMediaItems(items); shadowQueueSyncedVersion = queueContentVersion }
            Log.d("PlaybackManager", "Cola dinámica: ${additions.size} similares añadidos tras \"${seed.title}\"")
            persistCurrentQueueAndState()
            pushPlaybackState()
            // La cola ya tiene siguientes: se habilitan los controles de salto sin esperar a que
            // llegue la siguiente transición de pista.
            updateUiState {
                it.copy(
                    canSkipNext = activePlayer.hasNextMediaItem(),
                    canSkipPrevious = activePlayer.hasPreviousMediaItem()
                )
            }
        }
    }

    /** videoId de YouTube si la pista viene del catálogo online; null si es una pista local. */
    private fun cloudVideoId(song: Song): String? = queueController.cloudVideoId(song)

    /** ¿Sigue pendiente de resolver (no tiene URL directa reproducible)? */
    private fun Song.isUnresolvedCloud(): Boolean = queueController.isUnresolvedCloud(this)

    private fun Song.staleCloudAudioId(): String? = queueController.staleCloudAudioId(this)

    private fun Song.needsCloudResolution(): Boolean = queueController.needsCloudResolution(this)

    /** Convierte una pista del catálogo online al modelo local de reproducción. */
    private fun com.soundly.cloud.Song.toLocalSong(): Song = queueController.toLocalSong(this)

    private suspend fun resolveSongIfNeeded(song: Song, forceRefresh: Boolean = false): Song =
        queueController.resolveSongIfNeeded(song, forceRefresh)

    fun next() {
        dispatchToActivePlayer {
            resumeJob?.cancel()
            clearPendingRestoreState()
            cancelStylePreviewInternal()
            val outgoing = activeTrackedSong ?: currentSong()
            val pos = activePlayer.currentPosition
            val dur = activePlayer.duration
            if (outgoing != null && dur > 30_000L && pos in 0L until (dur / 4L) && pos < 20_000L) {
                scope.launch(Dispatchers.IO) { repository.recordTasteSignal(outgoing.id, outgoing.artist, "SKIP_EARLY", -1.0f) }
            } else if (outgoing != null && dur > 0L && pos >= (dur * 0.65f).toLong()) {
                scope.launch(Dispatchers.IO) { repository.recordTasteSignal(outgoing.id, outgoing.artist, "COMPLETE", 1.5f) }
            }
            if (crossmixDirector.isTransitioning) {
                withCrossmixDirector { it.onItemChanged() }
                stopCrossfade(jumpToFinish = true)
                if (activePlayer.hasNextMediaItem()) {
                    val nextIdx = activePlayer.nextMediaItemIndex
                    val nextIsUnresolved = playlist.getOrNull(nextIdx)?.needsCloudResolution() == true
                    activePlayer.seekToNextMediaItem()
                    if (!nextIsUnresolved && activePlayer.playbackState == Player.STATE_IDLE) {
                        activePlayer.prepare()
                    }
                    activePlayer.playWhenReady = true
                    if (!nextIsUnresolved) activePlayer.play()
                }
                return@dispatchToActivePlayer
            }
            if (currentAudioSettings.blendSkips && !isCrossfading && activePlayer is ExoPlayer && activePlayer.hasNextMediaItem() && activePlayer.isPlaying) {
                withCrossmixDirector { it.onItemChanged() }
                val fadeMs = if (currentAudioSettings.transportFadeEnabled) {
                    (currentAudioSettings.transportFadeSeconds * 1_000f).toLong().coerceIn(500L, 4_000L)
                } else {
                    2_400L
                }
                val effect = if (currentAudioSettings.transportFadeEnabled && currentAudioSettings.transportEffect != TransportEffect.OFF) {
                    currentAudioSettings.transportEffect
                } else {
                    null
                }
                startTransition(
                    fadeMs = fadeMs,
                    startAtMs = activePlayer.currentPosition,
                    pairKey = null,
                    transportEffect = effect,
                    isSkipBlend = true
                )
                return@dispatchToActivePlayer
            }
            withCrossmixDirector { it.onItemChanged() }
            stopCrossfade(jumpToFinish = true)
            resetVocalToActive()
            if (activePlayer.hasNextMediaItem()) {
                val nextIdx = activePlayer.nextMediaItemIndex
                val nextIsUnresolved = playlist.getOrNull(nextIdx)?.needsCloudResolution() == true
                activePlayer.seekToNextMediaItem()
                if (!nextIsUnresolved && activePlayer.playbackState == Player.STATE_IDLE) {
                    activePlayer.prepare()
                }
                activePlayer.playWhenReady = true
                if (!nextIsUnresolved) activePlayer.play()
            }
        }
    }

    fun previous() {
        dispatchToActivePlayer {
            resumeJob?.cancel()
            clearPendingRestoreState()
            cancelStylePreviewInternal()
            val canBlendPrev = currentAudioSettings.blendSkips &&
                !isCrossfading &&
                !crossmixDirector.isTransitioning &&
                activePlayer is ExoPlayer &&
                activePlayer.hasPreviousMediaItem() &&
                activePlayer.isPlaying &&
                activePlayer.currentPosition <= 3_500L
            if (canBlendPrev) {
                withCrossmixDirector { it.onItemChanged() }
                val fadeMs = if (currentAudioSettings.transportFadeEnabled) {
                    (currentAudioSettings.transportFadeSeconds * 1_000f).toLong().coerceIn(500L, 4_000L)
                } else {
                    2_200L
                }
                val effect = if (currentAudioSettings.transportFadeEnabled && currentAudioSettings.transportEffect != TransportEffect.OFF) {
                    currentAudioSettings.transportEffect
                } else {
                    null
                }
                startTransition(
                    fadeMs = fadeMs,
                    startAtMs = activePlayer.currentPosition,
                    pairKey = null,
                    transportEffect = effect,
                    isSkipBlend = true,
                    targetIndexOverride = activePlayer.previousMediaItemIndex,
                )
                return@dispatchToActivePlayer
            }
            withCrossmixDirector { it.onItemChanged() }
            stopCrossfade(jumpToFinish = true)
            resetVocalToActive()
            val targetIdx = if (activePlayer.hasPreviousMediaItem()) {
                activePlayer.previousMediaItemIndex
            } else {
                activePlayer.currentMediaItemIndex
            }
            val wasIdle = activePlayer.playbackState == Player.STATE_IDLE
            val targetIsUnresolved = playlist.getOrNull(targetIdx)?.needsCloudResolution() == true
            if (activePlayer.hasPreviousMediaItem()) activePlayer.seekToPreviousMediaItem() else activePlayer.seekTo(0)
            if (!targetIsUnresolved && wasIdle) {
                activePlayer.prepare()
                activePlayer.playWhenReady = true
                activePlayer.play()
            }
        }
    }

    fun testAutoMix() {
        dispatchToActivePlayer {
            cancelStylePreviewInternal()
            val player = activePlayer as? ExoPlayer ?: return@dispatchToActivePlayer
            val duration = player.duration
            if (currentAudioSettings.crossmixMode == CrossmixMode.OFF || isCrossfading || crossmixDirector.isTransitioning ||
                duration == C.TIME_UNSET || duration <= 1_000L || !player.hasNextMediaItem() ||
                player.repeatMode == Player.REPEAT_MODE_ONE
            ) return@dispatchToActivePlayer
            stopCrossfade(jumpToFinish = true)
            if (currentAudioSettings.crossmixMode == CrossmixMode.MANUAL) {
                val fadeMs = currentAudioSettings.crossfadeDuration * 1000L
                val target = (duration - fadeMs - 3_500L).coerceAtLeast(0L)
                player.seekTo(target)
                player.playWhenReady = true
                player.play()
                return@dispatchToActivePlayer
            }
            withCrossmixDirector { it.testMix() }
        }
    }

    fun mixNow() {
        dispatchToActivePlayer {
            cancelStylePreviewInternal()
            val player = activePlayer as? ExoPlayer ?: return@dispatchToActivePlayer
            if (currentAudioSettings.crossmixMode == CrossmixMode.OFF || isCrossfading || crossmixDirector.isTransitioning ||
                !player.hasNextMediaItem() || player.repeatMode == Player.REPEAT_MODE_ONE
            ) return@dispatchToActivePlayer
            stopCrossfade(jumpToFinish = true)
            if (!player.playWhenReady) {
                player.playWhenReady = true
                player.play()
            }
            if (currentAudioSettings.crossmixMode == CrossmixMode.MANUAL) {
                val fadeMs = (currentAudioSettings.crossfadeDuration * 1_000L).coerceIn(1_000L, 12_000L)
                startTransition(
                    fadeMs = fadeMs,
                    startAtMs = player.currentPosition,
                    isSkipBlend = true,
                )
                return@dispatchToActivePlayer
            }
            withCrossmixDirector { it.mixNow() }
        }
    }

    fun overrideNextCrossmixStyle(style: CrossmixStyle?) {
        dispatchToActivePlayer {
            withCrossmixDirector { it.overrideNextStyle(style) }
        }
    }

    fun nudgeNextCrossmixBars(deltaBars: Int) {
        dispatchToActivePlayer {
            withCrossmixDirector { it.nudgeNextMixBars(deltaBars) }
        }
    }

    /**
     * Non-destructive live DSP audition of any Crossmix style on the currently playing track (~3.6s),
     * smoothly gliding back to dry audio without interrupting or skipping the song.
     */
    fun previewCrossmixStyle(style: CrossmixStyle) {
        dispatchToActivePlayer {
            if (isCrossfading || crossmixDirector.isTransitioning) return@dispatchToActivePlayer
            if (_uiState.value.auditioningStyle == style) {
                cancelStylePreviewInternal()
                return@dispatchToActivePlayer
            }
            cancelStylePreviewInternal()
            val player = activePlayer as? ExoPlayer ?: return@dispatchToActivePlayer
            if (!player.isPlaying) return@dispatchToActivePlayer
            val proc = processorFor(player) ?: return@dispatchToActivePlayer
            if (!proc.canRender) return@dispatchToActivePlayer

            val bpm = player.currentMediaItem?.mediaId
                ?.let { crossmixAnalyses.cached(it)?.effectiveOutBpm }
                ?.coerceIn(72f, 175f) ?: 120f
            val musicalBeatMs = 60_000.0 / bpm
            val lengthBeats = 8f
            val auditionMs = (lengthBeats * musicalBeatMs).toLong().coerceIn(2_800L, 4_500L)
            val effectiveBeatMs = auditionMs.toDouble() / lengthBeats
            val nowPos = player.currentPosition.toDouble()

            proc.arm(
                CrossmixTransitionAudioProcessor.Script(
                    role = CrossmixRole.Outgoing,
                    style = style,
                    variation = 0,
                    lengthBeats = lengthBeats,
                    anchorMs = nowPos,
                    mediaPerBeatMs = effectiveBeatMs,
                    musicalBeatMs = musicalBeatMs,
                    endBeat = lengthBeats + 1f,
                    calibrationMs = nowPos,
                    calibrationNanos = System.nanoTime(),
                    swapBeat = style.swapAt(lengthBeats.toInt()).toFloat(),
                    auditionMode = true,
                )
            )
            updateUiState { it.copy(auditioningStyle = style) }
            stylePreviewJob = scope.launch(activePlayerDispatcher) {
                try {
                    delay(auditionMs)
                    proc.finish()
                    delay(180)
                    proc.clear()
                } catch (c: CancellationException) {
                    proc.clear()
                    throw c
                } finally {
                    if (_uiState.value.auditioningStyle == style) {
                        updateUiState { it.copy(auditioningStyle = null) }
                    }
                }
            }
        }
    }

    fun cancelStylePreview() {
        dispatchToActivePlayer { cancelStylePreviewInternal() }
    }

    private fun cancelStylePreviewInternal() {
        val job = stylePreviewJob
        stylePreviewJob = null
        job?.cancel()
        if (!crossmixDirector.isTransitioning && !isCrossfading) {
            processorFor(activePlayer)?.clear()
        }
        if (_uiState.value.auditioningStyle != null) {
            updateUiState { it.copy(auditioningStyle = null) }
        }
    }

    private fun stopCrossfade(jumpToFinish: Boolean) {
        transportFadeJob?.cancel()
        cancelStylePreviewInternal()
        crossfadeJob?.cancel()
        if (!crossmixDirector.isTransitioning) {
            crossmixProcessor1.clear()
            crossmixProcessor2.clear()
        }
        if (isCrossfading) {
            runCatching {
                player1.playbackParameters = PlaybackParameters.DEFAULT
                player2?.playbackParameters = PlaybackParameters.DEFAULT
            }
            withShadowPlayer { it.stop() }
            isCrossfading = false
        }
        clearPreload()
        if (jumpToFinish) activePlayer.volume = 1f
        if (!crossmixDirector.isTransitioning && _uiState.value.isMixing) {
            updateUiState { it.copy(isMixing = false, activeMixStyle = null, crossmixProgress = 0f) }
        }
    }

    fun seekTo(pos: Long) {
        dispatchToActivePlayer {
            stopCrossfade(jumpToFinish = true)
            withCrossmixDirector { it.onUserSeek() }
            vocalProcessorFor(activePlayer)?.reset()
            val clampedPos = pos.coerceAtLeast(0L)
            val currentId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: currentSong()?.id
            val rawDur = if (activePlayer.duration != C.TIME_UNSET) activePlayer.duration else _progressState.value.durationMs
            val dur = resolveEffectiveDurationMs(currentId, rawDur)
            if (currentId != null && currentId == pendingRestoreSongId) {
                pendingRestorePositionMs = clampedPos
            }
            if (!pendingCloudResolutionOnPlay) {
                if (currentAudioSettings.transportFadeEnabled && activePlayer.isPlaying) {
                    val target = activePlayer
                    target.volume = 0.08f
                    target.seekTo(clampedPos)
                    transportFadeJob?.cancel()
                    transportFadeJob = scope.launch(activePlayerDispatcher) {
                        for (step in 1..4) {
                            if (!target.playWhenReady) break
                            val t = step / 4f
                            target.volume = 0.08f + 0.92f * (t * t * (3f - 2f * t))
                            delay(10L)
                        }
                        target.volume = 1f
                    }
                } else {
                    activePlayer.seekTo(clampedPos)
                }
            }
            updatePositionAnchor(
                posMs = clampedPos,
                isPlaying = activePlayer.isPlaying,
                speed = activePlayer.playbackParameters.speed,
            )
            _progressState.value = PlaybackProgressState(positionMs = clampedPos, durationMs = dur)
            updateUiState { it.copy(positionMs = clampedPos, durationMs = dur) }
            persistCurrentPosition()
        }
    }

    fun setVocalLevel(level: Float) {
        dispatchToActivePlayer {
            if (!isVocalControlAvailable() || !level.isFinite()) return@dispatchToActivePlayer
            currentVocalLevel = level.coerceIn(0f, 1f).let { if (it >= SingVocalMixer.BYPASS) 1f else it }
            vocalProcessorFor(activePlayer)?.setLevel(currentVocalLevel)
            publishVocalState()
        }
    }

    private fun isVocalControlAvailable(): Boolean {
        if (currentAudioSettings.pureDirectEnabled ||
            !currentAudioSettings.vocalRemovalEnabled || !vocalModelAvailableCached ||
            activePlayer.currentMediaItem == null) return false
        val mixer = vocalProcessorFor(activePlayer) ?: return false
        return mixer.supported && !mixer.failed
    }

    private fun publishVocalState() {
        val available = isVocalControlAvailable()
        val processing = available && activePlayer.isPlaying && vocalProcessorFor(activePlayer)?.processing == true
        updateUiState { state ->
            if (state.vocalModelAvailable == available && state.isVocalProcessing == processing &&
                state.vocalLevel == currentVocalLevel) state
            else state.copy(vocalModelAvailable = available, isVocalProcessing = processing, vocalLevel = currentVocalLevel)
        }
    }

    private fun resetVocalToActive() {
        currentVocalLevel = 1f
        vocalProcessor1.setLevel(1f)
        if (player2 != null) vocalProcessor2.setLevel(1f)
        publishVocalState()
    }

    private fun syncActiveVocalTrack() {
        if (!currentAudioSettings.vocalRemovalEnabled || !vocalModelAvailableCached) return
        val item = activePlayer.currentMediaItem
        val uri = item?.localConfiguration?.uri
        val mediaId = item?.mediaId?.ifBlank { uri?.toString() }
        val cacheKey = item?.localConfiguration?.customCacheKey
        if (mediaId != lastSyncedVocalMediaId) {
            lastSyncedVocalMediaId = mediaId
            resetVocalToActive()
        }
        val mixer = vocalProcessorFor(activePlayer)
        if (mixer !== activeVocalMixer) {
            activeVocalMixer?.setLevel(1f)
            activeVocalMixer?.setPrewarmEnabled(false)
            activeVocalMixer?.setPlaybackActive(false)
            activeVocalMixer = mixer
            if (mixer == null) currentVocalLevel = 1f else mixer.setLevel(currentVocalLevel)
        }
        mixer?.setPrewarmEnabled(true)
        mixer?.setTrackSource(mediaId, uri, cacheKey, analysisDataSourceFactory)
        mixer?.setPlaybackActive(activePlayer.isPlaying)
        publishVocalState()
    }

    fun toggleShuffle() {
        dispatchToActivePlayer {
            activePlayer.shuffleModeEnabled = !activePlayer.shuffleModeEnabled
            // El clon recibe el mismo orden aleatorio que el activo (no uno propio):
            // si no, tras una mezcla la reproducción seguiría otra secuencia.
            syncShadowToActive()
            persistCurrentPosition()
            updateCustomLayout()
            pushPlaybackState()
        }
    }

    fun toggleCurrentSongFavorite() {
        dispatchToActivePlayer {
            val songId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: return@dispatchToActivePlayer
            scope.launch(Dispatchers.IO) {
                repository.toggleSongFavorite(songId)
            }
        }
    }

    fun cycleRepeatMode() {
        dispatchToActivePlayer {
            applyRepeatMode(
                when (activePlayer.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                },
            )
        }
    }

    fun setRepeatMode(mode: Int) {
        dispatchToActivePlayer { if (activePlayer.repeatMode != mode) applyRepeatMode(mode) }
    }

    private fun applyRepeatMode(mode: Int) {
        activePlayer.repeatMode = mode
        withShadowPlayer { it.repeatMode = mode }
        // Mantener el orden aleatorio sincronizado al cambiar de modo de repetición
        syncShadowToActive()
        persistCurrentPosition()
        updateCustomLayout()
        pushPlaybackState()
    }

    fun moveQueueItem(from: Int, to: Int) {
        dispatchToActivePlayer {
            if (from == to || from !in playlist.indices || to !in playlist.indices) return@dispatchToActivePlayer
            val updatedQueue = playlist.toMutableList().apply {
                val item = removeAt(from)
                add(to, item)
            }
            val updatedTiers = tiersSnapshot().apply { add(to, removeAt(from)) }
            setQueue(updatedQueue, updatedTiers)
            activePlayer.moveMediaItem(from, to)
            withShadowPlayer { it.moveMediaItem(from, to); shadowQueueSyncedVersion = queueContentVersion }
            persistCurrentQueueAndState()
            pushPlaybackState()
        }
    }

    private fun recordQueueUndo() {
        queueController.recordUndo(activePlayer.currentMediaItemIndex) {
            dispatchToActivePlayer {
                if (queueController.clearUndoSnapshot()) {
                    pushPlaybackState()
                }
            }
        }
    }

    fun dismissQueueUndo() {
        dispatchToActivePlayer {
            if (queueController.clearUndoSnapshot()) {
                pushPlaybackState()
            }
        }
    }

    /**
     * Salta directamente a un índice existente de la línea de tiempo conservando
     * todos los niveles (`USER_QUEUE`, `CONTEXT`, `AUTOPLAY`) e historial sin
     * reconstruir la cola. Resuelve el stream cloud bajo demanda si falta.
     */
    fun jumpToQueueIndex(index: Int) {
        dispatchToActivePlayer {
            if (index !in playlist.indices) return@dispatchToActivePlayer
            val targetSong = playlist[index]
            val current = activePlayer.currentMediaItemIndex
            if (index == current) {
                activePlayer.seekTo(0L)
                if (!activePlayer.isPlaying) activePlayer.play()
                pushPlaybackState()
                return@dispatchToActivePlayer
            }

            val needsCloud = targetSong.needsCloudResolution()
            if (!needsCloud) {
                withCrossmixDirector { it.onItemChanged() }
                stopCrossfade(jumpToFinish = true)
                resetVocalToActive()
                activePlayer.seekTo(index, 0L)
                activePlayer.playWhenReady = true
                if (activePlayer.playbackState == Player.STATE_IDLE) activePlayer.prepare()
                pushPlaybackState()
                return@dispatchToActivePlayer
            }

            val nextArtUri = targetSong.artworkUri ?: targetSong.thumbnailUrl?.let(Uri::parse)
            val cachedTargetBitmap = artworkCoordinator.cachedBitmapFor(nextArtUri)
            updateUiState {
                val keepBitmap = nextArtUri != null && nextArtUri == it.artworkUri
                it.copy(
                    currentSongId = targetSong.id,
                    currentSongIndex = index,
                    title = targetSong.title,
                    artist = targetSong.artist,
                    artworkUri = nextArtUri,
                    artworkBitmap = if (keepBitmap) it.artworkBitmap else cachedTargetBitmap,
                    isLoading = true,
                )
            }
            scope.launch(Dispatchers.IO) {
                var resolved = resolveSongIfNeeded(targetSong)
                if (resolved.isUnresolvedCloud()) {
                    resolved = resolveSongIfNeeded(targetSong, forceRefresh = true)
                }
                withContext(activePlayerDispatcher) {
                    try {
                        if (resolved.isUnresolvedCloud()) {
                            updateMetadata(isTrackTransition = false)
                            return@withContext
                        }
                        val liveIdx = if (index in playlist.indices && playlist[index].id == targetSong.id) {
                            index
                        } else {
                            playlist.indexOfFirst { it.id == targetSong.id }
                        }
                        if (liveIdx !in playlist.indices) return@withContext
                        if (resolved.path != playlist[liveIdx].path) {
                            queueController.replaceAt(liveIdx, resolved)
                            val mediaItem = resolved.toMediaItem(isCasting = isCastingPlayer())
                            replaceMediaItemOnActivePlayer(liveIdx, mediaItem)
                            withShadowPlayer { it.replaceMediaItem(liveIdx, mediaItem); shadowQueueSyncedVersion = queueContentVersion }
                        }
                        withCrossmixDirector { it.onItemChanged() }
                        stopCrossfade(jumpToFinish = true)
                        resetVocalToActive()
                        activePlayer.seekTo(liveIdx, 0L)
                        activePlayer.playWhenReady = true
                        if (activePlayer.playbackState == Player.STATE_IDLE) activePlayer.prepare()
                        persistCurrentQueueAndState()
                        pushPlaybackState()
                    } finally {
                        updateUiState { it.copy(isLoading = false) }
                    }
                }
            }
        }
    }

    /** Quitar un elemento de la cola por su índice (idéntico en playlist, activePlayer y shadowPlayer). */
    fun removeQueueItem(index: Int) {
        dispatchToActivePlayer {
            if (index !in playlist.indices) return@dispatchToActivePlayer
            val current = activePlayer.currentMediaItemIndex
            if (index == current) return@dispatchToActivePlayer
            recordQueueUndo()
            val updatedQueue = playlist.toMutableList().apply { removeAt(index) }
            setQueue(updatedQueue, tiersSnapshot().apply { removeAt(index) })
            activePlayer.removeMediaItem(index)
            withShadowPlayer { it.removeMediaItem(index); shadowQueueSyncedVersion = queueContentVersion }
            persistCurrentQueueAndState()
            pushPlaybackState()
        }
    }

    /** Quita varios índices de la cola en una sola operación reversible con Deshacer. */
    fun removeQueueItems(indices: Collection<Int>) {
        if (indices.isEmpty()) return
        dispatchToActivePlayer {
            val current = activePlayer.currentMediaItemIndex
            val valid = indices
                .asSequence()
                .filter { it in playlist.indices && it != current }
                .distinct()
                .sortedDescending()
                .toList()
            if (valid.isEmpty()) return@dispatchToActivePlayer
            recordQueueUndo()
            val updatedQueue = playlist.toMutableList()
            val updatedTiers = tiersSnapshot()
            for (i in valid) {
                updatedQueue.removeAt(i)
                updatedTiers.removeAt(i)
                activePlayer.removeMediaItem(i)
                withShadowPlayer { it.removeMediaItem(i) }
            }
            setQueue(updatedQueue, updatedTiers)
            withShadowPlayer { shadowQueueSyncedVersion = queueContentVersion }
            persistCurrentQueueAndState()
            pushPlaybackState()
        }
    }

    /** Vaciar todo lo que va después de la canción actual. */
    fun clearQueue() {
        dispatchToActivePlayer {
            val current = activePlayer.currentMediaItemIndex.coerceAtLeast(0)
            if (playlist.size <= current + 1) return@dispatchToActivePlayer
            recordQueueUndo()
            val updatedQueue = playlist.take(current + 1)
            val updatedTiers = tiersSnapshot().take(current + 1)
            for (i in (playlist.size - 1) downTo current + 1) {
                activePlayer.removeMediaItem(i)
                withShadowPlayer { it.removeMediaItem(i) }
            }
            setQueue(updatedQueue, updatedTiers)
            withShadowPlayer { shadowQueueSyncedVersion = queueContentVersion }
            persistCurrentQueueAndState()
            pushPlaybackState()
        }
    }

    /**
     * Reemplaza únicamente las pistas futuras de la cola (después de la canción actual) sin
     * interrumpir la reproducción en curso y dejando un punto reversible con Deshacer.
     *
     * Con [keepUserQueue] se respeta lo que se puso a mano en la cola: sigue sonando antes que lo nuevo.
     */
    fun replaceUpcomingQueue(newUpcoming: List<Song>, sourceTitle: String? = null, keepUserQueue: Boolean = false) {
        if (newUpcoming.isEmpty()) return
        dispatchToActivePlayer {
            if (!hasInitializedQueue || playlist.isEmpty()) {
                playCollection(newUpcoming, startShuffled = false, sourceTitle = sourceTitle)
                return@dispatchToActivePlayer
            }
            val currentAtCall = activePlayer.currentMediaItemIndex.coerceIn(0, playlist.lastIndex)
            val currentSongId = playlist.getOrNull(currentAtCall)?.id
            val filteredInput = newUpcoming.filter { it.id != currentSongId }
            if (filteredInput.isEmpty()) return@dispatchToActivePlayer

            scope.launch(Dispatchers.IO) {
                // Pre-resolver las 2 primeras pistas próximas para arranque y Crossmix inmediatos.
                val prepared = filteredInput.mapIndexed { idx, song ->
                    if (idx < 2) resolveSongIfNeeded(song) else song
                }
                withContext(activePlayerDispatcher) {
                    if (playlist.isEmpty()) return@withContext
                    val current = activePlayer.currentMediaItemIndex.coerceIn(0, playlist.lastIndex)
                    // Quien dirige cambia la cola por su cuenta: ofrecer deshacerlo sería un aviso cada pocos minutos.
                    if (!keepUserQueue) recordQueueUndo()

                    val tiers = tiersSnapshot()
                    val kept = playlist.indices.filter { it <= current || (keepUserQueue && tiers[it] == QueueTier.USER_QUEUE) }
                    for (i in (playlist.size - 1) downTo current + 1) {
                        if (keepUserQueue && tiers[i] == QueueTier.USER_QUEUE) continue
                        activePlayer.removeMediaItem(i)
                        withShadowPlayer { it.removeMediaItem(i) }
                    }

                    val updatedQueue = kept.map { playlist[it] } + prepared
                    val updatedTiers = kept.map { tiers[it] } + List(prepared.size) { QueueTier.CONTEXT }
                    if (!sourceTitle.isNullOrBlank()) {
                        queueSourceTitle = sourceTitle
                    }
                    val casting = isCastingPlayer()
                    val items = prepared.map { it.toMediaItem(isCasting = casting) }
                    setQueue(updatedQueue, updatedTiers)
                    activePlayer.addMediaItems(kept.size, items)
                    withShadowPlayer {
                        it.addMediaItems(kept.size, items)
                        shadowQueueSyncedVersion = queueContentVersion
                    }
                    if (isCrossmixActive()) {
                        withCrossmixDirector { it.schedule() }
                    }
                    persistCurrentQueueAndState()
                    pushPlaybackState()
                }
            }
        }
    }

    /**
     * Suma [songs] al final de lo que está sonando, solo si la cola sigue siendo la de [sourceTitle]:
     * mientras se buscaban pudo ponerse otra música.
     */
    fun extendQueue(songs: List<Song>, sourceTitle: String) {
        if (songs.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val prepared = listOf(resolveSongIfNeeded(songs.first())) + songs.drop(1)
            withContext(activePlayerDispatcher) {
                if (playlist.isEmpty() || queueSourceTitle != sourceTitle) return@withContext
                val pending = playlist.drop(activePlayer.currentMediaItemIndex.coerceAtLeast(0)).mapTo(HashSet()) { it.id }
                val additions = prepared.filter { it.id !in pending }
                if (additions.isEmpty()) return@withContext
                val casting = isCastingPlayer()
                val items = additions.map { it.toMediaItem(isCasting = casting) }
                setQueue(playlist + additions, tiersSnapshot() + List(additions.size) { QueueTier.CONTEXT })
                activePlayer.addMediaItems(items)
                withShadowPlayer {
                    it.addMediaItems(items)
                    shadowQueueSyncedVersion = queueContentVersion
                }
                if (isCrossmixActive()) withCrossmixDirector { it.schedule() }
                persistCurrentQueueAndState()
                pushPlaybackState()
                updateUiState { it.copy(canSkipNext = activePlayer.hasNextMediaItem()) }
            }
        }
    }

    /** Quita de lo que viene las canciones de [songIds] sin tocar lo que se puso a mano; con [thenSkip] pasa a la siguiente. */
    fun dropUpcoming(songIds: Set<Long>, thenSkip: Boolean) {
        dispatchToActivePlayer {
            val current = activePlayer.currentMediaItemIndex
            val tiers = tiersSnapshot()
            val dropped = playlist.indices.filter { it > current && playlist[it].id in songIds && tiers[it] != QueueTier.USER_QUEUE }
            if (dropped.isNotEmpty()) {
                for (i in dropped.asReversed()) {
                    activePlayer.removeMediaItem(i)
                    withShadowPlayer { it.removeMediaItem(i) }
                }
                val gone = dropped.toSet()
                setQueue(playlist.filterIndexed { i, _ -> i !in gone }, tiers.filterIndexed { i, _ -> i !in gone })
                withShadowPlayer { shadowQueueSyncedVersion = queueContentVersion }
                persistCurrentQueueAndState()
                pushPlaybackState()
            }
            if (thenSkip && activePlayer.hasNextMediaItem()) next()
        }
    }

    private var duckJob: Job? = null

    /** Lleva la música poco a poco a [level] mientras alguien habla por encima; con 1 vuelve a su sitio. */
    fun duckTo(level: Float) {
        duckJob?.cancel()
        duckJob = scope.launch(activePlayerDispatcher) {
            // Una mezcla en curso ya mueve los volúmenes y los deja en 1 al terminar.
            while (isCrossfading) delay(100)
            val from = activePlayer.volume
            for (step in 1..DUCK_STEPS) {
                activePlayer.volume = from + (level - from) * step / DUCK_STEPS
                delay(DUCK_STEP_MS)
            }
        }
    }

    /** Atenúa temporalmente el volumen mientras el usuario dicta una petición por voz a Elise. */
    fun setVoicePromptDucking(ducked: Boolean) {
        dispatchToActivePlayer {
            val target = if (ducked) 0.18f else 1.0f
            activePlayer.volume = target
            withShadowPlayer { it.volume = target }
        }
    }

    /**
     * Vacía únicamente la sección manual ("Siguiente en la cola"), dejando intactos
     * el contexto y Autoplay — igual que BitChord.
     */
    fun clearUserQueue() {
        dispatchToActivePlayer {
            val current = activePlayer.currentMediaItemIndex.coerceAtLeast(0)
            val tiers = tiersSnapshot()
            val toRemove = ((current + 1) until playlist.size)
                .filter { tiers.getOrNull(it) == QueueTier.USER_QUEUE }
            if (toRemove.isEmpty()) return@dispatchToActivePlayer
            recordQueueUndo()
            val updatedQueue = playlist.toMutableList()
            val updatedTiers = tiers.toMutableList()
            for (i in toRemove.asReversed()) {
                updatedQueue.removeAt(i)
                updatedTiers.removeAt(i)
                activePlayer.removeMediaItem(i)
                withShadowPlayer { it.removeMediaItem(i) }
            }
            setQueue(updatedQueue, updatedTiers)
            withShadowPlayer { shadowQueueSyncedVersion = queueContentVersion }
            persistCurrentQueueAndState()
            pushPlaybackState()
        }
    }

    /**
     * Promueve o copia una pista de la línea de tiempo a la cola manual
     * (`USER_QUEUE`), al principio si [playNext] o al final del bloque manual.
     */
    fun queueTrackFromTimeline(index: Int, playNext: Boolean) {
        queueTracksFromTimeline(listOf(index), playNext)
    }

    /**
     * Promueve o copia varias pistas seleccionadas a la cola manual (`USER_QUEUE`)
     * en una sola operación atómica (sin corrimiento de índices) y reversible con Deshacer.
     */
    fun queueTracksFromTimeline(indices: Collection<Int>, playNext: Boolean) {
        if (indices.isEmpty()) return
        dispatchToActivePlayer {
            val current = activePlayer.currentMediaItemIndex.coerceAtLeast(0)
            val orderedValid = indices
                .asSequence()
                .filter { it in playlist.indices && it != current }
                .distinct()
                .toList()
            if (orderedValid.isEmpty()) return@dispatchToActivePlayer

            recordQueueUndo()
            val selectedSongs = orderedValid.map { playlist[it] }
            val upcomingToRemove = orderedValid
                .filter { it > current }
                .sortedDescending()

            val updatedQueue = playlist.toMutableList()
            val updatedTiers = tiersSnapshot()
            for (idx in upcomingToRemove) {
                updatedQueue.removeAt(idx)
                updatedTiers.removeAt(idx)
                activePlayer.removeMediaItem(idx)
                withShadowPlayer { it.removeMediaItem(idx) }
            }

            val insertAt = if (playNext) {
                (current + 1).coerceAtMost(updatedQueue.size)
            } else {
                var end = (current + 1).coerceAtMost(updatedQueue.size)
                while (end < updatedQueue.size && updatedTiers.getOrNull(end) == QueueTier.USER_QUEUE) end++
                end
            }
            val casting = isCastingPlayer()
            selectedSongs.forEachIndexed { offset, song ->
                val target = insertAt + offset
                updatedQueue.add(target, song)
                updatedTiers.add(target, QueueTier.USER_QUEUE)
                val item = song.toMediaItem(isCasting = casting)
                activePlayer.addMediaItem(target, item)
                withShadowPlayer { it.addMediaItem(target, item) }
            }

            setQueue(updatedQueue, updatedTiers)
            withShadowPlayer { shadowQueueSyncedVersion = queueContentVersion }
            persistCurrentQueueAndState()
            pushPlaybackState()
        }
    }

    /** Activa o desactiva Autoplay; al encenderlo rellena similares si aún no hay cola de radio. */
    fun toggleAutoplay() {
        dispatchToActivePlayer {
            autoplayEnabled = !autoplayEnabled
            val current = activePlayer.currentMediaItemIndex.coerceAtLeast(0)
            if (!autoplayEnabled) {
                val tiers = tiersSnapshot()
                val toRemove = ((current + 1) until playlist.size)
                    .filter { tiers.getOrNull(it) == QueueTier.AUTOPLAY }
                if (toRemove.isNotEmpty()) {
                    val updatedQueue = playlist.toMutableList()
                    val updatedTiers = tiers.toMutableList()
                    for (i in toRemove.asReversed()) {
                        updatedQueue.removeAt(i)
                        updatedTiers.removeAt(i)
                        activePlayer.removeMediaItem(i)
                        withShadowPlayer { it.removeMediaItem(i) }
                    }
                    setQueue(updatedQueue, updatedTiers)
                    withShadowPlayer { shadowQueueSyncedVersion = queueContentVersion }
                    persistCurrentQueueAndState()
                }
            } else {
                val hasUpcomingAutoplay = ((current + 1) until playlist.size)
                    .any { queueTiers.getOrNull(it) == QueueTier.AUTOPLAY }
                val seed = playlist.getOrNull(current)
                if (!hasUpcomingAutoplay && seed != null && cloudVideoId(seed) != null) {
                    autoplayJob?.cancel()
                    autoplayJob = scope.launch(Dispatchers.IO) { expandQueueWithAutoplay(seed) }
                }
            }
            pushPlaybackState()
        }
    }

    /** Restaura la cola exacta previa al último borrado o limpieza. */
    fun undoQueueChange() {
        dispatchToActivePlayer {
            val snap = queueController.consumeUndoSnapshot() ?: return@dispatchToActivePlayer
            if (snap.songs.isEmpty()) {
                pushPlaybackState()
                return@dispatchToActivePlayer
            }
            val currentSongId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull()
            val posMs = activePlayer.currentPosition.coerceAtLeast(0L)
            val wasPlaying = activePlayer.playWhenReady
            val restoredIndex = currentSongId?.let { id ->
                snap.songs.indexOfFirst { it.id == id }.takeIf { it >= 0 }
            } ?: snap.currentIndex.coerceIn(0, snap.songs.lastIndex)

            queueSourceTitle = snap.sourceTitle
            val casting = isCastingPlayer()
            val items = snap.songs.map { it.toMediaItem(isCasting = casting) }
            setQueue(snap.songs, snap.tiers)
            activePlayer.setMediaItems(items, restoredIndex, posMs)
            activePlayer.prepare()
            activePlayer.playWhenReady = wasPlaying
            withShadowPlayer { it.setMediaItems(items, restoredIndex, posMs); shadowQueueSyncedVersion = queueContentVersion }
            persistCurrentQueueAndState()
            pushPlaybackState()
        }
    }

    /**
     * Retira del timeline los renglones de la cola manual que ya se escucharon.
     *
     * Es la regla de BitChord (`consumePlayedUserQueue`): en cuanto la pista
     * actual deja de ser de la cola manual, lo manual que quedó detrás se
     * borra. Sin eso, REPEAT_MODE_ALL volvería a pasar por esos renglones antes
     * de repetir el contexto, que es justo lo que el nivel separado evita.
     *
     * Se llama desde el ticker y no desde el listener del reproductor: editar la
     * línea de tiempo dentro de una devolución de Media3 es terreno resbaladizo.
     */
    private fun pruneConsumedUserQueue() {
        val currentIndex = activePlayer.currentMediaItemIndex
        if (currentIndex <= 0 || queueTiers.size != playlist.size) return
        if (queueTiers.getOrNull(currentIndex) == QueueTier.USER_QUEUE) return

        val played = (0 until currentIndex).filter { queueTiers.getOrNull(it) == QueueTier.USER_QUEUE }
        if (played.isEmpty()) return

        val updatedQueue = playlist.toMutableList()
        val updatedTiers = queueTiers.toMutableList()
        for (i in played.asReversed()) {
            updatedQueue.removeAt(i)
            updatedTiers.removeAt(i)
            activePlayer.removeMediaItem(i)
            withShadowPlayer { it.removeMediaItem(i) }
        }
        setQueue(updatedQueue, updatedTiers)
        withShadowPlayer { shadowQueueSyncedVersion = queueContentVersion }
        pushPlaybackState()
    }

    private fun updateMetadata(isTrackTransition: Boolean = true) {
        val meta = activePlayer.currentMediaItem?.mediaMetadata ?: activePlayer.mediaMetadata
        val matchedSong = currentSong()
        val mediaIdStr = activePlayer.currentMediaItem?.mediaId
        val id = mediaIdStr?.toLongOrNull() ?: matchedSong?.id
        val index = activePlayer.currentMediaItemIndex

        if (isTrackTransition || mediaIdStr != currentTrackMediaId) {
            currentTrackMediaId = mediaIdStr
            currentTrackVideoId = matchedSong?.let { song ->
                if (song.path.startsWith("http", ignoreCase = true) || song.isUnresolvedCloud() || song.albumId == 0L) {
                    cloudVideoId(song)
                } else null
            }
        }

        if (isTrackTransition && id != null) {
            val playKey = "$id@$index@$playSessionNonce"
            if (playKey != lastRecordedPlayKey) {
                lastRecordedPlayKey = playKey
                val snapshot = matchedSong ?: com.soundly.data.model.Song(
                    id = id,
                    title = meta.title?.toString().orEmpty().ifBlank { "Track" },
                    artist = meta.artist?.toString().orEmpty(),
                    artistId = 0L,
                    album = meta.albumTitle?.toString().orEmpty(),
                    albumId = 0L,
                    dateAdded = System.currentTimeMillis(),
                    duration = activePlayer.duration.coerceAtLeast(0L),
                    path = activePlayer.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty(),
                    thumbnailUrl = meta.artworkUri?.toString(),
                )
                activeTrackedSong = snapshot
                scope.launch(Dispatchers.IO) { repository.recordSongPlay(snapshot) }
            }
        }

        val hasWidgets = artworkCoordinator.hasWidgetsCached()
        if (hasWidgets && isTrackTransition) {
            artworkCoordinator.loadQueueArtworks(
                playlist = playlist,
                currentIndex = index,
                existingSnapshot = _uiState.value.queueArtworks,
                activeDispatcherProvider = { activePlayerDispatcher },
                onArtworksUpdated = { boundedArtworks ->
                    updateUiState { it.copy(queueArtworks = boundedArtworks) }
                    pushPlaybackState()
                },
            )
        } else if (!hasWidgets && _uiState.value.queueArtworks.isNotEmpty()) {
            updateUiState { it.copy(queueArtworks = emptyMap()) }
        }

        val artUri = meta.artworkUri
        artworkCoordinator.processArtworkForTrack(
            artUri = artUri,
            isTrackTransition = isTrackTransition,
            currentUiState = _uiState.value,
            activeDispatcherProvider = { activePlayerDispatcher },
            onImmediateVisuals = { cached ->
                if (cached != null) {
                    updateUiState {
                        it.copy(
                            currentBackgroundColor = cached.bgColor,
                            artworkBitmap = cached.bitmap,
                            backgroundGradientSquare = cached.gradientSquare,
                            backgroundGradientWide = cached.gradientWide,
                        )
                    }
                }
            },
            onClearVisuals = {
                updateUiState {
                    it.copy(
                        artworkBitmap = null,
                        backgroundGradientSquare = null,
                        backgroundGradientWide = null,
                        currentBackgroundColor = 0xFF121212.toInt(),
                    )
                }
            },
            onAsyncVisualsReady = { computed ->
                updateUiState {
                    it.copy(
                        currentBackgroundColor = computed?.bgColor ?: 0xFF121212.toInt(),
                        artworkBitmap = computed?.bitmap,
                        backgroundGradientSquare = computed?.gradientSquare,
                        backgroundGradientWide = computed?.gradientWide,
                    )
                }
                pushPlaybackState()
                notifyServiceNotificationUpdate()
            },
        )

        val rawDur = if (activePlayer.duration != C.TIME_UNSET) activePlayer.duration else 0L
        val rawPos = (activePlayer.currentPosition.coerceAtLeast(0L) - (vocalProcessorFor(activePlayer)?.latencyMs ?: 0L)).coerceAtLeast(0L)
        updateUiState {
            it.copy(
                currentSongId = id, title = meta.title?.toString().orEmpty(), artist = meta.artist?.toString().orEmpty(),
                artworkUri = artUri, isCurrentSongFavorite = id != null && id in favoriteSongIds,
                positionMs = resolveEffectivePositionMs(id, rawPos),
                durationMs = resolveEffectiveDurationMs(id, rawDur),
                canSkipNext = activePlayer.hasNextMediaItem(), canSkipPrevious = activePlayer.hasPreviousMediaItem()
            )
        }
        fetchLyricsForCurrent(meta); fetchArtistInfoForCurrent(meta); pushPlaybackState()
    }

    private fun pushPlaybackState() {
        val id = activePlayer.currentMediaItem?.mediaId?.toLongOrNull()
        val isCasting = isCastingPlayer()
        val castName = if (isCasting) activeCastDeviceName else null

        val filePosMs = activePlayer.currentPosition.coerceAtLeast(0L)
        val rawPosMs = (filePosMs - (vocalProcessorFor(activePlayer)?.latencyMs ?: 0L)).coerceAtLeast(0L)
        val rawDurMs = if (activePlayer.duration != C.TIME_UNSET) activePlayer.duration else 0L
        val posMs = resolveEffectivePositionMs(id, rawPosMs)
        val durMs = resolveEffectiveDurationMs(id, rawDurMs)
        val playingNow = activePlayer.isPlaying
        updatePositionAnchor(
            posMs = posMs,
            isPlaying = playingNow,
            speed = activePlayer.playbackParameters.speed,
        )
        val vocalAvailable = isVocalControlAvailable()
        val vocalBusy = vocalAvailable && playingNow && vocalProcessorFor(activePlayer)?.processing == true
        val newState = _uiState.value.copy(
            currentSongId = id, currentSongIndex = activePlayer.currentMediaItemIndex, isPlaying = playingNow,
            isCurrentSongFavorite = id != null && id in favoriteSongIds, positionMs = posMs,
            durationMs = durMs,
            canSkipNext = activePlayer.hasNextMediaItem(),
            nextSongTitle = playlist.getOrNull(activePlayer.nextMediaItemIndex)?.title,
            canSkipPrevious = activePlayer.hasPreviousMediaItem(),
            isBuffering = activePlayer.playbackState == Player.STATE_BUFFERING, isShuffleEnabled = activePlayer.shuffleModeEnabled,
            repeatMode = activePlayer.repeatMode, sleepTimerEndsAtMs = sleepTimerEndsAtMs,
            sleepTimerDurationMs = sleepTimerDurationMs, queue = playlist,
            queueTiers = queueController.effectiveTiersForUi(),
            queueSourceTitle = queueSourceTitle,
            autoplayEnabled = autoplayEnabled,
            canUndoQueueChange = queueController.undoSnapshot != null,
            isCasting = isCasting, castDeviceName = castName,
            isCastVideoEnabled = castVideoEnabled,
            isCastingVideo = isCasting && castingVideoActive,
            vocalModelAvailable = vocalAvailable,
            isVocalProcessing = vocalBusy,
        )
        publishUiState(newState)
        artworkCoordinator.maybeUpdateWidget(newState, posMs, durMs)
    }

    /**
     * Tick ligero de 500ms en el hilo `SoundlyPlayback`:
     * actualiza únicamente `_progressState` sin copiar ni emitir `_uiState` (0 recomposiciones ni
     * despertares del hilo Main en el Home Screen mientras reproduce música).
     */
    private fun tickProgress() {
        val player = activePlayer
        if (Looper.myLooper() != player.applicationLooper) return
        val id = player.currentMediaItem?.mediaId?.toLongOrNull()
        val filePosMs = player.currentPosition.coerceAtLeast(0L)
        val rawPosMs = (filePosMs - (vocalProcessorFor(player)?.latencyMs ?: 0L)).coerceAtLeast(0L)
        val rawDurMs = if (player.duration != C.TIME_UNSET) player.duration else 0L
        val posMs = resolveEffectivePositionMs(id, rawPosMs)
        val durMs = resolveEffectiveDurationMs(id, rawDurMs)
        updatePositionAnchor(
            posMs = posMs,
            isPlaying = player.isPlaying,
            speed = player.playbackParameters.speed,
        )
        val nextProg = PlaybackProgressState(positionMs = posMs, durationMs = durMs)
        if (_progressState.value != nextProg) {
            _progressState.value = nextProg
        }
        val ui = _uiState.value
        if (durMs > 0L && ui.durationMs != durMs) {
            updateUiState { it.copy(durationMs = durMs) }
        }
        artworkCoordinator.maybeUpdateWidget(ui, posMs, durMs)
    }

    private fun handleProgressTicker() {
        val player = activePlayer
        val expectedLooper = player.applicationLooper
        if (Looper.myLooper() != expectedLooper) return
        if ((player.isPlaying || player.playWhenReady) && progressJob?.isActive != true) {
            val dispatcher = if (expectedLooper == Looper.getMainLooper()) Dispatchers.Main.immediate else playbackDispatcher
            progressJob = scope.launch(dispatcher) {
                while (isActive && player === activePlayer && Looper.myLooper() == expectedLooper &&
                    (player.isPlaying || player.playWhenReady)
                ) {
                    if (player.isPlaying) {
                        tickProgress()
                        maybePersistProgress()
                        checkTransitionTrigger()
                        pruneConsumedUserQueue()
                        handleYouTubeMusicSync()
                    }
                    delay(500)
                }
            }
        }
        handleExposureTracking()
    }

    /**
     * Notifica al motor de historial de YouTube (patrón BitChord) que la pista actual
     * está sonando. Es seguro llamarlo varias veces para el mismo videoId (no-op si ya
     * está abierta o abriéndose la sesión).
     */
    private fun notifyCurrentTrackPlaying(songOverride: Song? = null) {
        if (!cloudRepository.canSendListeningHistory()) return
        val song = songOverride ?: currentSong()
        val videoId = currentTrackVideoId
            ?: song?.let { s ->
                if (s.path.startsWith("http", ignoreCase = true) || s.isUnresolvedCloud() || s.albumId == 0L) {
                    cloudVideoId(s)
                } else null
            }?.also {
                currentTrackVideoId = it
                cloudRepository.registerVideoId(it)
            }
            ?: return
        val durSec = when {
            activePlayer.duration > 0L && activePlayer.duration != C.TIME_UNSET -> activePlayer.duration / 1000f
            song != null && song.duration > 0L -> song.duration / 1000f
            else -> 0f
        }
        cloudRepository.onPlaybackPlaying(videoId, durSec)
    }

    private fun handleYouTubeMusicSync() {
        if (!activePlayer.isPlaying) return
        val posSec = (activePlayer.currentPosition / 1000L).coerceAtLeast(0L)
        lastTrackedPositionSec = maxOf(lastTrackedPositionSec, posSec)
        if (!cloudRepository.canSendListeningHistory()) return

        // Usa el videoId cacheado en la transición de pista (sin parsing en pistas locales).
        val videoId = currentTrackVideoId ?: currentSong()?.let { song ->
            if (song.path.startsWith("http", ignoreCase = true) || song.isUnresolvedCloud() || song.albumId == 0L) {
                cloudVideoId(song)?.also {
                    currentTrackVideoId = it
                    cloudRepository.registerVideoId(it)
                }
            } else null
        } ?: return

        val durSec = when {
            activePlayer.duration > 0L && activePlayer.duration != C.TIME_UNSET -> activePlayer.duration / 1000f
            else -> (currentSong()?.duration ?: 0L) / 1000f
        }
        cloudRepository.onPlaybackPlaying(videoId, durSec)
        cloudRepository.onPlaybackProgress(videoId, posSec)
    }

    private fun handleExposureTracking() {
        val player = activePlayer
        val expectedLooper = player.applicationLooper
        if (isCastingPlayer(player) || Looper.myLooper() != expectedLooper) return
        if (player.isPlaying && exposureJob?.isActive != true) {
            exposureJob = scope.launch(playbackDispatcher) {
                while (isActive && player === activePlayer && Looper.myLooper() == expectedLooper && player.isPlaying) {
                    delay(60000) // Track every minute
                    if (isActive && player === activePlayer && Looper.myLooper() == expectedLooper && player.isPlaying) {
                        trackAudioExposure()
                    }
                }
            }
        }
    }

    private fun trackAudioExposure() {
        if (!currentAudioSettings.safePlaybackEnabled) return

        val isHeadphones = isHeadphonesConnected()
        if (currentAudioSettings.ignoreSpeakerExposure && !isHeadphones) return

        // dB Monitoring
        if (currentAudioSettings.dbMonitoringEnabled) {
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val percent = (currentVol.toFloat() / maxVol) * 100
            val db = 40 + (percent * 0.5f)
            
            if (db > 85) {
                val now = System.currentTimeMillis()
                if (now - lastHighVolNotificationMs > 30 * 60 * 1000L) { // Limit to once every 30 mins
                    showSafePlaybackNotification(
                        context.getString(R.string.notification_safe_playback_high_vol_title),
                        context.getString(R.string.notification_safe_playback_high_vol_msg),
                        "HIGH_VOL"
                    )
                    lastHighVolNotificationMs = now
                }
            }
        }

        scope.launch(Dispatchers.IO) {
            val currentStats = audioSettingsRepository.audioSettingsFlow.first()
            
            // Reset daily stats if it's a new day
            val lastReset = currentStats.lastExposureResetTimestamp
            val now = System.currentTimeMillis()
            val isNewDay = !isSameDay(lastReset, now)
            
            val newMinutes = if (isNewDay) 1 else currentStats.dailyExposureMinutes + 1
            audioSettingsRepository.updateDailyExposureMinutes(newMinutes)
            
            // Update weekly history
            val calendar = java.util.Calendar.getInstance()
            val dayOfWeek = calendar.get(java.util.Calendar.DAY_OF_WEEK)
            audioSettingsRepository.updateWeeklyExposure(dayOfWeek, newMinutes)

            // Intelligent Volume Reduction
            val limitMinutes = when {
                currentStats.userAge < 12 -> 60
                currentStats.userAge < 18 -> 90
                else -> 120
            }

            if (currentAudioSettings.intelligentVolumeReduction && isHeadphones) {
                if (newMinutes > limitMinutes * 0.9) {
                    withContext(activePlayerDispatcher) {
                        if (activePlayer.volume > 0.6f) {
                            activePlayer.volume = 0.6f
                            Log.d("PlaybackManager", "Safe Playback: Intelligent Volume Reduction applied")
                            showSafePlaybackNotification(
                                context.getString(R.string.notification_safe_playback_auto_reduce_title),
                                context.getString(R.string.notification_safe_playback_auto_reduce_msg),
                                "AUTO_REDUCE"
                            )
                        }
                    }
                }
            }

            // Forced Rest Mode
            if (currentAudioSettings.forcedRestEnabled && newMinutes >= limitMinutes) {
                if (!currentStats.isResting) {
                    val restDuration = 15 * 60 * 1000L // 15 minutes
                    withContext(activePlayerDispatcher) {
                        activePlayer.pause()
                        audioSettingsRepository.updateIsResting(true, now + restDuration)
                        Log.d("PlaybackManager", "Safe Playback: Forced Rest Mode triggered")
                        showSafePlaybackNotification(
                            context.getString(R.string.notification_safe_playback_limit_title),
                            context.getString(R.string.notification_safe_playback_limit_msg),
                            "LIMIT_REACHED"
                        )
                    }
                }
            }
        }
    }

    private fun showSafePlaybackNotification(title: String, message: String, tag: String) {
        if (!currentAudioSettings.safePlaybackNotificationsEnabled) return
        
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        
        // Create channel if needed
        if (notificationManager.getNotificationChannel("safe_playback_alerts") == null) {
            val channel = NotificationChannel(
                "safe_playback_alerts",
                context.getString(R.string.notification_channel_safe_playback),
                NotificationManager.IMPORTANCE_HIGH
            )
            notificationManager.createNotificationChannel(channel)
        }
        
        val notification = NotificationCompat.Builder(context, "safe_playback_alerts")
            .setSmallIcon(R.drawable.mono_soundly_logo)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
            
        notificationManager.notify(tag.hashCode(), notification)
    }

    private fun isHeadphonesConnected(): Boolean {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return devices.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
    }

    private fun isSameDay(t1: Long, t2: Long): Boolean {
        val cal1 = java.util.Calendar.getInstance().apply { timeInMillis = t1 }
        val cal2 = java.util.Calendar.getInstance().apply { timeInMillis = t2 }
        return cal1.get(java.util.Calendar.YEAR) == cal2.get(java.util.Calendar.YEAR) &&
               cal1.get(java.util.Calendar.DAY_OF_YEAR) == cal2.get(java.util.Calendar.DAY_OF_YEAR)
    }

    /**
     * Dispara la transición manual o delega a [crossmixDirector] cuando Automix / Crossmix está activo.
     */
    private fun checkTransitionTrigger() {
        val player = activePlayer as? ExoPlayer ?: return
        if (isCrossfading || crossmixDirector.isTransitioning) return

        if (isCrossmixActive()) {
            crossmixDirector.schedule()
            return
        }

        if (currentAudioSettings.pureDirectEnabled ||
            (!currentAudioSettings.crossfadeEnabled && currentAudioSettings.crossmixMode != CrossmixMode.MANUAL)
        ) {
            if (_uiState.value.crossmixStatus.isNotEmpty()) {
                updateUiState { it.copy(crossmixStatus = "") }
            }
            return
        }
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0L || !player.hasNextMediaItem() || player.repeatMode == Player.REPEAT_MODE_ONE) return
        val fadeMs = (currentAudioSettings.crossfadeDuration * 1_000L).coerceAtMost(duration / 2)
        if (fadeMs < 300L) return
        val manualSummary = context.getString(R.string.automix_status_manual, currentAudioSettings.crossfadeDuration)
        if (_uiState.value.crossmixStatus != manualSummary) {
            updateUiState { it.copy(crossmixStatus = manualSummary) }
        }
        val startAt = (duration - fadeMs).coerceAtLeast(0L)
        if (player.currentPosition >= startAt - ARM_LEAD_MS) startTransition(fadeMs, startAt)
    }

    private fun prepareSkipCue() {
        val player = activePlayer as? ExoPlayer
        val nextIndex = player?.nextMediaItemIndex ?: C.INDEX_UNSET
        val item = if (currentAudioSettings.blendSkips && currentAudioSettings.blendAhead && nextIndex != C.INDEX_UNSET &&
            playlist.getOrNull(nextIndex)?.needsCloudResolution() == false
        ) player?.getMediaItemAt(nextIndex) else null
        val key = item?.let { "${it.mediaId}#${it.localConfiguration?.uri}" }
        if (key == skipCueMediaId) return
        skipCueMediaId = key
        skipCueJob?.cancel()
        skipCueJob = item?.let { scope.launch { crossmixAnalyses.analyze(it, wholeTrack = false) } }
    }

    private fun startTransition(
        fadeMs: Long,
        startAtMs: Long,
        pairKey: String? = null,
        transportEffect: TransportEffect? = null,
        isSkipBlend: Boolean = false,
        targetIndexOverride: Int = C.INDEX_UNSET,
    ) {
        val currentPlayer = activePlayer as? ExoPlayer ?: return
        if (isCrossfading || crossmixDirector.isTransitioning) return
        val nextIndex = if (targetIndexOverride != C.INDEX_UNSET) targetIndexOverride else currentPlayer.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return

        isCrossfading = true
        val fadeDuration = fadeMs.coerceAtLeast(300L)
        val existingShadow = shadowPlayer
        val wasPreloaded = pairKey != null &&
            pairKey == preloadedPairKey &&
            existingShadow != null &&
            existingShadow.currentMediaItemIndex == nextIndex &&
            existingShadow.playerError == null

        crossfadeJob = scope.launch(playbackDispatcher) {
            val outgoing = currentPlayer
            val incoming = ensureShadowPlayer(syncQueue = true)
            val outProcessor = processorFor(outgoing)
            val inProcessor = processorFor(incoming)
            var handedOff = false
            var pausedByUser = false
            var dspArmed = false
            try {
                preloadJob?.cancel()

                var nextSong = playlist.getOrNull(nextIndex)
                if (nextSong != null && nextSong.needsCloudResolution()) {
                    val resolved = withContext(Dispatchers.IO) { resolveSongIfNeeded(nextSong) }
                    if (!resolved.isUnresolvedCloud()) {
                        nextSong = resolved
                        if (nextIndex in playlist.indices && playlist[nextIndex].id == resolved.id) {
                            queueController.replaceAt(nextIndex, resolved)
                        }
                        val item = resolved.toMediaItem()
                        (activePlayer as? ExoPlayer)?.replaceMediaItem(nextIndex, item)
                        shadowPlayer?.replaceMediaItem(nextIndex, item)
                    }
                }

                incoming.pauseAtEndOfMediaItems = false
                incoming.repeatMode = outgoing.repeatMode
                incoming.shuffleModeEnabled = outgoing.shuffleModeEnabled

                val startInMs = if (isSkipBlend && currentAudioSettings.blendAhead) {
                    val mediaId = outgoing.getMediaItemAt(nextIndex).mediaId
                    CrossmixPlanner.openingCue(crossmixAnalyses.cached(mediaId), nextSong?.duration ?: 0L)
                } else {
                    0L
                }

                val wantTransportDsp = transportEffect != null &&
                    transportEffect != TransportEffect.OFF &&
                    outProcessor != null &&
                    inProcessor != null &&
                    outProcessor.canRender
                val beatMs = (fadeDuration / 8.0).coerceAtLeast(50.0)
                val cachedBpm = outgoing.currentMediaItem?.mediaId
                    ?.let { crossmixAnalyses.cached(it)?.effectiveOutBpm }
                    ?.coerceIn(65f, 195f) ?: 120f
                val realMusicalBeatMs = 60_000.0 / cachedBpm

                val needsPrepare = !wasPreloaded || startInMs > 0L || incoming.playerError != null || incoming.currentMediaItemIndex != nextIndex || incoming.playbackState == Player.STATE_IDLE
                if (needsPrepare) {
                    incoming.stop()
                    incoming.seekTo(nextIndex, startInMs)
                }
                if (wantTransportDsp) {
                    inProcessor.arm(
                        CrossmixTransitionAudioProcessor.Script(
                            role = CrossmixRole.Incoming,
                            style = CrossmixStyle.SilkBlend,
                            variation = 0,
                            lengthBeats = 8f,
                            anchorMs = startInMs.toDouble(),
                            mediaPerBeatMs = beatMs,
                            musicalBeatMs = realMusicalBeatMs,
                            endBeat = 9f,
                            calibrationMs = startInMs.toDouble(),
                            calibrationNanos = 0L,
                            transport = transportEffect,
                            transportLengthMs = fadeDuration.toFloat(),
                        )
                    )
                }
                if (needsPrepare) {
                    incoming.prepare()
                }
                incoming.volume = if (wantTransportDsp) 1f else 0f
                incoming.playWhenReady = false

                val armed = withTimeoutOrNull(ARM_TIMEOUT_MS) {
                    while (incoming.playbackState != Player.STATE_READY || (wantTransportDsp && !inProcessor.configured)) {
                        if (incoming.playerError != null) return@withTimeoutOrNull false
                        if (incoming.playbackState == Player.STATE_ENDED) return@withTimeoutOrNull false
                        if (!outgoing.playWhenReady) return@withTimeoutOrNull false
                        delay(40)
                    }
                    true
                } ?: false

                if (!armed) {
                    Log.w("PlaybackManager", "Mezcla abortada: la entrante no quedó lista (${incoming.playerError?.errorCodeName ?: "buffer"})")
                    inProcessor?.clear()
                    clearPreload()
                    runCatching { incoming.pause() }
                    incoming.volume = 1f
                    if (isSkipBlend) {
                        if (targetIndexOverride != C.INDEX_UNSET) {
                            outgoing.seekTo(targetIndexOverride, 0L)
                            outgoing.playWhenReady = true
                        } else if (outgoing.hasNextMediaItem()) {
                            outgoing.seekToNextMediaItem()
                            outgoing.playWhenReady = true
                        }
                    }
                    return@launch
                }

                outgoing.pauseAtEndOfMediaItems = true

                while (!isSkipBlend && isCrossfading && outgoing.playWhenReady && outgoing.currentPosition < startAtMs) {
                    delay(20)
                }
                if (!isCrossfading || !outgoing.playWhenReady) {
                    inProcessor?.clear()
                    return@launch
                }

                val useDsp = wantTransportDsp && outProcessor.canRender && inProcessor.canRender
                if (useDsp) {
                    dspArmed = true
                    val nowNanos = System.nanoTime()
                    val outPosMs = outgoing.currentPosition.toDouble()
                    outProcessor.arm(
                        CrossmixTransitionAudioProcessor.Script(
                            role = CrossmixRole.Outgoing,
                            style = CrossmixStyle.SilkBlend,
                            variation = 0,
                            lengthBeats = 8f,
                            anchorMs = outPosMs,
                            mediaPerBeatMs = beatMs,
                            musicalBeatMs = realMusicalBeatMs,
                            endBeat = 9f,
                            calibrationMs = outPosMs,
                            calibrationNanos = nowNanos,
                            transport = transportEffect,
                            transportLengthMs = fadeDuration.toFloat(),
                        )
                    )
                    if (!needsPrepare) {
                        val inPosMs = incoming.currentPosition.toDouble()
                        inProcessor.arm(
                            CrossmixTransitionAudioProcessor.Script(
                                role = CrossmixRole.Incoming,
                                style = CrossmixStyle.SilkBlend,
                                variation = 0,
                                lengthBeats = 8f,
                                anchorMs = inPosMs,
                                mediaPerBeatMs = beatMs,
                                musicalBeatMs = realMusicalBeatMs,
                                endBeat = 9f,
                                calibrationMs = inPosMs,
                                calibrationNanos = nowNanos,
                                transport = transportEffect,
                                transportLengthMs = fadeDuration.toFloat(),
                            )
                        )
                    }
                    outgoing.volume = 1f
                    incoming.volume = 1f
                } else {
                    inProcessor?.clear()
                    incoming.volume = 0f
                }

                incoming.playWhenReady = true
                incoming.play()

                updateUiState { it.copy(isMixing = true, activeMixStyle = null, crossmixProgress = 0f) }

                val steps = (fadeDuration / FADE_STEP_MS).toInt().coerceAtLeast(2)
                val stepTime = (fadeDuration / steps).coerceAtLeast(10L)
                val fadeCurve = currentAudioSettings.manualCrossfadeCurve

                for (i in 1..steps) {
                    if (!isCrossfading) break
                    val current = if (handedOff) activePlayer else outgoing
                    if (!current.playWhenReady) {
                        pausedByUser = true
                        break
                    }
                    val ended = outgoing.playbackState == Player.STATE_ENDED
                    val t = if (ended) 1f else i.toFloat() / steps

                    if (useDsp) {
                        outgoing.volume = 1f
                        incoming.volume = 1f
                    } else {
                        val (outVol, inVol) = fadeCurve.evaluate(t)
                        outgoing.volume = outVol
                        incoming.volume = inVol
                    }
                    if (i % 2 == 0 || ended) {
                        updateUiState { it.copy(crossmixProgress = t) }
                    }

                    if (!handedOff && t >= 0.5f) {
                        lastCrossmixMediaId = incoming.currentMediaItem?.mediaId
                        activePlayer = incoming
                        audibleExo = incoming
                        shadowPlayer = outgoing
                        handedOff = true
                        mediaSession?.setPlayer(activePlayer)
                        updateMetadata(isTrackTransition = true)
                        applyAudioEffects(activePlayer)
                        syncActiveVocalTrack()
                    }
                    if (ended) break
                    delay(stepTime)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w("PlaybackManager", "Mezcla interrumpida", t)
            } finally {
                withContext(NonCancellable) {
                    if (dspArmed) {
                        outProcessor?.fadeOutNow()
                        delay(70)
                        outProcessor?.clear()
                        inProcessor?.finish()
                    }
                    if (handedOff) {
                        runCatching { outgoing.stop() }
                        outgoing.pauseAtEndOfMediaItems = false
                        outgoing.volume = 1f
                        activePlayer.volume = 1f
                        if (!pausedByUser) {
                            runCatching {
                                activePlayer.playWhenReady = true
                                activePlayer.play()
                            }
                            recoverSilentActive()
                        } else {
                            runCatching { activePlayer.pause() }
                        }
                    } else {
                        runCatching { outgoing.pauseAtEndOfMediaItems = false }
                        outgoing.volume = 1f
                        runCatching { incoming.pause() }
                        incoming.volume = 1f
                        if (outgoing.playbackState == Player.STATE_ENDED) {
                            runCatching {
                                outgoing.playWhenReady = true
                                outgoing.play()
                            }
                        }
                    }
                    clearPreload()
                    updateUiState { it.copy(isMixing = false, activeMixStyle = null, crossmixProgress = 0f) }
                    isCrossfading = false
                }
            }
        }
    }

    private fun preloadIncoming(nextIndex: Int, pairKey: String) {
        if (nextIndex == C.INDEX_UNSET || nextIndex < 0 || nextIndex !in playlist.indices) return
        val existingShadow = shadowPlayer
        if (preloadedPairKey == pairKey && preloadedIndex == nextIndex && existingShadow != null && existingShadow.playerError == null) return
        if (preloadingPairKey == pairKey) return

        preloadingPairKey = pairKey
        preloadJob?.cancel()
        preloadJob = scope.launch(playbackDispatcher) {
            try {
                var nextSong = playlist.getOrNull(nextIndex) ?: return@launch
                if (nextSong.needsCloudResolution()) {
                    Log.d("PlaybackManager", "Manual crossfade: resolviendo stream para precarga de pista $nextIndex (${nextSong.title})")
                    val resolved = withContext(Dispatchers.IO) {
                        resolveSongIfNeeded(nextSong)
                    }
                    if (resolved.isUnresolvedCloud()) {
                        Log.w("PlaybackManager", "Manual crossfade: no se pudo obtener stream directo para pista $nextIndex")
                        return@launch
                    }
                    if (nextIndex in playlist.indices && playlist[nextIndex].id == nextSong.id) {
                        nextSong = resolved
                        queueController.replaceAt(nextIndex, resolved)
                        val item = resolved.toMediaItem()
                        (activePlayer as? ExoPlayer)?.replaceMediaItem(nextIndex, item)
                        shadowPlayer?.replaceMediaItem(nextIndex, item)
                    }
                }

                val incoming = ensureShadowPlayer(syncQueue = true)
                incoming.pauseAtEndOfMediaItems = false
                incoming.volume = 0f
                incoming.playWhenReady = false
                if (incoming.playerError != null || incoming.currentMediaItemIndex != nextIndex || incoming.playbackState == Player.STATE_IDLE) {
                    incoming.stop()
                    incoming.seekTo(nextIndex, 0L)
                    incoming.prepare()
                }
                preloadedPairKey = pairKey
                preloadedIndex = nextIndex
                Log.d("PlaybackManager", "Automix: precargando pista $nextIndex (${nextSong.title})")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w("PlaybackManager", "Automix: no se pudo precargar la pista $nextIndex", t)
            } finally {
                if (preloadedPairKey != pairKey) {
                    preloadingPairKey = null
                }
            }
        }
    }

    private fun clearPreload() {
        preloadJob?.cancel()
        preloadJob = null
        preloadingPairKey = null
        preloadedPairKey = null
        preloadedIndex = C.INDEX_UNSET
    }

    /**
     * Índices de las próximas [count] pistas en el orden en que van a sonar.
     *
     * Con aleatorio activo se sigue el orden del propio reproductor
     * (`shuffleOrder`). Antes se calentaba `index + 1`, que en aleatorio es una
     * pista cualquiera: la siguiente real llegaba a la mezcla sin resolver y el
     * relevo se quedaba esperando una URL de YouTube.
     */
    private fun upcomingQueueIndices(count: Int): List<Int> {
        val player = activePlayer
        val current = player.currentMediaItemIndex
        if (current == C.INDEX_UNSET || count <= 0 || playlist.isEmpty()) return emptyList()
        val indices = mutableListOf<Int>()
        var cursor = current
        val limit = minOf(playlist.size, count)
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        while (indices.size < limit) {
            val next = timeline.getNextWindowIndex(
                cursor,
                player.repeatMode,
                player.shuffleModeEnabled
            )
            if (next == C.INDEX_UNSET || next in indices) break
            indices.add(next)
            cursor = next
        }
        return indices
    }

    /**
     * Copia al reproductor de sombra la repetición y el orden aleatorio del activo.
     */
    private fun syncShadowToActive() {
        withShadowPlayer { shadow ->
            val active = activePlayer
            runCatching {
                shadow.repeatMode = active.repeatMode
                shadow.shuffleModeEnabled = active.shuffleModeEnabled
            }
        }
    }

    /**
     * Si la pista que acaba de relevarse no puede sonar (su error ocurrió
     * mientras era el reproductor de sombra y el listener lo descartó), se
     * reintenta como cualquier otro fallo: re-resolver la URL una vez y, si no,
     * saltar a la siguiente. Nunca se deja la sesión muda y en pausa.
     */
    private fun recoverSilentActive() {
        val player = activePlayer as? ExoPlayer ?: return
        if (player.playerError == null) return
        val index = player.currentMediaItemIndex
        val song = playlist.getOrNull(index)
        Log.w("PlaybackManager", "La pista relevada quedó en error; se reintenta")
        scope.launch {
            val refreshed = if (song != null) {
                withContext(Dispatchers.IO) { resolveSongIfNeeded(song, forceRefresh = true) }
            } else null
            if (refreshed != null && !refreshed.isUnresolvedCloud() && index in playlist.indices) {
                if (playlist[index].id == refreshed.id) {
                    queueController.replaceAt(index, refreshed)
                }
                val item = refreshed.toMediaItem()
                (activePlayer as? ExoPlayer)?.let { p ->
                    p.replaceMediaItem(index, item)
                    p.prepare()
                    p.playWhenReady = true
                    p.play()
                }
                shadowPlayer?.replaceMediaItem(index, item)
                syncActiveVocalTrack()
            } else if (activePlayer.hasNextMediaItem()) {
                activePlayer.seekToNextMediaItem()
                activePlayer.playWhenReady = true
            }
        }
    }

    private fun applyAudioSettings(s: AudioSettings) {
        val prev = currentAudioSettings
        val crossmixChanged = prev.crossmixMode != s.crossmixMode ||
            prev.pureDirectEnabled != s.pureDirectEnabled ||
            prev.toCrossmixSettings() != s.toCrossmixSettings()

        val pure = s.pureDirectEnabled
        val effectiveMono = !pure && s.monoEnabled
        monoProcessor1.setEnabled(effectiveMono); monoProcessor2.setEnabled(effectiveMono)
        val eqTuning = if (pure) EqTuning.OFF else s.toEqTuning()
        eqProcessor1.setTuning(eqTuning)
        eqProcessor2.setTuning(eqTuning)
        currentAudioSettings = s
        if (::player1.isInitialized) {
            player1.setHandleAudioBecomingNoisy(s.pauseOnDisconnect)
            player2?.setHandleAudioBecomingNoisy(s.pauseOnDisconnect)
        }
        if (::player1.isInitialized && (prev.blendSkips != s.blendSkips || prev.blendAhead != s.blendAhead)) prepareSkipCue()
        applyAudioEffects(player1)
        player2?.let { applyAudioEffects(it) }
        val outputChanged = lastOutputMode != s.outputPcmMode ||
            lastPreferUsb != s.preferUsbDac ||
            lastBufferProfile != s.outputBufferProfile
        lastOutputMode = s.outputPcmMode
        lastPreferUsb = s.preferUsbDac
        lastBufferProfile = s.outputBufferProfile
        val automixOn = isCrossmixActive(s)
        val crossfadeOn = !pure && (s.crossfadeEnabled || s.crossmixMode == CrossmixMode.MANUAL) && !automixOn
        val vocalCapable = VocalDeviceAdvice.isDeviceCapable(context)
        val vocalEffective = !pure && s.vocalRemovalEnabled && vocalCapable
        AudioOutputStatus.updateProcessing(
            normalizationOn = !pure && s.normalizationEnabled,
            equalizerOn = !pure && s.equalizerEnabled,
            monoOn = effectiveMono,
            crossfadeOn = crossfadeOn,
            automixOn = automixOn,
            vocalStudioOn = vocalEffective && VocalModels.isAnyInstalled(context),
            pureDirectOn = pure,
        )
        if (outputChanged) requestOutputReconfiguration()
        if (crossmixChanged && ::player1.isInitialized) {
            crossmixDirector.onSettingsChanged()
        }
        if (::player1.isInitialized) {
            applyVocalRemoval(
                enabled = vocalEffective,
                model = s.vocalRemovalModel,
                quality = s.vocalRemovalQuality,
                deepClean = s.vocalDeepCleanEnabled,
                preserveBassAir = s.vocalPreserveBassAir,
            )
        }
    }

    /**
     * Applies a real-time DSP equalizer tuning snapshot immediately on both player chains
     * without waiting for a DataStore round-trip (used during continuous slider/pad drags).
     */
    fun previewEqualizerTuning(tuning: EqTuning) {
        val effective = if (currentAudioSettings.pureDirectEnabled) EqTuning.OFF else tuning
        eqProcessor1.setTuning(effective)
        eqProcessor2.setTuning(effective)
    }

    fun previewMono(enabled: Boolean) {
        val effective = !currentAudioSettings.pureDirectEnabled && enabled
        monoProcessor1.setEnabled(effective)
        monoProcessor2.setEnabled(effective)
    }

    fun getActiveAudioSessionId(): Int {
        if (!::player1.isInitialized) return 0
        val sid = (activePlayer as? ExoPlayer)?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET
        return if (sid > 0 && sid != C.AUDIO_SESSION_ID_UNSET) sid else 0
    }

    private fun applyVocalRemoval(
        enabled: Boolean,
        model: VocalModelId,
        quality: VocalQualityMode,
        deepClean: Boolean,
        preserveBassAir: Boolean,
    ) {
        vocalProcessor1.updatePreferences(model, quality, deepClean, preserveBassAir)
        if (player2 != null) vocalProcessor2.updatePreferences(model, quality, deepClean, preserveBassAir)

        val deviceCapable = VocalDeviceAdvice.isDeviceCapable(context)
        val anyInstalled = enabled && deviceCapable && VocalModels.isAnyInstalled(context)
        val changed = vocalRemovalApplied != enabled || vocalModelAvailableCached != anyInstalled
        vocalRemovalApplied = enabled
        if (!enabled || !anyInstalled) {
            vocalProcessor1.setPrewarmEnabled(false)
            vocalProcessor2.setPrewarmEnabled(false)
            vocalModelAvailableCached = false
            resetVocalToActive()
            activeVocalMixer?.setPlaybackActive(false)
            activeVocalMixer = null
            publishVocalState()
            return
        }
        if (changed) {
            vocalProcessor1.retryOnEnable()
            if (player2 != null) vocalProcessor2.retryOnEnable()
        }
        vocalModelAvailableCached = true
        syncActiveVocalTrack()
    }

    private fun refreshVocalAvailability() {
        if (!::player1.isInitialized) return
        val s = currentAudioSettings
        val vocalEffective = !s.pureDirectEnabled && s.vocalRemovalEnabled && VocalDeviceAdvice.isDeviceCapable(context)
        applyVocalRemoval(
            enabled = vocalEffective,
            model = s.vocalRemovalModel,
            quality = s.vocalRemovalQuality,
            deepClean = s.vocalDeepCleanEnabled,
            preserveBassAir = s.vocalPreserveBassAir,
        )
    }

    private fun registerOutputWatcher() {
        if (outputCallbackRegistered) return
        audioManager.registerAudioDeviceCallback(outputDeviceCallback, playbackHandler)
        outputCallbackRegistered = true
    }

    private fun unregisterOutputWatcher() {
        if (!outputCallbackRegistered) return
        runCatching { audioManager.unregisterAudioDeviceCallback(outputDeviceCallback) }
        outputCallbackRegistered = false
    }

    private val outputDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            requestOutputReconfiguration()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            val selected = AudioRouting.selectedId.value
            if (selected != null && removedDevices.any { it.id == selected }) AudioRouting.forget()
            requestOutputReconfiguration()
        }
    }

    private fun requestOutputReconfiguration() {
        outputReconfigureJob?.cancel()
        outputReconfigureJob = scope.launch {
            while (isCrossfading || crossmixDirector.isTransitioning) delay(50)
            val wantFloat = shouldEnableFloatOutput()
            val wantBuffer = currentAudioSettings.outputBufferProfile
            val sinkChanged = wantFloat != configuredFloatOutput || wantBuffer != configuredBufferProfile
            val casting = isCastingPlayer()
            if (!sinkChanged || casting) {
                if (sinkChanged && casting) {
                    rebuildPlayersForOutput(wantFloat, keepSession = false)
                } else {
                    applyOutputRoute()
                }
            } else {
                rebuildPlayersForOutput(wantFloat, keepSession = true)
            }
        }
    }

    /**
     * El AudioTrack no puede cambiar de 16 bits a flotante en caliente.
     * Se reconstruye el reproductor activo (y el de sombra solo si ya fue creado).
     */
    private fun rebuildPlayersForOutput(enableFloat: Boolean, keepSession: Boolean) {
        if (!::player1.isInitialized) return
        crossmixDirector.onItemChanged()
        stopCrossfade(jumpToFinish = true)
        val casting = isCastingPlayer()
        val source = if (casting) player1 else (activePlayer as? ExoPlayer ?: player1)
        val items = List(source.mediaItemCount) { source.getMediaItemAt(it) }
        val index = source.currentMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: 0
        val position = source.currentPosition.coerceAtLeast(0L)
        val playWhenReady = if (casting) false else source.playWhenReady
        val repeatMode = source.repeatMode
        val shuffle = source.shuffleModeEnabled
        val parameters = source.playbackParameters

        if (!casting) source.playWhenReady = false
        player1Listener?.let { player1.removeListener(it) }
        val old2 = player2
        if (old2 != null) {
            player2Listener?.let { old2.removeListener(it) }
        }
        player1Effects.release()
        player2Effects.release()
        player1Effects.lastSid = C.AUDIO_SESSION_ID_UNSET
        player2Effects.lastSid = C.AUDIO_SESSION_ID_UNSET

        val old1 = player1
        vocalProcessor1.setLevel(1f)
        vocalProcessor2.setLevel(1f)
        activeVocalMixer = null
        lastSyncedVocalMediaId = null
        vocalRemovalApplied = false
        vocalProcessor1.releaseResources()
        vocalProcessor2.releaseResources()
        vocalProcessor1 = createVocalMixer().apply {
            updatePreferences(
                currentAudioSettings.vocalRemovalModel,
                currentAudioSettings.vocalRemovalQuality,
                currentAudioSettings.vocalDeepCleanEnabled,
                currentAudioSettings.vocalPreserveBassAir,
            )
        }
        vocalProcessor2 = createVocalMixer().apply {
            updatePreferences(
                currentAudioSettings.vocalRemovalModel,
                currentAudioSettings.vocalRemovalQuality,
                currentAudioSettings.vocalDeepCleanEnabled,
                currentAudioSettings.vocalPreserveBassAir,
            )
        }
        configuredFloatOutput = enableFloat
        configuredBufferProfile = currentAudioSettings.outputBufferProfile
        player1 = createExoPlayer(monoProcessor1, eqProcessor1, vocalProcessor1, crossmixProcessor1, enableFloat)
        player1Listener = createPlayerListener(player1).also { player1.addListener(it) }
        player1.repeatMode = repeatMode
        player1.shuffleModeEnabled = shuffle
        player1.playbackParameters = parameters

        val rebuilt2 = if (old2 != null) {
            createExoPlayer(monoProcessor2, eqProcessor2, vocalProcessor2, crossmixProcessor2, enableFloat).also { p2 ->
                player2 = p2
                player2Listener = createPlayerListener(p2).also { p2.addListener(it) }
                p2.repeatMode = repeatMode
                p2.shuffleModeEnabled = shuffle
                p2.playbackParameters = parameters
            }
        } else {
            player2 = null
            player2Listener = null
            null
        }

        if (!casting) {
            activePlayer = player1
            audibleExo = player1
            shadowPlayer = rebuilt2
        } else {
            shadowPlayer = rebuilt2
        }

        if (items.isNotEmpty()) {
            val at = index.coerceIn(0, items.lastIndex)
            player1.setMediaItems(items, at, position)
            rebuilt2?.setMediaItems(items, at, 0L)
        }
        shadowQueueSyncedVersion = if (rebuilt2 != null) queueContentVersion else -1L
        preloadedPairKey = null
        preloadedIndex = C.INDEX_UNSET
        preloadingPairKey = null

        if (keepSession && !casting) {
            mediaSession?.setPlayer(player1)
            applyOutputRoute()
            if (items.isNotEmpty()) player1.prepare()
            player1.playWhenReady = playWhenReady
            syncActiveVocalTrack()
            crossmixDirector.schedule()
        } else {
            applyOutputRoute()
        }

        old1.release()
        old2?.release()
        Log.i("PlaybackManager", "Salida de audio: ${if (enableFloat) "PCM float" else "PCM 16"}")
    }

    private fun applyOutputRoute() {
        if (!::player1.isInitialized) return
        val chosen = AudioRouting.infoFor(audioManager, AudioRouting.selectedId.value)
        val preferred = chosen ?: AudioRouting.preferredUsb(audioManager).takeIf { currentAudioSettings.preferUsbDac }
        runCatching { player1.setPreferredAudioDevice(preferred) }
        player2?.let { runCatching { it.setPreferredAudioDevice(preferred) } }

        val infos = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
        val active = preferred ?: infos?.let { AudioRouting.activeOf(it, null) }
        val kind = active?.let { AudioRouting.kindOf(it.type) } ?: AudioRouting.Kind.PHONE
        val previous = AudioOutputStatus.current.value
        val settings = currentAudioSettings
        val pure = settings.pureDirectEnabled
        val automixOn = isCrossmixActive(settings)
        val crossfadeOn = !pure && (settings.crossfadeEnabled || settings.crossmixMode == CrossmixMode.MANUAL) && !automixOn
        val vocalOn = !pure && settings.vocalRemovalEnabled &&
            VocalDeviceAdvice.isDeviceCapable(context) && VocalModels.isAnyInstalled(context)
        AudioOutputStatus.publish(
            previous.copy(
                deviceId = active?.id,
                deviceName = active?.productName?.toString()?.trim().orEmpty().let { raw ->
                    if (kind == AudioRouting.Kind.PHONE || kind == AudioRouting.Kind.WIRED) "" else raw
                },
                kind = kind,
                floatActive = shouldEnableFloatOutput(),
                isUsb = kind == AudioRouting.Kind.USB,
                normalizationOn = !pure && settings.normalizationEnabled,
                equalizerOn = !pure && settings.equalizerEnabled,
                monoOn = !pure && settings.monoEnabled,
                crossfadeOn = crossfadeOn,
                automixOn = automixOn,
                vocalStudioOn = vocalOn,
                pureDirectOn = pure,
                advertisedEncodings = active?.encodings?.toList().orEmpty(),
                advertisedSampleRates = active?.sampleRates?.filter { it > 0 }?.distinct()?.sorted().orEmpty(),
                maxChannels = active?.channelCounts?.maxOrNull()?.takeIf { it > 0 },
            )
        )
    }

    private fun shouldEnableFloatOutput(): Boolean {
        val active = resolveActiveOutputDevice()
        val kind = active?.let { AudioRouting.kindOf(it.type) } ?: AudioRouting.Kind.PHONE
        val advertises = active?.encodings?.contains(AudioFormat.ENCODING_PCM_FLOAT) == true
        return AudioOutputPolicy.shouldUseFloatOutput(
            requestedMode = currentAudioSettings.outputPcmMode,
            routeKind = kind,
            advertisesPcmFloat = advertises,
        )
    }

    private fun resolveActiveOutputDevice(): AudioDeviceInfo? {
        val chosen = AudioRouting.infoFor(audioManager, AudioRouting.selectedId.value)
        val preferred = chosen ?: AudioRouting.preferredUsb(audioManager).takeIf { currentAudioSettings.preferUsbDac }
        if (preferred != null) return preferred
        val infos = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return null
        return AudioRouting.activeOf(infos, null)
    }

    private fun applyAudioEffects(player: Player) {
        if (player !is ExoPlayer) return
        val sid = player.audioSessionId
        if (sid <= 0 || sid == C.AUDIO_SESSION_ID_UNSET) return
        val effects = if (player === player1) player1Effects else player2Effects

        if (effects.lastSid != sid) {
            effects.release()
            effects.lastSid = sid
        }

        try {
            // Normalización (LoudnessEnhancer). El ecualizador de 10 bandas, Bass Boost y Stereo Width
            // ahora corren en SoundlyEqualizerProcessor (DSP interno en PCM-16 y Float-32 sin fallos).
            if (!currentAudioSettings.pureDirectEnabled &&
                currentAudioSettings.normalizationEnabled &&
                !globallyFailedEffectTypes.contains("loudness")
            ) {
                try {
                    if (effects.loudnessEnhancer == null) {
                        effects.loudnessEnhancer = LoudnessEnhancer(sid)
                    }
                    val g = when (currentAudioSettings.normalizationLevel) {
                        NormalizationLevel.LOW -> 200
                        NormalizationLevel.NORMAL -> 400
                        NormalizationLevel.HIGH -> 800
                    }
                    effects.loudnessEnhancer?.setTargetGain(g)
                    effects.loudnessEnhancer?.enabled = true
                } catch (e: Exception) {
                    Log.w("PlaybackManager", "LoudnessEnhancer no disponible en este dispositivo")
                    globallyFailedEffectTypes.add("loudness")
                }
            } else {
                effects.loudnessEnhancer?.enabled = false
            }
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error inesperado al aplicar efectos de audio", e)
        }
    }

    fun getEqualizerBandFrequencies(): List<Int> = EqLayout.BAND_FREQUENCIES_HZ.map { it.toInt() }
    fun getEqualizerBandLevelRange(): IntArray = intArrayOf(-1200, 1200)

    private fun Song.toMediaItem(isCasting: Boolean = isCastingPlayer()): MediaItem {
        val isOnlineStream = path.startsWith("http:", ignoreCase = true) || path.startsWith("https:", ignoreCase = true)
        val isContentUri = path.startsWith("content:", ignoreCase = true)
        val isFileUri = path.startsWith("file:", ignoreCase = true)
        val localFilePath = if (isFileUri) Uri.parse(path).path ?: path else path

        val mimeType: String? = if (isOnlineStream) {
            val registeredMime = StreamHeaders.mimeTypeFor(path)
            val lowerPath = path.lowercase()
            val cleanLowerPath = lowerPath.substringBefore('?')

            when {
                // Tipo MIME explícito reportado por un proveedor Hi-Res (Tidal, Qobuz, Addon HTTP)
                registeredMime != null -> when (registeredMime.lowercase()) {
                    "audio/flac", "audio/x-flac" -> MimeTypes.AUDIO_FLAC
                    "audio/mpeg", "audio/mp3" -> MimeTypes.AUDIO_MPEG
                    "audio/mp4", "audio/aac", "audio/x-m4a" -> MimeTypes.AUDIO_AAC
                    "audio/wav", "audio/x-wav" -> MimeTypes.AUDIO_WAV
                    "audio/ogg", "application/ogg" -> MimeTypes.AUDIO_OGG
                    "audio/opus", "audio/webm" -> MimeTypes.AUDIO_OPUS
                    "video/mp4" -> MimeTypes.VIDEO_MP4
                    "video/webm" -> MimeTypes.VIDEO_WEBM
                    "application/x-mpegurl", "application/vnd.apple.mpegurl" -> MimeTypes.APPLICATION_M3U8
                    "application/dash+xml" -> MimeTypes.APPLICATION_MPD
                    else -> registeredMime
                }

                // ── Streams directos del CDN de Google: siempre AAC/M4A ──────────────────────
                "googlevideo.com" in lowerPath || "videoplayback" in lowerPath -> MimeTypes.AUDIO_AAC

                // HLS / DASH / Smooth Streaming (manifiestos de streaming adaptativo)
                cleanLowerPath.endsWith(".m3u8") || ".m3u8" in lowerPath -> MimeTypes.APPLICATION_M3U8
                cleanLowerPath.endsWith(".mpd") || ".mpd" in lowerPath -> MimeTypes.APPLICATION_MPD
                cleanLowerPath.endsWith(".ism") || cleanLowerPath.endsWith(".isml") -> MimeTypes.APPLICATION_SS

                // Parámetros mime explícitos en la query string
                "mime=video/mp4" in lowerPath || "mime=video%2fmp4" in lowerPath -> MimeTypes.VIDEO_MP4
                "mime=video/webm" in lowerPath || "mime=video%2fwebm" in lowerPath -> MimeTypes.VIDEO_WEBM
                "mime=audio/flac" in lowerPath || "mime=audio%2fflac" in lowerPath -> MimeTypes.AUDIO_FLAC
                "mime=audio/mp4" in lowerPath || "mime=audio%2fmp4" in lowerPath -> MimeTypes.AUDIO_AAC
                "mime=audio/webm" in lowerPath || "mime=audio%2fwebm" in lowerPath -> MimeTypes.AUDIO_OPUS
                "mime=audio/ogg" in lowerPath || "mime=audio%2fogg" in lowerPath -> MimeTypes.AUDIO_OGG

                // ── Páginas HTML de YouTube: NO reproducibles por ExoPlayer directamente ──
                "youtube.com/watch" in lowerPath || "youtu.be/" in lowerPath -> MimeTypes.AUDIO_AAC

                // Extensiones de archivo conocidas (evaluadas sobre el path sin query string)
                cleanLowerPath.endsWith(".mp4") || cleanLowerPath.endsWith(".m4v") -> MimeTypes.VIDEO_MP4
                cleanLowerPath.endsWith(".webm") -> MimeTypes.VIDEO_WEBM
                cleanLowerPath.endsWith(".flac") -> MimeTypes.AUDIO_FLAC
                cleanLowerPath.endsWith(".wav") -> MimeTypes.AUDIO_WAV
                cleanLowerPath.endsWith(".mp3") -> MimeTypes.AUDIO_MPEG
                cleanLowerPath.endsWith(".m4a") || cleanLowerPath.endsWith(".aac") -> MimeTypes.AUDIO_AAC
                cleanLowerPath.endsWith(".opus") -> MimeTypes.AUDIO_OPUS
                cleanLowerPath.endsWith(".ogg") -> MimeTypes.AUDIO_OGG

                // Para URLs HTTP sin extensión (p. ej. CDNs firmados de Qobuz/Tidal/Addons),
                // dejar null permite a DefaultExtractorsFactory detectar fLaC / ID3 / ftyp por cabecera.
                else -> if (isCasting) MimeTypes.AUDIO_MPEG else null
            }
        } else if (isCasting) {
            LocalAudioServer.mimeTypeForPath(localFilePath)
        } else {
            null
        }

        val uri: Uri = when {
            isOnlineStream && isCasting -> {
                val lowerPath = path.lowercase()
                val needsProxy = "googlevideo.com" in lowerPath ||
                    "videoplayback" in lowerPath ||
                    StreamHeaders.clientFor(path) != null
                if (needsProxy) {
                    ensureAudioServerStarted()
                    val proxyMime = mimeType ?: MimeTypes.AUDIO_MPEG
                    Uri.parse(audioServer.getProxyUrl(path, proxyMime) ?: path)
                } else {
                    Uri.parse(path)
                }
            }
            isOnlineStream -> Uri.parse(path)
            isContentUri && isCasting -> {
                ensureAudioServerStarted()
                val parsed = Uri.parse(path)
                Uri.parse(audioServer.getContentUrl(parsed, mimeType) ?: path)
            }
            isContentUri -> Uri.parse(path)
            isCasting -> {
                ensureAudioServerStarted()
                Uri.parse(audioServer.getStreamUrl(localFilePath) ?: Uri.fromFile(File(localFilePath)).toString())
            }
            isFileUri -> Uri.parse(path)
            else -> Uri.fromFile(File(path))
        }

        val rawArtUri = if (!thumbnailUrl.isNullOrBlank()) {
            Uri.parse(thumbnailUrl)
        } else {
            repository.getAlbumArtUri(albumId)
        }
        val artUri = if (isCasting && rawArtUri != null) {
            val scheme = rawArtUri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") {
                rawArtUri
            } else {
                ensureAudioServerStarted()
                audioServer.getArtworkUrl(rawArtUri)?.let { Uri.parse(it) } ?: rawArtUri
            }
        } else {
            rawArtUri
        }

        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artUri)
            .build()

        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaId(id.toString())
            .setMediaMetadata(meta)

        if (mimeType != null) {
            builder.setMimeType(mimeType)
        }

        return builder.build()
    }

    private data class PositionSaveSnapshot(
        val id: Long,
        val posMs: Long,
        val durMs: Long,
        val shuffle: Boolean,
        val repeat: Int,
        val autoplay: Boolean,
    )

    private fun capturePositionSnapshotOnPlaybackThread(): PositionSaveSnapshot? {
        if (!hasInitializedQueue || playlist.isEmpty() || !::player1.isInitialized) return null
        val curId = activePlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: currentSong()?.id ?: return null
        val rawPos = activePlayer.currentPosition.coerceAtLeast(0L)
        val rawDur = if (activePlayer.duration != C.TIME_UNSET) activePlayer.duration else 0L
        val posMs = resolveEffectivePositionMs(curId, rawPos)
        val durMs = resolveEffectiveDurationMs(curId, rawDur)
        return PositionSaveSnapshot(
            id = curId,
            posMs = posMs,
            durMs = durMs,
            shuffle = activePlayer.shuffleModeEnabled,
            repeat = activePlayer.repeatMode,
            autoplay = autoplayEnabled,
        )
    }

    private fun persistQueueAndState(q: List<Song>, id: Long, pos: Long, s: Boolean, r: Int) {
        val snapshot = q.toList()
        if (snapshot.isEmpty()) return
        val tiers = tiersSnapshot().toList()
        val rawDur = if (::player1.isInitialized && activePlayer.duration != C.TIME_UNSET) activePlayer.duration else 0L
        val durMs = resolveEffectiveDurationMs(id, rawDur)
        val clampedPos = pos.coerceAtLeast(0L)
        val curIdx = snapshot.indexOfFirst { it.id == id }.coerceAtLeast(0)
        val entries = queueController.buildPersistedSongEntries(snapshot, id, durMs, currentTrackVideoId)
        statePersistence.saveFullQueueAndPosition(
            entries = entries,
            tiers = tiers,
            currentId = id,
            currentIndex = curIdx,
            posMs = clampedPos,
            durMs = durMs,
            shuffle = s,
            repeat = r,
            autoplay = autoplayEnabled,
            sourceTitle = queueSourceTitle,
        )
    }

    private fun persistCurrentQueueAndState() {
        val id = activePlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: currentSong()?.id ?: return
        val pos = resolveEffectivePositionMs(id, activePlayer.currentPosition.coerceAtLeast(0L))
        persistQueueAndState(playlist, id, pos, activePlayer.shuffleModeEnabled, activePlayer.repeatMode)
    }

    /**
     * Persistencia liviana: guarda pista actual, segundo exacto, duración, shuffle y repeat sin
     * re-serializar la cola entera en cada tic.
     */
    private fun persistCurrentPosition() {
        val snapshot = capturePositionSnapshotOnPlaybackThread() ?: return
        if (statePersistence.currentSnapshot() == null) {
            persistCurrentQueueAndState()
            return
        }
        statePersistence.updatePositionOnly(
            currentId = snapshot.id,
            posMs = snapshot.posMs,
            durMs = snapshot.durMs,
            shuffle = snapshot.shuffle,
            repeat = snapshot.repeat,
            autoplay = snapshot.autoplay,
        )
    }

    fun persistStateNow(blocking: Boolean = false) {
        if (!blocking && Looper.myLooper() == playbackLooper) {
            persistCurrentPosition()
            return
        }
        // Snapshot atómico en memoria + persistencia acotada (síncrona si blocking = true).
        if (statePersistence.currentSnapshot() != null) {
            if (blocking) {
                statePersistence.flushBlocking(livePosMs = positionNowMs())
            } else {
                statePersistence.flushAsync(livePosMs = positionNowMs())
            }
        } else {
            dispatchToActivePlayer { persistCurrentQueueAndState() }
        }
    }

    private fun clearPersistedPlaybackState() {
        statePersistence.clearAll()
    }

    private fun maybePersistProgress() {
        val now = System.currentTimeMillis()
        if (now - lastPersistWallTimeMs >= 5_000L) {
            persistCurrentPosition()
            lastPersistWallTimeMs = now
        }
    }

    private suspend fun restorePersistedPlaybackStateV2() {
        if (hasInitializedQueue || restoredQueue || restoreAttemptStarted) return
        restoreAttemptStarted = true
        val restored = statePersistence.loadRestoredSnapshot { cloudVideoId(it) } ?: return
        if (hasInitializedQueue || restoredQueue) return
        applyRestoredSnapshot(restored)
    }

    private suspend fun restoreSavedQueue(songs: List<Song>) {
        if (hasInitializedQueue || restoredQueue) return
        val restored = statePersistence.loadLegacyQueueFromIds(songs) ?: return
        if (hasInitializedQueue || restoredQueue) return
        applyRestoredSnapshot(restored)
    }

    private suspend fun applyRestoredSnapshot(restored: RestoredPlaybackSnapshot) {
        if (hasInitializedQueue || restoredQueue || restored.songs.isEmpty()) return

        val startSong = restored.songs[restored.startIndex]
        val isStartCloud = startSong.needsCloudResolution() || startSong.path.startsWith("http", ignoreCase = true)
        val normalizedStartSong = if (isStartCloud) {
            val vid = restored.videoIds.getOrNull(restored.startIndex) ?: cloudVideoId(startSong)
            if (!vid.isNullOrBlank()) startSong.copy(path = "https://www.youtube.com/watch?v=$vid") else startSong
        } else {
            startSong
        }
        val finalSongs = if (normalizedStartSong === startSong) {
            restored.songs
        } else {
            restored.songs.toMutableList().apply { set(restored.startIndex, normalizedStartSong) }
        }
        val items = withContext(Dispatchers.Default) {
            finalSongs.map { it.toMediaItem(isCasting = false) }
        }
        if (hasInitializedQueue || restoredQueue) return

        val seedEntries = queueController.buildPersistedSongEntries(
            songs = finalSongs,
            activeId = normalizedStartSong.id,
            activeDurMs = restored.startDurationMs,
            currentTrackVideoId = restored.videoIds.getOrNull(restored.startIndex),
        )
        statePersistence.seedInMemorySnapshot(
            entries = seedEntries,
            tiers = restored.tiers,
            currentId = normalizedStartSong.id,
            currentIndex = restored.startIndex,
            posMs = restored.startPositionMs,
            durMs = restored.startDurationMs,
            shuffle = restored.shuffle,
            repeat = restored.repeat,
            autoplay = restored.autoplayEnabled,
            sourceTitle = restored.sourceTitle,
        )

        isRestoringQueue = true
        try {
            setQueue(finalSongs, restored.tiers)
            queueSourceTitle = restored.sourceTitle
            autoplayEnabled = restored.autoplayEnabled
            hasInitializedQueue = true
            restoredQueue = true
            pendingRestoreSongId = normalizedStartSong.id
            pendingRestorePositionMs = restored.startPositionMs
            pendingRestoreDurationMs = restored.startDurationMs
            pendingCloudResolutionOnPlay = isStartCloud

            activePlayer.playWhenReady = false
            activePlayer.setMediaItems(
                items,
                restored.startIndex,
                if (isStartCloud) 0L else restored.startPositionMs,
            )
            activePlayer.shuffleModeEnabled = restored.shuffle
            activePlayer.repeatMode = restored.repeat
            shadowPlayer?.let { shadow ->
                shadow.setMediaItems(items, restored.startIndex, 0L)
                shadow.shuffleModeEnabled = restored.shuffle
                shadow.repeatMode = restored.repeat
                shadowQueueSyncedVersion = queueContentVersion
            }
            if (!isStartCloud) {
                activePlayer.prepare()
            }
            syncActiveVocalTrack()
            updatePositionAnchor(
                posMs = restored.startPositionMs,
                isPlaying = false,
                speed = 1f,
            )
            updateMetadata(isTrackTransition = false)
        } finally {
            isRestoringQueue = false
        }
    }

    private fun fetchArtistInfoForCurrent(m: MediaMetadata) {
        val name = m.artist?.toString().orEmpty()
        if (name.isBlank() || name == lastArtistRequestKey) return
        lastArtistRequestKey = name; artistJob?.cancel()
        artistJob = scope.launch(activePlayerDispatcher) {
            val artistNames = com.soundly.data.model.splitArtistNames(name)
            val cachedResults = artistNames.map { artistRepository.getCachedArtistInfo(it) }
            val allCached = cachedResults.all { it.first }

            val results = if (allCached) {
                cachedResults.map { it.second }
            } else {
                updateUiState {
                    it.copy(
                        artistInfo = it.artistInfo.copy(isLoading = true),
                        artistsInfo = emptyList()
                    )
                }
                // Breve margen para que el arranque del búfer de audio tenga prioridad de red y
                // para cancelar si el usuario salta de pista rápidamente.
                delay(400L)
                withContext(Dispatchers.IO) {
                    artistNames.mapIndexed { index, artistName ->
                        val (hit, cached) = cachedResults[index]
                        if (hit) {
                            CompletableDeferred(cached)
                        } else {
                            async {
                                try {
                                    artistRepository.getArtistInfo(artistName)
                                } catch (c: CancellationException) {
                                    throw c
                                } catch (e: Exception) {
                                    null
                                }
                            }
                        }
                    }.awaitAll()
                }
            }

            val artistStates = artistNames.mapIndexed { index, artistName ->
                val info = results[index]
                if (info != null) {
                    ArtistUiState(
                        name = info.name,
                        description = info.bio.ifBlank { "Sin biografía disponible" },
                        imageUrl = info.imageUrl ?: "",
                        isLoading = false
                    )
                } else {
                    ArtistUiState(
                        name = artistName,
                        description = "Sin biografía disponible",
                        imageUrl = "",
                        isLoading = false
                    )
                }
            }

            updateUiState {
                it.copy(
                    artistInfo = artistStates.firstOrNull() ?: ArtistUiState(error = "Sin información"),
                    artistsInfo = artistStates
                )
            }
        }
    }

    private fun fetchLyricsForCurrent(m: MediaMetadata) {
        val t = m.title?.toString().orEmpty(); val a = m.artist?.toString().orEmpty()
        if (t.isBlank() && a.isBlank()) return
        val song = currentSong()
        val isRemoteOrContent = song?.path?.let {
            it.startsWith("http:", ignoreCase = true) ||
                it.startsWith("https:", ignoreCase = true) ||
                it.startsWith("content:", ignoreCase = true)
        } == true
        val file = if (!isRemoteOrContent) song?.path?.takeIf { it.isNotBlank() }?.let { File(it) } else null
        val key = "${t}|${a}|${file?.absolutePath ?: song?.id}"
        if (key == lastLyricsRequestKey) return
        lastLyricsRequestKey = key; lyricsJob?.cancel()
        val albumTitle = m.albumTitle?.toString()
        val durationSnapshot = activePlayer.duration
        lyricsJob = scope.launch(activePlayerDispatcher) {
            updateUiState { it.copy(lyrics = it.lyrics.copy(isLoading = true)) }
            // Si es un stream online que aún está descargando su primer segmento de audio,
            // ceder 250ms para que las ~10 consultas de letras no compitan por el primer búfer.
            if (isRemoteOrContent && activePlayer.playbackState == Player.STATE_BUFFERING) {
                delay(250L)
            }
            val dur = activePlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: durationSnapshot
            val videoIdSnapshot = currentTrackVideoId
            val loadedLyrics = withContext(Dispatchers.IO) {
                val videoId = videoIdSnapshot ?: song?.id?.let { id ->
                    runCatching { cloudRepository.findVideoIdByHash(id) }.getOrNull()
                }
                val sources = runCatching { userSettingsRepository.lyricsSourcesEnabledFlow.first() }.getOrNull()
                val order = runCatching { userSettingsRepository.lyricsSourceOrderFlow.first() }.getOrNull()
                lyricsRepository.loadLyrics(
                    file, null, t, a, albumTitle, dur,
                    videoId = videoId,
                    sources = sources,
                    order = order,
                )
            }
            updateUiState { it.copy(lyrics = loadedLyrics.copy(isLoading = false)) }
        }
    }

    private fun syncFavoriteState() {
        val id = activePlayer.currentMediaItem?.mediaId?.toLongOrNull()
        updateUiState { it.copy(isCurrentSongFavorite = id != null && id in favoriteSongIds) }
        updateCustomLayout()
    }

    private fun currentSong(): Song? =
        queueController.currentSong(
            mediaIdStr = activePlayer.currentMediaItem?.mediaId,
            index = activePlayer.currentMediaItemIndex,
        )

    fun stopPlayback() {
        dispatchToActivePlayer {
            playJob?.cancel()
            resumeJob?.cancel()
            queuePrefetchJob?.cancel()
            artworkCoordinator.cancelAll()
            clearPendingRestoreState()
            clearPersistedPlaybackState()
            hasInitializedQueue = false
            restoredQueue = false
            val finalPosSec = maxOf(lastTrackedPositionSec, (activePlayer.currentPosition / 1000L).coerceAtLeast(0L))
            cloudRepository.onPlaybackFinished(finalPosSec)
            lastTrackedPositionSec = 0L
            currentTrackVideoId = null
            currentTrackMediaId = null
            lastRecordedPlayKey = null
            crossmixDirector.onItemChanged()
            stopCrossfade(jumpToFinish = true)
            activePlayer.pause()
            activePlayer.stop()
            activePlayer.clearMediaItems()
            shadowPlayer?.stop()
            lastSyncedVocalMediaId = null
            resetVocalToActive()
            abandonAudioFocus()
            setQueue(emptyList())
            context.stopService(Intent(context, PlaybackService::class.java))
            // Reset UI state + derived flows completely; el temporizador sigue corriendo si lo había.
            publishUiState(
                PlayerUiState(
                    sleepTimerEndsAtMs = sleepTimerEndsAtMs,
                    sleepTimerDurationMs = sleepTimerDurationMs,
                )
            )
        }
    }

    fun onServiceDestroyed() {
        if (!serviceDestroyInProgress.compareAndSet(false, true)) return
        try {
            persistStateNow(blocking = false)
            cloudRepository.onPlaybackFinished(lastTrackedPositionSec)
            lastTrackedPositionSec = 0L
            isSessionWarm = false
            hasRequestedServiceStart = false
            // Evita retener una referencia al Service después de que fue destruido.
            notificationUpdateListener = null
            sessionRemovingListener = null
            sessionAddedListener = null
            unregisterCastListener()
            val oldSession = mediaSession
            mediaSession = null
            if (oldSession != null) {
                val looper = oldSession.player.applicationLooper
                Handler(looper).post { runCatching { oldSession.release() } }
            }
            scope.launch { unregisterOutputWatcher() }
        } finally {
            serviceDestroyInProgress.set(false)
        }
    }

    fun handleTaskRemoved(service: PlaybackService) {
        persistStateNow(blocking = true)
        if (_uiState.value.isPlaying) {
            return
        }
        dispatchToActivePlayer {
            activePlayer.pause()
        }
        service.stopSelf()
    }

    fun scheduleSleepTimer(durationMs: Long) {
        dispatchToActivePlayer {
            sleepTimerJob?.cancel()
            if (durationMs <= 0) {
                clearSleepTimer()
                return@dispatchToActivePlayer
            }
            val endsAtMs = android.os.SystemClock.elapsedRealtime() + durationMs
            sleepTimerEndsAtMs = endsAtMs
            sleepTimerDurationMs = durationMs
            // Cada pantalla calcula su cuenta atrás a partir de `sleepTimerEndsAtMs`; aquí solo se
            // espera, sin tocar el estado de reproducción cada segundo.
            sleepTimerJob = scope.launch(activePlayerDispatcher) {
                while (true) {
                    val remainingMs = endsAtMs - android.os.SystemClock.elapsedRealtime()
                    if (remainingMs <= 0L) break
                    delay(remainingMs.coerceAtMost(SLEEP_TIMER_RECHECK_MS))
                }
                activePlayer.pause()
                persistCurrentPosition()
                context.stopService(Intent(context, PlaybackService::class.java))
                clearSleepTimer()
            }
            pushPlaybackState()
        }
    }

    fun cancelSleepTimer() {
        dispatchToActivePlayer {
            sleepTimerJob?.cancel()
            clearSleepTimer()
        }
    }

    private fun clearSleepTimer() {
        sleepTimerEndsAtMs = null
        sleepTimerDurationMs = 0L
        pushPlaybackState()
    }

    fun release() {
        val oldSession = mediaSession
        mediaSession = null
        if (oldSession != null) {
            val looper = oldSession.player.applicationLooper
            Handler(looper).post { runCatching { oldSession.release() } }
        }
        playbackHandler.post {
            unregisterOutputWatcher()
            outputReconfigureJob?.cancel()
            playJob?.cancel()
            queuePrefetchJob?.cancel()
            artworkCoordinator.cancelAll()
            if (::player1.isInitialized) crossmixDirector.release()
            crossmixAnalyses.release()
            VocalModels.removeOnChangedListener(vocalModelsChangedListener)
            vocalProcessor1.setLevel(1f)
            vocalProcessor2.setLevel(1f)
            vocalProcessor1.releaseResources()
            vocalProcessor2.releaseResources()
            scope.cancel()
            stopAudioServerIfRunning()
            player1Effects.release()
            player2Effects.release()
            if (::player1.isInitialized) player1.release()
            player2?.release()
            playbackThread.quitSafely()
        }
    }

    /**
     * Cambia a `CastPlayer` (que requiere Main Looper) recreando `MediaSession` en Main
     * porque Media3 exige que `MediaSession.setPlayer()` conserve el mismo `applicationLooper`.
     */
    private fun switchToCastPlayer() {
        scope.launch(playbackDispatcher) {
            castSwitchMutex.withLock {
                if (castingActive) return@withLock
                ensurePlayerInitialized()
                val oldProgress = progressJob
                progressJob = null
                oldProgress?.cancel()
                oldProgress?.join()
                val oldExposure = exposureJob
                exposureJob = null
                oldExposure?.cancel()
                oldExposure?.join()
                castVideoUpgradeJob?.cancel()
                castVideoPrefetchJob?.cancel()
                castVideoUpgradedKey = null
                castingVideoActive = false

                crossmixDirector.onItemChanged()
                stopCrossfade(jumpToFinish = true)
                shadowPlayer?.stop()
                shadowQueueSyncedVersion = -1L

                val playWhenReady = activePlayer.playWhenReady
                val currentMediaItemIndex = activePlayer.currentMediaItemIndex.coerceAtLeast(0)
                val currentPosition = activePlayer.currentPosition.coerceAtLeast(0L)
                val playlistSnapshot = playlist
                activePlayer.stop()

                val oldSession = mediaSession
                mediaSession = null
                if (oldSession != null) {
                    notifySessionRemoved(oldSession)
                    runCatching { oldSession.release() }
                }

                // Construye los MediaItems de Cast en IO para evitar I/O de disco (canonicalFile) en Main.
                ensureAudioServerStarted()
                val items = withContext(Dispatchers.IO) {
                    playlistSnapshot.map { it.toMediaItem(isCasting = true) }
                }

                withContext(Dispatchers.Main) {
                    val cast = getOrCreateCastPlayer()
                    activePlayer = cast
                    audibleExo = null
                    castingActive = true

                    if (items.isNotEmpty()) {
                        val safeIdx = currentMediaItemIndex.coerceIn(0, items.lastIndex)
                        castingVideoActive = items[safeIdx].localConfiguration?.mimeType
                            ?.startsWith("video/", ignoreCase = true) == true
                        cast.setMediaItems(items, safeIdx, currentPosition)
                    }
                    cast.playWhenReady = playWhenReady
                    cast.prepare()

                    if (oldSession != null || isSessionWarm) {
                        ensureSessionInternal(context)
                        mediaSession?.let(::notifySessionAdded)
                    }
                    syncActiveVocalTrack()
                    updateMetadata(isTrackTransition = false)
                    pushPlaybackState()
                    handleProgressTicker()
                    maybeUpgradeCastItemToVideo()
                }
            }
        }
    }

    /**
     * Si el modo Cast Video está activo y la pista actual tiene videoclip multiplexado (MP4 H.264+AAC),
     * actualiza el MediaItem en Chromecast conservando la posición exacta y precarga el siguiente.
     */
    private fun maybeUpgradeCastItemToVideo() {
        if (!isCastingPlayer() || !castVideoEnabled) return
        val index = activePlayer.currentMediaItemIndex
        val song = playlist.getOrNull(index) ?: return
        if (LocalAudioServer.isVideoPath(song.path)) {
            castingVideoActive = true
            pushPlaybackState()
            prefetchNextCastVideo()
            return
        }
        val key = "${song.id}@$index"
        if (castVideoUpgradedKey == key && castingVideoActive) {
            prefetchNextCastVideo()
            return
        }
        castVideoUpgradeJob?.cancel()
        castVideoUpgradeJob = scope.launch(Dispatchers.IO) {
            val videoId = cloudVideoId(song)
            val stream = runCatching {
                cloudRepository.resolveCastVideo(
                    videoId = videoId,
                    title = song.title,
                    artist = song.artist,
                )
            }.getOrNull() ?: return@launch

            ensureAudioServerStarted()
            val videoItem = buildCastVideoMediaItem(song, stream.url, stream.mimeType)
            withContext(Dispatchers.Main) {
                if (!isCastingPlayer() || !castVideoEnabled) return@withContext
                if (activePlayer.currentMediaItemIndex != index) return@withContext
                if (playlist.getOrNull(index)?.id != song.id) return@withContext
                castVideoUpgradedKey = key
                castingVideoActive = true
                replaceMediaItemOnActivePlayer(index, videoItem)
                pushPlaybackState()
                prefetchNextCastVideo()
            }
        }
    }

    private fun prefetchNextCastVideo() {
        if (!isCastingPlayer() || !castVideoEnabled) return
        val nextIndex = activePlayer.nextMediaItemIndex
        val nextSong = if (nextIndex != C.INDEX_UNSET) playlist.getOrNull(nextIndex) else null
        if (nextSong == null || LocalAudioServer.isVideoPath(nextSong.path)) return
        castVideoPrefetchJob?.cancel()
        castVideoPrefetchJob = scope.launch(Dispatchers.IO) {
            delay(1_200)
            runCatching {
                cloudRepository.resolveCastVideo(
                    videoId = cloudVideoId(nextSong),
                    title = nextSong.title,
                    artist = nextSong.artist,
                )
            }
        }
    }

    private fun buildCastVideoMediaItem(song: Song, videoUrl: String, mimeType: String): MediaItem {
        val proxiedUrl = audioServer.getProxyUrl(videoUrl, mimeType) ?: videoUrl
        val rawArtUri = if (!song.thumbnailUrl.isNullOrBlank()) {
            Uri.parse(song.thumbnailUrl)
        } else {
            repository.getAlbumArtUri(song.albumId)
        }
        val artUri = if (rawArtUri != null) {
            val scheme = rawArtUri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") rawArtUri
            else audioServer.getArtworkUrl(rawArtUri)?.let { Uri.parse(it) } ?: rawArtUri
        } else null

        val meta = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setArtworkUri(artUri)
            .build()

        return MediaItem.Builder()
            .setUri(Uri.parse(proxiedUrl))
            .setMediaId(song.id.toString())
            .setMimeType(mimeType)
            .setMediaMetadata(meta)
            .build()
    }

    /**
     * Vuelve desde `CastPlayer` (Main Looper) al `ExoPlayer` local (`SoundlyPlayback` Looper),
     * recreando `MediaSession` en `playbackLooper`.
     */
    private fun switchToLocalPlayer() {
        scope.launch(Dispatchers.Main) {
            castSwitchMutex.withLock {
                if (!castingActive) return@withLock
                val oldProgress = progressJob
                progressJob = null
                oldProgress?.cancel()
                oldProgress?.join()
                val oldExposure = exposureJob
                exposureJob = null
                oldExposure?.cancel()
                oldExposure?.join()
                castVideoUpgradeJob?.cancel()
                castVideoPrefetchJob?.cancel()
                castVideoUpgradedKey = null
                castingVideoActive = false

                val playWhenReady = activePlayer.playWhenReady
                val currentMediaItemIndex = activePlayer.currentMediaItemIndex.coerceAtLeast(0)
                val currentPosition = activePlayer.currentPosition.coerceAtLeast(0L)
                activePlayer.stop()

                val oldSession = mediaSession
                mediaSession = null
                if (oldSession != null) {
                    notifySessionRemoved(oldSession)
                    runCatching { oldSession.release() }
                }

                withContext(playbackDispatcher) {
                    ensurePlayerInitialized()
                    castingActive = false
                    activePlayer = player1
                    audibleExo = player1

                    val localItems = playlist.map { it.toMediaItem(isCasting = false) }
                    if (localItems.isNotEmpty()) {
                        val idx = currentMediaItemIndex.coerceIn(0, localItems.lastIndex)
                        player1.setMediaItems(localItems, idx, currentPosition)
                    }
                    player1.playWhenReady = playWhenReady
                    player1.prepare()

                    if (oldSession != null || isSessionWarm) {
                        ensureSessionInternal(context)
                        mediaSession?.let(::notifySessionAdded)
                    }
                    syncActiveVocalTrack()
                    updateMetadata(isTrackTransition = false)
                    pushPlaybackState()
                    handleProgressTicker()
                    withCrossmixDirector { it.schedule() }
                }
            }
        }
    }

    private fun ensureServiceRunning() {
        if (!hasRequestedServiceStart) {
            hasRequestedServiceStart = true
            try {
                val intent = Intent(context, PlaybackService::class.java)

                // IMPORTANTE: En Android 14+ (API 34), llamar a startForegroundService desde el background
                // dispara ForegroundServiceStartNotAllowedException si no se cumplen requisitos estrictos.
                // MediaSessionService está diseñado para manejarse como un servicio normal que promociona a 
                // foreground cuando empieza la reproducción (onUpdateNotification). 
                // Usamos startService para evitar el crash inmediato.
                context.startService(intent)

                Log.d("PlaybackManager", "Started PlaybackService with startService")
            } catch (e: Exception) {
                Log.e("PlaybackManager", "Failed to start service", e)
                hasRequestedServiceStart = false

                // Reintentar después de un breve delay
                scope.launch {
                    delay(1000)
                    hasRequestedServiceStart = false
                }
            }
        }
    }
    private fun normalizeRepeatForManualAction() { if (activePlayer.repeatMode == Player.REPEAT_MODE_ONE) { activePlayer.repeatMode = Player.REPEAT_MODE_ALL; pushPlaybackState() } }
    private fun createChannel(ctx: Context) { val m = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager; if (m.getNotificationChannel(CHANNEL_ID) == null) m.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Reproducción", NotificationManager.IMPORTANCE_LOW)) }

    companion object {
        private const val CHANNEL_ID = "soundly_playback"
        private const val NOTIFICATION_ID = 33
        private const val KEY_CAST_VIDEO_ENABLED = "cast_video_enabled"
        private const val MAX_CONSECUTIVE_PLAYER_ERRORS = 3
        private const val VIDEO_SYNC_ITEM_TRIES = 30
        private const val DUCK_STEPS = 14
        private const val DUCK_STEP_MS = 30L
        private val PLACEHOLDER_ALBUMS = setOf(
            "cloud", "unknown", "<unknown>", "unknown album", "desconocido", "single", "singles"
        )
    }
}
