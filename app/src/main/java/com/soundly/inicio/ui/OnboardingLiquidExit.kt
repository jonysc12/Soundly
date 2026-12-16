package com.soundly.inicio.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

private const val LIQUID_EXIT_SHADER = """
    uniform float2 iResolution;
    uniform float2 iCenter;
    uniform float iStretch;
    uniform float iExpansion;
    uniform float iTime;
    layout(color) uniform half4 color;

    float hash(float2 p) {
        return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
    }

    float noise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        f = f * f * (3.0 - 2.0 * f);
        float top = mix(hash(i), hash(i + float2(1.0, 0.0)), f.x);
        float bottom = mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x);
        return mix(top, bottom, f.y);
    }

    float roundedBox(float2 p, float2 size, float radius) {
        float2 q = abs(p) - size + radius;
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
    }

    half4 main(float2 position) {
        float2 uv = position / iResolution;
        float2 p = uv - iCenter;
        float2 circle = float2(p.x * iResolution.x / iResolution.y, p.y);
        circle += (noise(circle * 10.0 + iTime * 2.0) - 0.5) * iStretch * 0.05;

        float2 growth = float2(smoothstep(0.0, 0.6, iExpansion), smoothstep(0.4, 1.0, iExpansion));
        float2 halfSize = mix(float2(0.02), float2(1.0), growth);
        float corner = min(min(halfSize.x, halfSize.y), 0.10 * (1.0 - smoothstep(0.8, 1.0, iExpansion)));
        float morph = smoothstep(0.1, 0.9, iExpansion);
        float distance = mix(length(circle) - 0.045, roundedBox(p, halfSize, corner), morph);
        distance -= (noise(uv * 6.0 + iTime) - 0.5) * 0.1 * (1.0 - iExpansion) * iExpansion;

        float mask = 1.0 - smoothstep(-0.004, 0.004, distance);
        half a = half(mask) * color.a;
        half rim = half((1.0 - smoothstep(0.0, 0.012, abs(distance))) * (1.0 - morph) * 0.16);
        return mix(half4(color.rgb * a, a), half4(1.0), rim);
    }
"""

@Composable
internal fun OnboardingLiquidExit(
    progress: State<Float>,
    anchor: Offset,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    targetBackground: Color = MaterialTheme.colorScheme.background,
) {
    val tint = if (isDark) Color(0xE324364B) else Color(0xD4DCEAF5)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(LIQUID_EXIT_SHADER) }
        val brush = remember(shader) { ShaderBrush(shader) }
        Canvas(modifier) {
            val time = progress.value
            val stretch = sin((time / 0.23f).coerceIn(0f, 1f) * PI).toFloat()
            val expansion = FastOutSlowInEasing.transform(((time - 0.17f) / 0.83f).coerceIn(0f, 1f))
            // Melt the translucent frosted wave seamlessly into the next screen's background
            val melt = FastOutSlowInEasing.transform(((time - 0.66f) / 0.34f).coerceIn(0f, 1f))
            val resolvedColor = lerp(tint, targetBackground, melt)
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iCenter", anchor.x, anchor.y)
            shader.setFloatUniform("iStretch", stretch)
            shader.setFloatUniform("iExpansion", expansion)
            shader.setFloatUniform("iTime", time * 5f)
            shader.setColorUniform("color", resolvedColor.toArgb())
            drawRect(brush)
        }
    } else {
        Canvas(modifier) {
            val time = progress.value
            val center = Offset(size.width * anchor.x, size.height * anchor.y)
            val finalRadius = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y))
            val expansion = FastOutSlowInEasing.transform(((time - 0.17f) / 0.83f).coerceIn(0f, 1f))
            val melt = FastOutSlowInEasing.transform(((time - 0.66f) / 0.34f).coerceIn(0f, 1f))
            val resolvedColor = lerp(tint, targetBackground, melt)
            val radius = size.height * 0.045f
            drawCircle(resolvedColor, radius + (finalRadius - radius) * expansion, center)
        }
    }
}
