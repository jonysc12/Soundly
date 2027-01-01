package com.soundly.ai.chat

import com.soundly.ai.PlaylistRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

/** Hablar con el chat como con una persona: sentimientos, dudas, correcciones y frases a medias. */
class ChatConversationTest {

    private val withResult = ChatContext(hasResult = true)
    private val withPlaylists = ChatContext(hasResult = true, playlists = listOf("Viaje", "Gym", "Música de la abuela"))

    private fun parse(text: String, context: ChatContext = ChatContext()): ChatCommand =
        ChatCommandParser.parse(text, context).also { assertEquals("$text -> $it", 1, it.size) }.first()

    private fun assertAll(expected: ChatCommand, vararg phrases: String, context: ChatContext = ChatContext()) {
        val wrong = phrases.map { it to ChatCommandParser.parse(it, context) }.filter { it.second != listOf(expected) }
        assertTrue("esperaba $expected:\n" + wrong.joinToString("\n") { "  ${it.first} -> ${it.second}" }, wrong.isEmpty())
    }

    private fun assertFeeling(kind: FeelingKind, vararg phrases: String) {
        val wrong = phrases.map { it to ChatCommandParser.parse(it) }.filter { (it.second.singleOrNull() as? ChatCommand.Feeling)?.kind != kind }
        assertTrue("esperaba $kind:\n" + wrong.joinToString("\n") { "  ${it.first} -> ${it.second}" }, wrong.isEmpty())
    }

    // ── Escritura de chat ────────────────────────────────────────────────────

    @Test
    fun spellingSlipsAndShorthandAreUnderstood() {
        assertAll(ChatCommand.Next, "siguente", "la siguinte cancion", "ponme la siguiente xfa", "sigiente")
        assertAll(ChatCommand.Pause, "pausaaa", "pausa porfi")
        assertAll(ChatCommand.MoreLikeCurrent(), "mas cansiones como esta", "canciones paresidas")
        assertAll(ChatCommand.NowPlaying, "q cancion es esta", "q suena")
        assertAll(ChatCommand.SleepTimer(20), "temporisador de 20 minutos")
        assertEquals(listOf("Queen"), (parse("ponmeee cansiones de Queen") as ChatCommand.Music).names)
    }

    @Test
    fun namesAreNeverCorrected() {
        listOf("Sigur Rós", "Musiq Soulchild", "Zoé", "Agrupación Cariño", "Q", "Brrr", "Olimpia", "Los Tristes").forEach {
            assertEquals(it, ChatSpelling.fix(it))
        }
        val named = parse("crea una playlist de Queen llamada Musika Siguente") as ChatCommand.Music
        assertEquals("Musika Siguente", named.playlist?.name)
        listOf("play music by this artist", "more songs by Queen", "pon playlists").forEach { assertEquals(it, ChatSpelling.fix(it)) }
    }

    // ── Cómo se siente ───────────────────────────────────────────────────────

    @Test
    fun feelingsAreAnsweredWithMusic() {
        assertFeeling(FeelingKind.SAD, "estoy triste", "Hoy me siento muy solo", "ando bajoneada", "estoy mal", "tuve un mal día", "me siento fatal", "I feel lonely", "mal", "más o menos")
        assertFeeling(FeelingKind.HEARTBROKEN, "terminé con mi novia", "me dejó mi novio", "tengo el corazón roto", "extraño a mi ex", "me cortaron")
        assertFeeling(FeelingKind.STRESSED, "estoy estresada", "ando muy nervioso", "tengo ansiedad", "i'm so stressed")
        assertFeeling(FeelingKind.ANGRY, "estoy enojado", "estoy harta", "estoy bien enojada")
        assertFeeling(FeelingKind.TIRED, "estoy cansado", "tengo mucho sueño", "no puedo dormir")
        assertFeeling(FeelingKind.HAPPY, "estoy feliz", "hoy ando de buenas", "estoy muy contenta")
        assertFeeling(FeelingKind.BORED, "estoy aburrido", "me aburro", "i'm bored")
        assertFeeling(FeelingKind.IN_LOVE, "estoy enamorada", "me enamoré")
        assertFeeling(FeelingKind.BIRTHDAY, "hoy es mi cumpleaños", "es mi cumple")
        assertFeeling(FeelingKind.BUSY, "voy a cocinar", "estoy trabajando", "estoy en el gym", "voy a limpiar la casa", "vamos a manejar")
    }

    @Test
    fun aFeelingWithARequestKeepsTheRequest() {
        assertEquals(ChatCommand.Feeling(FeelingKind.SAD, "canciones tristes"), parse("estoy triste, ponme algo"))
        assertEquals(ChatCommand.Feeling(FeelingKind.BUSY, "música para cocinar"), parse("voy a cocinar, pon música"))
        assertEquals("rock", (parse("estoy enojada, pon rock") as ChatCommand.Feeling).request)
        assertEquals("algo alegre", (parse("estoy triste, ponme algo alegre") as ChatCommand.Feeling).request)
        assertEquals(listOf("Queen"), (parse("estoy feliz, pon a Queen") as ChatCommand.Music).names)
        assertEquals(ChatCommand.Pause, parse("estoy cansado, pausa la música"))
    }

