package com.soundly.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.MutableStateFlow

/** Lo que otra pantalla pide abrir dentro del reproductor. Lo atiende el diseño que esté en uso, aunque aún no se haya montado. */
object PlayerPanelRequests {
    val lyrics = MutableStateFlow(false)
}

@Composable
internal fun LyricsRequestEffect(onOpen: () -> Unit) {
    val open by rememberUpdatedState(onOpen)
    LaunchedEffect(Unit) {
        PlayerPanelRequests.lyrics.collect { if (it && PlayerPanelRequests.lyrics.compareAndSet(expect = true, update = false)) open() }
    }
}
