package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.content.res.ResourcesCompat
import com.soundly.R
import com.soundly.data.repository.LyricsStyle
import com.soundly.player.LyricLane
import com.soundly.player.PlayerUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.ui.componentes.LyricTickerSlot
import com.soundly.ui.componentes.Lyrics_fullscreen.buildLineText
import com.soundly.ui.componentes.Lyrics_fullscreen.revealedChars
import com.soundly.ui.componentes.lyrics_constellation.ConstellationSprites
import com.soundly.ui.componentes.lyrics_constellation.SoundlyConstellationAdapter
import com.soundly.ui.componentes.lyrics_constellation.makeConstellationSprites
import com.soundly.ui.componentes.prepareModernLyricLines
import com.soundly.ui.componentes.resolveGapWindow
import com.soundly.ui.componentes.resolveLyricTickerSlot
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** El widget se pinta de vez en cuando: se adelanta un poco para no ir siempre por detrás de la voz. */
private const val LYRICS_LEAD_MS = 250L

/** Qué se ve ahora mismo: la línea que se canta o la pausa que viene después de ella. */
internal class WidgetLyricsMoment(
    val lines: List<StructuredLyricLine>,
    /** Línea actual; en una pausa, la última cantada, y -1 si la canción aún no ha empezado a cantarse. */
    val index: Int,
    val positionMs: Long,
    /** Avance de la pausa instrumental, 0..1, o null si se está cantando. */
    val gap: Float?,
    val isSynced: Boolean,
) {
    val current: StructuredLyricLine? get() = lines.getOrNull(index)

    /** Cuántos caracteres de la línea actual se han cantado ya. */
    val revealed: Float
        get() {
            val line = current ?: return 0f
            val text = line.shownText
            return if (isSynced) revealedChars(text, line.words, line.startMs, positionMs) else text.length.toFloat()
        }
}

internal val StructuredLyricLine.shownText: String
    get() = if (words.isEmpty()) text.trim() else buildLineText(words)

/** Las mismas reglas que la letra de la app para saber qué línea toca y cuándo es una pausa. */
internal fun resolveWidgetLyrics(uiState: PlayerUiState): WidgetLyricsMoment? {
    val lines = prepareModernLyricLines(uiState)
    if (lines.none { it.text.isNotBlank() }) return null
    if (lines.none { it.startMs > 0L || it.endMs > 0L }) {
        // Sin tiempos: se reparte la letra a lo largo de la canción.
        val spoken = lines.filter { it.text.isNotBlank() }
        val index = (uiState.widgetProgress * spoken.size).toInt().coerceIn(0, spoken.lastIndex)
        return WidgetLyricsMoment(spoken, index, uiState.positionMs, gap = null, isSynced = false)
    }
    val position = uiState.positionMs + LYRICS_LEAD_MS
    val slot = resolveLyricTickerSlot(lines, position)
    if (slot.kind == LyricTickerSlot.GAP) {
        val (start, end) = resolveGapWindow(lines, slot)
        val through = (position - start).toFloat() / (end - start).coerceAtLeast(1L)
        return WidgetLyricsMoment(lines, slot.index, position, through.coerceIn(0f, 1f), isSynced = true)
    }
    return WidgetLyricsMoment(lines, slot.index.coerceIn(0, lines.lastIndex), position, gap = null, isSynced = true)
}

/** Brillo de cada uno de los tres puntos de una pausa: se encienden uno tras otro. */
internal fun gapDotLight(index: Int, progress: Float): Float =
    ((progress * 3f - index) / 0.55f).coerceIn(0f, 1f)

/** Palabras que caben a la vez como estrellas: el grupo en el que está la que se canta. */
internal fun constellationWindow(count: Int, singing: Int, capacity: Int): IntRange {
    if (count <= capacity) return 0 until count
    val groups = (count + capacity - 1) / capacity
    val size = (count + groups - 1) / groups
    val start = (singing.coerceIn(0, count - 1) / size) * size
    return start until min(count, start + size)
}

/** Dibuja la letra con el estilo elegido en la app, en un solo mapa de bits. */
internal object WidgetLyricsArt {
    private val LineAlpha = floatArrayOf(1f, 0.8f, 0.7f, 0.58f, 0.46f)
    private const val UNSUNG_ALPHA = 0.45f
    private const val GAP_DOT_REST = 0.25f
    private const val MAX_EDGE_PX = 1120

