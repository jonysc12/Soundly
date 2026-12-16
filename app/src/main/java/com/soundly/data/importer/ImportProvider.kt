package com.soundly.data.importer

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.spotify.SpotifyImportTrack

/**
 * Proveedores de música soportados para importar playlists (por cuenta o por enlace público),
 * siguiendo el modelo multi-proveedor de Mochy-Music 8.4.6.
 */
enum class ImportProvider(
    val key: String,
    val displayName: String,
    val brandColor: Color,
    val supportsAccountLogin: Boolean,
    val supportsLinkImport: Boolean,
    val loginUrl: String? = null,
    val webOrigins: List<String> = emptyList(),
    val playerOrigins: Set<String> = emptySet(),
    val desktopSite: Boolean = false,
) {
    SPOTIFY(
        key = "spotify",
        displayName = "Spotify",
        brandColor = Color(0xFF1DB954),
        supportsAccountLogin = true,
        supportsLinkImport = true,
        loginUrl = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F",
        webOrigins = listOf("https://accounts.spotify.com", "https://open.spotify.com", "https://www.spotify.com"),
        playerOrigins = setOf("https://open.spotify.com"),
    ),
    APPLE_MUSIC(
        key = "apple_music",
        displayName = "Apple Music",
        brandColor = Color(0xFFFA2D48),
        supportsAccountLogin = true,
        supportsLinkImport = true,
        loginUrl = "https://music.apple.com/us/library/playlists",
        webOrigins = listOf(
            "https://music.apple.com",
            "https://idmsa.apple.com",
            "https://authorize.music.apple.com",
            "https://www.apple.com",
        ),
        playerOrigins = setOf("https://music.apple.com"),
    ),
    YOUTUBE_MUSIC(
        key = "youtube_music",
        displayName = "YouTube Music",
        brandColor = Color(0xFFFF0033),
        supportsAccountLogin = true,
        supportsLinkImport = true,
        loginUrl = null,
        webOrigins = emptyList(),
    ),
    TIDAL(
        key = "tidal",
        displayName = "Tidal",
        brandColor = Color(0xFF0F1115),
        supportsAccountLogin = true,
        supportsLinkImport = false,
        loginUrl = "https://listen.tidal.com/login",
        webOrigins = listOf("https://listen.tidal.com", "https://login.tidal.com", "https://tidal.com"),
        playerOrigins = setOf("https://listen.tidal.com"),
        desktopSite = true,
    ),
    DEEZER(
        key = "deezer",
        displayName = "Deezer",
        brandColor = Color(0xFFA238FF),
        supportsAccountLogin = false,
        supportsLinkImport = true,
    ),
    SOUNDCLOUD(
        key = "soundcloud",
        displayName = "SoundCloud",
        brandColor = Color(0xFFFF5500),
        supportsAccountLogin = false,
        supportsLinkImport = true,
    );

    companion object {
        val accountProviders: List<ImportProvider> = listOf(SPOTIFY, APPLE_MUSIC, YOUTUBE_MUSIC, TIDAL)
        val linkProviders: List<ImportProvider> = listOf(SPOTIFY, APPLE_MUSIC, YOUTUBE_MUSIC, DEEZER, SOUNDCLOUD)
    }
}

/** Playlist remota listada tras iniciar sesión en la cuenta de un proveedor. */
@Immutable
data class RemotePlaylistSummary(
    val id: String,
    val name: String,
    val trackCount: Int? = null,
    val subtitle: String? = null,
    val isLiked: Boolean = false,
    val isLibrary: Boolean = false,
    val coverUrl: String? = null,
)

/** Resultado listo para resolver/guardar en segundo plano mediante [com.soundly.data.spotify.SpotifyImportManager]. */
data class ImportedPlaylistPayload(
    val provider: ImportProvider,
    val title: String,
    val thumbnailUrl: String?,
    val tracks: List<SpotifyImportTrack>,
    /**
     * Si el origen ya entregó canciones de YouTube Music con `videoId` exacto (ej. enlace o cuenta de
     * YouTube Music), se omiten las búsquedas difusas y se guarda al instante.
     */
    val preMatchedCloudSongs: List<CloudSong>? = null,
)
