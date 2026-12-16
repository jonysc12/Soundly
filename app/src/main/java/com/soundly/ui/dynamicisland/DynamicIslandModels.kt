package com.soundly.ui.dynamicisland

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable

/**
 * Niveles reales del pipeline de renderizado escalonado (100 % Mochi 0.4.1):
 * Nivel 1: Mochi (Vidrio líquido AGSL) -> Nivel 2: Mochi (Vidrio esmerilado) -> Nivel 3: Sólido.
 */
enum class IslandRenderTier {
    MOCHI_LIQUID_GLASS,
    MOCHI_FROSTED_GLASS,
    SOLID,
}

/**
 * Preferencia de motor de renderizado elegida por el usuario (o selección automática según hardware).
 */
enum class DynamicIslandRenderMode {
    AUTO,
    MOCHI,
    FROSTED,
    SOLID,
}

/**
 * Estilos visuales seleccionables para la Isla Dinámica.
 */
enum class DynamicIslandStyle {
    LIQUID_GLASS,
    OBSIDIAN_OLED,
    ADAPTIVE_CHROMA,
    FROSTED_MINIMAL,
}

/**
 * Curvas físicas de expansión / contracción (inspiradas en las físicas líquidas de iOS).
 */
enum class DynamicIslandAnimation {
    LIQUID_ELASTIC,
    SILK_SMOOTH,
    JELLY_BOUNCE,
    SNAPPY_POP,
}

/**
 * Morfología actual de la Isla Dinámica.
 */
enum class DynamicIslandMode {
    /** Píldora minimalista en reposo abrazando el recorte de cámara. */
    IDLE,
    /** Cápsula dinámica activa con carátula/icono a la izquierda y ondas/progreso a la derecha. */
    COMPACT_ACTIVE,
    /** Tarjeta cuadrada (squircle) expandida con controles interactivos completos. */
    EXPANDED,
}

/**
 * Tipo de tarea secundaria activa que puede reflejarse en la isla.
 */
enum class DynamicIslandTaskKind {
    DOWNLOAD,
    IMPORT,
    AUTOMIX,
    VOCAL_PROCESSING,
    SLEEP_TIMER,
}

@Immutable
data class DynamicIslandTask(
    val kind: DynamicIslandTaskKind,
    val title: String,
    val subtitle: String = "",
    val progress: Float? = null,
)

/**
 * Preferencias persistidas en DataStore Preferences para la Isla Dinámica.
 */
@Immutable
data class DynamicIslandPreferences(
    val enabled: Boolean = false,
    val globalModeEnabled: Boolean = false,
    val style: DynamicIslandStyle = DynamicIslandStyle.LIQUID_GLASS,
    val renderMode: DynamicIslandRenderMode = DynamicIslandRenderMode.AUTO,
    val animation: DynamicIslandAnimation = DynamicIslandAnimation.LIQUID_ELASTIC,
    val offsetXdp: Float = 0f,
    val offsetYdp: Float = 0f,
    val scale: Float = 1.0f,
)

/**
 * Geometría real del recorte de cámara frontal (en dp respecto al origen físico de pantalla).
 */
@Immutable
data class CutoutMetrics(
    val hasTopCutout: Boolean = false,
    val isCenteredCutout: Boolean = false,
    val cutoutCenterXdp: Float = 0f,
    val cutoutCenterYdp: Float = 0f,
    val cutoutWidthDp: Float = 0f,
    val cutoutHeightDp: Float = 0f,
    val safeInsetTopDp: Float = 0f,
    val statusBarHeightDp: Float = 0f,
    val screenWidthDp: Float = 0f,
) {
    /** Ancho libre de la zona muerta central donde vive la lente para nunca tapar contenido. */
    val centerDeadZoneWidthDp: Float
        get() = if (hasTopCutout && isCenteredCutout) {
            (cutoutWidthDp + 10f).coerceIn(28f, 110f)
        } else {
            0f
        }

    /** Posición vertical base (en dp) desde el borde superior físico para centrar la cápsula con la cámara. */
    fun pillTopDp(pillHeightDp: Float): Float {
        return when {
            hasTopCutout && isCenteredCutout && cutoutCenterYdp > 0f -> {
                (cutoutCenterYdp - pillHeightDp / 2f).coerceAtLeast(4f)
            }
            statusBarHeightDp > 0f -> {
                ((statusBarHeightDp - pillHeightDp) / 2f).coerceAtLeast(6f)
            }
            else -> 10f
        }
    }

    /** Despeje interno superior dentro de la tarjeta expandida para que la lente no obstruya el contenido. */
    fun expandedTopClearanceDp(pillTopDp: Float): Float {
        if (!hasTopCutout || !isCenteredCutout) return 14f
        val lensBottom = cutoutCenterYdp + cutoutHeightDp / 2f
        val relativeBottom = (lensBottom - pillTopDp).coerceAtLeast(0f)
        return (relativeBottom + 8f).coerceIn(16f, 52f)
    }
}

/**
 * Estado único y reactivo que alimenta tanto el modo interno, el servicio de accesibilidad global
 * y la vista previa interactiva en Ajustes.
 */
@Immutable
data class DynamicIslandState(
    val hasTrack: Boolean = false,
    val songId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUri: Uri? = null,
    val artworkBitmap: Bitmap? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isLoading: Boolean = false,
    val isFavorite: Boolean = false,
    val canSkipNext: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val accentArgb: Int = 0xFF1C1C1E.toInt(),
    val isExpanded: Boolean = false,
    val activeTask: DynamicIslandTask? = null,
    val isAccessibilityServiceRunning: Boolean = false,
    val isAppForeground: Boolean = true,
    val preferences: DynamicIslandPreferences = DynamicIslandPreferences(),
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val mode: DynamicIslandMode
        get() = when {
            isExpanded -> DynamicIslandMode.EXPANDED
            hasTrack || activeTask != null -> DynamicIslandMode.COMPACT_ACTIVE
            else -> DynamicIslandMode.IDLE
        }

    val isActiveContent: Boolean
        get() = hasTrack || activeTask != null
}
