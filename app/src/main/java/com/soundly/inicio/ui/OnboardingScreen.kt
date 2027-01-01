package com.soundly.inicio.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundly.R
import com.soundly.inicio.viewmodel.OnboardingViewModel
import com.soundly.ui.componentes.AMBIENT_SMOOTH_FRAME_MS
import com.soundly.ui.componentes.lyrics_line.rememberSystemReduceMotion
import com.soundly.ui.componentes.rememberAmbientClock
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.SoundlyTypography
import com.soundly.ui.theme.rememberSoundlyBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glass.MochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.utils.rememberMochiHaptics

private val NudgeEase = CubicBezierEasing(0.30f, 0f, 0.20f, 1f)
private val ContinueButtonSize = 76.dp

/** Speed of the blue currents, in shader seconds per real millisecond. */
private const val MESH_SPEED = 0.00072f

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = viewModel(),
    upNext: (@Composable () -> Unit)? = null,
) {
    OnboardingScreenContent(
        onFinished = { viewModel.completeOnboarding(onFinished) },
        onLeaving = viewModel::prepareCompletion,
        upNext = upNext,
    )
}

@Composable
fun OnboardingScreenContent(
    onFinished: () -> Unit,
    onLeaving: () -> Unit = {},
    upNext: (@Composable () -> Unit)? = null,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        OnboardingUI(onFinished = onFinished, onLeaving = onLeaving, upNext = upNext)
    }
}

/**
 * [upNext] is the screen that follows. Building it for the first time takes long enough to leave a visible hole
 * after the exit wave, so it is rehearsed here once, unseen, while the welcome is at rest. [onLeaving] is called when
 * the exit starts and [onFinished] when the next screen should take over.
 */
