package com.soundly.inicio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.repository.AppMode
import com.soundly.inicio.viewmodel.AppModeSelectionViewModel
import com.soundly.inicio.viewmodel.OnlineSessionChoice
import com.soundly.ui.screens.accounts.AccountCenterActivity
import com.soundly.ui.screens.accounts.AccountNavigationHelpers
import com.soundly.ui.screens.settings.SettingsLayout
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.theme.LocalContentColor as MochiContentColor
import ui.feice.mochi.utils.rememberMochiHaptics

@Composable
fun AppModeSelectionScreen(
    onNext: (requiresLocalScan: Boolean) -> Unit,
    onNavigateBack: (() -> Unit)? = null,
    viewModel: AppModeSelectionViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val haptics = rememberMochiHaptics()
    val flowStep = LocalInicioFlowStep.current
    val showBack = onNavigateBack != null && (flowStep == null || flowStep.canGoBack)

    val mode by viewModel.selectedAppMode.collectAsStateWithLifecycle()
    val session by viewModel.onlineSessionChoice.collectAsStateWithLifecycle()
    val onlineFolders by viewModel.onlineFolderNavEnabled.collectAsStateWithLifecycle()
    val offlineDownloads by viewModel.offlineDownloadsEnabled.collectAsStateWithLifecycle()
    val accounts by viewModel.savedAccounts.collectAsStateWithLifecycle()
    val activeAccount by viewModel.activeAccount.collectAsStateWithLifecycle()
    var draftAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var awaitingLogin by rememberSaveable { mutableStateOf(false) }
    val accountId = accounts.firstOrNull { it.id == draftAccountId }?.id
        ?: accounts.firstOrNull { it.id == activeAccount?.id }?.id
        ?: accounts.firstOrNull()?.id
    val offlineSelected = mode == AppMode.OFFLINE
    val onlineSelected = !offlineSelected
    val accountSelected = onlineSelected && session == OnlineSessionChoice.ACCOUNT
    val guestSelected = onlineSelected && session == OnlineSessionChoice.GUEST

    LaunchedEffect(activeAccount?.id) {
        val activeId = activeAccount?.id
        if (awaitingLogin && activeId != null) {
            draftAccountId = activeId
            viewModel.selectOnlineAccountMode()
            awaitingLogin = false
        }
    }

    val heroIcon = when {
        offlineSelected -> Icons.Rounded.PhoneAndroid
        guestSelected -> Icons.Rounded.PersonOutline
        else -> Icons.Rounded.Wifi
    }
    val canContinue = !accountSelected || accountId != null

    Box(modifier = Modifier.fillMaxSize()) {
        SettingsLayout(
            title = "",
            onBack = { onNavigateBack?.invoke() },
            showBackButton = showBack,
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                InicioHeroHeader(
                    icon = heroIcon,
                    title = stringResource(R.string.app_mode_screen_title),
                    subtitle = stringResource(R.string.app_mode_screen_subtitle),
                    bounceKey = heroIcon,
                )

                Spacer(modifier = Modifier.height(4.dp))

                ModeSurface(modifier = Modifier.inicioStaggeredEnter(0)) {
                    Column(Modifier.selectableGroup()) {
                        ModeChoiceRow(
                            title = stringResource(R.string.app_mode_online_title),
                            description = stringResource(R.string.app_mode_online_desc),
                            icon = Icons.Rounded.Wifi,
                            selected = onlineSelected,
                            onSelect = {
                                haptics.tick()
                                viewModel.selectOnlineMode()
                            },
                        )
                        ModeDivider()
                        ModeChoiceRow(
                            title = stringResource(R.string.app_mode_offline_title),
                            description = stringResource(R.string.app_mode_offline_desc),
                            icon = Icons.Rounded.PhoneAndroid,
                            selected = offlineSelected,
                            onSelect = {
                                haptics.tick()
                                viewModel.selectOfflineMode()
                            },
                        )
                    }
                }

                AnimatedVisibility(
                    visible = onlineSelected,
                    enter = fadeIn(tween(240)) + expandVertically(
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                    ),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
                ) {
                    ModeSurface {
                        Column(Modifier.selectableGroup()) {
                            ModeChoiceRow(
                                title = stringResource(R.string.app_mode_guest_title),
                                description = stringResource(R.string.app_mode_guest_desc),
                                icon = Icons.Rounded.PersonOutline,
                                selected = guestSelected,
                                onSelect = {
                                    haptics.tick()
                                    viewModel.selectGuestMode()
                                },
                                compact = true,
                            )
                            ModeDivider()
                            accounts.forEach { account ->
                                key(account.id) {
                                    ModeChoiceRow(
                                        title = account.name,
                                        description = account.email?.takeIf(String::isNotBlank)
                                            ?: stringResource(R.string.account_yt_music_subtitle),
                                        icon = Icons.Rounded.AccountCircle,
                                        selected = accountSelected && account.id == accountId,
                                        onSelect = {
                                            haptics.tick()
                                            draftAccountId = account.id
                                            viewModel.selectOnlineAccountMode()
                                        },
                                        compact = true,
                                    )
                                    ModeDivider()
                                }
                            }
                            MochiButton(
                                onClick = {
                                    haptics.tick()
                                    awaitingLogin = true
                                    AccountNavigationHelpers.openYouTubeLogin(context, forceNewSession = accounts.isNotEmpty())
                                },
                                style = MochiButtonStyle.Text,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = null,
                                    tint = MochiContentColor.current,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = stringResource(
                                        if (accounts.isEmpty()) R.string.account_sign_in_yt else R.string.account_add_another
                                    ),
                                    color = MochiContentColor.current,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }

                ModeSurface(modifier = Modifier.inicioStaggeredEnter(1)) {
                    AnimatedContent(
                        targetState = offlineSelected,
                        transitionSpec = {
                            fadeIn(tween(220)) togetherWith fadeOut(tween(160))
                        },
                        label = "modePreferenceSwitch",
                    ) { isOffline ->
                        if (isOffline) {
                            ModePreferenceRow(
                                title = stringResource(R.string.app_mode_offline_downloads_title),
                                description = stringResource(R.string.app_mode_offline_downloads_desc),
                                checked = offlineDownloads,
                                onCheckedChange = {
                                    haptics.tick()
                                    viewModel.setOfflineDownloadsEnabled(it)
                                },
                            )
                        } else {
                            ModePreferenceRow(
                                title = stringResource(R.string.app_mode_folder_nav_title),
                                description = stringResource(R.string.app_mode_folder_nav_desc),
                                checked = onlineFolders,
                                onCheckedChange = {
                                    haptics.tick()
                                    viewModel.setOnlineFolderNavEnabled(it)
                                },
                            )
                        }
                    }
                }

                ModeSurface(modifier = Modifier.inicioStaggeredEnter(2)) {
                    MochiListRow(
                        title = stringResource(R.string.accounts_manage_short),
                        subtitle = stringResource(R.string.accounts_settings_desc),
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.ManageAccounts,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        chevron = true,
                        onClick = {
                            haptics.tick()
                            context.startActivity(AccountCenterActivity.createManageIntent(context))
                        },
                    )
                }

                Spacer(modifier = Modifier.height(140.dp))
            }
        }

        InicioContinueButton(
            onClick = { viewModel.saveAndContinue(accountId, onNext) },
            enabled = canContinue,
            contentDescription = stringResource(R.string.onboarding_continue_button),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 28.dp),
        )
    }
}

@Composable
private fun ModeSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        shape = InicioHeroCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f),
        content = content,
    )
}

@Composable
private fun ModeDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
    )
}

@Composable
private fun ModeChoiceRow(
    title: String,
    description: String,
    icon: ImageVector,
    selected: Boolean,
    onSelect: () -> Unit,
    compact: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.985f)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 18.dp, vertical = if (compact) 13.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 38.dp else 44.dp)
                .mochiBounce(selected)
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else MaterialTheme.colorScheme.surfaceVariant
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (compact) 20.dp else 22.dp),
            )
        }
        ModeRowText(title, description, selected = selected, modifier = Modifier.weight(1f))
        MochiSelectionCheck(selected)
    }
}

@Composable
private fun ModePreferenceRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ModeRowText(title, description, selected = checked, modifier = Modifier.weight(1f))
        MochiSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ModeRowText(
    title: String,
    description: String,
    selected: Boolean,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
