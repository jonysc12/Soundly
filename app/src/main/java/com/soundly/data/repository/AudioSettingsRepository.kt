package com.soundly.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.soundly.player.crossmix.CrossmixCurve
import com.soundly.player.crossmix.CrossmixLength
import com.soundly.player.crossmix.CrossmixMode
import com.soundly.player.crossmix.CrossmixPreset
import com.soundly.player.crossmix.CrossmixSettings
import com.soundly.player.crossmix.CrossmixStyle
import com.soundly.player.crossmix.CrossmixTempoMatch
import com.soundly.player.crossmix.CrossmixTiming
import com.soundly.player.crossmix.TransportEffect
import com.soundly.player.crossmix.VocalProtectionMode
import com.soundly.player.eq.EqLayout
import com.soundly.player.eq.EqTuning
import com.soundly.player.eq.EqualizerMode
import com.soundly.player.eq.EqualizerPreset
import com.soundly.player.vocal.VocalModelId
import com.soundly.player.vocal.VocalQualityMode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.audioDataStore by preferencesDataStore(name = "audio_settings")

enum class NormalizationLevel {
    LOW, NORMAL, HIGH
}

/**
 * Formato PCM que se pide al AudioTrack.
 *
 * El flotante de 32 bits es el único camino de Media3 que conserva una muestra
 * de 24 bits. El altavoz del teléfono se queda en 16 bits aunque se pida
 * flotante: varios mezcladores de fabricante aceptan el track y lo reconvierten
 * con distorsión.
 */
enum class OutputPcmMode {
    PCM_16,
    FLOAT_32,
}

enum class OutputBufferProfile(
    val minDurationUs: Int,
    val maxDurationUs: Int,
    val multiplicationFactor: Int,
) {
    LOW_LATENCY(minDurationUs = 35_000, maxDurationUs = 80_000, multiplicationFactor = 2),
    BALANCED(minDurationUs = 65_000, maxDurationUs = 140_000, multiplicationFactor = 2),
    HIGH_STABILITY(minDurationUs = 150_000, maxDurationUs = 350_000, multiplicationFactor = 4),
}

data class PairedDevice(
    val name: String,
    val address: String
)

data class AudioSettings(
    val gaplessEnabled: Boolean = true,
    val monoEnabled: Boolean = false,
    val normalizationEnabled: Boolean = true,
    val normalizationLevel: NormalizationLevel = NormalizationLevel.NORMAL,
    val audioFocusEnabled: Boolean = true,
    val equalizerEnabled: Boolean = false,
    val equalizerBandLevels: Map<Int, Int> = emptyMap(), // Legacy 5-band millibels (retained for migration)
    val equalizerMode: EqualizerMode = EqualizerMode.GRAPHIC,
    val equalizerPreset: String = EqualizerPreset.FLAT.name,
    val equalizerBandsDb: List<Float> = List(EqLayout.BAND_COUNT) { 0f },
    val equalizerPreampDb: Float = 0f,
    val equalizerLimiterEnabled: Boolean = true,
    val equalizerBalance: Float = 0f,
    val equalizerToneX: Int = 0,
    val equalizerToneY: Int = 0,
    val equalizerToneFocused: Boolean = false,
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val crossfadeEnabled: Boolean = false,
    val crossfadeDuration: Int = 5, // In seconds
    /** Mezcla automática (Automix): decide sola el momento y la duración de cada transición. */
    val autoMixEnabled: Boolean = false,
    val useOnnxAnalysis: Boolean = true,
    val bluetoothAutoplayEnabled: Boolean = false,
    val bluetoothAutoplayDevices: Set<String> = emptySet(),
    
    // Safe Playback
    val safePlaybackEnabled: Boolean = false,
    val ignoreSpeakerExposure: Boolean = true,
    val userAge: Int = 20,
    val dailyExposureMinutes: Int = 0,
    val lastExposureResetTimestamp: Long = 0L,
    val intelligentVolumeReduction: Boolean = true,
    
    // Advanced Safe Playback
    val weeklyExposureMinutes: Map<Int, Int> = emptyMap(), // Day of week to minutes
    val forcedRestEnabled: Boolean = false,
    val isResting: Boolean = false,
    val restEndTime: Long = 0L,
    val dbMonitoringEnabled: Boolean = true,
    val safePlaybackNotificationsEnabled: Boolean = true,

    /** Precisión pedida al AudioTrack. La ruta puede seguir en 16 bits. */
    val outputPcmMode: OutputPcmMode = OutputPcmMode.PCM_16,
    /** Si hay un DAC USB conectado, la música va ahí salvo que se elija otra salida. */
    val preferUsbDac: Boolean = false,
    /** Modo Pure Direct: omite todo el DSP interno (EQ, normalización, mono, mezcla, voz) para máxima pureza. */
    val pureDirectEnabled: Boolean = false,
    /** Perfil del búfer PCM de AudioTrack (latencia vs estabilidad con DACs Hi-Res / LDAC). */
    val outputBufferProfile: OutputBufferProfile = OutputBufferProfile.BALANCED,
    /** Pausa automáticamente la reproducción al desconectar audífonos, DAC o Bluetooth. */
    val pauseOnDisconnect: Boolean = true,

    // Crossmix & Transport Fades (Automix dedicated settings)
    val crossmixMode: CrossmixMode = CrossmixMode.OFF,
    val crossmixPreset: CrossmixPreset = CrossmixPreset.CLUB,
    val crossmixStyle: String = "Automatic",
    val crossmixLength: CrossmixLength = CrossmixLength.MEDIUM,
    val crossmixTiming: CrossmixTiming = CrossmixTiming.OUTRO,
    val crossmixTempoMatch: CrossmixTempoMatch = CrossmixTempoMatch.GENTLE,
    val crossmixAlwaysMix: Boolean = false,
    val crossmixStunts: Boolean = true,
    val crossmixDisableForGapless: Boolean = false,
    val crossmixPreserveIntros: Boolean = true,
    val crossmixProtectVocals: Boolean = true,
    val crossmixVocalMode: VocalProtectionMode = VocalProtectionMode.MID_SIDE_POCKET,
    val crossmixLoudnessMatch: Boolean = true,
    val crossmixHarmonicPriority: Boolean = true,
    val crossmixAntiRepeat: Boolean = true,
    val crossmixPitchLock: Boolean = true,
    val crossmixEnabledStyles: Set<String> = emptySet(),
    val crossmixFavoriteStyles: Set<String> = emptySet(),
    val manualCrossfadeCurve: CrossmixCurve = CrossmixCurve.EQUAL_POWER,
    val transportFadeEnabled: Boolean = false,
    val transportFadeSeconds: Float = 0.8f,
    val transportEffect: TransportEffect = TransportEffect.OFF,
    val blendSkips: Boolean = false,
    val blendAhead: Boolean = false,
    /** Quitar la voz en tiempo real con IA descargada bajo demanda. */
    val vocalRemovalEnabled: Boolean = false,
    /** Modelo MNN FP16 MDX-Net seleccionado para quitar voz. */
    val vocalRemovalModel: VocalModelId = VocalModelId.BALANCED,
    /** Perfil de solapamiento/temperatura del motor vocal. */
    val vocalRemovalQuality: VocalQualityMode = VocalQualityMode.BALANCED,
    /** Limpieza profunda UVR5 (doble pasada con inversión de fase contra coros y reverb). */
    val vocalDeepCleanEnabled: Boolean = false,
    /** Protege subgraves (<70 Hz) y restaura aire agudo (>17.6 kHz) de la mezcla original. */
    val vocalPreserveBassAir: Boolean = true,
    /** Pide la frecuencia más alta de la pantalla en toda la app. */
    val maxPerformanceEnabled: Boolean = false,
) {
    fun toCrossmixSettings(): CrossmixSettings = CrossmixSettings(
        style = CrossmixStyle.fromSetting(crossmixStyle),
        length = crossmixLength,
        timing = crossmixTiming,
        tempoMatch = crossmixTempoMatch,
        alwaysMix = crossmixAlwaysMix,
        stunts = crossmixStunts,
        disableForGapless = crossmixDisableForGapless,
        preserveIntros = crossmixPreserveIntros,
        protectVocals = crossmixProtectVocals && crossmixVocalMode != VocalProtectionMode.OFF,
        neuralBeatAnalysis = useOnnxAnalysis,
        vocalMode = if (crossmixProtectVocals) crossmixVocalMode else VocalProtectionMode.OFF,
        loudnessMatch = crossmixLoudnessMatch,
        harmonicPriority = crossmixHarmonicPriority,
        antiRepeat = crossmixAntiRepeat,
        pitchLock = crossmixPitchLock,
        preset = crossmixPreset,
        enabledStyles = crossmixEnabledStyles,
        favoriteStyles = crossmixFavoriteStyles,
    )

    fun toEqTuning(): EqTuning = EqTuning.build(
        enabled = equalizerEnabled,
        mode = equalizerMode,
        bandsDb = equalizerBandsDb,
        toneX = equalizerToneX,
        toneY = equalizerToneY,
        toneFocused = equalizerToneFocused,
        preampDb = equalizerPreampDb,
        autoLimiter = equalizerLimiterEnabled,
        bassBoostStrength = bassBoostStrength,
        virtualizerStrength = virtualizerStrength,
        balance = equalizerBalance,
    )
}

