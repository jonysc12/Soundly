package com.soundly.ai.director

import androidx.compose.runtime.Immutable
import com.soundly.R
import com.soundly.ai.chat.ChatText

/** Unas pocas canciones con un motivo en común. */
@Immutable
data class DirectorSection(
    val id: Int,
    val theme: DirectorTheme,
    val songIds: List<Long>,
    val opensWith: String,
    /** Las de Soundly, si la pensó él; si no, las de siempre. */
    val words: SectionWords? = null,
) {
    val title: ChatText get() = words?.let { ChatText.of(R.string.soundly_chat_as_is, it.title) } ?: theme.title()
    val intro: ChatText get() = words?.intro?.let { ChatText.of(R.string.soundly_chat_as_is, it) } ?: theme.intro(opensWith, id)
}

@Immutable
data class DirectorState(
    val isActive: Boolean = false,
    /** Las que han sonado y las que vienen, en orden. */
    val sections: List<DirectorSection> = emptyList(),
    /** La de la canción que suena; nula mientras termina lo que había antes. */
    val current: DirectorSection? = null,
    /** Se está buscando el tema que va a sonar ya. */
    val isLooking: Boolean = false,
    /** Acaba de empezar [current]: es el momento de presentarla. */
    val isPresenting: Boolean = false,
) {
    /** La que sigue, si ya está preparada. */
    val next: DirectorSection? get() = sections.getOrNull(sections.indexOf(current) + 1)

    fun sectionOf(songId: Long): DirectorSection? = sections.lastOrNull { songId in it.songIds }

    /** Lo que viene, partido por temas. Lo que no es de ninguno se queda con lo que tiene delante. */
    fun <T> byTheme(items: List<T>, songId: (T) -> Long): List<Pair<DirectorSection?, List<T>>> {
        val groups = ArrayList<Pair<DirectorSection?, MutableList<T>>>()
        items.forEach { item ->
            val last = groups.lastOrNull()
            val section = sectionOf(songId(item)) ?: last?.first
            if (last != null && last.first == section) last.second += item else groups += section to mutableListOf(item)
        }
        return groups
    }
}

/** El modo Dirigir tal como se guarda, para seguir por donde iba si el sistema cierra la app. */
internal object DirectorRun {
    fun encode(sections: List<DirectorSection>): String = sections.joinToString("\n") { section ->
        listOf(
            section.id.toString(),
            section.songIds.joinToString(","),
            section.opensWith.oneLine(),
            section.theme.encoded().oneLine(),
            section.words?.title.orEmpty().oneLine(),
            section.words?.intro.orEmpty().oneLine(),
        ).joinToString("\t")
    }

    fun decode(text: String): List<DirectorSection> = text.lineSequence().mapNotNull { line ->
        val parts = line.split("\t")
        if (parts.size < 4) return@mapNotNull null
        val theme = DirectorTheme.decode(parts[3]) ?: return@mapNotNull null
        val ids = parts[1].split(',').mapNotNull(String::toLongOrNull)
        val words = parts.getOrNull(4)?.takeIf(String::isNotEmpty)?.let { SectionWords(it, parts.getOrNull(5)?.takeIf(String::isNotEmpty)) }
        DirectorSection(parts[0].toIntOrNull() ?: return@mapNotNull null, theme, ids, parts[2], words).takeIf { ids.isNotEmpty() }
    }.toList()

    private fun String.oneLine() = replace(Regex("""[\t\r\n]+"""), " ")
}
