package com.soundly.inicio.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Region
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soundly.R
import com.soundly.ui.theme.SoundlyTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val PARTICLE_COUNT = 1080
private const val PI_F = PI.toFloat()

@Composable
internal fun OnboardingArtwork(
    intro: String,
    name: String,
    tagline: String,
    timeline: State<Float>,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val resources = LocalContext.current.resources
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val measurer = rememberTextMeasurer()

    val introInk = if (isDark) Color(0xFFBDBDBD) else Color(0xFF414141)
    val headlineInk = if (isDark) Color(0xFFF5F5F5) else Color(0xFF161616)
    val outlineInk = if (isDark) Color.White else Color.Black

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    // Measure text synchronously once per size so Frame 0 displays crisp WelcomeWordmark with zero delay.
    val typographyLayout = remember(canvasSize, intro, name, tagline, isDark, density) {
        if (canvasSize.width <= 1 || canvasSize.height <= 1) return@remember null
        val w = canvasSize.width.toFloat()
        val h = canvasSize.height.toFloat()
        val heroHeight = maxOf(h - with(density) { 108.dp.toPx() }, h * 0.64f)
        val titleInset = minOf(with(density) { 40.dp.toPx() }, w * 0.10f)
        val titleOrigin = Offset(titleInset, minOf(with(density) { 74.dp.toPx() }, heroHeight * 0.12f))
        val availableWidth = w - 2f * titleInset

        val introStyle = SoundlyTypography.bodyLarge.copy(fontSize = 27.sp)
        val headlineStyle = SoundlyTypography.titleLarge.copy(fontSize = 51.sp)
        val naturalIntro = measurer.measure(intro, introStyle, softWrap = false, maxLines = 1)
        val naturalName = measurer.measure(name, headlineStyle, softWrap = false, maxLines = 1)
        val fit = minOf(
            1f,
            availableWidth / maxOf(naturalIntro.size.width, naturalName.size.width).coerceAtLeast(1),
            heroHeight * 0.39f / (naturalIntro.size.height + naturalName.size.height).coerceAtLeast(1)
        )
        val introLayout = if (fit == 1f) naturalIntro else measurer.measure(
            intro, introStyle.copy(fontSize = introStyle.fontSize * fit), softWrap = false, maxLines = 1
        )
        val nameLayout = if (fit == 1f) naturalName else measurer.measure(
            name, headlineStyle.copy(fontSize = headlineStyle.fontSize * fit), softWrap = false, maxLines = 1
        )
        val wordmark = WelcomeWordmark(
            intro = introLayout,
            name = nameLayout,
            origin = titleOrigin,
            gap = with(density) { 2.dp.toPx() },
            introInk = introInk,
            nameInk = headlineInk,
        )

        val taglineStyle = SoundlyTypography.bodyLarge.copy(fontSize = 25.sp)
        val naturalTagline = measurer.measure(tagline, taglineStyle, softWrap = false, maxLines = 1)
        val taglineFit = minOf(1f, availableWidth / naturalTagline.size.width.coerceAtLeast(1))
        val taglineLayout = if (taglineFit == 1f) naturalTagline else measurer.measure(
            tagline, taglineStyle.copy(fontSize = taglineStyle.fontSize * taglineFit), softWrap = false, maxLines = 1
        )
        val taglineBounds = Rect(titleOrigin, Size(taglineLayout.size.width.toFloat(), taglineLayout.size.height.toFloat()))

        val finalStyle = headlineStyle.copy(fontSize = 76.sp)
        val naturalFinalName = measurer.measure(name, finalStyle, softWrap = false, maxLines = 1)
        val finalFit = minOf(
            1f,
            availableWidth / naturalFinalName.size.width.coerceAtLeast(1),
            heroHeight * 0.32f / naturalFinalName.size.height.coerceAtLeast(1)
        )
        val finalName = if (finalFit == 1f) naturalFinalName else measurer.measure(
            name, finalStyle.copy(fontSize = finalStyle.fontSize * finalFit), softWrap = false, maxLines = 1
        )
        val finalNameBounds = Rect(titleOrigin, Size(finalName.size.width.toFloat(), finalName.size.height.toFloat()))

        TypographyLayouts(
            width = w,
            height = h,
            heroHeight = heroHeight,
            titleOrigin = titleOrigin,
            wordmark = wordmark,
            taglineLayout = taglineLayout,
            taglineBounds = taglineBounds,
            finalName = finalName,
            finalNameBounds = finalNameBounds,
            pointRadius = with(density) { 0.95.dp.toPx() },
        )
    }

    // Offload all 5 bitmap rasterizations + Region contour tracing + particle packing off the UI thread.
    var bakedScene by remember { mutableStateOf<BakedParticleScene?>(null) }
    LaunchedEffect(typographyLayout, isDark, density, layoutDirection) {
        val layouts = typographyLayout ?: return@LaunchedEffect
        bakedScene = withContext(Dispatchers.Default) {
            bakeParticleScene(
                resources = resources,
                density = density,
                layoutDirection = layoutDirection,
                layouts = layouts,
                introInk = introInk,
                headlineInk = headlineInk,
                outlineInk = outlineInk,
            )
        }
    }

    // Pre-allocated native Paint & reusable scratch buffers for zero-GC 120Hz rendering.
    val renderer = remember { ParticleBatchRenderer() }

    Spacer(
        modifier = modifier
            .onSizeChanged { if (it != canvasSize) canvasSize = it }
            .drawBehind {
                val layouts = typographyLayout ?: return@drawBehind
                val time = timeline.value
                val clock = WelcomeMotion.visualTime(time)
                val solid = smooth(WelcomeMotion.WORDMARK_FORMED.toFloat(), WelcomeMotion.SOLID_WORDMARK.toFloat(), clock)
                val finalProgress = 1f - (clock / WelcomeMotion.PLAY_FORMED).coerceIn(0f, 1f)
                val scene = bakedScene

                clipRect {
                    if (scene != null) {
                        val radius = layouts.pointRadius
                        when {
                            clock < WelcomeMotion.PLAY_FORMED -> {
                                val outlineAlpha = smooth(0.76f, 1f, finalProgress)
                                val particleAlpha = 1f - outlineAlpha
                                if (particleAlpha > 0f) {
                                    renderer.drawPlayFormation(
                                        scope = this,
                                        particles = scene.particles,
                                        clock = 1f - finalProgress,
                                        radius = radius,
                                        alpha = particleAlpha,
                                        primaryFromArgb = outlineInk.toArgb(),
                                        accentFromArgb = introInk.toArgb(),
                                        playArgb = headlineInk.toArgb(),
                                    )
                                }
                                renderer.drawPackedDots(
                                    scope = this,
                                    dots = scene.outline,
                                    radius = radius,
                                    alpha = outlineAlpha,
                                    primaryArgb = outlineInk.toArgb(),
                                    accentArgb = introInk.toArgb(),
                                )
                            }
                            clock < WelcomeMotion.WORDMARK_FORMED -> {
                                renderer.drawPlayPressure(
                                    scope = this,
                                    particles = scene.particles,
                                    center = scene.playCenter,
                                    clock = clock,
                                    radius = radius,
                                    playArgb = headlineInk.toArgb(),
                                    toPrimaryArgb = headlineInk.toArgb(),
                                    toAccentArgb = introInk.toArgb(),
                                )
                            }
                            solid < 1f -> {
                                renderer.drawPackedDots(
                                    scope = this,
                                    dots = scene.letters,
                                    radius = radius,
                                    alpha = 1f - solid,
                                    primaryArgb = headlineInk.toArgb(),
                                    accentArgb = introInk.toArgb(),
                                )
                            }
                        }

                        val taglineProgress = WelcomeMotion.taglineProgress(time)
                        if (taglineProgress > 0f) {
                            val taglineSolid = smooth(0.69f, 1f, taglineProgress)
                            val taglineAlpha = taglineSolid * (1f - smooth(0.03f, 0.29f, finalProgress))
                            if (taglineAlpha > 0f) {
                                drawText(layouts.taglineLayout, color = introInk, topLeft = layouts.titleOrigin, alpha = taglineAlpha)
                            }
                            if (taglineSolid < 1f) {
                                renderer.drawTextParticles(
                                    scope = this,
                                    particles = scene.taglineParticles,
                                    time = taglineProgress,
                                    radius = radius,
                                    alpha = 1f - taglineSolid,
                                    colorArgb = introInk.toArgb(),
                                )
                            }
                        }

                        if (finalProgress > 0f) {
                            val nameAlpha = smooth(0.77f, 1f, finalProgress)
                            val particleAlpha = smooth(0f, 0.22f, finalProgress) * (1f - nameAlpha)
                            if (particleAlpha > 0f) {
                                val blendArgb = lerpArgb(introInk.toArgb(), headlineInk.toArgb(), finalProgress)
                                renderer.drawTextParticles(
                                    scope = this,
                                    particles = scene.finalNameParticles,
                                    time = finalProgress,
                                    radius = radius,
                                    alpha = particleAlpha,
                                    colorArgb = blendArgb,
                                )
                            }
                            if (nameAlpha > 0f) {
                                drawText(layouts.finalName, color = headlineInk, topLeft = layouts.titleOrigin, alpha = nameAlpha)
                            }
                        }
                    }

                    if (solid > 0f) layouts.wordmark.draw(this, solid)
                }
            }
    )
}

