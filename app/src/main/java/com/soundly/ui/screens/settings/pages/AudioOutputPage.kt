package com.soundly.ui.screens.settings.pages

import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.basic.MochiGauge
import com.soundly.ui.componentes.SoundlyMochiSheet
import com.soundly.ui.componentes.SheetGutter
import com.soundly.ui.componentes.SheetDescription
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.repository.OutputBufferProfile
import com.soundly.data.repository.OutputPcmMode
import com.soundly.player.AudioHardwareProbe
import com.soundly.player.AudioOutputSnapshot
import com.soundly.player.AudioOutputStatus
import com.soundly.player.AudioRouting
import com.soundly.player.BluetoothCodecMonitor
import com.soundly.ui.componentes.codecLabel
import com.soundly.ui.componentes.outputDeviceLabel
import com.soundly.ui.componentes.outputKindIcon
import com.soundly.ui.screens.settings.SettingsLayout
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.roundToInt

@Composable
fun AudioOutputPage(
    onBack: () -> Unit,
    viewModel: AudioViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val haptics = rememberMochiHaptics()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val output by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val selectedRouteId by AudioRouting.selectedId.collectAsStateWithLifecycle()
    val isPlaying by remember(viewModel) {
        viewModel.playerState.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = viewModel.playerState.value.isPlaying)

    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    val btMonitor = remember(context) { BluetoothCodecMonitor(context) }
    val btSnapshot by btMonitor.snapshot.collectAsStateWithLifecycle()

    var connectedSinks by remember { mutableStateOf<List<AudioHardwareProbe.SinkDetails>>(emptyList()) }
    var directSupport by remember { mutableStateOf(AudioHardwareProbe.DirectPathSupport()) }
    val refreshRequests = remember { Channel<Boolean>(Channel.CONFLATED) }

    LaunchedEffect(audioManager, output.deviceId, output.sampleRateHz, output.channelCount) {
        refreshRequests.trySend(true)
    }

    LaunchedEffect(audioManager) {
        refreshRequests.receiveAsFlow().collectLatest { immediate ->
            if (!immediate) delay(150L)
            val currentOut = AudioOutputStatus.current.value
            val (sinks, direct) = withContext(Dispatchers.Default) {
                val s = AudioHardwareProbe.inspectConnectedSinks(audioManager, currentOut.deviceId)
                val d = AudioHardwareProbe.probeDirectPlayback(
                    audioManager = audioManager,
                    sampleRateHz = currentOut.sampleRateHz ?: currentOut.inputSampleRateHz ?: 48_000,
                    channelCount = currentOut.channelCount ?: 2,
                )
                s to d
            }
            connectedSinks = sinks
            directSupport = direct
        }
    }

    val requestBtPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        btMonitor.refresh()
        refreshRequests.trySend(true)
    }

    DisposableEffect(audioManager, lifecycle) {
        btMonitor.start()
        refreshRequests.trySend(true)

        val handler = Handler(Looper.getMainLooper())
        fun scheduleSettledRefresh() {
            refreshRequests.trySend(true)
            btMonitor.refresh()
            handler.postDelayed({
                refreshRequests.trySend(true)
                btMonitor.refresh()
            }, 450L)
            handler.postDelayed({
                refreshRequests.trySend(true)
                btMonitor.refresh()
            }, 1_300L)
        }

        val resumeObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scheduleSettledRefresh()
        }
        lifecycle.addObserver(resumeObserver)

        val deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) = scheduleSettledRefresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = scheduleSettledRefresh()
        }
        audioManager.registerAudioDeviceCallback(deviceCallback, handler)

        val plugReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) = scheduleSettledRefresh()
        }
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(AudioManager.ACTION_HDMI_AUDIO_PLUG)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(plugReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                context.registerReceiver(plugReceiver, filter)
            }
        }

        onDispose {
            lifecycle.removeObserver(resumeObserver)
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
            runCatching { context.unregisterReceiver(plugReceiver) }
            handler.removeCallbacksAndMessages(null)
            btMonitor.stop()
        }
    }

    val deviceLabel = outputDeviceLabel(context, output)
    val precisionLabel = stringResource(
        if (output.floatActive) R.string.audio_pcm_float else R.string.audio_pcm_16
    )
    val rateSuffix = output.sampleRateHz?.takeIf { it > 0 }?.let {
        " · ${AudioOutputStatus.formatSampleRate(it)}"
    }.orEmpty()

    val activeAlteringStages = buildList {
        if (output.vocalStudioOn) add(stringResource(R.string.vocal_studio_screen_title))
        if (output.automixOn) add(stringResource(R.string.audio_automix_title))
        if (output.crossfadeOn) add(stringResource(R.string.audio_crossfade_title))
        if (output.equalizerOn) add(stringResource(R.string.audio_equalizer_title))
        if (output.normalizationOn) add(stringResource(R.string.audio_normalization_title))
        if (output.monoOn) add(stringResource(R.string.audio_mono_title))
    }
    val routeKindBadge = when (output.kind) {
        AudioRouting.Kind.USB -> stringResource(R.string.audio_output_usb)
        AudioRouting.Kind.BLUETOOTH -> {
            val codec = btSnapshot.codecName?.takeIf { it.isNotBlank() }
            if (codec != null) "Bluetooth · $codec" else stringResource(R.string.audio_output_bluetooth)
        }
        AudioRouting.Kind.WIRED -> stringResource(R.string.audio_output_wired)
        AudioRouting.Kind.HDMI -> stringResource(R.string.audio_output_hdmi)
        AudioRouting.Kind.PHONE, AudioRouting.Kind.OTHER -> stringResource(R.string.audio_output_internal_speaker)
    }

    var showSignalPath by remember { mutableStateOf(false) }

    SettingsLayout(
        title = stringResource(R.string.audio_output_config_title),
        onBack = onBack,
    ) {
        SettingsPageColumn {
            OutputVolumeCard(
                context = context,
                audioManager = audioManager,
                deviceIcon = outputKindIcon(output.kind),
                deviceLabel = deviceLabel,
                routeLabel = routeKindBadge.takeIf { it != deviceLabel },
                formatLabel = precisionLabel + rateSuffix,
            )

            SettingsGroup(title = stringResource(R.string.output_section_play_on)) {
                OutputRouteRow(
                    icon = Icons.Rounded.Router,
                    title = stringResource(R.string.audio_output_route_auto_title),
                    selected = selectedRouteId == null,
                    onClick = {
                        haptics.confirm()
                        AudioRouting.forget()
                    },
                )
                connectedSinks.forEach { sink ->
                    key(sink.id) {
                        val isSelected = selectedRouteId == sink.id
                        OutputRouteRow(
                            icon = outputKindIcon(sink.kind),
                            title = sink.name.ifBlank {
                                outputDeviceLabel(context, AudioOutputSnapshot(deviceName = "", kind = sink.kind))
                            },
                            subtitle = buildSinkCapabilitiesSummary(sink, context),
                            badge = if (sink.isActive) stringResource(R.string.audio_output_badge_active) else null,
                            selected = isSelected,
                            onClick = {
                                haptics.confirm()
                                if (isSelected) AudioRouting.forget() else AudioRouting.select(sink.id)
                            },
                        )
                    }
                }
            }

            if (output.kind == AudioRouting.Kind.BLUETOOTH || btSnapshot.isConnected) {
                BluetoothGroup(
                    snapshot = btSnapshot,
                    onRequestPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            requestBtPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    },
                    onOpenBluetoothSettings = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    },
                )
            }

            val speakerCapNotice = settings.outputPcmMode == OutputPcmMode.FLOAT_32 &&
                output.kind == AudioRouting.Kind.PHONE
            val bufferDescription = when (settings.outputBufferProfile) {
                OutputBufferProfile.LOW_LATENCY -> R.string.audio_output_buffer_low_desc
                OutputBufferProfile.BALANCED -> R.string.audio_output_buffer_balanced_desc
                OutputBufferProfile.HIGH_STABILITY -> R.string.audio_output_buffer_stability_desc
            }
            SettingsGroup(
                title = stringResource(R.string.output_section_quality),
                footer = stringResource(
                    if (speakerCapNotice) R.string.audio_output_speaker_cap_note else bufferDescription
                ),
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.audio_output_pure_direct_title),
                    subtitle = stringResource(R.string.output_pure_direct_short),
                    icon = Icons.Rounded.Verified,
                    checked = settings.pureDirectEnabled,
                    onCheckedChange = {
                        haptics.confirm()
                        viewModel.togglePureDirect(it)
                    },
                )
                MochiListPickerRow(
                    title = stringResource(R.string.output_precision_short),
                    options = persistentListOf(
                        stringResource(R.string.output_precision_16),
                        stringResource(R.string.output_precision_32),
                    ),
                    selectedIndex = if (settings.outputPcmMode == OutputPcmMode.FLOAT_32) 1 else 0,
                    onSelect = { index ->
                        haptics.confirm()
                        viewModel.setOutputPcmMode(if (index == 1) OutputPcmMode.FLOAT_32 else OutputPcmMode.PCM_16)
                    },
                    leading = { SettingsRowIcon(Icons.Rounded.GraphicEq) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                MochiListPickerRow(
                    title = stringResource(R.string.audio_output_buffer_pill_prefix),
                    options = persistentListOf(
                        stringResource(R.string.audio_output_buffer_low),
                        stringResource(R.string.audio_output_buffer_balanced),
                        stringResource(R.string.audio_output_buffer_stability),
                    ),
                    selectedIndex = OutputBufferProfile.entries.indexOf(settings.outputBufferProfile),
                    onSelect = { index ->
                        haptics.confirm()
                        viewModel.setOutputBufferProfile(OutputBufferProfile.entries[index])
                    },
                    leading = { SettingsRowIcon(Icons.Rounded.Speed) },
                    leadingStyle = MochiListLeadingStyle.Symbol,
                )
                SettingsLinkRow(
                    title = stringResource(R.string.audio_pipeline),
                    subtitle = stringResource(R.string.audio_pipeline_subtitle),
                    icon = Icons.Rounded.Tune,
                    onClick = { showSignalPath = true },
                )
            }

            SettingsGroup(title = stringResource(R.string.output_section_connection)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.audio_output_pause_disconnect_title),
                    icon = Icons.Rounded.HeadsetOff,
                    checked = settings.pauseOnDisconnect,
                    onCheckedChange = {
                        haptics.confirm()
                        viewModel.togglePauseOnDisconnect(it)
                    },
                )
                SettingsSwitchRow(
                    title = stringResource(R.string.audio_prefer_usb_title),
                    icon = Icons.Rounded.Usb,
                    checked = settings.preferUsbDac,
                    onCheckedChange = {
                        haptics.confirm()
                        viewModel.togglePreferUsbDac(it)
                    },
                )
            }
        }
    }

    if (showSignalPath) {
        SignalPathSheet(
            output = output,
            directSupport = directSupport,
            btSnapshot = btSnapshot,
            deviceLabel = deviceLabel,
            alteringStages = activeAlteringStages,
            pureDirect = settings.pureDirectEnabled,
            isPlaying = isPlaying,
            onDismiss = { showSignalPath = false },
        )
    }
}

