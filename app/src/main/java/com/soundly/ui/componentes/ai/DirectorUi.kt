package com.soundly.ui.componentes.ai

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.ai.SoundlyCoreAiViewModel
import com.soundly.ai.chat.ChatText
import com.soundly.ai.director.DirectorSection
import com.soundly.ai.director.DirectorState
import com.soundly.ai.director.SoundlySpeech
import com.soundly.ui.componentes.AMBIENT_SMOOTH_FRAME_MS
import com.soundly.ui.componentes.LocalDetailHeaderHostActive
import com.soundly.ui.componentes.MiniPlayerMetadata
import com.soundly.ui.componentes.createHalfFadeBorderBrush
import com.soundly.ui.navigation.LocalBackStackCoordinator
import ui.feice.mochi.anim.mochiReduceMotion
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.effect.content.MochiBlurRevealText
import ui.feice.mochi.effect.content.MochiBlurRevealUnit
import ui.feice.mochi.effect.elastic.mochiPressDeform
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.IntState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.LineBreak
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Lo que enseñan los reproductores mientras Soundly dirige. */
@Immutable
data class Directing(val state: DirectorState, val speech: StateFlow<SoundlySpeech?>, val openChat: () -> Unit)

/** Nulo cuando Soundly no dirige. */
val LocalDirecting = compositionLocalOf<Directing?> { null }

/** Abre el chat sobre el reproductor; nulo fuera de él o con la IA apagada. */
val LocalOpenSoundlyChat = staticCompositionLocalOf<(() -> Unit)?> { null }

internal val DirectorState.mood: OrbMood
    get() = when {
        isLooking -> OrbMood.THINKING
        isPresenting -> OrbMood.SPEAKING
        else -> OrbMood.REST
    }

/** Nulo cuando Soundly no dirige. */
@Composable
fun rememberDirectorState(): DirectorState? {
    if (LocalInspectionMode.current) return null
    val state by hiltViewModel<SoundlyCoreAiViewModel>().director.state.collectAsStateWithLifecycle()
    return state.takeIf { it.isActive }
}

@Composable
internal fun ChatText.resolve(): String {
    val values = args.map { if (it is ChatText) it.resolve() else it }.toTypedArray()
    return if (quantity == null) stringResource(res, *values) else pluralStringResource(res, quantity, *values)
}

@Composable
internal fun DirectorState.caption(): String = when {
    isLooking -> stringResource(if (sections.isEmpty()) R.string.soundly_chat_dj_looking_first else R.string.soundly_chat_dj_looking)
    current != null -> stringResource(R.string.soundly_chat_dj_caption_theme, current.title.resolve())
    else -> stringResource(R.string.soundly_chat_dj_caption)
}

// ── En los reproductores ─────────────────────────────────────────────────────

/** El círculo de Soundly y "Dirigiendo · tema": una sola línea, que abre el chat. [textModifier] no toca el círculo, que conserva su azul. */
@Composable
internal fun DirectorCaption(
    directing: Directing,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textModifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
    isCentered: Boolean = true,
) {
    Row(
        modifier = modifier
            .clip(CaptionShape)
            .clickable(onClickLabel = stringResource(R.string.soundly_chat_title), role = Role.Button, onClick = directing.openChat)
            .padding(contentPadding),
        horizontalArrangement = if (isCentered) Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally) else Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val landing = rememberLanding(directing.state.isPresenting)
        SoundlyOrb(
            size = 15.dp,
            mood = if (directing.state.isLooking) OrbMood.THINKING else OrbMood.REST,
            modifier = Modifier.graphicsLayer {
                scaleX = landing.value
                scaleY = landing.value
            },
        )
        Text(
            directing.state.caption(),
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).then(textModifier),
        )
    }
}

/** El círculo grande de la presentación se va hacia esta línea: al llegar, el pequeño da un bote. */
@Composable
private fun rememberLanding(isPresenting: Boolean): Animatable<Float, AnimationVector1D> {
    val scale = remember { Animatable(1f) }
    var wasPresenting by remember { mutableStateOf(isPresenting) }
    LaunchedEffect(isPresenting) {
        val lands = wasPresenting && !isPresenting
        wasPresenting = isPresenting
        if (lands) {
            delay(LEAVE_MS * 2L / 3)
            scale.snapTo(1.7f)
        }
        scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = 260f))
    }
    return scale
}

/** Cómo oscurece la presentación lo que tiene debajo. */
internal enum class PresentationScrim {
    /** Ocupa una carátula entera. */
    COVER,

