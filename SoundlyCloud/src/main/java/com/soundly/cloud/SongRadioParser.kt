package com.soundly.cloud

import org.json.JSONArray
import org.json.JSONObject

/**
 * Lee la cola que YouTube Music arma a partir de una canción (su "radio"): unas 50 pistas afines
 * a la semilla, elegidas por lo que escucha la gente y no por palabras del título.
 */
internal object SongRadioParser {

    fun parse(json: JSONObject, seedVideoId: String): List<Song> {
        val contents = json.optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicQueueRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("playlistPanelRenderer")
            ?.optJSONArray("contents")
            ?: return emptyList()

        return (0 until contents.length())
            .mapNotNull { index -> contents.optJSONObject(index)?.let(::preferredRenderer)?.let(::toSong) }
            .filter { it.id != seedVideoId }
            .distinctBy { it.id }
    }

    /** Si la pista llega con vídeo y con audio de estudio, se queda con el audio. */
    private fun preferredRenderer(item: JSONObject): JSONObject? {
        item.optJSONObject("playlistPanelVideoRenderer")?.let { return it }
        val wrapper = item.optJSONObject("playlistPanelVideoWrapperRenderer") ?: return null
        val primary = wrapper.optJSONObject("primaryRenderer")?.optJSONObject("playlistPanelVideoRenderer")
        val counterpart = wrapper.optJSONArray("counterpart")
            ?.optJSONObject(0)
            ?.optJSONObject("counterpartRenderer")
            ?.optJSONObject("playlistPanelVideoRenderer")
        return listOfNotNull(primary, counterpart).firstOrNull { !it.isVideo() } ?: primary ?: counterpart
    }

    private fun toSong(renderer: JSONObject): Song? {
        if (renderer.has("unplayableText")) return null
        val videoId = renderer.optString("videoId").takeIf { it.isNotBlank() } ?: return null
        val title = renderer.optJSONObject("title").runsText().takeIf { it.isNotBlank() } ?: return null
        val isVideo = renderer.isVideo()
        // "Artista y Artista • Álbum • Año" en audio; "Artista • vistas • Me gusta" en vídeo.
        val bylineRuns = renderer.optJSONObject("longBylineText")
        val byline = bylineRuns.runsText().split(" • ")
        val artist = bylineRuns.linkedArtists().ifBlank { byline.firstOrNull().orEmpty().cleanYouTubeArtist() }
        val length = renderer.optJSONObject("lengthText").runsText()
        val thumbnails = renderer.optJSONObject("thumbnail")?.optJSONArray("thumbnails")

        return Song(
            id = videoId,
            title = title.trim(),
            artist = artist,
            album = if (isVideo) "" else byline.getOrNull(1).orEmpty().trim(),
            duration = length.ifBlank { "0:00" },
            thumbnailUrl = thumbnails.largestUrl().forceSquareHighRes(),
            streamUrl = null,
            videoUrl = "https://www.youtube.com/watch?v=$videoId",
            durationSeconds = length.toSeconds(),
            resultType = if (isVideo) ResultType.VIDEO else ResultType.SONG,
            isExplicit = renderer.hasExplicitBadge(),
        )
    }

    private fun JSONObject.isVideo(): Boolean {
        val type = optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optJSONObject("watchEndpointMusicSupportedConfigs")
            ?.optJSONObject("watchEndpointMusicConfig")
            ?.optString("musicVideoType")
            .orEmpty()
        return type.endsWith("_OMV") || type.endsWith("_UGC")
    }

    private fun JSONObject?.runsText(): String {
        val runs = this?.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
    }

    /** Los nombres con enlace antes del primer "•", separados por comas: un "y" suelto no los distinguiría. */
    private fun JSONObject?.linkedArtists(): String {
        val runs = this?.optJSONArray("runs") ?: return ""
        return (0 until runs.length())
            .mapNotNull { runs.optJSONObject(it) }
            .takeWhile { it.optString("text").trim() != "•" }
            .filter { it.has("navigationEndpoint") }
            .joinToString(", ") { it.optString("text").cleanYouTubeArtist() }
    }

    private fun JSONArray?.largestUrl(): String {
        if (this == null || length() == 0) return ""
        return optJSONObject(length() - 1)?.optString("url").orEmpty()
    }

    private fun String.toSeconds(): Long =
        split(':').fold(0L) { total, part -> total * 60 + (part.trim().toLongOrNull() ?: return 0L) }
}
