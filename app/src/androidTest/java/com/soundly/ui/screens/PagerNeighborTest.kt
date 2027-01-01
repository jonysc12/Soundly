package com.soundly.home.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PagerNeighborTest {
    @get:Rule
    val rule = createComposeRule()

    private lateinit var pager: PagerState
    private var tick by mutableIntStateOf(0)
    private val draws = IntArray(3)

    private fun show() = rule.setContent {
        pager = rememberPagerState { 3 }
        Box(Modifier.size(200.dp)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 2) { page ->
                Box(Modifier.fillMaxSize().drawWhileOnScreen(pager, page)) {
                    Box(Modifier.fillMaxSize().drawBehind { if (tick >= 0) draws[page]++ })
                }
            }
        }
    }

    /** La vecina se dibuja una vez para dejar listas sus capas y luego no vuelve a costar nada mientras no asome. */
    @Test
    fun hiddenPagesAreDrawnOnceAndAgainOnlyWhenTheyShowUp() {
        show()
        rule.waitForIdle()
        assertTrue(draws.all { it > 0 })

        val before = draws.copyOf()
        rule.runOnIdle { tick++ }
        rule.waitForIdle()
        assertTrue(draws[0] > before[0])
        assertEquals(before[1], draws[1])
        assertEquals(before[2], draws[2])

        rule.runOnIdle { pager.requestScrollToPage(1) }
        rule.waitForIdle()
        assertTrue(draws[1] > before[1])
        assertEquals(before[2], draws[2])

        val hidden = draws[0]
        rule.runOnIdle { tick++ }
        rule.waitForIdle()
        assertEquals(hidden, draws[0])
    }

    /** A medio camino se ven las dos páginas; ninguna puede quedarse en blanco. */
    @Test
    fun bothPagesAreDrawnHalfwayThroughASwipe() {
        show()
        rule.runOnIdle { pager.requestScrollToPage(0, 0.5f) }
        rule.waitForIdle()
        val before = draws.copyOf()
        rule.runOnIdle { tick++ }
        rule.waitForIdle()
        assertTrue(draws[0] > before[0])
        assertTrue(draws[1] > before[1])
        assertEquals(before[2], draws[2])
    }
}
