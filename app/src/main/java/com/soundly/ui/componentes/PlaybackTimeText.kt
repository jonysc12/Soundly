package com.soundly.ui.componentes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle

private const val DIGIT_ROLL_MS = 220

/**
 * Tiempo transcurrido de la canción: solo rueda el dígito que cambia, y en [DIGIT_ROLL_MS].
 *
 * `MochiCounterText` rueda con un muelle que tarda casi un segundo en asentarse. Con un valor que cambia
 * cada segundo la animación no termina nunca y la pantalla se redibuja sin parar mientras suena la música.
 */
@Composable
internal fun PlaybackTimeText(
    time: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val digitStyle = style.copy(fontFeatureSettings = "tnum")
    Row(modifier.clearAndSetSemantics { text = AnnotatedString(time) }) {
        time.forEachIndexed { index, char ->
            // Desde la derecha: al pasar de 9:59 a 10:00 los segundos siguen siendo los mismos huecos.
            key(time.length - index) {
                AnimatedContent(
                    targetState = char,
                    transitionSpec = {
                        val enter = slideInVertically(tween(DIGIT_ROLL_MS)) { it / 2 } + fadeIn(tween(DIGIT_ROLL_MS))
                        val exit = slideOutVertically(tween(DIGIT_ROLL_MS)) { -it / 2 } + fadeOut(tween(DIGIT_ROLL_MS / 2))
                        enter togetherWith exit using null
                    },
                    label = "playbackDigit",
                ) { digit ->
                    Text(digit.toString(), style = digitStyle, color = color, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
