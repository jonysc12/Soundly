package com.soundly.ai

/** Lo que se pidió hacer con la música, separado de qué música se pidió. */
data class PlaylistCommand(
    /** La petición sin la orden, el nombre ni la cantidad: "crea una playlist de rock de 30 canciones" → "rock". */
    val musicRequest: String,
    val playlist: PlaylistRequest?,
    val trackCount: Int?,
    /** "Guárdala como playlist": la orden se refiere a la sesión que ya está en pantalla. */
    val refersToCurrent: Boolean = false,
)

/** Detecta si se pide crear una playlist, cómo llamarla y cuántas canciones lleva (español e inglés). */
object PlaylistCommandParser {

    const val MIN_TRACKS = 5
    const val MAX_TRACKS = 60

    private const val NOUN =
        """(?:play\s?lists?|listas?\s+de\s+(?:reproducci[oó]n|canciones|m[uú]sica|temas)|(?<=\b(?:una|la|mi|otra|nueva)\s)listas?)"""
    private const val VERB =
        """(?:cr[eé]a(?:me|r|rme|s)?|cree(?:s|me)?|h[aá]z(?:me)?|hacer(?:me)?|hagas|[aá]rma(?:me|r|rme)?|arme(?:s)?|genera(?:me|r)?|""" +
            """prep[aá]ra(?:me|r)?|mont[aá](?:me|r)?|gu[aá]rda(?:me|r|lo|la|las|los)?|quiero|necesito|dame|""" +
            """create|make|build|save|generate|give)"""

    private val command = Regex("""^.*?\b$VERB\b.{0,28}?\b$NOUN\b""", RegexOption.IGNORE_CASE)
    private val bareCommand = Regex("""^\s*(?:una?\s+|a\s+|la\s+)?(?:nueva\s+|new\s+)?$NOUN\b""", RegexOption.IGNORE_CASE)
    private val trailingSave = Regex(
        """[,.;]?\s*(?:y\s+|and\s+)?\b(?:gu[aá]rda(?:lo|la|las|los|r|rlo|rla)?|save(?:\s+(?:it|them))?|h[aá]z(?:lo|la)|convi[eé]rte(?:lo|la)|make\s+it)\b""" +
            """.{0,16}?\b$NOUN\b""",
        RegexOption.IGNORE_CASE,
    )
    /** "…y guárdalo como playlist": el pronombre se refiere a lo que se acaba de pedir. */
    private val trailingPronounSave = Regex(
        """[,.;]?\s*(?:y\s+|and\s+)?\b(?:gu[aá]rd[aá](?:lo|la|las|los)|guardarl[oa]s?|save\s+(?:it|them)|h[aá]z(?:lo|la)|convi[eé]rte(?:lo|la)|make\s+it)\b.{0,16}?\b$NOUN\b""",
        RegexOption.IGNORE_CASE,
    )
    /** "Mezcla a Queen y Coldplay en una playlist". */
    private val trailingInto = Regex(
        """\s+(?:en|como|in|into|as)\s+(?:una|otra|a)\s+(?:(?:nueva|sola|misma|new|single)\s+)?(?:play\s?list|lista(?:\s+de\s+(?:reproducci[oó]n|canciones|m[uú]sica))?)\b""",
        RegexOption.IGNORE_CASE,
    )
    /** "Hazla" a secas puede seguir con otra cosa ("hazla más movida"): solo "guárdala" vale sin nombrar la playlist. */
    private val saveCurrent = Regex(
        """^\s*(?:(?:gu[aá]rda(?:lo|la|las|los)?|save(?:\s+(?:it|this|them))?)\b(?:.{0,20}?\b$NOUN\b)?|""" +
            """(?:h[aá]z(?:lo|la)|convi[eé]rte(?:lo|la)|make\s+(?:it|this))\b.{0,20}?\b$NOUN\b)""",
        RegexOption.IGNORE_CASE,
    )

