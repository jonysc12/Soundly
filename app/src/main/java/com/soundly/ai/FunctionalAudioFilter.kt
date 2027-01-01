package com.soundly.ai

import com.soundly.data.model.Song
import com.soundly.data.repository.CatalogAdaptationScorer

/**
 * Aparta lo que no es una canción: lluvia, ruido blanco y las pistas en serie de "relax", "estudio"
 * o "dormir", que ganan cualquier búsqueda porque su título repite las palabras buscadas.
 * También aparta karaokes y versiones aceleradas. Todo vuelve a entrar si se pide.
 */
object FunctionalAudioFilter {

    private const val LONGEST_SONG_MS = 12 * 60_000L
    private const val SHORTEST_SONG_MS = 45_000L

    private val separators = Regex("""[\s'\-]+""")
    private val linkWords = setOf(
        "de", "del", "la", "el", "los", "las", "para", "y", "e", "con", "en", "un", "una", "a", "al", "sin",
        "of", "the", "for", "to", "and", "with", "in", "your", "out",
    )

    /** Palabras de relleno: un nombre hecho solo con ellas no es un artista, es una etiqueta. */
    private val fillerWords = setOf(
        "music", "musica", "sounds", "sound", "sonidos", "sonido", "songs", "beats", "beat", "bgm", "channel", "canal",
        "playlist", "collection", "academy", "ensemble", "masters", "zone", "club", "cafe", "lounge", "vibes", "mix",
        "free", "time", "work", "home", "hour", "hours", "hora", "horas", "instrumental", "instrumentals", "jazz",
        "piano", "guitar", "guitarra", "acoustic", "acustica", "soft", "suave", "easy", "listening", "good", "sad",
        "happy", "white", "brown", "pink", "blanco", "background", "fondo", "baby", "bebe", "bebes", "nature",
        "naturaleza", "ocean", "rainy", "day", "night", "smooth", "best", "tranquila", "tranquilo", "lento",
    ) + setOf(
        "relax", "relaxing", "relaxation", "relajante", "relajantes", "relajacion", "relajarse", "chill", "chillout",
        "chillhop", "sleep", "sleeping", "deep", "dormir", "sueno", "study", "studying", "estudiar", "estudio", "focus",
        "concentration", "concentracion", "concentrarse", "calm", "calming", "meditation", "meditacion", "meditar",
        "yoga", "spa", "zen", "lofi", "ambient", "ambiente", "ambiental", "noise", "ruido", "rain", "lluvia", "lullaby",
        "lullabies", "cuna", "reading", "leer", "trabajar", "coding", "programar", "asmr", "healing", "stress",
    )

    /** De las anteriores, las que delatan para qué sirve la pista. */
    private val purposeWords = setOf(
        "relax", "relaxing", "relaxation", "relajante", "relajantes", "relajacion", "relajarse", "chill", "chillout",
        "chillhop", "sleep", "sleeping", "dormir", "study", "studying", "estudiar", "focus", "concentration",
        "concentracion", "concentrarse", "calming", "meditation", "meditacion", "meditar", "yoga", "spa", "zen", "lofi",
        "ambient", "ambiental", "noise", "ruido", "lullaby", "lullabies", "cuna", "asmr", "healing", "bgm", "background",
    )

    private val soundPhrases = listOf(
        "rain sounds", "sounds of rain", "sonidos de lluvia", "sonido de lluvia", "lluvia para", "nature sounds",
        "sonidos de la naturaleza", "sonidos de naturaleza", "ocean sounds", "sleep sounds", "sound effect", "sonidos para",
        "sonido para", "white noise for", "brown noise", "pink noise", "ruido blanco", "ruido marron", "ruido rosa",
        "asmr", "binaural", "solfeggio", "432 hz", "432hz", "528 hz", "528hz", "delta waves", "ondas delta",
    )
    private val purposePhrases = listOf(
        "musica para dormir", "musica para estudiar", "musica para trabajar", "musica para relajar", "musica relajante",
        "musica de fondo", "canciones de cuna", "cancion de cuna", "relaxing music", "sleep music", "sleeping music",
        "study music", "music for sleep", "music for study", "music for relax", "music to relax", "music to sleep",
        "music to study", "beats to relax", "beats to study", "meditation music", "background music", "spa music",
    )
    private val variantPhrases = listOf(
        "karaoke", "made famous by", "originally performed", "in the style of", "tribute to", "tributo a", "8d audio",
        "nightcore", "sped up", "speed up", "slowed", "ringtone", "tono de llamada", "cover version", "piano version",
        "instrumental version", "version instrumental", "music box",
    )

