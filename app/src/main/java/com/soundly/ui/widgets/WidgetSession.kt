package com.soundly.ui.widgets

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.util.UnstableApi
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.R
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.ArtworkShape
import com.soundly.data.repository.FontMode
import com.soundly.data.repository.LyricsStyle
import com.soundly.data.repository.MiniPlayerStyle
import com.soundly.data.repository.PlayerType
import com.soundly.data.repository.ProfileScopeResolver
import com.soundly.data.repository.ThemeMode
import com.soundly.data.repository.UserSettingsRepository
import com.soundly.inicio.data.ProfilePreferences
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

internal enum class WidgetSessionKind {
    OFFLINE,
    GUEST,
    YOUTUBE_ACCOUNT,
}

internal data class WidgetSessionState(
    val kind: WidgetSessionKind = WidgetSessionKind.OFFLINE,
    val profileScope: String = "offline",
    val displayName: String = "",
    val modeLabel: String = "",
    val avatarBitmap: Bitmap? = null,
    val isDark: Boolean = true,
    val seedColor: Int = 0,
    val dynamicColors: Boolean = false,
    val artworkShape: ArtworkShape = ArtworkShape.DEFAULT,
    val miniPlayerStyle: MiniPlayerStyle = MiniPlayerStyle.BLUR,
    val onlineFolderNavEnabled: Boolean = true,
    val loadedAtMs: Long = 0L,
    val playerType: PlayerType = PlayerType.MODERN,
    val lyricsStyle: LyricsStyle = LyricsStyle.STANDARD,
    val fonts: WidgetFonts = WidgetFonts.System,
    val vividColors: Boolean = true,
) {
    val isOnline: Boolean get() = kind != WidgetSessionKind.OFFLINE
    val isYouTubeSignedIn: Boolean get() = kind == WidgetSessionKind.YOUTUBE_ACCOUNT
}

@UnstableApi
internal object WidgetSessionLoader {
    private const val TAG = "WidgetSessionLoader"
    private const val CACHE_TTL_MS = 10_000L

    private val mutex = Mutex()

    @Volatile
    private var cached: WidgetSessionState? = null

    fun peek(): WidgetSessionState? = cached

    fun invalidate() {
        cached = null
    }

    suspend fun load(context: Context, forceRefresh: Boolean = false): WidgetSessionState =
        withContext(Dispatchers.IO) {
            val existing = cached
            if (!forceRefresh && existing != null && System.currentTimeMillis() - existing.loadedAtMs < CACHE_TTL_MS) {
                return@withContext existing
            }
            mutex.withLock {
                val rechecked = cached
                if (!forceRefresh && rechecked != null && System.currentTimeMillis() - rechecked.loadedAtMs < CACHE_TTL_MS) {
                    return@withLock rechecked
                }
                val appCtx = context.applicationContext
                val ep = EntryPointAccessors.fromApplication(appCtx, WidgetEntryPoint::class.java)
                val settings = ep.userSettingsRepository()
                val state = resolve(appCtx, settings)
                cached = state
                state
            }
        }

    private suspend fun resolve(context: Context, settings: UserSettingsRepository): WidgetSessionState {
        val appMode = runCatching { settings.appModeFlow.first() }.getOrDefault(AppMode.ONLINE)
        val activeAccount = runCatching { settings.activeYouTubeAccountFlow.first() }.getOrNull()
        val cookies = runCatching { settings.youtubeCookiesFlow.first() }.getOrNull()
        val onlineFolders = runCatching { settings.onlineFolderNavEnabledFlow.first() }.getOrDefault(true)

        val kind = when {
            appMode == AppMode.OFFLINE -> WidgetSessionKind.OFFLINE
            activeAccount != null && !cookies.isNullOrBlank() -> WidgetSessionKind.YOUTUBE_ACCOUNT
            else -> WidgetSessionKind.GUEST
        }

        val scope = ProfileScopeResolver.resolveActiveScope(appMode, activeAccount?.id)

        val (rawName, avatarModel) = when (kind) {
            WidgetSessionKind.OFFLINE -> {
                val (localName, localUri, _) = runCatching {
                    ProfilePreferences.getProfileFlow(context).first()
                }.getOrDefault(Triple("", null, 0L))
                localName.ifBlank { context.getString(R.string.app_name) } to localUri
            }
            WidgetSessionKind.GUEST -> {
                val (guestName, guestUri, _) = runCatching {
                    ProfilePreferences.getGuestProfileFlow(context).first()
                }.getOrDefault(Triple("", null, 0L))
                guestName.ifBlank { context.getString(R.string.widget_mode_guest) } to guestUri
            }
            WidgetSessionKind.YOUTUBE_ACCOUNT -> {
                val name = activeAccount?.name?.takeIf { it.isNotBlank() } ?: "YouTube Music"
                val avatar = activeAccount?.avatarUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse)
                name to avatar
            }
        }

