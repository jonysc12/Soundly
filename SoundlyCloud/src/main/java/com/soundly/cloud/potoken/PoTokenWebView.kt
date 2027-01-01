package com.soundly.cloud.potoken

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.soundly.cloud.sharedHttpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cualquier fallo del minteo de PO tokens. Es recuperable: el llamador sigue sin token. */
open class PoTokenException(message: String) : Exception(message)

/**
 * WebView oculto que mintea PO tokens de YouTube.
 *
 * No necesita internet: el WebView sólo ejecuta el intérprete de BotGuard y la VM del reto. Las
 * llamadas de red (`Create` y `GenerateIT`) las hace Kotlin con OkHttp, para poder controlar
 * timeouts y cabeceras.
 *
 * La página se inicializa una vez (2 round-trips + ejecución JS) y a partir de ahí cada token se
 * mintea en menos de un segundo, reutilizando el minter ya creado.
 */
class PoTokenWebView private constructor(context: Context) : Closeable {

    private val webView = WebView(context)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val initDone = CompletableDeferred<Unit>()
    private val initFinished = AtomicBoolean(false)
    private val botguardStarted = AtomicBoolean(false)
    private val botguardResultHandled = AtomicBoolean(false)
    private val requestCounter = AtomicLong()
    private val pendingContinuations = ConcurrentHashMap<String, Continuation<String>>()

    @Volatile
    private var closed = false

    /** El renderer murió, la página lanzó una excepción o un minteo expiró. Hay que recrearla. */
    @Volatile
    var isDead: Boolean = false
        private set

    /** Instante en que caduca el integrityToken (con 10 min de margen). */
    @Volatile
    private var expiresAt: Instant = Instant.MAX

    override fun toString(): String =
        "PoTokenWebView(dead=$isDead, closed=$closed, expired=$isExpired)"

