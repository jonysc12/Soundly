package com.soundly.data.canvas

import android.util.Log
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.util.Base64
import java.util.Locale

/**
 * El motion artwork de Apple Music — las carátulas animadas que el reproductor
 * web muestra en la página de un álbum, expuestas en la API de catálogo como
 * `editorialVideo`.
 *
 * La más rica de las tres fuentes y la más quisquillosa de alcanzar. Dos
 * problemas a resolver: el endpoint necesita un bearer token, y una búsqueda por
 * texto libre devolverá un álbum equivocado pero verosímil para casi cualquier
 * consulta.
 *
 * El token es el mismo de sólo lectura que el reproductor web acuña para
 * visitantes anónimos, así que se scrapea en lugar de poseerlo — ver [token].
 * La búsqueda se puntúa en lugar de confiarse: los resultados se ordenan por lo
 * bien que encajan artista, pista y álbum, las compilaciones y las listas tipo
 * radio se descartan directamente, y cualquier cosa que no pase el listón se
 * salta aunque sea el único resultado. Un canvas equivocado es peor que ninguno.
 *
 * Los clips son HLS, y por eso la app lleva la extensión HLS de Media3.
 */
object AppleMusicCanvas {

    private const val TAG = "AppleMusicCanvas"
    private const val AMP = "https://amp-api.music.apple.com/v1/catalog"
    private const val WEB_PLAYER = "https://music.apple.com/us/browse"

    /** El motion artwork es por storefront; usa el del dispositivo si parece sensato. */
    val storefront: String by lazy {
        Locale.getDefault().country.takeIf { it.length == 2 }?.lowercase(Locale.ROOT) ?: "us"
    }

    suspend fun search(title: String, artist: String, album: String?): CanvasArtwork? {
        val bearer = token() ?: return null

        // La búsqueda del catálogo es por términos, así que se pliega todo lo que
        // sabemos en el término — sólo el nombre del artista arrastra toda su
        // discografía y la puntuación de abajo tendría que rechazarla entera.
        val term = buildString {
            if (!title.contains(artist, ignoreCase = true)) append(artist).append(' ')
            append(title)
            if (!album.isNullOrBlank() && !title.contains(album, ignoreCase = true)) {
                append(' ').append(album)
            }
        }

        val url = "$AMP/$storefront/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", term)
            .addQueryParameter("types", "songs")
            .addQueryParameter("limit", "10")
            .addQueryParameter("extend", "editorialVideo")
            .addQueryParameter("include", "albums")
            .build()
            .toString()

        val body = get(url, bearer) ?: return null
        val root = canvasJsonObject(body) ?: return null
        val hits = root.obj("results")?.obj("songs")?.arr("data") ?: return null

        val ranked = hits.objects()
            .mapNotNull { song -> score(song, title, artist, album)?.let { it to song } }
            .sortedByDescending { it.first }

