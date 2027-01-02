package com.soundly.assistant

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * La puerta por la que entran los enlaces, los archivos de audio y "pon … en Soundly". No se ve: pasa el encargo a
 * la pantalla principal, que así sigue siendo una sola aunque la abra otra app.
 */
class OpenMusicActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.let { OutsideRequests.intentFor(this, it) }?.let(::pass)
        finish()
    }

    private fun pass(request: Intent) {
        try {
            startActivity(request)
        } catch (_: SecurityException) {
            // Quien mandó el archivo no dio permiso para leerlo: que al menos la pantalla principal lo diga.
            request.removeFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(request)
        }
    }
}
