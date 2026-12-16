package com.soundly.player.lyrics

/**
 * Un título de YouTube, tal como lo habría indexado una base de letras.
 *
 * Sólo se quitan créditos y etiquetado (feat., official video, ...). Todo lo
 * que nombre una *grabación distinta* se conserva: "(Remix)", "(Live)",
 * "(Remastered 2011)". Quitarlos convertiría la búsqueda de una grabación en la
 * de otra.
 */
fun String.forLyricsSearch(): String {
    var name = this
    CREDITS.forEach { pattern -> name = pattern.replace(name, " ") }
    return name.replace(WHITESPACE, " ").trim().trimEnd(',', '-', '–', '—').trim()
        .ifBlank { trim() }
}

/** Quita " - Topic" de un nombre de canal autogenerado. */
fun String.artistForLyricsSearch(): String =
    removeSuffix(" - Topic").trim().ifBlank { trim() }

private val WHITESPACE = Regex("""\s+""")

private val CREDITS = listOf(
    // Créditos entre paréntesis: (feat. X), [ft. X], (with X).
    Regex("""\s*[(\[]\s*(feat|ft|featuring|with)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE),
    // Lo mismo, sin paréntesis y hasta el final del título.
    Regex("""\s+(feat|ft|featuring)\.?\s+.*$""", RegexOption.IGNORE_CASE),
    // Cómo se etiquetó la subida, no lo que se grabó.
    Regex(
        """\s*[(\[]\s*(official\s*)?(music\s*)?""" +
            """(video|audio|visuali[sz]er|lyrics?\s*video|lyrics?|m/?v|hd|hq|4k|full\s*song)""" +
            """\s*[)\]]""",
        RegexOption.IGNORE_CASE,
    ),
    Regex("""\s*[(\[]\s*official\s*[)\]]""", RegexOption.IGNORE_CASE),
)
