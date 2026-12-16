package com.soundly.player.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicReference

/**
 * Letras con tiempo por sílaba desde LyricsPlus, el backend abierto detrás de
 * la extensión YouLy+. Agrega Apple Music, QQ Music y Musixmatch, y su
 * respuesta v2 es la más fina de todos los proveedores aquí: las propias
 * divisiones en sílabas de Apple, no sólo límites de palabra.
 *
 * La trampa es el alojamiento: corre en mirrors de la comunidad y en cualquier
 * momento la mayoría están limitados, sin crédito o fuera del aire. Como hace
 * la extensión, se les pregunta todos a la vez y se toma la primera respuesta
 * *usable* — un mirror que responde 404 a esta pista no debe ganarle a uno que
 * sí la tiene. El que respondió queda anotado, para que la pista siguiente vaya
 * directo a un host que estuvo ar hace un minuto en vez de pagar otra carrera.
 */
object LyricsPlus {

    private val MIRRORS = listOf(
        "https://lyricsplus.prjktla.my.id",
        "https://lyricsplus.atomix.one",
        "https://lyricsplus.binimum.org",
        "https://lyricsplus.prjktla.workers.dev",
        "https://lyricsplus-seven.vercel.app",
        "https://lyrics-plus-backend.vercel.app",
    )

    private val lastGood = AtomicReference<String?>(null)

    suspend fun lyrics(
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        isrc: String? = null,
    ): List<LyricLine>? = coroutineScope {
        val hosts = lastGood.get()
            ?.let { known -> listOf(known) + MIRRORS.filterNot { it == known } }
            ?: MIRRORS

        val pending = hosts.map { host ->
            host to async(Dispatchers.IO) { fetch(host, title, artist, durationMs, album, isrc) }
        }.toMutableList()

        try {
            while (pending.isNotEmpty()) {
                val (host, lines) = select {
                    pending.forEach { (host, job) -> job.onAwait { host to it } }
                }
                pending.removeAll { it.first == host }
                if (!lines.isNullOrEmpty()) {
                    lastGood.set(host)
                    return@coroutineScope lines
                }
            }
            null
        } finally {
            pending.forEach { it.second.cancel() }
        }
    }

    private suspend fun fetch(
        host: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        isrc: String?,
    ): List<LyricLine>? = withContext(Dispatchers.IO) {
        val url = "$host/v2/lyrics/get".toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .addQueryParameter("artist", artist)
            .apply {
                val seconds = durationMs / 1000
                if (seconds > 0) addQueryParameter("duration", seconds.toString())
                if (!album.isNullOrBlank()) addQueryParameter("album", album)
                // El ISRC va junto al nombre y no en su lugar: éste backend
                // agrega varios catálogos y los que no tienen índice por ISRC
                // necesitan algo con qué emparejar.
                if (!isrc.isNullOrBlank()) addQueryParameter("isrc", isrc)
            }
            .build()

        val body = lyricsGet(url.toString()) ?: return@withContext null
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return@withContext null
        parse(root).takeIf { it.isNotEmpty() }
    }

    fun parse(response: JSONObject): List<LyricLine> {
        val rows = response.optJSONArray("lyrics")?.objects().orEmpty()
        val sung = rows.mapNotNull { row ->
            val start = row.longOrNull("time") ?: return@mapNotNull null
            val words = mergeSyllables(row.optJSONArray("syllabus"))
            val built = when {
                words.isNotEmpty() -> LyricLine(
                    timeMs = minOf(start, words.first().startMs),
                    text = words.joinToString(" ") { it.text },
                    words = words,
                )
                // Hay fuentes sincronizadas sólo por línea; aun así vale mostrarlas.
                // Sin duración no hay con qué distinguir un interludio de una
                // línea cantada despacio.
                !row.stringOrNull("text").isNullOrBlank() -> LyricLine(
                    timeMs = start,
                    text = row.stringOrNull("text")!!.trim(),
                    sungUntilMs = row.longOrNull("duration")?.takeIf { it > 0 }
                        ?.let { start + it },
                )
                else -> null
            }
            built?.to(row.opt("element"))
        }.sortedBy { it.first.timeMs }

        val sides = lineAlignments(sung.map { singerOf(it.second) }, agentTypes(response))
        return sung.mapIndexed { index, (line, element) ->
            // Un payload sin voces declaradas aún puede marcar la línea como la
            // del otro lado — así lo decía la forma vieja de esta API. Se toma
            // sólo cuando el recorrido no encontró nada.
            val side = if (sides[index] == LyricAlignment.End || element.saysOpposite()) {
                LyricAlignment.End
            } else {
                LyricAlignment.Start
            }
            line.copy(alignment = side)
        }.withInstrumentalGaps()
    }

    /** Las voces declaradas, con la llave con que las líneas las nombran. */
    private fun agentTypes(response: JSONObject): Map<String, String> = buildMap {
        response.optJSONObject("metadata")?.optJSONObject("agents")?.let { agents ->
            for (key in agents.keys()) {
                val agent = agents.optJSONObject(key) ?: continue
                val type = agent.stringOrNull("type") ?: continue
                put(agent.stringOrNull("alias") ?: key, type)
            }
        }
    }

    /** Quién cantó la línea. `element` puede ser objeto o lista de etiquetas. */
    private fun singerOf(element: Any?): String? = (element as? JSONObject)
        ?.stringOrNull("singer")

    /** La forma vieja: `element` como lista de etiquetas, una de ellas el lado. */
    private fun Any?.saysOpposite(): Boolean {
        val array = this as? JSONArray ?: return false
        for (i in 0 until array.length()) {
            val tag = array.opt(i) as? String
            if (tag == "opposite" || tag == "right") return true
        }
        return false
    }

    /**
     * Pega las sílabas en palabras. El espaciado propio de la API *es* el límite
     * de palabra: emite "e" y luego "nough ", y el espacio final es lo único que
     * dice que son una palabra — dividir por sílaba renderizaría "e nough". El
     * tiempo de cada sílaba se queda en la palabra para que le siga el barrido.
     */
    private fun mergeSyllables(syllables: JSONArray?): List<LyricWord> = wordsFromRuns(
        syllables?.objects().orEmpty().mapNotNull { syllable ->
            val text = syllable.stringOrNull("text") ?: return@mapNotNull null
            val time = syllable.longOrNull("time") ?: return@mapNotNull null
            TimedRun(time, time + (syllable.longOrNull("duration") ?: 0L), text)
        },
        spacingIsExplicit = true,
    )
}
