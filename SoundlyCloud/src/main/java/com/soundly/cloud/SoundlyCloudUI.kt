package com.soundly.cloud

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.memory.MemoryCache
import coil.request.ImageRequest
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiProgressRing
import java.util.concurrent.CancellationException
import kotlin.math.abs
import kotlin.math.sign

private sealed interface StandaloneCloudPane {
    val depth: Int

    data object Main : StandaloneCloudPane {
        override val depth: Int = 0
    }

    data class Artist(
        val token: Int,
        val transitionKey: String?,
    ) : StandaloneCloudPane {
        override val depth: Int = 1
    }

    data class Collection(
        val id: String,
        val token: Int,
        val transitionKey: String?,
    ) : StandaloneCloudPane {
        override val depth: Int = 1
    }
}

private class StandalonePaneTracker {
    var nextToken: Int = 1
    var activeArtistPane: StandaloneCloudPane.Artist? = null
    var lastCollectionId: String? = null
    var activeCollectionPane: StandaloneCloudPane.Collection? = null
    var cachedArtistState: ArtistDetailUiState? = null
    var cachedDetailState: DetailUiState? = null
}

private fun standalonePaneSaveKey(pane: StandaloneCloudPane): String = when (pane) {
    StandaloneCloudPane.Main -> "main"
    is StandaloneCloudPane.Artist -> "artist_${pane.token}"
    is StandaloneCloudPane.Collection -> "collection_${pane.token}_${pane.id}"
}

private fun AnimatedContentTransitionScope<StandaloneCloudPane>.standaloneContainerTransition(): ContentTransform {
    val goingForward = targetState.depth >= initialState.depth
    val cardOrigin = TransformOrigin(0.5f, 0.22f)

    val recedeSpring = spring<Float>(
        dampingRatio = ContainerOpenDamping,
        stiffness = ContainerOpenStiffness,
        visibilityThreshold = 0.001f,
    )
    val returnSpec = tween<Float>(
        durationMillis = ContainerCloseMillis,
        easing = ContainerCloseEasing,
    )

    return if (goingForward) {
        (fadeIn(animationSpec = tween(300)) togetherWith
            (scaleOut(animationSpec = recedeSpring, targetScale = 0.92f) +
                fadeOut(animationSpec = recedeSpring, targetAlpha = 0.45f)))
            .apply { targetContentZIndex = 1f }
    } else {
        ((scaleIn(animationSpec = returnSpec, initialScale = 0.92f) +
            fadeIn(animationSpec = returnSpec, initialAlpha = 0.45f)) togetherWith
            (scaleOut(
                animationSpec = tween(260),
                targetScale = 0.82f,
                transformOrigin = cardOrigin,
            ) + fadeOut(animationSpec = tween(180))))
            .apply { targetContentZIndex = -1f }
    }
}

