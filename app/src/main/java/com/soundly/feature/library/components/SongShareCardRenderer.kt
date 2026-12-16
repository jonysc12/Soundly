package com.soundly.feature.library.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.soundly.R
import com.soundly.data.model.Song
import kotlin.math.max
import kotlin.math.roundToInt

internal class SongShareCardRenderer(private val context: Context) {
    private val regular: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.nunito_regular) ?: Typeface.DEFAULT
    }
    private val bold: Typeface by lazy {
        ResourcesCompat.getFont(context, R.font.nunito_bold) ?: Typeface.DEFAULT_BOLD
    }
    private val logo by lazy {
        val options = BitmapFactory.Options().apply {
            inScaled = false
            inSampleSize = 4
        }
        BitmapFactory.decodeResource(context.resources, R.drawable.mono_soundly_logo, options)
    }

    @Volatile
    private var cachedPaletteBitmapRef: Bitmap? = null
    @Volatile
    private var cachedAccent: Int = DEFAULT_ACCENT
    @Volatile
    private var cachedGlow: Int = DEFAULT_ACCENT

    private fun extractColors(artwork: Bitmap?): Pair<Int, Int> {
        if (artwork == null) return DEFAULT_ACCENT to DEFAULT_ACCENT
        if (cachedPaletteBitmapRef === artwork) {
            return cachedAccent to cachedGlow
        }
        val palette = Palette.from(artwork).resizeBitmapArea(4_096).maximumColorCount(12).generate()
        val accent = palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: DEFAULT_ACCENT
        val glow = palette.lightMutedSwatch?.rgb ?: accent
        cachedPaletteBitmapRef = artwork
        cachedAccent = accent
        cachedGlow = glow
        return accent to glow
    }

    fun render(
        song: Song,
        artwork: Bitmap?,
        lyrics: List<String>,
        style: ShareCardStyle,
        scale: Float = 1f,
    ): Bitmap {
        val clampedScale = scale.coerceIn(0.25f, 1f)
        val outWidth = (WIDTH * clampedScale).roundToInt().coerceAtLeast(1)
        val outHeight = (HEIGHT * clampedScale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (clampedScale != 1f) {
            canvas.scale(clampedScale, clampedScale)
        }
        val (accent, glow) = extractColors(artwork)
        drawBackdrop(canvas, accent, glow, style)

        val tint = when (style) {
            ShareCardStyle.SOFT -> mix(accent, 0xFF242035.toInt(), 0.66f)
            ShareCardStyle.VIBRANT -> mix(accent, 0xFF1C1830.toInt(), 0.59f)
            ShareCardStyle.DARK -> mix(accent, 0xFF191722.toInt(), 0.86f)
        }
        if (lyrics.isEmpty()) {
            drawSong(canvas, song, artwork, tint)
        } else {
            drawLyrics(canvas, song, artwork, lyrics, tint)
        }
        return bitmap
    }

    private fun drawBackdrop(canvas: Canvas, accent: Int, glow: Int, style: ShareCardStyle) {
        val dark = 0xFF1A1628.toInt()
        val cream = 0xFFF8EBFF.toInt()
        val (top, bottom) = when (style) {
            ShareCardStyle.SOFT -> mix(accent, cream, 0.36f) to mix(accent, dark, 0.57f)
            ShareCardStyle.VIBRANT -> mix(accent, cream, 0.13f) to mix(accent, dark, 0.64f)
            ShareCardStyle.DARK -> mix(accent, dark, 0.72f) to mix(accent, dark, 0.94f)
        }
        canvas.drawPaint(Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), top, bottom, Shader.TileMode.CLAMP)
        })
        val highlightAlpha = if (style == ShareCardStyle.DARK) 94 else 152
        drawGlow(canvas, WIDTH * 0.15f, HEIGHT * 0.19f, 930f, mix(glow, cream, 0.47f), highlightAlpha)
        drawGlow(canvas, WIDTH * 0.95f, HEIGHT * 0.66f, 860f, accent, highlightAlpha)
    }

    private fun drawGlow(canvas: Canvas, x: Float, y: Float, radius: Float, color: Int, alpha: Int) {
        val paint = Paint(Paint.DITHER_FLAG).apply {
            shader = RadialGradient(
                x, y, radius,
                ColorUtils.setAlphaComponent(color, alpha),
                ColorUtils.setAlphaComponent(color, 0),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(x, y, radius, paint)
    }

    private fun drawSong(canvas: Canvas, song: Song, artwork: Bitmap?, tint: Int) {
        val coverSize = 592
        val padding = 38f
        val width = coverSize + padding * 2
        val title = text(song.title, coverSize, 58f, bold, maxLines = 2)
        val artist = text(song.artist, coverSize, 35f, regular, SECONDARY_TEXT, maxLines = 1)
        val height = padding * 2 + coverSize + 32f + title.height + 8f + artist.height
        val left = (WIDTH - width) / 2f
        val top = cardTop(height)
        val x = left + padding
        val coverTop = top + padding
        val card = RectF(left, top, left + width, top + height)
        drawPanel(canvas, card, tint)
        drawArtwork(canvas, artwork, RectF(x, coverTop, x + coverSize, coverTop + coverSize), 36f, tint)
        val titleTop = coverTop + coverSize + 32f
        title.drawAt(canvas, x, titleTop)
        artist.drawAt(canvas, x, titleTop + title.height + 8f)
        drawBrand(canvas, card.bottom + BRAND_GAP)
    }

    private fun drawLyrics(canvas: Canvas, song: Song, artwork: Bitmap?, lyrics: List<String>, tint: Int) {
        val width = 844f
        val padding = 60f
        val contentWidth = (width - padding * 2).toInt()
        val coverSize = 96f
        val coverGap = 22f
        val attributionWidth = contentWidth - (coverSize + coverGap).toInt()
        val title = text(song.title, attributionWidth, 36f, bold, maxLines = 2)
        val artist = text(song.artist, attributionWidth, 29f, regular, SECONDARY_TEXT, maxLines = 1)
        val attributionHeight = title.height + 4f + artist.height
        val footerHeight = max(coverSize, attributionHeight)
        val verseGap = if (lyrics.size >= 4) 10f else 14f
        val gapsHeight = verseGap * (lyrics.size - 1)
        val maxFontSize = if (lyrics.size <= 2) 71f else 62f

        // Binary search on fontSize (at most 5 iterations instead of up to 27 linear steps)
        var bestFontSize = maxFontSize
        var verses = lyrics.map { text(it, contentWidth, maxFontSize, bold) }
        if (verses.sumOf { it.height } + gapsHeight > MAX_VERSE_HEIGHT) {
            var low = 18
            var high = maxFontSize.toInt()
            var fittedVerses: List<StaticLayout>? = null
            var fittedSize = 18f
            while (low <= high) {
                val mid = (low + high) ushr 1
                val candidate = lyrics.map { text(it, contentWidth, mid.toFloat(), bold) }
                if (candidate.sumOf { it.height } + gapsHeight <= MAX_VERSE_HEIGHT) {
                    fittedVerses = candidate
                    fittedSize = mid.toFloat()
                    low = mid + 1
                } else {
                    high = mid - 1
                }
            }
            if (fittedVerses != null) {
                verses = fittedVerses
                bestFontSize = fittedSize
            } else {
                bestFontSize = 18f
                val maxLines = ((MAX_VERSE_HEIGHT - gapsHeight) / lyrics.size / (bestFontSize * 1.6f))
                    .toInt().coerceAtLeast(1)
                verses = lyrics.map { text(it, contentWidth, bestFontSize, bold, maxLines = maxLines) }
            }
        }

        val verseHeight = verses.sumOf { it.height } + gapsHeight
        val quoteHeight = 72f
        val footerGap = 52f
        val height = padding * 2 + quoteHeight + verseHeight + footerGap + footerHeight
        val left = (WIDTH - width) / 2f
        val top = cardTop(height)
        val x = left + padding
        val card = RectF(left, top, left + width, top + height)
        drawPanel(canvas, card, tint)

        canvas.drawText("“", x - 5f, top + padding + 86f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 126f
            color = ColorUtils.setAlphaComponent(Color.WHITE, 150)
            typeface = Typeface.create("serif", Typeface.BOLD)
        })
        var y = top + padding + quoteHeight
        verses.forEach { verse ->
            verse.drawAt(canvas, x, y)
            y += verse.height + verseGap
        }
        val footerTop = card.bottom - padding - footerHeight
        val coverTop = footerTop + (footerHeight - coverSize) / 2f
        drawArtwork(canvas, artwork, RectF(x, coverTop, x + coverSize, coverTop + coverSize), 22f, tint)
        val titleTop = footerTop + (footerHeight - attributionHeight) / 2f
        title.drawAt(canvas, x + coverSize + coverGap, titleTop)
        artist.drawAt(canvas, x + coverSize + coverGap, titleTop + title.height + 4f)
        drawBrand(canvas, card.bottom + BRAND_GAP)
    }

    private fun cardTop(cardHeight: Float) = (HEIGHT - cardHeight - BRAND_GAP - BRAND_SIZE) / 2f

    private fun drawPanel(canvas: Canvas, rect: RectF, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            this.color = color
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                color, mix(color, 0xFF171522.toInt(), 0.45f), Shader.TileMode.CLAMP,
            )
            setShadowLayer(38f, 0f, 20f, ColorUtils.setAlphaComponent(0xFF160F23.toInt(), 72))
        }
        canvas.drawRoundRect(rect, 62f, 62f, paint)
    }

    private fun drawArtwork(canvas: Canvas, artwork: Bitmap?, rect: RectF, radius: Float, tint: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (artwork != null) {
            val scale = max(rect.width() / artwork.width, rect.height() / artwork.height)
            val matrix = Matrix().apply {
                setScale(scale, scale)
                postTranslate(rect.centerX() - artwork.width * scale / 2f, rect.centerY() - artwork.height * scale / 2f)
            }
            paint.shader = BitmapShader(artwork, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(matrix)
            }
        } else {
            paint.color = mix(tint, Color.WHITE, 0.16f)
        }
        canvas.drawRoundRect(rect, radius, radius, paint)
        if (artwork == null) {
            val size = rect.width() * 0.52f
            drawLogo(canvas, rect.centerX() - size / 2f, rect.centerY() - size / 2f, size)
        }
    }

    private fun drawBrand(canvas: Canvas, top: Float) {
        val name = context.getString(R.string.app_name)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 33f
            color = 0xEEFFFFFF.toInt()
            typeface = bold
        }
        val gap = 2f
        val left = (WIDTH - BRAND_SIZE - gap - paint.measureText(name)) / 2f
        drawLogo(canvas, left, top, BRAND_SIZE)
        val baseline = top + BRAND_SIZE / 2f - (paint.ascent() + paint.descent()) / 2f
        canvas.drawText(name, left + BRAND_SIZE + gap, baseline, paint)
    }

    private fun drawLogo(canvas: Canvas, left: Float, top: Float, size: Float) {
        val image = logo ?: return
        val destination = RectF(left, top, left + size, top + size)
        canvas.drawBitmap(image, null, destination, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun text(
        value: String,
        width: Int,
        size: Float,
        font: Typeface,
        color: Int = Color.WHITE,
        maxLines: Int = Int.MAX_VALUE,
    ): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = size
            typeface = font
            this.color = color
        }
        return StaticLayout.Builder.obtain(value, 0, value.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setUseLineSpacingFromFallbacks(true)
            .apply { if (maxLines != Int.MAX_VALUE) setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END) }
            .build()
    }

    private fun StaticLayout.drawAt(canvas: Canvas, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        draw(canvas)
        canvas.restore()
    }

    private fun mix(color: Int, other: Int, amount: Float) = ColorUtils.blendARGB(color, other, amount)

    private companion object {
        const val WIDTH = 1080
        const val HEIGHT = 1920
        const val MAX_VERSE_HEIGHT = 990f
        const val BRAND_GAP = 52f
        const val BRAND_SIZE = 66f
        val DEFAULT_ACCENT = 0xFF8872CA.toInt()
        val SECONDARY_TEXT = 0xD8FFFFFF.toInt()
    }
}
