package com.soundly.player.vocal

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Bounded, page-based stereo 44.1 kHz 16-bit PCM store for separated instrumental stems.
 *
 * - Each page holds [PAGE_FRAMES] (65,536 stereo frames ≈ 1.486 s, 256 KB) with a 64-bit
 *   block validity bitmask (1 bit per 1,024 frames ≈ 23 ms).
 * - Holds up to [MAX_PAGES] pages (~47 MB ≈ 4.5 min of stereo PCM), keeping entire normal songs
 *   resident in RAM for instant 0 ms seeking and 0% CPU replays, while evicting pages farthest
 *   from the playhead on long DJ mixes so memory stays strictly bounded.
 */
internal class InstrumentalTrackCache {

    private class Page(val index: Long) {
        val pcm = ShortArray(PAGE_FRAMES * 2)
        var validMask: Long = 0L
    }

    private val lock = Any()
    private val pages = HashMap<Long, Page>(64)

    @Volatile
    var trackKey: String = ""
        private set

    @Volatile
    var eofFrame: Long = Long.MAX_VALUE
        private set

    fun resetForTrack(key: String) {
        synchronized(lock) {
            if (trackKey == key) return
            trackKey = key
            eofFrame = Long.MAX_VALUE
            pages.clear()
        }
    }

    fun clear() {
        synchronized(lock) {
            trackKey = ""
            eofFrame = Long.MAX_VALUE
            pages.clear()
        }
    }

    fun markEof(endFrame44k: Long) {
        synchronized(lock) {
            eofFrame = endFrame44k.coerceAtLeast(0L)
        }
    }

    /**
     * Writes separated stereo 16-bit PCM directly into the cache starting at [startFrame44k].
     */
    fun writeDirect(
        expectedTrackKey: String,
        startFrame44k: Long,
        stereoSrc: ByteBuffer,
        srcOffsetFrames: Int,
        countFrames: Int,
        playhead44k: Long,
    ) {
        if (countFrames <= 0 || startFrame44k < 0L) return
        val src = stereoSrc.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
        synchronized(lock) {
            if (trackKey != expectedTrackKey) return
            var remaining = countFrames
            var dstFrame = startFrame44k
            var srcFrame = srcOffsetFrames
            while (remaining > 0) {
                val pageIdx = dstFrame ushr PAGE_SHIFT
                val inPage = (dstFrame and PAGE_MASK).toInt()
                val take = remaining.coerceAtMost(PAGE_FRAMES - inPage)
                val page = getOrCreatePageLocked(pageIdx, playhead44k)
                src.position(srcFrame * 2)
                src.get(page.pcm, inPage * 2, take * 2)
                page.validMask = page.validMask or rangeMask(inPage, inPage + take)
                dstFrame += take
                srcFrame += take
                remaining -= take
            }
        }
    }

    /**
     * Blends [countFrames] of incoming separated PCM into the cache using a complementary
     * raised-cosine (Hann) crossfade `w = 0.5 * (1 - cos(pi * k / N))` wherever valid samples
     * already exist, or writes directly if the destination block is empty.
     */
    fun writeCrossfade(
        expectedTrackKey: String,
        startFrame44k: Long,
        stereoSrc: ByteBuffer,
        srcOffsetFrames: Int,
        countFrames: Int,
        playhead44k: Long,
    ) {
        if (countFrames <= 0 || startFrame44k < 0L) return
        val src = stereoSrc.duplicate().order(ByteOrder.nativeOrder()).asShortBuffer()
        val invSpan = PI / countFrames.toDouble()
        synchronized(lock) {
            if (trackKey != expectedTrackKey) return
            var written = 0
            while (written < countFrames) {
                val dstFrame = startFrame44k + written
                val pageIdx = dstFrame ushr PAGE_SHIFT
                val inPage = (dstFrame and PAGE_MASK).toInt()
                val take = (countFrames - written).coerceAtMost(PAGE_FRAMES - inPage)
                val page = getOrCreatePageLocked(pageIdx, playhead44k)
                val pcm = page.pcm
                val srcBase = (srcOffsetFrames + written) * 2
                for (i in 0 until take) {
                    val frameInPage = inPage + i
                    val bit = 1L shl (frameInPage ushr BLOCK_SHIFT)
                    val newL = src.get(srcBase + i * 2)
                    val newR = src.get(srcBase + i * 2 + 1)
                    val dstIdx = frameInPage * 2
                    if ((page.validMask and bit) != 0L) {
                        val wNew = (0.5 * (1.0 - cos(invSpan * (written + i)))).toFloat()
                        val wOld = 1f - wNew
                        val l = (pcm[dstIdx] * wOld + newL * wNew).roundToInt().coerceIn(-32768, 32767)
                        val r = (pcm[dstIdx + 1] * wOld + newR * wNew).roundToInt().coerceIn(-32768, 32767)
                        pcm[dstIdx] = l.toShort()
                        pcm[dstIdx + 1] = r.toShort()
                    } else {
                        pcm[dstIdx] = newL
                        pcm[dstIdx + 1] = newR
                    }
                }
                page.validMask = page.validMask or rangeMask(inPage, inPage + take)
                written += take
            }
        }
    }

