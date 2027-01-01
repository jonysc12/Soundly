package com.soundly.player

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.common.Player
import com.soundly.cloud.CloudRepository
import com.soundly.data.model.Song
import com.soundly.data.repository.CacheDownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class PersistedSongEntry(
    val song: Song,
    val videoId: String?,
)

internal data class RestoredPlaybackSnapshot(
    val songs: List<Song>,
    val tiers: List<QueueTier>,
    val startIndex: Int,
    val startPositionMs: Long,
    val startDurationMs: Long,
    val shuffle: Boolean,
    val repeat: Int,
    val autoplayEnabled: Boolean,
    val sourceTitle: String?,
    val videoIds: List<String?>,
)

internal data class PlaybackPersistSnapshot(
    val entries: List<PersistedSongEntry>,
    val tiers: List<QueueTier>,
    val currentId: Long,
    val currentIndex: Int,
    val posMs: Long,
    val durMs: Long,
    val shuffle: Boolean,
    val repeat: Int,
    val autoplay: Boolean,
    val sourceTitle: String?,
    val queueIdsCsv: String,
)

/**
 * Capa unificada de persistencia de cola y posición de reproducción sobre [playbackDataStore].
 *
 * Unifica las 3 capas anteriores (`SharedPreferences("soundly_playback_restore")`,
 * `playback_state_v2.json` y `playbackDataStore`) conservando [KEY_QUEUE_IDS] (`queue_ids`)
 * requerido por [BluetoothReceiver], manteniendo un snapshot atómico en memoria y persistiendo
 * asíncronamente en IO (`NonCancellable`) sin bloqueos ni `CountDownLatch` en el hilo Main.
 */
