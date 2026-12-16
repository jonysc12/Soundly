package com.soundly.feature.library.components

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.model.Song
import com.soundly.player.LyricsUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.theme.LocalContentColor as LocalMochiContentColor
import ui.feice.mochi.theme.MochiTheme

private val SHARE_WHITESPACE_REGEX = Regex("\\s+")
private val ShareOptionCardShape = RoundedCornerShape(28.dp)
private val ShareOptionThumbBgShape = RoundedCornerShape(22.dp)
private val ShareLyricRowShape = RoundedCornerShape(22.dp)
private val SharePreviewImageShape = RoundedCornerShape(20.dp)
private val ShareThumbShape = RoundedCornerShape(16.dp)
private val ShareLyricBadgeShape = RoundedCornerShape(12.dp)

val LocalSongShareLauncher = staticCompositionLocalOf<((Song) -> Unit)?> { null }

@Immutable
data class SongShareRequest(
    val song: Song,
    val preloadedLyrics: List<String> = emptyList(),
)

internal fun LyricsUiState.shareableLines(): List<String> {
    val source = when {
        structuredLines.isNotEmpty() -> structuredLines.map { it.text }
        syncedLines.isNotEmpty() -> syncedLines.map { it.text }
        !track?.lines.isNullOrEmpty() -> track!!.lines.map { it.text }
        !plainText.isNullOrBlank() -> plainText.lineSequence().toList()
        else -> emptyList()
    }
    return source.asSequence()
        .map(String::trim)
        .filter(String::isNotBlank)
        .distinct()
        .take(250)
        .toList()
}

private enum class ShareStage {
    OPTIONS,
    LYRICS,
    PREVIEW,
}

@Immutable
data class SongShareUiState(
    val songId: Long? = null,
    val lyrics: List<String> = emptyList(),
    val lyricsLoading: Boolean = false,
    val actionLoading: Boolean = false,
    val completion: Long = 0L,
)