    /** Se deshace hacia los lados: no hay un borde al que ajustarse, como en el disco del Vinilo. */
    HALO,
}

/**
 * La entrada de cada tema, encima de la carátula: Soundly se dobla al decir de qué va, y cada palabra se enciende
 * cuando la dice. No ocupa ni dibuja nada el resto del tiempo.
 */
@Composable
internal fun DirectorPresentation(modifier: Modifier = Modifier, scrim: PresentationScrim = PresentationScrim.COVER) {
    val directing = LocalDirecting.current
    val shown = directing?.state?.let { state -> state.current?.takeIf { state.isPresenting } }
    AnimatedContent(
        targetState = shown,
        contentKey = { it?.id },
        transitionSpec = { fadeIn(tween(FADE_MS)) togetherWith fadeOut(tween(LEAVE_MS)) using null },
        modifier = modifier,
        label = "directorPresentation",
    ) { section ->
        if (section == null) {
            Spacer(Modifier.fillMaxSize())
        } else {
            val leaving = transition.animateFloat(transitionSpec = { tween(LEAVE_MS, easing = FastOutLinearInEasing) }, label = "leaving") {
                if (it == EnterExitState.PostExit) 1f else 0f
            }
            PresentedTheme(section, scrim, directing?.speech, leaving)
        }
    }
}

