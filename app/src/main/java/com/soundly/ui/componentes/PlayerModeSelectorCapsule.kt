package com.soundly.ui.componentes

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * Cápsula selectora de modo Canción / Vídeo para el reproductor.
 *
 * Se ubica encima del texto "Playing from..." en todos los estilos de reproductor.
 * Cuenta con un selector deslizante animado suave, respuesta háptica al toque
 * y estados visuales claros para alternar entre el arte de la canción y el videoclip.
 */
@Composable
fun PlayerModeSelectorCapsule(
    isVideo: Boolean,
    onModeChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val tabWidth = 35.dp
    val innerHeight = 26.dp
    val capsulePadding = 3.dp
    val indicatorOffset by animateDpAsState(
        targetValue = if (isVideo) tabWidth else 0.dp,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        label = "capsule_selector_offset"
    )

    Box(
        modifier = modifier
            .width(tabWidth * 2 + capsulePadding * 2)
            .height(innerHeight + capsulePadding * 2)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.38f))
            .border(0.7.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .padding(capsulePadding),
        contentAlignment = Alignment.CenterStart
    ) {
        // Indicador deslizante blanco traslúcido perfectamente centrado en cada mitad
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .size(tabWidth, innerHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.28f))
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pestaña Canción (Audio / Portada)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (isVideo) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onModeChanged(false)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = "Canción",
                    tint = if (!isVideo) Color.White else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(16.dp)
                )
            }

            // Pestaña Vídeo (Reproductor de vídeo)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (!isVideo) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onModeChanged(true)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SmartDisplay,
                    contentDescription = "Vídeo",
                    tint = if (isVideo) Color.White else Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
