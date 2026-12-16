package com.soundly.data.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.soundly.data.repository.CacheDownloadRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Atiende los botones de la notificación de descargas en caché:
 * **Pausar**, **Reanudar** y **Cancelar**.
 *
 * La notificación se construye en [CacheDownloadRepository] con un `PendingIntent` hacia este
 * receptor; aquí sólo se reenvía la acción al repositorio (singleton de Hilt), que es quien
 * posee el trabajo de descarga.
 */
class CacheDownloadActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun cacheDownloadRepository(): CacheDownloadRepository
    }

    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(EXTRA_DOWNLOAD_KEY) ?: return
        val cacheDownloads = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ReceiverEntryPoint::class.java
        ).cacheDownloadRepository()

        when (intent.action) {
            CacheDownloadRepository.ACTION_PAUSE_DOWNLOAD -> cacheDownloads.pauseDownload(key)
            CacheDownloadRepository.ACTION_RESUME_DOWNLOAD -> cacheDownloads.resumeDownload(key)
            CacheDownloadRepository.ACTION_CANCEL_DOWNLOAD -> cacheDownloads.cancelDownload(key)
        }
    }

    companion object {
        const val EXTRA_DOWNLOAD_KEY = "extra_download_key"
    }
}
