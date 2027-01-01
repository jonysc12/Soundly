package com.soundly.cloud.potoken

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Par de PO tokens que YouTube exige para reproducir.
 *
 * El binding (el identificador con el que se mintea cada token) NO es intercambiable; es la regla
 * que aplica yt-dlp en `get_webpo_content_binding`:
 *
 * ```
 * context == PLAYER  ->  video_id
 * context == GVS     ->  visitor_data   (o data_sync_id si hay cuenta)
 * ```
 *
 * Mintearlos al revés —el token de sesión en el `/player` y el de la canción en el `pot=`— hace
 * que YouTube responda `LOGIN_REQUIRED` («inicia sesión para confirmar que no eres un bot») al
 * `/player` y que el CDN conteste 403 a la URL aunque lleve `pot=`.
 *
 * @param playerRequestToken minteado con el `videoId`; va en `serviceIntegrityDimensions.poToken`
 *   del cuerpo de `/youtubei/v1/player`.
 * @param streamingToken minteado con el `visitorData`; va como parámetro `pot=` de la URL de
 *   streaming (GVS).
 */
data class PoTokenPair(
    val playerRequestToken: String,
    val streamingToken: String,
)

/**
 * Administra una única página de minteo ([PoTokenWebView]) por sesión.
 *
 * - El token de sesión (ligado al `visitorData`) se mintea una sola vez por página.
 * - El token de cada canción (ligado al `videoId`) se mintea una vez y se cachea mientras la
 *   página siga viva: los tokens valen horas, así que no hace falta volver a mintear en cada
 *   reintento ni en cada cliente que se pruebe.
 * - Si la página caduca, muere o el minteo falla, se recrea (un solo reintento).
 * - Si el WebView de la plataforma no sirve, se desactiva y todos los métodos devuelven `null`:
 *   la resolución sigue funcionando sin token, como antes.
 *
 * Esta caché es de credenciales, no de audio: no precarga ni almacena contenido reproducible.
 */
class PoTokenProvider(private val appContext: Context) : Closeable {

