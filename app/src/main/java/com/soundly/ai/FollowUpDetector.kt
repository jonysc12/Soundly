package com.soundly.ai

/** Reconoce cuándo una frase retoca la sesión que ya está en pantalla en vez de pedir otra. */
object FollowUpDetector {

    private val opener = Regex(
        """^(?:y\s+|pero\s+|ahora\s+|mejor\s+|and\s+|but\s+|now\s+)*""" +
            """(?:mas|menos|sin|quita(?:le|r|me)?|saca(?:le)?|agrega(?:le|r)?|anade(?:le)?|anadir|mete(?:le)?|que\s+(?:sea|sean|no|tenga)|""" +
            """hazl[ao]|no\s+(?:quiero|pongas|incluyas)|more|less|without|remove|add|make\s+it|no)\b""",
    )
    private val fillers = Regex(
        """^(?:(?:y|pero|ahora|mejor|and|but|now)\s+)*(?:hazl[ao]\s+|make\s+it\s+|que\s+sean?\s+|que\s+(?=no\b)|(?:quita|saca)(?:le|r|me)?\s+(?:a\s+|las?\s+de\s+)?|remove\s+)""",
        RegexOption.IGNORE_CASE,
    )
    private val removal = Regex("""^(?:(?:y|pero|ahora|mejor)\s+)*(?:quita|saca)|^remove\b""", RegexOption.IGNORE_CASE)

    fun isFollowUp(text: String): Boolean {
        val norm = NaturalLanguageQueryDetector.normalize(text)
        if (norm.split(' ').size > MAX_WORDS) return false
        // "Más canciones de Queen" ya dice qué se quiere: es una petición nueva.
        if (Regex("""\b(?:playlist|lista de|canciones de|musica de|songs by)\b""").containsMatchIn(norm)) return false
        return opener.containsMatchIn(norm)
    }

    /** Une la petición original con el retoque; lo que se quita se dice siempre con "sin". */
    fun combine(original: String, followUp: String): String {
        val text = followUp.trim()
        val change = fillers.replaceFirst(text, "").trim()
        return if (removal.containsMatchIn(text)) "$original, sin $change" else "$original, $change"
    }

    private const val MAX_WORDS = 9
}
