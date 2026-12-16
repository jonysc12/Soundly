package com.soundly.player.lyrics

import com.soundly.player.LyricLane
import com.soundly.player.LyricVariant
import com.soundly.player.LyricsFormat
import com.soundly.player.LyricsRetrievalMethod
import com.soundly.player.LyricsTimingMode
import com.soundly.player.LyricsUiState
import com.soundly.player.StructuredLyricLine
import com.soundly.player.TimedSyllable
import com.soundly.player.TimedWord

/**
 * Convierte la respuesta de una fuente, en los modelos internos del paquete, a
 * lo que la UI de Soundly entiende ([LyricsUiState]), generando `rawContent`
 * serializable para persistencia en disco.
 */
internal fun LyricsProviders.Result.toUiState(): LyricsUiState {
    uiStateOverride?.let { return it }

    val structured = buildStructuredLines(lines)
    if (structured.isEmpty()) return LyricsUiState()

    val syncedLines = structured.map { line ->
        com.soundly.player.LyricLine(
            timestampMs = line.startMs,
            text = line.text,
            translation = line.translation,
            secondaryTexts = line.secondaryLines.map { it.text },
            speaker = line.speaker,
            lane = line.lane,
        )
    }

    val hasWords = structured.any { it.words.isNotEmpty() }
    val hasStamps = structured.any { it.startMs > 0L }
    val format = when {
        hasWords -> LyricsFormat.TTML
        hasStamps -> LyricsFormat.LRC
        else -> LyricsFormat.PLAIN
    }
    val plainText = structured.filter { it.text.isNotBlank() }
        .joinToString("\n") { it.text }
    val rawContent = when (format) {
        LyricsFormat.TTML -> serializeAsTtml(structured)
        LyricsFormat.LRC -> serializeAsLrc(structured)
        else -> plainText
    }.takeIf { it.isNotBlank() }

    return LyricsUiState(
        syncedLines = syncedLines,
        plainText = plainText,
        track = null,
        structuredLines = structured,
        timingMode = when {
            hasWords -> LyricsTimingMode.WORD
            hasStamps -> LyricsTimingMode.LINE
            else -> LyricsTimingMode.NONE
        },
        format = format,
        rawContent = rawContent,
        retrievalMethod = LyricsRetrievalMethod.API,
        provider = source.label,
    )
}

private fun serializeAsTtml(lines: List<StructuredLyricLine>): String = buildString {
    append("<tt><body><div>")
    lines.forEach { line ->
        if (line.text.isBlank()) return@forEach
        append("<p begin=\"").append(line.startMs).append("ms\" end=\"").append(line.endMs).append("ms\"")
        if (line.lane == LyricLane.RIGHT) append(" agent=\"v2\"")
        append(">")
        if (line.words.isNotEmpty()) {
            line.words.forEach { word ->
                append("<span begin=\"").append(word.startMs)
                    .append("ms\" end=\"").append(word.endMs).append("ms\">")
                    .append(escapeXml(word.text))
                    .append("</span>")
            }
        } else {
            append(escapeXml(line.text))
        }
        append("</p>")
        line.secondaryLines.forEach { sec ->
            if (sec.text.isNotBlank()) {
                append("<p begin=\"").append(line.startMs).append("ms\" end=\"")
                    .append(line.endMs).append("ms\" agent=\"BG\">")
                append(escapeXml(sec.text))
                append("</p>")
            }
        }
    }
    append("</div></body></tt>")
}

private fun serializeAsLrc(lines: List<StructuredLyricLine>): String =
    lines.mapNotNull { line ->
        if (line.text.isBlank()) return@mapNotNull null
        val safeMs = line.startMs.coerceAtLeast(0L)
        val totalSec = safeMs / 1_000L
        val centis = (safeMs % 1_000L) / 10L
        val prefix = if (line.lane == LyricLane.RIGHT) "[v2] " else ""
        "[%02d:%02d.%02d]%s%s".format(totalSec / 60L, totalSec % 60L, centis, prefix, line.text)
    }.joinToString("\n")

private fun escapeXml(text: String): String = buildString(text.length) {
    for (ch in text) {
        when (ch) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(ch)
        }
    }
}

private fun buildStructuredLines(lines: List<LyricLine>): List<StructuredLyricLine> {
    val usable = lines.filter { it.isGap || it.text.isNotBlank() }
    return usable.mapIndexed { index, line ->
        val startMs = line.timeMs
        val nextStart = usable.getOrNull(index + 1)?.timeMs?.takeIf { it > startMs }
        val endMs = when {
            line.hasKnownEnd && line.endMs > startMs ->
                nextStart?.let { minOf(line.endMs, it) } ?: line.endMs

            nextStart != null -> nextStart
            else -> maxOf(startMs + 4_000L, line.endMs)
        }

        val background = line.background
        StructuredLyricLine(
            text = line.text,
            startMs = startMs,
            endMs = endMs,
            words = line.words.map { it.toTimedWord() },
            translation = null,
            secondaryLines = if (background == null) {
                emptyList()
            } else {
                listOf(
                    LyricVariant(
                        text = background.text,
                        words = background.words.map { it.toTimedWord() },
                    ),
                )
            },
            speaker = null,
            lane = if (line.alignment == LyricAlignment.End) LyricLane.RIGHT else LyricLane.CENTER,
        )
    }
}

internal fun LyricWord.toTimedWord(): TimedWord = TimedWord(
    text = text,
    startMs = startMs,
    endMs = endMs,
    syllables = syllables.map { syllable ->
        TimedSyllable(
            startMs = syllable.startMs,
            endMs = syllable.endMs,
            startChar = syllable.startChar,
            endChar = syllable.endChar,
        )
    },
)