private class TypographyLayouts(
    val width: Float,
    val height: Float,
    val heroHeight: Float,
    val titleOrigin: Offset,
    val wordmark: WelcomeWordmark,
    val taglineLayout: TextLayoutResult,
    val taglineBounds: Rect,
    val finalName: TextLayoutResult,
    val finalNameBounds: Rect,
    val pointRadius: Float,
)

private class BakedParticleScene(
    val playCenter: Offset,
    val outline: PackedDots,
    val letters: PackedDots,
    val particles: PackedWelcomeParticles,
    val taglineParticles: PackedTextParticles,
    val finalNameParticles: PackedTextParticles,
)

private class PackedDots(
    val primaryCoords: FloatArray,
    val accentCoords: FloatArray,
)

private class PackedWelcomeParticles(
    val count: Int,
    val fromX: FloatArray,
    val fromY: FloatArray,
    val playX: FloatArray,
    val playY: FloatArray,
    val toX: FloatArray,
    val toY: FloatArray,
    val arcX: FloatArray,
    val arcY: FloatArray,
    val delay: FloatArray,
    val fromIsAccent: BooleanArray,
    val toIsAccent: BooleanArray,
)

private class PackedTextParticles(
    val count: Int,
    val srcX: FloatArray,
    val srcY: FloatArray,
    val dstX: FloatArray,
    val dstY: FloatArray,
    val curveX: FloatArray,
    val curveY: FloatArray,
    val delay: FloatArray,
)

