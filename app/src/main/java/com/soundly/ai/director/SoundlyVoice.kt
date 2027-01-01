package com.soundly.ai.director

import android.media.AudioAttributes
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.media3.common.util.UnstableApi
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.FeatureStatusResult
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.texttospeech.SpeechSynthesis
import com.google.mlkit.genai.texttospeech.SpeechSynthesizer
import com.google.mlkit.genai.texttospeech.SpeechSynthesizerOptions
import com.google.mlkit.genai.texttospeech.SpeechSynthesizerRequest
import com.google.mlkit.genai.texttospeech.SpeechSynthesizerResponse
import com.google.mlkit.genai.texttospeech.VoiceInfo
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.PlaybackManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import com.soundly.R

@Immutable
data class SoundlyVoiceState(
    val status: Status = Status.CHECKING,
    val voices: List<Option> = emptyList(),
    /** Cero mientras la descarga está en cola. */
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    /** El motivo que da Google cuando no se puede usar o bajar, tal cual, para poder averiguar qué pasa en cada teléfono. */
    val reason: String? = null,
) {
    /**
     * [OUTDATED]: el teléfono puede, pero le falta instalar o actualizar la app de voz de Google.
     * [UNREACHABLE]: no contestó, así que no se sabe; se puede volver a intentar.
     */
    enum class Status { CHECKING, READY, DOWNLOADABLE, DOWNLOADING, OUTDATED, UNREACHABLE, UNSUPPORTED }

    @Immutable
    data class Option(val name: String, val isFemale: Boolean)
}

/** Lo que Soundly está diciendo y hasta qué letra ha llegado. */
@Immutable
data class SoundlySpeech(val text: String, val end: Int)

/**
 * La voz con la que Soundly presenta cada tema. Sale del propio teléfono y solo usa voces naturales: donde no
 * las hay se queda callado, porque el texto ya lo cuenta y una voz de robot estropea la música.
 */