        val modeLabel = when (kind) {
            WidgetSessionKind.OFFLINE -> context.getString(R.string.widget_mode_offline)
            WidgetSessionKind.GUEST -> context.getString(R.string.widget_mode_guest)
            WidgetSessionKind.YOUTUBE_ACCOUNT -> context.getString(R.string.widget_mode_yt)
        }

        val themeMode = runCatching { settings.themeModeFlow.first() }.getOrDefault(ThemeMode.SYSTEM)
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val isDark = when (themeMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemDark
        }
        val dynamicColors = runCatching { settings.dynamicColorsEnabledFlow.first() }.getOrDefault(false)
        val seedColor = runCatching { settings.m3SeedColorFlow.first() }.getOrDefault(0)
        val artworkShape = runCatching { settings.artworkShapeFlow.first() }.getOrDefault(ArtworkShape.DEFAULT)
        val miniStyle = runCatching { settings.miniPlayerStyleFlow.first() }.getOrDefault(MiniPlayerStyle.BLUR)
        val playerType = runCatching { settings.playerTypeFlow.first() }.getOrDefault(PlayerType.MODERN)
        val lyricsStyle = runCatching { settings.lyricsStyleFlow.first() }.getOrDefault(LyricsStyle.STANDARD)
        val themeSnapshot = settings.themeState.value
        val fontMode = runCatching { settings.fontModeFlow.first() }.getOrDefault(themeSnapshot.fontMode)
        val customFontVersion = if (fontMode == FontMode.CUSTOM) {
            themeSnapshot.customFontVersion.takeIf { it > 0L }
                ?: runCatching { File(context.filesDir, "fonts/custom_font.ttf").lastModified() }.getOrDefault(0L)
        } else {
            0L
        }
        val fonts = WidgetFonts.load(context, fontMode, customFontVersion)

        val avatarBmp = avatarModel?.let { decodeAvatar(context, it) }

        return WidgetSessionState(
            kind = kind,
            profileScope = scope,
            displayName = rawName,
            modeLabel = modeLabel,
            avatarBitmap = avatarBmp,
            isDark = isDark,
            seedColor = seedColor,
            dynamicColors = dynamicColors,
            artworkShape = artworkShape,
            miniPlayerStyle = miniStyle,
            onlineFolderNavEnabled = onlineFolders,
            loadedAtMs = System.currentTimeMillis(),
            playerType = playerType,
            lyricsStyle = lyricsStyle,
            fonts = fonts,
            vividColors = themeSnapshot.vividColors,
        )
    }

    private suspend fun decodeAvatar(context: Context, uri: Uri): Bitmap? {
        return try {
            val req = ImageRequest.Builder(context)
                .data(uri)
                .size(96, 96)
                .allowHardware(false)
                .build()
            val res = context.imageLoader.execute(req)
            if (res is SuccessResult) res.drawable.toBitmap() else null
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.d(TAG, "Skipping widget avatar $uri: ${e.message}")
            null
        }
    }
}

/**
 * Watches Soundly's active session, profile, and theme preferences and refreshes active
 * widgets automatically whenever the user switches account, mode, avatar, theme, or artwork shape.
 * Zero work when no widget is placed on the launcher.
 */
