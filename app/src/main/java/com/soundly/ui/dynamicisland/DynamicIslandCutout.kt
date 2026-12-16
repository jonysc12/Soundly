package com.soundly.ui.dynamicisland

import android.content.Context
import android.graphics.RectF
import android.os.Build
import android.view.DisplayCutout
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.WindowInsets as ComposeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import kotlin.math.abs

/**
 * Extractor preciso de geometría de cámara frontal (DisplayCutout + cutoutPath en API 31+ + statusBars).
 * Funciona tanto dentro de un Composable en Activity como desde WindowManager en AccessibilityService.
 */
object DynamicIslandCutoutResolver {

    fun resolveFromWindowManager(context: Context): CutoutMetrics {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: return CutoutMetrics()
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.currentWindowMetrics
            val bounds = metrics.bounds
            val screenWidthPx = bounds.width().coerceAtLeast(1)
            val insets = metrics.windowInsets
            val statusTopPx = insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            fromPlatformCutout(
                cutout = insets.displayCutout,
                statusBarTopPx = statusTopPx,
                screenWidthPx = screenWidthPx,
                density = density,
            )
        } else {
            val dm = context.resources.displayMetrics
            val statusBarPx = readStatusBarHeightResourcePx(context)
            val cutout = runCatching {
                @Suppress("DEPRECATION")
                wm.defaultDisplay?.cutout
            }.getOrNull()
            fromPlatformCutout(
                cutout = cutout,
                statusBarTopPx = statusBarPx,
                screenWidthPx = dm.widthPixels.coerceAtLeast(1),
                density = density,
            )
        }
    }

    fun resolveFromView(view: View): CutoutMetrics {
        val density = view.resources.displayMetrics.density.coerceAtLeast(1f)
        val screenWidthPx = view.rootView.width.takeIf { it > 0 }
            ?: view.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val rootInsets = view.rootWindowInsets
        if (rootInsets != null) {
            val statusTopPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                rootInsets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top
            } else {
                @Suppress("DEPRECATION")
                rootInsets.systemWindowInsetTop
            }
            val cutout = rootInsets.displayCutout
            return fromPlatformCutout(
                cutout = cutout,
                statusBarTopPx = statusTopPx,
                screenWidthPx = screenWidthPx,
                density = density,
            )
        }
        return resolveFromWindowManager(view.context)
    }

    private fun fromPlatformCutout(
        cutout: DisplayCutout?,
        statusBarTopPx: Int,
        screenWidthPx: Int,
        density: Float,
    ): CutoutMetrics {
        val screenWidthDp = screenWidthPx / density
        val statusBarDp = statusBarTopPx / density
        if (cutout == null) {
            return CutoutMetrics(
                hasTopCutout = false,
                isCenteredCutout = false,
                statusBarHeightDp = statusBarDp,
                screenWidthDp = screenWidthDp,
            )
        }

        val safeTopPx = cutout.safeInsetTop
        val topRect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            cutout.boundingRectTop
        } else {
            cutout.boundingRects.firstOrNull { it.top == 0 && it.height() > 0 }
        }

        val hasTop = safeTopPx > 0 && topRect != null && !topRect.isEmpty
        if (!hasTop || topRect == null) {
            return CutoutMetrics(
                hasTopCutout = false,
                isCenteredCutout = false,
                safeInsetTopDp = safeTopPx / density,
                statusBarHeightDp = statusBarDp,
                screenWidthDp = screenWidthDp,
            )
        }

        // En Android 12+ (API 31+), DisplayCutout.cutoutPath expone la forma real de la lente
        // (p. ej. el círculo exacto del punch-hole sin el margen superior vacío).
        var lensLeftPx = topRect.left.toFloat()
        var lensTopPx = topRect.top.toFloat()
        var lensRightPx = topRect.right.toFloat()
        var lensBottomPx = topRect.bottom.toFloat()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val path = cutout.cutoutPath
            if (path != null) {
                val pathBounds = RectF()
                @Suppress("DEPRECATION")
                path.computeBounds(pathBounds, true)
                if (!pathBounds.isEmpty && pathBounds.top < safeTopPx * 1.5f) {
                    lensLeftPx = pathBounds.left
                    lensTopPx = pathBounds.top
                    lensRightPx = pathBounds.right
                    lensBottomPx = pathBounds.bottom
                }
            }
        } else {
            // En API 29-30 donde boundingRectTop empieza en y=0, estimamos el centro de la lente
            // dentro de la banda superior para evitar pegar la cápsula al borde superior.
            val estimatedDiameter = topRect.width().toFloat().coerceAtMost(topRect.height().toFloat())
            val insetMargin = ((topRect.height() - estimatedDiameter) * 0.5f).coerceAtLeast(0f)
            lensTopPx = topRect.top + insetMargin
            lensBottomPx = lensTopPx + estimatedDiameter
        }

        val centerXPx = (lensLeftPx + lensRightPx) / 2f
        val centerYPx = (lensTopPx + lensBottomPx) / 2f
        val widthPx = (lensRightPx - lensLeftPx).coerceAtLeast(1f)
        val heightPx = (lensBottomPx - lensTopPx).coerceAtLeast(1f)

        // Se considera cámara centrada si su centro está dentro del ±14% del eje central.
        val isCentered = abs(centerXPx - screenWidthPx / 2f) <= screenWidthPx * 0.14f

        return CutoutMetrics(
            hasTopCutout = true,
            isCenteredCutout = isCentered,
            cutoutCenterXdp = centerXPx / density,
            cutoutCenterYdp = centerYPx / density,
            cutoutWidthDp = widthPx / density,
            cutoutHeightDp = heightPx / density,
            safeInsetTopDp = safeTopPx / density,
            statusBarHeightDp = statusBarDp.coerceAtLeast(safeTopPx / density),
            screenWidthDp = screenWidthDp,
        )
    }

    private fun readStatusBarHeightResourcePx(context: Context): Int {
        val resId = context.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (resId > 0) context.resources.getDimensionPixelSize(resId) else 0
    }
}

/**
 * Recuerda y actualiza de forma reactiva las métricas del recorte de cámara en Compose
 * leyendo [ComposeWindowInsets.displayCutout], [ComposeWindowInsets.statusBars] y [View.rootWindowInsets].
 */
@Composable
fun rememberDynamicIslandCutoutMetrics(): CutoutMetrics {
    val view = LocalView.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    // Suscripción reactiva a los WindowInsets de Compose (recompone si cambia la orientación o los insets).
    val cutoutTopPx = ComposeWindowInsets.displayCutout.getTop(density)
    val statusTopPx = ComposeWindowInsets.statusBars.getTop(density)

    var metrics by remember(view, config.orientation, config.screenWidthDp, cutoutTopPx, statusTopPx) {
        mutableStateOf(DynamicIslandCutoutResolver.resolveFromView(view))
    }

    DisposableEffect(view, config.orientation, cutoutTopPx, statusTopPx) {
        val layoutListener = ViewTreeObserver.OnGlobalLayoutListener {
            val updated = DynamicIslandCutoutResolver.resolveFromView(view)
            if (updated != metrics) metrics = updated
        }
        view.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        val initial = DynamicIslandCutoutResolver.resolveFromView(view)
        if (initial != metrics) metrics = initial
        onDispose {
            if (view.viewTreeObserver.isAlive) {
                view.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
            }
        }
    }

    return metrics
}