internal class PlaybackStatePersistence(
    private val context: Context,
    private val scope: CoroutineScope,
    private val cloudRepository: CloudRepository,
    private val cacheDownloadRepository: dagger.Lazy<CacheDownloadRepository>,
) {
    private val writeMutex = Mutex()
    @Volatile
    private var latestSnapshot: PlaybackPersistSnapshot? = null
    @Volatile
    private var clearedState: Boolean = false
    @Volatile
    private var pendingPersistJob: Job? = null

    fun currentSnapshot(): PlaybackPersistSnapshot? = latestSnapshot

    fun seedInMemorySnapshot(
        entries: List<PersistedSongEntry>,
        tiers: List<QueueTier>,
        currentId: Long,
        currentIndex: Int,
        posMs: Long,
        durMs: Long,
        shuffle: Boolean,
        repeat: Int,
        autoplay: Boolean,
        sourceTitle: String?,
    ) {
        if (entries.isEmpty()) return
        clearedState = false
        latestSnapshot = createPersistSnapshot(
            entries = entries,
            tiers = tiers,
            currentId = currentId,
            currentIndex = currentIndex,
            posMs = posMs,
            durMs = durMs,
            shuffle = shuffle,
            repeat = repeat,
            autoplay = autoplay,
            sourceTitle = sourceTitle,
        )
    }

    fun saveFullQueueAndPosition(
        entries: List<PersistedSongEntry>,
        tiers: List<QueueTier>,
        currentId: Long,
        currentIndex: Int,
        posMs: Long,
        durMs: Long,
        shuffle: Boolean,
        repeat: Int,
        autoplay: Boolean,
        sourceTitle: String?,
    ) {
        if (entries.isEmpty()) return
        val snap = createPersistSnapshot(
            entries = entries,
            tiers = tiers,
            currentId = currentId,
            currentIndex = currentIndex,
            posMs = posMs,
            durMs = durMs,
            shuffle = shuffle,
            repeat = repeat,
            autoplay = autoplay,
            sourceTitle = sourceTitle,
        )
        clearedState = false
        latestSnapshot = snap
        scheduleFlush(fullPayload = true)
    }

    fun updatePositionOnly(
        currentId: Long,
        posMs: Long,
        durMs: Long,
        shuffle: Boolean,
        repeat: Int,
        autoplay: Boolean,
    ) {
        val prev = latestSnapshot ?: return
        latestSnapshot = updateSnapshotPosition(
            prev = prev,
            currentId = currentId,
            posMs = posMs,
            durMs = durMs,
            shuffle = shuffle,
            repeat = repeat,
            autoplay = autoplay,
        )
        clearedState = false
        scheduleFlush(fullPayload = false)
    }

    /**
     * Captura inmediatamente en memoria (sin bloquear ningún hilo) y encola la escritura en IO.
     */
    fun flushAsync(livePosMs: Long? = null, shuffle: Boolean? = null, repeat: Int? = null, autoplay: Boolean? = null) {
        val prev = latestSnapshot
        if (prev != null && !clearedState) {
            latestSnapshot = prev.copy(
                posMs = (livePosMs ?: prev.posMs).coerceAtLeast(0L),
                shuffle = shuffle ?: prev.shuffle,
                repeat = repeat ?: prev.repeat,
                autoplay = autoplay ?: prev.autoplay,
            )
            scheduleFlush(fullPayload = true)
        }
    }

    /**
     * Persiste de forma acotada y síncrona para rutas de teardown (`onTaskRemoved`).
     */
    fun flushBlocking(livePosMs: Long? = null) {
        val prev = latestSnapshot ?: return
        if (clearedState) return
        val updated = prev.copy(posMs = (livePosMs ?: prev.posMs).coerceAtLeast(0L))
        latestSnapshot = updated
        pendingPersistJob?.cancel()
        runCatching {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                kotlinx.coroutines.withTimeoutOrNull(1_500L) {
                    writeMutex.withLock {
                        if (clearedState) return@withLock
                        val serialized = serializeRestorePayload(
                            entries = updated.entries,
                            tiers = updated.tiers,
                            currentId = updated.currentId,
                            currentIndex = updated.currentIndex,
                            posMs = updated.posMs,
                            durMs = updated.durMs,
                            shuffle = updated.shuffle,
                            repeat = updated.repeat,
                            autoplay = updated.autoplay,
                            sourceTitle = updated.sourceTitle,
                        )
                        context.playbackDataStore.edit { prefs ->
                            prefs[KEY_CLEARED] = false
                            prefs[KEY_QUEUE_IDS] = updated.queueIdsCsv
                            prefs[KEY_CURRENT_ID] = updated.currentId
                            prefs[KEY_POSITION] = updated.posMs
                            prefs[KEY_DURATION] = updated.durMs
                            prefs[KEY_SHUFFLE] = updated.shuffle
                            prefs[KEY_REPEAT] = updated.repeat.toLong()
                            prefs[KEY_AUTOPLAY] = updated.autoplay
                            prefs[KEY_SNAPSHOT_JSON] = serialized
                        }
                    }
                }
            }
        }
    }

    fun clearAll() {
        clearedState = true
        latestSnapshot = null
        pendingPersistJob?.cancel()
        scope.launch(Dispatchers.IO + NonCancellable) {
            writeMutex.withLock {
                if (!clearedState) return@withLock
                runCatching {
                    context.playbackDataStore.edit { prefs ->
                        prefs[KEY_CLEARED] = true
                        prefs.remove(KEY_QUEUE_IDS)
                        prefs.remove(KEY_CURRENT_ID)
                        prefs.remove(KEY_POSITION)
                        prefs.remove(KEY_DURATION)
                        prefs.remove(KEY_SNAPSHOT_JSON)
                    }
                }
                clearLegacyStores()
            }
        }
    }

    suspend fun loadRestoredSnapshot(
        resolveVideoId: (Song) -> String?,
    ): RestoredPlaybackSnapshot? = withContext(Dispatchers.IO) {
        val prefs = runCatching { context.playbackDataStore.data.first() }.getOrNull()
        if (prefs?.get(KEY_CLEARED) == true) {
            return@withContext null
        }

        val jsonFromStore = prefs?.get(KEY_SNAPSHOT_JSON)?.takeIf { it.isNotBlank() }
        if (jsonFromStore != null) {
            val parsed = parseSnapshotJson(
                rawJson = jsonFromStore,
                overrideSongId = prefs[KEY_CURRENT_ID],
                overridePosMs = prefs[KEY_POSITION],
                overrideDurMs = prefs[KEY_DURATION],
                overrideShuffle = prefs[KEY_SHUFFLE],
                overrideRepeat = prefs[KEY_REPEAT]?.toInt(),
                overrideAutoplay = prefs[KEY_AUTOPLAY],
                resolveVideoId = resolveVideoId,
            )
            if (parsed != null) return@withContext parsed
        }

        // Migración única desde almacenamiento heredado (SharedPreferences + playback_state_v2.json)
        val migrated = loadAndMigrateLegacySnapshot(resolveVideoId)
        if (migrated != null) {
            val serialized = serializeRestorePayload(
                entries = migrated.songs.mapIndexed { i, song ->
                    PersistedSongEntry(song, migrated.videoIds.getOrNull(i))
                },
                tiers = migrated.tiers,
                currentId = migrated.songs[migrated.startIndex].id,
                currentIndex = migrated.startIndex,
                posMs = migrated.startPositionMs,
                durMs = migrated.startDurationMs,
                shuffle = migrated.shuffle,
                repeat = migrated.repeat,
                autoplay = migrated.autoplayEnabled,
                sourceTitle = migrated.sourceTitle,
            )
            val idsCsv = migrated.songs.joinToString(",") { it.id.toString() }
            writeMutex.withLock {
                runCatching {
                    context.playbackDataStore.edit { dst ->
                        dst[KEY_CLEARED] = false
                        dst[KEY_QUEUE_IDS] = idsCsv
                        dst[KEY_CURRENT_ID] = migrated.songs[migrated.startIndex].id
                        dst[KEY_POSITION] = migrated.startPositionMs
                        dst[KEY_DURATION] = migrated.startDurationMs
                        dst[KEY_SHUFFLE] = migrated.shuffle
                        dst[KEY_REPEAT] = migrated.repeat.toLong()
                        dst[KEY_AUTOPLAY] = migrated.autoplayEnabled
                        dst[KEY_SNAPSHOT_JSON] = serialized
                    }
                }
                clearLegacyStores()
            }
            return@withContext migrated
        }

        null
    }

    suspend fun loadLegacyQueueFromIds(librarySongs: List<Song>): RestoredPlaybackSnapshot? = withContext(Dispatchers.IO) {
        if (librarySongs.isEmpty()) return@withContext null
        val prefs = runCatching { context.playbackDataStore.data.first() }.getOrNull() ?: return@withContext null
        if (prefs[KEY_CLEARED] == true) return@withContext null
        if (!prefs[KEY_SNAPSHOT_JSON].isNullOrBlank()) return@withContext null
        decodeLegacyQueueFromIds(
            idsRaw = prefs[KEY_QUEUE_IDS],
            librarySongs = librarySongs,
            savedId = prefs[KEY_CURRENT_ID],
            savedPos = prefs[KEY_POSITION],
            repeatPref = prefs[KEY_REPEAT],
            shuffle = prefs[KEY_SHUFFLE] ?: false,
            autoplay = prefs[KEY_AUTOPLAY] ?: true,
        )
    }

    private fun scheduleFlush(fullPayload: Boolean) {
        pendingPersistJob?.cancel()
        pendingPersistJob = scope.launch(Dispatchers.IO + NonCancellable) {
            writeMutex.withLock {
                val snap = latestSnapshot ?: return@withLock
                if (clearedState) return@withLock
                val serialized = if (fullPayload) {
                    serializeRestorePayload(
                        entries = snap.entries,
                        tiers = snap.tiers,
                        currentId = snap.currentId,
                        currentIndex = snap.currentIndex,
                        posMs = snap.posMs,
                        durMs = snap.durMs,
                        shuffle = snap.shuffle,
                        repeat = snap.repeat,
                        autoplay = snap.autoplay,
                        sourceTitle = snap.sourceTitle,
                    )
                } else null

                try {
                    context.playbackDataStore.edit { prefs ->
                        prefs[KEY_CLEARED] = false
                        prefs[KEY_QUEUE_IDS] = snap.queueIdsCsv
                        prefs[KEY_CURRENT_ID] = snap.currentId
                        prefs[KEY_POSITION] = snap.posMs
                        prefs[KEY_DURATION] = snap.durMs
                        prefs[KEY_SHUFFLE] = snap.shuffle
                        prefs[KEY_REPEAT] = snap.repeat.toLong()
                        prefs[KEY_AUTOPLAY] = snap.autoplay
                        if (serialized != null) {
                            prefs[KEY_SNAPSHOT_JSON] = serialized
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("PlaybackStatePersistence", "No se pudo persistir playbackDataStore", e)
                }
            }
        }
    }

    private suspend fun loadAndMigrateLegacySnapshot(
        resolveVideoId: (Song) -> String?,
    ): RestoredPlaybackSnapshot? {
        val legacyPrefs = context.getSharedPreferences(LEGACY_RESTORE_PREFS_NAME, Context.MODE_PRIVATE)
        if (legacyPrefs.getBoolean(KEY_PREF_CLEARED, false)) {
            clearLegacyStores()
            return null
        }
        val legacyFile = File(context.filesDir, LEGACY_RESTORE_QUEUE_FILE_NAME)
        val rawJson = if (legacyFile.exists()) {
            runCatching { legacyFile.readText(Charsets.UTF_8) }.getOrNull()
        } else null
        if (rawJson.isNullOrBlank()) return null

        val hasPrefOverride = legacyPrefs.contains(KEY_PREF_SONG_ID)
        return parseSnapshotJson(
            rawJson = rawJson,
            overrideSongId = if (hasPrefOverride) legacyPrefs.getLong(KEY_PREF_SONG_ID, Long.MIN_VALUE).takeIf { it != Long.MIN_VALUE } else null,
            overridePosMs = if (hasPrefOverride && legacyPrefs.contains(KEY_PREF_POS_MS)) legacyPrefs.getLong(KEY_PREF_POS_MS, 0L) else null,
            overrideDurMs = if (hasPrefOverride && legacyPrefs.contains(KEY_PREF_DUR_MS)) legacyPrefs.getLong(KEY_PREF_DUR_MS, 0L) else null,
            overrideShuffle = if (hasPrefOverride && legacyPrefs.contains(KEY_PREF_SHUFFLE)) legacyPrefs.getBoolean(KEY_PREF_SHUFFLE, false) else null,
            overrideRepeat = if (hasPrefOverride && legacyPrefs.contains(KEY_PREF_REPEAT)) legacyPrefs.getInt(KEY_PREF_REPEAT, Player.REPEAT_MODE_OFF) else null,
            overrideAutoplay = if (hasPrefOverride && legacyPrefs.contains(KEY_PREF_AUTOPLAY)) legacyPrefs.getBoolean(KEY_PREF_AUTOPLAY, true) else null,
            resolveVideoId = resolveVideoId,
        )
    }

    private fun clearLegacyStores() {
        runCatching {
            context.getSharedPreferences(LEGACY_RESTORE_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        }
        runCatching {
            val legacyFile = File(context.filesDir, LEGACY_RESTORE_QUEUE_FILE_NAME)
            if (legacyFile.exists()) legacyFile.delete()
            val legacyTmp = File(context.filesDir, "$LEGACY_RESTORE_QUEUE_FILE_NAME.tmp")
            if (legacyTmp.exists()) legacyTmp.delete()
        }
    }

    private suspend fun parseSnapshotJson(
        rawJson: String,
        overrideSongId: Long?,
        overridePosMs: Long?,
        overrideDurMs: Long?,
        overrideShuffle: Boolean?,
        overrideRepeat: Int?,
        overrideAutoplay: Boolean?,
        resolveVideoId: (Song) -> String?,
    ): RestoredPlaybackSnapshot? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val songsArray = root.optJSONArray("songs") ?: return null
        if (songsArray.length() == 0) return null

        val parsedSongs = ArrayList<Song>(songsArray.length())
        val parsedTiers = ArrayList<QueueTier>(songsArray.length())
        val parsedVideoIds = ArrayList<String?>(songsArray.length())
        val savedIdFromJson = root.optLong("currentId", Long.MIN_VALUE)
        val savedIndexFromJson = root.optInt("currentIndex", 0)

        var activeSongOriginalIndex = -1
        for (i in 0 until songsArray.length()) {
            val obj = songsArray.optJSONObject(i) ?: continue
            val songId = obj.optLong("id", 0L)
            val path = obj.optString("path", "")
            if (path.isBlank()) continue
            val vid = obj.optString("videoId", "").ifBlank { null }
            if (!vid.isNullOrBlank()) {
                cloudRepository.registerVideoId(vid)
            }

            val isHttp = path.startsWith("http:", ignoreCase = true) || path.startsWith("https:", ignoreCase = true)
            val isContent = path.startsWith("content:", ignoreCase = true)
            val isFileUri = path.startsWith("file:", ignoreCase = true)
            val checkPath = if (isFileUri) android.net.Uri.parse(path).path ?: path else path
            val isWatch = path.contains("youtube.com/watch") || path.contains("youtu.be/")
            val isRawVid = path.length in 8..15 && !isHttp && !isContent && !isFileUri && !path.contains("/")
            val isLocalFile = !isHttp && !isContent && !isWatch && !isRawVid && checkPath.startsWith("/")
            if (isLocalFile && !File(checkPath).exists()) continue

            if (songId == savedIdFromJson && activeSongOriginalIndex == -1) {
                activeSongOriginalIndex = parsedSongs.size
            }
            val tier = runCatching { QueueTier.valueOf(obj.optString("tier", QueueTier.CONTEXT.name)) }
                .getOrDefault(QueueTier.CONTEXT)

            parsedSongs.add(
                Song(
                    id = songId,
                    title = obj.optString("title", "Track"),
                    artist = obj.optString("artist", ""),
                    artistId = obj.optLong("artistId", 0L),
                    album = obj.optString("album", ""),
                    albumId = obj.optLong("albumId", 0L),
                    dateAdded = obj.optLong("dateAdded", 0L),
                    duration = obj.optLong("duration", 0L),
                    path = path,
                    thumbnailUrl = obj.optString("thumbnailUrl", "").ifBlank { null },
                )
            )
            parsedTiers.add(tier)
            parsedVideoIds.add(vid)
        }

        if (parsedSongs.isEmpty()) return null

        val prefIdx = if (overrideSongId != null && overrideSongId != Long.MIN_VALUE) {
            parsedSongs.indexOfFirst { it.id == overrideSongId }
        } else -1

        val finalIdx: Int
        val savedIdMatched: Boolean
        when {
            prefIdx >= 0 -> {
                finalIdx = prefIdx
                savedIdMatched = true
            }
            activeSongOriginalIndex >= 0 -> {
                finalIdx = activeSongOriginalIndex
                savedIdMatched = true
            }
            else -> {
                finalIdx = savedIndexFromJson.coerceIn(0, parsedSongs.lastIndex)
                savedIdMatched = false
            }
        }

        val rawPos = when {
            !savedIdMatched -> 0L
            prefIdx >= 0 && overridePosMs != null -> overridePosMs
            else -> root.optLong("positionMs", 0L)
        }.coerceAtLeast(0L)

        val rawDur = when {
            prefIdx >= 0 && overrideDurMs != null -> overrideDurMs
            else -> root.optLong("durationMs", 0L)
        }.coerceAtLeast(parsedSongs[finalIdx].duration)

        val activeVid = parsedVideoIds.getOrNull(finalIdx) ?: resolveVideoId(parsedSongs[finalIdx])
        if (!activeVid.isNullOrBlank()) {
            val offlineUri = runCatching { cacheDownloadRepository.get().getLocalFileUri(activeVid) }.getOrNull()
            if (offlineUri != null) {
                val offlinePath = offlineUri.path ?: offlineUri.toString()
                parsedSongs[finalIdx] = parsedSongs[finalIdx].copy(path = offlinePath)
            }
        }

        val shuffle = overrideShuffle ?: root.optBoolean("shuffle", false)
        val repeat = overrideRepeat ?: root.optInt("repeat", Player.REPEAT_MODE_OFF)
        val autoplay = overrideAutoplay ?: root.optBoolean("autoplay", true)

        return RestoredPlaybackSnapshot(
            songs = parsedSongs,
            tiers = parsedTiers,
            startIndex = finalIdx,
            startPositionMs = if (rawDur > 0L) rawPos.coerceAtMost(rawDur) else rawPos,
            startDurationMs = rawDur,
            shuffle = shuffle,
            repeat = repeat,
            autoplayEnabled = autoplay,
            sourceTitle = root.optString("sourceTitle", "").ifBlank { null },
            videoIds = parsedVideoIds,
        )
    }

    private fun serializeRestorePayload(
        entries: List<PersistedSongEntry>,
        tiers: List<QueueTier>,
        currentId: Long,
        currentIndex: Int,
        posMs: Long,
        durMs: Long,
        shuffle: Boolean,
        repeat: Int,
        autoplay: Boolean,
        sourceTitle: String?,
    ): String {
        val songsArray = JSONArray()
        val resolvedTiers = if (tiers.size == entries.size) tiers else List(entries.size) { QueueTier.CONTEXT }
        entries.forEachIndexed { idx, entry ->
            val song = entry.song
            songsArray.put(
                JSONObject().apply {
                    put("id", song.id)
                    put("title", song.title)
                    put("artist", song.artist)
                    put("artistId", song.artistId)
                    put("album", song.album)
                    put("albumId", song.albumId)
                    put("dateAdded", song.dateAdded)
                    put("duration", song.duration)
                    put("path", song.path)
                    if (!song.thumbnailUrl.isNullOrBlank()) put("thumbnailUrl", song.thumbnailUrl)
                    if (!entry.videoId.isNullOrBlank()) put("videoId", entry.videoId)
                    put("tier", resolvedTiers[idx].name)
                }
            )
        }
        return JSONObject().apply {
            put("version", 2)
            put("currentId", currentId)
            put("currentIndex", currentIndex)
            put("positionMs", posMs.coerceAtLeast(0L))
            put("durationMs", durMs.coerceAtLeast(0L))
            put("shuffle", shuffle)
            put("repeat", repeat)
            put("autoplay", autoplay)
            if (!sourceTitle.isNullOrBlank()) put("sourceTitle", sourceTitle)
            put("songs", songsArray)
        }.toString()
    }

    companion object {
        // Clave pública en `playback_state` DataStore consumida también por BluetoothReceiver.
        val KEY_QUEUE_IDS = stringPreferencesKey("queue_ids")
        private val KEY_CURRENT_ID = longPreferencesKey("current_id")
        private val KEY_POSITION = longPreferencesKey("position_ms")
        private val KEY_DURATION = longPreferencesKey("duration_ms")
        private val KEY_SHUFFLE = booleanPreferencesKey("shuffle_enabled")
        private val KEY_REPEAT = longPreferencesKey("repeat_mode")
        private val KEY_AUTOPLAY = booleanPreferencesKey("autoplay_enabled")
        private val KEY_CLEARED = booleanPreferencesKey("cleared")
        private val KEY_SNAPSHOT_JSON = stringPreferencesKey("state_snapshot_json")

        // Claves heredadas usadas exclusivamente en migración única de arranque.
        private const val LEGACY_RESTORE_PREFS_NAME = "soundly_playback_restore"
        private const val LEGACY_RESTORE_QUEUE_FILE_NAME = "playback_state_v2.json"
        private const val KEY_PREF_SONG_ID = "current_song_id"
        private const val KEY_PREF_POS_MS = "position_ms"
        private const val KEY_PREF_DUR_MS = "duration_ms"
        private const val KEY_PREF_SHUFFLE = "shuffle"
        private const val KEY_PREF_REPEAT = "repeat"
        private const val KEY_PREF_AUTOPLAY = "autoplay"
        private const val KEY_PREF_CLEARED = "cleared"

        internal fun encodeQueueIdsCsv(entries: List<PersistedSongEntry>): String =
            entries.joinToString(",") { it.song.id.toString() }

        internal fun createPersistSnapshot(
            entries: List<PersistedSongEntry>,
            tiers: List<QueueTier>,
            currentId: Long,
            currentIndex: Int,
            posMs: Long,
            durMs: Long,
            shuffle: Boolean,
            repeat: Int,
            autoplay: Boolean,
            sourceTitle: String?,
        ): PlaybackPersistSnapshot {
            val safeTiers = if (tiers.size == entries.size) tiers else List(entries.size) { QueueTier.CONTEXT }
            return PlaybackPersistSnapshot(
                entries = entries,
                tiers = safeTiers,
                currentId = currentId,
                currentIndex = currentIndex.coerceIn(0, entries.lastIndex),
                posMs = posMs.coerceAtLeast(0L),
                durMs = durMs.coerceAtLeast(0L),
                shuffle = shuffle,
                repeat = repeat,
                autoplay = autoplay,
                sourceTitle = sourceTitle,
                queueIdsCsv = encodeQueueIdsCsv(entries),
            )
        }

        internal fun updateSnapshotPosition(
            prev: PlaybackPersistSnapshot,
            currentId: Long,
            posMs: Long,
            durMs: Long,
            shuffle: Boolean,
            repeat: Int,
            autoplay: Boolean,
        ): PlaybackPersistSnapshot {
            val newIndex = prev.entries.indexOfFirst { it.song.id == currentId }
                .takeIf { it >= 0 }
                ?: prev.currentIndex
            return prev.copy(
                currentId = currentId,
                currentIndex = newIndex,
                posMs = posMs.coerceAtLeast(0L),
                durMs = maxOf(durMs.coerceAtLeast(0L), prev.entries.getOrNull(newIndex)?.song?.duration ?: 0L),
                shuffle = shuffle,
                repeat = repeat,
                autoplay = autoplay,
            )
        }

        internal fun decodeLegacyQueueFromIds(
            idsRaw: String?,
            librarySongs: List<Song>,
            savedId: Long?,
            savedPos: Long?,
            repeatPref: Long?,
            shuffle: Boolean,
            autoplay: Boolean,
        ): RestoredPlaybackSnapshot? {
            if (idsRaw.isNullOrBlank() || librarySongs.isEmpty()) return null
            val byId = librarySongs.associateBy { it.id }
            val restored = idsRaw.split(",").mapNotNull { idStr -> idStr.trim().toLongOrNull()?.let(byId::get) }
            if (restored.isEmpty()) return null

            val effectiveId = savedId ?: restored.first().id
            val startIdx = restored.indexOfFirst { it.id == effectiveId }.coerceAtLeast(0)
            val clampedPos = (savedPos ?: 0L).coerceAtLeast(0L)
            val startSong = restored[startIdx]
            val clampedPosToDur = if (startSong.duration > 0L) clampedPos.coerceAtMost(startSong.duration) else clampedPos
            val repeat = when (repeatPref) {
                1L -> Player.REPEAT_MODE_ONE
                2L -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
            return RestoredPlaybackSnapshot(
                songs = restored,
                tiers = List(restored.size) { QueueTier.CONTEXT },
                startIndex = startIdx,
                startPositionMs = clampedPosToDur,
                startDurationMs = startSong.duration.coerceAtLeast(0L),
                shuffle = shuffle,
                repeat = repeat,
                autoplayEnabled = autoplay,
                sourceTitle = null,
                videoIds = List(restored.size) { null },
            )
        }
    }
}
