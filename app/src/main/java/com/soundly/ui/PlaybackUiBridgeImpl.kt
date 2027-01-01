package com.soundly.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.soundly.player.PlaybackUiBridge
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.seedArtworkMeshCache
import com.soundly.ui.componentes.seedDominantColorCache
import com.soundly.ui.componentes.seedPlayerTintCache
import com.soundly.ui.widgets.WidgetCatalogLoader
import com.soundly.ui.widgets.WidgetPresence
import com.soundly.ui.widgets.WidgetStateKeys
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

    private var lastCatalogSongId: Long? = null
    private var lastCatalogFavorite: Boolean? = null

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
            WidgetCatalogLoader.refreshAllPlayerWidgets(context) { prefs ->
                prefs[WidgetStateKeys.TITLE] = stateSnapshot.title
                prefs[WidgetStateKeys.ARTIST] = stateSnapshot.artist
                prefs[WidgetStateKeys.IS_PLAYING] = stateSnapshot.isPlaying
                prefs[WidgetStateKeys.POSITION] = positionMs
                prefs[WidgetStateKeys.DURATION] = durationMs
                prefs[WidgetStateKeys.IS_FAVORITE] = stateSnapshot.isCurrentSongFavorite
                prefs[WidgetStateKeys.IS_SHUFFLE] = stateSnapshot.isShuffleEnabled
                prefs[WidgetStateKeys.REPEAT_MODE] = stateSnapshot.repeatMode
                prefs[WidgetStateKeys.BG_COLOR] = stateSnapshot.currentBackgroundColor
                prefs[WidgetStateKeys.REVISION] = revision
            }

            val trackOrFavChanged = lastCatalogSongId != stateSnapshot.currentSongId ||
                lastCatalogFavorite != stateSnapshot.isCurrentSongFavorite
            if (trackOrFavChanged) {
                lastCatalogSongId = stateSnapshot.currentSongId
                lastCatalogFavorite = stateSnapshot.isCurrentSongFavorite
                if (WidgetPresence.hasCatalogWidgetsCached()) {
                    WidgetCatalogLoader.refreshAllCatalogWidgets(context, forceReload = true)
                }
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
