package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.soundly.R
import com.soundly.data.repository.ArtworkShape
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal enum class WidgetBackdropStyle {
    /** Exact ModernPlayerBackdrop 4x4 artwork mesh (for MusicWidget & LyricsWidget). */
    PLAYER_MESH,
    /** Exact Player.png full-bleed artwork melting into solid mesh tint. */
    PLAYER_HERO,
    /** Exact SoundlyShowcasePalette / Home.png card (obeys Light/Dark + subtle corner glow + half-fade rim!). */
    SOUNDLY_CARD,
    /** Clean dark/light studio card for VinylDeck. */
    VINYL_STAGE,
}

internal data class WidgetThemeTokens(
    val isDark: Boolean,
    val baseColor: Color,
    val tileColor: Color,
    val accentColor: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val pillFill: Color,
    val badgeFill: Color,
    val badgeContent: Color,
    val playHaloColor: Color,
    val playCircleBg: Color,
    val playCircleFg: Color,
    val progressTrack: Color,
    val progressFill: Color,
)

/**
 * Authentic Soundly widget bitmap renderer.
 * Mirrors the real app's visual components directly:
 * - ModernPlayerBackdrop artwork mesh (4x4 flipped+rotated grid, bilinear smoothed)
 * - SoundlyShowcasePalette (true Light/Dark monochrome #0A0A0A / #FAFAFA + radial glow + half-fade specular rim)
 * - ShowcasePlayCircleButton (solid contrast circle wrapped in translucent accent halo)
 * - MiniPlayPauseButton (circular progress ring wrapping Play/Pause glyph)
 * - ArtworkShapes (real user-selected Circle/Square/Arch/Pill/Cookie/Clover cover clipping!)
 */
internal object WidgetArtRenderer {

    private val bitmapCache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    private val accentCache = LruCache<String, Int>(48)

    private const val LIKED_TOP = 0xFF9C6BFF.toInt()
    private const val LIKED_MID = 0xFF7B61FF.toInt()
    private const val LIKED_BOT = 0xFF3E7BFA.toInt()

    fun resolveAccent(artwork: Bitmap?, fallback: Int): Int {
        val valid = artwork?.takeUnless { it.isRecycled }
        if (valid == null) {
            return if (fallback == 0 || fallback == 0xFF121212.toInt()) 0xFF8C7BFF.toInt() else fallback
        }
        val key = "${valid.width}x${valid.height}:${valid.generationId}"
        synchronized(accentCache) { accentCache.get(key)?.let { return it } }
        val color = runCatching {
            val palette = Palette.from(valid).resizeBitmapArea(32 * 32).maximumColorCount(16).generate()
            palette.vibrantSwatch?.rgb
                ?: palette.lightVibrantSwatch?.rgb
                ?: palette.darkVibrantSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
                ?: fallback
        }.getOrDefault(fallback)
        synchronized(accentCache) { accentCache.put(key, color) }
        return color
    }

