package com.soundly.ui.dynamicisland

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.graphics.RuntimeShader
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.view.Display
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import com.soundly.R
import com.soundly.ui.theme.VisualRenderMode
import ui.feice.mochi.theme.MochiGraphics
import ui.feice.mochi.theme.MochiGraphicsLevel

/**
 * Evaluador de capacidades gráficas del dispositivo para el pipeline escalonado de la Isla Dinámica y Efectos visuales:
 * Nivel 1: Mochi Vidrio líquido (shaders AGSL)
 * Nivel 2: Mochi Vidrio esmerilado (Mochi Frosted / RenderEffect)
 * Nivel 3: Sombras y superficies sólidas (Alto rendimiento universal)
 */
object DeviceGraphicsCapabilities {

    private const val MIN_MOCHI_RAM_BYTES = 3_200_000_000L // ~4 GB tier físico
    private const val MIN_FROSTED_RAM_BYTES = 2_200_000_000L  // ~3 GB tier físico
    private const val GLES_3_0_VERSION = 0x30000

    @Immutable
    data class Report(
        val sdkInt: Int,
        val totalRamBytes: Long,
        val isLowRamDevice: Boolean,
        val glEsVersion: Int,
        val gpuRenderer: String,
        val isSoftwareGpu: Boolean,
        val supportsRenderEffect: Boolean,
        val supportsAgslRuntimeShader: Boolean,
        val supportsCrossWindowBlur: Boolean,
        val supportsSoftShadows: Boolean,
        val supportsWideColorGamut: Boolean,
        val maxRefreshRateHz: Float,
        val supportsHardwareAgsl: Boolean,
        val supportsMochiLiquidGlass: Boolean,
        val supportsMochiFrostedBlur: Boolean,
        val hardwareAgslUnsupportedReason: String?,
        val mochiUnsupportedReason: String?,
        val mochiFrostedUnsupportedReason: String?,
        val bestSupportedTier: IslandRenderTier,
    ) {
        val totalRamGb: Float
            get() = if (totalRamBytes > 0L) totalRamBytes / (1024f * 1024f * 1024f) else 0f

        val bestVisualRenderMode: VisualRenderMode
            get() = when {
                supportsHardwareAgsl -> VisualRenderMode.LIQUID_GLASS
                supportsMochiFrostedBlur -> VisualRenderMode.FROSTED_GLASS
                else -> VisualRenderMode.SHADOWS_ONLY
            }

        /**
         * Resuelve el nivel de renderizado efectivo combinando el estilo visual, la preferencia
         * del usuario y los límites reales del hardware.
         */
        fun resolveTier(
            style: DynamicIslandStyle,
            preferredMode: DynamicIslandRenderMode,
        ): IslandRenderTier {
            // Obsidian OLED siempre se renderiza en negro puro sólido para fundirse con la cámara.
            if (style == DynamicIslandStyle.OBSIDIAN_OLED) {
                return IslandRenderTier.SOLID
            }

            return when (preferredMode) {
                DynamicIslandRenderMode.SOLID -> IslandRenderTier.SOLID
                DynamicIslandRenderMode.FROSTED -> {
                    if (supportsMochiFrostedBlur) IslandRenderTier.MOCHI_FROSTED_GLASS else IslandRenderTier.SOLID
                }
                DynamicIslandRenderMode.MOCHI -> {
                    when {
                        supportsMochiLiquidGlass -> IslandRenderTier.MOCHI_LIQUID_GLASS
                        supportsMochiFrostedBlur -> IslandRenderTier.MOCHI_FROSTED_GLASS
                        else -> IslandRenderTier.SOLID
                    }
                }
                DynamicIslandRenderMode.AUTO -> {
                    when (style) {
                        DynamicIslandStyle.LIQUID_GLASS -> bestSupportedTier
                        DynamicIslandStyle.FROSTED_MINIMAL -> {
                            when {
                                supportsMochiFrostedBlur -> IslandRenderTier.MOCHI_FROSTED_GLASS
                                supportsMochiLiquidGlass -> IslandRenderTier.MOCHI_LIQUID_GLASS
                                else -> IslandRenderTier.SOLID
                            }
                        }
                        DynamicIslandStyle.ADAPTIVE_CHROMA -> {
                            when {
                                supportsMochiLiquidGlass -> IslandRenderTier.MOCHI_LIQUID_GLASS
                                supportsMochiFrostedBlur -> IslandRenderTier.MOCHI_FROSTED_GLASS
                                else -> IslandRenderTier.SOLID
                            }
                        }
                        DynamicIslandStyle.OBSIDIAN_OLED -> IslandRenderTier.SOLID
                    }
                }
            }
        }

        /**
         * Indica si un estilo concreto está restringido por falta de soporte gráfico de su efecto base.
         */
        fun isStyleSupported(style: DynamicIslandStyle): Boolean = when (style) {
            DynamicIslandStyle.LIQUID_GLASS -> supportsMochiLiquidGlass || supportsMochiFrostedBlur
            DynamicIslandStyle.FROSTED_MINIMAL -> supportsMochiFrostedBlur || supportsMochiLiquidGlass
            DynamicIslandStyle.OBSIDIAN_OLED,
            DynamicIslandStyle.ADAPTIVE_CHROMA -> true
        }

        fun unsupportedReasonForStyle(style: DynamicIslandStyle): String? = when (style) {
            DynamicIslandStyle.LIQUID_GLASS -> if (!supportsMochiLiquidGlass && !supportsMochiFrostedBlur) {
                mochiUnsupportedReason ?: mochiFrostedUnsupportedReason
            } else {
                null
            }
            DynamicIslandStyle.FROSTED_MINIMAL -> if (!supportsMochiFrostedBlur && !supportsMochiLiquidGlass) {
                mochiFrostedUnsupportedReason
            } else {
                null
            }
            else -> null
        }

        fun isRenderModeSupported(mode: DynamicIslandRenderMode): Boolean = when (mode) {
            DynamicIslandRenderMode.AUTO,
            DynamicIslandRenderMode.SOLID -> true
            DynamicIslandRenderMode.MOCHI -> supportsMochiLiquidGlass
            DynamicIslandRenderMode.FROSTED -> supportsMochiFrostedBlur
        }

        fun unsupportedReasonForRenderMode(mode: DynamicIslandRenderMode): String? = when (mode) {
            DynamicIslandRenderMode.MOCHI -> mochiUnsupportedReason
            DynamicIslandRenderMode.FROSTED -> mochiFrostedUnsupportedReason
            else -> null
        }

        /**
         * Devuelve el mejor estilo compatible si el actual no puede activarse en este hardware.
         */
        fun coerceCompatibleStyle(style: DynamicIslandStyle): DynamicIslandStyle {
            if (isStyleSupported(style)) return style
            return DynamicIslandStyle.OBSIDIAN_OLED
        }
    }

