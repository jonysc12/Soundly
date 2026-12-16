package com.soundly.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Lo que el reproductor acaba de entregar, para que la pantalla no lo adivine. */
data class AudioOutputSnapshot(
    val deviceId: Int? = null,
    val deviceName: String = "",
    val kind: AudioRouting.Kind = AudioRouting.Kind.PHONE,
    val sampleRateHz: Int? = null,
    val floatActive: Boolean = false,
    val isUsb: Boolean = false,
    val mimeType: String? = null,
    val inputSampleRateHz: Int? = null,
    val channelCount: Int? = null,
    val bitrateBps: Int? = null,
    val decoderName: String? = null,
    val normalizationOn: Boolean = false,
    val equalizerOn: Boolean = false,
    val monoOn: Boolean = false,
    val crossfadeOn: Boolean = false,
    val automixOn: Boolean = false,
    val vocalStudioOn: Boolean = false,
    val pureDirectOn: Boolean = false,
    val advertisedEncodings: List<Int> = emptyList(),
    val advertisedSampleRates: List<Int> = emptyList(),
    val maxChannels: Int? = null,
)

object AudioOutputStatus {
    private val _current = MutableStateFlow(AudioOutputSnapshot())
    val current: StateFlow<AudioOutputSnapshot> = _current.asStateFlow()

    fun publish(snapshot: AudioOutputSnapshot) {
        _current.value = snapshot
    }

    /** La tasa y el formato que el sink abrió de verdad, sin pisar el dispositivo. */
    fun updateFormat(sampleRateHz: Int, floatActive: Boolean) {
        val current = _current.value
        _current.value = current.copy(
            sampleRateHz = sampleRateHz.takeIf { it > 0 } ?: current.sampleRateHz,
            floatActive = floatActive,
        )
    }

    fun updateTrack(mimeType: String?, sampleRateHz: Int, channels: Int, bitrateBps: Int) {
        val current = _current.value
        _current.value = current.copy(
            mimeType = mimeType ?: current.mimeType,
            inputSampleRateHz = sampleRateHz.takeIf { it > 0 } ?: current.inputSampleRateHz,
            channelCount = channels.takeIf { it > 0 } ?: current.channelCount,
            bitrateBps = bitrateBps.takeIf { it > 0 } ?: current.bitrateBps,
        )
    }

    fun updateDecoder(name: String) {
        if (name.isBlank()) return
        _current.value = _current.value.copy(decoderName = name)
    }

    fun updateProcessing(
        normalizationOn: Boolean,
        equalizerOn: Boolean,
        monoOn: Boolean,
        crossfadeOn: Boolean,
        automixOn: Boolean,
        vocalStudioOn: Boolean = false,
        pureDirectOn: Boolean = false,
    ) {
        _current.value = _current.value.copy(
            normalizationOn = normalizationOn,
            equalizerOn = equalizerOn,
            monoOn = monoOn,
            crossfadeOn = crossfadeOn,
            automixOn = automixOn,
            vocalStudioOn = vocalStudioOn,
            pureDirectOn = pureDirectOn,
        )
    }

    fun formatSampleRate(hz: Int): String {
        val khz = hz / 1000.0
        return if (hz % 1000 == 0) {
            "${hz / 1000} kHz"
        } else {
            String.format(Locale.getDefault(), "%.1f kHz", khz)
        }
    }
}