        for ((score, song) in ranked) {
            if (score < MIN_SCORE) {
                Log.d(TAG, "no hit scored above $MIN_SCORE for '$title' (best was $score)")
                break
            }
            val attributes = song.obj("attributes") ?: continue
            val songName = attributes.str("name")
            val songArtist = attributes.str("artistName")
            val albumName = attributes.str("albumName")

            // Algunas búsquedas ya traen el motion artwork en línea, lo que
            // ahorra del todo el viaje extra al álbum.
            attributes.obj("editorialVideo")?.let { video ->
                motionUrls(video)?.let { (primary, alternate) ->
                    Log.d(TAG, "inline motion artwork for '$songName'")
                    return CanvasArtwork(primary, alternate, songName, songArtist, albumName)
                }
            }

            val albumId = albumId(song) ?: continue
            fetchAlbum(albumId, bearer, songName, songArtist)?.let { return it }
        }
        return null
    }

    /**
     * Motion artwork de un lanzamiento en lugar de una pista.
     *
     * Más simple que la ruta de canción: los álbumes traen `editorialVideo` en
     * línea en el resultado de la búsqueda, así que no hay una segunda consulta
     * para resolver un id primero.
     */
    suspend fun searchAlbum(album: String, artist: String): CanvasArtwork? {
        val bearer = token() ?: return null
        val term = if (album.contains(artist, ignoreCase = true)) album else "$artist $album"

        val url = "$AMP/$storefront/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", term)
            .addQueryParameter("types", "albums")
            .addQueryParameter("limit", "10")
            .addQueryParameter("extend", "editorialVideo")
            .build()
            .toString()

        val body = get(url, bearer) ?: return null
        val root = canvasJsonObject(body) ?: return null
        val hits = root.obj("results")?.obj("albums")?.arr("data") ?: return null

        val ranked = hits.objects()
            // Un álbum es su propio "album" en lo que a la puntuación se refiere,
            // que es lo que impide que una edición deluxe supere a la normal.
            .mapNotNull { record -> score(record, album, artist, album, albumIsSelf = true)?.let { it to record } }
            .sortedByDescending { it.first }

        for ((score, record) in ranked) {
            if (score < MIN_SCORE) break
            val attributes = record.obj("attributes") ?: continue
            val name = attributes.str("name")
            if (name != null && isCompilation(name)) continue
            val video = attributes.obj("editorialVideo") ?: continue
            val (primary, alternate) = motionUrls(video) ?: continue

            Log.d(TAG, "motion artwork for album '$name'")
            return CanvasArtwork(
                url = primary,
                fallbackUrl = alternate,
                title = name,
                artist = attributes.str("artistName"),
                album = name,
            )
        }
        return null
    }

    // ---- Puntuación de la búsqueda --------------------------------------

    /**
     * El suelo que tiene que pasar un acierto. Un artista exacto y un título
     * exacto por sí solos llegan a 25, así que esto sólo admite un resultado que
     * coincidió en ambos, o uno que coincidió en el artista más un título difuso
     * y el álbum correcto.
     */
    private const val MIN_SCORE = 12

    /**
     * Qué tan bien encaja un acierto de búsqueda con lo que suena, o null para
     * rechazarlo directamente. El artista es una puerta más que una puntuación:
     * un clip acreditado a otro nunca es el correcto, por bien que lea el título.
     */
    private fun score(
        song: JSONObject,
        title: String,
        artist: String,
        album: String?,
        // Un resultado de álbum no tiene su propio `albumName` — *es* el álbum.
        albumIsSelf: Boolean = false,
    ): Int? {
        val attributes = song.obj("attributes") ?: return null
        val hitName = attributes.str("name").orEmpty()
        val hitArtist = attributes.str("artistName").orEmpty()
        val hitAlbum = if (albumIsSelf) hitName else attributes.str("albumName").orEmpty()

        if (isCompilation(hitName) || isCompilation(hitAlbum)) return null

        val wanted = splitArtists(artist)
        val credited = splitArtists(hitArtist)
        if (wanted.isEmpty() || credited.isEmpty()) return null
        if (!wanted.all { want -> credited.any { it == want } }) return null

        var score = 10

        val wantTitle = title.normalizeForMatch()
        val hitTitle = hitName.normalizeForMatch()
        score += when {
            hitTitle == wantTitle -> 15
            hitTitle.contains(wantTitle) || wantTitle.contains(hitTitle) -> 7
            // Mismo artista, otra canción. Apple devuelve estas libremente y son
            // exactamente el desajuste que hay que dejar fuera.
            else -> -10
        }

        if (!album.isNullOrBlank() && hitAlbum.isNotBlank()) {
            val wantAlbum = album.normalizeForMatch()
            val gotAlbum = hitAlbum.normalizeForMatch()
            score += when {
                gotAlbum == wantAlbum -> 20
                gotAlbum.contains(wantAlbum) || wantAlbum.contains(gotAlbum) -> 10
                else -> 0
            }
        }

        // Un "(Deluxe)" o "(Remastered)" en un lado sólo es una toma distinta del
        // mismo tema, y a menudo un clip distinto.
        for (word in EDITION_WORDS) {
            val inWanted = title.contains(word, ignoreCase = true)
            val inHit = hitName.contains(word, ignoreCase = true)
            if (inWanted && inHit) score += 5 else if (inHit) score -= 3
        }

        return score
    }

    private val EDITION_WORDS =
        listOf("deluxe", "expanded", "remastered", "remix", "version", "edit", "mix", "bonus")

    /**
     * Las listas editoriales y las mezclas de radio tienen motion artwork propio,
     * y Apple las devuelve junto a los álbumes. El suyo pertenece a la lista, no
     * a la pista, así que ponerlo tras una carátula siempre está mal.
     */
    private fun isCompilation(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return COMPILATION_MARKERS.any { lower.contains(it) }
    }

    private val COMPILATION_MARKERS = listOf(
        "playlist", "set list", "essentials", "dj mix", "mixed",
        "apple music", "today's hits", "session",
    )

    // ---- Búsqueda del álbum ---------------------------------------------

    private fun albumId(song: JSONObject): String? {
        val fromRelationship = song.obj("relationships")
            ?.obj("albums")
            ?.arr("data")?.objects()?.firstOrNull()
            ?.str("id")
        if (fromRelationship != null) return fromRelationship.takeUnless { it.startsWith("pl.") }

        // No todos los aciertos expanden sus relaciones, pero la URL web siempre
        // termina en el id del álbum: .../album/<slug>/<id>?i=<song id>
        val url = song.obj("attributes")?.str("url") ?: return null
        return url.substringAfter("/album/", "")
            .substringBefore("?")
            .substringAfterLast("/")
            .takeIf { it.isNotBlank() && it.all(Char::isDigit) }
    }

    private suspend fun fetchAlbum(
        albumId: String,
        bearer: String,
        songTitle: String?,
        songArtist: String?,
    ): CanvasArtwork? {
        val url = "$AMP/$storefront/albums/$albumId".toHttpUrl().newBuilder()
            .addQueryParameter("extend", "editorialVideo")
            .build()
            .toString()

        val body = get(url, bearer) ?: return null
        val album = canvasJsonObject(body)?.arr("data")?.objects()?.firstOrNull() ?: return null

        val attributes = album.obj("attributes") ?: return null
        val albumName = attributes.str("name").orEmpty()
        if (isCompilation(albumName)) return null

        val video = attributes.obj("editorialVideo") ?: return null
        val (primary, alternate) = motionUrls(video) ?: return null

        Log.d(TAG, "motion artwork on album '$albumName' ($albumId)")
        return CanvasArtwork(
            url = primary,
            fallbackUrl = alternate,
            title = songTitle,
            artist = songArtist ?: attributes.str("artistName"),
            album = albumName,
        )
    }

    /**
     * La codificación cuadrada primero — llena una carátula cuadrada sin recorte.
     * La vertical es el mismo clip encuadrado para una superficie con forma de
     * teléfono y sólo vale como reintento cuando la cuadrada no reproduce.
     */
    private fun motionUrls(video: JSONObject): Pair<String, String?>? {
        fun link(key: String): String? = video.obj(key)?.let { asset ->
            asset.str("video")
                ?: asset.str("videoUrl")
                ?: asset.str("hlsUrl")
                ?: asset.str("url")
        }

        val square = link("motionDetailSquare") ?: link("motionSquareVideo1x1")
        val raw = link("motionDetailRaw")
        val tall = link("motionDetailTall") ?: link("motionTallVideo3x4")
        val primary = square ?: raw ?: tall ?: return null
        val alternate = listOfNotNull(square, raw, tall).firstOrNull { it != primary }
        return primary to alternate
    }

    // ---- Token -----------------------------------------------------------

    private val tokenMutex = Mutex()
    private var cachedToken: String? = null
    private var tokenExpiresAtMs = 0L
    private var retryTokenAfterMs = 0L

    private const val MAX_REJECTED_TOKENS = 256
    private val rejectedLock = Any()

    /** Tokens rechazados recientemente por la API de catálogo (acotado LRU máx. 256). Ver [get]. */
    private val rejected = object : LinkedHashMap<String, Boolean>(MAX_REJECTED_TOKENS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>): Boolean =
            size > MAX_REJECTED_TOKENS
    }

    private fun isRejectedToken(token: String): Boolean = synchronized(rejectedLock) {
        rejected.containsKey(token)
    }

    private fun markRejectedToken(token: String) {
        synchronized(rejectedLock) {
            rejected[token] = true
        }
    }

    /**
     * El bearer token anónimo que el reproductor web de Apple Music usa para
     * lecturas del catálogo. No está publicado en ninguna parte y rota cada
     * pocas semanas, así que se lee tal como lo consigue el navegador: cargar el
     * reproductor web, encontrar el bundle JS que trae y sacar el token de ahí.
     * Se retiene hasta poco antes de que caduque.
     *
     * El bundle trae varios JWT no relacionados y sólo el del propio reproductor
     * web es aceptado aquí — los otros devuelven 401 — así que esto elige por
     * emisor en lugar de tomar el primero que parsee.
     *
     * Un scraping fallido hace backoff durante [TOKEN_RETRY_MS] en lugar de
     * reintentar por cada tema: si Apple ha cambiado la forma de la página,
     * machacarla en cada salto no arregla nada y hace que cada búsqueda de canvas
     * pague el viaje de ida y vuelta.
     */
    private suspend fun token(): String? = tokenMutex.withLock {
        val now = System.currentTimeMillis()
        cachedToken?.let { if (now < tokenExpiresAtMs - 60_000) return@withLock it }
        if (now < retryTokenAfterMs) return@withLock null

        val html = canvasGet(WEB_PLAYER, mapOf("User-Agent" to CANVAS_UA))
        val scripts = html?.let {
            Regex("""/assets/index(?:-legacy)?[~-][A-Za-z0-9_-]+\.js""")
                .findAll(it).map(MatchResult::value).distinct().toList()
        }.orEmpty()

        for (path in scripts) {
            val script = canvasGet("https://music.apple.com$path", mapOf("User-Agent" to CANVAS_UA))
                ?: continue
            val candidates = Regex("""ey[A-Za-z0-9_-]+\.ey[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+""")
                .findAll(script)
                .map(MatchResult::value)
                .distinct()
                .filter { !isRejectedToken(it) }
                .mapNotNull { jwt -> expiry(jwt)?.let { jwt to it } }
                .filter { it.second > now }
                .toList()
            if (candidates.isEmpty()) continue

            // El token del propio reproductor web primero; cualquier otro es una
            // suposición que se guarda sólo para que un cambio en cómo lo etiqueta
            // Apple no sea fatal.
            val (jwt, expiresAt) = candidates.firstOrNull { isWebPlayerToken(it.first) }
                ?: candidates.first()
            cachedToken = jwt
            tokenExpiresAtMs = expiresAt
            Log.d(TAG, "web player token good until ${java.util.Date(expiresAt)}")
            return@withLock jwt
        }

        Log.w(TAG, "no usable web player token in ${scripts.size} bundle(s); backing off")
        retryTokenAfterMs = now + TOKEN_RETRY_MS
        null
    }

    private const val TOKEN_RETRY_MS = 30L * 60 * 1000

    /**
     * Una lectura autenticada del catálogo. Un 401 significa que el token que
     * sacamos del bundle no es el que este endpoint honra, así que se tacha y la
     * siguiente búsqueda vuelve a scrapear y elige otro — la alternativa es
     * quedarse bloqueado hasta que la app se reinicie.
     */
    private suspend fun get(url: String, bearer: String): String? {
        val request = Request.Builder().url(url).apply {
            authHeaders(bearer).forEach { (name, value) -> header(name, value) }
        }.build()

        val (code, body) = canvasCall(request)
        return when {
            code in 200..299 -> body
            code == 401 -> {
                Log.w(TAG, "token rejected by the catalog API; will re-scrape")
                markRejectedToken(bearer)
                tokenMutex.withLock {
                    if (cachedToken == bearer) {
                        cachedToken = null
                        tokenExpiresAtMs = 0L
                    }
                }
                null
            }
            else -> null
        }
    }

    /** El token del reproductor web se nombra a sí mismo en la cabecera `kid` y el payload `iss`. */
    private fun isWebPlayerToken(jwt: String): Boolean = runCatching {
        val parts = jwt.split(".")
        val header = String(Base64.getUrlDecoder().decode(parts[0]), Charsets.UTF_8)
        val payload = String(Base64.getUrlDecoder().decode(parts[1]), Charsets.UTF_8)
        header.contains("WebPlayKid") || payload.contains("AMPWebPlay")
    }.getOrDefault(false)

    /** El `exp` de un JWT en milisegundos, o null si no es uno que podamos leer. */
    private fun expiry(jwt: String): Long? = runCatching {
        val payload = String(
            Base64.getUrlDecoder().decode(jwt.split(".")[1]),
            Charsets.UTF_8,
        )
        val seconds = Regex("\"exp\"\\s*:\\s*(\\d+)").find(payload)?.groupValues?.get(1)
        seconds?.toLong()?.times(1000)
    }.getOrDefault(null)

    private fun authHeaders(bearer: String) = mapOf(
        "Authorization" to "Bearer $bearer",
        "Origin" to "https://music.apple.com",
        "Referer" to "https://music.apple.com/",
        "User-Agent" to CANVAS_UA,
    )
}