    /** El mapa ocupa todo el widget, para que los brillos no se corten, y la letra va dentro de [area]. */
    fun render(
        context: Context,
        uiState: PlayerUiState,
        session: WidgetSessionState,
        moment: WidgetLyricsMoment,
        size: DpSize,
        area: DpRect,
    ): Bitmap {
        val px = backdropScale(context, size, MAX_EDGE_PX)
        val out = Bitmap.createBitmap(
            (size.width.value * px).roundToInt().coerceAtLeast(8),
            (size.height.value * px).roundToInt().coerceAtLeast(8),
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(out).apply { translate(area.left.value * px, area.top.value * px) }
        val page = Page(
            context = context,
            canvas = canvas,
            w = (area.width.value * px).roundToInt().coerceAtLeast(8),
            h = (area.height.value * px).roundToInt().coerceAtLeast(8),
            px = px,
            sky = RectF(
                -area.left.value * px,
                -area.top.value * px,
                (size.width - area.left).value * px,
                (size.height - area.top).value * px,
            ),
        )
        when {
            session.lyricsStyle == LyricsStyle.CONSTELLATION -> page.constellation(uiState, moment)
            session.lyricsStyle == LyricsStyle.MOCHI_WRITING -> page.handwriting(moment)
            else -> page.standard(moment, session.fonts)
        }
        return out
    }

    private fun white(alpha: Float) = Color.White.copy(alpha = alpha.coerceIn(0f, 1f)).toArgb()

    /** Hoja de [w] x [h] píxeles; [sky] es el widget entero visto desde su esquina. */
    private class Page(
        val context: Context,
        val canvas: Canvas,
        val w: Int,
        val h: Int,
        val px: Float,
        val sky: RectF,
    ) {
        val dpWidth = w / px
        val dpHeight = h / px

        // ---- Letra normal ----

        fun standard(moment: WidgetLyricsMoment, fonts: WidgetFonts) {
            val (face, isFakeBold) = fonts.resolvePaintStyle(WidgetFontWeight.ExtraBold)
            val base = when {
                dpWidth < 200f -> 19f
                dpHeight >= 190f -> if (dpWidth >= 440f) 32f else 27f
                else -> 23f
            }
            val currentText = moment.current?.shownText.orEmpty()
            val size = fittedSize(currentText, face, base, smallest = 15f, maxHeight = h * 0.86f)
            val gapBetween = size * 0.42f * px
            fun block(line: StructuredLyricLine) =
                layout(line.shownText, paint(face, size, isFakeBold), if (line.lane == LyricLane.RIGHT) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)

            val dots = moment.gap
            val dotsHeight = size * 1.2f * px
            val active = if (dots == null) moment.current?.let(::block) else null
            val activeHeight = active?.height?.toFloat() ?: dotsHeight

            // Como en la app, al 40 %. Si la línea anterior no va a caber casi entera, la actual sube arriba:
            // media línea cortada bajo el encabezado parece un fallo.
            val isShort = h < activeHeight + size * 2.6f * px
            val centered = h * 0.42f - activeHeight / 2f
            val before = moment.lines.take(if (dots != null) moment.index + 1 else max(0, moment.index)).lastOrNull { it.text.isNotBlank() }
            val hasRoomBefore = before == null || centered - gapBetween >= block(before).height * 0.8f
            val top = if (isShort || !hasRoomBefore) {
                min((h - activeHeight) / 2f, size * 0.12f * px).coerceAtLeast(0f)
            } else {
                centered.coerceAtLeast(0f)
            }

            val neighbours = ArrayList<Pair<StaticLayout, Pair<Float, Float>>>()
            var y = top + activeHeight + gapBetween
            var step = 1
            var next = moment.index + 1
            while (y < h && next < moment.lines.size) {
                val line = moment.lines[next++]
                if (line.text.isBlank()) continue
                val block = block(line)
                val alpha = if (moment.isSynced) UNSUNG_ALPHA else 0.95f
                neighbours += block to (y to alpha * LineAlpha[min(step, LineAlpha.lastIndex)])
                y += block.height + gapBetween
                step++
            }
            y = top
            step = 1
            var previous = if (dots != null) moment.index else moment.index - 1
            while (y > 0 && previous >= 0) {
                val line = moment.lines[previous--]
                if (line.text.isBlank()) continue
                val block = block(line)
                y -= block.height + gapBetween
                neighbours += block to (y to LineAlpha[min(step, LineAlpha.lastIndex)] * 0.72f)
                step++
            }

            val layer = canvas.saveLayer(null, null)
            canvas.clipRect(sky.left, 0f, sky.right, h.toFloat())
            val soft = BlurMaskFilter(0.7f * px, BlurMaskFilter.Blur.NORMAL)
            neighbours.forEach { (block, place) ->
                drawBlock(block, place.first, place.second, soft)
            }
            fadeEdges(
                top = if (top > size * px) 0.16f else 0f,
                bottom = if (isShort) 0.24f else 0.30f,
                keepTop = top,
                keepBottom = top + activeHeight,
            )
            canvas.restoreToCount(layer)

            if (active != null) drawSwept(active, top, moment.revealed) else drawDots(top + dotsHeight / 2f, size, dots ?: 0f)
        }

        /** La línea que se canta: entera en su tono apagado y, encima, lo ya cantado con su resplandor. */
        private fun drawSwept(block: StaticLayout, top: Float, revealed: Float) {
            drawBlock(block, top, UNSUNG_ALPHA, null)
            if (revealed <= 0f) return
            sweptLayer(block, top, revealed) {
                drawBlock(block, top, 0.34f, BlurMaskFilter(6f * px, BlurMaskFilter.Blur.NORMAL))
            }
            sweptLayer(block, top, revealed) { drawBlock(block, top, 1f, null) }
        }

        /** Deja ver lo que pinta [draw] hasta el carácter [revealed], con el borde suave. */
        private fun sweptLayer(block: StaticLayout, top: Float, revealed: Float, draw: () -> Unit) {
            val length = block.text.length
            if (revealed >= length - 0.01f) {
                draw()
                return
            }
            val offset = revealed.toInt().coerceIn(0, length - 1)
            val row = block.getLineForOffset(offset)
            val from = block.getPrimaryHorizontal(offset)
            val isRowEnd = offset + 1 >= block.getLineEnd(row)
            val isRtl = block.getParagraphDirection(row) < 0
            val to = when {
                !isRowEnd -> block.getPrimaryHorizontal(offset + 1)
                isRtl -> block.getLineLeft(row)
                else -> block.getLineRight(row)
            }
            val x = from + (to - from) * (revealed - offset)
            val rowTop = top + block.getLineTop(row)
            val rowBottom = top + block.getLineBottom(row)
            val feather = 9f * px

            val layer = canvas.saveLayer(null, null)
            draw()
            val cut = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
            val edge = if (isRtl) x - feather to x + feather * 0.4f else x - feather * 0.4f to x + feather
            cut.shader = LinearGradient(
                edge.first, 0f, edge.second, 0f,
                if (isRtl) white(0f) else white(1f),
                if (isRtl) white(1f) else white(0f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(sky.left, rowTop, sky.right, rowBottom, cut)
            canvas.drawRect(sky.left, rowBottom, sky.right, sky.bottom, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
            canvas.restoreToCount(layer)
        }

        // ---- Escritura a mano ----

        fun handwriting(moment: WidgetLyricsMoment) {
            val face = ResourcesCompat.getFont(context, R.font.mochi_cursive) ?: Typeface.DEFAULT
            val base = when {
                dpWidth < 200f -> 22f
                dpHeight >= 190f -> if (dpWidth >= 440f) 40f else 34f
                else -> 28f
            }
            val currentText = moment.current?.shownText.orEmpty()
            val size = fittedSize(currentText, face, base, smallest = 17f, maxHeight = h * 0.92f)
            fun block(line: StructuredLyricLine) = layout(line.shownText, paint(face, size, isFakeBold = false))

            val dots = moment.gap
            val active = if (dots == null) moment.current?.let(::block) else null
            val activeHeight = active?.height?.toFloat() ?: (size * 1.3f * px)
            val spacing = size * 0.5f * px
            val hasRoom = h > activeHeight + size * 1.6f * px
            val top = if (hasRoom) h * 0.56f - activeHeight / 2f else (h - activeHeight) / 2f

            val alphas = floatArrayOf(0.42f, 0.22f, 0.10f)
            val layer = canvas.saveLayer(null, null)
            canvas.clipRect(sky.left, 0f, sky.right, h.toFloat())
            var y = top
            var step = 0
            var previous = if (dots != null) moment.index else moment.index - 1
            var below: Pair<StaticLayout?, Float> = active to top
            while (y > 0 && previous >= 0 && step < alphas.size) {
                val line = moment.lines[previous--]
                if (line.text.isBlank()) continue
                val block = block(line)
                y -= block.height + spacing
                drawBlock(block, y, alphas[step], BlurMaskFilter(0.4f * (step + 1) * px, BlurMaskFilter.Blur.NORMAL))
                below.first?.let { connector(block, y, it, below.second, if (step == 0) 0.40f else 0.16f) }
                below = block to y
                step++
            }
            fadeEdges(top = 0.16f, bottom = 0f, keepTop = top, keepBottom = h.toFloat())
            canvas.restoreToCount(layer)

            if (active == null) {
                drawDots(top + activeHeight / 2f, size * 0.8f, dots ?: 0f)
                return
            }
            // Lo que falta se insinúa: el widget no se anima y la línea vacía parecería un error.
            drawBlock(active, top, 0.24f, null)
            val revealed = moment.revealed
            if (revealed > 0f) sweptLayer(active, top, revealed) { drawBlock(active, top, 1f, null) }
            if (revealed > 0f && revealed < active.text.length) nib(active, top, revealed)
        }

        /** El lazo fino que une el final de una línea con el principio de la siguiente. */
        private fun connector(from: StaticLayout, fromTop: Float, to: StaticLayout, toTop: Float, alpha: Float) {
            val last = from.lineCount - 1
            val startX = from.getLineRight(last)
            val startY = fromTop + from.getLineBaseline(last) - from.paint.textSize * 0.14f
            val endX = to.getLineLeft(0)
            val endY = toTop + to.getLineBaseline(0) - to.paint.textSize * 0.28f
            val dy = (endY - startY).coerceAtLeast(16f)
            val middle = (startY + endY) / 2f
            val outX = min(startX + 14f * px, w - 3f * px)
            val inX = max(endX - 10f * px, 2f * px)
            val path = Path().apply {
                moveTo(startX, startY)
                cubicTo(outX, startY + dy * 0.14f, outX + 2f * px, middle - dy * 0.05f, (startX + endX) / 2f, middle)
                cubicTo(inX - 2f * px, middle + dy * 0.12f, inX, endY + dy * 0.08f, endX, endY)
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.3f * px
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(startX, startY, endX, endY, white(alpha * 0.35f), white(alpha), Shader.TileMode.CLAMP)
            })
        }

        private fun nib(block: StaticLayout, top: Float, revealed: Float) {
            val offset = revealed.toInt().coerceIn(0, block.text.length - 1)
            val row = block.getLineForOffset(offset)
            val x = block.getPrimaryHorizontal(offset)
            val y = top + block.getLineBaseline(row) - block.paint.textSize * 0.24f
            glow(x, y, 7f * px, 0.9f)
            canvas.drawCircle(x, y, 1.5f * px, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white(1f) })
        }

        // ---- Constelación ----

        fun constellation(uiState: PlayerUiState, moment: WidgetLyricsMoment) {
            val accent = WidgetArtRenderer.resolveAccent(uiState.artworkBitmap, uiState.currentBackgroundColor)
            val tint = if (accent == 0) Color.White else Color(accent).copy(alpha = 1f)
            val starlight = lerp(tint, Color.White, 0.36f)
            val sprites = sprites(tint)
            dust(uiState.title, starlight)

            val line = moment.current
            if (moment.gap != null || line == null) {
                // En la pausa, tres luceros que se encienden uno tras otro.
                val spread = min(w * 0.16f, 46f * px)
                for (i in 0..2) {
                    val light = gapDotLight(i, moment.gap ?: 0f)
                    val x = w / 2f + (i - 1) * spread
                    stamp(sprites.accentGlow.asAndroidBitmap(), x, h / 2f, 70f * px, 0.22f * light)
                    stamp(sprites.cross.asAndroidBitmap(), x, h / 2f, (20f + 16f * light) * px, GAP_DOT_REST + 0.75f * light)
                }
                return
            }

            // La forma sale de la app: la misma canción dibuja siempre la misma constelación.
            val input = SoundlyConstellationAdapter.buildInput(
                lyrics = uiState.lyrics,
                lines = listOf(line),
                durationMs = uiState.durationMs,
                allowTranslations = false,
            )
            val stars = SoundlyConstellationAdapter.chartConstellations(
                input = input,
                trackKey = "${uiState.title}#${moment.index}",
                width = w.toFloat(),
                height = h.toFloat(),
                compact = true,
            ).firstOrNull()?.stars.orEmpty()
            if (stars.isEmpty()) return

            val now = if (moment.isSynced) moment.positionMs else Long.MAX_VALUE
            val singing = if (moment.isSynced) stars.indexOfLast { it.startMs <= now } else -1
            val capacity = (dpWidth / 50f).toInt().coerceIn(3, 8)
            val shown = constellationWindow(stars.size, max(singing, 0), capacity).map { stars[it] to (it) }

            val isNarrow = dpWidth < 240f || dpHeight < 110f
            val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            val serifMedium = runCatching { Typeface.create(Typeface.SERIF, 500, false) }.getOrDefault(serif)
            val small = paint(serif, if (isNarrow) 11.5f else 13.5f, isFakeBold = false)
            val big = paint(serifMedium, if (isNarrow) 21f else 29f, isFakeBold = false)

            // Cada palabra recibe un ancho según su largo, así no se pisan aunque la línea sea larga.
            val widths = shown.map { (star, _) -> small.measureText(star.word) + 12f * px }
            val usable = w * 0.94f
            val stretch = (usable / widths.sum()).coerceAtMost(1.9f)
            var x = (w - widths.sum() * stretch) / 2f
            val lowest = shown.minOf { it.first.at.y }
            val highest = shown.maxOf { it.first.at.y }
            val bandTop = big.textSize * 1.5f
            val bandBottom = h - small.textSize * 2.2f
            val spots = shown.mapIndexed { i, (star, _) ->
                val cell = widths[i] * stretch
                val at = x + cell / 2f
                x += cell
                val lift = if (highest - lowest < 1f) 0.5f else (star.at.y - lowest) / (highest - lowest)
                at to bandTop + (bandBottom - bandTop).coerceAtLeast(0f) * (0.16f + 0.68f * lift)
            }

            for (i in 1 until spots.size) {
                val isSung = shown[i].second <= singing || singing < 0 && !moment.isSynced
                val (ax, ay) = spots[i - 1]
                val (bx, by) = spots[i]
                filament(ax, ay, bx, by, 4.5f * px, starlight.copy(alpha = if (isSung) 0.14f else 0.05f))
                filament(ax, ay, bx, by, 1f * px, Color.White.copy(alpha = if (isSung) 0.52f else 0.16f))
            }
            shown.forEachIndexed { i, (star, ordinal) ->
                val (cx, cy) = spots[i]
                val isSinging = ordinal == singing
                val isSung = !moment.isSynced || ordinal < singing
                val cross = if (isSinging) 40f else if (isSung) 18f else 13f
                if (isSinging) stamp(sprites.accentGlow.asAndroidBitmap(), cx, cy, 150f * px, 0.20f)
                stamp(sprites.cross.asAndroidBitmap(), cx, cy, cross * px, if (isSinging) 1f else if (isSung) 0.80f else 0.34f)
                if (isSinging) {
                    canvas.drawCircle(cx, cy, 13f * px, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 0.9f * px
                        color = starlight.copy(alpha = 0.42f).toArgb()
                    })
                    val half = big.measureText(star.word) / 2f
                    val tx = cx.coerceIn(min(half, w / 2f), max(w - half, w / 2f))
                    val baseline = cy - 17f * px
                    glowText(star.word, tx, baseline, big)
                } else {
                    val alpha = if (isSung) 0.92f else 0.50f
                    centered(star.word, cx, cy + small.textSize + 9f * px, small, alpha)
                }
            }
        }

        private fun sprites(accent: Color): ConstellationSprites = synchronized(spriteLock) {
            spriteCache?.takeIf { it.first == accent }?.second
                ?: makeConstellationSprites(Density(px), Color.White, accent).also { spriteCache = accent to it }
        }

        /** Polvo de estrellas de la app, con la misma semilla por canción para que no salte entre refrescos. */
        private fun dust(key: String, starlight: Color) {
            val random = Random(key.hashCode() * 31 + 2026)
            val dot = Paint(Paint.ANTI_ALIAS_FLAG)
            val area = sky.width() * sky.height() / (px * px)
            repeat((area / 700f).roundToInt().coerceIn(30, 132)) { i ->
                val tier = i % 10
                val radius = when {
                    tier < 5 -> 0.55f + random.nextFloat() * 0.55f
                    tier < 8 -> 0.85f + random.nextFloat() * 0.85f
                    else -> 1.35f + random.nextFloat() * 1.15f
                }
                val alpha = 0.14f + random.nextFloat() * 0.30f
                val tint = if (random.nextFloat() < 0.38f) starlight else Color.White
                dot.color = tint.copy(alpha = alpha).toArgb()
                val x = sky.left + random.nextFloat() * sky.width()
                val y = sky.top + random.nextFloat() * sky.height()
                canvas.drawCircle(x, y, radius * px * 0.55f, dot)
            }
        }

        private fun filament(ax: Float, ay: Float, bx: Float, by: Float, width: Float, color: Color) {
            canvas.drawLine(ax, ay, bx, by, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeWidth = width
                strokeCap = Paint.Cap.ROUND
                this.color = color.toArgb()
            })
        }

        private fun stamp(sprite: Bitmap, x: Float, y: Float, extent: Float, alpha: Float) {
            val half = extent / 2f
            canvas.drawBitmap(
                sprite,
                null,
                RectF(x - half, y - half, x + half, y + half),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    this.alpha = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                },
            )
        }

