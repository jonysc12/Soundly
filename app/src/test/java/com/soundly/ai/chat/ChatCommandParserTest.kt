package com.soundly.ai.chat

import com.soundly.ai.PlaylistRequest
import com.soundly.ai.SessionRefinement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** El chat entiende lo que se le pide tal como lo diría una persona, con acentos o dictado sin ellos. */
class ChatCommandParserTest {

    private val withResult = ChatContext(hasResult = true)
    private val inQueue = ChatContext(fromQueue = true)

    private fun parse(text: String, context: ChatContext = ChatContext()): ChatCommand =
        ChatCommandParser.parse(text, context).also { assertEquals("$text -> $it", 1, it.size) }.first()

    private fun assertAll(expected: ChatCommand, vararg phrases: String, context: ChatContext = ChatContext()) =
        phrases.forEach { assertEquals(it, listOf(expected), ChatCommandParser.parse(it, context)) }

    private fun music(text: String, context: ChatContext = ChatContext()): ChatCommand.Music {
        val command = parse(text, context)
        assertTrue("$text -> $command", command is ChatCommand.Music)
        return command as ChatCommand.Music
    }

    // ── Reproductor ──────────────────────────────────────────────────────────

    @Test
    fun playerControls() {
        assertAll(ChatCommand.Pause, "pausa", "Pausa la música", "ponle pausa", "pon pausa", "detén la música", "para", "Para la música", "stop", "puedes pausar la canción?", "apaga la música")
        assertAll(ChatCommand.Resume(), "play", "Dale play", "reproduce", "continúa", "sigue con la música".replace("con ", ""), "quita la pausa", "resume", "pon la música")
        assertAll(ChatCommand.Resume(lastResult = true), "ponla", "Reprodúcelas", "play it", "Ponlas ya")
        assertAll(ChatCommand.Next, "siguiente", "la siguiente", "Pasa a la siguiente canción", "cambia de canción", "sáltala".replace("sáltala", "saltala"), "otra canción", "quita esta canción", "next", "skip this song", "pon la siguiente")
        assertAll(ChatCommand.Previous, "anterior", "pon la anterior", "regresa la canción", "la canción anterior", "previous song")
        assertAll(ChatCommand.Shuffle(true), "aleatorio", "pon en aleatorio", "activa el modo aleatorio", "mezcla la cola", "shuffle")
        assertAll(ChatCommand.Shuffle(false), "quita el aleatorio", "desactiva el modo aleatorio")
        assertAll(ChatCommand.Repeat(RepeatKind.ONE), "repite esta canción", "repítela", "ponla en bucle")
        assertAll(ChatCommand.Repeat(RepeatKind.ALL), "repite la lista", "repite todo")
        assertAll(ChatCommand.Repeat(RepeatKind.OFF), "deja de repetir", "quita el bucle")
        assertAll(ChatCommand.Volume(true), "súbele al volumen", "súbele", "sube el volumen")
        assertAll(ChatCommand.Volume(false), "bájale", "baja un poco el volumen")
        assertAll(ChatCommand.NowPlaying, "¿Qué canción es esta?", "qué está sonando", "quién canta esto", "cómo se llama esta canción", "what's playing")
        assertAll(ChatCommand.Like(true), "me gusta esta canción", "dale me gusta", "Me encanta esta", "agrégala a mis favoritas", "I love this song")
        assertAll(ChatCommand.Like(false), "ya no me gusta esta canción", "quítala de mis favoritas")
        assertAll(ChatCommand.DislikeCurrent, "no me gusta esta canción", "no me gusta", "odio esta canción")
        assertAll(ChatCommand.Undo, "deshazlo", "Deshacer", "undo")
    }

    // ── Dirigir ──────────────────────────────────────────────────────────────

    @Test
    fun directing() {
        assertAll(
            ChatCommand.Direct, "dirige", "Dirige tú", "dirígeme la música", "dirigir", "Quiero que dirijas", "modo dirigir", "Activa el modo dirigir", "pon el modo DJ",
            "modo dj", "sé mi DJ", "DJ", "Encárgate de la música", "encárgate tú", "you direct", "Be my DJ", "direct the music", "turn on DJ mode",
        )
        assertAll(ChatCommand.StopDirecting, "deja de dirigir", "Para de dirigir", "ya no dirijas", "sal del modo dj", "quita el modo dirigir", "stop directing", "Turn off DJ mode")
        // Hay artistas que se llaman así.
        listOf("DJ Snake", "pon a DJ Snake", "pon algo de DJ Khaled").forEach { assertTrue(it, parse(it) is ChatCommand.Music) }
    }

