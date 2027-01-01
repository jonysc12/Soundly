package com.soundly.home.ui

import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.basic.MochiBarIconDropdown
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import coil.compose.rememberAsyncImagePainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.paint
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.repository.AppMode
import com.soundly.ui.screens.accounts.AccountCenterRoute
import com.soundly.ui.screens.accounts.AccountProfileTarget
import com.soundly.ui.screens.login.YouTubeLoginActivity
import com.soundly.viewmodel.HomeScreenViewModel
import com.soundly.viewmodel.HomeUiState

private val AvatarSize = 34.dp
private val ProfileIconSize = 26.dp

private class ProfileMenuEntry(
    val label: String,
    val isSelected: Boolean = false,
    val startsGroup: Boolean = false,
    val icon: @Composable (tint: Color) -> Unit,
    val onClick: () -> Unit,
)

/**
 * Avatar de la barra superior. Al tocarlo, el propio botón se transforma en el menú líquido de Mochi con
 * los perfiles, la gestión de cuentas y los ajustes. Es el mismo en Inicio y en las demás pestañas.
 *
 * Tocar el perfil activo lo abre; tocar otro cambia a él.
 */
@Composable
internal fun ProfileMenuButton(
    homeScreenViewModel: HomeScreenViewModel,
    onOpenAccounts: (AccountCenterRoute) -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    navId: String? = null,
) {
    val uiState by homeScreenViewModel.uiState.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    val description = stringResource(R.string.accounts_panel_title)
    val entries = rememberProfileMenuEntries(uiState, homeScreenViewModel, onOpenAccounts, onSettingsClick)
    val items = remember(entries) {
        entries.map { MochiItem(label = it.label, icon = it.icon, divider = it.startsGroup) }.toImmutableList()
    }
    OpenMenuBackHandler(expanded) { expanded = false }
    MochiBarIconDropdown(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        items = items,
        onItemClick = { index ->
            expanded = false
            entries.getOrNull(index)?.onClick?.invoke()
        },
        modifier = modifier.semantics { contentDescription = description },
        selectedIndex = entries.indexOfFirst { it.isSelected },
        navId = navId,
        contentKey = navId,
    ) {
        Box(
            modifier = Modifier
                .size(AvatarSize)
                .drawClippedToCircle()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            UserAvatarContent(uiState)
        }
    }
}

@Composable
private fun rememberProfileMenuEntries(
    uiState: HomeUiState,
    viewModel: HomeScreenViewModel,
    onOpenAccounts: (AccountCenterRoute) -> Unit,
    onSettingsClick: () -> Unit,
): List<ProfileMenuEntry> {
    val context = LocalContext.current
    val openAccounts by rememberUpdatedState(onOpenAccounts)
    val openSettings by rememberUpdatedState(onSettingsClick)
    // Etiquetas cortas: el ancho del menú de barra de Mochi es fijo.
    val guestTitle = stringResource(R.string.app_mode_guest_title)
    val manageLabel = stringResource(R.string.accounts_menu_label)
    val settingsLabel = stringResource(R.string.media_scanner_settings)
    return remember(uiState, viewModel, context, guestTitle, manageLabel, settingsLabel) {
        val isOnline = uiState.appMode == AppMode.ONLINE
        fun profile(
            label: String,
            avatar: Any?,
            fallback: ImageVector,
            isSelected: Boolean,
            target: AccountProfileTarget,
            onSelect: () -> Unit,
        ) = ProfileMenuEntry(
            label = label,
            isSelected = isSelected,
            icon = { tint -> ProfileMenuIcon(avatar, fallback, tint) },
            onClick = { if (isSelected) openAccounts(AccountCenterRoute.Profile(target)) else onSelect() },
        )
        buildList {
            uiState.savedAccounts.forEachIndexed { index, account ->
                val isCurrent = isOnline && !uiState.isGuestMode &&
                    (
                        uiState.activeAccountId == account.id ||
                            (uiState.activeAccountId == null && uiState.ytProfile != null && index == 0)
                        )
                val live = uiState.ytProfile.takeIf { isCurrent }
                add(
                    profile(
                        label = live?.name?.ifBlank { null } ?: account.name,
                        avatar = live?.avatarUrl?.ifBlank { null } ?: account.avatarUrl.ifBlank { null },
                        fallback = Icons.Rounded.Cloud,
                        isSelected = isCurrent,
                        target = AccountProfileTarget.YouTubeAccount(account.id),
                        onSelect = { viewModel.switchToYouTubeAccount(account.id) },
                    ),
                )
            }
            if (uiState.savedAccounts.isEmpty()) {
                add(
                    profile(
                        label = "YouTube",
                        avatar = null,
                        fallback = Icons.Rounded.Cloud,
                        isSelected = isOnline && !uiState.isGuestMode && uiState.ytProfile != null,
                        target = AccountProfileTarget.YouTubeAccount(null),
                        onSelect = {
                            context.startActivity(
                                Intent(context, YouTubeLoginActivity::class.java)
                                    .putExtra(YouTubeLoginActivity.EXTRA_FORCE_NEW_LOGIN, false),
                            )
                        },
                    ),
                )
            }
            add(
                profile(
                    label = uiState.guestUsername.ifBlank { guestTitle },
                    avatar = uiState.guestImageUri,
                    fallback = Icons.Rounded.AutoAwesome,
                    isSelected = isOnline && uiState.isGuestMode,
                    target = AccountProfileTarget.Guest,
                    onSelect = { viewModel.switchToGuestMode() },
                ),
            )
            add(
                profile(
                    label = uiState.username.ifBlank { "Perfil Offline" },
                    avatar = uiState.imageUri,
                    fallback = Icons.Rounded.PhoneAndroid,
                    isSelected = uiState.appMode == AppMode.OFFLINE,
                    target = AccountProfileTarget.Offline,
                    onSelect = { viewModel.switchAppMode(AppMode.OFFLINE) },
                ),
            )
            add(
                ProfileMenuEntry(
                    label = manageLabel,
                    startsGroup = true,
                    icon = { tint -> Icon(Icons.Rounded.ManageAccounts, null, Modifier.size(22.dp), tint) },
                    onClick = { openAccounts(AccountCenterRoute.Manager) },
                ),
            )
            add(
                ProfileMenuEntry(
                    label = settingsLabel,
                    icon = { tint -> Icon(Icons.Rounded.Settings, null, Modifier.size(22.dp), tint) },
                    onClick = { openSettings() },
                ),
            )
        }
    }
}

