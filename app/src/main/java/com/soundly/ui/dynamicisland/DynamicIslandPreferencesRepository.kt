package com.soundly.ui.dynamicisland

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.dynamicIslandDataStore by preferencesDataStore(name = "dynamic_island_settings")

/**
 * Repositorio persistido en DataStore Preferences para toda la configuración de la Isla Dinámica:
 * activación, modo global, estilo visual, motor de renderizado, animación y calibración de posición.
 */
@Singleton
class DynamicIslandPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val ENABLED = booleanPreferencesKey("di_enabled")
        val GLOBAL_MODE = booleanPreferencesKey("di_global_mode")
        val STYLE = stringPreferencesKey("di_style")
        val RENDER_MODE = stringPreferencesKey("di_render_mode")
        val ANIMATION = stringPreferencesKey("di_animation")
        val OFFSET_X_DP = floatPreferencesKey("di_offset_x_dp")
        val OFFSET_Y_DP = floatPreferencesKey("di_offset_y_dp")
        val SCALE = floatPreferencesKey("di_scale")
    }

    private val defaultStyle: DynamicIslandStyle by lazy {
        val caps = DeviceGraphicsCapabilities.evaluate(context)
        if (caps.supportsMochiLiquidGlass || caps.supportsMochiFrostedBlur) {
            DynamicIslandStyle.LIQUID_GLASS
        } else {
            DynamicIslandStyle.OBSIDIAN_OLED
        }
    }

    val preferences: StateFlow<DynamicIslandPreferences> = context.dynamicIslandDataStore.data
        .map { prefs ->
            val rawStyle = prefs[Keys.STYLE]?.let { name ->
                runCatching { DynamicIslandStyle.valueOf(name) }.getOrNull()
            } ?: defaultStyle
            val caps = DeviceGraphicsCapabilities.evaluate(context)
            val safeStyle = caps.coerceCompatibleStyle(rawStyle)

            val rawRender = prefs[Keys.RENDER_MODE]?.let { name ->
                when (name) {
                    "HAZE" -> DynamicIslandRenderMode.FROSTED
                    else -> runCatching { DynamicIslandRenderMode.valueOf(name) }.getOrNull()
                }
            } ?: DynamicIslandRenderMode.AUTO
            val safeRender = if (caps.isRenderModeSupported(rawRender)) {
                rawRender
            } else {
                DynamicIslandRenderMode.AUTO
            }

            val animation = prefs[Keys.ANIMATION]?.let { name ->
                runCatching { DynamicIslandAnimation.valueOf(name) }.getOrNull()
            } ?: DynamicIslandAnimation.LIQUID_ELASTIC

            DynamicIslandPreferences(
                enabled = false,
                globalModeEnabled = false,
                style = safeStyle,
                renderMode = safeRender,
                animation = animation,
                offsetXdp = (prefs[Keys.OFFSET_X_DP] ?: 0f).coerceIn(-48f, 48f),
                offsetYdp = (prefs[Keys.OFFSET_Y_DP] ?: 0f).coerceIn(-24f, 48f),
                scale = (prefs[Keys.SCALE] ?: 1.0f).coerceIn(0.80f, 1.25f),
            )
        }
        .distinctUntilChanged()
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = DynamicIslandPreferences(style = defaultStyle),
        )

    private suspend fun editNonCancellable(transform: (MutablePreferences) -> Unit) {
        scope.async {
            context.dynamicIslandDataStore.edit(transform)
        }.await()
    }

    suspend fun setEnabled(enabled: Boolean) {
        editNonCancellable { it[Keys.ENABLED] = enabled }
    }

    suspend fun setGlobalModeEnabled(enabled: Boolean) {
        editNonCancellable { it[Keys.GLOBAL_MODE] = enabled }
    }

    suspend fun setStyle(style: DynamicIslandStyle) {
        val caps = DeviceGraphicsCapabilities.evaluate(context)
        val safe = caps.coerceCompatibleStyle(style)
        editNonCancellable { it[Keys.STYLE] = safe.name }
    }

    suspend fun setRenderMode(mode: DynamicIslandRenderMode) {
        val caps = DeviceGraphicsCapabilities.evaluate(context)
        val safe = if (caps.isRenderModeSupported(mode)) mode else DynamicIslandRenderMode.AUTO
        editNonCancellable { it[Keys.RENDER_MODE] = safe.name }
    }

    suspend fun setAnimation(animation: DynamicIslandAnimation) {
        editNonCancellable { it[Keys.ANIMATION] = animation.name }
    }

    suspend fun setOffsetXdp(offsetXdp: Float) {
        editNonCancellable { it[Keys.OFFSET_X_DP] = offsetXdp.coerceIn(-48f, 48f) }
    }

    suspend fun setOffsetYdp(offsetYdp: Float) {
        editNonCancellable { it[Keys.OFFSET_Y_DP] = offsetYdp.coerceIn(-24f, 48f) }
    }

    suspend fun setScale(scale: Float) {
        editNonCancellable { it[Keys.SCALE] = scale.coerceIn(0.80f, 1.25f) }
    }

    suspend fun resetCalibration() {
        editNonCancellable {
            it[Keys.OFFSET_X_DP] = 0f
            it[Keys.OFFSET_Y_DP] = 0f
            it[Keys.SCALE] = 1.0f
        }
    }
}
