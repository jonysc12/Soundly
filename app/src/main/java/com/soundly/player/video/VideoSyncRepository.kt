package com.soundly.player.video

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.soundly.player.crossmix.StreamPcmDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.min

/** Compara una canción con su videoclip una sola vez y recuerda el resultado. */
@UnstableApi
internal class VideoSyncRepository(
    context: Context,
    private val dataSourceFactory: () -> DataSource.Factory,
) {
    private sealed interface Answer {
        data class Same(val map: VideoSyncMap) : Answer
        data object Different : Answer
    }

    private class Work(val job: Deferred<Answer?>) {
        var waiting = 0
    }

    private val cacheDir = File(context.cacheDir, "video-sync-v1").also { dir ->
        dir.mkdirs()
        // Lo que dejara a medias un cierre de la app.
        dir.listFiles { file -> file.name.endsWith(AUDIO_SUFFIX) }?.forEach { it.delete() }
    }
    private val known = HashMap<String, Answer>()
    private val inFlight = HashMap<String, Work>()

    /** De una en una: pasar canciones deprisa no debe poner al teléfono a decodificarlas todas. */
    private val oneAtATime = Mutex()
    private val dispatcher = Executors.newFixedThreadPool(PARTS * 2) { runnable ->
        Thread(runnable, "video-sync").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true }
    }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** Null: no es la misma grabación, o no se pudo comparar. */
    suspend fun mapFor(song: MediaItem, videoId: String, videoAudioUrl: suspend () -> String?): VideoSyncMap? {
        val key = "${song.mediaId}|$videoId"
        val work = synchronized(inFlight) {
            known[key]?.let { return it.map }
            inFlight.getOrPut(key) { Work(scope.async { answer(key, song, videoId, videoAudioUrl) }) }
                .also { it.waiting++ }
        }
        return try {
            work.job.await()?.map
        } finally {
            synchronized(inFlight) { work.waiting-- }
        }
    }

    private val Answer.map: VideoSyncMap? get() = (this as? Answer.Same)?.map

    private suspend fun answer(
        key: String,
        song: MediaItem,
        videoId: String,
        videoAudioUrl: suspend () -> String?,
    ): Answer? = try {
        val answer = read(key) ?: oneAtATime.withLock {
            if (isAbandoned(key)) return null
            withTimeout(TIME_LIMIT_MS) { compare(song, videoId, videoAudioUrl) }?.also { write(key, it) }
        }
        answer?.also { synchronized(inFlight) { known[key] = it } }
    } catch (error: Exception) {
        // Sin red o sin tiempo: no dice nada de la canción, así que no se recuerda.
        if (error is CancellationException && error !is TimeoutCancellationException) throw error
        Log.w(TAG, "$videoId sin comparar: ${error.message ?: error.javaClass.simpleName}")
        null
    } finally {
        val self = currentCoroutineContext()[Job]
        synchronized(inFlight) { if (inFlight[key]?.job === self) inFlight.remove(key) }
    }

    /** Mientras hacía cola se pasó de canción. Se quita aquí mismo para que quien vuelva empiece de nuevo. */
    private fun isAbandoned(key: String): Boolean = synchronized(inFlight) {
        val abandoned = (inFlight[key]?.waiting ?: 0) == 0
        if (abandoned) inFlight.remove(key)
        abandoned
    }

    private suspend fun compare(song: MediaItem, videoId: String, videoAudioUrl: suspend () -> String?): Answer? {
        val startedAt = SystemClock.elapsedRealtime()
        val source = song.localConfiguration ?: return null
        val videoUrl = videoAudioUrl() ?: return null
        val (songPrint, videoPrint) = coroutineScope {
            val ofSong = async(dispatcher) { fingerprint(source.uri, source.customCacheKey.orEmpty()) }
            val ofVideo = async(dispatcher) { fingerprint(Uri.parse(videoUrl), "video-sync:$videoId") }
            ofSong.await() to ofVideo.await()
        }
        val decodedAt = SystemClock.elapsedRealtime()
        val result = VideoAudioAligner.align(songPrint, videoPrint)
        Log.i(
            TAG,
            "$videoId: canción ${songPrint.seconds} s, vídeo ${videoPrint.seconds} s, " +
                "audio ${decodedAt - startedAt} ms, comparar ${SystemClock.elapsedRealtime() - decodedAt} ms, " +
                "cobertura ${(result.coverage * 100).toInt()} %, parecido ${"%.2f".format(result.score)}, " +
                if (result is VideoAudioAligner.Result.Match) "${result.map}" else "otra grabación",
        )
        return when (result) {
            is VideoAudioAligner.Result.Match -> Answer.Same(result.map)
            is VideoAudioAligner.Result.Mismatch -> Answer.Different
        }
    }

    private val AudioFingerprint.seconds: Int get() = (timeMs(frames.toDouble()) / 1_000).toInt()

    private suspend fun fingerprint(uri: Uri, cacheKey: String): AudioFingerprint {
        val audio = File.createTempFile("audio", AUDIO_SUFFIX, cacheDir)
        return try {
            download(uri, cacheKey, audio)
            fingerprint(audio)
        } finally {
            audio.delete()
        }
    }

    /**
     * Por partes y a la vez: un decodificador se pasa casi todo el tiempo esperando a cada cuadro,
     * y una canción entera con uno solo lleva más de veinte segundos.
     */
    private suspend fun fingerprint(audio: File): AudioFingerprint = coroutineScope {
        val lengthMs = min(StreamPcmDecoder.splittableDurationUs(audio), MAX_AUDIO_US) / 1_000.0
        val count = ceil(lengthMs / SHORTEST_PART_MS).toInt().coerceIn(1, PARTS)
        val partFrames = ceil(lengthMs / count / AudioFingerprint.HOP_MS).toInt()
        val parts = List(count) { index ->
            async {
                val isLast = index == count - 1
                val printer = AudioFingerprinter(firstFrame = index * partFrames)
                val untilUs = if (isLast) MAX_AUDIO_US else printer.untilUs(partFrames)
                val outcome = StreamPcmDecoder.decode(audio, printer.fromUs, untilUs, printer::feed)
                if (isLast) requireWhole(outcome)
                printer
            }
        }.awaitAll()
        AudioFingerprinter.join(parts) ?: error("audio vacío")
    }

    /** Un audio a medias casaría a medias: peor que no saberlo. */
    private fun requireWhole(outcome: StreamPcmDecoder.Outcome) {
        val whole = outcome.reachedEnd &&
            (outcome.durationUs <= 0L || outcome.lastPresentationUs >= outcome.durationUs - MISSING_TAIL_US)
        if (!whole && outcome.lastPresentationUs < MAX_AUDIO_US - MISSING_TAIL_US) {
            error("el audio se cortó en ${outcome.lastPresentationUs / 1_000_000} s")
        }
    }

    private suspend fun download(uri: Uri, cacheKey: String, target: File) {
        val source = dataSourceFactory().createDataSource()
        val spec = DataSpec.Builder().setUri(uri).apply { if (cacheKey.isNotBlank()) setKey(cacheKey) }.build()
        try {
            source.open(spec)
            target.outputStream().use { out ->
                val buffer = ByteArray(64 * 1_024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer, 0, buffer.size)
                    if (read == C.RESULT_END_OF_INPUT) break
                    total += read
                    if (total > MAX_AUDIO_BYTES) error("el audio pesa demasiado")
                    out.write(buffer, 0, read)
                }
            }
        } finally {
            runCatching { source.close() }
        }
    }

    private fun read(key: String): Answer? = runCatching {
        val lines = file(key).takeIf { it.exists() }?.readLines() ?: return null
        if (lines.single() == DIFFERENT) return Answer.Different
        val segments = lines.single().split(' ').map { segment ->
            val (start, offset) = segment.split(':').map(String::toLong)
            VideoSyncSegment(start, offset)
        }
        Answer.Same(VideoSyncMap(segments))
    }.getOrNull()

    private fun write(key: String, answer: Answer) {
        runCatching {
            val target = file(key)
            val temp = File(cacheDir, target.name + ".tmp")
            temp.writeText(
                when (answer) {
                    is Answer.Same -> answer.map.segments.joinToString(" ") { "${it.songStartMs}:${it.offsetMs}" }
                    Answer.Different -> DIFFERENT
                },
            )
            temp.renameTo(target)
        }
    }

    private fun file(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return File(cacheDir, digest.joinToString("") { "%02x".format(it) })
    }

    private companion object {
        const val TAG = "VideoSync"
        const val DIFFERENT = "different"
        const val TIME_LIMIT_MS = 90_000L
        const val PARTS = 4
        const val SHORTEST_PART_MS = 20_000.0
        const val MAX_AUDIO_US = 15 * 60_000_000L
        const val MAX_AUDIO_BYTES = 300L * 1_024 * 1_024
        const val AUDIO_SUFFIX = ".audio"
        const val MISSING_TAIL_US = 5_000_000L
    }
}