@Composable
fun OnboardingUI(
    onFinished: () -> Unit,
    onLeaving: () -> Unit = {},
    upNext: (@Composable () -> Unit)? = null,
) {
    val reduceMotion = LocalVisualEffects.current?.reduceMotion == true || rememberSystemReduceMotion()
    val background = MaterialTheme.colorScheme.background
    val glassSource = rememberSoundlyBackdrop(background = background)
    val haptics = rememberMochiHaptics()
    val finish by rememberUpdatedState(onFinished)
    val density = LocalDensity.current

    var introFinished by rememberSaveable { mutableStateOf(false) }
    var isLeaving by rememberSaveable { mutableStateOf(false) }
    var activeLegalDoc by rememberSaveable { mutableStateOf<OnboardingLegalDoc?>(null) }
    var nextRehearsed by remember { mutableStateOf(false) }
    var skipIntro by remember { mutableStateOf(false) }

    val clock = remember { Animatable(if (introFinished || reduceMotion) OnboardingTimeline.TOTAL else 0f) }
    val exitProgress = remember { Animatable(0f) }
    val touch = remember { InkTouch() }
    val ambient = rememberAmbientClock(
        running = !reduceMotion && activeLegalDoc == null,
        frameMs = AMBIENT_SMOOTH_FRAME_MS,
    )
    val meshTime = remember(ambient) { derivedStateOf { ambient.longValue * MESH_SPEED } }

    var rootCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var logoCenter by remember { mutableStateOf(Offset.Unspecified) }
    var buttonCenter by remember { mutableStateOf(Offset.Unspecified) }
    var controlsHeightPx by remember { mutableIntStateOf(0) }

    fun centerInRoot(coordinates: LayoutCoordinates): Offset {
        val root = rootCoordinates?.takeIf { it.isAttached } ?: return Offset.Unspecified
        return root.localBoundingBoxOf(coordinates, clipBounds = false).center
    }

    LaunchedEffect(reduceMotion, skipIntro) {
        if (reduceMotion) {
            clock.snapTo(OnboardingTimeline.TOTAL)
        } else {
            val left = OnboardingTimeline.TOTAL - clock.value
            // A tap anywhere hurries the entrance along instead of cutting it.
            val pace = if (skipIntro) 0.24f else 1f
            clock.animateTo(OnboardingTimeline.TOTAL, tween((left * pace).toInt(), easing = LinearEasing))
        }
        introFinished = true
    }

    LaunchedEffect(Unit) {
        if (introFinished || reduceMotion) return@LaunchedEffect
        snapshotFlow { clock.value >= OnboardingTimeline.IGNITION }.first { it }
        haptics.tick()
        snapshotFlow { OnboardingTimeline.hasLanded(clock.value) }.first { it }
        haptics.confirm()
    }

    LaunchedEffect(isLeaving) {
        if (!isLeaving) return@LaunchedEffect
        onLeaving()
        val duration =
            if (reduceMotion) OnboardingTimeline.REDUCED_EXIT_DURATION_MS else OnboardingTimeline.EXIT_DURATION_MS
        val handoff = when {
            reduceMotion -> 1f
            nextRehearsed -> OnboardingTimeline.EXIT_HANDOFF
            else -> OnboardingTimeline.EXIT_HANDOFF_UNREHEARSED
        }
        launch { exitProgress.animateTo(1f, tween(duration, easing = LinearEasing)) }
        snapshotFlow { exitProgress.value >= handoff }.first { it }
        finish()
    }

    val interactive by remember { derivedStateOf { OnboardingTimeline.isInteractive(clock.value) } }
    val canInteract = interactive && !isLeaving

    // Side by side when a phone lies on its side: stacked, the emblem would have no height left.
    val window = LocalWindowInfo.current.containerSize
    val sideBySide = window.width > window.height && with(density) { window.height.toDp() } < 560.dp

    val title: @Composable (Modifier) -> Unit = { modifier ->
        OnboardingTitle(clock = clock.asState(), meshTime = meshTime, modifier = modifier)
    }
    val emblem: @Composable (Modifier) -> Unit = { modifier ->
        OnboardingEmblem(
            clock = clock.asState(),
            meshTime = meshTime,
            touch = touch,
            touchEnabled = !reduceMotion && !isLeaving,
            onPress = { haptics.tick() },
            onPlaced = { logoCenter = centerInRoot(it) },
            modifier = modifier,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPlaced { rootCoordinates = it }
            .pointerInput(introFinished) {
                if (!introFinished) detectTapGestures { skipIntro = true }
            },
    ) {
        // The glass button only ever sees this flat sheet. Were the emblem inside it, every step of its currents
        // would make the button capture and blur the page again.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochiBackdropSource(glassSource)
                .background(background),
        )

        // Below the emblem, so that the drop comes out from behind it.
        OnboardingInkDrop(
            time = clock.asState(),
            from = { logoCenter },
            to = { buttonCenter },
            modifier = Modifier.fillMaxSize(),
        )

        val recede = Modifier.graphicsLayer {
            val p = exitProgress.value
            if (p <= 0f) return@graphicsLayer
            if (reduceMotion) {
                alpha = 1f - p
            } else {
                // The page is drawn towards the drop just before the wave covers it.
                val pull = OnboardingTimeline.exitFront(p)
                if (buttonCenter != Offset.Unspecified) {
                    transformOrigin = TransformOrigin(buttonCenter.x / size.width, buttonCenter.y / size.height)
                }
                scaleX = 1f - 0.07f * pull
                scaleY = 1f - 0.07f * pull
            }
        }

        if (sideBySide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .then(recede)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                emblem(Modifier.weight(1f).fillMaxHeight())
                title(Modifier.weight(1f))
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(recede)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                title(Modifier.fillMaxWidth())
                emblem(Modifier.weight(1f).fillMaxWidth())
                Spacer(
                    modifier = Modifier.height(
                        if (controlsHeightPx > 0) with(density) { controlsHeightPx.toDp() } else 152.dp,
                    ),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .fillMaxWidth(if (sideBySide) 0.5f else 1f)
                .graphicsLayer { if (reduceMotion) alpha = 1f - exitProgress.value }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .onSizeChanged { controlsHeightPx = it.height }
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                OnboardingContinueButton(
                    clock = clock.asState(),
                    enabled = canInteract,
                    nudges = !reduceMotion && canInteract && introFinished && activeLegalDoc == null,
                    backdrop = glassSource,
                    onClick = {
                        haptics.confirm()
                        isLeaving = true
                    },
                    modifier = Modifier.onGloballyPositioned { buttonCenter = centerInRoot(it) },
                )
            }

            OnboardingLegalCaption(
                linkColor = SoundlyBluePalette.linkColor(LocalIsDarkTheme.current),
                enabled = canInteract,
                onOpenTerms = {
                    haptics.tick()
                    activeLegalDoc = OnboardingLegalDoc.Terms
                },
                onOpenPrivacy = {
                    haptics.tick()
                    activeLegalDoc = OnboardingLegalDoc.Privacy
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = OnboardingTimeline.caption(clock.value)
                        alpha = p
                        translationY = (1f - p) * 10.dp.toPx()
                    }
                    .padding(horizontal = 4.dp)
                    .padding(bottom = 14.dp),
            )
        }

        if (isLeaving && !reduceMotion && buttonCenter != Offset.Unspecified) {
            OnboardingLiquidExit(
                progress = exitProgress.asState(),
                anchor = { buttonCenter },
                startRadius = with(density) { ContinueButtonSize.toPx() / 2f },
                targetBackground = background,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = OnboardingTimeline.exitInk(exitProgress.value) },
            )
        }

        if (upNext != null && introFinished && !isLeaving) {
            Rehearsal(onDone = { nextRehearsed = true }, content = upNext)
        }

        activeLegalDoc?.let { document ->
            OnboardingLegalSheet(
                document = document,
                onDismissRequest = { activeLegalDoc = null },
            )
        }
    }
}

