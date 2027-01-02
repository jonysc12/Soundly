package com.soundly.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.soundly.R
import com.soundly.player.vocal.VocalDeviceAdvice
import com.soundly.ui.componentes.FeatureInDevelopmentRequest
import com.soundly.ui.componentes.LocalFeatureInDevelopmentSheet
import java.text.Normalizer
import java.util.Locale

internal enum class SettingsCategory {
    ACCOUNT,
    GENERAL,
    MEDIA_AUDIO,
    INTERFACE,
}

@Immutable
internal data class SettingsFeatureEntry(
    val id: String,
    val category: SettingsCategory,
    val icon: ImageVector,
    val title: String,
    val description: String,
    val keywords: List<String> = emptyList(),
    val isMainEntry: Boolean = false,
    val badgeText: String? = null,
    val isDisabled: Boolean = false,
    val onClick: () -> Unit,
) {
    val normalizedTitle: String by lazy(LazyThreadSafetyMode.NONE) { normalizeSearchText(title) }
    val titleWords: List<String> by lazy(LazyThreadSafetyMode.NONE) { normalizedTitle.split(WHITESPACE_REGEX) }
    val normalizedDescription: String by lazy(LazyThreadSafetyMode.NONE) { normalizeSearchText(description) }
    val normalizedKeywords: List<String> by lazy(LazyThreadSafetyMode.NONE) { keywords.map(::normalizeSearchText) }
}

private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")
private val WHITESPACE_REGEX = Regex("\\s+")

internal fun normalizeSearchText(text: String): String {
    val decomposed = Normalizer.normalize(text.trim(), Normalizer.Form.NFD)
    return COMBINING_MARKS_REGEX.replace(decomposed, "").lowercase(Locale.ROOT)
}

internal fun filterSettingsFeatures(
    entries: List<SettingsFeatureEntry>,
    query: String,
): List<List<SettingsFeatureEntry>> {
    val normalizedQuery = normalizeSearchText(query)
    if (normalizedQuery.isBlank()) {
        return SettingsCategory.entries.mapNotNull { category ->
            entries.filter { it.category == category && it.isMainEntry }.takeIf { it.isNotEmpty() }
        }
    }

    val tokens = normalizedQuery.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()

    val scoredByCategory = linkedMapOf<SettingsCategory, MutableList<Pair<Int, SettingsFeatureEntry>>>()

    entries.forEach { entry ->
        val score = scoreEntry(entry, normalizedQuery, tokens)
        if (score > 0) {
            scoredByCategory.getOrPut(entry.category) { mutableListOf() }.add(score to entry)
        }
    }

    return scoredByCategory.values
        .map { scoredList ->
            val maxScore = scoredList.maxOf { it.first }
            val sortedEntries = scoredList
                .sortedWith(compareByDescending<Pair<Int, SettingsFeatureEntry>> { it.first }
                    .thenByDescending { it.second.isMainEntry })
                .map { it.second }
            maxScore to sortedEntries
        }
        .sortedByDescending { it.first }
        .map { it.second }
}

private fun scoreEntry(
    entry: SettingsFeatureEntry,
    fullQuery: String,
    tokens: List<String>,
): Int {
    val title = entry.normalizedTitle
    val titleWords = entry.titleWords
    val desc = entry.normalizedDescription
    val keywords = entry.normalizedKeywords

    val allTokensMatch = tokens.all { token ->
        title.contains(token) || desc.contains(token) || keywords.any { it.contains(token) }
    }
    if (!allTokensMatch) return 0

    var score = 0
    if (title == fullQuery) score += 100
    else if (title.startsWith(fullQuery)) score += 70
    else if (title.contains(fullQuery)) score += 45

    tokens.forEach { token ->
        when {
            titleWords.any { it.startsWith(token) } -> score += 25
            title.contains(token) -> score += 18
            keywords.any { it == token } -> score += 16
            keywords.any { it.startsWith(token) } -> score += 12
            desc.contains(token) -> score += 8
            else -> score += 5
        }
    }
    if (entry.isMainEntry) score += 2
    return score
}

