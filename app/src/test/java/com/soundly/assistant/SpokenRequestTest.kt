package com.soundly.assistant

import com.soundly.ai.chat.ChatCommand
import com.soundly.ai.chat.MusicTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenRequestTest {
    @Test
    fun `asking for music without saying which is anything`() {
        assertTrue(SpokenRequest().isAnything)
        assertTrue(SpokenRequest(query = "  ", artist = "").isAnything)
        assertFalse(SpokenRequest(query = "queen").isAnything)
        assertFalse(SpokenRequest(genre = "rock").isAnything)
    }

    @Test
    fun `a song with its artist is tried before the whole phrase`() {
        val attempts = SpokenRequest("yellow coldplay", title = "Yellow", artist = "Coldplay", album = "Parachutes").attempts()
        assertEquals(ChatCommand.SingleSong("Yellow", MusicTarget.PLAY, "Coldplay"), attempts.first())
        assertTrue(attempts.size >= 2)
    }

    @Test
    fun `an unknown artist is not searched for`() {
        assertEquals(ChatCommand.SingleSong("Yellow", MusicTarget.PLAY, null), SpokenRequest("yellow", title = "Yellow", artist = "<unknown>").attempts().first())
    }

    @Test
    fun `whatever is said always ends up playing`() {
        listOf("Queen", "stop", "pausa", "siguiente", "bohemian rhapsody de queen", "play some jazz", "algo tranquilo para estudiar", "borra la cola", "qué hora es").forEach { said ->
            val attempts = SpokenRequest(said).attempts()
            assertTrue(said, attempts.isNotEmpty())
            attempts.forEach { assertEquals(said, MusicTarget.PLAY, targetOf(it)) }
        }
    }

    private fun targetOf(command: ChatCommand): MusicTarget? = when (command) {
        is ChatCommand.Music -> command.target
        is ChatCommand.SingleSong -> command.target
        is ChatCommand.Album -> command.target
        is ChatCommand.OwnPlaylist -> command.target
        is ChatCommand.SongByLyrics -> command.target
        is ChatCommand.History -> command.target
        else -> null
    }
}
