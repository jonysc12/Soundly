package com.soundly.data.spotify

import android.content.Context
import android.net.Uri
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Playlist
import com.soundly.data.repository.PROFILE_SCOPE_OFFLINE
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Playlist de pistas online guardada localmente en el dispositivo, aislada por [profileId].
 */
data class LocalCloudPlaylist(
    val id: String,
    val title: String,
    val thumbnailUrl: String?,
    val songs: List<CloudSong>,
    val createdAt: Long,
    val updatedAt: Long,
    val profileId: String = PROFILE_SCOPE_OFFLINE,
)

/**
 * Almacén persistente en disco para playlists online locales/importadas, aislado por perfil.
 */
@Singleton
class LocalCloudPlaylistStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val storeFile by lazy { File(context.filesDir, STORE_FILE_NAME) }
    private val lock = Any()
    private val diskWriteLock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var hasLoadedFromDisk = false

    private val _playlists = MutableStateFlow<List<LocalCloudPlaylist>>(emptyList())
    val playlistsFlow: StateFlow<List<LocalCloudPlaylist>> = _playlists.asStateFlow()

    init {
        ioScope.launch {
            ensureLoaded()
        }
    }

    private fun ensureLoaded() {
        if (hasLoadedFromDisk) return
        loadFromDisk()
    }

    fun playlistsForProfile(profileId: String): Flow<List<LocalCloudPlaylist>> =
        playlistsFlow.map { list -> list.filter { it.profileId == profileId } }

    fun isLocalCloudPlaylistId(id: String): Boolean = id.startsWith(ID_PREFIX)

    fun getPlaylist(id: String): LocalCloudPlaylist? =
        _playlists.value.firstOrNull { it.id == id }

    fun savePlaylist(
        title: String,
        thumbnailUrl: String?,
        songs: List<CloudSong>,
        profileId: String = PROFILE_SCOPE_OFFLINE,
    ): LocalCloudPlaylist {
        val now = System.currentTimeMillis()
        val id = "$ID_PREFIX${now}_${java.util.UUID.randomUUID().toString().take(6)}"
        val cover = thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: songs.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl
        val playlist = LocalCloudPlaylist(
            id = id,
            title = title.trim().ifBlank { "Spotify Playlist" },
            thumbnailUrl = cover,
            songs = songs,
            createdAt = now,
            updatedAt = now,
            profileId = profileId,
        )
        ensureLoaded()
        synchronized(lock) {
            val updated = listOf(playlist) + _playlists.value.filterNot { it.id == id }
            _playlists.value = updated
        }
        persistLatestToDisk()
        return playlist
    }

    fun deletePlaylist(id: String): Boolean {
        ensureLoaded()
        val removed = synchronized(lock) {
            val current = _playlists.value
            val updated = current.filterNot { it.id == id }
            if (updated.size == current.size) {
                false
            } else {
                _playlists.value = updated
                true
            }
        }
        if (removed) persistLatestToDisk()
        return removed
    }

    fun clearForProfile(profileId: String) {
        ensureLoaded()
        val changed = synchronized(lock) {
            val current = _playlists.value
            val updated = current.filterNot { it.profileId == profileId }
            if (updated.size == current.size) {
                false
            } else {
                _playlists.value = updated
                true
            }
        }
        if (changed) persistLatestToDisk()
    }

    fun renamePlaylist(id: String, newTitle: String, newArtworkUrl: String? = null): Boolean {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return false
        val now = System.currentTimeMillis()
        ensureLoaded()
        val found = synchronized(lock) {
            var matched = false
            val updated = _playlists.value.map { playlist ->
                if (playlist.id == id) {
                    matched = true
                    playlist.copy(
                        title = trimmed,
                        thumbnailUrl = newArtworkUrl ?: playlist.thumbnailUrl,
                        updatedAt = now
                    )
                } else {
                    playlist
                }
            }
            if (matched) {
                _playlists.value = updated
            }
            matched
        }
        if (found) persistLatestToDisk()
        return found
    }

    fun addSong(playlistId: String, song: CloudSong): Boolean {
        val now = System.currentTimeMillis()
        ensureLoaded()
        val changed = synchronized(lock) {
            var updatedAny = false
            val updated = _playlists.value.map { playlist ->
                if (playlist.id == playlistId && playlist.songs.none { it.id == song.id }) {
                    updatedAny = true
                    val nextSongs = playlist.songs + song
                    playlist.copy(
                        songs = nextSongs,
                        thumbnailUrl = playlist.thumbnailUrl ?: song.thumbnailUrl.takeIf { it.isNotBlank() },
                        updatedAt = now
                    )
                } else {
                    playlist
                }
            }
            if (updatedAny) {
                _playlists.value = updated
            }
            updatedAny
        }
        if (changed) persistLatestToDisk()
        return changed
    }

    fun removeSongByHashOrId(playlistId: String, songHashId: Long, videoId: String?): Boolean {
        val now = System.currentTimeMillis()
        ensureLoaded()
        val changed = synchronized(lock) {
            var updatedAny = false
            val updated = _playlists.value.map { playlist ->
                if (playlist.id == playlistId) {
                    val nextSongs = playlist.songs.filterNot { s ->
                        (!videoId.isNullOrBlank() && s.id == videoId) ||
                            s.id.hashCode().toLong() == songHashId
                    }
                    if (nextSongs.size != playlist.songs.size) {
                        updatedAny = true
                        playlist.copy(songs = nextSongs, updatedAt = now)
                    } else {
                        playlist
                    }
                } else {
                    playlist
                }
            }
            if (updatedAny) {
                _playlists.value = updated
            }
            updatedAny
        }
        if (changed) persistLatestToDisk()
        return changed
    }

    private fun loadFromDisk() {
        synchronized(diskWriteLock) {
            if (hasLoadedFromDisk) return
            val parsed = if (storeFile.exists()) {
                runCatching {
                    val array = JSONArray(storeFile.readText())
                    buildList {
                        for (i in 0 until array.length()) {
                            val obj = array.optJSONObject(i) ?: continue
                            val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                            val title = obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                            val thumb = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() && it != "null" }
                            val createdAt = obj.optLong("createdAt", 0L)
                            val updatedAt = obj.optLong("updatedAt", createdAt)
                            val profileId = obj.optString("profileId").takeIf { it.isNotBlank() } ?: PROFILE_SCOPE_OFFLINE
                            val songsArr = obj.optJSONArray("songs") ?: JSONArray()
                            val songs = buildList {
                                for (j in 0 until songsArr.length()) {
                                    val sObj = songsArr.optJSONObject(j) ?: continue
                                    val songId = sObj.optString("id").takeIf { it.isNotBlank() } ?: continue
                                    val videoUrl = sObj.optString("videoUrl")
                                        .takeIf { it.isNotBlank() }
                                        ?: "https://www.youtube.com/watch?v=$songId"
                                    add(
                                        CloudSong(
                                            id = songId,
                                            title = sObj.optString("title"),
                                            artist = sObj.optString("artist"),
                                            album = sObj.optString("album"),
                                            duration = sObj.optString("duration"),
                                            thumbnailUrl = sObj.optString("thumbnailUrl"),
                                            streamUrl = null,
                                            videoUrl = videoUrl,
                                            durationSeconds = sObj.optLong("durationSeconds", 0L),
                                            isM4A = sObj.optBoolean("isM4A", true),
                                            resultType = ResultType.SONG
                                        )
                                    )
                                }
                            }
                            add(
                                LocalCloudPlaylist(
                                    id = id,
                                    title = title,
                                    thumbnailUrl = thumb,
                                    songs = songs,
                                    createdAt = createdAt,
                                    updatedAt = updatedAt,
                                    profileId = profileId,
                                )
                            )
                        }
                    }
                }.onFailure { e ->
                    android.util.Log.e("LocalCloudPlaylists", "Error reading local cloud playlists: ${e.message}", e)
                }.getOrNull()
            } else {
                null
            }
            synchronized(lock) {
                if (!hasLoadedFromDisk) {
                    if (parsed != null) {
                        _playlists.value = parsed
                    }
                    hasLoadedFromDisk = true
                }
            }
        }
    }

    private fun persistLatestToDisk() {
        synchronized(diskWriteLock) {
            val list = synchronized(lock) { _playlists.value }
            runCatching {
                val array = JSONArray()
                for (playlist in list) {
                    val pObj = JSONObject().apply {
                        put("id", playlist.id)
                        put("title", playlist.title)
                        put("thumbnailUrl", playlist.thumbnailUrl ?: JSONObject.NULL)
                        put("createdAt", playlist.createdAt)
                        put("updatedAt", playlist.updatedAt)
                        put("profileId", playlist.profileId)
                        put(
                            "songs",
                            JSONArray().apply {
                                for (song in playlist.songs) {
                                    put(
                                        JSONObject().apply {
                                            put("id", song.id)
                                            put("title", song.title)
                                            put("artist", song.artist)
                                            put("album", song.album)
                                            put("duration", song.duration)
                                            put("thumbnailUrl", song.thumbnailUrl)
                                            put("videoUrl", song.videoUrl)
                                            put("durationSeconds", song.durationSeconds)
                                            put("isM4A", song.isM4A)
                                        }
                                    )
                                }
                            }
                        )
                    }
                    array.put(pObj)
                }
                val payload = array.toString()
                val parent = storeFile.parentFile
                if (parent != null && !parent.exists()) {
                    parent.mkdirs()
                }
                val tmpFile = File(parent, "${storeFile.name}.tmp")
                tmpFile.writeText(payload)
                if (!tmpFile.renameTo(storeFile)) {
                    storeFile.writeText(payload)
                    tmpFile.delete()
                }
            }.onFailure { e ->
                android.util.Log.e("LocalCloudPlaylists", "Error writing local cloud playlists: ${e.message}", e)
            }
        }
    }

    companion object {
        const val ID_PREFIX = "sp_local_"
        private const val STORE_FILE_NAME = "local_cloud_playlists.json"
    }
}

/**
 * Convierte una [LocalCloudPlaylist] al modelo de dominio [Playlist] mostrado en Biblioteca y Home.
 */
fun LocalCloudPlaylist.toDomainPlaylist(): Playlist {
    val cover = thumbnailUrl?.takeIf { it.isNotBlank() }
        ?: songs.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl
    return Playlist(
        id = id,
        name = title,
        songCount = songs.size,
        isAutoGenerated = false,
        artworkUri = cover?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) },
        showOnHome = false,
        updatedAt = updatedAt
    )
}
