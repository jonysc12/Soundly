package com.soundly.ui.widgets

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.unit.ColorProvider
import androidx.media3.common.util.UnstableApi
import com.soundly.R
import com.soundly.ai.SoundlyCoreAiEngine
import com.soundly.ai.director.DirectorState
import com.soundly.ai.director.SoundlyDirector
import com.soundly.assistant.OutsideRequests
import com.soundly.assistant.SpokenRequest
import com.soundly.ui.componentes.ai.EliseArt
import com.soundly.ui.componentes.ai.OrbMood
import com.soundly.ui.componentes.ai.SoundlySky
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@UnstableApi
@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface EliseWidgetEntryPoint {
    fun director(): SoundlyDirector
    fun engine(): SoundlyCoreAiEngine
    fun outsideRequests(): OutsideRequests
}

/** Lo que Elise está haciendo por un toque en el widget, aparte de dirigir. */
internal enum class EliseMoment { IDLE, SEARCHING, FAILED }

/** Lo que enseña el widget, ya traducido a textos. */
internal class EliseScene(
    val mood: OrbMood,
    /** Encima de la frase: el tema que suena. */
    val label: String?,
    val line: String,
    /** Lo mismo en dos palabras, para cuando la frase no cabe. */
    val shortLine: String,
    /** [shortLine] cuenta algo que está pasando y no solo invita a pedir. */
    val hasNews: Boolean,
    val isDirecting: Boolean,
    val isBusy: Boolean,
    val isOff: Boolean,
    val hasVoice: Boolean,
)

/**
 * Elise en la pantalla de inicio: uno solo para todos los tamaños. Crece de su círculo a una barra para pedirle
 * música, y de ahí a la tarjeta de Inicio con sugerencias.
 */
