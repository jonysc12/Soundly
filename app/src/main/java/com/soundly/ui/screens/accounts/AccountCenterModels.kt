package com.soundly.ui.screens.accounts

import android.net.Uri
import androidx.compose.runtime.Immutable
import com.soundly.cloud.YouTubeProfile
import com.soundly.data.local.PlayHistoryEntity
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.PROFILE_SCOPE_GUEST
import com.soundly.data.repository.PROFILE_SCOPE_OFFLINE
import com.soundly.data.repository.SavedYouTubeAccount
import com.soundly.data.repository.TrackVibeFeatures

/** Identifica qué cuenta o perfil se está inspeccionando en [UserProfileScreen]. */
sealed interface AccountProfileTarget {
    /** Cuenta autenticada de YouTube Music (o null si no hay sesión iniciada aún). */
    data class YouTubeAccount(val accountId: String?) : AccountProfileTarget
    data object Guest : AccountProfileTarget
    data object Offline : AccountProfileTarget
}

/** Qué contenido del perfil se abre al tocar una fila. */
enum class ProfileContentKind {
    PLAYS,
    LIKES,
    PLAYLISTS,
    PEOPLE,
    LOCAL_SONGS,
}

/** Destino interno de navegación dentro de [AccountCenterActivity]. */
sealed interface AccountCenterRoute {
    data object Manager : AccountCenterRoute
    data class Profile(val target: AccountProfileTarget) : AccountCenterRoute
    data class Detail(val target: AccountProfileTarget, val destination: AccountDetailDestination) : AccountCenterRoute
    data class Content(
        val target: AccountProfileTarget,
        val kind: ProfileContentKind,
    ) : AccountCenterRoute
}

internal val AccountCenterRoute.profileTarget: AccountProfileTarget?
    get() = when (this) {
        AccountCenterRoute.Manager -> null
        is AccountCenterRoute.Profile -> target
        is AccountCenterRoute.Content -> target
        is AccountCenterRoute.Detail -> target
    }

sealed interface AccountDetailDestination {
    data class Playlist(val playlist: com.soundly.data.model.Playlist) : AccountDetailDestination
    data class Artist(
        val localId: Long = 0L,
        val cloudId: String? = null,
        val name: String? = null,
        val thumbnailUrl: String? = null,
        val url: String? = null,
    ) : AccountDetailDestination
    data class Album(
        val localId: Long = 0L,
        val cloudId: String? = null,
        val title: String? = null,
        val artist: String? = null,
        val thumbnailUrl: String? = null,
    ) : AccountDetailDestination
}

@Immutable
data class UserProfileStats(
    val totalPlays: Int = 0,
    val uniquePlayedTracks: Int = 0,
    val favoriteSongsCount: Int = 0,
    val favoriteArtistsCount: Int = 0,
    val playlistsCount: Int = 0,
    val subscriptionsCount: Int = 0,
    val localSongsCount: Int = 0,
    val localAlbumsCount: Int = 0,
    val topArtists: List<String> = emptyList(),
    val targetVibe: TrackVibeFeatures? = null,
    val hasPersonalTasteData: Boolean = false,
)

@Immutable
data class AccountCenterUiState(
    val contentTarget: AccountProfileTarget? = null,
    val isPlaylistsLoading: Boolean = false,
    val isProfileLoading: Boolean = true,
    val appMode: AppMode = AppMode.ONLINE,
    val cloudEnabled: Boolean = true,
    val isGuestMode: Boolean = false,
    val savedAccounts: List<SavedYouTubeAccount> = emptyList(),
    val activeAccountId: String? = null,
    val activeYtProfile: YouTubeProfile? = null,
    val localUsername: String = "",
    val localAvatarUri: Uri? = null,
    val localLastUpdated: Long = 0L,
    val guestUsername: String = "",
    val guestAvatarUri: Uri? = null,
    val guestLastUpdated: Long = 0L,
    val localSongsCount: Int = 0,
    val stats: UserProfileStats = UserProfileStats(),
    val recentTracks: List<Song> = emptyList(),
    val topTracks: List<Song> = emptyList(),
    val favoriteSongs: List<Song> = emptyList(),
    val playlists: List<com.soundly.data.model.Playlist> = emptyList(),
    val subscriptions: List<ArtistSubscription> = emptyList(),
    val librarySongs: List<Song> = emptyList(),
)

