package com.soundly.ui.screens.settings.pages

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GppGood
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiSelectionCheck
import ui.feice.mochi.basic.MochiSlider
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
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

    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.72f)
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
    val isBitExact = settings.pureDirectEnabled || activeAlteringStages.isEmpty()
    val heroHighlighted = output.floatActive || output.isUsb || settings.pureDirectEnabled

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

    val bufferShortLabel = when (settings.outputBufferProfile) {
        OutputBufferProfile.LOW_LATENCY -> stringResource(R.string.audio_output_buffer_low)
        OutputBufferProfile.BALANCED -> stringResource(R.string.audio_output_buffer_balanced)
        OutputBufferProfile.HIGH_STABILITY -> stringResource(R.string.audio_output_buffer_stability)
    }

    SettingsLayout(
        title = stringResource(R.string.audio_output_config_title),
        onBack = onBack,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 40.dp),
        ) {
            // ── 1. HERO HEADER & LIVE HARDWARE PILLS ─────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                                )
                            )
                        )
                        .mochiBounce(heroHighlighted),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = outputKindIcon(output.kind),
                        contentDescription = null,
                        modifier = Modifier.size(38.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = stringResource(R.string.audio_output_config_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "$deviceLabel · $precisionLabel$rateSuffix",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (heroHighlighted) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (heroHighlighted) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp, start = 24.dp, end = 24.dp),
                )

                FlowRow(
                    modifier = Modifier.padding(top = 12.dp, start = 20.dp, end = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutputStatusPill(
                        icon = outputKindIcon(output.kind),
                        label = routeKindBadge,
                        highlighted = output.kind != AudioRouting.Kind.PHONE,
                    )
                    OutputStatusPill(
                        icon = if (isBitExact) Icons.Rounded.Verified else Icons.Rounded.AutoAwesome,
                        label = if (settings.pureDirectEnabled) {
                            stringResource(R.string.audio_output_pill_pure_direct)
                        } else if (isBitExact) {
                            stringResource(R.string.audio_output_pill_bit_exact)
                        } else {
                            stringResource(R.string.audio_output_pill_dsp_active)
                        },
                        highlighted = settings.pureDirectEnabled || isBitExact,
                    )
                    OutputStatusPill(
                        icon = if (directSupport.isDirectSupported) Icons.Rounded.Bolt else Icons.Rounded.Speed,
                        label = if (directSupport.isDirectSupported) {
                            stringResource(R.string.audio_output_pill_direct_hw)
                        } else {
                            "${stringResource(R.string.audio_output_buffer_pill_prefix)} · $bufferShortLabel"
                        },
                        highlighted = directSupport.isDirectSupported,
                    )
                }
            }

            // ── 2. PURE DIRECT MASTER SWITCH CARD ────────────────────────────────
            Surface(
                onClick = {
                    haptics.confirm()
                    viewModel.togglePureDirect(!settings.pureDirectEnabled)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .mochiPressDeform(scale = 0.98f),
                shape = RoundedCornerShape(28.dp),
                color = cardColor,
                border = if (settings.pureDirectEnabled) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                } else null,
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(
                                    if (settings.pureDirectEnabled) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .mochiBounce(settings.pureDirectEnabled),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.audio_output_pure_direct_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.audio_output_pure_direct_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        MochiSwitch(
                            checked = settings.pureDirectEnabled,
                            onCheckedChange = {
                                haptics.confirm()
                                viewModel.togglePureDirect(it)
                            },
                        )
                    }

                    AnimatedVisibility(
                        visible = settings.pureDirectEnabled,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GppGood,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.audio_output_pure_direct_active_banner),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // ── 3. CONNECTED SINKS & MASTER VOLUME ───────────────────────────────
            OutputSectionHeader(
                title = stringResource(R.string.audio_output_section_devices),
                subtitle = stringResource(R.string.audio_output_section_devices_sub),
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                shape = RoundedCornerShape(28.dp),
                color = cardColor,
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    val isAutoRoute = selectedRouteId == null
                    OutputRouteRow(
                        icon = Icons.Rounded.Router,
                        title = stringResource(R.string.audio_output_route_auto_title),
                        subtitle = stringResource(
                            if (settings.preferUsbDac && output.isUsb) R.string.audio_output_route_auto_usb
                            else R.string.audio_output_route_auto_desc
                        ),
                        badge = null,
                        selected = isAutoRoute,
                        onClick = {
                            haptics.confirm()
                            AudioRouting.forget()
                        },
                    )

                    connectedSinks.forEach { sink ->
                        key(sink.id) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 20.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                            )
                            val sinkTitle = sink.name.ifBlank {
                                outputDeviceLabel(context, AudioOutputSnapshot(deviceName = "", kind = sink.kind))
                            }
                            val capSummary = buildSinkCapabilitiesSummary(sink, context)
                            val isSelected = selectedRouteId == sink.id
                            val badgeText = when {
                                sink.isActive -> stringResource(R.string.audio_output_badge_active)
                                sink.kind == AudioRouting.Kind.USB -> stringResource(R.string.audio_usb_connected)
                                else -> null
                            }
                            OutputRouteRow(
                                icon = outputKindIcon(sink.kind),
                                title = sinkTitle,
                                subtitle = capSummary,
                                badge = badgeText,
                                selected = isSelected,
                                highlightIcon = sink.isActive,
                                onClick = {
                                    haptics.confirm()
                                    if (isSelected) AudioRouting.forget() else AudioRouting.select(sink.id)
                                },
                            )
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                    )

                    MasterVolumeControlBlock(
                        context = context,
                        audioManager = audioManager,
                    )
                }
            }

            // ── 4. BLUETOOTH A2DP CODEC TELEMETRY (WHEN CONNECTED) ───────────────
            AnimatedVisibility(
                visible = output.kind == AudioRouting.Kind.BLUETOOTH || btSnapshot.isConnected,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    Spacer(modifier = Modifier.height(22.dp))
                    OutputSectionHeader(
                        title = stringResource(R.string.audio_output_section_bluetooth),
                    )
                    BluetoothTelemetryCard(
                        snapshot = btSnapshot,
                        cardColor = cardColor,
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
            }

            Spacer(modifier = Modifier.height(22.dp))

            // ── 5. PCM ENGINE & AUDIOTRACK BUFFER PROFILE ────────────────────────
            OutputSectionHeader(
                title = stringResource(R.string.audio_output_section_engine),
                subtitle = stringResource(R.string.audio_output_section_engine_sub),
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                shape = RoundedCornerShape(28.dp),
                color = cardColor,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // PCM Precision
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.audio_output_precision_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Surface(
                                shape = MochiCapsule,
                                color = if (output.floatActive) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ) {
                                Text(
                                    text = precisionLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (output.floatActive) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        MochiSegmentedControl(
                            items = persistentListOf(
                                stringResource(R.string.audio_pcm_16),
                                stringResource(R.string.audio_pcm_float),
                            ),
                            selectedIndex = if (settings.outputPcmMode == OutputPcmMode.FLOAT_32) 1 else 0,
                            onSelect = { idx ->
                                haptics.confirm()
                                viewModel.setOutputPcmMode(
                                    if (idx == 1) OutputPcmMode.FLOAT_32 else OutputPcmMode.PCM_16
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        val speakerCapNotice = settings.outputPcmMode == OutputPcmMode.FLOAT_32 &&
                            output.kind == AudioRouting.Kind.PHONE
                        Text(
                            text = if (speakerCapNotice) {
                                stringResource(R.string.audio_output_speaker_cap_note)
                            } else {
                                stringResource(R.string.audio_output_precision_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (speakerCapNotice) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                    // AudioTrack Buffer Profile
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val bufferProfiles = OutputBufferProfile.entries
                        val selectedBufIndex = bufferProfiles.indexOf(settings.outputBufferProfile).coerceAtLeast(0)
                        val bufferRangeMs = "${settings.outputBufferProfile.minDurationUs / 1_000}–${settings.outputBufferProfile.maxDurationUs / 1_000} ms"

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.audio_output_buffer_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = bufferRangeMs,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        MochiSegmentedControl(
                            items = persistentListOf(
                                stringResource(R.string.audio_output_buffer_low),
                                stringResource(R.string.audio_output_buffer_balanced),
                                stringResource(R.string.audio_output_buffer_stability),
                            ),
                            selectedIndex = selectedBufIndex,
                            onSelect = { idx ->
                                haptics.confirm()
                                viewModel.setOutputBufferProfile(bufferProfiles[idx])
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        val bufferDescRes = when (settings.outputBufferProfile) {
                            OutputBufferProfile.LOW_LATENCY -> R.string.audio_output_buffer_low_desc
                            OutputBufferProfile.BALANCED -> R.string.audio_output_buffer_balanced_desc
                            OutputBufferProfile.HIGH_STABILITY -> R.string.audio_output_buffer_stability_desc
                        }
                        Text(
                            text = stringResource(bufferDescRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // ── 6. SMART ROUTING & SAFETY ────────────────────────────────────────
            OutputSectionHeader(
                title = stringResource(R.string.audio_output_section_routing),
            )

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                shape = RoundedCornerShape(28.dp),
                color = cardColor,
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    OutputToggleRow(
                        icon = Icons.Rounded.Usb,
                        title = stringResource(R.string.audio_prefer_usb_title),
                        description = stringResource(
                            if (output.isUsb) R.string.audio_prefer_usb_desc_on
                            else R.string.audio_prefer_usb_desc
                        ),
                        badge = if (output.isUsb) stringResource(R.string.audio_usb_connected) else null,
                        checked = settings.preferUsbDac,
                        onCheckedChange = {
                            haptics.confirm()
                            viewModel.togglePreferUsbDac(it)
                        },
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                    OutputToggleRow(
                        icon = Icons.Rounded.HeadsetOff,
                        title = stringResource(R.string.audio_output_pause_disconnect_title),
                        description = stringResource(R.string.audio_output_pause_disconnect_desc),
                        badge = null,
                        checked = settings.pauseOnDisconnect,
                        onCheckedChange = {
                            haptics.confirm()
                            viewModel.togglePauseOnDisconnect(it)
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            // ── 7. LIVE 5-STAGE SIGNAL PIPELINE INSPECTOR ────────────────────────
            OutputSectionHeader(
                title = stringResource(R.string.audio_pipeline),
                subtitle = stringResource(R.string.audio_pipeline_subtitle),
            )

            LiveSignalPipelineCard(
                output = output,
                directSupport = directSupport,
                btSnapshot = btSnapshot,
                deviceLabel = deviceLabel,
                alteringStages = activeAlteringStages,
                pureDirect = settings.pureDirectEnabled,
                isPlaying = isPlaying,
                cardColor = cardColor,
            )
        }
    }
}

@Composable
private fun OutputSectionHeader(
    title: String,
    subtitle: String? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun OutputStatusPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
) {
    Surface(
        shape = MochiCapsule,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (highlighted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (highlighted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OutputRouteRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badge: String?,
    selected: Boolean,
    highlightIcon: Boolean = selected,
    onClick: () -> Unit,
) {
    val iconBg by animateColorAsState(
        targetValue = if (highlightIcon) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        label = "routeIconBg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(iconBg)
                .mochiBounce(highlightIcon),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlightIcon) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(21.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected || highlightIcon) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge != null) {
                    Surface(
                        shape = MochiCapsule,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        MochiSelectionCheck(selected = selected)
    }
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

@Composable
private fun MasterVolumeControlBlock(
    context: Context,
    audioManager: AudioManager,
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
    val isMuted by remember { derivedStateOf { currentStep == 0 } }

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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = when {
                        isMuted -> Icons.AutoMirrored.Rounded.VolumeOff
                        pct < 50 -> Icons.AutoMirrored.Rounded.VolumeDown
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp),
                )
                Text(
                    text = stringResource(R.string.device_sheet_volume),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = "$pct% ($currentStep/$maxVolume)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = currentStep > 0) { stepVolumeBy(-1) },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.audio_output_volume_down_cd),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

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

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = currentStep < maxVolume) { stepVolumeBy(+1) },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.audio_output_volume_up_cd),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BluetoothTelemetryCard(
    snapshot: AudioHardwareProbe.BluetoothCodecSnapshot,
    cardColor: Color,
    onRequestPermission: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(28.dp),
        color = cardColor,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bluetooth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = snapshot.deviceName?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.audio_output_bluetooth),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = snapshot.codecName?.let { codec ->
                            listOfNotNull(
                                codec,
                                snapshot.bitDepth?.let { "$it-bit" },
                                snapshot.sampleRateHz?.let(AudioOutputStatus::formatSampleRate),
                                snapshot.ldacMode,
                            ).joinToString(" · ")
                        } ?: stringResource(R.string.audio_output_bt_system_managed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (snapshot.isHiResWireless) {
                    Surface(
                        shape = MochiCapsule,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = "Hi-Res",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (!snapshot.permissionGranted) {
                MochiButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                    style = MochiButtonStyle.Tonal,
                    cornerRadius = 18.dp,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.audio_output_bt_grant_permission),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            MochiButton(
                onClick = onOpenBluetoothSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .mochiPressDeform(scale = 0.97f),
                style = MochiButtonStyle.Tonal,
                cornerRadius = 18.dp,
                colors = MochiButtonDefaults.colors(MochiButtonStyle.Tonal).copy(
                    container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    content = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.audio_output_open_bt_settings),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun OutputToggleRow(
    icon: ImageVector,
    title: String,
    description: String,
    badge: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(
                    if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    else MaterialTheme.colorScheme.surfaceVariant
                )
                .mochiBounce(checked),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(21.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (badge != null) {
                    Surface(
                        shape = MochiCapsule,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        MochiSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun LiveSignalPipelineCard(
    output: AudioOutputSnapshot,
    directSupport: AudioHardwareProbe.DirectPathSupport,
    btSnapshot: AudioHardwareProbe.BluetoothCodecSnapshot,
    deviceLabel: String,
    alteringStages: List<String>,
    pureDirect: Boolean,
    isPlaying: Boolean,
    cardColor: Color,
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

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        shape = RoundedCornerShape(28.dp),
        color = cardColor,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
        ) {
            PipelineStageNode(
                icon = Icons.AutoMirrored.Rounded.InsertDriveFile,
                title = stringResource(R.string.pipeline_track),
                active = isPlaying,
                isLast = false,
                rows = listOf(
                    stringResource(R.string.pipeline_format) to codecLabel(output.mimeType),
                    stringResource(R.string.pipeline_sample_rate) to (inputRate?.let(AudioOutputStatus::formatSampleRate) ?: "—"),
                    stringResource(R.string.pipeline_channels) to channelsText,
                    stringResource(R.string.pipeline_bitrate) to bitrateText,
                ),
            )

            PipelineStageNode(
                icon = Icons.Rounded.Memory,
                title = stringResource(R.string.pipeline_decoder),
                active = isPlaying,
                isLast = false,
                rows = listOf(
                    stringResource(R.string.pipeline_decoder_name) to (output.decoderName ?: "—"),
                ),
            )

            PipelineStageNode(
                icon = Icons.Rounded.Tune,
                title = stringResource(R.string.pipeline_resampler),
                active = isPlaying,
                isLast = false,
                rows = listOf(
                    stringResource(R.string.pipeline_io_rate) to rateChain,
                    stringResource(R.string.pipeline_type) to stringResource(
                        if (isResampled) R.string.pipeline_resampled else R.string.pipeline_passthrough
                    ),
                ),
            )

            PipelineStageNode(
                icon = Icons.Rounded.GraphicEq,
                title = stringResource(R.string.pipeline_dsp),
                active = isPlaying,
                isLast = false,
                rows = listOf(
                    stringResource(R.string.pipeline_pcm_format) to stringResource(
                        if (output.floatActive) R.string.audio_pcm_float else R.string.audio_pcm_16
                    ),
                    stringResource(R.string.pipeline_bit_exact) to bitExactText,
                ),
            )

            val outputRows = buildList {
                add(stringResource(R.string.device_sheet_title) to deviceLabel)
                add(stringResource(R.string.audio_output_pipeline_transport) to transportModeText)
                add(stringResource(R.string.audio_output_pipeline_hw_caps) to hwCapsText)
                if (output.kind == AudioRouting.Kind.BLUETOOTH && btSnapshot.codecName != null) {
                    add(stringResource(R.string.audio_output_pipeline_bt_codec) to btSnapshot.codecName)
                }
            }

            PipelineStageNode(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                title = stringResource(R.string.pipeline_output_device),
                active = isPlaying,
                isLast = true,
                rows = outputRows,
            )
        }
    }
}

@Composable
private fun PipelineStageNode(
    icon: ImageVector,
    title: String,
    active: Boolean,
    isLast: Boolean,
    rows: List<Pair<String, String>>,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (active) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .padding(vertical = 4.dp)
                        .background(
                            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                            CircleShape,
                        )
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (isLast) 0.dp else 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
            )
            rows.forEach { (label, value) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}