@Composable
private fun ProfileMenuIcon(avatar: Any?, fallback: ImageVector, tint: Color) {
    if (avatar == null) {
        Icon(fallback, contentDescription = null, modifier = Modifier.size(22.dp), tint = tint)
        return
    }
    AsyncImage(
        model = avatar,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.requiredSize(ProfileIconSize).clip(CircleShape),
    )
}

/**
 * Recorta sin crear una capa: `Modifier.clip` añade una, y Android la vacía cuando Mochi pasa el botón
 * de la página a la barra compartida, así que el avatar parpadearía al empezar cada transición.
 */
private fun Modifier.drawClippedToCircle(): Modifier = drawWithCache {
    val circle = Path().apply { addOval(Rect(Offset.Zero, size)) }
    onDrawWithContent { clipPath(circle) { this@onDrawWithContent.drawContent() } }
}

/**
 * Foto (o icono) del perfil activo con el indicador de modo. Quien lo aloja recorta el círculo: aquí no
 * se usan `clip` ni `AsyncImage`, que crean capas propias (ver `drawClippedToCircle`).
 */
@Composable
private fun BoxScope.UserAvatarContent(uiState: HomeUiState) {
    val context = LocalContext.current
    val isOnlineMode = uiState.appMode == AppMode.ONLINE
    val activeSaved = remember(uiState.savedAccounts, uiState.activeAccountId) {
        uiState.savedAccounts.firstOrNull { it.id == uiState.activeAccountId }
    }
    val activeAvatarModel: Any? = remember(
        uiState.appMode,
        uiState.isGuestMode,
        uiState.imageUri,
        uiState.guestImageUri,
        uiState.ytProfile,
        activeSaved,
    ) {
        when {
            isOnlineMode && uiState.isGuestMode -> uiState.guestImageUri
            isOnlineMode -> uiState.ytProfile?.avatarUrl?.ifEmpty { null }
                ?: activeSaved?.avatarUrl?.ifEmpty { null }
                ?: uiState.imageUri
            else -> uiState.imageUri
        }
    }

    if (activeAvatarModel != null) {
        val avatarRequest = remember(context, activeAvatarModel) {
            ImageRequest.Builder(context)
                .data(activeAvatarModel)
                .size(108)
                .crossfade(true)
                .build()
        }
        val description = stringResource(R.string.cd_profile_image)
        Spacer(
            Modifier
                .fillMaxSize()
                .semantics {
                    contentDescription = description
                    role = Role.Image
                }
                .paint(
                    painter = rememberAsyncImagePainter(avatarRequest, contentScale = ContentScale.Crop),
                    contentScale = ContentScale.Crop,
                )
        )
    } else {
        Icon(
            imageVector = if (uiState.isGuestMode) Icons.Rounded.AutoAwesome else Icons.Rounded.AccountCircle,
            contentDescription = stringResource(R.string.label_your_profile),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
    }

    Box(
        modifier = Modifier
            .align(Alignment.BottomEnd)
            // Dentro del círculo del avatar, que recorta las esquinas.
            .padding(end = 4.dp, bottom = 4.dp)
            .size(8.dp)
            .background(
                color = when {
                    uiState.isGuestMode -> MaterialTheme.colorScheme.tertiary
                    isOnlineMode -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.secondary
                },
                shape = CircleShape,
            )
    )
}