@UnstableApi
class EliseWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entryPoint = EntryPointAccessors.fromApplication(context, EliseWidgetEntryPoint::class.java)
        val session = WidgetSessionLoader.load(context)
        val director = entryPoint.director()
        val settings = entryPoint.engine().settingsFlow
        provideContent {
            val state by director.state.collectAsState()
            val ai by settings.collectAsState()
            val now by moment.collectAsState()
            EliseContent(context, session, sceneOf(context, state, now, isOn = ai.enabled, hasVoice = ai.voiceInputEnabled))
        }
    }

    @Composable
    internal fun EliseContent(context: Context, session: WidgetSessionState, scene: EliseScene) {
        val size = LocalSize.current
        when {
            size.width < 132.dp && size.height < 132.dp -> Orb(context, scene, size)
            size.height < 112.dp -> Bar(context, session, scene, size)
            size.width < 132.dp -> Pillar(context, scene, size)
            else -> Card(context, session, scene, size)
        }
    }

    // ── Los cuatro repartos ──────────────────────────────────────────────────

    @Composable
    private fun Orb(context: Context, scene: EliseScene, size: DpSize) {
        // Un cuadrado dentro de la celda: alargado parecería otra cosa.
        val side = min(size.width, size.height)
        val orb = side * 0.66f
        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Sea(context, scene, DpSize(side, side), corner = side * 0.30f, orb = OrbSpot((side - orb) / 2, (side - orb) / 2, orb)) {}
        }
    }

    /** Lo que cabe en la barra junto al círculo. */
    private class BarFit(val label: String?, val line: String?, val lineSize: Float, val showsMic: Boolean, val showsMain: Boolean, val button: Dp)

    @Composable
    private fun Bar(context: Context, session: WidgetSessionState, scene: EliseScene, size: DpSize) {
        val height = min(size.height, 76.dp)
        val inset = height * 0.16f
        val orb = height - inset * 2
        val fit = barFit(context, session, scene, room = size.width - inset * 2 - orb, tallest = min(orb, 44.dp), fitsLabel = height >= 56.dp)
        Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Sea(context, scene, DpSize(size.width, height), corner = height / 2, orb = OrbSpot(inset, inset, orb)) {
                Row(
                    modifier = GlanceModifier.fillMaxSize().padding(start = inset + orb + if (fit.line != null) TEXT_GAP else 0.dp, end = inset),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = GlanceModifier.defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                        val width = size.width - inset * 2 - orb - TEXT_GAP - buttonsWidth(fit.button, fit.showsMic, fit.showsMain)
                        if (fit.label != null) HomeText(context, fit.label, session.fonts, SoundlySky, 12f, width, WidgetFontWeight.SemiBold)
                        if (fit.line != null) HomeText(context, fit.line, session.fonts, Color.White, fit.lineSize, width, WidgetFontWeight.SemiBold)
                    }
                    if (fit.showsMic) {
                        Spacer(GlanceModifier.width(BUTTON_GAP))
                        MicButton(context, fit.button)
                    }
                    if (fit.showsMain) {
                        Spacer(GlanceModifier.width(BUTTON_GAP))
                        MainButton(context, scene, fit.button)
                    }
                }
            }
        }
    }

    private fun buttonsWidth(button: Dp, mic: Boolean, main: Boolean): Dp = (button + BUTTON_GAP) * listOf(mic, main).count { it }

    /** Mejor sin una cosa que con la frase cortada: primero cede el micrófono, después la frase. */
    private fun barFit(context: Context, session: WidgetSessionState, scene: EliseScene, room: Dp, tallest: Dp, fitsLabel: Boolean): BarFit {
        val name = context.getString(R.string.soundly_chat_title)
        val label = (if (scene.label != null) context.getString(R.string.soundly_chat_dj_caption) else name).takeIf { fitsLabel && !scene.isOff }
        fun sizeOf(text: String, mic: Boolean): Float? {
            val width = room - TEXT_GAP - buttonsWidth(tallest, mic, !scene.isOff)
            return BAR_SIZES.firstOrNull { context.homeTextFits(text, session.fonts, WidgetFontWeight.SemiBold, it, width) }
        }
        sizeOf(scene.shortLine, scene.canListen)?.let { return BarFit(label, scene.shortLine, it, scene.canListen, !scene.isOff, tallest) }
        // Lo que está pasando importa más que el micrófono y, si es largo, se recorta.
        if (scene.hasNews && room >= 150.dp) {
            return BarFit(label, scene.shortLine, sizeOf(scene.shortLine, mic = false) ?: BAR_SIZES.last(), showsMic = false, showsMain = true, button = tallest)
        }
        sizeOf(name, scene.canListen)?.let { return BarFit(null, name, it, scene.canListen, !scene.isOff, tallest) }
        val both = min(tallest, (room - BUTTON_GAP * 2) / 2)
        val fitsBoth = scene.canListen && !scene.isOff && both >= 34.dp
        return BarFit(null, null, 0f, showsMic = fitsBoth, showsMain = !scene.isOff, button = if (fitsBoth) both else tallest)
    }

    @Composable
    private fun Pillar(context: Context, scene: EliseScene, size: DpSize) {
        val inset = 12.dp
        val button = min(size.width - inset * 2, 48.dp)
        val buttons = listOf(scene.canListen, !scene.isOff).count { it }
        val free = size.height - inset - (button + 10.dp) * buttons
        val orb = min(size.width - inset * 2, free - inset)
        Sea(context, scene, size, corner = HomeWidgetCorner, orb = OrbSpot((size.width - orb) / 2, (free - orb) / 2 + inset / 4, orb)) {
            Column(
                modifier = GlanceModifier.fillMaxSize().padding(inset),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.Bottom,
            ) {
                if (scene.canListen) MicButton(context, button)
                if (!scene.isOff) {
                    Spacer(GlanceModifier.height(10.dp))
                    MainButton(context, scene, button)
                }
            }
        }
    }

    @Composable
    private fun Card(context: Context, session: WidgetSessionState, scene: EliseScene, size: DpSize) {
        val isNarrow = size.width < 220.dp
        val margin = if (isNarrow || size.height < 150.dp) 14.dp else 18.dp
        val inner = size.width - margin * 2
        val button = if (size.height < 150.dp) 40.dp else 44.dp
        // Estrecho no cabe el campo: el micrófono se queda en un botón.
        val showsField = !isNarrow && !scene.isOff
        val chips = if (scene.isOff) emptyList() else chipsFor(context, session, scene, inner, rows = ((size.height - 232.dp) / CHIP_STEP).toInt().coerceIn(0, 2))
        val bottom = if (scene.isOff) 0.dp else 10.dp + button + CHIP_STEP * chips.size + if (chips.isNotEmpty()) 4.dp else 0.dp
        val speech = speech(context, session, scene, inner, room = size.height - margin * 2 - bottom, margin, size)
        Sea(context, scene, size, corner = HomeWidgetCorner, orb = speech.orb) {
            Column(modifier = GlanceModifier.fillMaxSize().padding(margin)) {
                Column(
                    modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
                    verticalAlignment = if (speech.isBeside) Alignment.CenterVertically else Alignment.Bottom,
                ) {
                    if (speech.label != null) HomeText(context, speech.label, session.fonts, SoundlySky, LABEL_TEXT, speech.width, WidgetFontWeight.SemiBold)
                    if (speech.text != null) HomeText(context, speech.text, session.fonts, Color.White, speech.size, speech.width, WidgetFontWeight.Bold, maxLines = speech.lines)
                }
                if (scene.isOff) return@Column
                Spacer(GlanceModifier.height(10.dp))
                chips.forEach { row ->
                    ChipRow(context, session, row)
                    Spacer(GlanceModifier.height(8.dp))
                }
                if (chips.isNotEmpty()) Spacer(GlanceModifier.height(4.dp))
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (showsField) {
                        AskField(context, session, scene, inner - button - 10.dp, button)
                        Spacer(GlanceModifier.width(10.dp))
                    } else {
                        if (scene.canListen) MicButton(context, button)
                        Spacer(GlanceModifier.defaultWeight())
                    }
                    MainButton(context, scene, button)
                }
            }
        }
    }

    // ── Lo que dice y dónde va el círculo ────────────────────────────────────

    /** Dónde va el círculo; si [fades], se pierde hacia abajo para dejar leer lo que tiene encima. */
    private class OrbSpot(val x: Dp, val y: Dp, val side: Dp, val fades: Boolean = false)

    private class Speech(val text: String?, val label: String?, val size: Float, val lines: Int, val width: Dp, val orb: OrbSpot, val isBeside: Boolean)

    /** La frase y el círculo no se pisan: uno al lado del otro si la tarjeta es baja, y uno encima del otro si es alta. */
    private fun speech(context: Context, session: WidgetSessionState, scene: EliseScene, inner: Dp, room: Dp, margin: Dp, card: DpSize): Speech {
        if (inner >= 210.dp && room < 130.dp) {
            val orb = min(room + 8.dp, inner * 0.30f)
            val width = inner - orb - 10.dp
            val spot = OrbSpot(card.width - margin - orb + 4.dp, margin + (room - orb) / 2, orb)
            return said(context, session, scene, width, room, spot, isBeside = true)
        }
        // Sin sitio para los dos, habla el círculo.
        if (room < 74.dp) {
            val orb = room + 4.dp
            return Speech(null, null, 0f, 0, inner, OrbSpot((card.width - orb) / 2, margin - 4.dp, orb), isBeside = false)
        }
        val talk = said(context, session, scene, inner, room - (room * 0.42f).coerceIn(44.dp, 72.dp), OrbSpot(margin, margin, 0.dp), isBeside = false)
        val taken = context.homeTextHeight(session.fonts, WidgetFontWeight.Bold, talk.size, talk.lines) +
            if (talk.label != null) context.homeTextHeight(session.fonts, WidgetFontWeight.SemiBold, LABEL_TEXT) else 0.dp
        val free = room - taken
        val spot = if (card.width < 220.dp) {
            OrbSpot(margin - 4.dp, margin - 4.dp, min(free, inner * 0.72f))
        } else {
            val orb = min(free * 1.2f, card.width * 0.5f)
            OrbSpot(card.width - orb - 14.dp, 10.dp, orb, fades = orb > free)
        }
        return Speech(talk.text, talk.label, talk.size, talk.lines, inner, spot, isBeside = false)
    }

    /** Lo que dice, tan grande como quepa; si ni pequeño cabe entero, en dos palabras. */
    private fun said(context: Context, session: WidgetSessionState, scene: EliseScene, width: Dp, height: Dp, orb: OrbSpot, isBeside: Boolean): Speech {
        val labelHeight = context.homeTextHeight(session.fonts, WidgetFontWeight.SemiBold, LABEL_TEXT)
        fun fitting(text: String, label: String?, most: Int): Speech? {
            val left = height - if (label != null) labelHeight else 0.dp
            for (size in if (width > 400.dp) listOf(28f) + TALK_SIZES else TALK_SIZES) {
                val lines = context.homeTextLines(text, session.fonts, WidgetFontWeight.Bold, size, width)
                if (lines <= most && context.homeTextHeight(session.fonts, WidgetFontWeight.Bold, size, lines) <= left) return Speech(text, label, size, lines, width, orb, isBeside)
            }
            return null
        }
        val caption = scene.label?.let { context.getString(R.string.soundly_chat_dj_caption) }
        return fitting(scene.line, scene.label, most = 4)
            ?: fitting(scene.shortLine, caption, most = 1)
            ?: fitting(scene.shortLine, caption, most = 2)
            ?: fitting(scene.shortLine, null, most = 2)
            ?: Speech(scene.shortLine, null, TALK_SIZES.last(), 1, width, orb, isBeside)
    }

    // ── Piezas ───────────────────────────────────────────────────────────────

    private val EliseScene.canListen: Boolean get() = hasVoice && !isOff

    /** El fondo azul con su círculo, ya dibujado, y encima lo demás. Tocarlo abre el chat. */
    @Composable
    private fun Sea(context: Context, scene: EliseScene, size: DpSize, corner: Dp, orb: OrbSpot, content: @Composable () -> Unit) {
        val open = if (scene.isOff) WidgetDestination.EliseSettings else WidgetDestination.Elise()
        Box(
            modifier = GlanceModifier
                .size(size.width, size.height)
                .appWidgetBackground()
                .cornerRadius(corner)
                .clickable(WidgetLaunchRequests.action(context, open)),
        ) {
            Image(
                provider = ImageProvider(backdrop(context, size, corner, orb, scene.mood)),
                contentDescription = scene.line,
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            content()
        }
    }

    private fun backdrop(context: Context, size: DpSize, corner: Dp, orb: OrbSpot, mood: OrbMood): Bitmap = EliseArt.backdrop(
        width = size.width.value,
        height = size.height.value,
        corner = corner.value,
        orb = Rect(Offset(orb.x.value, orb.y.value), Size(orb.side.value, orb.side.value)),
        fades = orb.fades,
        mood = mood,
        scale = backdropScale(context, size, MAX_BACKDROP_PX),
    )

    /** Lo principal: que empiece a poner música o, si ya la pone, que pase a la siguiente. */
    @Composable
    private fun MainButton(context: Context, scene: EliseScene, size: Dp) {
        val (icon, label, action) = when {
            scene.isDirecting -> Triple(R.drawable.ic_player_next, R.string.cd_next, actionRunCallback<NextAction>())
            else -> Triple(R.drawable.ic_player_play, R.string.soundly_chat_suggest_direct, actionRunCallback<EliseDirectAction>())
        }
        val iconSize = size * if (scene.isDirecting) 0.46f else 0.56f
        PlayerIconButton(
            icon = icon,
            description = context.getString(label),
            tint = Color.Black.copy(alpha = if (scene.isBusy) 0.35f else 1f),
            onClick = if (scene.isBusy) WidgetLaunchRequests.action(context, WidgetDestination.Elise()) else action,
            width = size,
            height = size,
            iconSize = iconSize,
            fill = Color.White,
        )
    }

    @Composable
    private fun MicButton(context: Context, size: Dp) = PlayerIconButton(
        icon = R.drawable.ic_widget_mic,
        description = context.getString(R.string.elise_widget_talk),
        tint = Color.White,
        onClick = WidgetLaunchRequests.action(context, WidgetDestination.Elise(listens = true)),
        width = size,
        height = size,
        iconSize = size * 0.48f,
        fill = Glass,
    )

    /** El campo del chat: escribir en un widget no se puede, así que abre el de verdad; el micrófono, ya escuchando. */
    @Composable
    private fun AskField(context: Context, session: WidgetSessionState, scene: EliseScene, width: Dp, height: Dp) {
        val hint = context.getString(R.string.soundly_chat_hint)
        val mic = if (scene.canListen) height else 0.dp
        Row(
            modifier = GlanceModifier
                .size(width, height)
                .cornerRadius(height / 2)
                .background(ColorProvider(Glass))
                .clickable(WidgetLaunchRequests.action(context, WidgetDestination.Elise())),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = GlanceModifier.defaultWeight().padding(start = 16.dp), contentAlignment = Alignment.CenterStart) {
                HomeText(context, hint, session.fonts, Color.White.copy(alpha = 0.78f), 15f, width - mic - 20.dp)
            }
            if (scene.canListen) {
                Box(
                    modifier = GlanceModifier
                        .size(height)
                        .cornerRadius(height / 2)
                        .clickable(WidgetLaunchRequests.action(context, WidgetDestination.Elise(listens = true))),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_mic),
                        contentDescription = context.getString(R.string.elise_widget_talk),
                        modifier = GlanceModifier.size(21.dp),
                        colorFilter = ColorFilter.tint(ColorProvider(Color.White)),
                    )
                }
            }
        }
    }

    // ── Sugerencias ──────────────────────────────────────────────────────────

    private class Chip(val text: String, val action: Action, val width: Dp)

    @Composable
    private fun ChipRow(context: Context, session: WidgetSessionState, chips: List<Chip>) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            chips.forEachIndexed { index, chip ->
                if (index > 0) Spacer(GlanceModifier.width(8.dp))
                Box(
                    modifier = GlanceModifier
                        .size(chip.width, CHIP_HEIGHT)
                        .cornerRadius(CHIP_HEIGHT / 2)
                        .background(ColorProvider(Glass))
                        .clickable(chip.action),
                    contentAlignment = Alignment.Center,
                ) {
                    HomeText(context, chip.text, session.fonts, Color.White, CHIP_TEXT, chip.width - 20.dp, WidgetFontWeight.SemiBold)
                }
            }
        }
    }

    /** Las que quepan enteras, repartidas en [rows] filas. */
    private fun chipsFor(context: Context, session: WidgetSessionState, scene: EliseScene, width: Dp, rows: Int): List<List<Chip>> {
        val options = if (scene.isDirecting) {
            listOf(
                R.string.soundly_chat_dj_other_theme to actionRunCallback<EliseNextThemeAction>(),
                R.string.soundly_chat_dj_end to actionRunCallback<EliseEndAction>(),
            )
        } else {
            SUGGESTIONS.map { it to actionRunCallback<EliseAskAction>(actionParametersOf(EliseAskAction.KEY_REQUEST to context.getString(it))) }
        }
        val waiting = options.mapTo(ArrayList()) { (text, action) ->
            val label = context.getString(text)
            Chip(label, action, width = CHIP_EDGE * 2 + context.homeTextWidth(label, session.fonts, WidgetFontWeight.SemiBold, CHIP_TEXT))
        }
        return List(rows) {
            val row = ArrayList<Chip>()
            var left = width
            val fitting = waiting.iterator()
            while (fitting.hasNext()) {
                val chip = fitting.next()
                if (chip.width > left) continue
                row += chip
                left -= chip.width + 8.dp
                fitting.remove()
            }
            row
        }.filter { it.isNotEmpty() }
    }

    companion object {
        internal val moment = MutableStateFlow(EliseMoment.IDLE)

        /** Blanco muy tenue sobre el azul, como los campos del chat sobre su hoja. */
        private val Glass = Color.White.copy(alpha = 0.16f)
        private val TEXT_GAP = 12.dp
        private val BUTTON_GAP = 8.dp
        private const val LABEL_TEXT = 13f
        private val BAR_SIZES = listOf(16f, 15f, 14f, 13f)
        private val CHIP_HEIGHT = 34.dp
        private val CHIP_STEP = 42.dp
        private val CHIP_EDGE = 14.dp
        private const val CHIP_TEXT = 13f
        private const val MAX_BACKDROP_PX = 900
        private val TALK_SIZES = listOf(24f, 22f, 20f, 18f, 16f, 14f)
        private val SUGGESTIONS = listOf(
            R.string.soundly_chat_suggest_surprise,
            R.string.soundly_chat_suggest_taste,
            R.string.soundly_chat_suggest_workout,
            R.string.soundly_chat_suggest_calmer,
        )

        internal fun sceneOf(context: Context, state: DirectorState, now: EliseMoment, isOn: Boolean, hasVoice: Boolean): EliseScene {
            val section = (state.current ?: state.sections.firstOrNull())?.takeIf { state.isActive }
            val isLooking = state.isLooking || now == EliseMoment.SEARCHING
            val line = when {
                !isOn -> context.getString(R.string.elise_widget_off)
                isLooking -> context.getString(if (section == null) R.string.soundly_chat_dj_looking_first else R.string.soundly_chat_dj_looking)
                section != null -> section.intro.resolve(context)
                now == EliseMoment.FAILED -> context.getString(R.string.elise_widget_failed)
                else -> context.getString(R.string.soundly_chat_dj_card_greeting)
            }
            val short = when {
                !isOn -> context.getString(R.string.elise_widget_off_short)
                isLooking -> context.getString(R.string.elise_widget_looking)
                section != null -> section.title.resolve(context)
                now == EliseMoment.FAILED -> context.getString(R.string.elise_widget_failed_short)
                else -> context.getString(R.string.soundly_chat_hint)
            }
            return EliseScene(
                mood = if (isLooking && isOn) OrbMood.THINKING else OrbMood.REST,
                label = section?.takeIf { isOn && !isLooking }?.title?.resolve(context),
                line = line,
                shortLine = short,
                hasNews = isOn && (section != null || isLooking || now == EliseMoment.FAILED),
                isDirecting = section != null,
                isBusy = isLooking,
                isOff = !isOn,
                hasVoice = hasVoice,
            )
        }

        /** Sin ninguno puesto no cuesta nada. */
        suspend fun refresh(context: Context) {
            runCatching { EliseWidget().updateAll(context) }
        }
    }
}