@Composable
private fun OutputRouteRow(
    icon: ImageVector,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    badge: String? = null,
) {
    MochiListRow(
        title = title,
        subtitle = subtitle,
        leading = { SettingsRowIcon(icon) },
        leadingStyle = MochiListLeadingStyle.Symbol,
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                badge?.let { SettingsBadge(it) }
                MochiSelectionCheck(selected = selected)
            }
        },
        onClick = onClick,
    )
}

private fun buildSinkCapabilitiesSummary(
    sink: AudioHardwareProbe.SinkDetails,
    context: Context,
): String {
    val parts = mutableListOf<String>()
    if (sink.encodings.isNotEmpty()) {
        parts.add(sink.encodings.joinToString(" / "))
    }
    val maxRate = sink.maxRateHz
    val minRate = sink.minRateHz
    if (maxRate != null) {
        if (minRate != null && minRate != maxRate) {
            parts.add("${AudioOutputStatus.formatSampleRate(minRate)} – ${AudioOutputStatus.formatSampleRate(maxRate)}")
        } else {
            parts.add(AudioOutputStatus.formatSampleRate(maxRate))
        }
    }
    if (parts.isEmpty()) {
        return context.getString(R.string.audio_output_standard_sink_caps)
    }
    return parts.joinToString(" · ")
}

