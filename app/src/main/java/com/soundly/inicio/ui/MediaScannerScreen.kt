package com.soundly.inicio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.model.MusicScanReport
import com.soundly.data.repository.MusicRepository
import com.soundly.inicio.viewmodel.DialogSection
import com.soundly.inicio.viewmodel.FolderGroup
import com.soundly.inicio.viewmodel.MediaScannerViewModel
import com.soundly.ui.screens.settings.SettingsLayout
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor
import ui.feice.mochi.utils.rememberMochiHaptics

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaScannerScreen(
    onBack: () -> Unit,
    onScanConfirmed: () -> Unit,
    repository: MusicRepository? = null,
    viewModel: MediaScannerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = rememberMochiHaptics()
    val flowStep = LocalInicioFlowStep.current
    val showBack = flowStep == null || flowStep.canGoBack

    val spinTransition = if (uiState.isScanning) rememberInfiniteTransition(label = "scanSpin") else null
    val spinState = spinTransition?.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "scanSpinDeg",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsLayout(
            title = "",
            onBack = onBack,
            showBackButton = showBack,
        ) {
            InicioHeroHeader(
                icon = Icons.Rounded.Folder,
                title = stringResource(R.string.media_scanner_title),
                subtitle = stringResource(R.string.media_scanner_description),
                bounceKey = uiState.isScanning,
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Source Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .inicioStaggeredEnter(0),
                shape = InicioHeroCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.media_scanner_local_source),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.media_scanner_android_mediastore),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Settings Group Header
            Text(
                text = stringResource(R.string.media_scanner_settings),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .inicioStaggeredEnter(1)
                    .padding(horizontal = 28.dp, vertical = 8.dp)
            )

            // Ignore Temp Folders Switch Card
            Surface(
                onClick = {
                    haptics.tick()
                    viewModel.toggleIgnoreTempFolders(!uiState.ignoreTempFolders)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .inicioStaggeredEnter(2)
                    .mochiPressDeform(scale = 0.98f),
                shape = InicioCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.media_scanner_ignore_temp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (uiState.ignoreTempFolders) FontWeight.Bold else FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.media_scanner_ignore_temp_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    MochiSwitch(
                        checked = uiState.ignoreTempFolders,
                        onCheckedChange = {
                            haptics.tick()
                            viewModel.toggleIgnoreTempFolders(it)
                        },
                    )
                }
            }

            // Ignore Short Audios Switch Card
            Surface(
                onClick = {
                    haptics.tick()
                    viewModel.toggleIgnoreShortAudios(!uiState.ignoreShortAudios)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .inicioStaggeredEnter(3)
                    .mochiPressDeform(scale = 0.98f),
                shape = InicioCardShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f)
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.media_scanner_ignore_short),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (uiState.ignoreShortAudios) FontWeight.Bold else FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    MochiSwitch(
                        checked = uiState.ignoreShortAudios,
                        onCheckedChange = {
                            haptics.tick()
                            viewModel.toggleIgnoreShortAudios(it)
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(140.dp))
        }

        InicioContinueButton(
            onClick = { if (!uiState.isScanning) viewModel.startScan() },
            icon = Icons.Filled.Refresh,
            contentDescription = stringResource(R.string.media_scanner_start_scan_cd),
            iconRotation = spinState?.let { s -> { s.value } },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 28.dp),
        )
    }

    if (uiState.showControlDialog) {
        MediaScanControlDialog(
            section = uiState.dialogSection,
            isScanning = uiState.isScanning,
            scanReport = uiState.scanReport,
            discoveredSongs = uiState.discoveredSongs,
            ignoreTempFolders = uiState.ignoreTempFolders,
            ignoreShortAudios = uiState.ignoreShortAudios,
            folderGroups = uiState.folderGroups,
            selectedFolder = uiState.selectedFolder,
            blockedFolders = uiState.blockedFolders,
            blockedSongIds = uiState.blockedSongIds,
            onDismiss = { viewModel.dismissDialog() },
            onConfirm = { viewModel.confirmScan(onScanConfirmed) },
            onOpenManage = { viewModel.loadFoldersForManage() },
            onBackToScan = { viewModel.setDialogSection(DialogSection.Scan) },
            onBackToFolders = { viewModel.setDialogSection(DialogSection.Folders) },
            onOpenFolderSongs = { folder -> viewModel.openFolderSongs(folder) },
            onToggleFolder = { folder -> viewModel.toggleFolderBlock(folder) },
            onToggleSong = { songId -> viewModel.toggleSongBlock(songId) },
            onApplyManage = { viewModel.startScan() }
        )
    }
}

