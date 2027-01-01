package com.soundly.ai.chat

import com.soundly.ai.ModelTurn
import com.soundly.ai.SoundlyAiJsonParser
import com.soundly.ai.SessionRefinement
import com.soundly.ai.SmartLocalIntentParser
import com.soundly.ai.ToolCall
import com.soundly.ai.ToolProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ChatMindTest {
    private fun command(name: String, vararg inputs: Pair<String, String>, default: MusicTarget = MusicTarget.SHOW) =
        ChatTools.toCommand(ToolCall(name, inputs.toMap()), default)

    // ── Leer lo que decide ───────────────────────────────────────────────────

    @Test
    fun readsWordsAndTools() {
        val answer = ToolProtocol.read("""```json
            {"say":"Va, algo suave para la noche.","do":[{"tool":"play_mix","idea":"noche tranquila","artists":["Zoé","Porter"],"where":"now","count":8}]}
            ```""")!!
        assertEquals("Va, algo suave para la noche.", answer.text)
        assertEquals(ToolCall("play_mix", mapOf("idea" to "noche tranquila", "artists" to "Zoé, Porter", "where" to "now", "count" to "8")), answer.calls.single())
    }

    @Test
    fun acceptsTheWaysAModelStraysFromTheFormat() {
        // Una sola herramienta sin lista, con los datos aparte, con otro nombre de campo o sin envolver.
        val expected = listOf(ToolCall("player", mapOf("action" to "pause")))
        assertEquals(expected, ToolProtocol.read("""{"say":"Listo","do":{"tool":"player","action":"pause"}}""")?.calls)
        assertEquals(expected, ToolProtocol.read("""{"do":[{"name":"player","arguments":{"action":"pause"}}]}""")?.calls)
        assertEquals(expected, ToolProtocol.read("""{"tool":"player","action":"pause"}""")?.calls)
        // Contesta hablando, sin más.
        assertEquals("¡Hola! ¿Qué tal tu día?", ToolProtocol.read("¡Hola! ¿Qué tal tu día?")?.text)
        // Se quedó sin espacio a mitad de la segunda.
        val cut = ToolProtocol.read("""{"say":"Van las dos","do":[{"tool":"play_song","title":"Soñé"},{"tool":"play_so""")!!
        assertEquals("Soñé", cut.calls.first().inputs["title"])
        assertNull(ToolProtocol.read("  "))
        assertNull(ToolProtocol.read("""{"do":[]}"""))
    }

    @Test
    fun theNameOfAToolIsNotAnInput() {
        val call = ToolProtocol.read("""{"do":[{"name":"my_playlists","arguments":{"action":"list"}}]}""")!!.calls.single()
        assertEquals(mapOf("action" to "list"), call.inputs)
    }

    // ── De lo que pide a lo que se hace ──────────────────────────────────────

    @Test
    fun anIdeaKeepsWhoToPlayAndWhatToLeaveOut() {
        val music = command("play_mix", "idea" to "algo para cocinar", "artists" to "Zoé, Porter, Porter", "title" to "Cocina con ritmo", "avoid" to "reggaetón", "where" to "now")
            as ChatCommand.Music
        assertEquals(MusicTarget.PLAY, music.target)
        assertEquals(MusicIdeas(listOf("Zoé", "Porter"), "Cocina con ritmo"), music.ideas)
        assertTrue(SmartLocalIntentParser.parseSessionPlan(music.request).run { excludedKeywords + excludedGenres }.any { "reggaeton" in it })
    }

    @Test
    fun namedArtistsAreNotIdeas() {
        val music = command("play_artist", "names" to "Queen, Coldplay", "wish" to "tristes", "count" to "12", "where" to "queue") as ChatCommand.Music
        assertEquals(listOf("Queen", "Coldplay"), music.names)
        assertEquals("tristes", music.rest)
        assertEquals(12, music.count)
        assertEquals(MusicTarget.QUEUE, music.target)
        assertNull(music.ideas)
    }

    @Test
    fun withoutAPlaceItGoesWhereItMakesSense() {
        assertEquals(MusicTarget.UP_NEXT, (command("play_song", "title" to "Soñé", default = MusicTarget.UP_NEXT) as ChatCommand.SingleSong).target)
        assertEquals(MusicTarget.SHOW, (command("play_song", "title" to "Soñé", "where" to "wherever") as ChatCommand.SingleSong).target)
    }

    @Test
    fun understandsTheRestOfItsTools() {
        assertEquals(ChatCommand.Pause, command("player", "action" to "pause"))
        assertEquals(ChatCommand.SleepTimer(30), command("sleep_timer", "minutes" to "30.0"))
        assertEquals(ChatCommand.CancelSleepTimer, command("sleep_timer", "minutes" to "0"))
        assertEquals(ChatCommand.Refine("", SessionRefinement.CALMER), command("adjust", "change" to "calmer"))
        assertEquals(ChatCommand.Refine("más rock", null), command("adjust", "change" to "other", "wish" to "más rock"))
        assertEquals(ChatCommand.DirectAbout("rock de los 90"), command("direct", "action" to "start", "wish" to "rock de los 90"))
        assertEquals(ChatCommand.ChangeTheme, command("direct", "action" to "change_theme"))
        assertEquals(ChatCommand.Remember("reggaetón", liked = false), command("remember", "name" to "reggaetón", "feeling" to "never_play"))
        assertEquals(ChatCommand.History(Period.YESTERDAY, isTop = true, MusicTarget.SHOW), command("history", "period" to "yesterday", "most_played" to "yes"))
        assertEquals(ChatCommand.Album("Zoé", mayBeArtist = true, latest = true), command("play_album", "artist" to "Zoé"))
        assertEquals(ChatCommand.Talk(TalkKind.IN_DANGER), command("get_help"))
        val playlist = command("make_playlist", "idea" to "correr", "name" to "Kilómetros", "artists" to "Muse, Zoé") as ChatCommand.Music
        assertEquals("Kilómetros", playlist.playlist?.name)
    }

    @Test
    fun deletingAlwaysAsksFirst() {
        assertEquals(ChatCommand.DeletePlaylist("Viaje", isConfirmed = false), command("my_playlists", "action" to "delete", "name" to "Viaje", "confirmed" to "true"))
    }

    @Test
    fun ignoresWhatDoesNotExistOrIsIncomplete() {
        assertNotNull(command("playSong", "title" to "Soñé"))
        assertNotNull(command("play_songs", "title" to "Soñé"))
        assertNull(command("play", "title" to "Soñé"))
        assertNull(command("format_phone"))
        assertNull(command("play_song", "artist" to "Zoé"))
        assertNull(command("player", "action" to "explode"))
        assertNull(command("sleep_timer", "minutes" to "99999"))
        assertNull(command("my_playlists", "action" to "delete"))
    }

    // ── Cuándo piensa ────────────────────────────────────────────────────────

    private fun isPlain(text: String, question: ChatQuestion? = null) =
        ChatMind.isPlain(ChatCommandParser.parse(text, ChatContext(question = question)), text, isAnswer = question != null)

    @Test
    fun exactOrdersDoNotWaitForTheModel() {
        listOf("pausa", "siguiente", "sube el volumen", "apaga la música en 20 minutos", "qué sigue", "deshaz").forEach { assertTrue(it, isPlain(it)) }
    }

    @Test
    fun everythingElseIsThoughtOut() {
        listOf("pon algo para cocinar", "estoy triste", "hola", "pon música", "¿qué opinas del jazz?", "me siento raro hoy y no sé qué escuchar", "quiero algo como lo que pondrías en una cena")
            .forEach { assertFalse(it, isPlain(it)) }
    }

    @Test
    fun aShortAnswerGoesWithItsQuestion() {
        val asked = ChatQuestion.Artist("Soñé", listOf("Zoé", "Kany García"), MusicTarget.PLAY)
        assertTrue(isPlain("Zoé", asked))
        assertTrue(isPlain("sí", ChatQuestion.Offer(ChatCommand.Direct)))
    }

    @Test
    fun aCryForHelpNeverDependsOnTheModel() = assertTrue(isPlain("me quiero morir"))

    @Test
    fun sayingItIsNotDoingIt() {
        assertTrue(ChatMind.isRequest(ChatCommand.Music("zoé", target = MusicTarget.PLAY)))
        assertFalse(ChatMind.isRequest(ChatCommand.Music("mi día")))
        assertFalse(ChatMind.isRequest(ChatCommand.Question))
    }

    // ── Lo que se le cuenta ──────────────────────────────────────────────────

    @Test
    fun turnsAlternateAndStartWithThePerson() {
        val turns = ChatMind.alternating(listOf(ModelTurn(false, "¡Hola!"), ModelTurn(true, "pon algo"), ModelTurn(true, "tranquilo"), ModelTurn(false, "Va"), ModelTurn(true, "otra")))
        assertEquals(listOf(ModelTurn(true, "pon algo\ntranquilo"), ModelTurn(false, "Va")), turns)
    }

    @Test
    fun theSceneFitsInTheModel() {
        val names = List(10) { "Artista número $it" }
        val scene = ChatScene(LocalDateTime.of(2026, 12, 26, 21, 5), userName = "Jo", playing = "Soñé – Zoé", isPlaying = true, upcoming = names.take(3), loved = names, avoided = names, playlists = names)
        val text = ChatMind.describe(scene, "pon algo")
        assertTrue("Saturday, 21:05" in text)
        assertTrue(text.endsWith("## They say\npon algo"))
        val instructions = ChatMind.instructions(spanish = true)
        assertTrue("${instructions.split(Regex("\\s+")).size} palabras", instructions.split(Regex("\\s+")).size <= 175)
        // Unas 4 letras por token: con la conversación y la respuesta tiene que caber en 4000.
        val everything = instructions + ToolProtocol.explain(ChatTools.all) + text
        assertTrue("${everything.length} letras", everything.length < 7_500)
    }

    @Test
    fun saysOnlyWhatCanBeShown() {
        assertEquals("Va, algo suave.", ChatMind.spoken("\"Va,\n algo suave.\" [Noche: Soñé – Zoé]"))
        assertNull(ChatMind.spoken("""{"say":"hola"""))
        assertNull(ChatMind.spoken("Uso play_mix para eso"))
        assertNull(ChatMind.spoken(""))
    }

    @Test
    fun ideasNeverBringBackWhatWasLeftOut() {
        val plan = SmartLocalIntentParser.parseSessionPlan("rock en español sin Maná")
        val ideas = SoundlyAiJsonParser.applyIdeas(plan, listOf("Maná", "Caifanes"), name = "Noche de rock")!!
        assertEquals(listOf("Caifanes"), ideas.suggestedArtists)
        assertEquals("Noche de rock", ideas.title)
    }
}