    @Volatile
    private var cachedReport: Report? = null

    fun evaluate(context: Context): Report {
        cachedReport?.let { return it }
        synchronized(this) {
            cachedReport?.let { return it }
            val report = probe(context.applicationContext)
            cachedReport = report
            return report
        }
    }

    private fun probe(context: Context): Report {
        val sdkInt = Build.VERSION.SDK_INT
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRam = memInfo.totalMem
        val glEsVersion = runCatching { am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0 }.getOrDefault(0)
        val gpuRenderer = probeGpuRendererName()
        val isSoftwareGpu = isSoftwareRenderer(gpuRenderer)

        val supportsRenderEffect = sdkInt >= Build.VERSION_CODES.S
        val supportsAgsl = sdkInt >= Build.VERSION_CODES.TIRAMISU && probeAgslRuntimeShader()
        val supportsCrossWindowBlur = if (sdkInt >= Build.VERSION_CODES.S) {
            runCatching {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                wm?.isCrossWindowBlurEnabled == true
            }.getOrDefault(false)
        } else {
            false
        }

        val hasGles3 = glEsVersion == 0 || glEsVersion >= GLES_3_0_VERSION
        val ramOkForFrosted = !isLowRam && (totalRam <= 0L || totalRam >= MIN_FROSTED_RAM_BYTES)
        val ramOkForMochi = !isLowRam && (totalRam <= 0L || totalRam >= MIN_MOCHI_RAM_BYTES)
        val mochiShadersEnabled = MochiGraphics.level >= MochiGraphicsLevel.High
        val supportsSoftShadows = sdkInt >= Build.VERSION_CODES.P
        val display = runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            dm?.getDisplay(Display.DEFAULT_DISPLAY)
        }.getOrNull()
        val supportsWideColorGamut = if (sdkInt >= Build.VERSION_CODES.O) {
            runCatching { display?.isWideColorGamut == true }.getOrDefault(false)
        } else {
            false
        }
        val maxRefreshRateHz = runCatching {
            val modes = display?.supportedModes
            modes?.maxOfOrNull { it.refreshRate } ?: display?.refreshRate ?: 60f
        }.getOrDefault(60f)

        val mochiFrostedUnsupportedReason = when {
            !supportsRenderEffect -> context.getString(R.string.dynamic_island_hw_reason_android_12)
            isSoftwareGpu -> context.getString(R.string.dynamic_island_hw_reason_gpu)
            !ramOkForFrosted -> context.getString(R.string.dynamic_island_hw_reason_low_ram)
            else -> null
        }
        val supportsFrosted = mochiFrostedUnsupportedReason == null

