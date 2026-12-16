package com.soundly.cloud

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import dagger.hilt.android.AndroidEntryPoint
import java.util.logging.Level
import java.util.logging.Logger

@AndroidEntryPoint
class SoundlyCloudActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        configureSoundlyCloudWindow()
        super.onCreate(savedInstanceState)
        android.util.Log.i("SoundlyCloudActivity", "Iniciando SoundlyCloudActivity. Configurando canal de notificaciones y entorno.")

        // Desactivar logs ruidosos de jaudiotagger
        Logger.getLogger("org.jaudiotagger").level = Level.OFF

        createNotificationChannel()

        setContent {
            SoundlyCloudWindowHost {
                SoundlyCloudScreen()
            }
        }
    }

    private fun createNotificationChannel() {
        val channelId = "soundly_downloads"
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(channelId, "Descargas", NotificationManager.IMPORTANCE_LOW)
        notificationManager.createNotificationChannel(channel)
        android.util.Log.d("SoundlyCloudActivity", "Canal de notificaciones de descargas 'soundly_downloads' verificado o creado correctamente.")
    }
}
