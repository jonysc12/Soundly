// Ported from AETHER (app.aether.core.lyrics.WordTiming & LyricsFormatter, originally PODIUM GPL-3.0)
// with adapter for Soundly's LyricsUiState / StructuredLyricLine.
package com.soundly.ui.componentes.lyrics_line

import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedWord
import kotlin.math.max
import kotlin.math.roundToLong

/** A word of a line supplied to [LineScript], matching AETHER's `LyricsWord`. */
internal data class LineInputWord(
    val startMs: Long,
    val text: String,
    val endMs: Long? = null,
)

/** One line supplied to [LineScript], matching AETHER's `LyricsLine`. */
internal data class LineInputLine(
    val startMs: Long,
    val text: String,
    val endMs: Long? = null,
    val words: List<LineInputWord> = emptyList(),
)

/**
 * Exact port of AETHER's `WordTiming`: paces words inside a line by provider word timestamps when
 * available, or by syllable weights capped at [MAX_MS_PER_SYLLABLE] so long breaks naturally become
 * instrumental line-art passages.
 */
internal object LineWordTiming {

    /** Singing rarely spends longer on a syllable; beyond this the line just waits fully shown. */
    const val MAX_MS_PER_SYLLABLE = 380L

    /** Even a single-word phrase gets a readable calligraphic draw window when space allows. */
    private const val MIN_PHRASE_MS = 580L

    /** Without an end time, the words are all in by this share of the gap to the next line. */
    private const val SHARE_OF_GAP = 0.78

    /** A line with nothing after it gets this much per syllable. */
    private const val LAST_LINE_MS_PER_SYLLABLE = 320L

    /** The words of [line] as the screen shows them (split on spaces). */
    fun words(line: LineInputLine): List<String> = words(line.text)

    fun words(text: String): List<String> = text.trim().split(SPACE_RUN).filter { it.isNotEmpty() }

    /** Whether [line]'s word times are estimated rather than the provider's. */
    fun isEstimated(line: LineInputLine): Boolean = line.words.size != words(line).size

    /** When each word of [line] appears; [nextStartMs] is the next line's start, if any. */
    fun starts(line: LineInputLine, nextStartMs: Long?): List<Long> {
        val words = words(line)
        if (words.isEmpty()) return emptyList()
        if (!isEstimated(line)) {
            // The provider's times, kept in order and never before the line itself starts.
            var last = line.startMs
            return line.words.map { w -> maxOf(last, w.startMs).also { last = it } }
        }
        val weights = weights(words)
        val total = weights.sum()
        val span = span(line, nextStartMs, total)
        var before = 0.0
        return weights.map { w ->
            (line.startMs + span * (before / total)).toLong().also { before += w }
        }
    }

    /**
     * When [line] has been sung through: its last word's end. With the provider's word times, the
     * line's own end (or its last word plus a syllable-paced share, never past the next line);
     * otherwise the end of the estimated span [starts] spreads the words across. Never before the
     * last word starts, never after [nextStartMs].
     */
    fun end(line: LineInputLine, nextStartMs: Long?): Long {
        val words = words(line)
        val starts = starts(line, nextStartMs)
        val last = starts.lastOrNull() ?: return line.startMs
        val end = if (!isEstimated(line)) {
            val lastWord = syllables(words.last()) * LAST_LINE_MS_PER_SYLLABLE
            line.endMs?.takeIf { it > last } ?: (last + lastWord)
        } else {
            (line.startMs + span(line, nextStartMs, weights(words).sum())).toLong()
        }
        return if (nextStartMs != null && nextStartMs > last) minOf(end, nextStartMs).coerceAtLeast(last) else end.coerceAtLeast(last)
    }

    private fun weights(words: List<String>): List<Double> = words.mapIndexed { i, word ->
        syllables(word) + if (i > 0 && words[i - 1].last() in PAUSE_AFTER) 0.5 else 0.0
    }