    @Test
    fun whileDirecting() {
        val directing = ChatContext(fromQueue = true, isDirecting = true)
        assertAll(ChatCommand.ChangeTheme, "otro tema", "Cambia de tema", "pon otra cosa", "algo diferente", "siguiente tema", "another theme", "Something else", "change the theme", context = directing)
        assertAll(ChatCommand.StopDirecting, "terminar", "Termina", "ya termina", "yo sigo", "end", context = directing)
        assertAll(ChatCommand.Speak(true), "háblame", "usa tu voz", "talk to me", context = directing)
        assertAll(ChatCommand.Speak(false), "cállate", "no hables", "deja de hablar", "stop talking", context = directing)
        // Lo de siempre sigue siendo lo de siempre.
        assertAll(ChatCommand.Next, "siguiente", "otra canción", context = directing)
        assertAll(ChatCommand.Pause, "pausa", "para la música", context = directing)
        assertEquals(listOf("Zoé"), music("pon algo de Zoé", directing).names)
        assertTrue(parse("otro tema") != ChatCommand.ChangeTheme)
    }

    /** Frases que no se tuvieron en cuenta al escribir el analizador: se cuentan juntas las que se entienden mal. */
    @Test
    fun directingInOtherWords() {
        val directing = ChatContext(fromQueue = true, isDirecting = true, hasResult = true)
        val wrong = ArrayList<String>()
        fun check(context: ChatContext, expected: ChatCommand, vararg phrases: String) = phrases.forEach { text ->
            val got = ChatCommandParser.parse(text, context)
            if (got != listOf(expected)) wrong += "$text -> $got"
        }
        fun checkMusic(context: ChatContext, name: String, vararg phrases: String) = phrases.forEach { text ->
            val got = ChatCommandParser.parse(text, context)
            if ((got.singleOrNull() as? ChatCommand.Music)?.names != listOf(name)) wrong += "$text -> $got"
        }
        check(
            ChatContext(), ChatCommand.Direct, "empieza a dirigir", "dirígelo tú", "ponte de DJ", "quiero que seas mi DJ", "pon el DJ", "Pon tú la música", "tú eliges la música",
            "Dirige la música de la fiesta", "quiero que tú dirijas", "que dirija Elise", "ponte a dirigir", "sé tú el DJ", "hazme de DJ", "actúa como mi DJ", "dirige un rato",
            "dirige por favor", "Oye Elise, dirige tú", "Oye Soundly, dirige tú", "ahora dirige tú", "tú pon la música", "start directing", "you pick the music", "you be the DJ", "let Elise DJ", "hazte cargo",
        )
        check(ChatContext(), ChatCommand.StopDirecting, "deja de dirigir ya", "ya no quiero que dirijas", "no dirijas", "apaga el modo DJ")
        check(ChatContext(), ChatCommand.Resume(), "pon la música")
        checkMusic(ChatContext(), "Zoé", "pon la música de Zoé", "otro tema de Zoé", "otra canción de Zoé", "otra de Zoé")
        checkMusic(ChatContext(), "DJ Tiësto", "pon DJ Tiësto", "canciones de DJ Tiësto")
        check(
            directing, ChatCommand.ChangeTheme, "Cambia el tema", "otro", "qué aburrido", "cambia de rollo", "cámbiame el tema", "cambia de onda", "ponme otra cosa",
            "ya me aburrió", "vamos a otro tema", "siguiente sección", "change it", "new theme",
        )
        check(directing, ChatCommand.StopDirecting, "salir", "Quiero elegir yo", "termina ya", "yo elijo", "I'll pick", "I'm done")
        check(directing, ChatCommand.Why, "¿De qué va este tema?", "what's this theme about?", "¿por qué esta?")
        check(directing, ChatCommand.Speak(false), "no me hables", "quita tu voz", "mute yourself")
        check(directing, ChatCommand.Speak(true), "activa la voz", "quiero oírte")
        check(directing, ChatCommand.Next, "siguiente", "cambia", "otra", "skip")
        check(directing, ChatCommand.WhatsNext, "qué sigue", "qué tema sigue")
        check(directing, ChatCommand.NowPlaying, "qué tema es este", "quién canta esto")
        check(directing, ChatCommand.Like(true), "me gusta este tema", "me gusta")
        check(directing, ChatCommand.DislikeCurrent, "no me gusta este tema")
        checkMusic(directing, "Zoé", "pon a Zoé", "ahora pon Zoé", "otro tema de Zoé", "pon algo de Zoé")
        assertEquals(wrong.joinToString("\n"), 0, wrong.size)
        assertEquals(listOf(ChatCommand.Direct, ChatCommand.Volume(true)), ChatCommandParser.parse("pon el modo dirigir y súbele", ChatContext()))
    }