@Singleton
class AudioSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object PreferencesKeys {
        val GAPLESS_ENABLED = booleanPreferencesKey("gapless_enabled")
        val MONO_ENABLED = booleanPreferencesKey("mono_enabled")
        val NORMALIZATION_ENABLED = booleanPreferencesKey("normalization_enabled")
        val NORMALIZATION_LEVEL = stringPreferencesKey("normalization_level")
        val AUDIO_FOCUS_ENABLED = booleanPreferencesKey("audio_focus_enabled")
        val EQUALIZER_ENABLED = booleanPreferencesKey("equalizer_enabled")
        val EQUALIZER_BAND_LEVELS = stringPreferencesKey("equalizer_band_levels")
        val EQUALIZER_MODE = stringPreferencesKey("equalizer_mode")
        val EQUALIZER_PRESET = stringPreferencesKey("equalizer_preset")
        val EQUALIZER_BANDS_DB = stringPreferencesKey("equalizer_bands_db")
        val EQUALIZER_PREAMP_DB = floatPreferencesKey("equalizer_preamp_db")
        val EQUALIZER_LIMITER_ENABLED = booleanPreferencesKey("equalizer_limiter_enabled")
        val EQUALIZER_BALANCE = floatPreferencesKey("equalizer_balance")
        val EQUALIZER_TONE_X = intPreferencesKey("equalizer_tone_x")
        val EQUALIZER_TONE_Y = intPreferencesKey("equalizer_tone_y")
        val EQUALIZER_TONE_FOCUSED = booleanPreferencesKey("equalizer_tone_focused")
        val BASS_BOOST_STRENGTH = intPreferencesKey("bass_boost_strength")
        val VIRTUALIZER_STRENGTH = intPreferencesKey("virtualizer_strength")
        val CROSSFADE_ENABLED = booleanPreferencesKey("crossfade_enabled")
        val CROSSFADE_DURATION = intPreferencesKey("crossfade_duration")
        val AUTO_MIX_ENABLED = booleanPreferencesKey("auto_mix_enabled")
        val USE_ONNX_ANALYSIS = booleanPreferencesKey("use_onnx_analysis")
        val BLUETOOTH_AUTOPLAY_ENABLED = booleanPreferencesKey("bluetooth_autoplay_enabled")
        val BLUETOOTH_AUTOPLAY_DEVICES = stringSetPreferencesKey("bluetooth_autoplay_devices")
        
        // Safe Playback
        val SAFE_PLAYBACK_ENABLED = booleanPreferencesKey("safe_playback_enabled")
        val IGNORE_SPEAKER_EXPOSURE = booleanPreferencesKey("ignore_speaker_exposure")
        val USER_AGE = intPreferencesKey("user_age")
        val DAILY_EXPOSURE_MINUTES = intPreferencesKey("daily_exposure_minutes")
        val LAST_EXPOSURE_RESET_TIMESTAMP = longPreferencesKey("last_exposure_reset_timestamp")
        val INTELLIGENT_VOLUME_REDUCTION = booleanPreferencesKey("intelligent_volume_reduction")
        
