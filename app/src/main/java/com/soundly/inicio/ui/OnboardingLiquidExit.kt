package com.soundly.inicio.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.hypot

// A wave of ink that grows from the button. Ahead of it the welcome screen is untouched; behind it there is only
// the next screen's background, so the hand-off between both screens has no cut and no empty wait.
private const val INK_WAVE_SHADER = """
    uniform float2 iResolution;
    uniform float2 iCenter;
    uniform float iFront;
    uniform float iWake;
    uniform float iSwell;
    uniform float iTime;
    layout(color) uniform half4 iTarget;
    layout(color) uniform half4 iColor0;
    layout(color) uniform half4 iColor1;
    layout(color) uniform half4 iColor2;
    layout(color) uniform half4 iColor3;
    layout(color) uniform half4 iColor4;

    half4 main(float2 coord) {
        float2 d = coord - iCenter;
        float dist = length(d);
        if (dist > iFront + iSwell) return half4(0.0);

        float angle = atan(d.y, d.x);
        float swell = min(iSwell, dist * 0.065);
        float lead = iFront + swell * (0.55 * sin(angle * 3.0 + iTime * 2.4)
            + 0.30 * sin(angle * 5.0 - iTime * 3.1 + 1.3) + 0.15 * sin(angle * 9.0 + iTime * 4.0));
        float cover = clamp(lead - dist + 0.5, 0.0, 1.0);
        if (cover <= 0.0) return half4(0.0);

        float tail = iWake + swell * (0.60 * sin(angle * 4.0 - iTime * 2.2 + 0.7)
            + 0.40 * sin(angle * 7.0 + iTime * 2.9));
        float ink = iWake <= 0.0 ? 1.0 : clamp(dist - tail + 0.5, 0.0, 1.0);
        if (ink <= 0.0) return iTarget;

        float2 w = coord / iResolution.y;
        w += 0.07 * float2(sin(w.y * 6.0 + iTime * 1.7), cos(w.x * 7.0 - iTime * 1.5));
        float a = smoothstep(0.18, 0.82, 0.5 + 0.5 * sin(w.x * 5.2 + w.y * 3.4 + iTime * 1.9));
        float b = smoothstep(0.22, 0.78, 0.5 + 0.5 * cos(w.x * 3.1 - w.y * 5.0 + iTime * 1.6));
        float3 mesh = mix(float3(iColor0.rgb), float3(iColor2.rgb), a);
        mesh = mix(mesh, float3(iColor1.rgb), (1.0 - a) * b * 0.72);
        mesh = mix(mesh, float3(iColor3.rgb), a * b * 0.80);

        // Light gathers on both edges of the wave, as it does on the lip of a real one.
        float crest = (lead - dist) / max(iSwell * 1.4, 1.0);
        float lip = (dist - tail) / max(iSwell * 0.9, 1.0);
        mesh = mix(mesh, float3(iColor4.rgb), exp(-crest * crest) * 0.62);
        if (iWake > 0.0) mesh = mix(mesh, float3(iColor4.rgb), exp(-lip * lip) * 0.38);

        float3 color = mix(float3(iTarget.rgb), clamp(mesh, float3(0.0), float3(1.0)), ink);
        return half4(half3(color * cover), half(cover));
    }
"""

/** [anchor] is the centre of the continue button and [startRadius] its radius, both in pixels. */
@Composable
internal fun OnboardingLiquidExit(
    progress: State<Float>,
    anchor: () -> Offset,
    startRadius: Float,
    modifier: Modifier = Modifier,
    targetBackground: Color = MaterialTheme.colorScheme.background,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(INK_WAVE_SHADER) }
        val brush = remember(shader) { ShaderBrush(shader) }
        SideEffect {
            shader.setColorUniform("iTarget", targetBackground.toArgb())
            shader.setColorUniform("iColor0", SoundlyBluePalette.AbyssalIndigo.toArgb())
            shader.setColorUniform("iColor1", SoundlyBluePalette.DeepCobalt.toArgb())
            shader.setColorUniform("iColor2", SoundlyBluePalette.ElectricRoyal.toArgb())
            shader.setColorUniform("iColor3", SoundlyBluePalette.RadiantAzure.toArgb())
            shader.setColorUniform("iColor4", SoundlyBluePalette.LuminousIce.toArgb())
        }
        Canvas(modifier) {
            val now = progress.value
            val center = anchor()
            val swell = 26.dp.toPx()
            val reach = reachFrom(center, size.width, size.height) + swell
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iCenter", center.x, center.y)
            shader.setFloatUniform("iFront", lerp(startRadius, reach, OnboardingTimeline.exitFront(now)))
            shader.setFloatUniform("iWake", reach * OnboardingTimeline.exitWake(now))
            shader.setFloatUniform("iSwell", swell)
            shader.setFloatUniform("iTime", now * 1.6f)
            drawRect(brush)
        }
    } else {
        Canvas(modifier) {
            val now = progress.value
            val center = anchor()
            val reach = reachFrom(center, size.width, size.height)
            val front = lerp(startRadius, reach, OnboardingTimeline.exitFront(now))
            drawCircle(
                brush = Brush.radialGradient(
                    0f to SoundlyBluePalette.AbyssalIndigo,
                    0.6f to SoundlyBluePalette.ElectricRoyal,
                    1f to SoundlyBluePalette.RadiantAzure,
                    center = center,
                    radius = front,
                ),
                radius = front,
                center = center,
            )
            drawCircle(targetBackground, reach * OnboardingTimeline.exitWake(now), center)
        }
    }
}

private fun reachFrom(center: Offset, width: Float, height: Float): Float =
    hypot(maxOf(center.x, width - center.x), maxOf(center.y, height - center.y))
