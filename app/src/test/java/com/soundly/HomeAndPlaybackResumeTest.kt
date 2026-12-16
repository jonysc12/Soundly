package com.soundly

import com.soundly.data.repository.HomeSectionStyle
import com.soundly.data.repository.HomeSectionType
import com.soundly.feature.home.HomeFilters
import com.soundly.feature.home.HomeUiState
import com.soundly.feature.home.chunkedWithin
import com.soundly.ui.componentes.extractArtistFromLibraryTitle
import com.soundly.ui.componentes.formatMiniPlaybackTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeAndPlaybackResumeTest {

    @Test
    fun extractArtistFromLibraryTitle_stripsPrefixesAndBullets() {
        assertEquals(
            "Olivia Rodrigo",
            extractArtistFromLibraryTitle("De tu biblioteca · Olivia Rodrigo", "Fallback")
        )
        assertEquals(
            "Taylor Swift",
            extractArtistFromLibraryTitle("From your library • Taylor Swift", "Fallback")
        )
        assertEquals(
            "Kenia Os",
            extractArtistFromLibraryTitle("De tu biblioteca: Kenia Os", "Fallback")
        )
        assertEquals(
            "Fallback",
            extractArtistFromLibraryTitle("De tu biblioteca   ", "Fallback")
        )
    }

    @Test
    fun formatMiniPlaybackTime_formatsMinutesAndHours() {
        assertEquals("0:00", formatMiniPlaybackTime(0L))
        assertEquals("0:05", formatMiniPlaybackTime(5_400L))
        assertEquals("2:40", formatMiniPlaybackTime(160_000L))
        assertEquals("1:01:01", formatMiniPlaybackTime(3_661_000L))
    }

    @Test
    fun homeSectionTypes_coverBothModesAndStyles() {
        val localSections = HomeSectionType.entries.filter { it.supportsLocal }
        val cloudSections = HomeSectionType.entries.filter { it.supportsCloud }

        assertTrue(HomeSectionType.USER_PLAYLISTS in localSections)
        assertTrue(HomeSectionType.RECENTS in localSections)
        assertTrue(HomeSectionType.DISCOVER_ALBUMS in localSections)
        assertTrue(HomeSectionType.TOP_ARTISTS in localSections)

        assertTrue(HomeSectionType.USER_PLAYLISTS in cloudSections)
        assertTrue(HomeSectionType.TOP_PICKS in cloudSections)
        assertTrue(HomeSectionType.RECENTS in cloudSections)
        assertTrue(HomeSectionType.CLOUD_RECOMMENDATIONS in cloudSections)
        assertTrue(HomeSectionType.EXPLORE in cloudSections)

        assertEquals(
            listOf(
                HomeSectionType.USER_PLAYLISTS,
                HomeSectionType.RECENTS,
                HomeSectionType.TOP_PICKS
            ),
            cloudSections.take(3)
        )
        assertEquals(
            listOf(
                HomeSectionType.CLOUD_RECOMMENDATIONS,
                HomeSectionType.EXPLORE
            ),
            cloudSections.drop(3)
        )

        HomeSectionType.entries.forEach { section ->
            assertTrue("Expected non-empty styles for $section", section.supportedStyles.isNotEmpty())
            assertTrue("Expected DEFAULT style for $section", HomeSectionStyle.DEFAULT in section.supportedStyles)
        }
    }

    @Test
    fun homeSectionStyle_fromStorageRoundTripsAllEntries() {
        HomeSectionStyle.entries.forEach { style ->
            assertEquals(style, HomeSectionStyle.fromStorage(style.storageValue))
        }
        assertEquals(HomeSectionStyle.DEFAULT, HomeSectionStyle.fromStorage("unknown_style"))
        assertEquals(HomeSectionStyle.DEFAULT, HomeSectionStyle.fromStorage(null))
    }

    @Test
    fun chunkedWithin_coalescesBurstAndFlushesWithoutLoss() = runBlocking {
        val batches = flow {
            emit(1)
            emit(2)
            emit(3)
            delay(220)
            emit(4)
            emit(5)
        }.chunkedWithin(windowMs = 25L).toList()

        assertEquals(listOf(1, 2, 3, 4, 5), batches.flatten())
        assertTrue("Expected burst coalescing into <= 2 batches, got $batches", batches.size == 2)
        assertEquals(listOf(1, 2, 3), batches[0])
        assertEquals(listOf(4, 5), batches[1])
    }

    @Test
    fun chunkedWithin_emptyFlowEmitsNothing() = runBlocking {
        val batches = flow<Int> { }.chunkedWithin(windowMs = 25L).toList()
        assertTrue(batches.isEmpty())
    }

    @Test
    fun chunkedWithin_propagatesUpstreamFailure() = runBlocking {
        var caught: IllegalStateException? = null
        try {
            flow {
                emit(1)
                throw IllegalStateException("boom")
            }.chunkedWithin(windowMs = 50L).toList()
        } catch (e: IllegalStateException) {
            caught = e
        }
        assertEquals("boom", caught?.message)
    }

    @Test
    fun homeUiState_defaultsAreConsistentAndImmutable() {
        val state = HomeUiState()
        assertEquals(HomeFilters.CHIPS, state.homeFilterChips)
        assertTrue(state.sectionsOrder.isEmpty())
        assertTrue(state.hiddenSections.isEmpty())
        assertTrue(state.cloudSections.isEmpty())
        assertTrue(state.isLoading)
        assertTrue(state.isCloudLoading)
        assertFalse(state.isGuestMode)
    }
}
