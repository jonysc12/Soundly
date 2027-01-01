package com.soundly.ui.screens.settings

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.soundly.R
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.feature.update.AppUpdateViewModel
import com.soundly.feature.update.UpdateCheck
import com.soundly.inicio.ui.LanguageSelectionScreen
import com.soundly.inicio.ui.MediaScannerScreen
import com.soundly.inicio.ui.ProfileScreen
import com.soundly.inicio.viewmodel.EditableProfileTarget
import com.soundly.player.vocal.VocalRefresh
import com.soundly.ui.componentes.FeatureInDevelopmentRequest
import com.soundly.ui.componentes.LocalFeatureInDevelopmentSheet
import com.soundly.ui.components.AboutProfileCache
import com.soundly.ui.screens.accounts.AccountCenterActivity
import com.soundly.ui.screens.accounts.AccountProfileTarget
import com.soundly.ui.screens.accounts.highResolutionProfileArtwork
import com.soundly.ui.screens.settings.pages.AudioOutputPage
import com.soundly.ui.screens.settings.pages.AudioPage
import com.soundly.ui.screens.settings.pages.AutoMixPage
import com.soundly.ui.screens.settings.pages.ConnectionPage
import com.soundly.ui.dynamicisland.DynamicIslandController
import com.soundly.ui.screens.settings.pages.DynamicIslandPage
import com.soundly.ui.screens.settings.pages.EqualizerPage
import com.soundly.ui.screens.settings.pages.GeneralPage
import com.soundly.ui.screens.settings.pages.HomeSettingsPage
import com.soundly.ui.screens.settings.pages.InterfacePage
import com.soundly.ui.screens.settings.pages.LyricsPage
import com.soundly.ui.screens.settings.pages.MiniPlayerAnimationsPage
import com.soundly.ui.screens.settings.pages.MiniPlayerStylePage
import com.soundly.ui.screens.settings.pages.SoundlyCoreAiSettingsPage
import com.soundly.ui.screens.settings.pages.SoundlySettingsPage
import com.soundly.ui.screens.settings.pages.PlayerAnimationsPage
import com.soundly.ui.screens.settings.pages.PlayerStylePage
import com.soundly.ui.screens.settings.pages.SafePlaybackPage
import com.soundly.ui.screens.settings.pages.SoundCloudSettingsPage
import com.soundly.ui.screens.settings.pages.StoragePage
import com.soundly.ui.screens.settings.pages.VisualEffectsPage
import com.soundly.ui.screens.settings.pages.ThemeSettingsPage
import com.soundly.ui.screens.settings.pages.VocalRemovalPage
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.SoundlyWindowHost
import com.soundly.ui.theme.configureSoundlyWindowEdgeToEdge
import com.soundly.viewmodel.HomeScreenViewModel
import com.soundly.viewmodel.HomeUiState
import dagger.hilt.android.AndroidEntryPoint
import ui.feice.mochi.basic.MochiBadgedBox
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiSearchBar
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiLargeTitleScaffold
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.shape.MochiCapsule
import javax.inject.Inject

@AndroidEntryPoint
class Settings : androidx.appcompat.app.AppCompatActivity() {

    @Inject
    lateinit var userSettingsRepository: UserSettingsRepository

    @Inject
    lateinit var audioSettingsRepository: AudioSettingsRepository

    @Inject
    lateinit var dynamicIslandController: DynamicIslandController

    private var maxPerformanceActive = false

    override fun onStart() {
        super.onStart()
        if (maxPerformanceActive) {
            VocalRefresh.apply(window, window.decorView, true)
        }
    }

    override fun onResume() {
        super.onResume()
        dynamicIslandController.onInAppHostResumed()
    }

