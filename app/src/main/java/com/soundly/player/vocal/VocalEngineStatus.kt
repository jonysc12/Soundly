package com.soundly.player.vocal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VocalThermalState {
    COOL,
    WARM,
    THROTTLED,
}

data class VocalEngineTelemetry(
    val activeModel: VocalModelId? = null,
    val lastChunkMs: Long = 0L,
    val speedFactor: Float = 0f,
    val fromDiskCache: Boolean = false,
    val deepCleanActive: Boolean = false,
    val thermalState: VocalThermalState = VocalThermalState.COOL,
    val engineActive: Boolean = false,
)

/**
 * Lightweight live telemetry published by [MdxLookaheadWorker] for the Vocal Studio screen.
 */
object VocalEngineStatus {
    private val _telemetry = MutableStateFlow(VocalEngineTelemetry())
    val telemetry: StateFlow<VocalEngineTelemetry> = _telemetry.asStateFlow()

    internal fun update(transform: (VocalEngineTelemetry) -> VocalEngineTelemetry) {
        _telemetry.value = transform(_telemetry.value)
    }

    internal fun markIdle() {
        _telemetry.value = _telemetry.value.copy(
            engineActive = false,
            fromDiskCache = false,
        )
    }
}
