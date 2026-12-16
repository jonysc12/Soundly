package com.soundly.ui.screens.accounts

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.YouTubeProfile
import com.soundly.data.local.PlayHistoryEntity
import com.soundly.data.model.LibraryCatalog
import com.soundly.data.model.Playlist
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.PROFILE_SCOPE_GUEST
import com.soundly.data.repository.PROFILE_SCOPE_OFFLINE
import com.soundly.data.repository.SavedYouTubeAccount
import com.soundly.data.repository.SubscriptionRepository
import com.soundly.data.repository.TasteProfileRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.inicio.data.ProfilePreferences
import com.soundly.player.PlaybackManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject

private data class AccountSettingsSnapshot(
    val appMode: AppMode,
    val cloudEnabled: Boolean,
    val savedAccounts: List<SavedYouTubeAccount>,
    val activeAccountId: String?,
    val isGuestMode: Boolean,
)

private data class ScopedMetricsSnapshot(
    val target: AccountProfileTarget? = null,
    val stats: UserProfileStats = UserProfileStats(),
    val recentTracks: List<Song> = emptyList(),
    val topTracks: List<Song> = emptyList(),
    val favoriteSongs: List<Song> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val subscriptions: List<ArtistSubscription> = emptyList(),
)

/**
 * Coordina el centro de cuentas ([AccountsManagerScreen]) y la vista de perfil completo
 * ([UserProfileScreen]) observando de manera aislada los datos de escucha del perfil inspeccionado.
 */
