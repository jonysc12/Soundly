package com.soundly.ui.componentes

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material3.Icon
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.mediarouter.media.MediaControlIntent
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.soundly.R
import com.soundly.player.AudioOutputSnapshot
import com.soundly.player.AudioOutputStatus
import com.soundly.player.AudioRouting
import com.soundly.player.PlaybackViewModel
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import ui.feice.mochi.anim.MochiMotions
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetContent
import ui.feice.mochi.basic.MochiSheetDetent
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetState
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text as MochiText
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.effect.content.MochiBlurCrossfade
import ui.feice.mochi.effect.content.MochiBlurText
import ui.feice.mochi.effect.content.MochiBlurVisibility
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListColors
import ui.feice.mochi.list.MochiListDefaults
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection
import ui.feice.mochi.list.MochiListSliderRow
import ui.feice.mochi.navigation.MochiBackButton
import ui.feice.mochi.navigation.MochiNavDefaults
import ui.feice.mochi.navigation.MochiNavHost
import ui.feice.mochi.navigation.rememberMochiNavigator
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiColorScheme
import ui.feice.mochi.theme.MochiMaterials
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.utils.rememberMochiHaptics

private val SolidSheetMaterials = MochiMaterials(scrollEdge = null)

private const val ROUTE_DEVICES = "devices"
private const val ROUTE_CAST = "cast"
private const val ROUTE_PIPELINE = "pipeline"
private const val CLOSE_NAV_ID = "device_sheet_close"

private fun isCastRoute(route: MediaRouter.RouteInfo): Boolean {
    if (route.isDefault) return false
    val name = route.name.lowercase()
    return route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV ||
        name.contains("cast") ||
        name.contains("chromecast") ||
        name.contains("google home")
}

/**
 * Remembers a [MochiSheetState] configured with Medium and Large detents for [DeviceControlSheet].
 */
@Composable
fun rememberDeviceControlSheetState(): MochiSheetState =
    rememberMochiSheetState(
        detents = listOf(MochiSheetDetent.Medium, MochiSheetDetent.Large),
        initial = MochiSheetDetent.Medium,
    )

/**
 * Mochi bottom sheet for selecting audio output devices, Google Cast routes, media volume,
 * and inspecting the active audio signal pipeline.
 */
@Composable
fun DeviceControlSheet(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    containerColor: Color,
    onColor: Color,
    isCasting: Boolean = false,
    sheetState: MochiSheetState = rememberDeviceControlSheetState(),
) {
    if (LocalInspectionMode.current) {
        Box(modifier = Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
            MochiText("Device Control Preview", color = onColor)
        }
        return
    }
    if (!isOpen && !sheetState.isVisible) return

    val nav = rememberMochiNavigator(ROUTE_DEVICES)
    LaunchedEffect(isOpen) {
        if (isOpen) {
            sheetState.show()
        } else if (sheetState.isVisible) {
            sheetState.hide()
        }
    }

    val sheetScheme = rememberSheetMochiScheme(containerColor = containerColor, onColor = onColor)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val handleDismiss = remember(nav) {
        {
            if (nav.canPop) nav.popTo(0)
            latestOnDismiss()
        }
    }

    MochiTheme(
        colors = sheetScheme,
        textStyles = MochiTheme.textStyles,
        shapes = MochiTheme.shapes,
        motionScheme = MochiTheme.motionScheme,
        materials = SolidSheetMaterials,
        systemBarAppearance = false,
    ) {
        MochiSheet(
            state = sheetState,
            color = containerColor,
            hideNavigationBar = false,
            navigator = nav,
            onDismiss = handleDismiss,
        ) {
            DeviceControlSheetBody(
                isOpen = isOpen,
                isCasting = isCasting,
                containerColor = containerColor,
                onColor = onColor,
                isDark = sheetScheme.isDark,
                nav = nav,
                sheetState = sheetState,
            )
        }
    }
}

