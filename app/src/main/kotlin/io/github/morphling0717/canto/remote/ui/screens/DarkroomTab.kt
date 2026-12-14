package io.github.morphling0717.canto.remote.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.EffectModInfo
import io.github.morphling0717.canto.remote.core.model.OverlayConfig
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.ui.components.CANTO_FOLIA_PRESETS
import io.github.morphling0717.canto.remote.ui.components.DarkroomLiveMonitor
import io.github.morphling0717.canto.remote.ui.components.EffectArtSignature
import io.github.morphling0717.canto.remote.ui.components.StudioFader
import io.github.morphling0717.canto.remote.ui.components.parseHexColor
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SWATCH_COLORS = listOf(
    "#dfb05b", "#38bdf8", "#34d399", "#fb7185", "#c084fc", "#f97316", "#ffffff", "#e62e26",
)

@Composable
fun DarkroomTab(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    tabState: CantoTabStates,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()
    val channelListState = rememberLazyListState()

    val channel = tabState.darkroomChannel
    val monitorCollapsed = tabState.darkroomMonitorCollapsed
    val engineFilter = tabState.darkroomEngineFilter
    val hostFonts = tabState.darkroomHostFonts
    val effectMods = tabState.darkroomEffectMods
    var showFontPicker by remember { mutableStateOf(false) }
    var fontQuery by remember { mutableStateOf("") }

    val serverOverlay = snapshot?.config?.overlay ?: OverlayConfig()
    var draftOverlay by remember { mutableStateOf(serverOverlay) }
    var overlayHoldUntilMs by remember { mutableLongStateOf(0L) }
    var boardTitleDraft by remember(draftOverlay.boardTitle) { mutableStateOf(draftOverlay.boardTitle) }

    // Sync from server only when not actively dragging / committing (prevents live-drag snap-back!)
    LaunchedEffect(serverOverlay) {
        if (System.currentTimeMillis() >= overlayHoldUntilMs) {
            draftOverlay = serverOverlay
        }
    }

    LaunchedEffect(channel) {
        runCatching { channelListState.animateScrollToItem((channel - 1).coerceAtLeast(0)) }
    }

    LaunchedEffect(Unit) {
        if (tabState.darkroomEffectMods.isEmpty()) {
            runCatching { app.apiClient.fetchEffectMods(session) }
                .onSuccess { tabState.darkroomEffectMods = it }
        }
    }

    fun previewOverlay(transform: (OverlayConfig) -> OverlayConfig) {
        overlayHoldUntilMs = Long.MAX_VALUE
        draftOverlay = transform(draftOverlay)
    }

    fun commitOverlay(transform: (OverlayConfig) -> OverlayConfig) {
        val next = transform(draftOverlay)
        draftOverlay = next
        overlayHoldUntilMs = System.currentTimeMillis() + 650L
        app.controlSocket.patchSnapshot { s ->
            s.copy(config = s.config.copy(overlay = next))
        }
        scope.launch {
            runCatching { app.apiClient.updateOverlayConfig(session, next) }
                .onFailure { onToast(it.message ?: "OBS 配置同步失败") }
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.hairlineStrong,
        focusedTextColor = palette.inkPrimary,
        unfocusedTextColor = palette.inkPrimary,
        focusedContainerColor = palette.surface2,
        unfocusedContainerColor = palette.surface2,
        cursorColor = palette.accent,
    )

    val np = snapshot?.nowPlaying
    val output = snapshot?.stageOutput
    val isExt = output != null && output.source != "internal" && output.title.isNotBlank()
    val title = if (isExt) output?.title.orEmpty() else np?.item?.media?.title.orEmpty()
    val artist = if (isExt) output?.artist.orEmpty() else np?.item?.media?.artist.orEmpty()
    val lyricNow = if (isExt) output?.lyricNow?.now?.text.orEmpty() else np?.lyricNow?.now?.text.orEmpty()
    val lyricAux = if (isExt) output?.lyricTrans?.text.orEmpty() else np?.lyricTrans?.text.orEmpty()
    val coverUrl = app.resolveCoverUrl(if (isExt) output?.coverUrl else np?.item?.media?.cover?.url, 200)
    val globalOffset = snapshot?.config?.lyricOffsetMs ?: 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 172.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Global Darkroom Bar: OBS Video + Desktop Lyrics + Global Lyric Offset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ChipPill(
                    text = if (snapshot?.config?.globalVideoEnabled == true) "视频开" else "视频关",
                    active = snapshot?.config?.globalVideoEnabled == true,
                    onClick = {
                        app.haptics.detent()
                        app.controlSocket.sendGlobalVideoEnabled(!(snapshot?.config?.globalVideoEnabled ?: true))
                    },
                )
                ChipPill(
                    text = "桌面歌词",
                    active = false,
                    onClick = {
                        app.haptics.detent()
                        scope.launch {
                            runCatching { app.apiClient.toggleDesktopLyrics(session) }
                                .onSuccess { onToast("已切换主机桌面歌词窗口") }
                        }
                    },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("OBS偏移", color = palette.inkMuted, fontSize = 10.sp)
                StepChip("-50") {
                    app.haptics.tick()
                    scope.launch { runCatching { app.apiClient.setLyricOffset(session, globalOffset - 50) } }
                }
                Text(
                    text = "${if (globalOffset > 0) "+" else ""}${globalOffset}ms",
                    color = palette.accent,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                StepChip("+50") {
                    app.haptics.tick()
                    scope.launch { runCatching { app.apiClient.setLyricOffset(session, globalOffset + 50) } }
                }
            }
        }

        // 5-Channel Switcher (auto-centers smoothly on switch)
        val channels = listOf("CH-01 总板", "CH-02 视频", "CH-03 歌词", "CH-04 频谱", "CH-05 特效")
        LazyRow(
            state = channelListState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(channels) { idx, label ->
                ChipPill(
                    text = label,
                    active = channel == idx,
                    onClick = {
                        app.haptics.tick()
                        tabState.darkroomChannel = idx
                    },
                )
            }
        }

        // Live Miniature OBS Monitor (collapsible, updates at 120Hz while dragging GradingFader!)
        DarkroomLiveMonitor(
            channel = channel,
            overlay = draftOverlay,
            trackTitle = title,
            trackArtist = artist,
            lyricLine = lyricNow,
            lyricAux = lyricAux,
            coverUrl = coverUrl,
            spectrumSocket = app.spectrumSocket,
            collapsed = monitorCollapsed,
            onToggleCollapse = {
                app.haptics.tick()
                tabState.darkroomMonitorCollapsed = !monitorCollapsed
            },
        )

        // Channel Grading Console
        when (channel) {
            0 -> DarkroomCard("CH-01 点歌总板调色台") {
                Text("面板皮肤", color = palette.inkMuted, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((id, label) in listOf(
                        "glass" to "晨雾琉璃",
                        "vinyl" to "黑胶唱盘台",
                        "bar" to "演播流光带",
                        "firefly" to "星轨声景台",
                        "cyber" to "赛博战术仪",
                        "sakura" to "宣纸花笺",
                    )) {
                        ChipPill(label, draftOverlay.theme == id, {
                            app.haptics.tick()
                            app.controlSocket.sendSwitchBoardTheme(id)
                            commitOverlay { it.copy(theme = id) }
                        })
                    }
                }
                ColorSwatchStrip("主题强调色", draftOverlay.accentColor) { hex ->
                    app.haptics.tick(); commitOverlay { it.copy(accentColor = hex) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = boardTitleDraft,
                        onValueChange = { boardTitleDraft = it.take(32) },
                        placeholder = { Text("总板标题…", fontSize = 11.sp, color = palette.inkMuted) },
                        singleLine = true,
                        colors = fieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    )
                    ChipPill(
                        text = "应用标题",
                        active = boardTitleDraft != draftOverlay.boardTitle,
                        onClick = {
                            app.haptics.detent()
                            commitOverlay { it.copy(boardTitle = boardTitleDraft.trim().ifBlank { "歌匣 · 直播点歌台" }) }
                            onToast("已更新 OBS 总板标题")
                        },
                    )
                }
                GradingFader(
                    label = "不透明度",
                    value = draftOverlay.opacity.toFloat(),
                    range = 0.25f..1f,
                    step = 0.05f,
                    format = { "${(it * 100).roundToInt()}%" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(opacity = v.toDouble()) } },
                    onCommit = { v -> commitOverlay { it.copy(opacity = v.toDouble()) } },
                )
                GradingFader(
                    label = "卡片缩放",
                    value = draftOverlay.scale.toFloat(),
                    range = 0.6f..1.5f,
                    step = 0.05f,
                    format = { "${(it * 100).roundToInt()}%" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(scale = v.toDouble()) } },
                    onCommit = { v -> commitOverlay { it.copy(scale = v.toDouble()) } },
                )
                GradingFader(
                    label = "圆角半径",
                    value = draftOverlay.cornerRadius.toFloat(),
                    range = 0f..32f,
                    step = 2f,
                    format = { "${it.roundToInt()}px" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(cornerRadius = v.roundToInt()) } },
                    onCommit = { v -> commitOverlay { it.copy(cornerRadius = v.roundToInt()) } },
                )
                GradingFader(
                    label = "待播上限",
                    value = draftOverlay.maxVisibleQueue.toFloat(),
                    range = 1f..12f,
                    step = 1f,
                    format = { "${it.roundToInt()} 首" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(maxVisibleQueue = v.roundToInt()) } },
                    onCommit = { v -> commitOverlay { it.copy(maxVisibleQueue = v.roundToInt()) } },
                )
                GradingSwitch("显示内嵌歌词", draftOverlay.showLyrics) { c -> commitOverlay { it.copy(showLyrics = c) } }
                GradingSwitch("显示双语翻译", draftOverlay.showTranslation) { c -> commitOverlay { it.copy(showTranslation = c) } }
                GradingSwitch("显示待播队列", draftOverlay.showQueue) { c -> commitOverlay { it.copy(showQueue = c) } }
                GradingSwitch("封面环境辉光", draftOverlay.coverAmbientGlow) { c -> commitOverlay { it.copy(coverAmbientGlow = c) } }
                GradingSwitch("滚动跑马灯公告", draftOverlay.showMarquee) { c -> commitOverlay { it.copy(showMarquee = c) } }
                FontPickerButton(draftOverlay.fontFamily) {
                    scope.launch {
                        if (tabState.darkroomHostFonts.isEmpty()) {
                            runCatching { app.apiClient.fetchSystemFonts(session) }
                                .onSuccess { tabState.darkroomHostFonts = it }
                        }
                        showFontPicker = true
                    }
                }
            }

            1 -> DarkroomCard("CH-02 16:9 视频剧场调色台") {
                Text("视频框架主题", color = palette.inkMuted, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((id, label) in listOf(
                        "minimal" to "纯净无框",
                        "firefly" to "萤火微光",
                        "glass" to "极简毛玻璃",
                        "vinyl" to "黑胶暖调",
                        "cyber" to "赛博霓虹",
                        "sakura" to "樱花和风",
                    )) {
                        ChipPill(label, draftOverlay.video.theme == id, { app.haptics.tick(); commitOverlay { it.copy(video = it.video.copy(theme = id)) } })
                    }
                }
                ColorSwatchStrip("进度条与 HUD 主色", draftOverlay.video.accentColor) { hex ->
                    app.haptics.tick(); commitOverlay { it.copy(video = it.video.copy(accentColor = hex)) }
                }
                GradingFader(
                    label = "HUD 透明度",
                    value = draftOverlay.video.opacity.toFloat(),
                    range = 0.2f..1f,
                    step = 0.05f,
                    format = { "${(it * 100).roundToInt()}%" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(video = it.video.copy(opacity = v.toDouble())) } },
                    onCommit = { v -> commitOverlay { it.copy(video = it.video.copy(opacity = v.toDouble())) } },
                )
                GradingFader(
                    label = "视频圆角",
                    value = draftOverlay.video.cornerRadius.toFloat(),
                    range = 0f..32f,
                    step = 2f,
                    format = { "${it.roundToInt()}px" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(video = it.video.copy(cornerRadius = v.roundToInt())) } },
                    onCommit = { v -> commitOverlay { it.copy(video = it.video.copy(cornerRadius = v.roundToInt())) } },
                )
                GradingSwitch("铺满 16:9 画布", draftOverlay.video.fillCanvas) { c -> commitOverlay { it.copy(video = it.video.copy(fillCanvas = c)) } }
                GradingSwitch("显示曲目信息 HUD", draftOverlay.video.showHud) { c -> commitOverlay { it.copy(video = it.video.copy(showHud = c)) } }
                GradingSwitch("显示点歌人角标", draftOverlay.video.showRequester) { c -> commitOverlay { it.copy(video = it.video.copy(showRequester = c)) } }
                GradingSwitch("显示底部进度条", draftOverlay.video.showProgress) { c -> commitOverlay { it.copy(video = it.video.copy(showProgress = c)) } }
            }

            2 -> DarkroomCard("CH-03 独立歌词字幕调色台") {
                Text("扫光动效风格", color = palette.inkMuted, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((id, label) in listOf(
                        "karaoke_sweep" to "渐进扫光",
                        "spring_glow" to "弹跳发光",
                        "apple_depth" to "景深滚动",
                        "neon_stroke" to "霓虹描边",
                        "clean_broadcast" to "清晰字幕",
                    )) {
                        ChipPill(label, draftOverlay.lyrics.effectStyle == id, { app.haptics.tick(); commitOverlay { it.copy(lyrics = it.lyrics.copy(effectStyle = id)) } })
                    }
                }
                Text("底板皮肤", color = palette.inkMuted, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((id, label) in listOf(
                        "transparent" to "纯透明",
                        "pill" to "柔光胶囊",
                        "firefly" to "萤火微光",
                        "glass" to "毛玻璃",
                        "vinyl" to "黑胶暖调",
                        "cyber" to "赛博霓虹",
                        "sakura" to "樱花和风",
                    )) {
                        ChipPill(label, draftOverlay.lyrics.theme == id, { app.haptics.tick(); commitOverlay { it.copy(lyrics = it.lyrics.copy(theme = id)) } })
                    }
                }
                Text("字幕对齐", color = palette.inkMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((id, label) in listOf("left" to "左对齐", "center" to "居中", "right" to "右对齐")) {
                        ChipPill(label, draftOverlay.lyrics.align == id, { app.haptics.tick(); commitOverlay { it.copy(lyrics = it.lyrics.copy(align = id)) } }, Modifier.weight(1f))
                    }
                }
                ColorSwatchStrip("逐字高亮色", draftOverlay.lyrics.accentColor) { hex ->
                    app.haptics.tick(); commitOverlay { it.copy(lyrics = it.lyrics.copy(accentColor = hex)) }
                }
                GradingFader(
                    label = "歌词字号倍率",
                    value = draftOverlay.lyrics.fontScale.toFloat(),
                    range = 0.7f..2.0f,
                    step = 0.05f,
                    format = { "${(it * 100).roundToInt()}%" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(lyrics = it.lyrics.copy(fontScale = v.toDouble())) } },
                    onCommit = { v -> commitOverlay { it.copy(lyrics = it.lyrics.copy(fontScale = v.toDouble())) } },
                )
                GradingFader(
                    label = "字幕描边宽度",
                    value = draftOverlay.lyrics.strokeWidth.toFloat(),
                    range = 0f..6f,
                    step = 1f,
                    format = { "${it.roundToInt()}px" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(lyrics = it.lyrics.copy(strokeWidth = v.roundToInt())) } },
                    onCommit = { v -> commitOverlay { it.copy(lyrics = it.lyrics.copy(strokeWidth = v.roundToInt())) } },
                )
                GradingSwitch("显示上下句预览", draftOverlay.lyrics.showPrevNext) { c -> commitOverlay { it.copy(lyrics = it.lyrics.copy(showPrevNext = c)) } }
                GradingSwitch("显示中文翻译", draftOverlay.lyrics.showTranslation) { c -> commitOverlay { it.copy(lyrics = it.lyrics.copy(showTranslation = c)) } }
                GradingSwitch("显示罗马音", draftOverlay.lyrics.showRoma) { c -> commitOverlay { it.copy(lyrics = it.lyrics.copy(showRoma = c)) } }
                GradingSwitch("日语振假名 (Ruby)", draftOverlay.lyrics.showFurigana) { c -> commitOverlay { it.copy(lyrics = it.lyrics.copy(showFurigana = c)) } }
                GradingSwitch("当前句辉光", draftOverlay.lyrics.activeGlow) { c -> commitOverlay { it.copy(lyrics = it.lyrics.copy(activeGlow = c)) } }
            }

            3 -> DarkroomCard("CH-04 声波频谱调色台") {
                Text("波形样式", color = palette.inkMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((id, label) in listOf("mirror" to "镜像对波", "bars" to "经典柱状", "ring" to "环形声波", "wave" to "曲线流波")) {
                        ChipPill(label, draftOverlay.spectrum.style == id, { app.haptics.tick(); commitOverlay { it.copy(spectrum = it.spectrum.copy(style = id)) } }, Modifier.weight(1f))
                    }
                }
                Text("频谱底板皮肤", color = palette.inkMuted, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((id, label) in listOf(
                        "transparent" to "纯透明",
                        "firefly" to "萤火微光",
                        "glass" to "毛玻璃",
                        "cyber" to "赛博霓虹",
                        "sakura" to "樱花和风",
                    )) {
                        ChipPill(label, draftOverlay.spectrum.theme == id, { app.haptics.tick(); commitOverlay { it.copy(spectrum = it.spectrum.copy(theme = id)) } })
                    }
                }
                Text("染色模式", color = palette.inkMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((id, label) in listOf("accent" to "单色主调", "cover_auto" to "封面取色", "rainbow" to "虹彩光谱")) {
                        ChipPill(label, draftOverlay.spectrum.colorMode == id, { app.haptics.tick(); commitOverlay { it.copy(spectrum = it.spectrum.copy(colorMode = id)) } }, Modifier.weight(1f))
                    }
                }
                ColorSwatchStrip("主频段颜色", draftOverlay.spectrum.accentColor) { hex ->
                    app.haptics.tick(); commitOverlay { it.copy(spectrum = it.spectrum.copy(accentColor = hex)) }
                }
                ColorSwatchStrip("次频段颜色", draftOverlay.spectrum.secondaryColor) { hex ->
                    app.haptics.tick(); commitOverlay { it.copy(spectrum = it.spectrum.copy(secondaryColor = hex)) }
                }
                GradingFader(
                    label = "频段柱数量",
                    value = draftOverlay.spectrum.barCount.toFloat(),
                    range = 12f..64f,
                    step = 4f,
                    format = { "${it.roundToInt()} 柱" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(spectrum = it.spectrum.copy(barCount = v.roundToInt())) } },
                    onCommit = { v -> commitOverlay { it.copy(spectrum = it.spectrum.copy(barCount = v.roundToInt())) } },
                )
                GradingFader(
                    label = "律动灵敏度",
                    value = draftOverlay.spectrum.sensitivity.toFloat(),
                    range = 0.4f..2.2f,
                    step = 0.1f,
                    format = { "${String.format("%.1f", it)}x" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(spectrum = it.spectrum.copy(sensitivity = v.toDouble())) } },
                    onCommit = { v -> commitOverlay { it.copy(spectrum = it.spectrum.copy(sensitivity = v.toDouble())) } },
                )
                GradingSwitch("霓虹发光", draftOverlay.spectrum.glow) { c -> commitOverlay { it.copy(spectrum = it.spectrum.copy(glow = c)) } }
            }

            else -> DarkroomCard("CH-05 18 种 Folia 全屏舞台特效") {
                // Engine Filter
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((code, label) in listOf("ALL" to "全部 18", "DOM" to "DOM", "Canvas" to "Canvas", "Pixi" to "Pixi", "3D" to "3D")) {
                        ChipPill(label, engineFilter == code, { app.haptics.tick(); tabState.darkroomEngineFilter = code }, Modifier.weight(1f))
                    }
                }

                // 35mm Filmstrip Contact Sheet Selector
                val filteredPresets = remember(engineFilter) {
                    if (engineFilter == "ALL") CANTO_FOLIA_PRESETS else CANTO_FOLIA_PRESETS.filter { it.engine == engineFilter }
                }
                LazyRow(
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredPresets, key = { it.id }) { preset ->
                        val active = draftOverlay.effect.mode == preset.id
                        Column(
                            modifier = Modifier
                                .width(114.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) palette.accent.copy(alpha = 0.18f) else palette.surface2)
                                .border(if (active) 1.5.dp else 1.dp, if (active) palette.accent else palette.hairline, RoundedCornerShape(12.dp))
                                .clickable {
                                    app.haptics.detent()
                                    app.controlSocket.sendSwitchEffectMode(preset.id)
                                    commitOverlay { it.copy(effect = it.effect.copy(mode = preset.id)) }
                                }
                                .padding(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0A0D14)),
                            ) {
                                EffectArtSignature(
                                    presetId = preset.id,
                                    accent = Color(preset.accentHex),
                                    secondary = Color(preset.secondaryHex),
                                    animated = active,
                                    spectrumSocket = app.spectrumSocket,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Text(
                                    text = preset.engine,
                                    color = Color.White,
                                    fontSize = 8.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xAA000000))
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(preset.name, color = if (active) palette.accent else palette.inkPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(preset.enName, color = palette.inkMuted, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Background Atmosphere Mode
                Text("舞台背景着色器", color = palette.inkMuted, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((id, label) in listOf(
                        "latent" to "隐现流光",
                        "common" to "几何氛围",
                        "monet" to "莫奈油画",
                        "nomand" to "漫游抖动",
                        "sora" to "璀璨星空",
                    )) {
                        ChipPill(label, draftOverlay.effect.backgroundMode == id, {
                            app.haptics.tick()
                            commitOverlay { it.copy(effect = it.effect.copy(backgroundMode = id)) }
                        })
                    }
                }

                // Aspect Ratio Quick Matrix
                Text("特效画幅比例 (WYSIWYG)", color = palette.inkMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((label, dims) in listOf(
                        "16:9" to (1920 to 1080),
                        "9:16" to (1080 to 1920),
                        "1:1" to (1080 to 1080),
                        "4:3" to (1440 to 1080),
                        "21:9" to (2560 to 1080),
                    )) {
                        val active = draftOverlay.effect.width == dims.first && draftOverlay.effect.height == dims.second
                        ChipPill(
                            text = label,
                            active = active,
                            onClick = {
                                app.haptics.tick()
                                commitOverlay { it.copy(effect = it.effect.copy(width = dims.first, height = dims.second)) }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                GradingFader(
                    label = "音律爆发强度",
                    value = draftOverlay.effect.beatStrength.toFloat(),
                    range = 0f..2.2f,
                    step = 0.1f,
                    format = { "${String.format("%.1f", it)}x" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(effect = it.effect.copy(beatStrength = v.toDouble())) } },
                    onCommit = { v -> commitOverlay { it.copy(effect = it.effect.copy(beatStrength = v.toDouble())) } },
                )
                GradingFader(
                    label = "主歌词字号",
                    value = draftOverlay.effect.lyricsFontScale.toFloat(),
                    range = 0.6f..1.8f,
                    step = 0.05f,
                    format = { "${(it * 100).roundToInt()}%" },
                    haptics = app.haptics,
                    onPreview = { v -> previewOverlay { it.copy(effect = it.effect.copy(lyricsFontScale = v.toDouble())) } },
                    onCommit = { v -> commitOverlay { it.copy(effect = it.effect.copy(lyricsFontScale = v.toDouble())) } },
                )
                GradingSwitch("日间戏单配色 (Daylight)", draftOverlay.effect.isDaylight) { c -> commitOverlay { it.copy(effect = it.effect.copy(isDaylight = c)) } }
                GradingSwitch("透明底色 (叠加 OBS 画面)", draftOverlay.effect.transparent) { c -> commitOverlay { it.copy(effect = it.effect.copy(transparent = c)) } }
                GradingSwitch("音频频谱联动", draftOverlay.effect.audioReactive) { c -> commitOverlay { it.copy(effect = it.effect.copy(audioReactive = c)) } }
                GradingSwitch("静止省电模式", draftOverlay.effect.staticMode) { c -> commitOverlay { it.copy(effect = it.effect.copy(staticMode = c)) } }
                GradingSwitch("显示曲目信息角卡", draftOverlay.effect.showNowPlayingCard) { c -> commitOverlay { it.copy(effect = it.effect.copy(showNowPlayingCard = c)) } }

                if (effectMods.isNotEmpty()) {
                    Text("已安装主机自定义特效 Mod (${effectMods.size})", color = palette.inkMuted, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (mod in effectMods) {
                            val modMode = "mod:${mod.id}"
                            ChipPill(mod.name, draftOverlay.effect.mode == modMode, {
                                app.haptics.detent()
                                commitOverlay { it.copy(effect = it.effect.copy(mode = modMode)) }
                            })
                        }
                    }
                }
            }
        }
    }

    if (showFontPicker) {
        val filtered = remember(hostFonts, fontQuery) {
            val q = fontQuery.trim().lowercase()
            if (q.isEmpty()) hostFonts.take(60) else hostFonts.filter { it.lowercase().contains(q) }.take(60)
        }
        AlertDialog(
            onDismissRequest = { showFontPicker = false },
            containerColor = palette.surface1,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            title = { Text("选择主机系统字体", color = palette.inkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = fontQuery,
                        onValueChange = { fontQuery = it },
                        placeholder = { Text("搜索字体名…", color = palette.inkMuted) },
                        singleLine = true,
                        colors = fieldColors,
                    )
                    Column(
                        modifier = Modifier
                            .height(220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "默认系统字体",
                            color = palette.accent,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showFontPicker = false
                                    commitOverlay { it.copy(fontFamily = "") }
                                }
                                .padding(8.dp),
                        )
                        for (f in filtered) {
                            Text(
                                text = f,
                                color = palette.inkPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showFontPicker = false
                                        commitOverlay { it.copy(fontFamily = f) }
                                        onToast("已应用主机字体：$f")
                                    }
                                    .padding(8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFontPicker = false }) { Text("关闭", color = palette.accent) } },
        )
    }
}

@Composable
private fun DarkroomCard(title: String, content: @Composable () -> Unit) {
    val palette = LocalCantoPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surface1)
            .border(1.dp, palette.hairline, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun GradingFader(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    haptics: io.github.morphling0717.canto.remote.core.design.CantoHaptics,
    onPreview: (Float) -> Unit,
    onCommit: (Float) -> Unit,
) {
    val palette = LocalCantoPalette.current
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = palette.inkSecondary, fontSize = 11.sp)
            Text(format(value), color = palette.accent, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
        StudioFader(
            value = value,
            min = range.start,
            max = range.endInclusive,
            step = step,
            haptics = haptics,
            valueLabel = format,
            onValueChange = { onPreview(it) },
            onValueChangeFinished = { onCommit(it) },
        )
    }
}

@Composable
private fun GradingSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val palette = LocalCantoPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = palette.inkSecondary, fontSize = 12.sp)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = palette.textOnAccent, checkedTrackColor = palette.accent),
        )
    }
}

@Composable
private fun ColorSwatchStrip(label: String, currentHex: String, onSelect: (String) -> Unit) {
    val palette = LocalCantoPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = palette.inkMuted, fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (hex in SWATCH_COLORS) {
                val active = currentHex.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(hex, palette.accent))
                        .border(if (active) 2.5.dp else 1.dp, if (active) Color.White else palette.hairlineStrong, CircleShape)
                        .clickable { onSelect(hex) },
                )
            }
        }
    }
}

@Composable
private fun FontPickerButton(currentFont: String, onClick: () -> Unit) {
    val palette = LocalCantoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(palette.surface2)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("主机渲染字体", color = palette.inkSecondary, fontSize = 12.sp)
        Text(currentFont.ifBlank { "默认字体 ▾" }, color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun StepChip(text: String, onClick: () -> Unit) {
    val palette = LocalCantoPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(palette.surface2)
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Text(text, color = palette.inkPrimary, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}
