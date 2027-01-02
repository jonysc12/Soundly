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
import com.soundly.player.PlayerUiState
import dagger.hilt.android.EntryPointAccessors

/** La portada a todo lo ancho con los controles del reproductor moderno. */
@UnstableApi
class MediaDeckWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
        val session = WidgetSessionLoader.load(context)
        provideContent {
            val prefs = currentState<Preferences>()
            @Suppress("StateFlowValueCalledInComposition")
            val live = entryPoint.playbackManager().currentLiveUiState()
            val uiState = mergePlayerStateWithPrefs(live, prefs)
            MediaDeckContent(context, uiState, session)
        }
    }

    @Composable
    internal fun MediaDeckContent(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
    ) {
        ModernPlayerWidget(context, uiState, session, LocalSize.current, fullBleed = true)
    }
}
