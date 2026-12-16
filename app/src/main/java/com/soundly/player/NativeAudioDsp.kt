package com.soundly.player

internal object NativeAudioDsp {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("soundly_audio_dsp")
            true
        } catch (error: UnsatisfiedLinkError) {
            android.util.Log.e("SoundlyAudioDsp", "Could not load the native audio processor", error)
            false
        }
    }
}
