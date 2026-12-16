package com.soundly.ui.screens.settings

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.soundly.R
import com.soundly.cloud.YouTubeProfile
import com.soundly.data.repository.AppMode
import com.soundly.ui.screens.accounts.AccountProfileTarget
import com.soundly.ui.theme.SoundlyTheme
import com.soundly.viewmodel.HomeUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsProfileAndSearchTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = composeTestRule.activity

    @Test
    fun offlineProfile_showsGreetingSoundlyWithoutButtonsAndOpensOfflineProfile() {
        var openedProfile: AccountProfileTarget? = null
        composeTestRule.setContent {
            SoundlyTheme {
                SettingsScreenContent(
                    currentSection = SettingsSection.Main,
                    appMode = AppMode.OFFLINE,
                    homeUiState = HomeUiState(username = "Jona"),
                    onOpenProfile = { openedProfile = it },
                    onBack = {},
                    onNavigate = {},
                    onHandleBack = {},
                )
            }
        }

        val greeting = context.getString(R.string.user_header_greeting, "Jona")
        composeTestRule.onNodeWithText(greeting).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithText(context.getString(R.string.accounts_manager_view_profile)).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText(context.getString(R.string.edit)).fetchSemanticsNodes().size)

        composeTestRule.onNodeWithText(greeting).performClick()
        assertEquals(AccountProfileTarget.Offline, openedProfile)
    }

    @Test
    fun guestProfile_showsCustomGuestNameWithoutButtonsAndOpensGuestProfile() {
        var openedProfile: AccountProfileTarget? = null
        composeTestRule.setContent {
            SoundlyTheme {
                SettingsScreenContent(
                    currentSection = SettingsSection.Main,
                    appMode = AppMode.ONLINE,
                    homeUiState = HomeUiState(
                        username = "OfflineUser",
                        guestUsername = "InvitadoPro",
                        isGuestMode = true,
                    ),
                    onOpenProfile = { openedProfile = it },
                    onBack = {},
                    onNavigate = {},
                    onHandleBack = {},
                )
            }
        }

        val greeting = context.getString(R.string.user_header_greeting, "InvitadoPro")
        composeTestRule.onNodeWithText(greeting).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithText(context.getString(R.string.accounts_manager_view_profile)).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText(context.getString(R.string.edit)).fetchSemanticsNodes().size)

        composeTestRule.onNodeWithText(greeting).performClick()
        assertEquals(AccountProfileTarget.Guest, openedProfile)
    }

    @Test
    fun onlineProfile_showsGreetingWithoutButtonsAndOpensYtProfile() {
        var openedProfile: AccountProfileTarget? = null
        composeTestRule.setContent {
            SoundlyTheme {
                SettingsScreenContent(
                    currentSection = SettingsSection.Main,
                    appMode = AppMode.ONLINE,
                    homeUiState = HomeUiState(
                        username = "OfflineUser",
                        activeAccountId = "yt_1",
                        isGuestMode = false,
                        ytProfile = YouTubeProfile(name = "YouTube User", avatarUrl = "", email = null),
                    ),
                    onOpenProfile = { openedProfile = it },
                    onBack = {},
                    onNavigate = {},
                    onHandleBack = {},
                )
            }
        }

        val greeting = context.getString(R.string.user_header_greeting, "YouTube User")
        composeTestRule.onNodeWithText(greeting).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.app_name)).assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithText(context.getString(R.string.accounts_manager_view_profile)).fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithText(context.getString(R.string.edit)).fetchSemanticsNodes().size)

        composeTestRule.onNodeWithText(greeting).performClick()
        assertEquals(AccountProfileTarget.YouTubeAccount("yt_1"), openedProfile)
    }

    @Test
    fun searchFiltersSubfeaturesAndNavigates() {
        var searchQuery by mutableStateOf("")
        var navigatedTo: SettingsSection? = null

        composeTestRule.setContent {
            SoundlyTheme {
                SettingsScreenContent(
                    currentSection = SettingsSection.Main,
                    appMode = AppMode.OFFLINE,
                    homeUiState = HomeUiState(username = "Jona"),
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    onBack = {},
                    onNavigate = { navigatedTo = it },
                    onHandleBack = {},
                )
            }
        }

        val eqTitle = context.getString(R.string.audio_equalizer_title)
        composeTestRule.onNodeWithText(context.getString(R.string.search_title)).performTextInput(eqTitle)
        composeTestRule.onNodeWithText(eqTitle).assertIsDisplayed().performClick()
        assertEquals(SettingsSection.Equalizer, navigatedTo)
    }
}
