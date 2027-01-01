package com.soundly.ui.componentes

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.mediarouter.media.MediaControlIntent
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.soundly.R
import com.soundly.player.AudioOutputSnapshot
import com.soundly.player.AudioOutputStatus
import com.soundly.player.AudioRouting
import com.soundly.player.LyricLine
import com.soundly.player.PlayerUiState
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

val ProgressiveEasing = CubicBezierEasing(0.48f, 0.15f, 0.25f, 1f)

internal const val MARQUEE_ARTIST_STAGGER_MS = 3_000L
internal const val MARQUEE_REST_MS = 2_000L
internal const val MARQUEE_DP_PER_SEC = 30f
internal val MARQUEE_GAP = 32.dp

internal fun syncedLinesOf(state: PlayerUiState): List<LyricLine> {
    return state.lyrics.syncedLines.ifEmpty {
        state.lyrics.structuredLines.map {
            LyricLine(
                timestampMs = it.startMs,
                text = it.text,
                translation = it.translation,
                secondaryTexts = it.secondaryLines.map { v -> v.text },
                speaker = it.speaker,
                lane = it.lane
            )
        }
    }
}

internal fun isSyncedLyricLines(syncedLines: List<LyricLine>): Boolean {
    return syncedLines.isNotEmpty() && syncedLines.any { it.timestampMs != null }
}

@Composable
internal fun MarqueeText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    startDelayMillis: Long = 0L,
    leading: (@Composable () -> Unit)? = null,
    onOverflowChange: (Boolean) -> Unit = {},
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(6.dp))
        }
        if (!enabled) {
            Text(
                text = text,
                style = style,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            return@Row
        }
        BoxWithConstraints(Modifier.weight(1f, fill = false).clipToBounds()) {
            val maxWidthPx = constraints.maxWidth
            val layout = remember(text, style, maxWidthPx) {
                textMeasurer.measure(text = text, style = style, maxLines = 1, softWrap = false)
            }
            val overflowing = layout.size.width > maxWidthPx
            LaunchedEffect(overflowing) { onOverflowChange(overflowing) }

            val travelPx = if (overflowing) {
                layout.size.width + with(density) { MARQUEE_GAP.roundToPx() }
            } else {
                0
            }

            val offsetX = remember { Animatable(0f) }
            val awake = LocalPlayerAwake.current
            LaunchedEffect(text, travelPx, startDelayMillis, awake) {
                offsetX.snapTo(0f)
                if (travelPx <= 0) return@LaunchedEffect
                awaitPlayerAwake(awake)
                val pxPerMs = with(density) { MARQUEE_DP_PER_SEC.dp.toPx() } / 1000f
                val scrollMs = (travelPx / pxPerMs).roundToInt().coerceAtLeast(400)
                delay(startDelayMillis)
                while (true) {
                    offsetX.animateTo(-travelPx.toFloat(), tween(scrollMs, easing = LinearEasing))
                    offsetX.snapTo(0f)
                    delay(MARQUEE_REST_MS)
                }
            }

            val scrolledPastStart by remember { derivedStateOf { offsetX.value < -0.5f } }
            Box(
                modifier = if (overflowing) {
                    Modifier.fadingEdges(
                        width = LINE_FADE,
                        start = scrolledPastStart,
                        end = true,
                    )
                } else {
                    Modifier
                },
            ) {
                Row(
                    modifier = Modifier
                        .wrapContentWidth(align = Alignment.Start, unbounded = true)
                        .graphicsLayer { translationX = offsetX.value },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MarqueeLine(text = text, style = style, color = color)
                    if (overflowing) {
                        Spacer(Modifier.width(MARQUEE_GAP))
                        MarqueeLine(text = text, style = style, color = color)
                    }
                }
            }
        }
    }
}

@Composable
private fun MarqueeLine(text: String, style: TextStyle, color: Color) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Visible,
    )
}

