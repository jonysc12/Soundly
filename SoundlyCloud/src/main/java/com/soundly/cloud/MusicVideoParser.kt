package com.soundly.cloud

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer

internal data class MusicVideoCandidate(
    val videoId: String,
    val title: String,
    val artist: String,
    val type: String,
)

/** Los vídeos que devuelve YouTube Music, con el tipo que él mismo les pone: así «oficial» no se adivina por el título. */
internal object MusicVideoParser {
    /** Videoclip oficial. Los de cualquiera son `UGC`; los de sólo audio, `ATV`. */
    const val OFFICIAL = "MUSIC_VIDEO_TYPE_OMV"

    fun candidates(response: JSONObject): List<MusicVideoCandidate> {
        val found = mutableListOf<MusicVideoCandidate>()
        response.walk { node ->
            node.optJSONObject("musicResponsiveListItemRenderer")?.let { item ->
                val columns = item.optJSONArray("flexColumns")
                item.toCandidate(title = columns.columnText(0), byline = columns.columnText(1))?.let(found::add)
            }
            node.optJSONObject("musicCardShelfRenderer")?.let { card ->
                // El pie de la tarjeta destacada empieza por la clase de resultado: «Vídeo • Artista • …».
                val byline = card.optJSONObject("subtitle").runsText()
                card.toCandidate(card.optJSONObject("title").runsText(), byline.substringAfter(SEPARATOR, byline))
                    ?.let(found::add)
            }
        }
        return found.distinctBy { it.videoId }
    }

    /** El tipo de [videoId] en una respuesta de `next`; null si no viene en ella. */
    fun typeOf(response: JSONObject, videoId: String): String? {
        var type: String? = null
        response.walk { node ->
            val renderer = node.optJSONObject("playlistPanelVideoRenderer")
            if (type == null && renderer?.optString("videoId") == videoId) {
                type = renderer.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint").videoType()
            }
        }
        return type
    }

    private fun JSONObject.toCandidate(title: String, byline: String): MusicVideoCandidate? {
        var videoId = ""
        var type: String? = null
        walk { node ->
            val endpoint = node.optJSONObject("watchEndpoint")
            if (type == null && endpoint != null) {
                type = endpoint.videoType()
                videoId = endpoint.optString("videoId")
            }
        }
        val kind = type ?: return null
        if (videoId.isBlank() || title.isBlank()) return null
        return MusicVideoCandidate(videoId, title, byline.substringBefore(SEPARATOR).trim(), kind)
    }

    private fun JSONObject?.videoType(): String? = this
        ?.optJSONObject("watchEndpointMusicSupportedConfigs")
        ?.optJSONObject("watchEndpointMusicConfig")
        ?.optString("musicVideoType")
        ?.takeIf { it.isNotBlank() }

    private fun JSONArray?.columnText(index: Int): String = this
        ?.optJSONObject(index)
        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
        ?.optJSONObject("text")
        .runsText()

    private fun JSONObject?.runsText(): String {
        val runs = this?.optJSONArray("runs") ?: return ""
        return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
    }

    private fun JSONObject.walk(visit: (JSONObject) -> Unit) {
        visit(this)
        keys().forEach { key -> opt(key).walkValue(visit) }
    }

    private fun Any?.walkValue(visit: (JSONObject) -> Unit) {
        when (this) {
            is JSONObject -> walk(visit)
            is JSONArray -> for (i in 0 until length()) opt(i).walkValue(visit)
        }
    }

    private const val SEPARATOR = " • "
}