    private val lock = Mutex()
    private val stateLock = Any()
    private val generation = AtomicLong(0L)
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var idleCleanupJob: Job? = null
    private var page: PoTokenWebView? = null
    private var pageSessionId: String? = null
    private var sessionToken: String? = null
    private val trackTokens = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_CACHED_TRACK_TOKENS
    }

    /** El WebView no sirve en esta plataforma: no se vuelve a intentar. */
    private val disabled = AtomicBoolean(false)

    /** Backoff exponencial ante fallos transitorios (p. ej. arranque sin red) sin desactivar para siempre. */
    private val nextRetryAtMs = AtomicLong(0L)
    @Volatile
    private var consecutiveFailures = 0

    private fun isTemporarilyBackedOff(): Boolean =
        System.currentTimeMillis() < nextRetryAtMs.get()

    private fun recordTransientFailure() {
        val failures = (consecutiveFailures + 1).coerceAtMost(6)
        consecutiveFailures = failures
        val delayMs = (TRANSIENT_BACKOFF_BASE_MS shl (failures - 1)).coerceAtMost(TRANSIENT_BACKOFF_MAX_MS)
        nextRetryAtMs.set(System.currentTimeMillis() + delayMs)
    }

    private fun clearTransientFailure() {
        consecutiveFailures = 0
        nextRetryAtMs.set(0L)
    }

    val isAvailable: Boolean get() = !disabled.get() && !isTemporarilyBackedOff()

    /**
     * Devuelve los PO tokens para [videoId] usando [visitorData] como sesión, o `null` si no se
     * pudieron mintear. Nunca lanza: un fallo sólo significa "seguir sin token".
     */
    suspend fun tokensFor(videoId: String, visitorData: String): PoTokenPair? {
        if (disabled.get() || isTemporarilyBackedOff() || visitorData.isBlank() || videoId.isBlank()) return null
        return try {
            withTimeout(TOTAL_TIMEOUT_MS) {
                try {
                    lock.withLock { mintLocked(videoId, visitorData, forceRecreate = false) }
                } catch (e: TimeoutCancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (t is BadWebViewException) throw t
                    Log.w(TAG, "Minteo falló (${t.message}); se recrea la página y se reintenta una vez")
                    lock.withLock {
                        resetLocked()
                        mintLocked(videoId, visitorData, forceRecreate = true)
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.w(TAG, "El minteo de PO tokens excedió ${TOTAL_TIMEOUT_MS}ms; se resuelve sin token")
            resetQuietly()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: BadWebViewException) {
            Log.e(TAG, "El WebView no puede mintear PO tokens en este dispositivo; se desactiva")
            disabled.set(true)
            resetQuietly()
            null
        } catch (e: Exception) {
            Log.w(TAG, "Sin PO tokens para $videoId: ${e.message}")
            null
        }
    }

    /**
     * Deja la página lista antes de que el usuario reproduzca algo: crear la página cuesta dos
     * round-trips y ejecutar el intérprete de BotGuard. Sin esto, la primera canción paga ese
     * costo dentro del camino de reproducción.
     */
    suspend fun warmUp(visitorData: String) {
        if (disabled.get() || isTemporarilyBackedOff() || visitorData.isBlank()) return
        try {
            // Presupuesto amplio a propósito: el precalentado ocurre antes de que el usuario pulse
            // play, así que no compite con nada. Con el presupuesto corto del camino crítico, la
            // inicialización de BotGuard (2 round-trips + VM) no alcanzaba y la primera canción
            // quedaba sin token: era el motivo de que todo cayera a yt-dlp.
            withTimeout(WARMUP_TIMEOUT_MS) {
                lock.withLock {
                    val pg = ensurePageLocked(visitorData, forceRecreate = false) ?: return@withLock
                    if (sessionToken == null) {
                        sessionToken = pg.generatePoToken(visitorData)
                        Log.d(TAG, "Token de sesión minteado en el precalentado")
                    }
                    scheduleIdleCleanup()
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.d(TAG, "Precalentado de PO tokens excedió tiempo límite: ${e.message}")
            resetQuietly()
        } catch (e: CancellationException) {
            throw e
        } catch (e: BadWebViewException) {
            disabled.set(true)
            resetQuietly()
        } catch (e: Exception) {
            Log.d(TAG, "Precalentado de PO tokens omitido: ${e.message}")
        }
    }

    override fun close() {
        val toClose: PoTokenWebView?
        synchronized(stateLock) {
            generation.incrementAndGet()
            idleCleanupJob?.cancel()
            idleCleanupJob = null
            toClose = page
            page = null
            sessionToken = null
            pageSessionId = null
            trackTokens.clear()
        }
        toClose?.let { runCatching { it.close() } }
    }

    // ── Interno (siempre bajo [lock]) ─────────────────────────────────────────

    private suspend fun mintLocked(videoId: String, visitorData: String, forceRecreate: Boolean): PoTokenPair {
        val pg = ensurePageLocked(visitorData, forceRecreate)
            ?: throw PoTokenException("No hay página de minteo disponible")
        // Token GVS (streaming): ligado al visitorData, va en el `pot=` de la URL.
        if (sessionToken == null) {
            sessionToken = pg.generatePoToken(visitorData)
        }
        // Token PLAYER: ligado al videoId, va en `serviceIntegrityDimensions.poToken`.
        val cachedPlayer = synchronized(stateLock) { trackTokens[videoId] }
        val player = cachedPlayer ?: pg.generatePoToken(videoId).also { token ->
            synchronized(stateLock) {
                trackTokens[videoId] = token
            }
        }
        return PoTokenPair(
            playerRequestToken = player,
            streamingToken = sessionToken!!,
        ).also { pair ->
            scheduleIdleCleanup()
            Log.d(TAG, "PO tokens listos para $videoId (player ${pair.playerRequestToken.length}c, gvs ${pair.streamingToken.length}c)")
        }
    }

    private suspend fun ensurePageLocked(visitorData: String, forceRecreate: Boolean): PoTokenWebView? {
        val startGen: Long
        val stalePage: PoTokenWebView?
        synchronized(stateLock) {
            val current = page
            if (current != null && !forceRecreate && pageSessionId == visitorData &&
                !current.isDead && !current.isExpired
            ) {
                return current
            }
            startGen = generation.get()
            stalePage = current
            page = null
            sessionToken = null
            pageSessionId = null
            trackTokens.clear()
        }
        if (stalePage != null) {
            runCatching { stalePage.close() }
        }

        val created = try {
            PoTokenWebView.create(appContext)
        } catch (e: CancellationException) {
            throw e
        } catch (e: BadWebViewException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo crear el WebView de PO token: ${e.message}")
            recordTransientFailure()
            return null
        }

        var shouldCloseCreated = false
        synchronized(stateLock) {
            if (generation.get() != startGen || disabled.get()) {
                shouldCloseCreated = true
            } else {
                clearTransientFailure()
                page = created
                pageSessionId = visitorData
            }
        }
        if (shouldCloseCreated) {
            runCatching { created.close() }
            return null
        }
        return created
    }

    private fun resetLocked() {
        val toClose: PoTokenWebView?
        synchronized(stateLock) {
            generation.incrementAndGet()
            idleCleanupJob?.cancel()
            idleCleanupJob = null
            toClose = page
            page = null
            sessionToken = null
            pageSessionId = null
            trackTokens.clear()
        }
        toClose?.let { runCatching { it.close() } }
    }

    private fun scheduleIdleCleanup() {
        synchronized(stateLock) {
            idleCleanupJob?.cancel()
            idleCleanupJob = cleanupScope.launch {
                delay(IDLE_CLEANUP_DELAY_MS)
                close()
            }
        }
    }

    private suspend fun resetQuietly() {
        try {
            lock.withLock { resetLocked() }
        } catch (_: Exception) {
        }
    }

    private companion object {
        const val TAG = "PoTokenProvider"

        /** Techo para el minteo completo (crear la página + token de sesión + token de canción). */
        const val TOTAL_TIMEOUT_MS = 8_000L

        /**
         * Techo del precalentado, que ocurre fuera del camino crítico. La inicialización de
         * BotGuard tarda más que un minteo normal, así que necesita su propio presupuesto.
         */
        const val WARMUP_TIMEOUT_MS = 30_000L

        const val MAX_CACHED_TRACK_TOKENS = 256
        const val IDLE_CLEANUP_DELAY_MS = 15 * 60_000L
        const val TRANSIENT_BACKOFF_BASE_MS = 15_000L
        const val TRANSIENT_BACKOFF_MAX_MS = 10 * 60_000L
    }
}
