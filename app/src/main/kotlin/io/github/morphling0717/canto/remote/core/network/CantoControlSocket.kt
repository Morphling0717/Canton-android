package io.github.morphling0717.canto.remote.core.network

import io.github.morphling0717.canto.remote.BuildConfig
import io.github.morphling0717.canto.remote.core.model.AppConfig
import io.github.morphling0717.canto.remote.core.model.CantoJson
import io.github.morphling0717.canto.remote.core.model.DanmakuMessage
import io.github.morphling0717.canto.remote.core.model.NowPlaying
import io.github.morphling0717.canto.remote.core.model.ProgressTickData
import io.github.morphling0717.canto.remote.core.model.QueueItem
import io.github.morphling0717.canto.remote.core.model.RawWsEnvelope
import io.github.morphling0717.canto.remote.core.model.StageOutputChangedData
import io.github.morphling0717.canto.remote.core.model.StageProgressTickData
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.core.model.SyncPongData
import io.github.morphling0717.canto.remote.core.model.ToastNotice
import io.github.morphling0717.canto.remote.core.sync.LyricSyncClock
import io.github.morphling0717.canto.remote.core.sync.NtpClockEstimator
import io.github.morphling0717.canto.remote.core.sync.RemoteClockTick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class RemoteConnState {
    UNPAIRED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    REVOKED,
}

data class DiagLogEntry(
    val timeMs: Long,
    val tag: String,
    val message: String,
)

/**
 * Full-featured `/ws/control` engine:
 * - Zero-recomposition separation between structural `snapshot` StateFlow and 4Hz `clockTick` / `LyricSyncClock`
 * - 3-sample NTP burst with >250ms outlier rejection & 2.5s quick-recalibration
 * - 3.5s zombie-socket watchdog
 * - Instant `Close(4001)` device revocation handling
 * - Automatic dual-radar DHCP IP self-healing on connection drop
 */
