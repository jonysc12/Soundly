package com.soundly.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

class BackStackCoordinator(
    initialOverlayActive: Boolean = false
) {
    var isOverlayActive by mutableStateOf(initialOverlayActive)
}

val LocalBackStackCoordinator = staticCompositionLocalOf { BackStackCoordinator() }
