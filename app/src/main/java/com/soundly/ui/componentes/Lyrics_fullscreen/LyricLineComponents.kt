package com.soundly.ui.componentes.Lyrics_fullscreen

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soundly.player.LyricLane
import com.soundly.player.LyricVariant
import com.soundly.player.StructuredLyricLine

// ==========================
// Constantes — copiadas tal cual de BitChord
// (sharedUi/.../ui/player/PlayerLyrics.kt)
// ==========================

internal val SmoothEasing = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)
private const val LINE_EDGE_WINDOW_MS = 350L
internal const val ACTIVE_LINE_CONTRAST_MS = 750

/**
 * Cuánto se levanta de la línea la palabra que se canta. Dos píxeles, y tienen
 * que ser unos dos: lo justo para que el ojo note que las palabras se mueven
 * bajo el barrido, poco para que nada parezca desprenderse de su renglón.
 */
internal val WORD_RISE_DP = 2.dp

/** Cuánto se abre el halo fuera de una letra. Ajustado: es luz de una letra. */
internal val GLOW_RADIUS_DP = 6.dp

/**
 * Cuánto se desvanece el borde del barrido en vez de cortar en seco. Un límite
 * duro se lee como límite: el ojo ve una barra viajando por las palabras en vez
 * de las palabras encendiéndose al cantarse.
 */
private val WIPE_FEATHER_DP = 30.dp

/**
 * El bloom tras la línea que se canta, en su punto más fuerte. Bien por debajo
 * de la mitad: el halo se dibuja con el mismo blanco que el texto, así que a
 * plena opacidad deja de leerse como luz y empieza a leerse como una segunda
 * copia mal impresa de las palabras.
 */
internal const val GLOW_ALPHA = 0.62f

/**
 * Cuánto más arriba se abre un renglón cuando lleva una palabra animada letra a
 * letra, en múltiplos de [WORD_RISE_DP]. Una letra que se hincha necesita el
 * sitio por encima del renglón del que creció o la banda en la que se dibuja le
 * corta la parte de arriba.
 */
private const val GROW_HEADROOM = 3f

/**
 * Dónde está una línea dentro de su propia animación: sin empezar, moviendo o
 * terminada. Cambia tres veces por línea, no sesenta veces por segundo, y es lo
 * que deja que las líneas que nadie canta se dibujen una vez y no una vez por
 * fotograma.
 */
internal const val PHASE_BEFORE = 0
internal const val PHASE_MOVING = 1
internal const val PHASE_AFTER = 2

/**
 * Cuánto se desenfoca una fila por su distancia a la que se canta.
 *
 * Las dos filas que rodean a la que suena quedan legibles — se puede leer hacia
 * atrás y hacia delante — y sólo más allá la pila se suelta. El último valor
 * vale para todo lo que quede más lejos, que es casi toda la lista.
 */
private val LYRIC_FALLOFF_BLUR = arrayOf(0.dp, 1.dp, 1.dp, 1.7.dp, 2.4.dp)

/** Lee [LYRIC_FALLOFF_BLUR] por distancia, sosteniendo el último valor más allá. */
private fun falloffBlur(values: Array<Dp>, distance: Int): Dp =
    values[distance.coerceIn(0, values.lastIndex)]

/**
 * El silencio entre dos versos, contado en vez de señalado.
 *
 * Del tamaño de los mismos 34sp en que se escriben los versos, para que un
 * silencio pese en la lista lo que las palabras de al lado. [GAP_DOT_REST] es lo
 * que aún muestra un punto apagado: lo justo para decir cuántos quedan, no tanto
 * como para leerse como ya contado.
 */
private const val GAP_DOTS = 3
private val GAP_DOT_SIZE = 13.dp
private val GAP_DOT_GAP = 5.dp
private const val GAP_DOT_REST = 0.25f
private const val GAP_REST_SCALE = 0.76f

/**
 * Cuánto se abre una fila de silencio mientras suena.
 *
 * Nada cuando no suena: un silencio que mantuviera su fila abierta durante todo
 * el verso de al lado dejaba un hueco en la lista. Se abre cuando se calla la
 * voz y se cierra cuando vuelve, así que la lista sólo carga un silencio
 * mientras hay uno.
 */
private val GAP_ROW_HEIGHT = 40.dp
private val GAP_ROW_SPACING = 16.dp

/** Un silencio que está sonando, así que su relleno se lee del reloj. */
private const val GAP_RUNNING = -1f

/** El margen que llevan todas las filas, para que el ritmo de la lista no se rompa. */
private val GLOW_ROOM_DP = 10.dp

