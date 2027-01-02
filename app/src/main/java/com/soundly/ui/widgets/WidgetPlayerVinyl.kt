package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.content.ContextCompat
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.data.repository.PlayerType
import com.soundly.player.PlayerUiState
import com.soundly.ui.componentes.PLAYER_SKIP_HEIGHT_SCALE
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val StageTop = Color(0xFF171518)
private val StageBottom = Color(0xFF100F12)

/** Sitio del plato dentro del widget, con las mismas proporciones que `VinylDeck`. */
internal class VinylDeckPlace(val unit: Dp, val start: Dp) {
    val centerX: Dp get() = start + unit * 0.205f
    val centerY: Dp get() = unit * 0.63f
    val radius: Dp get() = unit * 0.635f
    val right: Dp get() = centerX + radius
    val pivotX: Dp get() = start + unit * 0.88f
    val pivotY: Dp get() = unit * 0.14f

    /** Hasta dónde llega el brazo levantado. */
    val armRight: Dp get() = start + unit * 1.05f
}

/** El brazo recorre 23 grados a lo largo de la canción y, en pausa, descansa fuera del disco. */
internal fun vinylArmDegrees(isPlaying: Boolean, progress: Float): Float =
    if (isPlaying) 97f + progress.coerceIn(0f, 1f) * 23f else 77f

private enum class VinylPill { Heart, Previous, Play, Next }

/** El tocadiscos de la app: el plato enorme que se sale por la izquierda, el brazo y las pastillas. */
@UnstableApi
@Composable
internal fun VinylPlayerWidget(
    context: Context,
    uiState: PlayerUiState,
    session: WidgetSessionState,
    size: DpSize,
) {
    val isNarrow = size.width < PLAYER_NARROW_WIDTH
    when {
        isNarrow && size.height < 150.dp -> TinyVinyl(context, uiState, session, size)
        isNarrow || size.height >= 250.dp || size.height > size.width * 0.72f -> ColumnVinyl(context, uiState, session, size)
        size.height < PLAYER_STRIP_HEIGHT -> StripVinyl(context, uiState, session, size)
        else -> WideVinyl(context, uiState, session, size)
    }
}

@UnstableApi
@Composable
private fun TinyVinyl(context: Context, uiState: PlayerUiState, session: WidgetSessionState, size: DpSize) {
    val margin = 12.dp
    val deck = VinylDeckPlace(unit = min(size.width * 0.86f, size.height * 0.78f), start = 0.dp)
    val pill = 40.dp
    VinylStage(context, uiState, size, deck, hasScrim = true) {
        Column(modifier = GlanceModifier.fillMaxSize().padding(margin), horizontalAlignment = Alignment.End) {
            Spacer(GlanceModifier.defaultWeight())
            VinylPillButton(context, uiState, VinylPill.Play, pill, pill * 0.83f)
            Spacer(GlanceModifier.height(4.dp))
            VinylCredits(context, uiState, session, 13f, 11.5f, size.width - margin * 2, maxLines = 1)
        }
    }
}

