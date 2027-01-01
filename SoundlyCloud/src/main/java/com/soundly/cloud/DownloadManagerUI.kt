package com.soundly.cloud

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiProgressBar
import ui.feice.mochi.basic.MochiWavyProgressBar

data class DownloadedSong(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val duration: String,
    val thumbnailUri: Uri?,
)

class DownloadManagerViewModel : ViewModel() {
    private val _downloadedSongs = MutableStateFlow<List<DownloadedSong>>(emptyList())
    val downloadedSongs: StateFlow<List<DownloadedSong>> = _downloadedSongs.asStateFlow()

    private var loadJob: Job? = null

    fun loadDownloadedSongs(context: Context) {
        val appContext = context.applicationContext
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val songs = withContext(Dispatchers.IO) {
                queryDownloadedSongs(appContext)
            }
            _downloadedSongs.value = songs
            android.util.Log.i(
                "DownloadManagerUI",
                "Canciones descargadas cargadas exitosamente. Total: ${songs.size}",
            )
        }
    }

    private fun queryDownloadedSongs(context: Context): List<DownloadedSong> {
        val songs = mutableListOf<DownloadedSong>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
        )
        val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ? OR ${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("%SoundlyCloud%", "%OremCloud%", "%OrenCloud%")
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"
        val resolver = context.contentResolver
        val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")

        resolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val title = cursor.getString(titleCol).orEmpty().fixEncoding()
                val artist = cursor.getString(artistCol).orEmpty().fixEncoding()
                val album = cursor.getString(albumCol).orEmpty().fixEncoding()
                val albumId = cursor.getLong(albumIdCol)
                val durationMs = cursor.getLong(durationCol)
                val mediaUri = ContentUris.withAppendedId(collection, id)
                val artworkUri = resolveSafeArtworkUri(resolver, albumArtBaseUri, albumId, mediaUri)

                songs.add(
                    DownloadedSong(
                        id = id,
                        uri = mediaUri,
                        title = title,
                        artist = artist,
                        album = album,
                        duration = (durationMs / 1000).toMinSec(),
                        thumbnailUri = artworkUri,
                    ),
                )
            }
        }
        return songs
    }

    private fun resolveSafeArtworkUri(
        resolver: android.content.ContentResolver,
        albumArtBaseUri: Uri,
        albumId: Long,
        fallbackMediaUri: Uri,
    ): Uri {
        if (albumId <= 0L) return fallbackMediaUri
        val candidate = runCatching { ContentUris.withAppendedId(albumArtBaseUri, albumId) }
            .getOrNull() ?: return fallbackMediaUri
        val hasReadableArt = runCatching {
            resolver.openAssetFileDescriptor(candidate, "r")?.use { true } ?: false
        }.getOrDefault(false)
        return if (hasReadableArt) candidate else fallbackMediaUri
    }

    fun deleteSong(
        context: Context,
        song: DownloadedSong,
        onRecoverableSecurityException: (IntentSender) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        viewModelScope.launch {
            try {
                android.util.Log.i("DownloadManagerUI", "Eliminando canción local: ${song.title} (${song.id})")
                val deletedRows = withContext(Dispatchers.IO) {
                    appContext.contentResolver.delete(song.uri, null, null)
                }
                if (deletedRows > 0) {
                    val refreshed = withContext(Dispatchers.IO) { queryDownloadedSongs(appContext) }
                    _downloadedSongs.value = refreshed
                }
            } catch (recoverable: RecoverableSecurityException) {
                android.util.Log.w(
                    "DownloadManagerUI",
                    "Se requiere permiso del sistema para eliminar ${song.title}",
                    recoverable,
                )
                onRecoverableSecurityException(recoverable.userAction.actionIntent.intentSender)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                android.util.Log.e("DownloadManagerUI", "Error al eliminar la canción ${song.title}: ${e.message}", e)
            }
        }
    }
}

@Composable
fun DownloadManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: DownloadManagerViewModel = viewModel()
    val downloadedSongs by viewModel.downloadedSongs.collectAsStateWithLifecycle()
    val activeDownloads by DownloadTracker.activeDownloads.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var pendingDeleteSong by remember { mutableStateOf<DownloadedSong?>(null) }

    val deletePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val song = pendingDeleteSong
        pendingDeleteSong = null
        if (result.resultCode == Activity.RESULT_OK && song != null) {
            viewModel.deleteSong(context, song)
        }
    }

    val requestDelete: (DownloadedSong) -> Unit = remember(viewModel, context) {
        { song ->
            viewModel.deleteSong(context, song) { intentSender ->
                pendingDeleteSong = song
                deletePermissionLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
        }
    }

    // Actualizar lista cuando cambian las descargas activas (para detectar cuando terminan)
    LaunchedEffect(activeDownloads.size) {
        viewModel.loadDownloadedSongs(context)
    }

    val activeDownloadList = remember(activeDownloads) { activeDownloads.values.toList() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(modifier = Modifier.statusBarsPadding())
                Spacer(modifier = Modifier.height(70.dp))

                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    divider = {},
                    indicator = { tabPositions ->
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text(stringResource(R.string.downloading, activeDownloads.size)) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text(stringResource(R.string.downloaded, downloadedSongs.size)) },
                    )
                }

                Spacer(Modifier.height(16.dp))

                if (selectedTab == 0) {
                    if (activeDownloadList.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(R.string.no_active_downloads),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                        ) {
                            items(
                                items = activeDownloadList,
                                key = { it.songId },
                                contentType = { "active_download" },
                            ) { download ->
                                ActiveDownloadItem(download)
                            }
                        }
                    }
                } else {
                    if (downloadedSongs.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                stringResource(R.string.no_downloaded_songs),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                        ) {
                            items(
                                items = downloadedSongs,
                                key = { it.id },
                                contentType = { "downloaded_song" },
                            ) { song ->
                                DownloadedSongItem(song) {
                                    requestDelete(song)
                                }
                            }
                        }
                    }
                }
            }

            SoundlyCloudHeader(
                onBack = onBack,
                title = stringResource(R.string.manager),
            )
        }
    }
}

@Composable
fun ActiveDownloadItem(download: ActiveDownload) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(download.thumbnailUrl)
                .crossfade(true)
                .allowHardware(true)
                .build(),
            contentDescription = null,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(download.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                download.artist,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            if (download.progress == -1) {
                MochiWavyProgressBar(
                    progress = null,
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                MochiProgressBar(
                    progress = (download.progress / 100f).coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    height = 4.dp,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        if (download.progress != -1) {
            Text("${download.progress}%", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun DownloadedSongItem(song: DownloadedSong, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(24.dp),
            )
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(song.thumbnailUri)
                    .crossfade(true)
                    .allowHardware(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${song.artist} • ${song.duration}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Default.Delete,
                stringResource(R.string.delete),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}
