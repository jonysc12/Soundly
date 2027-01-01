package com.soundly.inicio.ui

import com.soundly.ui.componentes.rememberAmbientClock
import com.soundly.ui.componentes.ambientPhase
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import android.content.Context
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.soundly.R
import com.soundly.inicio.viewmodel.ProfilePreviewCardData
import com.soundly.inicio.viewmodel.ProfilePreviewKind
import com.soundly.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.feice.mochi.utils.rememberMochiHaptics
import kotlin.math.abs
import kotlin.math.sin

internal val ProfileCardCornerRadius: Dp = 30.dp
internal val ProfileCardShape = RoundedCornerShape(ProfileCardCornerRadius)

/** Tarjeta horizontal, con la proporción de una tarjeta de socio. */
private const val PROFILE_CARD_ASPECT = 1.58f
private val ProfileCardMaxWidth = 440.dp
private val ProfileCardPeek = 36.dp
private const val PROFILE_PHOTO_FRACTION = 0.56f
private val ProfilePhotoFadeMask = Brush.horizontalGradient(
    0.0f to Color.Transparent,
    0.22f to Color.Black.copy(alpha = 0.18f),
    0.52f to Color.Black.copy(alpha = 0.78f),
    0.74f to Color.Black,
)

internal const val PROFILE_CARD_MORPH_MS = 780
internal const val PROFILE_CARD_EXIT_MORPH_MS = 460
private const val PROFILE_SPOTLIGHT_HOLD_MS = 460L
private const val PROFILE_SHADER_CYCLE_SEC = 180f
private const val PROFILE_SHADER_CYCLE_MS = 180_000

/** Parte de la pantalla que alcanza la ola del banner en reposo (12 % + 8 % de difuminado + 5 % de onda). */
private const val PROFILE_BANNER_REACH = 0.26f

/**
 * Shared fluid shader helpers used identically by [FLUID_MORPH_SHADER] (when settled at morph = 1)
 * and [PROFILE_CARD_AGSL_SHADER] so the handoff from the descending top banner to the interactive
 * card deck is mathematically seamless.
 */
private const val SHARED_NOISE_AGSL = """
    float2 hash2(float2 p) {
        p = float2(dot(p, float2(127.1, 311.7)), dot(p, float2(269.5, 183.3)));
        return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
    }

    float gnoise(float2 p) {
        float2 i = floor(p);
        float2 f = fract(p);
        float2 u = f * f * (3.0 - 2.0 * f);
        return mix(
            mix(dot(hash2(i + float2(0.0, 0.0)), f - float2(0.0, 0.0)),
                dot(hash2(i + float2(1.0, 0.0)), f - float2(1.0, 0.0)), u.x),
            mix(dot(hash2(i + float2(0.0, 1.0)), f - float2(0.0, 1.0)),
                dot(hash2(i + float2(1.0, 1.0)), f - float2(1.0, 1.0)), u.x),
            u.y
        );
    }

    half3 evaluateCardAurora(
        float2 uv,
        float time,
        float seed,
        float reveal,
        float2 tilt,
        half3 c1,
        half3 c2,
        half3 c3
    ) {
        float t = time * 0.24 + seed * 3.7;
        float2 p = uv + tilt * 0.06;

        float warpX = gnoise(p * 1.85 + float2(t * 0.55, -t * 0.32));
        float warpY = gnoise(p * 2.10 + float2(-t * 0.38, t * 0.44) + 5.2);
        float2 warped = p + float2(warpX, warpY) * 0.24;

        float flow1 = smoothstep(-0.42, 0.62, gnoise(warped * 1.7 + float2(t * 0.28, -t * 0.18)));
        float flow2 = smoothstep(-0.28, 0.72, gnoise(warped * 2.45 - float2(t * 0.22, t * 0.26) + 2.4));

        // Rich deep base blended with luminous flowing currents for crisp white typography.
        half3 deepBase = c3 * half(0.46) + c1 * half(0.14);
        half3 midTone = mix(deepBase, c1, half(flow1 * 0.88 + 0.08));
        half3 richColor = mix(midTone, c2, half(flow2 * 0.56));

        // Upper-center luminous aurora halo behind the avatar.
        float2 orbA = float2(
            0.5 + sin(t * 0.9 + seed) * 0.24 + tilt.x * 0.14,
            0.30 + cos(t * 0.7 + seed) * 0.10 + tilt.y * 0.10
        );
        float orbGlowA = exp(-dot(uv - orbA, uv - orbA) * 3.8);
        richColor = mix(richColor, min(c2 * half(1.16) + half3(0.06), half3(1.0)), half(orbGlowA * 0.52));

        float2 orbB = float2(
            0.18 + cos(t * 0.65 + seed * 1.9) * 0.20,
            0.84 + sin(t * 0.85 + seed) * 0.08
        );
        float orbGlowB = exp(-dot(uv - orbB, uv - orbB) * 3.2);
        richColor += c1 * half(orbGlowB * 0.30);

        // Smooth bottom scrim so profile name & subtitle stay razor-legible even on bright avatars.
        float bottomScrim = smoothstep(0.44, 1.0, uv.y);
        richColor *= half(1.0 - bottomScrim * 0.42);

        // Diagonal specular glass sweep driven by reveal (on arrival) and drag tilt.
        float sweepCenter = mix(-0.65, 1.65, reveal);
        float sweepCoord = uv.x * 0.78 + uv.y * 0.52 - tilt.x * 0.22;
        float revealActive = step(0.002, reveal) * (1.0 - step(0.998, reveal));
        float sweepDist = (sweepCoord - sweepCenter) * 4.2;
        float sweepBand = exp(-(sweepDist * sweepDist)) * revealActive;
        richColor += half3(0.95, 0.97, 1.0) * half(sweepBand * 0.26);

        // Subtle interactive glass highlight reacting to tilt / touch.
        float tiltMag = clamp(length(tilt), 0.0, 1.0);
        float2 specCenter = float2(0.5 - tilt.x * 0.32, 0.26 - tilt.y * 0.24);
        float spec = exp(-dot(uv - specCenter, uv - specCenter) * 4.0) * tiltMag;
        richColor += half3(1.0) * half(spec * 0.22);

        // Delicate top-edge inner sheen.
        float topRim = (1.0 - smoothstep(0.0, 0.16, uv.y)) * 0.11;
        richColor += half3(1.0) * half(topRim);

        return clamp(richColor, half3(0.0), half3(1.0));
    }
"""

