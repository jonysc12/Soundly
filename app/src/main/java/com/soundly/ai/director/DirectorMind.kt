package com.soundly.ai.director

import androidx.compose.runtime.Immutable
import com.soundly.ai.GeminiNanoProvider
import com.soundly.ai.ModelRequest
import com.soundly.ai.ModelTurn
import com.soundly.ai.NaturalLanguageQueryDetector
import com.soundly.ai.SoundlyAiJsonParser
import com.soundly.ai.TasteAffinity
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject

/** Cómo llama y cómo presenta Soundly una sección, con sus propias palabras. */
@Immutable
data class SectionWords(val title: String, val intro: String?)

/** Lo que Soundly tiene pensado poner: todavía hay que ver si reúne canciones. */
internal data class PlannedSection(
    val theme: DirectorTheme,
    val words: SectionWords? = null,
    /** Quienes podría nombrar la presentación; si alguno no acaba sonando, ya no sirve. */
    val voices: List<String> = emptyList(),
) {
    /** Las palabras que siguen siendo verdad con las canciones que se encontraron, de [artists]. */
    fun wordsFor(artists: List<String>): SectionWords? {
        val intro = words?.intro?.let(NaturalLanguageQueryDetector::normalize) ?: return words
        val sounding = artists.flatMapTo(HashSet(), TasteAffinity::keysOf)
        val namesSomeoneElse = voices.map(NaturalLanguageQueryDetector::normalize).any { it in intro && it !in sounding }
        return if (namesSomeoneElse) words.copy(intro = null) else words
    }
}

/** Un tema del que ya se sabe que hay con qué, y lo que se puede decir de él sin inventar. */
internal class DirectorOption(val theme: DirectorTheme, val fact: String, val voices: List<String> = emptyList()) {
    override fun toString() = if (voices.isEmpty()) fact else fact + voices.joinToString(", ", " (", ")")
}

/** Lo que Soundly tiene en cuenta al decidir por dónde sigue. No sale del teléfono. */
internal data class DirectorScene(
    val now: LocalDateTime,
    val options: List<DirectorOption>,
    val spanish: Boolean = true,
    val loved: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val avoided: List<String> = emptyList(),
    /** Los títulos de las secciones que ya sonaron, en orden. */
    val played: List<String> = emptyList(),
    val liked: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
    /** Lo que se le pidió para lo próximo. */
    val wish: String? = null,
    /** Sin conexión solo puede elegir de las opciones: lo que se le ocurra no se podría buscar. */
    val canInvent: Boolean = true,
)

/** Decide con el modelo del teléfono de qué van las próximas secciones y qué decir al presentarlas. */
internal class DirectorMind @Inject constructor(private val model: GeminiNanoProvider) {

    /** Vacía si el modelo no puede: entonces elige [DirectorPlanner]. Con [isUrgent] hay alguien esperando. */
    suspend fun plan(scene: DirectorScene, count: Int, isUrgent: Boolean): List<PlannedSection> {
        val answer = model.think(
            ModelRequest(
                instructions = instructions(scene.spanish),
                turns = listOf(ModelTurn(isUser = true, describe(scene, count))),
                maxOutputTokens = TOKENS_PER_SECTION * count,
                temperature = 0.8f,
                timeoutMs = if (isUrgent) URGENT_MS else UNHURRIED_MS,
                thinksFirst = !isUrgent,
                canWait = !isUrgent,
            ),
        ) ?: return emptyList()
        return read(answer.text, scene).take(count)
    }