/** Composes and measures [content] for a moment without ever placing it: it cannot be seen, touched or read aloud. */
@Composable
private fun Rehearsal(onDone: () -> Unit, content: @Composable () -> Unit) {
    var active by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(120)
        active = true
        delay(500)
        active = false
        onDone()
    }
    if (active) {
        Box(
            Modifier.layout { measurable, constraints ->
                measurable.measure(constraints)
                layout(0, 0) {}
            },
        ) {
            content()
        }
    }
}

/** "Welcome to / Soundly", shrunk together when the longest line does not fit. */
@Composable
private fun OnboardingTitle(
    clock: State<Float>,
    meshTime: State<Float>,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val introText = stringResource(R.string.onboarding_welcome_intro)
    val appName = stringResource(R.string.app_name)
    val sweep = remember(clock) { derivedStateOf { OnboardingTimeline.sweep(clock.value) } }
    var splitPx by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(modifier) {
        val horizontalInset = minOf(36.dp, maxWidth * 0.09f)
        val topInset = with(density) { LocalWindowInfo.current.containerSize.height.toDp() * 0.085f }.coerceAtMost(60.dp)
        // Room for the letters to rise and blur without being cut by their own layer.
        val bleed = minOf(20.dp, horizontalInset, topInset)
        val availableWidthPx = with(density) { (maxWidth - horizontalInset * 2f).toPx().coerceAtLeast(1f) }

        val (introStyle, headlineStyle) = remember(availableWidthPx, introText, appName, density) {
            val baseIntro = SoundlyTypography.bodyLarge.copy(fontSize = 27.sp, lineHeight = 32.sp)
            val baseHeadline = SoundlyTypography.titleLarge.copy(fontSize = 51.sp, lineHeight = 56.sp)
            val introWidth = measurer.measure(introText, baseIntro, softWrap = false, maxLines = 1).size.width
            val headlineWidth = measurer.measure(appName, baseHeadline, softWrap = false, maxLines = 1).size.width
            val fit = minOf(1f, availableWidthPx / maxOf(introWidth, headlineWidth).coerceAtLeast(1))
            if (fit >= 0.999f) {
                baseIntro to baseHeadline
            } else {
                baseIntro.copy(
                    fontSize = baseIntro.fontSize * fit,
                    lineHeight = baseIntro.lineHeight * fit,
                ) to baseHeadline.copy(
                    fontSize = baseHeadline.fontSize * fit,
                    lineHeight = baseHeadline.lineHeight * fit,
                )
            }
        }

        Column(
            modifier = Modifier
                .padding(start = horizontalInset - bleed, top = topInset - bleed)
                .onboardingFocusWave(
                    progress = { OnboardingTimeline.title(clock.value) },
                    split = { splitPx },
                )
                .padding(bleed)
                .semantics(mergeDescendants = true) { heading() },
        ) {
            Text(
                text = introText,
                color = if (isDark) Color(0xFFB8B8C0) else Color(0xFF454549),
                style = introStyle,
                maxLines = 1,
                modifier = Modifier.onSizeChanged {
                    splitPx = it.height + with(density) { (bleed + 1.dp).toPx() }
                },
            )
            Spacer(modifier = Modifier.height(2.dp))
            SoundlyIlluminatedWordmark(
                text = appName,
                style = headlineStyle,
                baseColor = if (isDark) Color(0xFFF5F5F7) else Color(0xFF141416),
                time = meshTime,
                reveal = sweep,
                isDark = isDark,
            )
        }
    }
}

/** The Soundly emblem: pours out of a drop, floats in the middle and answers the finger. */
@Composable
private fun OnboardingEmblem(
    clock: State<Float>,
    meshTime: State<Float>,
    touch: InkTouch,
    touchEnabled: Boolean,
    onPress: () -> Unit,
    onPlaced: (LayoutCoordinates) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = "${stringResource(R.string.app_name)}. ${stringResource(R.string.cd_soundly_logo)}"
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val logoSize: Dp = minOf(236.dp, maxWidth * 0.60f, maxHeight * 0.72f)
        SoundlyMeshLogo(
            time = meshTime,
            isDark = LocalIsDarkTheme.current,
            pour = { OnboardingTimeline.logoPour(clock.value) },
            touch = touch,
            modifier = Modifier
                .size(logoSize)
                .onGloballyPositioned(onPlaced)
                .inkTouch(touch, enabled = touchEnabled, onPress = onPress)
                .graphicsLayer {
                    val scale = OnboardingTimeline.logoScale(clock.value)
                    scaleX = scale
                    scaleY = scale
                    leanTowards(touch, size)
                }
                .semantics { contentDescription = description },
        )
    }
}