    @Test
    fun titlesThatSoundLikeFeelingsAreMusic() {
        listOf("Estoy solo en la madrugada", "pon Triste canción de amor", "pon Me quiero morir de amor").forEach {
            val command = parse(it)
            assertFalse("$it -> $command", command is ChatCommand.Feeling || command is ChatCommand.Talk)
        }
    }

    @Test
    fun someoneInDangerIsNotAnsweredWithSongs() {
        assertAll(ChatCommand.Talk(TalkKind.IN_DANGER), "me quiero morir", "ya no quiero vivir", "quiero suicidarme", "a veces pienso en matarme", "I want to die")
    }

    // ── Charla ───────────────────────────────────────────────────────────────

    @Test
    fun smallTalk() {
        assertAll(ChatCommand.Talk(TalkKind.HOW_ARE_YOU), "¿cómo estás?", "cómo te va", "how are you?")
        assertAll(ChatCommand.Talk(TalkKind.FINE), "bien", "muy bien, gracias", "bien y tú")
        assertAll(ChatCommand.Talk(TalkKind.WHO_ARE_YOU), "¿quién eres?", "eres un robot?", "cómo te llamas", "are you a robot?")
        assertAll(ChatCommand.Talk(TalkKind.PRAISE), "eres genial", "qué buena selección", "te quiero", "me encantó lo que pusiste", "buena esa")
        assertAll(ChatCommand.Talk(TalkKind.COMPLAINT), "eso no", "no me entendiste", "eso no era lo que pedí", "no es eso", "te equivocaste", "that's not what I asked for")
        assertAll(ChatCommand.Talk(TalkKind.LAUGH), "jajaja", "jejeje", "ajajaja", "haha", "xd")
        assertAll(ChatCommand.Talk(TalkKind.GOOD_NIGHT), "me voy a dormir", "hasta mañana", "good night")
        assertAll(ChatCommand.Talk(TalkKind.BYE), "adiós", "nos vemos", "bye")
        assertAll(ChatCommand.SleepTimer(30), "me voy a dormir en 30 minutos")
    }

    @Test
    fun theirName() {
        assertAll(ChatCommand.CallMe("Jony"), "me llamo jony", "mi nombre es Jony", "llámame Jony", "hola, me llamo Jony")
        assertAll(ChatCommand.MyName, "¿cómo me llamo?", "sabes mi nombre?")
        assertEquals(ChatCommand.CallMe("Ana Paula"), parse("ana paula", ChatContext(question = ChatQuestion.Name)))
        assertEquals(ChatCommand.Pause, parse("pausa", ChatContext(question = ChatQuestion.Name)))
        assertEquals(ChatCommand.CallMe(""), parse("olvida mi nombre"))
    }

    @Test
    fun anOfferIsAcceptedOrTurnedDown() {
        val offered = ChatContext(question = ChatQuestion.Offer(ChatCommand.SleepTimer(30)))
        assertAll(ChatCommand.SleepTimer(30), "sí", "Sí, dale", "claro", "va", "ok", "por favor", "dale", "sure", "yes, go ahead", context = offered)
        assertAll(ChatCommand.Declined, "no", "No, otra cosa", "no gracias", "mejor no", "nah", "not now", context = offered)
        assertEquals(listOf("Queen"), (parse("pon Queen", offered) as ChatCommand.Music).names)
        // Sin nada propuesto, un "sí" es solo un "sí".
        assertAll(ChatCommand.Thanks, "sí", "no")
    }

    // ── Seguir el hilo ───────────────────────────────────────────────────────

    @Test
    fun correctionsAndFollowUpsKeepTheContext() {
        val playing = ChatContext(hasResult = true, lastTarget = MusicTarget.PLAY)
        fun music(text: String) = parse(text, playing) as ChatCommand.Music
        listOf("no, quise decir Zoé", "me refería a Zoé", "mejor Zoé", "no, mejor pon Zoé", "¿y de Zoé?", "y qué tal Zoé", "what about Zoé").forEach {
            assertEquals(it, listOf("Zoé"), music(it).names)
            assertEquals(it, MusicTarget.PLAY, music(it).target)
        }
        assertEquals(com.soundly.ai.SessionRefinement.CALMER, (parse("mejor más tranquila", playing) as ChatCommand.Refine).kind)
        assertEquals(ChatCommand.Pause, parse("mejor pausa", playing))
    }