private class ParticleBatchRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private var primaryScratch = FloatArray(PARTICLE_COUNT * 2)
    private var accentScratch = FloatArray(PARTICLE_COUNT * 2)

    private fun ensureScratchCapacity(pointCount: Int) {
        val needed = pointCount * 2
        if (primaryScratch.size < needed) primaryScratch = FloatArray(needed)
        if (accentScratch.size < needed) accentScratch = FloatArray(needed)
    }

    fun drawPackedDots(
        scope: DrawScope,
        dots: PackedDots,
        radius: Float,
        alpha: Float,
        primaryArgb: Int,
        accentArgb: Int,
    ) {
        if (alpha <= 0f) return
        val aByte = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (aByte <= 0) return
        paint.strokeWidth = radius * 2f
        scope.drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (dots.primaryCoords.isNotEmpty()) {
                paint.color = withAlphaByte(primaryArgb, aByte)
                native.drawPoints(dots.primaryCoords, paint)
            }
            if (dots.accentCoords.isNotEmpty()) {
                paint.color = withAlphaByte(accentArgb, aByte)
                native.drawPoints(dots.accentCoords, paint)
            }
        }
    }

    fun drawPlayFormation(
        scope: DrawScope,
        particles: PackedWelcomeParticles,
        clock: Float,
        radius: Float,
        alpha: Float,
        primaryFromArgb: Int,
        accentFromArgb: Int,
        playArgb: Int,
    ) {
        val n = particles.count
        if (n == 0 || alpha <= 0f) return
        val aByte = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (aByte <= 0) return
        ensureScratchCapacity(n)

        var pIdx = 0
        var aIdx = 0
        val pBuf = primaryScratch
        val aBuf = accentScratch

        val fx = particles.fromX
        val fy = particles.fromY
        val px = particles.playX
        val py = particles.playY
        val ax = particles.arcX
        val ay = particles.arcY
        val dl = particles.delay
        val fromAccent = particles.fromIsAccent

        for (i in 0 until n) {
            val d = dl[i]
            val progress = smooth(d * 0.70f, 0.89f + d * 0.55f, clock)
            val arcFactor = sin(progress * PI_F) * 0.56f
            val x = fx[i] + (px[i] - fx[i]) * progress + ax[i] * arcFactor
            val y = fy[i] + (py[i] - fy[i]) * progress + ay[i] * arcFactor
            if (fromAccent[i]) {
                aBuf[aIdx++] = x
                aBuf[aIdx++] = y
            } else {
                pBuf[pIdx++] = x
                pBuf[pIdx++] = y
            }
        }

        val avgProgress = smooth(0.07f, 0.94f, clock)
        paint.strokeWidth = radius * 2f
        scope.drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (pIdx > 0) {
                paint.color = withAlphaByte(lerpArgb(primaryFromArgb, playArgb, avgProgress), aByte)
                native.drawPoints(pBuf, 0, pIdx, paint)
            }
            if (aIdx > 0) {
                paint.color = withAlphaByte(lerpArgb(accentFromArgb, playArgb, avgProgress), aByte)
                native.drawPoints(aBuf, 0, aIdx, paint)
            }
        }
    }

    fun drawPlayPressure(
        scope: DrawScope,
        particles: PackedWelcomeParticles,
        center: Offset,
        clock: Float,
        radius: Float,
        playArgb: Int,
        toPrimaryArgb: Int,
        toAccentArgb: Int,
    ) {
        val n = particles.count
        if (n == 0) return
        ensureScratchCapacity(n)

        val compression = smooth(WelcomeMotion.PLAY_FORMED.toFloat(), WelcomeMotion.EXPAND.toFloat(), clock)
        val expansion = smooth(WelcomeMotion.EXPAND.toFloat(), WelcomeMotion.EXPAND + 800f, clock)
        val scaleX = 1f - 0.23f * compression + 0.67f * expansion
        val scaleY = 1f - 0.31f * compression + 0.80f * expansion
        val cx = center.x
        val cy = center.y

        var pIdx = 0
        var aIdx = 0
        val pBuf = primaryScratch
        val aBuf = accentScratch

        val px = particles.playX
        val py = particles.playY
        val tx = particles.toX
        val ty = particles.toY
        val ax = particles.arcX
        val ay = particles.arcY
        val dl = particles.delay
        val toAccent = particles.toIsAccent

        for (i in 0 until n) {
            val sx = cx + (px[i] - cx) * scaleX
            val sy = cy + (py[i] - cy) * scaleY
            val d = dl[i]
            val progress = smooth(
                WelcomeMotion.SEND_TO_WORDMARK + d * 600f,
                WelcomeMotion.WORDMARK_FORMED - 140f + d * 700f,
                clock
            )
            val arcFactor = sin(progress * PI_F)
            val x = sx + (tx[i] - sx) * progress + ax[i] * arcFactor
            val y = sy + (ty[i] - sy) * progress + ay[i] * arcFactor
            if (toAccent[i]) {
                aBuf[aIdx++] = x
                aBuf[aIdx++] = y
            } else {
                pBuf[pIdx++] = x
                pBuf[pIdx++] = y
            }
        }

        val avgProgress = smooth(
            WelcomeMotion.SEND_TO_WORDMARK + 60f,
            WelcomeMotion.WORDMARK_FORMED - 70f,
            clock
        )
        paint.strokeWidth = radius * 2f
        scope.drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            if (pIdx > 0) {
                paint.color = lerpArgb(playArgb, toPrimaryArgb, avgProgress)
                native.drawPoints(pBuf, 0, pIdx, paint)
            }
            if (aIdx > 0) {
                paint.color = lerpArgb(playArgb, toAccentArgb, avgProgress)
                native.drawPoints(aBuf, 0, aIdx, paint)
            }
        }
    }

    fun drawTextParticles(
        scope: DrawScope,
        particles: PackedTextParticles,
        time: Float,
        radius: Float,
        alpha: Float,
        colorArgb: Int,
    ) {
        val n = particles.count
        if (n == 0 || alpha <= 0f) return
        val aByte = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        if (aByte <= 0) return
        ensureScratchCapacity(n)

        var idx = 0
        val buf = primaryScratch
        val sx = particles.srcX
        val sy = particles.srcY
        val dx = particles.dstX
        val dy = particles.dstY
        val cx = particles.curveX
        val cy = particles.curveY
        val dl = particles.delay

        for (i in 0 until n) {
            val d = dl[i]
            val progress = smooth(d, 0.81f + d, time)
            val arcFactor = sin(progress * PI_F)
            buf[idx++] = sx[i] + (dx[i] - sx[i]) * progress + cx[i] * arcFactor
            buf[idx++] = sy[i] + (dy[i] - sy[i]) * progress + cy[i] * arcFactor
        }

        paint.strokeWidth = radius * 2f
        paint.color = withAlphaByte(colorArgb, aByte)
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawPoints(buf, 0, idx, paint)
        }
    }
}

