package com.soundly.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.soundly.BuildConfig
import com.soundly.R
import com.soundly.data.repository.AppMode
import com.soundly.ui.screens.settings.SettingsScreenContent
import com.soundly.ui.screens.settings.SettingsSection
import com.soundly.ui.screens.settings.pages.GeneralPageContent
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.viewmodel.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun settingsMain_navigatesToGeneralWithoutNetworkCalls() {
        val activity = composeTestRule.activity
        var navigatedTo: SettingsSection? = null

        composeTestRule.setContent {
            SoundlyTheme {
                SettingsScreenContent(
                    currentSection = SettingsSection.Main,
                    appMode = AppMode.OFFLINE,
                    homeUiState = HomeUiState(username = "Listener"),
                    onBack = {},
                    onNavigate = { navigatedTo = it },
                    onHandleBack = {},
                )
            }
        }

        composeTestRule.onNodeWithText(activity.getString(R.string.settings_title)).assertIsDisplayed()
        composeTestRule.onNodeWithText(activity.getString(R.string.settings_general_title))
            .performScrollTo()
            .performClick()

        assertEquals(SettingsSection.General, navigatedTo)
    }

    @Test
    fun generalSettingsContent_displaysInstalledVersionAndTriggersLocalActions() {
        val activity = composeTestRule.activity
        var languageClicked = false
        var checkUpdatesClicked = false

        composeTestRule.setContent {
            SoundlyTheme {
                GeneralPageContent(
                    selectedLanguageCode = "en",
                    onBack = {},
                    onLanguageClick = { languageClicked = true },
                    onCheckForUpdates = { checkUpdatesClicked = true },
                )
            }
        }

        composeTestRule.onNodeWithText(
            activity.getString(R.string.app_update_installed_version, BuildConfig.VERSION_NAME)
        ).assertIsDisplayed()

        composeTestRule.onNodeWithText(activity.getString(R.string.interface_language_title))
            .performScrollTo()
            .performClick()
        assertTrue(languageClicked)

        composeTestRule.onNodeWithText(activity.getString(R.string.settings_check_updates_title))
            .performScrollTo()
            .performClick()
        assertTrue(checkUpdatesClicked)
    }
}
