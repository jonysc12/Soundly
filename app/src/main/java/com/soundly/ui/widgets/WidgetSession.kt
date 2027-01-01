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
import com.soundly.data.repository.MiniPlayerStyle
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
                listOf(theme, dyn, seed, shape, mini)
            }

            combine(sessionFlow, profileFlow, styleFlow) { session, profiles, styles ->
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
                    themeMode = styles[0] as ThemeMode,
                    dynamicColors = styles[1] as Boolean,
                    seedColor = styles[2] as Int,
                    artworkShape = styles[3] as ArtworkShape,
                    miniStyle = styles[4] as MiniPlayerStyle,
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
