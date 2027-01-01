package com.soundly.ui.screens.settings.pages

import com.soundly.ui.componentes.SheetColumnsRow
import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.data.repository.CacheKind
import com.soundly.data.repository.CacheStorageItem
import com.soundly.data.repository.ModelStorageItem
import com.soundly.data.repository.OfflineCollectionStorage
import com.soundly.data.repository.ScanStage
import com.soundly.data.repository.SingleTrackStorage
import com.soundly.data.repository.StorageOverview
import com.soundly.data.repository.StorageRepository
import com.soundly.data.repository.UserDataBackupRepository
import com.soundly.player.MusicCacheLimit
import com.soundly.ui.screens.accounts.MochiDestructiveConfirmDialog
import com.soundly.ui.screens.settings.SettingsLayout
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetScaffold
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.MochiStepSlider
import ui.feice.mochi.basic.MochiStepSliderDefaults
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.chart.MochiChartDefaults
import ui.feice.mochi.chart.MochiChartPoint
import ui.feice.mochi.chart.MochiSectorChart
import ui.feice.mochi.navigation.MochiNavigator
import ui.feice.mochi.utils.rememberMochiHaptics
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

internal data class StorageUiState(
    val isBusy: Boolean = false,
    val overview: StorageOverview = StorageOverview(),
    val musicCacheLimit: Long = MusicCacheLimit.DEFAULT,
    /** Canciones copiadas y total mientras se exportan las descargas. */
    val exportProgress: Pair<Int, Int>? = null,
)

internal sealed interface StorageEvent {
    data class Freed(val bytes: Long) : StorageEvent
    data class DownloadsExported(val count: Int) : StorageEvent
    data object DataExported : StorageEvent
    data object DataImported : StorageEvent
    data object Failed : StorageEvent
}

@HiltViewModel
internal class StorageViewModel @Inject constructor(
    private val storageRepository: StorageRepository,
    private val backupRepository: UserDataBackupRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StorageUiState(musicCacheLimit = storageRepository.musicCacheLimit()))
    val uiState: StateFlow<StorageUiState> = _uiState.asStateFlow()

    private val _events = Channel<StorageEvent>(Channel.BUFFERED)
    val events: Flow<StorageEvent> = _events.receiveAsFlow()

    private var limitJob: Job? = null
    private var refreshJob: Job? = null

    /**
     * La primera vez publica cada etapa por separado para que la pantalla se rellene poco a poco;
     * después conserva los datos visibles y solo los sustituye por el análisis completo.
     */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val fillInStages = _uiState.value.overview.stage != ScanStage.COMPLETE
            storageRepository.scanInStages().collect { result ->
                if (fillInStages || result.stage == ScanStage.COMPLETE) {
                    _uiState.update { it.copy(overview = result) }
                    if (result.stage != ScanStage.COMPLETE) delay(STAGE_GAP_MS)
                }
            }
        }
    }

    fun deleteCollection(item: OfflineCollectionStorage) =
        freeSpace(item.bytes) { storageRepository.deleteOfflineCollection(item.key) }

    fun deleteSingleTrack(track: SingleTrackStorage) =
        freeSpace(track.bytes) { storageRepository.deleteSingleTrack(track.videoId) }

    fun deleteAllDownloads() =
        freeSpace(_uiState.value.overview.downloadsBytes) { storageRepository.deleteAllDownloads() }

    fun deleteModel(model: ModelStorageItem) =
        freeSpace(model.diskBytes) { storageRepository.deleteModel(model) }

    fun clearCache(cache: CacheStorageItem) =
        freeSpace(cache.bytes) { storageRepository.clearCache(cache.kind) }

    fun clearAllCaches() =
        freeSpace(_uiState.value.overview.totalCacheBytes) { storageRepository.clearAllCaches() }

    fun setMusicCacheLimit(bytes: Long) {
        if (_uiState.value.musicCacheLimit == bytes) return
        _uiState.update { it.copy(musicCacheLimit = bytes) }
        limitJob?.cancel()
        limitJob = viewModelScope.launch {
            // Bajar el límite borra caché: se espera a que el usuario deje de mover el selector.
            delay(LIMIT_APPLY_DELAY_MS)
            try {
                storageRepository.setMusicCacheLimit(bytes)
                val updated = storageRepository.scan()
                _uiState.update { it.copy(overview = updated) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not apply the music cache limit", e)
                _uiState.update { it.copy(musicCacheLimit = storageRepository.musicCacheLimit()) }
                _events.send(StorageEvent.Failed)
            }
        }
    }

    fun exportDownloads(treeUri: Uri) = runAction(rescan = true) {
        val count = storageRepository.exportDownloads(treeUri) { done, total ->
            _uiState.update { it.copy(exportProgress = done to total) }
        }
        StorageEvent.DownloadsExported(count)
    }

    fun exportData(target: Uri) = runAction(rescan = true) {
        backupRepository.export(target)
        StorageEvent.DataExported
    }

    fun importData(source: Uri) = runAction(rescan = true) {
        backupRepository.import(source)
        StorageEvent.DataImported
    }

    private fun freeSpace(expectedFreed: Long, block: suspend () -> Unit) {
        val before = _uiState.value.overview.managedBytes
        runAction(rescan = false) {
            block()
            val updated = storageRepository.scan()
            _uiState.update { it.copy(overview = updated) }
            val freed = (before - updated.managedBytes).takeIf { it > 0L } ?: expectedFreed
            if (freed > 0L) StorageEvent.Freed(freed) else null
        }
    }

    /** [rescan] vuelve a medir al terminar; sobra si [block] ya publica el resultado, salvo que falle. */
    private fun runAction(rescan: Boolean, block: suspend () -> StorageEvent?) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true) }
        // Un análisis a medias quedaría desfasado en cuanto la acción cambie los archivos.
        refreshJob?.cancel()
        viewModelScope.launch {
            var needsRescan = rescan
            try {
                block()?.let { _events.send(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Storage action failed", e)
                needsRescan = true
                _events.send(StorageEvent.Failed)
            } finally {
                _uiState.update { it.copy(isBusy = false, exportProgress = null) }
            }
            if (needsRescan) refresh()
        }
    }

    private companion object {
        const val TAG = "StorageViewModel"
        const val LIMIT_APPLY_DELAY_MS = 600L
        const val STAGE_GAP_MS = 90L
    }
}

