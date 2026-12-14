package io.github.morphling0717.canto.remote.core.sync

import io.github.morphling0717.canto.remote.core.model.LyricContext
import io.github.morphling0717.canto.remote.core.model.LyricLine
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * High-frequency playback clock tick isolated from root UI state so 4Hz ticks never trigger full-tree recomposition.
 */
data class RemoteClockTick(
    val trackKey: String?,
    val isExternal: Boolean,
    val status: String,
    val positionSecs: Double,
    val positionAtMs: Long,
    val durationSecs: Double,
    val playbackRate: Double,
    val lyricNow: LyricContext? = null,
    val lyricTrans: LyricLine? = null,
    val lyricRoma: LyricLine? = null,
)

/**
 * Anti-stutter PLL playback clock ported from Canto's verified `lyricSyncClock.ts`:
 * - Smoothly extrapolates at 60–120Hz via monotonic `nanoTime`
 * - Absorbs minor Wi-Fi jitter (< 0.45s) smoothly without visual snapping
 * - Instantly snaps on seeks / track switches (> 0.65s)
 * - Caps extrapolation when server ticks stall (> 2.5s) to prevent runaway lyrics
 */
class LyricSyncClock {
    private var trackKey: String? = null
    private var anchorPosSecs: Double = 0.0
    private var anchorMonoNs: Long = 0L
    private var durationSecs: Double = 0.0
    private var playing: Boolean = false
    private var rate: Double = 1.0
    private var lastServerWallMs: Long = 0L

    @Synchronized
    fun ingestTick(
        trackKey: String?,
        positionSecs: Double,
        positionAtMs: Long,
        durationSecs: Double,
        playing: Boolean,
        rate: Double,
        nowMonoNs: Long,
        estimatedServerWallMs: Long,
    ): Double {
        val safeDur = if (durationSecs.isFinite() && durationSecs > 0) durationSecs else 0.0
        val safeRate = if (rate.isFinite() && rate in 0.25..4.0) rate else 1.0
        val rawPos = if (positionSecs.isFinite() && positionSecs >= 0.0) positionSecs else 0.0

        // Compensate network transit age using NTP-aligned server wall clock
        val ageMs = if (positionAtMs > 0 && estimatedServerWallMs > 0) {
            (estimatedServerWallMs - positionAtMs).coerceIn(0L, 2500L)
        } else {
            0L
        }
        val serverPos = if (playing) {
            val extrapolated = rawPos + (ageMs / 1000.0) * safeRate
            if (safeDur > 0) min(extrapolated, safeDur) else extrapolated
        } else {
            rawPos
        }

        val trackChanged = trackKey != this.trackKey
        if (trackChanged || anchorMonoNs == 0L) {
            this.trackKey = trackKey
            this.anchorPosSecs = serverPos
            this.anchorMonoNs = nowMonoNs
            this.durationSecs = safeDur
            this.playing = playing
            this.rate = safeRate
            this.lastServerWallMs = estimatedServerWallMs
            return serverPos
        }

        val currentPos = currentPositionLocked(nowMonoNs)
        val drift = serverPos - currentPos

        this.durationSecs = if (safeDur > 0) safeDur else this.durationSecs
        this.playing = playing
        this.rate = safeRate
        this.lastServerWallMs = estimatedServerWallMs

        val nextPos = when {
            !playing -> serverPos
            abs(drift) > 0.65 -> serverPos // explicit seek or large catch-up
            abs(drift) > 0.04 -> currentPos + drift * 0.35 // gentle PLL phase lock
            else -> currentPos
        }
        this.anchorPosSecs = if (this.durationSecs > 0) nextPos.coerceIn(0.0, this.durationSecs) else max(0.0, nextPos)
        this.anchorMonoNs = nowMonoNs
        return this.anchorPosSecs
    }

    @Synchronized
    fun currentPosition(nowMonoNs: Long): Double = currentPositionLocked(nowMonoNs)

    fun sample(localOffsetMs: Int = 0): Double {
        return (currentPosition(System.nanoTime()) + localOffsetMs / 1000.0).coerceAtLeast(0.0)
    }

    private fun currentPositionLocked(nowMonoNs: Long): Double {
        if (!playing || anchorMonoNs == 0L) return anchorPosSecs
        val dtSecs = ((nowMonoNs - anchorMonoNs) / 1_000_000_000.0).coerceIn(0.0, 2.5)
        val pos = anchorPosSecs + dtSecs * rate
        return if (durationSecs > 0) min(pos, durationSecs) else pos
    }

    @Synchronized
    fun reset() {
        trackKey = null
        anchorPosSecs = 0.0
        anchorMonoNs = 0L
        durationSecs = 0.0
        playing = false
        rate = 1.0
    }
}

/**
 * NTP 3-sample burst estimator with Honor Win Wi-Fi outlier guard:
 * - Rejects congested Wi-Fi spikes (> 250ms) from poisoning clock offset
 * - Snaps cleanly when a low-RTT sample (<= 100ms) replaces a noisy initial calibration (> 150ms)
 * - Flags `needsQuickRecalibration` if all 3 samples in a burst exceed 180ms
 */
class NtpClockEstimator {
    var calibratedOffsetMs: Double? = null
        private set
    var bestCalibrationRttMs: Long? = null
        private set
    var displayedRttMs: Long? = null
        private set

    private var burstBestRtt: Long = Long.MAX_VALUE
    private var burstReplies: Int = 0

    data class SampleOutcome(
        val rttMs: Long,
        val offsetMs: Double,
        val needsQuickRecal: Boolean,
    )

    @Synchronized
    fun startBurst() {
        burstBestRtt = Long.MAX_VALUE
        burstReplies = 0
    }

    @Synchronized
    fun ingestPong(clientSentMs: Long, serverWallMs: Long, clientNowMs: Long): SampleOutcome {
        val rtt = max(0L, clientNowMs - clientSentMs)
        val sampleOffset = serverWallMs - (clientSentMs + rtt / 2.0)
        burstReplies += 1

        if (rtt <= burstBestRtt) {
            burstBestRtt = rtt
            val shouldDisplay = rtt <= 250L || displayedRttMs == null || burstReplies >= 3
            if (shouldDisplay) {
                displayedRttMs = rtt
            }

            val prevCal = calibratedOffsetMs
            val prevRtt = bestCalibrationRttMs
            if (prevCal == null) {
                calibratedOffsetMs = sampleOffset
                bestCalibrationRttMs = rtt
            } else if (rtt <= 250L) {
                val snapClean = (prevRtt != null && prevRtt > 150L && rtt <= 100L) ||
                    abs(sampleOffset - prevCal) > 1500.0
                val blended = if (snapClean) sampleOffset else prevCal * 0.75 + sampleOffset * 0.25
                calibratedOffsetMs = blended
                bestCalibrationRttMs = if (prevRtt == null) rtt else min(prevRtt, rtt)
            }
        }

        val needsQuickRecal = burstReplies >= 3 && burstBestRtt > 180L
        if (needsQuickRecal) {
            displayedRttMs = burstBestRtt
        }
        return SampleOutcome(
            rttMs = displayedRttMs ?: rtt,
            offsetMs = calibratedOffsetMs ?: sampleOffset,
            needsQuickRecal = needsQuickRecal,
        )
    }

    @Synchronized
    fun estimatedServerNowMs(clientNowMs: Long = System.currentTimeMillis()): Long {
        return clientNowMs + (calibratedOffsetMs?.toLong() ?: 0L)
    }
}
