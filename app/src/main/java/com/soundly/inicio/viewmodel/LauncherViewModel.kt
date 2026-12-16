package com.soundly.inicio.viewmodel

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.soundly.data.preferences.LanguagePreferences
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.inicio.data.MediaScannerPreferences
import com.soundly.inicio.data.OnboardingFlags
import com.soundly.inicio.data.OnboardingPreferences
import com.soundly.inicio.data.ProfilePreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class LauncherLaunchSnapshot(
    val languageCode: String?,
    val flags: OnboardingFlags,
    val permissionsGranted: Boolean,
    val profileCreated: Boolean,
    val mediaScanConfirmed: Boolean,
    val appModeConfigured: Boolean,
    val requiresLocalScan: Boolean,
)

@HiltViewModel
class LauncherViewModel @Inject constructor(
    application: Application,
    private val userSettingsRepository: UserSettingsRepository,
) : AndroidViewModel(application) {

    private val context = getApplication<Application>()

    /**
     * Reads all startup preferences in parallel with a single atomic pass per DataStore
     * (4 DataStore reads instead of 11) on Dispatchers.IO.
     */
    suspend fun loadLaunchSnapshot(): LauncherLaunchSnapshot = withContext(Dispatchers.IO) {
        coroutineScope {
            val langDef = async { LanguagePreferences.getLanguageCode(context).first() }
            val flagsDef = async { OnboardingPreferences.readSnapshot(context) }
            val profileDef = async { ProfilePreferences.isProfileCreated(context) }
            val scanDef = async { MediaScannerPreferences.isScanConfirmed(context) }
            val modeConfiguredDef = async { userSettingsRepository.appModeConfiguredFlow.first() }
            val appModeDef = async { userSettingsRepository.appModeFlow.first() }
            val folderNavDef = async { userSettingsRepository.onlineFolderNavEnabledFlow.first() }

            val mode = appModeDef.await()
            val folderNav = folderNavDef.await()

            LauncherLaunchSnapshot(
                languageCode = langDef.await(),
                flags = flagsDef.await(),
                permissionsGranted = hasPermissions(),
                profileCreated = profileDef.await(),
                mediaScanConfirmed = scanDef.await(),
                appModeConfigured = modeConfiguredDef.await(),
                requiresLocalScan = mode == AppMode.OFFLINE || folderNav,
            )
        }
    }

    suspend fun isOnboardingSeen(): Boolean = OnboardingPreferences.isSeen(context)

    suspend fun isLanguageStepSeen(): Boolean = OnboardingPreferences.isLanguageStepSeen(context)

    suspend fun isNewFeaturesSeen(): Boolean = OnboardingPreferences.isNewFeaturesSeen(context)

    suspend fun isFontStepSeen(): Boolean = OnboardingPreferences.isFontStepSeen(context)

    suspend fun isPermissionsStepSeen(): Boolean = OnboardingPreferences.isPermissionsStepSeen(context)

    fun hasPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_MEDIA_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    suspend fun isProfileCreated(): Boolean = ProfilePreferences.isProfileCreated(context)

    suspend fun isMediaScanConfirmed(): Boolean = MediaScannerPreferences.isScanConfirmed(context)

    suspend fun isAppModeConfigured(): Boolean = userSettingsRepository.appModeConfiguredFlow.first()

    suspend fun requiresLocalScan(): Boolean {
        val mode = userSettingsRepository.appModeFlow.first()
        val folderNav = userSettingsRepository.onlineFolderNavEnabledFlow.first()
        return mode == AppMode.OFFLINE || folderNav
    }
}
