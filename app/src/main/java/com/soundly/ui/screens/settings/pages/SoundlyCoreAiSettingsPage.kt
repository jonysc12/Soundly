package com.soundly.ui.screens.settings.pages

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.soundly.R
import com.soundly.ai.AiDiscoveryBalance
import com.soundly.ai.AiEngineStatus
import com.soundly.ai.ModelPulse
import com.soundly.ai.SoundlyAiSettings
import com.soundly.ai.SoundlyCoreAiEngine
import com.soundly.ai.director.SoundlyVoice
import com.soundly.ai.director.SoundlyVoiceState
import com.soundly.ai.director.isComing
import com.soundly.ai.director.isUsable
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.ui.screens.settings.SettingsLayout
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.list.MochiListSectionFooter
import javax.inject.Inject
import android.widget.Toast
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipGroup
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.net.ConnectivityManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

@HiltViewModel
internal class SoundlyCoreAiSettingsViewModel @Inject constructor(
    private val userSettingsRepository: UserSettingsRepository,
    private val aiEngine: SoundlyCoreAiEngine,
    private val voice: SoundlyVoice,
) : ViewModel() {

    val settings: StateFlow<SoundlyAiSettings> = userSettingsRepository.soundlyAiSettingsFlow
    val engineStatus: StateFlow<AiEngineStatus> = aiEngine.engineStatus
    val pulse: StateFlow<ModelPulse?> = aiEngine.pulse
    val voiceState: StateFlow<SoundlyVoiceState> = voice.state
    private var sample: Job? = null

    fun refreshStatus() {
        viewModelScope.launch { aiEngine.refreshEngineStatus() }
    }

    fun refreshVoice() {
        viewModelScope.launch { voice.refresh() }
    }

    fun downloadGeminiNano() = aiEngine.downloadGeminiNano()

    /** Al encenderla se oye una muestra con [text]. */
    fun turnVoice(on: Boolean, text: String, onProblem: (Int) -> Unit) = replaceSample {
        val problem = voice.turn(on)
        if (problem != null) onProblem(problem)
        if (on && voice.awaitReady()) voice.say(text)
    }

    fun chooseVoice(name: String, text: String) = replaceSample {
        userSettingsRepository.updateSoundlyAiSettings { it.copy(voiceName = name) }
        if (voice.prepare()) voice.say(text)
    }

    /** Tocar otra voz corta la muestra que estuviera sonando. */
    private fun replaceSample(play: suspend () -> Unit) {
        val previous = sample
        sample = viewModelScope.launch {
            previous?.cancelAndJoin()
            play()
        }
    }

    fun updateSettings(transform: (SoundlyAiSettings) -> SoundlyAiSettings) {
        viewModelScope.launch { userSettingsRepository.updateSoundlyAiSettings(transform) }
    }
}

/**
 * Pantalla de configuración y personalización de **Elise** dentro de `Ajustes → Soundly`.
 */
