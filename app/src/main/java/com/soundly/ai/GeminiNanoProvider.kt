package com.soundly.ai

import android.os.SystemClock
import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.FunctionArgValue
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.Feature
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ModelPreference
import com.google.mlkit.genai.prompt.ModelReleaseStage
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.content
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.prompt.generationConfig
import com.google.mlkit.genai.prompt.modelConfig
import com.google.mlkit.genai.schema.tools.FunctionDeclaration
import com.google.mlkit.genai.schema.tools.FunctionSchema
import com.google.mlkit.genai.schema.tools.FunctionType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Conector seguro para **Gemini Nano** on-device mediante ML Kit GenAI Prompt API (`AICore`).
 *
 * - Cero trabajo al inicio de la app: solo consulta `checkStatus()` o llama a `warmup()` cuando el
 *   usuario abre Ajustes de Elise o el asistente de sesiones.
 * - Si el dispositivo no soporta AICore, la app está en segundo plano (`BACKGROUND_USE_BLOCKED`),
 *   o se supera el timeout, degrada limpiamente devolviendo `null` para que entre el motor local.
 */
@OptIn(ExperimentalGenAiApi::class)
@Singleton
class GeminiNanoProvider @Inject constructor() {

    private companion object {
        const val TAG = "SoundlyGeminiNano"
        const val DEFAULT_TIMEOUT_MS = 8_000L
        const val ROOM_TO_REASON = 600

        const val REST_AFTER_TIMEOUT_MS = 20_000L

        /** Ocupado: se le hace caso a lo que diga que tarda, dentro de lo razonable. */
        const val MAX_BUSY_REST_MS = 15_000L

        /** Gastó lo que Android le deja a la app por ahora. */
        const val MIN_QUOTA_REST_MS = 60_000L
        const val MAX_QUOTA_REST_MS = 30 * 60_000L
    }

    private val mutex = Mutex()
    private var client: GenerativeModel? = null
    private var warmedUp = false

    /** Lo que sabe hacer el modelo de este teléfono. */
    private class Abilities(val hasInstructions: Boolean, val hasThinking: Boolean, val hasTools: Boolean)

    private var abilities: Abilities? = null
    private val inference = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var download: Job? = null

    /** Lo que se está pensando sin que nadie espere: cede el sitio a quien sí. */
    @Volatile
    private var idleThought: Deferred<ModelAnswer?>? = null

    @Volatile
    private var restsUntil = 0L

    private val _pulse = MutableStateFlow<ModelPulse?>(null)

    /** Cómo le fue la última vez que se le preguntó algo; nulo si todavía no se le ha preguntado nada. */
    val pulse: StateFlow<ModelPulse?> = _pulse.asStateFlow()

    private val _status = MutableStateFlow<AiEngineStatus>(AiEngineStatus.Checking)
    val status: StateFlow<AiEngineStatus> = _status.asStateFlow()

    /**
     * Hay teléfonos con dos modelos: el de siempre y el nuevo de la versión preliminar, que sabe usar
     * herramientas. Se queda con el que ya esté listo y sepa más; a igualdad, el de siempre.
     */
    private suspend fun getOrCreateClient(): GenerativeModel? {
        client?.let { return it }
        val options = listOfNotNull(open { Generation.getClient() }, open { Generation.getClient(previewConfig) })
        val best = options.map { it to rank(it) }.maxByOrNull { it.second }?.first
        options.forEach { if (it !== best) runCatching { it.close() } }
        client = best
        abilities = null
        return best
    }

    private val previewConfig
        get() = generationConfig {
            modelConfig = modelConfig {
                releaseStage = ModelReleaseStage.PREVIEW
                preference = ModelPreference.FAST
            }
        }

    private fun open(create: () -> GenerativeModel): GenerativeModel? = runCatching(create)
        .onFailure { Log.d(TAG, "ML Kit GenAI client unavailable on this device: ${it.message}") }
        .getOrNull()

    private suspend fun rank(model: GenerativeModel): Int = when (statusOf(model)) {
        FeatureStatus.AVAILABLE -> if (Feature.FUNCTION_CALLING in featuresOf(model)) 4 else 3
        FeatureStatus.DOWNLOADING -> 2
        FeatureStatus.DOWNLOADABLE -> 1
        else -> 0
    }