    /** The estimate's span: the line's real window, balanced so connectors stay graceful. */
    private fun span(line: LineInputLine, nextStartMs: Long?, total: Double): Double {
        val window = when {
            line.endMs != null && line.endMs > line.startMs -> line.endMs - line.startMs
            nextStartMs != null && nextStartMs > line.startMs -> ((nextStartMs - line.startMs) * SHARE_OF_GAP).toLong()
            else -> (total * LAST_LINE_MS_PER_SYLLABLE).toLong()
        }
        val floor = if (window >= MIN_PHRASE_MS) MIN_PHRASE_MS.toDouble() else window.toDouble()
        return minOf(window.toDouble(), maxOf(total * MAX_MS_PER_SYLLABLE, floor))
    }

    /**
     * A rough syllable count: vowel groups (a silent final "e" doesn't count), at least one.
     */
    fun syllables(word: String): Int {
        val letters = word.lowercase().filter { it.isLetter() }
        if (letters.isEmpty()) return 1
        var groups = 0
        var inVowel = false
        for (c in letters) {
            val vowel = c in VOWELS
            if (vowel && !inVowel) groups++
            inVowel = vowel
        }
        if (groups > 1 && letters.endsWith("e") && !letters.endsWith("le") && letters.length > 3) groups--
        return groups.coerceAtLeast(1)
    }

    private val SPACE_RUN = Regex("""\s+""")
    private const val VOWELS = "aeiouyàáâãäåæèéêëìíîïòóôõöøùúûüýÿœ"
    private val PAUSE_AFTER = setOf(',', ';', ':', '.', '!', '?', '—', '–')
}

/**
 * Soundly <-> AETHER LINE script adapter.
 */
internal object SoundlyLineScriptAdapter {

    private val INLINE_TIME_TAG = Regex("""<\d{1,2}:\d{2}(?:\.\d{1,3})?>""")
    private val LABEL = Regex("""^(intro|outro|verse|chorus|pre-chorus|prechorus|post-chorus|hook|bridge|refrain|interlude|break|instrumental)\b""")
    private val PHRASE_ENDS = setOf(',', ';', '.', '!', '?', ':')
    private val INSTRUMENTAL_MARKERS = setOf(
        "♪ instrumental ♪",
        "instrumental",
        "[instrumental]",
        "(instrumental)",
        "♪",
    )

    private const val MIN_SONG_MS = 20_000L
    private const val MAX_WORDS_PER_LINE = 14
    private const val MIN_WORDS_PER_PIECE = 4
    private const val WORD_MS = 350L
    private const val LETTERS_PER_UNIT = 9.0
    private const val BREATH_WEIGHT = 1.6
    private const val INTRO_FRACTION = 0.07
    private const val INTRO_MIN_MS = 4_000L
    private const val INTRO_MAX_MS = 18_000L
    private const val OUTRO_FRACTION = 0.06
    private const val OUTRO_MIN_MS = 4_000L
    private const val OUTRO_MAX_MS = 20_000L

    fun isInstrumental(lyrics: LyricsUiState): Boolean {
        if (lyrics.isLoading) return false
        val plain = lyrics.plainText?.trim()?.lowercase()
        val raw = lyrics.rawContent?.trim()?.lowercase()
        if (plain != null && plain in INSTRUMENTAL_MARKERS && lyrics.syncedLines.isEmpty() && lyrics.structuredLines.isEmpty()) {
            return true
        }
        if (raw != null && raw in INSTRUMENTAL_MARKERS && lyrics.syncedLines.isEmpty() && lyrics.structuredLines.isEmpty()) {
            return true
        }
        return false
    }

    fun canRender(lyrics: LyricsUiState, lines: List<StructuredLyricLine>): Boolean {
        if (lyrics.isLoading) return false
        if (isInstrumental(lyrics)) return true
        if (lines.any { it.text.isNotBlank() || it.words.isNotEmpty() }) return true
        return !lyrics.plainText.isNullOrBlank()
    }

