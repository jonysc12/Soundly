package com.soundly.player

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.reflect.Method
import java.util.Locale

/**
 * Runtime hardware inspection for connected audio sinks, Android API 33+ Direct Playback
 * profiles, and negotiated Bluetooth A2DP codecs.
 */
object AudioHardwareProbe {

    data class SinkDetails(
        val id: Int,
        val type: Int,
        val name: String,
        val kind: AudioRouting.Kind,
        val isActive: Boolean,
        val encodings: List<String>,
        val supportsFloat32: Boolean,
        val supportsPcm24: Boolean,
        val minRateHz: Int?,
        val maxRateHz: Int?,
        val sampleRates: List<Int>,
        val maxChannels: Int?,
    )

    data class DirectPathSupport(
        val isDirectSupported: Boolean = false,
        val isOffloadSupported: Boolean = false,
        val supportsFloat: Boolean = false,
        val supportsPcm24: Boolean = false,
        val supportsPcm16: Boolean = false,
        val directSampleRates: List<Int> = emptyList(),
    )

    data class BluetoothCodecSnapshot(
        val isConnected: Boolean = false,
        val deviceName: String? = null,
        val codecName: String? = null,
        val sampleRateHz: Int? = null,
        val bitDepth: Int? = null,
        val ldacMode: String? = null,
        val isHiResWireless: Boolean = false,
        val permissionGranted: Boolean = true,
    )

    fun inspectConnectedSinks(
        audioManager: AudioManager,
        activeDeviceId: Int?,
    ): List<SinkDetails> {
        val rawInfos = runCatching { audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull()
            ?: return emptyList()
        val chosenId = AudioRouting.selectedId.value
        val fallbackActiveId = activeDeviceId ?: AudioRouting.activeOf(rawInfos, chosenId)?.id

        return rawInfos
            .filter { it.isSink }
            .mapNotNull { info -> AudioRouting.kindOf(info.type)?.let { info to it } }
            .groupBy { (info, kind) ->
                val cleanName = if (kind == AudioRouting.Kind.PHONE || kind == AudioRouting.Kind.WIRED) {
                    ""
                } else {
                    info.productName?.toString()?.trim().orEmpty()
                }
                cleanName to kind
            }
            .map { (key, candidates) ->
                val (cleanName, kind) = key
                val best = candidates.minBy { (info, _) ->
                    when (info.type) {
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 0
                        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> 1
                        else -> 2
                    }
                }.first
                val encInts = best.encodings.toSet()
                val rates = best.sampleRates.filter { it > 0 }.distinct().sorted()
                val channels = best.channelCounts.maxOrNull()?.takeIf { it > 0 }
                SinkDetails(
                    id = best.id,
                    type = best.type,
                    name = cleanName,
                    kind = kind,
                    isActive = candidates.any { (info, _) -> info.id == fallbackActiveId },
                    encodings = formatEncodingList(encInts),
                    supportsFloat32 = AudioFormat.ENCODING_PCM_FLOAT in encInts,
                    supportsPcm24 = AudioFormat.ENCODING_PCM_24BIT_PACKED in encInts || 21 in encInts || 22 in encInts,
                    minRateHz = rates.firstOrNull(),
                    maxRateHz = rates.lastOrNull(),
                    sampleRates = rates,
                    maxChannels = channels,
                )
            }
            .sortedBy { it.kind.ordinal }
    }

    fun formatEncodingList(encodings: Collection<Int>): List<String> {
        if (encodings.isEmpty()) return emptyList()
        val result = mutableListOf<String>()
        if (AudioFormat.ENCODING_PCM_16BIT in encodings) result.add("16-bit")
        if (AudioFormat.ENCODING_PCM_24BIT_PACKED in encodings || 21 in encodings) result.add("24-bit")
        if (AudioFormat.ENCODING_PCM_32BIT in encodings || 22 in encodings) result.add("32-bit")
        if (AudioFormat.ENCODING_PCM_FLOAT in encodings) result.add("32-bit Float")
        if (AudioFormat.ENCODING_DSD in encodings) result.add("DSD")
        return result
    }

    fun probeDirectPlayback(
        audioManager: AudioManager?,
        sampleRateHz: Int = 48_000,
        channelCount: Int = 2,
    ): DirectPathSupport {
        if (audioManager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return DirectPathSupport()
        }
        return runCatching {
            probeDirectApi33(audioManager, sampleRateHz.takeIf { it > 0 } ?: 48_000, channelCount.coerceIn(1, 2))
        }.getOrDefault(DirectPathSupport())
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun probeDirectApi33(
        audioManager: AudioManager,
        sampleRateHz: Int,
        channelCount: Int,
    ): DirectPathSupport {
        val channelMask = if (channelCount == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val profileRates = runCatching {
            audioManager.getDirectProfilesForAttributes(attrs)
                .flatMap { it.sampleRates.toList() }
                .filter { it > 0 }
                .distinct()
                .sorted()
        }.getOrDefault(emptyList())

        fun checkSupport(encoding: Int): Int = runCatching {
            val fmt = AudioFormat.Builder()
                .setEncoding(encoding)
                .setSampleRate(sampleRateHz)
                .setChannelMask(channelMask)
                .build()
            AudioManager.getDirectPlaybackSupport(fmt, attrs)
        }.getOrDefault(AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED)

        val fSupport = checkSupport(AudioFormat.ENCODING_PCM_FLOAT)
        val p24Support = checkSupport(AudioFormat.ENCODING_PCM_24BIT_PACKED)
        val p16Support = checkSupport(AudioFormat.ENCODING_PCM_16BIT)

        val supportsFloat = fSupport != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
        val supportsPcm24 = p24Support != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
        val supportsPcm16 = p16Support != AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
        val anyOffload = (fSupport and AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED) != 0 ||
            (p24Support and AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED) != 0 ||
            (p16Support and AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED) != 0

        return DirectPathSupport(
            isDirectSupported = supportsFloat || supportsPcm24 || supportsPcm16,
            isOffloadSupported = anyOffload,
            supportsFloat = supportsFloat,
            supportsPcm24 = supportsPcm24,
            supportsPcm16 = supportsPcm16,
            directSampleRates = profileRates,
        )
    }
}

/**
 * Lifecycle-scoped Bluetooth A2DP codec observer for [com.soundly.ui.screens.settings.pages.AudioOutputPage].
 */
internal class BluetoothCodecMonitor(context: Context) {
    private val appContext = context.applicationContext
    private val _snapshot = MutableStateFlow(AudioHardwareProbe.BluetoothCodecSnapshot())
    val snapshot: StateFlow<AudioHardwareProbe.BluetoothCodecSnapshot> = _snapshot.asStateFlow()

    private var a2dpProxy: BluetoothA2dp? = null
    private var registered = false

    private fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED

    private val profileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = proxy as? BluetoothA2dp
                refresh()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) {
                a2dpProxy = null
                _snapshot.value = AudioHardwareProbe.BluetoothCodecSnapshot(permissionGranted = hasPermission())
            }
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    fun start() {
        if (!registered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_CODEC_CONFIG_CHANGED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    appContext.registerReceiver(receiver, filter)
                }
                registered = true
            }
        }
        val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        runCatching {
            btManager?.adapter?.getProfileProxy(appContext, profileListener, BluetoothProfile.A2DP)
        }
        refresh()
    }