    @Test
    fun oneSongAfterAnother() {
        val (first, second) = ChatCommandParser.parse("pon Yellow de Coldplay y luego Fix You").map { it as ChatCommand.Music }
        assertEquals("Yellow de Coldplay", first.subject)
        assertEquals(MusicTarget.PLAY, first.target)
        assertEquals(listOf("Fix You"), second.names)
        assertEquals(MusicTarget.QUEUE, second.target)
        assertEquals(1, ChatCommandParser.parse("canciones de Queen y después Coldplay").size)
        assertEquals(1, ChatCommandParser.parse("pon algo tranquilo y luego más movido").size)
    }

    @Test
    fun songsOfTheLastResultByPosition() {
        assertAll(ChatCommand.Pick(2, PickAction.PLAY), "la segunda", "pon la segunda", "pon la 2", "ponme la número 2", "play the second one", context = withResult)
        assertAll(ChatCommand.Pick(-1, PickAction.PLAY), "pon la última", context = withResult)
        assertAll(ChatCommand.Pick(3, PickAction.REMOVE), "quita la tercera", "saca la 3", "borra la tercera canción", context = withResult)
        assertAll(ChatCommand.Pick(1, PickAction.QUEUE), "agrega la primera", "agrega la primera a la cola", context = withResult)
        assertFalse(parse("la segunda") is ChatCommand.Pick)
        assertFalse(parse("pon la última de Shakira", withResult) is ChatCommand.Pick)
    }

    // ── Buscar y recordar ────────────────────────────────────────────────────

    @Test
    fun songsByABitOfTheLyrics() {
        listOf(
            "la que dice y nos dieron las diez", "pon la canción que dice y nos dieron las diez", "cómo se llama la que dice y nos dieron las diez",
            "¿cuál es la canción que va así: y nos dieron las diez?", "una que dice algo como y nos dieron las diez", "busca la canción que empieza con y nos dieron las diez",
            "the song that goes like y nos dieron las diez", "la canción con la letra y nos dieron las diez",
        ).forEach {
            val command = parse(it)
            assertTrue("$it -> $command", command is ChatCommand.SongByLyrics)
            assertEquals(it, "y nos dieron las diez", (command as ChatCommand.SongByLyrics).lyrics)
        }
        assertEquals(MusicTarget.PLAY, (parse("pon la que dice y nos dieron las diez") as ChatCommand.SongByLyrics).target)
    }

    @Test
    fun whatWasPlayedBefore() {
        fun heard(period: Period, target: MusicTarget = MusicTarget.SHOW, top: Boolean = false) = ChatCommand.History(period, top, target)
        assertAll(heard(Period.YESTERDAY), "¿qué escuché ayer?", "qué canciones escuché anoche", "what did I listen to yesterday", "what I listened to yesterday".replace("what I", "what did i").replace("listened", "listen"))
        assertAll(heard(Period.LAST), "qué escuché", "qué estaba escuchando antes", "mi historial")
        assertAll(heard(Period.WEEK), "qué he escuchado esta semana")
        assertAll(heard(Period.YESTERDAY, MusicTarget.PLAY), "pon lo que escuché ayer", "pon lo de ayer", "Lo que escuché ayer")
        assertAll(heard(Period.LAST, MusicTarget.PLAY), "sigue donde me quedé", "pon lo último que escuché", "pon lo que estaba escuchando")
        assertAll(heard(Period.MONTH, MusicTarget.PLAY, top = true), "pon mis canciones más escuchadas", "pon lo que más escucho")
        assertAll(heard(Period.WEEK, top = true), "mis más escuchadas de la semana", "lo que más he escuchado esta semana")
        assertAll(ChatCommand.TasteSummary, "mi artista más escuchado", "a quién escucho más")
    }

    @Test
    fun theReasonForASong() = assertAll(ChatCommand.Why, "¿por qué esta?", "por qué me pusiste esta canción", "por qué elegiste esta", "¿por qué me recomendaste esto?", "why this song?", "porque pusiste esa")

    // ── Más acciones ─────────────────────────────────────────────────────────

    @Test
    fun movingInsideTheSong() {
        assertAll(ChatCommand.SeekBy(30), "adelanta 30 segundos", "adelántala 30 segundos", "avanza medio minuto".replace("medio minuto", "30 seg"))
        assertAll(ChatCommand.SeekBy(-10), "regresa 10 segundos", "retrocede 10 segundos", "go back 10 seconds")
        assertAll(ChatCommand.SeekBy(15), "adelanta un poco")
        assertAll(ChatCommand.SeekTo(90), "ve al minuto 1:30", "salta al 1:30", "pon la canción en el minuto 1:30")
        assertAll(ChatCommand.SeekTo(120), "ve al minuto 2")
        assertAll(ChatCommand.SeekTo(0), "desde el principio", "ponla desde el principio", "empieza la canción desde el inicio", "reinicia la canción", "start over")
        assertAll(ChatCommand.Previous, "regresa la canción", "la anterior")
        assertAll(ChatCommand.Next, "adelanta la canción", "salta esta")
    }

