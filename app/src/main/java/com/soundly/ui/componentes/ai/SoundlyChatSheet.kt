package com.soundly.ui.componentes.ai

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.ai.AiEngineStatus
import com.soundly.ai.SoundlyCoreAiViewModel
import com.soundly.ai.TrackReason
import com.soundly.ai.VoicePromptController
import com.soundly.ai.chat.ChatMessage
import com.soundly.ai.chat.ChatOrigin
import com.soundly.ai.chat.ChatText
import com.soundly.ai.chat.MusicCard
import com.soundly.ai.chat.SoundlyChatAgent
import com.soundly.ai.chat.PlayerView
import com.soundly.ai.director.SoundlyVoiceState
import com.soundly.data.model.Song
import com.soundly.player.PlayerPanelRequests
import com.soundly.ui.componentes.SheetGutter
import com.soundly.ui.componentes.SoundlyMochiSheet
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.widgets.WidgetDestination
import com.soundly.ui.widgets.WidgetLaunchRequests
import kotlinx.coroutines.flow.MutableStateFlow
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiComposerBar
import ui.feice.mochi.basic.MochiComposerIconButton
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.mask.MochiFadeEdges
import ui.feice.mochi.effect.mask.mochiFadeMask
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.LocalContentColor
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp

private const val COLLAPSED_TRACKS = 3

/** Un velo suave sobre la hoja: la tarjeta agrupa sin pesar más que las carátulas. */
private const val CARD_TINT = 0.06f
private val TopFade = MochiFadeEdges(top = 24.dp)
private val CoverSize = 44.dp
private val CoverShape = MochiRoundedRectangle(10.dp)
private val BubbleShape = MochiRoundedRectangle(20.dp)
private val CardCorner = 20.dp
private val CardTopShape = RoundedCornerShape(topStart = CardCorner, topEnd = CardCorner)
private val CardShape = RoundedCornerShape(CardCorner)
private val PlaylistCoverSize = 60.dp
private val CardBottomShape = RoundedCornerShape(bottomStart = CardCorner, bottomEnd = CardCorner)
private val QuietButtonPadding = PaddingValues(horizontal = 12.dp)

/** Lo que se le pide al chat desde fuera de la app: que esté abierto y, si se tocó el micrófono, que escuche. */
internal object EliseChatRequests {
    val listen = MutableStateFlow(false)

    /** Cuántas hojas del chat hay abiertas, para no poner otra encima. */
    var openSheets = 0
}

/**
 * El chat de **Elise**, el mismo desde Inicio, Buscar y los reproductores: se pide con texto o voz y la
 * música llega en una tarjeta que se escucha o se guarda sin salir de la conversación.
 *
 * @param initialMessage lo escrito en el buscador; se envía solo si [sendInitialMessage].
 * @param onOpenPlaylist nulo donde no se puede navegar a la Biblioteca (el reproductor).
 */