    /**
     * Checks whether the playhead frame is currently covered by valid separated audio.
     */
    fun isFrameReady(frame44k: Long): Boolean {
        if (frame44k < 0L) return false
        synchronized(lock) {
            if (frame44k >= eofFrame) return true
            val page = pages[frame44k ushr PAGE_SHIFT] ?: return false
            val block = ((frame44k and PAGE_MASK).toInt()) ushr BLOCK_SHIFT
            return (page.validMask and (1L shl block)) != 0L
        }
    }

    /**
     * Finds the first unprocessed 44.1 kHz frame in `[fromFrame44k, fromFrame44k + maxAheadFrames)`.
     * Returns `-1L` when the entire lookahead window (or up to EOF) is already cached.
     */
    fun firstMissingFrame(fromFrame44k: Long, maxAheadFrames: Long): Long {
        val start = fromFrame44k.coerceAtLeast(0L)
        synchronized(lock) {
            val end = (start + maxAheadFrames).coerceAtMost(eofFrame)
            if (start >= end) return -1L
            var cursor = start and BLOCK_ALIGN_MASK
            while (cursor < end) {
                val pageIdx = cursor ushr PAGE_SHIFT
                val page = pages[pageIdx]
                if (page == null) {
                    return cursor.coerceAtLeast(start)
                }
                val startBlock = ((cursor and PAGE_MASK).toInt()) ushr BLOCK_SHIFT
                val endInPage = (end - (pageIdx shl PAGE_SHIFT)).coerceAtMost(PAGE_FRAMES.toLong()).toInt()
                val endBlock = ((endInPage + BLOCK_FRAMES - 1) ushr BLOCK_SHIFT).coerceAtMost(64)
                val mask = page.validMask
                for (b in startBlock until endBlock) {
                    if ((mask and (1L shl b)) == 0L) {
                        val frame = (pageIdx shl PAGE_SHIFT) + (b.toLong() shl BLOCK_SHIFT)
                        return frame.coerceAtLeast(start)
                    }
                }
                cursor = (pageIdx + 1L) shl PAGE_SHIFT
            }
            return -1L
        }
    }