        val hardwareAgslUnsupportedReason = when {
            sdkInt < Build.VERSION_CODES.TIRAMISU -> context.getString(R.string.dynamic_island_hw_reason_android_13)
            !supportsAgsl -> context.getString(R.string.dynamic_island_hw_reason_agsl)
            !hasGles3 || isSoftwareGpu -> context.getString(R.string.dynamic_island_hw_reason_gpu)
            !ramOkForMochi -> context.getString(R.string.dynamic_island_hw_reason_low_ram)
            else -> null
        }
        val supportsHardwareAgsl = hardwareAgslUnsupportedReason == null

        val mochiUnsupportedReason = hardwareAgslUnsupportedReason ?: when {
            !mochiShadersEnabled -> context.getString(R.string.dynamic_island_hw_reason_graphics_mid)
            else -> null
        }
        val supportsMochi = mochiUnsupportedReason == null

        val bestTier = when {
            supportsMochi -> IslandRenderTier.MOCHI_LIQUID_GLASS
            supportsFrosted -> IslandRenderTier.MOCHI_FROSTED_GLASS
            else -> IslandRenderTier.SOLID
        }

        return Report(
            sdkInt = sdkInt,
            totalRamBytes = totalRam,
            isLowRamDevice = isLowRam,
            glEsVersion = glEsVersion,
            gpuRenderer = gpuRenderer,
            isSoftwareGpu = isSoftwareGpu,
            supportsRenderEffect = supportsRenderEffect,
            supportsAgslRuntimeShader = supportsAgsl,
            supportsCrossWindowBlur = supportsCrossWindowBlur,
            supportsSoftShadows = supportsSoftShadows,
            supportsWideColorGamut = supportsWideColorGamut,
            maxRefreshRateHz = maxRefreshRateHz,
            supportsHardwareAgsl = supportsHardwareAgsl,
            supportsMochiLiquidGlass = supportsMochi,
            supportsMochiFrostedBlur = supportsFrosted,
            hardwareAgslUnsupportedReason = hardwareAgslUnsupportedReason,
            mochiUnsupportedReason = mochiUnsupportedReason,
            mochiFrostedUnsupportedReason = mochiFrostedUnsupportedReason,
            bestSupportedTier = bestTier,
        )
    }

    private fun probeAgslRuntimeShader(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return runCatching {
            RuntimeShader("half4 main(float2 p) { return half4(1.0); }")
            true
        }.getOrDefault(false)
    }

    /**
     * Consulta rápida y segura del nombre del renderizador GPU usando el contexto EGL actual
     * (si existe) o una lectura ligera sin bloquear el hilo principal.
     */
    private fun probeGpuRendererName(): String {
        // Sin contexto y fuera del hilo principal, glGetString no falla: cierra la app (SIGSEGV).
        if (EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT) {
            val current = runCatching { GLES20.glGetString(GLES20.GL_RENDERER) }.getOrNull()
            if (!current.isNullOrBlank()) return current
        }

        return runCatching {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return ""
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return ""
            val configAttribs = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfig, 0) || numConfig[0] == 0) {
                return ""
            }
            val config = configs[0] ?: return ""
            val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            val eglContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return ""
            val pbufferAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            val surface = EGL14.eglCreatePbufferSurface(display, config, pbufferAttribs, 0)
            var renderer = ""
            if (surface != EGL14.EGL_NO_SURFACE) {
                val prevDisplay = EGL14.eglGetCurrentDisplay()
                val prevDraw = EGL14.eglGetCurrentSurface(EGL14.EGL_DRAW)
                val prevRead = EGL14.eglGetCurrentSurface(EGL14.EGL_READ)
                val prevCtx = EGL14.eglGetCurrentContext()
                if (EGL14.eglMakeCurrent(display, surface, surface, eglContext)) {
                    renderer = GLES20.glGetString(GLES20.GL_RENDERER).orEmpty()
                    if (prevDisplay != EGL14.EGL_NO_DISPLAY && prevCtx != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglMakeCurrent(prevDisplay, prevDraw, prevRead, prevCtx)
                    } else {
                        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    }
                }
                EGL14.eglDestroySurface(display, surface)
            }
            EGL14.eglDestroyContext(display, eglContext)
            renderer
        }.getOrDefault("")
    }

    private fun isSoftwareRenderer(renderer: String): Boolean {
        if (renderer.isBlank()) return false
        val lower = renderer.lowercase()
        return "swiftshader" in lower || "llvmpipe" in lower || "softpipe" in lower || "pixel flinger" in lower
    }
}