    @Test
    fun everyDirectorButtonCanAlsoBeWritten() {
        listOf("values-es", "values").forEach { folder ->
            val xml = java.io.File("src/main/res/$folder/strings.xml").readText()
            fun text(name: String) = Regex("""name="soundly_chat_dj_$name">([^<]+)<""").find(xml)!!.groupValues[1]
            val directing = ChatContext(isDirecting = true)
            assertEquals(ChatCommand.ChangeTheme, parse(text("other_theme"), directing))
            assertEquals(ChatCommand.StopDirecting, parse(text("end"), directing))
        }
    }

    // ── Temporizador ─────────────────────────────────────────────────────────

    @Test
    fun sleepTimer() {
        mapOf(
            "pon un temporizador de 30 minutos" to 30,
            "Temporizador de media hora" to 30,
            "apaga la música en 20 minutos" to 20,
            "para la música en 45 min" to 45,
            "apágala en una hora" to 60,
            "temporizador de hora y media" to 90,
            "temporizador de una hora y 20 minutos" to 80,
            "ponme un temporizador de cuarenta y cinco minutos" to 45,
            "que se apague en un cuarto de hora" to 15,
            "temporizador 2 horas" to 120,
            "set a sleep timer for 15 minutes" to 15,
            "turn off the music in half an hour" to 30,
        ).forEach { (text, minutes) -> assertEquals(text, ChatCommand.SleepTimer(minutes), parse(text)) }

        assertAll(ChatCommand.CancelSleepTimer, "cancela el temporizador", "quita el temporizador", "apaga el timer", "cancel the timer")
        assertAll(ChatCommand.SleepAtEndOfSong, "apaga la música cuando termine esta canción", "temporizador al terminar la canción", "páusala al acabar esta")
        assertAll(ChatCommand.SleepTimerStatus, "¿cuánto le queda al temporizador?", "cuánto falta para que se apague")
        assertAll(ChatCommand.AskSleepTimer, "pon un temporizador", "temporizador")
    }

    @Test
    fun timerQuestionUnderstandsAShortAnswer() {
        val asked = ChatContext(question = ChatQuestion.Timer)
        assertEquals(ChatCommand.SleepTimer(20), parse("20", asked))
        assertEquals(ChatCommand.SleepTimer(60), parse("una hora", asked))
        assertEquals(ChatCommand.SleepTimer(15), parse("en 15 minutos", asked))
        assertEquals(ChatCommand.SleepAtEndOfSong, parse("Al terminar la canción", asked))
        // Cambiar de tema no debe leerse como un tiempo.
        assertEquals(listOf("Queen"), music("pon Queen", asked).names)
    }

    @Test
    fun musicThatMentionsTimeIsNotATimer() {
        listOf("música para dormir de 30 minutos", "música para dormir", "para correr 40 minutos", "canciones de una hora para estudiar")
            .forEach { music(it) }
    }

    // ── Cola ─────────────────────────────────────────────────────────────────

    @Test
    fun clearsTheQueue() = assertAll(
        ChatCommand.ClearQueue,
        "limpia la cola", "Limpia la lista de siguiente", "limpiar la lista de siguientes", "vacía la cola", "borra la cola",
        "quita todo lo que sigue", "limpia todo", "borra las siguientes canciones".replace("siguientes canciones", "siguientes"),
        "elimina todas las canciones de la cola", "clear the queue",
    )

