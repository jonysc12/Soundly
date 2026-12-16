package com.soundly.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.media3.common.util.UnstableApi
import com.soundly.player.PlaybackUiBridge
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.seedArtworkMeshCache
import com.soundly.ui.componentes.seedDominantColorCache
import com.soundly.ui.componentes.seedPlayerTintCache
import com.soundly.ui.widgets.MusicWidget
import com.soundly.ui.widgets.WidgetPresence
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementación en capa UI de [PlaybackUiBridge]: precalienta los cachés de colores/malla
 * en Compose y sincroniza los widgets Glance cuando el reproductor cambia de pista o estado.
 */
@Singleton
@OptIn(UnstableApi::class)
class PlaybackUiBridgeImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : PlaybackUiBridge {

    override suspend fun refreshWidgetPresence() {
        WidgetPresence.refreshFromSystem(context)
    }

    override fun hasWidgetsCached(): Boolean = WidgetPresence.hasWidgetsCached()

    override fun onArtworkExtracted(artworkUri: Uri, accentColor: Int?, bitmap: Bitmap) {
        if (accentColor != null) {
            seedDominantColorCache(artworkUri, accentColor)
        }
        seedArtworkMeshCache(artworkUri, bitmap)
        seedPlayerTintCache(bitmap)
    }

    override suspend fun updateWidget(
        stateSnapshot: PlayerUiState,
        positionMs: Long,
        durationMs: Long,
        revision: Int,
    ) {
        try {
            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(MusicWidget::class.java)
            if (ids.isEmpty()) {
                WidgetPresence.setHasWidgets(false)
                return
            }

            val widget = MusicWidget()
            for (glanceId in ids) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    prefs[MusicWidget.KEY_TITLE] = stateSnapshot.title
                    prefs[MusicWidget.KEY_ARTIST] = stateSnapshot.artist
                    prefs[MusicWidget.KEY_IS_PLAYING] = stateSnapshot.isPlaying
                    prefs[MusicWidget.KEY_POSITION] = positionMs
                    prefs[MusicWidget.KEY_DURATION] = durationMs
                    prefs[MusicWidget.KEY_IS_FAVORITE] = stateSnapshot.isCurrentSongFavorite
                    prefs[MusicWidget.KEY_BG_COLOR] = stateSnapshot.currentBackgroundColor
                    prefs[MusicWidget.KEY_REVISION] = revision
                }
                widget.update(context, glanceId)
            }
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e("PlaybackUiBridgeImpl", "Widget update error", e)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PlaybackUiBridgeModule {
    @Binds
    @Singleton
    abstract fun bindPlaybackUiBridge(impl: PlaybackUiBridgeImpl): PlaybackUiBridge
}