    fun buildScript(
        lyrics: LyricsUiState,
        lines: List<StructuredLyricLine>,
        translatedLines: List<StructuredLyricLine>? = null,
        durationMs: Long = 0L,
    ): LineScript {
        val duration = durationMs.takeIf { it > 0L }
        if (isInstrumental(lyrics)) {
            return LineScript.instrumental(duration)
        }

        val isTimed = lyrics.timingMode != LyricsTimingMode.NONE &&
            lines.any { it.startMs > 0L || (it.endMs > it.startMs && it.words.isNotEmpty()) }

        if (isTimed && lines.isNotEmpty()) {
            val hasRealWords = lyrics.timingMode == LyricsTimingMode.WORD && translatedLines == null
            val rawInput = lines.mapIndexed { idx, line ->
                val translated = translatedLines?.getOrNull(idx)?.text?.trim()?.takeIf { it.isNotBlank() }
                if (translated != null) {
                    val clean = stripTags(translated)
                    val knownEnd = if (lyrics.timingMode == LyricsTimingMode.WORD) {
                        line.words.lastOrNull()?.endMs?.takeIf { it > line.startMs }
                    } else null
                    LineInputLine(
                        startMs = line.startMs,
                        text = if (isLabel(clean)) "" else clean,
                        endMs = knownEnd,
                        words = emptyList(),
                    )
                } else if (hasRealWords && line.words.isNotEmpty()) {
                    val grouped = groupTimedWords(line.words)
                    val clean = grouped.joinToString(" ") { it.text }.trim()
                    val matchedWords = if (grouped.size == LineWordTiming.words(clean).size) grouped else emptyList()
                    val knownEnd = line.words.lastOrNull()?.endMs?.takeIf { it > line.startMs }
                        ?: line.endMs.takeIf { it > line.startMs }
                    LineInputLine(
                        startMs = line.startMs,
                        text = clean,
                        endMs = knownEnd,
                        words = matchedWords,
                    )
                } else {
                    val clean = stripTags(line.text).trim()
                    LineInputLine(
                        startMs = line.startMs,
                        text = if (isLabel(clean)) "" else clean,
                        endMs = null,
                        words = emptyList(),
                    )
                }
            }

            // Split overly long lines at punctuation/phrases just like AETHER's LyricsFormatter.
            val split = rawInput.flatMapIndexed { i, line ->
                val nextStart = rawInput.drop(i + 1).firstOrNull { it.startMs > line.startMs }?.startMs
                splitLong(line, nextStart)
            }
            return LineScript.synced(split, duration)
        }

        // Plain / untimed lyrics: pace across song duration just like AETHER's LyricsFormatter.
        val rawPlain: List<String> = when {
            translatedLines != null -> translatedLines.map { stripTags(it.text).trim() }
            !lyrics.plainText.isNullOrBlank() -> lyrics.plainText.lines().map { stripTags(it).trim() }
            else -> lines.map { stripTags(it.text).trim() }
        }
        val paced = if (duration != null && duration >= MIN_SONG_MS) pacePlain(rawPlain, duration) else null
        return if (paced != null) LineScript.synced(paced, duration) else LineScript.plain(rawPlain)
    }

    /**
     * Groups Soundly's [TimedWord] list into clean whitespace-separated tokens, attaching standalone
     * closing punctuation to the preceding word and opening punctuation to the following word so
     * exact word-by-word timestamps always stay aligned.
     */
    internal fun groupTimedWords(words: List<TimedWord>): List<LineInputWord> {
        if (words.isEmpty()) return emptyList()
        val out = ArrayList<LineInputWord>(words.size)
        var currentText = StringBuilder()
        var currentStart = 0L
        var currentEnd = 0L
        var hasCurrent = false
        var prevWasOpening = false

        words.forEach { word ->
            val piece = stripTags(word.text).trim()
            if (piece.isEmpty()) return@forEach
            val isClosingPunct = piece.all { it in CLOSING_PUNCT }
            val isOpeningPunct = piece.all { it in OPENING_PUNCT }
            if (!hasCurrent) {
                currentText.append(piece)
                currentStart = word.startMs
                currentEnd = word.endMs
                hasCurrent = true
                prevWasOpening = isOpeningPunct
            } else if (isClosingPunct || prevWasOpening) {
                currentText.append(piece)
                if (word.endMs > currentEnd) currentEnd = word.endMs
                prevWasOpening = isOpeningPunct
            } else {
                out += LineInputWord(currentStart, currentText.toString(), currentEnd.takeIf { it > currentStart })
                currentText = StringBuilder(piece)
                currentStart = word.startMs
                currentEnd = word.endMs
                prevWasOpening = isOpeningPunct
            }
        }
        if (hasCurrent) {
            out += LineInputWord(currentStart, currentText.toString(), currentEnd.takeIf { it > currentStart })
        }
        return out
    }

