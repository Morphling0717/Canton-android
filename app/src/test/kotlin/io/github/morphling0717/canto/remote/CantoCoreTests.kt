package io.github.morphling0717.canto.remote

import io.github.morphling0717.canto.remote.core.design.OkLabPaletteExtractor
import io.github.morphling0717.canto.remote.core.model.CantoJson
import io.github.morphling0717.canto.remote.core.model.FuriganaSegment
import io.github.morphling0717.canto.remote.core.model.LyricLine
import io.github.morphling0717.canto.remote.core.model.LyricWord
import io.github.morphling0717.canto.remote.core.model.LyricsTrack
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.network.CoverUrlOptimizer
import io.github.morphling0717.canto.remote.core.sync.KaraokeLayoutEngine
import io.github.morphling0717.canto.remote.core.sync.LyricSyncClock
import io.github.morphling0717.canto.remote.core.sync.NtpClockEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CantoCoreTests {

    @Test
    fun lyricSyncClock_extrapolatesSmoothlyAndSnapsOnSeek() {
        val clock = LyricSyncClock()
        val t0 = 1_000_000_000L
        clock.ingestTick(
            trackKey = "song_1",
            positionSecs = 10.0,
            positionAtMs = 5000L,
            durationSecs = 200.0,
            playing = true,
            rate = 1.0,
            nowMonoNs = t0,
            estimatedServerWallMs = 5050L,
        )
        // +0.5s later => ~10.55s
        val mid = clock.currentPosition(t0 + 500_000_000L)
        assertEquals(10.55, mid, 0.02)

        // Small jitter (+0.1s drift) is absorbed via gentle PLL, not hard snapped
        val pll = clock.ingestTick(
            trackKey = "song_1",
            positionSecs = 10.65,
            positionAtMs = 5550L,
            durationSecs = 200.0,
            playing = true,
            rate = 1.0,
            nowMonoNs = t0 + 500_000_000L,
            estimatedServerWallMs = 5550L,
        )
        assertTrue(pll > 10.55 && pll < 10.65)

        // Large seek jump (+40s) snaps immediately
        val seeked = clock.ingestTick(
            trackKey = "song_1",
            positionSecs = 52.0,
            positionAtMs = 6000L,
            durationSecs = 200.0,
            playing = true,
            rate = 1.0,
            nowMonoNs = t0 + 1_000_000_000L,
            estimatedServerWallMs = 6000L,
        )
        assertEquals(52.0, seeked, 0.01)
    }

    @Test
    fun ntpClockEstimator_rejectsCongestedOutlierAndFlagsQuickRecal() {
        val ntp = NtpClockEstimator()
        ntp.startBurst()
        val first = ntp.ingestPong(clientSentMs = 1000L, serverWallMs = 1100L, clientNowMs = 1020L)
        assertEquals(20L, first.rttMs)
        assertEquals(90.0, first.offsetMs, 0.1)
        assertFalse(first.needsQuickRecal)

        // Massive 600ms spike must NOT poison calibrated offset or displayed RTT
        val spike = ntp.ingestPong(clientSentMs = 2000L, serverWallMs = 2900L, clientNowMs = 2600L)
        assertEquals(20L, spike.rttMs)
        assertEquals(90.0, spike.offsetMs, 0.1)

        // All-congested 3-sample burst (>180ms) must trigger quick recalibration
        ntp.startBurst()
        ntp.ingestPong(3000L, 3300L, 3350L)
        ntp.ingestPong(4000L, 4300L, 4340L)
        val congested = ntp.ingestPong(5000L, 5300L, 5360L)
        assertTrue(congested.needsQuickRecal)
        assertEquals(90.0, congested.offsetMs, 0.1)
    }

    @Test
    fun karaokeLayoutEngine_mergesJapaneseRubyAndCountdownDots() {
        val line1 = LyricLine(
            time = 10.0,
            endTime = 13.0,
            text = "夜空を駆ける",
            words = listOf(
                LyricWord(10.0, 1.0, "夜空"),
                LyricWord(11.0, 0.5, "を"),
                LyricWord(11.5, 1.5, "駆ける"),
            ),
            furigana = listOf(
                FuriganaSegment("夜空", "よぞら"),
                FuriganaSegment("を", null),
                FuriganaSegment("駆", "か"),
                FuriganaSegment("ける", null),
            ),
        )
        val line2 = LyricLine(time = 20.0, endTime = 24.0, text = "光になれ")
        val tracks = listOf(
            LyricsTrack(lang = "orig", lines = listOf(line1, line2)),
            LyricsTrack(lang = "trans", lines = listOf(LyricLine(time = 10.1, text = "驰骋于夜空"))),
        )

        val frameMid = KaraokeLayoutEngine.computeFrame(tracks, 10.5)
        assertEquals("夜空を駆ける", frameMid.activeLine?.text)
        assertEquals("驰骋于夜空", frameMid.activeTrans)
        assertEquals(4, frameMid.activeTokens.size)
        assertEquals("よぞら", frameMid.activeTokens[0].ruby)
        assertEquals(0.5f, frameMid.activeTokens[0].progress, 0.02f)

        // Gap between line1 end (13s) and line2 start (20s) is 7s > 4s; at 18.5s => 1.5s left => 2 dots
        val frameCountdown = KaraokeLayoutEngine.computeFrame(tracks, 18.5)
        assertEquals(2, frameCountdown.interludeCountdown)
    }

    @Test
    fun coverUrlOptimizer_appliesNetEaseQqBilibiliAndLoopbackRules() {
        val base = "http://192.168.1.238:29580"
        val ncm = CoverUrlOptimizer.optimizeCdnUrl("https://p1.music.126.net/abc/123.jpg", 200)
        assertTrue(ncm.endsWith("?param=200y200"))

        val qq = CoverUrlOptimizer.optimizeCdnUrl("https://y.qq.com/music/photo_new/T002R800x800M000abc.jpg", 200)
        assertTrue(qq.startsWith("https://y.gtimg.cn/"))
        assertTrue(qq.contains("T002R300x300"))

        val bili = CoverUrlOptimizer.optimizeCdnUrl("https://i0.hdslb.com/bfs/archive/xyz.jpg", 500)
        assertTrue(bili.endsWith("@500w_500h_1c.webp"))

        val local = CoverUrlOptimizer.resolveForHost("http://127.0.0.1:29580/api/capture/cover/gsmtc_1", base, 500)
        assertEquals("http://192.168.1.238:29580/api/capture/cover/gsmtc_1", local)
    }

    @Test
    fun okLabPaletteExtractor_extractsVividPrimaryFromPixels() {
        // 16x16 vivid coral-gold bitmap pixels
        val pixels = IntArray(256) { 0xFFDFB05B.toInt() }
        val palette = OkLabPaletteExtractor.extractFromArgbPixels(pixels)
        assertNotNull(palette)
        assertTrue(palette!!.hex.startsWith("#"))
        assertEquals(7, palette.hex.length)
    }

    @Test
    fun cantoJson_decodesRustStageSnapshotLeniently() {
        val sampleJson = """
            {
              "status": "playing",
              "queue": [],
              "saved_playlists": [
                { "id": "pl_1", "name": "深夜歌单", "items": [], "auto_daily_sync": false }
              ],
              "config": {
                "server_port": 29580,
                "volume": 0.65,
                "muted": false,
                "global_video_enabled": true,
                "lyric_offset_ms": -50,
                "overlay": {
                  "theme": "firefly",
                  "effect": { "mode": "fume", "width": 1920, "height": 1080 }
                }
              },
              "unknown_future_rust_field": 12345
            }
        """.trimIndent()

        val snap = CantoJson.decodeFromString<StageSnapshot>(sampleJson)
        assertEquals("playing", snap.status)
        assertEquals(0.65f, snap.config.volume, 0.001f)
        assertEquals(-50, snap.config.lyricOffsetMs)
        assertEquals("fume", snap.config.overlay.effect.mode)
        assertEquals(1, snap.savedPlaylists.size)
        assertEquals("深夜歌单", snap.savedPlaylists.first().name)
    }
}