    /** Tokens modeled verbatim after SoundlyTheme.kt + SoundlyShowcasePalette in CloudHomeComponents.kt. */
    fun tokensFor(
        rawBgColor: Int,
        style: WidgetBackdropStyle,
        artwork: Bitmap? = null,
        session: WidgetSessionState? = null,
    ): WidgetThemeTokens {
        val rawAccent = resolveAccent(artwork, rawBgColor)
        val useDark = when (style) {
            WidgetBackdropStyle.PLAYER_HERO,
            WidgetBackdropStyle.PLAYER_MESH -> true // Full-bleed player matches Player.png (white ink on tinted mesh)
            WidgetBackdropStyle.SOUNDLY_CARD,
            WidgetBackdropStyle.VINYL_STAGE -> session?.isDark ?: true
        }
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(rawAccent, hsl)
        val accentInt = if (hsl[1] < 0.14f) {
            if (session != null && session.seedColor != 0) session.seedColor
            else if (useDark) 0xFFFFFFFF.toInt() else 0xFF0A0A0A.toInt()
        } else {
            hsl[1] = hsl[1].coerceIn(0.42f, 0.85f)
            hsl[2] = if (useDark) hsl[2].coerceIn(0.62f, 0.82f) else hsl[2].coerceIn(0.32f, 0.50f)
            ColorUtils.HSLToColor(hsl)
        }
        val accent = Color(accentInt)

        if (style == WidgetBackdropStyle.PLAYER_MESH || style == WidgetBackdropStyle.PLAYER_HERO) {
            val baseDark = tuneMeshBase(rawAccent)
            return WidgetThemeTokens(
                isDark = true,
                baseColor = Color(baseDark),
                tileColor = Color.White.copy(alpha = 0.14f),
                accentColor = accent,
                primaryText = Color.White,
                secondaryText = Color.White.copy(alpha = 0.74f),
                mutedText = Color.White.copy(alpha = 0.50f),
                pillFill = Color.White.copy(alpha = 0.18f),
                badgeFill = Color.White.copy(alpha = 0.18f),
                badgeContent = Color.White.copy(alpha = 0.94f),
                playHaloColor = accent.copy(alpha = 0.24f),
                playCircleBg = Color.White,
                playCircleFg = Color(0xFF0A0A0A),
                progressTrack = Color.White.copy(alpha = 0.26f),
                progressFill = Color.White.copy(alpha = 0.94f),
            )
        }

        // Exact SoundlyShowcasePalette from CloudHomeComponents.kt!
        val monoBg = if (useDark) 0xFF0E0E10.toInt() else 0xFFFAFAFC.toInt()
        val cardBaseInt = if (hsl[1] < 0.14f && (session == null || session.seedColor == 0)) {
            monoBg
        } else {
            ColorUtils.blendARGB(monoBg, rawAccent, if (useDark) 0.10f else 0.05f)
        }
        val tileInt = if (useDark) {
            ColorUtils.blendARGB(0xFF1A1A1E.toInt(), rawAccent, 0.08f)
        } else {
            ColorUtils.blendARGB(0xFFEEEFF4.toInt(), rawAccent, 0.04f)
        }
        val primary = if (useDark) Color.White else Color(0xFF0A0A0A)
        val secondary = if (useDark) Color(0xFFB3B3BC) else Color(0xFF55555E)
        val muted = if (useDark) Color(0xFF7D7D87) else Color(0xFF82828C)
        val pill = if (useDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
        val badgeBg = if (useDark) {
            Color(ColorUtils.blendARGB(0x26FFFFFF, accentInt, 0.35f))
        } else {
            Color(ColorUtils.blendARGB(0x14000000, accentInt, 0.22f))
        }

        return WidgetThemeTokens(
            isDark = useDark,
            baseColor = Color(cardBaseInt),
            tileColor = Color(tileInt),
            accentColor = accent,
            primaryText = primary,
            secondaryText = secondary,
            mutedText = muted,
            pillFill = pill,
            badgeFill = badgeBg,
            badgeContent = if (useDark) Color.White.copy(alpha = 0.92f) else Color(0xFF0A0A0A).copy(alpha = 0.88f),
            playHaloColor = if (useDark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f),
            playCircleBg = if (useDark) Color.White else Color(0xFF0A0A0A),
            playCircleFg = if (useDark) Color(0xFF0A0A0A) else Color.White,
            progressTrack = primary.copy(alpha = 0.18f),
            progressFill = primary.copy(alpha = 0.92f),
        )
    }

    private fun tuneMeshBase(rawColor: Int): Int {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(rawColor, hsl)
        if (hsl[1] < 0.12f) return 0xFF1A1B22.toInt()
        hsl[1] = hsl[1].coerceIn(0.32f, 0.72f)
        hsl[2] = hsl[2].coerceIn(0.20f, 0.34f)
        return ColorUtils.HSLToColor(hsl)
    }

    private fun getOrRender(key: String, producer: () -> Bitmap): Bitmap {
        synchronized(bitmapCache) { bitmapCache.get(key)?.takeUnless { it.isRecycled }?.let { return it } }
        val created = producer()
        synchronized(bitmapCache) { bitmapCache.put(key, created) }
        return created
    }

    fun clearCache() {
        synchronized(bitmapCache) { bitmapCache.evictAll() }
    }

    /** Full-bleed rectangular background bitmap (zero baked corners — launcher clips natively!). */
    fun renderCardBackground(
        cacheTag: String,
        widthPx: Int,
        heightPx: Int,
        baseColor: Int,
        artwork: Bitmap?,
        style: WidgetBackdropStyle,
        isDark: Boolean = true,
    ): Bitmap {
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "none"
        val key = "bg3|$cacheTag|$style|d$isDark|${widthPx}x${heightPx}|c$baseColor|$artId"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            when (style) {
                WidgetBackdropStyle.PLAYER_MESH -> drawModernArtworkMesh(canvas, widthPx, heightPx, baseColor, valid)
                WidgetBackdropStyle.PLAYER_HERO -> drawPlayerHeroBackdrop(canvas, widthPx, heightPx, baseColor, valid)
                WidgetBackdropStyle.SOUNDLY_CARD -> drawSoundlyShowcaseCard(canvas, widthPx, heightPx, baseColor, valid, isDark)
                WidgetBackdropStyle.VINYL_STAGE -> drawVinylStage(canvas, widthPx, heightPx, baseColor, valid, isDark)
            }
            out
        }
    }

