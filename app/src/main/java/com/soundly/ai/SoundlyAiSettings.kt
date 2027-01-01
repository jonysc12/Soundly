package com.soundly.ai

import androidx.compose.runtime.Immutable

/**
 * Equilibrio entre artistas familiares del perfil del usuario y descubrimientos nuevos
 * cuando Elise construye sesiones o ajusta la cola.
 */
enum class AiDiscoveryBalance(val storageValue: String, val discoveryRatio: Float) {
    FAMILIAR("familiar", 0.20f),
    BALANCED("balanced", 0.45f),
    EXPLORE("explore", 0.80f);

    companion object {
        fun fromStorage(value: String?): AiDiscoveryBalance =
            entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: BALANCED
    }
}

/**
 * Configuración persistente de **Elise** (activo por defecto, consumo cero en reposo).
 */
@Immutable
data class SoundlyAiSettings(
    val enabled: Boolean = true,
    val showHomeChip: Boolean = true,
    val showSearchAssist: Boolean = true,
    val showDirectCard: Boolean = true,
    val useTasteProfile: Boolean = true,
    val autoCrossmixArc: Boolean = true,
    val voiceInputEnabled: Boolean = true,
    val discoveryBalance: AiDiscoveryBalance = AiDiscoveryBalance.BALANCED,
    /** Lo que se dijo en el chat: "me encanta Queen", "no me pongas reggaetón". */
    val loved: List<String> = emptyList(),
    val avoided: List<String> = emptyList(),
    /** Cómo pidió que se le llame; vacío si no lo ha dicho. */
    val userName: String = "",
    /** En el modo Dirigir, presenta cada tema de viva voz con [voiceName] (vacío: la primera de mujer que haya). */
    val speaks: Boolean = false,
    val voiceName: String = "",
)