class CantoControlSocket(
    private val http: OkHttpClient,
    private val api: CantoApiClient,
    private val discovery: LanDiscoveryEngine?,
    private val scope: CoroutineScope,
    private val onSessionRelocated: (StoredHostSession) -> Unit,
    private val onDeviceRevoked: (String) -> Unit,
) {
    private val _connState = MutableStateFlow(RemoteConnState.UNPAIRED)
    val connState: StateFlow<RemoteConnState> = _connState.asStateFlow()

    private val _snapshot = MutableStateFlow<StageSnapshot?>(null)
    val snapshot: StateFlow<StageSnapshot?> = _snapshot.asStateFlow()

    private val _clockTick = MutableStateFlow<RemoteClockTick?>(null)
    val clockTick: StateFlow<RemoteClockTick?> = _clockTick.asStateFlow()

    private val _rttMs = MutableStateFlow<Long?>(null)
    val rttMs: StateFlow<Long?> = _rttMs.asStateFlow()

    private val _clockOffsetMs = MutableStateFlow(0L)
    val clockOffsetMs: StateFlow<Long> = _clockOffsetMs.asStateFlow()

    private val _toasts = MutableSharedFlow<ToastNotice>(extraBufferCapacity = 16)
    val toasts: SharedFlow<ToastNotice> = _toasts.asSharedFlow()

    private val _diagEntries = MutableStateFlow<List<DiagLogEntry>>(emptyList())
    val diagEntries: StateFlow<List<DiagLogEntry>> = _diagEntries.asStateFlow()

    val syncClock = LyricSyncClock()
    val ntp = NtpClockEstimator()

    /** Testable monotonic clock source (defaults to System.nanoTime). */
    internal var monoClockNs: () -> Long = { System.nanoTime() }

    val wsSeq = AtomicLong(0L)
    private val failCount = AtomicInteger(0)

    @Volatile
    private var currentSession: StoredHostSession? = null
    @Volatile
    private var socket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var syncLoopJob: Job? = null
    private var watchdogJob: Job? = null
    private var quickRecalJob: Job? = null

    fun logDiag(tag: String, msg: String) {
        val next = (_diagEntries.value + DiagLogEntry(System.currentTimeMillis(), tag, msg)).takeLast(40)
        _diagEntries.value = next
    }

    fun start(session: StoredHostSession) {
        currentSession = session
        failCount.set(0)
        connectInternal(session)
    }

    fun stop(nextState: RemoteConnState = RemoteConnState.UNPAIRED) {
        currentSession = null
        cancelBackgroundJobs()
        runCatching { socket?.close(1000, "client_stop") }
        socket = null
        syncClock.reset()
        _snapshot.value = null
        _clockTick.value = null
        _rttMs.value = null
        _connState.value = nextState
    }

    fun patchSnapshot(transform: (StageSnapshot) -> StageSnapshot) {
        val cur = _snapshot.value ?: return
        _snapshot.value = transform(cur)
    }

    fun sendCommand(jsonPayload: String): Boolean {
        return runCatching { socket?.send(jsonPayload) == true }.getOrDefault(false)
    }

    fun sendSimpleCmd(cmd: String): Boolean = sendCommand(buildJsonObject { put("cmd", cmd) }.toString())

    fun sendPlayNext(): Boolean = sendSimpleCmd("play_next")
    fun sendTogglePause(): Boolean = sendSimpleCmd("toggle_pause")
    fun sendPause(): Boolean = sendSimpleCmd("pause")
    fun sendResume(): Boolean = sendSimpleCmd("resume")
    fun sendStop(): Boolean = sendSimpleCmd("stop")
    fun sendResyncVideo(): Boolean = sendSimpleCmd("resync_video")
    fun sendClearQueue(): Boolean = sendSimpleCmd("clear_queue")
    fun sendClearAlbumQueue(): Boolean = sendSimpleCmd("clear_album_queue")
    fun sendToggleDesktopLyrics(): Boolean = sendSimpleCmd("toggle_desktop_lyrics")

    fun sendReplay(): Boolean {
        val ok = sendSeek(0.0)
        if (_snapshot.value?.status == "paused") {
            sendResume()
        }
        return ok
    }

    @Volatile
    private var seekGuardUntilMonoNs: Long = 0L
    @Volatile
    private var seekGuardStartedMonoNs: Long = 0L
    @Volatile
    private var seekGuardTargetSecs: Double = 0.0
    @Volatile
    private var seekGuardTrackKey: String? = null
    @Volatile
    private var seekGuardPlaying: Boolean = true
    @Volatile
    private var seekGuardRate: Double = 1.0

    @Volatile
    private var volumeGuardUntilNs: Long = 0L
    @Volatile
    private var volumeGuardTarget: Float = 0f
    @Volatile
    private var mutedGuardUntilNs: Long = 0L
    @Volatile
    private var mutedGuardTarget: Boolean = false
    @Volatile
    private var orderGuardUntilNs: Long = 0L
    @Volatile
    private var orderGuardTarget: String = ""
    @Volatile
    private var autoPlayGuardUntilNs: Long = 0L
    @Volatile
    private var autoPlayGuardTarget: String = ""
    @Volatile
    private var videoEnabledGuardUntilNs: Long = 0L
    @Volatile
    private var videoEnabledGuardTarget: Boolean = false

    fun sendVolume(volume: Float): Boolean {
        val clamped = volume.coerceIn(0f, 1f)
        volumeGuardTarget = clamped
        volumeGuardUntilNs = monoClockNs() + CONFIG_GUARD_DURATION_NS
        patchSnapshot { s -> s.copy(config = s.config.copy(volume = clamped)) }
        return sendCommand(
            buildJsonObject {
                put("cmd", "set_volume")
                put("volume", clamped)
            }.toString(),
        )
    }

    fun sendMuted(muted: Boolean): Boolean {
        mutedGuardTarget = muted
        mutedGuardUntilNs = monoClockNs() + CONFIG_GUARD_DURATION_NS
        patchSnapshot { s -> s.copy(config = s.config.copy(muted = muted)) }
        return sendCommand(
            buildJsonObject {
                put("cmd", "set_muted")
                put("muted", muted)
            }.toString(),
        )
    }

    fun sendSeek(secs: Double): Boolean {
        val target = secs.coerceAtLeast(0.0)
        val nowNs = monoClockNs()
        val snap = _snapshot.value
        val curTrackKey = snap?.nowPlaying?.item?.id ?: _clockTick.value?.trackKey
        seekGuardTrackKey = curTrackKey
        seekGuardTargetSecs = target
        seekGuardStartedMonoNs = nowNs
        seekGuardPlaying = snap?.status == "playing"
        seekGuardRate = if (snap?.nowPlaying?.effectiveMode == "video_stage") snap.config.videoPlaybackRate else 1.0
        seekGuardUntilMonoNs = nowNs + SEEK_GUARD_DURATION_NS
        debugLog("sendSeek target=$target track=$curTrackKey")
        logDiag("seek", "-> ${String.format("%.1f", target)}s")
        val estWallMs = ntp.estimatedServerNowMs()
        // Optimistically update snapshot positions too so subsequent structural events never carry stale 0.0
        patchSnapshot { s ->
            val np = s.nowPlaying?.copy(positionSecs = target, positionAtMs = estWallMs)
            val st = s.stageOutput?.let { out ->
                if (out.source == "internal") {
                    out.copy(positionSecs = target, positionAtMs = estWallMs)
                } else {
                    out
                }
            }
            s.copy(nowPlaying = np, stageOutput = st)
        }
        // Optimistically snap local PLL clock immediately so seek bar & lyrics never bounce during RTT
        val clk = _clockTick.value
        if (clk != null && !clk.isExternal) {
            pushClockTick(
                clk.copy(
                    positionSecs = target,
                    positionAtMs = estWallMs,
                ),
            )
        } else if (snap?.nowPlaying != null) {
            val np = snap.nowPlaying
            pushClockTick(
                RemoteClockTick(
                    trackKey = np.item.id,
                    isExternal = false,
                    status = snap.status,
                    positionSecs = target,
                    positionAtMs = estWallMs,
                    durationSecs = if (np.durationSecs > 0) np.durationSecs else (np.item.media.durationSecs?.toDouble() ?: 0.0),
                    playbackRate = if (np.effectiveMode == "video_stage") snap.config.videoPlaybackRate else 1.0,
                    lyricNow = np.lyricNow,
                    lyricTrans = np.lyricTrans,
                    lyricRoma = np.lyricRoma,
                ),
            )
        }
        return sendCommand(
            buildJsonObject {
                put("cmd", "seek")
                put("secs", target)
            }.toString(),
        )
    }

    fun sendOrderMode(mode: String): Boolean {
        orderGuardTarget = mode
        orderGuardUntilNs = monoClockNs() + CONFIG_GUARD_DURATION_NS
        patchSnapshot { s -> s.copy(config = s.config.copy(playOrderMode = mode)) }
        return sendCommand(
            buildJsonObject { put("cmd", "set_order_mode"); put("mode", mode) }.toString(),
        )
    }

    fun sendAutoPlayMode(mode: String): Boolean {
        autoPlayGuardTarget = mode
        autoPlayGuardUntilNs = monoClockNs() + CONFIG_GUARD_DURATION_NS
        patchSnapshot { s ->
            s.copy(
                config = s.config.copy(
                    diange = s.config.diange.copy(
                        autoPlayMode = mode,
                        manualOnlyMode = mode == "manual_all",
                    ),
                ),
            )
        }
        return sendCommand(
            buildJsonObject { put("cmd", "set_auto_play_mode"); put("mode", mode) }.toString(),
        )
    }

    fun sendGlobalVideoEnabled(enabled: Boolean): Boolean {
        videoEnabledGuardTarget = enabled
        videoEnabledGuardUntilNs = monoClockNs() + CONFIG_GUARD_DURATION_NS
        patchSnapshot { s -> s.copy(config = s.config.copy(globalVideoEnabled = enabled)) }
        return sendCommand(
            buildJsonObject { put("cmd", "set_global_video_enabled"); put("enabled", enabled) }.toString(),
        )
    }

    private fun clearSeekGuard() {
        seekGuardUntilMonoNs = 0L
        seekGuardStartedMonoNs = 0L
        seekGuardTrackKey = null
    }

    /**
     * Returns true if `incomingPos` should be accepted into `syncClock`, or false if it is a stale
     * pre-seek / stale-0.0 value arriving within the active post-seek guard window.
     * Converged ticks are accepted immediately without prematurely dropping the guard against
     * out-of-order stale frames still in flight during the 1.2s window.
     */
    internal fun shouldAcceptSeekPosition(trackKey: String?, incomingPos: Double): Boolean {
        val guardUntil = seekGuardUntilMonoNs
        if (guardUntil == 0L) return true
        if (trackKey != null && seekGuardTrackKey != null && trackKey != seekGuardTrackKey) {
            clearSeekGuard()
            return true
        }
        val nowNs = monoClockNs()
        if (nowNs >= guardUntil) {
            clearSeekGuard()
            return true
        }
        val elapsedSecs = if (seekGuardPlaying && seekGuardStartedMonoNs > 0L) {
            ((nowNs - seekGuardStartedMonoNs) / 1_000_000_000.0).coerceIn(0.0, 2.0) * seekGuardRate
        } else {
            0.0
        }
        val expectedPos = seekGuardTargetSecs + elapsedSecs
        if (kotlin.math.abs(incomingPos - expectedPos) <= 2.2) {
            return true
        }
        debugLog("dropped stale pos=$incomingPos expected=$expectedPos guardTarget=$seekGuardTargetSecs track=$trackKey")
        return false
    }

    private fun mergeOptimisticConfig(incoming: AppConfig): AppConfig {
        val nowNs = monoClockNs()
        var merged = incoming
        if (nowNs < volumeGuardUntilNs) {
            if (kotlin.math.abs(incoming.volume - volumeGuardTarget) <= 0.025f) {
                volumeGuardUntilNs = 0L
            } else {
                merged = merged.copy(volume = volumeGuardTarget)
            }
        }
        if (nowNs < mutedGuardUntilNs) {
            if (incoming.muted == mutedGuardTarget) {
                mutedGuardUntilNs = 0L
            } else {
                merged = merged.copy(muted = mutedGuardTarget)
            }
        }
        if (nowNs < orderGuardUntilNs) {
            if (incoming.playOrderMode == orderGuardTarget) {
                orderGuardUntilNs = 0L
            } else {
                merged = merged.copy(playOrderMode = orderGuardTarget)
            }
        }
        if (nowNs < autoPlayGuardUntilNs) {
            if (incoming.diange.resolvedAutoPlayMode() == autoPlayGuardTarget) {
                autoPlayGuardUntilNs = 0L
            } else {
                merged = merged.copy(
                    diange = merged.diange.copy(
                        autoPlayMode = autoPlayGuardTarget,
                        manualOnlyMode = autoPlayGuardTarget == "manual_all",
                    ),
                )
            }
        }
        if (nowNs < videoEnabledGuardUntilNs) {
            if (incoming.globalVideoEnabled == videoEnabledGuardTarget) {
                videoEnabledGuardUntilNs = 0L
            } else {
                merged = merged.copy(globalVideoEnabled = videoEnabledGuardTarget)
            }
        }
        return merged
    }

    private fun debugLog(msg: String) {
        if (BuildConfig.DEBUG) {
            runCatching { android.util.Log.d("CantoSeek", msg) }
        }
    }

    fun sendPromoteQueue(id: String): Boolean = sendCommand(
        buildJsonObject { put("cmd", "promote_queue"); put("id", id) }.toString(),
    )

    fun sendRemoveQueue(id: String): Boolean = sendCommand(
        buildJsonObject { put("cmd", "remove_queue"); put("id", id) }.toString(),
    )

    fun sendPlayQueueItem(id: String): Boolean = sendCommand(
        buildJsonObject { put("cmd", "play_queue_item"); put("id", id) }.toString(),
    )

    fun sendSwitchEffectMode(mode: String): Boolean = sendCommand(
        buildJsonObject { put("cmd", "switch_effect_mode"); put("mode", mode) }.toString(),
    )

    fun sendSwitchBoardTheme(theme: String): Boolean = sendCommand(
        buildJsonObject { put("cmd", "switch_board_theme"); put("theme", theme) }.toString(),
    )

    fun triggerSyncBurst() {
        val ws = socket ?: return
        ntp.startBurst()
        if (watchdogJob == null || watchdogJob?.isActive != true) {
            watchdogJob = scope.launch {
                delay(3500L)
                if (socket === ws) {
                    logDiag("ws", "3.5s sync_pong watchdog timeout -> reconnecting")
                    runCatching { ws.close(4008, "sync_watchdog_timeout") }
                }
            }
        }
        scope.launch {
            for (d in longArrayOf(0L, 180L, 420L)) {
                if (d > 0) delay(d)
                if (socket !== ws) break
                val ping = buildJsonObject {
                    put("cmd", "sync_ping")
                    put("client_ms", System.currentTimeMillis())
                }.toString()
                runCatching { ws.send(ping) }
            }
        }
    }

    fun onAppForeground() {
        val s = currentSession ?: return
        if (_connState.value == RemoteConnState.CONNECTED && socket != null) {
            triggerSyncBurst()
        } else if (_connState.value != RemoteConnState.REVOKED) {
            connectInternal(s)
        }
    }

    suspend fun refreshSnapshot(force: Boolean = false) {
        val s = currentSession ?: return
        val seqBefore = wsSeq.get()
        runCatching {
            val fresh = api.fetchSlimSnapshot(s)
            if (!force && wsSeq.get() != seqBefore) {
                logDiag("snap", "dropped stale HTTP snapshot")
                return@runCatching
            }
            val merged = fresh.copy(config = mergeOptimisticConfig(fresh.config))
            _snapshot.value = merged
            emitClockFromSnapshot(merged)
        }.onFailure { err ->
            if (err is UnauthorizedDeviceException) {
                handleRevoked("设备凭据已失效或被主机踢出，请重新扫码配对。")
            }
        }
    }

    private fun connectInternal(session: StoredHostSession) {
        cancelBackgroundJobs()
        runCatching { socket?.cancel() }
        _connState.value = if (_connState.value == RemoteConnState.CONNECTED) {
            RemoteConnState.RECONNECTING
        } else {
            RemoteConnState.CONNECTING
        }

        val encodedToken = URLEncoder.encode(session.deviceToken, StandardCharsets.UTF_8.name())
        val req = Request.Builder()
            .url("${session.wsBaseUrl}/ws/control?token=$encodedToken")
            .build()

        val ws = http.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (socket !== webSocket) return
                    failCount.set(0)
                    _connState.value = RemoteConnState.CONNECTED
                    logDiag("ws", "connected to ${session.activeHost}:${session.port}")
                    triggerSyncBurst()
                    syncLoopJob = scope.launch {
                        while (isActive && socket === webSocket) {
                            delay(12_000L)
                            triggerSyncBurst()
                        }
                    }
                    // Also seed raw config cache once asynchronously
                    scope.launch {
                        runCatching { api.fetchSlimSnapshot(session) }
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (socket !== webSocket) return
                    watchdogJob?.cancel()
                    watchdogJob = null
                    handleMessage(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    if (socket !== webSocket) return
                    webSocket.close(code, reason)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (socket !== webSocket) return
                    if (code == 4001 || reason.contains("revoked", ignoreCase = true)) {
                        handleRevoked("该手机已被主机移除信任授权，请重新扫码配对。")
                        return
                    }
                    scheduleReconnect()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (socket !== webSocket) return
                    if (response?.code == 401) {
                        handleRevoked("设备认证已失效，请重新扫码配对。")
                        return
                    }
                    logDiag("ws-err", t.message ?: "connection failed")
                    scheduleReconnect()
                }
            },
        )
        socket = ws
    }

    private fun handleRevoked(reason: String) {
        stop(RemoteConnState.REVOKED)
        logDiag("auth", "device revoked")
        onDeviceRevoked(reason)
    }

    private fun scheduleReconnect() {
        val s = currentSession ?: return
        if (_connState.value == RemoteConnState.REVOKED) return
        syncLoopJob?.cancel()
        watchdogJob?.cancel()
        _connState.value = RemoteConnState.RECONNECTING
        val attempt = failCount.incrementAndGet()
        val delayMs = (700L * (1L shl (attempt - 1).coerceAtMost(3))).coerceAtMost(5000L)

        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            // On >= 2 consecutive failures, run dual-radar UDP/mDNS discovery to self-heal DHCP IP changes!
            if (attempt >= 2) {
                logDiag("radar", "host unreachable -> dual-radar DHCP relocation...")
                val candidates = buildList {
                    add(s.mdnsHost)
                    addAll(s.lanIps)
                }
                val hosts = discovery?.scanOnce(candidates, s.port).orEmpty()
                val matched = hosts.firstOrNull { it.host != s.activeHost } ?: hosts.firstOrNull()
                if (matched != null && matched.host != s.activeHost) {
                    val relocated = s.copy(
                        activeHost = matched.host,
                        port = matched.port,
                        mdnsHost = matched.mdnsHost.ifBlank { s.mdnsHost },
                        lanIps = matched.lanIps.ifEmpty { s.lanIps },
                    )
                    currentSession = relocated
                    onSessionRelocated(relocated)
                    logDiag("radar", "relocated to ${relocated.activeHost}:${relocated.port}")
                    connectInternal(relocated)
                    return@launch
                }
            }
            delay(delayMs)
            currentSession?.let { connectInternal(it) }
        }
    }

    internal fun handleMessage(text: String) {
        val env = runCatching { CantoJson.decodeFromString<RawWsEnvelope>(text) }.getOrNull() ?: return
        val data = env.data ?: return

        when (env.event) {
            "sync_pong" -> {
                val d = runCatching { CantoJson.decodeFromJsonElement<SyncPongData>(data) }.getOrNull() ?: return
                val outcome = ntp.ingestPong(d.clientMs, d.serverMs, System.currentTimeMillis())
                _rttMs.value = outcome.rttMs
                _clockOffsetMs.value = outcome.offsetMs.toLong()
                if (outcome.needsQuickRecal) {
                    quickRecalJob?.cancel()
                    quickRecalJob = scope.launch {
                        delay(2500L)
                        triggerSyncBurst()
                    }
                }
                // Self-heal if server reports playing while local clock is stuck
                val cur = _clockTick.value
                if (d.playing && (cur == null || cur.status != "playing")) {
                    scope.launch { refreshSnapshot(force = false) }
                }
            }

            "snapshot" -> {
                wsSeq.incrementAndGet()
                val rawSnap = runCatching { CantoJson.decodeFromJsonElement<StageSnapshot>(data) }.getOrNull() ?: return
                runCatching {
                    (data as? JsonObject)?.get("config")?.jsonObject?.let { api.updateCachedRawConfig(it) }
                }
                val snap = rawSnap.copy(config = mergeOptimisticConfig(rawSnap.config))
                _snapshot.value = snap
                emitClockFromSnapshot(snap)
            }

            "status_changed" -> {
                wsSeq.incrementAndGet()
                val nextStatus = (data as? JsonPrimitive)?.content ?: return
                val cur = _snapshot.value ?: return
                val updated = cur.copy(status = nextStatus)
                _snapshot.value = updated
                val clk = _clockTick.value
                if (clk != null && !clk.isExternal) {
                    val nowPos = syncClock.currentPosition(monoClockNs())
                    pushClockTick(clk.copy(status = nextStatus, positionSecs = nowPos, positionAtMs = ntp.estimatedServerNowMs()))
                }
            }

            "now_playing_changed" -> {
                wsSeq.incrementAndGet()
                val np = runCatching {
                    if (data.toString() == "null") null else CantoJson.decodeFromJsonElement<NowPlaying>(data)
                }.getOrNull()
                val cur = _snapshot.value ?: return
                val prevId = cur.nowPlaying?.item?.id
                val trackSwitched = np?.item?.id != prevId
                if (trackSwitched) {
                    clearSeekGuard()
                }
                val nextStage = if (trackSwitched && cur.stageOutput?.source == "internal") {
                    cur.stageOutput.copy(
                        positionSecs = np?.positionSecs ?: 0.0,
                        durationSecs = np?.durationSecs ?: (np?.item?.media?.durationSecs?.toDouble() ?: 0.0),
                    )
                } else {
                    cur.stageOutput
                }
                val updated = cur.copy(nowPlaying = np, stageOutput = nextStage)
                _snapshot.value = updated
                emitClockFromSnapshot(updated)
            }

            "progress_tick" -> {
                val tick = runCatching { CantoJson.decodeFromJsonElement<ProgressTickData>(data) }.getOrNull() ?: return
                val cur = _snapshot.value ?: return
                val np = cur.nowPlaying ?: return
                val isExternal = cur.stageOutput != null && cur.stageOutput.source != "internal"
                if (isExternal) return
                if (!shouldAcceptSeekPosition(np.item.id, tick.positionSecs)) {
                    return
                }
                val status = if (tick.isPaused == true) "paused" else "playing"
                val rate = tick.playbackRate ?: (if (np.effectiveMode == "video_stage") cur.config.videoPlaybackRate else 1.0)
                pushClockTick(
                    RemoteClockTick(
                        trackKey = np.item.id,
                        isExternal = false,
                        status = status,
                        positionSecs = tick.positionSecs,
                        positionAtMs = tick.serverTsMs ?: ntp.estimatedServerNowMs(),
                        durationSecs = if (tick.durationSecs > 0) tick.durationSecs else np.durationSecs,
                        playbackRate = rate,
                        lyricNow = tick.lyricNow ?: _clockTick.value?.lyricNow,
                        lyricTrans = tick.lyricTrans ?: _clockTick.value?.lyricTrans,
                        lyricRoma = tick.lyricRoma ?: _clockTick.value?.lyricRoma,
                    ),
                )
            }

            "stage_output_changed" -> {
                wsSeq.incrementAndGet()
                val ev = runCatching { CantoJson.decodeFromJsonElement<StageOutputChangedData>(data) }.getOrNull() ?: return
                val cur = _snapshot.value ?: return
                val updated = cur.copy(
                    stageOutput = ev.autoView,
                    capture = ev.capture ?: cur.capture,
                )
                _snapshot.value = updated
                emitClockFromSnapshot(updated, fromStageOutputChanged = true)
            }

            "stage_progress_tick" -> {
                val tick = runCatching { CantoJson.decodeFromJsonElement<StageProgressTickData>(data) }.getOrNull() ?: return
                val stage = _snapshot.value?.stageOutput ?: return
                if (stage.source == "internal") return
                val status = if (tick.isPaused == true) "paused" else "playing"
                pushClockTick(
                    RemoteClockTick(
                        trackKey = "ext:${stage.sourceId}:${stage.trackKey}",
                        isExternal = true,
                        status = status,
                        positionSecs = tick.positionSecs,
                        positionAtMs = tick.serverTsMs ?: ntp.estimatedServerNowMs(),
                        durationSecs = if (tick.durationSecs > 0) tick.durationSecs else stage.durationSecs,
                        playbackRate = tick.playbackRate ?: stage.playbackRate,
                        lyricNow = tick.lyricNow ?: _clockTick.value?.lyricNow,
                        lyricTrans = tick.lyricTrans ?: _clockTick.value?.lyricTrans,
                        lyricRoma = tick.lyricRoma ?: _clockTick.value?.lyricRoma,
                    ),
                )
            }

            "queue_updated" -> {
                wsSeq.incrementAndGet()
                val queue = runCatching { CantoJson.decodeFromJsonElement<List<QueueItem>>(data) }.getOrNull() ?: return
                patchSnapshot { it.copy(queue = queue) }
            }

            "danmaku_received" -> {
                val msg = runCatching { CantoJson.decodeFromJsonElement<DanmakuMessage>(data) }.getOrNull() ?: return
                patchSnapshot { it.copy(recentDanmaku = (it.recentDanmaku + msg).takeLast(120)) }
            }

            "config_updated" -> {
                wsSeq.incrementAndGet()
                val cfg = runCatching { CantoJson.decodeFromJsonElement<AppConfig>(data) }.getOrNull() ?: return
                (data as? JsonObject)?.let { api.updateCachedRawConfig(it) }
                patchSnapshot { it.copy(config = mergeOptimisticConfig(cfg)) }
            }

            "video_seek" -> {
                val obj = data as? JsonObject ?: return
                val pos = (obj["position_secs"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return
                val clk = _clockTick.value ?: return
                if (!clk.isExternal && shouldAcceptSeekPosition(clk.trackKey, pos)) {
                    pushClockTick(clk.copy(positionSecs = pos, positionAtMs = ntp.estimatedServerNowMs()))
                }
            }

            "video_playback_rate_changed" -> {
                val rate = (data as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return
                patchSnapshot { it.copy(config = it.config.copy(videoPlaybackRate = rate)) }
            }

            "toast" -> {
                val notice = runCatching { CantoJson.decodeFromJsonElement<ToastNotice>(data) }.getOrNull() ?: return
                _toasts.tryEmit(notice)
            }
        }
    }

    private fun emitClockFromSnapshot(snap: StageSnapshot, fromStageOutputChanged: Boolean = false) {
        val stage = snap.stageOutput
        val isExternal = stage != null && stage.source != "internal"
        if (isExternal && stage != null) {
            pushClockTick(
                RemoteClockTick(
                    trackKey = "ext:${stage.sourceId}:${stage.trackKey}",
                    isExternal = true,
                    status = stage.status,
                    positionSecs = stage.positionSecs,
                    positionAtMs = if (stage.positionAtMs > 0) stage.positionAtMs else ntp.estimatedServerNowMs(),
                    durationSecs = stage.durationSecs,
                    playbackRate = stage.playbackRate,
                    lyricNow = stage.lyricNow,
                    lyricTrans = stage.lyricTrans,
                    lyricRoma = stage.lyricRoma,
                ),
            )
            return
        }
        val np = snap.nowPlaying
        val trackKey = np?.item?.id
        val existingClk = _clockTick.value
        val sameTrackAsClock = trackKey != null && existingClk != null && !existingClk.isExternal && existingClk.trackKey == trackKey
        val nowNs = monoClockNs()
        val currentLivePos = if (sameTrackAsClock) syncClock.currentPosition(nowNs) else null
        val stagePos = if (stage != null && stage.source == "internal") stage.positionSecs else null
        val npPos = np?.positionSecs

        // Desktop `nowPlaying.positionSecs` remains frozen at 0.0 for the whole song, whereas
        // `stage_output_changed` carries the live `stage.positionSecs`. Never overwrite a live
        // advancing same-track clock with a stale 0.0!
        val candidatePos = when {
            fromStageOutputChanged && stagePos != null && (stagePos > 0.05 || (currentLivePos ?: 0.0) <= 1.5) -> stagePos
            stagePos != null && stagePos > 0.05 -> stagePos
            npPos != null && npPos > 0.05 -> npPos
            currentLivePos != null && currentLivePos > 0.05 -> currentLivePos
            else -> stagePos ?: npPos ?: 0.0
        }

        val accepted = shouldAcceptSeekPosition(trackKey, candidatePos)
        val effectivePos = if (accepted) candidatePos else (currentLivePos ?: seekGuardTargetSecs)
        val effectivePosAtMs = when {
            !accepted -> ntp.estimatedServerNowMs()
            fromStageOutputChanged && stage != null && stage.positionAtMs > 0 -> stage.positionAtMs
            np != null && np.positionAtMs > 0 && candidatePos == npPos -> np.positionAtMs
            else -> ntp.estimatedServerNowMs()
        }
        val effectiveDur = when {
            stage != null && stage.source == "internal" && stage.durationSecs > 0 -> stage.durationSecs
            np != null && np.durationSecs > 0 -> np.durationSecs
            else -> np?.item?.media?.durationSecs?.toDouble() ?: (existingClk?.durationSecs ?: 0.0)
        }

        pushClockTick(
            RemoteClockTick(
                trackKey = trackKey,
                isExternal = false,
                status = if (fromStageOutputChanged && stage != null && stage.status.isNotBlank()) stage.status else snap.status,
                positionSecs = effectivePos,
                positionAtMs = effectivePosAtMs,
                durationSecs = effectiveDur,
                playbackRate = if (np?.effectiveMode == "video_stage") snap.config.videoPlaybackRate else 1.0,
                lyricNow = (if (fromStageOutputChanged) stage?.lyricNow else null) ?: existingClk?.takeIf { sameTrackAsClock }?.lyricNow ?: np?.lyricNow,
                lyricTrans = (if (fromStageOutputChanged) stage?.lyricTrans else null) ?: existingClk?.takeIf { sameTrackAsClock }?.lyricTrans ?: np?.lyricTrans,
                lyricRoma = (if (fromStageOutputChanged) stage?.lyricRoma else null) ?: existingClk?.takeIf { sameTrackAsClock }?.lyricRoma ?: np?.lyricRoma,
            ),
        )
    }

    private fun pushClockTick(tick: RemoteClockTick) {
        syncClock.ingestTick(
            trackKey = tick.trackKey,
            positionSecs = tick.positionSecs,
            positionAtMs = tick.positionAtMs,
            durationSecs = tick.durationSecs,
            playing = tick.status == "playing",
            rate = tick.playbackRate,
            nowMonoNs = monoClockNs(),
            estimatedServerWallMs = ntp.estimatedServerNowMs(),
        )
        _clockTick.value = tick
    }

    companion object {
        private const val SEEK_GUARD_DURATION_NS = 1_500_000_000L
        private const val CONFIG_GUARD_DURATION_NS = 550_000_000L
    }

    private fun cancelBackgroundJobs() {
        reconnectJob?.cancel()
        syncLoopJob?.cancel()
        watchdogJob?.cancel()
        quickRecalJob?.cancel()
        reconnectJob = null
        syncLoopJob = null
        watchdogJob = null
        quickRecalJob = null
    }
}
