package com.soundly

import com.soundly.data.model.Playlist
import com.soundly.ui.screens.accounts.*
import org.junit.Assert.*
import org.junit.Test

class ProfileNavigationTest {
    @Test fun backReturnsThroughPlaylistAndArtistToTheSameProfile() {
        val profile = AccountCenterRoute.Profile(AccountProfileTarget.YouTubeAccount("account_a"))
        val playlists = AccountCenterRoute.Content(profile.target, ProfileContentKind.PLAYLISTS)
        val playlist = AccountCenterRoute.Detail(profile.target, AccountDetailDestination.Playlist(
            Playlist("PL_test", "Mis canciones", 4, false),
        ))
        val artist = AccountCenterRoute.Detail(profile.target, AccountDetailDestination.Artist(cloudId = "UC_test"))
        val navigation = AccountCenterNavigation(listOf(profile))
        listOf(playlists, playlist, artist).forEach(navigation::open)
        navigation.open(artist) // A repeated tap must not add another screen.
        assertEquals(4, navigation.stack.size)
        assertTrue(navigation.back())
        assertEquals(playlist, navigation.current)
        assertTrue(navigation.back())
        assertEquals(playlists, navigation.current)
        assertTrue(navigation.back())
        assertEquals(profile, navigation.current)
        assertFalse(navigation.back())
    }

    @Test fun changingProfileUsesOneSelectorWithoutLeavingOldDetailsInHistory() {
        val navigation = AccountCenterNavigation(listOf(AccountCenterRoute.Profile(AccountProfileTarget.Offline)))
        navigation.open(AccountCenterRoute.Content(AccountProfileTarget.Offline, ProfileContentKind.LIKES))
        navigation.showManager()
        navigation.open(AccountCenterRoute.Profile(AccountProfileTarget.Guest))
        assertTrue(navigation.back())
        assertEquals(AccountCenterRoute.Manager, navigation.current)
        assertFalse(navigation.back())
    }

    @Test fun avatarResolutionPreservesCropAndFormatOptions() {
        assertEquals("https://yt3.ggpht.com/avatar=s1024-c-k-c0x00ffffff-no-rj?x=1",
            highResolutionProfileArtwork("https://yt3.ggpht.com/avatar=s88-c-k-c0x00ffffff-no-rj?x=1"))
        assertEquals("https://lh3.googleusercontent.com/photo=w1024-h1024-l90-rj",
            highResolutionProfileArtwork("https://lh3.googleusercontent.com/photo=w96-h96-l90-rj"))
        assertEquals("https://lh3.googleusercontent.com/s1024-c/photo.jpg?sz=1024",
            highResolutionProfileArtwork("https://lh3.googleusercontent.com/s96-c/photo.jpg?sz=96"))
    }

    @Test fun localAndUnrelatedArtworkIsPreserved() {
        listOf(null, 123, "content://media/external/audio/albumart/4", "https://example.com/avatar=s88",
            "https://evilgoogleusercontent.com/avatar=s88", "not a url").forEach {
            assertEquals(it, highResolutionProfileArtwork(it))
        }
    }
}