        // Advanced Safe Playback
        val WEEKLY_EXPOSURE_MINUTES = stringPreferencesKey("weekly_exposure_minutes")
        val FORCED_REST_ENABLED = booleanPreferencesKey("forced_rest_enabled")
        val IS_RESTING = booleanPreferencesKey("is_resting")
        val REST_END_TIME = longPreferencesKey("rest_end_time")
        val DB_MONITORING_ENABLED = booleanPreferencesKey("db_monitoring_enabled")
        val SAFE_PLAYBACK_NOTIFICATIONS_ENABLED = booleanPreferencesKey("safe_playback_notifications_enabled")
        val OUTPUT_PCM_MODE = stringPreferencesKey("output_pcm_mode")
        val PREFER_USB_DAC = booleanPreferencesKey("prefer_usb_dac")
        val PURE_DIRECT_ENABLED = booleanPreferencesKey("pure_direct_enabled")
        val OUTPUT_BUFFER_PROFILE = stringPreferencesKey("output_buffer_profile")
        val PAUSE_ON_DISCONNECT = booleanPreferencesKey("pause_on_disconnect")
        val VOCAL_REMOVAL_ENABLED = booleanPreferencesKey("vocal_removal_enabled")
        val VOCAL_REMOVAL_MODEL = stringPreferencesKey("vocal_removal_model")
        val VOCAL_REMOVAL_QUALITY = stringPreferencesKey("vocal_removal_quality")
        val VOCAL_DEEP_CLEAN = booleanPreferencesKey("vocal_deep_clean")
        val VOCAL_PRESERVE_BASS_AIR = booleanPreferencesKey("vocal_preserve_bass_air")
        val MAX_PERFORMANCE_ENABLED = booleanPreferencesKey("max_performance_enabled")

