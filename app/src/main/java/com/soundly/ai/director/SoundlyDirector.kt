package com.soundly.ai.director

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.soundly.ai.SoundlyCoreAiEngine
import com.soundly.data.model.Song
import com.soundly.player.PlaybackManager
import com.soundly.ui.widgets.EliseWidget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.reflect.KClass

/**
 * El modo Dirigir: Soundly pone la música por secciones de unas pocas canciones con un motivo en común, y
 * prepara la siguiente poco antes de que termine la que suena para poder tener en cuenta lo que va pasando.
 *
 * Vive junto al reproductor y no en el chat: sigue con el chat cerrado y termina solo si se pone otra música.
 */
@OptIn(UnstableApi::class)
@Singleton
class SoundlyDirector @Inject internal constructor(
    @param:ApplicationContext private val context: Context,
    private val playback: PlaybackManager,
    private val songs: DirectorSongs,
    private val voice: SoundlyVoice,
    private val mind: DirectorMind,
    private val engine: SoundlyCoreAiEngine,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val saved = context.getSharedPreferences("soundly_director", Context.MODE_PRIVATE)
    private val planner = DirectorPlanner()
    private val _state = MutableStateFlow(DirectorState())
    val state: StateFlow<DirectorState> = _state.asStateFlow()

    private var player = PlayerMoment()
    private var skips = SkipWatcher()
    private val liked = ArrayList<String>()
    private val rejected = HashSet<KClass<out DirectorTheme>>()
    private val skipped = ArrayList<String>()
    private val presented = HashSet<Int>()
    private var search: Job? = null
    private var presentation: Job? = null

    /** La sección que se mandó a la cola y todavía no se ve en ella, y desde cuándo se espera. */
    private var placing: Placing? = null

    /** Se quiere pasar ya a la sección siguiente, en cuanto esté en la cola. */
    private var jump: Jump? = null
    private var hasLookedForSavedRun = false

    /** Lo que Soundly tiene pensado para después. */
    private var ahead: List<PlannedSection> = emptyList()
    private var thinking: Job? = null

    /** Cuenta lo que pasa y puede cambiarle de idea: que algo guste, que se salte, que se pida otra cosa. */
    private var turnsOfEvents = 0
    private var aheadSince = 0

    /** De qué se pidió que vaya la próxima sección. */
    private var wish: String? = null

    private class Placing(val sectionId: Int, val since: Long, val isFirst: Boolean)

    /** [BY_SKIPS] se cancela si entretanto la canción que suena acaba gustando. */
    private enum class Jump { ASKED, BY_SKIPS }

    private data class PlayerMoment(
        val songId: Long? = null,
        val index: Int = -1,
        val queue: List<Song> = emptyList(),
        val source: String? = null,
        val isPlaying: Boolean = false,
        val isFavorite: Boolean = false,
    ) {
        val song: Song? get() = queue.getOrNull(index)
        val upcoming: List<Song> get() = if (index < 0) emptyList() else queue.drop(index + 1)
    }

    init {
        scope.launch {
            playback.uiState
                .map { PlayerMoment(it.currentSongId, it.currentSongIndex, it.queue, it.queueSourceTitle, it.isPlaying, it.isCurrentSongFavorite) }
                .distinctUntilChanged()
                .flowOn(Dispatchers.Default)
                .collect(::onPlayer)
        }
        scope.launch { engine.settingsFlow.map { it.enabled }.distinctUntilChanged().collect { if (!it) stop() } }
        // El widget de Elise dice de qué va lo que suena.
        scope.launch {
            _state.map { Triple(it.isActive, it.isLooking, it.current?.id) }.distinctUntilChanged().drop(1).conflate().collect { EliseWidget.refresh(context) }
        }
    }

    // ── Órdenes ──────────────────────────────────────────────────────────────

    /**
     * Empieza a dirigir y devuelve la primera sección, o nulo si no encontró con qué. Si suena algo y no
     * [cutsCurrent], espera a que termine esa canción. [wish] es de qué se quiere que vaya, si se dijo.
     */
    suspend fun start(cutsCurrent: Boolean, wish: String? = null): DirectorSection? = withContext(Dispatchers.Main.immediate) {
        _state.value.takeIf { it.isActive }?.let { return@withContext it.current ?: it.sections.firstOrNull() }
        forgetRun()
        this@SoundlyDirector.wish = wish
        _state.value = DirectorState(isActive = true, isLooking = true)
        val found = try {
            withTimeoutOrNull(START_TIMEOUT_MS) { find() }
        } catch (cancelled: CancellationException) {
            stop()
            throw cancelled
        }
        // Pudo terminarse mientras buscaba.
        if (!_state.value.isActive) return@withContext null
        if (found == null) {
            stop()
            return@withContext null
        }
        val (section, tracks) = found
        placing = Placing(section.id, SystemClock.elapsedRealtime(), isFirst = true)
        _state.value = DirectorState(isActive = true, sections = listOf(section))
        save()
        val now = playback.uiState.value
        if (now.isShuffleEnabled) playback.toggleShuffle()
        playback.setRepeatMode(Player.REPEAT_MODE_OFF)
        if (cutsCurrent || now.currentSongId == null || !(now.isPlaying || now.isBuffering || now.isLoading)) {
            playback.playCollection(tracks, startShuffled = false, sourceTitle = SOURCE)
        } else {
            playback.replaceUpcomingQueue(tracks, SOURCE, keepUserQueue = true)
        }
        scope.launch {
            delay(PLACING_TIMEOUT_MS)
            if (placing?.let { it.isFirst && it.sectionId == section.id } == true) stop()
        }
        section
    }

    /** Deja de dirigir; lo que ya está en la cola sigue sonando. */
    fun stop() {
        forgetRun()
        hasLookedForSavedRun = true
        saved.edit { remove(KEY_RUN) }
        _state.value = DirectorState()
    }

    /** Quita lo que falta de esta sección y pasa a la siguiente, que va de [wish] si se dijo algo. */
    fun changeTheme(wish: String? = null) {
        if (!_state.value.isActive || placing?.isFirst == true) return
        turnsOfEvents++
        if (wish == null) {
            _state.value.current?.theme?.let(::reject)
        } else {
            this.wish = wish
            dropPrepared()
        }
        goToNext(Jump.ASKED)
    }

    /** Lo que ya estaba en la cola para después no va de lo que se acaba de pedir. */
    private fun dropPrepared() {
        search?.cancel()
        placing = null
        val prepared = _state.value.next ?: return
        _state.update { it.copy(sections = it.sections.take(it.sections.indexOf(it.current) + 1)) }
        playback.dropUpcoming(prepared.songIds.toSet(), thenSkip = false)
    }

    /** Una idea quitada es solo esa idea; de las demás clases, no apetece ninguna por ahora. */
    private fun reject(theme: DirectorTheme) {
        if (theme !is DirectorTheme.Request && theme !is DirectorTheme.Idea) rejected += theme::class
    }

    /** Lo que se pide en el chat mientras dirige es la próxima sección, y luego sigue por su cuenta. */
    fun request(title: String, tracks: List<Song>, isNow: Boolean) {
        val state = _state.value
        val fresh = tracks.filter { it.id != player.songId }
        val opener = fresh.firstOrNull() ?: return
        if (!state.isActive) return
        search?.cancel()
        // Lo que estaba preparado ya no viene.
        val heard = state.sections.take(state.sections.indexOf(state.current) + 1)
        val section = DirectorSection(nextId(), DirectorTheme.Request(title), fresh.map { it.id }, opener.mainArtist)
        placing = Placing(section.id, SystemClock.elapsedRealtime(), isFirst = false)
        turnsOfEvents++
        if (isNow) skips.forgive()
        jump = if (isNow) Jump.ASKED else null
        _state.update { it.copy(sections = heard + section, isLooking = false) }
        save()
        playback.replaceUpcomingQueue(fresh, SOURCE, keepUserQueue = true)
    }

    // ── Seguir al reproductor ────────────────────────────────────────────────

    private fun onPlayer(now: PlayerMoment) {
        val before = player
        player = now
        if (!_state.value.isActive) {
            if (now.source == SOURCE && now.songId != null) resumeSavedRun(now)
            return
        }
        val upcoming = now.upcoming.mapTo(HashSet()) { it.id }
        placing?.let { placed ->
            val ids = _state.value.sections.firstOrNull { it.id == placed.sectionId }?.songIds.orEmpty()
            val isThere = now.source == SOURCE && ids.any { it == now.songId || it in upcoming }
            if (isThere || (!placed.isFirst && SystemClock.elapsedRealtime() - placed.since > PLACING_TIMEOUT_MS)) placing = null
        }
        if (now.source != SOURCE) {
            // Se puso otra música. Al empezar es normal que siga ahí la de antes hasta que llegue la nueva.
            if (placing?.isFirst != true && _state.value.sections.isNotEmpty()) stop()
            return
        }
        val songId = now.songId ?: return
        // Aún se busca o se coloca la primera sección: lo que suena es de antes.
        if (placing?.isFirst == true || _state.value.sections.isEmpty()) return

        val wasSkipped = skips.onPlayer(songId, now.index, now.isPlaying, SystemClock.elapsedRealtime())
        if (wasSkipped) before.song?.mainArtist?.takeIf(String::isNotBlank)?.let { artist ->
            skipped += artist
            turnsOfEvents++
        }
        if (songId == before.songId && now.isFavorite && !before.isFavorite) {
            now.song?.mainArtist?.takeIf(String::isNotBlank)?.let { if (it !in liked) liked.add(0, it) }
            turnsOfEvents++
        }
        // Al pausar, la voz también se calla.
        if (before.isPlaying && !now.isPlaying && songId == before.songId && playback.uiState.value.run { !isBuffering && !isLoading }) hush()
        val section = _state.value.sectionOf(songId)
        // Una canción que se puso a mano en medio no cambia de qué va lo que se dirige.
        if (section != null && section != _state.value.current) {
            _state.update { it.copy(current = section) }
            if (presented.add(section.id)) {
                present(section)
                thinkAhead()
            }
        }

        val wanted = jump
        when {
            wanted == Jump.BY_SKIPS && skips.isSettled(SystemClock.elapsedRealtime()) -> cancelJump()
            wanted != null && isNextQueued(upcoming) -> jumpNow()
            wasSkipped && skips.skipsInARow >= SKIPS_TO_CHANGE && section != null -> {
                reject(section.theme)
                goToNext(Jump.BY_SKIPS)
            }
            // Con un salto ya conviene tener otra cosa lista por si viene el segundo.
            wasSkipped || (now.isPlaying && directedAhead(upcoming) <= SONGS_LEFT_TO_PREPARE) -> prepareNext()
        }
    }

    private fun directedAhead(upcoming: Set<Long>) = _state.value.sections.sumOf { section -> section.songIds.count { it in upcoming } }

    private fun isNextQueued(upcoming: Set<Long>) = _state.value.next?.songIds?.any { it in upcoming } == true

    private fun goToNext(kind: Jump) {
        skips.forgive()
        jump = kind
        if (isNextQueued(player.upcoming.mapTo(HashSet()) { it.id })) {
            jumpNow()
        } else {
            if (kind == Jump.ASKED) _state.update { it.copy(isLooking = true) }
            prepareNext()
        }
    }

    private fun jumpNow() {
        val state = _state.value
        val next = state.next ?: return
        cancelJump()
        val passed = state.sections.takeWhile { it.id != next.id }.flatMapTo(HashSet()) { it.songIds }
        playback.dropUpcoming(passed - next.songIds.toSet(), thenSkip = true)
    }

    private fun cancelJump() {
        jump = null
        _state.update { it.copy(isLooking = false) }
    }

    private fun prepareNext() {
        if (search?.isActive == true || placing != null) return
        val upcoming = player.upcoming.mapTo(HashSet()) { it.id }
        val state = _state.value
        if (isNextQueued(upcoming)) return
        // Estaba preparada, pero se vació la cola: ya no va a sonar.
        if (state.next != null) _state.update { it.copy(sections = it.sections.take(it.sections.indexOf(it.current) + 1)) }
        search = scope.launch {
            val found = find()
            if (found == null) {
                cancelJump()
                return@launch
            }
            val (section, tracks) = found
            placing = Placing(section.id, SystemClock.elapsedRealtime(), isFirst = false)
            _state.update { it.copy(sections = it.sections.takeLast(MAX_SECTIONS) + section) }
            save()
            playback.extendQueue(tracks, SOURCE)
        }
    }

    /** Se presenta [section]: lo que se tarda en leerla con calma o en decirla en voz alta. */
    private fun present(section: DirectorSection) {
        presentation?.cancel()
        _state.update { it.copy(isPresenting = true) }
        presentation = scope.launch {
            val reading = launch { delay(PRESENTATION_MS) }
            voice.present(section.intro.resolve(context))
            reading.join()
            _state.update { it.copy(isPresenting = false) }
        }
    }

    private fun hush() {
        presentation?.cancel()
        _state.update { it.copy(isPresenting = false) }
    }

    // ── Buscar ───────────────────────────────────────────────────────────────

    /** Con calma mientras suena lo de ahora: en segundo plano Android no deja usar el modelo, y así ya está pensado. */
    private fun thinkAhead() {
        if (thinking?.isActive == true || (ahead.size >= ENOUGH_AHEAD && aheadSince == turnsOfEvents)) return
        thinking = scope.launch {
            val since = turnsOfEvents
            val knowledge = songs.knowledge()
            val plan = mind.plan(scene(candidates(knowledge), knowledge), SECTIONS_AHEAD, isUrgent = false)
            if (plan.isEmpty()) return@launch
            ahead = plan
            aheadSince = since
        }
    }

    private fun candidates(knowledge: DirectorKnowledge): List<DirectorTheme> =
        planner.next(_state.value.sections.map { it.theme }, knowledge, liked, rejected)

    private suspend fun scene(candidates: List<DirectorTheme>, knowledge: DirectorKnowledge) = DirectorScene(
        now = LocalDateTime.now(),
        options = songs.options(candidates.take(OPTIONS), knowledge),
        spanish = engine.speaksSpanish(),
        loved = knowledge.artists.take(10),
        genres = knowledge.genres.take(5),
        avoided = engine.settingsFlow.value.avoided.take(8),
        played = _state.value.sections.takeLast(8).map { it.title.resolve(context) },
        liked = liked.take(3),
        skipped = skipped.takeLast(4).distinct(),
        wish = wish,
        canInvent = knowledge.isOnline,
    )

    /** Lo que Soundly quiere poner ahora, lo que más primero. */
    private suspend fun ideas(candidates: List<DirectorTheme>, knowledge: DirectorKnowledge): List<PlannedSection> {
        val wanted = wish
        val thought = ahead.filterNot { it.theme::class in rejected }
        // Si alguien espera a que cambie, vale lo ya pensado aunque haya pasado algo desde entonces.
        if (wanted == null && thought.isNotEmpty() && (aheadSince == turnsOfEvents || jump != null)) return thought
        thinking?.cancel()
        val fresh = mind.plan(scene(candidates, knowledge), count = 1, isUrgent = true)
        if (wanted != null) return fresh + PlannedSection(DirectorTheme.Idea(wanted.replaceFirstChar { it.uppercase() }))
        return fresh.ifEmpty { thought }
    }

    private suspend fun find(): Pair<DirectorSection, List<Song>>? {
        // Cada vez, porque entretanto pudo irse la conexión o decir en el chat que algo no le gusta.
        val knowledge = songs.knowledge()
        val heard = _state.value.sections.flatMap { it.songIds }
        val used = heard.toSet() + player.upcoming.map { it.id } + listOfNotNull(player.songId)
        val candidates = candidates(knowledge)
        val ideas = ideas(candidates, knowledge)
        for (planned in (ideas + candidates.take(MAX_ATTEMPTS).map { PlannedSection(it) }).distinctBy { it.theme }) {
            val found = sectionOf(planned, used, knowledge)
            // Salga o no, ya no queda pendiente.
            ahead = ahead.filterNot { it.theme == planned.theme }
            if (found != null) {
                wish = null
                return found
            }
        }
        wish = null
        // Ya sonó todo lo que había: mejor repetir algo de hace rato que quedarse en silencio.
        val justHeard = heard.takeLast(SONGS_NOT_REPEATED).toSet() + listOfNotNull(player.songId)
        val fallback = if (knowledge.isOnline) listOf(DirectorTheme.Favorites, DirectorTheme.Trending) else listOf(DirectorTheme.Favorites, DirectorTheme.Unplayed)
        return fallback.firstNotNullOfOrNull { sectionOf(PlannedSection(it), justHeard, knowledge) }
    }

    private suspend fun sectionOf(planned: PlannedSection, used: Set<Long>, knowledge: DirectorKnowledge): Pair<DirectorSection, List<Song>>? {
        val tracks = withTimeoutOrNull(THEME_TIMEOUT_MS) { songs.forTheme(planned.theme, used, knowledge) }.orEmpty()
        val opener = tracks.firstOrNull() ?: return null
        val words = planned.wordsFor(tracks.map { it.artist })
        return DirectorSection(nextId(), planned.theme, tracks.map { it.id }, opener.mainArtist, words) to tracks
    }

    private fun nextId() = (_state.value.sections.maxOfOrNull { it.id } ?: -1) + 1

    // ── Guardar y retomar ────────────────────────────────────────────────────

    private fun save() {
        val run = DirectorRun.encode(_state.value.sections)
        saved.edit { putString(KEY_RUN, run) }
    }

    /** El reproductor recuperó una cola dirigida al abrir la app: se sigue por donde iba. */
    private fun resumeSavedRun(now: PlayerMoment) {
        if (hasLookedForSavedRun) return
        hasLookedForSavedRun = true
        val sections = saved.getString(KEY_RUN, null)?.let(DirectorRun::decode).orEmpty()
        val queued = now.queue.mapTo(HashSet()) { it.id }
        if (sections.none { section -> section.songIds.any { it in queued } }) return
        val state = DirectorState(isActive = true, sections = sections)
        val current = state.sectionOf(now.songId ?: return)
        sections.takeWhile { it != current }.forEach { presented += it.id }
        current?.let { presented += it.id }
        _state.value = state.copy(current = current)
        onPlayer(now)
    }

    private fun forgetRun() {
        search?.cancel()
        presentation?.cancel()
        thinking?.cancel()
        ahead = emptyList()
        wish = null
        skipped.clear()
        placing = null
        jump = null
        skips = SkipWatcher()
        liked.clear()
        rejected.clear()
        presented.clear()
    }

    private val Song.mainArtist: String get() = artistNames.firstOrNull()?.takeIf(String::isNotBlank) ?: artist

    companion object {
        /** De dónde viene la cola mientras dirige: así se sabe si se puso otra música, también tras reabrir la app. */
        // Con "IA" para no confundirse con una playlist que se llame Elise.
        const val SOURCE = "Elise IA"

        private const val KEY_RUN = "run"
        private const val SONGS_LEFT_TO_PREPARE = 2
        private const val SKIPS_TO_CHANGE = 2
        private const val MAX_ATTEMPTS = 6

        /** Entre cuántos temas seguros elige el modelo: con más, la petición se alarga y acierta menos. */
        private const val OPTIONS = 6
        private const val SECTIONS_AHEAD = 3
        private const val ENOUGH_AHEAD = 2
        private const val MAX_SECTIONS = 30
        private const val SONGS_NOT_REPEATED = 20
        private const val PRESENTATION_MS = 6_500L
        private const val PLACING_TIMEOUT_MS = 20_000L
        private const val THEME_TIMEOUT_MS = 15_000L
        private const val START_TIMEOUT_MS = 30_000L
    }
}