    override fun onPause() {
        dynamicIslandController.onInAppHostPaused()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        configureSoundlyWindowEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SoundlyWindowHost(
                userSettingsRepository = userSettingsRepository,
                audioSettingsRepository = audioSettingsRepository,
                dynamicIslandController = dynamicIslandController,
                onMaxPerformanceChanged = { maxPerformanceActive = it },
            ) {
                SettingsScreen(
                    initialSection = intent.getStringExtra("initial_section"),
                    onBack = { finish() },
                )
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    homeViewModel: HomeScreenViewModel = hiltViewModel(),
    updateViewModel: AppUpdateViewModel = hiltViewModel(),
    initialSection: String? = null,
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val showFeatureInDevelopment = LocalFeatureInDevelopmentSheet.current
    val dynamicIslandTitle = stringResource(R.string.dynamic_island_title)
    LaunchedEffect(initialSection) {
        when (initialSection) {
            "app_mode" -> viewModel.navigateTo(SettingsSection.AppModeSelection)
            "profile" -> viewModel.navigateTo(SettingsSection.Profile)
            "guest_profile" -> viewModel.navigateTo(SettingsSection.GuestProfile)
            "scan" -> viewModel.navigateTo(SettingsSection.Scan)
            "vocal_removal" -> viewModel.navigateTo(SettingsSection.VocalRemoval)
            "audio_output" -> viewModel.navigateTo(SettingsSection.AudioOutput)
            "visual_effects" -> viewModel.navigateTo(SettingsSection.VisualEffects)
            "soundly" -> viewModel.navigateTo(SettingsSection.Soundly)
            "soundly_core_ai" -> viewModel.navigateTo(SettingsSection.SoundlyCoreAi)
            "dynamic_island" -> showFeatureInDevelopment(
                FeatureInDevelopmentRequest(
                    featureName = dynamicIslandTitle,
                    icon = Icons.Rounded.AutoAwesome,
                )
            )
        }
    }
    LaunchedEffect(context) {
        delay(450L)
        updateViewModel.checkForUpdate(force = false)
        runCatching { AboutProfileCache.warmUp(context) }
    }
    val currentSection by viewModel.currentSection.collectAsStateWithLifecycle()
    val appMode by viewModel.appMode.collectAsStateWithLifecycle()
    val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    val updateCheck by updateViewModel.check.collectAsStateWithLifecycle()
    val availableUpdateVersion = (updateCheck as? UpdateCheck.Available)?.release?.tag
    val navigateToSection = remember(viewModel) { { section: SettingsSection -> viewModel.navigateTo(section) } }
    val handleBack = remember(viewModel) { { viewModel.handleBack(); Unit } }

    SettingsScreenContent(
        currentSection = currentSection,
        appMode = appMode,
        homeUiState = homeUiState,
        availableUpdateVersion = availableUpdateVersion,
        searchQueryFlow = viewModel.searchQuery,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onBack = onBack,
        onNavigate = navigateToSection,
        onHandleBack = handleBack,
        repository = viewModel.repository
    )
}

@Composable
internal fun SettingsScreenContent(
    currentSection: SettingsSection,
    appMode: AppMode,
    homeUiState: HomeUiState,
    availableUpdateVersion: String? = null,
    searchQuery: String = "",
    searchQueryFlow: StateFlow<String>? = null,
    onSearchQueryChange: (String) -> Unit = {},
    onOpenProfile: ((AccountProfileTarget) -> Unit)? = null,
    onBack: () -> Unit,
    onNavigate: (SettingsSection) -> Unit,
    onHandleBack: () -> Unit,
    repository: MusicRepository? = null
) {
    val context = LocalContext.current
    val mochiNav = rememberMochiNavigator(currentSection.routeKey())
    val currentSectionState by rememberUpdatedState(currentSection)
    val onHandleBackState by rememberUpdatedState(onHandleBack)
    val onNavigateState by rememberUpdatedState(onNavigate)

    LaunchedEffect(currentSection) {
        val target = currentSection.routeKey()
        if (mochiNav.current != target) {
            if (target == SettingsSection.Main.routeKey()) {
                while (mochiNav.canPop) mochiNav.pop()
            } else if (mochiNav.backStack.size > 1 && mochiNav.backStack[mochiNav.backStack.lastIndex - 1] == target) {
                mochiNav.pop()
            } else {
                mochiNav.push(target)
            }
        }
    }

    LaunchedEffect(mochiNav) {
        snapshotFlow { mochiNav.backStack.toList() }.collect { stack ->
            val top = sectionFromRoute(stack.last())
            if (top != currentSectionState) {
                if (top == SettingsSection.Main) {
                    onNavigateState(SettingsSection.Main)
                } else {
                    onHandleBackState()
                }
            }
        }
    }

    val pushSection: (SettingsSection) -> Unit = remember(mochiNav, onNavigate) {
        { target ->
            if (mochiNav.current != target.routeKey()) {
                mochiNav.push(target.routeKey())
            }
            onNavigate(target)
        }
    }
    val popSection: () -> Unit = remember(mochiNav, onHandleBack, onBack) {
        {
            if (mochiNav.pop()) {
                onHandleBack()
            } else {
                onBack()
            }
        }
    }
    val routeTitleResolver: (String) -> String = remember(context) {
        { route -> context.getString(sectionFromRoute(route).titleRes) }
    }

    CompositionLocalProvider(LocalSettingsRouteTitle provides routeTitleResolver) {
        MochiNavHost(
            navigator = mochiNav,
            modifier = Modifier.fillMaxSize(),
        ) { route ->
            when (sectionFromRoute(route)) {
                SettingsSection.Main -> {
                    val editOffline = remember(pushSection) { { pushSection(SettingsSection.Profile) } }
                    val editGuest = remember(pushSection) { { pushSection(SettingsSection.GuestProfile) } }
                    MainSettingsSection(
                        onBack = onBack,
                        onEditOfflineProfile = editOffline,
                        onEditGuestProfile = editGuest,
                        onOpenProfile = onOpenProfile,
                        onNavigate = pushSection,
                        appMode = appMode,
                        homeUiState = homeUiState,
                        availableUpdateVersion = availableUpdateVersion,
                        searchQuery = searchQuery,
                        searchQueryFlow = searchQueryFlow,
                        onSearchQueryChange = onSearchQueryChange,
                    )
                }

                SettingsSection.AppModeSelection -> {
                    com.soundly.inicio.ui.AppModeSelectionScreen(
                        onNext = { popSection() },
                        onNavigateBack = popSection,
                    )
                }

                SettingsSection.Profile -> ProfileScreen(
                    onProfileCreated = popSection,
                    onBack = popSection,
                    profileTarget = EditableProfileTarget.OFFLINE,
                    isEditMode = true,
                )

                SettingsSection.GuestProfile -> ProfileScreen(
                    onProfileCreated = popSection,
                    onBack = popSection,
                    profileTarget = EditableProfileTarget.GUEST,
                    isEditMode = true,
                )

                SettingsSection.Scan -> {
                    if (repository != null) {
                        MediaScannerScreen(
                            onBack = popSection,
                            onScanConfirmed = popSection,
                            repository = repository
                        )
                    }
                }

                SettingsSection.General -> {
                    val activeSavedAccount = remember(homeUiState.savedAccounts, homeUiState.activeAccountId) {
                        homeUiState.savedAccounts.firstOrNull { it.id == homeUiState.activeAccountId }
                            ?: homeUiState.savedAccounts.firstOrNull()
                    }
                    val generalAppModeDesc = when {
                        appMode == AppMode.OFFLINE -> stringResource(R.string.app_mode_offline_title)
                        homeUiState.isGuestMode -> stringResource(R.string.app_mode_guest_title)
                        else -> listOfNotNull(
                            stringResource(R.string.app_mode_online_title),
                            homeUiState.ytProfile?.name?.takeIf(String::isNotBlank)
                                ?: activeSavedAccount?.name?.takeIf(String::isNotBlank),
                        ).joinToString(" · ")
                    }
                    GeneralPage(
                        onBack = popSection,
                        onLanguageClick = { pushSection(SettingsSection.Language) },
                        onSoundCloudClick = { pushSection(SettingsSection.SoundCloud) },
                        onAppModeClick = { pushSection(SettingsSection.AppModeSelection) },
                        appModeDescription = generalAppModeDesc,
                    )
                }

                SettingsSection.Soundly -> SoundlySettingsPage(
                    onBack = popSection,
                    onOpenSoundlyCloud = { pushSection(SettingsSection.SoundCloud) },
                    onOpenSoundlyCoreAi = { pushSection(SettingsSection.SoundlyCoreAi) },
                )

                SettingsSection.SoundCloud -> SoundCloudSettingsPage(onBack = popSection)

                SettingsSection.SoundlyCoreAi -> SoundlyCoreAiSettingsPage(onBack = popSection)

                SettingsSection.Storage -> StoragePage(navigator = mochiNav, onBack = popSection)

                SettingsSection.Audio -> AudioPage(
                    onBack = popSection,
                    onEqualizerClick = { pushSection(SettingsSection.Equalizer) },
                    onConnectionClick = { pushSection(SettingsSection.Connection) },
                    onSafePlaybackClick = { pushSection(SettingsSection.SafePlayback) },
                    onAutoMixClick = { pushSection(SettingsSection.AutoMix) },
                    onVocalRemovalClick = { pushSection(SettingsSection.VocalRemoval) },
                    onAudioOutputClick = { pushSection(SettingsSection.AudioOutput) },
                )

                SettingsSection.AudioOutput -> AudioOutputPage(
                    onBack = popSection
                )

                SettingsSection.AutoMix -> AutoMixPage(
                    onBack = popSection
                )

                SettingsSection.VocalRemoval -> VocalRemovalPage(
                    onBack = popSection
                )

                SettingsSection.SafePlayback -> {
                    SafePlaybackPage(
                        onBack = popSection,
                        viewModel = hiltViewModel()
                    )
                }

                SettingsSection.Connection -> ConnectionPage(
                    onBack = popSection
                )

                SettingsSection.Equalizer -> EqualizerPage(
                    onBack = popSection
                )

                SettingsSection.Interface -> {
                    val showFeatureInDevelopment = LocalFeatureInDevelopmentSheet.current
                    val dynamicIslandTitle = stringResource(R.string.dynamic_island_title)
                    InterfacePage(
                        onBack = popSection,
                        onThemeClick = { pushSection(SettingsSection.Theme) },
                        onVisualEffectsClick = { pushSection(SettingsSection.VisualEffects) },
                        onDynamicIslandClick = {
                            showFeatureInDevelopment(
                                FeatureInDevelopmentRequest(
                                    featureName = dynamicIslandTitle,
                                    icon = Icons.Rounded.AutoAwesome,
                                )
                            )
                        },
                        onPlayerClick = { pushSection(SettingsSection.Player) },
                        onMiniPlayerClick = { pushSection(SettingsSection.MiniPlayer) },
                        onHomeSettingsClick = { pushSection(SettingsSection.Home) },
                        onLyricsClick = { pushSection(SettingsSection.Lyrics) }
                    )
                }

                SettingsSection.DynamicIsland -> DynamicIslandPage(
                    onBack = popSection
                )

                SettingsSection.Theme -> ThemeSettingsPage(
                    onBack = popSection,
                    onFontClick = { pushSection(SettingsSection.FontSelection) }
                )

                SettingsSection.VisualEffects -> VisualEffectsPage(
                    onBack = popSection
                )

                SettingsSection.FontSelection -> {
                    val interfaceViewModel: com.soundly.ui.screens.settings.pages.InterfaceViewModel = hiltViewModel()
                    val fontMode by interfaceViewModel.fontMode.collectAsStateWithLifecycle()
                    com.soundly.inicio.ui.FontSelectionScreen(
                        currentFont = fontMode,
                        onFontSelected = { interfaceViewModel.setFontMode(it) },
                        onBack = popSection,
                        onContinue = popSection,
                        onCustomFontImported = { interfaceViewModel.notifyCustomFontImported() }
                    )
                }

                SettingsSection.Language -> LanguageSelectionScreen(
                    onLanguageSelected = popSection,
                    onBack = popSection,
                )

                SettingsSection.Lyrics -> LyricsPage(
                    onBack = popSection
                )

                SettingsSection.Home -> HomeSettingsPage(
                    onBack = popSection
                )

                SettingsSection.Player -> MiniPlayerAnimationsPage(
                    onBack = popSection,
                    onAnimationsClick = { pushSection(SettingsSection.PlayerAnimations) },
                    onStyleClick = { pushSection(SettingsSection.PlayerStyle) }
                )

                SettingsSection.MiniPlayer -> MiniPlayerStylePage(
                    onBack = popSection
                )

                SettingsSection.PlayerAnimations -> PlayerAnimationsPage(
                    onBack = popSection
                )

                SettingsSection.PlayerStyle -> PlayerStylePage(
                    onBack = popSection
                )
            }
        }
    }
}

@Composable
private fun MainSettingsSection(
    onBack: () -> Unit,
    onEditOfflineProfile: () -> Unit,
    onEditGuestProfile: () -> Unit,
    onOpenProfile: ((AccountProfileTarget) -> Unit)? = null,
    onNavigate: (SettingsSection) -> Unit,
    appMode: AppMode,
    homeUiState: HomeUiState,
    availableUpdateVersion: String? = null,
    searchQuery: String,
    searchQueryFlow: StateFlow<String>? = null,
    onSearchQueryChange: (String) -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    val activeSavedAccount = remember(homeUiState.savedAccounts, homeUiState.activeAccountId) {
        homeUiState.savedAccounts.firstOrNull { it.id == homeUiState.activeAccountId }
            ?: homeUiState.savedAccounts.firstOrNull()
    }
    val activeProfileTarget: AccountProfileTarget = when {
        appMode == AppMode.OFFLINE -> AccountProfileTarget.Offline
        homeUiState.isGuestMode -> AccountProfileTarget.Guest
        else -> AccountProfileTarget.YouTubeAccount(
            homeUiState.activeAccountId ?: activeSavedAccount?.id
        )
    }
    val canEditProfile = activeProfileTarget == AccountProfileTarget.Offline ||
        activeProfileTarget == AccountProfileTarget.Guest

    val profileDisplayName = when (activeProfileTarget) {
        AccountProfileTarget.Offline ->
            homeUiState.username.ifBlank { stringResource(R.string.app_mode_offline_title) }
        AccountProfileTarget.Guest ->
            homeUiState.guestUsername.ifBlank { stringResource(R.string.app_mode_guest_title) }
        is AccountProfileTarget.YouTubeAccount ->
            homeUiState.ytProfile?.name?.takeIf { it.isNotBlank() }
                ?: activeSavedAccount?.name?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.profile_yt_unauth_title)
    }

    val profileAvatarModel: Any? = when (activeProfileTarget) {
        AccountProfileTarget.Offline -> homeUiState.imageUri
        AccountProfileTarget.Guest -> homeUiState.guestImageUri
        is AccountProfileTarget.YouTubeAccount ->
            highResolutionProfileArtwork(
                homeUiState.ytProfile?.avatarUrl?.takeIf { it.isNotBlank() }
                    ?: activeSavedAccount?.avatarUrl?.takeIf { it.isNotBlank() }
            )
    }

    val profileLastUpdated: Long = when (activeProfileTarget) {
        AccountProfileTarget.Offline -> homeUiState.lastUpdated
        AccountProfileTarget.Guest -> homeUiState.guestLastUpdated
        is AccountProfileTarget.YouTubeAccount -> 0L
    }

    val profileFallbackIcon = when (activeProfileTarget) {
        AccountProfileTarget.Offline -> Icons.Rounded.Person
        AccountProfileTarget.Guest -> Icons.Rounded.AutoAwesome
        is AccountProfileTarget.YouTubeAccount -> Icons.Rounded.Cloud
    }

    val openViewProfile = remember(onOpenProfile, activeProfileTarget, context) {
        {
            if (onOpenProfile != null) {
                onOpenProfile(activeProfileTarget)
            } else {
                context.startActivity(AccountCenterActivity.createProfileIntent(context, activeProfileTarget))
            }
        }
    }
    val openEditProfile = remember(activeProfileTarget, onEditOfflineProfile, onEditGuestProfile) {
        {
            when (activeProfileTarget) {
                AccountProfileTarget.Offline -> onEditOfflineProfile()
                AccountProfileTarget.Guest -> onEditGuestProfile()
                is AccountProfileTarget.YouTubeAccount -> Unit
            }
        }
    }

    val onlineModeTitle = stringResource(R.string.app_mode_online_title)
    val offlineModeTitle = stringResource(R.string.app_mode_offline_title)
    val guestModeTitle = stringResource(R.string.app_mode_guest_title)
    val appModeDescription = remember(
        appMode,
        homeUiState.isGuestMode,
        homeUiState.ytProfile,
        activeSavedAccount,
        onlineModeTitle,
        offlineModeTitle,
        guestModeTitle,
    ) {
        when {
            appMode == AppMode.OFFLINE -> offlineModeTitle
            homeUiState.isGuestMode -> guestModeTitle
            else -> {
                val accountName = homeUiState.ytProfile?.name?.takeIf(String::isNotBlank)
                    ?: activeSavedAccount?.name?.takeIf(String::isNotBlank)
                if (accountName != null) "$onlineModeTitle · $accountName" else onlineModeTitle
            }
        }
    }
    val onManageAccounts = remember(context) {
        { context.startActivity(AccountCenterActivity.createManageIntent(context)) }
    }

    val featureCatalog = rememberSettingsFeatureCatalog(
        appModeDescription = appModeDescription,
        profileDisplayName = profileDisplayName,
        canEditProfile = canEditProfile,
        availableUpdateVersion = availableUpdateVersion,
        onNavigate = onNavigate,
        onManageAccounts = onManageAccounts,
        onViewProfile = openViewProfile,
        onEditProfile = openEditProfile,
    )

    MochiLargeTitleScaffold(
        title = stringResource(R.string.settings_title),
        background = MaterialTheme.colorScheme.background,
        navigationIcon = {
            MochiBackButton(onClick = onBack)
        },
        searchBar = {
            val queryInBar by if (searchQueryFlow != null) {
                searchQueryFlow.collectAsStateWithLifecycle()
            } else {
                rememberUpdatedState(searchQuery)
            }
            MochiSearchBar(
                query = queryInBar,
                onQueryChange = onSearchQueryChange,
                placeholder = stringResource(R.string.search_title),
                cancelText = stringResource(R.string.button_cancel),
                height = 48.dp,
                onSearch = { focusManager.clearFocus() },
                onCancel = { onSearchQueryChange("") },
            )
        },
        contentSpacing = 16.dp,
    ) {
        SettingsCatalogContent(
            featureCatalog = featureCatalog,
            searchQuery = searchQuery,
            searchQueryFlow = searchQueryFlow,
            profileDisplayName = profileDisplayName,
            profileAvatarModel = profileAvatarModel,
            profileLastUpdated = profileLastUpdated,
            profileFallbackIcon = profileFallbackIcon,
            onViewProfile = openViewProfile,
        )
    }
}

@Composable
private fun SettingsCatalogContent(
    featureCatalog: List<SettingsFeatureEntry>,
    searchQuery: String,
    searchQueryFlow: StateFlow<String>?,
    profileDisplayName: String,
    profileAvatarModel: Any?,
    profileLastUpdated: Long,
    profileFallbackIcon: ImageVector,
    onViewProfile: () -> Unit,
) {
    val activeSearchQuery by if (searchQueryFlow != null) {
        searchQueryFlow.collectAsStateWithLifecycle()
    } else {
        rememberUpdatedState(searchQuery)
    }
    val isSearching = activeSearchQuery.isNotBlank()
    val groupedItems = remember(featureCatalog, activeSearchQuery) {
        filterSettingsFeatures(featureCatalog, activeSearchQuery)
    }

    if (!isSearching) {
        SettingsProfileCard(
            displayName = profileDisplayName,
            avatarModel = profileAvatarModel,
            avatarVersion = profileLastUpdated,
            fallbackIcon = profileFallbackIcon,
            onViewProfile = onViewProfile,
        )
    }

    if (isSearching && groupedItems.isEmpty()) {
        MochiListCard(
            colors = MochiListDefaults.colors(container = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            MochiEmptyState(
                title = stringResource(R.string.search_no_results_title, activeSearchQuery.trim()),
                message = stringResource(R.string.search_no_results_desc),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(32.dp)
                    )
                },
            )
        }
    } else {
        groupedItems.forEach { group ->
            key(group.firstOrNull()?.id ?: group.hashCode()) {
                SettingsGroupCard(entries = group)
            }
        }
    }
}

