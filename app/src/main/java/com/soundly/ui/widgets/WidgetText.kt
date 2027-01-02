package com.soundly.ui.widgets

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.layout.ContentScale
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.TextAlign
import com.soundly.R
import com.soundly.data.repository.FontMode
import java.io.File
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal enum class WidgetFontWeight {
    Regular,
    SemiBold,
    Bold,
    ExtraBold,
}

internal class WidgetFonts(
    val regular: Typeface,
    val semibold: Typeface,
    val bold: Typeface,
    val isSystem: Boolean,
    val id: String,
) {
    internal fun resolvePaintStyle(weight: WidgetFontWeight): Pair<Typeface, Boolean> {
        return when (weight) {
            WidgetFontWeight.Regular -> regular to false
            WidgetFontWeight.SemiBold -> {
                val synthesize = !isSystem && semibold === regular
                semibold to synthesize
            }
            WidgetFontWeight.Bold -> {
                val synthesize = !isSystem && bold === regular
                bold to synthesize
            }
            WidgetFontWeight.ExtraBold -> {
                if (isSystem) {
                    val heavy = runCatching { Typeface.create(regular, 800, false) }.getOrNull() ?: bold
                    heavy to false
                } else {
                    val synthesize = bold === regular
                    bold to synthesize
                }
            }
        }
    }

    companion object {
        private val cacheLock = Any()
        private val fontCache = HashMap<String, WidgetFonts>()

        val System: WidgetFonts by lazy {
            val reg = Typeface.DEFAULT
            val bold = Typeface.DEFAULT_BOLD ?: reg
            val semi = runCatching { Typeface.create(reg, 600, false) }.getOrNull() ?: bold
            WidgetFonts(
                regular = reg,
                semibold = semi,
                bold = bold,
                isSystem = true,
                id = "system",
            )
        }

        fun load(
            context: Context,
            fontMode: FontMode,
            customFontVersion: Long = 0L,
        ): WidgetFonts {
            if (fontMode == FontMode.SYSTEM) return System

            val customFile = if (fontMode == FontMode.CUSTOM) {
                File(context.filesDir, "fonts/custom_font.ttf")
            } else {
                null
            }
            val resolvedVersion = if (fontMode == FontMode.CUSTOM) {
                when {
                    customFontVersion > 0L -> customFontVersion
                    customFile != null && customFile.exists() -> customFile.lastModified()
                    else -> -1L
                }
            } else {
                0L
            }
            val cacheKey = when (fontMode) {
                FontMode.SOUNDLY -> "soundly"
                FontMode.NUNITO -> "nunito"
                FontMode.SYSTEM -> "system"
                FontMode.CUSTOM -> "custom_$resolvedVersion"
            }
            synchronized(cacheLock) {
                fontCache[cacheKey]?.let { return it }
            }

            val loaded = when (fontMode) {
                FontMode.SOUNDLY -> loadSoundly(context)
                FontMode.NUNITO -> loadNunito(context)
                FontMode.SYSTEM -> System
                FontMode.CUSTOM -> loadCustom(context, customFile, resolvedVersion)
            }
            synchronized(cacheLock) {
                fontCache[cacheKey] = loaded
            }
            return loaded
        }

        private fun loadSoundly(context: Context): WidgetFonts {
            val tf = runCatching { ResourcesCompat.getFont(context, R.font.handwriting) }.getOrNull()
                ?: return System
            return WidgetFonts(
                regular = tf,
                semibold = tf,
                bold = tf,
                isSystem = false,
                id = "soundly",
            )
        }

        private fun loadNunito(context: Context): WidgetFonts {
            val reg = runCatching { ResourcesCompat.getFont(context, R.font.nunito_regular) }.getOrNull()
                ?: return System
            val semi = runCatching { ResourcesCompat.getFont(context, R.font.nunito_semibold) }.getOrNull() ?: reg
            val bold = runCatching { ResourcesCompat.getFont(context, R.font.nunito_bold) }.getOrNull() ?: semi
            return WidgetFonts(
                regular = reg,
                semibold = semi,
                bold = bold,
                isSystem = false,
                id = "nunito",
            )
        }

        private fun loadCustom(context: Context, fontFile: File?, version: Long): WidgetFonts {
            if (fontFile != null && fontFile.exists() && fontFile.length() > 0L) {
                val tf = runCatching { Typeface.createFromFile(fontFile) }.getOrNull()
                if (tf != null) {
                    return WidgetFonts(
                        regular = tf,
                        semibold = tf,
                        bold = tf,
                        isSystem = false,
                        id = "custom_$version",
                    )
                }
            }
            // Mismo respaldo que getTypographyForMode: si falla el archivo personalizado se usa la fuente Soundly.
            return loadSoundly(context)
        }
    }
}

