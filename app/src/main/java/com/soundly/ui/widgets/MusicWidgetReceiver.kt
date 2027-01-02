package com.soundly.ui.widgets

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

class MusicWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MusicWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetPresence.setHasWidgets(true)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetPresence.refreshFromSystem(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isNotEmpty()) WidgetPresence.setHasWidgets(true)
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetPresence.refreshFromSystem(context)
    }
}

/**
 * Lightweight presence cache for all active Soundly home-screen widgets.
 * Splits player widgets (need artwork gradients & 2s progress ticks) from catalog widgets
 * (need repository snapshots only on track/favorite/playlist changes or manual refresh).
 */
object WidgetPresence {
    @Volatile
    private var cachedHasPlayerWidgets: Boolean? = null

    @Volatile
    private var cachedHasCatalogWidgets: Boolean? = null

    private val playerReceivers: List<Class<*>>
        get() = listOf(
            MusicWidgetReceiver::class.java,
            MediaDeckWidgetReceiver::class.java,
            VinylWidgetReceiver::class.java,
            LyricsWidgetReceiver::class.java,
            QuickBarWidgetReceiver::class.java,
        )

    private val catalogReceivers: List<Class<*>>
        get() = listOf(
            PlaylistsCatalogWidgetReceiver::class.java,
            RecentsCatalogWidgetReceiver::class.java,
            AlbumsCatalogWidgetReceiver::class.java,
            FavoritesCatalogWidgetReceiver::class.java,
            TopSongsCatalogWidgetReceiver::class.java,
            EliseWidgetReceiver::class.java,
        )

    fun hasWidgetsCached(): Boolean = cachedHasPlayerWidgets == true

    fun hasCatalogWidgetsCached(): Boolean = cachedHasCatalogWidgets == true

    fun isInitialized(): Boolean = cachedHasPlayerWidgets != null

    fun setHasWidgets(present: Boolean) {
        cachedHasPlayerWidgets = present
    }

    fun setHasCatalogWidgets(present: Boolean) {
        cachedHasCatalogWidgets = present
    }

    fun refreshFromSystem(context: Context): Boolean {
        val appCtx = context.applicationContext
        val mgr = runCatching { AppWidgetManager.getInstance(appCtx) }.getOrNull()
        val hasPlayer = mgr != null && playerReceivers.any { cls ->
            runCatching { mgr.getAppWidgetIds(ComponentName(appCtx, cls)).isNotEmpty() }.getOrDefault(false)
        }
        val hasCatalog = mgr != null && catalogReceivers.any { cls ->
            runCatching { mgr.getAppWidgetIds(ComponentName(appCtx, cls)).isNotEmpty() }.getOrDefault(false)
        }
        cachedHasPlayerWidgets = hasPlayer
        cachedHasCatalogWidgets = hasCatalog
        return hasPlayer
    }
}