private const val PENDING_VALUE = "—"
private const val PAGE_SETTLE_TIMEOUT_MS = 3_000L
private const val EMPTY_RING_OUTER_RATIO = 0.93f
private const val EMPTY_RING_THICKNESS_RATIO = 0.38f
private val EmptyOverview = StorageOverview()
private val EmptyCaches = CacheKind.entries.map { CacheStorageItem(it, bytes = 0L) }

private sealed interface StorageConfirmAction {
    data class DeleteCollection(val item: OfflineCollectionStorage) : StorageConfirmAction
    data class DeleteSingleTrack(val track: SingleTrackStorage) : StorageConfirmAction
    data class DeleteModel(val model: ModelStorageItem) : StorageConfirmAction
    data class ClearCache(val cache: CacheStorageItem) : StorageConfirmAction
    data object ClearAllCaches : StorageConfirmAction
    data object DeleteAllDownloads : StorageConfirmAction
}

@Immutable
private data class StorageSlice(
    val label: String,
    val bytes: Long,
    val color: Color,
)

@Composable
internal fun StoragePage(
    navigator: MochiNavigator,
    onBack: () -> Unit,
    viewModel: StorageViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptics = rememberMochiHaptics()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settled = rememberPageSettled(navigator)
    // Hasta que la página termina de entrar se muestra vacía, también si ya había datos de otra visita.
    val overview = if (settled) uiState.overview else EmptyOverview
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
    val actionsEnabled = !uiState.isBusy

    val downloadsSheet = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Medium, MochiSheetDetent.Large))
    val tracksSheet = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Medium, MochiSheetDetent.Large))
    val modelsSheet = rememberMochiSheetState(detents = listOf(MochiSheetDetent.Medium))
    var pendingConfirm by remember { mutableStateOf<StorageConfirmAction?>(null) }

    val exportDownloadsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::exportDownloads)
    }
    val exportDataLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(viewModel::exportData) }
    val importDataLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importData)
    }

    LaunchedEffect(settled) {
        if (settled) viewModel.refresh()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val text = when (event) {
                is StorageEvent.Freed ->
                    context.getString(R.string.storage_freed_toast, formatBytes(context, event.bytes))
                is StorageEvent.DownloadsExported ->
                    context.getString(R.string.storage_export_done, event.count)
                StorageEvent.DataExported -> context.getString(R.string.storage_data_exported)
                StorageEvent.DataImported -> context.getString(R.string.storage_data_imported)
                StorageEvent.Failed -> context.getString(R.string.storage_operation_failed)
            }
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    val visibleModels = remember(overview.models) {
        overview.models.filter { it.isInstalled || it.isDownloading }
    }
    LaunchedEffect(overview.offlineCollections.isEmpty(), overview.singleTracks.isEmpty(), visibleModels.isEmpty()) {
        if (overview.offlineCollections.isEmpty() && downloadsSheet.isVisible) downloadsSheet.hide()
        if (overview.singleTracks.isEmpty() && tracksSheet.isVisible) tracksSheet.hide()
        if (visibleModels.isEmpty() && modelsSheet.isVisible) modelsSheet.hide()
    }

    // Colores fijos por categoría: que una quede a cero no cambia el color de las demás.
    val palette = MochiChartDefaults.palette()
    val scanComplete = overview.stage == ScanStage.COMPLETE
    // La dona se dibuja una sola vez, con el análisis completo, en lugar de recalcularse en cada etapa.
    val sliceLabels = listOf(
        stringResource(R.string.storage_cat_app_data),
        stringResource(R.string.storage_cat_downloads),
        stringResource(R.string.storage_section_cache),
        stringResource(R.string.storage_cat_models),
        stringResource(R.string.storage_cat_database),
    )
    val sliceSource = if (scanComplete) overview else EmptyOverview
    val slices = remember(sliceSource, sliceLabels, palette) {
        val bytes = with(sliceSource) {
            listOf(appDataBytes, downloadsBytes, totalCacheBytes, modelsBytes, databaseBytes)
        }
        sliceLabels.mapIndexed { index, label ->
            StorageSlice(label, bytes[index], palette[index % palette.size])
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsLayout(
            title = stringResource(R.string.storage_settings_title),
            onBack = onBack,
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 36.dp),
            ) {
                DeviceStorageCard(overview = overview, cardColor = cardColor)

                StorageSectionTitle(
                    stringResource(
                        R.string.storage_usage_summary,
                        stringResource(R.string.app_name),
                        if (scanComplete) sharePercent(overview.totalAppBytes, overview.deviceTotalBytes) else PENDING_VALUE,
                        if (scanComplete) formatBytes(context, overview.totalAppBytes) else PENDING_VALUE,
                    )
                )
                UsageChartCard(
                    slices = slices,
                    totalBytes = sliceSource.totalAppBytes,
                    loaded = scanComplete,
                    cardColor = cardColor,
                )
                StorageFootnote(stringResource(R.string.storage_chart_hint))

                StorageSectionTitle(stringResource(R.string.storage_section_free))
                MusicCacheLimitCard(
                    limit = uiState.musicCacheLimit,
                    enabled = actionsEnabled,
                    cardColor = cardColor,
                    onLimitChange = viewModel::setMusicCacheLimit,
                )
                // Lo que queda fuera de la primera vista se compone cuando la animación ya terminó.
                if (!settled) return@Column

                val cachesLoaded = overview.stage >= ScanStage.CACHES
                val downloadsLoaded = overview.stage >= ScanStage.DOWNLOADS
                Spacer(modifier = Modifier.height(10.dp))
                StorageGroup(cardColor) {
                    val caches = if (cachesLoaded) overview.caches else EmptyCaches
                    caches.forEach { cache ->
                        val (titleRes, icon) = cacheMeta(cache.kind)
                        StorageOption(
                            title = stringResource(titleRes),
                            icon = icon,
                            value = if (cachesLoaded) formatBytes(context, cache.bytes) else PENDING_VALUE,
                            enabled = actionsEnabled && cache.bytes > 0L,
                            onClick = {
                                haptics.tick()
                                pendingConfirm = StorageConfirmAction.ClearCache(cache)
                            },
                        )
                    }
                    StorageOption(
                        title = stringResource(
                            R.string.storage_clear_all_cache,
                            if (cachesLoaded) formatBytes(context, overview.totalCacheBytes) else PENDING_VALUE,
                        ),
                        icon = Icons.Rounded.CleaningServices,
                        destructive = true,
                        enabled = actionsEnabled && overview.totalCacheBytes > 0L,
                        onClick = {
                            haptics.tick()
                            pendingConfirm = StorageConfirmAction.ClearAllCaches
                        },
                    )
                }

                StorageSectionTitle(stringResource(R.string.storage_section_downloads))
                StorageGroup(cardColor) {
                    val hasDownloads = overview.offlineCollections.isNotEmpty()
                    StorageOption(
                        title = stringResource(R.string.storage_manage_downloads),
                        icon = Icons.Rounded.DownloadDone,
                        value = if (downloadsLoaded) overview.offlineCollections.size.toString() else PENDING_VALUE,
                        opensSheet = true,
                        enabled = hasDownloads,
                        onClick = {
                            haptics.tapOpen()
                            downloadsSheet.show()
                        },
                    )
                    if (visibleModels.isNotEmpty()) {
                        StorageOption(
                            title = stringResource(R.string.storage_section_models),
                            icon = Icons.Rounded.AutoAwesome,
                            value = visibleModels.size.toString(),
                            opensSheet = true,
                            onClick = {
                                haptics.tapOpen()
                                modelsSheet.show()
                            },
                        )
                    }
                    StorageOption(
                        title = uiState.exportProgress?.let { (done, total) ->
                            stringResource(R.string.storage_export_progress, done, total)
                        } ?: stringResource(R.string.storage_export_downloads),
                        icon = Icons.Rounded.FolderOpen,
                        loading = uiState.exportProgress != null,
                        enabled = actionsEnabled && hasDownloads,
                        onClick = {
                            haptics.tapOpen()
                            exportDownloadsLauncher.launch(null)
                        },
                    )
                    StorageOption(
                        title = stringResource(R.string.storage_delete_all_downloads),
                        icon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        enabled = actionsEnabled && hasDownloads,
                        onClick = {
                            haptics.tick()
                            pendingConfirm = StorageConfirmAction.DeleteAllDownloads
                        },
                    )
                }

                StorageSectionTitle(stringResource(R.string.storage_section_data))
                StorageGroup(cardColor) {
                    StorageOption(
                        title = stringResource(R.string.storage_export_data),
                        icon = Icons.Rounded.Upload,
                        enabled = actionsEnabled,
                        onClick = {
                            haptics.tapOpen()
                            exportDataLauncher.launch("soundly-${LocalDate.now()}.json")
                        },
                    )
                    StorageOption(
                        title = stringResource(R.string.storage_import_data),
                        icon = Icons.Rounded.Download,
                        enabled = actionsEnabled,
                        onClick = {
                            haptics.tapOpen()
                            importDataLauncher.launch(arrayOf("application/json", "application/octet-stream"))
                        },
                    )
                }
                StorageFootnote(stringResource(R.string.storage_data_footer))
            }
        }

        if (!settled) return@Box

        StorageSheet(state = downloadsSheet, title = stringResource(R.string.storage_section_downloads)) {
            SheetColumnsRow(items = overview.offlineCollections, rowSpacing = 0.dp, gutter = 0.dp) { _, collection ->
                key(collection.key) {
                    val opensTracks = collection.isSingleDownloads && overview.singleTracks.isNotEmpty()
                    val countLabel = pluralStringResource(
                        R.plurals.storage_song_count,
                        collection.songCount,
                        collection.songCount,
                    )
                    StorageRow(
                        title = collection.title,
                        subtitle = "$countLabel · ${formatBytes(context, collection.bytes)}",
                        onClick = if (opensTracks) {
                            {
                                haptics.tapOpen()
                                downloadsSheet.hide()
                                tracksSheet.show()
                            }
                        } else null,
                        leading = {
                            OfflineThumb(
                                artworkUri = collection.artworkUri,
                                fallbackIcon = if (collection.isSingleDownloads) Icons.Rounded.DownloadDone else Icons.Rounded.Album,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        trailing = {
                            if (opensTracks) {
                                StorageChevron(modifier = Modifier.padding(end = 14.dp))
                            } else {
                                StorageDeleteButton(enabled = actionsEnabled) {
                                    haptics.tick()
                                    pendingConfirm = StorageConfirmAction.DeleteCollection(collection)
                                }
                            }
                        },
                    )
                }
            }
        }

        StorageSheet(state = tracksSheet, title = stringResource(R.string.downloads_playlist_title)) {
            SheetColumnsRow(items = overview.singleTracks, rowSpacing = 0.dp, gutter = 0.dp) { _, track ->
                key(track.videoId) {
                    StorageRow(
                        title = track.title,
                        subtitle = listOf(track.artist, formatBytes(context, track.bytes))
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        leading = {
                            OfflineThumb(
                                artworkUri = track.artworkUri,
                                fallbackIcon = Icons.Rounded.MusicNote,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        trailing = {
                            StorageDeleteButton(enabled = actionsEnabled) {
                                haptics.tick()
                                pendingConfirm = StorageConfirmAction.DeleteSingleTrack(track)
                            }
                        },
                    )
                }
            }
            overview.offlineCollections.firstOrNull { it.isSingleDownloads }?.let { collection ->
                StorageOption(
                    title = stringResource(R.string.storage_action_delete_all),
                    icon = Icons.Rounded.DeleteOutline,
                    value = formatBytes(context, collection.bytes),
                    destructive = true,
                    enabled = actionsEnabled,
                    onClick = {
                        haptics.tick()
                        pendingConfirm = StorageConfirmAction.DeleteCollection(collection)
                    },
                )
            }
        }

        StorageSheet(state = modelsSheet, title = stringResource(R.string.storage_section_models)) {
            SheetColumnsRow(items = visibleModels, rowSpacing = 0.dp, gutter = 0.dp) { _, model ->
                val statusText = if (model.isDownloading) {
                    stringResource(R.string.storage_model_downloading)
                } else {
                    formatBytes(context, model.diskBytes.coerceAtLeast(model.expectedBytes))
                }
                StorageRow(
                    title = stringResource(model.titleRes),
                    subtitle = "$statusText · ${stringResource(model.subtitleRes)}",
                    leading = {
                        IconBadge(
                            icon = if (model.isAutomix) Icons.Rounded.AutoAwesome else Icons.Rounded.RecordVoiceOver,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    trailing = {
                        if (model.isInstalled) {
                            StorageDeleteButton(enabled = actionsEnabled) {
                                haptics.tick()
                                pendingConfirm = StorageConfirmAction.DeleteModel(model)
                            }
                        } else {
                            Box(modifier = Modifier.padding(end = 14.dp)) {
                                MochiActivityIndicator(size = 18.dp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    },
                )
            }
        }
    }

    val activeConfirm = pendingConfirm
    if (activeConfirm != null) {
        val title: String
        val message: String
        val confirmText: String
        when (activeConfirm) {
            is StorageConfirmAction.DeleteCollection -> {
                title = stringResource(R.string.storage_confirm_delete_title)
                message = stringResource(
                    R.string.storage_confirm_delete_collection_msg,
                    activeConfirm.item.title,
                    formatBytes(context, activeConfirm.item.bytes),
                )
                confirmText = stringResource(R.string.storage_action_delete)
            }
            is StorageConfirmAction.DeleteSingleTrack -> {
                title = stringResource(R.string.storage_confirm_delete_title)
                message = stringResource(R.string.dialog_remove_download_message, activeConfirm.track.title)
                confirmText = stringResource(R.string.storage_action_delete)
            }
            is StorageConfirmAction.DeleteModel -> {
                title = stringResource(R.string.storage_confirm_delete_title)
                message = stringResource(
                    R.string.storage_confirm_delete_model_msg,
                    stringResource(activeConfirm.model.titleRes),
                    formatBytes(context, activeConfirm.model.diskBytes.coerceAtLeast(activeConfirm.model.expectedBytes)),
                )
                confirmText = stringResource(R.string.storage_action_delete)
            }
            is StorageConfirmAction.ClearCache -> {
                val (labelRes, _) = cacheMeta(activeConfirm.cache.kind)
                title = stringResource(R.string.storage_confirm_clear_title)
                message = stringResource(
                    R.string.storage_confirm_clear_cache_msg,
                    stringResource(labelRes),
                    formatBytes(context, activeConfirm.cache.bytes),
                )
                confirmText = stringResource(R.string.storage_action_clear)
            }
            StorageConfirmAction.DeleteAllDownloads -> {
                title = stringResource(R.string.storage_confirm_delete_title)
                message = stringResource(
                    R.string.storage_confirm_delete_all_msg,
                    formatBytes(context, overview.downloadsBytes),
                )
                confirmText = stringResource(R.string.storage_action_delete_all)
            }
            StorageConfirmAction.ClearAllCaches -> {
                title = stringResource(R.string.storage_confirm_clear_title)
                message = stringResource(
                    R.string.storage_confirm_clear_all_msg,
                    formatBytes(context, overview.totalCacheBytes),
                )
                confirmText = stringResource(R.string.storage_action_clear)
            }
        }
        MochiDestructiveConfirmDialog(
            visible = true,
            title = title,
            message = message,
            confirmText = confirmText,
            onDismiss = { pendingConfirm = null },
            onConfirm = {
                val action = activeConfirm
                pendingConfirm = null
                when (action) {
                    is StorageConfirmAction.DeleteCollection -> viewModel.deleteCollection(action.item)
                    is StorageConfirmAction.DeleteSingleTrack -> viewModel.deleteSingleTrack(action.track)
                    is StorageConfirmAction.DeleteModel -> viewModel.deleteModel(action.model)
                    is StorageConfirmAction.ClearCache -> viewModel.clearCache(action.cache)
                    StorageConfirmAction.DeleteAllDownloads -> viewModel.deleteAllDownloads()
                    StorageConfirmAction.ClearAllCaches -> viewModel.clearAllCaches()
                }
            },
        )
    }
}

@Composable
private fun StorageSheet(
    state: MochiSheetState,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    MochiSheet(state = state) {
        MochiSheetScaffold(
            header = {
                MochiSheetHeader(
                    title = title,
                    actions = {
                        MochiBarIconButton(onClick = { state.hide() }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(android.R.string.cancel),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    },
                )
            },
        ) {
            StorageGroup(
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f),
                content = content,
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StorageSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 28.dp, bottom = 10.dp),
    )
}

@Composable
private fun StorageFootnote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp),
    )
}

@Composable
private fun StorageGroup(color: Color, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = color) {
        Column(modifier = Modifier.padding(vertical = 6.dp), content = content)
    }
}

/** Espacio del teléfono: lo que ocupa la app, el resto y lo que queda libre. */
@Composable
private fun DeviceStorageCard(overview: StorageOverview, cardColor: Color) {
    val context = LocalContext.current
    val otherColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = cardColor) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = if (overview.deviceTotalBytes > 0L) {
                    stringResource(
                        R.string.storage_device_free,
                        formatBytes(context, overview.deviceFreeBytes),
                        formatBytes(context, overview.deviceTotalBytes),
                    )
                } else {
                    "…"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            DeviceSpaceBar(
                totalAppBytes = overview.totalAppBytes,
                deviceFreeBytes = overview.deviceFreeBytes,
                deviceTotalBytes = overview.deviceTotalBytes,
                appColor = MaterialTheme.colorScheme.primary,
                otherColor = otherColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                LegendLabel(stringResource(R.string.app_name), MaterialTheme.colorScheme.primary)
                LegendLabel(stringResource(R.string.storage_other_used), otherColor)
            }
        }
    }
}

@Composable
private fun LegendLabel(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UsageChartCard(slices: List<StorageSlice>, totalBytes: Long, loaded: Boolean, cardColor: Color) {
    val context = LocalContext.current
    // La gráfica solo recibe categorías con datos, así que su índice apunta a esta lista.
    val drawn = remember(slices) { slices.filter { it.bytes > 0L } }
    val points = remember(drawn) {
        drawn.map { MochiChartPoint(label = it.label, value = it.bytes.toFloat(), color = it.color) }.toImmutableList()
    }
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    val selected = selectedIndex?.let(drawn::getOrNull)

    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = cardColor) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Box(modifier = Modifier.size(232.dp), contentAlignment = Alignment.Center) {
                if (points.isEmpty()) {
                    EmptyChartRing(modifier = Modifier.fillMaxSize())
                } else {
                    MochiSectorChart(
                        points = points,
                        modifier = Modifier.fillMaxSize(),
                        valueFormatter = { formatBytes(context, it.toLong()) },
                        behavior = MochiChartDefaults.behavior(keepSelection = true),
                        onSelectionChange = { selectedIndex = it },
                        centerContent = { index ->
                            ChartCenter(slice = index?.let(drawn::getOrNull), totalBytes = totalBytes)
                        },
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                slices.forEach { slice ->
                    val alpha = animateFloatAsState(
                        targetValue = when {
                            selected != null && selected.label != slice.label -> 0.4f
                            slice.bytes == 0L -> 0.5f
                            else -> 1f
                        },
                        label = "legendAlpha",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { this.alpha = alpha.value },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LegendLabel(slice.label, slice.color, modifier = Modifier.weight(1f))
                        Text(
                            text = if (loaded) formatBytes(context, slice.bytes) else PENDING_VALUE,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Hueco de la dona mientras no hay datos: mismo tamaño y grosor, sin animación. */
@Composable
private fun EmptyChartRing(modifier: Modifier = Modifier) {
    val ringColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
    Canvas(modifier = modifier) {
        val outer = size.minDimension / 2f * EMPTY_RING_OUTER_RATIO
        val thickness = outer * EMPTY_RING_THICKNESS_RATIO
        drawCircle(color = ringColor, radius = outer - thickness / 2f, style = Stroke(width = thickness))
    }
}

/**
 * Pasa a true cuando la página ha terminado de entrar. El tope de espera evita que una transición
 * interrumpida deje la pantalla vacía.
 */
@Composable
private fun rememberPageSettled(navigator: MochiNavigator): Boolean {
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(navigator) {
        if (settled) return@LaunchedEffect
        withTimeoutOrNull(PAGE_SETTLE_TIMEOUT_MS) {
            // La transición se marca como activa después del primer frame de la página.
            repeat(2) { withFrameNanos { } }
            snapshotFlow { navigator.isTransitioning }.first { !it }
        }
        settled = true
    }
    return settled
}

@Composable
private fun ChartCenter(slice: StorageSlice?, totalBytes: Long) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.widthIn(max = 116.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = slice?.label ?: stringResource(R.string.app_name),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = formatBytes(context, slice?.bytes ?: totalBytes),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        if (slice != null) {
            Text(
                text = sharePercent(slice.bytes, totalBytes),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MusicCacheLimitCard(
    limit: Long,
    enabled: Boolean,
    cardColor: Color,
    onLimitChange: (Long) -> Unit,
) {
    val context = LocalContext.current
    val steps = MusicCacheLimit.STEPS
    val noneLabel = stringResource(R.string.storage_cache_limit_none)
    val unlimitedLabel = stringResource(R.string.storage_cache_limit_unlimited)
    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = cardColor) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.storage_cache_limit_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = when (limit) {
                        MusicCacheLimit.NONE -> noneLabel
                        MusicCacheLimit.UNLIMITED -> unlimitedLabel
                        else -> formatLimit(context, limit)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            MochiStepSlider(
                value = steps.indexOf(limit).let { if (it >= 0) it else steps.indexOf(MusicCacheLimit.DEFAULT) },
                onValueChange = { onLimitChange(steps[it.coerceIn(steps.indices)]) },
                count = steps.size,
                enabled = enabled,
                // El tema oscuro usa primary blanco: con el color por defecto el botón no se vería.
                colors = MochiStepSliderDefaults.colors(
                    fill = MaterialTheme.colorScheme.primary,
                    thumb = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(noneLabel, unlimitedLabel).forEach {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageOption(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    value: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    opensSheet: Boolean = false,
    loading: Boolean = false,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled || loading) 1f else 0.42f)
            .heightIn(min = 52.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (loading) {
            MochiActivityIndicator(size = 22.dp, color = tint)
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (destructive) tint else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
            modifier = Modifier.weight(1f),
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (opensSheet) StorageChevron()
    }
}

@Composable
private fun StorageChevron(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = modifier.size(20.dp),
    )
}

@Composable
private fun StorageRow(
    title: String,
    subtitle: String,
    leading: @Composable () -> Unit,
    subtitleMaxLines: Int = 1,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 18.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = subtitleMaxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@Composable
private fun StorageDeleteButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(enabled = enabled, onClick = onClick) {
        Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = stringResource(R.string.storage_action_delete),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun DeviceSpaceBar(
    totalAppBytes: Long,
    deviceFreeBytes: Long,
    deviceTotalBytes: Long,
    appColor: Color,
    otherColor: Color,
    modifier: Modifier = Modifier,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    // Sin datos todavía, la barra queda vacía en vez de llena.
    val hasData = deviceTotalBytes > 0L
    val usedTarget = if (hasData) {
        ((deviceTotalBytes - deviceFreeBytes).toFloat() / deviceTotalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val appTarget = if (hasData) {
        (totalAppBytes.toFloat() / deviceTotalBytes.toFloat()).coerceIn(0f, usedTarget)
    } else {
        0f
    }
    val animUsed by animateFloatAsState(
        targetValue = usedTarget,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "deviceUsed",
    )
    val animApp by animateFloatAsState(
        targetValue = appTarget,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "deviceApp",
    )

    Canvas(modifier = modifier) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = trackColor, size = size, cornerRadius = radius)
        if (animUsed > 0f) {
            drawRoundRect(
                color = otherColor,
                size = Size(size.width * animUsed, size.height),
                cornerRadius = radius,
            )
        }
        if (animApp > 0f) {
            val w = (size.width * animApp).coerceAtLeast(size.height).coerceAtMost(size.width)
            drawRoundRect(
                color = appColor,
                size = Size(w, size.height),
                cornerRadius = radius,
            )
        }
    }
}

@Composable
private fun IconBadge(
    icon: ImageVector,
    tint: Color,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun OfflineThumb(
    artworkUri: String,
    fallbackIcon: ImageVector,
    tint: Color,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        if (artworkUri.isNotBlank()) {
            AsyncImage(
                model = artworkUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun cacheMeta(kind: CacheKind): Pair<Int, ImageVector> = when (kind) {
    CacheKind.STREAMING -> R.string.storage_cache_streaming to Icons.Rounded.Wifi
    CacheKind.VOCAL_STEMS -> R.string.storage_cache_vocal_stems to Icons.Rounded.GraphicEq
    CacheKind.IMAGES -> R.string.storage_cache_images to Icons.Rounded.Image
    CacheKind.CANVAS -> R.string.storage_cache_canvas to Icons.Rounded.Movie
    CacheKind.OTHER_TEMP -> R.string.storage_cache_temp to Icons.Rounded.Memory
}

private fun formatBytes(context: Context, bytes: Long): String =
    Formatter.formatShortFileSize(context, bytes.coerceAtLeast(0L))

/** Los límites son potencias de 1024; el formateador del sistema usa 1000 y daría «157 MB». */
private fun formatLimit(context: Context, bytes: Long): String {
    val mb = bytes / (1024L * 1024L)
    val decimal = if (mb >= 1024L) mb / 1024L * 1_000_000_000L else mb * 1_000_000L
    return formatBytes(context, decimal)
}

private fun sharePercent(bytes: Long, total: Long): String {
    val percent = if (total > 0L) bytes * 100f / total else 0f
    return when {
        percent <= 0f -> "0%"
        percent < 0.1f -> "<0.1%"
        percent < 10f -> String.format(Locale.getDefault(), "%.1f%%", percent)
        else -> "${percent.roundToInt()}%"
    }
}
