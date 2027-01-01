package com.soundly.ui.screens.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.soundly.R
import com.soundly.ai.AiEngineStatus
import com.soundly.ai.SoundlyAiSettings
import com.soundly.ai.SoundlyCoreAiEngine
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.ui.screens.settings.SettingsLayout
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSectionFooter
import javax.inject.Inject

internal data class SoundlyHubUiState(
    val cloudSummary: String,
    val aiSettings: SoundlyAiSettings,
    val aiStatus: AiEngineStatus,
)

@HiltViewModel
internal class SoundlySettingsViewModel @Inject constructor(
    userSettings: UserSettingsRepository,
    private val aiEngine: SoundlyCoreAiEngine,
) : ViewModel() {

    val uiState: StateFlow<SoundlyHubUiState> = combine(
        userSettings.appModeFlow,
        userSettings.isGuestCloudFlow,
        userSettings.activeYouTubeAccountFlow,
        userSettings.soundlyAiSettingsFlow,
        aiEngine.engineStatus,
    ) { mode, guest, account, aiSettings, aiStatus ->
        val summary = when {
            mode == AppMode.OFFLINE -> "local"
            guest -> "guest"
            account?.name?.isNotBlank() == true -> account.name
            else -> "online"
        }
        SoundlyHubUiState(
            cloudSummary = summary,
            aiSettings = aiSettings,
            aiStatus = aiStatus,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SoundlyHubUiState(
            cloudSummary = "online",
            aiSettings = userSettings.soundlyAiSettingsFlow.value,
            aiStatus = aiEngine.engineStatus.value,
        ),
    )

    fun refreshAiStatus() {
        viewModelScope.launch { aiEngine.refreshEngineStatus() }
    }
}

/**
 * Pantalla hub **Soundly** en Ajustes que unifica:
 * - **Soundly Cloud** (sesión, calidad de streaming, descargas y contenido)
 * - **Elise** (motor local / Gemini Nano, curvas Crossmix y puntos de entrada)
 */
@Composable
internal fun SoundlySettingsPage(
    onBack: () -> Unit,
    onOpenSoundlyCloud: () -> Unit,
    onOpenSoundlyCoreAi: () -> Unit,
    viewModel: SoundlySettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listColors = MochiListDefaults.colors(container = MaterialTheme.colorScheme.surfaceContainerLow)

    LaunchedEffect(Unit) {
        viewModel.refreshAiStatus()
    }

    val cloudSubtitle = when (state.cloudSummary) {
        "local" -> stringResource(R.string.soundcloud_session_local)
        "guest" -> stringResource(R.string.app_mode_guest_title)
        "online" -> stringResource(R.string.soundcloud_settings_description)
        else -> state.cloudSummary
    }

    val aiBadge = when {
        !state.aiSettings.enabled -> stringResource(R.string.soundly_ai_badge_off)
        state.aiStatus is AiEngineStatus.GeminiNanoReady -> stringResource(R.string.soundly_ai_badge_nano)
        else -> stringResource(R.string.soundly_ai_badge_active)
    }

    SettingsLayout(title = stringResource(R.string.soundly_settings_title), onBack = onBack) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                SettingsGroup(title = stringResource(R.string.soundly_services_group)) {
                    MochiListRow(
                        title = stringResource(R.string.soundcloud_settings_title),
                        subtitle = cloudSubtitle,
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.Cloud,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        colors = listColors,
                        chevron = true,
                        onClick = onOpenSoundlyCloud,
                    )
                    MochiListRow(
                        title = stringResource(R.string.soundly_ai_title),
                        subtitle = stringResource(R.string.soundly_ai_subtitle),
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        colors = listColors,
                        status = { SettingsBadge(aiBadge) },
                        chevron = true,
                        onClick = onOpenSoundlyCoreAi,
                    )
                }
                MochiListSectionFooter(stringResource(R.string.soundly_hub_footer))
            }
        }
    }
}
