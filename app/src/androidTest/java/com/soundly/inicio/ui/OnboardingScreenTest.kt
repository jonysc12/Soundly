package com.soundly.inicio.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performFirstLinkClick
import androidx.test.platform.app.InstrumentationRegistry
import com.soundly.R
import com.soundly.ui.theme.SoundlyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class OnboardingScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun textLogoAndLegalSheetFlowCompletesOnContinue() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val intro = resources.getString(R.string.onboarding_welcome_intro)
        val appName = resources.getString(R.string.app_name)
        val logoDescription = "$appName. ${resources.getString(R.string.cd_soundly_logo)}"
        val continueDescription = resources.getString(R.string.onboarding_continue_button)
        val legalPrefix = resources.getString(R.string.onboarding_legal_prefix)
        val termsTitle = resources.getString(R.string.onboarding_terms_title)
        val closeDescription = resources.getString(R.string.button_close)
        var completions = 0

        compose.mainClock.autoAdvance = false
        compose.setContent {
            SoundlyTheme(darkTheme = false) {
                OnboardingScreenContent(onFinished = { completions++ })
            }
        }

        // Title focus wave -> ignition -> emblem pours out -> its drop lands as the continue button.
        compose.mainClock.advanceTimeBy(2800)
        compose.onNodeWithText(intro).assertIsDisplayed()
        compose.onNodeWithText(appName).assertIsDisplayed()
        compose.onNodeWithContentDescription(logoDescription).assertIsDisplayed()
        compose.onNodeWithContentDescription(continueDescription).assertIsEnabled()

        // Tapping a legal link opens the minimalist Mochi sheet.
        compose.onNodeWithText(legalPrefix, substring = true).performFirstLinkClick()
        compose.mainClock.advanceTimeBy(600)
        compose.onNodeWithText(termsTitle).assertIsDisplayed()
        compose.onNodeWithContentDescription(closeDescription).performClick()
        compose.mainClock.advanceTimeBy(600)

        // Single continue tap plays the ink wave and finishes onboarding.
        compose.onNodeWithContentDescription(continueDescription).performClick()
        compose.mainClock.advanceTimeBy(700)
        compose.runOnIdle { assertEquals(0, completions) }

        compose.mainClock.advanceTimeBy(700)
        compose.runOnIdle { assertEquals(1, completions) }
    }
}