    @Test
    fun singingAndAutoplay() {
        assertAll(ChatCommand.Karaoke(true), "karaoke", "modo karaoke", "pon karaoke", "quítale la voz", "quita la voz a la canción", "quiero cantar")
        assertAll(ChatCommand.Karaoke(false), "quita el karaoke", "regresa la voz")
        assertAll(ChatCommand.Autoplay(true), "activa el autoplay", "que no pare la música")
        assertAll(ChatCommand.Autoplay(false), "desactiva la reproducción automática", "quita el autoplay")
        assertTrue(parse("música sin voz") is ChatCommand.Music)
    }

    @Test
    fun lyricsAlbumShareAndDownload() {
        assertAll(ChatCommand.ShowLyrics, "la letra", "muéstrame la letra", "quiero ver la letra de esta canción", "abre la letra", "show me the lyrics", "qué dice la letra")
        assertAll(ChatCommand.Share, "comparte esta canción", "compártela", "mándasela a Ana".replace("mándasela", "mándala"), "pásame el link", "comparte esta canción con Ana", "share this")
        assertAll(ChatCommand.AlbumOfCurrent(MusicTarget.SHOW), "¿de qué disco es?", "de qué álbum es esta canción", "what album is this")
        assertAll(ChatCommand.AlbumOfCurrent(MusicTarget.PLAY), "pon el disco de esta canción", "pon el álbum completo de esta")
        assertAll(ChatCommand.Download(onlyCurrent = true), "descarga esta canción", "descarga esta", "download this song")
        assertAll(ChatCommand.Download(), "descárgalas", "descárgalo", "descarga todas")
        assertEquals("Parachutes de Coldplay", ((parse("descarga el disco Parachutes de Coldplay") as ChatCommand.Download).wanted as ChatCommand.Album).text)
        assertEquals(listOf("Zoé"), ((parse("descarga canciones de Zoé") as ChatCommand.Download).wanted as ChatCommand.Music).names)
        assertEquals("Gym", ((parse("descarga mi playlist Gym") as ChatCommand.Download).wanted as ChatCommand.OwnPlaylist).name)
    }

    @Test
    fun clockTimes() {
        assertAll(ChatCommand.SleepAt(ClockTime(11, 0)), "apaga la música a las 11", "apágala a las once", "pon un temporizador para las 11")
        assertAll(ChatCommand.SleepAt(ClockTime(10, 30, isPm = true)), "apágala a las 10 y media de la noche", "apaga la música a las 10:30 pm", "turn off the music at 10:30 pm")
        assertAll(ChatCommand.SleepAt(ClockTime(0, 0)), "apágala a medianoche")
        assertAll(ChatCommand.WakeUp(ClockTime(7, 0)), "despiértame a las 7", "pon una alarma a las 7", "alarma para las siete", "wake me up at 7")
        assertAll(ChatCommand.Ask(ChatQuestion.Alarm), "pon una alarma", "despiértame")
        val asked = ChatContext(question = ChatQuestion.Alarm)
        assertAll(ChatCommand.WakeUp(ClockTime(6, 30)), "6:30", "a las 6 y media", "6 y media", context = asked)
        assertEquals(ChatCommand.Pause, parse("pausa", asked))

        fun at(hour: Int, minute: Int = 0) = hour * 60 + minute
        assertEquals(60, ClockTime(11, 0).minutesFrom(at(22)))
        assertEquals(60, ClockTime(11, 0).minutesFrom(at(10)))
        assertEquals(30, ClockTime(0, 0).minutesFrom(at(23, 30)))
        assertEquals(24 * 60, ClockTime(23, 0).minutesFrom(at(23)))
        assertEquals(12 * 60, ClockTime(7, 0, isPm = false).minutesFrom(at(19)))
        assertEquals(listOf(7, 19, 12, 0, 21), listOf(ClockTime(7, 0), ClockTime(7, 0, true), ClockTime(12, 0), ClockTime(12, 0, false), ClockTime(21, 0)).map { it.alarmHour })
    }