@OptIn(UnstableApi::class)
@Singleton
class SoundlyVoice @Inject constructor(
    private val playback: PlaybackManager,
    private val userSettingsRepository: UserSettingsRepository,
) {
    private val _state = MutableStateFlow(SoundlyVoiceState())
    val state: StateFlow<SoundlyVoiceState> = _state.asStateFlow()

    private val _speech = MutableStateFlow<SoundlySpeech?>(null)

    /** Nulo mientras calla. */
    val speech: StateFlow<SoundlySpeech?> = _speech.asStateFlow()

    private var client: SpeechSynthesizer? = null
    private var known: List<VoiceInfo> = emptyList()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val checking = Mutex()
    private var download: Job? = null

    /** El último fallo de la app de voz, para contarlo junto al motivo. */
    private var failure: String? = null

    /** Las voces dependen del idioma de la app, que puede cambiar sin cerrarla. */
    private var language: Locale? = null

    private fun client(): SpeechSynthesizer {
        val wanted = spokenLocales(Locale.getDefault()).first()
        client?.takeIf { language == wanted }?.let { return it }
        release()
        language = wanted
        val options = SpeechSynthesizerOptions.builder(wanted).setVoiceFallbackEnabled(false).build()
        return SpeechSynthesis.getClient(options).also { client = it }
    }

    private fun release() {
        client?.close()
        client = null
        known = emptyList()
    }

    /** Pregunta cómo está la voz y, si se quiere usar y aún no está, sigue bajándola. */
    suspend fun refresh() {
        check()
        if (_state.value.status.isComing && userSettingsRepository.soundlyAiSettingsFlow.value.speaks) fetch()
    }

    private suspend fun check() = withContext(Dispatchers.Main.immediate) {
        checking.withLock {
            // El cliente se queda con lo que encontró al crearse: tras actualizar la app de voz hace falta otro.
            if (_state.value.reason != null && download?.isActive != true) release()
            failure = null
            // Sin la app de voz al día la lista llega vacía, igual que en un teléfono que no puede. Solo al
            // preguntar por una voz concreta dice cuál de las dos cosas es.
            val result = guarded { withTimeout(ANSWER_MS) { client().checkStatus(chosenVoice() ?: AnyVoice.of(checkNotNull(language))) } }
            val status = voiceStatus(result?.status, result?.unavailableReason)
            if (result != null && status == SoundlyVoiceState.Status.UNREACHABLE) failure = loggedCause()
            // Con una descarga en marcha manda ella, salvo que la voz ya esté.
            if (download?.isActive == true) {
                if (status != SoundlyVoiceState.Status.READY) return@withLock
                stopFetching()
            }
            _state.update {
                it.copy(
                    status = status,
                    voices = known.map { info -> SoundlyVoiceState.Option(info.name, info.gender == VoiceInfo.Gender.FEMALE) },
                    downloadedBytes = if (status.isComing) it.downloadedBytes else 0L,
                    totalBytes = if (status.isComing) it.totalBytes else 0L,
                    reason = if (status.isUsable) null else listOfNotNull(result?.unavailableReason, failure).joinToString(" · "),
                )
            }
        }
    }

    /**
     * Baja la voz elegida, o se engancha a la descarga que Google ya tenga en marcha. No depende de ninguna
     * pantalla: puede quedarse en cola hasta que haya una red que le sirva.
     */
    private fun fetch() {
        if (download?.isActive == true) return
        download = scope.launch {
            _state.update { it.copy(status = SoundlyVoiceState.Status.DOWNLOADING, reason = null) }
            val end = guarded {
                chosenVoice()?.let { voice ->
                    client().download(voice).onEach { progress -> _state.update { it.received(progress) } }
                        .firstOrNull { it is DownloadStatus.DownloadFailed || it is DownloadStatus.DownloadCompleted }
                }
            }
            download = null
            check()
            val problem = (end as? DownloadStatus.DownloadFailed)?.problem ?: return@launch
            _state.update { if (it.status.isComing) it.copy(reason = problem) else it }
        }
    }

    private fun stopFetching() {
        download?.cancel()
        download = null
    }

    /** Deja lista la voz elegida y espera a tenerla; `false` si no se puede. */
    suspend fun prepare(): Boolean = withContext(Dispatchers.Main.immediate) {
        stopFetching()
        check()
        if (_state.value.status.isComing) fetch()
        awaitReady()
    }

    /** Espera a que termine de bajar; `false` si no se va a poder. */
    suspend fun awaitReady(): Boolean =
        state.first { it.status == SoundlyVoiceState.Status.READY || !it.status.isUsable || it.reason != null }.status == SoundlyVoiceState.Status.READY

    /**
     * Enciende o apaga la voz con la que presenta los temas. Devuelve lo que haya que contar: por qué no se
     * puede, o que antes tiene que bajarse y hablará en cuanto esté.
     */
    @StringRes
    suspend fun turn(on: Boolean): Int? = withContext(Dispatchers.Main.immediate) {
        if (!on) {
            stopFetching()
            runCatching { client?.stop() }
            userSettingsRepository.updateSoundlyAiSettings { it.copy(speaks = false) }
            return@withContext null
        }
        check()
        val status = _state.value.status
        if (status.isUsable) userSettingsRepository.updateSoundlyAiSettings { it.copy(speaks = true) }
        if (status.isComing) fetch()
        when (status) {
            SoundlyVoiceState.Status.READY -> null
            SoundlyVoiceState.Status.DOWNLOADABLE, SoundlyVoiceState.Status.DOWNLOADING -> R.string.soundly_chat_voice_coming
            SoundlyVoiceState.Status.OUTDATED -> R.string.soundly_chat_voice_outdated
            SoundlyVoiceState.Status.UNSUPPORTED -> R.string.soundly_chat_voice_unavailable
            else -> R.string.soundly_chat_voice_unreachable
        }
    }

    /** Dice [text] por encima de la música si la voz está activada; no hace nada si no puede. */
    suspend fun present(text: String) {
        if (userSettingsRepository.soundlyAiSettingsFlow.value.speaks && !playback.uiState.value.isCasting) say(text)
    }

    /** Dice [text] y vuelve al terminar; `false` si no se pudo. */
    suspend fun say(text: String): Boolean = withContext(Dispatchers.Main.immediate) {
        if (_state.value.status != SoundlyVoiceState.Status.READY) refresh()
        if (_state.value.status != SoundlyVoiceState.Status.READY) return@withContext false
        val voice = guarded { chosenVoice() } ?: return@withContext false
        val request = SpeechSynthesizerRequest(SpeechSynthesizerRequest.Input.Text(text, voice), attributes, SpeechSynthesizerRequest.QueueMode.QUEUE_FLUSH)
        var last: SpeechSynthesizerResponse? = null
        _speech.value = SoundlySpeech(text, 0)
        try {
            guarded {
                withTimeoutOrNull(MAX_SPEECH_MS) {
                    last = client().synthesize(request)
                        // Se baja al empezar a hablar y no antes: preparar la frase tarda un momento.
                        .onEach {
                            if (it.isStatus(SpeechSynthesizerResponse.Status.START)) playback.duckTo(MUSIC_UNDER_VOICE)
                            if (it is SpeechSynthesizerResponse.RangeStart) _speech.value = SoundlySpeech(text, it.end)
                        }
                        .firstOrNull { it is SpeechSynthesizerResponse.Error || it.isStatus(SpeechSynthesizerResponse.Status.DONE) || it.isStatus(SpeechSynthesizerResponse.Status.STOP) }
                }
            }
            last?.isStatus(SpeechSynthesizerResponse.Status.DONE) == true
        } finally {
            if (last?.isStatus(SpeechSynthesizerResponse.Status.DONE) != true) runCatching { client?.stop() }
            playback.duckTo(1f)
            _speech.value = null
        }
    }

    private suspend fun chosenVoice(): VoiceInfo? {
        val client = client()
        if (known.isEmpty()) known = spokenLocales(checkNotNull(language)).firstNotNullOfOrNull { client.getSupportedVoices(it).ifEmpty { null } }.orEmpty()
        val wanted = userSettingsRepository.soundlyAiSettingsFlow.value.voiceName
        return known.firstOrNull { it.name == wanted } ?: known.firstOrNull { it.gender == VoiceInfo.Gender.FEMALE } ?: known.firstOrNull()
    }

    private fun SpeechSynthesizerResponse.isStatus(status: SpeechSynthesizerResponse.Status) =
        this is SpeechSynthesizerResponse.StatusUpdate && this.status == status

    /** El servicio de voz es de otra app: si falla, la música sigue como si nada. */
    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        block()
    } catch (_: TimeoutCancellationException) {
        failure = "timeout"
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        Log.w(TAG, "Voice service failed", error)
        failure = describe(error)
        null
    }

    /** De un fallo pasajero ML Kit solo da un número; el motivo lo deja escrito en el registro de la propia app. */
    private suspend fun loggedCause(): String? = withContext(Dispatchers.IO) {
        runCatching {
            ProcessBuilder("logcat", "-d", "-v", "raw", "SpeechSynthesizer:W", "*:S").start()
                .inputStream.bufferedReader().useLines(::lastCause)
        }.getOrNull()
    }

    companion object {
        private const val TAG = "SoundlyVoice"
        private const val MUSIC_UNDER_VOICE = 0.22f
        private const val MAX_SPEECH_MS = 25_000L
        private const val ANSWER_MS = 10_000L
        private val attributes: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
}