@Composable
internal fun SoundlyCoreAiSettingsPage(
    onBack: () -> Unit,
    viewModel: SoundlyCoreAiSettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.engineStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val pulse by viewModel.pulse.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, status is AiEngineStatus.GeminiNanoDownloading) {
        // Google descarga cuando le parece y no siempre avisa: mientras se mira esta pantalla se le pregunta.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                viewModel.refreshStatus()
                delay(DOWNLOAD_POLL_MS)
            } while (status is AiEngineStatus.GeminiNanoDownloading)
        }
    }

    SettingsLayout(title = stringResource(R.string.soundly_ai_title), onBack = onBack) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SettingsGroup(title = stringResource(R.string.soundly_ai_title)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.soundly_ai_master_title),
                    subtitle = stringResource(R.string.soundly_ai_master_desc),
                    icon = Icons.Rounded.AutoAwesome,
                    checked = settings.enabled,
                    onCheckedChange = { enabled ->
                        viewModel.updateSettings { it.copy(enabled = enabled) }
                    },
                )
            }

            // Tarjeta de diagnóstico del motor en el dispositivo (Gemini Nano / Motor local)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsCard(
                    contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (status is AiEngineStatus.Checking || status is AiEngineStatus.GeminiNanoDownloading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.2.dp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Memory,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            val titleText = when (status) {
                                AiEngineStatus.Checking -> stringResource(R.string.soundly_ai_status_checking)
                                AiEngineStatus.GeminiNanoReady -> stringResource(R.string.soundly_ai_status_nano_ready_title)
                                AiEngineStatus.GeminiNanoDownloadable -> stringResource(R.string.soundly_ai_status_nano_downloadable_title)
                                is AiEngineStatus.GeminiNanoDownloading -> stringResource(R.string.soundly_ai_status_nano_downloading_title)
                                is AiEngineStatus.SmartLocalOnly -> stringResource(R.string.soundly_ai_status_local_only_title)
                            }
                            val descText = when (val s = status) {
                                AiEngineStatus.Checking -> stringResource(R.string.soundly_ai_status_group)
                                AiEngineStatus.GeminiNanoReady -> stringResource(R.string.soundly_ai_status_nano_ready_desc) + describePulse(pulse)
                                AiEngineStatus.GeminiNanoDownloadable -> stringResource(R.string.soundly_ai_status_nano_downloadable_desc)
                                is AiEngineStatus.GeminiNanoDownloading -> if (s.downloadedBytes > 0) {
                                    stringResource(R.string.soundly_ai_status_nano_downloading_desc, Formatter.formatShortFileSize(context, s.downloadedBytes))
                                } else {
                                    stringResource(R.string.soundly_ai_status_nano_queued_desc)
                                }
                                is AiEngineStatus.SmartLocalOnly -> stringResource(R.string.soundly_ai_status_local_only_desc) + describePulse(pulse)
                            }
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = descText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (status is AiEngineStatus.GeminiNanoDownloadable) {
                            Button(
                                onClick = viewModel::downloadGeminiNano,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.soundly_ai_download_nano))
                            }
                        }
                        if (status !is AiEngineStatus.Checking && status !is AiEngineStatus.GeminiNanoDownloading) {
                            OutlinedButton(
                                onClick = viewModel::refreshStatus,
                                modifier = if (status is AiEngineStatus.GeminiNanoDownloadable) Modifier else Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.soundly_ai_recheck))
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = settings.enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    SettingsGroup(title = stringResource(R.string.soundly_ai_surfaces_group)) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.soundly_ai_surface_home_title),
                            subtitle = stringResource(R.string.soundly_ai_surface_home_desc),
                            icon = Icons.Rounded.Home,
                            checked = settings.showHomeChip,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings { it.copy(showHomeChip = checked) }
                            },
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.soundly_ai_surface_search_title),
                            subtitle = stringResource(R.string.soundly_ai_surface_search_desc),
                            icon = Icons.Rounded.Search,
                            checked = settings.showSearchAssist,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings { it.copy(showSearchAssist = checked) }
                            },
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.soundly_ai_surface_direct_title),
                            subtitle = stringResource(R.string.soundly_ai_surface_direct_desc),
                            icon = Icons.Rounded.GraphicEq,
                            checked = settings.showDirectCard,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings { it.copy(showDirectCard = checked) }
                            },
                        )
                    }

                    VoiceSettings(settings, viewModel)

                    SettingsGroup(title = stringResource(R.string.soundly_ai_behavior_group)) {
                        SettingsSwitchRow(
                            title = stringResource(R.string.soundly_ai_crossmix_title),
                            subtitle = stringResource(R.string.soundly_ai_crossmix_desc),
                            icon = Icons.Rounded.Tune,
                            checked = settings.autoCrossmixArc,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings { it.copy(autoCrossmixArc = checked) }
                            },
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.soundly_ai_taste_title),
                            subtitle = stringResource(R.string.soundly_ai_taste_desc),
                            icon = Icons.Rounded.Favorite,
                            checked = settings.useTasteProfile,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings { it.copy(useTasteProfile = checked) }
                            },
                        )
                        SettingsSwitchRow(
                            title = stringResource(R.string.soundly_ai_voice_title),
                            subtitle = stringResource(R.string.soundly_ai_voice_desc),
                            icon = Icons.Rounded.Mic,
                            checked = settings.voiceInputEnabled,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings { it.copy(voiceInputEnabled = checked) }
                            },
                        )
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsCard(
                            contentPadding = PaddingValues(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.soundly_ai_discovery_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            MochiSegmentedControl(
                                items = persistentListOf(
                                    stringResource(R.string.soundly_ai_discovery_familiar),
                                    stringResource(R.string.soundly_ai_discovery_balanced),
                                    stringResource(R.string.soundly_ai_discovery_explore),
                                ),
                                selectedIndex = settings.discoveryBalance.ordinal,
                                onSelect = { index ->
                                    val chosen = AiDiscoveryBalance.entries.getOrElse(index) { AiDiscoveryBalance.BALANCED }
                                    viewModel.updateSettings { it.copy(discoveryBalance = chosen) }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        MochiListSectionFooter(stringResource(R.string.soundly_ai_discovery_desc))
                    }
                }
            }
        }
    }
}