@Composable
private fun SettingsProfileCard(
    displayName: String,
    avatarModel: Any?,
    avatarVersion: Long,
    fallbackIcon: ImageVector,
    onViewProfile: () -> Unit,
) {
    val context = LocalContext.current

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = Color.Transparent,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .mochiPressDeform(scale = 0.97f)
            .clip(MaterialTheme.shapes.extraLarge)
            .clickable(onClick = onViewProfile)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                modifier = Modifier.size(60.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    var imageFailed by remember(avatarModel, avatarVersion) { mutableStateOf(false) }
                    if (avatarModel != null && !imageFailed) {
                        val request = remember(context, avatarModel, avatarVersion) {
                            ImageRequest.Builder(context)
                                .data(avatarModel)
                                .crossfade(true)
                                .apply {
                                    if (avatarVersion > 0L) {
                                        memoryCacheKey("${avatarModel}_${avatarVersion}")
                                        diskCacheKey("${avatarModel}_${avatarVersion}")
                                    }
                                }
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = stringResource(R.string.cd_profile_image),
                            contentScale = ContentScale.Crop,
                            onError = { imageFailed = true },
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = stringResource(R.string.cd_profile_image_placeholder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.user_header_greeting, displayName),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(entries: List<SettingsFeatureEntry>) {
    val deformScale = if (entries.size == 1) 0.97f else 0.98f
    MochiListCard(
        modifier = Modifier.mochiPressDeform(scale = deformScale),
        colors = MochiListDefaults.colors(container = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        entries.forEach { entry ->
            key(entry.id) {
                MochiListRow(
                title = entry.title,
                subtitle = entry.description,
                modifier = if (entry.isDisabled) Modifier.graphicsLayer { alpha = 0.55f } else Modifier,
                leading = {
                    MochiBadgedBox(badge = if (entry.badgeText != null && !entry.isDisabled) "" else null) {
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                status = if (entry.badgeText != null) {
                    {
                        Surface(
                            shape = MochiCapsule,
                            color = if (entry.isDisabled) {
                                MaterialTheme.colorScheme.surfaceVariant
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                        ) {
                            Text(
                                text = entry.badgeText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = if (entry.isDisabled) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                } else {
                    null
                },
                leadingStyle = MochiListLeadingStyle.Symbol,
                chevron = true,
                onClick = entry.onClick,
            )
            }
        }
    }
}

private fun SettingsSection.routeKey(): String = when (this) {
    SettingsSection.Main -> "main"
    SettingsSection.Profile -> "profile"
    SettingsSection.GuestProfile -> "guest_profile"
    SettingsSection.Scan -> "scan"
    SettingsSection.Audio -> "audio"
    SettingsSection.AudioOutput -> "audio_output"
    SettingsSection.Equalizer -> "equalizer"
    SettingsSection.AutoMix -> "automix"
    SettingsSection.VocalRemoval -> "vocal_removal"
    SettingsSection.General -> "general"
    SettingsSection.Soundly -> "soundly"
    SettingsSection.SoundCloud -> "soundcloud"
    SettingsSection.SoundlyCoreAi -> "soundly_core_ai"
    SettingsSection.Storage -> "storage"
    SettingsSection.Interface -> "interface"
    SettingsSection.DynamicIsland -> "dynamic_island"
    SettingsSection.Theme -> "theme"
    SettingsSection.VisualEffects -> "visual_effects"
    SettingsSection.Home -> "home"
    SettingsSection.Player -> "player"
    SettingsSection.MiniPlayer -> "mini_player"
    SettingsSection.PlayerAnimations -> "player_animations"
    SettingsSection.PlayerStyle -> "player_style"
    SettingsSection.Lyrics -> "lyrics"
    SettingsSection.Connection -> "connection"
    SettingsSection.SafePlayback -> "safe_playback"
    SettingsSection.Language -> "language"
    SettingsSection.FontSelection -> "font_selection"
    SettingsSection.AppModeSelection -> "app_mode"
}

private fun sectionFromRoute(route: String): SettingsSection = when (route) {
    "profile" -> SettingsSection.Profile
    "guest_profile" -> SettingsSection.GuestProfile
    "scan" -> SettingsSection.Scan
    "audio" -> SettingsSection.Audio
    "audio_output" -> SettingsSection.AudioOutput
    "equalizer" -> SettingsSection.Equalizer
    "automix" -> SettingsSection.AutoMix
    "vocal_removal" -> SettingsSection.VocalRemoval
    "general" -> SettingsSection.General
    "soundly" -> SettingsSection.Soundly
    "soundcloud" -> SettingsSection.SoundCloud
    "soundly_core_ai" -> SettingsSection.SoundlyCoreAi
    "storage" -> SettingsSection.Storage
    "interface" -> SettingsSection.Interface
    "dynamic_island" -> SettingsSection.DynamicIsland
    "theme" -> SettingsSection.Theme
    "visual_effects" -> SettingsSection.VisualEffects
    "home" -> SettingsSection.Home
    "player" -> SettingsSection.Player
    "mini_player" -> SettingsSection.MiniPlayer
    "player_animations" -> SettingsSection.PlayerAnimations
    "player_style" -> SettingsSection.PlayerStyle
    "lyrics" -> SettingsSection.Lyrics
    "connection" -> SettingsSection.Connection
    "safe_playback" -> SettingsSection.SafePlayback
    "language" -> SettingsSection.Language
    "font_selection" -> SettingsSection.FontSelection
    "app_mode" -> SettingsSection.AppModeSelection
    else -> SettingsSection.Main
}

@Preview(showBackground = true)
@Composable
fun SettingsScreenPreview() {
    SoundlyTheme {
        SettingsScreenContent(
            currentSection = SettingsSection.Main,
            appMode = AppMode.ONLINE,
            homeUiState = HomeUiState(username = "Preview User", isGuestMode = true),
            onBack = {},
            onNavigate = {},
            onHandleBack = {},
        )
    }
}
