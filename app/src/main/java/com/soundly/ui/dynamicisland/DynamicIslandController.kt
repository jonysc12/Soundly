package com.soundly.ui.dynamicisland

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.soundly.MainActivity
import com.soundly.R
import com.soundly.data.repository.CacheDownloadProgress
import com.soundly.data.repository.CacheDownloadRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.data.spotify.ActiveSpotifyImport
import com.soundly.data.spotify.SpotifyImportManager
import com.soundly.player.PlaybackManager
import com.soundly.player.PlaybackProgressState
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.modernFormatTime
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fuente única de verdad reactiva para la Isla Dinámica.
 *
 * Conecta el estado de reproducción (Media3 / PlaybackManager), progreso, carátulas,
 * tareas activas de la app (descargas, importación, AutoMix, separación vocal, temporizador),
 * preferencias persistidas y arbitraje híbrido entre modo interno y servicio de accesibilidad
 * para evitar duplicados al entrar o salir de Soundly.
 */
@Singleton
@OptIn(UnstableApi::class, ExperimentalCoroutinesApi::class)
class DynamicIslandController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playbackManager: PlaybackManager,
    val preferencesRepository: DynamicIslandPreferencesRepository,
    val userSettingsRepository: UserSettingsRepository,
    private val cacheDownloadRepositoryLazy: dagger.Lazy<CacheDownloadRepository>,
    private val spotifyImportManagerLazy: dagger.Lazy<SpotifyImportManager>,
) {
    companion object {
        private const val AUTO_COLLAPSE_MS = 7_500L
        private const val FOREGROUND_HANDOFF_DEBOUNCE_MS = 140L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _isExpanded = MutableStateFlow(false)
    val isExpanded: StateFlow<Boolean> = _isExpanded.asStateFlow()

    private val _isAccessibilityServiceRunning = MutableStateFlow(false)
    val isAccessibilityServiceRunning: StateFlow<Boolean> = _isAccessibilityServiceRunning.asStateFlow()

    /** Número de Activities con host interno de Isla Dinámica actualmente en primer plano (RESUMED). */
    private val _inAppHostCount = MutableStateFlow(0)
    private val _isInAppHostForeground = MutableStateFlow(false)
    val isInAppHostForeground: StateFlow<Boolean> = _isInAppHostForeground.asStateFlow()

    private var foregroundHandoffJob: Job? = null
    private var autoCollapseJob: Job? = null

    val preferences: StateFlow<DynamicIslandPreferences> = preferencesRepository.preferences

    private val activeDownloadsFlow = preferences
        .map { it.enabled }
        .distinctUntilChanged()
        .flatMapLatest { enabled ->
            if (enabled) cacheDownloadRepositoryLazy.get().activeDownloads else flowOf(emptyMap())
        }

    private val activeImportsFlow = preferences
        .map { it.enabled }
        .distinctUntilChanged()
        .flatMapLatest { enabled ->
            if (enabled) spotifyImportManagerLazy.get().activeImports else flowOf(emptyList())
        }

    /** Cuenta atrás del temporizador; solo late mientras hay uno activo y la isla está encendida. */
    private val sleepRemainingFlow = combine(
        preferences.map { it.enabled },
        playbackManager.uiState.map { it.sleepTimerEndsAtMs },
    ) { enabled, endsAtMs -> endsAtMs.takeIf { enabled } }
        .distinctUntilChanged()
        .flatMapLatest { endsAtMs ->
            if (endsAtMs == null) {
                flowOf(0L)
            } else {
                flow {
                    while (true) {
                        val remainingMs = (endsAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                        emit(remainingMs)
                        if (remainingMs == 0L) break
                        delay(1_000L)
                    }
                }
            }
        }

    private val activeTaskFlow = combine(
        playbackManager.uiState,
        activeDownloadsFlow,
        activeImportsFlow,
        sleepRemainingFlow,
    ) { player, downloads, imports, sleepRemainingMs ->
        resolveActiveTask(player, downloads, imports, sleepRemainingMs)
    }.distinctUntilChanged()

    private data class ControlFlags(
        val isExpanded: Boolean,
        val isAccessibilityRunning: Boolean,
        val isForeground: Boolean,
        val preferences: DynamicIslandPreferences,
    )

    private val controlFlagsFlow = combine(
        _isExpanded,
        _isAccessibilityServiceRunning,
        _isInAppHostForeground,
        preferences,
        ::ControlFlags,
    ).distinctUntilChanged()

    /**
     * Flujo único de estado consumido por:
     * - El overlay interno (MainActivity / Settings)
     * - El overlay global del sistema (DynamicIslandAccessibilityService)
     * - La vista previa real e interactiva en Ajustes > Interfaz > Isla Dinámica
     */
    val state: StateFlow<DynamicIslandState> = combine(
        playbackManager.uiState,
        playbackManager.progressState,
        activeTaskFlow,
        controlFlagsFlow,
    ) { player: PlayerUiState, progress: PlaybackProgressState, task: DynamicIslandTask?, flags: ControlFlags ->
        val hasTrack = player.currentSongId != null || player.title.isNotBlank()
        val effectiveDuration = if (progress.durationMs > 0L) progress.durationMs else player.durationMs
        val effectivePosition = if (progress.durationMs > 0L || progress.positionMs > 0L) {
            progress.positionMs
        } else {
            player.positionMs
        }
        DynamicIslandState(
            hasTrack = hasTrack,
            songId = player.currentSongId,
            title = player.title,
            artist = player.artist,
            artworkUri = player.artworkUri,
            artworkBitmap = player.artworkBitmap?.takeIf { !it.isRecycled },
            isPlaying = player.isPlaying,
            isBuffering = player.isBuffering,
            isLoading = player.isLoading,
            isFavorite = player.isCurrentSongFavorite,
            canSkipNext = player.canSkipNext,
            canSkipPrevious = player.canSkipPrevious,
            positionMs = effectivePosition,
            durationMs = effectiveDuration,
            accentArgb = player.currentBackgroundColor,
            isExpanded = flags.isExpanded,
            activeTask = task,
            isAccessibilityServiceRunning = flags.isAccessibilityRunning,
            isAppForeground = flags.isForeground,
            preferences = flags.preferences,
        )
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = DynamicIslandState(preferences = preferences.value),
    )

    /**
     * Árbitro híbrido de visibilidad (cero duplicados):
     * - Dentro de Soundly -> se renderiza el host interno con muestreo real de Mochi Glass.
     * - Fuera de Soundly -> toma el relevo el AccessibilityService si el Modo Global está activo.
     */
    val shouldShowInAppOverlay: StateFlow<Boolean> = combine(
        preferences,
        _isInAppHostForeground,
    ) { prefs, inAppForeground ->
        prefs.enabled && inAppForeground
    }.distinctUntilChanged().stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = false,
    )

    val shouldShowGlobalOverlay: StateFlow<Boolean> = combine(
        preferences,
        _isAccessibilityServiceRunning,
        _isInAppHostForeground,
    ) { prefs, serviceRunning, inAppForeground ->
        prefs.enabled && prefs.globalModeEnabled && serviceRunning && !inAppForeground
    }.distinctUntilChanged().stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = false,
    )

    fun onInAppHostResumed() {
        foregroundHandoffJob?.cancel()
        val count = (_inAppHostCount.value + 1).coerceAtLeast(1)
        _inAppHostCount.value = count
        _isInAppHostForeground.value = true
    }

    fun onInAppHostPaused() {
        val count = (_inAppHostCount.value - 1).coerceAtLeast(0)
        _inAppHostCount.value = count
        if (count == 0) {
            // Pequeño debounce para evitar parpadeos al cambiar entre MainActivity y Settings.
            foregroundHandoffJob?.cancel()
            foregroundHandoffJob = scope.launch {
                delay(FOREGROUND_HANDOFF_DEBOUNCE_MS)
                if (_inAppHostCount.value == 0) {
                    _isInAppHostForeground.value = false
                }
            }
        }
    }

    fun onAccessibilityServiceConnected() {
        _isAccessibilityServiceRunning.value = true
    }

    fun onAccessibilityServiceDisconnected() {
        _isAccessibilityServiceRunning.value = false
    }

    fun expand() {
        _isExpanded.value = true
        scheduleAutoCollapse()
    }

    fun collapse() {
        autoCollapseJob?.cancel()
        _isExpanded.value = false
    }

    fun toggleExpanded() {
        if (_isExpanded.value) collapse() else expand()
    }

    /** Reinicia el temporizador de colapso automático tras cualquier interacción del usuario. */
    fun bumpInteraction() {
        if (_isExpanded.value) {
            scheduleAutoCollapse()
        }
    }

    private fun scheduleAutoCollapse() {
        autoCollapseJob?.cancel()
        autoCollapseJob = scope.launch {
            delay(AUTO_COLLAPSE_MS)
            _isExpanded.value = false
        }
    }

    fun playPause() {
        bumpInteraction()
        playbackManager.playPause()
    }

    fun skipNext() {
        bumpInteraction()
        playbackManager.next()
    }

    fun skipPrevious() {
        bumpInteraction()
        playbackManager.previous()
    }

    fun seekTo(positionMs: Long) {
        bumpInteraction()
        playbackManager.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun toggleFavorite() {
        bumpInteraction()
        playbackManager.toggleCurrentSongFavorite()
    }

    fun positionNowMs(): Long = playbackManager.positionNowMs()

    fun openSoundlyApp() {
        collapse()
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(intent)
        }
    }

    /**
     * Comprueba si el servicio de accesibilidad de la Isla Dinámica está habilitado en Android.
     */
    fun isAccessibilityEnabledInSystem(): Boolean {
        if (_isAccessibilityServiceRunning.value) return true
        val expected = ComponentName(context, DynamicIslandAccessibilityService::class.java)
        val enabledServices = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull().orEmpty()
        if (enabledServices.isBlank()) return false
        val expectedFlat = expected.flattenToString()
        val expectedShort = expected.flattenToShortString()
        return enabledServices.split(':').any { raw ->
            val token = raw.trim()
            token.equals(expectedFlat, ignoreCase = true) ||
                token.equals(expectedShort, ignoreCase = true) ||
                ComponentName.unflattenFromString(token) == expected
        }
    }

    /**
     * Crea un Intent directo a los ajustes de Accesibilidad del sistema destacando el servicio de Soundly.
     */
    fun createAccessibilitySettingsIntent(): Intent {
        val componentName = ComponentName(context, DynamicIslandAccessibilityService::class.java).flattenToString()
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val bundle = Bundle().apply {
                putString(":settings:fragment_args_key", componentName)
            }
            putExtra(":settings:fragment_args_key", componentName)
            putExtra(":settings:show_fragment_args", bundle)
        }
    }

    /**
     * Crea un Intent directo a la información de la app para habilitar "Ajustes restringidos" en Android 13+.
     */
    fun createAppDetailsSettingsIntent(): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** Indica si Android 13+ podría bloquear accesibilidad para instalaciones externas por APK. */
    fun requiresRestrictedSettingsHint(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private fun resolveActiveTask(
        player: PlayerUiState,
        downloads: Map<String, CacheDownloadProgress>,
        imports: List<ActiveSpotifyImport>,
        sleepRemainingMs: Long,
    ): DynamicIslandTask? {
        val download = downloads.values.firstOrNull { it.error == null }
        if (download != null) {
            return DynamicIslandTask(
                kind = DynamicIslandTaskKind.DOWNLOAD,
                title = download.title.ifBlank { context.getString(R.string.dynamic_island_task_downloading) },
                subtitle = "${download.completedSongs}/${download.totalSongs.coerceAtLeast(1)} · ${download.overallPercent}%",
                progress = download.overallPercent / 100f,
            )
        }

        val activeImport = imports.firstOrNull()
        if (activeImport != null) {
            val fraction = if (activeImport.totalTracks > 0) {
                (activeImport.completedTracks.toFloat() / activeImport.totalTracks.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
            return DynamicIslandTask(
                kind = DynamicIslandTaskKind.IMPORT,
                title = activeImport.title.ifBlank { context.getString(R.string.dynamic_island_task_importing) },
                subtitle = if (activeImport.totalTracks > 0) {
                    "${activeImport.completedTracks}/${activeImport.totalTracks}"
                } else {
                    context.getString(R.string.dynamic_island_task_importing)
                },
                progress = fraction,
            )
        }

        if (player.isMixing) {
            return DynamicIslandTask(
                kind = DynamicIslandTaskKind.AUTOMIX,
                title = context.getString(R.string.dynamic_island_task_mixing),
                subtitle = player.crossmixStatus.ifBlank {
                    player.activeMixStyle?.name.orEmpty()
                },
                progress = player.crossmixProgress.takeIf { it > 0f },
            )
        }

        if (player.isVocalProcessing) {
            return DynamicIslandTask(
                kind = DynamicIslandTaskKind.VOCAL_PROCESSING,
                title = context.getString(R.string.dynamic_island_task_vocals),
                subtitle = context.getString(R.string.dynamic_island_task_processing),
                progress = null,
            )
        }

        if (sleepRemainingMs > 0L) {
            return DynamicIslandTask(
                kind = DynamicIslandTaskKind.SLEEP_TIMER,
                title = context.getString(R.string.dynamic_island_task_sleep_timer),
                subtitle = modernFormatTime(sleepRemainingMs),
                progress = null,
            )
        }

        return null
    }
}
