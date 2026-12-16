package com.soundly.player.lyrics

/**
 * Las bases de datos que [LyricsProviders] puede consultar, en el orden en que
 * las consulta. Portado de BitChord; el orden de declaración es la prioridad
 * por defecto.
 */
enum class LyricsSource(
    val label: String,
    val detail: String,
    /** Si puede devolver tiempos por palabra, o sólo por línea. */
    val wordSynced: Boolean,
    /**
     * Presente en el código pero fuera de la lista: no se muestra ni se
     * consulta nunca. Se usa para fuentes que dependen de algo que Soundly no
     * tiene (ver [YOUTUBE_TRANSCRIPT]).
     */
    val hidden: Boolean = false,
) {
    LRC_RED(
        label = "lrc.red",
        detail = "Tiempos de Apple por grabación, sílaba a sílaba",
        wordSynced = true,
    ),
    BINI_LYRICS(
        label = "BiniLyrics",
        detail = "Los mismos tiempos de Apple, emparejados por la grabación",
        wordSynced = true,
    ),
    BETTER_LYRICS(
        label = "BetterLyrics",
        detail = "Tiempos de Apple Music, palabra a palabra",
        wordSynced = true,
    ),
    BETTER_LYRICS_PORTATO(
        label = "BetterLyrics Portato",
        detail = "Tiempos karaoke de QQ Music a través de BetterLyrics",
        wordSynced = true,
    ),
    PAXSENIX(
        label = "PaxSenix",
        detail = "Tiempos de Apple Music por el proveedor keyless original",
        wordSynced = true,
    ),
    PAXSENIX_SPOTIFY(
        label = "PaxSenix: Spotify",
        detail = "Letras de Spotify con fallback de PaxSenix; requiere API key",
        wordSynced = false,
    ),
    PAXSENIX_MUSIXMATCH(
        label = "PaxSenix: Musixmatch",
        detail = "Tiempos de Musixmatch con fallback de PaxSenix; requiere API key",
        wordSynced = true,
    ),
    LYRICS_PLUS(
        label = "LyricsPlus",
        detail = "Sílaba a sílaba, en mirrors de la comunidad",
        wordSynced = true,
    ),
    SIMP_MUSIC(
        label = "SimpMusic",
        detail = "Emparejado por el video, así que nunca la edición equivocada",
        wordSynced = true,
        hidden = true,
    ),
    UNISON(
        label = "Unison",
        detail = "Aportado por oyentes, así que tiene lo que nadie licenció",
        wordSynced = true,
    ),
    // Soundly no expone un wrapper Innertube de transcripciones/browse, así que
    // estas dos no pueden consultarse y quedan ocultas (nunca se piden).
    YOUTUBE_TRANSCRIPT(
        label = "YouTube captions",
        detail = "Subtítulos con tiempo emparejados al video que se reproduce",
        wordSynced = false,
        hidden = true,
    ),
    YOUTUBE_MUSIC(
        label = "YouTube Music",
        detail = "Letras planas de la pestaña Lyrics del video que se reproduce",
        wordSynced = false,
        hidden = true,
    ),
    MEGALOBIZ(
        label = "Megalobiz",
        detail = "Hecho por la comunidad, LRC por línea completa",
        wordSynced = false,
        hidden = true,
    ),
    KUGOU(
        label = "KuGou",
        detail = "Por línea completa, fuerte fuera del catálogo en inglés",
        wordSynced = false,
    ),
    LRCLIB(
        label = "LRCLIB",
        detail = "Sólo por línea completa, y siempre disponible",
        wordSynced = false,
    ),
    MUSIXMATCH(
        label = "Musixmatch",
        detail = "Por línea completa, de la mayor base de letras que existe",
        wordSynced = false,
    ),
    GENIUS(
        label = "Genius",
        detail = "Fallback de texto plano, catálogo web enorme",
        wordSynced = false,
    ),
    ;

    companion object {
        /** Cada fuente visible, en prioridad por defecto. */
        val offered: List<LyricsSource> = entries.filterNot { it.hidden }

        /**
         * Un orden guardado puesto al día con esta build: se descartan las
         * fuentes ocultas y cualquier fuente nueva se inserta justo detrás de
         * la última declarada antes que ella que sí esté presente.
         */
        fun ordered(saved: List<LyricsSource>): List<LyricsSource> {
            val result = saved.filter { it in offered }.distinct().toMutableList()
            offered.forEachIndexed { index, source ->
                if (source in result) return@forEachIndexed
                val before = offered.subList(0, index).lastOrNull { it in result }
                result.add(before?.let { result.indexOf(it) + 1 } ?: 0, source)
            }
            return result
        }
    }
}