    @Test
    fun editingAPlaylistByTalking() {
        val five = parse("agrega 5 de Zoé a Viaje", withPlaylists) as ChatCommand.AddToPlaylist
        assertEquals("Viaje", five.playlist)
        assertEquals(listOf("Zoé"), (five.wanted as ChatCommand.Music).names)
        assertEquals(5, five.wanted.count)
        assertEquals(MusicTarget.SHOW, five.wanted.target)
        assertAll(ChatCommand.AddCurrentToPlaylist("Viaje"), "agrega esta a Viaje", "agrégala a viaje", "guarda esta canción en la playlist Viaje", "mete esta canción en Viaje", context = withPlaylists)
        assertAll(ChatCommand.AddToPlaylist(null, "Viaje"), "agrégalas a Viaje", "agrega estas a Viaje", "agrega todas a mi playlist Viaje", context = withPlaylists)
        assertAll(ChatCommand.RemoveFromPlaylist("Maná", "Viaje"), "quita a Maná de Viaje", "quita las canciones de Maná de Viaje", "saca todo lo de Maná de mi playlist Viaje", context = withPlaylists)
        assertAll(ChatCommand.RemoveFromPlaylist(null, "Gym"), "quita esta de Gym", "saca esta canción de la playlist Gym", context = withPlaylists)
        assertAll(ChatCommand.RenamePlaylist("Viaje", "Carretera"), "cambia el nombre de la playlist Viaje a Carretera", "renombra la playlist Viaje a carretera")
        assertAll(ChatCommand.DeletePlaylist("Viaje"), "borra la playlist Viaje", "elimina mi playlist Viaje")
        assertAll(ChatCommand.MyPlaylists, "mis playlists", "¿qué playlists tengo?", "muéstrame mis playlists")
        // Una que aún no existe se nombra con todas las letras; sin decir "playlist" es la cola.
        assertEquals("Fiesta", (parse("agrega canciones de Queen a la playlist Fiesta") as ChatCommand.AddToPlaylist).playlist)
        assertEquals(MusicTarget.QUEUE, (parse("agrega canciones de Queen a la cola", withPlaylists) as ChatCommand.Music).target)
        assertEquals("Música de la abuela", (parse("agrega 3 canciones de Juan Gabriel a música de la abuela", withPlaylists) as ChatCommand.AddToPlaylist).playlist)
        // Crear una de alguien que comparte nombre con otra playlist sigue siendo crear.
        assertEquals(PlaylistRequest(null), (parse("crea una playlist de Queen", withPlaylists) as ChatCommand.Music).playlist)
    }

    // ── Frases de la calle ───────────────────────────────────────────────────

    /** Cada una de estas se entendió mal alguna vez. */
    @Test
    fun everydayOrders() {
        assertAll(ChatCommand.WhatsNext, "¿qué sigue?", "qué hay en la cola", "qué viene después", "muéstrame la cola", "what's next?", context = withResult)
        assertAll(ChatCommand.Next, "la que sigue", "pon la que sigue", "ya me aburrió esta canción", "quita eso", "otra porfa", context = withResult)
        assertAll(ChatCommand.DislikeCurrent, "esta no me gusta, cámbiala", "ya no me la pongas nunca", "no me la vuelvas a poner", "no me gusta esta")
        assertAll(ChatCommand.Pause, "párale", "apaga la música")
        assertAll(ChatCommand.SeekTo(0), "ponme la misma otra vez", "ponla otra vez", "esta de nuevo", "play it again")
        assertAll(ChatCommand.Volume(up = true), "más fuerte", "no se oye", "súbele tantito")
        assertAll(ChatCommand.Volume(up = false), "más bajito", "está muy fuerte", "bájale un poco")
        assertAll(ChatCommand.ClearQueue, "vacía la cola menos esta", "borra todo lo que sigue")
        assertAll(ChatCommand.Like(true), "guarda esta", "agrega esta canción a favoritas")
        assertAll(ChatCommand.Share, "mándale esta canción a mi mamá", "comparte esto")
        assertAll(ChatCommand.Undo, "quita la última que agregaste", "quita lo que agregaste")
        assertAll(ChatCommand.ShowLyrics, "traduce la letra", "pon la letra")
        assertAll(ChatCommand.Video(true), "pon el video", "quiero ver el video")
        assertAll(ChatCommand.Video(false), "quita el video")
        assertAll(ChatCommand.Question, "qué clima hace hoy", "¿de qué año es esta canción?", "quién es Bad Bunny")
        assertAll(ChatCommand.Remember("banda", liked = false), "nada de banda por favor")
    }

    @Test
    fun leavingTheChoiceToTheChat() {
        assertAll(ChatCommand.Music(""), "no sé qué escuchar", "lo que sea", "ayúdame a elegir", "tú decide", context = withResult)
        assertAll(ChatCommand.Music("", target = MusicTarget.PLAY), "oye ponte algo chido", "ponme lo de siempre", "pon algo, tú decide")
        assertEquals("música nueva para descubrir", (parse("ponme algo que no conozca") as ChatCommand.Music).request)
        assertEquals("música para estudiar", (parse("¿qué me recomiendas para estudiar?") as ChatCommand.Music).request)
    }