@Composable
private fun DeviceControlSheetBody(
    isOpen: Boolean,
    isCasting: Boolean,
    containerColor: Color,
    onColor: Color,
    isDark: Boolean,
    nav: ui.feice.mochi.navigation.MochiNavigator,
    sheetState: MochiSheetState,
) {
    val context = LocalContext.current
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var mediaRouter by remember(context) { mutableStateOf<MediaRouter?>(null) }

    val selector = remember {
        MediaRouteSelector.Builder()
            .addControlCategory(MediaControlIntent.CATEGORY_LIVE_AUDIO)
            .addControlCategory(MediaControlIntent.CATEGORY_REMOTE_PLAYBACK)
            .addControlCategory(
                CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            )
            .build()
    }

    var outputs by remember { mutableStateOf<List<AudioRouting.Device>>(emptyList()) }
    var castRoutes by remember { mutableStateOf<List<MediaRouter.RouteInfo>>(emptyList()) }
    var selectedCastId by remember { mutableStateOf("") }
    var selectedCastName by remember { mutableStateOf("") }

    val audioRefreshRequests = remember { Channel<Boolean>(Channel.CONFLATED) }
    val castRefreshRequests = remember { Channel<Boolean>(Channel.CONFLATED) }

    fun readCastRoutes(router: MediaRouter) {
        val selected = router.selectedRoute
        val nextId = selected.id
        val nextName = selected.name
        val nextRoutes = router.routes.filter { route ->
            !route.isDefault && route.matchesSelector(selector) &&
                (route.playbackType == MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE || isCastRoute(route))
        }
        if (selectedCastId != nextId) selectedCastId = nextId
        if (selectedCastName != nextName) selectedCastName = nextName
        if (castRoutes.size != nextRoutes.size ||
            castRoutes.zip(nextRoutes).any { (a, b) -> a.id != b.id || a.name != b.name }
        ) {
            castRoutes = nextRoutes
        }
    }

    LaunchedEffect(audioManager) {
        audioRefreshRequests.receiveAsFlow().collectLatest { immediate ->
            if (!immediate) delay(120L)
            val nextOutputs = withContext(Dispatchers.Default) {
                AudioRouting.outputs(audioManager)
            }
            if (outputs != nextOutputs) {
                outputs = nextOutputs
            }
        }
    }

    LaunchedEffect(context) {
        castRefreshRequests.receiveAsFlow().collectLatest { immediate ->
            if (!immediate) delay(260L)
            val router = mediaRouter ?: MediaRouter.getInstance(context).also { mediaRouter = it }
            readCastRoutes(router)
        }
    }

    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        audioRefreshRequests.trySend(true)
    }

    DisposableEffect(isOpen) {
        if (!isOpen) {
            onDispose { }
        } else {
            audioRefreshRequests.trySend(true)
            castRefreshRequests.trySend(true)
            if (Build.VERSION.SDK_INT >= 31 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            ) {
                askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }

            val handler = Handler(Looper.getMainLooper())
            val deviceCallback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    audioRefreshRequests.trySend(false)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                    audioRefreshRequests.trySend(false)
                }
            }
            audioManager.registerAudioDeviceCallback(deviceCallback, handler)

            onDispose {
                audioManager.unregisterAudioDeviceCallback(deviceCallback)
            }
        }
    }

    val isCastRouteActive = nav.current == ROUTE_CAST
    DisposableEffect(isOpen, isCastRouteActive) {
        if (!isOpen) {
            onDispose { }
        } else {
            val router = mediaRouter ?: MediaRouter.getInstance(context).also { mediaRouter = it }
            val callback = object : MediaRouter.Callback() {
                override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) {
                    castRefreshRequests.trySend(false)
                }

                override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) {
                    castRefreshRequests.trySend(false)
                }

                override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
                    if (isCastRouteActive || route.isSelected) {
                        castRefreshRequests.trySend(false)
                    }
                }

                override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
                    castRefreshRequests.trySend(true)
                }
            }
            val flags = if (isCastRouteActive) MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN else 0
            router.addCallback(selector, callback, flags)
            onDispose {
                router.removeCallback(callback)
            }
        }
    }

    val listColors = MochiListDefaults.colors()
    val scrimColor = remember(isDark) { Color.Black.copy(alpha = if (isDark) 0.36f else 0.16f) }
    val onBack = remember(nav) { { nav.pop(); Unit } }
    val onClose = remember(sheetState) { { sheetState.hide() } }
    val onOpenCast = remember(nav) { { nav.push(ROUTE_CAST) } }
    val onOpenPipeline = remember(nav) { { nav.push(ROUTE_PIPELINE) } }
    val latestIsCasting by rememberUpdatedState(isCasting)
    val onSelectDevice = remember(context) {
        { device: AudioRouting.Device ->
            if (latestIsCasting) {
                val router = mediaRouter ?: MediaRouter.getInstance(context).also { mediaRouter = it }
                stopCasting(context, router)
            }
            AudioRouting.select(device.id)
        }
    }
    val onSelectCast = remember(nav, context) {
        { selectedRoute: MediaRouter.RouteInfo ->
            val router = mediaRouter ?: MediaRouter.getInstance(context).also { mediaRouter = it }
            router.selectRoute(selectedRoute)
            nav.pop()
            Unit
        }
    }
    val onStopCast = remember(nav, context) {
        {
            val router = mediaRouter ?: MediaRouter.getInstance(context).also { mediaRouter = it }
            stopCasting(context, router)
            nav.pop()
            Unit
        }
    }

    val playbackViewModel: PlaybackViewModel = hiltViewModel()
    val castVideoState by remember(playbackViewModel) {
        playbackViewModel.uiState.map { it.isCastVideoEnabled to it.isCastingVideo }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = true to false)
    val onCastVideoToggle = remember(playbackViewModel) {
        { enabled: Boolean -> playbackViewModel.setCastVideoEnabled(enabled) }
    }

    MochiNavHost(
        navigator = nav,
        modifier = Modifier.fillMaxSize(),
        windowGlass = false,
        spec = MochiNavDefaults.spec(
            scrim = scrimColor,
            pushBackdrop = containerColor,
        ),
    ) { route ->
        when (route) {
            ROUTE_CAST -> CastPage(
                routes = castRoutes,
                selectedId = selectedCastId,
                isCasting = isCasting,
                castVideoEnabled = castVideoState.first,
                isCastingVideo = castVideoState.second,
                containerColor = containerColor,
                onColor = onColor,
                listColors = listColors,
                onBack = onBack,
                onClose = onClose,
                onSelect = onSelectCast,
                onCastVideoToggle = onCastVideoToggle,
                onStop = onStopCast,
            )

            ROUTE_PIPELINE -> PipelinePage(
                listColors = listColors,
                onBack = onBack,
                onClose = onClose,
            )

            else -> DevicesPage(
                context = context,
                audioManager = audioManager,
                outputs = outputs,
                isCasting = isCasting,
                castName = if (isCasting && selectedCastName.isNotBlank()) {
                    selectedCastName
                } else {
                    stringResource(R.string.cast_dialog_title)
                },
                containerColor = containerColor,
                onColor = onColor,
                listColors = listColors,
                onSelectDevice = onSelectDevice,
                onOpenCast = onOpenCast,
                onOpenPipeline = onOpenPipeline,
                onClose = onClose,
            )
        }
    }
}

