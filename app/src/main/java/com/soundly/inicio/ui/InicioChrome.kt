package com.soundly.inicio.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.ui.theme.LocalIsDarkTheme
import com.soundly.ui.theme.LocalVisualEffects
import com.soundly.ui.theme.soundlySoftShadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.effect.content.mochiBounce
import ui.feice.mochi.effect.elastic.mochiPressDeform
import ui.feice.mochi.navigation.MochiTitleBarDefaults
import ui.feice.mochi.utils.rememberMochiHaptics

/**
 * Shared motion tokens for the Soundly `inicio` onboarding & setup flow.
 * Curves mirror Mochi's critically damped iOS-style page physics so every screen transition,
 * staggered card reveal, and button interaction feels like a single continuous instrument.
 */
internal object InicioMotion {
    val PageEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    const val PagePushDurationMs = 420
    const val PagePopDurationMs = 360
    const val LiquidRevealDurationMs = 480
    const val HomeBloomDurationMs = 460
    const val StaggerStepMs = 42L
}

internal val InicioCardShape = RoundedCornerShape(24.dp)
internal val InicioHeroCardShape = RoundedCornerShape(28.dp)

@Immutable
internal data class InicioFlowStep(
    val stepIndex: Int,
    val totalSteps: Int,
    val canGoBack: Boolean,
) {
    val fraction: Float
        get() = ((stepIndex + 1).toFloat() / totalSteps.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
}

/**
 * Non-null only while a screen is hosted inside `AppNavHost`'s setup journey.
 * Remains `null` when screens (Language, Font, Profile, AppMode, MediaScanner, NewFeatures)
 * are reused inside Settings so Settings behavior stays untouched.
 */
internal val LocalInicioFlowStep = staticCompositionLocalOf<InicioFlowStep?> { null }

/**
 * Persistent top-center Mochi step progress capsule overlaid above `NavHost` in `AppNavHost`.
 */
@Composable
internal fun InicioFlowProgressBar(
    step: InicioFlowStep?,
    modifier: Modifier = Modifier,
) {
    val visible = step != null && step.totalSteps > 1
    val targetFraction = step?.fraction ?: 0f
    val progress by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "inicioStepProgress",
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)) + scaleIn(
            initialScale = 0.88f,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
        ),
        exit = fadeOut(tween(180)) + scaleOut(targetScale = 0.90f, animationSpec = tween(180)),
        modifier = modifier
            .statusBarsPadding()
            .height(MochiTitleBarDefaults.Height)
            .offset(y = -MochiTitleBarDefaults.ContentLift),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.16f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(progress.coerceIn(0.08f, 1f))
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)),
                )
            }
        }
    }
}

/**
 * Unified, choreographed Soundly Hero Header shared across all `inicio` setup screens.
 * Reads animation values strictly inside `graphicsLayer` (zero recompositions per frame).
 */
@Composable
internal fun InicioHeroHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    bounceKey: Any = Unit,
) {
    val iconScale = remember { Animatable(0.84f) }
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(18f) }

    LaunchedEffect(Unit) {
        launch {
            iconScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            )
        }
        launch {
            alpha.animateTo(1f, animationSpec = tween(340, easing = InicioMotion.PageEase))
        }
        launch {
            offsetY.animateTo(0f, animationSpec = tween(420, easing = InicioMotion.PageEase))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .graphicsLayer {
                    scaleX = iconScale.value
                    scaleY = iconScale.value
                    this.alpha = alpha.value
                }
                .mochiBounce(bounceKey)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.05f),
                        ),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(38.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }

        Column(
            modifier = Modifier.graphicsLayer {
                this.alpha = alpha.value
                translationY = offsetY.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 6.dp),
                )
            }
        }
    }
}

/**
 * Soundly's signature frosted-glass circular continue CTA button, unified across every screen
 * in `inicio`. Rotation lambda is read strictly inside `graphicsLayer` (0 recompositions/sec).
 */
