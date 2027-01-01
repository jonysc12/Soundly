package com.soundly.ui.widgets

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.media3.common.util.UnstableApi

@UnstableApi
abstract class BaseSoundlyPlayerWidgetReceiver : GlanceAppWidgetReceiver() {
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

@UnstableApi
abstract class BaseSoundlyCatalogWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetPresence.setHasCatalogWidgets(true)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetPresence.refreshFromSystem(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isNotEmpty()) WidgetPresence.setHasCatalogWidgets(true)
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetPresence.refreshFromSystem(context)
    }
}

@UnstableApi
class MediaDeckWidgetReceiver : BaseSoundlyPlayerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MediaDeckWidget()
}

@UnstableApi
class VinylWidgetReceiver : BaseSoundlyPlayerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VinylWidget()
}

@UnstableApi
class LyricsWidgetReceiver : BaseSoundlyPlayerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LyricsWidget()
}

@UnstableApi
class QuickBarWidgetReceiver : BaseSoundlyPlayerWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickBarWidget()
}

@UnstableApi
class PlaylistsCatalogWidgetReceiver : BaseSoundlyCatalogWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PlaylistsCatalogWidget()
}

@UnstableApi
class RecentsCatalogWidgetReceiver : BaseSoundlyCatalogWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RecentsCatalogWidget()
}

@UnstableApi
class AlbumsCatalogWidgetReceiver : BaseSoundlyCatalogWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AlbumsCatalogWidget()
}

@UnstableApi
class FavoritesCatalogWidgetReceiver : BaseSoundlyCatalogWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FavoritesCatalogWidget()
}

@UnstableApi
class TopSongsCatalogWidgetReceiver : BaseSoundlyCatalogWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TopSongsCatalogWidget()
}
