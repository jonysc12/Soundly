package com.soundly.ui.screens.accounts

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.repository.AppMode
import com.soundly.ui.screens.login.YouTubeLoginActivity
import com.soundly.ui.screens.settings.Settings
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiConfirmationDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiFramedAvatar
import ui.feice.mochi.theme.MochiTheme

/** Datos visuales resueltos de forma uniforme para cualquier perfil o cuenta guardada. */
internal data class ResolvedProfilePresentation(
    val title: String,
    val subtitle: String,
    val badgeLabel: String,
    val avatarModel: Any?,
    val fallbackIcon: ImageVector,
    val accentColor: Color,
    val containerColor: Color,
    val isActive: Boolean,
    val dateMillis: Long?,
    val isDateAddedLabel: Boolean,
    val isAuthenticatedYt: Boolean,
)

@Composable
internal fun rememberProfilePresentation(
    target: AccountProfileTarget,
    uiState: AccountCenterUiState,
): ResolvedProfilePresentation {
    val cs = MochiTheme.colorScheme
    val isOnlineMode = uiState.appMode == AppMode.ONLINE
    return when (target) {
        is AccountProfileTarget.YouTubeAccount -> {
            val saved = target.accountId?.let { id ->
                uiState.savedAccounts.firstOrNull { it.id == id }
            }
            val isCurrent = isOnlineMode && !uiState.isGuestMode && (
                (saved != null && uiState.activeAccountId == saved.id) ||
                    (target.accountId == null && uiState.activeYtProfile != null)
                )
            val title = when {
                isCurrent && uiState.activeYtProfile?.name?.isNotBlank() == true ->
                    uiState.activeYtProfile.name
                saved != null -> saved.name
                else -> stringResource(R.string.profile_yt_unauth_title)
            }
            val avatar = when {
                isCurrent && uiState.activeYtProfile?.avatarUrl?.isNotBlank() == true ->
                    uiState.activeYtProfile.avatarUrl
                saved != null -> saved.avatarUrl.ifBlank { null }
                else -> null
            }
            val subtitle = saved?.email?.takeIf { it.isNotBlank() }
                ?: if (saved != null) stringResource(R.string.account_yt_music_subtitle)
                else stringResource(R.string.account_sign_in_yt)

            ResolvedProfilePresentation(
                title = title,
                subtitle = subtitle,
                badgeLabel = stringResource(R.string.profile_badge_yt),
                avatarModel = avatar,
                fallbackIcon = Icons.Rounded.Cloud,
                accentColor = cs.primary,
                containerColor = cs.primaryContainer,
                isActive = isCurrent,
                dateMillis = saved?.addedAt?.takeIf { it > 0L },
                isDateAddedLabel = true,
                isAuthenticatedYt = saved != null || (isCurrent && uiState.activeYtProfile != null),
            )
        }

        AccountProfileTarget.Guest -> ResolvedProfilePresentation(
            title = uiState.guestUsername.ifBlank { stringResource(R.string.accounts_guest_title) },
            subtitle = stringResource(R.string.accounts_guest_desc),
            badgeLabel = stringResource(R.string.profile_badge_guest),
            avatarModel = uiState.guestAvatarUri,
            fallbackIcon = Icons.Rounded.AutoAwesome,
            accentColor = cs.tertiary,
            containerColor = cs.tertiaryContainer,
            isActive = isOnlineMode && uiState.isGuestMode,
            dateMillis = uiState.guestLastUpdated.takeIf { it > 0L },
            isDateAddedLabel = false,
            isAuthenticatedYt = false,
        )

        AccountProfileTarget.Offline -> {
            val name = uiState.localUsername.ifBlank { "Perfil Offline" }
            ResolvedProfilePresentation(
                title = name,
                subtitle = stringResource(R.string.accounts_manager_offline_songs, uiState.localSongsCount),
                badgeLabel = stringResource(R.string.profile_badge_offline),
                avatarModel = uiState.localAvatarUri,
                fallbackIcon = Icons.Rounded.PhoneAndroid,
                accentColor = cs.secondary,
                containerColor = cs.secondaryContainer,
                isActive = uiState.appMode == AppMode.OFFLINE,
                dateMillis = uiState.localLastUpdated.takeIf { it > 0L },
                isDateAddedLabel = false,
                isAuthenticatedYt = false,
            )
        }
    }
}

internal fun resolveActiveProfileTarget(uiState: AccountCenterUiState): AccountProfileTarget = when {
    uiState.appMode == AppMode.OFFLINE -> AccountProfileTarget.Offline
    uiState.isGuestMode -> AccountProfileTarget.Guest
    else -> AccountProfileTarget.YouTubeAccount(
        uiState.activeAccountId ?: uiState.savedAccounts.firstOrNull()?.id
    )
}

@Composable
internal fun MochiProfileAvatar(
    avatarModel: Any?,
    fallbackIcon: ImageVector,
    accentColor: Color,
    size: Dp,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    frameColor: Color = accentColor.copy(alpha = 0.14f),
) {
    val context = LocalContext.current
    MochiFramedAvatar(
        size = size,
        frameColor = frameColor,
        modifier = modifier,
    ) {
        if (avatarModel != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(avatarModel)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/** Tarjeta redondeada con el mismo estilo que las secciones de Ajustes > Tema. */
@Composable
internal fun ProfileCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
internal fun ProfileSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 8.dp),
    )
}

/** Fila de opción con icono circular, título y chevron (idéntica a las filas de Ajustes). */
@Composable
internal fun ProfileOptionRow(
    icon: ImageVector,
    title: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    destructive: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val accent = if (destructive) MaterialTheme.colorScheme.error else tint
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
    }
}


@Composable
internal fun MochiDestructiveConfirmDialog(
    visible: Boolean,
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelLabel = stringResource(android.R.string.cancel)
    MochiConfirmationDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = title,
        message = message,
        actions = persistentListOf(
            MochiDialogAction(
                label = confirmText,
                role = MochiDialogActionRole.Destructive,
                onClick = onConfirm,
            ),
            MochiDialogAction(
                label = cancelLabel,
                role = MochiDialogActionRole.Cancel,
                onClick = onDismiss,
            ),
        ),
    )
}

internal object AccountNavigationHelpers {
    fun openYouTubeLogin(context: Context, forceNewSession: Boolean) {
        val intent = Intent(context, YouTubeLoginActivity::class.java).apply {
            putExtra(YouTubeLoginActivity.EXTRA_FORCE_NEW_LOGIN, forceNewSession)
        }
        context.startActivity(intent)
    }

    fun openSettingsSection(context: Context, initialSection: String) {
        val intent = Intent(context, Settings::class.java).apply {
            putExtra("initial_section", initialSection)
        }
        context.startActivity(intent)
    }
}
