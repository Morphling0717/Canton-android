package io.github.morphling0717.canto.remote.core.sync

import io.github.morphling0717.canto.remote.core.model.LyricLine
import io.github.morphling0717.canto.remote.core.model.LyricsTrack
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class KaraokeUnit(
    val text: String,
    val ruby: String?,
    val start: Double,
    val duration: Double,
) {
    fun progressAt(lyricTimeSecs: Double): Float {
        if (duration <= 0.001) return if (lyricTimeSecs >= start) 1f else 0f
        return ((lyricTimeSecs - start) / duration).toFloat().coerceIn(0f, 1f)
    }
}

data class KaraokeToken(
    val text: String,
    val ruby: String?,
    val progress: Float,
)

data class KaraokeFrame(
    val prevLine: LyricLine?,
    val activeLine: LyricLine?,
    val activeTokens: List<KaraokeToken>,
    val activeTrans: String?,
    val activeRoma: String?,
    val nextLines: List<LyricLine>,
    val interludeCountdown: Int?,
)

object KaraokeLayoutEngine {

    fun computeFrame(tracks: List<LyricsTrack>, lyricTimeSecs: Double): KaraokeFrame {
        val primary = pickPrimaryTrack(tracks)
        if (primary.isEmpty()) {
            return KaraokeFrame(null, null, emptyList(), null, null, emptyList(), null)
        }
        val trans = pickAuxTrack(tracks, "trans")
        val roma = pickAuxTrack(tracks, "roma")

        val activeIdx = findActiveIndex(primary, lyricTimeSecs)
        val activeLine = if (activeIdx in primary.indices) primary[activeIdx] else null
        val prevLine = if (activeIdx > 0) findPrevNonEmpty(primary, activeIdx) else null
        val (next1, next2) = findNextTwoNonEmpty(primary, activeIdx)
        val nextList = listOfNotNull(next1, next2)

        val units = buildKaraokeUnits(activeLine, next1)
        val tokens = units.map { u ->
            KaraokeToken(
                text = u.text,
                ruby = u.ruby,
                progress = u.progressAt(lyricTimeSecs),
            )
        }
        val alignedTrans = findAlignedAux(trans, primary, activeIdx)?.text
        val alignedRoma = findAlignedAux(roma, primary, activeIdx)?.text
        val dots = computeCountdownDots(activeLine, next1, lyricTimeSecs).takeIf { it > 0 }

        return KaraokeFrame(
            prevLine = prevLine,
            activeLine = activeLine,
            activeTokens = tokens,
            activeTrans = alignedTrans,
            activeRoma = alignedRoma,
            nextLines = nextList,
            interludeCountdown = dots,
        )
    }

    fun pickPrimaryTrack(tracks: List<LyricsTrack>): List<LyricLine> {
        return tracks.firstOrNull { it.lang != "trans" && it.lang != "roma" && it.lines.isNotEmpty() }?.lines
            ?: emptyList()
    }

    fun pickAuxTrack(tracks: List<LyricsTrack>, lang: String): List<LyricLine> {
        return tracks.firstOrNull { it.lang == lang && it.lines.isNotEmpty() }?.lines ?: emptyList()
    }

    fun lineStartTime(line: LyricLine): Double {
        val w0 = line.words.firstOrNull()
        return if (w0 != null && w0.start.isFinite() && w0.start >= 0.0) {
            min(w0.start, line.time)
        } else {
            line.time
        }
    }

    /** Binary search for the active lyric line at `lyricTime`. Returns -1 before first lyric. */
    fun findActiveIndex(lines: List<LyricLine>, lyricTime: Double): Int {
        if (lines.isEmpty() || !lyricTime.isFinite()) return -1
        var lo = 0
        var hi = lines.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (lineStartTime(lines[mid]) <= lyricTime) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        return if (lo > 0) lo - 1 else -1
    }

    fun findPrevNonEmpty(lines: List<LyricLine>, activeIdx: Int): LyricLine? {
        for (i in (activeIdx - 1) downTo 0) {
            if (lines[i].text.isNotBlank()) return lines[i]
        }
        return null
    }

    fun findNextTwoNonEmpty(lines: List<LyricLine>, activeIdx: Int): Pair<LyricLine?, LyricLine?> {
        var first: LyricLine? = null
        var second: LyricLine? = null
        val start = max(0, activeIdx + 1)
        for (i in start until lines.size) {
            if (lines[i].text.isNotBlank()) {
                if (first == null) first = lines[i]
                else {
                    second = lines[i]
                    break
                }
            }
        }
        return first to second
    }