@Composable
private fun MediaScanControlDialog(
    section: DialogSection,
    isScanning: Boolean,
    scanReport: MusicScanReport?,
    discoveredSongs: List<String>,
    ignoreTempFolders: Boolean,
    ignoreShortAudios: Boolean,
    folderGroups: List<FolderGroup>,
    selectedFolder: FolderGroup?,
    blockedFolders: Set<String>,
    blockedSongIds: Set<Long>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onOpenManage: () -> Unit,
    onBackToScan: () -> Unit,
    onBackToFolders: () -> Unit,
    onOpenFolderSongs: (FolderGroup) -> Unit,
    onToggleFolder: (String) -> Unit,
    onToggleSong: (Long) -> Unit,
    onApplyManage: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(32.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.media_scanner_dialog_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (section) {
                            DialogSection.Scan -> stringResource(R.string.media_scanner_dialog_scan_summary)
                            DialogSection.Folders -> stringResource(R.string.media_scanner_dialog_manage_folders)
                            DialogSection.Songs -> stringResource(R.string.media_scanner_dialog_manage_songs)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.24f))

                AnimatedContent(
                    targetState = section,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        (slideInHorizontally(tween(300, easing = InicioMotion.PageEase)) { if (forward) it / 4 else -it / 4 } +
                            fadeIn(tween(240))) togetherWith
                            (slideOutHorizontally(tween(240, easing = InicioMotion.PageEase)) { if (forward) -it / 4 else it / 4 } +
                                fadeOut(tween(180)))
                    },
                    label = "MediaScanDialogSection"
                ) { currentSection ->
                    when (currentSection) {
                        DialogSection.Scan -> ScanSection(
                            isScanning = isScanning,
                            scanReport = scanReport,
                            discoveredSongs = discoveredSongs,
                            ignoreTempFolders = ignoreTempFolders,
                            ignoreShortAudios = ignoreShortAudios
                        )

                        DialogSection.Folders -> FolderSection(
                            folders = folderGroups,
                            blockedFolders = blockedFolders,
                            blockedSongIds = blockedSongIds,
                            onToggleFolder = onToggleFolder,
                            onOpenFolderSongs = onOpenFolderSongs
                        )

                        DialogSection.Songs -> SongsSection(
                            selectedFolder = selectedFolder,
                            blockedSongIds = blockedSongIds,
                            onToggleSong = onToggleSong
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (section) {
                        DialogSection.Scan -> {
                            MochiButton(
                                onClick = onConfirm,
                                enabled = !isScanning && scanReport != null,
                                modifier = Modifier.weight(1f),
                                style = MochiButtonStyle.Filled,
                                cornerRadius = 16.dp,
                                colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled).copy(
                                    container = MaterialTheme.colorScheme.primary,
                                    content = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Text(
                                    text = stringResource(R.string.media_scanner_dialog_confirm),
                                    color = MochiContentColor.current,
                                )
                            }

                            MochiButton(
                                onClick = onOpenManage,
                                enabled = !isScanning,
                                modifier = Modifier.weight(1f),
                                style = MochiButtonStyle.Tonal,
                                cornerRadius = 16.dp,
                            ) {
                                Text(
                                    text = stringResource(R.string.media_scanner_dialog_manage),
                                    color = MochiContentColor.current,
                                )
                            }
                        }

                        DialogSection.Folders -> {
                            MochiButton(
                                onClick = onApplyManage,
                                modifier = Modifier.weight(1f),
                                style = MochiButtonStyle.Filled,
                                cornerRadius = 16.dp,
                                colors = MochiButtonDefaults.colors(MochiButtonStyle.Filled).copy(
                                    container = MaterialTheme.colorScheme.primary,
                                    content = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Text(
                                    text = stringResource(R.string.media_scanner_dialog_apply),
                                    color = MochiContentColor.current,
                                )
                            }

                            MochiButton(
                                onClick = onBackToScan,
                                modifier = Modifier.weight(1f),
                                style = MochiButtonStyle.Tonal,
                                cornerRadius = 16.dp,
                            ) {
                                Text(
                                    text = stringResource(R.string.media_scanner_dialog_back),
                                    color = MochiContentColor.current,
                                )
                            }
                        }

                        DialogSection.Songs -> {
                            MochiButton(
                                onClick = onBackToFolders,
                                modifier = Modifier.fillMaxWidth(),
                                style = MochiButtonStyle.Tonal,
                                cornerRadius = 16.dp,
                            ) {
                                Text(
                                    text = stringResource(R.string.media_scanner_dialog_back),
                                    color = MochiContentColor.current,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun ScanSection(
    isScanning: Boolean,
    scanReport: MusicScanReport?,
    discoveredSongs: List<String>,
    ignoreTempFolders: Boolean,
    ignoreShortAudios: Boolean
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                isScanning -> CircularWavyProgressIndicator(modifier = Modifier.size(32.dp))
                scanReport != null -> CircularWavyProgressIndicator(
                    progress = { 1f },
                    modifier = Modifier.size(32.dp)
                )
                else -> CircularWavyProgressIndicator(
                    progress = { 0f },
                    modifier = Modifier.size(32.dp)
                )
            }
            Text(
                text = when {
                    isScanning -> stringResource(R.string.media_scanner_dialog_scanning)
                    scanReport != null -> stringResource(R.string.media_scanner_dialog_complete)
                    else -> stringResource(R.string.media_scanner_dialog_ready)
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }

        val entries = remember(context, ignoreTempFolders, ignoreShortAudios, discoveredSongs, isScanning, scanReport) {
            buildList {
                add(context.getString(R.string.media_scanner_report_filter_temp, if (ignoreTempFolders) context.getString(R.string.active) else context.getString(R.string.inactive)))
                add(context.getString(R.string.media_scanner_report_filter_short, if (ignoreShortAudios) context.getString(R.string.active) else context.getString(R.string.inactive)))
                addAll(discoveredSongs.takeLast(24))
                if (!isScanning && scanReport != null) {
                    add(context.getString(R.string.media_scanner_report_result_header))
                    add(context.getString(R.string.media_scanner_report_scanned, scanReport.scannedSongs))
                    add(context.getString(R.string.media_scanner_report_imported, scanReport.importedSongs))
                    add(context.getString(R.string.media_scanner_report_blocked_temp, scanReport.blockedByTempFolders))
                    add(context.getString(R.string.media_scanner_report_blocked_short, scanReport.blockedByShortDuration))
                    add(context.getString(R.string.media_scanner_report_total_blocked, scanReport.blockedSongs))
                }
            }
        }

        Text(stringResource(R.string.media_scanner_dialog_detail), style = MaterialTheme.typography.titleSmall)
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
            items(
                count = entries.size,
                key = { idx -> "${idx}_${entries[idx].hashCode()}" },
                contentType = { "scan_entry" },
            ) { idx ->
                Text("- ${entries[idx]}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FolderSection(
    folders: List<FolderGroup>,
    blockedFolders: Set<String>,
    blockedSongIds: Set<Long>,
    onToggleFolder: (String) -> Unit,
    onOpenFolderSongs: (FolderGroup) -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            stringResource(R.string.media_scanner_dialog_folders_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
            items(
                items = folders,
                key = { it.folderPath },
                contentType = { "folder_row" },
            ) { folder ->
                val isIncluded = !blockedFolders.contains(folder.folderPath)
                val activeInFolder = remember(folder.songs, blockedSongIds) {
                    val blockedInFolder = folder.songs.count { blockedSongIds.contains(it.id) }
                    folder.songs.size - blockedInFolder
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleFolder(folder.folderPath) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MochiCheckbox(
                        checked = isIncluded,
                        onCheckedChange = { onToggleFolder(folder.folderPath) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            text = folder.folderPath,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isIncluded) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Text(
                            text = if (isIncluded) "Incluida • $activeInFolder / ${folder.songs.size} canciones" else "Excluida del escaneo",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isIncluded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                    IconButton(
                        onClick = { onOpenFolderSongs(folder) }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Visibility,
                            contentDescription = stringResource(R.string.media_scanner_dialog_see_content_cd),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
            }
        }
    }
}

@Composable
private fun SongsSection(
    selectedFolder: FolderGroup?,
    blockedSongIds: Set<Long>,
    onToggleSong: (Long) -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = selectedFolder?.folderPath ?: stringResource(R.string.media_scanner_dialog_no_folder_selected),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
            items(
                items = selectedFolder?.songs ?: emptyList(),
                key = { it.id },
                contentType = { "song_row" },
            ) { song ->
                val isIncluded = !blockedSongIds.contains(song.id)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleSong(song.id) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MochiCheckbox(
                        checked = isIncluded,
                        onCheckedChange = { onToggleSong(song.id) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isIncluded) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Text(
                            text = "${song.artist} ${if (isIncluded) "" else "• (Excluida)"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isIncluded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
            }
        }
    }
}
