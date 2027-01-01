package com.soundly.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.YouTubeProfile
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.SavedYouTubeAccount
import com.soundly.data.repository.SubscriptionRepository
import com.soundly.data.repository.TasteProfileRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.inicio.data.ProfilePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Immutable
data class HomeUiState(
    val username: String = "",
    val imageUri: Uri? = null,
    val lastUpdated: Long = 0L,
    val guestUsername: String = "",
    val guestImageUri: Uri? = null,
    val guestLastUpdated: Long = 0L,
    val ytProfile: YouTubeProfile? = null,
    val appMode: AppMode = AppMode.ONLINE,
    val savedAccounts: List<SavedYouTubeAccount> = emptyList(),
    val activeAccountId: String? = null,
    val isGuestMode: Boolean = false,
)

@HiltViewModel
class HomeScreenViewModel @Inject constructor(
    private val application: Application,
    private val userSettingsRepository: UserSettingsRepository,
    private val cloudRepository: CloudRepository,
    private val tasteProfileRepository: TasteProfileRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val musicRepository: MusicRepository,
) : ViewModel() {

    private val _ytProfile = MutableStateFlow<YouTubeProfile?>(null)

    private val accountSettingsFlow = combine(
        userSettingsRepository.appModeFlow,
        userSettingsRepository.savedYouTubeAccountsFlow,
        userSettingsRepository.activeCloudAccountIdFlow,
        userSettingsRepository.youtubeCookiesFlow,
    ) { mode, accounts, activeId, cookies ->
        AccountSettingsSnapshot(mode, accounts, activeId, cookies.isNullOrBlank())
    }.distinctUntilChanged()

    val uiState: StateFlow<HomeUiState> = combine(
        ProfilePreferences.getProfileFlow(application).distinctUntilChanged(),
        ProfilePreferences.getGuestProfileFlow(application).distinctUntilChanged(),
        accountSettingsFlow,
        _ytProfile,
    ) { (username, imageUri, lastUpdated), (guestName, guestImageUri, guestLastUpdated), acc, ytProfile ->
        HomeUiState(
            username = username,
            imageUri = imageUri,
            lastUpdated = lastUpdated,
            guestUsername = guestName,
            guestImageUri = guestImageUri,
            guestLastUpdated = guestLastUpdated,
            ytProfile = ytProfile,
            appMode = acc.appMode,
            savedAccounts = acc.savedAccounts,
            activeAccountId = acc.activeAccountId,
            isGuestMode = acc.appMode == AppMode.ONLINE && acc.activeAccountId == null && acc.cookiesBlank,
        )
    }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(),
        )

    private data class AccountSettingsSnapshot(
        val appMode: AppMode,
        val savedAccounts: List<SavedYouTubeAccount>,
        val activeAccountId: String?,
        val cookiesBlank: Boolean,
    )

    init {
        observeYouTubeProfile()
    }

    private fun observeYouTubeProfile() {
        viewModelScope.launch {
            combine(
                userSettingsRepository.appModeFlow,
                userSettingsRepository.youtubeCookiesFlow,
            ) { mode, cookies -> mode to cookies }
                .distinctUntilChanged()
                .collectLatest { (mode, cookies) ->
                    if (cookies.isNullOrBlank()) {
                        _ytProfile.value = null
                        return@collectLatest
                    }
                    if (mode != AppMode.ONLINE) return@collectLatest
                    val profile = withContext(Dispatchers.IO) {
                        cloudRepository.updateCookies(cookies)
                        cloudRepository.fetchYouTubeProfile(cookies)?.also { fetched ->
                            userSettingsRepository.syncYouTubeAccountProfile(fetched, cookies)
                        }
                    }
                    _ytProfile.value = profile
                }
        }
    }

    fun switchAppMode(mode: AppMode) {
        viewModelScope.launch {
            userSettingsRepository.updateAppMode(mode)
        }
    }

    fun switchToYouTubeAccount(accountId: String) {
        viewModelScope.launch {
            userSettingsRepository.switchToYouTubeAccount(accountId)
        }
    }

    fun switchToGuestMode() {
        viewModelScope.launch {
            userSettingsRepository.switchToGuestMode()
        }
    }

    fun removeYouTubeAccount(accountId: String) {
        viewModelScope.launch {
            userSettingsRepository.removeYouTubeAccount(accountId)
            subscriptionRepository.clearAccountSubscriptions(accountId)
            musicRepository.clearAllProfileData(accountId)
        }
    }

    fun clearGuestPersonalData() {
        viewModelScope.launch {
            tasteProfileRepository.clearGuestTasteData()
        }
    }

    fun logoutYouTube() {
        viewModelScope.launch {
            val activeId = uiState.value.activeAccountId
            if (activeId != null) {
                userSettingsRepository.removeYouTubeAccount(activeId)
                subscriptionRepository.clearAccountSubscriptions(activeId)
                musicRepository.clearAllProfileData(activeId)
            } else {
                userSettingsRepository.switchToGuestMode()
                withContext(Dispatchers.IO) {
                    cloudRepository.updateCookies(null)
                }
            }
            _ytProfile.value = null
        }
    }
}