/**
 * Lands as a drop of ink, drains into glass and shows its arrow. It takes its first look as soon as the drop
 * arrives, so nothing is on screen before that.
 */
@Composable
private fun OnboardingContinueButton(
    clock: State<Float>,
    enabled: Boolean,
    nudges: Boolean,
    backdrop: MochiBackdrop?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val tint = MaterialTheme.colorScheme.onSurface
    val nudge = remember { Animatable(0f) }

    // A few discreet reminders and then quiet: it is a hint, not an ornament.
    LaunchedEffect(nudges) {
        if (!nudges) {
            nudge.snapTo(0f)
            return@LaunchedEffect
        }
        repeat(3) {
            delay(3_600)
            nudge.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 760
                    0f at 0 using NudgeEase
                    1f at 260 using NudgeEase
                    -0.18f at 540 using NudgeEase
                    0f at 760
                },
            )
        }
    }

    SoundlyMochiSurface(
        modifier = modifier
            .size(ContinueButtonSize)
            .graphicsLayer {
                val now = clock.value
                val scale = OnboardingTimeline.buttonScale(now)
                alpha = if (OnboardingTimeline.hasLanded(now)) 1f else 0f
                scaleX = scale
                scaleY = scale
            }
            .mochiPressDeform(scale = 0.91f),
        shape = CircleShape,
        cornerRadius = ContinueButtonSize / 2,
        surfaceColor = MaterialTheme.colorScheme.background,
        isDark = isDark,
        backdrop = backdrop,
        forceFrosted = false,
        tint = null,
        solidAlpha = 0.90f,
        borderAlpha = 0f,
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .drawBehind {
                    val ink = OnboardingTimeline.buttonInk(clock.value)
                    if (ink <= 0f) return@drawBehind
                    drawRect(
                        brush = Brush.linearGradient(
                            listOf(
                                SoundlyBluePalette.DeepCobalt,
                                SoundlyBluePalette.ElectricRoyal,
                                SoundlyBluePalette.RadiantAzure,
                            ),
                        ),
                        alpha = ink,
                    )
                }
                .border(
                    width = 1.dp,
                    color = tint.copy(alpha = if (isDark) 0.14f else 0.08f),
                    shape = CircleShape,
                )
                .clickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = stringResource(R.string.onboarding_continue_button),
                modifier = Modifier
                    .size(28.dp)
                    .graphicsLayer {
                        val shown = OnboardingTimeline.arrow(clock.value)
                        alpha = shown
                        translationX = ((shown - 1f) * 14f + nudge.value * 6f) * density
                    },
                tint = tint,
            )
        }
    }
}

@Composable
private fun OnboardingLegalCaption(
    linkColor: Color,
    enabled: Boolean,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefix = stringResource(R.string.onboarding_legal_prefix)
    val termsLabel = stringResource(R.string.onboarding_legal_terms_link)
    val conjunction = stringResource(R.string.onboarding_legal_and)
    val privacyLabel = stringResource(R.string.onboarding_legal_privacy_link)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestOpenTerms by rememberUpdatedState(onOpenTerms)
    val latestOpenPrivacy by rememberUpdatedState(onOpenPrivacy)

    val linkStyles = remember(linkColor) {
        TextLinkStyles(
            style = SpanStyle(
                color = linkColor,
                fontWeight = FontWeight.Medium,
            ),
        )
    }

    val text = remember(prefix, termsLabel, conjunction, privacyLabel, linkStyles) {
        buildAnnotatedString {
            append(prefix)
            append('\n')
            withLink(
                LinkAnnotation.Clickable(
                    tag = "terms",
                    styles = linkStyles,
                    linkInteractionListener = { if (latestEnabled) latestOpenTerms() },
                ),
            ) {
                append(termsLabel)
            }
            append(' ')
            append(conjunction)
            append(' ')
            withLink(
                LinkAnnotation.Clickable(
                    tag = "privacy",
                    styles = linkStyles,
                    linkInteractionListener = { if (latestEnabled) latestOpenPrivacy() },
                ),
            ) {
                append(privacyLabel)
            }
            append('.')
        }
    }

    Text(
        text = text,
        style = SoundlyTypography.bodySmall.copy(
            fontSize = 12.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
        ),
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun OnboardingScreenPreview() {
    SoundlyTheme(darkTheme = false) {
        OnboardingScreenContent(onFinished = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun OnboardingScreenDarkPreview() {
    SoundlyTheme(darkTheme = true) {
        OnboardingScreenContent(onFinished = {})
    }
}
