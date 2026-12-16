package com.soundly.player.vocal

import android.os.Build
import android.view.View
import android.view.Window

/**
 * Keeps this activity on the panel's highest refresh rate while vocal removal
 * is on. Android otherwise drops only this window's frame rate when the
 * process is busy, which shows up on Home and not on the launcher.
 */
object VocalRefresh {
    fun apply(window: Window, view: View, enabled: Boolean) {
        val rate = if (enabled) highestRefreshRate(view) else 0f
        val attrs = window.attributes
        if (attrs.preferredRefreshRate != rate) {
            attrs.preferredRefreshRate = rate
            window.attributes = attrs
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.setFrameRatePowerSavingsBalanced(!enabled)
            view.requestedFrameRate = if (enabled && rate > 0f) {
                rate
            } else {
                View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            }
        }
    }

    private fun highestRefreshRate(view: View): Float {
        val display = view.display ?: return 0f
        return display.supportedModes.maxOfOrNull { it.refreshRate } ?: display.refreshRate
    }
}
