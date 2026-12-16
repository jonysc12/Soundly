package com.soundly.player

import android.Manifest
import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.common.util.UnstableApi
import com.soundly.data.repository.AudioSettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class BluetoothReceiver : BroadcastReceiver() {

    @Inject
    lateinit var repository: AudioSettingsRepository

    companion object {
        private const val TAG = "BluetoothReceiver"
        private val KEY_QUEUE_IDS = stringPreferencesKey("queue_ids")
        private const val ACTION_A2DP_PROFILE_CHANGED = "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED"
    }

    @OptIn(UnstableApi::class)
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d(TAG, "Received intent: $action")

        val isConnectedEvent = when (action) {
            BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED, ACTION_A2DP_PROFILE_CHANGED -> {
                val state = intent.getIntExtra(BluetoothA2dp.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                Log.d(TAG, "A2DP state: $state")
                state == BluetoothProfile.STATE_CONNECTED
            }
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                Log.d(TAG, "ACL_CONNECTED detected")
                true
            }
            else -> false
        }

        if (!isConnectedEvent) {
            Log.d(TAG, "Intent ignored (not a 'connected' state or unknown action)")
            return
        }

        if (!hasBluetoothConnectPermission(context)) {
            Log.w(TAG, "Missing Bluetooth connect permission; skipping autoplay")
            return
        }

        val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        val connectedDeviceAddress = readDeviceAddressSafely(device)
        if (connectedDeviceAddress.isNullOrBlank()) {
            Log.d(TAG, "Connected Bluetooth device address unavailable; skipping autoplay")
            return
        }

        Log.d(TAG, "Potential audio device connected, checking settings...")

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            scope.launch {
                try {
                    val settings = repository.audioSettingsFlow.first()
                    Log.d(TAG, "Settings check: bluetoothAutoplayEnabled=${settings.bluetoothAutoplayEnabled}")

                    if (!settings.bluetoothAutoplayEnabled) {
                        Log.d(TAG, "Autoplay is DISABLED in settings, doing nothing")
                        return@launch
                    }

                    // Solo autoplay si el dispositivo conectado está en la lista de permitidos
                    if (!settings.bluetoothAutoplayDevices.contains(connectedDeviceAddress)) {
                        Log.d(TAG, "Device not in allowed list, skipping autoplay")
                        return@launch
                    }

                    Log.d(TAG, "Autoplay criteria met")
                    // Pequeña espera para asegurar que el ruteo de audio de Android se haya completado
                    delay(1000)

                    val playbackPrefs = appContext.playbackDataStore.data.first()
                    val queueIds = playbackPrefs[KEY_QUEUE_IDS]
                    if (queueIds.isNullOrBlank()) {
                        Log.w(TAG, "Queue is empty or null, cannot autoplay")
                        return@launch
                    }

                    Log.d(TAG, "Queue found, preparing to send PLAY intent")
                    val playIntent = Intent(appContext, PlaybackService::class.java).apply {
                        this.action = "PLAY"
                    }
                    startPlaybackForegroundServiceSafely(appContext, playIntent)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "CRITICAL ERROR in BluetoothReceiver processing", e)
                } finally {
                    pendingResult.finish()
                }
            }
        } catch (t: Throwable) {
            pendingResult.finish()
            throw t
        }
    }

    private fun hasBluetoothConnectPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    private fun readDeviceAddressSafely(device: BluetoothDevice?): String? {
        if (device == null) return null
        return try {
            device.address
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException reading Bluetooth device address", e)
            null
        }
    }

    private fun startPlaybackForegroundServiceSafely(context: Context, playIntent: Intent) {
        try {
            Log.d(TAG, "Calling startForegroundService with PLAY action")
            context.startForegroundService(playIntent)
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "Background foreground service start not allowed by system", e)
            } else if (e is IllegalStateException || e is SecurityException) {
                Log.w(TAG, "Unable to start PlaybackService from BluetoothReceiver", e)
            } else {
                Log.e(TAG, "Unexpected error starting PlaybackService", e)
            }
        }
    }
}
