package com.soundly.player.lyrics

import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections

/**
 * De dónde saca Soundly las letras cuando no las trae el propio archivo.
 *
 * Fuentes consultadas en [order] — la lista con prioridad del usuario desde
 * Ajustes, por defecto [LyricsSource.offered]; una fuente
 * [oculta][LyricsSource.hidden] nunca se le pregunta, lo que diga la config
 * guardada:
 *
 *  - [LrcRed] — TTML de Apple por ISRC, el mismo catálogo que sirve
 *    [BiniLyrics].
 *  - [BetterLyrics], [PaxSenix] y [BiniLyrics] — TTML de Apple, sílaba a
 *    sílaba, desde tres hosts distintos: si uno de mal día, el tiempo no se
 *    pierde.
 *  - [LyricsPlus] — el backend YouLy+; la medición más fina de todas y el
 *    alojamiento más frágil.
 *  - [SimpMusicLyrics] — con llave el id del video, así que no puede traer la
 *    edición equivocada.
 *  - [Unison] — aportado más que licenciado: fino y desigual, pero a veces es
 *    lo único que tiene la pista.
 *  - [LrcLib], [KuGou] — sólo por línea, pero entre los dos casi siempre
 *    arriba, y [KuGou] guarda mucho que los otros no.
 *  - [Genius] — texto plano, catálogo enorme; empieza tarde y sólo si todos
 *    los de arriba fallaron.
 *
 * Todas las fuentes habilitadas se preguntan *a la vez*, pero sus respuestas se
 * toman en [order]: el recorrido las espera una a una en esa secuencia, de
 * modo que una de menor prioridad que contesta primero nunca gana a una de
 * arriba que sigue en curso. Preguntadas en serie, cada fallo costaría su
 * propio viaje antes de intentar la siguiente, y una pista sin letras en
 * ninguna parte tardaría medio minuto en enterarse. En paralelo, un fallo
 * cuesta lo que el más lento de todos haya necesito para seguir esperándose.
 *
 * Una respuesta con tiempo por palabra gana de plano. Sin eso, se toma la de
 * mayor prioridad que tuviera al menos tiempo por línea — mejor una línea
 * entera encendiéndose en sincronía que la animación correcta sobre letras que
 * no existen.
 *
 * ### Emparejando sobre la grabación
 *
 * Todo lo de arriba empareja por *nombre*, y el nombre es ambiguo donde
 * importa: un single y su corte de álbum comparten título, artista y casi la
 * duración, y rutinariamente difieren en las palabras. Un ISRC nombra una
 * grabación y lo cierra. Dos fuentes lo aceptan — [BiniLyrics] y
 * [LyricsPlus] — y [BiniLyrics] es además quien los entrega, informando del
 * ISRC de lo que su propia búsqueda emparejó.
 *
 * Por eso la grabación se decide *antes* de pedirle palabras a nadie: una
 * búsqueda pequeña contra [BiniLyrics], con cuyo resultado cualquier otra
 * fuente puede trabajar. Cuesta un viaje a la cabeza de la consulta, por lo
 * que va limitada a [IDENTIFY_TIMEOUT_MS] y su resultado se guarda contra la
 * llave de la pista — la que se pregunta dos veces paga esto una vez. Un
 * archivo local o descargado puede saltárselo: sus propias etiquetas ya
 * nombran la grabación, que es para lo que sirve el parámetro [isrc].
 *
 * Se corre sólo cuando el usuario tiene [LyricsSource.BINI_LYRICS] activo: es
 * una petición a un tercero como cualquier otra, y una fuente que alguien ha
 * apagado es una fuente que esta app no contacta.
 */
object LyricsProviders {

    /** Letras, y de qué fuente salieron. */
    data class Result(
        val source: LyricsSource,
        val lines: List<LyricLine>,
        val uiStateOverride: LyricsUiState? = null,
    )

