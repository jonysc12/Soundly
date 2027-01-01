package com.soundly.ui.screens.accounts

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.soundly.feature.library.components.LocalMediaActionPreparation
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import com.soundly.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.data.model.Song
import com.soundly.home.ui.DetailDestination
import com.soundly.home.ui.HomeDetailMochiHost
import com.soundly.home.ui.rememberHomeDetailNavigator
import com.soundly.ui.navigation.DetailContainerTarget
import com.soundly.ui.navigation.consumePendingContainerTransformKey

private fun DetailDestination.accountRoute(): AccountCenterRoute.Detail? =
    (this as? DetailDestination.Account)?.let { decodeAccountRoute(it.route) as? AccountCenterRoute.Detail }

/** Account navigation shares Home's player and queue, and the detail bar of the tabs. */
@Composable
fun AccountCenterScreen(
    initialRoute: AccountCenterRoute,
    onClose: () -> Unit,
    backEnabled: Boolean = true,
    onPlaySong: ((Song, List<Song>) -> Unit)? = null,
    onPlayCollection: ((List<Song>, Boolean) -> Unit)? = null,
    onViewQueue: () -> Unit = {},
    onRouteChanged: (AccountCenterRoute) -> Unit = {},
) {
    val viewModel: AccountCenterViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navigation = rememberSaveable(saver = AccountCenterNavigation.Saver) {
        AccountCenterNavigation(listOf(initialRoute))
    }
    val stateHolder = rememberSaveableStateHolder()
    val details = rememberHomeDetailNavigator("account")
    val route = details.lastOrNull()?.accountRoute() ?: navigation.current
    val target = route.profileTarget ?: resolveActiveProfileTarget(uiState)
    LaunchedEffect(target) { viewModel.inspectProfile(target) }
    LaunchedEffect(route) { onRouteChanged(route) }
    val snackbar = remember { SnackbarHostState() }
    val errorMessage = stringResource(R.string.account_profile_action_error)
    LaunchedEffect(viewModel, errorMessage) {
        viewModel.errors.collect { snackbar.showSnackbar(errorMessage) }
    }

    val goBack: () -> Unit = { if (!navigation.back()) onClose() }
    BackHandler(enabled = backEnabled && details.isEmpty(), onBack = goBack)
    val playSong: (Song, List<Song>) -> Unit = { song, queue ->
        viewModel.useProfile(target) { (onPlaySong ?: viewModel::playSong)(song, queue) }
    }
    val playCollection: (List<Song>, Boolean) -> Unit = { queue, shuffled ->
        viewModel.useProfile(target) { (onPlayCollection ?: viewModel::playCollection)(queue, shuffled) }
    }
    val activate: (AccountProfileTarget) -> Unit = { selected ->
        viewModel.useProfile(selected) { navigation.open(AccountCenterRoute.Profile(selected)) }
    }
    val openDetail: (AccountDetailDestination) -> Unit = { destination ->
        // Detail actions (likes, playlists and downloads) operate on the active library.
        val transitionKey = consumePendingContainerTransformKey()
        val detail = encodeAccountRoute(AccountCenterRoute.Detail(target, destination))
        viewModel.useProfile(target) { details.open(DetailDestination.Account(detail, transitionKey)) }
    }

    CompositionLocalProvider(LocalMediaActionPreparation provides { action -> viewModel.useProfile(target, action) }) {
    Box(Modifier.fillMaxSize()) {
        HomeDetailMochiHost(
            navigator = details,
            avatar = null,
            backEnabled = backEnabled && details.isNotEmpty(),
            modifier = Modifier.fillMaxSize(),
            root = {
                AnimatedContent(
                    targetState = navigation.stack.toList(),
                    contentKey = { encodeAccountRoute(it.last()) },
                    transitionSpec = {
                        val forward = targetState.size > initialState.size
                        (slideInHorizontally(tween(260)) { if (forward) it else -it / 4 } + fadeIn())
                            .togetherWith(slideOutHorizontally(tween(260)) { if (forward) -it / 4 else it } + fadeOut())
                    },
                    label = "AccountCenterNavigation",
                ) { stack ->
                    val shown = stack.last()
                    stateHolder.SaveableStateProvider(encodeAccountRoute(shown)) {
                        val shownTarget = shown.profileTarget ?: resolveActiveProfileTarget(uiState)
                        val scoped = uiState.forProfile(shownTarget)
                        when (shown) {
                            AccountCenterRoute.Manager -> AccountsManagerScreen(
                                uiState = uiState,
                                onBack = goBack,
                                onOpenProfile = { navigation.open(AccountCenterRoute.Profile(it)) },
                                onActivateAccount = { activate(AccountProfileTarget.YouTubeAccount(it)) },
                                onActivateGuest = { activate(AccountProfileTarget.Guest) },
                                onActivateOffline = { activate(AccountProfileTarget.Offline) },
                                onRemoveAccount = viewModel::removeYouTubeAccount,
                                onSignOutAllAccounts = viewModel::signOutAllYouTubeAccounts,
                            )
                            is AccountCenterRoute.Profile -> UserProfileScreen(
                                target = shown.target,
                                uiState = scoped,
                                onBack = goBack,
                                onActivateAccount = { activate(AccountProfileTarget.YouTubeAccount(it)) },
                                onActivateGuest = { activate(AccountProfileTarget.Guest) },
                                onActivateOffline = { activate(AccountProfileTarget.Offline) },
                                onRemoveAccount = viewModel::removeYouTubeAccount,
                                onClearGuestData = viewModel::clearGuestPersonalData,
                                onChangeProfile = navigation::showManager,
                                onPlayCollection = playCollection,
                                onOpenContent = { navigation.open(AccountCenterRoute.Content(shown.target, it)) },
                            )
                            is AccountCenterRoute.Content -> ProfileContentScreen(
                                target = shown.target,
                                kind = shown.kind,
                                uiState = scoped,
                                onBack = goBack,
                                onPlaySong = playSong,
                                onOpenPlaylist = { openDetail(AccountDetailDestination.Playlist(it)) },
                                onRefreshPlaylists = { viewModel.refreshPlaylists(shown.target) },
                                onOpenArtist = { artist -> openDetail(AccountDetailDestination.Artist(
                                    cloudId = artist.id,
                                    name = artist.name,
                                    thumbnailUrl = artist.thumbnailUrl,
                                    url = "https://music.youtube.com/channel/" + artist.id,
                                )) },
                            )
                            is AccountCenterRoute.Detail -> Unit // Lives in the Mochi host, above these screens.
                        }
                    }
                }
            },
        ) { destination ->
            val shown = destination.accountRoute() ?: return@HomeDetailMochiHost
            DetailContainerTarget(key = destination.transitionKey) {
                AccountContentDetailScreen(
                    target = shown.target,
                    destination = shown.destination,
                    uiState = uiState.forProfile(shown.target),
                    onBack = details::pop,
                    onOpenDetail = openDetail,
                    onPlaySong = playSong,
                    onPlayCollection = playCollection,
                    onViewQueue = onViewQueue,
                    songsForPlaylist = viewModel::songsForPlaylist,
                )
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }
    }
}
