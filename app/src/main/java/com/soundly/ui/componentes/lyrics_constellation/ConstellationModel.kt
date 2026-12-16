// Constellation star-chart model & Soundly adapter, ported from AETHER's Constellations &
// WordTiming.units and extended with held-note detection, translations, and per-track seeding.
package com.soundly.ui.componentes.lyrics_constellation

import androidx.compose.ui.geometry.Offset
import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.ui.componentes.lyrics_line.LineComposition
import com.soundly.ui.componentes.lyrics_line.LineInputLine
import com.soundly.ui.componentes.lyrics_line.LineWordTiming
import com.soundly.ui.componentes.lyrics_line.SoundlyLineScriptAdapter
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Writing systems written without spaces between words (Chinese, Japanese, Thai). */
internal object ConstellationScripts {
    fun unspaced(c: Char): Boolean =
        c in '\u3400'..'\u9FFF' ||
            c in '\u3040'..'\u30FF' ||
            c in '\u3000'..'\u303F' ||
            c in '\uFF00'..'\uFFEF' ||
            c in '\uF900'..'\uFAFF' ||
            c in '\u0E00'..'\u0E7F'

    fun isPunctuation(c: Char): Boolean = when (Character.getType(c).toByte()) {
        Character.OTHER_PUNCTUATION,
        Character.START_PUNCTUATION,
        Character.END_PUNCTUATION,
        Character.INITIAL_QUOTE_PUNCTUATION,
        Character.FINAL_QUOTE_PUNCTUATION,
        Character.DASH_PUNCTUATION,
        Character.CONNECTOR_PUNCTUATION,
        -> true
        else -> false
    }

    /** Splits an unspaced script token into individual characters (attaching trailing marks/punctuation). */
    fun splitUnspacedUnits(word: String): List<Pair<String, Int>> {
        val out = ArrayList<Pair<String, Int>>()
        var i = 0
        while (i < word.length) {
            val from = i
            val c = word[i]
            if (unspaced(c) && !isPunctuation(c)) {
                i++
                while (
                    i < word.length && (
                        Character.isLowSurrogate(word[i]) ||
                            Character.getType(word[i]) == Character.NON_SPACING_MARK.toInt() ||
                            isPunctuation(word[i])
                        )
                ) {
                    i++
                }
            } else {
                while (i < word.length && !(unspaced(word[i]) && !isPunctuation(word[i]))) {
                    i++
                }
            }
            val piece = word.substring(from, i)
            if (out.isNotEmpty() && piece.all(::isPunctuation)) {
                val (prev, at) = out.removeAt(out.lastIndex)
                out += (prev + piece) to at
            } else {
                out += piece to from
            }
        }
        return out
    }
}

/** A single sung word (or CJK/Thai character) placed as a star in the sky. */
internal data class ConstellationStar(
    val at: Offset,
    val word: String,
    val startMs: Long,
    val endMs: Long,
    val reading: String,
    val isHeld: Boolean,
    val ordinal: Int,
)

/** One lyric line laid out as a star constellation in sky coordinates. */
internal data class ConstellationFigure(
    val index: Int,
    val centre: Offset,
    val stars: List<ConstellationStar>,
    val startMs: Long,
    val endMs: Long,
    val translation: String?,
)

/** Prepared constellation input before projection into a viewport's pixel dimensions. */
internal data class ConstellationInput(
    val lines: List<LineInputLine>,
    val translations: List<String?>,
    val isInstrumental: Boolean,
    val durationMs: Long,
)

/** Choreography state linking the break Orrery to the adjacent sky constellations at playback [atMs]. */
internal data class ConstellationInterludeState(
    val inInterlude: Boolean,
    /** Constellation index anchoring the Orrery in sky space (`-1` when instrumental or empty). */
    val anchorFigureIndex: Int,
)

internal object SoundlyConstellationAdapter {

    /** Duration (ms) above which a sung word earns a subtle harmonic shimmer on its star. */
    const val HELD_WORD_MIN_MS = 680L

    /** Instrumental gap duration (ms) that invites the Harmonic Celestial Orrery to appear. */
    const val INTERLUDE_MIN_MS = 3_600L

