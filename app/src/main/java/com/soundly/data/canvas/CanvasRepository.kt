package com.soundly.data.canvas

import android.util.Log
import com.soundly.data.model.Song
import com.soundly.data.network.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Encuentra el vídeo en bucle que va detrás de la carátula de un tema — el
 * Canvas de Spotify, el motion artwork de Apple, el video cover de Tidal.
 *
 * Tres fuentes, pedidas por turno hasta que una responde. Cubren terreno
 * genuinamente distinto en lugar de ser tres rutas al mismo catálogo: Apple
 * tiene la mayoría, Tidal tiene carátulas cuadradas en mucho de lo que Apple no
 * alcanza, y el índice comunitario es el único que llega a catálogo antiguo.
 *
 * Todas son endpoints públicos de otros, alcanzados sin cuenta, y todas
 * responderán con seguridad una búsqueda con el registro equivocado. Así que la
 * forma de esto es: preguntar, luego re-comprobar la respuesta contra lo que se
 * pidió ([CanvasArtwork.matches]), y tratar cualquier fallo — red, parseo,
 * desajuste — como simplemente sin canvas. La carátula fija siempre está debajo,
 * así que nada de esto puede romper el reproductor.
 *
 * Los resultados se guardan en caché, incluidos los fallos: que no haya canvas
 * es el caso común, y sin caché negativa cada revisita pagaría tres búsquedas
 * otra vez para aprender lo mismo.
 */
object CanvasRepository {

    private const val TAG = "CanvasRepository"
    private const val CACHE_SIZE = 64
    private const val NEGATIVE_TTL_MS = 10L * 60 * 1000L

    /**
     * Una respuesta ya asentada para un tema.
     *
     * [withAlbum] registra si se conocía el nombre del álbum cuando se resolvió.
     * Es lo único que puede convertir un fallo en un acierto más tarde: el álbum
     * es lo que hace aterrizar las búsquedas de catálogo. Un fallo alcanzado sin
     * él es por tanto provisional; todo lo demás es final hasta que expire [NEGATIVE_TTL_MS].
     */
    private class Entry(
        val artwork: CanvasArtwork?,
        val withAlbum: Boolean,
        val storedAtMs: Long = System.currentTimeMillis(),
    )

    private class InFlightEntry(
        val withAlbum: Boolean,
        val deferred: Deferred<CanvasArtwork?>,
        val waiters: AtomicInteger = AtomicInteger(0),
    )

