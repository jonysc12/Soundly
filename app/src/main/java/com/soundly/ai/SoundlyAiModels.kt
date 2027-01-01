package com.soundly.ai

import androidx.compose.runtime.Immutable
import com.soundly.cloud.Song as CloudSong
import com.soundly.data.model.Song
import com.soundly.data.repository.MoodFilterKind

/** Forma de progresión energética deseada para la sesión musical (ideal para mezclar con Crossmix). */
enum class EnergyCurveKind(val storageValue: String) {
    AUTO("auto"),
    STEADY("steady"),
    BUILD_UP("build_up"),
    WORKOUT_ARC("workout_arc"),
    WIND_DOWN("wind_down");

    companion object {
        fun fromStorage(raw: String?): EnergyCurveKind =
            entries.firstOrNull {
                it.storageValue.equals(raw?.trim(), ignoreCase = true) ||
                    it.name.equals(raw?.trim(), ignoreCase = true)
            } ?: AUTO
    }
}

/** Motor que generó el plan de sesión o ajuste de cola. */
enum class AiEngineSource {
    GEMINI_NANO,
    SMART_LOCAL,
}

/** Estado en tiempo real del motor de Elise en este dispositivo. */
@Immutable
sealed interface AiEngineStatus {
    data object Checking : AiEngineStatus
    data object GeminiNanoReady : AiEngineStatus
    data object GeminiNanoDownloadable : AiEngineStatus
    data class GeminiNanoDownloading(val downloadedBytes: Long) : AiEngineStatus
    data class SmartLocalOnly(val reason: String? = null) : AiEngineStatus
}

/** Etapa individual dentro de una sesión musical con arco de energía. */
@Immutable
data class SessionPhase(
    val name: String,
    val mood: MoodFilterKind,
    val targetEnergy: Float,
    val minBpm: Int? = null,
    val maxBpm: Int? = null,
    val queries: List<String>,
    val trackCount: Int,
)

/** Qué audio admite la petición: canciones salvo que se pida otra cosa. */
enum class AudioScope {
    /** Solo canciones: nada de ruido, lluvia ni música funcional de relleno. */
    SONGS,

    /** Se pidió sin voz o lofi: vale lo instrumental, pero siguen fuera los sonidos. */
    INSTRUMENTAL,

    /** Se pidieron sonidos de forma explícita (lluvia, ruido blanco, meditación…). */
    SOUNDS,
}

/** Petición de guardar el resultado como playlist; [name] es nulo si no se dijo cómo llamarla. */
@Immutable
data class PlaylistRequest(val name: String? = null)

/** Plan estructurado producido por Elise antes de consultar catálogo online/offline. */
@Immutable
data class SessionArcPlan(
    val title: String,
    val subtitle: String,
    val curve: EnergyCurveKind,
    val phases: List<SessionPhase>,
    val excludedArtists: List<String> = emptyList(),
    val excludedKeywords: List<String> = emptyList(),
    val referenceArtists: List<String> = emptyList(),
    val instrumentalOnly: Boolean = false,
    val languageHint: String? = null,
    val discoveryRatio: Float = 0.45f,
    val enableCrossmix: Boolean = true,
    val engineSource: AiEngineSource = AiEngineSource.SMART_LOCAL,
    val originalPrompt: String = "",
    /** Falso cuando nadie pidió un ambiente: entonces mandan los gustos y no una búsqueda por palabras. */
    val moodRequested: Boolean = true,
    val audioScope: AudioScope = AudioScope.SONGS,
    val playlist: PlaylistRequest? = null,
    /** "Canciones de X": se quiere a ese artista, no algo parecido. */
    val strictReference: Boolean = false,
    /** Lo pedido que no es ambiente, género ni artista conocido (una época, una película, un nombre). */
    val topic: String? = null,
    val excludedGenres: List<String> = emptyList(),
    /** Artistas que propone el modelo del teléfono como afines a la petición. */
    val suggestedArtists: List<String> = emptyList(),
) {
    /** Nada concreto que buscar: la sesión sale entera de lo que le gusta a la persona. */
    val isTasteOnly: Boolean
        get() = !moodRequested && topic == null && referenceArtists.isEmpty() && phases.all { it.queries.isEmpty() }

    val totalPlannedTracks: Int
        get() = phases.sumOf { it.trackCount }.coerceAtLeast(1)

    /** El mismo plan con [count] canciones; si son pocas no hay arco que repartir y queda una sola fase. */
    fun withTrackCount(count: Int): SessionArcPlan {
        if (count == totalPlannedTracks) return this
        if (phases.size == 1 || count < phases.size * 3) {
            val main = phases.maxBy { it.trackCount }
            return copy(phases = listOf(main.copy(trackCount = count, queries = phases.flatMap { it.queries }.distinct().take(5))))
        }
        val total = totalPlannedTracks
        val resized = phases.map { it.copy(trackCount = (it.trackCount * count / total).coerceAtLeast(1)) }
        val missing = count - resized.sumOf { it.trackCount }
        return copy(phases = resized.dropLast(1) + resized.last().let { it.copy(trackCount = (it.trackCount + missing).coerceAtLeast(1)) })
    }
}

/** Marca visual de inicio de cada fase dentro de la lista final de pistas construidas. */
@Immutable
data class SessionPhaseMarker(
    val name: String,
    val startIndex: Int,
    val targetEnergy: Float,
)

/** Resultado listo para previsualizar y reproducir en [com.soundly.player.PlaybackManager]. */
@Immutable
data class BuiltAiSession(
    val plan: SessionArcPlan,
    val tracks: List<Song>,
    val phaseMarkers: List<SessionPhaseMarker>,
    val isOfflineSession: Boolean,
    val reasons: Map<Long, TrackReason> = emptyMap(),
    /** Las mismas pistas con sus datos de la nube, necesarias para guardarlas en una playlist. */
    val cloudTracks: Map<Long, CloudSong> = emptyMap(),
    /** La persona aún no tiene favoritos ni historial con los que personalizar. */
    val tasteUnknown: Boolean = false,
)

/** Por qué está una pista en la sesión, para contárselo a quien escucha. */
@Immutable
sealed interface TrackReason {
    data object FromYourMusic : TrackReason
    data object ArtistYouLike : TrackReason
    data class SimilarTo(val name: String) : TrackReason
    data object MatchesRequest : TrackReason
}

/** Ajustes de un toque sobre una sesión ya armada. */
enum class SessionRefinement {
    MORE_FAMILIAR,
    MORE_NEW,
    MORE_ENERGY,
    CALMER,
}

/** Acciones rápidas de 1 toque para "Dirigir cola" en vivo sin cortar la canción actual. */
enum class QueueDirectionPreset {
    CALM_DOWN,
    BOOST_ENERGY,
    DISCOVER_NEW,
    SKIP_ARTIST,
    CUSTOM,
}
