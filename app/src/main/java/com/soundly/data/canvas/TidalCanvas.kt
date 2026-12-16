package com.soundly.data.canvas

import android.util.Log
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.Locale

/**
 * El "video cover" de Tidal — un clip cuadrado en bucle que algunos álbumes
 * traen en lugar de una carátula fija.
 *
 * Se lee a través del mismo endpoint público de búsqueda que usa el reproductor
 * embebible de Tidal, que no necesita cuenta: una búsqueda de pistas devuelve el
 * objeto de álbum, el objeto de álbum trae un id `videoCover`, y ese id expande
 * a una URL fija en la CDN de Tidal. Cuadrado y a 1280px, así que entra en la
 * carátula sin recorte — la fuente mejor formada de las tres.
 */
object TidalCanvas {

    private const val TAG = "TidalCanvas"
    private const val SEARCH = "https://api.tidal.com/v1/search"

    /** El token que trae el reproductor público embebido de Tidal; de sólo lectura, sin cuenta. */
    private const val EMBED_TOKEN = "vNVdglQOjFJJGG2U"

    /** El catálogo de Tidal es regional, y también lo es qué álbumes tienen cover. */
    private val countryCode: String by lazy {
        Locale.getDefault().country.takeIf { it.length == 2 }?.uppercase(Locale.ROOT) ?: "US"
    }

    suspend fun search(title: String, artist: String, album: String?): CanvasArtwork? {
        val query = if (album.isNullOrBlank()) "$artist $title" else "$album $artist $title"
        val url = SEARCH.toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("limit", "10")
            .addQueryParameter("types", "TRACKS")
            .addQueryParameter("countryCode", countryCode)
            .build()
            .toString()

        val body = canvasGet(url, mapOf("X-Tidal-Token" to EMBED_TOKEN, "User-Agent" to CANVAS_UA))
            ?: return null
        val root = canvasJsonObject(body) ?: return null

        // La respuesta trae una sección por tipo de resultado incluso cuando
        // sólo se pidió uno — artistas, álbumes y listas vuelven con `items`
        // vacío, así que hay que nombrar la sección en lugar de buscar el primer
        // array que encaje.
        val items = root.obj("tracks")?.arr("items") ?: return null

        for (track in items.objects()) {
            val trackTitle = track.str("title") ?: continue

            // Tidal acredita a los artistas como objetos separados, así que es
            // el único servicio donde no hay que adivinar un separador.
            val artists = track.arr("artists")?.objects()
                ?.mapNotNull { it.str("name") }
                .orEmpty()

            // Se comprueba aquí en vez de dejarlo a la validación del llamante:
            // una búsqueda de una canción devuelve diez, y tomar la primera que
            // tenga cover se quedaría con el tema equivocado y dejaría de buscar
            // — la correcta suele estar más abajo en la lista.
            if (!isMatch(trackTitle, artists, title, artist)) continue

            val albumObj = track.obj("album")
            val videoCover = albumObj?.str("videoCover")
            if (videoCover.isNullOrBlank()) continue
            val videoUrl = coverUrl(videoCover) ?: continue

            Log.d(TAG, "video cover for '$trackTitle' by ${artists.joinToString()}")
            return CanvasArtwork(
                url = videoUrl,
                title = trackTitle,
                artist = artists.joinToString(", ").ifBlank { null },
                album = albumObj?.str("title"),
            )
        }
        return null
    }

    /**
     * El propio video cover del álbum, para una página de lanzamiento en lugar
     * de una pista.
     *
     * Más barato y más fiable que ir vía una pista: el cover pertenece al álbum
     * en el modelo de Tidal, así que esto lo pide directamente en lugar de
     * encontrar una canción que resulte estar en el disco correcto.
     */
    suspend fun searchAlbum(album: String, artist: String): CanvasArtwork? {
        val url = SEARCH.toHttpUrl().newBuilder()
            .addQueryParameter("query", "$album $artist")
            .addQueryParameter("limit", "10")
            .addQueryParameter("types", "ALBUMS")
            .addQueryParameter("countryCode", countryCode)
            .build()
            .toString()

        val body = canvasGet(url, mapOf("X-Tidal-Token" to EMBED_TOKEN, "User-Agent" to CANVAS_UA))
            ?: return null
        val root = canvasJsonObject(body) ?: return null
        val items = root.obj("albums")?.arr("items") ?: return null

        for (record in items.objects()) {
            val recordTitle = record.str("title") ?: continue
            val artists = record.arr("artists")?.objects()
                ?.mapNotNull { it.str("name") }
                .orEmpty()

            // Sin esto una búsqueda de "SOS" se queda con "Ctrl", que también
            // tiene cover y también es de SZA.
            if (!isMatch(recordTitle, artists, album, artist)) continue

            val videoCover = record.str("videoCover")
            if (videoCover.isNullOrBlank()) continue
            val videoUrl = coverUrl(videoCover) ?: continue

            Log.d(TAG, "video cover for album '$recordTitle' by ${artists.joinToString()}")
            return CanvasArtwork(
                url = videoUrl,
                title = recordTitle,
                artist = artists.joinToString(", ").ifBlank { null },
                album = recordTitle,
            )
        }
        return null
    }

    /** Exacto en el nombre, y cada artista acreditado que pedimos presente. */
    private fun isMatch(
        gotName: String,
        gotArtists: List<String>,
        wantName: String,
        wantArtist: String,
    ): Boolean {
        if (gotName.normalizeForMatch() != wantName.normalizeForMatch()) return false
        val wanted = splitArtists(wantArtist)
        val credited = gotArtists.map { it.normalizeForMatch() }.filter { it.isNotBlank() }
        if (wanted.isEmpty() || credited.isEmpty()) return false
        return wanted.all { want -> credited.any { it == want } }
    }

    /**
     * Un id de cover son cinco segmentos separados por guiones que deletrean su
     * ruta en la CDN. Algo con otra forma es un formato que no sabemos direccionar,
     * así que se trata como si no hubiera cover en lugar de construir un 404.
     */
    internal fun coverUrl(id: String): String? {
        val parts = id.split("-")
        if (parts.size != 5) return null
        return "https://resources.tidal.com/videos/${parts.joinToString("/")}/1280x1280.mp4"
    }
}