/** Volumen maestro y salida actual: el medidor de Mochi sigue al deslizador y a los botones físicos. */
@Composable
private fun OutputVolumeCard(
    context: Context,
    audioManager: AudioManager,
    deviceIcon: ImageVector,
    deviceLabel: String,
    routeLabel: String?,
    formatLabel: String,
) {
    val haptics = rememberMochiHaptics()
    var maxVolume by remember(audioManager) { mutableIntStateOf(15) }
    var sliderVolume by remember(audioManager) { mutableFloatStateOf(0f) }
    var lastAppliedStep by remember(audioManager) { mutableIntStateOf(-1) }
    var isDragging by remember { mutableStateOf(false) }
    var lastDragEndMs by remember { mutableLongStateOf(0L) }
    val currentIsDragging by rememberUpdatedState(isDragging)

    val volumeUpdates = remember { Channel<Int>(Channel.CONFLATED) }
    val observerRefresh = remember { Channel<Unit>(Channel.CONFLATED) }

    LaunchedEffect(audioManager) {
        val (maxVol, curVol) = withContext(Dispatchers.IO) {
            val m = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val c = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, m)
            m to c
        }
        maxVolume = maxVol
        if (!currentIsDragging) {
            lastAppliedStep = curVol
            sliderVolume = curVol.toFloat()
        }
    }

    LaunchedEffect(audioManager) {
        volumeUpdates.receiveAsFlow().collect { next ->
            withContext(Dispatchers.IO) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
            }
        }
    }

    LaunchedEffect(audioManager) {
        observerRefresh.receiveAsFlow().collectLatest {
            if (currentIsDragging) return@collectLatest
            val elapsed = SystemClock.uptimeMillis() - lastDragEndMs
            if (elapsed < 350L) delay(350L - elapsed)
            if (currentIsDragging) return@collectLatest
            val systemVol = withContext(Dispatchers.IO) {
                audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
            if (!currentIsDragging && systemVol != lastAppliedStep) {
                lastAppliedStep = systemVol
                sliderVolume = systemVol.toFloat()
            }
        }
    }

    DisposableEffect(context, audioManager) {
        val handler = Handler(Looper.getMainLooper())
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                if (currentIsDragging) return
                val segment = uri?.lastPathSegment
                if (segment == null || segment.contains("volume")) {
                    observerRefresh.trySend(Unit)
                }
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.CONTENT_URI,
            true,
            observer,
        )
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }

    val currentStep by remember { derivedStateOf { sliderVolume.roundToInt().coerceIn(0, maxVolume) } }
    val pct by remember { derivedStateOf { ((sliderVolume / maxVolume.coerceAtLeast(1)) * 100f).roundToInt().coerceIn(0, 100) } }
    fun stepVolumeBy(delta: Int) {
        val next = (currentStep + delta).coerceIn(0, maxVolume)
        if (next != currentStep) {
            haptics.confirm()
            sliderVolume = next.toFloat()
            lastAppliedStep = next
            lastDragEndMs = SystemClock.uptimeMillis()
            volumeUpdates.trySend(next)
        }
    }

    val colors = MaterialTheme.colorScheme
    SettingsCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            MochiGauge(
                value = pct.toFloat(),
                range = 0f..100f,
                size = 112.dp,
                strokeWidth = 9.dp,
                label = stringResource(R.string.device_sheet_volume),
                color = colors.primary,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    imageVector = deviceIcon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .size(24.dp),
                )
                Text(
                    text = deviceLabel,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(routeLabel, formatLabel).joinToString("\n"),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VolumeStepButton(
                icon = Icons.Rounded.Remove,
                contentDescription = stringResource(R.string.audio_output_volume_down_cd),
                enabled = currentStep > 0,
                onClick = { stepVolumeBy(-1) },
            )

            MochiSlider(
                value = sliderVolume,
                onValueChange = { v ->
                    isDragging = true
                    val clamped = v.coerceIn(0f, maxVolume.toFloat())
                    sliderVolume = clamped
                    val step = clamped.roundToInt().coerceIn(0, maxVolume)
                    if (step != lastAppliedStep) {
                        lastAppliedStep = step
                        volumeUpdates.trySend(step)
                    }
                },
                onValueChangeFinished = {
                    isDragging = false
                    lastDragEndMs = SystemClock.uptimeMillis()
                },
                valueRange = 0f..maxVolume.toFloat(),
                modifier = Modifier.weight(1f),
            )

            VolumeStepButton(
                icon = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.audio_output_volume_up_cd),
                enabled = currentStep < maxVolume,
                onClick = { stepVolumeBy(+1) },
            )
        }
    }
}

