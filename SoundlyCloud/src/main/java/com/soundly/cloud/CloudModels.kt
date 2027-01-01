package com.soundly.cloud

import androidx.compose.runtime.Immutable
import com.soundly.cloud.R

enum class ResultType { SONG, VIDEO, ARTIST, PLAYLIST, ALBUM }

@Immutable
data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val duration: String,
    val thumbnailUrl: String,
    val streamUrl: String?,
    val videoUrl: String,
    val durationSeconds: Long = 0,
    val isM4A: Boolean = true,
    val resultType: ResultType = ResultType.SONG,
    /**
     * Token opaco extraído de la respuesta del home feed de YouTube Music.
     * Se usa para enviar señales de "No me interesa" / "No recomendar este track"
     * al endpoint /youtubei/v1/feedback, lo que actualiza el perfil de recomendaciones
     * del usuario en YouTube Music.
     */
    val feedbackToken: String? = null,
    val isExplicit: Boolean = false,
    /**
     * Identificador de entrada dentro de una playlist de YouTube Music (`playlistSetVideoId`),
     * necesario para eliminar la canción con `ACTION_REMOVE_VIDEO` en `browse/edit_playlist`.
     */
    val setVideoId: String? = null,
)

@Immutable
data class Artist(
    val id: String,
    val name: String,
    val thumbnailUrl: String,
    val url: String = "",
    val songCount: Int = 0,
    val albumCount: Int = 0
)
@Immutable
data class Playlist(val id: String, val title: String, val uploader: String, val thumbnailUrl: String, val songCount: Int = 0) {
    /**
     * true solo si la playlist fue creada por el usuario en YouTube Music.
     * Las playlists del sistema usan otros prefijos: "LM"/"VLLM" (Me gusta),
     * "FEmusic_*" (mixes/auto), "RD*" (radios), "OLAK5uy_*" (álbumes automáticos).
     */
    val isUserCreated: Boolean
        get() {
            val clean = if (id.startsWith("VL")) id.removePrefix("VL") else id
            return clean.startsWith("PL")
        }
}
@Immutable
data class Album(val id: String, val title: String, val artist: String, val thumbnailUrl: String, val songCount: Int = 0)

enum class SearchCategory(val labelResId: Int, val filter: String) {
    SONGS(R.string.category_songs, "music_songs"),
    ALBUMS(R.string.category_albums, "music_albums"),
    ARTISTS(R.string.category_artists, "music_artists"),
    PLAYLISTS(R.string.category_playlists, "playlists")
}

@Immutable
data class DetailUiState(
    val id: String = "",
    val title: String = "",
    val uploader: String = "",
    val thumbnailUrl: String = "",
    val items: List<Song> = emptyList(),
    val isLoading: Boolean = false,
    val type: ResultType = ResultType.PLAYLIST
)

@Immutable
data class ArtistDetailUiState(
    val id: String = "",
    val name: String = "",
    val avatarUrl: String = "",
    val bannerUrl: String = "",
    val description: String = "",
    val subscriberCount: String = "",
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val videos: List<Song> = emptyList(),
    val singles: List<Album> = emptyList(),
    val sections: List<CloudHomeSection> = emptyList(),
    val isLoading: Boolean = false
)

@Immutable
data class AlbumDetailUiState(
    val title: String = "",
    val artist: String = "",
    val thumbnailUrl: String = "",
    val songs: List<Song> = emptyList(),
    val sections: List<CloudHomeSection> = emptyList(),
    val isLoading: Boolean = false
)

@Immutable
data class SearchUiState(
    val query: String = "",
    val results: List<Any> = emptyList(),
    val homeSections: List<CloudHomeSection> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val isSearchCommitted: Boolean = false,
    val isLoading: Boolean = false,
    val isHomeLoading: Boolean = false,
    val selectedCategory: SearchCategory = SearchCategory.SONGS,
    val error: String? = null,
    val detailState: DetailUiState? = null,
    val artistDetailState: ArtistDetailUiState? = null
)

@Immutable
data class SongMetadata(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: String = "",
    val genre: String = "",
    val trackNumber: Int = 0,
    val artworkUrl: String = ""
)

@Immutable
data class CloudHomeItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String,
    val type: ResultType,
    val videoUrl: String = "",
    /**
     * Token de feedback extraído del home feed para enviar señales de
     * "No me interesa" a YouTube Music via /youtubei/v1/feedback.
     */
    val feedbackToken: String? = null,
    val isExplicit: Boolean = false,
)

@Immutable
data class CloudHomeSection(
    val title: String,
    val items: List<CloudHomeItem>,
    val pageName: String,
    val isPersonalized: Boolean = false,
    val browseId: String? = null,
    val browseParams: String? = null,
)

data class ArtistCatalogPage(val items: List<CloudHomeItem>, val continuation: String?)

/**
 * Pista de vídeo sin audio, lista para un reproductor mudo.
 *
 * [url] es nula cuando el vídeo no tiene imagen que merezca mostrarse (un
 * Topic suele ser la carátula quieta). [topicAudio] dice si la pista de audio
 * es el canal «Artist - Topic»: en ese caso la imagen, si existe, no es el
 * videoclip.
 */
@Immutable
data class MutedVideo(
    val videoId: String,
    val url: String?,
    val mimeType: String?,
    val topicAudio: Boolean,
)

/**
 * Stream de vídeo con audio multiplexado (ej. MP4 H.264 + AAC) listo para
 * transmitirse directamente a un receptor Chromecast / TV.
 */
@Immutable
data class CastVideoStream(
    val videoId: String,
    val url: String,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
)

/** Un subtítulo con el momento en que se dice, en milisegundos del vídeo. */
@Immutable
data class TimedCaption(
    val startMs: Long,
    val text: String,
)

/** Una página extra de `FEmusic_home` y el token de la que sigue, si YouTube Music lo envió. */
@Immutable
data class HomeContinuationPage(
    val sections: List<CloudHomeSection>,
    val continuation: String?
)