@Composable
private fun rememberSheetMochiScheme(
    containerColor: Color,
    onColor: Color,
): MochiColorScheme {
    val base = MochiTheme.colorScheme
    val isDark = containerColor.luminance() < 0.5f
    val cardSurface = lerp(containerColor, onColor, if (isDark) 0.11f else 0.07f)
    val tonalSurface = lerp(containerColor, onColor, if (isDark) 0.17f else 0.11f)
    return remember(base, containerColor, onColor, isDark, cardSurface, tonalSurface) {
        base.copy(
            isDark = isDark,
            primary = onColor,
            onPrimary = containerColor,
            secondary = onColor.copy(alpha = 0.85f),
            secondaryContainer = tonalSurface,
            onSecondaryContainer = onColor,
            surface = containerColor,
            background = containerColor,
            onSurface = onColor,
            onBackground = onColor,
            onSurfaceVariant = onColor.copy(alpha = 0.68f),
            surfaceContainerLowest = cardSurface,
            surfaceContainerLow = containerColor,
            surfaceContainer = containerColor,
            surfaceContainerHigh = cardSurface,
            surfaceContainerHighest = tonalSurface,
            outline = onColor.copy(alpha = 0.35f),
            outlineVariant = onColor.copy(alpha = 0.16f),
        )
    }
}