// ==========================
// LyricLineItem
// ==========================

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun LyricLineItem(
    line: StructuredLyricLine,
    subLine: StructuredLyricLine? = null,
    positionMs: Long,
    clock: MutableLongState,
    distanceFromActive: Int,
    onColor: Color,
    room: Float,
    isUserScrolling: Boolean = false,
    allowTranslation: Boolean = true,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
    onLineClick: () -> Unit = {}
) {
    val isActive by remember(line, positionMs) {
        derivedStateOf { positionMs >= line.startMs && positionMs < line.endMs }
    }

    val sharedModifier = if (isActive && sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                rememberSharedContentState(key = "active_lyric_line"),
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    } else Modifier

    val activeWeight by remember(line, positionMs) {
        derivedStateOf {
            val lineDur = (line.endMs - line.startMs).coerceAtLeast(1L)
            val window = LINE_EDGE_WINDOW_MS.coerceAtMost(lineDur / 2L).coerceAtLeast(120L)
            when {
                positionMs < line.startMs -> {
                    val before = line.startMs - positionMs
                    if (before < window) 1f - (before.toFloat() / window.toFloat()) else 0f
                }
                positionMs >= line.endMs -> {
                    val after = positionMs - line.endMs
                    if (after < window) 1f - (after.toFloat() / window.toFloat()) else 0f
                }
                else -> {
                    val within = (positionMs - line.startMs).toFloat() / lineDur.toFloat()
                    0.88f + 0.12f * (within * within * (3f - 2f * within))
                }
            }.coerceIn(0f, 1f)
        }
    }

    val baseEmphasis by remember(distanceFromActive) {
        derivedStateOf {
            when {
                distanceFromActive <= 0 -> 1f
                distanceFromActive == 1 -> 0.7f
                distanceFromActive == 2 -> 0.48f
                else -> 0.28f
            }
        }
    }
    val emphasis by remember(activeWeight, baseEmphasis) {
        derivedStateOf {
            (baseEmphasis * (1f - activeWeight) + 1f * activeWeight).coerceIn(0.28f, 1f)
        }
    }

    val targetBaseAlpha = 1f - 0.50f * activeWeight

    val lineElevationPx = with(LocalDensity.current) { (-6).dp.toPx() * activeWeight }
    val animatedElevationY by animateFloatAsState(
        targetValue = lineElevationPx,
        animationSpec = tween(durationMillis = 420, easing = SmoothEasing),
        label = "lyricsElevationY"
    )
    val animatedAlpha by animateFloatAsState(
        targetValue = (0.28f + 0.72f * emphasis).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 400, easing = SmoothEasing),
        label = "lyricsAlpha"
    )
    val animatedTranslationAlpha by animateFloatAsState(
        targetValue = (0.16f + 0.58f * emphasis).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 320, easing = SmoothEasing),
        label = "lyricsTranslationAlpha"
    )
    val animatedBaseAlpha by animateFloatAsState(
        targetValue = targetBaseAlpha,
        animationSpec = tween(durationMillis = ACTIVE_LINE_CONTRAST_MS, easing = SmoothEasing),
        label = "lyricsBaseContrast"
    )

    // La línea que se canta es la única nítida y el resto cae por desenfoque:
    // ahí está la profundidad de campo. Al desplazar la lista a mano todo vuelve
    // a foco, porque lo que se busca entonces es leer, no seguir el canto.
    val targetBlur = if (isActive || isUserScrolling) 0.dp
    else falloffBlur(LYRIC_FALLOFF_BLUR, distanceFromActive)
    val animatedBlur by animateDpAsState(
        targetValue = targetBlur,
        animationSpec = tween(durationMillis = 400, easing = SmoothEasing),
        label = "lyricsBlur"
    )

    val lineGap = lineGapForRoom(room)

    val titleStyleHm = MaterialTheme.typography.headlineMedium
    val titleStyleHs = MaterialTheme.typography.headlineSmall
    val titleStyle = if (room > 0.72f) titleStyleHm else titleStyleHs
    val weight = fontWeightForActive(activeWeight)
    val textStyle = titleStyle.copy(fontWeight = weight)

    val itemAlignment = line.lane.toAlignment()
    val horizontalAlignment = line.lane.toHorizontalAlignment()
    val activeVerticalPadding = activeVerticalPaddingForRoom(room, isActive)
    val contentWidthFraction = contentWidthFractionForLane(line.lane)

    Box(
        modifier = modifier
            .then(sharedModifier)
            .fillMaxWidth()
            .padding(vertical = activeVerticalPadding)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onLineClick
            ),
        contentAlignment = itemAlignment
    ) {
        val spacedBy = lineGap * 1.4f
        Column(
            verticalArrangement = Arrangement.spacedBy(spacedBy),
            horizontalAlignment = horizontalAlignment,
            modifier = Modifier
                .fillMaxWidth(contentWidthFraction)
                .graphicsLayer {
                    alpha = animatedAlpha
                    translationY = animatedElevationY
                }
                .then(
                    if (animatedBlur > 0.05.dp) Modifier.blur(animatedBlur, BlurredEdgeTreatment.Unbounded)
                    else Modifier
                )
        ) {
            line.secondaryLines.getOrNull(0)?.let { secondaryLine ->
                SecondaryLyricLine(
                    variant = secondaryLine,
                    clock = clock,
                    onColor = onColor,
                    room = room,
                    lane = line.lane,
                    placement = SecondaryPlacement.TOP,
                    visibleWeight = activeWeight,
                    baseTranslationAlpha = animatedTranslationAlpha * 0.88f
                )
            }

            if (line.words.isNotEmpty()) {
                ActiveLyricsLine(
                    line = line,
                    clock = clock,
                    baseColor = onColor.copy(alpha = animatedBaseAlpha),
                    fillColor = onColor,
                    style = textStyle,
                    isActive = activeWeight > 0.05f
                )
            } else if (line.text.isEmpty()) {
                // Un silencio: no hay palabras que encender, así que el hueco se
                // cuenta con puntos que se llenan mientras dura. Ver
                // [InstrumentalBreakRow].
                InstrumentalBreakRow(
                    line = line,
                    clock = clock,
                    isActive = isActive,
                    color = onColor,
                    blur = animatedBlur,
                    alpha = animatedAlpha,
                )
            } else {
                Text(
                    text = line.text,
                    style = textStyle,
                    color = onColor,
                    textAlign = line.lane.toTextAlign(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val bottomSecondary = remember(subLine, line.translation, line.secondaryLines, allowTranslation) {
                subLine?.let {
                    LyricVariant(text = it.text, words = it.words)
                } ?: line.translation?.takeIf { allowTranslation }?.let {
                    LyricVariant(text = it)
                } ?: line.secondaryLines.getOrNull(1)
            }

            bottomSecondary?.let { secondaryLine ->
                SecondaryLyricLine(
                    variant = secondaryLine,
                    clock = clock,
                    onColor = onColor,
                    room = room,
                    lane = line.lane,
                    placement = SecondaryPlacement.BOTTOM,
                    visibleWeight = activeWeight,
                    baseTranslationAlpha = animatedTranslationAlpha * 0.84f
                )
            }
        }
    }
}

// ==========================
// InstrumentalBreakRow
// ==========================

/**
 * El silencio entre dos versos, contado en vez de señalado.
 *
 * Tres puntos que se llenan de izquierda a derecha a lo largo del silencio, y
 * una fila que sólo ocupa sitio mientras suena: un silencio que mantuviera su
 * fila abierta todo el verso de al lado dejaba un hueco en la lista y el panel
 * pasaba por encima de un espacio vacío hasta lo siguiente que se canta.
 */
@Composable
private fun InstrumentalBreakRow(
    line: StructuredLyricLine,
    clock: MutableLongState,
    isActive: Boolean,
    color: Color,
    blur: Dp,
    alpha: Float,
) {
    val swell by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isActive) 400 else 350,
            easing = SmoothEasing,
        ),
        label = "gapSwell",
    )

    // Lo que lleva lleno el silencio. Antes de empezar y después de terminar
    // vale 0 o 1 y ya no cambia, así que sólo el silencio que está sonando lee
    // el reloj — y sólo él se vuelve a dibujar en cada fotograma.
    val fill = remember(line, clock) {
        derivedStateOf(structuralEqualityPolicy()) {
            val now = clock.longValue
            when {
                now <= line.startMs -> 0f
                now >= line.endMs -> 1f
                else -> GAP_RUNNING
            }
        }
    }

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .fillMaxWidth()
            .height((GAP_ROW_HEIGHT + GAP_ROW_SPACING) * swell)
            .clipToBounds(),
    ) {
        Box(
            modifier = Modifier
                .blur(blur, BlurredEdgeTreatment.Unbounded)
                .clip(RoundedCornerShape(10.dp))
                // El mismo margen que lleva cada verso, para que el ritmo de la
                // lista no se rompa en un silencio.
                .padding(GLOW_ROOM_DP)
                .size(
                    width = GAP_DOT_SIZE * GAP_DOTS + GAP_DOT_GAP * (GAP_DOTS - 1),
                    height = GAP_DOT_SIZE,
                )
                .graphicsLayer {
                    val grow = GAP_REST_SCALE + (1f - GAP_REST_SCALE) * swell
                    scaleX = grow
                    scaleY = grow
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    this.alpha = alpha * swell
                }
                .drawBehind {
                    // Se lee aquí y no en composición: el relleno se mueve cada
                    // fotograma, y así un silencio cuesta redibujar tres
                    // círculos en vez de recomponer la fila entera.
                    val span = (line.endMs - line.startMs).coerceAtLeast(1L)
                    val through = fill.value.takeUnless { it == GAP_RUNNING }
                        ?: ((clock.longValue - line.startMs).toFloat() / span).coerceIn(0f, 1f)
                    val radius = GAP_DOT_SIZE.toPx() / 2f
                    val stride = (GAP_DOT_SIZE + GAP_DOT_GAP).toPx()
                    repeat(GAP_DOTS) { dot ->
                        // Cada punto tiene su parte del silencio y la llena a lo
                        // ancho: por eso se encienden de izquierda a derecha.
                        val lit = (through * GAP_DOTS - dot).coerceIn(0f, 1f)
                        drawCircle(
                            color = color.copy(alpha = GAP_DOT_REST + (1f - GAP_DOT_REST) * lit),
                            radius = radius,
                            center = Offset(radius + dot * stride, size.height / 2f),
                        )
                    }
                },
        )
    }
}

