package io.github.morphling0717.canto.remote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.core.design.GyroTiltState
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.AudioDeviceInfo
import io.github.morphling0717.canto.remote.core.model.QueueItem
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.core.sync.KaraokeLayoutEngine
import io.github.morphling0717.canto.remote.ui.components.GyroPocketCase
import io.github.morphling0717.canto.remote.ui.components.OledVuMeter
import io.github.morphling0717.canto.remote.ui.components.StudioFader
import io.github.morphling0717.canto.remote.ui.components.SwipeableTrackRow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class StageSubTab(val label: String) {
    MAIN("主控"),
    QUEUE("队列"),
    TELETYPE("电传"),
    PATCHBAY("跳线"),
}

@Composable
fun StageTab(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    tabState: CantoTabStates,
    gyroTilt: GyroTiltState,
    ecoMode: Boolean,
    isForeground: Boolean,
    localLyricOffsetMs: Int,
    onNavigateToRequest: () -> Unit,
    onOpenTeleprompter: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val subTab = StageSubTab.entries.getOrElse(tabState.stageSubTabIndex) { StageSubTab.MAIN }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sub-tab segmented switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairline, RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (tab in StageSubTab.entries) {
                val selected = tab == subTab
                val badge = when (tab) {
                    StageSubTab.QUEUE -> snapshot?.queue?.size?.takeIf { it > 0 }?.toString()
                    StageSubTab.TELETYPE -> snapshot?.recentDanmaku?.size?.takeIf { it > 0 }?.toString()
                    else -> null
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) palette.accent else Color.Transparent)
                        .clickable {
                            app.haptics.tick()
                            tabState.stageSubTabIndex = tab.ordinal
                        }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (badge != null) "${tab.label} $badge" else tab.label,
                        color = if (selected) palette.textOnAccent else palette.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        when (subTab) {
            StageSubTab.MAIN -> StageMainDeck(
                app = app,
                session = session,
                snapshot = snapshot,
                gyroTilt = gyroTilt,
                ecoMode = ecoMode,
                isForeground = isForeground,
                localLyricOffsetMs = localLyricOffsetMs,
                onOpenTeleprompter = onOpenTeleprompter,
                onToast = onToast,
            )
            StageSubTab.QUEUE -> StageQueueDeck(
                app = app,
                session = session,
                snapshot = snapshot,
                tabState = tabState,
                onNavigateToRequest = onNavigateToRequest,
                onToast = onToast,
            )
            StageSubTab.TELETYPE -> StageTeletypeDeck(
                app = app,
                session = session,
                snapshot = snapshot,
                onToast = onToast,
            )
            StageSubTab.PATCHBAY -> StagePatchbayDeck(
                app = app,
                session = session,
                snapshot = snapshot,
                onToast = onToast,
            )
        }
    }
}