    companion object {
        private const val TOKENS_PER_SECTION = 120
        private const val URGENT_MS = 7_000L
        private const val UNHURRIED_MS = 40_000L
        private const val MIN_ARTISTS = 3
        private const val MAX_ARTISTS = 6

        /** Lo que cabe en tres líneas sobre la carátula. */
        private const val MAX_INTRO = 110
        private const val MAX_TITLE = 30

        fun instructions(spanish: Boolean): String = """
            You are Elise, a radio DJ with taste, directing music for one listener inside the music app Soundly. Music goes in sections of 5 songs.
            Decide what comes next so the whole thing flows: mix what they love with something new, read the hour and the day, build on what they liked and change course when they skip.
            For each section use an option by its number, or your own idea with 5 real artists that belong together.
            Never repeat a section already played. Songs only: no noise, rain or background sounds.
            title: 2 to 4 short words, no quotes. intro: what you say on air, one short sentence, under 15 words, warm and natural, a different opening each time.
            Write title and intro in ${if (spanish) "Spanish, with feminine forms for yourself" else "English"}. In the intro say only what the option says or why you chose it: no facts about artists, no dates of your own.
            Answer with JSON only.
        """.trimIndent()

        fun describe(scene: DirectorScene, count: Int): String = buildString {
            fun line(label: String, items: List<String>) {
                if (items.isNotEmpty()) appendLine("$label: ${items.joinToString(", ")}")
            }
            val day = scene.now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            appendLine("Now: $day, ${"%02d:%02d".format(Locale.ROOT, scene.now.hour, scene.now.minute)}")
            line("They love", scene.loved)
            line("Genres they like", scene.genres)
            line("Never play", scene.avoided)
            line("Already played", scene.played)
            line("They just liked", scene.liked)
            line("They just skipped", scene.skipped)
            scene.wish?.let { appendLine("They asked for: ${it.take(160)}. The next section must be about that.") }
            if (scene.options.isNotEmpty()) {
                appendLine("Options:")
                scene.options.forEachIndexed { index, option -> appendLine("${index + 1}. $option") }
            }
            appendLine(if (count == 1) "Decide the next section." else "Decide the next $count sections, in order.")
            val byNumber = """{"option":1,"title":"...","intro":"..."}"""
            val byIdea = """{"artists":["...","..."],"title":"...","intro":"..."}"""
            append("""{"sections":[${listOfNotNull(byNumber.takeIf { scene.options.isNotEmpty() }, byIdea.takeIf { scene.canInvent }).joinToString(" or ")}]}""")
        }

        /** Lo que se puede aprovechar de [raw]: nada repetido, nada que no quiera oír y nada que no exista. */
        fun read(raw: String, scene: DirectorScene): List<PlannedSection> {
            val root = SoundlyAiJsonParser.readObject(raw) ?: return emptyList()
            val sections = root["sections"] as? List<*> ?: listOf(root)
            val avoided = scene.avoided.mapTo(HashSet(), NaturalLanguageQueryDetector::normalize)
            fun isAvoided(text: String) = NaturalLanguageQueryDetector.normalize(text).let { norm -> avoided.any { it.isNotEmpty() && it in norm } }
            val played = scene.played.mapTo(HashSet(), NaturalLanguageQueryDetector::normalize)

            return sections.filterIsInstance<Map<*, *>>().mapNotNull { section ->
                val title = (section["title"] as? String)?.clean()?.takeIf { it.length in 3..MAX_TITLE && !isAvoided(it) }
                val option = when (val number = section["option"]) {
                    is Number -> number.toInt()
                    is String -> number.trim().toIntOrNull()
                    else -> null
                }?.let { scene.options.getOrNull(it - 1) }
                val artists = (section["artists"] as? List<*>).orEmpty().filterIsInstance<String>().map(String::trim)
                    .filter { it.length in 2..40 && !isAvoided(it) }.distinctBy(NaturalLanguageQueryDetector::normalize).take(MAX_ARTISTS)
                val theme = when {
                    option != null -> option.theme
                    !scene.canInvent || title == null || artists.size < MIN_ARTISTS || NaturalLanguageQueryDetector.normalize(title) in played -> return@mapNotNull null
                    else -> DirectorTheme.Idea(title, artists)
                }
                val known = option?.fact.orEmpty() + scene.wish.orEmpty()
                val intro = (section["intro"] as? String)?.clean()?.let(::whatFits)?.takeIf { !isAvoided(it) && saysOnlyWhatIsKnown(it, known) }
                PlannedSection(theme, title?.let { SectionWords(it, intro) }, option?.voices ?: artists)
            }.distinctBy { it.theme }
        }

        /** Los años son lo que más se inventa: solo valen los que se le dijeron. "Los 90" no afirma nada de nadie. */
        private fun saysOnlyWhatIsKnown(intro: String, known: String): Boolean =
            Regex("""\b(?:19|20)\d{2}\b""").findAll(intro).all { it.value in known }

        /** Las frases enteras que caben: cortada a la mitad se notaría más que callarse. */
        private fun whatFits(intro: String): String? {
            val ends = Regex("""[.!?…]+(?=\s|$)""").findAll(intro).map { it.range.last + 1 } + intro.length
            return ends.filter { it <= MAX_INTRO }.maxOrNull()?.let(intro::take)?.takeIf { it.length >= 8 }
        }

        private fun String.clean() = replace(Regex("""\s+"""), " ").trim(' ', '"', '«', '»').takeIf { text -> text.none { it in "{}[]<>_" } }.orEmpty()
    }
}
