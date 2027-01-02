package com.soundly.player

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import com.soundly.R
import com.soundly.ai.director.SoundlyDirector
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

@UnstableApi
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var playbackManager: PlaybackManager

    /** Solo se crea si la cola que se recupera es del modo Dirigir. */
    @Inject
    lateinit var director: dagger.Lazy<SoundlyDirector>

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    companion object {
        private const val NOTIFICATION_ID = 33
        private const val CHANNEL_ID = "soundly_playback"
        private const val TAG = "PlaybackService"

        /** Crear la sesión en frío tarda una fracción de esto; es el tope, para no dejar parado el hilo principal. */
        private const val SESSION_WAIT_MS = 1_500L
    }

    private data class NotificationKey(
        val title: String,
        val artist: String,
        val isPlaying: Boolean,
        val isFavorite: Boolean,
        val isShuffleOn: Boolean,
        val artworkIdentityHash: Int,
        val artworkGenerationId: Int,
        val artworkWidth: Int,
        val artworkHeight: Int,
        val foreground: Boolean,
    )

    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    private val fallbackArtworkBitmap: Bitmap by lazy {
        val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
        BitmapFactory.decodeResource(resources, R.drawable.carga, opts)
            ?: BitmapFactory.decodeResource(resources, R.drawable.carga)
    }
    private val pendingIntents = ConcurrentHashMap<String, PendingIntent>(6)
    private val notificationLock = Any()
    private var lastNotificationKey: NotificationKey? = null
    private var lastArtworkRef: WeakReference<Bitmap>? = null

    /**
     * Avisar al sistema copia la carátula y espera su respuesta. En el hilo de interfaz eso retrasaba los
     * fotogramas de cada cambio de canción, así que las actualizaciones normales salen de aquí, en orden.
     */
    private val notifyExecutor = Executors.newSingleThreadExecutor()

    /** Crece con cada notificación y al destruir el servicio: una atrasada se descarta en vez de pisar a la nueva. */
    private val notificationTurn = AtomicInteger()

    /** Mientras se envía una, ni empieza otra ni termina de destruirse el servicio. */
    private val notifyLock = Any()

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate called")

        try {
            // 1. Crear el canal de notificación
            createNotificationChannel()
            Log.d(TAG, "Notification channel created")

            // 2. Ya NO llamamos a startForeground() aquí.
            // Deja que MediaSessionService lo maneje automáticamente a través de onUpdateNotification.
            // Esto evita el ForegroundServiceStartNotAllowedException en Android 14+.
            Log.d(TAG, "Skipping manual startForeground in onCreate")

            // 3. Registrar listeners antes de ensureSession para no perder el callback asíncrono
            playbackManager.notificationUpdateListener = { updateMediaStyleNotification() }
            playbackManager.sessionRemovingListener = { old -> runCatching { removeSession(old) } }
            playbackManager.sessionAddedListener = { added ->
                runCatching {
                    if (!sessions.contains(added)) {
                        addSession(added)
                    }
                    if (playbackManager.uiState.value.isPlaying) {
                        onUpdateNotification(added, startInForegroundRequired = true)
                    } else {
                        updateMediaStyleNotification()
                    }
                }
            }
            // 4. Crear la MediaSession sin bloquear el hilo Main
            playbackManager.ensureSession(this)
            val session = playbackManager.mediaSession
            if (session != null && !sessions.contains(session)) {
                addSession(session)
                Log.d(TAG, "Session added to MediaSessionService synchronously")
            } else if (session == null) {
                Log.d(TAG, "MediaSession creation scheduled asynchronously; will add via sessionAddedListener")
            }

            // 5. Darle a PlaybackManager una forma de pedirle al servicio que refresque
            // la notificación cuando cambian cosas que NO son eventos nativos del Player
            // (por ejemplo, marcar/desmarcar favorito) y de intercambiar la sesión al cambiar
            // entre ExoPlayer (SoundlyPlayback) y CastPlayer (Main).
            Log.d(TAG, "Callbacks wired cleanly")

            scope.launch {
                playbackManager.uiState.first { it.queueSourceTitle == SoundlyDirector.SOURCE }
                director.get()
            }

            Log.d(TAG, "onCreate completed")

        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate", e)
            throw e
        }
    }

    fun updateMediaStyleNotification() {
        val session = playbackManager.mediaSession ?: return
        onUpdateNotification(session, false)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_playback_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_playback_desc)
            setShowBadge(false)
        }

        notificationManager.createNotificationChannel(channel)
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        try {
            // Construir la notificación con MediaStyle moderno de Media3
            // Usamos uiState del PlaybackManager porque es mucho más estable durante transiciones (crossfade)
            val uiState = playbackManager.uiState.value
            val isFavorite = uiState.isCurrentSongFavorite
            val isShuffleOn = uiState.isShuffleEnabled
            val isPlaying = uiState.isPlaying
            val title = uiState.title.ifBlank { getString(R.string.app_name) }
            val artist = uiState.artist.ifBlank { getString(R.string.unknown_artist) }
            val artwork = uiState.artworkBitmap

            val key = NotificationKey(
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                isFavorite = isFavorite,
                isShuffleOn = isShuffleOn,
                artworkIdentityHash = artwork?.let { System.identityHashCode(it) } ?: 0,
                artworkGenerationId = artwork?.generationId ?: 0,
                artworkWidth = artwork?.width ?: 0,
                artworkHeight = artwork?.height ?: 0,
                foreground = startInForegroundRequired,
            )
            synchronized(notificationLock) {
                val previousKey = lastNotificationKey
                val sameArtwork = if (artwork == null) {
                    previousKey?.artworkIdentityHash == 0
                } else {
                    lastArtworkRef?.get() === artwork && previousKey?.artworkGenerationId == artwork.generationId
                }
                if (!startInForegroundRequired && key == previousKey && sameArtwork) {
                    return
                }
                lastNotificationKey = key
                lastArtworkRef = artwork?.let { WeakReference(it) }
            }

            // Orden de acciones: 0=Like, 1=Previous, 2=Play/Pause, 3=Next, 4=Shuffle
            val contentIntent = session.sessionActivity
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.mono_soundly_logo) // Logo directo para evitar el padding excesivo de los adaptive icons
                .setContentTitle(title)
                .setContentText(artist)
                .setContentIntent(contentIntent)
                .setLargeIcon(artwork ?: fallbackArtworkBitmap)
                .setStyle(
                    MediaStyleNotificationHelper.MediaStyle(session)
                        .setShowActionsInCompactView(1, 2, 3) // Previous, Play/Pause, Next
                )
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setOngoing(isPlaying) // Solo ongoing si está reproduciendo para permitir quitarla si se pausa
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addAction(
                    NotificationCompat.Action(
                        if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border,
                        getString(
                            if (isFavorite) R.string.notification_action_unlike else R.string.notification_action_like
                        ),
                        createPendingIntent("LIKE")
                    )
                )
                .addAction(
                    NotificationCompat.Action(
                        android.R.drawable.ic_media_previous,
                        getString(R.string.cd_previous),
                        createPendingIntent("PREVIOUS")
                    )
                )
                .addAction(
                    if (isPlaying) {
                        NotificationCompat.Action(
                            android.R.drawable.ic_media_pause,
                            getString(R.string.cd_pause),
                            createPendingIntent("PAUSE")
                        )
                    } else {
                        NotificationCompat.Action(
                            android.R.drawable.ic_media_play,
                            getString(R.string.cd_play),
                            createPendingIntent("PLAY")
                        )
                    }
                )
                .addAction(
                    NotificationCompat.Action(
                        android.R.drawable.ic_media_next,
                        getString(R.string.cd_next),
                        createPendingIntent("NEXT")
                    )
                )
                .addAction(
                    NotificationCompat.Action(
                        R.drawable.ic_shuffle,
                        getString(
                            if (isShuffleOn) R.string.notification_action_shuffle_on
                            else R.string.notification_action_shuffle_off
                        ),
                        createPendingIntent("SHUFFLE")
                    )
                )
                .build()

            val turn = notificationTurn.incrementAndGet()
            if (startInForegroundRequired) {
                synchronized(notifyLock) { startForegroundSafely(notification) }
            } else {
                notifyExecutor.execute { notifyIfCurrent(turn, notification) }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onUpdateNotification", e)
        }
    }

    private fun notifyIfCurrent(turn: Int, notification: Notification) {
        synchronized(notifyLock) {
            if (turn != notificationTurn.get()) return
            try {
                notificationManager.notify(NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                Log.w(TAG, "Notification permission missing when updating playback notification", e)
            } catch (e: RuntimeException) {
                Log.e(TAG, "Error updating playback notification", e)
            }
        }
    }

    private fun startForegroundSafely(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "Foreground service start not allowed by system", e)
                playbackManager.pauseFromService()
            } else if (e is SecurityException) {
                Log.w(TAG, "Foreground service permission error", e)
                playbackManager.pauseFromService()
            } else {
                Log.e(TAG, "Unexpected error starting foreground service", e)
                playbackManager.pauseFromService()
            }
        }
    }

    private fun promoteToForegroundImmediately(session: MediaSession?) {
        if (session != null) {
            onUpdateNotification(session, startInForegroundRequired = true)
            return
        }
        val uiState = playbackManager.uiState.value
        val fallback = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.mono_soundly_logo)
            .setContentTitle(uiState.title.ifBlank { getString(R.string.app_name) })
            .setContentText(uiState.artist.ifBlank { getString(R.string.unknown_artist) })
            .setLargeIcon(uiState.artworkBitmap ?: fallbackArtworkBitmap)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        startForegroundSafely(fallback)
    }

    private fun createPendingIntent(action: String): PendingIntent {
        return pendingIntents.getOrPut(action) {
            val intent = Intent(this, PlaybackService::class.java).apply {
                this.action = action
            }
            PendingIntent.getService(
                this,
                action.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d(TAG, "onStartCommand called with action: $action")

        if (intent != null) {
            if (playbackManager.mediaSession == null) {
                Log.d(TAG, "MediaSession is null, scheduling session creation before action $action")
                playbackManager.ensureSession(this)
            }

            val session = playbackManager.mediaSession
            if (action == "PLAY") {
                promoteToForegroundImmediately(session)
            }

            when (action) {
                "PLAY" -> {
                    Log.d(TAG, "Executing PLAY action")
                    playbackManager.playFromService()
                }
                "PAUSE" -> {
                    Log.d(TAG, "Executing PAUSE action")
                    playbackManager.pauseFromService()
                }
                "NEXT" -> {
                    Log.d(TAG, "Executing NEXT action")
                    playbackManager.next()
                }
                "PREVIOUS" -> {
                    Log.d(TAG, "Executing PREVIOUS action")
                    playbackManager.previous()
                }
                "LIKE" -> {
                    Log.d(TAG, "Executing LIKE action")
                    playbackManager.toggleCurrentSongFavorite()
                }
                "SHUFFLE" -> {
                    Log.d(TAG, "Executing SHUFFLE action")
                    playbackManager.toggleShuffle()
                }
                else -> Log.d(TAG, "Unknown action: $action")
            }
        }

        return super.onStartCommand(intent, flags, startId)
    }

    /**
     * No llama a la versión de la librería: como la notificación la pone esta clase, la librería cree que
     * nunca suena nada y paraba el servicio en plena canción. Sin él, al salir de la app se perdía la red.
     */
    @Suppress("MissingSuperCall")
    override fun onTaskRemoved(rootIntent: Intent?) {
        playbackManager.handleTaskRemoved(this)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return playbackManager.mediaSession ?: awaitSession()
    }

    /**
     * El asistente abre la app para pedir música antes de que la sesión exista: se crea en el hilo del reproductor.
     * Si aquí se le dijera que no hay, Android recordaría esa respuesta y no podría volver a conectarse.
     */
    private fun awaitSession(): MediaSession? {
        playbackManager.ensureSession(this)
        val until = SystemClock.elapsedRealtime() + SESSION_WAIT_MS
        while (playbackManager.mediaSession == null && SystemClock.elapsedRealtime() < until) SystemClock.sleep(8)
        return playbackManager.mediaSession
    }

    override fun onDestroy() {
        synchronized(notificationLock) {
            lastNotificationKey = null
            lastArtworkRef = null
        }
        pendingIntents.clear()
        scope.cancel()
        playbackManager.onServiceDestroyed()
        // Una notificación que saliera después de esto se quedaría en la barra sin servicio que la quite.
        synchronized(notifyLock) { notificationTurn.incrementAndGet() }
        notifyExecutor.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? {
        return super.onBind(intent)
    }
}
