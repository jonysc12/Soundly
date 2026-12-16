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
        WidgetPresence.setHasWidgets(false)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetPresence.setHasWidgets(appWidgetIds.isNotEmpty())
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        WidgetPresence.refreshFromSystem(context)
    }
}

/**
 * Caché liviana de presencia de widgets activos en el launcher.
 * Evita generar Bitmaps de gradiente, precargar 10 miniaturas de cola y hacer IPC de Glance
 * cada 800ms cuando el usuario no tiene ningún widget colocado en su pantalla de inicio.
 */
object WidgetPresence {
    @Volatile
    private var cachedHasWidgets: Boolean? = null

    fun hasWidgetsCached(): Boolean = cachedHasWidgets == true

    fun isInitialized(): Boolean = cachedHasWidgets != null

    fun setHasWidgets(present: Boolean) {
        cachedHasWidgets = present
    }

    fun refreshFromSystem(context: Context): Boolean {
        val present = runCatching {
            val ids = AppWidgetManager.getInstance(context.applicationContext)
                .getAppWidgetIds(ComponentName(context.applicationContext, MusicWidgetReceiver::class.java))
            ids.isNotEmpty()
        }.getOrDefault(false)
        cachedHasWidgets = present
        return present
    }
}
