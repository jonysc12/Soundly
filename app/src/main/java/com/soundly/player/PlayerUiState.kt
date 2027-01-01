package com.soundly.player

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.soundly.data.model.Song
import com.soundly.player.crossmix.CrossmixPreview
import com.soundly.player.crossmix.CrossmixStyle

@Immutable
data class PlaybackChromeState(
    val currentSongId: Long? = null,
    val title: String = "",
    val artist: String = "",
    val artworkUri: Uri? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val isBuffering: Boolean = false,
    val hasTrack: Boolean = false,
    val hasOverlayContent: Boolean = false,
    val pausedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
)

@Immutable
data class PlaybackProgressState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val fraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class NowPlayingKey(
    val currentSongId: Long? = null,
    val isPlaying: Boolean = false,
)

@Immutable
data class PlayerUiState(
    val currentSongId: Long? = null,
    val currentSongIndex: Int = -1,
    val title: String = "",
    val artist: String = "",
    val artworkUri: Uri? = null,
    val isCurrentSongFavorite: Boolean = false,
    val lyrics: LyricsUiState = LyricsUiState(),
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** Hay una mezcla en curso (crossfade o Mezcla automática). */
    val isMixing: Boolean = false,
    /** Estilo DSP actualmente en curso durante una mezcla activa (null en Auto/Manual o reposo). */
    val activeMixStyle: CrossmixStyle? = null,
    /** Progreso normalizado (0..1) de la transición en curso para el playhead vivo del Studio. */
    val crossmixProgress: Float = 0f,
    /** Estilo que se está audicionando en vivo desde la Galería de estilos. */
    val auditioningStyle: CrossmixStyle? = null,
    /** Estado actual del planificador/motor Automix (ej. "Silk blend a las 2:45 · 120 BPM"). */
    val crossmixStatus: String = "",
    val crossmixPreview: CrossmixPreview? = null,
    val isLoading: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val canSkipNext: Boolean = false,
    val nextSongTitle: String? = null,
    val canSkipPrevious: Boolean = false,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: Int = androidx.media3.common.Player.REPEAT_MODE_OFF,
    /** Fin del temporizador en `SystemClock.elapsedRealtime()`; `null` si no hay ninguno activo. */
    val sleepTimerEndsAtMs: Long? = null,
    val sleepTimerDurationMs: Long = 0L,
    val artistInfo: ArtistUiState = ArtistUiState(),
    val artistsInfo: List<ArtistUiState> = emptyList(),
    val queue: List<Song> = emptyList(),
    /** Nivel de cada renglón de [queue]; ver [QueueTier]. */
    val queueTiers: List<QueueTier> = emptyList(),
    /** Origen legible de la cola actual (ej. nombre de álbum, playlist o emisora) para "Siguiente de …". */
    val queueSourceTitle: String? = null,
    /** Si está activo el encadenado automático de temas similares (Autoplay). */
    val autoplayEnabled: Boolean = true,
    /** Indica si hay un cambio reciente de cola (quitar / vaciar) que se puede deshacer. */
    val canUndoQueueChange: Boolean = false,
    val isCasting: Boolean = false,
    val castDeviceName: String? = null,
    val isCastVideoEnabled: Boolean = true,
    val isCastingVideo: Boolean = false,
    val currentBackgroundColor: Int = 0xFF121212.toInt(),
    val artworkBitmap: Bitmap? = null,
    val backgroundGradientSquare: Bitmap? = null,
    val backgroundGradientWide: Bitmap? = null,
    val queueArtworks: Map<Long, Bitmap> = emptyMap(),
    /** Real-time neural vocal level (`0f` = vocals removed, `1f` = original untouched). */
    val vocalLevel: Float = 1f,
    /** True briefly while the ONNX vocal engine separates the active window around playhead. */
    val isVocalProcessing: Boolean = false,
    val vocalModelAvailable: Boolean = false,
)