    @Test
    fun addsToTheQueue() {
        val queen = music("agrega canciones de Queen a la cola")
        assertEquals(listOf("Queen"), queen.names)
        assertEquals(MusicTarget.QUEUE, queen.target)

        val few = music("Añade 3 canciones de Soda Stereo a la lista de siguiente")
        assertEquals(3, few.count)
        assertEquals(listOf("Soda Stereo"), few.names)
        assertEquals(MusicTarget.QUEUE, few.target)

        assertEquals(MusicTarget.QUEUE, music("pon algo de Zoé después de esta").target)
        assertEquals(ChatCommand.More(null, toQueue = true), parse("añade más canciones a la cola"))
        assertEquals(ChatCommand.More(10, toQueue = true), parse("agrega 10 canciones más"))
    }

    @Test
    fun removesAnArtist() {
        assertEquals(ChatCommand.Remove("Maná", fromQueue = false), parse("quita a Maná"))
        assertEquals(ChatCommand.Remove("Maná", fromQueue = true), parse("quita las canciones de Maná de la cola"))
        assertEquals(ChatCommand.Remove("Bad Bunny", fromQueue = false), parse("saca todo lo de Bad Bunny", withResult))
    }

    @Test
    fun moreLikeWhatIsPlaying() {
        assertAll(
            ChatCommand.MoreLikeCurrent(),
            "más canciones como esta", "Más como esta", "pon más como la que está sonando", "algo parecido a lo que suena",
            "agrega más canciones como la que está sonando", "más así", "canciones similares a esta", "more like this",
            "quiero canciones como la canción actual".replace("canción actual", "actual"),
        )
        assertEquals(ChatCommand.MoreLikeCurrent(count = 5), parse("agrega 5 canciones como esta"))
        assertAll(ChatCommand.MoreLikeCurrent(sameArtist = true), "más de este artista", "pon más canciones de ella", "more by this artist")
        val playlist = parse("crea una playlist con canciones como esta") as ChatCommand.MoreLikeCurrent
        assertTrue(playlist.playlist != null)
    }

    // ── Artistas, discos y canciones ─────────────────────────────────────────

    @Test
    fun oneArtist() {
        listOf("pon a Queen", "pon música de Queen", "reproduce Queen", "quiero escuchar a Queen", "ponme canciones de Queen por favor", "Play Queen").forEach {
            val command = music(it)
            assertEquals(it, listOf("Queen"), command.names)
            assertEquals(it, MusicTarget.PLAY, command.target)
        }
        assertEquals(MusicTarget.SHOW, music("canciones de Queen").target)
        assertEquals(listOf("La Oreja de Van Gogh"), music("lo mejor de La Oreja de Van Gogh").names)
        assertEquals(listOf("Mägo de Oz"), music("pon Mägo de Oz").names)
        assertEquals(listOf("Sin Bandera"), music("canciones de Sin Bandera").names)
        val sad = music("canciones tristes de Queen para llorar")
        assertEquals(listOf("Queen"), sad.names)
        assertTrue(sad.rest, sad.rest.contains("tristes"))
    }

    @Test
    fun twoArtistsBecomeAPlaylist() {
        listOf(
            "crea una playlist de Queen y Coldplay",
            "Hazme una lista de reproducción con canciones de Queen y Coldplay",
            "mezcla canciones de Queen y Coldplay en una playlist",
            "canciones de Queen y Coldplay y guárdalas como playlist",
        ).forEach {
            val command = music(it)
            assertEquals(it, listOf("Queen", "Coldplay"), command.names)
            assertTrue(it, command.playlist != null)
            assertEquals(it, MusicTarget.SHOW, command.target)
        }
        assertEquals(listOf("Queen", "Coldplay", "Muse"), music("mezcla de Queen, Coldplay y Muse").names)
        assertEquals(listOf("Camila", "Sin Bandera"), music("canciones de Camila y Sin Bandera").names)
        val named = music("crea una playlist de Zoé y Caifanes que se llama Roadtrip")
        assertEquals("Roadtrip", named.playlist?.name)
        assertEquals(listOf("Zoé", "Caifanes"), named.names)
        // El dúo completo queda en "subject" para comprobar antes si es un solo artista.
        assertEquals("Simon y Garfunkel", music("canciones de Simon y Garfunkel").subject)
        assertEquals(MusicTarget.PLAY, music("crea una playlist de Queen y Coldplay y ponla").target)
    }