    private val quotedName = Regex("""["“”«]([^"“”»]{2,60})["“”»]""")
    private const val NAMING =
        """\b(?:que\s+se\s+llam[ea]|llamad[ao]|ll[aá]mal[ao]|titulad[ao]|con\s+(?:el\s+)?(?:nombre|t[ií]tulo)(?:\s+de)?|de\s+nombre|named|called|titled)\s+"""
    private val namingOnly = Regex(NAMING, RegexOption.IGNORE_CASE)
    private val namedAs = Regex(
        NAMING + """(.+?)(?=\s*(?:[,.;]|\bcon\b|\bque\b|\bsin\b|\bpara\b|\bde\s+\d|\bwith\b|\bwithout\b|$))""",
        RegexOption.IGNORE_CASE,
    )

    private val count = Regex(
        """(?:\b(?:de|con|unas?|unos|with|of)\s+)?\b(\d{1,3})\s*(?:canciones|canci[oó]n|temas|pistas|rolas|songs|tracks)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val writtenCounts = mapOf(
        "diez" to 10, "quince" to 15, "veinte" to 20, "veinticinco" to 25, "treinta" to 30,
        "cuarenta" to 40, "cincuenta" to 50, "ten" to 10, "twenty" to 20, "thirty" to 30, "fifty" to 50,
    )
    private val writtenCount = Regex(
        """(?:\b(?:de|con|unas?|unos|with|of)\s+)?\b(${writtenCounts.keys.joinToString("|")})\s+(?:canciones|temas|pistas|rolas|songs|tracks)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val leadingLink = Regex("""^(?:[\s,.;:]+|(?:de|del|con|que\s+(?:sea|tenga)|y|of|with|and)\s+)+""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""\s+""")

    /** El nombre que se dio, entre comillas o tras "llamada", "que se llame"… */
    fun nameIn(text: String): String? = (quotedName.find(text) ?: namedAs.find(text))
        ?.groupValues?.get(1)?.trim(' ', ',', '.')?.takeIf { it.length >= 2 }
        ?.replaceFirstChar { it.uppercase() }

    fun parse(prompt: String): PlaylistCommand {
        var text = prompt.trim().replace(spaces, " ")
        val saveNow = saveCurrent.find(text)
        val requestedFirst = trailingPronounSave.find(text)?.takeIf { text.substring(0, it.range.first).isNotBlank() }
        val ordered = if (requestedFirst == null) command.find(text) ?: bareCommand.find(text) else null
        val trailing = requestedFirst ?: if (ordered == null) trailingSave.find(text) ?: trailingInto.find(text) else null
        val wantsPlaylist = saveNow != null || ordered != null || trailing != null

        var name: String? = null
        if (wantsPlaylist) {
            // Entre comillas el nombre acaba donde acaban; sin ellas hay que adivinarlo por la frase.
            val quoted = quotedName.find(text)
            val match = quoted ?: namedAs.find(text)
            name = match?.groupValues?.get(1)?.trim(' ', ',', '.')?.takeIf { it.length >= 2 }
            if (match != null) text = text.replaceFirst(match.value, " ")
            if (quoted != null) text = text.replaceFirst(namingOnly, " ")
        }

        val digits = count.find(text)
        val words = if (digits == null) writtenCount.find(text) else null
        val requested = digits?.groupValues?.get(1)?.toIntOrNull()
            ?: words?.let { writtenCounts[it.groupValues[1].lowercase()] }
        (digits ?: words)?.let { text = text.replaceFirst(it.value, " ") }

        if (saveNow != null) saveCurrent.find(text)?.let { text = text.replaceFirst(it.value, " ") }
        (command.find(text) ?: bareCommand.find(text))
            ?.takeIf { ordered != null }
            ?.let { text = text.replaceFirst(it.value, " ") }
        if (trailing != null) (trailingSave.find(text) ?: trailingInto.find(text))?.let { text = text.replaceFirst(it.value, " ") }

        val request = text.replace(spaces, " ").trim().replace(leadingLink, "").trim(' ', ',', '.', ';', ':')
        return PlaylistCommand(
            musicRequest = request,
            playlist = if (wantsPlaylist) PlaylistRequest(name?.replaceFirstChar { it.uppercase() }) else null,
            trackCount = requested?.coerceIn(MIN_TRACKS, MAX_TRACKS),
            refersToCurrent = saveNow != null && request.isBlank(),
        )
    }
}
