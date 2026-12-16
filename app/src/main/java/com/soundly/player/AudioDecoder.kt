package com.soundly.player

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Looper
import android.util.Log
import androidx.media3.common.C
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodificador de audio on-device de alto rendimiento usando MediaExtractor y MediaCodec.
 * Permite decodificar segmentos específicos (ej. primeros 25s o últimos 30s) en PCM Float
 * sin cargar la pista completa en memoria.
 *
 * Diseñado para ejecutarse estrictamente en hilos de fondo para no bloquear la interfaz de usuario.
 */
object AudioDecoder {

    private const val TAG = "AudioDecoder"
    private const val TIMEOUT_US = 5000L
    private const val CHUNK_FRAMES = 16_384

    data class DecodedPcm(
        val monoSamples: FloatArray,
        val sampleRate: Int,
        val channelCount: Int,
        val durationSeconds: Double
    )

    /**
     * Decodifica un segmento de audio desde [pathOrUri] a PCM flotante mono.
     *
     * @param context Contexto de Android para resolver URIs de MediaStore.
     * @param pathOrUri Ruta de archivo local o URI de streaming directo.
     * @param startSeconds Segundo de inicio donde comenzar a decodificar.
     * @param maxDurationSeconds Cantidad máxima de segundos a decodificar (ej. 25s para transiciones).
     */
    fun decodeSegment(
        context: Context,
        pathOrUri: String,
        startSeconds: Double = 0.0,
        maxDurationSeconds: Double = 25.0
    ): DecodedPcm? {
        // Protección crítica: nunca ejecutar decodificación en el hilo principal
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Log.w(TAG, "decodeSegment fue llamado en el hilo principal; abortado para evitar lag de UI.")
            return null
        }
        if (maxDurationSeconds <= 0.0) return null

        // Si es una URL de página web (ej. YouTube watch), no es un archivo de audio directo
        if (pathOrUri.contains("youtube.com/watch") || pathOrUri.contains("youtu.be/")) {
            return null
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        return try {
            val uri = Uri.parse(pathOrUri)
            if (uri.scheme == "content") {
                extractor.setDataSource(context, uri, null)
            } else if (pathOrUri.startsWith("http://") || pathOrUri.startsWith("https://")) {
                extractor.setDataSource(pathOrUri)
            } else {
                val file = File(pathOrUri)
                if (file.exists()) {
                    extractor.setDataSource(file.absolutePath)
                } else {
                    extractor.setDataSource(context, uri, null)
                }
            }

            var audioTrackIndex = -1
            var format: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val trackFormat = extractor.getTrackFormat(i)
                val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = trackFormat
                    break
                }
            }

            if (audioTrackIndex < 0 || format == null) {
                return null
            }