    @Test
    fun albums() {
        assertEquals(ChatCommand.Album("Parachutes de Coldplay", target = MusicTarget.PLAY), parse("pon el álbum Parachutes de Coldplay"))
        assertEquals(ChatCommand.Album("Un verano sin ti", target = MusicTarget.SHOW), parse("el disco Un verano sin ti"))
        assertEquals(ChatCommand.Album("Queen", mayBeArtist = true, target = MusicTarget.PLAY), parse("ponme un disco de Queen"))
        assertEquals(ChatCommand.Album("Rosalía", mayBeArtist = true, latest = true, target = MusicTarget.PLAY), parse("pon el último álbum de Rosalía"))
        assertEquals(ChatCommand.Album("A Night at the Opera by Queen", target = MusicTarget.PLAY), parse("play the album A Night at the Opera by Queen"))
    }

    @Test
    fun singleSongs() {
        assertEquals(ChatCommand.SingleSong("Bohemian Rhapsody", MusicTarget.PLAY), parse("pon la canción Bohemian Rhapsody"))
        assertEquals(ChatCommand.SingleSong("Soñé de Zoé", MusicTarget.PLAY), parse("reproduce la canción Soñé de Zoé"))
        assertEquals("Bohemian Rhapsody de Queen", music("pon Bohemian Rhapsody de Queen").subject)
    }

    @Test
    fun ambientRequestsNameNobody() {
        listOf(
            "pon algo que me guste", "pon música", "rock en español", "canciones de los 80", "música para estudiar", "algo tranquilo",
            "canciones de amor", "música de fiesta", "crea una playlist para viajar", "canciones de moda", "música para correr y entrenar",
        ).forEach { assertEquals(it, emptyList<String>(), music(it).names) }
    }

    /** Frases de prueba que al principio se entendían mal. */
    @Test
    fun trickyEverydayPhrases() {
        // "La siguiente" es una canción; "lo siguiente" es la lista entera.
        assertAll(ChatCommand.RemoveNext, "quita la siguiente", "borra la próxima canción")
        assertAll(ChatCommand.SleepTimer(20), "deja de sonar en 20 minutos", "apágate en 20 minutos", "me voy a dormir en 20 minutos")
        assertAll(ChatCommand.AskSleepTimer, "apaga la música más tarde")
        assertAll(ChatCommand.Volume(false), "bájale tantito", "bájale un poco más")
        assertAll(ChatCommand.NowPlaying, "qué grupo es este")
        assertAll(ChatCommand.Remember("Shakira", liked = false), "no quiero escuchar a Shakira")
        assertAll(ChatCommand.DislikeCurrent, "no quiero escuchar esta canción")
        listOf("ponme una de Juan Gabriel", "pon otra canción de Juan Gabriel").forEach {
            assertEquals(it, listOf("Juan Gabriel"), music(it).names)
            assertEquals(it, 1, music(it).count)
        }
        val later = music("pon después Bohemian Rhapsody")
        assertEquals(listOf("Bohemian Rhapsody"), later.names)
        assertEquals(MusicTarget.QUEUE, later.target)
        listOf("sonidos de lluvia", "música en vivo").forEach { assertEquals(it, emptyList<String>(), music(it).names) }
        assertEquals(ChatCommand.Thanks, parse("sí"))
        assertEquals(ChatCommand.Like(true), parse("me gusta"))
    }

    @Test
    fun playlistNamesKeepTheirLastWord() {
        assertEquals("Prueba Elise", music("crea una playlist de Queen y Coldplay llamada Prueba Elise").playlist?.name)
        assertEquals("Viaje", music("crea una playlist de Queen llamada Viaje, por favor").playlist?.name)
        assertEquals(ChatCommand.Pause, parse("pausa elise"))
    }

    @Test
    fun herNameIsNotTakenFromTheMusic() {
        listOf("pausa, Elise", "Oye Elise, pausa", "pausa elisa", "para, Elise", "ya para Elise").forEach { assertEquals(it, ChatCommand.Pause, parse(it)) }
        listOf("pon Für Elise", "pon Para Elise", "pon Para Elisa", "pon algo de Elise", "pon la canción Para Elisa", "Elise, pon Para Elisa", "Oye Elise, pon Für Elise", "Para Elisa").forEach {
            val understood = parse(it).toString().lowercase()
            assertTrue("$it -> $understood", "elis" in understood)
        }
        listOf("pon algo de Queen, Elise", "Elise, pon algo de Queen").forEach { assertEquals(it, listOf("Queen"), music(it).names) }
    }

