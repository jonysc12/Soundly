package com.soundly.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.soundly.cloud.deriveSharedHttpClient
import com.soundly.player.lyrics.AppleMusicTokenCache
import com.soundly.player.lyrics.LyricsProviders
import com.soundly.player.lyrics.LyricsSource
import com.soundly.player.lyrics.toUiState
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class LyricsRepository(private val context: Context) {

    companion object {
        private const val TAG = "LyricsRepository"
        private const val LRCLIB_BASE_URL = "https://lrclib.net/api"
        private const val MAX_MEMORY_CACHE_SIZE = 64
        internal const val MAX_EMBEDDED_LYRICS_BYTES = 4 * 1024 * 1024
        private val SUPPORTED_SIDECAR_EXTENSIONS = listOf("lrc", "elrc", "ttml", "txt")
        private val AUDIO_EXTENSIONS = setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "wma", "mp4", "alac")
        private val TEXT_LYRICS_KEYS = listOf(
            "lyrics",
            "unsyncedlyrics",
            "syncedlyrics",
            "lyric",
            "unsynced lyric",
            "synced lyric",
            "lrc",
            "elrc",
            "karaoke"
        )
        private val lineTimestampRegex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]""")
        private val wordTimestampRegex = Regex("""<(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?>""")

        internal data class EmbeddedLyricsPayload(
            val content: String,
            val formatHint: LyricsFormat,
            val score: Int,
        )

        internal fun buildCacheKey(
            audioFile: File?,
            audioUri: Uri?,
            videoId: String?,
            title: String,
            artist: String
        ): String {
            val normalizedTitle = title.trim().lowercase(Locale.ROOT)
            val normalizedArtist = artist.trim().lowercase(Locale.ROOT)
            val fileKey = audioFile?.absolutePath
            val stableSourceKey = when {
                fileKey != null -> "file:$fileKey"
                !videoId.isNullOrBlank() -> "vid:${videoId.trim()}"
                normalizedTitle.isNotBlank() || normalizedArtist.isNotBlank() -> null
                else -> audioUri?.toString()?.let { "uri:$it" }
            }
            return listOfNotNull(stableSourceKey, normalizedTitle, normalizedArtist).joinToString("|")
        }

        internal fun extractEmbeddedLyricsFromStream(stream: InputStream): EmbeddedLyricsPayload? =
            stream.use { input ->
                val header = ByteArray(10)
                if (!readFully(input, header, 0, header.size)) return@use null
                if (!header.copyOfRange(0, 3).contentEquals(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte()))) {
                    return@use null
                }

                val version = header[3].toInt() and 0xFF
                val flags = header[5].toInt() and 0xFF
                val tagSize = decodeSynchsafeInt(header, 6)
                if (tagSize <= 0 || tagSize > MAX_EMBEDDED_LYRICS_BYTES) {
                    if (tagSize > MAX_EMBEDDED_LYRICS_BYTES) {
                        runCatching { Log.w(TAG, "Omitiendo tag ID3 corrupto/sobredimensionado ($tagSize bytes)") }
                    }
                    return@use null
                }

                val tagData = ByteArray(tagSize)
                if (!readFully(input, tagData, 0, tagSize)) return@use null

                val normalizedTagData = if ((flags and 0x80) != 0) removeUnsynchronization(tagData) else tagData

                var offset = skipExtendedHeader(normalizedTagData, version, flags)
                var bestCandidate: EmbeddedLyricsPayload? = null
                while (offset + 10 <= normalizedTagData.size) {
                    val frameId = normalizedTagData.decodeToString(offset, offset + 4)
                    if (frameId.all { it == '\u0000' }) break

                    val frameSize = decodeFrameSize(normalizedTagData, offset + 4, version)
                    if (frameSize <= 0 || frameSize > normalizedTagData.size - offset - 10) break
                    val frameFlags = normalizedTagData.copyOfRange(offset + 8, offset + 10)
                    val frameData = normalizedTagData.copyOfRange(offset + 10, offset + 10 + frameSize)
                    val preparedFrameData = prepareFrameData(frameData, frameFlags, version)

                    val candidate = when (frameId) {
                        "USLT" -> parseUsltFrame(preparedFrameData)
                        "SYLT" -> parseSyltFrame(preparedFrameData)
                        "TXXX" -> parseTxxxFrame(preparedFrameData)
                        "COMM" -> parseCommentFrame(preparedFrameData)
                        else -> null
                    }

                    if (candidate != null && candidate.score > (bestCandidate?.score ?: Int.MIN_VALUE)) {
                        bestCandidate = candidate
                    }

                    offset += 10 + frameSize
                }
                bestCandidate
            }

        private fun detectEmbeddedFormatHint(content: String): LyricsFormat = when {
            content.contains("<tt", ignoreCase = true) -> LyricsFormat.TTML
            lineTimestampRegex.containsMatchIn(content) && wordTimestampRegex.containsMatchIn(content) -> LyricsFormat.ELRC
            lineTimestampRegex.containsMatchIn(content) -> LyricsFormat.LRC
            else -> LyricsFormat.PLAIN
        }

        private fun parseUsltFrame(frameData: ByteArray): EmbeddedLyricsPayload? {
            if (frameData.size < 5) return null
            val encoding = frameData[0].toInt() and 0xFF
            val descriptorStart = 4
            val descriptorEnd = findTerminator(frameData, descriptorStart, encoding) ?: return null
            val lyricsStart = descriptorEnd + terminatorLength(encoding)
            if (lyricsStart >= frameData.size) return null
            val lyrics = decodeText(frameData, lyricsStart, frameData.size, encoding).trim()
            if (lyrics.isBlank()) return null
            return EmbeddedLyricsPayload(
                content = lyrics,
                formatHint = detectEmbeddedFormatHint(lyrics),
                score = if (lineTimestampRegex.containsMatchIn(lyrics)) 3 else 2
            )
        }

        private fun parseTxxxFrame(frameData: ByteArray): EmbeddedLyricsPayload? {
            if (frameData.isEmpty()) return null
            val encoding = frameData[0].toInt() and 0xFF
            val descriptionEnd = findTerminator(frameData, 1, encoding) ?: return null
            val description = decodeText(frameData, 1, descriptionEnd, encoding).trim().lowercase(Locale.US)
            val valueStart = descriptionEnd + terminatorLength(encoding)
            if (valueStart >= frameData.size) return null
            val value = decodeText(frameData, valueStart, frameData.size, encoding).trim()
            if (value.isBlank()) return null
            val looksLikeLyrics = description.contains("lyric") || description.contains("lrc") || description.contains("ttml")
            if (!looksLikeLyrics) return null
            return EmbeddedLyricsPayload(
                content = value,
                formatHint = detectEmbeddedFormatHint(value),
                score = 1
            )
        }

        private fun parseCommentFrame(frameData: ByteArray): EmbeddedLyricsPayload? {
            if (frameData.size < 5) return null
            val encoding = frameData[0].toInt() and 0xFF
            val descriptionStart = 4
            val descriptionEnd = findTerminator(frameData, descriptionStart, encoding) ?: return null
            val description = decodeText(frameData, descriptionStart, descriptionEnd, encoding).trim().lowercase(Locale.US)
            val textStart = descriptionEnd + terminatorLength(encoding)
            if (textStart >= frameData.size) return null
            val text = decodeText(frameData, textStart, frameData.size, encoding).trim()
            if (text.isBlank()) return null
            val looksLikeLyrics = description.contains("lyric") || description.contains("karaoke") || lineTimestampRegex.containsMatchIn(text)
            if (!looksLikeLyrics) return null
            return EmbeddedLyricsPayload(
                content = text,
                formatHint = detectEmbeddedFormatHint(text),
                score = if (lineTimestampRegex.containsMatchIn(text)) 2 else 1
            )
        }

        private fun parseSyltFrame(frameData: ByteArray): EmbeddedLyricsPayload? {
            if (frameData.size < 7) return null
            val encoding = frameData[0].toInt() and 0xFF
            val timeStampFormat = frameData[4].toInt() and 0xFF
            val contentType = frameData[5].toInt() and 0xFF
            if (contentType != 1 && contentType != 0) return null
            // Formato 1 = frames MPEG (no son milisegundos); no se puede convertir sin tasa de frames.
            if (timeStampFormat != 2) return null

            val descriptionEnd = findTerminator(frameData, 6, encoding) ?: return null
            var cursor = descriptionEnd + terminatorLength(encoding)
            val builder = StringBuilder()

            while (cursor < frameData.size) {
                val textEnd = findTerminator(frameData, cursor, encoding) ?: break
                val chunk = decodeText(frameData, cursor, textEnd, encoding).trim()
                val timeStart = textEnd + terminatorLength(encoding)
                if (timeStart + 4 > frameData.size) break
                val timestampRaw = ByteBuffer.wrap(frameData, timeStart, 4).order(ByteOrder.BIG_ENDIAN).int.toLong()
                val timestampMs = ByteBuffer.wrap(frameData, timeStart, 4).order(ByteOrder.BIG_ENDIAN).int.toLong()
                if (timestampMs < 0L) break
                if (chunk.isNotBlank()) {
                    if (builder.isNotEmpty()) builder.append('\n')
                    builder.append(formatAsLrcTimestamp(timestampMs)).append(chunk)
                }
                cursor = timeStart + 4
            }

            val content = builder.toString().trim()
            if (content.isBlank()) return null
            return EmbeddedLyricsPayload(
                content = content,
                formatHint = LyricsFormat.LRC,
                score = 4
            )
        }

        private fun decodeSynchsafeInt(data: ByteArray, start: Int): Int =
            ((data[start].toInt() and 0x7F) shl 21) or
                ((data[start + 1].toInt() and 0x7F) shl 14) or
                ((data[start + 2].toInt() and 0x7F) shl 7) or
                (data[start + 3].toInt() and 0x7F)

        private fun decodeFrameSize(data: ByteArray, start: Int, version: Int): Int =
            if (version >= 4) {
                decodeSynchsafeInt(data, start)
            } else {
                ByteBuffer.wrap(data, start, 4).order(ByteOrder.BIG_ENDIAN).int
            }

        private fun skipExtendedHeader(data: ByteArray, version: Int, flags: Int): Int {
            val hasExtendedHeader = when (version) {
                3 -> (flags and 0x40) != 0
                4 -> (flags and 0x40) != 0
                else -> false
            }
            if (!hasExtendedHeader || data.size < 4) return 0

            val headerSize = if (version >= 4) {
                decodeSynchsafeInt(data, 0)
            } else {
                ByteBuffer.wrap(data, 0, 4).order(ByteOrder.BIG_ENDIAN).int
            }
            return headerSize.coerceIn(0, data.size)
        }

        private fun prepareFrameData(frameData: ByteArray, frameFlags: ByteArray, version: Int): ByteArray {
            if (version < 4 || frameFlags.size < 2) return frameData
            val secondFlagByte = frameFlags[1].toInt() and 0xFF
            val unsynchronised = (secondFlagByte and 0x02) != 0
            return if (unsynchronised) removeUnsynchronization(frameData) else frameData
        }

        private fun removeUnsynchronization(data: ByteArray): ByteArray {
            val result = ByteArray(data.size)
            var writeIndex = 0
            var index = 0
            while (index < data.size) {
                val current = data[index]
                if (current == 0xFF.toByte() && index + 1 < data.size && data[index + 1] == 0x00.toByte()) {
                    result[writeIndex++] = current
                    index += 2
                } else {
                    result[writeIndex++] = current
                    index += 1
                }
            }
            return result.copyOf(writeIndex)
        }

        private fun findTerminator(data: ByteArray, start: Int, encoding: Int): Int? {
            val terminatorLength = terminatorLength(encoding)
            var index = start
            while (index + terminatorLength <= data.size) {
                val isTerminator = when (terminatorLength) {
                    2 -> data[index] == 0.toByte() && data.getOrElse(index + 1) { 1.toByte() } == 0.toByte()
                    else -> data[index] == 0.toByte()
                }
                if (isTerminator) return index
                index += terminatorLength
            }
            return null
        }

        private fun terminatorLength(encoding: Int): Int =
            if (encoding == 1 || encoding == 2) 2 else 1

        private fun decodeText(data: ByteArray, start: Int, end: Int, encoding: Int): String {
            val safeStart = start.coerceAtLeast(0)
            val safeEnd = end.coerceAtMost(data.size)
            if (safeStart >= safeEnd) return ""
            val slice = data.copyOfRange(safeStart, safeEnd)
            val charset: Charset = when (encoding) {
                1 -> StandardCharsets.UTF_16
                2 -> Charset.forName("UTF-16BE")
                3 -> StandardCharsets.UTF_8
                else -> StandardCharsets.ISO_8859_1
            }
            return slice.toString(charset).replace("\u0000", "")
        }

        private fun readFully(input: InputStream, buffer: ByteArray, offset: Int, length: Int): Boolean {
            var totalRead = 0
            while (totalRead < length) {
                val read = input.read(buffer, offset + totalRead, length - totalRead)
                if (read <= 0) return false
                totalRead += read
            }
            return true
        }

        private fun formatAsLrcTimestamp(timestampMs: Long): String {
            val safe = timestampMs.coerceAtLeast(0L)
            val totalSeconds = safe / 1000
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            val centiseconds = (safe % 1000) / 10
            return "[%02d:%02d.%02d]".format(minutes, seconds, centiseconds)
        }
    }

    private val cacheCleaned = AtomicBoolean(false)

    private fun cleanCorruptCacheOnce() {
        if (!cacheCleaned.compareAndSet(false, true)) return
        runCatching {
            val dir = ensureLyricsDir()
            dir.listFiles()?.forEach { file ->
                val text = file.readText()
                if (text.contains("Wob gopini") || text.contains("Tefe woxica") || text.contains("226291677") || !isPrintableText(text)) {
                    Log.w(TAG, "Deleting bad/mock cached lyrics file: ${file.name}")
                    file.delete()
                }
            }
        }
    }

    private val okHttpClient: OkHttpClient = deriveSharedHttpClient {
        connectTimeout(10, TimeUnit.SECONDS)
        readTimeout(10, TimeUnit.SECONDS)
        followRedirects(true)
    }

    private val memoryCache = LinkedHashMap<String, LyricsUiState>(MAX_MEMORY_CACHE_SIZE, 0.75f, true)
    private val memoryCacheLock = Mutex()

    suspend fun loadLyrics(
        audioFile: File?,
        audioUri: Uri?,
        title: String,
        artist: String,
        album: String? = null,
        duration: Long? = null,
        videoId: String? = null,
        isrc: String? = null,
        /** Fuentes habilitadas; null = todas las visibles. */
        sources: Set<LyricsSource>? = null,
        /** Prioridad de consulta; null = la de [LyricsSource.offered]. */
        order: List<LyricsSource>? = null,
    ): LyricsUiState = withContext(Dispatchers.IO) {
        cleanCorruptCacheOnce()
        val cacheKey = buildCacheKey(audioFile, audioUri, videoId, title, artist)
        memoryCacheLock.withLock {
            memoryCache[cacheKey]
        }?.let { return@withContext it }

        val allowFallbackProviders = sources == null || sources.isNotEmpty()
        val lyrics = loadFromSeparateFile(audioFile, artist)
            ?: loadFromLocalCache(audioFile, title, artist)
            ?: loadFromEmbeddedAudio(audioFile, audioUri, artist)
            // La carrera de fuentes de [LyricsProviders]: todas a la vez, tomadas
            // en orden, y una respuesta palabra a palabra gana de plano. Incluye
            // también a Musixmatch respetando [sources] y [order].
            ?: LyricsProviders.lyrics(
                title = title,
                artist = artist,
                album = album,
                durationMs = duration ?: 0L,
                videoId = videoId,
                isrc = isrc,
                sources = sources ?: LyricsSource.offered.toSet(),
                order = order ?: LyricsSource.offered,
                musixmatchFetcher = { fetchFromMusixmatch(title, artist, duration) },
            )?.toUiState()
                ?.takeIf { !it.isEmpty && !isGarbageLyrics(it) }
                ?.also { fetched ->
                    persistApiResult(audioFile, title, artist, fetched)
                }
            // Última reserva cuando ninguna fuente de la carrera respondió.
            ?: (if (allowFallbackProviders) {
                fetchFromAppleMusic(title, artist, album, duration)?.also { fetched ->
                    persistApiResult(audioFile, title, artist, fetched)
                }
            } else {
                null
            })
            ?: LyricsUiState()

        if (!lyrics.isEmpty) {
            memoryCacheLock.withLock {
                memoryCache[cacheKey] = lyrics
                trimMemoryCacheLocked()
            }
        }

        Log.d(TAG, "Lyrics loaded for '$title' - '$artist' via ${lyrics.retrievalMethod} (Provider: ${lyrics.provider ?: "None"}, lines=${lyrics.syncedLines.size})")
        lyrics
    }

    suspend fun saveLyrics(
        filename: String,
        lrcContent: String
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val lyricsDir = ensureLyricsDir()
            File(lyricsDir, filename).writeText(lrcContent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error al guardar lyrics", e)
            false
        }
    }

    private suspend fun getAppleDeveloperToken(): String? = AppleMusicTokenCache.getBearerToken()

    suspend fun fetchFromAppleMusic(
        title: String,
        artist: String,
        album: String? = null,
        duration: Long? = null
    ): LyricsUiState? = withContext(Dispatchers.IO) {
        try {
            val cleanArtist = sanitizeSearchTerm(artist).ifBlank { artist }
            val cleanTitle = sanitizeSearchTerm(title).ifBlank { title }
            val token = getAppleDeveloperToken() ?: return@withContext null
            Log.d(TAG, "Fetching from Apple Music: $cleanArtist - $cleanTitle")

            val query = "$cleanArtist $cleanTitle"
            val searchUrl = "https://itunes.apple.com/search?term=${Uri.encode(query)}&media=music&limit=5"

            // Buscar varios resultados y elegir el mejor match
            val trackId = okHttpClient.newCall(Request.Builder().url(searchUrl).build()).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "iTunes search failed: ${response.code}")
                    return@use null
                }
                val body = response.body?.string() ?: return@use null
                val json = JSONObject(body)
                val results = json.optJSONArray("results") ?: return@use null
                if (results.length() == 0) {
                    Log.w(TAG, "iTunes search: No results for $query")
                    return@use null
                }

                // Preferir el que mejor coincida con título/artista
                var bestId: Long? = null
                var bestScore = -1
                for (i in 0 until results.length()) {
                    val item = results.getJSONObject(i)
                    val t = item.optString("trackName", "").lowercase()
                    val a = item.optString("artistName", "").lowercase()
                    var score = 0
                    if (t.contains(title.lowercase()) || title.lowercase().contains(t)) score += 2
                    if (a.contains(artist.lowercase()) || artist.lowercase().contains(a)) score += 2
                    if (score > bestScore) {
                        bestScore = score
                        bestId = item.optLong("trackId")
                    }
                }
                val id = bestId ?: results.getJSONObject(0).getLong("trackId")
                Log.d(TAG, "iTunes search found trackId: $id (score=$bestScore)")
                id
            } ?: return@withContext null

            val storefront = "us"
            val commonHeaders = mapOf(
                "Authorization" to token,
                "Origin" to "https://music.apple.com",
                "Referer" to "https://music.apple.com/",
                "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
                "Accept" to "application/json",
                "Accept-Language" to "en-US,en;q=0.9"
            )

            fun buildRequest(url: String): Request {
                val b = Request.Builder().url(url)
                commonHeaders.forEach { (k, v) -> b.header(k, v) }
                return b.build()
            }

            // ── 1. Intentar syllable-lyrics (word-by-word) ──
            val syllableUrls = listOf(
                "https://amp-api.music.apple.com/v1/catalog/$storefront/songs/$trackId/syllable-lyrics?l=en-US",
                "https://amp-api.music.apple.com/v1/catalog/$storefront/songs/$trackId/syllable-lyrics"
            )

            for (syllableUrl in syllableUrls) {
                val ttml = okHttpClient.newCall(buildRequest(syllableUrl)).execute().use { response ->
                    Log.d(TAG, "Apple Syllable response code: ${response.code} ($syllableUrl)")
                    if (!response.isSuccessful) return@use null
                    val body = response.body?.string() ?: return@use null
                    val json = JSONObject(body)
                    val data = json.optJSONArray("data")
                    if (data != null && data.length() > 0) {
                        data.getJSONObject(0).optJSONObject("attributes")?.optString("ttml")
                    } else null
                }
                if (!ttml.isNullOrBlank()) {
                    Log.i(TAG, "Successfully fetched SYNCED (syllable) lyrics from Apple Music for $title")
                    val artistList = getCleanArtistList(title, artist)
                    return@withContext LyricsParser.parse(ttml, LyricsFormat.TTML, artistList).enrich(
                        retrievalMethod = LyricsRetrievalMethod.API,
                        provider = "Apple Music (Synced)",
                        rawContent = ttml
                    )
                }
            }

            // ── 2. Intentar lyrics normales (TTML) ──
            val lyricsUrls = listOf(
                "https://amp-api.music.apple.com/v1/catalog/$storefront/songs/$trackId/lyrics?l=en-US",
                "https://amp-api.music.apple.com/v1/catalog/$storefront/songs/$trackId/lyrics"
            )

            for (lyricsUrl in lyricsUrls) {
                val ttml = okHttpClient.newCall(buildRequest(lyricsUrl)).execute().use { response ->
                    Log.d(TAG, "Apple Normal Lyrics response code: ${response.code}")
                    if (!response.isSuccessful) return@use null
                    val body = response.body?.string() ?: return@use null
                    val json = JSONObject(body)
                    val data = json.optJSONArray("data")
                    if (data != null && data.length() > 0) {
                        data.getJSONObject(0).optJSONObject("attributes")?.optString("ttml")
                    } else null
                }
                if (!ttml.isNullOrBlank()) {
                    Log.i(TAG, "Successfully fetched lyrics from Apple Music for $title")
                    val artistList = getCleanArtistList(title, artist)
                    return@withContext LyricsParser.parse(ttml, LyricsFormat.TTML, artistList).enrich(
                        retrievalMethod = LyricsRetrievalMethod.API,
                        provider = "Apple Music",
                        rawContent = ttml
                    )
                }
            }

            // ── 3. Fallback: pedir la canción con include=lyrics,syllable-lyrics ──
            // (algunos tracks solo devuelven letras por esta vía)
            val songUrl = "https://amp-api.music.apple.com/v1/catalog/$storefront/songs/$trackId" +
                    "?include=lyrics,syllable-lyrics&extend=ttmlLocalizations&l=en-US"

            val embedded = okHttpClient.newCall(buildRequest(songUrl)).execute().use { response ->
                Log.d(TAG, "Apple song+include response code: ${response.code}")
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                val json = JSONObject(body)

                // relationships.lyrics / relationships.syllable-lyrics
                val data = json.optJSONArray("data")?.optJSONObject(0) ?: return@use null
                val relationships = data.optJSONObject("relationships") ?: return@use null

                // Preferir syllable
                val syllableData = relationships
                    .optJSONObject("syllable-lyrics")
                    ?.optJSONArray("data")
                    ?.optJSONObject(0)
                val syllableTtml = syllableData
                    ?.optJSONObject("attributes")
                    ?.optString("ttml")
                    ?.takeIf { it.isNotBlank() }

                if (!syllableTtml.isNullOrBlank()) {
                    return@use Pair(syllableTtml, "Apple Music (Synced)")
                }

                val lyricsData = relationships
                    .optJSONObject("lyrics")
                    ?.optJSONArray("data")
                    ?.optJSONObject(0)
                val normalTtml = lyricsData
                    ?.optJSONObject("attributes")
                    ?.optString("ttml")
                    ?.takeIf { it.isNotBlank() }

                if (!normalTtml.isNullOrBlank()) {
                    return@use Pair(normalTtml, "Apple Music")
                }

                // A veces viene en included
                val included = json.optJSONArray("included")
                if (included != null) {
                    for (i in 0 until included.length()) {
                        val item = included.getJSONObject(i)
                        val type = item.optString("type")
                        if (type == "lyrics" || type == "syllable-lyrics") {
                            val ttml = item.optJSONObject("attributes")?.optString("ttml")
                            if (!ttml.isNullOrBlank()) {
                                val provider = if (type == "syllable-lyrics") "Apple Music (Synced)" else "Apple Music"
                                return@use Pair(ttml, provider)
                            }
                        }
                    }
                }
                null
            }

            if (embedded != null) {
                val (ttml, provider) = embedded
                Log.i(TAG, "Successfully fetched lyrics via include from Apple Music for $title")
                val artistList = getCleanArtistList(title, artist)
                return@withContext LyricsParser.parse(ttml, LyricsFormat.TTML, artistList).enrich(
                    retrievalMethod = LyricsRetrievalMethod.API,
                    provider = provider,
                    rawContent = ttml
                )
            }

            Log.w(TAG, "Apple Music: No lyrics found for $title (trackId: $trackId)")
            null
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching from Apple Music: ${e.message}", e)
            null
        }
    }

    suspend fun fetchFromMusixmatch(
        title: String,
        artist: String,
        durationMs: Long? = null
    ): LyricsUiState? = withContext(Dispatchers.IO) {
        try {
            val cleanArtist = sanitizeSearchTerm(artist).ifBlank { artist }
            val cleanTitle = sanitizeSearchTerm(title).ifBlank { title }
            Log.d(TAG, "Fetching from Musixmatch (desktop API): $cleanArtist - $cleanTitle")

            val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            val guid = java.util.UUID.randomUUID().toString()

            // ── 1. Token anónimo ──
            val userToken = okHttpClient.newCall(
                Request.Builder()
                    .url("https://apic-desktop.musixmatch.com/ws/1.1/token.get?app_id=web-desktop-app-v1.0&t=${System.currentTimeMillis()}")
                    .header("User-Agent", userAgent)
                    .header("Accept", "application/json")
                    .header("Cookie", "x-mxm-token-guid=$guid")
                    .build()
            ).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Musixmatch token.get failed: ${response.code}")
                    return@use null
                }
                val json = JSONObject(response.body?.string().orEmpty())
                if (json.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code") != 200) return@use null
                json.optJSONObject("message")
                    ?.optJSONObject("body")
                    ?.optString("user_token")
                    ?.takeIf { it.isNotBlank() && !it.startsWith("UpgradeOnly") }
            } ?: return@withContext null

            fun mxmRequest(url: String): Request = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .header("Cookie", "x-mxm-token-guid=$guid")
                .build()

            // ── 2. macro.subtitles.get ──
            val durationSec = durationMs?.let { it / 1000.0 }?.takeIf { it > 0 }
            val durationParams = if (durationSec != null) {
                "&q_duration=$durationSec&f_subtitle_length=${durationSec.toInt()}&f_subtitle_length_max_deviation=5"
            } else ""

            val macroUrl = "https://apic-desktop.musixmatch.com/ws/1.1/macro.subtitles.get?" +
                    "format=json&" +
                    "namespace=lyrics_richsynched&" +
                    "subtitle_format=lrc&" +
                    "optional_calls=track.richsync&" +
                    "part=track_performer_tagging,track_structure&" +
                    "q_artist=${Uri.encode(cleanArtist)}&" +
                    "q_track=${Uri.encode(cleanTitle)}&" +
                    "usertoken=${Uri.encode(userToken)}&" +
                    "app_id=web-desktop-app-v1.0&" +
                    "t=${System.currentTimeMillis()}" +
                    durationParams

            val macroJson = okHttpClient.newCall(mxmRequest(macroUrl)).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Musixmatch macro failed: ${response.code}")
                    return@use null
                }
                JSONObject(response.body?.string().orEmpty())
            } ?: return@withContext null

            if (macroJson.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code") != 200) {
                Log.w(TAG, "Musixmatch macro status != 200")
                return@withContext null
            }

            val macroCalls = macroJson
                .optJSONObject("message")
                ?.optJSONObject("body")
                ?.optJSONObject("macro_calls")
                ?: return@withContext null

            // ── 3. Track IDs + performer tagging ──
            val trackObj = macroCalls
                .optJSONObject("matcher.track.get")
                ?.optJSONObject("message")
                ?.optJSONObject("body")
                ?.optJSONObject("track")

            val rawTrackId = trackObj?.optLong("track_id", 0) ?: 0L
            val rawCommonTrackId = trackObj?.optLong("commontrack_id", 0) ?: 0L

            if (rawTrackId == 226291677L || rawCommonTrackId == 124185591L) {
                Log.w(TAG, "Musixmatch returned dummy/blocked track 226291677, ignoring")
                return@withContext null
            }

            val trackId = rawTrackId.takeIf { it > 0 }
            val commontrackId = rawCommonTrackId.takeIf { it > 0 }
            val hasRichsync = trackObj?.optInt("has_richsync", 0) == 1

            Log.d(TAG, "Musixmatch match: track_id=$trackId commontrack_id=$commontrackId has_richsync=$hasRichsync")

            // Mapa performer: snippet → lista de nombres
            val performerMap = parsePerformerTagging(trackObj?.optJSONObject("performer_tagging"))
            if (performerMap.isNotEmpty()) {
                Log.d(TAG, "Performer tagging: ${performerMap.size} parts")
            }

            // ── 4. PRIORIDAD: word-by-word (richsync) ──
            var richsyncBody: String? = macroCalls
                .optJSONObject("track.richsync.get")
                ?.optJSONObject("message")
                ?.optJSONObject("body")
                ?.optJSONObject("richsync")
                ?.optString("richsync_body")
                ?.takeIf { it.isNotBlank() }
                ?.let { decryptMusixmatch(it) }

            if (richsyncBody.isNullOrBlank() && (trackId != null || commontrackId != null)) {
                val idsToTry = mutableListOf<Long>()
                trackId?.let { idsToTry.add(it) }
                commontrackId?.let { idsToTry.add(it) }

                for (id in idsToTry.distinct()) {
                    val idParam = if (id == trackId) "track_id=$id" else "commontrack_id=$id"
                    val lengthParam = if (durationSec != null) {
                        "&f_richsync_length=$durationSec&f_richsync_length_max_deviation=5"
                    } else ""

                    val richUrl = "https://apic-desktop.musixmatch.com/ws/1.1/track.richsync.get?" +
                            "format=json&$idParam$lengthParam&" +
                            "usertoken=${Uri.encode(userToken)}&" +
                            "app_id=web-desktop-app-v1.0&" +
                            "t=${System.currentTimeMillis()}"

                    val fetched = try {
                        okHttpClient.newCall(mxmRequest(richUrl)).execute().use { response ->
                            if (!response.isSuccessful) return@use null
                            val j = JSONObject(response.body?.string().orEmpty())
                            val status = j.optJSONObject("message")?.optJSONObject("header")?.optInt("status_code")
                            if (status != 200) {
                                Log.d(TAG, "Musixmatch richsync ($idParam) status=$status")
                                return@use null
                            }
                            val raw = j.optJSONObject("message")
                                ?.optJSONObject("body")
                                ?.optJSONObject("richsync")
                                ?.optString("richsync_body")
                                ?.takeIf { it.isNotBlank() }
                            raw?.let { decryptMusixmatch(it) }
                        }
                    } catch (e: Exception) {
                        null
                    }

                    if (fetched != null) {
                        richsyncBody = fetched
                        Log.d(TAG, "Successfully found richsync via $idParam")
                        break
                    }
                }
            }

            if (!richsyncBody.isNullOrBlank()) {
                val elrc = convertMusixmatchRichsyncToElrc(richsyncBody, performerMap)
                if (!elrc.isNullOrBlank()) {
                    val hasPerformers = performerMap.isNotEmpty()
                    val format = if (hasPerformers) LyricsFormat.ELRC_MULTI_PERSON else LyricsFormat.ELRC
                    val provider = if (hasPerformers) {
                        "Musixmatch (Word-by-Word + Performers)"
                    } else {
                        "Musixmatch (Word-by-Word)"
                    }
                    if (hasPerformers) {
                        Log.i(TAG, "Musixmatch: Word-by-word with performers detected (${performerMap.size} parts)")
                    }
                    Log.i(TAG, "Successfully fetched WORD-BY-WORD lyrics from Musixmatch for $title")
                    val artistList = getCleanArtistList(title, artist)
                    return@withContext LyricsParser.parse(elrc, format, artistList).enrich(
                        retrievalMethod = LyricsRetrievalMethod.API,
                        provider = provider,
                        rawContent = elrc
                    )
                }
            }

            // ── 5. Fallback: LRC por línea ──
            val rawSubtitle = macroCalls
                .optJSONObject("track.subtitles.get")
                ?.optJSONObject("message")
                ?.optJSONObject("body")
                ?.optJSONArray("subtitle_list")
                ?.optJSONObject(0)
                ?.optJSONObject("subtitle")
                ?.optString("subtitle_body")
                ?.takeIf { it.isNotBlank() }

            Log.d(TAG, "Musixmatch raw subtitleBody len=${rawSubtitle?.length}")
            val subtitleBody = rawSubtitle?.let { decryptMusixmatch(it) }

            if (!subtitleBody.isNullOrBlank()) {
                val lrcWithPerformers = if (performerMap.isNotEmpty()) {
                    injectPerformersIntoLrc(subtitleBody, performerMap)
                } else {
                    subtitleBody
                }

                val looksLikeElrc = wordTimestampRegex.containsMatchIn(lrcWithPerformers)
                val format = if (looksLikeElrc) LyricsFormat.ELRC else LyricsFormat.LRC
                val provider = when {
                    looksLikeElrc && performerMap.isNotEmpty() -> "Musixmatch (Word-by-Word + Performers)"
                    looksLikeElrc -> "Musixmatch (Word-by-Word)"
                    performerMap.isNotEmpty() -> "Musixmatch (Synced + Performers)"
                    else -> "Musixmatch (Synced)"
                }

                if (performerMap.isNotEmpty()) {
                    Log.i(TAG, "Musixmatch: Line-synced with performers detected (${performerMap.size} parts)")
                }

                Log.i(TAG, "Successfully fetched SYNCED lyrics from Musixmatch for $title (Format: $format)")
                val artistList = getCleanArtistList(title, artist)
                return@withContext LyricsParser.parse(lrcWithPerformers, format, artistList).enrich(
                    retrievalMethod = LyricsRetrievalMethod.API,
                    provider = provider,
                    rawContent = lrcWithPerformers
                )
            }

            // ── 6. Fallback: letra plana ──
            val plain = macroCalls
                .optJSONObject("track.lyrics.get")
                ?.optJSONObject("message")
                ?.optJSONObject("body")
                ?.optJSONObject("lyrics")
                ?.optString("lyrics_body")
                ?.takeIf { it.isNotBlank() }
                ?.let { decryptMusixmatch(it) }

            if (!plain.isNullOrBlank()) {
                Log.i(TAG, "Successfully fetched plain lyrics from Musixmatch for $title")
                return@withContext LyricsParser.parse(plain, LyricsFormat.PLAIN).enrich(
                    retrievalMethod = LyricsRetrievalMethod.API,
                    provider = "Musixmatch",
                    rawContent = plain
                )
            }

            Log.w(TAG, "Musixmatch: No lyrics found")
            null
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching from Musixmatch desktop API", e)
            null
        }
    }

    // ─────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────

    /**
     * Parsea track.performer_tagging → Map<textoNormalizado, lista de nombres de performers>
     */
    private fun parsePerformerTagging(tagging: JSONObject?): Map<String, List<String>> {
        if (tagging == null) return emptyMap()

        val artistsById = mutableMapOf<Long, String>()
        val resources = tagging.optJSONObject("resources")
        val artistsArr = resources?.optJSONArray("artists")
        if (artistsArr != null) {
            for (i in 0 until artistsArr.length()) {
                val a = artistsArr.optJSONObject(i) ?: continue
                val id = a.optLong("artist_id")
                val name = a.optString("artist_name").takeIf { it.isNotBlank() } ?: continue
                if (id > 0) artistsById[id] = name
            }
        }

        val result = linkedMapOf<String, List<String>>()
        val content = tagging.optJSONArray("content") ?: return emptyMap()

        for (i in 0 until content.length()) {
            val part = content.optJSONObject(i) ?: continue
            val snippet = part.optString("snippet").trim()
            if (snippet.isBlank()) continue

            val performersArr = part.optJSONArray("performers") ?: continue
            val names = mutableListOf<String>()
            for (j in 0 until performersArr.length()) {
                val p = performersArr.optJSONObject(j) ?: continue
                val type = p.optString("type")
                when (type) {
                    "artist" -> {
                        val fqid = p.optString("fqid") // mxm:artist:12345
                        val id = fqid.substringAfterLast(':').toLongOrNull()
                        val name = id?.let { artistsById[it] }
                        names.add(name ?: "Artist")
                    }
                    "unknown" -> names.add("Unknown")
                    else -> {
                        // misc tags: fanchant, voice-over, backing vocalist...
                        if (type.isNotBlank()) names.add(type.replaceFirstChar { it.uppercase() })
                    }
                }
            }
            if (names.isNotEmpty()) {
                result[normalizeSnippet(snippet)] = names.distinct()
            }
        }
        return result
    }

    private fun normalizeSnippet(text: String): String =
        text.lowercase()
            .replace(Regex("""\s+"""), " ")
            .trim()

    /**
     * richsync_body JSON → Enhanced LRC.
     * Si hay performerMap, añade prefijo [Artist Name] en cada línea cuando coincida.
     */
    private fun convertMusixmatchRichsyncToElrc(
        richsyncBody: String,
        performerMap: Map<String, List<String>> = emptyMap()
    ): String? {
        return try {
            val array = org.json.JSONArray(richsyncBody)
            val sb = StringBuilder()

            for (i in 0 until array.length()) {
                val line = array.getJSONObject(i)
                val ts = line.optDouble("ts", -1.0)
                if (ts < 0) continue

                val lineText = line.optString("x", "").trim()
                val performerPrefix = resolvePerformerPrefix(lineText, performerMap)

                val words = line.optJSONArray("l")
                if (words != null && words.length() > 0) {
                    sb.append(formatLrcTime(ts))
                    if (performerPrefix != null) sb.append(performerPrefix)
                    for (j in 0 until words.length()) {
                        val w = words.getJSONObject(j)
                        val text = w.optString("c", "")
                        if (text.isEmpty()) continue
                        val wordTime = ts + w.optDouble("o", 0.0)
                        sb.append(formatElrcWordTime(wordTime)).append(text)
                    }
                    sb.append('\n')
                } else if (lineText.isNotBlank()) {
                    sb.append(formatLrcTime(ts))
                    if (performerPrefix != null) sb.append(performerPrefix)
                    sb.append(lineText).append('\n')
                }
            }
            sb.toString().trim().takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            Log.e(TAG, "Error converting Musixmatch richsync", e)
            null
        }
    }

    /** Inyecta nombres de performer en LRC línea a línea cuando el texto coincide */
    private fun injectPerformersIntoLrc(
        lrc: String,
        performerMap: Map<String, List<String>>
    ): String {
        val lineRegex = Regex("""^(\[\d{1,2}:\d{2}(?:\.\d{1,3})?])\s*(.*)$""")
        return lrc.lineSequence().map { line ->
            val m = lineRegex.matchEntire(line.trim())
            if (m != null) {
                val ts = m.groupValues[1]
                val text = m.groupValues[2]
                val prefix = resolvePerformerPrefix(text, performerMap)
                if (prefix != null) "$ts$prefix$text" else line
            } else {
                line
            }
        }.joinToString("\n")
    }

    private fun resolvePerformerPrefix(
        lineText: String,
        performerMap: Map<String, List<String>>
    ): String? {
        if (performerMap.isEmpty() || lineText.isBlank()) return null
        val norm = normalizeSnippet(lineText)
        // Match exacto o por contención
        val names = performerMap.entries.firstOrNull { (snippet, _) ->
            norm == snippet || norm.contains(snippet) || snippet.contains(norm)
        }?.value ?: return null
        return if (names.size == 1) {
            "[${names[0]}] "
        } else {
            "[${names.joinToString(" & ")}] "
        }
    }

    private fun formatLrcTime(seconds: Double): String {
        val totalCs = (seconds * 100).toLong().coerceAtLeast(0)
        val m = totalCs / 6000
        val s = (totalCs % 6000) / 100
        val cs = totalCs % 100
        return "[%02d:%02d.%02d]".format(m, s, cs)
    }

    private fun formatElrcWordTime(seconds: Double): String {
        val totalCs = (seconds * 100).toLong().coerceAtLeast(0)
        val m = totalCs / 6000
        val s = (totalCs % 6000) / 100
        val cs = totalCs % 100
        return "<%02d:%02d.%02d>".format(m, s, cs)
    }

    suspend fun fetchFromLrclib(
        title: String,
        artist: String,
        album: String? = null,
        duration: Long? = null
    ): LyricsUiState? = withContext(Dispatchers.IO) {
        try {
            val cleanArtist = sanitizeSearchTerm(artist).ifBlank { artist }
            val cleanTitle = sanitizeSearchTerm(title).ifBlank { title }
            Log.d(TAG, "Fetching from LRCLIB: $cleanArtist - $cleanTitle")
            val params = buildList {
                add("artist_name=${Uri.encode(cleanArtist)}")
                add("track_name=${Uri.encode(cleanTitle)}")
                album?.takeIf { it.isNotBlank() }?.let { add("album_name=${Uri.encode(it)}") }
                duration?.takeIf { it > 0L }?.let { add("duration=${it / 1000.0}") }
            }.joinToString("&")

            val request = Request.Builder()
                .url("$LRCLIB_BASE_URL/get?$params")
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "LRCLIB response no exitosa: ${response.code}")
                    return@withContext null
                }

                val responseBody = response.body?.string().orEmpty()
                if (responseBody.isBlank()) return@withContext null

                val json = JSONObject(responseBody)
                if (json.optBoolean("instrumental", false)) {
                    return@withContext LyricsUiState(
                        plainText = "♪ Instrumental ♪",
                        rawContent = "♪ Instrumental ♪",
                        format = LyricsFormat.PLAIN,
                        retrievalMethod = LyricsRetrievalMethod.API,
                        provider = "LRCLIB"
                    )
                }

                val syncedLyrics = json.optString("syncedLyrics").takeIf { it.isNotBlank() }
                val plainLyrics = json.optString("plainLyrics").takeIf { it.isNotBlank() }
                val payload = syncedLyrics ?: plainLyrics ?: return@withContext null
                val hint = when {
                    syncedLyrics != null -> LyricsFormat.LRC
                    else -> LyricsFormat.PLAIN
                }

                val artistList = getCleanArtistList(title, artist)
                LyricsParser.parse(payload, hint, artistList).enrich(
                    retrievalMethod = LyricsRetrievalMethod.API,
                    provider = "LRCLIB",
                    rawContent = payload
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error al fetch de LRCLIB", e)
            null
        }
    }

    private suspend fun loadFromSeparateFile(audioFile: File?, artist: String): LyricsUiState? {
        val baseFile = audioFile ?: return null
        val parent = baseFile.parentFile ?: return null
        val matchingFile = findLyricsSidecarFiles(parent, baseFile.nameWithoutExtension)
            .firstOrNull()
            ?: return null

        val artistList = getCleanArtistList("", artist)
        return parseLyricsFile(matchingFile, LyricsRetrievalMethod.SEPARATE_FILE, artistList)
    }

    private suspend fun loadFromLocalCache(audioFile: File?, title: String, artist: String): LyricsUiState? {
        val lyricsDir = ensureLyricsDir()
        val cleanArtist = sanitizeFileSegment(artist)
        val cleanTitle = sanitizeFileSegment(title)

        val keysToTry = mutableListOf<String>()
        if (cleanArtist.isNotBlank() && cleanTitle.isNotBlank()) {
            keysToTry.add("$cleanArtist - $cleanTitle")
            keysToTry.add(buildInternalCacheKey(artist, title, null))
        } else if (cleanTitle.isNotBlank()) {
            keysToTry.add(cleanTitle)
            keysToTry.add(buildInternalCacheKey("", title, null))
        }

        if (audioFile != null && (cleanArtist.isBlank() || cleanTitle.isBlank())) {
            keysToTry.add(buildInternalCacheKey("", "", audioFile))
        }

        val candidates = keysToTry.distinct().flatMap { key ->
            findLyricsSidecarFiles(lyricsDir, key)
        }

        val artistList = getCleanArtistList(title, artist)
        val candidate = candidates.firstOrNull { it.exists() && it.isFile && it.canRead() }
            ?: return null

        val result = parseLyricsFile(candidate, LyricsRetrievalMethod.CACHE, artistList)

        if (result != null && isGarbageLyrics(result)) {
            Log.w(TAG, "Deleting corrupt/invalid cached lyrics file: ${candidate.name}")
            runCatching { candidate.delete() }
            return null
        }

        return result
    }

    private suspend fun loadFromEmbeddedAudio(audioFile: File?, audioUri: Uri?, artist: String): LyricsUiState? {
        val payload = when {
            audioFile?.exists() == true -> extractEmbeddedLyrics(audioFile)
            audioUri != null -> extractEmbeddedLyrics(audioUri)
            else -> null
        } ?: return null

        val artistList = getCleanArtistList("", artist)
        return LyricsParser.parse(payload.content, payload.formatHint, artistList).enrich(
            retrievalMethod = LyricsRetrievalMethod.EMBEDDED_AUDIO,
            rawContent = payload.content
        )
    }

    private fun extractEmbeddedLyrics(audioFile: File): EmbeddedLyricsPayload? =
        runCatching {
            val header = ByteArray(12)
            val headerRead = audioFile.inputStream().use { input ->
                var total = 0
                while (total < header.size) {
                    val n = input.read(header, total, header.size - total)
                    if (n <= 0) break
                    total += n
                }
                total
            }
            if (headerRead < 4) return null

            val isId3 = header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()
            val isFlac = header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() && header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
            val isOgg = header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() && header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte()
            val isRiff = headerRead >= 12 &&
                header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() && header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                header[8] == 'W'.code.toByte() && header[9] == 'A'.code.toByte() && header[10] == 'V'.code.toByte() && header[11] == 'E'.code.toByte()
            val isMp4 = headerRead >= 8 &&
                header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()

            val parsed = when {
                isId3 -> extractEmbeddedLyricsFromStream(audioFile.inputStream())
                isMp4 -> extractEmbeddedLyricsFromMp4(audioFile)
                isFlac -> extractEmbeddedLyricsFromFlac(audioFile)
                isOgg -> extractEmbeddedLyricsFromOgg(audioFile)
                isRiff -> extractEmbeddedLyricsFromRiff(audioFile)
                else -> when (audioFile.extension.lowercase(Locale.ROOT)) {
                    "m4a", "mp4", "aac", "alac" -> extractEmbeddedLyricsFromMp4(audioFile)
                    "flac" -> extractEmbeddedLyricsFromFlac(audioFile)
                    "ogg", "opus" -> extractEmbeddedLyricsFromOgg(audioFile)
                    "wav" -> extractEmbeddedLyricsFromRiff(audioFile)
                    else -> null
                }
            }
            parsed ?: if (retrieverLyricKey != null) extractEmbeddedLyricsWithRetriever(file = audioFile, uri = null) else null
        }.onFailure { error ->
            Log.e(TAG, "Error leyendo lyrics incrustadas de archivo", error)
        }.getOrNull()

    private fun extractEmbeddedLyrics(audioUri: Uri): EmbeddedLyricsPayload? =
        runCatching {
            val scheme = audioUri.scheme?.lowercase(Locale.ROOT)
            if (scheme == "http" || scheme == "https") return null
            // Primero intentar cabecera ID3 por streaming acotado a MAX_EMBEDDED_LYRICS_BYTES (4 MB)
            context.contentResolver.openInputStream(audioUri)?.use { stream ->
                extractEmbeddedLyricsFromStream(stream)
            }?.let { return it }

            val bytes = context.contentResolver.openAssetFileDescriptor(audioUri, "r")?.use { afd ->
                if (afd.length > MAX_EMBEDDED_LYRICS_BYTES.toLong()) {
                    null
                } else {
                    afd.createInputStream().use { readBoundedBytes(it, MAX_EMBEDDED_LYRICS_BYTES) }
                }
            } ?: return if (retrieverLyricKey != null) extractEmbeddedLyricsWithRetriever(file = null, uri = audioUri) else null
            extractEmbeddedLyricsFromMp4(bytes)
                ?: extractEmbeddedLyricsFromFlac(bytes)
                ?: extractEmbeddedLyricsFromOgg(bytes)
                ?: extractEmbeddedLyricsFromRiff(bytes)
                ?: if (retrieverLyricKey != null) extractEmbeddedLyricsWithRetriever(file = null, uri = audioUri) else null
        }.onFailure { error ->
            Log.e(TAG, "Error leyendo lyrics incrustadas de uri $audioUri", error)
        }.getOrNull()

    private val retrieverLyricKey: Int? by lazy {
        runCatching {
            MediaMetadataRetriever::class.java.getField("METADATA_KEY_LYRIC").getInt(null)
        }.getOrNull()
    }

    private fun extractEmbeddedLyricsWithRetriever(file: File?, uri: Uri?): EmbeddedLyricsPayload? {
        val lyricKey = retrieverLyricKey ?: return null
        val retriever = MediaMetadataRetriever()
        return runCatching {
            when {
                file != null -> retriever.setDataSource(file.absolutePath)
                uri != null -> retriever.setDataSource(context, uri)
                else -> return null
            }
            val lyric = retriever.extractMetadata(lyricKey)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
            if (lyric == null) {
                null
            } else {
                EmbeddedLyricsPayload(
                    content = lyric,
                    formatHint = detectEmbeddedFormatHint(lyric),
                    score = 5
                )
            }
        }.onFailure { error ->
            Log.e(TAG, "Fallo MediaMetadataRetriever al leer lyrics incrustadas", error)
        }.getOrNull().also {
            runCatching { retriever.release() }
        }
    }

    private fun extractEmbeddedLyricsFromFlac(file: File): EmbeddedLyricsPayload? =
        runCatching {
            RandomAccessFile(file, "r").use { raf ->
                parseFlacMetadata(
                    readRange = { start, length ->
                        raf.seek(start)
                        ByteArray(length).also { raf.readFully(it) }
                    },
                    totalSize = raf.length()
                )
            }
        }.onFailure { error ->
            Log.e(TAG, "Error leyendo metadata FLAC", error)
        }.getOrNull()

    private fun extractEmbeddedLyricsFromFlac(data: ByteArray): EmbeddedLyricsPayload? =
        runCatching {
            parseFlacMetadata(
                readRange = { start, length ->
                    data.copyOfRange(start.toInt(), (start + length).toInt())
                },
                totalSize = data.size.toLong()
            )
        }.onFailure { error ->
            Log.e(TAG, "Error leyendo metadata FLAC desde bytes", error)
        }.getOrNull()

    private fun parseFlacMetadata(
        readRange: (start: Long, length: Int) -> ByteArray,
        totalSize: Long
    ): EmbeddedLyricsPayload? {
        if (totalSize < 4) return null
        val signature = readRange(0, 4).toString(StandardCharsets.ISO_8859_1)
        if (signature != "fLaC") return null
        var offset = 4L
        while (offset + 4 <= totalSize) {
            val header = readRange(offset, 4)
            val blockType = header[0].toInt() and 0x7F
            val isLast = (header[0].toInt() and 0x80) != 0
            val blockLength = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)
            val payloadStart = offset + 4
            if (blockLength < 0 || payloadStart + blockLength > totalSize) break
            if (blockType == 4 && blockLength <= MAX_EMBEDDED_LYRICS_BYTES) {
                val payload = readRange(payloadStart, blockLength)
                parseVorbisCommentBlock(payload, "FLAC")?.let { return it }
            }
            offset = payloadStart + blockLength
            if (isLast) break
        }
        return null
    }

    private fun extractEmbeddedLyricsFromOgg(file: File): EmbeddedLyricsPayload? =
        runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val fileSize = raf.length()
                // Solo leer el principio del archivo para buscar tags de Ogg,
                // usualmente los tags de Vorbis están en las primeras páginas.
                // Limitamos a 64KB para evitar cargar archivos gigantes.
                val readSize = fileSize.coerceAtMost(65536L).toInt()
                val data = ByteArray(readSize)
                raf.readFully(data)
                extractEmbeddedLyricsFromOgg(data)
            }
        }.onFailure { error ->
            Log.e(TAG, "Error leyendo metadata Ogg/Opus", error)
        }.getOrNull()

    private fun extractEmbeddedLyricsFromOgg(data: ByteArray): EmbeddedLyricsPayload? {
        if (data.size < 4) return null
        val signature = data.copyOfRange(0, 4).toString(StandardCharsets.ISO_8859_1)
        if (signature != "OggS") return null
        val packets = parseOggPackets(data)
        if (packets.isEmpty()) return null
        val commentPacketIndex = packets.indexOfFirst { packet ->
            packet.size >= 7 && packet.copyOfRange(0, 7).toString(StandardCharsets.ISO_8859_1) == "\u0003vorbis" ||
                    packet.size >= 8 && packet.copyOfRange(0, 8).toString(StandardCharsets.ISO_8859_1) == "OpusTags"
        }
        if (commentPacketIndex < 0) return null
        val packet = packets[commentPacketIndex]
        val payload = when {
            packet.size >= 7 && packet.copyOfRange(0, 7).toString(StandardCharsets.ISO_8859_1) == "\u0003vorbis" -> packet.copyOfRange(7, packet.size)
            packet.size >= 8 && packet.copyOfRange(0, 8).toString(StandardCharsets.ISO_8859_1) == "OpusTags" -> packet.copyOfRange(8, packet.size)
            else -> return null
        }
        return parseVorbisCommentBlock(payload, "OGG")
    }

    private fun extractEmbeddedLyricsFromRiff(file: File): EmbeddedLyricsPayload? =
        runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val fileSize = raf.length()
                // Los chunks de metadatos en WAV suelen estar al principio o al final.
                // Intentamos leer los primeros 32KB.
                val readSize = fileSize.coerceAtMost(32768L).toInt()
                val data = ByteArray(readSize)
                raf.readFully(data)
                extractEmbeddedLyricsFromRiff(data)
            }
        }.onFailure { error ->
            Log.e(TAG, "Error leyendo metadata RIFF/WAV", error)
        }.getOrNull()

    private fun extractEmbeddedLyricsFromRiff(data: ByteArray): EmbeddedLyricsPayload? {
        if (data.size < 12) return null
        val riff = data.copyOfRange(0, 4).toString(StandardCharsets.ISO_8859_1)
        val type = data.copyOfRange(8, 12).toString(StandardCharsets.ISO_8859_1)
        if (riff != "RIFF" || type != "WAVE") return null
        var offset = 12
        while (offset + 8 <= data.size) {
            val chunkId = data.copyOfRange(offset, offset + 4).toString(StandardCharsets.ISO_8859_1)
            val chunkSize = readLittleEndianInt32(data, offset + 4).toLong() and 0xFFFFFFFFL
            val chunkStart = offset + 8
            if (chunkStart > data.size || chunkSize > (data.size - chunkStart).toLong()) break
            val chunkEnd = chunkStart + chunkSize.toInt()
            if (chunkId == "LIST" && chunkEnd - chunkStart >= 4) {
                val listType = data.copyOfRange(chunkStart, chunkStart + 4).toString(StandardCharsets.ISO_8859_1)
                if (listType == "INFO") {
                    parseRiffInfoLyrics(data, chunkStart + 4, chunkEnd)?.let { return it }
                }
            }
            val nextOffset = chunkEnd + (chunkSize and 1L).toInt()
            if (nextOffset <= offset) break
            offset = nextOffset
        }
        return null
    }

    private fun extractEmbeddedLyricsFromMp4(file: File): EmbeddedLyricsPayload? =
        runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val fileSize = raf.length()
                parseMp4Atoms(
                    lengthProvider = { fileSize },
                    readRange = { start, length ->
                        raf.seek(start)
                        ByteArray(length).also { raf.readFully(it) }
                    }
                )
            }
        }.onFailure { error ->
            Log.e(TAG, "Error leyendo metadata MP4/M4A", error)
        }.getOrNull()

    private fun extractEmbeddedLyricsFromMp4(data: ByteArray): EmbeddedLyricsPayload? {
        if (data.isEmpty()) return null
        return parseMp4Atoms(
            lengthProvider = { data.size.toLong() },
            readRange = { start, length ->
                data.copyOfRange(start.toInt(), (start + length).toInt())
            }
        )
    }

    private fun parseMp4Atoms(
        lengthProvider: () -> Long,
        readRange: (start: Long, length: Int) -> ByteArray
    ): EmbeddedLyricsPayload? {
        val fileSize = lengthProvider()
        val ilstRange = findMp4AtomPath(
            totalSize = fileSize,
            readRange = readRange,
            path = listOf("moov", "udta", "meta", "ilst")
        ) ?: findMp4AtomPath(
            totalSize = fileSize,
            readRange = readRange,
            path = listOf("moov", "meta", "ilst")
        )

        if (ilstRange == null) return null
        return parseIlstAtom(ilstRange, readRange)
    }

    private fun parseIlstAtom(
        range: Mp4AtomRange,
        readRange: (start: Long, length: Int) -> ByteArray
    ): EmbeddedLyricsPayload? {
        var offset = range.start
        val end = range.start + range.size
        var bestCandidate: EmbeddedLyricsPayload? = null

        while (offset + 8 <= end) {
            val header = readRange(offset, 8)
            val atomSize = readMp4AtomSize(header, offset, end) ?: break
            if (atomSize < 8L || offset + atomSize > end) break
            val atomType = decodeMp4Type(header, 4)
            val contentStart = offset + 8
            val contentSizeLong = atomSize - 8L
            val candidate = if (contentSizeLong in 1L..MAX_EMBEDDED_LYRICS_BYTES.toLong()) {
                val contentSize = contentSizeLong.toInt()
                when (atomType) {
                    "©lyr" -> parseMp4LyricAtom(
                        payload = readRange(contentStart, contentSize),
                        atomType = atomType
                    )
                    "----" -> parseMp4FreeformAtom(readRange(contentStart, contentSize))
                    else -> null
                }
            } else {
                null
            }

            if (candidate != null && candidate.score > (bestCandidate?.score ?: Int.MIN_VALUE)) {
                bestCandidate = candidate
            }

            offset += atomSize
        }

        return bestCandidate
    }

    private fun parseMp4LyricAtom(payload: ByteArray, atomType: String): EmbeddedLyricsPayload? {
        val text = extractMp4DataText(payload)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return null
        return EmbeddedLyricsPayload(
            content = text,
            formatHint = detectEmbeddedFormatHint(text),
            score = if (lineTimestampRegex.containsMatchIn(text)) 6 else 5
        )
    }

    private fun parseMp4FreeformAtom(payload: ByteArray): EmbeddedLyricsPayload? {
        var offset = 0
        var mean: String? = null
        var name: String? = null
        var dataText: String? = null

        while (offset + 8 <= payload.size) {
            val size = readInt32(payload, offset).toLong()
            if (size < 8L || offset + size > payload.size) break
            val type = decodeMp4Type(payload, offset + 4)
            val bodyStart = offset + 8
            val bodyEnd = offset + size.toInt()
            when (type) {
                "mean" -> mean = decodeMp4TextBlock(payload, bodyStart, bodyEnd)
                "name" -> name = decodeMp4TextBlock(payload, bodyStart, bodyEnd)
                "data" -> dataText = decodeMp4DataBlock(payload, bodyStart, bodyEnd)
            }
            offset += size.toInt()
        }

        val normalizedName = listOfNotNull(mean, name).joinToString("/").lowercase(Locale.US)
        val text = dataText?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val looksLikeLyrics = normalizedName.contains("lyric") ||
            normalizedName.contains("karaoke") ||
            normalizedName.contains("lrc") ||
            lineTimestampRegex.containsMatchIn(text)
        if (!looksLikeLyrics) return null
        return EmbeddedLyricsPayload(
            content = text,
            formatHint = detectEmbeddedFormatHint(text),
            score = if (lineTimestampRegex.containsMatchIn(text)) 7 else 5
        )
    }

    private fun parseVorbisCommentBlock(payload: ByteArray, containerLabel: String): EmbeddedLyricsPayload? {
        if (payload.size < 8) return null
        var offset = 0
        val vendorLength = readLittleEndianInt32(payload, offset)
        offset += 4
        if (vendorLength < 0 || offset + vendorLength > payload.size) return null
        offset += vendorLength
        if (offset + 4 > payload.size) return null
        val commentCount = readLittleEndianInt32(payload, offset)
        offset += 4
        for (index in 0 until commentCount.coerceAtLeast(0)) {
            if (offset + 4 > payload.size) break
            val length = readLittleEndianInt32(payload, offset)
            offset += 4
            if (length <= 0 || offset + length > payload.size) break
            val comment = payload.copyOfRange(offset, offset + length).toString(StandardCharsets.UTF_8)
            offset += length
            val separator = comment.indexOf('=')
            if (separator <= 0) continue
            val key = comment.substring(0, separator).trim().lowercase(Locale.US)
            val value = comment.substring(separator + 1).trim()
            if (value.isBlank()) continue
            if (TEXT_LYRICS_KEYS.any { key.contains(it) }) {
                return EmbeddedLyricsPayload(
                    content = value,
                    formatHint = detectEmbeddedFormatHint(value),
                    score = if (lineTimestampRegex.containsMatchIn(value)) 7 else 5
                )
            }
        }
        return null
    }

    private fun parseOggPackets(data: ByteArray): List<ByteArray> {
        val packets = mutableListOf<ByteArray>()
        var pageOffset = 0
        var currentPacket = mutableListOf<Byte>()
        while (pageOffset + 27 <= data.size) {
            if (data.copyOfRange(pageOffset, pageOffset + 4).toString(StandardCharsets.ISO_8859_1) != "OggS") break
            val segmentCount = data[pageOffset + 26].toInt() and 0xFF
            val segmentTableStart = pageOffset + 27
            val segmentTableEnd = segmentTableStart + segmentCount
            if (segmentTableEnd > data.size) break
            var payloadOffset = segmentTableEnd
            for (index in 0 until segmentCount) {
                val segmentSize = data[segmentTableStart + index].toInt() and 0xFF
                if (payloadOffset + segmentSize > data.size) return packets
                repeat(segmentSize) { byteIndex ->
                    currentPacket.add(data[payloadOffset + byteIndex])
                }
                payloadOffset += segmentSize
                if (segmentSize < 255) {
                    packets.add(currentPacket.toByteArray())
                    currentPacket = mutableListOf()
                }
            }
            pageOffset = payloadOffset
        }
        return packets
    }

    private fun parseRiffInfoLyrics(data: ByteArray, start: Int, end: Int): EmbeddedLyricsPayload? {
        var offset = start
        while (offset + 8 <= end) {
            val chunkId = data.copyOfRange(offset, offset + 4).toString(StandardCharsets.ISO_8859_1)
            val chunkSize = readLittleEndianInt32(data, offset + 4).toLong() and 0xFFFFFFFFL
            val valueStart = offset + 8
            if (valueStart > end || chunkSize > (end - valueStart).toLong()) break
            val valueEnd = valueStart + chunkSize.toInt()
            val key = chunkId.trim().lowercase(Locale.US)
            val value = data.copyOfRange(valueStart, valueEnd)
                .toString(StandardCharsets.UTF_8)
                .replace("\u0000", "")
                .trim()
            if (value.isNotBlank() && (key == "ilyr" || key == "lyrc" || TEXT_LYRICS_KEYS.any { key.contains(it) })) {
                return EmbeddedLyricsPayload(
                    content = value,
                    formatHint = detectEmbeddedFormatHint(value),
                    score = if (lineTimestampRegex.containsMatchIn(value)) 6 else 4
                )
            }
            val nextOffset = valueEnd + (chunkSize and 1L).toInt()
            if (nextOffset <= offset) break
            offset = nextOffset
        }
        return null
    }

    private suspend fun parseLyricsFile(file: File, retrievalMethod: LyricsRetrievalMethod, artistList: List<String> = emptyList()): LyricsUiState? =
        runCatching {
            val content = file.readText()
            LyricsParser.parse(content, formatHintForFile(file), artistList).enrich(
                retrievalMethod = retrievalMethod,
                rawContent = content
            )
        }.onFailure { error ->
            Log.e(TAG, "Error al leer lyrics desde ${file.absolutePath}", error)
        }.getOrNull()?.takeUnless { it.isEmpty }

    private fun persistApiResult(audioFile: File?, title: String, artist: String, lyrics: LyricsUiState) {
        val content = lyrics.rawContent?.takeIf { it.isNotBlank() } ?: return
        runCatching {
            val lyricsDir = ensureLyricsDir()
            val extension = extensionForFormat(lyrics.format)

            val cleanArtist = sanitizeFileSegment(artist)
            val cleanTitle = sanitizeFileSegment(title)

            val primaryName = if (cleanArtist.isNotBlank() && cleanTitle.isNotBlank()) {
                val combined = "$cleanArtist - $cleanTitle"
                if (combined.length > 64) {
                    buildInternalCacheKey(artist, title, null)
                } else {
                    combined
                }
            } else if (cleanTitle.isNotBlank()) {
                if (cleanTitle.length > 64) {
                    buildInternalCacheKey("", title, null)
                } else {
                    cleanTitle
                }
            } else if (audioFile != null) {
                buildInternalCacheKey("", "", audioFile)
            } else {
                return
            }

            File(lyricsDir, "$primaryName.$extension").writeText(content)
        }.onFailure { error ->
            Log.e(TAG, "No se pudo guardar lyrics en cache", error)
        }
    }

    private fun decryptMusixmatch(input: String): String {
        if (input.isBlank()) return input
        val trimmed = input.trim()
        if (trimmed.startsWith("[") || trimmed.startsWith("{")) return input

        val key = "mUSiCmA7cH"
        val sb = StringBuilder(input.length)
        for (i in input.indices) {
            val decryptedChar = (input[i].code xor key[i % key.length].code).toChar()
            sb.append(decryptedChar)
        }
        val decrypted = sb.toString()
        val decryptedTrimmed = decrypted.trim()

        if (decryptedTrimmed.startsWith("[") || decryptedTrimmed.startsWith("{") || isPrintableText(decryptedTrimmed)) {
            return decrypted
        }

        return input
    }

    private fun isPrintableText(text: String): Boolean {
        if (text.isBlank()) return false
        var printable = 0
        for (c in text) {
            if (c.isLetterOrDigit() || c.isWhitespace() || c in ".,!?'\":;-()[]{}<>/*+=_&$#@!~`^") {
                printable++
            }
        }
        return (printable.toDouble() / text.length) > 0.70
    }

    private fun isGarbageLyrics(state: LyricsUiState): Boolean {
        val text = state.plainText ?: state.syncedLines.joinToString("\n") { it.text }
        if (text.isBlank()) return false
        return !isPrintableText(text) || text.contains("Wob gopini") || text.contains("Tefe woxica")
    }

    private fun sanitizeSearchTerm(text: String): String {
        if (text.isBlank()) return ""
        return text
            .replace(Regex("""\s*[•·|].*$"""), "")
            .replace(Regex(" -?\\s*Topic\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^\\s*-\\s*"), "")
            .replace(Regex("""(?i)\(.*?(video|audio|en vivo|live|lyric|oficial|visualizer|remaster).*?\)"""), "")
            .replace(Regex("""(?i)\[.*?(video|audio|en vivo|live|lyric|oficial|visualizer|remaster).*?\]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun buildInternalCacheKey(artist: String, title: String, audioFile: File?): String {
        val cleanArtist = sanitizeFileSegment(artist)
        val cleanTitle = sanitizeFileSegment(title)
        val combined = if (cleanArtist.isNotBlank() && cleanTitle.isNotBlank()) {
            "$cleanArtist - $cleanTitle"
        } else if (cleanTitle.isNotBlank()) {
            cleanTitle
        } else {
            audioFile?.absolutePath ?: "unknown"
        }

        return if (combined.length > 64 || combined.contains("?") || combined.contains("%")) {
            val md5 = java.security.MessageDigest.getInstance("MD5")
            md5.digest(combined.lowercase(Locale.US).toByteArray()).joinToString("") { "%02x".format(it) }
        } else {
            combined.lowercase(Locale.US)
        }
    }

    private fun ensureLyricsDir(): File =
        File(context.filesDir, "lyrics").apply {
            if (!exists()) mkdirs()
        }

    private fun formatHintForFile(file: File): LyricsFormat = when (file.extension.lowercase(Locale.US)) {
        "lrc" -> LyricsFormat.LRC
        "elrc" -> LyricsFormat.ELRC
        "ttml" -> LyricsFormat.TTML
        "txt" -> LyricsFormat.PLAIN
        else -> LyricsFormat.OTHER
    }

    private fun extensionForFormat(format: LyricsFormat): String = when (format) {
        LyricsFormat.TTML -> "ttml"
        LyricsFormat.PLAIN -> "txt"
        LyricsFormat.OTHER -> "txt"
        LyricsFormat.ELRC,
        LyricsFormat.ELRC_MULTI_PERSON -> "elrc"
        else -> "lrc"
    }

    private fun sanitizeFileSegment(value: String): String =
        value.trim().replace(Regex("""[\\/:*?"<>|]"""), "_")

    private fun findLyricsSidecarFiles(directory: File, baseName: String): List<File> {
        val normalizedBase = baseName.lowercase(Locale.US)
        val files = directory.listFiles().orEmpty()

        val prioritized = files
            .filter { file ->
                file.isFile &&
                    file.canRead() &&
                    file.nameWithoutExtension.equals(baseName, ignoreCase = true) &&
                    file.extension.lowercase(Locale.US) in SUPPORTED_SIDECAR_EXTENSIONS
            }
            .sortedBy { SUPPORTED_SIDECAR_EXTENSIONS.indexOf(it.extension.lowercase(Locale.US)) }

        val others = files
            .filter { file ->
                file.isFile &&
                    file.canRead() &&
                    file.nameWithoutExtension.lowercase(Locale.US) == normalizedBase &&
                    file.extension.lowercase(Locale.US) !in SUPPORTED_SIDECAR_EXTENSIONS &&
                    file.extension.lowercase(Locale.US) !in AUDIO_EXTENSIONS
            }
            .sortedBy { it.extension.lowercase(Locale.US) }

        return prioritized + others
    }

    private fun trimMemoryCacheLocked() {
        while (memoryCache.size > MAX_MEMORY_CACHE_SIZE) {
            val eldestKey = memoryCache.entries.firstOrNull()?.key ?: return
            memoryCache.remove(eldestKey)
        }
    }

    private fun LyricsUiState.enrich(
        retrievalMethod: LyricsRetrievalMethod,
        provider: String? = null,
        rawContent: String? = this.rawContent
    ): LyricsUiState = copy(
        retrievalMethod = retrievalMethod,
        provider = provider,
        rawContent = rawContent
    )

    private fun findMp4AtomPath(
        totalSize: Long,
        readRange: (start: Long, length: Int) -> ByteArray,
        path: List<String>
    ): Mp4AtomRange? {
        fun search(start: Long, end: Long, depth: Int): Mp4AtomRange? {
            if (depth >= path.size) return null
            var offset = start
            while (offset + 8 <= end) {
                val header = readRange(offset, 8)
                val atomSize = readMp4AtomSize(header, offset, end) ?: break
                if (atomSize < 8L || offset + atomSize > end) break
                val atomType = decodeMp4Type(header, 4)
                val headerSize = if (atomType == "meta") 12L else 8L
                val contentStart = offset + headerSize
                val contentSize = atomSize - headerSize
                if (atomType == path[depth]) {
                    if (depth == path.lastIndex) {
                        return Mp4AtomRange(contentStart, contentSize)
                    }
                    val result = search(contentStart, contentStart + contentSize, depth + 1)
                    if (result != null) return result
                }
                offset += atomSize
            }
            return null
        }

        return search(0L, totalSize, 0)
    }

    private fun readMp4AtomSize(header: ByteArray, offset: Long, end: Long): Long? {
        val size32 = readInt32(header, 0).toLong() and 0xFFFFFFFFL
        return when {
            size32 == 0L -> end - offset
            size32 == 1L -> null
            else -> size32
        }
    }

    private fun decodeMp4Type(data: ByteArray, offset: Int): String =
        String(data, offset, 4, Charsets.ISO_8859_1)

    private fun readInt32(data: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).int

    private fun readLittleEndianInt32(data: ByteArray, offset: Int): Int =
        ByteBuffer.wrap(data, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int

    private fun extractMp4DataText(payload: ByteArray): String? {
        var offset = 0
        while (offset + 8 <= payload.size) {
            val size = readInt32(payload, offset).toLong()
            if (size < 8L || offset + size > payload.size) break
            val type = decodeMp4Type(payload, offset + 4)
            if (type == "data") {
                return decodeMp4DataBlock(payload, offset + 8, offset + size.toInt())
            }
            offset += size.toInt()
        }
        return null
    }

    private fun decodeMp4TextBlock(data: ByteArray, start: Int, end: Int): String {
        val payloadStart = (start + 4).coerceAtMost(end)
        return data.copyOfRange(payloadStart, end)
            .toString(StandardCharsets.UTF_8)
            .replace("\u0000", "")
    }

    private fun decodeMp4DataBlock(data: ByteArray, start: Int, end: Int): String {
        val payloadStart = (start + 8).coerceAtMost(end)
        if (payloadStart >= end) return ""
        val raw = data.copyOfRange(payloadStart, end)
        val utf8 = raw.toString(StandardCharsets.UTF_8).replace("\u0000", "").trim()
        if (utf8.isNotBlank()) return utf8
        return raw.toString(StandardCharsets.UTF_16).replace("\u0000", "").trim()
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private data class Mp4AtomRange(
        val start: Long,
        val size: Long,
    )

    private fun getCleanArtistList(title: String, artist: String): List<String> {
        val combined = "$artist $title"
        // Regex para capturar nombres de artistas separados por delimitadores comunes
        // y también dentro de paréntesis (feat. X), (with X), (con X)
        val separators = Regex("""(?i)\s*(?:,|&|and|feat\.?|ft\.?|with|con|featuring|x|/|(?<=\s)y(?=\s))\s+""")
        
        // 1. Extraer lo que está entre paréntesis que empiece con indicadores de colaboración
        val parenRegex = Regex("""(?i)\((?:feat\.?|ft\.?|with|con|featuring)\s+([^)]+)\)""")
        val featFromCombined = parenRegex.findAll(combined).map { it.groupValues[1] }.toList()
        
        // 2. Limpiar el artista principal de paréntesis de feat
        val cleanArtistField = artist.replace(parenRegex, "").trim()
        
        // 3. Dividir el artista principal por separadores
        val mainArtists = cleanArtistField.split(separators).map { it.trim() }
        
        // 4. Combinar todo
        return (mainArtists + featFromCombined.flatMap { it.split(separators) })
            .map { it.trim() }
            .map { it.replace(Regex("""(?i)\(.*\)|\[.*\]"""), "").trim() }
            .filter { it.length > 2 }
            .distinct()
    }
}