    private const val CLOSING_PUNCT = ".,!?;:)]}\"'\u2019\u201D\u2026"
    private const val OPENING_PUNCT = "([{\u2018\u201C\u00A1\u00BF"

    private fun stripTags(text: String): String =
        if (text.contains('<')) INLINE_TIME_TAG.replace(text, "") else text

    private fun splitLong(line: LineInputLine, nextStartMs: Long?): List<LineInputLine> {
        val words = LineWordTiming.words(line)
        if (words.size <= MAX_WORDS_PER_LINE) return listOf(line)
        val pieces = phrases(words)
        if (pieces.size < 2) return listOf(line)
        val end = line.endMs ?: nextStartMs ?: (line.startMs + words.size * WORD_MS)
        val timed = !LineWordTiming.isEstimated(line)
        var index = 0
        var t = line.startMs.toDouble()
        val step = (end - line.startMs).coerceAtLeast(0).toDouble() / words.size
        return pieces.map { piece ->
            val start = if (timed) line.words[index].startMs else t.roundToLong()
            val pieceWords = if (timed) line.words.subList(index, index + piece.size) else emptyList()
            val pieceEnd = if (timed) pieceWords.lastOrNull()?.endMs else null
            index += piece.size
            t += piece.size * step
            LineInputLine(start, piece.joinToString(" "), endMs = pieceEnd, words = pieceWords)
        }
    }

    private fun phrases(words: List<String>): List<List<String>> {
        val out = ArrayList<List<String>>()
        var current = ArrayList<String>()
        for (w in words) {
            current += w
            val breaks = w.last() in PHRASE_ENDS && current.size >= MIN_WORDS_PER_PIECE
            if (breaks || current.size == MAX_WORDS_PER_LINE) {
                out += current
                current = ArrayList()
            }
        }
        if (current.isNotEmpty()) {
            if (current.size < MIN_WORDS_PER_PIECE && out.isNotEmpty() && out.last().size + current.size <= MAX_WORDS_PER_LINE) {
                out[out.lastIndex] = out.last() + current
            } else out += current
        }
        return out
    }

    internal fun pacePlain(raw: List<String>, duration: Long): List<LineInputLine>? {
        val lines = raw.map { it.trim() }.filterNot(::isLabel)
            .fold(ArrayList<String>()) { acc, l ->
                if (l.isEmpty() && (acc.isEmpty() || acc.last().isEmpty())) acc else acc.apply { add(l) }
            }
            .dropLastWhile { it.isEmpty() }
            .flatMap { l ->
                if (l.isEmpty()) listOf(l)
                else phrases(l.split(' ').filter { it.isNotEmpty() }).map { it.joinToString(" ") }
            }
        if (lines.none { it.isNotEmpty() }) return null
        val intro = (duration * INTRO_FRACTION).roundToLong().coerceIn(INTRO_MIN_MS, INTRO_MAX_MS)
        val outro = (duration * OUTRO_FRACTION).roundToLong().coerceIn(OUTRO_MIN_MS, OUTRO_MAX_MS)
        val singing = max(duration - intro - outro, duration / 2)
        val weights = lines.map { if (it.isEmpty()) BREATH_WEIGHT else 1.0 + it.count { c -> c.isLetterOrDigit() } / LETTERS_PER_UNIT }
        val step = singing.toDouble() / weights.sum()
        var t = intro.toDouble()
        return lines.mapIndexed { i, text ->
            LineInputLine(t.roundToLong(), text).also { t += weights[i] * step }
        }
    }

    internal fun isLabel(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        if (t.startsWith("[") && t.endsWith("]")) return true
        val words = t.trimEnd(':').trim('(', ')').trim().lowercase()
        return (t.endsWith(":") || (t.startsWith("(") && t.endsWith(")"))) &&
            LABEL.containsMatchIn(words) && words.split(' ').size <= 4
    }
}