    private suspend fun statusOf(model: GenerativeModel): Int? = quietly { model.checkStatus() }

    private suspend fun featuresOf(model: GenerativeModel): List<Int> = quietly { model.getAvailableFeatures() }.orEmpty()

    private suspend fun abilitiesOf(model: GenerativeModel): Abilities = abilities ?: featuresOf(model).let { features ->
        Abilities(
            hasInstructions = Feature.SYSTEM_PROMPT in features,
            hasThinking = Feature.THINKING_MODE in features,
            hasTools = Feature.FUNCTION_CALLING in features,
        )
    }.also { abilities = it }

    private suspend fun <T> quietly(ask: suspend () -> T): T? = try {
        ask()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Throwable) {
        Log.d(TAG, "Gemini Nano did not answer: ${e.message}")
        null
    }

    suspend fun refreshStatus(): AiEngineStatus = withContext(Dispatchers.IO) {
        mutex.withLock {
            // Mientras no esté listo se vuelve a elegir: entretanto pudo descargarse el otro.
            if (_status.value !is AiEngineStatus.GeminiNanoReady && _status.value !is AiEngineStatus.GeminiNanoDownloading) forget()
            val model = getOrCreateClient()
            if (model == null) {
                return@withLock AiEngineStatus.SmartLocalOnly("unavailable").also { _status.value = it }
            }
            val resolved = try {
                when (model.checkStatus()) {
                    FeatureStatus.AVAILABLE -> AiEngineStatus.GeminiNanoReady
                    // Mientras Google no la empieza sigue diciendo que se puede descargar.
                    FeatureStatus.DOWNLOADABLE -> if (download?.isActive == true) downloading() else AiEngineStatus.GeminiNanoDownloadable
                    FeatureStatus.DOWNLOADING -> downloading()
                    FeatureStatus.UNAVAILABLE -> AiEngineStatus.SmartLocalOnly("unsupported_device")
                    else -> AiEngineStatus.SmartLocalOnly("unknown")
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Throwable) {
                Log.w(TAG, "checkStatus failed: ${e.message}")
                AiEngineStatus.SmartLocalOnly(e.message)
            }
            _status.value = resolved
            resolved
        }
    }

    private fun downloading(): AiEngineStatus = _status.value as? AiEngineStatus.GeminiNanoDownloading ?: AiEngineStatus.GeminiNanoDownloading(0L)

    /** Pide el modelo a Google y sigue la descarga aunque se salga de la pantalla. */
    fun startDownload() {
        if (download?.isActive == true) return
        download = scope.launch { followDownload() }.also { job -> job.invokeOnCompletion { scope.launch { refreshStatus() } } }
    }

    private suspend fun followDownload() {
        val model = mutex.withLock { getOrCreateClient() } ?: return
        try {
            _status.value = AiEngineStatus.GeminiNanoDownloading(0L)
            model.download().collect { dl ->
                when (dl) {
                    is DownloadStatus.DownloadStarted -> {
                        _status.value = AiEngineStatus.GeminiNanoDownloading(0L)
                    }
                    is DownloadStatus.DownloadProgress -> {
                        _status.value = AiEngineStatus.GeminiNanoDownloading(dl.totalBytesDownloaded)
                    }
                    is DownloadStatus.DownloadCompleted -> {
                        _status.value = AiEngineStatus.GeminiNanoReady
                    }
                    is DownloadStatus.DownloadFailed -> {
                        Log.w(TAG, "Gemini Nano download failed: ${dl.e.message}")
                        _pulse.value = ModelPulse(0L, reasonOf(dl.e))
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Log.w(TAG, "Gemini Nano download error: ${e.message}")
            _pulse.value = ModelPulse(0L, reasonOf(e))
        }
    }

    /** Precalienta la NPU cuando el usuario abre el asistente en primer plano. */
    suspend fun warmup() = withContext(Dispatchers.IO) {
        if (warmedUp) return@withContext
        // Lo que falló al preguntar una vez no tiene por qué seguir fallando.
        val current = if (_status.value is AiEngineStatus.GeminiNanoReady) _status.value else refreshStatus()
        if (current !is AiEngineStatus.GeminiNanoReady) return@withContext
        val model = mutex.withLock { getOrCreateClient() } ?: return@withContext
        runCatching {
            abilitiesOf(model)
            model.warmup()
            warmedUp = true
        }.onFailure { err ->
            Log.d(TAG, "Gemini Nano warmup skipped: ${err.message}")
        }
    }

    /**
     * Deja que el modelo decida qué hacer. Nulo si no puede o no llega a tiempo: quien pregunta debe tener
     * siempre otra salida.
     */
    internal suspend fun think(request: ModelRequest): ModelAnswer? {
        if (!request.canWait) {
            idleThought?.cancel()
            return withContext(Dispatchers.IO) { answer(request) }
        }
        if (inference.isLocked) return null
        return coroutineScope {
            val thought = async(Dispatchers.IO) { answer(request) }
            idleThought = thought
            try {
                thought.await()
            } catch (_: CancellationException) {
                // Se interrumpió solo el pensamiento: quien lo pidió sigue adelante sin él.
                currentCoroutineContext().ensureActive()
                null
            } finally {
                if (idleThought === thought) idleThought = null
            }
        }
    }

    private suspend fun answer(request: ModelRequest): ModelAnswer? {
        if (SystemClock.elapsedRealtime() < restsUntil) return null
        val current = if (_status.value is AiEngineStatus.Checking) refreshStatus() else _status.value
        if (current !is AiEngineStatus.GeminiNanoReady) return null
        val model = mutex.withLock { getOrCreateClient() } ?: return null
        val began = SystemClock.elapsedRealtime()
        return try {
            val answer = withTimeoutOrNull(request.timeoutMs) {
                // De una en una: dos a la vez y Android rechaza la segunda.
                inference.withLock {
                    val abilities = abilitiesOf(model)
                    val best = model.generateContent(compose(request, abilities)).candidates.firstOrNull()
                    when {
                        best == null -> null
                        request.tools.isEmpty() -> ModelAnswer(best.text.trim())
                        abilities.hasTools -> nativeAnswer(best.text, best.functionCalls.orEmpty().map { it.name to it.arguments })
                        else -> ToolProtocol.read(best.text)
                    }
                }
            }
            val took = SystemClock.elapsedRealtime() - began
            // Quien esperaba ya esperó bastante: lo que venga detrás se resuelve sin él.
            if (answer == null && took >= request.timeoutMs && !request.canWait) restsUntil = SystemClock.elapsedRealtime() + REST_AFTER_TIMEOUT_MS
            _pulse.value = ModelPulse(took, if (answer == null) "timeout" else null)
            answer
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            rest(e)
            _pulse.value = ModelPulse(SystemClock.elapsedRealtime() - began, reasonOf(e))
            Log.w(TAG, "Gemini Nano could not think: ${e.message}")
            null
        }
    }

    private fun compose(request: ModelRequest, abilities: Abilities): GenerateContentRequest {
        val explained = if (request.tools.isEmpty() || abilities.hasTools) "" else "\n\n" + ToolProtocol.explain(request.tools)
        val instructions = request.instructions + explained
        val last = request.turns.lastIndex
        val turns = request.turns.mapIndexed { index, turn ->
            // Sin sitio propio para las instrucciones, van delante de lo último que se dijo.
            val text = if (index == last && !abilities.hasInstructions) instructions + "\n\n" + turn.text else turn.text
            content(if (turn.isUser) Content.Role.USER else Content.Role.MODEL) { addPart(TextPart(text)) }
        }
        return GenerateContentRequest.Builder(turns).apply {
            if (abilities.hasInstructions) systemInstruction = SystemInstruction(instructions)
            temperature = request.temperature
            val reasons = request.thinksFirst && abilities.hasThinking
            if (reasons) enableThinking = true
            // Lo que razona puede salir del mismo sitio que la respuesta: sin margen, la dejaría a medias.
            maxOutputTokens = request.maxOutputTokens + if (reasons) ROOM_TO_REASON else 0
            if (request.tools.isNotEmpty() && abilities.hasTools) setTools(request.tools.map(::declare))
        }.build()
    }

    private fun declare(tool: ModelTool): FunctionDeclaration {
        val say = ModelTool.Input(ToolProtocol.SAY, ToolProtocol.SAY_DESCRIPTION)
        return FunctionDeclaration(
            name = tool.name,
            description = tool.description,
            parameters = FunctionSchema(
                type = FunctionType.OBJECT,
                properties = (tool.inputs + say).associate { input ->
                    input.name to FunctionSchema(
                        type = if (input.isNumber) FunctionType.INTEGER else FunctionType.STRING,
                        description = input.description,
                        enum = input.options.ifEmpty { null },
                    )
                },
                required = tool.inputs.filter { it.isRequired }.map { it.name },
            ),
        )
    }

    private fun nativeAnswer(text: String, functions: List<Pair<String, Map<String, FunctionArgValue>>>): ModelAnswer? {
        // Aun sabiendo usarlas, hay veces que las escribe.
        if (functions.isEmpty()) return ToolProtocol.read(text)
        val calls = functions.map { (name, inputs) -> ToolCall(name, ToolProtocol.textOf(inputs.mapValues { plain(it.value) })) }
        val words = text.trim().ifEmpty { calls.firstNotNullOfOrNull { it.inputs[ToolProtocol.SAY] }.orEmpty() }
        return ModelAnswer(words, calls.map { it.copy(inputs = it.inputs - ToolProtocol.SAY) })
    }

    private fun plain(value: FunctionArgValue?): Any? = when (value) {
        is FunctionArgValue.StringValue -> value.value
        is FunctionArgValue.IntValue -> value.value
        is FunctionArgValue.LongValue -> value.value
        is FunctionArgValue.DoubleValue -> value.value
        is FunctionArgValue.BoolValue -> value.value
        is FunctionArgValue.ListValue -> value.values.map(::plain)
        else -> null
    }

    /** Insistirle a un modelo ocupado o sin batería asignada solo suma esperas. */
    private fun rest(error: Throwable) {
        val problem = error as? GenAiException ?: return
        val pause = when (problem.errorCode) {
            GenAiException.ErrorCode.BUSY -> problem.retryDelay.toMillis().coerceAtMost(MAX_BUSY_REST_MS)
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> problem.retryDelay.toMillis().coerceIn(MIN_QUOTA_REST_MS, MAX_QUOTA_REST_MS)
            else -> return
        }
        restsUntil = SystemClock.elapsedRealtime() + pause
    }

    private fun reasonOf(error: Throwable): String =
        (error as? GenAiException)?.let { "${it.errorCode}" } ?: error.javaClass.simpleName.ifEmpty { "error" }

    /**
     * Genera texto estructurado on-device con límite estricto de tiempo.
     * Devuelve `null` ante cualquier bloqueo (background, cuota, dispositivo no soportado o timeout).
     */
    suspend fun generateText(
        prompt: String,
        maxOutputTokens: Int = 240,
        temperature: Float = 0.25f,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): String? = withContext(Dispatchers.IO) {
        val current = if (_status.value is AiEngineStatus.Checking) refreshStatus() else _status.value
        if (current !is AiEngineStatus.GeminiNanoReady) return@withContext null

        if (SystemClock.elapsedRealtime() < restsUntil) return@withContext null
        val model = mutex.withLock { getOrCreateClient() } ?: return@withContext null
        idleThought?.cancel()
        try {
            withTimeoutOrNull(timeoutMs) {
                val request = generateContentRequest(TextPart(prompt)) {
                    this.temperature = temperature
                    this.maxOutputTokens = maxOutputTokens
                }
                inference.withLock { model.generateContent(request).candidates.firstOrNull()?.text }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            rest(e)
            Log.w(TAG, "Gemini Nano generation fallback: ${e.message}")
            null
        }
    }

    private fun forget() {
        runCatching { client?.close() }
        client = null
        abilities = null
        warmedUp = false
    }
}

/** Lo que tardó el modelo en contestar o, si no pudo, por qué. */
data class ModelPulse(val tookMs: Long, val problem: String?)