    /**
     * Copies a contiguous stereo 44.1 kHz window `[windowStart44k .. windowStart44k + windowFrames)`
     * into direct buffer [dst] if `[coreStart44k .. coreEnd44k)` has valid separated audio.
     *
     * Returns [windowFrames] when ready, or `0` when the core playback region is not yet separated.
     */
    fun copyWindow(
        windowStart44k: Long,
        windowFrames: Int,
        coreStart44k: Long,
        coreEnd44k: Long,
        dst: ByteBuffer,
    ): Int {
        if (windowFrames <= 0 || dst.capacity() < windowFrames * 4) return 0
        synchronized(lock) {
            if (!isRangeCoveredLocked(coreStart44k, coreEnd44k)) return 0
            dst.clear()
            val out = dst.order(ByteOrder.nativeOrder()).asShortBuffer()
            var copied = 0
            while (copied < windowFrames) {
                val frame = windowStart44k + copied
                if (frame < 0L || frame >= eofFrame) {
                    out.put(0)
                    out.put(0)
                    copied++
                    continue
                }
                val pageIdx = frame ushr PAGE_SHIFT
                val inPage = (frame and PAGE_MASK).toInt()
                val take = (windowFrames - copied)
                    .coerceAtMost(PAGE_FRAMES - inPage)
                    .coerceAtMost((eofFrame - frame).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                val page = pages[pageIdx]
                if (page != null) {
                    out.put(page.pcm, inPage * 2, take * 2)
                } else {
                    repeat(take * 2) { out.put(0) }
                }
                copied += take
            }
            dst.position(0)
            dst.limit(windowFrames * 4)
            return windowFrames
        }
    }

    internal class PageSnapshot(
        val index: Long,
        val validMask: Long,
        val pcm: ShortArray,
    )

    internal class Snapshot(
        val eofFrame: Long,
        val pages: List<PageSnapshot>,
    )

    fun exportSnapshot(expectedTrackKey: String): Snapshot? {
        // Snapshot keys + eof first, then copy one page at a time so ExoPlayer's real-time
        // audio thread (`copyWindow`) is never blocked waiting for a full 47 MB copy.
        val pageIndices: List<Long>
        val eofSnap: Long
        synchronized(lock) {
            if (trackKey != expectedTrackKey || pages.isEmpty()) return null
            eofSnap = eofFrame
            pageIndices = pages.values
                .filter { it.validMask != 0L }
                .map { it.index }
                .sorted()
        }
        if (pageIndices.isEmpty()) return null
        val list = ArrayList<PageSnapshot>(pageIndices.size)
        for (idx in pageIndices) {
            val snap = synchronized(lock) {
                if (trackKey != expectedTrackKey) return null
                val p = pages[idx] ?: return@synchronized null
                if (p.validMask == 0L) return@synchronized null
                PageSnapshot(p.index, p.validMask, p.pcm.copyOf())
            }
            if (snap != null) list.add(snap)
        }
        if (list.isEmpty()) return null
        return Snapshot(eofFrame = eofSnap, pages = list)
    }

    fun importSnapshot(expectedTrackKey: String, snapshot: Snapshot): Int {
        synchronized(lock) {
            if (trackKey != expectedTrackKey) return 0
            var loaded = 0
            for (ps in snapshot.pages) {
                if (pages.size >= MAX_PAGES) break
                if (ps.pcm.size != PAGE_FRAMES * 2 || ps.validMask == 0L) continue
                val page = Page(ps.index)
                ps.pcm.copyInto(page.pcm)
                page.validMask = ps.validMask
                pages[ps.index] = page
                loaded++
            }
            if (snapshot.eofFrame in 1L until Long.MAX_VALUE) {
                eofFrame = snapshot.eofFrame
            }
            return loaded
        }
    }

    private fun isRangeCoveredLocked(startFrame: Long, endFrame: Long): Boolean {
        val s = startFrame.coerceAtLeast(0L)
        val e = endFrame.coerceAtMost(eofFrame)
        if (s >= e) return false
        var cursor = s
        while (cursor < e) {
            val pageIdx = cursor ushr PAGE_SHIFT
            val page = pages[pageIdx] ?: return false
            val bStart = ((cursor and PAGE_MASK).toInt()) ushr BLOCK_SHIFT
            val endInPage = (e - (pageIdx shl PAGE_SHIFT)).coerceAtMost(PAGE_FRAMES.toLong()).toInt()
            val bEnd = ((endInPage + BLOCK_FRAMES - 1) ushr BLOCK_SHIFT).coerceAtMost(64)
            val needed = blockMask(bStart, bEnd)
            if ((page.validMask and needed) != needed) return false
            cursor = (pageIdx + 1L) shl PAGE_SHIFT
        }
        return true
    }

    private fun getOrCreatePageLocked(pageIdx: Long, playhead44k: Long): Page {
        pages[pageIdx]?.let { return it }
        if (pages.size >= MAX_PAGES) {
            val playPage = playhead44k ushr PAGE_SHIFT
            var victimKey = Long.MIN_VALUE
            var bestDist = -1L
            for (k in pages.keys) {
                // Prefer evicting pages behind the playhead first, otherwise farthest away.
                val dist = abs(k - playPage) + if (k < playPage) 10_000L else 0L
                if (dist > bestDist) {
                    bestDist = dist
                    victimKey = k
                }
            }
            if (victimKey != Long.MIN_VALUE) {
                pages.remove(victimKey)
            }
        }
        return Page(pageIdx).also { pages[pageIdx] = it }
    }

    private fun rangeMask(startFrameInPage: Int, endFrameInPage: Int): Long {
        val bStart = (startFrameInPage ushr BLOCK_SHIFT).coerceIn(0, 63)
        // Mark a 1024-sample block valid when at least its interior is written; partial edge writes
        // at EOF or start are also marked so tail playback doesn't stall.
        val bEnd = ((endFrameInPage + BLOCK_FRAMES - 1) ushr BLOCK_SHIFT).coerceIn(bStart + 1, 64)
        return blockMask(bStart, bEnd)
    }

    private fun blockMask(bStart: Int, bEnd: Int): Long {
        val count = (bEnd - bStart).coerceIn(0, 64)
        if (count <= 0) return 0L
        if (count >= 64) return -1L
        return ((1L shl count) - 1L) shl bStart
    }

    companion object {
        const val SAMPLE_RATE = 44_100
        private const val BLOCK_SHIFT = 10 // 1,024 frames (~23.2 ms)
        private const val BLOCK_FRAMES = 1 shl BLOCK_SHIFT
        private const val BLOCK_ALIGN_MASK = -(BLOCK_FRAMES.toLong())
        private const val PAGE_SHIFT = 16 // 65,536 frames (~1.486 s, 64 blocks)
        internal const val PAGE_FRAMES = 1 shl PAGE_SHIFT
        private const val PAGE_MASK = (PAGE_FRAMES - 1).toLong()
        private const val MAX_PAGES = 180 // ~47 MB cap (~4.5 minutes resident in RAM)
    }
}