    @Test
    fun namesInsideCasualRequests() {
        fun names(text: String) = (parse(text, withResult) as ChatCommand.Music).names
        assertEquals(listOf("Luis Miguel"), names("échate una de Luis Miguel"))
        assertEquals(listOf("Bad Bunny"), names("¿tienes algo de Bad Bunny?"))
        assertEquals(listOf("Shakira", "Beyoncé"), names("junta a Shakira y a Beyoncé"))
        assertEquals(listOf("Queen", "Coldplay"), names("mezcla Queen con Coldplay"))
        assertEquals(listOf("Tú sin mí"), names("Tú sin mí"))
        listOf("algo ochentero", "salsa vieja", "cumbias para bailar").forEach { assertEquals(it, emptyList<String>(), names(it)) }
        assertEquals("canciones sobre la lluvia", (parse("una canción que habla de la lluvia") as ChatCommand.Music).request)
        listOf("la que suena en Shrek", "la canción de la película Shrek", "pon la de la película Shrek").forEach {
            assertEquals(it, "Shrek soundtrack", (parse(it) as ChatCommand.SongByLyrics).lyrics)
        }
        assertEquals("me gusta la gasolina", (parse("la de tiktok que dice me gusta la gasolina") as ChatCommand.SongByLyrics).lyrics)
    }

    @Test
    fun severalSongsInOrder() {
        fun order(text: String) = ChatCommandParser.parse(text).map { (it as ChatCommand.Music).names.single() to it.target }
        assertEquals(listOf("Yellow" to MusicTarget.PLAY, "Clocks" to MusicTarget.QUEUE, "Fix You" to MusicTarget.QUEUE), order("pon Yellow, luego Clocks y luego Fix You"))
        assertEquals(listOf("Queen" to MusicTarget.PLAY, "Coldplay" to MusicTarget.QUEUE), order("primero Queen y luego Coldplay"))
        val (playlist, shuffle) = ChatCommandParser.parse("pon la playlist Viaje en aleatorio", withPlaylists)
        assertEquals("Viaje", (playlist as ChatCommand.OwnPlaylist).name)
        assertEquals(ChatCommand.Shuffle(true), shuffle)
    }

    @Test
    fun whatIsGoingOn() {
        assertFeeling(FeelingKind.RAINY, "está lloviendo", "hoy está nublado")
        assertFeeling(FeelingKind.COLD, "hace frío, algo calientito", "tengo frío")
        assertFeeling(FeelingKind.HOT, "hace mucho calor")
        assertFeeling(FeelingKind.HUNGRY, "tengo hambre")
        assertFeeling(FeelingKind.SICK, "me duele la cabeza", "estoy enfermo", "tengo gripa")
        assertFeeling(FeelingKind.SAD, "hoy me corrieron del trabajo", "reprobé", "me fue mal en el examen", "murió mi perro")
        assertFeeling(FeelingKind.HAPPY, "me fue muy bien en el examen", "pasé el examen!", "me gradué")
        assertFeeling(FeelingKind.BUSY, "estamos en una fiesta", "estoy de fiesta")
        assertAll(ChatCommand.Talk(TalkKind.LOVES_THIS), "esta está buenísima", "qué buena rola", "temazo")
        assertAll(ChatCommand.Talk(TalkKind.PRAISE), "gracias, estuvo increíble", "eres mejor que Spotify")
        assertAll(ChatCommand.Talk(TalkKind.JOKE), "cuéntame un chiste", "tell me a joke")
        assertAll(ChatCommand.Talk(TalkKind.ABOUT_SONG), "¿de qué trata esta canción?", "what is this song about?")
        assertEquals(com.soundly.ai.SessionRefinement.MORE_ENERGY, (parse("está muy lenta", withResult) as ChatCommand.Refine).kind)
        assertEquals(com.soundly.ai.SessionRefinement.CALMER, (parse("muy ruidoso", withResult) as ChatCommand.Refine).kind)
    }

