package com.soundly

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.webkit.WebView
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.soundly.cloud.CloudRepository
import com.soundly.data.network.HttpTransport
import com.soundly.data.network.runSuspendCatching
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.data.repository.CloudSessionSync
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.AutomixModels
import com.soundly.player.OnnxAnalyzer
import com.soundly.player.TrackAnalyzer
import com.soundly.player.crossmix.CrossmixMode
import com.soundly.ui.componentes.preloadSharedPainters
import com.soundly.ui.dynamicisland.DeviceGraphicsCapabilities
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class SoundlyApp : Application(), ImageLoaderFactory, Configuration.Provider {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isForegroundUi = MutableStateFlow(false)
    private var startedActivityCount = 0

    override fun newImageLoader(): ImageLoader {
        val base = if (::baseHttpClientLazy.isInitialized) {
            baseHttpClientLazy.get()
        } else {
            HttpTransport.baseClient
        }
        val okHttpClient = base.newBuilder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(okHttpClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.22)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }

    /**
     * WorkManager solo lo usan los widgets (Glance). Con esto se inicia la primera vez que hace falta y no en cada
     * arranque; el inicializador automático está quitado en el manifiesto.
     */
    override fun getWorkManagerConfiguration(): Configuration = Configuration.Builder().build()

    @Inject
    lateinit var cloudRepositoryLazy: dagger.Lazy<CloudRepository>

    @Inject
    lateinit var userSettingsRepositoryLazy: dagger.Lazy<UserSettingsRepository>

    @Inject
    lateinit var audioSettingsRepositoryLazy: dagger.Lazy<AudioSettingsRepository>

    @Inject
    lateinit var cloudSessionSyncLazy: dagger.Lazy<CloudSessionSync>

    @Inject
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    lateinit var widgetSessionSyncLazy: dagger.Lazy<com.soundly.ui.widgets.WidgetSessionSync>

    @Inject
    lateinit var baseHttpClientLazy: dagger.Lazy<OkHttpClient>

    @Inject
    lateinit var appUpdateRepositoryLazy: dagger.Lazy<com.soundly.feature.update.AppUpdateRepository>

    override fun onCreate() {
        val processName = resolveCurrentProcessName()
        val isSecondaryProcess = processName.isNotBlank() && processName != packageName
        val isCrashProcess = processName.endsWith(":crash")
        if (isSecondaryProcess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val suffix = processName.substringAfter(':', "aux").replace(':', '_')
            runCatching { WebView.setDataDirectorySuffix(suffix) }
        }

        super.onCreate()

        // El proceso aislado (:crash) solo muestra el reporte y reinicia; no debe
        // inicializar DataStore, WebView (PoToken), cookies ni yt-dlp para no abrir
        // almacenes compartidos ni bloquear el directorio de datos (crbug.com/558377).
        if (isCrashProcess || isSecondaryProcess) {
            return
        }

        com.soundly.ui.screens.crash.GlobalCrashHandler.install(this)

        // Preguntar por la GPU abre un contexto EGL. MainActivity lo necesita antes de pintar nada, así que se
        // adelanta en otro hilo: si aún no ha acabado, solo espera lo que falte.
        appScope.launch(Dispatchers.Default) { DeviceGraphicsCapabilities.evaluate(this@SoundlyApp) }
        appScope.launch(Dispatchers.Default) { preloadSharedPainters(resources) }

        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
                override fun onActivityStarted(activity: Activity) {
                    startedActivityCount++
                    if (startedActivityCount > 0) {
                        isForegroundUi.value = true
                    }
                }
                override fun onActivityResumed(activity: Activity) {}
                override fun onActivityPaused(activity: Activity) {}
                override fun onActivityStopped(activity: Activity) {
                    startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                    if (startedActivityCount == 0) {
                        isForegroundUi.value = false
                    }
                }
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
                override fun onActivityDestroyed(activity: Activity) {}
            }
        )

        com.soundly.player.lyrics.LyricsTranslation.cacheDir = cacheDir
        // Modelos ONNX de separación vocal descargados bajo demanda desde Ajustes (0 MB en el APK).
        com.soundly.player.vocal.VocalModels.install(this)
        // Modelo ONNX de AutoMix descargado bajo demanda (patrón BitChord): no viaja en el APK
        // y se descarga automáticamente al activar AutoMix/Crossmix con análisis neuronal ONNX.
        AutomixModels.install(
            context = this,
            autoDownloadEnabled = audioSettingsRepositoryLazy.get().audioSettingsFlow
                .map { s ->
                    val smartActive = s.crossmixMode == CrossmixMode.AUTO ||
                        s.crossmixMode == CrossmixMode.CROSSMIX ||
                        s.autoMixEnabled
                    smartActive && s.useOnnxAnalysis
                }
                .distinctUntilChanged(),
            onReady = {
                OnnxAnalyzer.getInstance(this).clearCache()
                TrackAnalyzer.clearCache()
            },
        )

        // Sincronización centralizada de cookies e historial Online/Offline en un único lugar.
        cloudSessionSyncLazy.get().ensureStarted()
        // Sincronización reactiva de widgets con sesión, perfil, tema y forma de portada.
        widgetSessionSyncLazy.get().ensureStarted()

        // Precalentado de PO tokens (BotGuard) únicamente cuando el usuario usa el modo ONLINE.
        // Se espera 2 s para que la app termine de asentarse y no competir con el arranque.
        appScope.launch {
            delay(2000)
            try {
                val mode = userSettingsRepositoryLazy.get().appModeFlow.first()
                if (mode == AppMode.ONLINE) {
                    // Crear el WebView ocupa el hilo principal: nunca mientras se está deslizando.
                    cloudRepositoryLazy.get().warmUpPoTokens(awaitQuietUi = { QuietUi.awaitQuiet() })
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.d("SoundlyApp", "Precalentado de PO tokens omitido: ${e.message}")
            }
        }

        appScope.launch {
            try {
                val userSettingsRepository = userSettingsRepositoryLazy.get()
                userSettingsRepository.appModeFlow.first { it == AppMode.ONLINE }
                val accounts = userSettingsRepository.savedYouTubeAccountsFlow.first()
                val activeId = userSettingsRepository.activeCloudAccountIdFlow.first()
                for (account in accounts) {
                    if (account.id == activeId) continue // El perfil activo se consulta al seleccionarlo.
                    if (account.name != "YouTube Music" && account.avatarUrl.isNotBlank()) continue
                    val profile = cloudRepositoryLazy.get().fetchYouTubeProfile(account.cookies) ?: continue
                    userSettingsRepository.syncYouTubeAccountProfile(profile, account.cookies, account.id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("SoundlyApp", "No se pudieron recuperar los perfiles de YouTube Music", e)
            }
        }

        // YoutubeDL se inicializa de forma perezosa bajo demanda en SoundlyCloudDownload
        // y CloudRepository (Racha D), evitando extraer binarios nativos durante el arranque en frío.

        // Verificación periódica de actualizaciones y precalentado de About solo cuando la UI
        // está activa (evita ejecutar bucles infinitos en wakeups puramente de servicio o broadcast).
        appScope.launch {
            var settledFirstUi = false
            while (true) {
                isForegroundUi.first { it }
                if (!settledFirstUi) {
                    settledFirstUi = true
                    delay(3_000)
                }
                if (!isForegroundUi.value) continue

                runSuspendCatching {
                    com.soundly.ui.components.AboutProfileCache.warmUp(this@SoundlyApp)
                }
                val result = runSuspendCatching {
                    appUpdateRepositoryLazy.get().check(force = false)
                }.getOrNull()
                val nextDelay = when (result) {
                    com.soundly.feature.update.UpdateCheck.Failed,
                    com.soundly.feature.update.UpdateCheck.MissingApk,
                    null -> com.soundly.feature.update.AppUpdateRepository.RETRY_INTERVAL_MS
                    else -> com.soundly.feature.update.AppUpdateRepository.CHECK_INTERVAL_MS
                }
                delay(nextDelay)
            }
        }
    }

    private fun resolveCurrentProcessName(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Application.getProcessName().orEmpty()
        }
        return runCatching {
            java.io.File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n')
        }.getOrDefault("")
    }
}
