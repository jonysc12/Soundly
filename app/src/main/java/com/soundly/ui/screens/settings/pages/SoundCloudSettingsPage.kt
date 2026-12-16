package com.soundly.ui.screens.settings.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.soundly.R
import com.soundly.cloud.CloudAudioQuality
import com.soundly.cloud.CloudPlaybackSettings
import com.soundly.cloud.CloudRepository
import com.soundly.cloud.CloudVideoQuality
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.ui.screens.settings.SettingsLayout
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ui.feice.mochi.basic.MochiAlign
import ui.feice.mochi.basic.MochiDropdownDefaults
import ui.feice.mochi.basic.MochiOpenMode
import ui.feice.mochi.basic.MochiPopoverButton
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.list.MochiListColors
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSectionFooter
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import javax.inject.Inject

internal data class SoundCloudSession(
    val local: Boolean,
    val onlineSearchAvailable: Boolean,
    val accountName: String?,
    val accountEmail: String?,
    val avatarUrl: String?,
)

/**
 * Opciones de calidad de audio disponibles para YouTube Music. "Sin pérdida" se retiró junto
 * con los módulos Hi-Res externos; un valor heredado LOSSLESS se muestra como "Alta".
 */
private val youTubeAudioQualities = listOf(
    CloudAudioQuality.DATA_SAVER,
    CloudAudioQuality.STANDARD,
    CloudAudioQuality.HIGH,
)

private fun CloudAudioQuality.youTubeIndex(): Int =
    youTubeAudioQualities.indexOf(this).takeIf { it >= 0 } ?: youTubeAudioQualities.lastIndex

