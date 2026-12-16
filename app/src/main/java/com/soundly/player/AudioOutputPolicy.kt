package com.soundly.player

import com.soundly.data.repository.OutputPcmMode

/**
 * El flotante solo se abre en una salida externa que lo anuncia.
 * El altavoz se queda en 16 bits: varios mezcladores aceptan el track y
 * lo vuelven a cuantizar.
 */
internal object AudioOutputPolicy {
    fun shouldUseFloatOutput(
        requestedMode: OutputPcmMode,
        routeKind: AudioRouting.Kind,
        advertisesPcmFloat: Boolean,
    ): Boolean {
        if (requestedMode != OutputPcmMode.FLOAT_32) return false
        if (routeKind == AudioRouting.Kind.PHONE) return false
        return advertisesPcmFloat
    }
}