@Singleton
@UnstableApi
class WidgetSessionSync @Inject constructor(
    @ApplicationContext private val context: Context,
    private val userSettingsRepository: UserSettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)

    private data class StylePrefs(
        val themeMode: ThemeMode,
        val dynamicColors: Boolean,
        val seedColor: Int,
        val artworkShape: ArtworkShape,
        val miniStyle: MiniPlayerStyle,
    )

    private data class TypographyAndPlayerPrefs(
        val fontMode: FontMode,
        val customFontVersion: Long,
        val vividColors: Boolean,
        val playerType: PlayerType,
        val lyricsStyle: LyricsStyle,
    )

    private data class SyncSignature(
        val appMode: AppMode,
        val activeAccountId: String?,
        val accountName: String?,
        val accountAvatar: String?,
        val localName: String,
        val localAvatarUpdated: Long,
        val guestName: String,
        val guestAvatarUpdated: Long,
        val themeMode: ThemeMode,
        val dynamicColors: Boolean,
        val seedColor: Int,
        val artworkShape: ArtworkShape,
        val miniStyle: MiniPlayerStyle,
        val fontMode: FontMode,
        val customFontVersion: Long,
        val vividColors: Boolean,
        val playerType: PlayerType,
        val lyricsStyle: LyricsStyle,
    )

    fun ensureStarted() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            delay(1_800)
            WidgetPresence.refreshFromSystem(context)
            val sessionFlow = combine(
                userSettingsRepository.appModeFlow,
                userSettingsRepository.activeCloudAccountIdFlow,
                userSettingsRepository.activeYouTubeAccountFlow,
            ) { mode, activeId, acc -> Triple(mode, activeId, acc) }

            val profileFlow = combine(
                ProfilePreferences.getProfileFlow(context),
                ProfilePreferences.getGuestProfileFlow(context),
            ) { local, guest -> local to guest }

            val styleFlow = combine(
                userSettingsRepository.themeModeFlow,
                userSettingsRepository.dynamicColorsEnabledFlow,
                userSettingsRepository.m3SeedColorFlow,
                userSettingsRepository.artworkShapeFlow,
                userSettingsRepository.miniPlayerStyleFlow,
            ) { theme, dyn, seed, shape, mini ->
                StylePrefs(theme, dyn, seed, shape, mini)
            }

            val themeExtrasFlow = userSettingsRepository.themeState
                .map { it.customFontVersion to it.vividColors }
                .distinctUntilChanged()

            val typographyAndPlayerFlow = combine(
                userSettingsRepository.fontModeFlow,
                themeExtrasFlow,
                userSettingsRepository.playerTypeFlow,
                userSettingsRepository.lyricsStyleFlow,
            ) { fontMode, (fontVersion, vividColors), playerType, lyricsStyle ->
                TypographyAndPlayerPrefs(fontMode, fontVersion, vividColors, playerType, lyricsStyle)
            }

            combine(sessionFlow, profileFlow, styleFlow, typographyAndPlayerFlow) { session, profiles, styles, extra ->
                val (mode, activeId, acc) = session
                val (local, guest) = profiles
                SyncSignature(
                    appMode = mode,
                    activeAccountId = activeId,
                    accountName = acc?.name,
                    accountAvatar = acc?.avatarUrl,
                    localName = local.first,
                    localAvatarUpdated = local.third,
                    guestName = guest.first,
                    guestAvatarUpdated = guest.third,
                    themeMode = styles.themeMode,
                    dynamicColors = styles.dynamicColors,
                    seedColor = styles.seedColor,
                    artworkShape = styles.artworkShape,
                    miniStyle = styles.miniStyle,
                    fontMode = extra.fontMode,
                    customFontVersion = extra.customFontVersion,
                    vividColors = extra.vividColors,
                    playerType = extra.playerType,
                    lyricsStyle = extra.lyricsStyle,
                )
            }
                .distinctUntilChanged()
                .collect {
                    if (!WidgetPresence.isInitialized()) {
                        WidgetPresence.refreshFromSystem(context)
                    }
                    WidgetSessionLoader.invalidate()
                    WidgetCatalogLoader.invalidate()
                    WidgetArtRenderer.clearCache()
                    val hasPlayer = WidgetPresence.hasWidgetsCached()
                    val hasCatalog = WidgetPresence.hasCatalogWidgetsCached()
                    if (!hasPlayer && !hasCatalog) return@collect
                    // Small settle so DataStore + CloudSessionSync cookies update before reloading.
                    delay(250)
                    val ep = EntryPointAccessors.fromApplication(context, WidgetEntryPoint::class.java)
                    if (hasPlayer) {
                        syncPlayerWidgetsSnapshot(context, ep.playbackManager())
                    }
                    if (hasCatalog) {
                        WidgetCatalogLoader.refreshAllCatalogWidgets(context, forceReload = true)
                    }
                }
        }
    }
}
