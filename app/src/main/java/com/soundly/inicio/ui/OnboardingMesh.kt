package com.soundly.inicio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import com.soundly.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * High-contrast blue palette anchored in `R.drawable.logo_soundly` tones, keeping clear
 * depth between deep indigo pockets, vibrant cobalt, and soft ice-sky crests.
 */
internal object SoundlyBluePalette {
    val AbyssalIndigo = Color(0xFF142A82)
    val DeepCobalt = Color(0xFF2347CC)
    val ElectricRoyal = Color(0xFF3F6EFF)
    val RadiantAzure = Color(0xFF6DA6FF)
    val LuminousIce = Color(0xFFD2E8FF)

    val LinkLight = Color(0xFF2B5CE0)
    val LinkDark = Color(0xFF7BB0FF)

    fun linkColor(isDark: Boolean): Color = if (isDark) LinkDark else LinkLight
}

// Fast AGSL text shader: calm multi-directional cross-currents (diagonal right-to-left +
// perpendicular rising breath + up-right silk crest), skipping ignition math once settled.
private const val SOUNDLY_TEXT_MESH_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float iReveal;
    layout(color) uniform half4 iBaseInk;
    layout(color) uniform half4 iColor0;
    layout(color) uniform half4 iColor1;
    layout(color) uniform half4 iColor2;
    layout(color) uniform half4 iColor3;
    layout(color) uniform half4 iColor4;

    half4 main(float2 fragCoord) {
        float2 uv = clamp(fragCoord / max(iResolution, float2(1.0)), float2(0.0), float2(1.0));
        float t = iTime;

        // Gentle, low-cost organic warp with opposing axis phases.
        float2 w = float2(uv.x * 1.18 - 0.09, uv.y * 0.92 + 0.04);
        w.x += 0.09 * sin(w.y * 3.1 + t * 0.56) + 0.04 * cos(w.x * 2.5 - t * 0.42);
        w.y += 0.09 * cos(w.x * 2.7 - t * 0.48) + 0.04 * sin(w.y * 2.3 + t * 0.36);

        // Cross-directional waves so colors swirl gently instead of marching one way.
        float waveA = 0.5 + 0.5 * sin(w.x * 2.9 + w.y * 0.9 + t * 0.78);
        float waveB = 0.5 + 0.5 * cos(w.x * 1.6 - w.y * 2.6 + t * 0.62);
        float band1 = smoothstep(0.18, 0.82, waveA);
        float band2 = smoothstep(0.22, 0.78, waveB);

        float3 c0 = float3(iColor0.rgb);
        float3 c1 = float3(iColor1.rgb);
        float3 c2 = float3(iColor2.rgb);
        float3 c3 = float3(iColor3.rgb);
        float3 c4 = float3(iColor4.rgb);

        float3 mesh = mix(c0, c2, band1);
        mesh = mix(mesh, c1, (1.0 - band1) * band2 * 0.72);
        mesh = mix(mesh, c3, band2 * band1 * 0.86);

        float sweep = 0.5 + 0.5 * sin(w.x * 2.2 + w.y * 1.7 - t * 0.92);
        float crest = sweep * sweep * sweep;
        mesh = mix(mesh, c4, crest * 0.58);

        if (iReveal >= 0.999) {
            return half4(half3(clamp(mesh, float3(0.0), float3(1.0))), 1.0);
        }

        float progress = clamp(iReveal, 0.0, 1.0);
        float wipe = uv.x * 0.88 + uv.y * 0.12;
        float front = mix(-0.34, 1.38, progress);
        float revealMask = 1.0 - smoothstep(front - 0.30, front + 0.04, wipe);
        float dist = (wipe - (front - 0.05)) * 7.5;
        float flash = exp(-dist * dist) * sin(progress * 3.14159265);

        float3 color = mix(float3(iBaseInk.rgb), mesh, revealMask);
        color = mix(color, float3(0.90, 0.96, 1.0), flash * 0.76);
        return half4(half3(clamp(color, float3(0.0), float3(1.0))), 1.0);
    }