    /** Leading intro duration (ms) before the first lyric required to show the intro Orrery. */
    const val INTERLUDE_INTRO_MIN_MS = 2_200L

    /** Delay after a verse finishes before the connecting comet leaves its last star toward the Orrery. */
    const val INTERLUDE_ENTRY_DELAY_MS = 160L

    /** Offset after verse end when the arriving comet ignites and unfurls the break Orrery. */
    const val INTERLUDE_ORRERY_START_OFFSET_MS = 620L

    /** Lead time before the next verse begins when the Orrery condenses into the launching star. */
    const val INTERLUDE_ORRERY_END_LEAD_MS = 200L

    fun hasIntroInterlude(figures: List<ConstellationFigure>): Boolean =
        figures.isNotEmpty() && figures[0].startMs >= INTERLUDE_INTRO_MIN_MS

    fun hasMidInterludeAfter(figures: List<ConstellationFigure>, index: Int): Boolean =
        index in 0 until figures.lastIndex &&
            (figures[index + 1].startMs - figures[index].endMs) >= INTERLUDE_MIN_MS

    /**
     * Resolves whether the Harmonic Orrery is active at [atMs] and which constellation centers it so
     * the break animation emerges from the finished verse and hands off into the next one.
     */
    fun interludeState(
        figures: List<ConstellationFigure>,
        isInstrumental: Boolean,
        atMs: Long,
    ): ConstellationInterludeState {
        if (isInstrumental || figures.isEmpty()) {
            return ConstellationInterludeState(inInterlude = true, anchorFigureIndex = -1)
        }
        val current = figures.indexOfLast { it.startMs <= atMs }
        if (current < 0) {
            val active = hasIntroInterlude(figures) && atMs < figures[0].startMs - INTERLUDE_ORRERY_END_LEAD_MS
            return ConstellationInterludeState(inInterlude = active, anchorFigureIndex = 0)
        }
        val curFig = figures[current]
        if (hasMidInterludeAfter(figures, current) && atMs >= curFig.endMs) {
            val nextFig = figures[current + 1]
            val active = atMs > curFig.endMs + INTERLUDE_ORRERY_START_OFFSET_MS &&
                atMs < nextFig.startMs - INTERLUDE_ORRERY_END_LEAD_MS
            return ConstellationInterludeState(inInterlude = active, anchorFigureIndex = current)
        }
        // While transitioning into `curFig` from an earlier interlude, keep the receding Orrery
        // anchored at that previous center so its collapse flows into the outgoing comet.
        val anchor = when {
            current > 0 && hasMidInterludeAfter(figures, current - 1) -> current - 1
            current == 0 && hasIntroInterlude(figures) -> 0
            else -> current
        }
        return ConstellationInterludeState(inInterlude = false, anchorFigureIndex = anchor)
    }

    fun canRender(lyrics: LyricsUiState, lines: List<StructuredLyricLine>): Boolean =
        SoundlyLineScriptAdapter.canRender(lyrics, lines)

    fun isInstrumental(lyrics: LyricsUiState): Boolean =
        SoundlyLineScriptAdapter.isInstrumental(lyrics)

