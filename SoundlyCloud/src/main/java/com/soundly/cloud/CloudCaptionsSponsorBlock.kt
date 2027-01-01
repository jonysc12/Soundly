package com.soundly.cloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Resolución de videoclips silenciosos ([MutedVideo]), búsqueda del videoclip oficial,
 * offsets de introducción vía SponsorBlock (`music_offtopic`) y subtítulos sincronizados.
 * Toda la red HTTP usa clientes derivados de [sharedHttpClient] sin `HttpURLConnection`.
 */
internal class CloudCaptionsSponsorBlock(
    private val configClient: InnerTubeConfigClient,
    private val streamResolver: CloudStreamResolver,
    private val playbackSettings: StateFlow<CloudPlaybackSettings>,
    private val connectionMonitor: CloudConnectionMonitor,
) {
    private val mutedVideoCache = LinkedHashMap<Pair<String, CloudVideoQuality>, Pair<MutedVideo, Long>>(16, 0.75f, true)
    private val castVideoCache = LinkedHashMap<String, Pair<CastVideoStream?, Long>>(16, 0.75f, true)
    private val officialVideoCache = LinkedHashMap<String, Pair<String?, Long>>(16, 0.75f, true)
    private val captionCache = LinkedHashMap<String, List<TimedCaption>>(16, 0.75f, true)
    private val videoLookupLock = Any()

    private val videoIntroOffsetCache = ConcurrentHashMap<String, Long>()

    private val sponsorBlockClient: OkHttpClient by lazy {
        deriveSharedHttpClient {
            connectTimeout(1_200, TimeUnit.MILLISECONDS)
            readTimeout(1_400, TimeUnit.MILLISECONDS)
            callTimeout(1_600, TimeUnit.MILLISECONDS)
        }
    }

    private val captionsHttpClient: OkHttpClient by lazy {
        deriveSharedHttpClient {
            connectTimeout(4, TimeUnit.SECONDS)
            readTimeout(4, TimeUnit.SECONDS)
            callTimeout(6, TimeUnit.SECONDS)
            followRedirects(true)
            followSslRedirects(true)
        }
    }

    /**
     * URL de vídeo sin audio del mismo `videoId` que suena, minteada con el
     * mismo cliente que el audio para que el CDN la acepte.
     */
    suspend fun resolveMutedVideo(videoId: String, forceRefresh: Boolean = false): MutedVideo? {
        if (!InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(videoId)) return null
        val quality = playbackSettings.value.videoFor(connectionMonitor.current()) ?: return null
        val cacheKey = videoId to quality
        if (!forceRefresh) {
            synchronized(videoLookupLock) {
                mutedVideoCache[cacheKey]?.takeIf { System.currentTimeMillis() - it.second < 20 * 60_000L }
            }?.let { return it.first }
        }
        configClient.ensureInitialized()
        val resolved = withContext(Dispatchers.IO) {
            for (attempt in streamResolver.innerTubeClientsFor(videoId)) {
                val poTokens = if (attempt.usePoToken) configClient.poTokensFor(videoId) else null
                val json = configClient.fetchPlayerApiData(
                    videoId = videoId,
                    clientName = attempt.clientName,
                    clientVersion = attempt.clientVersion,
                    clientNumber = attempt.clientNumber,
                    userAgent = attempt.ua,
                    useAuth = attempt.useAuth,
                    forceHost = attempt.forceHost,
                    poToken = poTokens?.playerRequestToken,
                ) ?: continue
                extractCaptionsFromPlayerJson(videoId, json)
                val videoDetails = json.optJSONObject("videoDetails")
                val author = videoDetails?.optString("author").orEmpty()
                val musicVideoType = videoDetails?.optString("musicVideoType").orEmpty()
                val topic = musicVideoType.contains("ATV") || author.endsWith(" - Topic", ignoreCase = true)
                val picked = streamResolver.extractBestVideoUrlFromPlayerJson(json, quality)
                if (picked == null || topic) {
                    if (topic) return@withContext MutedVideo(videoId, null, null, true)
                    continue
                }
                val candidate = streamResolver.appendStreamingPoToken(picked.first, poTokens?.streamingToken)
                StreamHeaders.register(candidate, attempt.ua, mimeType = picked.second)
                if (!streamResolver.isStreamUrlPlayable(candidate)) {
                    streamResolver.markClientRefused(videoId, attempt.clientName, attempt.clientVersion)
                    continue
                }
                return@withContext MutedVideo(videoId, candidate, picked.second, topic)
            }
            null
        } ?: return null
        synchronized(videoLookupLock) {
            mutedVideoCache[cacheKey] = resolved to System.currentTimeMillis()
            while (mutedVideoCache.size > 32) {
                val eldest = mutedVideoCache.entries.firstOrNull() ?: break
                mutedVideoCache.remove(eldest.key)
            }
        }
        return resolved
    }

    /**
     * Resuelve un stream multiplexado (vídeo + audio en un solo MP4) listo para Chromecast.
     * Si el [videoId] actual es un track Topic (carátula fija) o no hay [videoId], busca el
     * videoclip oficial por [title] y [artist].
     */
    suspend fun resolveCastVideo(
        videoId: String?,
        title: String,
        artist: String,
        forceRefresh: Boolean = false,
    ): CastVideoStream? {
        val quality = playbackSettings.value.videoQuality
        val cleanId = videoId?.trim()?.takeIf { InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(it) }
        val cacheKey = "${cleanId.orEmpty()}|${title.trim().lowercase()}|${artist.trim().lowercase()}|${quality.name}"
        if (!forceRefresh) {
            synchronized(videoLookupLock) {
                castVideoCache[cacheKey]?.takeIf { System.currentTimeMillis() - it.second < 20 * 60_000L }
            }?.let { return it.first }
        }
        configClient.ensureInitialized()

        suspend fun fetchMuxedForId(targetId: String, allowTopic: Boolean): Pair<CastVideoStream?, Boolean> =
            withContext(Dispatchers.IO) {
                var isTopic = false
                for (attempt in streamResolver.innerTubeClientsFor(targetId)) {
                    val poTokens = if (attempt.usePoToken) configClient.poTokensFor(targetId) else null
                    val json = configClient.fetchPlayerApiData(
                        videoId = targetId,
                        clientName = attempt.clientName,
                        clientVersion = attempt.clientVersion,
                        clientNumber = attempt.clientNumber,
                        userAgent = attempt.ua,
                        useAuth = attempt.useAuth,
                        forceHost = attempt.forceHost,
                        poToken = poTokens?.playerRequestToken,
                    ) ?: continue
                    val videoDetails = json.optJSONObject("videoDetails")
                    val author = videoDetails?.optString("author").orEmpty()
                    val musicVideoType = videoDetails?.optString("musicVideoType").orEmpty()
                    val topic = musicVideoType.contains("ATV") || author.endsWith(" - Topic", ignoreCase = true)
                    if (topic && !allowTopic) {
                        isTopic = true
                        return@withContext null to true
                    }
                    val picked = streamResolver.extractBestMuxedVideoUrlFromPlayerJson(json, quality) ?: continue
                    val candidate = streamResolver.appendStreamingPoToken(picked.url, poTokens?.streamingToken)
                    StreamHeaders.register(candidate, attempt.ua, mimeType = picked.mimeType)
                    if (!streamResolver.isStreamUrlPlayable(candidate)) {
                        streamResolver.markClientRefused(targetId, attempt.clientName, attempt.clientVersion)
                        continue
                    }
                    return@withContext picked.copy(videoId = targetId, url = candidate) to false
                }
                null to isTopic
            }

        var resolved: CastVideoStream? = null
        if (cleanId != null) {
            val (ownStream, _) = fetchMuxedForId(cleanId, allowTopic = false)
            resolved = ownStream
        }
        if (resolved == null && title.isNotBlank()) {
            val officialId = findOfficialMusicVideoId(title, artist)
            if (officialId != null && officialId != cleanId) {
                val (officialStream, _) = fetchMuxedForId(officialId, allowTopic = false)
                resolved = officialStream
            }
        }
        synchronized(videoLookupLock) {
            castVideoCache[cacheKey] = resolved to System.currentTimeMillis()
            while (castVideoCache.size > 32) {
                val eldest = castVideoCache.entries.firstOrNull() ?: break
                castVideoCache.remove(eldest.key)
            }
        }
        return resolved
    }

    /**
     * Consulta SponsorBlock (`music_offtopic`) para detectar si el videoclip tiene una intro
     * no musical y devolver el milisegundo exacto donde empieza la canción.
     */
    suspend fun fetchMusicVideoIntroOffsetMs(videoId: String): Long? = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (!InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(cleanId)) return@withContext null
        videoIntroOffsetCache[cleanId]?.let { cached ->
            return@withContext if (cached > 0L) cached else null
        }

        val offsetMs = try {
            withTimeoutOrNull(1_600L) {
                val httpUrl = SPONSORBLOCK_BASE_URL.toHttpUrlOrNull()
                    ?.newBuilder()
                    ?.addQueryParameter("videoID", cleanId)
                    ?.addQueryParameter("category", "music_offtopic")
                    ?.build()
                    ?: return@withTimeoutOrNull 0L

                val request = Request.Builder()
                    .url(httpUrl)
                    .get()
                    .header("Accept", "application/json")
                    .build()

                sponsorBlockClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use 0L
                    val body = readBoundedResponseBody(resp, 1L * 1024L * 1024L)
                    if (body.isBlank()) return@use 0L
                    val arr = JSONArray(body)
                    var bestIntroEndMs = 0L
                    for (i in 0 until arr.length()) {
                        val segObj = arr.optJSONObject(i) ?: continue
                        val seg = segObj.optJSONArray("segment") ?: continue
                        if (seg.length() >= 2) {
                            val startSec = seg.optDouble(0, -1.0)
                            val endSec = seg.optDouble(1, -1.0)
                            if (startSec in 0.0..15.0 && endSec > startSec + 1.5) {
                                val endMs = (endSec * 1000.0).toLong()
                                if (endMs > bestIntroEndMs) bestIntroEndMs = endMs
                            }
                        }
                    }
                    bestIntroEndMs
                }
            } ?: 0L
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0L
        }

        videoIntroOffsetCache[cleanId] = offsetMs
        if (offsetMs > 0L) offsetMs else null
    }

    /**
     * El videoclip oficial de una canción que no es ella misma el vídeo.
     */
    suspend fun findOfficialMusicVideoId(title: String, artist: String): String? = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(
            Regex("(?i)\\s*[\\[\\(](official|video|audio|lyrics?|visualizer|remaster(ed)?|feat\\.?|ft\\.?)[^\\]\\)]*[\\]\\)]"),
            ""
        ).trim()
        val cleanArtist = artist.cleanYouTubeArtist().trim()
        if (cleanTitle.isBlank()) return@withContext null
        val key = "${cleanTitle.lowercase()}|${cleanArtist.lowercase()}"
        synchronized(videoLookupLock) {
            officialVideoCache[key]?.takeIf { System.currentTimeMillis() - it.second < 30 * 60_000L }
        }?.let { return@withContext it.first }

        configClient.ensureInitialized()
        val found = try {
            val query = if (cleanArtist.isNotBlank()) "$cleanTitle $cleanArtist official video" else "$cleanTitle official video"
            val extractor = ServiceList.YouTube.getSearchExtractor(query, listOf("videos"), "relevance")
            extractor.fetchPage()
            val wantedTitle = cleanTitle.normalizeLookup()
            val wantedArtist = cleanArtist.normalizeLookup()
            val wantedArtistStripped = wantedArtist.replace(" ", "")

            SearchInfo.getInfo(extractor).relatedItems
                .filterIsInstance<StreamInfoItem>()
                .mapNotNull { item ->
                    val id = item.url.substringAfter("v=", "").substringBefore("&").takeIf { it.length == 11 }
                        ?: return@mapNotNull null
                    val name = item.name.orEmpty()
                    val uploader = item.uploaderName.orEmpty()
                    if (uploader.endsWith(" - Topic", ignoreCase = true)) return@mapNotNull null
                    if (item.duration in 1L..45L) return@mapNotNull null

                    val normName = name.normalizeLookup()
                    val normUploader = uploader.normalizeLookup().replace("vevo", "").trim()
                    val normUploaderStripped = normUploader.replace(" ", "")

                    val titleHit = containsNormalizedMatch(normName, wantedTitle)
                    if (!titleHit) return@mapNotNull null

                    val artistHit = wantedArtist.isBlank() ||
                        containsNormalizedMatch(normUploader, wantedArtist) ||
                        (wantedArtistStripped.isNotBlank() && (
                            normUploaderStripped.contains(wantedArtistStripped) ||
                                normName.replace(" ", "").contains(wantedArtistStripped)
                            ))
                    if (!artistHit) return@mapNotNull null

                    val lowerName = name.lowercase()
                    val lowerWanted = cleanTitle.lowercase()
                    if (OFFICIAL_VIDEO_BLOCKED_TOKENS.any { token -> lowerName.contains(token) && !lowerWanted.contains(token) }) {
                        return@mapNotNull null
                    }

                    var score = 100
                    val isOfficialChannel = uploader.endsWith("VEVO", ignoreCase = true) ||
                        item.isUploaderVerified ||
                        (wantedArtist.isNotBlank() && normUploader == wantedArtist)
                    if (isOfficialChannel) score += 45

                    if (lowerName.contains("official music video")) score += 40
                    else if (lowerName.contains("official video") || lowerName.contains("video oficial")) score += 35
                    else if (lowerName.contains("official") || lowerName.contains("oficial")) score += 20
                    if (lowerName.contains("video")) score += 10

                    if (!isOfficialChannel && !lowerName.contains("official") && !lowerName.contains("oficial")) {
                        return@mapNotNull null
                    }

                    Triple(id, score, item.duration)
                }
                .sortedWith(compareByDescending<Triple<String, Int, Long>> { it.second }.thenBy { it.third })
                .firstOrNull()
                ?.first
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        synchronized(videoLookupLock) {
            officialVideoCache[key] = found to System.currentTimeMillis()
            while (officialVideoCache.size > 48) {
                val eldest = officialVideoCache.entries.firstOrNull() ?: break
                officialVideoCache.remove(eldest.key)
            }
        }
        found
    }

    /**
     * Subtítulos del vídeo para sincronizar audio/vídeo.
     */
    suspend fun captionCues(videoId: String): List<TimedCaption> = withContext(Dispatchers.IO) {
        if (!InnerTubeConfigClient.YOUTUBE_VIDEO_ID_REGEX.matches(videoId)) return@withContext emptyList()
        synchronized(videoLookupLock) { captionCache[videoId] }?.let { return@withContext it }
        configClient.ensureInitialized()
        val direct = try {
            var found: List<TimedCaption>? = null
            for (attempt in streamResolver.innerTubeClientsFor(videoId)) {
                val poTokens = if (attempt.usePoToken) configClient.poTokensFor(videoId) else null
                val json = configClient.fetchPlayerApiData(
                    videoId = videoId,
                    clientName = attempt.clientName,
                    clientVersion = attempt.clientVersion,
                    clientNumber = attempt.clientNumber,
                    userAgent = attempt.ua,
                    useAuth = attempt.useAuth,
                    forceHost = attempt.forceHost,
                    poToken = poTokens?.playerRequestToken,
                ) ?: continue
                val fromJson = extractCaptionsFromPlayerJson(videoId, json)
                if (!fromJson.isNullOrEmpty()) {
                    found = fromJson
                    break
                }
            }
            found.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val cues = if (direct.isNotEmpty()) {
            direct
        } else {
            try {
                val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
                val track = info.subtitles
                    .sortedBy { if (it.isAutoGenerated) 0 else 1 }
                    .firstOrNull()
                val body = track?.content?.let(::readCaptionBody)
                if (body != null) parseCaptionBody(body) else emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
        synchronized(videoLookupLock) {
            captionCache[videoId] = cues
            while (captionCache.size > 24) {
                val eldest = captionCache.entries.firstOrNull() ?: break
                captionCache.remove(eldest.key)
            }
        }
        cues
    }

    private fun extractCaptionsFromPlayerJson(videoId: String, json: JSONObject): List<TimedCaption>? {
        val tracks = json.optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")
            ?.optJSONArray("captionTracks") ?: return null
        if (tracks.length() == 0) return null
        var selectedUrl: String? = null
        for (i in 0 until tracks.length()) {
            val track = tracks.optJSONObject(i) ?: continue
            val url = track.optString("baseUrl")
            if (url.isBlank()) continue
            val kind = track.optString("kind")
            if (kind != "asr") {
                selectedUrl = url
                break
            }
            if (selectedUrl == null) selectedUrl = url
        }
        val targetUrl = selectedUrl ?: return null
        val fetchUrl = if (targetUrl.contains("fmt=")) targetUrl else "$targetUrl&fmt=json3"
        val body = readCaptionBody(fetchUrl) ?: return null
        val cues = parseCaptionBody(body)
        if (cues.isNotEmpty()) {
            synchronized(videoLookupLock) {
                captionCache[videoId] = cues
            }
            return cues
        }
        return null
    }

    private fun readCaptionBody(url: String): String? {
        if (url.isBlank()) return null
        val httpUrl = url.toHttpUrlOrNull() ?: return null
        if (httpUrl.scheme != "https" && httpUrl.scheme != "http") return null
        return try {
            val req = Request.Builder()
                .url(httpUrl)
                .get()
                .header("User-Agent", streamResolver.exoPlayerUserAgent)
                .build()
            captionsHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                readBoundedResponseBody(resp, 4L * 1024L * 1024L).takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseCaptionBody(body: String): List<TimedCaption> {
        val trimmed = body.trimStart()
        val cues = when {
            trimmed.startsWith("{") -> parseJson3Captions(trimmed)
            trimmed.contains("<transcript") || trimmed.contains("<text ") -> parseSrv1Captions(trimmed)
            trimmed.contains("<p ") && trimmed.contains("t=") -> parseSrv3Captions(trimmed)
            else -> parseVttCaptions(trimmed)
        }
        return cues.filter { it.text.isNotBlank() }.sortedBy { it.startMs }
    }

    private fun parseVttCaptions(body: String): List<TimedCaption> {
        val stamp = Regex("""(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{3})""")
        val cues = mutableListOf<TimedCaption>()
        var pending: Long? = null
        val text = StringBuilder()
        fun flush() {
            val start = pending ?: return
            val line = text.toString().replace(Regex("<[^>]+>"), "").trim()
            if (line.isNotBlank()) cues.add(TimedCaption(start, decodeCaption(line)))
            pending = null
            text.clear()
        }
        for (raw in body.lineSequence()) {
            val line = raw.trim()
            val match = stamp.find(line)
            if (line.contains("-->") && match != null) {
                flush()
                pending = vttMillis(match)
            } else if (pending != null && line.isNotBlank() && !line.startsWith("WEBVTT") && !line.startsWith("NOTE")) {
                if (text.isNotEmpty()) text.append(' ')
                text.append(line)
            } else if (line.isBlank()) {
                flush()
            }
        }
        flush()
        return cues
    }

    private fun vttMillis(match: MatchResult): Long {
        val hours = match.groupValues[1].removeSuffix(":").toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLong()
        val seconds = match.groupValues[3].toLong()
        val millis = match.groupValues[4].toLong()
        return ((hours * 60 + minutes) * 60 + seconds) * 1000 + millis
    }

    private fun parseSrv1Captions(body: String): List<TimedCaption> {
        val pattern = Regex("""<text start="([^"]+)" dur="[^"]*"[^>]*>(.*?)</text>""", RegexOption.DOT_MATCHES_ALL)
        return pattern.findAll(body).map { match ->
            val start = ((match.groupValues[1].toDoubleOrNull() ?: 0.0) * 1000).toLong()
            TimedCaption(start, decodeCaption(match.groupValues[2].replace(Regex("<[^>]+>"), "")))
        }.toList()
    }

    private fun parseSrv3Captions(body: String): List<TimedCaption> {
        val pattern = Regex("""<p t="(\d+)"[^>]*>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
        return pattern.findAll(body).map { match ->
            val text = match.groupValues[2].replace(Regex("<[^>]+>"), "")
            TimedCaption(match.groupValues[1].toLong(), decodeCaption(text))
        }.toList()
    }

    private fun parseJson3Captions(body: String): List<TimedCaption> {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val events = json.optJSONArray("events") ?: return emptyList()
        val cues = mutableListOf<TimedCaption>()
        for (i in 0 until events.length()) {
            val event = events.optJSONObject(i) ?: continue
            val segs = event.optJSONArray("segs") ?: continue
            val text = buildString {
                for (s in 0 until segs.length()) {
                    append(segs.optJSONObject(s)?.optString("utf8").orEmpty())
                }
            }.trim()
            if (text.isBlank() || text == "\n") continue
            cues.add(TimedCaption(event.optLong("tStartMs"), decodeCaption(text.replace("\n", " "))))
        }
        return cues
    }

    private fun decodeCaption(text: String): String =
        text.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private companion object {
        const val SPONSORBLOCK_BASE_URL = "https://sponsor.ajay.app/api/skipSegments"
        val OFFICIAL_VIDEO_BLOCKED_TOKENS = listOf(
            "cover", "remix", "slowed", "reverb", "sped up", "nightcore",
            "karaoke", "lyric", "lyrics", "letra", "sub español", "subtitulada",
            "reaction", "reacción", "live", "en vivo", "concert", "concierto",
            "acoustic", "acústico", "instrumental", "teaser", "trailer", "tutorial",
            "audio only", "official audio",
        )
    }
}