    @Test
    fun moreOfSomeoneIsANewRequest() {
        listOf("más de Queen", "pon más de Queen", "quiero más canciones de Queen", "algo más de Queen").forEach {
            assertEquals(it, listOf("Queen"), music(it, withResult).names)
        }
        assertEquals(MusicTarget.PLAY, music("Hola, pon a Queen").target)
    }

    // ── Preguntas ────────────────────────────────────────────────────────────

    @Test
    fun vagueRequestsAreAskedAbout() {
        assertAll(ChatCommand.Ask(ChatQuestion.Song(MusicTarget.PLAY)), "pon una canción", "quiero escuchar una canción", "ponme una rola", "canciones de un artista", "play a song")
        assertAll(ChatCommand.Ask(ChatQuestion.Album(MusicTarget.PLAY)), "pon un disco", "quiero un álbum de un artista")
        assertAll(ChatCommand.Ask(ChatQuestion.Playlist(PlaylistRequest())), "crea una playlist", "hazme una lista de reproducción")
        assertEquals(ChatCommand.Ask(ChatQuestion.Playlist(PlaylistRequest("Fiesta"))), parse("crea una playlist llamada Fiesta"))
        // Con algo concreto no se pregunta nada.
        assertEquals(1, music("pon una canción de Queen").count)
        assertEquals(ChatCommand.SingleSong("Yellow", MusicTarget.PLAY), parse("pon la canción Yellow"))
        assertTrue(music("crea una playlist de rock").playlist != null)
        assertEquals(MusicTarget.PLAY, music("pon algo").target)
    }

    @Test
    fun theArtistOfASongCanBeAnswered() {
        val asked = ChatContext(question = ChatQuestion.Artist("Yellow", listOf("Coldplay", "Nate & Kalynn"), MusicTarget.PLAY))
        fun answer(artist: String) = ChatCommand.SingleSong("Yellow", MusicTarget.PLAY, artist)
        assertAll(answer("Coldplay"), "Coldplay", "de coldplay", "la de Coldplay", "cualquiera", "la más famosa", "la original", context = asked)
        assertAll(answer("Nate & Kalynn"), "Kalynn", "la versión de Nate & Kalynn", context = asked)
        assertAll(answer("Juanes"), "Juanes", "la de Juanes", context = asked)
        // Se puede cambiar de tema sin contestar.
        assertEquals(ChatCommand.Pause, parse("pausa", asked))
        assertEquals(listOf("Queen"), music("pon Queen", asked).names)
        assertEquals("rock", music("pon rock", asked).request)
        // Si ya se puso una, solo se corrige cuando se dice de quién era.
        val played = ChatContext(question = ChatQuestion.Artist("Yellow", listOf("Coldplay", "Nate & Kalynn"), MusicTarget.PLAY, isOpen = false))
        assertAll(answer("Nate & Kalynn"), "no, la de Kalynn", context = played)
        assertEquals(listOf("Juanes"), music("Juanes", played).names)
        assertEquals(ChatCommand.Pause, parse("pausa", played))
    }

    @Test
    fun whatToPlayCanBeAnswered() {
        val song = ChatContext(question = ChatQuestion.Song(MusicTarget.PLAY))
        assertEquals(MusicTarget.PLAY, music("Queen", song).target)
        assertEquals(listOf("Queen"), music("Queen", song).names)
        assertEquals("", music("la que sea", song).request)
        assertEquals(ChatCommand.Next, parse("siguiente", song))
        val album = ChatContext(question = ChatQuestion.Album(MusicTarget.PLAY))
        assertEquals(ChatCommand.Album("Coldplay", mayBeArtist = true, target = MusicTarget.PLAY), parse("Coldplay", album))
        val playlist = ChatContext(question = ChatQuestion.Playlist(PlaylistRequest("Fiesta"), count = 15), hasResult = true)
        music("Queen y Coldplay", playlist).let {
            assertEquals(listOf("Queen", "Coldplay"), it.names)
            assertEquals("Fiesta", it.playlist?.name)
            assertEquals(15, it.count)
        }
        assertEquals("Fiesta", music("rock para entrenar", playlist).playlist?.name)
        assertEquals("Fiesta", music("sorpréndeme", playlist).playlist?.name)
        assertEquals(PlaylistRequest("Fiesta"), (parse("más como esta", playlist) as ChatCommand.MoreLikeCurrent).playlist)
    }

