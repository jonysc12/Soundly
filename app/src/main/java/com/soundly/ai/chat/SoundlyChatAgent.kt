package com.soundly.ai.chat

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.ai.BuiltAiSession
import com.soundly.ai.CatalogEntry
import com.soundly.ai.CatalogMatch
import com.soundly.ai.FollowUpDetector
import com.soundly.ai.FoundSong
import com.soundly.ai.ModelTurn
import com.soundly.ai.NaturalLanguageQueryDetector
import com.soundly.ai.SoundlyCatalog
import com.soundly.ai.SoundlyCoreAiEngine
import com.soundly.ai.SoundlyPlaylistSaver
import com.soundly.ai.SoundlySessionBuilder
import com.soundly.ai.PlaylistRequest
import com.soundly.ai.QueueDirectionPreset
import com.soundly.ai.SessionArcPlan
import com.soundly.ai.SessionRefinement
import com.soundly.ai.SmartLocalIntentParser
import com.soundly.ai.TasteAffinity
import com.soundly.ai.TrackReason
import com.soundly.ai.director.SoundlyDirector
import com.soundly.ai.director.SoundlyVoice
import com.soundly.ai.director.artistNameCase
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.data.spotify.LocalCloudPlaylistStore
import com.soundly.player.PlaybackManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random
import java.time.LocalDateTime

/**
 * El chat de **Elise**. Es uno solo para toda la app: lo que se pide desde Inicio o Buscar sigue
 * ahí al abrirlo desde la cola.
 *
 * [ChatMind] piensa qué quiere quien escribe y qué hacer, y aquí se cumple y se contesta lo que pasó de
 * verdad. Las órdenes exactas las entiende [ChatCommandParser] al momento, y también lo demás si el modelo
 * del teléfono no está. Las del reproductor no esperan a que termine una búsqueda; las búsquedas van en orden.
 */