/** Do not render the previous profile while the new scoped flows are loading. */
internal fun AccountCenterUiState.forProfile(target: AccountProfileTarget): AccountCenterUiState =
    if (contentTarget == target) this else copy(
        isProfileLoading = true,
        stats = UserProfileStats(),
        recentTracks = emptyList(),
        topTracks = emptyList(),
        favoriteSongs = emptyList(),
        playlists = emptyList(),
        subscriptions = emptyList(),
    )

/**
 * Serializa y resuelve extras de Intent para abrir directamente la gestión de cuentas o
 * el perfil detallado de una cuenta específica desde el pop-up flotante.
 */
object AccountProfileTargetCodec {
    const val EXTRA_START_MODE = "account_center_start"
    const val EXTRA_PROFILE_KIND = "profile_kind"
    const val EXTRA_ACCOUNT_ID = "profile_account_id"

    const val START_MANAGE = "manage"
    const val START_PROFILE = "profile"

    const val KIND_YOUTUBE = "yt"
    const val KIND_GUEST = "guest"
    const val KIND_OFFLINE = "offline"

    fun encodeKind(target: AccountProfileTarget): String = when (target) {
        is AccountProfileTarget.YouTubeAccount -> KIND_YOUTUBE
        AccountProfileTarget.Guest -> KIND_GUEST
        AccountProfileTarget.Offline -> KIND_OFFLINE
    }

    fun decodeTarget(kind: String?, accountId: String?): AccountProfileTarget = when (kind) {
        KIND_GUEST -> AccountProfileTarget.Guest
        KIND_OFFLINE -> AccountProfileTarget.Offline
        KIND_YOUTUBE -> AccountProfileTarget.YouTubeAccount(accountId?.takeIf { it.isNotBlank() })
        else -> AccountProfileTarget.Guest
    }

    fun decodeStartRoute(
        startMode: String?,
        kind: String?,
        accountId: String?,
    ): AccountCenterRoute = if (startMode == START_PROFILE && !kind.isNullOrBlank()) {
        AccountCenterRoute.Profile(decodeTarget(kind, accountId))
    } else {
        AccountCenterRoute.Manager
    }

    /** Devuelve la clave de aislamiento en Room/DataStore para [target] (o null si no hay sesión YT). */
    fun scopeKeyFor(target: AccountProfileTarget): String? = when (target) {
        is AccountProfileTarget.YouTubeAccount -> target.accountId?.takeIf { it.isNotBlank() }
        AccountProfileTarget.Guest -> PROFILE_SCOPE_GUEST
        AccountProfileTarget.Offline -> PROFILE_SCOPE_OFFLINE
    }
}

/** Construye métricas puras de usuario combinando historial Room, biblioteca y perfil de gustos. */
object UserProfileStatsBuilder {
    fun build(
        playHistory: List<PlayHistoryEntity>,
        favoriteSongIds: Set<Long>,
        favoriteArtistIds: Set<Long>,
        playlistsCount: Int,
        subscriptions: List<ArtistSubscription>,
        localSongsCount: Int,
        localAlbumsCount: Int,
        tasteProfile: LocalTasteProfile,
    ): UserProfileStats = UserProfileStats(
        totalPlays = playHistory.sumOf { it.playCount.coerceAtLeast(0) },
        uniquePlayedTracks = playHistory.size,
        favoriteSongsCount = favoriteSongIds.size,
        favoriteArtistsCount = favoriteArtistIds.size,
        playlistsCount = playlistsCount.coerceAtLeast(0),
        subscriptionsCount = subscriptions.size,
        localSongsCount = localSongsCount.coerceAtLeast(0),
        localAlbumsCount = localAlbumsCount.coerceAtLeast(0),
        topArtists = tasteProfile.topArtistsRanked.take(5),
        targetVibe = tasteProfile.targetVibe,
        hasPersonalTasteData = tasteProfile.hasPersonalData,
    )
}