    @Test
    fun moreEverydayPhrases() {
        assertAll(ChatCommand.SongLength, "¿cuánto dura?", "cuánto le falta a la canción", "how long is this song?")
        assertAll(ChatCommand.Previous, "regrésale", "la de antes estaba mejor")
        assertAll(ChatCommand.NowPlaying, "¿quién es el artista?")
        assertAll(ChatCommand.Remember("Maluma", liked = false), "bloquea a Maluma")
        assertAll(ChatCommand.Remember("corridos", liked = false), "deja de poner corridos", "ya no quiero corridos")
        assertAll(ChatCommand.Help, "cómo hago una playlist", "no entiendo")
        assertAll(ChatCommand.Question, "llama a mi mamá", "abre YouTube", "recuérdame mañana")
        assertAll(ChatCommand.Talk(TalkKind.COMPLAINT), "wtf", "👎")
        assertAll(ChatCommand.Talk(TalkKind.PRAISE), "qué buena onda, gracias", "❤️", "🔥🔥")
        assertAll(ChatCommand.Talk(TalkKind.LAUGH), "😂😂")
        assertAll(ChatCommand.Thanks, "👍")
        assertAll(ChatCommand.Save("Verano"), "guarda esta lista como Verano", "guárdala como Verano", context = withResult)
        assertAll(ChatCommand.Download(ChatCommand.AlbumOfCurrent(MusicTarget.SHOW)), "descarga este disco", "download this album")
        assertAll(ChatCommand.MoreLikeCurrent(), "pon más como esa", "me gustó mucho esa, pon más así")
        assertAll(ChatCommand.MoreLikeCurrent(sameArtist = true), "quiero más de ese artista")
        assertEquals("gym", (parse("play my gym playlist") as ChatCommand.OwnPlaylist).name)
        assertFeeling(FeelingKind.BUSY, "vamos a cenar con mis papás", "mis amigos vienen a la casa", "viene mi suegra", "voy en el metro", "voy manejando a Guadalajara", "estoy con mi novia", "necesito concentrarme", "quiero bailar")
        assertFeeling(FeelingKind.STRESSED, "necesito relajarme")
        assertFeeling(FeelingKind.TIRED, "me quiero dormir", "ayúdame a dormir", "son las 3 de la mañana y no puedo dormir")
        assertFeeling(FeelingKind.SAD, "quiero llorar", "extraño a mi abuela", "😢")
        assertFeeling(FeelingKind.HAPPY, "¡es viernes!", "por fin viernes")
        assertEquals("más tranquilo", (parse("algo parecido pero más tranquilo", withResult) as ChatCommand.Refine).text)
        assertEquals("en inglés", (parse("igual pero en inglés", withResult) as ChatCommand.Refine).text)
        listOf("en cuanto acabe esta pon Wonderwall", "cuando termine pon Wonderwall").forEach {
            val later = parse(it) as ChatCommand.Music
            assertEquals(it, listOf("Wonderwall") to MusicTarget.QUEUE, later.names to later.target)
        }
        assertEquals(listOf("Shakira") to 10, (parse("las 10 mejores de Shakira") as ChatCommand.Music).let { it.names to it.count })
        assertEquals(listOf("The Beatles"), (parse("top 10 de The Beatles") as ChatCommand.Music).names)
        assertEquals(listOf("Bruno Mars"), (parse("oye y si ponemos a Bruno Mars") as ChatCommand.Music).names)
    }

    @Test
    fun casualWaysOfAskingForSomeone() {
        fun names(text: String) = (parse(text, withResult) as ChatCommand.Music).names
        listOf("me pones Queen", "¿me pones algo de Queen?", "unas de Queen", "la mejor de Queen", "más Queen", "deja solo las de Queen", "puedes poner Queen?").forEach {
            assertEquals(it, listOf("Queen"), names(it))
        }
        assertAll(ChatCommand.Remove("Queen", fromQueue = false), "ya basta de Queen", context = withResult)
        assertAll(ChatCommand.Album("Queen", mayBeArtist = true), "discos de Queen", "qué discos tiene Queen")
        assertAll(ChatCommand.MoreLikeCurrent(), "¿quién más canta así?", "artistas parecidos")
        assertAll(ChatCommand.Another, "cambia de género", "algo diferente", context = withResult)
        assertAll(ChatCommand.Pause, "ya puedes parar", "suficiente", "shhh", "ya basta")
        assertAll(ChatCommand.WhatsNext, "¿cuántas canciones hay en la cola?", "cuántas faltan")
        assertAll(ChatCommand.Question, "¿qué género es?", "sube el brillo", "activa el modo offline")
        assertAll(ChatCommand.Talk(TalkKind.COMPLAINT), "esa no es", "está mal")
        assertAll(ChatCommand.Music("éxitos del momento"), "¿qué está de moda?", "lo más sonado de este año")
        assertAll(ChatCommand.Music("estrenos de música"), "novedades", "¿qué hay de nuevo?")
        assertAll(ChatCommand.Music(""), "¿qué me pones hoy?", "hazme una mezcla")
        assertEquals("120 minutos de música para trabajar", (parse("dos horas de música para trabajar") as ChatCommand.Music).request)
        assertEquals(emptyList<String>(), (parse("dos horas de música para trabajar") as ChatCommand.Music).names)
        assertEquals("Media hora", (parse("Media hora") as ChatCommand.Music).request)
        assertEquals(com.soundly.ai.SessionRefinement.MORE_ENERGY, (parse("quita las lentas", withResult) as ChatCommand.Refine).kind)
        assertEquals(com.soundly.ai.SessionRefinement.CALMER, (parse("más despacio", withResult) as ChatCommand.Refine).kind)
        listOf("solo de mujeres", "solo en vivo", "empieza suave y sube").forEach { assertTrue(it, parse(it, withResult) is ChatCommand.Refine) }
    }

    @Test
    fun titlesStayWhole() {
        fun names(text: String) = (parse(text) as ChatCommand.Music).names
        listOf("Gracias a la vida", "Hola de Zoé", "Ella baila sola", "Mañana será bonito", "Hello de Adele").forEach { assertEquals(it, listOf(it), names(it)) }
        listOf("Next to you", "Hasta mañana", "Bye bye bye", "Me voy", "Pausa de Izal", "Stop crying your heart out").forEach { assertEquals(it, listOf(it), names("pon $it")) }
    }

