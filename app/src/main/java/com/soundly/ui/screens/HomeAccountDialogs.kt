package com.soundly.home.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.repository.AppMode
import com.soundly.ui.componentes.DetailHeaderController
import com.soundly.ui.componentes.DetailHeaderRegistration
import com.soundly.ui.componentes.FloatingTabFilterRegistration
import com.soundly.ui.screens.accounts.AccountCenterRoute
import com.soundly.ui.screens.accounts.AccountProfileTarget
import com.soundly.ui.screens.login.YouTubeLoginActivity
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.viewmodel.HomeScreenViewModel
import com.soundly.viewmodel.HomeUiState
import kotlinx.coroutines.launch
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.theme.MochiTheme

private val AVATAR_PRESS_SPRING = spring<Float>(dampingRatio = 0.5f, stiffness = 600f)

private enum class AvatarPanel { Closed, Profile, Options, LibraryTabs }

private data class PopupProfileEntry(
    val key: String,
    val title: String,
    val subtitle: String,
    val avatarModel: Any?,
    val fallbackIcon: ImageVector,
    val iconTint: Color,
    val isSelected: Boolean,
    val selectedColor: Color,
    val accentColor: Color,
    val target: AccountProfileTarget,
    val onSelect: () -> Unit,
)

/**
 * Host que observa [HomeScreenViewModel.uiState] y coordina el avatar flotante y cambio de perfiles.
 */
