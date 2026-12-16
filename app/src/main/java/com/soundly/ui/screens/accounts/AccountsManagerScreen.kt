package com.soundly.ui.screens.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soundly.R
import com.soundly.ui.componentes.LocalNavStackHeight
import com.soundly.ui.screens.settings.SettingsLayout

private sealed interface ManagerDialogState {
    data class RemoveAccount(val accountId: String, val accountName: String) : ManagerDialogState
    data object RemoveAllAccounts : ManagerDialogState
}

private data class ProfileAction(
    val label: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false,
)

@Composable
fun AccountsManagerScreen(
    uiState: AccountCenterUiState,
    onBack: () -> Unit,
    onOpenProfile: (AccountProfileTarget) -> Unit,
    onActivateAccount: (String) -> Unit,
    onActivateGuest: () -> Unit,
    onActivateOffline: () -> Unit,
    onRemoveAccount: (String) -> Unit,
    onSignOutAllAccounts: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var pendingDialog by remember { mutableStateOf<ManagerDialogState?>(null) }

    SettingsLayout(
        title = stringResource(R.string.accounts_manager_title),
        onBack = onBack,
        bottomContentPadding = LocalNavStackHeight.current,
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            ManagerSection(title = stringResource(R.string.accounts_manager_yt_section)) {
                uiState.savedAccounts.forEach { account ->
                    key(account.id) {
                        val target = AccountProfileTarget.YouTubeAccount(account.id)
                        val presentation = rememberProfilePresentation(target, uiState)
                        ManagerProfileRow(
                            presentation = presentation,
                            onOpenProfile = { onOpenProfile(target) },
                            onUse = { onActivateAccount(account.id) },
                            action = ProfileAction(
                                label = stringResource(R.string.accounts_manager_sign_out_one),
                                onClick = {
                                    pendingDialog = ManagerDialogState.RemoveAccount(account.id, presentation.title)
                                },
                                destructive = true,
                            ),
                        )
                        CardDivider()
                    }
                }
                ProfileOptionRow(
                    icon = Icons.Rounded.Add,
                    title = stringResource(
                        if (uiState.savedAccounts.isEmpty()) R.string.account_sign_in_yt
                        else R.string.account_add_another
                    ),
                    tint = colors.onSurfaceVariant,
                    onClick = {
                        AccountNavigationHelpers.openYouTubeLogin(
                            context = context,
                            forceNewSession = uiState.savedAccounts.isNotEmpty(),
                        )
                    },
                )

                if (uiState.savedAccounts.size > 1) {
                    CardDivider()
                    ProfileOptionRow(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        title = stringResource(R.string.accounts_manager_sign_out_all),
                        tint = colors.onSurfaceVariant,
                        onClick = { pendingDialog = ManagerDialogState.RemoveAllAccounts },
                    )
                }
            }

            ManagerSection(title = stringResource(R.string.accounts_manager_other_profiles)) {
                ManagerProfileRow(
                    presentation = rememberProfilePresentation(AccountProfileTarget.Guest, uiState),
                    onOpenProfile = { onOpenProfile(AccountProfileTarget.Guest) },
                    onUse = onActivateGuest,
                    action = ProfileAction(
                        label = stringResource(R.string.accounts_manager_edit_offline),
                        onClick = { AccountNavigationHelpers.openSettingsSection(context, "guest_profile") },
                    ),
                )
                CardDivider()
                ManagerProfileRow(
                    presentation = rememberProfilePresentation(AccountProfileTarget.Offline, uiState),
                    onOpenProfile = { onOpenProfile(AccountProfileTarget.Offline) },
                    onUse = onActivateOffline,
                    action = ProfileAction(
                        label = stringResource(R.string.accounts_manager_edit_offline),
                        onClick = { AccountNavigationHelpers.openSettingsSection(context, "profile") },
                    ),
                )
            }
        }
    }

    val removeDialog = pendingDialog as? ManagerDialogState.RemoveAccount
    MochiDestructiveConfirmDialog(
        visible = removeDialog != null,
        title = removeDialog?.let { stringResource(R.string.accounts_manager_remove_title, it.accountName) }.orEmpty(),
        message = stringResource(R.string.accounts_manager_remove_message),
        confirmText = stringResource(R.string.accounts_manager_sign_out_one),
        onConfirm = {
            val id = removeDialog?.accountId
            pendingDialog = null
            if (id != null) onRemoveAccount(id)
        },
        onDismiss = { pendingDialog = null },
    )

    MochiDestructiveConfirmDialog(
        visible = pendingDialog == ManagerDialogState.RemoveAllAccounts,
        title = stringResource(R.string.accounts_manager_remove_all_title),
        message = stringResource(R.string.accounts_manager_remove_all_message),
        confirmText = stringResource(R.string.accounts_manager_sign_out_all),
        onConfirm = {
            pendingDialog = null
            onSignOutAllAccounts()
        },
        onDismiss = { pendingDialog = null },
    )
}

@Composable
private fun ManagerSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        ProfileCard(content = content)
    }
}

@Composable
private fun CardDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
    )
}

@Composable
private fun ManagerProfileRow(
    presentation: ResolvedProfilePresentation,
    onOpenProfile: () -> Unit,
    onUse: () -> Unit,
    action: ProfileAction? = null,
) {
    val colors = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    val hasActions = !presentation.isActive || action != null

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClickLabel = stringResource(R.string.accounts_manager_view_profile), onClick = onOpenProfile)
                .heightIn(min = 68.dp)
                .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MochiProfileAvatar(
                avatarModel = presentation.avatarModel,
                fallbackIcon = presentation.fallbackIcon,
                accentColor = colors.onSurfaceVariant,
                frameColor = colors.outlineVariant.copy(alpha = 0.28f),
                size = 42.dp,
                iconSize = 20.dp,
            )

            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = presentation.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = presentation.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (presentation.isActive) {
                    Text(
                        text = stringResource(R.string.accounts_manager_active_section),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.primary,
                    )
                }
            }

            if (!hasActions) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (hasActions) {
            Box(Modifier.padding(end = 6.dp)) {
                IconButton(onClick = { showMenu = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = colors.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    if (!presentation.isActive) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.accounts_manager_use_profile)) },
                            onClick = {
                                showMenu = false
                                onUse()
                            },
                        )
                    }
                    if (action != null) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = action.label,
                                    color = if (action.destructive) colors.error else colors.onSurface,
                                )
                            },
                            onClick = {
                                showMenu = false
                                action.onClick()
                            },
                        )
                    }
                }
            }
        }
    }
}
