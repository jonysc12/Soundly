package com.soundly.data.repository

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.soundly.R
import com.soundly.ai.AiDiscoveryBalance
import com.soundly.ai.SoundlyAiSettings
import com.soundly.cloud.YouTubeProfile
import com.soundly.player.lyrics.LyricsSource
import com.soundly.ui.theme.VisualEffectsState
import com.soundly.ui.theme.VisualEffectsSyncStore
import com.soundly.ui.theme.VisualGraphicsTier
import com.soundly.ui.theme.VisualRenderMode
import com.soundly.ui.theme.VisualTopBarStyle
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.soundly.data.network.runSuspendCatching
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

internal val Context.userDataStore by preferencesDataStore(name = "user_settings")

/**
 * Versión del orden de secciones del Home.
 */
private const val CURRENT_HOME_SECTIONS_ORDER_VERSION = 3

enum class ThemeMode {
    SYSTEM, DARK, LIGHT
}

enum class FontMode {
    SOUNDLY, NUNITO, SYSTEM, CUSTOM
}

enum class PlayerExpansionMode {
    EXPANSION, ELEVATION
}

enum class PlayerType {
    CLASSIC, MODERN, VINYL
}

enum class AnimationSpeed(val label: String, val duration: Int) {
    NORMAL("Normal", 1100),
    SLOW("Lenta", 2200)
}

enum class MiniPlayerStyle(val label: String) {
    SOLID("Sólido"),
    TINTED("Tintado"),
    BLUR("Blur")
}

enum class NavBarStyle {
    DEFAULT,
    MOCHI
}

enum class ProgressBarType(val label: String) {
    DEFAULT("Material 3 (Sin opciones)"),
    WAVE("Wave"),
    PLANE("Plane")
}

enum class MiniProgressBarType(val label: String) {
    WAVE("Wave (Predeterminado)"),
    PLANE("Plane"),
    NONE("Nulo")
}

enum class MiniProgressBarThickness(val label: String, val value: Float) {
    NORMAL("Normal", 2.5f),
    MEDIANO("Mediano", 4.5f),
    GORDO("Gordo", 7f)
}

enum class AppMode {
    UNDEFINED, OFFLINE, ONLINE
}

enum class LyricsStyle(val label: String) {
    STANDARD("Lista"),
    MOCHI_WRITING("Escritura"),
    CONSTELLATION("Constelación")
}

enum class ArtworkShape(val label: String) {
    DEFAULT("Predeterminado"),
    CIRCLE("Circle"),
    SQUARE("Square"),
    ARCH("Arch"),
    PILL("Pill"),
    ARROW("Arrow"),
    PENTAGON("Pentagon"),
    COOKIE_4("4-sided cookie"),
    COOKIE_6("6-sided cookie"),
    COOKIE_7("7-sided cookie"),
    CLOVER_4("4-leaf clover")
}

enum class HomeSectionStyle(val storageValue: String, @StringRes val labelRes: Int) {
    DEFAULT("default", R.string.home_style_default),
    CARDS("cards", R.string.home_style_cards),
    LIST("list", R.string.home_style_list),
    COMPACT("compact", R.string.home_style_compact),
    CAROUSEL("carousel", R.string.home_style_carousel),
    GRID("grid", R.string.home_style_grid);

    companion object {
        fun fromStorage(value: String?): HomeSectionStyle =
            entries.firstOrNull { it.storageValue == value } ?: DEFAULT
    }
}

enum class HomeSectionType(
    @StringRes val titleRes: Int,
    val supportsLocal: Boolean,
    val supportsCloud: Boolean,
    val supportedStyles: List<HomeSectionStyle>
) {
    USER_PLAYLISTS(
        titleRes = R.string.home_section_user_playlists,
        supportsLocal = true,
        supportsCloud = true,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.GRID, HomeSectionStyle.COMPACT, HomeSectionStyle.LIST)
    ),
    /**
     * "Recientes": en modo local conserva el formato clásico lista/cuadrícula como
     * predeterminado; en Cloud estrena tarjetas Bento Showcase con conmutador y estilos.
     */
    RECENTS(
        titleRes = R.string.home_section_recents,
        supportsLocal = true,
        supportsCloud = true,
        supportedStyles = listOf(
            HomeSectionStyle.DEFAULT,
            HomeSectionStyle.CARDS,
            HomeSectionStyle.LIST,
            HomeSectionStyle.COMPACT,
            HomeSectionStyle.CAROUSEL,
            HomeSectionStyle.GRID
        )
    ),
    TOP_PICKS(
        titleRes = R.string.home_section_top_picks,
        supportsLocal = false,
        supportsCloud = true,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.CAROUSEL, HomeSectionStyle.LIST)
    ),
    DISCOVER_ALBUMS(
        titleRes = R.string.home_section_discover_albums,
        supportsLocal = true,
        supportsCloud = false,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.CARDS, HomeSectionStyle.CAROUSEL, HomeSectionStyle.GRID)
    ),
    RECENTLY_PLAYED(
        titleRes = R.string.home_section_recently_played,
        supportsLocal = true,
        supportsCloud = false,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.LIST, HomeSectionStyle.COMPACT, HomeSectionStyle.CAROUSEL, HomeSectionStyle.CARDS)
    ),
    MONTHLY_RECAP(
        titleRes = R.string.home_section_monthly_recap,
        supportsLocal = true,
        supportsCloud = false,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.COMPACT, HomeSectionStyle.CARDS)
    ),
    TOP_ARTISTS(
        titleRes = R.string.home_section_top_artists,
        supportsLocal = true,
        supportsCloud = false,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.CAROUSEL, HomeSectionStyle.COMPACT, HomeSectionStyle.GRID)
    ),
    RECENTLY_ADDED(
        titleRes = R.string.home_section_recently_added,
        supportsLocal = true,
        supportsCloud = false,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.LIST, HomeSectionStyle.COMPACT, HomeSectionStyle.CAROUSEL, HomeSectionStyle.CARDS)
    ),
    RECOMMENDED(
        titleRes = R.string.home_section_recommended,
        supportsLocal = true,
        supportsCloud = false,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.LIST, HomeSectionStyle.COMPACT, HomeSectionStyle.CAROUSEL, HomeSectionStyle.CARDS)
    ),
    CLOUD_RECOMMENDATIONS(
        titleRes = R.string.home_section_cloud_recommendations,
        supportsLocal = false,
        supportsCloud = true,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.CARDS, HomeSectionStyle.CAROUSEL, HomeSectionStyle.LIST, HomeSectionStyle.GRID)
    ),
    EXPLORE(
        titleRes = R.string.home_section_explore,
        supportsLocal = false,
        supportsCloud = true,
        supportedStyles = listOf(HomeSectionStyle.DEFAULT, HomeSectionStyle.GRID, HomeSectionStyle.LIST, HomeSectionStyle.COMPACT)
    );
}

/**
 * Modo de vista de la sección "Recientes" del Home, persistido entre sesiones
 * igual que en BitChord: columnas de filas compactas o tarjetas grandes.
 */
enum class HomeRecentsLayout(val storageValue: String, @StringRes val labelRes: Int) {
    LIST("list", R.string.layout_list),
    GRID("grid", R.string.layout_grid);

    companion object {
        fun fromStorage(value: String?): HomeRecentsLayout =
            entries.firstOrNull { it.storageValue == value } ?: LIST
    }
}

@Immutable
data class AppThemeState(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorsEnabled: Boolean = false,
    val m3SeedColor: Int = 0,
    val m3PaletteStyle: String = "TonalSpot",
    val vividColors: Boolean = true,
    val fontMode: FontMode = FontMode.SOUNDLY,
    val customFontVersion: Long = 0L,
    val visualEffects: VisualEffectsState = VisualEffectsState(),
)