private fun bakeParticleScene(
    resources: Resources,
    density: Density,
    layoutDirection: LayoutDirection,
    layouts: TypographyLayouts,
    introInk: Color,
    headlineInk: Color,
    outlineInk: Color,
): BakedParticleScene {
    val w = layouts.width
    val h = layouts.height
    val heroHeight = layouts.heroHeight

    val logoCenter = Offset(w * 0.53f, h * 0.61f)
    val playCenter = Offset(w * 0.68f, h * 0.74f)
    val logoSide = minOf(with(density) { 308.dp.toPx() }, w * 0.83f, heroHeight * 0.67f).roundToInt()
    val logoOrigin = IntOffset(
        (logoCenter.x - logoSide / 2f).roundToInt(),
        (logoCenter.y - logoSide / 2f).roundToInt()
    )
    val logoBounds = Rect(
        Offset(logoOrigin.x.toFloat(), logoOrigin.y.toFloat()),
        Size(logoSide.toFloat(), logoSide.toFloat())
    )
    val spread = minOf(w * 0.31f, heroHeight * 0.34f)

    // Decode logo off the main thread at target size (max 512px) and recycle immediately after masking.
    val rawLogo = BitmapFactory.decodeResource(
        resources,
        R.drawable.logo_soundly,
        BitmapFactory.Options().apply { inScaled = false }
    )
    val contours = try {
        val logoImage = rawLogo.asImageBitmap()
        rasterizeArtwork(density, layoutDirection, logoBounds, 380f) {
            drawLogoMask(logoImage, logoOrigin, logoSide)
        }.logoContours()
    } finally {
        rawLogo.recycle()
    }

    val outlineGap = with(density) { 4.1.dp.toPx() }
    val playGap = with(density) { 3.6.dp.toPx() }
    val letterGap = with(density) { 2.5.dp.toPx() }

    val outlineSamples = contours.flatMap { sampleContour(it, outlineGap) }
    val playMask = contours.getOrNull(1)?.placedAt(playCenter, minOf(w * 0.48f, h * 0.35f))
    val playSamples = if (playMask == null) emptyList() else {
        val (path, bounds) = playMask
        val playPath = path.asComposePath()
        rasterizeArtwork(density, layoutDirection, bounds, 240f) { drawPath(playPath, headlineInk) }
            .letterPoints(playGap, introInk.toArgb())
    }
    val letterSamples = rasterizeArtwork(density, layoutDirection, layouts.wordmark.bounds, 240f) {
        layouts.wordmark.draw(this, 1f)
    }.letterPoints(letterGap, introInk.toArgb())

    val playLetters = letterSamples.filterIndexed { index, _ -> index % 3 != 0 }.ifEmpty { letterSamples }
    val taglineLetters = letterSamples.filterIndexed { index, _ -> index % 3 == 0 }
    val taglineDots = rasterizeArtwork(density, layoutDirection, layouts.taglineBounds, 250f) {
        drawText(layouts.taglineLayout, color = introInk, topLeft = layouts.titleOrigin)
    }.letterPoints(letterGap, introInk.toArgb())
    val finalNameDots = rasterizeArtwork(density, layoutDirection, layouts.finalNameBounds, 260f) {
        drawText(layouts.finalName, color = headlineInk, topLeft = layouts.titleOrigin)
    }.letterPoints(letterGap, introInk.toArgb())

    return BakedParticleScene(
        playCenter = playCenter,
        outline = packDots(outlineSamples),
        letters = packDots(letterSamples),
        particles = packWelcomeParticles(outlineSamples, playSamples.ifEmpty { outlineSamples }, playLetters, spread),
        taglineParticles = packTextParticles(taglineLetters, taglineDots, spread * 0.38f),
        finalNameParticles = packTextParticles(taglineDots, finalNameDots, spread * 0.47f),
    )
}

