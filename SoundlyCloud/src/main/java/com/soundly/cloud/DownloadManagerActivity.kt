package com.soundly.cloud

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

class DownloadManagerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        configureSoundlyCloudWindow()
        super.onCreate(savedInstanceState)
        android.util.Log.i("DownloadManagerActivity", "Iniciando DownloadManagerActivity para gestionar descargas")

        setContent {
            SoundlyCloudWindowHost {
                DownloadManagerScreen(onBack = { finish() })
            }
        }
    }
}
