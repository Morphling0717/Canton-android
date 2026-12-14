package io.github.morphling0717.canto.remote

import io.github.morphling0717.canto.remote.core.design.OkLabPaletteExtractor
import io.github.morphling0717.canto.remote.core.model.AppConfig
import io.github.morphling0717.canto.remote.core.model.CantoJson
import io.github.morphling0717.canto.remote.core.model.FuriganaSegment
import io.github.morphling0717.canto.remote.core.model.LyricLine
import io.github.morphling0717.canto.remote.core.model.LyricWord
import io.github.morphling0717.canto.remote.core.model.LyricsTrack
import io.github.morphling0717.canto.remote.core.model.OverlayConfig
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.network.CantoApiClient
import io.github.morphling0717.canto.remote.core.network.CantoControlSocket
import io.github.morphling0717.canto.remote.core.network.CoverUrlOptimizer
import io.github.morphling0717.canto.remote.core.network.LanDiscoveryEngine
import io.github.morphling0717.canto.remote.core.sync.KaraokeLayoutEngine
import io.github.morphling0717.canto.remote.core.sync.LyricSyncClock
import io.github.morphling0717.canto.remote.core.sync.NtpClockEstimator
import io.github.morphling0717.canto.remote.ui.components.quantizeFaderValue
import io.github.morphling0717.canto.remote.ui.components.xToFaderValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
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

    private fun createTestControlSocket(monoClock: () -> Long): CantoControlSocket {
        val http = OkHttpClient()
        val api = CantoApiClient(http)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        return CantoControlSocket(
            http = http,
            api = api,
            discovery = null,
            scope = scope,
            onSessionRelocated = {},
            onDeviceRevoked = {},
        ).apply {
            monoClockNs = monoClock
        }
    }

    private fun seedPlayingSnapshot(sock: CantoControlSocket, trackId: String = "trk_001", durSecs: Double = 240.0) {
        val snapMsg = """
            {
              "event": "snapshot",
              "data": {
                "status": "playing",
                "now_playing": {
                  "item": {
                    "id": "$trackId",
                    "media": { "title": "夜曲", "artist": "周杰伦", "duration_secs": ${durSecs.toLong()} }
                  },
                  "effective_mode": "audio_only",
                  "position_secs": 0.0,
                  "duration_secs": $durSecs
                },
                "stage_output": {
                  "source": "internal",
                  "status": "playing",
                  "title": "夜曲",
                  "artist": "周杰伦",
                  "position_secs": 0.0,
                  "duration_secs": $durSecs
                },
                "config": {
                  "volume": 0.5,
                  "muted": false,
                  "play_order_mode": "sequential",
                  "global_video_enabled": true
                }
              }
            }
        """.trimIndent()
        sock.handleMessage(snapMsg)
    }

    @Test
    fun controlSocket_seekNeverFlashesBackToZeroOnStageOutputChanged() {
        var nowNs = 10_000_000_000L
        val sock = createTestControlSocket { nowNs }
        seedPlayingSnapshot(sock, trackId = "trk_seek", durSecs = 240.0)

        // Advance playback to 25.0s via normal progress_tick (note: snapshot.nowPlaying.positionSecs stays 0.0!)
        nowNs += 500_000_000L
        sock.handleMessage("""{"event":"progress_tick","data":{"position_secs":25.0,"duration_secs":240.0,"is_paused":false}}""")
        assertEquals(25.0, sock.syncClock.currentPosition(nowNs), 0.1)

        // User drags seek fader to 150.0s
        nowNs += 100_000_000L
        sock.sendSeek(150.0)
        assertEquals(150.0, sock.syncClock.currentPosition(nowNs), 0.1)

        // Exact desktop sequence: playback.rs:1096 immediately broadcasts stage_output_changed
        nowNs += 20_000_000L
        sock.handleMessage(
            """{"event":"stage_output_changed","data":{"auto_view":{"source":"internal","status":"playing","title":"夜曲","position_secs":150.0,"duration_secs":240.0}}}""",
        )
        assertTrue(
            "Must NEVER flash back to 0.0 on stage_output_changed",
            sock.syncClock.currentPosition(nowNs) >= 149.5,
        )

        // Out-of-order stale pre-seek progress_tick (25.25s) arrives 40ms later -> MUST be dropped!
        nowNs += 40_000_000L
        sock.handleMessage("""{"event":"progress_tick","data":{"position_secs":25.25,"duration_secs":240.0,"is_paused":false}}""")
        assertTrue(
            "Must drop trailing pre-seek tick (25.25s)",
            sock.syncClock.currentPosition(nowNs) >= 149.5,
        )

        // Even a rogue stage_output_changed with 0.0 within the guard window MUST be dropped!
        nowNs += 50_000_000L
        sock.handleMessage(
            """{"event":"stage_output_changed","data":{"auto_view":{"source":"internal","status":"playing","title":"夜曲","position_secs":0.0,"duration_secs":240.0}}}""",
        )
        assertTrue(
            "Must drop stale 0.0 stage_output_changed",
            sock.syncClock.currentPosition(nowNs) >= 149.5,
        )

        // Converged server progress_tick arrives at 150.4s -> accepted seamlessly!
        nowNs += 300_000_000L
        sock.handleMessage("""{"event":"progress_tick","data":{"position_secs":150.4,"duration_secs":240.0,"is_paused":false}}""")
        assertEquals(150.4, sock.syncClock.currentPosition(nowNs), 0.35)
    }

    @Test
    fun controlSocket_replayToZeroDropsStaleHighTicks() {
        var nowNs = 20_000_000_000L
        val sock = createTestControlSocket { nowNs }
        seedPlayingSnapshot(sock, trackId = "trk_replay", durSecs = 200.0)
        sock.handleMessage("""{"event":"progress_tick","data":{"position_secs":120.0,"duration_secs":200.0,"is_paused":false}}""")
        assertEquals(120.0, sock.syncClock.currentPosition(nowNs), 0.1)

        // Tap Replay -> sendSeek(0.0)
        nowNs += 50_000_000L
        sock.sendReplay()
        assertEquals(0.0, sock.syncClock.currentPosition(nowNs), 0.1)

        // Trailing pre-replay tick (120.25s) must NOT snap progress forward
        nowNs += 80_000_000L
        sock.handleMessage("""{"event":"progress_tick","data":{"position_secs":120.25,"duration_secs":200.0,"is_paused":false}}""")
        assertTrue("Stale 120.25s tick after replay must be dropped", sock.syncClock.currentPosition(nowNs) < 1.0)

        // Server stage_output_changed(0.0) accepted cleanly
        nowNs += 40_000_000L
        sock.handleMessage(
            """{"event":"stage_output_changed","data":{"auto_view":{"source":"internal","status":"playing","title":"夜曲","position_secs":0.0,"duration_secs":200.0}}}""",
        )
        assertTrue(sock.syncClock.currentPosition(nowNs) < 1.0)
    }

    @Test
    fun controlSocket_midSongStageOutputChangedNeverResetsClockToZero() {
        var nowNs = 30_000_000_000L
        val sock = createTestControlSocket { nowNs }
        seedPlayingSnapshot(sock, trackId = "trk_mid", durSecs = 220.0)
        sock.handleMessage("""{"event":"progress_tick","data":{"position_secs":88.0,"duration_secs":220.0,"is_paused":false}}""")
        assertEquals(88.0, sock.syncClock.currentPosition(nowNs), 0.1)

        // Unrelated stage_output_changed arrives mid-song with position_secs = 0.0 (e.g., capture refresh)
        nowNs += 100_000_000L
        sock.handleMessage(
            """{"event":"stage_output_changed","data":{"auto_view":{"source":"internal","status":"playing","title":"夜曲","position_secs":0.0,"duration_secs":220.0}}}""",
        )
        assertTrue(
            "Mid-song stage_output_changed must never reset live clock back to 0.0",
            sock.syncClock.currentPosition(nowNs) >= 87.5,
        )
    }

    @Test
    fun controlSocket_trackChangeImmediatelyReleasesSeekGuard() {
        var nowNs = 40_000_000_000L
        val sock = createTestControlSocket { nowNs }
        seedPlayingSnapshot(sock, trackId = "trk_a", durSecs = 200.0)
        sock.sendSeek(140.0)
        assertEquals(140.0, sock.syncClock.currentPosition(nowNs), 0.1)

        // Immediately skip to next track while seek guard is still active
        nowNs += 50_000_000L
        sock.handleMessage(
            """{"event":"now_playing_changed","data":{"item":{"id":"trk_b","media":{"title":"晴天","artist":"周杰伦","duration_secs":269}},"effective_mode":"audio_only","position_secs":0.0,"duration_secs":269.0}}""",
        )
        assertEquals("trk_b", sock.clockTick.value?.trackKey)
        assertEquals(0.0, sock.syncClock.currentPosition(nowNs), 0.1)
    }

    @Test
    fun controlSocket_optimisticConfigGuardsPreventBounceBack() {
        var nowNs = 50_000_000_000L
        val sock = createTestControlSocket { nowNs }
        seedPlayingSnapshot(sock)

        // User drags volume to 0.82f and switches order to repeat_one + auto_play to audio_only_auto
        sock.sendVolume(0.82f)
        sock.sendMuted(true)
        sock.sendOrderMode("repeat_one")
        sock.sendAutoPlayMode("audio_only_auto")
        sock.sendGlobalVideoEnabled(false)

        val immediate = sock.snapshot.value!!.config
        assertEquals(0.82f, immediate.volume, 0.001f)
        assertTrue(immediate.muted)
        assertEquals("repeat_one", immediate.playOrderMode)
        assertEquals("audio_only_auto", immediate.diange.resolvedAutoPlayMode())
        assertFalse(immediate.globalVideoEnabled)

        // Stale server config_updated arrives 100ms later -> optimistic values must hold!
        nowNs += 100_000_000L
        sock.handleMessage(
            """{"event":"config_updated","data":{"volume":0.5,"muted":false,"play_order_mode":"sequential","global_video_enabled":true,"diange":{"auto_play_mode":"auto_all","manual_only_mode":false}}}""",
        )
        val guarded = sock.snapshot.value!!.config
        assertEquals(0.82f, guarded.volume, 0.001f)
        assertTrue(guarded.muted)
        assertEquals("repeat_one", guarded.playOrderMode)
        assertEquals("audio_only_auto", guarded.diange.resolvedAutoPlayMode())
        assertFalse(guarded.globalVideoEnabled)

        // After 600ms guard expires, authoritative server value is accepted
        nowNs += 600_000_000L
        sock.handleMessage(
            """{"event":"config_updated","data":{"volume":0.75,"muted":false,"play_order_mode":"shuffle","global_video_enabled":true,"diange":{"auto_play_mode":"manual_all","manual_only_mode":true}}}""",
        )
        val settled = sock.snapshot.value!!.config
        assertEquals(0.75f, settled.volume, 0.001f)
        assertFalse(settled.muted)
        assertEquals("shuffle", settled.playOrderMode)
        assertEquals("manual_all", settled.diange.resolvedAutoPlayMode())
        assertTrue(settled.globalVideoEnabled)
    }

    @Test
    fun studioFader_quantizationAndCoordinateMappingIsExact() {
        // Volume 0..1 with 0.01 step
        assertEquals(0f, quantizeFaderValue(-0.2f, 0f, 1f, 0.01f), 0.0001f)
        assertEquals(1f, quantizeFaderValue(1.3f, 0f, 1f, 0.01f), 0.0001f)
        assertEquals(0.68f, quantizeFaderValue(0.684f, 0f, 1f, 0.01f), 0.0001f)

        // Seek 0..240 with 0.5 step on 1024px wide fader with 12px padding
        val mid = xToFaderValue(x = 512f, widthPx = 1024f, padPx = 12f, min = 0f, max = 240f, step = 0.5f)
        assertEquals(120.0f, mid, 0.01f)
        val atLeftPad = xToFaderValue(x = 12f, widthPx = 1024f, padPx = 12f, min = 0f, max = 240f, step = 0.5f)
        assertEquals(0f, atLeftPad, 0.01f)
        val atRightPad = xToFaderValue(x = 1012f, widthPx = 1024f, padPx = 12f, min = 0f, max = 240f, step = 0.5f)
        assertEquals(240f, atRightPad, 0.01f)

        // Darkroom barCount 12..64 step 4
        assertEquals(32f, quantizeFaderValue(33.1f, 12f, 64f, 4f), 0.001f)
    }

    @Test
    fun rustProtocol_overlayAndControlContractsMatchBackendSerde() {
        val overlay = OverlayConfig(
            theme = "vinyl",
            boardTitle = "测试歌台",
        )
        val encoded = CantoJson.encodeToString(overlay)
        assertTrue(encoded.contains("\"board_title\":\"测试歌台\""))
        assertTrue(encoded.contains("\"cover_ambient_glow\":true"))
        assertTrue(encoded.contains("\"effect_style\":\"karaoke_sweep\""))
        assertTrue(encoded.contains("\"background_mode\":\"latent\""))
        assertTrue(encoded.contains("\"bar_count\":32"))
        // Rust u16 / u8 strict integer contract (must NOT serialize as 26.0 / 2.0 which causes HTTP 422!)
        assertTrue("marquee_speed must serialize as integer", encoded.contains("\"marquee_speed\":26,"))
        assertTrue("stroke_width must serialize as integer", encoded.contains("\"stroke_width\":2,"))

        val cfgEncoded = CantoJson.encodeToString(AppConfig(playOrderMode = "repeat_one"))
        assertTrue(cfgEncoded.contains("\"play_order_mode\":\"repeat_one\""))
        assertTrue(cfgEncoded.contains("\"global_video_enabled\":true"))
        assertTrue(cfgEncoded.contains("\"auto_play_mode\":\"auto_all\""))
    }
}