"""

// Fast 1-fetch AGSL logo shader: reads pre-baked (R=shadowDepth, G=highSheen, B=creaseLine, A=alpha)
// once per pixel and drives counter-directional silk waves across the two overlapping shapes.
private const val SOUNDLY_LOGO_MESH_SHADER = """
    uniform shader logoMap;
    uniform float2 iResolution;
    uniform float iTime;
    uniform float iPour;
    uniform float2 iTouch;
    uniform float iPress;
    uniform float iRipple;
    layout(color) uniform half4 iShadowColor;
    layout(color) uniform half4 iColor0;
    layout(color) uniform half4 iColor1;
    layout(color) uniform half4 iColor2;
    layout(color) uniform half4 iColor3;
    layout(color) uniform half4 iColor4;

    half4 main(float2 fragCoord) {
        float2 coord = fragCoord;
        float ring = 0.0;
        if (iPress > 0.001 || iRipple < 1.0) {
            // Pressing swells the ink towards the finger; letting go sends a ring outwards.
            float2 away = fragCoord - iTouch;
            float reach = length(away) / max(iResolution.x, 1.0);
            coord -= away * iPress * 0.20 * exp(-reach * reach * 8.0);
            float wave = reach - iRipple * 1.15;
            ring = exp(-wave * wave * 110.0) * (1.0 - iRipple) * (1.0 - iRipple);
            coord -= away / max(reach, 0.02) * ring * 0.026;
        }

        half4 sampleMap = logoMap.eval(coord);
        float a = float(sampleMap.a);
        if (a <= 0.002) {
            return half4(0.0);
        }

        // The emblem pours out of a drop in the middle of its round half and reaches the tip last.
        float pourEdge = 0.0;
        if (iPour < 0.999) {
            float2 from = fragCoord / max(iResolution, float2(1.0)) - float2(0.45, 0.55);
            float angle = atan(from.y, from.x);
            float front = iPour * 0.68;
            float lead = front * (1.0 + 0.09 * sin(angle * 3.0 + iPour * 7.0) + 0.05 * sin(angle * 5.0 - iPour * 9.0));
            float depth = lead - length(from);
            a *= smoothstep(0.0, 0.010, depth);
            if (a <= 0.002) {
                return half4(0.0);
            }
            pourEdge = exp(-depth * depth * 260.0) * (1.0 - iPour);
        }

        float invA = 1.0 / max(float(sampleMap.a), 0.001);
        float shadowDepth = float(sampleMap.r) * invA;
        float highSheen = float(sampleMap.g) * invA;
        float creaseLine = float(sampleMap.b) * invA;

        float2 uv = clamp(fragCoord / max(iResolution, float2(1.0)), float2(0.0), float2(1.0));
        float t = iTime;

        // Swirl coordinates gently so the back disc and front ribbon drift in opposing directions.
        float angle = t * 0.16;
        float cs = cos(angle);
        float sn = sin(angle);
        float2 centered = uv - float2(0.5);
        float2 rot = float2(centered.x * cs - centered.y * sn, centered.x * sn + centered.y * cs) + float2(0.5);

        float2 w = rot;
        w.x += 0.10 * sin(uv.y * 3.1 - t * 0.52);
        w.y += 0.10 * cos(uv.x * 2.9 + t * 0.44);

        // Opposing flow axes: back disc drifts up-left while deep front ribbon sweeps down-right.
        float backWave = 0.5 + 0.5 * sin(w.x * 2.6 + w.y * 1.9 + t * 0.68);
        float frontWave = 0.5 + 0.5 * cos(-w.x * 2.5 + w.y * 2.2 - t * 0.62);
        float waveA = mix(backWave, frontWave, smoothstep(0.16, 0.62, shadowDepth));
        float waveB = 0.5 + 0.5 * sin(-w.x * 1.7 + w.y * 2.8 - t * 0.54);

        float band1 = smoothstep(0.18, 0.82, waveA);
        float band2 = smoothstep(0.22, 0.78, waveB);

        float3 c0 = float3(iColor0.rgb);
        float3 c1 = float3(iColor1.rgb);
        float3 c2 = float3(iColor2.rgb);
        float3 c3 = float3(iColor3.rgb);
        float3 c4 = float3(iColor4.rgb);

        float3 mesh = mix(c0, c2, band1);
        mesh = mix(mesh, c1, (1.0 - band1) * band2 * 0.72);
        mesh = mix(mesh, c3, band2 * band1 * 0.86);

        // Diagonal counter-crest moving gently perpendicular to the wordmark's highlight.
        float sweep = 0.5 + 0.5 * sin(-w.x * 1.8 + w.y * 2.6 + t * 0.76);
        float crest = sweep * sweep * sweep;
        mesh = mix(mesh, c4, crest * 0.54);

        float3 shadowTone = mix(float3(iShadowColor.rgb), mesh * 0.48, 0.30);
        float3 col = mix(mesh, shadowTone, shadowDepth * 0.66);
        col = mix(col, float3(0.86, 0.94, 1.0), highSheen * 0.28);

        // Preserve the razor-sharp iconic S-curve dividing both shapes.
        float foldSide = smoothstep(0.12, 0.46, shadowDepth);
        col = mix(col, mix(float3(iShadowColor.rgb) * 0.80, col, 0.28), creaseLine * foldSide * 0.52);
        col = mix(col, float3(0.88, 0.95, 1.0), creaseLine * (1.0 - foldSide) * 0.32);

        col = mix(col, float3(0.88, 0.95, 1.0), clamp(ring * 0.42 + pourEdge * 0.70, 0.0, 0.85));

        col = clamp(col, float3(0.0), float3(1.0));
        return half4(half3(col * a), half(a));
    }