@Composable
internal fun rememberSettingsFeatureCatalog(
    appModeDescription: String,
    profileDisplayName: String,
    canEditProfile: Boolean,
    availableUpdateVersion: String? = null,
    onNavigate: (SettingsSection) -> Unit,
    onManageAccounts: () -> Unit,
    onViewProfile: () -> Unit,
    onEditProfile: () -> Unit,
): List<SettingsFeatureEntry> {
    val context = LocalContext.current
    val showFeatureInDevelopment = LocalFeatureInDevelopmentSheet.current
    val dynamicIslandTitle = stringResource(R.string.dynamic_island_title)
    val inDevelopmentBadge = stringResource(R.string.feature_in_development_badge)
    val isVocalCapable = remember(context) { VocalDeviceAdvice.isDeviceCapable(context) }
    val updateBadge = availableUpdateVersion?.let {
        "${stringResource(R.string.app_update_available_title)} · $it"
    }
    return listOfNotNull(
        // ACCOUNT
        SettingsFeatureEntry(
            id = "app_mode",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.Tune,
            title = stringResource(R.string.app_mode_screen_title),
            description = appModeDescription,
            keywords = listOf("modo", "mode", "listening", "online", "local", "offline", "guest", "invitado", "youtube", "carpetas", "folders", "descargas", "downloads"),
            isMainEntry = false,
            onClick = { onNavigate(SettingsSection.AppModeSelection) },
        ),
        SettingsFeatureEntry(
            id = "manage_accounts",
            category = SettingsCategory.ACCOUNT,
            icon = Icons.Rounded.ManageAccounts,
            title = stringResource(R.string.accounts_manage_short),
            description = stringResource(R.string.accounts_settings_desc),
            keywords = listOf("cuentas", "cuenta", "accounts", "account", "google", "youtube", "sesion", "login", "logout", "guest", "invitado"),
            isMainEntry = false,
            onClick = onManageAccounts,
        ),
        SettingsFeatureEntry(
            id = "view_profile",
            category = SettingsCategory.ACCOUNT,
            icon = Icons.Rounded.AccountCircle,
            title = stringResource(R.string.accounts_manager_view_profile),
            description = profileDisplayName,
            keywords = listOf("perfil", "profile", "estadisticas", "stats", "favoritas", "likes", "reproducciones", "playlists"),
            onClick = onViewProfile,
        ),
        if (canEditProfile) {
            SettingsFeatureEntry(
                id = "edit_profile",
                category = SettingsCategory.ACCOUNT,
                icon = Icons.Rounded.Edit,
                title = stringResource(R.string.profile_action_edit_local),
                description = profileDisplayName,
                keywords = listOf("editar", "edit", "perfil", "profile", "nombre", "username", "foto", "avatar", "caratula", "guest", "invitado"),
                onClick = onEditProfile,
            )
        } else {
            null
        },

        // GENERAL
        SettingsFeatureEntry(
            id = "general",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.Android,
            title = stringResource(R.string.settings_general_title),
            description = stringResource(R.string.settings_general_desc),
            keywords = listOf("general", "sistema", "system", "idioma", "language", "actualizaciones", "updates", "acerca", "about"),
            isMainEntry = true,
            badgeText = updateBadge,
            onClick = { onNavigate(SettingsSection.General) },
        ),
        SettingsFeatureEntry(
            id = "max_performance",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.Speed,
            title = stringResource(R.string.max_performance_title),
            description = stringResource(R.string.max_performance_desc),
            keywords = listOf("rendimiento", "performance", "hz", "fps", "fluidez", "bateria", "battery"),
            onClick = { onNavigate(SettingsSection.General) },
        ),
        SettingsFeatureEntry(
            id = "language",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.Translate,
            title = stringResource(R.string.interface_language_title),
            description = stringResource(R.string.interface_language_desc),
            keywords = listOf("idioma", "language", "espanol", "english", "ingles", "traducir", "locale"),
            onClick = { onNavigate(SettingsSection.Language) },
        ),
        SettingsFeatureEntry(
            id = "open_links",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.Link,
            title = stringResource(R.string.open_links_title),
            description = stringResource(R.string.open_links_desc),
            keywords = listOf("enlaces", "enlace", "links", "link", "youtube", "abrir", "open", "compartir", "share"),
            onClick = { onNavigate(SettingsSection.General) },
        ),
        SettingsFeatureEntry(
            id = "updates",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.SystemUpdate,
            title = stringResource(R.string.settings_check_updates_title),
            description = stringResource(R.string.settings_check_updates_desc),
            keywords = listOf("actualizacion", "actualizaciones", "update", "updates", "version", "nueva"),
            badgeText = updateBadge,
            onClick = { onNavigate(SettingsSection.General) },
        ),
        SettingsFeatureEntry(
            id = "about",
            category = SettingsCategory.GENERAL,
            icon = Icons.Rounded.Info,
            title = stringResource(R.string.settings_about_title),
            description = stringResource(R.string.settings_about_desc),
            keywords = listOf("acerca", "about", "info", "creditos", "telegram", "github", "version", "soundly"),
            onClick = { onNavigate(SettingsSection.General) },
        ),

        // MEDIA & AUDIO
        SettingsFeatureEntry(
            id = "soundly",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Audiotrack,
            title = stringResource(R.string.soundly_settings_title),
            description = stringResource(R.string.soundly_settings_desc),
            keywords = listOf(
                "soundly", "soundly cloud", "elise", "ia", "ai",
                "youtube music", "nube", "cloud", "inteligencia artificial",
                "gemini nano", "dj", "sesiones", "curva", "calidad", "quality",
            ),
            isMainEntry = true,
            onClick = { onNavigate(SettingsSection.Soundly) },
        ),
        SettingsFeatureEntry(
            id = "soundcloud_settings",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Outlined.Cloud,
            title = stringResource(R.string.soundcloud_settings_title),
            description = stringResource(R.string.soundcloud_settings_description),
            keywords = listOf(
                "soundly cloud", "soundly", "soundcloud", "youtube music", "nube", "cloud",
                "calidad", "quality", "audio", "video", "explícito", "explicit",
                "descargas", "downloads", "wifi", "historial", "history",
            ),
            isMainEntry = false,
            onClick = { onNavigate(SettingsSection.SoundCloud) },
        ),
        SettingsFeatureEntry(
            id = "soundly_core_ai",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.soundly_ai_title),
            description = stringResource(R.string.soundly_ai_subtitle),
            keywords = listOf(
                "elise", "asistente", "assistant", "ia", "ai", "inteligencia artificial",
                "gemini", "gemini nano", "aicore", "dj", "vibra", "sesion", "session",
                "curva", "energia", "cola", "queue", "voz", "voice", "microfono", "crossmix",
            ),
            isMainEntry = false,
            onClick = { onNavigate(SettingsSection.SoundlyCoreAi) },
        ),
        SettingsFeatureEntry(
            id = "storage_settings",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Storage,
            title = stringResource(R.string.storage_settings_title),
            description = stringResource(R.string.storage_settings_desc),
            keywords = listOf(
                "almacenamiento", "storage", "espacio", "space", "cache", "caché",
                "descargas", "downloads", "modelos", "models", "limpiar", "clear", "borrar", "memoria",
            ),
            isMainEntry = true,
            onClick = { onNavigate(SettingsSection.Storage) },
        ),
        SettingsFeatureEntry(
            id = "scan",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.FolderOpen,
            title = stringResource(R.string.settings_scan_title),
            description = stringResource(R.string.settings_scan_desc),
            keywords = listOf("escanear", "scan", "biblioteca", "library", "carpetas", "folders", "local", "mediastore", "whatsapp", "telegram"),
            isMainEntry = true,
            onClick = { onNavigate(SettingsSection.Scan) },
        ),
        SettingsFeatureEntry(
            id = "audio",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Headphones,
            title = stringResource(R.string.settings_audio_title),
            description = stringResource(R.string.settings_audio_desc),
            keywords = listOf("audio", "sonido", "sound", "reproduccion", "playback", "dac", "usb", "pcm"),
            isMainEntry = true,
            onClick = { onNavigate(SettingsSection.Audio) },
        ),
        SettingsFeatureEntry(
            id = "safe_playback",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.GppGood,
            title = stringResource(R.string.audio_safe_playback_title),
            description = stringResource(R.string.audio_safe_playback_desc),
            keywords = listOf("reproduccion segura", "safe playback", "oido", "hearing", "db", "decibelios", "volumen", "edad", "descanso"),
            onClick = { onNavigate(SettingsSection.SafePlayback) },
        ),
        SettingsFeatureEntry(
            id = "automix",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.automix_screen_title),
            description = stringResource(R.string.audio_automix_desc_off),
            keywords = listOf("automix", "auto mix", "crossmix", "crossfade", "mezcla", "dj", "bpm", "tempo", "transicion", "onnx", "intro", "voces", "vocals", "gapless", "lufs", "camelot", "armonico", "harmonic", "key-lock", "club", "festival", "chill", "purista", "stems", "isolator", "vinyl", "punto dj", "dj point", "momento", "50s", "inteligente"),
            onClick = { onNavigate(SettingsSection.AutoMix) },
        ),
        SettingsFeatureEntry(
            id = "vocal_removal",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.RecordVoiceOver,
            title = stringResource(R.string.vocal_studio_screen_title),
            description = stringResource(
                if (isVocalCapable) R.string.audio_vocal_removal_desc
                else R.string.audio_vocal_removal_device_unsupported
            ),
            keywords = listOf("quitar voz", "voz", "voces", "vocal", "vocals", "karaoke", "sing", "cantar", "instrumental", "modelos", "descargar", "ia", "ai", "mnn", "mdx", "estudio vocal", "anti-pitido", "pitido", "limpieza", "cache", "funciones de ia"),
            onClick = {
                onNavigate(if (isVocalCapable) SettingsSection.VocalRemoval else SettingsSection.Audio)
            },
        ),
        SettingsFeatureEntry(
            id = "equalizer",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.GraphicEq,
            title = stringResource(R.string.audio_equalizer_title),
            description = stringResource(R.string.audio_equalizer_desc),
            keywords = listOf("ecualizador", "equalizer", "eq", "bajos", "bass", "bandas", "frecuencias", "surround", "virtualizer", "mono"),
            onClick = { onNavigate(SettingsSection.Equalizer) },
        ),
        SettingsFeatureEntry(
            id = "audio_output_config",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Verified,
            title = stringResource(R.string.audio_output_config_title),
            description = stringResource(R.string.audio_output_config_desc),
            keywords = listOf("configuracion de salida", "output", "salida", "pure direct", "bit exact", "dac", "usb", "pcm", "float", "32-bit", "16-bit", "24-bit", "hi-res", "ldac", "aptx", "lhdc", "codec", "buffer", "latencia", "audiotrack", "pipeline", "linea de audio"),
            onClick = { onNavigate(SettingsSection.AudioOutput) },
        ),
        SettingsFeatureEntry(
            id = "connection",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Bluetooth,
            title = stringResource(R.string.audio_connection_features),
            description = stringResource(R.string.audio_connection_desc),
            keywords = listOf("conexion", "connection", "bluetooth", "audifonos", "dispositivos", "autoplay", "devices"),
            onClick = { onNavigate(SettingsSection.Connection) },
        ),
        SettingsFeatureEntry(
            id = "gapless",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Timer,
            title = stringResource(R.string.audio_gapless_title),
            description = stringResource(R.string.audio_gapless_desc),
            keywords = listOf("gapless", "sin pausas", "silencio", "pistas"),
            onClick = { onNavigate(SettingsSection.Audio) },
        ),
        SettingsFeatureEntry(
            id = "crossfade",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.SlowMotionVideo,
            title = stringResource(R.string.audio_crossfade_title),
            description = stringResource(R.string.audio_crossfade_desc),
            keywords = listOf("crossfade", "transicion", "fundido", "mezcla"),
            onClick = { onNavigate(SettingsSection.AutoMix) },
        ),
        SettingsFeatureEntry(
            id = "normalization",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.AutoMirrored.Rounded.VolumeUp,
            title = stringResource(R.string.audio_normalization_title),
            description = stringResource(R.string.audio_normalization_desc),
            keywords = listOf("normalizacion", "normalization", "volumen", "volume"),
            onClick = { onNavigate(SettingsSection.Audio) },
        ),
        SettingsFeatureEntry(
            id = "audio_focus",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Hearing,
            title = stringResource(R.string.audio_focus_title),
            description = stringResource(R.string.audio_focus_desc),
            keywords = listOf("focus", "foco", "pausar", "otras apps"),
            onClick = { onNavigate(SettingsSection.Audio) },
        ),
        SettingsFeatureEntry(
            id = "output_precision",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.GraphicEq,
            title = stringResource(R.string.audio_output_precision_title),
            description = stringResource(R.string.audio_output_precision_desc),
            keywords = listOf("pcm", "float", "32-bit", "16-bit", "hi-res", "salida", "precision"),
            onClick = { onNavigate(SettingsSection.AudioOutput) },
        ),
        SettingsFeatureEntry(
            id = "prefer_usb_dac",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Usb,
            title = stringResource(R.string.audio_prefer_usb_title),
            description = stringResource(R.string.audio_prefer_usb_desc),
            keywords = listOf("usb", "dac", "cable", "auriculares"),
            onClick = { onNavigate(SettingsSection.AudioOutput) },
        ),
        SettingsFeatureEntry(
            id = "mono_audio",
            category = SettingsCategory.MEDIA_AUDIO,
            icon = Icons.Rounded.Audiotrack,
            title = stringResource(R.string.audio_mono_title),
            description = stringResource(R.string.audio_mono_desc),
            keywords = listOf("mono", "estereo", "stereo", "canales", "ecualizador", "equalizer"),
            onClick = { onNavigate(SettingsSection.Equalizer) },
        ),

        // INTERFACE
        SettingsFeatureEntry(
            id = "interface",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Palette,
            title = stringResource(R.string.settings_interface_title),
            description = stringResource(R.string.settings_interface_desc),
            keywords = listOf("interfaz", "interface", "apariencia", "appearance", "ui", "personalizar"),
            isMainEntry = true,
            onClick = { onNavigate(SettingsSection.Interface) },
        ),
        SettingsFeatureEntry(
            id = "theme",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.ColorLens,
            title = stringResource(R.string.interface_theme_title),
            description = stringResource(R.string.theme_monochrome_desc),
            keywords = listOf("tema", "theme", "oscuro", "dark", "claro", "light", "monocromatico", "colores", "color", "material you", "m3", "dinamicos", "vivos"),
            onClick = { onNavigate(SettingsSection.Theme) },
        ),
        SettingsFeatureEntry(
            id = "visual_effects",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.visual_effects_title),
            description = stringResource(R.string.visual_effects_subtitle),
            keywords = listOf(
                "efectos", "visuales", "visual", "effects",
                "vidrio", "liquido", "liquid glass", "esmerilado", "frosted",
                "blur", "desenfoque", "esmerilado", "sombras", "shadows",
                "movimiento", "motion", "agsl", "mochi",
            ),
            onClick = { onNavigate(SettingsSection.VisualEffects) },
        ),
        SettingsFeatureEntry(
            id = "dynamic_colors",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.AutoAwesome,
            title = stringResource(R.string.interface_dynamic_colors_title),
            description = stringResource(R.string.interface_dynamic_colors_desc),
            keywords = listOf("colores dinamicos", "dynamic colors", "material you", "m3", "paleta", "monet", "vivos"),
            onClick = { onNavigate(SettingsSection.Theme) },
        ),
        SettingsFeatureEntry(
            id = "font",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.TextFields,
            title = stringResource(R.string.interface_section_font),
            description = stringResource(R.string.interface_font_soundly),
            keywords = listOf("fuente", "font", "tipografia", "letra", "nunito", "importar", "ttf", "otf", "personalizada"),
            onClick = { onNavigate(SettingsSection.FontSelection) },
        ),
        SettingsFeatureEntry(
            id = "navbar_style",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.ViewCarousel,
            title = stringResource(R.string.interface_navbar_style_title),
            description = stringResource(R.string.interface_navbar_style_desc),
            keywords = listOf("barra", "navegacion", "navbar", "navigation", "mochi", "blur", "esmerilado", "liquid glass", "vidrio"),
            onClick = { onNavigate(SettingsSection.Interface) },
        ),
        SettingsFeatureEntry(
            id = "dynamic_island",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.AutoAwesome,
            title = dynamicIslandTitle,
            description = stringResource(R.string.dynamic_island_interface_desc),
            keywords = listOf("isla", "dinamica", "dynamic", "island", "ios", "camara", "cutout", "notch", "mochi", "esmerilado", "liquid glass", "accesibilidad", "global", "overlay", "pildora"),
            badgeText = inDevelopmentBadge,
            isDisabled = true,
            onClick = {
                showFeatureInDevelopment(
                    FeatureInDevelopmentRequest(
                        featureName = dynamicIslandTitle,
                        icon = Icons.Rounded.AutoAwesome,
                    )
                )
            },
        ),
        SettingsFeatureEntry(
            id = "enable_home",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Home,
            title = stringResource(R.string.interface_enable_home_title),
            description = stringResource(R.string.interface_enable_home_desc),
            keywords = listOf("inicio", "home", "pestana", "tab"),
            onClick = { onNavigate(SettingsSection.Interface) },
        ),
        SettingsFeatureEntry(
            id = "customize_home",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.DashboardCustomize,
            title = stringResource(R.string.interface_customize_home_title),
            description = stringResource(R.string.interface_customize_home_desc),
            keywords = listOf("inicio", "home", "secciones", "orden", "estilos", "ocultar", "cloud", "local", "subtitulos", "albumes clasicos"),
            onClick = { onNavigate(SettingsSection.Home) },
        ),
        SettingsFeatureEntry(
            id = "player",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.PlayCircle,
            title = stringResource(R.string.interface_player_title),
            description = stringResource(R.string.interface_player_desc),
            keywords = listOf("reproductor", "player", "clasico", "moderno", "vinilo", "vinyl", "plano", "pantalla completa"),
            onClick = { onNavigate(SettingsSection.Player) },
        ),
        SettingsFeatureEntry(
            id = "player_animations",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Animation,
            title = stringResource(R.string.player_animation_title),
            description = stringResource(R.string.player_animation_desc),
            keywords = listOf("animacion", "animaciones", "animations", "velocidad", "expansion", "elevacion"),
            onClick = { onNavigate(SettingsSection.PlayerAnimations) },
        ),
        SettingsFeatureEntry(
            id = "player_style",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Palette,
            title = stringResource(R.string.player_style_title),
            description = stringResource(R.string.player_style_desc),
            keywords = listOf("estilo", "style", "progreso", "progressbar", "wave", "wavy", "caratula", "artwork", "carrusel", "carousel", "video", "marquesina", "centrar", "letras", "lyrics", "previsualizacion", "preview", "pantalla completa", "full screen", "portada"),
            onClick = { onNavigate(SettingsSection.PlayerStyle) },
        ),
        SettingsFeatureEntry(
            id = "full_bleed_artwork",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Fullscreen,
            title = stringResource(R.string.settings_full_bleed_artwork_title),
            description = stringResource(R.string.settings_full_bleed_artwork_desc),
            keywords = listOf("caratula", "portada", "pantalla completa", "full screen", "cover", "moderno", "modern", "cuadrada", "bitchord"),
            onClick = { onNavigate(SettingsSection.PlayerStyle) },
        ),
        SettingsFeatureEntry(
            id = "mini_player",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.PictureInPicture,
            title = stringResource(R.string.interface_mini_player_title),
            description = stringResource(R.string.interface_mini_player_desc),
            keywords = listOf("mini", "minirreproductor", "mini player", "deslizar", "swipe", "grosor", "anterior"),
            onClick = { onNavigate(SettingsSection.MiniPlayer) },
        ),
        SettingsFeatureEntry(
            id = "lyrics",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Lyrics,
            title = stringResource(R.string.interface_lyrics_title),
            description = stringResource(R.string.interface_lyrics_desc),
            keywords = listOf("letras", "lyrics", "karaoke", "agsl", "fondo animado", "escritura", "traduccion", "traducir", "translate", "fuentes", "velocidad"),
            onClick = { onNavigate(SettingsSection.Lyrics) },
        ),
        SettingsFeatureEntry(
            id = "artist_animated",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Movie,
            title = stringResource(R.string.interface_artist_animated_title),
            description = stringResource(R.string.interface_artist_animated_desc),
            keywords = listOf("artista", "artist", "portada animada", "motion", "apple"),
            onClick = { onNavigate(SettingsSection.Interface) },
        ),
        SettingsFeatureEntry(
            id = "artist_logo",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Draw,
            title = stringResource(R.string.interface_artist_logo_title),
            description = stringResource(R.string.interface_artist_logo_desc),
            keywords = listOf("logo", "artista", "artist", "rotulo"),
            onClick = { onNavigate(SettingsSection.Interface) },
        ),
        SettingsFeatureEntry(
            id = "artist_signature",
            category = SettingsCategory.INTERFACE,
            icon = Icons.Rounded.Gesture,
            title = stringResource(R.string.interface_signature_title),
            description = stringResource(R.string.interface_signature_desc),
            keywords = listOf("firma", "signature", "artista", "artist", "api"),
            onClick = { onNavigate(SettingsSection.Interface) },
        ),
    )
}
