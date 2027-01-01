package com.soundly.ai.chat

/** Entiende duraciones dichas de cualquier forma: "media hora", "hora y media", "cuarenta y cinco minutos". */
internal object ChatDuration {

    const val MAX_MINUTES = 12 * 60

    private val units = mapOf(
        "un" to 1, "una" to 1, "uno" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4, "cinco" to 5, "seis" to 6, "siete" to 7,
        "ocho" to 8, "nueve" to 9, "diez" to 10, "doce" to 12, "quince" to 15, "veinte" to 20, "veinticinco" to 25,
        "treinta" to 30, "cuarenta" to 40, "cincuenta" to 50, "sesenta" to 60, "noventa" to 90,
        "a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "ten" to 10, "fifteen" to 15,
        "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "ninety" to 90,
    )
    private val word = units.keys.sortedByDescending { it.length }.joinToString("|")
    private val number = """(\d{1,3}|(?:$word)(?:(?:\s+y)?\s+(?:cinco|five))?)"""

    private val half = Regex("""\bmedia\s+hora\b|\bhalf\s+(?:an\s+)?hour\b""")
    private val hourAndHalf = Regex("""\b(?:$number\s+)?(?:horas?|hours?)\s+(?:y\s+media|and\s+a\s+half)\b""")
    private val quarters = Regex("""\btres\s+cuartos\s+de\s+hora\b""")
    private val quarter = Regex("""\b(?:un\s+)?cuarto\s+de\s+hora\b|\bquarter\s+(?:of\s+an\s+)?hour\b""")
    private val hours = Regex("""\b$number\s*(?:h|hrs?|horas?|hours?)\b(?:\s+(?:(?:y|con|and)\s+)?$number(?:\s*(?:m|min|mins|minutos?|minutes?))?\b)?""")
    private val minutes = Regex("""\b$number\s*(?:m|min|mins|minutos?|minutes?|minutitos)\b""")
    private val bare = Regex("""^(?:en\s+|a\s+los\s+|in\s+)?$number$""")

    /** Minutos que dice [key] (ya sin acentos ni mayúsculas), o nulo si no habla de tiempo. */
    fun minutesIn(key: String): Int? {
        if (quarters.containsMatchIn(key)) return 45
        hourAndHalf.find(key)?.let { return bounded((valueOf(it.groupValues[1]) ?: 1) * 60 + 30) }
        if (half.containsMatchIn(key)) return 30
        if (quarter.containsMatchIn(key)) return 15
        hours.find(key)?.let { match ->
            return bounded((valueOf(match.groupValues[1]) ?: 1) * 60 + (valueOf(match.groupValues[2]) ?: 0))
        }
        return minutes.find(key)?.let { match -> valueOf(match.groupValues[1])?.let(::bounded) }
    }

    /** Además admite el número suelto: "20" como respuesta a "¿en cuánto tiempo?". */
    fun answerIn(key: String): Int? = minutesIn(key) ?: bare.find(key.trim())?.let { valueOf(it.groupValues[1]) }?.let(::bounded)

    private val length = """(?:media\s+hora|half\s+an\s+hour|(?:$word|\d{1,3})\s+(?:horas?|minutos?|hours?|minutes?)(?:\s+y\s+media)?)"""
    private val lengthOfMusic = Regex("""(?:^|(?<=\bde\s)|(?<=\bof\s))$length(?=\s+(?:de|para|of|for)\b|$)""")
    private val startsLong = Regex("""^$length\b""")

    /** "Dos horas de música" dicho en minutos, que es como lo lee quien arma la mezcla. "Media hora" a secas es un título. */
    fun inDigits(text: String): String {
        val key = ChatPhrase.fold(text)
        val match = lengthOfMusic.find(key)?.takeIf { it.value != key && key.length == text.length } ?: return text
        val minutes = minutesIn(match.value) ?: return text
        return text.replaceRange(match.range, "$minutes minutos")
    }

    fun startsWithLength(key: String): Boolean = startsLong.containsMatchIn(key)

    // ── Horas del reloj ──────────────────────────────────────────────────────

