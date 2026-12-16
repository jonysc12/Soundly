package com.soundly.data.canvas

import android.util.Log
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Un índice comunitario `canción + artista -> vídeo en bucle`, publicado como un
 * único archivo JSON y espejado por quien lo mantiene.
 *
 * Los servicios de catálogo sólo tienen motion artwork donde una discográfica
 * pagó por hacerlo, que es una rebanada fina de todo lo que no son lanzamientos
 * actuales de listas. Esto rellena los huecos a mano: pequeño, irregular, y la
 * única fuente que alcanza catálogo antiguo.
 *
 * Un solo archivo para todo el índice significa una petición y luego búsquedas
 * locales, así que el manifiesto se guarda durante [TTL_MS] en lugar de volver a
 * pedirlo por cada tema.
 */
object CommunityCanvas {

    private const val TAG = "CommunityCanvas"
    private const val MANIFEST = "https://vivimusicanvas.mkmdevilmi.workers.dev/canvas.json"
    private const val TTL_MS = 30L * 60 * 1000

    private data class Entry(
        val song: String,
        val artist: String,
        val album: String,
        val url: String,
    )

    private val manifestMutex = Mutex()
    @Volatile private var entries: List<Entry> = emptyList()
    @Volatile private var fetchedAtMs = 0L

    suspend fun search(title: String, artist: String, album: String?): CanvasArtwork? {
        val index = manifest().ifEmpty { return null }

        val wantTitle = title.normalizeForMatch()
        val wantArtist = artist.normalizeForMatch()
        val wantAlbum = album?.normalizeForMatch()

        // Quien contribuye escribe los títulos como quiere — "Song" frente a
        // "Song (Official Video)" — así que este lado compara por contención en
        // vez de por igualdad. Es más laxo que los proveedores de catálogo, y la
        // comprobación de álbum es lo que lo mantiene honesto cuando lo sabemos.
        val hit = index.firstOrNull { entry ->
            val song = entry.song.normalizeForMatch()
            val credited = entry.artist.normalizeForMatch()
            val listed = entry.album.normalizeForMatch()
            val titleOk = song.isNotBlank() &&
                (wantTitle.contains(song) || song.contains(wantTitle))
            val artistOk = credited.isNotBlank() &&
                (wantArtist.contains(credited) || credited.contains(wantArtist))
            val albumOk = listed.isBlank() || wantAlbum.isNullOrBlank() || listed == wantAlbum
            titleOk && artistOk && albumOk
        } ?: return null

        Log.d(TAG, "manifest hit for '${hit.song}' by '${hit.artist}'")
        return CanvasArtwork(
            url = hit.url,
            title = hit.song,
            artist = hit.artist,
            album = hit.album.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Cualquier clip contribuido para este lanzamiento. El índice está indexado
     * por canción, así que esto toma el primer tema del álbum que alguien haya
     * cubierto — todos los clips de un lanzamiento suelen ser el mismo bucle.
     */
    suspend fun searchAlbum(album: String, artist: String): CanvasArtwork? {
        val index = manifest().ifEmpty { return null }

        val wantAlbum = album.normalizeForMatch()
        val wantArtist = artist.normalizeForMatch()
        if (wantAlbum.isBlank()) return null

        val hit = index.firstOrNull { entry ->
            val listed = entry.album.normalizeForMatch()
            val credited = entry.artist.normalizeForMatch()
            listed == wantAlbum && credited.isNotBlank() &&
                (wantArtist.contains(credited) || credited.contains(wantArtist))
        } ?: return null

        Log.d(TAG, "manifest hit for album '${hit.album}' by '${hit.artist}'")
        return CanvasArtwork(
            url = hit.url,
            title = hit.album,
            artist = hit.artist,
            album = hit.album,
        )
    }

    private suspend fun manifest(): List<Entry> = manifestMutex.withLock {
        val now = System.currentTimeMillis()
        if (entries.isNotEmpty() && now - fetchedAtMs < TTL_MS) return@withLock entries

        val body = canvasGet(MANIFEST, mapOf("User-Agent" to CANVAS_UA))
        if (body == null) {
            // Servir lo que ya tengamos en lugar de perder el canvas entero
            // durante la próxima media hora porque falló una descarga.
            fetchedAtMs = now
            return@withLock entries
        }

        val parsed = canvasJsonObject(body)?.arr("items")?.objects()?.mapNotNull { item ->
            val song = item.str("song") ?: return@mapNotNull null
            val artist = item.str("artist") ?: return@mapNotNull null
            val url = item.str("url") ?: return@mapNotNull null
            Entry(song = song, artist = artist, album = item.str("album").orEmpty(), url = url)
        }.orEmpty()

        if (parsed.isNotEmpty()) {
            Log.d(TAG, "manifest holds ${parsed.size} entries")
            entries = parsed
        }
        fetchedAtMs = now
        entries
    }
}