"""

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Decodes `logo_soundly` downsampled to ~512px and precomputes (R=shadowDepth, G=highSheen,
 * B=creaseLine, A=alpha) once off the main thread so the live AGSL shader needs only 1 fetch/px.
 */
private fun buildLogoFeatureMap(source: Bitmap): Bitmap {
    val w = source.width
    val h = source.height
    val srcPixels = IntArray(w * h)
    source.getPixels(srcPixels, 0, w, 0, 0, w, h)

    val lum = FloatArray(w * h)
    val alpha = IntArray(w * h)
    for (i in srcPixels.indices) {
        val px = srcPixels[i]
        val a = (px ushr 24) and 0xFF
        alpha[i] = a
        if (a > 0) {
            // Bitmap.getPixels returns non-premultiplied ARGB in Android.
            val r = ((px ushr 16) and 0xFF) / 255f
            val g = ((px ushr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            lum[i] = r * 0.299f + g * 0.587f + b * 0.114f
        }
    }

    val step = maxOf(1, (w * 0.0034f).roundToInt())
    val outPixels = IntArray(w * h)
    for (y in 0 until h) {
        val row = y * w
        val yUp = (y - step).coerceAtLeast(0) * w
        val yDn = (y + step).coerceAtMost(h - 1) * w
        for (x in 0 until w) {
            val idx = row + x
            val a = alpha[idx]
            if (a == 0) continue

            val l = lum[idx]
            val xL = (x - step).coerceAtLeast(0)
            val xR = (x + step).coerceAtMost(w - 1)

            val lR = if (alpha[row + xR] >= 210) lum[row + xR] else l
            val lL = if (alpha[row + xL] >= 210) lum[row + xL] else l
            val lD = if (alpha[yDn + x] >= 210) lum[yDn + x] else l
            val lU = if (alpha[yUp + x] >= 210) lum[yUp + x] else l

            val edgeMag = hypot(lR - lL, lD - lU)
            val crease = smoothstep(0.042f, 0.175f, edgeMag)
            val shadow = 1f - smoothstep(0.22f, 0.56f, l)
            val sheen = smoothstep(0.60f, 0.82f, l)

            // Premultiply RGB by A to match Skia/HWUI premultiplied BitmapShader semantics.
            val af = a / 255f
            val rByte = (shadow * af * 255f).roundToInt().coerceIn(0, 255)
            val gByte = (sheen * af * 255f).roundToInt().coerceIn(0, 255)
            val bByte = (crease * af * 255f).roundToInt().coerceIn(0, 255)
            outPixels[idx] = (a shl 24) or (rByte shl 16) or (gByte shl 8) or bByte
        }
    }

    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
        setPixels(outPixels, 0, w, 0, 0, w, h)
    }
}

private fun buildFallbackBlueBrush(
    width: Float,
    height: Float,
    time: Float,
    isDark: Boolean,
    counterFlow: Boolean,
): Brush {
    val w = width.coerceAtLeast(1f)
    val h = height.coerceAtLeast(1f)
    val sign = if (counterFlow) -1f else 1f
    val ox = (sin(time * 0.48f * sign) * 0.36f + 0.25f) * w
    val oy = (cos(time * 0.38f) * 0.36f + 0.25f) * h
    val colors = if (isDark) {
        listOf(
            SoundlyBluePalette.DeepCobalt,
            SoundlyBluePalette.ElectricRoyal,
            SoundlyBluePalette.LuminousIce,
            SoundlyBluePalette.RadiantAzure,
            SoundlyBluePalette.AbyssalIndigo,
        )
    } else {
        listOf(
            SoundlyBluePalette.AbyssalIndigo,
            SoundlyBluePalette.ElectricRoyal,
            SoundlyBluePalette.RadiantAzure,
            SoundlyBluePalette.LuminousIce,
            SoundlyBluePalette.DeepCobalt,
        )
    }
    return Brush.linearGradient(
        colors = colors,
        start = Offset(ox, oy),
        end = Offset(w - ox * 0.65f, h - oy * 0.55f),
    )
}

/**
 * Illuminates ONLY the target wordmark ("Soundly") with a calm, multi-directional
 * flowing blue AGSL shader. Static uniforms are uploaded only when theme/size changes.
 */
@Composable
internal fun SoundlyIlluminatedWordmark(
    text: String,
    style: TextStyle,
    baseColor: Color,
    time: State<Float>,
    reveal: State<Float>,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val c0 = if (isDark) Color(0xFF142D96) else SoundlyBluePalette.AbyssalIndigo
    val c1 = SoundlyBluePalette.DeepCobalt
    val c2 = SoundlyBluePalette.ElectricRoyal
    val c3 = if (isDark) Color(0xFF6FAFFF) else SoundlyBluePalette.RadiantAzure
    val c4 = if (isDark) Color(0xFFDDF0FF) else Color(0xFFA8D0FF)

    val meshModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { RuntimeShader(SOUNDLY_TEXT_MESH_SHADER) }
        val brush = remember(shader) { ShaderBrush(shader) }
        val lastSize = remember(shader) { SizeHolder() }
        val lastReveal = remember(shader) { FloatHolder(-1f) }

        SideEffect {
            shader.setColorUniform("iBaseInk", baseColor.toArgb())
            shader.setColorUniform("iColor0", c0.toArgb())
            shader.setColorUniform("iColor1", c1.toArgb())
            shader.setColorUniform("iColor2", c2.toArgb())
            shader.setColorUniform("iColor3", c3.toArgb())
            shader.setColorUniform("iColor4", c4.toArgb())
        }

        modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                val progress = reveal.value.coerceIn(0f, 1f)
                if (progress <= 0.001f) return@drawWithContent
                val currentSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
                if (lastSize.size != currentSize) {
                    lastSize.size = currentSize
                    shader.setFloatUniform("iResolution", size.width, size.height)
                }
                if (lastReveal.value != progress) {
                    lastReveal.value = progress
                    shader.setFloatUniform("iReveal", progress)
                }
                shader.setFloatUniform("iTime", time.value)
                drawRect(brush = brush, blendMode = BlendMode.SrcIn)
            }
    } else {
        modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                val progress = reveal.value.coerceIn(0f, 1f)
                if (progress <= 0.001f) return@drawWithContent
                drawRect(
                    brush = buildFallbackBlueBrush(size.width, size.height, time.value, isDark, counterFlow = false),
                    alpha = progress,
                    blendMode = BlendMode.SrcIn,
                )
            }
    }

    Text(
        text = text,
        color = baseColor,
        style = style,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        modifier = meshModifier,
    )
}

/**
 * Pure, halo-free Soundly emblem filled with a single-fetch pre-baked AGSL shader whose
 * two overlapping shapes drift gently in opposing directions while preserving the S-curve line.
 * [pour] goes from an empty canvas (0) to the finished emblem (1); [touch] makes the ink follow the finger.
 */
@Composable
internal fun SoundlyMeshLogo(
    time: State<Float>,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    pour: () -> Float = { 1f },
    touch: InkTouch = remember { InkTouch() },
) {
    val context = LocalContext.current
    val useAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val preparedLogo by produceState<PreparedLogo?>(initialValue = null, context, useAgsl) {
        value = withContext(Dispatchers.Default) {
            // Downsample 1024->512 for 4× fewer texels while staying razor-sharp at ~236dp.
            val options = BitmapFactory.Options().apply {
                inScaled = false
                inSampleSize = 2
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeResource(context.resources, R.drawable.logo_soundly, options)
                ?: return@withContext PreparedLogo(bitmap = null, isFeatureMap = false)
            if (useAgsl) {
                val packed = buildLogoFeatureMap(decoded)
                decoded.recycle()
                PreparedLogo(bitmap = packed, isFeatureMap = true)
            } else {
                PreparedLogo(bitmap = decoded, isFeatureMap = false)
            }
        }
    }

    val shadowColor = Color(0xFF10226E)
    val c0 = SoundlyBluePalette.AbyssalIndigo
    val c1 = SoundlyBluePalette.DeepCobalt
    val c2 = SoundlyBluePalette.ElectricRoyal
    val c3 = SoundlyBluePalette.RadiantAzure
    val c4 = SoundlyBluePalette.LuminousIce

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Nothing is drawn for the few milliseconds the emblem takes to prepare: a still copy would flash first.
        val asset = preparedLogo ?: return@Box
        val bitmap = asset.bitmap
        if (bitmap == null) {
            Image(
                painter = painterResource(id = R.drawable.logo_soundly),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = pour() },
            )
        } else if (useAgsl && asset.isFeatureMap) {
            val shader = remember { RuntimeShader(SOUNDLY_LOGO_MESH_SHADER) }
            val brush = remember(shader) { ShaderBrush(shader) }
            val bitmapShader = remember(bitmap) {
                BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            val matrix = remember { Matrix() }
            val lastBoundSize = remember(bitmap) { SizeHolder() }

            SideEffect {
                shader.setColorUniform("iShadowColor", shadowColor.toArgb())
                shader.setColorUniform("iColor0", c0.toArgb())
                shader.setColorUniform("iColor1", c1.toArgb())
                shader.setColorUniform("iColor2", c2.toArgb())
                shader.setColorUniform("iColor3", c3.toArgb())
                shader.setColorUniform("iColor4", c4.toArgb())
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val poured = pour()
                if (poured <= 0f) return@Canvas
                val current = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
                if (lastBoundSize.size != current) {
                    lastBoundSize.size = current
                    matrix.reset()
                    matrix.setScale(
                        size.width / bitmap.width.toFloat(),
                        size.height / bitmap.height.toFloat(),
                    )
                    bitmapShader.setLocalMatrix(matrix)
                    shader.setInputShader("logoMap", bitmapShader)
                    shader.setFloatUniform("iResolution", size.width, size.height)
                }
                val finger = touch.position
                shader.setFloatUniform("iTime", time.value)
                shader.setFloatUniform("iPour", poured)
                shader.setFloatUniform("iTouch", finger.x, finger.y)
                shader.setFloatUniform("iPress", touch.press)
                shader.setFloatUniform("iRipple", touch.ripple)
                drawRect(brush = brush)
            }
        } else {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = pour()
                        compositingStrategy = CompositingStrategy.Offscreen
                    },
            ) {
                val dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
                drawImage(image = imageBitmap, dstSize = dstSize)
                drawRect(
                    brush = buildFallbackBlueBrush(size.width, size.height, time.value, isDark, counterFlow = true),
                    alpha = 0.68f,
                    blendMode = BlendMode.SrcAtop,
                )
                drawImage(
                    image = imageBitmap,
                    dstSize = dstSize,
                    alpha = 0.44f,
                    blendMode = BlendMode.Multiply,
                )
            }
        }
    }
}

private class PreparedLogo(val bitmap: Bitmap?, val isFeatureMap: Boolean)
private class SizeHolder(var size: IntSize = IntSize.Zero)
private class FloatHolder(var value: Float = 0f)
