package com.soundly.cloud

/**
 * Representa una sesión activa de tracking de reproducción para YouTube Music.
 *
 * Réplica del modelo de BitChord/InnerTubeX: las URLs salen DEL PROPIO player
 * response autenticado (`playbackTracking`); no existen URLs de respaldo. Sin
 * ese bloque Google no asocia los pings a la cuenta y la escucha jamás se
 * escribe en el historial (BitChord documenta exactamente este fallo silencioso).
 *
 * El CPN (Client Playback Nonce) se genera UNA SOLA VEZ al inicio de la
 * reproducción de cada track y debe reutilizarse en todos los pings de
 * esa misma sesión (playback, atr y watchtime). Si se genera un CPN distinto
 * por cada ping, YouTube no puede correlacionarlos y no añade el track al
 * historial.
 *
 * @param videoId          El ID de 11 caracteres de YouTube.
 * @param cpn              Client Playback Nonce — 16 chars alfanuméricos únicos por sesión.
 * @param playbackUrl      URL base de videostatsPlaybackUrl (ping inicial → crea la entrada de historial).
 * @param watchtimeUrl     URL base de videostatsWatchtimeUrl (pings periódicos → el peso de la escucha).
 * @param atrUrl           URL base de atr (ping de atribución ~5s, tercera pata de la secuencia real).
 * @param atrAfterSeconds  Segundos a partir de los cuales el player espera el ping atr.
 * @param durationSeconds  Duración total del track en segundos.
 * @param startedAt        Timestamp Unix (ms) en que comenzó la reproducción.
 * @param initialPingSent  Flag para asegurar que el ping inicial solo se envía una vez.
 */
data class PlaybackTrackingSession(
    val videoId: String,
    val cpn: String,
    val playbackUrl: String,
    val watchtimeUrl: String?,
    val atrUrl: String?,
    val atrAfterSeconds: Long,
    val durationSeconds: Float,
    val startedAt: Long = System.currentTimeMillis(),
    val initialPingSent: Boolean = false
) {
    internal var historyRevision: Long = -1

    /** Segundos de watchtime ya confirmados por el servidor. */
    @Volatile
    var reportedSeconds: Long = 0L

    /** Máximo segundo en vuelo para evitar apilar pings si la red es lenta (patrón BitChord). */
    @Volatile
    var flushingTo: Long = 0L

    /**
     * El ping atr de esta sesión ya se envió. Se marca ANTES de lanzar la
     * petición para que un progreso lento no apile pings (patrón BitChord).
     */
    @Volatile
    var atrSent: Boolean = false

    companion object {
        /**
         * Genera un nuevo CPN: 16 caracteres aleatorios alfanuméricos (a-z, A-Z, 0-9, -, _).
         * El charset es el mismo que usa YouTube Music oficial (Innertube.newCpn de BitChord).
         */
        fun generateCpn(): String {
            val chars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
            return (1..16).map { chars[chars.indices.random()] }.joinToString("")
        }

        /**
         * Crea una [PlaybackTrackingSession] a partir de la respuesta JSON de /youtubei/v1/player.
         * Extrae las URLs de tracking dinámicamente del campo `playbackTracking`.
         *
         * IMPORTANTE (lección de BitChord): si el player response NO trae el bloque
         * `playbackTracking` (cliente de dispositivo sin autenticar, o signatureTimestamp
         * desactualizado → Google responde 200 + UNPLAYABLE y omite el bloque), NO se
         * crea sesión: los pings sin URLs del player no registran historial.
         *
         * @param videoId        El video ID del track.
         * @param playerResponse El JSONObject completo retornado por la API de player.
         * @param durationSec    Duración total del track en segundos.
         * @return Una sesión nueva con CPN único, o null si no hay bloque de tracking.
         */
        fun fromPlayerResponse(
            videoId: String,
            playerResponse: org.json.JSONObject?,
            durationSec: Float
        ): PlaybackTrackingSession? {
            if (videoId.isBlank()) return null
            val tracking = playerResponse?.optJSONObject("playbackTracking") ?: return null

            val playbackUrl = tracking
                .optJSONObject("videostatsPlaybackUrl")
                ?.optString("baseUrl")
                ?.takeIf { it.isNotBlank() }
                ?: return null

            val watchtimeUrl = tracking
                .optJSONObject("videostatsWatchtimeUrl")
                ?.optString("baseUrl")
                ?.takeIf { it.isNotBlank() }

            // Ping de atribución: el player dicta cuándo (elapsedMediaTimeSeconds);
            // los clientes reales lo disparan ~5s (DEFAULT_ATR_SECONDS de BitChord).
            val atrObj = tracking.optJSONObject("atrUrl")
            val atrUrl = atrObj?.optString("baseUrl")?.takeIf { it.isNotBlank() }
            val atrAfterSeconds = atrObj
                ?.optString("elapsedMediaTimeSeconds")
                ?.toLongOrNull()
                ?: 5L

            return PlaybackTrackingSession(
                videoId = videoId,
                cpn = generateCpn(),
                playbackUrl = playbackUrl,
                watchtimeUrl = watchtimeUrl,
                atrUrl = atrUrl,
                atrAfterSeconds = atrAfterSeconds,
                durationSeconds = durationSec
            )
        }
    }
}