@HiltViewModel
internal class SoundCloudSettingsViewModel @Inject constructor(
    userSettings: UserSettingsRepository,
    private val cloud: CloudRepository,
) : ViewModel() {
    val playback = cloud.playbackSettings

    val session = combine(
        userSettings.appModeFlow,
        userSettings.isGuestCloudFlow,
        userSettings.activeYouTubeAccountFlow,
        userSettings.cloudSearchAvailableFlow,
    ) { mode, guest, account, onlineSearchAvailable ->
        val local = mode == AppMode.OFFLINE
        val signedInAccount = account.takeUnless { local || guest }
        SoundCloudSession(
            local = local,
            onlineSearchAvailable = onlineSearchAvailable,
            accountName = signedInAccount?.name,
            accountEmail = signedInAccount?.email,
            avatarUrl = signedInAccount?.avatarUrl?.takeIf(String::isNotBlank),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setAudio(quality: CloudAudioQuality, mobile: Boolean) = cloud.updatePlaybackSettings {
        if (mobile) it.copy(mobileAudioQuality = quality) else it.copy(audioQuality = quality)
    }

    fun setVideo(quality: CloudVideoQuality, mobile: Boolean) = cloud.updatePlaybackSettings {
        if (mobile) it.copy(mobileVideoQuality = quality) else it.copy(videoQuality = quality)
    }

    fun setMobileAudioOnly(enabled: Boolean) = cloud.updatePlaybackSettings { it.copy(mobileAudioOnly = enabled) }
    fun setWifiOnlyDownloads(enabled: Boolean) = cloud.updatePlaybackSettings { it.copy(wifiOnlyDownloads = enabled) }
    fun setListeningHistory(enabled: Boolean) = cloud.updatePlaybackSettings { it.copy(sendListeningHistory = enabled) }
    fun setPreferStudio(enabled: Boolean) = cloud.updatePlaybackSettings { it.copy(preferStudio = enabled) }
    fun setExplicit(allowed: Boolean) = cloud.updatePlaybackSettings { it.copy(allowExplicit = allowed) }
}

@Composable
internal fun SoundCloudSettingsPage(
    onBack: () -> Unit,
    viewModel: SoundCloudSettingsViewModel = hiltViewModel(),
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    var qualityOpen by rememberSaveable { mutableStateOf(false) }

    val cloudAvailable = session?.onlineSearchAvailable == true
    val videoAvailable = session?.local == false
    val studioAudio = stringResource(R.string.soundcloud_studio_audio)
    val albumVersion = stringResource(R.string.soundcloud_album_version)
    val listColors = MochiListDefaults.colors(container = MaterialTheme.colorScheme.surfaceContainerLow)

    val audioQualityLabel = when (playback.audioQuality) {
        CloudAudioQuality.DATA_SAVER -> stringResource(R.string.soundcloud_audio_saver)
        CloudAudioQuality.STANDARD -> stringResource(R.string.soundcloud_audio_standard)
        CloudAudioQuality.HIGH,
        CloudAudioQuality.LOSSLESS -> stringResource(R.string.soundcloud_audio_high)
    }

    LaunchedEffect(session) {
        if (session != null && !cloudAvailable) {
            qualityOpen = false
        }
    }

    SettingsLayout(title = stringResource(R.string.soundcloud_settings_title), onBack = onBack) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            AnimatedContent(targetState = session, label = "SoundCloudSession") { active ->
                if (active != null) {
                    SettingsGroup(title = stringResource(R.string.soundcloud_session_title)) {
                        SoundCloudSessionRow(active)
                        if (active.accountName != null) {
                            SoundCloudToggleRow(
                                title = stringResource(R.string.soundcloud_history_title),
                                description = stringResource(R.string.soundcloud_history_description),
                                checked = playback.sendListeningHistory,
                                colors = listColors,
                                onChange = viewModel::setListeningHistory,
                            )
                        }
                    }
                }
            }

            if (cloudAvailable) {
                SettingsGroup(title = stringResource(R.string.soundcloud_connection_title)) {
                    MochiListRow(
                        title = stringResource(R.string.soundcloud_quality_title),
                        subtitle = stringResource(R.string.soundcloud_quality_connections),
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        leadingStyle = MochiListLeadingStyle.Symbol,
                        colors = listColors,
                        onClick = { qualityOpen = true },
                        trailing = {
                            MochiPopoverButton(
                                expanded = qualityOpen,
                                onExpandedChange = { qualityOpen = it },
                                width = 328.dp,
                                colors = MochiDropdownDefaults.dropdownColors(
                                    buttonColor = MochiDefaults.fill().compositeOver(listColors.container),
                                    buttonContentColor = listColors.content,
                                ),
                                behavior = MochiDropdownDefaults.behavior(
                                    openMode = MochiOpenMode.Detach,
                                    align = MochiAlign.End,
                                    liquidCover = false,
                                ),
                                buttonMinHeight = 34.dp,
                                buttonPadding = PaddingValues(start = 12.dp, end = 8.dp),
                                popover = {
                                    SoundCloudQualityPopoverContent(
                                        playback = playback,
                                        videoAvailable = videoAvailable,
                                        onAudio = viewModel::setAudio,
                                        onVideo = viewModel::setVideo,
                                        onMobileAudioOnly = viewModel::setMobileAudioOnly,
                                    )
                                },
                            ) {
                                MochiBlurText(
                                    text = audioQualityLabel,
                                    style = MochiTheme.textStyles.body,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Rounded.UnfoldMore,
                                    contentDescription = null,
                                    tint = listColors.secondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                    )
                    SoundCloudToggleRow(
                        title = stringResource(R.string.soundcloud_wifi_downloads_title),
                        description = stringResource(R.string.soundcloud_wifi_downloads_description),
                        checked = playback.wifiOnlyDownloads,
                        colors = listColors,
                        onChange = viewModel::setWifiOnlyDownloads,
                    )
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsGroup(title = stringResource(R.string.soundcloud_content_title)) {
                        if (videoAvailable) {
                            MochiListPickerRow(
                                title = stringResource(R.string.soundcloud_track_version),
                                options = persistentListOf(studioAudio, albumVersion),
                                selectedIndex = if (playback.preferStudio) 0 else 1,
                                onSelect = { viewModel.setPreferStudio(it == 0) },
                                leading = {
                                    Icon(
                                        imageVector = Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                leadingStyle = MochiListLeadingStyle.Symbol,
                                colors = listColors,
                            )
                        }
                        SoundCloudToggleRow(
                            title = stringResource(R.string.soundcloud_explicit_title),
                            description = stringResource(R.string.soundcloud_explicit_description),
                            checked = playback.allowExplicit,
                            colors = listColors,
                            onChange = viewModel::setExplicit,
                        )
                    }
                    if (videoAvailable) {
                        MochiListSectionFooter(stringResource(R.string.soundcloud_studio_description))
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundCloudQualityPopoverContent(
    playback: CloudPlaybackSettings,
    videoAvailable: Boolean,
    onAudio: (CloudAudioQuality, Boolean) -> Unit,
    onVideo: (CloudVideoQuality, Boolean) -> Unit,
    onMobileAudioOnly: (Boolean) -> Unit,
) {
    var mobile by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.soundcloud_quality_title),
            style = MaterialTheme.typography.titleMedium,
        )
        MochiSegmentedControl(
            items = persistentListOf(
                stringResource(R.string.soundcloud_quality_wifi),
                stringResource(R.string.soundcloud_quality_mobile),
            ),
            selectedIndex = if (mobile) 1 else 0,
            onSelect = { mobile = it == 1 },
            modifier = Modifier.fillMaxWidth(),
        )
        SoundCloudQualityField(
            title = stringResource(R.string.soundcloud_audio_quality),
            description = stringResource(R.string.soundcloud_audio_description),
        ) {
            MochiSegmentedControl(
                items = persistentListOf(
                    stringResource(R.string.soundcloud_audio_saver),
                    stringResource(R.string.soundcloud_audio_standard),
                    stringResource(R.string.soundcloud_audio_high),
                ),
                selectedIndex = (if (mobile) playback.mobileAudioQuality else playback.audioQuality).youTubeIndex(),
                onSelect = { onAudio(youTubeAudioQualities[it], mobile) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (videoAvailable) {
            AnimatedVisibility(visible = mobile) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(playback.mobileAudioOnly, role = Role.Switch, onValueChange = onMobileAudioOnly)
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.soundcloud_mobile_audio_only_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.soundcloud_mobile_audio_only_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MochiSwitch(checked = playback.mobileAudioOnly, onCheckedChange = null)
                }
            }
            AnimatedVisibility(visible = !mobile || !playback.mobileAudioOnly) {
                SoundCloudQualityField(
                    title = stringResource(R.string.soundcloud_video_quality),
                    description = stringResource(R.string.soundcloud_video_description),
                ) {
                    MochiSegmentedControl(
                        items = persistentListOf("360p", "720p", "1080p"),
                        selectedIndex = (if (mobile) playback.mobileVideoQuality else playback.videoQuality).ordinal,
                        onSelect = { onVideo(CloudVideoQuality.entries[it], mobile) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SoundCloudToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    colors: MochiListColors,
    onChange: (Boolean) -> Unit,
) {
    MochiListRow(
        title = title,
        subtitle = description,
        colors = colors,
        onClick = { onChange(!checked) },
        trailing = { MochiSwitch(checked = checked, onCheckedChange = onChange) },
    )
}

@Composable
private fun SoundCloudSessionRow(session: SoundCloudSession) {
    val title = when {
        session.local -> stringResource(R.string.soundcloud_session_local)
        session.accountName != null -> session.accountName
        else -> stringResource(R.string.app_mode_guest_title)
    }
    val description = when {
        session.local && session.onlineSearchAvailable -> stringResource(R.string.soundcloud_session_search_only)
        session.local -> stringResource(R.string.soundcloud_session_disabled)
        session.accountName != null -> session.accountEmail ?: stringResource(R.string.account_yt_music_subtitle)
        else -> stringResource(R.string.soundcloud_session_guest)
    }
    val icon = when {
        session.local -> Icons.Rounded.PhoneAndroid
        session.accountName != null -> Icons.Rounded.Cloud
        else -> Icons.Rounded.PersonOutline
    }
    SoundCloudLabel(title = title, description = description) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            if (session.avatarUrl != null) {
                AsyncImage(
                    model = session.avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

@Composable
private fun SoundCloudQualityField(
    title: String,
    description: String,
    control: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        control()
        Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SoundCloudLabel(
    title: String,
    description: String,
    leading: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