// ==========================
// SecondaryLyricLine
// ==========================

@Composable
internal fun SecondaryLyricLine(
    variant: LyricVariant,
    clock: MutableLongState,
    onColor: Color,
    room: Float,
    lane: LyricLane,
    placement: SecondaryPlacement,
    visibleWeight: Float,
    baseTranslationAlpha: Float,
) {
    val secondaryStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium)

    val effectiveAlpha by animateFloatAsState(
        targetValue = (baseTranslationAlpha * visibleWeight).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 420, easing = SmoothEasing),
        label = "secondaryAlpha"
    )
    val driftY by animateFloatAsState(
        targetValue = if (visibleWeight > 0.5f) 0f else when (placement) {
            SecondaryPlacement.TOP -> -6f
            SecondaryPlacement.BOTTOM -> 6f
        },
        animationSpec = tween(durationMillis = 520, easing = SmoothEasing),
        label = "secondaryDrift"
    )
    val lineVisible = visibleWeight > 0.02f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = effectiveAlpha
                translationY = driftY
            }
    ) {
        if (variant.words.isNotEmpty()) {
            val variantLine = remember(variant) {
                StructuredLyricLine(
                    text = variant.text,
                    startMs = variant.words.first().startMs,
                    endMs = variant.words.last().endMs,
                    words = variant.words
                )
            }
            ActiveLyricsLine(
                line = variantLine,
                clock = clock,
                baseColor = onColor.copy(alpha = 0.34f),
                fillColor = onColor,
                style = secondaryStyle,
                isActive = lineVisible
            )
        } else {
            Text(
                text = variant.text,
                style = secondaryStyle,
                color = onColor,
                textAlign = lane.toTextAlign(),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ==========================
// ActiveLyricsLine — SweptLyricLine de BitChord
// ==========================

/**
 * Una línea sincronizada, dibujada como tres copias del mismo `Text`:
 *
 *  1. **Apagada** — el texto sin cantar, también con su elevación (el cuadro
 *     entero se mueve: cola apagada y cabeza encendida a la vez).
 *  2. **Bloom** — el mismo texto difuminado, enmascarado letra a letra con
 *     `DstIn` al brillo que le toca. Sólo aparece en palabras sostenidas.
 *  3. **Encendida** — el texto a plena luz, recortado al barrido y con su borde
 *     desvanecido.
 *
 * La elevación se aplica *fuera* del barrido, así lo que sube es el cuadro
 * terminado y no una copia que se desliza por debajo de otra.
 */
@Composable
internal fun ActiveLyricsLine(
    line: StructuredLyricLine,
    clock: MutableLongState,
    baseColor: Color,
    fillColor: Color,
    style: TextStyle,
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val words = line.words
    val text = remember(words) { buildLineText(words) }
    val spans = remember(text, words) { wordSpans(text, words) }
    val sweeps = remember(words, spans) { sweepSpans(words, spans) }
    val growing = remember(words) { growingWords(words) }

    val animatesFrom = remember(line.startMs, words) { animatesFromMs(line.startMs, words) }
    val animatesUntil = remember(line.endMs, words, growing) {
        animatesUntilMs(line.endMs, words, growing)
    }

    // Compartido por las tres copias: se dibujan una tras otra en el mismo hilo,
    // así que sólo hay una letra en la mano en cada momento.
    val growth = remember { CharGrowth() }

    var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }

    // Dónde está la línea dentro de su propia animación — sin empezar, moviendo
    // o terminada. Se lee sólo al dibujar, y sólo dice "moviendo" en los pocos
    // segundos en que la línea se canta: fuera de ahí el dibujo es idéntico en
    // cada fotograma, así que las líneas que nadie canta no vuelven a recorrer
    // sus palabras.
    val phase = remember(line, clock) {
        derivedStateOf(structuralEqualityPolicy()) {
            val now = clock.longValue
            when {
                now < animatesFrom -> PHASE_BEFORE
                now > animatesUntil -> PHASE_AFTER
                else -> PHASE_MOVING
            }
        }
    }

    // Dónde se dibuja la línea, con la posición congelada en los extremos de su
    // ventana. Es una lambda y no un valor porque corre en la fase de dibujo:
    // leer el reloj dentro de ella invalida el dibujo, no la composición, y así
    // un fotograma cuesta un recorte y un redibujo de un texto ya medido en vez
    // de recomponer la línea — y con ella su medición — sesenta veces por
    // segundo.
    val drawnAt: () -> Long = {
        when (phase.value) {
            PHASE_MOVING -> clock.longValue
            PHASE_BEFORE -> animatesFrom - 1L
            else -> animatesUntil + 1L
        }
    }

    val density = LocalDensity.current
    val wordRisePx = with(density) { WORD_RISE_DP.toPx() }
    val glowAlpha = if (isActive) GLOW_ALPHA else 0f
    // El borde desvanecido es del renglón que se canta; en los demás el corte
    // llega de golpe y no hace falta capa propia. Igual que en BitChord, que
    // pasa `feather = isActive`.
    val feather = isActive

    val alignedStyle = style.copy(textAlign = line.lane.toTextAlign())

    // Se lleva a las dos copias desde la misma aritmética, que es lo que las
    // mantiene una encima de la otra.
    val riseAgainst: (Modifier) -> Modifier = { inner ->
        Modifier
            .drawWithContent {
                val measured = layout
                if (measured == null || words.isEmpty()) {
                    drawContent()
                } else {
                    riseWith(
                        layout = measured,
                        words = words,
                        growing = growing,
                        positionMs = drawnAt(),
                        peak = wordRisePx,
                        growth = growth,
                    )
                }
            }
            .then(inner)
    }

    val sweep = Modifier.drawWithContent {
        val position = drawnAt()
        when {
            // Cantada y terminada: toda encendida. Se comprueba primero para que
            // las líneas de arriba y de abajo cuesten una comparación.
            position >= line.endMs -> drawContent()
            // Sin empezar: nada encendida, la copia apagada es todo.
            position <= line.startMs -> Unit
            else -> layout?.let {
                sweepTo(
                    layout = it,
                    revealedChars = revealedChars(text, words, line.startMs, position),
                    spans = sweeps,
                    feather = feather,
                )
            }
        }
    }

    Box(modifier) {
        Text(
            text = text,
            style = alignedStyle,
            color = baseColor,
            // Las tres copias comparten este mismo `TextLayoutResult`: se miden
            // del mismo texto y el mismo estilo, así que basta con capturarlo
            // una vez y las tres quedan superpuestas al píxel. Sin él, el
            // barrido no tiene dónde cortar y la línea nunca se enciende.
            onTextLayout = { layout = it },
            modifier = Modifier
                .fillMaxWidth()
                .then(riseAgainst(Modifier)),
        )

        if (glowAlpha > 0.01f) {
            Text(
                text = text,
                style = alignedStyle,
                color = fillColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = glowAlpha }
                    .blur(GLOW_RADIUS_DP, BlurredEdgeTreatment.Unbounded)
                    // Cada letra se enmascara a su propio brillo con DstIn, y eso
                    // necesita una capa propia en la que borrar: contra el fondo
                    // se llevaría por delante lo que hay detrás.
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val measured = layout ?: return@drawWithContent
                        glowGrown(
                            layout = measured,
                            words = words,
                            growing = growing,
                            positionMs = drawnAt(),
                            peak = wordRisePx,
                            growth = growth,
                        )
                    },
            )
        }

        Text(
            text = text,
            style = alignedStyle,
            color = fillColor,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    riseAgainst(
                        Modifier
                            // El borde desvanece borrando en esta capa, así que la
                            // capa tiene que existir — y sólo mientras se dibuja.
                            .graphicsLayer {
                                compositingStrategy = if (feather) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            }
                            .then(sweep),
                    ),
                ),
        )
    }
}