@Composable
private fun VolumeStepButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val alpha = if (enabled) 1f else 0.4f
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
        )
    }
}

@Composable
private fun BluetoothGroup(
    snapshot: AudioHardwareProbe.BluetoothCodecSnapshot,
    onRequestPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
) {
    val codecSummary = snapshot.codecName?.let { codec ->
        listOfNotNull(
            codec,
            snapshot.bitDepth?.let { "$it-bit" },
            snapshot.sampleRateHz?.let(AudioOutputStatus::formatSampleRate),
            snapshot.ldacMode,
        ).joinToString(" · ")
    }
    SettingsGroup(title = stringResource(R.string.audio_output_bluetooth)) {
        MochiListRow(
            title = snapshot.deviceName?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.audio_output_bluetooth),
            subtitle = codecSummary ?: stringResource(R.string.audio_output_bt_system_managed),
            leading = { SettingsRowIcon(Icons.Rounded.Bluetooth) },
            leadingStyle = MochiListLeadingStyle.Symbol,
            trailing = if (snapshot.isHiResWireless) {
                { SettingsBadge("Hi-Res") }
            } else {
                null
            },
        )
        if (!snapshot.permissionGranted) {
            SettingsLinkRow(
                title = stringResource(R.string.audio_output_bt_grant_permission),
                icon = Icons.Rounded.Info,
                onClick = onRequestPermission,
            )
        }
        SettingsLinkRow(
            title = stringResource(R.string.audio_output_open_bt_settings),
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            onClick = onOpenBluetoothSettings,
        )
    }
}

