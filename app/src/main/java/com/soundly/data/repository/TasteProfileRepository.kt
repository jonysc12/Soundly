package com.soundly.data.repository

import android.content.Context
import android.util.LruCache
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.local.CloudTrackEntity
import com.soundly.data.model.Song
import com.soundly.data.spotify.LocalCloudPlaylistStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln

/**
 * Construye y mantiene un perfil local de gustos musicales (artistas, pistas, señales implícitas
 * y perfil acústico Crossmix) para personalizar Soundly Cloud en modo Invitado (Guest) y el
 * catálogo local en modo Offline sin depender de cuenta de Google/YouTube.
 */
@Singleton
class TasteProfileRepository @Inject constructor(
    private val musicRepository: MusicRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val localCloudPlaylistStore: LocalCloudPlaylistStore,
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cacheDir = File(context.cacheDir, "crossmix-analysis-v2")
    private val vibeCache = LruCache<String, CachedVibeHolder>(128)
    private val prefetchInFlight = Collections.synchronizedSet(HashSet<String>())

    private class CachedVibeHolder(
        val vibe: TrackVibeFeatures?,
        val cachedAtMs: Long = System.currentTimeMillis(),
    ) {
        fun isExpired(now: Long = System.currentTimeMillis()): Boolean =
            vibe == null && (now - cachedAtMs > NEGATIVE_CACHE_TTL_MS)
    }

    private data class BaseProfileComputation(
        val profile: LocalTasteProfile,
        val positiveSongIds: List<Long>,
        val localSongsById: Map<Long, Song>,
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val tasteProfile: StateFlow<LocalTasteProfile> = musicRepository.activeProfileScopeFlow
        .flatMapLatest { scopeKey ->
            observeTasteProfileForScope(
                profileId = scopeKey,
                includeSubscriptions = scopeKey != PROFILE_SCOPE_OFFLINE,
                accountIdOrNull = scopeKey.takeUnless {
                    it == PROFILE_SCOPE_GUEST || it == PROFILE_SCOPE_OFFLINE
                },
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, LocalTasteProfile())

    fun observeTasteProfileForScope(
        profileId: String,
        includeSubscriptions: Boolean,
        accountIdOrNull: String?,
    ): Flow<LocalTasteProfile> = combine(
        musicRepository.observePlayHistory(profileId),
        musicRepository.observeRecentTasteSignals(profileId),
        musicRepository.observeFavoriteSongIds(profileId),
        musicRepository.observeFavoriteArtistIds(profileId),
        if (includeSubscriptions) subscriptionRepository.observeSubscriptionsForScope(accountIdOrNull) else flowOf(emptyList()),
        localCloudPlaylistStore.playlistsForProfile(profileId),
        musicRepository.observeCloudTracks(),
        musicRepository.libraryCatalogFlow,
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        val history = args[0] as List<com.soundly.data.local.PlayHistoryEntity>
        @Suppress("UNCHECKED_CAST")
        val signals = args[1] as List<com.soundly.data.local.TasteSignalEntity>
        @Suppress("UNCHECKED_CAST")
        val favoriteSongs = args[2] as Set<Long>
        @Suppress("UNCHECKED_CAST")
        val favoriteArtistIds = args[3] as Set<Long>
        @Suppress("UNCHECKED_CAST")
        val subscriptions = args[4] as List<ArtistSubscription>
        @Suppress("UNCHECKED_CAST")
        val localCloudPlaylists = args[5] as List<com.soundly.data.spotify.LocalCloudPlaylist>
        @Suppress("UNCHECKED_CAST")
        val cloudTracks = args[6] as Map<Long, CloudTrackEntity>
        val catalog = args[7] as com.soundly.data.model.LibraryCatalog

        val computed = buildProfileBase(
            history = history,
            signals = signals,
            favoriteSongs = favoriteSongs,
            favoriteArtistIds = favoriteArtistIds,
            subscriptions = subscriptions,
            localCloudPlaylists = localCloudPlaylists,
            cloudTracks = cloudTracks,
            catalog = catalog,
        )
        val targetVibe = withContext(Dispatchers.IO) {
            computeTargetVibe(computed.positiveSongIds, computed.localSongsById)
        }
        computed.profile.copy(targetVibe = targetVibe)
    }.flowOn(Dispatchers.Default)

    private fun buildProfileBase(
        history: List<com.soundly.data.local.PlayHistoryEntity>,
        signals: List<com.soundly.data.local.TasteSignalEntity>,
        favoriteSongs: Set<Long>,
        favoriteArtistIds: Set<Long>,
        subscriptions: List<ArtistSubscription>,
        localCloudPlaylists: List<com.soundly.data.spotify.LocalCloudPlaylist>,
        cloudTracks: Map<Long, CloudTrackEntity>,
        catalog: com.soundly.data.model.LibraryCatalog,
    ): BaseProfileComputation {
        val localSongsById = catalog.songs.associateBy { it.id }
        val artistScores = HashMap<String, Float>()
        val songScores = HashMap<Long, Float>()
        val favoriteArtistNames = HashSet<String>()
        val now = System.currentTimeMillis()

        fun addArtistWeight(rawArtist: String, weight: Float) {
            CatalogAdaptationScorer.extractSplitArtists(rawArtist).forEach { norm ->
                artistScores[norm] = (artistScores[norm] ?: 0f) + weight
            }
        }

        history.forEach { entry ->
            val ageDays = ((now - entry.lastPlayedAt).coerceAtLeast(0L) / 86_400_000.0).toFloat()
            val recencyFactor = 1f / (1f + ageDays * 0.12f)
            val freqBoost = (1f + ln(entry.playCount.coerceAtLeast(1).toFloat()))
            val weight = freqBoost * recencyFactor * 1.5f
            songScores[entry.songId] = (songScores[entry.songId] ?: 0f) + weight
            val artist = localSongsById[entry.songId]?.artist ?: cloudTracks[entry.songId]?.artist.orEmpty()
            if (artist.isNotBlank()) addArtistWeight(artist, weight)
        }

        signals.forEach { sig ->
            val ageDays = ((now - sig.timestamp).coerceAtLeast(0L) / 86_400_000.0).toFloat()
            val decay = 1f / (1f + ageDays * 0.15f)
            val delta = sig.weight * decay
            songScores[sig.songId] = (songScores[sig.songId] ?: 0f) + delta
            if (sig.artist.isNotBlank()) addArtistWeight(sig.artist, delta * 0.7f)
        }

        favoriteSongs.forEach { songId ->
            songScores[songId] = (songScores[songId] ?: 0f) + 4.0f
            val artist = localSongsById[songId]?.artist ?: cloudTracks[songId]?.artist.orEmpty()
            if (artist.isNotBlank()) {
                addArtistWeight(artist, 3.0f)
                favoriteArtistNames.addAll(CatalogAdaptationScorer.extractSplitArtists(artist))
            }
        }

        catalog.artists.forEach { artist ->
            if (artist.id in favoriteArtistIds) {
                val norm = CatalogAdaptationScorer.normalizeArtist(artist.name)
                if (norm.isNotBlank()) {
                    favoriteArtistNames += norm
                    artistScores[norm] = (artistScores[norm] ?: 0f) + 5.0f
                }
            }
        }

        subscriptions.forEach { sub ->
            val norm = CatalogAdaptationScorer.normalizeArtist(sub.name)
            if (norm.isNotBlank()) {
                favoriteArtistNames += norm
                artistScores[norm] = (artistScores[norm] ?: 0f) + 4.5f
            }
        }

        localCloudPlaylists.forEach { lp ->
            lp.songs.take(40).forEach { song ->
                val sid = song.id.hashCode().toLong()
                songScores[sid] = (songScores[sid] ?: 0f) + 1.8f
                if (song.artist.isNotBlank()) addArtistWeight(song.artist, 1.2f)
            }
        }

        val suppressedSongIds = songScores.entries
            .asSequence()
            .filter { (_, score) -> score <= -1.2f }
            .map { it.key }
            .toSet()

        val topArtists = artistScores.entries
            .asSequence()
            .filter { it.value > 0.3f }
            .sortedByDescending { it.value }
            .take(12)
            .map { it.key }
            .toList()

        val positiveSongIds = songScores.entries
            .asSequence()
            .filter { it.value > 0.5f }
            .sortedByDescending { it.value }
            .take(25)
            .map { it.key }
            .toList()

        val hasPersonal = history.isNotEmpty() ||
            favoriteSongs.isNotEmpty() ||
            subscriptions.isNotEmpty() ||
            localCloudPlaylists.isNotEmpty() ||
            favoriteArtistIds.isNotEmpty()

        return BaseProfileComputation(
            profile = LocalTasteProfile(
                artistScores = artistScores,
                songScores = songScores,
                suppressedSongIds = suppressedSongIds,
                favoriteArtistNames = favoriteArtistNames,
                topArtistsRanked = topArtists,
                targetVibe = null,
                hasPersonalData = hasPersonal,
            ),
            positiveSongIds = positiveSongIds,
            localSongsById = localSongsById,
        )
    }

    /** Lee la caché Crossmix de un song desde memoria sin bloquear en disco; si falta, pre-carga en IO. */
    fun getCachedVibe(song: Song): TrackVibeFeatures? {
        val byId = getCachedVibeMemoryOnly(song.id.toString())
        if (byId != null) return byId
        if (song.path.isNotBlank()) {
            getCachedVibeMemoryOnly(song.path)?.let { return it }
        }
        prefetchVibeAsync(song)
        return null
    }

    private fun getCachedVibeMemoryOnly(mediaId: String): TrackVibeFeatures? {
        synchronized(vibeCache) {
            val holder = vibeCache.get(mediaId) ?: return null
            if (holder.isExpired()) {
                vibeCache.remove(mediaId)
                return null
            }
            return holder.vibe
        }
    }

    private fun prefetchVibeAsync(song: Song) {
        val key = song.id.toString()
        val alreadyInCache = synchronized(vibeCache) {
            val idHolder = vibeCache.get(key)
            val idValid = idHolder != null && !idHolder.isExpired()
            val pathValid = song.path.isBlank() || vibeCache.get(song.path)?.let { !it.isExpired() } == true
            idValid && pathValid
        }
        if (alreadyInCache) return
        if (!prefetchInFlight.add(key)) return
        scope.launch(Dispatchers.IO) {
            try {
                if (readCachedVibeByKeyOnIo(key) == null && song.path.isNotBlank()) {
                    readCachedVibeByKeyOnIo(song.path)
                }
            } finally {
                prefetchInFlight.remove(key)
            }
        }
    }

    private fun computeTargetVibe(
        songIds: List<Long>,
        localSongsById: Map<Long, Song>,
    ): TrackVibeFeatures? {
        val vibes = songIds.mapNotNull { id ->
            readCachedVibeByKeyOnIo(id.toString())
                ?: localSongsById[id]?.path?.takeIf { it.isNotBlank() }?.let(::readCachedVibeByKeyOnIo)
        }
        if (vibes.isEmpty()) return null
        val n = vibes.size.toFloat()
        val bpms = vibes.mapNotNull { it.bpm }
        return TrackVibeFeatures(
            bpm = if (bpms.isNotEmpty()) bpms.average().toFloat() else null,
            energy = vibes.sumOf { it.energy.toDouble() }.toFloat() / n,
            danceability = vibes.sumOf { it.danceability.toDouble() }.toFloat() / n,
            brightness = vibes.sumOf { it.brightness.toDouble() }.toFloat() / n,
            bassWeight = vibes.sumOf { it.bassWeight.toDouble() }.toFloat() / n,
            minor = vibes.count { it.minor } * 2 > vibes.size,
        )
    }

    /**
     * Genera semillas para [CloudRepository.tasteShelves] a partir de canciones cloud locales,
     * suscripciones, playlists importadas o historial offline (fundamental para modo Invitado).
     */
    suspend fun getCloudTasteSeeds(limit: Int = 6): List<CloudHomeItem> = withContext(Dispatchers.IO) {
        val profile = tasteProfile.value
        val cloudTracks = musicRepository.observeCloudTracks().let { flow ->
            (flow as? StateFlow<Map<Long, CloudTrackEntity>>)?.value.orEmpty()
        }
        val activeScope = musicRepository.currentProfileScope()
        val favorites = musicRepository.favoriteSongIdsFlow.value
        val subs = subscriptionRepository.subscriptions.value
        val localCloudSongs = localCloudPlaylistStore.playlistsFlow.value
            .filter { it.profileId == activeScope }
            .flatMap { it.songs }

        val seeds = LinkedHashMap<String, CloudHomeItem>()
        val seenArtists = HashSet<String>()

        fun tryAddTrackSeed(
            videoId: String,
            title: String,
            artist: String,
            thumbnailUrl: String,
        ) {
            if (videoId.isBlank() || videoId.hashCode().toLong().toString() == videoId) return
            val artistKey = CatalogAdaptationScorer.normalizeArtist(artist).ifBlank { videoId }
            if (seenArtists.add(artistKey) && seeds.size < limit) {
                seeds[videoId] = CloudHomeItem(
                    id = videoId,
                    title = title,
                    subtitle = artist,
                    thumbnailUrl = thumbnailUrl,
                    type = ResultType.SONG,
                    videoUrl = "https://www.youtube.com/watch?v=$videoId",
                )
            }
        }

        // 1. Pistas cloud reproducidas / con like ordenadas por afinidad local
        cloudTracks.values
            .sortedByDescending {
                (profile.songScores[it.songId] ?: 0f) + if (it.songId in favorites) 4f else 0f
            }
            .forEach { ct ->
                tryAddTrackSeed(ct.videoId, ct.title, ct.artist, ct.thumbnailUrl)
            }

        // 2. Canciones de playlists importadas localmente
        localCloudSongs.forEach { song ->
            tryAddTrackSeed(song.id, song.title, song.artist, song.thumbnailUrl)
        }

        // 3. Artistas suscritos localmente
        subs.forEach { sub ->
            if (seeds.size < limit && sub.id.isNotBlank()) {
                val artistKey = CatalogAdaptationScorer.normalizeArtist(sub.name)
                if (seenArtists.add(artistKey)) {
                    seeds[sub.id] = CloudHomeItem(
                        id = sub.id,
                        title = sub.name,
                        subtitle = sub.name,
                        thumbnailUrl = sub.thumbnailUrl,
                        type = ResultType.ARTIST,
                    )
                }
            }
        }

        seeds.values.take(limit)
    }

    /**
     * Canciones online que mejor representan los gustos del perfil activo, de más a menos afines.
     * Solo cuenta lo que tiene señales a favor: favoritos, reproducciones y playlists guardadas.
     */
    suspend fun getTasteTracks(limit: Int = 60): List<TasteTrack> = withContext(Dispatchers.IO) {
        val profile = tasteProfile.value
        val favorites = musicRepository.favoriteSongIdsFlow.value
        val scopeId = musicRepository.currentProfileScope()
        val cloudTracks = (musicRepository.observeCloudTracks() as? StateFlow<Map<Long, CloudTrackEntity>>)?.value.orEmpty()

        val tracks = LinkedHashMap<String, TasteTrack>()
        cloudTracks.values.forEach { track ->
            val favorite = track.songId in favorites
            val score = (profile.songScores[track.songId] ?: 0f) + if (favorite) FAVORITE_TRACK_BONUS else 0f
            // Sin el identificador real del vídeo solo queda su hash, que no sirve para pedir la radio.
            val hasRealId = track.videoId.isNotBlank() && track.videoId.hashCode().toLong() == track.songId
            if (score > MIN_TASTE_SCORE && hasRealId && track.songId !in profile.suppressedSongIds) {
                tracks[track.videoId] = TasteTrack(
                    song = CloudSong(
                        id = track.videoId,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        duration = "",
                        thumbnailUrl = track.thumbnailUrl,
                        streamUrl = null,
                        videoUrl = track.videoUrl,
                        durationSeconds = track.durationMs / 1000L,
                    ),
                    score = score,
                )
            }
        }
        localCloudPlaylistStore.playlistsFlow.value
            .filter { it.profileId == scopeId }
            .flatMap { it.songs }
            .forEach { song ->
                val songId = song.id.hashCode().toLong()
                if (song.id.isNotBlank() && song.id !in tracks && songId !in profile.suppressedSongIds) {
                    tracks[song.id] = TasteTrack(song, profile.songScores[songId] ?: MIN_TASTE_SCORE)
                }
            }
        tracks.values.sortedByDescending { it.score }.take(limit)
    }

    /** Construye una estantería inmediata para Guest usando lo ya escuchado o guardado en local. */
    fun synthesizeGuestMixSection(profile: LocalTasteProfile): CloudHomeSection? {
        if (!profile.hasPersonalData) return null
        val cloudTracks = musicRepository.observeCloudTracks()
        val trackMap = (cloudTracks as? StateFlow<Map<Long, CloudTrackEntity>>)?.value.orEmpty()
        val favorites = musicRepository.favoriteSongIdsFlow.value
        val items = trackMap.values
            .asSequence()
            .filterNot { it.songId in profile.suppressedSongIds }
            .sortedByDescending {
                (profile.songScores[it.songId] ?: 0f) + if (it.songId in favorites) 3.5f else 0f
            }
            .map { ct ->
                CloudHomeItem(
                    id = ct.videoId,
                    title = ct.title,
                    subtitle = ct.artist,
                    thumbnailUrl = ct.thumbnailUrl,
                    type = ResultType.SONG,
                    videoUrl = ct.videoUrl,
                )
            }
            .distinctBy { it.id }
            .take(14)
            .toList()

        if (items.size < 2) return null
        return CloudHomeSection(
            title = "Tu mezcla en modo Invitado",
            items = items,
            pageName = "GUEST_LOCAL",
        )
    }

    suspend fun clearGuestTasteData() {
        musicRepository.clearLocalTasteHistory(PROFILE_SCOPE_GUEST)
        subscriptionRepository.clearGuestSubscriptions()
        localCloudPlaylistStore.clearForProfile(PROFILE_SCOPE_GUEST)
    }

    private fun readCachedVibeByKeyOnIo(mediaId: String): TrackVibeFeatures? {
        synchronized(vibeCache) {
            val existing = vibeCache.get(mediaId)
            if (existing != null) {
                if (!existing.isExpired()) return existing.vibe
                vibeCache.remove(mediaId)
            }
        }
        if (!cacheDir.exists()) return null

        val digest = MessageDigest.getInstance("SHA-256").digest(mediaId.toByteArray())
        val file = File(cacheDir, digest.joinToString("") { "%02x".format(it) })
        if (!file.exists()) {
            synchronized(vibeCache) {
                vibeCache.put(mediaId, CachedVibeHolder(null))
            }
            return null
        }

        val parsed: TrackVibeFeatures?
        try {
            parsed = DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
                val version = input.readInt()
                if (version != CROSSMIX_CACHE_VERSION) return@use null
                input.readLong() // analyzedMs
                input.readBoolean() // complete
                val bpm = input.readFloat().takeUnless { it.isNaN() }
                input.readFloat() // bpmConfidence
                skipLongArray(input)
                skipIntArray(input)
                skipIntArray(input)
                input.readUTF() // key
                input.readFloat() // keyConfidence
                input.readLong() // leadingSilenceEndMs
                input.readLong() // trailingSilenceStartMs
                skipFloatArray(input) // energy
                skipFloatArray(input) // bass
                skipFloatArray(input) // brightness
                TrackVibeFeatures(
                    bpm = bpm,
                    energy = input.readFloat(),
                    danceability = input.readFloat(),
                    brightness = input.readFloat(),
                    bassWeight = input.readFloat(),
                    minor = input.readBoolean(),
                )
            }
        } catch (_: IOException) {
            // Fallo transitorio de I/O (p. ej. archivo siendo escrito): no envenenar la caché con null.
            return null
        } catch (_: Exception) {
            return null
        }

        synchronized(vibeCache) {
            vibeCache.put(mediaId, CachedVibeHolder(parsed))
        }
        return parsed
    }

    private fun skipLongArray(input: DataInputStream) {
        val count = input.readInt().coerceIn(0, MAX_CROSSMIX_ARRAY)
        skipExactly(input, count.toLong() * 8L)
    }

    private fun skipIntArray(input: DataInputStream) {
        val count = input.readInt().coerceIn(0, MAX_CROSSMIX_ARRAY)
        skipExactly(input, count.toLong() * 4L)
    }

    private fun skipFloatArray(input: DataInputStream) {
        val count = input.readInt().coerceIn(0, MAX_CROSSMIX_ARRAY)
        skipExactly(input, count.toLong() * 4L)
    }

    private fun skipExactly(input: DataInputStream, bytes: Long) {
        var remaining = bytes
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped <= 0L) {
                if (input.read() < 0) throw EOFException("Unexpected EOF skipping crossmix cache")
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }

    private companion object {
        const val CROSSMIX_CACHE_VERSION = 6
        const val MAX_CROSSMIX_ARRAY = 200_000
        const val NEGATIVE_CACHE_TTL_MS = 60_000L
        const val FAVORITE_TRACK_BONUS = 4f
        const val MIN_TASTE_SCORE = 0.5f
    }
}
