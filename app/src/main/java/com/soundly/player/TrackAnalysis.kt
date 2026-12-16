package com.soundly.player

/**
 * Representa los resultados del análisis musical on-device (BPM, downbeats, perfil vocal).
 * Utilizado por AutoMixPlanner y PlaybackManager para transiciones inteligentes estilo BitChord.
 */
data class TrackAnalysis(
    val bpm: TrackAnalyzer.BpmEstimate,
    val downbeats: TrackAnalyzer.DownbeatStructure,
    val vocalProbability: Float,
    val estimatedGainReduction: Float = 0f,
    val leadingSilenceEndMs: Long = 0L,
    val trailingSilenceStartMs: Long = 0L,
) {
    val isUsable: Boolean get() = bpm.bpm > 0f
}
