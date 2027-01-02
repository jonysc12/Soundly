package com.soundly.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soundly.R
import com.soundly.data.repository.NavBarStyle
import com.soundly.debug.DebugRecompose
import com.soundly.feature.search.SearchViewModel
import com.soundly.player.PlaybackViewModel
import com.soundly.ui.componentes.MiniPlayerMetadata
import com.soundly.ui.componentes.MochiSoundlyNavBar
import com.soundly.ui.componentes.SoundlyNavStack
import com.soundly.ui.componentes.adaptDominantInstant
import com.soundly.ui.componentes.ai.directed
import com.soundly.ui.componentes.rememberDominantColor
import com.soundly.ui.screens.settings.pages.AnimationsViewModel
import ui.feice.mochi.basic.MochiTabBarScrollBehavior
import ui.feice.mochi.effect.glass.MochiBackdrop

private val ZERO_PROGRESS_PROVIDER: () -> Float = { 0f }

/**
 * Barra inferior adaptativa que aloja la navegación Mochi o el NavStack clásico junto con el mini-reproductor.
 */
@Composable
internal fun PlayerDock(
    onNavigate: () -> Unit,
    playbackViewModel: PlaybackViewModel,
    searchViewModel: SearchViewModel,
    animationsViewModel: AnimationsViewModel,
    pagerState: PagerState,
    onPlayPause: () -> Unit,
    onSearchToggle: () -> Unit,
    onMiniPlayerClick: () -> Unit,
    miniPlayerModifier: Modifier,
    modifier: Modifier = Modifier,
    onPrevious: () -> Unit,
    showHomePage: Boolean,
    mochiTabBarScrollBehavior: MochiTabBarScrollBehavior? = null,
    mochiBackdrop: MochiBackdrop? = null,
    playerProgressState: State<Float> = remember { mutableFloatStateOf(0f) },
) {
    DebugRecompose("PlayerDock", logEvery = 20)

    // Recolectar chromeState aquí aísla HomeScreen por completo de cambios de pista/play/pause.
    val playbackChrome by playbackViewModel.chromeState.collectAsStateWithLifecycle()
    val hasTrack = playbackChrome.hasTrack
    val unknownArtist = stringResource(R.string.unknown_artist)
    val miniPlayerMetadata = remember(playbackChrome, unknownArtist) {
        MiniPlayerMetadata(
            songName = if (playbackChrome.title.isNotBlank()) playbackChrome.title else "Song name",
            artistName = playbackChrome.artist.ifBlank { unknownArtist },
            isPlaying = playbackChrome.isPlaying,
            isLoading = playbackChrome.isLoading,
            isBuffering = playbackChrome.isBuffering,
            artwork = playbackChrome.artworkUri,
            pausedPositionMs = playbackChrome.pausedPositionMs,
            durationMs = playbackChrome.durationMs,
        )
    }.directed()

    val appMode by animationsViewModel.appMode.collectAsStateWithLifecycle()
    val navBarStyle by animationsViewModel.navBarStyle.collectAsStateWithLifecycle()
    val swipeToDismiss by animationsViewModel.swipeToDismiss.collectAsStateWithLifecycle()
    val marqueeTextEnabled by animationsViewModel.marqueeTextEnabled.collectAsStateWithLifecycle()

    if (navBarStyle == NavBarStyle.MOCHI) {
        val mochiNavBlurEnabled by animationsViewModel.mochiNavBlurEnabled.collectAsStateWithLifecycle()
        val mochiNavLiquidGlassEnabled by animationsViewModel.mochiNavLiquidGlassEnabled.collectAsStateWithLifecycle()
        MochiSoundlyNavBar(
            onNavigate = onNavigate,
            pagerState = pagerState,
            miniPlayerMetadata = miniPlayerMetadata,
            onPlayPause = onPlayPause,
            onMiniPlayerClick = onMiniPlayerClick,
            miniPlayerModifier = miniPlayerModifier,
            showMini = hasTrack,
            showHomePage = showHomePage,
            appMode = appMode,
            searchViewModel = searchViewModel,
            scrollBehavior = mochiTabBarScrollBehavior,
            mochiNavBlurEnabled = mochiNavBlurEnabled,
            mochiNavLiquidGlassEnabled = mochiNavLiquidGlassEnabled,
            mochiBackdrop = mochiBackdrop,
            playerProgressState = playerProgressState,
            swipeToDismiss = swipeToDismiss,
            onDismiss = remember(playbackViewModel) { { playbackViewModel.stop() } },
            marqueeTextEnabled = marqueeTextEnabled,
            modifier = modifier,
        )
    } else {
        val miniPlayerStyle by animationsViewModel.miniPlayerStyle.collectAsStateWithLifecycle()
        val miniArtworkShape by animationsViewModel.miniArtworkShape.collectAsStateWithLifecycle()
        val miniProgressBarType by animationsViewModel.miniProgressBarType.collectAsStateWithLifecycle()
        val miniProgressBarThickness by animationsViewModel.miniProgressBarThickness.collectAsStateWithLifecycle()
        val showMiniPrevious by animationsViewModel.showMiniPrevious.collectAsStateWithLifecycle()
        val vividColors by animationsViewModel.vividColors.collectAsStateWithLifecycle()
        val dominantColor = rememberDominantColor(playbackChrome.artworkUri)
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val surfaceColor = MaterialTheme.colorScheme.surface
        val accentColor = remember(dominantColor, isDark, surfaceColor) {
            adaptDominantInstant(rawColor = dominantColor, isDarkTheme = isDark, fallback = surfaceColor)
        }
        SoundlyNavStack(
            onNavigate = onNavigate,
            pagerState = pagerState,
            miniPlayerMetadata = miniPlayerMetadata,
            miniPlayerProgress = ZERO_PROGRESS_PROVIDER,
            onPlayPause = onPlayPause,
            onNext = remember(playbackViewModel) { { playbackViewModel.onNext() } },
            onSearchToggle = onSearchToggle,
            onMiniPlayerClick = onMiniPlayerClick,
            miniPlayerModifier = miniPlayerModifier,
            accentColor = accentColor,
            showMini = hasTrack,
            searchViewModel = searchViewModel,
            miniPlayerStyle = miniPlayerStyle,
            modifier = modifier,
            artworkShape = miniArtworkShape,
            miniProgressBarType = miniProgressBarType,
            miniProgressBarThickness = miniProgressBarThickness,
            showMiniPrevious = showMiniPrevious,
            swipeToDismiss = swipeToDismiss,
            onPrevious = onPrevious,
            vividColors = vividColors,
            onDismiss = remember(playbackViewModel) { { playbackViewModel.stop() } },
            showHomePage = showHomePage,
            appMode = appMode,
            placeholderOnly = true,
            mochiBackdrop = mochiBackdrop,
        )
    }
}
