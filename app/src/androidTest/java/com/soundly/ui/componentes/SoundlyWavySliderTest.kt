package com.soundly.ui.componentes

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.soundly.ui.theme.SoundlyTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SoundlyWavySliderTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var value by mutableFloatStateOf(0.1f)
    private var finished = 0

    private fun show(onValueChange: (Float) -> Unit) = compose.setContent {
        SoundlyTheme {
            SoundlyWavySlider(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = { finished++ },
                isWave = false,
                modifier = Modifier.width(300.dp).testTag("slider"),
            )
        }
    }

    private fun drag(from: Float, to: Float) = compose.onNodeWithTag("slider").performTouchInput {
        down(percentOffset(from, 0.5f))
        for (step in 1..10) moveTo(percentOffset(from + (to - from) * step / 10f, 0.5f), delayMillis = 32)
        up()
    }

    @Test
    fun draggingFollowsTheFinger() {
        show { value = it }
        drag(from = 0.2f, to = 0.8f)
        compose.waitForIdle()
        assertEquals(0.8f, value, 0.06f)
        assertEquals(1, finished)
    }

    @Test
    fun draggingFollowsTheFingerWhilePlaybackKeepsMovingTheValue() {
        // Durante la reproducción el valor de fuera cambia también en mitad del gesto.
        var requested = 0f
        show { requested = it; value = it }
        compose.onNodeWithTag("slider").performTouchInput { down(percentOffset(0.2f, 0.5f)) }
        for (step in 1..10) {
            compose.runOnIdle { value += 0.001f }
            compose.onNodeWithTag("slider").performTouchInput { moveTo(percentOffset(0.2f + 0.06f * step, 0.5f), delayMillis = 32) }
        }
        compose.onNodeWithTag("slider").performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(0.8f, requested, 0.06f)
    }
}