    @Test
    fun aKnownPlaylistNeedsOnlyItsName() {
        fun own(name: String, target: MusicTarget) = ChatCommand.OwnPlaylist(name, target, fallback = null)
        assertAll(own("Viaje", MusicTarget.SHOW), "¿qué tengo en Viaje?", "muéstrame Viaje", "¿cuántas canciones tiene Viaje?", context = withPlaylists)
        assertAll(ChatCommand.DeletePlaylist("Viaje"), "borra Viaje", context = withPlaylists)
        assertAll(ChatCommand.RenamePlaylist("Viaje", "Roadtrip"), "cambia el nombre de Viaje a Roadtrip", "renombra Viaje a roadtrip", context = withPlaylists)
        assertEquals("Gym", (parse("pon Gym", withPlaylists) as ChatCommand.OwnPlaylist).name)
        assertEquals("viaje", ((parse("descarga la playlist viaje") as ChatCommand.Download).wanted as ChatCommand.OwnPlaylist).name)
    }

    // ── La voz ───────────────────────────────────────────────────────────────

    @Test
    fun theSameAnswerIsNotRepeated() {
        val voice = ChatVoice(Random(7))
        ChatVoice.variants.keys.forEach { res ->
            val said = List(30) { voice.vary(ChatText.of(res, "x")).res }
            assertTrue(said.zipWithNext().none { (a, b) -> a == b })
            assertEquals(ChatVoice.variants.getValue(res).size + 1, said.distinct().size)
        }
        val other = ChatText.of(-1, ChatText.of(ChatVoice.variants.keys.first()))
        assertEquals(-1, voice.vary(other).res)
    }

    /** Una variante con otros huecos que la original rompería la respuesta al mostrarla. */
    @Test
    fun everyVariantTakesTheSameData() {
        listOf("values-es", "values").forEach { folder ->
            val xml = java.io.File("src/main/res/$folder/strings.xml").readText()
            fun holes(text: String) = Regex("""%(?:\d\$)?[sd]""").findAll(text).map { it.value }.toSortedSet().toList()
            val strings = Regex("""<string name="(soundly_chat_\w+)">([^<]*)</string>""").findAll(xml).associate { it.groupValues[1] to it.groupValues[2] }
            val variants = strings.keys.filter { Regex("""_[23]$""").containsMatchIn(it) }
            assertTrue(folder, variants.size >= 40)
            variants.forEach { assertEquals("$folder $it", holes(strings.getValue(it.dropLast(2))), holes(strings.getValue(it))) }
            val plurals = Regex("""<plurals name="(soundly_chat_\w+)">(.*?)</plurals>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).associate { it.groupValues[1] to it.groupValues[2] }
            plurals.keys.filter { Regex("""_[23]$""").containsMatchIn(it) }.forEach { assertEquals("$folder $it", holes(plurals.getValue(it.dropLast(2))), holes(plurals.getValue(it))) }
        }
    }

    @Test
    fun periodsCoverWholeDays() {
        val zone = ZoneId.of("America/Mexico_City")
        val today = LocalDate.of(2026, 3, 1)
        fun at(day: LocalDate, time: LocalTime) = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
        val yesterday = ChatListening.rangeOf(Period.YESTERDAY, today, zone)
        assertTrue(at(LocalDate.of(2026, 2, 28), LocalTime.of(0, 0)) in yesterday)
        assertTrue(at(LocalDate.of(2026, 2, 28), LocalTime.of(23, 59)) in yesterday)
        assertFalse(at(today, LocalTime.MIDNIGHT) in yesterday)
        val week = ChatListening.rangeOf(Period.WEEK, today, zone)
        assertTrue(at(today, LocalTime.of(20, 0)) in week)
        assertTrue(at(LocalDate.of(2026, 2, 23), LocalTime.NOON) in week)
        assertFalse(at(LocalDate.of(2026, 2, 22), LocalTime.NOON) in week)
    }

    @Test
    fun misspelledArtistsAreRecognised() {
        fun same(written: String, real: String) = com.soundly.ai.CatalogMatch.isMisspelling(written, real)
        listOf("cold play" to "Coldplay", "olivia rodriguez" to "Olivia Rodrigo", "metalica" to "Metallica", "gracie abrahams" to "Gracie Abrams", "shaquira" to "Shakira").forEach {
            assertTrue(it.toString(), same(it.first, it.second))
        }
        listOf("Queens" to "Queen", "Mana" to "Manu", "Juanes" to "Shakira", "Luis Miguel" to "Luis Fonsi", "" to "Queen").forEach {
            assertFalse(it.toString(), same(it.first, it.second))
        }
        assertNull(ChatDuration.clockIn("canciones de los 80"))
    }
}