@HiltViewModel
class AccountCenterViewModel @Inject constructor(
    private val application: Application,
    private val userSettingsRepository: UserSettingsRepository,
    private val musicRepository: MusicRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val tasteProfileRepository: TasteProfileRepository,
    private val cloudRepository: CloudRepository,
    private val playbackManager: PlaybackManager,
) : ViewModel() {

    private val activeYtProfile = MutableStateFlow<YouTubeProfile?>(null)
    private val inspectedTarget = MutableStateFlow<AccountProfileTarget>(AccountProfileTarget.Guest)
    private val profileActionMutex = Mutex()
    private val actionErrors = Channel<Unit>(Channel.BUFFERED)
    val errors = actionErrors.receiveAsFlow()

    private val accountSettingsFlow = combine(
        userSettingsRepository.appModeFlow,
        userSettingsRepository.cloudEnabledFlow,
        userSettingsRepository.savedYouTubeAccountsFlow,
        userSettingsRepository.activeCloudAccountIdFlow,
        userSettingsRepository.isGuestCloudFlow,
    ) { mode, cloudEnabled, accounts, activeId, isGuest ->
        AccountSettingsSnapshot(
            appMode = mode,
            cloudEnabled = cloudEnabled,
            savedAccounts = accounts,
            activeAccountId = activeId,
            isGuestMode = isGuest,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val inspectedMetricsFlow: Flow<ScopedMetricsSnapshot> = combine(
        inspectedTarget,
        accountSettingsFlow,
    ) { target, settings -> target to settings }.flatMapLatest { (target, settings) ->
        observeMetricsForTarget(target, settings)
    }

    private fun observeMetricsForTarget(
        target: AccountProfileTarget,
        settings: AccountSettingsSnapshot,
    ): Flow<ScopedMetricsSnapshot> {
        val scopeKey = AccountProfileTargetCodec.scopeKeyFor(target)
            ?: return flowOf(ScopedMetricsSnapshot(target = target))

        val isCurrentActiveRemoteYt = target is AccountProfileTarget.YouTubeAccount &&
            settings.appMode == AppMode.ONLINE &&
            !settings.isGuestMode &&
            scopeKey == settings.activeAccountId

        val playlistsFlow = musicRepository.observePlaylistsForProfile(scopeKey)
        val favoriteSongsFlow = musicRepository.observeResolvedFavoriteSongs(
            profileId = scopeKey,
            includeActiveRemoteLikes = isCurrentActiveRemoteYt,
        )

        val subscriptionsFlow: Flow<List<ArtistSubscription>> = when (scopeKey) {
            PROFILE_SCOPE_OFFLINE -> flowOf(emptyList())
            PROFILE_SCOPE_GUEST -> subscriptionRepository.observeSubscriptionsForScope(null)
            else -> subscriptionRepository.observeSubscriptionsForScope(scopeKey)
        }

        val tasteFlow: Flow<LocalTasteProfile> = tasteProfileRepository.observeTasteProfileForScope(
            profileId = scopeKey,
            includeSubscriptions = scopeKey != PROFILE_SCOPE_OFFLINE,
            accountIdOrNull = scopeKey.takeUnless {
                it == PROFILE_SCOPE_GUEST || it == PROFILE_SCOPE_OFFLINE
            },
        )

        return combine(
            combine(
                musicRepository.observePlayHistory(scopeKey),
                favoriteSongsFlow,
                musicRepository.observeFavoriteArtistIds(scopeKey),
                playlistsFlow,
                musicRepository.libraryCatalogFlow,
            ) { history, favSongs, favArtists, playlists, catalog ->
                listOf<Any>(history, favSongs, favArtists, playlists, catalog)
            },
            subscriptionsFlow,
            tasteFlow,
            musicRepository.observeRecentSongs(scopeKey, limit = Int.MAX_VALUE),
            musicRepository.observeTopSongs(scopeKey, limit = 40),
        ) { baseList, subs, taste, recent, top ->
            @Suppress("UNCHECKED_CAST")
            val history = baseList[0] as List<PlayHistoryEntity>
            @Suppress("UNCHECKED_CAST")
            val favSongs = baseList[1] as List<Song>
            @Suppress("UNCHECKED_CAST")
            val favArtists = baseList[2] as Set<Long>
            @Suppress("UNCHECKED_CAST")
            val playlists = baseList[3] as List<Playlist>
            val catalog = baseList[4] as LibraryCatalog

            ScopedMetricsSnapshot(
                target = target,
                stats = UserProfileStatsBuilder.build(
                    playHistory = history,
                    favoriteSongIds = favSongs.map { it.id }.toSet(),
                    favoriteArtistIds = favArtists,
                    playlistsCount = playlists.size,
                    subscriptions = subs,
                    localSongsCount = catalog.songs.size,
                    localAlbumsCount = catalog.albums.size,
                    tasteProfile = taste,
                ),
                recentTracks = recent,
                topTracks = top,
                favoriteSongs = favSongs,
                playlists = playlists,
                subscriptions = subs,
            )
        }
    }

    val uiState: StateFlow<AccountCenterUiState> = combine(
        accountSettingsFlow,
        combine(
            ProfilePreferences.getProfileFlow(application),
            ProfilePreferences.getGuestProfileFlow(application),
        ) { local, guest -> local to guest },
        activeYtProfile,
        musicRepository.libraryCatalogFlow,
        combine(inspectedMetricsFlow, musicRepository.accountPlaylistLoading) { metrics, loading -> metrics to loading },
    ) { accountSnap, (localProfile, guestProfile), ytProfile, catalog, content ->
        val metrics = content.first
        AccountCenterUiState(
            contentTarget = metrics.target,
            isProfileLoading = false,
            isPlaylistsLoading = AccountProfileTargetCodec.scopeKeyFor(inspectedTarget.value) in content.second,
            appMode = accountSnap.appMode,
            cloudEnabled = accountSnap.cloudEnabled,
            isGuestMode = accountSnap.isGuestMode,
            savedAccounts = accountSnap.savedAccounts,
            activeAccountId = accountSnap.activeAccountId,
            activeYtProfile = ytProfile,
            localUsername = localProfile.first,
            localAvatarUri = localProfile.second,
            localLastUpdated = localProfile.third,
            guestUsername = guestProfile.first,
            guestAvatarUri = guestProfile.second,
            guestLastUpdated = guestProfile.third,
            localSongsCount = catalog.songs.size,
            stats = metrics.stats,
            recentTracks = metrics.recentTracks,
            topTracks = metrics.topTracks,
            favoriteSongs = metrics.favoriteSongs,
            playlists = metrics.playlists,
            subscriptions = metrics.subscriptions,
            librarySongs = catalog.songs,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountCenterUiState(),
    )

    init {
        viewModelScope.launch {
            userSettingsRepository.activeYouTubeAccountFlow.collect { account ->
                activeYtProfile.value = account?.let { YouTubeProfile(it.name, it.avatarUrl, it.email) }
            }
        }
    }

    fun inspectProfile(target: AccountProfileTarget) {
        inspectedTarget.value = target
    }

    fun refreshPlaylists(target: AccountProfileTarget) {
        val id = (target as? AccountProfileTarget.YouTubeAccount)?.accountId ?: return
        useProfile(target) { viewModelScope.launch { musicRepository.refreshAccountPlaylists(id, forceRefresh = true) } }
    }

    fun songsForPlaylist(target: AccountProfileTarget, playlistId: String): Flow<List<Song>> =
        AccountProfileTargetCodec.scopeKeyFor(target)?.let {
            musicRepository.observeSongsInPlaylist(it, playlistId)
        } ?: flowOf(emptyList())

    /** Mode and session are selected together before media actions reach the shared player. */
    fun useProfile(target: AccountProfileTarget, onReady: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                profileActionMutex.withLock {
                    when (target) {
                        is AccountProfileTarget.YouTubeAccount -> {
                            val id = requireNotNull(target.accountId)
                            check(userSettingsRepository.savedYouTubeAccountsFlow.first().any { it.id == id })
                            if (userSettingsRepository.appModeFlow.first() != AppMode.ONLINE ||
                                userSettingsRepository.activeCloudAccountIdFlow.first() != id) {
                                userSettingsRepository.switchToYouTubeAccount(id)
                            }
                        }
                        AccountProfileTarget.Guest -> if (!userSettingsRepository.isGuestCloudFlow.first()) {
                            userSettingsRepository.switchToGuestMode()
                        }
                        AccountProfileTarget.Offline -> if (userSettingsRepository.appModeFlow.first() != AppMode.OFFLINE) {
                            userSettingsRepository.updateAppMode(AppMode.OFFLINE)
                        }
                    }
                    val scope = AccountProfileTargetCodec.scopeKeyFor(target) ?: return@withLock
                    withTimeout(5_000) { musicRepository.activeProfileScopeFlow.first { it == scope } }
                    cloudRepository.updateCookies(userSettingsRepository.youtubeCookiesFlow.first())
                    onReady()
                }
            } catch (_: TimeoutCancellationException) {
                actionErrors.send(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                actionErrors.send(Unit)
            }
        }
    }

    /** Reproduce [song] dentro de la cola [queue] del perfil inspeccionado. */
    fun playSong(song: Song, queue: List<Song>) {
        playbackManager.play(song, queue)
    }

    /** Reproduce toda la cola del perfil inspeccionado, en orden o mezclada. */
    fun playCollection(queue: List<Song>, shuffled: Boolean) {
        playbackManager.playCollection(queue, shuffled)
    }

    fun activateYouTubeAccount(accountId: String) {
        useProfile(AccountProfileTarget.YouTubeAccount(accountId))
    }

    fun activateGuest() {
        useProfile(AccountProfileTarget.Guest)
    }

    fun activateOffline() {
        useProfile(AccountProfileTarget.Offline)
    }

    fun removeYouTubeAccount(accountId: String) {
        viewModelScope.launch {
            userSettingsRepository.removeYouTubeAccount(accountId)
            subscriptionRepository.clearAccountSubscriptions(accountId)
            musicRepository.clearAllProfileData(accountId)
        }
    }

    fun signOutAllYouTubeAccounts() {
        val currentIds = uiState.value.savedAccounts.map { it.id }
        viewModelScope.launch {
            currentIds.forEach { accountId ->
                subscriptionRepository.clearAccountSubscriptions(accountId)
                musicRepository.clearAllProfileData(accountId)
            }
            userSettingsRepository.clearAllYouTubeAccounts()
            cloudRepository.updateCookies(null)
            activeYtProfile.value = null
        }
    }

    fun clearGuestPersonalData() {
        viewModelScope.launch {
            tasteProfileRepository.clearGuestTasteData()
            musicRepository.clearAllProfileData(PROFILE_SCOPE_GUEST)
        }
    }
}