private class WelcomeWordmark(
    private val intro: TextLayoutResult,
    private val name: TextLayoutResult,
    private val origin: Offset,
    gap: Float,
    private val introInk: Color,
    private val nameInk: Color
) {
    private val nameOrigin = origin + Offset(0f, intro.size.height + gap)
    private val width = maxOf(intro.size.width, name.size.width).toFloat()
    val bounds = Rect(
        origin,
        Size(width, intro.size.height + name.size.height + gap)
    )

    fun draw(scope: DrawScope, alpha: Float) = with(scope) {
        drawText(intro, color = introInk, topLeft = origin, alpha = alpha)
        drawText(name, color = nameInk, topLeft = nameOrigin, alpha = alpha)
    }
}

private class RawSample(val x: Float, val y: Float, val isAccent: Boolean)

private fun packDots(samples: List<RawSample>): PackedDots {
    var primaryCount = 0
    var accentCount = 0
    for (s in samples) {
        if (s.isAccent) accentCount++ else primaryCount++
    }
    val primary = FloatArray(primaryCount * 2)
    val accent = FloatArray(accentCount * 2)
    var pi = 0
    var ai = 0
    for (s in samples) {
        if (s.isAccent) {
            accent[ai++] = s.x
            accent[ai++] = s.y
        } else {
            primary[pi++] = s.x
            primary[pi++] = s.y
        }
    }
    return PackedDots(primary, accent)
}