private fun stopCasting(context: Context, router: MediaRouter) {
    runCatching { CastContext.getSharedInstance(context).sessionManager.endCurrentSession(true) }
    runCatching { router.selectRoute(router.defaultRoute) }
}

@Composable
private fun SheetCloseButton(onClick: () -> Unit) {
    MochiBarIconButton(
        onClick = onClick,
        navId = CLOSE_NAV_ID,
        contentKey = CLOSE_NAV_ID,
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(android.R.string.cancel),
            modifier = Modifier.size(18.dp),
        )
    }
}

private val OutputTileColorSpec = spring<Color>(dampingRatio = 0.9f, stiffness = MochiMotions.stiffnessFor(0.32f))

@Composable
private fun OutputDeviceTile(
    icon: ImageVector,
    selected: Boolean,
    containerColor: Color,
    onColor: Color,
) {
    val tileShape = remember { MochiRoundedRectangle(6.25.dp) }
    val bgColor by animateColorAsState(
        targetValue = if (selected) onColor else onColor.copy(alpha = 0.14f),
        animationSpec = OutputTileColorSpec,
        label = "outputTileBg",
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) containerColor else onColor,
        animationSpec = OutputTileColorSpec,
        label = "outputTileIcon",
    )
    Box(
        modifier = Modifier
            .size(28.dp)
            .mochiBounce(selected, depth = 0.18f)
            .background(bgColor, tileShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(17.dp),
        )
    }
}

private data class DevicesOutputSlice(
    val deviceId: Int?,
    val kind: AudioRouting.Kind,
    val floatActive: Boolean,
    val sampleRateHz: Int?,
)

@Composable
private fun rememberPrecisionRate(floatActive: Boolean, sampleRateHz: Int?): String {
    val precision = stringResource(
        if (floatActive) R.string.audio_pcm_float else R.string.audio_pcm_16
    )
    val rate = sampleRateHz?.takeIf { it > 0 }?.let { " · ${AudioOutputStatus.formatSampleRate(it)}" }.orEmpty()
    return precision + rate
}