// ==========================
// Dibujo — port literal de BitChord
// ==========================

/**
 * Dibuja este texto recortado a las letras de las palabras sostenidas, cada una
 * con su propio brillo — la luz que la voz está dando de verdad, en vez de una
 * banda arrastrada tras el barrido.
 *
 * Nada en absoluto en una línea de sílabas normales: las palabras que se
 * encienden son las que se sostienen lo bastante para haberlo ganado.
 */
internal fun ContentDrawScope.glowGrown(
    layout: TextLayoutResult,
    words: List<com.soundly.player.TimedWord>,
    growing: List<GrowingWord>,
    positionMs: Long,
    peak: Float,
    growth: CharGrowth,
) {
    if (!isGrowing(growing, positionMs)) return
    val em = layout.layoutInput.style.fontSize.toPx()
    val length = layout.layoutInput.text.length
    val spans = wordSpans(layout.layoutInput.text.text, words)
    for (word in growing) {
        if (positionMs < word.startMs || positionMs > word.restsAtMs) continue
        val span = spans[word.index]
        val fall = wordFall(words, word.index, positionMs)
        for (char in span.first..minOf(span.last, length - 1)) {
            word.sampleInto(char - span.first, positionMs, growth)
            if (growth.bloom <= 0.01f) continue
            val visualLine = layout.getLineForOffset(char)
            val from = layout.xOn(char, visualLine)
            val to = layout.xOn(char + 1, visualLine)
            if (to <= from) continue
            val dx = growth.shift * em
            val dy = -growth.rise * peak * fall
            val rowTop = layout.getLineTop(visualLine)
            val bottom = layout.getLineBottom(visualLine)
            val overhang = (to - from) * (growth.scale - 1f) / 2f
            clipRect(
                left = from - overhang + dx,
                top = rowTop - peak * GROW_HEADROOM,
                right = to + overhang + dx,
                bottom = bottom,
            ) {
                translate(left = dx, top = dy) {
                    scale(
                        growth.scale,
                        growth.scale,
                        Offset((from + to) / 2f, (rowTop + bottom) / 2f),
                    ) {
                        this@glowGrown.drawContent()
                    }
                }
                // Acotado al recorte de esta letra, así baja el brillo de ésta y
                // deja a sus vecinas — que van un tiempo por detrás — donde están.
                drawRect(
                    color = Color.White.copy(alpha = growth.bloom),
                    blendMode = BlendMode.DstIn,
                )
            }
        }
    }
}