private data class SignalStage(
    val icon: ImageVector,
    val title: String,
    val rows: List<Pair<String, String>>,
)

/** Recorrido de la señal, del archivo a la salida, en tarjetas que se deslizan en horizontal. */
@Composable
private fun SignalPathSheet(
    output: AudioOutputSnapshot,
    directSupport: AudioHardwareProbe.DirectPathSupport,
    btSnapshot: AudioHardwareProbe.BluetoothCodecSnapshot,
    deviceLabel: String,
    alteringStages: List<String>,
    pureDirect: Boolean,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
) {
    val inputRate = output.inputSampleRateHz
    val outputRate = output.sampleRateHz
    val rateChain = when {
        inputRate != null && outputRate != null ->
            "${AudioOutputStatus.formatSampleRate(inputRate)} → ${AudioOutputStatus.formatSampleRate(outputRate)}"
        inputRate != null -> AudioOutputStatus.formatSampleRate(inputRate)
        outputRate != null -> AudioOutputStatus.formatSampleRate(outputRate)
        else -> "—"
    }
    val isResampled = inputRate != null && outputRate != null && inputRate != outputRate

    val channelsText = when (output.channelCount) {
        null, 0 -> "—"
        1 -> stringResource(R.string.audio_mono_title)
        2 -> stringResource(R.string.pipeline_stereo)
        else -> "${output.channelCount} ch"
    }
    val bitrateText = output.bitrateBps?.takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: "—"
    val bitExactText = when {
        pureDirect -> stringResource(R.string.audio_output_pipeline_pure_direct_yes)
        alteringStages.isEmpty() -> stringResource(R.string.pipeline_yes)
        else -> stringResource(R.string.pipeline_no_stage, alteringStages.joinToString(", "))
    }

    val hwEncodings = AudioHardwareProbe.formatEncodingList(output.advertisedEncodings)
    val hwRates = output.advertisedSampleRates
    val hwCapsText = buildList {
        if (hwEncodings.isNotEmpty()) add(hwEncodings.joinToString(" / "))
        if (hwRates.isNotEmpty()) {
            val minR = hwRates.first()
            val maxR = hwRates.last()
            add(
                if (minR != maxR) "${AudioOutputStatus.formatSampleRate(minR)} – ${AudioOutputStatus.formatSampleRate(maxR)}"
                else AudioOutputStatus.formatSampleRate(maxR)
            )
        }
    }.joinToString(" · ").ifBlank { stringResource(R.string.audio_output_standard_sink_caps) }

    val transportModeText = when {
        directSupport.isDirectSupported && directSupport.isOffloadSupported ->
            stringResource(R.string.audio_output_transport_direct_offload)
        directSupport.isDirectSupported ->
            stringResource(R.string.audio_output_transport_direct)
        else ->
            stringResource(R.string.audio_output_transport_mixer)
    }

    val stages = listOf(
        SignalStage(
            icon = Icons.AutoMirrored.Rounded.InsertDriveFile,
            title = stringResource(R.string.pipeline_track),
            rows = listOf(
                stringResource(R.string.pipeline_format) to codecLabel(output.mimeType),
                stringResource(R.string.pipeline_sample_rate) to (inputRate?.let(AudioOutputStatus::formatSampleRate) ?: "—"),
                stringResource(R.string.pipeline_channels) to channelsText,
                stringResource(R.string.pipeline_bitrate) to bitrateText,
            ),
        ),
        SignalStage(
            icon = Icons.Rounded.Memory,
            title = stringResource(R.string.pipeline_decoder),
            rows = listOf(stringResource(R.string.pipeline_decoder_name) to (output.decoderName ?: "—")),
        ),
        SignalStage(
            icon = Icons.Rounded.Tune,
            title = stringResource(R.string.pipeline_resampler),
            rows = listOf(
                stringResource(R.string.pipeline_io_rate) to rateChain,
                stringResource(R.string.pipeline_type) to stringResource(
                    if (isResampled) R.string.pipeline_resampled else R.string.pipeline_passthrough
                ),
            ),
        ),
        SignalStage(
            icon = Icons.Rounded.GraphicEq,
            title = stringResource(R.string.pipeline_dsp),
            rows = listOf(
                stringResource(R.string.pipeline_pcm_format) to stringResource(
                    if (output.floatActive) R.string.audio_pcm_float else R.string.audio_pcm_16
                ),
                stringResource(R.string.pipeline_bit_exact) to bitExactText,
            ),
        ),
        SignalStage(
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            title = stringResource(R.string.pipeline_output_device),
            rows = buildList {
                add(stringResource(R.string.device_sheet_title) to deviceLabel)
                add(stringResource(R.string.audio_output_pipeline_transport) to transportModeText)
                add(stringResource(R.string.audio_output_pipeline_hw_caps) to hwCapsText)
                if (output.kind == AudioRouting.Kind.BLUETOOTH && btSnapshot.codecName != null) {
                    add(stringResource(R.string.audio_output_pipeline_bt_codec) to btSnapshot.codecName)
                }
            },
        ),
    )

    SoundlyMochiSheet(title = stringResource(R.string.audio_pipeline), onDismissRequest = onDismiss) {
        SheetDescription(stringResource(R.string.audio_pipeline_subtitle))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = SheetGutter)
                .height(IntrinsicSize.Max),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            stages.forEachIndexed { index, stage ->
                if (index > 0) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = if (isPlaying) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                SignalStageCard(
                    stage = stage,
                    active = isPlaying,
                    modifier = Modifier
                        .width(216.dp)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun SignalStageCard(stage: SignalStage, active: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceContainerHigh.copy(alpha = 0.7f))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SettingsRowIcon(stage.icon, tint = if (active) colors.primary else colors.onSurfaceVariant)
        Text(
            text = stage.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface,
        )
        stage.rows.forEach { (label, value) ->
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
            }
        }
    }
}