@Composable
private fun StageMainDeck(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    gyroTilt: GyroTiltState,
    ecoMode: Boolean,
    isForeground: Boolean,
    localLyricOffsetMs: Int,
    onOpenTeleprompter: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()

    val output = snapshot?.stageOutput
    val np = snapshot?.nowPlaying
    val isExternal = output != null && output.source != "internal" && output.title.isNotBlank()
    val isPlaying = if (isExternal) output?.status == "playing" else snapshot?.status == "playing"
    val title = if (isExternal) output?.title.orEmpty() else np?.item?.media?.title.orEmpty()
    val artist = if (isExternal) output?.artist.orEmpty() else np?.item?.media?.artist.orEmpty()
    val requester = if (isExternal) output?.requesterName else np?.item?.requester?.name?.takeIf { it.isNotBlank() }
    val rawCover = if (isExternal) output?.coverUrl else np?.item?.media?.cover?.url
    val coverUrl = app.resolveCoverUrl(rawCover, 500)
    val durationSecs = (if (isExternal) output?.durationSecs else np?.durationSecs)?.coerceAtLeast(0.0) ?: 0.0
    val lyrics = if (isExternal) output?.lyrics.orEmpty() else np?.lyrics.orEmpty()
    val isVideo = !isExternal && np?.effectiveMode == "video_stage"

    val serverVol = snapshot?.config?.volume ?: 0.5f
    val isMuted = snapshot?.config?.muted ?: false

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Signature 3D Gyroscope Vinyl Song-Box + Track Metadata
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(palette.surface1.copy(alpha = 0.86f))
                .border(1.dp, palette.hairlineStrong, RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GyroPocketCase(
                coverUrl = coverUrl,
                title = title,
                trackKey = if (isExternal) output?.trackKey.orEmpty() else np?.item?.id.orEmpty(),
                spineCode = if (isVideo) "BV-MV" else if (isExternal) "EXT-01" else "SIDE-A",
                isPlaying = isPlaying,
                isLoading = snapshot?.status == "loading",
                ecoMode = ecoMode,
                externalKind = if (isExternal) output?.source else null,
                gyroTilt = gyroTilt,
                sleeveHeight = 124.dp,
                onBitmapLoaded = { key, bmp ->
                    app.onHeroCoverBitmapLoaded(key, bmp)
                },
                onTap = {
                    app.haptics.detent()
                    onOpenTeleprompter()
                },
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = title.ifBlank { "等待演奏曲目" },
                color = palette.inkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = buildString {
                    append(artist.ifBlank { "歌匣无线遥控已就绪" })
                    if (!requester.isNullOrBlank()) append(" · 点歌: $requester")
                },
                color = palette.inkSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Live 120Hz OLED VU Meter & Oscilloscope (suspends in background!)
        OledVuMeter(
            spectrumSocket = app.spectrumSocket,
            isPlaying = isPlaying,
            ecoMode = ecoMode,
            suspended = !isForeground,
            measuredLufs = np?.measuredLufs,
        )

        // Clickable Live Karaoke Lyric Preview Strip (isolated clock ticker -> zero parent recomposition!)
        StageLiveLyricStrip(
            app = app,
            lyrics = lyrics,
            title = title,
            isForeground = isForeground,
            localLyricOffsetMs = localLyricOffsetMs,
            onOpenTeleprompter = onOpenTeleprompter,
        )

        // Transport + Seek + Volume Studio Console Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairlineStrong, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Isolated 120Hz Seek Fader (never recomposes parent or cancels gestures!)
            StageSeekFaderSection(
                app = app,
                durationSecs = durationSecs,
                isExternal = isExternal,
                isForeground = isForeground,
                localLyricOffsetMs = localLyricOffsetMs,
            )

            // Transport 4-button Core
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TransportSmallButton(
                    icon = Icons.Rounded.Replay,
                    label = "重播",
                    onClick = {
                        app.haptics.detent()
                        app.controlSocket.sendReplay()
                    },
                )
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable {
                            app.haptics.commit()
                            app.controlSocket.sendTogglePause()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = palette.textOnAccent,
                        modifier = Modifier.size(28.dp),
                    )
                }
                TransportSmallButton(
                    icon = Icons.Rounded.SkipNext,
                    label = "切歌",
                    onClick = {
                        app.haptics.detent()
                        app.controlSocket.sendPlayNext()
                    },
                )
                TransportSmallButton(
                    icon = Icons.Rounded.Stop,
                    label = "停止",
                    onClick = {
                        app.haptics.detent()
                        app.controlSocket.sendStop()
                    },
                )
            }

            // Smooth Throttled Host Volume Fader (zero lag, zero bounce-back!)
            StageVolumeFaderSection(
                app = app,
                serverVol = serverVol,
                isMuted = isMuted,
            )
        }

        // Conditional BV Video Rate / Quality / Resync Card
        if (isVideo) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surface1)
                    .border(1.dp, palette.sky.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "BV 影播控制 · ${np?.videoQualityLabel ?: "自动清晰度"}",
                        color = palette.sky,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "音画重同步",
                        color = palette.textOnAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.sky)
                            .clickable {
                                app.haptics.detent()
                                app.controlSocket.sendResyncVideo()
                                onToast("已触发视频音画重同步")
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (rate in listOf(0.75, 1.0, 1.25, 1.5, 2.0)) {
                        val active = kotlin.math.abs((snapshot?.config?.videoPlaybackRate ?: 1.0) - rate) < 0.05
                        ChipPill(
                            text = "${rate}x",
                            active = active,
                            onClick = {
                                app.haptics.tick()
                                scope.launch {
                                    runCatching { app.apiClient.setVideoRate(session, rate) }
                                        .onSuccess { onToast("倍速已切换为 ${rate}x") }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((code, label) in listOf("360p" to "360P", "480p" to "480P", "720p" to "720P", "1080p" to "1080P")) {
                        ChipPill(
                            text = label,
                            active = np?.videoQualityLabel?.contains(label, ignoreCase = true) == true,
                            onClick = {
                                app.haptics.tick()
                                scope.launch {
                                    runCatching { app.apiClient.setVideoQuality(session, code) }
                                        .onSuccess { onToast("清晰度切换中：$label") }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Order Mode & Auto-Play Mode Switchers
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("队列调度与演播模式", color = palette.inkMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            val curOrder = snapshot?.config?.playOrderMode ?: "sequential"
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((mode, label) in listOf("sequential" to "顺序播放", "shuffle" to "随机抽播", "repeat_one" to "单曲循环")) {
                    ChipPill(
                        text = label,
                        active = curOrder == mode,
                        onClick = {
                            app.haptics.tick()
                            app.controlSocket.sendOrderMode(mode)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            val curAuto = snapshot?.config?.diange?.resolvedAutoPlayMode() ?: "auto_all"
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((mode, label) in listOf("auto_all" to "全自动连播", "audio_only_auto" to "仅听歌连播", "manual_all" to "手动切歌")) {
                    ChipPill(
                        text = label,
                        active = curAuto == mode,
                        onClick = {
                            app.haptics.tick()
                            app.controlSocket.sendAutoPlayMode(mode)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun StageQueueDeck(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    tabState: CantoTabStates,
    onNavigateToRequest: () -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()
    val section = tabState.stageQueueSection
    val history = tabState.stageHistory
    var loadingHistory by remember { mutableStateOf(false) }

    fun reloadHistory() {
        scope.launch {
            loadingHistory = true
            runCatching { app.apiClient.fetchHistory(session).take(50) }
                .onSuccess { tabState.stageHistory = it }
            loadingHistory = false
        }
    }

    LaunchedEffect(section) {
        if (section == 2 && history.isEmpty()) {
            reloadHistory()
        }
    }

    val queue = snapshot?.queue.orEmpty()
    val albumQueue = snapshot?.albumQueue.orEmpty()

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChipPill("待播 ${queue.size}", section == 0, { app.haptics.tick(); tabState.stageQueueSection = 0 }, Modifier.weight(1f))
            ChipPill("专辑池 ${albumQueue.size}", section == 1, { app.haptics.tick(); tabState.stageQueueSection = 1 }, Modifier.weight(1f))
            ChipPill("已唱历史", section == 2, { app.haptics.tick(); tabState.stageQueueSection = 2; reloadHistory() }, Modifier.weight(1f))
        }

        when (section) {
            0 -> {
                if (queue.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("右滑顶置 · 左滑移除", color = palette.inkMuted, fontSize = 11.sp)
                        Text(
                            text = "清空待播",
                            color = palette.signalRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    app.haptics.warning()
                                    app.controlSocket.sendClearQueue()
                                    onToast("已清空待播队列")
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (queue.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surface1)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                                    .padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("当前待播队列为空，去「02 点播」点几首吧", color = palette.inkMuted, fontSize = 12.sp)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.accent)
                                        .clickable {
                                            app.haptics.detent()
                                            onNavigateToRequest()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                ) {
                                    Text("前往 02 点播", color = palette.textOnAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        itemsIndexed(queue, key = { _, item -> item.id }) { idx, item ->
                            SwipeableTrackRow(
                                haptics = app.haptics,
                                rightLabel = "顶置",
                                leftLabel = "移除",
                                onSwipeRight = {
                                    app.controlSocket.sendPromoteQueue(item.id)
                                    onToast("已顶置《${item.media.title}》")
                                },
                                onSwipeLeft = {
                                    app.controlSocket.sendRemoveQueue(item.id)
                                    onToast("已移除《${item.media.title}》")
                                },
                            ) {
                                QueueItemCard(
                                    index = idx + 1,
                                    item = item,
                                    coverUrl = app.resolveCoverUrl(item.media.cover.url, 200),
                                    onPlayNow = {
                                        app.haptics.commit()
                                        app.controlSocket.sendPlayQueueItem(item.id)
                                    },
                                    onPromote = {
                                        app.haptics.detent()
                                        app.controlSocket.sendPromoteQueue(item.id)
                                    },
                                    onMoveUp = if (idx > 0) {
                                        {
                                            app.haptics.tick()
                                            scope.launch {
                                                runCatching { app.apiClient.reorderQueue(session, idx, idx - 1) }
                                            }
                                        }
                                    } else null,
                                    onMoveDown = if (idx < queue.lastIndex) {
                                        {
                                            app.haptics.tick()
                                            scope.launch {
                                                runCatching { app.apiClient.reorderQueue(session, idx, idx + 1) }
                                            }
                                        }
                                    } else null,
                                    onToggleMode = {
                                        app.haptics.tick()
                                        scope.launch {
                                            runCatching { app.apiClient.toggleQueueMode(session, item.id) }
                                        }
                                    },
                                    onRemove = {
                                        app.haptics.warning()
                                        app.controlSocket.sendRemoveQueue(item.id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (albumQueue.isNotEmpty()) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                Text(
                                    text = "清空专辑池",
                                    color = palette.signalRed,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable {
                                            app.haptics.warning()
                                            app.controlSocket.sendClearAlbumQueue()
                                        }
                                        .padding(6.dp),
                                )
                            }
                        }
                        itemsIndexed(albumQueue, key = { _, it -> it.id }) { idx, item ->
                            QueueItemCard(
                                index = idx + 1,
                                item = item,
                                coverUrl = app.resolveCoverUrl(item.media.cover.url, 200),
                                onPlayNow = {
                                    app.haptics.commit()
                                    app.controlSocket.sendPlayQueueItem(item.id)
                                },
                                onPromote = null,
                                onMoveUp = null,
                                onMoveDown = null,
                                onToggleMode = null,
                                onRemove = {
                                    app.haptics.warning()
                                    app.controlSocket.sendRemoveQueue(item.id)
                                },
                            )
                        }
                    } else {
                        item { EmptyStageBox("当前无专辑整张点播池") }
                    }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 110.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (loadingHistory) {
                        item { EmptyStageBox("正在读取最近 50 首已唱记录…") }
                    } else if (history.isEmpty()) {
                        item { EmptyStageBox("暂无已唱历史记录") }
                    } else {
                        itemsIndexed(history, key = { i, it -> "${it.id}_$i" }) { idx, item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surface1)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = (idx + 1).toString().padStart(2, '0'),
                                    color = palette.inkMuted,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.width(22.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(item.media.title, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${item.media.artist} · 点歌人: ${item.requester.name.ifBlank { "未知" }}", color = palette.inkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    text = "再点",
                                    color = palette.textOnAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(palette.accent)
                                        .clickable {
                                            app.haptics.commit()
                                            scope.launch {
                                                runCatching { app.apiClient.enqueue(session, item.media, item.playbackMode, false) }
                                                    .onSuccess { onToast("已再次入队《${item.media.title}》") }
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StageTeletypeDeck(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()
    val danmaku = snapshot?.recentDanmaku.orEmpty().asReversed()
    var confirmBanUid by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (danmaku.isEmpty()) {
            item { EmptyStageBox("直播间电传弹幕流待命中，收到观众弹幕后将实时显示") }
        } else {
            itemsIndexed(danmaku, key = { i, d -> "${d.timestampMs}_${d.user.uid}_$i" }) { _, msg ->
                val confirming = confirmBanUid == msg.user.uid && msg.user.uid.isNotBlank()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (msg.scPriceCny != null) palette.accent.copy(alpha = 0.14f) else palette.surface1)
                        .border(
                            1.dp,
                            if (msg.scPriceCny != null) palette.accent else palette.hairline,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = msg.user.name.ifBlank { "观众" },
                                color = if (msg.user.isAnchor || msg.user.isAdmin) palette.accent else palette.sky,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (msg.scPriceCny != null) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "SC ¥${msg.scPriceCny.roundToInt()}",
                                    color = palette.textOnAccent,
                                    fontSize = 9.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(palette.accent)
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(msg.text, color = palette.inkPrimary, fontSize = 13.sp)
                    }
                    if (msg.user.uid.isNotBlank() && !msg.user.isAnchor) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (confirming) palette.signalRed else palette.surface2)
                                .clickable {
                                    if (!confirming) {
                                        app.haptics.tick()
                                        confirmBanUid = msg.user.uid
                                    } else {
                                        app.haptics.warning()
                                        confirmBanUid = null
                                        scope.launch {
                                            runCatching {
                                                app.apiClient.addBlacklist(session, "user_uid", msg.user.uid, "移动端快捷拉黑")
                                            }.onSuccess { onToast("已将 ${msg.user.name} 加入点歌黑名单") }
                                        }
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                        ) {
                            if (confirming) {
                                Text("确认拉黑", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Rounded.Block, contentDescription = "拉黑", tint = palette.inkMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StagePatchbayDeck(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<AudioDeviceInfo>>(emptyList()) }
    var loadingDevs by remember { mutableStateOf(false) }

    fun loadDevices() {
        scope.launch {
            loadingDevs = true
            runCatching { app.apiClient.fetchAudioDevices(session) }
                .onSuccess { devices = it }
            loadingDevs = false
        }
    }

    LaunchedEffect(Unit) { loadDevices() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Global OBS 16:9 Video Gate
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("全局 16:9 舞台视频通道", color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("开启后 BV/MV 曲目将在 OBS 视频源同步播放画面", color = palette.inkMuted, fontSize = 11.sp)
            }
            Switch(
                checked = snapshot?.config?.globalVideoEnabled ?: true,
                onCheckedChange = { enabled ->
                    app.haptics.detent()
                    app.controlSocket.sendGlobalVideoEnabled(enabled)
                },
                colors = SwitchDefaults.colors(checkedThumbColor = palette.textOnAccent, checkedTrackColor = palette.accent),
            )
        }

        // WASAPI Audio Output Selector
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Speaker, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("主机 WASAPI 音频路由", color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "刷新设备",
                    tint = palette.accent,
                    modifier = Modifier.size(18.dp).clickable { app.haptics.tick(); loadDevices() },
                )
            }
            val activeDev = snapshot?.config?.audioOutputDevice
            AudioDeviceRow("系统默认音频设备", activeDev.isNullOrBlank()) {
                app.haptics.detent()
                scope.launch {
                    runCatching { app.apiClient.setAudioDevice(session, null) }
                        .onSuccess { onToast("已切换至系统默认音频设备") }
                }
            }
            if (loadingDevs) {
                Text("正在枚举主机声卡…", color = palette.inkMuted, fontSize = 11.sp)
            } else {
                for (dev in devices) {
                    AudioDeviceRow(
                        label = dev.name + if (dev.isDefault) " (默认)" else "",
                        selected = activeDev == dev.name,
                    ) {
                        app.haptics.detent()
                        scope.launch {
                            runCatching { app.apiClient.setAudioDevice(session, dev.name) }
                                .onSuccess { onToast("音频路由切换：${dev.name}") }
                        }
                    }
                }
            }
        }

        // External Capture Source Status
        val capture = snapshot?.capture
        if (capture != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface1)
                    .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("当前活跃信源：${capture.activeSourceLabel}", color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                for (src in capture.sources) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surface2)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(src.label.ifBlank { src.id }, color = palette.inkPrimary, fontSize = 12.sp)
                        Text(
                            text = if (src.activeTitle != null) "${src.phase} · ${src.activeTitle}" else src.phase,
                            color = if (src.phase == "playing") palette.emerald else palette.inkMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Developer Priority Reset
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairlineStrong, RoundedCornerShape(12.dp))
                .clickable {
                    app.haptics.detent()
                    scope.launch {
                        runCatching { app.apiClient.resetDeveloperPriority(session) }
                            .onSuccess { onToast("已重置信源优先级与舞台状态") }
                    }
                }
                .padding(vertical = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("重置外部捕获优先级接管", color = palette.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun QueueItemCard(
    index: Int,
    item: QueueItem,
    coverUrl: String?,
    onPlayNow: () -> Unit,
    onPromote: (() -> Unit)?,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onToggleMode: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val palette = LocalCantoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surface1)
            .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
            .clickable { onPlayNow() }
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = index.toString().padStart(2, '0'),
            color = palette.accent,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(22.dp),
        )
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(palette.surface2),
        ) {
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(model = coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(item.media.title, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = "${item.media.artist} · ${item.requester.name.ifBlank { if (item.isIdle) "空闲曲目册" else "主机" }}",
                color = palette.inkSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onToggleMode != null) {
                QueueActionIcon(
                    icon = if (item.playbackMode == "video_stage") Icons.Rounded.Movie else Icons.Rounded.MusicNote,
                    desc = "切换音影模式",
                    tint = if (item.playbackMode == "video_stage") palette.sky else palette.inkMuted,
                    onClick = onToggleMode,
                )
            }
            if (onMoveUp != null) {
                QueueActionIcon(Icons.Rounded.ArrowUpward, "上移", palette.inkSecondary, onMoveUp)
            }
            if (onMoveDown != null) {
                QueueActionIcon(Icons.Rounded.ArrowDownward, "下移", palette.inkSecondary, onMoveDown)
            }
            if (onPromote != null) {
                QueueActionIcon(Icons.Rounded.VerticalAlignTop, "顶置", palette.accent, onPromote)
            }
            QueueActionIcon(Icons.Rounded.DeleteOutline, "移除", palette.signalRed.copy(alpha = 0.85f), onRemove)
        }
    }
}

@Composable
private fun QueueActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun TransportSmallButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalCantoPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = label, tint = palette.inkPrimary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = palette.inkMuted, fontSize = 10.sp)
    }
}

@Composable
private fun AudioDeviceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalCantoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent.copy(alpha = 0.16f) else palette.surface2)
            .border(1.dp, if (selected) palette.accent else palette.hairline, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = if (selected) palette.accent else palette.inkPrimary, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (selected) {
            Text("ACTIVE", color = palette.accent, fontSize = 9.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ChipPill(
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalCantoPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) palette.accent else palette.surface2)
            .border(1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (active) palette.textOnAccent else palette.inkSecondary,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun EmptyStageBox(message: String) {
    val palette = LocalCantoPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surface1)
            .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(message, color = palette.inkMuted, fontSize = 12.sp)
    }
}

fun formatMmSs(secs: Double): String {
    val total = secs.coerceAtLeast(0.0).toInt()
    val m = total / 60
    val s = total % 60
    return "${m.toString().padStart(2, '0')}:${s.toString().padStart(2, '0')}"
}

@Composable
private fun StageLiveLyricStrip(
    app: CantoApplication,
    lyrics: List<io.github.morphling0717.canto.remote.core.model.LyricsTrack>,
    title: String,
    isForeground: Boolean,
    localLyricOffsetMs: Int,
    onOpenTeleprompter: () -> Unit,
) {
    val palette = LocalCantoPalette.current
    var sampledPos by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(localLyricOffsetMs, title, isForeground) {
        if (!isForeground) return@LaunchedEffect
        while (true) {
            sampledPos = app.controlSocket.syncClock.sample(localLyricOffsetMs).toFloat()
            kotlinx.coroutines.delay(120L)
        }
    }

    val karaokeFrame = remember(lyrics, (sampledPos * 5f).roundToInt()) {
        KaraokeLayoutEngine.computeFrame(lyrics, sampledPos.toDouble())
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surface1)
            .border(1.dp, palette.accent.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
            .clickable {
                app.haptics.detent()
                onOpenTeleprompter()
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = karaokeFrame.activeLine?.text?.ifBlank { "♪ 间奏中…" }
                    ?: if (title.isBlank()) "空闲待机 · 点击进入 120Hz 全屏提词器" else "♪ 暂无同步歌词 · 点击打开提词器",
                color = palette.accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val aux = karaokeFrame.activeTrans ?: karaokeFrame.activeRoma ?: karaokeFrame.nextLines.firstOrNull()?.text
            if (!aux.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = aux,
                    color = palette.inkSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(palette.accent.copy(alpha = 0.16f))
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Fullscreen, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(3.dp))
                Text("提词器", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StageSeekFaderSection(
    app: CantoApplication,
    durationSecs: Double,
    isExternal: Boolean,
    isForeground: Boolean,
    localLyricOffsetMs: Int,
) {
    val palette = LocalCantoPalette.current
    var livePosSecs by remember { mutableFloatStateOf(0f) }
    var scrubbingPos by remember { mutableStateOf<Float?>(null) }

    LaunchedEffect(localLyricOffsetMs, isExternal, isForeground) {
        if (!isForeground) return@LaunchedEffect
        while (true) {
            livePosSecs = app.controlSocket.syncClock.sample(localLyricOffsetMs).toFloat()
            kotlinx.coroutines.delay(100L)
        }
    }

    val effectivePos = scrubbingPos ?: livePosSecs
    val maxSecs = durationSecs.toFloat().coerceAtLeast(1f)

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatMmSs(effectivePos.toDouble()),
                color = palette.accent,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { contentDescription = "canto_seek_time=${formatMmSs(effectivePos.toDouble())}" },
            )
            Text(
                text = if (isExternal) "外部捕获只读进度" else if (scrubbingPos != null) "松手即跳转" else "TIMECODE",
                color = if (scrubbingPos != null) palette.accent else palette.inkMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = formatMmSs(durationSecs),
                color = palette.inkSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.semantics { contentDescription = "canto_duration_time" },
            )
        }
        StudioFader(
            value = effectivePos.coerceIn(0f, maxSecs),
            min = 0f,
            max = maxSecs,
            step = 0.5f,
            enabled = !isExternal && durationSecs > 1.0,
            haptics = app.haptics,
            valueLabel = { formatMmSs(it.toDouble()) },
            onValueChange = { scrubbingPos = it },
            onValueChangeFinished = { target ->
                val safeTarget = if (durationSecs > 3.0) {
                    target.toDouble().coerceIn(0.0, durationSecs - 1.5)
                } else {
                    target.toDouble().coerceAtLeast(0.0)
                }
                scrubbingPos = null
                livePosSecs = safeTarget.toFloat()
                app.controlSocket.sendSeek(safeTarget)
            },
            modifier = Modifier.semantics { contentDescription = "canto_seek_fader" },
        )
    }
}

@Composable
private fun StageVolumeFaderSection(
    app: CantoApplication,
    serverVol: Float,
    isMuted: Boolean,
) {
    val palette = LocalCantoPalette.current
    var localVol by remember { mutableStateOf<Float?>(null) }
    var holdUntilMs by remember { mutableStateOf(0L) }
    var lastSendMs by remember { mutableStateOf(0L) }

    // Release optimistic hold once 450ms have elapsed after drag end
    LaunchedEffect(holdUntilMs) {
        if (holdUntilMs > 0L) {
            val wait = (holdUntilMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (wait > 0L) kotlinx.coroutines.delay(wait)
            if (System.currentTimeMillis() >= holdUntilMs) {
                localVol = null
            }
        }
    }

    val displayedVol = localVol ?: serverVol

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (isMuted) palette.signalRed.copy(alpha = 0.16f) else palette.surface2)
                .clickable {
                    app.haptics.detent()
                    app.controlSocket.sendMuted(!isMuted)
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = "静音切换",
                tint = if (isMuted) palette.signalRed else palette.accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        StudioFader(
            value = displayedVol,
            min = 0f,
            max = 1f,
            step = 0.01f,
            haptics = app.haptics,
            valueLabel = { "${(it * 100f).roundToInt()}%" },
            onValueChange = { v ->
                localVol = v
                holdUntilMs = Long.MAX_VALUE
                if (isMuted && v > 0f) {
                    app.controlSocket.sendMuted(false)
                }
                val now = System.currentTimeMillis()
                if (now - lastSendMs >= 45L) {
                    lastSendMs = now
                    app.controlSocket.sendVolume(v)
                }
            },
            onValueChangeFinished = { v ->
                localVol = v
                lastSendMs = System.currentTimeMillis()
                app.controlSocket.sendVolume(v)
                holdUntilMs = System.currentTimeMillis() + 500L
            },
            modifier = Modifier
                .weight(1f)
                .semantics { contentDescription = "canto_volume_fader" },
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "${(displayedVol * 100f).roundToInt()}%",
            color = palette.inkPrimary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(38.dp),
        )
    }
}