private fun packWelcomeParticles(
    from: List<RawSample>,
    play: List<RawSample>,
    to: List<RawSample>,
    spread: Float,
): PackedWelcomeParticles {
    if (from.isEmpty() || play.isEmpty() || to.isEmpty()) {
        return PackedWelcomeParticles(
            0, FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0),
            FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0),
            FloatArray(0), BooleanArray(0), BooleanArray(0),
        )
    }

    val random = Random(481)
    fun pick(samples: List<RawSample>, index: Int): RawSample {
        val idx = ((index + random.nextFloat()) / PARTICLE_COUNT * samples.size).toInt().coerceIn(0, samples.lastIndex)
        return samples[idx]
    }

    val fromX = FloatArray(PARTICLE_COUNT)
    val fromY = FloatArray(PARTICLE_COUNT)
    val playX = FloatArray(PARTICLE_COUNT)
    val playY = FloatArray(PARTICLE_COUNT)
    val toX = FloatArray(PARTICLE_COUNT)
    val toY = FloatArray(PARTICLE_COUNT)
    val arcX = FloatArray(PARTICLE_COUNT)
    val arcY = FloatArray(PARTICLE_COUNT)
    val delay = FloatArray(PARTICLE_COUNT)
    val fromIsAccent = BooleanArray(PARTICLE_COUNT)
    val toIsAccent = BooleanArray(PARTICLE_COUNT)

    for (i in 0 until PARTICLE_COUNT) {
        val f = pick(from, i)
        val p = pick(play, i)
        val t = pick(to, i)
        fromX[i] = f.x
        fromY[i] = f.y
        playX[i] = p.x
        playY[i] = p.y
        toX[i] = t.x
        toY[i] = t.y
        arcX[i] = spread * (random.nextFloat() - 0.5f) * 1.45f
        arcY[i] = spread * (random.nextFloat() - 0.62f)
        delay[i] = random.nextFloat() * 0.20f
        fromIsAccent[i] = f.isAccent
        toIsAccent[i] = t.isAccent
    }

    return PackedWelcomeParticles(
        count = PARTICLE_COUNT,
        fromX = fromX,
        fromY = fromY,
        playX = playX,
        playY = playY,
        toX = toX,
        toY = toY,
        arcX = arcX,
        arcY = arcY,
        delay = delay,
        fromIsAccent = fromIsAccent,
        toIsAccent = toIsAccent,
    )
}