            extractor.selectTrack(audioTrackIndex)

            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                44100
            }

            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                2
            }

            if (sampleRate <= 0 || channels <= 0) {
                return null
            }

            var pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }

            if (startSeconds > 0.0) {
                val seekUs = (startSeconds * 1_000_000.0).toLong()
                extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            var maxMonoFrames = (sampleRate * maxDurationSeconds).toLong().coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
            if (maxMonoFrames <= 0) return null

            // Chunks primitivos de FloatArray para evitar autoboxing (~2.2M Float) y spikes de realocación
            val chunks = ArrayList<FloatArray>()
            var currentChunk = FloatArray(CHUNK_FRAMES.coerceAtMost(maxMonoFrames))
            var chunkOffset = 0
            var totalMonoFrames = 0

            val bufferInfo = MediaCodec.BufferInfo()
            var sawInputEOS = false
            var sawOutputEOS = false
            var unsupportedEncoding = false

            while (!sawOutputEOS && totalMonoFrames < maxMonoFrames && !unsupportedEncoding) {
                if (!sawInputEOS) {
                    val inputIndex = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        if (inputBuffer != null) {
                            val sampleSize = extractor.readSampleData(inputBuffer, 0)
                            if (sampleSize < 0) {
                                sawInputEOS = true
                                codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            } else {
                                val presentationTimeUs = extractor.sampleTime
                                codec.queueInputBuffer(inputIndex, 0, sampleSize, presentationTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outputIndex = codec.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(1)
                            maxMonoFrames = (sampleRate * maxDurationSeconds).toLong()
                                .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                        pcmEncoding = if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        } else {
                            AudioFormat.ENCODING_PCM_16BIT
                        }
                        if (bytesPerSample(pcmEncoding) <= 0) {
                            Log.w(TAG, "Formato PCM decodificado no soportado: $pcmEncoding")
                            unsupportedEncoding = true
                        }
                    }

                    outputIndex >= 0 -> {
                        val outputBuffer = codec.getOutputBuffer(outputIndex)
                        if (outputBuffer != null && bufferInfo.size > 0) {
                            val bytesPerSample = bytesPerSample(pcmEncoding)
                            if (bytesPerSample <= 0) {
                                Log.w(TAG, "Formato PCM decodificado no soportado: $pcmEncoding")
                                unsupportedEncoding = true
                            } else {
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                outputBuffer.order(ByteOrder.LITTLE_ENDIAN)

                                val frameBytes = bytesPerSample * channels
                                val invChannels = 1.0f / channels.toFloat()
                                while (outputBuffer.remaining() >= frameBytes && totalMonoFrames < maxMonoFrames) {
                                    var monoSample: Float
                                    if (channels == 1) {
                                        monoSample = readSample(outputBuffer, pcmEncoding)
                                    } else {
                                        var sum = 0f
                                        for (c in 0 until channels) {
                                            sum += readSample(outputBuffer, pcmEncoding)
                                        }
                                        monoSample = sum * invChannels
                                    }
                                    if (chunkOffset == currentChunk.size) {
                                        chunks.add(currentChunk)
                                        val remaining = (maxMonoFrames - totalMonoFrames).coerceAtLeast(1)
                                        currentChunk = FloatArray(CHUNK_FRAMES.coerceAtMost(remaining))
                                        chunkOffset = 0
                                    }
                                    currentChunk[chunkOffset++] = monoSample
                                    totalMonoFrames++
                                }
                            }
                        }

                        codec.releaseOutputBuffer(outputIndex, false)

                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEOS = true
                        }
                    }
                }
            }

            if (unsupportedEncoding || totalMonoFrames == 0) return null

            val monoArray = FloatArray(totalMonoFrames)
            var dstOffset = 0
            for (chunk in chunks) {
                chunk.copyInto(monoArray, destinationOffset = dstOffset)
                dstOffset += chunk.size
            }
            if (chunkOffset > 0) {
                currentChunk.copyInto(monoArray, destinationOffset = dstOffset, startIndex = 0, endIndex = chunkOffset)
            }
            chunks.clear()

            val durationSeconds = monoArray.size.toDouble() / sampleRate.toDouble()
            DecodedPcm(
                monoSamples = monoArray,
                sampleRate = sampleRate,
                channelCount = channels,
                durationSeconds = durationSeconds
            )
        } catch (e: Exception) {
            Log.d(TAG, "Audio no decodificable por extractor ($pathOrUri): ${e.message}")
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun bytesPerSample(encoding: Int): Int = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    private fun readSample(buffer: ByteBuffer, encoding: Int): Float = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> ((buffer.get().toInt() and 0xFF) - 128) / 128.0f
        AudioFormat.ENCODING_PCM_16BIT -> buffer.short / 32768.0f
        C.ENCODING_PCM_24BIT -> {
            val b0 = buffer.get().toInt() and 0xFF
            val b1 = buffer.get().toInt() and 0xFF
            val b2 = buffer.get().toInt() and 0xFF
            var value = b0 or (b1 shl 8) or (b2 shl 16)
            if (value and 0x800000 != 0) value = value or -0x1000000
            value / 8388608.0f
        }
        C.ENCODING_PCM_32BIT -> buffer.int / 2147483648.0f
        AudioFormat.ENCODING_PCM_FLOAT -> {
            val sample = buffer.float
            if (sample.isFinite()) sample else 0.0f
        }
        else -> 0.0f
    }
}
