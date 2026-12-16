package com.soundly.data.network

import com.soundly.cloud.sharedHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Transporte HTTP compartido para toda la capa de datos.
 *
 * Reutiliza el `ConnectionPool` y `Dispatcher` de [sharedHttpClient] mediante `.newBuilder()`
 * para evitar múltiples pools de hilos y sockets abiertos en paralelo.
 */
object HttpTransport {

    private const val DEFAULT_MAX_BODY_BYTES = 16L * 1024L * 1024L

    val baseClient: OkHttpClient by lazy {
        sharedHttpClient.newBuilder().build()
    }

    fun newBuilder(): OkHttpClient.Builder = baseClient.newBuilder()

    data class TextResponse(
        val code: Int,
        val body: String,
        val finalUrl: String,
        val retryAfterSec: Long?,
        val isSuccessful: Boolean,
    )

    suspend fun <T> OkHttpClient.executeCancellable(
        request: Request,
        timeoutSeconds: Long? = null,
        block: (Response) -> T,
    ): T = suspendCancellableCoroutine { continuation ->
        val call = newCall(request)
        if (timeoutSeconds != null) {
            call.timeout().timeout(timeoutSeconds, TimeUnit.SECONDS)
        }
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) {
                    continuation.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    val result = response.use(block)
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                } catch (t: Throwable) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(t)
                    }
                }
            }
        })
    }

    suspend fun OkHttpClient.awaitTextResponse(
        request: Request,
        timeoutSeconds: Long? = null,
        maxBytes: Long = DEFAULT_MAX_BODY_BYTES,
    ): TextResponse = executeCancellable(request, timeoutSeconds) { response ->
        val bodyText = readBoundedBody(response, maxBytes)
        TextResponse(
            code = response.code,
            body = bodyText,
            finalUrl = response.request.url.toString(),
            retryAfterSec = response.header("Retry-After")?.trim()?.toLongOrNull(),
            isSuccessful = response.isSuccessful,
        )
    }

    private fun readBoundedBody(response: Response, maxBytes: Long): String {
        val body = response.body ?: return ""
        val declared = body.contentLength()
        if (declared > maxBytes) {
            throw IOException("Response body too large ($declared bytes > $maxBytes)")
        }
        val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
        return body.byteStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            val out = ByteArrayOutputStream()
            var totalRead = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                totalRead += count
                if (totalRead > maxBytes) {
                    throw IOException("Response body exceeded limit of $maxBytes bytes")
                }
                out.write(buffer, 0, count)
            }
            String(out.toByteArray(), charset)
        }
    }
}

/**
 * Variante de `runCatching` segura para corrutinas: propaga [CancellationException] sin tragarla.
 */
inline fun <R> runSuspendCatching(block: () -> R): Result<R> = try {
    Result.success(block())
} catch (c: CancellationException) {
    throw c
} catch (t: Throwable) {
    Result.failure(t)
}