    private val clockTime = Regex(
        """\b(?:a|hasta|para|at|until|by|for)\s+(?:las?\s+)?(\d{1,2}|$word|once|eleven|six|seven|eight|nine|twelve)(?:\s*[:.]\s*(\d{2})|\s+y\s+(media|cuarto|\d{1,2}|$word))?""" +
            """(?:\s*(a\.?m\b\.?|p\.?m\b\.?|(?:de|en|por)\s+la\s+(?:manana|madrugada|tarde|noche)|in\s+the\s+(?:morning|evening|afternoon)|at\s+night))?(?!\s*(?:m|min|mins|minutos?|minutes?|h|hrs?|horas?|hours?|canciones|songs|segundos|seconds)\b)(?=\s|$|[,.;])""",
    )
    private val midnight = Regex("""\b(?:media\s?noche|midnight)\b""")
    private val noon = Regex("""\b(?:medio\s?dia|noon)\b""")
    private val clockWords = units + mapOf("once" to 11, "eleven" to 11, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "twelve" to 12)

    /** La hora que dice [key]: "a las 11", "a las 10 y media de la noche", "at 7:30 am". */
    fun clockIn(key: String): ClockTime? {
        if (midnight.containsMatchIn(key)) return ClockTime(0, 0)
        if (noon.containsMatchIn(key)) return ClockTime(12, 0, isPm = true)
        val match = clockTime.find(key) ?: return null
        val (hourText, digits, spoken, part) = match.destructured
        val hour = (hourText.toIntOrNull() ?: clockWords[hourText])?.takeIf { it in 0..24 } ?: return null
        val minute = when {
            digits.isNotEmpty() -> digits.toInt()
            spoken == "media" -> 30
            spoken == "cuarto" -> 15
            spoken.isNotEmpty() -> spoken.toIntOrNull() ?: units[spoken] ?: 0
            else -> 0
        }.takeIf { it in 0..59 } ?: return null
        val isPm = when {
            part.isEmpty() -> null
            part.startsWith("p") || listOf("tarde", "noche", "evening", "afternoon", "night").any { it in part } -> true
            else -> false
        }
        return ClockTime(hour, minute, isPm)
    }

    // ── Segundos ─────────────────────────────────────────────────────────────

    private val seconds = Regex("""\b$number\s*(?:s|seg|segs|segundos?|secs?|seconds?|segunditos)\b""")

    /** Para moverse dentro de una canción: "30 segundos", "un minuto". */
    fun secondsIn(key: String): Int? = seconds.find(key)?.let { valueOf(it.groupValues[1]) } ?: minutesIn(key)?.times(60)

    private fun bounded(minutes: Int): Int? = minutes.takeIf { it > 0 }?.coerceAtMost(MAX_MINUTES)

    private fun valueOf(text: String): Int? {
        if (text.isBlank()) return null
        text.toIntOrNull()?.let { return it }
        val parts = text.split(' ').filter { it != "y" && it.isNotEmpty() }
        return parts.mapNotNull(units::get).takeIf { it.isNotEmpty() }?.sum()
    }
}

/** Una hora del reloj; [isPm] es nulo si solo se dijo "a las 11". */
data class ClockTime(val hour: Int, val minute: Int, val isPm: Boolean? = null) {

    /** Minutos desde [now] (minuto del día) hasta la próxima vez que el reloj marque esta hora. */
    fun minutesFrom(now: Int): Int = candidates().minOf { Math.floorMod(it - now - 1, DAY) + 1 }

    /** La hora de 0 a 23 para una alarma: sin más datos, la de la mañana. */
    val alarmHour: Int get() = candidates().first() / 60

    private fun candidates(): List<Int> {
        val base = hour % 12 * 60 + minute
        return when {
            hour > 12 || hour == 0 -> listOf(hour % 24 * 60 + minute)
            isPm != null -> listOf(if (isPm) base + 12 * 60 else base)
            hour == 12 -> listOf(12 * 60 + minute, minute)
            else -> listOf(base, base + 12 * 60)
        }
    }

    private companion object {
        const val DAY = 24 * 60
    }
}
