package com.soundly.player.crossmix

import com.soundly.player.NativeAudioDsp
import java.nio.ByteBuffer

internal class CrossmixNative private constructor() {
    companion object {
        val available: Boolean get() = NativeAudioDsp.available

        @JvmStatic
        external fun createRenderer(sampleRate: Int): Long

        @JvmStatic
        external fun resetRenderer(handle: Long)

        @JvmStatic
        external fun destroyRenderer(handle: Long)

        @JvmStatic
        external fun render(
            handle: Long,
            input: ByteBuffer,
            inputOffset: Int,
            output: ByteBuffer,
            outputOffset: Int,
            frames: Int,
            channels: Int,
            pcm: Int,
            controls: ByteBuffer,
            controlsLength: Int,
            mediaBeatMs: Double,
            musicalBeatMs: Double,
            targetDelayMs: Double,
            flags: Int,
        ): Double

        @JvmStatic
        external fun createAnalyzer(): Long

        @JvmStatic
        external fun destroyAnalyzer(handle: Long)

        @JvmStatic
        external fun feedAnalyzer(
            handle: Long,
            pcm: ByteBuffer,
            offset: Int,
            length: Int,
            channels: Int,
            sampleRate: Int,
            capture: Boolean,
        ): Int

        @JvmStatic
        external fun readAnalyzerPcm(handle: Long, samples: FloatArray)

        @JvmStatic
        external fun readAnalysis(handle: Long): FloatArray?

        @JvmStatic
        external fun analysisDuration(handle: Long): Long

    }
}