/**
 * Redibuja esta línea con la palabra que se canta levantada del renglón, y las
 * de detrás asentándose.
 *
 * La línea se corta en las fronteras de palabra y cada trozo se reproduce a su
 * propia altura, que es lo que CSS consigue gratis haciendo de cada sílaba su
 * propia caja. Cortar entre palabras y no dentro de una significa que ningún
 * glifo se parte, y los trozos que están en el suelo — casi todos, casi
 * siempre — son una sola reproducción entre todos.
 *
 * No cuesta nada hasta que algo está fuera del suelo: una línea sin elevación
 * se dibuja una vez, igual que antes de todo esto.
 */
internal fun ContentDrawScope.riseWith(
    layout: TextLayoutResult,
    words: List<com.soundly.player.TimedWord>,
    growing: List<GrowingWord>,
    positionMs: Long,
    peak: Float,
    growth: CharGrowth,
) {
    if (!isLifted(words, growing, positionMs)) {
        drawContent()
        return
    }
    val em = layout.layoutInput.style.fontSize.toPx()
    val spans = wordSpans(layout.layoutInput.text.text, words)
    for (visualLine in 0 until layout.lineCount) {
        val lineStart = layout.getLineStart(visualLine)
        val lineEnd = layout.getLineEnd(visualLine, visibleEnd = true)
        // La caja del propio renglón. Lo que está quieto se recorta justo a
        // esto: una banda abierta hacia arriba se llevaría el fondo del renglón
        // anterior y lo dibujaría por segunda vez, y dos pasadas de una línea
        // semitransparente no suman la misma línea.
        val top = layout.getLineTop(visualLine)
        val bottom = layout.getLineBottom(visualLine)
        var at = lineStart
        var edge = layout.getLineLeft(visualLine)
        for (index in words.indices) {
            val span = spans[index]
            val start = maxOf(span.first, lineStart)
            val end = minOf(span.last + 1, lineEnd)
            if (start >= end) continue
            // Sólo mientras se mueve de verdad. Cuando la última letra se ha
            // posado, la palabra vuelve a ser una palabra cantada normal
            // asentándose, y las dos coinciden exactamente en el relevo.
            val held = growing.firstOrNull { it.index == index }
                ?.takeIf { positionMs in it.startMs..it.restsAtMs }
            val lift = wordLift(words, index, positionMs)
            // Una palabra sin nada ocurriendo se deja al tramo plano, que es
            // toda la línea para todas menos una sílaba.
            if (held == null && lift <= 0.01f) continue
            val from = layout.xOn(start, visualLine)
            val to = layout.xOn(end, visualLine)
            if (to <= from) continue
            // Todo lo que hay entre la última palabra subida y ésta está plano,
            // y baja en un solo trozo por muchas palabras que abarque.
            if (start > at) sliceRisen(edge, top, from, bottom, 0f)
            if (held != null) {
                growEach(
                    layout, held, words, positionMs, visualLine,
                    start, end, top, bottom, peak, em, growth,
                )
            } else {
                // Sólo lo que está fuera del suelo recibe sitio por encima del
                // renglón para estarlo.
                sliceRisen(from, top - peak, to, bottom, -lift * peak)
            }
            at = end
            edge = to
        }
        if (at < lineEnd) {
            sliceRisen(edge, top, layout.getLineRight(visualLine), bottom, 0f)
        }
    }
}

