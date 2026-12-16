package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Letras con tiempo por palabra desde BetterLyrics — el backend tras la
 * extensión de navegador de YouTube Music del mismo nombre.
 *
 * Una llamada keyless basada en título, artista y duración, que responde con el
 * propio TTML de Apple Music. Esa combinación es por la que lidera la cadena:
 * sin búsqueda de id de pista, sin token que raspar, sin login, y el tiempo es
 * por sílaba.
 *
 * Nótese que éste es el host original de la extensión. La API Cloudflare más
 * nueva del proyecto pone el mismo endpoint tras un desafío Turnstile, que un
 * cliente nativo no tiene forma de responder.
 */
object BetterLyrics {

    private const val BASE = "https://lyrics-api.boidu.dev/getLyrics"
    private const val PORTATO = "https://lyrics-api.boidu.dev/qq/getLyrics"

    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
    ): List<LyricLine>? = fetch(BASE, title, artist, durationMs, album)

    /** Los tiempos karaoke de QQ Music a través del endpoint Portato de BetterLyrics. */
    suspend fun portato(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
    ): List<LyricLine>? = fetch(PORTATO, title, artist, durationMs, album)

    private suspend fun fetch(
        endpoint: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val url = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("s", title)
            .addQueryParameter("a", artist)
            .apply {
                val seconds = durationMs / 1000
                if (seconds > 0) addQueryParameter("d", seconds.toString())
                if (!album.isNullOrBlank()) addQueryParameter("al", album)
            }
            .build()

        val body = lyricsGet(url.toString()) ?: return@withContext null
        ProviderLyrics.parse(body)
    }
}
