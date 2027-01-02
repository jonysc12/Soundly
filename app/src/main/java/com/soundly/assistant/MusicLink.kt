package com.soundly.assistant

import java.net.URLDecoder

/** Lo que abre un enlace de YouTube o de YouTube Music. */
internal sealed interface MusicLink {
    /** Con [playlistId], la canción es el punto de partida dentro de esa lista. */
    data class Track(val videoId: String, val startSeconds: Int = 0, val playlistId: String? = null) : MusicLink
    data class Playlist(val id: String) : MusicLink
    data class Album(val browseId: String) : MusicLink
    data class Artist(val channelId: String) : MusicLink
    data class Search(val query: String) : MusicLink

    companion object {
        private val url = Regex("""(?i)\b(?:https?://|vnd\.youtube(?:\.music)?:(?://)?)\S+""")
        private val bareHost = Regex("""(?i)\b(?:(?:www|m|music)\.)?(?:youtube\.com|youtu\.be)/\S+""")
        private val videoId = Regex("""[A-Za-z0-9_-]{11}""")
        private val listId = Regex("""[A-Za-z0-9_-]{2,}""")
        private val time = Regex("""(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s?)?""")
        private val mixPrefixes = listOf("RDAMVM", "RDMM", "RD")
        private val videoFolders = setOf("shorts", "live", "embed", "v", "e", "watch")

        /** El primer enlace que se entienda en [text]: al compartir suele venir con el título delante. */
        fun find(text: String): MusicLink? =
            (url.findAll(text) + bareHost.findAll(text)).firstNotNullOfOrNull { parse(it.value.trimEnd('.', ',', ')', ']', '>', '"', '\'')) }

        fun parse(link: String): MusicLink? {
            val scheme = link.substringBefore(':', "").lowercase()
            if (scheme.startsWith("vnd.youtube")) {
                val rest = link.substringAfter(':').removePrefix("//")
                return if ("youtube.com/" in rest || "youtu.be/" in rest) parse("https://$rest") else track(rest.substringBefore('?'), query(rest))
            }
            val address = link.substringAfter("://")
            val host = address.substringBefore('/').substringBefore('?').substringBefore(':').lowercase()
            val path = address.substringAfter('/', "").substringBefore('?').substringBefore('#').split('/').filter { it.isNotEmpty() }
            val query = query(address)
            return when (host) {
                "youtu.be", "www.youtu.be" -> path.firstOrNull()?.let { track(it, query) }
                "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com" -> page(path, query, isMusic = host.startsWith("music."))
                else -> null
            }
        }

        private fun page(path: List<String>, query: Map<String, String>, isMusic: Boolean): MusicLink? {
            val second = path.getOrNull(1)
            return when (path.firstOrNull()?.lowercase()) {
                "watch" -> query["v"]?.let { track(it, query) } ?: second?.let { track(it, query) } ?: list(query["list"])
                "playlist" -> list(query["list"])
                "browse" -> when {
                    second == null -> null
                    second.startsWith("MPRE") -> Album(second)
                    second.startsWith("UC") -> Artist(second)
                    else -> list(second.removePrefix("VL"))
                }
                "channel" -> second?.takeIf { it.startsWith("UC") }?.let(::Artist)
                // "Buscar" en YouTube trae de todo; en Music, música.
                "search" -> query["q"]?.takeIf { isMusic && it.isNotBlank() }?.let(::Search)
                // Enlaces que envuelven a otro.
                "attribution_link" -> query["u"]?.let { parse("https://www.youtube.com/${it.removePrefix("/")}") }
                "redirect" -> query["q"]?.let(::parse)
                in videoFolders -> if (second == "videoseries") list(query["list"]) else second?.let { track(it, query) }
                else -> null
            }
        }

        private fun track(id: String, query: Map<String, String>): MusicLink? {
            if (!videoId.matches(id)) return null
            return Track(id, seconds(query["t"] ?: query["start"]), query["list"]?.takeIf { listId.matches(it) && !isMix(it) })
        }

        private fun list(id: String?): MusicLink? = when {
            id == null || !listId.matches(id) -> null
            // Una mezcla no es una lista guardada: nace de una canción, que da nombre a la mezcla.
            isMix(id) -> mixPrefixes.firstNotNullOfOrNull { prefix -> id.removePrefix(prefix).takeIf { id.startsWith(prefix) && videoId.matches(it) } }?.let { Track(it) }
            else -> Playlist(id)
        }

        /** Las radios y mezclas que YouTube arma al vuelo; las "RDCLAK" son listas editoriales de verdad. */
        private fun isMix(id: String) = id.startsWith("RD") && !id.startsWith("RDCLAK")

        /** "90", "90s" o "1h2m3s". */
        private fun seconds(text: String?): Int {
            val parts = text?.let(time::matchEntire)?.groupValues ?: return 0
            fun part(i: Int) = parts[i].toIntOrNull() ?: 0
            return part(1) * 3600 + part(2) * 60 + part(3)
        }

        private fun query(address: String): Map<String, String> = address.substringAfter('?', "").substringBefore('#')
            .split('&')
            .mapNotNull { pair -> pair.substringBefore('=', "").takeIf { it.isNotEmpty() }?.let { it to decode(pair.substringAfter('=')) } }
            .toMap()

        private fun decode(text: String): String = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)
    }
}