@Composable
fun SoundlyChatSheet(
    origin: ChatOrigin,
    viewModel: SoundlyCoreAiViewModel,
    onDismiss: () -> Unit,
    initialMessage: String? = null,
    sendInitialMessage: Boolean = false,
    onOpenPlaylist: ((String) -> Unit)? = null,
) {
    val chat = viewModel.chat
    val state by chat.state.collectAsStateWithLifecycle()
    val settings by viewModel.aiSettings.collectAsStateWithLifecycle()
    val voice = rememberVoicePrompt(chat)

    var isStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        chat.open(origin)
        if (!isStarted) {
            isStarted = true
            val message = initialMessage?.trim().orEmpty()
            if (message.isNotEmpty()) if (sendInitialMessage) chat.send(message) else chat.draft = message
        }
    }

    DisposableEffect(Unit) {
        EliseChatRequests.openSheets++
        onDispose { EliseChatRequests.openSheets-- }
    }
    val latestVoice by rememberUpdatedState(voice)
    LaunchedEffect(Unit) {
        EliseChatRequests.listen.collect { wantsVoice ->
            if (!wantsVoice) return@collect
            EliseChatRequests.listen.value = false
            if (settings.voiceInputEnabled && !latestVoice.isListening) latestVoice.toggle()
        }
    }

    SoundlyMochiSheet(
        title = stringResource(R.string.soundly_chat_title),
        onDismissRequest = {
            voice.stop()
            onDismiss()
        },
        expanded = true,
        scrollable = false,
        header = { close -> ChatHeader(canStartOver = state.messages.isNotEmpty(), onNewChat = chat::newChat, onClose = close) },
    ) { close ->
        LaunchedEffect(Unit) {
            chat.openPlayer.collect { view ->
                if (view == PlayerView.LYRICS) PlayerPanelRequests.lyrics.value = true
                WidgetLaunchRequests.pending.value = WidgetDestination.Player
                close()
            }
        }
        val focusManager = LocalFocusManager.current
        val send: (String) -> Unit = { text ->
            focusManager.clearFocus()
            chat.send(text)
        }
        DirectorStatus(viewModel, speaks = settings.speaks, onEnd = chat::endDirecting)
        if (state.messages.isEmpty()) {
            val model by viewModel.modelStatus.collectAsStateWithLifecycle()
            EmptyChat(state.greeting, model, onDownloadModel = viewModel::downloadModel, onReturn = chat::returnToPreviousChat.takeIf { state.hasPrevious })
        } else {
            Conversation(
                messages = state.messages,
                isWorking = state.isWorking,
                chat = chat,
                onOpenPlaylist = onOpenPlaylist?.let { open ->
                    { id ->
                        close()
                        open(id)
                    }
                },
            )
        }
        // La hoja ya se aparta del teclado: sin consumirlo aquí, el campo dejaría el doble de hueco.
        Column(Modifier.consumeWindowInsets(WindowInsets.ime)) {
            if (chat.draft.isBlank() && state.suggestions.isNotEmpty()) Suggestions(state.suggestions, onPick = send)
            MochiComposerBar(
                value = chat.draft,
                onValueChange = { chat.draft = it },
                onSend = { send(chat.draft) },
                placeholder = stringResource(if (voice.isListening) R.string.soundly_chat_listening else R.string.soundly_chat_hint),
                maxLines = 4,
                canSend = chat.draft.isNotBlank() && !voice.isListening,
                backdrop = null,
                secondaryAction = if (settings.voiceInputEnabled) {
                    { VoiceButton(voice.isListening, onClick = { focusManager.clearFocus(); voice.toggle() }) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun ChatHeader(canStartOver: Boolean, onNewChat: () -> Unit, onClose: () -> Unit) {
    MochiSheetHeader(
        title = stringResource(R.string.soundly_chat_title),
        // Uno a cada lado: la cabecera de Mochi pone cada hueco en una caja y dos botones se taparían.
        navigationIcon = if (canStartOver) {
            {
                MochiBarIconButton(onClick = onNewChat) {
                    Icon(Icons.Rounded.AddComment, stringResource(R.string.soundly_chat_new), Modifier.size(20.dp), LocalContentColor.current)
                }
            }
        } else {
            null
        },
        actions = {
            MochiBarIconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, stringResource(R.string.button_close), Modifier.size(18.dp), LocalContentColor.current)
            }
        },
    )
}

/** De qué va lo que suena mientras Soundly dirige, y cómo cambiarlo. */
@Composable
private fun DirectorStatus(viewModel: SoundlyCoreAiViewModel, speaks: Boolean, onEnd: () -> Unit) {
    val now by viewModel.director.state.collectAsStateWithLifecycle()
    // Al terminar se pliega con lo último que decía.
    var state by remember { mutableStateOf(now) }
    if (now.isActive) state = now
    AnimatedVisibility(visible = now.isActive, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SheetGutter, vertical = 6.dp)
                .cardSegment(CardShape)
                .padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoundlyOrb(size = 44.dp, mood = state.mood)
                val section = state.current
                val type = MochiTheme.textStyles
                Column(Modifier.weight(1f).padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(
                        section?.title?.resolve() ?: stringResource(R.string.soundly_chat_dj_status),
                        style = type.navTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detail = when {
                        state.isLooking -> state.caption()
                        section != null -> section.intro.resolve()
                        else -> state.next?.let { stringResource(R.string.soundly_chat_dj_next, it.title.resolve()) }
                    }
                    if (detail != null) {
                        Text(detail, style = type.footnote, color = MochiTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                SpeakerButton(viewModel, speaks)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MochiChip(
                    label = stringResource(R.string.soundly_chat_dj_other_theme),
                    selected = false,
                    enabled = state.current != null && !state.isLooking,
                    onClick = viewModel.director::changeTheme,
                )
                MochiChip(label = stringResource(R.string.soundly_chat_dj_end), selected = false, onClick = onEnd)
            }
        }
    }
}

/** Que Soundly cuente cada tema en voz alta. No sale donde no hay una voz natural con la que hacerlo. */
@Composable
private fun SpeakerButton(viewModel: SoundlyCoreAiViewModel, speaks: Boolean) {
    val voice by viewModel.voice.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.voice.refresh() }
    val context = LocalContext.current
    when {
        voice.status == SoundlyVoiceState.Status.CHECKING || voice.status == SoundlyVoiceState.Status.UNSUPPORTED -> Unit
        // En cola puede pasar horas esperando wifi: ahí sigue el botón, para poder arrepentirse.
        speaks && voice.status == SoundlyVoiceState.Status.DOWNLOADING && voice.downloadedBytes > 0L -> Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { MochiActivityIndicator() }
        else -> MochiIconButton(
            onClick = { viewModel.turnVoice(!speaks) { problem -> Toast.makeText(context, problem, Toast.LENGTH_LONG).show() } },
            style = MochiButtonStyle.Text,
            size = 40.dp,
        ) {
            Icon(
                if (speaks) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                stringResource(if (speaks) R.string.soundly_ai_tts_turn_off else R.string.soundly_ai_tts_turn_on),
                Modifier.size(20.dp),
                if (speaks) MochiTheme.colorScheme.primary else MochiTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun VoiceButton(isListening: Boolean, onClick: () -> Unit) {
    MochiComposerIconButton(onClick = onClick, backdrop = null) {
        Icon(
            if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
            stringResource(R.string.soundly_ai_voice_cd),
            Modifier.size(20.dp),
            if (isListening) MochiTheme.colorScheme.primary else LocalContentColor.current,
        )
    }
}

@Composable
internal fun ColumnScope.EmptyChat(greeting: ChatText?, model: AiEngineStatus, onDownloadModel: () -> Unit, onReturn: (() -> Unit)?) {
    Column(
        modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val type = MochiTheme.textStyles
        Text(
            greeting?.resolve() ?: stringResource(R.string.soundly_chat_empty_title),
            style = type.headlineSmall.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
        )
        Text(
            stringResource(
                when (model) {
                    AiEngineStatus.GeminiNanoDownloadable -> R.string.soundly_chat_model_offer
                    is AiEngineStatus.GeminiNanoDownloading -> R.string.soundly_chat_model_coming
                    else -> R.string.soundly_chat_empty_body
                },
            ),
            style = type.body.copy(textAlign = TextAlign.Center),
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
        if (model == AiEngineStatus.GeminiNanoDownloadable) QuietButton(stringResource(R.string.soundly_chat_model_download), onDownloadModel)
        if (onReturn != null) QuietButton(stringResource(R.string.soundly_chat_return), onReturn)
    }
}

@Composable
private fun Suggestions(suggestions: List<ChatText>, onPick: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = SheetGutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 4.dp),
    ) {
        items(suggestions, key = { "${it.res}${it.args}" }) { suggestion ->
            val label = suggestion.resolve()
            MochiChip(label = label, selected = false, onClick = { onPick(label) })
        }
    }
}

// ── Conversación ─────────────────────────────────────────────────────────────

/** Una tarjeta larga son muchas filas sueltas: así solo se componen las que se ven. */
@Immutable
private sealed interface ChatRow {
    val key: String

    data class User(val message: ChatMessage.User) : ChatRow {
        override val key = "u${message.id}"
    }

    data class Answer(val message: ChatMessage.Soundly) : ChatRow {
        override val key = "a${message.id}"
    }

    /** Una playlist guardada es una sola fila, como en la Biblioteca. */
    data class PlaylistItem(val id: Long, val card: MusicCard, val isExpanded: Boolean) : ChatRow {
        override val key = "p$id"
    }

    data class CardTop(val id: Long, val card: MusicCard) : ChatRow {
        override val key = "t$id"
    }

    data class Track(val id: Long, val index: Int, val song: Song, val reason: TrackReason?, val isExpanded: Boolean) : ChatRow {
        override val key = "s$id:${song.id}"
    }

    data class CardBottom(val id: Long, val card: MusicCard, val isExpanded: Boolean) : ChatRow {
        override val key = "b$id"
    }
}

private fun rowsOf(messages: List<ChatMessage>, expanded: Set<Long>): List<ChatRow> = buildList {
    messages.forEach { message ->
        when (message) {
            is ChatMessage.User -> add(ChatRow.User(message))
            is ChatMessage.Soundly -> {
                add(ChatRow.Answer(message))
                val card = message.card?.takeIf { it.tracks.isNotEmpty() } ?: return@forEach
                val isExpanded = message.id in expanded
                if (card.savedPlaylist != null) {
                    add(ChatRow.PlaylistItem(message.id, card, isExpanded))
                    if (!isExpanded) return@forEach
                } else {
                    add(ChatRow.CardTop(message.id, card))
                }
                val visible = if (isExpanded) card.tracks else card.tracks.take(COLLAPSED_TRACKS)
                visible.forEachIndexed { i, song -> add(ChatRow.Track(message.id, i, song, card.session.reasons[song.id], isExpanded)) }
                add(ChatRow.CardBottom(message.id, card, isExpanded))
            }
        }
    }
}.asReversed()

@Composable
private fun ColumnScope.Conversation(
    messages: List<ChatMessage>,
    isWorking: Boolean,
    chat: SoundlyChatAgent,
    onOpenPlaylist: ((String) -> Unit)?,
) {
    var expanded by remember { mutableStateOf(emptySet<Long>()) }
    val rows = remember(messages, expanded) { rowsOf(messages, expanded) }
    val toggle: (Long) -> Unit = { id -> expanded = if (id in expanded) expanded - id else expanded + id }
    val listState = rememberLazyListState()
    LaunchedEffect(messages.lastOrNull()?.id, isWorking) { listState.animateScrollToItem(0) }

    LazyColumn(
        state = listState,
        reverseLayout = true,
        contentPadding = PaddingValues(start = SheetGutter, end = SheetGutter, top = 16.dp, bottom = 12.dp),
        // Al revés, "adelante" son los mensajes viejos, los que pasan por debajo de la cabecera.
        modifier = Modifier.weight(1f).fillMaxWidth().mochiFadeMask(TopFade) { if (listState.canScrollForward) 1f else 0f },
    ) {
        if (isWorking) item(key = "working", contentType = "working") { Working() }
        items(rows, key = { it.key }, contentType = { it::class }) { row ->
            when (row) {
                is ChatRow.User -> UserBubble(row.message.text)
                is ChatRow.Answer -> Answer(row.message, onUndo = { chat.undo(row.message.id) })
                is ChatRow.PlaylistItem -> PlaylistItem(
                    card = row.card,
                    isExpanded = row.isExpanded,
                    onPlay = { chat.playCard(row.id) },
                    onOpen = {
                        val playlist = row.card.savedPlaylist
                        if (onOpenPlaylist != null && playlist != null) onOpenPlaylist(playlist.id) else toggle(row.id)
                    },
                )
                is ChatRow.CardTop -> CardTop(row.card, onPlay = { chat.playCard(row.id) })
                is ChatRow.Track -> TrackRow(
                    song = row.song,
                    reason = row.reason.takeIf { row.isExpanded },
                    onPlay = { chat.playCard(row.id, row.index) },
                    onRemove = { chat.removeTrack(row.id, row.song.id) }.takeIf { row.isExpanded },
                )
                is ChatRow.CardBottom -> CardBottom(
                    card = row.card,
                    isExpanded = row.isExpanded,
                    onToggle = { toggle(row.id) },
                    onSave = { chat.saveCard(row.id) },
                )
            }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth().padding(top = 20.dp, start = 48.dp), contentAlignment = Alignment.CenterEnd) {
        Text(
            text,
            style = MochiTheme.textStyles.body,
            color = MochiTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier
                .clip(BubbleShape)
                .background(MochiTheme.colorScheme.primaryContainer)
                .padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun Answer(message: ChatMessage.Soundly, onUndo: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message.text.resolve(), style = MochiTheme.textStyles.body, modifier = Modifier.weight(1f, fill = false).widthIn(max = 480.dp))
        if (message.undo != null) {
            QuietButton(
                text = stringResource(if (message.isUndone) R.string.soundly_chat_undone_label else R.string.soundly_chat_undo),
                enabled = !message.isUndone,
                onClick = onUndo,
            )
        }
    }
}

@Composable
private fun Working() {
    val label = stringResource(R.string.soundly_chat_working)
    Box(Modifier.padding(top = 16.dp).semantics { contentDescription = label }) { MochiActivityIndicator() }
}

@Composable
private fun QuietButton(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    MochiButton(onClick = onClick, enabled = enabled, style = MochiButtonStyle.Text, contentPadding = QuietButtonPadding, minHeight = 40.dp) {
        Text(text, style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}

// ── Tarjeta de música ────────────────────────────────────────────────────────

@Composable
private fun Modifier.cardSegment(shape: Shape? = null): Modifier =
    (if (shape != null) clip(shape) else this).background(MochiTheme.colorScheme.onSurface.copy(alpha = CARD_TINT))

@Composable
private fun PlaylistItem(card: MusicCard, isExpanded: Boolean, onPlay: () -> Unit, onOpen: () -> Unit) {
    MochiListRow(
        modifier = Modifier
            .padding(top = 10.dp)
            .cardSegment(if (isExpanded) CardTopShape else CardShape)
            .padding(horizontal = 12.dp - MochiListDefaults.RowPadding, vertical = 4.dp),
        title = card.title,
        subtitle = pluralStringResource(R.plurals.soundly_chat_playlist_line, card.tracks.size, card.tracks.size),
        onClick = onOpen,
        leadingStyle = MochiListLeadingStyle.Tile,
        leadingSize = PlaylistCoverSize,
        leading = { PlaylistCover(card.tracks) },
        trailing = if (card.isInPlayer) null else { { PlayButton(onPlay) } },
    )
}

/** Cuatro portadas distintas, o una sola si no hay tantas. */
@Composable
private fun PlaylistCover(tracks: List<Song>) {
    val covers = remember(tracks) {
        val all = tracks.mapNotNull { it.cover }.distinct()
        if (all.size >= 4) all.take(4) else all.take(1)
    }
    Box(Modifier.size(PlaylistCoverSize).clip(CoverShape).background(MochiDefaults.fill())) {
        val side = if (covers.size == 4) PlaylistCoverSize / 2 else PlaylistCoverSize
        val fallback = rememberCargaPainter()
        covers.forEachIndexed { i, cover ->
            AsyncImage(
                model = cover,
                contentDescription = null,
                error = fallback,
                contentScale = ContentScale.Crop,
                modifier = Modifier.offset(x = side * (i % 2), y = side * (i / 2)).size(side),
            )
        }
    }
}

private val Song.cover: Any? get() = thumbnailUrl?.takeIf { it.isNotBlank() } ?: artworkUri

@Composable
private fun PlayButton(onClick: () -> Unit) {
    MochiIconButton(onClick = onClick, style = MochiButtonStyle.Filled, size = 40.dp) {
        Icon(Icons.Rounded.PlayArrow, stringResource(R.string.soundly_chat_play), Modifier.size(24.dp), LocalContentColor.current)
    }
}

@Composable
private fun CardTop(card: MusicCard, onPlay: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .cardSegment(CardTopShape)
            .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val type = MochiTheme.textStyles
            Text(card.title, style = type.navTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val count = pluralStringResource(R.plurals.soundly_chat_tracks, card.tracks.size, card.tracks.size)
            Text(
                if (card.subtitle == null) count else "${card.subtitle} · $count",
                style = type.footnote,
                color = MochiTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!card.isInPlayer) PlayButton(onPlay)
    }
}

@Composable
private fun TrackRow(song: Song, reason: TrackReason?, onPlay: () -> Unit, onRemove: (() -> Unit)?) {
    val why = when (reason) {
        TrackReason.FromYourMusic -> stringResource(R.string.soundly_ai_reason_yours)
        TrackReason.ArtistYouLike -> stringResource(R.string.soundly_ai_reason_artist)
        is TrackReason.SimilarTo -> stringResource(R.string.soundly_ai_reason_similar, reason.name)
        TrackReason.MatchesRequest, null -> null
    }
    val fallback = rememberCargaPainter()
    MochiListRow(
        modifier = Modifier.cardSegment().padding(horizontal = 16.dp - MochiListDefaults.RowPadding),
        title = song.title,
        subtitle = if (why == null) song.artist else "${song.artist} · $why",
        onClick = onPlay,
        leadingStyle = MochiListLeadingStyle.Tile,
        leadingSize = CoverSize,
        leading = {
            AsyncImage(
                model = song.cover,
                contentDescription = null,
                error = fallback,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(CoverSize).clip(CoverShape).background(MochiDefaults.fill()),
            )
        },
        trailing = onRemove?.let { remove ->
            {
                MochiIconButton(onClick = remove, style = MochiButtonStyle.Text, size = 36.dp) {
                    Icon(
                        Icons.Rounded.Close,
                        stringResource(R.string.soundly_ai_remove_track, song.title),
                        Modifier.size(18.dp),
                        MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@Composable
private fun CardBottom(
    card: MusicCard,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cardSegment(CardBottomShape)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val hidden = card.tracks.size - COLLAPSED_TRACKS
        if (hidden > 0) {
            QuietButton(
                text = if (isExpanded) stringResource(R.string.soundly_chat_show_less) else stringResource(R.string.soundly_chat_show_more, hidden),
                onClick = onToggle,
            )
        }
        Spacer(Modifier.weight(1f))
        when {
            card.isSaving -> MochiActivityIndicator(Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            // Una sola canción no pide una playlist entera.
            card.savedPlaylist != null || card.tracks.size < 2 -> Unit
            else -> QuietButton(stringResource(R.string.soundly_chat_save), onSave)
        }
    }
}

// ── Voz ──────────────────────────────────────────────────────────────────────

private class VoicePrompt(val isListening: Boolean, val toggle: () -> Unit, val stop: () -> Unit)

/** Dictado con permiso y con la música atenuada mientras se habla. */
@Composable
private fun rememberVoicePrompt(chat: SoundlyChatAgent): VoicePrompt {
    val context = LocalContext.current
    var isListening by remember { mutableStateOf(false) }
    val unavailable = stringResource(R.string.soundly_ai_voice_unavailable)
    val denied = stringResource(R.string.soundly_ai_voice_permission_denied)

    val controller = remember(context, chat) {
        VoicePromptController(
            context = context,
            onListeningChanged = { active ->
                isListening = active
                chat.setListening(active)
            },
            onPartialText = { chat.draft = it },
            onFinalText = chat::send,
            onError = { chat.setListening(false) },
        )
    }
    DisposableEffect(controller) {
        onDispose {
            controller.destroy()
            chat.setListening(false)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) controller.startListening() else Toast.makeText(context, denied, Toast.LENGTH_SHORT).show()
    }
    return VoicePrompt(
        isListening = isListening,
        toggle = {
            when {
                !controller.isAvailable -> Toast.makeText(context, unavailable, Toast.LENGTH_SHORT).show()
                isListening -> controller.stopListening()
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED ->
                    controller.startListening()
                else -> permission.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        stop = controller::stopListening,
    )
}