private const val FLUID_MORPH_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float4 iCardRect;
    uniform float iCardRadius;
    uniform float iMorph;
    uniform float iReveal;
    uniform float iBackdropOnly;
    layout(color) uniform half4 color1;
    layout(color) uniform half4 color2;
    layout(color) uniform half4 color3;
    layout(color) uniform half4 cardColor1;
    layout(color) uniform half4 cardColor2;
    layout(color) uniform half4 cardColor3;

    $SHARED_NOISE_AGSL

    float sdRoundedBox(float2 p, float2 halfSize, float radius) {
        float2 q = abs(p) - halfSize + radius;
        return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - radius;
    }

    half4 main(float2 fragCoord) {
        float2 res = max(iResolution, float2(1.0));
        float2 uv = fragCoord / res;
        float t = iTime * 0.2;

        float2 cardSize = max(float2(1.0), iCardRect.zw - iCardRect.xy);
        float2 cardUv = (fragCoord - iCardRect.xy) / cardSize;

        // Smooth ambient halo radiating softly around the card (and remaining active behind deck).
        float2 targetCenter = (iCardRect.xy + iCardRect.zw) * 0.5;
        float2 targetHalf = cardSize * 0.5;
        float targetDist = sdRoundedBox(fragCoord - targetCenter, targetHalf, min(iCardRadius, min(targetHalf.x, targetHalf.y)));

        float haloVisibility = smoothstep(0.08, 0.72, iMorph);
        float haloSpread = max(60.0, min(res.x, res.y) * 0.30);
        float halo = exp(-max(targetDist, 0.0) / haloSpread) * haloVisibility;
        half3 haloRgb = mix(cardColor1.rgb, cardColor2.rgb, half(clamp(1.0 - uv.y, 0.0, 1.0)));
        half haloAlpha = half(halo * mix(0.32, 0.26, iBackdropOnly));
        half4 haloPremul = half4(haloRgb * haloAlpha, haloAlpha);

        if (iBackdropOnly > 0.5) {
            return haloPremul;
        }

        // Banner fluid wave identical to original Steps 1 & 2 look at iMorph == 0.
        float n = gnoise(uv * 1.5 + t);
        float n2 = gnoise(uv * 2.0 - t * 0.3);
        float mixVal = smoothstep(-0.3, 0.7, n + n2);
        half4 bannerBase = mix(color1, color2, half(mixVal));
        float mixVal2 = smoothstep(-0.1, 0.9, gnoise(uv * 3.0 + t * 0.1));
        half4 bannerFinal = mix(bannerBase, color3, half(mixVal2 * 0.3));

        // Staggered bounds interpolation so the top wave pours downward like liquid into the card.
        float mBottom = smoothstep(0.0, 0.76, iMorph);
        float mTop    = smoothstep(0.14, 1.0, iMorph);
        float mSides  = smoothstep(0.06, 0.94, iMorph);
        float mRadius = smoothstep(0.18, 1.0, iMorph);

        float bannerBottomPx = res.y * 0.12;
        float curLeft   = mix(-48.0, iCardRect.x, mSides);
        float curRight  = mix(res.x + 48.0, iCardRect.z, mSides);
        float curTop    = mix(-48.0, iCardRect.y, mTop);
        float curBottom = mix(bannerBottomPx, iCardRect.w, mBottom);
        float curRadius = mix(0.0, iCardRadius, mRadius);

        float2 curCenter = float2((curLeft + curRight) * 0.5, (curTop + curBottom) * 0.5);
        float2 curHalf   = max(float2(1.0), float2((curRight - curLeft) * 0.5, (curBottom - curTop) * 0.5));
        float safeRadius = min(curRadius, min(curHalf.x, curHalf.y));
        float d = sdRoundedBox(fragCoord - curCenter, curHalf, safeRadius);

        // Organic liquid wave along the bottom/sides while flowing, fading strictly to 0 on landing.
        float waveStrength = 1.0 - smoothstep(0.56, 0.96, iMorph);
        float wave = sin(uv.x * 6.0 + t * 3.0) * 0.02 + sin(uv.x * 3.0 - t * 2.0) * 0.03;
        float flightWave = sin(uv.y * 8.0 - iTime * 2.2) * 0.012 * sin(iMorph * 3.14159265);
        float bottomInfluence = smoothstep(curCenter.y - curHalf.y * 0.4, curBottom, fragCoord.y);
        float dMorphed = d - (wave * res.y * bottomInfluence + flightWave * res.x) * waveStrength;

        // Soft feathered edge on top banner sharpening smoothly into crisp glass edge on card.
        float crispness = smoothstep(0.36, 0.96, iMorph);
        float outerEdge = mix(res.y * 0.08, 1.5, crispness);
        float innerEdge = mix(-res.y * 0.04, -1.5, crispness);
        float shapeMask = smoothstep(outerEdge, innerEdge, dMorphed);

        // Evaluate card aurora identically to PROFILE_CARD_AGSL_SHADER so handoff is seamless.
        half3 cardRgb = evaluateCardAurora(
            clamp(cardUv, float2(-0.25), float2(1.25)),
            iTime,
            0.0,
            iReveal,
            float2(0.0, 0.0),
            cardColor1.rgb,
            cardColor2.rgb,
            cardColor3.rgb
        );

        float colorBlend = smoothstep(0.10, 0.86, iMorph);
        half4 shapePremul = mix(
            bannerFinal * half(shapeMask),
            half4(cardRgb * half(shapeMask), half(shapeMask)),
            half(colorBlend)
        );

        // Faint liquid trailing sheen left near top edge while descending.
        float tailFade = (1.0 - smoothstep(0.28, 0.92, iMorph)) * smoothstep(0.0, 0.16, iMorph);
        float tailMask = smoothstep(res.y * 0.22, 0.0, fragCoord.y) * tailFade * 0.28;
        half4 tailPremul = bannerFinal * half(tailMask);

        // Porter-Duff source-over: shapePremul over tailPremul over haloPremul.
        half4 under = tailPremul + haloPremul * (half(1.0) - tailPremul.a);
        return shapePremul + under * (half(1.0) - shapePremul.a);
    }