/**
 * Redibuja una palabra sostenida letra a letra, cada una con su hinchazón.
 *
 * La palabra se corta entre caracteres y no entre palabras, para que una letra
 * pueda escalarse alrededor de su propio centro sin que las de al lado vengan
 * con ella. Cada trozo se recorta a donde la letra *va*, no a donde está: un
 * glifo crecido alrededor de su centro se sale de la caja en la que se dispuso,
 * y recortar a esa caja le cortaría los dos lados mientras se hincha.
 */
@Suppress("LongParameterList")
internal fun ContentDrawScope.growEach(
    layout: TextLayoutResult,
    word: GrowingWord,
    words: List<com.soundly.player.TimedWord>,
    positionMs: Long,
    visualLine: Int,
    start: Int,
    end: Int,
    top: Float,
    bottom: Float,
    peak: Float,
    em: Float,
    growth: CharGrowth,
) {
    // El asentado es el mismo que el de cualquier palabra: una letra se posa en
    // la misma elevación pequeña, y luego baja con el resto de la línea.
    val fall = wordFall(words, word.index, positionMs)
    val first = wordSpans(layout.layoutInput.text.text, words)[word.index].first
    // Sitio donde hincharse: por encima del renglón y no dentro de él. El punto
    // de escala sigue en el centro del renglón: escalar sobre el centro de la
    // *banda* haría bajar cada letra a medida que crece.
    val ceiling = top - peak * GROW_HEADROOM
    val middle = (top + bottom) / 2f
    for (char in start until end) {
        word.sampleInto(char - first, positionMs, growth)
        val from = layout.xOn(char, visualLine)
        val to = layout.xOn(char + 1, visualLine)
        if (to <= from) continue
        val dx = growth.shift * em
        val dy = -growth.rise * peak * fall
        val overhang = (to - from) * (growth.scale - 1f) / 2f
        clipShiftedDown(
            left = from - overhang + dx,
            top = ceiling,
            right = to + overhang + dx,
            bottom = bottom,
            dy = dy,
        ) {
            translate(left = dx) {
                scale(growth.scale, growth.scale, Offset((from + to) / 2f, middle)) {
                    this@growEach.drawContent()
                }
            }
        }
    }
}