@Singleton
@OptIn(UnstableApi::class)
class SoundlyChatAgent @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: SoundlyCoreAiEngine,
    private val sessionBuilder: SoundlySessionBuilder,
    private val catalog: SoundlyCatalog,
    private val playlistSaver: SoundlyPlaylistSaver,
    private val player: ChatPlayerControls,
    private val listening: ChatListening,
    private val songActions: ChatSongActions,
    private val playback: PlaybackManager,
    private val musicRepository: MusicRepository,
    private val cloudPlaylists: LocalCloudPlaylistStore,
    private val userSettingsRepository: UserSettingsRepository,
    private val audioSettingsRepository: AudioSettingsRepository,
    private val director: SoundlyDirector,
    private val soundlyVoice: SoundlyVoice,
    private val mind: ChatMind,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val searches = Mutex()

    private val _state = MutableStateFlow(SoundlyChatState())
    val state: StateFlow<SoundlyChatState> = _state.asStateFlow()

    /** Lo que se está escribiendo. No pasa por un flujo: al teclear rápido, el retraso revolvía las letras. */
    var draft by mutableStateOf("")

    private var origin = ChatOrigin.HOME
    private var nextId = 0L
    private var pending = 0
    private var question: ChatQuestion? = null
    private var previousChat: List<ChatMessage> = emptyList()
    private var mixIdea: List<String> = emptyList()

    /** Lo último que escuchó, para retomarlo; y si ayer sonó algo. */
    private var lastArtist: String? = null
    private var playedYesterday = false
    private var playlistNames: List<String> = emptyList()
    private var lastTarget: MusicTarget? = null

    /** Frases que solo vienen a cuento tras la última respuesta. */
    private var hints: List<ChatText> = emptyList()
    private var skipsInARow = 0
    private val voice = ChatVoice()

    private val _openPlayer = MutableSharedFlow<PlayerView>(extraBufferCapacity = 1)

    /** Pide a la pantalla que cierre el chat y enseñe el reproductor. */
    val openPlayer: SharedFlow<PlayerView> = _openPlayer.asSharedFlow()

    // ── Conversación ─────────────────────────────────────────────────────────

    fun open(from: ChatOrigin) {
        origin = from
        _state.update { it.copy(greeting = salutation()) }
        scope.launch { engine.warmupIfReady() }
        scope.launch { refreshPlaylistNames() }
        scope.launch {
            if (!engine.settingsFlow.value.useTasteProfile) return@launch
            lastArtist = runCatching { listening.lastSong()?.artistNames?.firstOrNull() }.getOrNull()
                ?.takeIf { ChatCommandParser.namesIn(it).size == 1 }
            playedYesterday = runCatching { listening.songs(Period.YESTERDAY, isTop = false).isNotEmpty() }.getOrDefault(false)
            refreshSuggestions()
        }
        scope.launch { runCatching { sessionBuilder.warmUp() } }
        scope.launch {
            // Fuera del hilo principal: la primera vez el analizador prepara todas sus expresiones.
            mixIdea = withContext(Dispatchers.Default) {
                engine.tasteProfile().topArtistsRanked.take(8)
                    .filter { ChatCommandParser.namesIn(it).size == 1 }
                    .shuffled().take(2)
                    .map(::nameCase)
            }
            refreshSuggestions()
        }
        refreshSuggestions()
    }

    fun send(message: String) {
        val text = message.trim()
        if (text.isEmpty()) return
        draft = ""
        val commands = ChatCommandParser.parse(
            text,
            ChatContext(question, hasResult = lastCard() != null, fromQueue = origin == ChatOrigin.PLAYER || isDirecting, playlistNames, lastTarget, isDirecting),
        )
        if (commands.singleOrNull() == ChatCommand.NewChat) return newChat()
        val isPlain = ChatMind.isPlain(commands, text, isAnswer = question != null)
        val history = turns()
        question = null
        hints = emptyList()
        skipsInARow = if (commands.singleOrNull() == ChatCommand.Next) skipsInARow + 1 else 0
        // Dirigiendo ya se cambia de tema al segundo salto.
        val offersChange = skipsInARow == SKIPS_TO_OFFER && !isDirecting
        append(ChatMessage.User(nextId++, text))
        work {
            val isDone = !isPlain && searches.withLock { think(text, history, commands) }
            if (!isDone) commands.forEach { command ->
                command.musicTarget()?.let { lastTarget = it }
                val answer = if (command is ChatCommand.Instant) answer(command, text) else searches.withLock { answer(command, text) }
                val reply = if (offersChange && player.hasTrack) offerChange(answer) else answer
                append(ChatMessage.Soundly(nextId++, voice.vary(reply.text), reply.card, reply.undo))
            }
            refreshPlaylistNames()
        }
    }

    // ── Pedido desde fuera ───────────────────────────────────────────────────

    /**
     * Cumple lo que pide el asistente del teléfono sin escribir en la conversación: prueba [attempts] en orden
     * hasta que una acabe en [target]; nulo si ninguna. Ahí nadie puede contestar a una pregunta, así que si hay
     * dudas vale lo más probable.
     */
    internal suspend fun fulfil(attempts: List<ChatCommand>, target: MusicTarget): Reply? = withContext(Dispatchers.Main.immediate) {
        searches.withLock {
            val asked = question
            val suggested = hints
            try {
                attempts.firstNotNullOfOrNull { attempt ->
                    question = null
                    var reply = answer(attempt, text = "", isThoughtOut = true)
                    (question as? ChatQuestion.Artist)?.takeIf { it.isOpen }?.let { doubt ->
                        reply = answer(ChatCommand.SingleSong(doubt.title, doubt.target, doubt.options.firstOrNull()), text = "")
                    }
                    reply.card?.takeIf { !it.isInPlayer }?.let { proposal -> reply = deliver(proposal, target) }
                    reply.takeIf { it.card?.isInPlayer == true || it.isAnnouncement }
                }
            } finally {
                question = asked
                hints = suggested
            }
        }
    }

    // ── Pensar ───────────────────────────────────────────────────────────────

    /**
     * Soundly decide qué hacer, lo hace y lo cuenta. Si no salió, lo intenta otra vez de otra manera. Falso si
     * el modelo no pudo: entonces vale lo que entendieron las reglas ([understood]).
     */
    private suspend fun think(text: String, history: List<ModelTurn>, understood: List<ChatCommand>): Boolean {
        var setback: String? = null
        while (true) {
            val decision = mind.decide(text, history, scene(), if (origin == ChatOrigin.PLAYER || isDirecting) MusicTarget.UP_NEXT else MusicTarget.SHOW, setback)
                ?: return false
            // "Ya va" sin hacer nada sería mentir: si se pidió algo claro, se hace.
            val steps = decision.commands.ifEmpty { understood.filter(ChatMind::isRequest).takeUnless { decision.words?.contains('?') == true }.orEmpty() }
            if (steps.isEmpty()) {
                append(ChatMessage.Soundly(nextId++, asIs(decision.words ?: return false)))
                return true
            }
            val replies = steps.map { step ->
                step.musicTarget()?.let { lastTarget = it }
                answer(step, text, isThoughtOut = true)
            }
            if (setback == null && decision.commands.isNotEmpty() && replies.all { it.isSetback }) {
                setback = "${decision.steps} → ${replies.first().text.resolve(context)}"
                continue
            }
            replies.forEachIndexed { index, reply ->
                val said = decision.words?.takeIf { index == 0 && reply.isAnnouncement }?.let(::asIs) ?: voice.vary(reply.text)
                append(ChatMessage.Soundly(nextId++, said, reply.card, reply.undo))
            }
            return true
        }
    }

    private fun scene(): ChatScene {
        val settings = engine.settingsFlow.value
        fun name(song: Song) = "${song.title} – ${song.artist}"
        return ChatScene(
            now = LocalDateTime.now(),
            spanish = engine.speaksSpanish(),
            userName = settings.userName,
            playing = player.currentSong?.let(::name),
            isPlaying = player.isPlaying,
            isLiked = player.isLiked(),
            upcoming = player.upcoming.take(3).map(::name),
            directing = director.state.value.takeIf { it.isActive }?.let { it.current ?: it.sections.firstOrNull() }?.title?.resolve(context),
            loved = engine.tasteProfile().topArtistsRanked.take(10).map(::nameCase),
            avoided = settings.avoided.take(8),
            playlists = playlistNames.take(8),
            isOnline = catalog.isCloudReady,
        )
    }

    /** La conversación hasta ahora, con la música que se enseñó: sin ella no se sabría qué es "la segunda". */
    private fun turns(): List<ModelTurn> = _state.value.messages.takeLast(TURNS_REMEMBERED).map { message ->
        when (message) {
            is ChatMessage.User -> ModelTurn(isUser = true, message.text)
            is ChatMessage.Soundly -> {
                val shown = message.card?.let { card -> card.tracks.take(4).joinToString("; ", " [${card.title}: ", "]") { "${it.title} – ${it.artist}" } }.orEmpty()
                ModelTurn(isUser = false, message.text.resolve(context) + shown)
            }
        }
    }

    private fun ChatCommand.musicTarget(): MusicTarget? = when (this) {
        is ChatCommand.Music -> target
        is ChatCommand.SingleSong -> target
        is ChatCommand.Album -> target
        else -> null
    }

    /** Quien salta tres canciones seguidas no quiere la cuarta: quiere otra cosa. */
    private fun offerChange(answer: Reply): Reply {
        skipsInARow = 0
        question = ChatQuestion.Offer(ChatCommand.Music("", target = MusicTarget.UP_NEXT))
        return Reply(ChatText.of(R.string.soundly_chat_skip_offer, answer.text), answer.card, answer.undo)
    }

    private suspend fun refreshPlaylistNames() {
        playlistNames = ownPlaylists().filterNot { it.isLikesPlaylist || it.isAutoGenerated }.map { it.name }
    }

    /** Mientras se dicta, la música baja para que se oiga la voz. */
    fun setListening(active: Boolean) = playback.setVoicePromptDucking(active)

    /** Conversación en blanco; la anterior se guarda por si se tocó sin querer. */
    fun newChat() {
        if (_state.value.messages.isNotEmpty()) previousChat = _state.value.messages
        show(emptyList())
    }

    fun returnToPreviousChat() {
        val messages = previousChat
        previousChat = emptyList()
        show(messages)
    }

    private fun show(messages: List<ChatMessage>) {
        scope.coroutineContext.cancelChildren()
        pending = 0
        question = null
        hints = emptyList()
        lastTarget = null
        skipsInARow = 0
        _state.value = SoundlyChatState(messages, hasPrevious = previousChat.isNotEmpty(), greeting = salutation())
        refreshSuggestions()
    }

    private fun work(block: suspend () -> Unit) {
        pending++
        _state.update { it.copy(isWorking = true, suggestions = emptyList()) }
        scope.launch {
            try {
                block()
            } finally {
                pending = (pending - 1).coerceAtLeast(0)
                if (pending == 0) {
                    _state.update { it.copy(isWorking = false) }
                    refreshSuggestions()
                }
            }
        }
    }

    private fun append(message: ChatMessage) = _state.update { it.copy(messages = (it.messages + message).takeLast(MAX_MESSAGES)) }

    private fun updateReply(id: Long, change: (ChatMessage.Soundly) -> ChatMessage.Soundly) = _state.update { state ->
        state.copy(messages = state.messages.map { if (it is ChatMessage.Soundly && it.id == id) change(it) else it })
    }

    private fun updateCard(id: Long, change: (MusicCard) -> MusicCard) = updateReply(id) { it.copy(card = it.card?.let(change)) }

    private fun reply(id: Long): ChatMessage.Soundly? =
        _state.value.messages.firstOrNull { it.id == id } as? ChatMessage.Soundly

    private fun lastCard(): ChatMessage.Soundly? =
        _state.value.messages.lastOrNull { it is ChatMessage.Soundly && it.card?.tracks?.isNotEmpty() == true } as? ChatMessage.Soundly

    /** Con [isThoughtOut] ya lo pensó el modelo: si algo no se encuentra no hay que volver a preguntarle qué quiso decir. */
    private suspend fun answer(command: ChatCommand, text: String, isThoughtOut: Boolean = false): Reply = try {
        if (isThoughtOut && command is ChatCommand.Music) music(command, canRephrase = false) else perform(command, text)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        say(R.string.soundly_chat_error)
    }

    private suspend fun perform(command: ChatCommand, text: String): Reply = when (command) {
        is ChatCommand.Resume -> lastCard()?.takeIf { command.lastResult && it.card?.isInPlayer == false }
            ?.let { playCard(it.id); say(R.string.soundly_chat_playing, checkNotNull(it.card).title) }
            ?: player.run(command)
        is ChatCommand.Instant -> player.run(command)
        ChatCommand.NowPlaying -> player.nowPlaying()
        ChatCommand.AskSleepTimer -> ask(ChatQuestion.Timer)
        is ChatCommand.Ask -> ask(command.question)
        ChatCommand.SleepTimerStatus -> player.timerStatus()
        ChatCommand.Undo -> undoLast()
        is ChatCommand.Music -> music(command, canRephrase = true)
        is ChatCommand.Album -> album(command)
        is ChatCommand.SingleSong -> song(command)
        is ChatCommand.MoreLikeCurrent -> moreLikeCurrent(command)
        is ChatCommand.OwnPlaylist -> ownPlaylist(command)
        is ChatCommand.Refine -> refine(command)
        is ChatCommand.More -> more(command)
        ChatCommand.Another -> another()
        is ChatCommand.Remove -> remove(command)
        is ChatCommand.Save -> lastCard()?.let { saveNow(it.id, command.name) } ?: saveQueue(command.name)
        is ChatCommand.SaveQueue -> saveQueue(command.name)
        is ChatCommand.NameIt -> rename(command.name)
        is ChatCommand.AddCurrentToPlaylist -> addCurrentTo(command.playlist)
        is ChatCommand.Remember -> remember(command)
        is ChatCommand.Forget -> forget(command.text)
        ChatCommand.TasteSummary -> tasteSummary()
        ChatCommand.NewChat -> say(R.string.soundly_chat_hello)
        ChatCommand.Greeting -> greet()
        is ChatCommand.AddToPlaylist -> addToPlaylist(command)
        is ChatCommand.RemoveFromPlaylist -> removeFromPlaylist(command)
        is ChatCommand.RenamePlaylist -> renamePlaylist(command)
        is ChatCommand.DeletePlaylist -> deletePlaylist(command)
        ChatCommand.MyPlaylists -> myPlaylists()
        is ChatCommand.Pick -> pick(command)
        is ChatCommand.SongByLyrics -> songByLyrics(command)
        is ChatCommand.AlbumOfCurrent -> albumOfCurrent(command.target)
        ChatCommand.ShowLyrics -> showLyrics()
        is ChatCommand.Video -> video(command.on)
        ChatCommand.Share -> player.currentSong?.let { songActions.share(it) } ?: say(R.string.soundly_chat_nothing_playing)
        is ChatCommand.Download -> download(command)
        is ChatCommand.WakeUp -> songActions.setAlarm(command.clock)
        is ChatCommand.History -> history(command)
        ChatCommand.Direct -> direct()
        is ChatCommand.DirectAbout -> direct(command.wish)
        ChatCommand.StopDirecting -> if (isDirecting) stopDirecting() else offer(ChatCommand.Direct, R.string.soundly_chat_dj_not_active)
        ChatCommand.ChangeTheme -> {
            director.changeTheme()
            say(R.string.soundly_chat_dj_changed)
        }
        is ChatCommand.Speak -> speak(command.on)
        ChatCommand.Why -> why()
        is ChatCommand.CallMe -> callMe(command.name)
        ChatCommand.MyName -> myName()
        is ChatCommand.Feeling -> feeling(command)
        is ChatCommand.Talk -> talk(command.kind)
        ChatCommand.Declined -> say(R.string.soundly_chat_declined)
        ChatCommand.Thanks -> say(R.string.soundly_chat_welcome)
        ChatCommand.Help -> say(R.string.soundly_chat_help)
        ChatCommand.Question -> titleOf(text) ?: rephrased(text) ?: converse(text) ?: say(R.string.soundly_chat_only_music)
    }

    // ── Dirigir ──────────────────────────────────────────────────────────────

    private val isDirecting: Boolean get() = director.state.value.isActive

    private suspend fun direct(wish: String? = null): Reply {
        if (isDirecting) {
            if (wish == null) return say(R.string.soundly_chat_dj_already)
            director.changeTheme(wish)
            return say(R.string.soundly_chat_dj_changed)
        }
        val before = player.queueSnapshot()
        val waits = player.isPlaying
        val section = director.start(cutsCurrent = false, wish) ?: return say(R.string.soundly_chat_dj_failed)
        return Reply(
            ChatText.of(if (waits) R.string.soundly_chat_dj_started_after else R.string.soundly_chat_dj_started, section.title),
            undo = before.takeIf { waits && it.previous.isNotEmpty() },
        )
    }

    private fun stopDirecting(): Reply {
        director.stop()
        return say(R.string.soundly_chat_dj_ended)
    }

    /** El botón de la tarjeta: ya se ve que terminó y no hace falta contarlo en la conversación. */
    fun endDirecting() {
        director.stop()
        refreshSuggestions()
    }

    private suspend fun speak(on: Boolean): Reply {
        val problem = soundlyVoice.turn(on)
        return say(problem ?: if (on) R.string.soundly_chat_voice_on else R.string.soundly_chat_voice_off)
    }

    private fun say(res: Int, vararg args: Any) = Reply(ChatText.of(res, *args))

    private fun ask(asked: ChatQuestion, res: Int, vararg args: Any): Reply {
        question = asked
        return say(res, *args)
    }

    private fun ask(asked: ChatQuestion): Reply = when (asked) {
        ChatQuestion.Timer -> ask(asked, R.string.soundly_chat_timer_ask)
        is ChatQuestion.Artist -> ask(asked, R.string.soundly_chat_ask_artist, asked.title)
        is ChatQuestion.Song -> ask(asked, R.string.soundly_chat_ask_song)
        is ChatQuestion.Album -> ask(asked, R.string.soundly_chat_ask_album)
        is ChatQuestion.Playlist -> ask(asked, R.string.soundly_chat_ask_playlist)
        ChatQuestion.Alarm -> ask(asked, R.string.soundly_chat_alarm_ask)
        ChatQuestion.Name -> ask(asked, R.string.soundly_chat_name_ask)
        is ChatQuestion.Offer -> say(R.string.soundly_chat_hello)
    }

    private fun offer(command: ChatCommand, res: Int, vararg args: Any): Reply = ask(ChatQuestion.Offer(command), res, *args)

    private suspend fun converse(text: String): Reply? = engine.converse(text)?.let { say(R.string.soundly_chat_as_is, it) }

    /** Última oportunidad de una frase que no se entendió; una sola vez, para no dar vueltas. */
    private suspend fun rephrased(text: String): Reply? {
        val previous = _state.value.messages.filterIsInstance<ChatMessage.User>().dropLast(1).lastOrNull()?.text
        val situation = SoundlyCoreAiEngine.Situation(player.currentSong?.let { "${it.title} – ${it.artist}" }, previous)
        val command = engine.rephrase(text, situation)?.let { ChatCommandParser.parse(it, ChatContext(playlists = playlistNames)) }?.singleOrNull() ?: return null
        return when (command) {
            is ChatCommand.Music -> music(command, canRephrase = false).takeIf { it.card != null }
            is ChatCommand.Album, is ChatCommand.SingleSong, is ChatCommand.MoreLikeCurrent, is ChatCommand.Instant, is ChatCommand.SongByLyrics,
            is ChatCommand.AddCurrentToPlaylist, is ChatCommand.History -> perform(command, text)
            else -> null
        }
    }

    /** El perfil guarda los nombres en minúsculas. */
    private fun nameCase(name: String) = artistNameCase(name)

    // ── Pedir música ─────────────────────────────────────────────────────────

    /** Los artistas que ya escucha, con el nombre normalizado. */
    private fun familiarArtists(): Set<String> =
        engine.tasteProfile().artistScores.filterValues { it > 0f }.keys.mapTo(HashSet(), NaturalLanguageQueryDetector::normalize)

    private class Named(val artists: List<String>, val missing: List<String>, val song: FoundSong? = null)

    /** Primero el nombre entero ("Simon y Garfunkel"), luego cada parte ("Queen" y "Coldplay"). */
    private suspend fun resolve(subject: String, names: List<String>, mayBeSong: Boolean): Named = coroutineScope {
        val known = familiarArtists()
        fun knownArtist(name: String): String? = nameCase(name).takeIf { NaturalLanguageQueryDetector.normalize(name) in known }
        suspend fun find(name: String): String? = knownArtist(name) ?: catalog.findArtist(name)
        if (names.size == 1) {
            val name = names.single()
            knownArtist(name)?.let { return@coroutineScope Named(listOf(it), emptyList()) }
            if (!mayBeSong) return@coroutineScope find(name).let { Named(listOfNotNull(it), if (it == null) names else emptyList()) }
            return@coroutineScope when (val entry = catalog.artistOrSong(name, known)) {
                is CatalogEntry.Artist -> Named(listOf(entry.name), emptyList())
                is CatalogEntry.Track -> Named(emptyList(), emptyList(), entry.song)
                null -> Named(emptyList(), names)
            }
        }
        val whole = async { find(subject) }
        val each = names.map { name -> async { name to find(name) } }.awaitAll()
        whole.await()?.let { return@coroutineScope Named(listOf(it), emptyList()) }
        Named(each.mapNotNull { it.second }.distinct(), each.filter { it.second == null }.map { it.first })
    }

    private suspend fun music(command: ChatCommand.Music, canRephrase: Boolean): Reply {
        val isPlainName = command.rest.isBlank() && command.playlist == null && command.count == null
        val named = if (command.names.isEmpty()) {
            Named(emptyList(), emptyList())
        } else {
            resolve(command.subject, command.names, mayBeSong = isPlainName)
        }
        named.song?.let { return songOrAsk(it, command.subject, command.target) }
        if (named.artists.isEmpty() && named.missing.isNotEmpty()) {
            if (canRephrase) rephrased(command.request)?.let { return it }
            if (!catalog.isCloudReady) return say(R.string.soundly_chat_not_on_phone, named.missing.first())
            if (isPlainName) return guess(command)
        }

        val plan = when {
            named.artists.isNotEmpty() -> engine.planArtists(command.request, named.artists, command.rest)
            command.ideas != null -> engine.planIdeas(command.request, command.ideas.artists, command.ideas.title)
            else -> engine.planSession(command.request)
        }.copy(playlist = command.playlist)
        val answer = build(plan, command.target, command.count)
        // Si falta alguien hay que decirlo: una mezcla coja sin explicación parece un error.
        return if (named.artists.isNotEmpty() && named.missing.isNotEmpty() && answer.card != null) {
            Reply(ChatText.of(R.string.soundly_chat_missing_artist, named.missing.first(), answer.text), answer.card, answer.undo)
        } else {
            answer
        }
    }

    /**
     * Nadie se llama así y ninguna canción tampoco. Puede ser un trozo de letra o simple charla: se
     * propone lo más parecido diciendo que es una duda, en vez de llenar la pantalla de canciones al azar.
     */
    private suspend fun guess(command: ChatCommand.Music): Reply {
        val found = catalog.findByLyrics(command.request).firstOrNull()
        val isClose = found != null && CatalogMatch.score(command.request, found.song.title, found.song.artist) >= CLOSE_ENOUGH
        if (!isClose && command.target == MusicTarget.SHOW && command.request.count { it == ' ' } >= 3) converse(command.request)?.let { return it }
        if (found == null) return say(R.string.soundly_chat_nothing_found)
        // Una palabra suelta que no se parece a nada no es un trozo de letra: proponer algo sería adivinar.
        if (!isClose && command.request.count { it == ' ' } < 2) return say(R.string.soundly_chat_not_understood)
        return Reply(ChatText.of(R.string.soundly_chat_guess, command.request), songCard(found))
    }

    /** "Cuando pase el temblor" empieza como una pregunta y es una canción. */
    private suspend fun titleOf(text: String): Reply? {
        if ('?' in text || text.trim().count { it == ' ' } == 0) return null
        val found = catalog.findByLyrics(text).firstOrNull { CatalogMatch.score(text, it.song.title, it.song.artist) >= SAME_TITLE } ?: return null
        return Reply(ChatText.of(R.string.soundly_chat_found_song), songCard(found))
    }

    private fun songCard(found: FoundSong) = songCard(listOf(found.song), found.song.title, found.song.artist, listOfNotNull(found.cloud))

    private suspend fun build(
        plan: SessionArcPlan,
        target: MusicTarget,
        count: Int? = null,
        excluded: Set<Long> = emptySet(),
        likeVideoId: String? = null,
    ): Reply {
        val tracks = count ?: when {
            target == MusicTarget.QUEUE -> TRACKS_TO_ADD
            isDirecting && target != MusicTarget.SHOW && plan.playlist == null -> TRACKS_PER_SECTION
            else -> plan.totalPlannedTracks
        }
        val inQueue = if (target == MusicTarget.QUEUE) playback.uiState.value.queue.mapTo(HashSet()) { it.id } else emptySet()
        val session = sessionBuilder.buildSession(
            plan = plan.withTrackCount(tracks),
            excludedSongIds = excluded + inQueue + setOfNotNull(player.currentSong?.id.takeIf { target == MusicTarget.UP_NEXT }),
            seedVideoIdForAutoplay = likeVideoId,
        )
        if (session.tracks.isEmpty()) return say(if (catalog.isCloudReady) R.string.soundly_chat_nothing_found else R.string.soundly_chat_nothing_on_phone)
        val card = MusicCard(session, title = plan.playlist?.name ?: plan.title)
        val reply = deliver(card, target)
        return if (plan.playlist != null) saved(reply, plan.playlist.name) else reply
    }

    /** Sin nada sonando, agregar a la lista es empezar a escuchar: hay que contarlo así. */
    private fun MusicTarget.orPlay() = if (this != MusicTarget.SHOW && !player.hasTrack) MusicTarget.PLAY else this

    /** Lleva la música a donde se pidió y lo cuenta. */
    private suspend fun deliver(card: MusicCard, target: MusicTarget): Reply {
        val tracks = card.tracks
        val plan = card.session.plan
        if (target != MusicTarget.SHOW && plan.phases.size > 1 && engine.settingsFlow.value.autoCrossmixArc) {
            runCatching { audioSettingsRepository.updateAutoMixEnabled(true) }
        }
        if (isDirecting && card.isRefinable && (target == MusicTarget.PLAY || target == MusicTarget.UP_NEXT)) {
            director.request(card.title, tracks, isNow = target == MusicTarget.PLAY)
            val text = if (target == MusicTarget.PLAY) R.string.soundly_chat_dj_request_now else R.string.soundly_chat_dj_request_next
            return Reply(ChatText.of(text), card.copy(isInPlayer = true))
        }
        val endsDirecting = isDirecting && (target == MusicTarget.PLAY || target == MusicTarget.UP_NEXT)
        val reply = place(card, target)
        // Un disco o una playlist se piden para oírlos enteros.
        return if (endsDirecting) Reply(ChatText.of(R.string.soundly_chat_dj_handed_over, reply.text), reply.card, reply.undo) else reply
    }

    private fun place(card: MusicCard, target: MusicTarget): Reply {
        val tracks = card.tracks
        return when (target.orPlay()) {
            MusicTarget.SHOW -> Reply(introduce(card), card)
            MusicTarget.PLAY -> {
                playback.playCollection(tracks, startShuffled = false, sourceTitle = card.title)
                Reply(ChatText.of(R.string.soundly_chat_playing, card.title), card.copy(isInPlayer = true))
            }
            MusicTarget.QUEUE -> {
                playback.addToQueue(tracks)
                Reply(
                    ChatText.plural(R.plurals.soundly_chat_queued, tracks.size, tracks.size),
                    card.copy(isInPlayer = true),
                    ChatUndo.QueuedSongs(tracks.mapTo(HashSet()) { it.id }),
                )
            }
            MusicTarget.UP_NEXT -> {
                val before = player.queueSnapshot()
                playback.replaceUpcomingQueue(tracks, sourceTitle = card.title)
                Reply(
                    ChatText.of(R.string.soundly_chat_up_next, card.title),
                    card.copy(isInPlayer = true),
                    before,
                )
            }
        }
    }

    private fun introduce(card: MusicCard): ChatText {
        val plan = card.session.plan
        val count = card.tracks.size
        return when {
            plan.strictReference -> ChatText.plural(R.plurals.soundly_chat_found_artist, count, count, plan.title)
            plan.isTasteOnly && card.session.tasteUnknown -> ChatText.of(R.string.soundly_chat_taste_unknown)
            plan.isTasteOnly -> ChatText.of(R.string.soundly_chat_found_taste)
            Random.nextBoolean() && knownIn(card) != null -> ChatText.of(R.string.soundly_chat_found_known, checkNotNull(knownIn(card)))
            else -> ChatText.plural(R.plurals.soundly_chat_found, count, count)
        }
    }

    /** Los artistas suyos que hay en la tarjeta, si además trae bastantes que no escucha. */
    private fun knownIn(card: MusicCard): Any? {
        val ranked = engine.tasteProfile().topArtistsRanked.map(NaturalLanguageQueryDetector::normalize)
        val familiar = familiarArtists()
        val artists = card.tracks.mapNotNull { it.artistNames.firstOrNull() }.distinct()
        val (known, fresh) = artists.partition { NaturalLanguageQueryDetector.normalize(it) in familiar }
        if (known.isEmpty() || fresh.size < 3) return null
        return joined(known.sortedBy { ranked.indexOf(NaturalLanguageQueryDetector.normalize(it)).let { i -> if (i < 0) Int.MAX_VALUE else i } }.take(2))
    }

    private fun joined(names: List<String>): Any? = when (names.size) {
        0 -> null
        1 -> names.single()
        else -> ChatText.of(R.string.soundly_chat_two_names, names[0], names[1])
    }

    private suspend fun song(command: ChatCommand.SingleSong): Reply {
        val artist = command.artist ?: return catalog.findSong(command.text, explicit = true, familiarArtists())
            ?.let { songOrAsk(it, command.text, command.target) }
            ?: say(R.string.soundly_chat_not_found, command.text)
        val found = catalog.findSong("${command.text} de $artist", explicit = false)
            ?: return say(R.string.soundly_chat_not_found, "${command.text} – $artist")
        return singleSong(found, command.target)
    }

    /** Si varios tienen una canción con ese título, pregunta; si solo escucha a uno de ellos, es esa. */
    private suspend fun songOrAsk(found: FoundSong, title: String, target: MusicTarget): Reply {
        if (found.singers.size > 1) {
            val asked = ChatQuestion.Artist(title, found.singers.take(MAX_OPTIONS), target, isOpen = found.isDoubtful)
            if (found.isDoubtful) return ask(asked.copy(title = title.replaceFirstChar { it.uppercase() }))
            question = asked
        }
        return singleSong(found, target)
    }

    private suspend fun singleSong(found: FoundSong, target: MusicTarget): Reply {
        val song = found.song
        val name = ChatText.of(R.string.soundly_chat_song_by, song.title, song.artist)
        return when (target.orPlay()) {
            MusicTarget.PLAY -> {
                if (isDirecting) director.request(song.title, listOf(song), isNow = true) else playback.play(song, listOf(song))
                Reply(ChatText.of(R.string.soundly_chat_playing, name))
            }
            // Desde la cola no se cambia nada de lo que ya venía: solo se pone la primera.
            MusicTarget.UP_NEXT, MusicTarget.QUEUE -> {
                playback.playNext(listOf(song))
                Reply(ChatText.of(R.string.soundly_chat_song_next, name), undo = ChatUndo.QueuedSongs(setOf(song.id)))
            }
            MusicTarget.SHOW -> Reply(ChatText.of(R.string.soundly_chat_found_song), songCard(found))
        }
    }

    private suspend fun album(command: ChatCommand.Album): Reply {
        val album = catalog.findAlbum(command.text, command.mayBeArtist, command.latest, familiarArtists())
            ?: return say(R.string.soundly_chat_album_not_found, command.text)
        val card = songCard(album.songs, album.title, album.artist, album.cloudSongs)
        val reply = if (command.target == MusicTarget.SHOW) {
            Reply(ChatText.of(R.string.soundly_chat_found_album, album.title, album.artist), card)
        } else {
            deliver(card, command.target)
        }
        return if (command.playlist != null) saved(reply, command.playlist.name) else reply
    }

    private fun songCard(songs: List<Song>, title: String, subtitle: String?, cloud: List<com.soundly.cloud.Song>): MusicCard {
        val cloudById = cloud.associateBy { it.id.hashCode().toLong() }
        val session = BuiltAiSession(
            plan = SmartLocalIntentParser.parseSessionPlan("").copy(title = title),
            tracks = songs.distinctBy { it.id },
            phaseMarkers = emptyList(),
            isOfflineSession = cloud.isEmpty(),
            cloudTracks = cloudById,
        )
        return MusicCard(session, title, subtitle, isRefinable = false)
    }

    private suspend fun moreLikeCurrent(command: ChatCommand.MoreLikeCurrent): Reply {
        val song = player.currentSong ?: return say(R.string.soundly_chat_nothing_playing)
        val artist = song.artistNames.firstOrNull().orEmpty()
        val target = if (command.playlist != null) MusicTarget.SHOW else MusicTarget.QUEUE
        if (command.sameArtist) {
            return build(engine.planArtists(artist, listOf(artist), rest = "").copy(playlist = command.playlist), target, command.count)
        }
        val plan = engine.interpret("").copy(title = song.title, playlist = command.playlist, discoveryRatio = 0.6f)
        val videoId = catalog.videoIdOf(song)
        val reply = if (videoId != null) {
            build(plan.copy(referenceArtists = listOf(artist)), target, command.count, excluded = setOf(song.id), likeVideoId = videoId)
        } else {
            build(engine.interpret("parecido a $artist").copy(playlist = command.playlist), target, command.count, excluded = setOf(song.id))
        }
        val count = reply.card?.tracks?.size ?: return reply
        if (command.playlist != null) return reply
        return Reply(ChatText.plural(R.plurals.soundly_chat_queued_like, count, count, song.title), reply.card, reply.undo)
    }

    private suspend fun songByLyrics(command: ChatCommand.SongByLyrics): Reply {
        val found = catalog.findByLyrics(command.lyrics).firstOrNull() ?: return say(R.string.soundly_chat_lyrics_no_match)
        if (command.target != MusicTarget.SHOW) return singleSong(found, command.target)
        return Reply(ChatText.of(R.string.soundly_chat_lyrics_match), songCard(found))
    }

    private suspend fun albumOfCurrent(target: MusicTarget): Reply {
        val song = player.currentSong ?: return say(R.string.soundly_chat_nothing_playing)
        return album(ChatCommand.Album(albumNameOf(song) ?: return say(R.string.soundly_chat_album_not_found, song.title), target = target))
    }

    /** "Parachutes de Coldplay"; nulo si no se sabe de qué disco es. */
    private fun albumNameOf(song: Song): String? =
        listOf(catalog.cloudSongOf(song)?.album, song.album).firstOrNull { !it.isNullOrBlank() && it != UNKNOWN_ALBUM }
            ?.let { "$it de ${song.artistNames.firstOrNull() ?: song.artist}" }

    // ── Hablar ───────────────────────────────────────────────────────────────

    private fun salutation(): ChatText {
        val hello = ChatText.of(ChatListening.salutation(LocalTime.now()))
        val name = engine.settingsFlow.value.userName
        return if (name.isBlank()) hello else ChatText.of(R.string.soundly_chat_hello_named, hello, name)
    }

    /** Saluda con algo que venga a cuento: lo que suena o lo último que escuchó. */
    private suspend fun greet(): Reply {
        val hello = salutation()
        val song = player.currentSong
        if (song != null && player.isPlaying) {
            return offer(ChatCommand.MoreLikeCurrent(), R.string.soundly_chat_hello_playing, hello, ChatText.of(R.string.soundly_chat_song_by, song.title, song.artist))
        }
        val artist = lastArtist ?: return say(R.string.soundly_chat_hello_open, hello)
        return offer(songsOf(artist), R.string.soundly_chat_hello_continue, hello, artist)
    }

    private fun songsOf(artist: String) = ChatCommand.Music(artist, names = listOf(artist), subject = artist, target = MusicTarget.PLAY)

    private suspend fun feeling(command: ChatCommand.Feeling): Reply {
        val reply = build(engine.planSession(command.request), MusicTarget.SHOW)
        val card = reply.card ?: return reply
        if (command.kind in setOf(FeelingKind.SAD, FeelingKind.HEARTBROKEN)) {
            hints = listOf(R.string.soundly_chat_suggest_cheer_up, R.string.soundly_chat_suggest_calmer, R.string.soundly_chat_suggest_others).map { ChatText.of(it) }
        }
        val text = when (command.kind) {
            FeelingKind.SAD -> R.string.soundly_chat_feel_sad
            FeelingKind.HEARTBROKEN -> R.string.soundly_chat_feel_heartbroken
            FeelingKind.STRESSED -> R.string.soundly_chat_feel_stressed
            FeelingKind.ANGRY -> R.string.soundly_chat_feel_angry
            FeelingKind.TIRED -> R.string.soundly_chat_feel_tired
            FeelingKind.HAPPY -> R.string.soundly_chat_feel_happy
            FeelingKind.BORED -> R.string.soundly_chat_feel_bored
            FeelingKind.IN_LOVE -> R.string.soundly_chat_feel_in_love
            FeelingKind.BIRTHDAY -> R.string.soundly_chat_feel_birthday
            FeelingKind.BUSY -> R.string.soundly_chat_feel_busy
            FeelingKind.RAINY -> R.string.soundly_chat_feel_rainy
            FeelingKind.COLD -> R.string.soundly_chat_feel_cold
            FeelingKind.HOT -> R.string.soundly_chat_feel_hot
            FeelingKind.HUNGRY -> R.string.soundly_chat_feel_hungry
            FeelingKind.SICK -> R.string.soundly_chat_feel_sick
        }
        return Reply(ChatText.of(text), card)
    }

    private suspend fun talk(kind: TalkKind): Reply = when (kind) {
        TalkKind.HOW_ARE_YOU -> say(R.string.soundly_chat_talk_how)
        TalkKind.FINE -> say(R.string.soundly_chat_talk_fine)
        TalkKind.WHO_ARE_YOU -> say(R.string.soundly_chat_talk_who)
        TalkKind.PRAISE -> say(R.string.soundly_chat_talk_praise)
        TalkKind.LAUGH -> say(R.string.soundly_chat_talk_laugh)
        TalkKind.BYE -> say(R.string.soundly_chat_talk_bye)
        TalkKind.IN_DANGER -> say(R.string.soundly_chat_talk_danger)
        TalkKind.JOKE -> say(R.string.soundly_chat_talk_joke)
        TalkKind.ABOUT_SONG -> if (player.currentSong == null) say(R.string.soundly_chat_nothing_playing) else offer(ChatCommand.ShowLyrics, R.string.soundly_chat_talk_about_song)
        TalkKind.LOVES_THIS -> when {
            player.currentSong == null -> say(R.string.soundly_chat_talk_praise)
            player.isLiked() -> say(R.string.soundly_chat_talk_loves_saved)
            else -> offer(ChatCommand.Like(true), R.string.soundly_chat_talk_loves)
        }
        TalkKind.COMPLAINT -> {
            if (undoable() != null) hints = listOf(ChatText.of(R.string.soundly_chat_suggest_undo))
            say(R.string.soundly_chat_talk_complaint)
        }
        TalkKind.GOOD_NIGHT -> if (player.isPlaying) {
            offer(ChatCommand.SleepTimer(GOOD_NIGHT_MINUTES), R.string.soundly_chat_talk_night_playing)
        } else {
            offer(ChatCommand.Music("música tranquila para dormir", target = MusicTarget.PLAY), R.string.soundly_chat_talk_night)
        }
    }

    private suspend fun callMe(name: String): Reply {
        userSettingsRepository.updateSoundlyAiSettings { it.copy(userName = name) }
        return if (name.isEmpty()) say(R.string.soundly_chat_name_forgotten) else say(R.string.soundly_chat_name_set, name)
    }

    private fun myName(): Reply {
        val name = engine.settingsFlow.value.userName
        return if (name.isBlank()) ask(ChatQuestion.Name) else say(R.string.soundly_chat_name_known, name)
    }

    /** Solo se cuenta lo que se sabe: si la canción no la puso el chat, también se dice. */
    private fun why(): Reply {
        val song = player.currentSong ?: return say(R.string.soundly_chat_nothing_playing)
        val card = _state.value.messages.filterIsInstance<ChatMessage.Soundly>().lastOrNull { message -> message.card?.tracks.orEmpty().any { it.id == song.id } }?.card
        val source = playback.uiState.value.queueSourceTitle
        val reason = card?.session?.reasons?.get(song.id)
        director.state.value.sectionOf(song.id)?.let { return Reply(it.intro) }
        return when {
            reason == TrackReason.FromYourMusic -> say(R.string.soundly_chat_why_yours, song.title)
            reason == TrackReason.ArtistYouLike -> say(R.string.soundly_chat_why_artist, song.artistNames.firstOrNull() ?: song.artist)
            reason is TrackReason.SimilarTo -> say(R.string.soundly_chat_why_similar, reason.name)
            card != null -> say(R.string.soundly_chat_why_request, card.session.plan.originalPrompt.ifBlank { card.title })
            !source.isNullOrBlank() -> say(R.string.soundly_chat_why_not_me, source)
            else -> say(R.string.soundly_chat_why_your_queue)
        }
    }

    private suspend fun history(command: ChatCommand.History): Reply {
        val songs = listening.songs(command.period, command.isTop)
        if (songs.isEmpty()) return say(R.string.soundly_chat_history_none)
        val title = when {
            command.isTop -> R.string.soundly_chat_history_title_top
            command.period == Period.LAST -> R.string.soundly_chat_history_title_last
            command.period == Period.TODAY -> R.string.soundly_chat_history_title_today
            command.period == Period.YESTERDAY -> R.string.soundly_chat_history_title_yesterday
            command.period == Period.WEEK -> R.string.soundly_chat_history_title_week
            else -> R.string.soundly_chat_history_title_month
        }
        val card = songCard(songs, context.getString(title), subtitle = null, songs.mapNotNull(catalog::cloudSongOf))
        if (command.target != MusicTarget.SHOW) return deliver(card, command.target)
        val text = ChatText.of(
            when (command.period) {
                Period.WEEK -> if (command.isTop) R.string.soundly_chat_history_top_week else R.string.soundly_chat_history_week
                Period.MONTH -> if (command.isTop) R.string.soundly_chat_history_top_month else R.string.soundly_chat_history_month
                Period.TODAY -> R.string.soundly_chat_history_today
                Period.YESTERDAY -> R.string.soundly_chat_history_yesterday
                Period.LAST -> R.string.soundly_chat_history_last
            },
        )
        val main = joined(ChatListening.mainArtists(songs))
        return Reply(if (main == null || command.isTop) text else ChatText.of(R.string.soundly_chat_history_mostly, main, text), card)
    }

    // ── Hacer algo con una canción ───────────────────────────────────────────

    private suspend fun showLyrics(): Reply {
        val song = player.currentSong ?: return say(R.string.soundly_chat_nothing_playing)
        val lyrics = withTimeoutOrNull(LYRICS_WAIT_MS) { playback.uiState.first { !it.lyrics.isLoading } }?.lyrics
        if (lyrics == null || lyrics.isEmpty) return say(R.string.soundly_chat_lyrics_none, song.title)
        _openPlayer.tryEmit(PlayerView.LYRICS)
        return say(R.string.soundly_chat_lyrics_opening, song.title)
    }

    private suspend fun video(on: Boolean): Reply {
        val song = player.currentSong ?: return say(R.string.soundly_chat_nothing_playing)
        userSettingsRepository.updateMusicVideoEnabled(on)
        if (!on) return say(R.string.soundly_chat_video_off)
        _openPlayer.tryEmit(PlayerView.COVER)
        return say(R.string.soundly_chat_video_on, song.title)
    }

    private fun pick(command: ChatCommand.Pick): Reply {
        val message = lastCard() ?: return say(R.string.soundly_chat_pick_none)
        val tracks = checkNotNull(message.card).tracks
        val index = if (command.position < 0) tracks.lastIndex else command.position - 1
        val song = tracks.getOrNull(index) ?: return say(R.string.soundly_chat_pick_none)
        val name = ChatText.of(R.string.soundly_chat_song_by, song.title, song.artist)
        return when (command.action) {
            PickAction.PLAY -> {
                playCard(message.id, index)
                say(R.string.soundly_chat_playing, name)
            }
            PickAction.QUEUE -> {
                playback.playNext(listOf(song))
                Reply(ChatText.of(R.string.soundly_chat_song_next, name), undo = ChatUndo.QueuedSongs(setOf(song.id)))
            }
            PickAction.REMOVE -> {
                removeTrack(message.id, song.id)
                if (message.card.isInPlayer) player.removeUpcoming { it.id == song.id }
                say(R.string.soundly_chat_next_removed, song.title)
            }
        }
    }

    private suspend fun download(command: ChatCommand.Download): Reply {
        if (command.onlyCurrent) return player.currentSong?.let { songActions.download(listOf(it)) } ?: say(R.string.soundly_chat_nothing_playing)
        return when (val wanted = command.wanted) {
            null -> {
                val songs = lastCard()?.card?.tracks ?: listOfNotNull(player.currentSong)
                if (songs.isEmpty()) say(R.string.soundly_chat_download_what) else songActions.download(songs)
            }
            is ChatCommand.AlbumOfCurrent -> {
                val song = player.currentSong ?: return say(R.string.soundly_chat_nothing_playing)
                download(ChatCommand.Download(ChatCommand.Album(albumNameOf(song) ?: return say(R.string.soundly_chat_album_not_found, song.title), target = MusicTarget.SHOW)))
            }
            is ChatCommand.Album -> catalog.findAlbum(wanted.text, wanted.mayBeArtist, wanted.latest, familiarArtists())
                ?.let { songActions.download(it) } ?: say(R.string.soundly_chat_album_not_found, wanted.text)
            is ChatCommand.OwnPlaylist -> {
                val playlist = wanted.name?.let { findPlaylist(it) }
                when {
                    playlist != null -> songActions.download(playlist)
                    wanted.name == null -> favorites().first.let { if (it.isEmpty()) say(R.string.soundly_chat_no_favorites) else songActions.download(it) }
                    wanted.fallback != null -> downloadFound(wanted.fallback.copy(target = MusicTarget.SHOW))
                    else -> say(R.string.soundly_chat_playlist_not_found, wanted.name)
                }
            }
            is ChatCommand.Music, is ChatCommand.SingleSong -> downloadFound(wanted)
            else -> say(R.string.soundly_chat_download_what)
        }
    }

    private suspend fun downloadFound(wanted: ChatCommand): Reply {
        val found = perform(wanted, "")
        val card = found.card ?: return found
        return songActions.download(card.tracks).let { Reply(it.text, card) }
    }

    // ── Seguir la conversación ───────────────────────────────────────────────

    private suspend fun refine(command: ChatCommand.Refine): Reply {
        val last = lastCard()
        val card = last?.card
        if (card == null || !card.isRefinable) {
            val preset = when (command.kind) {
                SessionRefinement.CALMER -> QueueDirectionPreset.CALM_DOWN
                SessionRefinement.MORE_ENERGY -> QueueDirectionPreset.BOOST_ENERGY
                SessionRefinement.MORE_NEW -> QueueDirectionPreset.DISCOVER_NEW
                SessionRefinement.MORE_FAMILIAR, null -> QueueDirectionPreset.CUSTOM
            }
            val plan = engine.planQueueDirection(preset, command.text, player.currentSong)
            return build(plan, if (player.hasTrack) MusicTarget.UP_NEXT else MusicTarget.SHOW)
        }
        val plan = card.session.plan
        val refined = if (command.kind != null) {
            engine.refine(plan, command.kind)
        } else {
            val request = FollowUpDetector.combine(plan.originalPrompt, command.text)
            if (plan.strictReference) engine.planArtists(request, plan.referenceArtists, command.text) else engine.planSession(request)
        }
        // Una playlist ya guardada no se duplica: el retoque queda a la espera de que se guarde.
        return build(refined.copy(playlist = null), targetAfter(card), card.tracks.size)
    }

    private fun targetAfter(card: MusicCard) = if (card.isInPlayer) MusicTarget.UP_NEXT else MusicTarget.SHOW

    private suspend fun another(): Reply {
        val card = lastCard()?.card ?: return music(ChatCommand.Music(""), canRephrase = false)
        if (!card.isRefinable) return build(engine.interpret(""), targetAfter(card))
        return build(card.session.plan.copy(playlist = null), targetAfter(card), card.tracks.size, excluded = shownIds())
    }

    private suspend fun more(command: ChatCommand.More): Reply {
        val card = lastCard()?.card?.takeIf { it.isRefinable }
        val toQueue = command.toQueue || card?.isInPlayer == true
        if (card == null) {
            return if (player.currentSong != null) {
                moreLikeCurrent(ChatCommand.MoreLikeCurrent(count = command.count))
            } else {
                build(engine.interpret(""), MusicTarget.SHOW, command.count)
            }
        }
        val target = if (toQueue) MusicTarget.QUEUE else MusicTarget.SHOW
        return build(card.session.plan.copy(playlist = null), target, command.count ?: TRACKS_TO_ADD, excluded = shownIds())
    }

    private fun shownIds(): Set<Long> = _state.value.messages
        .flatMap { (it as? ChatMessage.Soundly)?.card?.tracks.orEmpty() }
        .mapTo(HashSet()) { it.id }

    private suspend fun remove(command: ChatCommand.Remove): Reply {
        val wanted = NaturalLanguageQueryDetector.normalize(command.who)
        val genreArtists = if (SmartLocalIntentParser.isDescriptive(command.who)) catalog.artistsOfGenres(listOf(wanted)) else emptySet()
        val matches = { song: Song -> TasteAffinity.keysOf(song.artist).any { it == wanted || it in genreArtists } }
        val last = lastCard()?.takeIf { !command.fromQueue && it.card?.isInPlayer == false }
        val fromCard = last?.card?.tracks.orEmpty().filter(matches)
        if (last != null && fromCard.isNotEmpty()) {
            fromCard.forEach { removeTrack(last.id, it.id) }
            return Reply(ChatText.plural(R.plurals.soundly_chat_removed, fromCard.size, fromCard.size, command.who))
        }
        val before = player.queueSnapshot()
        val removed = player.removeUpcoming(matches)
        if (removed == 0) return say(R.string.soundly_chat_nothing_to_remove, command.who)
        return Reply(ChatText.plural(R.plurals.soundly_chat_removed, removed, removed, command.who), undo = before)
    }

    // ── Playlists ────────────────────────────────────────────────────────────

    private suspend fun ownPlaylists(): List<Playlist> =
        withTimeoutOrNull(PLAYLISTS_WAIT_MS) { musicRepository.userPlaylistsFlow.first { it.isNotEmpty() } }.orEmpty()

    private suspend fun findPlaylist(name: String): Playlist? {
        val wanted = NaturalLanguageQueryDetector.normalize(name)
        val named = ownPlaylists().map { it to NaturalLanguageQueryDetector.normalize(it.name) }
        return (named.firstOrNull { it.second == wanted } ?: named.firstOrNull { wanted.length >= 4 && it.second.contains(wanted) })?.first
    }

    private suspend fun ownPlaylist(command: ChatCommand.OwnPlaylist): Reply {
        val playlist = command.name?.let { findPlaylist(it) }
        if (command.name != null && playlist == null) {
            return command.fallback?.let { music(it, canRephrase = false) } ?: say(R.string.soundly_chat_playlist_not_found, command.name)
        }
        val (songs, cloud) = if (playlist == null) favorites() else songsOf(playlist)
        if (songs.isEmpty()) {
            return if (playlist == null) say(R.string.soundly_chat_no_favorites) else say(R.string.soundly_chat_playlist_empty, playlist.name)
        }
        val title = playlist?.name
            ?: ownPlaylists().firstOrNull { it.isLikesPlaylist || it.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID }?.name
            ?: context.getString(R.string.soundly_chat_favorites)
        return deliver(songCard(songs, title, subtitle = null, cloud), command.target)
    }

    private suspend fun favorites(): Pair<List<Song>, List<com.soundly.cloud.Song>> {
        val hasAccount = !userSettingsRepository.youtubeCookiesFlow.value.isNullOrBlank()
        val cloud = if (hasAccount && catalog.isCloudReady) catalog.firstPage(ACCOUNT_LIKES_ID, "") else emptyList()
        if (cloud.isNotEmpty()) return cloud.map(catalog::toLocalSong) to cloud
        return musicRepository.getSongsForPlaylist(MusicRepository.LIKED_SONGS_PLAYLIST_ID).first() to emptyList()
    }

    private suspend fun songsOf(playlist: Playlist): Pair<List<Song>, List<com.soundly.cloud.Song>> {
        if (playlist.id == MusicRepository.LIKED_SONGS_PLAYLIST_ID || playlist.isLikesPlaylist) return favorites()
        val stored = cloudPlaylists.getPlaylist(playlist.id)?.songs
            ?: musicRepository.getSongsForPlaylist(playlist.id).first().takeIf { it.isNotEmpty() }?.let { return it to emptyList() }
            ?: catalog.firstPage(playlist.id, playlist.name)
        return stored.map(catalog::toLocalSong) to stored
    }

    /** Guarda lo que trae [reply] y lo cuenta en la misma respuesta. */
    private suspend fun saved(reply: Reply, name: String?): Reply {
        val card = reply.card ?: return reply
        val saved = playlistSaver.save(card.session, name ?: card.title).getOrNull()
            ?: return Reply(ChatText.of(R.string.soundly_chat_save_failed), card, reply.undo)
        return Reply(
            ChatText.of(R.string.soundly_chat_playlist_ready),
            card.copy(title = saved.name, savedPlaylist = saved),
            reply.undo ?: ChatUndo.SavedPlaylist(saved.id),
        )
    }

    private suspend fun saveNow(id: Long, name: String?): Reply {
        val message = reply(id)
        val card = message?.card ?: return say(R.string.soundly_chat_error)
        card.savedPlaylist?.let { return if (name == null) say(R.string.soundly_chat_already_saved, it.name) else rename(name) }
        updateCard(id) { it.copy(isSaving = true) }
        val saved = playlistSaver.save(card.session, name ?: card.title).getOrNull()
        updateCard(id) { it.copy(isSaving = false, savedPlaylist = saved, title = saved?.name ?: it.title) }
        if (saved == null) return say(R.string.soundly_chat_save_failed)
        return Reply(
            ChatText.plural(R.plurals.soundly_chat_saved, saved.trackCount, saved.trackCount, saved.name),
            undo = ChatUndo.SavedPlaylist(saved.id),
        )
    }

    private suspend fun saveQueue(name: String?): Reply {
        val songs = listOfNotNull(player.currentSong) + player.upcoming
        if (songs.isEmpty()) return say(R.string.soundly_chat_nothing_playing)
        val cloud = songs.mapNotNull(catalog::cloudSongOf)
        val card = songCard(
            songs = if (cloud.isEmpty()) songs else cloud.map(catalog::toLocalSong),
            title = name ?: playback.uiState.value.queueSourceTitle?.takeIf { it.isNotBlank() } ?: songs.first().title,
            subtitle = null,
            cloud = cloud,
        )
        return saved(Reply(ChatText.of(R.string.soundly_chat_error), card.copy(isInPlayer = true)), name)
    }

    private suspend fun rename(name: String): Reply {
        val message = lastCard() ?: return say(R.string.soundly_chat_nothing_to_name)
        val saved = message.card?.savedPlaylist
        if (saved != null) musicRepository.updatePlaylist(saved.id, name, artworkSourceUri = null)
        updateCard(message.id) { it.copy(title = name, savedPlaylist = saved?.copy(name = name)) }
        return say(R.string.soundly_chat_renamed, name)
    }

    private suspend fun addCurrentTo(name: String): Reply {
        val song = player.currentSong ?: return say(R.string.soundly_chat_nothing_playing)
        val playlist = findPlaylist(name)
        if (playlist != null) {
            val added = musicRepository.addSongToPlaylist(playlist.id, song.id)
            return say(if (added) R.string.soundly_chat_added_to else R.string.soundly_chat_add_failed, song.title, playlist.name)
        }
        val cloud = listOfNotNull(catalog.cloudSongOf(song))
        val title = name.replaceFirstChar { it.uppercase() }
        val card = songCard(listOf(song), title, subtitle = null, cloud)
        val saved = playlistSaver.save(card.session, title).getOrNull() ?: return say(R.string.soundly_chat_save_failed)
        return Reply(
            ChatText.of(R.string.soundly_chat_created_with, saved.name, song.title),
            card.copy(savedPlaylist = saved, isInPlayer = true),
            ChatUndo.SavedPlaylist(saved.id),
        )
    }

    /** Agrega a una playlist suya; si no existe, propone crearla con eso mismo. */
    private suspend fun addToPlaylist(command: ChatCommand.AddToPlaylist): Reply {
        val wanted = (command.wanted as? ChatCommand.Music)?.let { it.copy(count = it.count ?: TRACKS_TO_ADD) } ?: command.wanted
        val playlist = findPlaylist(command.playlist)
        if (playlist == null) {
            val name = command.playlist.replaceFirstChar { it.uppercase() }
            val accepted = when {
                wanted is ChatCommand.Music -> wanted.copy(playlist = PlaylistRequest(name))
                wanted is ChatCommand.Album -> wanted.copy(playlist = PlaylistRequest(name))
                wanted == null && lastCard() != null -> ChatCommand.Save(name)
                else -> return say(R.string.soundly_chat_playlist_not_found, command.playlist)
            }
            return offer(accepted, R.string.soundly_chat_offer_create, name)
        }
        val found = if (wanted != null) perform(wanted, "") else null
        val card = (if (wanted != null) found?.card else lastCard()?.card)
            ?: return found ?: player.currentSong?.let { addCurrentTo(command.playlist) } ?: say(R.string.soundly_chat_nothing_playing)
        val present = songsOf(playlist).first.mapTo(HashSet()) { it.id }
        val added = songActions.addTo(playlist, card.tracks, card.session.cloudTracks, present)
        if (added.isEmpty()) {
            return if (card.tracks.all { it.id in present }) say(R.string.soundly_chat_nothing_new_for, playlist.name) else say(R.string.soundly_chat_add_failed, card.title, playlist.name)
        }
        val shown = songCard(added, card.title, card.subtitle, added.mapNotNull { card.session.cloudTracks[it.id] })
        return Reply(
            ChatText.plural(R.plurals.soundly_chat_added_many, added.size, added.size, playlist.name),
            shown.takeIf { wanted != null },
            ChatUndo.AddedToPlaylist(playlist.id, added),
        )
    }

    private suspend fun removeFromPlaylist(command: ChatCommand.RemoveFromPlaylist): Reply {
        val playlist = findPlaylist(command.playlist) ?: return say(R.string.soundly_chat_playlist_not_found, command.playlist)
        val current = player.currentSong
        if (command.who == null && current == null) return say(R.string.soundly_chat_nothing_playing)
        val who = command.who ?: checkNotNull(current).title
        val wanted = NaturalLanguageQueryDetector.normalize(who)
        val genreArtists = if (SmartLocalIntentParser.isDescriptive(who)) catalog.artistsOfGenres(listOf(wanted)) else emptySet()
        val matches = songsOf(playlist).first.filter { song ->
            if (command.who == null) return@filter song.id == current?.id
            NaturalLanguageQueryDetector.normalize(song.title) == wanted || TasteAffinity.keysOf(song.artist).any { it == wanted || it in genreArtists }
        }
        val removed = songActions.removeFrom(playlist.id, matches)
        if (removed.isEmpty()) return say(R.string.soundly_chat_not_in_playlist, who, playlist.name)
        return Reply(
            ChatText.plural(R.plurals.soundly_chat_removed, removed.size, removed.size, playlist.name),
            undo = ChatUndo.RemovedFromPlaylist(playlist.id, removed),
        )
    }

    private suspend fun renamePlaylist(command: ChatCommand.RenamePlaylist): Reply {
        val playlist = findPlaylist(command.playlist) ?: return say(R.string.soundly_chat_playlist_not_found, command.playlist)
        // En las de la cuenta de YouTube Music la app no puede cambiar el nombre.
        if (playlist.isAutoGenerated || musicRepository.isYouTubeUserPlaylistId(playlist.id)) return say(R.string.soundly_chat_rename_failed, playlist.name)
        musicRepository.updatePlaylist(playlist.id, command.name, artworkSourceUri = null)
        return say(R.string.soundly_chat_renamed, command.name)
    }

    private suspend fun deletePlaylist(command: ChatCommand.DeletePlaylist): Reply {
        val playlist = findPlaylist(command.playlist) ?: return say(R.string.soundly_chat_playlist_not_found, command.playlist)
        if (playlist.isAutoGenerated || playlist.isLikesPlaylist) return say(R.string.soundly_chat_delete_failed, playlist.name)
        // Borrar no se puede deshacer: con dos del mismo nombre no se elige por la persona.
        val sameName = ownPlaylists().count { it.name.trim().equals(playlist.name.trim(), ignoreCase = true) }
        if (sameName > 1) return say(R.string.soundly_chat_delete_ambiguous, playlist.name)
        if (!command.isConfirmed) return offer(ChatCommand.DeletePlaylist(playlist.name, isConfirmed = true), R.string.soundly_chat_delete_ask, playlist.name)
        val isDeleted = musicRepository.deletePlaylist(playlist.id)
        return say(if (isDeleted) R.string.soundly_chat_deleted else R.string.soundly_chat_delete_failed, playlist.name)
    }

    private suspend fun myPlaylists(): Reply {
        val names = ownPlaylists().filterNot { it.isLikesPlaylist || it.isAutoGenerated }.map { it.name }
        if (names.isEmpty()) return offer(ChatCommand.Ask(ChatQuestion.Playlist(PlaylistRequest())), R.string.soundly_chat_playlists_none)
        hints = names.take(MAX_OPTIONS).map { ChatText.of(R.string.soundly_chat_suggest_own, it) }
        return Reply(ChatText.plural(R.plurals.soundly_chat_my_playlists, names.size, names.size))
    }

    // ── Gustos ───────────────────────────────────────────────────────────────

    private suspend fun remember(command: ChatCommand.Remember): Reply {
        val names = ChatCommandParser.namesIn(command.text)
        val terms = when {
            SmartLocalIntentParser.isDescriptive(command.text) -> listOf(command.text)
            else -> {
                val named = resolve(command.text, names, mayBeSong = false)
                // Lo que no quiere oír se respeta aunque no sea un artista del catálogo; lo que le gusta hay que encontrarlo.
                named.artists + if (command.liked) emptyList() else named.missing
            }
        }
        if (terms.isEmpty()) return say(R.string.soundly_chat_not_found, command.text)
        val before = engine.settingsFlow.value
        fun List<String>.minusTerms() = filterNot { old -> terms.any { sameTerm(it, old) } }
        userSettingsRepository.updateSoundlyAiSettings {
            it.copy(
                loved = it.loved.minusTerms() + if (command.liked) terms else emptyList(),
                avoided = it.avoided.minusTerms() + if (command.liked) emptyList() else terms,
            )
        }
        return Reply(
            ChatText.of(if (command.liked) R.string.soundly_chat_loved else R.string.soundly_chat_avoided, terms.joinToString(", ")),
            undo = ChatUndo.Tastes(before.loved, before.avoided),
        )
    }

    private suspend fun forget(text: String?): Reply {
        val before = engine.settingsFlow.value
        fun List<String>.kept() = if (text == null) emptyList() else filterNot { sameTerm(it, text) }
        val loved = before.loved.kept()
        val avoided = before.avoided.kept()
        if (loved.size == before.loved.size && avoided.size == before.avoided.size) {
            return if (text == null) say(R.string.soundly_chat_nothing_to_forget) else say(R.string.soundly_chat_no_problem_with, text)
        }
        userSettingsRepository.updateSoundlyAiSettings { it.copy(loved = loved, avoided = avoided) }
        return Reply(
            if (text == null) ChatText.of(R.string.soundly_chat_forgot_all) else ChatText.of(R.string.soundly_chat_no_problem_with, text),
            undo = ChatUndo.Tastes(before.loved, before.avoided),
        )
    }

    private fun sameTerm(a: String, b: String) = NaturalLanguageQueryDetector.normalize(a) == NaturalLanguageQueryDetector.normalize(b)

    private fun tasteSummary(): Reply {
        val avoided = engine.settingsFlow.value.avoided
        val top = engine.tasteProfile().topArtistsRanked.take(5)
            .map(::nameCase)
        val likes = if (top.isEmpty()) ChatText.of(R.string.soundly_chat_taste_unknown) else ChatText.of(R.string.soundly_chat_taste_top, top.joinToString(", "))
        return Reply(if (avoided.isEmpty()) likes else ChatText.of(R.string.soundly_chat_taste_avoided, likes, avoided.joinToString(", ")))
    }

    // ── Botones de una respuesta ─────────────────────────────────────────────

    fun playCard(id: Long, startIndex: Int = 0) {
        val card = reply(id)?.card ?: return
        val song = card.tracks.getOrNull(startIndex) ?: return
        scope.launch {
            if (card.session.plan.phases.size > 1 && engine.settingsFlow.value.autoCrossmixArc) {
                runCatching { audioSettingsRepository.updateAutoMixEnabled(true) }
            }
            if (startIndex == 0) {
                playback.playCollection(card.tracks, startShuffled = false, sourceTitle = card.title)
            } else {
                playback.play(song, card.tracks, sourceTitle = card.title)
            }
            updateCard(id) { it.copy(isInPlayer = true) }
            refreshSuggestions()
        }
    }

    fun saveCard(id: Long) {
        if (reply(id)?.card?.isSaving != false) return
        scope.launch {
            val answer = saveNow(id, name = null)
            // El botón ya enseña que se guardó; solo hace falta hablar si algo salió mal.
            if (reply(id)?.card?.savedPlaylist == null) append(ChatMessage.Soundly(nextId++, answer.text)) else updateReply(id) { it.copy(undo = answer.undo) }
        }
    }

    fun removeTrack(id: Long, songId: Long) {
        val card = reply(id)?.card ?: return
        val index = card.tracks.indexOfFirst { it.id == songId }.takeIf { it >= 0 } ?: return
        val song = card.tracks[index]
        updateCard(id) {
            it.copy(
                session = it.session.copy(
                    tracks = it.session.tracks - song,
                    phaseMarkers = it.session.phaseMarkers.map { m -> if (m.startIndex > index) m.copy(startIndex = m.startIndex - 1) else m },
                ),
                savedPlaylist = it.savedPlaylist?.let { saved -> saved.copy(trackCount = (saved.trackCount - 1).coerceAtLeast(0)) },
            )
        }
        card.savedPlaylist?.let { saved -> scope.launch { runCatching { playlistSaver.removeTrack(saved.id, song) } } }
    }

    private fun undoable() = _state.value.messages.lastOrNull { it is ChatMessage.Soundly && it.undo != null && !it.isUndone }

    private suspend fun undoLast(): Reply {
        val last = undoable()
        if (last == null) return say(R.string.soundly_chat_nothing_to_undo)
        undoNow(last.id)
        return say(R.string.soundly_chat_undone)
    }

    fun undo(id: Long) {
        scope.launch { undoNow(id) }
    }

    private suspend fun undoNow(id: Long) {
        val message = reply(id)?.takeIf { !it.isUndone } ?: return
        when (val undo = message.undo ?: return) {
            is ChatUndo.QueueChange -> {
                if (undo.sourceTitle != SoundlyDirector.SOURCE) director.stop()
                player.restoreQueue(undo)
            }
            is ChatUndo.QueuedSongs -> player.removeUpcoming { it.id in undo.ids }
            is ChatUndo.SavedPlaylist -> playlistSaver.delete(undo.id)
            is ChatUndo.AddedToPlaylist -> songActions.removeFrom(undo.id, undo.songs)
            is ChatUndo.RemovedFromPlaylist -> songActions.addBack(undo.id, undo.songs)
            ChatUndo.Timer -> playback.cancelSleepTimer()
            is ChatUndo.Tastes -> userSettingsRepository.updateSoundlyAiSettings { it.copy(loved = undo.loved, avoided = undo.avoided) }
        }
        updateReply(id) { it.copy(isUndone = true, card = it.card?.copy(savedPlaylist = null, isInPlayer = false)) }
        if (message.undo is ChatUndo.SavedPlaylist) {
            // La misma playlist puede estar en la tarjeta de una respuesta anterior.
            _state.value.messages.filterIsInstance<ChatMessage.Soundly>()
                .filter { it.card?.savedPlaylist?.id == message.undo.id }
                .forEach { other -> updateCard(other.id) { it.copy(savedPlaylist = null) } }
        }
    }

    // ── Sugerencias ──────────────────────────────────────────────────────────

    private fun refreshSuggestions() = _state.update { it.copy(suggestions = if (it.isWorking) emptyList() else suggestions()) }

    private fun suggestions(): List<ChatText> {
        when (val asked = question) {
            ChatQuestion.Timer -> return listOf(
                R.string.soundly_chat_suggest_15m,
                R.string.soundly_chat_suggest_30m,
                R.string.soundly_chat_suggest_1h,
                R.string.soundly_chat_suggest_end_of_song,
            ).map { ChatText.of(it) }
            is ChatQuestion.Artist -> if (asked.isOpen) return asked.options.map(::asIs)
            is ChatQuestion.Song, is ChatQuestion.Album -> {
                val surprise = listOfNotNull(ChatText.of(R.string.soundly_chat_suggest_surprise).takeIf { asked is ChatQuestion.Song })
                return favoriteNames().map(::asIs) + surprise
            }
            is ChatQuestion.Playlist -> return listOf(R.string.soundly_chat_suggest_taste, R.string.soundly_chat_suggest_workout).map { ChatText.of(it) } +
                favoriteNames().take(2).map(::asIs)
            is ChatQuestion.Offer -> return listOf(R.string.soundly_chat_suggest_yes, R.string.soundly_chat_suggest_no).map { ChatText.of(it) }
            ChatQuestion.Alarm, ChatQuestion.Name -> return emptyList()
            null -> Unit
        }
        if (hints.isNotEmpty()) return hints
        val last = _state.value.messages.lastOrNull() as? ChatMessage.Soundly
        val refine = listOf(R.string.soundly_chat_suggest_calmer, R.string.soundly_chat_suggest_energy).map { ChatText.of(it) }
        if (last?.card?.isRefinable == true && !last.isUndone) {
            return refine + ChatText.of(R.string.soundly_chat_suggest_others) + ChatText.of(R.string.soundly_chat_suggest_more)
        }
        val likeThis = listOfNotNull(ChatText.of(R.string.soundly_chat_suggest_like_this).takeIf { player.hasTrack })
        if (isDirecting) return likeThis + refine
        val direct = ChatText.of(R.string.soundly_chat_suggest_direct)
        if (origin == ChatOrigin.PLAYER && player.hasTrack) {
            return listOf(direct) + likeThis + refine.first() + ChatText.of(R.string.soundly_chat_suggest_clear_queue)
        }
        val mix = listOfNotNull(mixIdea.takeIf { it.size == 2 }?.let { ChatText.of(R.string.soundly_chat_suggest_mix, it[0], it[1]) })
        val goOn = listOfNotNull(lastArtist?.takeIf { !player.hasTrack }?.let { ChatText.of(R.string.soundly_chat_suggest_continue, it) })
        val yesterday = listOfNotNull(ChatText.of(R.string.soundly_chat_suggest_yesterday).takeIf { playedYesterday })
        return (listOf(direct, ChatText.of(R.string.soundly_chat_suggest_taste)) + likeThis + goOn + mix + yesterday + ChatText.of(R.string.soundly_chat_suggest_playlist)).take(4)
    }

    private fun asIs(name: String) = ChatText.of(R.string.soundly_chat_as_is, name)

    private fun favoriteNames(): List<String> = engine.tasteProfile().topArtistsRanked.take(3).map(::nameCase)

    private companion object {
        const val MAX_MESSAGES = 60
        const val TURNS_REMEMBERED = 8
        const val MAX_OPTIONS = 4
        const val TRACKS_TO_ADD = 10
        const val TRACKS_PER_SECTION = 5
        const val SKIPS_TO_OFFER = 3
        const val GOOD_NIGHT_MINUTES = 30
        const val LYRICS_WAIT_MS = 4_000L

        /** Desde aquí un título se parece lo bastante para proponerlo aunque no coincida. */
        const val CLOSE_ENOUGH = 0.5f
        const val SAME_TITLE = 0.9f

        /** El que pone el catálogo cuando no sabe el disco. */
        const val UNKNOWN_ALBUM = "Soundly Cloud"
        const val PLAYLISTS_WAIT_MS = 2_500L
        const val ACCOUNT_LIKES_ID = "LM"
    }
}
