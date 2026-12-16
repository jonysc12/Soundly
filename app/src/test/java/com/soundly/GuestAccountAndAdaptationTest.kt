package com.soundly

import com.soundly.cloud.CloudHomeItem
import com.soundly.cloud.CloudHomeSection
import com.soundly.cloud.ResultType
import com.soundly.cloud.YouTubeProfile
import com.soundly.data.local.PlayHistoryEntity
import com.soundly.data.model.Song
import com.soundly.data.repository.AppMode
import com.soundly.data.repository.ArtistSubscription
import com.soundly.data.repository.CatalogAdaptationScorer
import com.soundly.data.repository.LocalTasteProfile
import com.soundly.data.repository.MoodFilterKind
import com.soundly.data.repository.PROFILE_SCOPE_GUEST
import com.soundly.data.repository.PROFILE_SCOPE_OFFLINE
import com.soundly.data.repository.ProfileScopeResolver
import com.soundly.data.repository.SavedYouTubeAccountCodec
import com.soundly.data.repository.TrackVibeFeatures
import com.soundly.data.repository.subscriptionScopeKeyName
import com.soundly.feature.search.SearchMode
import com.soundly.feature.search.defaultSearchModeFor
import com.soundly.feature.search.orderedSearchModesFor
import com.soundly.ui.screens.accounts.AccountCenterRoute
import com.soundly.ui.screens.accounts.AccountProfileTarget
import com.soundly.ui.screens.accounts.AccountProfileTargetCodec
import com.soundly.ui.screens.accounts.UserProfileStatsBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuestAccountAndAdaptationTest {

    @Test
    fun searchModePills_orderMatchesAppMode() {
        assertEquals(
            listOf(SearchMode.ONLINE, SearchMode.OFFLINE),
            orderedSearchModesFor(AppMode.ONLINE),
        )
        assertEquals(
            listOf(SearchMode.OFFLINE, SearchMode.ONLINE),
            orderedSearchModesFor(AppMode.OFFLINE),
        )
        assertEquals(SearchMode.ONLINE, defaultSearchModeFor(AppMode.ONLINE, isCloudEnabled = true))
        assertEquals(SearchMode.OFFLINE, defaultSearchModeFor(AppMode.OFFLINE, isCloudEnabled = true))
        assertEquals(SearchMode.OFFLINE, defaultSearchModeFor(AppMode.ONLINE, isCloudEnabled = false))
    }

    @Test
    fun multiAccountCodec_roundTripsAndDeduplicatesAccounts() {
        val profileA = YouTubeProfile(name = "Ana", avatarUrl = "https://img/a.jpg", email = "ana@example.com")
        val profileB = YouTubeProfile(name = "Luis", avatarUrl = "https://img/b.jpg", email = "luis@example.com")

        val (list1, accA) = SavedYouTubeAccountCodec.upsertAccount(emptyList(), profileA, "SAPISID=aaa; SID=1", now = 100L)
        val (list2, accB) = SavedYouTubeAccountCodec.upsertAccount(list1, profileB, "SAPISID=bbb; SID=2", now = 200L)
        assertEquals(2, list2.size)
        assertEquals(accB.id, list2.first().id)

        // Updating account A refreshes its cookies and moves it to top without duplicating.
        val (list3, refreshedA) = SavedYouTubeAccountCodec.upsertAccount(list2, profileA, "SAPISID=aaa2; SID=1", now = 300L)
        assertEquals(2, list3.size)
        assertEquals(accA.id, refreshedA.id)
        assertEquals("SAPISID=aaa2; SID=1", list3.first().cookies)

        val decoded = SavedYouTubeAccountCodec.decode(SavedYouTubeAccountCodec.encode(list3))
        assertEquals(list3, decoded)
    }

    @Test
    fun multiAccountCodec_onlyUpdatesProfileForMatchingSession() {
        val profileA = YouTubeProfile("Ana", "https://img/a.jpg", "@ana")
        val profileB = YouTubeProfile("Luis", "https://img/b.jpg", "@luis")
        val (initial, accountB) = SavedYouTubeAccountCodec.upsertAccount(emptyList(), null, "SAPISID=bbb", now = 100)
        val (accounts, accountA) = SavedYouTubeAccountCodec.upsertAccount(initial, profileA, "SAPISID=aaa", now = 200)

        val wrongSession = SavedYouTubeAccountCodec.updateProfile(accounts, accountA.id, accountB.cookies, profileB)
        assertEquals(accounts, wrongSession)

        val refreshed = SavedYouTubeAccountCodec.updateProfile(accounts, accountB.id, accountB.cookies, profileB)
        assertEquals(
            listOf(accountA, accountB.copy(name = profileB.name, avatarUrl = profileB.avatarUrl, email = profileB.email)),
            refreshed,
        )
    }

    @Test
    fun catalogAdaptation_prioritizesLikedArtistsMoodAndSuppressesSkips() {
        val favoriteSong = Song(
            id = 1L,
            title = "Midnight Chill",
            artist = "Nujabes",
            artistId = 10L,
            album = "Modal Soul",
            albumId = 100L,
            dateAdded = 1000L,
            duration = 210_000L,
            path = "/music/1.mp3",
        )
        val workoutSong = Song(
            id = 2L,
            title = "Turbo Sprint",
            artist = "Carpenter Brut",
            artistId = 11L,
            album = "Trilogy",
            albumId = 101L,
            dateAdded = 1000L,
            duration = 190_000L,
            path = "/music/2.mp3",
        )
        val skippedSong = Song(
            id = 3L,
            title = "Skipped Noise",
            artist = "Noise Band",
            artistId = 12L,
            album = "X",
            albumId = 102L,
            dateAdded = 1000L,
            duration = 180_000L,
            path = "/music/3.mp3",
        )
        val vibes = mapOf(
            1L to TrackVibeFeatures(bpm = 84f, energy = 0.25f, danceability = 0.45f, brightness = 0.35f, bassWeight = 0.4f, minor = false),
            2L to TrackVibeFeatures(bpm = 136f, energy = 0.95f, danceability = 0.85f, brightness = 0.8f, bassWeight = 0.9f, minor = true),
        )
        val profile = LocalTasteProfile(
            artistScores = mapOf("nujabes" to 5.0f),
            suppressedSongIds = setOf(3L),
            favoriteArtistNames = setOf("nujabes"),
            topArtistsRanked = listOf("nujabes"),
            hasPersonalData = true,
        )

        val relaxRecs = CatalogAdaptationScorer.selectAdaptiveLocalRecommendations(
            allSongs = listOf(skippedSong, workoutSong, favoriteSong),
            profile = profile,
            recentIds = emptySet(),
            vibeLookup = { vibes[it.id] },
            mood = MoodFilterKind.RELAX,
            limit = 3,
        )
        assertFalse(relaxRecs.any { it.id == 3L })
        assertEquals(1L, relaxRecs.first().id)

        val workoutProfile = LocalTasteProfile(hasPersonalData = false)
        val workoutRecs = CatalogAdaptationScorer.selectAdaptiveLocalRecommendations(
            allSongs = listOf(favoriteSong, workoutSong),
            profile = workoutProfile,
            recentIds = emptySet(),
            vibeLookup = { vibes[it.id] },
            mood = MoodFilterKind.WORKOUT,
            limit = 2,
        )
        assertEquals(2L, workoutRecs.first().id)

        val guestCloudSections = listOf(
            CloudHomeSection(
                title = "Generic Charts",
                items = listOf(
                    CloudHomeItem(id = "v9", title = "Other", subtitle = "Other Artist", thumbnailUrl = "", type = ResultType.SONG),
                ),
                pageName = "HOME_API",
            ),
            CloudHomeSection(
                title = "Discovery",
                items = listOf(
                    CloudHomeItem(id = "v1", title = "Feather", subtitle = "Nujabes", thumbnailUrl = "", type = ResultType.SONG),
                ),
                pageName = "HOME_API",
            ),
        )
        val adaptedCloud = CatalogAdaptationScorer.adaptGuestCloudSections(guestCloudSections, profile)
        assertEquals("Discovery", adaptedCloud.first().title)
        assertTrue(adaptedCloud.isNotEmpty())
    }

    @Test
    fun subscriptionScopeKey_isolatesGuestAndMultipleAccounts() {
        val guestKey = subscriptionScopeKeyName(null)
        val blankKey = subscriptionScopeKeyName("   ")
        val accountAKey = subscriptionScopeKeyName("yt_mail_1111")
        val accountBKey = subscriptionScopeKeyName("yt_mail_2222")

        assertEquals(guestKey, blankKey)
        assertNotEquals(guestKey, accountAKey)
        assertNotEquals(accountAKey, accountBKey)
    }

    @Test
    fun accountProfileTargetCodec_resolvesManagerAndProfileTargets() {
        assertEquals(
            AccountCenterRoute.Manager,
            AccountProfileTargetCodec.decodeStartRoute(null, null, null),
        )
        assertEquals(
            AccountCenterRoute.Profile(AccountProfileTarget.Guest),
            AccountProfileTargetCodec.decodeStartRoute(
                AccountProfileTargetCodec.START_PROFILE,
                AccountProfileTargetCodec.KIND_GUEST,
                null,
            ),
        )
        assertEquals(
            AccountCenterRoute.Profile(AccountProfileTarget.Offline),
            AccountProfileTargetCodec.decodeStartRoute(
                AccountProfileTargetCodec.START_PROFILE,
                AccountProfileTargetCodec.KIND_OFFLINE,
                null,
            ),
        )
        assertEquals(
            AccountCenterRoute.Profile(AccountProfileTarget.YouTubeAccount("yt_mail_abc")),
            AccountProfileTargetCodec.decodeStartRoute(
                AccountProfileTargetCodec.START_PROFILE,
                AccountProfileTargetCodec.KIND_YOUTUBE,
                "yt_mail_abc",
            ),
        )
        assertEquals(
            AccountProfileTargetCodec.KIND_YOUTUBE,
            AccountProfileTargetCodec.encodeKind(AccountProfileTarget.YouTubeAccount(null)),
        )
    }

    @Test
    fun userProfileStatsBuilder_aggregatesActivityAndTasteMetrics() {
        val vibe = TrackVibeFeatures(bpm = 122f, energy = 0.8f, danceability = 0.7f, brightness = 0.6f)
        val stats = UserProfileStatsBuilder.build(
            playHistory = listOf(
                PlayHistoryEntity(songId = 1L, lastPlayedAt = 1000L, playCount = 3),
                PlayHistoryEntity(songId = 2L, lastPlayedAt = 2000L, playCount = 7),
            ),
            favoriteSongIds = setOf(1L, 2L, 3L),
            favoriteArtistIds = setOf(10L),
            playlistsCount = 4,
            subscriptions = listOf(
                ArtistSubscription(id = "ch1", name = "Daft Punk"),
            ),
            localSongsCount = 42,
            localAlbumsCount = 9,
            tasteProfile = LocalTasteProfile(
                topArtistsRanked = listOf("a1", "a2", "a3", "a4", "a5", "a6", "a7"),
                targetVibe = vibe,
                hasPersonalData = true,
            ),
        )

        assertEquals(10, stats.totalPlays)
        assertEquals(2, stats.uniquePlayedTracks)
        assertEquals(3, stats.favoriteSongsCount)
        assertEquals(1, stats.favoriteArtistsCount)
        assertEquals(4, stats.playlistsCount)
        assertEquals(1, stats.subscriptionsCount)
        assertEquals(42, stats.localSongsCount)
        assertEquals(9, stats.localAlbumsCount)
        assertEquals(5, stats.topArtists.size)
        assertEquals(vibe, stats.targetVibe)
        assertTrue(stats.hasPersonalTasteData)
    }

    @Test
    fun profileScopeResolver_isolatesListeningScopesAcrossProfiles() {
        assertEquals(
            PROFILE_SCOPE_OFFLINE,
            ProfileScopeResolver.resolveActiveScope(AppMode.OFFLINE, "yt_mail_1"),
        )
        assertEquals(
            PROFILE_SCOPE_GUEST,
            ProfileScopeResolver.resolveActiveScope(AppMode.ONLINE, null),
        )
        assertEquals(
            "yt_mail_1",
            ProfileScopeResolver.resolveActiveScope(AppMode.ONLINE, "yt_mail_1"),
        )

        assertFalse(ProfileScopeResolver.isRemoteAccountScope(AppMode.OFFLINE, "yt_mail_1"))
        assertFalse(ProfileScopeResolver.isRemoteAccountScope(AppMode.ONLINE, null))
        assertTrue(ProfileScopeResolver.isRemoteAccountScope(AppMode.ONLINE, "yt_mail_1"))

        assertEquals(null, AccountProfileTargetCodec.scopeKeyFor(AccountProfileTarget.YouTubeAccount(null)))
        assertEquals("yt_mail_1", AccountProfileTargetCodec.scopeKeyFor(AccountProfileTarget.YouTubeAccount("yt_mail_1")))
        assertEquals(PROFILE_SCOPE_GUEST, AccountProfileTargetCodec.scopeKeyFor(AccountProfileTarget.Guest))
        assertEquals(PROFILE_SCOPE_OFFLINE, AccountProfileTargetCodec.scopeKeyFor(AccountProfileTarget.Offline))
    }
}