@HiltViewModel
class SongShareViewModel @Inject constructor(
    private val sharing: SongSharing,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SongShareUiState())
    val uiState = _uiState.asStateFlow()
    private var lyricsJob: Job? = null

    fun begin(song: Song, preloadedLyrics: List<String>) {
        if (_uiState.value.songId == song.id) {
            if (_uiState.value.lyrics.isEmpty() && preloadedLyrics.isNotEmpty()) {
                _uiState.value = _uiState.value.copy(lyrics = preloadedLyrics)
            }
            return
        }
        lyricsJob?.cancel()
        _uiState.value = SongShareUiState(
            songId = song.id,
            lyrics = preloadedLyrics,
            completion = _uiState.value.completion,
        )
    }

    fun loadLyrics(song: Song) {
        if (_uiState.value.songId == song.id &&
            (_uiState.value.lyricsLoading || _uiState.value.lyrics.isNotEmpty())
        ) return
        lyricsJob?.cancel()
        _uiState.value = _uiState.value.copy(songId = song.id, lyricsLoading = true)
        lyricsJob = viewModelScope.launch {
            try {
                val lyrics = sharing.loadLyrics(song)
                if (_uiState.value.songId == song.id) {
                    _uiState.value = _uiState.value.copy(lyrics = lyrics, lyricsLoading = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (_uiState.value.songId == song.id) {
                    _uiState.value = _uiState.value.copy(lyricsLoading = false)
                }
            }
        }
    }

    internal suspend fun renderPreviewCard(song: Song, lyrics: List<String>, style: ShareCardStyle): Bitmap =
        sharing.renderCard(song, lyrics, style, isPreview = true)

    internal fun shareFullCard(song: Song, lyrics: List<String>, style: ShareCardStyle) = runAction {
        val fullRes = sharing.renderCard(song, lyrics, style, isPreview = false)
        sharing.shareCard(song, fullRes)
    }

    fun copyLink(song: Song) = runAction { sharing.copyLink(song) }

    fun shareOriginal(song: Song) = runAction { sharing.shareOriginal(song) }

    private fun runAction(block: suspend () -> Boolean) {
        if (_uiState.value.actionLoading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(actionLoading = true)
            val success = try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            _uiState.value = _uiState.value.copy(
                actionLoading = false,
                completion = _uiState.value.completion + if (success) 1L else 0L,
            )
        }
    }
}

@Composable
fun SongShareFlowHost(
    request: SongShareRequest?,
    onDismiss: () -> Unit,
) {
    if (request == null) return
    SongShareFlowHostContent(
        request = request,
        onDismiss = onDismiss
    )
}

@Composable
private fun SongShareFlowHostContent(
    request: SongShareRequest,
    onDismiss: () -> Unit,
    viewModel: SongShareViewModel = hiltViewModel(),
) {
    val song = request.song
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Large))
    var stage by remember(song.id) { mutableStateOf(ShareStage.OPTIONS) }
    var selectedLyrics by remember(song.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var cardStyle by remember(song.id) { mutableStateOf(ShareCardStyle.SOFT) }
    val initialCompletion = remember(song.id) { uiState.completion }

    LaunchedEffect(song.id) {
        viewModel.begin(song, request.preloadedLyrics)
        sheetState.show()
    }
    LaunchedEffect(uiState.completion) {
        if (uiState.completion > initialCompletion) sheetState.hide()
    }

    BackHandler(enabled = stage != ShareStage.OPTIONS) {
        stage = if (stage == ShareStage.PREVIEW && selectedLyrics.isNotEmpty()) {
            ShareStage.LYRICS
        } else {
            ShareStage.OPTIONS
        }
    }

    MochiSheet(
        state = sheetState,
        onDismiss = onDismiss,
    ) {
        MochiSheetHeader(
            title = when (stage) {
                ShareStage.OPTIONS -> stringResource(R.string.share_music_title)
                ShareStage.LYRICS -> stringResource(R.string.share_select_lyrics_title)
                ShareStage.PREVIEW -> stringResource(R.string.share_preview_title)
            },
            navigationIcon = if (stage == ShareStage.OPTIONS) null else {
                {
                    MochiBarIconButton(
                        onClick = {
                            stage = if (stage == ShareStage.PREVIEW && selectedLyrics.isNotEmpty()) {
                                ShareStage.LYRICS
                            } else {
                                ShareStage.OPTIONS
                            }
                        },
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MochiTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
            actions = {
                MochiBarIconButton(onClick = { sheetState.hide() }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(android.R.string.cancel),
                        tint = MochiTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )

        AnimatedContent(
            targetState = stage,
            transitionSpec = { (fadeIn() togetherWith fadeOut()).using(SizeTransform(clip = false)) },
            label = "songShareStage",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { currentStage ->
            when (currentStage) {
                ShareStage.OPTIONS -> ShareOptions(
                    song = song,
                    onSongCard = {
                        selectedLyrics = emptySet()
                        stage = ShareStage.PREVIEW
                    },
                    onLyrics = {
                        stage = ShareStage.LYRICS
                        viewModel.loadLyrics(song)
                    },
                    onDirectShare = {
                        if (isLocalShareSong(song)) viewModel.shareOriginal(song) else viewModel.copyLink(song)
                    },
                    actionLoading = uiState.actionLoading,
                )

                ShareStage.LYRICS -> LyricsSelection(
                    song = song,
                    lyrics = uiState.lyrics,
                    loading = uiState.lyricsLoading,
                    selected = selectedLyrics,
                    onToggle = { index ->
                        selectedLyrics = when {
                            index in selectedLyrics -> selectedLyrics - index
                            selectedLyrics.size < 5 -> selectedLyrics + index
                            else -> selectedLyrics
                        }
                    },
                    onContinue = { stage = ShareStage.PREVIEW },
                )

                ShareStage.PREVIEW -> {
                    val chosenLyrics = remember(selectedLyrics, uiState.lyrics) {
                        selectedLyrics.sorted().mapNotNull(uiState.lyrics::getOrNull)
                    }
                    SharePreview(
                        song = song,
                        lyrics = chosenLyrics,
                        style = cardStyle,
                        onStyleChange = { cardStyle = it },
                        actionLoading = uiState.actionLoading,
                        renderPreviewCard = viewModel::renderPreviewCard,
                        onShare = { viewModel.shareFullCard(song, chosenLyrics, cardStyle) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareOptions(
    song: Song,
    onSongCard: () -> Unit,
    onLyrics: () -> Unit,
    onDirectShare: () -> Unit,
    actionLoading: Boolean,
) {
    val isLocal = remember(song.path) { isLocalShareSong(song) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "subtitle", contentType = "subtitle") {
            Text(
                text = stringResource(R.string.share_music_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        item(key = "card", contentType = "option") {
            ShareOptionRow(
                title = stringResource(R.string.share_option_card_title),
                subtitle = stringResource(R.string.share_option_card_desc),
                icon = Icons.Rounded.MusicNote,
                artwork = song,
                onClick = onSongCard,
            )
        }
        item(key = "lyrics", contentType = "option") {
            ShareOptionRow(
                title = stringResource(R.string.share_option_lyrics_title),
                subtitle = stringResource(R.string.share_option_lyrics_desc),
                icon = Icons.Rounded.Lyrics,
                artwork = song,
                onClick = onLyrics,
            )
        }
        item(key = "direct", contentType = "option") {
            ShareOptionRow(
                title = stringResource(
                    if (isLocal) R.string.share_option_audio_title else R.string.share_option_copy_link_title,
                ),
                subtitle = stringResource(
                    if (isLocal) R.string.share_option_audio_desc else R.string.share_option_copy_link_desc,
                ),
                icon = if (isLocal) Icons.Rounded.Folder else Icons.Rounded.ContentCopy,
                artwork = null,
                enabled = !actionLoading,
                onClick = onDirectShare,
            )
        }
    }
}

@Composable
private fun ShareOptionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    artwork: Song?,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val gradientBrush = remember(primary, tertiary) {
        Brush.linearGradient(listOf(primary.copy(alpha = 0.75f), tertiary.copy(alpha = 0.7f)))
    }
    val artRequest = remember(context, artwork?.id, artwork?.thumbnailUrl) {
        artwork?.let {
            ImageRequest.Builder(context)
                .data(shareArtworkModel(it))
                .size(240)
                .crossfade(true)
                .build()
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = ShareOptionCardShape,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 126.dp)
            .clip(ShareOptionCardShape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 100.dp, height = 94.dp)
                    .clip(ShareOptionThumbBgShape)
                    .background(gradientBrush),
                contentAlignment = Alignment.Center,
            ) {
                if (artRequest != null) {
                    AsyncImage(
                        model = artRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(if (icon == Icons.Rounded.Lyrics) 70.dp else 64.dp)
                            .clip(ShareThumbShape),
                    )
                    if (icon == Icons.Rounded.Lyrics) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                            shape = ShareLyricBadgeShape,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(8.dp),
                        ) {
                            Icon(
                                icon,
                                contentDescription = null,
                                modifier = Modifier
                                    .padding(5.dp)
                                    .size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                } else {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(36.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LyricsSelection(
    song: Song,
    lyrics: List<String>,
    loading: Boolean,
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    onContinue: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SongShareSummary(song = song, selected = selected, lyrics = lyrics)
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator()
                    Text(
                        stringResource(R.string.share_lyrics_loading),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            lyrics.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Icon(Icons.Rounded.Lyrics, contentDescription = null, modifier = Modifier.size(42.dp))
                    Text(
                        stringResource(R.string.share_lyrics_unavailable),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            else -> LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(
                    items = lyrics,
                    key = { index, line -> "$index:$line" },
                    contentType = { _, _ -> "lyric_line" }
                ) { index, line ->
                    val checked = index in selected
                    val enabled = checked || selected.size < 5
                    LyricLineRow(
                        line = line,
                        checked = checked,
                        enabled = enabled,
                        onClick = { onToggle(index) }
                    )
                }
            }
        }
        if (lyrics.isNotEmpty() && !loading) {
            MochiButton(
                onClick = onContinue,
                enabled = selected.isNotEmpty(),
                style = MochiButtonStyle.Filled,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
            ) {
                Text(
                    text = stringResource(R.string.share_select_action),
                    color = MochiTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun LyricLineRow(
    line: String,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        color = if (checked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = ShareLyricRowShape,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShareLyricRowShape)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = line,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                modifier = Modifier.weight(1f),
            )
            MochiCheckbox(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}

@Composable
private fun SongShareSummary(song: Song, selected: Set<Int>, lyrics: List<String>) {
    val context = LocalContext.current
    val words = remember(selected, lyrics) {
        selected.sumOf { index ->
            lyrics.getOrNull(index)?.split(SHARE_WHITESPACE_REGEX)?.size ?: 0
        }
    }
    val thumbRequest = remember(context, song.id, song.thumbnailUrl) {
        ImageRequest.Builder(context)
            .data(shareArtworkModel(song))
            .size(180)
            .crossfade(true)
            .build()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AsyncImage(
            model = thumbRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(58.dp)
                .clip(ShareThumbShape),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(R.string.share_selected_lines, selected.size, 5),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.share_selected_words, words),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SharePreview(
    song: Song,
    lyrics: List<String>,
    style: ShareCardStyle,
    onStyleChange: (ShareCardStyle) -> Unit,
    actionLoading: Boolean,
    renderPreviewCard: suspend (Song, List<String>, ShareCardStyle) -> Bitmap,
    onShare: () -> Unit,
) {
    var retryCount by remember(song, lyrics, style) { mutableStateOf(0) }
    val previewState = remember(song, lyrics, style, retryCount) { mutableStateOf<Result<Bitmap>?>(null) }
    LaunchedEffect(previewState) {
        previewState.value = try {
            Result.success(renderPreviewCard(song, lyrics, style))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    val preview = previewState.value
    val bitmap = preview?.getOrNull()
    val previewDescription = remember(song.title, song.artist, lyrics) {
        (listOf(song.title, song.artist) + lyrics).filter(String::isNotBlank).joinToString("\n")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShareCardStyle.entries.forEach { candidate ->
                val isSelected = candidate == style
                MochiButton(
                    onClick = { onStyleChange(candidate) },
                    enabled = !actionLoading,
                    style = if (isSelected) MochiButtonStyle.Filled else MochiButtonStyle.Tonal,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { selected = isSelected },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = stringResource(
                            when (candidate) {
                                ShareCardStyle.SOFT -> R.string.share_style_soft
                                ShareCardStyle.VIBRANT -> R.string.share_style_vibrant
                                ShareCardStyle.DARK -> R.string.share_style_dark
                            },
                        ),
                        color = if (isSelected) MochiTheme.colorScheme.onPrimary else MochiTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                bitmap != null -> {
                    val picture = remember(bitmap) { bitmap.asImageBitmap() }
                    val width = minOf(maxWidth, maxHeight * (9f / 16f), 360.dp)
                    Image(
                        bitmap = picture,
                        contentDescription = previewDescription,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .width(width)
                            .aspectRatio(9f / 16f)
                            .clip(SharePreviewImageShape),
                    )
                }
                preview == null -> CircularProgressIndicator()
                else -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.share_preview_failed),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    MochiButton(
                        onClick = { retryCount++ },
                        style = MochiButtonStyle.Tonal,
                    ) {
                        Text(stringResource(R.string.media_retry))
                    }
                }
            }
        }

        MochiButton(
            onClick = onShare,
            enabled = bitmap != null && !actionLoading,
            style = MochiButtonStyle.Filled,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 20.dp),
        ) {
            val contentColor = LocalMochiContentColor.current
            if (actionLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
            } else {
                Icon(
                    Icons.Rounded.Share,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(stringResource(R.string.share_action), color = contentColor, fontWeight = FontWeight.Bold)
        }
    }
}