/** La voz con la que Soundly presenta los temas al dirigir: se enciende aquí y se elige oyéndola. */
@Composable
private fun VoiceSettings(settings: SoundlyAiSettings, viewModel: SoundlyCoreAiSettingsViewModel) {
    val voice by viewModel.voiceState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val sample = stringResource(R.string.soundly_ai_tts_sample)
    val canSpeak = voice.status.isUsable
    val isComing = settings.speaks && voice.status.isComing
    var isMetered by remember { mutableStateOf(false) }
    // También al volver de Play Store con la app de voz ya actualizada.
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshVoice()
        onPauseOrDispose { }
    }
    // Google elige cuándo bajarla y no siempre avisa: mientras se mira esta pantalla, se le vuelve a preguntar.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, isComing, voice.reason) {
        if (isComing && voice.reason == null) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                isMetered = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
                delay(VOICE_POLL_MS)
                viewModel.refreshVoice()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsGroup(title = stringResource(R.string.soundly_ai_tts_group)) {
            SettingsSwitchRow(
                title = stringResource(R.string.soundly_ai_tts_title),
                subtitle = when {
                    voice.status == SoundlyVoiceState.Status.UNSUPPORTED -> stringResource(R.string.soundly_ai_tts_unsupported)
                    voice.status == SoundlyVoiceState.Status.OUTDATED -> stringResource(R.string.soundly_chat_voice_outdated)
                    voice.status == SoundlyVoiceState.Status.UNREACHABLE -> stringResource(R.string.soundly_chat_voice_unreachable)
                    !isComing -> stringResource(R.string.soundly_ai_tts_desc)
                    voice.reason != null -> stringResource(R.string.soundly_ai_tts_stopped)
                    voice.downloadedBytes > 0L && voice.totalBytes > 0L -> stringResource(
                        R.string.soundly_ai_tts_downloading_of,
                        Formatter.formatShortFileSize(context, voice.downloadedBytes),
                        Formatter.formatShortFileSize(context, voice.totalBytes),
                    )
                    voice.downloadedBytes > 0L -> stringResource(R.string.soundly_ai_tts_downloading, Formatter.formatShortFileSize(context, voice.downloadedBytes))
                    isMetered -> stringResource(R.string.soundly_ai_tts_waiting_wifi)
                    else -> stringResource(R.string.soundly_ai_tts_queued)
                },
                icon = Icons.Rounded.RecordVoiceOver,
                checked = settings.speaks && canSpeak,
                enabled = canSpeak,
                onCheckedChange = { on ->
                    viewModel.turnVoice(on, sample) { problem -> Toast.makeText(context, problem, Toast.LENGTH_LONG).show() }
                },
            )
            when {
                voice.status == SoundlyVoiceState.Status.OUTDATED -> SettingsLinkRow(
                    title = stringResource(R.string.soundly_ai_tts_update),
                    subtitle = stringResource(R.string.soundly_ai_tts_update_desc),
                    icon = Icons.Rounded.Download,
                    onClick = { openVoiceAppInStore(context) },
                )
                voice.status != SoundlyVoiceState.Status.CHECKING && (!canSpeak || (isComing && voice.reason != null)) -> SettingsLinkRow(
                    title = stringResource(R.string.soundly_ai_tts_retry),
                    subtitle = voice.reason?.let { stringResource(R.string.soundly_ai_tts_reason, it) },
                    icon = Icons.Rounded.Refresh,
                    onClick = viewModel::refreshVoice,
                )
            }
        }
        AnimatedVisibility(visible = settings.speaks && voice.voices.size > 1) {
            MochiChipGroup {
                val chosen = voice.voices.firstOrNull { it.name == settings.voiceName } ?: voice.voices.firstOrNull { it.isFemale } ?: voice.voices.firstOrNull()
                voice.voices.forEachIndexed { i, option ->
                    val number = voice.voices.take(i + 1).count { it.isFemale == option.isFemale }
                    MochiChip(
                        label = stringResource(if (option.isFemale) R.string.soundly_ai_tts_female else R.string.soundly_ai_tts_male, number),
                        selected = option == chosen,
                        onClick = { viewModel.chooseVoice(option.name, sample) },
                    )
                }
            }
        }
    }
}

private const val VOICE_POLL_MS = 8_000L
private const val DOWNLOAD_POLL_MS = 8_000L

/** Cuánto tardó en pensar lo último o por qué no pudo: sirve para saber si de verdad está pensando él. */
@Composable
private fun describePulse(pulse: ModelPulse?): String = when {
    pulse == null -> ""
    pulse.problem != null -> "\n" + stringResource(R.string.soundly_ai_pulse_failed, pulse.problem)
    else -> "\n" + stringResource(R.string.soundly_ai_pulse_took, "%.1f".format(pulse.tookMs / 1_000f))
}

/** La app de Google que pone las voces. */
private fun openVoiceAppInStore(context: Context) {
    val page = "details?id=com.google.android.tts"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, "market://$page".toUri()))
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, "https://play.google.com/store/apps/$page".toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.soundly_chat_voice_outdated, Toast.LENGTH_LONG).show()
        }
    }
}