    private val soundRequest = Regex(
        """\b(?:sonidos?|sounds?|ruido|noise|asmr|binaural(?:es)?|soundscapes?|naturaleza|nature|meditar|meditacion|meditation)\b""",
    )
    private val instrumentalRequest = Regex(
        """\b(?:instrumental(?:es)?|lo-?fi|lo fi|ambient(?:al)?|chillhop|piano|orquesta(?:l)?|orchestral|banda sonora|soundtrack|clasica|classical)\b""",
    )
    private val soundtrackIdiom = Regex("""\b(?:the sound of|sonidos? (?:de|del|como) (?!lluvia|mar|naturaleza|la naturaleza|agua|olas|bosque))""")

    /** Decide qué audio admite una petición ya normalizada (sin acentos y en minúsculas). */
    fun scopeOf(normalizedPrompt: String, instrumentalOnly: Boolean): AudioScope {
        // "Nada de sonidos" y "sin ruido" piden justo lo contrario.
        val positive = normalizedPrompt.replace(Regex("""\b(?:sin|nada de|no|without)\s+(?:\w+\s+)?(?:sonidos?|sounds?|ruidos?|noise)\b"""), " ")
        return when {
            soundRequest.containsMatchIn(positive) && !soundtrackIdiom.containsMatchIn(positive) -> AudioScope.SOUNDS
            instrumentalOnly || instrumentalRequest.containsMatchIn(positive) -> AudioScope.INSTRUMENTAL
            else -> AudioScope.SONGS
        }
    }

    /** `true` si la pista sobra en una sesión de [scope]. [trustedArtists] son los favoritos de la persona. */
    fun isUnwanted(
        song: Song,
        scope: AudioScope,
        normalizedPrompt: String = "",
        trustedArtists: Set<String> = emptySet(),
    ): Boolean {
        if (scope == AudioScope.SOUNDS) return false
        if (song.duration > LONGEST_SONG_MS || song.duration in 1 until SHORTEST_SONG_MS) return true

        val title = NaturalLanguageQueryDetector.normalize(song.title)
        val artist = NaturalLanguageQueryDetector.normalize(song.artist)
        if (variantPhrases.any { it in title && !normalizedPrompt.contains(it.substringBefore(' ')) }) return true
        if (CatalogAdaptationScorer.extractSplitArtists(song.artist).any { it in trustedArtists }) return false
        if (soundPhrases.any { it in title || it in artist }) return true
        if (scope == AudioScope.INSTRUMENTAL) return false

        return purposePhrases.any { it in title || it in artist } || isLabelName(artist) || isLabelTitle(title)
    }

    /** Sirve también para títulos de playlist, donde basta una palabra que diga su propósito. */
    fun isFunctionalPlaylist(title: String, scope: AudioScope): Boolean {
        if (scope == AudioScope.SOUNDS) return false
        val norm = NaturalLanguageQueryDetector.normalize(title)
        if (soundPhrases.any { it in norm }) return true
        return scope == AudioScope.SONGS && (purposePhrases.any { it in norm } || isLabelTitle(norm))
    }

    private fun contentWords(norm: String): List<String> =
        norm.split(separators).filter { it.isNotEmpty() && it !in linkWords && it.toIntOrNull() == null }

    private fun isLabelName(artist: String): Boolean {
        val words = contentWords(artist)
        if (words.isEmpty() || words.any { it !in fillerWords }) return false
        return words.size >= 2 || words.first() in setOf("lofi", "bgm", "asmr", "relaxation", "lullabies")
    }

    private fun isLabelTitle(title: String): Boolean {
        if (Regex("""\blo-? ?fi\b""").containsMatchIn(title)) return true
        val words = contentWords(title)
        if (words.size < 2 || words.any { it !in fillerWords }) return false
        val purposes = words.count { it in purposeWords }
        return purposes >= 2 || (purposes == 1 && words.size >= 3)
    }
}