@Composable
internal fun WidgetText(
    text: String,
    fonts: WidgetFonts,
    color: Color,
    fontSize: TextUnit,
    maxWidth: Dp,
    weight: WidgetFontWeight = WidgetFontWeight.Regular,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
    letterSpacing: Float = 0f,
    lineHeight: TextUnit? = null,
    brush: WidgetInk? = null,
    modifier: GlanceModifier = GlanceModifier,
) {
    if (text.isBlank() || maxWidth.value <= 0f || maxLines <= 0) return

    val context = LocalContext.current
    val dm = runCatching { context.resources.displayMetrics }.getOrNull()
        ?: Resources.getSystem().displayMetrics
    val density = dm.density.coerceAtLeast(1f)
    val spValue = when {
        fontSize.isSp -> fontSize.value
        fontSize.isEm -> fontSize.value * 14f
        else -> 14f
    }
    val fontSizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, spValue, dm).coerceAtLeast(1f)
    val maxWidthPx = (maxWidth.value * density).roundToInt().coerceAtLeast(1)
    val lineHeightPx = lineHeight?.takeIf { it != TextUnit.Unspecified }?.let { lh ->
        when {
            lh.isSp -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, lh.value, dm)
            lh.isEm -> fontSizePx * lh.value
            else -> null
        }
    }
    val isLayoutRtl = runCatching {
        context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    }.getOrDefault(false)
    val colorKey = brush?.cacheKey ?: Integer.toHexString(color.toArgb())
    val cacheKey = buildString(96 + text.length) {
        append("wtxt|")
        append(fonts.id).append('|')
        append(weight.ordinal).append('|')
        append((fontSizePx * 10f).roundToInt()).append('|')
        append(maxWidthPx).append('|')
        append(maxLines).append('|')
        append(align).append('|')
        append((letterSpacing * 1000f).roundToInt()).append('|')
        append(lineHeightPx?.let { (it * 10f).roundToInt() } ?: -1).append('|')
        append(if (isLayoutRtl) 'R' else 'L').append('|')
        append(colorKey).append('|')
        append(text)
    }

    val bitmap = WidgetArtRenderer.getOrRenderCached(cacheKey) {
        renderWidgetTextBitmap(
            text = text,
            fonts = fonts,
            color = color,
            fontSizePx = fontSizePx,
            maxWidthPx = maxWidthPx,
            weight = weight,
            maxLines = maxLines,
            align = align,
            letterSpacing = letterSpacing,
            lineHeightPx = lineHeightPx,
            brush = brush,
            isLayoutRtl = isLayoutRtl,
        )
    }
    val widthDp = (bitmap.width / density).dp
    val heightDp = (bitmap.height / density).dp

    Image(
        provider = ImageProvider(bitmap),
        contentDescription = text,
        modifier = modifier.width(widthDp).height(heightDp),
        contentScale = ContentScale.Fit,
    )
}

