package com.soundly.feature

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.soundly.R
import com.soundly.data.repository.SearchHistoryRepository
import com.soundly.feature.search.searchHistorySection
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SearchHistoryUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun historyIsAStripAtRestAndAnEditableListWhileTyping() {
        var history by mutableStateOf(listOf("Daft Punk", "Rosalía"))
        var expanded by mutableStateOf(false)
        val searched = mutableListOf<String>()
        compose.setContent {
            SoundlyTheme {
                LazyColumn {
                    searchHistorySection(
                        history = history,
                        expanded = expanded,
                        onQueryClick = { searched += it },
                        onRemove = { query -> history = history - query },
                        onClear = { history = emptyList() },
                    )
                }
            }
        }
        val removeDaftPunk = compose.activity.getString(R.string.search_history_remove, "Daft Punk")
        compose.onNodeWithText("Rosalía").performClick()
        compose.onNodeWithContentDescription(removeDaftPunk).assertDoesNotExist()
        assertEquals(listOf("Rosalía"), searched)

        expanded = true
        compose.waitForIdle()
        compose.onNodeWithContentDescription(removeDaftPunk).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Daft Punk").assertDoesNotExist()
        compose.onNodeWithText("Rosalía").assertIsDisplayed()

        compose.onNodeWithText(compose.activity.getString(R.string.search_history_clear)).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(compose.activity.getString(R.string.search_history_title)).assertDoesNotExist()
    }

    @Test
    fun historyIsStoredOnTheDevice() = runBlocking {
        val repository = SearchHistoryRepository(compose.activity.applicationContext)
        val previous = repository.history.first()
        try {
            repository.clear()
            repository.record("Björk")
            repository.record("Rosalía")
            repository.record("björk")
            assertEquals(listOf("björk", "Rosalía"), repository.history.first())
            repository.remove("BJÖRK")
            assertEquals(listOf("Rosalía"), repository.history.first())
        } finally {
            repository.clear()
            previous.asReversed().forEach { repository.record(it) }
        }
    }
}