    fun stop() {
        if (registered) {
            runCatching { appContext.unregisterReceiver(receiver) }
            registered = false
        }
        val proxy = a2dpProxy
        if (proxy != null) {
            val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            runCatching { btManager?.adapter?.closeProfileProxy(BluetoothProfile.A2DP, proxy) }
            a2dpProxy = null
        }
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        val perm = hasPermission()
        if (!perm) {
            val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val hasBt = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                ?.any { it.isSink && AudioRouting.kindOf(it.type) == AudioRouting.Kind.BLUETOOTH } == true
            _snapshot.value = AudioHardwareProbe.BluetoothCodecSnapshot(
                isConnected = hasBt,
                permissionGranted = false,
            )
            return
        }

        val a2dp = a2dpProxy ?: run {
            _snapshot.value = AudioHardwareProbe.BluetoothCodecSnapshot(permissionGranted = true)
            return
        }

        runCatching {
            val activeDevice = a2dp.connectedDevices.firstOrNull()
            if (activeDevice == null) {
                _snapshot.value = AudioHardwareProbe.BluetoothCodecSnapshot(permissionGranted = true)
                return
            }
            val devName = runCatching { activeDevice.alias ?: activeDevice.name }.getOrNull()
            val getStatus: Method? = runCatching {
                a2dp.javaClass.getMethod("getCodecStatus", BluetoothDevice::class.java)
            }.getOrNull()
            val statusObj = getStatus?.invoke(a2dp, activeDevice)
            if (statusObj != null) {
                parseStatus(statusObj, devName)?.let {
                    _snapshot.value = it
                    return
                }
            }
            _snapshot.value = AudioHardwareProbe.BluetoothCodecSnapshot(
                isConnected = true,
                deviceName = devName,
                permissionGranted = true,
            )
        }
    }

