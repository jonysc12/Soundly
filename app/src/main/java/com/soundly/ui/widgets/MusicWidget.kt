package com.soundly.ui.widgets

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.media3.common.util.UnstableApi
import com.soundly.data.repository.PlayerType
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors

/** "Sonando ahora": el reproductor con el estilo que el usuario eligió en la app. */
@UnstableApi
class MusicWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    companion object {
        val KEY_TITLE = WidgetStateKeys.TITLE
        val KEY_ARTIST = WidgetStateKeys.ARTIST
        val KEY_IS_PLAYING = WidgetStateKeys.IS_PLAYING
        val KEY_POSITION = WidgetStateKeys.POSITION
        val KEY_DURATION = WidgetStateKeys.DURATION
        val KEY_IS_FAVORITE = WidgetStateKeys.IS_FAVORITE
        val KEY_BG_COLOR = WidgetStateKeys.BG_COLOR
        val KEY_REVISION = WidgetStateKeys.REVISION
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val session = WidgetSessionLoader.load(context)
        provideContent {
            val prefs = currentState<Preferences>()
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            val uiState = mergePlayerStateWithPrefs(live, prefs)
            MusicWidgetContent(context, uiState, session)
        }
    }

    @Composable
    internal fun MusicWidgetContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        val size = LocalSize.current
        when (session.playerType) {
            PlayerType.MODERN -> ModernPlayerWidget(context, uiState, session, size, showsQueue = true)
            PlayerType.CLASSIC -> ClassicPlayerWidget(context, uiState, session, size)
            PlayerType.VINYL -> VinylPlayerWidget(context, uiState, session, size)
        }
    }
}
