package com.soundly

import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.mediarouter.media.MediaRouter
import androidx.mediarouter.media.MediaRouterParams
import com.soundly.assistant.OutsideRequests
import com.soundly.data.repository.AudioSettingsRepository
import com.soundly.data.repository.MusicRepository
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.player.vocal.VocalRefresh
import com.soundly.ui.dynamicisland.DynamicIslandController
import com.soundly.ui.theme.SoundlyWindowHost
import com.soundly.ui.theme.configureSoundlyWindowEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var repository: MusicRepository

    @Inject
    lateinit var userSettingsRepository: UserSettingsRepository

    @Inject
    lateinit var audioSettingsRepository: AudioSettingsRepository

    @Inject
    lateinit var playbackManager: com.soundly.player.PlaybackManager

    @Inject
    lateinit var dynamicIslandController: DynamicIslandController

    /** Solo se crea si la app se abre con un encargo de fuera. */
    @Inject
    lateinit var outsideRequests: dagger.Lazy<OutsideRequests>

    private var vocalRemovalOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        QuietUi.onInteraction()
        val splashScreen = installSplashScreen()
        configureSoundlyWindowEdgeToEdge()
        super.onCreate(savedInstanceState)
        com.soundly.ui.screens.accounts.AccountCenterLaunchRequests.accept(intent)
        com.soundly.ui.widgets.WidgetLaunchRequests.accept(intent)
        if (savedInstanceState == null && OutsideRequests.isRequest(intent)) outsideRequests.get().accept(intent)

        // El Splash Screen se queda hasta que el repositorio cargue la caché inicial
        splashScreen.setKeepOnScreenCondition {
            !repository.isReady.value
        }

        // Habilitar transferencia de medios (Output Switcher / Cast) cuando la pantalla esté quieta
        lifecycleScope.launch {
            QuietUi.awaitQuiet()
            val router = MediaRouter.getInstance(this@MainActivity)
            router.routerParams = MediaRouterParams.Builder()
                .setMediaTransferReceiverEnabled(true)
                .build()
        }

        setContent {
            @OptIn(ExperimentalComposeUiApi::class)
            SoundlyWindowHost(
                userSettingsRepository = userSettingsRepository,
                audioSettingsRepository = audioSettingsRepository,
                dynamicIslandController = dynamicIslandController,
                onMaxPerformanceChanged = { vocalRemovalOn = it },
                surfaceModifier = Modifier.semantics { testTagsAsResourceId = true },
            ) {
                // ProvideMochiOverscroll (Cresto OffsetOverscrollEffect) ya envuelve el contenido desde SoundlyTheme.
                App(repository)
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        QuietUi.onInteraction()
        return super.dispatchTouchEvent(event)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        com.soundly.ui.screens.accounts.AccountCenterLaunchRequests.accept(intent)
        com.soundly.ui.widgets.WidgetLaunchRequests.accept(intent)
        if (OutsideRequests.isRequest(intent)) outsideRequests.get().accept(intent)
    }

    override fun onStart() {
        super.onStart()
        if (vocalRemovalOn) VocalRefresh.apply(window, window.decorView, true)
    }

    override fun onResume() {
        super.onResume()
        dynamicIslandController.onInAppHostResumed()
    }

    override fun onPause() {
        dynamicIslandController.onInAppHostPaused()
        super.onPause()
    }

    override fun onStop() {
        playbackManager.persistStateNow(blocking = true)
        super.onStop()
    }

}