@Composable
private fun PresentedTheme(section: DirectorSection, scrim: PresentationScrim, speech: StateFlow<SoundlySpeech?>?, leaving: State<Float>) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 150f)) }
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val brush = when (scrim) {
                    PresentationScrim.COVER -> Brush.verticalGradient(listOf(SoundlyNight.copy(alpha = 0.82f), SoundlyDepth.copy(alpha = 0.95f)))
                    PresentationScrim.HALO -> Brush.radialGradient(
                        0f to SoundlyNight.copy(alpha = 0.95f),
                        0.78f to SoundlyDepth.copy(alpha = 0.90f),
                        1f to SoundlyDepth.copy(alpha = 0f),
                        radius = (size.minDimension / 2f).coerceAtLeast(1f),
                    )
                }
                onDrawBehind { drawRect(brush) }
            },
    ) {
        val side = minOf(maxWidth, maxHeight)
        val orbSize = when {
            side >= 280.dp -> side * 0.36f
            side >= 210.dp -> side * 0.30f
            else -> null
        }
        val type = MaterialTheme.typography
        val (titleStyle, introStyle) = when {
            side >= 280.dp -> type.headlineSmall to type.bodyLarge
            side >= 210.dp -> type.titleLarge to type.bodyMedium
            else -> type.titleSmall to type.bodySmall
        }
        // Dentro del halo el texto tiene que caber en el círculo.
        val textWidth = if (scrim == PresentationScrim.HALO) side * 0.74f else maxWidth
        val intro = section.intro.resolve()
        val words = remember(intro) { wordsOf(intro) }
        val said = rememberWordsSaid(intro, words, speech)
        val isLong = intro.length > LONG_INTRO
        Column(
            modifier = Modifier
                .widthIn(max = minOf(textWidth, 360.dp))
                .padding(horizontal = if (orbSize == null) 10.dp else 20.dp)
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (orbSize != null) {
                SoundlyOrb(
                    size = orbSize.coerceAtMost(148.dp),
                    mood = OrbMood.SPEAKING,
                    words = { said.intValue },
                    modifier = Modifier
                        .graphicsLayer {
                            val size = entrance.value * (1f - 0.88f * leaving.value)
                            scaleX = size
                            scaleY = size
                            translationY = -leaving.value * side.toPx() * 0.42f
                        }
                        .drawWithCache {
                            val radius = size.minDimension * 0.95f
                            val glow = Brush.radialGradient(listOf(SoundlyBlue.copy(alpha = 0.34f), SoundlyBlue.copy(alpha = 0f)), radius = radius)
                            onDrawBehind { drawCircle(glow, radius) }
                        },
                )
                Spacer(Modifier.height(if (side >= 280.dp) 16.dp else 10.dp))
            }
            MochiBlurRevealText(
                text = section.title.resolve(),
                unit = MochiBlurRevealUnit.Word,
                staggerMillis = 90,
                color = Color.White,
                style = titleStyle.copy(fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                maxLines = 2,
            )
            // En una carátula tan pequeña una frase larga saldría a trozos: basta con el título.
            if (orbSize == null && isLong) return@Column
            Spacer(Modifier.height(8.dp))
            SpokenText(
                text = intro,
                words = words,
                said = said,
                // Reparte las palabras entre las líneas: sin una sola colgando al final.
                style = (if (isLong && side >= 280.dp) type.bodyMedium else if (isLong) type.bodySmall else introStyle).copy(textAlign = TextAlign.Center, lineBreak = LineBreak.Heading),
                modifier = Modifier.graphicsLayer {
                    val t = ((entrance.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
                    alpha = t
                    translationY = (1f - t) * 10.dp.toPx()
                },
            )
        }
    }
}

/** Dónde está cada palabra dentro del texto. */
internal fun wordsOf(text: String): List<IntRange> = Regex("""\S+""").findAll(text).map { it.range }.toList()

/** Lo que se tarda en leer cada palabra con calma, apretando el paso si la frase es larga. */
internal fun readingPace(words: List<IntRange>): List<Long> {
    val paces = words.map { WORD_MS + LETTER_MS * (it.last - it.first + 1) }
    val total = paces.sum()
    return if (total <= MAX_READING_MS) paces else paces.map { it * MAX_READING_MS / total }
}

/** Cuántas palabras van dichas: las que dice la voz o, si calla, al ritmo de quien lee. Con [isSaid], todas ya. */
@Composable
private fun rememberWordsSaid(text: String, words: List<IntRange>, speech: StateFlow<SoundlySpeech?>?, isSaid: Boolean = false): MutableIntState {
    val said = remember(text) { mutableIntStateOf(if (isSaid) words.size else 0) }
    val isStill = mochiReduceMotion()
    LaunchedEffect(text, isStill, isSaid) {
        if (isStill || isSaid) {
            said.intValue = words.size
            return@LaunchedEffect
        }
        delay(BEFORE_READING_MS)
        val paces = readingPace(words)
        var followsVoice = true
        while (said.intValue < words.size) {
            val next = words[said.intValue].first
            if (!followsVoice || speech?.value?.text != text) {
                delay(paces[said.intValue])
                said.intValue++
                continue
            }
            // Mientras habla la voz manda ella; si se corta, se sigue leyendo.
            val now = withTimeoutOrNull(MAX_SILENCE_MS) { speech.first { it?.text != text || it.end > next } }
            if (now?.text == text) said.intValue = words.count { it.first < now.end }
            // No todas las voces avisan de cada palabra.
            if (now == null && speech.value?.text == text) followsVoice = false
        }
    }
    return said
}

/** El texto entero, atenuado, con las palabras ya dichas encendidas. Avanzar solo redibuja. */
@Composable
private fun SpokenText(text: String, words: List<IntRange>, said: IntState, style: TextStyle, modifier: Modifier = Modifier) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val lit = remember(text) { Animatable(said.intValue.toFloat()) }
    LaunchedEffect(text) {
        snapshotFlow { said.intValue }.collectLatest { lit.animateTo(it.toFloat(), tween(LIGHT_UP_MS, easing = LinearEasing)) }
    }
    Text(
        text,
        style = style,
        color = Color.White.copy(alpha = 0.46f),
        maxLines = 4,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
        modifier = modifier.drawWithContent {
            drawContent()
            val result = layout?.takeIf { it.layoutInput.text.length == text.length } ?: return@drawWithContent
            val whole = lit.value.toInt().coerceAtMost(words.size)
            if (whole > 0) clipPath(result.getPathForRange(0, words[whole - 1].last + 1)) { drawText(result, Color.White) }
            val arriving = words.getOrNull(whole) ?: return@drawWithContent
            val alpha = lit.value - whole
            if (alpha > 0f) clipPath(result.getPathForRange(arriving.first, arriving.last + 1)) { drawText(result, Color.White, alpha = alpha) }
        },
    )
}

// ── En Inicio ────────────────────────────────────────────────────────────────

/**
 * Soundly en Inicio: el texto grande es siempre lo que está diciendo. Saluda una vez, piensa en voz alta mientras busca
 * y presenta cada tema a la vez que en el reproductor. Un toque y empieza la música; si ya dirige, abre el chat.
 */
@Composable
internal fun DirectorHomeBanner(
    state: DirectorState,
    speech: StateFlow<SoundlySpeech?>?,
    onStart: () -> Unit,
    onOpenChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isStarting = state.isActive && state.sections.isEmpty()
    val section = (state.current ?: state.sections.firstOrNull())?.takeIf { state.isActive }
    val line = when {
        isStarting -> stringResource(R.string.soundly_chat_dj_looking_first)
        state.isLooking -> stringResource(R.string.soundly_chat_dj_looking)
        section != null -> section.intro.resolve()
        else -> stringResource(R.string.soundly_chat_dj_card_greeting)
    }
    val words = remember(line) { wordsOf(line) }
    var hasGreeted by rememberSaveable { mutableStateOf(false) }
    val said = rememberWordsSaid(line, words, speech, isSaid = if (state.isActive) !state.isPresenting else hasGreeted)
    val isTalking by remember(said, words) { derivedStateOf { said.intValue < words.size } }
    LaunchedEffect(isTalking, state.isActive) { if (!isTalking && !state.isActive) hasGreeted = true }
    // Debajo de otra pantalla no hay a quién moverse.
    val isInFront = LocalDetailHeaderHostActive.current && !LocalBackStackCoordinator.current.isOverlayActive
    val mood = when {
        !isInFront -> OrbMood.REST
        state.isLooking || isStarting -> OrbMood.THINKING
        isTalking -> OrbMood.SPEAKING
        else -> OrbMood.REST
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 196.dp)
            .mochiPressDeform()
            .clip(BannerShape)
            .background(BannerSea)
            .border(1.dp, BannerRim, BannerShape)
            .clickable(enabled = !isStarting, role = Role.Button) { if (state.isActive) onOpenChat() else onStart() },
    ) {
        SoundlyOrb(
            size = 150.dp,
            mood = mood,
            words = { said.intValue },
            frameMs = AMBIENT_SMOOTH_FRAME_MS,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 8.dp, end = 16.dp)
                // Se pierde hacia abajo, donde está el texto.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithCache {
                    val fade = Brush.verticalGradient(0.36f to Color.Black, 0.70f to Color.Black.copy(alpha = 0.38f), 0.95f to Color.Transparent)
                    onDrawWithContent {
                        drawContent()
                        drawRect(fade, blendMode = BlendMode.DstIn)
                    }
                },
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 20.dp, end = 76.dp, top = 20.dp, bottom = 20.dp),
        ) {
            if (section != null && !state.isLooking) {
                Text(
                    section.title.resolve(),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = SoundlySky,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
            }
            AnimatedContent(
                targetState = line,
                transitionSpec = { fadeIn(tween(FADE_MS)) togetherWith fadeOut(tween(200)) using SizeTransform(clip = false) },
                contentAlignment = Alignment.BottomStart,
                label = "soundlySays",
            ) { shown ->
                val isCurrent = shown == line
                val whole = remember(shown) { mutableIntStateOf(Int.MAX_VALUE) }
                SpokenText(
                    text = shown,
                    words = remember(shown) { wordsOf(shown) },
                    said = if (isCurrent) said else whole,
                    style = MaterialTheme.typography.run { if (shown.length > LONG_INTRO) titleMedium else titleLarge }
                        .copy(fontWeight = FontWeight.Bold, lineBreak = LineBreak.Heading),
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(42.dp)
                .background(Color.White, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isStarting -> MochiActivityIndicator(color = Color.Black)
                state.isActive -> Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(22.dp), Color.Black)
                else -> Icon(Icons.Rounded.PlayArrow, null, Modifier.size(26.dp), Color.Black)
            }
        }
    }
}

