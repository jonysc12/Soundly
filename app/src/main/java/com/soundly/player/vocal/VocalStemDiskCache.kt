package com.soundly.player.vocal

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale

/**
 * Persistent LRU disk cache for separated 44.1 kHz stereo instrumental stems (`cacheDir/vocal_stems/`).
 *
 * - Strictly capped at [MAX_CACHE_BYTES] (120 MB), automatically evicting least-recently-used tracks.
 * - Atomic write via `.tmp` + rename so interrupted writes never corrupt stored audio.
 * - Enables 0 ms startup and 0% CPU / 0 heat when replaying previously separated songs.
 */
object VocalStemDiskCache {

    data class Stats(
        val bytes: Long = 0L,
        val trackCount: Int = 0,
    )

    private const val TAG = "VocalStemDiskCache"
    private const val SUBDIR = "vocal_stems"
    private const val MAGIC = 0x53565332 // "SVS2"
    private const val VERSION = 2
    private const val MAX_CACHE_BYTES = 120L * 1024L * 1024L
    private const val FILE_EXT = ".vstem"

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileLock = Any()

    private val _stats = MutableStateFlow(Stats())
    val stats: StateFlow<Stats> = _stats.asStateFlow()

    @Volatile
    private var rootDir: File? = null

    fun install(context: Context) {
        val dir = File(context.applicationContext.cacheDir, SUBDIR).apply { mkdirs() }
        synchronized(fileLock) {
            rootDir = dir
        }
        ioScope.launch { refreshStatsInternal(dir) }
    }

    internal fun loadInto(context: Context, trackKey: String, cache: InstrumentalTrackCache): Int {
        val dir = ensureDir(context)
        val file = fileFor(dir, trackKey)
        if (!file.isFile || file.length() < 24L) return 0
        val snapshot = synchronized(fileLock) {
            readSnapshotFile(file)
        } ?: run {
            runCatching { file.delete() }
            return 0
        }
        runCatching { file.setLastModified(System.currentTimeMillis()) }
        val loaded = cache.importSnapshot(trackKey, snapshot)
        if (loaded > 0) {
            Log.i(TAG, "Cargadas $loaded páginas desde caché en disco (${file.length() / 1024} KB)")
        }
        return loaded
    }

    internal fun saveAsync(context: Context, trackKey: String, cache: InstrumentalTrackCache) {
        val dir = ensureDir(context)
        ioScope.launch {
            // Perform lock-friendly page-by-page export on the IO thread so SoundlyVocalAI never stalls.
            val snapshot = cache.exportSnapshot(trackKey) ?: return@launch
            if (snapshot.pages.size < 3) return@launch
            synchronized(fileLock) {
                writeSnapshotFile(dir, trackKey, snapshot)
                evictIfNeededLocked(dir)
                refreshStatsInternal(dir)
            }
        }
    }

    fun refreshStats(context: Context) {
        val dir = ensureDir(context)
        ioScope.launch {
            synchronized(fileLock) {
                refreshStatsInternal(dir)
            }
        }
    }

    fun clear(context: Context) {
        val dir = ensureDir(context)
        ioScope.launch {
            clearBlocking(context)
        }
    }

    /** Limpia síncronamente la caché de pistas instrumentales (llamar en Dispatchers.IO). */
    fun clearBlocking(context: Context) {
        val dir = ensureDir(context)
        synchronized(fileLock) {
            dir.listFiles()?.forEach { runCatching { it.delete() } }
            _stats.value = Stats(0L, 0)
        }
        Log.i(TAG, "Caché de pistas instrumentales limpiada")
    }

    private fun ensureDir(context: Context): File {
        rootDir?.let { return it }
        val dir = File(context.applicationContext.cacheDir, SUBDIR).apply { mkdirs() }
        synchronized(fileLock) {
            rootDir = dir
        }
        return dir
    }

    private fun fileFor(dir: File, trackKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(trackKey.toByteArray(Charsets.UTF_8))
        val name = digest.take(16).joinToString("") { "%02x".format(Locale.ROOT, it) }
        return File(dir, "$name$FILE_EXT")
    }

    internal fun writeSnapshotFile(
        dir: File,
        trackKey: String,
        snapshot: InstrumentalTrackCache.Snapshot,
    ): Boolean {
        val target = fileFor(dir, trackKey)
        val tmp = File(dir, "${target.name}.tmp")
        val pageBytes = InstrumentalTrackCache.PAGE_FRAMES * 4
        val byteBuf = ByteArray(pageBytes)
        return try {
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), 64 * 1024)).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)
                out.writeLong(snapshot.eofFrame)
                out.writeInt(snapshot.pages.size)
                out.writeInt(InstrumentalTrackCache.PAGE_FRAMES)
                val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                for (page in snapshot.pages) {
                    out.writeLong(page.index)
                    out.writeLong(page.validMask)
                    bb.clear()
                    bb.asShortBuffer().put(page.pcm)
                    out.write(byteBuf)
                }
            }
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.delete()
                false
            } else {
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo guardar caché vocal: ${e.message}")
            runCatching { tmp.delete() }
            false
        }
    }

    internal fun readSnapshotFile(file: File): InstrumentalTrackCache.Snapshot? {
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)).use { inp ->
                val magic = inp.readInt()
                val version = inp.readInt()
                if (magic != MAGIC || version != VERSION) return null
                val eofFrame = inp.readLong()
                val pageCount = inp.readInt()
                val pageFrames = inp.readInt()
                if (pageFrames != InstrumentalTrackCache.PAGE_FRAMES || pageCount !in 1..512) {
                    return null
                }
                val pageBytes = pageFrames * 4
                val byteBuf = ByteArray(pageBytes)
                val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                val pages = ArrayList<InstrumentalTrackCache.PageSnapshot>(pageCount)
                repeat(pageCount) {
                    val idx = inp.readLong()
                    val mask = inp.readLong()
                    inp.readFully(byteBuf)
                    val pcm = ShortArray(pageFrames * 2)
                    bb.clear()
                    bb.asShortBuffer().get(pcm)
                    pages.add(InstrumentalTrackCache.PageSnapshot(idx, mask, pcm))
                }
                InstrumentalTrackCache.Snapshot(eofFrame = eofFrame, pages = pages)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun evictIfNeededLocked(dir: File, maxBytes: Long = MAX_CACHE_BYTES) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(FILE_EXT) }
            ?.sortedBy { it.lastModified() }
            ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) {
                total -= len
            }
        }
    }

    private fun refreshStatsInternal(dir: File) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(FILE_EXT) } ?: emptyArray()
        val total = files.sumOf { it.length() }
        _stats.value = Stats(bytes = total, trackCount = files.size)
    }
}
