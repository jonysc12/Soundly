package com.soundly

import com.soundly.data.repository.MAX_SEARCH_HISTORY
import com.soundly.data.repository.addToSearchHistory
import com.soundly.data.repository.decodeSearchHistory
import com.soundly.data.repository.matchingSearchHistory
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {

    @Test
    fun newestSearchGoesFirstWithoutRepeating() {
        val history = listOf("Daft Punk", "Rosalía")
        assertEquals(listOf("Björk", "Daft Punk", "Rosalía"), addToSearchHistory(history, "Björk"))
        assertEquals(listOf("rosalía", "Daft Punk"), addToSearchHistory(history, "  rosalía "))
        assertEquals(listOf("natalia lafourcade", "Daft Punk", "Rosalía"), addToSearchHistory(history, "natalia\n lafourcade"))
        assertEquals(history, addToSearchHistory(history, "   "))
    }

    @Test
    fun historyIsBounded() {
        val full = (1..40).fold(emptyList<String>()) { history, i -> addToSearchHistory(history, "búsqueda $i") }
        assertEquals(MAX_SEARCH_HISTORY, full.size)
        assertEquals("búsqueda 40", full.first())
        assertEquals("búsqueda 21", full.last())
    }

    @Test
    fun storedHistorySurvivesARoundTrip() {
        val history = listOf("a, b", "c\"d", "e")
        assertEquals(history, decodeSearchHistory(history.joinToString("\n")))
        assertEquals(emptyList<String>(), decodeSearchHistory(null))
        assertEquals(emptyList<String>(), decodeSearchHistory(""))
    }

    @Test
    fun matchesPutPrefixesFirstAndSkipTheExactQuery() {
        val history = listOf("the daft side", "daft punk", "Daft", "queen", "daftside")
        assertEquals(listOf("daft punk", "daftside", "the daft side"), matchingSearchHistory(history, "daft", limit = 3))
        assertEquals(listOf("daft punk"), matchingSearchHistory(history, "DAFT P", limit = 3))
        assertEquals(emptyList<String>(), matchingSearchHistory(history, " ", limit = 3))
    }
}
