package com.soundly.assistant

import com.soundly.ai.chat.ChatCommand
import com.soundly.ai.chat.ChatCommandParser
import com.soundly.ai.chat.MusicTarget

/**
 * Lo que el asistente entendió de "pon … en Soundly". A veces trae cada dato por separado y a veces solo la
 * frase; lo que no venga va vacío o nulo.
 */
internal data class SpokenRequest(
    val query: String = "",
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val playlist: String? = null,
    val genre: String? = null,
) {
    /** No pide nada en concreto: "pon música en Soundly". */
    val isAnything: Boolean get() = listOf(query, title, artist, album, playlist, genre).all { it.isNullOrBlank() }

    /** Lo que se puede intentar, de lo más concreto a lo más abierto: si lo primero no existe, vale lo siguiente. */
    fun attempts(): List<ChatCommand> {
        val title = title.known()
        val artist = artist.known()
        val album = album.known()
        val said = query.known()
        return buildList {
            when {
                title != null -> add(ChatCommand.SingleSong(title, MusicTarget.PLAY, artist))
                album != null -> add(ChatCommand.Album(listOfNotNull(album, artist).joinToString(" de "), target = MusicTarget.PLAY))
                playlist.known() != null -> add(ChatCommand.OwnPlaylist(playlist.known(), MusicTarget.PLAY, fallback = null))
                artist != null -> add(about(artist))
                genre.known() != null -> add(ChatCommand.Music(genre.known().orEmpty(), target = MusicTarget.PLAY))
            }
            if (said != null) add(understand(said)) else listOfNotNull(title ?: album ?: playlist.known(), artist).takeIf { it.isNotEmpty() }?.let { add(understand(it.joinToString(" de "))) }
        }.distinct()
    }

    companion object {
        private fun String?.known(): String? = this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true) }

        private fun about(name: String) = ChatCommand.Music(name, names = listOf(name), subject = name, target = MusicTarget.PLAY)

        /**
         * Una frase suelta es siempre música que poner: "Stop" es una canción y no una orden, porque las
         * órdenes del reproductor llegan por otro camino.
         */
        fun understand(text: String): ChatCommand =
            music(text, needsVerb = true) ?: music("pon $text", needsVerb = false)
                ?: ChatCommand.Music(text, names = ChatCommandParser.namesIn(text), subject = text, target = MusicTarget.PLAY)

        /** Con [needsVerb] solo vale si la frase ya pedía que sonara ("play Queen"). */
        private fun music(text: String, needsVerb: Boolean): ChatCommand? = when (val command = ChatCommandParser.parse(text).singleOrNull()) {
            is ChatCommand.Music -> command.takeIf { !needsVerb || it.target == MusicTarget.PLAY }?.copy(target = MusicTarget.PLAY, playlist = null)
            is ChatCommand.SingleSong -> command.takeIf { !needsVerb || it.target == MusicTarget.PLAY }?.copy(target = MusicTarget.PLAY)
            is ChatCommand.Album -> command.takeIf { !needsVerb || it.target == MusicTarget.PLAY }?.copy(target = MusicTarget.PLAY, playlist = null)
            is ChatCommand.OwnPlaylist -> command.takeIf { !needsVerb || it.target == MusicTarget.PLAY }?.copy(target = MusicTarget.PLAY)
            is ChatCommand.SongByLyrics -> command.copy(target = MusicTarget.PLAY)
            is ChatCommand.History -> command.copy(target = MusicTarget.PLAY)
            is ChatCommand.Feeling -> ChatCommand.Music(command.request, target = MusicTarget.PLAY)
            else -> null
        }
    }
}