/**
 * Dónde cae un desplazamiento horizontalmente *en el renglón del que salió*.
 *
 * [TextLayoutResult.getHorizontalPosition] responde por el renglón al que
 * pertenece el propio desplazamiento — y el desplazamiento justo después del
 * último carácter de un renglón parte pertenece al siguiente, así que preguntar
 * dónde *termina* una palabra que llega a un salto da una posición en el
 * extremo izquierdo, un renglón más abajo. Un trozo cortado entre ahí y el
 * principio de la palabra queda vacío, y el recorrido da el renglón por
 * terminado.
 *
 * Para párrafos RTL el primer carácter de un renglón visual está en el borde
 * derecho y el último en el izquierdo: eso se respeta aquí para que quienes
 * llaman obtengan límites de recorte correctos.
 */
private fun TextLayoutResult.xOn(offset: Int, visualLine: Int): Float {
    val lineStart = getLineStart(visualLine)
    val lineEndVisible = getLineEnd(visualLine, visibleEnd = true)
    val lineLeft = getLineLeft(visualLine)
    val lineRight = getLineRight(visualLine)

    val rtl = getParagraphDirection(lineStart.coerceIn(0, (layoutInput.text.length - 1).coerceAtLeast(0))) ==
        ResolvedTextDirection.Rtl

    return when {
        offset <= lineStart -> if (rtl) lineRight else lineLeft
        offset >= lineEndVisible -> if (rtl) lineLeft else lineRight
        else -> (getHorizontalPosition(offset, usePrimaryDirection = true))
            .coerceIn(lineLeft, lineRight)
    }
}

/** Un trozo de una línea, recortado a su propio ancho y dibujado a su altura. */
private fun ContentDrawScope.sliceRisen(
    from: Float,
    top: Float,
    to: Float,
    bottom: Float,
    dy: Float,
) {
    if (to <= from) return
    clipShiftedDown(left = from, top = top, right = to, bottom = bottom, dy = dy) {
        this@sliceRisen.drawContent()
    }
}

/**
 * Recorta a [left]..[right] y desplaza el contenido [dy] hacia abajo, de modo
 * que lo que se dibuja es la banda pedida pero con el texto movido en vertical.
 */
private fun DrawScope.clipShiftedDown(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    dy: Float,
    block: DrawScope.() -> Unit,
) {
    clipRect(left = left, top = top, right = right, bottom = bottom) {
        translate(top = dy) { block() }
    }
}

/**
 * Dónde cae un índice de carácter fraccionario a lo ancho de un renglón visual.
 *
 * Dentro de un tramo con tiempo propio que cae entero en este renglón, el índice
 * se lee como una porción del tramo y se reparte por su ancho. Leído letra a
 * letra, el borde cruzaba una "w" en el mismo tiempo que una "i": aceleraba y
 * frenaba dentro de cada palabra, un temblor que una nota larga dejaba a la
 * vista.
 */
private fun horizontalAt(
    layout: TextLayoutResult,
    chars: Float,
    visualLine: Int,
    spans: List<IntRange>,
): Float {
    val lineStart = layout.getLineStart(visualLine)
    val lineEndVisible = layout.getLineEnd(visualLine, visibleEnd = true)
    val lineEndAll = layout.getLineEnd(visualLine, visibleEnd = false)
    val word = spans.firstOrNull { chars >= it.first && chars < it.last + 1 }
    if (word != null && word.first >= lineStart && word.last + 1 <= lineEndVisible) {
        val from = layout.xOn(word.first, visualLine)
        val to = layout.xOn(word.last + 1, visualLine)
        return from + (to - from) * (chars - word.first) / (word.last + 1 - word.first)
    }
    // Una palabra partida por un salto de línea, o el espacio entre dos:
    // letra a letra, que es todo lo que necesita un espacio o media palabra.
    val index = chars.toInt().coerceIn(lineStart, lineEndAll)
    val here = layout.xOn(index, visualLine)
    val rawNext = index + 1
    val textLen = layout.layoutInput.text.length
    val spills: Boolean = layout.getLineForOffset(rawNext.coerceIn(0, textLen)) != visualLine
    val next: Float = if (spills) {
        if (rawNext > lineEndVisible) {
            val rtl = layout.getParagraphDirection(
                visualLine.coerceAtMost(lineEndAll).coerceIn(0, textLen - 1)
            ) == ResolvedTextDirection.Rtl
            if (rtl) layout.getLineLeft(visualLine) else layout.getLineRight(visualLine)
        } else {
            layout.xOn(rawNext.coerceAtMost(lineEndVisible), visualLine)
        }
    } else {
        layout.xOn(rawNext, visualLine)
    }
    return here + (next - here) * (chars - index)
}

