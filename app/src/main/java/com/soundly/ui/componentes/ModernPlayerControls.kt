package com.soundly.ui.componentes

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableIntStateOf

/**
 * Apple Music's scrubber: a hairline capsule with no thumb knob, which
 * thickens under your finger and settles back when you let go.
 * Replicated verbatim from BitChord's ThinSlider.kt.
 */
@Composable
internal fun ThinSlider(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    loading: Boolean = false,
    idleHeight: Dp = 7.dp,
    activeHeight: Dp = 12.dp,
    activeColor: Color = Color.White.copy(alpha = 0.92f),
    inactiveColor: Color = Color.White.copy(alpha = 0.26f),
    vibrant: Boolean = false,
) {
    val valueProvider by rememberUpdatedState(value)
    var dragging by remember { mutableStateOf(false) }
    val heightState = animateDpAsState(
        targetValue = if (dragging) activeHeight else idleHeight,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "sliderHeight",
    )

    // El brillo tiene un compás mínimo aunque el cambio se resuelva al instante
    // — un desfase cacheado puede llegar en unos cientos de milisegundos — para
    // que su entrada, su barrido y su entrega a la barra de progreso se
    // reproduzcan siempre como una sola transformación continua, cuando quiera
    // que la espera haya empezado y terminado. Volver a cargando durante la
    // espera la cancela y el brillo simplemente se queda, así que alternar
    // rápido nunca parpadea la barra a mitad de la transformación.
    var shownLoading by remember { mutableStateOf(loading) }
    var sheenStart by remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(loading) {
        if (loading) {
            sheenStart = System.nanoTime()
            shownLoading = true
        } else {
            val remaining = LOADING_MIN_MS - (System.nanoTime() - sheenStart) / 1_000_000L
            if (remaining > 0) delay(remaining)
            shownLoading = false
        }
    }
    // El brillo reclama la barra entera mientras espera; el relleno se retrae a
    // nada y vuelve a entrar cuando el cambio aterriza.
    val fillFactorState = animateFloatAsState(
        targetValue = if (shownLoading) 0f else 1f,
        animationSpec = tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing),
        label = "fillFactor",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            // Generous invisible touch target — the visible bar is only ~7dp.
            .height(activeHeight + 22.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    dragging = true
                    onValueChange((down.position.x / size.width).coerceIn(0f, 1f))

                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!pointer.pressed) {
                            pointer.consume()
                            break
                        }
                        if (pointer.positionChanged()) {
                            onValueChange((pointer.position.x / size.width).coerceIn(0f, 1f))
                            pointer.consume()
                        }
                    }

                    dragging = false
                    onValueChangeFinished?.invoke()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(activeHeight)
                .vibrantChrome(vibrant),
        ) {
            if (size.width < 1f || size.height < 1f) return@Canvas
            val barH = heightState.value.toPx().coerceIn(1f, size.height)
            val top = (size.height - barH) / 2f
            val radius = CornerRadius(barH / 2f)
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(0f, top),
                size = Size(size.width, barH),
                cornerRadius = radius,
            )
            val fillFactor = fillFactorState.value
            val filled = size.width * valueProvider().coerceIn(0f, 1f) * fillFactor
            if (filled > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, top),
                    size = Size(
                        filled.coerceAtLeast(barH * fillFactor).coerceAtMost(size.width),
                        barH,
                    ),
                    cornerRadius = radius,
                )
            }
        }
        // Compuesto sólo mientras carga. La animación infinita no cuesta ningún
        // fotograma durante la reproducción normal, y AnimatedVisibility deja
        // que se retire con gracia.
        AnimatedVisibility(
            visible = shownLoading,
            enter = fadeIn(tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing)) +
                scaleIn(
                    animationSpec = tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing),
                    initialScale = 0f,
                    transformOrigin = TransformOrigin(0f, 0.5f),
                ),
            exit = fadeOut(tween(durationMillis = MORPH_MS, easing = FastOutSlowInEasing)),
        ) {
            MixSheen(
                heightState = heightState,
                maxHeight = activeHeight,
                color = if (vibrant) Color.White.copy(alpha = 0.92f) else activeColor,
                vibrant = vibrant,
            )
        }
    }
}

