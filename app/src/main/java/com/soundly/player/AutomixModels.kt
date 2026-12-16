package com.soundly.player

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.soundly.cloud.deriveSharedHttpClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Modelo ONNX de AutoMix (Beat This! ISMIR 2024, licencia MIT), descargado bajo
 * demanda en `filesDir` en lugar de empaquetarse dentro del APK (patrón BitChord).
 *
 * Mientras el modelo no está en disco, [OnnxAnalyzer] degrada de forma segura al
 * análisis heurístico sin afectar la reproducción ni la mezcla; en cuanto termina
 * la descarga (verificada por tamaño exacto y SHA-256) las siguientes pistas ya
 * usan la red neuronal.
 */
object AutomixModels {

    data class Model(
        val fileName: String,
        val bytes: Long,
        val sha256: String,
        val urls: List<String>,
    )

    /**
     * Modelo Beat This! final0 (MatMuls cuantizados a int8, convoluciones en float),
     * hospedado en el release oficial de BitChord con respaldo en el repositorio.
     * Sustituye al antiguo `beat_this_int8.onnx` que se incluía en los assets del APK.
     */
    val BEAT = Model(
        fileName = "beat_this_final0_q8.onnx",
        bytes = 23_138_816L,
        sha256 = "7801f9c1adfd5ff193f37ececa3320bf1fda1ddee2bf7de341cea4c25ffd0acd",
        urls = listOf(
            "https://github.com/kushagrasinghx/BitChord/releases/latest/download/model_beat_this_final0_q8.onnx",
            "https://raw.githubusercontent.com/kushagrasinghx/BitChord/main/app/src/main/assets/beat_this_final0_q8.onnx",
        ),
    )

    /** Modelo anterior retirado; si quedó extraído en `filesDir`, se elimina al arrancar. */
    private const val RETIRED_BEAT_MODEL = "beat_this_int8.onnx"

    private val ALL = listOf(BEAT)

    /** Tamaño total a descargar (bytes), mostrado en la pantalla de ajustes de AutoMix. */
    val totalBytes: Long = ALL.sumOf { it.bytes }

    sealed interface State {
        data object Ready : State
        /** No está en disco y no hay descarga activa. */
        data object Missing : State
        data class Downloading(val fraction: Float) : State
        data object Failed : State
    }

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state.asStateFlow()

    private const val TAG = "AutomixModels"
    private const val STAMP_VERSION = 1

    /** Tiempo de espera antes de reintentar automáticamente tras un fallo de red. */
    private const val RETRY_AFTER_MS = 2 * 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val verifyLock = Any()
    private val verifiedStamps = ConcurrentHashMap<String, String>()
    @Volatile private var filesDir: File? = null
    @Volatile private var onReadyCallback: (() -> Unit)? = null
    private var job: Job? = null
    private var failedAt = 0L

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

    /**
     * Inicializar una vez en `Application.onCreate()`.
     * Comprueba si el modelo ya existe en disco, limpia la copia antigua si quedó de
     * versiones anteriores, y descarga automáticamente cuando [autoDownloadEnabled] pasa a true.
     */
    fun install(
        context: Context,
        autoDownloadEnabled: Flow<Boolean>,
        onReady: (() -> Unit)? = null,
    ) {
        val dir = context.applicationContext.filesDir
        synchronized(lock) {
            if (filesDir != null) return
            filesDir = dir
            onReadyCallback = onReady
        }
        // Limpiar el modelo antiguo (beat_this_int8.onnx) si había quedado desempaquetado.
        scope.launch {
            runCatching {
                File(dir, RETIRED_BEAT_MODEL).delete()
                File(dir, "$RETIRED_BEAT_MODEL.part").delete()
                File(dir, "$RETIRED_BEAT_MODEL.verified").delete()
            }
            if (ALL.any { fileFor(it)?.length() == it.bytes && !hasValidStamp(it) }) {
                if (ALL.all(::verifyOnDisk)) {
                    _state.value = State.Ready
                    runCatching { onReadyCallback?.invoke() }
                } else {
                    synchronized(lock) {
                        if (job?.isActive != true && _state.value !is State.Downloading) {
                            _state.value = State.Missing
                        }
                    }
                }
            }
        }
        if (ALL.all(::hasValidStamp)) {
            _state.value = State.Ready
        }
        scope.launch {
            autoDownloadEnabled.collect { enabled ->
                if (enabled) request(force = true)
            }
        }
    }

    /**
     * Ruta en disco de [model] para [OnnxAnalyzer].
     * Lanza [FileNotFoundException] si aún no está descargado y solicita la descarga
     * en segundo plano para que análisis posteriores lo encuentren listo.
     */
    fun path(model: Model = BEAT): String {
        val file = fileFor(model) ?: throw FileNotFoundException("AutomixModels.install was never called")
        if (isPresent(model)) return file.absolutePath
        request(force = false)
        throw FileNotFoundException("${model.fileName} has not been downloaded yet")
    }

    /** Descargar o reintentar manualmente desde Ajustes. */
    fun download() = request(force = true)

    /**
     * Elimina el modelo (y cualquier descarga parcial) para liberar almacenamiento.
     * Rechaza la operación mientras hay una descarga en curso.
     */
    fun delete(): Boolean {
        synchronized(lock) {
            if (job?.isActive == true) return false
            for (model in ALL) {
                fileFor(model)?.let { file ->
                    file.delete()
                    File(file.parentFile, "${model.fileName}.part").delete()
                    stampFileFor(model)?.delete()
                }
                verifiedStamps.remove(model.fileName)
            }
            failedAt = 0L
            _state.value = State.Missing
        }
        Log.i(TAG, "Modelo de AutoMix eliminado")
        return true
    }

