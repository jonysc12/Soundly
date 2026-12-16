package com.soundly.inicio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundly.R
import com.soundly.inicio.viewmodel.OnboardingViewModel
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.SoundlyMochiSurface
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.ui.theme.rememberSoundlyBackdrop
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.utils.rememberMochiHaptics

private enum class OnboardingStage { Welcome, Reversing, Logo, Leaving }

private const val WELCOME_EXIT_DURATION_MS = 2300
private val ContinueAnchor = Offset(0.82f, 0.85f)

internal object WelcomeMotion {
    const val PLAY_FORMED = 1650
    const val PLAY_HOLD = 2500
    const val EXPAND = PLAY_FORMED + 440
    const val SEND_TO_WORDMARK = EXPAND + 480
    const val WORDMARK_FORMED = SEND_TO_WORDMARK + 1250
    const val WORDMARK_HOLD = 1000
    const val SOLID_WORDMARK = WORDMARK_FORMED + 350
    const val PLAY_HOLD_END = PLAY_FORMED + PLAY_HOLD
    const val WORDMARK_HOLD_START = WORDMARK_FORMED + PLAY_HOLD
    const val WORDMARK_HOLD_END = WORDMARK_HOLD_START + WORDMARK_HOLD
    const val TOTAL_DURATION = WORDMARK_HOLD_END + SOLID_WORDMARK - WORDMARK_FORMED
    private const val TAGLINE_START = SOLID_WORDMARK - WORDMARK_FORMED + WORDMARK_HOLD
    private const val TAGLINE_BUILD = 820

    // Removing the two holds maps the timeline to the positions in the original morph.
    fun visualTime(time: Float): Float = time -
        (time - PLAY_FORMED).coerceIn(0f, PLAY_HOLD.toFloat()) -
        (time - WORDMARK_HOLD_START).coerceIn(0f, WORDMARK_HOLD.toFloat())

    fun taglineProgress(time: Float): Float = ((TOTAL_DURATION - time - TAGLINE_START) / TAGLINE_BUILD).coerceIn(0f, 1f)
}

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    viewModel: OnboardingViewModel = viewModel()
) {
    OnboardingScreenContent(
        onFinished = { viewModel.completeOnboarding(onFinished) }
    )
}

@Composable
fun OnboardingScreenContent(onFinished: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        OnboardingUI(onFinished = onFinished)
    }
}

@Composable
fun OnboardingUI(onFinished: () -> Unit) {
    var stage by rememberSaveable { mutableStateOf(OnboardingStage.Welcome) }
    val hasLogo = stage == OnboardingStage.Logo || stage == OnboardingStage.Leaving
    val timeline = remember { Animatable(if (hasLogo) 0f else WelcomeMotion.TOTAL_DURATION.toFloat()) }
    val exit = remember { Animatable(0f) }
    val finish by rememberUpdatedState(onFinished)
    val isDark = LocalIsDarkTheme.current
    val backdrop = MaterialTheme.colorScheme.background
    val onboardingBackdrop = rememberSoundlyBackdrop(background = backdrop)
    val haptics = rememberMochiHaptics()

    LaunchedEffect(stage) {
        when (stage) {
            OnboardingStage.Reversing -> {
                timeline.animateTo(0f, tween(WelcomeMotion.TOTAL_DURATION, easing = LinearEasing))
                stage = OnboardingStage.Logo
            }
            OnboardingStage.Leaving -> {
                exit.animateTo(1f, tween(WELCOME_EXIT_DURATION_MS, easing = LinearEasing))
                finish()
            }
            OnboardingStage.Logo, OnboardingStage.Welcome -> Unit
        }
    }

    val intro = stringResource(R.string.onboarding_welcome_intro)
    val name = stringResource(R.string.app_name)
    val tagline = stringResource(R.string.onboarding_play_tagline)
    val logoDescription = stringResource(R.string.cd_soundly_logo)
    val artworkDescription by remember(intro, name, tagline, logoDescription) {
        derivedStateOf {
            val time = timeline.value
            when {
                time <= 0f -> "$name. $logoDescription"
                time >= WelcomeMotion.PLAY_FORMED && WelcomeMotion.taglineProgress(time) >= 0.75f -> tagline
                else -> "$intro $name"
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val buttonX = maxWidth * ContinueAnchor.x - 45.dp
        val buttonY = maxHeight * ContinueAnchor.y - 45.dp
        OnboardingArtwork(
            intro = intro,
            name = name,
            tagline = tagline,
            timeline = timeline.asState(),
            isDark = isDark,
            modifier = Modifier
                .fillMaxSize()
                .mochiBackdropSource(onboardingBackdrop)
                .background(backdrop)
                .graphicsLayer { alpha = (1f - exit.value / 0.27f).coerceIn(0f, 1f) }
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .semantics {
                    contentDescription = artworkDescription
                    liveRegion = LiveRegionMode.Polite
                    if (stage != OnboardingStage.Reversing || artworkDescription == tagline) heading()
                }
        )

        val buttonTint = MaterialTheme.colorScheme.onSurface
        val borderAlpha = if (isDark) 0.2f else 0.08f
        AnimatedVisibility(
            visible = stage == OnboardingStage.Welcome || stage == OnboardingStage.Logo,
            modifier = Modifier.offset(x = buttonX, y = buttonY),
            enter = fadeIn(tween(240)),
            exit = ExitTransition.None
        ) {
            SoundlyMochiSurface(
                modifier = Modifier
                    .size(90.dp)
                    .mochiPressDeform(scale = 0.91f),
                shape = CircleShape,
                cornerRadius = 45.dp,
                surfaceColor = backdrop,
                isDark = isDark,
                backdrop = onboardingBackdrop,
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
                        .border(
                            width = 2.dp,
                            brush = Brush.radialGradient(
                                0.85f to Color.Transparent,
                                1f to buttonTint.copy(alpha = borderAlpha)
                            ),
                            shape = CircleShape
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                stage = when (stage) {
                                    OnboardingStage.Welcome -> {
                                        haptics.tick()
                                        OnboardingStage.Reversing
                                    }
                                    OnboardingStage.Logo -> {
                                        haptics.confirm()
                                        OnboardingStage.Leaving
                                    }
                                    else -> stage
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = stringResource(R.string.onboarding_continue_button),
                        modifier = Modifier.size(36.dp),
                        tint = buttonTint
                    )
                }
            }
        }

        if (stage == OnboardingStage.Leaving) {
            OnboardingLiquidExit(
                progress = exit.asState(),
                anchor = ContinueAnchor,
                isDark = isDark,
                targetBackground = backdrop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun OnboardingScreenPreview() {
    SoundlyTheme {
        OnboardingScreenContent(onFinished = {})
    }
}