private fun renderWidgetTextBitmap(
    text: String,
    fonts: WidgetFonts,
    color: Color,
    fontSizePx: Float,
    maxWidthPx: Int,
    weight: WidgetFontWeight,
    maxLines: Int,
    align: TextAlign,
    letterSpacing: Float,
    lineHeightPx: Float?,
    brush: WidgetInk?,
    isLayoutRtl: Boolean,
): Bitmap {
    val (tf, fakeBold) = fonts.resolvePaintStyle(weight)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = fontSizePx
        typeface = tf
        isFakeBoldText = fakeBold
        this.letterSpacing = letterSpacing
        this.color = if (brush != null) AndroidColor.WHITE else color.toArgb()
    }

    val textDir = if (isLayoutRtl) {
        TextDirectionHeuristics.FIRSTSTRONG_RTL
    } else {
        TextDirectionHeuristics.FIRSTSTRONG_LTR
    }
    val isTextRtl = textDir.isRtl(text, 0, text.length)
    val layoutAlign = when (align) {
        TextAlign.Center -> Layout.Alignment.ALIGN_CENTER
        TextAlign.End -> Layout.Alignment.ALIGN_OPPOSITE
        TextAlign.Left -> if (isTextRtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL
        TextAlign.Right -> if (isTextRtl) Layout.Alignment.ALIGN_NORMAL else Layout.Alignment.ALIGN_OPPOSITE
        else -> Layout.Alignment.ALIGN_NORMAL
    }

    val fm = paint.fontMetrics
    val naturalLineHeight = (fm.descent - fm.ascent).coerceAtLeast(1f)
    val spacingAdd = lineHeightPx?.let { it - naturalLineHeight }

    fun buildLayout(width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(layoutAlign)
            .setTextDirection(textDir)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setEllipsizedWidth(width.coerceAtLeast(1))
            .setIncludePad(true)
            .setUseLineSpacingFromFallbacks(true)
            .apply {
                if (spacingAdd != null) {
                    setLineSpacing(spacingAdd, 1f)
                }
            }
            .build()

    var layout = buildLayout(maxWidthPx)
    var metrics = measureLayoutOverhangs(layout, text, paint, maxLines, fakeBold, fontSizePx)

    // Si los salientes laterales superan el ancho máximo disponible, se reajusta el ancho de composición
    // para que la elipsis actúe antes y ningún trazo lateral quede recortado ni escalado.
    val totalNeededWidth = metrics.advanceWidth + metrics.leftPad + metrics.rightPad
    if (totalNeededWidth > maxWidthPx && maxWidthPx > metrics.leftPad + metrics.rightPad + 4) {
        val adjustedWidth = (maxWidthPx - metrics.leftPad - metrics.rightPad).coerceAtLeast(1)
        layout = buildLayout(adjustedWidth)
        metrics = measureLayoutOverhangs(layout, text, paint, maxLines, fakeBold, fontSizePx)
    }

    val bmpWidth = (metrics.advanceWidth + metrics.leftPad + metrics.rightPad)
        .coerceIn(1, max(1, maxWidthPx))
    val bmpHeight = (metrics.layoutBottom + metrics.topPad + metrics.bottomPad).coerceAtLeast(1)

    val out = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val translateX = -metrics.minLineLeft + metrics.leftPad.toFloat()
    val translateY = metrics.topPad.toFloat()

    if (brush != null) {
        val gradStart = metrics.minLineLeft - metrics.leftPad.toFloat()
        paint.shader = brush.createShader(gradStart, gradStart + bmpWidth.toFloat())
    }

    canvas.save()
    canvas.translate(translateX, translateY)
    canvas.clipRect(
        metrics.minLineLeft - metrics.leftPad - 2f,
        -metrics.topPad - 2f,
        metrics.maxLineRight + metrics.rightPad + 2f,
        metrics.layoutBottom + metrics.bottomPad + 2f,
    )
    layout.draw(canvas)
    canvas.restore()
    return out
}

private data class LayoutOverhangMetrics(
    val minLineLeft: Float,
    val maxLineRight: Float,
    val advanceWidth: Int,
    val layoutBottom: Int,
    val leftPad: Int,
    val rightPad: Int,
    val topPad: Int,
    val bottomPad: Int,
)

private fun measureLayoutOverhangs(
    layout: StaticLayout,
    text: String,
    paint: TextPaint,
    maxLines: Int,
    fakeBold: Boolean,
    fontSizePx: Float,
): LayoutOverhangMetrics {
    val lineCount = min(layout.lineCount, maxLines)
    if (lineCount <= 0) {
        return LayoutOverhangMetrics(0f, 1f, 1, 1, 0, 0, 0, 0)
    }

    var minLeft = Float.POSITIVE_INFINITY
    var maxRight = Float.NEGATIVE_INFINITY
    var maxLeftOverhang = 0
    var maxRightOverhang = 0
    var maxTopOverhang = 0
    var maxBottomOverhang = 0
    val layoutBottom = layout.getLineBottom(lineCount - 1).coerceAtLeast(1)
    val bounds = Rect()

    for (i in 0 until lineCount) {
        val l = layout.getLineLeft(i)
        val r = layout.getLineRight(i)
        if (l < minLeft) minLeft = l
        if (r > maxRight) maxRight = r

        val start = layout.getLineStart(i).coerceIn(0, text.length)
        val ellipsisCount = layout.getEllipsisCount(i)
        val lineStr = if (ellipsisCount > 0) {
            val ellipsisStart = layout.getEllipsisStart(i)
            val end = (start + ellipsisStart).coerceIn(start, text.length)
            text.substring(start, end) + "\u2026"
        } else {
            val end = layout.getLineVisibleEnd(i).coerceIn(start, text.length)
            text.substring(start, end)
        }

        if (lineStr.isNotEmpty()) {
            paint.getTextBounds(lineStr, 0, lineStr.length, bounds)
            val adv = paint.measureText(lineStr)
            if (bounds.left < 0) {
                maxLeftOverhang = max(maxLeftOverhang, -bounds.left)
            }
            val rightExtra = ceil(bounds.right - adv).toInt()
            if (rightExtra > 0) {
                maxRightOverhang = max(maxRightOverhang, rightExtra)
            }
            val baseline = layout.getLineBaseline(i)
            val topExtra = -bounds.top - baseline
            if (topExtra > maxTopOverhang) {
                maxTopOverhang = topExtra
            }
            val bottomExtra = baseline + bounds.bottom - layoutBottom
            if (bottomExtra > maxBottomOverhang) {
                maxBottomOverhang = bottomExtra
            }
        }
    }

    if (!minLeft.isFinite() || !maxRight.isFinite() || maxRight <= minLeft) {
        minLeft = 0f
        maxRight = 1f
    }

    val boldPad = if (fakeBold) ceil(fontSizePx * 0.035f).toInt().coerceAtLeast(1) else 0
    val advanceWidth = ceil(maxRight - minLeft).toInt().coerceAtLeast(1)
    return LayoutOverhangMetrics(
        minLineLeft = minLeft,
        maxLineRight = maxRight,
        advanceWidth = advanceWidth,
        layoutBottom = layoutBottom,
        leftPad = maxLeftOverhang + boldPad,
        rightPad = maxRightOverhang + boldPad + 1,
        topPad = maxTopOverhang,
        bottomPad = maxBottomOverhang + 1,
    )
}