    /**
     * Converts Soundly's [LyricsUiState] and [StructuredLyricLine]s (plus optional translations)
     * into timed [LineInputLine]s ready for [chartConstellations].
     *
     * Unlike AETHER (which fell back to a plain scrolling page for unsynced lyrics and a static
     * notice for instrumentals), Soundly paces plain lyrics across [durationMs] and turns
     * instrumentals into a living Celestial Orrery so the style works universally on every song.
     */
    fun buildInput(
        lyrics: LyricsUiState,
        lines: List<StructuredLyricLine>,
        translatedLines: List<StructuredLyricLine>? = null,
        durationMs: Long = 0L,
        allowTranslations: Boolean = true,
    ): ConstellationInput {
        val safeDuration = durationMs.coerceAtLeast(
            (lines.maxOfOrNull { maxOf(it.startMs, it.endMs) } ?: 0L) + 4_000L
        )
        if (isInstrumental(lyrics)) {
            return ConstellationInput(
                lines = emptyList(),
                translations = emptyList(),
                isInstrumental = true,
                durationMs = safeDuration.coerceAtLeast(30_000L),
            )
        }

        val hasTimed = lines.isNotEmpty() &&
            lyrics.timingMode != LyricsTimingMode.NONE &&
            lines.any { it.startMs > 0L || it.endMs > 0L || it.words.isNotEmpty() }

        if (hasTimed) {
            val outLines = ArrayList<LineInputLine>(lines.size)
            val outTranslations = ArrayList<String?>(lines.size)
            lines.forEachIndexed { idx, line ->
                val text = line.text.trim()
                if (text.isEmpty() || text.startsWith("♪") && text.endsWith("♪")) return@forEachIndexed
                val useProviderWords = lyrics.timingMode == LyricsTimingMode.WORD && line.words.isNotEmpty()
                val groupedWords = if (useProviderWords) {
                    SoundlyLineScriptAdapter.groupTimedWords(line.words)
                } else {
                    emptyList()
                }
                val finalText = if (groupedWords.isNotEmpty()) {
                    groupedWords.joinToString(" ") { it.text }.trim()
                } else {
                    text
                }
                val expectedWords = LineWordTiming.words(finalText)
                val matchedWords = if (groupedWords.size == expectedWords.size) groupedWords else emptyList()
                val explicitEnd = when {
                    matchedWords.isNotEmpty() -> maxOf(line.endMs, matchedWords.last().endMs ?: 0L)
                    else -> line.endMs
                }.takeIf { it > line.startMs }
                outLines += LineInputLine(
                    startMs = line.startMs.coerceAtLeast(0L),
                    text = finalText,
                    endMs = explicitEnd,
                    words = matchedWords,
                )
                val sub = if (allowTranslations) {
                    translatedLines?.getOrNull(idx)?.text?.trim()?.takeIf { it.isNotEmpty() && it != finalText }
                        ?: line.translation?.trim()?.takeIf { it.isNotEmpty() && it != finalText }
                } else {
                    null
                }
                outTranslations += sub
            }
            if (outLines.isNotEmpty()) {
                return ConstellationInput(
                    lines = outLines,
                    translations = outTranslations,
                    isInstrumental = false,
                    durationMs = safeDuration,
                )
            }
        }

        // Plain / unsynced lyrics: pace smoothly across the track duration (same algorithm as AETHER's plain pacing).
        val plainSource = when {
            lines.isNotEmpty() -> lines.map { it.text.trim() }.filter { it.isNotEmpty() }
            !lyrics.plainText.isNullOrBlank() -> lyrics.plainText.lines().map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
        val paced = SoundlyLineScriptAdapter.pacePlain(plainSource, safeDuration.coerceAtLeast(20_000L)).orEmpty()
            .filter { it.text.isNotBlank() }
        val subs = if (allowTranslations && translatedLines != null && translatedLines.size == paced.size) {
            translatedLines.map { it.text.trim().takeIf { t -> t.isNotEmpty() } }
        } else {
            List(paced.size) { null }
        }
        return ConstellationInput(
            lines = paced,
            translations = subs,
            isInstrumental = paced.isEmpty(),
            durationMs = safeDuration,
        )
    }

    /** A timed star unit (word, or character for CJK/Thai unspaced scripts). */
    internal data class TimedUnit(val text: String, val startMs: Long, val endMs: Long)

    /** Splits a [LineInputLine] into timed units matching AETHER's `WordTiming.units`. */
    fun units(line: LineInputLine, nextStartMs: Long?): List<TimedUnit> {
        val words = LineWordTiming.words(line.text)
        if (words.isEmpty()) return emptyList()
        val starts = LineWordTiming.starts(line, nextStartMs)
        val lineEnd = LineWordTiming.end(line, nextStartMs)
        val hasProviderWords = !LineWordTiming.isEstimated(line)
        val out = ArrayList<TimedUnit>(words.size)
        words.forEachIndexed { i, word ->
            val start = starts[i]
            val explicitWordEnd = if (hasProviderWords) line.words.getOrNull(i)?.endMs else null
            val nextUnitStart = starts.getOrNull(i + 1) ?: lineEnd
            val wordEnd = (explicitWordEnd?.takeIf { it > start } ?: nextUnitStart).coerceAtLeast(start + 120L)
            if (word.none(ConstellationScripts::unspaced)) {
                out += TimedUnit(word, start, wordEnd)
            } else {
                val pieces = ConstellationScripts.splitUnspacedUnits(word)
                val span = (wordEnd - start).coerceAtLeast(pieces.size * 90L)
                pieces.forEachIndexed { j, (piece, _) ->
                    val pieceStart = start + span * j / pieces.size
                    val pieceEnd = start + span * (j + 1) / pieces.size
                    out += TimedUnit(piece, pieceStart, pieceEnd.coerceAtLeast(pieceStart + 80L))
                }
            }
        }
        return out
    }

    /**
     * Charts the song's sky deterministically: each line becomes a constellation placed along a
     * gently meandering celestial path, each word a star rising and falling left-to-right.
     *
     * Same [trackKey] + viewport dimensions always produces the exact same star chart.
     */
    fun chartConstellations(
        input: ConstellationInput,
        trackKey: String,
        width: Float,
        height: Float,
        compact: Boolean = false,
    ): List<ConstellationFigure> {
        if (input.isInstrumental || input.lines.isEmpty() || width <= 1f || height <= 1f) {
            return emptyList()
        }
        val baseSeed = LineComposition.seedOf(trackKey.ifBlank { "soundly-constellation" })
        val figures = ArrayList<ConstellationFigure>(input.lines.size)
        var centre = Offset.Zero
        var heading = 0f
        var placedCount = 0

        // Slightly tighter spread & vertical amplitude in compact cards/previews so nothing clips.
        val spreadCap = if (compact) width * 0.72f else width * 0.76f
        val perWordSpread = if (compact) width * 0.145f else width * 0.155f
        val verticalBound = if (compact) height * 0.135f else height * 0.17f
        val verticalStep = if (compact) height * 0.13f else height * 0.16f
        val hopDistance = width * (if (compact) 0.90f else 0.96f)

        input.lines.forEachIndexed { i, line ->
            if (line.text.isBlank()) return@forEachIndexed
            val nextStart = input.lines.drop(i + 1).firstOrNull { it.text.isNotBlank() }?.startMs
            val units = units(line, nextStart)
            if (units.isEmpty()) return@forEachIndexed
            val endMs = LineWordTiming.end(line, nextStart).coerceAtLeast(units.last().endMs)
            val rnd = Random(baseSeed xor (i.toLong() * 7919L + 17L))

            if (placedCount > 0) {
                heading = (heading + (rnd.nextFloat() - 0.5f) * 2.1f).coerceIn(-1.25f, 1.25f)
                centre += Offset(cos(heading), sin(heading) * 0.85f) * hopDistance
            }

            val k = units.size
            val spread = min(spreadCap, k * perWordSpread)
            var y = 0f
            val stars = units.mapIndexed { j, unit ->
                val x = if (k == 1) {
                    0f
                } else {
                    -spread / 2f + spread * j / (k - 1) + (rnd.nextFloat() - 0.5f) * width * 0.045f
                }
                y = (y + (rnd.nextFloat() - 0.5f) * verticalStep).coerceIn(-verticalBound, verticalBound)
                val duration = (unit.endMs - unit.startMs).coerceAtLeast(0L)
                ConstellationStar(
                    at = centre + Offset(x, y),
                    word = unit.text,
                    startMs = unit.startMs,
                    endMs = unit.endMs,
                    reading = unit.text,
                    isHeld = duration >= HELD_WORD_MIN_MS,
                    ordinal = j,
                )
            }
            figures += ConstellationFigure(
                index = placedCount,
                centre = centre,
                stars = stars,
                startMs = line.startMs,
                endMs = endMs,
                translation = input.translations.getOrNull(i),
            )
            placedCount++
        }
        return figures
    }
}
