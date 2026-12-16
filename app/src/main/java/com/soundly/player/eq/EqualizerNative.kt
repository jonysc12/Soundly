package com.soundly.player.eq

import java.nio.ByteBuffer

internal class EqualizerNative private constructor() {
    companion object {
        const val RENDERED = 1
        const val BYPASS = 2

        @JvmStatic
        external fun create(sampleRate: Int, channels: Int, frequencies: FloatArray, kinds: IntArray): Long

        @JvmStatic
        external fun destroy(handle: Long)

        @JvmStatic
        external fun setTuning(
            handle: Long,
            gains: FloatArray,
            qs: FloatArray,
            preampDb: Float,
            width: Float,
            balance: Float,
            limiter: Boolean,
            reset: Boolean,
        ): Boolean

        @JvmStatic
        external fun process(
            handle: Long,
            input: ByteBuffer,
            inputOffset: Int,
            output: ByteBuffer,
            outputOffset: Int,
            frames: Int,
            channels: Int,
            floatPcm: Boolean,
        ): Int
    }
}