@Composable
private fun DevicesPage(
    context: Context,
    audioManager: AudioManager,
    outputs: List<AudioRouting.Device>,
    isCasting: Boolean,
    castName: String,
    containerColor: Color,
    onColor: Color,
    listColors: MochiListColors,
    onSelectDevice: (AudioRouting.Device) -> Unit,
    onOpenCast: () -> Unit,
    onOpenPipeline: () -> Unit,
    onClose: () -> Unit,
) {
    val haptics = rememberMochiHaptics()
    val outputSliceFlow = remember {
        AudioOutputStatus.current
            .map { DevicesOutputSlice(it.deviceId, it.kind, it.floatActive, it.sampleRateHz) }
            .distinctUntilChanged()
    }
    val initialSlice = remember {
        val cur = AudioOutputStatus.current.value
        DevicesOutputSlice(cur.deviceId, cur.kind, cur.floatActive, cur.sampleRateHz)
    }
    val output by outputSliceFlow.collectAsStateWithLifecycle(initialValue = initialSlice)
    val precisionRate = rememberPrecisionRate(output.floatActive, output.sampleRateHz)
    val activeId = output.deviceId
    Column(modifier = Modifier.fillMaxSize()) {
        MochiSheetHeader(
            title = stringResource(R.string.device_sheet_title),
            actions = { SheetCloseButton(onClick = onClose) },
        )
        MochiSheetContent(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            MochiListSection(
                header = precisionRate,
                colors = listColors,
                animateHeight = false,
            ) {
                outputs.forEach { device ->
                    key(device.id) {
                        val isSelected = !isCasting && activeId != null && device.id == activeId
                        val name = device.name.ifBlank {
                            outputDeviceLabel(context, AudioOutputSnapshot(deviceName = "", kind = device.kind))
                        }
                        MochiListRow(
                            title = name,
                            subtitle = when {
                                isSelected -> precisionRate
                                device.kind == AudioRouting.Kind.USB -> stringResource(R.string.audio_usb_connected)
                                else -> null
                            },
                            leadingStyle = MochiListLeadingStyle.Tile,
                            leading = {
                                OutputDeviceTile(
                                    icon = outputKindIcon(device.kind),
                                    selected = isSelected,
                                    containerColor = containerColor,
                                    onColor = onColor,
                                )
                            },
                            checked = isSelected,
                            colors = listColors,
                            onClick = {
                                haptics.confirm()
                                if (!isSelected) onSelectDevice(device)
                            },
                        )
                    }
                }

                MochiListRow(
                    title = castName,
                    subtitle = stringResource(
                        if (isCasting) R.string.device_status_casting else R.string.cast_dialog_subtitle
                    ),
                    leadingStyle = MochiListLeadingStyle.Tile,
                    leading = {
                        OutputDeviceTile(
                            icon = if (isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                            selected = isCasting,
                            containerColor = containerColor,
                            onColor = onColor,
                        )
                    },
                    checked = isCasting,
                    chevron = true,
                    colors = listColors,
                    onClick = onOpenCast,
                )
            }

            VolumeControlSection(
                context = context,
                audioManager = audioManager,
                listColors = listColors,
            )

            MochiListSection(colors = listColors, animateHeight = false) {
                MochiListRow(
                    title = stringResource(R.string.audio_pipeline),
                    subtitle = precisionRate,
                    leadingStyle = MochiListLeadingStyle.Tile,
                    leading = {
                        OutputDeviceTile(
                            icon = Icons.Rounded.GraphicEq,
                            selected = false,
                            containerColor = containerColor,
                            onColor = onColor,
                        )
                    },
                    chevron = true,
                    colors = listColors,
                    onClick = onOpenPipeline,
                )
            }
        }
    }
}

@Composable
private fun VolumeControlSection(
    context: Context,
    audioManager: AudioManager,
    listColors: MochiListColors,
) {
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
            val elapsed = android.os.SystemClock.uptimeMillis() - lastDragEndMs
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
            android.provider.Settings.System.CONTENT_URI,
            true,
            observer,
        )
        onDispose {
            context.contentResolver.unregisterContentObserver(observer)
        }
    }

    val isMuted by remember { derivedStateOf { sliderVolume.roundToInt() == 0 } }
    val onSliderChange = remember(volumeUpdates) {
        { v: Float ->
            isDragging = true
            val max = maxVolume
            val clamped = v.coerceIn(0f, max.toFloat())
            sliderVolume = clamped
            val step = clamped.roundToInt().coerceIn(0, max)
            if (step != lastAppliedStep) {
                lastAppliedStep = step
                volumeUpdates.trySend(step)
            }
        }
    }
    val onSliderFinish = remember {
        {
            isDragging = false
            lastDragEndMs = android.os.SystemClock.uptimeMillis()
        }
    }

    MochiListSection(
        header = stringResource(R.string.device_sheet_volume),
        colors = listColors,
        animateHeight = false,
    ) {
        VolumeSliderRowIsolated(
            sliderVolumeProvider = { sliderVolume },
            maxVolume = maxVolume,
            isMutedProvider = { isMuted },
            onSliderChange = onSliderChange,
            onSliderFinish = onSliderFinish,
            listColors = listColors,
        )
    }
}

@Composable
private fun VolumeSliderRowIsolated(
    sliderVolumeProvider: () -> Float,
    maxVolume: Int,
    isMutedProvider: () -> Boolean,
    onSliderChange: (Float) -> Unit,
    onSliderFinish: () -> Unit,
    listColors: MochiListColors,
) {
    val muted = isMutedProvider()
    MochiListSliderRow(
        value = sliderVolumeProvider(),
        onValueChange = onSliderChange,
        onValueChangeFinished = onSliderFinish,
        valueRange = 0f..maxVolume.toFloat(),
        colors = listColors,
        leading = {
            Icon(
                imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff
                else Icons.AutoMirrored.Rounded.VolumeDown,
                contentDescription = null,
                modifier = Modifier
                    .size(19.dp)
                    .mochiBounce(muted),
            )
        },
        trailing = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                modifier = Modifier.size(19.dp),
            )
        },
    )
}