    /**
     * [sources] es la elección del usuario desde Ajustes; lo que no esté en
     * ella no se contacta en absoluto. Un conjunto vacío es cero letras, que
     * es la misma respuesta que apagar la función. [order] se prueba de
     * primero a último; una fuente que falte en él (una build que añadió una
     * tras guardarse el orden) cae después de todo lo nombrado, en el orden
     * propio de [LyricsSource].
     *
     * [prioritizeSyllableSync] decide qué pasa una vez que *algo* ha vuelto:
     * apagado, se toma la respuesta propia de la mayor prioridad tal cual,
     * con palabra o sin ella — la prioridad es prioridad; encendido, una
     * respuesta sólo por línea se guarda como reserva y la búsqueda sigue con
     * el resto de [order] buscando una por palabra, tomando la de mayor
     * prioridad que la tenga.
     */
    suspend fun lyrics(
        title: String,
        artist: String,
        album: String? = null,
        durationMs: Long,
        videoId: String? = null,
        isrc: String? = null,
        sources: Set<LyricsSource> = LyricsSource.offered.toSet(),
        order: List<LyricsSource> = LyricsSource.offered,
        prioritizeSyllableSync: Boolean = true,
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        musixmatchFetcher: (suspend () -> LyricsUiState?)? = null,
    ): Result? = coroutineScope {
        val sequence = (order + LyricsSource.offered)
            .distinct()
            .filter { it in sources && !it.hidden }
        if (sequence.isEmpty()) return@coroutineScope null

        // Limpio una sola vez, aquí, en vez de por cada fuente que pensara en
        // hacerlo para sí misma.
        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch()
        val key = videoId?.takeIf { it.isNotBlank() } ?: "$searchTitle|$searchArtist"

        // Decidido antes de pedir palabras a nadie, para que toda fuente que
        // pueda nombrar la grabación pueda hacerlo. Lo que el llamador sabe
        // gana sobre lo que trabajamos la última vez.
        val known = isrc?.takeIf { it.isNotBlank() } ?: isrcs[key]
        val hit = if (known == null && LyricsSource.BINI_LYRICS in sequence) {
            withTimeoutOrNull(IDENTIFY_TIMEOUT_MS) {
                runCatching { BiniLyrics.identify(searchTitle, searchArtist, durationMs, album) }.getOrNull()
            }
        } else {
            null
        }
        val recording = known ?: hit?.isrc?.takeIf { it.isNotBlank() }
        val documents = SharedDocuments(this)

        // Genius es un raspador de texto plano. Para no gastar ancho de banda ni
        // salirnos de su tasa, empieza perezoso y sólo se le pregunta si todas
        // las sincronizadas de arriba fallaron.
        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            val startMode = if (source == LyricsSource.GENIUS) CoroutineStart.LAZY else CoroutineStart.DEFAULT
            source to async(Dispatchers.IO, start = startMode) {
                val found = runCatching {
                    if (source == LyricsSource.MUSIXMATCH) {
                        val mxmState = musixmatchFetcher?.invoke()
                        if (mxmState != null && !mxmState.isEmpty) {
                            Result(
                                source = LyricsSource.MUSIXMATCH,
                                lines = mxmState.toProviderLinesHint(),
                                uiStateOverride = mxmState,
                            )
                        } else null
                    } else {
                        fetch(
                            source,
                            searchTitle,
                            searchArtist,
                            videoId,
                            durationMs,
                            album,
                            recording,
                            hit,
                            documents::get,
                        )?.takeIf { lines -> lines.any { it.text.isNotBlank() } }
                            ?.let { Result(source, it) }
                    }
                }.getOrElse { error ->
                    if (error is CancellationException) throw error
                    null
                }
                onSourceResult?.invoke(source, found)
                found
            }
        }

