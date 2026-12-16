package com.soundly.player.vocal

import android.content.Context
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.soundly.cloud.deriveSharedHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Available downloadable FP16 MNN vocal separation models (never bundled in the APK).
 *
 * Accelerated with Alibaba MNN 3.6.2 ARMv8.2 native FP16 kernels:
 * - [BALANCED]: ~0.75 s per 5.92 s chunk (~8x faster than real-time, 2 threads, very cool)
 * - [STUDIO_HQ]: ~2.1 s per 5.92 s chunk (~3x faster than real-time, 15.91 dB Instrumental SDR)
 */
enum class VocalModelId(
    val fileName: String,
    val bytes: Long,
    val sha256: String,
    val nFft: Int,
    val hop: Int,
    val dimF: Int,
    val dimT: Int,
    val fastDimT: Int,
    val midDimT: Int,
    val compensate: Float,
    val outputsVocals: Boolean,
    val urls: List<String>,
) {
    /**
     * UVR MDX-NET 1 (9703) FP16 — ~14 MB, ~9.4x faster than real-time on pinned Big/Prime cores.
     * Predicts vocals and subtracts them from the mix, preserving >13.5 kHz cymbals/air
     * and <70 Hz sub-bass 100% untouched.
     */
    BALANCED(
        fileName = "UVR_MDXNET_1_9703_fp16.mnn",
        bytes = 14_927_872L,
        sha256 = "a044b896bf031d19bed7ea93ac0899c29a2e86c35be2410a33608b991d677084",
        nFft = 6144,
        hop = 1024,
        dimF = 2048,
        dimT = 256,
        fastDimT = 64,
        midDimT = 128,
        compensate = 1.035f,
        outputsVocals = true,
        urls = listOf(
            "https://huggingface.co/Francasio/sing-android-weights-db/resolve/main/UVR_MDXNET_1_9703_fp16.mnn",
        ),
    ),

    /**
     * Kim Inst (MDX-Net) FP16 — ~32 MB, 15.91 dB Instrumental SDR (3072-bin, 7680-FFT).
     * Dedicated studio instrumental extraction removing lead vocals, backing harmonies,
     * and vocal reverb cleanly across pop, rock, metal, reggaeton, rap, EDM, and acoustic tracks.
     */
    STUDIO_HQ(
        fileName = "Kim_Inst_fp16.mnn",
        bytes = 33_475_920L,
        sha256 = "85bc4f6930745eef6241849f1e1dfb514e5b2d969fb80e4f796fa5ed1b8ece76",
        nFft = 7680,
        hop = 1024,
        dimF = 3072,
        dimT = 256,
        fastDimT = 96,
        midDimT = 256,
        compensate = 1.020f,
        outputsVocals = false,
        urls = listOf(
            "https://huggingface.co/Francasio/sing-android-weights-db/resolve/main/Kim_Inst_fp16.mnn",
        ),
    );

    val sizeMb: Int get() = ((bytes + 500_000L) / 1_000_000L).toInt()
    val chunkSize: Int get() = hop * (dimT - 1)
    val trim: Int get() = nFft / 2

    companion object {
        fun fromStored(name: String?): VocalModelId =
            entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

/**
 * Thermal/precision pacing profile for the lookahead MDX-Net engine.
 */
enum class VocalQualityMode(val overlapRatio: Float, val cooldownMs: Long) {
    /** 10% Hann overlap (~0.59 s smooth crossfade) with race-to-idle cooling pauses. */
    BALANCED(overlapRatio = 0.10f, cooldownMs = 60L),
    /** 16% Hann overlap (~0.95 s crossfade) for studio-grade seams; auto-scales down under thermal pressure. */
    STUDIO(overlapRatio = 0.16f, cooldownMs = 20L);

    companion object {
        fun fromStored(name: String?): VocalQualityMode =
            entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

/**
 * On-demand downloader, verifier (exact size + SHA-256), and storage manager for vocal AI models.
 * Zero heavy weights ship inside the APK.
 */
object VocalModels {

    sealed interface State {
        data object Missing : State
        data class Downloading(val fraction: Float, val downloadedBytes: Long) : State
        data object Ready : State
        data class Failed(val reason: String? = null) : State
    }

    private const val TAG = "VocalModels"
    private const val MODELS_SUBDIR = "vocal_models"
    private const val STAMP_VERSION = 1

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val verifyLock = Any()
    private val jobs = ConcurrentHashMap<VocalModelId, Job>()
    private val listeners = ConcurrentHashMap.newKeySet<() -> Unit>()
    private val verifiedStamps = ConcurrentHashMap<VocalModelId, String>()

    @Volatile
    private var rootDir: File? = null

    private val _states = MutableStateFlow<Map<VocalModelId, State>>(
        VocalModelId.entries.associateWith { State.Missing },
    )
    val states: StateFlow<Map<VocalModelId, State>> = _states.asStateFlow()

    private val downloadClient: OkHttpClient by lazy {
        deriveSharedHttpClient {
            connectTimeout(20, TimeUnit.SECONDS)
            readTimeout(60, TimeUnit.SECONDS)
            writeTimeout(30, TimeUnit.SECONDS)
            callTimeout(0, TimeUnit.MILLISECONDS)
            followRedirects(true)
            followSslRedirects(true)
        }
    }

    fun install(context: Context) {
        val appFiles = context.applicationContext.filesDir
        val dir = File(appFiles, MODELS_SUBDIR).apply { mkdirs() }
        VocalStemDiskCache.install(context)
        synchronized(lock) {
            if (rootDir != null) return
            rootDir = dir
        }
        // Clean up legacy bundled vi-nnet extraction and older slow FP32 ONNX vocal weights.
        scope.launch {
            runCatching {
                File(appFiles, "vi-nnet.onnx").delete()
                File(appFiles, "vi-nnet.version").delete()
                val validNames = buildSet {
                    VocalModelId.entries.forEach { id ->
                        add(id.fileName)
                        add(stampFileName(id))
                        add(biasFileName(id, id.dimT))
                    }
                }
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && file.name !in validNames && !file.name.endsWith(".part")) {
                        file.delete()
                    }
                }
                val needsVerification = VocalModelId.entries.any { id ->
                    fileFor(id)?.let { it.isFile && it.length() == id.bytes } == true && !hasValidStamp(id)
                }
                if (needsVerification) {
                    var changed = false
                    VocalModelId.entries.forEach { id ->
                        val wasStamped = hasValidStamp(id)
                        if (verifyOnDisk(id) != wasStamped) changed = true
                    }
                    refreshStates()
                    if (changed) notifyListeners()
                }
            }
        }
        refreshStates()
    }

    fun biasFile(context: Context, id: VocalModelId, dimT: Int = id.dimT): File? {
        ensureRoot(context)
        return rootDir?.let { File(it, biasFileName(id, dimT)) }
    }

    private fun biasFileName(id: VocalModelId, dimT: Int): String = "${id.fileName}.bias$dimT"

    private fun stampFileName(id: VocalModelId): String = "${id.fileName}.verified"

    fun addOnChangedListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeOnChangedListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun isInstalled(context: Context, id: VocalModelId): Boolean {
        ensureRoot(context)
        return isPresent(id)
    }

    fun isAnyInstalled(context: Context): Boolean {
        ensureRoot(context)
        return VocalModelId.entries.any(::isPresent)
    }

    fun installedTotalBytes(statesMap: Map<VocalModelId, State> = _states.value): Long =
        VocalModelId.entries.sumOf { id ->
            if (statesMap[id] is State.Ready) id.bytes else 0L
        }

    fun resolveInstalled(context: Context, preferred: VocalModelId): Pair<VocalModelId, File>? {
        ensureRoot(context)
        if (isPresent(preferred)) {
            fileFor(preferred)?.let { return preferred to it }
        }
        for (candidate in VocalModelId.entries) {
            if (isPresent(candidate)) {
                fileFor(candidate)?.let { return candidate to it }
            }
        }
        return null
    }

    fun download(context: Context, id: VocalModelId) {
        ensureRoot(context)
        synchronized(lock) {
            if (isPresent(id)) {
                updateState(id, State.Ready)
                return
            }
            if (jobs[id]?.isActive == true) return
            updateState(id, State.Downloading(0f, 0L))
            val job = scope.launch {
                try {
                    fetchModel(id)
                    updateState(id, State.Ready)
                    notifyListeners()
                    Log.i(TAG, "Modelo vocal FP16 listo en disco: ${id.fileName}")
                } catch (c: CancellationException) {
                    cleanupPart(id)
                    updateState(id, if (isPresent(id)) State.Ready else State.Missing)
                    throw c
                } catch (e: Exception) {
                    cleanupPart(id)
                    Log.w(TAG, "Error descargando modelo vocal ${id.fileName}", e)
                    updateState(id, State.Failed(e.message))
                } finally {
                    jobs.remove(id)
                }
            }
            jobs[id] = job
        }
    }

    fun cancelDownload(id: VocalModelId) {
        jobs.remove(id)?.cancel()
        cleanupPart(id)
        updateState(id, if (isPresent(id)) State.Ready else State.Missing)
    }

    fun delete(context: Context, id: VocalModelId): Boolean {
        ensureRoot(context)
        synchronized(lock) {
            jobs.remove(id)?.cancel()
            val target = fileFor(id)
            target?.delete()
            rootDir?.let { dir ->
                File(dir, stampFileName(id)).delete()
                File(dir, biasFileName(id, id.dimT)).delete()
                File(dir, "${biasFileName(id, id.dimT)}.tmp").delete()
            }
            verifiedStamps.remove(id)
            cleanupPart(id)
            updateState(id, State.Missing)
        }
        notifyListeners()
        Log.i(TAG, "Modelo vocal eliminado: ${id.fileName}")
        return true
    }

    fun refreshStates() {
        val next = VocalModelId.entries.associateWith { id ->
            val current = _states.value[id]
            when {
                jobs[id]?.isActive == true && current is State.Downloading -> current
                isPresent(id) -> State.Ready
                else -> State.Missing
            }
        }
        _states.value = next
    }

    private fun ensureRoot(context: Context) {
        if (rootDir == null) install(context)
    }

    private fun fileFor(id: VocalModelId): File? = rootDir?.let { File(it, id.fileName) }

    private fun stampFor(id: VocalModelId): File? = rootDir?.let { File(it, stampFileName(id)) }

    private fun partFor(id: VocalModelId): File? = rootDir?.let { File(it, "${id.fileName}.part") }

    private fun cleanupPart(id: VocalModelId) {
        runCatching { partFor(id)?.delete() }
    }

    private fun expectedStamp(id: VocalModelId, file: File): String =
        "$STAMP_VERSION|${id.sha256}|${id.bytes}|${file.lastModified()}"

    private fun hasValidStamp(id: VocalModelId): Boolean {
        val file = fileFor(id) ?: return false
        if (!file.isFile || file.length() != id.bytes) {
            verifiedStamps.remove(id)
            return false
        }
        val expected = expectedStamp(id, file)
        if (verifiedStamps[id] == expected) return true
        val stored = runCatching { stampFor(id)?.takeIf { it.isFile }?.readText()?.trim() }.getOrNull()
        if (stored == expected) {
            verifiedStamps[id] = expected
            return true
        }
        return false
    }

    private fun writeStamp(id: VocalModelId, file: File) {
        val expected = expectedStamp(id, file)
        verifiedStamps[id] = expected
        runCatching { stampFor(id)?.writeText(expected) }
    }

    private fun deleteCorrupted(id: VocalModelId, file: File) {
        verifiedStamps.remove(id)
        runCatching {
            file.delete()
            stampFor(id)?.delete()
        }
    }

    private fun isMainThread(): Boolean =
        runCatching { Looper.getMainLooper() == Looper.myLooper() }.getOrDefault(false)

    private fun verifyOnDisk(id: VocalModelId): Boolean = synchronized(verifyLock) {
        val file = fileFor(id) ?: return false
        if (hasValidStamp(id)) return true
        if (!file.isFile || file.length() != id.bytes) {
            if (file.exists()) deleteCorrupted(id, file)
            return false
        }
        val hash = sha256Of(file)
        if (hash == id.sha256) {
            writeStamp(id, file)
            return true
        }
        Log.w(TAG, "${id.fileName} falló re-validación SHA-256; eliminando archivo corrupto")
        deleteCorrupted(id, file)
        return false
    }

    private fun sha256Of(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
    }.getOrNull()

    private fun isPresent(id: VocalModelId): Boolean {
        if (hasValidStamp(id)) return true
        val file = fileFor(id) ?: return false
        if (!file.isFile || file.length() != id.bytes) return false
        return if (isMainThread()) false else verifyOnDisk(id)
    }

    private fun updateState(id: VocalModelId, state: State) {
        _states.update { current -> current + (id to state) }
    }

    private fun notifyListeners() {
        listeners.forEach { runCatching(it) }
    }

    private suspend fun fetchModel(id: VocalModelId) {
        if (verifyOnDisk(id)) return
        var lastError: Exception? = null
        for (url in id.urls) {
            coroutineContext.ensureActive()
            try {
                downloadAndVerify(id, url)
                return
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "Descarga fallida de ${id.fileName} desde $url: ${e.message}")
                lastError = e
            }
        }
        throw lastError ?: IOException("No se pudo descargar ${id.fileName}")
    }

    private suspend fun downloadAndVerify(id: VocalModelId, url: String) {
        val target = fileFor(id) ?: throw IOException("Directorio de modelos no disponible")
        val part = partFor(id) ?: throw IOException("Directorio de modelos no disponible")
        part.parentFile?.mkdirs()
        part.delete()

        val request = Request.Builder().url(url).build()
        Log.i(TAG, "Descargando ${id.fileName} desde $url")
        val call = downloadClient.newCall(request)
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code} para ${id.fileName}")
                }
                val body = response.body ?: throw IOException("Respuesta vacía para ${id.fileName}")
                val digest = MessageDigest.getInstance("SHA-256")
                var read = 0L
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastReport = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            read += n
                            if (read > id.bytes) {
                                throw IOException("${id.fileName} excede tamaño esperado ($read > ${id.bytes})")
                            }
                            if (read - lastReport >= 256 * 1024 || read == id.bytes) {
                                lastReport = read
                                val frac = (read.toDouble() / id.bytes.toDouble()).toFloat().coerceIn(0f, 1f)
                                updateState(id, State.Downloading(frac, read))
                            }
                        }
                    }
                }
                val hash = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
                if (read != id.bytes || hash != id.sha256) {
                    part.delete()
                    throw IOException("Verificación fallida para ${id.fileName} ($read B, sha256=$hash)")
                }
            }
        } catch (c: CancellationException) {
            call.cancel()
            throw c
        }

        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.delete()
            throw IOException("No se pudo guardar ${id.fileName}")
        }
        writeStamp(id, target)
    }
}