@Composable
private fun CastPage(
    routes: List<MediaRouter.RouteInfo>,
    selectedId: String,
    isCasting: Boolean,
    castVideoEnabled: Boolean,
    isCastingVideo: Boolean,
    containerColor: Color,
    onColor: Color,
    listColors: MochiListColors,
    onBack: () -> Unit,
    onClose: () -> Unit,
    onSelect: (MediaRouter.RouteInfo) -> Unit,
    onCastVideoToggle: (Boolean) -> Unit,
    onStop: () -> Unit,
) {
    val haptics = rememberMochiHaptics()
    Column(modifier = Modifier.fillMaxSize()) {
        MochiSheetHeader(
            title = stringResource(R.string.cast_dialog_title),
            navigationIcon = { MochiBackButton(onClick = onBack) },
            actions = { SheetCloseButton(onClick = onClose) },
        )
        MochiSheetContent(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            MochiBlurCrossfade(
                targetState = routes.isEmpty(),
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) { empty ->
                if (empty) {
                    MochiListSection(
                        header = stringResource(R.string.cast_dialog_subtitle),
                        colors = listColors,
                        animateHeight = false,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            MochiActivityIndicator(
                                size = 24.dp,
                                color = onColor.copy(alpha = 0.85f),
                            )
                            MochiBlurText(
                                text = stringResource(R.string.cast_searching),
                                color = onColor,
                                style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                                contentAlignment = Alignment.Center,
                            )
                            MochiText(
                                text = stringResource(R.string.cast_searching_hint),
                                color = onColor.copy(alpha = 0.65f),
                                style = MochiTheme.textStyles.footnote.copy(textAlign = TextAlign.Center),
                            )
                        }
                    }
                } else {
                    MochiListSection(
                        header = stringResource(R.string.cast_dialog_subtitle),
                        colors = listColors,
                        animateHeight = false,
                    ) {
                        routes.forEach { route ->
                            key(route.id) {
                                val selected = isCasting && route.id == selectedId
                                MochiListRow(
                                    title = route.name,
                                    subtitle = if (selected) stringResource(R.string.device_status_casting) else null,
                                    leadingStyle = MochiListLeadingStyle.Tile,
                                    leading = {
                                        OutputDeviceTile(
                                            icon = if (selected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                            selected = selected,
                                            containerColor = containerColor,
                                            onColor = onColor,
                                        )
                                    },
                                    checked = selected,
                                    colors = listColors,
                                    onClick = {
                                        haptics.confirm()
                                        if (!selected) onSelect(route)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            MochiListSection(
                colors = listColors,
                animateHeight = false,
            ) {
                MochiListRow(
                    title = stringResource(R.string.cast_video_title),
                    subtitle = stringResource(
                        if (isCasting && isCastingVideo) R.string.cast_video_active_subtitle
                        else R.string.cast_video_subtitle,
                    ),
                    leadingStyle = MochiListLeadingStyle.Tile,
                    leading = {
                        OutputDeviceTile(
                            icon = Icons.Rounded.OndemandVideo,
                            selected = castVideoEnabled,
                            containerColor = containerColor,
                            onColor = onColor,
                        )
                    },
                    trailing = {
                        MochiSwitch(
                            checked = castVideoEnabled,
                            onCheckedChange = { enabled ->
                                haptics.confirm()
                                onCastVideoToggle(enabled)
                            },
                        )
                    },
                    colors = listColors,
                    onClick = {
                        haptics.confirm()
                        onCastVideoToggle(!castVideoEnabled)
                    },
                )
            }

            MochiBlurVisibility(visible = isCasting, modifier = Modifier.fillMaxWidth()) {
                MochiButton(
                    onClick = {
                        haptics.confirm()
                        onStop()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    style = MochiButtonStyle.Tonal,
                    colors = MochiButtonDefaults.colors(style = MochiButtonStyle.Tonal),
                ) {
                    MochiText(
                        text = stringResource(R.string.cast_stop),
                        style = MochiTheme.textStyles.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

@Composable
private fun PipelinePage(
    listColors: MochiListColors,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val output by AudioOutputStatus.current.collectAsStateWithLifecycle()
    val inputRate = output.inputSampleRateHz
    val outputRate = output.sampleRateHz
    val rateLine = when {
        inputRate != null && outputRate != null ->
            "${AudioOutputStatus.formatSampleRate(inputRate)} → ${AudioOutputStatus.formatSampleRate(outputRate)}"
        inputRate != null -> AudioOutputStatus.formatSampleRate(inputRate)
        outputRate != null -> AudioOutputStatus.formatSampleRate(outputRate)
        else -> "—"
    }
    val resampled = inputRate != null && outputRate != null && inputRate != outputRate
    val altering = when {
        output.vocalStudioOn -> stringResource(R.string.vocal_studio_screen_title)
        output.automixOn -> stringResource(R.string.audio_automix_title)
        output.crossfadeOn -> stringResource(R.string.audio_crossfade_title)
        output.normalizationOn -> stringResource(R.string.audio_normalization_title)
        output.equalizerOn -> stringResource(R.string.audio_equalizer_title)
        output.monoOn -> stringResource(R.string.audio_mono_title)
        else -> null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MochiSheetHeader(
            title = stringResource(R.string.audio_pipeline),
            navigationIcon = { MochiBackButton(onClick = onBack) },
            actions = { SheetCloseButton(onClick = onClose) },
        )
        MochiSheetContent(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            PipelineSectionCard(
                header = stringResource(R.string.pipeline_track),
                footer = stringResource(R.string.audio_pipeline_subtitle),
                listColors = listColors,
                rows = listOf(
                    stringResource(R.string.pipeline_format) to codecLabel(output.mimeType),
                    stringResource(R.string.pipeline_channels) to channelLabel(output.channelCount),
                    stringResource(R.string.pipeline_bitrate) to (
                        output.bitrateBps?.takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: "—"
                        ),
                ),
            )

            PipelineSectionCard(
                header = stringResource(R.string.pipeline_decoder),
                listColors = listColors,
                rows = listOf(
                    stringResource(R.string.pipeline_decoder_name) to (output.decoderName ?: "—"),
                    stringResource(R.string.pipeline_sample_rate) to (
                        inputRate?.let(AudioOutputStatus::formatSampleRate) ?: "—"
                        ),
                ),
            )

            PipelineSectionCard(
                header = stringResource(R.string.pipeline_resampler),
                listColors = listColors,
                rows = listOf(
                    stringResource(R.string.pipeline_io_rate) to rateLine,
                    stringResource(R.string.pipeline_type) to stringResource(
                        if (resampled) R.string.pipeline_resampled else R.string.pipeline_passthrough
                    ),
                ),
            )

            PipelineSectionCard(
                header = stringResource(R.string.pipeline_dsp),
                listColors = listColors,
                rows = listOf(
                    stringResource(R.string.pipeline_pcm_format) to stringResource(
                        if (output.floatActive) R.string.audio_pcm_float else R.string.audio_pcm_16
                    ),
                    stringResource(R.string.pipeline_bit_exact) to (
                        altering?.let { stringResource(R.string.pipeline_no_stage, it) }
                            ?: stringResource(R.string.pipeline_yes)
                        ),
                ),
            )

            PipelineSectionCard(
                header = stringResource(R.string.pipeline_output_device),
                listColors = listColors,
                rows = listOf(
                    stringResource(R.string.device_sheet_title) to outputDeviceLabel(LocalContext.current, output),
                    stringResource(R.string.audio_output_precision_title) to stringResource(
                        if (output.floatActive) R.string.audio_pcm_float else R.string.audio_pcm_16
                    ),
                ),
            )
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun PipelineSectionCard(
    header: String,
    listColors: MochiListColors,
    rows: List<Pair<String, String>>,
    footer: String? = null,
) {
    MochiListSection(
        header = header,
        footer = footer,
        colors = listColors,
        animateHeight = false,
    ) {
        rows.forEach { (label, value) ->
            MochiListRow(
                title = label,
                value = value,
                colors = listColors,
            )
        }
    }
}

internal fun codecLabel(mime: String?): String = when (mime) {
    null, "" -> "—"
    "audio/mp4", "audio/mp4a-latm", "audio/aac" -> "AAC"
    "audio/webm", "audio/opus" -> "Opus"
    "audio/flac" -> "FLAC"
    "audio/mpeg", "audio/mp3" -> "MP3"
    "audio/ogg", "audio/vorbis" -> "Vorbis"
    "audio/raw" -> "PCM"
    else -> mime.substringAfter('/')
}

@Composable
private fun channelLabel(channels: Int?): String = when (channels) {
    null, 0 -> "—"
    1 -> stringResource(R.string.audio_mono_title)
    2 -> stringResource(R.string.pipeline_stereo)
    else -> channels.toString()
}
