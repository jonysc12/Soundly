package com.soundly.ai

/**
 * Compara lo que se pidió con lo que devuelve el catálogo. "Parachutes de Coldplay" puede ser un
 * título entero o un título y su artista: se prueban todas las lecturas y gana la que mejor encaja.
 */
internal object CatalogMatch {

    const val SURE = 1f

    private val links = Regex("""\s+(?:de|del|by|from)\s+""")
    private val covers = Regex("""\b(?:karaoke|tributo?|tribute|covers?|lullaby|ringtone|instrumental)\b""")
    private val extras = Regex("""\s*[(\[][^)\]]*[)\]]""")

    /** De 0 (nada que ver) a 2 (título y artista exactos); desde [SURE] se puede dar por bueno. */
    fun score(wanted: String, title: String, artist: String): Float {
        val text = NaturalLanguageQueryDetector.normalize(wanted)
        val name = NaturalLanguageQueryDetector.normalize(title.replace(extras, "")).ifEmpty { NaturalLanguageQueryDetector.normalize(title) }
        val artists = TasteAffinity.keysOf(artist)
        if (text.isEmpty() || name.isEmpty()) return 0f

        var best = titleScore(text, name)
        for (link in links.findAll(text)) {
            val by = text.substring(link.range.last + 1)
            val artistScore = when {
                artists.any { it == by || it == "the $by" } -> 1f
                artists.any { it.contains(by) || by.contains(it) } -> 0.6f
                else -> 0f
            }
            val titlePart = titleScore(text.substring(0, link.range.first), name)
            if (artistScore > 0f && titlePart > 0f) best = maxOf(best, titlePart + artistScore)
        }
        return best
    }

    /**
     * El que mejor encaja en [found]. Hay muchas canciones con el mismo título: si empatan, gana la de
     * un artista de [familiar] (nombres normalizados) y, si no hay ninguno, la que el catálogo puso antes.
     */
    fun <T> best(wanted: String, found: List<T>, familiar: Set<String>, title: (T) -> String, artist: (T) -> String): T? =
        match(wanted, found, familiar, title, artist)?.best

    fun <T> match(wanted: String, found: List<T>, familiar: Set<String>, title: (T) -> String, artist: (T) -> String): Match<T>? {
        val scored = found.map { it to score(wanted, title(it), artist(it)) }
        val top = scored.maxOfOrNull { it.second } ?: return null
        val tied = scored.filter { it.second == top }.map { it.first }
        if (top < SURE) return Match(tied.first(), emptyList(), isDoubtful = false)
        fun isKnown(item: T) = TasteAffinity.keysOf(artist(item)).any { it in familiar }
        val best = tied.firstOrNull(::isKnown) ?: tied.first()
        // Las versiones en vivo o de karaoke no son otra canción por la que preguntar.
        val singers = (listOf(best) + tied.filter { !title(it).contains('(') && !covers.containsMatchIn(NaturalLanguageQueryDetector.normalize(artist(it))) })
            .distinctBy { TasteAffinity.keysOf(artist(it)).firstOrNull() }
        val names = singers.map { artist(it).substringBefore(',').trim() }
        return Match(best, names, isDoubtful = singers.size > 1 && singers.count(::isKnown) != 1)
    }

    /** [singers] tienen una canción con ese título, con la de [best] delante; [isDoubtful] si no se sabe cuál se quería. */
    class Match<T>(val best: T, val singers: List<String>, val isDoubtful: Boolean)

    /** "Olivia Rodriguez" quiere ser Olivia Rodrigo; "Queens" no es Queen mal escrito, por corto. */
    fun isMisspelling(written: String, real: String): Boolean {
        // Lo que suena igual cuenta igual: "Shaquira" es Shakira.
        fun sounds(text: String) = NaturalLanguageQueryDetector.normalize(text).filter(Char::isLetterOrDigit)
            .replace("qu", "k").replace("ck", "k").replace("ph", "f").replace('v', 'b').replace('z', 's')
        val a = sounds(written)
        val b = sounds(real)
        if (a == b) return a.isNotEmpty()
        val shortest = minOf(a.length, b.length)
        val allowed = if (shortest < SHORT_NAME) 0 else shortest / LETTERS_PER_SLIP
        if (allowed == 0 || a.first() != b.first() || kotlin.math.abs(a.length - b.length) > allowed) return false
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val row = IntArray(b.length + 1)
            row[0] = i
            for (j in 1..b.length) {
                row[j] = minOf(previous[j] + 1, row[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            previous = row
        }
        return previous[b.length] <= allowed
    }

    private const val SHORT_NAME = 6
    private const val LETTERS_PER_SLIP = 4

    private fun titleScore(wanted: String, title: String): Float = when {
        wanted == title -> 1f
        title.startsWith("$wanted ") && wanted.length >= 4 -> 0.7f
        else -> {
            val words = wanted.split(' ').filter { it.length > 2 }.toSet()
            val found = words.count { it in title.split(' ') }
            if (words.isEmpty()) 0f else 0.6f * found / words.size
        }
    }
}