"""

private const val PROFILE_CARD_AGSL_SHADER = """
    uniform float2 iResolution;
    uniform float iTime;
    uniform float iSeed;
    uniform float iReveal;
    uniform float2 iTilt;
    layout(color) uniform half4 color1;
    layout(color) uniform half4 color2;
    layout(color) uniform half4 color3;

    $SHARED_NOISE_AGSL

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(iResolution, float2(1.0));
        half3 rgb = evaluateCardAurora(
            uv,
            iTime,
            iSeed,
            iReveal,
            iTilt,
            color1.rgb,
            color2.rgb,
            color3.rgb
        );
        return half4(rgb, half(1.0));
    }
"""

@Immutable
internal data class ProfileShaderPalette(
    val bannerC1: Color,
    val bannerC2: Color,
    val bannerC3: Color,
    val cardC1: Color,
    val cardC2: Color,
    val cardC3: Color,
    val accentPill: Color,
    val hasExtractedPhoto: Boolean,
)

@Composable
internal fun rememberProfileFallbackPalette(
    kind: ProfilePreviewKind,
): ProfileShaderPalette {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val isDark = LocalIsDarkTheme.current

    return remember(kind, primary, secondary, tertiary, isDark) {
        val (base1, base2, base3) = when (kind) {
            ProfilePreviewKind.OFFLINE -> Triple(
                primary,
                Color(ColorUtils.blendARGB(primary.toArgb(), Color.White.toArgb(), 0.28f)),
                Color(ColorUtils.blendARGB(secondary.toArgb(), Color.Black.toArgb(), 0.48f)),
            )
            ProfilePreviewKind.GUEST -> Triple(
                tertiary,
                Color(ColorUtils.blendARGB(tertiary.toArgb(), Color.White.toArgb(), 0.30f)),
                Color(ColorUtils.blendARGB(primary.toArgb(), Color.Black.toArgb(), 0.52f)),
            )
            ProfilePreviewKind.YOUTUBE -> Triple(
                Color(0xFFD9304E),
                Color(0xFFFF7A6B),
                Color(0xFF471225),
            )
        }

        val bannerAlpha1 = if (isDark) 0.52f else 0.44f
        val bannerAlpha2 = if (isDark) 0.32f else 0.28f
        val bannerAlpha3 = if (isDark) 0.18f else 0.16f

        ProfileShaderPalette(
            bannerC1 = base1.copy(alpha = bannerAlpha1),
            bannerC2 = base2.copy(alpha = bannerAlpha2),
            bannerC3 = base3.copy(alpha = bannerAlpha3),
            cardC1 = base1,
            cardC2 = base2,
            cardC3 = base3,
            accentPill = base2,
            hasExtractedPhoto = false,
        )
    }
}

private fun deriveCardPaletteFromBitmap(
    palette: Palette,
    fallback: ProfileShaderPalette,
    isDark: Boolean,
): ProfileShaderPalette {
    val fallbackDom = if (isDark) 0xFF1F2430.toInt() else 0xFF4A5568.toInt()
    val dominant = palette.getDominantColor(fallbackDom)
    val vibrant = palette.getVibrantColor(dominant)
    val lightVibrant = palette.getLightVibrantColor(
        ColorUtils.blendARGB(vibrant, Color.White.toArgb(), 0.28f)
    )
    val darkVibrant = palette.getDarkVibrantColor(
        ColorUtils.blendARGB(dominant, Color.Black.toArgb(), 0.50f)
    )

    // Keep card colors rich & luminous even for monochrome or very bright/dark avatars (e.g. Moon).
    val hsl1 = FloatArray(3)
    ColorUtils.colorToHSL(vibrant, hsl1)
    hsl1[1] = hsl1[1].coerceAtLeast(0.24f).coerceAtMost(0.86f)
    hsl1[2] = hsl1[2].coerceIn(0.36f, 0.62f)
    val richC1 = Color(ColorUtils.HSLToColor(hsl1))

    val hsl2 = FloatArray(3)
    ColorUtils.colorToHSL(lightVibrant, hsl2)
    hsl2[1] = hsl2[1].coerceAtLeast(0.20f).coerceAtMost(0.80f)
    hsl2[2] = hsl2[2].coerceIn(0.56f, 0.80f)
    val richC2 = Color(ColorUtils.HSLToColor(hsl2))

    val hsl3 = FloatArray(3)
    ColorUtils.colorToHSL(darkVibrant, hsl3)
    hsl3[1] = hsl3[1].coerceAtLeast(0.22f).coerceAtMost(0.75f)
    hsl3[2] = hsl3[2].coerceIn(0.14f, 0.30f)
    val richC3 = Color(ColorUtils.HSLToColor(hsl3))

    val bannerResolved = if (isDark) {
        Triple(
            Color(vibrant).copy(alpha = 0.7f),
            Color(lightVibrant).copy(alpha = 0.4f),
            Color(darkVibrant).copy(alpha = 0.2f),
        )
    } else {
        Triple(
            Color(vibrant).copy(alpha = 0.6f),
            Color(lightVibrant).copy(alpha = 0.4f),
            Color(dominant).copy(alpha = 0.2f),
        )
    }

    return fallback.copy(
        bannerC1 = bannerResolved.first,
        bannerC2 = bannerResolved.second,
        bannerC3 = bannerResolved.third,
        cardC1 = richC1,
        cardC2 = richC2,
        cardC3 = richC3,
        accentPill = richC2,
        hasExtractedPhoto = true,
    )
}

@Composable
internal fun rememberProfileShaderPalette(
    avatarModel: Any?,
    kind: ProfilePreviewKind,
    isDark: Boolean,
): ProfileShaderPalette {
    val context = LocalContext.current
    val fallback = rememberProfileFallbackPalette(kind)
    var extracted by remember(avatarModel, kind, isDark) { mutableStateOf<ProfileShaderPalette?>(null) }

    LaunchedEffect(avatarModel, kind, isDark) {
        extracted = if (avatarModel == null) {
            null
        } else {
            extractProfilePalette(context, avatarModel, fallback, isDark)
        }
    }

    return extracted ?: fallback
}

private suspend fun extractProfilePalette(
    context: Context,
    model: Any,
    fallback: ProfileShaderPalette,
    isDark: Boolean,
): ProfileShaderPalette? = runCatching {
    val request = ImageRequest.Builder(context)
        .data(model)
        .size(128)
        .allowHardware(false)
        .crossfade(false)
        .build()

    val result = withContext(Dispatchers.IO) { context.imageLoader.execute(request) }
    if (result !is SuccessResult) return@runCatching null

    withContext(Dispatchers.Default) {
        val bitmap = result.drawable.toBitmap()
        if (bitmap.width <= 0 || bitmap.height <= 0) return@withContext null
        val palette = Palette.from(bitmap).generate()
        deriveCardPaletteFromBitmap(palette, fallback, isDark)
    }
}.getOrNull()

@Composable
internal fun rememberProfileFluidTime(): State<Float> {
    val clock = rememberAmbientClock()
    return remember(clock) {
        derivedStateOf { ambientPhase(clock.longValue, PROFILE_SHADER_CYCLE_MS) * PROFILE_SHADER_CYCLE_SEC }
    }
}

@Composable
internal fun ProfileMorphBackdrop(
    timeState: State<Float>,
    morphProgress: State<Float>,
    shimmerProgress: State<Float>,
    targetCardRect: Rect,
    cardCornerRadiusPx: Float,
    showFullMorph: Boolean,
    bannerC1: State<Color>,
    bannerC2: State<Color>,
    bannerC3: State<Color>,
    cardC1: State<Color>,
    cardC2: State<Color>,
    cardC3: State<Color>,
    haloC1: State<Color>,
    haloC2: State<Color>,
    onRootPositioned: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember {
            runCatching { RuntimeShader(FLUID_MORPH_SHADER) }.getOrNull()
        }
        if (shader != null) {
            val shaderBrush = remember(shader) { ShaderBrush(shader) }
            Canvas(
                modifier = modifier
                    .fillMaxSize()
                    // Capa propia: al moverse la ola no se vuelve a grabar la página que captura el vidrio.
                    .graphicsLayer()
                    .onGloballyPositioned { coords ->
                        onRootPositioned(coords.positionInRoot())
                    }
                    .onSizeChanged { size ->
                        shader.setFloatUniform("iResolution", size.width.toFloat(), size.height.toFloat())
                    },
            ) {
                val morph = morphProgress.value
                val rect = if (targetCardRect != Rect.Zero) {
                    targetCardRect
                } else {
                    val fallbackW = (size.width * 0.84f).coerceAtMost(size.width - 48f)
                    val fallbackH = fallbackW / PROFILE_CARD_ASPECT
                    val left = (size.width - fallbackW) * 0.5f
                    val top = (size.height - fallbackH) * 0.48f
                    Rect(left, top, left + fallbackW, top + fallbackH)
                }

                // Skip drawing entirely when idle banner has transparent colors (no avatar on steps 1/2).
                val hasVisibleBanner = bannerC1.value.alpha > 0.005f ||
                    bannerC2.value.alpha > 0.005f ||
                    bannerC3.value.alpha > 0.005f
                if (!hasVisibleBanner && morph <= 0.002f) return@Canvas

                val backdropOnly = if (showFullMorph) 0f else 1f
                shader.setFloatUniform("iResolution", size.width, size.height)
                // El halo que queda tras las tarjetas no se mueve: sin leer el reloj, no se redibuja.
                if (showFullMorph) shader.setFloatUniform("iTime", timeState.value)
                shader.setFloatUniform("iCardRect", rect.left, rect.top, rect.right, rect.bottom)
                shader.setFloatUniform("iCardRadius", cardCornerRadiusPx)
                shader.setFloatUniform("iMorph", morph)
                shader.setFloatUniform("iReveal", shimmerProgress.value)
                shader.setFloatUniform("iBackdropOnly", backdropOnly)
                shader.setColorUniform("color1", bannerC1.value.toArgb())
                shader.setColorUniform("color2", bannerC2.value.toArgb())
                shader.setColorUniform("color3", bannerC3.value.toArgb())

                // During deck handoff, ambient halo seamlessly adopts the currently front card's palette.
                val activeC1 = if (showFullMorph) cardC1.value else haloC1.value
                val activeC2 = if (showFullMorph) cardC2.value else haloC2.value
                shader.setColorUniform("cardColor1", activeC1.toArgb())
                shader.setColorUniform("cardColor2", activeC2.toArgb())
                shader.setColorUniform("cardColor3", cardC3.value.toArgb())

                val reach = if (morph <= 0.002f) size.height * PROFILE_BANNER_REACH else size.height
                drawRect(brush = shaderBrush, size = Size(size.width, reach))
            }
            return
        }
    }

    // Fallback for API < 33 (Android 12 and below): smooth morphing rounded gradient card & halo.
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                onRootPositioned(coords.positionInRoot())
            },
    ) {
        val morph = morphProgress.value
        val hasBanner = bannerC1.value.alpha > 0.005f || bannerC2.value.alpha > 0.005f
        if (!hasBanner && morph <= 0.002f) return@Canvas

        val rect = if (targetCardRect != Rect.Zero) {
            targetCardRect
        } else {
            val fallbackW = size.width * 0.84f
            val fallbackH = fallbackW / PROFILE_CARD_ASPECT
            val left = (size.width - fallbackW) * 0.5f
            val top = (size.height - fallbackH) * 0.48f
            Rect(left, top, left + fallbackW, top + fallbackH)
        }

        if (showFullMorph) {
            val mBottom = FastOutSlowInEasing.transform((morph / 0.76f).coerceIn(0f, 1f))
            val mTop = FastOutSlowInEasing.transform(((morph - 0.14f) / 0.86f).coerceIn(0f, 1f))
            val mSides = FastOutSlowInEasing.transform(((morph - 0.06f) / 0.88f).coerceIn(0f, 1f))
            val left = androidx.compose.ui.util.lerp(0f, rect.left, mSides)
            val right = androidx.compose.ui.util.lerp(size.width, rect.right, mSides)
            val top = androidx.compose.ui.util.lerp(0f, rect.top, mTop)
            val bottom = androidx.compose.ui.util.lerp(size.height * 0.16f, rect.bottom, mBottom)
            val radius = cardCornerRadiusPx * morph

            val topColor = lerp(bannerC1.value, cardC1.value, morph)
            val botColor = lerp(bannerC3.value, cardC3.value, morph)
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(topColor, botColor), startY = top, endY = bottom),
                topLeft = Offset(left, top),
                size = Size((right - left).coerceAtLeast(1f), (bottom - top).coerceAtLeast(1f)),
                cornerRadius = CornerRadius(radius, radius),
            )
        } else {
            val center = Offset(rect.center.x, rect.center.y)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(haloC1.value.copy(alpha = 0.28f * morph), Color.Transparent),
                    center = center,
                    radius = size.minDimension * 0.72f,
                ),
                center = center,
                radius = size.minDimension * 0.72f,
            )
        }
    }
}

@Composable
private fun ProfileCardAgslSurface(
    palette: ProfileShaderPalette,
    timeState: State<Float>,
    seed: Float,
    shimmerProgress: State<Float>,
    tiltProvider: () -> Offset,
    modifier: Modifier = Modifier,
) {
    val c1 by animateColorAsState(palette.cardC1, tween(650), label = "cardC1")
    val c2 by animateColorAsState(palette.cardC2, tween(650), label = "cardC2")
    val c3 by animateColorAsState(palette.cardC3, tween(650), label = "cardC3")

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember {
            runCatching { RuntimeShader(PROFILE_CARD_AGSL_SHADER) }.getOrNull()
        }
        if (shader != null) {
            val shaderBrush = remember(shader) { ShaderBrush(shader) }
            Canvas(modifier = modifier.fillMaxSize()) {
                val tilt = tiltProvider()
                shader.setFloatUniform("iResolution", size.width, size.height)
                shader.setFloatUniform("iTime", timeState.value)
                shader.setFloatUniform("iSeed", seed)
                shader.setFloatUniform("iReveal", shimmerProgress.value)
                shader.setFloatUniform("iTilt", tilt.x, tilt.y)
                shader.setColorUniform("color1", c1.toArgb())
                shader.setColorUniform("color2", c2.toArgb())
                shader.setColorUniform("color3", c3.toArgb())
                drawRect(brush = shaderBrush)
            }
            return
        }
    }

    // Fallback gradient for pre-Android 13 devices.
    Canvas(modifier = modifier.fillMaxSize()) {
        val tilt = tiltProvider()
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(c2.copy(alpha = 0.85f), c1, c3),
            ),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2.copy(alpha = 0.48f), Color.Transparent),
                center = Offset(
                    x = size.width * (0.5f + tilt.x * 0.18f),
                    y = size.height * (0.28f + tilt.y * 0.14f),
                ),
                radius = size.width * 0.72f,
            ),
        )
    }
}

@Composable
internal fun ProfilePreviewDeck(
    draftCard: ProfilePreviewCardData,
    draftPalette: ProfileShaderPalette,
    otherProfiles: List<ProfilePreviewCardData>,
    timeState: State<Float>,
    isActiveStep: Boolean,
    morphProgress: State<Float>,
    shimmerProgress: State<Float>,
    onCardSlotMeasured: (Rect) -> Unit,
    onFrontPaletteChanged: (ProfileShaderPalette) -> Unit,
    onMorphHandoffChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val haptics = rememberMochiHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val cards = remember(draftCard, otherProfiles) {
        buildList {
            add(draftCard)
            addAll(otherProfiles)
        }
    }
    val cardCount = cards.size

    // Resolve palettes for every card so each peeking card displays its own live AGSL colors.
    val resolvedPalettes = cards.map { card ->
        if (card.isCurrentDraft) {
            draftPalette
        } else {
            key(card.id) {
                rememberProfileShaderPalette(
                    avatarModel = card.avatarModel,
                    kind = card.kind,
                    isDark = isDark,
                )
            }
        }
    }

    val pagerState = rememberPagerState { cardCount }
    val front = pagerState.currentPage.coerceIn(0, cardCount - 1)
    LaunchedEffect(front, resolvedPalettes) {
        resolvedPalettes.getOrNull(front)?.let(onFrontPaletteChanged)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.drop(1).collect { haptics.tick() }
    }

    val contentReveal = remember { Animatable(0f) }
    val deckSpread = remember { Animatable(0f) }
    var handoffComplete by remember { mutableStateOf(false) }
    var hasFannedOut by remember { mutableStateOf(false) }

    LaunchedEffect(isActiveStep) {
        if (isActiveStep) {
            handoffComplete = false
            hasFannedOut = false
            onMorphHandoffChanged(false)
            contentReveal.snapTo(0f)
            deckSpread.snapTo(0f)
            pagerState.scrollToPage(0)

            // Wait for the top AGSL fluid to start pouring downward, then crystallize photo & name.
            launch {
                delay(280L)
                contentReveal.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }

            // Wait until the liquid morph lands into the card rect.
            delay(PROFILE_CARD_MORPH_MS.toLong())
            handoffComplete = true
            onMorphHandoffChanged(true)
        } else {
            handoffComplete = false
            hasFannedOut = false
            onMorphHandoffChanged(false)
            contentReveal.snapTo(0f)
            deckSpread.snapTo(0f)
        }
    }

    // Separate effect so late-arriving profiles fan out smoothly without restarting the hero morph.
    LaunchedEffect(isActiveStep, handoffComplete, cardCount > 1) {
        if (isActiveStep && handoffComplete && cardCount > 1 && !hasFannedOut) {
            hasFannedOut = true
            delay(PROFILE_SPOTLIGHT_HOLD_MS)
            deckSpread.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.64f,
                    stiffness = 175f,
                ),
            )
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            contentAlignment = Alignment.Center,
        ) {
            val shadowRoom = 28.dp
            val sidePeek = if (cardCount > 1) ProfileCardPeek else 20.dp
            val cardWidth = minOf(
                maxWidth - sidePeek * 2,
                ProfileCardMaxWidth,
                (maxHeight - shadowRoom * 2) * PROFILE_CARD_ASPECT,
            ).coerceAtLeast(220.dp)
            val cardHeight = cardWidth / PROFILE_CARD_ASPECT

            // Ancla sin transformar: el rectángulo exacto en el que aterriza el fluido AGSL.
            Box(
                modifier = Modifier
                    .size(width = cardWidth, height = cardHeight)
                    .onGloballyPositioned { coords ->
                        if (coords.size.width > 0 && coords.size.height > 0) {
                            onCardSlotMeasured(Rect(coords.positionInRoot(), coords.size.toSize()))
                        }
                    },
            )

            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(horizontal = (maxWidth - cardWidth) / 2),
                pageSpacing = 12.dp,
                beyondViewportPageCount = 1,
                userScrollEnabled = handoffComplete && cardCount > 1,
                key = { cards[it].id },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight + shadowRoom * 2),
            ) { page ->
                val card = cards[page]
                // Hasta que el fluido se asienta solo se ve el texto del borrador, encima de él.
                if (!handoffComplete && !card.isCurrentDraft) return@HorizontalPager
                val offsetFromFront: () -> Float = {
                    (page - pagerState.currentPage - pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ProfileCard(
                        card = card,
                        palette = resolvedPalettes[page],
                        seed = if (card.isCurrentDraft) 0f else page * 2.13f + 0.7f,
                        surfaceVisible = handoffComplete,
                        timeState = timeState,
                        shimmerProgress = shimmerProgress,
                        borderProgress = { if (card.isCurrentDraft) morphProgress.value else 1f },
                        contentProgress = { if (card.isCurrentDraft) contentReveal.value else 1f },
                        offsetFromFront = offsetFromFront,
                        modifier = Modifier
                            .size(width = cardWidth, height = cardHeight)
                            .graphicsLayer {
                                val offset = offsetFromFront()
                                val scale = 1f - 0.08f * abs(offset)
                                // Encoge hacia el borde que asoma, para que la vecina no se esconda.
                                transformOrigin = TransformOrigin(if (offset > 0f) 0f else 1f, 0.5f)
                                scaleX = scale
                                scaleY = scale
                                alpha = if (card.isCurrentDraft) 1f else deckSpread.value.coerceIn(0f, 1f)
                            }
                            .then(
                                if (page != front) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { scope.launch { pagerState.animateScrollToPage(page) } }
                                } else {
                                    Modifier
                                }
                            ),
                    )
                }
            }
        }

        if (cardCount > 1) {
            Row(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .graphicsLayer { alpha = ((deckSpread.value - 0.15f) / 0.85f).coerceIn(0f, 1f) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                cards.forEachIndexed { index, _ ->
                    val selected = index == front
                    val dotWidth by animateDpAsState(
                        targetValue = if (selected) 20.dp else 7.dp,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                        label = "profileDeckDotW",
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (selected) {
                            resolvedPalettes[index].accentPill
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
                        },
                        animationSpec = tween(260),
                        label = "profileDeckDotColor",
                    )
                    Box(
                        modifier = Modifier
                            .size(width = dotWidth, height = 7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                }
            }
        }
    }
}

/** Superficie viva, foto fundida en el lado derecho e identidad a la izquierda. */
@Composable
private fun ProfileCard(
    card: ProfilePreviewCardData,
    palette: ProfileShaderPalette,
    seed: Float,
    surfaceVisible: Boolean,
    timeState: State<Float>,
    shimmerProgress: State<Float>,
    borderProgress: () -> Float,
    contentProgress: () -> Float,
    offsetFromFront: () -> Float,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    // Cuanto más clara es la tarjeta, más se oscurece el lado del texto blanco.
    val textScrim = remember(palette) {
        val lightness = maxOf(palette.cardC1.luminance(), palette.cardC2.luminance(), palette.cardC3.luminance())
        val strength = (0.10f + lightness * 0.75f).coerceAtMost(0.62f)
        Brush.horizontalGradient(
            0f to Color.Black.copy(alpha = strength),
            0.45f to Color.Black.copy(alpha = strength * 0.72f),
            0.80f to Color.Transparent,
        )
    }
    Box(
        modifier = modifier
            .then(
                if (surfaceVisible) {
                    Modifier.shadow(
                        elevation = 18.dp,
                        shape = ProfileCardShape,
                        ambientColor = palette.cardC1.copy(alpha = if (isDark) 0.45f else 0.30f),
                        spotColor = palette.cardC1.copy(alpha = if (isDark) 0.55f else 0.36f),
                    )
                } else {
                    Modifier
                }
            )
            .clip(ProfileCardShape),
    ) {
        if (surfaceVisible) {
            ProfileCardAgslSurface(
                palette = palette,
                timeState = timeState,
                seed = seed,
                shimmerProgress = shimmerProgress,
                tiltProvider = { Offset(-offsetFromFront() * 0.9f, 0f) },
            )
        }
        ProfileCardPhoto(
            card = card,
            contentProgress = contentProgress,
            offsetFromFront = offsetFromFront,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = contentProgress() }
                .background(textScrim),
        )
        ProfileCardIdentity(card = card, contentProgress = contentProgress)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = borderProgress() }
                .border(width = 1.dp, brush = ProfileCardRimBrush, shape = ProfileCardShape),
        )
    }
}

private val ProfileCardRimBrush = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.40f), Color.White.copy(alpha = 0.08f)),
)

private val ProfilePreviewKind.badgeIcon: ImageVector
    get() = when (this) {
        ProfilePreviewKind.OFFLINE -> Icons.Rounded.PhoneAndroid
        ProfilePreviewKind.GUEST -> Icons.Rounded.AutoAwesome
        ProfilePreviewKind.YOUTUBE -> Icons.Rounded.Cloud
    }

@Composable
private fun ProfileCardPhoto(
    card: ProfilePreviewCardData,
    contentProgress: () -> Float,
    offsetFromFront: () -> Float,
    modifier: Modifier = Modifier,
) {
    val photoModifier = modifier
        .fillMaxHeight()
        .fillMaxWidth(PROFILE_PHOTO_FRACTION)
    if (card.avatarModel == null) {
        Box(modifier = photoModifier, contentAlignment = Alignment.Center) {
            Icon(
                imageVector = card.kind.badgeIcon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.22f),
                modifier = Modifier
                    .size(112.dp)
                    .graphicsLayer { alpha = contentProgress() },
            )
        }
        return
    }
    val context = LocalContext.current
    val request = remember(context, card.avatarModel) {
        ImageRequest.Builder(context)
            .data(card.avatarModel)
            .size(720)
            .crossfade(true)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = photoModifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                alpha = contentProgress()
            }
            .drawWithContent {
                drawContent()
                drawRect(brush = ProfilePhotoFadeMask, blendMode = BlendMode.DstIn)
            }
            .graphicsLayer {
                // Un poco más ancha que su hueco: al deslizar, la foto se mueve menos que la tarjeta.
                scaleX = 1.12f
                scaleY = 1.12f
                translationX = -offsetFromFront() * size.width * 0.06f
            },
    )
}

@Composable
private fun ProfileCardIdentity(card: ProfilePreviewCardData, contentProgress: () -> Float) {
    val badgeLabel = when (card.kind) {
        ProfilePreviewKind.OFFLINE -> stringResource(R.string.profile_badge_offline)
        ProfilePreviewKind.GUEST -> stringResource(R.string.profile_badge_guest)
        ProfilePreviewKind.YOUTUBE -> stringResource(R.string.profile_badge_yt)
    }
    val name = card.displayName.ifBlank {
        when (card.kind) {
            ProfilePreviewKind.GUEST -> stringResource(R.string.accounts_guest_title)
            ProfilePreviewKind.YOUTUBE -> "YouTube Music"
            ProfilePreviewKind.OFFLINE -> badgeLabel
        }
    }
    val subtitle = card.subtitle?.takeIf { it.isNotBlank() } ?: when (card.kind) {
        ProfilePreviewKind.OFFLINE -> stringResource(R.string.accounts_offline_desc)
        ProfilePreviewKind.GUEST -> stringResource(R.string.accounts_guest_desc)
        ProfilePreviewKind.YOUTUBE -> null
    }
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.62f)
            .padding(start = 22.dp, top = 20.dp, bottom = 20.dp)
            .graphicsLayer {
                alpha = contentProgress()
                translationX = (1f - contentProgress()) * -18.dp.toPx()
            },
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = card.kind.badgeIcon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (card.isActive) stringResource(R.string.accounts_active_label) else badgeLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (card.isActive) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF6EF7A5)),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 28.sp,
                    lineHeight = 31.sp,
                    letterSpacing = (-0.5).sp,
                ),
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