    /**
     * Port of ModernPlayerBackdrop.kt's signature mesh:
     * 4x4 cell-averaged artwork grid, lower rows flipped & shifted sideways so it carries the real
     * cover palette without mirroring faces/logos, bilinear-interpolated + gentle scrim.
     */
    private fun drawModernArtworkMesh(canvas: Canvas, w: Int, h: Int, baseColor: Int, artwork: Bitmap?) {
        val wf = w.toFloat()
        val hf = h.toFloat()
        val fallbackDeep = tuneMeshBase(resolveAccent(artwork, baseColor))
        if (artwork == null) {
            canvas.drawRect(
                0f, 0f, wf, hf,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, wf, hf,
                        ColorUtils.blendARGB(fallbackDeep, AndroidColor.WHITE, 0.12f),
                        ColorUtils.blendARGB(fallbackDeep, AndroidColor.BLACK, 0.35f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
            return
        }

        val mesh = buildArtworkMeshBitmap(artwork, grid = 4, outSize = 48)
        canvas.drawBitmap(mesh, null, RectF(0f, 0f, wf, hf), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        mesh.recycle()

        // Gentle bottom darkening identical to ModernPlayerBackdrop's scrim so white text stays crisp.
        canvas.drawRect(
            0f, 0f, wf, hf,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, hf,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(AndroidColor.BLACK, 52),
                        ColorUtils.setAlphaComponent(AndroidColor.BLACK, 88),
                        ColorUtils.setAlphaComponent(AndroidColor.BLACK, 140),
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }

    private fun buildArtworkMeshBitmap(src: Bitmap, grid: Int, outSize: Int): Bitmap {
        val safeSrc = if (src.config == Bitmap.Config.HARDWARE) {
            src.copy(Bitmap.Config.ARGB_8888, false) ?: return Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        } else src
        val sample = Bitmap.createScaledBitmap(safeSrc, grid, grid, true)
        if (safeSrc !== src && !safeSrc.isRecycled) safeSrc.recycle()

        val cells = IntArray(grid * grid)
        for (y in 0 until grid) {
            for (x in 0 until grid) {
                // Keep row 0 intact; flip + rotate lower rows sideways (ModernPlayerBackdrop rule).
                val srcY = if (y == 0) 0 else (grid - 1 - y)
                val srcX = if (y == 0) x else ((x + y) % grid)
                val px = sample.getPixel(srcX, srcY)
                // Gently deepen overly bright pastel cells so white typography reads cleanly.
                val hsl = FloatArray(3)
                ColorUtils.colorToHSL(px, hsl)
                hsl[1] = hsl[1].coerceAtMost(0.76f)
                hsl[2] = hsl[2].coerceIn(0.16f, 0.42f)
                cells[y * grid + x] = ColorUtils.HSLToColor(hsl)
            }
        }
        sample.recycle()
        val tiny = Bitmap.createBitmap(cells, grid, grid, Bitmap.Config.ARGB_8888)
        val smooth = Bitmap.createScaledBitmap(tiny, outSize, outSize, true)
        tiny.recycle()
        return smooth
    }

    /** Exact Player.png look: sharp unblurred cover melting cleanly into its mesh tint. */
    private fun drawPlayerHeroBackdrop(canvas: Canvas, w: Int, h: Int, baseColor: Int, artwork: Bitmap?) {
        val wf = w.toFloat()
        val hf = h.toFloat()
        val tint = tuneMeshBase(resolveAccent(artwork, baseColor))
        val deep = ColorUtils.blendARGB(tint, AndroidColor.BLACK, 0.32f)

        canvas.drawRect(
            0f, 0f, wf, hf,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, hf, tint, deep, Shader.TileMode.CLAMP)
            },
        )
        if (artwork != null) {
            drawCenterCrop(canvas, artwork, wf, hf, 0.24f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.drawRect(
                0f, 0f, wf, hf,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, hf,
                        intArrayOf(
                            ColorUtils.setAlphaComponent(AndroidColor.BLACK, 32),
                            ColorUtils.setAlphaComponent(AndroidColor.TRANSPARENT, 0),
                            ColorUtils.setAlphaComponent(tint, 178),
                            ColorUtils.setAlphaComponent(deep, 245),
                        ),
                        floatArrayOf(0f, 0.26f, 0.58f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
        }
    }

    /**
     * Exact SoundlyShowcasePalette card from Home.png & HomeRecentsSection.kt:
     * crisp Light/Dark monochrome surface with subtle top-left radial glow from album accent.
     */
    private fun drawSoundlyShowcaseCard(canvas: Canvas, w: Int, h: Int, baseColor: Int, artwork: Bitmap?, isDark: Boolean) {
        val wf = w.toFloat()
        val hf = h.toFloat()
        val accent = resolveAccent(artwork, baseColor)
        val monoBg = if (isDark) 0xFF0E0E10.toInt() else 0xFFFAFAFC.toInt()
        val topTint = if (isDark) ColorUtils.blendARGB(0xFF151518.toInt(), accent, 0.14f) else ColorUtils.blendARGB(0xFFFFFFFF.toInt(), accent, 0.05f)
        val botTint = if (isDark) ColorUtils.blendARGB(monoBg, accent, 0.06f) else ColorUtils.blendARGB(0xFFF3F4F8.toInt(), accent, 0.03f)

        canvas.drawRect(
            0f, 0f, wf, hf,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                shader = LinearGradient(0f, 0f, wf, hf, topTint, botTint, Shader.TileMode.CLAMP)
            },
        )

        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(accent, hsl)
        if (hsl[1] >= 0.14f) {
            val glowAlpha = if (isDark) 58 else 32
            canvas.drawRect(
                0f, 0f, wf, hf,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = RadialGradient(
                        wf * 0.20f, hf * 0.16f, maxOf(wf, hf) * 0.78f,
                        ColorUtils.setAlphaComponent(accent, glowAlpha),
                        AndroidColor.TRANSPARENT,
                        Shader.TileMode.CLAMP,
                    )
                },
            )
        }
    }

    private fun drawVinylStage(canvas: Canvas, w: Int, h: Int, baseColor: Int, artwork: Bitmap?, isDark: Boolean) {
        drawSoundlyShowcaseCard(canvas, w, h, baseColor, artwork, isDark)
        val wf = w.toFloat()
        val hf = h.toFloat()
        val accent = resolveAccent(artwork, baseColor)
        canvas.drawRect(
            0f, 0f, wf, hf,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                shader = RadialGradient(
                    wf * 0.26f, hf * 0.50f, maxOf(wf, hf) * 0.58f,
                    ColorUtils.setAlphaComponent(accent, if (isDark) 72 else 36),
                    AndroidColor.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }

    /** Clips artwork using the user's real ArtworkShape from Soundly settings! */
    fun renderShapedArtwork(
        artwork: Bitmap?,
        sizePx: Int,
        shape: ArtworkShape = ArtworkShape.DEFAULT,
        context: Context? = null,
        fallbackColor: Int = 0xFF23232A.toInt(),
    ): Bitmap {
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "fb_$fallbackColor"
        val key = "shaped|$artId|$sizePx|$shape"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val path = buildArtworkShapePath(sizePx.toFloat(), shape)
            canvas.save()
            canvas.clipPath(path)
            if (valid != null) {
                drawCenterCrop(canvas, valid, sizePx.toFloat(), sizePx.toFloat(), 0.45f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                drawMusicPlaceholder(canvas, sizePx, sizePx, fallbackColor, context)
            }
            canvas.restore()
            canvas.drawPath(
                path,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                    color = AndroidColor.argb(48, 255, 255, 255)
                },
            )
            out
        }
    }

    fun renderRoundedArtwork(
        artwork: Bitmap?,
        sizePx: Int,
        radiusPx: Float,
        context: Context? = null,
        fallbackColor: Int = 0xFF23232A.toInt(),
    ): Bitmap {
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "fb_$fallbackColor"
        val key = "art3|$artId|$sizePx|r${radiusPx.toInt()}"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
            val path = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            if (valid != null) {
                drawCenterCrop(canvas, valid, sizePx.toFloat(), sizePx.toFloat(), 0.45f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                drawMusicPlaceholder(canvas, sizePx, sizePx, fallbackColor, context)
            }
            canvas.drawRoundRect(
                RectF(0.8f, 0.8f, sizePx - 0.8f, sizePx - 0.8f), radiusPx, radiusPx,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = 1.6f; color = AndroidColor.argb(46, 255, 255, 255)
                },
            )
            canvas.restore()
            out
        }
    }

    /** Crisp circular profile avatar with subtle ring (matches Home.png top-left avatar). */
    fun renderProfileAvatar(
        context: Context,
        avatar: Bitmap?,
        displayName: String,
        sizePx: Int,
        isDark: Boolean,
    ): Bitmap {
        val valid = avatar?.takeUnless { it.isRecycled }
        val key = if (valid != null) "avatar|${valid.generationId}|$sizePx|$isDark"
        else "avatar_init|${displayName.take(1)}|$sizePx|$isDark"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val c = sizePx / 2f
            val r = sizePx / 2f - 2f
            val path = Path().apply { addCircle(c, c, r, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            if (valid != null) {
                drawCenterCrop(canvas, valid, sizePx.toFloat(), sizePx.toFloat(), 0.35f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                canvas.drawCircle(
                    c, c, r,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            0f, 0f, sizePx.toFloat(), sizePx.toFloat(),
                            if (isDark) 0xFF343440.toInt() else 0xFFD9DCE5.toInt(),
                            if (isDark) 0xFF1F1F26.toInt() else 0xFFB8BDC9.toInt(),
                            Shader.TileMode.CLAMP,
                        )
                    },
                )
                val initial = displayName.trim().firstOrNull()?.uppercase() ?: "O"
                val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (isDark) AndroidColor.WHITE else 0xFF141418.toInt()
                    textSize = sizePx * 0.44f
                    textAlign = Paint.Align.CENTER
                    isFakeBoldText = true
                }
                val baseY = c - (txtPaint.descent() + txtPaint.ascent()) / 2f
                canvas.drawText(initial, c, baseY, txtPaint)
            }
            canvas.restore()
            canvas.drawCircle(
                c, c, r,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = 2f
                    color = if (isDark) AndroidColor.argb(72, 255, 255, 255) else AndroidColor.argb(42, 0, 0, 0)
                },
            )
            out
        }
    }

    /**
     * Exact MiniPlayPauseButton from MiniPlayer.kt & Home.png:
     * translucent circular fill + crisp circular progress ring wrapping Play/Pause!
     */
    fun renderMiniProgressPlayButton(
        context: Context,
        isPlaying: Boolean,
        progress: Float,
        sizePx: Int,
        bgColor: Color,
        inkColor: Color,
    ): Bitmap {
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val c = sizePx / 2f
        val stroke = (sizePx * 0.075f).coerceAtLeast(3f)
        val ringR = c - stroke / 2f - 1f

        // Fill disc
        canvas.drawCircle(c, c, ringR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor.toArgb() })

        // Track ring
        canvas.drawCircle(
            c, c, ringR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = stroke
                color = inkColor.copy(alpha = 0.16f).toArgb()
            },
        )

