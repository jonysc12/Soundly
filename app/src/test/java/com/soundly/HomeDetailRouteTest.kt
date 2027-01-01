package com.soundly

import com.soundly.data.model.generateArtistId
import com.soundly.home.ui.DetailDestination
import com.soundly.home.ui.decodeHomeRoute
import com.soundly.home.ui.encodeHomeRoute
import com.soundly.home.ui.homeRouteToDetail
import com.soundly.home.ui.sameEntityAs
import com.soundly.home.ui.toPersistedValue
import com.soundly.home.ui.uniqueHomeRoute
import com.soundly.home.ui.withArtistName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDetailRouteTest {
    @Test
    fun routeKeepsDestinationAndCardKey() {
        val destination = "folder:/storage/Music|A#B:C"
        assertEquals(
            destination to "recents:album-7",
            decodeHomeRoute(encodeHomeRoute(destination, "recents:album-7")),
        )
    }

    @Test
    fun routeWithoutCardKeyIsTheDestinationItself() {
        assertEquals("album:7", encodeHomeRoute("album:7", null))
        assertEquals("album:7" to null, decodeHomeRoute("album:7"))
    }

    @Test
    fun accountDetailKeepsItsWholeRoute() {
        val detail = DetailDestination.Account("""{"page":"playlist","id":"a|b:c"}""", transitionKey = "account_playlist:a")
        val route = encodeHomeRoute(detail.toPersistedValue(), detail.transitionKey)
        assertEquals(detail, homeRouteToDetail(route))
    }

    @Test
    fun collaborationOpensItsFirstArtist() {
        val opened = DetailDestination.Artist(generateArtistId("Rosalía, Tokischa"), "card").withArtistName()
        assertEquals(DetailDestination.Artist(generateArtistId("Rosalía"), "card", "Rosalía"), opened)
    }

    @Test
    fun artistsOpenedByNameAreNotTheSamePage() {
        val first = DetailDestination.CloudArtist("", "Rosalía", "", "")
        assertFalse(first.sameEntityAs(first.copy(name = "Tokischa")))
        assertTrue(first.sameEntityAs(first.copy(name = "ROSALÍA")))
    }

    @Test
    fun repeatedPagesGetDifferentRoutesForTheSameDestination() {
        for (key in listOf(null, "recents:album-7")) {
            val first = encodeHomeRoute("album:7", key)
            assertEquals(first, uniqueHomeRoute(first, listOf("home")))
            val second = uniqueHomeRoute(first, listOf("home", first))
            val third = uniqueHomeRoute(first, listOf("home", first, second))
            assertEquals(3, setOf(first, second, third).size)
            assertEquals("album:7" to key, decodeHomeRoute(second))
            assertEquals("album:7" to key, decodeHomeRoute(third))
        }
    }
}