        try {
            var lineSynced: Result? = null
            for ((source, job) in racing) {
                // Con una respuesta ya en la mano, Genius se salta entero.
                if (lineSynced != null && source == LyricsSource.GENIUS) continue
                val found = runCatching { job.await() }.getOrNull() ?: continue
                if (found.lines.any { it.isWordSynced }) return@coroutineScope found
                if (!prioritizeSyllableSync && found.lines.any { it.timeMs > 0 }) {
                    return@coroutineScope found
                }
                if (lineSynced == null) lineSynced = found
            }
            lineSynced
        } finally {
            // Quien perdió la carrera ya no merece esperarse, y coroutineScope
            // no volverá mientras sigan corriendo.
            racing.forEach { it.second.cancel() }
            documents.cancel()
        }
    }

    private suspend fun fetch(
        source: LyricsSource,
        title: String,
        artist: String,
        videoId: String?,
        durationMs: Long,
        album: String?,
        isrc: String?,
        /** Lo que [BiniLyrics.identify] ya encontró; le ahorra una segunda búsqueda. */
        hit: BiniLyrics.Hit?,
        /** Baja un documento una vez por consulta, por cuántas fuentes lo quieran. */
        get: suspend (String) -> String?,
    ): List<LyricLine>? = when (source) {
        LyricsSource.LRC_RED -> LrcRed.lyrics(title, artist, durationMs, isrc, get)
        LyricsSource.BINI_LYRICS ->
            (hit?.let { BiniLyrics.lyricsFor(it, get) }
                ?: BiniLyrics.lyrics(title, artist, durationMs, album, isrc, get))
                ?.also { match -> remember(keyOf(videoId, title, artist), match.isrc) }
                ?.lines

        LyricsSource.BETTER_LYRICS -> BetterLyrics.lyrics(title, artist, durationMs, album)
        LyricsSource.BETTER_LYRICS_PORTATO -> BetterLyrics.portato(title, artist, durationMs, album)
        LyricsSource.LYRICS_PLUS -> LyricsPlus.lyrics(title, artist, durationMs, album, isrc)
        LyricsSource.UNISON -> Unison.lyrics(title, artist, durationMs, album)
        LyricsSource.PAXSENIX -> PaxSenix.lyrics(title, artist, durationMs, album)
        LyricsSource.PAXSENIX_SPOTIFY -> PaxSenix.spotifyLyrics(title, artist, durationMs)
        LyricsSource.PAXSENIX_MUSIXMATCH -> PaxSenix.musixmatchLyrics(title, artist, durationMs)
        LyricsSource.KUGOU -> KuGou.lyrics(title, artist, durationMs, album)
        LyricsSource.LRCLIB -> LrcLib.lyrics(title, artist, durationMs)
        LyricsSource.MEGALOBIZ -> Megalobiz.lyrics(title, artist)
        LyricsSource.SIMP_MUSIC -> videoId?.takeIf { it.isNotBlank() }
            ?.let { SimpMusicLyrics.lyrics(it, durationMs) }

        LyricsSource.GENIUS -> Genius.lyrics(title, artist)
        // Musixmatch entra en la carrera cuando musixmatchFetcher está presente y habilitado en [sources]/[order].
        LyricsSource.MUSIXMATCH -> null
        // Requieren un envoltorio Innertube de transcripciones/browse que
        // Soundly no tiene; nunca se preguntan (están ocultas).
        LyricsSource.YOUTUBE_TRANSCRIPT, LyricsSource.YOUTUBE_MUSIC -> null
    }

    private fun LyricsUiState.toProviderLinesHint(): List<LyricLine> {
        val wordMode = timingMode == LyricsTimingMode.WORD
        if (structuredLines.isNotEmpty()) {
            return structuredLines.map { line ->
                val hintWords = if (wordMode && line.words.isNotEmpty()) {
                    line.words.map { w -> LyricWord(w.startMs, w.endMs, w.text) }
                } else emptyList()
                LyricLine(
                    timeMs = line.startMs,
                    text = line.text,
                    words = hintWords,
                    sungUntilMs = line.endMs,
                )
            }
        }
        if (syncedLines.isNotEmpty()) {
            return syncedLines.map { line ->
                LyricLine(timeMs = line.timestampMs ?: 0L, text = line.text)
            }
        }
        val plain = plainText.orEmpty().trim()
        return if (plain.isNotEmpty()) listOf(LyricLine(timeMs = 0L, text = plain)) else emptyList()
    }

    private fun keyOf(videoId: String?, title: String, artist: String): String =
        videoId?.takeIf { it.isNotBlank() } ?: "$title|$artist"

    /** La grabación tras una pista, una vez que algo la trabajó. */
    private fun remember(key: String, isrc: String?) {
        if (isrc.isNullOrBlank() || key.isEmpty()) return
        isrcs[key] = isrc
    }

    /** Cántas grabaciones se guardan en mano; ver [isrcs]. */
    private const val REMEMBERED = 100

    /**
     * Lo más que la consulta esperará a enterarse de qué grabación es ésta.
     *
     * Corto a propósito: saber la grabación mejora todo el emparejamiento, pero
     * no saberla sólo devuelve las cosas a donde estaban, y un panel de letras
     * vacío porque un host está lento esa mañana es un fallo peor que un match
     * difuso.
     */
    private const val IDENTIFY_TIMEOUT_MS = 2_500L

    /**
     * El ISRC tras una pista, una vez que algo lo trabajó. Acotado, por menos
     * usado, y sólo en memoria: perderlo cuesta un match difuso, que es lo que
     * hacía toda consulta antes de esto, y guardarlo en disco sería también
     * guardar una respuesta equivocada en disco.
     */
    private val isrcs: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(REMEMBERED, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > REMEMBERED
        },
    )

    /**
     * Documentos bajados durante una consulta, por URL, para que dos fuentes
     * tras el mismo archivo hagan una sola petición entre ellas. Es el caso
     * normal, no un borde: la búsqueda de [BiniLyrics] responde con una URL de
     * [LrcRed], y [LrcRed], con el ISRC que esa búsqueda encontró, pide
     * exactamente esa URL.
     *
     * Cada descarga corre en el propio scope de la consulta, no en el de la
     * fuente que la pidió, para que la que pierda la carrera no se lleve
     * puesta la copia de la otra; [cancel] termina con lo que quede.
     */
    private class SharedDocuments(private val scope: CoroutineScope) {
        private val inFlight = java.util.concurrent.ConcurrentHashMap<String, Deferred<String?>>()

        suspend fun get(url: String): String? =
            inFlight.computeIfAbsent(url) { scope.async(Dispatchers.IO) { lyricsGet(url) } }.await()

        fun cancel() = inFlight.values.forEach { it.cancel() }
    }
}