@UnstableApi
class EliseWidgetReceiver : BaseSoundlyCatalogWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = EliseWidget()
}

/** Android da un minuto a lo que se hace desde un widget. */
private const val SEARCH_LIMIT_MS = 45_000L
private const val FAILURE_SHOWN_MS = 12_000L

// ── Lo que se puede tocar ────────────────────────────────────────────────────

@UnstableApi
private fun entryPoint(context: Context) = EntryPointAccessors.fromApplication(context, EliseWidgetEntryPoint::class.java)

private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Mientras busca se ve pensando, y si no encuentra nada lo dice un rato. */
@UnstableApi
private suspend fun search(context: Context, find: suspend () -> Boolean) {
    EliseWidget.moment.value = EliseMoment.SEARCHING
    EliseWidget.refresh(context)
    var isFound = false
    try {
        isFound = withTimeoutOrNull(SEARCH_LIMIT_MS) { find() } == true
    } finally {
        EliseWidget.moment.value = if (isFound) EliseMoment.IDLE else EliseMoment.FAILED
    }
    EliseWidget.refresh(context)
    if (isFound) return
    scope.launch {
        delay(FAILURE_SHOWN_MS)
        if (EliseWidget.moment.compareAndSet(EliseMoment.FAILED, EliseMoment.IDLE)) EliseWidget.refresh(context)
    }
}

@UnstableApi
class EliseDirectAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        search(context) { entryPoint(context).director().start(cutsCurrent = true) != null }
}

@UnstableApi
class EliseAskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val request = parameters[KEY_REQUEST] ?: return
        search(context) { entryPoint(context).outsideRequests().play(SpokenRequest(request)) != null }
    }

    companion object {
        val KEY_REQUEST = ActionParameters.Key<String>("elise_request")
    }
}

@UnstableApi
class EliseNextThemeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        entryPoint(context).director().changeTheme()
        EliseWidget.refresh(context)
    }
}

@UnstableApi
class EliseEndAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        entryPoint(context).director().stop()
        EliseWidget.refresh(context)
    }
}