    init {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.userAgentString = USER_AGENT
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.setSupportMultipleWindows(false)
        // La página no pide nada por red: todo el tráfico lo hace Kotlin.
        @Suppress("DEPRECATION")
        settings.blockNetworkLoads = true
        settings.domStorageEnabled = true

        webView.addJavascriptInterface(this, JS_INTERFACE)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                val text = message.message()
                when (message.messageLevel()) {
                    ConsoleMessage.MessageLevel.ERROR -> Log.w(TAG, "JS: $text")
                    ConsoleMessage.MessageLevel.WARNING -> Log.d(TAG, "JS: $text")
                    else -> Log.v(TAG, "JS: $text")
                }
                if (text.contains("Uncaught")) {
                    val detail = "$text (${message.sourceId()}:${message.lineNumber()})"
                    val error = if (initFinished.get()) {
                        // Después de inicializar bien, un error suelto viene del JS remoto de
                        // Google: es transitorio, se marca la página como muerta y se recrea.
                        PoTokenException("Error JavaScript no capturado: $detail")
                    } else {
                        // Antes de inicializar significa que el WebView no sirve para esto.
                        BadWebViewException("Error JavaScript no capturado: $detail")
                    }
                    failPage(error)
                }
                return super.onConsoleMessage(message)
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val didCrash = runCatching { detail.didCrash() }.getOrNull()
                Log.w(TAG, "El renderer del WebView de PO token murió (didCrash=$didCrash)")
                failPage(PoTokenException("Renderer del WebView muerto (didCrash=$didCrash)"))
                // Consumimos el evento para que el framework no mate el proceso de la app.
                return true
            }
        }
    }

    // ── Inicialización ───────────────────────────────────────────────────────

    private fun loadPage() {
        val data = PO_TOKEN_HTML.replaceFirst(
            "</script>",
            "\n$JS_INTERFACE.downloadAndRunBotguard()</script>"
        )
        webView.loadDataWithBaseURL("https://www.youtube.com", data, "text/html", "utf-8", null)
    }

    /** Invocado por la página cuando termina de cargar. Se ejecuta en el hilo del puente JS. */
    @JavascriptInterface
    fun downloadAndRunBotguard() {
        if (closed || isDead || !botguardStarted.compareAndSet(false, true)) return
        scope.launch {
            val createPayload = JSONArray().put(REQUEST_KEY).toString()
            val rawChallenge = botguardRequest(CREATE_URL, createPayload)
            if (rawChallenge.isNullOrEmpty()) {
                failPage(PoTokenException("El endpoint Create de BotGuard no devolvió reto"))
                return@launch
            }
            val challengeData = try {
                parseChallengeData(rawChallenge)
            } catch (e: Exception) {
                failPage(PoTokenException("No se pudo parsear el reto de BotGuard: ${e.message}"))
                return@launch
            }
            val quotedChallengeJson = jsStringLiteral(challengeData)
            webView.evaluateJavascript(
                """try {
                    challengeData = JSON.parse($quotedChallengeJson);
                    runBotGuard(challengeData).then(function (result) {
                        webPoSignalOutput = result.webPoSignalOutput
                        $JS_INTERFACE.onRunBotguardResult(result.botguardResponse)
                    }, function (error) {
                        $JS_INTERFACE.onJsInitializationError(String(error))
                    })
                } catch (error) {
                    $JS_INTERFACE.onJsInitializationError(String(error))
                }""",
                null
            )
        }
    }

    /** Invocado por la página si la ejecución de BotGuard falla. */
    @JavascriptInterface
    fun onJsInitializationError(error: String) {
        failPage(if (initFinished.get()) PoTokenException(error) else BadWebViewException(error))
    }

    /** Invocado por la página con el resultado del snapshot de BotGuard. */
    @JavascriptInterface
    fun onRunBotguardResult(botguardResponse: String) {
        if (closed || isDead || !botguardResultHandled.compareAndSet(false, true)) return
        scope.launch {
            val generatePayload = JSONArray().put(REQUEST_KEY).put(botguardResponse).toString()
            val rawIntegrity = botguardRequest(GENERATE_IT_URL, generatePayload)
            if (rawIntegrity.isNullOrEmpty()) {
                failPage(PoTokenException("El endpoint GenerateIT no devolvió integrityToken"))
                return@launch
            }
            val tokenData = try {
                parseIntegrityTokenData(rawIntegrity)
            } catch (e: Exception) {
                failPage(PoTokenException("No se pudo parsear el integrityToken: ${e.message}"))
                return@launch
            }
            val (integrityTokenAsJsArray, expirationSeconds) = tokenData
            // 10 minutos de margen: mejor recrear la página un poco antes que quedarse sin token.
            expiresAt = Instant.now().plusSeconds(expirationSeconds).minus(10, ChronoUnit.MINUTES)

            webView.evaluateJavascript(
                """try {
                    createPoTokenMinter(webPoSignalOutput, $integrityTokenAsJsArray).then(function () {
                        $JS_INTERFACE.onMinterCreated()
                    }).catch(function (error) {
                        $JS_INTERFACE.onJsInitializationError(String(error))
                    })
                } catch (error) {
                    $JS_INTERFACE.onJsInitializationError(String(error))
                }""",
                null
            )
        }
    }

    /** Invocado por la página cuando el minter ya está listo. Fin de la inicialización. */
    @JavascriptInterface
    fun onMinterCreated() {
        Log.d(TAG, "Minter de PO tokens listo")
        if (initFinished.compareAndSet(false, true)) {
            initDone.complete(Unit)
        }
    }

    // ── Minteo ───────────────────────────────────────────────────────────────

    val isExpired: Boolean
        get() = Instant.now().isAfter(expiresAt)

    /**
     * Mintea un PO token ligado a [identifier] (el visitorData o el videoId).
     *
     * La clave de la continuacion es única por llamada: dos minteos concurrentes para el mismo
     * videoId no deben pisarse entre sí.
     */
    suspend fun generatePoToken(identifier: String): String {
        if (isDead || closed) {
            throw PoTokenException("El WebView de PO token está muerto o cerrado")
        }
        val requestKey = "$identifier#${requestCounter.incrementAndGet()}"
        return try {
            withTimeout(GENERATE_TIMEOUT_MS) { awaitMint(identifier, requestKey) }
        } catch (e: TimeoutCancellationException) {
            isDead = true
            pendingContinuations.remove(requestKey)
            throw PoTokenException("El minteo de PO token excedió ${GENERATE_TIMEOUT_MS}ms")
        }
    }

    private suspend fun awaitMint(identifier: String, requestKey: String): String =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { continuation ->
                pendingContinuations[requestKey] = continuation
                continuation.invokeOnCancellation { pendingContinuations.remove(requestKey) }
                // El IIFE captura requestKey por llamada: con variables globales, una llamada
                // concurrente reasignaría el valor antes de resolver y el token iría al llamador
                // equivocado.
                val quotedRequestKey = jsStringLiteral(requestKey)
                val quotedIdentifier = jsStringLiteral(identifier)
                webView.evaluateJavascript(
                    """(function() {
                        var requestKey = $quotedRequestKey;
                        try {
                            var u8Identifier = (typeof TextEncoder !== 'undefined')
                                ? new TextEncoder().encode($quotedIdentifier)
                                : ${stringToJsUint8Array(identifier)};
                            obtainPoToken(u8Identifier).then(function (poTokenU8) {
                                $JS_INTERFACE.onObtainPoTokenResult(requestKey, poTokenU8.join(","))
                            }).catch(function (error) {
                                $JS_INTERFACE.onObtainPoTokenError(requestKey, String(error))
                            })
                        } catch (error) {
                            $JS_INTERFACE.onObtainPoTokenError(requestKey, String(error))
                        }
                    })()""",
                    null
                )
            }
        }

    /** Invocado por la página con el token crudo (bytes separados por comas). */
    @JavascriptInterface
    fun onObtainPoTokenResult(requestKey: String, poTokenCsv: String) {
        val continuation = pendingContinuations.remove(requestKey) ?: return
        val token = try {
            u8CsvToBase64(poTokenCsv)
        } catch (t: Throwable) {
            continuation.resumeWithException(t)
            return
        }
        continuation.resume(token)
    }

    /** Invocado por la página si el minteo falla. */
    @JavascriptInterface
    fun onObtainPoTokenError(requestKey: String, error: String) {
        val continuation = pendingContinuations.remove(requestKey) ?: return
        // Transitorio: el minter ya se había creado bien, así que el error viene de los datos del
        // reto, no de un WebView roto.
        continuation.resumeWithException(PoTokenException(error))
    }

    // ── Ciclo de vida ────────────────────────────────────────────────────────

    override fun close() {
        if (closed) return
        closed = true
        val closeError = PoTokenException("El WebView de PO token se cerró")
        if (initFinished.compareAndSet(false, true)) {
            initDone.completeExceptionally(closeError)
        }
        val waiting = pendingContinuations.keys.toList()
        waiting.forEach { key ->
            pendingContinuations.remove(key)?.let { continuation ->
                runCatching { continuation.resumeWithException(closeError) }
            }
        }
        scope.cancel()
        if (Looper.myLooper() == Looper.getMainLooper()) {
            destroyWebView()
        } else {
            Handler(Looper.getMainLooper()).post { destroyWebView() }
        }
    }

    private fun destroyWebView() {
        runCatching {
            webView.stopLoading()
            webView.removeJavascriptInterface(JS_INTERFACE)
            webView.clearHistory()
            webView.loadUrl("about:blank")
            webView.onPause()
            webView.removeAllViews()
            webView.destroy()
        }.onFailure { Log.w(TAG, "Fallo al destruir el WebView de PO token: ${it.message}") }
    }

    /** Marca la página como inservible y libera todo lo que la espere. */
    private fun failPage(error: Throwable) {
        val wasInitialized = initFinished.get()
        scope.launch {
            if (wasInitialized) {
                isDead = true
            }
            if (initFinished.compareAndSet(false, true)) {
                initDone.completeExceptionally(error)
            }
            val waiting = pendingContinuations.keys.toList()
            waiting.forEach { key ->
                pendingContinuations.remove(key)?.let { continuation ->
                    runCatching { continuation.resumeWithException(error) }
                }
            }
            runCatching { close() }
        }
    }

    // ── Red ──────────────────────────────────────────────────────────────────

    private suspend fun botguardRequest(url: String, body: String): String? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .post(body.toRequestBody())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json+protobuf")
                .header("x-goog-api-key", GOOGLE_API_KEY)
                .header("x-user-agent", "grpc-web-javascript/0.1")
                .build()
            sharedHttpClient.newCall(request).execute().use { response ->
                val text = if (response.code == 200) readBoundedBody(response, MAX_BOTGUARD_BODY_BYTES) else null
                if (text.isNullOrEmpty()) {
                    Log.w(TAG, "BotGuard $url respondió code=${response.code} con cuerpo vacío")
                }
                text
            }
        } catch (e: Exception) {
            Log.w(TAG, "Fallo la petición BotGuard a $url: ${e.message}")
            null
        }
    }

    private fun readBoundedBody(response: Response, maxBytes: Long): String? {
        val body = response.body ?: return null
        val declaredLength = body.contentLength()
        if (declaredLength > maxBytes) {
            throw IOException("BotGuard response too large: $declaredLength bytes")
        }
        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        return body.byteStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            val out = ByteArrayOutputStream()
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw IOException("BotGuard response exceeded $maxBytes bytes")
                }
                out.write(buffer, 0, read)
            }
            String(out.toByteArray(), charset)
        }
    }

    private fun jsStringLiteral(value: String): String =
        JSONObject.quote(value)
            .replace("<", "\\u003c")
            .replace(">", "\\u003e")
            .replace("\u2028", "\\u2028")
            .replace("\u2029", "\\u2029")

    companion object {
        private const val TAG = "SoundlyPoToken"
        private const val CREATE_URL = "https://www.youtube.com/api/jnn/v1/Create"
        private const val GENERATE_IT_URL = "https://www.youtube.com/api/jnn/v1/GenerateIT"
        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val JS_INTERFACE = "SoundlyPoToken"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        /** Inicializar hace 2 round-trips + ejecución JS: si tarda más, el renderer está trabado. */
        private const val INIT_TIMEOUT_MS = 45_000L

        /** Un renderer vivo mintea en menos de un segundo. */
        private const val GENERATE_TIMEOUT_MS = 15_000L
        private const val MAX_BOTGUARD_BODY_BYTES = 4L * 1024L * 1024L

        /**
         * Crea y deja lista una página de minteo. Debe llamarse desde una corrutina: internamente
         * salta al hilo principal, que es el único donde se puede crear un WebView.
         */
        suspend fun create(context: Context): PoTokenWebView {
            // Cargar el motor de WebView no exige el hilo principal, y es un tercio de lo que cuesta crearlo. Si
            // falla, el error que cuenta es el de crearlo.
            withContext(Dispatchers.IO) { runCatching { CookieManager.getInstance() } }
            val instance = withContext(Dispatchers.Main) { PoTokenWebView(context) }
            try {
                // Aparte, para que entre lo uno y lo otro quepa un fotograma.
                withContext(Dispatchers.Main) { instance.loadPage() }
                withTimeout(INIT_TIMEOUT_MS) { instance.initDone.await() }
            } catch (e: TimeoutCancellationException) {
                instance.close()
                throw PoTokenException("La inicialización del WebView de PO token excedió ${INIT_TIMEOUT_MS}ms")
            } catch (t: Throwable) {
                instance.close()
                throw t
            }
            return instance
        }
    }
}

/** El WebView de esta plataforma no puede mintear PO tokens; no tiene sentido reintentar. */
class BadWebViewException(message: String) : PoTokenException(message)