/** Cuál de los vídeos es el videoclip oficial de una canción. Puro, sin red ni JSON. */
internal object OfficialVideoPicker {
    /** Variantes que no son la grabación de estudio con su videoclip, salvo que la propia canción se llame así. */
    private val OTHER_VERSIONS = listOf(
        "cover", "remix", "slowed", "reverb", "sped up", "nightcore", "karaoke", "instrumental",
        "lyric", "lyrics", "letra", "letras", "subtitulado", "subtitulada", "sub espanol",
        "reaction", "reaccion", "live", "en vivo", "en directo", "ao vivo", "concert", "concierto",
        "acoustic", "acustico", "acustica", "unplugged", "audio", "teaser", "trailer", "preview", "snippet",
        "tutorial", "making of", "behind the scenes", "detras de camaras", "dance practice", "interview", "entrevista",
    )
    private val NOISE = setOf(
        "official", "oficial", "officiel", "ufficiale", "offizielles", "music", "musical", "video", "videoclip", "clip",
        "visualizer", "visualiser", "mv", "m", "v", "hd", "hq", "4k", "uhd", "remastered", "remaster", "explicit", "vevo",
    )
    private val CLIP_PHRASES = listOf(
        "official video", "official music video", "official mv", "official m v", "video oficial", "videoclip",
        "clip officiel", "video ufficiale", "offizielles video", "music video",
    )
    private val BREAKS = Regex("""\s[-–—]\s|[()\[\]{}|"“”«»「」『』【】〈〉]|(?<=\s|^)['‘’]|['‘’](?=\s|$)|:\s""")
    private val FEATURED = Regex("""(?i)\b(feat|ft|featuring|prod)\b\.?.*$""")
    private val ARTIST_BREAKS = Regex("""(?i)\s*[,;/&]\s*|\s+(?:feat|ft|featuring|with|con|and|y|e|x|vs)\.?\s+""")

    fun pick(candidates: List<MusicVideoCandidate>, title: String, artist: String): MusicVideoCandidate? {
        val songText = padded(title)
        val names = namesOf(artist)
        val wanted = wantedTitles(title)
        if (wanted.isEmpty()) return null
        return candidates
            .filter { it.type == MusicVideoParser.OFFICIAL }
            .filter { video ->
                val text = padded(video.title)
                OTHER_VERSIONS.none { " $it " in text && " $it " !in songText } &&
                    artistMatches(names, video) &&
                    titleMatches(wanted, names + namesOf(video.artist), video.title)
            }
            // `maxByOrNull` se queda con el primero a igualdad: el orden de YouTube desempata.
            .maxByOrNull { rank(padded(it.title)) }
    }

    private fun rank(text: String): Int = when {
        " visualizer " in text || " visualiser " in text -> 0
        CLIP_PHRASES.any { " $it " in text } -> 2
        else -> 1
    }

    private fun artistMatches(names: Set<String>, video: MusicVideoCandidate): Boolean {
        if (names.isEmpty()) return true
        val onVideo = namesOf(video.artist)
        val squeezed = onVideo.map { it.replace(" ", "").removeSuffix("vevo") }
        val text = padded(video.title)
        return names.any { name -> name in onVideo || name.replace(" ", "") in squeezed || " $name " in text }
    }

    private fun titleMatches(wanted: Set<String>, artists: Set<String>, videoTitle: String): Boolean {
        val parts = (videoTitle.split(BREAKS) + videoTitle).map { withoutNoise(it, artists) }
        if (parts.any { it in wanted }) return true
        // Títulos largos que cada lado escribe a su manera («…, Vol. 53» y «… #53»).
        val onVideo = parts.last().split(' ').toSet()
        return wanted.any { title ->
            val words = withoutNoise(title, artists).split(' ').toSet()
            words.size >= 4 && words.count { it in onVideo } >= 0.75f * maxOf(words.size, onVideo.size)
        }
    }

    /** El título tal cual, sin paréntesis y sin coletilla («- 2011 Remaster»). */
    private fun wantedTitles(title: String): Set<String> {
        val bare = title.replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ")
        return listOf(title, bare, bare.substringBefore(" - "))
            .map { withoutNoise(it, emptySet()).ifBlank { normalize(it) } }
            .filterTo(linkedSetOf()) { it.isNotBlank() }
    }

    private fun withoutNoise(text: String, artists: Set<String>): String {
        var rest = padded(text.replace(FEATURED, ""))
        artists.sortedByDescending { it.length }.forEach { rest = rest.replace(" $it ", "  ") }
        return rest.split(' ').filter { it.isNotBlank() && it !in NOISE }.joinToString(" ")
    }

    private fun namesOf(artist: String): Set<String> =
        (listOf(artist) + artist.split(ARTIST_BREAKS)).map(::normalize).filterTo(linkedSetOf()) { it.isNotBlank() }

    private fun padded(text: String): String = " ${normalize(text)} "

    /** Cualquier alfabeto, sin tildes ni signos. */
    private fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(Regex("""\p{M}+"""), "")
        .lowercase()
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
}