        // Active arc progress
        val sweep = (progress.coerceIn(0f, 1f)) * 360f
        if (sweep > 1f) {
            val oval = RectF(c - ringR, c - ringR, c + ringR, c + ringR)
            canvas.drawArc(
                oval, -90f, sweep, false,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    strokeCap = Paint.Cap.ROUND
                    color = inkColor.toArgb()
                },
            )
        }

        // Play/Pause glyph
        val iconRes = if (isPlaying) R.drawable.ic_pause_rounded else R.drawable.ic_play_rounded
        ContextCompat.getDrawable(context, iconRes)?.let { d ->
            val iconS = (sizePx * 0.48f).toInt()
            val l = (sizePx - iconS) / 2
            d.setBounds(l, l, l + iconS, l + iconS)
            d.setTint(inkColor.toArgb())
            d.draw(canvas)
        }
        return out
    }

    /** Exact ShowcasePlayCircleButton from CloudHomeComponents.kt: solid button inside translucent halo! */
    fun renderShowcasePlayHalo(
        context: Context,
        sizePx: Int,
        buttonBg: Color,
        iconTint: Color,
        haloColor: Color,
    ): Bitmap {
        val key = "halo|$sizePx|${buttonBg.toArgb()}|${iconTint.toArgb()}|${haloColor.toArgb()}"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val c = sizePx / 2f
            canvas.drawCircle(c, c, c, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = haloColor.toArgb() })
            canvas.drawCircle(c, c, c * 0.80f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = buttonBg.toArgb() })
            ContextCompat.getDrawable(context, R.drawable.ic_play_rounded)?.let { d ->
                val s = (sizePx * 0.44f).toInt()
                val l = (sizePx - s) / 2
                d.setBounds(l, l, l + s, l + s)
                d.setTint(iconTint.toArgb())
                d.draw(canvas)
            }
            out
        }
    }

    fun renderHeroCoverCard(
        artwork: Bitmap?,
        widthPx: Int,
        heightPx: Int,
        radiusPx: Float,
        context: Context? = null,
        fallbackColor: Int = 0xFF23232A.toInt(),
    ): Bitmap {
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "fb_$fallbackColor"
        val key = "hero3|$artId|${widthPx}x${heightPx}|r${radiusPx.toInt()}"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val rect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
            val path = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            if (valid != null) {
                drawCenterCrop(canvas, valid, widthPx.toFloat(), heightPx.toFloat(), 0.36f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                drawMusicPlaceholder(canvas, widthPx, heightPx, fallbackColor, context)
            }
            canvas.drawRect(
                rect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, heightPx.toFloat(),
                        intArrayOf(
                            AndroidColor.argb(10, 0, 0, 0),
                            AndroidColor.TRANSPARENT,
                            AndroidColor.argb(150, 0, 0, 0),
                            AndroidColor.argb(232, 0, 0, 0),
                        ),
                        floatArrayOf(0f, 0.38f, 0.72f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
            canvas.restore()
            canvas.drawRoundRect(
                RectF(0.8f, 0.8f, widthPx - 0.8f, heightPx - 0.8f), radiusPx, radiusPx,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; strokeWidth = 1.6f; color = AndroidColor.argb(54, 255, 255, 255)
                },
            )
            out
        }
    }

    fun renderVinylPlatter(
        artwork: Bitmap?,
        sizePx: Int,
        isPlaying: Boolean,
        context: Context? = null,
    ): Bitmap {
        val valid = artwork?.takeUnless { it.isRecycled }
        val artId = valid?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "none"
        val key = "vinyl3|$artId|$sizePx|$isPlaying"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val c = sizePx / 2f
            val discR = sizePx * 0.47f

            canvas.drawCircle(
                c, c + sizePx * 0.012f, discR * 1.05f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        c, c + sizePx * 0.014f, discR * 1.05f,
                        intArrayOf(AndroidColor.argb(140, 0, 0, 0), AndroidColor.argb(65, 0, 0, 0), AndroidColor.TRANSPARENT),
                        floatArrayOf(0.80f, 0.92f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
            canvas.drawCircle(
                c, c, discR,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        c, c, discR,
                        intArrayOf(0xFF1D1D23.toInt(), 0xFF0A0A0D.toInt(), 0xFF19191F.toInt(), 0xFF08080A.toInt()),
                        floatArrayOf(0.35f, 0.65f, 0.92f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
            canvas.drawCircle(
                c, c, discR * 0.97f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = SweepGradient(
                        c, c,
                        intArrayOf(
                            AndroidColor.argb(0, 255, 255, 255), AndroidColor.argb(62, 255, 255, 255),
                            AndroidColor.argb(0, 255, 255, 255), AndroidColor.argb(0, 255, 255, 255),
                            AndroidColor.argb(52, 255, 255, 255), AndroidColor.argb(0, 255, 255, 255),
                        ),
                        floatArrayOf(0f, 0.14f, 0.28f, 0.52f, 0.64f, 1f),
                    )
                },
            )
            val groove = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f }
            var r = discR * 0.48f
            val step = (discR * 0.47f) / 14f
            var i = 0
            while (r < discR * 0.96f) {
                groove.color = if (i % 3 == 0) AndroidColor.argb(30, 255, 255, 255) else AndroidColor.argb(46, 0, 0, 0)
                canvas.drawCircle(c, c, r, groove)
                r += step
                i++
            }
            val labelR = discR * 0.47f
            val labelPath = Path().apply { addCircle(c, c, labelR, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(labelPath)
            if (valid != null) {
                val side = min(valid.width, valid.height)
                val sx = (valid.width - side) / 2
                val sy = (valid.height - side) / 2
                canvas.drawBitmap(valid, Rect(sx, sy, sx + side, sy + side), RectF(c - labelR, c - labelR, c + labelR, c + labelR), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            } else {
                canvas.drawCircle(
                    c, c, labelR,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(c - labelR, c - labelR, c + labelR, c + labelR, LIKED_MID, 0xFF28204A.toInt(), Shader.TileMode.CLAMP)
                    },
                )
                context?.let {
                    ContextCompat.getDrawable(it, R.drawable.ic_widget_music_note)?.let { d ->
                        val noteR = (labelR * 0.44f).toInt()
                        d.setBounds((c - noteR).toInt(), (c - noteR).toInt(), (c + noteR).toInt(), (c + noteR).toInt())
                        d.setTint(AndroidColor.argb(220, 255, 255, 255))
                        d.draw(canvas)
                    }
                }
            }
            canvas.restore()
            canvas.drawCircle(c, c, labelR, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = AndroidColor.argb(100, 255, 255, 255) })
            canvas.drawCircle(c, c, discR * 0.085f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.argb(225, 244, 244, 248) })
            canvas.drawCircle(c, c, discR * 0.050f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101014.toInt() })

            val pivotX = sizePx * 0.89f
            val pivotY = sizePx * 0.14f
            val rad = Math.toRadians(if (isPlaying) 128.0 else 101.0)
            val armLen = sizePx * 0.44f
            val tipX = pivotX + (cos(rad) * armLen).toFloat()
            val tipY = pivotY + (sin(rad) * armLen).toFloat()
            canvas.drawLine(pivotX, pivotY + 3f, tipX, tipY + 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.argb(110, 0, 0, 0); strokeWidth = sizePx * 0.025f; strokeCap = Paint.Cap.ROUND })
            canvas.drawLine(pivotX, pivotY, tipX, tipY, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFECECF2.toInt(); strokeWidth = sizePx * 0.018f; strokeCap = Paint.Cap.ROUND })
            canvas.drawCircle(tipX, tipY, sizePx * 0.024f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE })
            canvas.drawCircle(pivotX, pivotY, sizePx * 0.056f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2B2B34.toInt() })
            canvas.drawCircle(pivotX, pivotY, sizePx * 0.026f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFDCDCE6.toInt() })
            out
        }
    }

    fun renderLikedTileArt(context: Context, sizePx: Int, radiusPx: Float): Bitmap {
        val key = "liked_tile3|$sizePx|r${radiusPx.toInt()}"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
            val path = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            canvas.drawRect(
                rect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), intArrayOf(LIKED_TOP, LIKED_MID, LIKED_BOT), floatArrayOf(0f, 0.50f, 1f), Shader.TileMode.CLAMP)
                },
            )
            canvas.drawRect(
                rect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
                    shader = RadialGradient(sizePx * 0.24f, sizePx * 0.16f, sizePx * 0.72f, AndroidColor.argb(105, 255, 255, 255), AndroidColor.TRANSPARENT, Shader.TileMode.CLAMP)
                },
            )
            ContextCompat.getDrawable(context, R.drawable.ic_favorite)?.let { d ->
                val pad = (sizePx * 0.24f).toInt()
                d.setBounds(pad, pad, sizePx - pad, sizePx - pad)
                d.setTint(AndroidColor.WHITE)
                d.draw(canvas)
            }
            canvas.restore()
            out
        }
    }

    fun renderPlaylistCover(
        context: Context,
        artworks: List<Bitmap>,
        sizePx: Int,
        radiusPx: Float,
        tintColor: Int = 0xFF282B36.toInt(),
    ): Bitmap {
        val valid = artworks.filterNot { it.isRecycled }.take(4)
        if (valid.size == 1) return renderRoundedArtwork(valid.first(), sizePx, radiusPx, context, tintColor)
        val key = if (valid.isEmpty()) "pl3_empty|$tintColor|$sizePx|r${radiusPx.toInt()}"
        else "pl3_mosaic|${valid.joinToString(",") { "${it.generationId}" }}|$sizePx|r${radiusPx.toInt()}"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
            val path = Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(path)
            if (valid.size >= 4) {
                val half = sizePx / 2f
                val gap = 1.5f
                listOf(
                    RectF(0f, 0f, half - gap, half - gap),
                    RectF(half + gap, 0f, sizePx.toFloat(), half - gap),
                    RectF(0f, half + gap, half - gap, sizePx.toFloat()),
                    RectF(half + gap, half + gap, sizePx.toFloat(), sizePx.toFloat()),
                ).forEachIndexed { idx, dst -> drawCenterCropIntoRect(canvas, valid[idx], dst) }
            } else {
                drawMusicPlaceholder(canvas, sizePx, sizePx, tintColor, context)
            }
            canvas.restore()
            out
        }
    }

    fun renderCapsuleProgress(widthPx: Int, heightPx: Int, progress: Float, activeColor: Color, trackColor: Color): Bitmap {
        val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val r = heightPx / 2f
        canvas.drawRoundRect(RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor.toArgb() })
        val clamped = progress.coerceIn(0f, 1f)
        if (clamped > 0.01f) {
            val fillW = (widthPx * clamped).coerceAtLeast(heightPx.toFloat())
            canvas.drawRoundRect(RectF(0f, 0f, fillW, heightPx.toFloat()), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeColor.toArgb() })
        }
        return out
    }

    fun renderEqBarsBadge(color: Color, isPlaying: Boolean, widthPx: Int = 36, heightPx: Int = 28): Bitmap {
        val key = "eq3|${color.toArgb()}|$isPlaying|${widthPx}x${heightPx}"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toArgb() }
            val heights = if (isPlaying) floatArrayOf(0.42f, 0.94f, 0.58f, 0.80f) else floatArrayOf(0.28f, 0.34f, 0.24f, 0.30f)
            val gap = widthPx * 0.12f
            val barW = (widthPx - gap * (heights.size - 1)) / heights.size
            val r = barW / 2f
            heights.forEachIndexed { idx, frac ->
                val bh = (heightPx * frac).coerceAtLeast(barW)
                val x = idx * (barW + gap)
                canvas.drawRoundRect(RectF(x, heightPx - bh, x + barW, heightPx.toFloat()), r, r, paint)
            }
            out
        }
    }

    fun renderIconBadge(
        context: Context,
        @DrawableRes iconRes: Int,
        sizePx: Int,
        bgColor: Int,
        iconTint: Int = AndroidColor.WHITE,
        radiusPx: Float = sizePx * 0.30f,
        iconScale: Float = 0.50f,
    ): Bitmap {
        val key = "badge3|$iconRes|$sizePx|$bgColor|$iconTint|r${radiusPx.toInt()}|s$iconScale"
        return getOrRender(key) {
            val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), radiusPx, radiusPx, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor })
            ContextCompat.getDrawable(context, iconRes)?.let { d ->
                val pad = ((sizePx * (1f - iconScale)) / 2f).toInt()
                d.setBounds(pad, pad, sizePx - pad, sizePx - pad)
                d.setTint(iconTint)
                d.draw(canvas)
            }
            out
        }
    }

    private fun buildArtworkShapePath(size: Float, shape: ArtworkShape): Path {
        val path = Path()
        val c = size / 2f
        val r = size * 0.49f
        when (shape) {
            ArtworkShape.CIRCLE -> path.addCircle(c, c, r, Path.Direction.CW)
            ArtworkShape.SQUARE -> path.addRoundRect(RectF(0f, 0f, size, size), size * 0.14f, size * 0.14f, Path.Direction.CW)
            ArtworkShape.PILL -> path.addRoundRect(RectF(0f, size * 0.08f, size, size * 0.92f), r, r, Path.Direction.CW)
            ArtworkShape.ARCH -> {
                path.moveTo(0f, size)
                path.lineTo(0f, c)
                path.arcTo(RectF(0f, 0f, size, size), 180f, 180f, false)
                path.lineTo(size, size)
                path.close()
            }
            ArtworkShape.COOKIE_4 -> return scallopedPath(c, r, lobes = 4, depth = 0.10f)
            ArtworkShape.COOKIE_6 -> return scallopedPath(c, r, lobes = 6, depth = 0.09f)
            ArtworkShape.COOKIE_7 -> return scallopedPath(c, r, lobes = 7, depth = 0.085f)
            ArtworkShape.CLOVER_4 -> return scallopedPath(c, r, lobes = 4, depth = 0.19f)
            ArtworkShape.PENTAGON -> return polygonPath(c, r, sides = 5)
            ArtworkShape.ARROW,
            ArtworkShape.DEFAULT -> path.addRoundRect(RectF(0f, 0f, size, size), size * 0.22f, size * 0.22f, Path.Direction.CW)
        }
        return path
    }

    private fun scallopedPath(c: Float, r: Float, lobes: Int, depth: Float): Path {
        val path = Path()
        val steps = 96
        for (i in 0..steps) {
            val angle = (2.0 * PI * i) / steps - PI / 2.0
            val mod = 1.0 - depth + depth * cos(angle * lobes)
            val x = c + (r * mod * cos(angle)).toFloat()
            val y = c + (r * mod * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun polygonPath(c: Float, r: Float, sides: Int): Path {
        val path = Path()
        for (i in 0 until sides) {
            val angle = (2.0 * PI * i) / sides - PI / 2.0
            val x = c + (r * cos(angle)).toFloat()
            val y = c + (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun drawMusicPlaceholder(canvas: Canvas, w: Int, h: Int, baseColor: Int, context: Context?) {
        val top = ColorUtils.blendARGB(baseColor, AndroidColor.WHITE, 0.14f)
        val bot = ColorUtils.blendARGB(baseColor, AndroidColor.BLACK, 0.24f)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), top, bot, Shader.TileMode.CLAMP) })
        context?.let {
            ContextCompat.getDrawable(it, R.drawable.ic_widget_music_note)?.let { d ->
                val s = (min(w, h) * 0.44f).toInt()
                val l = (w - s) / 2
                val t = (h - s) / 2
                d.setBounds(l, t, l + s, t + s)
                d.setTint(AndroidColor.argb(195, 255, 255, 255))
                d.draw(canvas)
            }
        }
    }

    private fun drawCenterCrop(canvas: Canvas, src: Bitmap, dstW: Float, dstH: Float, verticalBias: Float, paint: Paint) {
        val scale = maxOf(dstW / src.width, dstH / src.height)
        val dx = (dstW - src.width * scale) / 2f
        val dy = (dstH - src.height * scale) * verticalBias
        canvas.drawBitmap(src, Matrix().apply { setScale(scale, scale); postTranslate(dx, dy) }, paint)
    }

    private fun drawCenterCropIntoRect(canvas: Canvas, src: Bitmap, dst: RectF) {
        val shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = maxOf(dst.width() / src.width, dst.height() / src.height)
        val dx = dst.left + (dst.width() - src.width * scale) / 2f
        val dy = dst.top + (dst.height() - src.height * scale) / 2f
        shader.setLocalMatrix(Matrix().apply { setScale(scale, scale); postTranslate(dx, dy) })
        canvas.drawRect(dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader })
    }
}
