package com.soundly.cloud

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * Contenedor de superficie tintada que reemplaza al antiguo backdrop blur en Compose.
 */
@Composable
fun LegacyBlurView(
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") blurRadius: Float = 15f,
    tintColor: Color = Color.Transparent,
    content: @Composable () -> Unit = {}
) {
    Box(modifier = modifier.background(tintColor)) {
        content()
    }
}
