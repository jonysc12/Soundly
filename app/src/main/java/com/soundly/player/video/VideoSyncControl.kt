package com.soundly.player.video

import kotlin.math.abs

/** Qué hacer con el vídeo en este instante para que case con lo que suena. */
internal sealed interface VideoCorrection {
    data class Speed(val value: Float) : VideoCorrection
    data object Jump : VideoCorrection
}

/**
 * El vídeo es mudo: cambiarle un poco la velocidad no se nota y evita el tirón
 * de un salto. Sólo se salta cuando alcanzarlo así tardaría demasiado.
 */
internal object VideoSyncControl {
    /** Por debajo de un fotograma y medio no hay nada que ver. */
    const val IN_SYNC_MS = 20L
    const val JUMP_MS = 700L

    /** En pausa no hay velocidad que valga: se coloca el fotograma. */
    const val PAUSED_JUMP_MS = 60L

    private const val CATCH_UP_MS = 600f
    private const val MIN_SPEED = 0.75f
    private const val MAX_SPEED = 1.3f
    private const val MAX_LEAD_MS = 1_500L

    /** [driftMs] positivo: el vídeo va adelantado. */
    fun correct(driftMs: Long): VideoCorrection = when {
        abs(driftMs) <= IN_SYNC_MS -> VideoCorrection.Speed(1f)
        abs(driftMs) <= JUMP_MS -> VideoCorrection.Speed((1f - driftMs / CATCH_UP_MS).coerceIn(MIN_SPEED, MAX_SPEED))
        else -> VideoCorrection.Jump
    }

    /** Cuánto adelantar el próximo salto, aprendido de dónde cayó el anterior. */
    fun learnLead(leadMs: Long, landedDriftMs: Long): Long = (leadMs - landedDriftMs).coerceIn(0L, MAX_LEAD_MS)
}