    @Test
    fun aNewChatCanBeAskedFor() {
        assertAll(ChatCommand.NewChat, "chat nuevo", "Nuevo chat", "abre un chat nuevo", "limpia la conversación", "borra el chat", "nueva conversación", "clear the chat")
        assertAll(ChatCommand.ClearQueue, "limpia la lista", "limpia la cola")
    }

    // ── Conversación ─────────────────────────────────────────────────────────

    @Test
    fun refinesTheLastResult() {
        fun kind(text: String) = (parse(text, withResult) as ChatCommand.Refine).kind
        assertEquals(SessionRefinement.MORE_ENERGY, kind("más movida"))
        assertEquals(SessionRefinement.MORE_ENERGY, kind("ponla con más ritmo"))
        assertEquals(SessionRefinement.CALMER, kind("Más tranquila"))
        assertEquals(SessionRefinement.CALMER, kind("un poco más suave"))
        assertEquals(SessionRefinement.MORE_NEW, kind("más cosas nuevas"))
        assertNull(kind("sin reggaetón"))
        assertEquals(ChatCommand.Another, parse("dame otras", withResult))
        assertEquals(ChatCommand.More(null, toQueue = false), parse("dame más canciones", withResult))
        assertEquals(ChatCommand.Save(null), parse("guárdala como playlist", withResult))
        assertEquals(ChatCommand.Save("Viaje"), parse("guárdala como playlist llamada Viaje", withResult))
        assertEquals(ChatCommand.NameIt("Viaje al mar"), parse("llámala viaje al mar", withResult))
    }

    @Test
    fun fromTheQueueRequestsAreForWhatComesNext() {
        assertEquals(MusicTarget.UP_NEXT, music("rock en español", inQueue).target)
        assertEquals(MusicTarget.UP_NEXT, music("pon algo de Queen", inQueue).target)
        assertEquals(SessionRefinement.CALMER, (parse("más tranquila", inQueue) as ChatCommand.Refine).kind)
        assertEquals(MusicTarget.QUEUE, music("agrega canciones de Queen", inQueue).target)
    }

    @Test
    fun twoOrdersInOneSentence() {
        val (rock, timer) = ChatCommandParser.parse("pon rock en español y apágala en 30 minutos")
        assertEquals(MusicTarget.PLAY, (rock as ChatCommand.Music).target)
        assertEquals(ChatCommand.SleepTimer(30), timer)

        val (clear, add) = ChatCommandParser.parse("limpia la cola y agrega canciones de Queen")
        assertEquals(ChatCommand.ClearQueue, clear)
        assertEquals(listOf("Queen"), (add as ChatCommand.Music).names)
        assertEquals(MusicTarget.QUEUE, add.target)

        assertEquals(1, ChatCommandParser.parse("canciones de Queen y Coldplay").size)
    }

    @Test
    fun remembersTastes() {
        assertEquals(ChatCommand.Remember("reggaetón", liked = false), parse("no me pongas reggaetón"))
        assertEquals(ChatCommand.Remember("reggaetón", liked = false), parse("nunca me pongas nada de reggaetón"))
        assertEquals(ChatCommand.Remember("corridos", liked = false), parse("No me gustan los corridos"))
        assertEquals(ChatCommand.Remember("Maná", liked = false), parse("odio a Maná"))
        assertEquals(ChatCommand.Remember("Natalia Lafourcade", liked = true), parse("me encanta Natalia Lafourcade"))
        assertEquals(ChatCommand.Remember("Los Ángeles Azules", liked = true), parse("me gustan mucho Los Ángeles Azules"))
        assertEquals(ChatCommand.Forget("Maná"), parse("ya me gusta Maná"))
        assertEquals(ChatCommand.Forget(null), parse("olvida mis gustos"))
        assertEquals(ChatCommand.TasteSummary, parse("¿Qué sabes de mí?"))
    }