@Composable
internal fun FloatingUserAvatarHost(
    homeScreenViewModel: HomeScreenViewModel,
    onOpenAccounts: (AccountCenterRoute) -> Unit,
    mochiBackdrop: MochiBackdrop?,
    detailHeaderController: DetailHeaderController,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val homeUiState by homeScreenViewModel.uiState.collectAsStateWithLifecycle()
    FloatingUserAvatar(
        onOpenAccounts = onOpenAccounts,
        uiState = homeUiState,
        mochiBackdrop = mochiBackdrop,
        detailHeaderController = detailHeaderController,
        onSettingsClick = onSettingsClick,
        onSwitchAppMode = remember(homeScreenViewModel) { { mode: AppMode -> homeScreenViewModel.switchAppMode(mode) } },
        onSwitchToAccount = remember(homeScreenViewModel) { { accountId: String -> homeScreenViewModel.switchToYouTubeAccount(accountId) } },
        onSwitchToGuestMode = remember(homeScreenViewModel) { { homeScreenViewModel.switchToGuestMode() } },
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloatingUserAvatar(
    onOpenAccounts: (AccountCenterRoute) -> Unit,
    uiState: HomeUiState,
    mochiBackdrop: MochiBackdrop?,
    detailHeaderController: DetailHeaderController,
    onSettingsClick: () -> Unit,
    onSwitchAppMode: (AppMode) -> Unit,
    onSwitchToAccount: (String) -> Unit,
    onSwitchToGuestMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var panel by remember { mutableStateOf(AvatarPanel.Closed) }
    var showAllProfiles by remember { mutableStateOf(false) }

    var lastPanel by remember { mutableStateOf(AvatarPanel.Profile) }
    SideEffect {
        if (panel != AvatarPanel.Closed && lastPanel != panel) lastPanel = panel
    }
    val isExpanded = panel != AvatarPanel.Closed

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
    val surfaceColor = MaterialTheme.colorScheme.surface

    // ── Píldora de detalle (volver + título + opciones) ──
    val detail = detailHeaderController.current
    val detailActive = detail != null
    val lastDetail = remember { mutableStateOf<DetailHeaderRegistration?>(null) }
    SideEffect {
        if (detail != null && lastDetail.value !== detail) lastDetail.value = detail
    }
    val pillDetail = detail ?: lastDetail.value

    val detailP = remember { Animatable(0f) }
    LaunchedEffect(detailActive) {
        detailP.animateTo(
            if (detailActive) 1f else 0f,
            spring(dampingRatio = 0.72f, stiffness = 190f)
        )
    }

    // ── Píldora de filtro/pestaña activa cuando la barra en página se colapsa al hacer scroll ──
    val tabFilter = if (!detailActive) detailHeaderController.currentTabFilter else null
    val tabFilterActive = tabFilter != null
    val lastTabFilter = remember { mutableStateOf<FloatingTabFilterRegistration?>(null) }
    SideEffect {
        if (tabFilter != null && lastTabFilter.value !== tabFilter) lastTabFilter.value = tabFilter
    }
    val activeTabFilter = tabFilter ?: lastTabFilter.value

    val isTabFilterRevealed by remember(tabFilterActive, activeTabFilter) {
        derivedStateOf {
            tabFilterActive && (activeTabFilter?.revealProgress?.invoke() ?: 0f) > 0.5f
        }
    }
    val tabPillAnim = remember { Animatable(if (isTabFilterRevealed) 1f else 0f) }
    LaunchedEffect(isTabFilterRevealed) {
        tabPillAnim.animateTo(
            targetValue = if (isTabFilterRevealed) 1f else 0f,
            animationSpec = if (isTabFilterRevealed) {
                spring(dampingRatio = 0.80f, stiffness = 280f)
            } else {
                spring(dampingRatio = 0.90f, stiffness = 320f)
            }
        )
    }
    val showTabFilterPill by remember {
        derivedStateOf { isTabFilterRevealed || tabPillAnim.value > 0.001f }
    }
    val tabFilterReveal: () -> Float = { tabPillAnim.value.coerceIn(0f, 1f) }

    // ── Motor de animación ──
    val widthP = remember { Animatable(0f) }
    val heightP = remember { Animatable(0f) }

    LaunchedEffect(isExpanded) {
        val target = if (isExpanded) 1f else 0f
        launch {
            widthP.animateTo(
                target,
                if (isExpanded) spring(dampingRatio = 0.82f, stiffness = 320f)
                else spring(dampingRatio = 0.90f, stiffness = 360f)
            )
        }
        launch {
            heightP.animateTo(
                target,
                if (isExpanded) spring(dampingRatio = 0.84f, stiffness = 290f)
                else spring(dampingRatio = 0.92f, stiffness = 340f)
            )
        }
    }

    val content: () -> Float = { heightP.value.coerceIn(0f, 1f) }
    val expandedComposed by remember {
        derivedStateOf { isExpanded || widthP.value > 0.001f || heightP.value > 0.001f }
    }

    val detailOptions = pillDetail?.options?.invoke().orEmpty()
    val hasDetailOptions = detailOptions.isNotEmpty()

    var lastOptionsRequest by remember { mutableStateOf(detailHeaderController.optionsRequest) }
    LaunchedEffect(detailHeaderController.optionsRequest) {
        val request = detailHeaderController.optionsRequest
        if (request != lastOptionsRequest) {
            lastOptionsRequest = request
            if (hasDetailOptions) panel = AvatarPanel.Options
        }
    }

    val close = {
        panel = AvatarPanel.Closed
        showAllProfiles = false
    }

    LaunchedEffect(tabFilterActive, panel) {
        if (!tabFilterActive && panel == AvatarPanel.LibraryTabs) {
            close()
        }
    }

    BackHandler(enabled = isExpanded) { close() }

    Box(modifier = modifier) {
        if (expandedComposed) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clickable(
                        enabled = isExpanded,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { close() }
            )
        }

        val isDark = MochiTheme.colorScheme.isDark
        val visualEffects = LocalVisualEffects.current
        val expandedVeilAlphaMax = when {
            visualEffects?.isLiquidGlassActive == true -> if (isDark) 0.28f else 0.34f
            else -> if (isDark) 0.34f else 0.42f
        }
        SoundlyMochiSurface(
            modifier = Modifier.align(Alignment.TopEnd),
            shape = RoundedCornerShape(26.dp),
            cornerRadius = 26.dp,
            surfaceColor = surfaceColor,
            isDark = isDark,
            backdrop = mochiBackdrop,
            forceFrosted = false,
            solidAlpha = 0.96f,
            borderAlpha = if (isDark) 0.14f else 0.08f,
        ) {
            LiquidMorphLayout(
                widthProgress = { widthP.value },
                heightProgress = { heightP.value },
                collapsedSize = 50.dp,
                expandedMaxWidth = 330.dp,
                showExpanded = expandedComposed,
                modifier = Modifier.drawBehind {
                    val t = content()
                    if (t > 0.001f && mochiBackdrop != null) {
                        drawRect(surfaceColor.copy(alpha = lerp(0f, expandedVeilAlphaMax, t)))
                    }
                },
                collapsed = {
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val pressScaleState = animateFloatAsState(
                        targetValue = if (pressed) 0.86f else 1f,
                        animationSpec = AVATAR_PRESS_SPRING,
                        label = "press"
                    )

                    val isTabMorph = lastPanel == AvatarPanel.LibraryTabs && activeTabFilter != null
                    Row(
                        modifier = Modifier
                            .graphicsLayer {
                                if (!isTabMorph) {
                                    val t = (1f - content() / 0.3f).coerceIn(0f, 1f)
                                    alpha = t
                                    val s = (0.6f + 0.4f * t)
                                    scaleX = s; scaleY = s
                                }
                            }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasDetailOptions) {
                            Box(modifier = Modifier.detailReveal { detailP.value }) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .clickable(enabled = !isExpanded) { panel = AvatarPanel.Options },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreHoriz,
                                        contentDescription = stringResource(R.string.cd_more_options),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            DetailPillDivider { detailP.value }
                        } else if (activeTabFilter != null && showTabFilterPill) {
                            val selectedIdx = activeTabFilter.selectedIndex()
                                .coerceIn(0, (activeTabFilter.options.size - 1).coerceAtLeast(0))
                            val activeLabel = activeTabFilter.options.getOrElse(selectedIdx) { "" }
                            val neutralInk = if (isDark) Color.White else Color(0xFF0A0A0A)
                            // Píldora neutra del Header (conservando el diseño de cápsula junto al avatar);
                            // al abrir el selector vertical se funde suavemente hacia abajo en el selector.
                            Box(
                                modifier = Modifier
                                    .horizontalReveal(
                                        progress = tabFilterReveal,
                                        alphaStart = 0.12f,
                                        scaleFrom = 0.90f,
                                        scalePivot = TransformOrigin(1f, 0.5f),
                                    )
                                    .clipToBounds()
                                    .graphicsLayer {
                                        if (isTabMorph) {
                                            val pt = (1f - content() / 0.28f).coerceIn(0f, 1f)
                                            alpha = pt
                                            translationY = (1f - pt) * 14.dp.toPx()
                                        }
                                    }
                            ) {
                                Surface(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        panel = AvatarPanel.LibraryTabs
                                    },
                                    enabled = !isExpanded && isTabFilterRevealed,
                                    shape = CircleShape,
                                    color = neutralInk.copy(alpha = if (isDark) 0.10f else 0.06f),
                                    border = BorderStroke(
                                        width = 0.6.dp,
                                        color = neutralInk.copy(alpha = if (isDark) 0.14f else 0.08f),
                                    ),
                                    modifier = Modifier
                                        .height(34.dp)
                                        .mochiPressDeform(scale = 0.96f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        MochiBlurText(
                                            text = activeLabel,
                                            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                                            color = neutralInk,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .detailReveal(tabFilterReveal)
                                    .graphicsLayer {
                                        if (isTabMorph) {
                                            alpha = (1f - content() / 0.18f).coerceIn(0f, 1f)
                                        }
                                    }
                            ) {
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .graphicsLayer {
                                    val s = pressScaleState.value
                                    if (isTabMorph) {
                                        val at = (1f - content() / 0.22f).coerceIn(0f, 1f)
                                        alpha = at
                                        val shrink = 0.65f + 0.35f * at
                                        scaleX = s * shrink
                                        scaleY = s * shrink
                                    } else {
                                        scaleX = s
                                        scaleY = s
                                    }
                                }
                                .size(34.dp)
                                .clickable(
                                    enabled = !isExpanded,
                                    interactionSource = interaction,
                                    indication = null
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    panel = AvatarPanel.Profile
                                }
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                if (activeAvatarModel != null) {
                                    val avatarRequest = remember(context, activeAvatarModel) {
                                        ImageRequest.Builder(context)
                                            .data(activeAvatarModel)
                                            .size(108)
                                            .crossfade(true)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = avatarRequest,
                                        contentDescription = stringResource(R.string.cd_profile_image),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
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
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                uiState.isGuestMode -> MaterialTheme.colorScheme.tertiary
                                                isOnlineMode -> MaterialTheme.colorScheme.primary
                                                else -> MaterialTheme.colorScheme.secondary
                                            }
                                        )
                                )
                            }
                        }
                    }
                },
                expanded = {
                    if (lastPanel == AvatarPanel.Options) {
                        DetailOptionsPanel(
                            title = pillDetail?.title.orEmpty(),
                            options = detailOptions,
                            content = content,
                            onClose = { close() },
                            onOptionClick = { option ->
                                close()
                                option.onClick()
                            }
                        )
                    } else if (lastPanel == AvatarPanel.LibraryTabs && activeTabFilter != null) {
                        LibraryTabsPanel(
                            filter = activeTabFilter,
                            content = content,
                            onClose = { close() },
                        )
                    } else {
                        val primaryColor = MaterialTheme.colorScheme.primary
                        val primaryContainer = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
                        val tertiaryColor = MaterialTheme.colorScheme.tertiary
                        val tertiaryContainer = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.38f)
                        val secondaryColor = MaterialTheme.colorScheme.secondary
                        val secondaryContainer = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.38f)

                        val ytOnlineSubtitle = "Modo Online activo"
                        val ytFallbackSubtitle = stringResource(R.string.account_yt_music_subtitle)
                        val signInSubtitle = stringResource(R.string.account_sign_in_yt)
                        val guestTitle = stringResource(R.string.accounts_guest_title)
                        val guestDesc = stringResource(R.string.accounts_guest_desc)
                        val offlineDesc = stringResource(R.string.accounts_offline_desc)

                        val profileEntries = remember(
                            uiState,
                            isOnlineMode,
                            primaryColor,
                            primaryContainer,
                            tertiaryColor,
                            tertiaryContainer,
                            secondaryColor,
                            secondaryContainer,
                            ytOnlineSubtitle,
                            ytFallbackSubtitle,
                            signInSubtitle,
                            guestTitle,
                            guestDesc,
                            offlineDesc,
                        ) {
                            buildList {
                                if (uiState.savedAccounts.isNotEmpty()) {
                                    uiState.savedAccounts.forEachIndexed { idx, acc ->
                                        val isCurrentAccount = isOnlineMode && !uiState.isGuestMode &&
                                            (uiState.activeAccountId == acc.id || (uiState.activeAccountId == null && uiState.ytProfile != null && idx == 0))
                                        val displayName = if (isCurrentAccount && uiState.ytProfile?.name?.isNotBlank() == true) {
                                            uiState.ytProfile?.name.orEmpty()
                                        } else acc.name
                                        val displayAvatar = if (isCurrentAccount && uiState.ytProfile?.avatarUrl?.isNotBlank() == true) {
                                            uiState.ytProfile?.avatarUrl.orEmpty()
                                        } else acc.avatarUrl
                                        val displaySub = acc.email?.takeIf { it.isNotBlank() }
                                            ?: if (isCurrentAccount) ytOnlineSubtitle else ytFallbackSubtitle

                                        add(
                                            PopupProfileEntry(
                                                key = "yt_${acc.id}",
                                                title = displayName,
                                                subtitle = displaySub,
                                                avatarModel = displayAvatar.ifBlank { null },
                                                fallbackIcon = Icons.Rounded.Cloud,
                                                iconTint = primaryColor,
                                                isSelected = isCurrentAccount,
                                                selectedColor = primaryContainer,
                                                accentColor = primaryColor,
                                                target = AccountProfileTarget.YouTubeAccount(acc.id),
                                                onSelect = { onSwitchToAccount(acc.id) },
                                            )
                                        )
                                    }
                                } else {
                                    add(
                                        PopupProfileEntry(
                                            key = "yt_unauth",
                                            title = "YouTube Music",
                                            subtitle = signInSubtitle,
                                            avatarModel = null,
                                            fallbackIcon = Icons.Rounded.Cloud,
                                            iconTint = primaryColor,
                                            isSelected = isOnlineMode && !uiState.isGuestMode && uiState.ytProfile != null,
                                            selectedColor = primaryContainer,
                                            accentColor = primaryColor,
                                            target = AccountProfileTarget.YouTubeAccount(null),
                                            onSelect = {
                                                val intent = Intent(context, YouTubeLoginActivity::class.java).apply {
                                                    putExtra(YouTubeLoginActivity.EXTRA_FORCE_NEW_LOGIN, false)
                                                }
                                                context.startActivity(intent)
                                            },
                                        )
                                    )
                                }

                                add(
                                    PopupProfileEntry(
                                        key = "guest",
                                        title = uiState.guestUsername.ifBlank { guestTitle },
                                        subtitle = guestDesc,
                                        avatarModel = uiState.guestImageUri,
                                        fallbackIcon = Icons.Rounded.AutoAwesome,
                                        iconTint = tertiaryColor,
                                        isSelected = isOnlineMode && uiState.isGuestMode,
                                        selectedColor = tertiaryContainer,
                                        accentColor = tertiaryColor,
                                        target = AccountProfileTarget.Guest,
                                        onSelect = { onSwitchToGuestMode() },
                                    )
                                )

                                add(
                                    PopupProfileEntry(
                                        key = "offline",
                                        title = uiState.username.ifBlank { "Perfil Offline" },
                                        subtitle = offlineDesc,
                                        avatarModel = uiState.imageUri,
                                        fallbackIcon = Icons.Rounded.PhoneAndroid,
                                        iconTint = secondaryColor,
                                        isSelected = uiState.appMode == AppMode.OFFLINE,
                                        selectedColor = secondaryContainer,
                                        accentColor = secondaryColor,
                                        target = AccountProfileTarget.Offline,
                                        onSelect = { onSwitchAppMode(AppMode.OFFLINE) },
                                    )
                                )
                            }
                        }

                        val activeEntry = remember(profileEntries) {
                            profileEntries.firstOrNull { it.isSelected } ?: profileEntries.first()
                        }
                        val otherEntries = remember(profileEntries, activeEntry) {
                            profileEntries.filterNot { it.key == activeEntry.key }
                        }
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (showAllProfiles) 180f else 0f,
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
                            label = "profiles_chevron"
                        )
                        val openProfile: (AccountProfileTarget) -> Unit = { target ->
                            close()
                            onOpenAccounts(AccountCenterRoute.Profile(target))
                        }

                        Column(
                            modifier = Modifier
                                .widthIn(min = 280.dp, max = 320.dp)
                                .heightIn(max = 520.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidReveal(0, content),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.accounts_panel_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                IconButton(
                                    onClick = { close() },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cerrar",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            AccountProfileRow(
                                title = activeEntry.title,
                                subtitle = activeEntry.subtitle,
                                avatarModel = activeEntry.avatarModel,
                                fallbackIcon = activeEntry.fallbackIcon,
                                iconTint = activeEntry.iconTint,
                                isSelected = activeEntry.isSelected,
                                selectedColor = activeEntry.selectedColor,
                                accentColor = activeEntry.accentColor,
                                onClick = {
                                    if (activeEntry.isSelected) {
                                        openProfile(activeEntry.target)
                                    } else {
                                        activeEntry.onSelect()
                                        close()
                                    }
                                },
                                onLongClick = { openProfile(activeEntry.target) },
                                modifier = Modifier.liquidReveal(1, content),
                            )

                            if (otherEntries.isNotEmpty()) {
                                AnimatedVisibility(
                                    visible = showAllProfiles,
                                    enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 360f)) + fadeIn(),
                                    exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 420f)) + fadeOut(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(top = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        otherEntries.forEach { entry ->
                                            AccountProfileRow(
                                                title = entry.title,
                                                subtitle = entry.subtitle,
                                                avatarModel = entry.avatarModel,
                                                fallbackIcon = entry.fallbackIcon,
                                                iconTint = entry.iconTint,
                                                isSelected = entry.isSelected,
                                                selectedColor = entry.selectedColor,
                                                accentColor = entry.accentColor,
                                                onClick = {
                                                    entry.onSelect()
                                                    close()
                                                },
                                                onLongClick = { openProfile(entry.target) },
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(8.dp))

                                Surface(
                                    onClick = { showAllProfiles = !showAllProfiles },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidReveal(2, content)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (showAllProfiles) R.string.accounts_hide_others
                                                else R.string.accounts_show_more,
                                                otherEntries.size
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .graphicsLayer { rotationZ = chevronRotation }
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = stringResource(R.string.accounts_hold_profile_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .padding(horizontal = 6.dp)
                                    .liquidReveal(2, content),
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                AccountActionRow(
                                    icon = Icons.Rounded.ManageAccounts,
                                    text = stringResource(R.string.accounts_manage_short),
                                    tint = MaterialTheme.colorScheme.primary,
                                    onClick = {
                                        close()
                                        onOpenAccounts(AccountCenterRoute.Manager)
                                    },
                                    modifier = Modifier.liquidReveal(3, content),
                                )

                                AccountActionRow(
                                    icon = Icons.Rounded.Settings,
                                    text = stringResource(R.string.media_scanner_settings),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    onClick = {
                                        close()
                                        onSettingsClick()
                                    },
                                    modifier = Modifier.liquidReveal(3, content),
                                )
                            }
                        }
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AccountProfileRow(
    title: String,
    subtitle: String,
    avatarModel: Any?,
    fallbackIcon: ImageVector,
    iconTint: Color,
    isSelected: Boolean,
    selectedColor: Color,
    accentColor: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) selectedColor else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.3f),
        tonalElevation = 0.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    }
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (avatarModel != null) {
                    AsyncImage(
                        model = avatarModel,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Icon(
                        imageVector = fallbackIcon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.accounts_active_label),
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun AccountActionRow(
    icon: ImageVector,
    text: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
