package com.soundly.ui.dynamicisland

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.soundly.ui.theme.SoundlyTheme
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DynamicIslandServiceEntryPoint {
    fun dynamicIslandController(): DynamicIslandController
}

/**
 * Servicio de accesibilidad dedicado para el Modo Global de la Isla Dinámica sin requerir
 * el permiso SYSTEM_ALERT_WINDOW.
 *
 * - Usa [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY] para dibujar por encima de
 *   otras apps y abrazar el área de la cámara frontal.
 * - Privacidad total: configurado con accessibilityEventTypes="0" y canRetrieveWindowContent="false".
 * - Inyecta exactamente el mismo Composable [DynamicIsland] dentro de un [ComposeView] con
 *   [LifecycleOwner], [ViewModelStoreOwner] y [SavedStateRegistryOwner] propios para correr
 *   animaciones y shaders a 60/120 FPS fuera de la app.
 * - Se desmonta automáticamente cuando el usuario entra a Soundly (cero duplicados, cero consumo).
 */
class DynamicIslandAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "DynamicIslandA11y"
        private const val COLLAPSE_WINDOW_SHRINK_DELAY_MS = 420L
        private const val TOP_SPRING_HEADROOM_DP = 10f
    }

    private var controller: DynamicIslandController? = null
    private var windowManager: WindowManager? = null
    private var serviceScope: CoroutineScope? = null

    private var overlayContainer: OverlayTouchContainer? = null
    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayComposeLifecycleOwner? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isOverlayAttached = false

    private var shrinkWindowJob: Job? = null
    private val cutoutMetricsState = mutableStateOf(CutoutMetrics())

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Garantiza explícitamente 0 tipos de eventos de accesibilidad para privacidad total y ahorro de batería.
        runCatching {
            serviceInfo = serviceInfo.apply {
                eventTypes = 0
                notificationTimeout = 100
            }
        }
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            DynamicIslandServiceEntryPoint::class.java,
        )
        val ctrl = entryPoint.dynamicIslandController()
        controller = ctrl
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        cutoutMetricsState.value = DynamicIslandCutoutResolver.resolveFromWindowManager(this)

        serviceScope?.cancel()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope

        ctrl.onAccessibilityServiceConnected()

        // Sincroniza montaje/desmontaje con el árbitro híbrido del controlador.
        scope.launch {
            ctrl.shouldShowGlobalOverlay.collectLatest { shouldShow ->
                if (shouldShow) {
                    attachOverlayIfNeeded(ctrl)
                } else {
                    detachOverlay()
                }
            }
        }

        // Actualiza geometría y tamaño táctil de la ventana al expandir/contraer o calibrar.
        scope.launch {
            var lastExpanded = false
            combine(
                ctrl.state,
                ctrl.shouldShowGlobalOverlay,
            ) { state, visible ->
                Triple(visible, state.isExpanded, state.preferences)
            }.distinctUntilChanged().collect { (visible, expanded, prefs) ->
                if (!visible || !isOverlayAttached) {
                    lastExpanded = expanded
                    return@collect
                }
                if (expanded) {
                    shrinkWindowJob?.cancel()
                    updateOverlayWindowBounds(expanded = true, prefs = prefs)
                } else if (lastExpanded) {
                    // Al pasar de expandido -> contraído, esperamos a que termine el resorte antes de encoger
                    // el bounding box para no recortar la animación ni la sombra.
                    shrinkWindowJob?.cancel()
                    shrinkWindowJob = scope.launch {
                        delay(COLLAPSE_WINDOW_SHRINK_DELAY_MS)
                        if (isOverlayAttached && !ctrl.isExpanded.value) {
                            updateOverlayWindowBounds(expanded = false, prefs = ctrl.preferences.value)
                        }
                    }
                } else {
                    updateOverlayWindowBounds(expanded = false, prefs = prefs)
                }
                lastExpanded = expanded
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intencionalmente vacío: accessibilityEventTypes="0" para privacidad total y consumo mínimo.
    }

    override fun onInterrupt() {
        // Sin estado de accesibilidad que interrumpir.
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cutoutMetricsState.value = DynamicIslandCutoutResolver.resolveFromWindowManager(this)
        val ctrl = controller ?: return
        if (isOverlayAttached) {
            updateOverlayWindowBounds(expanded = ctrl.isExpanded.value, prefs = ctrl.preferences.value)
        }
    }

    override fun onDestroy() {
        shrinkWindowJob?.cancel()
        detachOverlay()
        controller?.onAccessibilityServiceDisconnected()
        serviceScope?.cancel()
        serviceScope = null
        controller = null
        windowManager = null
        super.onDestroy()
    }

    private fun attachOverlayIfNeeded(ctrl: DynamicIslandController) {
        if (isOverlayAttached) return
        val wm = windowManager ?: return
        cutoutMetricsState.value = DynamicIslandCutoutResolver.resolveFromWindowManager(this)

        val owner = OverlayComposeLifecycleOwner().apply {
            performAttachAndCreate()
        }
        val container = OverlayTouchContainer(this) {
            // Al tocar fuera de la ventana expandida, colapsamos suavemente la isla.
            if (ctrl.isExpanded.value) {
                ctrl.collapse()
            }
        }.apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
        }

        val capabilities = DeviceGraphicsCapabilities.evaluate(applicationContext)
        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val themeState by ctrl.userSettingsRepository.themeState.collectAsStateWithLifecycle()
                val islandState by ctrl.state.collectAsStateWithLifecycle()
                val cutout by cutoutMetricsState
                val callbacks = remember(ctrl) {
                    DynamicIslandCallbacks(
                        onToggleExpand = ctrl::toggleExpanded,
                        onExpand = ctrl::expand,
                        onCollapse = ctrl::collapse,
                        onPlayPause = ctrl::playPause,
                        onSkipNext = ctrl::skipNext,
                        onSkipPrevious = ctrl::skipPrevious,
                        onSeek = ctrl::seekTo,
                        onToggleFavorite = ctrl::toggleFavorite,
                        onOpenApp = ctrl::openSoundlyApp,
                        onInteraction = ctrl::bumpInteraction,
                    )
                }

                SoundlyTheme(
                    themeMode = themeState.themeMode,
                    dynamicColor = themeState.dynamicColorsEnabled,
                    m3SeedColor = themeState.m3SeedColor,
                    m3PaletteStyle = themeState.m3PaletteStyle,
                    fontMode = themeState.fontMode,
                    customFontVersion = themeState.customFontVersion,
                ) {
                    val prefs = islandState.preferences
                    val compactPillHeight = (cutout.cutoutHeightDp + 6f).coerceIn(34f, 44f)
                    val pillTopDp = (cutout.pillTopDp(compactPillHeight) + prefs.offsetYdp).coerceAtLeast(2f)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = TOP_SPRING_HEADROOM_DP.dp),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        DynamicIsland(
                            state = islandState,
                            callbacks = callbacks,
                            capabilities = capabilities,
                            cutout = cutout,
                            pillTopDp = pillTopDp,
                            mochiBackdrop = null,
                            scaleOverride = prefs.scale,
                        )
                    }
                }
            }
        }

        container.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val params = createLayoutParams(
            expanded = ctrl.isExpanded.value,
            prefs = ctrl.preferences.value,
        )

        val added = runCatching {
            wm.addView(container, params)
            true
        }.onFailure { err ->
            Log.e(TAG, "No se pudo adjuntar TYPE_ACCESSIBILITY_OVERLAY", err)
        }.getOrDefault(false)

        if (added) {
            owner.moveToResumed()
            overlayContainer = container
            composeView = view
            lifecycleOwner = owner
            layoutParams = params
            isOverlayAttached = true
        } else {
            owner.destroy()
        }
    }

    private fun detachOverlay() {
        shrinkWindowJob?.cancel()
        if (!isOverlayAttached) return
        val wm = windowManager
        val container = overlayContainer
        lifecycleOwner?.destroy()
        if (wm != null && container != null) {
            runCatching { wm.removeViewImmediate(container) }
        }
        composeView?.disposeComposition()
        composeView = null
        overlayContainer = null
        lifecycleOwner = null
        layoutParams = null
        isOverlayAttached = false
    }

    private fun updateOverlayWindowBounds(
        expanded: Boolean,
        prefs: DynamicIslandPreferences,
    ) {
        val wm = windowManager ?: return
        val container = overlayContainer ?: return
        val params = createLayoutParams(expanded = expanded, prefs = prefs)
        layoutParams = params
        runCatching {
            wm.updateViewLayout(container, params)
        }.onFailure { err ->
            Log.w(TAG, "No se pudo actualizar layout del overlay global", err)
        }
    }

    private fun createLayoutParams(
        expanded: Boolean,
        prefs: DynamicIslandPreferences,
    ): WindowManager.LayoutParams {
        val density = resources.displayMetrics.density.coerceAtLeast(1f)
        val screenWidthPx = resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val cutout = cutoutMetricsState.value
        val scale = prefs.scale.coerceIn(0.80f, 1.25f)

        val compactPillHeightDp = (cutout.cutoutHeightDp + 6f).coerceIn(34f, 44f)
        val pillTopDp = (cutout.pillTopDp(compactPillHeightDp) + prefs.offsetYdp).coerceAtLeast(2f)
        val topClearanceDp = cutout.expandedTopClearanceDp(pillTopDp)

        val widthDp = if (expanded) {
            366f * scale + 28f
        } else {
            maxOf(cutout.centerDeadZoneWidthDp + 132f, 238f) * scale + 28f
        }
        val heightDp = if (expanded) {
            (topClearanceDp + 220f) * scale + 48f
        } else {
            (compactPillHeightDp + 18f) * scale + 36f
        }

        val widthPx = (widthDp * density).roundToInt().coerceAtMost(screenWidthPx)
        val heightPx = (heightDp * density).roundToInt()

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        return WindowManager.LayoutParams(
            widthPx,
            heightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = (prefs.offsetXdp * density).roundToInt()
            y = ((pillTopDp - TOP_SPRING_HEADROOM_DP) * density).roundToInt()
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
}

/**
 * Contenedor raíz que intercepta [MotionEvent.ACTION_OUTSIDE] sin consumir toques ajenos,
 * permitiendo contraer la tarjeta expandida al tocar cualquier punto fuera de la isla.
 */
@SuppressLint("ViewConstructor")
private class OverlayTouchContainer(
    context: Context,
    private val onOutsideTouch: () -> Unit,
) : FrameLayout(context) {
    override fun onTouchEvent(event: MotionEvent?): Boolean {
        if (event?.action == MotionEvent.ACTION_OUTSIDE) {
            onOutsideTouch()
            return false
        }
        return super.onTouchEvent(event)
    }
}

/**
 * Propietario personalizado de Lifecycle, ViewModelStore y SavedStateRegistry para hospedar
 * ComposeView con animaciones, shaders y coroutines fuera de una Activity.
 */
private class OverlayComposeLifecycleOwner :
    LifecycleOwner,
    ViewModelStoreOwner,
    SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val viewModelStore: ViewModelStore
        get() = store

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    fun performAttachAndCreate() {
        savedStateRegistryController.performAttach()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    fun moveToResumed() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    fun destroy() {
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        store.clear()
    }
}
