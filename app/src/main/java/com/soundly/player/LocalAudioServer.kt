package com.soundly.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LocalAudioServer(
    private val context: Context,
    port: Int = 8080,
    private val allowLanForCast: Boolean = false,
    private val httpClientProvider: (() -> OkHttpClient)? = null,
    private val userAgentProvider: ((String) -> String?)? = null,
    private val extraHeadersProvider: ((String) -> Map<String, String>)? = null,
) : NanoHTTPD(
    if (allowLanForCast) findInitialLanBindHost(context) ?: LOOPBACK_HOST else LOOPBACK_HOST,
    port,
) {

    private data class ProxyEntry(val url: String, val mimeType: String)
    private data class ContentEntry(val uri: Uri, val mimeType: String?)

    private val registryLock = Any()
    private val registeredTracks = object : LinkedHashMap<String, File>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, File>?): Boolean {
            val shouldRemove = size > MAX_REGISTERED_TRACKS
            if (shouldRemove && eldest != null && pathToId[eldest.value.path] == eldest.key) {
                pathToId.remove(eldest.value.path)
            }
            return shouldRemove
        }
    }
    private val pathToId = HashMap<String, String>()

    private val registeredContent = object : LinkedHashMap<String, ContentEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ContentEntry>?): Boolean {
            val shouldRemove = size > MAX_REGISTERED_TRACKS
            if (shouldRemove && eldest != null && contentUriToId[eldest.value.uri.toString()] == eldest.key) {
                contentUriToId.remove(eldest.value.uri.toString())
            }
            return shouldRemove
        }
    }
    private val contentUriToId = HashMap<String, String>()

    private val registeredArtwork = object : LinkedHashMap<String, Uri>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Uri>?): Boolean {
            val shouldRemove = size > MAX_REGISTERED_ARTWORK
            if (shouldRemove && eldest != null && artworkUriToId[eldest.value.toString()] == eldest.key) {
                artworkUriToId.remove(eldest.value.toString())
            }
            return shouldRemove
        }
    }
    private val artworkUriToId = HashMap<String, String>()

    private val registeredProxies = object : LinkedHashMap<String, ProxyEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProxyEntry>?): Boolean {
            val shouldRemove = size > MAX_REGISTERED_PROXIES
            if (shouldRemove && eldest != null && proxyUrlToId[eldest.value.url] == eldest.key) {
                proxyUrlToId.remove(eldest.value.url)
            }
            return shouldRemove
        }
    }
    private val proxyUrlToId = HashMap<String, String>()

    @Volatile
    private var sessionToken: String = generateSessionToken()

    private val workerCounter = AtomicInteger(0)
    private val requestExecutor = Executors.newFixedThreadPool(MAX_CONCURRENT_REQUESTS) { runnable ->
        Thread(runnable, "LocalAudioServer-${workerCounter.incrementAndGet()}").apply { isDaemon = true }
    }

    init {
        setAsyncRunner(object : AsyncRunner {
            private val running = java.util.Collections.synchronizedList(mutableListOf<ClientHandler>())
            override fun closeAll() {
                synchronized(running) {
                    running.toList().forEach { runCatching { it.close() } }
                    running.clear()
                }
            }
            override fun closed(clientHandler: ClientHandler) {
                running.remove(clientHandler)
            }
            override fun exec(code: ClientHandler) {
                running.add(code)
                try {
                    requestExecutor.execute(code)
                } catch (_: RejectedExecutionException) {
                    running.remove(code)
                    runCatching { code.close() }
                }
            }
        })
    }

    override fun start() {
        super.start()
    }

    override fun stop() {
        super.stop()
        clearTracks()
        sessionToken = generateSessionToken()
    }

    fun registerTrack(id: String, file: File): Boolean {
        if (id.isBlank()) return false
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return false
        if (!isAllowedMediaFile(canonical)) return false
        synchronized(registryLock) {
            val previous = registeredTracks.put(id, canonical)
            if (previous != null && previous.path != canonical.path && pathToId[previous.path] == id) {
                pathToId.remove(previous.path)
            }
            pathToId[canonical.path] = id
        }
        return true
    }

    fun unregisterTrack(id: String) {
        synchronized(registryLock) {
            val removed = registeredTracks.remove(id)
            if (removed != null && pathToId[removed.path] == id) {
                pathToId.remove(removed.path)
            }
        }
    }

    fun clearTracks() {
        synchronized(registryLock) {
            registeredTracks.clear()
            pathToId.clear()
            registeredContent.clear()
            contentUriToId.clear()
            registeredArtwork.clear()
            artworkUriToId.clear()
            registeredProxies.clear()
            proxyUrlToId.clear()
        }
    }

    override fun serve(session: IHTTPSession): Response {
        if (!isAllowedRemoteClient(session.remoteIpAddress)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")
        }

        if (session.method == Method.OPTIONS) {
            return newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "").withCors(session)
        }

        val method = session.method
        if (method != Method.GET && method != Method.HEAD) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "Method Not Allowed").withCors(session)
        }

        val params = session.parameters
        val providedToken = params[PARAM_TOKEN]?.firstOrNull().orEmpty()
        if (!isValidSessionToken(providedToken)) {
            return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "Unauthorized")
        }

        val id = params[PARAM_ID]?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)

        val isHead = method == Method.HEAD
        return when (session.uri) {
            STREAM_PATH -> {
                val file = synchronized(registryLock) { registeredTracks[id] }
                    ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)
                if (!file.exists() || !file.isFile || !file.canRead()) {
                    return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)
                }
                try {
                    serveTrackFile(session, file, isHead = isHead).withCors(session)
                } catch (e: Exception) {
                    Log.e(TAG, "Error serving file", e)
                    newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Internal Server Error").withCors(session)
                }
            }
            CONTENT_PATH -> {
                val entry = synchronized(registryLock) { registeredContent[id] }
                    ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)
                try {
                    serveContentUri(session, entry.uri, entry.mimeType, isHead = isHead).withCors(session)
                } catch (e: Exception) {
                    Log.e(TAG, "Error serving content URI", e)
                    newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Internal Server Error").withCors(session)
                }
            }
            ARTWORK_PATH -> {
                val uri = synchronized(registryLock) { registeredArtwork[id] }
                    ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)
                try {
                    serveArtwork(uri, isHead = isHead).withCors(session)
                } catch (e: Exception) {
                    Log.e(TAG, "Error serving artwork", e)
                    newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)
                }
            }
            PROXY_PATH -> {
                val entry = synchronized(registryLock) { registeredProxies[id] }
                    ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)
                try {
                    serveRemoteProxy(session, entry, isHead = isHead).withCors(session)
                } catch (e: Exception) {
                    Log.e(TAG, "Error proxying remote stream", e)
                    newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Internal Server Error").withCors(session)
                }
            }
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found").withCors(session)
        }
    }

    private fun isAllowedRemoteClient(remoteIp: String?): Boolean {
        if (remoteIp.isNullOrBlank()) return false
        val addr = runCatching { InetAddress.getByName(remoteIp) }.getOrNull() ?: return false
        if (addr.isLoopbackAddress) return true
        return allowLanForCast && (addr.isSiteLocalAddress || addr.isLinkLocalAddress)
    }

    private fun Response.withCors(session: IHTTPSession): Response = apply {
        val origin = session.headers.entries
            .firstOrNull { it.key.equals("origin", ignoreCase = true) }
            ?.value
            ?.takeIf { it.startsWith("https://www.gstatic.com") || it.startsWith("https://cast.google.com") }
        if (origin != null) {
            addHeader("Access-Control-Allow-Origin", origin)
            addHeader("Vary", "Origin")
        }
        addHeader("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
        addHeader("Access-Control-Allow-Headers", "Range, Content-Type, Accept, Origin")
        addHeader("Access-Control-Expose-Headers", "Content-Length, Content-Range, Accept-Ranges, Content-Type")
    }

    private fun serveTrackFile(session: IHTTPSession, file: File, isHead: Boolean): Response {
        val fileLength = file.length()
        val mimeType = mediaMimeTypeFor(file)
        val rangeHeader = session.headers.entries
            .firstOrNull { it.key.equals("range", ignoreCase = true) }
            ?.value
            ?.trim()

        if (rangeHeader != null) {
            val parsedRange = parseHttpByteRange(rangeHeader, fileLength)
            if (parsedRange == null) {
                return newFixedLengthResponse(
                    Response.Status.RANGE_NOT_SATISFIABLE,
                    MIME_PLAINTEXT,
                    "Range Not Satisfiable",
                ).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Content-Range", "bytes */$fileLength")
                    setGzipEncoding(false)
                }
            }
            val (start, end) = parsedRange
            val contentLength = end - start + 1L
            val dataStream: InputStream = if (isHead) {
                ByteArrayInputStream(ByteArray(0))
            } else {
                BoundedFileInputStream(file, start, contentLength)
            }
            return newFixedLengthResponse(
                Response.Status.PARTIAL_CONTENT,
                mimeType,
                dataStream,
                contentLength,
            ).apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Content-Range", "bytes $start-$end/$fileLength")
                addHeader("Content-Length", contentLength.toString())
                setGzipEncoding(false)
            }
        }

        val dataStream: InputStream = if (isHead) {
            ByteArrayInputStream(ByteArray(0))
        } else {
            FileInputStream(file)
        }
        return newFixedLengthResponse(
            Response.Status.OK,
            mimeType,
            dataStream,
            fileLength,
        ).apply {
            addHeader("Accept-Ranges", "bytes")
            addHeader("Content-Length", fileLength.toString())
            setGzipEncoding(false)
        }
    }

    private fun serveContentUri(
        session: IHTTPSession,
        uri: Uri,
        explicitMimeType: String?,
        isHead: Boolean,
    ): Response {
        val resolver = context.applicationContext.contentResolver
        val mimeType = explicitMimeType
            ?: resolver.getType(uri)
            ?: "audio/mpeg"
        val afd = resolver.openAssetFileDescriptor(uri, "r")
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        val length = afd.length
        if (length <= 0L) {
            if (isHead) {
                runCatching { afd.close() }
                return newFixedLengthResponse(Response.Status.OK, mimeType, "").apply {
                    setGzipEncoding(false)
                }
            }
            val rawStream = try {
                afd.createInputStream()
            } catch (e: Exception) {
                runCatching { afd.close() }
                throw e
            }
            val stream = object : FilterInputStream(rawStream) {
                override fun close() {
                    try { super.close() } finally { runCatching { afd.close() } }
                }
            }
            return newChunkedResponse(Response.Status.OK, mimeType, stream).apply {
                setGzipEncoding(false)
            }
        }

        val rangeHeader = session.headers.entries
            .firstOrNull { it.key.equals("range", ignoreCase = true) }
            ?.value
            ?.trim()

        if (rangeHeader != null) {
            val parsedRange = parseHttpByteRange(rangeHeader, length)
            if (parsedRange == null) {
                runCatching { afd.close() }
                return newFixedLengthResponse(
                    Response.Status.RANGE_NOT_SATISFIABLE,
                    MIME_PLAINTEXT,
                    "Range Not Satisfiable",
                ).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Content-Range", "bytes */$length")
                    setGzipEncoding(false)
                }
            }
            val (start, end) = parsedRange
            val contentLength = end - start + 1L
            if (isHead) {
                runCatching { afd.close() }
                return newFixedLengthResponse(
                    Response.Status.PARTIAL_CONTENT,
                    mimeType,
                    ByteArrayInputStream(ByteArray(0)),
                    contentLength,
                ).apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Content-Range", "bytes $start-$end/$length")
                    addHeader("Content-Length", contentLength.toString())
                    setGzipEncoding(false)
                }
            }
            val baseStream = afd.createInputStream()
            val bounded = BoundedStream(baseStream, start, contentLength) { runCatching { afd.close() } }
            return newFixedLengthResponse(
                Response.Status.PARTIAL_CONTENT,
                mimeType,
                bounded,
                contentLength,
            ).apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Content-Range", "bytes $start-$end/$length")
                addHeader("Content-Length", contentLength.toString())
                setGzipEncoding(false)
            }
        }

        if (isHead) {
            runCatching { afd.close() }
            return newFixedLengthResponse(
                Response.Status.OK,
                mimeType,
                ByteArrayInputStream(ByteArray(0)),
                length,
            ).apply {
                addHeader("Accept-Ranges", "bytes")
                addHeader("Content-Length", length.toString())
                setGzipEncoding(false)
            }
        }
        val stream = object : FilterInputStream(afd.createInputStream()) {
            override fun close() {
                try { super.close() } finally { runCatching { afd.close() } }
            }
        }
        return newFixedLengthResponse(Response.Status.OK, mimeType, stream, length).apply {
            addHeader("Accept-Ranges", "bytes")
            addHeader("Content-Length", length.toString())
            setGzipEncoding(false)
        }
    }

    private fun serveArtwork(uri: Uri, isHead: Boolean): Response {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme == "file") {
            val path = uri.path ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
            val canonical = runCatching { File(path).canonicalFile }.getOrNull()
                ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
            if (!isAllowedMediaFile(canonical)) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")
            }
            val mime = imageMimeTypeFor(canonical.extension)
            val stream: InputStream = if (isHead) ByteArrayInputStream(ByteArray(0)) else FileInputStream(canonical)
            return newFixedLengthResponse(Response.Status.OK, mime, stream, canonical.length()).apply {
                addHeader("Cache-Control", "public, max-age=3600")
                setGzipEncoding(false)
            }
        }
        val resolver = context.applicationContext.contentResolver
        val mime = resolver.getType(uri)?.takeIf { it.startsWith("image/", ignoreCase = true) } ?: "image/jpeg"
        val afd = resolver.openAssetFileDescriptor(uri, "r")
        if (afd != null && afd.length > 0L) {
            val len = afd.length
            if (isHead) {
                runCatching { afd.close() }
                return newFixedLengthResponse(Response.Status.OK, mime, ByteArrayInputStream(ByteArray(0)), len).apply {
                    addHeader("Cache-Control", "public, max-age=3600")
                    setGzipEncoding(false)
                }
            }
            val rawStream = try {
                afd.createInputStream()
            } catch (e: Exception) {
                runCatching { afd.close() }
                throw e
            }
            val stream = object : FilterInputStream(rawStream) {
                override fun close() {
                    try { super.close() } finally { runCatching { afd.close() } }
                }
            }
            return newFixedLengthResponse(Response.Status.OK, mime, stream, len).apply {
                addHeader("Cache-Control", "public, max-age=3600")
                setGzipEncoding(false)
            }
        }
        afd?.let { runCatching { it.close() } }
        val input = resolver.openInputStream(uri)
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        if (isHead) {
            runCatching { input.close() }
            return newFixedLengthResponse(Response.Status.OK, mime, "").apply {
                addHeader("Cache-Control", "public, max-age=3600")
                setGzipEncoding(false)
            }
        }
        return newChunkedResponse(Response.Status.OK, mime, input).apply {
            addHeader("Cache-Control", "public, max-age=3600")
            setGzipEncoding(false)
        }
    }

    private fun serveRemoteProxy(session: IHTTPSession, entry: ProxyEntry, isHead: Boolean): Response {
        if (!isAllowedProxyUrl(entry.url)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Proxy target rejected")
        }
        val baseClient = httpClientProvider?.invoke()
            ?: return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Proxy unavailable")
        val client = baseClient.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        val reqBuilder = Request.Builder().url(entry.url)
        if (isHead) reqBuilder.head() else reqBuilder.get()

        userAgentProvider?.invoke(entry.url)?.takeIf { it.isNotBlank() }?.let { ua ->
            reqBuilder.header("User-Agent", ua)
        }
        extraHeadersProvider?.invoke(entry.url)?.forEach { (k, v) ->
            if (!k.equals("cookie", ignoreCase = true) && !k.equals("authorization", ignoreCase = true)) {
                reqBuilder.header(k, v)
            }
        }
        val rangeHeader = session.headers.entries
            .firstOrNull { it.key.equals("range", ignoreCase = true) }
            ?.value
            ?.trim()
        if (!rangeHeader.isNullOrBlank()) {
            reqBuilder.header("Range", rangeHeader)
        }

        val upstream = client.newCall(reqBuilder.build()).execute()
        val code = upstream.code
        if (code != 200 && code != 206) {
            val status = when (code) {
                404 -> Response.Status.NOT_FOUND
                401 -> Response.Status.UNAUTHORIZED
                403 -> Response.Status.FORBIDDEN
                416 -> Response.Status.RANGE_NOT_SATISFIABLE
                else -> Response.Status.INTERNAL_ERROR
            }
            upstream.close()
            return newFixedLengthResponse(status, MIME_PLAINTEXT, "Upstream HTTP $code")
        }

        val status = if (code == 206) Response.Status.PARTIAL_CONTENT else Response.Status.OK
        val mime = upstream.header("Content-Type")?.substringBefore(';')?.trim()?.ifBlank { null }
            ?: entry.mimeType
        val contentLength = upstream.header("Content-Length")?.toLongOrNull() ?: -1L
        val contentRange = upstream.header("Content-Range")
        val acceptRanges = upstream.header("Accept-Ranges")
            ?: if (code == 206) "bytes" else "none"

        if (isHead) {
            upstream.close()
            val resp = if (contentLength >= 0L) {
                newFixedLengthResponse(status, mime, ByteArrayInputStream(ByteArray(0)), contentLength)
            } else {
                newFixedLengthResponse(status, mime, "")
            }
            return resp.apply {
                addHeader("Accept-Ranges", acceptRanges)
                if (contentRange != null) addHeader("Content-Range", contentRange)
                if (contentLength >= 0L) addHeader("Content-Length", contentLength.toString())
                setGzipEncoding(false)
            }
        }

        val body = upstream.body
        if (body == null) {
            upstream.close()
            return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Empty upstream body")
        }
        val stream = object : FilterInputStream(body.byteStream()) {
            override fun close() {
                try { super.close() } finally { runCatching { upstream.close() } }
            }
        }
        val resp = if (contentLength >= 0L) {
            newFixedLengthResponse(status, mime, stream, contentLength)
        } else {
            newChunkedResponse(status, mime, stream)
        }
        return resp.apply {
            addHeader("Accept-Ranges", acceptRanges)
            if (contentRange != null) addHeader("Content-Range", contentRange)
            if (contentLength >= 0L) addHeader("Content-Length", contentLength.toString())
            setGzipEncoding(false)
        }
    }

    fun getLocalIpAddress(): String? {
        if (!allowLanForCast) return LOOPBACK_HOST
        return try {
            findConnectivityIpAddress() ?: findNetworkInterfaceIpAddress()
        } catch (e: Exception) {
            Log.e(TAG, "Error getting IP", e)
            null
        }
    }

    fun getStreamUrl(filePath: String): String? {
        val rawPath = if (filePath.startsWith("file://", ignoreCase = true)) {
            Uri.parse(filePath).path ?: return null
        } else {
            filePath
        }
        val canonical = runCatching { File(rawPath).canonicalFile }.getOrNull() ?: return null
        if (!isAllowedMediaFile(canonical)) return null

        val trackId = synchronized(registryLock) {
            val existingId = pathToId[canonical.path]
            if (existingId != null && registeredTracks.containsKey(existingId)) {
                existingId
            } else {
                val newId = UUID.randomUUID().toString()
                registeredTracks[newId] = canonical
                pathToId[canonical.path] = newId
                newId
            }
        }
        return getStreamUrlForTrack(trackId)
    }

    fun getStreamUrlForTrack(trackId: String): String? {
        val exists = synchronized(registryLock) { registeredTracks.containsKey(trackId) }
        if (!exists) return null
        return buildEndpointUrl(STREAM_PATH, trackId)
    }

    fun getContentUrl(uri: Uri, mimeType: String? = null): String? {
        val key = uri.toString()
        val id = synchronized(registryLock) {
            val existingId = contentUriToId[key]
            if (existingId != null && registeredContent.containsKey(existingId)) {
                existingId
            } else {
                val newId = UUID.randomUUID().toString()
                registeredContent[newId] = ContentEntry(uri, mimeType)
                contentUriToId[key] = newId
                newId
            }
        }
        return buildEndpointUrl(CONTENT_PATH, id)
    }

    fun getArtworkUrl(uri: Uri): String? {
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme == "http" || scheme == "https") return uri.toString()
        val key = uri.toString()
        val id = synchronized(registryLock) {
            val existingId = artworkUriToId[key]
            if (existingId != null && registeredArtwork.containsKey(existingId)) {
                existingId
            } else {
                val newId = UUID.randomUUID().toString()
                registeredArtwork[newId] = uri
                artworkUriToId[key] = newId
                newId
            }
        }
        return buildEndpointUrl(ARTWORK_PATH, id)
    }

    fun getProxyUrl(remoteUrl: String, mimeType: String): String? {
        if (httpClientProvider == null || !isAllowedProxyUrl(remoteUrl)) return null
        val id = synchronized(registryLock) {
            val existingId = proxyUrlToId[remoteUrl]
            if (existingId != null && registeredProxies.containsKey(existingId)) {
                existingId
            } else {
                val newId = UUID.randomUUID().toString()
                registeredProxies[newId] = ProxyEntry(remoteUrl, mimeType)
                proxyUrlToId[remoteUrl] = newId
                newId
            }
        }
        return buildEndpointUrl(PROXY_PATH, id)
    }

    private fun buildEndpointUrl(path: String, id: String): String? {
        val port = listeningPort
        if (port <= 0) return null
        val host = if (allowLanForCast) {
            getLocalIpAddress() ?: return null
        } else {
            LOOPBACK_HOST
        }
        val encodedId = URLEncoder.encode(id, StandardCharsets.UTF_8.name())
        val encodedToken = URLEncoder.encode(sessionToken, StandardCharsets.UTF_8.name())
        return "http://$host:$port$path?$PARAM_ID=$encodedId&$PARAM_TOKEN=$encodedToken"
    }

    private fun isValidSessionToken(provided: String): Boolean {
        if (provided.isEmpty()) return false
        val expected = sessionToken.toByteArray(StandardCharsets.UTF_8)
        val actual = provided.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun isAllowedMediaFile(canonical: File): Boolean {
        if (!canonical.exists() || !canonical.isFile || !canonical.canRead()) return false
        val appContext = context.applicationContext
        val dataDirPath = runCatching { appContext.dataDir.canonicalPath }.getOrNull()
        val filePath = canonical.path
        if (dataDirPath != null && (filePath == dataDirPath || filePath.startsWith("$dataDirPath${File.separator}"))) {
            val allowedCacheRoots = listOf(
                File(appContext.filesDir, "soundly_offline"),
                File(appContext.filesDir, "oren_offline"),
                File(appContext.cacheDir, "soundly_cache"),
                File(appContext.cacheDir, "soundly_media_cache"),
            ).mapNotNull { runCatching { it.canonicalPath }.getOrNull() }
            if (allowedCacheRoots.none { root -> filePath == root || filePath.startsWith("$root${File.separator}") }) {
                return false
            }
        }
        return true
    }

    private fun findConnectivityIpAddress(): String? {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val activeNetwork = cm.activeNetwork ?: return null
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return null
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        ) {
            return null
        }
        val linkProperties = cm.getLinkProperties(activeNetwork) ?: return null
        val addresses = linkProperties.linkAddresses.mapNotNull { it.address }
        return pickBestIpv4Address(addresses)
    }

    private fun findNetworkInterfaceIpAddress(): String? {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { iface ->
                runCatching { iface.isUp && !iface.isLoopback && !iface.isVirtual }.getOrDefault(false)
            }
            .sortedBy { iface ->
                val name = iface.name.lowercase(Locale.ROOT)
                when {
                    name.startsWith("wlan") -> 0
                    name.startsWith("eth") || name.startsWith("en") -> 1
                    name.startsWith("ap") -> 2
                    else -> 3
                }
            }

        for (iface in interfaces) {
            val ipv4 = pickBestIpv4Address(iface.inetAddresses.toList())
            if (ipv4 != null) return ipv4
        }
        return null
    }

    private fun pickBestIpv4Address(addresses: List<InetAddress>): String? {
        val candidates = addresses.filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress && !it.isMulticastAddress }
        val preferred = candidates.firstOrNull { it.isSiteLocalAddress } ?: candidates.firstOrNull()
        return preferred?.hostAddress
    }

    private fun mediaMimeTypeFor(file: File): String = mimeTypeForPath(file.name)

    private fun imageMimeTypeFor(ext: String): String = when (ext.lowercase(Locale.ROOT)) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }

    private class BoundedFileInputStream(
        file: File,
        offset: Long,
        length: Long,
    ) : InputStream() {
        private val stream = FileInputStream(file)
        private var remaining = length

        init {
            try {
                stream.channel.position(offset)
            } catch (e: IOException) {
                runCatching { stream.close() }
                throw e
            }
        }

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val byteRead = stream.read()
            if (byteRead >= 0) remaining--
            return byteRead
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val count = stream.read(b, off, toRead)
            if (count > 0) remaining -= count
            return count
        }

        override fun close() {
            stream.close()
        }
    }

    private class BoundedStream(
        private val stream: InputStream,
        offset: Long,
        length: Long,
        private val onClose: () -> Unit,
    ) : InputStream() {
        private var remaining = length

        init {
            try {
                var toSkip = offset
                while (toSkip > 0L) {
                    val skipped = stream.skip(toSkip)
                    if (skipped <= 0L) {
                        if (stream.read() < 0) break
                        toSkip--
                    } else {
                        toSkip -= skipped
                    }
                }
            } catch (e: IOException) {
                runCatching { stream.close() }
                runCatching { onClose() }
                throw e
            }
        }

        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = stream.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val count = stream.read(b, off, toRead)
            if (count > 0) remaining -= count
            return count
        }

        override fun close() {
            try { stream.close() } finally { onClose() }
        }
    }

    internal companion object {
        const val TAG = "LocalAudioServer"
        const val LOOPBACK_HOST = "127.0.0.1"
        const val STREAM_PATH = "/stream"
        const val CONTENT_PATH = "/content"
        const val ARTWORK_PATH = "/art"
        const val PROXY_PATH = "/proxy"
        const val PARAM_ID = "id"
        const val PARAM_TOKEN = "token"
        const val MAX_REGISTERED_TRACKS = 512
        const val MAX_REGISTERED_ARTWORK = 256
        const val MAX_REGISTERED_PROXIES = 128
        const val MAX_CONCURRENT_REQUESTS = 16

        private val secureRandom = SecureRandom()

        private fun findInitialLanBindHost(context: Context): String? = runCatching {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return@runCatching null
            val activeNetwork = cm.activeNetwork ?: return@runCatching null
            val caps = cm.getNetworkCapabilities(activeNetwork) ?: return@runCatching null
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                return@runCatching null
            }
            val addresses = cm.getLinkProperties(activeNetwork)?.linkAddresses?.mapNotNull { it.address }.orEmpty()
            addresses.filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress && it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull()

        internal fun isAllowedProxyUrl(rawUrl: String): Boolean {
            val parsed = rawUrl.toHttpUrlOrNull() ?: return false
            if (parsed.scheme != "https") return false
            val host = parsed.host.lowercase(Locale.ROOT)
            if (host == "localhost" || host.endsWith(".local")) return false
            val numericIp = runCatching {
                if (host.matches(Regex("""[0-9.]+""")) || host.contains(':')) InetAddress.getByName(host) else null
            }.getOrNull()
            if (numericIp != null && (
                    numericIp.isLoopbackAddress ||
                        numericIp.isSiteLocalAddress ||
                        numericIp.isLinkLocalAddress ||
                        numericIp.isAnyLocalAddress ||
                        numericIp.isMulticastAddress
                    )
            ) {
                return false
            }
            return host == "googlevideo.com" || host.endsWith(".googlevideo.com") ||
                host == "youtube.com" || host.endsWith(".youtube.com") ||
                host == "ytimg.com" || host.endsWith(".ytimg.com") ||
                host == "googleusercontent.com" || host.endsWith(".googleusercontent.com")
        }

        fun isVideoPath(path: String): Boolean {
            val ext = path.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)
            return ext in setOf("mp4", "m4v", "mkv", "mov", "webm", "ts", "3gp")
        }

        fun mimeTypeForPath(path: String): String {
            val ext = path.substringBefore('?').substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when (ext) {
                "mp3" -> "audio/mpeg"
                "flac" -> "audio/flac"
                "m4a", "aac" -> "audio/mp4"
                "ogg", "opus" -> "audio/ogg"
                "wav" -> "audio/wav"
                "mp4", "m4v" -> "video/mp4"
                "mkv" -> "video/x-matroska"
                "mov" -> "video/quicktime"
                "webm" -> "video/webm"
                "ts" -> "video/mp2t"
                "3gp" -> "video/3gpp"
                else -> "audio/mpeg"
            }
        }

        internal fun parseHttpByteRange(rangeHeader: String, fileLength: Long): Pair<Long, Long>? {
            if (fileLength <= 0L) return null
            if (!rangeHeader.startsWith("bytes=", ignoreCase = true)) return null
            val spec = rangeHeader.substring(6).substringBefore(',').trim()
            val dashIndex = spec.indexOf('-')
            if (dashIndex < 0) return null

            val startPart = spec.substring(0, dashIndex).trim()
            val endPart = spec.substring(dashIndex + 1).trim()

            return if (startPart.isEmpty()) {
                val suffixLength = endPart.toLongOrNull() ?: return null
                if (suffixLength <= 0L) return null
                val start = (fileLength - suffixLength).coerceAtLeast(0L)
                start to (fileLength - 1L)
            } else {
                val start = startPart.toLongOrNull() ?: return null
                if (start < 0L || start >= fileLength) return null
                val end = if (endPart.isEmpty()) {
                    fileLength - 1L
                } else {
                    val parsedEnd = endPart.toLongOrNull() ?: return null
                    if (parsedEnd < start) return null
                    parsedEnd.coerceAtMost(fileLength - 1L)
                }
                start to end
            }
        }

        fun generateSessionToken(): String {
            val bytes = ByteArray(24)
            secureRandom.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(Locale.ROOT, it) }
        }
    }
}
