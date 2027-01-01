package com.soundly.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundly.ui.navigation.DetailPageViewModels
import com.soundly.ui.navigation.LocalDetailPageOwner
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DetailPageViewModelsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    class Model : ViewModel() {
        var cleared = false
        override fun onCleared() {
            cleared = true
        }
    }

    @Test
    fun closingAPageInOneTabKeepsTheSamePageOfAnotherTab() {
        val models = mutableMapOf<String, Model>()
        var homeMounted by mutableStateOf(true)
        var libraryMounted by mutableStateOf(true)
        rule.setContent {
            // Una pestaña lejana se desmonta, pero su página sigue en su pila.
            if (homeMounted) {
                DetailPageViewModels(host = "home", page = "album:1", backStack = { listOf("album:1") }) {
                    models["home"] = viewModel(checkNotNull(LocalDetailPageOwner.current))
                }
            }
            if (libraryMounted) {
                DetailPageViewModels(host = "library", page = "album:1", backStack = { emptyList() }) {
                    models["library"] = viewModel(checkNotNull(LocalDetailPageOwner.current))
                }
            }
        }
        rule.waitForIdle()
        val home = models.getValue("home")
        val library = models.getValue("library")
        assertNotSame(home, library)
        homeMounted = false
        rule.waitForIdle()
        libraryMounted = false
        rule.waitForIdle()
        assertTrue(library.cleared)
        assertFalse(home.cleared)
    }
}
