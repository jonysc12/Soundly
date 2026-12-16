package com.soundly.data.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.soundly.data.spotify.SpotifyImportManager
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Atiende el botón «Cancelar» de la notificación de importación en segundo plano desde Spotify.
 */
class SpotifyImportActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun spotifyImportManager(): SpotifyImportManager
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != SpotifyImportManager.ACTION_CANCEL_IMPORT) return
        val importId = intent.getStringExtra(EXTRA_IMPORT_ID) ?: return
        val manager = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ReceiverEntryPoint::class.java
        ).spotifyImportManager()
        manager.cancelImport(importId)
    }

    companion object {
        const val EXTRA_IMPORT_ID = "extra_spotify_import_id"
    }
}