@Composable
fun SoundlyCloudHeader(
    onBack: () -> Unit,
    title: String = stringResource(R.string.soundly_cloud),
    onDownloadManagerClick: (() -> Unit)? = null
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        val bgColor = MaterialTheme.colorScheme.background
        val surfaceVariantColor = MaterialTheme.colorScheme.surfaceVariant

        LegacyBlurView(
            modifier = Modifier
                .fillMaxWidth()
                .height(115.dp),
            blurRadius = 15f,
            tintColor = bgColor.copy(alpha = 0.8f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Black,
                                0.5f to Color.Black,
                                0.85f to Color.Black.copy(alpha = 0.3f),
                                1.0f to Color.Transparent,
                                startY = 0f,
                                endY = size.height
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 23.dp, vertical = 8.dp)
                .height(32.dp),
            contentAlignment = Alignment.Center
        ) {
            LegacyBlurView(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(32.dp)
                    .clip(CircleShape),
                blurRadius = 10f,
                tintColor = surfaceVariantColor.copy(alpha = 0.4f)
            ) {
                IconButton(
                    onClick = onBack,
                    interactionSource = remember { MutableInteractionSource() },
                    modifier = Modifier.fillMaxSize(),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 48.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (onDownloadManagerClick != null) {
                LegacyBlurView(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(32.dp)
                        .clip(CircleShape),
                    blurRadius = 10f,
                    tintColor = surfaceVariantColor.copy(alpha = 0.4f)
                ) {
                    IconButton(
                        onClick = onDownloadManagerClick,
                        modifier = Modifier.fillMaxSize(),
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileDownload,
                            contentDescription = stringResource(R.string.downloads),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun SoundlyCloudScreen(
    viewModel: SoundlyCloudViewModel = hiltViewModel(),
    onArtistClick: ((String, String, String, String) -> Unit)? = null,
    onAlbumClick: ((String, String, String, String) -> Unit)? = null,
    onPlaylistClick: ((String, String, String, String) -> Unit)? = null,
    onSongClick: ((Song, List<Song>) -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadProgressState = remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            try {
                // La mayoría del trabajo ya se hizo en AppGlobal o CloudRepository
                YoutubeDL.getInstance().init(context.applicationContext)

                // Actualizar binarios de yt-dlp en segundo plano
                YoutubeDL.getInstance().updateYoutubeDL(context.applicationContext)
                android.util.Log.d("SoundlyCloudUI", "Tareas en segundo plano de YoutubeDL e inicialización completadas")
            } catch (e: Exception) {
                android.util.Log.e("SoundlyCloudUI", "Fallo en tareas en segundo plano de YoutubeDL: ${e.message}", e)
            }
        }
    }

    val openDownloadManager: () -> Unit = {
        val intent = Intent(context, DownloadManagerActivity::class.java)
        context.startActivity(intent)
    }

    val outerSharedScope = LocalContainerTransformScope.current

    if (outerSharedScope != null || LocalMochiContainerHost.current != null) {
        // Embebido dentro de :app (p. ej. HomeScreen / HomeDetailMochiHost):
        // NO crear un SharedTransitionLayout anidado; las tarjetas se registran directamente
        // en el LocalContainerTransformScope y LocalContainerTransformVisibility de :app.
        val hasInternalDetail = uiState.artistDetailState != null || uiState.detailState != null
        BackHandler(enabled = hasInternalDetail || uiState.isSearchCommitted) {
            viewModel.onBackToSearch()
        }

        Box(
            Modifier
                .fillMaxSize()
                .interceptSwipeBack(enabled = hasInternalDetail || uiState.isSearchCommitted) {
                    viewModel.onBackToSearch()
                },
        ) {
        when {
            uiState.artistDetailState != null -> {
                ArtistDetailScreen(
                    state = uiState.artistDetailState!!,
                    viewModel = viewModel,
                    transitionKey = null,
                    onBack = { viewModel.onBackToSearch() },
                    onDownloadManagerClick = openDownloadManager,
                    onPlaylistClick = onPlaylistClick,
                    onSongClick = onSongClick,
                )
            }
            uiState.detailState != null -> {
                DetailScreen(
                    state = uiState.detailState!!,
                    viewModel = viewModel,
                    transitionKey = null,
                    onBack = { viewModel.onBackToSearch() },
                    onDownloadManagerClick = openDownloadManager,
                )
            }
            else -> {
                SoundlyCloudMainContent(
                    uiState = uiState,
                    viewModel = viewModel,
                    downloadProgressState = downloadProgressState,
                    onArtistClick = onArtistClick,
                    onAlbumClick = onAlbumClick,
                    onPlaylistClick = onPlaylistClick,
                    onSongClick = onSongClick,
                    onBack = onBack,
                    onDownloadManagerClick = openDownloadManager,
                )
            }
        }
        }
    } else {
        // Ejecutándose standalone en SoundlyCloudActivity:
        // SharedTransitionLayout + AnimatedContent propio con los relojes exactos de Mochy-Music.
        val tracker = remember { StandalonePaneTracker() }
        if (uiState.artistDetailState != null) {
            tracker.cachedArtistState = uiState.artistDetailState
        }
        if (uiState.detailState != null) {
            tracker.cachedDetailState = uiState.detailState
        }

        val currentPane: StandaloneCloudPane = when {
            uiState.artistDetailState != null -> {
                tracker.lastCollectionId = null
                tracker.activeCollectionPane = null
                tracker.activeArtistPane ?: StandaloneCloudPane.Artist(
                    token = tracker.nextToken++,
                    transitionKey = consumePendingContainerTransformKey(),
                ).also { tracker.activeArtistPane = it }
            }
            uiState.detailState != null -> {
                tracker.activeArtistPane = null
                val detail = uiState.detailState!!
                val existing = tracker.activeCollectionPane
                if (existing != null && tracker.lastCollectionId == detail.id) {
                    existing
                } else {
                    StandaloneCloudPane.Collection(
                        id = detail.id,
                        token = tracker.nextToken++,
                        transitionKey = consumePendingContainerTransformKey(),
                    ).also {
                        tracker.lastCollectionId = detail.id
                        tracker.activeCollectionPane = it
                    }
                }
            }
            else -> {
                tracker.activeArtistPane = null
                tracker.lastCollectionId = null
                tracker.activeCollectionPane = null
                StandaloneCloudPane.Main
            }
        }

        val transitionState = remember { SeekableTransitionState(currentPane) }
        val transition = rememberTransition(transitionState)
        val animScope = rememberCoroutineScope()
        val saveableStateHolder = rememberSaveableStateHolder()
        val activeSaveKeys = remember { HashSet<String>() }

        LaunchedEffect(currentPane) {
            transitionState.animateTo(targetState = currentPane)
        }

        LaunchedEffect(transition.currentState, transition.targetState, currentPane) {
            if (transition.currentState == currentPane && transition.targetState == currentPane) {
                val validKeys = setOf("main", standalonePaneSaveKey(currentPane))
                val staleKeys = activeSaveKeys.filter { it !in validKeys }
                staleKeys.forEach { key ->
                    saveableStateHolder.removeState(key)
                    activeSaveKeys.remove(key)
                }
            }
        }

        PredictiveBackHandler(enabled = currentPane != StandaloneCloudPane.Main) { progress ->
            try {
                progress.collect { event ->
                    transitionState.seekTo(event.progress, StandaloneCloudPane.Main)
                }
                viewModel.onBackToSearch()
            } catch (e: CancellationException) {
                animScope.launch {
                    transitionState.animateTo(currentPane)
                }
                throw e
            }
        }

        BackHandler(enabled = currentPane == StandaloneCloudPane.Main && uiState.isSearchCommitted) {
            viewModel.onBackToSearch()
        }

        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedScope = this
            transition.AnimatedContent(
                modifier = Modifier.fillMaxSize(),
                transitionSpec = { standaloneContainerTransition() },
            ) { pane ->
                val visibilityScope = this
                val saveKey = remember(pane) {
                    standalonePaneSaveKey(pane).also { activeSaveKeys.add(it) }
                }
                saveableStateHolder.SaveableStateProvider(saveKey) {
                    CompositionLocalProvider(
                        LocalContainerTransformScope provides sharedScope,
                        LocalContainerTransformVisibility provides visibilityScope,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                        ) {
                            when (pane) {
                                StandaloneCloudPane.Main -> {
                                    SoundlyCloudMainContent(
                                        uiState = uiState,
                                        viewModel = viewModel,
                                        downloadProgressState = downloadProgressState,
                                        onArtistClick = onArtistClick,
                                        onAlbumClick = onAlbumClick,
                                        onPlaylistClick = onPlaylistClick,
                                        onSongClick = onSongClick,
                                        onBack = onBack,
                                        onDownloadManagerClick = openDownloadManager,
                                    )
                                }
                                is StandaloneCloudPane.Artist -> {
                                    val artistState = uiState.artistDetailState ?: tracker.cachedArtistState
                                    if (artistState != null) {
                                        val activeStandaloneKey = pane.transitionKey
                                        ArtistDetailScreen(
                                            state = artistState,
                                            viewModel = viewModel,
                                            transitionKey = activeStandaloneKey,
                                            onBack = { viewModel.onBackToSearch() },
                                            onDownloadManagerClick = openDownloadManager,
                                            onPlaylistClick = onPlaylistClick,
                                            onSongClick = onSongClick,
                                        )
                                    }
                                }
                                is StandaloneCloudPane.Collection -> {
                                    val detailState = uiState.detailState ?: tracker.cachedDetailState
                                    if (detailState != null) {
                                        val activeStandaloneKey = pane.transitionKey
                                        DetailScreen(
                                            state = detailState,
                                            viewModel = viewModel,
                                            transitionKey = activeStandaloneKey,
                                            onBack = { viewModel.onBackToSearch() },
                                            onDownloadManagerClick = openDownloadManager,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundlyCloudMainContent(
    uiState: SearchUiState,
    viewModel: SoundlyCloudViewModel,
    downloadProgressState: MutableState<Map<String, Int>>,
    onArtistClick: ((String, String, String, String) -> Unit)?,
    onAlbumClick: ((String, String, String, String) -> Unit)?,
    onPlaylistClick: ((String, String, String, String) -> Unit)?,
    onSongClick: ((Song, List<Song>) -> Unit)?,
    onBack: (() -> Unit)?,
    onDownloadManagerClick: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var downloadProgress by downloadProgressState

    fun startSongDownload(song: Song) {
        if (downloadProgress[song.id] != null) return
        downloadProgress = downloadProgress + (song.id to -1)
        scope.launch {
            viewModel.downloadSong(context, song) { p ->
                downloadProgress = downloadProgress + (song.id to p)
            }
            downloadProgress = downloadProgress - song.id
        }
    }

    val overscrollOffset = remember { Animatable(0f) }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (overscrollOffset.value != 0f && source == NestedScrollSource.UserInput) {
                    val currentSign = sign(overscrollOffset.value)
                    val availableSign = sign(available.y)
                    if (currentSign != availableSign && availableSign != 0f) {
                        val newOffset = overscrollOffset.value + available.y * 0.45f
                        val newSign = sign(newOffset)
                        if (newSign != currentSign && newSign != 0f) {
                            scope.launch { overscrollOffset.snapTo(0f) }
                            return Offset(0f, available.y - newOffset / 0.45f)
                        } else {
                            scope.launch { overscrollOffset.snapTo(newOffset) }
                            return Offset(0f, available.y)
                        }
                    }
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) {
                    val resistance = 1f - abs(overscrollOffset.value) / 1000f
                    val multiplier = (0.45f * resistance).coerceAtLeast(0.1f)
                    val newOffset = overscrollOffset.value + available.y * multiplier
                    scope.launch {
                        overscrollOffset.snapTo(newOffset)
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (overscrollOffset.value != 0f) {
                    overscrollOffset.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow
                        )
                    )
                }
                return Velocity.Zero
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(nestedScrollConnection)
                    .graphicsLayer { translationY = overscrollOffset.value }
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(modifier = Modifier.statusBarsPadding())
                Spacer(modifier = Modifier.height(70.dp))

                if (!uiState.isSearchCommitted) {
                    OutlinedTextField(
                        value = uiState.query,
                        onValueChange = { viewModel.onQueryChanged(it) },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        placeholder = { Text(stringResource(R.string.search_placeholder)) },
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (uiState.query.isNotEmpty()) IconButton({
                                viewModel.onQueryChanged("")
                            }) {
                                Icon(Icons.Default.Clear, stringResource(R.string.clear))
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(32.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); viewModel.search(uiState.query) }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        )
                    )

                    if (uiState.query.isEmpty()) {
                        SoundlyCloudHomeScreen(
                            sections = uiState.homeSections,
                            isLoading = uiState.isHomeLoading,
                            onItemClick = { item ->
                                when (item.type) {
                                    ResultType.SONG, ResultType.VIDEO -> {
                                        val song = Song(
                                            id = item.id,
                                            title = item.title,
                                            artist = item.subtitle,
                                            album = "",
                                            duration = "0:00",
                                            thumbnailUrl = item.thumbnailUrl,
                                            streamUrl = null,
                                            videoUrl = item.videoUrl.ifBlank {
                                                "https://www.youtube.com/watch?v=${item.id}"
                                            },
                                            resultType = item.type
                                        )
                                        if (onSongClick != null) {
                                            onSongClick(song, listOf(song))
                                        } else {
                                            startSongDownload(song)
                                        }
                                    }
                                    ResultType.ARTIST -> {
                                        if (onArtistClick != null) {
                                            onArtistClick(item.id, item.title, item.thumbnailUrl, item.videoUrl)
                                        } else {
                                            viewModel.loadArtistDetail(Artist(item.id, item.title, item.thumbnailUrl))
                                        }
                                    }
                                    ResultType.ALBUM -> {
                                        if (onAlbumClick != null) {
                                            onAlbumClick(item.id, item.title, item.subtitle, item.thumbnailUrl)
                                        } else {
                                            viewModel.loadDetail(item.id, item.title, item.subtitle, item.thumbnailUrl, ResultType.ALBUM)
                                        }
                                    }
                                    ResultType.PLAYLIST -> {
                                        if (onPlaylistClick != null) {
                                            onPlaylistClick(item.id, item.title, item.subtitle, item.thumbnailUrl)
                                        } else {
                                            viewModel.loadDetail(item.id, item.title, item.subtitle, item.thumbnailUrl, ResultType.PLAYLIST)
                                        }
                                    }
                                }
                            },
                            onRefresh = { viewModel.loadHome() }
                        )
                    }

                    if (uiState.suggestions.isNotEmpty()) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            items(uiState.suggestions) { suggestion ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            keyboard?.hide() // Ocultamos el teclado al elegir una sugerencia
                                            viewModel.search(suggestion)
                                        }
                                        .padding(vertical = 12.dp, horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(16.dp))
                                    Text(suggestion, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                } else {
                    ScrollableTabRow(
                        selectedTabIndex = uiState.selectedCategory.ordinal,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                        edgePadding = 0.dp,
                        divider = {},
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                Modifier.tabIndicatorOffset(tabPositions[uiState.selectedCategory.ordinal]),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    ) {
                        SearchCategory.entries.forEach { category ->
                            Tab(
                                selected = uiState.selectedCategory == category,
                                onClick = { viewModel.onCategorySelected(category) },
                                text = { Text(stringResource(category.labelResId)) }
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    val searchItemKeys = remember(uiState.results) {
                        val seen = HashSet<String>()
                        uiState.results.mapIndexed { index, item ->
                            val base = when (item) {
                                is Artist -> if (item.id.isNotBlank()) "sc_search_artist_${item.id}" else null
                                is Album -> if (item.id.isNotBlank()) "sc_search_album_${item.id}" else null
                                is Playlist -> if (item.id.isNotBlank()) "sc_search_playlist_${item.id}" else null
                                else -> null
                            }
                            if (base == null) null else if (seen.add(base)) base else "${base}_$index"
                        }
                    }

                    when {
                        uiState.isLoading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    MochiActivityIndicator(size = 28.dp)
                                    Spacer(Modifier.height(12.dp))
                                    Text(stringResource(R.string.searching), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        uiState.results.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(8.dp))
                                    Text(stringResource(R.string.no_results), style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(top = 8.dp, bottom = padding.calculateBottomPadding() + 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(uiState.results) { index, item ->
                                    val itemKey = searchItemKeys.getOrNull(index)
                                    when (item) {
                                        is Song -> {
                                            val progress = downloadProgress[item.id]
                                            SongItem(item, progress) {
                                                startSongDownload(item)
                                            }
                                        }
                                        is Artist -> ArtistItem(item, transitionKey = itemKey) {
                                            if (onArtistClick != null) {
                                                onArtistClick(item.id, item.name, item.thumbnailUrl, "")
                                            } else {
                                                viewModel.loadArtistDetail(item)
                                            }
                                        }
                                        is Album -> AlbumItem(item, transitionKey = itemKey) {
                                            if (onAlbumClick != null) {
                                                onAlbumClick(item.id, item.title, item.artist, item.thumbnailUrl)
                                            } else {
                                                viewModel.loadDetail(item.id, item.title, item.artist, item.thumbnailUrl, ResultType.ALBUM)
                                            }
                                        }
                                        is Playlist -> PlaylistItem(item, transitionKey = itemKey) {
                                            if (onPlaylistClick != null) {
                                                onPlaylistClick(item.id, item.title, item.uploader, item.thumbnailUrl)
                                            } else {
                                                viewModel.loadDetail(item.id, item.title, item.uploader, item.thumbnailUrl, ResultType.PLAYLIST)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SoundlyCloudHeader(
                onBack = {
                    if (uiState.isSearchCommitted) {
                        viewModel.onBackToSearch()
                    } else {
                        if (onBack != null) onBack() else (context as? ComponentActivity)?.finish()
                    }
                },
                title = if (uiState.isSearchCommitted) uiState.query else stringResource(R.string.soundly_cloud),
                onDownloadManagerClick = onDownloadManagerClick
            )
        }
    }
}

@Composable
fun ArtistItem(
    artist: Artist,
    transitionKey: String? = if (artist.id.isNotBlank()) "sc_search_artist_${artist.id}" else null,
    onClick: () -> Unit = {}
) {
    var loadedCacheKey by remember(transitionKey) { mutableStateOf<MemoryCache.Key?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                markContainerTransformTap(transitionKey, artist.thumbnailUrl, loadedCacheKey)
                onClick()
            }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .containerTransformSource(
                        key = transitionKey,
                        cornerRadius = CircleCornerRadius,
                        coverModel = artist.thumbnailUrl,
                    )
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val coverRequest = rememberStableCoverRequest(
                    model = artist.thumbnailUrl,
                    containerKey = transitionKey,
                    targetSizePx = 200
                )
                AsyncImage(
                    model = coverRequest,
                    onSuccess = { state ->
                        val cacheKey = state.result.memoryCacheKey
                        loadedCacheKey = cacheKey
                        recordContainerCacheKey(transitionKey, cacheKey)
                    },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Icon(
                Icons.Default.Person, null,
                modifier = Modifier.size(18.dp).background(MaterialTheme.colorScheme.primary, CircleShape).padding(2.dp),
                tint = MaterialTheme.colorScheme.onPrimary
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AlbumItem(
    album: Album,
    transitionKey: String? = if (album.id.isNotBlank()) "sc_search_album_${album.id}" else null,
    onClick: () -> Unit
) {
    var loadedCacheKey by remember(transitionKey) { mutableStateOf<MemoryCache.Key?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                markContainerTransformTap(transitionKey, album.thumbnailUrl, loadedCacheKey)
                onClick()
            }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .containerTransformSource(
                        key = transitionKey,
                        cornerRadius = 12.dp,
                        coverModel = album.thumbnailUrl,
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val coverRequest = rememberStableCoverRequest(
                    model = album.thumbnailUrl,
                    containerKey = transitionKey,
                    targetSizePx = 200
                )
                AsyncImage(
                    model = coverRequest,
                    onSuccess = { state ->
                        val cacheKey = state.result.memoryCacheKey
                        loadedCacheKey = cacheKey
                        recordContainerCacheKey(transitionKey, cacheKey)
                    },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Icon(
                Icons.Default.Album, null,
                modifier = Modifier.size(18.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(4.dp)).padding(2.dp),
                tint = MaterialTheme.colorScheme.onSecondary
            )
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                text = album.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${album.artist} • Álbum",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun PlaylistItem(
    playlist: Playlist,
    transitionKey: String? = if (playlist.id.isNotBlank()) "sc_search_playlist_${playlist.id}" else null,
    onClick: () -> Unit
) {
    var loadedCacheKey by remember(transitionKey) { mutableStateOf<MemoryCache.Key?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                markContainerTransformTap(transitionKey, playlist.thumbnailUrl, loadedCacheKey)
                onClick()
            }
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .containerTransformSource(
                        key = transitionKey,
                        cornerRadius = 12.dp,
                        coverModel = playlist.thumbnailUrl,
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val coverRequest = rememberStableCoverRequest(
                    model = playlist.thumbnailUrl,
                    containerKey = transitionKey,
                    targetSizePx = 200
                )
                AsyncImage(
                    model = coverRequest,
                    onSuccess = { state ->
                        val cacheKey = state.result.memoryCacheKey
                        loadedCacheKey = cacheKey
                        recordContainerCacheKey(transitionKey, cacheKey)
                    },
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Icon(
                Icons.Default.PlaylistPlay, null,
                modifier = Modifier.size(18.dp).background(MaterialTheme.colorScheme.tertiary, RoundedCornerShape(4.dp)).padding(2.dp),
                tint = MaterialTheme.colorScheme.onTertiary
            )
        }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(
                text = playlist.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Playlist • ${playlist.uploader}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SongItem(song: Song, downloadProgress: Int?, onDownload: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onDownload, enabled = downloadProgress == null)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(song.thumbnailUrl)
                .crossfade(true)
                .allowHardware(true)
                .build(),
            contentDescription = null,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop
        )

        Spacer(Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Normal
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = song.artist,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = " • ${song.duration}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
            if (downloadProgress != null) {
                if (downloadProgress == -1) {
                    MochiActivityIndicator(size = 24.dp)
                } else {
                    MochiProgressRing(
                        progress = (downloadProgress / 100f).coerceIn(0f, 1f),
                        size = 32.dp,
                        strokeWidth = 3.dp,
                    )
                    Text("${downloadProgress}%", style = MaterialTheme.typography.labelSmall)
                }
            } else {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = stringResource(R.string.download),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
