package io.github.morphling0717.canto.remote.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.core.design.CantoFluidBackdrop
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.design.rememberGyroTiltState
import io.github.morphling0717.canto.remote.core.model.EffectModInfo
import io.github.morphling0717.canto.remote.core.model.MediaInfo
import io.github.morphling0717.canto.remote.core.model.QueueItem
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.core.network.RemoteConnState
import io.github.morphling0717.canto.remote.ui.components.CantoMainTab
import io.github.morphling0717.canto.remote.ui.components.FloatingGlassDockWithMiniTape
import io.github.morphling0717.canto.remote.ui.components.HardwareVolumeHud
import io.github.morphling0717.canto.remote.ui.components.InkWaveRippleOverlay
import io.github.morphling0717.canto.remote.ui.components.VinylFlightOverlay
import io.github.morphling0717.canto.remote.ui.components.VinylFlightRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Stable
class CantoTabStates {
    // 01 Stage
    var stageSubTabIndex by mutableIntStateOf(0)
    var stageQueueSection by mutableIntStateOf(0)
    var stageHistory by mutableStateOf<List<QueueItem>>(emptyList())

    // 02 Request
    var requestProvider by mutableStateOf("all")
    var requestQuery by mutableStateOf("")
    var requestResults by mutableStateOf<List<MediaInfo>>(emptyList())
    var requestSearchError by mutableStateOf<String?>(null)
    var requestTargetCrateId by mutableStateOf<String?>(null)

    // 03 Archive
    var archiveSelectedId by mutableStateOf<String?>(null)
    var archiveFilterText by mutableStateOf("")

    // 04 Darkroom
    var darkroomChannel by mutableIntStateOf(0)
    var darkroomMonitorCollapsed by mutableStateOf(false)
    var darkroomEngineFilter by mutableStateOf("ALL")
    var darkroomHostFonts by mutableStateOf<List<String>>(emptyList())
    var darkroomEffectMods by mutableStateOf<List<EffectModInfo>>(emptyList())
}