private fun packTextParticles(
    source: List<RawSample>,
    target: List<RawSample>,
    spread: Float,
): PackedTextParticles {
    if (source.isEmpty() || target.isEmpty()) {
        return PackedTextParticles(
            0, FloatArray(0), FloatArray(0), FloatArray(0),
            FloatArray(0), FloatArray(0), FloatArray(0), FloatArray(0),
        )
    }
    val n = target.size
    val random = Random(813)
    val srcX = FloatArray(n)
    val srcY = FloatArray(n)
    val dstX = FloatArray(n)
    val dstY = FloatArray(n)
    val curveX = FloatArray(n)
    val curveY = FloatArray(n)
    val delay = FloatArray(n)

    for (i in 0 until n) {
        val src = source[(i.toLong() * source.size / n).toInt().coerceIn(0, source.lastIndex)]
        val dst = target[i]
        srcX[i] = src.x
        srcY[i] = src.y
        dstX[i] = dst.x
        dstY[i] = dst.y
        curveX[i] = (random.nextFloat() - 0.5f) * spread * 0.85f
        curveY[i] = -spread * random.nextFloat() * 0.46f
        delay[i] = random.nextFloat() * 0.14f
    }

    return PackedTextParticles(n, srcX, srcY, dstX, dstY, curveX, curveY, delay)
}

private fun rasterizeArtwork(
    density: Density,
    layoutDirection: LayoutDirection,
    bounds: Rect,
    resolution: Float,
    drawArtwork: DrawScope.() -> Unit,
): ArtworkMask {
    val maxDim = maxOf(bounds.width, bounds.height).coerceAtLeast(1f)
    val samplingScale = resolution / maxDim
    val width = ceil(bounds.width * samplingScale).toInt().coerceAtLeast(1)
    val height = ceil(bounds.height * samplingScale).toInt().coerceAtLeast(1)
    val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(width * height)
    try {
        CanvasDrawScope().draw(
            density = density,
            layoutDirection = layoutDirection,
            canvas = Canvas(mask.asImageBitmap()),
            size = Size(width.toFloat(), height.toFloat()),
        ) {
            scale(samplingScale, samplingScale, pivot = Offset.Zero) {
                translate(-bounds.left, -bounds.top, drawArtwork)
            }
        }
        mask.getPixels(pixels, 0, width, 0, 0, width, height)
    } finally {
        mask.recycle()
    }
    return ArtworkMask(bounds.topLeft, width, height, samplingScale, pixels)
}

