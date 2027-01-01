package com.soundly.ui.screens.accounts

import android.text.format.DateFormat
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.R
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.ResultType
import com.soundly.data.repository.ArtistSubscription
import com.soundly.ui.componentes.listas.Cancion
import com.soundly.ui.componentes.listas.ItemCancion
import androidx.compose.foundation.clickable
import com.soundly.ui.componentes.CloudMinimalCard
import com.soundly.ui.componentes.rememberCargaPainter
import com.soundly.ui.navigation.CircleCornerRadius
import com.soundly.ui.navigation.containerTransformSource
import com.soundly.ui.navigation.markContainerTransformTap
import com.soundly.ui.screens.settings.SettingsLayout
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date

private enum class ProfileConfirmAction {
    SIGN_OUT_ACCOUNT,
    CLEAR_GUEST,
}

private val profileThemeColorCache = LruCache<String, Int>(64)

/**
 * Perfil con carátula grande fundida en el fondo (mismo criterio que el detalle de artista)
 * y filas limpias. Cada fila de contenido abre su propia pantalla.
 */
@Composable
fun UserProfileScreen(
    target: AccountProfileTarget,
    uiState: AccountCenterUiState,
    onBack: () -> Unit,
    onActivateAccount: (String) -> Unit,
    onActivateGuest: () -> Unit,
    onActivateOffline: () -> Unit,
    onRemoveAccount: (String) -> Unit,
    onClearGuestData: () -> Unit,
    onPlayCollection: (List<Song>, Boolean) -> Unit,
    onOpenContent: (ProfileContentKind) -> Unit,
    onChangeProfile: () -> Unit,
) {
    val context = LocalContext.current
    val presentation = rememberProfilePresentation(target = target, uiState = uiState)
    val stats = uiState.stats
    var confirmAction by remember { mutableStateOf<ProfileConfirmAction?>(null) }
    val coverModel = rememberProfileCover(presentation, uiState)
    val background by rememberProfileAmbientColor(coverModel, presentation.accentColor)
    val bannerHeight = (LocalConfiguration.current.screenHeightDp * 0.52f).dp

    val playable = remember(target, uiState.recentTracks, uiState.favoriteSongs, uiState.librarySongs) {
        if (target == AccountProfileTarget.Offline) uiState.librarySongs
        else (uiState.recentTracks + uiState.favoriteSongs).distinctBy { it.id }
    }
    val formattedDate = remember(presentation.dateMillis) {
        presentation.dateMillis?.let { millis ->
            DateFormat.getMediumDateFormat(context).format(Date(millis))
        }
    }
    val dateLabel = if (formattedDate != null) {
        stringResource(
            if (presentation.isDateAddedLabel) R.string.profile_added_date else R.string.profile_updated_date,
            formattedDate,
        )
    } else null
    val heroSubtitle = listOfNotNull(presentation.subtitle.takeIf { it.isNotBlank() }, dateLabel)
        .joinToString(" · ")

    val peopleLabel = when (target) {
        is AccountProfileTarget.YouTubeAccount -> stringResource(R.string.profile_stat_yt_subs)
        AccountProfileTarget.Guest -> stringResource(R.string.profile_stat_artists)
        AccountProfileTarget.Offline -> stringResource(R.string.profile_stat_local_songs)
    }
    val peopleValue = when (target) {
        AccountProfileTarget.Offline -> stats.localSongsCount
        else -> stats.subscriptionsCount
    }
    val peopleKind = if (target == AccountProfileTarget.Offline) {
        ProfileContentKind.LOCAL_SONGS
    } else {
        ProfileContentKind.PEOPLE
    }

    ProfileAmbientTheme(background) {
        SettingsLayout(
            title = presentation.title,
            onBack = onBack,
            containerColor = background,
            headerBlurEnabled = false,
            bottomContentPadding = com.soundly.ui.componentes.LocalNavStackHeight.current,
            heroFadeDistance = bannerHeight * 0.55f,
            hero = {
                ProfileAmbientHero(
                    coverModel = coverModel,
                    fallbackModel = presentation.avatarModel,
                    background = background,
                    height = bannerHeight,
                ) {
                    Text(
                        text = presentation.badgeLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                    Text(
                        text = presentation.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (heroSubtitle.isNotBlank()) {
                        Text(
                            text = heroSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                ProfileCard {
                    when {
                        presentation.isActive -> {
                            ProfileOptionRow(
                                icon = Icons.Rounded.CheckCircle,
                                title = stringResource(R.string.profile_action_active_now),
                            )
                        }

                        target is AccountProfileTarget.YouTubeAccount && !presentation.isAuthenticatedYt -> {
                            ProfileOptionRow(
                                icon = Icons.Rounded.Cloud,
                                title = stringResource(R.string.profile_action_sign_in_yt),
                                onClick = {
                                    AccountNavigationHelpers.openYouTubeLogin(context, forceNewSession = false)
                                },
                            )
                        }

                        else -> {
                            ProfileOptionRow(
                                icon = Icons.Rounded.Check,
                                title = stringResource(R.string.profile_action_activate),
                                onClick = {
                                    when (target) {
                                        is AccountProfileTarget.YouTubeAccount ->
                                            target.accountId?.let(onActivateAccount)
                                        AccountProfileTarget.Guest -> onActivateGuest()
                                        AccountProfileTarget.Offline -> onActivateOffline()
                                    }
                                },
                            )
                        }
                    }
                }

                if (playable.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { onPlayCollection(playable, false) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Text(stringResource(R.string.profile_play_all), modifier = Modifier.padding(start = 6.dp))
                        }
                        FilledTonalButton(onClick = { onPlayCollection(playable, true) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = null)
                            Text(stringResource(R.string.profile_shuffle), modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }

                ProfileCard {
                    ProfileOptionRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = stringResource(R.string.profile_stat_plays),
                        subtitle = stats.totalPlays.toString(),
                        onClick = { onOpenContent(ProfileContentKind.PLAYS) },
                    )
                    OptionsDivider()
                    ProfileOptionRow(
                        icon = Icons.Rounded.Favorite,
                        title = stringResource(R.string.profile_stat_likes),
                        subtitle = stats.favoriteSongsCount.toString(),
                        onClick = { onOpenContent(ProfileContentKind.LIKES) },
                    )
                    OptionsDivider()
                    ProfileOptionRow(
                        icon = Icons.Rounded.QueueMusic,
                        title = stringResource(R.string.profile_stat_playlists),
                        subtitle = stats.playlistsCount.toString(),
                        onClick = { onOpenContent(ProfileContentKind.PLAYLISTS) },
                    )
                    OptionsDivider()
                    ProfileOptionRow(
                        icon = if (target == AccountProfileTarget.Offline) Icons.Rounded.LibraryMusic else Icons.Rounded.Person,
                        title = peopleLabel,
                        subtitle = peopleValue.toString(),
                        onClick = { onOpenContent(peopleKind) },
                    )
                }
                if (target == AccountProfileTarget.Guest) {
                    Text(
                        text = stringResource(R.string.profile_guest_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }

                ProfileSectionLabel(stringResource(R.string.profile_actions_title))
                ProfileCard {
                    when (target) {
                        is AccountProfileTarget.YouTubeAccount -> {
                            ProfileOptionRow(
                                icon = Icons.Rounded.Add,
                                title = stringResource(
                                    if (uiState.savedAccounts.isEmpty()) R.string.account_sign_in_yt
                                    else R.string.account_add_another
                                ),
                                subtitle = stringResource(R.string.account_sign_in_hint),
                                onClick = {
                                    AccountNavigationHelpers.openYouTubeLogin(
                                        context = context,
                                        forceNewSession = uiState.savedAccounts.isNotEmpty(),
                                    )
                                },
                            )
                            if (target.accountId != null) {
                                OptionsDivider()
                                ProfileOptionRow(
                                    icon = Icons.AutoMirrored.Rounded.Logout,
                                    title = stringResource(R.string.accounts_manager_sign_out_one),
                                    destructive = true,
                                    onClick = { confirmAction = ProfileConfirmAction.SIGN_OUT_ACCOUNT },
                                )
                            }
                        }

                        AccountProfileTarget.Guest -> {
                            ProfileOptionRow(
                                icon = Icons.Rounded.Edit,
                                title = stringResource(R.string.profile_action_edit_local),
                                onClick = { AccountNavigationHelpers.openSettingsSection(context, "guest_profile") },
                            )
                            OptionsDivider()
                            ProfileOptionRow(
                                icon = Icons.Rounded.DeleteOutline,
                                title = stringResource(R.string.accounts_clear_guest_data),
                                destructive = true,
                                onClick = { confirmAction = ProfileConfirmAction.CLEAR_GUEST },
                            )
                        }

                        AccountProfileTarget.Offline -> {
                            ProfileOptionRow(
                                icon = Icons.Rounded.Edit,
                                title = stringResource(R.string.profile_action_edit_local),
                                onClick = { AccountNavigationHelpers.openSettingsSection(context, "profile") },
                            )
                            OptionsDivider()
                            ProfileOptionRow(
                                icon = Icons.Rounded.FolderOpen,
                                title = stringResource(R.string.profile_action_scan_local),
                                onClick = { AccountNavigationHelpers.openSettingsSection(context, "scan") },
                            )
                        }
                    }
                    OptionsDivider()
                    ProfileOptionRow(
                        icon = Icons.Rounded.Tune,
                        title = stringResource(R.string.accounts_change_mode),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = onChangeProfile,
                    )
                }
            }
        }
    }

    val accountId = (target as? AccountProfileTarget.YouTubeAccount)?.accountId
    MochiDestructiveConfirmDialog(
        visible = confirmAction == ProfileConfirmAction.SIGN_OUT_ACCOUNT && accountId != null,
        title = stringResource(R.string.accounts_manager_remove_title, presentation.title),
        message = stringResource(R.string.accounts_manager_remove_message),
        confirmText = stringResource(R.string.accounts_manager_sign_out_one),
        onConfirm = {
            confirmAction = null
            if (accountId != null) {
                onRemoveAccount(accountId)
                onBack()
            }
        },
        onDismiss = { confirmAction = null },
    )

    MochiDestructiveConfirmDialog(
        visible = confirmAction == ProfileConfirmAction.CLEAR_GUEST,
        title = stringResource(R.string.accounts_manager_clear_guest_title),
        message = stringResource(R.string.accounts_manager_clear_guest_message),
        confirmText = stringResource(R.string.confirm),
        onConfirm = {
            confirmAction = null
            onClearGuestData()
        },
        onDismiss = { confirmAction = null },
    )
}

/** Lista del contenido que corresponde a una fila del perfil. */
@Composable
fun ProfileContentScreen(
    target: AccountProfileTarget,
    kind: ProfileContentKind,
    uiState: AccountCenterUiState,
    onBack: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
    onOpenArtist: (ArtistSubscription) -> Unit,
    onRefreshPlaylists: () -> Unit,
) {
    val presentation = rememberProfilePresentation(target = target, uiState = uiState)
    val coverModel = rememberProfileCover(presentation, uiState)
    val background by rememberProfileAmbientColor(coverModel, presentation.accentColor)

    val title = when (kind) {
        ProfileContentKind.PLAYS -> stringResource(R.string.profile_stat_plays)
        ProfileContentKind.LIKES -> stringResource(R.string.profile_stat_likes)
        ProfileContentKind.PLAYLISTS -> stringResource(R.string.profile_stat_playlists)
        ProfileContentKind.PEOPLE -> if (target == AccountProfileTarget.Guest) {
            stringResource(R.string.profile_stat_artists)
        } else {
            stringResource(R.string.profile_stat_yt_subs)
        }
        ProfileContentKind.LOCAL_SONGS -> stringResource(R.string.profile_stat_local_songs)
    }

    val played = uiState.recentTracks

    ProfileAmbientTheme(background) {
        SettingsLayout(
            title = title,
            onBack = onBack,
            containerColor = background,
            scrollable = false,
            headerBlurEnabled = false,
            bottomContentPadding = com.soundly.ui.componentes.LocalNavStackHeight.current,
        ) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (uiState.isProfileLoading ||
                    (kind == ProfileContentKind.PLAYLISTS && uiState.isPlaylistsLoading && uiState.playlists.isEmpty())) {
                    androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    return@Box
                }
                androidx.compose.runtime.key(target, kind) {
                    when (kind) {
                        ProfileContentKind.PLAYS -> SongContentRows(played, onPlaySong)
                        ProfileContentKind.LIKES -> SongContentRows(uiState.favoriteSongs, onPlaySong)
                        ProfileContentKind.LOCAL_SONGS -> SongContentRows(uiState.librarySongs, onPlaySong)
                        ProfileContentKind.PLAYLISTS -> Column(Modifier.fillMaxSize()) {
                            if (target is AccountProfileTarget.YouTubeAccount) {
                                androidx.compose.material3.TextButton(onClick = onRefreshPlaylists, enabled = !uiState.isPlaylistsLoading) {
                                    Text(stringResource(R.string.account_profile_refresh_playlists))
                                }
                            }
                            Box(Modifier.weight(1f)) { PlaylistContentRows(uiState.playlists, onOpenPlaylist) }
                        }
                        ProfileContentKind.PEOPLE -> PeopleContentRows(uiState.subscriptions, onOpenArtist)
                    }
                }
            }
        }
    }
}

@Composable
private fun SongContentRows(
    songs: List<Song>,
    onPlaySong: (Song, List<Song>) -> Unit,
) {
    if (songs.isEmpty()) {
        EmptyContentRow()
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(songs, key = { it.id }) { song ->
            ItemCancion(
                cancion = Cancion(
                    titulo = song.title,
                    artista = song.artist,
                    caratulaUri = song.thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?.let(android.net.Uri::parse) ?: song.artworkUri,
                ),
                onClick = { onPlaySong(song, songs) },
                actionItem = song,
            )
        }
    }
}

@Composable
private fun PlaylistContentRows(
    playlists: List<Playlist>,
    onOpenPlaylist: (Playlist) -> Unit,
) {
    if (playlists.isEmpty()) {
        EmptyContentRow()
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(156.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(playlists, key = { it.id }) { playlist ->
            CloudMinimalCard(
                item = CloudHomeItem(
                    id = playlist.id,
                    title = playlist.name,
                    subtitle = stringResource(R.string.playlist_song_count, playlist.songCount),
                    thumbnailUrl = playlist.artworkUri?.toString().orEmpty(),
                    type = ResultType.PLAYLIST,
                ),
                onClick = { onOpenPlaylist(playlist) },
                transitionKey = "account_playlist:${playlist.id}",
            )
        }
    }
}

@Composable
private fun PeopleContentRows(people: List<ArtistSubscription>, onOpenArtist: (ArtistSubscription) -> Unit) {
    if (people.isEmpty()) {
        EmptyContentRow()
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(people, key = { it.id }) { person ->
            val transitionKey = "account_artist:${person.id}"
            Row(
                modifier = Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                    .clickable {
                        markContainerTransformTap(transitionKey, person.thumbnailUrl)
                        onOpenArtist(person)
                    }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AsyncImage(
                    model = person.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    placeholder = rememberCargaPainter(),
                    error = rememberCargaPainter(),
                    modifier = Modifier
                        .size(60.dp)
                        .containerTransformSource(transitionKey, CircleCornerRadius, person.thumbnailUrl)
                        .clip(CircleShape),
                )
                Text(
                    text = person.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun EmptyContentRow() {
    Text(
        text = stringResource(R.string.account_profile_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
    )
}

@Composable
private fun ProfileAmbientTheme(background: Color, content: @Composable () -> Unit) {
    SoundlyTheme(darkTheme = true, typography = MaterialTheme.typography) {
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(
                background = background,
                surface = background,
                surfaceContainerLow = androidx.compose.ui.graphics.lerp(background, Color.White, 0.06f),
                surfaceContainerHighest = androidx.compose.ui.graphics.lerp(background, Color.White, 0.12f),
            ),
            content = content,
        )
    }
}

private fun rememberProfileCover(
    presentation: ResolvedProfilePresentation,
    uiState: AccountCenterUiState,
): Any? {
    presentation.avatarModel?.let { return highResolutionProfileArtwork(it) }
    val song = uiState.topTracks.firstOrNull()
        ?: uiState.recentTracks.firstOrNull()
        ?: uiState.favoriteSongs.firstOrNull()
        ?: uiState.librarySongs.firstOrNull().takeIf { uiState.contentTarget == AccountProfileTarget.Offline }
        ?: return null
    return song.thumbnailUrl?.takeIf { it.isNotBlank() } ?: song.artworkUri
}

@Composable
private fun rememberProfileAmbientColor(coverModel: Any?, fallback: Color): androidx.compose.runtime.State<Color> {
    val context = LocalContext.current
    val key = coverModel?.toString()
    var extracted by remember(key) {
        mutableStateOf(key?.let { profileThemeColorCache.get(it) }?.let { Color(it) })
    }
    LaunchedEffect(key, coverModel) {
        if (coverModel == null || extracted != null) return@LaunchedEffect
        val color = withContext(Dispatchers.IO) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(coverModel)
                    .size(112, 112)
                    .allowHardware(false)
                    .build()
                val success = context.imageLoader.execute(request) as? SuccessResult ?: return@runCatching null
                val bitmap = success.drawable.toBitmap()
                val argb = withContext(Dispatchers.Default) {
                    val palette = Palette.from(bitmap)
                        .setRegion(0, (bitmap.height * 0.62f).toInt(), bitmap.width, bitmap.height)
                        .maximumColorCount(12)
                        .generate()
                    val dominant = palette.swatches.maxByOrNull { it.population }?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: return@withContext null
                    darkenProfileColor(dominant)
                } ?: return@runCatching null
                if (key != null) profileThemeColorCache.put(key, argb)
                Color(argb)
            }.getOrNull()
        }
        if (color != null) extracted = color
    }
    val seed = extracted ?: darkenComposeColor(fallback)
    return animateColorAsState(targetValue = seed, animationSpec = tween(600), label = "profileAmbient")
}

private fun darkenProfileColor(argb: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(argb, hsl)
    hsl[1] = (hsl[1] * 0.9f).coerceAtMost(0.62f)
    hsl[2] = (hsl[2] * 0.5f).coerceIn(0.09f, 0.3f)
    return ColorUtils.HSLToColor(hsl)
}

private fun darkenComposeColor(color: Color): Color = Color(darkenProfileColor(color.toArgb()))

private fun Color.toArgb(): Int {
    val a = (alpha * 255f).toInt().coerceIn(0, 255)
    val r = (red * 255f).toInt().coerceIn(0, 255)
    val g = (green * 255f).toInt().coerceIn(0, 255)
    val b = (blue * 255f).toInt().coerceIn(0, 255)
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

@Composable
private fun ProfileAmbientHero(
    coverModel: Any?,
    fallbackModel: Any?,
    background: Color,
    height: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    var imageModel by remember(coverModel) { mutableStateOf(coverModel) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
    ) {
        if (coverModel != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(imageModel)
                    .size(1024)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { if (imageModel != fallbackModel && fallbackModel != null) imageModel = fallbackModel },
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val h = size.height
                    val top = Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.5f),
                        1f to Color.Transparent,
                        endY = h * 0.3f,
                    )
                    onDrawBehind {
                        drawRect(Color.Black.copy(alpha = 0.14f))
                        drawRect(top, size = Size(size.width, h * 0.3f))
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.45f to Color.Transparent,
                                0.72f to background.copy(alpha = 0.42f),
                                0.92f to background.copy(alpha = 0.88f),
                                1f to background,
                                startY = h * 0.30f,
                                endY = h,
                            ),
                            topLeft = Offset(0f, h * 0.30f),
                            size = Size(size.width, h * 0.70f),
                        )
                    }
                },
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

@Composable
private fun OptionsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
    )
}