// ── En el minirreproductor ───────────────────────────────────────────────────

/** El círculo de Soundly junto al artista mientras dirige y, al entrar un tema, su nombre unos segundos. */
@Composable
fun MiniPlayerMetadata.directed(): MiniPlayerMetadata {
    val state = rememberDirectorState() ?: return this
    val isDirected = state.current != null
    val theme = state.current?.takeIf { state.isPresenting }?.title?.resolve()
    return remember(this, isDirected, theme) { copy(artistName = theme ?: artistName, isDirected = isDirected, isPresented = theme != null) }
}

/** Desde aquí una frase no cabe en tres líneas al tamaño normal. */
private const val LONG_INTRO = 72
private const val FADE_MS = 450
private const val LEAVE_MS = 420
private const val LIGHT_UP_MS = 160
private const val BEFORE_READING_MS = 700L
private const val WORD_MS = 130L
private const val LETTER_MS = 30L
private const val MAX_READING_MS = 4_200L
private const val MAX_SILENCE_MS = 2_500L
private val SoundlyDepth = Color(0xFF040818)
private val CaptionShape = CircleShape
private val BannerShape = RoundedCornerShape(26.dp)
internal val SeaColors = listOf(Color(0xFF10277E), Color(0xFF0A1443))
private val BannerSea = Brush.linearGradient(SeaColors)
private val BannerRim = createHalfFadeBorderBrush(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.06f), midStop = 0.30f, fadeStop = 0.60f)
