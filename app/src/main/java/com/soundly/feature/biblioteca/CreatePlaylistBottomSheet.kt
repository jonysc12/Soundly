package com.soundly.feature.biblioteca

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.service.PlaylistImportResult
import com.soundly.feature.biblioteca.pages.CreateAccent
import com.soundly.feature.biblioteca.pages.drawCoverPlates
import com.soundly.feature.biblioteca.pages.rememberLibraryPress
import com.soundly.feature.biblioteca.pages.rememberPressShape
import com.soundly.ui.componentes.SoundlyMochiSheet
import com.soundly.ui.componentes.SoundlyToast
import com.soundly.ui.componentes.SoundlyToastState
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.shape.MochiExpressiveShapes
import ui.feice.mochi.theme.LocalContentColor
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme

private val SheetButtonHeight = 54.dp
private val ArtworkRadius = 28.dp
private val ArtworkShape = RoundedCornerShape(ArtworkRadius)

@Composable
fun CreatePlaylistBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onCreatePlaylist: suspend (String, Uri?) -> Result<String>,
    initialPlaylistId: String? = null,
    initialName: String? = null,
    initialArtworkUri: Uri? = null,
    isYouTubeDestination: Boolean = false,
    onUpdatePlaylist: suspend (String, String, Uri?) -> Result<Unit> = { _, _, _ -> Result.success(Unit) },
    onImportPlaylist: (Uri) -> Unit = {},
    importState: PlaylistImportResult = PlaylistImportResult.Idle,
    onClearImportState: () -> Unit = {},
    onCreatePlaylistWithSongs: suspend (String, Uri?, List<Long>) -> Result<String> = { _, _, _ -> Result.success("") }
) {
    if (!visible) return

    val isEditMode = initialPlaylistId != null
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var playlistName by remember(initialName) { mutableStateOf(initialName ?: "") }
    var selectedArtworkUri by remember(initialArtworkUri) { mutableStateOf(initialArtworkUri) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    
    // Lista de IDs de canciones si viene de una importación
    var importedSongIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val latestOnClearImportState by rememberUpdatedState(onClearImportState)

    DisposableEffect(Unit) {
        onDispose {
            latestOnClearImportState()
        }
    }

    // Selector de archivos para importación
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onImportPlaylist(uri)
            }
        }
    )

    // Manejo de estados de importación
    LaunchedEffect(importState) {
        when (importState) {
            is PlaylistImportResult.Success -> {
                playlistName = importState.data.name
                importedSongIds = importState.data.songIds
                // Si hubo canciones que no se encontraron, el mensaje del toast informará al respecto
            }
            is PlaylistImportResult.Error -> {
                errorMessage = importState.message
            }
            else -> {}
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                selectedArtworkUri = uri
                errorMessage = null
            }
        }
    )

    SoundlyMochiSheet(
        title = stringResource(if (isEditMode) R.string.playlist_edit_title else R.string.playlist_create_title),
        onDismissRequest = onDismiss,
        expanded = true,
        scrollable = false
    ) { close ->
        Box(modifier = Modifier.fillMaxSize()) {
            // Toasts de estado de importación
            SoundlyToast(
                isVisible = importState != PlaylistImportResult.Idle,
                message = when (importState) {
                    is PlaylistImportResult.Loading -> stringResource(R.string.toast_importing)
                    is PlaylistImportResult.Success -> {
                        if (importState.data.foundCount < importState.data.totalInFile) {
                            stringResource(R.string.toast_import_partial, importState.data.foundCount, importState.data.totalInFile)
                        } else {
                            stringResource(R.string.toast_import_success)
                        }
                    }
                    is PlaylistImportResult.Error -> importState.message
                    else -> ""
                },
                state = when (importState) {
                    is PlaylistImportResult.Loading -> SoundlyToastState.LOADING
                    is PlaylistImportResult.Success -> SoundlyToastState.SUCCESS
                    is PlaylistImportResult.Error -> SoundlyToastState.ERROR
                    else -> SoundlyToastState.INFO
                },
                onDismiss = onClearImportState
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = when {
                            isEditMode -> stringResource(R.string.playlist_edit_desc)
                            isYouTubeDestination -> stringResource(R.string.playlist_create_desc_yt)
                            else -> stringResource(R.string.playlist_create_desc_local)
                        },
                        style = MochiTheme.textStyles.subhead.copy(textAlign = TextAlign.Center),
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Spacer(modifier = Modifier.height(28.dp))

                    val artworkRequest = remember(context, selectedArtworkUri) {
                        selectedArtworkUri?.let { uri ->
                            ImageRequest.Builder(context)
                                .data(uri)
                                .size(600)
                                .allowHardware(true)
                                .build()
                        }
                    }

                    PlaylistArtworkPicker(
                        artwork = artworkRequest,
                        enabled = !isSaving,
                        onClick = {
                            pickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    )

                    Spacer(modifier = Modifier.height(32.dp))

                    MochiTextField(
                        value = playlistName,
                        onValueChange = {
                            playlistName = it
                            errorMessage = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = stringResource(R.string.playlist_name_placeholder),
                        enabled = !isSaving,
                        error = errorMessage,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    )

                    // Espacio extra al final del scroll para que el TextField no quede pegado al borde
                    Spacer(modifier = Modifier.height(24.dp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MochiButton(
                        onClick = {
                            if (isEditMode) {
                                close()
                            } else {
                                importLauncher.launch(
                                    arrayOf("audio/x-mpegurl", "application/xspf+xml", "text/plain")
                                )
                            }
                        },
                        enabled = !isSaving,
                        style = MochiButtonStyle.Tonal,
                        // El tono del botón es el de la hoja: sin relleno propio no se distingue.
                        colors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(container = MochiDefaults.fill()),
                        minHeight = SheetButtonHeight,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(if (isEditMode) R.string.button_cancel else R.string.button_import),
                            color = LocalContentColor.current,
                            maxLines = 1,
                        )
                    }

                    MochiButton(
                        onClick = {
                            val artworkUri = selectedArtworkUri
                            if (playlistName.isBlank()) {
                                errorMessage = context.getString(R.string.playlist_error_name_empty)
                                return@MochiButton
                            }

                            isSaving = true
                            errorMessage = null
                            scope.launch {
                                if (isEditMode) {
                                    val changedArtwork = if (artworkUri == initialArtworkUri) null else artworkUri
                                    onUpdatePlaylist(initialPlaylistId!!, playlistName.trim(), changedArtwork)
                                        .onSuccess { close() }
                                        .onFailure { error ->
                                            errorMessage = error.message ?: context.getString(R.string.playlist_error_update_failed)
                                        }
                                } else {
                                    val result = if (importedSongIds.isNotEmpty()) {
                                        onCreatePlaylistWithSongs(playlistName.trim(), artworkUri, importedSongIds)
                                    } else {
                                        onCreatePlaylist(playlistName.trim(), artworkUri)
                                    }
                                    
                                    result.onSuccess { close() }
                                        .onFailure { error ->
                                            errorMessage = error.message ?: context.getString(R.string.playlist_error_create_failed)
                                        }
                                }
                                isSaving = false
                            }
                        },
                        enabled = !isSaving,
                        minHeight = SheetButtonHeight,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (isSaving) {
                            MochiActivityIndicator(color = LocalContentColor.current)
                        } else {
                            Text(
                                text = stringResource(if (isEditMode) R.string.button_save else R.string.playlist_btn_create),
                                color = LocalContentColor.current,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Portada con las láminas que la lista tendrá detrás en la Biblioteca; sin foto, la forma invita a elegir una. */
@Composable
private fun PlaylistArtworkPicker(artwork: ImageRequest?, enabled: Boolean, onClick: () -> Unit) {
    val press = rememberLibraryPress()
    val cs = MochiTheme.colorScheme
    val tint = remember(cs) { CreateAccent.copy(alpha = if (cs.isDark) 0.24f else 0.13f).compositeOver(cs.surface) }
    val plate = remember(cs) { CreateAccent.copy(alpha = if (cs.isDark) 0.34f else 0.22f).compositeOver(cs.surface) }
    Box(
        modifier = Modifier
            .fillMaxWidth(0.56f)
            .padding(vertical = 14.dp)
            .mochiPressDeform()
            .aspectRatio(1f)
            .drawBehind { drawCoverPlates(plate, ArtworkRadius, press.amount) }
            .clip(ArtworkShape)
            .background(tint)
            .clickable(
                interactionSource = press.source,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = stringResource(R.string.playlist_add_photo),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork != null) {
            AsyncImage(
                model = artwork,
                contentDescription = stringResource(R.string.playlist_artwork_cd),
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .background(CreateAccent, rememberPressShape(press, MochiExpressiveShapes.Cookie9Sided, MochiExpressiveShapes.Flower)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AddPhotoAlternate, null, Modifier.size(38.dp), Color.White)
                }
                Text(
                    text = stringResource(R.string.playlist_add_photo),
                    style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.onSurface,
                )
            }
        }
    }
}