    fun isReady(): Boolean = ALL.all(::isPresent)

    private fun fileFor(model: Model): File? = filesDir?.let { File(it, model.fileName) }

    private fun stampFileFor(model: Model): File? = filesDir?.let { File(it, "${model.fileName}.verified") }

    private fun expectedStamp(model: Model, file: File): String =
        "$STAMP_VERSION|${model.sha256}|${model.bytes}|${file.lastModified()}"

    private fun hasValidStamp(model: Model): Boolean {
        val file = fileFor(model) ?: return false
        if (!file.isFile || file.length() != model.bytes) {
            verifiedStamps.remove(model.fileName)
            return false
        }
        val expected = expectedStamp(model, file)
        if (verifiedStamps[model.fileName] == expected) return true
        val stored = runCatching { stampFileFor(model)?.takeIf { it.isFile }?.readText()?.trim() }.getOrNull()
        if (stored == expected) {
            verifiedStamps[model.fileName] = expected
            return true
        }
        return false
    }

    private fun writeStamp(model: Model, file: File) {
        val expected = expectedStamp(model, file)
        verifiedStamps[model.fileName] = expected
        runCatching { stampFileFor(model)?.writeText(expected) }
    }

    private fun deleteCorrupted(model: Model, file: File) {
        verifiedStamps.remove(model.fileName)
        runCatching {
            file.delete()
            stampFileFor(model)?.delete()
        }
    }

    private fun isMainThread(): Boolean =
        runCatching { Looper.getMainLooper() == Looper.myLooper() }.getOrDefault(false)

    private fun verifyOnDisk(model: Model): Boolean = synchronized(verifyLock) {
        val file = fileFor(model) ?: return false
        if (hasValidStamp(model)) return true
        if (!file.isFile || file.length() != model.bytes) {
            if (file.exists()) deleteCorrupted(model, file)
            return false
        }
        val hash = sha256Of(file)
        if (hash == model.sha256) {
            writeStamp(model, file)
            return true
        }
        Log.w(TAG, "${model.fileName} falló re-validación SHA-256; eliminando archivo corrupto")
        deleteCorrupted(model, file)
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

    /**
     * Valida tamaño exacto y marca SHA-256 (por versión/tamaño/mtime); en hilos de fondo
     * re-calcula SHA-256 si falta o expiró la marca de verificación.
     */
    private fun isPresent(model: Model): Boolean {
        if (hasValidStamp(model)) return true
        val file = fileFor(model) ?: return false
        if (!file.isFile || file.length() != model.bytes) return false
        return if (isMainThread()) false else verifyOnDisk(model)
    }

    private fun request(force: Boolean) {
        synchronized(lock) {
            if (filesDir == null || job?.isActive == true) return
            if (ALL.all(::isPresent)) {
                _state.value = State.Ready
                return
            }
            if (!force && failedAt != 0L && SystemClock.elapsedRealtime() - failedAt < RETRY_AFTER_MS) return
            job = scope.launch { fetchMissing() }
        }
    }

    private fun fetchMissing() {
        val missing = ALL.filterNot(::verifyOnDisk)
        if (missing.isEmpty()) {
            _state.value = State.Ready
            return
        }
        val total = missing.sumOf { it.bytes }.toFloat().coerceAtLeast(1f)
        var done = 0L
        _state.value = State.Downloading(0f)
        try {
            for (model in missing) {
                fetchModel(model) { read ->
                    _state.value = State.Downloading(((done + read) / total).coerceIn(0f, 1f))
                }
                done += model.bytes
            }
            synchronized(lock) { failedAt = 0L }
            _state.value = State.Ready
            Log.i(TAG, "Modelo de AutoMix listo en disco")
            runCatching { onReadyCallback?.invoke() }
        } catch (e: Exception) {
            Log.w(TAG, "Error descargando modelo de AutoMix", e)
            synchronized(lock) { failedAt = SystemClock.elapsedRealtime() }
            _state.value = State.Failed
        }
    }

    private fun fetchModel(model: Model, progress: (Long) -> Unit) {
        var lastError: Exception? = null
        for (url in model.urls) {
            try {
                downloadAndVerify(model, url, progress)
                return
            } catch (e: Exception) {
                Log.w(TAG, "Descarga fallida desde $url: ${e.message}")
                lastError = e
            }
        }
        throw lastError ?: IOException("No se pudo descargar ${model.fileName}")
    }

    private fun downloadAndVerify(model: Model, url: String, progress: (Long) -> Unit) {
        val target = fileFor(model) ?: return
        val part = File(target.parentFile, "${model.fileName}.part")
        part.delete()
        val request = Request.Builder().url(url).build()
        Log.i(TAG, "Descargando modelo AutoMix desde $url")
        downloadClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} para ${model.fileName}")
            val body = response.body ?: throw IOException("Cuerpo vacío para ${model.fileName}")
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            body.byteStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReport = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        read += n
                        if (read > model.bytes) {
                            throw IOException("${model.fileName} supera el tamaño esperado ($read > ${model.bytes})")
                        }
                        if (read - lastReport >= 256 * 1024) {
                            lastReport = read
                            progress(read)
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            if (read != model.bytes || hash != model.sha256) {
                part.delete()
                throw IOException("${model.fileName} falló verificación ($read bytes, sha256=$hash)")
            }
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.delete()
            throw IOException("No se pudo mover ${model.fileName} a su ubicación final")
        }
        writeStamp(model, target)
        progress(model.bytes)
    }
}