        // Crossmix & Transport Fades
        val CROSSMIX_MODE = stringPreferencesKey("crossmix_mode")
        val CROSSMIX_PRESET = stringPreferencesKey("crossmix_preset")
        val CROSSMIX_STYLE = stringPreferencesKey("crossmix_style")
        val CROSSMIX_LENGTH = stringPreferencesKey("crossmix_length")
        val CROSSMIX_TIMING = stringPreferencesKey("crossmix_timing")
        val CROSSMIX_TEMPO_MATCH = stringPreferencesKey("crossmix_tempo_match")
        val CROSSMIX_ALWAYS_MIX = booleanPreferencesKey("crossmix_always_mix")
        val CROSSMIX_STUNTS = booleanPreferencesKey("crossmix_stunts")
        val CROSSMIX_DISABLE_FOR_GAPLESS = booleanPreferencesKey("crossmix_disable_for_gapless")
        val CROSSMIX_PRESERVE_INTROS = booleanPreferencesKey("crossmix_preserve_intros")
        val CROSSMIX_PROTECT_VOCALS = booleanPreferencesKey("crossmix_protect_vocals")
        val CROSSMIX_VOCAL_MODE = stringPreferencesKey("crossmix_vocal_mode")
        val CROSSMIX_LOUDNESS_MATCH = booleanPreferencesKey("crossmix_loudness_match")
        val CROSSMIX_HARMONIC_PRIORITY = booleanPreferencesKey("crossmix_harmonic_priority")
        val CROSSMIX_ANTI_REPEAT = booleanPreferencesKey("crossmix_anti_repeat")
        val CROSSMIX_PITCH_LOCK = booleanPreferencesKey("crossmix_pitch_lock")
        val CROSSMIX_ENABLED_STYLES = stringSetPreferencesKey("crossmix_enabled_styles")
        val CROSSMIX_FAVORITE_STYLES = stringSetPreferencesKey("crossmix_favorite_styles")
        val MANUAL_CROSSFADE_CURVE = stringPreferencesKey("manual_crossfade_curve")
        val TRANSPORT_FADE_ENABLED = booleanPreferencesKey("transport_fade_enabled")
        val TRANSPORT_FADE_SECONDS = floatPreferencesKey("transport_fade_seconds")
        val TRANSPORT_EFFECT = stringPreferencesKey("transport_effect")
        val BLEND_SKIPS = booleanPreferencesKey("blend_skips")
        val BLEND_AHEAD = booleanPreferencesKey("blend_ahead")
    }

    val audioSettingsFlow: StateFlow<AudioSettings> = context.audioDataStore.data.map { preferences ->
        val bandLevelsString = preferences[PreferencesKeys.EQUALIZER_BAND_LEVELS] ?: ""
        val bandLevelsMap = if (bandLevelsString.isBlank()) emptyMap() else {
            bandLevelsString.split(",").mapNotNull {
                val parts = it.split(":")
                if (parts.size == 2) {
                    val band = parts[0].toIntOrNull()
                    val level = parts[1].toIntOrNull()
                    if (band != null && level != null) band to level else null
                } else null
            }.toMap()
        }

        val bandsDbRaw = preferences[PreferencesKeys.EQUALIZER_BANDS_DB]
        val parsedBandsDb = if (bandsDbRaw != null) {
            val parts = bandsDbRaw.split(",")
            List(EqLayout.BAND_COUNT) { idx ->
                (parts.getOrNull(idx)?.toFloatOrNull() ?: 0f).coerceIn(-EqLayout.RANGE_DB, EqLayout.RANGE_DB)
            }
        } else if (bandLevelsMap.isNotEmpty()) {
            EqLayout.migrateLegacyBands(bandLevelsMap)
        } else {
            List(EqLayout.BAND_COUNT) { 0f }
        }
        val parsedPreset = preferences[PreferencesKeys.EQUALIZER_PRESET]
            ?: EqualizerPreset.matching(parsedBandsDb).name
        val parsedEqMode = runCatching {
            EqualizerMode.valueOf(preferences[PreferencesKeys.EQUALIZER_MODE] ?: EqualizerMode.GRAPHIC.name)
        }.getOrDefault(EqualizerMode.GRAPHIC)

        val weeklyStatsString = preferences[PreferencesKeys.WEEKLY_EXPOSURE_MINUTES] ?: ""
        val weeklyStatsMap = if (weeklyStatsString.isBlank()) emptyMap() else {
            weeklyStatsString.split(",").mapNotNull {
                val parts = it.split(":")
                if (parts.size == 2) {
                    val day = parts[0].toIntOrNull()
                    val mins = parts[1].toIntOrNull()
                    if (day != null && mins != null) day to mins else null
                } else null
            }.toMap()
        }

        AudioSettings(
            gaplessEnabled = preferences[PreferencesKeys.GAPLESS_ENABLED] ?: true,
            monoEnabled = preferences[PreferencesKeys.MONO_ENABLED] ?: false,
            normalizationEnabled = preferences[PreferencesKeys.NORMALIZATION_ENABLED] ?: true,
            normalizationLevel = runCatching {
                NormalizationLevel.valueOf(
                    preferences[PreferencesKeys.NORMALIZATION_LEVEL] ?: NormalizationLevel.NORMAL.name
                )
            }.getOrDefault(NormalizationLevel.NORMAL),
            audioFocusEnabled = preferences[PreferencesKeys.AUDIO_FOCUS_ENABLED] ?: true,
            equalizerEnabled = preferences[PreferencesKeys.EQUALIZER_ENABLED] ?: false,
            equalizerBandLevels = bandLevelsMap,
            equalizerMode = parsedEqMode,
            equalizerPreset = parsedPreset,
            equalizerBandsDb = parsedBandsDb,
            equalizerPreampDb = (preferences[PreferencesKeys.EQUALIZER_PREAMP_DB] ?: 0f)
                .coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB),
            equalizerLimiterEnabled = preferences[PreferencesKeys.EQUALIZER_LIMITER_ENABLED] ?: true,
            equalizerBalance = (preferences[PreferencesKeys.EQUALIZER_BALANCE] ?: 0f).coerceIn(-1f, 1f),
            equalizerToneX = (preferences[PreferencesKeys.EQUALIZER_TONE_X] ?: 0)
                .coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS),
            equalizerToneY = (preferences[PreferencesKeys.EQUALIZER_TONE_Y] ?: 0)
                .coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS),
            equalizerToneFocused = preferences[PreferencesKeys.EQUALIZER_TONE_FOCUSED] ?: false,
            bassBoostStrength = preferences[PreferencesKeys.BASS_BOOST_STRENGTH] ?: 0,
            virtualizerStrength = preferences[PreferencesKeys.VIRTUALIZER_STRENGTH] ?: 0,
            crossfadeEnabled = preferences[PreferencesKeys.CROSSFADE_ENABLED] ?: false,
            crossfadeDuration = preferences[PreferencesKeys.CROSSFADE_DURATION] ?: 5,
            autoMixEnabled = preferences[PreferencesKeys.AUTO_MIX_ENABLED] ?: false,
            useOnnxAnalysis = preferences[PreferencesKeys.USE_ONNX_ANALYSIS] ?: true,
            bluetoothAutoplayEnabled = preferences[PreferencesKeys.BLUETOOTH_AUTOPLAY_ENABLED] ?: false,
            bluetoothAutoplayDevices = preferences[PreferencesKeys.BLUETOOTH_AUTOPLAY_DEVICES] ?: emptySet(),
            
            // Safe Playback
            safePlaybackEnabled = preferences[PreferencesKeys.SAFE_PLAYBACK_ENABLED] ?: false,
            ignoreSpeakerExposure = preferences[PreferencesKeys.IGNORE_SPEAKER_EXPOSURE] ?: true,
            userAge = preferences[PreferencesKeys.USER_AGE] ?: 20,
            dailyExposureMinutes = preferences[PreferencesKeys.DAILY_EXPOSURE_MINUTES] ?: 0,
            lastExposureResetTimestamp = preferences[PreferencesKeys.LAST_EXPOSURE_RESET_TIMESTAMP] ?: 0L,
            intelligentVolumeReduction = preferences[PreferencesKeys.INTELLIGENT_VOLUME_REDUCTION] ?: true,
            
            // Advanced Safe Playback
            weeklyExposureMinutes = weeklyStatsMap,
            forcedRestEnabled = preferences[PreferencesKeys.FORCED_REST_ENABLED] ?: false,
            isResting = preferences[PreferencesKeys.IS_RESTING] ?: false,
            restEndTime = preferences[PreferencesKeys.REST_END_TIME] ?: 0L,
            dbMonitoringEnabled = preferences[PreferencesKeys.DB_MONITORING_ENABLED] ?: true,
            safePlaybackNotificationsEnabled = preferences[PreferencesKeys.SAFE_PLAYBACK_NOTIFICATIONS_ENABLED] ?: true,
            outputPcmMode = runCatching {
                OutputPcmMode.valueOf(
                    preferences[PreferencesKeys.OUTPUT_PCM_MODE] ?: OutputPcmMode.PCM_16.name
                )
            }.getOrDefault(OutputPcmMode.PCM_16),
            preferUsbDac = preferences[PreferencesKeys.PREFER_USB_DAC] ?: false,
            pureDirectEnabled = preferences[PreferencesKeys.PURE_DIRECT_ENABLED] ?: false,
            outputBufferProfile = runCatching {
                OutputBufferProfile.valueOf(
                    preferences[PreferencesKeys.OUTPUT_BUFFER_PROFILE] ?: OutputBufferProfile.BALANCED.name
                )
            }.getOrDefault(OutputBufferProfile.BALANCED),
            pauseOnDisconnect = preferences[PreferencesKeys.PAUSE_ON_DISCONNECT] ?: true,
            crossmixMode = runCatching {
                val raw = preferences[PreferencesKeys.CROSSMIX_MODE]
                if (raw != null) {
                    CrossmixMode.valueOf(raw)
                } else {
                    val autoMix = preferences[PreferencesKeys.AUTO_MIX_ENABLED] ?: false
                    val crossfade = preferences[PreferencesKeys.CROSSFADE_ENABLED] ?: false
                    when {
                        autoMix -> CrossmixMode.CROSSMIX
                        crossfade -> CrossmixMode.MANUAL
                        else -> CrossmixMode.OFF
                    }
                }
            }.getOrDefault(CrossmixMode.OFF),
            crossmixPreset = runCatching {
                CrossmixPreset.valueOf(
                    preferences[PreferencesKeys.CROSSMIX_PRESET] ?: CrossmixPreset.CLUB.name
                )
            }.getOrDefault(CrossmixPreset.CLUB),
            crossmixStyle = preferences[PreferencesKeys.CROSSMIX_STYLE] ?: "Automatic",
            crossmixLength = runCatching {
                CrossmixLength.valueOf(
                    preferences[PreferencesKeys.CROSSMIX_LENGTH] ?: CrossmixLength.MEDIUM.name
                )
            }.getOrDefault(CrossmixLength.MEDIUM),
            crossmixTiming = runCatching {
                CrossmixTiming.valueOf(
                    preferences[PreferencesKeys.CROSSMIX_TIMING] ?: CrossmixTiming.OUTRO.name
                )
            }.getOrDefault(CrossmixTiming.OUTRO),
            crossmixTempoMatch = runCatching {
                CrossmixTempoMatch.valueOf(
                    preferences[PreferencesKeys.CROSSMIX_TEMPO_MATCH] ?: CrossmixTempoMatch.GENTLE.name
                )
            }.getOrDefault(CrossmixTempoMatch.GENTLE),
            crossmixAlwaysMix = preferences[PreferencesKeys.CROSSMIX_ALWAYS_MIX] ?: false,
            crossmixStunts = preferences[PreferencesKeys.CROSSMIX_STUNTS] ?: true,
            crossmixDisableForGapless = preferences[PreferencesKeys.CROSSMIX_DISABLE_FOR_GAPLESS] ?: false,
            crossmixPreserveIntros = preferences[PreferencesKeys.CROSSMIX_PRESERVE_INTROS] ?: true,
            crossmixProtectVocals = preferences[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] ?: true,
            crossmixVocalMode = runCatching {
                val raw = preferences[PreferencesKeys.CROSSMIX_VOCAL_MODE]
                if (raw != null) VocalProtectionMode.valueOf(raw)
                else if (preferences[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] == false) VocalProtectionMode.OFF
                else VocalProtectionMode.MID_SIDE_POCKET
            }.getOrDefault(VocalProtectionMode.MID_SIDE_POCKET),
            crossmixLoudnessMatch = preferences[PreferencesKeys.CROSSMIX_LOUDNESS_MATCH] ?: true,
            crossmixHarmonicPriority = preferences[PreferencesKeys.CROSSMIX_HARMONIC_PRIORITY] ?: true,
            crossmixAntiRepeat = preferences[PreferencesKeys.CROSSMIX_ANTI_REPEAT] ?: true,
            crossmixPitchLock = preferences[PreferencesKeys.CROSSMIX_PITCH_LOCK] ?: true,
            crossmixEnabledStyles = preferences[PreferencesKeys.CROSSMIX_ENABLED_STYLES] ?: emptySet(),
            crossmixFavoriteStyles = preferences[PreferencesKeys.CROSSMIX_FAVORITE_STYLES] ?: emptySet(),
            manualCrossfadeCurve = runCatching {
                CrossmixCurve.valueOf(
                    preferences[PreferencesKeys.MANUAL_CROSSFADE_CURVE] ?: CrossmixCurve.EQUAL_POWER.name
                )
            }.getOrDefault(CrossmixCurve.EQUAL_POWER),
            transportFadeEnabled = preferences[PreferencesKeys.TRANSPORT_FADE_ENABLED] ?: false,
            transportFadeSeconds = (preferences[PreferencesKeys.TRANSPORT_FADE_SECONDS] ?: 0.8f).coerceIn(0.2f, 3.0f),
            transportEffect = runCatching {
                TransportEffect.valueOf(
                    preferences[PreferencesKeys.TRANSPORT_EFFECT] ?: TransportEffect.OFF.name
                )
            }.getOrDefault(TransportEffect.OFF),
            blendSkips = preferences[PreferencesKeys.BLEND_SKIPS] ?: false,
            blendAhead = preferences[PreferencesKeys.BLEND_AHEAD] ?: false,
            vocalRemovalEnabled = preferences[PreferencesKeys.VOCAL_REMOVAL_ENABLED] ?: false,
            vocalRemovalModel = VocalModelId.fromStored(preferences[PreferencesKeys.VOCAL_REMOVAL_MODEL]),
            vocalRemovalQuality = VocalQualityMode.fromStored(preferences[PreferencesKeys.VOCAL_REMOVAL_QUALITY]),
            vocalDeepCleanEnabled = preferences[PreferencesKeys.VOCAL_DEEP_CLEAN] ?: false,
            vocalPreserveBassAir = preferences[PreferencesKeys.VOCAL_PRESERVE_BASS_AIR] ?: true,
            maxPerformanceEnabled = preferences[PreferencesKeys.MAX_PERFORMANCE_ENABLED] ?: false,
        )
    }
        .distinctUntilChanged()
        .stateIn(repoScope, SharingStarted.Eagerly, AudioSettings())

    suspend fun updateGaplessEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.GAPLESS_ENABLED] = enabled
        }
    }

    suspend fun updateMonoEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.MONO_ENABLED] = enabled
        }
    }

    suspend fun updateNormalizationEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.NORMALIZATION_ENABLED] = enabled
        }
    }

    suspend fun updateNormalizationLevel(level: NormalizationLevel) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.NORMALIZATION_LEVEL] = level.name
        }
    }

    suspend fun updateAudioFocusEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.AUDIO_FOCUS_ENABLED] = enabled
        }
    }

    suspend fun updateEqualizerEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_ENABLED] = enabled
        }
    }

    suspend fun updateEqualizerMode(mode: EqualizerMode) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_MODE] = mode.name
        }
    }

    suspend fun updateEqualizerPresetAndBands(preset: EqualizerPreset, bandsDb: List<Float>) {
        val serialized = formatBandsDb(bandsDb)
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_PRESET] = preset.name
            preferences[PreferencesKeys.EQUALIZER_BANDS_DB] = serialized
        }
    }

    suspend fun updateEqualizerBands(bandsDb: List<Float>) {
        val normalized = List(EqLayout.BAND_COUNT) { idx ->
            bandsDb.getOrElse(idx) { 0f }.coerceIn(-EqLayout.RANGE_DB, EqLayout.RANGE_DB)
        }
        val matched = EqualizerPreset.matching(normalized)
        val serialized = formatBandsDb(normalized)
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_BANDS_DB] = serialized
            preferences[PreferencesKeys.EQUALIZER_PRESET] = matched.name
        }
    }

    suspend fun updateEqualizerPreamp(preampDb: Float) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_PREAMP_DB] =
                preampDb.coerceIn(-EqLayout.PREAMP_RANGE_DB, EqLayout.PREAMP_RANGE_DB)
        }
    }

    suspend fun updateEqualizerLimiter(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_LIMITER_ENABLED] = enabled
        }
    }

    suspend fun updateEqualizerBalance(balance: Float) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_BALANCE] = balance.coerceIn(-1f, 1f)
        }
    }

    suspend fun updateEqualizerTone(x: Int, y: Int) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_TONE_X] = x.coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
            preferences[PreferencesKeys.EQUALIZER_TONE_Y] = y.coerceIn(-EqLayout.TONE_STEPS, EqLayout.TONE_STEPS)
        }
    }

    suspend fun updateEqualizerToneFocused(focused: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_TONE_FOCUSED] = focused
        }
    }

    private fun formatBandsDb(bandsDb: List<Float>): String =
        (0 until EqLayout.BAND_COUNT).joinToString(",") { idx ->
            String.format(Locale.US, "%.2f", bandsDb.getOrElse(idx) { 0f }.coerceIn(-EqLayout.RANGE_DB, EqLayout.RANGE_DB))
        }

    suspend fun updateBandLevel(bandIndex: Int, level: Int) {
        context.audioDataStore.edit { preferences ->
            val bandLevelsString = preferences[PreferencesKeys.EQUALIZER_BAND_LEVELS] ?: ""
            val currentMap = if (bandLevelsString.isBlank()) mutableMapOf() else {
                bandLevelsString.split(",").mapNotNull {
                    val parts = it.split(":")
                    if (parts.size == 2) {
                        val band = parts[0].toIntOrNull()
                        val lvl = parts[1].toIntOrNull()
                        if (band != null && lvl != null) band to lvl else null
                    } else null
                }.toMap().toMutableMap()
            }
            currentMap[bandIndex] = level
            val serialized = currentMap.map { "${it.key}:${it.value}" }.joinToString(",")
            preferences[PreferencesKeys.EQUALIZER_BAND_LEVELS] = serialized
        }
    }

    suspend fun updateBassBoostStrength(strength: Int) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.BASS_BOOST_STRENGTH] = strength
        }
    }

    suspend fun updateVirtualizerStrength(strength: Int) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.VIRTUALIZER_STRENGTH] = strength
        }
    }

    suspend fun updateCrossfadeEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSFADE_ENABLED] = enabled
            if (enabled) {
                preferences[PreferencesKeys.AUTO_MIX_ENABLED] = false
                preferences[PreferencesKeys.CROSSMIX_MODE] = CrossmixMode.MANUAL.name
            } else if (preferences[PreferencesKeys.CROSSMIX_MODE] == CrossmixMode.MANUAL.name) {
                preferences[PreferencesKeys.CROSSMIX_MODE] = CrossmixMode.OFF.name
            }
        }
    }

    suspend fun updateCrossfadeDuration(seconds: Int) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSFADE_DURATION] = seconds
        }
    }

    suspend fun updateAutoMixEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_MIX_ENABLED] = enabled
            if (enabled) {
                preferences[PreferencesKeys.CROSSFADE_ENABLED] = false
                preferences[PreferencesKeys.CROSSMIX_MODE] = CrossmixMode.CROSSMIX.name
            } else {
                val crossfade = preferences[PreferencesKeys.CROSSFADE_ENABLED] ?: false
                preferences[PreferencesKeys.CROSSMIX_MODE] = if (crossfade) CrossmixMode.MANUAL.name else CrossmixMode.OFF.name
            }
        }
    }

    suspend fun updateCrossmixMode(mode: CrossmixMode) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSMIX_MODE] = mode.name
            when (mode) {
                CrossmixMode.OFF -> {
                    preferences[PreferencesKeys.AUTO_MIX_ENABLED] = false
                    preferences[PreferencesKeys.CROSSFADE_ENABLED] = false
                }
                CrossmixMode.AUTO -> {
                    preferences[PreferencesKeys.AUTO_MIX_ENABLED] = true
                    preferences[PreferencesKeys.CROSSFADE_ENABLED] = false
                }
                CrossmixMode.MANUAL -> {
                    preferences[PreferencesKeys.AUTO_MIX_ENABLED] = false
                    preferences[PreferencesKeys.CROSSFADE_ENABLED] = true
                }
                CrossmixMode.CROSSMIX -> {
                    preferences[PreferencesKeys.AUTO_MIX_ENABLED] = true
                    preferences[PreferencesKeys.CROSSFADE_ENABLED] = false
                }
            }
        }
    }

    suspend fun applyCrossmixPreset(preset: CrossmixPreset) {
        context.audioDataStore.edit { p ->
            p[PreferencesKeys.CROSSMIX_PRESET] = preset.name
            when (preset) {
                CrossmixPreset.PURIST -> {
                    p[PreferencesKeys.CROSSMIX_STYLE] = "Automatic"
                    p[PreferencesKeys.CROSSMIX_LENGTH] = CrossmixLength.SHORT.name
                    p[PreferencesKeys.CROSSMIX_TEMPO_MATCH] = CrossmixTempoMatch.OFF.name
                    p[PreferencesKeys.CROSSMIX_ALWAYS_MIX] = false
                    p[PreferencesKeys.CROSSMIX_STUNTS] = false
                    p[PreferencesKeys.CROSSMIX_DISABLE_FOR_GAPLESS] = true
                    p[PreferencesKeys.CROSSMIX_PRESERVE_INTROS] = true
                    p[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] = true
                    p[PreferencesKeys.CROSSMIX_VOCAL_MODE] = VocalProtectionMode.MID_SIDE_POCKET.name
                    p[PreferencesKeys.CROSSMIX_LOUDNESS_MATCH] = true
                    p[PreferencesKeys.CROSSMIX_HARMONIC_PRIORITY] = true
                    p[PreferencesKeys.CROSSMIX_ANTI_REPEAT] = true
                    p[PreferencesKeys.CROSSMIX_PITCH_LOCK] = true
                }
                CrossmixPreset.CLUB -> {
                    p[PreferencesKeys.CROSSMIX_STYLE] = "Automatic"
                    p[PreferencesKeys.CROSSMIX_LENGTH] = CrossmixLength.MEDIUM.name
                    p[PreferencesKeys.CROSSMIX_TEMPO_MATCH] = CrossmixTempoMatch.FULL.name
                    p[PreferencesKeys.CROSSMIX_ALWAYS_MIX] = true
                    p[PreferencesKeys.CROSSMIX_STUNTS] = true
                    p[PreferencesKeys.CROSSMIX_DISABLE_FOR_GAPLESS] = true
                    p[PreferencesKeys.CROSSMIX_PRESERVE_INTROS] = true
                    p[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] = true
                    p[PreferencesKeys.CROSSMIX_VOCAL_MODE] = VocalProtectionMode.MID_SIDE_POCKET.name
                    p[PreferencesKeys.CROSSMIX_LOUDNESS_MATCH] = true
                    p[PreferencesKeys.CROSSMIX_HARMONIC_PRIORITY] = true
                    p[PreferencesKeys.CROSSMIX_ANTI_REPEAT] = true
                    p[PreferencesKeys.CROSSMIX_PITCH_LOCK] = true
                }
                CrossmixPreset.FESTIVAL -> {
                    p[PreferencesKeys.CROSSMIX_STYLE] = "Automatic"
                    p[PreferencesKeys.CROSSMIX_LENGTH] = CrossmixLength.MEDIUM.name
                    p[PreferencesKeys.CROSSMIX_TEMPO_MATCH] = CrossmixTempoMatch.BRIDGE.name
                    p[PreferencesKeys.CROSSMIX_ALWAYS_MIX] = false
                    p[PreferencesKeys.CROSSMIX_STUNTS] = true
                    p[PreferencesKeys.CROSSMIX_DISABLE_FOR_GAPLESS] = false
                    p[PreferencesKeys.CROSSMIX_PRESERVE_INTROS] = false
                    p[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] = true
                    p[PreferencesKeys.CROSSMIX_VOCAL_MODE] = VocalProtectionMode.MID_SIDE_POCKET.name
                    p[PreferencesKeys.CROSSMIX_LOUDNESS_MATCH] = true
                    p[PreferencesKeys.CROSSMIX_HARMONIC_PRIORITY] = true
                    p[PreferencesKeys.CROSSMIX_ANTI_REPEAT] = true
                    p[PreferencesKeys.CROSSMIX_PITCH_LOCK] = true
                }
                CrossmixPreset.CHILL -> {
                    p[PreferencesKeys.CROSSMIX_STYLE] = "Automatic"
                    p[PreferencesKeys.CROSSMIX_LENGTH] = CrossmixLength.LONG.name
                    p[PreferencesKeys.CROSSMIX_TEMPO_MATCH] = CrossmixTempoMatch.GENTLE.name
                    p[PreferencesKeys.CROSSMIX_ALWAYS_MIX] = true
                    p[PreferencesKeys.CROSSMIX_STUNTS] = false
                    p[PreferencesKeys.CROSSMIX_DISABLE_FOR_GAPLESS] = true
                    p[PreferencesKeys.CROSSMIX_PRESERVE_INTROS] = true
                    p[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] = true
                    p[PreferencesKeys.CROSSMIX_VOCAL_MODE] = VocalProtectionMode.MID_SIDE_POCKET.name
                    p[PreferencesKeys.CROSSMIX_LOUDNESS_MATCH] = true
                    p[PreferencesKeys.CROSSMIX_HARMONIC_PRIORITY] = true
                    p[PreferencesKeys.CROSSMIX_ANTI_REPEAT] = true
                    p[PreferencesKeys.CROSSMIX_PITCH_LOCK] = true
                }
                CrossmixPreset.CUSTOM -> Unit
            }
        }
    }

    suspend fun updateCrossmixStyle(style: String) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSMIX_STYLE] = style
            if (style != "Automatic") preferences[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixLength(length: CrossmixLength) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSMIX_LENGTH] = length.name
            preferences[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixTempoMatch(tempoMatch: CrossmixTempoMatch) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSMIX_TEMPO_MATCH] = tempoMatch.name
            preferences[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixAlwaysMix(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSMIX_ALWAYS_MIX] = enabled
            preferences[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixStunts(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSMIX_STUNTS] = enabled
            preferences[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixDisableForGapless(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.CROSSMIX_DISABLE_FOR_GAPLESS] = enabled
        }
    }

    suspend fun updateCrossmixPreserveIntros(enabled: Boolean) {
        context.audioDataStore.edit {
            it[PreferencesKeys.CROSSMIX_PRESERVE_INTROS] = enabled
            it[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixProtectVocals(enabled: Boolean) {
        context.audioDataStore.edit {
            it[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] = enabled
            it[PreferencesKeys.CROSSMIX_VOCAL_MODE] =
                if (enabled) VocalProtectionMode.MID_SIDE_POCKET.name else VocalProtectionMode.OFF.name
            it[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixVocalMode(mode: VocalProtectionMode) {
        context.audioDataStore.edit {
            it[PreferencesKeys.CROSSMIX_VOCAL_MODE] = mode.name
            it[PreferencesKeys.CROSSMIX_PROTECT_VOCALS] = mode != VocalProtectionMode.OFF
            it[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixTiming(timing: CrossmixTiming) {
        context.audioDataStore.edit { it[PreferencesKeys.CROSSMIX_TIMING] = timing.name }
    }

    suspend fun updateCrossmixLoudnessMatch(enabled: Boolean) {
        context.audioDataStore.edit { it[PreferencesKeys.CROSSMIX_LOUDNESS_MATCH] = enabled }
    }

    suspend fun updateCrossmixHarmonicPriority(enabled: Boolean) {
        context.audioDataStore.edit { it[PreferencesKeys.CROSSMIX_HARMONIC_PRIORITY] = enabled }
    }

    suspend fun updateCrossmixAntiRepeat(enabled: Boolean) {
        context.audioDataStore.edit { it[PreferencesKeys.CROSSMIX_ANTI_REPEAT] = enabled }
    }

    suspend fun updateCrossmixPitchLock(enabled: Boolean) {
        context.audioDataStore.edit { it[PreferencesKeys.CROSSMIX_PITCH_LOCK] = enabled }
    }

    suspend fun updateCrossmixEnabledStyles(styles: Set<String>) {
        context.audioDataStore.edit {
            it[PreferencesKeys.CROSSMIX_ENABLED_STYLES] = styles
            it[PreferencesKeys.CROSSMIX_PRESET] = CrossmixPreset.CUSTOM.name
        }
    }

    suspend fun updateCrossmixFavoriteStyles(styles: Set<String>) {
        context.audioDataStore.edit { it[PreferencesKeys.CROSSMIX_FAVORITE_STYLES] = styles }
    }

    suspend fun updateManualCrossfadeCurve(curve: CrossmixCurve) {
        context.audioDataStore.edit { it[PreferencesKeys.MANUAL_CROSSFADE_CURVE] = curve.name }
    }

    suspend fun updateTransportFadeEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.TRANSPORT_FADE_ENABLED] = enabled
        }
    }

    suspend fun updateTransportFadeSeconds(seconds: Float) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.TRANSPORT_FADE_SECONDS] = seconds.coerceIn(0.2f, 3.0f)
        }
    }

    suspend fun updateTransportEffect(effect: TransportEffect) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.TRANSPORT_EFFECT] = effect.name
        }
    }

    suspend fun updateBlendSkips(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.BLEND_SKIPS] = enabled
        }
    }

    suspend fun updateBlendAhead(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.BLEND_AHEAD] = enabled
        }
    }

    suspend fun updateUseOnnxAnalysis(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.USE_ONNX_ANALYSIS] = enabled
        }
    }

    suspend fun updateBluetoothAutoplayEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.BLUETOOTH_AUTOPLAY_ENABLED] = enabled
        }
    }

    suspend fun updateBluetoothAutoplayDevices(devices: Set<String>) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.BLUETOOTH_AUTOPLAY_DEVICES] = devices
        }
    }

    suspend fun updateSafePlaybackEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.SAFE_PLAYBACK_ENABLED] = enabled
        }
    }

    suspend fun updateIgnoreSpeakerExposure(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.IGNORE_SPEAKER_EXPOSURE] = enabled
        }
    }

    suspend fun updateUserAge(age: Int) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.USER_AGE] = age
        }
    }

    suspend fun updateDailyExposureMinutes(minutes: Int) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.DAILY_EXPOSURE_MINUTES] = minutes
            preferences[PreferencesKeys.LAST_EXPOSURE_RESET_TIMESTAMP] = System.currentTimeMillis()
        }
    }

    suspend fun updateIntelligentVolumeReduction(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.INTELLIGENT_VOLUME_REDUCTION] = enabled
        }
    }

    suspend fun updateWeeklyExposure(dayOfWeek: Int, minutes: Int) {
        context.audioDataStore.edit { preferences ->
            val currentStatsString = preferences[PreferencesKeys.WEEKLY_EXPOSURE_MINUTES] ?: ""
            val currentMap = if (currentStatsString.isBlank()) mutableMapOf() else {
                currentStatsString.split(",").mapNotNull {
                    val parts = it.split(":")
                    if (parts.size == 2) {
                        val day = parts[0].toIntOrNull()
                        val mins = parts[1].toIntOrNull()
                        if (day != null && mins != null) day to mins else null
                    } else null
                }.toMap().toMutableMap()
            }
            currentMap[dayOfWeek] = minutes
            val serialized = currentMap.map { "${it.key}:${it.value}" }.joinToString(",")
            preferences[PreferencesKeys.WEEKLY_EXPOSURE_MINUTES] = serialized
        }
    }

    suspend fun updateForcedRestEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.FORCED_REST_ENABLED] = enabled
        }
    }

    suspend fun updateIsResting(resting: Boolean, endTime: Long = 0L) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.IS_RESTING] = resting
            preferences[PreferencesKeys.REST_END_TIME] = endTime
        }
    }

    suspend fun updateDbMonitoringEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.DB_MONITORING_ENABLED] = enabled
        }
    }

    suspend fun updateSafePlaybackNotificationsEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.SAFE_PLAYBACK_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun updateOutputPcmMode(mode: OutputPcmMode) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.OUTPUT_PCM_MODE] = mode.name
        }
    }

    suspend fun updatePreferUsbDac(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.PREFER_USB_DAC] = enabled
        }
    }

    suspend fun updatePureDirectEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.PURE_DIRECT_ENABLED] = enabled
        }
    }

    suspend fun updateOutputBufferProfile(profile: OutputBufferProfile) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.OUTPUT_BUFFER_PROFILE] = profile.name
        }
    }

    suspend fun updatePauseOnDisconnect(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.PAUSE_ON_DISCONNECT] = enabled
        }
    }

    suspend fun updateVocalRemovalEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.VOCAL_REMOVAL_ENABLED] = enabled
        }
    }

    suspend fun updateVocalRemovalModel(model: VocalModelId) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.VOCAL_REMOVAL_MODEL] = model.name
        }
    }

    suspend fun updateVocalRemovalQuality(quality: VocalQualityMode) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.VOCAL_REMOVAL_QUALITY] = quality.name
        }
    }

    suspend fun updateVocalDeepCleanEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.VOCAL_DEEP_CLEAN] = enabled
        }
    }

    suspend fun updateVocalPreserveBassAir(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.VOCAL_PRESERVE_BASS_AIR] = enabled
        }
    }

    suspend fun updateMaxPerformanceEnabled(enabled: Boolean) {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.MAX_PERFORMANCE_ENABLED] = enabled
        }
    }

    suspend fun resetEqualizer() {
        context.audioDataStore.edit { preferences ->
            preferences[PreferencesKeys.EQUALIZER_BAND_LEVELS] = ""
            preferences[PreferencesKeys.EQUALIZER_PRESET] = EqualizerPreset.FLAT.name
            preferences[PreferencesKeys.EQUALIZER_BANDS_DB] = formatBandsDb(EqualizerPreset.FLAT.bands)
            preferences[PreferencesKeys.EQUALIZER_PREAMP_DB] = 0f
            preferences[PreferencesKeys.EQUALIZER_LIMITER_ENABLED] = true
            preferences[PreferencesKeys.EQUALIZER_BALANCE] = 0f
            preferences[PreferencesKeys.EQUALIZER_TONE_X] = 0
            preferences[PreferencesKeys.EQUALIZER_TONE_Y] = 0
            preferences[PreferencesKeys.EQUALIZER_TONE_FOCUSED] = false
            preferences[PreferencesKeys.BASS_BOOST_STRENGTH] = 0
            preferences[PreferencesKeys.VIRTUALIZER_STRENGTH] = 0
        }
    }
}