private const val SHEEN_BAND_FRACTION = 0.34f

/** Duración de un paso de la transformación — entrada, retracción, vuelta y salida, todo en la misma curva. */
private const val MORPH_MS = 450

/** Tiempo mínimo que el brillo se queda arriba, para que hasta un cambio instantáneo reproduzca su transformación. */
private const val LOADING_MIN_MS = 600L

/**
 * Un resalte barriendo todo el grosor de la barra — lo ya sonado y lo que no,
 * por igual — más o menos una vez por segundo, con el brillo propio del
 * relleno de progreso.
 *
 * Cargar no tiene una fracción medible que dibujar, así que un indicador
 * indeterminado tiene que dibujar *algo*: lo habitual es una línea fina que
 * reclama una astilla del alto del deslizador, y eso se lee como una segunda
 * barra, menor, creciendo de la primera. Esta banda en cambio toma todo el
 * grosor que el deslizador ya ocupa y se mueve a lo largo de él, así que la
 * espera parece la barra misma moviéndose en vez de un elemento ajeno aparcado
 * encima — sin hueco, sin ranura, sin desplazar los controles de abajo.
 *
 * Una pasada por segundo en vez de las dos de antes: más rápido y la banda es
 * un estrobo que el ojo sigue en vez de una espera que puede ignorar. La pasada
 * se invierte en cada orilla en vez de reiniciar desde la contraria.
 */
@Composable
private fun MixSheen(heightState: State<Dp>, maxHeight: Dp, color: Color, vibrant: Boolean = false) {
    val transition = rememberInfiniteTransition(label = "mixSheen")
    val phaseState = transition.animateFloat(
        initialValue = -SHEEN_BAND_FRACTION,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = LinearEasing),
            // Se invierte en vez de reiniciar: un reinicio teletransporta la
            // banda de vuelta a la orilla contraria cada segundo, y eso es un
            // tirón que el ojo atrapa cada vez. El ping-pong no tiene orilla de
            // la que caerse.
            repeatMode = RepeatMode.Reverse,
        ),
        label = "mixSheenPhase",
    )
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(maxHeight)
            .vibrantChrome(vibrant),
    ) {
        if (size.width < 1f || size.height < 1f) return@Canvas
        val barH = heightState.value.toPx().coerceIn(1f, size.height)
        val top = (size.height - barH) / 2f
        val band = size.width * SHEEN_BAND_FRACTION
        val x = phaseState.value * size.width
        drawRoundRect(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.5f to color,
                    1f to Color.Transparent,
                ),
                startX = x,
                endX = x + band,
            ),
            topLeft = Offset(0f, top),
            size = Size(size.width, barH),
            // La banda queda recortada a la misma cápsula con la que se dibuja
            // la pista: un rectángulo pelado dejaba esquinas cuadradas allí
            // donde el barrido cruzaba los extremos redondeados.
            cornerRadius = CornerRadius(barH / 2f),
        )
    }
}

/**
 * The seek bar, with elapsed and remaining either side under it and
 * [centerLabel] — where the audio quality badge sits — between them.
 *
 * Mientras hay una mezcla en curso, ese hueco central lo ocupa [MixingBadge]:
 * es el único sitio del reproductor donde el oyente ve que las dos pistas se
 * están cruzando.
 */
@Composable
internal fun PlayerScrubber(
    shown: () -> Float,
    durationMs: Long,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    loading: Boolean = false,
    mixing: Boolean = false,
    mixingStyleLabel: String? = null,
    centerLabel: @Composable () -> Unit = {},
) {
    val palette = sliderInk()
    val chromeRow = brightRowChrome()
    val chromeInk = brightRowInk()
    Column(Modifier.fillMaxWidth()) {
        ThinSlider(
            value = shown,
            onValueChange = onScrub,
            onValueChangeFinished = onScrubFinished,
            loading = loading,
            activeColor = palette.active,
            inactiveColor = palette.inactive,
            vibrant = palette.vibrant,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                // The slider's touch target extends well past the drawn bar,
                // so pull the labels back up under it.
                .offset(y = (-9).dp),
            contentAlignment = Alignment.Center,
        ) {
            ScrubberTimestampsRow(
                shown = shown,
                durationMs = durationMs,
                chromeModifier = chromeRow,
                ink = chromeInk,
            )
            Box(
                modifier = Modifier.matchParentSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (mixing) {
                    MixingBadge(
                        color = chromeInk,
                        styleLabel = mixingStyleLabel,
                        modifier = chromeRow,
                    )
                } else {
                    centerLabel()
                }
            }
        }
    }
}