/** Como en el teléfono: las pastillas en columna a la derecha y los créditos abajo, sobre el plato. */
@UnstableApi
@Composable
private fun ColumnVinyl(context: Context, uiState: PlayerUiState, session: WidgetSessionState, size: DpSize) {
    val isNarrow = size.width < 300.dp
    val margin = if (isNarrow) 12.dp else 18.dp
    val titleSize = if (isNarrow) 15f else 19f
    val artistSize = if (isNarrow) 12.5f else 14f
    val creditsRoom = context.homeTextHeight(session.fonts, WidgetFontWeight.Bold, titleSize) +
        context.homeTextHeight(session.fonts, WidgetFontWeight.Regular, artistSize) + margin

    val pills = if (size.height >= 240.dp) VinylPill.entries else VinylPill.entries - VinylPill.Heart
    val gap = 6.dp
    val pillHeight = ((size.height * 0.62f - gap * (pills.size - 1)) / pills.size).coerceIn(30.dp, 48.dp)
    val pillWidth = pillHeight * 1.2f

    val unit = min(size.width * 0.92f, (size.height - creditsRoom) / 0.985f)
    val spare = size.width - unit - pillWidth - margin
    val deck = VinylDeckPlace(unit = unit, start = (spare / 2).coerceAtLeast(0.dp))
    VinylStage(context, uiState, size, deck, hasScrim = true) {
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(margin),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.BottomStart) {
                VinylCredits(
                    context = context,
                    uiState = uiState,
                    session = session,
                    titleSize = titleSize,
                    artistSize = artistSize,
                    width = size.width - margin * 2 - pillWidth - 10.dp,
                    maxLines = if (isNarrow) 2 else 1,
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            Column {
                pills.forEachIndexed { index, pill ->
                    if (index > 0) Spacer(GlanceModifier.height(gap))
                    VinylPillButton(context, uiState, pill, pillWidth, pillHeight)
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun WideVinyl(context: Context, uiState: PlayerUiState, session: WidgetSessionState, size: DpSize) {
    val margin = 16.dp
    val deck = VinylDeckPlace(unit = min(size.height * 0.88f, size.width * 0.5f), start = 0.dp)
    val start = deck.armRight + 8.dp
    val width = size.width - start - margin
    val gap = 6.dp
    val pillWidth = ((width - gap * 3) / 4).coerceAtMost(58.dp)
    val pillHeight = (pillWidth * 1.05f).coerceAtMost(48.dp)
    VinylStage(context, uiState, size, deck, hasScrim = false) {
        Column(
            modifier = GlanceModifier.fillMaxSize().padding(start = start, end = margin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VinylCredits(context, uiState, session, 19f, 14f, width, maxLines = 2)
            Spacer(GlanceModifier.height(16.dp))
            VinylPillRow(context, uiState, VinylPill.entries, pillWidth, pillHeight, gap)
        }
    }
}

@UnstableApi
@Composable
private fun StripVinyl(context: Context, uiState: PlayerUiState, session: WidgetSessionState, size: DpSize) {
    val deck = VinylDeckPlace(unit = size.height, start = 0.dp)
    val margin = 14.dp
    val start = deck.armRight + 8.dp
    val pillWidth = 42.dp
    val gap = 4.dp
    val pills = when {
        size.width >= 340.dp -> listOf(VinylPill.Previous, VinylPill.Play, VinylPill.Next)
        size.width >= PLAYER_TINY_STRIP_WIDTH -> listOf(VinylPill.Play, VinylPill.Next)
        else -> listOf(VinylPill.Play)
    }
    val pillsWidth = pillWidth * pills.size + gap * (pills.size - 1)
    VinylStage(context, uiState, size, deck, hasScrim = false) {
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(start = start, end = margin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = GlanceModifier.defaultWeight(), contentAlignment = Alignment.CenterStart) {
                VinylCredits(
                    context, uiState, session, 15f, 12.5f, size.width - start - margin - pillsWidth - 10.dp, maxLines = 1,
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            VinylPillRow(context, uiState, pills, pillWidth, 40.dp, gap)
        }
    }
}

@UnstableApi
@Composable
private fun VinylStage(
    context: Context,
    uiState: PlayerUiState,
    size: DpSize,
    deck: VinylDeckPlace,
    hasScrim: Boolean,
    content: @Composable () -> Unit,
) {
    val stage = VinylWidgetArt.stage(context, size, deck, uiState, hasScrim)
    val arm = VinylWidgetArt.arm(context, deck.unit, vinylArmDegrees(uiState.isPlaying, uiState.widgetProgress))
    PlayerWidgetFrame(context, stage) {
        Box(
            modifier = GlanceModifier.fillMaxSize().padding(
                start = deck.pivotX - deck.unit * VinylWidgetArt.ARM_LEFT,
                top = deck.pivotY - deck.unit * VinylWidgetArt.ARM_TOP,
            ),
            contentAlignment = Alignment.TopStart,
        ) {
            Image(
                provider = ImageProvider(arm),
                contentDescription = null,
                modifier = GlanceModifier
                    .width(deck.unit * VinylWidgetArt.ARM_WIDTH)
                    .height(deck.unit * VinylWidgetArt.ARM_HEIGHT),
                contentScale = ContentScale.FillBounds,
            )
        }
        content()
    }
}

@Composable
private fun VinylCredits(
    context: Context,
    uiState: PlayerUiState,
    session: WidgetSessionState,
    titleSize: Float,
    artistSize: Float,
    width: Dp,
    maxLines: Int,
) {
    val ink = lerp(Color.White, VinylWidgetArt.tint(uiState), 0.16f)
    val title = uiState.widgetTitle(context)
    val lines = min(context.homeTitleLines(title, session.fonts, WidgetFontWeight.Bold, titleSize, width), maxLines)
    val fitted = if (lines > 1) titleSize else context.playerTitleSize(title, session.fonts, WidgetFontWeight.Bold, titleSize, width)
    Column(modifier = GlanceModifier.width(width)) {
        HomeText(context, title, session.fonts, ink, fitted, width, WidgetFontWeight.Bold, maxLines = lines)
        HomeText(context, uiState.widgetArtist(context), session.fonts, ink.copy(alpha = 0.72f), artistSize, width)
    }
}

@UnstableApi
@Composable
private fun VinylPillRow(
    context: Context,
    uiState: PlayerUiState,
    pills: List<VinylPill>,
    width: Dp,
    height: Dp,
    gap: Dp,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        pills.forEachIndexed { index, pill ->
            if (index > 0) Spacer(GlanceModifier.width(gap))
            VinylPillButton(context, uiState, pill, width, height)
        }
    }
}

@UnstableApi
@Composable
private fun VinylPillButton(context: Context, uiState: PlayerUiState, pill: VinylPill, width: Dp, height: Dp) {
    val isFavorite = uiState.isCurrentSongFavorite
    val scale = height / 48.dp
    val isLit = pill == VinylPill.Play || (pill == VinylPill.Heart && isFavorite)
    val iconSize = when (pill) {
        VinylPill.Heart -> 21.dp
        VinylPill.Play -> 34.dp
        else -> 24.dp
    } * scale
    PlayerIconButton(
        icon = when (pill) {
            VinylPill.Heart -> widgetFavoriteIconRes(PlayerType.VINYL, isFavorite)
            VinylPill.Previous -> R.drawable.ic_player_previous
            VinylPill.Play -> if (uiState.isPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play
            VinylPill.Next -> R.drawable.ic_player_next
        },
        description = context.getString(
            when (pill) {
                VinylPill.Heart -> R.string.cd_favorite
                VinylPill.Previous -> R.string.cd_previous
                VinylPill.Play -> if (uiState.isPlaying) R.string.cd_pause else R.string.cd_play
                VinylPill.Next -> R.string.cd_next
            },
        ),
        tint = Color.White,
        onClick = when (pill) {
            VinylPill.Heart -> actionRunCallback<ToggleFavoriteAction>()
            VinylPill.Previous -> actionRunCallback<PreviousAction>()
            VinylPill.Play -> actionRunCallback<PlayPauseAction>()
            VinylPill.Next -> actionRunCallback<NextAction>()
        },
        width = width,
        height = height,
        iconSize = iconSize,
        iconHeight = if (pill == VinylPill.Previous || pill == VinylPill.Next) iconSize * PLAYER_SKIP_HEIGHT_SCALE else iconSize,
        fill = Color.White.copy(alpha = if (isLit) 0.20f else 0.10f),
        corner = min(width, height) / 2,
    )
}

/** El dibujo de `VinylDeck` llevado a un lienzo normal: los widgets no pueden componer la pantalla de la app. */
internal object VinylWidgetArt {
    private const val STAGE_EDGE_PX = 900

    // Caja que ocupa el brazo alrededor de su pivote, en unidades del plato.
    const val ARM_LEFT = 0.42f
    const val ARM_TOP = 0.10f
    const val ARM_WIDTH = 0.66f
    const val ARM_HEIGHT = 0.86f
    private const val ARM_STEP_DEGREES = 0.5f

    fun tint(uiState: PlayerUiState): Color {
        val accent = WidgetArtRenderer.resolveAccent(uiState.artworkBitmap, uiState.currentBackgroundColor)
        return if (accent == 0) StageTop else Color(accent).copy(alpha = 1f)
    }

    fun stage(context: Context, size: DpSize, deck: VinylDeckPlace, uiState: PlayerUiState, hasScrim: Boolean): Bitmap {
        val px = backdropScale(context, size, STAGE_EDGE_PX)
        val w = (size.width.value * px).roundToInt().coerceAtLeast(2)
        val h = (size.height.value * px).roundToInt().coerceAtLeast(2)
        val art = uiState.artworkBitmap?.takeUnless { it.isRecycled }
        val artId = art?.let { "${it.width}x${it.height}:${it.generationId}" } ?: "none"
        val tint = tint(uiState)
        val key = "vinyl|${w}x$h|${deck.unit.value.roundToInt()}|${deck.start.value.roundToInt()}|$hasScrim|${tint.toArgb()}|$artId"
        return WidgetArtRenderer.getOrRenderCached(key) {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val background = Paint(Paint.DITHER_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h.toFloat(),
                    lerp(StageTop, tint, 0.34f).toArgb(), StageBottom.toArgb(),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), background)
            drawPlatter(
                context = context,
                canvas = canvas,
                cx = deck.centerX.value * px,
                cy = deck.centerY.value * px,
                r = deck.radius.value * px,
                px = px,
                artwork = art,
            )
            if (hasScrim) {
                val top = h * 0.60f
                val scrim = Paint(Paint.DITHER_FLAG).apply {
                    shader = LinearGradient(
                        0f, top, 0f, h.toFloat(),
                        intArrayOf(
                            StageBottom.copy(alpha = 0f).toArgb(),
                            StageBottom.copy(alpha = 0.62f).toArgb(),
                            StageBottom.copy(alpha = 0.92f).toArgb(),
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, top, w.toFloat(), h.toFloat(), scrim)
            }
            out
        }
    }

    private fun white(alpha: Float) = Color.White.copy(alpha = alpha).toArgb()

    private fun black(alpha: Float) = Color.Black.copy(alpha = alpha).toArgb()

    private fun stroke(width: Float, color: Int, isRound: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        this.color = color
        if (isRound) strokeCap = Paint.Cap.ROUND
    }

    private fun drawPlatter(
        context: Context,
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        px: Float,
        artwork: Bitmap?,
    ) {
        // Sombra del plato
        val shadowR = r * 1.08f
        val shadowX = cx + shadowR * 0.016f
        val shadowY = cy + shadowR * 0.025f
        canvas.drawCircle(shadowX, shadowY, shadowR, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = RadialGradient(
                shadowX, shadowY, shadowR,
                intArrayOf(black(0.62f), black(0.28f), black(0f)),
                floatArrayOf(0.76f, 0.92f, 1f),
                Shader.TileMode.CLAMP,
            )
        })

        // Disco y vetas del vinilo
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = RadialGradient(
                cx, cy, r,
                intArrayOf(
                    0xFF141316.toInt(), 0xFF161519.toInt(), 0xFF0A0A0C.toInt(),
                    0xFF131216.toInt(), 0xFF0B0B0D.toInt(), 0xFF2B2A2E.toInt(),
                ),
                floatArrayOf(0f, 0.52f, 0.58f, 0.82f, 0.97f, 1f),
                Shader.TileMode.CLAMP,
            )
        })
        canvas.drawCircle(cx, cy, r * 0.99f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            shader = SweepGradient(
                cx, cy,
                intArrayOf(
                    0xFF18171B.toInt(), 0xFF0C0C0E.toInt(), 0xFF1F1E22.toInt(), 0xFF0B0B0D.toInt(),
                    0xFF1C1B20.toInt(), 0xFF0C0C0F.toInt(), 0xFF18171B.toInt(),
                ),
                floatArrayOf(0f, 0.16f, 0.33f, 0.50f, 0.68f, 0.84f, 1f),
            )
            alpha = 140
        })

        drawGrooves(canvas, cx, cy, r)
        drawLabel(context, canvas, cx, cy, r * 0.52f, artwork)

        // Reflejo fijo de la luz sobre los surcos
        val labelR = r * 0.52f
        val sheen = SweepGradient(
            cx, cy,
            intArrayOf(
                white(0.16f), white(0.02f), white(0f), white(0.02f), white(0.15f),
                white(0.03f), white(0f), white(0.03f), white(0.16f),
            ),
            floatArrayOf(0f, 0.10f, 0.24f, 0.38f, 0.48f, 0.56f, 0.72f, 0.88f, 1f),
        )
        sheen.setLocalMatrix(Matrix().apply { setRotate(-26f, cx, cy) })
        canvas.drawCircle(cx, cy, (r + labelR) / 2f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = r - labelR
            shader = sheen
        })

        // Eje de aluminio, a escala del plato
        val pin = min(3.2f * px, r * 0.030f)
        canvas.drawCircle(cx, cy, pin * 1.44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = black(0.68f) })
        canvas.drawCircle(cx, cy, pin, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx - pin * 0.3f, cy - pin * 0.3f, pin * 1.4f,
                intArrayOf(0xFFF0EFEF.toInt(), 0xFFBDBABD.toInt(), 0xFF6B686E.toInt()),
                floatArrayOf(0f, 0.6f, 1f),
                Shader.TileMode.CLAMP,
            )
        })
    }

    private fun drawGrooves(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val fine = (r * 0.0026f).coerceAtLeast(0.65f)
        val band = (r * 0.0055f).coerceAtLeast(1.3f)
        val rim = (r * 0.0042f).coerceAtLeast(1f)
        val trackBreaks = setOf(0, 14, 29, 43, 54)
        for (i in 0..54) {
            val at = r * (0.605f + i * 0.0070f)
            if (i in trackBreaks) {
                canvas.drawCircle(cx, cy, at, stroke(band, black(0.78f)))
                canvas.drawCircle(cx, cy, at + r * 0.003f, stroke(fine, white(0.11f)))
            } else {
                canvas.drawCircle(cx, cy, at, stroke(fine, white(if (i % 3 == 0) 0.085f else 0.045f)))
            }
        }

        // Brillos sueltos: la misma semilla que la app, para que el disco sea el mismo.
        var seed = 0x5A17D15CL
        fun next(): Float {
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return (seed ushr 8).toFloat() / 0x01000000.toFloat()
        }
        repeat(78) {
            val at = r * (0.615f + next() * 0.355f)
            val start = next() * 360f
            val sweep = 14f + next() * 44f
            val alpha = 0.045f + next() * 0.075f
            canvas.drawArc(RectF(cx - at, cy - at, cx + at, cy + at), start, sweep, false, stroke(fine, white(alpha)))
        }

        // Surco final, con su espiral
        canvas.drawCircle(cx, cy, r * 0.602f, stroke(r * 0.055f, 0xFF09090B.toInt()))
        val spiral = Path()
        for (step in 0..120) {
            val along = step / 120f
            val theta = along * 3.2f * 2f * PI.toFloat()
            val at = r * (0.605f - 0.063f * along)
            if (step == 0) spiral.moveTo(cx + cos(theta) * at, cy + sin(theta) * at)
            else spiral.lineTo(cx + cos(theta) * at, cy + sin(theta) * at)
        }
        canvas.drawPath(spiral, stroke(fine, white(0.14f)))

        canvas.drawCircle(cx, cy, r * 0.993f, stroke(rim, white(0.24f)))
        canvas.drawCircle(cx, cy, r * 0.985f, stroke(fine, black(0.5f)))
    }

    private fun drawLabel(context: Context, canvas: Canvas, cx: Float, cy: Float, r: Float, artwork: Bitmap?) {
        canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF262329.toInt() })
        val art = artwork?.let { WidgetArtRenderer.ensureSoftwareBitmap(it) }
        if (art != null) {
            val scale = r * 2f / min(art.width, art.height)
            val cover = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            cover.setLocalMatrix(
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(cx - art.width * scale / 2f, cy - art.height * scale / 2f)
                },
            )
            canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = cover })
        } else {
            ContextCompat.getDrawable(context, R.drawable.ic_widget_album)?.mutate()?.let { icon ->
                val half = (r * 0.34f).roundToInt()
                icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
                icon.setTint(white(0.55f))
                icon.draw(canvas)
            }
        }
        canvas.drawCircle(cx, cy, r, stroke(r * 0.032f, black(0.42f)))
        canvas.drawCircle(cx, cy, r * 0.975f, stroke(r * 0.012f, white(0.16f)))
        canvas.drawCircle(cx, cy, r * 0.37f, stroke(r * 0.016f, black(0.24f)))
        canvas.drawCircle(cx, cy, r * 0.358f, stroke(r * 0.009f, white(0.14f)))
        val arc = r * 0.91f
        canvas.drawArc(RectF(cx - arc, cy - arc, cx + arc, cy + arc), -35f, 55f, false, stroke(r * 0.010f, white(0.18f), isRound = true))
    }

    /** El brazo va aparte: es lo único que se mueve, y así el plato no se vuelve a dibujar. */
    fun arm(context: Context, unit: Dp, degrees: Float): Bitmap {
        val px = min(resolveWidgetDensity(context), 420f / unit.value.coerceAtLeast(1f))
        val u = unit.value * px
        val step = (degrees / ARM_STEP_DEGREES).roundToInt() * ARM_STEP_DEGREES
        return WidgetArtRenderer.getOrRenderCached("arm|${u.roundToInt()}|$step") {
            val out = Bitmap.createBitmap(
                (u * ARM_WIDTH).roundToInt().coerceAtLeast(2),
                (u * ARM_HEIGHT).roundToInt().coerceAtLeast(2),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(out)
            val x = u * ARM_LEFT
            val y = u * ARM_TOP
            val steel = 0xFFBEBDBF.toInt()
            fun dot(radius: Float, color: Int, dy: Float = 0f) =
                canvas.drawCircle(x, y + dy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            fun line(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, color: Int, dx: Float = 0f, dy: Float = 0f) =
                canvas.drawLine(x + x0 + dx, y + y0 + dy, x + x1 + dx, y + y1 + dy, stroke(width, color, isRound = true))

            dot(u * 0.072f, black(0.45f), dy = u * 0.010f)
            dot(u * 0.066f, 0xFF414044.toInt())
            canvas.drawCircle(x, y, u * 0.065f, stroke(px, white(0.14f)))

            val elbow = u * 0.46f
            val headX = u * 0.60f
            val headY = u * 0.025f
            val tipX = u * 0.66f
            val tipY = u * 0.036f
            canvas.save()
            canvas.rotate(step, x, y)
            val sx = u * 0.008f
            val sy = u * 0.016f
            line(0f, 0f, elbow, 0f, u * 0.026f, black(0.28f), sx, sy)
            line(elbow, 0f, headX, headY, u * 0.020f, black(0.28f), sx, sy)
            line(headX, headY, tipX, tipY, u * 0.052f, black(0.34f), sx, sy)
            line(0f, 0f, elbow, 0f, u * 0.024f, 0xFF434247.toInt())
            line(0f, 0f, elbow, 0f, u * 0.014f, steel)
            line(elbow, 0f, headX, headY, u * 0.015f, steel)
            line(headX, headY, tipX, tipY, u * 0.049f, 0xFF222126.toInt())
            line(headX, headY, tipX, tipY, u * 0.014f, 0xFF928F96.toInt())
            canvas.restore()

            dot(u * 0.041f, steel)
            dot(u * 0.021f, 0xFF56545A.toInt())
            out
        }
    }
}