    private val cache = object : LinkedHashMap<String, Entry>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>) =
            size > CACHE_SIZE
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Deduplicación por clave: dos solicitudes simultáneas del mismo tema comparten
    // un único Deferred en vuelo, mientras canciones distintas consultan en paralelo.
    private val inFlight = ConcurrentHashMap<String, InFlightEntry>()

    /**
     * El canvas de [song], o null cuando no hay. Nunca lanza.
     *
     * La carátula fija siempre está debajo, así que un null no necesita
     * gestionarse en la UI.
     */
    suspend fun canvasFor(song: Song): CanvasArtwork? {
        val title = song.title.cleaned()
        val artist = song.artist.cleaned()
        if (title.isBlank() || artist.isBlank()) return null
        if (artist.equals("unknown artist", ignoreCase = true)) return null

        val album = song.album.meaningfulAlbum()
        val key = cacheKey("song|${song.id}")

        return resolve(key, album != null) {
            firstHit(
                { AppleMusicCanvas.search(title, artist, album) },
                { TidalCanvas.search(title, artist, album) },
                { CommunityCanvas.search(title, artist, album) },
            ) { it.matches(title, artist, album) }
        }
    }

    /**
     * Un canvas ya resuelto para [song], sin acercarse a la red.
     *
     * Deja que quien llama pinte lo que ya sabe antes de empezar a esperar nada —
     * reabrir el reproductor en un tema resuelto hace un minuto no debería pasar
     * por el retardo de asentamiento otra vez para volver al mismo clip.
     */
    fun cached(song: Song): CanvasArtwork? {
        val key = cacheKey("song|${song.id}")
        return synchronized(cache) {
            val entry = cache[key] ?: return@synchronized null
            if (entry.isExpired()) {
                cache.remove(key)
                null
            } else {
                entry.artwork
            }
        }
    }

    private fun cacheKey(base: String): String = base

    private suspend fun resolve(
        key: String,
        withAlbum: Boolean,
        lookUp: suspend () -> CanvasArtwork?,
    ): CanvasArtwork? {
        synchronized(cache) {
            cache[key]?.let { entry ->
                if (entry.isExpired()) {
                    cache.remove(key)
                } else if (entry.reusable(withAlbum)) {
                    return entry.artwork
                }
            }
        }

        var owner = false
        val inFlightEntry = inFlight.compute(key) { _, existing ->
            if (existing != null && existing.deferred.isActive && (existing.withAlbum || !withAlbum)) {
                existing.waiters.incrementAndGet()
                existing
            } else {
                owner = true
                lateinit var holder: InFlightEntry
                val deferred = ioScope.async(start = CoroutineStart.LAZY) {
                    try {
                        val found = lookUp()
                        synchronized(cache) {
                            cache[key] = Entry(found, withAlbum)
                        }
                        found
                    } finally {
                        inFlight.remove(key, holder)
                    }
                }
                holder = InFlightEntry(withAlbum = withAlbum, deferred = deferred).apply {
                    waiters.set(1)
                }
                holder
            }
        }!!

        if (owner) {
            inFlightEntry.deferred.start()
        }

        return try {
            inFlightEntry.deferred.await()
        } finally {
            if (inFlightEntry.waiters.decrementAndGet() == 0) {
                inFlight.remove(key, inFlightEntry)
                inFlightEntry.deferred.cancel()
            }
        }
    }

    private fun Entry.isExpired(now: Long = System.currentTimeMillis()): Boolean =
        artwork == null && (now - storedAtMs > NEGATIVE_TTL_MS)

    /**
     * Si esta respuesta puede sustituir a una búsqueda que ahora conoce
     * [withAlbum]. Un acierto es un acierto — el álbum sólo podría confirmarlo.
     * Un fallo también se sostiene, salvo si se alcanzó a ciegas y ahora hay un
     * nombre de álbum que probar, que es el único caso que merece una segunda
     * ronda de peticiones.
     */
    private fun Entry.reusable(withAlbum: Boolean): Boolean =
        artwork != null || this.withAlbum || !withAlbum

    /**
     * La primera fuente que responde con algo que sobrevive a [accept].
     *
     * Las fuentes se pasan sin evaluar, así que cada una sólo se alcanza — y sólo
     * se paga — si las anteriores salieron vacías. Una que lanza se trata como
     * una que no encontró nada: ninguno de estos hosts es nuestro, y un canvas
     * ausente no merece mostrarse como error.
     */
    private suspend fun firstHit(
        vararg sources: suspend () -> CanvasArtwork?,
        accept: (CanvasArtwork) -> Boolean,
    ): CanvasArtwork? {
        for (source in sources) {
            val found = runSuspendCatching { source() }
                .onFailure { Log.d(TAG, "source failed: ${it.message}") }
                .getOrNull()
                ?: continue
            if (!accept(found)) {
                Log.d(TAG, "rejected '${found.title}' by '${found.artist}'")
                continue
            }
            return found
        }
        return null
    }

    /**
     * Los títulos de YouTube Music traen empaquetado que los servicios de
     * catálogo nunca ven — "| Official Video", etiquetas entre corchetes,
     * "(Lyrical)". Buscar con eso no encuentra nada y comparar contra eso lo
     * rechaza todo, así que se quita antes de cualquiera de las dos. Mismo trato
     * que le da la búsqueda de letras.
     */
    private fun String.cleaned(): String = replace(NOISE, " ")
        .substringBefore(" | ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .ifBlank { this }

    private val NOISE = Regex(
        """\((?:from|official|lyrical|video|audio)[^)]*\)|\[[^]]*]|""" +
            """\b(?:official (?:video|audio|music video)|lyrical|full song|4k video)\b""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * El álbum, sólo cuando dice algo. Soundly rellena "Cloud" o deja el nombre
     * vacío en las canciones que no traen etiqueta, y exigir eso en la validación
     * haría rechazar aciertos correctos — mejor tratarlos como desconocidos.
     */
    private fun String.meaningfulAlbum(): String? {
        val value = cleaned()
        if (value.isBlank()) return null
        val lower = value.lowercase()
        if (lower == "cloud" || lower == "unknown" || lower == "unknown album" || lower == "<unknown>") {
            return null
        }
        return value
    }
}