@Singleton
class UserSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val THEME_SYNC_PREFS_NAME = "soundly_theme_sync_cache"
        const val SYNC_KEY_THEME_MODE = "theme_mode"
        const val SYNC_KEY_DYNAMIC_COLORS = "dynamic_colors_enabled"
        const val SYNC_KEY_M3_SEED_COLOR = "m3_seed_color"
        const val SYNC_KEY_M3_PALETTE_STYLE = "m3_palette_style"
        const val SYNC_KEY_VIVID_COLORS = "vivid_colors"
        const val SYNC_KEY_FONT_MODE = "font_mode"
        const val SYNC_KEY_CUSTOM_FONT_VERSION = "custom_font_version"
        private const val SYNC_KEY_INITIALIZED = "sync_initialized_v1"
    }

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sensitiveMigrationMutex = Mutex()
    private val themeMutex = Mutex()
    @Volatile
    private var themeStateMutatedByUser = false
    private val themeSyncPrefs = context.getSharedPreferences(THEME_SYNC_PREFS_NAME, Context.MODE_PRIVATE)
    private val _themeState = MutableStateFlow(readThemeStateFromSyncPrefs())
    val themeState: StateFlow<AppThemeState> = _themeState.asStateFlow()
    private val userPreferencesFlow = context.userDataStore.data
        .shareIn(repoScope, SharingStarted.Eagerly, replay = 1)

    private fun <T> Flow<T>.eagerState(initial: T): StateFlow<T> =
        distinctUntilChanged().stateIn(repoScope, SharingStarted.Eagerly, initial)

    private inline fun <T> prefState(
        initial: T,
        crossinline mapper: (Preferences) -> T,
    ): StateFlow<T> = userPreferencesFlow
        .map { mapper(it) }
        .distinctUntilChanged()
        .stateIn(repoScope, SharingStarted.Eagerly, initial)

    init {
        reconcileThemeSyncCacheFromDataStore()
        migrateLegacySensitivePreferences()
    }

    private fun readThemeStateFromSyncPrefs(): AppThemeState {
        val themeName = themeSyncPrefs.getString(SYNC_KEY_THEME_MODE, ThemeMode.SYSTEM.name)
            ?: ThemeMode.SYSTEM.name
        val themeMode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.SYSTEM)
        val fontName = themeSyncPrefs.getString(SYNC_KEY_FONT_MODE, FontMode.SOUNDLY.name)
            ?: FontMode.SOUNDLY.name
        val fontMode = runCatching { FontMode.valueOf(fontName) }.getOrDefault(FontMode.SOUNDLY)
        val customFontVersion = themeSyncPrefs.getLong(SYNC_KEY_CUSTOM_FONT_VERSION, 0L)
        return AppThemeState(
            themeMode = themeMode,
            dynamicColorsEnabled = themeSyncPrefs.getBoolean(SYNC_KEY_DYNAMIC_COLORS, false),
            m3SeedColor = themeSyncPrefs.getInt(SYNC_KEY_M3_SEED_COLOR, 0),
            m3PaletteStyle = themeSyncPrefs.getString(SYNC_KEY_M3_PALETTE_STYLE, "TonalSpot")
                ?: "TonalSpot",
            vividColors = themeSyncPrefs.getBoolean(SYNC_KEY_VIVID_COLORS, true),
            fontMode = fontMode,
            customFontVersion = customFontVersion,
            visualEffects = VisualEffectsSyncStore.read(themeSyncPrefs),
        )
    }

    private fun writeThemeStateToSyncPrefs(state: AppThemeState) {
        themeSyncPrefs.edit()
            .putBoolean(SYNC_KEY_INITIALIZED, true)
            .putString(SYNC_KEY_THEME_MODE, state.themeMode.name)
            .putBoolean(SYNC_KEY_DYNAMIC_COLORS, state.dynamicColorsEnabled)
            .putInt(SYNC_KEY_M3_SEED_COLOR, state.m3SeedColor)
            .putString(SYNC_KEY_M3_PALETTE_STYLE, state.m3PaletteStyle)
            .putBoolean(SYNC_KEY_VIVID_COLORS, state.vividColors)
            .putString(SYNC_KEY_FONT_MODE, state.fontMode.name)
            .putLong(SYNC_KEY_CUSTOM_FONT_VERSION, state.customFontVersion)
            .apply()
        VisualEffectsSyncStore.write(themeSyncPrefs, state.visualEffects)
    }

    private fun resolveVisualEffectsFromDataStore(prefs: Preferences): VisualEffectsState {
        val explicitRender = prefs[PreferencesKeys.VISUAL_RENDER_MODE]
            ?.let { raw -> runCatching { VisualRenderMode.valueOf(raw) }.getOrNull() }
        val migratedRender = explicitRender ?: when {
            prefs[PreferencesKeys.MOCHI_NAV_LIQUID_GLASS_ENABLED] == true -> VisualRenderMode.LIQUID_GLASS
            prefs[PreferencesKeys.MOCHI_NAV_BLUR_ENABLED] == true ||
                prefs[PreferencesKeys.MINI_PLAYER_STYLE] == MiniPlayerStyle.BLUR.name -> VisualRenderMode.FROSTED_GLASS
            else -> VisualRenderMode.AUTO
        }
        val graphicsTier = prefs[PreferencesKeys.VISUAL_GRAPHICS_TIER]
            ?.let { raw -> runCatching { VisualGraphicsTier.valueOf(raw) }.getOrNull() }
            ?: VisualGraphicsTier.HIGH
        val topBarStyle = prefs[PreferencesKeys.VISUAL_TOP_BAR_STYLE]
            ?.let { raw -> runCatching { VisualTopBarStyle.valueOf(raw) }.getOrNull() }
            ?: VisualTopBarStyle.GRADIENT_BLUR
        val shadowsEnabled = prefs[PreferencesKeys.VISUAL_SHADOWS_ENABLED] ?: true
        val reduceMotion = prefs[PreferencesKeys.VISUAL_REDUCE_MOTION] ?: false
        return VisualEffectsState(
            renderMode = migratedRender,
            graphicsTier = graphicsTier,
            topBarStyle = topBarStyle,
            shadowsEnabled = shadowsEnabled,
            reduceMotion = reduceMotion,
        )
    }

    private fun reconcileThemeSyncCacheFromDataStore() {
        repoScope.launch {
            val prefs = runSuspendCatching { userPreferencesFlow.first() }.getOrNull() ?: return@launch
            themeMutex.withLock {
                val needsInit = !themeSyncPrefs.getBoolean(SYNC_KEY_INITIALIZED, false)
                val needsVisualBackfill = !themeSyncPrefs.contains(VisualEffectsSyncStore.KEY_RENDER_MODE)
                val current = _themeState.value
                if (needsInit && !themeStateMutatedByUser) {
                    val dsThemeMode = prefs[PreferencesKeys.THEME_MODE]?.let {
                        runCatching { ThemeMode.valueOf(it) }.getOrNull()
                    } ?: ThemeMode.SYSTEM
                    val dsFontMode = prefs[PreferencesKeys.FONT_MODE]?.let {
                        runCatching { FontMode.valueOf(it) }.getOrNull()
                    } ?: FontMode.SOUNDLY
                    val customFontVer = if (dsFontMode == FontMode.CUSTOM) {
                        File(context.filesDir, "fonts/custom_font.ttf").lastModified()
                    } else {
                        0L
                    }
                    val fromDataStore = AppThemeState(
                        themeMode = dsThemeMode,
                        dynamicColorsEnabled = prefs[PreferencesKeys.DYNAMIC_COLORS_ENABLED] ?: false,
                        m3SeedColor = prefs[PreferencesKeys.M3_SEED_COLOR] ?: 0,
                        m3PaletteStyle = prefs[PreferencesKeys.M3_PALETTE_STYLE] ?: "TonalSpot",
                        vividColors = prefs[PreferencesKeys.VIVID_COLORS] ?: true,
                        fontMode = dsFontMode,
                        customFontVersion = customFontVer,
                        visualEffects = resolveVisualEffectsFromDataStore(prefs),
                    )
                    _themeState.value = fromDataStore
                    writeThemeStateToSyncPrefs(fromDataStore)
                } else {
                    var updated = current
                    var changed = false
                    if (needsVisualBackfill && !themeStateMutatedByUser) {
                        updated = updated.copy(visualEffects = resolveVisualEffectsFromDataStore(prefs))
                        changed = true
                    }
                    if (updated.fontMode == FontMode.CUSTOM && updated.customFontVersion == 0L) {
                        val resolvedVer = File(context.filesDir, "fonts/custom_font.ttf").lastModified()
                        if (resolvedVer > 0L) {
                            updated = updated.copy(customFontVersion = resolvedVer)
                            changed = true
                        }
                    }
                    if (changed) {
                        _themeState.value = updated
                        writeThemeStateToSyncPrefs(updated)
                    }
                }
            }
        }
    }

    private suspend fun editDataStoreNonCancellable(transform: (MutablePreferences) -> Unit) {
        repoScope.async {
            context.userDataStore.edit(transform)
        }.await()
    }

    private suspend fun updateThemeState(
        transformState: (AppThemeState) -> AppThemeState,
        transformPrefs: (MutablePreferences) -> Unit
    ) {
        themeMutex.withLock {
            themeStateMutatedByUser = true
            var nextState: AppThemeState? = null
            _themeState.update { current ->
                transformState(current).also { nextState = it }
            }
            nextState?.let { state ->
                withContext(Dispatchers.IO) {
                    writeThemeStateToSyncPrefs(state)
                }
            }
            editDataStoreNonCancellable(transformPrefs)
        }
    }

    private object PreferencesKeys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val HOME_SECTIONS_ORDER = stringPreferencesKey("home_sections_order")
        val HOME_SECTIONS_ORDER_VERSION = intPreferencesKey("home_sections_order_version")
        val HOME_HIDDEN_SECTIONS = stringPreferencesKey("home_hidden_sections")
        val HOME_SECTION_STYLES = stringPreferencesKey("home_section_styles")
        val HOME_ORDER_CUSTOMIZED = booleanPreferencesKey("home_order_customized")
        val HOME_RECENTS_LAYOUT = stringPreferencesKey("home_recents_layout")
        val PLAYER_EXPANSION_MODE = stringPreferencesKey("player_expansion_mode")
        val EXPANSION_SPEED = stringPreferencesKey("expansion_speed")
        val ELEVATION_SPEED = stringPreferencesKey("elevation_speed")
        val MINI_PLAYER_STYLE = stringPreferencesKey("mini_player_style")
        val PROGRESS_BAR_TYPE = stringPreferencesKey("progress_bar_type")
        val SHOW_THUMB = booleanPreferencesKey("show_thumb")
        val PROGRESS_BAR_THICKNESS = floatPreferencesKey("progress_bar_thickness")
        val ARTWORK_SHAPE = stringPreferencesKey("artwork_shape")
        val PLAYER_TYPE = stringPreferencesKey("player_type")
        val MINI_ARTWORK_SHAPE = stringPreferencesKey("mini_artwork_shape")
        val MINI_PROGRESS_BAR_TYPE = stringPreferencesKey("mini_progress_bar_type")
        val MINI_PROGRESS_BAR_THICKNESS = stringPreferencesKey("mini_progress_bar_thickness")
        val SHOW_MINI_PREVIOUS = booleanPreferencesKey("show_mini_previous")
        val SWIPE_TO_DISMISS = booleanPreferencesKey("swipe_to_dismiss")
        val VIVID_COLORS = booleanPreferencesKey("vivid_colors")
        val DYNAMIC_COLORS_ENABLED = booleanPreferencesKey("dynamic_colors_enabled")
        val M3_SEED_COLOR = intPreferencesKey("m3_seed_color")
        val M3_PALETTE_STYLE = stringPreferencesKey("m3_palette_style")
        val LYRICS_EXPANSION_SPEED = stringPreferencesKey("lyrics_expansion_speed")
        val LYRICS_STYLE = stringPreferencesKey("lyrics_style")
        val USE_LYRICS_AGSL_ANIMATION = booleanPreferencesKey("use_lyrics_agsl_animation")
        val LYRICS_TRANSLATION_ENABLED = booleanPreferencesKey("lyrics_translation_enabled")
        val TRANSLATE_CURRENT_LINE_ONLY = booleanPreferencesKey("translate_current_line_only")
        val MUSIC_VIDEO_ENABLED = booleanPreferencesKey("music_video_enabled")
        val PLAYER_VIDEO_ALLOWED = booleanPreferencesKey("player_video_allowed")
        val PLAYER_ANIMATED_ARTWORK = booleanPreferencesKey("player_animated_artwork")
        val LYRICS_SOURCES_ENABLED = stringPreferencesKey("lyrics_sources_enabled")
        val LYRICS_SOURCE_ORDER = stringPreferencesKey("lyrics_source_order")
        val SHOW_HOME_SECTION_SUBTITLES = booleanPreferencesKey("show_home_section_subtitles")
        val USE_LEGACY_HOME_ALBUM_DESIGNS = booleanPreferencesKey("use_legacy_home_album_designs")
        val SHOW_HOME_PAGE = booleanPreferencesKey("show_home_page")
        val TEXT_ALIGN_CENTERED = booleanPreferencesKey("text_align_centered")
        val MARQUEE_TEXT_ENABLED = booleanPreferencesKey("marquee_text_enabled")
        val CAROUSEL_ENABLED = booleanPreferencesKey("carousel_enabled")
        val SHOW_PLAYER_LYRICS_PREVIEW = booleanPreferencesKey("show_player_lyrics_preview")
        val MODERN_FULL_BLEED_ARTWORK = booleanPreferencesKey("modern_full_bleed_artwork")
        val YOUTUBE_COOKIES = stringPreferencesKey("youtube_cookies")
        val SAVED_YOUTUBE_ACCOUNTS = stringPreferencesKey("saved_youtube_accounts_v1")
        val ACTIVE_CLOUD_ACCOUNT_ID = stringPreferencesKey("active_cloud_account_id")
        val APP_MODE_CONFIGURED = booleanPreferencesKey("app_mode_configured")
        val OPEN_PLAYER_ON_SONG_CLICK = booleanPreferencesKey("open_player_on_song_click")
        val FONT_MODE = stringPreferencesKey("font_mode")
        val APP_MODE = stringPreferencesKey("app_mode")
        val ONLINE_FOLDER_NAV_ENABLED = booleanPreferencesKey("online_folder_nav_enabled")
        val OFFLINE_DOWNLOADS_ENABLED = booleanPreferencesKey("offline_downloads_enabled")
        val ANIMATED_ARTIST_ART = booleanPreferencesKey("animated_artist_art")
        val ARTIST_LOGO = booleanPreferencesKey("artist_logo")
        val SIGNATURE_API_ENABLED = booleanPreferencesKey("signature_api_enabled")
        val SIGNATURE_API_URL = stringPreferencesKey("signature_api_url")
        val NAV_BAR_STYLE = stringPreferencesKey("nav_bar_style")
        val MOCHI_NAV_BLUR_ENABLED = booleanPreferencesKey("mochi_nav_blur_enabled")
        val MOCHI_NAV_LIQUID_GLASS_ENABLED = booleanPreferencesKey("mochi_nav_liquid_glass_enabled")
        val VISUAL_RENDER_MODE = stringPreferencesKey("visual_render_mode")
        val VISUAL_GRAPHICS_TIER = stringPreferencesKey("visual_graphics_tier")
        val VISUAL_TOP_BAR_STYLE = stringPreferencesKey("visual_top_bar_style")
        val VISUAL_SHADOWS_ENABLED = booleanPreferencesKey("visual_shadows_enabled")
        val VISUAL_REDUCE_MOTION = booleanPreferencesKey("visual_reduce_motion")

        // Elise
        val SOUNDLY_AI_ENABLED = booleanPreferencesKey("soundly_ai_enabled")
        val SOUNDLY_AI_SHOW_HOME_CHIP = booleanPreferencesKey("soundly_ai_show_home_chip")
        val SOUNDLY_AI_SHOW_SEARCH_ASSIST = booleanPreferencesKey("soundly_ai_show_search_assist")
        val SOUNDLY_AI_SHOW_DIRECT_CARD = booleanPreferencesKey("soundly_ai_show_direct_card")
        val SOUNDLY_AI_SPEAKS = booleanPreferencesKey("soundly_ai_speaks")
        val SOUNDLY_AI_VOICE_NAME = stringPreferencesKey("soundly_ai_voice_name")
        val SOUNDLY_AI_USE_TASTE_PROFILE = booleanPreferencesKey("soundly_ai_use_taste_profile")
        val SOUNDLY_AI_AUTO_CROSSMIX_ARC = booleanPreferencesKey("soundly_ai_auto_crossmix_arc")
        val SOUNDLY_AI_VOICE_INPUT_ENABLED = booleanPreferencesKey("soundly_ai_voice_input_enabled")
        val SOUNDLY_AI_DISCOVERY_BALANCE = stringPreferencesKey("soundly_ai_discovery_balance")
        val SOUNDLY_AI_LOVED = stringPreferencesKey("soundly_ai_loved")
        val SOUNDLY_AI_AVOIDED = stringPreferencesKey("soundly_ai_avoided")
        val SOUNDLY_AI_USER_NAME = stringPreferencesKey("soundly_ai_user_name")
    }

    val themeModeFlow: StateFlow<ThemeMode> = themeState
        .map { it.themeMode }
        .eagerState(themeState.value.themeMode)

    val homeSectionsOrderFlow: StateFlow<List<HomeSectionType>> =
        prefState(HomeSectionType.entries.toList()) { preferences ->
            val orderString = preferences[PreferencesKeys.HOME_SECTIONS_ORDER]
            val allSections = HomeSectionType.entries.toList()
            val orderVersion = preferences[PreferencesKeys.HOME_SECTIONS_ORDER_VERSION] ?: 0
            val isCustomized = preferences[PreferencesKeys.HOME_ORDER_CUSTOMIZED] ?: false

            if (orderString.isNullOrEmpty() || orderVersion < 1 || (!isCustomized && orderVersion < CURRENT_HOME_SECTIONS_ORDER_VERSION)) {
                return@prefState allSections
            }

            val savedOrder = orderString.split(",").mapNotNull { raw ->
                runCatching { HomeSectionType.valueOf(raw.trim()) }.getOrNull()
            }.distinct()

            if (savedOrder.isEmpty()) return@prefState allSections

            val migrated = if (HomeSectionType.RECENTS in savedOrder) {
                savedOrder.toMutableList()
            } else {
                migrateToRecentsOrder(savedOrder).toMutableList()
            }

            if (HomeSectionType.TOP_PICKS !in migrated) {
                val topPicksIdx = when {
                    HomeSectionType.RECENTS in migrated ->
                        migrated.indexOf(HomeSectionType.RECENTS) + 1
                    HomeSectionType.USER_PLAYLISTS in migrated ->
                        migrated.indexOf(HomeSectionType.USER_PLAYLISTS) + 1
                    else -> 0
                }
                migrated.add(topPicksIdx, HomeSectionType.TOP_PICKS)
            }

            val missingSections = allSections.filter { it !in migrated }
            if (missingSections.isNotEmpty()) {
                migrated + missingSections
            } else {
                migrated
            }
        }

    val homeHiddenSectionsFlow: StateFlow<Set<HomeSectionType>> =
        prefState(emptySet()) { preferences ->
            val raw = preferences[PreferencesKeys.HOME_HIDDEN_SECTIONS].orEmpty()
            if (raw.isBlank()) {
                emptySet()
            } else {
                raw.split(",")
                    .mapNotNull { token -> runCatching { HomeSectionType.valueOf(token.trim()) }.getOrNull() }
                    .toSet()
            }
        }

    val homeSectionStylesFlow: StateFlow<Map<HomeSectionType, HomeSectionStyle>> =
        prefState(emptyMap()) { preferences ->
            val raw = preferences[PreferencesKeys.HOME_SECTION_STYLES].orEmpty()
            if (raw.isBlank()) {
                emptyMap()
            } else {
                buildMap {
                    raw.split(",").forEach { entry ->
                        val parts = entry.split(":", limit = 2)
                        if (parts.size == 2) {
                            val type = runCatching { HomeSectionType.valueOf(parts[0].trim()) }.getOrNull()
                            val style = HomeSectionStyle.fromStorage(parts[1].trim())
                            if (type != null && style != HomeSectionStyle.DEFAULT && style in type.supportedStyles) {
                                put(type, style)
                            }
                        }
                    }
                }
            }
        }

    val homeOrderCustomizedFlow: StateFlow<Boolean> =
        prefState(false) { preferences ->
            preferences[PreferencesKeys.HOME_ORDER_CUSTOMIZED] ?: false
        }

    /**
     * Reordena un orden antiguo para dar cabida a [HomeSectionType.RECENTS]:
     * "Recientes" queda inmediatamente debajo de las playlists del usuario y la
     * sección de canciones ("Reproducido recientemente") baja debajo de los álbumes.
     */
    private fun migrateToRecentsOrder(savedOrder: List<HomeSectionType>): List<HomeSectionType> {
        val migrated = savedOrder.toMutableList()
        val insertAt = when {
            HomeSectionType.USER_PLAYLISTS in migrated ->
                migrated.indexOf(HomeSectionType.USER_PLAYLISTS) + 1
            else -> 0
        }
        migrated.add(insertAt, HomeSectionType.RECENTS)

        val albumsIndex = migrated.indexOf(HomeSectionType.DISCOVER_ALBUMS)
        val playedIndex = migrated.indexOf(HomeSectionType.RECENTLY_PLAYED)
        if (albumsIndex >= 0 && playedIndex in 0 until albumsIndex) {
            migrated.removeAt(playedIndex)
            migrated.add(migrated.indexOf(HomeSectionType.DISCOVER_ALBUMS) + 1, HomeSectionType.RECENTLY_PLAYED)
        }
        return migrated
    }

    val homeRecentsLayoutFlow: StateFlow<HomeRecentsLayout> =
        prefState(HomeRecentsLayout.LIST) { preferences ->
            HomeRecentsLayout.fromStorage(preferences[PreferencesKeys.HOME_RECENTS_LAYOUT])
        }

    val playerExpansionModeFlow: StateFlow<PlayerExpansionMode> =
        prefState(PlayerExpansionMode.EXPANSION) { preferences ->
            val modeName = preferences[PreferencesKeys.PLAYER_EXPANSION_MODE] ?: PlayerExpansionMode.EXPANSION.name
            try {
                PlayerExpansionMode.valueOf(modeName)
            } catch (e: Exception) {
                PlayerExpansionMode.EXPANSION
            }
        }

    val expansionSpeedFlow: StateFlow<AnimationSpeed> =
        prefState(AnimationSpeed.NORMAL) { preferences ->
            val speedName = preferences[PreferencesKeys.EXPANSION_SPEED] ?: AnimationSpeed.NORMAL.name
            try {
                AnimationSpeed.valueOf(speedName)
            } catch (e: Exception) {
                AnimationSpeed.NORMAL
            }
        }

    val elevationSpeedFlow: StateFlow<AnimationSpeed> =
        prefState(AnimationSpeed.NORMAL) { preferences ->
            val speedName = preferences[PreferencesKeys.ELEVATION_SPEED] ?: AnimationSpeed.NORMAL.name
            try {
                AnimationSpeed.valueOf(speedName)
            } catch (e: Exception) {
                AnimationSpeed.NORMAL
            }
        }

    val miniPlayerStyleFlow: StateFlow<MiniPlayerStyle> =
        prefState(MiniPlayerStyle.TINTED) { preferences ->
            val styleName = preferences[PreferencesKeys.MINI_PLAYER_STYLE] ?: MiniPlayerStyle.TINTED.name
            try {
                MiniPlayerStyle.valueOf(styleName)
            } catch (e: Exception) {
                MiniPlayerStyle.TINTED
            }
        }

    val progressBarTypeFlow: StateFlow<ProgressBarType> =
        prefState(ProgressBarType.WAVE) { preferences ->
            val typeName = preferences[PreferencesKeys.PROGRESS_BAR_TYPE] ?: ProgressBarType.WAVE.name
            try {
                ProgressBarType.valueOf(typeName)
            } catch (e: Exception) {
                ProgressBarType.WAVE
            }
        }

    val showThumbFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.SHOW_THUMB] ?: true
    }

    val progressBarThicknessFlow: StateFlow<Float> = prefState(7f) { preferences ->
        preferences[PreferencesKeys.PROGRESS_BAR_THICKNESS] ?: 7f
    }

    val artworkShapeFlow: StateFlow<ArtworkShape> =
        prefState(ArtworkShape.DEFAULT) { preferences ->
            val shapeName = preferences[PreferencesKeys.ARTWORK_SHAPE] ?: ArtworkShape.DEFAULT.name
            try {
                ArtworkShape.valueOf(shapeName)
            } catch (e: Exception) {
                ArtworkShape.DEFAULT
            }
        }

    val playerTypeFlow: StateFlow<PlayerType> =
        prefState(PlayerType.CLASSIC) { preferences ->
            val typeName = preferences[PreferencesKeys.PLAYER_TYPE] ?: PlayerType.CLASSIC.name
            try {
                if (typeName == "FLAT") PlayerType.VINYL else PlayerType.valueOf(typeName)
            } catch (e: Exception) {
                PlayerType.CLASSIC
            }
        }

    val miniArtworkShapeFlow: StateFlow<ArtworkShape> =
        prefState(ArtworkShape.DEFAULT) { preferences ->
            val shapeName = preferences[PreferencesKeys.MINI_ARTWORK_SHAPE] ?: ArtworkShape.DEFAULT.name
            try {
                ArtworkShape.valueOf(shapeName)
            } catch (e: Exception) {
                ArtworkShape.DEFAULT
            }
        }

    val miniProgressBarTypeFlow: StateFlow<MiniProgressBarType> =
        prefState(MiniProgressBarType.WAVE) { preferences ->
            val typeName = preferences[PreferencesKeys.MINI_PROGRESS_BAR_TYPE] ?: MiniProgressBarType.WAVE.name
            try {
                MiniProgressBarType.valueOf(typeName)
            } catch (e: Exception) {
                MiniProgressBarType.WAVE
            }
        }

    val miniProgressBarThicknessFlow: StateFlow<MiniProgressBarThickness> =
        prefState(MiniProgressBarThickness.NORMAL) { preferences ->
            val thicknessName = preferences[PreferencesKeys.MINI_PROGRESS_BAR_THICKNESS] ?: MiniProgressBarThickness.NORMAL.name
            try {
                MiniProgressBarThickness.valueOf(thicknessName)
            } catch (e: Exception) {
                MiniProgressBarThickness.NORMAL
            }
        }

    val showMiniPreviousFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.SHOW_MINI_PREVIOUS] ?: false
    }

    val swipeToDismissFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.SWIPE_TO_DISMISS] ?: true
    }

    val vividColorsFlow: StateFlow<Boolean> = themeState
        .map { it.vividColors }
        .eagerState(themeState.value.vividColors)

    val dynamicColorsEnabledFlow: StateFlow<Boolean> = themeState
        .map { it.dynamicColorsEnabled }
        .eagerState(themeState.value.dynamicColorsEnabled)

    val m3SeedColorFlow: StateFlow<Int> = themeState
        .map { it.m3SeedColor }
        .eagerState(themeState.value.m3SeedColor)

    val m3PaletteStyleFlow: StateFlow<String> = themeState
        .map { it.m3PaletteStyle }
        .eagerState(themeState.value.m3PaletteStyle)

    val lyricsExpansionSpeedFlow: StateFlow<AnimationSpeed> =
        prefState(AnimationSpeed.NORMAL) { preferences ->
            val speedName = preferences[PreferencesKeys.LYRICS_EXPANSION_SPEED] ?: AnimationSpeed.NORMAL.name
            try {
                AnimationSpeed.valueOf(speedName)
            } catch (e: Exception) {
                AnimationSpeed.NORMAL
            }
        }

    val lyricsStyleFlow: StateFlow<LyricsStyle> =
        prefState(LyricsStyle.STANDARD) { preferences ->
            val styleName = preferences[PreferencesKeys.LYRICS_STYLE] ?: LyricsStyle.STANDARD.name
            try {
                LyricsStyle.valueOf(styleName)
            } catch (e: Exception) {
                LyricsStyle.STANDARD
            }
        }

    val useLyricsAgslAnimationFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.USE_LYRICS_AGSL_ANIMATION] ?: false
    }

    val lyricsTranslationEnabledFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.LYRICS_TRANSLATION_ENABLED] ?: true
    }

    val translateCurrentLineOnlyFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.TRANSLATE_CURRENT_LINE_ONLY] ?: false
    }

    /** Vídeo en el hueco de la carátula. Apagado: se queda la carátula animada. */
    val musicVideoEnabledFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.PLAYER_VIDEO_ALLOWED] != false &&
            preferences[PreferencesKeys.MUSIC_VIDEO_ENABLED] == true
    }

    val playerVideoAllowedFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.PLAYER_VIDEO_ALLOWED] != false
    }

    val playerAnimatedArtworkFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.PLAYER_ANIMATED_ARTWORK] != false
    }

    /**
     * Las fuentes de letras que esta app puede consultar.
     *
     * Guardadas por nombre, no por posición, para que reordenar el enum no
     * perturbe un orden que alguien ya eligió; una fuente añadida tras guardarse
     * cae detrás de la última declarada antes que ella (ver [LyricsSource.ordered]).
     */
    val lyricsSourcesEnabledFlow: StateFlow<Set<LyricsSource>> =
        prefState(LyricsSource.offered.toSet()) { preferences ->
            val saved = preferences[PreferencesKeys.LYRICS_SOURCES_ENABLED]
                ?.split(',')
                ?.mapNotNull { name -> runCatching { LyricsSource.valueOf(name.trim()) }.getOrNull() }
                ?.toSet()
            saved ?: LyricsSource.offered.toSet()
        }

    /** El orden de consulta, de primero a último; la prioridad es el orden. */
    val lyricsSourceOrderFlow: StateFlow<List<LyricsSource>> =
        prefState(LyricsSource.offered) { preferences ->
            val saved = preferences[PreferencesKeys.LYRICS_SOURCE_ORDER]
                ?.split(',')
                ?.mapNotNull { name -> runCatching { LyricsSource.valueOf(name.trim()) }.getOrNull() }
                .orEmpty()
            LyricsSource.ordered(saved)
        }

    val showHomeSectionSubtitlesFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.SHOW_HOME_SECTION_SUBTITLES] ?: false
    }

    val useLegacyHomeAlbumDesignsFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.USE_LEGACY_HOME_ALBUM_DESIGNS] ?: false
    }

    val showHomePageFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.SHOW_HOME_PAGE] ?: true
    }

    val textAlignCenteredFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.TEXT_ALIGN_CENTERED] ?: false
    }

    val marqueeTextEnabledFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.MARQUEE_TEXT_ENABLED] ?: false
    }

    val carouselEnabledFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.CAROUSEL_ENABLED] ?: false
    }

    val showPlayerLyricsPreviewFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.SHOW_PLAYER_LYRICS_PREVIEW] ?: true
    }

    val modernFullBleedArtworkFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.MODERN_FULL_BLEED_ARTWORK] ?: true
    }

    val openPlayerOnSongClickFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.OPEN_PLAYER_ON_SONG_CLICK] ?: true
    }

    private fun migrateLegacySensitivePreferences() {
        repoScope.launch {
            sensitiveMigrationMutex.withLock {
                val prefs = runSuspendCatching { userPreferencesFlow.first() }.getOrNull() ?: return@withLock
                val cookiesNeedMigration = prefs[PreferencesKeys.YOUTUBE_COOKIES]
                    ?.let { it.isNotBlank() && !SensitiveStoreCrypto.isEncrypted(it) } == true
                val accountsNeedMigration = prefs[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS]
                    ?.let { it.isNotBlank() && !SensitiveStoreCrypto.isEncrypted(it) } == true
                if (!cookiesNeedMigration && !accountsNeedMigration) return@withLock

                runSuspendCatching {
                    context.userDataStore.edit { mutablePrefs ->
                        val rawCookies = mutablePrefs[PreferencesKeys.YOUTUBE_COOKIES]
                        if (!rawCookies.isNullOrBlank() && !SensitiveStoreCrypto.isEncrypted(rawCookies)) {
                            mutablePrefs[PreferencesKeys.YOUTUBE_COOKIES] =
                                SensitiveStoreCrypto.encrypt(rawCookies)
                        }
                        val rawAccounts = mutablePrefs[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS]
                        if (!rawAccounts.isNullOrBlank() && !SensitiveStoreCrypto.isEncrypted(rawAccounts)) {
                            val decoded = SavedYouTubeAccountCodec.decode(rawAccounts)
                            if (decoded.isNotEmpty()) {
                                mutablePrefs[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS] =
                                    SensitiveStoreCrypto.encrypt(SavedYouTubeAccountCodec.encode(decoded))
                            }
                        }
                    }
                }.onFailure { error ->
                    Log.w("UserSettingsRepository", "Legacy sensitive preference migration failed", error)
                }
            }
        }
    }

    private fun resolveAccounts(preferences: Preferences): List<SavedYouTubeAccount> {
        val decryptedAccounts = SensitiveStoreCrypto.decrypt(preferences[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS])
        val stored = SavedYouTubeAccountCodec.decode(decryptedAccounts)
        if (stored.isNotEmpty()) return stored
        val legacyCookies = SensitiveStoreCrypto.decrypt(preferences[PreferencesKeys.YOUTUBE_COOKIES])
            ?.takeIf { it.isNotBlank() } ?: return emptyList()
        return listOf(
            SavedYouTubeAccount(
                id = SavedYouTubeAccountCodec.deriveAccountId(null, null, legacyCookies),
                name = "YouTube Music",
                cookies = legacyCookies,
            )
        )
    }

    private fun resolveActiveAccountId(
        preferences: Preferences,
        accounts: List<SavedYouTubeAccount>,
    ): String? {
        val storedId = preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID]
        return when {
            storedId == GUEST_CLOUD_ACCOUNT_ID -> null
            !storedId.isNullOrBlank() -> storedId.takeIf { id -> accounts.any { it.id == id } } ?: accounts.firstOrNull()?.id
            else -> accounts.firstOrNull()?.id
        }
    }

    val savedYouTubeAccountsFlow: StateFlow<List<SavedYouTubeAccount>> =
        prefState(emptyList()) { preferences ->
            resolveAccounts(preferences)
        }

    val activeCloudAccountIdFlow: StateFlow<String?> = prefState(null) { preferences ->
        val accounts = resolveAccounts(preferences)
        resolveActiveAccountId(preferences, accounts)
    }

    val activeYouTubeAccountFlow: StateFlow<SavedYouTubeAccount?> = prefState(null) { preferences ->
        val accounts = resolveAccounts(preferences)
        val activeId = resolveActiveAccountId(preferences, accounts) ?: return@prefState null
        accounts.firstOrNull { it.id == activeId }
    }

    val youtubeCookiesFlow: StateFlow<String?> = prefState(null) { preferences ->
        val storedId = preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID]
        if (storedId == GUEST_CLOUD_ACCOUNT_ID) return@prefState null
        val accounts = resolveAccounts(preferences)
        val activeId = resolveActiveAccountId(preferences, accounts)
        accounts.firstOrNull { it.id == activeId }?.cookies
            ?: SensitiveStoreCrypto.decrypt(preferences[PreferencesKeys.YOUTUBE_COOKIES])
                ?.takeIf { it.isNotBlank() }
    }

    internal data class ResolvedCloudSession(
        val appMode: AppMode,
        val activeAccountId: String?,
        val youtubeCookies: String?,
    )

    internal val resolvedCloudSessionFlow: Flow<ResolvedCloudSession> = userPreferencesFlow
        .map { preferences ->
            val modeName = preferences[PreferencesKeys.APP_MODE] ?: AppMode.ONLINE.name
            val mode = runCatching { AppMode.valueOf(modeName) }.getOrDefault(AppMode.ONLINE)
            val storedId = preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID]
            val accounts = resolveAccounts(preferences)
            val activeId = resolveActiveAccountId(preferences, accounts)
            val cookies = if (storedId == GUEST_CLOUD_ACCOUNT_ID) {
                null
            } else {
                accounts.firstOrNull { it.id == activeId }?.cookies
                    ?: SensitiveStoreCrypto.decrypt(preferences[PreferencesKeys.YOUTUBE_COOKIES])
                        ?.takeIf { it.isNotBlank() }
            }
            ResolvedCloudSession(
                appMode = mode,
                activeAccountId = activeId,
                youtubeCookies = cookies,
            )
        }
        .distinctUntilChanged()

    val fontModeFlow: StateFlow<FontMode> = themeState
        .map { it.fontMode }
        .eagerState(themeState.value.fontMode)

    val appModeFlow: StateFlow<AppMode> = prefState(AppMode.ONLINE) { preferences ->
        val modeName = preferences[PreferencesKeys.APP_MODE] ?: AppMode.ONLINE.name
        try {
            AppMode.valueOf(modeName)
        } catch (e: Exception) {
            AppMode.ONLINE
        }
    }

    val appModeConfiguredFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.APP_MODE_CONFIGURED] ?: (preferences[PreferencesKeys.APP_MODE] != null)
    }

    val cloudEnabledFlow: StateFlow<Boolean> = appModeFlow
        .map { it == AppMode.ONLINE }
        .eagerState(appModeFlow.value == AppMode.ONLINE)

    val isGuestCloudFlow: StateFlow<Boolean> = combine(
        appModeFlow,
        youtubeCookiesFlow,
    ) { mode, cookies ->
        mode == AppMode.ONLINE && cookies.isNullOrBlank()
    }.eagerState(appModeFlow.value == AppMode.ONLINE && youtubeCookiesFlow.value.isNullOrBlank())

    val onlineFolderNavEnabledFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.ONLINE_FOLDER_NAV_ENABLED] ?: true
    }

    val offlineDownloadsEnabledFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.OFFLINE_DOWNLOADS_ENABLED] ?: true
    }

    val cloudSearchAvailableFlow: StateFlow<Boolean> = combine(appModeFlow, offlineDownloadsEnabledFlow) { mode, downloads ->
        when (mode) {
            AppMode.ONLINE -> true
            AppMode.OFFLINE -> downloads
            AppMode.UNDEFINED -> false
        }
    }.eagerState(
        when (appModeFlow.value) {
            AppMode.ONLINE -> true
            AppMode.OFFLINE -> offlineDownloadsEnabledFlow.value
            AppMode.UNDEFINED -> false
        }
    )

    /**
     * La carátula animada del artista: el motion artwork de Apple — una foto de
     * héroe y, si el artista publicó uno, un vídeo en bucle encima. Encendido por
     * defecto, como las carátulas animadas de los temas.
     */
    val animatedArtistArtFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.ANIMATED_ARTIST_ART] ?: true
    }

    /**
     * El logotipo del artista: su nombre dibujado por Apple en lugar del texto
     * plano. Encendido por defecto; apagado deja siempre el nombre como texto.
     */
    val artistLogoFlow: StateFlow<Boolean> = prefState(true) { preferences ->
        preferences[PreferencesKeys.ARTIST_LOGO] ?: true
    }

    /**
     * Arte secundario del artista: una API de firmas manuscritas alojada por el
     * usuario, usada sólo cuando Apple no tiene logotipo. Una URL en blanco
     * significa sin configurar y la búsqueda se salta por completo — no hay un
     * valor por defecto alojado. Apagado por defecto.
     */
    val signatureApiEnabledFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        preferences[PreferencesKeys.SIGNATURE_API_ENABLED] ?: false
    }

    val signatureApiUrlFlow: StateFlow<String> = prefState("") { preferences ->
        preferences[PreferencesKeys.SIGNATURE_API_URL] ?: ""
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        updateThemeState(
            transformState = { it.copy(themeMode = mode) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.THEME_MODE] = mode.name
            }
        )
    }

    suspend fun updatePlayerExpansionMode(mode: PlayerExpansionMode) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.PLAYER_EXPANSION_MODE] = mode.name
        }
    }

    suspend fun updateExpansionSpeed(speed: AnimationSpeed) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.EXPANSION_SPEED] = speed.name
        }
    }

    suspend fun updateElevationSpeed(speed: AnimationSpeed) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.ELEVATION_SPEED] = speed.name
        }
    }

    suspend fun updateMiniPlayerStyle(style: MiniPlayerStyle) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.MINI_PLAYER_STYLE] = style.name
        }
    }

    suspend fun updateProgressBarType(type: ProgressBarType) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.PROGRESS_BAR_TYPE] = type.name
        }
    }

    suspend fun updateShowThumb(show: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_THUMB] = show
        }
    }

    suspend fun updateProgressBarThickness(thickness: Float) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.PROGRESS_BAR_THICKNESS] = thickness
        }
    }

    suspend fun updateArtworkShape(shape: ArtworkShape) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.ARTWORK_SHAPE] = shape.name
        }
    }

    suspend fun updatePlayerType(type: PlayerType) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.PLAYER_TYPE] = type.name
        }
    }

    suspend fun updateMiniArtworkShape(shape: ArtworkShape) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.MINI_ARTWORK_SHAPE] = shape.name
        }
    }

    suspend fun updateMiniProgressBarType(type: MiniProgressBarType) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.MINI_PROGRESS_BAR_TYPE] = type.name
        }
    }

    suspend fun updateMiniProgressBarThickness(thickness: MiniProgressBarThickness) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.MINI_PROGRESS_BAR_THICKNESS] = thickness.name
        }
    }

    suspend fun updateShowMiniPrevious(show: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_MINI_PREVIOUS] = show
        }
    }

    suspend fun updateSwipeToDismiss(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SWIPE_TO_DISMISS] = enabled
        }
    }

    suspend fun updateVividColors(enabled: Boolean) {
        updateThemeState(
            transformState = { it.copy(vividColors = enabled) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.VIVID_COLORS] = enabled
            }
        )
    }

    suspend fun updateDynamicColorsEnabled(enabled: Boolean) {
        updateThemeState(
            transformState = { it.copy(dynamicColorsEnabled = enabled) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.DYNAMIC_COLORS_ENABLED] = enabled
            }
        )
    }

    suspend fun updateM3SeedColor(colorArgb: Int) {
        updateThemeState(
            transformState = { it.copy(m3SeedColor = colorArgb) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.M3_SEED_COLOR] = colorArgb
            }
        )
    }

    suspend fun updateM3PaletteStyle(styleName: String) {
        updateThemeState(
            transformState = { it.copy(m3PaletteStyle = styleName) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.M3_PALETTE_STYLE] = styleName
            }
        )
    }

    suspend fun updateLyricsExpansionSpeed(speed: AnimationSpeed) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.LYRICS_EXPANSION_SPEED] = speed.name
        }
    }

    suspend fun updateLyricsStyle(style: LyricsStyle) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.LYRICS_STYLE] = style.name
        }
    }

    suspend fun updateUseLyricsAgslAnimation(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.USE_LYRICS_AGSL_ANIMATION] = enabled
        }
    }

    suspend fun updateLyricsTranslationEnabled(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.LYRICS_TRANSLATION_ENABLED] = enabled
        }
    }

    suspend fun updateTranslateCurrentLineOnly(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.TRANSLATE_CURRENT_LINE_ONLY] = enabled
        }
    }

    suspend fun updateMusicVideoEnabled(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.MUSIC_VIDEO_ENABLED] =
                enabled && preferences[PreferencesKeys.PLAYER_VIDEO_ALLOWED] != false
        }
    }

    suspend fun updatePlayerVideoAllowed(allowed: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.PLAYER_VIDEO_ALLOWED] = allowed
            if (!allowed) preferences[PreferencesKeys.MUSIC_VIDEO_ENABLED] = false
        }
    }

    suspend fun updatePlayerAnimatedArtwork(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.PLAYER_ANIMATED_ARTWORK] = enabled
        }
    }

    suspend fun updateLyricsSourcesEnabled(sources: Set<LyricsSource>) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.LYRICS_SOURCES_ENABLED] =
                sources.joinToString(",") { it.name }
        }
    }

    suspend fun updateLyricsSourceOrder(order: List<LyricsSource>) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.LYRICS_SOURCE_ORDER] = order.joinToString(",") { it.name }
        }
    }

    suspend fun updateShowHomeSectionSubtitles(show: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_HOME_SECTION_SUBTITLES] = show
        }
    }

    suspend fun updateUseLegacyHomeAlbumDesigns(useLegacy: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.USE_LEGACY_HOME_ALBUM_DESIGNS] = useLegacy
        }
    }

    suspend fun updateShowHomePage(show: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_HOME_PAGE] = show
        }
    }

    suspend fun updateTextAlignCentered(centered: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.TEXT_ALIGN_CENTERED] = centered
        }
    }

    suspend fun updateMarqueeTextEnabled(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.MARQUEE_TEXT_ENABLED] = enabled
        }
    }

    suspend fun updateCarouselEnabled(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.CAROUSEL_ENABLED] = enabled
        }
    }

    suspend fun updateShowPlayerLyricsPreview(show: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SHOW_PLAYER_LYRICS_PREVIEW] = show
        }
    }

    suspend fun updateModernFullBleedArtwork(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.MODERN_FULL_BLEED_ARTWORK] = enabled
        }
    }

    suspend fun updateOpenPlayerOnSongClick(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.OPEN_PLAYER_ON_SONG_CLICK] = enabled
        }
    }

    suspend fun updateYoutubeCookies(cookies: String?) {
        if (cookies.isNullOrBlank()) {
            switchToGuestMode()
        } else {
            saveAndActivateYouTubeAccount(profile = null, cookies = cookies)
        }
    }

    /** Guarda o actualiza una cuenta de YouTube Music y la activa de inmediato en modo Online. */
    suspend fun saveAndActivateYouTubeAccount(profile: YouTubeProfile?, cookies: String) {
        if (cookies.isBlank()) return
        context.userDataStore.edit { preferences ->
            val current = resolveAccounts(preferences)
            val (nextList, active) = SavedYouTubeAccountCodec.upsertAccount(current, profile, cookies)
            preferences[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS] =
                SensitiveStoreCrypto.encrypt(SavedYouTubeAccountCodec.encode(nextList))
            preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID] = active.id
            preferences[PreferencesKeys.YOUTUBE_COOKIES] =
                SensitiveStoreCrypto.encrypt(active.cookies)
            preferences[PreferencesKeys.APP_MODE] = AppMode.ONLINE.name
            preferences[PreferencesKeys.APP_MODE_CONFIGURED] = true
        }
    }

    /** Actualiza los datos del perfil solo si siguen perteneciendo a la sesión consultada. */
    suspend fun syncYouTubeAccountProfile(profile: YouTubeProfile, cookies: String, accountId: String? = null) {
        context.userDataStore.edit { preferences ->
            val current = resolveAccounts(preferences)
            val targetId = accountId ?: resolveActiveAccountId(preferences, current) ?: return@edit
            val nextList = SavedYouTubeAccountCodec.updateProfile(current, targetId, cookies, profile)
            if (nextList == current) return@edit
            preferences[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS] =
                SensitiveStoreCrypto.encrypt(SavedYouTubeAccountCodec.encode(nextList))
        }
    }

    /** Cambia entre cuentas guardadas de YouTube Music sin pedir login de nuevo. */
    suspend fun switchToYouTubeAccount(accountId: String) {
        context.userDataStore.edit { preferences ->
            val current = resolveAccounts(preferences)
            val target = current.firstOrNull { it.id == accountId } ?: return@edit
            val now = System.currentTimeMillis()
            val refreshed = current.map {
                if (it.id == accountId) it.copy(lastUsedAt = now) else it
            }.sortedByDescending { it.lastUsedAt }
            preferences[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS] =
                SensitiveStoreCrypto.encrypt(SavedYouTubeAccountCodec.encode(refreshed))
            preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID] = target.id
            preferences[PreferencesKeys.YOUTUBE_COOKIES] =
                SensitiveStoreCrypto.encrypt(target.cookies)
            preferences[PreferencesKeys.APP_MODE] = AppMode.ONLINE.name
            preferences[PreferencesKeys.APP_MODE_CONFIGURED] = true
        }
    }

    /** Activa Soundly Cloud en modo Invitado (Guest): conserva cuentas guardadas y guarda todo en local. */
    suspend fun switchToGuestMode() {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID] = GUEST_CLOUD_ACCOUNT_ID
            preferences.remove(PreferencesKeys.YOUTUBE_COOKIES)
            preferences[PreferencesKeys.APP_MODE] = AppMode.ONLINE.name
            preferences[PreferencesKeys.APP_MODE_CONFIGURED] = true
        }
    }

    /** Elimina una cuenta guardada; si estaba activa, cambia a la siguiente o a Invitado. */
    suspend fun removeYouTubeAccount(accountId: String) {
        context.userDataStore.edit { preferences ->
            val current = resolveAccounts(preferences)
            val activeId = resolveActiveAccountId(preferences, current)
            val remaining = current.filterNot { it.id == accountId }
            if (remaining.isEmpty()) {
                preferences.remove(PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS)
            } else {
                preferences[PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS] =
                    SensitiveStoreCrypto.encrypt(SavedYouTubeAccountCodec.encode(remaining))
            }
            if (activeId == accountId) {
                val fallback = remaining.firstOrNull()
                if (fallback != null) {
                    preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID] = fallback.id
                    preferences[PreferencesKeys.YOUTUBE_COOKIES] =
                        SensitiveStoreCrypto.encrypt(fallback.cookies)
                } else {
                    preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID] = GUEST_CLOUD_ACCOUNT_ID
                    preferences.remove(PreferencesKeys.YOUTUBE_COOKIES)
                }
            }
        }
    }

    suspend fun clearAllYouTubeAccounts() {
        context.userDataStore.edit { preferences ->
            preferences.remove(PreferencesKeys.SAVED_YOUTUBE_ACCOUNTS)
            preferences[PreferencesKeys.ACTIVE_CLOUD_ACCOUNT_ID] = GUEST_CLOUD_ACCOUNT_ID
            preferences.remove(PreferencesKeys.YOUTUBE_COOKIES)
        }
    }

    suspend fun markAppModeConfigured() {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.APP_MODE_CONFIGURED] = true
        }
    }

    suspend fun updateHomeSectionsOrder(order: List<HomeSectionType>) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.HOME_SECTIONS_ORDER] = order.joinToString(",") { it.name }
            preferences[PreferencesKeys.HOME_SECTIONS_ORDER_VERSION] = CURRENT_HOME_SECTIONS_ORDER_VERSION
            preferences[PreferencesKeys.HOME_ORDER_CUSTOMIZED] = true
        }
    }

    suspend fun setHomeSectionVisible(section: HomeSectionType, visible: Boolean) {
        context.userDataStore.edit { preferences ->
            val current = preferences[PreferencesKeys.HOME_HIDDEN_SECTIONS]
                .orEmpty()
                .split(",")
                .mapNotNull { runCatching { HomeSectionType.valueOf(it.trim()) }.getOrNull() }
                .toMutableSet()
            if (visible) {
                current.remove(section)
            } else {
                current.add(section)
            }
            if (current.isEmpty()) {
                preferences.remove(PreferencesKeys.HOME_HIDDEN_SECTIONS)
            } else {
                preferences[PreferencesKeys.HOME_HIDDEN_SECTIONS] = current.joinToString(",") { it.name }
            }
        }
    }

    suspend fun updateHomeSectionStyle(section: HomeSectionType, style: HomeSectionStyle) {
        val normalized = if (style in section.supportedStyles) style else HomeSectionStyle.DEFAULT
        context.userDataStore.edit { preferences ->
            val currentMap = buildMap {
                preferences[PreferencesKeys.HOME_SECTION_STYLES]
                    .orEmpty()
                    .split(",")
                    .forEach { entry ->
                        val parts = entry.split(":", limit = 2)
                        if (parts.size == 2) {
                            val type = runCatching { HomeSectionType.valueOf(parts[0].trim()) }.getOrNull()
                            val parsed = HomeSectionStyle.fromStorage(parts[1].trim())
                            if (type != null && parsed != HomeSectionStyle.DEFAULT && parsed in type.supportedStyles) {
                                put(type, parsed)
                            }
                        }
                    }
            }.toMutableMap()

            if (normalized == HomeSectionStyle.DEFAULT) {
                currentMap.remove(section)
            } else {
                currentMap[section] = normalized
            }

            if (currentMap.isEmpty()) {
                preferences.remove(PreferencesKeys.HOME_SECTION_STYLES)
            } else {
                preferences[PreferencesKeys.HOME_SECTION_STYLES] =
                    currentMap.entries.joinToString(",") { "${it.key.name}:${it.value.storageValue}" }
            }

            if (section == HomeSectionType.RECENTS) {
                when (normalized) {
                    HomeSectionStyle.LIST -> preferences[PreferencesKeys.HOME_RECENTS_LAYOUT] = HomeRecentsLayout.LIST.storageValue
                    HomeSectionStyle.GRID -> preferences[PreferencesKeys.HOME_RECENTS_LAYOUT] = HomeRecentsLayout.GRID.storageValue
                    else -> Unit
                }
            }
        }
    }

    suspend fun resetHomeCustomization() {
        context.userDataStore.edit { preferences ->
            preferences.remove(PreferencesKeys.HOME_SECTIONS_ORDER)
            preferences[PreferencesKeys.HOME_SECTIONS_ORDER_VERSION] = CURRENT_HOME_SECTIONS_ORDER_VERSION
            preferences[PreferencesKeys.HOME_ORDER_CUSTOMIZED] = false
            preferences.remove(PreferencesKeys.HOME_HIDDEN_SECTIONS)
            preferences.remove(PreferencesKeys.HOME_SECTION_STYLES)
            preferences[PreferencesKeys.HOME_RECENTS_LAYOUT] = HomeRecentsLayout.LIST.storageValue
            preferences[PreferencesKeys.SHOW_HOME_SECTION_SUBTITLES] = false
            preferences[PreferencesKeys.USE_LEGACY_HOME_ALBUM_DESIGNS] = false
        }
    }

    suspend fun updateHomeRecentsLayout(layout: HomeRecentsLayout) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.HOME_RECENTS_LAYOUT] = layout.storageValue
        }
    }

    suspend fun updateFontMode(mode: FontMode) {
        val version = if (mode == FontMode.CUSTOM) {
            withContext(Dispatchers.IO) {
                File(context.filesDir, "fonts/custom_font.ttf").lastModified().let {
                    if (it > 0L) it else System.currentTimeMillis()
                }
            }
        } else {
            _themeState.value.customFontVersion
        }
        updateThemeState(
            transformState = { it.copy(fontMode = mode, customFontVersion = version) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.FONT_MODE] = mode.name
            }
        )
    }

    suspend fun notifyCustomFontUpdated() {
        val version = withContext(Dispatchers.IO) {
            File(context.filesDir, "fonts/custom_font.ttf").lastModified().let {
                if (it > 0L) it else System.currentTimeMillis()
            }
        }
        updateThemeState(
            transformState = { it.copy(fontMode = FontMode.CUSTOM, customFontVersion = version) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.FONT_MODE] = FontMode.CUSTOM.name
            }
        )
    }

    suspend fun updateAppMode(mode: AppMode) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.APP_MODE] = mode.name
            preferences[PreferencesKeys.APP_MODE_CONFIGURED] = true
        }
    }

    suspend fun updateOnlineFolderNavEnabled(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.ONLINE_FOLDER_NAV_ENABLED] = enabled
        }
    }

    suspend fun updateOfflineDownloadsEnabled(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.OFFLINE_DOWNLOADS_ENABLED] = enabled
        }
    }

    suspend fun updateAnimatedArtistArt(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.ANIMATED_ARTIST_ART] = enabled
        }
    }

    suspend fun updateArtistLogo(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.ARTIST_LOGO] = enabled
        }
    }

    suspend fun updateSignatureApiEnabled(enabled: Boolean) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SIGNATURE_API_ENABLED] = enabled
        }
    }

    suspend fun updateSignatureApiUrl(url: String) {
        context.userDataStore.edit { preferences ->
            preferences[PreferencesKeys.SIGNATURE_API_URL] = url.trim()
        }
    }

    val navBarStyleFlow: StateFlow<NavBarStyle> = prefState(NavBarStyle.DEFAULT) { preferences ->
        runCatching {
            NavBarStyle.valueOf(preferences[PreferencesKeys.NAV_BAR_STYLE] ?: NavBarStyle.DEFAULT.name)
        }.getOrDefault(NavBarStyle.DEFAULT)
    }

    suspend fun updateNavBarStyle(style: NavBarStyle) {
        editDataStoreNonCancellable { preferences ->
            preferences[PreferencesKeys.NAV_BAR_STYLE] = style.name
        }
    }

    val visualEffectsFlow: StateFlow<VisualEffectsState> = themeState
        .map { it.visualEffects }
        .eagerState(themeState.value.visualEffects)

    val mochiNavBlurEnabledFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        val mode = resolveVisualEffectsFromDataStore(preferences).renderMode
        mode == VisualRenderMode.FROSTED_GLASS
    }

    suspend fun updateMochiNavBlurEnabled(enabled: Boolean) {
        updateVisualRenderMode(if (enabled) VisualRenderMode.FROSTED_GLASS else VisualRenderMode.SHADOWS_ONLY)
    }

    val mochiNavLiquidGlassEnabledFlow: StateFlow<Boolean> = prefState(false) { preferences ->
        val mode = resolveVisualEffectsFromDataStore(preferences).renderMode
        mode == VisualRenderMode.LIQUID_GLASS || mode == VisualRenderMode.AUTO
    }

    suspend fun updateMochiNavLiquidGlassEnabled(enabled: Boolean) {
        updateVisualRenderMode(if (enabled) VisualRenderMode.LIQUID_GLASS else VisualRenderMode.SHADOWS_ONLY)
    }

    suspend fun updateVisualRenderMode(mode: VisualRenderMode) {
        updateThemeState(
            transformState = { it.copy(visualEffects = it.visualEffects.copy(renderMode = mode)) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.VISUAL_RENDER_MODE] = mode.name
                preferences[PreferencesKeys.MOCHI_NAV_LIQUID_GLASS_ENABLED] =
                    mode == VisualRenderMode.LIQUID_GLASS || mode == VisualRenderMode.AUTO
                preferences[PreferencesKeys.MOCHI_NAV_BLUR_ENABLED] =
                    mode == VisualRenderMode.FROSTED_GLASS
            }
        )
    }

    suspend fun updateVisualGraphicsTier(tier: VisualGraphicsTier) {
        updateThemeState(
            transformState = { it.copy(visualEffects = it.visualEffects.copy(graphicsTier = tier)) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.VISUAL_GRAPHICS_TIER] = tier.name
            }
        )
    }

    suspend fun updateVisualTopBarStyle(style: VisualTopBarStyle) {
        updateThemeState(
            transformState = { it.copy(visualEffects = it.visualEffects.copy(topBarStyle = style)) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.VISUAL_TOP_BAR_STYLE] = style.name
            }
        )
    }

    suspend fun updateVisualShadowsEnabled(enabled: Boolean) {
        updateThemeState(
            transformState = { it.copy(visualEffects = it.visualEffects.copy(shadowsEnabled = enabled)) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.VISUAL_SHADOWS_ENABLED] = enabled
            }
        )
    }

    suspend fun updateVisualReduceMotion(enabled: Boolean) {
        updateThemeState(
            transformState = { it.copy(visualEffects = it.visualEffects.copy(reduceMotion = enabled)) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.VISUAL_REDUCE_MOTION] = enabled
            }
        )
    }

    suspend fun resetVisualEffectsDefaults() {
        val defaults = VisualEffectsState()
        updateThemeState(
            transformState = { it.copy(visualEffects = defaults) },
            transformPrefs = { preferences ->
                preferences[PreferencesKeys.VISUAL_RENDER_MODE] = defaults.renderMode.name
                preferences[PreferencesKeys.VISUAL_GRAPHICS_TIER] = defaults.graphicsTier.name
                preferences[PreferencesKeys.VISUAL_TOP_BAR_STYLE] = defaults.topBarStyle.name
                preferences[PreferencesKeys.VISUAL_SHADOWS_ENABLED] = defaults.shadowsEnabled
                preferences[PreferencesKeys.VISUAL_REDUCE_MOTION] = defaults.reduceMotion
                preferences[PreferencesKeys.MOCHI_NAV_LIQUID_GLASS_ENABLED] = true
                preferences[PreferencesKeys.MOCHI_NAV_BLUR_ENABLED] = false
            }
        )
    }

    val soundlyAiSettingsFlow: StateFlow<SoundlyAiSettings> = prefState(SoundlyAiSettings()) { prefs ->
        SoundlyAiSettings(
            enabled = prefs[PreferencesKeys.SOUNDLY_AI_ENABLED] ?: true,
            showHomeChip = prefs[PreferencesKeys.SOUNDLY_AI_SHOW_HOME_CHIP] ?: true,
            showSearchAssist = prefs[PreferencesKeys.SOUNDLY_AI_SHOW_SEARCH_ASSIST] ?: true,
            showDirectCard = prefs[PreferencesKeys.SOUNDLY_AI_SHOW_DIRECT_CARD] ?: true,
            speaks = prefs[PreferencesKeys.SOUNDLY_AI_SPEAKS] ?: false,
            voiceName = prefs[PreferencesKeys.SOUNDLY_AI_VOICE_NAME].orEmpty(),
            useTasteProfile = prefs[PreferencesKeys.SOUNDLY_AI_USE_TASTE_PROFILE] ?: true,
            autoCrossmixArc = prefs[PreferencesKeys.SOUNDLY_AI_AUTO_CROSSMIX_ARC] ?: true,
            voiceInputEnabled = prefs[PreferencesKeys.SOUNDLY_AI_VOICE_INPUT_ENABLED] ?: true,
            discoveryBalance = AiDiscoveryBalance.fromStorage(prefs[PreferencesKeys.SOUNDLY_AI_DISCOVERY_BALANCE]),
            loved = prefs[PreferencesKeys.SOUNDLY_AI_LOVED].orEmpty().lines().filter { it.isNotBlank() },
            avoided = prefs[PreferencesKeys.SOUNDLY_AI_AVOIDED].orEmpty().lines().filter { it.isNotBlank() },
            userName = prefs[PreferencesKeys.SOUNDLY_AI_USER_NAME].orEmpty(),
        )
    }

    suspend fun updateSoundlyAiSettings(transform: (SoundlyAiSettings) -> SoundlyAiSettings) {
        val updated = transform(soundlyAiSettingsFlow.value)
        context.userDataStore.edit { prefs ->
            prefs[PreferencesKeys.SOUNDLY_AI_ENABLED] = updated.enabled
            prefs[PreferencesKeys.SOUNDLY_AI_SHOW_HOME_CHIP] = updated.showHomeChip
            prefs[PreferencesKeys.SOUNDLY_AI_SHOW_SEARCH_ASSIST] = updated.showSearchAssist
            prefs[PreferencesKeys.SOUNDLY_AI_SHOW_DIRECT_CARD] = updated.showDirectCard
            prefs[PreferencesKeys.SOUNDLY_AI_SPEAKS] = updated.speaks
            prefs[PreferencesKeys.SOUNDLY_AI_VOICE_NAME] = updated.voiceName
            prefs[PreferencesKeys.SOUNDLY_AI_USE_TASTE_PROFILE] = updated.useTasteProfile
            prefs[PreferencesKeys.SOUNDLY_AI_AUTO_CROSSMIX_ARC] = updated.autoCrossmixArc
            prefs[PreferencesKeys.SOUNDLY_AI_VOICE_INPUT_ENABLED] = updated.voiceInputEnabled
            prefs[PreferencesKeys.SOUNDLY_AI_DISCOVERY_BALANCE] = updated.discoveryBalance.storageValue
            prefs[PreferencesKeys.SOUNDLY_AI_LOVED] = updated.loved.joinToString("\n")
            prefs[PreferencesKeys.SOUNDLY_AI_AVOIDED] = updated.avoided.joinToString("\n")
            prefs[PreferencesKeys.SOUNDLY_AI_USER_NAME] = updated.userName
        }
    }

    private object SensitiveStoreCrypto {
        private const val TAG = "SensitiveStoreCrypto"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "soundly_youtube_session_aes_gcm_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val ENC_PREFIX = "enc:v1:"
        private val keyLock = Any()

        fun isEncrypted(value: String?): Boolean =
            value != null && value.startsWith(ENC_PREFIX)

        fun encrypt(plaintext: String): String {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
            val encoder = Base64.getEncoder()
            return "$ENC_PREFIX${encoder.encodeToString(iv)}:${encoder.encodeToString(ciphertext)}"
        }

        fun decrypt(stored: String?): String? {
            if (stored.isNullOrBlank()) return null
            if (!stored.startsWith(ENC_PREFIX)) return stored
            return try {
                val payload = stored.removePrefix(ENC_PREFIX)
                val separatorIdx = payload.indexOf(':')
                if (separatorIdx <= 0 || separatorIdx >= payload.lastIndex) return null
                val decoder = Base64.getDecoder()
                val iv = decoder.decode(payload.substring(0, separatorIdx))
                val ciphertext = decoder.decode(payload.substring(separatorIdx + 1))
                val secretKey = getExistingSecretKey() ?: return null
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
            } catch (e: GeneralSecurityException) {
                Log.w(TAG, "Failed to decrypt stored session payload", e)
                null
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Corrupted encrypted session payload", e)
                null
            }
        }

        private fun getExistingSecretKey(): SecretKey? = synchronized(keyLock) {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            runCatching {
                (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            }.getOrNull()
        }

        private fun getOrCreateSecretKey(): SecretKey = synchronized(keyLock) {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = try {
                (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            } catch (e: GeneralSecurityException) {
                Log.w(TAG, "Existing Keystore key unusable; regenerating", e)
                runCatching { keyStore.deleteEntry(KEY_ALIAS) }
                null
            }
            if (existing != null) return@synchronized existing

            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }
    }
}