    private fun parseStatus(statusObj: Any, deviceName: String?): AudioHardwareProbe.BluetoothCodecSnapshot? =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                statusObj is android.bluetooth.BluetoothCodecStatus
            ) {
                val cfg = statusObj.codecConfig ?: return null
                val extendedName = if (Build.VERSION.SDK_INT >= 35) {
                    runCatching { cfg.extendedCodecType?.codecName }.getOrNull()?.takeIf { it.isNotBlank() }
                } else null
                val reflectName = runCatching {
                    (cfg.javaClass.getMethod("getCodecName").invoke(cfg) as? String)?.takeIf { it.isNotBlank() }
                }.getOrNull()
                val name = extendedName ?: reflectName ?: mapCodecType(cfg.codecType)
                val rate = mapSampleRate(cfg.sampleRate)
                val bits = mapBitDepth(cfg.bitsPerSample)
                val ldacMode = if (cfg.codecType == 4) mapLdacMode(cfg.codecSpecific1) else null
                AudioHardwareProbe.BluetoothCodecSnapshot(
                    isConnected = true,
                    deviceName = deviceName,
                    codecName = name,
                    sampleRateHz = rate,
                    bitDepth = bits,
                    ldacMode = ldacMode,
                    isHiResWireless = isHiResCodec(name, rate, bits),
                    permissionGranted = true,
                )
            } else {
                val cfg = statusObj.javaClass.getMethod("getCodecConfig").invoke(statusObj) ?: return null
                val clazz = cfg.javaClass
                val codecType = (clazz.getMethod("getCodecType").invoke(cfg) as? Int) ?: -1
                val rateMask = (clazz.getMethod("getSampleRate").invoke(cfg) as? Int) ?: 0
                val bitsMask = (clazz.getMethod("getBitsPerSample").invoke(cfg) as? Int) ?: 0
                val spec1 = (clazz.getMethod("getCodecSpecific1").invoke(cfg) as? Number)?.toLong() ?: 0L
                val reflectName = runCatching {
                    (clazz.getMethod("getCodecName").invoke(cfg) as? String)?.takeIf { it.isNotBlank() }
                }.getOrNull()
                val name = reflectName ?: mapCodecType(codecType)
                val rate = mapSampleRate(rateMask)
                val bits = mapBitDepth(bitsMask)
                val ldacMode = if (codecType == 4) mapLdacMode(spec1) else null
                AudioHardwareProbe.BluetoothCodecSnapshot(
                    isConnected = true,
                    deviceName = deviceName,
                    codecName = name,
                    sampleRateHz = rate,
                    bitDepth = bits,
                    ldacMode = ldacMode,
                    isHiResWireless = isHiResCodec(name, rate, bits),
                    permissionGranted = true,
                )
            }
        }.getOrNull()

    companion object {
        private const val ACTION_CODEC_CONFIG_CHANGED = "android.bluetooth.a2dp.profile.action.CODEC_CONFIG_CHANGED"

        private fun mapCodecType(type: Int): String? = when (type) {
            0 -> "SBC"
            1 -> "AAC"
            2 -> "aptX"
            3 -> "aptX HD"
            4 -> "LDAC"
            5 -> "LC3"
            6 -> "Opus"
            else -> null
        }

        private fun mapSampleRate(mask: Int): Int? = when {
            mask in setOf(44100, 48000, 88200, 96000, 176400, 192000) -> mask
            mask <= 0 || mask > 63 -> null
            (mask and (1 shl 5)) != 0 -> 192000
            (mask and (1 shl 4)) != 0 -> 176400
            (mask and (1 shl 3)) != 0 -> 96000
            (mask and (1 shl 2)) != 0 -> 88200
            (mask and (1 shl 1)) != 0 -> 48000
            (mask and (1 shl 0)) != 0 -> 44100
            else -> null
        }

        private fun mapBitDepth(mask: Int): Int? = when {
            mask in setOf(16, 24, 32) -> mask
            mask <= 0 || mask > 7 -> null
            (mask and (1 shl 2)) != 0 -> 32
            (mask and (1 shl 1)) != 0 -> 24
            (mask and (1 shl 0)) != 0 -> 16
            else -> null
        }

        private fun mapLdacMode(param1: Long): String? = when (param1) {
            1000L -> "990 kbps (HQ)"
            1001L -> "660 kbps"
            1002L -> "330 kbps"
            1003L -> "ABR"
            else -> null
        }

        private fun isHiResCodec(name: String?, rate: Int?, bits: Int?): Boolean {
            val upper = name?.uppercase(Locale.ROOT).orEmpty()
            if ("LDAC" in upper || "LHDC" in upper || "LOSSLESS" in upper || "APTX HD" in upper || "UHQ" in upper) {
                return true
            }
            return (rate != null && rate >= 88_200) || (bits != null && bits >= 24)
        }
    }
}