private class ArtworkMask(
    private val origin: Offset,
    private val width: Int,
    private val height: Int,
    private val scale: Float,
    private val pixels: IntArray,
) {
    private fun hasInk(x: Int, y: Int): Boolean = (pixels[y * width + x] ushr 24) >= 105

    fun letterPoints(gap: Float, accentArgb: Int): List<RawSample> = buildList {
        val stride = (gap * scale).roundToInt().coerceAtLeast(1)
        val accentRgb = accentArgb and 0x00FFFFFF
        for (x in stride / 2 until width step stride) {
            val rowOffset = if ((x / stride) % 2 == 0) stride / 2 else 0
            for (y in rowOffset until height step stride) {
                val px = pixels[y * width + x]
                if ((px ushr 24) >= 105) {
                    val isAccent = (px and 0x00FFFFFF) == accentRgb
                    add(
                        RawSample(
                            x = origin.x + (x + 0.5f) / scale,
                            y = origin.y + (y + 0.5f) / scale,
                            isAccent = isAccent,
                        )
                    )
                }
            }
        }
    }

    fun logoContours(): List<Path> {
        val silhouette = Region()
        for (y in 0 until height) {
            var runStart = -1
            for (x in 0..width) {
                if (x < width && hasInk(x, y)) {
                    if (runStart == -1) runStart = x
                } else if (runStart != -1) {
                    silhouette.op(runStart, y, x, y + 1, Region.Op.UNION)
                    runStart = -1
                }
            }
        }

        val contour = PathMeasure(silhouette.boundaryPath, true)
        val transform = Matrix().apply {
            setScale(1f / scale, 1f / scale)
            postTranslate(origin.x, origin.y)
        }
        val paths = mutableListOf<Pair<Float, Path>>()
        do {
            val length = contour.length
            if (length >= 32f) {
                val path = Path()
                contour.getSegment(0f, length, path, true)
                path.close()
                path.transform(transform)
                paths.add(length to path)
            }
        } while (contour.nextContour())
        return paths.sortedByDescending { it.first }.map { it.second }
    }
}

private fun sampleContour(path: Path, gap: Float): List<RawSample> {
    val measure = PathMeasure(path, true)
    val position = FloatArray(2)
    val count = (measure.length / gap).roundToInt().coerceAtLeast(1)
    return List(count) { index ->
        val offset = (index + 0.5f + (index * 0.618f % 1f - 0.5f) * 0.30f) / count
        measure.getPosTan(measure.length * offset, position, null)
        RawSample(position[0], position[1], isAccent = index % 4 == 0)
    }
}

private fun Path.placedAt(center: Offset, width: Float): Pair<Path, Rect> {
    val original = RectF()
    computeBounds(original, true)
    val height = width * original.height() / original.width().coerceAtLeast(1f)
    val corner = center - Offset(width / 2f, height / 2f)
    val bounds = Rect(corner, Size(width, height))
    val target = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
    val placement = Matrix().apply { setRectToRect(original, target, Matrix.ScaleToFit.CENTER) }
    return Path(this).apply { transform(placement) } to bounds
}

private fun DrawScope.drawLogoMask(logo: ImageBitmap, origin: IntOffset, side: Int) {
    drawImage(
        image = logo,
        dstOffset = origin,
        dstSize = IntSize(side, side),
        filterQuality = FilterQuality.Medium
    )
}

private fun withAlphaByte(argb: Int, alphaByte: Int): Int =
    ((alphaByte and 0xFF) shl 24) or (argb and 0x00FFFFFF)

private fun lerpArgb(a: Int, b: Int, fraction: Float): Int {
    val t = fraction.coerceIn(0f, 1f)
    val aa = (a ushr 24) and 0xFF
    val ar = (a ushr 16) and 0xFF
    val ag = (a ushr 8) and 0xFF
    val ab = a and 0xFF
    val ba = (b ushr 24) and 0xFF
    val br = (b ushr 16) and 0xFF
    val bg = (b ushr 8) and 0xFF
    val bb = b and 0xFF
    val oa = (aa + (ba - aa) * t).roundToInt()
    val or = (ar + (br - ar) * t).roundToInt()
    val og = (ag + (bg - ag) * t).roundToInt()
    val ob = (ab + (bb - ab) * t).roundToInt()
    return (oa shl 24) or (or shl 16) or (og shl 8) or ob
}

private fun smooth(start: Float, end: Float, value: Float): Float {
    val fraction = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return fraction * fraction * (3f - 2f * fraction)
}
