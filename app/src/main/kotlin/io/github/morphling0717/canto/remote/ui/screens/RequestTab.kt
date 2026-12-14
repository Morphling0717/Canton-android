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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.MediaInfo
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.ui.components.ShortwaveDial
import io.github.morphling0717.canto.remote.ui.components.SwipeableTrackRow
import kotlinx.coroutines.launch

private val PLAYLIST_URL_REGEX = Regex(
    "(music\\.163\\.com|y\\.qq\\.com|bilibili\\.com/medialist|space\\.bilibili\\.com|b23\\.tv|playlist\\?id=)",
    RegexOption.IGNORE_CASE,
)

@Composable
fun RequestTab(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    tabState: CantoTabStates,
    onLaunchVinylFlight: (Offset, String?, Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val provider = tabState.requestProvider
    val query = tabState.requestQuery
    val results = tabState.requestResults
    val searchError = tabState.requestSearchError
    var searching by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    val playlists = snapshot?.savedPlaylists.orEmpty()
    val targetCrateId = tabState.requestTargetCrateId
        ?.takeIf { id -> playlists.any { it.id == id } }
        ?: snapshot?.activePlaylistId
        ?: playlists.firstOrNull()?.id

    val looksLikePlaylistLink = remember(query) { PLAYLIST_URL_REGEX.containsMatchIn(query.trim()) }

    fun performSearch(targetProvider: String = tabState.requestProvider) {
        val clean = tabState.requestQuery.trim()
        if (clean.isBlank()) return
        keyboardController?.hide()
        focusManager.clearFocus()
        scope.launch {
            searching = true
            tabState.requestSearchError = null
            runCatching {
                app.apiClient.search(session, targetProvider, clean, page = 1, size = 25)
            }.onSuccess {
                tabState.requestResults = it
                if (it.isEmpty()) tabState.requestSearchError = "未找到匹配曲目，可切换短波波段重试"
            }.onFailure { err ->
                tabState.requestSearchError = err.message ?: "搜索失败"
            }
            searching = false
        }
    }

    fun doEnqueue(media: MediaInfo, mode: String, playNow: Boolean, origin: Offset) {
        val cover = app.resolveCoverUrl(media.cover.url, 200)
        onLaunchVinylFlight(origin, cover, playNow)
        app.haptics.commit()
        scope.launch {
            runCatching {
                app.apiClient.enqueue(session, media, mode, playNow)
            }.onSuccess { ms ->
                onToast((if (playNow) "已插播" else "已入队") + "《${media.title}》 (${ms}ms)")
            }.onFailure { err ->
                app.haptics.warning()
                onToast(err.message ?: "点歌失败")
            }
        }
    }

    fun doCollect(media: MediaInfo) {
        val crate = playlists.firstOrNull { it.id == targetCrateId } ?: playlists.firstOrNull()
        if (crate == null) {
            onToast("请先在「03 曲目册」创建一个曲目册")
            return
        }
        app.haptics.detent()
        scope.launch {
            runCatching {
                app.apiClient.addMediaToPlaylist(session, crate.id, media)
                app.controlSocket.refreshSnapshot(force = true)
            }.onSuccess {
                onToast("已收入曲目册「${crate.name}」")
            }.onFailure { err ->
                onToast(err.message ?: "收藏失败")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Search Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { tabState.requestQuery = it },
                placeholder = { Text("搜歌名 / 歌手 / BV号 / 歌单链接", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.Clear,
                            contentDescription = "清空",
                            tint = palette.inkMuted,
                            modifier = Modifier.size(18.dp).clickable { tabState.requestQuery = "" },
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { performSearch() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.hairlineStrong,
                    focusedTextColor = palette.inkPrimary,
                    unfocusedTextColor = palette.inkPrimary,
                    focusedContainerColor = palette.surface1,
                    unfocusedContainerColor = palette.surface1,
                    cursorColor = palette.accent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .height(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent)
                    .clickable(enabled = !searching) {
                        app.haptics.detent()
                        performSearch()
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (searching) {
                    CircularProgressIndicator(color = palette.textOnAccent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Text("检索", color = palette.textOnAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Playlist Link Auto-Radar Banner
        if (looksLikePlaylistLink) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.accent.copy(alpha = 0.14f))
                    .border(1.dp, palette.accent, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Link, contentDescription = null, tint = palette.accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("雷达识别到外部歌单链接，可直接一键导入曲目册", color = palette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipPill(
                        text = if (importing) "导入中…" else "新建曲目册并导入",
                        active = true,
                        onClick = {
                            if (importing) return@ChipPill
                            app.haptics.commit()
                            scope.launch {
                                importing = true
                                runCatching {
                                    app.apiClient.importPlaylist(session, query.trim(), playlistId = null)
                                    app.controlSocket.refreshSnapshot(force = true)
                                }
                                    .onSuccess {
                                        onToast("外部歌单导入成功！")
                                        tabState.requestQuery = ""
                                    }
                                    .onFailure { onToast(it.message ?: "导入失败") }
                                importing = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    val selCrate = playlists.firstOrNull { it.id == targetCrateId }
                    if (selCrate != null) {
                        ChipPill(
                            text = "追加到「${selCrate.name}」",
                            active = false,
                            onClick = {
                                if (importing) return@ChipPill
                                app.haptics.commit()
                                scope.launch {
                                    importing = true
                                    runCatching {
                                        app.apiClient.importPlaylist(session, query.trim(), playlistId = selCrate.id)
                                        app.controlSocket.refreshSnapshot(force = true)
                                    }
                                        .onSuccess {
                                            onToast("已追加至「${selCrate.name}」")
                                            tabState.requestQuery = ""
                                        }
                                        .onFailure { onToast(it.message ?: "导入失败") }
                                    importing = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Signature 10-Source Shortwave Dial
        ShortwaveDial(
            selectedProvider = provider,
            onSelect = { next ->
                tabState.requestProvider = next
                if (tabState.requestQuery.isNotBlank()) performSearch(next)
            },
            haptics = app.haptics,
        )

        // Target Crate Selector Strip
        if (playlists.isNotEmpty()) {
            val activeCrate = playlists.firstOrNull { it.id == targetCrateId } ?: playlists.first()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("右滑入队 · 左滑插播", color = palette.inkMuted, fontSize = 10.sp)
                Text(
                    text = "收藏目标：${activeCrate.name} ▾",
                    color = palette.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            app.haptics.tick()
                            val idx = playlists.indexOfFirst { it.id == activeCrate.id }
                            tabState.requestTargetCrateId = playlists[(idx + 1) % playlists.size].id
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        // Results List
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 172.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!searchError.isNullOrBlank()) {
                item { EmptyStageBox(searchError!!) }
            } else if (results.isEmpty() && !searching) {
                item { EmptyStageBox("旋转上方短波调谐盘，输入关键词开始 10 源聚合点歌") }
            } else {
                itemsIndexed(results, key = { i, m -> "${m.meta.provider}_${m.meta.identifier}_$i" }) { _, media ->
                    val cover = app.resolveCoverUrl(media.cover.url, 200)
                    val isBvVideo = media.meta.provider == "bilibili-video" || media.mediaKind == "video"
                    var rowCenter by remember { mutableStateOf(Offset(400f, 600f)) }

                    SwipeableTrackRow(
                        haptics = app.haptics,
                        rightLabel = "入队",
                        leftLabel = "插播",
                        onSwipeRight = { doEnqueue(media, if (isBvVideo) "video_stage" else "audio_only", false, rowCenter) },
                        onSwipeLeft = { doEnqueue(media, if (isBvVideo) "video_stage" else "audio_only", true, rowCenter) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    val p = coords.positionInRoot()
                                    rowCenter = Offset(p.x + coords.size.width * 0.5f, p.y + coords.size.height * 0.5f)
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.surface1)
                                .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.surface2),
                            ) {
                                if (!cover.isNullOrBlank()) {
                                    AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(media.title, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = media.meta.provider.uppercase().ifBlank { "SRC" },
                                        color = if (isBvVideo) palette.sky else palette.accent,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = media.artist.ifBlank { "未知艺术家" } +
                                            (media.durationSecs?.let { " · ${formatMmSs(it.toDouble())}" } ?: ""),
                                        color = palette.inkSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (isBvVideo) {
                                    MiniActionBtn("音播", false) { doEnqueue(media, "audio_only", false, rowCenter) }
                                    MiniActionBtn("影播", true) { doEnqueue(media, "video_stage", false, rowCenter) }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.surface2)
                                            .clickable { doCollect(media) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = "收藏", tint = palette.inkSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.surface2)
                                            .clickable { doEnqueue(media, "audio_only", false, rowCenter) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "入队", tint = palette.accent, modifier = Modifier.size(18.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.accent)
                                            .clickable { doEnqueue(media, "audio_only", true, rowCenter) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "插播", tint = palette.textOnAccent, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniActionBtn(label: String, accentBg: Boolean, onClick: () -> Unit) {
    val palette = LocalCantoPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (accentBg) palette.sky else palette.surface2)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = if (accentBg) palette.textOnAccent else palette.inkPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
