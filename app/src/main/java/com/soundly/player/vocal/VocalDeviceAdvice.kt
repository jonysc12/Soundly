package com.soundly.player.vocal

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import com.soundly.R
import java.io.File

/**
 * Inspects SoC core topology, ARMv8.2 FP16 SIMD support, and RAM headroom to gate Vocal Studio
 * on devices capable of smooth real-time separation and pick optimal MNN thread counts.
 */
object VocalDeviceAdvice {

    data class Capability(
        val isCapable: Boolean,
        val supportsStudioHq: Boolean,
        val totalRamBytes: Long,
        val totalCores: Int,
        val fastCores: Int,
        val maxFreqKhz: Long,
        val hasFp16Simd: Boolean,
    )

    @Volatile
    private var cachedCapability: Capability? = null

    private const val MIN_CAPABLE_RAM_BYTES = 3_400_000_000L // ~4 GB physical tier
    private const val MIN_STUDIO_RAM_BYTES = 5_200_000_000L  // ~6 GB+ physical tier
    private const val MIN_BIG_CORE_FREQ_KHZ = 1_950_000L     // ~2.0 GHz performance core

    fun evaluate(context: Context): Capability {
        cachedCapability?.let { return it }
        synchronized(this) {
            cachedCapability?.let { return it }
            val computed = probeDeviceCapability(context.applicationContext)
            cachedCapability = computed
            return computed
        }
    }

    fun isDeviceCapable(context: Context): Boolean = evaluate(context).isCapable

    fun warning(context: Context): String {
        val cap = evaluate(context)
        return when {
            !cap.isCapable -> context.getString(R.string.audio_vocal_removal_device_unsupported)
            cap.supportsStudioHq -> context.getString(R.string.audio_vocal_removal_device_ok)
            else -> context.getString(R.string.audio_vocal_removal_device_slow)
        }
    }

    private fun probeDeviceCapability(context: Context): Capability {
        val is64Bit = Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        val nativeReady = is64Bit && VinnetNative.isLibraryLoaded && runCatching { VinnetNative.available() }.getOrDefault(false)

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRam = memInfo.totalMem

        val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val freqs = readMaxFrequenciesKhz(totalCores)
        val fastest = freqs.maxOrNull() ?: 0L
        val positiveFreqs = freqs.filter { it > 0L }
        val slowestMax = positiveFreqs.minOrNull() ?: 0L
        val fastCores = if (fastest > 0L) {
            freqs.count { it >= (fastest * 65L) / 100L }.coerceAtLeast(1)
        } else {
            totalCores.coerceAtMost(4)
        }

        val cpuFeatures = readCpuFeaturesLower()
        val featuresExposed = cpuFeatures.isNotEmpty()
        val hasFp16Simd = if (featuresExposed) {
            "asimdhp" in cpuFeatures || "fphp" in cpuFeatures
        } else {
            // When kernel hides /proc/cpuinfo Features, infer modern ARMv8.2+ big.LITTLE topology
            fastest <= 0L || fastest >= 2_200_000L || (slowestMax > 0L && fastest >= (slowestMax * 115L) / 100L)
        }

        val clockCapable = fastest <= 0L || fastest >= MIN_BIG_CORE_FREQ_KHZ
        val coresCapable = totalCores >= 6 || (fastest <= 0L && totalCores >= 4)
        val ramCapable = !isLowRam && (totalRam <= 0L || totalRam >= MIN_CAPABLE_RAM_BYTES)

        val isCapable = nativeReady && ramCapable && coresCapable && clockCapable && hasFp16Simd
        val supportsStudioHq = isCapable &&
            fastCores >= 4 &&
            (fastest <= 0L || fastest >= 2_350_000L) &&
            (totalRam <= 0L || totalRam >= MIN_STUDIO_RAM_BYTES)

        return Capability(
            isCapable = isCapable,
            supportsStudioHq = supportsStudioHq,
            totalRamBytes = totalRam,
            totalCores = totalCores,
            fastCores = fastCores,
            maxFreqKhz = fastest,
            hasFp16Simd = hasFp16Simd,
        )
    }

    private fun readMaxFrequenciesKhz(coreCount: Int): LongArray = LongArray(coreCount) { index ->
        runCatching {
            File("/sys/devices/system/cpu/cpu$index/cpufreq/cpuinfo_max_freq")
                .readText()
                .trim()
                .toLong()
        }.getOrDefault(0L)
    }

    private fun readCpuFeaturesLower(): String = runCatching {
        File("/proc/cpuinfo").useLines { lines ->
            lines.firstOrNull { line ->
                line.startsWith("Features", ignoreCase = true) ||
                    line.startsWith("flags", ignoreCase = true)
            }?.substringAfter(':')?.trim()?.lowercase().orEmpty()
        }
    }.getOrDefault("")

    /**
     * Counts performance/big/prime cores (>= 65% of max SoC clock) so modern 1+5+2 (Tensor G5)
     * and 1+3+4 (Snapdragon) layouts are detected accurately without counting efficiency cores.
     */
    internal fun fastCoreCount(): Int {
        cachedCapability?.let { return it.fastCores }
        val n = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val freqs = readMaxFrequenciesKhz(n)
        val fastest = freqs.maxOrNull() ?: 0L
        if (fastest <= 0L) return n.coerceAtMost(4)
        return freqs.count { it >= (fastest * 65L) / 100L }.coerceAtLeast(1)
    }

    /**
     * Picks the measured sweet-spot thread count pinned onto Prime/Big cores:
     * - Cool or normal warm (<= LIGHT, e.g. 39°C): 4 threads
     * - Moderate (43°C+): 3 threads
     * - Severe (45°C+): 2 threads
     */
    internal fun recommendedThreads(modelId: VocalModelId, thermalStatus: Int): Int {
        val fast = fastCoreCount()
        val cap = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                thermalStatus >= PowerManager.THERMAL_STATUS_SEVERE -> 2
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                thermalStatus >= PowerManager.THERMAL_STATUS_MODERATE -> 3
            modelId == VocalModelId.STUDIO_HQ -> 4
            else -> 4
        }
        return fast.coerceIn(2, cap)
    }
}
