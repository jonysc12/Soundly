package com.soundly.ai

import java.text.Normalizer
import java.util.Locale

/**
 * Heurística pura y rápida para detectar cuándo una consulta escrita en el Buscador
 * expresa una intención natural de sesión/estado de ánimo (p. ej. "música tranquila para
 * estudiar sin letra", "rock triste de noche") en lugar de un artista o canción puntual
 * (p. ej. "Bad Bunny", "Bohemian Rhapsody").
 */
object NaturalLanguageQueryDetector {

    private val combiningMarks = Regex("\\p{Mn}+")
    private val whitespace = Regex("\\s+")

    private val strongIntentPhrases = listOf(
        "para entrenar", "para correr", "para estudiar", "para programar", "para dormir",
        "para manejar", "para conducir", "para trabajar", "para concentrar", "para relajar",
        "para fiesta", "para cocinar", "para leer", "para viajar", "para llorar",
        "sin reggaeton", "sin regueton", "sin letra", "sin voz", "sin voces", "sin cantar",
        "algo tranquilo", "algo triste", "algo alegre", "algo movido", "algo suave",
        "algo parecido", "parecido a", "similar a", "como para", "que empiece", "que arranque",
        "arranca suave", "sube fuerte", "baja el ritmo", "sube el ritmo", "de noche",
        "for studying", "for running", "for workout", "for sleep", "for coding", "for focus",
        "for driving", "for relaxing", "for party", "without vocals", "without lyrics",
        "no vocals", "no lyrics", "something chill", "something sad", "similar to",
        "like ", "start slow", "wind down", "build up", "warm up", "late night",
    )

    private val negativeMarkers = setOf("sin", "menos", "excepto", "without", "except")

    private val contextWords = setOf(
        "musica", "music", "canciones", "songs", "temas", "playlist", "sesion", "session",
        "vibra", "vibe", "vibes", "mood", "ritmo", "energia", "energy", "curva", "mezcla",
        "mix", "triste", "tristes", "sad", "alegre", "feliz", "happy", "chill", "tranquila",
        "tranquilo", "relajada", "relajado", "relax", "suave", "lenta", "lento", "movida",
        "movido", "fuerte", "epica", "epico", "nostalgica", "nostalgico", "melancolica",
        "melancolico", "romantica", "romantico", "oscura", "oscuro", "instrumental",
        "acustica", "acustico", "acoustic", "entrenar", "gym", "correr", "running",
        "estudiar", "study", "programar", "coding", "trabajar", "dormir", "sleep",
        "manejar", "conducir", "driving", "fiesta", "party", "previa", "noche", "night",
        "lluvia", "rain", "manana", "morning", "tarde", "minutos", "min", "hora", "horas",
        "descubrir", "discover", "nuevas", "nuevos", "espanol", "ingles", "spanish", "english",
        "tipo", "parecido", "similar", "estilo",
    )

    private val connectorWords = setOf(
        "para", "con", "sin", "pero", "que", "como", "tipo", "for", "with", "without", "but", "like",
    )

    fun isContextWord(normalizedWord: String): Boolean = normalizedWord in contextWords

    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
        return combiningMarks.replace(decomposed, "").lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{N}\s'-]"""), " ")
            .replace(whitespace, " ")
            .trim()
    }

    /**
     * Devuelve `true` si [rawQuery] parece una petición descriptiva que se beneficia de
     * abrir Elise en lugar de ser solo un nombre de artista o canción.
     */
    fun isNaturalMusicPrompt(rawQuery: String): Boolean {
        val norm = normalize(rawQuery)
        if (norm.length < 10) return false
        val words = norm.split(' ').filter { it.isNotEmpty() }
        if (words.size < 2) return false

        if (strongIntentPhrases.any { norm.contains(it) }) return true

        val hasNegative = words.any { it in negativeMarkers }
        val contextHits = words.count { it in contextWords }
        val hasConnector = words.any { it in connectorWords }

        if (hasNegative && words.size >= 3 && contextHits >= 1) return true
        if (words.size >= 3 && contextHits >= 2) return true
        if (words.size >= 4 && hasConnector && contextHits >= 1) return true
        if (words.size >= 6 && contextHits >= 1) return true

        return false
    }
}