    @Test
    fun ownPlaylists() {
        assertEquals("Gym", (parse("pon mi playlist Gym") as ChatCommand.OwnPlaylist).name)
        assertNull((parse("pon mis favoritas") as ChatCommand.OwnPlaylist).name)
        assertEquals(ChatCommand.AddCurrentToPlaylist("Gym"), parse("agrega esta canción a mi playlist Gym"))
        assertTrue(parse("guarda la cola como playlist") is ChatCommand.SaveQueue)
        assertEquals(ChatCommand.SaveQueue("Domingo"), parse("guarda esta cola como playlist llamada Domingo"))
    }

    /** Tocar una sugerencia envía su texto: todas tienen que entenderse en los dos idiomas. */
    @Test
    fun everySuggestionIsUnderstood() {
        fun texts(folder: String) = java.io.File("src/main/res/$folder/strings.xml").readText().let { xml ->
            Regex("""name="soundly_chat_suggest_(\w+)">([^<]+)<""").findAll(xml)
                .associate { it.groupValues[1] to it.groupValues[2].replace("%1\$s", "Dua Lipa").replace("%2\$s", "Mon Laferte") }
        }
        val asked = ChatContext(question = ChatQuestion.Timer)
        listOf("values-es", "values").map(::texts).forEach { text ->
            fun of(name: String, context: ChatContext = ChatContext()) = parse(text.getValue(name), context)
            assertEquals(23, text.size)
            assertEquals(ChatCommand.Direct, of("direct"))
            val offered = ChatContext(question = ChatQuestion.Offer(ChatCommand.Next))
            assertEquals(ChatCommand.Next, of("yes", offered))
            assertEquals(ChatCommand.Declined, of("no", offered))
            assertEquals(ChatCommand.Undo, of("undo"))
            assertEquals(emptyList<String>(), (of("cheer_up", withResult) as ChatCommand.Music).names)
            assertEquals(listOf("Dua Lipa"), (of("continue") as ChatCommand.Music).names)
            assertEquals(Period.YESTERDAY, (of("yesterday") as ChatCommand.History).period)
            assertEquals("Dua Lipa", (of("own") as ChatCommand.OwnPlaylist).name)
            assertEquals(emptyList<String>(), (of("taste") as ChatCommand.Music).names)
            assertEquals(listOf("Dua Lipa", "Mon Laferte"), (of("mix") as ChatCommand.Music).names)
            assertTrue((of("playlist") as ChatCommand.Music).playlist != null)
            assertEquals(ChatCommand.MoreLikeCurrent(), of("like_this"))
            assertEquals(SessionRefinement.CALMER, (of("calmer", withResult) as ChatCommand.Refine).kind)
            assertEquals(SessionRefinement.MORE_ENERGY, (of("energy", inQueue) as ChatCommand.Refine).kind)
            assertEquals(ChatCommand.Another, of("others", withResult))
            assertEquals(ChatCommand.More(null, toQueue = false), of("more", withResult))
            assertEquals(ChatCommand.ClearQueue, of("clear_queue"))
            val song = ChatContext(question = ChatQuestion.Song(MusicTarget.PLAY))
            val playlist = ChatContext(question = ChatQuestion.Playlist(PlaylistRequest("Gym")))
            assertEquals(ChatCommand.Music("", target = MusicTarget.PLAY), of("surprise", song))
            listOf("taste", "workout").forEach { assertEquals(it, "Gym", (of(it, playlist) as ChatCommand.Music).playlist?.name) }
            assertEquals(ChatCommand.SleepTimer(15), of("15m", asked))
            assertEquals(ChatCommand.SleepTimer(30), of("30m", asked))
            assertEquals(ChatCommand.SleepTimer(60), of("1h", asked))
            assertEquals(ChatCommand.SleepAtEndOfSong, of("end_of_song", asked))
        }
    }

    @Test
    fun smallTalk() {
        assertAll(ChatCommand.Greeting, "hola", "¡Hola!", "Hola Elise", "Hola Elisa", "Hola Soundly", "buenas tardes")
        assertAll(ChatCommand.Thanks, "gracias", "Muchas gracias!", "ok")
        assertAll(ChatCommand.Help, "ayuda", "¿Qué puedes hacer?")
        assertAll(ChatCommand.Question, "¿cuándo nació Shakira?", "qué hora es")
        assertEquals("", music("¿Qué me recomiendas?").request)
    }
}