        private fun glowText(text: String, x: Float, baseline: Float, paint: TextPaint) {
            val halo = TextPaint(paint).apply {
                maskFilter = BlurMaskFilter(7f * px, BlurMaskFilter.Blur.NORMAL)
            }
            centered(text, x, baseline, halo, 0.40f)
            centered(text, x, baseline, paint, 1f)
        }

        private fun centered(text: String, x: Float, baseline: Float, paint: TextPaint, alpha: Float) {
            val half = paint.measureText(text) / 2f
            val at = x.coerceIn(min(half, w / 2f), max(w - half, w / 2f))
            paint.color = white(alpha)
            canvas.drawText(text, at - half, baseline, paint)
        }

        // ---- Común ----

        private fun paint(face: Typeface, size: Float, isFakeBold: Boolean) =
            TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                typeface = face
                textSize = size * px
                isFakeBoldText = isFakeBold
            }

        private fun layout(
            text: String,
            paint: TextPaint,
            alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        ): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, w)
            .setAlignment(alignment)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.96f)
            .build()

        /** El tamaño de siempre, salvo que la línea sea tan larga que no quepa entera. */
        private fun fittedSize(text: String, face: Typeface, base: Float, smallest: Float, maxHeight: Float): Float {
            var size = base
            while (size > smallest) {
                val block = layout(text, paint(face, size, isFakeBold = false))
                if (block.height <= maxHeight && block.lineCount <= 4) break
                size -= 1f
            }
            return size
        }

        private fun drawBlock(block: StaticLayout, top: Float, alpha: Float, blur: BlurMaskFilter?) {
            if (top > h || top + block.height < 0) return
            val paint = block.paint
            paint.color = white(alpha)
            paint.maskFilter = blur
            canvas.save()
            canvas.translate(0f, top)
            block.draw(canvas)
            canvas.restore()
            paint.maskFilter = null
        }

        /** Las líneas vecinas se apagan hacia los bordes, sin tocar la que se canta. */
        private fun fadeEdges(top: Float, bottom: Float, keepTop: Float, keepBottom: Float) {
            val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
            val upper = min(h * top, keepTop)
            if (upper > 1f) {
                mask.shader = LinearGradient(0f, 0f, 0f, upper, white(0f), white(1f), Shader.TileMode.CLAMP)
                canvas.drawRect(sky.left, 0f, sky.right, upper, mask)
            }
            val lower = max(h * (1f - bottom), keepBottom)
            if (bottom > 0f && lower < h - 1f) {
                mask.shader = LinearGradient(0f, lower, 0f, h.toFloat(), white(1f), white(0f), Shader.TileMode.CLAMP)
                canvas.drawRect(sky.left, lower, sky.right, h.toFloat(), mask)
            }
        }

        private fun drawDots(centerY: Float, size: Float, progress: Float) {
            val radius = size * 0.19f * px
            for (i in 0..2) {
                val light = gapDotLight(i, progress)
                val swell = 0.86f + 0.14f * light + 0.06f * sin(light * PI.toFloat())
                val x = radius * 1.1f + i * radius * 2.8f
                if (light > 0.3f) glow(x, centerY, radius * 2.1f, 0.34f * light)
                canvas.drawCircle(x, centerY, radius * swell, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = white(GAP_DOT_REST + (1f - GAP_DOT_REST) * light)
                })
            }
        }

        private fun glow(x: Float, y: Float, radius: Float, alpha: Float) {
            canvas.drawCircle(x, y, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(x, y, radius, intArrayOf(white(alpha), white(alpha * 0.4f), white(0f)), null, Shader.TileMode.CLAMP)
            })
        }
    }

    private val spriteLock = Any()
    private var spriteCache: Pair<Color, ConstellationSprites>? = null
}
