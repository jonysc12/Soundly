package com.soundly.data.repository

import android.util.Log
import com.soundly.cloud.CloudRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

data class SyncedCloudSession(
    val appMode: AppMode,
    val activeAccountId: String?,
    val cookies: String?,
)

/**
 * Punto único de sincronización entre las preferencias de sesión de [UserSettingsRepository]
 * y [CloudRepository], evitando observaciones duplicadas de `youtubeCookiesFlow` entre
 * `SoundlyApp` y `MusicRepository` y evitando emisiones iniciales sintéticas antes de leer DataStore.
 */
@Singleton
class CloudSessionSync @Inject constructor(
    private val userSettingsRepository: UserSettingsRepository,
    private val cloudRepository: CloudRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)

    private val _syncedSession = MutableStateFlow<SyncedCloudSession?>(null)
    val syncedSession: StateFlow<SyncedCloudSession?> = _syncedSession.asStateFlow()

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            try {
                userSettingsRepository.resolvedCloudSessionFlow.collect { resolved ->
                    if (resolved.appMode != AppMode.ONLINE) {
                        cloudRepository.setOnlineHistoryMode(false)
                    }
                    cloudRepository.updateCookies(resolved.youtubeCookies)
                    if (resolved.appMode == AppMode.ONLINE) {
                        cloudRepository.setOnlineHistoryMode(true)
                    }
                    _syncedSession.value = SyncedCloudSession(
                        appMode = resolved.appMode,
                        activeAccountId = resolved.activeAccountId,
                        cookies = resolved.youtubeCookies,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.e("CloudSessionSync", "Error al sincronizar sesión inicial de cookies", e)
            }
        }
    }
}