/** Los que puede hablar, el preferido primero: la app habla español o inglés, y el español de fuera de España es el de América. */
internal fun spokenLocales(device: Locale): List<Locale> = when {
    device.language != "es" -> if (device.country == "GB") listOf(Locale.UK, Locale.US) else listOf(Locale.US, Locale.UK)
    device.country == "ES" -> listOf(Locale("es", "ES"), Locale("es", "US"))
    else -> listOf(Locale("es", "US"), Locale("es", "ES"))
}

/** El fallo y dónde ocurrió, en una línea: es lo único que se puede leer en una captura de Ajustes. */
internal fun describe(error: Throwable): String {
    if (error is GenAiException) return listOfNotNull("error ${error.errorCode}", error.message).joinToString(" · ").take(MAX_CAUSE)
    val place = error.stackTrace.firstOrNull()?.let { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
    return listOfNotNull(error.javaClass.simpleName, place).joinToString(" · ")
}

/** La causa de fondo del último error escrito en [log]: la última línea que no es ni un aviso ni un paso de la traza. */
internal fun lastCause(log: Sequence<String>): String? = log
    .filter { it.isNotBlank() && !it.first().isWhitespace() && !it.startsWith("-----") && (": " in it || it.endsWith("Exception")) }
    .lastOrNull()
    ?.removePrefix("Caused by: ")
    ?.take(MAX_CAUSE)

private const val MAX_CAUSE = 160

/** El teléfono puede, pero la voz todavía no está en él. */
internal val SoundlyVoiceState.Status.isComing: Boolean
    get() = this == SoundlyVoiceState.Status.DOWNLOADABLE || this == SoundlyVoiceState.Status.DOWNLOADING

internal val SoundlyVoiceState.Status.isUsable: Boolean
    get() = this == SoundlyVoiceState.Status.READY || isComing

internal fun SoundlyVoiceState.received(progress: DownloadStatus): SoundlyVoiceState = when (progress) {
    is DownloadStatus.DownloadStarted -> copy(totalBytes = progress.bytesToDownload)
    is DownloadStatus.DownloadProgress -> copy(downloadedBytes = progress.totalBytesDownloaded)
    else -> this
}

/** Por qué se paró; nulo si solo la ha dejado en cola, que Google también cuenta como fallo. */
internal val DownloadStatus.DownloadFailed.problem: String?
    get() = if (e.message.orEmpty().contains("scheduled")) null else describe(e)

/** Solo se da por imposible lo que Google dice que lo es; un silencio o un fallo pasajero no lo son. */
internal fun voiceStatus(status: Int?, reason: Int?): SoundlyVoiceState.Status = when (status) {
    FeatureStatus.AVAILABLE -> SoundlyVoiceState.Status.READY
    FeatureStatus.DOWNLOADABLE -> SoundlyVoiceState.Status.DOWNLOADABLE
    FeatureStatus.DOWNLOADING -> SoundlyVoiceState.Status.DOWNLOADING
    else -> when (reason) {
        FeatureStatusResult.UnavailableReason.SPEECH_SERVICES_MISSING,
        FeatureStatusResult.UnavailableReason.SPEECH_SERVICES_OUTDATED,
        -> SoundlyVoiceState.Status.OUTDATED
        FeatureStatusResult.UnavailableReason.DEVICE_UNSUPPORTED,
        FeatureStatusResult.UnavailableReason.OS_VERSION_UNSUPPORTED,
        // La app de voz está al día (es lo primero que se mira) y aun así no ofrece ninguna para este idioma.
        FeatureStatusResult.UnavailableReason.LOCALE_UNSUPPORTED,
        FeatureStatusResult.UnavailableReason.VOICE_UNSUPPORTED,
        -> SoundlyVoiceState.Status.UNSUPPORTED
        else -> SoundlyVoiceState.Status.UNREACHABLE
    }
}
