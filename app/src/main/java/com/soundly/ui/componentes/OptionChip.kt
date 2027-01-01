package com.soundly.ui.componentes

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val physicalSpringFloat = spring<Float>(dampingRatio = 0.72f, stiffness = 380f)
private val cornerTween = tween<Dp>(durationMillis = 220, easing = FastOutSlowInEasing)

enum class LibraryFilter { PLAYLISTS, ALBUMS, ARTISTS, FOLDERS }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OptionPill(
    text:     String,
    selected: Boolean,
    onClick:  () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic            = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val onSurface         = MaterialTheme.colorScheme.onSurface

    val transition = updateTransition(targetState = selected, label = "pill")

    val scaleState = transition.animateFloat(
        transitionSpec = { physicalSpringFloat },
        label          = "scale"
    ) { if (it) 0.96f else 1f }

    val bgAlphaState = transition.animateFloat(
        transitionSpec = { tween(220, easing = FastOutSlowInEasing) },
        label          = "bgAlpha"
    ) { if (it) 0.18f else 0.08f }

    val cornerState = transition.animateDp(
        transitionSpec = { cornerTween },
        label          = "corner"
    ) { if (it) 26.dp else 20.dp }

    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                val r = cornerState.value.toPx()
                drawRoundRect(
                    color = onSurface.copy(alpha = bgAlphaState.value),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
                )
            }
            .combinedClickable(
                indication        = null,
                interactionSource = interactionSource,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = {}
            )
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text  = text,
            style = MaterialTheme.typography.bodyMedium,
            color = onSurface
        )
    }
}