/**
 * Dibuja este texto recortado a sus primeros [revealedChars] caracteres.
 *
 * Las líneas partidas se llevan un renglón visual a la vez: los ya pasados se
 * dibujan enteros, el que lleva la frontera se corta en ella, y el resto se
 * deja a la copia apagada. Dentro de una palabra el corte se mueve por su ancho
 * a ritmo constante — ver [horizontalAt].
 *
 * El límite se desvanece después por delante del corte en vez de dejarlo seco,
 * lo que necesita que quien llama dé a esto una capa propia en la que borrar.
 */
internal fun ContentDrawScope.sweepTo(
    layout: TextLayoutResult,
    revealedChars: Float,
    spans: List<IntRange>,
    feather: Boolean,
) {
    if (revealedChars <= 0f) return
    val textLen = layout.layoutInput.text.length
    if (revealedChars >= textLen) {
        drawContent()
        return
    }
    // La dirección se lee del propio resultado del layout y no de heurísticas
    // sobre el texto: así la geometría va en el mismo paso con el que Compose
    // dispuso los glifos.
    val offset = layout.getLineStart(0).coerceIn(0, (layout.layoutInput.text.length - 1).coerceAtLeast(0))
    val rtl = layout.getParagraphDirection(offset) == ResolvedTextDirection.Rtl

    for (visualLine in 0 until layout.lineCount) {
        val lineStart = layout.getLineStart(visualLine)
        val lineEndVisible = layout.getLineEnd(visualLine, visibleEnd = true)
        val lineEndAll = layout.getLineEnd(visualLine, visibleEnd = false)

        // Los renglones cuyo primer carácter va más allá de la frontera no
        // tienen nada encendido. Se usa `>` (no `>=`) para que un renglón cuyo
        // primer carácter cae justo en la frontera sí se dibuje: es el renglón
        // de la frontera y tiene que mostrar el borde desvanecido.
        if (revealedChars <= lineStart) return

        val cut = revealedChars < lineEndAll
        val charPos = if (cut) {
            horizontalAt(layout, revealedChars, visualLine, spans)
        } else {
            if (rtl) layout.getLineLeft(visualLine) else layout.getLineRight(visualLine)
        }

        val lineLeft = layout.getLineLeft(visualLine)
        val lineRight = layout.getLineRight(visualLine)
        val safeCharPos = charPos.coerceIn(lineLeft, lineRight)

        // El desvanecido corre *por delante* de la frontera, hacia lo que aún
        // está por cantar: encendido sólido hasta ahora, apagándose a lo largo
        // de los siguientes [WIPE_FEATHER_DP]. Por detrás, la letra que se canta
        // en este momento era la parte más apagada de la copia encendida, y la
        // línea se quedaba con una cola apagada y luego saltaba a plena — que se
        // leía como si el brillo llegara tarde.
        //
        // Se abre a lo largo de los primeros [WIPE_FEATHER_DP] de cada renglón
        // en vez de aparecer a plena anchura, o la primera letra de cada renglón
        // saltaría medio encendida en el fotograma en que el barrido la alcanza.
        val featherPx = if (feather && cut) {
            minOf(
                WIPE_FEATHER_DP.toPx(),
                if (rtl) lineRight - safeCharPos else safeCharPos - lineLeft,
            )
        } else {
            0f
        }
        val lead = if (rtl) {
            (safeCharPos - featherPx).coerceAtLeast(lineLeft)
        } else {
            (safeCharPos + featherPx).coerceAtMost(lineRight)
        }

        val (clipLeft, clipRight) = if (rtl) lead to lineRight else lineLeft to lead
        if (clipLeft >= clipRight) continue

        val top = layout.getLineTop(visualLine)
        val bottom = layout.getLineBottom(visualLine)
        clipRect(left = clipLeft, top = top, right = clipRight, bottom = bottom) {
            this@sweepTo.drawContent()
        }

        // Sólo el renglón que lleva la frontera tiene un borde que suavizar.
        if (featherPx < 0.5f) continue

        // Acotado a la banda de este renglón para que la máscara no alcance a
        // los de arriba y abajo: DstIn borra todo lo que la fuente no cubre, y
        // fuera del recorte no hay fuente alguna.
        clipRect(top = top, bottom = bottom) {
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.White,
                    1f to Color.Transparent,
                    startX = safeCharPos,
                    endX = if (rtl) safeCharPos - featherPx else safeCharPos + featherPx,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }
}