    /** Align translation / romanization line to active primary lyric by nearest timestamp (within 0.75s). */
    fun findAlignedAux(auxLines: List<LyricLine>, primaryLines: List<LyricLine>, activeIdx: Int): LyricLine? {
        if (auxLines.isEmpty() || activeIdx !in primaryLines.indices) return null
        val targetTime = primaryLines[activeIdx].time
        var best: LyricLine? = null
        var bestDiff = 0.75
        for (line in auxLines) {
            if (line.text.isBlank()) continue
            val d = abs(line.time - targetTime)
            if (d < bestDiff) {
                bestDiff = d
                best = line
            }
        }
        return best
    }

    /**
     * Merge word-level karaoke timing with Japanese `<ruby>` Furigana segments so kanji + furigana
     * sweep and illuminate in exact lockstep at 120Hz.
     */
    fun buildKaraokeUnits(line: LyricLine?, nextLine: LyricLine? = null): List<KaraokeUnit> {
        if (line == null || line.text.isBlank()) return emptyList()
        val words = line.words
        val furigana = line.furigana

        if (words.isEmpty()) {
            // Line-level fallback: synthesize smooth sweep across line duration
            val start = line.time
            val end = line.endTime?.takeIf { it > start + 0.2 }
                ?: nextLine?.let { lineStartTime(it).takeIf { nt -> nt > start + 0.2 && nt - start < 14.0 } }
                ?: (start + 4.0)
            val totalDur = max(0.4, end - start)
            if (furigana.isNotEmpty()) {
                val totalChars = max(1, furigana.sumOf { it.text.length })
                var cursor = start
                return furigana.map { seg ->
                    val segDur = totalDur * (seg.text.length.toDouble() / totalChars)
                    val unit = KaraokeUnit(seg.text, seg.ruby?.takeIf { it.isNotBlank() }, cursor, max(0.08, segDur))
                    cursor += segDur
                    unit
                }
            }
            return listOf(KaraokeUnit(line.text, null, start, totalDur))
        }

        if (furigana.isEmpty()) {
            return words.map { w ->
                KaraokeUnit(w.text, null, w.start, max(0.05, w.duration))
            }
        }

        // Map character offsets from `words` onto `furigana` segments so ruby spans stay intact
        data class CharTiming(val start: Double, val end: Double)
        val charTimings = ArrayList<CharTiming>(line.text.length)
        for (w in words) {
            val len = max(1, w.text.length)
            val step = max(0.02, w.duration / len)
            for (c in 0 until w.text.length) {
                charTimings.add(CharTiming(w.start + c * step, w.start + (c + 1) * step))
            }
        }

        val result = ArrayList<KaraokeUnit>(furigana.size)
        var offset = 0
        for (seg in furigana) {
            val segLen = seg.text.length
            if (segLen == 0) continue
            val firstIdx = offset.coerceIn(0, max(0, charTimings.lastIndex))
            val lastIdx = (offset + segLen - 1).coerceIn(firstIdx, max(0, charTimings.lastIndex))
            val start = charTimings.getOrNull(firstIdx)?.start ?: line.time
            val end = charTimings.getOrNull(lastIdx)?.end ?: (start + 0.25)
            result.add(
                KaraokeUnit(
                    text = seg.text,
                    ruby = seg.ruby?.takeIf { it.isNotBlank() },
                    start = start,
                    duration = max(0.06, end - start),
                ),
            )
            offset += segLen
        }
        return result
    }

    /**
     * Computes 3-2-1 vocal-entry countdown dots when an interlude > 4.0s precedes `nextLine`:
     * returns 3 when 2.0..3.2s remain, 2 when 1.0..2.0s remain, 1 when 0.05..1.0s remain, else 0.
     */
    fun computeCountdownDots(curLine: LyricLine?, nextLine: LyricLine?, lyricTime: Double): Int {
        val upcoming = nextLine ?: return 0
        val nextStart = lineStartTime(upcoming)
        val remaining = nextStart - lyricTime
        if (remaining !in 0.05..3.2) return 0
        val curEnd = curLine?.let { c ->
            c.endTime?.takeIf { it > c.time }
                ?: c.words.lastOrNull()?.let { it.start + it.duration }
                ?: (c.time + 3.5)
        } ?: 0.0
        val gap = nextStart - curEnd
        if (curLine != null && gap < 4.0) return 0
        if (curLine == null && nextStart < 4.0) return 0
        return when {
            remaining > 2.0 -> 3
            remaining > 1.0 -> 2
            else -> 1
        }
    }
}
