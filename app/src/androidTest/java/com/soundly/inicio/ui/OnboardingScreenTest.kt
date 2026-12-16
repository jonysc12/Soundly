package com.soundly.inicio.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.soundly.R
import com.soundly.ui.theme.SoundlyTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class OnboardingScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun finalLogoStaysStillWhileWaitingForTheSecondTap() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val continueDescription = resources.getString(R.string.onboarding_continue_button)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            SoundlyTheme(darkTheme = false) { OnboardingScreenContent(onFinished = {}) }
        }

        fun contourFrame(): Bitmap {
            val root = compose.onRoot().captureToImage().asAndroidBitmap()
            return Bitmap.createBitmap(root, root.width / 5, root.height * 3 / 5, root.width / 2, root.height / 3)
        }

        compose.onNodeWithContentDescription(continueDescription).performClick()
        compose.mainClock.advanceTimeBy(8200)
        val before = contourFrame()
        compose.mainClock.advanceTimeBy(750)
        val after = contourFrame()
        assertTrue("The final logo should stay still between the two taps", before.sameAs(after))
    }

    @Test
    fun continueIsHiddenDuringThePlaySequenceAndTheLiquidExit() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val logo = "${resources.getString(R.string.app_name)}. ${resources.getString(R.string.cd_soundly_logo)}"
        val welcome = "${resources.getString(R.string.onboarding_welcome_intro)} ${resources.getString(R.string.app_name)}"
        val tagline = resources.getString(R.string.onboarding_play_tagline)
        val continueDescription = resources.getString(R.string.onboarding_continue_button)
        var completions = 0

        compose.mainClock.autoAdvance = false
        compose.setContent {
            SoundlyTheme {
                OnboardingScreenContent(onFinished = { completions++ })
            }
        }

        compose.onNodeWithContentDescription(welcome).assertIsDisplayed()
        val next = compose.onNodeWithContentDescription(continueDescription)
        next.performClick()
        compose.mainClock.advanceTimeBy(1100)
        next.assertDoesNotExist()
        compose.onNodeWithContentDescription(tagline).assertDoesNotExist()

        compose.mainClock.advanceTimeBy(1250)
        next.assertDoesNotExist()
        compose.onNodeWithContentDescription(tagline).assertIsDisplayed()

        compose.mainClock.advanceTimeBy(3450)
        next.assertDoesNotExist()
        compose.onNodeWithContentDescription(tagline).assertIsDisplayed()

        compose.mainClock.advanceTimeBy(2350)
        compose.onNodeWithContentDescription(tagline).assertDoesNotExist()
        compose.onNodeWithContentDescription(logo).assertIsDisplayed()
        next.assertIsEnabled()
        compose.runOnIdle { assertEquals(0, completions) }

        next.performClick()
        compose.mainClock.advanceTimeBy(1500)
        next.assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, completions) }

        compose.mainClock.advanceTimeBy(1000)
        compose.runOnIdle { assertEquals(1, completions) }
    }
}
