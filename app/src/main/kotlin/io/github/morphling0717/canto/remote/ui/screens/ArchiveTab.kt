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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.morphling0717.canto.remote.CantoApplication
import io.github.morphling0717.canto.remote.core.design.LocalCantoPalette
import io.github.morphling0717.canto.remote.core.model.StageSnapshot
import io.github.morphling0717.canto.remote.core.model.StoredHostSession
import io.github.morphling0717.canto.remote.ui.components.SwipeableTrackRow
import io.github.morphling0717.canto.remote.ui.components.VinylCrateShelf
import kotlinx.coroutines.launch

@Composable
fun ArchiveTab(
    app: CantoApplication,
    session: StoredHostSession,
    snapshot: StageSnapshot?,
    tabState: CantoTabStates,
    onLaunchVinylFlight: (Offset, String?, Boolean) -> Unit,
    onToast: (String) -> Unit,
) {
    val palette = LocalCantoPalette.current
    val scope = rememberCoroutineScope()

    val playlists = snapshot?.savedPlaylists.orEmpty()
    val activeIdleId = snapshot?.activePlaylistId
    val useIdlePlaylist = snapshot?.config?.useIdlePlaylist ?: true

    var showCreateDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var dialogText by remember { mutableStateOf("") }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var busySync by remember { mutableStateOf(false) }

    LaunchedEffect(playlists, activeIdleId) {
        if (tabState.archiveSelectedId == null || playlists.none { it.id == tabState.archiveSelectedId }) {
            tabState.archiveSelectedId = activeIdleId ?: playlists.firstOrNull()?.id
        }
    }

    val currentCrate = playlists.firstOrNull { it.id == tabState.archiveSelectedId } ?: playlists.firstOrNull()
    val filterText = tabState.archiveFilterText
    val filteredItems = remember(currentCrate?.items, filterText) {
        val q = filterText.trim().lowercase()
        val list = currentCrate?.items.orEmpty()
        if (q.isEmpty()) list
        else list.filter {
            it.media.title.lowercase().contains(q) || it.media.artist.lowercase().contains(q)
        }
    }

    val themedFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = palette.accent,
        unfocusedBorderColor = palette.hairlineStrong,
        focusedTextColor = palette.inkPrimary,
        unfocusedTextColor = palette.inkPrimary,
        focusedContainerColor = palette.surface2,
        unfocusedContainerColor = palette.surface2,
        focusedLabelColor = palette.accent,
        unfocusedLabelColor = palette.inkMuted,
        cursorColor = palette.accent,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Idle Autoplay & NetEase Daily Sync Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surface1)
                .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(
                    checked = useIdlePlaylist,
                    onCheckedChange = { enabled ->
                        app.haptics.detent()
                        app.controlSocket.patchSnapshot { s ->
                            s.copy(config = s.config.copy(useIdlePlaylist = enabled))
                        }
                        scope.launch {
                            runCatching { app.apiClient.updateUseIdlePlaylist(session, enabled) }
                                .onSuccess { onToast(if (enabled) "已开启空闲自动轮播" else "已关闭空闲自动轮播") }
                                .onFailure { onToast(it.message ?: "切换失败") }
                        }
                    },
                    colors = SwitchDefaults.colors(checkedThumbColor = palette.textOnAccent, checkedTrackColor = palette.accent),
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("空闲自动轮播", color = palette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("队列唱完时自动补播曲目册", color = palette.inkMuted, fontSize = 10.sp)
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.accent.copy(alpha = 0.16f))
                    .clickable(enabled = !busySync) {
                        app.haptics.detent()
                        scope.launch {
                            busySync = true
                            runCatching {
                                app.apiClient.syncNetEaseDaily(session)
                                app.controlSocket.refreshSnapshot(force = true)
                            }
                                .onSuccess { onToast("已同步网易云每日推荐歌单") }
                                .onFailure { onToast(it.message ?: "日推同步失败") }
                            busySync = false
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (busySync) "同步中…" else "网易日推", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Signature 3D Perspective Vinyl Crate Shelf
        VinylCrateShelf(
            playlists = playlists,
            selectedId = currentCrate?.id,
            activeIdleId = activeIdleId,
            resolveCover = { app.resolveCoverUrl(it, 200) },
            onSelect = {
                tabState.archiveSelectedId = it.id
                confirmDeleteId = null
            },
            onCreateClick = {
                dialogText = ""
                showCreateDialog = true
            },
            haptics = app.haptics,
        )

        // Selected Crate Action Toolbar
        if (currentCrate != null) {
            val isIdleActive = currentCrate.id == activeIdleId
            val confirmingDel = confirmDeleteId == currentCrate.id
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surface1)
                    .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(currentCrate.name, color = palette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "${currentCrate.items.size} 首曲目" + if (isIdleActive) " · 当前空闲源" else "",
                            color = if (isIdleActive) palette.accent else palette.inkMuted,
                            fontSize = 11.sp,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!isIdleActive) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.accent)
                                    .clickable {
                                        app.haptics.commit()
                                        scope.launch {
                                            runCatching {
                                                app.apiClient.activatePlaylist(session, currentCrate.id)
                                                app.controlSocket.refreshSnapshot(force = true)
                                            }
                                                .onSuccess { onToast("已将「${currentCrate.name}」设为空闲轮播源") }
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.RadioButtonChecked, contentDescription = null, tint = palette.textOnAccent, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("设为空闲源", color = palette.textOnAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.surface2)
                                .clickable {
                                    app.haptics.tick()
                                    dialogText = currentCrate.name
                                    showRenameDialog = true
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "重命名", tint = palette.inkSecondary, modifier = Modifier.size(15.dp))
                        }
                        if (!currentCrate.sourceUri.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.surface2)
                                    .clickable {
                                        app.haptics.detent()
                                        scope.launch {
                                            runCatching {
                                                app.apiClient.refreshPlaylist(session, currentCrate.id)
                                                app.controlSocket.refreshSnapshot(force = true)
                                            }
                                                .onSuccess { onToast("已刷新外部歌单源") }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "刷新外部源", tint = palette.accent, modifier = Modifier.size(16.dp))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (confirmingDel) palette.signalRed else palette.surface2)
                                .clickable {
                                    if (!confirmingDel) {
                                        app.haptics.tick()
                                        confirmDeleteId = currentCrate.id
                                    } else {
                                        app.haptics.warning()
                                        val delId = currentCrate.id
                                        confirmDeleteId = null
                                        scope.launch {
                                            runCatching {
                                                app.apiClient.deletePlaylist(session, delId)
                                                app.controlSocket.refreshSnapshot(force = true)
                                            }
                                                .onSuccess { onToast("已删除曲目册「${currentCrate.name}」") }
                                                .onFailure { onToast(it.message ?: "删除失败") }
                                        }
                                    }
                                }
                                .padding(horizontal = if (confirmingDel) 8.dp else 7.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (confirmingDel) {
                                Text("确认删除", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = palette.signalRed, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // In-box quick filter
                if (currentCrate.items.size > 4) {
                    OutlinedTextField(
                        value = filterText,
                        onValueChange = { tabState.archiveFilterText = it },
                        placeholder = { Text("册内快速筛选歌名或歌手…", fontSize = 11.sp, color = palette.inkMuted) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.inkMuted, modifier = Modifier.size(16.dp)) },
                        colors = themedFieldColors,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Crate Tracks List
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 172.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filteredItems.isEmpty()) {
                    item { EmptyStageBox("该曲目册内暂无曲目，可在「02 点播」收藏或导入歌单链接") }
                } else {
                    itemsIndexed(filteredItems, key = { i, it -> "${it.id}_$i" }) { _, item ->
                        val cover = app.resolveCoverUrl(item.media.cover.url, 200)
                        var center by remember { mutableStateOf(Offset(400f, 600f)) }

                        fun playCrateItem(playNow: Boolean) {
                            onLaunchVinylFlight(center, cover, playNow)
                            app.haptics.commit()
                            scope.launch {
                                runCatching {
                                    if (playNow) {
                                        app.apiClient.playPlaylistItem(session, currentCrate.id, item.id)
                                    } else {
                                        app.apiClient.enqueue(session, item.media, item.playbackMode, playNow = false)
                                    }
                                }.onSuccess {
                                    onToast((if (playNow) "已插播" else "已入队") + "《${item.media.title}》")
                                }.onFailure { err ->
                                    onToast(err.message ?: "操作失败")
                                }
                            }
                        }

                        SwipeableTrackRow(
                            haptics = app.haptics,
                            rightLabel = "入队",
                            leftLabel = "插播",
                            onSwipeRight = { playCrateItem(false) },
                            onSwipeLeft = { playCrateItem(true) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { coords ->
                                        val p = coords.positionInRoot()
                                        center = Offset(p.x + coords.size.width * 0.5f, p.y + coords.size.height * 0.5f)
                                    }
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(palette.surface1)
                                    .border(1.dp, palette.hairline, RoundedCornerShape(14.dp))
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(palette.surface2),
                                ) {
                                    if (!cover.isNullOrBlank()) {
                                        AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.media.title, color = palette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.media.artist.ifBlank { "未知艺术家" }, color = palette.inkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.surface2)
                                            .clickable { playCrateItem(false) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "入队", tint = palette.accent, modifier = Modifier.size(18.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.accent)
                                            .clickable { playCrateItem(true) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "插播", tint = palette.textOnAccent, modifier = Modifier.size(18.dp))
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.surface2)
                                            .clickable {
                                                app.haptics.warning()
                                                scope.launch {
                                                    runCatching {
                                                        app.apiClient.removePlaylistItem(session, currentCrate.id, item.id)
                                                        app.controlSocket.refreshSnapshot(force = true)
                                                    }
                                                        .onSuccess { onToast("已从曲目册移除《${item.media.title}》") }
                                                }
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "移除", tint = palette.signalRed, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            EmptyStageBox("还没有曲目册，点击上方「新建曲目册」创建一个吧")
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = palette.surface1,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            title = { Text("新建曲目册", color = palette.inkPrimary) },
            text = {
                OutlinedTextField(
                    value = dialogText,
                    onValueChange = { dialogText = it.take(36) },
                    label = { Text("曲目册名称") },
                    singleLine = true,
                    colors = themedFieldColors,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = dialogText.trim()
                        if (name.isEmpty()) return@TextButton
                        showCreateDialog = false
                        app.haptics.commit()
                        scope.launch {
                            runCatching { app.apiClient.createPlaylist(session, name) }
                                .onSuccess { created ->
                                    app.controlSocket.patchSnapshot { s ->
                                        val exists = s.savedPlaylists.any { it.id == created.id }
                                        if (exists) s else s.copy(savedPlaylists = s.savedPlaylists + created)
                                    }
                                    tabState.archiveSelectedId = created.id
                                    onToast("已创建曲目册「${created.name}」")
                                }
                                .onFailure { onToast(it.message ?: "创建失败") }
                        }
                    },
                ) { Text("创建", color = palette.accent) }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("取消", color = palette.inkSecondary) } },
        )
    }

    if (showRenameDialog && currentCrate != null) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = palette.surface1,
            titleContentColor = palette.inkPrimary,
            textContentColor = palette.inkSecondary,
            title = { Text("重命名曲目册", color = palette.inkPrimary) },
            text = {
                OutlinedTextField(
                    value = dialogText,
                    onValueChange = { dialogText = it.take(36) },
                    label = { Text("新名称") },
                    singleLine = true,
                    colors = themedFieldColors,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = dialogText.trim()
                        if (name.isEmpty()) return@TextButton
                        showRenameDialog = false
                        app.haptics.commit()
                        scope.launch {
                            runCatching {
                                app.apiClient.renamePlaylist(session, currentCrate.id, name)
                                app.controlSocket.refreshSnapshot(force = true)
                            }
                                .onSuccess { onToast("已重命名为「$name」") }
                        }
                    },
                ) { Text("保存", color = palette.accent) }
            },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("取消", color = palette.inkSecondary) } },
        )
    }
}
