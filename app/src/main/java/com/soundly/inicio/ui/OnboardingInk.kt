package com.soundly.inicio.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.atan2

// Focus wave: every column of the title rises, sharpens and appears a little after the one to its left, and the
// second line follows the first. One layer for the whole block instead of one blurred layer per letter.
private const val FOCUS_WAVE_SHADER = """
    uniform shader content;
    uniform float2 iResolution;
    uniform float iProgress;
    uniform float iSplit;
    uniform float iRise;
    uniform float iBlur;

    half4 main(float2 coord) {
        float x = clamp(coord.x / max(iResolution.x, 1.0), 0.0, 1.0);
        bool second = coord.y > iSplit;
        float order = second ? 0.20 + 0.42 * x : 0.24 * x;
        float local = clamp((iProgress - order) / 0.38, 0.0, 1.0);
        if (local <= 0.0) return half4(0.0);

        float rest = (1.0 - local) * (1.0 - local) * (1.0 - local);
        float2 p = coord - float2(0.0, rest * iRise);
        // Each line only ever shows its own letters while it rises.
        if ((p.y > iSplit) != second) return half4(0.0);

        float r = rest * iBlur;
        half4 c = content.eval(p);
        if (r > 0.4) {
            float d = r * 0.7071;
            float h = r * 0.5;
            c = c * 0.20
                + (content.eval(p + float2(h, 0.0)) + content.eval(p - float2(h, 0.0))
                +  content.eval(p + float2(0.0, h)) + content.eval(p - float2(0.0, h))) * 0.11
                + (content.eval(p + float2(d, d)) + content.eval(p - float2(d, d))
                +  content.eval(p + float2(d, -d)) + content.eval(p - float2(d, -d))) * 0.09;
        }
        return c * half(1.0 - rest);
    }
"""

/**
 * Brings a two-line title into focus. [split] is the height, in pixels, where the second line starts.
 * The layer needs some padding inside so that letters have room to rise and blur.
 */
@Composable
internal fun Modifier.onboardingFocusWave(progress: () -> Float, split: () -> Float): Modifier {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(FOCUS_WAVE_SHADER) }
        return graphicsLayer {
            val p = progress()
            if (p >= 1f) {
                renderEffect = null
            } else {
                shader.setFloatUniform("iResolution", size.width, size.height)
                shader.setFloatUniform("iProgress", p)
                shader.setFloatUniform("iSplit", split())
                shader.setFloatUniform("iRise", 18.dp.toPx())
                shader.setFloatUniform("iBlur", 13.dp.toPx())
                renderEffect = focusWaveEffect(shader)
            }
        }
    }
    return graphicsLayer {
        val rest = (1f - progress()).let { it * it * it }
        alpha = 1f - rest
        translationY = rest * 18.dp.toPx()
        val blur = rest * 13.dp.toPx()
        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blur > 0.4f) {
            RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL).asComposeRenderEffect()
        } else {
            null
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun focusWaveEffect(shader: RuntimeShader) =
    RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()

/** The drop that leaves the emblem and becomes the continue button, followed by two smaller ones. */
@Composable
internal fun OnboardingInkDrop(
    time: State<Float>,
    from: () -> Offset,
    to: () -> Offset,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val now = time.value
        if (now <= OnboardingTimeline.DROP_START || OnboardingTimeline.hasLanded(now)) return@Canvas
        val start = from()
        val end = to()
        if (start == Offset.Unspecified || end == Offset.Unspecified) return@Canvas
        inkDrop(OnboardingTimeline.drop(now - 90f), start, end, scale = 0.30f)
        inkDrop(OnboardingTimeline.drop(now - 48f), start, end, scale = 0.52f)
        inkDrop(OnboardingTimeline.drop(now), start, end, scale = 1f)
    }
}

private fun DrawScope.inkDrop(flight: Float, start: Offset, end: Offset, scale: Float) {
    if (flight <= 0f) return
    // Drifts sideways first and then falls, like something with weight.
    val bend = Offset(lerp(start.x, end.x, 0.94f), lerp(start.y, end.y, 0.10f))
    val rest = 1f - flight
    val center = start * (rest * rest) + bend * (2f * rest * flight) + end * (flight * flight)
    val heading = (bend - start) * rest + (end - bend) * flight
    val radius = lerp(15.dp.toPx(), 28.dp.toPx(), flight) * scale
    val stretch = dropStretch(flight)
    val drawn = Size(radius * 2f * stretch, radius * 2f / stretch)
    rotate(degrees = atan2(heading.y, heading.x) * 180f / PI.toFloat(), pivot = center) {
        val topLeft = Offset(center.x - drawn.width / 2f, center.y - drawn.height / 2f)
        drawOval(
            brush = Brush.linearGradient(
                colors = listOf(SoundlyBluePalette.DeepCobalt, SoundlyBluePalette.ElectricRoyal, SoundlyBluePalette.RadiantAzure),
                start = topLeft,
                end = topLeft + Offset(drawn.width, drawn.height),
            ),
            topLeft = topLeft,
            size = drawn,
        )
    }
}
