package com.soundly.inicio.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.SavedYouTubeAccount
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.inicio.data.ProfilePreferences
import com.soundly.ui.screens.accounts.highResolutionProfileArtwork
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import kotlin.system.exitProcess

enum class EditableProfileTarget {
    OFFLINE,
    GUEST,
}

enum class ProfilePreviewKind {
    OFFLINE,
    GUEST,
    YOUTUBE,
}

@Immutable
data class ProfilePreviewCardData(
    val id: String,
    val kind: ProfilePreviewKind,
    val displayName: String,
    val subtitle: String? = null,
    val avatarModel: Any? = null,
    val isActive: Boolean = false,
    val isCurrentDraft: Boolean = false,
)

@Immutable
data class ProfileUiState(
    val imageUri: Uri? = null,
    val username: String = "",
    val step: Int = 1,
    val isUsernameConfirmed: Boolean = false,
    val isEditingImage: Boolean = false,
    val showBottomSheet: Boolean = false,
    val target: EditableProfileTarget = EditableProfileTarget.OFFLINE,
    val isEditMode: Boolean = false,
    val otherProfiles: List<ProfilePreviewCardData> = emptyList(),
)

private data class ExistingProfilesSnapshot(
    val appMode: AppMode,
    val isGuestMode: Boolean,
    val activeAccountId: String?,
    val savedAccounts: List<SavedYouTubeAccount>,
    val localProfile: Triple<String, Uri?, Long>,
    val guestProfile: Triple<String, Uri?, Long>,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val application: Application,
    private val userSettingsRepository: UserSettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    private val activeTarget = MutableStateFlow(EditableProfileTarget.OFFLINE)
    private var activeSessionKey: String? = null

    init {
        viewModelScope.launch {
            val accountSnapshotFlow = combine(
                userSettingsRepository.appModeFlow,
                userSettingsRepository.isGuestCloudFlow,
                userSettingsRepository.activeCloudAccountIdFlow,
                userSettingsRepository.savedYouTubeAccountsFlow,
            ) { mode, isGuest, activeId, accounts ->
                Triple(mode to isGuest, activeId, accounts)
            }

            combine(
                accountSnapshotFlow,
                ProfilePreferences.getProfileFlow(application),
                ProfilePreferences.getGuestProfileFlow(application),
                activeTarget,
            ) { (modeAndGuest, activeId, accounts), localProfile, guestProfile, target ->
                buildOtherProfiles(
                    target = target,
                    snapshot = ExistingProfilesSnapshot(
                        appMode = modeAndGuest.first,
                        isGuestMode = modeAndGuest.second,
                        activeAccountId = activeId,
                        savedAccounts = accounts,
                        localProfile = localProfile,
                        guestProfile = guestProfile,
                    ),
                )
            }.collect { others ->
                _uiState.update { state ->
                    if (state.otherProfiles == others) state else state.copy(otherProfiles = others)
                }
            }
        }
    }

    private fun buildOtherProfiles(
        target: EditableProfileTarget,
        snapshot: ExistingProfilesSnapshot,
    ): List<ProfilePreviewCardData> {
        val result = mutableListOf<ProfilePreviewCardData>()
        val isOnlineMode = snapshot.appMode == AppMode.ONLINE

        val sortedYt = snapshot.savedAccounts.sortedByDescending { account ->
            val isActive = isOnlineMode && !snapshot.isGuestMode && account.id == snapshot.activeAccountId
            if (isActive) Long.MAX_VALUE else account.lastUsedAt
        }

        sortedYt.forEach { account ->
            val isActive = isOnlineMode && !snapshot.isGuestMode && account.id == snapshot.activeAccountId
            val artwork = account.avatarUrl
                .takeIf { it.isNotBlank() }
                ?.let { highResolutionProfileArtwork(it) }
            result += ProfilePreviewCardData(
                id = "yt_${account.id}",
                kind = ProfilePreviewKind.YOUTUBE,
                displayName = account.name.ifBlank { "YouTube Music" },
                subtitle = account.email?.takeIf { it.isNotBlank() },
                avatarModel = artwork,
                isActive = isActive,
            )
        }

        when (target) {
            EditableProfileTarget.OFFLINE -> {
                val (guestName, guestUri, _) = snapshot.guestProfile
                if (guestName.isNotBlank() || guestUri != null) {
                    result += ProfilePreviewCardData(
                        id = "local_guest",
                        kind = ProfilePreviewKind.GUEST,
                        displayName = guestName.trim(),
                        subtitle = null,
                        avatarModel = guestUri,
                        isActive = isOnlineMode && snapshot.isGuestMode,
                    )
                }
            }

            EditableProfileTarget.GUEST -> {
                val (localName, localUri, _) = snapshot.localProfile
                if (localName.isNotBlank() || localUri != null) {
                    result += ProfilePreviewCardData(
                        id = "local_offline",
                        kind = ProfilePreviewKind.OFFLINE,
                        displayName = localName.trim(),
                        subtitle = null,
                        avatarModel = localUri,
                        isActive = snapshot.appMode == AppMode.OFFLINE,
                    )
                }
            }
        }

        return result
    }

    fun prepareForTarget(target: EditableProfileTarget, isEditMode: Boolean) {
        val sessionKey = "${target.name}:$isEditMode"
        if (activeSessionKey == sessionKey) return
        activeSessionKey = sessionKey
        activeTarget.value = target

        viewModelScope.launch {
            val (savedName, savedImage) = withContext(Dispatchers.IO) {
                when (target) {
                    EditableProfileTarget.OFFLINE ->
                        ProfilePreferences.getUsername(application) to ProfilePreferences.getImageUri(application)
                    EditableProfileTarget.GUEST ->
                        ProfilePreferences.getGuestUsername(application) to ProfilePreferences.getGuestImageUri(application)
                }
            }
            _uiState.update { current ->
                ProfileUiState(
                    imageUri = savedImage,
                    username = savedName,
                    step = 1,
                    isUsernameConfirmed = false,
                    isEditingImage = false,
                    showBottomSheet = false,
                    target = target,
                    isEditMode = isEditMode,
                    otherProfiles = current.otherProfiles,
                )
            }
        }
    }

    fun resetEditSession() {
        activeSessionKey = null
        val target = _uiState.value.target
        viewModelScope.launch(Dispatchers.IO) {
            cleanupFiles(prefix = "${imageFilePrefix(target)}_draft_", keepName = null)
        }
    }

    fun onImageSelected(uri: Uri?) {
        uri ?: return
        val target = _uiState.value.target
        val prefix = imageFilePrefix(target)

        viewModelScope.launch {
            val savedUri = withContext(Dispatchers.IO) {
                runCatching {
                    cleanupFiles(prefix = "${prefix}_draft_", keepName = null)
                    val draftFile = File(application.filesDir, "${prefix}_draft_${System.currentTimeMillis()}.jpg")
                    val copied = application.contentResolver.openInputStream(uri)?.use { input ->
                        draftFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                        true
                    } ?: false
                    if (copied) Uri.fromFile(draftFile) else null
                }.getOrNull()
            }

            if (savedUri != null) {
                _uiState.update {
                    it.copy(imageUri = savedUri, isEditingImage = false)
                }
            }
        }
    }

    fun onUsernameChanged(username: String) {
        _uiState.update { it.copy(username = username) }
    }

    fun onContinueClick() {
        when (_uiState.value.step) {
            1 -> _uiState.update { it.copy(step = 2) }
            2 -> {
                _uiState.update { it.copy(isUsernameConfirmed = true, step = 3) }
            }
        }
    }
    
    fun onBackClick() {
        when (_uiState.value.step) {
            1 -> _uiState.update { it.copy(showBottomSheet = true) }
            2 -> _uiState.update { it.copy(step = 1) }
            3 -> _uiState.update { it.copy(step = 2, isUsernameConfirmed = false) }
        }
    }

    fun onEditClick() {
        _uiState.update {
            it.copy(
                step = 1,
                isUsernameConfirmed = false,
                isEditingImage = false
            )
        }
    }

    fun onProfileCreationConfirmed(onProfileCreated: () -> Unit) {
        val snapshot = _uiState.value
        val trimmedName = snapshot.username.trim()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val finalImageUri = finalizeImageForTarget(snapshot.target, snapshot.imageUri)
                when (snapshot.target) {
                    EditableProfileTarget.OFFLINE -> ProfilePreferences.saveProfile(
                        application,
                        trimmedName,
                        finalImageUri
                    )
                    EditableProfileTarget.GUEST -> ProfilePreferences.saveGuestProfile(
                        application,
                        trimmedName,
                        finalImageUri
                    )
                }
            }
            activeSessionKey = null
            onProfileCreated()
        }
    }

    private fun imageFilePrefix(target: EditableProfileTarget): String = when (target) {
        EditableProfileTarget.OFFLINE -> "profile_image_offline"
        EditableProfileTarget.GUEST -> "profile_image_guest"
    }

    private fun finalizeImageForTarget(target: EditableProfileTarget, candidateUri: Uri?): Uri? {
        val prefix = imageFilePrefix(target)
        val draftPrefix = "${prefix}_draft_"
        val candidateFile = candidateUri?.takeIf { it.scheme == "file" }?.path?.let(::File)
        if (candidateFile != null && candidateFile.exists() && candidateFile.name.startsWith(draftPrefix)) {
            val finalFile = File(application.filesDir, "${prefix}_${System.currentTimeMillis()}.jpg")
            val copied = runCatching {
                candidateFile.copyTo(finalFile, overwrite = true)
                true
            }.getOrDefault(false)
            if (copied) {
                cleanupFiles(prefix = "${prefix}_", keepName = finalFile.name)
                if (target == EditableProfileTarget.OFFLINE) {
                    File(application.filesDir, "profile_image.jpg").takeIf { it.exists() }?.delete()
                }
                return Uri.fromFile(finalFile)
            }
        }
        cleanupFiles(prefix = draftPrefix, keepName = null)
        return candidateUri
    }

    private fun cleanupFiles(prefix: String, keepName: String?) {
        application.filesDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith(prefix) && file.name != keepName) {
                file.delete()
            }
        }
    }

    fun onBottomSheetDismiss() {
        _uiState.update { it.copy(showBottomSheet = false) }
    }

    fun onExitConfirm() {
        exitProcess(0)
    }

    fun onEditImage() {
        _uiState.update { it.copy(isEditingImage = true) }
    }
}