@Composable
private fun ScrubberTimestampsRow(
    shown: () -> Float,
    durationMs: Long,
    chromeModifier: Modifier,
    ink: Color,
) {
    val shownProvider by rememberUpdatedState(shown)
    val elapsedSec by remember(durationMs) {
        derivedStateOf {
            ((shownProvider() * durationMs).toLong().coerceAtLeast(0L)) / 1000L
        }
    }
    val remainingSec by remember(durationMs) {
        derivedStateOf {
            ((durationMs - (shownProvider() * durationMs).toLong()).coerceAtLeast(0L)) / 1000L
        }
    }
    val baseStyle = MaterialTheme.typography.labelMedium
    val timeStyle = remember(baseStyle) {
        baseStyle.copy(fontFeatureSettings = "tnum")
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(chromeModifier),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = modernFormatTime(elapsedSec * 1000L),
            style = timeStyle,
            color = ink,
            maxLines = 1,
        )
        Text(
            text = "-" + modernFormatTime(remainingSec * 1000L),
            style = timeStyle,
            color = ink,
            maxLines = 1,
        )
    }
}

/**
 * "Mezclando": el aviso que va en medio del tiempo transcurrido y el total
 * mientras el reproductor cruza dos pistas, con el mismo barrido luminoso
 * que la insignia de alta calidad.
 */
@Composable
internal fun MixingBadge(
    color: Color,
    styleLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val style = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
    )
    val badgeText = if (!styleLabel.isNullOrBlank()) {
        stringResource(R.string.player_mixing_style, styleLabel)
    } else {
        stringResource(R.string.player_mixing)
    }
    Row(
        modifier = modifier.fillMaxWidth(0.60f),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShimmerText(
            text = badgeText,
            style = style,
            color = color,
            durationMillis = 2000,
        )
    }
}

/**
 * Previous, play/pause, next — the oversized transport glyphs with BitChord
 * custom vector drawables.
 *
 * [compact] is the landscape player on a phone, where the portrait player's
 * 92dp play target is a third of the window's height on its own.
 */
@Composable
internal fun TransportRow(
    isPlaying: Boolean,
    isLoading: Boolean,
    previousEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    compact: Boolean = false,
) {
    val playSize = if (compact) 58.dp else 74.dp
    val playTouch = if (compact) 76.dp else 92.dp
    val skipSize = if (compact) 44.dp else PLAYER_SKIP_ICON_SIZE
    val glyphColor = Color.White.copy(alpha = 0.94f)
    var prevTrigger by remember { mutableIntStateOf(0) }
    var nextTrigger by remember { mutableIntStateOf(0) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(playTouch),
        // SpaceAround, not SpaceEvenly: the outer margins take half a gap, so
        // the three buttons spread a little further apart from each other.
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SkipTransportButton(
            forward = false,
            trigger = prevTrigger,
            description = stringResource(R.string.cd_previous),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            color = glyphColor,
            enabled = previousEnabled,
            onClick = {
                prevTrigger++
                onPrevious()
            },
        )
        if (isLoading) {
            // Same footprint as the play/pause target — a smaller box here
            // would shunt everything below it on every load.
            Box(Modifier.size(playTouch), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = glyphColor,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(if (compact) 30.dp else 38.dp),
                )
            }
        } else {
            PlayPauseTransportButton(
                isPlaying = isPlaying,
                playDescription = stringResource(R.string.cd_play),
                pauseDescription = stringResource(R.string.cd_pause),
                size = playSize,
                touchSize = playTouch,
                color = glyphColor,
                onClick = onPlayPause,
            )
        }
        SkipTransportButton(
            forward = true,
            trigger = nextTrigger,
            description = stringResource(R.string.cd_next),
            size = skipSize,
            touchSize = PLAYER_SKIP_TOUCH_SIZE,
            heightScale = PLAYER_SKIP_HEIGHT_SCALE,
            color = glyphColor,
            enabled = nextEnabled,
            onClick = {
                nextTrigger++
                onNext()
            },
        )
    }
}