/** Esta instantánea con la posición y duración que están sonando ahora mismo. */
internal fun PlayerUiState.withLiveProgress(progress: PlaybackProgressState): PlayerUiState =
    if (positionMs == progress.positionMs && durationMs == progress.durationMs) {
        this
    } else {
        copy(positionMs = progress.positionMs, durationMs = progress.durationMs)
    }

/**
 * Aplica [transform] sobre el último estado publicado combinado con el progreso en vivo.
 * Devuelve `null` si no hay nada nuevo que publicar.
 */
internal inline fun reduceLiveUiState(
    published: PlayerUiState,
    progress: PlaybackProgressState,
    transform: (PlayerUiState) -> PlayerUiState,
): PlayerUiState? {
    val live = published.withLiveProgress(progress)
    val next = transform(live)
    return next.takeIf { it !== live && it != published }
}

@Immutable
data class LyricsUiState(
    val syncedLines: List<LyricLine> = emptyList(),
    val plainText: String? = null,
    val track: KaraokeTrack? = null,
    val structuredLines: List<StructuredLyricLine> = emptyList(),
    val timingMode: LyricsTimingMode = LyricsTimingMode.NONE,
    val format: LyricsFormat = LyricsFormat.UNKNOWN,
    val rawContent: String? = null,
    val isLoading: Boolean = false,
    val retrievalMethod: LyricsRetrievalMethod = LyricsRetrievalMethod.API,
    val provider: String? = null
) {
    val isEmpty: Boolean get() = syncedLines.isEmpty() && plainText.isNullOrBlank() && track == null
}

@Immutable
data class LyricLine(
    val timestampMs: Long? = null,
    val text: String,
    val translation: String? = null,
    val secondaryTexts: List<String> = emptyList(),
    val speaker: String? = null,
    val lane: LyricLane = LyricLane.CENTER
)

@Immutable
data class StructuredLyricLine(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val words: List<TimedWord> = emptyList(),
    val translation: String? = null,
    val secondaryLines: List<LyricVariant> = emptyList(),
    val speaker: String? = null,
    val lane: LyricLane = LyricLane.CENTER
)

@Immutable
data class TimedWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    /**
     * Las sílabas de esta palabra con su propio tiempo, cuando la fuente lo
     * traía (TTML de Apple, ELRC enriquecido). Vacío = la palabra es la
     * unidad más fina que se conoce y el barrido interpola sobre ella.
     */
    val syllables: List<TimedSyllable> = emptyList()
)

/** Un tramo de [TimedWord] con tiempos propios: caracteres [startChar] hasta [endChar] de la palabra. */
@Immutable
data class TimedSyllable(
    val startMs: Long,
    val endMs: Long,
    val startChar: Int,
    val endChar: Int,
)

@Immutable
data class LyricVariant(
    val text: String,
    val words: List<TimedWord> = emptyList()
)

enum class LyricsTimingMode {
    NONE, LINE, WORD, GENERATED_WORD
}

enum class LyricsFormat {
    LRC, ELRC, LRC_MULTI_PERSON, ELRC_MULTI_PERSON, TTML, PLAIN, OTHER, UNKNOWN
}

enum class LyricLane {
    LEFT, CENTER, RIGHT, DUET, BACKGROUND
}

@Immutable
data class ArtistUiState(
    val name: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val isLoading: Boolean = false,
    val error: String? = null
)

@Immutable
data class KaraokeTrack(
    val lines: List<KaraokeLine> = emptyList()
)

@Immutable
data class KaraokeLine(
    val text: String,
    val translation: String? = null,
    val secondaryTexts: List<String> = emptyList(),
    val startMs: Long,
    val endMs: Long,
    val syllables: List<KaraokeSyllable> = emptyList(),
    val speaker: String? = null,
    val lane: LyricLane = LyricLane.CENTER
)

@Immutable
data class KaraokeSyllable(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

enum class LyricsRetrievalMethod {
    EMBEDDED_AUDIO, SEPARATE_FILE, API, CACHE
}
