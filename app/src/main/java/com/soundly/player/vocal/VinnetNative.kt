package com.soundly.player.vocal

import java.nio.ByteBuffer

internal class VinnetNative private constructor() {
    companion object {
        val isLibraryLoaded: Boolean = runCatching {
            runCatching { System.loadLibrary("c++_shared") }
            runCatching { System.loadLibrary("MNN") }
            System.loadLibrary("vinnet")
            true
        }.getOrElse { error ->
            runCatching { android.util.Log.e("VinnetNative", "Could not load native vocal library", error) }
            false
        }

        fun isAvailable(): Boolean = isLibraryLoaded && runCatching { available() }.getOrDefault(false)

        @JvmStatic
        external fun available(): Boolean

        @JvmStatic
        external fun mdxCreate(
            path: String,
            threads: Int,
            nFft: Int,
            hop: Int,
            dimF: Int,
            dimT: Int,
            compensate: Float,
            outputsVocals: Boolean,
        ): Long

        @JvmStatic
        external fun mdxDestroy(handle: Long)

        @JvmStatic
        external fun mdxChunkSize(handle: Long): Int

        @JvmStatic
        external fun mdxXnnpackActive(handle: Long): Boolean

        @JvmStatic
        external fun mdxPinWorkerThread()

        @JvmStatic
        external fun mdxSetDimT(handle: Long, newDimT: Int): Boolean

        @JvmStatic
        external fun mdxCalibrateBias(handle: Long, biasPath: String?, allowRun: Boolean): Boolean

        @JvmStatic
        external fun mdxProcessChunk(
            handle: Long,
            mixBuffer: ByteBuffer,
            outBuffer: ByteBuffer,
            frames: Int,
            deepClean: Boolean,
            preserveBassAir: Boolean,
        ): Boolean

        @JvmStatic
        external fun resamplerCreate(inRate: Int): Long

        @JvmStatic
        external fun resamplerDestroy(handle: Long)

        @JvmStatic
        external fun resamplerReset(handle: Long, inRate: Int)

        @JvmStatic
        external fun resamplerProcessI16(
            handle: Long,
            inBuffer: ByteBuffer,
            inOffset: Int,
            inFrames: Int,
            inChannels: Int,
            outBuffer: ByteBuffer,
            outCapacityFrames: Int,
        ): Int

        @JvmStatic
        external fun mixerCreate(): Long

        @JvmStatic
        external fun mixerDestroy(handle: Long)

        @JvmStatic
        external fun mixerReset(handle: Long)

        @JvmStatic
        external fun mixerMix(
            handle: Long,
            buffer: ByteBuffer,
            offset: Int,
            length: Int,
            sampleRate: Int,
            channels: Int,
            floatPcm: Boolean,
            nominalStart44k: Double,
            instWindow: ByteBuffer?,
            instFrames: Int,
            windowStart44k: Long,
            targetGain: Float,
        )
    }
}
