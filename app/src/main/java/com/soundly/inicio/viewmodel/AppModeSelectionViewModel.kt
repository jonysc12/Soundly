package com.soundly.inicio.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.SavedYouTubeAccount
import com.soundly.data.repository.UserSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Sub-modo de Soundly Cloud: cuenta de YouTube Music o sesión local de Invitado (Guest). */
enum class OnlineSessionChoice {
    ACCOUNT,
    GUEST,
}

@HiltViewModel
class AppModeSelectionViewModel @Inject constructor(
    private val userSettingsRepository: UserSettingsRepository
) : ViewModel() {
    private var saveJob: Job? = null

    private val _selectedAppMode = MutableStateFlow(AppMode.ONLINE)
    val selectedAppMode: StateFlow<AppMode> = _selectedAppMode.asStateFlow()

    private val _onlineSessionChoice = MutableStateFlow(OnlineSessionChoice.GUEST)
    val onlineSessionChoice: StateFlow<OnlineSessionChoice> = _onlineSessionChoice.asStateFlow()

    private val _onlineFolderNavEnabled = MutableStateFlow(false)
    val onlineFolderNavEnabled: StateFlow<Boolean> = _onlineFolderNavEnabled.asStateFlow()

    private val _offlineDownloadsEnabled = MutableStateFlow(true)
    val offlineDownloadsEnabled: StateFlow<Boolean> = _offlineDownloadsEnabled.asStateFlow()

    val savedAccounts: StateFlow<List<SavedYouTubeAccount>> = userSettingsRepository.savedYouTubeAccountsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeAccount: StateFlow<SavedYouTubeAccount?> = userSettingsRepository.activeYouTubeAccountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch {
            coroutineScope {
                val modeDef = async { userSettingsRepository.appModeFlow.first() }
                val accountsDef = async { userSettingsRepository.savedYouTubeAccountsFlow.first() }
                val activeDef = async { userSettingsRepository.activeYouTubeAccountFlow.first() }
                val isGuestDef = async { userSettingsRepository.isGuestCloudFlow.first() }
                val onlineFoldersDef = async { userSettingsRepository.onlineFolderNavEnabledFlow.first() }
                val offlineDownloadsDef = async { userSettingsRepository.offlineDownloadsEnabledFlow.first() }

                val mode = modeDef.await()
                val accounts = accountsDef.await()
                val active = activeDef.await()
                val isGuest = isGuestDef.await()
                _selectedAppMode.value = if (mode == AppMode.UNDEFINED) AppMode.ONLINE else mode
                _onlineSessionChoice.value = if (active != null && !isGuest && accounts.isNotEmpty()) {
                    OnlineSessionChoice.ACCOUNT
                } else {
                    OnlineSessionChoice.GUEST
                }
                _onlineFolderNavEnabled.value = onlineFoldersDef.await()
                _offlineDownloadsEnabled.value = offlineDownloadsDef.await()
            }
        }
    }

    fun selectOnlineMode() {
        _selectedAppMode.value = AppMode.ONLINE
        if (_onlineSessionChoice.value == OnlineSessionChoice.ACCOUNT && savedAccounts.value.isEmpty()) {
            _onlineSessionChoice.value = OnlineSessionChoice.GUEST
        }
    }

    fun selectOnlineAccountMode() {
        _selectedAppMode.value = AppMode.ONLINE
        _onlineSessionChoice.value = OnlineSessionChoice.ACCOUNT
    }

    fun selectGuestMode() {
        _selectedAppMode.value = AppMode.ONLINE
        _onlineSessionChoice.value = OnlineSessionChoice.GUEST
    }

    fun selectOfflineMode() {
        _selectedAppMode.value = AppMode.OFFLINE
    }

    fun selectAppMode(mode: AppMode) {
        _selectedAppMode.value = mode
    }

    fun setOnlineFolderNavEnabled(enabled: Boolean) {
        _onlineFolderNavEnabled.value = enabled
    }

    fun setOfflineDownloadsEnabled(enabled: Boolean) {
        _offlineDownloadsEnabled.value = enabled
    }

    fun saveAndContinue(accountId: String?, onContinue: (requiresLocalScan: Boolean) -> Unit) {
        if (saveJob?.isActive == true) return
        val mode = _selectedAppMode.value
        val session = _onlineSessionChoice.value
        if (mode == AppMode.ONLINE && session == OnlineSessionChoice.ACCOUNT && accountId == null) return

        val onlineFolders = _onlineFolderNavEnabled.value
        val offlineDownloads = _offlineDownloadsEnabled.value
        saveJob = viewModelScope.launch {
            userSettingsRepository.updateOnlineFolderNavEnabled(onlineFolders)
            userSettingsRepository.updateOfflineDownloadsEnabled(offlineDownloads)
            when {
                mode == AppMode.OFFLINE -> userSettingsRepository.updateAppMode(mode)
                session == OnlineSessionChoice.GUEST -> userSettingsRepository.switchToGuestMode()
                accountId != null -> userSettingsRepository.switchToYouTubeAccount(accountId)
            }
            onContinue(mode == AppMode.OFFLINE || onlineFolders)
        }
    }
}