@Composable
private fun PlayPauseTransportButton(
    isPlaying: Boolean,
    playDescription: String,
    pauseDescription: String,
    size: Dp,
    touchSize: Dp,
    color: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(touchSize)
            .playerPressCircle(
                pressed = pressed,
                diameter = minOf(touchSize, 74.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        ExpandedPlayPauseMotion(
            playing = isPlaying,
            color = color,
            iconSize = size,
            pressed = pressed,
            playDescription = playDescription,
            pauseDescription = pauseDescription,
        )
    }
}

@Composable
private fun SkipTransportButton(
    forward: Boolean,
    trigger: Int,
    description: String,
    size: Dp,
    touchSize: Dp,
    heightScale: Float,
    color: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val alphaState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.30f,
        label = "skipAlpha",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .size(touchSize)
            .playerPressCircle(
                pressed = pressed && enabled,
                diameter = minOf(touchSize, 60.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        PlayerSkipMotion(
            forward = forward,
            trigger = trigger,
            color = color,
            iconSize = size,
            pressed = pressed && enabled,
            contentDescription = description,
            modifier = Modifier.graphicsLayer {
                alpha = alphaState.value
                scaleY = heightScale
            },
        )
    }
}

/** The skip glyphs' width, and their touch box, beside the larger play button. */
internal val PLAYER_SKIP_ICON_SIZE = 53.dp
internal val PLAYER_SKIP_TOUCH_SIZE = 53.dp

/**
 * The skip glyphs are drawn a little flatter than they are wide, so the pair
 * reads lower and longer next to the play button without losing any width.
 */
internal const val PLAYER_SKIP_HEIGHT_SCALE = 0.85f

/** ThinSlider's fixed touch target at the volume bar's size: 10dp + 22dp. */
internal val VOLUME_ROW_HEIGHT = 32.dp

/** The volume bar between its two speaker glyphs. */
@Composable
internal fun VolumeRow(
    value: () -> Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val palette = sliderInk()
    val speakerColor = brightRowInk()
    val rowChrome = brightRowChrome()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.VolumeDown,
            contentDescription = null,
            tint = speakerColor,
            modifier = Modifier.size(20.dp).then(rowChrome),
        )
        Spacer(Modifier.width(10.dp))
        ThinSlider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            idleHeight = 6.dp,
            activeHeight = 10.dp,
            activeColor = palette.active,
            inactiveColor = palette.inactive,
            vibrant = palette.vibrant,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Icon(
            Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            tint = speakerColor,
            modifier = Modifier.size(20.dp).then(rowChrome),
        )
    }
}

/**
 * The device's media-stream volume. Hardware keys and the system panel change
 * it behind the app's back, so the system settings are watched and the level
 * follows, exactly as BitChord's MusicStreamVolume does.
 */
class PlayerSystemVolume(private val context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val levelState = mutableStateOf(read())
    val level: Float get() = levelState.value

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            levelState.value = read()
        }
    }

    init {
        try {
            context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        } catch (_: Exception) {
        }
    }

    private fun max(): Int = manager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15

    private fun read(): Float =
        (manager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / max()

    fun set(level: Float) {
        manager?.setStreamVolume(AudioManager.STREAM_MUSIC, (level * max()).roundToInt(), 0)
    }

    fun dispose() {
        try {
            context.contentResolver.unregisterContentObserver(observer)
        } catch (_: Exception) {
        }
    }
}

@Composable
internal fun rememberSystemVolume(): PlayerSystemVolume {
    val context = LocalContext.current
    val volume = remember { PlayerSystemVolume(context) }
    DisposableEffect(volume) {
        onDispose { volume.dispose() }
    }
    return volume
}