data class DesignParams(
    val isVeryShortScreen: Boolean,
    val isTinyScreen: Boolean,
    val isUltraShortScreen: Boolean,
    val isNarrowScreen: Boolean,
    val layoutRoom: Float,
    val horizontalPadding: Dp,
    val verticalPadding: Dp,
    val heroSectionMinHeight: Dp,
    val artworkMaxHeight: Dp,
    val artworkWidthFraction: Float,
    val artworkShape: Shape,
    val compactControls: Boolean,
    val heroElementGap: Dp,
    val titleBlockGap: Dp,
    val headerVerticalPadding: Dp,
    val titleBlockVerticalPadding: Dp,
    val sectionSpacer: Dp,
    val extraControlsSpacer: Dp,
    val sideButtonSize: Dp,
    val sideButtonIconSize: Dp,
    val sideButtonHorizontalPadding: Dp,
    val mainButtonSize: Dp,
    val mainButtonIconSize: Dp,
    val mainButtonCornerRadius: Dp,
    val controlRowHeight: Dp,
    val titleStyle: TextStyle,
    val artistStyle: TextStyle,
    val timeStyle: TextStyle,
    val mainSliderSpacing: Dp,
    val playbackBandGap: Dp,
    val secondaryControlsPadding: Dp
)

data class PlayerColorScheme(
    val containerColor: Color,
    val onColor: Color,
    val subColor: Color,
    val tertiaryColor: Color,
    val buttonSurface: Color
)

@Composable
fun rememberCurrentRoute(): MediaRouter.RouteInfo? {
    if (LocalInspectionMode.current) return null
    
    val context = LocalContext.current
    val mediaRouter = try {
        MediaRouter.getInstance(context)
    } catch (_: Exception) {
        null
    } ?: return null
    
    var currentRoute by remember { mutableStateOf(mediaRouter.selectedRoute) }

    DisposableEffect(Unit) {
        val selector = MediaRouteSelector.Builder()
            .addControlCategory(MediaControlIntent.CATEGORY_LIVE_AUDIO)
            .build()
        val callback = object : MediaRouter.Callback() {
            override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
                currentRoute = route
            }
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
                if (route.id == currentRoute.id) {
                    currentRoute = route
                }
            }
            override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) {
                currentRoute = router.selectedRoute
            }
        }
        mediaRouter.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        onDispose {
            mediaRouter.removeCallback(callback)
        }
    }
    return currentRoute
}

fun getRouteIcon(route: MediaRouter.RouteInfo?): ImageVector {
    if (route == null) return Icons.Rounded.PhoneAndroid
    val name = route.name.lowercase()
    return when {
        route.isDefault -> Icons.Rounded.PhoneAndroid
        name.contains("bluetooth") || name.contains("bt") ||
                route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH_A2DP -> Icons.Rounded.Bluetooth
        name.contains("headphone") || name.contains("headset") ||
                name.contains("auricular") || name.contains("audifono") -> Icons.Rounded.Headphones
        name.contains("speaker") || name.contains("altavoz") -> Icons.Rounded.Speaker
        name.contains("tv") || name.contains("cast") || name.contains("chromecast") -> Icons.Rounded.Cast
        else -> Icons.Rounded.PhoneAndroid
    }
}

@Composable
fun rememberPipelineOutput(): AudioOutputSnapshot {
    val output by AudioOutputStatus.current.collectAsState()
    return output
}

fun outputDeviceLabel(context: Context, snapshot: AudioOutputSnapshot): String {
    if (snapshot.deviceName.isNotBlank()) return snapshot.deviceName
    val res = when (snapshot.kind) {
        AudioRouting.Kind.WIRED -> R.string.audio_output_wired
        AudioRouting.Kind.USB -> R.string.audio_output_usb
        AudioRouting.Kind.BLUETOOTH -> R.string.audio_output_bluetooth
        AudioRouting.Kind.HDMI -> R.string.audio_output_hdmi
        AudioRouting.Kind.PHONE, AudioRouting.Kind.OTHER -> R.string.device_name_default
    }
    return context.getString(res)
}

fun outputKindIcon(kind: AudioRouting.Kind): ImageVector = when (kind) {
    AudioRouting.Kind.BLUETOOTH -> Icons.Rounded.Bluetooth
    AudioRouting.Kind.WIRED -> Icons.Rounded.Headphones
    AudioRouting.Kind.USB -> Icons.Rounded.Usb
    AudioRouting.Kind.HDMI -> Icons.Rounded.SettingsInputHdmi
    AudioRouting.Kind.PHONE, AudioRouting.Kind.OTHER -> Icons.Rounded.PhoneAndroid
}

fun getRouteName(context: android.content.Context, route: MediaRouter.RouteInfo?): String {
    if (route == null || route.isDefault || route.name.lowercase().contains("dispositivo")) {
        return context.getString(R.string.device_name_default)
    } else {
        return route.name
    }
}