@Composable
fun MainShellScreen(
    app: CantoApplication,
    session: StoredHostSession,
    hwVolHudPulse: Long,
    hwVolLevel: Float,
    hwVolMuted: Boolean,
    onTeleprompterOpenChange: (Boolean) -> Unit = {},
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val saveableStateHolder = rememberSaveableStateHolder()
    val tabStates = remember(session.hostId) { CantoTabStates() }

    val prefs by app.prefs.collectAsState()
    val snapshot by app.controlSocket.snapshot.collectAsState()
    val clockTick by app.controlSocket.clockTick.collectAsState()
    val connState by app.controlSocket.connState.collectAsState()
    val rttMs by app.controlSocket.rttMs.collectAsState()
    val clockOffsetMs by app.controlSocket.clockOffsetMs.collectAsState()
    val coverPalette by app.coverPalette.collectAsState()
    val diagEntries by app.controlSocket.diagEntries.collectAsState()

    var activeTab by remember { mutableStateOf(CantoMainTab.STAGE) }
    var teleprompterOpen by remember { mutableStateOf(false) }
    var isAppForeground by remember { mutableStateOf(true) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var confirmUnpair by remember { mutableStateOf(false) }

    LaunchedEffect(teleprompterOpen) {
        onTeleprompterOpenChange(teleprompterOpen)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isAppForeground = true
                Lifecycle.Event.ON_STOP -> isAppForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 5-tap hidden diagnostics trigger
    var brandTapCount by remember { mutableIntStateOf(0) }
    var lastBrandTapMs by remember { mutableLongStateOf(0L) }
    var showDiagDialog by remember { mutableStateOf(false) }

    // Vinyl flight animation state
    var flights by remember { mutableStateOf<List<VinylFlightRequest>>(emptyList()) }
    var stageDockTarget by remember { mutableStateOf(Offset(140f, 1800f)) }
    var dockBouncePulse by remember { mutableIntStateOf(0) }

    // Ink-wave Nocturne <-> Playbill transition
    var inkWaveId by remember { mutableLongStateOf(0L) }
    var inkWaveOrigin by remember { mutableStateOf(Offset(700f, 120f)) }
    var themeBtnCenter by remember { mutableStateOf(Offset(700f, 120f)) }

    // Hardware volume HUD visibility
    var showHwVolHud by remember { mutableStateOf(false) }
    LaunchedEffect(hwVolHudPulse) {
        if (hwVolHudPulse > 0L) {
            showHwVolHud = true
            delay(1500L)
            showHwVolHud = false
        }
    }

    // Collect backend toasts
    LaunchedEffect(Unit) {
        app.controlSocket.toasts.collect { notice ->
            toastMessage = notice.title.ifBlank { notice.detail }
        }
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2400L)
            toastMessage = null
        }
    }

    LaunchedEffect(confirmUnpair) {
        if (confirmUnpair) {
            delay(3500L)
            confirmUnpair = false
        }
    }

    // Manage Spectrum WebSocket lifecycle (auto-suspends when backgrounded, Eco is on, or Teleprompter open)
    val needSpectrum = isAppForeground && !prefs.ecoMode && !teleprompterOpen &&
        (activeTab == CantoMainTab.STAGE || activeTab == CantoMainTab.DARKROOM)
    LaunchedEffect(session, needSpectrum) {
        app.spectrumSocket.setActive(session, needSpectrum)
    }
    DisposableEffect(Unit) {
        onDispose { app.spectrumSocket.setActive(null, false) }
    }

    val gyroTilt = rememberGyroTiltState(
        enabled = isAppForeground && !prefs.ecoMode && !teleprompterOpen && activeTab == CantoMainTab.STAGE,
    )

    val output = snapshot?.stageOutput
    val np = snapshot?.nowPlaying
    val isExt = output != null && output.source != "internal" && output.title.isNotBlank()
    val isPlaying = if (isExt) output?.status == "playing" else snapshot?.status == "playing"
    val trackTitle = if (isExt) output?.title.orEmpty() else np?.item?.media?.title.orEmpty()
    val liveLyric = clockTick?.lyricNow?.now?.text?.takeIf { it.isNotBlank() }
        ?: if (isExt) output?.lyricNow?.now?.text.orEmpty() else np?.lyricNow?.now?.text.orEmpty()
    val miniCover = app.resolveCoverUrl(if (isExt) output?.coverUrl else np?.item?.media?.cover?.url, 200)
    val totalDurSecs = (if (isExt) output?.durationSecs else np?.durationSecs)?.coerceAtLeast(0.0) ?: 0.0

    var miniProgressFraction by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(activeTab, isAppForeground, totalDurSecs, trackTitle) {
        if (activeTab == CantoMainTab.STAGE || !isAppForeground || totalDurSecs <= 0.5) return@LaunchedEffect
        while (true) {
            val pos = app.controlSocket.syncClock.sample(prefs.localLyricOffsetMs)
            miniProgressFraction = (pos / totalDurSecs).toFloat().coerceIn(0f, 1f)
            delay(250L)
        }
    }

    fun launchVinyl(start: Offset, cover: String?, isPlayNow: Boolean) {
        val id = System.nanoTime()
        flights = flights + VinylFlightRequest(id = id, start = start, coverUrl = cover, isPlayNow = isPlayNow)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 0: AGSL GPU Fluid Velvet / Playbill Paper Backdrop
        CantoFluidBackdrop(
            palette = palette,
            spectrumSocket = app.spectrumSocket,
            isPlaying = isPlaying,
            ecoMode = prefs.ecoMode,
            suspended = teleprompterOpen || !isAppForeground,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 1: Main App Chrome + Keep-Alive 4 Tabs
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // Compact Stagehouse Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Brand + Live Status Pill (5-tap opens Diagnostics)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            val now = System.currentTimeMillis()
                            if (now - lastBrandTapMs > 900L) brandTapCount = 1 else brandTapCount += 1
                            lastBrandTapMs = now
                            if (brandTapCount >= 5) {
                                brandTapCount = 0
                                app.haptics.commit()
                                showDiagDialog = true
                            }
                        },
                ) {
                    val dotColor = when (connState) {
                        RemoteConnState.CONNECTED -> palette.emerald
                        RemoteConnState.CONNECTING, RemoteConnState.RECONNECTING -> palette.accent
                        else -> palette.signalRed
                    }
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Spacer(Modifier.width(7.dp))
                    Column {
                        Text(
                            text = "歌匣 · ${session.hostId.ifBlank { "CANTO" }}",
                            color = palette.inkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when (connState) {
                                RemoteConnState.CONNECTED -> {
                                    val rttText = rttMs?.let { "${it}ms" } ?: "SYNC"
                                    "$rttText · ${session.activeHost}"
                                }
                                RemoteConnState.RECONNECTING -> "断线重连 & 雷达自愈中…"
                                RemoteConnState.CONNECTING -> "连接主机中…"
                                else -> "未连接"
                            },
                            color = palette.inkSecondary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable {
                                app.haptics.tick()
                                app.controlSocket.triggerSyncBurst()
                                toastMessage = "已触发局域网 NTP 时钟重校准"
                            },
                        )
                    }
                }

                // Right Quick Hardware Controls
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    HeaderIconButton(
                        icon = Icons.Rounded.Eco,
                        desc = "省电模式",
                        active = prefs.ecoMode,
                        onClick = {
                            app.haptics.tick()
                            val next = !prefs.ecoMode
                            app.updatePrefs { it.copy(ecoMode = next) }
                            toastMessage = if (next) "已开启省电模式 (暂停流体着色器与频谱)" else "已恢复 120Hz 全特效模式"
                        },
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.Bolt,
                        desc = "屏幕常亮",
                        active = prefs.wakeLockEnabled,
                        onClick = {
                            app.haptics.tick()
                            val next = !prefs.wakeLockEnabled
                            app.updatePrefs { it.copy(wakeLockEnabled = next) }
                            toastMessage = if (next) "已开启屏幕常亮" else "已关闭屏幕常亮"
                        },
                    )
                    HeaderIconButton(
                        icon = Icons.Rounded.Fullscreen,
                        desc = "120Hz 提词器",
                        active = false,
                        onClick = {
                            app.haptics.detent()
                            teleprompterOpen = true
                        },
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .onGloballyPositioned { coords ->
                                val p = coords.positionInRoot()
                                themeBtnCenter = Offset(p.x + coords.size.width * 0.5f, p.y + coords.size.height * 0.5f)
                            }
                            .clip(CircleShape)
                            .background(palette.surface1)
                            .border(1.dp, palette.hairlineStrong, CircleShape)
                            .clickable {
                                app.haptics.detent()
                                val targetPlaybill = !prefs.isPlaybillTheme
                                inkWaveOrigin = themeBtnCenter
                                inkWaveId = System.nanoTime()
                                app.updatePrefs { it.copy(isPlaybillTheme = targetPlaybill) }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (prefs.isPlaybillTheme) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                            contentDescription = "暗夜/戏单切换",
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (confirmUnpair) palette.signalRed else palette.surface1)
                            .border(1.dp, if (confirmUnpair) palette.signalRed else palette.hairlineStrong, CircleShape)
                            .clickable {
                                if (!confirmUnpair) {
                                    app.haptics.tick()
                                    confirmUnpair = true
                                } else {
                                    app.haptics.warning()
                                    confirmUnpair = false
                                    app.unpairAndDisconnect()
                                }
                            }
                            .padding(horizontal = if (confirmUnpair) 9.dp else 7.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (confirmUnpair) {
                            Text("确认解绑", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Rounded.LinkOff, contentDescription = "解绑", tint = palette.inkSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Tab Body with SaveableStateHolder + hoisted tab state preservation (zero lost queries/scroll!)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                saveableStateHolder.SaveableStateProvider(activeTab) {
                    when (activeTab) {
                        CantoMainTab.STAGE -> StageTab(
                            app = app,
                            session = session,
                            snapshot = snapshot,
                            tabState = tabStates,
                            gyroTilt = gyroTilt,
                            ecoMode = prefs.ecoMode,
                            isForeground = isAppForeground && !teleprompterOpen,
                            localLyricOffsetMs = prefs.localLyricOffsetMs,
                            onNavigateToRequest = { activeTab = CantoMainTab.REQUEST },
                            onOpenTeleprompter = { teleprompterOpen = true },
                            onToast = { toastMessage = it },
                        )
                        CantoMainTab.REQUEST -> RequestTab(
                            app = app,
                            session = session,
                            snapshot = snapshot,
                            tabState = tabStates,
                            onLaunchVinylFlight = ::launchVinyl,
                            onToast = { toastMessage = it },
                        )
                        CantoMainTab.ARCHIVE -> ArchiveTab(
                            app = app,
                            session = session,
                            snapshot = snapshot,
                            tabState = tabStates,
                            onLaunchVinylFlight = ::launchVinyl,
                            onToast = { toastMessage = it },
                        )
                        CantoMainTab.DARKROOM -> DarkroomTab(
                            app = app,
                            session = session,
                            snapshot = snapshot,
                            tabState = tabStates,
                            onToast = { toastMessage = it },
                        )
                    }
                }
            }
        }

        // Layer 2: Floating Frosted Glass 4-Tab Dock + MiniTapeStrip
        FloatingGlassDockWithMiniTape(
            activeTab = activeTab,
            onSelectTab = { activeTab = it },
            stageDockBouncePulse = dockBouncePulse,
            onStageDockTargetPositioned = { stageDockTarget = it },
            queueCount = snapshot?.queue?.size ?: 0,
            showMiniTape = activeTab != CantoMainTab.STAGE,
            trackTitle = trackTitle,
            liveLyricLine = liveLyric,
            coverUrl = miniCover,
            isPlaying = isPlaying,
            progressFraction = miniProgressFraction,
            onTogglePlay = { app.controlSocket.sendTogglePause() },
            onNext = { app.controlSocket.sendPlayNext() },
            onReplay = {
                app.controlSocket.sendReplay()
                toastMessage = "已重播当前曲目"
            },
            onOpenTeleprompter = { teleprompterOpen = true },
            haptics = app.haptics,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Layer 3: Cross-screen Bezier Flying Vinyl Overlay
        VinylFlightOverlay(
            flights = flights,
            target = stageDockTarget,
            onLanded = { id ->
                flights = flights.filterNot { it.id == id }
                dockBouncePulse += 1
                app.haptics.vinylLand()
            },
        )

        // Layer 4: Floating Hardware Volume Side OLED HUD
        HardwareVolumeHud(
            visible = showHwVolHud,
            volume = hwVolLevel,
            muted = hwVolMuted,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
        )

        // Layer 5: Floating Toast Capsule
        AnimatedVisibility(
            visible = !toastMessage.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp, start = 20.dp, end = 20.dp),
        ) {
            Text(
                text = toastMessage.orEmpty(),
                color = palette.textOnAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        // Layer 6: Nocturne <-> Playbill Finger Ink-Wave Ripple
        InkWaveRippleOverlay(
            triggerId = inkWaveId,
            origin = inkWaveOrigin,
            targetIsPlaybill = prefs.isPlaybillTheme,
        )

        // Layer 7: Fullscreen 120Hz Native Canvas Teleprompter
        if (teleprompterOpen) {
            TeleprompterScreen(
                app = app,
                snapshot = snapshot,
                prefs = prefs,
                onClose = { teleprompterOpen = false },
            )
        }
    }

    // 5-Tap Hidden Diagnostic & Hardware Settings Dialog
    if (showDiagDialog) {
        AlertDialog(
            onDismissRequest = { showDiagDialog = false },
            containerColor = palette.surface1,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            title = { Text("歌匣无线工程诊断台", color = palette.inkPrimary) },
            text = {
                Column(
                    modifier = Modifier
                        .height(320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "主机：${session.hostId} (${session.activeHost}:${session.port})\n" +
                            "连接：${connState.name} · RTT=${rttMs ?: "-"}ms · NTP偏移=${clockOffsetMs}ms\n" +
                            "最近点歌延迟：${app.apiClient.lastEnqueueMs ?: "-"}ms\n" +
                            "OKLab 主色：${coverPalette?.hex ?: "默认流萤金"}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("实体音量键遥控主机音量", fontSize = 12.sp)
                        Switch(
                            checked = prefs.hardwareVolumeControl,
                            onCheckedChange = { enabled ->
                                app.updatePrefs { it.copy(hardwareVolumeControl = enabled) }
                            },
                        )
                    }
                    Text("最近事件流 (${diagEntries.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    for (entry in diagEntries.asReversed().take(15)) {
                        Text(
                            text = "[${entry.tag}] ${entry.message}",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            val payload = buildJsonObject {
                                put("client", "canto-android-native")
                                put("host", session.activeHost)
                                put("conn_state", connState.name)
                                put("rtt_ms", rttMs ?: -1L)
                                put("ntp_offset_ms", clockOffsetMs)
                                put("last_enqueue_ms", app.apiClient.lastEnqueueMs ?: -1L)
                                put("oklab_hex", coverPalette?.hex ?: "")
                            }
                            runCatching { app.apiClient.uploadDiagnostics(session, payload) }
                                .onSuccess { toastMessage = "诊断报告已上报至主机日志" }
                                .onFailure { toastMessage = "上报失败：${it.message}" }
                        }
                    },
                ) { Text("上报主机") }
            },
            dismissButton = {
                TextButton(onClick = { showDiagDialog = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
private fun HeaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalCantoPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (active) palette.accent else palette.surface1)
            .border(1.dp, if (active) palette.accent else palette.hairlineStrong, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (active) palette.textOnAccent else palette.inkSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}
