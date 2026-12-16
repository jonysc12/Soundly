package com.soundly.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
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

class LocalAudioServer(
    private val context: Context,
    port: Int = 8080,
    private val allowLanForCast: Boolean = false,
) : NanoHTTPD(if (allowLanForCast) null else LOOPBACK_HOST, port) {

    private val registryLock = Any()
    private val registeredTracks = object : LinkedHashMap<String, File>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, File>?): Boolean {
            val shouldRemove = size > MAX_REGISTERED_TRACKS
            if (shouldRemove && eldest != null) {
                pathToId.remove(eldest.value.path)
            }
            return shouldRemove
        }
    }
    private val pathToId = HashMap<String, String>()

    @Volatile
    private var sessionToken: String = generateSessionToken()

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
        if (!isAllowedAudioFile(canonical)) return false
        synchronized(registryLock) {
            registeredTracks[id] = canonical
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
        }
    }

    override fun serve(session: IHTTPSession): Response {
        if (session.uri != STREAM_PATH) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        }

        val method = session.method
        if (method != Method.GET && method != Method.HEAD) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "Method Not Allowed")
        }

        val params = session.parameters
        val providedToken = params[PARAM_TOKEN]?.firstOrNull().orEmpty()
        if (!isValidSessionToken(providedToken)) {
            return newFixedLengthResponse(Response.Status.UNAUTHORIZED, MIME_PLAINTEXT, "Unauthorized")
        }

        val trackId = params[PARAM_ID]?.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")

        val file = synchronized(registryLock) { registeredTracks[trackId] }
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")

        if (!file.exists() || !file.isFile || !file.canRead()) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
        }

        return try {
            serveTrackFile(session, file, isHead = method == Method.HEAD)
        } catch (e: Exception) {
            Log.e(TAG, "Error serving file", e)
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Internal Server Error")
        }
    }

    private fun serveTrackFile(session: IHTTPSession, file: File, isHead: Boolean): Response {
        val fileLength = file.length()
        val mimeType = audioMimeTypeFor(file)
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
        if (!isAllowedAudioFile(canonical)) return null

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
        val port = listeningPort
        if (port <= 0) return null
        val host = if (allowLanForCast) {
            getLocalIpAddress() ?: return null
        } else {
            LOOPBACK_HOST
        }
        val encodedId = URLEncoder.encode(trackId, StandardCharsets.UTF_8.name())
        val encodedToken = URLEncoder.encode(sessionToken, StandardCharsets.UTF_8.name())
        return "http://$host:$port$STREAM_PATH?$PARAM_ID=$encodedId&$PARAM_TOKEN=$encodedToken"
    }

    private fun isValidSessionToken(provided: String): Boolean {
        if (provided.isEmpty()) return false
        val expected = sessionToken.toByteArray(StandardCharsets.UTF_8)
        val actual = provided.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun isAllowedAudioFile(canonical: File): Boolean {
        if (!canonical.exists() || !canonical.isFile || !canonical.canRead()) return false
        val appContext = context.applicationContext
        val dataDirPath = runCatching { appContext.dataDir.canonicalPath }.getOrNull()
        val filePath = canonical.path
        if (dataDirPath != null && (filePath == dataDirPath || filePath.startsWith("$dataDirPath${File.separator}"))) {
            val allowedCacheRoots = listOf(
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

    private fun audioMimeTypeFor(file: File): String = when (file.extension.lowercase(Locale.ROOT)) {
        "mp3" -> "audio/mpeg"
        "flac" -> "audio/flac"
        "m4a", "mp4", "aac" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "wav" -> "audio/wav"
        "webm" -> "audio/webm"
        else -> "audio/*"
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

    internal companion object {
        const val TAG = "LocalAudioServer"
        const val LOOPBACK_HOST = "127.0.0.1"
        const val STREAM_PATH = "/stream"
        const val PARAM_ID = "id"
        const val PARAM_TOKEN = "token"
        const val MAX_REGISTERED_TRACKS = 512

        private val secureRandom = SecureRandom()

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
