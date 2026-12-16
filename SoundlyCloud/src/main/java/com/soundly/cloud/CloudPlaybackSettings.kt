package com.soundly.cloud

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CloudAudioQuality(
    internal val targetKbps: Int?,
    val prefersLossless: Boolean = false,
) {
    DATA_SAVER(64),
    STANDARD(128),
    HIGH(null),
    LOSSLESS(null, prefersLossless = true),
}

enum class CloudVideoQuality(val height: Int) {
    P360(360),
    P720(720),
    P1080(1080),
}

data class CloudPlaybackSettings(
    val audioQuality: CloudAudioQuality = CloudAudioQuality.HIGH,
    val videoQuality: CloudVideoQuality = CloudVideoQuality.P720,
    val allowExplicit: Boolean = true,
    val mobileAudioQuality: CloudAudioQuality = audioQuality,
    val mobileVideoQuality: CloudVideoQuality = videoQuality,
    val mobileAudioOnly: Boolean = false,
    val wifiOnlyDownloads: Boolean = true,
    val sendListeningHistory: Boolean = true,
    val preferStudio: Boolean = true,
) {
    internal fun audioFor(connection: CloudConnection) =
        if (connection == CloudConnection.MOBILE) mobileAudioQuality else audioQuality

    internal fun videoFor(connection: CloudConnection): CloudVideoQuality? =
        if (connection == CloudConnection.MOBILE) mobileVideoQuality.takeUnless { mobileAudioOnly }
        else videoQuality

    internal fun allowsDownload(connection: CloudConnection): Boolean =
        connection != CloudConnection.OFFLINE && (!wifiOnlyDownloads || connection == CloudConnection.WIFI)
}

internal class CloudPlaybackPreferences(context: Context) {
    private val storage = context.getSharedPreferences("cloud_playback", Context.MODE_PRIVATE)
    private inline fun <reified T : Enum<T>> readEnum(key: String, fallback: T): T {
        val stored = storage.getString(key, null)
        return enumValues<T>().firstOrNull { it.name == stored } ?: fallback
    }

    private val mutableSettings = MutableStateFlow(
        CloudPlaybackSettings(
            audioQuality = readEnum("audio", CloudAudioQuality.HIGH),
            videoQuality = readEnum("video", CloudVideoQuality.P720),
            allowExplicit = storage.getBoolean("allow_explicit", true),
            mobileAudioQuality = readEnum("mobile_audio", readEnum("audio", CloudAudioQuality.HIGH)),
            mobileVideoQuality = readEnum("mobile_video", readEnum("video", CloudVideoQuality.P720)),
            mobileAudioOnly = storage.getBoolean("mobile_audio_only", false),
            wifiOnlyDownloads = storage.getBoolean("wifi_only_downloads", true),
            sendListeningHistory = storage.getBoolean("send_history", true),
            preferStudio = storage.getBoolean("prefer_studio", true),
        )
    )
    val settings = mutableSettings.asStateFlow()

    @Synchronized
    fun update(transform: (CloudPlaybackSettings) -> CloudPlaybackSettings) {
        val next = transform(mutableSettings.value)
        if (next == mutableSettings.value) return
        storage.edit()
            .putString("audio", next.audioQuality.name)
            .putString("video", next.videoQuality.name)
            .putBoolean("allow_explicit", next.allowExplicit)
            .putString("mobile_audio", next.mobileAudioQuality.name)
            .putString("mobile_video", next.mobileVideoQuality.name)
            .putBoolean("mobile_audio_only", next.mobileAudioOnly)
            .putBoolean("wifi_only_downloads", next.wifiOnlyDownloads)
            .putBoolean("send_history", next.sendListeningHistory)
            .putBoolean("prefer_studio", next.preferStudio)
            .apply()
        mutableSettings.value = next
    }
}

internal fun CloudAudioQuality.ytDlpFormat(default: String): String =
    targetKbps?.let { "bestaudio[abr<=$it]/worstaudio/best" } ?: default

internal fun <T> CloudAudioQuality.selectAudio(
    formats: List<T>,
    bitrateKbps: (T) -> Int,
    isAac: (T) -> Boolean,
): T? {
    val target = targetKbps
    val byBitrate = compareBy<T>(bitrateKbps).thenBy(isAac)
    if (target == null) {
        return formats.maxWithOrNull(compareBy<T>(isAac).thenBy(bitrateKbps))
    }
    val known = formats.filter { bitrateKbps(it) > 0 }
    return known.filter { bitrateKbps(it) <= target }.maxWithOrNull(byBitrate)
        ?: known.minWithOrNull(compareBy<T>(bitrateKbps).thenByDescending(isAac))
        ?: formats.maxWithOrNull(byBitrate)
}

internal fun <T> CloudVideoQuality.selectVideo(
    formats: List<T>,
    height: (T) -> Int,
    bitrate: (T) -> Int,
): T? {
    val cap = this.height
    return formats.filter { height(it) <= cap }
        .maxWithOrNull(compareBy<T>(height).thenBy(bitrate))
        ?: formats.minWithOrNull(compareBy<T>(height).thenBy(bitrate))
}