@Composable
internal fun InicioContinueButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.AutoMirrored.Rounded.ArrowForward,
    contentDescription: String? = null,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    size: Dp = 76.dp,
    iconSize: Dp = 32.dp,
    applyNavBarPadding: Boolean = true,
    iconRotation: (() -> Float)? = null,
) {
    val isDark = LocalIsDarkTheme.current
    val haptics = rememberMochiHaptics()

    val targetContainer = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.45f)
        emphasized -> MaterialTheme.colorScheme.primary
        isDark -> Color.White.copy(alpha = 0.14f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f)
    }
    val targetContent = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
        emphasized -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val containerColor by animateColorAsState(
        targetValue = targetContainer,
        animationSpec = tween(220),
        label = "inicioCtaBg",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = tween(220),
        label = "inicioCtaFg",
    )
    val borderAlpha = when {
        emphasized -> 0f
        !enabled -> if (isDark) 0.10f else 0.04f
        isDark -> 0.28f
        else -> 0.09f
    }

    val scaleState = animateFloatAsState(
        targetValue = if (enabled) 1f else 0.94f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
        label = "inicioCtaScale",
    )

    val visualEffects = LocalVisualEffects.current

    Box(
        modifier = modifier
            .then(if (applyNavBarPadding) Modifier.navigationBarsPadding() else Modifier)
            .size(size)
            .then(if (visualEffects?.shadowsEnabled != false) Modifier.soundlySoftShadow(cornerRadius = size / 2) else Modifier)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .then(if (enabled) Modifier.mochiPressDeform(scale = 0.91f) else Modifier)
            .clip(CircleShape)
            .background(containerColor, CircleShape)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = borderAlpha),
                shape = CircleShape,
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (emphasized) haptics.confirm() else haptics.tick()
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.78f, animationSpec = tween(220, easing = FastOutSlowInEasing)))
                    .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.82f, animationSpec = tween(140)))
            },
            label = "inicioCtaIcon",
        ) { targetIcon ->
            Icon(
                imageVector = targetIcon,
                contentDescription = contentDescription,
                modifier = Modifier
                    .size(iconSize)
                    .then(
                        if (iconRotation != null) {
                            Modifier.graphicsLayer { rotationZ = iconRotation() }
                        } else {
                            Modifier
                        }
                    ),
                tint = contentColor,
            )
        }
    }
}

/**
 * Zero-subcomposition [ModifierNodeElement] staggered entrance for setup cards and sections.
 * Animates strictly in the graphics-layer phase (0 recompositions, 0 relayouts, runs once on attach).
 */
internal fun Modifier.inicioStaggeredEnter(
    index: Int,
    initialDelayMs: Long = 50L,
): Modifier = this then InicioStaggeredEnterElement(
    delayMs = initialDelayMs + index.coerceIn(0, 8) * InicioMotion.StaggerStepMs,
)

private data class InicioStaggeredEnterElement(
    val delayMs: Long,
) : ModifierNodeElement<InicioStaggeredEnterNode>() {
    override fun create(): InicioStaggeredEnterNode = InicioStaggeredEnterNode(delayMs)
    override fun update(node: InicioStaggeredEnterNode) {
        node.delayMs = delayMs
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "inicioStaggeredEnter"
        properties["delayMs"] = delayMs
    }
}

private class InicioStaggeredEnterNode(
    var delayMs: Long,
) : Modifier.Node(), LayoutModifierNode {

    private val alphaAnim = Animatable(0f)
    private val translateYAnim = Animatable(24f)
    private var hasPlayed = false

    override fun onAttach() {
        if (hasPlayed) return
        hasPlayed = true
        coroutineScope.launch {
            if (delayMs > 0L) delay(delayMs)
            launch {
                alphaAnim.animateTo(1f, animationSpec = tween(320, easing = InicioMotion.PageEase))
            }
            launch {
                translateYAnim.animateTo(0f, animationSpec = tween(400, easing = InicioMotion.PageEase))
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                alpha = alphaAnim.value
                translationY = translateYAnim.value
            }
        }
    }
}
